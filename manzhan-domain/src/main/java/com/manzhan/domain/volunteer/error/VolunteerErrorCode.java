package com.manzhan.domain.volunteer.error;

import com.manzhan.common.core.ErrorCode;

/**
 * 志愿者档案错误码（号段 {@code 41301~41399}，2026-10-13 新分配）。
 *
 * <p>号段邻近关系：报名 407xx / 转让与通行证 408xx~409xx / 活动 410xx / 志愿者 413xx。
 * 本枚举无 {@code httpStatus} 字段：统一 HTTP 200，与既有 C 端错误码口径一致。
 */
public enum VolunteerErrorCode implements ErrorCode {

    /** 志愿者档案不存在（管理端操作 / C 端申证前置校验） */
    PROFILE_NOT_FOUND(41301, "志愿者档案不存在"),

    /** 已被拉黑：禁申证 / 禁报名志愿者（BR-VOL-006；购票入场不受影响） */
    PROFILE_BLACKLISTED(41302, "您已被列入志愿者黑名单，暂无法参与志愿者活动"),

    /** C 端申证前置：尚无志愿者档案（不自动建档，请先报名志愿者招募项目） */
    APPLY_NEED_PROFILE(41303, "请先报名志愿者招募项目，审核通过后再申领通行证"),

    /** 记违规 / 拉黑原因必填 */
    REASON_REQUIRED(41304, "请填写原因"),

    /** 档案已是目标状态（重复拉黑 / 对未拉黑档案解除拉黑） */
    STATUS_NOT_ALLOWED(41305, "档案状态不允许该操作"),

    /**
     * 申证前置：等级不足（BR-VOL-006 守卫 ②，V7 新增）。
     *
     * <p>文案里的「3 次」与冻结参数 {@code volunteer.elite_threshold = 3}（§10.1 第 40 项）
     * 一致；若后续调整阈值，此处文案需同步（错误码是枚举，无法读配置）。
     */
    NOT_SENIOR(41306, "仅累计出勤满 3 次的老志愿者可申领观众通行证"),

    /** 申证前置：本届在执勤名单，应凭 STAFF 证走 staff 通道（BR-VOL-006 守卫 ③，V7 新增） */
    ON_DUTY_THIS_EVENT(41307, "您本届已在志愿者执勤名单，凭执勤证走 staff 通道");

    private final int code;
    private final String message;

    VolunteerErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public int code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
