package com.manzhan.api.miniapp.security;

import java.io.Serializable;

/**
 * 当前登录 C 端用户的轻量身份（放在 Spring Security 的 Authentication.principal 里）。
 *
 * <p>只承载鉴权所需字段，全部来自 JWT Claims（Part G：{@code sub=openid}、
 * {@code userId/openid/typ/jti}），不含昵称头像等资料 —— profile 接口需要完整视图时
 * 再按 {@code userId} 现查一次。
 *
 * @param userId 用户 ID（user.id，主体表与管理端 admin_user 物理隔离）
 * @param openid 微信 openid
 * @param jti    当前 access token 的会话标识（对应 Redis c:session:{userId} 的值）
 */
public record CUserPrincipal(Long userId, String openid, String jti) implements Serializable {
}
