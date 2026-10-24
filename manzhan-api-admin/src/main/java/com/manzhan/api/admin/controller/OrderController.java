package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.dto.order.OrderCloseRequest;
import com.manzhan.api.admin.dto.order.OrderExportRequest;
import com.manzhan.api.admin.dto.order.OrderRemarkRequest;
import com.manzhan.api.admin.security.AdminPrincipal;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.admin.entity.AdminUser;
import com.manzhan.domain.admin.entity.ExportTask;
import com.manzhan.domain.admin.mapper.AdminUserMapper;
import com.manzhan.domain.admin.service.ExportTaskService;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.entity.OrderItem;
import com.manzhan.domain.order.service.OrderService;
import com.manzhan.domain.user.entity.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 订单管理（契约 §5.5 ORD-01 ~ ORD-05，ADM-E01/E02/E03/E05/E06/E07）。
 *
 * <p>共 5 个端点：ORD-01 {@code GET /list}、ORD-02 {@code GET /{id}}、
 * ORD-03 {@code POST /{id}/close}、ORD-04 {@code POST /export}、
 * ORD-05 {@code GET /reconcile}。ORD-04 与本类其他路径不重叠，无 Ambiguous mapping。
 *
 * <p>ORD-06 备注（P2）随订单详情编辑落地。phone 检索自 2026-10-24 起开放：
 * 走 {@code user.phone_hash} 的 HMAC 精确匹配（需完整 11 位明文，脱敏串查不到）。
 *
 * <p>⚠️ {@code order} 是 MySQL 保留字：{@link Order} 实体已用
 * {@code @TableName("`order`")} 处理，MyBatis-Plus 生成的 SQL 自动带反引号；
 * 本控制器<b>不手写任何 SQL</b>，取数全部走 {@link OrderService} 的 {@code LambdaQueryWrapper}。
 */
@RestController
@RequestMapping("/api/admin/order")
@Tag(name = "订单管理", description = "订单列表、详情（明细/支付/票券/退款/时间轴）、关闭未支付订单、订单明细导出")
public class OrderController {

    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * 订单明细导出的任务类型。
     *
     * <p>{@code ExportTask.export_type} 注释枚举为
     * {@code ORDER / SIGNUP / VERIFY / SALES / SESSION / REFUND / USER / REDEEM_CODE}，
     * 其中 {@code ORDER} 与订单明细完全对应，无需另造枚举值。
     */
    private static final String EXPORT_TYPE_ORDER = "ORDER";

    /** 并发导出超限（契约 §3.1 `40040`，HTTP 429）；用于把通道实现的 40002 纠正为契约码。 */
    private static final int CODE_EXPORT_CONCURRENT_LIMIT = 40040;

    private final OrderService orderService;
    private final ExportTaskService exportTaskService;
    private final AdminUserMapper adminUserMapper;

    public OrderController(OrderService orderService, ExportTaskService exportTaskService,
                           AdminUserMapper adminUserMapper) {
        this.orderService = orderService;
        this.exportTaskService = exportTaskService;
        this.adminUserMapper = adminUserMapper;
    }

    /** ORD-01 订单列表（多条件；昵称/脱敏手机号回填）。 */
    @GetMapping("/list")
    @PreAuthorize("@admAuth.has('adm:order:view')")
    @Operation(summary = "订单列表",
            description = "orderNo 精确 / phone 完整手机号（HMAC 精确匹配）/ status / eventId / "
                    + "金额区间（分）/ 时间范围")
    public R<PageResult<Map<String, Object>>> list(
            @RequestParam(required = false) String orderNo,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String payType,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime startTime,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime endTime,
            @RequestParam(required = false) Long minAmount,
            @RequestParam(required = false) Long maxAmount,
            PageQuery query) {
        var page = orderService.pageOrders(orderNo, userId, eventId, status, payType,
                startTime, endTime, minAmount, maxAmount, phone, query);
        List<Order> records = page.getRecords();
        Map<Long, User> users = orderService.usersByIds(
                records.stream().map(Order::getUserId).toList());
        List<Map<String, Object>> list = new ArrayList<>();
        for (Order o : records) {
            Map<String, Object> m = new HashMap<>();
            m.put("id", o.getId());
            m.put("orderNo", o.getOrderNo());
            m.put("userId", o.getUserId());
            User u = users.get(o.getUserId());
            m.put("userNo", u == null ? null : u.getUserNo());
            m.put("nickname", u == null ? null : u.getNickname());
            m.put("phoneMask", u == null ? null : u.getPhoneMask());
            m.put("eventId", o.getEventId());
            m.put("totalAmount", o.getTotalAmount());
            m.put("discountAmount", o.getDiscountAmount());
            m.put("payAmount", o.getPayAmount());
            m.put("paidAmount", o.getPaidAmount());
            m.put("refundedAmount", o.getRefundedAmount());
            m.put("itemCount", o.getItemCount());
            m.put("ticketCount", o.getTicketCount());
            m.put("status", o.getStatus());
            m.put("payType", o.getPayType());
            m.put("payTime", o.getPayTime());
            m.put("expireTime", o.getExpireTime());
            m.put("closeTime", o.getCloseTime());
            m.put("createdAt", o.getCreatedAt());
            list.add(m);
        }
        return R.ok(PageResult.of(list, page.getTotal(), page.getCurrent(), page.getSize()));
    }

    /**
     * ORD-02 订单详情（聚合）。
     *
     * <p><b>出参经白名单投影</b>（2026-10-24）：{@code orderService.orderDetail} 直出
     * {@code Ticket} / {@code PaymentRecord} 实体，其中
     * <ul>
     *   <li>{@code Ticket.qrToken} —— 票券<b>真签名</b>，拿去就能生成可核销二维码；</li>
     *   <li>{@code PaymentRecord.openid / callbackContent / notifyId} ——
     *       微信用户标识与支付回调原文（PII）。</li>
     * </ul>
     * 安卓值班台（「我要查 → 订单查询」）接入后，等价于「人手一台能出码的设备」，
     * 故在此统一剔除。管理端 web 只用 {@code transactionId}（微信交易号），字段是子集，行为不变。
     */
    @GetMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:order:view')")
    @Operation(summary = "订单详情",
            description = "一次返回 order/items/payments/tickets/refunds/timeline；"
                    + "票券不含 qrToken、支付流水不含 openid 与回调原文")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        return R.ok(redactAggregate(orderService.orderDetail(id)));
    }

    /**
     * 订单详情聚合体的出参投影：只剔敏感字段，不改结构、不改字段名。
     *
     * <p>刻意<b>不</b>改成「白名单重建每个实体」：管理端 web 已经按当前字段集写了
     * 类型定义（{@code api/order.ts}），重建白名单等于把两侧耦合拉满，
     * 后续后端加一个展示字段就要同步改前端类型。剔除法是单向的 —— 少什么一目了然。
     */
    private static Map<String, Object> redactAggregate(Map<String, Object> raw) {
        Map<String, Object> out = new LinkedHashMap<>(raw);

        // 票券：去掉真签名与签名版本号（客户端要展示的是票号与状态，二维码另走专用出码端点）
        out.put("tickets", ((List<?>) raw.getOrDefault("tickets", List.of())).stream()
                .map(o -> {
                    if (!(o instanceof com.manzhan.domain.ticket.entity.Ticket t)) {
                        return o;
                    }
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", t.getId());
                    m.put("ticketNo", t.getTicketNo());
                    m.put("userId", t.getUserId());
                    m.put("orderId", t.getOrderId());
                    m.put("eventId", t.getEventId());
                    m.put("sessionId", t.getSessionId());
                    m.put("ticketTypeName", t.getTicketTypeName());
                    m.put("sessionName", t.getSessionName());
                    m.put("ticketCategory", t.getTicketCategory());
                    m.put("realnameMask", t.getRealnameMask());
                    m.put("usedCount", t.getUsedCount());
                    m.put("entryLimit", t.getEntryLimit());
                    m.put("status", t.getStatus());
                    m.put("voidReason", t.getVoidReason());
                    m.put("voidTime", t.getVoidTime());
                    m.put("firstVerifyTime", t.getFirstVerifyTime());
                    m.put("usedAt", t.getUsedAt());
                    m.put("expireTime", t.getExpireTime());
                    m.put("source", t.getSource());
                    return (Object) m;
                })
                .toList());

        // 支付流水：去掉 openid / 回调原文 / 通知 id（对账只需要商户单号与微信交易号）
        out.put("payments", ((List<?>) raw.getOrDefault("payments", List.of())).stream()
                .map(o -> {
                    if (!(o instanceof com.manzhan.domain.order.entity.PaymentRecord p)) {
                        return o;
                    }
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", p.getId());
                    m.put("orderNo", p.getOrderNo());
                    m.put("outTradeNo", p.getOutTradeNo());
                    m.put("transactionId", p.getTransactionId());
                    m.put("amount", p.getAmount());
                    m.put("payType", p.getPayType());
                    m.put("status", p.getStatus());
                    m.put("tradeState", p.getTradeState());
                    m.put("bankType", p.getBankType());
                    m.put("callbackTime", p.getCallbackTime());
                    return (Object) m;
                })
                .toList());

        return out;
    }

    /** ORD-03 关闭未支付订单（释放锁定库存）。 */
    @PostMapping("/{id}/close")
    @PreAuthorize("@admAuth.has('adm:order:close')")
    @OperationLog(module = "订单管理", action = "关闭订单", targetType = "order")
    @Operation(summary = "关闭订单", description = "仅 PENDING_PAY；已支付走退款；释放锁定库存并写流水；幂等")
    public R<Map<String, Object>> close(@PathVariable Long id,
                                        @Valid @RequestBody OrderCloseRequest request) {
        Order order = orderService.closeOrder(SecurityUtils.currentPrincipal().adminId(), id,
                request.reason());
        return R.ok(Map.of("id", order.getId(), "status", order.getStatus(),
                "closeTime", order.getCloseTime()));
    }

    /**
     * ORD-06 追加客服内部备注（ADM-E08）。
     *
     * <p>追加不覆盖：每条备注带「时间戳 + 操作人」独立成行；单条 ≤200 字；整段超 500 字返回 40002。
     * 操作人昵称由 {@link AdminUserMapper} 查得（回退账号）。
     */
    @PostMapping("/{id}/remark")
    @PreAuthorize("@admAuth.has('adm:order:remark')")
    @OperationLog(module = "订单管理", action = "追加订单备注", targetType = "order")
    @Operation(summary = "追加订单备注", description = "追加不覆盖，带时间戳与操作人；单条≤200字；整段≤500字")
    public R<Map<String, Object>> remark(@PathVariable Long id,
                                         @Valid @RequestBody OrderRemarkRequest request) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        String operatorName = operatorName(principal.adminId());
        Order order = orderService.appendAdminRemark(principal.adminId(), operatorName, id,
                request.remark());
        return R.ok(Map.of("id", order.getId(), "adminRemark", order.getAdminRemark()));
    }

    /**
     * ORD-05 订单与支付流水比对差异单（ADM-E06，只读）。
     *
     * <p>差异三类：有订单无流水 / 金额不一致 / 有流水无订单（见 {@link OrderService#reconcile}）。
     * 时间默认按当日（Asia/Shanghai），跨度上限 31 天；不写任何表。
     */
    @GetMapping("/reconcile")
    @PreAuthorize("@admAuth.has('adm:order:reconcile')")
    @Operation(summary = "订单支付流水对账", description = "startTime/endTime 格式 yyyy-MM-dd HH:mm:ss；默认当日；差异单分页返回")
    public R<PageResult<Map<String, Object>>> reconcile(
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime startTime,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime endTime,
            PageQuery query) {
        return R.ok(orderService.reconcile(startTime, endTime, query));
    }

    // ==================== 导出（ORD-04） ====================

    /**
     * ORD-04：导出订单明细（异步任务 + 操作人水印）。
     *
     * <p>请求体即列表页当前的筛选条件，原样写入 {@code export_task.params}
     * （同时作为 5 分钟幂等键的一部分），保证「列表页看到的 = 导出的」。
     * 同步返回 {@code taskId}；进度与下载地址走
     * {@code GET /report/export-tasks/{taskId}}。
     *
     * <p><b>导出通道</b>：与 RPT-05 / MKT-08 一致，交由 {@link ExportTaskService}
     * （{@code export_type = ORDER}）统一做「异步 + 水印 + 同账号并发限流 1 + 5 分钟幂等」。
     */
    @PostMapping("/export")
    @PreAuthorize("@admAuth.has('adm:order:export')")
    @OperationLog(module = "订单管理", action = "导出订单明细", targetType = "order")
    @Operation(summary = "导出订单明细", description = "异步任务，同步返回 taskId；CSV 带操作人水印")
    public R<Map<String, Object>> export(@Valid @RequestBody OrderExportRequest request) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        LocalDateTime startTime = parseOpt(request.startTime());
        LocalDateTime endTime = parseOpt(request.endTime());

        // 先取数再建任务：行数越界时直接拒绝，不留一条注定失败的 QUEUED 任务
        List<Order> orders = orderService.listForExport(
                request.orderNo(), request.userId(), request.eventId(), request.status(),
                request.payType(), startTime, endTime, request.minAmount(), request.maxAmount());

        ExportTask task = createExportTask(principal, EXPORT_TYPE_ORDER,
                paramsJson(request), request.fileName(), params -> orderRows(orders));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("taskId", task.getTaskId());
        data.put("taskStatus", task.getStatus());
        // 行数在提交前已确定，可直接给出（契约 RPT-05 的 estimatedRows）
        data.put("estimatedRows", orders.size());
        data.put("async", true);
        return R.ok(data);
    }

    /** 导出行：首行为表头，其后每行一张订单，末列汇总该订单的票种明细。 */
    private List<List<String>> orderRows(List<Order> orders) {
        Map<Long, User> users = orderService.usersByIds(
                orders.stream().map(Order::getUserId).toList());
        Map<Long, List<OrderItem>> items = orderService.itemsByOrderIds(
                orders.stream().map(Order::getId).toList());

        List<List<String>> rows = new ArrayList<>(orders.size() + 1);
        rows.add(List.of("订单号", "订单ID", "用户ID", "用户编号", "昵称", "活动ID",
                "订单总额(分)", "优惠金额(分)", "应付金额(分)", "实付金额(分)", "已退金额(分)",
                "票券数量", "状态", "支付方式", "支付时间", "关单时间",
                "联系人", "联系手机", "用户备注", "客服备注", "下单时间", "票种明细"));
        for (Order order : orders) {
            User user = users.get(order.getUserId());
            rows.add(List.of(
                    nvl(order.getOrderNo()),
                    order.getId() == null ? "" : String.valueOf(order.getId()),
                    order.getUserId() == null ? "" : String.valueOf(order.getUserId()),
                    user == null ? "" : nvl(user.getUserNo()),
                    user == null ? "" : nvl(user.getNickname()),
                    order.getEventId() == null ? "" : String.valueOf(order.getEventId()),
                    cents(order.getTotalAmount()),
                    cents(order.getDiscountAmount()),
                    cents(order.getPayAmount()),
                    cents(order.getPaidAmount()),
                    cents(order.getRefundedAmount()),
                    String.valueOf(order.getItemCount() == null ? 0 : order.getItemCount()),
                    nvl(order.getStatus()),
                    nvl(order.getPayType()),
                    order.getPayTime() == null ? "" : order.getPayTime().format(DATETIME),
                    order.getCloseTime() == null ? "" : order.getCloseTime().format(DATETIME),
                    nvl(order.getContactName()),
                    nvl(order.getContactPhoneMask()),
                    nvl(order.getUserRemark()),
                    nvl(order.getAdminRemark()),
                    order.getCreatedAt() == null ? "" : order.getCreatedAt().format(DATETIME),
                    itemSummary(items.get(order.getId()))));
        }
        return rows;
    }

    /** 票种明细列：形如「普通票×2；VIP票×1」。 */
    private String itemSummary(List<OrderItem> items) {
        if (items == null || items.isEmpty()) {
            return "";
        }
        return items.stream()
                .map(item -> (item.getTicketTypeName() == null ? "未命名票种" : item.getTicketTypeName())
                        + "×" + (item.getQuantity() == null ? 0 : item.getQuantity()))
                .collect(Collectors.joining("；"));
    }

    // ==================== 内部工具 ====================

    /**
     * 创建导出任务，并把通道的并发限流错误码纠正为契约码。
     *
     * <p>{@code ExportTaskService#createTask} 当前对「同账号并发导出 > 1」抛出
     * {@code 40002}；契约 §3.1 规定该场景应返回 {@code 40040}（HTTP 429）。
     * 由于 {@link ExportTaskService} 保持 P0 实现不变，此处在调用侧做一次码值映射。
     */
    private ExportTask createExportTask(AdminPrincipal principal, String exportType,
                                        String paramsJson, String fileName,
                                        Function<String, List<List<String>>> rowsProvider) {
        try {
            return exportTaskService.createTask(principal.adminId(), principal.username(),
                    exportType, paramsJson, fileName, rowsProvider);
        } catch (BizException e) {
            if (e.getCode() == 40002) {
                throw new BizException(CODE_EXPORT_CONCURRENT_LIMIT, 429, e.getMessage());
            }
            throw e;
        }
    }

    /** 导出任务的筛选参数快照（同时作为 5 分钟幂等键的一部分）：只做 JSON 转义，不拼 SQL。 */
    private String paramsJson(OrderExportRequest request) {
        return "{\"orderNo\":" + quote(request.orderNo())
                + ",\"userId\":" + request.userId()
                + ",\"eventId\":" + request.eventId()
                + ",\"status\":" + quote(request.status())
                + ",\"payType\":" + quote(request.payType())
                + ",\"startTime\":" + quote(request.startTime())
                + ",\"endTime\":" + quote(request.endTime())
                + ",\"minAmount\":" + request.minAmount()
                + ",\"maxAmount\":" + request.maxAmount() + "}";
    }

    private String quote(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder(value.length() + 2);
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c);
            }
        }
        return sb.append('"').toString();
    }

    private String nvl(String value) {
        return value == null ? "" : value;
    }

    /** 操作人昵称（回退账号），用于 ORD-06 备注留痕；与 TicketTypeController.operatorName 同法。 */
    private String operatorName(Long adminId) {
        if (adminId == null) {
            return null;
        }
        AdminUser user = adminUserMapper.selectById(adminId);
        if (user == null) {
            return null;
        }
        return user.getNickname() != null ? user.getNickname() : user.getUsername();
    }

    private String cents(Long amount) {
        return amount == null ? "0" : String.valueOf(amount);
    }

    /** 可选时间解析：空串 / null 视为不传。 */
    private LocalDateTime parseOpt(String value) {
        return value == null || value.isBlank() ? null : LocalDateTime.parse(value, DATETIME);
    }
}
