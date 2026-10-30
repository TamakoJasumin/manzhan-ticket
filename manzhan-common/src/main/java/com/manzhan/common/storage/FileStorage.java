package com.manzhan.common.storage;

import java.io.InputStream;

/**
 * 文件存储抽象（ARCHITECTURE-C-EXPANSION §A.5）。
 *
 * <p>当前实现：{@link LocalFileStorage}（本地磁盘，默认）。OSS / MinIO 接入为后续独立批次，
 * 届时新增实现类并切配置 {@code manzhan.storage.type=oss}，<b>业务代码零改动</b>。
 *
 * <p>两个消费方：管理端（报名材料下载 SIG-09、导出文件）与 C 端（API-C-043 文件上传）。
 * 接口契约字段（{@code fileUrl} / {@code downloadUrl} / {@code expiresIn}）在两种实现下语义一致。
 *
 * <p>本接口保持零 Spring 依赖，可被任何模块安全引用。
 */
public interface FileStorage {

    /**
     * 存储一个文件。
     *
     * @param in               文件内容流（由调用方关闭）
     * @param bizType          业务类型（如 signup-material / avatar / export），用作目录一级前缀，
     *                         仅允许 {@code [a-z0-9_-]}，防止路径注入
     * @param originalFilename 原始文件名（仅用于保留扩展名）
     * @param contentType      MIME 类型（本地实现不使用，OSS 实现作为对象元数据）
     * @return objectKey（相对键，如 {@code signup-material/202610/uuid.pdf}）；
     *         本地实现的 URL 即 {@link #presignedUrl(objectKey, ttl)} 的产物
     * @throws com.manzhan.common.error.BizException bizType 非法或落盘失败（40006 文件上传失败）
     */
    String store(InputStream in, String bizType, String originalFilename, String contentType);

    /**
     * 按<b>调用方给定的 objectKey</b> 落一个文件。
     *
     * <p><b>为什么需要它</b>：{@link #store} 会强制产出 {@code bizType/yyyyMM/uuid.ext}
     * 三段键，而管理端上传的产物在 {@code ImagePolicy.ADMIN_OBJECT_KEY_PATTERN} 里是
     * <b>两段</b>形状（{@code {yyyyMM}/{name}}）。若让管理端绕过本接口自己 {@code Files.copy}，
     * 一旦切到对象存储（COS/OSS）就会出现「写进容器临时盘、读取却查对象存储」的裂图，
     * 且只在换存储后才暴露。故把「按指定键写入」下沉到抽象，两种实现各自落地。
     *
     * <p>实现方必须对 {@code objectKey} 做路径穿越校验（本地实现复用 startsWith 判定）。
     *
     * @param objectKey   相对键，如 {@code 202610/3f2a....png}
     * @param in          文件内容流（由调用方关闭）
     * @param length      字节数（对象存储需要 Content-Length，本地实现可用于预校验）
     * @param contentType MIME 类型
     * @return 实际写入的 objectKey
     */
    String storeAt(String objectKey, InputStream in, long length, String contentType);

    /**
     * 生成带时效的下载地址。
     *
     * <p>本地实现返回「带 HMAC 令牌的本机 URL」（{@code urlPrefix + objectKey?expires&sign}），
     * 以短期签名近似「签名 URL」语义；OSS 实现返回真正的签名 URL。两种实现下
     * 调用方拿到的字段名与有效期语义一致。
     *
     * @param objectKey  {@link #store} 返回的键
     * @param ttlSeconds 有效期（秒）
     * @return 可直接下发给前端的下载地址
     */
    String presignedUrl(String objectKey, long ttlSeconds);

    /**
     * 删除一个文件（幂等：文件不存在不报错）。
     *
     * @param objectKey {@link #store} 返回的键
     */
    void delete(String objectKey);

    /**
     * 读取对象内容（供「本地签名 URL」的下载端点使用）。
     *
     * <p><b>为什么要有这个方法</b>：{@link #presignedUrl} 签发出的 URL 必须有消费方，
     * 而下载端点既要校验签名、又要<b>按 objectKey 安全地读到文件</b>。
     * 若让端点自己用 {@code StorageProperties#getDir()} 拼路径，
     * 就把 {@code LocalFileStorage} 内部的「绝对化 + startsWith 防目录穿越」逻辑
     * <b>复制了一份</b>到 Web 层 —— 那是最容易在后续迭代中被改漏的安全逻辑。
     * 故读取能力下沉到抽象本身，端点只依赖接口。
     *
     * <p><b>默认不支持</b>：OSS / MinIO 实现应由浏览器直连对象存储（其签名 URL 自带鉴权），
     * 不经过应用服务器，因此不需要实现本方法。届时 {@code LocalFileController}
     * 也会因 {@code @ConditionalOnProperty(type = "local")} 而不注册。
     *
     * @param objectKey {@link #store} 返回的键
     * @return 文件字节
     * @throws com.manzhan.common.error.BizException 键非法（含目录穿越）或文件不存在
     * @throws UnsupportedOperationException 当前实现不支持经应用侧读流
     */
    default byte[] read(String objectKey) {
        throw new UnsupportedOperationException(
                "当前存储实现不支持经应用侧读取对象：" + getClass().getSimpleName());
    }

    /**
     * 校验本签发方给出的 URL 签名。
     *
     * <p><b>与 {@link #presignedUrl} 成对</b>：签发方与校验方必须是同一个实现，
     * 否则密钥域不一致会导致所有签名校验失败。
     *
     * <p><b>默认不认任何签名</b>（返回 false）：对象存储的签名由存储服务自己校验，
     * 应用侧无从也不应重算。
     *
     * @param objectKey 键
     * @param expires   URL 上的过期时间（epoch 秒）
     * @param sign      URL 上的签名
     * @return 签名有效且未过期返回 true
     */
    default boolean verifySignature(String objectKey, long expires, String sign) {
        return false;
    }
}
