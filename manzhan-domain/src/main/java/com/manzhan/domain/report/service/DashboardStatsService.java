package com.manzhan.domain.report.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.manzhan.domain.report.model.PatrolBoardVo;
import com.manzhan.domain.report.model.SessionDistributionVo;
import com.manzhan.domain.report.model.SignupVerifyStatsVo;
import com.manzhan.domain.report.model.TopTicketTypeItem;
import com.manzhan.domain.event.entity.EventSession;
import com.manzhan.domain.event.entity.TicketType;
import com.manzhan.domain.event.mapper.EventSessionMapper;
import com.manzhan.domain.event.mapper.TicketTypeMapper;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.entity.OrderItem;
import com.manzhan.domain.order.entity.RefundApply;
import com.manzhan.domain.order.mapper.OrderItemMapper;
import com.manzhan.domain.order.mapper.OrderMapper;
import com.manzhan.domain.order.mapper.RefundApplyMapper;
import com.manzhan.domain.signup.entity.SignupRecord;
import com.manzhan.domain.signup.mapper.SignupRecordMapper;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.entity.VerifyRecord;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import com.manzhan.domain.ticket.mapper.VerifyRecordMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * P1 看板聚合服务（DASH-03 ~ DASH-06，ADM-B03 ~ B06）。
 *
 * <p><b>只读</b>：不写任何表。全部走 {@code LambdaQueryWrapper} + 内存聚合，
 * 不拼接 SQL 字符串，与 {@link com.manzhan.domain.report.service.ReportService} 同一风格。
 *
 * <p><b>已支付订单口径</b>：与 {@code OrderService} 完全一致 ——
 * {@code PAID / REFUND_APPLYING / REFUNDED / COMPLETED}。
 *
 * <p><b>金额单位</b>：所有 {@code xxxAmount} 字段为「分」（Long），
 * 同时给出 {@code xxxAmountYuan}（元，2 位小数）便于展示。
 */
@Service
public class DashboardStatsService {

    private static final DateTimeFormatter HOUR_FMT = DateTimeFormatter.ofPattern("HH:00");

    /** 已支付订单状态（与 OrderService 保持一致） */
    private static final List<String> PAID_ORDER_STATUSES = List.of(
            Order.STATUS_PAID, Order.STATUS_REFUND_APPLYING,
            Order.STATUS_REFUNDED, Order.STATUS_COMPLETED);

    /** 退款待办状态：APPLIED 待初审 / FIRST_APPROVED 待复核 */
    private static final List<String> REFUND_TODO_STATUSES = List.of(
            RefundApply.STATUS_APPLIED, RefundApply.STATUS_FIRST_APPROVED);

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final TicketTypeMapper ticketTypeMapper;
    private final TicketMapper ticketMapper;
    private final VerifyRecordMapper verifyRecordMapper;
    private final SignupRecordMapper signupRecordMapper;
    private final RefundApplyMapper refundApplyMapper;
    private final EventSessionMapper eventSessionMapper;

    public DashboardStatsService(OrderMapper orderMapper,
                                 OrderItemMapper orderItemMapper,
                                 TicketTypeMapper ticketTypeMapper,
                                 TicketMapper ticketMapper,
                                 VerifyRecordMapper verifyRecordMapper,
                                 SignupRecordMapper signupRecordMapper,
                                 RefundApplyMapper refundApplyMapper,
                                 EventSessionMapper eventSessionMapper) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.ticketTypeMapper = ticketTypeMapper;
        this.ticketMapper = ticketMapper;
        this.verifyRecordMapper = verifyRecordMapper;
        this.signupRecordMapper = signupRecordMapper;
        this.refundApplyMapper = refundApplyMapper;
        this.eventSessionMapper = eventSessionMapper;
    }

    // ==================== DASH-03 TOP 票种排行 ====================

    /**
     * DASH-03：按销量 / 销售额降序取 TOP 票种。
     *
     * @param eventId 活动 ID（可空 = 全部活动）
     * @param limit   返回条数，默认 10，上限 50
     * @param sortBy  {@code QUANTITY}（默认，按销量）/ {@code AMOUNT}（按销售额）
     */
    public List<TopTicketTypeItem> topTicketTypes(Long eventId, Integer limit, String sortBy) {
        int size = normalizeLimit(limit);
        List<OrderItem> items = paidOrderItems(eventId, null, null);

        Map<Long, long[]> agg = new LinkedHashMap<>();
        Map<Long, String> names = new HashMap<>();
        for (OrderItem item : items) {
            if (item.getTicketTypeId() == null) {
                continue;
            }
            long[] pair = agg.computeIfAbsent(item.getTicketTypeId(), k -> new long[2]);
            pair[0] += item.getQuantity() == null ? 0 : item.getQuantity();
            pair[1] += item.getTotalAmount() == null ? 0L : item.getTotalAmount();
            names.putIfAbsent(item.getTicketTypeId(), item.getTicketTypeName());
        }
        Map<Long, TicketType> types = ticketTypesByIds(agg.keySet());

        boolean byAmount = "AMOUNT".equalsIgnoreCase(sortBy);
        List<TopTicketTypeItem> list = new ArrayList<>(agg.size());
        agg.forEach((typeId, pair) -> {
            TicketType type = types.get(typeId);
            list.add(new TopTicketTypeItem(
                    typeId,
                    type != null && type.getName() != null ? type.getName() : names.get(typeId),
                    type == null ? null : type.getTicketCategory(),
                    type == null ? null : type.getPrice(),
                    pair[0],
                    pair[1],
                    yuan(pair[1])));
        });
        if (byAmount) {
            Comparator<TopTicketTypeItem> bySalesAmount = Comparator.comparingLong(
                    item -> item.salesAmount() == null ? 0L : item.salesAmount());
            list.sort(bySalesAmount.reversed());
        } else {
            list.sort(Comparator.comparingLong(TopTicketTypeItem::soldQuantity).reversed());
        }
        return list.size() <= size ? list : new ArrayList<>(list.subList(0, size));
    }

    // ==================== DASH-04 票种销量与场次分布 ====================

    /**
     * DASH-04：每个场次的票种销量构成（堆叠图数据）。
     *
     * <p>{@code ticketTypes} 为图例（按总销量降序），{@code sessions} 为每根柱子的切片；
     * 通用票（{@code order_item.session_id} 为空）不计入场次柱。
     *
     * @param eventId 活动 ID（可空 = 全部活动）
     * @param limit   场次柱子上限（默认 20，上限 50）；按销量降序截断
     */
    public SessionDistributionVo sessionDistribution(Long eventId, Integer limit) {
        int size = normalizeLimit(limit == null ? 20 : limit);
        List<OrderItem> items = paidOrderItems(eventId, null, null);

        Map<Long, Map<Long, long[]>> bySession = new LinkedHashMap<>();
        Map<Long, String> typeNames = new HashMap<>();
        Map<Long, String> sessionNames = new HashMap<>();
        for (OrderItem item : items) {
            if (item.getSessionId() == null || item.getTicketTypeId() == null) {
                continue;
            }
            Map<Long, long[]> slices = bySession.computeIfAbsent(item.getSessionId(),
                    k -> new LinkedHashMap<>());
            long[] pair = slices.computeIfAbsent(item.getTicketTypeId(), k -> new long[2]);
            pair[0] += item.getQuantity() == null ? 0 : item.getQuantity();
            typeNames.putIfAbsent(item.getTicketTypeId(), item.getTicketTypeName());
            if (item.getSessionName() != null) {
                sessionNames.putIfAbsent(item.getSessionId(), item.getSessionName());
            }
        }
        Map<Long, TicketType> types = ticketTypesByIds(typeNames.keySet());
        Map<Long, EventSession> sessions = sessionsByIds(bySession.keySet());

        // 图例：票种维度汇总，按总销量降序
        Map<Long, Long> typeTotals = new HashMap<>();
        bySession.values().forEach(slices -> slices.forEach(
                (typeId, pair) -> typeTotals.merge(typeId, pair[0], Long::sum)));
        List<SessionDistributionVo.LegendItem> legend = new ArrayList<>(typeTotals.size());
        typeTotals.forEach((typeId, total) -> {
            TicketType type = types.get(typeId);
            legend.add(new SessionDistributionVo.LegendItem(typeId,
                    type != null && type.getName() != null ? type.getName() : typeNames.get(typeId),
                    total));
        });
        legend.sort(Comparator.comparingLong(SessionDistributionVo.LegendItem::totalQuantity).reversed());

        List<SessionDistributionVo.SessionRow> rows = new ArrayList<>(bySession.size());
        bySession.forEach((sessionId, slices) -> {
            List<SessionDistributionVo.Slice> sliceList = new ArrayList<>(slices.size());
            long sessionTotal = 0L;
            for (Map.Entry<Long, long[]> entry : slices.entrySet()) {
                long quantity = entry.getValue()[0];
                sessionTotal += quantity;
                TicketType type = types.get(entry.getKey());
                sliceList.add(new SessionDistributionVo.Slice(entry.getKey(),
                        type != null && type.getName() != null
                                ? type.getName() : typeNames.get(entry.getKey()),
                        quantity));
            }
            sliceList.sort(Comparator.comparingLong(SessionDistributionVo.Slice::quantity).reversed());
            EventSession session = sessions.get(sessionId);
            rows.add(new SessionDistributionVo.SessionRow(
                    sessionId,
                    session == null ? sessionNames.get(sessionId) : session.getSessionName(),
                    session == null ? null : session.getSessionDate(),
                    sessionTotal,
                    sliceList));
        });
        rows.sort(Comparator.comparingLong(SessionDistributionVo.SessionRow::totalQuantity).reversed());
        List<SessionDistributionVo.SessionRow> capped =
                rows.size() <= size ? rows : new ArrayList<>(rows.subList(0, size));
        // 图表习惯按时间正序展示柱子，截断后再排回场次日期升序（日期为空的排在最后）
        Comparator<LocalDate> nullsLastDate = Comparator.nullsLast(Comparator.naturalOrder());
        Comparator<Long> nullsLastLong = Comparator.nullsLast(Comparator.naturalOrder());
        Comparator<SessionDistributionVo.SessionRow> bySessionDate = Comparator.comparing(
                SessionDistributionVo.SessionRow::sessionDate, nullsLastDate);
        capped.sort(bySessionDate.thenComparing(
                SessionDistributionVo.SessionRow::sessionId, nullsLastLong));
        return new SessionDistributionVo(legend, capped);
    }

    // ==================== DASH-05 报名与核销统计 ====================

    /**
     * DASH-05：报名（总数 / 待审 / 已通过 / 已驳回 / 已退回）+ 核销（今日 / 累计 / 异常 / 核销率）。
     *
     * @param eventId 活动 ID（可空 = 全部活动）
     */
    public SignupVerifyStatsVo signupVerifyStats(Long eventId) {
        LambdaQueryWrapper<SignupRecord> signupWrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            signupWrapper.eq(SignupRecord::getEventId, eventId);
        }
        List<SignupRecord> records = signupRecordMapper.selectList(signupWrapper);
        long pending = records.stream()
                .filter(r -> SignupRecord.STATUS_PENDING.equals(r.getStatus())).count();
        long approved = records.stream()
                .filter(r -> SignupRecord.STATUS_APPROVED.equals(r.getStatus())).count();
        long rejected = records.stream()
                .filter(r -> SignupRecord.STATUS_REJECTED.equals(r.getStatus())).count();
        long returned = records.stream()
                .filter(r -> SignupRecord.STATUS_RETURNED.equals(r.getStatus())).count();

        long verifyTotal = countVerifyRecords(eventId, false, null, null);
        long verifyAbnormal = countVerifyRecords(eventId, true, null, null);
        long verifyToday = countVerifyRecords(eventId, false,
                LocalDate.now().atStartOfDay(), LocalDate.now().plusDays(1).atStartOfDay());

        return new SignupVerifyStatsVo(records.size(), pending, approved, rejected, returned,
                verifyToday, verifyTotal, verifyAbnormal, verifyRate(eventId));
    }

    // ==================== DASH-06 移动端巡场看板 ====================

    /**
     * DASH-06：移动端巡场看板（今日销售额 / 核销率 / 入场趋势 / 待办数），扁平结构。
     *
     * @param eventId 活动 ID（可空 = 全部活动）
     */
    public PatrolBoardVo patrol(Long eventId) {
        LocalDate today = LocalDate.now();
        LocalDateTime dayStart = today.atStartOfDay();
        LocalDateTime dayEnd = today.plusDays(1).atStartOfDay();

        LambdaQueryWrapper<Order> orderWrapper = new LambdaQueryWrapper<>();
        orderWrapper.in(Order::getStatus, PAID_ORDER_STATUSES);
        orderWrapper.ge(Order::getPayTime, dayStart).lt(Order::getPayTime, dayEnd);
        if (eventId != null) {
            orderWrapper.eq(Order::getEventId, eventId);
        }
        List<Order> todayOrders = orderMapper.selectList(orderWrapper);
        long todaySalesAmount = todayOrders.stream()
                .mapToLong(o -> o.getPaidAmount() == null ? 0L : o.getPaidAmount()).sum();

        List<VerifyRecord> todayVerify = verifyRecords(eventId, dayStart, dayEnd);
        Map<String, Long> byHour = new TreeMap<>();
        for (VerifyRecord record : todayVerify) {
            if (record.getVerifyTime() == null) {
                continue;
            }
            byHour.merge(record.getVerifyTime().format(HOUR_FMT), 1L, Long::sum);
        }
        List<PatrolBoardVo.TrendPoint> trend = new ArrayList<>(byHour.size());
        byHour.forEach((time, count) -> trend.add(new PatrolBoardVo.TrendPoint(time, count)));

        LambdaQueryWrapper<SignupRecord> signupWrapper = new LambdaQueryWrapper<>();
        signupWrapper.eq(SignupRecord::getStatus, SignupRecord.STATUS_PENDING);
        if (eventId != null) {
            signupWrapper.eq(SignupRecord::getEventId, eventId);
        }
        Long pendingSignup = signupRecordMapper.selectCount(signupWrapper);

        QueryWrapper<RefundApply> refundWrapper = new QueryWrapper<>();
        refundWrapper.in("status", REFUND_TODO_STATUSES);
        if (eventId != null) {
            refundWrapper.eq("event_id", eventId);
        }
        Long refundTodo = refundApplyMapper.selectCount(refundWrapper);

        long pendingSignupCount = pendingSignup == null ? 0L : pendingSignup;
        long refundTodoCount = refundTodo == null ? 0L : refundTodo;

        return new PatrolBoardVo(
                todaySalesAmount,
                yuan(todaySalesAmount),
                todayOrders.size(),
                todayVerify.size(),
                todayVerify.size(),
                verifyRate(eventId),
                trend,
                pendingSignupCount + refundTodoCount,
                pendingSignupCount,
                refundTodoCount,
                LocalDateTime.now());
    }

    // ==================== 内部：取数 ====================

    /** 已支付订单的订单明细（按活动过滤，无时间过滤）。 */
    private List<OrderItem> paidOrderItems(Long eventId, LocalDateTime startTime, LocalDateTime endTime) {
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
            return List.of();
        }
        LambdaQueryWrapper<OrderItem> itemWrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            itemWrapper.eq(OrderItem::getEventId, eventId);
        }
        return orderItemMapper.selectList(itemWrapper).stream()
                .filter(item -> paidOrderIds.contains(item.getOrderId()))
                .toList();
    }

    private Map<Long, TicketType> ticketTypesByIds(java.util.Collection<Long> ids) {
        List<Long> distinct = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            return Map.of();
        }
        return ticketTypeMapper.selectBatchIds(distinct).stream()
                .collect(Collectors.toMap(TicketType::getId, t -> t, (a, b) -> a));
    }

    private Map<Long, EventSession> sessionsByIds(java.util.Collection<Long> ids) {
        List<Long> distinct = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            return Map.of();
        }
        return eventSessionMapper.selectBatchIds(distinct).stream()
                .collect(Collectors.toMap(EventSession::getId, s -> s, (a, b) -> a));
    }

    /** 核销记录条数（入场人次口径）：{@code isRevoked=false} 为正常，{@code true} 为已撤销（异常）。 */
    private long countVerifyRecords(Long eventId, boolean revoked,
                                    LocalDateTime startTime, LocalDateTime endTime) {
        QueryWrapper<VerifyRecord> wrapper = new QueryWrapper<>();
        wrapper.eq("is_revoked", revoked ? 1 : 0);
        if (eventId != null) {
            wrapper.eq("event_id", eventId);
        }
        if (startTime != null) {
            wrapper.ge("verify_time", startTime);
        }
        if (endTime != null) {
            wrapper.lt("verify_time", endTime);
        }
        Long count = verifyRecordMapper.selectCount(wrapper);
        return count == null ? 0L : count;
    }

    private List<VerifyRecord> verifyRecords(Long eventId, LocalDateTime startTime, LocalDateTime endTime) {
        QueryWrapper<VerifyRecord> wrapper = new QueryWrapper<>();
        wrapper.eq("is_revoked", 0);
        if (eventId != null) {
            wrapper.eq("event_id", eventId);
        }
        if (startTime != null) {
            wrapper.ge("verify_time", startTime);
        }
        if (endTime != null) {
            wrapper.lt("verify_time", endTime);
        }
        return verifyRecordMapper.selectList(wrapper);
    }

    /** 核销率：已核销票券数（去重）/ 已出票且未作废票券数；分母为 0 返回 null。 */
    private BigDecimal verifyRate(Long eventId) {
        LambdaQueryWrapper<Ticket> ticketWrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            ticketWrapper.eq(Ticket::getEventId, eventId);
        }
        long issued = ticketMapper.selectList(ticketWrapper).stream()
                .filter(t -> !Ticket.STATUS_VOIDED.equals(t.getStatus()))
                .count();
        if (issued == 0) {
            return null;
        }
        long verified = verifyRecords(eventId, null, null).stream()
                .map(VerifyRecord::getTicketId)
                .filter(Objects::nonNull)
                .distinct()
                .count();
        return BigDecimal.valueOf(verified)
                .divide(BigDecimal.valueOf(issued), 4, RoundingMode.HALF_UP);
    }

    // ==================== 内部：通用工具 ====================

    /** 条数归一化：缺失取 10，上限 50。 */
    private int normalizeLimit(Integer limit) {
        if (limit == null || limit < 1) {
            return 10;
        }
        return Math.min(limit, 50);
    }

    /** 分 → 元（2 位小数）。 */
    private BigDecimal yuan(long amountInCents) {
        return BigDecimal.valueOf(amountInCents)
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }
}
