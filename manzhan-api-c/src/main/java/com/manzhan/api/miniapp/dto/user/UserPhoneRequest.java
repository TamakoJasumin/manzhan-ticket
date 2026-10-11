package com.manzhan.api.miniapp.dto.user;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 绑定手机号请求（API-C-117）。
 *
 * <p><b>★ 只接受微信一次性 {@code code}，不接受明文手机号</b>：
 * 若允许前端直接上传手机号，任何人都能给自己绑定任意号码，等于没有任何验证。
 * code 只能由真机小程序在用户点「允许」后取得，且 5 分钟内有效。
 *
 * @param code 微信手机号一次性 code
 */
public record UserPhoneRequest(
        @NotBlank(message = "手机号授权 code 不能为空")
        @Size(max = 256, message = "code 长度不合法")
        @Schema(description = "微信手机号一次性 code（非明文手机号）",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String code) {
}
