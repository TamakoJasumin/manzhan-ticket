package com.manzhan.domain.integration.wx;

/**
 * code2session 结果（值对象）。
 *
 * @param openid  用户在小程序下的唯一标识（非空）
 * @param unionid 用户在微信开放平台下的唯一标识（绑定开放平台后才有，可为 null）
 */
public record WxSession(String openid, String unionid) {
}
