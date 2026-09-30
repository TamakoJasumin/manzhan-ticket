package com.manzhan.api.admin.dto.signup;

import java.time.LocalDateTime;

/**
 * SIG-12 签到记录列表行：签到流水 + 关联报名信息 + 报名人信息（ADM-H07）。
 *
 * <p>签到流水 {@code signup_checkin} 本身只有 ID 与签到动作，
 * 列表需要「谁、报了什么项目、什么时候报的、什么时候签的」，故在此做一次关联拼装。
 *
 * @param id              签到流水 ID
 * @param signupRecordId  报名记录 ID
 * @param signupNo        报名单号
 * @param signupItemId    报名项目 ID
 * @param signupItemName  报名项目名称
 * @param eventId         活动 ID
 * @param sessionId       场次 ID（报名无场次维度，通常为 null）
 * @param userId          报名用户 ID
 * @param userNo          用户展示 ID
 * @param nickname        用户昵称
 * @param phoneMask       脱敏手机号（管理端只展示脱敏值）
 * @param realnameMask    姓名脱敏
 * @param appliedTime     报名时间（{@code signup_record.created_at}）
 * @param recordStatus    报名记录当前状态
 * @param checkinType     签到方式：SELF 自助 / ADMIN 手工补签 / REVOKE 撤销
 * @param checkinCode     签到码（手工补签时为报名单号）
 * @param checkinTime     签到时间
 * @param checkinAdminId  操作人 admin_user.id（手工补签非空）
 * @param checkinRemark   签到备注（手工补签原因为必填）
 * @param status          签到状态：CHECKED_IN 已签到 / CANCELLED 已取消
 */
public record SignupCheckinItem(Long id,
                                Long signupRecordId,
                                String signupNo,
                                Long signupItemId,
                                String signupItemName,
                                Long eventId,
                                Long sessionId,
                                Long userId,
                                String userNo,
                                String nickname,
                                String phoneMask,
                                String realnameMask,
                                LocalDateTime appliedTime,
                                String recordStatus,
                                String checkinType,
                                String checkinCode,
                                LocalDateTime checkinTime,
                                Long checkinAdminId,
                                String checkinRemark,
                                String status) {
}
