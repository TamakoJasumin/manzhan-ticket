package com.manzhan.api.admin.dto.message;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * MSG-09 官方回复请求体（ADM-I05）。
 *
 * <p><b>覆盖语义</b>：同一留言再次回复会覆盖旧的 {@code reply_content} 并刷新回复人 / 回复时间。
 * 官方回复表达的是「当前有效答复」，保留历史版本既无查询入口也无展示位。
 *
 * <p>长度上限 1000 字，与 {@code message.reply_content VARCHAR(1000)} 列宽对齐 ——
 * 校验放在入参层，避免超长内容进到数据库才报错。
 *
 * @param content 回复内容（必填，1-1000 字）
 */
public record MessageReplyRequest(
        @NotBlank(message = "请填写回复内容")
        @Size(max = 1000, message = "回复内容不得超过 1000 字")
        String content) {
}