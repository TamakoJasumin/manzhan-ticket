package com.manzhan.domain.signup.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * C 端提交报名命令（API-C-024）。
 *
 * @param signupItemId 报名项目 id
 * @param realnameId   实名 id（项目 {@code requireRealname = true} 时必填）
 * @param formData     表单值（JSON 文本，与 {@code signup_item.form_schema} 对应）
 * @param materials    材料数组（项目 {@code requireMaterial = true} 时必填）
 */
public record SignupSubmitCommand(
        Long signupItemId,
        Long realnameId,
        String formData,
        List<MaterialCommand> materials) {

    /**
     * 材料上传项（与 {@code signup_material} 表列一一对应）。
     *
     * @param materialType 材料类型（ID_CARD / PHOTO / WORK_PROOF / PORTFOLIO / OTHER）
     * @param materialName 材料名称
     * @param fileUrl      文件地址（objectKey 或完整 URL）
     * @param fileName     原始文件名
     * @param fileSize     文件大小（字节）
     * @param fileType     文件类型（IMAGE / PDF / DOC / OTHER）
     * @param sort         排序
     */
    public record MaterialCommand(String materialType,
                                  String materialName,
                                  String fileUrl,
                                  String fileName,
                                  Long fileSize,
                                  String fileType,
                                  Integer sort) {
    }

    /** 材料数量上限（§10.1 第 34 项 {@code upload.max_count}）。 */
    public static final int MAX_MATERIALS = 5;

    /** 单文件大小上限（MB，§10.1 第 34 项 {@code upload.max_size_mb}）。 */
    public static final int MAX_SIZE_MB = 10;

    /** 允许的文件扩展名（BR-SIG-005：jpg/jpeg/png/pdf）。 */
    public static final java.util.List<String> ALLOWED_EXTENSIONS =
            java.util.List.of("jpg", "jpeg", "png", "pdf");
}