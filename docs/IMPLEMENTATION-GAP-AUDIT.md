# 实现缺口审计报告（文档 ↔ 代码）

> 版本 v1.0 ｜ 日期 2026-10-01 ｜ 审计人：架构师
> 性质：**实测审计**（全部结论由脚本扫描 / 直连数据库得出，附可复现命令）
> 上游基线：[`KICKOFF-ASSESSMENT.md`](KICKOFF-ASSESSMENT.md)（2026-09-30，部分结论已过期，见 §5.7）
> 复核脚本：`docs/_audit_scan.py`（接口扫描）、`docs/_audit_schema.py`（三方 schema 比对）

---

## 1. 结论摘要

C 端（小程序后端）**尚未开工任何接口层**：契约 43 条接口在 `manzhan-api-c` 中**零 mapping、零 Controller、零 DTO**，实测确认为整批缺失而非部分实现。T01 地基已完整落地（鉴权四件套、Redis `c:` 前缀、8 个 C 端错误码枚举、`jwt.c` 冻结值、微信 Provider 桩接口、FileStorage 抽象），T02～T05 全部未开工。

管理端完善度由评估时的「139 mapping / 11 项缺口」变为 **140 mapping / 12 项缺口**——原 11 项**一项未减**，且新发现 1 项 P0 缺口（`API-SIG-08`）。定时任务实现数仍为 **0**（业务规则定义 14 个）。

最需警惕的不是缺口数量，而是**四处文档口径冲突**：`pass.type` 七值被契约 §8.1 写成三值；管理端契约 §4 清单漏登记 `API-AUTH-08`（导致沿用已久的「143」口径实际应为 144）；`DATA-MODEL.md` 只登记 33 张表而实际 40 张；C 端 token 有效期代码已冻结但契约 §9 仍标「待确认」。这四处都会让实现方按文档写出与数据库/上游规则不符的代码。

### 关键数字

| 项 | 数值 | 说明 |
|---|---:|---|
| C 端契约接口（P0，§4） | **43** | 另有 §6 的 P1/P2 清单 20 条（101~120），本批不计 |
| C 端已实现 | **0** | `manzhan-api-c` 扫描到 mapping 数 = **0** |
| C 端骨架 / 部分 | **0** | 无 controller/dto/service 包 |
| C 端缺失 | **43** | 100% |
| 管理端契约条目 | **143** | §4 清单 138 + §9.1 补充 5；**另有 §5 的 `API-AUTH-08` 未计入，实际 144**（见 §5.2） |
| 管理端 Controller mapping | **140** | 20 个 Controller；无骨架，全部方法体完整 |
| 管理端已实现 / 骨架 / 缺失 | **131 / 0 / 12** | 131 + 12 = 143 |
| 管理端新发现缺口 | **1**（`API-SIG-08`，P0） | KICKOFF 未列 |
| 源码有实现但 §4 清单未登记 | **2** | `API-AUTH-08`、`/common/download/{month}/{name}` |
| `@Scheduled` 实方法数 | **0** | 全项目；业务规则定义 **14** 个（api-c 8 / admin 6） |
| 实际 DB 表数 | **40** | ≡ `schema.sql` 40（**零差异**）；`DATA-MODEL.md` 仅登记 **33** |
| 文档一致性冲突 | **8** 项 | 见第 5 章 |

> 环境限制（**非代码缺陷**）：本机离线 Maven 仓库缺 `enforcer` / `surefire` / `jar-plugin`，`mvn install|package|test` 不可执行，仅 `mvn compile` 可用。本报告不依赖构建，全部结论来自源码与数据库实测。

---

## 2. C 端 43 接口实现状态总表

**扫描口径**：解析 `docs/API-CONTRACT-MINIAPP.md` §4 接口清单总览（第 344~425 行）的 43 条 P0 条目，与 `manzhan-api-c/src/main/java` 下全部 `@*Mapping`（类级 `@RequestMapping` 前缀 + 方法级 `@*Mapping`，已排除注释与类级重复计数）做路径 + 方法比对。

**实测结果**：`manzhan-api-c` 共 **17 个 java 文件**，全部位于 `config/`（7）、`security/`（8）、`error/`（1）、启动类（1）；**不存在 `controller`、`dto`、`service` 包**，mapping 计数 **0**。

| 编号 | 方法 | 路径 | 用途 | 状态 | 证据 |
|---|---|---|---|---|---|
| API-C-001 | POST | `/api/auth/wx-login` | 微信 code 换登录态（JWT） | **缺失** | 无 mapping |
| API-C-002 | POST | `/api/auth/refresh` | 刷新令牌 | **缺失** | 无 mapping |
| API-C-003 | GET | `/api/user/profile` | 获取当前用户资料 | **缺失** | 无 mapping |
| API-C-004 | PUT | `/api/user/profile` | 更新昵称 / 头像 | **缺失** | 无 mapping |
| API-C-005 | GET | `/api/events` | 活动列表（分页） | **缺失** | 无 mapping |
| API-C-006 | GET | `/api/events/{id}` | 活动详情（含规则富文本） | **缺失** | 无 mapping |
| API-C-007 | GET | `/api/events/{id}/sessions` | 场次列表（按天购票） | **缺失** | 无 mapping |
| API-C-008 | GET | `/api/events/{id}/ticket-types` | 票种列表（价格区间 / 可售状态） | **缺失** | 无 mapping |
| API-C-009 | POST | `/api/cart/items` | 加入购物车 | **缺失** | 无 mapping |
| API-C-010 | GET | `/api/cart` | 购物车列表（含失效项） | **缺失** | 无 mapping |
| API-C-011 | PUT | `/api/cart/items/{id}` | 修改数量 / 勾选状态 | **缺失** | 无 mapping |
| API-C-012 | DELETE | `/api/cart/items/{id}` | 删除购物车项 | **缺失** | 无 mapping |
| API-C-013 | POST | `/api/orders` | 创建订单（库存预占 + 实名校验） | **缺失** | 无 mapping |
| API-C-014 | GET | `/api/orders` | 订单列表（按状态筛选） | **缺失** | 无 mapping |
| API-C-015 | GET | `/api/orders/summary` | 订单状态统计（Tab 角标） | **缺失** | 无 mapping |
| API-C-016 | GET | `/api/orders/{id}` | 订单详情 | **缺失** | 无 mapping |
| API-C-017 | POST | `/api/orders/{id}/cancel` | 取消订单并释放库存 | **缺失** | 无 mapping |
| API-C-018 | POST | `/api/orders/{id}/pay` | 发起支付（返回微信支付参数） | **缺失** | 无 mapping |
| API-C-019 | POST | `/api/pay/notify` | 微信支付回调通知（幂等） | **缺失** | 无 mapping |
| API-C-020 | GET | `/api/tickets` | 票券列表（按状态筛选） | **缺失** | 无 mapping |
| API-C-021 | GET | `/api/tickets/summary` | 票券状态统计（Tab 角标） | **缺失** | 无 mapping |
| API-C-022 | GET | `/api/tickets/{id}` | 票券详情（含核销二维码） | **缺失** | 无 mapping |
| API-C-023 | GET | `/api/events/{id}/signup-items` | 报名项目列表 | **缺失** | 无 mapping |
| API-C-024 | POST | `/api/signup-records` | 提交报名（含材料上传） | **缺失** | 无 mapping |
| API-C-025 | GET | `/api/signup-records` | 我的报名记录（状态筛选） | **缺失** | 无 mapping |
| API-C-026 | GET | `/api/signup-records/summary` | 报名状态统计（Tab 角标） | **缺失** | 无 mapping |
| API-C-027 | GET | `/api/signup-records/{id}` | 报名详情与审核意见 | **缺失** | 无 mapping |
| API-C-028 | GET | `/api/realname` | 实名列表（脱敏） | **缺失** | 无 mapping |
| API-C-029 | POST | `/api/realname` | 新增实名 | **缺失** | 无 mapping |
| API-C-030 | DELETE | `/api/realname/{id}` | 删除实名 | **缺失** | 无 mapping |
| API-C-031 | GET | `/api/events/{id}/messages` | 留言列表（分页） | **缺失** | 无 mapping |
| API-C-032 | POST | `/api/events/{id}/messages` | 发布留言（敏感词拦截） | **缺失** | 无 mapping |
| API-C-033 | POST | `/api/orders/{id}/refund` | 提交退票申请（仅 INSERT） | **缺失** | 无 mapping |
| API-C-034 | GET | `/api/refunds` | 退款进度列表 | **缺失** | 无 mapping |
| API-C-035 | GET | `/api/refunds/{id}` | 退款进度详情 | **缺失** | 无 mapping |
| API-C-036 | GET | `/api/passes` | 我的通行证列表 | **缺失** | 无 mapping |
| API-C-037 | GET | `/api/passes/{id}` | 通行证详情（含核验二维码） | **缺失** | 无 mapping |
| API-C-038 | POST | `/api/pass-applies` | 通行证申请提交 | **缺失** | 无 mapping |
| API-C-039 | GET | `/api/pass-applies` | 我的通行证申请列表 | **缺失** | 无 mapping |
| API-C-040 | POST | `/api/transfers` | 发起票券转让 | **缺失** | 无 mapping |
| API-C-041 | GET | `/api/transfers/{id}` | 转让详情（领取页） | **缺失** | 无 mapping |
| API-C-042 | POST | `/api/transfers/{id}/claim` | 领取转让 | **缺失** | 无 mapping |
| API-C-043 | POST | `/api/files/upload` | 文件上传（报名/通行证材料） | **缺失** | 无 mapping |

**汇总**：已实现 0 ｜ 骨架/部分 0 ｜ 缺失 **43**

> 另有 §6 的 P1/P2 清单 `API-C-101`~`API-C-120` 共 **20 条**，同样**全部缺失**（本批 T03 范围内含 P0 的 43 条，P1/P2 不在本期交付口径内，此处仅登记状态）。

### 2.1 T01 地基落地核验（已确认完成）

| Part G / T01 约定 | 实测证据 | 结论 |
|---|---|---|
| api-c 补 `spring-boot-starter-security` | `manzhan-api-c/pom.xml:53` | ✅ |
| 鉴权四件套 `CUserPrincipal` / `CJwtTokenProvider` / `CJwtAuthFilter` / `CSecurityUtils` | `manzhan-api-c/.../security/` 4 个文件齐备 | ✅ |
| `CSessionStore` / `CRefreshTokenStore` | 同上，2 个文件 | ✅ |
| `IdempotencySupport` / `RateLimitSupport` | 同上，2 个文件 | ✅ |
| Redis `c:` 前缀常量 | `manzhan-common/.../constant/RedisPrefix.java:51~72`（`C_SESSION` / `C_REFRESH` / `C_IDEM` / `C_LIMIT` / `C_CACHE*` / `C_PAY_PREPAY`） | ✅ |
| `FileStorage` / `LocalFileStorage` / `StorageProperties` | `manzhan-common/.../storage/` 3 个文件 | ✅ |
| domain 微信接口 + DTO | `manzhan-domain/.../integration/wx/`：`WxAuthProvider` / `WxPayProvider` / `WxPrepay` / `WxSession` | ✅ |
| 8 个 C 端错误码枚举 | domain 7 个 `C*ErrorCode`（event/message/order/refund/signup/ticket/user）+ `CExtraErrorCode` | ✅ |
| `jwt.c` 冻结值 | `application.yml:41-51`（`jwt.c.*` 段）`access-ttl-seconds: 7200`（:50）/ `refresh-ttl-seconds: 2592000`（:51）；`CJwtProperties` 默认值一致 | ✅ |
| Long → String 序列化 | `JacksonConfig.java:68-71` 注册 `ToStringSerializer`（仅包装类型 `Long` + `BigInteger`，基本类型 `long` 保持数字） | ✅ |
| 启动硬阻塞（三段式排除） | `MiniAppApplication.java` `@ComponentScan` excludeFilters（admin 包正则 + `UserAdminService` + `MessageReportService`） | ✅ |

---

## 3. 管理端契约缺口清单

**扫描口径**：契约路径省略 `/api/admin` 前缀（`API-CONTRACT-ADMIN.md:58`），比对时统一补齐。类级 `@RequestMapping` 与无参方法级 `@*Mapping`（挂在类前缀上）均已计入——**若无参形式漏计会误报大量缺口**。

### 3.1 P0 缺口（4 项）

| 编号 | 路径 | 契约优先级 | KICKOFF §3.1 是否已列 | 阻断小程序 | 说明 |
|---|---|---|---|---|---|
| API-REF-05 | `POST /api/admin/refund/{id}/retry` | P0 | 是 | 否（阻断管理端退款闭环） | 依赖微信退款；`RefundController` 仅 list/detail/first-review/final-review/fail-terminate |
| API-RPT-03 | `GET /api/admin/report/reconcile` | P0 | 是 | 否 | 微信支付对账；**注意口径陷阱**（见下） |
| API-RPT-04 | `POST /api/admin/report/reconcile/trigger` | P0 | 是 | 否 | 手动触发对账 |
| **API-SIG-08** | `GET /api/admin/signup/records/{id}/materials` | **P0** | **否（新发现）** | **是**（与 C-024 报名提交强协同） | 资质材料列表（签名 URL）；`SignupController` 无该 mapping |

> **口径陷阱复核（已确认）**：源码存在 `GET /api/admin/order/reconcile`（`API-ORD-05`，已实现），与契约 `API-RPT-03` 的 `/report/reconcile` **不是同一接口**。本次比对按完整路径匹配，**未将 RPT-03 误判为已完成**。

### 3.2 P2 缺口（8 项，与 KICKOFF §3.1 完全一致，一项未减）

| # | 编号 | 路径 | 功能 | 阻断小程序 |
|---|---|---|---|---|
| 1 | API-SIG-09 | `GET /api/admin/signup/materials/{materialId}/download` | 报名材料下载 | 是（与 C-043 上传配对） |
| 2 | API-TT-11 | `GET /api/admin/ticket-type/{id}/stats` | 票种统计 | 否 |
| 3 | API-EVT-14 | `POST /api/admin/event/{id}/copy` | 活动复制 | 否 |
| 4 | API-MSG-09 | `POST /api/admin/message/{id}/reply` | 留言回复 | 是（C-031 留言列表需展示官方回复） |
| 5 | API-MSG-10 | `POST /api/admin/message/{id}/top` | 留言置顶 | 是（C-031 需按置顶排序） |
| 6 | API-ORD-06 | `POST /api/admin/order/{id}/remark` | 订单备注 | 否 |
| 7 | API-CMS-12 | `GET/POST /api/admin/cms/audit-rules` | 审核规则 | 否 |
| 8 | API-USER-05 | `POST /api/admin/user/export` | 用户导出 | 否 |

> **优先级分类纠错**：KICKOFF §3.1 把 `API-SIG-09` 归入「P2 · 8 项」，但契约 §4（`API-CONTRACT-ADMIN.md:538`）标注为 **P0**。同组的 `API-SIG-08` 同为 **P0** 却在 KICKOFF 中**完全未列出**——这是上一版评估的漏项。

### 3.3 源码有实现但 §4 清单未登记（2 项）

| 方法 + 路径 | 源码位置 | 契约状态 | 建议 |
|---|---|---|---|
| `POST /api/admin/auth/refresh` | `AuthController.java:92` | **§5 有完整契约（`API-AUTH-08`），§4 清单未登记** | 补入 §4，编号 `API-AUTH-08`；143 → 144 |
| `GET /api/admin/common/download/{month}/{name}` | `CommonController.java:109` | 契约**无编号**登记（上传 `API-COM-01` 的配对下载、导出中心下载均走此路由） | 补 `API-COM-04` 或并入 `API-COM-01` 说明 |

> 说明：`PUT /api/admin/system/dicts/{id}`、`PUT /api/admin/system/dicts/items/{id}` 曾被初版脚本判为「未登记」，复核确认它们属 `API-SYS-22`（`POST/PUT/DELETE` + 多路径格）的展开，**已登记**，此处不计入。

### 3.4 非契约缺陷（KICKOFF §3.2 四项）复核

| # | 问题 | 评估时状态 | **本次实测** |
|---|---|---|---|
| 1 | 导出文件下载恒 404 | Bug | ✅ **已修复** —— `CommonController.java:113-116`，`{month}` 正则放宽为 `exports\|\d{6}`，防穿越仍用绝对路径 `startsWith` |
| 2 | MKT-09 兑换码作废不可达 | 设计缺口 | ⚠️ **仍开放** —— `PUT /redeem-codes/{id}/invalid` 已实现（`MarketingController.java:200`），但 `MKT-06` 仍返回批次聚合、无单码 `id`，前端仍无从获取（属设计问题，非实现缺口） |
| 3 | MSG-07/08 处置粒度不一致 | 设计缺陷 | ⚠️ **仍开放** —— `/message/reports`（:167）与 `/message/reports/{id}/handle`（:179）均已实现，粒度问题属设计口径 |
| 4 | `@PreAuthorize` 拒绝返回 500 | Bug | ✅ **已修复** —— `AuthorizationDeniedExceptionHandler.java:47-48` + `SecurityConfig.java:118-120` 返回 HTTP **403** / 码 `40021` |

---

## 4. 定时任务对照表

**实测：全项目 `@Scheduled` 方法数 = 0**（已排除注释与 Javadoc 中的 `@Scheduled` 字样——两处 `SchedulingConfig.java` 仅在注释里提及）。`BUSINESS-RULES.md §9` 定义 **14** 个任务，**实现率 0%**。

| # | 任务名 | 归属服务 | 频率 | 实现状态 | 依赖微信 |
|---|---|---|---|---|---|
| 1 | `order-timeout-close` | api-c | 每 1 分钟 | ❌ 缺失 | 否 |
| 2 | `order-pay-query` | api-c | 每 2 分钟 | ❌ 缺失 | 是 |
| 3 | `ticket-expire` | api-c | 每小时 | ❌ 缺失 | 否 |
| 4 | `event-finish` | api-c | 每小时 | ❌ 缺失 | 否 |
| 5 | `signup-notify` | api-c | 每 5 分钟 | ❌ 缺失 | 是 |
| 6 | `transfer-expire` | api-c | 每 10 分钟 | ❌ 缺失 | 否 |
| 7 | `stock-reconcile` | api-c | 每 5 分钟 | ❌ 缺失 | 否 |
| 8 | `refund-retry` | api-admin | 每 5 分钟 | ❌ 缺失 | 是 |
| 9 | `refund-query` | api-admin | 每 10 分钟 | ❌ 缺失 | 是 |
| 10 | `pay-reconcile` | api-admin | 每日 03:00 | ❌ 缺失 | 是 |
| 11 | `report-precompute` | api-admin | 每日 04:00 | ❌ 缺失 | 否 |
| 12 | `admin-log-archive` | api-admin | 每月 1 日 | ❌ 缺失 | 否 |
| 13 | `signup-item-close` | api-admin | 每小时 | ❌ 缺失 | 否 |
| 14 | `order-completed-batch` | api-c | 每小时 | ❌ 缺失 | 否 |

**汇总**：api-c 应落 **8** 个（T05）、api-admin 应落 **6** 个（T04），当前均为 **0**。
锁 key 前缀 `biz:lock:job:` 与开关 `manzhan.job.enabled` 的约定已写入 `BUSINESS-RULES.md §9` 通用约定，但**代码中无对应实现**（`SchedulingConfig.java` 仅有注释说明，无 `@EnableScheduling` 生效逻辑）。

---

## 5. 文档一致性冲突清单

> 只列**会导致实现方误判**的冲突。纯文笔差异不计。

### 5.1 `pass.type`：契约 §8.1 写三值，其余全部文档写七值 ⚠️ 最高优先级

| 冲突点 | 两处原文 | 建议修法 | 影响 |
|---|---|---|---|
| 通行证类型枚举 | **A**：`API-CONTRACT-MINIAPP.md:4067-4069`（§8.1 枚举对照表）只列 `COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` / `STAFF` **3 值**<br>**B**：`DATA-MODEL.md:1612-1617`（§6）`DATA-MODEL.md:325,1007`、`BUSINESS-RULES.md:46`（§10 #4）`BUSINESS-RULES.md:656`（BR-PASS-001）、`API-CONTRACT-MINIAPP.md:31`（§1 硬约束 #4）、`API-CONTRACT-MINIAPP.md:3286,3298`（API-C-036/037 字段）均为 **7 值**（补 `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS`） | 以 **7 值**为准，修订 §8.1 表格补齐 4 行 | C 端 `API-C-036/037` 若按 §8.1 只做 3 类，会漏掉 4 类持证人；`pass_apply` 类型校验（BR-PASS-001）也会误拒。**数据库列 `pass.type VARCHAR(32)` 容量足够，无迁移成本** |

### 5.2 管理端契约「143」口径漏计 `API-AUTH-08`

| 冲突点 | 两处原文 | 建议修法 | 影响 |
|---|---|---|---|
| `/auth/**` 接口计数 | **A**：`API-CONTRACT-ADMIN.md:796` 有完整契约 `#### API-AUTH-08 刷新令牌`（`POST /auth/refresh`，路径见 :800）<br>**B**：§4 清单总览只到 `API-AUTH-06`；§4.16 汇总表 `/auth/**` = 6、其中 P0 = 5；§5 实际展开的 `#### API-` 标题为 **82** 个，而 §4.16 说明写「共展开 **81** 个」 | 把 `API-AUTH-08` 补入 §4.1 与 §4.16（`/auth/**` 改 7、P0 改 6，合计 **144**），并修正「81」为「82」 | 契约总数口径错误会让缺口率、覆盖率统计（92% / 143）失真；`API-AUTH-08` 在源码已实现却不在清单里，易被当成「未登记接口」误删 |

### 5.3 C 端 token 有效期：代码已冻结，契约 §9 与业务规则均未回填

| 冲突点 | 两处原文 | 建议修法 | 影响 |
|---|---|---|---|
| access / refresh TTL | **A**：`application.yml:50-51` + `CJwtProperties.java` 已落 `7200` / `2592000`，注释明确引用 `BUSINESS-RULES.md §10.1` 第 40/41 项<br>**B**：`API-CONTRACT-MINIAPP.md:4230-4231`（§9）Q4/Q5 仍写「建议 30 天 / 建议 2 小时」，**未标已裁决**；`BUSINESS-RULES.md §10.1` 未见 C 端 TTL 条目 | 回填 §9 Q4/Q5 为「已裁决 7200 / 2592000」并在 §10.1 增加第 40/41 项 | 实现方/评审方可能再次发起拍板，或按「建议值」另写一套配置常量，与已落地代码漂移 |

### 5.4 契约 §9 的 Q6~Q15 未回填已冻结值（H-3 未闭环）

| 冲突点 | 两处原文 | 建议修法 | 影响 |
|---|---|---|---|
| 10 个业务参数 | **A**：`BUSINESS-RULES.md §10.1/§10.2` 已冻结：`realname.max_count=5`、`refund.deadline_hours=24`、`signup.max_resubmit=3`、`transfer.expire_hours=24` / `max_times=1`、`message.intercept_action=REJECT`、`upload=10MB/5`、`pay_timeout_minutes=15`、`limit_per_idcard=1`、`order.max_items=6`<br>**B**：`API-CONTRACT-MINIAPP.md §9` Q6~Q15 仍标「建议 …」 | 回填 §9 Q6~Q15 为「已裁决」并注明取值出处 | 实现方会误判为「未决」而自行取默认值，与冻结参数不一致 |
| 参照 | `ARCHITECTURE-C-EXPANSION.md` Part H 的 H-3 已提出该问题 | — | 同一问题，仍未闭环 |

### 5.5 `DATA-MODEL.md` 只登记 33 张表，实际 40 张

| 冲突点 | 两处原文 | 建议修法 | 影响 |
|---|---|---|---|
| 表清单 | **A**：实际 MariaDB `manzhan_ticket` 库 **40** 张表；`docs/schema.sql` **40** 张（`CREATE TABLE` 计数），两者**逐表列名零差异**<br>**B**：`DATA-MODEL.md §4` 表清单总览与 §5 字段级定义均只有 **33** 张 | 补 §4 / §5 共 7 张表的定义 | C 端按 DATA-MODEL 建实体会漏 7 张表；其中 `signup_checkin`、`sensitive_word`、`coupon*` 等已被管理端接口实际读写 |
| 缺登记的 7 张表 | `coupon`、`coupon_grant`、`export_task`、`notice`、`redeem_code`、`sensitive_word`、`signup_checkin`（均来自 V10 / V11 迁移） | — | 对应契约分组：`/marketing/**`（MKT-01~09）、`/report/**`（RPT-05/06）、`/signup/**`（SIG-12/13）、`/message/**`（MSG-04~06）、公告 |

### 5.6 `schema.sql` 的 JSON 列在 MariaDB 中落地为 `longtext`（非缺陷，需注明）

| 冲突点 | 两处原文 | 建议修法 | 影响 |
|---|---|---|---|
| 列类型 | `schema.sql` 声明 `JSON`；`information_schema` 报 `longtext` | 无需修 DDL，在 `schema.sql` 或 `DATA-MODEL.md` 加一行注记 | 涉及 `message.images`、`message_report.images`、`pass_apply.form_data`、`refund_apply.evidence_urls`、`signup_item.form_schema`、`signup_record.form_data`。MariaDB 11.8 的 `JSON` 是 `LONGTEXT` + `CHECK` 的别名，**属环境差异，不是实现缺口**；但读 information_schema 比对时会产生「假差异」，需避免误判 |

> **勘误（2026-10-01 收口时）**：本节原文只列出 **5 列**，遗漏了 `refund_apply.evidence_urls`（`schema.sql:498` 亦声明为 `JSON`）。**直连 `information_schema` 复核实为 6 列**。收口批注已按 6 列写入 `DATA-MODEL.md` §2 环境说明。

### 5.7 `KICKOFF-ASSESSMENT.md` 已过期结论（标注为已解除 / 需更新）

| # | 原文结论（2026-09-30） | **本次实测** | 处置 |
|---|---|---|---|
| 1 | 「C 端能否启动：**必然失败**」（§1.1 / §1.2） | ✅ **已解除** —— `MiniAppApplication` 三段式 `excludeFilters` 已落地 | 标注已解除 |
| 2 | 「api-c 安全依赖 **缺** `spring-boot-starter-security`；`application.yml` 无任何 jwt 配置段」 | ✅ **已解除** —— `pom.xml:53` + `application.yml:41-49` | 标注已解除 |
| 3 | 「C 端 token 有效期 **未冻结**（契约 §9 Q4/Q5）」 | 🟡 **半解除** —— 代码已冻结，文档未回填（见 §5.3） | 需回填文档 |
| 4 | 「C 端 `40002` HTTP 语义 **契约与共享异常处理器冲突**」 | ✅ **已解除** —— `API-CONTRACT-MINIAPP.md:202` 改为 HTTP **400**（变更说明见 :205-208） | 标注已解除 |
| 5 | 「数据库 **33 张表**已建」 | ❌ **已过期** —— 现 **40** 张（V10/V11 补 7 张） | 更新为 40 |
| 6 | 「`manzhan-api-c` 代码量 **5 个 java / 215 行**」 | ❌ **已过期** —— 现 **17 个 java** | 更新 |
| 7 | 「管理端完善度约 92%（**139 mapping** / 契约 143 条），余 **11 项**缺口」 | ❌ **已过期** —— 现 **140 mapping**，**12 项**缺口 | 更新 |
| 8 | 「小程序前端工程 **尚未创建**（`manzhan-miniapp/` 未建）」 | ❌ **已过期** —— `manzhan-miniapp/` 已建（微信原生，非 Taro；含 `app.json` / `pages` / `utils`） | 更新 |
| 9 | 「domain 缺失实体 `cart`/`cart_item`/`pass`/`pass_apply` 四表**无实体与 mapper**」 | ✅ **仍然成立** —— T02 未开工，4 表实体/Mapper 与 `StockService` 均不存在 | 保持 |

---

## 6. 补齐顺序建议

依赖链取自 `ARCHITECTURE-C-EXPANSION.md`：`T01(已完成) → T02 → T03 → T05`，`T01 → T04 → T05`。

### 6.1 必须同批（强协同，拆开做等于重复劳动 + 语义漂移）

| 批次 | 内容 | 理由 |
|---|---|---|
| **T02 + T03** | 领域层 4 表 + StockService + 15 个 C 端 service + 微信桩 → 43 个 Controller/DTO | T03 直接调用 T02 的 service；C 端 43 接口**零实现**，二者不可分 |
| **T04 的 P0 三项 + T02 的微信桩** | REF-05 / RPT-03 / RPT-04 与 C 端 018/019 共用 `WxPayProvider` 桩 | 共享件，分开写会双实现漂移 |
| **T04 的 SIG-08 / SIG-09 + T02 的 `FileStorage`** | 材料列表/下载签名 URL ↔ C-043 文件上传 | 同一存储抽象的两端出口 |
| **T04 的 MSG-09 / MSG-10 + T03 的 C-031** | 官方回复/置顶字段必须在 C 端留言列表里可展示 | 契约字段联动，先做管理端或先做 C 端都会漏字段 |
| **管理端 6 个 Job（T04）与 C 端 8 个 Job（T05）** | `refund-retry` / `refund-query` 依赖管理端 REF-05；`order-timeout-close` 等依赖 C 端订单主链路 | Job 是主链路的兜底，主链路不通则 Job 无法验证 |

### 6.2 可后置（弱协同，管理端独占）

| 内容 | 可后置到 | 理由 |
|---|---|---|
| TT-11 票种统计、EVT-14 活动复制、ORD-06 订单备注、CMS-12 审核规则、USER-05 用户导出 | T05 之后 | 纯管理端运营功能，小程序不消费 |
| MKT-09 设计缺陷（兑换码单码 id 不可达） | 独立批次 | 属设计口径问题，需产品先定「按批次列单码」还是「按 batchNo 作废」 |
| MSG-07/08 处置粒度 | 独立批次 | 同上，需产品定粒度 |
| P1/P2 的 `API-C-101`~`API-C-120`（20 条） | 本期之后 | 契约 §6 明确仅列清单不展开 |

### 6.3 建议的执行顺序（含文档先行）

```
0. 【文档收口，先于编码】修订 §5.1 pass.type 七值、§5.2 补 API-AUTH-08、
   §5.3/§5.4 回填 §9 Q4~Q15、§5.5 补 DATA-MODEL 7 张表
   —— 这 4 处会直接写进 T02/T03 的枚举与实体，先改文档可避免返工
                ↓
1. T02 领域层（4 表实体/Mapper + StockService + 15 service + 微信桩）
                ↓
2. T03 C 端 43 Controller/DTO ──────┐
                ↓                    │（可并行）
3. T04 管理端 12 项缺口 + 6 Job ─────┘
                ↓
4. T05 C 端 8 Job + 端到端联调（微信桩自测闭环 + 双鉴权隔离校验）
```

---

## 7. 附录：复核命令（可复现）

> 全部命令在仓库根目录 `D:/Project/ticket/manzhan-ticket` 下执行。审计脚本位于 `docs/_audit_scan.py`、`docs/_audit_schema.py`，中间产物输出到 `docs/_audit_out/`。

### A.1 接口扫描（C 端 43 条 / 管理端 143 条）

```bash
python docs/_audit_scan.py
# 输出：C 端状态统计、管理端缺失/骨架清单、未登记 mapping、@Scheduled 计数
# 中间结果：docs/_audit_out/audit.json
```

脚本要点（避免漏计/误判的三个坑）：
1. **路径前缀**：管理端契约省略 `/api/admin`，比对前必须补齐，否则 143 条全判缺失。
2. **无参 `@GetMapping`**：挂在类级 `@RequestMapping` 前缀上的方法级无参注解必须计入（如 `@GetMapping` + `@RequestMapping("/api/admin/system/dicts")`）。
3. **类级 / 方法级去重**：只统计类声明**之后**的 `@*Mapping`，否则类级 `@RequestMapping` 会被重复计成一条 `/x/x` 路径。
4. **骨架判定的大小写**：`TODO` 匹配必须大小写敏感——业务代码里的 `todoType`、`adminTodoService` 会被 `re.I` 误判为骨架。
5. **多路径格**：`API-SYS-22` 的路径格含多个反引号片段，需取首个片段。

### A.2 三方 schema 比对（DB / schema.sql / DATA-MODEL.md）

```bash
python docs/_audit_schema.py          # 表清单 + 逐表列级比对 + 关键状态列定义
```

```bash
# 直连 MariaDB（本机 11.8，root/root，库 manzhan_ticket）
MYSQL="/c/Program Files/MariaDB 11.8/bin/mysql"
"$MYSQL" -h 127.0.0.1 -P 3306 -u root -proot -N \
  -e "SELECT table_name FROM information_schema.tables \
      WHERE table_schema='manzhan_ticket' ORDER BY table_name;"
# → 40 行，与 schema.sql 的 CREATE TABLE 计数一致

"$MYSQL" -h 127.0.0.1 -u root -proot -N \
  -e "SELECT table_name,column_name,column_type FROM information_schema.columns \
      WHERE table_schema='manzhan_ticket' \
        AND column_name IN ('status','type','void_reason','dedup_key','ticket_category') \
      ORDER BY table_name,column_name;"
```

### A.3 关键单点复核

```bash
# api-c 是否已有 controller（预期：无输出）
find manzhan-api-c/src/main/java -type d -name "controller"

# api-c mapping 计数（预期：0）
grep -rE "@(Get|Post|Put|Delete|Patch|Request)Mapping" manzhan-api-c/src/main/java | wc -l

# 管理端 Controller mapping 计数（类级 + 方法级）
grep -rE "@(Get|Post|Put|Delete|Patch|Request)Mapping" \
  manzhan-api-admin/src/main/java/**/controller/ | wc -l

# @Scheduled 实效方法数（先剥注释，避免 Javadoc 里的字样误计）
grep -rn "@Scheduled" manzhan-*/src/main/java | wc -l     # 含注释 = 2
# 剥注释后 = 0，见 docs/_audit_scan.py 的 strip_comments()

# jwt.c 冻结值
grep -n -A3 "jwt:" manzhan-api-c/src/main/resources/application.yml

# Redis c: 前缀常量
grep -n "C_SESSION\|C_REFRESH\|C_IDEM\|C_LIMIT\|C_PAY_PREPAY" \
  manzhan-common/src/main/java/com/manzhan/common/constant/RedisPrefix.java

# 导出下载 404 修复
sed -n '113,116p' manzhan-api-admin/src/main/java/com/manzhan/api/admin/controller/CommonController.java

# @PreAuthorize 403 修复
sed -n '45,49p' manzhan-api-admin/src/main/java/com/manzhan/api/admin/security/AuthorizationDeniedExceptionHandler.java
```

### A.4 环境限制

本机离线 Maven 仓库缺 `maven-enforcer-plugin` / `maven-surefire-plugin` / `maven-jar-plugin`，`mvn install` / `package` / `test` 不可执行，仅 `mvn compile` 可用。**该限制属环境问题，不计为代码缺陷；本报告全部结论不依赖构建产物。**

---

> **审计纪律声明**：本报告未修改任何业务代码与既有文档（唯一新增为 `docs/IMPLEMENTATION-GAP-AUDIT.md` 及 `docs/_audit_*.py`、`docs/_audit_out/` 审计产物）。数据库访问全部为只读查询（`information_schema`）。所有实现状态结论均来自源码扫描或数据库实测，未采用文档推断。

---

## 8. 文档收口执行记录（2026-10-01）

> 本章为**收口批次的落地台账**，由架构师在完成 8 项冲突闭环后回填。**收口范围严格限定为 `docs/` 下的 `.md`；未改动任何 `.java` / `.yml` / `.sql`（DDL 与注释均未动）/ 前端文件。**

### 8.1 逐项闭环台账

| 冲突 | 文件 | 位置 | 改了什么 | 状态 |
|---|---|---|---|---|
| **1** `pass.type` 三值 | `API-CONTRACT-MINIAPP.md` | §8.1（`:4064` 附近） | 三值表格 → **七值**表格（补 `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS`），并加「七类一致语义」说明块（免门票 / 不可转让 / 核验不改状态 / 获取路径二分 / 权威来源 / 修订记录） | ✅ |
| **1** 残留 | `API-CONTRACT-MINIAPP.md` | §5.10 `API-C-036` | 业务规则栏「`BR-PASS-001`（三类型）」→「（**七类型**）」；`typeName` 说明由 3 个中文名补为 7 个 | ✅ |
| **2** `API-AUTH-08` 漏登记 | `API-CONTRACT-ADMIN.md` | §4.1（`:430` 附近） | 新增 `API-AUTH-08` 行（`POST /auth/refresh`，P0，放行）+ 补登记说明（含源码行号与编号沿用理由） | ✅ |
| **2** 汇总数 | `API-CONTRACT-ADMIN.md` | §4.16 | `/auth/**` 6→**7**（P0 5→**6**）；合计 **143 → 144**、P0 **85 → 86**；第 5 章展开「81」→「**82**」（按 `#### API-` 标题实测复核）；加口径修订说明 | ✅ |
| **2** 覆盖清单 | `API-CONTRACT-ADMIN.md` | §9 ADM 覆盖表 | `ADM-A01` 覆盖接口补 `API-AUTH-08`（静默续期） | ✅ |
| **4** C 端 TTL | `API-CONTRACT-MINIAPP.md` | §9 Q4 / Q5 | 改「已裁决」+ 写明 `2592000` / `7200` + 权威来源（§10.1 第 41/40 项、`application.yml:51/50`） | ✅ |
| **4** TTL 残留 | `API-CONTRACT-MINIAPP.md` | §7.2 | 删「**待业务确认**」标注，补「**已裁决 2026-10-01**」与准确配置键名（`jwt.c.access-ttl-seconds`） | ✅ |
| **4** TTL | `BUSINESS-RULES.md` | §10.1 第 40 / 41 项 | **已存在**（上一批已回填），**本批未重复添加**，仅复核确认 | ✅ 无需改 |
| **5** Q6~Q15 | `API-CONTRACT-MINIAPP.md` | §9 Q6~Q15 | Q6/Q7/Q8/Q9/Q10/Q11/Q13/Q15 由「建议 …」改为「已裁决」+ 取值 + 权威来源（§10.1 条目号 / `BR-*` / `D-*` 决策号）；**Q14 如实标注「仍未决」**（无权威来源，P2 不阻塞）；加回填说明 | ✅ |
| **3** 缺 7 张表 | `DATA-MODEL.md` | §4 表清单 | 序号 34~40 补 7 行（表名 / 中文名 / 域 / 唯一写入方 / 可读方 / 量级）+ 补登记说明 + **域归属口径裁决** + 上游待回填提示（`ARCHITECTURE.md:229`） | ✅ |
| **3** 字段定义 | `DATA-MODEL.md` | §5.7.9~§5.7.15（新增） | 按 `schema.sql` 逐列补 7 张表字段定义（风格对齐既有条目），含各表特有的口径注记（幂等键 / 批次冗余 / 流水与状态互补 / 折×10 存法等） | ✅ |
| **3** 逻辑外键 | `DATA-MODEL.md` | §5.8.2 | 新增 **S22~S33**（12 行），21 行 → **33 行** | ✅ |
| **3** 枚举 | `DATA-MODEL.md` | §6 | 新增 **12 组枚举 / 43 项取值**，52 组 → **64 组**、186 项 → **230 项**（含旧值 186 与实测 187 的 1 项偏差一并订正） | ✅ |
| **3** 索引 | `DATA-MODEL.md` | §7.7 + §7 章头 | §7.7 补 25 行新表索引；**订正章头计数** 113→**139**（唯一 30→**35**、普通 83→**104**）、主键 33→**40**；补录此前漏登记的 `uk_pass_physical` | ✅ |
| **3** 唯一键 | `DATA-MODEL.md` | §8.1 | 30 条 → **35 条**（补 `uk_pass_physical` / `uk_export_task_id` / `uk_coupon_grant_no` / `uk_redeem_code` / `uk_sensitive_word`） | ✅ |
| **3** 量级 / 约束 | `DATA-MODEL.md` | §9.2 / §8.3 C12 / C21 | §9.2 补 7 行量级；C12 补 `sensitive_word` 词表口径；C21 补 `signup_checkin` 流水与状态字段互补口径 | ✅ |
| **3** 覆盖范围 | `DATA-MODEL.md` | 文档头 / 修订记录 / §3 / §10 | 覆盖范围 33 → **40 张**；新增 **v1.5** 修订记录；ER 图加「图纸范围」说明；`U9` 改「已建表」+ 新增 `U13` / `U14` | ✅ |
| **6** JSON 环境说明 | `DATA-MODEL.md` | §2 设计约定 | 加「MariaDB 的 `JSON` 落地形态」注记（**6 列**、判定为正常行为、比对须等价处理、附复核命令） | ✅ |
| **7** 过期结论 | `KICKOFF-ASSESSMENT.md` | 文首 + §0 / §1.1 / §1.2 / §1.3 / §2.1 / §2.2 / §3.2 / §4.1 / §4.2 / §4.3 / §5 + 附录 B | **9 条逐处就地标注**（🟢 解除 / 🔴 过期 / 🟡 仍成立 / 🟠 口径修正），**原文一律保留**；文首加总览表 + 图例；附录 B 后加「未闭环项一览」 | ✅ |
| **8** 优先级纠错 | `KICKOFF-ASSESSMENT.md` | §0 #3 / §3.1 / §4.1 / §4.3 | §3.1 新增「**2026-10-01 修正分组（权威口径 · 12 项）**」：P0 由 3 → **4 项**（补 `API-SIG-08`，标注「新发现，上一版漏列」）、`API-SIG-09` 标 🟠 并注明契约为 P0；§0 / §4.1 / §4.3 措辞同步 | ✅ |

### 8.2 附带发现（收口过程中的次生修正）

| # | 发现 | 处置 |
|---|---|---|
| a | `DATA-MODEL.md` §5.6 本报告原文只列 5 列 JSON，直连 DB 实为 **6 列**（漏 `refund_apply.evidence_urls`） | 本报告 §5.6 加勘误；`DATA-MODEL.md` §2 按 6 列写 |
| b | `DATA-MODEL.md` §7 章头索引计数为「113 二级 + 33 主键」，实测 **139 二级（35 唯一 + 104 普通）+ 40 主键** | 已订正，并在章头说明差异来源（V10/V11 增补 + 漏登记 `uk_pass_physical`） |
| c | `DATA-MODEL.md` §6 枚举旧值「186 项」与逐行实测 **187** 差 1 | 已订正为 **230 项 / 64 组**，并在原处保留旧值口径以便追溯 |
| d | `ARCHITECTURE.md:229` 仍写「`coupon` / `redeem_code` **P1 延后，本期不建表**」，与 V11 已建表矛盾 | **本批不改**（`ARCHITECTURE.md` 不在 8 项冲突清单内）；已在 `DATA-MODEL.md` §4 以「⚠ 与上游文档的一处待回填」标注，并在 `KICKOFF-ASSESSMENT.md` 附录 B 列入未闭环项 |
| e | `BUSINESS-RULES.md` 残留 10 处「待业务确认 / 建议，待确认」标记，但对应取值均已在 §10.1 / §10.2 裁决 | **一并清理**（§2.7 / §3.7.1 标题、`BR-REF-002` / `BR-REF-009` / `BR-REF-013` / `BR-REF-016` / `BR-SIG-003` / `BR-SIG-008` / 8.1 兜底行 / §8.3 第 10 行 / C-4 / C-5），全部改为「已裁决 + 指向 §10.1 条目号」 |

### 8.3 收口后仍未闭环项（不阻塞 T02 开工）

| # | 项 | 性质 | 归属 |
|---|---|---|---|
| 1 | **T02 4 表实体 / Mapper / `StockService`** | 🟡 **仍成立**（KICKOFF §1.1 第 9 条） | **T02（下一批）** |
| 2 | 契约 §9 **Q14**（场馆地图导航是否启用） | **无权威来源可引**，P2 不阻塞 | 待产品拍板 |
| 3 | `ARCHITECTURE.md:229` 优惠券/兑换码「不建表」表述 | 文档回填 | 下一批文档收口 |
| 4 | `BUSINESS-RULES.md C-5`：`ARCHITECTURE.md` / `PRD.md` 积分模块待清理 | 文档债（积分本期不落地） | 下一批文档收口 |
| 5 | `DATA-MODEL.md` §3 ER 图未含 7 张新表 | 图纸范围（§5.8.2 为权威） | 下一批文档收口 |
| 6 | `BUSINESS-RULES.md §10.1` 第 1 项 `order.pay_timeout_minutes` 状态列仍标「建议默认」 | 取值 15 已冻结（与 `BR-STK-003` 一致），仅措辞待业务方追认 | 待业务方追认 |
| 7 | `MKT-09` 单码粒度 / `MSG-07·08` 处置粒度 | **设计口径**，需产品拍板 | 独立批次 |
| 8 | 错误码 40068 / 40069 / 40070 契约未登记 | 文档缺口 | T04（随 `API-CMS-12`） |

### 8.4 对 T02 的口径提醒（开工必读）

1. **`pass.type` 是七值，不是三值** —— `COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` / `STAFF` / `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS`。权威来源：契约 §1.1 硬约束 #4、`BR-PASS-001`、`DATA-MODEL.md` §6。**七类一律免门票**（`BR-PASS-009`）。
2. **`pass_apply.pass_type` 只接受 2 值** —— `COSER_FREE` / `OFFICIAL_PHOTOGRAPHER`；另 5 类由主办方直接发放、**不产生 `pass_apply` 记录**（`BR-PASS-005` / `BR-PASS-006`）。**这是最容易写错的点**：`pass.type` 七值 ≠ `pass_apply.pass_type` 七值。
3. **`pass.status` 是独立三值** —— `UNUSED` / `EXPIRED` / `VOIDED`，**不复用** `ticket.status`，**无** `TRANSFERRING` / `TRANSFERRED`（通行证不可转让，硬约束 #4），**无** `USED`（2026-09-29 删除，核验只确认身份不改状态）。
4. **`transfer.take_limit` 语义 = 占用** —— 领取转让**占用**领取人的限购额度（`BR-RN-007` / D-11），与 `ticket.dedup_key` 生成列口径天然一致（`TRANSFERRED` 计入占用态，仅 `EXPIRED` / `VOIDED` 置 `NULL` 释放）。
5. **C 端 token TTL 已冻结** —— `7200` / `2592000`，**不要再发起拍板或另写一套常量**。
6. **库存字段唯一入口是 `StockService`** —— 禁止任何直接 `UPDATE ticket_type SET stock...`（`ARCHITECTURE.md` §5.2），每次变更写 `stock_adjust_log`（约束 C2）。
