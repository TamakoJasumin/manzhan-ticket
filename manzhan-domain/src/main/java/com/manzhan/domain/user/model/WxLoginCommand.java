package com.manzhan.domain.user.model;

/**
 * C 端登录命令（provider 无关）。
 *
 * <p>把 openid / unionid 从「微信协议细节」中剥离出来：Controller 调
 * {@code WxAuthProvider#code2Session(code)} 拿到 {@link com.manzhan.domain.integration.wx.WxSession}
 * 后转成本命令再交给领域层。换真实微信实现时，本记录与领域层<b>均不需要改动</b>。
 *
 * @param openid  微信 openid（必填）
 * @param unionid 微信 unionid（可空）
 */
public record WxLoginCommand(String openid, String unionid) {
}