package com.manzhan.common.storage;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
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

    /**
     * 按 {@code manzhan.storage.type} 装配唯一实现。
     *
     * <p><b>为什么用单方法 if/else 而不是两个 {@code @ConditionalOnProperty} 方法</b>：
     * 条件装配对取值大小写、空串、前后空格是严格字面匹配，一旦环境变量写成 {@code COS}
     * 或 {@code " cos "}，两个分支会**同时不匹配**，结果是容器里根本没有 {@link FileStorage}
     * bean，应用在 {@code FileController} 注入处直接启动失败（云托管上表现为探针拒绝，
     * 看不到真正的异常）。这里改为「归一化后判定 + 未知取值直接报错」，把
     * 配置错误暴露成一条可读的启动异常，而不是一个语义不明的空 bean 缺口。
     */
    @Bean
    @ConditionalOnMissingBean(FileStorage.class)
    public FileStorage fileStorage(StorageProperties properties) {
        String raw = properties.getType();
        String type = (raw == null || raw.trim().isEmpty()) ? "local" : raw.trim();
        if ("cos".equalsIgnoreCase(type)) {
            return new CosFileStorage(properties);
        }
        if ("local".equalsIgnoreCase(type)) {
            return new LocalFileStorage(properties);
        }
        throw new IllegalStateException(
                "不支持的 manzhan.storage.type=" + raw + "，可选值：local / cos");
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
