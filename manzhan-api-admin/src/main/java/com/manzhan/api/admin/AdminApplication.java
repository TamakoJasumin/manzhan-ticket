package com.manzhan.api.admin;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;

/**
 * 管理端服务（端口 8081）。
 *
 * <p>与 C 端启动类的唯一差异：{@code @MapperScan} <b>多包一个
 * {@code com.manzhan.domain.admin.mapper}</b>，即 admin_* 系列表只有管理端能访问。
 *
 * <p>本应用是<b>数据库迁移的唯一执行方</b>（见 application.yml 中的 spring.flyway 配置）：
 * 迁移脚本放在 manzhan-common 的 resources/db/migration，C 端不引入 Flyway 依赖，
 * 从物理上杜绝两个进程争抢 flyway_schema_history。
 *
 * <p><b>排除 {@code UserDetailsServiceAutoConfiguration}</b>：Spring Boot 默认会创建一个
 * 「内存用户」并在启动日志打印 {@code Using generated security password: ...}，
 * 那是给表单登录 / HTTP Basic 用的。本应用是**纯 JWT 无状态**鉴权
 * （formLogin 与 httpBasic 均已关闭），那个内存用户不但无用，还是**潜在后门** ——
 * 一旦将来有人误开 httpBasic，它就能直接登录。故显式排除。
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ComponentScan(basePackages = {"com.manzhan.api.admin", "com.manzhan.domain"})
@MapperScan(basePackages = {
        "com.manzhan.domain.user.mapper",
        "com.manzhan.domain.event.mapper",
        "com.manzhan.domain.order.mapper",
        "com.manzhan.domain.ticket.mapper",
        "com.manzhan.domain.signup.mapper",
        "com.manzhan.domain.message.mapper",
        "com.manzhan.domain.marketing.mapper",
        // 共享只读域（与 marketing 同范式）：C 端读 cms_config 的只读 Mapper
        "com.manzhan.domain.cms.mapper",
        // 仅管理端：RBAC、日志、字典
        "com.manzhan.domain.admin.mapper"
})
public class AdminApplication {

    public static void main(String[] args) {
        SpringApplication.run(AdminApplication.class, args);
    }
}
