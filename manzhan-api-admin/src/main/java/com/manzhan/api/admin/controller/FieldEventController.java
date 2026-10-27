package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.security.AdminPermissionChecker;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.field.error.FieldEventErrorCode;
import com.manzhan.domain.field.model.FieldEventItem;
import com.manzhan.domain.field.service.FieldEventService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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

import java.util.Map;

/**
 * 现场事件工单（V2 §5.2）。
 *
 * <h3>权限模型</h3>
 * <ul>
 *   <li>{@code adm:field:event:list} —— 列表 / 详情 / 汇总；<b>无 assign 权限时只能看自己相关的</b>；</li>
 *   <li>{@code adm:field:event:create} —— 发起求助（核销员有）；</li>
 *   <li>{@code adm:field:event:assign} —— 认领 / 指派 / 转派（核销员<b>没有</b>）；
 *       同时也是「能看全部事件」的凭据；</li>
 *   <li>{@code adm:field:event:handle} —— 追加处理记录 / 升级 / 标记解决 / 确认解决；</li>
 *   <li>{@code adm:field:event:close} —— 关闭（必须写原因）。</li>
 * </ul>
 *
 * <p><b>为什么 assign 兼作「看全部」的凭据</b>：现场负责人与普通核销员的差别就是
 * 「能不能分派」。再造一个 {@code adm:field:event:view:all} 会让角色表多一个
 * 永远和 assign 同生共死的权限点 —— 两个必须同时授予的权限点，早晚会有人只授一个。
 *
 * <h3>所有写操作都带 {@code @OperationLog}</h3>
 * 契约要求管理端每个写接口留痕；工单另有 {@code field_event_log} 记业务轨迹，
 * 两者并存（前者回答「谁调了接口」，后者回答「这张单发生了什么」），见 Service 注释。
 */
@RestController
@RequestMapping("/api/admin/field/events")
@Tag(name = "现场事件", description = "现场求助工单：创建 / 认领 / 指派 / 处理 / 升级 / 解决 / 关闭")
public class FieldEventController {

    /** 认领、指派、转派；同时作为「可查看全部事件」的凭据。 */
    private static final String PERM_ASSIGN = "adm:field:event:assign";

    private final FieldEventService fieldEventService;
    private final AdminPermissionChecker admAuth;

    public FieldEventController(FieldEventService fieldEventService,
                                AdminPermissionChecker admAuth) {
        this.fieldEventService = fieldEventService;
        this.admAuth = admAuth;
    }

    // ==================== 请求体 ====================

    /** 创建工单。{@code clientRequestId} 必填 —— 现场弱网重试是常态，没有幂等键就别指望不重复。 */
    public record CreateRequest(@NotNull(message = "请选择活动") Long eventId,
                                Long sessionId,
                                Long areaId,
                                String areaName,
                                @NotBlank(message = "请选择事件类型") String type,
                                String severity,
                                @NotBlank(message = "请填写事件描述") String title,
                                String content,
                                String photoUrls,
                                String source,
                                String deviceId,
                                @NotBlank(message = "缺少幂等键") String clientRequestId) {
    }

    /** 指派 / 转派。 */
    public record AssignRequest(@NotNull(message = "请选择负责人") Long targetAdminId,
                                String targetName,
                                String reason,
                                String clientRequestId) {
    }

    /** 处理记录 / 升级原因 / 关闭原因共用的文本体。 */
    public record TextRequest(String content, String clientRequestId) {
    }

    // ==================== 读 ====================

    /**
     * 工单列表。
     *
     * <p>{@code mineOnly} 只在有 assign 权限时有意义（无权限者本来就被强制限定为「与我相关」）。
     */
    @GetMapping
    @PreAuthorize("@admAuth.has('adm:field:event:list')")
    @Operation(summary = "现场事件列表",
            description = "status/severity/type 精确匹配；无 adm:field:event:assign 时强制只看自己发起或被指派的；"
                    + "排序：未解决优先 → P1 优先 → 新的在前")
    public R<PageResult<FieldEventItem>> list(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String severity,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Boolean mineOnly,
            @RequestParam(required = false) Boolean overdueOnly,
            PageQuery query) {
        boolean canSeeAll = admAuth.has(PERM_ASSIGN);
        var page = fieldEventService.page(eventId, status, severity, type, mineOnly, overdueOnly,
                SecurityUtils.currentAdminId(), canSeeAll, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** 工单详情（含处理轨迹）。 */
    @GetMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:field:event:list')")
    @Operation(summary = "现场事件详情", description = "含处理轨迹（时间正序）；无权访问返回 41406 而不是空对象")
    public R<FieldEventItem> detail(@PathVariable Long id) {
        return R.ok(fieldEventService.detail(id, SecurityUtils.currentAdminId(),
                admAuth.has(PERM_ASSIGN)));
    }

    /**
     * 计数摘要（首屏 / 待办条）。
     *
     * <p>{@code overdueCount} 为 {@code null} 表示 P1 时限未配置 —— 前端据此不显示「超时」，
     * 而不是显示 0（0 会被读成「没有超时」，那是另一个意思）。
     */
    @GetMapping("/summary")
    @PreAuthorize("@admAuth.has('adm:field:event:list')")
    @Operation(summary = "现场事件计数",
            description = "未完结 / 待分派 / 处理中 / 待确认 / P1 未解决 / P1 超时（未配置时限时为 null）")
    public R<Map<String, Object>> summary(@RequestParam(required = false) Long eventId) {
        return R.ok(fieldEventService.summary(eventId, SecurityUtils.currentAdminId(),
                admAuth.has(PERM_ASSIGN)));
    }

    /**
     * 指派候选（启用中的管理员，仅 id / 账号 / 显示名）。
     *
     * <p>权限挂在 {@code adm:field:event:assign} 上而不是账号管理的
     * {@code adm:system:admin:list} —— 现场负责人必须能指派，但不需要账号管理权。
     */
    @GetMapping("/assignees")
    @PreAuthorize("@admAuth.has('adm:field:event:assign')")
    @Operation(summary = "可指派人员", description = "启用状态管理员的 id / username / displayName")
    public R<java.util.List<java.util.Map<String, Object>>> assignees() {
        return R.ok(fieldEventService.listAssignees());
    }

    // ==================== 写 ====================

    /** 发起求助。 */
    @PostMapping
    @PreAuthorize("@admAuth.has('adm:field:event:create')")
    @OperationLog(module = "现场事件", action = "发起求助", targetType = "field_event")
    @Operation(summary = "发起现场求助",
            description = "同一发起人 + 同一 clientRequestId 重复提交时返回已存在的工单（HTTP 200），不报冲突")
    public R<FieldEventItem> create(@Valid @RequestBody CreateRequest request) {
        var principal = SecurityUtils.currentPrincipal();
        return R.ok(fieldEventService.create(principal.adminId(), principal.username(),
                new FieldEventService.CreateCommand(
                        request.eventId(), request.sessionId(), request.areaId(), request.areaName(),
                        request.type(), request.severity(), request.title(), request.content(),
                        request.photoUrls(), request.source(), request.deviceId(),
                        request.clientRequestId())));
    }

    /** 认领（自己做负责人）。 */
    @PostMapping("/{id}/claim")
    @PreAuthorize("@admAuth.has('adm:field:event:assign')")
    @OperationLog(module = "现场事件", action = "认领事件", targetType = "field_event")
    @Operation(summary = "认领事件", description = "PENDING → CLAIMED；已被指派的单不能抢，请走转派")
    public R<FieldEventItem> claim(@PathVariable Long id,
                                   @RequestBody(required = false) TextRequest request) {
        var principal = SecurityUtils.currentPrincipal();
        return R.ok(fieldEventService.claim(id, principal.adminId(), principal.username(),
                request == null ? null : request.clientRequestId()));
    }

    /** 指派 / 转派。 */
    @PostMapping("/{id}/assign")
    @PreAuthorize("@admAuth.has('adm:field:event:assign')")
    @OperationLog(module = "现场事件", action = "指派事件", targetType = "field_event")
    @Operation(summary = "指派 / 转派事件",
            description = "任意非终态 → CLAIMED（被指派者尚未开始处理）；不能指派给自己（走认领）")
    public R<FieldEventItem> assign(@PathVariable Long id,
                                    @Valid @RequestBody AssignRequest request) {
        var principal = SecurityUtils.currentPrincipal();
        return R.ok(fieldEventService.assign(id, principal.adminId(), principal.username(),
                request.targetAdminId(), request.targetName(), request.reason(),
                request.clientRequestId()));
    }

    /** 追加处理记录。 */
    @PostMapping("/{id}/handle")
    @PreAuthorize("@admAuth.has('adm:field:event:handle')")
    @OperationLog(module = "现场事件", action = "处理记录", targetType = "field_event")
    @Operation(summary = "追加处理记录",
            description = "CLAIMED → HANDLING（第一条记录即视为开始处理）；非负责人只能凭 assign 权限代记录")
    public R<FieldEventItem> handle(@PathVariable Long id,
                                    @Valid @RequestBody TextRequest request) {
        var principal = SecurityUtils.currentPrincipal();
        boolean canSeeAll = admAuth.has(PERM_ASSIGN);
        FieldEventItem current = fieldEventService.detail(id, principal.adminId(), canSeeAll);
        if (!canSeeAll && !principal.adminId().equals(current.assigneeAdminId())) {
            // 核销员只能在「指派给自己」的单上处理；detail() 已放过「我发起的」，
            // 但发起人没有权利替负责人写处理记录（谁干活谁记录）
            throw new BizException(FieldEventErrorCode.NO_ACCESS);
        }
        if (request.content() == null || request.content().isBlank()) {
            throw new BizException(FieldEventErrorCode.HANDLE_REQUIRED);
        }
        return R.ok(fieldEventService.handle(id, principal.adminId(), principal.username(),
                request.content(), request.clientRequestId()));
    }

    /** 升级（只打标记，不跳状态）。 */
    @PostMapping("/{id}/escalate")
    @PreAuthorize("@admAuth.has('adm:field:event:handle')")
    @OperationLog(module = "现场事件", action = "升级事件", targetType = "field_event")
    @Operation(summary = "升级事件", description = "置 escalated 标记并留痕；状态不变")
    public R<FieldEventItem> escalate(@PathVariable Long id,
                                      @RequestBody(required = false) TextRequest request) {
        var principal = SecurityUtils.currentPrincipal();
        return R.ok(fieldEventService.escalate(id, principal.adminId(), principal.username(),
                request == null ? null : request.content()));
    }

    /** 标记解决。 */
    @PostMapping("/{id}/resolve")
    @PreAuthorize("@admAuth.has('adm:field:event:handle')")
    @OperationLog(module = "现场事件", action = "标记解决", targetType = "field_event")
    @Operation(summary = "标记解决",
            description = "CLAIMED/HANDLING → PENDING_CONFIRM；必须已有处理记录（41408）")
    public R<FieldEventItem> resolve(@PathVariable Long id,
                                     @RequestBody(required = false) TextRequest request) {
        var principal = SecurityUtils.currentPrincipal();
        return R.ok(fieldEventService.resolve(id, principal.adminId(), principal.username(),
                request == null ? null : request.content()));
    }

    /** 发起人确认解决。 */
    @PostMapping("/{id}/confirm")
    @PreAuthorize("@admAuth.has('adm:field:event:handle')")
    @OperationLog(module = "现场事件", action = "确认解决", targetType = "field_event")
    @Operation(summary = "确认解决", description = "PENDING_CONFIRM → RESOLVED")
    public R<FieldEventItem> confirm(@PathVariable Long id) {
        var principal = SecurityUtils.currentPrincipal();
        return R.ok(fieldEventService.confirm(id, principal.adminId(), principal.username()));
    }

    /** 关闭（非解决）。 */
    @PostMapping("/{id}/close")
    @PreAuthorize("@admAuth.has('adm:field:event:close')")
    @OperationLog(module = "现场事件", action = "关闭事件", targetType = "field_event")
    @Operation(summary = "关闭事件", description = "任意非终态 → CLOSED；reason 必填（41407）")
    public R<FieldEventItem> close(@PathVariable Long id,
                                   @RequestBody TextRequest request) {
        var principal = SecurityUtils.currentPrincipal();
        return R.ok(fieldEventService.close(id, principal.adminId(), principal.username(),
                request == null ? null : request.content()));
    }
}
