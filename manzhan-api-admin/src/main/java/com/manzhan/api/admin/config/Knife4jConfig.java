package com.manzhan.api.admin.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * 接口文档配置（管理端）。
 *
 * <p>仅 local / dev / remote 生效。生产环境<b>必须关闭或加 IP 白名单</b>
 * （ARCHITECTURE.md §3）：管理端接口暴露了订单、实名、退款审批等敏感能力，
 * 文档开放等于把接口清单直接送人。
 */
@Configuration
@Profile({"local", "dev", "remote"})
public class Knife4jConfig {

    @Bean
    public OpenAPI adminOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("漫展票务 · 管理端接口")
                        .description("面向运营/审核/财务/核销人员：RBAC、活动票种、订单退款审批、核销、报名审核、报表对账")
                        .version("v1.0"))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")))
                // 声明全局安全要求：让文档里每个接口都显示锁图标，
                // 并在 Knife4j 的「Authorize」填入令牌后对全部接口生效 —— 否则调试时得逐个手填请求头。
                // 注意：这只是**文档层面的标注**，真正的鉴权由 SecurityConfig 的过滤链决定。
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }
}
