package com.manzhan.domain.report.model;

import java.math.BigDecimal;

/**
 * DASH-05 报名与核销统计（ADM-B05）。
 *
 * <p><b>报名口径</b>（{@code signup_record}）：
 * <ul>
 *   <li>{@code signupTotal} 全部报名记录数</li>
 *   <li>{@code signupPending} 待审（{@code PENDING}）</li>
 *   <li>{@code signupApproved} 已通过（{@code APPROVED}）</li>
 *   <li>{@code signupRejected} 已驳回（{@code REJECTED}）</li>
 *   <li>{@code signupReturned} 已退回（{@code RETURNED}，可重提）—— 契约未要求但看板角标常用，一并给出</li>
 * </ul>
 *
 * <p><b>核销口径</b>（{@code verify_record}，与 {@code ReportService#verifyReport} 一致）：
 * <ul>
 *   <li>{@code verifyTodayCount} 今日核销数（{@code verify_time} 落在今天且 {@code is_revoked=0}）</li>
 *   <li>{@code verifyTotalCount} 累计核销数（{@code is_revoked=0} 的记录条数，即入场人次）</li>
 *   <li>{@code verifyAbnormalCount} 异常数（{@code is_revoked=1}，已撤销核销）</li>
 *   <li>{@code verifyRate} 核销率 = 已核销票券数（去重）/ 已出票且未作废的票券数，4 位小数</li>
 * </ul>
 *
 * @param signupTotal        报名总数
 * @param signupPending      待审数
 * @param signupApproved     已通过数
 * @param signupRejected     已驳回数
 * @param signupReturned     已退回数
 * @param verifyTodayCount   今日核销数
 * @param verifyTotalCount   累计核销数（入场人次）
 * @param verifyAbnormalCount 异常（已撤销）数
 * @param verifyRate         核销率（4 位小数，分母为 0 时为 null）
 */
public record SignupVerifyStatsVo(long signupTotal,
                                  long signupPending,
                                  long signupApproved,
                                  long signupRejected,
                                  long signupReturned,
                                  long verifyTodayCount,
                                  long verifyTotalCount,
                                  long verifyAbnormalCount,
                                  BigDecimal verifyRate) {
}
