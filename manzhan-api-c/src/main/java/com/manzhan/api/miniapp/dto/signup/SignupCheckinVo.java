package com.manzhan.api.miniapp.dto.signup;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 自助签到结果（API-C-104）。
 *
 * @param signupRecordId 报名记录 ID
 * @param checkedIn      是否已签到
 * @param checkinTime    签到时间
 * @param checkinType    签到方式（SELF 自助 / ADMIN 代签）
 */
public record SignupCheckinVo(
        @Schema(description = "报名记录 ID") Long signupRecordId,
        @Schema(description = "是否已签到") boolean checkedIn,
        @Schema(description = "签到时间") LocalDateTime checkinTime,
        @Schema(description = "签到方式：SELF / ADMIN") String checkinType) {
}
