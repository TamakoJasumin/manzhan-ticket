package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.domain.field.entity.FieldArea;
import com.manzhan.domain.field.entity.FieldControlOrder;
import com.manzhan.domain.field.model.FieldControlItem;
import com.manzhan.domain.field.service.FieldAreaService;
import com.manzhan.domain.field.service.FieldControlService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 现场限流协同（V2 §5.4）。
 *
 * <h3>🔴 这里没有任何「控制设备」的接口</h3>
 * 首期只协同人：发起 → （双人确认）→ 现场回报。**没有** ACK 之外的成功语义，
 * 也**没有**「一键关闸」这类端点。设备接入是独立专项（§5.4 末段），
 * 需要命令签名、超时、断网降级与场馆安全审批，不能顺手加。
 *
 * <h3>权限</h3>
 * <ul>
 *   <li>{@code adm:field:control:list} —— 列表 / 详情 / 活动中的指令 / 计数（核销员有，看不到经营数据）；</li>
 *   <li>{@code adm:field:control:create} —— 发起；</li>
 *   <li>{@code adm:field:control:confirm} —— 二次确认（**不能是发起人**，Service 强制）；</li>
 *   <li>{@code adm:field:control:report} —— 现场回报（核销员有）；</li>
 *   <li>{@code adm:field:control:close} —— 解除。</li>
 * </ul>
 * 核销员没有 create / confirm / close —— 这正是「不得单独审批全场限流」的落点。
 */
@RestController
@RequestMapping("/api/admin/field")
@Tag(name = "现场限流", description = "限流指令：发起 / 二次确认 / 现场回报 / 解除（协同人工，不控设备）")
public class FieldControlController {

    private final FieldControlService controlService;
    private final FieldAreaService areaService;

    public FieldControlController(FieldControlService controlService,
                                  FieldAreaService areaService) {
        this.controlService = controlService;
        this.areaService = areaService;
    }

    // ==================== 请求体 ====================

    /** 发起限流。{@code clientRequestId} 必填：弱网重试不能变成两条指令。 */
    public record CreateRequest(@NotNull(message = "请选择活动") Long eventId,
                                Long sessionId,
                                String scope,
                                List<Long> areaIds,
                                String level,
                                String reasonCode,
                                @NotBlank(message = "请填写限流原因") String reason,
                                String instruction,
                                @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
                                LocalDateTime planStartTime,
                                @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
                                LocalDateTime planEndTime,
                                @NotBlank(message = "缺少幂等键") String clientRequestId) {
    }

    /** 现场回执。 */
    public record AckRequest(@NotBlank(message = "请选择回执类型") String ackType,
                             String remark) {
    }

    /** 文本体（解除原因）。 */
    public record TextRequest(String content) {
    }

    /** 区域维护。 */
    public record AreaRequest(@NotNull(message = "请选择活动") Long eventId,
                              @NotBlank(message = "请填写编码") String code,
                              @NotBlank(message = "请填写名称") String name,
                              String type,
                              Long parentId,
                              Integer sort) {
    }

    // ==================== 限流指令 ====================

    @GetMapping("/controls")
    @PreAuthorize("@admAuth.has('adm:field:control:list')")
    @Operation(summary = "限流指令列表",
            description = "status 精确；openOnly=true 只看未结束的（含已回报结果但未解除）")
    public R<PageResult<FieldControlItem>> list(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Boolean openOnly,
            PageQuery query) {
        var page = controlService.page(eventId, status, openOnly, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** 当前未结束的指令（首屏 / 状态卡片）。 */
    @GetMapping("/controls/active")
    @PreAuthorize("@admAuth.has('adm:field:control:list')")
    @Operation(summary = "进行中的限流", description = "未解除且未到期；含已回报执行结果的")
    public R<List<FieldControlItem>> active(@RequestParam(required = false) Long eventId) {
        return R.ok(controlService.active(eventId));
    }

    @GetMapping("/controls/summary")
    @PreAuthorize("@admAuth.has('adm:field:control:list')")
    @Operation(summary = "限流计数", description = "openCount 未结束数；pendingConfirmCount 待二次确认数")
    public R<Map<String, Object>> summary(@RequestParam(required = false) Long eventId) {
        return R.ok(controlService.summary(eventId));
    }

    @GetMapping("/controls/{id}")
    @PreAuthorize("@admAuth.has('adm:field:control:list')")
    @Operation(summary = "限流指令详情", description = "含回执明细；stateText 为服务端唯一状态文案")
    public R<FieldControlItem> detail(@PathVariable Long id) {
        return R.ok(controlService.detail(id));
    }

    @PostMapping("/controls")
    @PreAuthorize("@admAuth.has('adm:field:control:create')")
    @OperationLog(module = "现场限流", action = "发起限流", targetType = "field_control_order")
    @Operation(summary = "发起限流指令",
            description = "scope=ALL 且 level>=L2 时自动要求第二人确认；同一 clientRequestId 重复提交返回已存在的指令")
    public R<FieldControlItem> create(@Valid @RequestBody CreateRequest request) {
        var principal = SecurityUtils.currentPrincipal();
        return R.ok(controlService.create(principal.adminId(), principal.username(),
                new FieldControlService.CreateCommand(
                        request.eventId(), request.sessionId(), request.scope(), request.areaIds(),
                        request.level(), request.reasonCode(), request.reason(), request.instruction(),
                        request.planStartTime(), request.planEndTime(), request.clientRequestId())));
    }

    @PostMapping("/controls/{id}/confirm")
    @PreAuthorize("@admAuth.has('adm:field:control:confirm')")
    @OperationLog(module = "现场限流", action = "确认限流", targetType = "field_control_order")
    @Operation(summary = "二次确认限流",
            description = "发起人不能自己确认（41507）；已确认过返回 41508")
    public R<FieldControlItem> confirm(@PathVariable Long id) {
        var principal = SecurityUtils.currentPrincipal();
        return R.ok(controlService.confirm(id, principal.adminId(), principal.username()));
    }

    @PostMapping("/controls/{id}/ack")
    @PreAuthorize("@admAuth.has('adm:field:control:report')")
    @OperationLog(module = "现场限流", action = "现场回报", targetType = "field_control_order")
    @Operation(summary = "现场回报",
            description = "ackType：RECEIVED 已收到 / EXECUTED 已执行 / PARTIAL 部分执行 / FAILED 无法执行；"
                    + "FAILED 必须写 remark；同一人同一类型幂等")
    public R<FieldControlItem> ack(@PathVariable Long id,
                                   @Valid @RequestBody AckRequest request) {
        var principal = SecurityUtils.currentPrincipal();
        return R.ok(controlService.ack(id, principal.adminId(), principal.username(),
                request.ackType(), request.remark()));
    }

    @PostMapping("/controls/{id}/release")
    @PreAuthorize("@admAuth.has('adm:field:control:close')")
    @OperationLog(module = "现场限流", action = "解除限流", targetType = "field_control_order")
    @Operation(summary = "解除限流", description = "reason 必填；解除后不再显示为进行中")
    public R<FieldControlItem> release(@PathVariable Long id,
                                       @RequestBody TextRequest request) {
        var principal = SecurityUtils.currentPrincipal();
        return R.ok(controlService.release(id, principal.adminId(), principal.username(),
                request == null ? null : request.content()));
    }

    // ==================== 入口 / 区域维护 ====================

    @GetMapping("/areas")
    @PreAuthorize("@admAuth.has('adm:field:area:list')")
    @Operation(summary = "入口/区域列表", description = "按类型与排序返回；限流的 scope=AREA 从这里选")
    public R<List<FieldArea>> areas(@RequestParam(required = false) Long eventId) {
        return R.ok(areaService.list(eventId));
    }

    @PostMapping("/areas")
    @PreAuthorize("@admAuth.has('adm:field:area:edit')")
    @OperationLog(module = "现场限流", action = "新增入口", targetType = "field_area")
    @Operation(summary = "新增入口/区域", description = "同一活动内 code 唯一")
    public R<FieldArea> createArea(@Valid @RequestBody AreaRequest request) {
        var principal = SecurityUtils.currentPrincipal();
        return R.ok(areaService.save(null, request.eventId(), request.code(), request.name(),
                request.type(), request.parentId(), request.sort(), principal.adminId()));
    }

    @PutMapping("/areas/{id}")
    @PreAuthorize("@admAuth.has('adm:field:area:edit')")
    @OperationLog(module = "现场限流", action = "编辑入口", targetType = "field_area")
    @Operation(summary = "编辑入口/区域")
    public R<FieldArea> updateArea(@PathVariable Long id,
                                   @Valid @RequestBody AreaRequest request) {
        var principal = SecurityUtils.currentPrincipal();
        return R.ok(areaService.save(id, request.eventId(), request.code(), request.name(),
                request.type(), request.parentId(), request.sort(), principal.adminId()));
    }

    @PostMapping("/areas/{id}/disable")
    @PreAuthorize("@admAuth.has('adm:field:area:edit')")
    @OperationLog(module = "现场限流", action = "停用入口", targetType = "field_area")
    @Operation(summary = "停用入口/区域",
            description = "只停用不删除 —— 历史限流指令的 area_ids 还指向它，删了就读不出「当时限的是哪个口」")
    public R<Void> disableArea(@PathVariable Long id) {
        areaService.disable(id, SecurityUtils.currentAdminId());
        return R.ok();
    }

    /** 供 Swagger 展示状态枚举（只读，无副作用）。 */
    @GetMapping("/controls/statuses")
    @PreAuthorize("@admAuth.has('adm:field:control:list')")
    @Operation(summary = "状态枚举", description = "与 FieldControlItem.stateText 一一对应")
    public R<List<Map<String, String>>> statuses() {
        return R.ok(List.of(
                Map.of("value", FieldControlOrder.STATUS_ISSUED, "label", "已发起"),
                Map.of("value", FieldControlOrder.STATUS_CONFIRMED, "label", "已确认"),
                Map.of("value", FieldControlOrder.STATUS_EXECUTED, "label", "现场已回报执行"),
                Map.of("value", FieldControlOrder.STATUS_PARTIAL, "label", "部分执行"),
                Map.of("value", FieldControlOrder.STATUS_FAILED, "label", "无法执行"),
                Map.of("value", FieldControlOrder.STATUS_RELEASED, "label", "已解除"),
                Map.of("value", FieldControlOrder.STATUS_EXPIRED, "label", "已到期")));
    }
}
