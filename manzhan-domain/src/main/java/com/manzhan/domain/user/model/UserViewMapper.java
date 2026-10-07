package com.manzhan.domain.user.model;

import com.manzhan.domain.user.entity.User;

import java.time.LocalDateTime;

/**
 * 微信用户实体 → C 端视图的转换。
 *
 * <p><b>存在的理由</b>：{@link User} 实体带着 {@code openid} / {@code phoneCipher} /
 * {@code phoneHash} / {@code banReason} 等列。管理端详情接口已经用
 * {@code LambdaQueryWrapper#select} 限定列 + 脱敏投影做了处理，
 * C 端同样不能直接返回实体 —— 尤其 {@code phoneCipher} 属「唯一可还原来源」，
 * 透传即属于过度暴露（契约附录 8.3 硬性规定 1）。
 *
 * <p>因此所有出 C 端的用户数据都必须经本类转换。
 */
public final class UserViewMapper {

    private UserViewMapper() {
    }

    /** 转换为 C 端资料视图。 */
    public static UserProfileView toProfileView(User user, long realnameCount) {
        return new UserProfileView(
                user.getId(),
                user.getUserNo(),
                user.getNickname(),
                user.getAvatarUrl(),
                user.getPhoneMask(),
                user.getRealnameVerified(),
                realnameCount,
                user.getLastLoginAt(),
                user.getCreatedAt());
    }

    /** 是否已完成实名（{@code null} 视为未实名）。 */
    public static boolean realnameVerified(User user) {
        return Boolean.TRUE.equals(user.getRealnameVerified());
    }
}