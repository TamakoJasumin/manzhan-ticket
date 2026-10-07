package com.manzhan.api.miniapp.dto.signup;

/**
 * 报名材料（API-C-024 提交 / API-C-027 详情 共用）。
 *
 * <p><b>入参不含 {@code fileUrl} 的签名</b>：前端上传走 {@code API-C-043} 拿到
 * objectKey 后原样回传；<b>出参</b>只回文件名与类型，<b>不下发可下载链接</b> ——
 * 用户自己刚传的东西没必要再给一次下载入口。
 *
 * @param materialType 材料类型（ID_CARD / PHOTO / WORK_PROOF / PORTFOLIO / OTHER）
 * @param materialName 材料名称
 * @param fileUrl      文件地址（objectKey 或完整 URL）
 * @param fileName     原始文件名
 * @param fileSize     文件大小（字节）
 * @param fileType     文件类型（IMAGE / PDF / DOC / OTHER）
 * @param sort         排序
 */
public record MaterialDto(
        String materialType,
        String materialName,
        String fileUrl,
        String fileName,
        Long fileSize,
        String fileType,
        Integer sort) {
}
