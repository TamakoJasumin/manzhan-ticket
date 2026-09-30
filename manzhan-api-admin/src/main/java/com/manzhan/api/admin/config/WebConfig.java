package com.manzhan.api.admin.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC 补充配置（管理端）。
 *
 * <p>管理端前端是 Vue3 + Vite 的浏览器应用，<b>本地开发确实需要 CORS</b>
 * （前端 dev server 通常在 5173/3000，后端在 8081）。
 * 因此这里只在 local / dev 放行，生产环境由 Nginx 同源部署，不在应用层开 CORS。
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
