package com.manzhan.api.admin.dto.message;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * MSG-08 举报处置请求体（ADM-I04）。
 *
 * @param action  处置动作：IGNORE 忽略 / HIDE 隐藏留言 / BAN 封禁用户
 * @param opinion 处置意见，<b>必填</b>（审计要求，与 USER-04 封禁原因同源）
 */
public record ReportHandleRequest(
        @NotBlank(message = "缺少处置动作")
        @Pattern(regexp = "^(IGNORE|HIDE|BAN)$", message = "处置动作仅支持 IGNORE / HIDE / BAN")
        String action,
        @NotBlank(message = "请填写处置意见")
        String opinion) {
}
