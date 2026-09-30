/**
 * 报表与看板 —— 跨域只读聚合的领域包。
 *
 * <p><b>为什么单独一个包</b>：项目原有 8 个域包（admin / event / order / user /
 * signup / message / marketing / ticket）都是「一域一业务实体」的划分方式，
 * 而报表（RPT）与看板（DASH）本质是<b>跨域只读聚合</b>——它们要同时读
 * order、ticket、verify_record、signup_record、refund_apply、event_session 等多张表，
 * 却不属于其中任何一个域。硬塞进 {@code admin} 域（那里放的是 RBAC、日志、字典等
 * 系统管理实体）会让「系统管理」与「数据分析」两种关注点混在一起，
 * 也会让报表服务误以为可以依赖 admin_* 表。故单独建包，两者各归其位。
 *
 * <p><b>包内约定</b>：
 * <ul>
 *   <li><b>不持有实体（entity）与 Mapper</b>：本包只依赖其它域的 Mapper 做查询，
 *       不映射自己的表；因此不参与任何 Flyway 迁移，也不需要加入 @MapperScan。</li>
 *   <li><b>只读</b>：所有服务方法均不得写表。写入一侧（导出任务、
 *       admin_operation_log）分别由 {@code ExportTaskService} 与 AOP 切面负责。</li>
 *   <li><b>只做查询与视图对象装配</b>：{@code model} 下的是 VO（值对象，
 *       record 实现），不是实体，不能被 Mapper 直接映射。</li>
 * </ul>
 *
 * <p><b>扫描</b>：{@code manzhan-api-admin} 的 {@code @ComponentScan} 覆盖
 * {@code com.manzhan.domain} 全包，本包的 {@code @Service} 会被自动注册；
 * 由于没有 Mapper，不需要改动 {@code @MapperScan} 配置。
 *
 * <p><b>依赖方向</b>：本包允许依赖任何业务域（单向），但业务域不得反向依赖本包；
 * 与全部领域层一样，<b>禁止</b>引入 {@code org.springframework.web.*} 与
 * {@code org.springframework.security.*}。
 */
package com.manzhan.domain.report;
