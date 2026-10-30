package com.manzhan.api.miniapp.dto.file;

/**
 * API-C-043 文件上传结果。
 *
 * <p><b>{@code fileUrl} 是「落库用地址」，前端原样存进图片列即可</b>。
 * <b>2026-10-10 修正</b>：此前这里放的是 {@code FileStorage#store} 的裸 objectKey
 * （形如 {@code avatar/202610/u.jpg}），前端存进 {@code user.avatar_url} 之后
 * <b>两端都渲染不出来</b> —— 没有任何端点认识这种形状的地址。
 * 现由 {@code ImageUrlResolver} 在出口完成转换：
 * <ul>
 *   <li>公开 bizType（avatar / cover / banner）→ {@code /api/admin/common/download/avatar/202610/u.jpg}，
 *       可直接进 {@code <img src>}；</li>
 *   <li>敏感 bizType（signup / pass_apply / common）→ <b>仍返回裸 objectKey</b>，
 *       因为它们只能经 {@code LocalFileController} 下发的短时效签名 URL 下载，
 *       把地址写进图片列等于开了个匿名读证件的洞（见 {@code ImageUrlResolver} 的公开白名单）。</li>
 * </ul>
 *
 * <p><b>{@code sha256} 是幂等去重键</b>：同一用户重复上传同一张图（换文件名重传）
 * 可据此识别，避免「材料数量上限 5」被同一份文件刷满。
 *
 * @param fileUrl     文件访问地址（落库用；形态由 {@code ImageUrlResolver} 决定）
 * @param fileName    文件名（保名、**后缀按内容真实类型归一**：{@code scan.jfif} → {@code scan.jpg}）；
 *                    报名提交侧 {@code validateMaterials} 会校验该后缀，故不能透传客户端原后缀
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
