package com.manzhan.api.miniapp.dto.pass;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * 通行证申请重新提交请求（API-C-110）。
 *
 * <p>只收 {@code formData}：重提不改已上传的资质材料（作品集等），
 * 材料在首次申请时已上传并随申请单保留。若将来需要「重提时补材料」，
 * 应新增字段而不是复用本 DTO，避免把两种语义混进同一个端点。
 *
 * @param formData 更新后的申请表单（JSON 字符串）
 */
public record PassResubmitRequest(
        @NotBlank(message = "申请信息不能为空")
        @Schema(description = "更新后的申请表单（JSON 字符串）", requiredMode = Schema.RequiredMode.REQUIRED)
        String formData) {
}
