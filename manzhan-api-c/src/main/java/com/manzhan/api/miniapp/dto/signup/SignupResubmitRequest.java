package com.manzhan.api.miniapp.dto.signup;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * 报名重新提交请求（API-C-103）。
 *
 * <p>只收 {@code formData} —— 重提不改材料，材料在首次提交时已上传并随记录保留。
 * 若将来需要「重提时补材料」，应新增字段而不是复用本 DTO（避免把「改表单」
 * 与「补材料」两种语义混在一个端点里）。
 *
 * @param formData 更新后的表单值（JSON 字符串，由前端按项目表单定义序列化）
 */
public record SignupResubmitRequest(
        @NotBlank(message = "报名表单不能为空")
        @Schema(description = "更新后的报名表单（JSON 字符串）", requiredMode = Schema.RequiredMode.REQUIRED)
        String formData) {
}
