package com.manzhan.domain.signup.model;

import java.time.LocalDateTime;

/**
 * 管理端资质材料视图（API-SIG-08 响应，契约字段<b>逐字照抄</b>）。
 *
 * <p><b>{@code fileUrl} 已是签名 URL</b>（有效期 ≤ 30 分钟，ADM-H04「禁止裸链公开」）。
 * 原始 {@code signup_material.file_url} 是 objectKey，必须经
 * {@code FileStorage#presignedUrl} 换签后才可下发 ——
 * 裸 objectKey 等于让任何人拼出下载地址 bypassing 权限校验。
 *
 * @param id           材料 ID
 * @param materialType 材料类型：ID_CARD / PHOTO / WORK_PROOF / PORTFOLIO / OTHER
 * @param materialName 材料名称
 * @param fileUrl      签名后的可访问 URL
 * @param fileName     原始文件名
 * @param fileSize     文件大小（字节）
 * @param fileType     文件类型：IMAGE / PDF / DOC / OTHER
 */
public record SignupMaterialView(
        Long id,
        String materialType,
        String materialName,
        String fileUrl,
        String fileName,
        Long fileSize,
        String fileType) {
}