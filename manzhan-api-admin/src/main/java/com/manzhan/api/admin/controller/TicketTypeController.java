package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.dto.event.StockAdjustRequest;
import com.manzhan.api.admin.dto.event.TicketTypeBatchRequest;
import com.manzhan.api.admin.dto.event.TicketTypeSaveRequest;
import com.manzhan.api.admin.dto.event.TicketTypeSortRequest;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.admin.entity.AdminUser;
import com.manzhan.domain.admin.mapper.AdminUserMapper;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.entity.EventSession;
import com.manzhan.domain.event.entity.StockAdjustLog;
import com.manzhan.domain.event.entity.TicketType;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.event.mapper.EventSessionMapper;
import com.manzhan.domain.event.mapper.StockAdjustLogMapper;
import com.manzhan.domain.event.service.EventService;
import com.manzhan.domain.event.service.TicketTypeService;
import com.manzhan.domain.report.model.TicketTypeStatsVo;
import com.manzhan.domain.report.service.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 票种与库存管理（契约 §5.4 TT-01 ~ TT-10，ADM-D01 ~ D06）。
 *
 * <p>TT-10 批量操作由本控制器逐条编排（不做整批回滚），单条原子操作落在
 * {@link TicketTypeService}；TT-11（单票种销售统计，P2）随报表模块落地。
 *
 * <p>价格单位为「分」；列表的 eventTitle / sessionName 通过批量回查填充（≤ 每页 100 条）。
 */
@RestController
@RequestMapping("/api/admin/ticket-type")
@Tag(name = "票种管理", description = "票种 CRUD、状态变更、库存调整（必写流水）、库存流水、场次绑定")
public class TicketTypeController {

    private final TicketTypeService ticketTypeService;
    private final EventMapper eventMapper;
    private final EventSessionMapper eventSessionMapper;
    private final StockAdjustLogMapper stockAdjustLogMapper;
    private final AdminUserMapper adminUserMapper;
    private final ReportService reportService;

    public TicketTypeController(TicketTypeService ticketTypeService,
                                EventMapper eventMapper,
                                EventSessionMapper eventSessionMapper,
                                StockAdjustLogMapper stockAdjustLogMapper,
                                AdminUserMapper adminUserMapper,
                                ReportService reportService) {
        this.ticketTypeService = ticketTypeService;
        this.eventMapper = eventMapper;
        this.eventSessionMapper = eventSessionMapper;
        this.stockAdjustLogMapper = stockAdjustLogMapper;
        this.adminUserMapper = adminUserMapper;
        this.reportService = reportService;
    }

    /** TT-01 票种列表（含 eventTitle / sessionName）。 */
    @GetMapping("/list")
    @PreAuthorize("@admAuth.has('adm:tickettype:view')")
    @Operation(summary = "票种列表", description = "eventId/sessionId/keyword/status/ticketCategory 过滤；价格为分")
    public R<PageResult<Map<String, Object>>> list(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String ticketCategory,
            PageQuery query) {
        var page = ticketTypeService.pageTicketTypes(eventId, sessionId, keyword, status,
                ticketCategory, query);
        List<TicketType> records = page.getRecords();
        List<Long> eventIds = records.stream().map(TicketType::getEventId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        // 必须判空：MyBatis-Plus 的 selectBatchIds 在集合为空时会生成 `WHERE id IN ( )`，
        // MySQL/MariaDB 直接报 1064 语法错误，导致「查不到数据」变成 500 而不是空列表。
        Map<Long, String> eventTitles = eventIds.isEmpty() ? Map.of()
                : eventMapper.selectBatchIds(eventIds).stream()
                .collect(Collectors.toMap(Event::getId, Event::getTitle));
        List<Long> sessionIds = records.stream().map(TicketType::getSessionId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        Map<Long, String> sessionNames = sessionIds.isEmpty() ? Map.of()
                : eventSessionMapper.selectBatchIds(sessionIds).stream()
                .collect(Collectors.toMap(EventSession::getId, EventSession::getSessionName));
        List<Map<String, Object>> list = records.stream()
                .map(tt -> toMap(tt, eventTitles, sessionNames))
                .toList();
        return R.ok(PageResult.of(list, page.getTotal(), page.getCurrent(), page.getSize()));
    }

    /** TT-02 票种详情。 */
    @GetMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:tickettype:view')")
    @Operation(summary = "票种详情", description = "在列表字段基础上含 description/purchaseNotice/version 等")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        TicketType tt = ticketTypeService.requireTicketType(id);
        Event event = eventMapper.selectById(tt.getEventId());
        EventSession session = tt.getSessionId() == null ? null
                : eventSessionMapper.selectById(tt.getSessionId());
        Map<String, Object> map = toMap(tt,
                event == null ? Map.of() : Map.of(event.getId(), event.getTitle()),
                session == null ? Map.of() : Map.of(session.getId(), session.getSessionName()));
        map.put("priceDesc", tt.getPriceDesc());
        map.put("description", tt.getDescription());
        map.put("purchaseNotice", tt.getPurchaseNotice());
        map.put("createdAt", tt.getCreatedAt());
        map.put("updatedAt", tt.getUpdatedAt());
        return R.ok(map);
    }

    /**
     * TT-11 单票种销售统计（ADM-D07）。
     *
     * <p>口径与报表一致（已支付订单 + order_item 聚合 + 票券 VOIDED + 核销 is_revoked=0）；
     * 金额为「分」并附「元」；核销率 4 位小数、分母 0 返回 null（前端显示「—」）。
     * 统计区间作用于 {@code order.pay_time} 与 {@code refund_apply.refund_time}，不传即全周期。
     */
    @GetMapping("/{id}/stats")
    @PreAuthorize("@admAuth.has('adm:tickettype:view')")
    @Operation(summary = "单票种统计", description = "销量/销售额/净收入/出票/核销；可选 startTime/endTime（支付时间与退款时间）")
    public R<TicketTypeStatsVo> stats(
            @PathVariable Long id,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime startTime,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime endTime) {
        return R.ok(reportService.ticketTypeStats(id, startTime, endTime));
    }

    /** TT-03 新增票种（DRAFT；库存初始化 total = available）。 */
    @PostMapping
    @PreAuthorize("@admAuth.has('adm:tickettype:create')")
    @OperationLog(module = "票种管理", action = "新增票种", targetType = "ticket_type")
    @Operation(summary = "新增票种", description = "名称活动+场次内唯一；新建为 DRAFT；价格单位分")
    public R<Map<String, Object>> create(@Valid @RequestBody TicketTypeSaveRequest request) {
        TicketType tt = new TicketType();
        copySaveRequest(tt, request);
        Long id = ticketTypeService.createTicketType(SecurityUtils.currentPrincipal().adminId(), tt);
        return R.ok(Map.of("id", id, "status", TicketType.STATUS_DRAFT));
    }

    /** TT-04 编辑票种（totalStock 不可改；乐观锁）。 */
    @PutMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:tickettype:update')")
    @OperationLog(module = "票种管理", action = "编辑票种", targetType = "ticket_type")
    @Operation(summary = "编辑票种", description = "totalStock 不允许修改（走库存调整留痕）；规则变更不影响已生成订单")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody TicketTypeSaveRequest request) {
        TicketType patch = new TicketType();
        copySaveRequest(patch, request);
        ticketTypeService.updateTicketType(SecurityUtils.currentPrincipal().adminId(), id,
                patch, request.version());
        return R.ok();
    }

    /** TT-05 状态变更（开售/停售/回草稿）。 */
    @PutMapping("/{id}/status")
    @PreAuthorize("@admAuth.has('adm:tickettype:status')")
    @OperationLog(module = "票种管理", action = "票种状态变更", targetType = "ticket_type")
    @Operation(summary = "票种状态变更", description = "开售需活动已上架；幂等")
    public R<Map<String, Object>> changeStatus(@PathVariable Long id,
                                               @RequestParam String status,
                                               @RequestParam(required = false) String reason) {
        TicketType tt = ticketTypeService.changeStatus(id, status, reason);
        return R.ok(Map.of("id", tt.getId(), "status", tt.getStatus()));
    }

    /** TT-06 库存调整（★ 必写流水；INCREASE/DECREASE/SET）。 */
    @PostMapping("/{id}/stock-adjust")
    @PreAuthorize("@admAuth.has('adm:tickettype:stock')")
    @OperationLog(module = "票种管理", action = "库存调整", targetType = "ticket_type")
    @Operation(summary = "库存调整", description = "reason 必填；调整后 total ≥ sold 且 available ≥ 0；返回前后值与流水 ID")
    public R<Map<String, Object>> stockAdjust(@PathVariable Long id,
                                              @Valid @RequestBody StockAdjustRequest request) {
        var principal = SecurityUtils.currentPrincipal();
        String operatorName = operatorName(principal.adminId());
        StockAdjustLog log = ticketTypeService.stockAdjust(principal.adminId(), operatorName, id,
                request.adjustType(), request.changeValue(), request.reason(), request.version());
        return R.ok(Map.of(
                "ticketTypeId", log.getTicketTypeId(),
                "beforeTotalStock", log.getBeforeTotalStock(),
                "afterTotalStock", log.getAfterTotalStock(),
                "beforeLockedStock", log.getBeforeLockedStock(),
                "afterLockedStock", log.getAfterLockedStock(),
                "beforeAvailableStock", log.getBeforeAvailableStock(),
                "afterAvailableStock", log.getAfterAvailableStock(),
                "changeValue", log.getChangeValue(),
                "logId", log.getId()
        ));
    }

    /** TT-07 库存调整流水（仅追加）。 */
    @GetMapping("/stock-logs")
    @PreAuthorize("@admAuth.has('adm:tickettype:view')")
    @Operation(summary = "库存调整流水", description = "票种/活动/类型/来源/操作人/时间范围过滤；仅追加不可删")
    public R<PageResult<StockAdjustLog>> stockLogs(
            @RequestParam(required = false) Long ticketTypeId,
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) String adjustType,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) Long operatorId,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime startTime,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime endTime,
            PageQuery query) {
        var page = ticketTypeService.pageStockLogs(ticketTypeId, eventId, adjustType, source,
                operatorId, startTime, endTime, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** TT-08 场次绑定。 */
    @PutMapping("/{id}/sessions")
    @PreAuthorize("@admAuth.has('adm:tickettype:bind')")
    @OperationLog(module = "票种管理", action = "场次绑定", targetType = "ticket_type")
    @Operation(summary = "场次绑定", description = "SINGLE_SESSION 必填同活动场次；EVENT_WIDE 置空；version 乐观锁")
    public R<Void> bindSession(@PathVariable Long id,
                               @RequestParam String sessionBindType,
                               @RequestParam(required = false) Long sessionId,
                               @RequestParam Long version) {
        ticketTypeService.bindSession(SecurityUtils.currentPrincipal().adminId(), id,
                sessionBindType, sessionId, version);
        return R.ok();
    }

    // ==================== 排序与批量（TT-09 / TT-10） ====================

    /** TT-09 排序调整（C 端票种标签展示顺序，值大者靠前）。 */
    @PutMapping("/{id}/sort")
    @PreAuthorize("@admAuth.has('adm:tickettype:sort')")
    @OperationLog(module = "票种管理", action = "票种排序调整", targetType = "ticket_type")
    @Operation(summary = "票种排序调整", description = "sort 值越大越靠前；票种不存在返回 40050")
    public R<Map<String, Object>> changeSort(@PathVariable Long id,
                                             @Valid @RequestBody TicketTypeSortRequest request) {
        TicketType tt = ticketTypeService.changeSort(SecurityUtils.currentPrincipal().adminId(),
                id, request.sort());
        return R.ok(Map.of("id", tt.getId(), "sort", tt.getSort()));
    }

    /**
     * TT-10 批量开售 / 停售 / 改价 / 排序（ADM-D06）。
     *
     * <p><b>逐条执行，不整批回滚</b>：每条独立提交，单条失败只记入 {@code failList}
     * （含业务错误码与原因），整体仍返回 {@code code = 0}；
     * 仅当 {@code failList} 非空时附带 {@code 41023} 语义（见契约 §3.3）。
     */
    @PostMapping("/batch")
    @PreAuthorize("@admAuth.has('adm:tickettype:batch')")
    @OperationLog(module = "票种管理", action = "票种批量操作", targetType = "ticket_type")
    @Operation(summary = "票种批量操作", description = "单条 action：ON_SALE / OFF_SALE / CHANGE_PRICE / CHANGE_SORT；逐条返回明细")
    public R<Map<String, Object>> batch(@Valid @RequestBody TicketTypeBatchRequest request) {
        Long operatorId = SecurityUtils.currentPrincipal().adminId();
        List<Map<String, Object>> successList = new java.util.ArrayList<>();
        List<Map<String, Object>> failList = new java.util.ArrayList<>();
        for (TicketTypeBatchRequest.BatchItem item : request.items()) {
            try {
                Map<String, Object> row = applyBatchItem(operatorId, item);
                successList.add(row);
            } catch (BizException e) {
                failList.add(batchResultRow(item.id(), e.getCode(), e.getMessage()));
            }
        }
        Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("successCount", successList.size());
        data.put("failCount", failList.size());
        data.put("successList", successList);
        data.put("failList", failList);
        return R.ok(data);
    }

    /** TT-10 单条执行（领域服务的原子操作在此编排）。 */
    private Map<String, Object> applyBatchItem(Long operatorId, TicketTypeBatchRequest.BatchItem item) {
        String action = item.action() == null ? "" : item.action();
        switch (action) {
            case TicketTypeBatchRequest.ACTION_ON_SALE -> {
                TicketType tt = ticketTypeService.changeStatus(item.id(),
                        TicketType.STATUS_ON_SALE, item.reason());
                return batchSuccessRow(tt.getId(), action, tt.getStatus(), tt.getPrice(), tt.getSort());
            }
            case TicketTypeBatchRequest.ACTION_OFF_SALE -> {
                TicketType tt = ticketTypeService.changeStatus(item.id(),
                        TicketType.STATUS_OFF_SHELF, item.reason());
                return batchSuccessRow(tt.getId(), action, tt.getStatus(), tt.getPrice(), tt.getSort());
            }
            case TicketTypeBatchRequest.ACTION_CHANGE_PRICE -> {
                if (item.price() == null) {
                    throw new BizException(40002, "改价必须提供 price");
                }
                TicketType tt = ticketTypeService.changePrice(operatorId, item.id(),
                        item.price(), item.reason());
                return batchSuccessRow(tt.getId(), action, tt.getStatus(), tt.getPrice(), tt.getSort());
            }
            case TicketTypeBatchRequest.ACTION_CHANGE_SORT -> {
                if (item.sort() == null) {
                    throw new BizException(40002, "排序必须提供 sort");
                }
                TicketType tt = ticketTypeService.changeSort(operatorId, item.id(), item.sort());
                return batchSuccessRow(tt.getId(), action, tt.getStatus(), tt.getPrice(), tt.getSort());
            }
            default -> throw new BizException(40002, "不支持的批量操作类型：" + action);
        }
    }

    private Map<String, Object> batchSuccessRow(Long id, String action, String status,
                                                Long price, Integer sort) {
        Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("id", id);
        row.put("action", action);
        row.put("status", status);
        row.put("price", price);
        row.put("sort", sort);
        row.put("success", true);
        return row;
    }

    private Map<String, Object> batchResultRow(Long id, int code, String message) {
        Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("id", id);
        row.put("code", code);
        row.put("message", message);
        row.put("success", false);
        return row;
    }

    // ==================== 内部工具 ====================

    private void copySaveRequest(TicketType tt, TicketTypeSaveRequest request) {
        tt.setEventId(request.eventId());
        tt.setSessionId(request.sessionId());
        tt.setSessionBindType(request.sessionBindType());
        tt.setName(request.name());
        tt.setTicketCategory(request.ticketCategory());
        tt.setPrice(request.price());
        tt.setOriginalPrice(request.originalPrice());
        tt.setPriceDesc(request.priceDesc());
        tt.setTotalStock(request.totalStock());
        tt.setEntryLimit(request.entryLimit());
        tt.setSaleStartTime(parseOpt(request.saleStartTime()));
        tt.setSaleEndTime(parseOpt(request.saleEndTime()));
        tt.setLimitPerOrder(request.limitPerOrder());
        tt.setLimitPerIdcard(request.limitPerIdcard());
        tt.setLimitPerUser(request.limitPerUser());
        tt.setLimitScope(request.limitScope());
        tt.setRefundRollbackStock(request.refundRollbackStock());
        tt.setDescription(request.description());
        tt.setPurchaseNotice(request.purchaseNotice());
        tt.setSort(request.sort());
    }

    private Map<String, Object> toMap(TicketType tt, Map<Long, String> eventTitles,
                                      Map<Long, String> sessionNames) {
        Map<String, Object> map = new java.util.HashMap<>();
        map.put("id", tt.getId());
        map.put("eventId", tt.getEventId());
        map.put("eventTitle", eventTitles.get(tt.getEventId()));
        map.put("sessionId", tt.getSessionId());
        map.put("sessionName", tt.getSessionId() == null ? null : sessionNames.get(tt.getSessionId()));
        map.put("sessionBindType", tt.getSessionBindType());
        map.put("name", tt.getName());
        map.put("ticketCategory", tt.getTicketCategory());
        map.put("price", tt.getPrice());
        map.put("originalPrice", tt.getOriginalPrice());
        map.put("totalStock", tt.getTotalStock());
        map.put("soldStock", tt.getSoldStock());
        map.put("lockedStock", tt.getLockedStock());
        map.put("availableStock", tt.getAvailableStock());
        map.put("entryLimit", tt.getEntryLimit());
        map.put("saleStartTime", tt.getSaleStartTime());
        map.put("saleEndTime", tt.getSaleEndTime());
        map.put("limitPerOrder", tt.getLimitPerOrder());
        map.put("limitPerIdcard", tt.getLimitPerIdcard());
        map.put("limitScope", tt.getLimitScope());
        map.put("status", tt.getStatus());
        map.put("sort", tt.getSort());
        map.put("version", tt.getVersion());
        return map;
    }

    private String operatorName(Long adminId) {
        AdminUser user = adminUserMapper.selectById(adminId);
        if (user == null) {
            return null;
        }
        return user.getNickname() != null ? user.getNickname() : user.getUsername();
    }

    private LocalDateTime parseOpt(String value) {
        return value == null || value.isBlank() ? null
                : LocalDateTime.parse(value, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }
}
