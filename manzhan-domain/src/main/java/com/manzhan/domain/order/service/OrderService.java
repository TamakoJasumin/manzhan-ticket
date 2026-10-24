package com.manzhan.domain.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.constant.GlobalConstants;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.crypto.SensitiveCrypto;
import com.manzhan.domain.event.service.StockService;
import com.manzhan.domain.marketing.service.CouponDeductService;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.entity.OrderItem;
import com.manzhan.domain.order.entity.PaymentRecord;
import com.manzhan.domain.order.entity.RefundApply;
import com.manzhan.domain.order.error.OrderErrorCode;
import com.manzhan.domain.order.mapper.OrderItemMapper;
import com.manzhan.domain.order.mapper.OrderMapper;
import com.manzhan.domain.order.mapper.PaymentRecordMapper;
import com.manzhan.domain.order.mapper.RefundApplyMapper;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import com.manzhan.domain.user.entity.User;
import com.manzhan.domain.user.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 订单查询与管理（ORD-01 ~ ORD-05，ADM-E01 ~ E03/E05/E06/E07）。
 *
 * <p>ORD-04（导出）的<b>取数</b>也收敛在此（{@link #listForExport} / {@link #itemsByOrderIds}）：
 * 原先为避开跨批次写冲突单独开过影子服务，现已合并进本类（行为不变）。
 *
 * <p><b>读取策略</b>：共享单库，管理端经 manzhan-domain Service 直读（契约 §4.5 说明）。
 * 列表的昵称/脱敏手机号由 user 表批量回填（phone 检索需 HMAC，待密钥配置落地，TODO）。
 *
 * <p><b>关单释放库存</b>（BR-STK-004）：PENDING_PAY → CLOSED 时按明细数量
 * 释放 ticket_type.locked_stock，并写 stock_adjust_log（UNLOCK / CANCEL 来源）。
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    /** ORD-05 差异类型：订单已支付但无支付成功流水 */
    public static final String DIFF_ORDER_WITHOUT_PAYMENT = "ORDER_WITHOUT_PAYMENT";

    /** ORD-05 差异类型：订单实付金额与流水累计金额不一致 */
    public static final String DIFF_AMOUNT_MISMATCH = "AMOUNT_MISMATCH";

    /** ORD-04 单次导出行数上限（超出引导用户缩小筛选范围，防止打爆内存与 CSV 体积） */
    private static final long MAX_EXPORT_ROWS = 20000L;

    /** ORD-04 明细批量查询的分段大小：避免 IN 子句过长（MySQL max_allowed_packet / 参数上限） */
    private static final int CHUNK_SIZE = 500;

    /** ORD-06 客服内部备注（admin_remark）字段长度上限（DDL：VARCHAR(500)） */
    private static final int ADMIN_REMARK_MAX_LENGTH = 500;

    /** ORD-06 备注追加行的操作时间格式 */
    private static final DateTimeFormatter REMARK_DATETIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** ORD-05 差异类型：有支付成功流水但订单缺失 / 尚未支付 */
    public static final String DIFF_PAYMENT_WITHOUT_ORDER = "PAYMENT_WITHOUT_ORDER";

    /** 支付流水「支付成功」状态（payment_record.status） */
    private static final String PAY_STATUS_SUCCESS = "SUCCESS";

    /** 计入对账的订单状态：均发生过真实收款（含退款与已完成） */
    private static final List<String> PAID_ORDER_STATUSES = List.of(
            Order.STATUS_PAID, Order.STATUS_REFUND_APPLYING, Order.STATUS_REFUNDED,
            Order.STATUS_COMPLETED);

    /** ORD-05 单次对账允许的最大时间跨度（天），防止无界扫描 */
    private static final long MAX_RECONCILE_DAYS = 31L;

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final PaymentRecordMapper paymentRecordMapper;
    private final RefundApplyMapper refundApplyMapper;
    private final TicketMapper ticketMapper;
    private final UserMapper userMapper;
    private final StockService stockService;
    private final CouponDeductService couponDeductService;
    private final SensitiveCrypto sensitiveCrypto;

    public OrderService(OrderMapper orderMapper,
                        OrderItemMapper orderItemMapper,
                        PaymentRecordMapper paymentRecordMapper,
                        RefundApplyMapper refundApplyMapper,
                        TicketMapper ticketMapper,
                        UserMapper userMapper,
                        StockService stockService,
                        CouponDeductService couponDeductService,
                        SensitiveCrypto sensitiveCrypto) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.paymentRecordMapper = paymentRecordMapper;
        this.refundApplyMapper = refundApplyMapper;
        this.ticketMapper = ticketMapper;
        this.userMapper = userMapper;
        this.stockService = stockService;
        this.couponDeductService = couponDeductService;
        this.sensitiveCrypto = sensitiveCrypto;
    }

    // ==================== 查询（ORD-01/02） ====================

    /**
     * ORD-01：订单分页（多条件）。
     *
     * <p>保留这份 9 参重载只为不打断既有调用方（{@code ReportController#sessions} 等）；
     * 手机号检索见 {@link #pageOrders(String, Long, Long, String, String, LocalDateTime,
     * LocalDateTime, Long, Long, String, PageQuery)}。
     */
    public Page<Order> pageOrders(String orderNo, Long userId, Long eventId, String status,
                                  String payType, LocalDateTime startTime, LocalDateTime endTime,
                                  Long minAmount, Long maxAmount, PageQuery query) {
        return pageOrders(orderNo, userId, eventId, status, payType, startTime, endTime,
                minAmount, maxAmount, null, query);
    }

    /**
     * ORD-01：订单分页（多条件 + 手机号）。
     *
     * <p><b>为什么手机号只能精确匹配</b>：{@code user.phone_cipher} 是 AES-GCM 密文，
     * 无法 LIKE；检索走 {@code user.phone_hash} = {@code HMAC-SHA256(domain + 手机号)}，
     * 哈希是单向的，只有「输入完整明文 → 算出同一个 hash」这一条路。
     * 因此前端必须传<b>完整 11 位手机号</b>，脱敏串（{@code 138****8888}）和
     * 后四位模糊匹配都查不到 —— 这不是实现偷懒，是加密存储的必然结果。
     *
     * <p><b>双域兼容</b>：运行时唯一写入口是 {@code UserAccountService#bindPhone}，
     * 用 {@link SensitiveCrypto#HASH_DOMAIN_PHONE}（{@code "phone"}）；而 2026-10-23 重建的
     * 演示数据集（1 万用户）由脚本按 {@code "phone:"} 生成。两个值一起 IN，
     * 既不用重灌演示库，也不影响真实库（真实库只会命中前者）。
     *
     * <p><b>查无此人时返回空页</b>，<b>不能</b>回落成「不加条件」：那等于把全量订单
     * 送给一个查不到人的输入框，是最危险的一种「友善降级」。
     *
     * @param phone 完整手机号（可含空格）；空白 = 不做手机号过滤
     */
    public Page<Order> pageOrders(String orderNo, Long userId, Long eventId, String status,
                                  String payType, LocalDateTime startTime, LocalDateTime endTime,
                                  Long minAmount, Long maxAmount, String phone, PageQuery query) {
        LambdaQueryWrapper<Order> wrapper = new LambdaQueryWrapper<>();
        if (orderNo != null && !orderNo.isBlank()) {
            wrapper.eq(Order::getOrderNo, orderNo);
        }
        if (userId != null) {
            wrapper.eq(Order::getUserId, userId);
        }
        if (phone != null && !phone.isBlank()) {
            List<Long> ownerIds = userIdsByPhoneHash(phone);
            if (ownerIds.isEmpty()) {
                return Page.of(query.normalizedPageNum(), query.normalizedPageSize());
            }
            wrapper.in(Order::getUserId, ownerIds);
        }
        if (eventId != null) {
            wrapper.eq(Order::getEventId, eventId);
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(Order::getStatus, status);
        }
        if (payType != null && !payType.isBlank()) {
            wrapper.eq(Order::getPayType, payType);
        }
        if (startTime != null) {
            wrapper.ge(Order::getCreatedAt, startTime);
        }
        if (endTime != null) {
            wrapper.le(Order::getCreatedAt, endTime);
        }
        if (minAmount != null) {
            wrapper.ge(Order::getPayAmount, minAmount);
        }
        if (maxAmount != null) {
            wrapper.le(Order::getPayAmount, maxAmount);
        }
        wrapper.orderByDesc(Order::getCreatedAt).orderByDesc(Order::getId);
        return orderMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    /**
     * 手机号 → 归属用户 id（HMAC 精确匹配；双域兼容见 {@link #pageOrders} 注释）。
     *
     * <p>只 select {@code id}：本方法的目的仅是拿到过滤条件，不需要把用户行读进内存，
     * 更不应该顺手把 {@code phone_cipher} 带到调用栈上层。
     */
    private List<Long> userIdsByPhoneHash(String phone) {
        String normalized = phone.replaceAll("\\s", "");
        String current = sensitiveCrypto.hash(normalized, SensitiveCrypto.HASH_DOMAIN_PHONE);
        String legacy = sensitiveCrypto.hash(normalized, SensitiveCrypto.HASH_DOMAIN_PHONE_LEGACY);
        return userMapper.selectList(new LambdaQueryWrapper<User>()
                        .select(User::getId)
                        .in(User::getPhoneHash, List.of(current, legacy)))
                .stream()
                .map(User::getId)
                .toList();
    }

    /** 批量回填用户昵称 / 脱敏手机号，key = userId。 */
    public Map<Long, User> usersByIds(List<Long> userIds) {
        List<Long> distinct = userIds.stream().distinct().toList();
        if (distinct.isEmpty()) {
            return Map.of();
        }
        return userMapper.selectBatchIds(distinct).stream()
                .collect(Collectors.toMap(User::getId, u -> u));
    }

    public Order requireOrder(Long id) {
        Order order = orderMapper.selectById(id);
        if (order == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return order;
    }

    /** ORD-02：详情聚合（一次取齐 items / payments / tickets / refunds）。 */
    public Map<String, Object> orderDetail(Long id) {
        Order order = requireOrder(id);
        List<OrderItem> items = orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, id));
        List<PaymentRecord> payments = paymentRecordMapper.selectList(
                new LambdaQueryWrapper<PaymentRecord>().eq(PaymentRecord::getOrderId, id));
        List<Ticket> tickets = ticketMapper.selectList(
                new LambdaQueryWrapper<Ticket>().eq(Ticket::getOrderId, id));
        List<RefundApply> refunds = refundApplyMapper.selectList(
                new LambdaQueryWrapper<RefundApply>().eq(RefundApply::getOrderId, id));
        // 简版时间轴：状态字段时间列直接映射（操作日志时间轴待 admin_operation_log 关联落地）
        var timeline = new java.util.ArrayList<Map<String, Object>>();
        timeline.add(Map.of("time", order.getCreatedAt(), "event", "创建订单", "operator", "用户"));
        if (order.getPayTime() != null) {
            timeline.add(Map.of("time", order.getPayTime(), "event", "支付成功", "operator", "系统"));
        }
        if (order.getCloseTime() != null) {
            timeline.add(Map.of("time", order.getCloseTime(), "event", "订单关闭",
                    "operator", "系统/运营", "remark", order.getCloseReason()));
        }
        if (order.getFinishTime() != null) {
            timeline.add(Map.of("time", order.getFinishTime(), "event", "订单完成", "operator", "系统"));
        }
        return Map.of(
                "order", order,
                "items", items,
                "payments", payments,
                "tickets", tickets,
                "refunds", refunds,
                "timeline", timeline
        );
    }

    // ==================== 管理（ORD-06 追加客服备注） ====================

    /**
     * ORD-06：追加客服内部备注（{@code order.admin_remark}，<b>追加不覆盖</b>）。
     *
     * <p>每条备注占一行，格式：
     * <pre>[yyyy-MM-dd HH:mm:ss 操作人昵称(id=1001)] &lt;备注正文&gt;</pre>
     * 时间取服务器（Asia/Shanghai）墙上时间；正文超 200 字由 DTO {@code @Size} 拦截。
     *
     * <p><b>长度守卫</b>：{@code admin_remark} 为 {@code VARCHAR(500)}。追加后整段长度
     * {@code > 500} 时<b>拒绝</b>（返回 40002），<b>不静默截断</b>——「追加不覆盖」的语义
     * 要求历史不可丢。计算：{@code newValue = (old 空 ? "" : old + "\n") + entry}。
     *
     * <p><b>落库方式</b>：用 {@link LambdaUpdateWrapper#set} 而非 {@code updateById(entity)}
     * ——既遵循项目「null 清空走 set」的纪律，也可显式同时刷新 {@code updated_by}。
     *
     * @param operatorId   操作人 admin_user.id
     * @param operatorName 操作人昵称（回退账号；由控制器查出后传入）
     * @param orderId      订单 ID（不存在抛 40050）
     * @param remark       备注正文（经 DTO 校验非空且 ≤200 字）
     * @return 最新订单对象（{@code adminRemark} 为追加后的整段文本）
     */
    @Transactional
    public Order appendAdminRemark(Long operatorId, String operatorName, Long orderId, String remark) {
        Order order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        String name = operatorName == null ? "" : operatorName;
        String entry = "[" + LocalDateTime.now().format(REMARK_DATETIME)
                + " " + name + "(id=" + operatorId + ")] " + remark.trim();
        String old = order.getAdminRemark();
        String newValue = (old == null || old.isBlank()) ? entry : old + "\n" + entry;
        if (newValue.length() > ADMIN_REMARK_MAX_LENGTH) {
            throw new BizException(40002,
                    "客服内部备注已达长度上限（" + ADMIN_REMARK_MAX_LENGTH + " 字），请清理后再追加");
        }
        orderMapper.update(null, new LambdaUpdateWrapper<Order>()
                .eq(Order::getId, orderId)
                .set(Order::getAdminRemark, newValue)
                .set(Order::getUpdatedBy, operatorId));
        order.setAdminRemark(newValue);
        order.setUpdatedBy(operatorId);
        return order;
    }

    // ==================== 对账（ORD-05，ADM-E06） ====================

    /**
     * ORD-05：订单与支付流水比对，产出<b>差异单</b>（只读，不写任何表）。
     *
     * <p>比对口径（两侧均按 {@code Asia/Shanghai} 时间，左闭右开 {@code [start, end)}）：
     * <ul>
     *   <li>订单侧：状态 ∈ {@code PAID/REFUND_APPLYING/REFUNDED/COMPLETED}，按 {@code pay_time} 取；</li>
     *   <li>流水侧：状态 = {@code SUCCESS}，按 {@code callback_time} 取，按 {@code order_id} 汇总；</li>
     *   <li>{@code ORDER_WITHOUT_PAYMENT}：订单已支付但无成功支付流水；</li>
     *   <li>{@code AMOUNT_MISMATCH}：两侧笔数存在但累计金额不相等（含部分多笔合并支付）；</li>
     *   <li>{@code PAYMENT_WITHOUT_ORDER}：有成功流水但订单不存在 / 未处于已支付状态。</li>
     * </ul>
     *
     * <p><b>为什么不用 SQL JOIN</b>：差异本质是「两侧集合差」而非表连接；
     * 在应用层做一次全量比对可读性更好，也避免把保留字 {@code `order`} 嵌进复杂 SQL。
     * 为防止无界扫描，时间跨度强制 ≤ 31 天（未传起止时间时默认取当日）。
     *
     * @param startTime 起始时间（含），为 null 时取当日 00:00:00
     * @param endTime   结束时间（不含），为 null 时取次日 00:00:00
     * @param query     分页参数，差异单为内存分页（total 为本批次差异总数）
     */
    public PageResult<Map<String, Object>> reconcile(LocalDateTime startTime, LocalDateTime endTime,
                                                     PageQuery query) {
        LocalDateTime from = startTime;
        LocalDateTime to = endTime;
        if (from == null && to == null) {
            LocalDate today = LocalDate.now(ZoneId.of(GlobalConstants.ZONE_ASIA_SHANGHAI));
            from = today.atStartOfDay();
            to = from.plusDays(1);
        }
        if (from == null || to == null) {
            throw new BizException(40002, "起止时间必须成对提供");
        }
        if (!to.isAfter(from)) {
            throw new BizException(40002, "结束时间必须晚于开始时间");
        }
        if (from.plusDays(MAX_RECONCILE_DAYS).isBefore(to)) {
            throw new BizException(40002, "对账时间范围不得超过 " + MAX_RECONCILE_DAYS + " 天");
        }

        List<Order> orders = orderMapper.selectList(new LambdaQueryWrapper<Order>()
                .in(Order::getStatus, PAID_ORDER_STATUSES)
                .ge(Order::getPayTime, from)
                .lt(Order::getPayTime, to));
        List<PaymentRecord> payments = paymentRecordMapper.selectList(
                new LambdaQueryWrapper<PaymentRecord>()
                        .eq(PaymentRecord::getStatus, PAY_STATUS_SUCCESS)
                        .ge(PaymentRecord::getCallbackTime, from)
                        .lt(PaymentRecord::getCallbackTime, to));

        Map<Long, Order> orderById = orders.stream()
                .collect(Collectors.toMap(Order::getId, order -> order, (a, b) -> a));
        Map<Long, List<PaymentRecord>> paysByOrderId = payments.stream()
                .collect(Collectors.groupingBy(PaymentRecord::getOrderId));

        List<DiffRow> rows = new ArrayList<>();
        // ① 订单侧：缺流水 / 金额不一致
        for (Order order : orders) {
            List<PaymentRecord> pays = paysByOrderId.getOrDefault(order.getId(), List.of());
            long paySum = pays.stream()
                    .mapToLong(p -> p.getAmount() == null ? 0L : p.getAmount()).sum();
            long orderAmount = order.getPaidAmount() == null ? 0L : order.getPaidAmount();
            if (pays.isEmpty()) {
                rows.add(new DiffRow(order.getPayTime(), diffRow(DIFF_ORDER_WITHOUT_PAYMENT,
                        order, pays, paySum, "订单已支付但缺少支付成功流水")));
            } else if (paySum != orderAmount) {
                rows.add(new DiffRow(order.getPayTime(), diffRow(DIFF_AMOUNT_MISMATCH,
                        order, pays, paySum,
                        "订单实付金额与支付流水累计金额不一致（差额 "
                                + (paySum - orderAmount) + " 分）")));
            }
        }
        // ② 流水侧：有流水但订单缺失 / 未处于已支付状态
        for (Map.Entry<Long, List<PaymentRecord>> entry : paysByOrderId.entrySet()) {
            if (orderById.containsKey(entry.getKey())) {
                continue;
            }
            List<PaymentRecord> pays = entry.getValue();
            long paySum = pays.stream()
                    .mapToLong(p -> p.getAmount() == null ? 0L : p.getAmount()).sum();
            rows.add(new DiffRow(pays.get(0).getCallbackTime(),
                    diffRow(DIFF_PAYMENT_WITHOUT_ORDER, null, pays, paySum,
                            "存在支付成功流水但订单不存在或尚未支付")));
        }

        rows.sort(Comparator.comparing(DiffRow::sortTime,
                Comparator.nullsLast(Comparator.reverseOrder())));
        long total = rows.size();
        long pageNum = query.normalizedPageNum();
        long pageSize = query.normalizedPageSize();
        long offset = Math.min((pageNum - 1) * pageSize, total);
        long limit = Math.min(pageSize, total - offset);
        List<Map<String, Object>> list = rows.subList((int) offset, (int) (offset + limit))
                .stream().map(DiffRow::row).toList();
        return PageResult.of(list, total, pageNum, pageSize);
    }

    /** 组装一行差异单明细（金额为「分」）。 */
    private Map<String, Object> diffRow(String diffType, Order order, List<PaymentRecord> pays,
                                        long paySum, String description) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("diffType", diffType);
        row.put("description", description);
        row.put("orderId", order == null ? (pays.isEmpty() ? null : pays.get(0).getOrderId())
                : order.getId());
        row.put("orderNo", order == null ? (pays.isEmpty() ? null : pays.get(0).getOrderNo())
                : order.getOrderNo());
        row.put("orderStatus", order == null ? null : order.getStatus());
        row.put("userId", order == null ? (pays.isEmpty() ? null : pays.get(0).getUserId())
                : order.getUserId());
        row.put("eventId", order == null ? null : order.getEventId());
        row.put("payType", order == null ? null : order.getPayType());
        row.put("payTime", order == null ? null : order.getPayTime());
        row.put("orderAmount", order == null ? 0L
                : (order.getPaidAmount() == null ? 0L : order.getPaidAmount()));
        row.put("paymentAmount", paySum);
        row.put("diffAmount", paySum - (order == null ? 0L
                : (order.getPaidAmount() == null ? 0L : order.getPaidAmount())));
        row.put("paymentCount", pays.size());
        row.put("outTradeNos", pays.stream().map(PaymentRecord::getOutTradeNo)
                .filter(java.util.Objects::nonNull).collect(Collectors.joining(",")));
        row.put("transactionIds", pays.stream().map(PaymentRecord::getTransactionId)
                .filter(java.util.Objects::nonNull).collect(Collectors.joining(",")));
        row.put("callbackTime", pays.isEmpty() ? null : pays.get(0).getCallbackTime());
        return row;
    }

    /** 差异单行 + 排序键（本地 record，仅用于对账方法内部的排序）。 */
    private record DiffRow(LocalDateTime sortTime, Map<String, Object> row) {
    }

    // ==================== 导出取数（ORD-04，ADM-E05） ====================

    /**
     * ORD-04：按列表页筛选条件取全部订单（<b>不分页</b>）。
     *
     * <p>筛选条件与 {@link #pageOrders} 逐一等价（同一字段、同一比较符），
     * 保证「列表页看到的 = 导出的」。
     *
     * <p>⚠️ {@code order} 是 MySQL 保留字：{@link Order} 实体已在
     * {@code @TableName("`order`")} 处加反引号处理，MyBatis-Plus 生成的 SQL
     * 均自动带反引号，故此处不拼接任何 SQL 字符串。
     *
     * @return 订单列表（{@code created_at DESC, id DESC}）
     */
    public List<Order> listForExport(String orderNo, Long userId, Long eventId, String status,
                                     String payType, LocalDateTime startTime, LocalDateTime endTime,
                                     Long minAmount, Long maxAmount) {
        LambdaQueryWrapper<Order> wrapper = new LambdaQueryWrapper<>();
        if (orderNo != null && !orderNo.isBlank()) {
            wrapper.eq(Order::getOrderNo, orderNo);
        }
        if (userId != null) {
            wrapper.eq(Order::getUserId, userId);
        }
        if (eventId != null) {
            wrapper.eq(Order::getEventId, eventId);
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(Order::getStatus, status);
        }
        if (payType != null && !payType.isBlank()) {
            wrapper.eq(Order::getPayType, payType);
        }
        if (startTime != null) {
            wrapper.ge(Order::getCreatedAt, startTime);
        }
        if (endTime != null) {
            wrapper.le(Order::getCreatedAt, endTime);
        }
        if (minAmount != null) {
            wrapper.ge(Order::getPayAmount, minAmount);
        }
        if (maxAmount != null) {
            wrapper.le(Order::getPayAmount, maxAmount);
        }
        wrapper.orderByDesc(Order::getCreatedAt).orderByDesc(Order::getId);

        Long count = orderMapper.selectCount(wrapper);
        if (count != null && count > MAX_EXPORT_ROWS) {
            throw new BizException(40002,
                    "导出行数超过上限（" + MAX_EXPORT_ROWS + " 条），请缩小筛选范围后重试");
        }
        return orderMapper.selectList(wrapper);
    }

    /**
     * ORD-04：批量取订单明细（票种 / 场次 / 数量 / 金额），用于导出时拼「票种明细」列。
     *
     * @param orderIds 订单 ID 列表
     * @return key = orderId，value = 该订单的明细行
     */
    public Map<Long, List<OrderItem>> itemsByOrderIds(Collection<Long> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return Map.of();
        }
        List<Long> distinct = orderIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, List<OrderItem>> result = new HashMap<>();
        for (int from = 0; from < distinct.size(); from += CHUNK_SIZE) {
            int to = Math.min(from + CHUNK_SIZE, distinct.size());
            List<Long> chunk = distinct.subList(from, to);
            for (OrderItem item : orderItemMapper.selectList(
                    new LambdaQueryWrapper<OrderItem>().in(OrderItem::getOrderId, chunk))) {
                if (item.getOrderId() == null) {
                    continue;
                }
                result.computeIfAbsent(item.getOrderId(), k -> new ArrayList<>()).add(item);
            }
        }
        return result;
    }

    // ==================== 管理（ORD-03 关单） ====================

    /**
     * ORD-03：关闭未支付订单。仅 PENDING_PAY；释放锁定库存并写 UNLOCK 流水；幂等。
     *
     * <p>★ 2026-10-15（审查修复 P1-4）：库存释放改走 {@link StockService#release}
     * （DB 条件更新 + Redis 归还 + 流水三件套）。旧实现是「selectById → 改内存 →
     * updateById 整行回写」，四个坑：
     * <ol>
     *   <li>{@code updateById} 返回值未检查，@Version 乐观锁冲突 affected=0 被静默吞
     *       → 库存释放丢失 → <b>永久少卖</b>；</li>
     *   <li>自定义 SQL（lockStock/unlockStock/sellStock）不递增 version，与 updateById
     *       交错时乐观锁<b>检测不到</b> → 丢失更新 → 超卖窗口；</li>
     *   <li>不归还 Redis 预扣 → 关单后最长 5 分钟（对账周期）虚挂售罄，
     *       {@code manzhan.job.enabled=false} 的环境永不修复；</li>
     *   <li>updateById 全列覆盖：selectById 之后管理端改价/改名会被旧值写回。</li>
     * </ol>
     * 且 StockService 类注释已声明「ticket_type 库存三列唯一写入口」纪律 ——
     * 关单绕路属结构性破窗，不是编码偏好。C 端取消（{@code OrderQueryService#cancel}）
     * 早就是正确范式，此处对齐。
     */
    @Transactional
    public Order closeOrder(Long operatorId, Long id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BizException(OrderErrorCode.CLOSE_REASON_REQUIRED);
        }
        Order order = orderMapper.selectById(id);
        if (order == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        if (Order.STATUS_CLOSED.equals(order.getStatus())) {
            return order; // 幂等
        }
        if (!Order.STATUS_PENDING_PAY.equals(order.getStatus())) {
            throw new BizException(OrderErrorCode.PAID_CANNOT_CLOSE);
        }
        // 释放锁定库存（BR-STK-004）：条件更新 + Redis 归还 + 流水，全部收敛在 StockService
        List<OrderItem> items = orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, id));
        for (OrderItem item : items) {
            int quantity = item.getQuantity() == null ? 0 : item.getQuantity();
            if (quantity <= 0) {
                continue;
            }
            stockService.release(item.getTicketTypeId(), quantity, order.getId(), reason);
        }
        order.setStatus(Order.STATUS_CLOSED);
        order.setCloseTime(LocalDateTime.now());
        order.setCloseReason(reason);
        order.setUpdatedBy(operatorId);
        orderMapper.updateById(order);
        // 优惠券回滚（BR-COUPON-007）：订单关闭后释放券（未过期回 UNUSED / 已过期置 EXPIRED）
        couponDeductService.rollbackByOrder(order.getId(), reason);
        return order;
    }

    // ==================== 批次完成（§9 第 14 项 order-completed-batch / 第 4 项 event-finish） ====================

    /**
     * 阻断订单完成的票券状态：还有这两种状态的票，订单就不能判「完成」。
     *
     * <ul>
     *   <li>{@code UNUSED}：未核销（含 VIP 票部分入场、{@code used_count < entry_limit} 的口径）；</li>
     *   <li>{@code TRANSFERRING}：转让进行中（票券冻结，归属未定，结果取决于领取 / 取消 / 超时）。</li>
     * </ul>
     * 其余四种（{@code USED} / {@code EXPIRED} / {@code VOIDED} / {@code TRANSFERRED}）均为终态。
     */
    private static final List<String> OPEN_TICKET_STATUSES =
            List.of(Ticket.STATUS_UNUSED, Ticket.STATUS_TRANSFERRING);

    /**
     * 批次完成订单：订单下票券<b>全部终态</b>且订单仍 {@code PAID} → 置 {@code COMPLETED}
     * 并写 {@code finish_time}（BUSINESS-RULES §2.1 / §3.1.2；§9 第 14 项
     * {@code order-completed-batch}；第 4 项 {@code event-finish} 的
     * 「{@code PAID} 订单批次置 {@code COMPLETED}」副作用<b>复用同一判定</b>，
     * 两个入口对「什么叫完成」必须同口径，否则同一张订单会被两个任务判出两种结果）。
     *
     * <h3>为什么不在 SQL 里做 NOT EXISTS，而是「查票 → Java 分组 → 逐条条件更新」</h3>
     * <ol>
     *   <li>逐条条件更新（{@code WHERE id=? AND status='PAID'}）是幂等与并发安全的核心：
     *      重复执行第二次匹配 0 行；管理员同一时刻的其它流转（如退款置 {@code REFUND_APPLYING}）
     *      也只有一方能改成功，不会把已退款的单覆写回 {@code COMPLETED}；</li>
     *   <li>{@code ticket} 上有 {@code idx_ticket_order (order_id)}，按批 {@code IN} 取
     *      （orderId, status）两列的代价可控；</li>
     *   <li>SQL 子查询写法（{@code UPDATE order ... NOT EXISTS (SELECT ... FROM ticket)}）
     *      调试与执行计划都不透明，且与既有任务的条件更新范式不一致。</li>
     * </ol>
     *
     * <h3>「PAID 却零票券」的订单：跳过并告警，绝不自动判完成</h3>
     * <p>{@code PayService} 出票与置 {@code PAID} 同事务，正常不存在这种单；
     * 一旦出现即是数据异常。「全部终态」在零票时 vacuously 成立，但把异常单
     * 自动判完成会掩盖问题（用户看到「已完成」却一张票都没有）。
     * 故显式守卫：只完成<b>至少有一张票且无进行中票</b>的订单。
     *
     * <h3>事务粒度</h3>
     * <p>本方法<b>不声明</b> {@code @Transactional}：每条 UPDATE 独立提交
     * （§9「单条处理独立事务，避免大批量长事务锁表」）。中途失败时，
     * 已完成的订单保持完成（幂等，下轮不重复改），未完成的下轮重扫。
     * 被 {@code event-finish} 在单活动事务内调用时，则自然并入该事务一同提交/回滚。
     *
     * @param candidateOrderIds 候选订单 ID（调用方负责初筛，通常为 {@code status='PAID'} 的一批）；
     *                           方法内部仍会以条件更新复核状态
     * @return 实际置为 {@code COMPLETED} 的订单数
     */
    public int completeTerminalOrders(Collection<Long> candidateOrderIds) {
        if (candidateOrderIds == null || candidateOrderIds.isEmpty()) {
            return 0;
        }
        List<Long> ids = candidateOrderIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        LocalDateTime now = LocalDateTime.now();
        int completed = 0;
        for (int from = 0; from < ids.size(); from += CHUNK_SIZE) {
            List<Long> chunk = ids.subList(from, Math.min(from + CHUNK_SIZE, ids.size()));
            // 一次取回本批订单的全部票券（只查两列），在 Java 侧分组：
            //   hasTickets —— 至少一张票（排除零票异常单）；
            //   openOrders —— 含 UNUSED / TRANSFERRING（未完成，直接排除）。
            Set<Long> hasTickets = new HashSet<>();
            Set<Long> openOrders = new HashSet<>();
            for (Ticket ticket : ticketMapper.selectList(new LambdaQueryWrapper<Ticket>()
                    .select(Ticket::getOrderId, Ticket::getStatus)
                    .in(Ticket::getOrderId, chunk))) {
                if (ticket.getOrderId() == null) {
                    continue;
                }
                hasTickets.add(ticket.getOrderId());
                if (OPEN_TICKET_STATUSES.contains(ticket.getStatus())) {
                    openOrders.add(ticket.getOrderId());
                }
            }
            for (Long orderId : chunk) {
                if (openOrders.contains(orderId)) {
                    continue; // 还有未核销 / 转让中的票：留待下一轮收敛
                }
                if (!hasTickets.contains(orderId)) {
                    log.warn("PAID 订单未关联任何票券，跳过批次完成（疑似数据异常，需人工排查）：orderId={}", orderId);
                    continue;
                }
                int rows = orderMapper.update(null, new LambdaUpdateWrapper<Order>()
                        .eq(Order::getId, orderId)
                        .eq(Order::getStatus, Order.STATUS_PAID)
                        .set(Order::getStatus, Order.STATUS_COMPLETED)
                        .set(Order::getFinishTime, now)
                        .set(Order::getUpdatedBy, null));
                if (rows > 0) {
                    completed++;
                }
                // rows == 0：扫描后、更新前状态已被其它流转改变（并发竞态），
                // 不是失败，静默跳过即可（与 TicketExpireJob / TransferService 同口径）
            }
        }
        return completed;
    }
}
