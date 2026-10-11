# 管理端清尾 · 增量设计 + 任务分解（manzhan-ticket / manzhan-admin-web）

> 架构师：高见远 ｜ 日期：2026-10-08 ｜ 性质：**增量开发**（非 greenfield，无新增项目基础设施）
> 范围：块 A（5 条 P2 契约接口，前后端同批）+ 块 B（admin-web 清尾）
> 交付给：工程师（寇豆码）。本文件即施工图，任务列表可直接照写。
> 不涉及：小程序（manzhan-miniapp）、REF-05 / RPT-03 / RPT-04。

---

## 0. 结论速览（先看这一段）

1. **不需要新增 Flyway V12**。5 个权限点全部已在 `V2__init_seed.sql`；`order.admin_remark`、`cms_config`、`export_task`(export_type 已含 `USER`) 均已存在。改表为零。
2. **TT-11** 复用报表口径（`ReportService`/`DashboardStatsService` 的「已支付订单状态集 + order_item 聚合 + 票券 VOIDED 口径 + verify_record is_revoked=0」），在 `ReportService` **新增**一个方法（口径常量同源），**不复用**某个现成方法（不存在「单票种」维度的方法）。
3. **ORD-06** 追加不覆盖：读改写 + 时间戳分隔行 + 500 字硬守卫，且**写操作日志**。
4. **CMS-12** 采用「整包规则 JSON 的读/写」单例配置，落 `cms_config`（`config_key='audit.rules'`，`config_group='AUDIT'`，`content_type='JSON'`），默认命中动作 = `REJECT`（与冻结的 `message.intercept_action` 对齐）。
5. **USER-05** 复用 `ExportTaskService` 异步导出框架（`export_type='USER'`），字段白名单不含任何实名明文/密文，水印与留痕由框架 + `@OperationLog` 提供。
6. **keep-alive** 选定「给已挂载业务页补 `defineOptions({ name: '<路由name>' })`」（Vue 3.5.43 支持 `defineOptions`），共 **39** 个 `index.vue`。
7. 顶栏消息中心改为消费 **API-COM-02 `GET /api/admin/common/messages`**（`AdminTodoBadge`：4 类待办计数 + 最近公告），不再接 `/message/list`。
8. **模板残留清理**：删除 11 个孤立页面目录 + 4 个 api 文件 + `src/mock/`(整目录) + 2 个工具/类型文件 + 各处 `mock.ts`，并同步 `main.ts` / `package.json` / 两个 locale 文件。

---

# Part A：系统设计

## 1. 实现方案 + 技术选型（含 6 项决策的结论与理由）

### 1.1 总体思路

块 A 是「5 条 P2 契约缺口的补齐」，全部为**管理端独占**、小程序不消费，因此：

- **后端**：不新增表、不新增迁移。领域层（manzhan-domain）按域补齐领域方法，Web 层（manzhan-api-admin）补齐 Controller 端点 + 请求 DTO。沿用既有约定：统一响应体 `R<T>`、`@PreAuthorize("@admAuth.has('<权限点>')")`（权限点用字符串字面量）、写接口必挂 `@OperationLog`、雪花 ID 出参自动转字符串（`JacksonConfig` 已把包装 `Long` 序列化为字符串）。
- **前端**：在既有 `src/api/*.ts` 内新增 api 函数，并在既有列表/详情页加**最小 UI 入口**（按钮/弹窗/Tab），不新造页面框架。

块 B 是纯前端「清尾 + 修 bug」，不含后端改动。

### 1.2 决策 1 —— TT-11「口径与报表一致」指哪个既有实现？复用还是新建？

**结论：复用口径常量与聚合规则，在 `ReportService` 新增方法 `ticketTypeStats(...)`；不新建服务、不复用某个现成方法。**

- 「报表口径」的**唯一权威实现**是 `manzhan-domain/report`：
  - `ReportService`（`salesDaily` / `verifyReport` / `sessionReport`）与 `DashboardStatsService`（`topTicketTypes` / `sessionDistribution`）**共享同一组口径**：
    - 已支付订单状态集 `PAID_ORDER_STATUSES = {PAID, REFUND_APPLYING, REFUNDED, COMPLETED}`；
    - 销售额/销量取 `order_item`（`total_amount` / `quantity`），按 `order.pay_time` 归集；
    - 票券「有效」= `ticket.status != VOIDED`（发票量分母）；
    - 核销 = `verify_record.is_revoked = 0`（去重按 `ticket_id`）；
    - 比率保留 4 位小数、分母 0 返回 `null`（前端显示「—」）；金额单位「分」并附「元」。
- **为什么新建方法而不是复用现成方法**：现有方法都是「按活动 / 按场次 / 按 TOP 排行」维度，**没有「单个票种」维度的统计方法**（`topTicketTypes` 是排行 TOP-N、无单票种下钻）。TT-11 的入参是 `ticketTypeId`，需要新查询路径。
- **为什么放在 `ReportService` 而不是 `TicketTypeService`**：该统计是**跨域只读聚合**（订单 + 票券 + 核销），与报表同属一类；放进 report 域可复用同类口径、避免把 order/ticket/verify 的 Mapper 灌进 event 域。`TicketTypeController` 注入 `ReportService` 即可。
- **口径实现要点**（供工程师照写，避免漂移）：
  - 销售额 / 销量：先取该票种所属 `eventId` 的已支付订单 id 集合（`status ∈ PAID_ORDER_STATUSES`，可选 `pay_time` 区间），再取 `order_item WHERE ticket_type_id = :id AND order_id IN (...)`，`Σ quantity` = 销量、`Σ total_amount` = 销售额、去重 order 数 = 订单数。
  - 出票量 `issuedCount` = `count(ticket WHERE ticket_type_id = :id AND status <> 'VOIDED' AND source <> 'COMPENSATE')`（附录 C：售出票数不含补发 `COMPENSATE`）；作废数 `voidedCount` = `count(status = 'VOIDED')`。
  - 核销：先取该票种 `ticket.id` 集合，再 `count(distinct ticket_id) WHERE is_revoked = 0` = 已核销票券数；记录条数 = 入场人次 `entryCount`。
  - 核销率 = `已核销票券数 / 出票量`（出票量已排除 VOIDED，即附录 C 的 `已出票 − 已作废`），4 位小数、分母 0 → `null`。
  - 退款额：`refund_apply` **无 `ticket_type_id`**，按订单归属统计会造成多票种订单重复计数。**采用「按该票种在本订单明细金额占比分摊」的口径**：`refundAmount = Σ_refunded(Σ_{order 含该票种} actual_amount × (该票种 order_item.total_amount ÷ 该订单 pay_amount))`；单票种订单（本业务主流）时分摊系数为 1，等价于报表口径。**净收入 = 销售额 − 退款额**。分摊规则写入方法注释，防止被误改为「按订单整单计入」。
- 统计区间 `startTime/endTime` 可选（作用于 `order.pay_time`、`refund_apply.refund_time`）；不传即全周期。

### 1.3 决策 2 —— ORD-06「追加不覆盖」的实现方式

**结论：追加格式带时间戳与操作人；500 字硬守卫；使用 `LambdaUpdateWrapper` 落库；写操作日志。**

- **追加格式**（每条占一行，用 `\n` 分隔）：
  ```
  [yyyy-MM-dd HH:mm:ss 操作人昵称(id=1001)] <备注正文>
  ```
  - 时间取 `LocalDateTime.now()`（服务器 = Asia/Shanghai 墙上时间，BR 7.6），格式 `yyyy-MM-dd HH:mm:ss`；
  - 操作人昵称：`admin_user.nickname`（回退 `username`），与 `ExportTaskService` 水印取名字段一致。
- **长度守卫**：`admin_remark` 为 `VARCHAR(500)`。
  - 单条备注正文上限 **200 字**（DTO `@Size(max=200)`），超长返回 `40002`；
  - 追加后总长 `> 500` 时**拒绝**（返回 `40002`「客服内部备注已达长度上限（500 字），请清理后再追加」，**不静默截断**——「追加不覆盖」的语义要求历史不可丢）；
  - 计算：`newValue = (old == null || blank ? "" : old + "\n") + entry`，`entry.length() + separatorLength + oldLength > 500` 即拒绝。
- **落库方式**：读取 `Order` → 计算 `newValue` → `orderMapper.update(null, new LambdaUpdateWrapper<Order>().eq(Order::getId, id).set(Order::getAdminRemark, newValue).set(Order::getUpdatedBy, operatorId))`。
  - 用 `LambdaUpdateWrapper.set()` 而非 `updateById(entity)`：一是遵循项目「null 清空走 set」的纪律，二是这里可显式同时刷新 `updated_by`。
  - 并发：`@Transactional` 内读改写有极小丢更新窗口；行政备注为低频人工操作，可接受。**（可选加严）**如需绝对原子，可把 append 写成 `setSql("admin_remark = CONCAT(IFNULL(admin_remark,''), {0})", prefixedEntry)`，但那样长度守卫无法先验，故**本批采用读改写**。
- **留痕**：Controller 方法挂 `@OperationLog(module="订单管理", action="追加订单备注", targetType="order")`（敏感操作留痕）。备注内容本身即带「时间戳 + 操作人」的历史，天然可追溯，无需额外表。
- **响应**：`{ "id": <orderId>, "adminRemark": <最新整段备注> }`。

### 1.4 决策 3 —— CMS-12 的 GET/POST 语义

**结论：采用「整包规则 JSON 的读/写」（单例配置），落 `cms_config`，不新增表、不新增迁移。**

- **存储**：`cms_config` 单行：`config_key='audit.rules'`，`config_name='内容审核规则'`，`config_group='AUDIT'`，`content_type='JSON'`，`content` = 规则 JSON 字符串。`config_group` 为 `VARCHAR(32)` 无 CHECK，新增分组值 `AUDIT` 合法。
- **GET/POST 语义**：`GET /cms/audit-rules` 读整包（不存在时返回**内置默认包**，不落库）；`POST /cms/audit-rules` 写整包（upsert 单行）。**同一路径不同方法**（`@GetMapping` / `@PostMapping`）。
- **为什么不是「逐条规则 CRUD」**：契约只有 `GET/POST /cms/audit-rules` 两个动作、无 `/{id}` 子路径，逐条 CRUD 无路径承载；且「内容审核规则」是**全局单例策略**（命中动作 / 替换符 / 词级映射），不是可枚举的资源集合。
- **为什么落 `cms_config` 而不是新表**：`cms_config` 本就是「键值对 + 内容类型 + 版本/生效」的通用配置载体，`content_type` 支持 `JSON`，`config_group` 无约束。新表零收益。
- **与敏感词库联动**：规则**不复制词表**，只定义「命中动作策略」；词表仍在 `sensitive_word`（`MSG-04/05/06` 维护）。GET 响应附带**只读衍生统计** `enabledWordCount`（`sensitive_word` 中 `status=ENABLED` 的条数），让运营知道规则作用在多大的词库上。默认命中动作 **`REJECT`**，与 `V8`（`message.intercept_type` 取值改名）与 `BUSINESS-RULES §10.1 第 24 项`（`message.intercept_action = REJECT`）**严丝合缝**。
- **避免污染 CMS-08**：`CmsService.configsByGroup(configGroup=null)` 目前只排除 `AGREEMENT`。本次给默认查询**再排除 `AUDIT` 分组**（与协议文案同理，审核规则由专属接口维护），避免 `audit.rules` 混入「客服/页面配置」列表。该改动只影响新分组，无历史数据风险。
- **permission**：GET 与 POST 均挂 `adm:cms:config:edit`（契约明确指定，虽 GET 用 edit 权限略反直觉，但以契约为准）。
- **留痕**：POST 挂 `@OperationLog(module="内容管理", action="保存审核规则", targetType="cms_config")`。

**规则 JSON 结构（默认包）**：

```json
{
  "enabled": true,
  "defaultAction": "REJECT",
  "replacement": "***",
  "levelAction": {
    "WARN": "NONE",
    "REPLACE": "REPLACE",
    "INTERCEPT": "REVIEW",
    "REJECT": "REJECT"
  },
  "remark": "内容审核规则（命中动作与 message.intercept_type 对齐）"
}
```

字段语义：
- `enabled`：规则总开关；
- `defaultAction`：命中且无更严动作时的兜底处置，取值 `NONE / REJECT / REVIEW / REPLACE`（与 `message.intercept_type` 同名）；
- `levelAction`：敏感词 `level`（`WARN/REPLACE/INTERCEPT/REJECT`）→ 处置动作的映射，供 `SensitiveWordService.resolveInterceptType` 读取；
- `replacement`：`REPLACE` 动作的默认替换符；
- 校验：`defaultAction` 与 `levelAction.*` 取值必须在 `{NONE,REJECT,REVIEW,REPLACE}` 内，否则 `40002`。
- **落地范围控制（重要）**：本批只**提供规则的读写接口**并**把默认包写入配置**；`resolveInterceptType` 的「读配置」改造**不在本批强制范围**（该方法是 C 端留言链路，改动会波及小程序）。本批保证：① 规则可读可写、② 默认动作与 `message.intercept_type` 对齐、③ GET 暴露词库计数。**若工程师顺手**，可在 `SensitiveWordService.resolveInterceptType` 读取 `cms_config` 的 `levelAction`，但这属可选增强，留出 TODO 注释即可。

### 1.5 决策 4 —— USER-05「不含实名明文」的字段白名单/黑名单 + 水印与留痕落点

**结论：复用 `ExportTaskService`（`export_type=USER`），CSV 列仅取 user 表脱敏/非敏感列，绝不 join 实名表。**

- **CSV 列白名单（导出的全部列，共 9 列）**：
  | 列名 | 来源字段 | 敏感级别 |
  |---|---|---|
  | 用户ID | `user.id`（字符串） | — |
  | 展示ID | `user.user_no` | — |
  | 昵称 | `user.nickname` | 可含 emoji，非实名 |
  | 手机号 | `user.phone_mask`（如 `138****8888`） | **脱敏，非明文** |
  | 状态 | `user.status`（NORMAL/BANNED/CANCELLED） | — |
  | 是否实名 | `user.realname_verified`（是/否） | 布尔，无明文 |
  | 注册来源 | `user.register_source` | — |
  | 最近登录 | `user.last_login_at` | — |
  | 注册时间 | `user.created_at` | — |
- **黑名单（一律不导出，且不 join）**：`user.openid`、`user.unionid`、`user.phone_cipher`、`user.phone_hash`、`user.ban_reason`（属管理面敏感，非必导）；**`realname` 表任何字段（`real_name` / `id_card_no` 明文与密文）一律不导出**（本导出**不 join `realname` 表**）。
  - 说明：`user.phone_mask` 已是脱敏串，导出它**不违反**「不含实名明文」（实名=姓名+证件，手机号是联系方式）。若产品更严，可把「手机号」列也去掉；**本批按上表导出脱敏手机号**。
- **水印**：由 `ExportTaskService.execute()` 统一写入 CSV 首行水印（`操作人=xxx(id) ｜ 导出时间=... ｜ 任务=EXP...`），无需额外实现。
- **留痕**：① `@OperationLog(module="用户管理", action="导出用户", targetType="user")`；② `export_task` 表落一行（`operator_id` / `operator_name` / `params` / 行数），即导出留痕。（`export_task.operator_name` 已存在。）
- **并发/幂等**：直接复用框架（同账号并发 ≤1、5 分钟内同参数幂等）；并发超限的 `40002` 在调用侧映射为契约码 `40040`（与 `OrderController` 同款处理）。
- **筛选条件**：与 `USER-01` 列表一致（`keyword` = userNo/nickname 模糊；`status` 精确）。行数上限沿用 ORD-04 的 2 万行守卫（超限 `40002`，提示缩小范围）。
- **下载**：复用 `GET /report/export-tasks/{taskId}` 取 `downloadUrl` + `expiresIn`，与现有导出中心一致。

### 1.6 决策 5 —— keep-alive 修法选择

**结论：选定「给已挂载业务页补 `defineOptions({ name: '<路由name>' })`」。对 39 个页面批量改动。**

- **现状**：`page-layout.vue` 用 `<keep-alive :include="cacheList">`，`cacheList = tabBarStore.getCacheList`（元素是**路由 name**，如 `OrderList`）。业务页组件均为 `index.vue`，Vue 按文件名推导组件名为 `index` → `include` 永不命中。
- **备选方案对比**：
  - **(方案 A，选定) 补 `defineOptions({ name })`**：`<keep-alive>` 的 `include` 按**组件 name** 匹配，SFC 里唯一可靠的显式改名方式就是 `defineOptions`。项目已装 Vue **3.5.43**（`node_modules/vue/package.json` 实测），`defineOptions` 宏可用。改动是机械、可枚举、可校验的。
  - **(方案 B，否决) 别名/全局 mixin 方案**：需在 `page-layout.vue` 用 `<component :is>` 包一层动态 `name` 或读取 `route.name` 注入组件，Vue 3 的 `<script setup>` 编译产物对 `name` 不开放稳定改写口，易随构建形态漂移，维护成本高。
- **是否批量改 41 个**：**需**。已挂载的**叶子业务页共 39 个**（除 `login`/`redirect`/`not-found` 外，含 `exception/403|404|500`），全部补 name。`DEFAULT_ROUTE_NAME='Workplace'` 默认预置在 cacheList，故 `Workplace` 必须命名。`login`（未挂 tab）与 `redirect`（在 BAN_LIST）不需要。
- **命名值 = 路由 `name`（大小写敏感，逐一对应）**，见 §6 / §7 任务 T03 的映射表。

### 1.7 决策 6 —— 删除清单（精确到文件路径 + 为什么确认孤立）

**判定口径**：同时满足「① 无任何 router module 引用」**且**「② 无任何 `.vue` 内部 `import`」（locale 的 `import` 不算引用——locale 本身也是残留）。用如下命令复核：`grep -rn "@/views/<路径>" src/ --include=*.vue --include=*.ts`（应只剩 locale）与 `grep -rn "<dir>" src/router/`（应为空）。

| # | 删除对象 | 类型 | 为什么确认孤立 |
|---|---|---|---|
| 1 | `src/views/dashboard/monitor/`（整目录） | 页面 | 无 router 引用；仅 `locale/{zh-CN,en-US}.ts` import 其 locale；`views/form/step/index.vue` 等不引用它 |
| 2 | `src/views/form/group/` | 页面 | 同上（无 router、无 vue 内部引用，仅 locale） |
| 3 | `src/views/form/step/` | 页面 | 同上 |
| 4 | `src/views/list/card/` | 页面 | 同上 |
| 5 | `src/views/list/search-table/` | 页面 | 同上 |
| 6 | `src/views/result/success/` | 页面 | 同上 |
| 7 | `src/views/result/error/` | 页面 | 同上 |
| 8 | `src/views/visualization/data-analysis/` | 页面 | 同上 |
| 9 | `src/views/visualization/multi-dimension-data-analysis/` | 页面 | 同上 |
| 10 | `src/views/profile/basic/` | 页面 | 同上 |
| 11 | `src/views/placeholder/` | 页面 | 无 router、**无 locale import**（真死文件） |
| 12 | `src/api/list.ts` | api | 仅被 #4/#5 引用（已删） |
| 13 | `src/api/form.ts` | api | 仅被 #3 引用（已删） |
| 14 | `src/api/profile.ts` | api | 仅被 #10 引用（已删） |
| 15 | `src/api/visualization.ts` | api | 仅被 #8/#9 引用（已删） |
| 16 | `src/api/message.ts` | api | 被消息中心（T03 改为 common.ts）与 #1 的 `chat-panel.vue` 引用；重构后无引用 |
| 17 | `src/mock/`（整目录：`index.ts`/`user.ts`/`message-box.ts`） | mock | `src/mock/index.ts` 已空；`user.ts`/`message-box.ts` 无任何 import |
| 18 | `src/components/message-box/list.vue` | 组件 | 仅被消息中心 `index.vue` 引用；T03 重写 `index.vue` 后不再引用 |
| 19 | `src/utils/setup-mock.ts` | 工具 | 仅被各 mock 文件引用（均已删） |
| 20 | `src/types/mock.ts` | 类型 | 仅被 `src/mock/user.ts` 引用（已删） |
| 21 | 各目录内 `mock.ts`：`views/dashboard/monitor/mock.ts`、`views/dashboard/workplace/mock.ts`、`views/form/step/mock.ts`、`views/list/card/mock.ts`、`views/list/search-table/mock.ts`、`views/profile/basic/mock.ts`、`views/visualization/data-analysis/mock.ts`、`views/visualization/multi-dimension-data-analysis/mock.ts` | mock | 无任何 `.vue` import `./mock`（实测 grep 为空）；其中 `workplace/mock.ts` 虽在「保留目录」内，但 `workplace/index.vue` **不引用**它，属死代码且 `import 'mockjs'` 必须一并删（否则 `package.json` 去依赖后 ESLint `import/no-unresolved` 报错） |

**修改（非删除）的文件**：
- `src/main.ts`：删除 `import './mock';`（第 11 行）。
- `package.json`：devDependencies 删除 `mockjs` 与 `@types/mockjs`。
- `src/locale/zh-CN.ts` / `src/locale/en-US.ts`：删除 10 个 locale import 及其 `...spread`（`localeMonitor`、`localeSearchTable`、`localeCardList`、`localeStepForm`、`localeGroupForm`、`localeBasicProfile`、`localeDataAnalysis`、`localeMultiDAnalysis`、`localeSuccess`、`localeError`）。**保留** `localeMessageBox` / `localeLogin` / `localeWorkplace` / `locale403` / `locale404` / `locale500` / `localeSettings`。

> ⚠️ **关于 `views/dashboard/workplace/components/*`（10 个文件）与 `views/login/components/*`（2 个文件）**：
> - `views/login/components/*` **被 `views/login/index.vue` 使用**（`import LoginBanner from './components/banner.vue'` 等）→ **必须保留**。
> - `views/dashboard/workplace/components/*`：经实测 **`workplace/index.vue` 已被改写为真实看板，不再 import 任何 components**（`grep` 全仓无引用）。**但团队指令明确要求保留**，且删除它超出「孤立页面」既定清单，故 **本批不删**（属死代码但无构建影响），另开批次确认。**如工程师顺手确认无引用，可一并删除，但非本批验收项。**

---

## 2. 文件列表（相对路径，按块 A / 块 B 分组，标注 新增 / 修改 / 删除）

### 块 A —— 后端（仓库：`D:/Project/ticket/manzhan-ticket`）

#### A-1 领域层 manzhan-domain
| 文件 | 动作 | 说明 |
|---|---|---|
| `manzhan-domain/src/main/java/com/manzhan/domain/report/model/TicketTypeStatsVo.java` | 新增 | TT-11 响应 VO（record） |
| `manzhan-domain/src/main/java/com/manzhan/domain/report/service/ReportService.java` | 修改 | 新增 `ticketTypeStats(...)` |
| `manzhan-domain/src/main/java/com/manzhan/domain/order/service/OrderService.java` | 修改 | 新增 `appendAdminRemark(...)` |
| `manzhan-domain/src/main/java/com/manzhan/domain/event/model/EventCopyResult.java` | 新增 | EVT-14 结果 VO（record：id/title/status/sessionCount/ticketTypeCount） |
| `manzhan-domain/src/main/java/com/manzhan/domain/event/service/EventService.java` | 修改 | 新增 `copyEvent(...)` |
| `manzhan-domain/src/main/java/com/manzhan/domain/admin/model/AuditRulesVo.java` | 新增 | CMS-12 规则 VO（record） |
| `manzhan-domain/src/main/java/com/manzhan/domain/admin/service/CmsService.java` | 修改 | 新增 `getAuditRules()` / `saveAuditRules(...)`；`configsByGroup` 默认排除 `AUDIT` |
| `manzhan-domain/src/main/java/com/manzhan/domain/user/service/UserAdminService.java` | 修改 | 新增 `listForExport(keyword, status)` + `userExportRows(...)` |
| `manzhan-domain/src/main/java/com/manzhan/domain/message/service/SensitiveWordService.java` | 修改（可选） | 新增 `enabledWordCount()`（CMS-12 GET 衍生统计用）；`resolveInterceptType` 读配置为**可选 TODO** |

#### A-2 Web 层 manzhan-api-admin
| 文件 | 动作 | 说明 |
|---|---|---|
| `manzhan-api-admin/src/main/java/com/manzhan/api/admin/controller/TicketTypeController.java` | 修改 | 注入 `ReportService`，新增 `GET /{id}/stats` |
| `manzhan-api-admin/src/main/java/com/manzhan/api/admin/controller/EventController.java` | 修改 | 新增 `POST /{id}/copy` |
| `manzhan-api-admin/src/main/java/com/manzhan/api/admin/controller/OrderController.java` | 修改 | 新增 `POST /{id}/remark` |
| `manzhan-api-admin/src/main/java/com/manzhan/api/admin/controller/CmsController.java` | 修改 | 新增 `GET` + `POST /audit-rules` |
| `manzhan-api-admin/src/main/java/com/manzhan/api/admin/controller/UserAdminController.java` | 修改 | 新增 `POST /export`；注入 `ExportTaskService` |
| `manzhan-api-admin/src/main/java/com/manzhan/api/admin/dto/event/EventCopyRequest.java` | 新增 | `{ String title; }` |
| `manzhan-api-admin/src/main/java/com/manzhan/api/admin/dto/order/OrderRemarkRequest.java` | 新增 | `{ @NotBlank @Size(max=200) String remark; }` |
| `manzhan-api-admin/src/main/java/com/manzhan/api/admin/dto/cms/AuditRulesRequest.java` | 新增 | 整包规则请求体 |
| `manzhan-api-admin/src/main/java/com/manzhan/api/admin/dto/user/UserExportRequest.java` | 新增 | `{ String keyword; String status; String fileName; }`（新增 `dto/user/` 包） |

#### A-3 迁移（**不改**）
- **无新增 / 无修改**。V1~V11 一律不动；**不需要 V12**（见 §3.5 核对结论）。

### 块 A —— 前端（仓库：`D:/Project/ticket/manzhan-admin-web`）

| 文件 | 动作 | 说明 |
|---|---|---|
| `src/api/event.ts` | 修改 | 新增 `copyEvent(id, title?)` |
| `src/api/order.ts` | 修改 | 新增 `remarkOrder(id, remark)` |
| `src/api/cms.ts` | 修改 | 新增 `getAuditRules()` / `saveAuditRules(data)` + 类型 |
| `src/api/signup.ts` | 修改 | 新增 `exportUsers(data)`（用户段）；补 `TicketTypeStats` 类型可放 `api/event.ts` |
| `src/api/event.ts`（票种段） | 修改 | 新增 `getTicketTypeStats(id, params)` + `TicketTypeStats` 类型 |
| `src/views/event/list/index.vue` | 修改 | 列表行/详情加「复制活动」按钮 → 弹窗输入新标题 → 调 `copyEvent` → 跳新活动编辑页 |
| `src/views/ticket-type/list/index.vue` | 修改 | 行操作加「统计」入口 → 抽屉/弹窗展示 `getTicketTypeStats` |
| `src/views/order/list/index.vue` | 修改 | 详情/行操作加「追加备注」→ 调用 + 展示 `adminRemark` |
| `src/views/cms/config/index.vue` | 修改 | 新增「审核规则」Tab：表单读写 `audit-rules`，展示 `enabledWordCount` |
| `src/views/user/list/index.vue` | 修改 | 顶部加「导出用户」按钮 → `exportUsers` → 提示任务已创建（可跳导出中心） |
| `src/api/event.ts`/`cms.ts`/`order.ts`/`signup.ts` 类型补充 | 修改 | 见 §3.1 DTO |

### 块 B —— 前端清尾（仓库：`D:/Project/ticket/manzhan-admin-web`）

| 文件 | 动作 | 说明 |
|---|---|---|
| `src/api/common.ts` | **新增** | COM-02 `getTodoBadge()` + 类型 `AdminTodoBadge`/`AdminNoticeItem`；可选 `listExportTasks()`（COM-03） |
| `src/components/message-box/index.vue` | 重写 | 接 `getTodoBadge()`，渲染「待办 / 通知」两组 |
| `src/components/navbar/index.vue` | 修改 | 红点由硬编码 `:count="9"` 改为 `totalCount`（`getTodoBadge`） |
| `src/layout/page-layout.vue` | 不改 | `:include="cacheList"` 逻辑正确，问题在组件 name |
| 39 个业务页 `index.vue` | 修改 | 补 `defineOptions({ name: '<路由name>' })`（清单见 §7 T03） |
| `src/locale/zh-CN.ts` / `src/locale/en-US.ts` | 修改 | 删除 10 个孤立 locale import + spread |
| `src/main.ts` | 修改 | 删除 `import './mock';` |
| `package.json` | 修改 | 删除 devDeps `mockjs`、`@types/mockjs` |
| （见 §1.7 表）页面/api/mock 文件 | **删除** | 11 个页面目录 + 6 个 api + `src/mock/` + 2 个工具/类型 + 各处 `mock.ts` |

---

## 3. 数据结构与接口

### 3.1 新增/修改 DTO 字段表

#### 3.1.1 TT-11 `GET /api/admin/ticket-type/{id}/stats`
- Query（可选）：`startTime`、`endTime`（`yyyy-MM-dd HH:mm:ss`）
- 响应 `data` = `TicketTypeStatsVo`：

| 字段 | 类型 | 说明 |
|---|---|---|
| ticketTypeId | string | 票种 ID（`Long` 自动字符串化） |
| name | string | 票种名 |
| eventId | string | 活动 ID |
| eventTitle | string | 活动标题 |
| sessionId | string/null | 场次 ID |
| sessionName | string/null | 场次名 |
| ticketCategory | string | `NORMAL`/`VIP` |
| price | long | 单价（分） |
| totalStock / soldStock / lockedStock / availableStock | int | 库存（来自 `ticket_type`） |
| soldQuantity | long | 销量（Σ `order_item.quantity`，已支付口径） |
| orderCount | long | 关联订单数（去重） |
| salesAmount | long | 销售额（分） |
| salesAmountYuan | decimal | 销售额（元，2 位） |
| refundAmount | long | 退款额（分，按明细占比分摊） |
| refundAmountYuan | decimal | 退款额（元） |
| netIncome | long | 净收入（分） = salesAmount − refundAmount |
| issuedCount | long | 出票量（非 VOIDED 且非 COMPENSATE） |
| voidedCount | long | 作废数（VOIDED） |
| usedCount | long | 已核销票券数（distinct ticket_id，is_revoked=0） |
| entryCount | long | 入场人次（verify_record 条数，is_revoked=0） |
| verifyRate | decimal/null | 核销率（4 位；分母 0 → null） |
| startTime / endTime | string/null | 实际统计区间（回显） |

#### 3.1.2 EVT-14 `POST /api/admin/event/{id}/copy`
- 请求体 `EventCopyRequest`：`{ "title": string? }`（省略则默认 `原标题 + "-副本"`）
- 响应 `data`：`{ "id": string, "title": string, "status": "DRAFT", "sessionCount": int, "ticketTypeCount": int }`
- **字段级复制 / 重置对照表**：

| 对象·字段 | 处理 | 说明 |
|---|---|---|
| **event.title** | 复制（可覆盖） | 请求 `title` 优先，否则 `${原标题}-副本` |
| `event.subtitle/coverUrl/eventType/startTime/endTime/city/venue/address/longitude/latitude/area/detailRich/ruleTips/announcement/sort/remark` | **复制** | 活动主信息整体照搬 |
| `event.status` | **重置 DRAFT** | 不走审核，人工确认后开售 |
| `event.publishTime / offShelfTime` | **重置 null** | 未上架 |
| `event.viewCount` | **重置 0** | |
| `event.createdBy / updatedBy` | **重置 = 操作人** | |
| `event_session.sessionName/sessionDate/startTime/endTime/capacity/checkinRule/checkinStartTime/checkinEndTime/entryLimitDefault/status/sort` | **复制** | 场次结构照搬，`eventId` 指向新活动 |
| `event_session` 新增行的 id | 新建（雪花） | 记录 旧 id → 新 id 映射 |
| `ticket_type.name/ticketCategory/price/originalPrice/priceDesc/entryLimit/limitPerOrder/limitPerIdcard/limitPerUser/limitScope/refundRollbackStock/description/purchaseNotice/sort/sessionBindType` | **复制** | 票种结构照搬 |
| `ticket_type.sessionId` | **复制（重映射）** | 映射到新场次 id；`EVENT_WIDE` 保持 null |
| `ticket_type.totalStock` | **重置 0** | |
| `ticket_type.soldStock / lockedStock` | **重置 0** | |
| `ticket_type.availableStock` | **重置 0** | 归零（冻结决策） |
| `ticket_type.saleStartTime / saleEndTime` | **重置 null** | 开售时间清空为「未设置」 |
| `ticket_type.status` | **重置 DRAFT** | |
| `ticket_type.createdBy / updatedBy` | **重置 = 操作人** | |

#### 3.1.3 ORD-06 `POST /api/admin/order/{id}/remark`
- 请求体 `OrderRemarkRequest`：`{ "remark": string }`（`@NotBlank`，`@Size(max=200)`）
- 响应 `data`：`{ "id": string, "adminRemark": string }`（追加后的整段文本）

#### 3.1.4 CMS-12 `GET` + `POST /api/admin/cms/audit-rules`
- **GET 响应** `data` = `AuditRulesVo`：

| 字段 | 类型 | 说明 |
|---|---|---|
| enabled | boolean | 总开关（默认 true） |
| defaultAction | string | 兜底动作：`NONE/REJECT/REVIEW/REPLACE`（默认 `REJECT`） |
| replacement | string | `REPLACE` 替换符（默认 `***`） |
| levelAction | object | `{ WARN, REPLACE, INTERCEPT, REJECT }` → 动作 |
| remark | string/null | 备注 |
| enabledWordCount | long | **只读衍生**：启用中敏感词数 |
| updatedAt | string/null | 最后保存时间（未落库时 null） |
| updatedBy | string/null | 最后保存人 |

- **POST 请求体** `AuditRulesRequest`：`{ enabled, defaultAction, replacement, levelAction, remark }`（同 GET 去掉 3 个只读字段）
- **POST 响应** `data`：`{ "id": string }`（cms_config 行 id）

#### 3.1.5 USER-05 `POST /api/admin/user/export`
- 请求体 `UserExportRequest`：`{ keyword?, status?, fileName? }`
- 响应 `data`：`{ "taskId": string, "taskStatus": string, "estimatedRows": int, "async": true }`
- 下载：`GET /api/admin/report/export-tasks/{taskId}`

### 3.2 前端 API 函数签名（新增）

```ts
// src/api/event.ts
export function copyEvent(id: string, title?: string): Promise<AxiosResponse<{ id: string; title: string; status: string; sessionCount: number; ticketTypeCount: number }>>
export interface TicketTypeStats { /* 见 3.1.1，id 均为 string，金额为 number(分) */ }
export function getTicketTypeStats(id: string, params?: { startTime?: string; endTime?: string }): Promise<AxiosResponse<TicketTypeStats>>

// src/api/order.ts
export function remarkOrder(id: string, remark: string): Promise<AxiosResponse<{ id: string; adminRemark: string }>>

// src/api/cms.ts
export interface AuditRules { enabled: boolean; defaultAction: string; replacement: string; levelAction: Record<string, string>; remark?: string | null; enabledWordCount?: number; updatedAt?: string | null; updatedBy?: string | null }
export function getAuditRules(): Promise<AxiosResponse<AuditRules>>
export function saveAuditRules(data: Omit<AuditRules, 'enabledWordCount' | 'updatedAt' | 'updatedBy'>): Promise<AxiosResponse<{ id: string }>>

// src/api/signup.ts（用户段）
export function exportUsers(data: { keyword?: string; status?: string; fileName?: string }): Promise<AxiosResponse<{ taskId: string; taskStatus: string; estimatedRows: number; async: boolean }>>

// src/api/common.ts（新增文件）
export interface AdminNoticeItem { /* 见后端 AdminNoticeItem */ }
export interface AdminTodoBadge { refundFirstReviewCount: number; refundFinalReviewCount: number; signupPendingCount: number; messagePendingCount: number; totalCount: number; notices: AdminNoticeItem[] }
export function getTodoBadge(): Promise<AxiosResponse<AdminTodoBadge>>
```

### 3.3 后端领域方法签名（新增）

```java
// ReportService（manzhan-domain/report）
public TicketTypeStatsVo ticketTypeStats(Long ticketTypeId, LocalDateTime startTime, LocalDateTime endTime)

// OrderService（manzhan-domain/order）
@Transactional
public Order appendAdminRemark(Long operatorId, String operatorName, Long orderId, String remark)
// （Controller 传入 operatorName：查 adminUserMapper 取 nickname/username，与 TicketTypeController.operatorName 同法）

// EventService（manzhan-domain/event）
@Transactional
public EventCopyResult copyEvent(Long operatorId, Long sourceEventId, String newTitle)

// CmsService（manzhan-domain/admin）
public AuditRulesVo getAuditRules()
@Transactional
public Long saveAuditRules(Long operatorId, AuditRulesVo rules)

// UserAdminService（manzhan-domain/user）
public List<User> listForExport(String keyword, String status)   // 2 万行守卫
public List<List<String>> userExportRows(List<User> users)      // 表头 + 数据行（9 列）
```

### 3.4 `GET /api/admin/common/messages` 返回结构（COM-02，已实现，前端消费用）

```json
{
  "refundFirstReviewCount": 3, "refundFinalReviewCount": 1,
  "signupPendingCount": 5, "messagePendingCount": 2,
  "totalCount": 11,
  "notices": [ { "id": "...", "title": "...", "noticeType": "SITE", "publishTime": "2026-10-01 10:00:00" } ]
}
```
（字段以 `AdminTodoBadge` / `AdminNoticeItem` 为准；前端以实际返回为准做空态处理。）

### 3.5 DDL（**本批无**）

| 核对项 | 结论 | 证据 |
|---|---|---|
| 5 个权限点 | 已存在，**无需新增** | `V2__init_seed.sql:113,117,130,164,187`（`adm:event:copy`/`adm:tickettype:view`/`adm:order:remark`/`adm:user:export`/`adm:cms:config:edit`） |
| `order.admin_remark` | 已存在 `VARCHAR(500)` | `V1__init_schema.sql:374` |
| `cms_config` 承载审核规则 | 无需新表 / 无需改列 | `V1__init_schema.sql:228`（`config_group VARCHAR(32)` 无 CHECK，`content_type` 支持 JSON） |
| `export_task` 承载 USER 导出 | 无需补列 | `V10__create_export_task.sql:9`（`export_type` 注释已含 `USER`） |
| 敏感词 / 命中动作 | 无需改 | `V11...:206`（`sensitive_word`）；`V8...:56`（`message.intercept_type` 取值 `NONE/REJECT/REVIEW/REPLACE`） |

> **最终结论：本批 Flyway 到 V11 为止，不新增 V12。** 若工程师在实现中意外发现必须改列，才另起 V12，并在 PR 说明。

---

## 4. 程序调用流程（Mermaid 时序图）

### 4.1 活动复制（EVT-14）

```mermaid
sequenceDiagram
    autonumber
    participant FE as admin-web(EventList)
    participant EC as EventController
    participant ES as EventService(domain)
    participant DB as MariaDB

    FE->>EC: POST /api/admin/event/{id}/copy  body={title?}
    EC->>EC: @PreAuthorize(adm:event:copy) + @OperationLog(活动管理/复制活动/event)
    EC->>ES: copyEvent(operatorId, sourceId, newTitle)
    ES->>DB: selectById(event sourceId)  -- 不存在 → 40050
    ES->>DB: insert(event 副本)  status=DRAFT, viewCount=0, publish/offShelf=null
    ES->>DB: selectList(event_session where eventId=source)
    loop 每个源场次
        ES->>DB: insert(event_session 新行, eventId=新id)
        ES->>ES: 记录 oldSessionId → newSessionId
    end
    ES->>DB: selectList(ticket_type where eventId=source)
    loop 每个源票种
        ES->>DB: insert(ticket_type 新行)  sessionId=重映射, total/sold/locked/available=0, saleStart/End=null, status=DRAFT
    end
    ES-->>EC: EventCopyResult(id,title,DRAFT,sessionCount,ticketTypeCount)
    EC-->>FE: R.ok(result)
    FE->>FE: 提示成功 → router.push({name:'EventEdit', params:{id:新id}})
```

### 4.2 用户导出（USER-05）

```mermaid
sequenceDiagram
    autonumber
    participant FE as admin-web(UserList)
    participant UC as UserAdminController
    participant UAS as UserAdminService(domain)
    participant ETS as ExportTaskService(domain)
    participant WK as export-task-worker(线程)
    participant DB as MariaDB

    FE->>UC: POST /api/admin/user/export  body={keyword?,status?,fileName?}
    UC->>UC: @PreAuthorize(adm:user:export) + @OperationLog(用户管理/导出用户/user)
    UC->>UAS: listForExport(keyword,status)
    UAS->>DB: selectList(user where ...)  -- >20000 行 → 40002(请缩小范围)
    UAS-->>UC: List<User>
    UC->>ETS: createTask(operatorId,operatorName,"USER",paramsJson,fileName, rowsProvider)
    ETS->>DB: selectCount(排队/执行中)  -- ≥1 → BizException(40002→映射40040)
    ETS->>DB: 幂等查(同参数5分钟内)  -- 命中 → 直接返回既有 task
    ETS->>DB: insert(export_task, status=QUEUED)
    ETS->>WK: submit(后台执行)
    ETS-->>UC: ExportTask
    UC-->>FE: R.ok({taskId,taskStatus,estimatedRows,async:true})
    WK->>DB: update RUNNING
    WK->>UAS: userExportRows(users)  -- 9 列白名单(脱敏手机号,无实名/无密文)
    WK->>WK: 写 CSV(首行水印=操作人+时间+任务)
    WK->>DB: update SUCCESS + total_rows + file_path
    FE->>UC: GET /api/admin/report/export-tasks/{taskId}  -- 轮询进度/拿下载地址
```

### 4.3 订单备注追加（ORD-06）

```mermaid
sequenceDiagram
    autonumber
    participant FE as admin-web(OrderList)
    participant OC as OrderController
    participant OS as OrderService(domain)
    participant AUM as AdminUserMapper
    participant DB as MariaDB

    FE->>OC: POST /api/admin/order/{id}/remark  body={remark}
    OC->>OC: @PreAuthorize(adm:order:remark) + @OperationLog(订单管理/追加订单备注/order)
    OC->>AUM: selectById(operatorId)  -- 取 nickname(回退 username)
    AUM-->>OC: operatorName
    OC->>OS: appendAdminRemark(operatorId, operatorName, id, remark)
    OS->>DB: selectById(order id)  -- 不存在 → 40050
    OS->>OS: old=order.adminRemark; entry="[time name(id=)] remark"
    alt old 非空 且 old+entry > 500
        OS-->>OC: BizException(40002 已达长度上限)
    else 可追加
        OS->>DB: update `order` set admin_remark=newValue, updated_by=operatorId where id=?  (LambdaUpdateWrapper.set)
        OS-->>OC: Order(最新)
    end
    OC-->>FE: R.ok({id, adminRemark})
    FE->>FE: 刷新详情/行内备注展示
```

### 4.4 审核规则读写（CMS-12）

```mermaid
sequenceDiagram
    autonumber
    participant FE as admin-web(CmsConfig)
    participant CC as CmsController
    participant CS as CmsService(domain)
    participant SW as SensitiveWordService
    participant DB as MariaDB

    Note over FE,CC: GET —— 读整包
    FE->>CC: GET /api/admin/cms/audit-rules
    CC->>CC: @PreAuthorize(adm:cms:config:edit)
    CC->>CS: getAuditRules()
    CS->>DB: select cms_config where config_key='audit.rules'
    alt 不存在
        CS->>CS: 返回内置默认包(defaultAction=REJECT ...)
    end
    CS->>SW: enabledWordCount()
    SW->>DB: selectCount(sensitive_word where status=ENABLED)
    SW-->>CS: count
    CS-->>CC: AuditRulesVo(+enabledWordCount)
    CC-->>FE: R.ok(vo)

    Note over FE,CC: POST —— 写整包
    FE->>CC: POST /api/admin/cms/audit-rules  body={enabled,defaultAction,replacement,levelAction,remark}
    CC->>CC: @PreAuthorize(adm:cms:config:edit) + @OperationLog(内容管理/保存审核规则/cms_config)
    CC->>CS: saveAuditRules(operatorId, rules)
    CS->>CS: 校验 defaultAction/levelAction 取值 ∈ {NONE,REJECT,REVIEW,REPLACE}  -- 否则 40002
    CS->>DB: upsert cms_config(config_key='audit.rules', group='AUDIT', content_type='JSON', content=JSON)
    CS-->>CC: id
    CC-->>FE: R.ok({id})
```

---

## 5. 任务列表（有序 · 含依赖 · 涉及文件 + 验收点）

> **说明**：本批为**增量开发**，无 greenfield「项目基础设施」阶段；T01 承担「后端基础层」，是所有前端任务的下游依赖（等价于基础设施位次）。任务数 = **5**（符合硬性上限）。

### T01 —— 后端块 A：5 条 P2 契约接口（domain + api-admin）
- **依赖**：无
- **优先级**：P0
- **涉及文件**：
  - 修改：`ReportService.java`、`OrderService.java`、`EventService.java`、`CmsService.java`、`UserAdminService.java`、`SensitiveWordService.java`
  - 修改：`TicketTypeController.java`、`EventController.java`、`OrderController.java`、`CmsController.java`、`UserAdminController.java`
  - 新增：`report/model/TicketTypeStatsVo.java`、`event/model/EventCopyResult.java`、`admin/model/AuditRulesVo.java`、`dto/event/EventCopyRequest.java`、`dto/order/OrderRemarkRequest.java`、`dto/cms/AuditRulesRequest.java`、`dto/user/UserExportRequest.java`
- **实现要点**：严格按 §1.2~§1.5 决策与 §3.1/§3.3 签名；权限点用字符串字面量；写接口挂 `@OperationLog`；ID 用包装 `Long`（出参自动字符串化）；**不改 Flyway**。
- **验收点**：
  1. `GET /api/admin/ticket-type/{id}/stats` 返回 §3.1.1 全字段；核销率分母 0 时 `verifyRate=null`；金额为「分」。
  2. `POST /api/admin/event/{id}/copy` 生成 DRAFT 新活动；新票种 `availableStock=0`、`saleStartTime=null`、`status=DRAFT`；场次/票种数量与源一致；票种 `sessionId` 正确重映射。
  3. `POST /api/admin/order/{id}/remark` 两次调用后 `admin_remark` 为两行（追加不覆盖、带时间戳与操作人）；超 500 字返回 `40002`；`admin_operation_log` 有记录。
  4. `GET/POST /api/admin/cms/audit-rules` 整包读写；默认包 `defaultAction=REJECT`；非法动作值返回 `40002`；GET 带 `enabledWordCount`；`CMS-08 /cms/configs` 默认列表**不含** `audit.rules`。
  5. `POST /api/admin/user/export` 返回 `taskId`；`export_task` 落行 `export_type=USER`；下载 CSV 含 9 列、首行水印、**无 openid/unionid/手机号密文/实名明文**；并发超限返回 `40040`。
  6. 越权访问返回 HTTP 403 / `40021`；未登录 401。
  7. `mvn -pl manzhan-api-admin -am compile` 通过。

### T02 —— 前端块 A：5 条接口接线（api + UI 入口）
- **依赖**：T01
- **优先级**：P0
- **涉及文件**：
  - 修改：`src/api/event.ts`、`src/api/order.ts`、`src/api/cms.ts`、`src/api/signup.ts`
  - 修改：`src/views/event/list/index.vue`、`src/views/ticket-type/list/index.vue`、`src/views/order/list/index.vue`、`src/views/cms/config/index.vue`、`src/views/user/list/index.vue`
- **实现要点**：函数签名见 §3.2；所有 id 一律 `string`，**禁止 parseInt**；金额 `/100` 展示；空态处理（报表口径 null → 显示「—」）。
- **验收点**：
  1. 活动列表可复制活动并跳转新活动编辑页。
  2. 票种列表可查看单票种统计（含核销率/净收入）。
  3. 订单可追加客服备注并即时看到追加结果。
  4. CMS 配置页可读写审核规则、显示启用敏感词数。
  5. 用户列表可触发导出并给出「任务已创建」提示（可跳导出中心）。
  6. `npm run build` 通过、`npx eslint src` 无报错。

### T03 —— 前端块 B1：顶栏消息中心 + keep-alive 修复
- **依赖**：无（与 T01 并行）
- **优先级**：P1
- **涉及文件**：
  - 新增：`src/api/common.ts`
  - 重写：`src/components/message-box/index.vue`
  - 修改：`src/components/navbar/index.vue`
  - 修改：**39 个业务页 `index.vue`** 补 `defineOptions({ name })`（映射表见下）
- **39 页 name 映射表（文件 → name）**：
  1. `src/views/change-password/index.vue` → `ChangePassword`
  2. `src/views/profile/index.vue` → `Profile`
  3. `src/views/cms/banner/index.vue` → `CmsBanner`
  4. `src/views/cms/notice/index.vue` → `CmsNotice`
  5. `src/views/cms/config/index.vue` → `CmsConfig`
  6. `src/views/dashboard/workplace/index.vue` → `Workplace`
  7. `src/views/event/list/index.vue` → `EventList`
  8. `src/views/event/edit/index.vue` → `EventEdit`
  9. `src/views/marketing/coupon/index.vue` → `MarketingCoupon`
  10. `src/views/marketing/redeem/index.vue` → `MarketingRedeem`
  11. `src/views/message/list/index.vue` → `MessageList`
  12. `src/views/message/sensitive/index.vue` → `MessageSensitive`
  13. `src/views/order/list/index.vue` → `OrderList`
  14. `src/views/refund/apply/index.vue` → `RefundApply`
  15. `src/views/report/sales/index.vue` → `ReportSales`
  16. `src/views/report/session/index.vue` → `ReportSession`
  17. `src/views/report/refund/index.vue` → `ReportRefund`
  18. `src/views/report/verify/index.vue` → `ReportVerify`
  19. `src/views/report/reconcile/index.vue` → `ReportReconcile`
  20. `src/views/signup/item/index.vue` → `SignupItem`
  21. `src/views/signup/record/index.vue` → `SignupRecord`
  22. `src/views/signup/checkin/index.vue` → `SignupCheckin`
  23. `src/views/system/admin/index.vue` → `SystemAdmin`
  24. `src/views/system/role/index.vue` → `SystemRole`
  25. `src/views/system/menu/index.vue` → `SystemMenu`
  26. `src/views/system/op-log/index.vue` → `SystemOpLog`
  27. `src/views/system/login-log/index.vue` → `SystemLoginLog`
  28. `src/views/system/dict/index.vue` → `SystemDict`
  29. `src/views/ticket-type/list/index.vue` → `TicketTypeList`
  30. `src/views/ticket-type/stock-log/index.vue` → `TicketTypeStockLog`
  31. `src/views/ticket/list/index.vue` → `TicketList`
  32. `src/views/user/list/index.vue` → `UserList`
  33. `src/views/user/realname-audit/index.vue` → `UserRealnameAudit`
  34. `src/views/verify/scan/index.vue` → `VerifyScan`
  35. `src/views/verify/records/index.vue` → `VerifyRecords`
  36. `src/views/verify/workbench/index.vue` → `VerifyWorkbench`
  37. `src/views/exception/403/index.vue` → `403`
  38. `src/views/exception/404/index.vue` → `404`
  39. `src/views/exception/500/index.vue` → `500`
- **实现要点**：
  - `defineOptions` 写在 `<script setup>` 顶部（Vue 3.5 支持）；name 大小写与路由 `name` **完全一致**。
  - 消息中心：`getTodoBadge()` → 「待办」Tab（4 类计数，点击跳对应页：待初审/待复核→退款、待审报名→报名审核、待审留言→留言列表）+「通知」Tab（`notices`）；空态用 `a-result`。navbar 红点 `:count` 改为 `totalCount`。
- **验收点**：
  1. 顶栏消息中心不再发 `/api/message/*`、`/api/chat/*` 请求；点击红点展示真实待办与公告。
  2. 打开多个 tab 后切换回来**不重新发请求**（keep-alive 生效）；可用 Vue Devtools 或网络面板验证。
  3. `npm run build` 通过。

### T04 —— 前端块 B2：模板残留清理（删除 + locale/mock/依赖）
- **依赖**：T03（`message-box` 重构完成后再删 `list.vue`、`message.ts`）
- **优先级**：P2
- **涉及文件**：见 §1.7「删除清单」全部条目 + 修改 `src/main.ts`、`package.json`、`src/locale/zh-CN.ts`、`src/locale/en-US.ts`
- **实现要点**：
  - 先删页面目录 → 再删只服务于它们的 api 文件 → 再删 mock/js 相关 → 最后删两份 locale 的 import/spread。
  - 每删一类，`grep` 复核无悬挂引用（`@/views/<dir>`、`@/api/{list,form,profile,visualization,message}`、`mockjs`）。
  - `package.json` 删 `mockjs` / `@types/mockjs` 后执行一次 `npm install` 或确认 `node_modules` 无悬挂 import。
- **验收点**：
  1. 上述文件全部不存在；`grep -rn "mockjs\|/api/message/list\|/api/chat/list" src` 为空。
  2. `main.ts` 无 `import './mock'`；两份 locale 无被删 import。
  3. `npm run build` 通过；`npx eslint src` 无 `import/no-unresolved` 等报错。
  4. 保留清单未受影响：`login/components/*`、`message-box/locale/*`、`workplace/locale/*`、`exception/*`。

### T05 —— 联调与验收
- **依赖**：T01、T02、T03、T04
- **优先级**：P0
- **涉及**：跨两仓（后端 `manzhan-ticket` + 前端 `manzhan-admin-web`）
- **验收点**：
  1. 后端 `mvn clean package`（或 `install`）通过；启动 api-admin，5 条新接口在 Knife4j 可见且可调用。
  2. 前端 `npm run build` 通过；`npx eslint src` 无报错。
  3. 端到端：逐条走 §1.2~§1.5 决策的验收场景（复制活动→草稿、单票种统计口径、备注追加、审核规则读写、用户导出 CSV 无明文）。
  4. 回归：既有 5 个 P2 之外的接口无行为变化；`CMS-08` 默认列表不含 `audit.rules`；`CMS-10/11` 协议文案不受影响。
  5. 安全：跨权限点调用返回 403/`40021`；导出并发超限返回 `40040`；导出 CSV 无实名明文与密文。

---

## 6. 共享知识（跨文件约定）

1. **统一响应体**：`{ code, message, data, traceId }`，`code=0` 成功；其余业务失败 HTTP 200 + 非 0 码；参数错误 400、未登录 401、越权 403。
2. **权限点**：一律字符串字面量 `@PreAuthorize("@admAuth.has('adm:xxx')")`；无权限常量类。本批 5 个权限点均已存在于 `V2`。
3. **ID 精度**：所有 id 出参由 Jackson 从 `Long` 自动转字符串（`JacksonConfig`）；**前端一律按 string 处理，禁止 parseInt**；路径变量后端用 `Long`/`String` 接收均可（雪花 ID 19 位）。
4. **金额**：一律「分」（`Long`）；前端 `/100` 展示 2 位小数；`_amount` 结尾。
5. **时间**：请求/响应 `yyyy-MM-dd HH:mm:ss`（`LocalDateTime` 由 `JacksonConfig` 保证出站无 `T`、入站兼容 `T`/空格）；纯日期 `yyyy-MM-dd`；时区 Asia/Shanghai。
6. **枚举字符串**：状态/动作一律大写下划线字符串（如 `DRAFT`、`REJECT`、`NONE`）。
7. **空值与更新**：MyBatis-Plus 默认 NOT_NULL 更新策略——**要把某字段置 null 必须用 `LambdaUpdateWrapper.set()`**，不能用 `updateById(entity)`。
8. **操作留痕**：管理端**每个写接口**必须挂 `@OperationLog(module=..., action=..., targetType=...)`；模块名沿用既有中文（活动管理/票种管理/订单管理/内容管理/用户管理）。
9. **导出**：统一走 `ExportTaskService`（异步 + 水印 + 同账号并发 ≤1 + 5 分钟幂等）；并发超限 `BizException(40002)` 在**调用侧**映射为契约码 `40040`（参考 `OrderController.createExportTask`）。
10. **响应 null 的空态**：报表比率缺失返回 `null`，前端显示「—」，不显示 0。
11. **前端 api 层组织**：按后端模块分文件（`event.ts` 含活动+票种、`order.ts` 含订单+退款、`cms.ts`、`signup.ts` 含报名+留言+用户、`report.ts` 含报表+上传+导出任务查询）；新增 `common.ts` 承载 COM-02/03；`baseURL='/api/admin'`，函数内 URL 用相对路径（`/ticket-type/...`），**不得再以 `/api` 开头**（会双前缀）。
12. **ElementPlus? No**：UI 用 Arco Design Vue；表格列时间直接用字符串。

---

## 7. 待明确事项

- 无阻塞项。以下为**已自行决策并说明理由**、若产品另有偏好可回退的点：
  1. TT-11 的**退款额按明细金额占比分摊**（§1.2）。若产品要求「按订单整单计入」或「单票种订单才计」，改一处方法实现即可。
  2. CMS-12 的 `levelAction` 是否要**真正生效**到 C 端留言链路（`SensitiveWordService.resolveInterceptType`）——**本批只做配置读写 + 默认值与 `message.intercept_type` 对齐**，消费改造留 TODO（避免波及小程序）。若需本期生效，请追加确认。
  3. USER-05 是否导出**脱敏手机号**列（§1.5）。本批按「脱敏可导」处理；若要更严可去掉该列。
  4. `views/dashboard/workplace/components/*` 与 `views/login/components/*`：`login/components/*` **确认在用，保留**；`workplace/components/*` 实测**已无引用**（index.vue 被改写），但按团队指令**本批保留**，是否清理待另批确认。

---

## 附录：关键代码位置索引（供工程师定位）

| 用途 | 位置 |
|---|---|
| 统一响应体 `R` | `manzhan-common/.../core/R.java` |
| 分页 `PageQuery`/`PageResult` | `manzhan-common/.../core/PageQuery.java`、`PageResult.java` |
| 通用错误码 | `manzhan-common/.../error/CommonErrorCode.java` |
| 活动/票种错误码 | `manzhan-domain/.../event/error/EventErrorCode.java` |
| 权限 bean `admAuth` | `manzhan-api-admin/.../security/AdminPermissionChecker.java` |
| 操作日志注解/切面 | `manzhan-api-admin/.../aspect/OperationLog.java`、`OperationLogAspect.java` |
| ID 字符串化 + 时间格式 | `manzhan-api-admin/.../config/JacksonConfig.java` |
| 导出框架 | `manzhan-domain/.../admin/service/ExportTaskService.java` |
| 报表口径 | `manzhan-domain/.../report/service/ReportService.java`、`DashboardStatsService.java` |
| 敏感词与命中动作 | `manzhan-domain/.../message/service/SensitiveWordService.java` |
| 前端拦截器/双前缀 | `manzhan-admin-web/src/api/interceptor.ts` |
| keep-alive 宿主 | `manzhan-admin-web/src/layout/page-layout.vue`；`src/store/modules/tab-bar/index.ts` |
