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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

    /** 已支付订单状态（与 OrderService 保持一致）。口径唯一来源：{@link ReportCaliber}。 */
    private static final List<String> PAID_ORDER_STATUSES = ReportCaliber.PAID_ORDER_STATUSES;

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
        List<Map<String, Object>> rows = orderItemMapper.aggregatePaidByTicketType(
                eventId, PAID_ORDER_STATUSES, null, null);

        Map<Long, TicketType> types = ticketTypesByIds(
                rows.stream().map(row -> longOf(row.get("ticketTypeId"))).toList());

        boolean byAmount = "AMOUNT".equalsIgnoreCase(sortBy);
        List<TopTicketTypeItem> list = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            Long typeId = longOf(row.get("ticketTypeId"));
            if (typeId == null) {
                continue;
            }
            TicketType type = types.get(typeId);
            Object nameFromRow = row.get("ticketTypeName");
            long quantity = longOf(row.get("quantity"));
            long amount = longOf(row.get("totalAmount"));
            list.add(new TopTicketTypeItem(
                    typeId,
                    type != null && type.getName() != null ? type.getName()
                            : (nameFromRow == null ? null : nameFromRow.toString()),
                    type == null ? null : type.getTicketCategory(),
                    type == null ? null : type.getPrice(),
                    quantity,
                    amount,
                    yuan(amount)));
        }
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
        List<Map<String, Object>> aggRows = orderItemMapper.aggregatePaidBySession(
                eventId, PAID_ORDER_STATUSES, null, null);

        Map<Long, Map<Long, long[]>> bySession = new LinkedHashMap<>();
        Map<Long, String> typeNames = new HashMap<>();
        Map<Long, String> sessionNames = new HashMap<>();
        for (Map<String, Object> row : aggRows) {
            Long sessionId = longOf(row.get("sessionId"));
            Long typeId = longOf(row.get("ticketTypeId"));
            if (sessionId == null || typeId == null) {
                continue;
            }
            Map<Long, long[]> slices = bySession.computeIfAbsent(sessionId,
                    k -> new LinkedHashMap<>());
            slices.computeIfAbsent(typeId, k -> new long[1])[0] += longOf(row.get("quantity"));
            Object typeName = row.get("ticketTypeName");
            if (typeName != null) {
                typeNames.putIfAbsent(typeId, typeName.toString());
            }
            Object sessionName = row.get("sessionName");
            if (sessionName != null) {
                sessionNames.putIfAbsent(sessionId, sessionName.toString());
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
        // ★ 2026-10-15（P0-4）：原「全表 selectList + 内存数四种状态」改为 GROUP BY status。
        // total 口径不变 = 全部状态之和（不是只数这四种），故累加所有分组。
        QueryWrapper<SignupRecord> signupWrapper = new QueryWrapper<>();
        signupWrapper.select("status AS statusKey", "COUNT(*) AS cnt");
        if (eventId != null) {
            signupWrapper.eq("event_id", eventId);
        }
        signupWrapper.groupBy("status");
        long total = 0L;
        long pending = 0L;
        long approved = 0L;
        long rejected = 0L;
        long returned = 0L;
        for (Map<String, Object> row : signupRecordMapper.selectMaps(signupWrapper)) {
            Object statusKey = row.get("statusKey");
            long count = longOf(row.get("cnt"));
            total += count;
            String status = statusKey == null ? null : statusKey.toString();
            if (SignupRecord.STATUS_PENDING.equals(status)) {
                pending = count;
            } else if (SignupRecord.STATUS_APPROVED.equals(status)) {
                approved = count;
            } else if (SignupRecord.STATUS_REJECTED.equals(status)) {
                rejected = count;
            } else if (SignupRecord.STATUS_RETURNED.equals(status)) {
                returned = count;
            }
        }

        long verifyTotal = countVerifyRecords(eventId, false, null, null);
        long verifyAbnormal = countVerifyRecords(eventId, true, null, null);
        long verifyToday = countVerifyRecords(eventId, false,
                LocalDate.now().atStartOfDay(), LocalDate.now().plusDays(1).atStartOfDay());

        return new SignupVerifyStatsVo(total, pending, approved, rejected, returned,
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

        // ★ 2026-10-15（P0-4）：今日订单原「全表 selectList + 内存求和/计数」改为 SQL 聚合。
        QueryWrapper<Order> orderAgg = new QueryWrapper<>();
        orderAgg.select("IFNULL(SUM(paid_amount), 0) AS salesAmount", "COUNT(*) AS orderCount");
        orderAgg.in("status", PAID_ORDER_STATUSES);
        orderAgg.ge("pay_time", dayStart).lt("pay_time", dayEnd);
        if (eventId != null) {
            orderAgg.eq("event_id", eventId);
        }
        Map<String, Object> orderAggRow = firstRow(orderMapper.selectMaps(orderAgg));
        long todaySalesAmount = longOf(orderAggRow.get("salesAmount"));
        long todayOrderCount = longOf(orderAggRow.get("orderCount"));

        // 今日核销：条数走 SQL 计数，小时趋势走 GROUP BY（原先也是全表捞进内存）
        QueryWrapper<VerifyRecord> verifyCnt = new QueryWrapper<>();
        verifyCnt.select("COUNT(*) AS cnt");
        applyTodayVerifyScope(verifyCnt, eventId, dayStart, dayEnd);
        long todayVerifyCount = longOf(firstRow(verifyRecordMapper.selectMaps(verifyCnt)).get("cnt"));

        QueryWrapper<VerifyRecord> verifyByHour = new QueryWrapper<>();
        verifyByHour.select("DATE_FORMAT(verify_time, '%H:00') AS hourKey", "COUNT(*) AS cnt");
        applyTodayVerifyScope(verifyByHour, eventId, dayStart, dayEnd);
        verifyByHour.groupBy("DATE_FORMAT(verify_time, '%H:00')");
        verifyByHour.orderByAsc("hourKey");
        List<PatrolBoardVo.TrendPoint> trend = new ArrayList<>();
        for (Map<String, Object> row : verifyRecordMapper.selectMaps(verifyByHour)) {
            Object hourKey = row.get("hourKey");
            if (hourKey == null) {
                // verify_time 为空的记录原 Java 实现会跳过，不进趋势
                continue;
            }
            trend.add(new PatrolBoardVo.TrendPoint(hourKey.toString(), longOf(row.get("cnt"))));
        }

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
                todayOrderCount,
                todayVerifyCount,
                todayVerifyCount,
                verifyRate(eventId),
                trend,
                pendingSignupCount + refundTodoCount,
                pendingSignupCount,
                refundTodoCount,
                LocalDateTime.now());
    }

    /** 今日核销口径：正常（is_revoked=0）+ 活动 + 当日时间窗。 */
    private void applyTodayVerifyScope(QueryWrapper<VerifyRecord> wrapper, Long eventId,
                                       LocalDateTime dayStart, LocalDateTime dayEnd) {
        wrapper.eq("is_revoked", 0);
        if (eventId != null) {
            wrapper.eq("event_id", eventId);
        }
        wrapper.ge("verify_time", dayStart).lt("verify_time", dayEnd);
    }

    // ==================== 内部：取数 ====================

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

    /**
     * 核销率：已核销票券数（去重）/ 有效售票张数；分母为 0 返回 null。
     *
     * <p>★ 2026-10-15（P0-4）：原「全表票券 + 全表核销记录进内存去重计数」改为
     * {@code SUM(CASE WHEN ...)} + {@code COUNT(DISTINCT ticket_id)}，
     * 与 {@code ReportService#verifyReport} 同款口径与写法。
     * 核销记录是行数增长最快的表（VIP 多次入场一人多行），巡场看板每次轮询都调这里。
     *
     * <p>★ 2026-10-27（B0-1/B0-2）：分母改走 {@link ReportCaliber#ISSUED_TICKET_CONDITION}
     * （排除转让受让与补发的副本票）。原 {@code status <> VOIDED} 会把转让新票算进分母，
     * 与 {@code ReportService#overview} 的核销率对不上 —— 同一屏上「巡场核销率」与
     * 「看板核销率」两个数不一样，是现场最没法解释的一类差异。
     */
    private BigDecimal verifyRate(Long eventId) {
        QueryWrapper<Ticket> ticketWrapper = new QueryWrapper<>();
        // IFNULL 必须包在 SUM 外层：空集时 SUM(CASE ...) 返回 NULL（不是 0），
        // 直接拆箱会 NPE —— 「查一个没有票种的活动」是最常见的调用场景。
        ticketWrapper.select("IFNULL(SUM(CASE WHEN " + ReportCaliber.ISSUED_TICKET_CONDITION
                + " THEN 1 ELSE 0 END), 0) AS issued");
        if (eventId != null) {
            ticketWrapper.eq("event_id", eventId);
        }
        long issued = longOf(firstRow(ticketMapper.selectMaps(ticketWrapper)).get("issued"));
        if (issued == 0) {
            return null;
        }
        // 分子限定在分母集合内（本活动有效票），否则已作废票的历史核销记录会把核销率顶过 100%
        QueryWrapper<VerifyRecord> verifyWrapper = new QueryWrapper<>();
        verifyWrapper.select("COUNT(DISTINCT ticket_id) AS verified");
        verifyWrapper.eq("is_revoked", 0);
        if (eventId != null) {
            verifyWrapper.eq("event_id", eventId);
        }
        verifyWrapper.inSql("ticket_id", ReportCaliber.issuedTicketIdsSql(eventId, null, null, null));
        long verified = longOf(firstRow(verifyRecordMapper.selectMaps(verifyWrapper)).get("verified"));
        if (verified > issued) {
            // 防御：数据异常时也不让比率突破 100%（例如历史票券缺 source 标记）
            verified = issued;
        }
        return BigDecimal.valueOf(verified)
                .divide(BigDecimal.valueOf(issued), 4, RoundingMode.HALF_UP);
    }

    // ==================== 内部：通用工具 ====================

    /** 取聚合结果首行（无结果时返回空 Map，避免各处判空）。 */
    private Map<String, Object> firstRow(List<Map<String, Object>> rows) {
        return rows == null || rows.isEmpty() ? Map.of() : rows.get(0);
    }

    /** 聚合列取值：null 安全（{@code SUM} 空集为 NULL、JDBC 可能给 BigInteger/Long）。 */
    private Long longOf(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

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
