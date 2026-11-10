# 漫展票务项目 接口契约（API-CONTRACTS · 管理端 + C 端）

> 📌 **合并说明（2026-10-15）**：本文由原 `API-CONTRACT-ADMIN.md`（管理端契约）与
> `API-CONTRACT-MINIAPP.md`（C 端契约）合并而成。两部分正文逐字保留，章节编号沿用原文档；
> 引用时请区分「第一篇 · 管理端」/「第二篇 · C 端」。两篇开头的「现状速查」差异表均保留。

---

# 第一篇 · 管理端接口契约（原 API-CONTRACT-ADMIN）


> 🔴 **本文是「契约基线」，不是现状报告。** 字段名一律取自 `ARCHITECTURE.md（数据模型篇）`，校验口径引用 `BUSINESS-RULES.md`。
> **现状（2026-10-14 复核，`942bfe5` 后）**：契约 **149** 条中 **147 条有实现**，P0 硬缺口 **2 条**（RPT-03/04 对账报表，阻塞于支付数据源；REF-05 退款重试已于 2026-10-14 解决）。
> **2026-10-20 补登记后**：契约 **154** 条中 **152 条有实现**（新增 5 条见下方 ④，安卓值班台 P0）。
> → 实测数据见 [`ROADMAP-AND-STATUS.md §四`](ROADMAP-AND-STATUS.md)（文首含 2026-10-14 复核块）
> **2026-11-11 复测**：`/v3/api-docs` 实测 C 端 **61** 路径 / 管理端 **177** 路径（均为 200）；下方 149/154 条契约与完成度百分比均为 2026-10 历史快照，引用前以本行与 `ROADMAP-AND-STATUS.md` 文首速查框为准。
>
> **本文与现状的已知差异（2026-10-14 复核）**：
>
> **① 文档有、代码无（3 条）**
>
> | 编号 | 方法 | 路径（省略 `/api/admin`） | 优先级 | 源码核实 |
> |---|---|---|---|---|
> | `API-REF-05` | POST | `/refund/{id}/retry` | ✅ **2026-10-14 已解决** | `RefundExecuteService` 落地（APPROVED→REFUNDING→REFUNDED/FAILED，Redisson 锁在事务外，终审 afterCommit 触发）；管理端 UI 入口见 `ROADMAP-AND-STATUS.md §二` |
> | `API-RPT-03` | GET | `/report/reconcile` | 🔴 **P0** | `ReportController` 仅 6 个映射，确无。⚠️ **不可与 `/order/reconcile`（`API-ORD-05`）混为一谈** |
> | `API-RPT-04` | POST | `/report/reconcile/trigger` | 🔴 **P0** | 同上，确无（管理端亦无对应 UI） |
> | `API-SYS-22` | DELETE | `/system/dicts/items/{id}` | ✅ **2026-10-12 已订正** | 原写 `/{id}/items`，代码实为 `/items/{id}`（`SystemDictController:129`）；§4 与 §5 均已按代码统一，功能本就正常 |
>
> 📌 **2 条 P0 缺口（RPT-03/04）同源于对账数据源未就绪**；REF-05 原同源于支付未接入，已于 2026-10-14 随 SDK 接入解决。
>
> **② 代码有、文档未登记（5 条）—— ✅ 2026-10-12 全部补登记完成**
> | 方法 | 路径 | 登记结果 |
> |---|---|---|
> | PUT | `/auth/profile` | ✅ `API-AUTH-09`（§4.1） |
> | GET | `/common/download/{month}/{name}` | ✅ `API-COM-04`（§4.15） |
> | GET | `/common/file/{*objectKey}` | ✅ `API-COM-05`（§4.15） |
> | POST | `/pass/scan` | ✅ `API-PASS-01`，并**新增 `/pass/**` 分组**（§4.16） |
> | GET | `/system/admins/{id}` | ✅ `API-SYS-23`（§4.2） |
>
> 📌 本次**只改文档、未改代码** —— 这 5 条端点在源码里本就存在，属契约欠登记；
> 若反过来「按契约补实现」会是重复开发。合计口径 144 → **149**，P1 51 → **56**。
>
> **③ 管理端前端未接入（19 条，扣除 5 条有合理替代 → 真实缺口 14 条）**
> P0 级 2 条：`API-REF-05`（退款重试无入口）、`API-RPT-04`（手动对账无 UI）。
> 注意：前端**零个 UI 壳子页面** —— 这些是**入口连 UI 都没有**，属需求未开工。
>
> **④ 安卓值班台 P0：新增端点 5 条（2026-10-20 补登记，代码已实现）**
>
> 需求来源：`MOBILE-APP-MVP.md`（单一事实源）§8。**本批是「代码先落地、契约后补登记」**，
> 与 ② 同性质 —— 补登记不涉及任何代码改动。**合计口径 149 → 154**（有实现 147 → **152**）。
>
> | 编号 | 方法 | 路径（省略 `/api/admin`） | 权限 | 落点 |
> |---|---|---|---|---|
> | `API-DASH-07` | GET | `/dashboard/mobile` | 仅登录（**块级逐块裁剪**） | §4.14 / §5.13 |
> | `API-AUTH-10` | GET | `/auth/sessions` | 仅登录（操作自己） | §4.1 / §5.1 |
> | `API-AUTH-11` | DELETE | `/auth/sessions/{sid}` | 仅登录（操作自己） | §4.1 / §5.1 |
> | `API-AUTH-12` | DELETE | `/auth/sessions` | 仅登录（操作自己） | §4.1 / §5.1 |
> | `API-APP-01` | GET | `/app/version` | **放行**（登录前） | §4.20 / §5.15 |
>
> 🔴 **编号冲突订正（不改需求文档，仅在此登记事实）**：`MOBILE-APP-MVP.md` §8.2 把在线设备三接口
> 称作 `AUTH-08` / `AUTH-09`，但这两个编号**在本契约里已被占用**
> （`API-AUTH-08` = `POST /auth/refresh`、`API-AUTH-09` = `PUT /auth/profile`），
> 且 §4.1 的既有约定是「空号不复用、从 08 之后顺延」。故实际登记为 **`AUTH-10` / `AUTH-11` / `AUTH-12`**。
> 前端按本节与 §5.1 的编号引用，勿按需求文档的 AUTH-08/09。
>
> **`POST /user/menu` 的判定（2026-10-12 实测结论）**：**后端未实现，且前端默认不会调用**
> —— 故<b>不补契约、不删前端调用</b>，理由如下：
> - 后端：`grep -rn "user/menu" manzhan-api-admin/src/main/java` **0 命中**，端点确实不存在；
> - 前端：`manzhan-admin-web/src/api/user.ts:33` 的 `getMenuList()` 只被
>   `store/modules/app/index.ts#fetchServerMenuConfig` 使用，而该函数仅在 Arco Design Pro
>   自带的「**服务端菜单模式**」开关 `menuFromServer = true` 时才触发；本项目默认 `false`，
>   菜单走本地路由（`menuFromServer=false`），因此运行时不会真的发这个请求；
> - 处置：保留前端代码（它是模板的完整功能分支，删掉会破坏开关语义），
>   在此登记为「**前端预留、后端未实现**」，避免后来者误以为可用。
>   若将来要启用服务端菜单，需后端新增 `POST /api/admin/user/menu` 返回
>   `RouteRecordNormalized[]`，属独立需求，不在本轮范围。
>
> **④ 统计口径**：`@PatchMapping` 全项目 **0 命中** —— 确认是否真不需要部分更新语义。
>
> ---
>
> 版本：v1.0 ｜ 撰写日期：2026-09-28 ｜ 项目代号：`manzhan_ticket`
> 对应服务：`manzhan-api-admin`（端口 **8081**）｜ 接口前缀 **`/api/admin/**`** ｜ 部署入口 `https://admin.<域名>/api/admin/**`
> 文档定位：管理端**字段级、可直接编码**的接口契约。字段名一律取自 `ARCHITECTURE.md（数据模型篇）`，校验口径引用 `BUSINESS-RULES.md` 规则编号。

---

## 1. 文档信息

| 项 | 内容 |
|---|---|
| 文档名称 | 漫展票务项目 管理端接口契约文档 |
| 版本 | **v1.0** |
| 撰写日期 | 2026-09-28 |
| 文档语言 | 中文 |
| 上游文档 | `docs/PRD.md（管理端篇）`（管理端需求 v1.0，编号 ADM-A ~ ADM-M）、`docs/PRD.md`（C 端 PRD v1.1）、`docs/ARCHITECTURE.md`（架构 v1.0）、`docs/ARCHITECTURE.md（数据模型篇）`（数据模型 v1.0，33 张表）、`docs/BUSINESS-RULES.md`（业务规则 v1.0，7 个状态机 + 127 条业务规则 + 56 条校验规则） |
| 下游产物 | `manzhan-api-admin` 的 Controller / DTO / Knife4j 注解、前端 Axios 请求层、接口自动化测试用例 |
| 适用范围 | **仅管理端**（`/api/admin/**`）。C 端契约见 `API-CONTRACT-C.md` |
| 技术栈 | Java 21 + Spring Boot 3.5 + MyBatis-Plus + MySQL 8 + Redis + Spring Security + JWT + Knife4j |
| 架构口径 | 管理端与 C 端**共享单库 `manzhan_ticket`**；管理端读 C 端业务数据（订单/票券/报名/用户）**直接复用 `manzhan-domain` 共享领域层读库，不走 RPC**（`ARCHITECTURE.md` 第 6 章） |

### 1.1 本期硬约束（不可违反，取自产品决策）

| # | 约束 | 在契约中的体现 |
|---|---|---|
| 1 | 单体主办方自营，**无多租户** | 无 `tenant_id` 参数、无租户切换接口、`admin_role.data_scope` 固定 `ALL` |
| 2 | **退款仅人工审批** | 提供 `初审 → 复核 → 执行退款 → 失败重试` 全链路接口；**不提供**自助退票接口 |
| 3 | 通行证为**身份类资格凭证**（七值：`COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` / `STAFF` / `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS`），其中 `COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` 需 C 端申请并资质审核、其余五类（`STAFF` / `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS`）由主办方直接发放；全部类型**免门票**；**通行证不可转让**（用户裁决），因此契约中**不提供任何通行证转让管理接口**（转让功能仅属票券，归 C 端） | 核销支持按码路由 `verifyTicket` / `verifyPass`；`pass.status` 为独立三值 `UNUSED` / `EXPIRED` / `VOIDED`（核验不改状态，`USED` 已于 2026-09-29 删除） |
| 4 | **多次入场是 VIP 票种特权**（`ticket_type.entry_limit`） | 核销响应返回 `used_count` / `entry_limit` / 剩余可入场次数 |
| 5 | 留言板**禁交易内容** | 留言审核 + 敏感词库 + 举报处理接口 |
| 6 | **本期不做积分** | 契约中**无任何积分接口**（ADM-K05 不实现，见第 6 章说明） |
| 7 | 本期不做黑卡会员 | 无会员等级接口 |
| 8 | 全新自建、无线下票务/ERP、不做实体票认证 | 无实体票认证接口 |
| 9 | 核销**不做离线降级**；管理员登录仅**账号 + 密码 + 图形验证码** | 核销接口无离线队列；登录无短信/企微双因素 |
| 10 | 独立「核销员」角色，**无撤销核销权限** | `adm:verify:revoke` 仅超管/运营持有，见第 7 章矩阵 |

### 1.2 与 C 端的边界（一图说明）

| 关注点 | C 端 `manzhan-api-c` | 管理端 `manzhan-api-admin`（本文档） |
|---|---|---|
| 鉴权主体 | `user` 表（openid） | **`admin_user` 表（账号密码）** |
| JWT Claims | `userId` / `openid` | **`adminId` / `roles` / `perms`** |
| 签名密钥 | `jwt.c.secret` | **`jwt.admin.secret`（必须与 C 端不同）** |
| 拦截范围 | `/api/**` | **`/api/admin/**`**（仅 `/auth/captcha`、`/auth/login` 放行） |
| 数据写入 | 下单/支付/出票/报名提交/留言发布 | 活动场次票种库存/退款审批/核销/审核/补发作废 |
| 支付回调 | `/api/pay/notify`（C 端） | **无**（管理端只读 `payment_record`，BR-PAY-011） |

---

## 2. 通用约定

### 2.1 基础约定

| 项 | 约定 |
|---|---|
| BaseURL | 生产 `https://admin.<域名>`；开发 `http://127.0.0.1:8081` |
| 接口前缀 | 全部为 **`/api/admin/**`**（下文路径均省略该前缀，如 `POST /auth/login` 实为 `POST /api/admin/auth/login`） |
| Content-Type | `application/json;charset=UTF-8`（文件上传为 `multipart/form-data`） |
| 时间格式 | 请求/响应统一 `yyyy-MM-dd HH:mm:ss`，时区 **`Asia/Shanghai`（UTC+8）**（BR 7.6）；纯日期用 `yyyy-MM-dd` |
| **金额单位** | **一律为整数「分」（`BIGINT`）**，字段名以 `_amount` 结尾；前端展示时 `/100` 保留 2 位小数。**禁止浮点参与金额运算** |
| 金额字段 | `total_amount` / `discount_amount` / `pay_amount` / `paid_amount` / `refunded_amount` / `apply_amount` / `actual_amount` / `price` / `original_price` 全部为「分」 |
| 主键类型 | `BIGINT` 雪花 ID；路径参数中的 `{id}` 均为该主键 |
| 业务展示号 | `order_no` / `ticket_no` / `refund_no` / `signup_no` / `pass_no` / `user_no`（`VARCHAR(32)`），列表与详情**同时返回 id 与展示号** |
| 布尔字段 | `TINYINT(1)`：`0` 否 / `1` 是（如 `refund_rollback_stock` / `checked_in` / `is_super`） |
| 枚举字段 | `VARCHAR` 字符串枚举名（如 `PAID`），取值见 `ARCHITECTURE.md（数据模型篇）` 第 6 章与本文档**附录 A** |
| 空值 | `null` 允许出现在响应中；前端需做空态处理（ADM 10.4：空数据显示空态，不显示 0 值假数据） |
| 字符编码 | 全链路 `UTF-8`，支持 emoji（昵称/留言） |

### 2.2 统一响应体

**成功**：

```json
{
  "code": 0,
  "message": "success",
  "data": { },
  "traceId": "2f1a9c4e7b8d4f10"
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `code` | int | **`0` = 成功**；非 0 = 业务错误码（见第 3 章） |
| `message` | string | 面向用户的提示文案；成功时为 `success` |
| `data` | object/array/null | 业务数据；无返回体时为 `null` |
| `traceId` | string | 链路追踪 ID（同时写入响应头 `X-Trace-Id`），排障用 |

**失败**：

```json
{
  "code": 40501,
  "message": "该票券已于 2026-08-15 10:23:41 核销",
  "data": null,
  "traceId": "8c3e1f90a2b74561"
}
```

> **HTTP 状态码策略**：与 `BUSINESS-RULES.md` 第 5 章一致——参数/格式类错误返回 `400`；未登录 `401`；越权 `403`；服务端异常 `500`；**其余业务失败统一返回 HTTP `200` + 非 0 业务码**（便于前端统一拦截器处理）。

### 2.3 管理端独立鉴权体系（重点）

| 项 | 约定 |
|---|---|
| 主体表 | **`admin_user`**（与 C 端 `user` **物理分离**，无外键关联） |
| 登录方式 | 账号 + 密码（**BCrypt** 加盐校验）+ 图形验证码 |
| JWT Claims | `adminId`（Long）、`roles`（角色编码数组，如 `["FINANCE"]`）、`perms`（权限标识数组，如 `["adm:refund:final-review"]`）、`isSuper`（Boolean）、`exp` |
| 签名密钥 | **`jwt.admin.secret`**，与 C 端 `jwt.c.secret` **必须不同**（否则令牌可跨端复用，属严重安全缺陷） |
| 令牌传递 | 请求头 **`Authorization: Bearer {token}`** |
| 令牌存储 | Redis `admin:token:{adminId}`（支持「停用账号 / 重置密码 / 主动登出」时立即失效在线令牌，ADM-A02） |
| 会话超时 | 无操作 **2 小时**自动失效（`admin.session_timeout_hours`，可配） |
| 拦截范围 | `/api/admin/**`；白名单仅 `/auth/captcha`、`/auth/login` |
| 失败响应 | **401 = 未登录 / 令牌失效**；**403 = 已登录但越权**（403 不计入登录失败） |
| 图形验证码 | Redis `admin:captcha:{uuid}`，有效期 `admin.captcha_ttl_minutes`（默认 5 分钟），**一次性有效**（校验后立即删除） |
| 登录失败锁定 | 连续失败 **5 次**锁定 **15 分钟**，锁 key `admin:login:fail:{account}`（`admin.login_fail_lock`，可配）；锁定期间账号 `status=LOCKED` |

> **硬性要求**：管理端 JWT 调 C 端接口必须失败，反之亦然；`admin_*` 表只允许 `manzhan-api-admin` 写入，C 端服务**禁止**出现 `admin_*` 的 Mapper 调用。

### 2.4 权限校验约定（RBAC）

**三层权限模型**（ADM 3.1）：

| 粒度 | 承载 | 实现 |
|---|---|---|
| 菜单级 | 左栏菜单与路由可见性 | `admin_menu`（`menu_type = DIR/MENU`）+ `@PreAuthorize` |
| 按钮级 | 页面内操作按钮 | `admin_menu`（`menu_type = BUTTON`，`perm_code`）+ 后端 `@PreAuthorize("hasAuthority('...')")` |
| 数据级 | 可见数据范围 | 本期固定全量（`admin_role.data_scope = ALL`，单体主办方） |

**权限标识命名规范**：**`adm:{模块}:{动作}`**，全局唯一（`admin_menu.perm_code` 唯一约束 `uk_admin_menu_perm`）。

- 模块取小写英文：`auth` / `system` / `event` / `tickettype` / `order` / `refund` / `verify` / `signup` / `message` / `user` / `marketing` / `report` / `cms` / `dashboard`
- 动作取小写英文动词：`view` / `create` / `update` / `delete` / `publish` / `audit` / `export` / `stock` / `revoke` / ...
- 多级子资源用冒号追加：如 `adm:user:realname:reveal`、`adm:signup:material:download`
- 后端写法：`@PreAuthorize("hasAuthority('adm:order:close')")`；多权限用 `hasAnyAuthority(...)`
- **超级管理员**（`admin_user.is_super = 1`）在鉴权链中**直接放行全部**（不查 `perms`），但**仍需写操作日志**

**越权响应**：后端返回 **HTTP 403 + `code = 40021`**，文案「无操作权限」；前端同时隐藏入口并跳转 `/403`。

### 2.5 分页约定

**请求参数**（Query）：

| 参数 | 类型 | 必填 | 默认 | 说明 |
|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | 页码，从 1 开始 |
| `pageSize` | int | 否 | **20** | 每页条数，**最大 100**（超出按 100 处理并返回参数提示） |

排序统一按 `created_at DESC, id DESC`（`ARCHITECTURE.md（数据模型篇）` 第 2 章分页约定）。

**响应结构**（`data` 内）：

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "list": [],
    "total": 137,
    "pageNum": 1,
    "pageSize": 20
  },
  "traceId": "a1b2c3d4e5f60718"
}
```

### 2.6 操作审计约定（管理端特有，ADM-A05）

**所有写接口（POST / PUT / DELETE / PATCH）必须记录 `admin_operation_log`**，字段口径：

| 日志字段 | 来源与规范 |
|---|---|
| `admin_user_id` / `admin_username` | 从 JWT `adminId` 解析，写库时冗余账号快照 |
| `module` | 中文模块名，如 `订单管理`、`退款审批`、`核销管理`、`活动管理` |
| `action` | 中文动作名，如 `关闭订单`、`初审通过`、`撤销核销`、`调整库存`、`票券作废`；**「票券作废」动作的 `after_value` 必须记录目标状态 `status = VOIDED`**（见附录 D） |
| `perm_code` | 本次命中的权限标识，如 `adm:order:close` |
| `request_method` / `request_url` | HTTP 方法与地址 |
| `request_params` | JSON 字符串；**敏感字段（身份证、手机号、密码）必须脱敏后落库** |
| `before_value` / `after_value` | **修改前后值 JSON**，规范见**附录 D** |
| `target_type` / `target_id` | 操作对象类型（`order`/`ticket`/`refund_apply`…）与主键 |
| `result` | `SUCCESS` / `FAIL`（枚举 `admin_operation_log.result`） |
| `error_msg` | 失败异常摘要（≤1000 字符） |
| `ip` / `user_agent` | 由网关透传（`X-Forwarded-For` / `X-Real-IP`）；**服务端不信任客户端传入的 IP** |
| `duration` | 接口耗时（毫秒） |
| `operate_time` | 业务操作时间（归档分区键） |

> 实现方式：统一 `@OperationLog(module="...", action="...")` 注解 + AOP 切面；**日志仅追加，不可删除**（每月 1 日归档 6 个月前冷数据，`admin-log-archive` 任务，归属 `manzhan-api-admin`）。

### 2.7 导出接口约定（ADM-E05 / H06 / M06，管理端特有）

| 项 | 约定 |
|---|---|
| 导出方式 | **异步任务**：接口同步返回 `taskId`，任务完成后站内消息 + 列表可下载 |
| 大小阈值 | 预估行数 > `report.async_export_threshold`（默认 **10000 行**）走异步；低于阈值也走统一异步通道（保证实现一致） |
| 导出文件 | **必须带操作人水印**：`账号 + 导出时间`（如 `finance01 2026-09-28 14:05`），以页眉/页脚/单元格水印形式写入 |
| 限流 | **同一账号并发导出 ≤ 1**（`adm:report:export`）；超过阈值返回 `code = 40040` |
| 权限 | 只读观察者**禁止导出**（无 `adm:*:export` 权限）→ 403 `40022` |
| 审计 | 每次导出写 `admin_operation_log`（`action = 导出xxx`，记录筛选条件与行数） |
| 下载 | 下载链接为 **OSS 签名 URL**（有效期 ≤ 30 分钟），禁止裸链公开 |
| 任务查询 | `GET /report/export-tasks/{taskId}` 查询任务状态与下载地址 |

### 2.8 敏感数据约定（ADM-J03 / J06，管理端特有）

| 数据 | 列表展示 | 详情展示 | 明文查看 |
|---|---|---|---|
| 姓名 | 脱敏 `张*`（`real_name_mask`） | 脱敏 | **二次授权**后可看 |
| 证件号 | 脱敏 `110***********1234`（`id_card_mask`） | 脱敏 | **二次授权**后可看 |
| 手机号 | 脱敏 `138****8888`（`phone_mask`） | 脱敏 | 按需（本期默认不可看） |

**二次授权流程**（`POST /user/{id}/realname/reveal`）：

1. 前端弹出二次确认，要求**重新输入当前管理员登录密码**；
2. 后端校验密码（BCrypt）+ 校验当前账号**有 `adm:user:realname:reveal` 权限**（**仅超级管理员 / 财务**持有；运营、审核员、核销员、只读观察者**永久不可见**，BR-RN-011）；
3. 校验通过 → 解密返回明文，**单次授权仅当次有效**（不缓存、不写 JWT）；
4. **必写实名访问审计**（操作人、时间、IP、查看对象），ADM-J06；审计记录**不可篡改/删除**。

> 明文查看失败（无权限 / 密码错 / 未二次授权）一律 **403 + `code = 40121`**，文案「无实名信息查看权限」。

### 2.9 幂等与并发通用约定

| 场景 | 约定 |
|---|---|
| 幂等键 | 写接口支持可选请求头 `X-Idempotency-Key`；服务端缓存 5 分钟，重复键直接返回首次结果。**敏感写操作**（退款执行、核销、库存调整）**强制幂等** |
| 分布式锁 | 管理端独占 key 前缀 `admin:`（`admin:token:*`、`admin:captcha:*`、`admin:login:fail:*`）；跨端共享业务数据用 `biz:`（经 `manzhan-domain` 工具类读写，禁止在 Controller 裸写） |
| 乐观锁 | `ticket_type` / `order` / `ticket` / `refund_apply` 带 `version`（`@Version`）；前端编辑提交需回传 `version`，冲突返回 `code = 40305` |
| 并发写唯一入口 | `ticket_type` 库存字段**只能由 `StockService` 修改**，禁止直接 SQL UPDATE（BR-STK-008）；退款走 `RefundService`；核销走 `VerifyService`；订单状态走 `OrderStateMachine` |

### 2.10 请求头约定

| 请求头 | 必填 | 说明 |
|---|---|---|
| `Authorization` | 除放行接口外必填 | `Bearer {jwt}` |
| `X-Request-Id` | 否 | 客户端链路 ID；服务端无则自生成 |
| `X-Idempotency-Key` | 否（敏感写强制） | 幂等键，见 2.9 |
| `X-Real-IP` / `X-Forwarded-For` | 由 Nginx 注入 | 审计用；服务端以此为 `ip` |

---

## 3. 统一错误码总表

> 编码沿用 `BUSINESS-RULES.md` 第 5 章分段；`code = 0` 表示成功。
> **HTTP 状态码区分**：`401` = 未登录/令牌失效；`403` = 已登录越权；`400` = 参数错误；`200` = 业务失败（带业务码）。
> 文案中的 `{n}` / `{time}` / `{状态}` 为运行时填充占位。

### 3.1 通用 / 鉴权与权限（400xx、401xx 部分）

| 错误码 | HTTP | 提示文案 | 触发条件 |
|---|---|---|---|
| `0` | 200 | `success` | 成功 |
| `40001` | **401** | 登录已过期，请重新登录 | JWT 缺失/过期/签名错误/已被强制失效（BR-VAL-001） |
| `40002` | 400 | 参数不合法 | 请求参数非空/类型/长度校验失败（BR-VAL-002） |
| `40003` | **403** | 无权访问该资源 | 资源归属校验失败（管理端本期多为全量，预留）（BR-VAL-003） |
| `40011` | 400 | 验证码错误或已过期 | 图形验证码不匹配或超时（BR-VAL-051） |
| `40012` | 400 | 账号或密码错误 | 账号不存在或 BCrypt 校验失败（BR-VAL-051） |
| `40013` | 423 | 账号已锁定，请 {n} 分钟后重试 | 连续登录失败 5 次锁定 15 分钟（BR-VAL-052） |
| `40014` | 403 | 账号已停用，请联系管理员 | `admin_user.status = DISABLED` |
| `40015` | 400 | 账号已被多人登录或会话失效，请重新登录 | Redis `admin:token:{adminId}` 与请求令牌不一致 |
| `40021` | **403** | 无操作权限 | `@PreAuthorize` 权限不足（BR-VAL-053） |
| `40022` | **403** | 只读账号无导出权限 | 只读观察者调导出接口（BR-VAL-056） |
| `40030` | 400 | 文件上传失败，请重试 | OSS 上传异常 / 大小超限 / 格式不支持 |
| `40031` | 400 | 文件大小不得超过 {n}MB | 上传文件超限（BR-SIG-005） |
| `40032` | 400 | 仅支持 {格式} 格式 | 上传格式不在白名单（BR-SIG-005） |
| `40040` | 429 | 导出任务进行中，请稍后重试 | 同一账号并发导出超过限流阈值（ADM-M06） |
| `40050` | 404 | 数据不存在或已被删除 | 按 id 查询不到记录（逻辑删除后） |
| `40075` | 400 | 会话不存在或已失效 | 设备会话管理的**目标 sid** 非法/查不到（`API-AUTH-11`）。⚠️ 与 `40015` 分工不同：`40015` 表示**请求令牌本身**所指会话已被吊销（客户端应回登录页），`40075` 只针对「要踢的那台设备」，此时调用者自己的登录态是好的 |
| `40076` | 400 | 当前客户端版本过低，请升级后使用 | 客户端上报 `X-App-Version-Code` 且低于 `manzhan.app.android.min-supported-version-code`（`API-APP-01` 的服务端兜底） |
| `40121` | **403** | 无实名信息查看权限 | 实名明文查看未二次授权/无权限（BR-VAL-054、BR-RN-011） |
| `40122` | 400 | 二次授权密码错误 | 明文查看时二次输入的管理员密码校验失败 |
| `50000` | 500 | 系统繁忙，请稍后重试 | 未捕获异常 |
| `50001` | 500 | 数据并发冲突，请刷新后重试 | 乐观锁冲突（`version` 不匹配） |

### 3.2 活动 / 场次 / 票种（410xx）

| 错误码 | HTTP | 提示文案 | 触发条件 |
|---|---|---|---|
| `41011` | 200 | 未配置场次或票种，无法上架 | 活动无 ≥1 场次或 ≥1 票种时上架（BR-VAL-046、ADM-C02） |
| `41012` | 200 | 开售时间必须早于停售时间 | 票种 `sale_start_time >= sale_end_time`（BR-VAL-047） |
| `41013` | 200 | 票价必须大于 0 | `price <= 0`（BR-VAL-047） |
| `41014` | 200 | 同一活动下该日期与名称的场次已存在 | `uk_event_session_date` 冲突（ADM-C04） |
| `41015` | 200 | 该场次已产生订单，不可删除，仅可停用 | 场次存在关联订单（ADM-C04） |
| `41016` | 200 | 该活动已产生订单或票种，不可删除，仅可下架 | 活动删除前置校验（ADM-C01） |
| `41017` | 200 | 活动内票种名称已存在 | `uk_ticket_type_name` 冲突（ADM-D01） |
| `41018` | 200 | 活动标题、开始时间、结束时间、地点为必填项 | 活动必填字段缺失（ADM-C01） |
| `41019` | 200 | 该票种已售出，不可删除，仅可停用 | 票种存在已出票（ADM-D01） |
| `41020` | 200 | 当前活动状态不允许该操作 | 状态机非法流转（BR 3.5.2） |
| `41021` | 200 | 活动结束时间必须晚于开始时间 | 活动时间非法 |
| `41022` | 200 | 该票种已绑定该场次 | 场次绑定重复（ADM-D05） |
| `41023` | 200 | 批量操作部分失败，请查看明细 | 批量接口部分行失败（`data.failList` 非空） |
| `41024` | 200 | 活动当前状态不可提交审核 | 非 `DRAFT` 状态提交审核（BR 3.5.2） |
| `41025` | 200 | 驳回活动必须填写原因 | 活动审核驳回未填原因（ADM-C07） |

### 3.3 库存（403xx）

| 错误码 | HTTP | 提示文案 | 触发条件 |
|---|---|---|---|
| `40301` | 200 | 当前票种库存不足，请选择其他票种 | 下单/加购可售库存不足（BR-VAL-009） |
| `40303` | 200 | 调整后总库存不得小于已售数量（当前已售 {n}） | 库存调整后 `total_stock < sold_stock`（BR-VAL-048、BR-STK-006） |
| `40304` | 400 | 请填写库存调整原因 | 库存调整未填 `reason`（BR-VAL-049） |
| `40305` | 200 | 库存已变更，请刷新后重试 | 库存操作乐观锁冲突（`version`） |
| `40306` | 200 | 可售库存不得为负 | 调整导致 `available_stock < 0`（BR-STK-007） |

### 3.4 订单 / 退款（402xx、406xx）

| 错误码 | HTTP | 提示文案 | 触发条件 |
|---|---|---|---|
| `40201` | 200 | 订单已关闭，无法支付 | 对 `CLOSED` 订单支付（BR 3.1.3） |
| `40202` | 200 | 该订单已完成支付 | 重复支付（幂等返回）（BR 3.1.3） |
| `40203` | 200 | 已支付订单不可直接关闭，请走退款流程 | 管理端关闭非 `PENDING_PAY` 订单（BR 3.1.3、ADM-E03） |
| `40204` | 200 | 该订单已完成退款 | `REFUNDED` 订单再次发起退款（BR 3.1.3） |
| `40205` | 500 | 订单状态非法流转 | 状态机回退等非法流转（BR 3.1.3） |
| `40221` | 400 | 请填写{关单}原因 | 管理端关单未填原因（BR-VAL-050） |
| `40222` | 403 | 初审与复核不可为同一人 | 同一账号既初审又复核（BR-REF-007b / BR-VAL-032；`OrderErrorCode.REFUND_SAME_APPROVER`，2026-11-11 实测） |
| `40601` | 200 | 已超过退票截止时间（活动开始前 {n} 小时），无法申请退票 | 超 `refund.deadline_hours`（BR-REF-005） |
| `40602` | 200 | 活动已开始，门票不支持退款 | `now > session.start_time`（BR-REF-004） |
| `40603` | 200 | 该门票已失效，无法申请退票 | 票券 `EXPIRED`（自然失效）或 `VOIDED`（已作废）（BR-REF-006） |
| `40604` | 200 | 您已提交过退票申请，请勿重复提交 | 同订单存在非终态申请（BR-VAL-030） |
| `40605` | 200 | 当前状态不可初审 | 申请非 `APPLIED` 时初审（BR-VAL-031） |
| `40606` | 200 | 当前状态不可复核 | 申请非 `FIRST_APPROVED` 时复核（BR-VAL-032） |
| `40607` | 400 | 请填写驳回原因 | 初审/复核驳回未填意见（BR-VAL-033、BR-REF-008） |
| `40608` | 200 | 该票券正在转让中，暂不可申请退款 | 申请含 `TRANSFERRING` 票券（代码 `CRefundErrorCode.TICKET_TRANSFERRING`）；「初审与复核同一人」请改用 `40222` |
| `40609` | 200 | 退款执行失败：{fail_reason} | 微信退款 API 返回失败，`refund_apply.status → FAILED`（BR-REF-020） |
| `40610` | 200 | 重试次数已达上限（{n} 次），请人工处理 | `retry_count >= refund.max_retry`，`status → FAILED` 转人工（BR-REF-020） |
| `40611` | 200 | 退款金额超过可退上限 | `Σ 已退 + 本次 > pay_amount`（BR-REF-017） |
| `40612` | 200 | 该申请单无可退票券（均已核销或已退款） | 申请票券全部不可退（BR-REF-003） |

### 3.5 核销（405xx）

| 错误码 | HTTP | 提示文案 | 触发条件 |
|---|---|---|---|
| `40501` | 200 | 该票券已于 {时间} 核销 | 重复核销 `USED` 票券（BR 3.2.3） |
| `40502` | 200 | 该票券已失效，无法核销 | 核销 `EXPIRED` 票券（**自然失效**，场次有效期届满）（BR 3.2.3） |
| `40503` | 200 | 该票券正在转让中，暂不可核销 | 核销 `TRANSFERRING` 票券（BR 3.2.3） |
| `40504` | 200 | 该票券已退款作废，无法核销 | 核销 `VOIDED` 票券且 `void_reason = REFUND`（退款导致作废）（BR 3.2.3） |
| `40505` | 200 | 该票券已转让，请核销受让人的新票券 | 核销 `TRANSFERRED` 票券（BR 3.2.3） |
| `40506` | 200 | 该票券未处于已核销状态 | 撤销核销时 `used_count = 0`（BR-VAL-027） |
| `40507` | 200 | 已超过可撤销时间范围（12 小时），请改用作废 + 补发处理 | 超 `verify.revoke_window_minutes`（BR-VER-012）。**该窗口与角色无关**，超管与运营同样受限 |
| `40508` | 200 | 该票券已失效，无法撤销 | 撤销核销时票券为 `EXPIRED`（**自然失效**）（BR-VER-012） |
| `40509` | 200 | 该票券已作废，无法核销 | 核销 `VOIDED` 票券且 `void_reason = ADMIN_VOID`（管理端人工作废）（ADM-F04） |
| `40510` | 200 | 票券码无效，请确认后重试 | 码格式非法或 HMAC 签名校验失败（BR-VAL-021） |
| `40511` | 200 | 票券不存在，请确认票券码是否正确 | 查无该票券（BR-VAL-022） |
| `40512` | 200 | 该票券退款处理中，暂不可核销 | 存在非终态退款申请（BR-VAL-026） |
| `40513` | 200 | 该票券不属于本场次，请核对日期（票券场次：{date}） | 跨场次核销（BR-VAL-024、BR-VER-015） |
| `40514` | 200 | 该票券已过期（有效期至 {time}），无法核销 | 超有效期（BR-VAL-025） |
| `40515` | 200 | 尚未到入场时间，请于 {time} 后入场 | 未到提前入场窗口（BR-VER 校验项 8） |
| `40516` | 200 | 您无本场次核销权限 | 核销员与场次绑定不匹配（BR-VER 校验项 10） |
| `40517` | 200 | 该票券正在核销中，请稍后重试 | 分布式锁获取失败（BR-VER-008） |
| `40518` | 400 | 请填写撤销原因 | 撤销核销未填原因（BR-VAL-028、BR-VER-013） |
| `40519` | 400 | 请填写{作废}原因 | 票券作废（状态流转目标为 `VOIDED`）未填原因（BR-VAL-050、ADM-F04） |
| `40520` | 200 | 该票券已作废，无法撤销 | 撤销核销时票券为 `VOIDED`（`void_reason` 为 `REFUND` 或 `ADMIN_VOID`）（BR-VER-012） |
| `40521` | 200 | 该票券当前状态不可补发（仅「待使用」`UNUSED` 的票券可补发） | 补发（ADM-F03）时原票不满足前置状态：`USED` 已核销不可作废 / `TRANSFERRING` 存在进行中的转让 / `EXPIRED` 已失效 / `VOIDED` 已作废 |

### 3.6 报名 / 签到（407xx）

| 错误码 | HTTP | 提示文案 | 触发条件 |
|---|---|---|---|
| `40701` | 200 | 您已完成签到，不可重复签到 | 重复签到（BR-VAL-039、BR-SIG-010） |
| `40702` | 200 | 该报名未通过，无法重新提交 | `REJECTED` 记录重提（BR 3.4.3） |
| `40703` | 200 | 已超过重新提交次数上限（{n} 次），请联系主办方 | `return_count >= signup.max_resubmit`（BR-VAL-038） |
| `40704` | 200 | 报名已结束，无法提交 / 报名尚未开始 | 报名窗口外（BR-VAL-034、BR-SIG-001） |
| `40705` | 200 | 该报名已退回，等待用户重新提交 | 对 `RETURNED` 记录重复审核（BR 3.4.3） |
| `40711` | 400 | 请完整填写报名信息 | 必填字段缺失（BR-VAL-035） |
| `40712` | 400 | 文件大小不得超过 {n}MB / 仅支持 jpg/png/pdf 格式 | 附件规格校验失败（BR-VAL-036） |
| `40713` | 200 | 您已报名该项目，请勿重复提交 | 重复报名（BR-VAL-037） |
| `40721` | 400 | 请填写审核意见 | 退回/未通过未填意见（BR-SIG-007） |
| `40722` | 200 | 当前报名状态不可审核 | 审核终态记录（`APPROVED`/`REJECTED`） |
| `40723` | 200 | 该报名未通过，无法签到 | 非 `APPROVED` 记录签到（BR-SIG-010） |
| `40724` | 400 | 请填写补签原因 | 手工补签未填原因（BR-SIG-011） |
| `40725` | 200 | 报名名额已满 | `approved_count >= quota`（BR-SIG-003） |
| `40726` | 200 | 该报名项目已产生报名记录，不可删除 | 报名项目删除前置校验 |

### 3.7 留言 / 举报（408xx）

| 错误码 | HTTP | 提示文案 | 触发条件 |
|---|---|---|---|
| `40801` | 200 | 留言包含违规内容（涉及票务交易），请修改后再发布 | 命中敏感词拦截策略（BR-VAL-040） |
| `40802` | 200 | 留言过于频繁，请稍后再试 / 请勿重复发布相同内容 | 频率限制/内容去重（BR-VAL-041） |
| `40811` | 200 | 该留言已隐藏/已删除，不可重复操作 | 重复审核同一留言 |
| `40812` | 400 | 请填写审核意见 | 留言隐藏/删除未填意见（ADM-I02） |
| `40813` | 200 | 敏感词已存在 | 敏感词重复新增（ADM-I03） |
| `40814` | 200 | 系统内置敏感词不可删除 | 删除内置词条 |
| `40815` | 200 | 该举报已处理，不可重复处置 | 举报单已终态（ADM-I04） |
| `40816` | 200 | 同一活动内已存在置顶留言 | 重复置顶（ADM-I05） |

### 3.8 系统 / 字典 / 角色（400xx 补充）

| 错误码 | HTTP | 提示文案 | 触发条件 |
|---|---|---|---|
| `40060` | 200 | 角色名称已存在 | `admin_role.role_code`/`role_name` 重复（ADM-A03） |
| `40061` | 200 | 该角色已被账号引用，不可删除 | 删除前校验引用（ADM-A03） |
| `40062` | 200 | 系统内置角色不可删除 | `admin_role.is_system = 1` |
| `40063` | 200 | 用户名已存在 | `admin_user.username` 唯一冲突（ADM-A02） |
| `40064` | 200 | 不允许停用/删除超级管理员自身 | 操作对象为当前账号或 `is_super = 1`（ADM-A02） |
| `40065` | 200 | 权限标识已存在 | `admin_menu.perm_code` 唯一冲突（ADM-A04） |
| `40066` | 200 | 该菜单存在子节点，不可删除 | 删除菜单前有子节点（ADM-A04） |
| `40067` | 200 | 该菜单已被角色引用，不可删除 | 菜单被 `admin_role_menu` 引用（ADM-A04） |
| `40068` | 200 | 系统内置字典不可删除 | `dict_type.is_system = 1`（ADM-A07） |
| `40069` | 200 | 字典项取值已存在 | `uk_dict_data_code_value` 冲突（ADM-A07） |
| `40070` | 200 | 字典类型下存在字典项，请先删除字典项 | 删除 `dict_type` 时其下仍有 `dict_data`（`DictService#DICT_IN_USE`，⚠️ 2026-10-13 订正：原写「导出任务不存在或已过期」，与代码不符） |
| `40071` | 200 | 对账文件解析失败 | 微信对账单格式异常（ADM-M05） |
| `40073` | 200 | 系统内置字典项的取值不可修改，如需调整请改展示名 | 编辑 `is_system = 1` 的字典项且 `value` 变化（ADM-A07） |
| `40074` | 200 | 标签样式须为 Arco 合法色相名 | `dict_data.css_class` 不在 13 色相名白名单内（ADM-A07） |

### 3.9 错误码统计

| 分组 | 编码段 | 条数（不含 `code=0`） |
|---|---|---|
| 通用 / 鉴权与权限 | `400xx` `401xx` | 21 |
| 活动 / 场次 / 票种 | `410xx` | 15 |
| 库存 | `403xx` | 5 |
| 订单 / 退款 | `402xx` `406xx` | 18 |
| 核销 | `405xx` | 21 |
| 报名 / 签到 | `407xx` | 14 |
| 留言 / 举报 | `408xx` | 8 |
| 系统 / 字典 / 角色 | `400xx` 补充 | 12 |
| **合计** | — | **114**（**8 个分组**） |

---

## 4. 接口清单总览

> 说明：路径省略统一前缀 `/api/admin`；「需求」列取 `PRD.md（管理端篇）` 需求编号；「权限」列为 `@PreAuthorize` 所需权限标识（`—` 表示仅需登录，无需额外权限）；「优先级」`P0`/`P1`/`P2`。
> **P0 接口在第 5 章逐条展开**；P1/P2 接口仅在第 6 章列清单（不展开字段）。
> 除 13 个业务分组外，另设 **`/dashboard/**`（ADM-B 数据看板）**、**`/common/**`（上传等支撑接口）**、**`/ticket/**`（ADM-F 票券管理，见 §9.1 补充）** 三个补充分组。

### 4.1 `/auth/**` 认证与身份（ADM-A01）

| 编号 | 方法 | 路径 | 用途 | 需求 | 权限 | 优先级 |
|---|---|---|---|---|---|---|
| API-AUTH-01 | GET | `/auth/captcha` | 获取图形验证码（uuid + base64 图片） | ADM-A01 | 放行 | P0 |
| API-AUTH-02 | POST | `/auth/login` | 管理员登录，签发 JWT | ADM-A01 | 放行 | P0 |
| API-AUTH-03 | POST | `/auth/logout` | 登出，令牌立即失效 | ADM-A01 | — | P0 |
| API-AUTH-04 | GET | `/auth/profile` | 当前管理员信息 + 角色 + 权限集合 + 菜单树 | ADM-A01/A04 | — | P0 |
| API-AUTH-05 | PUT | `/auth/password` | 修改本人密码（强制改密场景） | ADM-A02 | — | P0 |
| API-AUTH-06 | GET | `/auth/login-logs` | 本人登录记录（可选） | ADM-A06 | — | P1 |
| API-AUTH-08 | POST | `/auth/refresh` | 刷新令牌（refreshToken 轮换换发新 access + refresh；放行白名单） | ADM-A01 | 放行 | P0 |
| API-AUTH-09 | PUT | `/auth/profile` | 修改本人资料（昵称 / 头像）；至少传一个字段 | ADM-A02 | — | P1 |
| API-AUTH-10 | GET | `/auth/sessions` | 在线设备（会话）列表，含 `current` 标记 | ADM-A01 / 安卓值班台 | — | P0 |
| API-AUTH-11 | DELETE | `/auth/sessions/{sid}` | 远程下线指定设备（幂等；不踢自己） | ADM-A01 / 安卓值班台 | — | P0 |
| API-AUTH-12 | DELETE | `/auth/sessions` | 吊销除当前外全部会话（「退出其他所有设备」） | ADM-A01 / 安卓值班台 | — | P0 |

> **2026-10-20 补登记**：`API-AUTH-10/11/12` 随安卓值班台 P0 新增（`AdminSessionService` +
> `AuthController`），依赖 `AdminTokenStore` 的会话元数据
> `admin:session:meta:{adminId}:{sid}`（Hash：`deviceId/deviceName/ip/loginAt/lastSeenAt`，TTL 同 refresh）。
> ⚠️ **编号订正**：`MOBILE-APP-MVP.md` §8.2 写的是 `AUTH-08/09`，与既有 `API-AUTH-08`（`POST /auth/refresh`）、
> `API-AUTH-09`（`PUT /auth/profile`）**撞号**；按 §4.1「空号不复用、08 之后顺延」的既有约定，
> 实际登记为 **10/11/12**。依据：`MOBILE-APP-MVP.md` §8.2 + `START-P0-ANDROID-APP.md` §2 B4。

> **2026-10-12 补登记**：`API-AUTH-09`（`PUT /auth/profile`）此前**第 4 章与第 5 章均未登记**，
> 但源码 `AuthController.java` 的 `@PutMapping("/profile")` **已实现**（个人中心改造时新增）。
> 编号 07 空号沿用既有约定不复用，从 08 之后顺延。依据：`P0-P2-EXECUTION-INSTRUCTIONS.md` §3 C2。

> **2026-10-01 补登记**：`API-AUTH-08` 此前仅在第 5 章（`:796`）有完整契约、第 4 章清单漏登记，导致沿用已久的「143」口径实际应为 **144**。源码 `AuthController.java:92` `@PostMapping("/refresh")` **已实现**。编号沿用第 5 章既有编号（`API-AUTH-07` 空号不复用），与 `API-AUTH-02` 响应字段说明（`:736`「用于静默续期，见 API-AUTH-08」）互相引用。依据：`IMPLEMENTATION-GAP-AUDIT.md` §5.2 / §3.3。

### 4.2 `/system/**` 系统管理（ADM-A02 ~ A07）

| 编号 | 方法 | 路径 | 用途 | 需求 | 权限 | 优先级 |
|---|---|---|---|---|---|---|
| API-SYS-01 | GET | `/system/admins` | 管理员账号列表 | ADM-A02 | `adm:system:admin:list` | P0 |
| API-SYS-02 | POST | `/system/admins` | 新增管理员 | ADM-A02 | `adm:system:admin:create` | P0 |
| API-SYS-03 | PUT | `/system/admins/{id}` | 编辑管理员 | ADM-A02 | `adm:system:admin:update` | P0 |
| API-SYS-04 | PUT | `/system/admins/{id}/status` | 启用/停用（停用即使令牌失效） | ADM-A02 | `adm:system:admin:status` | P0 |
| API-SYS-05 | PUT | `/system/admins/{id}/password` | 重置密码 | ADM-A02 | `adm:system:admin:password` | P0 |
| API-SYS-06 | PUT | `/system/admins/{id}/roles` | 分配角色（支持多角色） | ADM-A02 | `adm:system:admin:role` | P0 |
| API-SYS-07 | GET | `/system/roles` | 角色列表 | ADM-A03 | `adm:system:role:list` | P0 |
| API-SYS-08 | POST | `/system/roles` | 新增角色 | ADM-A03 | `adm:system:role:create` | P0 |
| API-SYS-09 | PUT | `/system/roles/{id}` | 编辑角色 | ADM-A03 | `adm:system:role:update` | P0 |
| API-SYS-10 | DELETE | `/system/roles/{id}` | 删除角色（校验引用） | ADM-A03 | `adm:system:role:delete` | P0 |
| API-SYS-11 | GET | `/system/roles/{id}/menus` | 角色已绑定权限点 ID 集合 | ADM-A03 | `adm:system:role:list` | P0 |
| API-SYS-12 | PUT | `/system/roles/{id}/menus` | 绑定/解绑菜单权限 | ADM-A03 | `adm:system:role:menu` | P0 |
| API-SYS-13 | GET | `/system/menus` | 菜单/权限树 | ADM-A04 | `adm:system:menu:list` | P0 |
| API-SYS-14 | POST | `/system/menus` | 新增菜单/权限点 | ADM-A04 | `adm:system:menu:create` | P0 |
| API-SYS-15 | PUT | `/system/menus/{id}` | 编辑菜单/权限点 | ADM-A04 | `adm:system:menu:update` | P0 |
| API-SYS-16 | DELETE | `/system/menus/{id}` | 删除菜单/权限点 | ADM-A04 | `adm:system:menu:delete` | P0 |
| API-SYS-17 | GET | `/system/op-logs` | 操作日志列表 | ADM-A05 | `adm:system:log:view` | P0 |
| API-SYS-18 | GET | `/system/op-logs/{id}` | 操作日志详情（前后值对比） | ADM-A05 | `adm:system:log:view` | P0 |
| API-SYS-19 | GET | `/system/login-logs` | 登录日志列表 | ADM-A06 | `adm:system:log:view` | P1 |
| API-SYS-20 | GET | `/system/dicts` | 字典类型列表 | ADM-A07 | `adm:system:dict:view` | P1 |
| API-SYS-21 | GET | `/system/dicts/{dictCode}/items` | 字典项列表 | ADM-A07 | `adm:system:dict:view` | P1 |
| API-SYS-22 | POST/PUT/DELETE | `/system/dicts`、`/system/dicts/{id}`、`/system/dicts/items/{id}`… | 字典维护（类型/项 CRUD；**字典项删除走 `/system/dicts/items/{id}`，非 `/{id}/items`**） | ADM-A07 | `adm:system:dict:edit` | P1 |
| API-SYS-23 | GET | `/system/admins/{id}` | 管理员详情（编辑弹窗回显用；此前只有列表无详情） | ADM-A02 | `adm:system:admin:list` | P1 |
| API-SYS-24 | GET | `/system/dicts/batch?codes=a,b,c` | **批量**字典项（**渲染用**，2026-10-13 新增）。返回 `{dictCode: [{value,label,sort,cssClass}]}`，走缓存快照；未知编码返回空数组不报错 | ADM-A07 | `adm:system:dict:view` | P1 |

> **2026-10-12 订正**：`API-SYS-22` 原写 `/system/dicts/{id}/items`，
> 而代码实为 `@DeleteMapping("/items/{id}")`（`SystemDictController:129`），
> 即**字典项删除是 `/system/dicts/items/{id}`**（把 id 放在末段而非中段）。
> 功能一直正常，**仅路径写法不一致**；此处按**代码的真实形状**订正，
> 避免前端照文档拼出 `/dicts/{id}/items` 得到 404。
> 同批补登记 `API-SYS-23`（源码 `SystemAdminController` 的 `GET /{id}` 已实现，此前漏登记）。
>
> **2026-10-13 新增 API-SYS-24（字典实装）**：`GET /system/dicts/batch?codes=a,b,c`。
>
> - **为什么要批量**：单个列表页要同时渲染订单状态、票券状态、退款状态、报名状态等七八组标签，
>   逐个调 API-SYS-21 就是七八次往返；批量一次拿回全部。
> - **与 API-SYS-21 的分工**：21 服务「字典维护」页，要全字段（含 id / ersion 供乐观锁、
>   含停用项以便重新启用），**直查不走缓存**；24 服务「业务页面渲染」，只要
>   alue / label / sort / cssClass，**走缓存快照**。
>   前端接入字典时**一律用 24**。
> - **路径形状刻意是 /dicts/batch**，不是 /dicts/{dictCode}/batch：后者会被
>   {dictCode} 变量吞掉、与真实字典编码无法区分——正是 API-SYS-22 踩过的同一个坑。
> - **返回体刻意不含 id / ersion**：数据来自缓存快照，没有这两列；返回它们会诱导调用方
>   拿它去做写操作，而那会打到一条可能已过期的行上。
> - **未知编码返回空数组而非报错**：字典缺失应让页面正常降级到本地兜底文案，
>   而非整个列表接口挂掉。
>
> **2026-10-13 新增错误码 40073 / 40074**（回填 DictService 自标注的待办，
> 原 40068/40069/40070 同批登记）：
>
> | 码 | 含义 | 触发 |
> |---|---|---|
> | 40073 | 系统内置字典项的取值不可修改，如需调整请改展示名 | 编辑 `is_system = 1` 的字典项且 `value` 变化。**与 40068 是两条不同的防线**：40068 防「删掉整个内置字典」，40073 防**把已有业务数据的取值改名**——那会让历史数据在下拉里消失且没有任何报错 |
> | 40074 | 标签样式须为 Arco 合法色相名（red/orange/green/gray/arcoblue 等） | `css_class` 不在 13 色相名白名单内。Arco 把 color 当**类名片段**拼接，传 `success` / `danger` 这类语义名会静默渲染成无背景空白块 |

### 4.3 `/event/**` 活动管理（ADM-C01 ~ C05）

| 编号 | 方法 | 路径 | 用途 | 需求 | 权限 | 优先级 |
|---|---|---|---|---|---|---|
| API-EVT-01 | GET | `/event/list` | 活动列表（名称/状态/时间筛选） | ADM-C01 | `adm:event:view` | P0 |
| API-EVT-02 | GET | `/event/{id}` | 活动详情（含场次/票种摘要） | ADM-C01 | `adm:event:view` | P0 |
| API-EVT-03 | POST | `/event` | 新增活动 | ADM-C01/C03 | `adm:event:create` | P0 |
| API-EVT-04 | PUT | `/event/{id}` | 编辑活动（含封面、富文本） | ADM-C01/C03 | `adm:event:update` | P0 |
| API-EVT-05 | DELETE | `/event/{id}` | 逻辑删除活动（校验订单/票种） | ADM-C01 | `adm:event:delete` | P0 |
| API-EVT-06 | POST | `/event/{id}/publish` | 上架（校验场次+票种） | ADM-C02 | `adm:event:publish` | P0 |
| API-EVT-07 | POST | `/event/{id}/off-shelf` | 下架 | ADM-C02 | `adm:event:publish` | P0 |
| API-EVT-08 | GET | `/event/{id}/sessions` | 场次列表 | ADM-C04 | `adm:event:view` | P0 |
| API-EVT-09 | POST | `/event/{id}/sessions` | 新增场次 | ADM-C04 | `adm:event:session` | P0 |
| API-EVT-10 | PUT | `/event/sessions/{sessionId}` | 编辑场次 | ADM-C04 | `adm:event:session` | P0 |
| API-EVT-11 | DELETE | `/event/sessions/{sessionId}` | 删除/停用场次（校验订单） | ADM-C04 | `adm:event:session` | P0 |
| API-EVT-12 | POST | `/event/{id}/submit-review` | 提交内部审核 | ADM-C07 | `adm:event:publish` | P1 |
| API-EVT-13 | POST | `/event/{id}/review` | 活动审核（通过/驳回） | ADM-C07 | `adm:event:review` | P1 |
| API-EVT-14 | POST | `/event/{id}/copy` | 活动复制 | ADM-C05 | `adm:event:copy` | P2 |
| API-EVT-15 | PUT | `/event/{id}/images` | 保存详情图集（整组替换） | ADM-C01 | `adm:event:update` | P1 |

### 4.4 `/ticket-type/**` 票种管理（ADM-D01 ~ D07）

| 编号 | 方法 | 路径 | 用途 | 需求 | 权限 | 优先级 |
|---|---|---|---|---|---|---|
| API-TT-01 | GET | `/ticket-type/list` | 票种列表（按活动/状态） | ADM-D01 | `adm:tickettype:view` | P0 |
| API-TT-02 | GET | `/ticket-type/{id}` | 票种详情 | ADM-D01 | `adm:tickettype:view` | P0 |
| API-TT-03 | POST | `/ticket-type` | 新增票种（价格/开售时间/限购） | ADM-D01/D02/D04 | `adm:tickettype:create` | P0 |
| API-TT-04 | PUT | `/ticket-type/{id}` | 编辑票种 | ADM-D01/D02/D04 | `adm:tickettype:update` | P0 |
| API-TT-05 | PUT | `/ticket-type/{id}/status` | 开售/停售/停用 | ADM-D01/D02 | `adm:tickettype:status` | P0 |
| API-TT-06 | POST | `/ticket-type/{id}/stock-adjust` | **库存调整（写流水）** | ADM-D03 | `adm:tickettype:stock` | P0 |
| API-TT-07 | GET | `/ticket-type/stock-logs` | 库存调整流水 | ADM-D03 | `adm:tickettype:view` | P0 |
| API-TT-08 | PUT | `/ticket-type/{id}/sessions` | 场次绑定（单场次/全场通用） | ADM-D05 | `adm:tickettype:bind` | P0 |
| API-TT-09 | PUT | `/ticket-type/{id}/sort` | 排序调整 | ADM-D06 | `adm:tickettype:sort` | P1 |
| API-TT-10 | POST | `/ticket-type/batch` | 批量开售/停售/改价/排序 | ADM-D06 | `adm:tickettype:batch` | P1 |
| API-TT-11 | GET | `/ticket-type/{id}/stats` | 单票种销售统计 | ADM-D07 | `adm:tickettype:view` | P2 |

### 4.5 `/order/**` 订单管理（ADM-E01 ~ E07）

| 编号 | 方法 | 路径 | 用途 | 需求 | 权限 | 优先级 |
|---|---|---|---|---|---|---|
| API-ORD-01 | GET | `/order/list` | 订单列表（多条件查询） | ADM-E01 | `adm:order:view` | P0 |
| API-ORD-02 | GET | `/order/{id}` | 订单详情（含明细/支付/票券/退款/日志） | ADM-E02 | `adm:order:view` | P0 |
| API-ORD-03 | POST | `/order/{id}/close` | 关闭未支付订单 | ADM-E03 | `adm:order:close` | P0 |
| API-ORD-04 | POST | `/order/export` | 导出订单明细（异步+水印） | ADM-E05 | `adm:order:export` | P1 |
| API-ORD-05 | GET | `/order/reconcile` | 订单与支付流水比对差异单 | ADM-E06 | `adm:order:reconcile` | P1 |
| API-ORD-06 | POST | `/order/{id}/remark` | 追加客服内部备注 | ADM-E07 | `adm:order:remark` | P2 |

### 4.6 `/refund/**` 退款审批（ADM-E04、ADM-M03）

| 编号 | 方法 | 路径 | 用途 | 需求 | 权限 | 优先级 |
|---|---|---|---|---|---|---|
| API-REF-01 | GET | `/refund/list` | 退款待办列表（待初审/待复核/待重试） | ADM-E04 | `adm:refund:view` | P0 |
| API-REF-02 | GET | `/refund/{id}` | 退款申请详情 | ADM-E04 | `adm:refund:view` | P0 |
| API-REF-03 | POST | `/refund/{id}/first-review` | **客服/运营初审**（通过/驳回） | ADM-E04 | `adm:refund:first-review` | P0 |
| API-REF-04 | POST | `/refund/{id}/final-review` | **财务复核**（通过/驳回） | ADM-E04 | `adm:refund:final-review` | P0 |
| API-REF-05 | POST | `/refund/{id}/retry` | 退款失败重试（重新调用微信退款） | ADM-E04 | `adm:refund:execute` | P0 |
| API-REF-06 | POST | `/refund/{id}/fail-terminate` | 退款失败人工终止（降级 `REJECTED`） | ADM-E04 | `adm:refund:final-review` | P0 |

### 4.7 `/verify/**` 核销管理（ADM-G01 ~ G06）

| 编号 | 方法 | 路径 | 用途 | 需求 | 权限 | 优先级 |
|---|---|---|---|---|---|---|
| API-VER-01 | POST | `/verify/scan` | **扫码核销**（PC/移动端摄像头、扫码枪） | ADM-G01/G02 | `adm:verify:scan` | P0 |
| API-VER-02 | POST | `/verify/manual` | **手工输码核销**（兜底） | ADM-G03 | `adm:verify:scan` | P0 |
| API-VER-03 | GET | `/verify/records` | 核销记录（含异常筛选） | ADM-G04/G06 | `adm:verify:view` | P0 |
| API-VER-04 | POST | `/verify/{id}/revoke` | **撤销核销**（仅超管/运营） | ADM-G05 | `adm:verify:revoke` | P0 |
| API-VER-05 | GET | `/verify/workbench` | 核销员工作台（今日核销/场次进度） | ADM-G / 移动端 | `adm:verify:view` | P1 |
| API-VER-P01 | POST | `/pass/scan` | **通行证扫码查身份**（只读，不核销、不改证状态） | ADM-G / 移动端 | `adm:pass:scan`（明文另需 `adm:pass:identity`） | P0 |

### 4.8 `/signup/**` 报名管理（ADM-H01 ~ H07）

| 编号 | 方法 | 路径 | 用途 | 需求 | 权限 | 优先级 |
|---|---|---|---|---|---|---|
| API-SIG-01 | GET | `/signup/items` | 报名项目列表 | ADM-H01 | `adm:signup:view` | P0 |
| API-SIG-02 | POST | `/signup/items` | 新增报名项目（含表单字段定义） | ADM-H01 | `adm:signup:item` | P0 |
| API-SIG-03 | PUT | `/signup/items/{id}` | 编辑报名项目 | ADM-H01 | `adm:signup:item` | P0 |
| API-SIG-04 | DELETE | `/signup/items/{id}` | 删除报名项目（校验记录） | ADM-H01 | `adm:signup:item` | P0 |
| API-SIG-05 | GET | `/signup/records` | 报名记录列表与筛选 | ADM-H02 | `adm:signup:view` | P0 |
| API-SIG-06 | GET | `/signup/records/{id}` | 报名记录详情（含表单值/材料） | ADM-H02/H03 | `adm:signup:view` | P0 |
| API-SIG-07 | POST | `/signup/records/{id}/audit` | **单条审核**（通过/退回/未通过+意见） | ADM-H03 | `adm:signup:audit` | P0 |
| API-SIG-08 | GET | `/signup/records/{id}/materials` | 资质材料列表（签名 URL） | ADM-H04 | `adm:signup:view` | P0 |
| API-SIG-09 | GET | `/signup/materials/{materialId}/download` | 材料下载（签名 URL + 留痕） | ADM-H04 | `adm:signup:material:download` | P0 |
| API-SIG-10 | POST | `/signup/records/batch-audit` | 批量审核 | ADM-H05 | `adm:signup:audit` | P1 |
| API-SIG-11 | POST | `/signup/records/export` | 报名记录导出（异步+水印） | ADM-H06 | `adm:signup:export` | P1 |
| API-SIG-12 | GET | `/signup/checkins` | 现场签到记录列表 | ADM-H07 | `adm:signup:view` | P1 |
| API-SIG-13 | POST | `/signup/records/{id}/checkin` | 手工补签 | ADM-H07 | `adm:signup:checkin` | P1 |

### 4.9 `/message/**` 留言管理（ADM-I01 ~ I05）

| 编号 | 方法 | 路径 | 用途 | 需求 | 权限 | 优先级 |
|---|---|---|---|---|---|---|
| API-MSG-01 | GET | `/message/list` | 留言列表（活动/用户/关键字/状态） | ADM-I01 | `adm:message:view` | P0 |
| API-MSG-02 | POST | `/message/{id}/audit` | 留言审核（通过/隐藏/删除） | ADM-I02 | `adm:message:audit` | P0 |
| API-MSG-03 | POST | `/message/batch-audit` | 留言批量审核 | ADM-I02 | `adm:message:audit` | P0 |
| API-MSG-04 | GET | `/message/sensitive-words` | 敏感词列表 | ADM-I03 | `adm:message:view` | P1 |
| API-MSG-05 | POST | `/message/sensitive-words` | 新增/批量导入敏感词 | ADM-I03 | `adm:message:sensitive` | P1 |
| API-MSG-06 | PUT | `/message/sensitive-words/{id}/status` | 启用/停用敏感词 | ADM-I03 | `adm:message:sensitive` | P1 |
| API-MSG-07 | GET | `/message/reports` | 举报列表 | ADM-I04 | `adm:message:view` | P1 |
| API-MSG-08 | POST | `/message/reports/{id}/handle` | 举报处置（忽略/隐藏/封禁） | ADM-I04 | `adm:message:report` | P1 |
| API-MSG-09 | POST | `/message/{id}/reply` | 官方回复 | ADM-I05 | `adm:message:reply` | P2 |
| API-MSG-10 | POST | `/message/{id}/top` | 置顶/取消置顶 | ADM-I05 | `adm:message:audit` | P2 |

### 4.10 `/user/**` 用户与实名管理（ADM-J01 ~ J06）

| 编号 | 方法 | 路径 | 用途 | 需求 | 权限 | 优先级 |
|---|---|---|---|---|---|---|
| API-USER-01 | GET | `/user/list` | C 端用户列表（脱敏） | ADM-J01 | `adm:user:view` | P0 |
| API-USER-02 | GET | `/user/{id}` | 用户详情概览（订单/票券/报名统计） | ADM-J02 | `adm:user:view` | P1 |
| API-USER-03 | POST | `/user/{id}/realname/reveal` | **实名明文查看（二次授权）** | ADM-J03 | `adm:user:realname:reveal` | P0 |
| API-USER-04 | POST | `/user/{id}/ban` | 封禁/解封用户 | ADM-J04 | `adm:user:ban` | P1 |
| API-USER-05 | POST | `/user/export` | 用户导出（不含实名明文） | ADM-J05 | `adm:user:export` | P2 |
| API-USER-06 | GET | `/user/realname-audit` | 实名访问审计报表 | ADM-J06 | `adm:user:realname:audit` | P1 |
| API-USER-07 | GET | `/user/{id}/realnames` | 用户实名列表（脱敏） | ADM-J01/J03 | `adm:user:realname:view` | P0 |

### 4.11 `/marketing/**` 营销资产（ADM-K01 ~ K04）

| 编号 | 方法 | 路径 | 用途 | 需求 | 权限 | 优先级 |
|---|---|---|---|---|---|---|
| API-MKT-01 | GET | `/marketing/coupons` | 优惠券模板列表 | ADM-K01 | `adm:marketing:coupon:view` | P1 |
| API-MKT-02 | POST | `/marketing/coupons` | 新增/编辑优惠券模板 | ADM-K01 | `adm:marketing:coupon:edit` | P1 |
| API-MKT-03 | PUT | `/marketing/coupons/{id}/status` | 启用/停用模板 | ADM-K01 | `adm:marketing:coupon:edit` | P1 |
| API-MKT-04 | POST | `/marketing/coupons/grant` | 定向/批量发放 | ADM-K02 | `adm:marketing:coupon:grant` | P1 |
| API-MKT-05 | GET | `/marketing/coupons/grants` | 发放记录 | ADM-K02 | `adm:marketing:coupon:view` | P1 |
| API-MKT-06 | GET | `/marketing/redeem-codes` | 兑换码批次列表 | ADM-K03/K04 | `adm:marketing:redeem:view` | P1 |
| API-MKT-07 | POST | `/marketing/redeem-codes/generate` | 批量生成兑换码 | ADM-K03 | `adm:marketing:redeem:generate` | P1 |
| API-MKT-08 | POST | `/marketing/redeem-codes/export` | 兑换码导出（水印） | ADM-K03 | `adm:marketing:redeem:export` | P1 |
| API-MKT-09 | PUT | `/marketing/redeem-codes/{id}/invalid` | 作废未使用兑换码 | ADM-K04 | `adm:marketing:redeem:generate` | P1 |

> **ADM-K05「积分规则配置」本期不实现**（产品决策 #6：本期不做积分），契约中**不提供任何积分接口**。

### 4.12 `/report/**` 报表与对账（ADM-M01 ~ M06）

| 编号 | 方法 | 路径 | 用途 | 需求 | 权限 | 优先级 |
|---|---|---|---|---|---|---|
| API-RPT-01 | GET | `/report/sales` | 销售日报（按日聚合） | ADM-M01 | `adm:report:sales` | P0 |
| API-RPT-02 | GET | `/report/verify` | 核销报表（按场次/时段/核销人） | ADM-M04 | `adm:report:verify` | P0 |
| API-RPT-03 | GET | `/report/reconcile` | 微信支付对账结果与差异单 | ADM-M05 | `adm:report:reconcile` | P0 |
| API-RPT-04 | POST | `/report/reconcile/trigger` | 手动触发对账/上传对账单 | ADM-M05 | `adm:report:reconcile` | P0 |
| API-RPT-05 | POST | `/report/export` | 通用报表导出（异步+水印+限流） | ADM-M06 | `adm:report:export` | P0 |
| API-RPT-06 | GET | `/report/export-tasks/{taskId}` | 查询导出任务状态与下载地址 | ADM-M06 | `adm:report:export` | P0 |
| API-RPT-07 | GET | `/report/sessions` | 场次报表（售票/入场/核销率/上座率） | ADM-M02 | `adm:report:session` | P1 |
| API-RPT-08 | GET | `/report/refunds` | 退款报表（笔数/金额/原因/时效） | ADM-M03 | `adm:report:refund` | P1 |

### 4.13 `/cms/**` 内容与配置（ADM-C06、ADM-L01 ~ L06）

| 编号 | 方法 | 路径 | 用途 | 需求 | 权限 | 优先级 |
|---|---|---|---|---|---|---|
| API-CMS-01 | GET | `/cms/banners` | Banner 列表 | ADM-C06/L01 | `adm:cms:banner:view` | P1 |
| API-CMS-02 | POST | `/cms/banners` | 新增 Banner | ADM-C06/L01 | `adm:cms:banner:edit` | P1 |
| API-CMS-03 | PUT | `/cms/banners/{id}` | 编辑 Banner | ADM-C06/L01 | `adm:cms:banner:edit` | P1 |
| API-CMS-04 | DELETE | `/cms/banners/{id}` | 删除 Banner | ADM-C06/L01 | `adm:cms:banner:edit` | P1 |
| API-CMS-05 | PUT | `/cms/banners/{id}/status` | Banner 上/下线 | ADM-C06/L01 | `adm:cms:banner:edit` | P1 |
| API-CMS-06 | GET | `/cms/notices` | 公告列表 | ADM-L02 | `adm:cms:notice:view` | P1 |
| API-CMS-07 | POST | `/cms/notices` | 新增/编辑公告 | ADM-L02 | `adm:cms:notice:edit` | P1 |
| API-CMS-08 | GET | `/cms/configs` | 配置列表（按 `config_group`） | ADM-L03 | `adm:cms:config:view` | P1 |
| API-CMS-09 | PUT | `/cms/configs/{configKey}` | 保存配置（客服/页面等） | ADM-L03/L05 | `adm:cms:config:edit` | P1 |
| API-CMS-10 | GET | `/cms/agreements` | 协议文案列表（含版本） | ADM-L04 | `adm:cms:config:view` | **P0** |
| API-CMS-11 | PUT | `/cms/agreements/{configKey}` | 协议文案保存与版本管理 | ADM-L04 | `adm:cms:agreement:edit` | **P0** |
| API-CMS-12 | GET/POST | `/cms/audit-rules` | 内容审核规则 | ADM-L06 | `adm:cms:config:edit` | P2 |

### 4.14 `/dashboard/**` 数据看板（ADM-B01 ~ B07，补充分组）

| 编号 | 方法 | 路径 | 用途 | 需求 | 权限 | 优先级 |
|---|---|---|---|---|---|---|
| API-DASH-01 | GET | `/dashboard/overview` | 实时销售概览（卡片） | ADM-B01 | `adm:dashboard:view` | P0 |
| API-DASH-02 | GET | `/dashboard/sales-trend` | 销售趋势（时/日/自定义粒度） | ADM-B02 | `adm:dashboard:view` | P0 |
| API-DASH-03 | GET | `/dashboard/top-ticket-types` | TOP 票种排行（销量/销售额） | ADM-B03 | `adm:dashboard:view` | P1 |
| API-DASH-04 | GET | `/dashboard/session-distribution` | 票种销量与场次分布 | ADM-B04 | `adm:dashboard:view` | P1 |
| API-DASH-05 | GET | `/dashboard/signup-verify` | 报名与核销统计 | ADM-B05 | `adm:dashboard:view` | P1 |
| API-DASH-06 | GET | `/dashboard/patrol` | 移动端巡场看板 | ADM-B06 | `adm:dashboard:patrol` | P1 |
| API-DASH-07 | GET | `/dashboard/mobile` | **移动端聚合首屏**（overview + 上期 / patrol / sessions / todo 四块，**逐块按权限裁剪**） | ADM-B07 / 安卓值班台 | 仅登录（块内逐块判权） | P0 |
| API-DASH-08 | GET | `/dashboard/ticket-type-board` | **票种表现表**（库存快照 + 累计售出/作废/有效核销/核销率，**累计口径、不接受时间区间**） | V2 §4.3-2 | `adm:dashboard:view` | P0（B0） |

### 4.15 `/common/**` 支撑接口（补充分组）

| 编号 | 方法 | 路径 | 用途 | 需求 | 权限 | 优先级 |
|---|---|---|---|---|---|---|
| API-COM-01 | POST | `/common/upload` | 通用文件上传（走 OSS，返回 URL） | ADM-C03/L01/H04 | — | P0 |
| API-COM-02 | GET | `/common/messages` | 站内消息/待办角标 | ADM 顶部栏 | — | P1 |
| API-COM-03 | GET | `/common/export-tasks` | 导出任务中心列表 | ADM-M06 | — | P1 |
| API-COM-04 | GET | `/common/download/{month}/{name}` | 本地上传文件的匿名下载（**免鉴权**：`<img src>` 不携带 Authorization 头） | ADM-C03 | 放行 | P1 |
| API-COM-05 | GET | `/common/file/{*objectKey}` | 签名 URL 下载（**免鉴权**：凭证即 URL 本身，HMAC-SHA256 签名 + ≤30 分钟 TTL） | ADM-C03/L01 | 放行 | P1 |

> **2026-10-12 补登记**：`API-COM-04` / `API-COM-05` 代码**早已实现**
> （`CommonController` 的 `@GetMapping("/download/{month}/{name}")` 与
> `@GetMapping("/file/{*objectKey}")`，且两条都已进
> `SecurityConfig#PUBLIC_IMAGE_WHITELIST` / `SIGNED_FILE_WHITELIST` 白名单），
> 但第 4 章**漏登记** —— 契约里查不到，管理端却在用，属契约缺项而非代码缺失。
> 两条都是**刻意免鉴权**的，理由分别见 `SecurityConfig` 中对应白名单的注释：
> 一条靠「文件名由服务端生成的 uuid 构成、不可枚举、且不含 html/svg」，
> 一条靠「必须持有服务端 HMAC 签名且 TTL ≤ 30 分钟」。

### 4.16 `/pass/**` 通行证管理（ADM-N，**2026-10-12 补登记**）

| 编号 | 方法 | 路径 | 用途 | 需求 | 权限 | 优先级 |
|---|---|---|---|---|---|---|
| API-PASS-01 | POST | `/pass/scan` | 通行证扫码核验（只认身份，**不改 status**，BR-PASS-008） | ADM-N | `adm:pass:scan` | P1 |

> **2026-10-12 补登记**：`/pass/**` 分组此前在契约里**整组不存在**（§4 十三个业务分组 + 三个补充分组里都没有它），
> 但源码 `PassAdminController` 的 `POST /scan` **已实现并被管理端核销页调用**。
> 依据：`P0-P2-EXECUTION-INSTRUCTIONS.md` §3 C2。
>
> ⚠️ **别把 `/pass/scan` 与 `/verify/scan` 混为一条**：两者扫码对象不同 ——
> `/verify/scan` 扫**票券**、会推进票券状态（USED）；`/pass/scan` 扫**通行证**、
> **只返回身份不改状态**（BR-PASS-008 明确：通行证核验是「只认身份不改状态」，
> `pass.status` 因此只有 `UNUSED` / `EXPIRED` / `VOIDED` **三值**，无 `USED`）。

### 4.18 `/pass-applies/**` 通行证申证审核（**V2 新增**，2026-10-13；**V7 收窄**）

> 补齐既有闭环缺口：此前 `pass_apply` 只有 C 端提交（API-C-038），管理端无审核 / 发证端点。
> **2026-10-20 起本组只服务 `VOLUNTEER`**：COSER / 摄影师改由「报名审核通过即发证」
> （BR-PASS-012），不再产生申请单；执勤志愿者签到后发 `STAFF` 证，同样不经此处。
> 业务规则见 `BUSINESS-RULES.md` §4.9 BR-PASS / §4.10 BR-VOL。

| 编号 | 方法 | 路径 | 用途 | 权限 | 错误码 |
|---|---|---|---|---|---|
| API-PASS-02 | GET | `/pass-applies` | 申证分页（`eventId` / `passType` / `auditStatus` 精确、`realnameMask` 模糊；VOLUNTEER 行带 `quickLane` 老志愿者快速通道标记——实时计算不落库） | `adm:pass:apply:list` | — |
| API-PASS-02b | GET | `/pass-applies/summary` | **统计（V7 新增）**：按 `eventId` + `passType` 返回 `approved / pending / returned / rejected` 四个计数。**刻意不接收 `auditStatus`** —— 列表默认筛 `PENDING`，若统计跟着筛「已通过」恒为 0 | `adm:pass:apply:list` | — |
| API-PASS-02 | GET | `/pass-applies/{id}` | 申证详情（含材料元数据；**V7 起 `VOLUNTEER` 额外内嵌志愿者档案 `volunteer` 与最近 10 条出勤 `attendance`**） | `adm:pass:apply:detail` | `40914` |
| API-PASS-03 | POST | `/pass-applies/{id}/audit` | 审核：`action ∈ {APPROVED, RETURNED, REJECTED}`；退回 / 未通过 `opinion` 必填；**APPROVED 同事务发证**（`valid_end = event.end_time`，`uk_pass_apply` 幂等——重复审核返回既有证；`physicalPassNo` 可选，`uk_pass_physical` 重号报 `40917`） | `adm:pass:audit` | `40914` / `40915` / `40916` / `40917` |

### 4.18b `/passes` 通行证发放记录（**V7 新增**，只读）

> 存在的理由：报名直发的三类证（COSER / 摄影师 / 执勤志愿者 STAFF）不再进 `pass_apply`，
> 申证审核台看不到它们。没有这个入口，发证就是黑盒 —— 线下对账只能连库查。

| 编号 | 方法 | 路径 | 用途 | 权限 | 错误码 |
|---|---|---|---|---|---|
| API-PASS-04 | GET | `/passes` | 发放记录分页：`eventId` / `type` / `status` 精确，`keyword` 模糊匹配 `passNo` 或 `realnameMask`。返回含 `source`（APPLY 申证 / SIGNUP 报名 / ADMIN 直发）、`physicalPassNo`、`verifyCount`。**只读**，不提供「凭空建证」的写入口 | `adm:pass:list` | — |
| API-PASS-05 | GET | `/passes/{id}/card` | **实体证制卡（2026-10-20 新增）**：返回卡面物料 `passNo / typeText / eventTitle / realnameMask / orgName / validStart / validEnd / status / qrPngBase64`。`qrPngBase64` 是服务端用 ZXing 渲染的二维码 PNG（内容 = `pass.qr_token`），**token 不下发给前端**。已作废（VOIDED）的证拒绝打印 | `adm:pass:list` | `40002` / `40906` |
| API-PASS-05 | POST | `/passes/cards` | 批量制卡：body `{ ids: [...] }`，按入参顺序返回，单次上限 100 张；任一张已作废则整批拒绝 | `adm:pass:list` | `40002` |

### 4.19 `/volunteers/**` 志愿者档案管理（**V2 新增**，2026-10-13）

> 业务裁决 BR-VOL-001~007（2026-10-12 用户冻结）：档案全局一人一档不绑活动；
> 等级 0–2 新 / ≥3 老（阈值 `volunteer.elite_threshold=3`，派生不落列）；
> **拉黑 = 档案整体 BLACKLISTED，购票入场完全不受影响**（不触达 pass/order/ticket）。

| 编号 | 方法 | 路径 | 用途 | 权限 | 错误码 |
|---|---|---|---|---|---|
| API-VOL-A-01 | GET | `/volunteers` | 档案分页（`status` / `qualified` 精确、姓名模糊；按出勤降序） | `adm:volunteer:list` | — |
| API-VOL-A-02 | GET | `/volunteers/{id}` | 档案详情 + 出勤流水分页（`attended_at` 降序，`source` 区分自助 / 补签） | `adm:volunteer:detail` | `41301` |
| API-VOL-A-03 | POST | `/volunteers/{id}/violation` | 记违规（原因必填；`violation_count + 1`，专属资格自动熄灭） | `adm:volunteer:violate` | `41301` / `41304` |
| API-VOL-A-04 | POST | `/volunteers/{id}/blacklist` | 拉黑（原因必填；禁报名 / 停累计 / 资格失效；购票不受影响） | `adm:volunteer:blacklist` | `41301` / `41304` / `41305` |
| API-VOL-A-05 | POST | `/volunteers/{id}/unblacklist` | 解除拉黑（出勤累计保留，等级按累计值恢复，资格重算） | `adm:volunteer:unblacklist` | `41301` / `41305` |

> 权限点种子：`V1__baseline.sql`（DIR 2016 / BUTTON 2236~2243 / MENU 2244~2245，**当前仅绑 SUPER_ADMIN**，角色归属待评审）。
### 4.20 `/app/**` 客户端版本分发（`API-APP-01`，**2026-10-20 新增**）

> 安卓值班台侧载分发用的版本检查。**必须放行**：强制升级要在登录之前生效，
> 否则旧版本客户端会先撞一个跑不通的登录页，看到的是「登录失败」而不是「请升级」。
> 需求与分发口径见 `MOBILE-APP-MVP.md` §8.3 / §11。

| 编号 | 方法 | 路径 | 用途 | 权限 | 优先级 |
|---|---|---|---|---|---|
| API-APP-01 | GET | `/app/version` | 版本检查（最新版 / 最低支持版 / 下载地址 / 是否强制升级） | **放行** | P0 |


> 顺带裁决：志愿者报名项识别走 `signup_item.category = VOLUNTEER`（V2 新增列），出勤累计与建档挂点按此判定。

### 4.21 `/map/**` 地图服务代理（ADM-MAP，**2026-10-28 新增**）

> 管理端 `/event/edit` 的「地图选点」专用。**查询收敛在服务端**：腾讯 LBS 的 WebServiceAPI
> 按次计费、只认 IP 白名单，浏览器直连等于把配额交给任何人；收敛后前端只拿「地址字符串」。
> 渲染瓦片走前端构建变量 `VITE_TENCENT_MAP_KEY`。
>
> ⚠️ **2026-10-29 起与 syhzufang 共用同一把 key**，且该 key 同时开通了 JS API 与 WebServiceAPI，
> 因此前端 `VITE_TENCENT_MAP_KEY` 与后端 `manzhan.map.key` 是**同一个值**，两处均已入库
> （与 syhzufang 的做法一致）。安全边界只能靠腾讯控制台的**域名白名单 + 配额监控**，不靠保密。
>
> **不占用新错误码段**：配置缺失 / 无结果由响应体的 `configured` / `found` 表达 ——
> 管理端全局拦截器对 `code != 0` 一律弹 Message 并中断，若用错误码表达
> 「没配 key」这种常态，运营每次点地图都会弹一次「系统繁忙」。
> 只有经纬度缺失或越界才抛 `40002`。

| 编号 | 方法 | 路径 | 用途 | 权限 | 优先级 |
|---|---|---|---|---|---|
| API-MAP-01 | GET | `/map/geocode?longitude&latitude` | 逆地理编码：坐标 → 城市 / 区县 / 地址 | `adm:event:update` \| `adm:event:create` | P1 |
| API-MAP-02 | GET | `/map/poi?keyword&city&pageSize` | POI 搜索：关键字 → 候选地点（场馆 / 地标） | `adm:event:update` \| `adm:event:create` | P1 |

响应示例（API-MAP-01）：

```json
{ "code": 0, "data": { "configured": true, "found": true, "city": "上海市",
  "district": "青浦区", "address": "上海市青浦区崧泽大道333号",
  "recommend": "崧泽大道333号", "longitude": 121.28897, "latitude": 31.1874 } }
```

- `configured=false`：服务端未配 `manzhan.map.key`。前端隐藏「地址回填 / 地点搜索」，
  **点地图取坐标仍可用**（不阻断保存）。
- `found=false`：key 已配但腾讯无结果 / 超时（日志只打业务码，不打带 key 的 URL）。
- `recommend` 优先回填：腾讯的 `address` 常带「中国上海市」前缀，`recommend` 更像人话。
- 坐标系 **GCJ-02**，与微信 `wx.openLocation` 同源，落库后 C 端可直接导航，不做转换。

### 4.17 分组接口数汇总

| 分组 | 接口总数 | 其中 P0（第 5 章展开） | P1 | P2 |
|---|---:|---:|---:|---:|
| `/auth/**` | 8 | 6 | 2 | 0 |
| `/system/**` | 23 | 18 | 5 | 0 |
| `/event/**` | 14 | 11 | 2 | 1 |
| `/ticket-type/**` | 11 | 8 | 2 | 1 |
| `/order/**` | 6 | 3 | 2 | 1 |
| `/refund/**` | 6 | 6 | 0 | 0 |
| `/verify/**` | 5 | 4 | 1 | 0 |
| `/signup/**` | 13 | 9 | 4 | 0 |
| `/message/**` | 10 | 3 | 5 | 2 |
| `/user/**` | 7 | 3 | 3 | 1 |
| `/marketing/**` | 9 | 0 | 9 | 0 |
| `/report/**` | 8 | 6 | 2 | 0 |
| `/cms/**` | 12 | 2 | 9 | 1 |
| `/dashboard/**`（补充） | 6 | 2 | 4 | 0 |
| `/common/**`（补充） | 5 | 1 | 4 | 0 |
| `/ticket/**`（补充，见 §9.1） | 5 | 4 | 1 | 0 |
| `/pass/**`（补充，见 §4.16） | 1 | 0 | 1 | 0 |
| `/pass-applies/**`（V2 补充，见 §4.18） | 3 | 0 | 3 | 0 |
| `/volunteers/**`（V2 补充，见 §4.19） | 5 | 0 | 5 | 0 |
| `/map/**`（ADM-MAP 补充，见 §4.21） | 2 | 0 | 2 | 0 |
| **合计** | **159** | **86** | **66** | **7** |

> **2026-10-12 口径修订（本轮）**：补登记 5 条**代码已实现**但契约漏登记的接口 ——
> `API-AUTH-09`（`PUT /auth/profile`）、`API-SYS-23`（`GET /system/admins/{id}`）、
> `API-COM-04` / `API-COM-05`（匿名下载与签名 URL）、`API-PASS-01`（`POST /pass/scan`，**新增分组**）。
> 故 `/auth/**` 7 → 8、`/system/**` 22 → 23、`/common/**` 3 → 5、新增 `/pass/**` = 1，
> **合计 144 → 149**，其中 **P1 51 → 56**（5 条全是 P1，P0 / P2 不变）。
> 自洽校验：86 + 56 + 7 = 149 ✅。依据：`P0-P2-EXECUTION-INSTRUCTIONS.md` §3 C2。
>
> ⚠️ **本轮只补文档、不改代码** —— 这 5 条端点在源码里本来就存在，属契约欠登记；
> 若反过来「按契约补实现」会是重复开发。

> 说明：第 5 章按「**P0 逐个展开**」共展开 **82 个接口**（含 `/auth/password` 与 `/user/{id}/realnames` 两个 P0 支撑接口、`/auth/refresh`（`API-AUTH-08`，2026-10-01 补登记入清单），以及 `/common/upload`）；`/ticket/**` 的 **4 个 P0 接口**因原始分组未含该模块，在 **§9.1 以表格形式补充**（未并入第 5 章主体），P0 接口**合计覆盖 86 个**。PRD-admin 的 **43 条 P0 需求全部被覆盖**（覆盖清单见第 9 章）。
>
> **2026-10-01 口径修订**：本表原为 `/auth/**` = 6（其中 P0 = 5）、合计 **143** / P0 **85**、第 5 章展开「**81** 个」。因第 4 章漏登记已有完整契约的 `API-AUTH-08`（`POST /auth/refresh`，第 5 章 `:796`，源码 `AuthController.java:92` 已实现），现补登记为 P0，故 `/auth/**` 改 7 / P0 改 6，**合计 143 → 144**、**P0 85 → 86**，第 5 章展开数 81 → **82**（已按 `#### API-` 标题实际计数复核为 82）。分组接口数与展开数现已自洽。依据：`IMPLEMENTATION-GAP-AUDIT.md` §5.2。

---

## 5. 逐接口详细契约（P0 全展开）

> 通用约定（各接口不再重复）：
> - 路径省略前缀 `/api/admin`；除 `/auth/captcha`、`/auth/login` 外均需 `Authorization: Bearer {jwt}`。
> - 列表接口统一支持 `pageNum`（默认 1）、`pageSize`（默认 20，最大 100），响应 `data` 为 `{list,total,pageNum,pageSize}`。
> - 写接口**均写 `admin_operation_log`**（除显式说明外）；金额字段单位为「分」。
> - 错误码只列该接口**特有**的；通用错误（`40001` 未登录、`40002` 参数不合法、`40021` 越权、`50000` 系统异常）默认全部适用，不再重复。

### 5.0 通用请求参数（列表类接口共用）

| 参数 | 位置 | 类型 | 必填 | 说明 |
|---|---|---|---|---|
| `pageNum` | Query | int | 否 | 页码，默认 1 |
| `pageSize` | Query | int | 否 | 每页条数，默认 20，最大 100 |
| `keyword` | Query | string | 否 | 关键字（各接口含义不同） |
| `startTime` / `endTime` | Query | string | 否 | 时间范围（`yyyy-MM-dd HH:mm:ss`），按 `Asia/Shanghai` 闭区间 |

---

### 5.1 `/auth/**` 认证与身份

#### API-AUTH-01 获取图形验证码

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /auth/captcha` |
| 需求 | ADM-A01 |
| 权限 | 放行（白名单） |
| 前置条件 | 无 |
| 幂等 | 每次生成新 `uuid`，旧验证码作废 |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `uuid` | string | 验证码唯一标识（32 位），登录时随请求回传 |
| `captchaImage` | string | base64 图片（`data:image/png;base64,...`） |
| `expireSeconds` | int | 有效期（秒），默认 300（`admin.captcha_ttl_minutes`） |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "uuid": "8f2a1c0e9b7d4a63b5e1f0c2d3a4b596", "captchaImage": "data:image/png;base64,iVBORw0KGgo...", "expireSeconds": 300 }, "traceId": "b1c2d3e4f5061728" }
```

**错误码**：`50000`

#### API-AUTH-02 管理员登录

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /auth/login` |
| 需求 | ADM-A01 |
| 权限 | 放行（白名单） |
| 前置条件 | 账号 `status = ENABLED`；非锁定状态 |
| 幂等 | 每次登录写 `admin_login_log`；成功后签发新令牌并创建**独立会话**（`sid`），不顶掉同账号既有会话（多端共存） |
| 并发 | 登录失败计数走 Redis `admin:login:fail:{account}` 原子自增 |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `username` | string | 是 | 登录账号（`admin_user.username`） |
| `password` | string | 是 | 明文密码（HTTPS 传输；服务端 BCrypt 校验） |
| `captchaUuid` | string | 是 | 验证码 UUID（API-AUTH-01 返回） |
| `captchaCode` | string | 是 | 用户输入的验证码（校验后立即删除，一次性） |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `token` | string | JWT（claims：`adminId`/`roles`/`perms`/`isSuper`/`sid`/`typ`/`exp`） |
| `tokenType` | string | 固定 `Bearer` |
| `expiresIn` | int | access token 有效期（秒），默认 7200 |
| `refreshToken` | string | 刷新令牌（默认 7 天；登出/改密后失效；用于静默续期，见 API-AUTH-08） |
| `refreshExpiresIn` | int | 刷新令牌有效期（秒），默认 604800 |
| `adminInfo.id` | bigint | 管理员 ID |
| `adminInfo.username` | string | 账号 |
| `adminInfo.nickname` | string | 昵称 |
| `adminInfo.realName` | string | 真实姓名 |
| `adminInfo.avatarUrl` | string | 头像地址 |
| `adminInfo.isSuper` | boolean | 是否超级管理员 |
| `adminInfo.needChangePwd` | boolean | 是否需强制改密（关联 `admin_user.need_change_pwd`） |
| `roles` | array<string> | 角色编码数组，如 `["FINANCE"]` |
| `perms` | array<string> | 权限标识数组，如 `["adm:refund:final-review"]` |
| `menus` | array<object> | 菜单树（登录后直接渲染导航；结构见 API-AUTH-04） |

**请求示例**

```json
{ "username": "finance01", "password": "Abc@123456", "captchaUuid": "8f2a1c0e9b7d4a63b5e1f0c2d3a4b596", "captchaCode": "6K2M" }
```

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": {
    "token": "eyJhbGciOiJIUzI1NiJ9.eyJhZG1pbklkIjoxMDAyfQ.xxx",
    "tokenType": "Bearer",
    "expiresIn": 7200,
    "refreshToken": "eyJhbGciOiJIUzI1NiJ9.eyJ0eXAiOiJSRUZSRVNIXIn0.yyy",
    "refreshExpiresIn": 604800,
    "adminInfo": { "id": 1002, "username": "finance01", "nickname": "财务小李", "realName": "李四", "avatarUrl": "https://oss.../a.png", "isSuper": false, "needChangePwd": false },
    "roles": ["FINANCE"],
    "perms": ["adm:order:view", "adm:refund:view", "adm:refund:first-review", "adm:refund:final-review", "adm:report:sales", "adm:report:reconcile"],
    "menus": [ { "id": 300, "parentId": 0, "menuName": "订单管理", "menuType": "DIR", "routePath": null, "children": [] } ]
  },
  "traceId": "c2d3e4f506172839"
}
```

**错误码**：`40011`（验证码错误/过期）、`40012`（账号或密码错误）、`40013`（账号锁定）、`40014`（账号停用）

#### API-AUTH-03 登出

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /auth/logout` |
| 需求 | ADM-A01 |
| 权限 | 已登录 |
| 幂等 | 幂等：重复登出直接返回成功；仅吊销当前会话（删除 Redis `admin:token:{adminId}:{sid}` 与 `admin:refresh:{adminId}:{sid}`）；写 `admin_login_log`（`login_type=LOGOUT`） |

**请求体**：无

**响应示例**

```json
{ "code": 0, "message": "success", "data": null, "traceId": "d3e4f5061728394a" }
```

**错误码**：`40001`

#### API-AUTH-08 刷新令牌

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /auth/refresh` |
| 权限 | 放行（白名单，凭 refreshToken 鉴权） |
| 幂等 | **不幂等（轮换）**：每次刷新换新 `sid`，旧 access + refresh 一次性作废，旧 refreshToken 复用即 `40015` |
| 限流 | 单 IP 固定窗口 30 次/分钟，超限 `429` |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `refreshToken` | string | 是 | 登录时下发的刷新令牌（JWT，`typ=REFRESH`） |

**响应参数（`data`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `token` | string | 新的 access token |
| `expiresIn` | int | access token 有效期（秒） |
| `refreshToken` | string | 轮换下发的新刷新令牌（前端覆盖旧值） |
| `refreshExpiresIn` | int | 刷新令牌有效期（秒） |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "token": "eyJ...new", "expiresIn": 7200, "refreshToken": "eyJ...rotated", "refreshExpiresIn": 604800 }, "traceId": "e4f5061728394a5b" }
```

**错误码**：`40001`（refreshToken 缺失/格式错误/非法签名，HTTP 401）、`40015`（已过期/已吊销：登出、改密、轮换后旧值复用，HTTP 400）、`429`（频控）

**安全约束**：refreshToken 服务端落 Redis（`admin:refresh:{adminId}:{sid}`）支持吊销；接口按 IP 限流；改密 / 停用 / 重置密码吊销该账号全部会话。

#### API-AUTH-04 获取当前管理员信息与权限集合

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /auth/profile` |
| 需求 | ADM-A01 / ADM-A04 |
| 权限 | 已登录 |
| 前置条件 | 令牌有效 |
| 说明 | 前端刷新页面/路由守卫时调用；`perms` 用于 `v-permission` 指令控制按钮可见性 |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 管理员 ID |
| `username` | string | 账号 |
| `nickname` | string | 昵称 |
| `realName` | string | 真实姓名 |
| `avatarUrl` | string | 头像 |
| `isSuper` | boolean | 是否超管（前端据此放开全部按钮） |
| `roles` | array<string> | 角色编码数组 |
| `perms` | array<string> | 权限标识数组（超管返回 `["*"]`，前端按全量处理） |
| `needChangePwd` | boolean | 是否需强制改密 |
| `menus` | array<object> | 菜单树（仅 `menu_type ∈ {DIR, MENU}` 且 `visible = 1` 且 `status = ENABLED`） |

**菜单节点结构**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 菜单 ID |
| `parentId` | bigint | 父级 ID，0 = 根 |
| `menuName` | string | 菜单名称 |
| `menuType` | string | `DIR` / `MENU` |
| `routePath` | string | 前端路由路径 |
| `component` | string | 前端组件路径 |
| `icon` | string | 图标 |
| `sort` | int | 排序 |
| `children` | array<object> | 子节点（递归） |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": {
    "id": 1005, "username": "verifier01", "nickname": "核销员A", "realName": "王五", "avatarUrl": null,
    "isSuper": false, "roles": ["VERIFIER"], "perms": ["adm:verify:scan", "adm:verify:view"], "needChangePwd": false,
    "menus": [ { "id": 400, "parentId": 0, "menuName": "核销管理", "menuType": "DIR", "routePath": null, "component": null, "icon": "scan", "sort": 1, "children": [ { "id": 401, "parentId": 400, "menuName": "核销台", "menuType": "MENU", "routePath": "/verify/scan", "component": "verify/Scan", "icon": "qrcode", "sort": 1, "children": [] } ] } ]
  },
  "traceId": "e4f5061728394a5b"
}
```

**错误码**：`40001`

#### API-AUTH-05 修改本人密码

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `PUT /auth/password` |
| 需求 | ADM-A02 |
| 权限 | 已登录 |
| 前置条件 | 旧密码正确；新密码满足复杂度（≥8 位，含字母+数字） |
| 幂等 | 非幂等（密码变更属状态变更）；成功后清空 `need_change_pwd`，**当前令牌保留**，其他会话令牌失效 |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `oldPassword` | string | 是 | 旧密码明文 |
| `newPassword` | string | 是 | 新密码明文（BCrypt 入库） |

**响应示例**

```json
{ "code": 0, "message": "success", "data": null, "traceId": "f5061728394a5b6c" }
```

**错误码**：`40002`（新密码复杂度不足）、`40012`（旧密码错误）

#### API-AUTH-10 在线设备（会话）列表

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /auth/sessions` |
| 需求 | ADM-A01 / 安卓值班台（`MOBILE-APP-MVP.md` §8.2） |
| 权限 | 仅登录（**操作自己**，与 `PUT /auth/password` 同口径，无 `@PreAuthorize`） |
| 幂等 | 幂等（只读） |
| 说明 | 「我的 · 设备会话」页数据源；`adminId` 一律取当前登录态，**不接受**外部传入 |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `list` | array<object> | 会话列表；**当前会话排第一**，其余按「最近活跃」倒序 |
| `total` | int | 有效会话总数（= `list.length`） |

**`list[]` 元素**

| 字段 | 类型 | 说明 |
|---|---|---|
| `sid` | string | 会话 id（远程下线时作路径参数回传） |
| `deviceId` | string \| null | 客户端生成的持久设备标识（随 `X-Device-Id` 上报；Web 端/改造前的旧会话为 `null`） |
| `deviceName` | string \| null | 设备展示名（`X-Device-Name`，如 `Xiaomi 14 · Android 15`） |
| `ip` | string | 登录 IP |
| `loginAt` | string | **首次**登录时间 `yyyy-MM-dd HH:mm:ss`（refresh 轮换不重置） |
| `lastSeenAt` | string | 最近一次请求时间（由 `touchAccess` 顺带刷新） |
| `current` | boolean | 是否当前会话 |

**响应示例**

```json
{ "code": 0, "message": "success",
  "data": { "total": 2, "list": [
    { "sid": "45db1391-…", "deviceId": "a1b2…", "deviceName": "Xiaomi 14 · Android 15", "ip": "10.0.0.5", "loginAt": "2026-10-20 09:12:00", "lastSeenAt": "2026-10-20 11:28:00", "current": true },
    { "sid": "c055381a-…", "deviceId": "9f8e…", "deviceName": "Redmi K70 · Android 15", "ip": "10.0.0.9", "loginAt": "2026-10-20 08:40:00", "lastSeenAt": "2026-10-20 10:02:00", "current": false } ] },
  "traceId": "a1b2c3d4e5f60718" }
```

**错误码**：`40001`

#### API-AUTH-11 吊销指定会话（远程下线）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `DELETE /auth/sessions/{sid}` |
| 需求 | ADM-A01 / 安卓值班台 |
| 权限 | 仅登录（操作自己） |
| 幂等 | **幂等**：目标 sid 已失效或不属于当前账号 → 仍返回 200（`revoked=false`） |
| 边界 | **不踢自己** → `40002`（提示走 `POST /auth/logout`）；`sid` 为空 → `40075` |
| 效果 | 该设备下次请求收到 `40015`（access/refresh/meta 一并删除） |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `revoked` | boolean | 是否真的吊销了一个活着的会话（`false` = 幂等空操作） |

**错误码**：`40001`、`40002`（踢自己）、`40075`（sid 非法/为空）

#### API-AUTH-12 吊销其他所有会话

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `DELETE /auth/sessions` |
| 需求 | ADM-A01 / 安卓值班台（「退出其他所有设备」） |
| 权限 | 仅登录（操作自己） |
| 幂等 | 幂等（本来就只有一台时返回 `revoked=0`） |
| 说明 | **保留当前会话**；不触碰其他账号 |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `revoked` | int | 实际吊销数量（客户端据此提示「已下线 N 台设备」） |

**错误码**：`40001`

---

### 5.2 `/system/**` 系统管理

#### API-SYS-01 管理员账号列表

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /system/admins` |
| 需求 | ADM-A02 |
| 权限 | `adm:system:admin:list` |
| 前置条件 | 无 |

**Query 参数**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `keyword` | string | 否 | 账号/昵称模糊 |
| `status` | string | 否 | `ENABLED` / `DISABLED` / `LOCKED` |
| `roleId` | bigint | 否 | 按角色过滤 |
| `pageNum` / `pageSize` | int | 否 | 分页 |

**响应字段（`list` 元素）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 管理员 ID |
| `username` | string | 账号 |
| `nickname` | string | 昵称 |
| `realName` | string | 真实姓名 |
| `phone` | string | 手机号（**管理端账号，按需返回**） |
| `email` | string | 邮箱 |
| `status` | string | `admin_user.status` |
| `isSuper` | boolean | 是否超管 |
| `roles` | array<object> | `[{id, roleCode, roleName}]` |
| `lastLoginTime` | string | 最近登录时间 |
| `lastLoginIp` | string | 最近登录 IP |
| `needChangePwd` | boolean | 是否强制改密 |
| `createdAt` | string | 创建时间 |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ { "id": 1002, "username": "finance01", "nickname": "财务小李", "realName": "李四", "phone": "13800000001", "email": "fin@ex.com", "status": "ENABLED", "isSuper": false, "roles": [ { "id": 5, "roleCode": "FINANCE", "roleName": "财务" } ], "lastLoginTime": "2026-09-28 09:12:03", "lastLoginIp": "10.0.0.8", "needChangePwd": false, "createdAt": "2026-08-01 10:00:00" } ], "total": 1, "pageNum": 1, "pageSize": 20 },
  "traceId": "061728394a5b6c7d"
}
```

**错误码**：`40021`

#### API-SYS-02 新增管理员

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /system/admins` |
| 需求 | ADM-A02 |
| 权限 | `adm:system:admin:create` |
| 前置条件 | `username` 全局唯一；角色存在 |
| 幂等 | 非幂等；支持 `X-Idempotency-Key` 防重复提交 |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `username` | string | 是 | 登录账号，唯一（`uk`） |
| `password` | string | 是 | 初始密码（BCrypt 入库） |
| `nickname` | string | 是 | 昵称 |
| `realName` | string | 否 | 真实姓名 |
| `phone` | string | 否 | 手机号 |
| `email` | string | 否 | 邮箱 |
| `remark` | string | 否 | 备注 |
| `roleIds` | array<bigint> | 是 | 角色 ID 列表（写入 `admin_user_role`） |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 新建管理员 ID |

**请求示例**

```json
{ "username": "verifier02", "password": "Init@123456", "nickname": "核销员B", "realName": "赵六", "phone": "13800000002", "email": null, "remark": "临时志愿者", "roleIds": [6] }
```

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "id": 1010 }, "traceId": "1728394a5b6c7d8e" }
```

**错误码**：`40063`（用户名已存在）、`40050`（角色不存在）

#### API-SYS-03 编辑管理员

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `PUT /system/admins/{id}` |
| 需求 | ADM-A02 |
| 权限 | `adm:system:admin:update` |
| 前置条件 | 账号存在；`username` **不可修改** |
| 并发 | 需回传 `version`，冲突返回 `50001` |

**Path 参数**：`id`（bigint，管理员 ID）

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `nickname` | string | 是 | 昵称 |
| `realName` | string | 否 | 真实姓名 |
| `phone` | string | 否 | 手机号 |
| `email` | string | 否 | 邮箱 |
| `remark` | string | 否 | 备注 |
| `version` | bigint | 是 | 乐观锁版本 |

**响应示例**

```json
{ "code": 0, "message": "success", "data": null, "traceId": "28394a5b6c7d8e9f" }
```

**错误码**：`40050`（账号不存在）、`50001`（并发冲突）

#### API-SYS-04 启用 / 停用管理员

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `PUT /system/admins/{id}/status` |
| 需求 | ADM-A02 |
| 权限 | `adm:system:admin:status` |
| 前置条件 | 不允许停用**超级管理员自身**；停用后**立即失效在线令牌**（删除 Redis `admin:token:{id}`） |
| 幂等 | 幂等（重复设置同一状态返回成功） |

**Path 参数**：`id`（bigint）

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `status` | string | 是 | `ENABLED` / `DISABLED` |
| `reason` | string | 否 | 停用原因（停用时建议填写） |

**响应示例**

```json
{ "code": 0, "message": "success", "data": null, "traceId": "394a5b6c7d8e9f0a" }
```

**错误码**：`40064`（不允许停用超管/自身）、`40050`

#### API-SYS-05 重置管理员密码

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `PUT /system/admins/{id}/password` |
| 需求 | ADM-A02 |
| 权限 | `adm:system:admin:password` |
| 前置条件 | 非超管自身可重置（超管自身走 API-AUTH-05） |
| 幂等 | 非幂等；成功后该账号在线令牌失效 |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `newPassword` | string | 是 | 新密码 |
| `needChangePwd` | boolean | 否 | 是否强制下次登录改密，默认 `true`（写入 `admin_user.need_change_pwd`） |

**响应示例**

```json
{ "code": 0, "message": "success", "data": null, "traceId": "4a5b6c7d8e9f0a1b" }
```

**错误码**：`40050`、`40064`

#### API-SYS-06 分配管理员角色

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `PUT /system/admins/{id}/roles` |
| 需求 | ADM-A02 |
| 权限 | `adm:system:admin:role` |
| 前置条件 | 角色 ID 均存在且 `status = ENABLED`；**不允许移除超管角色导致其无系统管理权限** |
| 幂等 | 幂等（全量覆盖 `admin_user_role`） |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `roleIds` | array<bigint> | 是 | 角色 ID 列表（全量覆盖，传空数组 = 清空角色） |

**响应示例**

```json
{ "code": 0, "message": "success", "data": null, "traceId": "5b6c7d8e9f0a1b2c" }
```

**错误码**：`40050`（角色不存在）、`40064`

#### API-SYS-07 角色列表

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /system/roles` |
| 需求 | ADM-A03 |
| 权限 | `adm:system:role:list` |

**Query**：`keyword`（角色名/编码）、`status`、`pageNum`、`pageSize`

**响应字段（`list` 元素）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 角色 ID |
| `roleCode` | string | 角色编码（`SUPER_ADMIN`/`OPERATOR`/`AUDITOR`/`FINANCE`/`VERIFIER`/`VIEWER`） |
| `roleName` | string | 角色名称 |
| `description` | string | 描述 |
| `dataScope` | string | 数据范围（本期固定 `ALL`） |
| `status` | string | `common.enable_status` |
| `isSystem` | boolean | 是否系统内置 |
| `userCount` | int | 关联账号数 |
| `createdAt` | string | 创建时间 |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ { "id": 5, "roleCode": "FINANCE", "roleName": "财务", "description": "订单查询/退款复核/对账报表", "dataScope": "ALL", "status": "ENABLED", "isSystem": true, "userCount": 2, "createdAt": "2026-07-01 00:00:00" } ], "total": 6, "pageNum": 1, "pageSize": 20 },
  "traceId": "6c7d8e9f0a1b2c3d"
}
```

**错误码**：`40021`

#### API-SYS-08 新增角色

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /system/roles` |
| 需求 | ADM-A03 |
| 权限 | `adm:system:role:create` |
| 前置条件 | `roleCode` 与 `roleName` 唯一 |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `roleCode` | string | 是 | 角色编码（唯一，大写字母+下划线） |
| `roleName` | string | 是 | 角色名称（唯一） |
| `description` | string | 否 | 描述 |
| `sort` | int | 否 | 排序，默认 0 |
| `status` | string | 否 | `ENABLED` / `DISABLED`，默认 `ENABLED` |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "id": 12 }, "traceId": "7d8e9f0a1b2c3d4e" }
```

**错误码**：`40060`（角色编码/名称已存在）

#### API-SYS-09 编辑角色

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `PUT /system/roles/{id}` |
| 需求 | ADM-A03 |
| 权限 | `adm:system:role:update` |
| 前置条件 | 系统内置角色的 `roleCode` 不可修改 |
| 并发 | 需回传 `version` |

**请求体**：`roleName`、`description`、`sort`、`status`、`version`

**响应示例**

```json
{ "code": 0, "message": "success", "data": null, "traceId": "8e9f0a1b2c3d4e5f" }
```

**错误码**：`40050`、`40060`、`50001`

#### API-SYS-10 删除角色

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `DELETE /system/roles/{id}` |
| 需求 | ADM-A03 |
| 权限 | `adm:system:role:delete` |
| 前置条件 | 角色未被任何账号引用；非系统内置角色 |

**响应示例**

```json
{ "code": 0, "message": "success", "data": null, "traceId": "9f0a1b2c3d4e5f60" }
```

**错误码**：`40061`（角色已被账号引用）、`40062`（系统内置角色不可删除）、`40050`

#### API-SYS-11 查询角色已绑定权限点

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /system/roles/{id}/menus` |
| 需求 | ADM-A03 |
| 权限 | `adm:system:role:list` |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `menuIds` | array<bigint> | 已绑定的菜单/权限点 ID 集合（前端菜单树回显勾选态） |
| `isSystem` | boolean | 是否系统内置（内置超管角色返回全量且禁编辑） |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "menuIds": [400, 401, 402, 403], "isSystem": false }, "traceId": "0a1b2c3d4e5f6071" }
```

**错误码**：`40050`

#### API-SYS-12 绑定 / 解绑角色菜单权限

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `PUT /system/roles/{id}/menus` |
| 需求 | ADM-A03 |
| 权限 | `adm:system:role:menu` |
| 前置条件 | 非系统内置角色（超管角色权限不可改）；菜单 ID 均存在 |
| 幂等 | 幂等（全量覆盖 `admin_role_menu`）；**权限变更后已登录用户下次请求即生效**（清理对应账号 Redis 权限缓存） |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `menuIds` | array<bigint> | 是 | 菜单/权限点 ID 全量列表 |

**响应示例**

```json
{ "code": 0, "message": "success", "data": null, "traceId": "1b2c3d4e5f607182" }
```

**错误码**：`40062`（系统内置角色不可改权限）、`40050`

#### API-SYS-13 菜单 / 权限树

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /system/menus` |
| 需求 | ADM-A04 |
| 权限 | `adm:system:menu:list` |

**Query**：`keyword`（菜单名/权限标识）、`menuType`、`status`（可选，不传返回全量树）

**响应字段（树节点）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 菜单 ID |
| `parentId` | bigint | 父级 ID，0 = 根 |
| `menuName` | string | 菜单名称 |
| `menuType` | string | `DIR` / `MENU` / `BUTTON`（`admin_menu.menu_type`） |
| `routePath` | string | 路由路径（`MENU` 必填） |
| `component` | string | 组件路径 |
| `permCode` | string | 权限标识（`adm:{模块}:{动作}`），`BUTTON` 必填，全局唯一 |
| `icon` | string | 图标 |
| `sort` | int | 排序 |
| `visible` | boolean | 是否可见 |
| `status` | string | `common.enable_status` |
| `children` | array<object> | 子节点（递归） |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": [ { "id": 100, "parentId": 0, "menuName": "退款审批", "menuType": "MENU", "routePath": "/refund/apply", "component": "refund/Apply", "permCode": "adm:refund:view", "icon": "audit", "sort": 1, "visible": true, "status": "ENABLED", "children": [ { "id": 101, "parentId": 100, "menuName": "初审", "menuType": "BUTTON", "routePath": null, "component": null, "permCode": "adm:refund:first-review", "icon": null, "sort": 1, "visible": true, "status": "ENABLED", "children": [] } ] } ],
  "traceId": "2c3d4e5f60718293"
}
```

**错误码**：`40021`

#### API-SYS-14 新增菜单 / 权限点

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /system/menus` |
| 需求 | ADM-A04 |
| 权限 | `adm:system:menu:create` |
| 前置条件 | `permCode` 全局唯一（`uk_admin_menu_perm`）；父菜单存在 |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `parentId` | bigint | 是 | 父级 ID（0 = 根） |
| `menuName` | string | 是 | 菜单名称 |
| `menuType` | string | 是 | `DIR` / `MENU` / `BUTTON` |
| `routePath` | string | 否 | `MENU` 必填 |
| `component` | string | 否 | 组件路径 |
| `permCode` | string | 否 | 权限标识（`BUTTON` 必填），格式 `adm:{模块}:{动作}` |
| `icon` | string | 否 | 图标 |
| `sort` | int | 否 | 排序，默认 0 |
| `visible` | boolean | 否 | 是否可见，默认 `true` |
| `status` | string | 否 | 默认 `ENABLED` |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "id": 205 }, "traceId": "3d4e5f60718293a4" }
```

**错误码**：`40065`（权限标识已存在）、`40002`（类型与字段不匹配）

#### API-SYS-15 编辑菜单 / 权限点

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `PUT /system/menus/{id}` |
| 需求 | ADM-A04 |
| 权限 | `adm:system:menu:update` |
| 前置条件 | 菜单存在；`permCode` 变更需唯一 |
| 并发 | 支持拖拽排序：同接口可只传 `parentId` + `sort` |

**请求体**：同 API-SYS-14 字段（`id` 在路径），另加 `version`

**响应示例**

```json
{ "code": 0, "message": "success", "data": null, "traceId": "4e5f60718293a4b5" }
```

**错误码**：`40050`、`40065`

#### API-SYS-16 删除菜单 / 权限点

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `DELETE /system/menus/{id}` |
| 需求 | ADM-A04 |
| 权限 | `adm:system:menu:delete` |
| 前置条件 | 无子节点；未被任何角色引用 |

**响应示例**

```json
{ "code": 0, "message": "success", "data": null, "traceId": "5f60718293a4b5c6" }
```

**错误码**：`40066`（存在子节点）、`40067`（被角色引用）、`40050`

#### API-SYS-17 操作日志列表

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /system/op-logs` |
| 需求 | ADM-A05 |
| 权限 | `adm:system:log:view` |
| 说明 | 日志**不可删除**，仅归档 |

**Query 参数**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `adminUserId` | bigint | 否 | 操作人 ID |
| `adminUsername` | string | 否 | 操作人账号（模糊） |
| `module` | string | 否 | 模块 |
| `action` | string | 否 | 动作 |
| `result` | string | 否 | `SUCCESS` / `FAIL` |
| `targetType` | string | 否 | 对象类型 |
| `targetId` | string | 否 | 对象主键 |
| `startTime` / `endTime` | string | 否 | 操作时间范围 |
| `pageNum` / `pageSize` | int | 否 | 分页 |

**响应字段（`list` 元素）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 日志 ID |
| `adminUserId` | bigint | 操作人 ID |
| `adminUsername` | string | 操作人账号快照 |
| `module` | string | 模块 |
| `action` | string | 动作 |
| `permCode` | string | 命中权限标识 |
| `targetType` | string | 操作对象类型 |
| `targetId` | string | 操作对象主键 |
| `result` | string | `SUCCESS` / `FAIL` |
| `ip` | string | 操作 IP |
| `duration` | int | 耗时（毫秒） |
| `operateTime` | string | 操作时间 |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ { "id": 90001, "adminUserId": 1002, "adminUsername": "finance01", "module": "退款审批", "action": "复核通过", "permCode": "adm:refund:final-review", "targetType": "refund_apply", "targetId": "88123", "result": "SUCCESS", "ip": "10.0.0.8", "duration": 132, "operateTime": "2026-09-28 14:03:21" } ], "total": 1, "pageNum": 1, "pageSize": 20 },
  "traceId": "60718293a4b5c6d7"
}
```

**错误码**：`40021`

#### API-SYS-18 操作日志详情（前后值对比）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /system/op-logs/{id}` |
| 需求 | ADM-A05 |
| 权限 | `adm:system:log:view` |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 日志 ID |
| `adminUserId` / `adminUsername` | bigint/string | 操作人 |
| `module` / `action` / `permCode` | string | 模块/动作/权限 |
| `requestMethod` / `requestUrl` | string | 请求方法与地址 |
| `requestParams` | string | 请求参数 JSON（**敏感字段已脱敏**） |
| `beforeValue` | string | 修改前值 JSON（规范见附录 D） |
| `afterValue` | string | 修改后值 JSON |
| `targetType` / `targetId` | string | 操作对象 |
| `result` / `errorMsg` | string | 结果与异常摘要 |
| `ip` / `userAgent` | string | IP 与 UA |
| `duration` | int | 耗时（毫秒） |
| `operateTime` | string | 操作时间 |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": {
    "id": 90001, "adminUserId": 1002, "adminUsername": "finance01", "module": "退款审批", "action": "复核通过", "permCode": "adm:refund:final-review",
    "requestMethod": "POST", "requestUrl": "/api/admin/refund/88123/final-review",
    "requestParams": "{\"refundId\":88123,\"approved\":true,\"opinion\":\"同意退款\"}",
    "beforeValue": "{\"status\":\"FIRST_APPROVED\"}",
    "afterValue": "{\"status\":\"APPROVED\",\"finalReviewerId\":1002,\"finalReviewTime\":\"2026-09-28 14:03:21\"}",
    "targetType": "refund_apply", "targetId": "88123", "result": "SUCCESS", "errorMsg": null, "ip": "10.0.0.8", "userAgent": "Mozilla/5.0 (Windows NT 10.0) Chrome/128", "duration": 132, "operateTime": "2026-09-28 14:03:21"
  },
  "traceId": "718293a4b5c6d7e8"
}
```

**错误码**：`40050`

---

### 5.3 `/event/**` 活动管理

#### API-EVT-01 活动列表

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /event/list` |
| 需求 | ADM-C01 |
| 权限 | `adm:event:view` |
| 业务规则 | BR 3.5.2（状态枚举）、BR-VAL-046 |

**Query 参数**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `keyword` | string | 否 | 活动标题模糊 |
| `status` | string | 否 | `DRAFT` / `PENDING_REVIEW` / `ON_SALE` / `OFF_SHELF` / `FINISHED` |
| `eventType` | string | 否 | `TICKET` / `SIGNUP` / `MIXED` |
| `city` | string | 否 | 城市 |
| `startTime` / `endTime` | string | 否 | 活动开始时间范围 |
| `pageNum` / `pageSize` | int | 否 | 分页 |

**响应字段（`list` 元素）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 活动 ID |
| `title` | string | 活动标题 |
| `subtitle` | string | 副标题 |
| `coverUrl` | string | 封面图 |
| `eventType` | string | 活动类型 |
| `startTime` / `endTime` | string | 活动起止时间 |
| `city` / `venue` | string | 城市 / 场馆 |
| `status` | string | `event.status` |
| `publishTime` / `offShelfTime` | string | 上/下架时间 |
| `sort` | int | 排序 |
| `sessionCount` | int | 场次数量 |
| `ticketTypeCount` | int | 票种数量 |
| `soldCount` | int | 已售票数（聚合，可空） |
| `viewCount` | int | 浏览量 |
| `createdAt` | string | 创建时间 |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ { "id": 2001, "title": "2026 国庆漫展", "subtitle": "双日狂欢", "coverUrl": "https://oss.../cover.jpg", "eventType": "TICKET", "startTime": "2026-10-01 09:00:00", "endTime": "2026-10-02 18:00:00", "city": "上海", "venue": "国家会展中心", "status": "ON_SALE", "publishTime": "2026-09-10 12:00:00", "offShelfTime": null, "sort": 100, "sessionCount": 2, "ticketTypeCount": 4, "soldCount": 8321, "viewCount": 45210, "createdAt": "2026-09-01 10:00:00" } ], "total": 1, "pageNum": 1, "pageSize": 20 },
  "traceId": "8293a4b5c6d7e8f9"
}
```

**错误码**：`40021`

#### API-EVT-02 活动详情

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /event/{id}` |
| 需求 | ADM-C01 |
| 权限 | `adm:event:view` |

**Path 参数**：`id`（bigint，活动 ID）

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 活动 ID |
| `title` / `subtitle` | string | 标题 / 副标题 |
| `coverUrl` | string | 封面图 |
| `eventType` | string | 活动类型 |
| `startTime` / `endTime` | string | 起止时间 |
| `city` / `venue` / `address` | string | 城市 / 场馆 / 详细地址 |
| `longitude` / `latitude` | decimal | 经纬度 |
| `area` | string | 展馆面积 |
| `detailRich` | string | 富文本详情 HTML |
| `ruleTips` | string | 规则提示条文案 |
| `announcement` | string | 活动级公告 |
| `status` | string | `event.status` |
| `publishTime` / `offShelfTime` | string | 上/下架时间 |
| `sort` | int | 排序 |
| `remark` | string | 内部备注 |
| `sessions` | array<object> | 场次摘要列表（见 API-EVT-08 字段） |
| `ticketTypes` | array<object> | 票种摘要列表（见 API-TT-02 字段） |
| `createdAt` / `updatedAt` | string | 创建/更新时间 |
| `version` | bigint | 乐观锁版本（编辑回传） |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "id": 2001, "title": "2026 国庆漫展", "subtitle": "双日狂欢", "coverUrl": "https://oss.../cover.jpg", "eventType": "TICKET", "startTime": "2026-10-01 09:00:00", "endTime": "2026-10-02 18:00:00", "city": "上海", "venue": "国家会展中心", "address": "上海市青浦区崧泽大道333号", "longitude": 121.3003000, "latitude": 31.1956000, "area": "20000㎡", "detailRich": "<p>活动详情...</p>", "ruleTips": "按天购票，请选择入场日期", "announcement": "10月1日 09:00 开馆", "status": "ON_SALE", "publishTime": "2026-09-10 12:00:00", "offShelfTime": null, "sort": 100, "remark": "重点活动", "sessions": [], "ticketTypes": [], "createdAt": "2026-09-01 10:00:00", "updatedAt": "2026-09-10 12:00:00", "version": 3 },
  "traceId": "93a4b5c6d7e8f90a"
}
```

**错误码**：`40050`

#### API-EVT-03 新增活动

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /event` |
| 需求 | ADM-C01 / ADM-C03 |
| 权限 | `adm:event:create` |
| 前置条件 | 标题、时间、地点必填；`end_time > start_time` |
| 幂等 | 非幂等；支持 `X-Idempotency-Key` |
| 说明 | 新建活动为 `DRAFT`；封面/富文本图片先用 API-COM-01 上传，再回传 URL |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `title` | string | 是 | 活动标题（≤128） |
| `subtitle` | string | 否 | 副标题 |
| `coverUrl` | string | 是 | 封面图 URL |
| `eventType` | string | 是 | `TICKET` / `SIGNUP` / `MIXED` |
| `startTime` | string | 是 | 活动开始时间 |
| `endTime` | string | 是 | 活动结束时间 |
| `city` | string | 否 | 城市 |
| `venue` | string | 否 | 场馆名称 |
| `address` | string | 否 | 详细地址 |
| `longitude` / `latitude` | decimal | 否 | 经纬度 |
| `area` | string | 否 | 展馆面积 |
| `detailRich` | string | 否 | 富文本 HTML |
| `ruleTips` | string | 否 | 规则提示条 |
| `announcement` | string | 否 | 活动公告 |
| `sort` | int | 否 | 排序，默认 0 |
| `remark` | string | 否 | 内部备注 |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "id": 2002, "status": "DRAFT" }, "traceId": "a4b5c6d7e8f90a1b" }
```

**错误码**：`41018`（必填缺失）、`41021`（时间非法）

#### API-EVT-04 编辑活动

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `PUT /event/{id}` |
| 需求 | ADM-C01 / ADM-C03 |
| 权限 | `adm:event:update` |
| 前置条件 | 活动存在；`FINISHED` 状态**不可编辑**（终态，可用活动复制） |
| 并发 | 需回传 `version`，冲突 `50001` |

**Path 参数**：`id`（bigint）

**请求体**：同 API-EVT-03 字段，另加 `version`（bigint，必填）

> **★ 整表单全量提交语义（2026-10-28 补充）**：本接口不是局部更新，
> `longitude` / `latitude` 传 `null`（或省略这两个键）即**清除坐标** ——
> MyBatis-Plus 的 `NOT_NULL` 策略会静默跳过 null 字段，故 `EventService#updateEvent`
> 在 `updateById` 成功后另补一条显式 `SET longitude = NULL, latitude = NULL`
> （顺序不可颠倒：先补 UPDATE 会因 version 已被 +1 而必冲突 `50001`）。
> 管理端因此可以在表单里「清除坐标」；**将来若新增局部更新端点，必须绕开该方法**，
> 否则一个「只改标题」的请求会把坐标一起抹掉。

**响应示例**

```json
{ "code": 0, "message": "success", "data": null, "traceId": "b5c6d7e8f90a1b2c" }
```

**错误码**：`40050`、`41020`（`FINISHED` 不可编辑）、`41021`、`50001`

#### API-EVT-05 删除活动

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `DELETE /event/{id}` |
| 需求 | ADM-C01 |
| 权限 | `adm:event:delete` |
| 前置条件 | 活动**无关联订单且无票种**（存在则拒绝，仅允许下架）；逻辑删除（`deleted = 1`） |
| 幂等 | 幂等（重复删除返回成功） |

**响应示例**

```json
{ "code": 0, "message": "success", "data": null, "traceId": "c6d7e8f90a1b2c3d" }
```

**错误码**：`41016`（已产生订单/票种不可删除）、`40050`

#### API-EVT-06 活动上架

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /event/{id}/publish` |
| 需求 | ADM-C02 |
| 权限 | `adm:event:publish` |
| 前置条件 | 至少 **1 个场次** 且 **1 个票种**；状态为 `DRAFT`（免审开关开启）或 `PENDING_REVIEW`（审核通过）；`OFF_SHELF → ON_SALE` 重新上架需活动未结束 |
| 幂等 | 幂等（已是 `ON_SALE` 直接返回成功） |
| 副作用 | `status = ON_SALE`，`publish_time = now`；C 端活动列表可见 |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `reason` | string | 否 | 上架备注（可选） |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "id": 2001, "status": "ON_SALE", "publishTime": "2026-09-28 14:10:00" }, "traceId": "d7e8f90a1b2c3d4e" }
```

**错误码**：`41011`（未配场次/票种无法上架）、`41020`（状态不允许）、`40050`

#### API-EVT-07 活动下架

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /event/{id}/off-shelf` |
| 需求 | ADM-C02 |
| 权限 | `adm:event:publish` |
| 前置条件 | 状态为 `ON_SALE` |
| 幂等 | 幂等 |
| 副作用 | `status = OFF_SHELF`，`off_shelf_time = now`；**已有票券仍可核销**（BR 3.5.3） |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `reason` | string | 是 | 下架原因（必填，留痕） |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "id": 2001, "status": "OFF_SHELF" }, "traceId": "e8f90a1b2c3d4e5f" }
```

**错误码**：`40002`（未填原因）、`41020`、`40050`

#### API-EVT-08 场次列表

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /event/{id}/sessions` |
| 需求 | ADM-C04 |
| 权限 | `adm:event:view` |

**响应字段（`list` 元素，对应 `event_session`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 场次 ID |
| `eventId` | bigint | 活动 ID |
| `sessionName` | string | 场次名称 |
| `sessionDate` | string | 场次日期（`yyyy-MM-dd`） |
| `startTime` / `endTime` | string | 场次起止时间 |
| `capacity` | int | 容量上限（未配置返回 `null`） |
| `checkinRule` | string | `DATE_MATCH` / `TIME_WINDOW` / `ANY_TIME` |
| `checkinStartTime` / `checkinEndTime` | string | 检票时间窗（`TIME_WINDOW`） |
| `entryLimitDefault` | int | 默认入场次数上限 |
| `status` | string | `ENABLED` / `DISABLED` |
| `sort` | int | 排序 |
| `soldCount` | int | 已售数量（聚合） |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ { "id": 3001, "eventId": 2001, "sessionName": "10月1日", "sessionDate": "2026-10-01", "startTime": "2026-10-01 09:00:00", "endTime": "2026-10-01 18:00:00", "capacity": 30000, "checkinRule": "TIME_WINDOW", "checkinStartTime": "2026-10-01 08:00:00", "checkinEndTime": "2026-10-01 17:00:00", "entryLimitDefault": 1, "status": "ENABLED", "sort": 1, "soldCount": 5200 } ], "total": 1, "pageNum": 1, "pageSize": 20 },
  "traceId": "f90a1b2c3d4e5f60"
}
```

**错误码**：`40050`

#### API-EVT-09 新增场次

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /event/{id}/sessions` |
| 需求 | ADM-C04 |
| 权限 | `adm:event:session` |
| 前置条件 | 活动存在；`(event_id, session_date, session_name)` 唯一；`end_time > start_time`；`capacity` 可空（缺失时报表显示「待配置」） |
| 幂等 | 非幂等 |

**Path 参数**：`id`（bigint，活动 ID）

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `sessionName` | string | 是 | 场次名称 |
| `sessionDate` | string | 是 | 场次日期 `yyyy-MM-dd` |
| `startTime` / `endTime` | string | 否 | 场次起止时间（跨天允许，展示「次日」） |
| `capacity` | int | 否 | 容量上限 |
| `checkinRule` | string | 否 | 默认 `DATE_MATCH` |
| `checkinStartTime` / `checkinEndTime` | string | 否 | `TIME_WINDOW` 时必填 |
| `entryLimitDefault` | int | 否 | 默认 1 |
| `sort` | int | 否 | 排序 |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "id": 3002 }, "traceId": "0a1b2c3d4e5f6071" }
```

**错误码**：`41014`（日期+名称重复）、`40002`

#### API-EVT-10 编辑场次

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `PUT /event/sessions/{sessionId}` |
| 需求 | ADM-C04 |
| 权限 | `adm:event:session` |
| 前置条件 | 场次存在；已产生订单的场次**允许改容量与检票规则**，不允许改 `session_date`（会破坏已售票券校验） |
| 并发 | 支持 `X-Idempotency-Key` |

**Path 参数**：`sessionId`（bigint）

**请求体**：同 API-EVT-09 字段（不含 `session_date`）

**响应示例**

```json
{ "code": 0, "message": "success", "data": null, "traceId": "1b2c3d4e5f607182" }
```

**错误码**：`40050`、`41015`（有订单时禁止改日期，返回时可附提示）

#### API-EVT-11 删除 / 停用场次

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `DELETE /event/sessions/{sessionId}` |
| 需求 | ADM-C04 |
| 权限 | `adm:event:session` |
| 前置条件 | 未产生订单 → 逻辑删除；已产生订单 → **拒绝删除，改为停用**（`status = DISABLED`） |
| 幂等 | 幂等 |

**Query / Body 参数**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `forceDisable` | boolean | 否 | `true` 时对已产生订单的场次执行停用而非删除 |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "action": "DISABLED" }, "traceId": "2c3d4e5f60718293" }
```

**错误码**：`41015`（有订单，仅可停用；未传 `forceDisable` 时触发）、`40050`

---

### 5.4 `/ticket-type/**` 票种管理

#### API-TT-01 票种列表

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /ticket-type/list` |
| 需求 | ADM-D01 |
| 权限 | `adm:tickettype:view` |

**Query 参数**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `eventId` | bigint | 否 | 按活动过滤 |
| `sessionId` | bigint | 否 | 按场次过滤 |
| `keyword` | string | 否 | 票种名模糊 |
| `status` | string | 否 | `DRAFT` / `ON_SALE` / `OFF_SHELF` / `SOLD_OUT` |
| `ticketCategory` | string | 否 | `NORMAL` / `VIP` |
| `pageNum` / `pageSize` | int | 否 | 分页 |

**响应字段（`list` 元素，对应 `ticket_type`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 票种 ID |
| `eventId` / `eventTitle` | bigint/string | 所属活动 |
| `sessionId` / `sessionName` | bigint/string | 绑定场次（`null` = 通用票） |
| `sessionBindType` | string | `EVENT_WIDE` / `SINGLE_SESSION` |
| `name` | string | 票种名 |
| `ticketCategory` | string | 票种类别 |
| `price` | bigint | 单价（分） |
| `originalPrice` | bigint | 划线原价（分） |
| `totalStock` | int | 总库存 |
| `soldStock` | int | 已售库存 |
| `lockedStock` | int | 锁定库存 |
| `availableStock` | int | 可售库存 |
| `entryLimit` | int | 入场次数上限（普通 1 / VIP N） |
| `limitPerOrder` | int | 每单上限（**默认 6**） |
| `limitPerIdcard` | int | 每身份证累计上限（**默认 1**，一证一票） |
| `saleStartTime` / `saleEndTime` | string | 开售/停售时间 |
| `status` | string | `ticket_type.status` |
| `sort` | int | 排序 |
| `version` | bigint | 乐观锁版本 |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ { "id": 5001, "eventId": 2001, "eventTitle": "2026 国庆漫展", "sessionId": 3001, "sessionName": "10月1日", "sessionBindType": "SINGLE_SESSION", "name": "单日普通票", "ticketCategory": "NORMAL", "price": 12800, "originalPrice": 15800, "totalStock": 30000, "soldStock": 5200, "lockedStock": 30, "availableStock": 24770, "entryLimit": 1, "limitPerOrder": 6, "limitPerIdcard": 1, "saleStartTime": "2026-09-10 12:00:00", "saleEndTime": "2026-09-30 23:59:59", "status": "ON_SALE", "sort": 1, "version": 7 } ], "total": 1, "pageNum": 1, "pageSize": 20 },
  "traceId": "3d4e5f60718293a4"
}
```

**错误码**：`40021`

#### API-TT-02 票种详情

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /ticket-type/{id}` |
| 需求 | ADM-D01 |
| 权限 | `adm:tickettype:view` |

**响应参数**：在 API-TT-01 字段基础上增加

| 字段 | 类型 | 说明 |
|---|---|---|
| `priceDesc` | string | 价格说明 |
| `description` | string | 票种详情说明 |
| `purchaseNotice` | string | 购票须知 |
| `limitPerUser` | int | 每账号累计上限（可空） |
| `limitScope` | string | `PER_EVENT` / `PER_SESSION` / `PER_TICKET_TYPE` |
| `refundRollbackStock` | boolean | 退款后是否回滚库存 |
| `createdAt` / `updatedAt` | string | 创建/更新时间 |
| `version` | bigint | 乐观锁版本（编辑回传） |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "id": 5001, "eventId": 2001, "sessionId": 3001, "sessionBindType": "SINGLE_SESSION", "name": "单日普通票", "ticketCategory": "NORMAL", "price": 12800, "originalPrice": 15800, "priceDesc": "含周边礼包", "totalStock": 30000, "soldStock": 5200, "lockedStock": 30, "availableStock": 24770, "entryLimit": 1, "limitPerOrder": 4, "limitPerIdcard": 2, "limitPerUser": null, "limitScope": "PER_SESSION", "refundRollbackStock": true, "saleStartTime": "2026-09-10 12:00:00", "saleEndTime": "2026-09-30 23:59:59", "description": "单日通票", "purchaseNotice": "实名入场", "sort": 1, "status": "ON_SALE", "createdAt": "2026-09-05 10:00:00", "updatedAt": "2026-09-20 11:00:00", "version": 7 },
  "traceId": "4e5f60718293a4b5"
}
```

**错误码**：`40050`

#### API-TT-03 新增票种

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /ticket-type` |
| 需求 | ADM-D01 / D02 / D04 |
| 权限 | `adm:tickettype:create` |
| 前置条件 | 活动存在；票种名活动+场次内唯一（`uk_ticket_type_name`）；`price ≥ 0`；`sale_start_time < sale_end_time`；`total_stock ≥ 0` |
| 业务规则 | BR-VAL-047（价格/时间）、BR-STK-006、BR-STK-007 |
| 幂等 | 非幂等；支持 `X-Idempotency-Key` |
| 并发 | 库存字段初始化后**只能由 `StockService` 修改** |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `eventId` | bigint | 是 | 所属活动 |
| `sessionId` | bigint | 否 | 绑定场次；与 `sessionBindType` 语义一致 |
| `sessionBindType` | string | 是 | `EVENT_WIDE`（全场通用）/ `SINGLE_SESSION` |
| `name` | string | 是 | 票种名（≤64） |
| `ticketCategory` | string | 是 | `NORMAL` / `VIP` |
| `price` | bigint | 是 | 单价（分） |
| `originalPrice` | bigint | 否 | 划线原价（分） |
| `priceDesc` | string | 否 | 价格说明 |
| `totalStock` | int | 是 | 总库存 |
| `entryLimit` | int | 是 | 入场次数上限（普通 `1`，VIP `N`） |
| `saleStartTime` / `saleEndTime` | string | 否 | 开售/停售时间（空 = 立即开售 / 不限） |
| `limitPerOrder` | int | 是 | 每单上限（**默认 6**） |
| `limitPerIdcard` | int | 是 | 每身份证累计上限（**默认 1**，一证一票） |
| `limitPerUser` | int | 否 | 每账号上限（空 = 不限） |
| `limitScope` | string | 是 | `PER_EVENT` / `PER_SESSION` / `PER_TICKET_TYPE` |
| `refundRollbackStock` | boolean | 否 | 退款后回滚库存，默认 `true` |
| `description` | string | 否 | 票种说明 |
| `purchaseNotice` | string | 否 | 购票须知 |
| `sort` | int | 否 | 排序 |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "id": 5002, "status": "DRAFT" }, "traceId": "5f60718293a4b5c6" }
```

**错误码**：`41017`（票种名重复）、`41012`（开售时间非法）、`41013`（价格必须大于 0）、`40050`

#### API-TT-04 编辑票种

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `PUT /ticket-type/{id}` |
| 需求 | ADM-D01 / D02 / D04 |
| 权限 | `adm:tickettype:update` |
| 前置条件 | 票种存在；**`total_stock` 不允许通过本接口修改**（必须走 API-TT-06 库存调整以留痕） |
| 并发 | 需回传 `version`，冲突 `50001` |
| 说明 | 规则变更**不影响已生成订单**（BR-RN-008、ADM-D04） |

**Path 参数**：`id`（bigint）

**请求体**：同 API-TT-03 字段（**去掉 `totalStock`**，`product`/`eventId` 不可改），另加 `version`（bigint，必填）

**响应示例**

```json
{ "code": 0, "message": "success", "data": null, "traceId": "60718293a4b5c6d7" }
```

**错误码**：`40050`、`41012`、`41017`、`50001`

#### API-TT-05 票种状态变更（开售 / 停售 / 停用）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `PUT /ticket-type/{id}/status` |
| 需求 | ADM-D01 / D02 |
| 权限 | `adm:tickettype:status` |
| 前置条件 | 停售/停用不影响已生成订单；上架需活动已上架 |
| 幂等 | 幂等 |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `status` | string | 是 | `ON_SALE`（开售）/ `OFF_SHELF`（停售/停用）/ `DRAFT` |
| `reason` | string | 否 | 变更原因（建议填写） |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "id": 5001, "status": "OFF_SHELF" }, "traceId": "718293a4b5c6d7e8" }
```

**错误码**：`40050`、`41020`

#### API-TT-06 库存调整（★ 必写流水）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /ticket-type/{id}/stock-adjust` |
| 需求 | **ADM-D03** |
| 权限 | `adm:tickettype:stock` |
| 前置条件 | 票种存在；`reason` 必填；`changeValue` 为正整数；调整后 `total_stock >= sold_stock`、`available_stock >= 0` |
| 业务规则 | **BR-STK-006 / BR-STK-007 / BR-STK-008**；BR-VAL-048、BR-VAL-049 |
| 幂等 | **强制幂等**（`X-Idempotency-Key` 必填），防止重复加/减库存 |
| 并发 | **必须经 `StockService`**；Redis `biz:stock:ticket_type:{id}` + Lua 原子 + DB `version` 乐观锁；冲突返回 `40305` |
| 副作用 | 写 `stock_adjust_log`（`adjust_type`、`source=MANUAL`、前后值、`change_value`、`reason`、`operator_id`、`operate_time`）；写 `admin_operation_log`（含前后值） |

**Path 参数**：`id`（bigint，票种 ID）

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `adjustType` | string | 是 | `INCREASE`（增）/ `DECREASE`（减）/ `SET`（覆盖式设置总库存） |
| `changeValue` | int | 是 | 变更量（`INCREASE`/`DECREASE` 为正整数；`SET` 为目标总库存），`≥ 0` |
| `reason` | string | 是 | 调整原因（≤500） |
| `version` | bigint | 否 | 票种乐观锁版本（并发保护） |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `ticketTypeId` | bigint | 票种 ID |
| `beforeTotalStock` / `afterTotalStock` | int | 调整前后总库存 |
| `beforeLockedStock` / `afterLockedStock` | int | 调整前后锁定库存 |
| `beforeAvailableStock` / `afterAvailableStock` | int | 调整前后可售库存 |
| `changeValue` | int | 变化量（正增负减） |
| `logId` | bigint | 生成的 `stock_adjust_log.id` |

**请求示例**

```json
{ "adjustType": "INCREASE", "changeValue": 500, "reason": "主办方追加放票 500 张", "version": 7 }
```

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "ticketTypeId": 5001, "beforeTotalStock": 30000, "afterTotalStock": 30500, "beforeLockedStock": 30, "afterLockedStock": 30, "beforeAvailableStock": 24770, "afterAvailableStock": 25270, "changeValue": 500, "logId": 771001 },
  "traceId": "8293a4b5c6d7e8f9"
}
```

**错误码**：`40303`（调整后总库存小于已售）、`40304`（调整原因必填）、`40306`（可售库存为负）、`40305`（并发冲突）、`40050`

#### API-TT-07 库存调整流水

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /ticket-type/stock-logs` |
| 需求 | ADM-D03 |
| 权限 | `adm:tickettype:view` |
| 说明 | 流水**仅追加、不可删除**；含系统来源（下单/支付/关单/退款回滚）与人工来源 |

**Query 参数**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `ticketTypeId` | bigint | 否 | 票种 ID |
| `eventId` | bigint | 否 | 活动 ID |
| `adjustType` | string | 否 | `INCREASE`/`DECREASE`/`SET`/`LOCK`/`UNLOCK`/`SELL`/`ROLLBACK` |
| `source` | string | 否 | `MANUAL`/`ORDER`/`PAY`/`CANCEL`/`REFUND`/`SYSTEM` |
| `operatorId` | bigint | 否 | 操作人 |
| `startTime` / `endTime` | string | 否 | 操作时间范围 |
| `pageNum` / `pageSize` | int | 否 | 分页 |

**响应字段（`list` 元素，对应 `stock_adjust_log`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 流水 ID |
| `ticketTypeId` / `ticketTypeName` | bigint/string | 票种 |
| `eventId` / `sessionId` | bigint | 活动 / 场次 |
| `adjustType` | string | 调整类型 |
| `source` | string | 变更来源 |
| `beforeTotalStock` / `afterTotalStock` | int | 前后总库存 |
| `beforeLockedStock` / `afterLockedStock` | int | 前后锁定库存 |
| `beforeAvailableStock` / `afterAvailableStock` | int | 前后可售库存 |
| `changeValue` | int | 变化量 |
| `reason` | string | 调整原因 |
| `relatedOrderId` | bigint | 关联订单（系统来源） |
| `operatorId` / `operatorName` | bigint/string | 操作人 |
| `operateTime` | string | 操作时间 |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ { "id": 771001, "ticketTypeId": 5001, "ticketTypeName": "单日普通票", "eventId": 2001, "sessionId": 3001, "adjustType": "INCREASE", "source": "MANUAL", "beforeTotalStock": 30000, "afterTotalStock": 30500, "beforeLockedStock": 30, "afterLockedStock": 30, "beforeAvailableStock": 24770, "afterAvailableStock": 25270, "changeValue": 500, "reason": "主办方追加放票 500 张", "relatedOrderId": null, "operatorId": 1003, "operatorName": "运营小张", "operateTime": "2026-09-28 14:20:00" } ], "total": 1, "pageNum": 1, "pageSize": 20 },
  "traceId": "93a4b5c6d7e8f90a"
}
```

**错误码**：`40021`

#### API-TT-08 场次绑定

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `PUT /ticket-type/{id}/sessions` |
| 需求 | ADM-D05 |
| 权限 | `adm:tickettype:bind` |
| 前置条件 | 场次属于同活动；`sessionBindType = SINGLE_SESSION` 时 `sessionId` 必填；`EVENT_WIDE` 时 `sessionId` 置空 |
| 并发 | 需回传 `version` |
| 副作用 | 更新 `ticket_type.session_id` / `session_bind_type`；核销时按绑定关系校验场次（BR-VER 校验项 6） |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `sessionBindType` | string | 是 | `EVENT_WIDE` / `SINGLE_SESSION` |
| `sessionId` | bigint | 否 | 绑定场次（`SINGLE_SESSION` 必填） |
| `version` | bigint | 是 | 乐观锁版本 |

> 说明：`EVENT_WIDE` = 全场通用票（`session_id` 为空）；`SINGLE_SESSION` = 按天购票（`session_id` 非空）。一期采用单场次绑定模型，接口保留为未来「一票种多场次」扩展点，届时可选传 `sessionIds` 数组。

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "id": 5002, "sessionBindType": "SINGLE_SESSION", "sessionId": 3002 }, "traceId": "a4b5c6d7e8f90a1b" }
```

**错误码**：`40050`、`41022`（重复绑定）、`50001`

---

### 5.5 `/order/**` 订单管理

#### API-ORD-01 订单列表（多条件查询）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /order/list` |
| 需求 | ADM-E01 |
| 权限 | `adm:order:view` |
| 业务规则 | 手机号检索按 `idx_user_phone_hash`（HMAC 精确匹配）；金额区间单位为「分」 |
| 说明 | 读取共享库 `order` 表（`manzhan-domain` Service 直读，不走 RPC） |

**Query 参数**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `orderNo` | string | 否 | 订单号精确 |
| `userId` | bigint | 否 | 用户 ID |
| `userNo` | string | 否 | 用户展示 ID |
| `phone` | string | 否 | 手机号（**精确匹配**，服务端 HMAC 后按 `phone_hash` 检索） |
| `eventId` | bigint | 否 | 活动 |
| `sessionId` | bigint | 否 | 场次 |
| `ticketTypeId` | bigint | 否 | 票种 |
| `status` | string | 否 | `order.status` |
| `payType` | string | 否 | `WXPAY` |
| `startTime` / `endTime` | string | 否 | 下单时间范围 |
| `minAmount` / `maxAmount` | bigint | 否 | 应付金额区间（分） |
| `pageNum` / `pageSize` | int | 否 | 分页 |

**响应字段（`list` 元素）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 订单 ID |
| `orderNo` | string | 订单号 |
| `userId` / `userNo` | bigint/string | 用户 |
| `nickname` | string | 用户昵称 |
| `phoneMask` | string | 手机号（脱敏 `138****8888`） |
| `eventId` / `eventTitle` | bigint/string | 活动 |
| `totalAmount` | bigint | 订单总额（分） |
| `discountAmount` | bigint | 优惠金额（分） |
| `payAmount` | bigint | 应付金额（分） |
| `paidAmount` | bigint | 实付金额（分） |
| `refundedAmount` | bigint | 累计已退金额（分） |
| `itemCount` / `ticketCount` | int | 票券总数 / 已出票数 |
| `status` | string | `order.status` |
| `payType` | string | 支付方式 |
| `payTime` | string | 支付时间 |
| `expireTime` | string | 支付截止时间 |
| `closeTime` | string | 关闭时间 |
| `createdAt` | string | 下单时间 |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ { "id": 60001, "orderNo": "MZ20260928000001", "userId": 30021, "userNo": "27435518445", "nickname": "阿宅", "phoneMask": "138****8888", "eventId": 2001, "eventTitle": "2026 国庆漫展", "totalAmount": 25600, "discountAmount": 0, "payAmount": 25600, "paidAmount": 25600, "refundedAmount": 0, "itemCount": 2, "ticketCount": 2, "status": "PAID", "payType": "WXPAY", "payTime": "2026-09-28 09:13:52", "expireTime": "2026-09-28 09:28:20", "closeTime": null, "createdAt": "2026-09-28 09:13:20" } ], "total": 1, "pageNum": 1, "pageSize": 20 },
  "traceId": "b5c6d7e8f90a1b2c"
}
```

**错误码**：`40021`

#### API-ORD-02 订单详情

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /order/{id}` |
| 需求 | ADM-E02 |
| 权限 | `adm:order:view` |
| 说明 | 一次返回订单主信息 + 明细 + 支付流水 + 票券 + 退款记录 + 操作时间轴 |

**Path 参数**：`id`（bigint，订单 ID）

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `order` | object | 订单主信息（含 `order_no`/`status`/`total_amount`/`pay_amount`/`paid_amount`/`refunded_amount`/`pay_time`/`expire_time`/`close_reason`/`admin_remark`/`user_remark` 等，字段同 `order` 表） |
| `items` | array<object> | 订单明细（`order_item`：`ticket_type_name`/`session_name`/`ticket_category`/`unit_price`/`quantity`/`total_amount`/`ticket_count`/`refund_quantity`/`entry_limit_snapshot`） |
| `payments` | array<object> | 支付流水（`payment_record`：`out_trade_no`/`transaction_id`/`amount`/`status`/`trade_state`/`callback_time`） |
| `tickets` | array<object> | 票券列表（`ticket`：`ticket_no`/`status`/`used_count`/`entry_limit`/`realname_mask`/`first_verify_time`/`transfer_count`）—— **实名绑定在票级**（订单不绑实名，无订单级 `realname_id`） |
| `refunds` | array<object> | 退款记录（`refund_apply`：`refund_no`/`status`/`apply_amount`/`actual_amount`/`reason_type`/`reason`/`first_review_time`/`final_review_time`/`refund_time`） |
| `timeline` | array<object> | 状态流转时间轴（`[{time, event, operator, remark}]`） |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": {
    "order": { "id": 60001, "orderNo": "MZ20260928000001", "userId": 30021, "eventId": 2001, "totalAmount": 25600, "discountAmount": 0, "payAmount": 25600, "paidAmount": 25600, "refundedAmount": 0, "status": "PAID", "payType": "WXPAY", "payTime": "2026-09-28 09:13:52", "expireTime": "2026-09-28 09:28:20", "closeTime": null, "closeReason": null, "contactName": "张三", "contactPhoneMask": "138****8888", "userRemark": null, "adminRemark": null, "createdAt": "2026-09-28 09:13:20" },
    "items": [ { "id": 70001, "orderNo": "MZ20260928000001", "ticketTypeName": "单日普通票", "sessionName": "10月1日", "ticketCategory": "NORMAL", "unitPrice": 12800, "quantity": 2, "totalAmount": 25600, "ticketCount": 2, "refundQuantity": 0, "entryLimitSnapshot": 1 } ],
    "payments": [ { "outTradeNo": "MZ20260928000001", "transactionId": "4200002000202609281234567890", "amount": 25600, "status": "SUCCESS", "tradeState": "SUCCESS", "callbackTime": "2026-09-28 09:13:52" } ],
    "tickets": [ { "ticketNo": "T20260928000001", "status": "UNUSED", "usedCount": 0, "entryLimit": 1, "realnameMask": "张*", "firstVerifyTime": null, "transferCount": 0 } ],
    "refunds": [],
    "timeline": [ { "time": "2026-09-28 09:13:20", "event": "创建订单", "operator": "用户", "remark": "锁定库存" }, { "time": "2026-09-28 09:13:52", "event": "支付成功", "operator": "系统", "remark": "出票 2 张" } ]
  },
  "traceId": "c6d7e8f90a1b2c3d"
}
```

**错误码**：`40050`

#### API-ORD-03 关闭订单

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /order/{id}/close` |
| 需求 | ADM-E03 |
| 权限 | `adm:order:close` |
| 前置条件 | 订单为 `PENDING_PAY`；**已支付订单不可通过此入口关闭**（须走退款流程） |
| 业务规则 | BR 3.1.2（`PENDING_PAY → CLOSED`，管理端关单）、BR-STK-004（释放锁定库存）、BR-VAL-050 |
| 幂等 | 幂等（已 `CLOSED` 直接返回成功） |
| 并发 | 经 `OrderStateMachine.transit()`；释放库存经 `StockService` |
| 副作用 | `status = CLOSED`、`close_time = now`、`close_reason`；释放锁定库存；写 `admin_operation_log` |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `reason` | string | 是 | 关单原因（必填，留痕） |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 订单 ID |
| `status` | string | `CLOSED` |
| `closeTime` | string | 关闭时间 |

**请求示例**

```json
{ "reason": "异常订单，用户重复下单" }
```

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "id": 60002, "status": "CLOSED", "closeTime": "2026-09-28 14:30:00" }, "traceId": "d7e8f90a1b2c3d4e" }
```

**错误码**：`40203`（已支付订单不可直接关闭）、`40221`（关单原因必填）、`40050`

---

### 5.6 `/refund/**` 退款审批（★ 全链路人工审批）

> **状态机**（`refund_apply.status`，**七值**）：`APPLIED`（待初审）→ `FIRST_APPROVED`（待复核）→ `APPROVED` → `REFUNDING` → `REFUNDED`；`REFUNDING` 调用微信退款失败 → **`FAILED`（退款失败待人工）**，可重试回 `REFUNDING`，或由财务降级 `REJECTED`；任一审批环节均可 `REJECTED`。
> **失败与人工**：`FAILED` 状态下失败明细记录在 `fail_reason` / `retry_count`，进入「**退款失败待处理**」视图（见 API-REF-01 `todoType = FAILED`）。
> **并发**：审批接口对 `refund_apply.id` 加分布式锁 `biz:lock:refund:review:{refundId}` 防双批（BR-REF-010）。

#### API-REF-01 退款待办列表

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /refund/list` |
| 需求 | ADM-E04 |
| 权限 | `adm:refund:view` |
| 说明 | 「待我审批」：初审人看 `APPLIED`，复核人看 `FIRST_APPROVED`；「退款失败待处理」看 `FAILED`。数据源统一为 `refund_apply` 表（管理端直读共享库） |

**Query 参数**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `status` | string | 否 | `APPLIED`/`FIRST_APPROVED`/`APPROVED`/`REFUNDING`/`REFUNDED`/`FAILED`/`REJECTED`；多个逗号分隔 |
| `todoType` | string | 否 | `FIRST_REVIEW`（待初审，`status=APPLIED`）/ `FINAL_REVIEW`（待复核，`status=FIRST_APPROVED`）/ `RETRY`（待重试，`status=REFUNDING` 且 `retry_count < max`）/ **`FAILED`（退款失败待处理，`status=FAILED`）** |
| `orderNo` | string | 否 | 订单号 |
| `eventId` | bigint | 否 | 活动 |
| `userId` | bigint | 否 | 申请用户 |
| `reasonType` | string | 否 | 退款原因类型 |
| `reviewerId` | bigint | 否 | 审批人（查历史） |
| `startTime` / `endTime` | string | 否 | 申请时间范围 |
| `pageNum` / `pageSize` | int | 否 | 分页 |

**响应字段（`list` 元素，对应 `refund_apply`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 退款申请 ID |
| `refundNo` | string | 退款单号 |
| `orderId` / `orderNo` | bigint/string | 订单 |
| `userId` / `userNo` | bigint/string | 申请用户 |
| `eventId` / `eventTitle` | bigint/string | 活动 |
| `applyAmount` | bigint | 申请退款金额（分） |
| `actualAmount` | bigint | 实际退款金额（分，复核后确定） |
| `reasonType` | string | 退款原因类型 |
| `reason` | string | 申请原因 |
| `status` | string | `refund_apply.status` |
| `firstReviewerId` / `firstReviewTime` | bigint/string | 初审人/时间 |
| `finalReviewerId` / `finalReviewTime` | bigint/string | 复核人/时间 |
| `retryCount` | int | 重试次数 |
| `failReason` | string | 失败原因 |
| `applyTime` | string | 申请时间 |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ { "id": 88123, "refundNo": "RF20260928000123", "orderId": 60001, "orderNo": "MZ20260928000001", "userId": 30021, "userNo": "27435518445", "eventId": 2001, "eventTitle": "2026 国庆漫展", "applyAmount": 12800, "actualAmount": null, "reasonType": "CHANGE_PLAN", "reason": "行程有变，无法参加", "status": "APPLIED", "firstReviewerId": null, "firstReviewTime": null, "finalReviewerId": null, "finalReviewTime": null, "retryCount": 0, "failReason": null, "applyTime": "2026-09-28 10:00:00" } ], "total": 1, "pageNum": 1, "pageSize": 20 },
  "traceId": "e8f90a1b2c3d4e5f"
}
```

**错误码**：`40021`

#### API-REF-02 退款申请详情

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /refund/{id}` |
| 需求 | ADM-E04 |
| 权限 | `adm:refund:view` |

**响应参数**：`refund_apply` 全字段（含 `evidenceUrls`、`firstReviewOpinion`、`finalReviewOpinion`、`outRefundNo`、`wxRefundId`、`wxRefundStatus`、`refundTime`、`retryCount`、`failReason`、`stockRollback`、`remark`）+ 关联订单摘要 + 关联票券列表（`ticket_no`/`status`/`used_count`/`realname_mask`）+ 审批时间轴。

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "id": 88123, "refundNo": "RF20260928000123", "orderId": 60001, "orderNo": "MZ20260928000001", "userId": 30021, "eventId": 2001, "applyAmount": 12800, "actualAmount": null, "reasonType": "CHANGE_PLAN", "reason": "行程有变，无法参加", "evidenceUrls": [], "status": "APPLIED", "firstReviewerId": null, "firstReviewTime": null, "firstReviewOpinion": null, "finalReviewerId": null, "finalReviewTime": null, "finalReviewOpinion": null, "outRefundNo": null, "wxRefundId": null, "wxRefundStatus": null, "refundTime": null, "failReason": null, "retryCount": 0, "stockRollback": false, "remark": null, "tickets": [ { "ticketNo": "T20260928000001", "status": "UNUSED", "usedCount": 0, "realnameMask": "张*" } ], "timeline": [ { "time": "2026-09-28 10:00:00", "event": "提交退款申请", "operator": "用户", "remark": null } ] },
  "traceId": "f90a1b2c3d4e5f60"
}
```

**错误码**：`40050`

#### API-REF-03 客服 / 运营初审

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /refund/{id}/first-review` |
| 需求 | **ADM-E04** |
| 权限 | `adm:refund:first-review`（运营/客服/超管） |
| 前置条件 | 申请 `status = APPLIED`；驳回必填 `opinion` |
| 业务规则 | BR-REF-007 / 007b / 008；BR-VAL-031、BR-VAL-033 |
| 幂等 | 幂等（非 `APPLIED` 状态返回 `40605` 或直接返回既有结果） |
| 并发 | 加锁 `biz:lock:refund:review:{refundId}` |
| 副作用 | 通过 → `FIRST_APPROVED`；驳回 → `REJECTED` 并**解冻票券**、推送订阅消息；写 `admin_operation_log`（前后值） |

**Path 参数**：`id`（bigint，退款申请 ID）

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `approved` | boolean | 是 | `true` 通过 / `false` 驳回 |
| `opinion` | string | 驳回时必填 | 审批意见（≤500） |

**请求示例**

```json
{ "approved": true, "opinion": "符合退票规则，同意" }
```

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 申请 ID |
| `status` | string | 变更后状态（`FIRST_APPROVED` 或 `REJECTED`） |
| `firstReviewerId` / `firstReviewTime` | bigint/string | 初审人/时间 |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "id": 88123, "status": "FIRST_APPROVED", "firstReviewerId": 1004, "firstReviewTime": "2026-09-28 11:00:00" }, "traceId": "0a1b2c3d4e5f6071" }
```

**错误码**：`40605`（当前状态不可初审）、`40607`（驳回原因必填）、`40612`（无可退票券）、`40021`

#### API-REF-04 财务复核

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /refund/{id}/final-review` |
| 需求 | **ADM-E04** |
| 权限 | `adm:refund:final-review`（财务/超管） |
| 前置条件 | 申请 `status ∈ {FIRST_APPROVED, REFUNDING}`；**初审人与复核人不得为同一账号**（BR-REF-007b，可配） |
| 业务规则 | BR-REF-007 / 007b / 008 / 010；BR-VAL-032、BR-VAL-033 |
| 幂等 | 幂等；重复复核同一单返回既有结果 |
| 并发 | 加锁 `biz:lock:refund:review:{refundId}` |
| 副作用 | 通过 → `APPROVED` 并**异步触发退款执行**（API-REF-05 内部调用 `RefundService`）；驳回 → `REJECTED` 并解冻票券；写 `admin_operation_log` |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `approved` | boolean | 是 | `true` 通过 / `false` 驳回 |
| `opinion` | string | 驳回时必填 | 复核意见 |
| `actualAmount` | bigint | 否 | 实际退款金额（分）；部分退款时必填，且 `≤ apply_amount`、`Σ已退+本次 ≤ pay_amount` |

**请求示例**

```json
{ "approved": true, "opinion": "同意退款", "actualAmount": 12800 }
```

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "id": 88123, "status": "APPROVED", "finalReviewerId": 1002, "finalReviewTime": "2026-09-28 14:03:21" }, "traceId": "1b2c3d4e5f607182" }
```

**错误码**：`40606`（当前状态不可复核）、`40607`、`40222`（初审与复核为同一人，2026-11-11 落地）、`40611`（超退款上限）、`40021`

#### API-REF-05 执行退款 / 失败重试

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /refund/{id}/retry` |
| 需求 | ADM-E04 |
| 权限 | `adm:refund:execute`（财务/超管） |
| 前置条件 | 申请 `status ∈ {APPROVED, REFUNDING, FAILED}`；`retry_count < refund.max_retry`（默认 3） |
| 业务规则 | BR-REF-018（幂等）、BR-REF-019（原路退回）、BR-REF-020（失败重试）、BR-REF-011（库存回滚）、BR-REF-022 |
| 幂等 | **强制幂等**：以 `out_refund_no`（= `refund_no`）为幂等键，重复调用仅执行一次微信退款 API |
| 并发 | 加锁 `biz:lock:refund:review:{refundId}` |
| 副作用 | `status = REFUNDING`，触发 `RefundService` 调用微信退款；成功 → `REFUNDED`、票券置 **`VOIDED`（`void_reason = REFUND`）**、按 `refund_rollback_stock` 回滚库存、累计 `order.refunded_amount`、按 BR-REF-012 判定订单状态；失败 → **`status = FAILED`**、`retry_count += 1`、写 `fail_reason`、**超过阈值告警转人工** |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `reason` | string | 否 | 手动重试说明（自动重试时为空） |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 申请 ID |
| `status` | string | `REFUNDING` / `REFUNDED` / `FAILED` |
| `retryCount` | int | 当前重试次数 |
| `failReason` | string | 失败原因（`FAILED` 时） |
| `wxRefundId` | string | 微信退款单号（成功时） |
| `refundTime` | string | 退款成功时间 |

**响应示例（成功）**

```json
{ "code": 0, "message": "success", "data": { "id": 88123, "status": "REFUNDED", "retryCount": 0, "failReason": null, "wxRefundId": "5030000000202609280001", "refundTime": "2026-09-28 14:03:45" }, "traceId": "2c3d4e5f60718293" }
```

**响应示例（失败）**

```json
{ "code": 40609, "message": "退款执行失败：余额不足", "data": { "id": 88123, "status": "FAILED", "retryCount": 1, "failReason": "余额不足" }, "traceId": "2c3d4e5f60718294" }
```

**错误码**：`40609`（退款执行失败 → `FAILED`）、`40610`（重试超限 → `FAILED`）、`40605`/`40606`（状态不允许）、`40611`

#### API-REF-06 退款失败人工终止

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /refund/{id}/fail-terminate` |
| 需求 | ADM-E04 |
| 权限 | `adm:refund:final-review`（财务/超管） |
| 前置条件 | 申请 `status ∈ {FAILED, REFUNDING}`；必填原因 |
| 业务规则 | `refund_apply.status` 七值裁决（`FAILED → REJECTED` 人工降级终止、`REFUNDING → REJECTED` 直接终止）、**D-05 方案②**（不做自动直退，退款失败需人工线下处理） |
| 幂等 | 幂等 |
| 副作用 | `status = REJECTED`；`fail_reason` 记录终止原因；**需人工线下处理退款**；写 `admin_operation_log` 与告警 |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `reason` | string | 是 | 终止原因（必填） |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "id": 88123, "status": "REJECTED" }, "traceId": "3d4e5f60718293a4" }
```

**错误码**：`40002`（未填原因）、`40605`（状态不允许）、`40021`

---

### 5.7 `/verify/**` 核销管理

> **核心流程**：前端取码（摄像头/扫码枪/手工）→ 调 `POST /verify/scan`（或 `/manual`）→ 后端加锁 `biz:lock:ticket:verify:{ticketId}` → 校验（见附录 B 原因码）→ 事务内更新 `ticket` + 写 `verify_record` → 返回结果。
> **不做离线核销**（硬约束 #9）：网络异常仅提示 + 手工输码兜底。
> **多次入场**：普通票 `entry_limit = 1` 首次核销即 `USED`；VIP 票 `entry_limit = N`，`used_count` 累加至上限才 `USED`（BR-VER-005/006）。

#### API-VER-01 扫码核销

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /verify/scan` |
| 需求 | **ADM-G01 / ADM-G02** |
| 权限 | `adm:verify:scan` |
| 前置条件 | 核销员已选择当前场次（按天购票强校验）；票券码可解析且 HMAC 签名有效 |
| 业务规则 | 核销校验清单（附录 B）、BR-VER-005/006/008/009/010 |
| 幂等 | 非幂等（每次成功核销为一次入场）；**核销记录仅记成功核销**（`verify_record` 只记成功入场事实）；**核销失败不落 `verify_record`**，失败尝试与原因由 `admin_operation_log` 留痕（`result = FAIL` + `error_msg`） |
| 并发 | Redisson 锁 `biz:lock:ticket:verify:{ticketId}`（等待 ≤ 2s，`verify.lock_wait_seconds`）+ `ticket.version` 乐观锁；锁失败 `40517` |
| 副作用 | 事务内：`ticket.used_count += 1`、`used_at = now`、达上限则 `status = USED`；写 `verify_record`（`entry_seq`、`verify_method`、`verify_channel`、`verify_admin_id`、IP）；核销失败写 `admin_operation_log`（`result = FAIL`） |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `code` | string | 是 | 票券码（`ticket_no`）或二维码签名串（`qr_token`） |
| `sessionId` | bigint | 是 | 当前核销场次 ID（核销员所选） |
| `verifyMethod` | string | 是 | `CAMERA`（摄像头）/ `SCANNER`（扫码枪） |
| `client` | string | 是 | `PC` / `MOBILE`（`verify_record.verify_channel`） |
| `deviceInfo` | string | 否 | 设备 UA / 备注 |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `success` | boolean | 核销是否成功 |
| `ticketNo` | string | 票券码 |
| `ticketTypeName` | string | 票种名 |
| `sessionName` | string | 场次名 |
| `ticketCategory` | string | 票种类别（`NORMAL`/`VIP`） |
| `realnameMask` | string | 持票人姓名脱敏（供现场核对） |
| `entrySeq` | int | 本次入场序号（第 N 次）= **本次核销后的有效入场次数 `usedCount`**（用户视角的「第几次入场」）。<br/>⚠️ 不等于 `verify_record.entry_seq` 流水原值 —— 后者含已撤销的尝试，撤销后不复用（见 BR-VER-006a） |
| `attemptSeq` | int | 流水入场序号原值 `verify_record.entry_seq`（**含已撤销尝试**，单调不复用）。仅供对账 / 排查撤销历史用；一般业务不必消费 |
| `usedCount` | int | 当前累计**有效**入场次数（撤销会减 1） |
| `entryLimit` | int | 入场次数上限 |
| `remainingEntries` | int | 剩余可入场次数（`entry_limit - used_count`） |
| `ticketStatus` | string | 核销后票券状态（`UNUSED`/`USED`） |
| `verifyRecordId` | bigint | 核销记录 ID（撤销时使用） |
| `verifyTime` | string | 核销时间 |
| `message` | string | 结果提示（成功：「核销成功（第 {n}/{N} 次入场）」） |

**请求示例**

```json
{ "code": "T20261001000001", "sessionId": 3001, "verifyMethod": "SCANNER", "client": "PC", "deviceInfo": "Chrome/128" }
```

**响应示例（普通票成功）**

```json
{
  "code": 0, "message": "success",
  "data": { "success": true, "ticketNo": "T20261001000001", "ticketTypeName": "单日普通票", "sessionName": "10月1日", "ticketCategory": "NORMAL", "realnameMask": "张*", "entrySeq": 1, "usedCount": 1, "entryLimit": 1, "remainingEntries": 0, "ticketStatus": "USED", "verifyRecordId": 880001, "verifyTime": "2026-10-01 09:32:11", "message": "核销成功" },
  "traceId": "4e5f60718293a4b5"
}
```

**响应示例（VIP 票第 2/3 次入场）**

```json
{
  "code": 0, "message": "success",
  "data": { "success": true, "ticketNo": "T20261001000099", "ticketTypeName": "三日 VIP 通票", "sessionName": "全场通用", "ticketCategory": "VIP", "realnameMask": "李*", "entrySeq": 2, "usedCount": 2, "entryLimit": 3, "remainingEntries": 1, "ticketStatus": "UNUSED", "verifyRecordId": 880002, "verifyTime": "2026-10-02 10:01:03", "message": "核销成功（第 2/3 次入场）" },
  "traceId": "5f60718293a4b5c6"
}
```

**响应示例（核销失败）**

```json
{ "code": 40513, "message": "该票券不属于本场次，请核对日期（票券场次：2026-10-02）", "data": { "success": false, "ticketNo": "T20261002000001" }, "traceId": "6f718293a4b5c6d7" }
```

**错误码**：`40501`~`40505`、`40509`（状态非法：含 `VOIDED` 已作废）、`40510`（码无效）、`40511`（票券不存在）、`40512`（退款中）、`40513`（跨场次）、`40514`（过期）、`40515`（未到入场时间）、`40516`（无本场次权限）、`40517`（核销中并发）

#### API-VER-02 手工输码核销

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /verify/manual` |
| 需求 | **ADM-G03** |
| 权限 | `adm:verify:scan` |
| 前置条件 | 同 API-VER-01 |
| 业务规则 | 同上；`verify_method = MANUAL`，**记录显著标记「手工核销」**，报表可单独筛选（BR-VER-010） |
| 幂等 / 并发 / 副作用 | 同 API-VER-01 |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `ticketNo` | string | 是 | 手工输入的票券码（不再接受 `qr_token`） |
| `sessionId` | bigint | 是 | 当前核销场次 |
| `client` | string | 是 | `PC` / `MOBILE` |
| `remark` | string | 否 | 手工核销说明 |

**响应参数**：同 API-VER-01（`verifyMethod` 固定 `MANUAL`）。

**请求示例**

```json
{ "ticketNo": "T20261001000002", "sessionId": 3001, "client": "MOBILE", "remark": "二维码破损，手工输码" }
```

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "success": true, "ticketNo": "T20261001000002", "ticketTypeName": "单日普通票", "sessionName": "10月1日", "ticketCategory": "NORMAL", "realnameMask": "王*", "entrySeq": 1, "usedCount": 1, "entryLimit": 1, "remainingEntries": 0, "ticketStatus": "USED", "verifyRecordId": 880010, "verifyTime": "2026-10-01 09:40:00", "message": "核销成功（手工核销）" }, "traceId": "718293a4b5c6d7e8" }
```

**错误码**：同 API-VER-01

#### API-VER-03 核销记录

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /verify/records` |
| 需求 | **ADM-G04 / ADM-G06** |
| 权限 | `adm:verify:view`（**进得了门**）；查看**他人**记录需另持 `adm:verify:view:all` |
| 说明 | 记录**不可删除**；**仅含成功核销**（`verify_record` 只记录成功核销的入场事实，核销失败不落此表）；支持已撤销核销单独筛选（`isRevoked = 1`）。**核销失败请从操作日志查询**（`admin_operation_log`，`result = FAIL` + `error_msg`） |
| 数据可见性 | **后端强制**：无 `adm:verify:view:all` 时服务端**忽略**请求里的 `verifyAdminId`，强制覆写为当前登录人 ⇒ 核销员只看得到自己的记录；持该权限者尊重传参（不传 = 全局）。前端过滤只是体验优化，挡不住直接调接口 |

**Query 参数**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `ticketNo` | string | 否 | 票券码 |
| `eventId` | bigint | 否 | 活动 |
| `sessionId` | bigint | 否 | 场次 |
| `verifyAdminId` | bigint | 否 | 核销人 |
| `verifyMethod` | string | 否 | `CAMERA`/`SCANNER`/`MANUAL` |
| `isRevoked` | boolean | 否 | 是否已撤销 |
| `startTime` / `endTime` | string | 否 | 核销时间范围 |
| `pageNum` / `pageSize` | int | 否 | 分页 |

**响应字段（`list` 元素，对应 `verify_record`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 核销记录 ID |
| `ticketId` / `ticketNo` | bigint/string | 票券 |
| `userId` | bigint | 持票人 |
| `eventId` / `sessionId` | bigint | 活动 / 场次 |
| `entrySeq` | int | 流水入场序号（第几次**尝试**；**含已撤销行**，撤销不复用 —— BR-VER-006a）。与核销响应里的 `entrySeq` 口径不同，此处为流水原值 |
| `verifyMethod` | string | 核销方式 |
| `verifyChannel` | string | `PC` / `MOBILE` |
| `verifyAdminId` / `verifyAdminName` | bigint/string | 核销人 |
| `verifyTime` | string | 核销时间 |
| `verifyIp` | string | 核销端 IP |
| `isRevoked` | boolean | 是否已撤销 |
| `revokeAdminName` / `revokeTime` / `revokeReason` | string | 撤销信息（已撤销时） |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ { "id": 880001, "ticketId": 55001, "ticketNo": "T20261001000001", "userId": 30021, "eventId": 2001, "sessionId": 3001, "entrySeq": 1, "verifyMethod": "SCANNER", "verifyChannel": "PC", "verifyAdminId": 1005, "verifyAdminName": "核销员A", "verifyTime": "2026-10-01 09:32:11", "verifyIp": "10.0.1.15", "isRevoked": false, "revokeAdminName": null, "revokeTime": null, "revokeReason": null } ], "total": 1, "pageNum": 1, "pageSize": 20 },
  "traceId": "8293a4b5c6d7e8f9"
}
```

**错误码**：`40021`

#### API-VER-04 撤销核销（★ 仅超管 / 运营）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /verify/{id}/revoke` |
| 需求 | **ADM-G05** |
| 权限 | **`adm:verify:revoke`（仅超级管理员 / 运营；核销员无此权限）** |
| 前置条件 | ①票券当前 `USED` 或 `used_count > 0`；②在可撤销窗口内（`verify.revoke_window_minutes` 默认 **720 分钟 / 12 小时**，`0` = 不限）；③票券未 `EXPIRED`（自然失效）且未 `VOIDED`（作废，含退款作废 `REFUND` 与管理端作废 `ADMIN_VOID`）；④该票券未发生转让 |
| 业务规则 | **BR-VER-011 / 012 / 013**；BR-VAL-027、BR-VAL-028 |
| 幂等 | 幂等（`used_count = 0` 时返回 `40506`） |
| 并发 | 加锁 `biz:lock:ticket:verify:{ticketId}` |
| 副作用 | `used_count -= 1`；原 `USED` 回 `UNUSED`；`verify_record` **追加** `is_revoked=1` / `revoke_admin_id` / `revoke_reason` / `revoke_time`（**不删除原记录**）；写 `admin_operation_log`（含前后值） |

**Path 参数**：`id`（bigint，**核销记录 ID `verify_record.id`**）

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `reason` | string | 是 | 撤销原因（必填，≤500） |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `verifyRecordId` | bigint | 核销记录 ID |
| `ticketNo` | string | 票券码 |
| `ticketStatus` | string | 撤销后票券状态（`UNUSED`） |
| `usedCount` | int | 撤销后累计入场次数 |
| `revokeTime` | string | 撤销时间 |

**请求示例**

```json
{ "reason": "核销员误扫，现场核实后撤销" }
```

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "verifyRecordId": 880001, "ticketNo": "T20261001000001", "ticketStatus": "UNUSED", "usedCount": 0, "revokeTime": "2026-10-01 09:45:00" }, "traceId": "93a4b5c6d7e8f90a" }
```

**错误码**：**`40021`（核销员越权 → 403）**、`40506`（未处于已核销状态）、`40507`（超可撤销时间窗）、`40508`（票券已 `EXPIRED` 自然失效）、`40520`（票券已 `VOIDED` 作废）、`40518`（撤销原因必填）、`40050`

#### API-VER-P01 通行证扫码（只读查身份）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /pass/scan` |
| 需求 | ADM-G / 移动端（核销台的并列动作，**不是核销**） |
| 权限 | `adm:pass:scan`；实名**明文**为可选增强，需**另持** `adm:pass:identity` |
| 说明 | **只读语义**：通行证不参与核销（**BR-PASS-008**，`pass.status` 独立三值无 `USED` 态）。成功仅累加 `pass.verify_count` 并刷新 `first_verify_time` / `last_verify_time` / `last_verify_admin_id`，**不改 `pass.status`**，**不产生 `verify_record`** |
| 实名字段 | `realnameMask` / `idCardMask` **始终返回**（不需解密，不因密钥缺失而不可用）；`realnamePlain` / `idCardPlain` 仅当持 `adm:pass:identity` 且 AES 密钥可用时有值；密钥未配置时**优雅降级**（`plaintextAvailable = false` + `plaintextNotice`），**不抛异常、不阻断现场作业** |
| 架构约束 | 身份解析只在 Web 层（`SecurityUtils` / `AdminPermissionChecker`），`adminId` 与 `allowPlaintext` 以普通参数下传领域层 |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `code` | string | 是 | 扫到的码：二维码签名串，或人工兜底的通行证编号 |
| `sessionId` | bigint | 否 | 核销台当前场次；传了会校验通行证所属活动与本场次一致（不一致报 `40513`） |

**响应字段（对应 `PassScanView`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `passId` / `passNo` | bigint/string | 通行证 ID / 编号 |
| `passType` / `passTypeName` | string | 类型（七值枚举） / 中文名 |
| `eventId` / `eventTitle` | bigint/string | 绑定活动 |
| `sessionId` / `sessionName` | bigint/string | 请求入参回显（未传时 `null`） |
| `orgName` / `physicalPassNo` | string | 所属机构 / 实体通行证编号 |
| `realnameMask` / `idCardMask` | string | 姓名 / 证件号**脱敏**（始终有值） |
| `realnamePlain` / `idCardPlain` | string | 姓名 / 证件号**明文**（可为 `null`） |
| `plaintextAvailable` | boolean | 明文是否可用（`false` = 无权限或密钥未配置） |
| `plaintextNotice` | string | 明文不可用时的说明 |
| `validStart` / `validEnd` | string | 有效期 |
| `status` / `statusText` | string | 状态（`UNUSED` / `EXPIRED` / `VOIDED`） |
| `verifyCount` | int | 累计核验次数（本次扫码已 +1） |
| `firstVerifyTime` / `lastVerifyTime` | string | 首次 / 最近核验时间 |
| `verifiedToday` | boolean | 今日是否已核验（`Asia/Shanghai` 自然日） |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "passId": 77001, "passNo": "P20261001000007", "passType": "COSER_FREE", "passTypeName": "COSER 自由行", "eventId": 2001, "eventTitle": "2026 国庆漫展", "sessionId": null, "sessionName": null, "orgName": "XX 社团", "physicalPassNo": null, "realnameMask": "张*", "idCardMask": "110***********1234", "realnamePlain": null, "idCardPlain": null, "plaintextAvailable": false, "plaintextNotice": "实名明文不可用（未配置解密密钥或无明文查看权限），当前仅返回脱敏信息", "validStart": "2026-10-01 00:00:00", "validEnd": "2026-10-03 23:59:59", "status": "UNUSED", "statusText": "待使用", "verifyCount": 3, "firstVerifyTime": "2026-10-01 09:10:00", "lastVerifyTime": "2026-10-01 09:32:11", "verifiedToday": true }, "traceId": "b5c6d7e8f90a1b2c" }
```

**错误码**：`40510`（码无效 / 验签失败）、`40906`（通行证不存在或无权访问）、`40908`（扫到的不是通行证）、`40909`（已失效）、`40910`（已作废）、`40911`（不在有效期）、`40513`（场次不属于该证所属活动）、`40021`

#### API-VER-05 核销工作台（**同一个端点、两套返回**，2026-10-20 改造）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /verify/workbench` |
| 需求 | ADM-G / 安卓值班台（`MOBILE-APP-MVP.md` §7 B1、§8.4） |
| 权限 | `adm:verify:view`（超管 / 运营 / 核销员都有） |
| 幂等 | 幂等（只读聚合） |
| 说明 | 「今日」= `Asia/Shanghai` 自然日 `[00:00, 次日 00:00)` |

**Query 参数**：`eventId`（可选）、`sessionId`（可选）。
场次范围优先级：`sessionId` > `eventId` > **当天全部场次**（都不传时只统计今天 —— 演示/历史场次不在今天时返回空数组，这不是 bug）。

🔴 **两套返回由 `adm:verify:view:all` 决定**（与 `API-VER-03` 覆写 `verifyAdminId` 是同一手法）：

| | 有 `view:all`（超管 / 运营） | 无 `view:all`（核销员） |
|---|---|---|
| `today` | `date`、`verifiedCount`（**全馆**）、`verifiedTicketCount`、`revokedCount`、`manualCount`、`myVerifiedCount` | 仅 `date`、`myVerifiedCount`、`myRevokedCount`、`myManualCount`、**`myHourly[]`** |
| `sessions[]` | `sessionId`、`eventId`、`sessionName`、`sessionDate`、`startTime`、`endTime`、`status`、**`capacity`、`ticketCount`、`verifiedTicketCount`、`verifiedEntryCount`、`progress`** | 仅 `sessionId`、`sessionName`、`sessionDate`、`startTime`、`endTime`、`status` |

> **为什么必须后端裁剪**（不是前端隐藏）：`ticketCount` / `capacity` 是「本场卖了 1,240 张 / 容量 1,500」
> 这类**经营数据**，不属于现场核销员（`MOBILE-APP-MVP.md` §1 裁决 2「纯个人」）。

**个人口径字段语义**（三者的锚都是 `verify_admin_id = 我`）

| 字段 | 说明 |
|---|---|
| `myVerifiedCount` | 今日我核销且未撤销的记录数 |
| `myRevokedCount` | 今日我核销**但已被撤销**的记录数（现场「我扫的被撤了」需要知道） |
| `myManualCount` | 其中 `verify_method = MANUAL` 的 |
| `myHourly` | `[{hour:"09", count:18}]`，按小时聚合本人未撤销记录；**只返回有数据的整点**（缺的整点由前端补零） |

> ⚠️ `myRevokedCount` 的口径是「我核销的、被撤销的」，**不是**「我执行撤销的」——
> 核销员本身无 `adm:verify:revoke`，按后者统计会恒为 0，反而不如前者能反映现场异常。
> 若产品要求按「我发起撤销」统计（`revoke_admin_id = 我`），需另立字段，勿直接改语义。

**响应示例（核销员视角）**

```json
{ "code": 0, "message": "success",
  "data": {
    "today": { "date": "2026-10-20", "myVerifiedCount": 128, "myRevokedCount": 1, "myManualCount": 4,
               "myHourly": [ { "hour": "09", "count": 18 }, { "hour": "10", "count": 31 } ] },
    "sessions": [ { "sessionId": 9002…12, "sessionName": "第二天（全天场）", "sessionDate": "2026-10-20",
                    "startTime": "09:00", "endTime": "17:00", "status": "IN_PROGRESS" } ]
  },
  "traceId": "9a8b7c6d5e4f3021" }
```

**错误码**：`40021`

---

### 5.8 `/signup/**` 报名管理

#### API-SIG-01 报名项目列表

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /signup/items` |
| 需求 | ADM-H01 |
| 权限 | `adm:signup:view` |

**Query 参数**：`eventId`、`keyword`（项目名）、`status`（`DRAFT`/`NOT_STARTED`/`SIGNING`/`CLOSED`/`FINISHED`）、`pageNum`、`pageSize`

**响应字段（`list` 元素，对应 `signup_item`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 报名项目 ID |
| `eventId` / `eventTitle` | bigint/string | 所属活动 |
| `name` | string | 项目名称 |
| `coverUrl` | string | 项目封面 |
| `requireRealname` / `requireMaterial` | boolean | 是否要求实名 / 资质材料 |
| `quota` | int | 名额上限（`null` = 不限） |
| `approvedCount` | int | 已通过数量 |
| `signupStartTime` / `signupEndTime` | string | 报名起止时间 |
| `checkinEnabled` | boolean | 是否启用现场签到 |
| `status` | string | `signup_item.status` |
| `sort` | int | 排序 |
| `recordCount` | int | 报名总数（聚合，可空） |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ { "id": 9001, "eventId": 2001, "eventTitle": "2026 国庆漫展", "name": "COSER 自由行", "coverUrl": "https://oss.../s.jpg", "requireRealname": true, "requireMaterial": true, "quota": 300, "approvedCount": 128, "signupStartTime": "2026-09-01 00:00:00", "signupEndTime": "2026-09-25 23:59:59", "checkinEnabled": true, "status": "SIGNING", "sort": 1, "recordCount": 215 } ], "total": 1, "pageNum": 1, "pageSize": 20 },
  "traceId": "a4b5c6d7e8f90a1b"
}
```

**错误码**：`40021`

#### API-SIG-02 新增报名项目

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /signup/items` |
| 需求 | ADM-H01 |
| 权限 | `adm:signup:item` |
| 前置条件 | `signup_start_time < signup_end_time`；`form_schema` 为合法 JSON |
| 业务规则 | BR-SIG-003（名额）、BR-SIG-004（材料必填） |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `eventId` | bigint | 是 | 所属活动 |
| `name` | string | 是 | 项目名称（≤128） |
| `category` | string | 否 | **报名类别（V7 新增）**：`NORMAL` 普通 / `VOLUNTEER` 志愿者招募；空 = 保持原值（新建走库默认 `NORMAL`）。此前该字段无入口，导致管理端建不出志愿者招募项 |
| `grantPassType` | string | 否 | **通过后发证类型（V7 新增，BR-PASS-012）**：空 = 不发证；`COSER_FREE` / `OFFICIAL_PHOTOGRAPHER`（报名审核通过后发）；`STAFF`（现场签到后发）。**不接受 `VOLUNTEER`** —— 该类型只走档案页逐届申证 |
| `coverUrl` | string | 否 | 项目封面 |
| `description` | string | 否 | 项目说明 |
| `formSchema` | object | 否 | **报名表单字段定义**（JSON：字段名/类型/必填/选项），C 端据此渲染 |
| `requireRealname` | boolean | 否 | 是否要求实名，默认 `false`。**`grantPassType` 非空时必须为 `true`**（`pass.realname_id` NOT NULL，缺实名发不出证） |
| `requireMaterial` | boolean | 否 | 是否要求上传材料，默认 `false` |
| `materialDesc` | string | 否 | 材料要求说明 |
| `quota` | int | 否 | 名额上限（`null` = 不限） |
| `signupStartTime` | string | 是 | 报名开始时间 |
| `signupEndTime` | string | 是 | 报名截止时间 |
| `checkinEnabled` | boolean | 否 | 是否启用现场签到，默认 `false` |
| `sort` | int | 否 | 排序 |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "id": 9002, "status": "DRAFT" }, "traceId": "b5c6d7e8f90a1b2c" }
```

**错误码**：`40002`（时间/JSON 非法 / 发证配置非法）
- 配置发证但 `requireRealname != true` → 「配置发证的报名项必须要求实名（通行证需绑定实名信息）」
- `grantPassType = STAFF` 但 `category != VOLUNTEER` → 「工作人员证仅适用于志愿者招募项」
- `grantPassType` 不在白名单（含误传 `VOLUNTEER`）→ 「发证类型不合法：仅支持 COSER_FREE / OFFICIAL_PHOTOGRAPHER / STAFF」

#### API-SIG-03 编辑报名项目

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `PUT /signup/items/{id}` |
| 需求 | ADM-H01 |
| 权限 | `adm:signup:item` |
| 前置条件 | 项目存在；**已有报名记录时不允许修改 `form_schema` 的必有项语义**（避免历史表单值失配） |
| 并发 | 支持 `X-Idempotency-Key` |

**Path 参数**：`id`（bigint）

**请求体**：同 API-SIG-02 字段（`eventId` 不可改）

**响应示例**

```json
{ "code": 0, "message": "success", "data": null, "traceId": "c6d7e8f90a1b2c3d" }
```

**错误码**：`40050`、`40002`

#### API-SIG-04 删除报名项目

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `DELETE /signup/items/{id}` |
| 需求 | ADM-H01 |
| 权限 | `adm:signup:item` |
| 前置条件 | **无报名记录**（存在则拒绝，仅可关闭 `status = CLOSED`）；逻辑删除 |
| 幂等 | 幂等 |

**响应示例**

```json
{ "code": 0, "message": "success", "data": null, "traceId": "d7e8f90a1b2c3d4e" }
```

**错误码**：`40726`（已产生报名记录不可删除）、`40050`

#### API-SIG-05 报名记录列表

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /signup/records` |
| 需求 | ADM-H02 |
| 权限 | `adm:signup:view` |

**Query 参数**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `signupItemId` | bigint | 否 | 报名项目 |
| `eventId` | bigint | 否 | 活动 |
| `status` | string | 否 | `PENDING`/`APPROVED`/`RETURNED`/`REJECTED` |
| `keyword` | string | 否 | 报名单号/姓名脱敏/表单关键字 |
| `checkedIn` | boolean | 否 | 是否已签到 |
| `startTime` / `endTime` | string | 否 | 提交时间范围 |
| `pageNum` / `pageSize` | int | 否 | 分页 |

**响应参数（含状态角标）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `counts.pending` / `counts.approved` / `counts.returned` / `counts.rejected` | int | 各状态数量（角标用） |
| `list` | array<object> | 报名记录列表 |

**`list` 元素字段（对应 `signup_record`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 报名记录 ID |
| `signupNo` | string | 报名单号 |
| `signupItemId` / `signupItemName` | bigint/string | 报名项目 |
| `eventId` | bigint | 活动 |
| `userId` / `userNo` | bigint/string | 报名用户 |
| `realnameMask` | string | 姓名脱敏 |
| `status` | string | `signup_record.status` |
| `auditorName` / `auditTime` | string | 审核人 / 时间 |
| `auditOpinion` | string | 审核意见 |
| `returnCount` | int | 退回重提次数 |
| `checkedIn` | boolean | 是否已签到 |
| `checkinTime` | string | 签到时间 |
| `appliedTime` | string | 提交时间 |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": {
    "counts": { "pending": 12, "approved": 128, "returned": 6, "rejected": 9 },
    "list": [ { "id": 30001, "signupNo": "SG20260901000001", "signupItemId": 9001, "signupItemName": "COSER 自由行", "eventId": 2001, "userId": 30022, "userNo": "27435518446", "realnameMask": "李*", "status": "PENDING", "auditorName": null, "auditTime": null, "auditOpinion": null, "returnCount": 0, "checkedIn": false, "checkinTime": null, "appliedTime": "2026-09-10 15:20:00" } ],
    "pageNum": 1, "pageSize": 20, "total": 155
  },
  "traceId": "e8f90a1b2c3d4e5f"
}
```

**错误码**：`40021`

#### API-SIG-06 报名记录详情

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /signup/records/{id}` |
| 需求 | ADM-H02 / H03 |
| 权限 | `adm:signup:view` |

**响应参数**：`signup_record` 全字段（含 `formData` 表单提交值、`realnameMask`、审核信息、签到信息、`notifyStatus`）+ 报名项目定义摘要（`formSchema`）+ 材料数量。

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "id": 30001, "signupNo": "SG20260901000001", "signupItemId": 9001, "eventId": 2001, "userId": 30022, "realnameId": 9002, "realnameMask": "李*", "formData": { "coserName": "小樱", "roleName": "木之本樱", "socialLink": "https://weibo.com/xxx" }, "status": "PENDING", "auditorId": null, "auditorName": null, "auditTime": null, "auditOpinion": null, "returnCount": 0, "checkedIn": false, "checkinTime": null, "checkinAdminId": null, "checkinType": null, "notifyStatus": "NOT_SENT", "materialCount": 2, "item": { "id": 9001, "name": "COSER 自由行", "requireRealname": true, "requireMaterial": true, "formSchema": { "fields": [] } }, "appliedTime": "2026-09-10 15:20:00" },
  "traceId": "f90a1b2c3d4e5f60"
}
```

**错误码**：`40050`

#### API-SIG-07 报名审核（通过 / 退回 / 未通过）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /signup/records/{id}/audit` |
| 需求 | **ADM-H03** |
| 权限 | `adm:signup:audit`（审核员/超管/运营受限） |
| 前置条件 | 记录 `status = PENDING`；**退回 / 未通过必填 `opinion`** |
| 业务规则 | BR-SIG-007；BR 3.4.2；BR-VAL-039、`40721`、`40722` |
| 幂等 | 幂等（非 `PENDING` 返回 `40705`/`40722`） |
| 副作用 | 写 `auditor_id`/`auditor_name`/`audit_time`/`audit_opinion`；`APPROVED` 时 `approved_count += 1`（达 `quota` 自动停收）；触发订阅消息推送（`notify_status`，由 C 端 `signup-notify` 任务承接）；写 `admin_operation_log` |

**Path 参数**：`id`（bigint，报名记录 ID）

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `decision` | string | 是 | `APPROVED`（通过）/ `RETURNED`（退回）/ `REJECTED`（未通过） |
| `opinion` | string | 退回/未通过必填 | 审核意见（≤500） |

**请求示例**

```json
{ "decision": "RETURNED", "opinion": "请补充清晰的 cos 作品图，角色名与照片不符" }
```

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 报名记录 ID |
| `status` | string | 变更后状态 |
| `auditorName` / `auditTime` | string | 审核人 / 时间 |
| `notifyStatus` | string | 订阅消息推送状态（`NOT_SENT`/`SENT`/`FAILED`） |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "id": 30001, "status": "RETURNED", "auditorName": "审核员小王", "auditTime": "2026-09-11 10:00:00", "notifyStatus": "NOT_SENT" }, "traceId": "0a1b2c3d4e5f6071" }
```

**错误码**：`40705`（已退回等待重提）、`40721`（审核意见必填）、`40722`（当前状态不可审核）、`40050`

#### API-SIG-08 资质材料列表

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /signup/records/{id}/materials` |
| 需求 | ADM-H04 |
| 权限 | `adm:signup:view` |
| 说明 | 返回的是 **OSS 签名 URL**（有效期 ≤ 30 分钟），**禁止裸链公开**（ADM-H04） |

**响应字段（`list` 元素，对应 `signup_material`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 材料 ID |
| `materialType` | string | `ID_CARD`/`PHOTO`/`WORK_PROOF`/`PORTFOLIO`/`OTHER` |
| `materialName` | string | 材料名称 |
| `fileUrl` | string | 签名后的可访问 URL |
| `fileName` | string | 原始文件名 |
| `fileSize` | bigint | 文件大小（字节） |
| `fileType` | string | `IMAGE`/`PDF`/`DOC`/`OTHER` |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ { "id": 40001, "materialType": "PHOTO", "materialName": "cos 作品 1", "fileUrl": "https://oss.../material/1.jpg?sign=xxx&expires=1800", "fileName": "cos1.jpg", "fileSize": 204800, "fileType": "IMAGE" } ], "total": 1, "pageNum": 1, "pageSize": 20 },
  "traceId": "1b2c3d4e5f607182"
}
```

**错误码**：`40050`

#### API-SIG-09 材料下载

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /signup/materials/{materialId}/download` |
| 需求 | ADM-H04 |
| 权限 | `adm:signup:material:download` |
| 前置条件 | 仅审核员及以上可访问 |
| 幂等 | 幂等；**每次下载写 `admin_operation_log`（操作人/对象/IP/时间）** |
| 说明 | 返回 `302` 重定向到 OSS 签名 URL，或返回签名 URL（`data.downloadUrl`） |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `downloadUrl` | string | OSS 签名下载地址（有效期 ≤ 30 分钟） |
| `expiresIn` | int | 有效期（秒） |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "downloadUrl": "https://oss.../material/1.jpg?sign=xxx&expires=1800", "expiresIn": 1800 }, "traceId": "2c3d4e5f60718293" }
```

**错误码**：`40050`、`40021`（无下载权限）

---

### 5.9 `/message/**` 留言管理

#### API-MSG-01 留言列表

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /message/list` |
| 需求 | ADM-I01 |
| 权限 | `adm:message:view` |

**Query 参数**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `eventId` | bigint | 否 | 活动 |
| `userId` | bigint | 否 | 发布用户 |
| `keyword` | string | 否 | 留言内容关键字 |
| `status` | string | 否 | `PENDING`/`VISIBLE`/`HIDDEN`/`DELETED` |
| `hitSensitive` | boolean | 否 | 是否命中拦截词 |
| `reportOnly` | boolean | 否 | `true` 仅看被举报留言（按 `report_count` 倒序） |
| `startTime` / `endTime` | string | 否 | 发布时间范围 |
| `pageNum` / `pageSize` | int | 否 | 分页 |

**响应字段（`list` 元素，对应 `message`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 留言 ID |
| `eventId` / `eventTitle` | bigint/string | 所属活动 |
| `userId` / `userNo` / `nickname` | bigint/string | 发布用户 |
| `content` | string | 留言内容 |
| `images` | array<string> | 图片 URL 数组 |
| `hitSensitive` | boolean | 是否命中拦截词 |
| `sensitiveWords` | string | 命中的拦截词（逗号分隔） |
| `interceptType` | string | `NONE`/`REJECT`/`REVIEW`/`REPLACE` |
| `status` | string | `message.status` |
| `reportCount` | int | 举报次数 |
| `isTop` | boolean | 是否置顶 |
| `replyContent` | string | 官方回复内容 |
| `publishTime` | string | 发布时间 |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ { "id": 50001, "eventId": 2001, "eventTitle": "2026 国庆漫展", "userId": 30023, "userNo": "27435518447", "nickname": "小可", "content": "这次场地好大，期待！", "images": [], "hitSensitive": false, "sensitiveWords": null, "interceptType": "NONE", "status": "PENDING", "reportCount": 0, "isTop": false, "replyContent": null, "publishTime": "2026-09-20 18:00:00" } ], "total": 1, "pageNum": 1, "pageSize": 20 },
  "traceId": "3d4e5f60718293a4"
}
```

**错误码**：`40021`

#### API-MSG-02 留言审核（通过 / 隐藏 / 删除）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /message/{id}/audit` |
| 需求 | **ADM-I02** |
| 权限 | `adm:message:audit`（审核员/超管） |
| 前置条件 | 留言存在；**隐藏/删除必填 `opinion`** |
| 业务规则 | BR-MSG-006（`VISIBLE`/`HIDDEN`/`DELETED`）；BR-VAL-041 |
| 幂等 | 幂等（重复同状态操作返回 `40811`） |
| 副作用 | 更新 `status`/`auditor_id`/`audit_time`/`audit_opinion`；`DELETED` 为**逻辑删除**（`deleted = 1`）；写 `admin_operation_log` |

**Path 参数**：`id`（bigint，留言 ID）

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `action` | string | 是 | `PASS`（通过 → `VISIBLE`）/ `HIDE`（隐藏 → `HIDDEN`）/ `DELETE`（删除 → `DELETED`） |
| `opinion` | string | 隐藏/删除必填 | 审核意见 |

**请求示例**

```json
{ "action": "HIDE", "opinion": "疑似含交易引流内容，先隐藏待核" }
```

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "id": 50001, "status": "HIDDEN" }, "traceId": "4e5f60718293a4b5" }
```

**错误码**：`40811`（已终态不可重复操作）、`40812`（审核意见必填）、`40050`

#### API-MSG-03 留言批量审核

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /message/batch-audit` |
| 需求 | ADM-I02 |
| 权限 | `adm:message:audit` |
| 前置条件 | 单次 ≤ 100 条 |
| 幂等 | 幂等（逐条幂等） |
| 说明 | **逐条返回结果，部分失败不影响成功项**（同 ADM-D06 批量口径） |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `ids` | array<bigint> | 是 | 留言 ID 列表（≤100） |
| `action` | string | 是 | `PASS` / `HIDE` / `DELETE` |
| `opinion` | string | 隐藏/删除必填 | 统一审核意见 |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `successCount` | int | 成功条数 |
| `failCount` | int | 失败条数 |
| `failList` | array<object> | `[{id, code, message}]` |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "successCount": 3, "failCount": 1, "failList": [ { "id": 50005, "code": 40050, "message": "数据不存在或已被删除" } ] }, "traceId": "5f60718293a4b5c6" }
```

**错误码**：`41023`（部分失败时仍返回 0 码，明细在 `failList`）、`40812`

---

### 5.10 `/user/**` 用户与实名管理

#### API-USER-01 C 端用户列表

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /user/list` |
| 需求 | ADM-J01 |
| 权限 | `adm:user:view` |
| 说明 | 昵称模糊查询；**手机号、实名一律脱敏**（`phone_mask` / `real_name_mask`） |

**Query 参数**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `keyword` | string | 否 | 昵称模糊 / 用户展示号精确 |
| `phone` | string | 否 | 手机号（精确，服务端 HMAC 后按 `phone_hash` 检索） |
| `status` | string | 否 | `NORMAL` / `BANNED` / `CANCELLED` |
| `realnameVerified` | boolean | 否 | 是否已实名 |
| `startTime` / `endTime` | string | 否 | 注册时间范围 |
| `pageNum` / `pageSize` | int | 否 | 分页 |

**响应字段（`list` 元素，对应 `user`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 用户 ID |
| `userNo` | string | 用户展示 ID（`27435518445`） |
| `nickname` | string | 昵称 |
| `avatarUrl` | string | 头像 |
| `phoneMask` | string | 手机号（脱敏） |
| `status` | string | `user.status` |
| `banReason` | string | 封禁原因 |
| `banUntil` | string | 封禁到期时间（`null` = 永久） |
| `realnameVerified` | boolean | 是否已实名 |
| `orderCount` / `ticketCount` / `signupCount` | int | 订单 / 票券 / 报名数（聚合） |
| `registerTime` | string | 注册时间 |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ { "id": 30021, "userNo": "27435518445", "nickname": "阿宅", "avatarUrl": "https://wx.../a.png", "phoneMask": "138****8888", "status": "NORMAL", "banReason": null, "banUntil": null, "realnameVerified": true, "orderCount": 3, "ticketCount": 4, "signupCount": 1, "registerTime": "2026-08-01 12:00:00" } ], "total": 1, "pageNum": 1, "pageSize": 20 },
  "traceId": "60718293a4b5c6d7"
}
```

**错误码**：`40021`

#### API-USER-07 用户实名列表（脱敏）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /user/{id}/realnames` |
| 需求 | ADM-J01 / J03 |
| 权限 | `adm:user:realname:view`（超管 / 财务） |
| 说明 | 默认**脱敏**返回；运营、审核员、核销员、只读观察者**永久不可见**（BR-RN-011）。明文查看走 API-USER-03 |

**Path 参数**：`id`（bigint，用户 ID）

**响应字段（`list` 元素，对应 `realname`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 实名 ID |
| `realNameMask` | string | 姓名脱敏（`张*`） |
| `idType` | string | 证件类型 |
| `idCardMask` | string | 证件号脱敏（`110***********1234`） |
| `verifyStatus` | string | `UNVERIFIED`/`VERIFIED`/`FAILED` |
| `isDefault` | boolean | 是否默认 |
| `lastUsedAt` | string | 最近使用时间 |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ { "id": 9001, "realNameMask": "张*", "idType": "ID_CARD", "idCardMask": "110***********1234", "verifyStatus": "VERIFIED", "isDefault": true, "lastUsedAt": "2026-09-28 09:13:20" } ], "total": 1, "pageNum": 1, "pageSize": 20 },
  "traceId": "718293a4b5c6d7e8"
}
```

**错误码**：`40021`、`40050`

#### API-USER-03 实名明文查看（★ 二次授权 + 审计）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /user/{id}/realname/reveal` |
| 需求 | **ADM-J03** |
| 权限 | **`adm:user:realname:reveal`（仅超级管理员 / 财务）** |
| 前置条件 | ①当前账号有该权限；②**二次授权**：`password` 为当前管理员登录密码，BCrypt 校验通过；③实名记录存在 |
| 业务规则 | **BR-RN-011**；BR-VAL-054 |
| 幂等 | 非幂等（**单次授权仅当次有效**，不缓存、不写 JWT） |
| 副作用 | **必写实名访问审计**（操作人、时间、IP、查看对象，ADM-J06，**不可篡改/删除**）；写 `admin_operation_log`（`action = 查看实名明文`） |
| 安全 | 响应**不落任何缓存**；日志中不记录明文 |

**Path 参数**：`id`（bigint，用户 ID）

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `realnameId` | bigint | 是 | 目标实名记录 ID |
| `password` | string | 是 | 当前管理员登录密码（二次授权） |
| `reason` | string | 是 | 查看原因（合规留痕，如「客服核实退票人身份」） |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `realnameId` | bigint | 实名 ID |
| `realName` | string | **明文姓名** |
| `idType` | string | 证件类型 |
| `idCardNo` | string | **明文证件号** |
| `verifyStatus` | string | 校验状态 |
| `revealExpireSeconds` | int | 本次明文可见时长（前端自动遮蔽，默认 60 秒） |

**请求示例**

```json
{ "realnameId": 9001, "password": "MyPwd@2026", "reason": "客服核实退票申请人身份" }
```

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "realnameId": 9001, "realName": "张三", "idType": "ID_CARD", "idCardNo": "110101199001011234", "verifyStatus": "VERIFIED", "revealExpireSeconds": 60 }, "traceId": "8293a4b5c6d7e8f9" }
```

**错误码**：**`40121`（无权限 / 未二次授权 → 403）**、`40122`（二次授权密码错误）、`40050`

---

### 5.11 `/report/**` 报表与对账

> 口径统一见 `BUSINESS-RULES.md` 6.5/6.6 与本文档**附录 C**；统一按 `Asia/Shanghai` 自然日归集。
> 报表查询走**只读事务**（`@Transactional(readOnly = true)`），避免拖慢交易库。

#### API-RPT-01 销售日报

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /report/sales` |
| 需求 | **ADM-M01** |
| 权限 | `adm:report:sales` |
| 业务规则 | BR 6.6（销售额/订单量/退款额/净收入口径） |
| 说明 | 支持按日区间；可按活动/票种下钻；日报由 `report-precompute`（每日 04:00）预计算，实时数据走实时查询，两者口径**必须一致** |

**Query 参数**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `startDate` / `endDate` | string | 是 | 统计日期区间 `yyyy-MM-dd`（按**支付成功日**归集） |
| `eventId` | bigint | 否 | 活动 |
| `ticketTypeId` | bigint | 否 | 票种（下钻） |
| `granularity` | string | 否 | `DAY`（默认）/ `MONTH` |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `summary.salesAmount` | bigint | 销售额 GMV（分，支付成功口径） |
| `summary.orderCount` | int | 支付订单量 |
| `summary.placeOrderCount` | int | 下单量（含未支付） |
| `summary.payRate` | decimal | 支付转化率（下单量 0 → `null`） |
| `summary.refundAmount` | bigint | 退款额（分，按退款成功日归集） |
| `summary.netIncome` | bigint | 净收入（分） |
| `summary.ticketCount` | int | 票种销量 |
| `list` | array<object> | 明细行：`[{date, salesAmount, orderCount, refundAmount, netIncome}]` |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": {
    "summary": { "salesAmount": 12800000, "orderCount": 500, "placeOrderCount": 560, "payRate": 0.8929, "refundAmount": 128000, "netIncome": 12672000, "ticketCount": 520 },
    "list": [ { "date": "2026-10-01", "salesAmount": 12800000, "orderCount": 500, "refundAmount": 128000, "netIncome": 12672000 } ]
  },
  "traceId": "93a4b5c6d7e8f90a"
}
```

**错误码**：`40002`（日期格式/区间非法）、`40021`

#### API-RPT-02 核销报表

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /report/verify` |
| 需求 | **ADM-M04** |
| 权限 | `adm:report:verify` |
| 业务规则 | BR 6.5（核销率 / 入场人次口径） |
| 说明 | **撤销的核销不计入**（`revoke_time IS NULL`）；**已撤销核销**（`is_revoked = 1`）可单独导出（`verify_record` 仅含成功核销，无失败记录；核销失败见 `admin_operation_log`）。**核销失败次数**（票券不存在 / 已核销 / 已作废 / 场次不匹配等）**不代表入场事实**，故不落 `verify_record`；如需统计，从 `admin_operation_log` 聚合（`module = 核销管理` 且 `result = FAIL`，按 `error_msg` 分类） |

**Query 参数**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `eventId` | bigint | 否 | 活动 |
| `sessionId` | bigint | 否 | 场次 |
| `startTime` / `endTime` | string | 否 | 核销时间范围 |
| `groupBy` | string | 否 | `SESSION`（默认）/ `VERIFIER`（核销人工作量）/ `HOUR`（时段） |
| `abnormalOnly` | boolean | 否 | 仅已撤销核销明细（`is_revoked = 1`） |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `summary.verifyCount` | int | 核销票券数（不含撤销） |
| `summary.entryCount` | int | 入场人次（VIP 多次核销，人次 > 票券数） |
| `summary.verifyRate` | decimal | 核销率 = 已核销 / (已出票 − 已作废（`VOIDED`）票券) |
| `summary.abnormalCount` | int | 已撤销核销数（`is_revoked = 1`） |
| `list` | array<object> | 分组明细：`[{groupKey, groupName, verifyCount, entryCount, abnormalCount}]` |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "summary": { "verifyCount": 4820, "entryCount": 4895, "verifyRate": 0.5793, "abnormalCount": 12 }, "list": [ { "groupKey": "3001", "groupName": "10月1日", "verifyCount": 2600, "entryCount": 2640, "abnormalCount": 5 } ] },
  "traceId": "a4b5c6d7e8f90a1b"
}
```

**错误码**：`40021`

#### API-RPT-03 微信支付对账结果

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /report/reconcile` |
| 需求 | **ADM-M05** |
| 权限 | `adm:report:reconcile` |
| 业务规则 | BR-PAY-010（支付流水）、BR 7.2（对账日终核对差异单） |
| 说明 | 对账结果**只读留档**；按日幂等（同日重复对账覆盖结果） |

**Query 参数**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `reconcileDate` | string | 是 | 对账日期 `yyyy-MM-dd` |
| `diffOnly` | boolean | 否 | `true` 仅返回差异单 |
| `pageNum` / `pageSize` | int | 否 | 分页 |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `summary.platformAmount` | bigint | 平台支付流水金额合计（分） |
| `summary.wxAmount` | bigint | 微信对账单金额合计（分） |
| `summary.platformCount` / `summary.wxCount` | int | 笔数 |
| `summary.diffCount` | int | 差异单数量 |
| `diffList` | array<object> | 差异明细：`[{outTradeNo, transactionId, platformAmount, wxAmount, diffType, status}]`；`diffType ∈ {PLATFORM_ONLY（平台有微信无）, WX_ONLY（微信有平台无）, AMOUNT_MISMATCH（金额不符）, STATE_MISMATCH（状态不符）}` |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "summary": { "platformAmount": 12800000, "wxAmount": 12800000, "platformCount": 500, "wxCount": 500, "diffCount": 1 }, "diffList": [ { "outTradeNo": "MZ20260928000099", "transactionId": "4200002000202609281234000000", "platformAmount": 12800, "wxAmount": 12800, "diffType": "STATE_MISMATCH", "status": "平台 PAID / 微信 REFUND" } ], "pageNum": 1, "pageSize": 20, "total": 1 },
  "traceId": "b5c6d7e8f90a1b2c"
}
```

**错误码**：`40002`、`40021`

#### API-RPT-04 手动触发对账 / 上传对账单

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /report/reconcile/trigger` |
| 需求 | ADM-M05 |
| 权限 | `adm:report:reconcile` |
| 前置条件 | 对账日期已过（通常为 T-1） |
| 幂等 | **按对账日期幂等**（同日重复触发覆盖结果） |
| 副作用 | 拉取/解析微信对账单，与 `payment_record` 比对，输出差异单并留档；写 `admin_operation_log` |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `reconcileDate` | string | 是 | 对账日期 `yyyy-MM-dd` |
| `billFileUrl` | string | 否 | 手动上传的对账单文件 URL（不传则服务端自动下载） |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "reconcileDate": "2026-09-27", "diffCount": 0, "status": "DONE" }, "traceId": "c6d7e8f90a1b2c3d" }
```

**错误码**：`40071`（对账文件解析失败）、`40002`

#### API-RPT-05 通用报表导出（异步 + 水印 + 限流）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /report/export` |
| 需求 | **ADM-M06** |
| 权限 | `adm:report:export`（**只读观察者无此权限 → 403 `40022`**） |
| 前置条件 | 同账号**并发导出 ≤ 1**；导出类型受权限约束 |
| 幂等 | 幂等（相同参数 5 分钟内返回同一 `taskId`） |
| 副作用 | 生成异步导出任务；文件带**操作人水印**（账号 + 导出时间）；写 `admin_operation_log`（筛选条件 + 行数） |

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `exportType` | string | 是 | `ORDER`（订单）/ `SIGNUP`（报名）/ `VERIFY`（核销）/ `SALES`（销售日报）/ `SESSION`（场次）/ `REFUND`（退款）/ `USER`（用户，不含实名明文）/ `REDEEM_CODE`（兑换码） |
| `params` | object | 否 | 对应列表接口的筛选参数（与各列表 Query 一致） |
| `fileName` | string | 否 | 自定义文件名（默认按类型 + 时间生成） |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `taskId` | string | 导出任务 ID |
| `taskStatus` | string | `QUEUED` / `RUNNING` / `SUCCESS` / `FAILED` |
| `estimatedRows` | int | 预估行数（`null` = 未知） |
| `async` | boolean | 是否异步（超过 `report.async_export_threshold` 为 `true`） |

**请求示例**

```json
{ "exportType": "ORDER", "params": { "eventId": 2001, "status": "PAID", "startTime": "2026-10-01 00:00:00", "endTime": "2026-10-07 23:59:59" }, "fileName": "国庆订单明细" }
```

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "taskId": "EXP20260928140001", "taskStatus": "QUEUED", "estimatedRows": 12800, "async": true }, "traceId": "d7e8f90a1b2c3d4e" }
```

**错误码**：`40022`（只读账号禁导出 → 403）、`40040`（并发导出超限）、`40002`

#### API-RPT-06 查询导出任务状态与下载地址

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /report/export-tasks/{taskId}` |
| 需求 | ADM-M06 |
| 权限 | `adm:report:export` |
| 前置条件 | 任务属于当前账号（或超管） |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `taskId` | string | 任务 ID |
| `taskStatus` | string | `QUEUED`/`RUNNING`/`SUCCESS`/`FAILED` |
| `exportType` | string | 导出类型 |
| `rowCount` | int | 实际行数 |
| `downloadUrl` | string | **OSS 签名下载地址**（成功时，有效期 ≤30 分钟） |
| `expiresIn` | int | 有效期（秒） |
| `failReason` | string | 失败原因 |
| `createdAt` / `finishedAt` | string | 创建 / 完成时间 |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "taskId": "EXP20260928140001", "taskStatus": "SUCCESS", "exportType": "ORDER", "rowCount": 12800, "downloadUrl": "https://oss.../export/EXP20260928140001.xlsx?sign=xxx", "expiresIn": 1800, "failReason": null, "createdAt": "2026-09-28 14:00:01", "finishedAt": "2026-09-28 14:00:35" }, "traceId": "e8f90a1b2c3d4e5f" }
```

**错误码**：`40070`（任务不存在或已过期）

---

### 5.12 `/cms/**` 内容与配置（P0 部分）

#### API-CMS-10 协议文案列表

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /cms/agreements` |
| 需求 | **ADM-L04** |
| 权限 | `adm:cms:config:view` |
| 说明 | 读取 `cms_config` 中 `config_group = AGREEMENT` 的配置（用户协议 / 隐私政策等），含版本号 |

**Query 参数**：`configKey`（可选，精确查询单个）、`status`

**响应字段（`list` 元素，对应 `cms_config`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | bigint | 配置 ID |
| `configKey` | string | 配置键（如 `agreement.user`） |
| `configName` | string | 配置中文名 |
| `configGroup` | string | 固定 `AGREEMENT` |
| `content` | string | 富文本 HTML |
| `contentType` | string | `RICH_TEXT` |
| `versionNo` | string | 版本号（协议类必填） |
| `effectiveTime` | string | 生效时间 |
| `status` | string | `ENABLED` / `DISABLED` |
| `updatedAt` | string | 更新时间 |

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ { "id": 7001, "configKey": "agreement.user", "configName": "用户协议", "configGroup": "AGREEMENT", "content": "<p>用户协议正文...</p>", "contentType": "RICH_TEXT", "versionNo": "v1.2", "effectiveTime": "2026-09-01 00:00:00", "status": "ENABLED", "updatedAt": "2026-09-01 09:00:00" } ], "total": 1, "pageNum": 1, "pageSize": 20 },
  "traceId": "f90a1b2c3d4e5f60"
}
```

**错误码**：`40021`

#### API-CMS-11 协议文案保存与版本管理

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `PUT /cms/agreements/{configKey}` |
| 需求 | **ADM-L04** |
| 权限 | `adm:cms:agreement:edit` |
| 前置条件 | `configKey` 已存在（协议类配置由系统初始化）；`versionNo` 与 `effectiveTime` 必填 |
| 幂等 | 幂等（全量覆盖）；**协议更新后记录新版本号与生效时间**，C 端可查看当前版本 |
| 副作用 | 更新 `cms_config`；刷新 Redis 配置缓存；写 `admin_operation_log`（含前后值） |

**Path 参数**：`configKey`（string，如 `agreement.user`）

**请求体**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `content` | string | 是 | 富文本 HTML |
| `versionNo` | string | 是 | 版本号（如 `v1.3`） |
| `effectiveTime` | string | 是 | 生效时间 |
| `status` | string | 否 | `ENABLED` / `DISABLED`，默认 `ENABLED` |

**请求示例**

```json
{ "content": "<p>用户协议正文（新版本）...</p>", "versionNo": "v1.3", "effectiveTime": "2026-10-01 00:00:00", "status": "ENABLED" }
```

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "configKey": "agreement.user", "versionNo": "v1.3", "effectiveTime": "2026-10-01 00:00:00" }, "traceId": "0a1b2c3d4e5f6071" }
```

**错误码**：`40050`（配置键不存在）、`40002`

---

### 5.13 `/dashboard/**` 数据看板

> 口径与报表**必须一致**（ADM-B01 验收要点）；空数据展示空态，不显示 0 值假数据。

#### API-DASH-01 实时销售概览

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /dashboard/overview` |
| 需求 | **ADM-B01** |
| 权限 | `adm:dashboard:view` |
| 业务规则 | BR 6.5 / 6.6（核销率、销售额、支付订单量、报名数口径） |

**Query 参数**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `eventId` | bigint | 否 | 活动 |
| `sessionId` | bigint | 否 | 场次（仅本接口支持；DASH-02~06 与 RPT-01/07/08 均只有 `eventId`） |
| `startTime` / `endTime` | string | 否 | 时间范围（**所有指标均受此约束**，见下方「时间窗口径」） |

**时间窗口径（2026-10-27 口径修复后）**

| 指标 | 时间字段 | 说明 |
|---|---|---|
| `salesAmount` / `refundedAmount` / `orderCount` / `paidOrderCount` | `order.created_at` | 下单时间 |
| `ticketCount` / `voidedTicketCount` | `ticket.created_at` | 出票时间（票券表无独立出票列，出票即 insert） |
| `verifyCount` / `manualVerifyCount` / `revokedCount` | `verify_record.verify_time` | 核销时间 |
| `verifiedTicketCount` | **`ticket.created_at`**（分母同集合） | 这批票里至少核销过一次的张数，**核销时间不限窗** |
| `signupCount` | `signup_record.created_at` | 报名时间 |
| `checkedInCount` | `signup_record.checkin_time` | **签到**时间，非报名时间 |

> ⚠️ **`verifiedTicketCount` 为什么不按核销时间限窗**：核销率的分子必须是分母的**子集**。
> 若分子按 `verify_time`、分母按 `ticket.created_at` 各圈一次，「早卖晚核销」的票在两边
> 都不算，7 天窗口下核销率会被显著低估；而「早卖、本窗口核销」的票又只进分子不进分母，
> 使核销率突破 100%。现在的定义是 **「本窗口售出的票里，有多少张已经进过人」**，
> 分子 ⊆ 分母恒成立。

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `salesAmount` | bigint | 支付销售额（分）：已支付订单的 `paid_amount` 之和，**不扣退款** |
| `refundedAmount` | bigint | 已完成退款额（分）：`SUM(order.refunded_amount)` |
| `netSalesAmount` | bigint | 净销售额 = `salesAmount − refundedAmount`；**不是渠道结算额** |
| `orderCount` | int | 订单量 |
| `paidOrderCount` | int | 支付订单量 |
| `ticketCount` | bigint | **有效**售票张数：排除已作废、**转让受让**（`source=TRANSFER`）与客服补发（`COMPENSATE`）的副本票 |
| `voidedTicketCount` | bigint | 已作废票数（退款 / 管理端作废） |
| `verifyRate` | decimal | **核销率 = `verifiedTicketCount ÷ ticketCount`**（4 位小数，分母为 0 时 `null`），恒 ≤ 1 |
| `verifyCount` | long | 核销**次数**（= 入场人次；VIP 多次入场会累加） |
| `verifiedTicketCount` | long | 有效核销**票券数**（去重） |
| `manualVerifyCount` | long | 手工核销次数 |
| `revokedCount` | long | 撤销核销次数 |
| `signupCount` | int | 区间内报名数 |
| `checkedInCount` | int | 区间内已签到人数 |
| `dataUpdatedAt` | string | **数据截止时刻**（传了 `endTime` 即区间末，否则为服务端此刻） |
| `serverTime` | string | 服务端算完该响应的时刻 |
| `updatedAt` | string | 兼容字段，等价于 `serverTime` |

> 🔴 **四个核销指标不可混用**：`verifyCount`（次数）、`verifiedTicketCount`（去重票数）、
> `entryCount`（本项目 = 次数）、`revokedCount`（撤销数）。
> 修复前的缺陷正是拿「次数」去除「张数」，VIP 票（`entry_limit = N`）一人入场 N 次就能把
> 核销率顶到 N×100%。

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "salesAmount": 203933200, "refundedAmount": 12951500, "netSalesAmount": 190981700, "orderCount": 5262, "paidOrderCount": 5262, "ticketCount": 9033, "voidedTicketCount": 808, "verifyRate": 0.2883, "verifyCount": 5997, "verifiedTicketCount": 2604, "manualVerifyCount": 480, "revokedCount": 9, "signupCount": 155, "checkedInCount": 96, "dataUpdatedAt": "2026-10-27 08:00:00", "serverTime": "2026-10-27 08:41:12", "updatedAt": "2026-10-27 08:41:12" },
  "traceId": "1b2c3d4e5f607182"
}
```

**错误码**：`40021`

#### API-DASH-02 销售趋势

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /dashboard/sales-trend` |
| 需求 | **ADM-B02** |
| 权限 | `adm:dashboard:view` |
| 说明 | 支持时/日/自定义粒度；空数据显示空态 |

**Query 参数**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `eventId` | bigint | 否 | 活动 |
| `startTime` / `endTime` | string | 是 | 时间区间，**作用于 `order.pay_time`（收款时间）** |
| `granularity` | string | 否 | `HOUR`（默认）/ `DAY` |

**时间窗口径（2026-10-16 修正）**

> 修正前时间区间按 `order.created_at`（下单时间）圈定，但分组字段是
> `DATE_FORMAT(pay_time, …)`。筛选字段与分组字段不在同一时间轴，会导致：
> ① 桶溢出请求区间（区间末下单、区间外支付的订单，其 `pay_time` 桶仍出现在响应里）；
> ② 与本文档「按支付成功时间归集」的描述不符。
>
> 现改为按 `pay_time` 圈定，与分组字段对齐。收入按**收款时间**归属也是通行口径
> （跨日支付的下单计入收款当日，而非下单当日）。
>
> ⚠️ 仅 DASH-02 变更。RPT-01 销售日报仍按 `created_at` 圈定 —— 那是改造前就有、
> 且在 `ReportService#salesDaily` 类注释中明确「刻意保留」的口径，不在本次修正范围。

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `list` | array<object> | `[{time, salesAmount, orderCount}]`（`salesAmount` 单位：分；`time` 为桶标签，`HOUR` 粒度形如 `2026-10-01 09:00`，`DAY` 粒度形如 `2026-10-01`） |

> ⚠️ **空桶不补零**：`list` 只包含有支付记录的时间桶。响应是**稀疏**的 ——
> 若 00:00–09:00 无支付，这 10 个桶不会出现在 `list` 中，由前端按需补齐。
> 稀疏返回是为避免「近 30 天 + 按小时」产生 720 个几乎全零的桶。

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": { "list": [ { "time": "2026-10-01 09:00", "salesAmount": 1280000, "orderCount": 50 }, { "time": "2026-10-01 10:00", "salesAmount": 2560000, "orderCount": 100 } ] },
  "traceId": "2c3d4e5f60718293"
}
```

**错误码**：`40002`、`40021`

#### API-DASH-07 移动端聚合首屏（**2026-10-20 新增**）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /dashboard/mobile` |
| 需求 | ADM-B07 / 安卓值班台（`MOBILE-APP-MVP.md` §8.1） |
| 权限 | **仅登录**，**无 `@PreAuthorize`** —— 四块各自判各自的权限点（本项目首个「一端点多权限点」形态） |
| 幂等 | 幂等（只读） |
| 缓存 | **不缓存**（现场数据必须实时；报表侧已是 SQL 聚合） |
| 说明 | 首屏只发 1 个请求。若按权限拆成 3~5 个请求，弱网 4G 首屏会回到 3~5 秒，且每块各写一套降级逻辑 |

**请求参数**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `eventId` | bigint | 否 | 活动过滤；不传 = 全部 |
| `range` | int | 否 | 统计窗口 `1` / `7` / `30`（默认 1；**非法值按 1 处理，不报错**） |

> **窗口口径**：按 `Asia/Shanghai` **自然日锚定** —— `range=1` = 今天 00:00 ~ 此刻；
> `range=N` = (今天 − N + 1) 00:00 ~ 此刻。上期窗口与本期**等长**且紧邻（用于环比）。

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `scope` | object | `{eventId, rangeDays, startTime, endTime}`，客户端顶部标签据此回显 |
| `updatedAt` | string | 数据生成时间 `yyyy-MM-dd HH:mm:ss` |
| `modules` | object | `{overview, patrol, sessions, todo}`，取值 `OK` / `DENIED`（无权）/ `FAILED`（有权限但取数失败） |
| `overview` | object \| null | DASH-01 原样字段；无权 / 失败为 `null` |
| `overviewPrev` | object \| null | 上一同长区间，**仅环比用**；单独失败只降级环比，不影响 `overview` |
| `patrol` | object \| null | DASH-06 `PatrolBoardVo` 原样；无权 / 失败为 `null` |
| `sessions` | object | `{summary, list}`；无权为 `null`（见下） |
| `todo` | object \| null | 六项待办计数；**六项全无权时为整块 `null`** |

**`sessions.summary`（范围内合计）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `sessionCount` | int | 场次数 |
| `ticketCount` / `capacity` / `verifiedTicketCount` / `verifiedEntryCount` | int \| null | 合计；**任一场次缺该字段则整项 `null`**（把「不知道」当 0 求和会伪造更小的分母） |
| `progress` | int \| null | 核销率百分比 0~100；分母为 0 或缺失时 `null` |

**`sessions.list[]`**：取 `API-VER-05`（`/verify/workbench`）的 `sessions[]`，**截断 5 条**，
按 `progress` 降序（无 `adm:verify:view:all` 时该字段不存在，保持「日期 + 场次」原序）。
⚠️ 元素字段随 `adm:verify:view:all` **两套形状**（全馆口径 / 个人口径），详见 §5.7 `API-VER-05`。

**`todo`（六项，`null` = 无权）**

| 字段 | 类型 | 数据源 | 所需权限 |
|---|---|---|---|
| `refundFirstReviewCount` | int \| null | `refund_apply.status = APPLIED` | `adm:refund:first-review` |
| `refundFinalReviewCount` | int \| null | `refund_apply.status = FIRST_APPROVED` | `adm:refund:final-review`（运营无 → `null`） |
| `signupPendingCount` | int \| null | `signup_record.status = PENDING` | `adm:signup:audit` |
| `messagePendingCount` | int \| null | `message.status = PENDING` | `adm:message:audit` |
| `passApplyPendingCount` | int \| null | `pass_apply.audit_status = PENDING`（**不含 RETURNED**） | `adm:pass:audit`（V5 起运营也有） |
| `revokeApplyPendingCount` | int \| null | `verify_revoke_apply.audit_status = PENDING` | `adm:verify:revoke` |

**响应示例（运营 = 五项有权限，缺退款复核）**

```json
{ "code": 0, "message": "success",
  "data": {
    "scope": { "eventId": null, "rangeDays": 1, "startTime": "2026-10-20 00:00:00", "endTime": "2026-10-20 11:30:00" },
    "updatedAt": "2026-10-20 11:30:00",
    "modules": { "overview": "OK", "patrol": "OK", "sessions": "OK", "todo": "OK" },
    "overview": { "salesAmount": 18642000, "orderCount": 568, "…": "（DASH-01 原样字段）" },
    "overviewPrev": { "…": "上一同长区间" },
    "patrol": { "todaySalesAmount": 18642000, "verifyRate": 0.6280, "…": "（DASH-06 原样）" },
    "sessions": { "summary": { "sessionCount": 2, "ticketCount": 1240, "capacity": 1500, "verifiedTicketCount": 779, "verifiedEntryCount": 812, "progress": 63 }, "list": [ { "sessionId": "9002…12", "sessionName": "第二天（全天场）", "progress": 63, "…": "…" } ] },
    "todo": { "refundFirstReviewCount": 3, "refundFinalReviewCount": null, "signupPendingCount": 5, "messagePendingCount": 0, "passApplyPendingCount": 2, "revokeApplyPendingCount": 1 }
  },
  "traceId": "7f8e9d0c1b2a3456" }
```

**语义铁律**

| # | 规则 | 原因 |
|---|---|---|
| 1 | **部分失败绝不整体 500**：单块异常 → 该块 `null` + `modules.x = "FAILED"`，其余照常返回 | 首屏白屏在现场等于「什么都看不了」 |
| 2 | **无权 → `null`，不是 `0`** | `0` 是「真的没有待办」，`null` 是「不该看」；混淆会让运营看着假的 0 以为没事 |
| 3 | **计数字段是 JSON 数字**（`int`），不是字符串 | 本工程把 `Long` 全局序列化成字符串是为保护雪花 ID，计数不属该范畴 |
| 4 | **场次进度取 `workbench.sessions`，不走 `/report/sessions`** | 运营没有 `adm:report:session`，后者必 403 |

**错误码**：`40001`（未登录）。**单块失败不返回业务错误码**，看 `modules` 即可。


#### API-DASH-08 票种表现表（**2026-10-27 B0 新增**）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /dashboard/ticket-type-board` |
| 需求 | ADM-B01 扩展（V2 §4.3-2 票种表现表） |
| 权限 | `adm:dashboard:view` |
| 业务规则 | 口径唯一来源 `ReportCaliber`；库存列取 `ticket_type` 快照 |
| 幂等 | 只读 |

**Query 参数**

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `eventId` | bigint | 否 | 活动；不传时为全部活动 |
| `limit` | int | 否 | 返回行数上限（默认 100，上限 500），按「台账已售」降序 |

> 🔴 **本接口刻意不接受 `startTime` / `endTime`**。表格一半是库存列，库存只有「此刻」
> 没有历史；若「已售」按 7 天窗口、「总库存」按此刻，同一行的数字属于不同时间点，
> 「已售 30 / 总库存 50 / 可售 5」这种组合根本无法解释。故整表固定为**累计口径**。

**为什么不用 `GET /ticket-type/{id}/stats`（TT-11）**：那是单票种接口，内部对本活动
**全部已支付订单**做 `selectList` 再取明细 —— 表格 10 行就是 10 次全量扫，
看板 60 秒轮询会打满数据库。本接口固定 4 条聚合 SQL，与票种数无关。

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `list[].ticketTypeId` | string | 票种 ID（雪花，字符串） |
| `list[].ticketTypeName` | string | 票种名 |
| `list[].sessionId` / `sessionName` | string \| null | 绑定的场次（通用票为 `null`） |
| `list[].ticketCategory` | string | `NORMAL` / `VIP` |
| `list[].price` | int | 单价（分） |
| `list[].totalStock` / `lockedStock` / `soldStock` / `availableStock` | int \| null | 库存快照（未配置为 `null`，**不是 0**） |
| `list[].soldQuantity` | int | 累计售出（已支付订单明细数量） |
| `list[].salesAmount` | long | 累计销售额（分） |
| `list[].issuedCount` | int | 有效出票张数（口径同 DASH-01 `ticketCount`） |
| `list[].voidedCount` | int | 已作废张数 |
| `list[].refundVoidedCount` | int | 其中因退款作废的张数 |
| `list[].verifiedTicketCount` | int | 该票种至少核销过一次的票数 |
| `list[].verifyRate` | decimal \| null | `verifiedTicketCount ÷ issuedCount`，分母为 0 时 `null` |
| `dataUpdatedAt` / `stockUpdatedAt` / `serverTime` | string | 数据截止 / 库存快照读取 / 服务端时刻 |

> ⚠️ `soldStock`（票种台账已售，退款不回滚）与 `issuedCount`（票券流水，已扣作废）
> 由**不同链路**维护。正常情况下 `issuedCount = soldStock − voidedCount`；
> 两者不等是**数据质量信号**（出票失败待重试 / 台账未同步），表格两列都展示正是为了让差异可见。

**响应示例**

```json
{
  "code": 0, "message": "success",
  "data": {
    "list": [
      { "ticketTypeId": "3005000000000000001", "ticketTypeName": "单日普通票", "sessionId": null, "sessionName": null, "ticketCategory": "NORMAL", "price": 12800, "totalStock": 836, "lockedStock": 41, "soldStock": 652, "availableStock": 143, "soldQuantity": 652, "salesAmount": 8345600, "issuedCount": 629, "voidedCount": 27, "refundVoidedCount": 27, "verifiedTicketCount": 402, "verifyRate": 0.6391 }
    ],
    "dataUpdatedAt": "2026-10-27 08:41:12",
    "stockUpdatedAt": "2026-10-27 08:41:12",
    "serverTime": "2026-10-27 08:41:12"
  },
  "traceId": "7f8e9d0c1b2a3456"
}
```

**错误码**：`40021`

---

#### API-FIELD 现场事件工单（**2026-10-27 V2·B1 新增**）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | 见下表，统一前缀 `GET/POST /field/events` |
| 需求 | V2 §5.2（现场求助 / 事件工单） |
| 业务规则 | 6 态状态机；幂等键 `client_request_id`；核销员自见 |
| 幂等 | 创建按 `(reporter_admin_id, client_request_id)` 去重；轨迹同理 |

**端点一览**

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/field/events` | `adm:field:event:list` | 列表（无 `assign` 时强制只看自己相关） |
| GET | `/field/events/{id}` | `adm:field:event:list` | 详情（含轨迹） |
| GET | `/field/events/summary` | `adm:field:event:list` | 计数（首屏 / 待办条） |
| GET | `/field/events/assignees` | `adm:field:event:assign` | 可指派人员（id / username / displayName） |
| POST | `/field/events` | `adm:field:event:create` | 发起求助 |
| POST | `/field/events/{id}/claim` | `adm:field:event:assign` | 认领 |
| POST | `/field/events/{id}/assign` | `adm:field:event:assign` | 指派 / 转派 |
| POST | `/field/events/{id}/handle` | `adm:field:event:handle` | 追加处理记录 |
| POST | `/field/events/{id}/escalate` | `adm:field:event:handle` | 升级（只打标记） |
| POST | `/field/events/{id}/resolve` | `adm:field:event:handle` | 标记解决 |
| POST | `/field/events/{id}/confirm` | `adm:field:event:handle` | 发起人确认 |
| POST | `/field/events/{id}/close` | `adm:field:event:close` | 关闭（原因必填） |

**状态机（6 态，没有「已升级」）**

```
PENDING ──claim/assign──▶ CLAIMED ──handle──▶ HANDLING ──resolve──▶ PENDING_CONFIRM ──confirm──▶ RESOLVED
   │                          │                   │                        │
   └──────────────────────────┴───────────────────┴────── close ──────────┴──▶ CLOSED
```

> `escalated` 是**标记不是状态**：升级后工单仍在原状态继续流转。
> 需求 §5.2 把「已升级」列为状态之一，实现时改掉的理由见
> `docs/MANAGEMENT-BOARD-V2-FEASIBILITY.md` §5.1。

**列表参数**

| 参数 | 类型 | 说明 |
|---|---|---|
| `eventId` | bigint | 活动 |
| `status` | string | 单值或**逗号分隔多值**（「处理中」页签 = `CLAIMED,HANDLING`） |
| `severity` / `type` | string | 精确匹配 |
| `mineOnly` | bool | 只看与我相关（仅对持 `assign` 者有意义） |
| `overdueOnly` | bool | 只看 P1 已超时；**P1 时限未配置时返回空页**（不返回全量） |

**响应字段（`FieldEventItem`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` / `eventNo` | string | 主键（雪花）/ 人可读单号 `FE+yyyyMMdd+6HEX` |
| `type` | string | `VERIFY / DEVICE / QUEUE / DISPUTE / OTHER`（**`SAFETY` 刻意不开放**） |
| `severity` | string | `P1 / P2 / P3` |
| `status` | string | 六态之一 |
| `photoUrls` | string \| null | **JSON 数组文本**（与 `refund_apply.evidence_urls` 同款），客户端自行解析 |
| `escalated` | bool | 是否升级（标记） |
| `ageMinutes` | long | 已发生时长（分钟）；终态为「创建 → 终结」 |
| `slaMinutes` | int \| null | 已配置的响应时限；**null = 未配置** |
| `overdue` | bool | 仅在配置了时限且超时时为 `true`（未配置恒 `false`） |
| `logs` | array \| null | 仅详情返回；时间正序 |

**幂等与并发**

- 创建：同一 `(发起人, clientRequestId)` 重复提交 → **返回已存在的那条（HTTP 200）**，
  不抛 409 —— 客户端要的是「我的单在哪」，不是「你刚才重试了」。
- 状态流转：`version` 乐观锁；两人同时认领时后者拿 0 行更新 → `41402`。
- 轨迹：`(operator_admin_id, client_request_id)` 唯一，重复回放不产生第二条。

**错误码**

| 码 | 含义 |
|---|---|
| 41401 | 事件不存在 |
| 41402 | 当前状态不允许该操作（含并发抢先） |
| 41403 | 事件类型不支持 |
| 41404 | 严重级别不正确 |
| 41405 | 该事件已由你负责 |
| 41406 | 无权查看该事件（核销员看了别人的单） |
| 41407 | 关闭必须填原因 |
| 41408 | 请先填写处理记录再解决/关闭 |
| 41409 | 不能指派给自己（应走认领） |

**响应示例（详情）**

```json
{
  "code": 0, "message": "success",
  "data": {
    "id": "1825000000000000123", "eventNo": "FE20261027A1B2C3",
    "eventId": "3001000000000000001", "areaName": "A1 入口",
    "type": "DEVICE", "severity": "P2",
    "title": "A1 口扫码枪连不上", "status": "HANDLING",
    "reporterAdminId": "1", "reporterName": "admin",
    "assigneeAdminId": "12", "assigneeName": "张现场",
    "escalated": false, "ageMinutes": 17, "slaMinutes": null, "overdue": false,
    "logs": [ { "id": "…", "action": "CREATE", "toStatus": "PENDING", "operatorName": "admin", "createdAt": "2026-10-27 09:58:01" } ]
  },
  "traceId": "a1b2c3d4e5f60718"
}
```

---

#### API-FIELD-C 现场限流协同（**2026-10-27 V2·B2 新增**）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | 见下表，前缀 `GET/POST/PUT /field` |
| 需求 | V2 §5.4（限流与入口协同） |
| 业务规则 | 双人确认（全场 + L2/L3）；到期自动置位；**不控设备** |
| 幂等 | 发起按 `(发起人, clientRequestId)`；回执按 `(指令, 人, 类型)` |

**🔴 本组接口不控制任何设备。** 没有「一键关闸」端点，状态里也没有「已生效」。
首期只协同人：发起 → （双人确认）→ 现场回报。设备接入是独立专项。

**端点一览**

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/field/controls` | `adm:field:control:list` | 列表（`openOnly` 只看未结束） |
| GET | `/field/controls/active` | `adm:field:control:list` | 进行中（首屏状态卡） |
| GET | `/field/controls/summary` | `adm:field:control:list` | 计数 |
| GET | `/field/controls/{id}` | `adm:field:control:list` | 详情（含回执） |
| POST | `/field/controls` | `adm:field:control:create` | 发起 |
| POST | `/field/controls/{id}/confirm` | `adm:field:control:confirm` | 二次确认 |
| POST | `/field/controls/{id}/ack` | `adm:field:control:report` | 现场回报 |
| POST | `/field/controls/{id}/release` | `adm:field:control:close` | 解除 |
| GET | `/field/areas` | `adm:field:area:list` | 入口/区域列表 |
| POST | `/field/areas` | `adm:field:area:edit` | 新增 |
| PUT | `/field/areas/{id}` | `adm:field:area:edit` | 编辑 |
| POST | `/field/areas/{id}/disable` | `adm:field:area:edit` | 停用（不删除） |

**状态机（7 态，其中只有 4 个是「现场事实」）**

```
ISSUED ──confirm(仅 requireConfirmer)──▶ CONFIRMED
   │                                        │
   └────────── ack(已执行) ─────────────────┴──▶ EXECUTED / PARTIAL / FAILED
                                                          │
任意非终态 ── release ─────────────────────────────────▶ RELEASED
plan_end_time 到点未解除（定时任务）──────────────────▶ EXPIRED
```

> **`stateText` 是唯一可渲染的状态文案**，由服务端 `FieldControlItem.stateText` 给出：
> `ISSUED` → 「已发起 · 待第二人确认」/「已发起 · 待现场回报」；
> `CONFIRMED` → 「已确认 · 待现场回报」；`EXECUTED` → 「现场已回报执行」；
> `EXPIRED` → 「已到期（未解除，需复核）」。
> **任何一端都不得自行拼装，更不得出现「已生效」** —— 没有设备 ACK 就没有生效。

**双人确认判据**

`scope = ALL` 且 `level ∈ {L2, L3}` 时，发起时把 `requireConfirmer = 1` **快照落库**。
之后：

- 没确认前，`ack` 带结果（EXECUTED/PARTIAL/FAILED）→ `41506`；
- 确认人不能是发起人 → `41507`；
- 已确认再确认 → `41508`；
- 低风险指令不需要确认，`confirm` 直接 `41502`。

> 快照而非实时计算：规则以后调整时，历史指令「当时是否需要确认」不应被改写。

**到期**

`plan_end_time` 到点且有未结束状态 → 定时任务 `field-control-expire`（每分钟）
条件更新为 `EXPIRED`。**不静默延长，也不当作已解除** —— 文案是「已到期（未解除，需复核）」，
把人推进「需要看一眼」的队列，而不是替人判断。

**错误码**

| 码 | 含义 |
|---|---|
| 41501 | 指令不存在 |
| 41502 | 当前状态不允许该操作 |
| 41503 | 范围不正确 |
| 41504 | 级别不正确 |
| 41505 | 指定入口但未选择入口 |
| 41506 | 需要第二人确认后才能执行 |
| 41507 | 不能由发起人自己确认 |
| 41508 | 该指令已确认 |
| 41509 | 请说明无法执行的原因 |
| 41510 | 回执类型不正确 |
| 41511 | 该指令已结束，不能再回报 |

**响应示例（详情）**

```json
{
  "code": 0, "message": "success",
  "data": {
    "id": "1826000000000000456", "controlNo": "FC20261027D4E5F6",
    "scope": "ALL", "areaNames": null, "level": "L2",
    "reasonCode": "CAPACITY", "reason": "A 馆接近容量上限",
    "instruction": "每 30 秒放 10 人",
    "planStartTime": "2026-10-27 14:00:00", "planEndTime": "2026-10-27 15:00:00",
    "status": "CONFIRMED", "stateText": "已确认 · 待现场回报",
    "requireConfirmer": true,
    "initiatorName": "admin", "confirmerName": "张现场", "confirmTime": "2026-10-27 14:02:11",
    "receivedCount": 3,
    "acks": [ { "id": "…", "targetName": "李核销", "ackType": "RECEIVED", "ackTime": "2026-10-27 14:03:02" } ]
  },
  "traceId": "c3d4e5f607182a1b"
}
```

---

### 5.14 `/common/**` 支撑接口

#### API-COM-01 通用文件上传

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `POST /common/upload` |
| 需求 | ADM-C03 / L01 / H04（支撑接口） |
| 权限 | 已登录（各类业务上传复用） |
| 前置条件 | 大小 ≤ `upload.max_size_mb`（默认 10MB）；格式白名单（`jpg/jpeg/png/pdf`，富文本图片额外支持 `gif/webp`）**且文件魔数须与扩展名一致**（2026-10-12 补） |
| 幂等 | 非幂等（每次返回新 URL） |
| 说明 | 文件走 OSS/MinIO，库内只存相对 key 或 URL；返回可直接回填到活动封面/富文本/Banner/材料字段 |

**请求（`multipart/form-data`）**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `file` | file | 是 | 上传文件 |
| `bizType` | string | 否 | 业务类型（如 `EVENT_COVER`/`RICH_TEXT`/`BANNER`/`SIGNUP_MATERIAL`），用于分目录 |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `url` | string | 可访问 URL（图片可直接展示） |
| `objectKey` | string | OSS object key |
| `fileName` | string | 原始文件名 |
| `fileSize` | bigint | 文件大小（字节） |
| `fileType` | string | `IMAGE`/`PDF`/`DOC`/`OTHER` |

**响应示例**

```json
{ "code": 0, "message": "success", "data": { "url": "https://oss.../event/cover/xxx.jpg", "objectKey": "event/cover/xxx.jpg", "fileName": "cover.jpg", "fileSize": 204800, "fileType": "IMAGE" }, "traceId": "3d4e5f60718293a4" }
```

**错误码**：`40030`（上传失败）、`40031`（大小超限）、`40032`（格式不支持）

---

### 5.15 `/app/**` 客户端版本分发（`API-APP-01`）

#### API-APP-01 版本检查（**放行**）

| 项 | 内容 |
|---|---|
| 方法 + 路径 | `GET /app/version` |
| 需求 | 安卓值班台（`MOBILE-APP-MVP.md` §8.3 / §11） |
| 权限 | **放行**（已进 `SecurityConfig#WHITELIST`） |
| 幂等 | 幂等（只读） |
| 缓存 | 不缓存（要让运维改完配置后下一次请求就生效） |

> 🔴 **必须放行**：强制升级要在**登录之前**生效。若要求登录态，旧版本客户端会先撞一个跑不通的登录页
> —— 用户看到的是「账号或密码错误」而不是「请升级」，现场只会当成密码问题反复重试。
> 响应体不含任何身份信息，匿名可读是安全的。

**请求参数**

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `platform` | string | 否 | 默认 `ANDROID`（目前只有安卓调用；非法值也按安卓处理，**不拦截**） |
| `versionCode` | int | 否 | 客户端当前 versionCode；不传视为「未知」，此时 `forceUpdate=false`，客户端自行与 `minSupportedVersionCode` 比对 |

**响应参数**

| 字段 | 类型 | 说明 |
|---|---|---|
| `latestVersionCode` | int | 最新版本号（Android versionCode） |
| `latestVersionName` | string | 最新版本名，如 `1.3.0` |
| `minSupportedVersionCode` | int | 最低支持版本；`versionCode < 该值` 必须拦截 |
| `downloadUrl` | string | 安装包地址（绝对 URL 或站内路径） |
| `releaseNotes` | string | 更新说明 |
| `forceUpdate` | boolean | **服务端算好**的结论（`versionCode < minSupportedVersionCode`），客户端不必二次判断 |

**响应示例**

```json
{ "code": 0, "message": "success",
  "data": { "latestVersionCode": 14, "latestVersionName": "1.3.0", "minSupportedVersionCode": 12,
            "downloadUrl": "https://cdn.example.com/app/manzhan-ops-1.3.0.apk",
            "releaseNotes": "修复弱网下连续扫码卡顿", "forceUpdate": false },
  "traceId": "1122334455667788" }
```

**配置来源**（零建表）：`manzhan.app.android.*` —— `latest-version-code` / `latest-version-name` /
`min-supported-version-code` / `download-url` / `release-notes`。

> ⚠️ **分发路径注意**：契约原写 `downloadUrl` 走 `/api/public/file/**`，但该端点由 `ImagePolicy` 把关，
> **只放行 jpg/jpeg/png/gif/webp**，`.apk` 会被 404。故 `download-url` 现支持任意绝对 URL
> （对象存储 / CDN / Nginx 静态目录），上线前必须指向**真实可下载**地址。

**错误码**：无（永远 200）。服务端兜底码 `40076` 由**登录接口**在客户端上报
`X-App-Version-Code` 且低于最低支持版本时返回（见 §3.1）。

---

## 6. P1 / P2 接口清单（仅列清单，不展开字段）

> 字段/请求响应体设计沿用第 5 章同类接口的结构风格；错误码引用第 3 章。P1/P2 接口的**权限标识已在第 4 章标注**，实现时按表落库 `admin_menu`。

### 6.1 P1 接口

| 编号 | 方法 | 路径 | 用途 | 需求 | 优先级 | 主要错误码 |
|---|---|---|---|---|---|---|
| API-AUTH-06 | GET | `/auth/login-logs` | 本人登录记录 | ADM-A06 | P1 | 40001 |
| API-SYS-19 | GET | `/system/login-logs` | 登录日志列表（成功/失败、IP、UA、失败原因、异常标记） | ADM-A06 | P1 | 40021 |
| API-SYS-20 | GET | `/system/dicts` | 字典类型列表 | ADM-A07 | P1 | 40021 |
| API-SYS-21 | GET | `/system/dicts/{dictCode}/items` | 字典项列表 | ADM-A07 | P1 | 40021 |
| API-SYS-22 | POST/PUT/DELETE | `/system/dicts`、`/system/dicts/{id}`、`/system/dicts/items/{id}` | 字典类型/项 CRUD（内置不可删；**字典项删除为 `/system/dicts/items/{id}`**，2026-10-12 按代码订正） | ADM-A07 | P1 | 40068、40069 |
| API-EVT-12 | POST | `/event/{id}/submit-review` | 提交活动内部审核 | ADM-C07 | P1 | 41024、41011 |
| API-EVT-13 | POST | `/event/{id}/review` | 活动审核（通过→上架 / 驳回→草稿） | ADM-C07 | P1 | 41025、41020 |
| API-TT-09 | PUT | `/ticket-type/{id}/sort` | 票种排序调整 | ADM-D06 | P1 | 40050 |
| API-TT-10 | POST | `/ticket-type/batch` | 批量开售/停售/改价/排序（逐条返回明细） | ADM-D06 | P1 | 41023 |
| API-ORD-04 | POST | `/order/export` | 订单明细导出（异步 + 水印） | ADM-E05 | P1 | 40022、40040 |
| API-ORD-05 | GET | `/order/reconcile` | 订单与支付流水比对差异单 | ADM-E06 | P1 | 40021 |
| API-VER-05 | GET | `/verify/workbench` | 核销员工作台（今日核销数/场次进度） | ADM-G / 移动端 | P1 | 40021 |
| API-SIG-10 | POST | `/signup/records/batch-audit` | 批量审核（统一意见，逐条返回） | ADM-H05 | P1 | 41023、40721 |
| API-SIG-11 | POST | `/signup/records/export` | 报名记录导出（异步 + 水印） | ADM-H06 | P1 | 40022、40040 |
| API-SIG-12 | GET | `/signup/checkins` | 现场签到记录列表 | ADM-H07 | P1 | 40021 |
| API-SIG-13 | POST | `/signup/records/{id}/checkin` | 手工补签（必填原因，留痕） | ADM-H07 | P1 | 40724、40701、40723 |
| API-MSG-04 | GET | `/message/sensitive-words` | 敏感词列表 | ADM-I03 | P1 | 40021 |
| API-MSG-05 | POST | `/message/sensitive-words` | 新增/批量导入敏感词（立即刷新缓存） | ADM-I03 | P1 | 40813 |
| API-MSG-06 | PUT | `/message/sensitive-words/{id}/status` | 启用/停用敏感词 | ADM-I03 | P1 | 40050 |
| API-MSG-07 | GET | `/message/reports` | 举报列表（按举报量排序） | ADM-I04 | P1 | 40021 |
| API-MSG-08 | POST | `/message/reports/{id}/handle` | 举报处置（忽略/隐藏留言/封禁用户） | ADM-I04 | P1 | 40815 |
| API-USER-02 | GET | `/user/{id}` | 用户详情概览（订单/票券/报名统计） | ADM-J02 | P1 | 40050 |
| API-USER-04 | POST | `/user/{id}/ban` | 封禁/解封（必填原因，留痕） | ADM-J04 | P1 | 40050 |
| API-USER-06 | GET | `/user/realname-audit` | 实名访问审计报表（不可篡改） | ADM-J06 | P1 | 40021 |
| API-MKT-01 | GET | `/marketing/coupons` | 优惠券模板列表 | ADM-K01 | P1 | 40021 |
| API-MKT-02 | POST | `/marketing/coupons` | 新增/编辑优惠券模板 | ADM-K01 | P1 | 40002 |
| API-MKT-03 | PUT | `/marketing/coupons/{id}/status` | 启用/停用模板 | ADM-K01 | P1 | 40050 |
| API-MKT-04 | POST | `/marketing/coupons/grant` | 定向/批量发放（幂等） | ADM-K02 | P1 | 40002 |
| API-MKT-05 | GET | `/marketing/coupons/grants` | 发放记录 | ADM-K02 | P1 | 40021 |
| API-MKT-06 | GET | `/marketing/redeem-codes` | 兑换码批次列表 | ADM-K03/K04 | P1 | 40021 |
| API-MKT-07 | POST | `/marketing/redeem-codes/generate` | 批量生成兑换码（码值唯一不可猜） | ADM-K03 | P1 | 40002 |
| API-MKT-08 | POST | `/marketing/redeem-codes/export` | 兑换码导出（水印） | ADM-K03 | P1 | 40022、40040 |
| API-MKT-09 | PUT | `/marketing/redeem-codes/{id}/invalid` | 作废未使用兑换码 | ADM-K04 | P1 | 40050 |
| API-RPT-07 | GET | `/report/sessions` | 场次报表（售票/入场/核销率/上座率） | ADM-M02 | P1 | 40021 |
| API-RPT-08 | GET | `/report/refunds` | 退款报表（笔数/金额/原因/时效） | ADM-M03 | P1 | 40021 |
| API-CMS-01 | GET | `/cms/banners` | Banner 列表 | ADM-C06/L01 | P1 | 40021 |
| API-CMS-02 | POST | `/cms/banners` | 新增 Banner | ADM-C06/L01 | P1 | 40002 |
| API-CMS-03 | PUT | `/cms/banners/{id}` | 编辑 Banner | ADM-C06/L01 | P1 | 40050 |
| API-CMS-04 | DELETE | `/cms/banners/{id}` | 删除 Banner | ADM-C06/L01 | P1 | 40050 |
| API-CMS-05 | PUT | `/cms/banners/{id}/status` | Banner 上/下线 | ADM-C06/L01 | P1 | 40050 |
| API-CMS-06 | GET | `/cms/notices` | 公告列表 | ADM-L02 | P1 | 40021 |
| API-CMS-07 | POST | `/cms/notices` | 新增/编辑公告（生效时段、置顶） | ADM-L02 | P1 | 40002 |
| API-CMS-08 | GET | `/cms/configs` | 配置列表（按分组） | ADM-L03 | P1 | 40021 |
| API-CMS-09 | PUT | `/cms/configs/{configKey}` | 保存配置（客服等） | ADM-L03 | P1 | 40050 |
| API-DASH-03 | GET | `/dashboard/top-ticket-types` | TOP 票种排行 | ADM-B03 | P1 | 40021 |
| API-DASH-04 | GET | `/dashboard/session-distribution` | 票种销量与场次分布 | ADM-B04 | P1 | 40021 |
| API-DASH-05 | GET | `/dashboard/signup-verify` | 报名与核销统计 | ADM-B05 | P1 | 40021 |
| API-DASH-06 | GET | `/dashboard/patrol` | 移动端巡场看板（今日销售额/核销率/入场趋势/待办数） | ADM-B06 | P1 | 40021 |
| API-COM-02 | GET | `/common/messages` | 站内消息 / 待办角标 | ADM 顶部栏 | P1 | 40021 |
| API-COM-03 | GET | `/common/export-tasks` | 导出任务中心列表 | ADM-M06 | P1 | 40021 |

### 6.2 P2 接口

| 编号 | 方法 | 路径 | 用途 | 需求 | 优先级 | 说明 |
|---|---|---|---|---|---|---|
| API-EVT-14 | POST | `/event/{id}/copy` | 活动复制（含场次/票种配置，新活动为草稿） | ADM-C05 | P2 | 库存与开售时间**不复制或按规则重置**（待确认） |
| API-TT-11 | GET | `/ticket-type/{id}/stats` | 单票种销售统计 | ADM-D07 | P2 | 口径与报表一致 |
| API-ORD-06 | POST | `/order/{id}/remark` | 追加客服内部备注（追加不覆盖） | ADM-E07 | P2 | 写入 `order.admin_remark` |
| API-MSG-09 | POST | `/message/{id}/reply` | 官方回复留言 | ADM-I05 | P2 | C 端展示官方标识 |
| API-MSG-10 | POST | `/message/{id}/top` | 置顶/取消置顶 | ADM-I05 | P2 | 同一活动内唯一 |
| API-USER-05 | POST | `/user/export` | 用户导出（**不含实名明文**） | ADM-J05 | P2 | 水印 + 留痕 |
| API-CMS-12 | GET/POST | `/cms/audit-rules` | 内容审核规则（敏感词命中动作） | ADM-L06 | P2 | 与 ADM-I03 词库联动 |

> **本期不实现**：ADM-K05「积分规则配置」（产品决策 #6：本期不做积分）。契约中**不含任何积分接口**，请勿在 `admin_menu` 初始化脚本中创建积分相关权限点。

---

## 7. 权限与角色矩阵

> 角色来源 `PRD.md（管理端篇）` 3.2 与 `BUSINESS-RULES.md` 8.2：**超级管理员 / 运营 / 审核员 / 财务 / 核销员 / 只读观察者**。
> 图例：`●` 可用（读写）　`◐` 受限（仅读 / 受限操作）　`—` 不可用（后端 403）。
> **硬性约束**：①撤销核销仅超管与运营可用；②核销员仅可见「核销管理」菜单；③只读观察者无任何写操作与导出；④运营/审核员永久不可见实名明文；⑤**活动审核（`/event/{id}/review`）仅超级管理员可用** —— 运营可建活动、配场次票种并提交审核，但不能自行审批上架（`adm:event:review` 不授予运营，见 `BUSINESS-RULES.md` §10.1 第 29 项裁决）。

### 7.1 角色 × 接口组矩阵

| 接口组（前缀） | 超级管理员 | 运营 | 审核员 | 财务 | 核销员 | 只读观察者 |
|---|:--:|:--:|:--:|:--:|:--:|:--:|
| `/auth/**`（登录/改密/profile） | ● | ● | ● | ● | ● | ● |
| `/auth/sessions`（在线设备 / 远程下线，**操作自己**） | ● | ● | ● | ● | ● | ● |
| `/system/admins`、`/system/roles`、`/system/menus` | ● | — | — | — | — | — |
| `/system/op-logs`、`/system/login-logs` | ● | — | — | — | — | ◐ |
| `/system/dicts` | ● | — | — | — | — | ◐ |
| `/event/**`（活动 CRUD/上下架/场次） | ● | ● | — | — | — | ◐ |
| `/event/{id}/review`（活动审核） | ● | **—** | — | — | — | — |
| `/ticket-type/**`（票种 CRUD/价格） | ● | ● | — | ◐（价格只读） | — | ◐ |
| `/ticket-type/{id}/stock-adjust`（库存调整） | ● | ● | — | — | — | — |
| `/ticket-type/stock-logs`（库存流水） | ● | ● | — | ◐ | — | ◐ |
| `/order/list`、`/order/{id}`（订单查询/详情） | ● | ◐ | — | ● | — | ◐ |
| `/order/{id}/close`（关单） | ● | ● | — | — | — | — |
| `/order/export`（订单导出） | ● | ● | — | ● | — | **—** |
| `/refund/list`、`/refund/{id}`（退款查询） | ● | ◐ | — | ● | — | ◐ |
| `/refund/{id}/first-review`（退款初审） | ● | ● | — | ● | — | — |
| `/refund/{id}/final-review`（**退款复核**） | ● | **—** | — | ● | — | — |
| `/refund/{id}/retry`、`/fail-terminate`（退款执行/终止） | ● | — | — | ● | — | — |
| `/verify/scan`、`/verify/manual`（扫码/手工核销） | ● | — | — | — | ● | — |
| `/pass/scan`（**通行证扫码查身份**，只读不核销） | ● | ● | — | — | ●（**仅脱敏**） | — |
| `/verify/records`（核销记录） | ● | ●（全局） | — | — | ●（**仅本人**） | —（V14 已收回） |
| **`/verify/{id}/revoke`（撤销核销）** | **●** | **●** | — | — | **—** | — |
| `/signup/items`（报名项目 CRUD） | ● | ◐ | — | — | — | ◐ |
| `/signup/records`（报名查询） | ● | ◐ | ● | — | — | ◐ |
| `/signup/records/{id}/audit`、`batch-audit`（报名审核） | ● | ◐ | ● | — | — | — |
| `/signup/.../materials`、`/download`（材料查看/下载） | ● | ◐ | ● | — | — | — |
| `/signup/records/{id}/checkin`（签到/补签） | ● | ◐ | ● | — | — | — |
| `/signup/records/export`（报名导出） | ● | ● | ● | — | — | **—** |
| `/message/list`（留言查询） | ● | ◐ | ● | — | — | ◐ |
| `/message/{id}/audit`、`batch-audit`（留言审核） | ● | ◐ | ● | — | — | — |
| `/message/sensitive-words`（敏感词库） | ● | ● | ◐ | — | — | ◐ |
| `/message/reports/{id}/handle`（举报处置） | ● | ◐ | ● | — | — | — |
| `/message/{id}/reply`、`/top`（回复/置顶） | ● | ● | ● | — | — | — |
| `/user/list`（用户查询） | ● | ◐ | ◐ | ◐ | — | ◐ |
| `/user/{id}/realnames`（**实名脱敏查看**） | ● | **—** | **—** | ● | — | **—** |
| **`/user/{id}/realname/reveal`（实名明文查看）** | **●（需二次授权）** | **—** | **—** | **●（需二次授权）** | **—** | **—** |
| `/user/{id}/ban`（封禁/解封） | ● | ◐ | — | — | — | — |
| `/user/export`（用户导出） | ● | ● | — | ● | — | **—** |
| `/user/realname-audit`（实名访问审计） | ● | — | — | ● | — | ◐ |
| `/marketing/**`（营销资产） | ● | ● | — | ◐ | — | ◐ |
| `/report/sales`、`/report/verify`（销售/核销报表） | ● | ◐ | — | ● | —（V13 已收回巡场看板） | ◐ |
| `/report/sessions`、`/report/refunds` | ● | ◐ | — | ● | — | ◐ |
| `/report/reconcile`（支付对账） | ● | — | — | ● | — | ◐ |
| `/report/export`（**报表导出**） | ● | ● | — | ● | — | **—** |
| `/cms/**`（Banner/公告/客服/协议） | ● | ● | ◐（敏感词库） | — | — | ◐ |
| `/dashboard/overview`、`sales-trend` | ● | ● | ◐ | ◐ | ◐ | ◐ |
| `/dashboard/patrol`（巡场看板） | ● | ● | ◐ | ◐ | —（V13 已收回） | ◐ |
| `/dashboard/mobile`（移动端聚合首屏，**逐块裁剪**） | ● | ● | ◐ | ◐ | ◐（仅个人块，实际不调用） | ◐ |
| `/common/upload`、`messages`、`export-tasks` | ● | ● | ● | ● | ● | ◐ |
| `/app/version`（**放行**：登录前强制升级检查） | ● | ● | ● | ● | ● | ● |

### 7.2 关键权限标识清单（`adm:{模块}:{动作}`）

> 以下为 **V2 基线**的 84 个权限标识（全部初始化进 `admin_menu`，`menu_type = BUTTON`，`perm_code` 唯一）。
> V9 / V11 / V13 迁移另追加了菜单层与营销 / CMS / **通行证**权限点，以对应迁移文件为准。

| 模块 | 权限标识 |
|---|---|
| system | `adm:system:admin:list`、`adm:system:admin:create`、`adm:system:admin:update`、`adm:system:admin:status`、`adm:system:admin:password`、`adm:system:admin:role`、`adm:system:role:list`、`adm:system:role:create`、`adm:system:role:update`、`adm:system:role:delete`、`adm:system:role:menu`、`adm:system:menu:list`、`adm:system:menu:create`、`adm:system:menu:update`、`adm:system:menu:delete`、`adm:system:log:view`、`adm:system:dict:view`、`adm:system:dict:edit` |
| event | `adm:event:view`、`adm:event:create`、`adm:event:update`、`adm:event:delete`、`adm:event:publish`、`adm:event:session`、`adm:event:copy`、`adm:event:review` |
| tickettype | `adm:tickettype:view`、`adm:tickettype:create`、`adm:tickettype:update`、`adm:tickettype:status`、`adm:tickettype:stock`、`adm:tickettype:bind`、`adm:tickettype:sort`、`adm:tickettype:batch` |
| order | `adm:order:view`、`adm:order:close`、`adm:order:export`、`adm:order:remark`、`adm:order:reconcile` |
| refund | `adm:refund:view`、`adm:refund:first-review`、`adm:refund:final-review`、`adm:refund:execute` |
| verify | `adm:verify:scan`、`adm:verify:view`、`adm:verify:view:all`（V13）、`adm:verify:revoke` |
| pass | `adm:pass:scan`、`adm:pass:identity`（均 V13，权限点挂在「核销管理」模块下） |
| signup | `adm:signup:view`、`adm:signup:item`、`adm:signup:audit`、`adm:signup:material:download`、`adm:signup:checkin`、`adm:signup:export` |
| message | `adm:message:view`、`adm:message:audit`、`adm:message:sensitive`、`adm:message:report`、`adm:message:reply` |
| user | `adm:user:view`、`adm:user:realname:view`、`adm:user:realname:reveal`、`adm:user:ban`、`adm:user:export`、`adm:user:realname:audit` |
| marketing | `adm:marketing:coupon:view`、`adm:marketing:coupon:edit`、`adm:marketing:coupon:grant`、`adm:marketing:redeem:view`、`adm:marketing:redeem:generate`、`adm:marketing:redeem:export` |
| report | `adm:report:sales`、`adm:report:session`、`adm:report:refund`、`adm:report:verify`、`adm:report:reconcile`、`adm:report:export` |
| cms | `adm:cms:banner:view`、`adm:cms:banner:edit`、`adm:cms:notice:view`、`adm:cms:notice:edit`、`adm:cms:config:view`、`adm:cms:config:edit`、`adm:cms:agreement:edit` |
| dashboard | `adm:dashboard:view`、`adm:dashboard:patrol` |

> **⚠️ 编号口径**：上表与第 4 章「权限」列一一对应；同一权限标识在多个接口复用（如 `adm:event:view` 同时用于活动列表与详情）。合计去重后 **84** 个（V2 基线；V13 追加的 `adm:verify:view:all` / `adm:pass:scan` / `adm:pass:identity` 已同步进上表）。

> **⚠️ V14 角色绑定调整**：`adm:verify:view` 已从 `VIEWER` 收回（连带「核销管理」的 DIR / MENU 绑定），核销记录页只对 **超管 / 运营 / 核销员** 开放。

### 7.3 预置角色的权限包（初始化建议）

| 角色编码 | 角色 | 权限包（要点） |
|---|---|---|
| `SUPER_ADMIN` | 超级管理员 | `is_super = 1`，鉴权链直接放行全部（不查 `perms`）；拥有含 `adm:verify:revoke`、`adm:user:realname:reveal` 的全部权限 |
| `OPERATOR` | 运营 | `adm:event:*`（**不含 `adm:event:review`** —— 活动审核仅超管可用，运营可建活动与提交审核）、`adm:tickettype:*`、`adm:order:close`、`adm:order:export`、`adm:refund:first-review`、`adm:verify:revoke`、`adm:verify:view:all`、`adm:pass:scan`、`adm:pass:identity`、**`adm:pass:apply:list` / `adm:pass:apply:detail` / `adm:pass:audit`（V5 补授，运营可审申证）**、`adm:signup:*`（受限）、`adm:message:*`、`adm:marketing:*`、`adm:cms:*`、`adm:report:sales`、`adm:report:verify`、`adm:dashboard:*`；**不含** `adm:refund:final-review`、`adm:user:realname:view/reveal`、`adm:system:*`。V5 补授时**连带补了**「志愿者管理」的 DIR 2016 与 MENU 2244/2245（只给 BUTTON 不给导航 = 权限点有了但没入口） |
| `AUDITOR` | 审核员 | `adm:signup:view/item/audit/material:download/checkin`、`adm:message:view/audit/report`、`adm:message:sensitive`（受限）、`adm:user:view`、`adm:dashboard:view`；**不含**实名查看/明文 |
| `FINANCE` | 财务 | `adm:order:view/export`、`adm:refund:view/first-review/final-review/execute`、`adm:report:sales/session/refund/verify/reconcile/export`、`adm:tickettype:view`、`adm:user:view/realname:view/realname:reveal`、`adm:user:realname:audit`；**不含**活动/票种写操作、`adm:verify:revoke` |
| `VERIFIER` | 核销员 | 仅 `adm:verify:scan`、`adm:verify:view`（**无 `adm:verify:view:all`，核销记录只看得到自己的**）、`adm:pass:scan`（通行证只查身份，**仅脱敏**）、`adm:verify:revoke:apply`（V3，撤销申请发起）；**无 `adm:verify:revoke` / `adm:pass:identity`**；**V13 已收回 `adm:dashboard:patrol` 巡场看板**；**V5 已收回 `adm:signup:checkin`（志愿者签到归超管/运营，连带回收「报名管理」DIR 2007 与 MENU 2216~2218）**；菜单级仅可见「核销管理」 |
| `VIEWER` | 只读观察者 | 各业务模块 `*:view` 只读权限 + `adm:dashboard:view`；**无任何写权限、无任何导出权限**（`adm:*:export` 全部不授予）；**V14 已从 VIEWER 收回 `adm:verify:view`，「核销管理」模块整体不可见** —— 核销记录只给超管 / 运营 / 核销员 |

### 7.4 需二次确认 / 二次授权的接口（安全强化）

| 接口 | 强化措施 |
|---|---|
| `POST /verify/{id}/revoke` | 独立权限点 `adm:verify:revoke`（核销员无）+ 必填撤销原因 + 前端二次确认弹窗 |
| `POST /user/{id}/realname/reveal` | **二次授权**（重新输入登录密码）+ 独立权限点 + 必填查看原因 + **实名访问审计** |
| `POST /order/{id}/close` | 必填关单原因 + 前端二次确认（危险操作红色主按钮） |
| `POST /ticket-type/{id}/stock-adjust` | 必填调整原因 + 强制幂等键 + 前后值流水 |
| `POST /refund/{id}/retry`、`/fail-terminate` | 财务权限 + 必填原因（终止）+ 告警 |
| `POST /report/export`、`/order/export`、`/signup/records/export`、`/user/export` | 并发限流 + 操作人水印 + 只读观察者禁导出 |

---

## 8. 附录

### 附录 A 枚举值对照表（管理端涉及，唯一口径 = `ARCHITECTURE.md（数据模型篇）` 第 6 章）

| 枚举组 | 取值（中文名） |
|---|---|
| `admin_user.status` | `ENABLED` 启用 / `DISABLED` 停用 / `LOCKED` 已锁定 |
| `admin_role.data_scope` | `ALL` 全部数据（本期唯一取值） |
| `admin_menu.menu_type` | `DIR` 目录 / `MENU` 菜单 / `BUTTON` 按钮权限点 |
| `common.enable_status` | `ENABLED` 启用 / `DISABLED` 停用 |
| `admin_operation_log.result` | `SUCCESS` 成功 / `FAIL` 失败 |
| `admin_login_log.login_type` | `LOGIN` 登录 / `LOGOUT` 登出 |
| `admin_login_log.result` | `SUCCESS` 成功 / `FAIL` 失败 |
| `event.status` | `DRAFT` 草稿 / `PENDING_REVIEW` 待上架 / `ON_SALE` 已上架 / `OFF_SHELF` 已下架 / `FINISHED` 已结束 |
| `event.event_type` | `TICKET` 售票 / `SIGNUP` 报名 / `MIXED` 售票+报名 |
| `event_session.status` | `ENABLED` 启用 / `DISABLED` 停用 |
| `event_session.checkin_rule` | `DATE_MATCH` 按日期匹配 / `TIME_WINDOW` 按时间窗 / `ANY_TIME` 不限时段 |
| `ticket_type.status` | `DRAFT` 草稿 / `ON_SALE` 已开售 / `OFF_SHELF` 已停售 / `SOLD_OUT` 已售罄 |
| `ticket_type.category` | `NORMAL` 普通 / `VIP` 贵宾（**仅二值** —— 媒体 / 嘉宾等持证人走 `pass` 通道、系统不为其发票） |
| `ticket_type.session_bind_type` | `EVENT_WIDE` 全场通用 / `SINGLE_SESSION` 单场次 |
| `ticket_type.limit_scope` | `PER_EVENT` 按活动 / `PER_SESSION` 按场次 / `PER_TICKET_TYPE` 按票种 |
| `stock_adjust_log.adjust_type` | `INCREASE` 增 / `DECREASE` 减 / `SET` 设置 / `LOCK` 锁定 / `UNLOCK` 释放 / `SELL` 售出 / `ROLLBACK` 回滚 |
| `stock_adjust_log.source` | `MANUAL` 手动 / `ORDER` 下单 / `PAY` 支付 / `CANCEL` 关单释放 / `REFUND` 退款回滚 / `SYSTEM` 系统 |
| `order.status` | `PENDING_PAY` 待支付 / `PAID` 已支付 / `CLOSED` 已关闭 / `REFUND_APPLYING` 退款处理中 / `REFUNDED` 已退款 / `COMPLETED` 已完成 |
| `order.pay_type` | `WXPAY` 微信支付（本期唯一） |
| `order.source` | `MINIAPP` 微信小程序（本期唯一） |
| `payment_record.status` | `PENDING`/`SUCCESS`/`FAIL`/`CLOSED`/`PARTIAL_REFUND`/`REFUNDED` |
| `refund_apply.status`（**七值**） | `APPLIED` 待初审 / `FIRST_APPROVED` 待复核 / `APPROVED` 复核通过 / `REFUNDING` 退款中 / `REFUNDED` 已退款 / **`FAILED` 退款失败待人工**（可重试回 `REFUNDING`，或由财务降级 `REJECTED`）/ `REJECTED` 已驳回 |
| `refund_apply.reason_type` | `CHANGE_PLAN` 行程有变 / `BUY_MISTAKE` 买错 / `EVENT_CHANGE` 活动变更 / `DUPLICATE` 重复购买 / `OTHER` 其他 |
| `ticket.status`（**六值**） | `UNUSED` 待使用 / `USED` 已使用 / `EXPIRED` **已失效（自然失效：场次有效期届满）** / `TRANSFERRING` 转让中 / `TRANSFERRED` 已转让 / **`VOIDED` 已作废（强制终止，原因见 `void_reason`）** |
| `ticket.void_reason` | `REFUND` 退款导致作废 / `ADMIN_VOID` 管理端人工作废（仅当 `ticket.status = VOIDED` 时非空） |
| `ticket.source` | `PURCHASE`/`GIFT`/`TRANSFER`/`REDEEM`/`COMPENSATE` |
| `verify_record.verify_method` | `CAMERA` 摄像头 / `SCANNER` 扫码枪 / `MANUAL` 手工输码 |
| `verify_record.client` | `PC` / `MOBILE` |
| `signup_item.status` | `DRAFT` 草稿 / `NOT_STARTED` 未开始 / `SIGNING` 报名中 / `CLOSED` 已结束 / `FINISHED` 已完结 |
| `signup_record.status` | `PENDING` 申请中 / `APPROVED` 已通过 / `RETURNED` 已退回 / `REJECTED` 未通过 |
| `signup_record.checkin_type` | `SELF` 自助 / `ADMIN` 手工补签 |
| `signup_record.notify_status` | `NOT_SENT` / `SENT` / `FAILED` |
| `signup_material.material_type` | `ID_CARD`/`PHOTO`/`WORK_PROOF`/`PORTFOLIO`/`OTHER` |
| `signup_material.file_type` | `IMAGE`/`PDF`/`DOC`/`OTHER` |
| `message.status` | `PENDING` 待审核 / `VISIBLE` 已展示 / `HIDDEN` 已隐藏 / `DELETED` 已删除 |
| `message.intercept_type` | `NONE` / `REJECT` / `REVIEW` / `REPLACE` |
| `message_report.status` | `PENDING` 待处理 / `ACCEPTED` 已处置 / `IGNORED` 已忽略 |
| `message_report.reason_type` | `TRADE` 交易内容 / `AD` 广告 / `ABUSE` 辱骂 / `PORN` 色情 / `FRAUD` 诈骗 / `OTHER` |
| `user.status` | `NORMAL` 正常 / `BANNED` 已封禁 / `CANCELLED` 已注销 |
| `pass.type` | `COSER_FREE` COSER 自由行 / `OFFICIAL_PHOTOGRAPHER` 官方摄影师 / `STAFF` 工作人员 / `VOLUNTEER` 志愿者（**V2 自 STAFF 拆分**）/ `EXHIBITOR` 摊位摊主与参展商 / `PARTNER` 合作伙伴 / `GUEST` 嘉宾 / `PRESS` 媒体（八类**一律免门票**；其中五类由主办方直接发放，`COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` / `VOLUNTEER` 走审核） |
| `pass.status`（**独立三值**） | `UNUSED` **有效**（⚠️ 不是「待使用」：通行证是资格，不是可消耗票据，核验不改状态，UNUSED 永远不会变「已使用」）/ `EXPIRED` 已失效 / **`VOIDED` 已作废**（通行证**不可转让**，故不含 `TRANSFERRING`/`TRANSFERRED`；**核验不改状态**，故不含 `USED`） |
| `pass_apply.audit_status` | `PENDING`/`APPROVED`/`RETURNED`/`REJECTED` |
| `transfer_record.status` | `PENDING` 待领取 / `CLAIMED` 已领取 / `CANCELLED` 已取消 / `EXPIRED` 已过期 |
| `banner.position` | `HOME_TOP`（**2026-10-20 起仅此一值**，V6；`EVENT_DETAIL`/`SIGNUP_TOP` 移除——前者已由 `event_image` 详情图集接管、后者历史无消费方） |
| `banner.jump_type` | `EVENT`/`URL`/`PAGE`/`NONE` |
| `banner.status` | `ONLINE` / `OFFLINE` |
| `cms_config.group` | `AGREEMENT`/`CUSTOMER_SERVICE`/`PAGE`/`ANNOUNCEMENT`/`PAY` |
| `cms_config.content_type` | `TEXT`/`RICH_TEXT`/`JSON` |
| `cms_config.status` | `ENABLED`/`DISABLED` |
| `refund_apply` / `ticket` 枚举裁决口径 | `refund_apply.status` 为**七值**（含 `FAILED` 退款失败待人工，独立状态）；`ticket.status` 为**六值**（含 `VOIDED` 已作废），`EXPIRED` 仅表示**自然失效**、`VOIDED` 表示**强制终止**（原因见 `void_reason`），二者为不同筛选值 |

### 附录 B 扫码核销调用流程与失败原因码清单

#### B.1 调用流程

```mermaid
sequenceDiagram
    participant U as 核销员（PC/移动端）
    participant F as 前端核销页
    participant A as manzhan-api-admin
    participant R as Redis（biz:lock）
    participant DB as MySQL

    U->>F: 打开核销页，选择当前场次
    U->>F: 扫码（摄像头/扫码枪）或手工输码
    F->>A: POST /verify/scan {code, sessionId, verifyMethod, client}
    A->>A: 解析码 + HMAC 签名校验
    alt 签名无效
        A-->>F: 40510「票券码无效」
    else 签名有效
        A->>DB: 查 ticket（按 ticket_no / qr_token）
        alt 不存在
            A-->>F: 40511「票券不存在」
        else 存在
            A->>R: tryLock biz:lock:ticket:verify:{ticketId}（等待≤2s）
            alt 获取锁失败
                A-->>F: 40517「该票券正在核销中」
            else 获取锁成功
                A->>A: 校验清单（状态/退款/转让/场次/有效期/入场时间）
                alt 校验失败
                    A->>DB: 写 admin_operation_log(result=FAIL, error_msg)（核销失败不落 verify_record）
                    A-->>F: 405xx（见 B.2）
                else 校验通过
                    A->>DB: 事务：ticket.used_count+1 / used_at / 达上限置 USED ; insert verify_record(entry_seq)
                    A-->>F: code=0 {success:true, used_count, entry_limit, remainingEntries}
                    F->>U: 大字绿底「核销成功」+ 音效
                end
            end
        end
    end
    Note over A,DB: 撤销核销：POST /verify/{id}/revoke（仅超管/运营）
```

#### B.2 核销失败原因码清单（核销失败由 `admin_operation_log` 留痕，不落 `verify_record`）

| 顺序 | 校验项 | 失败原因码 | 文案 |
|---|---|---|---|
| 1 | 码可解析 + 签名校验 | `40510` | 票券码无效，请确认后重试 |
| 2 | 票券存在 | `40511` | 票券不存在，请确认票券码是否正确 |
| 3 | 票券状态有效（`UNUSED`） | `40501` | 该票券已于 {时间} 核销（`USED`） |
| 3 | 同上 | `40502` | 该票券已失效，无法核销（`EXPIRED` 自然失效） |
| 3 | 同上 | `40503` | 该票券正在转让中，暂不可核销（`TRANSFERRING`） |
| 3 | 同上 | `40504` | 该票券已退款作废，无法核销（`VOIDED` + `void_reason = REFUND`） |
| 3 | 同上 | `40509` | 该票券已作废，无法核销（`VOIDED` + `void_reason = ADMIN_VOID`） |
| 3 | 同上 | `40505` | 该票券已转让，请核销受让人的新票券（`TRANSFERRED`） |
| 4 | 未在退款流程中 | `40512` | 该票券退款处理中，暂不可核销 |
| 6 | 场次日期匹配 | `40513` | 该票券不属于本场次，请核对日期（票券场次：{date}） |
| 7 | 未过有效期 | `40514` | 该票券已过期（有效期至 {time}），无法核销 |
| 8 | 未提前入场 | `40515` | 尚未到入场时间，请于 {time} 后入场 |
| 10 | 核销员场次权限 | `40516` | 您无本场次核销权限 |
| — | 并发锁 | `40517` | 该票券正在核销中，请稍后重试 |
| — | 网络/弱网 | 无（前端提示） | 网络异常，核销未提交，请重试或使用手工输码 |

> **离线说明**：核销**不做离线降级**（硬约束 #9）；网络异常时前端明确提示，引导重试或改用**手工输码**（仍需联网）。

### 附录 C 报表与对账的数据口径

| 指标 | 口径公式 | 备注 |
|---|---|---|
| 销售额 GMV | `Σ order.pay_amount`，`status ∈ {PAID, COMPLETED, REFUND_APPLYING, REFUNDED}`（按支付成功时间归集） | `PENDING_PAY`/`CLOSED` 不计入 |
| 下单量 | `COUNT(order)`（含未支付） | 转化率分母 |
| 支付订单量 | `COUNT(order WHERE status NOT IN (PENDING_PAY, CLOSED))` | — |
| 支付转化率 | `支付订单量 / 下单量` | 分母 0 → 展示 `—` |
| 退款额 | `Σ refund_apply.actual_amount`，`status = REFUNDED`，**按退款成功日归集** | 跨月场景以此为准（D-13） |
| 净收入 | `销售额 − 退款额` | — |
| 出票量 / 售出票数 | `COUNT(ticket WHERE source ∈ {PURCHASE, GIFT, TRANSFER, REDEEM})`（**不含 `source = COMPENSATE`**） | 补发票券（`source = COMPENSATE`）系原票作废后的**重建**，**非新增销售**，故**不计入「售出票数」**；报表统计出票量时须按 `ticket.source` 区分口径 |
| 核销率（推荐口径） | `已核销票券数 / (已出票券数 − 已作废（VOIDED）票券数)` | 撤销核销不计入（`revoke_time IS NULL`）；`EXPIRED`（自然失效）保留在分母（D-12） |
| 入场人次 | `COUNT(verify_record WHERE is_revoked = 0)`（`verify_record` 仅含成功核销，无需再按状态过滤） | VIP 多次入场时人次 > 票券数 |
| 核销失败次数（可选指标） | 从 `admin_operation_log` 聚合（`module = 核销管理` 且 `result = FAIL`，按 `error_msg` 分类） | **核销失败次数**（票券不存在 / 已核销 / 已作废 / 场次不匹配等）**不代表入场事实**，故不落 `verify_record`；本指标衡量「现场顺畅度」，与入场人次口径分离 |
| 上座率 | `已售 / event_session.capacity` | `capacity` 缺失显示「待配置」 |
| 报名数 | 提交总数；审核通过率 = `APPROVED / (APPROVED+RETURNED+REJECTED)` | — |
| 签到率 | `COUNT(checked_in=1 AND status=APPROVED) / COUNT(status=APPROVED)` | 分母 0 → `—` |
| 对账口径 | 平台 `payment_record(SUCCESS)` 与微信对账单逐笔比对，按 `out_trade_no`/`transaction_id` 匹配 | 差异类型见 API-RPT-03 |
| 统计时区 | 全部按 `Asia/Shanghai` 自然日/自然时归集（BR 7.6） | 跨日按**支付成功时间**归属 |
| 实时看板 vs 日报 | 看板实时查询（含当日未闭合）；日报预计算（每日 04:00） | **两者口径必须一致**（ADM-B01） |

### 附录 D 操作日志 `before_value` / `after_value` 记录规范

| 项 | 规范 |
|---|---|
| 触发范围 | **全部写接口**（POST/PUT/DELETE）自动记录；查询接口不记录 |
| `before_value` | 操作前**关键字段**快照 JSON（非全表字段）。字段集由各接口的「影响字段」确定 |
| `after_value` | 操作后**关键字段**快照 JSON，结构与 `before_value` 对齐 |
| 单据状态类 | 记录 `{"status":"..."}`，如退款复核 `{"status":"FIRST_APPROVED"}` → `{"status":"APPROVED"}` |
| 库存类 | 记录 `{"totalStock":30000,"soldStock":5200,"availableStock":24770}` 前后值 |
| 编辑类 | 仅记录**变更字段**的前后值；未变更字段可省略 |
| 敏感字段 | 身份证/手机号/密码**一律脱敏或省略**（如 `"phone":"138****8888"`），**禁止明文落库** |
| 大对象 | 富文本/JSON 大字段只记录**摘要**（如 `"detailRich":"<changed, len=2048>"`），避免日志膨胀 |
| 空值语义 | 「新增」时 `before_value = null`；「删除」时 `after_value = null` |
| 约束 | 日志**仅追加、不可修改、不可删除**；每月 1 日归档 6 个月前冷数据（`admin-log-archive`） |

**示例（退款复核通过）**

```json
{
  "before_value": { "status": "FIRST_APPROVED" },
  "after_value": { "status": "APPROVED", "finalReviewerId": 1002, "finalReviewTime": "2026-09-28 14:03:21" }
}
```

**示例（库存调整）**

```json
{
  "before_value": { "totalStock": 30000, "lockedStock": 30, "availableStock": 24770 },
  "after_value": { "totalStock": 30500, "lockedStock": 30, "availableStock": 25270 }
}
```

---

## 9. ADM P0 需求覆盖清单

> 共 **43** 条 P0 需求，全部被第 4/5 章接口覆盖。

| 需求编号 | 需求名称 | 覆盖接口 |
|---|---|---|
| ADM-A01 | 管理员登录 | API-AUTH-01/02/03/04、API-AUTH-08（静默续期） |
| ADM-A02 | 管理员账号管理 | API-SYS-01~06、API-AUTH-05 |
| ADM-A03 | 角色管理 | API-SYS-07~12 |
| ADM-A04 | 菜单 / 权限管理 | API-SYS-13~16、API-AUTH-04 |
| ADM-A05 | 操作日志 | API-SYS-17/18 |
| ADM-B01 | 实时销售概览 | API-DASH-01 |
| ADM-B02 | 销售趋势图 | API-DASH-02 |
| ADM-C01 | 活动列表与 CRUD | API-EVT-01~05 |
| ADM-C02 | 活动上下架 | API-EVT-06/07 |
| ADM-C03 | 封面与富文本详情编辑 | API-EVT-03/04 + API-COM-01（上传） |
| ADM-C04 | 场次 / 日期管理 | API-EVT-08~11 |
| ADM-D01 | 票种 CRUD | API-TT-01~05 |
| ADM-D02 | 价格与开售 / 停售时间 | API-TT-03/04/05 |
| ADM-D03 | 库存管理与调整流水 | API-TT-06/07 |
| ADM-D04 | 限购规则 | API-TT-03/04（`limit_*` 字段） |
| ADM-D05 | 场次绑定 | API-TT-08 |
| ADM-E01 | 订单列表与多条件查询 | API-ORD-01 |
| ADM-E02 | 订单详情 | API-ORD-02 |
| ADM-E03 | 关闭订单 | API-ORD-03 |
| ADM-E04 | 退款审批流（初审→复核→原路退回） | API-REF-01~06 |
| ADM-F01 | 票券列表与查询 | 见 §10 待补说明（**P0 缺口，见下**） |
| ADM-F02 | 票券详情与状态查看 | 见 §10 待补说明（**P0 缺口**） |
| ADM-F03 | 票券补发 | 见 §10 待补说明（**P0 缺口**） |
| ADM-F04 | 票券作废 | 见 §10 待补说明（**P0 缺口**） |
| ADM-G01 | 扫码核销页（PC） | API-VER-01 |
| ADM-G02 | 移动端核销页 | API-VER-01（`client = MOBILE`） |
| ADM-G03 | 手工输码核销 | API-VER-02 |
| ADM-G04 | 核销记录 | API-VER-03 |
| ADM-G05 | 撤销核销 | API-VER-04 |
| ADM-G06 | 异常核销处理 | API-VER-01/02（错误码；失败留痕 `admin_operation_log`）+ API-VER-03（`isRevoked` 筛选）+ API-VER-04（撤销核销） |
| ADM-H01 | 报名项目 CRUD | API-SIG-01~04 |
| ADM-H02 | 报名记录列表与筛选 | API-SIG-05/06 |
| ADM-H03 | 报名审核 | API-SIG-07 |
| ADM-H04 | 资质材料查看与下载 | API-SIG-08/09 |
| ADM-I01 | 留言列表 | API-MSG-01 |
| ADM-I02 | 留言审核 | API-MSG-02/03 |
| ADM-J01 | C 端用户列表 | API-USER-01 |
| ADM-J03 | 实名信息脱敏查看（二次授权） | API-USER-07（脱敏）+ API-USER-03（明文） |
| ADM-L04 | 协议文案 | API-CMS-10/11 |
| ADM-M01 | 销售日报 | API-RPT-01 |
| ADM-M04 | 核销报表 | API-RPT-02 |
| ADM-M05 | 微信支付对账单下载 | API-RPT-03/04 |
| ADM-M06 | 报表导出与水印 | API-RPT-05/06 |

### 9.1 P0 缺口说明（ADM-F 票券管理）

> **ADM-F01 ~ F04（票券列表 / 详情 / 补发 / 作废）为 P0 需求，但本契约第 4 章未单列 `/ticket/**` 分组**（原始任务给定 13 个分组未含 `/ticket/**`）。为**闭合 P0 覆盖**，在此补充约定（实现时按 `/api/admin/ticket/**` 落库）：
>
> | 建议编号 | 方法 | 路径 | 用途 | 需求 | 权限 | 优先级 |
> |---|---|---|---|---|---|---|
> | API-TKT-01 | GET | `/ticket/list` | 票券列表（票券码/用户/活动/场次/状态/时间）；**状态筛选含独立两项：「已失效」`status = EXPIRED`、「已作废」`status = VOIDED`**（另有 待使用/已使用/转让中/已转让） | ADM-F01 | `adm:ticket:view` | P0 |
> | API-TKT-02 | GET | `/ticket/{id}` | 票券详情（票券码、二维码预览、核销记录、转让记录、`void_reason`） | ADM-F02 | `adm:ticket:view` | P0 |
> | API-TKT-03 | POST | `/ticket/{id}/reissue` | 票券补发（**事务内两步原子操作**）：**① 原票置 `VOIDED`**（`void_reason = ADMIN_VOID`，原因必填，写 `admin_operation_log`）→ **② 新建补发票券**（`source = COMPENSATE`，`qr_version = 原票 + 1`，`transfer_count = 0`，继承原票的 `realname_id` / `session_id` / `ticket_type_id`）。**第 ① 步作废后原票生成列 `dedup_key` 转 `NULL`，额度自动释放，故第 ② 步插入新票不会撞 `uk_ticket_identity`** —— 「先作废、后补发」是「一证一票 + 补发即新建」两个设计的**自然推论，不是额外约束**，无需特判。**前置状态：仅 `UNUSED`（待使用）可补发**（`USED` 已核销不可作废、`TRANSFERRING` 转让中、`EXPIRED`/`VOIDED` 无补发意义），不满足则拒绝（`40521`）。**不设补发次数上限**（每次均作废前一张并留操作日志，天然可追溯）| ADM-F03 | `adm:ticket:reissue` | P0 |
> | API-TKT-04 | POST | `/ticket/{id}/void` | 票券作废（**`status = VOIDED`** + `void_reason = ADMIN_VOID`，二次确认 + 必填原因）；**作废后生成列 `dedup_key` 转 `NULL`，即释放该证件在该场次该票种类别的额度，用户可重新购买**（与「退票（`VOIDED`）后可再购」同一机制） | ADM-F04 | `adm:ticket:void` | P0 |
> | API-TKT-05 | GET | `/ticket/{id}/transfers` | 转让记录查看（**票券**转让；通行证不可转让，无对应接口） | ADM-F05 | `adm:ticket:view` | P1 |
>
> 关键口径：①**已核销（`USED`）票券不可作废**；②作废为**独立状态 `VOIDED`**（`ticket.status` 六值），**不再映射为 `EXPIRED`**；`EXPIRED` 仅表示场次有效期届满的**自然失效**，两者在列表筛选与统计中为不同取值；③作废**默认不回滚库存**（BR-STK-011 ④）；④补发写 `admin_operation_log`，同一票券同一时刻仅一个有效码；⑤作废动作的日志 `after_value` 记录 `status = VOIDED`。
> 对应权限标识追加 3 个：`adm:ticket:view`、`adm:ticket:reissue`、`adm:ticket:void`（合计权限标识变为 **87** 个）。

### 9.2 个别 P0 未单列或需确认的说明

| 需求 | 说明 |
|---|---|
| ADM-F01~F04 | 已在上表 §9.1 补充，**建议在正式评审时把 `/ticket/**` 提升为第 14 个业务分组** |
| ADM-K05（P2） | 「积分规则配置」按产品决策 #6 **本期不做积分**，契约中**不提供任何接口**（非缺口，属主动排除） |
| ADM-A06 / A07（P1） | 登录日志、数据字典为 P1，仅列清单（§6.1），未在第 5 章展开 |
| ADM-C05（P2） | 活动复制为 P2，仅列清单（§6.2） |

---

## 10. 需用户确认的点（写文档时所做的合理假设）

| # | 事项 | 本文档采用 | 需确认 |
|---|---|---|---|
| 1 | **`/ticket/**` 是否独立分组** | 因原始分组未含，补在 §9.1；权限标识 +3 | 是否提升为正式分组并补字段级展开 |
| 2 | 票种「一票种多场次」绑定 | 采用 `session_id` 单值 + `session_bind_type`；接口预留 `sessionIds` 数组扩展点 | 一期是否需要多场次绑定 |
| 3 | 退款失败状态 | **已裁决**：`refund_apply.status` 为**七值**，`FAILED`（退款失败待人工）为独立状态；可重试回 `REFUNDING`，或由财务降级 `REJECTED` | 已对齐（原 D-03 冲突关闭） |
| 4 | 票券作废状态 | **已裁决**：`ticket.status` 为**六值**，作废为独立 `VOIDED`；`EXPIRED` 仅表示自然失效 | 已对齐（原 D-16 冲突关闭） |
| 5 | 撤销核销时间窗 | **已裁决（2026-09-29）：720 分钟 = 12 小时**（0=不限） | 已关闭 |
| 6 | 退款免复核直通 | `refund.auto_approve_amount` 默认 **0**（关闭直通） | 是否设小额直通阈值 |
| 7 | 库存回滚 | 由 `ticket_type.refund_rollback_stock` 决定，默认 `true`（D-06） | 展会类是否改为不回滚 |
| 8 | 导出阈值 / 限流 | 异步阈值 10000 行；同账号并发导出 ≤ 1 | 阈值与并发数是否调整 |
| 9 | 统一响应体 | `{code,message,data,traceId}` + 分页 `{list,total,pageNum,pageSize}` | 需与 C 端契约作者最终对齐（已发协调消息） |
| 10 | 活动取消自动全额直退 | 本期不做（D-05 方案②） | 是否需自动直退能力 |
| 11 | 公告与 Banner 配置键 | 复用 `cms_config` / `banner` 表，未新增实体 | 公告是否需独立表 |
| 12 | 数据字典 P1 | 接口仅列清单，未展开字段 | 是否把字典提前到 P0 |

---

> 文档结束。本契约基线冻结后，由后端按第 4/5/9 章落 `admin_menu`（含 87 个权限标识）、Controller 与 DTO；前端按第 2/4/7 章实现 Axios 拦截器、`v-permission` 指令与角色菜单；测试按第 3/5 章错误码与附录 B/C/D 编写用例。













---

# 第二篇 · C 端接口契约（原 API-CONTRACT-MINIAPP）


> 🔴 **本文是「契约基线」，不是现状报告。**
> **现状（2026-10-14 复核）**：§4 的 43 条 **P0 全数落地（100%）**；§6 的 20 条 P1/P2
> **16 条已落地（48 → 64 端点），编译 + 冒烟已通过**（health / doc.html / pay-notify 全绿）；
> **逐域真实回归仍未跑**（见 [`ROADMAP-AND-STATUS.md §一`](ROADMAP-AND-STATUS.md) 批次 1）。
> 端点层口径 **62 / 63**（唯一未匹配 `API-C-114` 为 `?group=xxx` 查询串造成的比对假阴性，端点实存）。
> 小程序前端**真实可用完成度 62%**（见 [`ROADMAP-AND-STATUS.md §三`](ROADMAP-AND-STATUS.md)）。
> → 后端实测数据见 [`ROADMAP-AND-STATUS.md §四`](ROADMAP-AND-STATUS.md)（文首含 2026-10-14 复核块）
>
> **本文与现状的已知差异（2026-10-14 复核）**：
>
> **① §6的 20 条 P1/P2，16 条已落地**（编译/冒烟已过，逐域回归验证前不得计入可用完成度）
>
> | 优先级 | 状态 | 编号 |
> |---|---:|---|
> | P1 | **12 条已落地** | `API-C-102/103/104/105/106/107/108/109/110/111/112/116` |
> | P2 | **4 条已落地** | `API-C-117/118/119/120` |
> | **P0** | **0** | ✅ §4 的 43 条（P0 31 + P1★ 12）全部落地 |
>
> **② 文档数字巧合警告（必须先读）**
> §4 登记 **43** 条P0 与代码侧**47** 个方法级 mapping **不是同一个数**，历史上曾同为 43（v2.0 时点）——
> **那正是巧合**。且「代码有 47 个」**不可反推**「契约 43 条已100% 覆盖」，也不可反推「实现超契约」。
> 契约与代码**从未逐条对齐**，需要时须按 `(HTTP方法, 路径)` 双向差集实测。
>
> **③ 前端尚未联调**
> 后端接口存在 ≠ 前端可用。61 处 `mock.resolve` 分支 + 1493 行 fixtures 一行未回收，
> **逐域真实后端回归从未跑过**，支付链路结构性降级（演示档跳过 `wx.requestPayment`）。
>
> **④ 支付相关（SDK 已接入，真实起调待商户号）**
> `API-C-114/115`（`/api/cms/**`）已落地，B2 阻塞清零 ✅。
> `WxPayProviderReal` 四方法已全部实现（`wechatpay-java` 0.2.17，2026-10-14），`PayNotifyController` 验签链路已通；
> **真实验签与真实退款尚未实测**（商户号材料未到位）。不安全默认值已拆除：
> `WxPayProviderStartupGuard` 对空白/非法值/生产类 profile+stub 拒绝启动（stub 档 `verifyNotify` 恒 true 仅存于本地显式声明场景）。
>
> ---
>
> 版本：**v1.0** ｜ 日期：2026-09-28 ｜ 项目代号：`manzhan_ticket` ｜ 服务：`manzhan-api-c`
> 定位：本文件是 C 端前后端**并行开发**的唯一接口依据；前端按本文构造请求、后端按本文实现契约。

---

## 1. 文档信息

| 项 | 内容 |
|---|---|
| 文档名称 | 漫展票务系统 微信小程序 C 端接口契约文档 |
| 版本 | **v1.0** |
| 日期 | 2026-09-28 |
| 语言 | 中文 |
| 对应服务 | `manzhan-api-c`（Spring Boot 3 独立进程） |
| 服务端口 | **8080**（仅监听 `127.0.0.1`，经 Nginx 对外） |
| 接口前缀 | `/api/**`（**不含** `/api/admin/**`，后者由 `manzhan-api-admin` 承载） |
| 上游文档 | `PRD.md`（C 端需求，编号 SYS/TIC/SIG/ME）、`PRD.md（管理端篇）`、`ARCHITECTURE.md`（双应用部署与鉴权双体系）、`ARCHITECTURE.md（数据模型篇）`（33 表字段级定义 + 枚举字典，**字段命名唯一来源**）、`BUSINESS-RULES.md`（7 状态机 + 业务规则 + 校验规则，**规则编号唯一来源**） |
| 下游产物 | 小程序端请求封装、后端 Controller / DTO、Knife4j 接口定义、接口测试用例 |
| 技术栈 | Java 21 + Spring Boot 3.5 + MyBatis-Plus + MySQL 8 + Redis + Spring Security + JWT + Knife4j |
| 取值范围 | 仅覆盖 C 端（微信小程序）接口；管理端接口见 `API-CONTRACTS.md（管理端篇）` |

### 1.1 本期硬约束（接口层必须遵守）

| # | 约束 | 接口层体现 |
|---|---|---|
| 1 | 单体主办方自营，无多租户 | 所有接口无 `tenantId` 参数 |
| 2 | 购票与入场强制实名 | 下单/支付/申请退票/发起转让/领取转让/通行证申请均要求已实名 |
| 3 | 留言板纯社区展示，禁止交易内容 | 发布留言前敏感词拦截（`BR-MSG-001~003`） |
| 4 | 通行证 `pass.type` 七值（STAFF / EXHIBITOR / PARTNER / GUEST / PRESS / COSER_FREE / OFFICIAL_PHOTOGRAPHER），全部类型**免门票**，**不可转让** | 无通行证转让接口；转让接口仅接受 `ticket` |
| 5 | 多次入场是 VIP 票种特权 | 票券详情返回 `usedCount` / `entryLimit` |
| 6 | 退款不支持自助退票 | C 端仅 `POST /api/orders/{id}/refund` 提交申请；**无退款执行/审批接口** |
| 7 | **本期不做积分** | 全文**无** `/api/points/**`、积分账户、积分流水 |
| 8 | 本期不做黑卡会员 | 无会员等级接口 |
| 9 | 全新自建，不做实体票认证 | 无实体票认证接口 |
| 10 | C 端底部导航 3 项：购票 / 报名 / 我的 | 无独立积分 Tab 接口 |
| 11 | C 端原生小程序 | 全部接口返回 JSON，无 SSR |

---

## 2. 通用约定

### 2.1 环境与地址

| 项 | dev | prod |
|---|---|---|
| BaseURL | `http://127.0.0.1:8080` | `https://api.manzhan.example.com` |
| 路径前缀 | `/api` | `/api` |
| Knife4j 文档 | `http://127.0.0.1:8080/doc.html` | **生产环境关闭** |
| 健康检查 | `/actuator/health`（仅本机） | 同左 |

| 通用项 | 约定 |
|---|---|
| 字符集 | UTF-8（`Content-Type: application/json;charset=UTF-8`） |
| 请求方法 | GET（查询）/ POST（创建、动作）/ PUT（更新）/ DELETE（删除） |
| 时间格式 | `yyyy-MM-dd HH:mm:ss`，时区固定 **GMT+8（Asia/Shanghai）**；`DATE` 类型字段格式 `yyyy-MM-dd` |
| **金额格式** | **一律整数「分」**（`BIGINT`），字段名以 `Amount` 结尾；前端展示层自行 `/100` 保留 2 位小数，**接口不得传「元」或小数** |
| 布尔格式 | 接口层统一 `true` / `false`（DB 层 `TINYINT(1)` 0/1） |
| Long 精度 | 所有 ID 类字段（雪花 ID）后端序列化为 **字符串**，前端按 `string` 处理，避免 JS 精度丢失 |
| 空值 | 可选字段无值时返回 `null`，不返回空字符串 |
| 时区计算 | 所有业务时间以服务端时钟为准，**不信任客户端传入时间** |

### 2.2 鉴权方式

| 项 | 约定 |
|---|---|
| 登录换取 | `POST /api/auth/wx-login`（微信 `code` → `openid` → 签发 JWT） |
| 传递方式 | 请求头 `Authorization: Bearer <accessToken>` |
| 令牌类型 | JWT，签名密钥 `jwt.c.secret`（管理端 `jwt.admin.secret` 与之不同，令牌互不通用） |
| Claims | `userId`（`user.id`）、`openid`、`iat`、`exp`、`jti`、`typ`（`ACCESS` / `REFRESH`） |
| accessToken 有效期 | **2 小时**（可配置，`jwt.c.access-ttl`） |
| refreshToken 有效期 | **30 天**（可配置，`jwt.c.refresh-ttl`；**待业务确认**） |
| 刷新策略 | accessToken 过期 → `POST /api/auth/refresh` 静默续期；refreshToken 失效 → 前端引导重新登录 |
| 会话缓存 | Redis `c:session:{userId}`，登出/封禁时失效（封禁即时生效） |
| 鉴权失败 | 统一返回 HTTP `401` + 业务码 `40001` |

**免登录白名单（`permitAll`）**

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/auth/wx-login` | 微信登录 |
| POST | `/api/auth/refresh` | 刷新令牌 |
| POST | `/api/pay/notify` | 微信支付回调（**另走验签，不走 JWT**） |
| GET | `/api/events` | 活动列表（游客可见） |
| GET | `/api/events/{id}` | 活动详情（游客可见） |
| GET | `/api/events/{id}/sessions` | 场次列表（游客可见） |
| GET | `/api/events/{id}/ticket-types` | 票种列表（游客可见） |
| GET | `/api/events/{id}/signup-items` | 报名项目列表（游客可见） |
| GET | `/api/events/{id}/venue-map` | 场馆地图/导航坐标（游客可见，**2026-10-28 补齐**，见 §7.3 说明） |
| GET | `/api/events/{id}/messages` | 留言列表（游客可见） |
| GET | `/api/banners` | Banner（P1） |
| GET | `/api/cms/**` | 协议/客服/公告配置（P1） |

> 其余全部接口**必须登录**；标注「需实名」的接口在登录基础上校验 `user.realname_verified = 1` 且存在 `realname.verify_status = VERIFIED` 记录。

### 2.3 统一响应体

```json
{
  "code": 0,
  "message": "success",
  "data": {},
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `code` | int | 业务状态码。`0` = 成功；非 0 = 业务失败，取值见第 3 章 |
| `message` | string | 用户可见提示文案（成功固定 `success`；失败为可直接 Toast 的中文文案） |
| `data` | object / array / null | 业务数据；无数据返回 `null`（**不省略字段**） |
| `traceId` | string | 服务端生成的链路追踪 ID，同时通过响应头 `X-Trace-Id` 返回，排障时提供给客服 |

**约定**
- HTTP 状态码与业务码解耦：业务失败默认 HTTP `200` + 非 0 业务码；仅**鉴权失败**返回 `401`、**越权**返回 `403`、**限流**返回 `429`、**系统异常**返回 `500`。
- 前端判定标准：**只认 `code`**；`code === 0` 为成功，否则取 `message` 提示。
- 成功码：`0`。参数校验失败统一 `40002`。

### 2.4 分页约定

**请求参数（Query / Body 通用）**

| 参数名 | 类型 | 必填 | 默认值 | 说明 |
|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | 页码，从 1 开始 |
| `pageSize` | int | 否 | 20 | 每页条数，**最大 100**，超过则取 100 |

**响应结构（`data` 内）**

```json
{
  "list": [],
  "total": 137,
  "pageNum": 1,
  "pageSize": 20,
  "hasNext": true
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `list` | array | 当前页数据列表 |
| `total` | long | 总条数 |
| `pageNum` | int | 当前页码 |
| `pageSize` | int | 每页条数 |
| `hasNext` | boolean | 是否还有下一页（`pageNum * pageSize < total`） |

> 列表统一 `created_at DESC, id DESC` 排序；票种标签按 `sort` 升序。底部无更多数据时 `hasNext = false`，对应 PRD「没有更多活动啦~」占位。

### 2.5 幂等约定

| 接口 | 幂等键 | 实现 |
|---|---|---|
| `POST /api/orders` 创建订单 | Header `X-Idempotency-Key`（客户端 UUID） | Redis `c:idem:order:{userId}:{key}`，TTL 24h，命中直接返回首次订单 |
| `POST /api/orders/{id}/pay` 发起支付 | 订单 `order_no` | 同一订单重复调用返回缓存的 `prepay_id` 与支付参数；已 `PAID` 直接返回 `40202` |
| `POST /api/pay/notify` 支付回调 | 微信 `transaction_id` | 唯一键 `uk_payment_transaction_id` 去重（`BR-PAY-003`），重复回调直接返回成功 |
| `POST /api/events/{id}/messages` 发布留言 | Header `X-Idempotency-Key` | Redis `c:idem:msg:{userId}:{key}` TTL 1h + 内容 1 小时内去重（`BR-MSG-004`） |
| `POST /api/signup-records` 提交报名 | Header `X-Idempotency-Key` | Redis `c:idem:signup:{userId}:{key}` TTL 10min + 非终态唯一（`BR-SIG-006`） |
| `POST /api/orders/{id}/refund` 退票申请 | 订单 `order_id` | 同一订单同一时刻最多 1 条非终态申请（`BR-VAL-030`），重复提交返回既有申请单 |
| `POST /api/transfers` 发起转让 | 凭证 ID（`ticketId`） | 同一凭证同时最多 1 条 `PENDING` 转让单 |
| `POST /api/transfers/{id}/claim` 领取转让 | 转让单 ID | 分布式锁 `biz:lock:transfer:claim:{transferId}`（`BR-MSG-012`） |
| `POST /api/pass-applies` 通行证申请 | 用户 + 活动 + 类型 | 同活动同类型仅允许 1 条非终态申请（`BR-PASS-002`） |
| `POST /api/files/upload` 文件上传 | Header `X-Idempotency-Key`（可选） | 按文件 SHA-256 去重，重复返回同一 URL |

### 2.6 限流约定

| 接口/场景 | 限流维度 | 阈值（默认，可配置） |
|---|---|---|
| `POST /api/orders` | 用户 | 10 次 / 分钟 |
| `POST /api/orders/{id}/pay` | 用户 | 10 次 / 分钟 |
| `POST /api/auth/wx-login` | IP | 20 次 / 分钟 |
| `POST /api/events/{id}/messages` | 用户 + 活动 | 5 分钟 3 条（`BR-MSG-004`） |
| `POST /api/realname` | 用户 | 10 次 / 小时 |
| `POST /api/files/upload` | 用户 | 30 次 / 小时 |
| 其余读接口 | 用户 / IP | 120 次 / 分钟 |

> 触发限流返回 HTTP `429` + 业务码 `40004`；实现用 Redis 令牌桶，key 前缀 `c:limit:`。

### 2.7 埋点 / 追踪头

| 方向 | Header | 必填 | 说明 |
|---|---|---|---|
| 请求 | `X-Request-Id` | 是 | 客户端生成的请求唯一 ID（UUID），服务端透传并写入日志 |
| 请求 | `X-Client-Version` | 是 | 小程序版本号，如 `1.0.0` |
| 请求 | `X-Channel` | 否 | 固定 `MINIAPP`（默认） |
| 请求 | `X-Device-Id` | 否 | 设备标识（用于风控，非实名） |
| 响应 | `X-Trace-Id` | 是 | 服务端链路 ID（与响应体 `traceId` 一致） |

---

## 3. 统一错误码总表

> 错误码沿用 `BUSINESS-RULES.md` 第 5 章分段规则：`400xx` 通用/鉴权、`401xx` 实名、`402xx` 订单、`403xx` 库存、`404xx` 支付、`405xx` 核销（管理端）、`406xx` 退款、`407xx` 报名、`408xx` 留言/转让、`409xx` 通行证、`410xx` 活动/票种、`411xx` 营销。
> 「HTTP 状态」列为该业务码对应的 HTTP 状态码；提示文案为**用户可见的实际文案**（`{n}` 为运行时替换变量）。

### 3.1 通用

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `0` | 200 | success | 成功 | — |
| `40000` | 500 | 系统繁忙，请稍后重试 | 未捕获异常 / DB 异常 / Redis 异常 | — |
| `40002` | 400 | 参数不合法 | 请求参数非空 / 类型 / 长度校验失败 | `BR-VAL-002` |
| `40004` | 429 | 操作过于频繁，请稍后再试 | 触发限流 | — |
| `40005` | 200 | 请求重复提交，请勿重复操作 | 幂等键命中且首次请求仍在处理中 | — |
| `40006` | 200 | 文件上传失败，请重试 | OSS/MinIO 上传异常 | — |

> **变更说明（2026-10-01 拍板）**：C 端沿用共享 `GlobalExceptionHandler`，Bean Validation
> 参数校验失败统一返回 **HTTP 400**（与管理端口径一致）；业务层显式
> `throw new BizException(40002, ...)`（int 构造）仍为 HTTP 200。

### 3.2 鉴权与用户

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `40001` | 401 | 登录已过期，请重新登录 | JWT 缺失 / 过期 / 签名失败 / 会话已失效 | `BR-VAL-001` |
| `40003` | 403 | 无权访问该资源 | 资源归属校验失败（访问他人订单/票券/报名） | `BR-VAL-003` |
| `40011` | 200 | 微信登录失败，请重试 | `code2session` 调用失败 / code 无效 | SYS-001 |
| `40012` | 200 | 账号已被限制，请联系客服 | `user.status = BANNED` | `BR-BUY-015` |
| `40013` | 200 | 账号已注销 | `user.status = CANCELLED` | — |
| `40014` | 401 | 登录状态已失效，请重新登录 | refreshToken 无效 / 过期 / 已使用 | SYS-001 |
| `40015` | 200 | 昵称或头像不合法 | 资料更新字段校验失败 | SYS-002 |

### 3.3 活动与票务（活动 / 场次 / 票种 / 购物车 / 库存）

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `41001` | 200 | 该票种暂未开售，开售时间 {time} | `now < ticket_type.sale_start_time` | `BR-BUY-006` / `BR-VAL-008` |
| `41002` | 200 | 该活动已下架，无法购买 | `event.status != ON_SALE` | `BR-BUY-007` / `BR-VAL-010` |
| `41003` | 200 | 该票种已停止售卖 | 超过 `sale_end_time` 或 `status = OFF_SHELF` | `BR-BUY-006` |
| `41004` | 200 | 该活动已结束，无法购买 | `event.status = FINISHED` | `BR-BUY-007` |
| `41005` | 200 | 该活动不存在或已下架 | 活动不存在 / 非 `ON_SALE` 且非本人历史订单 | 3.5 活动状态机 |
| `41006` | 200 | 该票种不存在或不可售 | 票种不存在 / `status = DRAFT` | ADM-D02 |
| `41007` | 200 | 该场次门票已售罄 | 场次容量已满 | `BR-BUY-009` |
| `41008` | 200 | 该场次暂不可用 | `event_session.status = DISABLED` | ADM-C04 |
| `41009` | 200 | 不同活动的门票请分开下单 | 一个订单跨多个活动 | `BR-BUY-013` |
| `41010` | 200 | 该票种已失效，无法结算 | 购物车项 `status = INVALID` | `BR-BUY-011` |
| `41011` | 200 | 所选票种均已失效，请重新选择 | 购物车内全部项失效 | `BR-BUY-011` |
| `41012` | 200 | 购物车记录不存在 | `cart_item` 不存在 / 归属他人 | `BR-VAL-003` |
| `40301` | 200 | 该票种已售罄 | 加购时可售库存为 0 | `BR-VAL-009` / `BR-STK-010` |
| `40302` | 200 | 当前票种库存不足，请选择其他票种 | Redis 预扣失败 | `BR-STK-001` / `BR-VAL-016` |
| `40303` | 200 | {票种名} 库存不足，已自动移除，其余票种可继续下单 | 购物车部分项预扣失败 | `BR-BUY-012` |

> 管理端/核销端专用（`404xx` 以外）：`405xx` 核销、`40303`/`40304` 库存调整、`41011`~`41012` 管理端配置类校验不在 C 端契约范围，详见 `API-CONTRACTS.md（管理端篇）`。

### 3.4 订单与支付

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `40201` | 200 | 订单已关闭，无法支付 | 对 `CLOSED` 订单发起支付 | 3.1.3 |
| `40202` | 200 | 该订单已完成支付 | 对 `PAID` 订单重复支付 | `BR-PAY-003` |
| `40204` | 200 | 该订单已完成退款 | 对 `REFUNDED` 订单发起支付 | 3.1.3 |
| `40205` | 200 | 订单状态不支持该操作 | 非法状态流转 | `C4` 订单状态机不可逆 |
| `40211` | 200 | 该证件号已购买过本场次门票，超出限购数量（限购 {n} 张） | 按身份证限购超限 | `BR-BUY-002` / `BR-RN-006` / `BR-VAL-012` |
| `40212` | 200 | 单笔订单最多购买 {n} 张门票 | 每单上限超限 | `BR-BUY-003` / `BR-VAL-013` |
| `40213` | 200 | 请选择要购买的场次日期 | 按天购票未传 `sessionId` | `BR-BUY-008` / `BR-VAL-014` |
| `40213` | 200 | 所选票种不适用于该场次日期 | 票种与场次不匹配 | `BR-BUY-008` |
| `40214` | 200 | 请为每张门票选择入场人实名信息 | 票券未绑定 `realnameId` | `BR-BUY-014` / `BR-VAL-015` |
| `40215` | 200 | 账号已被限制交易，请联系客服 | 封禁用户下单 | `BR-BUY-015` / `BR-VAL-017` |
| `40216` | 200 | 订单不存在或无权访问 | 订单不存在 / 归属他人 | `BR-VAL-003` |
| `40217` | 200 | 订单已超时，请重新下单 | 支付时已过 `expire_time` | `BR-PAY-001` |
| `40218` | 200 | 该证件在本场次已购买过同类门票，无法重复购买 | 命中数据库唯一约束 `uk_ticket_identity`（同一证件 + 同一场次 + 同一票种类别已存在有效票） | `BR-BUY-002` / `BR-BUY-014` / `BR-RN-014` |
| `40401` | 200 | 订单已关闭，无法支付 | 支付前置校验失败（同 `40201`） | `BR-PAY-001` / `BR-VAL-018` |
| `40402` | 500 | 支付回调验签失败 | 微信回调验签不通过 | `BR-PAY-004` / `BR-VAL-019` |
| `40403` | 500 | 支付金额不一致 | 回调金额 ≠ `order.pay_amount` | `BR-PAY-002` / `BR-VAL-020` |
| `40404` | 200 | 微信下单失败，请稍后重试 | 微信统一下单 API 异常 | TIC-010 |
| `40405` | 200 | 支付结果处理中，请稍后查看 | 主动查单未终态 | `BR-PAY-006` |

### 3.5 退款（申请与进度查询）

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `40601` | 200 | 活动已开始，门票不支持退款 | `now > session.start_time` | `BR-REF-004` / `BR-VAL-029` |
| `40602` | 200 | 已超过退票截止时间（活动开始前 {n} 小时），无法申请退票 | 超过 `refund.deadline_hours` | `BR-REF-005` / `BR-VAL-029` |
| `40603` | 200 | 该门票已失效，无法申请退票 | 票券 `status = EXPIRED` | `BR-REF-006` / `BR-VAL-029` |
| `40604` | 200 | 您已提交过退票申请，请勿重复提交 | 存在非终态退款申请 | `BR-VAL-030` |
| `40605` | 200 | 该订单当前状态不支持申请退票 | 订单非 `PAID` | `BR-REF-002` |
| `40606` | 200 | 已核销的门票不支持退款 | 申请含 `USED` 票券且全部不可退 | `BR-REF-003` |
| `40607` | 200 | 退款申请不存在或无权访问 | 越权访问退款单 | `BR-VAL-003` |
| `40608` | 200 | 该票券正在转让中，暂不可申请退款 | 票券 `status = TRANSFERRING` | `BR-REF-002` |

### 3.6 报名

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `40701` | 200 | 您已完成签到，不可重复签到 | 重复签到 | `BR-SIG-010` / `BR-VAL-039` |
| `40702` | 200 | 该报名未通过，无法重新提交 | `REJECTED` 记录重新提交 | 3.4.3 |
| `40703` | 200 | 已超过重新提交次数上限（{n} 次），请联系主办方 | `return_count >= signup.max_resubmit` | `BR-SIG-008` / `BR-VAL-038` |
| `40704` | 200 | 报名已结束，无法提交 | 超出报名窗口 | `BR-SIG-001` / `BR-VAL-034` |
| `40704` | 200 | 报名尚未开始 | 早于 `signup_start_time` | `BR-SIG-001` |
| `40705` | 200 | 该报名已退回，等待用户重新提交 | 管理端重复审核 | 3.4.3 |
| `40706` | 200 | 该报名项目已结束 | `signup_item.status` 为 `CLOSED`/`FINISHED` | `BR-SIG-002` |
| `40707` | 200 | 该报名名额已满 | `quota` 已满 | `BR-SIG-003` |
| `40711` | 200 | 请完整填写报名信息 | 必填字段缺失 | `BR-SIG-004` / `BR-VAL-035` |
| `40712` | 200 | 文件大小不得超过 {n}MB | 附件超限 | `BR-SIG-005` / `BR-VAL-036` |
| `40712` | 200 | 仅支持 jpg/png/pdf 格式 | 附件格式非法 | `BR-SIG-005` |
| `40713` | 200 | 您已报名该项目，请勿重复提交 | 存在非终态报名记录 | `BR-SIG-006` / `BR-VAL-037` |
| `40714` | 200 | 报名记录不存在或无权访问 | 越权访问报名记录 | `BR-VAL-003` |

### 3.7 实名

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `40101` | 200 | 身份证号格式不正确，请检查后重新输入 | 格式 / 校验位不符 | `BR-RN-002` / `BR-VAL-004` |
| `40102` | 200 | 该证件号已被其他账号绑定，请勿重复实名 | 证件号全局唯一冲突 | `BR-RN-004` / `BR-VAL-005` |
| `40103` | 200 | 实名信息最多添加 {n} 条 | 实名数量超上限 | `BR-RN-005` / `BR-VAL-006` |
| `40104` | 200 | 该实名已用于购票，不可删除 | 实名已被订单引用 | `BR-RN-012` / `BR-VAL-007` |
| `40105` | 200 | 请输入真实的姓名 | 姓名格式不符 | `BR-RN-003` |
| `40106` | 200 | 暂仅支持中华人民共和国居民身份证 | 证件类型非 `ID_CARD` | `BR-RN-001` |
| `40110` | 200 | 购票需完成实名认证，请先完成实名登记 | 未完成实名即下单/支付/申请退款等 | `BR-BUY-001` / `BR-VAL-011` |
| `40111` | 200 | 实名信息不存在或无权访问 | 越权访问实名记录 | `BR-VAL-003` |

### 3.8 留言与转让

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `40801` | 200 | 留言包含违规内容（涉及票务交易），请修改后再发布 | 命中敏感词且策略为 `REJECT` | `BR-MSG-001~003` / `BR-VAL-040` |
| `40802` | 200 | 留言过于频繁，请稍后再试 | 触发留言频率限制 | `BR-MSG-004` / `BR-VAL-041` |
| `40802` | 200 | 请勿重复发布相同内容 | 内容 1 小时内重复 | `BR-MSG-004` |
| `40803` | 200 | 账号已被限制，暂无法发布留言 | `user.status = BANNED` | `BR-MSG-008` / `BR-VAL-042` |
| `40804` | 200 | 留言内容长度需在 1-1000 字之间 | 内容长度越界 | — |
| `40805` | 200 | 该活动已结束，留言板已关闭 | 活动 `FINISHED` 后发布 | `BR-MSG-009` |
| `40811` | 200 | 已核销/已失效/退款中的票券不支持转让 | 转让前置条件不满足 | `BR-MSG-010` / `BR-VAL-043` |
| `40814` | 200 | 该票券已转让过，不可再次转让 | 超过 `transfer.max_times` | `BR-MSG-010` |
| `40812` | 200 | 请先完成实名认证后再领取 | 领取人未实名 | `BR-MSG-011` / `BR-VAL-044` |
| `40812` | 200 | 不能领取自己发起的转让 | 领取人 = 发起人 | `BR-MSG-011` |
| `40812` | 200 | 该转让已过期 | 转让单已 `EXPIRED`/`CANCELLED` | `BR-MSG-011` |
| `40813` | 200 | 该票券已被他人领取 | 并发领取 | `BR-MSG-012` / `BR-VAL-045` |

### 3.9 通行证

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `40901` | 200 | 通行证类型不合法 | `pass.type` 不在七值枚举内 | `BR-PASS-001` |
| `40902` | 200 | 您已持有该活动的通行证，请勿重复申请 | 同活动同类型存在有效通行证 / 非终态申请 | `BR-PASS-002` |
| `40903` | 200 | 请完整填写 coser 信息并上传 cos 作品 | `COSER_FREE` 材料缺失 | `BR-PASS-003` |
| `40904` | 200 | 请上传摄影作品集以证明摄影资质 | `OFFICIAL_PHOTOGRAPHER` 材料缺失 | `BR-PASS-004` |
| `40905` | 200 | 工作人员通行证需由主办方发放 | 自助申请 `STAFF` | `BR-PASS-005` |
| `40906` | 200 | 通行证不存在或无权访问 | 越权访问通行证 | `BR-VAL-003` |
| `40907` | 200 | 该活动暂不开放通行证申请 | 活动未开放对应类型申请 | — |
| `40815` | 200 | 该类型通行证不支持转让 | 通行证转让（本期全部禁止） | 产品决策 #4 |

### 3.10 优惠券（使用与抵扣，2026-10-16 新增）

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `41101` | 200 | 优惠券不存在或不可用 | 券不存在 / 归属他人 / 已作废 / 未到生效时间 | `BR-COUPON-001` |
| `41102` | 200 | 该优惠券已被使用 | 券 `status = USED`；或并发抢占失败（条件更新命中 0 行） | `BR-COUPON-002` |
| `41103` | 200 | 该优惠券已过期 | 超出 `coupon.valid_end_time` | `BR-COUPON-003` |
| `41104` | 200 | 订单金额未达到优惠券使用门槛（满 {n} 元可用） | 可用范围内票种小计 < `coupon.min_amount` | `BR-COUPON-004` |
| `41105` | 200 | 该优惠券不适用于当前活动或票种 | `scope_type` / `scope_ids` 与订单明细无交集 | `BR-COUPON-005` |

---

## 4. 接口清单总览

> 「优先级」以 PRD 为准；标 `★` 的接口虽 PRD 为 P1，但按本项目团队决策**随 MVP 一并交付**并在第 5 章展开。
> 「需登录」「需实名」：`Y` 是，`N` 否，`—` 不适用。

| 接口编号 | 方法 | 路径 | 用途 | 需求编号 | 优先级 | 需登录 | 需实名 |
|---|---|---|---|---|---|:--:|:--:|
| **A. 登录与用户** | | | | | | | |
| API-C-001 | POST | `/api/auth/wx-login` | 微信 code 换登录态（JWT） | SYS-001 | P0 | N | N |
| API-C-002 | POST | `/api/auth/refresh` | 刷新令牌 | SYS-001 | P0 | N | N |
| API-C-003 | GET | `/api/user/profile` | 获取当前用户资料 | SYS-002 / ME-001 | P0 | Y | N |
| API-C-004 | PUT | `/api/user/profile` | 更新昵称 / 头像 | SYS-002 | P0 | Y | N |
| **B. 活动浏览** | | | | | | | |
| API-C-005 | GET | `/api/events` | 活动列表（分页） | TIC-003 | P0 | N | N |
| API-C-006 | GET | `/api/events/{id}` | 活动详情（含规则富文本） | TIC-004 / TIC-005 | P0 | N | N |
| API-C-007 | GET | `/api/events/{id}/sessions` | 场次列表（按天购票） | TIC-012 | P0 | N | N |
| API-C-008 | GET | `/api/events/{id}/ticket-types` | 票种列表（价格区间 / 可售状态） | TIC-006 / TIC-007 | P0 | N | N |
| **C. 购物车** | | | | | | | |
| API-C-009 | POST | `/api/cart/items` | 加入购物车 | TIC-008 | P0 | Y | N |
| API-C-010 | GET | `/api/cart` | 购物车列表（含失效项） | TIC-008 | P0 | Y | N |
| API-C-011 | PUT | `/api/cart/items/{id}` | 修改数量 / 勾选状态 | TIC-008 | P0 | Y | N |
| API-C-012 | DELETE | `/api/cart/items/{id}` | 删除购物车项 | TIC-008 | P0 | Y | N |
| **D. 下单与支付** | | | | | | | |
| API-C-013 | POST | `/api/orders` | 创建订单（库存预占 + 实名校验） | TIC-009 | P0 | Y | **Y** |
| API-C-014 | GET | `/api/orders` | 订单列表（按 Tab 筛选） | ME-003 / ME-006 | P0 | Y | N |
| API-C-015 | GET | `/api/orders/summary` | 订单状态统计（Tab 角标） | ME-003 | P0 | Y | N |
| API-C-016 | GET | `/api/orders/{id}` | 订单详情 | ME-007 | P0 | Y | N |
| API-C-017 | POST | `/api/orders/{id}/cancel` | 取消订单并释放库存 | ME-006 / TIC-009 | P0 | Y | Y |
| API-C-018 | POST | `/api/orders/{id}/pay` | 发起支付（返回微信支付参数） | TIC-010 | P0 | Y | **Y** |
| API-C-019 | POST | `/api/pay/notify` | 微信支付回调通知（幂等） | TIC-010 | P0 | N | N |
| **E. 票券** | | | | | | | |
| API-C-020 | GET | `/api/tickets` | 票券列表（按状态筛选） | ME-002 / ME-004 | P0 | Y | N |
| API-C-021 | GET | `/api/tickets/summary` | 票券状态统计（Tab 角标） | ME-002 | P0 | Y | N |
| API-C-022 | GET | `/api/tickets/{id}` | 票券详情（含核销二维码） | ME-005 | P0 | Y | N |
| **F. 报名** | | | | | | | |
| API-C-023 | GET | `/api/events/{id}/signup-items` | 报名项目列表 | SIG-004 | P0 | N | N |
| API-C-024 | POST | `/api/signup-records` | 提交报名（含材料上传） | SIG-005 | P0 | Y | N |
| API-C-025 | GET | `/api/signup-records` | 我的报名记录（状态筛选） | SIG-002 / SIG-006 | P0 | Y | N |
| API-C-026 | GET | `/api/signup-records/summary` | 报名状态统计（Tab 角标） | SIG-006 | P0 | Y | N |
| API-C-027 | GET | `/api/signup-records/{id}` | 报名详情与审核意见 | SIG-006 | P0 | Y | N |
| **G. 实名** | | | | | | | |
| API-C-028 | GET | `/api/realname` | 实名列表（脱敏） | ME-008 | P0 | Y | N |
| API-C-029 | POST | `/api/realname` | 新增实名 | ME-008 | P0 | Y | N |
| API-C-030 | DELETE | `/api/realname/{id}` | 删除实名 | ME-008 | P0 | Y | N |
| **H. 留言板** | | | | | | | |
| API-C-031 | GET | `/api/events/{id}/messages` | 留言列表（分页） | TIC-013 ★ | P1★ | N | N |
| API-C-032 | POST | `/api/events/{id}/messages` | 发布留言（敏感词拦截） | TIC-013 ★ | P1★ | Y | N |
| **I. 退款** | | | | | | | |
| API-C-033 | POST | `/api/orders/{id}/refund` | 提交退票申请（仅 INSERT） | ME-013 ★ | P1★ | Y | **Y** |
| API-C-034 | GET | `/api/refunds` | 退款进度列表 | ME-013 ★ | P1★ | Y | N |
| API-C-035 | GET | `/api/refunds/{id}` | 退款进度详情 | ME-013 ★ | P1★ | Y | N |
| **J. 通行证** | | | | | | | |
| API-C-036 | GET | `/api/passes` | 我的通行证列表 | ME-009 ★ | P1★ | Y | N |
| API-C-037 | GET | `/api/passes/{id}` | 通行证详情（含核验二维码） | ME-009 ★ | P1★ | Y | N |
| API-C-038 | POST | `/api/pass-applies` | 通行证申请提交 ❌ 已删除（2026-10-20） | ME-009 ★ | P1★ | Y | **Y** |
| API-C-039 | GET | `/api/pass-applies` | 我的通行证申请列表 ❌ 已删除（2026-10-21） | ME-009 ★ | P1★ | Y | N |
| **K. 转让** | | | | | | | |
| API-C-040 | POST | `/api/transfers` | 发起票券转让 | ME-012 ★ | P1★ | Y | **Y** |
| API-C-041 | GET | `/api/transfers/{id}` | 转让详情（领取页） | ME-012 ★ | P1★ | Y | N |
| API-C-042 | POST | `/api/transfers/{id}/claim` | 领取转让 | ME-012 ★ | P1★ | Y | **Y** |
| **L. 通用** | | | | | | | |
| API-C-043 | POST | `/api/files/upload` | 文件上传（报名/通行证材料） | SIG-005 / ME-009 | P0 | Y | N |

**接口总数：43 条**，全部在第 5 章展开。

| 口径 | 数量 | 说明 |
|---|---|---|
| 纯 P0（A/B/C/D/E/F/G/L 组） | **31 条** | `4+4+4+7+3+5+3+1` |
| P1★（H/I/J/K 组，PRD 标注 P1 但按团队决策随 MVP 交付） | **12 条** | `2+3+4+3`（留言板 / 退款 / 通行证 / 转让） |
| 合计展开 | **43 条** | — |
| 仅列表不展开（P1/P2，第 6 章） | **20 条** | — |

> **需求覆盖说明**
> - `SYS-003`（底部 TabBar）、`SYS-004`（空态/加载态）：纯前端 UI 规范，**无需接口**。
> - `SYS-005`（运营后台）：属管理端，见 `API-CONTRACTS.md（管理端篇）`。
> - `TIC-001`（Banner）、`TIC-004`~`TIC-007`（详情框架/富文本/票种标签/票种详情）：数据由 `API-C-006` / `API-C-008` 承载，Banner 见第 6 章 P1。
> - `TIC-002`（快捷四宫格）、`ME-001`（我的首页）：入口为导航，数据由 `API-C-003` + 各 summary 接口聚合。
> - `SIG-001`（报名 Tab 首页）、`SIG-002`（报名记录入口）：由 `API-C-005` / `API-C-025` / `API-C-026` 组合承载。

---

## 5. 逐接口详细契约

> 通用说明（以下各接口不再重复）：
> - 除白名单外，请求头必须携带 `Authorization: Bearer <accessToken>`；缺失/失效返回 `401` + `40001`。
> - 所有响应外层统一为 `{code, message, data, traceId}`，下表「响应参数」描述的是 `data` 内部结构。
> - 所有 ID 字段为**字符串**；所有金额字段为**整数分**；时间格式 `yyyy-MM-dd HH:mm:ss`。

---

### 5.1 A 组：登录与用户

#### API-C-001 微信登录 code 换登录态

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-001 |
| 名称 | 微信登录 |
| 方法 + 路径 | `POST /api/auth/wx-login` |
| 需求编号 | SYS-001 |
| 业务规则 | `BR-VAL-001`、`BR-RN-010`；`ARCHITECTURE.md` 第 4 章鉴权双体系 |
| 鉴权 | 免登录（白名单） |
| 前置条件 | 小程序端已通过 `wx.login()` 获得临时 `code` |

**请求头**：`X-Request-Id`、`X-Client-Version`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `code` | string | 是 | `0a3Xy1Ga1xYzZb0` | `wx.login()` 返回的临时登录凭证，5 分钟有效且仅可用一次 | 非空、长度 ≤ 128 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `accessToken` | string | 访问令牌（JWT，2 小时） |
| `refreshToken` | string | 刷新令牌（JWT，30 天） |
| `expiresIn` | int | accessToken 剩余有效秒数（示例 `7200`） |
| `tokenType` | string | 固定 `Bearer` |
| `isNewUser` | boolean | 是否本次新注册用户（用于前端引导完善资料） |
| `realnameVerified` | boolean | 是否已完成实名（`user.realname_verified = 1`），前端据此决定是否引导实名 |
| `userInfo` | object | 用户概要，见下 |

**`userInfo` 子对象**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `userId` | string | 用户主键 `user.id`（雪花，字符串） |
| `userNo` | string | 用户展示 ID（`user.user_no`，如 `27435518445`） |
| `nickname` | string | 昵称（可空） |
| `avatarUrl` | string | 头像地址（可空） |

**请求示例**

```json
POST /api/auth/wx-login
Authorization: (无)
X-Request-Id: 3f2b8c1a-9d4e-4a71-b2c3-5e6f7a8b9c0d
X-Client-Version: 1.0.0

{
  "code": "0a3Xy1Ga1xYzZb0"
}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "accessToken": "eyJhbGciOiJIUzI1NiJ9.eyJ1c2VySWQiOiIxOTIzNDU2Nzg5MDEyMzQ1Njc4Iiwib3BlbmlkIjoib19xxxxxxIn0.xxxxx",
    "refreshToken": "eyJhbGciOiJIUzI1NiJ9.eyJ0eXAiOiJSRUZSRVNIIiwidXNlcklkIjoiMTkyMy4uLiJ9.yyyyy",
    "expiresIn": 7200,
    "tokenType": "Bearer",
    "isNewUser": false,
    "realnameVerified": true,
    "userInfo": {
      "userId": "1923456789012345678",
      "userNo": "27435518445",
      "nickname": "阿宅本宅",
      "avatarUrl": "https://cdn.manzhan.example.com/avatar/a1b2c3.png"
    }
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40011`（微信登录失败，请重试）、`40004`（限流）、`40002`（code 缺失）

**幂等 / 并发 / 限流**：以 `openid` 唯一键 upsert `user`（`uk_user_openid`），天然幂等；同 IP 20 次/分钟限流。

---

#### API-C-002 刷新令牌

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-002 |
| 名称 | 刷新令牌 |
| 方法 + 路径 | `POST /api/auth/refresh` |
| 需求编号 | SYS-001 |
| 业务规则 | `BR-VAL-001`；`ARCHITECTURE.md` 第 4 章 |
| 鉴权 | 免登录（携带 refreshToken 校验） |
| 前置条件 | accessToken 已过期或即将过期，本地存有 refreshToken |

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `refreshToken` | string | 是 | `eyJ...` | 刷新令牌 | JWT 有效、`typ = REFRESH`、未过期、会话未失效 |

**响应参数（`data`）**：同 `API-C-001` 的 `accessToken` / `refreshToken` / `expiresIn` / `tokenType`（**轮换刷新令牌**，旧 refreshToken 立即失效）。

**请求示例**

```json
POST /api/auth/refresh
Content-Type: application/json

{ "refreshToken": "eyJhbGciOiJIUzI1NiJ9.eyJ0eXAiOiJSRUZSRVNIIi...yyyyy" }
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "accessToken": "eyJhbGciOiJIUzI1NiJ9.eyJ1c2VySWQiOiIxOTIzLi4uIn0.newtoken",
    "refreshToken": "eyJhbGciOiJIUzI1NiJ9.eyJ0eXAiOiJSRUZSRVNIIi4uLn0.newrefresh",
    "expiresIn": 7200,
    "tokenType": "Bearer"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40014`（登录状态已失效，请重新登录）、`40012`（账号已被限制）

**幂等 / 并发 / 限流**：refreshToken 一次性轮换（Redis `c:refresh:{jti}` 标记已用），重复使用旧令牌返回 `40014`。

---

#### API-C-003 获取当前用户资料

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-003 |
| 名称 | 获取用户资料 |
| 方法 + 路径 | `GET /api/user/profile` |
| 需求编号 | SYS-002 / ME-001 |
| 业务规则 | SYS-002；`BR-RN-009`（脱敏） |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**：无

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `userId` | string | 用户主键 |
| `userNo` | string | 展示 ID |
| `nickname` | string | 昵称 |
| `avatarUrl` | string | 头像 |
| `phoneMask` | string | 手机号脱敏（`138****8888`），未绑定为 `null` |
| `status` | string | `user.status`：`NORMAL` / `BANNED` / `CANCELLED` |
| `realnameVerified` | boolean | 是否已完成实名 |
| `realnameCount` | int | 已绑定实名条数（用于 ME-008 入口角标） |
| `lastLoginAt` | string | 最近登录时间 |

**请求示例**

```
GET /api/user/profile
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "userId": "1923456789012345678",
    "userNo": "27435518445",
    "nickname": "阿宅本宅",
    "avatarUrl": "https://cdn.manzhan.example.com/avatar/a1b2c3.png",
    "phoneMask": "138****8888",
    "status": "NORMAL",
    "realnameVerified": true,
    "realnameCount": 2,
    "lastLoginAt": "2026-09-28 10:12:33"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`

**幂等**：读接口，天然幂等。

---

#### API-C-004 更新用户资料

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-004 |
| 名称 | 更新昵称 / 头像 |
| 方法 + 路径 | `PUT /api/user/profile` |
| 需求编号 | SYS-002 |
| 业务规则 | SYS-002 |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `nickname` | string | 否 | `阿宅本宅` | 昵称，1–64 字符，支持 emoji | 长度 1–64 |
| `avatarUrl` | string | 否 | `https://.../a.png` | 头像地址（建议先走 `API-C-043` 上传） | 长度 ≤ 512，需为 http(s) |

> `nickname` 与 `avatarUrl` 至少传一个；未传字段保持原值。

**响应参数（`data`）**：同 `API-C-003` 的完整资料对象。

**请求示例**

```json
PUT /api/user/profile
Authorization: Bearer <accessToken>

{ "nickname": "宅宅本宅", "avatarUrl": "https://cdn.manzhan.example.com/avatar/new.png" }
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "userId": "1923456789012345678",
    "userNo": "27435518445",
    "nickname": "宅宅本宅",
    "avatarUrl": "https://cdn.manzhan.example.com/avatar/new.png",
    "phoneMask": "138****8888",
    "status": "NORMAL",
    "realnameVerified": true,
    "realnameCount": 2,
    "lastLoginAt": "2026-09-28 10:12:33"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40015`、`40002`

**幂等 / 并发**：`PUT` 全量覆盖语义；`version` 乐观锁，并发冲突重试即可。

---

### 5.2 B 组：活动浏览

#### API-C-005 活动列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-005 |
| 名称 | 活动列表 |
| 方法 + 路径 | `GET /api/events` |
| 需求编号 | TIC-003 / SIG-001 |
| 业务规则 | 3.5 活动状态机；仅返回 `ON_SALE`；索引 `idx_event_status_sort` |
| 鉴权 | 免登录（白名单） |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 默认 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | `1` | 页码 | ≥ 1 |
| `pageSize` | int | 否 | 20 | `10` | 每页条数 | 1–100 |
| `eventType` | string | 否 | — | `TICKET` | 活动类型：`TICKET` / `SIGNUP` / `MIXED`（报名 Tab 传 `SIGNUP`/`MIXED`） | 枚举内 |
| `city` | string | 否 | — | `上海` | 城市筛选 | 长度 ≤ 64 |
| `keyword` | string | 否 | — | `漫展` | 标题关键词 | 长度 ≤ 64 |

**响应参数（`data`，分页结构 `{list,total,pageNum,pageSize,hasNext}`）**

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `eventId` | string | 活动 ID |
| `title` | string | 活动标题 |
| `subtitle` | string | 副标题（可空） |
| `coverUrl` | string | 封面图 |
| `eventType` | string | `TICKET` / `SIGNUP` / `MIXED` |
| `startTime` | string | 开始时间 |
| `endTime` | string | 结束时间 |
| `city` | string | 城市 |
| `venue` | string | 场馆 |
| `status` | string | 固定 `ON_SALE` |
| `minPrice` | long | 最低票价（**分**），无有效票种为 `null` |
| `maxPrice` | long | 最高票价（**分**），无有效票种为 `null` |
| `ticketTypeCount` | int | 可售票种数量 |

> `minPrice` / `maxPrice` 口径见 `BUSINESS_RULES` 6.1：仅统计**已开售且可售**票种；`min == max` 时前端展示单值。

**请求示例**

```
GET /api/events?pageNum=1&pageSize=10&eventType=TICKET&city=上海
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "list": [
      {
        "eventId": "1880011223344556677",
        "title": "2026 星梦动漫嘉年华",
        "subtitle": "华东最大同人展",
        "coverUrl": "https://cdn.manzhan.example.com/event/e1.jpg",
        "eventType": "TICKET",
        "startTime": "2026-11-15 09:00:00",
        "endTime": "2026-11-16 18:00:00",
        "city": "上海",
        "venue": "国家会展中心 5.1 馆",
        "status": "ON_SALE",
        "minPrice": 5600,
        "maxPrice": 32800,
        "ticketTypeCount": 5
      }
    ],
    "total": 1,
    "pageNum": 1,
    "pageSize": 10,
    "hasNext": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40002`（分页参数越界自动纠正，仅参数类型错误才报错）

**幂等 / 并发 / 限流**：读接口；结果走 Redis 缓存 `biz:cache:event:list:*`（TTL 60s，可配置）；读限流 120 次/分钟。

---

#### API-C-006 活动详情

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-006 |
| 名称 | 活动详情 |
| 方法 + 路径 | `GET /api/events/{id}` |
| 需求编号 | TIC-004 / TIC-005 |
| 业务规则 | 3.5 活动状态机；下架不阻断核销（3.5.3） |
| 鉴权 | 免登录（白名单） |
| 前置条件 | 无（`OFF_SHELF` / `FINISHED` 活动仍可被已购票用户访问详情） |

**Path 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 |
|---|---|---|---|---|
| `id` | string | 是 | `1880011223344556677` | 活动 ID |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `eventId` | string | 活动 ID |
| `title` | string | 标题 |
| `subtitle` | string | 副标题 |
| `coverUrl` | string | 封面 |
| `eventType` | string | `TICKET` / `SIGNUP` / `MIXED` |
| `startTime` | string | 活动开始时间 |
| `endTime` | string | 活动结束时间 |
| `city` | string | 城市 |
| `venue` | string | 场馆 |
| `address` | string | 详细地址 |
| `area` | string | 展馆面积（如 `20000㎡`） |
| `detailRich` | string | 活动详情富文本 HTML（前端按富文本渲染） |
| `ruleTips` | string | 规则提示条文案（购物车规则、按天购票提示） |
| `announcement` | string | 活动级公告（可空） |
| `status` | string | `event.status`：`ON_SALE` / `OFF_SHELF` / `FINISHED` 等 |
| `minPrice` | long | 最低票价（分） |
| `maxPrice` | long | 最高票价（分） |
| `ticketTypeCount` | int | 票种数量 |
| `byDay` | boolean | 是否按天购票（前端据此决定是否强制选场次） |
| `signupItemCount` | int | 报名项目数量（`eventType` 含 `SIGNUP` 时 > 0） |
| `sessions` | array | 场次概要（见 `API-C-007` 子对象，仅 `isEnabled = true` 的场次） |
| `images` | array\<string\> | **详情图集**（16:9 横图，按运营顺序；无图时为空数组）。与 `coverUrl` 分工不同：封面是列表/分享卡片的 3:4 竖图，`images` 只服务详情页图头横滑 —— 前端不得用二选一的方式互相兜底，而应「有 images 用 images，没有才回退 coverUrl」。|

> ⚠️ **2026-10-20 新增 `images`**：此前详情图头用 `coverUrl` 裁 16:9 横条，3:4 竖版海报会被裁掉标题。
> 数据源是 `event_image` 表（V4 迁移），写入方为管理端 `API-EVT-15`。
> 详情走 Redis 缓存，**旧缓存里没有该字段**，反序列化后为 `null` —— 前端按空数组处理。

**请求示例**

```
GET /api/events/1880011223344556677
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "eventId": "1880011223344556677",
    "title": "2026 星梦动漫嘉年华",
    "subtitle": "华东最大同人展",
    "coverUrl": "https://cdn.manzhan.example.com/event/e1.jpg",
    "eventType": "MIXED",
    "startTime": "2026-11-15 09:00:00",
    "endTime": "2026-11-16 18:00:00",
    "city": "上海",
    "venue": "国家会展中心 5.1 馆",
    "address": "上海市青浦区崧泽大道 333 号",
    "area": "20000㎡",
    "detailRich": "<p>本届展会汇聚 500+ 同人摊主……</p>",
    "ruleTips": "每个票种单独下单，一单仅支持一个活动；按天购票请先选择日期。",
    "announcement": "现场需持身份证原件核验入场",
    "status": "ON_SALE",
    "minPrice": 5600,
    "maxPrice": 32800,
    "ticketTypeCount": 5,
    "byDay": true,
    "signupItemCount": 2,
    "sessions": [
      { "sessionId": "1880011223344557001", "sessionName": "11月15日", "sessionDate": "2026-11-15", "status": "ENABLED", "checkinRule": "DATE_MATCH" },
      { "sessionId": "1880011223344557002", "sessionName": "11月16日", "sessionDate": "2026-11-16", "status": "ENABLED", "checkinRule": "DATE_MATCH" }
    ]
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`41005`（该活动不存在或已下架）

**幂等 / 并发 / 限流**：读接口，Redis 缓存 `biz:cache:event:detail:{id}`（TTL 60s）；`view_count` 异步累加，不进事务。

---

#### API-C-007 场次列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-007 |
| 名称 | 场次列表 |
| 方法 + 路径 | `GET /api/events/{id}/sessions` |
| 需求编号 | TIC-012 |
| 业务规则 | `BR-BUY-008`（按天购票场次匹配）、`BR-BUY-009`（场次容量） |
| 鉴权 | 免登录（白名单） |
| 前置条件 | 无 |

**Path 参数**：`id`（活动 ID，必填）

**响应参数（`data`）**：数组，元素如下

| 字段名 | 类型 | 说明 |
|---|---|---|
| `sessionId` | string | 场次 ID |
| `sessionName` | string | 场次名称（如 `11月15日`） |
| `sessionDate` | string | 场次日期（`yyyy-MM-dd`） |
| `startTime` | string | 场次开始时间（可空） |
| `endTime` | string | 场次结束时间（可空，跨天时为次日） |
| `checkinRule` | string | `DATE_MATCH` / `TIME_WINDOW` / `ANY_TIME` |
| `entryLimitDefault` | int | 本场次默认入场次数上限（票种未单独配置时取此值） |
| `capacity` | int | 容量上限（可空） |
| `status` | string | `ENABLED` / `DISABLED` |
| `soldOut` | boolean | 是否已售罄（`available = 0`） |

**请求示例**

```
GET /api/events/1880011223344556677/sessions
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": [
    {
      "sessionId": "1880011223344557001",
      "sessionName": "11月15日",
      "sessionDate": "2026-11-15",
      "startTime": "2026-11-15 09:00:00",
      "endTime": "2026-11-15 18:00:00",
      "checkinRule": "DATE_MATCH",
      "entryLimitDefault": 1,
      "capacity": 30000,
      "status": "ENABLED",
      "soldOut": false
    }
  ],
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`41005`（活动不存在）

**幂等 / 并发 / 限流**：读接口，缓存 `biz:cache:event:sessions:{eventId}`（TTL 30s）。

---

#### API-C-008 票种列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-008 |
| 名称 | 票种列表 |
| 方法 + 路径 | `GET /api/events/{id}/ticket-types` |
| 需求编号 | TIC-006 / TIC-007 |
| 业务规则 | `BR-BUY-006`（开售时间）、`BR-STK-010`（售罄）、6.1 价格区间口径 |
| 鉴权 | 免登录（白名单） |
| 前置条件 | 无 |

**Path 参数**：`id`（活动 ID，必填）

**Query 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 |
|---|---|---|---|---|
| `sessionId` | string | 否 | `1880011223344557001` | 按场次筛选（按天购票场景必传） |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `ticketTypeCount` | int | 票种数量（「共 N 种」） |
| `priceRange` | string | 价格区间展示串，如 `56-328`；单票种为 `56`；无有效票种为 `null` |
| `list` | array | 票种数组，见下 |

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `ticketTypeId` | string | 票种 ID |
| `name` | string | 票种名称 |
| `sessionId` | string | 绑定场次（通用票为 `null`） |
| `sessionBindType` | string | `EVENT_WIDE`（全场通用）/ `SINGLE_SESSION` |
| `ticketCategory` | string | `NORMAL` / `VIP` |
| `price` | long | 单价（**分**） |
| `originalPrice` | long | 划线原价（分，可空） |
| `priceDesc` | string | 价格说明（如 `含周边礼包`） |
| `availableStock` | int | 可售库存（`available_stock`） |
| `totalStock` | int | 总库存 |
| `entryLimit` | int | 入场次数上限（普通 1 / VIP N） |
| `limitPerOrder` | int | 每单上限（**默认 6**） |
| `limitPerIdcard` | int | 每身份证累计上限（**默认 1**，一证一票） |
| `limitScope` | string | `PER_EVENT` / `PER_SESSION` / `PER_TICKET_TYPE` |
| `saleStartTime` | string | 开售时间（可空 = 立即开售） |
| `saleEndTime` | string | 停售时间（可空 = 不限） |
| `status` | string | `DRAFT` / `ON_SALE` / `OFF_SHELF` / `SOLD_OUT` |
| `onSale` | boolean | 当前是否可售（`status = ON_SALE` 且库存 > 0 且在售期内） |
| `soldOut` | boolean | 是否售罄 |
| `description` | string | 票种详情说明（TIC-007 展示） |
| `purchaseNotice` | string | 购票须知 |

**请求示例**

```
GET /api/events/1880011223344556677/ticket-types?sessionId=1880011223344557001
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "ticketTypeCount": 2,
    "priceRange": "56-328",
    "list": [
      {
        "ticketTypeId": "1880011223344558001",
        "name": "单日普通票",
        "sessionId": "1880011223344557001",
        "sessionBindType": "SINGLE_SESSION",
        "ticketCategory": "NORMAL",
        "price": 5600,
        "originalPrice": 6800,
        "priceDesc": "含随机周边一份",
        "availableStock": 1280,
        "totalStock": 3000,
        "entryLimit": 1,
        "limitPerOrder": 6,
        "limitPerIdcard": 1,
        "limitScope": "PER_SESSION",
        "saleStartTime": "2026-10-01 10:00:00",
        "saleEndTime": "2026-11-14 23:59:59",
        "status": "ON_SALE",
        "onSale": true,
        "soldOut": false,
        "description": "开放时间 09:00-18:00，凭身份证入场",
        "purchaseNotice": "本票种不支持退票，请合理安排行程"
      },
      {
        "ticketTypeId": "1880011223344558002",
        "name": "全程 VIP 通票",
        "sessionId": null,
        "sessionBindType": "EVENT_WIDE",
        "ticketCategory": "VIP",
        "price": 32800,
        "originalPrice": null,
        "priceDesc": "两天多次入场 + 快速通道",
        "availableStock": 88,
        "totalStock": 100,
        "entryLimit": 4,
        "limitPerOrder": 6,
        "limitPerIdcard": 1,
        "limitScope": "PER_EVENT",
        "saleStartTime": "2026-10-01 10:00:00",
        "saleEndTime": null,
        "status": "ON_SALE",
        "onSale": true,
        "soldOut": false,
        "description": "全程有效，单日可多次入场",
        "purchaseNotice": "VIP 通票需实名入场，不可转让"
      }
    ]
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`41005`（活动不存在）、`41006`（票种不存在）

**幂等 / 并发 / 限流**：读接口；库存字段实时读取 Redis `biz:stock:ticket_type:{id}`（DB 为兜底），缓存 TTL 5s。

---

### 5.3 C 组：购物车

#### API-C-009 加入购物车

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-009 |
| 名称 | 加入购物车 |
| 方法 + 路径 | `POST /api/cart/items` |
| 需求编号 | TIC-008 |
| 业务规则 | `BR-BUY-005/006/007/008/009/010`（加购只校验库存/开售/活动状态/场次，**不校验实名与限购**）、`BR-BUY-004`（数量 1..limit_per_order）、`BR-STK-010`（售罄） |
| 鉴权 | 需登录（**不要求实名**，允许先囤） |
| 前置条件 | 活动 `ON_SALE`；票种可售；购物车按「一用户一活动一车」（`uk_cart_user_event`）自动创建 |

**请求头**：`Authorization`、`X-Request-Id`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `eventId` | string | 是 | `1880011223344556677` | 活动 ID | 存在且 `ON_SALE`（`BR-BUY-007`） |
| `ticketTypeId` | string | 是 | `1880011223344558001` | 票种 ID | 存在且可售（`BR-BUY-006`） |
| `sessionId` | string | 条件 | `1880011223344557001` | 场次 ID；按天购票必填 | `BR-BUY-008` |
| `quantity` | int | 是 | `2` | 数量 | 1 – `limit_per_order`（`BR-BUY-004`） |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `cartId` | string | 购物车 ID |
| `cartItemId` | string | 明细 ID |
| `itemCount` | int | 车内明细行数 |
| `totalQuantity` | int | 车内票券总数量（含未勾选） |
| `selectedQuantity` | int | 已勾选数量 |

**请求示例**

```json
POST /api/cart/items
Authorization: Bearer <accessToken>

{
  "eventId": "1880011223344556677",
  "ticketTypeId": "1880011223344558001",
  "sessionId": "1880011223344557001",
  "quantity": 2
}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "cartId": "1880011223344560001",
    "cartItemId": "1880011223344561001",
    "itemCount": 2,
    "totalQuantity": 3,
    "selectedQuantity": 3
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`41001`（未开售）、`41002`（活动已下架）、`41003`（已停售）、`41004`（活动已结束）、`41008`（场次不可用）、`40213`（未选日期/票种与场次不匹配）、`40301`（售罄）、`40002`（数量非法）

**幂等 / 并发**：同一 `cartId + ticketTypeId + sessionId` 命中 `uk_cart_item` 时**数量累加**（不新增行），按 `BR-BUY-004` 校验累加后的总量；加购不预扣库存，仅校验 `available_stock > 0`。

---

#### API-C-010 购物车列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-010 |
| 名称 | 购物车列表 |
| 方法 + 路径 | `GET /api/cart` |
| 需求编号 | TIC-008 |
| 业务规则 | `BR-BUY-011`（失效项标记）、`BR-BUY-012`（部分库存不足） |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 |
|---|---|---|---|---|
| `eventId` | string | 是 | `1880011223344556677` | 活动 ID（一用户一活动一车） |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `cartId` | string | 购物车 ID（无车时为 `null`） |
| `eventId` | string | 活动 ID |
| `eventTitle` | string | 活动标题 |
| `itemCount` | int | 明细行数 |
| `totalQuantity` | int | 总数量（含失效） |
| `selectedQuantity` | int | 已勾选数量 |
| `selectedAmount` | long | 已勾选小计（**分**） |
| `invalidCount` | int | 失效项数量 |
| `items` | array | 明细数组，见下 |

**`items[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `cartItemId` | string | 明细 ID |
| `ticketTypeId` | string | 票种 ID |
| `ticketTypeName` | string | 票种名称快照 |
| `sessionId` | string | 场次 ID |
| `sessionName` | string | 场次名称快照 |
| `ticketCategory` | string | 票种类别快照 |
| `unitPrice` | long | 当前单价（分） |
| `priceSnapshot` | long | 加购时单价快照（分） |
| `priceChanged` | boolean | 价格是否变动（前端提示） |
| `quantity` | int | 数量 |
| `selected` | boolean | 是否勾选 |
| `status` | string | `VALID` / `INVALID` |
| `invalidReason` | string | 失效原因（`INVALID` 时非空，如「该票种已停售」） |
| `availableStock` | int | 可售库存 |
| `entryLimit` | int | 入场次数上限 |
| `limitPerOrder` | int | 每单上限（**默认 6**） |

**请求示例**

```
GET /api/cart?eventId=1880011223344556677
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "cartId": "1880011223344560001",
    "eventId": "1880011223344556677",
    "eventTitle": "2026 星梦动漫嘉年华",
    "itemCount": 2,
    "totalQuantity": 3,
    "selectedQuantity": 2,
    "selectedAmount": 11200,
    "invalidCount": 1,
    "items": [
      {
        "cartItemId": "1880011223344561001",
        "ticketTypeId": "1880011223344558001",
        "ticketTypeName": "单日普通票",
        "sessionId": "1880011223344557001",
        "sessionName": "11月15日",
        "ticketCategory": "NORMAL",
        "unitPrice": 5600,
        "priceSnapshot": 5600,
        "priceChanged": false,
        "quantity": 2,
        "selected": true,
        "status": "VALID",
        "invalidReason": null,
        "availableStock": 1280,
        "entryLimit": 1,
        "limitPerOrder": 6
      },
      {
        "cartItemId": "1880011223344561002",
        "ticketTypeId": "1880011223344558003",
        "ticketTypeName": "限量早鸟票",
        "sessionId": "1880011223344557001",
        "sessionName": "11月15日",
        "ticketCategory": "NORMAL",
        "unitPrice": 3800,
        "priceSnapshot": 3800,
        "priceChanged": false,
        "quantity": 1,
        "selected": false,
        "status": "INVALID",
        "invalidReason": "该票种已停售",
        "availableStock": 0,
        "entryLimit": 1,
        "limitPerOrder": 6
      }
    ]
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40002`（eventId 缺失）

**幂等 / 并发**：读接口；列表每次实时重算失效状态（`BR-BUY-011`），不依赖历史标记。

---

#### API-C-011 修改购物车项

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-011 |
| 名称 | 修改数量 / 勾选状态 |
| 方法 + 路径 | `PUT /api/cart/items/{id}` |
| 需求编号 | TIC-008 |
| 业务规则 | `BR-BUY-004`（数量）、`BR-BUY-010`（加购与结算校验差异） |
| 鉴权 | 需登录 |
| 前置条件 | 明细归属当前用户 |

**Path 参数**：`id`（购物车明细 ID，必填）

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `quantity` | int | 否 | `3` | 新数量 | 1 – `limit_per_order` |
| `selected` | boolean | 否 | `true` | 是否勾选 | — |

> 两字段至少传一个。

**响应参数（`data`）**：同 `API-C-009` 的 `cartId` / `cartItemId` / `itemCount` / `totalQuantity` / `selectedQuantity`。

**请求示例**

```json
PUT /api/cart/items/1880011223344561001
Authorization: Bearer <accessToken>

{ "quantity": 3, "selected": true }
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "cartId": "1880011223344560001",
    "cartItemId": "1880011223344561001",
    "itemCount": 2,
    "totalQuantity": 4,
    "selectedQuantity": 3
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`（越权）、`40002`、`41012`（购物车记录不存在）、`40301`（数量超过可售库存）

**幂等 / 并发**：`PUT` 覆盖语义，天然幂等；数量上限同时受 `limit_per_order` 与 `available_stock` 约束。

---

#### API-C-012 删除购物车项

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-012 |
| 名称 | 删除购物车项 |
| 方法 + 路径 | `DELETE /api/cart/items/{id}` |
| 需求编号 | TIC-008 |
| 业务规则 | TIC-008 验收要点「购物车可查看/删除/改数量」 |
| 鉴权 | 需登录 |
| 前置条件 | 明细归属当前用户 |

**Path 参数**：`id`（购物车明细 ID，必填）

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `cartId` | string | 购物车 ID |
| `itemCount` | int | 删除后明细行数 |
| `totalQuantity` | int | 删除后总数量 |
| `selectedQuantity` | int | 删除后已勾选数量 |

**请求示例**

```
DELETE /api/cart/items/1880011223344561002
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": { "cartId": "1880011223344560001", "itemCount": 1, "totalQuantity": 2, "selectedQuantity": 2 },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`、`41012`

**幂等 / 并发**：逻辑删除（`deleted = 1`）；重复删除返回成功（幂等）。

---

### 5.4 D 组：下单与支付

#### API-C-013 创建订单

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-013 |
| 名称 | 创建订单（立即购买 / 购物车结算） |
| 方法 + 路径 | `POST /api/orders` |
| 需求编号 | TIC-009 |
| 业务规则 | `BR-BUY-001`（实名）、`002`（限购）、`003`（每单上限）、`004`（数量）、`005`（库存）、`006`（开售）、`007`（活动状态）、`008`（场次）、`013`（单活动）、`014`（绑定实名）、`015`（封禁）；`BR-STK-001/003`（Redis 预扣 + 锁库存） |
| 鉴权 | 需登录 **+ 需实名** |
| 前置条件 | 活动 `ON_SALE`；票种可售；用户未封禁；订单所属唯一活动 |

**请求头**：`Authorization`、`X-Idempotency-Key`（**必填**，客户端 UUID）、`X-Request-Id`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `source` | string | 是 | `DIRECT` | 下单来源：`DIRECT` 立即购买 / `CART` 购物车结算 | 枚举内 |
| `eventId` | string | 是 | `1880011223344556677` | 活动 ID（**单订单仅一个活动**） | `BR-BUY-013` |
| `items` | array | 是 | — | 明细数组，见下（`source = CART` 时为空则结算全部勾选项） | 非空 |
| `contactName` | string | 否 | `张三` | 联系人（非实名） | 长度 ≤ 64 |
| `contactPhone` | string | 否 | `13800008888` | 联系电话（服务端脱敏存储） | 手机号格式 |
| `userRemark` | string | 否 | `需要纸质票` | 用户备注 | 长度 ≤ 255 |
| `couponGrantId` | string | 否 | `1880011223344661001` | 使用的优惠券发放记录 ID（`coupon_grant.id`）；**每单限 1 张**（`coupon.per_order_limit`），`DIRECT` / `CART` 均可传 | 归属本人 + `UNUSED` + 未过期 + 范围/门槛校验（`41101`~`41105`，见 §3.10） |

**`items[]` 元素**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `ticketTypeId` | string | 是 | `1880011223344558001` | 票种 ID | 存在可售 |
| `sessionId` | string | 条件 | `1880011223344557001` | 场次 ID；按天购票必填 | `BR-BUY-008` |
| `quantity` | int | 是 | `2` | 数量 | 1–`limit_per_order` |
| `realnameIds` | array | 是 | `["1880011223344559001","1880011223344559002"]` | **入场人实名 ID 列表，长度必须等于 `quantity`**（一人一票一证）；**同一场次内每个实名只能出现一次**（受数据库唯一约束 `uk_ticket_identity` 强制，同一证件 + 同一场次 + 同一票种类别最多一张有效票） | `BR-BUY-014` / `BR-RN-014` |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `orderId` | string | 订单 ID |
| `orderNo` | string | 订单号（展示 + 微信商户订单号） |
| `status` | string | `PENDING_PAY` |
| `totalAmount` | long | 订单总额（分） |
| `discountAmount` | long | 优惠金额（分；未用券为 0，用券后 = 实际抵扣金额） |
| `payAmount` | long | 应付金额（分） |
| `itemCount` | int | 票券总数量 |
| `expireTime` | string | 支付截止时间（下单时间 + 15 分钟，可配置） |
| `items` | array | 明细，见下 |

**`items[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `orderItemId` | string | 明细 ID |
| `ticketTypeId` | string | 票种 ID |
| `ticketTypeName` | string | 票种名快照 |
| `sessionId` | string | 场次 ID |
| `sessionName` | string | 场次名快照 |
| `ticketCategory` | string | 票种类别快照 |
| `unitPrice` | long | 单价快照（分） |
| `quantity` | int | 数量 |
| `totalAmount` | long | 小计（分） |

**请求示例**

```json
POST /api/orders
Authorization: Bearer <accessToken>
X-Idempotency-Key: 7c1e2d3f-4a5b-6c7d-8e9f-0a1b2c3d4e5f
X-Request-Id: 3f2b8c1a-9d4e-4a71-b2c3-5e6f7a8b9c0d

{
  "source": "DIRECT",
  "eventId": "1880011223344556677",
  "items": [
    {
      "ticketTypeId": "1880011223344558001",
      "sessionId": "1880011223344557001",
      "quantity": 2,
      "realnameIds": ["1880011223344559001", "1880011223344559002"]
    }
  ],
  "contactName": "张三",
  "contactPhone": "13800008888",
  "userRemark": "需要纸质票"
}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "orderId": "1880011223344570001",
    "orderNo": "MZ2026111500012345",
    "status": "PENDING_PAY",
    "totalAmount": 11200,
    "discountAmount": 0,
    "payAmount": 11200,
    "itemCount": 2,
    "expireTime": "2026-09-28 10:30:00",
    "items": [
      {
        "orderItemId": "1880011223344571001",
        "ticketTypeId": "1880011223344558001",
        "ticketTypeName": "单日普通票",
        "sessionId": "1880011223344557001",
        "sessionName": "11月15日",
        "ticketCategory": "NORMAL",
        "unitPrice": 5600,
        "quantity": 2,
        "totalAmount": 11200
      }
    ]
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40110`（未实名）、`40211`（限购）、`40212`（每单上限）、`40213`（场次日期）、`40214`（入场人实名）、`40218`（一证一票冲突）、`40215`（封禁）、`40302`（库存不足）、`40303`（部分库存不足）、`41001`~`41004`（开售/活动状态）、`41101`~`41105`（优惠券：不可用 / 已使用 / 已过期 / 未达门槛 / 范围不符）、`40005`（重复提交）

**幂等 / 并发 / 限流**
- **幂等**：`X-Idempotency-Key` 必填，Redis `c:idem:order:{userId}:{key}`（TTL 24h），命中返回首次订单，**不重复锁库存**。
- **并发**：Redis Lua 预扣（`biz:stock:ticket_type:{id}`，原子「读-判-扣」）→ 成功则事务内创建 `order` + `order_item` 并 `locked_stock += n`；DB 条件更新影响行数为 0 视为并发失败，回滚 Redis 预扣并返回 `40302`。购物车结算逐项预扣，**部分成功不整单回滚**（`BR-BUY-012`，返回 `40303` 提示已移除项）。
- **限流**：10 次/分钟/用户。

---

#### API-C-014 订单列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-014 |
| 名称 | 订单列表 |
| 方法 + 路径 | `GET /api/orders` |
| 需求编号 | ME-003 / ME-006 |
| 业务规则 | 3.1 订单状态机；索引 `idx_order_user_status` |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 默认 | 示例 | 说明 |
|---|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | `1` | 页码 |
| `pageSize` | int | 否 | 20 | `10` | 每页条数，最大 100 |
| `tab` | string | 否 | `ALL` | `COMPLETED` | Tab 筛选，**唯一筛选写法**；不传视同 `ALL`；非法值返回 `40002` |

**`tab` 取值**（服务端唯一事实源 `OrderTab`；前端只记 Tab 名，**不必知道内部状态合并规则**）

| `tab` | 含义 | 内部状态组（服务端归并，前端不传） |
|---|---|---|
| `ALL` | 全部 | 不加状态条件 |
| `PENDING_PAY` | 待支付 | `PENDING_PAY` |
| `PROCESSING` | 处理中 | `PAID` |
| `COMPLETED` | 已完成 | `CLOSED` + `COMPLETED` |
| `AFTER_SALE` | 售后 | `REFUND_APPLYING` + `REFUNDED` |

> ℹ️ **为何只留一个 `tab`**：此前同时支持 `status` 单值、`status` 逗号分隔、`statuses` 数组三种写法，等于把一个业务概念拆成三个入口，前端爱用哪个用哪个。而「已完成」「售后」是**多状态合并**的组，用单值写法永远取不全 —— 这正是历史上「角标 4、列表空」的根因。
>
> 现在分组规则收进 `OrderTab` 字典，`list` 与 `summary` **共用同一份**：
> - 角标数与对应 `tab` 的列表条数**必然一致**，不会再漂移；
> - 调整状态合并规则（加状态 / 挪 Tab）只改服务端一处，**前端零改动**；
> - 非法 `tab` 走枚举解析统一返回 `40002`，比旧实现的「静默返空列表」好排查。

**响应参数（`data`，分页结构）**

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `orderId` | string | 订单 ID |
| `orderNo` | string | 订单号 |
| `eventId` | string | 活动 ID |
| `eventTitle` | string | 活动标题 |
| `coverUrl` | string | 活动封面 |
| `status` | string | 订单状态 |
| `statusText` | string | 状态中文名（前端兜底，建议以本地字典为准） |
| `itemCount` | int | 票券总数量 |
| `payAmount` | long | 应付金额（分） |
| `paidAmount` | long | 实付金额（分） |
| `refundedAmount` | long | 累计已退金额（分） |
| `createdAt` | string | 下单时间 |
| `payTime` | string | 支付时间（可空） |
| `expireTime` | string | 支付截止时间 |
| `itemSummary` | array | 明细摘要（票种名 + 数量），见下 |
| `actions` | array | 可用操作：`PAY` / `CANCEL` / `REFUND` / `VIEW_TICKET` |

**`itemSummary[]` 元素**：`ticketTypeName`（string）、`sessionName`（string）、`quantity`（int）

**请求示例**

```
GET /api/orders?tab=PROCESSING&pageNum=1&pageSize=10
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "list": [
      {
        "orderId": "1880011223344570001",
        "orderNo": "MZ2026111500012345",
        "eventId": "1880011223344556677",
        "eventTitle": "2026 星梦动漫嘉年华",
        "coverUrl": "https://cdn.manzhan.example.com/event/e1.jpg",
        "status": "PAID",
        "statusText": "已支付",
        "itemCount": 2,
        "payAmount": 11200,
        "paidAmount": 11200,
        "refundedAmount": 0,
        "createdAt": "2026-09-28 10:15:00",
        "payTime": "2026-09-28 10:16:22",
        "expireTime": "2026-09-28 10:30:00",
        "itemSummary": [
          { "ticketTypeName": "单日普通票", "sessionName": "11月15日", "quantity": 2 }
        ],
        "actions": ["REFUND", "VIEW_TICKET"]
      }
    ],
    "total": 1,
    "pageNum": 1,
    "pageSize": 10,
    "hasNext": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`（未登录）、`40002`（`tab` 非枚举值）

**幂等 / 并发 / 限流**：读接口；仅返回 `user_id = 当前用户` 的订单（`BR-VAL-003`）。

---

#### API-C-015 订单状态统计

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-015 |
| 名称 | 订单状态统计 |
| 方法 + 路径 | `GET /api/orders/summary` |
| 需求编号 | ME-003 |
| 业务规则 | 3.1 订单状态机 |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `allCount` | int | 全部订单数 |
| `pendingPayCount` | int | 待支付（`PENDING_PAY`） |
| `processingCount` | int | 处理中（`PAID`） |
| `completedCount` | int | 已完成（`CLOSED` + `COMPLETED`） |
| `afterSaleCount` | int | 售后（`REFUND_APPLYING` + `REFUNDED`） |

> ℹ️ 分组口径与 API-C-014 的 `tab` **共用同一份字典**（服务端 `OrderTab`）：每个 `xxxCount` 必然等于「`tab` 取对应值时列表的总条数」，且四者之和恒等于 `allCount`。两个接口之间不可能再出现「角标 4、列表空」这类口径漂移。

**请求示例**

```
GET /api/orders/summary
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "allCount": 6,
    "pendingPayCount": 1,
    "processingCount": 2,
    "completedCount": 2,
    "afterSaleCount": 1
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`

**幂等 / 并发 / 限流**：读接口；结果缓存 `c:cache:order:summary:{userId}`（TTL 10s）。

---

#### API-C-016 订单详情

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-016 |
| 名称 | 订单详情 |
| 方法 + 路径 | `GET /api/orders/{id}` |
| 需求编号 | ME-007 |
| 业务规则 | 3.1 订单状态机；6.2 订单金额构成 |
| 鉴权 | 需登录（越权校验：`order.user_id = 当前用户`） |
| 前置条件 | 无 |

**Path 参数**：`id`（订单 ID，必填）

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `orderId` | string | 订单 ID |
| `orderNo` | string | 订单号 |
| `status` | string | 订单状态 |
| `statusText` | string | 状态中文名 |
| `eventId` | string | 活动 ID |
| `eventTitle` | string | 活动标题 |
| `eventStartTime` | string | 活动开始时间 |
| `eventEndTime` | string | 活动结束时间 |
| `venue` | string | 场馆 |
| `totalAmount` | long | 订单总额（分） |
| `discountAmount` | long | 优惠金额（分） |
| `payAmount` | long | 应付金额（分） |
| `paidAmount` | long | 实付金额（分） |
| `refundedAmount` | long | 累计已退金额（分） |
| `itemCount` | int | 票券总数量 |
| `ticketCount` | int | 已出票数量 |
| `createdAt` | string | 下单时间 |
| `payTime` | string | 支付时间（可空） |
| `expireTime` | string | 支付截止时间 |
| `closeTime` | string | 关闭时间（可空） |
| `closeReason` | string | 关闭原因（可空） |
| `contactName` | string | 联系人（可空） |
| `contactPhoneMask` | string | 联系人手机（脱敏） |
| `userRemark` | string | 用户备注 |
| `payType` | string | 支付方式（`WXPAY`） |
| `items` | array | 明细，见下 |
| `tickets` | array | 关联票券摘要（票券 ID / 票券码 / 状态 / 持票人脱敏），见下 |
| `refundApplies` | array | 关联退款申请摘要（退款单号 / 状态 / 金额 / 时间） |
| `actions` | array | 可用操作：`PAY` / `CANCEL` / `REFUND` |

**`items[]` 元素**：`orderItemId`、`ticketTypeId`、`ticketTypeName`、`sessionName`、`ticketCategory`、`unitPrice`、`quantity`、`totalAmount`、`ticketCount`、`refundQuantity`、`entryLimitSnapshot`

**`tickets[]` 元素**：`ticketId`、`ticketNo`、`status`、`realnameMask`、`entryLimit`、`usedCount`

**请求示例**

```
GET /api/orders/1880011223344570001
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "orderId": "1880011223344570001",
    "orderNo": "MZ2026111500012345",
    "status": "PAID",
    "statusText": "已支付",
    "eventId": "1880011223344556677",
    "eventTitle": "2026 星梦动漫嘉年华",
    "eventStartTime": "2026-11-15 09:00:00",
    "eventEndTime": "2026-11-16 18:00:00",
    "venue": "国家会展中心 5.1 馆",
    "totalAmount": 11200,
    "discountAmount": 0,
    "payAmount": 11200,
    "paidAmount": 11200,
    "refundedAmount": 0,
    "itemCount": 2,
    "ticketCount": 2,
    "createdAt": "2026-09-28 10:15:00",
    "payTime": "2026-09-28 10:16:22",
    "expireTime": "2026-09-28 10:30:00",
    "closeTime": null,
    "closeReason": null,
    "contactName": "张三",
    "contactPhoneMask": "138****8888",
    "userRemark": "需要纸质票",
    "payType": "WXPAY",
    "items": [
      {
        "orderItemId": "1880011223344571001",
        "ticketTypeId": "1880011223344558001",
        "ticketTypeName": "单日普通票",
        "sessionName": "11月15日",
        "ticketCategory": "NORMAL",
        "unitPrice": 5600,
        "quantity": 2,
        "totalAmount": 11200,
        "ticketCount": 2,
        "refundQuantity": 0,
        "entryLimitSnapshot": 1
      }
    ],
    "tickets": [
      { "ticketId": "1880011223344580001", "ticketNo": "TK20261115000001", "status": "UNUSED", "realnameMask": "张*", "entryLimit": 1, "usedCount": 0 },
      { "ticketId": "1880011223344580002", "ticketNo": "TK20261115000002", "status": "UNUSED", "realnameMask": "李*", "entryLimit": 1, "usedCount": 0 }
    ],
    "refundApplies": [],
    "actions": ["REFUND"]
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40216`（订单不存在或无权访问）

**幂等 / 并发 / 限流**：读接口。

---

#### API-C-017 取消订单

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-017 |
| 名称 | 取消订单 |
| 方法 + 路径 | `POST /api/orders/{id}/cancel` |
| 需求编号 | ME-006 / TIC-009 |
| 业务规则 | 3.1.2 `PENDING_PAY → CLOSED`；`BR-STK-004`（释放锁定库存，幂等） |
| 鉴权 | 需登录 + 需实名 |
| 前置条件 | 订单归属当前用户；`order.status = PENDING_PAY` |

**Path 参数**：`id`（订单 ID，必填）

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 |
|---|---|---|---|---|
| `reason` | string | 否 | `不想买了` | 取消原因（可空） |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `orderId` | string | 订单 ID |
| `status` | string | 固定 `CLOSED` |
| `closeTime` | string | 关闭时间 |
| `closeReason` | string | 关闭原因 |

**请求示例**

```json
POST /api/orders/1880011223344570001/cancel
Authorization: Bearer <accessToken>

{ "reason": "不想买了" }
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "orderId": "1880011223344570001",
    "status": "CLOSED",
    "closeTime": "2026-09-28 10:20:11",
    "closeReason": "用户取消"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`、`40216`、`40205`（订单状态不支持该操作）、`40110`

**幂等 / 并发**：按 `order_id` + 条件更新 `WHERE status = 'PENDING_PAY'` 保证幂等；重复取消直接返回成功且**不重复释放库存**（`BR-STK-004`）。

---

#### API-C-018 发起支付

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-018 |
| 名称 | 发起支付（微信 JSAPI 统一下单） |
| 方法 + 路径 | `POST /api/orders/{id}/pay` |
| 需求编号 | TIC-010 |
| 业务规则 | `BR-PAY-001`（下单前置）、`BR-PAY-011`（归属 C 端）；`ARCHITECTURE.md` 第 4 章 |
| 鉴权 | 需登录 + 需实名 |
| 前置条件 | 订单归属当前用户；`status = PENDING_PAY`；`now < expire_time`；`pay_amount > 0` |

**Path 参数**：`id`（订单 ID，必填）

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 |
|---|---|---|---|---|
| `openid` | string | 否 | `o_xxxx` | 可空，默认取 JWT claims 中的 `openid` |

**响应参数（`data`）**：微信小程序 `wx.requestPayment` 所需参数

| 字段名 | 类型 | 说明 |
|---|---|---|
| `orderNo` | string | 订单号（商户订单号 `out_trade_no`） |
| `timeStamp` | string | 时间戳（秒，字符串） |
| `nonceStr` | string | 随机字符串 |
| `package` | string | 统一下单返回的 `prepay_id`，格式 `prepay_id=wx281015...` |
| `signType` | string | `RSA`（APIv3） |
| `paySign` | string | 签名 |
| `payAmount` | long | 应付金额（分） |

**请求示例**

```json
POST /api/orders/1880011223344570001/pay
Authorization: Bearer <accessToken>

{}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "orderNo": "MZ2026111500012345",
    "timeStamp": "1790583382",
    "nonceStr": "8f3a1c9e4b7d4e2f",
    "package": "prepay_id=wx2810152233445566778899aabb",
    "signType": "RSA",
    "paySign": "MEUCIQDx...xxxx",
    "payAmount": 11200
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40110`、`40003`、`40216`、`40201`（订单已关闭）、`40217`（订单已超时）、`40202`（已完成支付）、`40404`（微信下单失败）

**幂等 / 并发 / 限流**
- **幂等**：同一订单重复调用返回**缓存的支付参数**（`c:pay:prepay:{orderId}`，TTL 至 `expire_time`），不重复调用微信统一下单。
- **并发**：订单维度加分布式锁 `biz:lock:order:pay:{orderId}`，防并发下单。
- **限流**：10 次/分钟/用户。

---

#### API-C-019 微信支付回调通知

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-019 |
| 名称 | 微信支付回调通知 |
| 方法 + 路径 | `POST /api/pay/notify` |
| 需求编号 | TIC-010 / TIC-011 |
| 业务规则 | `BR-PAY-002`（金额一致）、`BR-PAY-003`（**按 `transaction_id` 幂等**）、`BR-PAY-004`（验签）、`BR-PAY-005`（乱序/关单后补支付）、`BR-PAY-008`（出票） |
| 鉴权 | **免 JWT**，微信 APIv3 平台证书验签 |
| 前置条件 | 微信支付成功通知 |

**请求头**

| Header | 说明 |
|---|---|
| `Wechatpay-Signature` | 微信签名（验签用） |
| `Wechatpay-Timestamp`、`Wechatpay-Nonce`、`Wechatpay-Serial` | 验签配套头 |

**Body（微信解密后原文，关键字段）**

| 字段 | 说明 |
|---|---|
| `out_trade_no` | 商户订单号（= `order.order_no`） |
| `transaction_id` | 微信支付交易号（**幂等去重键**） |
| `trade_state` | 交易状态（成功为 `SUCCESS`） |
| `amount.total` | 支付金额（**分**） |
| `payer.openid` | 支付用户 openid |

**响应体**：直接返回微信约定的结构（**非统一响应体**）

```json
{ "code": "SUCCESS", "message": "成功" }
```

失败时返回 `{"code":"FAIL","message":"..."}` 触发微信重推。

**处理逻辑（后端）**
1. 验签（`BR-PAY-004`），失败返回 FAIL 且不改状态（`40402`）。
2. 按 `transaction_id` 查 `payment_record`：已 `SUCCESS` → 直接返回成功（`BR-PAY-003`）。
3. 校验 `amount.total == order.pay_amount`，不等 → 不出票、告警（`BR-PAY-002` / `40403`）。
4. 订单 `PENDING_PAY → PAID`（`OrderStateMachine`），写 `payment_record`（含 `callback_content` 原文）。
5. 按 `order_item` 逐张生成 `ticket`（`status = UNUSED`、唯一 `ticket_no`、带 HMAC 签名的 `qr_token`），库存由「锁定」转「已售」。
6. 若订单已 `CLOSED` 但收到成功回调 → **以支付为准**，置 `PAID`、补回库存占用、出票，打标「关单后补支付」（`BR-PAY-005`）。

**幂等 / 并发**：`uk_payment_transaction_id` 唯一索引 + Redis 锁 `biz:lock:order:pay-notify:{transactionId}`；出票在**单事务**内，任一张失败整体回滚并返回 FAIL（`BR-PAY-008`）。

---

### 5.5 E 组：票券

#### API-C-020 票券列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-020 |
| 名称 | 票券列表 |
| 方法 + 路径 | `GET /api/tickets` |
| 需求编号 | ME-002 / ME-004 |
| 业务规则 | 3.2 票券状态机；索引 `idx_ticket_user_status` |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 默认 | 示例 | 说明 |
|---|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | `1` | 页码 |
| `pageSize` | int | 否 | 20 | `10` | 每页条数，最大 100 |
| `status` | string | 否 | — | `UNUSED` | 票券状态：`UNUSED`/`USED`/`EXPIRED`/`TRANSFERRING`/`TRANSFERRED`/`VOIDED` |
| `eventId` | string | 否 | — | `1880011223344556677` | 按活动筛选 |

**Tab 对应**：全部（不传）；待使用 `UNUSED`；已使用 `USED`；已失效 `EXPIRED` **与** `VOIDED` **两者均归入此 Tab**；转让中 `TRANSFERRING`；已转让 `TRANSFERRED`。
> **前端文案需区分**：`EXPIRED` 显示「已失效」（场次有效期届满的自然失效）；`VOIDED` 显示「已作废」（被强制终止：退款作废 / 管理端人工作废）。传入 `status=EXPIRED` 时，服务端返回 `EXPIRED` 与 `VOIDED` 两类记录。

**响应参数（`data`，分页结构）**

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `ticketId` | string | 票券 ID |
| `ticketNo` | string | 票券码 |
| `eventId` | string | 活动 ID |
| `eventTitle` | string | 活动标题 |
| `coverUrl` | string | 活动封面 |
| `sessionName` | string | 场次名称快照 |
| `ticketTypeName` | string | 票种名称快照 |
| `ticketCategory` | string | 票种类别快照 |
| `status` | string | 票券状态 |
| `statusText` | string | 状态中文名 |
| `realnameMask` | string | 持票人姓名脱敏 |
| `entryLimit` | int | 入场次数上限 |
| `usedCount` | int | 已入场次数（前端展示「已入场 {usedCount}/{entryLimit} 次」） |
| `firstVerifyTime` | string | 首次核销时间（可空） |
| `expireTime` | string | 失效时间 |
| `voidReason` | string | 作废原因，取值 `REFUND`（退款导致作废）/ `ADMIN_VOID`（管理端人工作废）；仅当 `status = VOIDED` 时非空 |
| `source` | string | 票券来源：`PURCHASE`/`GIFT`/`TRANSFER`/`REDEEM`/`COMPENSATE` |
| `actions` | array | 可用操作：`VIEW_QR` / `TRANSFER` |

**请求示例**

```
GET /api/tickets?status=UNUSED&pageNum=1&pageSize=10
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "list": [
      {
        "ticketId": "1880011223344580001",
        "ticketNo": "TK20261115000001",
        "eventId": "1880011223344556677",
        "eventTitle": "2026 星梦动漫嘉年华",
        "coverUrl": "https://cdn.manzhan.example.com/event/e1.jpg",
        "sessionName": "11月15日",
        "ticketTypeName": "单日普通票",
        "ticketCategory": "NORMAL",
        "status": "UNUSED",
        "statusText": "待使用",
        "realnameMask": "张*",
        "entryLimit": 1,
        "usedCount": 0,
        "firstVerifyTime": null,
        "expireTime": "2026-11-15 18:00:00",
        "voidReason": null,
        "source": "PURCHASE",
        "actions": ["VIEW_QR", "TRANSFER"]
      }
    ],
    "total": 1,
    "pageNum": 1,
    "pageSize": 10,
    "hasNext": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40002`

**幂等 / 并发 / 限流**：读接口；仅返回 `user_id = 当前用户` 的票券。

---

#### API-C-021 票券状态统计

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-021 |
| 名称 | 票券状态统计 |
| 方法 + 路径 | `GET /api/tickets/summary` |
| 需求编号 | ME-002 |
| 业务规则 | 3.2 票券状态机 |
| 鉴权 | 需登录 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `allCount` | int | 全部 |
| `unusedCount` | int | 待使用（`UNUSED`） |
| `usedCount` | int | 已使用（`USED`） |
| `expiredCount` | int | 已失效计数（`EXPIRED` + `VOIDED` 合计） |
| `transferringCount` | int | 转让中（`TRANSFERRING`） |
| `transferredCount` | int | 已转让（`TRANSFERRED`） |

**请求示例**

```
GET /api/tickets/summary
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "allCount": 4,
    "unusedCount": 2,
    "usedCount": 1,
    "expiredCount": 1,
    "transferringCount": 0,
    "transferredCount": 0
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`

**幂等 / 并发 / 限流**：读接口；缓存 `c:cache:ticket:summary:{userId}`（TTL 10s）。

---

#### API-C-022 票券详情（含核销二维码）

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-022 |
| 名称 | 票券详情 |
| 方法 + 路径 | `GET /api/tickets/{id}` |
| 需求编号 | ME-005 |
| 业务规则 | 3.2 票券状态机；`BR-VER-005/006`（入场次数）；附录 8.2 二维码方案 |
| 鉴权 | 需登录（越权校验：`ticket.user_id = 当前用户`） |
| 前置条件 | 无 |

**Path 参数**：`id`（票券 ID，必填）

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `ticketId` | string | 票券 ID |
| `ticketNo` | string | 票券码（人可读，用于手工输码兜底） |
| `qrToken` | string | **二维码签名串**（前端据此生成二维码图片；`qr_version` 变更后旧码失效） |
| `qrVersion` | int | 二维码版本号 |
| `status` | string | 票券状态 |
| `statusText` | string | 状态中文名 |
| `eventId` | string | 活动 ID |
| `eventTitle` | string | 活动标题 |
| `eventStartTime` / `eventEndTime` | string | 活动起止时间 |
| `venue` | string | 场馆 |
| `sessionId` | string | 场次 ID（可空） |
| `sessionName` | string | 场次名称 |
| `ticketTypeName` | string | 票种名称 |
| `ticketCategory` | string | 票种类别 |
| `realnameMask` | string | 持票人姓名脱敏 |
| `entryLimit` | int | 入场次数上限 |
| `usedCount` | int | 已入场次数 |
| `entryText` | string | 入场次数展示文案（如 `已入场 1/4 次`） |
| `firstVerifyTime` | string | 首次核销时间 |
| `usedAt` | string | 最近一次入场时间 |
| `expireTime` | string | 失效时间 |
| `voidReason` | string | 作废原因，取值 `REFUND` / `ADMIN_VOID`；可空（仅 `status = VOIDED` 时非空） |
| `source` | string | 票券来源 |
| `transferCount` | int | **已发起转让次数**（含进行中与已完成，上限 `transfer_max_times` 默认 1） |
| `transferId` | string | 进行中的转让单 ID（可空） |
| `qrAvailable` | boolean | 当前是否可出示核销（仅 `UNUSED` 且未在退款/转让中为 `true`） |

**请求示例**

```
GET /api/tickets/1880011223344580001
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "ticketId": "1880011223344580001",
    "ticketNo": "TK20261115000001",
    "qrToken": "eyJ2IjoxLCJ0IjoiVEsyMDI2MTExNTAwMDAwMSIsInMiOiI3ZjNhMWM5ZTRiN2Q0ZTJmIn0.hmacsign",
    "qrVersion": 1,
    "status": "UNUSED",
    "statusText": "待使用",
    "eventId": "1880011223344556677",
    "eventTitle": "2026 星梦动漫嘉年华",
    "eventStartTime": "2026-11-15 09:00:00",
    "eventEndTime": "2026-11-15 18:00:00",
    "venue": "国家会展中心 5.1 馆",
    "sessionId": "1880011223344557001",
    "sessionName": "11月15日",
    "ticketTypeName": "单日普通票",
    "ticketCategory": "NORMAL",
    "realnameMask": "张*",
    "entryLimit": 1,
    "usedCount": 0,
    "entryText": "可入场 1 次",
    "firstVerifyTime": null,
    "usedAt": null,
    "expireTime": "2026-11-15 18:00:00",
    "voidReason": null,
    "source": "PURCHASE",
    "transferCount": 0,
    "transferId": null,
    "qrAvailable": true
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`、`40216`（票券不存在或无权访问）

**幂等 / 并发 / 限流**：读接口；`qrToken` 每次返回当前有效版本，**不缓存**（补发后 `qr_version + 1` 立即生效）。

---

### 5.6 F 组：报名

#### API-C-023 报名项目列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-023 |
| 名称 | 报名项目列表 |
| 方法 + 路径 | `GET /api/events/{id}/signup-items` |
| 需求编号 | SIG-004 |
| 业务规则 | `BR-SIG-001`（报名窗口）、`BR-SIG-002`（项目状态）、`BR-SIG-003`（名额）；索引 `idx_si_event_status` |
| 鉴权 | 免登录（白名单） |
| 前置条件 | 无 |

**Path 参数**：`id`（活动 ID，必填）

**响应参数（`data`）**：数组，元素如下

| 字段名 | 类型 | 说明 |
|---|---|---|
| `signupItemId` | string | 项目 ID |
| `eventId` | string | 活动 ID |
| `name` | string | 项目名称（如「志愿者招募」「COSER 自由行」） |
| `coverUrl` | string | 项目封面（可空） |
| `description` | string | 项目说明 |
| `status` | string | `DRAFT` / `NOT_STARTED` / `SIGNING` / `CLOSED` / `FINISHED` |
| `statusText` | string | 状态中文名（如「已结束」） |
| `signupStartTime` | string | 报名开始时间 |
| `signupEndTime` | string | 报名截止时间 |
| `signupable` | boolean | 当前是否可报名（窗口内 + `SIGNING` + 名额未满） |
| `requireRealname` | boolean | 是否要求实名 |
| `requireMaterial` | boolean | 是否要求上传资质材料 |
| `materialDesc` | string | 材料要求说明 |
| `quota` | int | 名额上限（可空 = 不限） |
| `approvedCount` | int | 已通过数量 |
| `checkinEnabled` | boolean | 是否启用现场签到 |
| `formSchema` | array | 报名表单字段定义（前端据此动态渲染），见下 |
| `myRecordStatus` | string | 当前用户对该项目的报名状态（未登录或未报名为 `null`） |

**`formSchema[]` 元素**（由管理端配置）

| 字段名 | 类型 | 说明 |
|---|---|---|
| `fieldKey` | string | 字段键 |
| `label` | string | 字段名称 |
| `fieldType` | string | `TEXT` / `TEXTAREA` / `NUMBER` / `DATE` / `SELECT` / `MULTI_SELECT` / `IMAGE` / `FILE` |
| `required` | boolean | 是否必填 |
| `options` | array | 选项（`SELECT`/`MULTI_SELECT` 时） |
| `placeholder` | string | 占位提示 |
| `maxLength` | int | 文本长度上限 |
| `maxCount` | int | 附件数量上限 |

**请求示例**

```
GET /api/events/1880011223344556677/signup-items
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": [
    {
      "signupItemId": "1880011223344590001",
      "eventId": "1880011223344556677",
      "name": "志愿者招募",
      "coverUrl": "https://cdn.manzhan.example.com/signup/s1.jpg",
      "description": "协助现场秩序维护，提供工作餐与证明",
      "status": "SIGNING",
      "statusText": "报名中",
      "signupStartTime": "2026-10-01 00:00:00",
      "signupEndTime": "2026-11-01 23:59:59",
      "signupable": true,
      "requireRealname": true,
      "requireMaterial": true,
      "materialDesc": "请上传本人身份证正面照与个人近照各 1 张",
      "quota": 100,
      "approvedCount": 37,
      "checkinEnabled": true,
      "formSchema": [
        { "fieldKey": "realnameId", "label": "实名信息", "fieldType": "SELECT", "required": true, "options": [], "placeholder": "请选择已实名信息", "maxLength": null, "maxCount": null },
        { "fieldKey": "skill", "label": "特长", "fieldType": "TEXTAREA", "required": false, "options": [], "placeholder": "如：摄影、日语翻译", "maxLength": 200, "maxCount": null },
        { "fieldKey": "materials", "label": "资质材料", "fieldType": "IMAGE", "required": true, "options": [], "placeholder": null, "maxLength": null, "maxCount": 5 }
      ],
      "myRecordStatus": null
    }
  ],
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`41005`（活动不存在）

**幂等 / 并发 / 限流**：读接口；缓存 `biz:cache:signup:schema:{itemId}`（TTL 300s）。

---

#### API-C-024 提交报名

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-024 |
| 名称 | 提交报名 |
| 方法 + 路径 | `POST /api/signup-records` |
| 需求编号 | SIG-005 |
| 业务规则 | `BR-SIG-001`（窗口）、`002`（项目状态）、`003`（名额）、`004`（必填）、`005`（附件规格）、`006`（重复报名） |
| 鉴权 | 需登录（**报名不强制实名**；仅当项目 `requireRealname = true` 时校验） |
| 前置条件 | 项目 `SIGNING` 且在报名窗口内；名额未满；无同项目非终态记录 |

**请求头**：`Authorization`、`X-Idempotency-Key`（必填）、`X-Request-Id`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `signupItemId` | string | 是 | `1880011223344590001` | 报名项目 ID | 存在且 `SIGNING`（`BR-SIG-002`） |
| `realnameId` | string | 条件 | `1880011223344559001` | 实名 ID；项目 `requireRealname = true` 时必填 | `BR-SIG-004` |
| `formData` | string | 是 | `"{\"skill\":\"摄影\"}"` | 表单提交值，键与 `formSchema.fieldKey` 对应；**按约定为 JSON 文本字符串**（前端 `JSON.stringify` 后发送，后端 `SignupSubmitRequest.formData` 为 String） | 按 schema 逐项校验（`BR-SIG-004`） |
| `materials` | array | 条件 | — | 材料数组；项目 `requireMaterial = true` 时至少 1 项 | `BR-SIG-005` |

**`materials[]` 元素**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `materialType` | string | 是 | `PHOTO` | `ID_CARD`/`PHOTO`/`WORK_PROOF`/`PORTFOLIO`/`OTHER` | 枚举内 |
| `materialName` | string | 是 | `个人近照` | 材料名称（展示用） | 长度 ≤ 255 |
| `fileUrl` | string | 是 | `https://oss.../xxx.jpg` | 文件地址（**先经 `API-C-043` 上传获得**） | 非空；**同一次提交内各材料的 `fileUrl` 必须互不相同**（2026-10-12 补：否则同一上传结果反复放进数组即可刷满 5 份上限，审核方看到 5 份重复材料而库内 file_url 全同） |
| `fileName` | string | 否 | `photo.jpg` | 原始文件名 | — |
| `fileSize` | long | 否 | `204800` | 文件大小（字节） | ≤ `upload.max_size_mb` |
| `fileType` | string | 否 | `IMAGE` | `IMAGE`/`PDF`/`DOC`/`OTHER` | 白名单 `jpg/jpeg/png/pdf` |
| `sort` | int | 否 | `0` | 排序 | — |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `signupRecordId` | string | 报名记录 ID |
| `signupNo` | string | 报名单号 |
| `status` | string | 固定 `PENDING`（申请中） |
| `statusText` | string | `申请中` |
| `submitTime` | string | 提交时间 |
| `returnCount` | int | 退回重提次数（初始 0） |

**请求示例**

```json
POST /api/signup-records
Authorization: Bearer <accessToken>
X-Idempotency-Key: 1a2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d

{
  "signupItemId": "1880011223344590001",
  "realnameId": "1880011223344559001",
  "formData": "{\"skill\": \"摄影与日语翻译\"}",
  "materials": [
    { "materialType": "ID_CARD", "materialName": "身份证正面", "fileUrl": "https://oss.manzhan.example.com/signup/a1.jpg", "fileName": "idcard.jpg", "fileSize": 204800, "fileType": "IMAGE", "sort": 0 },
    { "materialType": "PHOTO", "materialName": "个人近照", "fileUrl": "https://oss.manzhan.example.com/signup/a2.jpg", "fileName": "photo.jpg", "fileSize": 180000, "fileType": "IMAGE", "sort": 1 }
  ]
}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "signupRecordId": "1880011223344600001",
    "signupNo": "SU20260928000001",
    "status": "PENDING",
    "statusText": "申请中",
    "submitTime": "2026-09-28 11:02:15",
    "returnCount": 0
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40704`（窗口外）、`40706`（项目已结束）、`40707`（名额已满）、`40711`（必填缺失）、`40712`（附件规格）、`40713`（重复报名）、`40005`（重复提交）

**幂等 / 并发**：`X-Idempotency-Key` + 非终态唯一（`BR-SIG-006`）；名额并发用 `signup_item.approved_count` 条件更新 + 分布式锁 `biz:lock:signup:submit:{itemId}`。

---

#### API-C-025 我的报名记录

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-025 |
| 名称 | 我的报名记录 |
| 方法 + 路径 | `GET /api/signup-records` |
| 需求编号 | SIG-002 / SIG-006 |
| 业务规则 | 3.4 报名状态机；索引 `idx_sr_user_status` |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 默认 | 示例 | 说明 |
|---|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | `1` | 页码 |
| `pageSize` | int | 否 | 20 | `10` | 每页条数，最大 100 |
| `status` | string | 否 | — | `APPROVED` | `PENDING`/`APPROVED`/`RETURNED`/`REJECTED`；不传 = 全部 |

**响应参数（`data`，分页结构）**

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `signupRecordId` | string | 报名记录 ID |
| `signupNo` | string | 报名单号 |
| `signupItemId` | string | 项目 ID |
| `itemName` | string | 项目名称 |
| `eventId` | string | 活动 ID |
| `eventTitle` | string | 活动标题 |
| `coverUrl` | string | 项目封面 |
| `status` | string | 报名状态 |
| `statusText` | string | 状态中文名 |
| `auditOpinion` | string | 审核意见（`RETURNED`/`REJECTED` 时非空） |
| `returnCount` | int | 退回重提次数 |
| `canResubmit` | boolean | 是否可重新提交（`RETURNED` 且未超次数且窗口内） |
| `checkedIn` | boolean | 是否已签到 |
| `checkinTime` | string | 签到时间（可空） |
| `submitTime` | string | 提交时间 |
| `realnameMask` | string | 报名人姓名脱敏（可空） |

**请求示例**

```
GET /api/signup-records?status=RETURNED&pageNum=1&pageSize=10
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "list": [
      {
        "signupRecordId": "1880011223344600001",
        "signupNo": "SU20260928000001",
        "signupItemId": "1880011223344590001",
        "itemName": "志愿者招募",
        "eventId": "1880011223344556677",
        "eventTitle": "2026 星梦动漫嘉年华",
        "coverUrl": "https://cdn.manzhan.example.com/signup/s1.jpg",
        "status": "RETURNED",
        "statusText": "已退回",
        "auditOpinion": "个人近照不清晰，请重新上传",
        "returnCount": 1,
        "canResubmit": true,
        "checkedIn": false,
        "checkinTime": null,
        "submitTime": "2026-09-28 11:02:15",
        "realnameMask": "张*"
      }
    ],
    "total": 1,
    "pageNum": 1,
    "pageSize": 10,
    "hasNext": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40002`

**幂等 / 并发 / 限流**：读接口；仅返回当前用户记录。

---

#### API-C-026 报名状态统计

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-026 |
| 名称 | 报名状态统计 |
| 方法 + 路径 | `GET /api/signup-records/summary` |
| 需求编号 | SIG-006 |
| 业务规则 | 3.4 报名状态机 |
| 鉴权 | 需登录 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `allCount` | int | 全部 |
| `pendingCount` | int | 申请中（`PENDING`） |
| `approvedCount` | int | 已通过（`APPROVED`） |
| `returnedCount` | int | 退回（`RETURNED`） |
| `rejectedCount` | int | 未通过（`REJECTED`） |

**请求示例**

```
GET /api/signup-records/summary
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": { "allCount": 3, "pendingCount": 1, "approvedCount": 1, "returnedCount": 1, "rejectedCount": 0 },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`

**幂等 / 并发 / 限流**：读接口。

---

#### API-C-027 报名详情

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-027 |
| 名称 | 报名详情 |
| 方法 + 路径 | `GET /api/signup-records/{id}` |
| 需求编号 | SIG-006 |
| 业务规则 | 3.4 报名状态机；`BR-SIG-007`（审核意见） |
| 鉴权 | 需登录（越权校验：`signup_record.user_id = 当前用户`） |
| 前置条件 | 无 |

**Path 参数**：`id`（报名记录 ID，必填）

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `signupRecordId` | string | 记录 ID |
| `signupNo` | string | 报名单号 |
| `signupItemId` | string | 项目 ID |
| `itemName` | string | 项目名称 |
| `itemDescription` | string | 项目说明 |
| `eventId` | string | 活动 ID |
| `eventTitle` | string | 活动标题 |
| `status` | string | 报名状态 |
| `statusText` | string | 状态中文名 |
| `realnameId` / `realnameMask` | string | 实名 ID / 姓名脱敏 |
| `formData` | object | 表单提交值（**2026-10-20 起**由库内 JSON 文本解析为对象下发，键与 `formSchema.fieldKey` 对应；此前误传 JSON 字符串，前端 `formData[fieldKey]` 会得到 `undefined`） |
| `formSchema` | array | 报名表单字段定义（与 C-023 同结构，含 `fieldKey`/`label`/`fieldType` 等），前端据此直接按中文 label 渲染动态字段，无需再回查 C-023 |
| `materials` | array | 已上传材料（`materialId`/`materialType`/`materialName`/`fileUrl`/`fileType`/`fileSize`） |
| `auditOpinion` | string | 审核意见 |
| `auditorName` | string | 审核人姓名快照（可空） |
| `auditTime` | string | 审核时间 |
| `returnCount` | int | 退回重提次数 |
| `canResubmit` | boolean | 是否可重新提交 |
| `checkedIn` | boolean | 是否已签到 |
| `checkinTime` | string | 签到时间 |
| `checkinType` | string | `SELF` / `ADMIN` |
| `submitTime` | string | 提交时间 |

**请求示例**

```
GET /api/signup-records/1880011223344600001
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "signupRecordId": "1880011223344600001",
    "signupNo": "SU20260928000001",
    "signupItemId": "1880011223344590001",
    "itemName": "志愿者招募",
    "itemDescription": "协助现场秩序维护，提供工作餐与证明",
    "eventId": "1880011223344556677",
    "eventTitle": "2026 星梦动漫嘉年华",
    "status": "RETURNED",
    "statusText": "已退回",
    "realnameId": "1880011223344559001",
    "realnameMask": "张*",
    "formData": { "serviceDate": "2026-11-14", "skill": "摄影与日语翻译" },
    "formSchema": [
      { "fieldKey": "serviceDate", "label": "可服务日期", "fieldType": "DATE", "required": true, "options": [], "placeholder": "请选择可服务日期", "maxLength": null, "maxCount": null },
      { "fieldKey": "skill", "label": "特长", "fieldType": "TEXTAREA", "required": false, "options": [], "placeholder": "如：摄影、日语翻译", "maxLength": 200, "maxCount": null }
    ],
    "materials": [
      { "materialId": "1880011223344610001", "materialType": "ID_CARD", "materialName": "身份证正面", "fileUrl": "https://oss.manzhan.example.com/signup/a1.jpg", "fileType": "IMAGE", "fileSize": 204800 }
    ],
    "auditOpinion": "个人近照不清晰，请重新上传",
    "auditorName": "运营小美",
    "auditTime": "2026-09-28 15:20:00",
    "returnCount": 1,
    "canResubmit": true,
    "checkedIn": false,
    "checkinTime": null,
    "checkinType": null,
    "submitTime": "2026-09-28 11:02:15"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`、`40714`（报名记录不存在或无权访问）

**幂等 / 并发 / 限流**：读接口；材料下载走 OSS 签名 URL（有效期 15 分钟，可配置）。

> **重新提交报名**：本期复用同一接口语义，前端在 `canResubmit = true` 时调用 `PUT /api/signup-records/{id}`（**P1，见第 6 章**），逻辑为 `RETURNED → PENDING`（`return_count += 1`，`BR-SIG-008`）。

---

### 5.7 G 组：实名

#### API-C-028 实名列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-028 |
| 名称 | 实名列表 |
| 方法 + 路径 | `GET /api/realname` |
| 需求编号 | ME-008 |
| 业务规则 | `BR-RN-009`（脱敏展示）、`BR-RN-012`（不可修改） |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 |
|---|---|---|---|---|
| `idType` | string | 否 | `ID_CARD` | 证件类型筛选，默认 `ID_CARD` |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `idTypeOptions` | array | 证件类型下拉（本期仅 `ID_CARD`），元素 `{idType, idTypeName, enabled}` |
| `maxCount` | int | 单用户实名数量上限（`realname.max_count`，默认 5） |
| `total` | int | 已绑定条数 |
| `list` | array | 实名列表，见下 |

**`list[]` 元素**（**全部脱敏**，不含明文）

| 字段名 | 类型 | 说明 |
|---|---|---|
| `realnameId` | string | 实名 ID |
| `realNameMask` | string | 姓名脱敏（`张*`） |
| `idType` | string | 证件类型 |
| `idTypeName` | string | 证件类型中文名 |
| `idCardMask` | string | 证件号脱敏（`110***********1234`） |
| `verifyStatus` | string | `UNVERIFIED` / `VERIFIED` / `FAILED` |
| `verifyStatusText` | string | 校验状态中文名 |
| `isDefault` | boolean | 是否默认实名 |
| `lastUsedAt` | string | 最近使用时间（可空） |
| `deletable` | boolean | 是否可删除（未被订单引用） |
| `createdAt` | string | 添加时间 |

**请求示例**

```
GET /api/realname?idType=ID_CARD
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "idTypeOptions": [
      { "idType": "ID_CARD", "idTypeName": "中华人民共和国居民身份证", "enabled": true }
    ],
    "maxCount": 5,
    "total": 2,
    "list": [
      {
        "realnameId": "1880011223344559001",
        "realNameMask": "张*",
        "idType": "ID_CARD",
        "idTypeName": "中华人民共和国居民身份证",
        "idCardMask": "110***********1234",
        "verifyStatus": "VERIFIED",
        "verifyStatusText": "校验通过",
        "isDefault": true,
        "lastUsedAt": "2026-09-28 10:15:00",
        "deletable": false,
        "createdAt": "2026-09-01 09:00:00"
      }
    ]
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`

**幂等 / 并发 / 限流**：读接口；**仅返回 `*_mask` 字段，绝不返回明文或密文**（`BR-RN-009`）。

---

#### API-C-029 新增实名

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-029 |
| 名称 | 新增实名 |
| 方法 + 路径 | `POST /api/realname` |
| 需求编号 | ME-008 |
| 业务规则 | `BR-RN-001`（证件类型）、`002`（格式与校验位）、`003`（姓名格式）、`004`（全局唯一）、`005`（数量上限）、`010`（加密存储） |
| 鉴权 | 需登录 |
| 前置条件 | 已登录；未超实名数量上限 |

**请求头**：`Authorization`、`X-Idempotency-Key`（建议）、`X-Request-Id`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `realName` | string | 是 | `张三` | 真实姓名（**明文传入，服务端加密落库**） | 2–30 字符，中文/字母/间隔号（`BR-RN-003`） |
| `idType` | string | 是 | `ID_CARD` | 证件类型，本期仅 `ID_CARD` | `BR-RN-001` |
| `idCardNo` | string | 是 | `11010119900307123X` | 证件号（**明文传入，服务端加密 + 哈希落库**） | 18 位，校验位算法（`BR-RN-002`） |
| `isDefault` | boolean | 否 | `true` | 是否设为默认实名 | — |

**响应参数（`data`）**：新增后的实名对象（**脱敏**），字段同 `API-C-028` 的 `list[]` 元素。

**请求示例**

```json
POST /api/realname
Authorization: Bearer <accessToken>
X-Idempotency-Key: 2b3c4d5e-6f7a-8b9c-0d1e-2f3a4b5c6d7e

{
  "realName": "张三",
  "idType": "ID_CARD",
  "idCardNo": "11010119900307123X",
  "isDefault": true
}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "realnameId": "1880011223344559001",
    "realNameMask": "张*",
    "idType": "ID_CARD",
    "idTypeName": "中华人民共和国居民身份证",
    "idCardMask": "110***********123X",
    "verifyStatus": "UNVERIFIED",
    "verifyStatusText": "未校验",
    "isDefault": true,
    "lastUsedAt": null,
    "deletable": true,
    "createdAt": "2026-09-28 11:30:00"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40101`（格式/校验位）、`40102`（证件号已绑定）、`40103`（数量上限）、`40105`（姓名格式）、`40106`（证件类型不支持）

**幂等 / 并发**：`uk_realname_user_id_card`（`user_id + id_card_hash + deleted`）保证同一用户同证件不重复；证件号全局唯一（`BR-RN-004`）冲突返回 `40102`。限流 10 次/小时/用户。

> **合规**：明文仅在请求体传输（HTTPS 加密），服务端**不落明文**，只存 `real_name_cipher` / `id_card_cipher`（AES-GCM）+ `id_card_hash`（HMAC-SHA256）+ `*_mask`（`BR-RN-010`）。

---

#### API-C-030 删除实名

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-030 |
| 名称 | 删除实名 |
| 方法 + 路径 | `DELETE /api/realname/{id}` |
| 需求编号 | ME-008 |
| 业务规则 | `BR-RN-012`（已产生订单的实名不可删除） |
| 鉴权 | 需登录 |
| 前置条件 | 实名归属当前用户；**未被任何订单/票券引用** |

**Path 参数**：`id`（实名 ID，必填）

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `realnameId` | string | 实名 ID |
| `total` | int | 删除后剩余实名条数 |

**请求示例**

```
DELETE /api/realname/1880011223344559002
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": { "realnameId": "1880011223344559002", "total": 1 },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`、`40104`（该实名已用于购票，不可删除）、`40111`（实名信息不存在或无权访问）

**幂等 / 并发**：逻辑删除；重复删除返回成功。判断「已用于购票」= 存在 `order.realname_id` 或 `ticket.realname_id` 引用。

---

### 5.8 H 组：留言板

#### API-C-031 留言列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-031 |
| 名称 | 留言列表 |
| 方法 + 路径 | `GET /api/events/{id}/messages` |
| 需求编号 | TIC-013 |
| 业务规则 | `BR-MSG-005`（公告提示条）、`BR-MSG-006`（审核流转，C 端仅展示 `VISIBLE`）；索引 `idx_msg_event_status_top` |
| 鉴权 | 免登录（白名单） |
| 前置条件 | 无 |

**Path 参数**：`id`（活动 ID，必填）

**Query 参数**

| 参数名 | 类型 | 必填 | 默认 | 示例 | 说明 |
|---|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | `1` | 页码 |
| `pageSize` | int | 否 | 20 | `10` | 每页条数，最大 100 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `notice` | string | 留言板顶部官方提示条文案（`BR-MSG-005` 固定文案） |
| `canPublish` | boolean | 当前是否可发布（登录 + 活动未 `FINISHED`；游客为 `false`） |
| `list` | array | 留言列表（**仅 `VISIBLE`**，置顶优先，时间倒序） |
| `total` / `pageNum` / `pageSize` / `hasNext` | — | 分页字段 |

> **实现口径（2026-10-20 补记）**：`notice` 取自配置 `manzhan.c.message.notice`
> （`CommonProperties.C.Message#notice`，取值即 `BR-MSG-005` 冻结文案，可运维覆盖）；
> `canPublish` = **已登录 且 活动未 `FINISHED`**，活动状态由
> `MessagePublishService#boardOpen` 判定（与发布接口 `40805` 的拦截谓词**同一个方法**，
> 保证「列表说能发、发布就能发」）。前端**不可**用 `canPublish` 判「活动已结束」——
> 游客态它恒为 `false`，只读态应由 `GET /api/events/{id}` 的 `status` 派生。

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `messageId` | string | 留言 ID |
| `userId` | string | 发布用户 ID |
| `nickname` | string | 昵称快照 |
| `avatarUrl` | string | 头像快照 |
| `content` | string | 留言内容（已按敏感词策略处理的最终展示文本） |
| `images` | array | 图片 URL 数组 |
| `isTop` | boolean | 是否置顶 |
| `replyContent` | string | 官方回复内容（可空） |
| `replyTime` | string | 官方回复时间（可空） |
| `createdAt` | string | 发布时间 |

**请求示例**

```
GET /api/events/1880011223344556677/messages?pageNum=1&pageSize=20
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "notice": "留言板仅供交流，禁止发布出票、收票、换票等交易信息；如需转让门票请使用官方『领取转让』功能",
    "canPublish": true,
    "list": [
      {
        "messageId": "1880011223344620001",
        "userId": "1923456789012345678",
        "nickname": "阿宅本宅",
        "avatarUrl": "https://cdn.manzhan.example.com/avatar/a1b2c3.png",
        "content": "现场有哪些摊位呀，第一次来求攻略！",
        "images": [],
        "isTop": false,
        "replyContent": "本届共有 500+ 同人摊位，详见活动详情页地图。",
        "replyTime": "2026-09-27 20:10:00",
        "createdAt": "2026-09-27 19:55:00"
      }
    ],
    "total": 1,
    "pageNum": 1,
    "pageSize": 20,
    "hasNext": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`41005`（活动不存在）

**幂等 / 并发 / 限流**：读接口；活动留言列表走 Redis 缓存 `biz:cache:msg:list:{eventId}:{page}`（TTL 30s）。

---

#### API-C-032 发布留言

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-032 |
| 名称 | 发布留言 |
| 方法 + 路径 | `POST /api/events/{id}/messages` |
| 需求编号 | TIC-013 |
| 业务规则 | `BR-MSG-001`（敏感词拦截）、`002`（命中策略）、`003`（联系方式拦截）、`004`（频率 + 去重）、`008`（封禁）、`009`（活动可读不可发） |
| 鉴权 | 需登录（**不要求实名**） |
| 前置条件 | 活动未 `FINISHED`；用户未封禁；未触发频率限制 |

**Path 参数**：`id`（活动 ID，必填）

**请求头**：`Authorization`、`X-Idempotency-Key`（必填）、`X-Request-Id`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `content` | string | 是 | `现场有哪些摊位呀` | 留言内容，1–1000 字 | 长度校验；**服务端敏感词过滤**（`BR-MSG-001`） |
| `images` | array | 否 | `["https://oss.../m1.jpg"]` | 图片 URL 数组，最多 9 张 | 数量 ≤ 9 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `messageId` | string | 留言 ID |
| `status` | string | `message.status`：`VISIBLE`（放行展示）/ `PENDING`（转人工待审，**C 端暂不展示**）/ `HIDDEN` |
| `statusText` | string | 状态中文名 |
| `hitSensitive` | boolean | 是否命中敏感词 |
| `interceptType` | string | `NONE` / `REJECT` / `REVIEW` / `REPLACE` |
| `content` | string | 落库后的最终内容（`REPLACE` 策略下为替换后的文本） |
| `createdAt` | string | 发布时间 |

**请求示例**

```json
POST /api/events/1880011223344556677/messages
Authorization: Bearer <accessToken>
X-Idempotency-Key: 3c4d5e6f-7a8b-9c0d-1e2f-3a4b5c6d7e8f

{
  "content": "现场有哪些摊位呀，第一次来求攻略！",
  "images": []
}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "messageId": "1880011223344620001",
    "status": "VISIBLE",
    "statusText": "已展示",
    "hitSensitive": false,
    "interceptType": "NONE",
    "content": "现场有哪些摊位呀，第一次来求攻略！",
    "createdAt": "2026-09-28 11:45:00"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40801`（敏感词拦截）、`40802`（过于频繁 / 重复内容）、`40803`（账号已被限制）、`40804`（长度越界）、`40805`（留言板已关闭）、`40005`（重复提交）

**幂等 / 并发 / 限流**
- **幂等**：`X-Idempotency-Key` + 同一用户同一活动 1 小时内相同内容去重（`BR-MSG-004`）。
- **限流**：同一用户同一活动 **5 分钟 3 条**（可配置，`message.rate_limit`）。
- **拦截策略**：默认 `REJECT`（返回 `40801`）；策略为 `REVIEW` 时留言落 `PENDING` 且**返回成功**（`status = PENDING`，C 端提示「留言已提交，审核通过后展示」）；策略为 `REPLACE` 时替换敏感词后 `VISIBLE`。词库改动即时生效（`ADM-I03`）。

---

### 5.9 I 组：退款

#### API-C-033 提交退票申请

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-033 |
| 名称 | 提交退票申请 |
| 方法 + 路径 | `POST /api/orders/{id}/refund` |
| 需求编号 | ME-013 |
| 业务规则 | `BR-REF-001`（**不支持自助退票，仅提交申请**）、`002`（可退条件）、`003`（已核销剔除）、`004`（活动已开始）、`005`（截止时间）、`006`（票券失效）、`011`（部分退款）；写归属：**C 端仅 INSERT 初始申请行（`status = APPLIED`）** |
| 鉴权 | 需登录 + 需实名 |
| 前置条件 | 订单归属当前用户；`order.status = PAID`；申请票据未核销、未失效、未在转让中；在退票截止时间内 |

**Path 参数**：`id`（订单 ID，必填）

**请求头**：`Authorization`、`X-Request-Id`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `ticketIds` | array | 是 | `["1880011223344580001"]` | 申请退款的票券 ID 列表（支持部分退款）；**必须属于该订单** | 非空；`BR-REF-011` |
| `reasonType` | string | 是 | `CHANGE_PLAN` | `CHANGE_PLAN`/`BUY_MISTAKE`/`EVENT_CHANGE`/`DUPLICATE`/`OTHER` | 枚举内 |
| `reason` | string | 是 | `行程冲突去不了` | 申请原因（用户填写） | 长度 ≤ 500 |
| `evidenceUrls` | array | 否 | `["https://oss.../e1.jpg"]` | 凭证图片 URL 数组（最多 6 张） | 数量 ≤ 6 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `refundApplyId` | string | 退款申请 ID |
| `refundNo` | string | 退款单号（展示） |
| `orderId` | string | 订单 ID |
| `status` | string | 固定 `APPLIED`（待初审） |
| `statusText` | string | `待初审` |
| `applyAmount` | long | 申请退款金额（**分**，按 `BR-REF-014` 分摊计算） |
| `ticketCount` | int | 申请退款的票券数量 |
| `submitTime` | string | 提交时间 |
| `estimatedNote` | string | 进度说明文案，如「申请已提交，客服将在 1-3 个工作日内审核」 |

**请求示例**

```json
POST /api/orders/1880011223344570001/refund
Authorization: Bearer <accessToken>

{
  "ticketIds": ["1880011223344580001"],
  "reasonType": "CHANGE_PLAN",
  "reason": "行程冲突去不了",
  "evidenceUrls": []
}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "refundApplyId": "1880011223344630001",
    "refundNo": "RF20260928000001",
    "orderId": "1880011223344570001",
    "status": "APPLIED",
    "statusText": "待初审",
    "applyAmount": 5600,
    "ticketCount": 1,
    "submitTime": "2026-09-28 12:00:00",
    "estimatedNote": "申请已提交，客服将在 1-3 个工作日内审核"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40110`、`40003`、`40601`（活动已开始）、`40602`（超过退票截止时间）、`40603`（门票已失效）、`40604`（重复提交）、`40605`（订单状态不支持）、`40606`（已核销不可退）、`40608`（转让中）

**幂等 / 并发**
- **幂等**：同一 `order_id` 同时最多 1 条非终态申请（`APPLIED`/`FIRST_APPROVED`/`APPROVED`/`REFUNDING`）；重复提交返回既有申请单（`BR-VAL-030`）。
- **并发**：订单维度锁 `biz:lock:refund:apply:{orderId}`；申请成功后**冻结关联票券**（不可核销、不可转让）。
- **归属纪律**：C 端**只 INSERT**，`status` 固定 `APPLIED`；其余流转由管理端负责（`ARCHITECTURE.md` 5.1）。

---

#### API-C-034 退款进度列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-034 |
| 名称 | 退款进度列表 |
| 方法 + 路径 | `GET /api/refunds` |
| 需求编号 | ME-013 |
| 业务规则 | 3.3 退款状态机；索引 `idx_refund_user` |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 默认 | 示例 | 说明 |
|---|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | `1` | 页码 |
| `pageSize` | int | 否 | 20 | `10` | 每页条数，最大 100 |
| `status` | string | 否 | — | `APPLIED` | 退款状态筛选 |
| `orderId` | string | 否 | — | `1880011223344570001` | 按订单筛选 |

**响应参数（`data`，分页结构）**

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `refundApplyId` | string | 退款申请 ID |
| `refundNo` | string | 退款单号 |
| `orderId` | string | 订单 ID |
| `orderNo` | string | 订单号 |
| `eventTitle` | string | 活动标题 |
| `status` | string | `APPLIED`/`FIRST_APPROVED`/`APPROVED`/`REFUNDING`/`REFUNDED`/`FAILED`/`REJECTED` |
| `statusText` | string | 状态中文名（**用户可见**；`FAILED` 对外固定为「退款处理中」，不暴露「失败」字样） |
| `applyAmount` | long | 申请退款金额（分） |
| `actualAmount` | long | 实际退款金额（分，可空） |
| `reasonType` | string | 退款原因类型 |
| `reason` | string | 申请原因 |
| `ticketCount` | int | 退款票券数量 |
| `submitTime` | string | 提交时间 |
| `refundTime` | string | 退款成功时间（可空） |
| `progressNode` | string | 进度节点文案（`客服初审中` / `财务复核中` / `退款处理中` / `退款成功` / `已驳回`）；`FAILED` 时对外为「退款处理中」 |

**请求示例**

```
GET /api/refunds?status=APPLIED&pageNum=1&pageSize=10
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "list": [
      {
        "refundApplyId": "1880011223344630001",
        "refundNo": "RF20260928000001",
        "orderId": "1880011223344570001",
        "orderNo": "MZ2026111500012345",
        "eventTitle": "2026 星梦动漫嘉年华",
        "status": "APPLIED",
        "statusText": "待初审",
        "applyAmount": 5600,
        "actualAmount": null,
        "reasonType": "CHANGE_PLAN",
        "reason": "行程冲突去不了",
        "ticketCount": 1,
        "submitTime": "2026-09-28 12:00:00",
        "refundTime": null,
        "progressNode": "客服初审中"
      }
    ],
    "total": 1,
    "pageNum": 1,
    "pageSize": 10,
    "hasNext": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40002`

**幂等 / 并发 / 限流**：读接口；仅返回 `user_id = 当前用户` 的退款单。

> **状态说明**
> - `REFUNDING` 表示已调用微信退款 API 等待结果；`FAILED` 表示退款失败、**待人工介入重试**。
> - **对外展示口径（重要）**：`FAILED` 内部状态为「退款失败待人工」，但**面向用户的文案统一为「退款处理中，请稍后关注」**（或同等中性表述），**不得向用户暴露「失败」字样以免引起恐慌**；具体文案由前端按 `status` 映射，接口同时返回 `statusText`（`FAILED` 时为「退款处理中」）与 `progressNode`（`FAILED` 时为「退款处理中」）。
> - **人工重试分支**：`FAILED` 可由管理端人工重试回到 `REFUNDING`（`REFUNDING → REFUNDING` 重试口径的扩展）；重试成功最终置 `REFUNDED`，人工判定不可退则置 `REJECTED`。C 端仅展示，不参与流转。
> - `FAILED` 与 `REJECTED` 均为终态展示口径，但 `FAILED` 可经人工重试流转，`REJECTED` 不可逆。

---

#### API-C-035 退款进度详情

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-035 |
| 名称 | 退款进度详情 |
| 方法 + 路径 | `GET /api/refunds/{id}` |
| 需求编号 | ME-013 |
| 业务规则 | 3.3 退款状态机；`BR-REF-007`（两级审批） |
| 鉴权 | 需登录（越权校验：`refund_apply.user_id = 当前用户`） |
| 前置条件 | 无 |

**Path 参数**：`id`（退款申请 ID，必填）

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `refundApplyId` | string | 退款申请 ID |
| `refundNo` | string | 退款单号 |
| `orderId` / `orderNo` | string | 订单 ID / 订单号 |
| `eventTitle` | string | 活动标题 |
| `status` | string | 退款状态 |
| `statusText` | string | 状态中文名 |
| `applyAmount` | long | 申请退款金额（分） |
| `actualAmount` | long | 实际退款金额（分，可空） |
| `reasonType` / `reason` | string | 原因类型 / 原因 |
| `evidenceUrls` | array | 凭证图片 URL 数组 |
| `tickets` | array | 退款票券明细（`ticketId`/`ticketNo`/`ticketTypeName`/`sessionName`/`refundAmount`） |
| `submitTime` | string | 提交时间 |
| `firstReviewTime` / `firstReviewOpinion` | string | 初审时间 / 初审意见（可空） |
| `finalReviewTime` / `finalReviewOpinion` | string | 复核时间 / 复核意见（可空） |
| `refundTime` | string | 退款成功时间（可空） |
| `failReason` | string | 失败原因（可空；仅 `status = FAILED` 时非空，**内部排障字段，前端不直接展示**） |
| `progressNodes` | array | 审批链路节点（`nodeName`/`status`/`time`/`opinion`），用于前端时间轴展示；节点 `status` 取值 `DONE` / `DOING` / `TODO` / `RETRY` |
| `progressNodes[].nodeName` | string | 节点名：`提交申请` / `客服初审` / `财务复核` / `原路退款`；`FAILED` 时「原路退款」节点 `status = RETRY`、`nodeName` 展示为「退款处理中」 |

> **`FAILED` 的时间线表现**：内部状态 `FAILED` 时，「原路退款」节点回退为 `RETRY`（人工重试中），对外展示文案为「退款处理中」；人工重试成功后节点流转为 `DONE` 且 `status = REFUNDED`；人工判定不可退则节点转为 `DONE` 且 `status = REJECTED`（意见含终止原因）。

**请求示例**

```
GET /api/refunds/1880011223344630001
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "refundApplyId": "1880011223344630001",
    "refundNo": "RF20260928000001",
    "orderId": "1880011223344570001",
    "orderNo": "MZ2026111500012345",
    "eventTitle": "2026 星梦动漫嘉年华",
    "status": "FIRST_APPROVED",
    "statusText": "待复核",
    "applyAmount": 5600,
    "actualAmount": null,
    "reasonType": "CHANGE_PLAN",
    "reason": "行程冲突去不了",
    "evidenceUrls": [],
    "tickets": [
      { "ticketId": "1880011223344580001", "ticketNo": "TK20261115000001", "ticketTypeName": "单日普通票", "sessionName": "11月15日", "refundAmount": 5600 }
    ],
    "submitTime": "2026-09-28 12:00:00",
    "firstReviewTime": "2026-09-28 14:00:00",
    "firstReviewOpinion": "情况属实，同意退款",
    "finalReviewTime": null,
    "finalReviewOpinion": null,
    "refundTime": null,
    "failReason": null,
    "progressNodes": [
      { "nodeName": "提交申请", "status": "DONE", "time": "2026-09-28 12:00:00", "opinion": null },
      { "nodeName": "客服初审", "status": "DONE", "time": "2026-09-28 14:00:00", "opinion": "情况属实，同意退款" },
      { "nodeName": "财务复核", "status": "DOING", "time": null, "opinion": null },
      { "nodeName": "原路退款", "status": "TODO", "time": null, "opinion": null }
    ]
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`、`40607`（退款申请不存在或无权访问）

**幂等 / 并发 / 限流**：读接口。

---

### 5.10 J 组：通行证

#### API-C-036 我的通行证列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-036 |
| 名称 | 我的通行证列表 |
| 方法 + 路径 | `GET /api/passes` |
| 需求编号 | ME-009 |
| 业务规则 | `BR-PASS-001`（**七类型**）、`BR-PASS-007`（有效期）；索引 `idx_pass_user_status` |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 默认 | 示例 | 说明 |
|---|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | `1` | 页码 |
| `pageSize` | int | 否 | 20 | `10` | 每页条数，最大 100 |
| `status` | string | 否 | — | `UNUSED` | `UNUSED`/`EXPIRED`/`VOIDED`（**通行证为独立三值枚举，不复用 `ticket.status`；本期不可转让，无 `TRANSFERRING`/`TRANSFERRED`；核验不改状态，无 `USED`**） |
| `type` | string | 否 | — | `COSER_FREE` | `COSER_FREE`/`OFFICIAL_PHOTOGRAPHER`/`STAFF`/`EXHIBITOR`/`PARTNER`/`GUEST`/`PRESS` |

**Tab 对应**：全部；**有效** `UNUSED`（⚠️ 不叫「待使用」：通行证是资格，无「使用」动作）；已使用 `USED`；已失效 `EXPIRED` **与** `VOIDED` **两者均归入此 Tab**。

**响应参数（`data`，分页结构）**

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `passId` | string | 通行证 ID |
| `passNo` | string | 通行证编号 |
| `type` | string | `COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` / `STAFF` / `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS` |
| `typeName` | string | 类型中文名（`COSER 自由行` / `官方摄影师` / `工作人员` / `参展商` / `合作伙伴` / `嘉宾` / `媒体`，与 `type` 七值一一对应） |
| `eventId` | string | 绑定活动 ID |
| `eventTitle` | string | 活动标题 |
| `coverUrl` | string | 活动封面 |
| `orgName` | string | 所属机构 / 社团（可空） |
| `realnameMask` | string | 持证人姓名脱敏 |
| `validStart` / `validEnd` | string | 有效期起止 |
| `status` | string | 通行证状态 |
| `statusText` | string | 状态中文名 |
| `actions` | array | 可用操作：`VIEW_QR` |

**请求示例**

```
GET /api/passes?status=UNUSED&pageNum=1&pageSize=10
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "list": [
      {
        "passId": "1880011223344640001",
        "passNo": "PS20261115000001",
        "type": "COSER_FREE",
        "typeName": "COSER 自由行",
        "eventId": "1880011223344556677",
        "eventTitle": "2026 星梦动漫嘉年华",
        "coverUrl": "https://cdn.manzhan.example.com/event/e1.jpg",
        "orgName": "星尘社",
        "realnameMask": "张*",
        "validStart": "2026-11-15 09:00:00",
        "validEnd": "2026-11-16 18:00:00",
        "status": "UNUSED",
        "statusText": "有效",
        "actions": ["VIEW_QR"]
      }
    ],
    "total": 1,
    "pageNum": 1,
    "pageSize": 10,
    "hasNext": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40002`

**幂等 / 并发 / 限流**：读接口；仅返回 `user_id = 当前用户` 的通行证。

---

#### API-C-037 通行证详情

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-037 |
| 名称 | 通行证详情 |
| 方法 + 路径 | `GET /api/passes/{id}` |
| 需求编号 | ME-009 |
| 业务规则 | `BR-PASS-001`、`BR-PASS-008`（核销方式）；附录 8.2 二维码方案 |
| 鉴权 | 需登录（越权校验：`pass.user_id = 当前用户`） |
| 前置条件 | 无 |

**Path 参数**：`id`（通行证 ID，必填）

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `passId` | string | 通行证 ID |
| `passNo` | string | 通行证编号 |
| `qrToken` | string | 二维码签名串（前端生成二维码） |
| `qrVersion` | int | 二维码版本号 |
| `type` / `typeName` | string | 类型 / 类型中文名 |
| `eventId` / `eventTitle` | string | 活动 ID / 标题 |
| `eventStartTime` / `eventEndTime` | string | 活动起止时间 |
| `venue` | string | 场馆 |
| `orgName` | string | 所属机构 / 社团 |
| `realnameMask` | string | 持证人姓名脱敏 |
| `validStart` / `validEnd` | string | 有效期起止 |
| `status` / `statusText` | string | 状态 / 状态中文名 |
| `verifyCount` | int | 累计核验次数 |
| `firstVerifyTime` / `lastVerifyTime` | string | 首次 / 最近核验时间 |
| `revokeReason` | string | 吊销原因（可空） |
| `qrAvailable` | boolean | 当前是否可出示核验（有效期内 + `UNUSED`） |
| `verifiedToday` | boolean | 今日是否已核验过（按天多次核验场景；**仅管理端核销台消费**，C 端刻意不展示——通行证是资格，无「用几次」概念；2026-10-20 补登记，领域层早已计算） |
| `physicalPassNo` | string | 实体通行证编号（仅实体证持有人有值；null = 待现场领取实体证；2026-10-20 补登记） |
| `entryCredentialNote` | string | 固定提示「电子通行证仅用于现场人证一致性核验，入场请凭实体通行证」（后端下发，前端须展示；2026-10-20 补登记） |

**请求示例**

```
GET /api/passes/1880011223344640001
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "passId": "1880011223344640001",
    "passNo": "PS20261115000001",
    "qrToken": "eyJ2IjoxLCJ0IjoiUFMyMDI2MTExNTAwMDAwMSIsInMiOiI5YzFkMmUzZjRhNWIifQ.hmacsign",
    "qrVersion": 1,
    "type": "COSER_FREE",
    "typeName": "COSER 自由行",
    "eventId": "1880011223344556677",
    "eventTitle": "2026 星梦动漫嘉年华",
    "eventStartTime": "2026-11-15 09:00:00",
    "eventEndTime": "2026-11-16 18:00:00",
    "venue": "国家会展中心 5.1 馆",
    "orgName": "星尘社",
    "realnameMask": "张*",
    "validStart": "2026-11-15 09:00:00",
    "validEnd": "2026-11-16 18:00:00",
    "status": "UNUSED",
    "statusText": "有效",
    "verifyCount": 0,
    "firstVerifyTime": null,
    "lastVerifyTime": null,
    "revokeReason": null,
    "qrAvailable": true,
    "verifiedToday": false,
    "physicalPassNo": "PH2026-SD-0117",
    "entryCredentialNote": "电子通行证仅用于现场人证一致性核验，入场请凭实体通行证"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`、`40906`（通行证不存在或无权访问）

**幂等 / 并发 / 限流**：读接口。

---

#### API-C-038 通行证申请提交（**2026-10-20 已删除**）

> ❌ **端点已移除**：`POST /api/pass-applies` 不再存在，小程序 `services/pass.js#apply`
> 同步删除。COSER / 官方摄影师改由**报名审核通过后自动发证**（BR-PASS-012），
> 老志愿者观众证走 `POST /api/volunteer/pass-apply`（API-VOL-C-03）。
>
> 删除而不是保留的理由：C 端已无任何入口会调用它，留着等于给「绕过报名直接拿证」
> 留一条后门；而且它的 `passType` 白名单已收窄为单值 `VOLUNTEER`，与
> `/api/volunteer/pass-apply` 完全重复。
>
> 历史申请单不受影响：数据仍在 `pass_apply` 表，管理端审核台
> （`GET /api/admin/pass-applies`）可查；C 端查询出口见 API-C-039 说明。
>
> 本节以下内容仅作**历史契约留档**，不再有效。

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-038 |
| 名称 | 通行证申请提交 |
| 方法 + 路径 | `POST /api/pass-applies` |
| 需求编号 | ME-009 |
| 业务规则 | `BR-PASS-002`（一活动一类型一份）、`003`（COSER_FREE 材料）、`004`（OFFICIAL_PHOTOGRAPHER 材料）、`005`（`STAFF`/`EXHIBITOR`/`PARTNER`/`GUEST`/`PRESS` 五类不面向 C 端申请，由主办方直接发放）、`006`（审核流）、`009`（八类持证人一律免门票） |
| 鉴权 | 需登录 + **需实名** |
| 前置条件 | 未持有该活动同类型有效通行证；无同项目非终态申请 |

**请求头**：`Authorization`、`X-Idempotency-Key`（必填）、`X-Request-Id`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `eventId` | string | 是 | `1880011223344556677` | 活动 ID | 存在且开放该类型申请 |
| `passType` | string | 是 | `COSER_FREE` | `COSER_FREE` / `OFFICIAL_PHOTOGRAPHER`；**`STAFF` / `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS` 五类不允许自助申请**（由主办方直接发放） | `BR-PASS-001` / `BR-PASS-005` / `BR-PASS-006` |
| `realnameId` | string | 是 | `1880011223344559001` | 申请人实名 ID | 归属当前用户且 `VERIFIED` |
| `orgName` | string | 否 | `星尘社` | 所属机构 / 社团 | 长度 ≤ 128 |
| `contactPhone` | string | 否 | `13800008888` | 联系电话（服务端脱敏存储） | 手机号格式 |
| `formData` | object | 是 | `{"coserName":"夜莺","socialUrl":"https://weibo.com/xxx"}` | 申请表单值（按类型要求：`COSER_FREE` 需 cos 照 / 角色名 / 社交主页；`OFFICIAL_PHOTOGRAPHER` 需作品集链接 / 设备清单） | `BR-PASS-003` / `BR-PASS-004` |
| `materials` | array | 条件 | — | 材料数组（cos 照、作品集等），结构同 `API-C-024` 的 `materials` | 按类型要求非空 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `passApplyId` | string | 申请单 ID |
| `applyNo` | string | 申请单号 |
| `passType` / `passTypeName` | string | 申请类型 / 中文名 |
| `auditStatus` | string | 固定 `PENDING`（审核中） |
| `auditStatusText` | string | `审核中` |
| `returnCount` | int | 退回重提次数（初始 0） |
| `submitTime` | string | 提交时间 |

**请求示例**

```json
POST /api/pass-applies
Authorization: Bearer <accessToken>
X-Idempotency-Key: 4d5e6f7a-8b9c-0d1e-2f3a-4b5c6d7e8f9a

{
  "eventId": "1880011223344556677",
  "passType": "COSER_FREE",
  "realnameId": "1880011223344559001",
  "orgName": "星尘社",
  "contactPhone": "13800008888",
  "formData": { "coserName": "夜莺", "socialUrl": "https://weibo.com/nightingale" },
  "materials": [
    { "materialType": "PHOTO", "materialName": "cos 作品 1", "fileUrl": "https://oss.manzhan.example.com/pass/p1.jpg", "fileType": "IMAGE", "fileSize": 320000, "sort": 0 }
  ]
}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "passApplyId": "1880011223344650001",
    "applyNo": "PA20260928000001",
    "passType": "COSER_FREE",
    "passTypeName": "COSER 自由行",
    "auditStatus": "PENDING",
    "auditStatusText": "审核中",
    "returnCount": 0,
    "submitTime": "2026-09-28 13:10:00"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40110`、`40901`（类型不合法）、`40902`（重复申请）、`40903`（coser 材料不全）、`40904`（摄影师材料不全）、`40905`（STAFF 不可自助申请）、`40907`（活动未开放申请）、`40005`

**幂等 / 并发**：`uk_pa_user_type_event` 维度唯一（同用户同活动同类型仅 1 条非终态）；`X-Idempotency-Key` 防重复提交。

---

#### API-C-039 我的通行证申请列表（**2026-10-21 已删除**）

> ❌ **端点已移除**：`GET /api/pass-applies` 不再存在，小程序 `services/pass.js#applies`
> 与页面 `pages/pass/applies` 同步删除 —— 申证进度并入 `pages/volunteer/profile`
> 的「免票申证」分区，改走 `GET /api/volunteer/pass-applies`（API-VOL-C-04，
> 同一领域方法 `PassService#pageApplies`，passType 写死 `VOLUNTEER`）。
>
> 删除理由：`pass_apply` 与 `signup_record` 已实质合流 —— 报名联动发证
> （`PassIssueService#issueForSignup`）恒 `passApplyId=null`，**不写申请行**，
> 于是 pass_apply 只剩「老志愿者逐届申领免票入场」一条活路。通用版端点留着
> 只会让人误以为系统仍有「通用申证」能力，而写入口（C-038）早在 10-20 已删除。
>
> 本节以下内容仅作**历史契约留档**，不再有效。

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-039 |
| 名称 | 我的通行证申请列表 |
| 方法 + 路径 | `GET /api/pass-applies` |
| 现役替代 | `GET /api/volunteer/pass-applies`（API-VOL-C-04） |
| 需求编号 | ME-009 |
| 业务规则 | `pass_apply.audit_status`：`PENDING`/`APPROVED`/`RETURNED`/`REJECTED`；索引 `idx_pa_user_type_event` |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 默认 | 示例 | 说明 |
|---|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | `1` | 页码 |
| `pageSize` | int | 否 | 20 | `10` | 每页条数，最大 100 |
| `auditStatus` | string | 否 | — | `PENDING` | 审核状态筛选 |

**响应参数（`data`，分页结构）**

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `passApplyId` | string | 申请单 ID |
| `applyNo` | string | 申请单号 |
| `passType` / `passTypeName` | string | 类型 / 中文名 |
| `eventId` / `eventTitle` | string | 活动 ID / 标题 |
| `auditStatus` / `auditStatusText` | string | 审核状态 / 中文名 |
| `auditOpinion` | string | 审核意见（退回/未通过时非空） |
| `returnCount` | int | 退回重提次数 |
| `canResubmit` | boolean | 是否可重新提交（`RETURNED` 且未超次数） |
| `passId` | string | 审核通过后生成的通行证 ID（可空） |
| `auditTime` | string | 审核时间（可空） |
| `submitTime` | string | 提交时间 |

**请求示例**

```
GET /api/pass-applies?auditStatus=PENDING&pageNum=1&pageSize=10
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "list": [
      {
        "passApplyId": "1880011223344650001",
        "applyNo": "PA20260928000001",
        "passType": "COSER_FREE",
        "passTypeName": "COSER 自由行",
        "eventId": "1880011223344556677",
        "eventTitle": "2026 星梦动漫嘉年华",
        "auditStatus": "PENDING",
        "auditStatusText": "审核中",
        "auditOpinion": null,
        "returnCount": 0,
        "canResubmit": false,
        "passId": null,
        "auditTime": null,
        "submitTime": "2026-09-28 13:10:00"
      }
    ],
    "total": 1,
    "pageNum": 1,
    "pageSize": 10,
    "hasNext": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40002`

**幂等 / 并发 / 限流**：读接口。

---

### 5.11 K 组：转让（票券）

> **范围界定**：转让仅作用于 `ticket`（票券）。**通行证不可转让**（产品决策 #4），故无 `/api/passes/**/transfer` 接口。

#### API-C-040 发起票券转让

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-040 |
| 名称 | 发起转让 |
| 方法 + 路径 | `POST /api/transfers` |
| 需求编号 | ME-012 |
| 业务规则 | `BR-MSG-010`（发起条件）、`BR-MSG-012`（一票一码唯一归属）、`BR-MSG-014`（原票券 `TRANSFERRED`）、`BR-VAL-043` |
| 鉴权 | 需登录 + 需实名 |
| 前置条件 | 票券归属当前用户；`status = UNUSED`；`used_count = 0`；未过期；未在退款流程；未超过转让次数上限 |

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `ticketId` | string | 是 | `1880011223344580001` | 票券 ID | 归属当前用户且满足发起条件（`BR-MSG-010`） |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `transferId` | string | 转让单 ID |
| `transferNo` | string | 转让单号 |
| `ticketId` / `ticketNo` | string | 票券 ID / 票券码 |
| `status` | string | `PENDING`（待领取） |
| `statusText` | string | `待领取` |
| `transferCode` | string | 领取码 / 领取链接 token（用于分享；对接小程序分享卡片） |
| `expireTime` | string | 领取截止时间（发起 + 24 小时，可配置） |
| `initiateTime` | string | 发起时间 |

**请求示例**

```json
POST /api/transfers
Authorization: Bearer <accessToken>

{ "ticketId": "1880011223344580001" }
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "transferId": "1880011223344660001",
    "transferNo": "TR20260928000001",
    "ticketId": "1880011223344580001",
    "ticketNo": "TK20261115000001",
    "status": "PENDING",
    "statusText": "待领取",
    "transferCode": "tc_9f8e7d6c5b4a39281706",
    "expireTime": "2026-09-29 12:00:00",
    "initiateTime": "2026-09-28 12:00:00"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40110`、`40003`、`40811`（已核销/已失效/退款中）、`40814`（已转让过）、`40608`（退款中）

**幂等 / 并发**：同一票券同时最多 1 条 `PENDING` 转让单；发起后原票券 `status → TRANSFERRING`，二维码**临时冻结**（不可核销）。

---

#### API-C-041 转让详情

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-041 |
| 名称 | 转让详情（领取页） |
| 方法 + 路径 | `GET /api/transfers/{id}` |
| 需求编号 | ME-012 |
| 业务规则 | 3.7 转让状态机；`BR-MSG-011`（领取条件） |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Path 参数**：`id`（转让单 ID，必填）

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `transferId` | string | 转让单 ID |
| `transferNo` | string | 转让单号 |
| `bizType` | string | 固定 `TICKET` |
| `ticketId` / `ticketNo` | string | 票券 ID / 票券码（票券码在领取成功前对非发起人**脱敏或不下发**，可配置） |
| `eventId` / `eventTitle` | string | 活动 ID / 标题 |
| `coverUrl` | string | 活动封面 |
| `sessionName` | string | 场次名称 |
| `ticketTypeName` | string | 票种名称 |
| `fromUserName` | string | 发起人昵称（脱敏展示，如 `阿宅**`） |
| `status` | string | `PENDING`/`CLAIMED`/`CANCELLED`/`EXPIRED` |
| `statusText` | string | 状态中文名 |
| `expireTime` | string | 领取截止时间 |
| `claimable` | boolean | 当前用户是否可领取（已登录 + 已实名 + 非发起人 + `PENDING` + 未过期） |
| `isSelf` | boolean | 是否为当前用户发起的转让 |

**请求示例**

```
GET /api/transfers/1880011223344660001
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "transferId": "1880011223344660001",
    "transferNo": "TR20260928000001",
    "bizType": "TICKET",
    "ticketId": "1880011223344580001",
    "ticketNo": "TK20261115000001",
    "eventId": "1880011223344556677",
    "eventTitle": "2026 星梦动漫嘉年华",
    "coverUrl": "https://cdn.manzhan.example.com/event/e1.jpg",
    "sessionName": "11月15日",
    "ticketTypeName": "单日普通票",
    "fromUserName": "阿宅**",
    "status": "PENDING",
    "statusText": "待领取",
    "expireTime": "2026-09-29 12:00:00",
    "claimable": true,
    "isSelf": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40812`（转让已过期/不存在）

**幂等 / 并发 / 限流**：读接口。

---

#### API-C-042 领取转让

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-042 |
| 名称 | 领取转让 |
| 方法 + 路径 | `POST /api/transfers/{id}/claim` |
| 需求编号 | ME-012 |
| 业务规则 | `BR-MSG-011`（领取条件：已实名、非本人）、`BR-MSG-012`（**一票一码唯一归属，并发仅一人成功**）、`BR-MSG-013`（实名归属转移） |
| 鉴权 | 需登录 + 需实名 |
| 前置条件 | 转让单 `status = PENDING` 且未过期；领取人 ≠ 发起人；领取人已实名 |

**Path 参数**：`id`（转让单 ID，必填）

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `realnameId` | string | 是 | `1880011223344559002` | 领取人实名 ID（归属当前用户且 `VERIFIED`） | `BR-MSG-011` |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `transferId` | string | 转让单 ID |
| `status` | string | `CLAIMED` |
| `statusText` | string | `已领取` |
| `newTicketId` | string | **新生成的票券 ID**（归属领取人） |
| `newTicketNo` | string | 新票券码 |
| `ticketTypeName` | string | 票种名称 |
| `sessionName` | string | 场次名称 |
| `entryLimit` | int | 入场次数上限（继承原值） |
| `usedCount` | int | 已入场次数（继承原值） |
| `claimTime` | string | 领取时间 |
| `validUntil` | string | 票券有效期（`expire_time`） |

**请求示例**

```json
POST /api/transfers/1880011223344660001/claim
Authorization: Bearer <accessToken>

{ "realnameId": "1880011223344559002" }
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "transferId": "1880011223344660001",
    "status": "CLAIMED",
    "statusText": "已领取",
    "newTicketId": "1880011223344580003",
    "newTicketNo": "TK20260928000003",
    "ticketTypeName": "单日普通票",
    "sessionName": "11月15日",
    "entryLimit": 1,
    "usedCount": 0,
    "claimTime": "2026-09-28 12:05:00",
    "validUntil": "2026-11-15 18:00:00"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40110`、`40812`（未实名/领取自己/已过期）、`40813`（已被他人领取）

**幂等 / 并发**
- **并发**：分布式锁 `biz:lock:transfer:claim:{transferId}`，仅第一个请求成功，其余返回 `40813`。
- **事务**：原票券 `status → TRANSFERRED`（终态归档，二维码立即失效）；**新建**一张 `UNUSED` 票券（新 `ticket_no` / 新 HMAC 二维码）归属领取人；`realname_id` 改为领取人实名（`BR-MSG-013`）。全站同一时刻仅有 1 个有效码（`BR-MSG-012`）。
- **幂等**：同一领取人重复领取同一单返回已生成的 `newTicketId`。

---

### 5.12 L 组：通用

#### API-C-043 文件上传

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-043 |
| 名称 | 文件上传（报名 / 通行证材料） |
| 方法 + 路径 | `POST /api/files/upload` |
| 需求编号 | SIG-005 / ME-009 |
| 业务规则 | `BR-SIG-005`（附件规格：单文件 ≤ 10MB、格式 `jpg/jpeg/png/pdf`、数量 ≤ 5）**+ 文件魔数须与扩展名一致**（2026-10-12 补，防「改后缀绕过」） |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Content-Type**：`multipart/form-data`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `file` | file | 是 | `photo.jpg` | 文件二进制 | 大小 ≤ `upload.max_size_mb`（默认 10MB）；扩展名/魔数白名单 `jpg/jpeg/png/pdf` |
| `bizType` | string | 否 | `SIGNUP` | 业务类型：`SIGNUP`（报名材料）/ `PASS_APPLY`（通行证材料）/ `AVATAR`（头像）/ `MESSAGE`（留言图片） | 枚举内 |
| `materialType` | string | 否 | `PHOTO` | 材料类型（`bizType = SIGNUP` 时），取值同 `signup_material.material_type` | 枚举内 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `fileUrl` | string | 文件访问地址（object key / URL，落库用） |
| `fileName` | string | 原始文件名 |
| `fileSize` | long | 文件大小（字节） |
| `fileType` | string | `IMAGE` / `PDF` / `DOC` / `OTHER` |
| `contentType` | string | MIME 类型 |
| `sha256` | string | 文件 SHA-256（幂等去重键） |

**请求示例**

```
POST /api/files/upload
Authorization: Bearer <accessToken>
Content-Type: multipart/form-data; boundary=----WebKitFormBoundary

------WebKitFormBoundary
Content-Disposition: form-data; name="file"; filename="photo.jpg"
Content-Type: image/jpeg

<binary>
------WebKitFormBoundary
Content-Disposition: form-data; name="bizType"

SIGNUP
------WebKitFormBoundary--
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "fileUrl": "https://oss.manzhan.example.com/signup/2026/09/a1b2c3d4.jpg",
    "fileName": "photo.jpg",
    "fileSize": 204800,
    "fileType": "IMAGE",
    "contentType": "image/jpeg",
    "sha256": "9f8e7d6c5b4a39281706a1b2c3d4e5f6"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40002`、`40006`（上传失败）、`40712`（文件过大 / 格式不支持）

**幂等 / 并发 / 限流**
- **幂等**：按文件 `sha256` 去重，命中返回同一 `fileUrl`（不重复占用存储）。
- **限流**：30 次/小时/用户。
- **安全**：扩展名 + 魔数双校验；图片重编码去除 EXIF；存储外置 OSS/MinIO，下载走**签名 URL**（有效期 15 分钟，可配置）。

---

## 6. P1 / P2 接口清单（仅清单，不展开字段）

| 接口编号 | 方法 | 路径 | 用途 | 需求编号 | 优先级 |
|---|---|---|---|---|---|
| API-C-101 | GET | `/api/banners` | 首页全局宣传位轮播（按 `position` 查询；**2026-10-20 起仅 `HOME_TOP`**，V6） | TIC-001 | P1 |
| API-C-102 | GET | `/api/events/{id}/announcement` | 活动级公告（高频变更，与 `cms_config` 区分） | TIC-005 | P1 |
| API-C-103 | PUT | `/api/signup-records/{id}` | 报名退回后重新提交（`RETURNED → PENDING`，限 `signup.max_resubmit` 次） | SIG-007 | P1 |
| API-C-104 | POST | `/api/signup-records/{id}/checkin` | 现场自助签到（`checked_in=0` 且 `APPROVED`） | SIG-008 | P1 |
| API-C-105 | PUT | `/api/user/signup-remind` | 报名进度提醒设置（订阅消息授权状态记录） | SIG-003 | P1 |
| API-C-106 | GET | `/api/coupons` | 我的优惠券列表（`status=UNUSED/USED/EXPIRED` 筛选；响应含门槛 `minAmount` 与有效期 `validEndTime`） | ME-010 | P1 |
| API-C-107 | POST | `/api/redeem` | 兑换码兑换票券 / 权益（兑换幂等） | ME-011 | P1 |
| API-C-108 | POST | `/api/messages/{id}/report` | 留言举报（同一用户对同一留言仅一次） | TIC-013 | P1 |
| API-C-109 | GET | `/api/my/messages` | 我的留言列表 | TIC-013 | P1 |
| API-C-110 | POST | `/api/pass-applies/{id}/resubmit` | 通行证申请退回后重新提交 | ME-009 | P1 |
| API-C-111 | DELETE | `/api/transfers/{id}` | 取消转让（发起人主动取消，原票券回 `UNUSED`） | ME-012 | P1 |
| API-C-112 | GET | `/api/my/transfers` | 我发起 / 我领取的转让记录列表 | ME-012 | P1 |
| API-C-113 | GET | `/api/orders/{id}/pay-status` | 支付结果主动查询（回调丢失兜底，前端轮询） | TIC-010 | P1 |
| API-C-114 | GET | `/api/cms/config?group=xxx` | 客服配置 / 关注公众号配置（微信客服、电话、工作时间） | ME-014 / ME-015 | P1 |
| API-C-115 | GET | `/api/cms/agreement` | 用户协议 / 隐私政策（协议版本管理） | SYS-004 | P1 |
| API-C-116 | GET | `/api/dict/{dictCode}` | 通用字典项（前端下拉/标签文案统一来源） | SYS-004 | P1 |
| API-C-117 | POST | `/api/user/phone` | 绑定手机号（微信手机号快捷验证，密文存储） | SYS-002 | P2 |
| API-C-118 | POST | `/api/user/cancel` | 账号注销（合规预留，`user.status = CANCELLED`） | SYS-002 | P2 |
| API-C-119 | POST | `/api/subscribe/template` | 订阅消息模板 ID 下发与授权记录 | SIG-003 / SIG-007 | P2 |
| API-C-120 | GET | `/api/events/{id}/venue-map` | 场馆地图 / 导航（经纬度）；**2026-10-28 启用**（活动详情页「导航」按钮，仅 `wx.openLocation`，不内嵌 map 组件） | TIC-005 | P1 |
| API-C-121 | GET | `/api/volunteer/profile` | 我的志愿者档案（`exists=false` 为未建档空态，不自动建档；`level` 派生 NEW/SENIOR；`exclusiveQualified` 专属资格标识） | ME-VOL-01 | P1 |
| API-C-122 | GET | `/api/volunteer/pass-events` | 可申证活动列表（`signup_item.category=VOLUNTEER` ⊕ 活动与本人申证状态；`canApply` 服务端判定） | ME-VOL-01 | P1 |
| API-C-123 | POST | `/api/volunteer/pass-apply` | 提交志愿者通行证申证（`passType` 固定 `VOLUNTEER`；须有 ACTIVE 档案 `41303` / 未拉黑 `41302`；审核与到岗确认在管理端，BR-VOL-007） | ME-VOL-01 | P1 |
| API-C-124 | GET | `/api/volunteer/pass-applies` | 我的志愿者申证进度（等价 API-C-039 `passType=VOLUNTEER` 过滤视图） | ME-VOL-01 | P1 |
| API-C-125 | GET | `/api/dict?codes=a,b,c` | **批量**通用字典项（2026-10-13 新增）。返回 `{dictCode: [{value,label}]}`；未知编码返回空数组不报错 | SYS-004 | P1 |
| API-C-126 | GET | `/api/redeem/records` | 我的兑换记录（本人已使用的兑换码：批次名 / 券名 / 兑换时间，分页；2026-10-16 新增） | ME-011 | P1 |
| API-C-127 | GET | `/api/volunteer/attendance` | 我的出勤档案（有效出勤流水分页，`attended_at` 降序，`source` 区分自助签到 / 手工补签；与管理端 `API-VOL-A-02` 同源；2026-10-21 新增，替换档案页「按届申证」区块的数据源） | ME-VOL-01 | P1 |
> **2026-10-13 字典实装对 §4「鉴权」列的变更**：
>
> | 接口 | 原口径 | 现口径 | 理由 |
> |---|---|---|---|
> | `API-C-116 GET /api/dict/{dictCode}` | **需登录** | **免登录（白名单）** | 小程序首屏的首页 / 活动列表 / 活动详情都要按 `event_status` / `ticket_status` / `signup_item_status` 渲染文案；要求登录意味着**游客第一屏全是原始枚举值**（`ON_SALE` 而不是「已上架」）。与 `/api/cms/config`、`/api/banners` 放行同源：未登录用户同样需要看懂页面 |
> | `API-C-125 GET /api/dict?codes=` | — | **免登录（白名单）**，新增 | 同上；且「批量」是「字典全局可用」能落地的前提——首屏要同时渲染七八组，逐个调 116 就是七八次往返 |
>
> **安全前提**：字典是纯展示元数据（`label` / `sort` / 标签色），不含 `remark` / `isSystem`
> 等内部字段，也不含任何用户数据；且 `DictController` **只有 GET、没有写端点**
> （唯一写入口在管理端 `/api/admin/system/dicts`），故免登录不扩大任何数据面。
>
> **原口径的自我评估**：`DictController` 类注释曾写「不向匿名开放可避免被批量爬取用于
> 构造枚举攻击面」。该顾虑**不成立**——攻击者要构造枚举攻击面，需要的恰恰是**业务表里的
> 真实取值**，而那些值本来就在列表接口的响应里（订单列表会返回 `status: "PENDING_PAY"`）。
> 字典反而是这些取值的**文档**，挡掉它挡不住枚举本身。

> **V2 志愿者批次补登记（2026-10-13）**：`API-C-121~124` 为志愿者档案页（对标黑卡福利页形态）四端点；
> 同时 `API-C-038` 的 `passType` 白名单**由两值扩为三值**（+`VOLUNTEER`），
> `API-C-039` 新增可选 `passType` 查询参数。业务裁决见 `BUSINESS-RULES.md` §4.10 BR-VOL-001~007：
> 档案全局一人一档；有效出勤 = 报名 APPROVED + 签到（流水幂等）；满 3 次且无违规自动点亮专属资格；
> 资格不失效不降级、每届入场仍须逐届申证（运营人工审核含到岗确认）；
> 拉黑 = 档案整体 BLACKLISTED（禁报名志愿者、购票入场不受影响）。
> 错误码新增 `413xx` 号段（志愿者档案）：`41301` 档案不存在 / `41302` 已拉黑 / `41303` 无档案。

> **2026-10-21 出勤档案批次补登记**：新增 `API-C-127 GET /api/volunteer/attendance`（C 端出勤流水分页，
> 复用 `VolunteerAttendanceService#pageByUser`，与管理端档案详情 `API-VOL-A-02` 同一领域服务）。
> 同步变更：小程序 `pages/volunteer/profile` 下半区由「按届申证」改为「个人出勤档案」——
> 申证提交端点 `API-C-123` 保留不动，C 端申证入口另行安排。`API-C-121~124` 编号与口径不变。

> **2026-10-16 功能缺口收口批次补登记（优惠券抵扣 + 兑换记录）**：
> ① `API-C-013` 请求体新增可选 `couponGrantId`（优惠券抵扣启用，响应 `discountAmount` 不再恒 0），错误码新增
> `411xx` 号段（见 §3.10）；② 新增 `API-C-126 GET /api/redeem/records`；③ `API-C-106` 响应补充
> `minAmount` / `validEndTime`（券门槛与有效期展示）；④ 券使用与回滚规则见 `BUSINESS-RULES.md` §4.11
> BR-COUPON-001~007；⑤ 缺口范围、除外清单与批次计划见 `docs/archive/legacy/FEATURE-GAP-CLOSURE-ROADMAP.md`（施工路线图，已归档）。

> **明确排除（本期不提供接口）**：积分中心 / 积分账户 / 积分流水 / 积分抵扣（`PTS-001~004`，本期不做）；黑卡会员与等级权益（`ME-017`，本期不做）；实体票认证（`ME-016`，本期不做）；多主办方 / 租户相关接口（单体主办方自营）。

---

## 7. 鉴权与权限说明

### 7.1 JWT 结构

**Header**

```json
{ "alg": "HS256", "typ": "JWT" }
```

**Payload（Claims）**

| Claim | 类型 | 说明 |
|---|---|---|
| `sub` | string | 主体标识，= `userId`（字符串） |
| `userId` | string | 用户主键 `user.id` |
| `openid` | string | 微信小程序 openid |
| `typ` | string | `ACCESS` / `REFRESH` |
| `jti` | string | 令牌唯一 ID（用于黑名单 / 刷新轮换） |
| `iat` | long | 签发时间（秒） |
| `exp` | long | 过期时间（秒） |

> **签名密钥**：`jwt.c.secret`（C 端专用）；管理端使用 `jwt.admin.secret`，两者**必须不同**，令牌互不通用（`ARCHITECTURE.md` 第 4 章）。密钥走环境变量，不入库、不入 Git。

### 7.2 令牌有效期与刷新策略

| 项 | 约定 |
|---|---|
| accessToken | **2 小时**（`jwt.c.access-ttl-seconds = 7200`，可配置；**已裁决 2026-10-01**） |
| refreshToken | **30 天**（`jwt.c.refresh-ttl-seconds = 2592000`，可配置；**已裁决 2026-10-01**） |
| 刷新方式 | `POST /api/auth/refresh` 携带 refreshToken → 返回**新 accessToken + 新 refreshToken**（轮换） |
| 旧令牌处理 | 刷新后旧 refreshToken 立即失效（Redis `c:refresh:{jti}` 标记已用，TTL 同 refreshToken） |
| 会话失效 | 用户封禁 / 注销 → 清 Redis `c:session:{userId}`，accessToken 立即失效（**封禁即时生效**） |
| 前端策略 | 收到 `401` + `40001` → 自动静默刷新一次；刷新失败 → 清理本地令牌并引导重新登录 |

### 7.3 免登录白名单

见 2.2 节。原则：**浏览类只读接口免登录**（活动列表/详情/场次/票种/报名项目/留言列表/**场馆地图 `GET /api/events/{id}/venue-map`**/Banner/协议文案/字典）；**交易类、资产类、写操作全部需登录**；**购票、支付、申请退票、发起/领取转让、通行证申请需已实名**。

> **2026-10-28 补登**：`API-C-120` 此前漏放行（`SecurityConfig#PUBLIC_GET_PATHS` 无此项），
> 而小程序 `services/event.js#venueMap` 早已 `skipAuth` —— 表现为详情页「导航」按钮恒 401
> 并触发全局鉴权出口弹登录页。已补白名单：详情页（C-006）本身免登录，
> 它能到达的唯一入口就是详情页，却要登录才能看坐标，属同一屏内的自相矛盾。
> 安全前提：只读、只吐 `venue/address/longitude/latitude/located`（与 C-006 同源的公开展示列），
> 不含用户数据，且该路径下无任何写端点。

### 7.4 实名门槛矩阵（`BUSINESS-RULES.md` 8.1）

| 操作 | 未登录 | 已登录未实名 | 已实名 | 归属校验 |
|---|:--:|:--:|:--:|---|
| 浏览活动 / 票种 / 留言 | ✅ | ✅ | ✅ | — |
| 加入购物车 | ❌ | ✅ | ✅ | — |
| **创建订单** | ❌ | ❌（`40110` 引导实名） | ✅ | — |
| **发起支付** | ❌ | ❌ | ✅ | 仅本人订单 |
| 查看订单 / 票券 | ❌ | ✅ | ✅ | 仅本人 |
| **取消订单** | ❌ | ❌ | ✅ | 仅本人订单 |
| 报名提交 | ❌ | ✅ | ✅ | — |
| 报名记录查询 | ❌ | ✅ | ✅ | 仅本人 |
| **提交退票申请** | ❌ | ❌ | ✅ | 仅本人订单 |
| 实名管理 | ❌ | ✅ | ✅ | 仅本人 |
| 发布留言 | ❌ | ✅ | ✅ | — |
| **发起转让 / 领取转让** | ❌ | ❌ | ✅ | 仅本人凭证 / 非本人发起 |
| **通行证申请** | ❌ | ❌ | ✅ | — |

### 7.5 越权校验（资源归属）

| 资源 | 校验规则 | 失败返回 |
|---|---|---|
| 订单 | `order.user_id = 当前 userId` | `403` + `40216` |
| 票券 | `ticket.user_id = 当前 userId` | `403` + `40216` |
| 退款单 | `refund_apply.user_id = 当前 userId` | `403` + `40607` |
| 报名记录 | `signup_record.user_id = 当前 userId` | `403` + `40714` |
| 实名 | `realname.user_id = 当前 userId` | `403` + `40111` |
| 购物车项 | `cart_item.user_id = 当前 userId` | `403` + `41012` |
| 通行证 | `pass.user_id = 当前 userId` | `403` + `40906` |
| 通行证申请 | `pass_apply.user_id = 当前 userId` | `403` + `40906` |

> 实现约定：Controller 层注入 `userId`（`manzhan-domain` 只接收已解析的身份参数，**不直接读 `SecurityContextHolder`**，见 `ARCHITECTURE.md` 第 4 章）；所有查询 SQL 强制带 `user_id` 条件。

---

## 8. 附录

### 8.1 枚举值对照表（前后端共享）

> 存储形式一律 `VARCHAR` 字符串枚举名；`dict_data` 按此初始化，前端标签文案可由字典下发。**本表为 C 端契约使用口径**。

**订单 `order.status`**

| 值 | 中文名 | 前端 Tab | 说明 |
|---|---|---|---|
| `PENDING_PAY` | 待支付 | 待支付 | 已锁库存，等待支付 |
| `PAID` | 已支付 | 处理中 | 支付成功已出票 |
| `CLOSED` | 已关闭 | 已完成 | 超时 / 取消 / 运营关单，库存已释放 |
| `REFUND_APPLYING` | 退款处理中 | 售后 | 存在处理中的退款申请 |
| `REFUNDED` | 已退款 | 售后 | 全额退款完成 |
| `COMPLETED` | 已完成 | 已完成 | 票券全部核销或活动结束 |

**票券 `ticket.status`**

| 值 | 中文名 | 前端 Tab | 说明 |
|---|---|---|---|
| `UNUSED` | 待使用 | 待使用 | 仍可入场（`used_count < entry_limit`） |
| `USED` | 已使用 | 已使用 | 入场次数已用尽 |
| `EXPIRED` | 已失效 | 已失效 | **场次有效期届满的自然失效**（前端文案「已失效」） |
| `TRANSFERRING` | 转让中 | 转让中 | 存在进行中的转让 |
| `TRANSFERRED` | 已转让 | 已转让 | 已完成转让，归属接收人 |
| **`VOIDED`** | **已作废** | 已失效 | **被强制终止（退款作废 / 管理端人工作废），不可入场、不可转让**（团队最终口径；前端文案「已作废」；与 `EXPIRED` 同归「已失效」Tab 但文案区分，见下方冲突说明） |

**报名 `signup_record.status`**

| 值 | 中文名 | 前端 Tab |
|---|---|---|
| `PENDING` | 申请中 | 申请中 |
| `APPROVED` | 已通过 | 已通过 |
| `RETURNED` | 已退回 | 退回 |
| `REJECTED` | 未通过 | 未通过 |

**退款 `refund_apply.status`**

| 值 | 中文名 | 说明 |
|---|---|---|
| `APPLIED` | 待初审 | C 端提交后初始状态 |
| `FIRST_APPROVED` | 待复核 | 初审通过，等待财务复核 |
| `APPROVED` | 待退款 | 复核通过，等待执行退款 |
| `REFUNDING` | 退款中 | 已调用微信退款 API |
| `REFUNDED` | 已退款 | 退款成功（终态） |
| **`FAILED`** | **退款失败待人工** | 微信退款失败，等待人工重试；**可经人工重试回到 `REFUNDING`**，重试成功转 `REFUNDED`、判定不可退转 `REJECTED`；**对外展示文案为「退款处理中，请稍后关注」**（团队最终口径；见下方冲突说明） |
| `REJECTED` | 已驳回 | 初审/复核驳回或人工终止（终态） |

**通行证 `pass.type`（八值，口径以硬约束 #4 与 `BR-PASS-001` 为准；V2 由七值扩展 +`VOLUNTEER`）**

| 值 | 中文名 | 说明 |
|---|---|---|
| `COSER_FREE` | COSER 自由行凭证 | 身份类资格凭证；**走 C 端申请 + 资质审核**（`BR-PASS-003`） |
| `OFFICIAL_PHOTOGRAPHER` | 官方摄影师凭证 | 身份类资格凭证；**走 C 端申请 + 资质审核**（`BR-PASS-004`） |
| `VOLUNTEER` | 志愿者凭证（**V2 新增**，自 STAFF 拆分） | 身份类资格凭证；**走 C 端档案页逐届申证**（`API-C-123`，须有 ACTIVE 志愿者档案，`BR-VOL-006`）；免门票，凭实体通行证入场，电子证仅作人证一致性核验 |
| `STAFF` | 工作人员凭证（**V2 起不含志愿者**） | 身份类资格凭证；由主办方发放，不面向 C 端自助申请；免门票，凭实体通行证入场，电子证仅作人证一致性核验 |
| `EXHIBITOR` | 摊位摊主 / 参展商凭证 | 身份类资格凭证；由主办方发放，不面向 C 端自助申请；免门票，凭实体通行证入场，电子证仅作人证一致性核验 |
| `PARTNER` | 合作伙伴凭证 | 身份类资格凭证；由主办方发放，不面向 C 端自助申请；免门票，凭实体通行证入场，电子证仅作人证一致性核验 |
| `GUEST` | 嘉宾凭证 | 身份类资格凭证；由主办方发放，不面向 C 端自助申请；免门票，凭实体通行证入场，电子证仅作人证一致性核验 |
| `PRESS` | 媒体凭证 | 身份类资格凭证；由主办方发放，不面向 C 端自助申请；免门票，凭实体通行证入场，电子证仅作人证一致性核验 |

> **八类一致语义（`BR-PASS-001` / `BR-PASS-009` / `pass.exempt_ticket=true`）**：
> - **一律免门票**：八类持证人均免门票，凭**实体通行证**入场；**电子通行证不承担入场凭证职责**，只做「持证人即本人、且与实体证显示信息相符」的一致性核验。
> - **一律不可转让**：`pass.status` 无 `TRANSFERRING` / `TRANSFERRED`，转让接口仅接受 `ticket`（硬约束 #4）。
> - **核验不改状态**：核验只确认身份，`pass.status` 保持 `UNUSED`，可反复核验（`verifyCount` 累加）。
> - **获取路径二分**：`COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` / `VOLUNTEER` 三类走 C 端申请 + 管理端资质审核（落 `pass_apply`，`BR-VOL-006`）；`STAFF` / `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS` 五类由主办方直接发放，**不产生 `pass_apply` 记录**（`BR-PASS-005` / `BR-PASS-006`）。
> - **权威来源**：本节 1.1 硬约束 #4、`BUSINESS-RULES.md` §1 #4（`BR-PASS-001` / `BR-PASS-009`）、`ARCHITECTURE.md（数据模型篇）` §6 `pass.type` 八行枚举。数据库列 `pass.type VARCHAR(32)` / `pass_apply.pass_type VARCHAR(32)` 容量充足，**八值无需改列**（V2 仅对齐列注释与字典）。
> - **修订记录**：2026-10-01 本节原仅列 3 值（漏 `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS`），与上述权威来源不一致，按硬约束 #4 补齐为七值（见 `IMPLEMENTATION-GAP-AUDIT.md` §5.1）；2026-10-13 V2 志愿者批次由七值扩为八值（+`VOLUNTEER`，`STAFF` 文案收窄为「工作人员」）。

**通行证 `pass.status`（独立三值枚举，不复用 `ticket.status`）**：`UNUSED`（**有效**；⚠️ 不叫「待使用」——通行证是资格，不存在票券那种「用一次即消耗」的动作，核验不改状态，UNUSED 永远不会变「已使用」）/ `EXPIRED`（已失效）/ `VOIDED`（已作废）。**本期通行证不可转让**，无 `TRANSFERRING` / `TRANSFERRED`；**核验不改状态**，故无「已核验」态。C 端展示 **3 个 Tab**（全部 / 有效 / 已失效，其中 `EXPIRED` 与 `VOIDED` 同归「已失效」）。**`verifyCount` / `firstVerifyTime` / `lastVerifyTime` 仅服务管理端核销台；C 端刻意不展示核验痕迹**（2026-10-20 用户口径：资格没有「用几次」的概念，展示「被扫了几次」会引发「按次扣」误解）。

**活动 `event.status`**：`DRAFT` / `PENDING_REVIEW` / `ON_SALE` / `OFF_SHELF` / `FINISHED`（C 端仅可见 `ON_SALE`）。

**其他**

| 枚举组 | 取值 |
|---|---|
| `event.event_type` | `TICKET` / `SIGNUP` / `MIXED` |
| `ticket_type.ticket_category` | `NORMAL` / `VIP`（**仅二值**） |
| `ticket_type.status` | `DRAFT` / `ON_SALE` / `OFF_SHELF` / `SOLD_OUT` |
| `ticket_type.session_bind_type` | `EVENT_WIDE` / `SINGLE_SESSION` |
| `ticket_type.limit_scope` | `PER_EVENT` / `PER_SESSION` / `PER_TICKET_TYPE` |
| `ticket.source` | `PURCHASE` / `GIFT` / `TRANSFER` / `REDEEM` / `COMPENSATE` |
| `ticket.void_reason` | `REFUND`（退款作废）/ `ADMIN_VOID`（管理端作废） |
| `realname.id_type` | `ID_CARD`（本期唯一开放）/ `PASSPORT` / `HK_MACAO_PASS` / `TAIWAN_PASS` / `FOREIGNER_PERM` / `OTHER` |
| `realname.verify_status` | `UNVERIFIED` / `VERIFIED` / `FAILED` |
| `cart_item.status` | `VALID` / `INVALID` |
| `order.pay_type` | `WXPAY` |
| `order.source` | `MINIAPP` |
| `refund_apply.reason_type` | `CHANGE_PLAN` / `BUY_MISTAKE` / `EVENT_CHANGE` / `DUPLICATE` / `OTHER` |
| `signup_item.status` | `DRAFT` / `NOT_STARTED` / `SIGNING` / `CLOSED` / `FINISHED` |
| `signup_material.material_type` | `ID_CARD` / `PHOTO` / `WORK_PROOF` / `PORTFOLIO` / `OTHER` |
| `signup_material.file_type` | `IMAGE` / `PDF` / `DOC` / `OTHER` |
| `signup_record.checkin_type` | `SELF` / `ADMIN` |
| `message.intercept_type` | `NONE` / `REJECT` / `REVIEW` / `REPLACE` |
| `message.status` | `PENDING` / `VISIBLE` / `HIDDEN` / `DELETED` |
| `pass_apply.audit_status` | `PENDING` / `APPROVED` / `RETURNED` / `REJECTED` |
| `transfer_record.status` | `PENDING` / `CLAIMED` / `CANCELLED` / `EXPIRED` |
| `banner.position` | `HOME_TOP`（**2026-10-20 起仅此一值**，V6） |
| `banner.jump_type` | `EVENT` / `URL` / `PAGE` / `NONE` |
| `common.enable_status` | `ENABLED` / `DISABLED` |

> **⚠ 枚举口径与上游文档的差异（已按团队最终裁决执行，需回填上游文档）**
> 1. **`ticket.status = VOIDED`（已裁决）**：采用 **6 值**（`UNUSED` / `USED` / `EXPIRED` / `TRANSFERRING` / `TRANSFERRED` / `VOIDED`）。与 `ARCHITECTURE.md（数据模型篇）` 5.4.1 / `BUSINESS-RULES.md` C-1·D-16 的「5 值、作废映射为 `EXPIRED` + `void_reason`」不一致，**需回填上述文档**。
>    - 语义区分：`EXPIRED` = 场次有效期届满的**自然失效**；`VOIDED` = **被强制终止**（退款作废 / 管理端人工作废）。
>    - `voidReason` 取值仅 `REFUND` / `ADMIN_VOID`，**不是状态值**；仅 `status = VOIDED` 时非空。
>    - C 端「已失效」Tab 同时包含 `EXPIRED` 与 `VOIDED`，前端文案分别为「已失效」/「已作废」。
> 2. **`refund_apply.status = FAILED`（已裁决）**：采用 **7 值**（`APPLIED` / `FIRST_APPROVED` / `APPROVED` / `REFUNDING` / `REFUNDED` / `FAILED` / `REJECTED`）。与 `BUSINESS-RULES.md` D-03·C-2「退款失败不是独立状态，停留 `REFUNDING`」不一致，**需回填 `BUSINESS-RULES.md`**。
>    - `FAILED` = 退款失败**待人工**，可经人工重试回到 `REFUNDING`；对外展示文案统一为「退款处理中，请稍后关注」，不向用户暴露「失败」字样。
> 3. **通行证不可转让（已裁决）**：按团队硬约束 #4 执行，无通行证转让接口。与 `ARCHITECTURE.md（数据模型篇）` U7（已关闭）及 `BUSINESS-RULES.md` `BR-PASS-010`「仅 `COSER_FREE` 允许转让」不一致，**需回填上述文档**（`pass.status` 中 `TRANSFERRING`/`TRANSFERRED` 本期 C 端不展示、不产生）。

---

### 8.2 票券二维码生成与校验方案

**设计目标**：防伪造、防重放、防截图冒用、支持补发失效旧码、支持弱网手工输码兜底。

#### 8.2.1 二维码 payload

`qrToken` 为 **Base64Url(JSON) + "." + HMAC-SHA256 签名**（三段式），内容如下：

```json
{
  "v": 1,
  "t": "TK20261115000001",
  "k": "TICKET",
  "e": 1794746400
}
```

| 字段 | 含义 |
|---|---|
| `v` | `qr_version`（二维码版本号；补发 +1，旧码校验失败） |
| `t` | `ticket_no`（票券码，全局唯一，核销点查键） |
| `k` | 凭证类型，`TICKET`（票券）/ `PASS`（通行证），核销端据此路由 `verifyTicket()` / `verifyPass()` |
| `e` | 过期时间戳（秒）= `ticket.expire_time`，前端据此展示与提前提示 |

**签名算法**

```
signContent = "{v}.{t}.{k}.{e}"
signature   = Base64Url( HMAC-SHA256(signContent, qr.sign.secret) )
qrToken     = Base64Url( signContent ) + "." + signature
```

| 项 | 约定 |
|---|---|
| 密钥 | `qr.sign.secret`（独立于 JWT 密钥），走环境变量，不入库不入 Git |
| 算法 | HMAC-SHA256，签名比对使用**常量时间比较**（防时序攻击） |
| 长度 | `qr_token` ≤ 128 字符（`ARCHITECTURE.md（数据模型篇）` 5.4.1） |

#### 8.2.2 生成时机

| 时机 | 动作 |
|---|---|
| 支付成功出票 | 生成 `ticket_no` + `qr_token`（`v = 1`） |
| 票券补发（管理端 ADM-F03） | `qr_version + 1`，重新生成 `qr_token`，**旧码立即失效** |
| 转让领取成功 | 原票券置 `TRANSFERRED`（旧码失效）；**新建**票券生成新 `qr_token`（`BR-MSG-012`） |

#### 8.2.3 校验流程（管理端核销端调用）

```
1. 解析 qrToken → 验签（失败 → 40510「票券码无效」）
2. 按 t 查 ticket（不存在 → 40511）
3. 比对 v == ticket.qr_version（不等 → 40510，旧码已失效）
4. 校验 ticket.status：
   - USED   → 40501「该票券已于 {时间} 核销」
   - EXPIRED → 40502「该票券已失效（有效期至 {time}），无法核销」
   - VOIDED  → 40502 / 40504「该票券已作废，无法核销」/「该票券已退款作废，无法核销」（按 `void_reason` 区分：`ADMIN_VOID` → 「已被作废」；`REFUND` → 「已退款作废」）
   - TRANSFERRING → 40503「该票券正在转让中，暂不可核销」
   - TRANSFERRED  → 40505「该票券已转让，请核销受让人的新票券」
5. 校验场次日期匹配（BR-VER 校验项 6 → 40513）
6. 校验未过有效期（BR-VER 校验项 7 → 40514）
7. 校验不在退款流程中的票券（40512）
8. 加分布式锁 biz:lock:ticket:verify:{ticketId}（Redisson，等待 ≤ 2s）
   └ 获取失败 → 40517「该票券正在核销中，请稍后重试」
9. 更新 used_count / status（乐观锁 version）；写 verify_record（entry_seq）
```

**防重放**：核销状态机（`UNUSED → USED`）+ 分布式锁 + `version` 乐观锁 + 唯一键 `uk_verify_ticket_seq` 四重保障，同一票券同一入场序号仅允许一条成功记录（`ARCHITECTURE.md（数据模型篇）` 8.3 C6）。

**防截图冒用**：二维码仅为凭证载体，**核销时必须核对票券实名与入场人是否一致**（核销端展示持票人姓名脱敏供人工比对，`BUSINESS-RULES.md` 7.11 第 4 条）。

**弱网 / 手工输码兜底**：核销端扫码失败时支持手工输入 `ticket_no`（`verify_method = MANUAL`，显著标记，报表可筛选）；**不做离线核销**（硬约束 #11）。

---

### 8.3 敏感数据脱敏展示规则

| 数据 | 存储 | C 端展示（接口返回） | 规则 |
|---|---|---|---|
| 姓名 | `real_name_cipher`（AES-GCM）+ `real_name_mask` | `realNameMask` | 保留首字，其余 `*`（`张*` / `张*三`） |
| 证件号 | `id_card_cipher`（AES-GCM）+ `id_card_hash`（HMAC-SHA256）+ `id_card_mask` | `idCardMask` | 保留前 3 + 后 4，中间 `*`（`110***********123X`） |
| 手机号 | `phone_cipher` + `phone_hash` + `phone_mask` | `phoneMask` / `contactPhoneMask` | `138****8888` |
| 持票人 | 快照 `ticket.realname_mask` / `pass.realname_mask` | `realnameMask` | 同姓名规则 |

**硬性规定**
1. C 端接口**任何情况下不返回** `*_cipher`、`*_hash`、明文姓名与证件号；列表与详情**只返回 `*_mask`**（`BR-RN-009`）。
2. 明文**仅在请求体传输**（如 `API-C-029` 新增实名），服务端落库前即加密，**不落明文、不写日志**。
3. 日志脱敏：接口出入参日志对 `realName` / `idCardNo` / `phone` / `*_cipher` 字段统一打码。
4. 加密密钥走环境变量 / KMS，不入库、不入 Git（`ARCHITECTURE.md` 第 9 章）。

---

### 8.4 微信侧依赖说明

| 能力 | 调用时机 | 调用方 | 说明 |
|---|---|---|---|
| **code2session** | `POST /api/auth/wx-login` | `manzhan-api-c` | 用 `code` 换 `openid` / `unionid`；失败返回 `40011` |
| **统一下单（JSAPI）** | `POST /api/orders/{id}/pay` | `manzhan-api-c` | 生成 `prepay_id`，返回小程序 `wx.requestPayment` 参数；`out_trade_no = order_no` |
| **支付回调通知** | 微信推送至 `POST /api/pay/notify` | 微信 → `manzhan-api-c` | APIv3 验签；以 `transaction_id` 幂等；出票 |
| **订单查询（主动查单）** | 定时任务 `order-pay-query`（每 2 分钟，`manzhan-api-c`） | `manzhan-api-c` | 对接近超时的 `PENDING_PAY` 订单主动查单，兜底回调丢失（`BR-PAY-006`） |
| **微信退款** | 管理端审批通过后（`APPROVED → REFUNDING`） | `manzhan-api-admin`（`RefundService`） | **C 端不直接调用**；C 端仅提交申请（`BR-REF-001`）。`out_refund_no = refund_no` |
| **退款结果查询 / 重试** | 定时任务 `refund-retry` / `refund-query`（`manzhan-api-admin`） | `manzhan-api-admin` | 失败重试 ≤ 3 次（间隔 5/15/60 分钟） |
| **订阅消息推送** | 支付成功、报名审核结果、退款进度（定时任务 `signup-notify`，每 5 分钟，`manzhan-api-c`） | `manzhan-api-c` | 以 `signup_record.id + 消息类型` 幂等；推送后置 `notify_status = SENT` |
| **支付对账** | 定时任务 `pay-reconcile`（每日 03:00，`manzhan-api-admin`） | `manzhan-api-admin` | 拉取微信对账单与 `payment_record` 比对，输出差异单 |

> **前端注意**：小程序端需在 `app.json` 配置 `request` 合法域名（`https://api.manzhan.example.com`）、微信支付商户号绑定、订阅消息模板 ID（P2 `API-C-119` 下发）。

---

## 9. 待确认事项汇总

| # | 事项 | 影响接口 | 状态与取值 / 权威来源 |
|---|---|---|---|
| Q1 | ~~`ticket.status` 是否含 `VOIDED`~~ **已裁决：含，共 6 值** | `API-C-020` / `API-C-022` / 8.1 枚举 | 已按 6 值实现；待回填 `ARCHITECTURE.md（数据模型篇）` / `BUSINESS-RULES.md`（`voidReason` 仅 `REFUND`/`ADMIN_VOID`，非状态值） |
| Q2 | ~~`refund_apply.status` 是否含 `FAILED`~~ **已裁决：含，共 7 值** | `API-C-034` / `API-C-035` / 8.1 枚举 | 已按 7 值实现；对外文案统一「退款处理中」；待回填 `BUSINESS-RULES.md` D-03 |
| Q3 | ~~通行证是否可转让~~ **已裁决：不可转让** | 5.10 / 5.11 / 8.1 | 已按不可转让实现；待回填 `BR-PASS-010` / `ARCHITECTURE.md（数据模型篇）` U7 |
| Q4 | ~~refreshToken 有效期~~ **已裁决** | `API-C-002` / 全局 / 7.2 | **`jwt.c.refresh-ttl-seconds = 2592000`（30 天，可配置）**。权威来源：`BUSINESS-RULES.md` §10.1 第 **41** 项「已裁决（2026-10-01）」；代码已冻结于 `manzhan-api-c/src/main/resources/application.yml:51`（`refresh-ttl-seconds: 2592000`），`CJwtProperties` 默认值一致 |
| Q5 | ~~accessToken 有效期~~ **已裁决** | 全局 / 7.2 | **`jwt.c.access-ttl-seconds = 7200`（2 小时，可配置）**。权威来源：`BUSINESS-RULES.md` §10.1 第 **40** 项「已裁决（2026-10-01）」；代码已冻结于 `application.yml:50`（`access-ttl-seconds: 7200`）。刷新为**轮换制**：旧 refreshToken 立即失效（Redis `c:refresh:{jti}` 标记已用，TTL 同 refreshToken） |
| Q6 | ~~单用户实名数量上限 `realname.max_count`~~ **已裁决** | `API-C-029` | **5 条（可配置）**。权威来源：`BUSINESS-RULES.md` §10.1 第 **27** 项「已裁决（2026-09-29）」、`BR-RN-005`；超限文案「实名信息最多添加 {n} 条」 |
| Q7 | ~~退票截止时间 `refund.deadline_hours`~~ **已裁决** | `API-C-033` | **24 小时**。判定式：`now <= session.start_time - refund_deadline_hours`（`BR-REF-005`）。权威来源：`BUSINESS-RULES.md` §10.1 第 **9** 项「已裁决（2026-09-29）」、`BR-REF-002` 条件③ |
| Q8 | ~~报名退回重提次数 `signup.max_resubmit`~~ **已裁决** | `API-C-103`（P1） | **3 次（可配置）**。判定式：`return_count < signup_max_resubmit`，每次重提 `return_count += 1`；超限拒绝并提示「已超过重新提交次数上限（{n} 次），请联系主办方」。权威来源：`BUSINESS-RULES.md` §10.1 第 **19** 项「已裁决（2026-09-29）」、**D-09**、`BR-SIG-008` |
| Q9 | ~~转让有效期 / 次数 `transfer.expire_hours` / `transfer.max_times`~~ **已裁决** | `API-C-040` | **24 小时 / 1 次（均可配置）**。有效期判定：`now > created_at + transfer_expire_hours` → `transfer_record.status = EXPIRED`、原票券回 `UNUSED`（`transfer-expire` 定时任务，每 10 分钟）；次数判定：`ticket.transfer_count < transfer_max_times`（一票一转让）。权威来源：`BUSINESS-RULES.md` §10.1 第 **21**（`transfer.expire_hours`）、第 **22**（`transfer.max_times`）两项，均「已裁决（2026-09-29）」；`BR-MSG-010` 条件⑦⑧、`BR-MSG-011` 条件④ |
| Q10 | ~~留言敏感词命中策略 `message.intercept_action`~~ **已裁决** | `API-C-032` | **`REJECT`**（命中即拒绝，返回 `40801`）。可选值 `REJECT` / `REVIEW` / `REPLACE`，**取值已与 `message.intercept_type` 列对齐**（原列值 `INTERCEPT` / `PENDING` 已统一为 `REJECT` / `REVIEW`），无需映射。权威来源：`BUSINESS-RULES.md` §10.1 第 **24** 项「已裁决（2026-09-29）」、`BR-MSG-001` |
| Q11 | ~~消息/文件上传规格 `upload.max_size_mb` / `max_count`~~ **已裁决** | `API-C-043` | **10MB / 5 个（均可配置）**；格式白名单 `jpg` / `jpeg` / `png` / `pdf`。权威来源：`BUSINESS-RULES.md` §10.1 第 **34** 项「已裁决（2026-09-29）」、`BR-SIG-005` |
| Q12 | ~~单笔订单上限 `order.max_items` / 每证限购 `limit_per_idcard`~~ **已裁决** | `API-C-013` | 已定：单笔订单上限 **6 张**、每证限购 **1 张**（一证一票）；另 `limit_per_order` 默认 **6 张**（可配置）。限购按「票种类别 × 场次」维度累计（依 `ticket.ticket_category`，非 `ticket_type_id`），数据库唯一约束 `uk_ticket_identity` 兜底；`limit_scope` 默认 `PER_TICKET_TYPE`。权威来源：`BUSINESS-RULES.md` §10.1 第 **1**（`pay_timeout_minutes`）/ **2**（`order.max_items`）/ **3**（`limit_per_idcard`）/ **4**（`limit_per_order`）/ **5**（`limit_scope`）项、`BR-BUY-002`、`BR-RN-008`、**D-01** / **D-02** |
| Q13 | 支付超时 `order.pay_timeout_minutes` | `API-C-013` / `API-C-018` | **15 分钟（可配置）**。双重语义：①订单支付超时关闭；②**下单锁库存时长**（`sold_stock += n` 且 Redis `available -= n` 的锁定窗口，`BR-STK-003`）。权威来源：`BUSINESS-RULES.md` §10.1 第 **1** 项（取值源自 PRD 非功能需求，状态列标注为「建议默认」；其与 `BR-STK-003`「默认 15 分钟」一致，**取值已冻结，实现按 15 分钟落地**）、`BR-STK-003` |
| Q14 | 场馆地图导航是否启用（经纬度） | `API-C-120`（P1） | **已裁决 2026-10-28：启用**。落地口径：C 端「只做文字入口 + `wx.openLocation`」，**不内嵌 `<map>` 组件**（避开原生组件层级与深色页配色问题）；`located=false`（运营只填了文字地址）时静默隐藏导航按钮，不降级、不报错。后端已实现（`EventBrowseController#venueMap`），并已加入 `SecurityConfig#PUBLIC_GET_PATHS` 免登录白名单（此前漏放行 → 前端 `skipAuth` 恒 401） |
| Q15 | ~~领取转让是否占用领取人限购额度~~ **已裁决** | `API-C-042` | **占用**（防借道突破限购）。与 `ticket.dedup_key` 生成列口径天然一致 —— `TRANSFERRED` 计入占用态，仅 `EXPIRED` / `VOIDED` 置 `NULL` 释放额度。权威来源：`BUSINESS-RULES.md` §10.1 第 **23** 项「已裁决（2026-09-29）」、**D-11**、`BR-MSG-011` 条件⑤；额度释放总规则见 `BR-RN-007`（`PENDING_PAY` / `CLOSED` 不占用，`PAID` / `COMPLETED` 占用，退款成功释放，`EXPIRED` 不释放） |

> **2026-10-01 回填说明（Q4~Q15）**：Q4~Q13、Q15 原均标「建议 …」，但取值早已在 `BUSINESS-RULES.md §10.1` 冻结并在代码/规则中落地，现统一改为「已裁决」并标注权威来源条目号，**闭环 C 端增量建设的 H-3**。**Q14 已于 2026-10-28 裁决启用**（口径见上表），第 9 章至此全部闭环。复核依据：2026-10-12 实测审计（`ROADMAP-AND-STATUS.md §四`）。

---

> **文档结束**。本契约为 C 端前后端并行开发的接口基线；字段命名以 `ARCHITECTURE.md（数据模型篇）` 为准，规则编号以 `BUSINESS-RULES.md` 为准。任何字段级偏离需评审后修订本文件。
>
> **2026-10-01 收口状态**：第 9 章 Q1~Q13、Q15 **已全部裁决并回填取值与权威来源**；**Q14（场馆地图导航）已于 2026-10-28 裁决启用**（P1，`API-C-120` 免登录放行），第 9 章全部闭环。8.1 节 `pass.type` 已按硬约束 #4 补齐为**七值**。本次收口共闭环 8 项文档一致性冲突（`pass.type` 三值、token TTL 未回填、Q6~Q15 未回填、枚举与上游不一致等），详见 `IMPLEMENTATION-GAP-AUDIT.md` §5.1 / §5.3 / §5.4。





