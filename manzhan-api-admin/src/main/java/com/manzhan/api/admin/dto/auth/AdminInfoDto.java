package com.manzhan.api.admin.dto.auth;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

/** API-AUTH-02 响应中的 {@code adminInfo} 部分。 */
@Schema(description = "管理员基本信息")
public record AdminInfoDto(

        @Schema(description = "管理员 ID")
        Long id,

        @Schema(description = "账号")
        String username,

        @Schema(description = "昵称")
        String nickname,

        @Schema(description = "真实姓名")
        String realName,

        @Schema(description = "头像地址")
        String avatarUrl,

        /**
         * 必须显式声明 {@code @JsonProperty("isSuper")}：record 的访问器是 {@code isSuper()}，
         * Jackson 会把它推导为属性名 {@code super}，与契约字段名不符。
         */
        @JsonProperty("isSuper")
        @Schema(description = "是否超级管理员")
        boolean isSuper,

        @Schema(description = "是否需强制改密")
        boolean needChangePwd) {
}
