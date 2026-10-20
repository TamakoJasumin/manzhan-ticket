package com.manzhan.api.admin.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 安卓值班台 P0 的配置绑定注册（{@link AppReleaseProperties}）。
 *
 * <p>刻意单独一个 {@code @Configuration} 而不是挂在 {@code SecurityConfig} 上：
 * 版本检查是<b>业务</b>配置，与安全过滤链没有任何关系，混在一起会让
 * 「改安全策略」与「发新版本」变成同一个类的改动点。
 */
@Configuration
@EnableConfigurationProperties(AppReleaseProperties.class)
public class AppReleaseConfig {
}
