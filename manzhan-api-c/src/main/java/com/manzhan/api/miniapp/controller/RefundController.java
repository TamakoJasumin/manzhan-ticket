package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.PageVo;
import com.manzhan.api.miniapp.dto.refund.RefundDetailVo;
import com.manzhan.api.miniapp.dto.refund.RefundSubmitRequest;
import com.manzhan.api.miniapp.dto.refund.RefundSubmitVo;
import com.manzhan.api.miniapp.dto.refund.RefundVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.R;
import com.manzhan.domain.order.model.RefundDetailView;
import com.manzhan.domain.order.model.RefundListItem;
import com.manzhan.domain.order.model.RefundSubmitCommand;
import com.manzhan.domain.order.model.RefundSubmitView;
import com.manzhan.domain.order.service.RefundApplyService;
import com.manzhan.domain.user.service.UserAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 退票接口（契约 §5.9 API-C-033 ~ 035）。
 *
 * <p><b>★ 写入边界（ARCHITECTURE.md §5.1）</b>：本类<b>只 INSERT</b>
 * {@code refund_apply}（{@code status = APPLIED}）。
 * 初审 / 复核 / 执行退款 / 状态流转<b>全部由管理端负责</b>，C 端不提供任何审批入口。
 *
 * <p><b>FAILED 的对外表现</b>：内部状态是「退款失败待人工」，但
 * {@code statusText} 恒为「退款处理中，请稍后关注」，
 * 时间轴末节点为 {@code RETRY}（§10.2 D-03 已裁决不暴露「失败」字样）。
 */
@RestController
@RequestMapping("/api")
@Tag(name = "退票", description = "提交退票申请 / 退款进度列表 / 退款详情")
public class RefundController {

    private final RefundApplyService refundApplyService;
    private final UserAccountService userAccountService;

    public RefundController(RefundApplyService refundApplyService,
                            UserAccountService userAccountService) {
        this.refundApplyService = refundApplyService;
        this.userAccountService = userAccountService;
    }

    /**
     * API-C-033：提交退票申请（<b>需实名</b>；仅 INSERT，不执行退款）。
     *
     * <p>可退判定（活动已开始 / 超截止时间 / 已核销 / 转让中 / 重复申请）全在领域层。
     */
    @PostMapping("/orders/{id}/refund")
    @Operation(summary = "提交退票申请",
            description = "需实名；支持部分退票；仅创建申请（status=APPLIED），"
                    + "不执行退款；重复提交返回既有申请单")
    public R<RefundSubmitVo> submit(@PathVariable Long id,
                                    @Valid @RequestBody RefundSubmitRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        userAccountService.requireRealnameVerified(userId);
        RefundSubmitView view = refundApplyService.submit(userId, id,
                new RefundSubmitCommand(request.ticketIds(), request.reasonType(),
                        request.reason(), request.evidenceUrls()));
        return R.ok(new RefundSubmitVo(view.refundApplyId(), view.refundNo(), view.orderId(),
                view.status(), view.statusText(), view.applyAmount(), view.ticketCount(),
                view.submitTime(), view.estimatedNote()));
    }

    /** API-C-034：我的退款进度列表。 */
    @GetMapping("/refunds")
    @Operation(summary = "退款进度列表",
            description = "status / orderId 可选；progressNode 为进度文案（FAILED 显示「退款处理中」）")
    public R<PageVo<RefundVo>> list(@RequestParam(required = false) String status,
                                    @RequestParam(required = false) Long orderId,
                                    PageQuery query) {
        Long userId = CSecurityUtils.currentUserId();
        var page = refundApplyService.pageRefunds(userId, status, query);
        // orderId 过滤在 Java 侧做：领域分页已按状态取完一页，
        // 再按订单过滤会破坏 total 语义；若确需该筛选，应下沉到领域层
        var items = orderId == null ? page.getRecords().stream().map(RefundController::toVo).toList()
                : page.getRecords().stream()
                        .filter(r -> orderId.equals(r.orderId()))
                        .map(RefundController::toVo).toList();
        return R.ok(PageVo.of(items, page.getTotal(), page.getCurrent(), page.getSize()));
    }

    /** API-C-035：退款进度详情（四节点审批链路）。 */
    @GetMapping("/refunds/{id}")
    @Operation(summary = "退款进度详情",
            description = "含四节点时间轴（DONE/DOING/TODO/RETRY）；failReason 仅内部排障，前端不展示")
    public R<RefundDetailVo> detail(@PathVariable Long id) {
        RefundDetailView view = refundApplyService.detail(CSecurityUtils.currentUserId(), id);
        return R.ok(new RefundDetailVo(toVo(view.refund()), view.evidenceUrls(),
                view.tickets().stream()
                        .map(t -> new RefundDetailVo.RefundTicketVo(t.ticketId(), t.ticketNo(),
                                t.ticketTypeName(), t.sessionName(), t.refundAmount()))
                        .toList(),
                view.firstReviewTime(), view.firstReviewOpinion(),
                view.finalReviewTime(), view.finalReviewOpinion(), view.refundTime(),
                view.failReason(),
                view.progressNodes().stream()
                        .map(n -> new RefundDetailVo.RefundProgressNodeVo(n.nodeName(),
                                n.status(), n.time(), n.opinion()))
                        .toList()));
    }

    private static RefundVo toVo(RefundListItem v) {
        return new RefundVo(v.refundApplyId(), v.refundNo(), v.orderId(), v.orderNo(),
                v.eventTitle(), v.status(), v.statusText(), v.applyAmount(), v.actualAmount(),
                v.reasonType(), v.reason(), v.ticketCount(), v.submitTime(), v.refundTime(),
                v.progressNode());
    }
}
