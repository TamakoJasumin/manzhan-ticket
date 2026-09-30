package com.manzhan.api.admin.dto.signup;

import jakarta.validation.constraints.NotBlank;

/**
 * SIG-13 手工补签请求体（ADM-H07）。
 *
 * @param remark 补签原因，<b>必填</b>（BR-SIG-011，契约错误码 {@code 40724}）。
 *               写入 {@code signup_checkin.checkin_remark} 留痕，供事后审计追溯。
 */
public record SignupCheckinRequest(@NotBlank(message = "请填写补签原因") String remark) {
}
