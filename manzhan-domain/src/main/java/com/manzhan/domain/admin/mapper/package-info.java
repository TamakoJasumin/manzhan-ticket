/**
 * RBAC、日志、字典 —— 领域包的 Mapper 接口所在包。
 *
 * <p>本包<b>仅被 manzhan-api-admin 扫描</b>：C 端启动类的 @MapperScan 刻意不含本包，因此「C 端禁止访问 admin_* 表」是启动期事实而非口头纪律（ARCHITECTURE.md §11 风险 3）。
 *
 * <p>按业务域分包是为将来拆分微服务预留切割线（ARCHITECTURE.md §10）：
 * 届时的动作是「移包 + 加注解」，而非重写业务代码。
 *
 * <p>本检查点尚未实现任何 Mapper，包先行是为了让工程结构与架构设计对齐。
 */
package com.manzhan.domain.admin.mapper;
