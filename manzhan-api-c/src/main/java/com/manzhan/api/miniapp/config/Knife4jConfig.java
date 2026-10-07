package com.manzhan.api.miniapp.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * 接口文档（Knife4j / OpenAPI3）配置。
 *
 * <p>仅在 local / dev / remote 生效；生产环境通过 {@code application-prod.yml} 中的
 * {@code knife4j.enable=false} 与 {@code springdoc.api-docs.enabled=false} 双层关闭。
 *
 * <p>声明 Bearer securityScheme 与全局安全要求：文档里每个需登录的接口都显示锁图标，
 * 在 Knife4j 的「Authorize」填入 C 端 accessToken 后对全部接口生效 ——
 * 否则调试时得逐个手填请求头。真正的鉴权由 {@link SecurityConfig} 的过滤链决定。
 */
@Configuration
@Profile({"local", "dev", "remote"})
public class Knife4jConfig {

    @Bean
    public OpenAPI miniAppOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("漫展票务 · C 端小程序接口")
                        .description("面向观众（微信小程序）：登录、活动浏览、下单、支付、票券、报名、留言")
                        .version("v1.0"))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")))
                // 全局安全要求：让文档里每个接口都显示锁图标，Authorize 一次全局生效
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }
}
