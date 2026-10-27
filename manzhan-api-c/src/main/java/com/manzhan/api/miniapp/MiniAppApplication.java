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
 *
 * <p><b>2026-10-09（解除 B2）新增白名单项</b>：{@code com.manzhan.domain.cms.mapper}。
 * 起因是 C 端需要读 {@code cms_config}（客服配置 / 协议文案，API-C-114/115），
 * 而该表原本只被 {@code domain.admin} 下的实体与 Mapper 覆盖 ——
 * 于是「表是共享的、但访问入口只在被排除的包里」，这正是 B2 长期无解的真正原因。
 * 解法是新建<b>共享域包</b> {@code domain.cms}（只读投影 + 只读 Mapper），
 * 与既有 {@code domain.marketing} 同范式：<b>共享能力放共享包，而不是给 admin 包开例外</b>。
 * 注意 {@code cms_config} <b>不带 {@code admin_} 前缀</b>，故第 2/3 条的
 * 「C 端禁止访问 {@code admin_*} 表」纪律<b>未被削弱</b>。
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
                        pattern = "com\\.manzhan\\.domain\\.message\\.service\\.MessageReportService"),
                // 2026-10-27 V2 现场事件工单：纯管理端域（C 端没有现场工单场景）。
                // 与 AdminApplication 的 @MapperScan 白名单互为双保险：这里排除组件扫描，
                // 那边独占 Mapper —— 只做一边会让 FieldEventService 在 C 端启动时
                // 因注入不到 Mapper 而失败（这也正是 domain.admin 的既有教训）。
                @ComponentScan.Filter(
                        type = FilterType.REGEX,
                        pattern = "com\\.manzhan\\.domain\\.field\\..*")
        })
@MapperScan(basePackages = {
        "com.manzhan.domain.user.mapper",
        "com.manzhan.domain.event.mapper",
        "com.manzhan.domain.order.mapper",
        "com.manzhan.domain.ticket.mapper",
        "com.manzhan.domain.signup.mapper",
        "com.manzhan.domain.message.mapper",
        "com.manzhan.domain.marketing.mapper",
        // 2026-10-09 解除 B2：C 端读 cms_config（客服配置 / 协议文案）
        "com.manzhan.domain.cms.mapper",
        // 2026-10-13 V2 志愿者档案：C 端档案页 / 申证 / 签到记出勤（BR-VOL-001~006）
        "com.manzhan.domain.volunteer.mapper",
        // 2026-10-12 文件对象台账：C 端上传入口（POST /api/files/upload）要登记 file_object，
        // 否则 C 端上传的文件不进 GC 候选，孤儿文件回收形同虚设。
        // 表名 file_object **不带 admin_ 前缀**，故不削弱「C 端禁访 admin_* 表」纪律。
        "com.manzhan.domain.storage.mapper"
})
public class MiniAppApplication {

    public static void main(String[] args) {
        SpringApplication.run(MiniAppApplication.class, args);
    }
}
