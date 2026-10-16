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
import com.manzhan.domain.signup.entity.SignupRecord;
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

    /** SQL 字面量用的日期时间格式（{@code yyyy-MM-dd HH:mm:ss}，MySQL / MariaDB 可直接解析）。 */
    private static final DateTimeFormatter SQL_DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 场次维度的核销聚合（{@code verified} = 去重票数，{@code entry} = 入场人次）。 */
    private record SessionVerifyAgg(long verified, long entry) {
    }

    /** 空聚合（场次无核销记录时的兜底值）。 */
    private static final SessionVerifyAgg EMPTY_VERIFY_AGG = new SessionVerifyAgg(0L, 0L);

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
        // ★ 2026-10-14 改造（原实现：对 order / ticket 各做一次全量 selectList，
        //   再在 JVM 里 stream 求和计数）。
        //   看板每 60 秒轮询本接口，10 万级订单下等于「每分钟把整表拉进堆内存」，
        //   是明确的容量炸点。改为 SQL 聚合后，数据库只回一行汇总值，
        //   网络传输与堆占用从 O(行数) 降到 O(1)。
        long salesAmount;
        long orderCount;
        long payOrderCount;
        {
            QueryWrapper<Order> ow = new QueryWrapper<>();
            ow.select("IFNULL(SUM(paid_amount), 0) AS salesAmount",
                    "COUNT(*) AS orderCount",
                    "SUM(CASE WHEN pay_time IS NOT NULL THEN 1 ELSE 0 END) AS paidOrderCount");
            applyOrderScope(ow, eventId, startTime, endTime);
            Map<String, Object> agg = firstRow(orderMapper.selectMaps(ow));
            salesAmount = longOf(agg.get("salesAmount"));
            orderCount = longOf(agg.get("orderCount"));
            payOrderCount = longOf(agg.get("paidOrderCount"));
        }

        // 票券口径：已出票 = 全部 − 已作废（同为 SQL 侧一次算完）
        //
        // ★ 2026-10-16（B1-1）：原实现只按 eventId / sessionId 过滤，**完全忽略
        // startTime / endTime**。前端 index.vue 的 loadOverview() 会并发取本期与
        // 上一同长周期两期做环比，于是 ticketCount 两期恒等 → 「票券销量」卡的
        // 环比被算成恒定 0.00%。窗口在此补齐（出票时间取 ticket.created_at）。
        long issued;
        long voided;
        {
            QueryWrapper<Ticket> tw = new QueryWrapper<>();
            tw.select("SUM(CASE WHEN status = '" + Ticket.STATUS_VOIDED + "' THEN 1 ELSE 0 END) AS voided",
                    "SUM(CASE WHEN status <> '" + Ticket.STATUS_VOIDED + "' THEN 1 ELSE 0 END) AS issued");
            applyTicketScope(tw, eventId, sessionId, startTime, endTime);
            Map<String, Object> agg = firstRow(ticketMapper.selectMaps(tw));
            issued = longOf(agg.get("issued"));
            voided = longOf(agg.get("voided"));
        }

        // 核销口径
        //
        // ★ 2026-10-16（B1-1）：同上，原实现未按时间过滤，verifyRate 的两期
        // 恒等 → 「核销率」卡的环比恒为 0.00pp。此处按 verify_time 圈定。
        //
        // ⚠️ 核销率的分子与分母**故意用不同时间轴**：
        //    分母 = 区间内**出票**的票（ticket.created_at）；
        //    分子 = 区间内**被核销**的票（verify_record.verify_time）。
        //    「近 7 天核销率」= 近 7 天核销掉的票 / 近 7 天发出的票，
        //    这与 BR 6.5 的推荐口径一致，也是票务行业的通行算法。
        //    若强行统一成同一时间轴，跨区间核销（早买的票今天核销）会被漏算。
        QueryWrapper<VerifyRecord> vw = new QueryWrapper<>();
        vw.eq("is_revoked", 0);
        applyVerifyScope(vw, eventId, sessionId, startTime, endTime);
        Long verifyCount = verifyRecordMapper.selectCount(vw);

        // 报名数 / 已签到数
        //
        // ★ 2026-10-16（B1-1）：原实现是 selectCount(null) 与只带 checked_in=1 的
        // 裸查询 —— 无活动、无时间过滤，等于「全库历史总数」。既与契约 API-DASH-01
        // 的时间范围参数不符，也让每 60 秒轮询白白全表计数两次。
        QueryWrapper<SignupRecord> sw = new QueryWrapper<>();
        applySignupScope(sw, eventId, startTime, endTime);
        Long signupCount = signupRecordMapper.selectCount(sw);

        // 已签到：按 checkin_time 圈定而非 created_at —— 签到是行为发生的时间点，
        // 用报名时间会把「上周报名、本周签到」的人算进本周。
        // 场次维度不适用（见 applySignupScope 的说明）。
        QueryWrapper<SignupRecord> cw = new QueryWrapper<>();
        cw.eq("checked_in", 1);
        if (eventId != null) {
            cw.eq("event_id", eventId);
        }
        if (startTime != null) {
            cw.ge("checkin_time", startTime);
        }
        if (endTime != null) {
            cw.le("checkin_time", endTime);
        }
        Long checkedInCount = signupRecordMapper.selectCount(cw);

        BigDecimal verifyRate = issued == 0 ? null
                : BigDecimal.valueOf(verifyCount == null ? 0 : verifyCount)
                .divide(BigDecimal.valueOf(issued), 4, java.math.RoundingMode.HALF_UP);

        Map<String, Object> m = new HashMap<>();
        m.put("salesAmount", salesAmount);
        m.put("orderCount", (int) orderCount);
        m.put("paidOrderCount", (int) payOrderCount);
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

    /**
     * 趋势：按支付成功日/时聚合。
     *
     * <p>★ 2026-10-14 改造：原实现全量取订单后在内存用 TreeMap 分组，
     * 改为 SQL {@code GROUP BY} 时间桶 —— 分组、求和、排序全部下沉到数据库，
     * 返回行数从「订单总数」降到「时间桶数」（小时粒度最多几十行）。
     */
    public List<Map<String, Object>> salesTrend(Long eventId, LocalDateTime startTime,
                                                LocalDateTime endTime, String granularity) {
        boolean byHour = !"DAY".equals(granularity);
        String bucket = byHour
                ? "DATE_FORMAT(pay_time, '%Y-%m-%d %H:00')"
                : "DATE_FORMAT(pay_time, '%Y-%m-%d')";

        QueryWrapper<Order> ow = new QueryWrapper<>();
        ow.select(bucket + " AS time",
                "IFNULL(SUM(paid_amount), 0) AS salesAmount",
                "COUNT(*) AS orderCount");
        // ★ 2026-10-16（B1-2）：原实现走 applyOrderScope，按 order.created_at 圈定，
        // 但分组字段是 DATE_FORMAT(pay_time, …)。**筛选字段与分组字段不在同一时间轴**，
        // 后果有二：
        //   1. 桶会溢出请求区间 —— 区间末创建的订单若在区间外支付，它的 pay_time 桶
        //      仍会出现在响应里，X 轴上凭空多出一格；
        //   2. 接口文档（API-CONTRACTS.md DASH-02）写的是「按支付成功时间归集」，
        //      实现与契约不符。
        // 改为按 pay_time 圈定，与分组字段对齐。对销售大盘而言，收入按**收款时间**
        // 归属也是通行口径（跨日支付的下单应计入收款当日，而非下单当日）。
        applyOrderPayScope(ow, eventId, startTime, endTime);
        ow.isNotNull("pay_time");
        ow.groupBy(bucket);
        // 原实现用 TreeMap 保证按时间升序，这里用 ORDER BY 等价替代
        ow.orderByAsc(bucket);

        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : orderMapper.selectMaps(ow)) {
            Object time = row.get("time");
            list.add(Map.of(
                    "time", time == null ? "" : time.toString(),
                    "salesAmount", longOf(row.get("salesAmount")),
                    "orderCount", (int) longOf(row.get("orderCount"))));
        }
        return list;
    }

    // ==================== RPT-01 销售日报 ====================

    /**
     * RPT-01 销售日报。
     *
     * <p>★ 2026-10-14 改造：原实现取全量订单（还要再取两遍退款）后在内存分组求和；
     * 改为 SQL 聚合 + {@code GROUP BY} 日期桶。
     *
     * <p><b>刻意保留的一处口径不一致</b>：退款「总额」用
     * {@code actual_amount ?? apply_amount}，而按日分组用的是 {@code IFNULL(actual_amount, 0)}
     * （即不退化到 apply_amount）。这是改造前就存在的差异，本次<b>原样保留</b>——
     * 报表口径的调整应当是一次有意识的业务决策，不该混在性能重构里顺手改掉。
     */
    public Map<String, Object> salesDaily(String startDate, String endDate, Long eventId,
                                          String granularity) {
        LocalDateTime start = java.time.LocalDate.parse(startDate).atStartOfDay();
        LocalDateTime end = java.time.LocalDate.parse(endDate).atTime(23, 59, 59);

        // ---- 销售侧（范围口径与原实现一致：按 order.created_at 圈定，再筛 pay_time 非空）----
        QueryWrapper<Order> sumWrapper = new QueryWrapper<>();
        sumWrapper.select(
                "COUNT(*) AS placeOrderCount",
                "SUM(CASE WHEN pay_time IS NOT NULL THEN 1 ELSE 0 END) AS paidOrderCount",
                "IFNULL(SUM(CASE WHEN pay_time IS NOT NULL THEN paid_amount ELSE 0 END), 0) AS salesAmount");
        applyOrderScope(sumWrapper, eventId, start, end);
        Map<String, Object> orderAgg = firstRow(orderMapper.selectMaps(sumWrapper));
        long placeOrderCount = longOf(orderAgg.get("placeOrderCount"));
        long paidOrderCount = longOf(orderAgg.get("paidOrderCount"));
        long salesAmount = longOf(orderAgg.get("salesAmount"));

        boolean byMonth = "MONTH".equals(granularity);
        String bucket = byMonth ? "DATE_FORMAT(pay_time, '%Y-%m')" : "DATE_FORMAT(pay_time, '%Y-%m-%d')";

        // ---- 按日/月聚合销售额与订单数 ----
        QueryWrapper<Order> dailyWrapper = new QueryWrapper<>();
        dailyWrapper.select(bucket + " AS date",
                "IFNULL(SUM(paid_amount), 0) AS salesAmount",
                "COUNT(*) AS orderCount");
        applyOrderScope(dailyWrapper, eventId, start, end);
        dailyWrapper.isNotNull("pay_time");
        dailyWrapper.groupBy(bucket);
        dailyWrapper.orderByAsc(bucket);
        List<Map<String, Object>> dailyRows = orderMapper.selectMaps(dailyWrapper);

        // ---- 退款侧：总额（actual ?? apply）与按日（仅 actual）分两次算，复刻原口径 ----
        QueryWrapper<RefundApply> refundSumWrapper = new QueryWrapper<>();
        refundSumWrapper.select("IFNULL(SUM(CASE WHEN actual_amount IS NULL "
                + "THEN IFNULL(apply_amount, 0) ELSE actual_amount END), 0) AS refundAmount");
        refundSumWrapper.eq("status", RefundApply.STATUS_REFUNDED);
        refundSumWrapper.ge("refund_time", start).le("refund_time", end);
        if (eventId != null) {
            refundSumWrapper.eq("event_id", eventId);
        }
        long refundAmount = longOf(firstRow(refundApplyMapper.selectMaps(refundSumWrapper))
                .get("refundAmount"));

        String refundBucket = byMonth
                ? "DATE_FORMAT(refund_time, '%Y-%m')" : "DATE_FORMAT(refund_time, '%Y-%m-%d')";
        QueryWrapper<RefundApply> refundDailyWrapper = new QueryWrapper<>();
        refundDailyWrapper.select(refundBucket + " AS date",
                "IFNULL(SUM(actual_amount), 0) AS refundAmount");
        refundDailyWrapper.eq("status", RefundApply.STATUS_REFUNDED);
        refundDailyWrapper.ge("refund_time", start).le("refund_time", end);
        if (eventId != null) {
            refundDailyWrapper.eq("event_id", eventId);
        }
        refundDailyWrapper.groupBy(refundBucket);
        Map<String, Long> refundByDay = new HashMap<>();
        for (Map<String, Object> row : refundApplyMapper.selectMaps(refundDailyWrapper)) {
            Object date = row.get("date");
            if (date != null) {
                refundByDay.put(date.toString(), longOf(row.get("refundAmount")));
            }
        }

        // 行集合以「有支付的日期」为准（与原实现一致：有退款无支付的日期不单独出行）
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : dailyRows) {
            Object date = row.get("date");
            if (date == null) {
                continue;
            }
            String dateKey = date.toString();
            long daySales = longOf(row.get("salesAmount"));
            long refund = refundByDay.getOrDefault(dateKey, 0L);
            Map<String, Object> line = new HashMap<>();
            line.put("date", dateKey);
            line.put("salesAmount", daySales);
            line.put("orderCount", (int) longOf(row.get("orderCount")));
            line.put("refundAmount", refund);
            line.put("netIncome", daySales - refund);
            list.add(line);
        }

        long ticketCount = countSoldTickets(eventId);
        BigDecimal payRate = placeOrderCount == 0 ? null
                : BigDecimal.valueOf(paidOrderCount)
                .divide(BigDecimal.valueOf(placeOrderCount), 4, java.math.RoundingMode.HALF_UP);
        Map<String, Object> summary = new HashMap<>();
        summary.put("salesAmount", salesAmount);
        summary.put("orderCount", (int) paidOrderCount);
        summary.put("placeOrderCount", (int) placeOrderCount);
        summary.put("payRate", payRate);
        summary.put("refundAmount", refundAmount);
        summary.put("netIncome", salesAmount - refundAmount);
        summary.put("ticketCount", ticketCount);
        return Map.of("summary", summary, "list", list);
    }

    // ==================== RPT-02 核销报表 ====================

    /**
     * RPT-02 核销报表。
     *
     * <p>★ 2026-10-14 改造：原实现取全量核销记录 + 全量票券后在内存分组、去重、计数；
     * 改为 SQL {@code GROUP BY} + {@code COUNT(DISTINCT ticket_id)}。
     * 核销记录是全部业务表里行数增长最快的（VIP 多次入场一人可产生多条），
     * 原写法在 10 万级下最危险。
     */
    public Map<String, Object> verifyReport(Long eventId, Long sessionId,
                                            LocalDateTime startTime, LocalDateTime endTime,
                                            String groupBy, boolean abnormalOnly) {
        // ---- 汇总：四类计数全部下沉到 SQL ----
        QueryWrapper<VerifyRecord> sumWrapper = new QueryWrapper<>();
        sumWrapper.select("COUNT(DISTINCT ticket_id) AS verifyCount",
                "COUNT(*) AS entryCount",
                "IFNULL(SUM(is_revoked), 0) AS abnormalCount");
        applyVerifyScope(sumWrapper, eventId, sessionId, startTime, endTime, abnormalOnly);
        Map<String, Object> agg = firstRow(verifyRecordMapper.selectMaps(sumWrapper));
        long verifyCount = longOf(agg.get("verifyCount"));
        long entryCount = longOf(agg.get("entryCount"));
        long abnormalCount = longOf(agg.get("abnormalCount"));

        // ---- 核销率 = 已核销票券 / (已出票 − 已作废)；票券只按 event 圈定（与原实现一致）----
        QueryWrapper<Ticket> tw = new QueryWrapper<>();
        tw.select("SUM(CASE WHEN status <> '" + Ticket.STATUS_VOIDED + "' THEN 1 ELSE 0 END) AS issued");
        if (eventId != null) {
            tw.eq("event_id", eventId);
        }
        long issued = longOf(firstRow(ticketMapper.selectMaps(tw)).get("issued"));
        BigDecimal verifyRate = issued == 0 ? null
                : BigDecimal.valueOf(verifyCount).divide(BigDecimal.valueOf(issued), 4,
                java.math.RoundingMode.HALF_UP);

        // ---- 分组明细 ----
        String groupExpr;
        if ("VERIFIER".equals(groupBy)) {
            groupExpr = "verify_admin_id";
        } else if ("HOUR".equals(groupBy)) {
            groupExpr = "DATE_FORMAT(verify_time, '%Y-%m-%d %H:00')";
        } else {
            groupExpr = "session_id";
        }
        QueryWrapper<VerifyRecord> groupWrapper = new QueryWrapper<>();
        // 核销人姓名取其分组内任一值（同一 admin_id 对应的姓名必然相同）
        groupWrapper.select(groupExpr + " AS groupKey",
                ("VERIFIER".equals(groupBy) ? "MAX(verify_admin_name)" : "NULL") + " AS groupName",
                "COUNT(DISTINCT ticket_id) AS verifyCount",
                "COUNT(*) AS entryCount",
                "IFNULL(SUM(is_revoked), 0) AS abnormalCount");
        applyVerifyScope(groupWrapper, eventId, sessionId, startTime, endTime, abnormalOnly);
        groupWrapper.groupBy(groupExpr);
        groupWrapper.orderByAsc(groupExpr);

        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : verifyRecordMapper.selectMaps(groupWrapper)) {
            Object keyObj = row.get("groupKey");
            // 原实现用 String.valueOf(...)，对 null 得到字符串 "null" —— 保持一致
            String key = keyObj == null ? "null" : keyObj.toString();
            String groupName;
            if ("VERIFIER".equals(groupBy)) {
                Object name = row.get("groupName");
                groupName = name == null ? key : name.toString();
            } else if ("SESSION".equals(groupBy)) {
                groupName = keyObj == null ? "通用票（未绑场次）" : sessionNameOf(longOf(keyObj));
            } else {
                groupName = key;
            }
            Map<String, Object> line = new HashMap<>();
            line.put("groupKey", key);
            line.put("groupName", groupName);
            line.put("verifyCount", longOf(row.get("verifyCount")));
            line.put("entryCount", (int) longOf(row.get("entryCount")));
            line.put("abnormalCount", longOf(row.get("abnormalCount")));
            list.add(line);
        }

        Map<String, Object> summary = new HashMap<>();
        summary.put("verifyCount", verifyCount);
        summary.put("entryCount", (int) entryCount);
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
        Map<Long, SessionVerifyAgg> verifyBySession = verifyAggBySession(eventId, startTime, endTime);
        Map<Long, Long> salesBySession = salesAmountBySession(eventId, startTime, endTime);

        List<SessionReportVo.SessionRow> rows = new ArrayList<>(sessions.size());
        long totalSold = 0L;
        long totalVerified = 0L;
        long totalEntry = 0L;
        long totalSales = 0L;
        for (EventSession session : sessions) {
            Long sessionId = session.getId();
            long sold = soldBySession.getOrDefault(sessionId, 0L);
            SessionVerifyAgg verifyAgg = verifyBySession.getOrDefault(sessionId, EMPTY_VERIFY_AGG);
            long verified = verifyAgg.verified();
            long entry = verifyAgg.entry();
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

    /**
     * 订单查询范围（与 {@link #baseOrderWrapper} 同口径）。
     *
     * <p>额外提供一份 {@code QueryWrapper} 版本，是因为 SQL 聚合需要
     * {@code select("SUM(...) AS x")} 这种字符串片段，而该能力只在
     * {@code QueryWrapper} 上有（{@code LambdaQueryWrapper} 的 select 只接受方法引用）。
     */
    private static void applyOrderScope(QueryWrapper<Order> wrapper, Long eventId,
                                        LocalDateTime start, LocalDateTime end) {
        if (eventId != null) {
            wrapper.eq("event_id", eventId);
        }
        if (start != null) {
            wrapper.ge("created_at", start);
        }
        if (end != null) {
            wrapper.le("created_at", end);
        }
    }

    /**
     * 订单的**收款时间**区间过滤（{@code pay_time}）。
     *
     * <p>与 {@link #applyOrderScope} 的唯一区别是把时间轴从 {@code created_at}
     * 换成 {@code pay_time}，用于「按支付成功时间归集」的聚合（DASH-02 销售趋势）。
     *
     * <p>仅 DASH-02 使用。{@code salesDaily}（RPT-01）仍走 {@code applyOrderScope}
     * —— 那是改造前就有、且在类注释中明确「刻意保留」的口径，不在本次修正范围内。
     */
    private static void applyOrderPayScope(QueryWrapper<Order> wrapper, Long eventId,
                                           LocalDateTime start, LocalDateTime end) {
        if (eventId != null) {
            wrapper.eq("event_id", eventId);
        }
        if (start != null) {
            wrapper.ge("pay_time", start);
        }
        if (end != null) {
            wrapper.le("pay_time", end);
        }
    }

    // ==================== B1-1 新增：非订单侧的区间过滤 ====================
    //
    // 背景：DASH-01 的 startTime / endTime 原先只作用于 order 表，Ticket /
    // VerifyRecord / SignupRecord 三张表完全不过滤，导致前端「本期 vs 上期」的
    // 环比角标对核销率、票券销量恒为 0。以下三个方法把区间语义补齐，
    // 与 applyOrderScope 保持同一套「null = 不限」的写法。

    /**
     * 票券（ticket）区间过滤：活动 + 场次 + 出票时间（{@code created_at}）。
     *
     * <p>票券表没有独立的「出票时间」列，出票即 insert，故取 {@code created_at}。
     */
    private static void applyTicketScope(QueryWrapper<Ticket> wrapper, Long eventId,
                                         Long sessionId, LocalDateTime start, LocalDateTime end) {
        if (eventId != null) {
            wrapper.eq("event_id", eventId);
        }
        if (sessionId != null) {
            wrapper.eq("session_id", sessionId);
        }
        if (start != null) {
            wrapper.ge("created_at", start);
        }
        if (end != null) {
            wrapper.le("created_at", end);
        }
    }

    /**
     * 核销记录（verify_record）区间过滤：活动 + 场次 + <b>核销时间</b>。
     *
     * <p>用 {@code verify_time} 而非 {@code created_at}：核销行的创建时间就是
     * 核销发生时间，两者等价，但 {@code verify_time} 语义明确且已建索引。
     *
     * <p>注意 {@code verify_record} 是流水表，**不继承 BaseEntity**，也没有
     * {@code deleted} 列（见 BaseEntity 类注释的「不继承本类的表」清单）。
     */
    private static void applyVerifyScope(QueryWrapper<VerifyRecord> wrapper, Long eventId,
                                         Long sessionId, LocalDateTime start, LocalDateTime end) {
        if (eventId != null) {
            wrapper.eq("event_id", eventId);
        }
        if (sessionId != null) {
            wrapper.eq("session_id", sessionId);
        }
        if (start != null) {
            wrapper.ge("verify_time", start);
        }
        if (end != null) {
            wrapper.le("verify_time", end);
        }
    }

    /**
     * 报名记录（signup_record）区间过滤：活动 + 报名时间（{@code created_at}）。
     *
     * <p>报名表没有场次维度（报名项挂在活动下，场次由后续核销决定），
     * 故不接收 {@code sessionId}。
     */
    private static void applySignupScope(QueryWrapper<SignupRecord> wrapper, Long eventId,
                                         LocalDateTime start, LocalDateTime end) {
        if (eventId != null) {
            wrapper.eq("event_id", eventId);
        }
        if (start != null) {
            wrapper.ge("created_at", start);
        }
        if (end != null) {
            wrapper.le("created_at", end);
        }
    }

    /** 取聚合结果的第一行；无行（空表）时返回空 Map，交由 {@link #longOf} 归零。 */
    private static Map<String, Object> firstRow(List<Map<String, Object>> rows) {
        return rows == null || rows.isEmpty() || rows.get(0) == null ? Map.of() : rows.get(0);
    }

    /**
     * 把 SQL 聚合值安全转成 {@code long}。
     *
     * <p>必须容错：同一段 {@code SUM()} 在不同驱动/列类型下可能回
     * {@code BigDecimal}（DECIMAL 列）、{@code Long}（COUNT）或 {@code null}（无行）。
     */
    private static long longOf(Object value) {
        if (value == null) {
            return 0L;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(value.toString());
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    /**
     * 核销记录查询范围（汇总与分组两处共用，保证两次查询的条件严格一致）。
     *
     * <p>抽出来是刻意的：汇总与明细若各写一遍 where，任何一次修改漏改另一处，
     * 都会造成「明细加总 ≠ 汇总」这类最难发现的报表错误。
     */
    private static void applyVerifyScope(QueryWrapper<VerifyRecord> wrapper, Long eventId,
                                         Long sessionId, LocalDateTime startTime,
                                         LocalDateTime endTime, boolean abnormalOnly) {
        wrapper.eq("is_revoked", abnormalOnly ? 1 : 0);
        if (eventId != null) {
            wrapper.eq("event_id", eventId);
        }
        if (sessionId != null) {
            wrapper.eq("session_id", sessionId);
        }
        if (startTime != null) {
            wrapper.ge("verify_time", startTime);
        }
        if (endTime != null) {
            wrapper.le("verify_time", endTime);
        }
    }

    /** 场次名（查不到时回退为 ID 字符串，顺带修掉原实现的空指针风险）。 */
    private String sessionNameOf(long sessionId) {
        EventSession session = eventSessionMapper.selectById(sessionId);
        return session == null || session.getSessionName() == null
                ? String.valueOf(sessionId) : session.getSessionName();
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

    /**
     * 售票量：ticket 表排除已作废（VOIDED），按场次分组；通用票（session_id 为空）不计入单场次。
     *
     * <p>★ 2026-10-14 改造：由「全量取票券后内存分组」改为 SQL {@code GROUP BY session_id}。
     */
    private Map<Long, Long> soldTicketCountBySession(Long eventId, LocalDateTime startTime, LocalDateTime endTime) {
        QueryWrapper<Ticket> wrapper = new QueryWrapper<>();
        wrapper.select("session_id AS sessionId", "COUNT(*) AS ticketCount");
        if (eventId != null) {
            wrapper.eq("event_id", eventId);
        }
        if (startTime != null) {
            wrapper.ge("created_at", startTime);
        }
        if (endTime != null) {
            wrapper.le("created_at", endTime);
        }
        wrapper.ne("status", Ticket.STATUS_VOIDED);
        wrapper.isNotNull("session_id");
        wrapper.groupBy("session_id");

        Map<Long, Long> result = new HashMap<>();
        for (Map<String, Object> row : ticketMapper.selectMaps(wrapper)) {
            Object sessionId = row.get("sessionId");
            if (sessionId != null) {
                result.put(longOf(sessionId), longOf(row.get("ticketCount")));
            }
        }
        return result;
    }

    /**
     * 核销记录（{@code is_revoked = 0}）按场次分组的<b>聚合</b>。
     *
     * <p>★ 2026-10-14 改造：原实现返回 {@code Map<Long, List<VerifyRecord>>}，
     * 调用方拿到列表后再各自做「去重票数 / 条数」两次统计 ——
     * 等于把全部核销记录搬进堆内存。改为在 SQL 里用
     * {@code COUNT(DISTINCT ticket_id)} 与 {@code COUNT(*)} 一次算完。
     */
    private Map<Long, SessionVerifyAgg> verifyAggBySession(Long eventId,
                                                           LocalDateTime startTime,
                                                           LocalDateTime endTime) {
        QueryWrapper<VerifyRecord> wrapper = new QueryWrapper<>();
        wrapper.select("session_id AS sessionId",
                "COUNT(DISTINCT ticket_id) AS verified",
                "COUNT(*) AS entry");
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
        wrapper.isNotNull("session_id");
        wrapper.groupBy("session_id");

        Map<Long, SessionVerifyAgg> result = new HashMap<>();
        for (Map<String, Object> row : verifyRecordMapper.selectMaps(wrapper)) {
            Object sessionId = row.get("sessionId");
            if (sessionId != null) {
                result.put(longOf(sessionId), new SessionVerifyAgg(
                        longOf(row.get("verified")), longOf(row.get("entry"))));
            }
        }
        return result;
    }

    /**
     * 销售额：已支付订单的 order_item 按场次汇总（{@code total_amount}，单位「分」）。
     *
     * <p>★ 2026-10-14 改造：原实现先把所有已支付订单 ID 取回（可能几万个），
     * 再全量取明细在内存里用 {@code Set.contains} 过滤 —— 典型的「把 JOIN 搬到 JVM」。
     * 改为用 {@code IN (子查询)} 让数据库完成关联与聚合。
     *
     * <p>时间条件用 {@link #SQL_DT_FMT} 格式化后拼入子查询：值是
     * {@code LocalDateTime}（服务内部参数，非用户输入），格式化结果不含引号，
     * 不存在注入风险；{@code inSql} 本身也不支持参数占位符。
     */
    private Map<Long, Long> salesAmountBySession(Long eventId, LocalDateTime startTime, LocalDateTime endTime) {
        StringBuilder paidOrderSql = new StringBuilder("SELECT id FROM `order` WHERE status IN (");
        for (int i = 0; i < PAID_ORDER_STATUSES.size(); i++) {
            if (i > 0) {
                paidOrderSql.append(',');
            }
            paidOrderSql.append('\'').append(PAID_ORDER_STATUSES.get(i)).append('\'');
        }
        paidOrderSql.append(')');
        if (startTime != null) {
            paidOrderSql.append(" AND pay_time >= '").append(startTime.format(SQL_DT_FMT)).append('\'');
        }
        if (endTime != null) {
            paidOrderSql.append(" AND pay_time <= '").append(endTime.format(SQL_DT_FMT)).append('\'');
        }

        QueryWrapper<OrderItem> wrapper = new QueryWrapper<>();
        wrapper.select("session_id AS sessionId", "IFNULL(SUM(total_amount), 0) AS salesAmount");
        if (eventId != null) {
            wrapper.eq("event_id", eventId);
        }
        wrapper.isNotNull("session_id");
        wrapper.inSql("order_id", paidOrderSql.toString());
        wrapper.groupBy("session_id");

        Map<Long, Long> result = new HashMap<>();
        for (Map<String, Object> row : orderItemMapper.selectMaps(wrapper)) {
            Object sessionId = row.get("sessionId");
            if (sessionId != null) {
                result.put(longOf(sessionId), longOf(row.get("salesAmount")));
            }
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
