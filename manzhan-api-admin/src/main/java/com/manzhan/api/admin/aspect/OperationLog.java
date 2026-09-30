package com.manzhan.api.admin.aspect;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记需要写操作日志的接口（ADM-A05）。
 *
 * <p>契约要求「管理端**每个写接口**必留痕」，因此这是**强制**的：
 * 新增写接口时必须同时加上本注解，否则该操作在 {@code admin_operation_log} 中不可追溯。
 *
 * <p>用法：
 * <pre>{@code
 * @OperationLog(module = "活动管理", action = "上架活动", targetType = "event")
 * @PreAuthorize("@admAuth.has('adm:event:publish')")
 * public R<Void> publish(@PathVariable Long id) { ... }
 * }</pre>
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface OperationLog {

    /** 模块名（如「活动管理」），对应 {@code admin_operation_log.module}。 */
    String module();

    /** 动作名（如「上架活动」），对应 {@code admin_operation_log.action}。 */
    String action();

    /** 操作对象类型（如 {@code event}），对应 {@code admin_operation_log.target_type}。 */
    String targetType() default "";

    /** 是否记录请求参数（默认记录）；涉及敏感信息时置 false。 */
    boolean recordParams() default true;
}
