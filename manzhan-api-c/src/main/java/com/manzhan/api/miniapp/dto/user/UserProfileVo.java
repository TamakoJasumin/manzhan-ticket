package com.manzhan.api.miniapp.dto.user;

import java.time.LocalDateTime;

/**
 * API-C-003 / API-C-004 用户资料响应体。
 *
 * <p><b>{@code status} 来自 {@code user.status}</b>（NORMAL / BANNED / CANCELLED）。
 * 前端据此在「已注销」时直接清本地登录态并引导重新登录 —— 否则用户会拿着一个
 * 永远 401/403 的 token 反复重试。
 *
 * @param userId          用户主键（<b>包装类型 Long</b>；由 {@code JacksonConfig} 统一转字符串）
 * @param userNo          展示 ID
 * @param nickname        昵称
 * @param avatarUrl       头像
 * @param phoneMask       手机号脱敏（未绑定为 null）
 * @param status          账号状态
 * @param realnameVerified 是否已完成实名
 * @param realnameCount   已绑定实名条数（ME-008 入口角标）
 * @param lastLoginAt     最近登录时间
 */
public record UserProfileVo(
        Long userId,
        String userNo,
        String nickname,
        String avatarUrl,
        String phoneMask,
        String status,
        Boolean realnameVerified,
        long realnameCount,
        LocalDateTime lastLoginAt) {
}