/**
 * 留言 —— 领域包的 Mapper 接口所在包。
 *
 * <p>本包被两个入口应用共同扫描（C 端与管理端共享同一份领域实现）。
 *
 * <p>按业务域分包是为将来拆分微服务预留切割线（ARCHITECTURE.md §10）：
 * 届时的动作是「移包 + 加注解」，而非重写业务代码。
 *
 * <p>本检查点尚未实现任何 Mapper，包先行是为了让工程结构与架构设计对齐。
 */
package com.manzhan.domain.message.mapper;
