package com.manzhan.api.miniapp.dto.file;

/**
 * API-C-043 文件上传结果。
 *
 * <p><b>{@code fileUrl} 是「落库用地址」</b>（objectKey），<b>不是</b>给用户直接看的链接 ——
 * 报名 / 通行证材料是敏感文件，预览要走 {@code API-SIG-08} 的签名 URL。
 *
 * <p><b>{@code sha256} 是幂等去重键</b>：同一用户重复上传同一张图（换文件名重传）
 * 可据此识别，避免「材料数量上限 5」被同一份文件刷满。
 *
 * @param fileUrl     文件访问地址（落库用）
 * @param fileName    原始文件名
 * @param fileSize    文件大小（字节）
 * @param fileType    IMAGE / PDF / DOC / OTHER
 * @param contentType MIME 类型
 * @param sha256      文件 SHA-256
 */
public record UploadResultVo(
        String fileUrl,
        String fileName,
        long fileSize,
        String fileType,
        String contentType,
        String sha256) {
}
