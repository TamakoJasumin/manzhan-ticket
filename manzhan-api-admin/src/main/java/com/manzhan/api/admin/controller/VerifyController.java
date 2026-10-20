package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.security.AdminPermissionChecker;
import com.manzhan.api.admin.security.AdminPrincipal;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.api.admin.util.RequestUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.entity.VerifyRecord;
import com.manzhan.domain.ticket.service.TicketService;
import com.manzhan.domain.ticket.service.VerifyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * 核销管理（契约 §5.7 VER-01 ~ VER-05，ADM-G01 ~ G06）。
 *
 * <p>VER-05 工作台为核销员与移动端的只读概览（今日核销数 + 场次进度）。
 *
 * <p>核销响应含大字展示所需字段（entrySeq/entryLimit/remainingEntries/realnameMask）。
 *
 * <p><b>★ 核销记录的数据可见性（VER-03，后端强制）</b>：
 * {@code verifyAdminId} 曾经是普通 {@code @RequestParam}，不传即不加任何过滤 ——
 * 核销员能看到<b>全部</b>核销记录（含他人核销的、含票号/核销人/IP 的）。
 * 现改为：持有 {@code adm:verify:view:all} 者尊重前端传参，
 * 否则<b>强制覆写为当前登录人</b>（忽略请求参数）。
 * 这是<b>后端</b>约束，前端过滤只是体验优化、挡不住直接调接口的人。
 *
 * <p><b>为什么用权限点而不是角色码 {@code VERIFIER}</b>：角色可被改名、可被自定义授权，
 * 硬编码角色码会让「谁能看全部记录」变成隐式约定；权限点是 {@code admin_menu.perm_code}
 * 经 {@code admin_role_menu} 绑定的显式事实，与本工程其他接口（{@code @admAuth.has}）口径一致。
 */
@RestController
@RequestMapping("/api/admin/verify")
@Tag(name = "核销管理", description = "扫码/手工核销、核销记录、撤销核销")
public class VerifyController {

    /** 查看<b>全部</b>核销记录的权限点；无此权限时强制只看自己的。 */
    private static final String PERM_VERIFY_VIEW_ALL = "adm:verify:view:all";

    private final VerifyService verifyService;
    private final TicketService ticketService;
    private final AdminPermissionChecker admAuth;

    public VerifyController(VerifyService verifyService, TicketService ticketService,
                            AdminPermissionChecker admAuth) {
        this.verifyService = verifyService;
        this.ticketService = ticketService;
        this.admAuth = admAuth;
    }

    /** 核销请求体（scan 与 manual 共用；manual 时 code 即手工票券码）。 */
    public record VerifyRequest(
            @NotBlank(message = "请提供票券码") String code,
            @NotNull(message = "请选择核销场次") Long sessionId,
            @NotBlank(message = "请选择核销方式") String verifyMethod,
            @NotBlank(message = "请选择核销端") String client,
            String deviceInfo) {
    }

    /** VER-01 扫码核销（CAMERA/SCANNER）。 */
    @PostMapping("/scan")
    @PreAuthorize("@admAuth.has('adm:verify:scan')")
    @Operation(summary = "扫码核销", description = "校验清单见附录 B；失败不落核销记录（操作日志留痕）")
    public R<Map<String, Object>> scan(@jakarta.validation.Valid @RequestBody VerifyRequest request,
                                       HttpServletRequest servletRequest) {
        return R.ok(doVerify(request, servletRequest));
    }

    /** VER-02 手工输码核销（verifyMethod=MANUAL）。 */
    @PostMapping("/manual")
    @PreAuthorize("@admAuth.has('adm:verify:scan')")
    @Operation(summary = "手工输码核销", description = "同扫码校验；verify_method=MANUAL，报表单独筛选")
    public R<Map<String, Object>> manual(@jakarta.validation.Valid @RequestBody VerifyRequest request,
                                         HttpServletRequest servletRequest) {
        return R.ok(doVerify(request, servletRequest));
    }

    /** VER-03 核销记录（仅成功核销，含已撤销筛选）。 */
    @GetMapping("/records")
    @PreAuthorize("@admAuth.has('adm:verify:view')")
    @Operation(summary = "核销记录",
            description = "仅成功核销；失败尝试查操作日志；支持已撤销筛选；"
                    + "无 adm:verify:view:all 时强制只看本人核销记录")
    public R<PageResult<VerifyRecord>> records(
            @RequestParam(required = false) String ticketNo,
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) Long verifyAdminId,
            @RequestParam(required = false) String verifyMethod,
            @RequestParam(required = false) Boolean isRevoked,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime startTime,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime endTime,
            PageQuery query) {
        // 可见范围收敛：无「查看全部」权限 ⇒ 忽略请求参数，强制只看自己
        Long scopedAdminId = resolveVerifyAdminId(verifyAdminId);
        var page = verifyService.pageRecords(ticketNo, eventId, sessionId, scopedAdminId,
                verifyMethod, isRevoked, startTime, endTime, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** VER-04 撤销核销（仅超管/运营；追加标记不删原记录）。 */
    @PostMapping("/{id}/revoke")
    @PreAuthorize("@admAuth.has('adm:verify:revoke')")
    @OperationLog(module = "核销管理", action = "撤销核销", targetType = "verify_record")
    @Operation(summary = "撤销核销", description = "窗口 720 分钟（与角色无关）；used_count-1；USED 回 UNUSED")
    public R<Map<String, Object>> revoke(@PathVariable Long id,
                                         @RequestParam String reason,
                                         HttpServletRequest servletRequest) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        VerifyRecord record = verifyService.revoke(principal.adminId(), principal.username(),
                id, reason, RequestUtils.clientIp(servletRequest));
        Ticket ticket = ticketService.requireTicket(record.getTicketId());
        Map<String, Object> m = new HashMap<>();
        m.put("verifyRecordId", record.getId());
        m.put("ticketNo", record.getTicketNo());
        m.put("ticketStatus", ticket.getStatus());
        m.put("usedCount", ticket.getUsedCount());
        m.put("revokeTime", record.getRevokeTime());
        return R.ok(m);
    }

    /**
     * VER-05 核销员工作台（今日核销概览 + 当前场次进度；PC 与移动端共用一份数据）。
     *
     * <p><b>同一个端点、两套返回</b>（安卓值班台 P0 · B1）：持 {@code adm:verify:view:all}
     * 的超管 / 运营拿全馆口径；核销员拿纯个人口径（无场次售票量 / 容量 / 全馆计数）。
     * 权限判断在本层完成，领域层只收布尔参数（领域层不读安全上下文）。
     */
    @GetMapping("/workbench")
    @PreAuthorize("@admAuth.has('adm:verify:view')")
    @Operation(summary = "核销员工作台",
            description = "今日 = Asia/Shanghai 自然日；可选 eventId / sessionId 过滤；只读聚合；"
                    + "无 adm:verify:view:all 时返回个人口径（含 myHourly，无全馆计数与场次售票量）")
    public R<Map<String, Object>> workbench(@RequestParam(required = false) Long eventId,
                                            @RequestParam(required = false) Long sessionId) {
        return R.ok(verifyService.workbench(SecurityUtils.currentPrincipal().adminId(),
                eventId, sessionId, admAuth.has(PERM_VERIFY_VIEW_ALL)));
    }

    // ==================== 内部工具 ====================

    /**
     * 收敛 {@code verifyAdminId} 过滤条件（VER-03 的数据可见性）。
     *
     * <p>有 {@code adm:verify:view:all} → 原样返回前端传参（可查他人、可不传查全部）；
     * 无该权限 → <b>强制覆写</b>为当前登录人，请求里传什么都不影响结果。
     *
     * <p>用编程式 {@code @admAuth.has(...)} 而非 SpEL：本方法是 {@link #records} 的内部步骤，
     * 与其他 {@code @PreAuthorize} 复用同一个 {@link AdminPermissionChecker}，
     * 保证「超管通配符放行」这条规则只在一处实现。
     */
    private Long resolveVerifyAdminId(Long requestedAdminId) {
        if (admAuth.has(PERM_VERIFY_VIEW_ALL)) {
            return requestedAdminId;
        }
        return SecurityUtils.currentPrincipal().adminId();
    }

    private Map<String, Object> doVerify(VerifyRequest request, HttpServletRequest servletRequest) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        VerifyRecord record = verifyService.verify(
                principal.adminId(), principal.username(),
                request.code(), request.sessionId(),
                request.verifyMethod(), request.client(), request.deviceInfo(),
                RequestUtils.clientIp(servletRequest));
        Ticket ticket = ticketService.requireTicket(record.getTicketId());
        int limit = ticket.getEntryLimit() == null ? 1 : ticket.getEntryLimit();
        int used = ticket.getUsedCount() == null ? 0 : ticket.getUsedCount();
        Map<String, Object> m = new HashMap<>();
        m.put("success", true);
        m.put("ticketNo", ticket.getTicketNo());
        m.put("ticketTypeName", ticket.getTicketTypeName());
        m.put("sessionName", ticket.getSessionName());
        m.put("ticketCategory", ticket.getTicketCategory());
        m.put("realnameMask", ticket.getRealnameMask());
        m.put("entrySeq", record.getEntrySeq());
        m.put("usedCount", used);
        m.put("entryLimit", limit);
        m.put("remainingEntries", Math.max(0, limit - used));
        m.put("ticketStatus", ticket.getStatus());
        // entrySeq 取【有效入场次数】而非 record.getEntrySeq()：
        // 后者是「入场尝试」的流水序号、撤销后不复用，撤销再核销会得到 2 而 limit 只有 1，
        // 直接展示会出现「第 2/1 次入场」这种鬼话。用户视角要的是「第几次入场」⇒ 用 usedCount。
        m.put("entrySeq", used);
        // attemptSeq 保留流水原值，供需要按「尝试次数」追溯的场景（对账 / 排查撤销历史）
        m.put("attemptSeq", record.getEntrySeq());
        m.put("verifyRecordId", record.getId());
        m.put("verifyTime", record.getVerifyTime());
        m.put("message", VerifyRecord.METHOD_MANUAL.equals(request.verifyMethod())
                ? "核销成功（手工核销）" : "核销成功（第 " + used + "/" + limit + " 次入场）");
        return m;
    }
}
