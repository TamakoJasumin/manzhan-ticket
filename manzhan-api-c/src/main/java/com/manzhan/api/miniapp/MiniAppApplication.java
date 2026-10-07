package com.manzhan.api.miniapp;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

/**
 * C 端小程序服务（端口 8080）。
 *
 * <p><b>三个刻意的包扫描约束</b>：
 * <ol>
 *   <li>{@code @ComponentScan} 只扫 {@code com.manzhan.api.miniapp} 与 {@code com.manzhan.domain}，
 *       <b>不扫 {@code com.manzhan.common}</b> —— common 的 Web 横切组件通过
 *       {@code AutoConfiguration.imports} 自注册，不需要也不应该被组件扫描。</li>
 *   <li>{@code @ComponentScan} <b>排除 {@code com.manzhan.domain.admin..*}</b>：
 *       domain 的 admin 包下 service 依赖 {@code admin.mapper}，而 {@code @MapperScan}
 *       白名单（见下）故意不含 admin —— 若不排除，C 端启动时这批 service 会被实例化，
 *       其 Mapper 依赖注入必然失败（开工评估 §1.2 的硬阻塞，2026-10-01 收口修复）。
 *       「C 端禁止访问 admin_* 表」由此从 Mapper 层纪律升级为组件扫描层的启动期事实。</li>
 *   <li>{@code @MapperScan} 显式列出各域包，<b>故意不含 {@code com.manzhan.domain.admin.mapper}</b>。
 *       与第 2 条互为双保险：即使未来有人把 admin 之外的新 service 误放进 admin 包，
 *       Mapper 白名单仍在兜底（ARCHITECTURE.md §11 风险 3）。</li>
 * </ol>
 *
 * <p>另注：C 端<b>不引入 Flyway</b>，数据库迁移由 {@code manzhan-api-admin} 独占执行。
 */
@SpringBootApplication
@ComponentScan(
        basePackages = {"com.manzhan.api.miniapp", "com.manzhan.domain"},
        excludeFilters = {
                @ComponentScan.Filter(
                        type = FilterType.REGEX,
                        pattern = "com\\.manzhan\\.domain\\.admin\\..*"),
                // UserAdminService 是管理端语义（后台封禁/实名稽核），但它物理上位于
                // domain/user 包 —— 上面的 admin 排除覆盖不到；而它依赖 AdminOperationLogMapper
                // （不在 C 端 @MapperScan 白名单内），不排除则启动期依赖注入失败。
                // MessageReportService（管理端举报处置语义）构造器依赖 UserAdminService，
                // 故须一并排除，否则链式失败（开工评估 §1.2 的静态检查只扫了 admin/service
                // 包，漏掉了这条跨包链，2026-10-01 实测补齐）。
                @ComponentScan.Filter(
                        type = FilterType.REGEX,
                        pattern = "com\\.manzhan\\.domain\\.user\\.service\\.UserAdminService"),
                @ComponentScan.Filter(
                        type = FilterType.REGEX,
                        pattern = "com\\.manzhan\\.domain\\.message\\.service\\.MessageReportService")
        })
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
