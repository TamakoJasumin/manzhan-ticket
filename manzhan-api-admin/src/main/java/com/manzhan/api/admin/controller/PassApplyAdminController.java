package com.manzhan.api.admin.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.domain.ticket.model.PassApplyAdminDetail;
import com.manzhan.domain.ticket.model.PassApplyAdminItem;
import com.manzhan.domain.ticket.model.PassApplySummary;
import com.manzhan.domain.ticket.service.PassApplyAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 通行证申证审核（契约 API-PASS-02 / API-PASS-03，V2 新增）。
 *
 * <p><b>补齐既有闭环缺口</b>：此前 pass_apply 只有 C 端提交（API-C-038），
 * 管理端无审核 / 发证端点 —— COSER 自由行与官方摄影师的审核也一直没有落地；
 * 本控制器把三类可申请类型（COSER_FREE / OFFICIAL_PHOTOGRAPHER / VOLUNTEER）
 * 收进同一审核入口（领域逻辑在 {@link PassApplyAdminService}）。
 *
 * <p><b>志愿者快速通道</b>：VOLUNTEER 行带实时计算的 {@code quickLane} 标记
 * （老志愿者档案），审核界面据此优先处理；能否上岗最终由运营确认（BR-VOL-007）。
 */
@RestController
@RequestMapping("/api/admin/pass-applies")
@Tag(name = "通行证申证审核", description = "COSER 自由行 / 官方摄影师 / 志愿者申证的分页、详情与审核发证")
public class PassApplyAdminController {

    private final PassApplyAdminService passApplyAdminService;

    public PassApplyAdminController(PassApplyAdminService passApplyAdminService) {
        this.passApplyAdminService = passApplyAdminService;
    }

    /** 审核请求体（action 三态合一，与报名 SIG-07 同构）。 */
    public record AuditRequest(
            @NotNull(message = "缺少审核动作") String action,
            String opinion,
            /** 仅 APPROVED 且需现场人证比对时传入（可空；uk_pass_physical 兜底重号） */
            String physicalPassNo) {
    }

    /** API-PASS-02 申证列表。 */
    @GetMapping
    @PreAuthorize("@admAuth.has('adm:pass:apply:list')")
    @Operation(summary = "通行证申证列表",
            description = "eventId/passType/auditStatus 精确、姓名模糊；VOLUNTEER 行带 quickLane 快速通道标记")
    public R<PageResult<PassApplyAdminItem>> list(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) String passType,
            @RequestParam(required = false) String auditStatus,
            @RequestParam(required = false) String keyword,
            PageQuery query) {
        Page<PassApplyAdminItem> page = passApplyAdminService.pageApplies(
                eventId, passType, auditStatus, keyword, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /**
     * 申证列表统计（V7 新增）：本届已通过 / 待审 / 已退回 / 未通过份数。
     *
     * <p><b>刻意不接收 {@code auditStatus}</b>：列表默认只查 {@code PENDING}，
     * 若统计跟着列表的状态过滤，「已通过」会恒为 0。运营看这个数字是为了判断
     * 「本届还能放多少人」，所以状态维度必须由服务端自己遍历。
     *
     * <p>路径 {@code /summary} 是字面量，Spring 的 PathPattern 会优先于
     * {@code /{id}} 匹配，不会把 summary 当成申请 ID。
     */
    @GetMapping("/summary")
    @PreAuthorize("@admAuth.has('adm:pass:apply:list')")
    @Operation(summary = "申证统计",
            description = "按 eventId + passType 统计四态份数；不受 auditStatus 过滤，供运营判断本届放行量")
    public R<PassApplySummary> summary(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) String passType) {
        return R.ok(passApplyAdminService.summary(eventId, passType));
    }

    /** API-PASS-02 申证详情（含材料元数据；VOLUNTEER 额外带志愿者档案与最近出勤）。 */
    @GetMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:pass:apply:detail')")
    @Operation(summary = "通行证申证详情",
            description = "含申请行与材料元数据；材料预览/下载走既有 SIG-08/09 签名 URL 通道")
    public R<PassApplyAdminDetail> detail(@PathVariable Long id) {
        return R.ok(passApplyAdminService.detail(id));
    }

    /** API-PASS-03 审核（APPROVED 通过并发证 / RETURNED 退回 / REJECTED 未通过）。 */
    @PostMapping("/{id}/audit")
    @PreAuthorize("@admAuth.has('adm:pass:audit')")
    @OperationLog(module = "通行证申证审核", action = "申证审核", targetType = "pass_apply")
    @Operation(summary = "通行证申证审核",
            description = "action：APPROVED/RETURNED/REJECTED；退回与未通过意见必填；"
                    + "通过同事务发证（valid_end = 活动结束时间），重复审核幂等返回既有证")
    public R<PassApplyAdminItem> audit(@PathVariable Long id,
                                       @jakarta.validation.Valid @RequestBody AuditRequest request) {
        var principal = SecurityUtils.currentPrincipal();
        PassApplyAdminItem item = passApplyAdminService.audit(principal.adminId(),
                principal.username(), id, request.action(), request.opinion(),
                request.physicalPassNo());
        return R.ok(item);
    }
}
