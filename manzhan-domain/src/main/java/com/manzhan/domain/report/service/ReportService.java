package com.manzhan.domain.report.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.entity.EventSession;
import com.manzhan.domain.event.entity.TicketType;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.event.mapper.EventSessionMapper;
import com.manzhan.domain.event.mapper.TicketTypeMapper;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.entity.OrderItem;
import com.manzhan.domain.order.entity.RefundApply;
import com.manzhan.domain.order.mapper.OrderItemMapper;
import com.manzhan.domain.order.mapper.OrderMapper;
import com.manzhan.domain.order.mapper.RefundApplyMapper;
import com.manzhan.domain.report.model.RefundReportVo;
import com.manzhan.domain.report.model.SessionReportVo;
import com.manzhan.domain.report.model.TicketTypeStatsVo;
import com.manzhan.domain.signup.mapper.SignupRecordMapper;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.entity.VerifyRecord;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import com.manzhan.domain.ticket.mapper.VerifyRecordMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * 报表查询服务（DASH-01/02、RPT-01/02、RPT-07/08，ADM-B01/B02、M01/M02/M03/M04）。
 *
 * <p>由原 {@code com.manzhan.domain.admin.service.ReportQueryService}（P0 的看板与
 * 销售/核销报表）与 {@code com.manzhan.domain.admin.service.ReportStatsService}
 * （P1 的场次与退款报表）合并而成；两者同为「跨域只读聚合」，合并后统一放在
 * {@code com.manzhan.domain.report} 域包下。方法体与合并前逐字节一致。
 *
 * <p><b>口径</b>（BR 6.5/6.6）：
 * <ul>
 *   <li>销售额 GMV = SUM(paid_amount)（支付成功口径，按支付成功日归集）</li>
 *   <li>退款额 = SUM(refund_apply.actual_amount)（按退款成功日归集）</li>
 *   <li>核销率 = 已核销票券 / (已出票 − 已作废 VOIDED)</li>
 *   <li>入场人次 = verify_record（is_revoked=0）条数（VIP 多次核销计多人次）</li>
 * </ul>
 * 日报预计算（report-precompute 每日 04:00）未落地，当前走实时查询，口径一致。
 *
 * <p><b>只读</b>：本服务不写任何表，导出由
 * {@link com.manzhan.domain.admin.service.ExportTaskService} 独立负责。
 *
 * <p><b>聚合方式</b>：用 {@code LambdaQueryWrapper} 一次性取数后在内存分组
 * （不拼接 SQL 字符串）。订单/票券量级在单活动维度下可控；若将来单活动订单过百万，
 * 再改为 {@code selectMaps} + SQL {@code GROUP BY}，届时只需替换私有方法内部实现。
 *
 * <p><b>已支付订单口径</b>：与 {@code OrderService} 完全一致 ——
 * {@code PAID / REFUND_APPLYING / REFUNDED / COMPLETED}（均发生过真实收款）。
 */
@Service
public class ReportService {

    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyy-MM");

    /** 已支付订单状态（与 OrderService 保持一致） */
    private static final List<String> PAID_ORDER_STATUSES = List.of(
            Order.STATUS_PAID, Order.STATUS_REFUND_APPLYING,
            Order.STATUS_REFUNDED, Order.STATUS_COMPLETED);

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final TicketMapper ticketMapper;
    private final VerifyRecordMapper verifyRecordMapper;
    private final SignupRecordMapper signupRecordMapper;
    private final EventSessionMapper eventSessionMapper;
    private final RefundApplyMapper refundApplyMapper;
    private final TicketTypeMapper ticketTypeMapper;
    private final EventMapper eventMapper;

    public ReportService(OrderMapper orderMapper,
                         OrderItemMapper orderItemMapper,
                         TicketMapper ticketMapper,
                         VerifyRecordMapper verifyRecordMapper,
                         SignupRecordMapper signupRecordMapper,
                         EventSessionMapper eventSessionMapper,
                         RefundApplyMapper refundApplyMapper,
                         TicketTypeMapper ticketTypeMapper,
                         EventMapper eventMapper) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.ticketMapper = ticketMapper;
        this.verifyRecordMapper = verifyRecordMapper;
        this.signupRecordMapper = signupRecordMapper;
        this.eventSessionMapper = eventSessionMapper;
        this.refundApplyMapper = refundApplyMapper;
        this.ticketTypeMapper = ticketTypeMapper;
        this.eventMapper = eventMapper;
    }

    // ==================== DASH-01 实时销售概览 ====================

    public Map<String, Object> overview(Long eventId, Long sessionId,
                                        LocalDateTime startTime, LocalDateTime endTime) {
        LambdaQueryWrapper<Order> ow = baseOrderWrapper(eventId, startTime, endTime);
        List<Order> orders = orderMapper.selectList(ow);
        long salesAmount = orders.stream()
                .mapToLong(o -> o.getPaidAmount() == null ? 0 : o.getPaidAmount()).sum();
        long payOrderCount = orders.stream()
                .filter(o -> o.getPayTime() != null).count();

        // 票券口径
        LambdaQueryWrapper<Ticket> tw = new LambdaQueryWrapper<>();
        if (eventId != null) {
            tw.eq(Ticket::getEventId, eventId);
        }
        if (sessionId != null) {
            tw.eq(Ticket::getSessionId, sessionId);
        }
        List<Ticket> tickets = ticketMapper.selectList(tw);
        long issued = tickets.stream()
                .filter(t -> !Ticket.STATUS_VOIDED.equals(t.getStatus())).count();
        long voided = tickets.stream()
                .filter(t -> Ticket.STATUS_VOIDED.equals(t.getStatus())).count();

        // 核销口径
        QueryWrapper<VerifyRecord> vw = new QueryWrapper<>();
        vw.eq("is_revoked", 0);
        if (eventId != null) {
            vw.eq("event_id", eventId);
        }
        if (sessionId != null) {
            vw.eq("session_id", sessionId);
        }
        Long verifyCount = verifyRecordMapper.selectCount(vw);

        Long signupCount = signupRecordMapper.selectCount(null);
        Long checkedInCount = signupRecordMapper.selectCount(
                new QueryWrapper<com.manzhan.domain.signup.entity.SignupRecord>().eq("checked_in", 1));

        BigDecimal verifyRate = issued == 0 ? null
                : BigDecimal.valueOf(verifyCount == null ? 0 : verifyCount)
                .divide(BigDecimal.valueOf(issued), 4, java.math.RoundingMode.HALF_UP);

        Map<String, Object> m = new HashMap<>();
        m.put("salesAmount", salesAmount);
        m.put("orderCount", orders.size());
        m.put("paidOrderCount", payOrderCount);
        m.put("ticketCount", issued);
        m.put("verifyRate", verifyRate);
        m.put("signupCount", signupCount == null ? 0 : signupCount);
        m.put("verifyCount", verifyCount == null ? 0 : verifyCount);
        m.put("checkedInCount", checkedInCount == null ? 0 : checkedInCount);
        m.put("voidedTicketCount", voided);
        m.put("updatedAt", LocalDateTime.now());
        return m;
    }

    // ==================== DASH-02 销售趋势 ====================

    /** 趋势：按支付成功日/时聚合（内存分组，订单量级可控；量大后可改 SQL groupBy）。 */
    public List<Map<String, Object>> salesTrend(Long eventId, LocalDateTime startTime,
                                                LocalDateTime endTime, String granularity) {
        LambdaQueryWrapper<Order> ow = baseOrderWrapper(eventId, startTime, endTime);
        ow.isNotNull(Order::getPayTime);
        List<Order> orders = orderMapper.selectList(ow);
        boolean byHour = !"DAY".equals(granularity);
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern(byHour ? "yyyy-MM-dd HH:00" : "yyyy-MM-dd");
        Map<String, long[]> grouped = new java.util.TreeMap<>();
        for (Order o : orders) {
            String key = o.getPayTime().format(fmt);
            long[] agg = grouped.computeIfAbsent(key, k -> new long[2]);
            agg[0] += o.getPaidAmount() == null ? 0 : o.getPaidAmount();
            agg[1] += 1;
        }
        List<Map<String, Object>> list = new ArrayList<>();
        grouped.forEach((time, agg) -> list.add(Map.of(
                "time", time,
                "salesAmount", agg[0],
                "orderCount", (int) agg[1])));
        return list;
    }

    // ==================== RPT-01 销售日报 ====================

    public Map<String, Object> salesDaily(String startDate, String endDate, Long eventId,
                                          String granularity) {
        LocalDateTime start = java.time.LocalDate.parse(startDate).atStartOfDay();
        LocalDateTime end = java.time.LocalDate.parse(endDate).atTime(23, 59, 59);
        // 销售侧（按支付成功日归集）
        LambdaQueryWrapper<Order> ow = baseOrderWrapper(eventId, start, end);
        List<Order> orders = orderMapper.selectList(ow);
        long placeOrderCount = orders.size();
        List<Order> paid = orders.stream().filter(o -> o.getPayTime() != null).toList();
        long salesAmount = paid.stream()
                .mapToLong(o -> o.getPaidAmount() == null ? 0 : o.getPaidAmount()).sum();

        // 退款侧（按退款成功日归集；actual_amount 空按 apply_amount 计）
        QueryWrapper<RefundApply> rw = new QueryWrapper<>();
        rw.eq("status", RefundApply.STATUS_REFUNDED);
        rw.ge("refund_time", start).le("refund_time", end);
        if (eventId != null) {
            rw.eq("event_id", eventId);
        }
        long refundAmount = refundApplyMapper.selectList(rw).stream()
                .mapToLong(r -> r.getActualAmount() == null
                        ? (r.getApplyAmount() == null ? 0 : r.getApplyAmount()) : r.getActualAmount())
                .sum();

        boolean byMonth = "MONTH".equals(granularity);
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern(byMonth ? "yyyy-MM" : "yyyy-MM-dd");
        Map<String, long[]> grouped = new java.util.TreeMap<>();
        for (Order o : paid) {
            String key = o.getPayTime().format(fmt);
            long[] agg = grouped.computeIfAbsent(key, k -> new long[2]);
            agg[0] += o.getPaidAmount() == null ? 0 : o.getPaidAmount();
            agg[1] += 1;
        }
        Map<String, Long> refundByDay = new HashMap<>();
        refundApplyMapper.selectList(rw).forEach(r -> {
            LocalDateTime t = r.getRefundTime();
            if (t != null) {
                refundByDay.merge(t.format(fmt), r.getActualAmount() == null ? 0L : r.getActualAmount(), Long::sum);
            }
        });
        List<Map<String, Object>> list = new ArrayList<>();
        grouped.forEach((date, agg) -> {
            long refund = refundByDay.getOrDefault(date, 0L);
            Map<String, Object> row = new HashMap<>();
            row.put("date", date);
            row.put("salesAmount", agg[0]);
            row.put("orderCount", (int) agg[1]);
            row.put("refundAmount", refund);
            row.put("netIncome", agg[0] - refund);
            list.add(row);
        });
        long ticketCount = countSoldTickets(eventId);
        BigDecimal payRate = placeOrderCount == 0 ? null
                : BigDecimal.valueOf(paid.size())
                .divide(BigDecimal.valueOf(placeOrderCount), 4, java.math.RoundingMode.HALF_UP);
        Map<String, Object> summary = new HashMap<>();
        summary.put("salesAmount", salesAmount);
        summary.put("orderCount", paid.size());
        summary.put("placeOrderCount", placeOrderCount);
        summary.put("payRate", payRate);
        summary.put("refundAmount", refundAmount);
        summary.put("netIncome", salesAmount - refundAmount);
        summary.put("ticketCount", ticketCount);
        return Map.of("summary", summary, "list", list);
    }

    // ==================== RPT-02 核销报表 ====================

    public Map<String, Object> verifyReport(Long eventId, Long sessionId,
                                            LocalDateTime startTime, LocalDateTime endTime,
                                            String groupBy, boolean abnormalOnly) {
        QueryWrapper<VerifyRecord> vw = new QueryWrapper<>();
        vw.eq("is_revoked", abnormalOnly ? 1 : 0);
        if (eventId != null) {
            vw.eq("event_id", eventId);
        }
        if (sessionId != null) {
            vw.eq("session_id", sessionId);
        }
        if (startTime != null) {
            vw.ge("verify_time", startTime);
        }
        if (endTime != null) {
            vw.le("verify_time", endTime);
        }
        List<VerifyRecord> records = verifyRecordMapper.selectList(vw);

        long verifyCount = records.stream()
                .map(VerifyRecord::getTicketId).distinct().count();
        long entryCount = records.size();
        long abnormalCount = records.stream()
                .filter(VerifyRecord::getIsRevoked).count();

        // 核销率 = 已核销 / (已出票 − 已作废)
        LambdaQueryWrapper<Ticket> tw = new LambdaQueryWrapper<>();
        if (eventId != null) {
            tw.eq(Ticket::getEventId, eventId);
        }
        List<Ticket> tickets = ticketMapper.selectList(tw);
        long issued = tickets.stream()
                .filter(t -> !Ticket.STATUS_VOIDED.equals(t.getStatus())).count();
        BigDecimal verifyRate = issued == 0 ? null
                : BigDecimal.valueOf(verifyCount).divide(BigDecimal.valueOf(issued), 4,
                java.math.RoundingMode.HALF_UP);

        // 分组明细
        Map<String, List<VerifyRecord>> groups = new java.util.LinkedHashMap<>();
        for (VerifyRecord r : records) {
            String key;
            if ("VERIFIER".equals(groupBy)) {
                key = String.valueOf(r.getVerifyAdminId());
            } else if ("HOUR".equals(groupBy)) {
                key = r.getVerifyTime() == null ? "unknown"
                        : r.getVerifyTime().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:00"));
            } else {
                key = String.valueOf(r.getSessionId());
            }
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(r);
        }
        List<Map<String, Object>> list = new ArrayList<>();
        groups.forEach((key, rs) -> {
            String groupName;
            if ("VERIFIER".equals(groupBy)) {
                groupName = rs.get(0).getVerifyAdminName();
            } else if ("SESSION".equals(groupBy)) {
                Long sid = rs.get(0).getSessionId();
                groupName = sid == null ? "通用票（未绑场次）"
                        : String.valueOf(eventSessionMapper.selectById(sid).getSessionName());
            } else {
                groupName = key;
            }
            Map<String, Object> row = new HashMap<>();
            row.put("groupKey", key);
            row.put("groupName", groupName);
            row.put("verifyCount", rs.stream().map(VerifyRecord::getTicketId).distinct().count());
            row.put("entryCount", rs.size());
            row.put("abnormalCount", rs.stream()
                    .filter(VerifyRecord::getIsRevoked).count());
            list.add(row);
        });

        Map<String, Object> summary = new HashMap<>();
        summary.put("verifyCount", verifyCount);
        summary.put("entryCount", entryCount);
        summary.put("verifyRate", verifyRate);
        summary.put("abnormalCount", abnormalCount);
        return Map.of("summary", summary, "list", list);
    }

    // ==================== RPT-07 场次报表 ====================

    /**
     * RPT-07：逐场次统计 售票量 / 入场量 / 核销率 / 上座率（另附销售额）。
     *
     * @param eventId   活动 ID（可空 = 全部活动）
     * @param startTime 时间范围起（作用于：场次日期、出票时间、核销时间、支付时间）
     * @param endTime   时间范围止
     */
    public SessionReportVo sessionReport(Long eventId, LocalDateTime startTime, LocalDateTime endTime) {
        List<EventSession> sessions = loadSessions(eventId, startTime, endTime);
        Map<Long, Long> soldBySession = soldTicketCountBySession(eventId, startTime, endTime);
        Map<Long, List<VerifyRecord>> verifyBySession = verifyRecordsBySession(eventId, startTime, endTime);
        Map<Long, Long> salesBySession = salesAmountBySession(eventId, startTime, endTime);

        List<SessionReportVo.SessionRow> rows = new ArrayList<>(sessions.size());
        long totalSold = 0L;
        long totalVerified = 0L;
        long totalEntry = 0L;
        long totalSales = 0L;
        for (EventSession session : sessions) {
            Long sessionId = session.getId();
            long sold = soldBySession.getOrDefault(sessionId, 0L);
            List<VerifyRecord> records = verifyBySession.getOrDefault(sessionId, List.of());
            long verified = records.stream()
                    .map(VerifyRecord::getTicketId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .count();
            long entry = records.size();
            Long salesAmount = salesBySession.get(sessionId);
            long sales = salesAmount == null ? 0L : salesAmount;

            // 上座率分母：优先座位容量；未配置（NULL 或 ≤0）时退化为售票量
            Integer capacity = session.getCapacity();
            boolean useCapacity = capacity != null && capacity > 0;
            long seatBase = useCapacity ? capacity : sold;
            BigDecimal seatRate = seatBase == 0 ? null : divide(entry, seatBase);

            rows.add(new SessionReportVo.SessionRow(
                    sessionId,
                    session.getSessionName(),
                    session.getSessionDate(),
                    capacity,
                    sold,
                    verified,
                    entry,
                    salesAmount,
                    yuan(sales),
                    sold == 0 ? null : divide(verified, sold),
                    seatRate,
                    useCapacity ? SessionReportVo.SessionRow.SEAT_BASE_CAPACITY
                            : SessionReportVo.SessionRow.SEAT_BASE_SOLD));

            totalSold += sold;
            totalVerified += verified;
            totalEntry += entry;
            totalSales += sales;
        }
        return new SessionReportVo(sessions.size(), totalSold, totalVerified, totalEntry,
                totalSales, yuan(totalSales),
                totalSold == 0 ? null : divide(totalVerified, totalSold), rows);
    }

    // ==================== RPT-08 退款报表 ====================

    /**
     * RPT-08：按时间聚合退款 笔数 / 金额 / 原因分布 / 处理时效。
     *
     * @param eventId     活动 ID（可空 = 全部活动）
     * @param startTime   申请时间范围起（{@code refund_apply.created_at}）
     * @param endTime     申请时间范围止
     * @param granularity {@code DAY}（默认，按日）/ {@code MONTH}（按月）
     */
    public RefundReportVo refundReport(Long eventId, LocalDateTime startTime,
                                       LocalDateTime endTime, String granularity) {
        LambdaQueryWrapper<RefundApply> wrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            wrapper.eq(RefundApply::getEventId, eventId);
        }
        if (startTime != null) {
            wrapper.ge(RefundApply::getCreatedAt, startTime);
        }
        if (endTime != null) {
            wrapper.le(RefundApply::getCreatedAt, endTime);
        }
        List<RefundApply> applies = refundApplyMapper.selectList(wrapper);

        DateTimeFormatter fmt = "MONTH".equalsIgnoreCase(granularity) ? MONTH_FMT : DAY_FMT;
        Map<String, List<RefundApply>> byDate = new TreeMap<>();
        for (RefundApply apply : applies) {
            String key = apply.getCreatedAt() == null
                    ? "unknown" : apply.getCreatedAt().format(fmt);
            byDate.computeIfAbsent(key, k -> new ArrayList<>()).add(apply);
        }
        List<RefundReportVo.RefundRow> rows = new ArrayList<>(byDate.size());
        byDate.forEach((date, list) -> {
            long refundCount = list.stream()
                    .filter(r -> RefundApply.STATUS_REFUNDED.equals(r.getStatus()))
                    .count();
            long amount = list.stream()
                    .filter(r -> RefundApply.STATUS_REFUNDED.equals(r.getStatus()))
                    .mapToLong(ReportService::refundAmountOf)
                    .sum();
            rows.add(new RefundReportVo.RefundRow(date, list.size(), refundCount,
                    amount, yuan(amount), avgHandleHours(list)));
        });

        long refundCount = applies.stream()
                .filter(r -> RefundApply.STATUS_REFUNDED.equals(r.getStatus()))
                .count();
        long refundAmount = applies.stream()
                .filter(r -> RefundApply.STATUS_REFUNDED.equals(r.getStatus()))
                .mapToLong(ReportService::refundAmountOf)
                .sum();

        return new RefundReportVo(applies.size(), refundCount, refundAmount, yuan(refundAmount),
                avgHandleHours(applies), reasonDistribution(applies), rows);
    }

    // ==================== TT-11 单票种销售统计 ====================

    /**
     * TT-11：单票种统计（ADM-D07，契约 §5.4）。
     *
     * <p>本方法放在 {@code report} 域而非 {@code TicketTypeService}：它是<b>跨域只读聚合</b>
     * （订单 + 明细 + 票券 + 核销），与报表同属一类，且需复用同一组口径常量
     * （已支付订单状态集、票券 VOIDED、核销 {@code is_revoked=0}）。
     *
     * <p><b>退款额分摊口径</b>（务必保留，勿改为「按订单整单计入」）：{@code refund_apply}
     * 表<b>无 {@code ticket_type_id}</b>，按订单归属统计会让多票种订单的退款被重复计入本票种。
     * 因此按「该票种在本订单明细金额占比」分摊：
     * {@code refundAmount = Σ_{退款成功} actual_amount × (本票种 order_item.total_amount ÷ 本订单 pay_amount)}；
     * 单票种订单（本业务主流）分摊系数为 1，等价于报表口径。
     *
     * @param ticketTypeId 票种 ID（不存在抛 40050）
     * @param startTime    统计区间起（作用于 {@code order.pay_time} 与 {@code refund_apply.refund_time}；可空 = 全周期）
     * @param endTime      统计区间止
     * @return 单票种统计 VO
     */
    public TicketTypeStatsVo ticketTypeStats(Long ticketTypeId, LocalDateTime startTime, LocalDateTime endTime) {
        TicketType ticketType = ticketTypeMapper.selectById(ticketTypeId);
        if (ticketType == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        Long eventId = ticketType.getEventId();
        Event event = eventId == null ? null : eventMapper.selectById(eventId);
        EventSession session = ticketType.getSessionId() == null ? null
                : eventSessionMapper.selectById(ticketType.getSessionId());

        // ① 已支付订单（该票种所属活动），可选按支付时间过滤
        LambdaQueryWrapper<Order> orderWrapper = new LambdaQueryWrapper<>();
        orderWrapper.in(Order::getStatus, PAID_ORDER_STATUSES);
        if (eventId != null) {
            orderWrapper.eq(Order::getEventId, eventId);
        }
        if (startTime != null) {
            orderWrapper.ge(Order::getPayTime, startTime);
        }
        if (endTime != null) {
            orderWrapper.le(Order::getPayTime, endTime);
        }
        Set<Long> paidOrderIds = orderMapper.selectList(orderWrapper).stream()
                .map(Order::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        // ② 该票种的订单明细聚合：销量 / 销售额 / 关联订单数
        long soldQuantity = 0L;
        long salesAmount = 0L;
        Set<Long> orderIdsOfType = new HashSet<>();
        if (!paidOrderIds.isEmpty()) {
            LambdaQueryWrapper<OrderItem> itemWrapper = new LambdaQueryWrapper<>();
            itemWrapper.eq(OrderItem::getTicketTypeId, ticketTypeId)
                    .in(OrderItem::getOrderId, paidOrderIds);
            for (OrderItem item : orderItemMapper.selectList(itemWrapper)) {
                soldQuantity += item.getQuantity() == null ? 0L : item.getQuantity();
                salesAmount += item.getTotalAmount() == null ? 0L : item.getTotalAmount();
                if (item.getOrderId() != null) {
                    orderIdsOfType.add(item.getOrderId());
                }
            }
        }
        long orderCount = orderIdsOfType.size();

        // ③ 退款额：按该票种在本订单明细金额占比分摊（口径见方法注释）
        long refundAmount = 0L;
        if (eventId != null) {
            LambdaQueryWrapper<RefundApply> refundWrapper = new LambdaQueryWrapper<>();
            refundWrapper.eq(RefundApply::getStatus, RefundApply.STATUS_REFUNDED);
            refundWrapper.eq(RefundApply::getEventId, eventId);
            if (startTime != null) {
                refundWrapper.ge(RefundApply::getRefundTime, startTime);
            }
            if (endTime != null) {
                refundWrapper.le(RefundApply::getRefundTime, endTime);
            }
            for (RefundApply apply : refundApplyMapper.selectList(refundWrapper)) {
                long base = apply.getActualAmount() != null ? apply.getActualAmount()
                        : (apply.getApplyAmount() == null ? 0L : apply.getApplyAmount());
                if (base <= 0L || apply.getOrderId() == null) {
                    continue;
                }
                Order order = orderMapper.selectById(apply.getOrderId());
                if (order == null) {
                    continue;
                }
                long orderPayAmount = order.getPayAmount() == null ? 0L : order.getPayAmount();
                if (orderPayAmount <= 0L) {
                    continue;
                }
                long portion = portionAmount(apply.getOrderId(), ticketTypeId);
                if (portion <= 0L) {
                    continue;
                }
                refundAmount += allocate(base, portion, orderPayAmount);
            }
        }

        // ④ 出票量 / 作废数（补发票 COMPENSATE 不计入售出）
        List<Ticket> tickets = ticketMapper.selectList(
                new LambdaQueryWrapper<Ticket>().eq(Ticket::getTicketTypeId, ticketTypeId));
        long issuedCount = 0L;
        long voidedCount = 0L;
        List<Long> ticketIds = new ArrayList<>(tickets.size());
        for (Ticket ticket : tickets) {
            if (ticket.getId() != null) {
                ticketIds.add(ticket.getId());
            }
            if (Ticket.STATUS_VOIDED.equals(ticket.getStatus())) {
                voidedCount++;
            } else if (!Ticket.SOURCE_COMPENSATE.equals(ticket.getSource())) {
                issuedCount++;
            }
        }

        // ⑤ 核销：已核销票券数（去重）+ 入场人次（记录条数），is_revoked = 0
        long usedCount = 0L;
        long entryCount = 0L;
        if (!ticketIds.isEmpty()) {
            QueryWrapper<VerifyRecord> verifyWrapper = new QueryWrapper<>();
            verifyWrapper.eq("is_revoked", 0).in("ticket_id", ticketIds);
            List<VerifyRecord> records = verifyRecordMapper.selectList(verifyWrapper);
            entryCount = records.size();
            usedCount = records.stream()
                    .map(VerifyRecord::getTicketId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .count();
        }

        BigDecimal verifyRate = divide(usedCount, issuedCount);

        return new TicketTypeStatsVo(
                ticketType.getId(),
                ticketType.getName(),
                eventId,
                event == null ? null : event.getTitle(),
                ticketType.getSessionId(),
                session == null ? null : session.getSessionName(),
                ticketType.getTicketCategory(),
                ticketType.getPrice(),
                ticketType.getTotalStock(),
                ticketType.getSoldStock(),
                ticketType.getLockedStock(),
                ticketType.getAvailableStock(),
                soldQuantity,
                orderCount,
                salesAmount,
                yuan(salesAmount),
                refundAmount,
                yuan(refundAmount),
                salesAmount - refundAmount,
                issuedCount,
                voidedCount,
                usedCount,
                entryCount,
                verifyRate,
                startTime,
                endTime);
    }

    /** 该票种在某订单中的明细金额合计（分），用于退款分摊。 */
    private long portionAmount(Long orderId, Long ticketTypeId) {
        List<OrderItem> items = orderItemMapper.selectList(new LambdaQueryWrapper<OrderItem>()
                .eq(OrderItem::getOrderId, orderId)
                .eq(OrderItem::getTicketTypeId, ticketTypeId));
        long sum = 0L;
        for (OrderItem item : items) {
            sum += item.getTotalAmount() == null ? 0L : item.getTotalAmount();
        }
        return sum;
    }

    /** 分摊：{@code refundBase × portion ÷ orderPayAmount}，四舍五入到「分」。 */
    private static long allocate(long refundBase, long portion, long orderPayAmount) {
        return BigDecimal.valueOf(refundBase)
                .multiply(BigDecimal.valueOf(portion))
                .divide(BigDecimal.valueOf(orderPayAmount), 0, RoundingMode.HALF_UP)
                .longValue();
    }

    // ==================== 内部：通用工具（订单） ====================

    private LambdaQueryWrapper<Order> baseOrderWrapper(Long eventId, LocalDateTime start,
                                                       LocalDateTime end) {
        LambdaQueryWrapper<Order> wrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            wrapper.eq(Order::getEventId, eventId);
        }
        if (start != null) {
            wrapper.ge(Order::getCreatedAt, start);
        }
        if (end != null) {
            wrapper.le(Order::getCreatedAt, end);
        }
        return wrapper;
    }

    private long countSoldTickets(Long eventId) {
        LambdaQueryWrapper<Ticket> wrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            wrapper.eq(Ticket::getEventId, eventId);
        }
        return ticketMapper.selectCount(wrapper);
    }

    // ==================== 内部：RPT-07 取数 ====================

    private List<EventSession> loadSessions(Long eventId, LocalDateTime startTime, LocalDateTime endTime) {
        LambdaQueryWrapper<EventSession> wrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            wrapper.eq(EventSession::getEventId, eventId);
        }
        if (startTime != null) {
            wrapper.ge(EventSession::getSessionDate, startTime.toLocalDate());
        }
        if (endTime != null) {
            wrapper.le(EventSession::getSessionDate, endTime.toLocalDate());
        }
        wrapper.orderByAsc(EventSession::getSessionDate)
                .orderByAsc(EventSession::getSort)
                .orderByAsc(EventSession::getId);
        return eventSessionMapper.selectList(wrapper);
    }

    /** 售票量：ticket 表排除已作废（VOIDED），按场次分组；通用票（session_id 为空）不计入单场次。 */
    private Map<Long, Long> soldTicketCountBySession(Long eventId, LocalDateTime startTime, LocalDateTime endTime) {
        LambdaQueryWrapper<Ticket> wrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            wrapper.eq(Ticket::getEventId, eventId);
        }
        if (startTime != null) {
            wrapper.ge(Ticket::getCreatedAt, startTime);
        }
        if (endTime != null) {
            wrapper.le(Ticket::getCreatedAt, endTime);
        }
        wrapper.ne(Ticket::getStatus, Ticket.STATUS_VOIDED);
        Map<Long, Long> result = new HashMap<>();
        for (Ticket ticket : ticketMapper.selectList(wrapper)) {
            if (ticket.getSessionId() == null) {
                continue;
            }
            result.merge(ticket.getSessionId(), 1L, Long::sum);
        }
        return result;
    }

    /** 核销记录（is_revoked = 0）按场次分组。 */
    private Map<Long, List<VerifyRecord>> verifyRecordsBySession(Long eventId,
                                                                 LocalDateTime startTime,
                                                                 LocalDateTime endTime) {
        QueryWrapper<VerifyRecord> wrapper = new QueryWrapper<>();
        wrapper.eq("is_revoked", 0);
        if (eventId != null) {
            wrapper.eq("event_id", eventId);
        }
        if (startTime != null) {
            wrapper.ge("verify_time", startTime);
        }
        if (endTime != null) {
            wrapper.le("verify_time", endTime);
        }
        Map<Long, List<VerifyRecord>> result = new HashMap<>();
        for (VerifyRecord record : verifyRecordMapper.selectList(wrapper)) {
            if (record.getSessionId() == null) {
                continue;
            }
            result.computeIfAbsent(record.getSessionId(), k -> new ArrayList<>()).add(record);
        }
        return result;
    }

    /**
     * 销售额：已支付订单的 order_item 按场次汇总（{@code total_amount}，单位「分」）。
     *
     * <p>先取已支付订单 ID 集合（避免把订单状态判断下推到明细表），
     * 再按 {@code eventId} 取明细并在内存过滤；通用票（{@code session_id} 为空）不计入场次。
     */
    private Map<Long, Long> salesAmountBySession(Long eventId, LocalDateTime startTime, LocalDateTime endTime) {
        LambdaQueryWrapper<Order> orderWrapper = new LambdaQueryWrapper<>();
        orderWrapper.in(Order::getStatus, PAID_ORDER_STATUSES);
        if (eventId != null) {
            orderWrapper.eq(Order::getEventId, eventId);
        }
        if (startTime != null) {
            orderWrapper.ge(Order::getPayTime, startTime);
        }
        if (endTime != null) {
            orderWrapper.le(Order::getPayTime, endTime);
        }
        Set<Long> paidOrderIds = orderMapper.selectObjs(orderWrapper.select(Order::getId)).stream()
                .filter(Objects::nonNull)
                .map(id -> ((Number) id).longValue())
                .collect(Collectors.toSet());
        if (paidOrderIds.isEmpty()) {
            return Map.of();
        }
        LambdaQueryWrapper<OrderItem> itemWrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            itemWrapper.eq(OrderItem::getEventId, eventId);
        }
        Map<Long, Long> result = new HashMap<>();
        for (OrderItem item : orderItemMapper.selectList(itemWrapper)) {
            if (item.getSessionId() == null || !paidOrderIds.contains(item.getOrderId())) {
                continue;
            }
            result.merge(item.getSessionId(),
                    item.getTotalAmount() == null ? 0L : item.getTotalAmount(), Long::sum);
        }
        return result;
    }

    // ==================== 内部：RPT-08 取数 ====================

    /** 退款金额：{@code actual_amount}，为空时退化为 {@code apply_amount}（与销售日报口径一致）。 */
    private static long refundAmountOf(RefundApply apply) {
        if (apply.getActualAmount() != null) {
            return apply.getActualAmount();
        }
        return apply.getApplyAmount() == null ? 0L : apply.getApplyAmount();
    }

    /** 平均处理时效（小时，1 位小数）：final_review_time − created_at；无终审时间的记录不计入。 */
    private BigDecimal avgHandleHours(List<RefundApply> applies) {
        double sumHours = 0D;
        long counted = 0L;
        for (RefundApply apply : applies) {
            LocalDateTime start = apply.getCreatedAt();
            LocalDateTime end = apply.getFinalReviewTime();
            if (start == null || end == null) {
                continue;
            }
            long minutes = Duration.between(start, end).toMinutes();
            if (minutes < 0) {
                continue;
            }
            sumHours += minutes / 60.0D;
            counted++;
        }
        if (counted == 0) {
            return null;
        }
        return BigDecimal.valueOf(sumHours / counted).setScale(1, RoundingMode.HALF_UP);
    }

    /**
     * 原因分布：按 {@code reason_type} 分组，笔数与金额均为<b>申请口径</b>
     * （笔数 = 申请笔数，金额 = {@code apply_amount}），{@code ratio} 占全部申请的比例（4 位小数）。
     */
    private List<RefundReportVo.ReasonItem> reasonDistribution(List<RefundApply> applies) {
        Map<String, List<RefundApply>> byReason = new LinkedHashMap<>();
        for (RefundApply apply : applies) {
            String reasonType = apply.getReasonType() == null || apply.getReasonType().isBlank()
                    ? "UNKNOWN" : apply.getReasonType();
            byReason.computeIfAbsent(reasonType, k -> new ArrayList<>()).add(apply);
        }
        long total = applies.size();
        List<RefundReportVo.ReasonItem> items = new ArrayList<>(byReason.size());
        byReason.forEach((reasonType, list) -> {
            long amount = list.stream()
                    .mapToLong(r -> r.getApplyAmount() == null ? 0L : r.getApplyAmount())
                    .sum();
            items.add(new RefundReportVo.ReasonItem(reasonType, list.size(), amount, yuan(amount),
                    total == 0 ? null : divide(list.size(), total)));
        });
        items.sort(Comparator.comparingLong(RefundReportVo.ReasonItem::count).reversed());
        return items;
    }

    // ==================== 内部：通用工具（比率与金额） ====================

    /** 比率：保留 4 位小数，分母为 0 返回 null（前端显示「—」）。 */
    private BigDecimal divide(long numerator, long denominator) {
        if (denominator == 0) {
            return null;
        }
        return BigDecimal.valueOf(numerator)
                .divide(BigDecimal.valueOf(denominator), 4, RoundingMode.HALF_UP);
    }

    /** 分 → 元（2 位小数）。 */
    private BigDecimal yuan(long amountInCents) {
        return BigDecimal.valueOf(amountInCents)
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }
}
