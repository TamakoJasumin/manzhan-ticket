package com.manzhan.api.miniapp.dto.signup;

/**
 * API-C-026 报名状态统计。
 *
 * <p><b>★ 2026-10-31：字段名按契约补 {@code Count} 后缀</b>
 * 契约（{@code API-CONTRACTS.md} §API-C-026）定义的是
 * {@code allCount / pendingCount / approvedCount / returnedCount / rejectedCount}，
 * 本类此前却序列化成 {@code all / pending / ...}。<b>后端一处违约，前端全线取不到值</b>：
 * 小程序报名首页记录卡绑的是 {@code signupSummary.pendingCount}，拿到的永远是
 * {@code undefined}，wxml 里的 {@code || 0} 再把它渲染成 0 —— 表现为
 * 「明明提交了报名，申请中/已通过/已退回 一直是 0」，而接口 200、日志无异常。
 *
 * <p>为什么不改成前端兼容两种命名：同项目其它 summary（票券 / 订单）与
 * 本接口的 mock fixture 全部是 Count 命名，兼容层只会把违约固化下来。
 * 契约是唯一权威，这里对齐它。
 *
 * @param allCount       全部记录
 * @param pendingCount   申请中
 * @param approvedCount  已通过
 * @param returnedCount  已退回（可重提）
 * @param rejectedCount  未通过（终态）
 * @param checkedInCount 已签到（契约未列，本端扩展字段）
 */
public record SignupSummaryVo(
        long allCount,
        long pendingCount,
        long approvedCount,
        long returnedCount,
        long rejectedCount,
        long checkedInCount) {
}
