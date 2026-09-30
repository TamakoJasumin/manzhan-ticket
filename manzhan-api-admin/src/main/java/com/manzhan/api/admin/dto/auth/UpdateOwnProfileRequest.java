package com.manzhan.api.admin.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 修改本人信息请求体（昵称 / 头像）。
 *
 * <p>{@code avatarUrl} 语义为<b>全量提交</b>：前端总是把当前头像 URL 一起提交，
 * 未更换头像时传原值、清空头像时传 {@code null}；后端按提交值覆盖，
 * 不区分「字段未传」与「显式清空」。
 */
@Schema(description = "修改本人信息请求")
public record UpdateOwnProfileRequest(

        @Schema(description = "昵称（1-64 字符）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入昵称")
        @Size(max = 64, message = "昵称不能超过 64 个字符")
        String nickname,

        @Schema(description = "头像 URL；传 null 表示清空头像")
        @Size(max = 512, message = "头像地址过长")
        String avatarUrl) {
}
