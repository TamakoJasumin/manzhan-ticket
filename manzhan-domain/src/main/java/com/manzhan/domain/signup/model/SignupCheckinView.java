package com.manzhan.domain.signup.model;

import java.time.LocalDateTime;

/**
 * 自助签到结果（API-C-104）。
 *
 * <p>与契约 {@code { signupRecordId, checkedIn, checkinTime, checkinType }} 一一对应，
 * 不额外塞字段 —— 签到是高频现场操作，响应体越小越好。
 *
 * @param signupRecordId 报名记录 ID
 * @param checkedIn      是否已签到（成功恒为 true）
 * @param checkinTime    签到时间
 * @param checkinType    签到方式：{@code SELF} 自助 / {@code ADMIN} 管理端代签
 */
public record SignupCheckinView(
        Long signupRecordId,
        boolean checkedIn,
        LocalDateTime checkinTime,
        String checkinType) {
}
