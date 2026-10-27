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
import com.manzhan.domain.report.model.TicketTypeBoardVo;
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
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * 报表查询服务（DASH-01/02、RPT-01/02、RPT-07/08，ADM-B01/B02、M01/M02/M03/M04）。
 *
 * <p>由原 {@code com.manzhan.domain.admin.service.ReportQueryService}（P0 的看板与
 * 销售/核销报表）与 {@code com.manzhan.domain.admin.service.ReportStatsService}
 * （P1 的场次与退款报表）合并而成；两者同为「跨域只读聚合」，合并后统一放在
 * {@code com.manzhan.domain.report} 域包下。方法体与合并前逐字节一致。
 *
 * <p><b>口径</b>（BR 6.5/6.6，唯一落地点见 {@link ReportCaliber}）：
 * <ul>
 *   <li>销售额 GMV = {@code SUM(paid_amount)}（支付成功口径，按支付成功时间归集）</li>
 *   <li>退款额 = {@code SUM(order.refunded_amount)}（订单级累加）；申请侧数字另表给</li>
 *   <li>净销售额 = 销售额 − 已完成退款额；<b>不是渠道结算额</b></li>
 *   <li>有效售票张数 = 未作废 且 非转让受让/补发副本的票券数</li>
 *   <li>核销率 = 有效核销票券数 ÷ 有效售票张数（分子 ⊆ 分母，恒 ≤ 100%）</li>
 *   <li>入场人次 = {@code verify_record}（is_revoked=0）条数（VIP 多次核销计多人次）</li>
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

    /** SQL 字面量用的日期时间格式（{@code yyyy-MM-dd HH:mm:ss}，MySQL / MariaDB 可直接解析）。 */
    private static final DateTimeFormatter SQL_DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 场次维度的核销聚合（{@code verified} = 去重票数，{@code entry} = 入场人次）。 */
    private record SessionVerifyAgg(long verified, long entry) {
    }

    /** 空聚合（场次无核销记录时的兜底值）。 */
    private static final SessionVerifyAgg EMPTY_VERIFY_AGG = new SessionVerifyAgg(0L, 0L);

    /** 已支付订单状态（与 OrderService 保持一致）。口径唯一来源：{@link ReportCaliber}。 */
    private static final List<String> PAID_ORDER_STATUSES = ReportCaliber.PAID_ORDER_STATUSES;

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
        // ==================== ① 订单：销售额 / 退款额 / 订单数 ====================
        //
        // ★ 2026-10-27（B0-3）：补 refundedAmount 与 netSalesAmount。
        //   原实现只 SUM(paid_amount)，而退款只累加 order.refunded_amount、**不会冲减**
        //   paid_amount —— 于是「销售额」在发生退款后永远只涨不跌，主办方拿它去对账
        //   必然对不上。净销售额 = 销售额 − 已退金额，且必须说明「这不是渠道结算额」。
        long salesAmount;
        long refundedAmount;
        long orderCount;
        long payOrderCount;
        {
            QueryWrapper<Order> ow = new QueryWrapper<>();
            ow.select("IFNULL(SUM(paid_amount), 0) AS salesAmount",
                    "IFNULL(SUM(refunded_amount), 0) AS refundedAmount",
                    "COUNT(*) AS orderCount",
                    "SUM(CASE WHEN pay_time IS NOT NULL THEN 1 ELSE 0 END) AS paidOrderCount");
            applyOrderScope(ow, eventId, startTime, endTime);
            Map<String, Object> agg = firstRow(orderMapper.selectMaps(ow));
            salesAmount = longOf(agg.get("salesAmount"));
            refundedAmount = longOf(agg.get("refundedAmount"));
            orderCount = longOf(agg.get("orderCount"));
            payOrderCount = longOf(agg.get("paidOrderCount"));
        }

        // ==================== ② 票券：有效售票张数 / 作废数 ====================
        //
        // ★ 2026-10-27（B0-1）：原实现是 COUNT(status <> 'VOIDED')，把**转让受让的新票**
        //   也算了进去 —— TransferService 领取时会为受让人新建一张票，原票置 TRANSFERRED。
        //   一次转让 = 两条非 VOIDED 记录 = 销量虚高一张，还会出现「已售 > 总库存」。
        //   口径收敛到 ReportCaliber.ISSUED_TICKET_CONDITION（排除 TRANSFER / COMPENSATE）。
        long issued;
        long voided;
        {
            QueryWrapper<Ticket> tw = new QueryWrapper<>();
            tw.select("SUM(CASE WHEN " + ReportCaliber.ISSUED_TICKET_CONDITION
                            + " THEN 1 ELSE 0 END) AS issued",
                    "SUM(CASE WHEN status = '" + Ticket.STATUS_VOIDED + "' THEN 1 ELSE 0 END) AS voided");
            applyTicketScope(tw, eventId, sessionId, startTime, endTime);
            Map<String, Object> agg = firstRow(ticketMapper.selectMaps(tw));
            issued = longOf(agg.get("issued"));
            voided = longOf(agg.get("voided"));
        }

        // ==================== ③ 核销：次数 / 票券数 / 手工 / 撤销 ====================
        //
        // ★ 2026-10-27（B0-2）：原实现只有一个 verifyCount（记录条数），却拿它当
        //   「核销率」的分子去除以**票券张数** —— 分子是次数、分母是张数，VIP 票
        //   （entry_limit = N）一个持票人入场 N 次，核销率就能到 N×100%。
        //   现按报告口径拆成四个数：次数（= 入场人次）、去重票券数、手工核销数、撤销数。
        long verifyCount;
        long verifiedTicketCount;
        long manualVerifyCount;
        long revokedCount;
        {
            QueryWrapper<VerifyRecord> vw = new QueryWrapper<>();
            vw.select("COUNT(*) AS entryAll",
                    "IFNULL(SUM(CASE WHEN is_revoked = 0 THEN 1 ELSE 0 END), 0) AS verifyCount",
                    "IFNULL(SUM(CASE WHEN is_revoked = 0 AND verify_method = '"
                            + VerifyRecord.METHOD_MANUAL + "' THEN 1 ELSE 0 END), 0) AS manualVerifyCount",
                    "IFNULL(SUM(CASE WHEN is_revoked = 1 THEN 1 ELSE 0 END), 0) AS revokedCount");
            applyVerifyScope(vw, eventId, sessionId, startTime, endTime);
            Map<String, Object> agg = firstRow(verifyRecordMapper.selectMaps(vw));
            verifyCount = longOf(agg.get("verifyCount"));
            manualVerifyCount = longOf(agg.get("manualVerifyCount"));
            revokedCount = longOf(agg.get("revokedCount"));
        }
        {
            // 分母集合 = 本窗口售出的有效票；分子 = 这批票里至少核销过一次的张数。
            // 核销时间**不再限窗**：票卖在窗口内、过几天才核销，它依然是「这批票的转化」。
            // 限窗会让「早卖晚核销」的票两边都不算，7 天窗口下核销率会被显著低估。
            QueryWrapper<VerifyRecord> vw = new QueryWrapper<>();
            vw.select("COUNT(DISTINCT ticket_id) AS verifiedTicketCount");
            vw.eq("is_revoked", 0);
            if (eventId != null) {
                vw.eq("event_id", eventId);
            }
            if (sessionId != null) {
                vw.eq("session_id", sessionId);
            }
            vw.inSql("ticket_id", ReportCaliber.issuedTicketIdsSql(
                    eventId, sessionId, startTime, endTime));
            verifiedTicketCount = longOf(
                    firstRow(verifyRecordMapper.selectMaps(vw)).get("verifiedTicketCount"));
        }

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

        // 核销率 = 有效核销票券数 / 有效售票张数（同集合，恒 ≤ 100%）
        BigDecimal verifyRate = issued == 0 ? null
                : BigDecimal.valueOf(verifiedTicketCount)
                .divide(BigDecimal.valueOf(issued), 4, java.math.RoundingMode.HALF_UP);

        // 数据截止时刻：传了区间就是区间末，否则就是「此刻」。
        // ★ 2026-10-27（B0-4）：与 serverTime 分开 —— updatedAt 原先是 LocalDateTime.now()，
        //   语义是「服务端算完的时刻」，前端却把它当「数据新鲜到几点」。两者必须分列。
        LocalDateTime dataUpdatedAt = endTime == null ? LocalDateTime.now() : endTime;
        LocalDateTime serverTime = LocalDateTime.now();

        Map<String, Object> m = new HashMap<>();
        m.put("salesAmount", salesAmount);
        m.put("refundedAmount", refundedAmount);
        m.put("netSalesAmount", Math.max(0L, salesAmount - refundedAmount));
        m.put("orderCount", (int) orderCount);
        m.put("paidOrderCount", (int) payOrderCount);
        m.put("ticketCount", issued);
        m.put("voidedTicketCount", voided);
        m.put("verifyRate", verifyRate);
        m.put("verifyCount", verifyCount);
        m.put("verifiedTicketCount", verifiedTicketCount);
        m.put("manualVerifyCount", manualVerifyCount);
        m.put("revokedCount", revokedCount);
        m.put("signupCount", signupCount == null ? 0 : signupCount);
        m.put("checkedInCount", checkedInCount == null ? 0 : checkedInCount);
        m.put("dataUpdatedAt", dataUpdatedAt);
        m.put("serverTime", serverTime);
        // 兼容旧前端：updatedAt 等价于 serverTime（取数时刻），不是数据截止时刻
        m.put("updatedAt", serverTime);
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

        // ---- 核销率 = 已核销票券 / 有效售票张数；票券只按 event 圈定（与原实现一致）----
        // ★ 2026-10-27（B0-1）：issued 补报告口径（排除转让受让 / 补发的副本票），
        //   否则分母含转让新票，核销率被系统性低估。
        QueryWrapper<Ticket> tw = new QueryWrapper<>();
        tw.select("SUM(CASE WHEN " + ReportCaliber.ISSUED_TICKET_CONDITION
                + " THEN 1 ELSE 0 END) AS issued");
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
     * <p>★ 2026-10-27（B0-5）：整段重写，修掉两个缺陷：
     * <ol>
     *   <li><b>全表捞取</b>：原实现 {@code refundApplyMapper.selectList(wrapper)} 把区间内
     *       全部退款单拉进堆内存再 stream 分组，5000 单就是 5000 行；改为 5 条聚合 SQL；</li>
     *   <li><b>时间轴混用</b>：原实现「已完成退款金额」也按 {@code created_at}（申请日）归集，
     *       于是「本月退款额」实际是「本月**申请**的退款里已完成的部分」，跨月的单会漏。
     *       现在申请侧按 {@code created_at}、完成侧按 {@code refund_time} 各算各的，
     *       两者都在响应里，口径差异在字段名与注释里写死。</li>
     * </ol>
     *
     * @param eventId     活动 ID（可空 = 全部活动）
     * @param startTime   区间起（申请侧作用于 {@code created_at}，完成侧作用于 {@code refund_time}）
     * @param endTime     区间止
     * @param granularity {@code DAY}（默认，按日）/ {@code MONTH}（按月）
     */
    public RefundReportVo refundReport(Long eventId, LocalDateTime startTime,
                                       LocalDateTime endTime, String granularity) {
        boolean byMonth = "MONTH".equalsIgnoreCase(granularity);
        String bucketFmt = byMonth ? "%Y-%m" : "%Y-%m-%d";

        // ==================== ① 申请口径（created_at 归集，全部状态） ====================
        QueryWrapper<RefundApply> applyAgg = new QueryWrapper<>();
        applyAgg.select("COUNT(*) AS applyCount",
                "IFNULL(SUM(apply_amount), 0) AS applyAmount",
                // 积压：区间内申请、至今没有走到终态（REFUNDED / REJECTED）的单。
                // FAILED（重试耗尽转人工）也算积压 —— 它恰恰最需要人盯。
                "IFNULL(SUM(CASE WHEN status NOT IN ('" + RefundApply.STATUS_REFUNDED
                        + "','" + RefundApply.STATUS_REJECTED + "') THEN 1 ELSE 0 END), 0) AS pendingCount",
                // 处理时效：终审完成 − 申请。终审时间早于申请时间的脏数据不计入（原实现同）。
                "IFNULL(SUM(CASE WHEN final_review_time IS NOT NULL AND final_review_time >= created_at"
                        + " THEN TIMESTAMPDIFF(MINUTE, created_at, final_review_time) END), 0) AS handleMinutes",
                "IFNULL(SUM(CASE WHEN final_review_time IS NOT NULL AND final_review_time >= created_at"
                        + " THEN 1 ELSE 0 END), 0) AS handleCount");
        applyRefundScope(applyAgg, eventId, "created_at", startTime, endTime);
        Map<String, Object> applyRow = firstRow(refundApplyMapper.selectMaps(applyAgg));
        long applyCount = longOf(applyRow.get("applyCount"));
        long pendingCount = longOf(applyRow.get("pendingCount"));
        BigDecimal applyAvgHours = avgHours(
                longOf(applyRow.get("handleMinutes")), longOf(applyRow.get("handleCount")));

        // ==================== ② 完成口径（refund_time 归集，仅 REFUNDED） ====================
        QueryWrapper<RefundApply> doneAgg = new QueryWrapper<>();
        doneAgg.select("COUNT(*) AS refundCount",
                "IFNULL(SUM(IFNULL(actual_amount, apply_amount)), 0) AS refundAmount");
        doneAgg.eq("status", RefundApply.STATUS_REFUNDED);
        applyRefundScope(doneAgg, eventId, "refund_time", startTime, endTime);
        Map<String, Object> doneRow = firstRow(refundApplyMapper.selectMaps(doneAgg));
        long refundCount = longOf(doneRow.get("refundCount"));
        long refundAmount = longOf(doneRow.get("refundAmount"));

        // ==================== ③ 行：申请侧（按日/月分桶） ====================
        QueryWrapper<RefundApply> applyBucket = new QueryWrapper<>();
        applyBucket.select("DATE_FORMAT(created_at, '" + bucketFmt + "') AS bucket",
                "COUNT(*) AS applyCount",
                "IFNULL(SUM(CASE WHEN final_review_time IS NOT NULL AND final_review_time >= created_at"
                        + " THEN TIMESTAMPDIFF(MINUTE, created_at, final_review_time) END), 0) AS handleMinutes",
                "IFNULL(SUM(CASE WHEN final_review_time IS NOT NULL AND final_review_time >= created_at"
                        + " THEN 1 ELSE 0 END), 0) AS handleCount");
        applyRefundScope(applyBucket, eventId, "created_at", startTime, endTime);
        applyBucket.isNotNull("created_at");
        applyBucket.groupBy("bucket");

        Map<String, long[]> applyByBucket = new TreeMap<>();
        for (Map<String, Object> row : refundApplyMapper.selectMaps(applyBucket)) {
            Object bucket = row.get("bucket");
            if (bucket == null) {
                continue;
            }
            applyByBucket.put(bucket.toString(), new long[]{
                    longOf(row.get("applyCount")),
                    longOf(row.get("handleMinutes")),
                    longOf(row.get("handleCount"))});
        }

        // ==================== ④ 行：完成侧（按 refund_time 分桶） ====================
        QueryWrapper<RefundApply> doneBucket = new QueryWrapper<>();
        doneBucket.select("DATE_FORMAT(refund_time, '" + bucketFmt + "') AS bucket",
                "COUNT(*) AS refundCount",
                "IFNULL(SUM(IFNULL(actual_amount, apply_amount)), 0) AS refundAmount");
        doneBucket.eq("status", RefundApply.STATUS_REFUNDED);
        applyRefundScope(doneBucket, eventId, "refund_time", startTime, endTime);
        doneBucket.isNotNull("refund_time");
        doneBucket.groupBy("bucket");

        Map<String, long[]> doneByBucket = new TreeMap<>();
        for (Map<String, Object> row : refundApplyMapper.selectMaps(doneBucket)) {
            Object bucket = row.get("bucket");
            if (bucket == null) {
                continue;
            }
            doneByBucket.put(bucket.toString(), new long[]{
                    longOf(row.get("refundCount")),
                    longOf(row.get("refundAmount"))});
        }

        // 行的键取两侧并集：有退款完成但当日无申请（跨月处理）的桶必须出现，
        // 否则「完成金额之和 ≠ 汇总完成金额」，这是报表最容易被质疑的地方。
        Set<String> buckets = new TreeSet<>(applyByBucket.keySet());
        buckets.addAll(doneByBucket.keySet());

        List<RefundReportVo.RefundRow> rows = new ArrayList<>(buckets.size());
        for (String bucket : buckets) {
            long[] applied = applyByBucket.getOrDefault(bucket, new long[]{0L, 0L, 0L});
            long[] done = doneByBucket.getOrDefault(bucket, new long[]{0L, 0L});
            rows.add(new RefundReportVo.RefundRow(bucket, applied[0], done[0],
                    done[1], yuan(done[1]), avgHours(applied[1], applied[2])));
        }

        // ==================== ⑤ 原因分布（申请口径） ====================
        List<RefundReportVo.ReasonItem> reasons = new ArrayList<>();
        {
            QueryWrapper<RefundApply> reasonAgg = new QueryWrapper<>();
            reasonAgg.select("IFNULL(reason_type, 'UNKNOWN') AS reasonType",
                    "COUNT(*) AS cnt",
                    "IFNULL(SUM(apply_amount), 0) AS applyAmount");
            applyRefundScope(reasonAgg, eventId, "created_at", startTime, endTime);
            reasonAgg.groupBy("reasonType");
            for (Map<String, Object> row : refundApplyMapper.selectMaps(reasonAgg)) {
                long cnt = longOf(row.get("cnt"));
                long amount = longOf(row.get("applyAmount"));
                reasons.add(new RefundReportVo.ReasonItem(
                        row.get("reasonType") == null ? "UNKNOWN" : row.get("reasonType").toString(),
                        cnt, amount, yuan(amount), divide(cnt, applyCount)));
            }
            reasons.sort(Comparator.comparingLong(RefundReportVo.ReasonItem::count).reversed());
        }

        return new RefundReportVo(applyCount, pendingCount, refundCount, refundAmount,
                yuan(refundAmount), applyAvgHours, reasons, rows);
    }

    /**
     * 退款查询的时间窗与活动过滤。
     *
     * @param timeColumn {@code created_at}（申请口径）/ {@code refund_time}（完成口径）
     */
    private static void applyRefundScope(QueryWrapper<RefundApply> wrapper, Long eventId,
                                         String timeColumn,
                                         LocalDateTime start, LocalDateTime end) {
        if (eventId != null) {
            wrapper.eq("event_id", eventId);
        }
        if (start != null) {
            wrapper.ge(timeColumn, start);
        }
        if (end != null) {
            wrapper.le(timeColumn, end);
        }
    }

    /** 平均处理时长（分钟合计 ÷ 计次）→ 小时，1 位小数；无样本返回 null。 */
    private static BigDecimal avgHours(long minutesSum, long counted) {
        if (counted == 0) {
            return null;
        }
        return BigDecimal.valueOf(minutesSum / 60.0D / counted).setScale(1, RoundingMode.HALF_UP);
    }

    // ==================== B0：票种表现表（全表一次取齐） ====================

    /**
     * 票种表现表：库存 / 累计售出 / 作废 / 有效核销 / 核销率，一次返回全表。
     *
     * <h3>为什么是「累计」而不是「跟随时间区间」</h3>
     * 表格里一半的列是库存（总库存、锁定、可售）——<b>库存没有历史</b>，它只有「此刻」。
     * 若把「已售」按 7 天窗口算、把「总库存」按此刻算，同一行里的数字属于不同时间点，
     * 「已售 30 / 总库存 50 / 可售 5」这种组合根本无法解释。故整表固定为**累计口径**，
     * 与上方的时间区间筛选无关（UI 需明确标注）。窗口口径的销售与退款由
     * {@code overview} / {@code salesTrend} / {@code refundReport} 负责。
     *
     * <h3>为什么不用 {@code ticketTypeStats}</h3>
     * 那是单票种接口，内部对活动内全部已支付订单做 {@code selectList} 再取明细 ——
     * 表格 10 行就是 10 次全量扫。这里只有 4 条固定聚合 SQL，与票种数无关。
     *
     * @param eventId 活动 ID（可空 = 全部活动）
     * @param limit   返回行数上限（默认 100，上限 500），按台账已售降序
     */
    public TicketTypeBoardVo ticketTypeBoard(Long eventId, Integer limit) {
        int size = limit == null || limit < 1 ? 100 : Math.min(limit, 500);

        // ---- ① 票种主表：库存快照 + 展示字段（表的行集合以它为准，未售出的票种也要出现）----
        LambdaQueryWrapper<TicketType> typeWrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            typeWrapper.eq(TicketType::getEventId, eventId);
        }
        typeWrapper.orderByDesc(TicketType::getSoldStock).orderByAsc(TicketType::getSort);
        List<TicketType> types = ticketTypeMapper.selectList(typeWrapper);

        // ---- ② 累计销售额 / 累计售出（订单明细，已支付订单，不设时间窗）----
        Map<Long, long[]> salesByType = new HashMap<>();
        for (Map<String, Object> row : orderItemMapper.aggregatePaidByTicketType(
                eventId, PAID_ORDER_STATUSES, null, null)) {
            Long typeId = longOf(row.get("ticketTypeId"));
            if (typeId == null) {
                continue;
            }
            salesByType.put(typeId, new long[]{
                    longOf(row.get("quantity")), longOf(row.get("totalAmount"))});
        }

        // ---- ③ 出票侧：有效出票 / 作废 / 其中退款作废（按票种累计）----
        Map<Long, long[]> ticketByType = new HashMap<>();
        {
            QueryWrapper<Ticket> qw = new QueryWrapper<>();
            qw.select("ticket_type_id AS ticketTypeId",
                    "SUM(CASE WHEN " + ReportCaliber.ISSUED_TICKET_CONDITION
                            + " THEN 1 ELSE 0 END) AS issued",
                    "SUM(CASE WHEN status = '" + Ticket.STATUS_VOIDED + "' THEN 1 ELSE 0 END) AS voided",
                    "SUM(CASE WHEN status = '" + Ticket.STATUS_VOIDED + "' AND void_reason = '"
                            + Ticket.VOID_REFUND + "' THEN 1 ELSE 0 END) AS refundVoided");
            if (eventId != null) {
                qw.eq("event_id", eventId);
            }
            qw.groupBy("ticket_type_id");
            for (Map<String, Object> row : ticketMapper.selectMaps(qw)) {
                Long typeId = longOf(row.get("ticketTypeId"));
                if (typeId == null) {
                    continue;
                }
                ticketByType.put(typeId, new long[]{
                        longOf(row.get("issued")),
                        longOf(row.get("voided")),
                        longOf(row.get("refundVoided"))});
            }
        }

        // ---- ④ 核销侧：该票种「至少核销过一次」的票数 ----
        //
        // 从 ticket 侧出发 + EXISTS 反查，而不是从 verify_record 出发 JOIN ticket：
        // 前者天然保证「分子 ⊆ 分母（有效出票）」，核销率恒 ≤ 100%；
        // 后者在票券已作废但核销记录仍在时会把分子算大。
        Map<Long, Long> verifiedByType = new HashMap<>();
        {
            QueryWrapper<Ticket> qw = new QueryWrapper<>();
            qw.select("ticket_type_id AS ticketTypeId", "COUNT(*) AS verifiedCount");
            qw.apply(ReportCaliber.ISSUED_TICKET_CONDITION);
            if (eventId != null) {
                qw.eq("event_id", eventId);
            }
            qw.exists("SELECT 1 FROM verify_record v WHERE v.ticket_id = ticket.id AND v.is_revoked = 0");
            qw.groupBy("ticket_type_id");
            for (Map<String, Object> row : ticketMapper.selectMaps(qw)) {
                Long typeId = longOf(row.get("ticketTypeId"));
                if (typeId != null) {
                    verifiedByType.put(typeId, longOf(row.get("verifiedCount")));
                }
            }
        }

        // ---- ⑤ 场次名（票种可能绑场次，批量取一次，避免逐行查库）----
        Map<Long, String> sessionNames = new HashMap<>();
        {
            List<Long> sessionIds = types.stream()
                    .map(TicketType::getSessionId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            if (!sessionIds.isEmpty()) {
                for (EventSession session : eventSessionMapper.selectBatchIds(sessionIds)) {
                    sessionNames.put(session.getId(), session.getSessionName());
                }
            }
        }

        List<TicketTypeBoardVo.Row> rows = new ArrayList<>(Math.min(types.size(), size));
        for (TicketType type : types) {
            if (rows.size() >= size) {
                break;
            }
            Long typeId = type.getId();
            long[] sales = salesByType.getOrDefault(typeId, new long[]{0L, 0L});
            long[] tickets = ticketByType.getOrDefault(typeId, new long[]{0L, 0L, 0L});
            long issued = tickets[0];
            long verified = verifiedByType.getOrDefault(typeId, 0L);

            rows.add(new TicketTypeBoardVo.Row(
                    typeId,
                    type.getName(),
                    type.getSessionId(),
                    sessionNames.get(type.getSessionId()),
                    type.getTicketCategory(),
                    // 单价：Long(分) → Integer(分)。分到「分」的整数不会溢出 int（21 亿分 = 2100 万元/张）。
                    type.getPrice() == null ? null : (int) Math.min(Integer.MAX_VALUE, type.getPrice()),
                    type.getTotalStock(),
                    type.getLockedStock(),
                    type.getSoldStock(),
                    type.getAvailableStock(),
                    (int) sales[0],
                    sales[1],
                    (int) issued,
                    (int) tickets[1],
                    (int) tickets[2],
                    (int) verified,
                    divide(verified, issued)));
        }

        LocalDateTime now = LocalDateTime.now();
        String text = now.format(ReportCaliber.SQL_DT_FMT);
        return new TicketTypeBoardVo(rows, text, text, text);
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

        // ④ 出票量 / 作废数（补发票 COMPENSATE 与转让受让票 TRANSFER 均不计入售出）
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
            } else if (!Ticket.SOURCE_COMPENSATE.equals(ticket.getSource())
                    && !Ticket.SOURCE_TRANSFER.equals(ticket.getSource())) {
                // ★ 2026-10-27（B0-1）：补排除 TRANSFER —— 与看板/场次报表同一口径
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

    /**
     * 售票张数（销售日报用）：口径 = {@link ReportCaliber#ISSUED_TICKET_CONDITION}。
     *
     * <p>★ 2026-10-27（B0-1）：原实现是「该活动全部 ticket 行数」——既不扣已作废，
     * 又把转让受让的副本票算了进去，与看板/场次报表的售票数不是一个数。
     */
    private long countSoldTickets(Long eventId) {
        QueryWrapper<Ticket> wrapper = new QueryWrapper<>();
        wrapper.select("COUNT(*) AS ticketCount");
        if (eventId != null) {
            wrapper.eq("event_id", eventId);
        }
        wrapper.apply(ReportCaliber.ISSUED_TICKET_CONDITION);
        return longOf(firstRow(ticketMapper.selectMaps(wrapper)).get("ticketCount"));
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
     * 售票量：按场次分组，口径 = {@link ReportCaliber#ISSUED_TICKET_CONDITION}
     * （排除已作废、转让受让、补发的副本票）；通用票（session_id 为空）不计入单场次。
     *
     * <p>★ 2026-10-14 改造：由「全量取票券后内存分组」改为 SQL {@code GROUP BY session_id}。
     * <p>★ 2026-10-27（B0-1）：补报告口径。原 {@code status <> VOIDED} 会把转让新票
     * 也算进场次售票量，导致「场次售票量之和 &gt; 活动售票量」。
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
        wrapper.apply(ReportCaliber.ISSUED_TICKET_CONDITION);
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
