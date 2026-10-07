package com.manzhan.api.miniapp.dto.signup;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * API-C-024 提交报名请求体（<b>报名不强制实名</b>）。
 *
 * <p><b>{@code realnameId} 可空</b>：仅当项目 {@code requireRealname = true} 时必填，
 * 由领域层按项目配置判定（BR-SIG-004）—— 这个依赖在 DTO 层拿不到。
 *
 * @param signupItemId 报名项目 ID
 * @param realnameId   实名 ID（项目要求实名时必填）
 * @param formData     表单值（JSON 文本；必填，字段由项目 form_schema 定义）
 * @param materials    材料数组（项目要求材料时必填）
 */
public record SignupSubmitRequest(
        @NotNull(message = "缺少报名项目") Long signupItemId,
        Long realnameId,
        @NotBlank(message = "请完整填写报名信息") @Size(max = 20000, message = "表单内容过长")
        String formData,
        @Valid List<MaterialDto> materials) {
}
