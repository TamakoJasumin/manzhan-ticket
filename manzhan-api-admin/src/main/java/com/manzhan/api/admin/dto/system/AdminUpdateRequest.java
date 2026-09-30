package com.manzhan.api.admin.dto.system;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** API-SYS-03 编辑管理员请求体（username 不可修改；乐观锁 version 必传）。 */
@Schema(description = "编辑管理员请求")
public record AdminUpdateRequest(

        @Schema(description = "昵称", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入昵称")
        String nickname,

        @Schema(description = "真实姓名")
        String realName,

        @Schema(description = "手机号")
        String phone,

        @Schema(description = "邮箱")
        String email,

        @Schema(description = "备注")
        String remark,

        @Schema(description = "乐观锁版本号（列表接口回传）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "缺少版本号，请刷新后重试")
        Long version) {
}
