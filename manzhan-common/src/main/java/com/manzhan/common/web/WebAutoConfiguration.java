package com.manzhan.common.web;

import com.manzhan.common.config.CommonProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Import;

/**
 * manzhan-common 的 Web 横切自动装配。
 *
 * <p>为什么用「自动装配 + AutoConfiguration.imports」而不是让各应用
 * {@code @ComponentScan("com.manzhan.common")}：
 * <ol>
 *   <li>本类带 {@code @ConditionalOnWebApplication}，在非 Web 上下文（如 manzhan-domain
 *       被单独测试）恒不成立，<b>从物理上保证</b> Web 组件不会渗入领域层；</li>
 *   <li>两个 api 模块无需重复声明扫描范围，避免把 common 的其他包也一并扫进来。</li>
 * </ol>
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(CommonProperties.class)
@Import({TraceIdFilter.class, GlobalExceptionHandler.class, TraceIdResponseAdvice.class})
public class WebAutoConfiguration {
}
