package com.manzhan.domain.user.model;

import java.time.LocalDateTime;

/**
 * C 端登录结果（API-C-001 wx-login 的领域返回；令牌签发在 Controller 层的
 * {@code CJwtTokenProvider}，故本记录<b>不含</b> token）。
 *
 * @param userId           用户 id（新用户亦已落库，此处必有值）
 * @param userNo           用户展示 ID
 * @param openid           微信 openid（由 {@code WxAuthProvider} 提供）
 * @param isNewUser        是否本次首次注册（前端据此引导完善资料 / 实名）
 * @param realnameVerified 是否已完成实名
 * @param profile          资料视图（与 API-C-003 同结构，前端一次拿全）
 */
public record LoginResult(
        Long userId,
        String userNo,
        String openid,
        boolean isNewUser,
        Boolean realnameVerified,
        UserProfileView profile) {
}