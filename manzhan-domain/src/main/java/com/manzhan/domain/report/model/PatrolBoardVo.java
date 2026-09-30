package com.manzhan.domain.report.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * DASH-06 移动端巡场看板（ADM-B06）。
 *
 * <p><b>结构刻意扁平</b>：移动端首屏只渲染 6~8 个数字卡 + 一条趋势，
 * 故所有指标<b>平铺在顶层</b>（不再套 {@code summary / list} 两层），
 * 唯一的数组是 {@code entryTrend}（入场趋势点）。
 *
 * <p><b>口径</b>：
 * <ul>
 *   <li>今日销售额：已支付订单（{@code pay_time} 落在今天）的 {@code paid_amount} 合计，
 *       单位「分」；{@code todaySalesAmountYuan} 为「元」（2 位小数，仅便于人读）</li>
 *   <li>核销率：已核销票券数（去重，{@code is_revoked=0}）/ 已出票且未作废票券数，
 *       4 位小数，分母为 0 时为 {@code null}</li>
 *   <li>入场趋势：今日 {@code verify_record}（{@code is_revoked=0}）按小时聚合，
 *       {@code time} 形如 {@code "09:00"}，只返回有数据的整点（前端补零更省流量）</li>
 *   <li>待办数：{@code todoCount} = 待审报名（{@code PENDING}）+ 退款待办
 *       （{@code APPLIED} 待初审 / {@code FIRST_APPROVED} 待复核），
 *       两个分项同时给出，便于移动端直接跳对应列表</li>
 * </ul>
 *
 * @param todaySalesAmount     今日销售额（分）
 * @param todaySalesAmountYuan 今日销售额（元，2 位小数）
 * @param todayOrderCount      今日已支付订单数
 * @param todayEntryCount      今日入场人次
 * @param todayVerifyCount     今日核销记录数（与入场人次同口径，冗余便于移动端直取）
 * @param verifyRate           核销率（4 位小数）
 * @param entryTrend           今日入场趋势（按整点）
 * @param todoCount            待办总数
 * @param pendingSignupCount   待审报名数
 * @param refundTodoCount      退款待办数
 * @param updatedAt            数据生成时间（移动端做「刷新于 xx」提示）
 */
public record PatrolBoardVo(Long todaySalesAmount,
                            BigDecimal todaySalesAmountYuan,
                            long todayOrderCount,
                            long todayEntryCount,
                            long todayVerifyCount,
                            BigDecimal verifyRate,
                            List<TrendPoint> entryTrend,
                            long todoCount,
                            long pendingSignupCount,
                            long refundTodoCount,
                            java.time.LocalDateTime updatedAt) {

    /** 入场趋势点：{@code time} 为 {@code HH:00}，{@code count} 为该整点入场人次。 */
    public record TrendPoint(String time, long count) {
    }
}
