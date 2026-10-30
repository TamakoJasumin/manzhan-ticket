package com.manzhan.common.storage;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

/**
 * 文件存储自动装配。
 *
 * <p>与 common 其他横切组件一致，通过 {@code AutoConfiguration.imports} 自注册，
 * 不依赖应用方的组件扫描。按 {@code manzhan.storage.type} 装配实现：
 * <ul>
 *   <li>{@code local}（或缺省）→ {@link LocalFileStorage}；</li>
 *   <li>{@code oss} → 后续批次新增 OssFileStorage（本类届时追加条件分支）。</li>
 * </ul>
 *
 * <p><b>控制器为什么也在这里装配</b>：{@link PublicFileController} 必须在
 * <b>两个应用里注册同一路径</b>（小程序连 C 端 :8080、管理端连 :8081）。
 * 放进各自应用的 controller 包就会退回「只有管理端有」的旧问题 ——
 * 小程序拼出的地址指向一个没有该路由的端口，404 且日志在另一个进程里。
 * 作为 Bean 注册（而非靠组件扫描）可保证两端逐字一致。
 */
@AutoConfiguration
@EnableConfigurationProperties(StorageProperties.class)
public class StorageAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(FileStorage.class)
    @ConditionalOnProperty(name = "manzhan.storage.type", havingValue = "local", matchIfMissing = true)
    public FileStorage localFileStorage(StorageProperties properties) {
        return new LocalFileStorage(properties);
    }

    /**
     * COS 实现：云托管等无持久盘环境使用。
     *
     * <p>公开图片仍走 /api/public/file/**（后端从 COS 读流），敏感材料走 COS 预签名 URL。
     */
    @Bean
    @ConditionalOnMissingBean(FileStorage.class)
    @ConditionalOnProperty(name = "manzhan.storage.type", havingValue = "cos")
    public FileStorage cosFileStorage(StorageProperties properties) {
        return new CosFileStorage(properties);
    }

    /**
     * 签名密钥的生产档校验（fail-fast）。
     *
     * <p>注册为 Bean 而不是写在 {@code StorageProperties} 的 {@code @PostConstruct}：
     * {@code @ConfigurationProperties} 类不是 Spring 管理的生命周期回调目标，
     * 其上的 {@code @PostConstruct} 不会被调用；{@code @Validated} 也表达不了
     * 「不等于默认值」这类语义。详见 {@link StorageKeyGuard} 类注释。
     *
     * <p><b>两个应用都要注册</b>：它们各自的签名端点用同一把密钥，
     * 任一端漏校验都等于没校验。
     */
    @Bean
    public StorageKeyGuard storageKeyGuard(StorageProperties properties, Environment environment) {
        return new StorageKeyGuard(properties, environment);
    }

    /**
     * 图片地址转换器。两个应用都注册，使「库内值 → 可渲染地址」的口径在 C 端与管理端<b>完全一致</b>。
     *
     * <p>不设 {@code @ConditionalOnMissingBean}：本类无状态、无外部依赖，
     * 应用方覆盖它的唯一合理理由是「要换图片形态」，那时应当显式声明 Bean 顶掉。
     */
    @Bean
    public ImageUrlResolver imageUrlResolver(StorageProperties properties) {
        return new ImageUrlResolver(properties);
    }

    /**
     * 公开图片端点，<b>两个应用同一路径</b>（见类注释：不能只挂在管理端）。
     *
     * <p>与 {@link #localFileStorage} 同一个 {@code @ConditionalOnProperty}：
     * 换 OSS / MinIO 后对象存储自带公开分发，本端点语义不再适用。
     */
    @Bean
    public PublicFileController publicFileController(FileStorage fileStorage) {
        return new PublicFileController(fileStorage);
    }
}
