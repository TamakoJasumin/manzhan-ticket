package com.manzhan.api.miniapp.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC 补充配置。
 *
 * <p>小程序端走的是微信自己的网络栈，不受浏览器同源策略约束，因此 CORS 并非必需。
 * 这里仅为<b>本地联调</b>（浏览器直接访问 127.0.0.1:8080、调试工具、Postman Web 等）放行，
 * 且只在 local / dev 生效。
 *
 * <p>生产环境不在应用层开 CORS：对外入口只有 Nginx，跨域策略在 Nginx 统一处理。
 */
@Configuration
@Profile({"local", "dev"})
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
