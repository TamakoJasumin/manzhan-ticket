package com.manzhan.domain.signup.model;

/**
 * 管理端材料下载结果（API-SIG-09 响应，契约字段<b>逐字照抄</b>）。
 *
 * @param downloadUrl 签名下载地址（有效期 ≤ 30 分钟）
 * @param expiresIn   有效期（秒）
 */
public record MaterialDownloadView(String downloadUrl, long expiresIn) {
}