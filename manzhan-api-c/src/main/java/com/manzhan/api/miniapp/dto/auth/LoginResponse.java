package com.manzhan.api.miniapp.dto.auth;

/**
 * API-C-001 / API-C-002 登录响应体。
 *
 * <p>两个接口共用：002 的响应<b>不含</b> {@code isNewUser} / {@code realnameVerified} /
 * {@code userInfo}（契约示例如此），故这些字段可空 —— 刷新场景前端不重置本地用户态。
 *
 * @param accessToken     访问令牌（JWT，2 小时）
 * @param refreshToken    刷新令牌（JWT，30 天，一次性轮换）
 * @param expiresIn       accessToken 剩余有效秒数（7200）
 * @param tokenType       固定 {@code Bearer}
 * @param isNewUser       是否本次新注册（仅 001 返回）
 * @param realnameVerified 是否已完成实名（仅 001 返回，前端据此决定是否引导实名）
 * @param userInfo        用户概要（仅 001 返回）
 */
public record LoginResponse(
        String accessToken,
        String refreshToken,
        long expiresIn,
        String tokenType,
        Boolean isNewUser,
        Boolean realnameVerified,
        UserBrief userInfo) {

    /** 令牌类型（契约固定值）。 */
    public static final String BEARER = "Bearer";

    /**
     * 用户概要（契约 {@code userInfo} 子对象）。
     *
     * <p><b>只有 4 个字段</b>，刻意不含 {@code phoneMask} / {@code status}：
     * 登录响应会在每次冷启动时返回，携带手机号脱敏等于每次登录都多泄一次信息；
     * 这些字段由 {@code API-C-003 用户资料} 按需获取。
     *
     * @param userId    用户主键（<b>用包装类型 Long</b>；由 {@code JacksonConfig} 的
     *                  {@code ToStringSerializer} 统一序列化为字符串，规避 JS 精度丢失）
     * @param userNo    展示 ID
     * @param nickname  昵称（可空）
     * @param avatarUrl 头像（可空）
     */
    public record UserBrief(Long userId, String userNo, String nickname, String avatarUrl) {
    }

    /** 仅 001 用：带用户态的完整响应。 */
    public static LoginResponse ofLogin(String accessToken, String refreshToken, long expiresIn,
                                        boolean isNewUser, boolean realnameVerified,
                                        UserBrief userInfo) {
        return new LoginResponse(accessToken, refreshToken, expiresIn, BEARER,
                isNewUser, realnameVerified, userInfo);
    }

    /** 仅 002 用：只返回两个令牌（不重置用户态）。 */
    public static LoginResponse ofRefresh(String accessToken, String refreshToken, long expiresIn) {
        return new LoginResponse(accessToken, refreshToken, expiresIn, BEARER,
                null, null, null);
    }
}