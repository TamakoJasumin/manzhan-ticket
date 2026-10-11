package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.transfer.TransferClaimRequest;
import com.manzhan.api.miniapp.dto.transfer.TransferClaimVo;
import com.manzhan.api.miniapp.dto.transfer.TransferDetailVo;
import com.manzhan.api.miniapp.dto.transfer.TransferInitiateRequest;
import com.manzhan.api.miniapp.dto.transfer.TransferVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.core.R;
import com.manzhan.domain.ticket.model.TransferClaimView;
import com.manzhan.domain.ticket.model.TransferDetailView;
import com.manzhan.domain.ticket.model.TransferView;
import com.manzhan.domain.ticket.service.TransferService;
import com.manzhan.domain.user.service.UserAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 票券转让接口（契约 §5.11 API-C-040 ~ 042）。
 *
 * <p><b>★ 仅作用于票券</b>：通行证不可转让（BR-PASS-010 / 产品决策 #4），
 * 故本类不接受任何通行证 id。
 *
 * <p><b>★ 一票一码唯一归属（BR-MSG-012）</b>：领取成功后原票券置
 * {@code TRANSFERRED}（<b>旧码立即失效</b>），同时<b>新建</b>一张归属领取人的票券
 * （新票号 + 新二维码）。全站同一时刻仅 1 个有效码。
 *
 * <p><b>并发领取</b>：分布式锁 + {@code transfer_record.status} 条件更新双保险，
 * 只有第一个请求成功，其余返回 40813「该票券已被他人领取」。
 */
@RestController
@RequestMapping("/api/transfers")
@Tag(name = "票券转让", description = "发起转让 / 转让详情（领取页）/ 领取转让")
public class TransferController {

    /** 业务类型：仅票券（无通行证转让，对应产品决策 #4）。 */
    private static final String BIZ_TYPE_TICKET = "TICKET";

    private final TransferService transferService;
    private final UserAccountService userAccountService;

    public TransferController(TransferService transferService,
                              UserAccountService userAccountService) {
        this.transferService = transferService;
        this.userAccountService = userAccountService;
    }

    /**
     * API-C-040：发起转让（<b>需实名</b>）。
     *
     * <p>发起后原票券置 {@code TRANSFERRING}、二维码<b>临时冻结</b>（不可核销）。
     * 超出转让次数上限（默认 1）返回 40814。
     */
    @PostMapping
    @Operation(summary = "发起票券转让",
            description = "需实名；仅 UNUSED 且未入场/未过期/未在退款流程的票可发起；"
                    + "发起后原票二维码冻结；转让次数上限 1")
    public R<TransferVo> initiate(@Valid @RequestBody TransferInitiateRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        userAccountService.requireRealnameVerified(userId);
        TransferView view = transferService.initiate(userId, request.ticketId());
        return R.ok(new TransferVo(view.transferId(), view.transferNo(), view.ticketId(),
                view.ticketNo(), view.status(), view.statusText(), view.transferCode(),
                view.expireTime(), view.initiateTime()));
    }

    /**
     * API-C-041：转让详情（领取页）。
     *
     * <p><b>路径参数同时接受 id 或 transferCode</b>：分享卡片里带的是
     * {@code transferCode}（避免暴露递增 id 供枚举），而站内跳转用的是 id。
     * 领域层 {@code TransferService#detail} 对两者都做解析。
     *
     * <p>{@code claimable} 由服务端算；{@code ticketNo} 对非发起人已脱敏。
     */
    @GetMapping("/{id}")
    @Operation(summary = "转让详情",
            description = "id 支持转让单 ID 或 transferCode；claimable 由服务端判定；"
                    + "非发起人的 ticketNo 已脱敏")
    public R<TransferDetailVo> detail(@PathVariable String id) {
        Long userId = CSecurityUtils.currentUserId();
        TransferDetailView view = transferService.detail(userId, id);
        return R.ok(new TransferDetailVo(view.transferId(), view.transferNo(), BIZ_TYPE_TICKET,
                view.ticketId(), view.ticketNo(), view.eventId(), view.eventTitle(),
                view.coverUrl(), view.sessionName(), view.ticketTypeName(), view.fromUserName(),
                view.status(), view.statusText(), view.expireTime(), view.claimTime(),
                view.claimable(), view.isSelf(), view.initiateTime()));
    }

    /**
     * API-C-042：领取转让（<b>需实名</b>；一票一码，并发仅一人成功）。
     *
     * <p>幂等：同一领取人重复领取同一单返回已生成的 {@code newTicketId}。
     */
    @PostMapping("/{id}/claim")
    @Operation(summary = "领取转让",
            description = "需实名；领取人 ≠ 发起人；原票置 TRANSFERRED 并新建票券（新码）；"
                    + "并发仅一人成功（40813）；重复领取幂等")
    public R<TransferClaimVo> claim(@PathVariable String id,
                                    @Valid @RequestBody TransferClaimRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        userAccountService.requireRealnameVerified(userId);
        TransferClaimView view = transferService.claim(userId, id, request.realnameId());
        return R.ok(new TransferClaimVo(view.transferId(), view.status(), view.statusText(),
                view.newTicketId(), view.newTicketNo(), view.ticketTypeName(),
                view.sessionName(), view.entryLimit(), view.usedCount(),
                view.claimTime(), view.validUntil()));
    }

    /**
     * API-C-111：取消转让（发起人主动取消，原票券回 {@code UNUSED}）。
     *
     * <p>与「超时失效」的区别：超时失效由定时任务 {@code transfer-expire} 触发，
     * 本接口是发起人<b>主动</b>取消。两者的业务后果一致（原票回 UNUSED、二维码解冻），
     * 故复用同一个领域方法 {@link TransferService#cancel}，不另写一套取消逻辑。
     *
     * <p><b>不要求实名</b>：取消是「收回自己发起的转让」，不涉及新的身份归属变更，
     * 强制实名会让「已实名发起、后来实名过期」的用户卡住无法撤回。
     */
    @DeleteMapping("/{id}")
    @Operation(summary = "取消转让",
            description = "仅发起人可取消；PENDING 状态才可取消（已领取/已取消/已过期返回失败）；"
                    + "取消后原票券回 UNUSED、二维码解冻")
    public R<Boolean> cancel(@PathVariable String id) {
        Long userId = CSecurityUtils.currentUserId();
        return R.ok(transferService.cancel(userId, id));
    }
}
