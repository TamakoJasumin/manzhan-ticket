package com.manzhan.domain.signup.model;

/**
 * C 端报名状态统计（API-C-026）。
 *
 * @param all       全部记录
 * @param pending   申请中
 * @param approved  已通过
 * @param returned  已退回（可重提）
 * @param rejected  未通过（终态）
 * @param checkedIn 已签到
 */
public record SignupSummaryView(
        long all,
        long pending,
        long approved,
        long returned,
        long rejected,
        long checkedIn) {
}