package com.manzhan.common.storage;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * 文件存储自动装配。
 *
 * <p>与 common 其他横切组件一致，通过 {@code AutoConfiguration.imports} 自注册，
 * 不依赖应用方的组件扫描。按 {@code manzhan.storage.type} 装配实现：
 * <ul>
 *   <li>{@code local}（或缺省）→ {@link LocalFileStorage}；</li>
 *   <li>{@code oss} → 后续批次新增 OssFileStorage（本类届时追加条件分支）。</li>
 * </ul>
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
}
