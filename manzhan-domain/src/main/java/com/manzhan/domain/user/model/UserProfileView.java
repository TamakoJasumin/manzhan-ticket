package com.manzhan.domain.user.model;

import java.time.LocalDateTime;

/**
 * C 端用户资料视图（API-C-003 / API-C-004）。
 *
 * <p>字段严格对齐契约「响应参数（data）」；<b>不含</b> {@code phoneCipher} /
 * {@code phoneHash} / {@code openid} 以外任何敏感列，只出 {@code phoneMask}。
 *
 * @param userId          用户 id
 * @param userNo          用户展示 ID（如 27435518445）
 * @param nickname        昵称（可为 null）
 * @param avatarUrl       头像地址（可为 null）
 * @param phoneMask       手机号脱敏（可为 null）
 * @param realnameVerified 是否已完成实名：0 否 / 1 是
 * @param realnameCount   已绑定实名条数（前端据此提示是否还能新增）
 * @param lastLoginAt     最近登录时间
 * @param createdAt       注册时间
 */
public record UserProfileView(
        Long userId,
        String userNo,
        String nickname,
        String avatarUrl,
        String phoneMask,
        Boolean realnameVerified,
        long realnameCount,
        LocalDateTime lastLoginAt,
        LocalDateTime createdAt) {
}