package com.manzhan.api.miniapp;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;

/**
 * C 端小程序服务（端口 8080）。
 *
 * <p><b>两个刻意的包扫描约束</b>：
 * <ol>
 *   <li>{@code @ComponentScan} 只扫 {@code com.manzhan.api.miniapp} 与 {@code com.manzhan.domain}，
 *       <b>不扫 {@code com.manzhan.common}</b> —— common 的 Web 横切组件通过
 *       {@code AutoConfiguration.imports} 自注册，不需要也不应该被组件扫描。</li>
 *   <li>{@code @MapperScan} 显式列出各域包，<b>故意不含 {@code com.manzhan.domain.admin.mapper}</b>。
 *       这样「C 端禁止访问 admin_* 表」从口头纪律变成启动期事实（ARCHITECTURE.md §11 风险 3）。</li>
 * </ol>
 *
 * <p>另注：C 端<b>不引入 Flyway</b>，数据库迁移由 {@code manzhan-api-admin} 独占执行。
 */
@SpringBootApplication
@ComponentScan(basePackages = {"com.manzhan.api.miniapp", "com.manzhan.domain"})
@MapperScan(basePackages = {
        "com.manzhan.domain.user.mapper",
        "com.manzhan.domain.event.mapper",
        "com.manzhan.domain.order.mapper",
        "com.manzhan.domain.ticket.mapper",
        "com.manzhan.domain.signup.mapper",
        "com.manzhan.domain.message.mapper",
        "com.manzhan.domain.marketing.mapper"
})
public class MiniAppApplication {

    public static void main(String[] args) {
        SpringApplication.run(MiniAppApplication.class, args);
    }
}
