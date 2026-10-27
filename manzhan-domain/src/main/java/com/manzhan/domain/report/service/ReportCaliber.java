package com.manzhan.domain.report.service;

import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.ticket.entity.Ticket;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 报表口径的唯一落地点。
 *
 * <p><b>为什么要有这个类</b>：同一批指标在 {@link ReportService}（PC 看板 / 报表）与
 * {@link DashboardStatsService}（安卓首屏 / 巡场）里各写了一遍，历史上已经因此产生过
 * 三处不一致（售票张数是否含转让受让、核销率分子是次数还是张数、退款额按申请日还是完成日）。
 * 指标定义散落在多个 Service 的私有方法里，任何人改一处都可能让「PC 与手机看到两个数」——
 * 而这类差异在现场是没法解释的。故把**会被两个以上类引用**的口径收敛到这里。
 *
 * <h3>1. 已支付订单</h3>
 * {@link #PAID_ORDER_STATUSES}：{@code PAID / REFUND_APPLYING / REFUNDED / COMPLETED}
 * （均发生过真实收款）。与 {@code OrderService} 保持一致。
 *
 * <h3>2. 计入「售票张数」的票券</h3>
 * {@link #ISSUED_TICKET_CONDITION}：{@code status <> VOIDED AND source NOT IN (TRANSFER, COMPENSATE)}
 * <ul>
 *   <li><b>排除 TRANSFERRED 的原票</b>？不。原票虽然已转出，但「这张票被卖出去了」是既成事实，
 *       转让只是换了持有人，销量不变；它也没有被作废，所以<b>计入</b>。</li>
 *   <li><b>排除 TRANSFER 新票</b>？是。转让领取时会为受让人**新建**一张票
 *       （{@code TransferService#newTicketFor}），若不过滤，一次转让会被数成两张销量 ——
 *       转让率 5% 的活动，看板销量就虚高 5%，还会出现「已售 &gt; 总库存」。</li>
 *   <li><b>排除 COMPENSATE 补发票</b>？是。补发是同一张票的重出，不是新增销售。</li>
 * </ul>
 * 注意：VOIDED 票（退款或管理端作废）仍留在库里，故「有效售票张数 = 售票张数（毛） − 作废」，
 * 两者都对外输出，谁都不能只给一个数。
 *
 * <h3>3. 核销三指标（不可混用）</h3>
 * <ul>
 *   <li><b>核销次数 / 入场人次</b>：{@code verify_record} 行数。一次核销 = 一人次入场，
 *       VIP 多次入场会产生多行。</li>
 *   <li><b>有效核销票券数</b>：{@code COUNT(DISTINCT ticket_id)}。回答「多少张票进过人」。</li>
 *   <li><b>核销率</b>：有效核销票券数 ÷ 有效售票张数。分子必须是**分母集合的子集**，
 *       否则 VIP 多次入场会让核销率突破 100%（这正是修复前的缺陷）。</li>
 * </ul>
 *
 * <h3>4. 退款金额</h3>
 * 看板级「退款金额」取 {@code SUM(order.refunded_amount)}（订单级累加，与销售额同一事务链）；
 * {@code refund_apply.actual_amount} 只用于「申请笔数 / 完成笔数 / 原因分布 / 处理时效」。
 * <b>两者绝不可相加</b>—— 它们是同一事实的两个副本。
 */
public final class ReportCaliber {

    private ReportCaliber() {
    }

    /** SQL 字面量用的日期时间格式（MySQL / MariaDB 可直接解析）。 */
    public static final DateTimeFormatter SQL_DT_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 已支付订单状态（与 OrderService 保持一致）。 */
    public static final List<String> PAID_ORDER_STATUSES = List.of(
            Order.STATUS_PAID, Order.STATUS_REFUND_APPLYING,
            Order.STATUS_REFUNDED, Order.STATUS_COMPLETED);

    /** 已支付订单状态的 SQL {@code IN} 列表（形如 {@code 'PAID','REFUNDED'}）。 */
    public static final String PAID_ORDER_STATUS_SQL = buildPaidStatusSql();

    /**
     * 计入「售票张数」的票券条件（SQL 片段，不含 {@code WHERE} 前缀）。
     *
     * <p>⚠️ 变更此常量等于变更看板口径，必须同步 {@code docs/BUSINESS-RULES.md} 与前端文案。
     */
    public static final String ISSUED_TICKET_CONDITION =
            "status <> '" + Ticket.STATUS_VOIDED + "'"
                    + " AND source NOT IN ('" + Ticket.SOURCE_TRANSFER
                    + "','" + Ticket.SOURCE_COMPENSATE + "')";

    private static String buildPaidStatusSql() {
        StringBuilder sql = new StringBuilder();
        for (int i = 0; i < PAID_ORDER_STATUSES.size(); i++) {
            if (i > 0) {
                sql.append(',');
            }
            sql.append('\'').append(PAID_ORDER_STATUSES.get(i)).append('\'');
        }
        return sql.toString();
    }

    /**
     * 「纳入销售口径的票券 id」子查询，供反查核销记录时限定分母集合。
     *
     * <p>用于计算**有效核销票券数**：只统计那些「本窗口售出、且有效」的票是否被核销过，
     * 保证分子恒为分母的子集。时间条件打在 {@code ticket.created_at}（出票时间）上，
     * 与售票张数的分母完全一致。<b>不再对核销时间二次限窗</b>—— 票卖在窗口内、
     * 过几天才核销，它依然是「本窗口售出且已入场」的票，不该被漏掉。
     *
     * <p>时间值是服务内部生成的 {@code LocalDateTime}（非用户输入），格式化结果不含引号，
     * {@code inSql} 也不支持占位符，故此处的字符串拼接与
     * {@link ReportService} 里既有的 {@code salesAmountBySession} 同款，不构成注入面。
     */
    public static String issuedTicketIdsSql(Long eventId, Long sessionId,
                                            LocalDateTime start, LocalDateTime end) {
        StringBuilder sql = new StringBuilder("SELECT id FROM ticket WHERE deleted = 0 AND ")
                .append(ISSUED_TICKET_CONDITION);
        if (eventId != null) {
            sql.append(" AND event_id = ").append(eventId);
        }
        if (sessionId != null) {
            sql.append(" AND session_id = ").append(sessionId);
        }
        if (start != null) {
            sql.append(" AND created_at >= '").append(start.format(SQL_DT_FMT)).append('\'');
        }
        if (end != null) {
            sql.append(" AND created_at <= '").append(end.format(SQL_DT_FMT)).append('\'');
        }
        return sql.toString();
    }
}
