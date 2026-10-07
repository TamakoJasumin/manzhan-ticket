package com.manzhan.common.storage;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 文件存储配置（{@code manzhan.storage.*}）。
 *
 * <p>与既有管理端上传目录 {@code manzhan.biz.upload.dir} 的关系：本前缀是 C 端建设引入的
 * 存储抽象配置，{@code dir} 默认值与管理端保持同口径（工作目录下 {@code uploads}），
 * 后续管理端接入 {@link FileStorage} 时以本配置为准。
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "manzhan.storage")
public class StorageProperties {

    /** 存储类型：local 本地磁盘（默认）/ oss 对象存储（后续批次） */
    private String type = "local";

    /** 本地存储根目录（相对路径会先解析为工作目录下的绝对路径） */
    private String dir = "uploads";

    /** 单文件大小上限（MB），§10.1 第 34 项冻结值 10 */
    private int maxSizeMb = 10;

    /** 单次上传文件数上限，§10.1 第 34 项冻结值 5 */
    private int maxCount = 5;

    /** 「签名 URL」默认有效期（秒） */
    private long urlTtlSeconds = 3600;

    /**
     * 「签名 URL」的前端可见路径前缀。
 *
     * <p><b>本前缀必须有一个真实存在的端点消费它</b>（2026-10-06 修正）。
     * 原默认值 {@code /api/common/file} 指向一条<b>谁都没有映射的路径</b> ——
     * {@code verifySignature} 写了但零调用方，签发出来的 URL 100% 打不开。
     * 故障表现为「SIG-09 返回 code=0 但前端预览不出来」，且极易被误判成前端 bug，
     * 比启动失败更难发现。
     *
     * <p><b>为什么落在 admin 侧</b>：契约 {@code API-SIG-09} 属管理端
     * （{@code GET /signup/materials/{materialId}/download}，权限
     * {@code adm:signup:material:download}），而报名材料只由管理端审核方下载；
     * C 端接口（API-C-024 / 038）只回显材料名，不下发可下载链接。
     * 故端点只需存在于 {@code manzhan-api-admin}。
     *
     * <p>换 OSS / MinIO 后本前缀不再被使用（{@code OssFileStorage} 直接返回
     * 对象存储自己的签名 URL，签名语义由存储服务管），故对应的
     * {@code LocalFileController} 也只在 {@code manzhan.storage.type=local} 时注册。
     */
    private String urlPrefix = "/api/admin/common/file";

    /**
     * 本地「签名 URL」的 HMAC 密钥。
     *
     * <p>生产环境应通过环境变量 {@code STORAGE_SIGN_KEY} 覆盖（≥32 字符）；
     * 默认值仅用于本地联调，生产沿用默认值等于签名可被伪造。
     */
    private String signKey = "manzhan-local-storage-sign-key-change-me-please";
}
