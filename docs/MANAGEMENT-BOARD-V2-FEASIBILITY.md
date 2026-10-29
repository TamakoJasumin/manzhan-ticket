# 管理看板与现场值班台 V2 · 可行性评审与实施计划

> 评审对象：`MANAGEMENT-BOARD-V2-REQUIREMENTS.md`（2026-10-26 草案）
> 评审日期：2026-10-26
> 评审方式：需求逐条对照现有代码（后端 `manzhan-api-admin` / `manzhan-domain`、PC `manzhan-admin-web`、安卓 `manzhan-android-ops`）
> 结论性质：技术可行性 + 工作量规模 + 阻塞项；不含商务与合规结论

---

## 0. 结论摘要

**整体可行，但不能按文档现有粒度直接排期。** 理由三条：

1. **文档最核心的验收标准（PC/安卓同口径）目前过不了** —— 现有 `ReportService#overview` 存在 3 个口径缺陷，其中「售票张数」在发生票券转让时会**双计**。这不是 V2 的新功能问题，是 V2 的地基问题。不先修，V2 做得越完整，错得越明显。
2. **文档把「现场事件」与「限流协同」放在同一优先级**，但两者的前置条件差一个量级：事件工单只依赖现有账号体系，可立即开工；限流依赖「入口/区域」主数据、双人确认策略、通知通道三项决策，其中入口/区域清单目前**库里没有**。
3. **文档 §3 已明确排除的四项（在场人数/设备在线/排队/渠道结算）是正确的**，且代码侧确认无一具备数据基础 —— 建议进一步：不是「暂不展示」，而是**不建字段**，从物理上杜绝被填 0。

**建议排期**：拆成 3 批，Batch 0（口径修复）必须先于任何新功能，且不与新功能混在同一发布里。

| 批次 | 内容 | 前置条件 | 规模粗估 |
|---|---|---|---|
| B0 | 口径修复 + 数据可信度（新鲜度/空态/下钻） | 业务签字确认 3 个口径定义 | 10–12 人日 |
| B1 | 现场事件工单（PC + 安卓） | B0 完成；入口/区域清单可先用「全场/自定义文本」过渡 | 18–20 人日 |
| B2 | 限流协同（发起 + 人工 ACK + 回报） | B1 完成；入口/区域主数据 + 双人确认规则定稿 | 15–17 人日 |
| B3 | 异常人工放行 | **挂起**，需业务裁决 + 演练 | 8–10 人日 |

---

## 1. 现状盘点（逐条对照代码）

### 1.1 已具备，可直接支撑 V2

| 需求能力 | 现有实现 | 结论 |
|---|---|---|
| 按活动/场次/时间/小时日粒度筛选 | `DASH-01` 支持 eventId+sessionId+时间；`DASH-02` 支持 HOUR/DAY | ✅ 直接复用 |
| 模块级降级、无权返 null | `DASH-07 /dashboard/mobile` 已实现 `modules.OK/DENIED/FAILED` + 单块 5s 超时 + 部分失败不整体 500（`MobileDashboardService`） | ✅ 契约已成型，**PC 未消费** |
| 库存总/锁/售/可售 | `ticket_type.total_stock / sold_stock / locked_stock / available_stock`，`StockService` 维护 | ✅ 直接聚合 |
| 场次容量与上座率 | `event_session.capacity` 可空，注释已约定「未配置时显示待配置」 | ✅ 已有「待配置」语义 |
| 核销方式区分（手工/扫码/摄像头） | `verify_record.verify_method` = CAMERA / SCANNER / MANUAL | ✅ 手工核销数可算 |
| 撤销核销留痕 | `verify_record.is_revoked` + `revoke_*` 四列，历史不删 | ✅ 撤销数可算 |
| 退款审批链与积压 | `refund_apply` 七态 + 初审/复核时间戳，可算平均处理时长 | ✅ 可算（但取数方式要改，见 §2.5） |
| 关键动作审计 | `@OperationLog` 注解 + `OperationLogAspect` + `admin_operation_log`（含 before/after/ip/ua） | ✅ 直接复用，只需补字段 |
| 异常流程骨架 | `verify_revoke_apply`（撤销核销申请）+ 两级审批，可作异常放行参考 | ✅ 可复用形态 |
| 安卓弱网本地存储 | `datastore-preferences` 已在依赖内，`SecureStore` 已用 | ✅ 草稿可落地 |
| 权限点 + 角色绑定 | `admin_menu` BUTTON 行 + `admin_role_menu`，`@admAuth.has()` / `hasAny()` | ✅ 新增权限点走迁移 |

### 1.2 有数据但口径不达标（V2 必须改）

| 需求条目 | 现状 | 差距 |
|---|---|---|
| 支付销售额 / 净销售额 | `overview.salesAmount = SUM(order.paid_amount)` | **未扣退款**；虽有 `order.refunded_amount` 可用但没取 |
| 订单数 / 售票数 | `ticketCount = COUNT(status <> 'VOIDED')` | **转让双计**（见 §2.1） |
| 核销与入场 | `verifyCount = COUNT(verify_record WHERE is_revoked=0)` | 只有「核销次数」一个数，无「有效核销票券数 / 入场人次」分列 |
| 核销率 | `verifyCount / issued` | **分子是次数、分母是张数**，VIP 多次入场会 >100%（见 §2.2） |
| 退款金额 | `refundReport` 按 `created_at` 分组 | 「已完成退款」应按 `refund_time` 归集；申请金额与完成金额同一张表未分列 |
| 票种表现表 | `ticketTypeStats` 单票种一调用 | 取数方式为全表捞取，不能用作多行表格（见 §2.4） |
| 数据新鲜度 | `overview.updatedAt`（服务端 now）、`patrol.updatedAt` | PC 无「最后成功时间 / 已过期」状态；`updatedAt` 是**取数时刻**不是**数据截止时刻**，语义要重定义 |

### 1.3 需要新建（无任何现成基础）

| 需求能力 | 现状 |
|---|---|
| 现场事件工单（创建/认领/转派/状态流/处理记录/附件） | 无表、无接口、无页面 |
| 限流指令与 ACK 回执 | 无表、无接口；`field_area`（入口/区域主数据）也不存在 |
| 异常核销记录（放行） | 无表；现有 `verify_revoke_apply` 是「撤销已核销」，语义不同，不能直接套用 |
| 权限点 `adm:field:*` / `adm:verify:exception:*` | `admin_menu` 中不存在 |
| 按活动范围的授权 | `AdminPrincipal` 只有 `roles[] + perms[]`，**无任何数据范围维度**（见 §2.6） |
| 推送通道 | 安卓工程**无任何 push SDK**（FM 依赖来自 MLKit 传递，非推送）；后端无厂商通道配置（见 §2.7） |
| 客户端幂等键 | `admin_operation_log` 无 idempotency 字段；各业务表也无 `client_request_id` 列 |

---

## 2. 开工前必修的 6 个阻塞项

### 2.1 【P0】售票张数在转让场景双计

- **证据**：`ReportService.java:163` 用 `SUM(CASE WHEN status <> 'VOIDED' THEN 1 ELSE 0 END) AS issued`；
  `TransferService.java:277` 领取成功时把原票置 `TRANSFERRED`，紧接着 `newTicketFor(origin, ...)` **新建一张票**（`source = TRANSFER`）。
- **后果**：一次转让 → 原票（TRANSFERRED，仍非 VOIDED）+ 新票（UNUSED）**两条都计入已售**。转让率 5% 的活动，看板销量虚高 5%，且「已售 > 总库存」会出现，主办方第一时间就会质疑看板。
- **修法**：`issued` 增加 `AND source <> 'TRANSFER'`（原票保留、新票排除，正好实现「转让不改变销量」）。核销分子同步排除 `source = 'TRANSFER'` 的票，否则核销率分子含转让票、分母不含。
- **验收**：造 1 单 2 票 → 转让其中 1 张 → `售票张数` 不变、`核销率 ≤ 100%`、`SUM(ticket_type.sold_stock)` 与看板对齐。

### 2.2 【P0】核销率分子分母不同质

- **证据**：分子 `verifyRecordMapper.selectCount(is_revoked=0)`（**次数**），分母 `issued`（**张数**）。
- **后果**：VIP 票 `entry_limit = N`，一个持票人入场 N 次 → 核销率最高 N×100%。文档 §4.2 要求「核销次数 / 有效核销票券数 / 入场人次」三者分列，正是这个问题的解法。
- **修法**：冻结四个口径并写进文档（这是本次最大的歧义源，**文档目前没定义核销率的分子分母**）：

  | 指标 | 定义 | 取数 |
  |---|---|---|
  | 售票张数 | 支付成功且未作废、且非转让受让所得 | `COUNT(ticket WHERE status<>'VOIDED' AND source<>'TRANSFER')` |
  | 核销次数 | 成功核销操作数（含撤销前的历史） | `COUNT(*) FROM verify_record WHERE is_revoked=0` |
  | 有效核销票券数 | 至少核销过一次的票券数 | `COUNT(DISTINCT ticket_id) FROM verify_record WHERE is_revoked=0` |
  | 核销率 | **有效核销票券数 / 售票张数** | 上面的比值，恒 ≤100% |
  | 入场人次 | 本项目 = 核销次数（一次核销 = 一人次入场） | 同核销次数 |

- **注意**：核销率 ≥100% 时不是四舍五入问题，是分子分母不同质，**不要加 `Math.min(100)` 掩盖**。

### 2.3 【P0】销售额未体现退款，净销售额缺失

- **证据**：`overview` 只返回 `salesAmount`（`SUM(paid_amount)`），全额退款订单的 `paid_amount` 不会被冲减（退款只累加 `order.refunded_amount`）。
- **修法**：同一 SQL 内补 `SUM(refunded_amount) AS refundedAmount`，输出 `netSalesAmount = salesAmount - refundedAmount`。
- **口径冲突预警**：退款金额有**两个数据副本** —— `order.refunded_amount`（订单级累加）与 `refund_apply.actual_amount`（申请单级，状态 `REFUNDED` 才是完成）。必须二选一：
  - **建议**：看板「退款金额」取 `order.refunded_amount`（与订单同一事务累加，不会出现「订单已退钱但申请单还没落状态」的中间态）；
  - `refund_apply` 只用于「申请笔数 / 完成笔数 / 原因分布 / 平均处理时长 / 积压量」。
  - 严禁两者相加。

### 2.4 【P0】票种表现表不能复用 `ticketTypeStats`

- **证据**：`ReportService.java:614-638` 先 `orderMapper.selectList(该活动全部已支付订单)` 收成 `Set`，再 `orderItemMapper.selectList(in(orderIds))`。单票种一次调用即全量扫描；票种表现表 10 行 = 10 次全量扫，看板 60 秒轮询会把数据库打满。
- **修法**：新增一条真正下推到 SQL 的聚合：
  ```sql
  SELECT oi.ticket_type_id,
         SUM(oi.quantity)     AS soldCount,
         SUM(oi.total_amount) AS salesAmount,
         COUNT(DISTINCT o.id) AS orderCount
    FROM order_item oi
    JOIN `order` o ON o.id = oi.order_id
   WHERE o.status IN ('PAID','REFUND_APPLYING','REFUNDED','COMPLETED')
     AND o.pay_time BETWEEN ? AND ?
     AND o.event_id = ?
   GROUP BY oi.ticket_type_id
  ```
  再左连 `ticket` 的张数/核销数聚合与 `ticket_type` 的库存字段，一次拿全表。
- **保留旧方法**：`TT-11` 单票种详情页仍在用，不动；只新增表格用的批量接口。

### 2.5 【P1】退款报表全表捞取 + 时间轴混用

- **证据**：`refundReport` `refundApplyMapper.selectList(wrapper)` 后 JVM 分组；且「已完成退款金额」按 `created_at`（申请时间）归集。
- **后果**：一个月 5000 单退款即 5000 行走网络+堆；且「本月退款额」实际是「本月申请的退款里已完成的金额」，与文档 §4.3「退款分析：完成数、金额」口径不符。
- **修法**：两条 SQL —— 申请量按 `created_at`、完成量与完成金额按 `refund_time`，分别 `GROUP BY` 时间桶。

### 2.6 【P1】「按活动范围授权」与现有 RBAC 不兼容

- **证据**：`AdminPrincipal(adminId, username, isSuper, roles, perms, sessionId)`，`hasPerm()` 只判断字符串是否在 `perms` 内。整个仓库没有「数据范围」概念。
- **影响**：文档 §7 要求「权限按活动/场次/入口范围授权，默认最小权限」。若按字面实现，需要引入 `role_data_scope` 表 + 查询拦截器 + 改造全部 45 张表的分页查询，**范围远超看板 V2**。
- **建议（折中，成本可控）**：新增 `admin_event_scope(admin_user_id, event_id, created_at)`，**只在 `field` 域生效**（事件工单、限流指令），由 `FieldScopeChecker` 统一校验；`dashboard` 域仍按全局权限点 + 前端活动选择器。这样「现场负责人只能管自己那场」的目标达成，而不动全站鉴权。

### 2.7 【P1】通知没有推送通道，文档默认了「推送」

- **证据**：`manzhan-android-ops/app/build.gradle.kts` 依赖清单无任何 push SDK；后端无厂商通道、无长连接、无 WebSocket。
- **影响**：文档 §5.2「事件变更通知相关负责人；推送失败不影响服务端事件记录」、§5.4「指令按目标入口/现场人员推送」—— 这些句子隐含了推送能力。
- **建议**：
  - 首期**不做推送**，明确写进文档：「事件与指令变更依赖 60 秒轮询 + 首屏角标，P1 事件由 PC 端弹窗提醒值班组长人工对讲机通知」。
  - 推送列为独立专项（需选型：厂商通道 / 极光 / 自建长连接；Android 国内无 GMS，需厂商通道 + 白名单申请，周期 2–4 周）。
  - `notify_delivery` 表**先不建**，避免空表被误用。

---

## 3. 数据模型与权限设计建议

### 3.1 迁移与编号约束（先读再动）

- 现有迁移只有 `V1__baseline.sql`（已并入原 V2~V13 内容），**新迁移从 `V2__` 起**。
- 迁移目录有变动后**必须 `mvn clean package`**，只跑 `package` 会把旧迁移残留在 jar 里。
- 新增共享域 mapper（`field` 域）必须同时加进 `MiniAppApplication` 与 admin 端的 `@MapperScan` 白名单，否则 C 端启动即失败。
- `admin_menu` 现状**最大 id = 2248**（2246 撤销申请 / 2247 发放记录 / 2248 MENU）。本次新增权限点**从 2249 起**；写入前用 `SELECT MAX(id) FROM admin_menu` 复核，不要照抄历史记忆里的号段。
- 角色授权语句必须放在菜单 `INSERT` **之后**（`INSERT…SELECT` 只能匹配之前已插入的行）。

### 3.2 新增表（4 + 1 张，B1/B2 分两次迁移）

**`field_area`（入口/区域主数据，B1）**
```
id, event_id, code, name, type(ENTRANCE|AREA), parent_id, sort, status, 审计列
uk_field_area_code (event_id, code)
```

**`field_event`（现场事件工单，B1）**
```
id, event_no, event_id, session_id, area_id,
type(VERIFY|DEVICE|QUEUE|DISPUTE|OTHER),        -- SAFETY 留枚举不开放，见 §5.1
severity(P1|P2|P3), title, content, photo_urls JSON,
status(PENDING|CLAIMED|HANDLING|PENDING_CONFIRM|RESOLVED|CLOSED),
reporter_admin_id, reporter_name, source(PHONE|PC), client_request_id,
assignee_admin_id, assignee_name, assign_time,
resolve_time, close_reason, escalated TINYINT, escalate_time,
version, 审计列
uk_fe_idem (reporter_admin_id, client_request_id)      -- 弱网重试去重的唯一支点
idx_fe_board (event_id, status, severity, created_at)  -- 看板列表主查询
idx_fe_assignee (assignee_admin_id, status)
```

**`field_event_log`（状态/处理记录，只追加）**
```
id, field_event_id, action(CREATE|CLAIM|ASSIGN|TRANSFER|HANDLE|ESCALATE|RESOLVE|CLOSE|COMMENT),
from_status, to_status, from_assignee_id, to_assignee_id, content,
operator_admin_id, operator_name, client_request_id, created_at
uk_fel_idem (operator_admin_id, client_request_id)
```

**`field_control_order` + `field_control_ack`（限流，B2）**
```
-- order
id, control_no, event_id, session_id, scope(ALL|AREA), area_ids JSON,
level(L1|L2|L3), reason_code, reason, instruction,
plan_start_time, plan_end_time,
status(ISSUED|CONFIRMED|EXECUTED|PARTIAL|FAILED|RELEASED|EXPIRED),
initiator_admin_id, confirmer_admin_id, confirm_time,
release_admin_id, release_time, release_reason, version, 审计列
uk_fco_idem (initiator_admin_id, client_request_id)

-- ack
id, control_id, target_admin_id, ack_type(RECEIVED|EXECUTED|PARTIAL|FAILED), remark, ack_time
uk_fca (control_id, target_admin_id, ack_type)   -- 同一人同一回执只一条
```

**`verify_exception`（异常核销，B3 才启用；可 B1 先建表不开放写入）**
```
id, ticket_id, ticket_no_mask, order_id, event_id, session_id,
fail_code, fail_reason, snapshot JSON,
status(RECORDED|APPLYING|APPROVED|REJECTED|EXECUTED),
applicant_admin_id, approver_admin_id, apply_time, approve_time, execute_time,
idem_key, 审计列
```
**硬约束**：此表**不得回写 `verify_record`**，不得删除原失败记录；对账靠 `ticket_id + 时间窗` 反查。

### 3.3 为什么不复用 `admin_operation_log` 承载业务状态

`admin_operation_log` 是**按请求**的横切日志（有 `request_url`/`request_params`/`duration`），适合「谁在何时干了什么」，不适合承载「工单当前指派给谁」这种**当前状态**。二者关系：`field_event` 存状态，`field_event_log` 存轨迹，`admin_operation_log` 存接口级审计。三者不合并。

### 3.4 权限点与默认绑定

命名统一为 `adm:field:*`（与现有 `adm:verify:*`、`adm:dashboard:*` 风格一致；文档里的 `adm:field-event:*` 带连字符，与仓库风格不符，建议改）：

| 权限点 | SUPER_ADMIN | OPERATOR | VERIFIER | 说明 |
|---|:-:|:-:|:-:|---|
| `adm:field:event:list` | ✅ | ✅ | ✅（仅本人相关） | 列表；核销员服务端强制 `reporter/assignee = self` |
| `adm:field:event:create` | ✅ | ✅ | ✅ | 发起求助 |
| `adm:field:event:assign` | ✅ | ✅ | ❌ | 认领/指派/转派 |
| `adm:field:event:handle` | ✅ | ✅ | ✅（仅本人被指派） | 追加处理记录 |
| `adm:field:event:close` | ✅ | ✅ | ❌ | 关闭 / 确认解决 |
| `adm:field:control:list` | ✅ | ✅ | ❌ | 限流状态只读 |
| `adm:field:control:create` | ✅ | ✅ | ❌ | 发起限流 |
| `adm:field:control:confirm` | ✅ | ✅ | ❌ | 二次确认（全场暂停要求与发起人不同） |
| `adm:field:control:report` | ✅ | ✅ | ✅ | 回报「已执行/无法执行」 |
| `adm:verify:exception:apply` | ✅ | ✅ | ❌ | 异常放行申请（B3，默认关闭） |
| `adm:verify:exception:approve` | ✅ | ❌ | ❌ | 审批（B3） |
| `adm:verify:exception:execute` | ✅ | ✅ | ❌ | 执行（B3） |

---

## 4. 实施计划

### 前置条件（不满足则不能开工，需业务方确认）

| 编号 | 条件 | 影响批次 | 若缺失 |
|---|---|---|---|
| C1 | 冻结 §2.2 的四个口径定义（尤其核销率分子分母） | B0 | 无法验收「PC/安卓同口径」 |
| C2 | 确认净销售额/退款额的单一口径来源（`order.refunded_amount`） | B0 | 退款额可能双算 |
| C3 | 接受首期无推送，依赖轮询 + 人工联络 | B1/B2 | 需先做推送专项（+2~4 周） |
| C4 | 确认不做全站数据范围授权，只做 `field` 域 | B1 | 范围膨胀至全站鉴权改造 |
| C5 | 提供场馆入口/区域清单（哪怕 Excel） | B2 | 限流只能按「全场」粒度，入口粒度延后 |
| C6 | 确认 B3 人工放行不在本期 | 全部 | 需增加合规评审 + 演练 |

---

### Batch 0 · 口径与可信度（10–12 人日）

**后端**
1. `ReportService#overview` 重构：补 `refundedAmount` / `netSalesAmount`；`issued` 排除 `source='TRANSFER'`；新增 `distinctVerifiedTicketCount`、`entryCount`、`revokedCount`、`manualVerifyCount`；核销率改用 `distinctVerifiedTicketCount / issued`。
2. `refundReport` 改双 SQL（申请按 `created_at`、完成按 `refund_time`），加 `pendingCount`（积压）。
3. 新增 `GET /api/admin/dashboard/ticket-type-board`：一次返回全表（§2.4 的 SQL），字段含 `totalStock/lockedStock/soldStock/availableStock/refundCount/validVerifiedCount/verifyRate`，缺失值一律 `null` 不填 0。
4. `updatedAt` 语义拆分：`dataUpdatedAt`（数据截止时刻 = 查询的上界）与 `serverTime`，避免「轮询时刻」被当成数据新鲜度。
5. 单测：用集成测试锁住「转让后销量不变」「VIP 多次入场核销率 ≤100%」「净销售额 = 支付 − 退款」三条。

**PC**
6. `workplace/index.vue`：为每个模块记录 `lastOkAt` 与上次成功值；失败时**保留旧值 + 顶部标「数据过期 · 最后成功 HH:mm」**，而不是只弹 error alert（现有 `errorMap` 只做 alert，旧值被清空）。
7. 新增「票种表现表」模块（消费第 3 条接口），数字可下钻到票券明细（复用现有 `ticket` 列表路由 + `adm:ticket:list` 权限）。
8. 统一空态：「暂无数据」/「待配置」/「无权限」三种文案分开，禁止显示 0。

**安卓**
9. `BoardScreen` 顶部接入 `modules` 与 `generatedAt`（后端已有，客户端未展示），FAILED 块整块不渲染。

**验收（不可妥协）**
- 同一活动 + 同一时间窗，PC / 安卓 / DB 手写 SQL 三方数值一致；
- 制造一笔转让 + 一笔部分退款 + 一张 VIP 二次入场，四个指标仍自洽；
- 断掉 `api-admin` 后刷新，页面保留旧值并显著标注时间，不出现 0。

---

### Batch 1 · 现场事件工单（18–20 人日）

**迁移 `V2__field_event.sql`**
- 建 `field_area` / `field_event` / `field_event_log`；
- 新增 5 个 `adm:field:event:*` 权限点（`admin_menu` id 从 2249 起）+ 三角色绑定（授权语句在菜单 INSERT 之后）；
- `admin_event_scope` 表（C4 采纳时）。

**后端（api-admin 新增 `FieldEventController` + domain `field` 域）**
- `POST /field/events`（带 `clientRequestId`，`uk_fe_idem` 兜底重复提交 → 返回**已存在的那条**而不是 409，弱网重试体验才对）；
- `GET /field/events`（分页 + 状态/严重级别/区域/超时筛选，核销员强制 `self`）；
- `POST /field/events/{id}/claim|assign|transfer|handle|escalate|resolve|close`，全部走**状态版本校验**（`version` 乐观锁 + `from_status` 前置判断），非法流转抛 41xxx 段错误码；
- 事件数并入 `MobileDashboardService.todo` 与 PC `todo-bar`（新增 `fieldEventPending` / `fieldEventOverdue`）；
- 审计：关键动作额外写 `@OperationLog`，与 `field_event_log` 并存。

**PC**
- 新增路由 `field/event`（静态路由 + `locale` 键，不需要动 `admin_menu` 菜单树）；
- 列表：未分派 / 处理中 / 超时三个默认视图；详情抽屉含时间线；危险动作走 `Modal.confirm`（项目约定：读=行内展开、写=`a-modal`、危险=`Modal.confirm`）。

**安卓**
- 现场工作台常驻「现场求助」入口；核销结果页带入 `eventId/sessionId/areaId/deviceId` 上下文（**不阻断连续扫码**，入口在结果页底部而非弹窗）；
- 「我的事件」列表 + 详情 + 认领/处理/关闭；
- 草稿：`DataStore` 存本地草稿 + 状态三态（草稿 / 待同步 / 已受理），只有服务端返回 `eventNo` 才显示正式单号；
- 轮询复用现有 60 秒机制，页面不可见即停。

**验收**
- 断网连点 5 次提交 → 服务端只 1 条工单，客户端最终显示同一个 `eventNo`；
- 核销员 A 无法看到 B 的事件（API 直调 403，不是前端隐藏）；
- P1 事件在 PC 列表置顶 + 超时标红；通知失败不影响工单落库。

---

### Batch 2 · 限流协同（15–17 人日）

**迁移 `V3__field_control.sql`**：`field_control_order` + `field_control_ack`；`field_area` 补真实入口数据（C5）。

**后端**
- 状态机：`ISSUED → CONFIRMED → EXECUTED|PARTIAL|FAILED → RELEASED`，`EXPIRED` 由定时任务按 `plan_end_time` 置位（**不静默延长**，到期前 10 分钟提醒）；
- 双人确认：`scope=ALL && level>=L2` 时 `confirmer_admin_id != initiator_admin_id`，否则拒绝（这是文档 §5.4 的硬要求）；
- ACK 幂等：`uk_fca(control_id, target_admin_id, ack_type)`；
- **状态语义**：`ISSUED` = 已发起、`CONFIRMED` = 已双人确认、`EXECUTED` = 现场回报已执行。**任何状态都不叫「已生效」** —— 没有设备 ACK 就不存在「生效」这个概念，UI 文案必须一致。

**PC**：限流状态面板（含发起人/确认人/回执人/时间线），发起与解除都在弹层内完成影响范围提示 + 原因必填。

**安卓**：待确认指令列表 → 「确认收到」→ 执行后回报「已执行/无法执行/部分执行」+ 原因；状态页显示可读状态 + 现场联络入口。

**验收**：模拟一场活动走完 发起 → 双人确认 → 3 人回执 → 解除 → 到期未解除提醒；未 ACK 的界面不出现「已生效」。

---

### Batch 3 · 异常人工放行（挂起，8–10 人日）

不建议本期做。若必须做，前置条件：业务裁决放行条件/次数上限/复核责任人 + 至少一场演练 + 审计验收（能还原「原失败 → 申请 → 批准 → 执行 → 对账」完整链）。技术形态可复用 `verify_revoke_apply` 的两级审批骨架 + `verify_exception` 表，但**必须在 UI 上保证失败弹窗里没有放行按钮**。

---

### 明确排除（文档 §3 已列，此处补充技术结论）

| 能力 | 技术结论 |
|---|---|
| 当前在场人数 | 缺**出场**采集，`verify_record` 只能证明进场。不建字段。 |
| 设备在线 / 吞吐 / 排队 | 无设备表、无心跳、无采集源。不建字段。 |
| 闸机控制 | 无设备适配层。独立立项。 |
| 渠道结算 / 手续费 | `order.source` 当前只有 `MINIAPP` 一个值，多渠道路径不存在。 |
| 用户画像 | 与实名信息合规冲突，且 `realname` 已加密存储（`id_card_hash`），统计维度需解密，不建议。 |

---

## 5. 对需求文档的修订建议

### 5.1 §5.2 状态流七态 → 建议六态

文档给 `待分派 → 已认领 → 处理中 → 待确认 → 已解决` + `已关闭` + `已升级`。**「已升级」不是状态，是事件属性** —— 升级后工单仍在「处理中」，若建模成状态，会出现「升级后该不该还能追加处理记录」的歧义，且状态机从 6 条边膨胀到 10 条。

建议：6 个 status + `escalated` 布尔 + `escalate_time` + 一条 `ESCALATE` 类型的 log。严重级别提升同样只改 `severity` 字段并留痕。

### 5.2 §5.2 「发起人确认解决」需补超时策略

现场发起人（核销员）可能整场不在线，「待确认」会无限挂起。建议：可配置确认时限（默认 24h），到期自动 `RESOLVED` 并记录「超时自动确认」。

### 5.3 §4.4 库存阈值不要新表

建议直接在 `ticket_type` 加一列 `stock_alert_threshold INT DEFAULT NULL`（V2 迁移一并做），NULL = 不告警。理由：阈值天然是票种属性；新建配置表会让「阈值在哪配」和「票种在哪配」分散到两个页面。

### 5.4 §6 补「核销率」的定义行

现文档 §6 表格里没有「核销率」这一行，但 §4.2/§10 都用它做验收。**这是本次最关键的缺口**，建议按 §2.2 的表格补入。

### 5.5 §4.3-5 渠道对账表建议移出 V2

`order.source` 只有一个枚举值，渠道维度目前没有数据。留在文档里会让评审误以为可行。

### 5.6 §7 权限点改名

`adm:field-event:view/create/...` → `adm:field:event:list|create|assign|handle|close`（理由见 §3.4）。

---

## 6. 对 §11 七个问题的建议默认值

| # | 问题 | 建议默认值 | 理由 |
|---|---|---|---|
| 1 | 是否覆盖安保/人员安全 | **不覆盖**。`SAFETY` 留枚举但不开放创建入口 | 人身安全走 110/安保对讲，工单系统无法承担响应责任；把它纳入只会制造「以为有人管」的假象 |
| 2 | 负责人用现有账号还是新角色 | **现有 `OPERATOR` + `admin_event_scope` 限定**；不做值班表 | V2 无排班数据，值班表是独立需求 |
| 3 | 限流首期形态 | **发起 + 人工 ACK + 执行回报**；双人确认只对 `scope=ALL && level>=L2` | 与文档 §5.4 一致，且把确认成本压到真正高风险场景 |
| 4 | 是否需要人工放行 | **本期不开放**。替代方案：异常记录 + 二次扫码 + 现场负责人现场确认（线下动作，系统只留痕） | 放行是唯一「可能造成实际损失且无法撤回」的动作，收益/风险比最差 |
| 5 | 是否有设备/渠道数据源 | **均无**，全部「暂不可用」 | 代码侧已确认 |
| 6 | 是否定义 SLA | **只配 P1**（默认 5 分钟响应），P2/P3 只显示创建时长 | 未配置 SLA 却承诺 SLA 是最常见的信任崩塌点 |
| 7 | 照片/个人信息保留期限 | 照片 30 天，仅 assignee + 超管可见；事件关闭后 90 天归档删除 | 最小化原则；`file_object` 已有存储层，加 `expire_at` 即可 |

---

## 7. 风险清单

| 风险 | 等级 | 应对 |
|---|---|---|
| 转让双计不修就上 V2，看板数字与财务对不上 | 🔴 高 | Batch 0 独立发布，先修先验 |
| 弱网幂等只在客户端做 | 🔴 高 | 服务端 `uk_*_idem` 唯一键兜底，唯一冲突返回已存在记录（不是 409） |
| 迁移目录变动未 `mvn clean package`，旧迁移残留 | 🟡 中 | 发布前固定动作；已在项目记忆中标注 |
| `admin_menu` id 段撞车 | 🟡 中 | 写入前 `SELECT MAX(id)`，从 2249 起，不复用记忆号段 |
| 新增 `field` 域 mapper 漏加 `@MapperScan` 白名单 | 🟡 中 | C 端启动即失败，冒烟能第一时间发现 |
| `JacksonConfig` 把 Long 序列化成字符串 | 🟡 中 | 新增 DTO 计数字段一律 `Integer` |
| PC 端本机 `npm run build` 必失败 | 🟡 中 | 验收用 `lint` + `type:check` |
| 限流面板文案出现「已生效」 | 🟡 中 | 文案统一由后端状态枚举映射，前端不硬编码中文 |
| 出入口主数据迟迟给不出 | 🟡 中 | B2 降级为「全场」粒度先上线 |

---

## 8. 一句话建议

**先花 10~12 人日把「数字对不对」这件事做完并单独发布，再谈工单和限流。** 看板类需求的失败几乎从不来自功能缺失，而来自「有一个数字对不上」——那一次之后，所有数字都不再被相信。


---

## 9. B0 实施记录（2026-10-27 已落地）

### 9.1 修了哪些（含实测前后对比）

以下数字取自本地演示库（`manzhan_ticket`，1 万用户 / 5262 订单 / 9884 张票），
可随时用 SQL 复核：

| 指标 | 修复前 | 修复后 | 差异来源 |
|---|---|---|---|
| 售票张数 | 9 076 | **9 033** | −43，正好等于 `transfer_record.status='CLAIMED'` 的 43 笔转让 |
| 核销率 | 66.07% | **28.83%** | 分子由「5 997 次核销记录」改为「2 604 张去重票券」 |
| 退款额 | 未展示 | **¥129,515.00** | `SUM(order.refunded_amount)` |
| 净销售额 | 未展示 | **¥1,909,817.00** | 2,039,332 − 129,515 |
| 核销次数 / 手动 / 撤销 | 只有 1 个合计数 | 5 997 / 480 / 9 分列 | 单条 SQL 五个 `SUM(CASE WHEN)` |

**核销率从 66% 掉到 29% 不是「算错了」，是原来那个数是把「人次」除以「张数」**——
演示库里有 3 084 张票的 `entry_limit ∈ {4,6,8}`（VIP 多次入场），平均每张票核销 2.3 次。
旧口径下「一人进场三次 = 卖了 3 张票」，这个数没法向主办方解释。

### 9.2 改动清单

**后端**
- 新增 `ReportCaliber`（`domain/report/service/`）：**口径的唯一落地点**。已支付订单状态集、
  售票张数条件、`issuedTicketIdsSql()` 三处收敛，两个 Service 不再各写一份。
- `ReportService#overview`：补 `refundedAmount / netSalesAmount / verifiedTicketCount /
  manualVerifyCount / revokedCount`；核销率改用去重票券数；`dataUpdatedAt` 与 `serverTime` 拆开。
- `ReportService#refundReport`：5 条聚合 SQL 取代「全表 selectList + JVM 分组」；
  申请侧按 `created_at`、完成侧按 `refund_time` 各算各的；新增 `pendingCount`（积压）。
- `ReportService#ticketTypeBoard` + `TicketTypeBoardVo`：新增 DASH-08，4 条固定聚合，
  不随票种行数增长（对照：`ticketTypeStats` 是单票种接口，N 行 = N 次全量扫）。
- `DashboardStatsService#verifyRate`：与 overview 同口径（巡场看板与看板不再出现两个核销率）。
- `TransferService#newTicketFor`：`source` 由 `PURCHASE` 改为 `TRANSFER`（见 §9.3）。
- `verifyReport` / `soldTicketCountBySession` / `countSoldTickets` / `ticketTypeStats`：
  四处 `status <> VOIDED` 同步收敛到统一口径。

**PC（`manzhan-admin-web`）**
- 新增 `module-frame.vue`：失败时**保留旧值 + 标注「这是几点几分的数据」**，
  取代原来「`v-if/v-else` 把图表整块换成红框」的做法（后者一次 403 就让人看不到最后一版）。
- 新增 `ticket-type-board.vue`：票种表现表（库存三列 + 已售/作废/有效核销/核销率），
  卡片右上角 tooltip 说明「本表不跟随时间区间」。
- 指标卡重排为 6 张：支付销售额 / 退款额 / 净销售额 / 客单价 / 核销率 / 已售门票，
  核销率旁挂 tooltip 写明分子分母；同时**移除**了与「净销售额」同义但口径不同的「净收入」卡。
- 退款卡新增「积压待处理」。

**安卓（`manzhan-android-ops`）**
- `OverviewDto` 补齐新字段（含 `refundedAmount / netSalesAmount / verifiedTicketCount`）。
- 首屏新鲜度改用**服务端** `updatedAt` 的时间（原用客户端刷新时刻，手机时钟不准时会撒谎）。
- 核销率下方常驻一行 `已核销 X 张 ÷ 已售 Y 张`，让任何人能自己复算。

**文档**
- `API-CONTRACTS.md`：DASH-01 的「时间窗口径 / 响应参数 / 示例」整段重写；新增 DASH-08。

### 9.3 实施中发现并一并修掉的第 4 个缺陷

评审阶段以为转让新票的 `source` 是 `TRANSFER`，落地时发现 **`TransferService` 写的是
`PURCHASE`**（`newTicketFor`，与 schema 注释「PURCHASE 购票 / TRANSFER 受让」相悖）。
若不改，报表侧的 `source NOT IN ('TRANSFER','COMPENSATE')` 对**真实运行时产生的数据无效**——
演示库反而是对的（生成脚本按规范写），线上会产生偏差，这类「演示对、线上错」最难查。
已改为 `SOURCE_TRANSFER`，并加常量 `Ticket.SOURCE_TRANSFER`。

> ⚠️ 历史数据未回填。本项目尚未上线，存量只有演示数据（已符合规范）。
> 若将来需要回填：按 `transfer_record` 的 `CLAIMED` 记录定位「同 `order_item_id`、
> 持有人 = `to_user_id`、`created_at` 晚于转让发起时间」的票，置 `source='TRANSFER'`。

### 9.4 验收（可复跑）

```bash
# 1. 口径回归：转让不增销量 / VIP 多次入场核销率 ≤100% / 净销售额 / 票种表覆盖未售票种
mvn -o -pl manzhan-api-c -am test -Dtest=ReportCaliberTest \
    -Dsurefire.failIfNoSpecifiedTests=false

# 2. 既有定时任务不被牵连
mvn -o -pl manzhan-api-c -am test -Dtest='EventFinishJobTest,OrderCompletedBatchJobTest' \
    -Dsurefire.failIfNoSpecifiedTests=false

# 3. 前端（本机 npm run build 恒失败，用这两条）
npx vue-tsc --noEmit -p tsconfig.json
npx eslint "src/views/dashboard/workplace/**/*.vue" src/api/report.ts

# 4. 安卓
./gradlew compileDebugKotlin --offline
```

### 9.5 明确没做的（留给 B1）

| 项 | 原因 |
|---|---|
| 票种表下钻到票券明细 | 票券列表接口目前只支持 `ticketNo` / `status`，没有 `ticketTypeId` 筛选；**不做假入口**（点进去白屏比置灰更糟） |
| RPT-02 核销报表的核销率 | 它的分子按 `verify_time` 圈、分母按全活动，语义是「区间核销进度」而非「转化率」；属于另一个页面，不在 B0 口径清单内，改动会影响报表页既有交互 |
| 销售日报的退款时间轴 | `salesDaily` 用 `order.created_at` 圈定是**类注释里明确「刻意保留」**的决策，改它要业务先裁决 |
| 推送 | 无任何 push SDK，见 §2.7 |
| 设备/进出场/渠道数据 | 见 §3 排除项 |


---

## 10. B1 实施记录（2026-10-27 已落地）

### 10.1 交付范围

| 层 | 内容 |
|---|---|
| 迁移 | `V2__field_event.sql`：`field_area` / `field_event` / `field_event_log` 三表 + DIR 2017 / MENU 2249 / BUTTON 2250~2254 + 四角色授权 |
| 后端 | `domain/field`（entity/mapper/service/model/error）+ `FieldEventController` 12 个端点；`AdminTodoService` 与 `MobileDashboardService` 接入计数 |
| PC | `/field/event` 列表（5 个页签 + 级别/类型/是否我相关）+ 详情抽屉（资料 + 照片 + 轨迹 + 按权限裁剪的动作）+ 写操作弹层 + 待办条新增「现场事件未完结」 |
| 安卓 | `FieldEventScreen`（列表/新建/详情/处理）+ 落盘草稿 + 现场工作台常驻「现场求助」入口 |
| 契约 | `API-CONTRACTS.md` 新增 `API-FIELD` 一节（状态机、幂等、错误码 41401~41409） |

顺带闭环了 B0 留下的两个坑：
- 票券列表新增 `ticketTypeId` 筛选 → 票种表现表的「已售 / 有效核销」现在可点击下钻；
- 票券列表从 URL 读 `eventId / ticketTypeId`，并用可关闭标签表达「这是下钻范围」。

### 10.2 三处刻意偏离需求文档

**① 状态 6 个，没有「已升级」**（文档 §5.2 列了 7 个）
`escalated` 做成标记 + `escalate_time`。理由：升级后工单仍在「处理中」，
若建模成状态，「升级后还能不能追加处理记录」「升级算不算终态」都没有答案，
状态机却会从 6 条边膨胀到 10 条。

**② `SAFETY`（人身安全）留枚举但不开放创建**
文档 §11 第 1 问权当默认按「不覆盖」处理（FEASIBILITY §6）。
`FieldEvent.ALLOWED_TYPES` 不含 SAFETY，传了返回 41403；
表里 `type` 列注释保留 SAFETY 以便将来开放时不必改表。

**③ 没做 `admin_event_scope`（活动级授权）**
按「发起人 / 被指派人」强制自见已经满足核销员边界（§2.6 的折中方案）。
活动级授权等出现「一个运营只管某一场」的真实诉求再做，不先建空表。

### 10.3 验证

```bash
# 1. 迁移：在独立空库上灌 V1 + V2，不碰开发库（也避免手改开发库后 Flyway 校验失败）
bash scripts/verify-migration.sh
#    期望：tables=3 / perm_buttons=5 / max_menu_id=2254

# 2. 领域测试（跑在 manzhan_ticket_verify 上，Flyway 关闭）
mvn -o -pl manzhan-api-admin -am test -Dtest=FieldEventServiceTest \
    -Dsurefire.failIfNoSpecifiedTests=false
#    4/4：创建幂等 / 状态机全链路 / 关闭与升级 / 可见范围裁剪

# 3. 两端上下文仍能启动（B0 回归，确认新域的扫描排除没把 C 端带崩）
mvn -o -pl manzhan-api-c -am test -Dtest=ReportCaliberTest \
    -Dsurefire.failIfNoSpecifiedTests=false
#    4/4
```

⚠️ **踩坑记录**：本地 profile 的 `driver-class-name` 是 `org.mariadb.jdbc.Driver`，
它**不认 `jdbc:mysql://` 前缀**。测试里覆盖 `spring.datasource.url` 时必须写
`jdbc:mariadb://`，否则编译期完全正常、启动时才炸「Driver claims to not accept jdbcUrl」。

### 10.4 已知缺口（明确未做，不是忘了）

| 项 | 现状 | 为什么现在不做 |
|---|---|---|
| ~~照片采集~~ | **2026-10-27 业务决定：不做**（需求原文亦为「可选照片」）。`photo_urls` 列与后端入参**保留但恒为 null**，两端展示块因 `v-if` 恒假而不渲染 | 已关闭，不再是待办。评审依据与将来重启的前置条件见 §10.5 |
| ~~设备标识 `device_id`~~ | **2026-10-27 已补齐**（安卓采集 + 两端详情展示 + 测试锁） | 见 §10.7 |
| PC 活动筛选器 | 列表是全局的（不分活动） | PC 已有 `event-filter` 组件可复用，但工单页还需要「按区域」筛选，等 `field_area` 有真实数据后一起做 |
| 推送通知 | 无 | 无任何 push SDK（§2.7）。首期靠列表刷新 + 待办红点；P1 事件由 PC 端人工通知 |
| 任务超时自动升级 | 只做「标红 + 超时页签」 | 自动升级涉及「升级给谁」，需要值班表，B2 与限流一起定 |
| 限流 / 异常放行 | 未做 | B2 / B3 |


---

### 10.5 照片采集：**已决定不做**（2026-10-27 业务决定，本节保留评审依据）

> **业务已决定 V2 不做现场照片采集。** 本节不再是「待办」，而是把决策依据固化下来 ——
> 若将来要重启，必须满足 §10.5-⑤ 的前置条件，不能直接照着 UI 开工。
>
> 顺带修正早先的一处表述错误：早先写「B1 先保证主链路可用，照片需单独设计」，
> 把原因归到「安卓要做选图压缩 + 断网策略」，这个判断**不完整**，也把一个可选项说成了缺口。

**① 需求原文是「可选照片」**（§5.2 创建字段列表）。不做采集不构成功能残缺 ——
工单的价值在「有人知道出事了 + 有人接单 + 有轨迹」，照片是增强项。

**② 照片真正不可替代的场景只有一类：**「看一眼就知道要不要去现场」
（扫码枪屏幕报错、指示灯、线缆松动、通道被占、指示牌倒了）。
反过来，排队人数用数字更准、票券状态系统里就有 —— 这些拍照片是退步。

**③ 三个卡点，且有代码证据：**

| 卡点 | 证据 |
|---|---|
| **唯一现成通道是匿名可读的** | `CommonController#upload` → `/api/public/file/{yyyyMM}/{uuid}`；`SecurityConfig:170` 把该前缀放进 `PUBLIC_FILE_WHITELIST` 并 `permitAll()`；`ImagePolicy.PUBLIC_BIZ_TYPES` 只含 `avatar/cover/banner`。现场照片走这条路只有两种结局：不加 bizType 则上传后读不出（404），加进白名单则**工单文字受 `adm:field:event:list` 保护、照片却谁拿到地址谁能看** |
| **三条合规问题未裁决** | 需求 §11 第 7 问原文：「现场照片、个人信息和儿童走失事件的保留期限、查看授权与删除流程是什么？」至今空白。漫展现场照必然大面积人脸，开始上传即永久留存，而**系统没有任何删除文件的接口** —— 届时「删掉这张」只能手工进服务器删文件 |
| **断网策略未定** | 需求 §5.2 要求断网可存本机草稿。文本草稿已落盘（`FieldDraftStore`），但照片是二进制：存相册 URI 还是字节？草稿清理时谁删副本？未定就做，会出现「草稿删了、相册里留着」的孤本 |

**④ 正确通道已经存在，不需要新建。** `FileStorage#presignedUrl` → `GET /api/admin/common/file/{objectKey}?expires=…&sign=…`，
服务 `signup` 证件材料与 `pass_apply` 通行证材料：HMAC 签名 + 短 TTL + `no-store` + 失败统一 404 + 每次签发留痕。
`ImagePolicy` 的注释原话：「敏感类型的正确访问路径是 `LocalFileController` 下发的短时效签名 URL，**不是**把地址写进图片列」。

> 🔴 **据此已修正 `V2__field_event.sql` 的列注释**：原文写「现场照片 URL 数组（COM-01 上传后回填）」，
> 这是把现场照片指向了错误的公开通道。现改为「**objectKey 数组（非 URL）**」，并在迁移里写明禁止匿名公开地址。
> 决策依据：该字段当前全为 `null`（无任何上传入口），且 V2 尚未在开发库执行（`flyway_schema_history` 无 v≥2 记录），
> 修正成本为零。验证库 `manzhan_ticket_verify` 需重建以消除 checksum 差异（`scripts/verify-migration.sh` 会自动 DROP+CREATE）。

**⑤ 若将来重启，前置条件（缺一不可）：**

1. 裁决三件事：**保留期限**（建议活动结束后 90 天）、**授权分级**（工单可见者 vs 额外权限；人身安全类单独控权，需求 §7 已要求）、**断网策略**。
2. 走签名通道（`presignedUrl`），**不得**走 `/api/public/file/**`；`photo_urls` 存 objectKey 而非 URL。
3. 🔴 **必须同步把 `field_event.photo_urls` 加进 `FileReferenceChecker` 的扫描清单**（`FileReferenceMapper` 当前完全没有 field_event 相关列）。否则孤儿文件清理任务会把这些照片判成「未被引用」并**批量删除** —— 这是个会静默丢数据、且过了很久才被发现的坑。
4. 前三件齐了，上传入口才是纯 UI 工作（PC 一个 `a-upload`、安卓 `PickVisualMedia` + 压缩）。

**⑥ 一句话：** 照片不是不能做，是**做之前必须先有一条受保护的读取路径**。
在 `photo_urls` 只能存进公开目录、且没有任何删除能力的前提下上线采集，
第一张带人脸的现场照就会变成一个无法撤回的合规敞口 —— 这比「工单少一张图」严重得多。

### 10.6 「不做照片采集」的依赖盘点（2026-10-27 全量 grep 结果）

**结论：零功能依赖。** 没有任何业务逻辑读照片做判断 —— 状态机、权限、幂等、SLA、
可见范围裁剪全部与照片无关。`FieldEventService#create` 对 `photoUrls` 是纯
`setPhotoUrls(cmd.photoUrls())` 透传，**无任何校验**；两端都是「有就显示、没有就隐藏」。

| 位置 | 性质 | 不做的后果 |
|---|---|---|
| `FieldEvent.java:95` / `FieldEventItem.java:35` | 实体与 VO 字段 | 恒为 null，无影响 |
| `FieldEventService.CreateCommand.photoUrls` / `:291` | 入参透传 | 恒为 null，无影响 |
| `FieldEventController.java:78,173` | 请求参数 | 恒为 null，无影响 |
| `V2__field_event.sql:72` | 列（已在上一轮改为 objectKey 语义） | 恒为 null，无影响 |
| PC `api/field.ts:60,153` | 类型定义 | 无影响 |
| PC `views/field/event/index.vue:179-191` + `:534` | 展示块（`v-if="photos.length"`）+ 解析函数 | **永不渲染**的死代码 |
| 安卓 `FieldEventDto.kt:35,107` | 仅 DTO 字段 | 安卓端**连展示块都没有**，是纯空字段 |

> **保留策略：后端字段留在原地，不做清理。** 理由：DB 列留着将来复用不必再改迁移（MySQL 删列亦有风险），
> 入参与 VO 字段的空转成本为零；而 PC 的展示块因 `v-if` 恒假，既不会报错也不会误导。
> 删除它们属于「为了整洁而改签名」——会牵动 `CreateCommand` 与三个调用点，
> 收益是 0，风险不是 0。**故一行代码都不动。**

**🔴 一处必须澄清，否则容易误伤：退款凭证是另一条链路，与现场照片无关。**

盘点到 `refund_apply.evidence_urls` 时发现了同样的「后端通、前端没接」，但它**不是**现场照片的同类项：

| | 现场照片 `field_event.photo_urls` | 退款凭证 `refund_apply.evidence_urls` |
|---|---|---|
| 提交端 | PC / 安卓（管理端） | 小程序（C 端用户） |
| 后端状态 | 完整（透传，无校验） | **完整且在用**：`RefundApplyService:165` 落库、`:242` 限 6 张、`RefundDetailView` 下发 |
| 孤儿清理 | ❌ **未覆盖**（见下） | ✅ 已覆盖（`FileReferenceChecker` 清单内） |
| 前端入口 | 两端都没有 | 小程序 `pages/order/detail.js:381` 提交时**只传 ticketIds/reasonType/reason，不传 evidenceUrls**；PC 退款详情页也不展示 |
| 结论 | 业务决定不做，字段留空 | **独立问题**：后端能力已建好，缺两端入口。要不要做是另一个决策，不该跟着照片采集一起被砍 |

> 换句话说：本次「不做照片采集」的范围仅限 `field_event.photo_urls`。
> 退款凭证缺入口是**存量缺口**，还没人做决策；把它一并算作「已放弃」是误读。

**🔴 一个将来会静默丢数据的坑（已记入 §10.5-⑤ 第 3 条）：**

`FileReferenceChecker` / `FileReferenceMapper` 的扫描清单里**完全没有 field_event 相关列**
（现有的 JSON 列只覆盖 `message.images`、`message_report.images`、`refund_apply.evidence_urls` 等）。
孤儿文件清理任务据此判定「文件是否仍被引用」，**未命中即视为孤儿并删除**。

所以：将来一旦开启照片上传而忘了在这一处补一行，清理任务会把现场照片全部判成孤儿批量删掉 ——
且这种删除是静默的，往往在「想回看某个投诉的证据」时才发现已经没了。现在不做上传，坑暂时踩不到；
这也是为什么它被写进「重启前置条件」而不是「已知缺口」。

### 10.7 `device_id` 补齐记录（2026-10-27 已落地）

**缺口原状**：`FieldEventController:80,173` 一直在接收 `deviceId`，`FieldEventItem` 也在下发，
PC 类型里也有这个字段 —— 但**安卓端从未采集**，所以这一列在生产里恒为 `null`。
这是本项目第三次遇到「字段通了但数据是空的」（前两次：`TransferService` 把受让票写成 `PURCHASE`、`phone_hash` 双域）。

**复用已有能力，不新建存储。** 排查发现两道现成设施：

- `SecureStore#deviceId()` —— 首次访问生成 UUID 并持久化（DataStore），与账号无关
- `SessionManager#deviceName()` —— `Xiaomi 14 / Android 15`，已做**纯 ASCII 清洗**
  （注释记录过实测崩溃：把 `·` 塞进 HTTP 头会让 OkHttp 抛 `Unexpected char 0xb7`，且抛在自己的线程上直接 FATAL）

**取值形态：`机型 / 系统#安装ID前8位`**，如 `Xiaomi 14 / Android 15#a1b2c3d4`。

| 只用一半为什么不行 | 后果 |
|---|---|
| 只传 UUID | 列注释写的是「现场定位问题机型用」。纯 UUID 只能回答「是不是同一台」，回答不了「**是不是这批机器都这样**」 |
| 只传机型 | 同一型号在场里可能有二十台，混成一个值就看不出「同一台机器反复报障」（那通常指向设备本身有问题，而非通病） |

**不用 `ANDROID_ID` / IMEI**：硬件标识属个人信息且需权限。自生成 UUID 与账号无关、换机即变，
足以支撑工单追溯且不越界；同一个值也经 `X-Device-Id` 头上报，可与会话记录对齐。

**长度**：`device_id` 是 `VARCHAR(64)`。机型截到 48 字符 + `#` + 8 位 = 57，留余量
（部分厂商的 `Build.MODEL` 相当长）。

**🔴 降级纪律**：取标识的整条链路（读 DataStore、取 `Build.MODEL`）包在 `runCatching` 里，
失败只记一条 warn、`deviceId` 传 null，**绝不阻断报障**。
「报不了障」比「不知道是哪台机器报的」严重得多 —— 这与照片采集卡的正是同一类判断。

**展示（补了采集却不展示，等于没补）**：

- PC 详情抽屉 `a-descriptions` 新增「报障设备」整行（`:span="2"`），等宽字体 ——
  机型段要横向扫读、`#` 后的 8 位要逐字符比对，比例字体下 `l/1/0/O` 几乎无法区分。
- 安卓详情面板新增一行 muted 元数据：`区域 · 级别 · 报障设备`，值为空时自动省略，
  不留「设备：—」这种充数的空行。

**测试锁**：`FieldEventServiceTest#创建幂等` 增加 `assertThat(first.deviceId()).isEqualTo("test-device")`。
断言的意义不在当下 —— 而是防止将来有人重构 `create` 时把它当无用参数删掉。

**改动文件**：

| 文件 | 改动 |
|---|---|
| `FieldEventViewModel.kt` | 新增 `deviceTag()`（复用 SessionManager）；`create` 时按需补 `deviceId`，`runCatching` 降级 |
| `FieldEventScreen.kt` | `DetailSheet` 新增元数据行（区域 · 级别 · 报障设备） |
| `views/field/event/index.vue` | 详情抽屉「报障设备」整行 + `.device-id` 等宽样式 |
| `FieldEventServiceTest.java` | 创建用例增加落库断言 |

**验证**：`FieldEventServiceTest + FieldControlServiceTest` 8/8 绿；安卓 `compileDebugKotlin` BUILD SUCCESSFUL；
前端 `vue-tsc` + `eslint` 0 错。

> ⚠️ **存量数据不会自动补**：修复前创建的历史工单 `device_id` 就是 null，没有回填来源
> （客户端当时没上报，事后无从推断）。这一点与 `source=TRANSFER` 的情况不同 ——
> 那个可以按 `transfer_record` 反推，这个不能。

## 11. B2 实施记录（2026-10-27 已落地）

### 11.1 两个待定项我取的默认值（请确认或推翻）

上一轮说 B2 卡两件事，这轮我按需求 §5.4 与 §11 取了默认值并做成**可配置/可回退**：

| 待定项 | 取的默认值 | 为什么这样取 | 怎么改 |
|---|---|---|---|
| **双人确认规则** | `scope=ALL` 且 `level ∈ {L2,L3}` 才要第二人 | 单入口 L1 提示不必惊动两个人 —— 什么都要两个人点，现场会随手抓一个人点确认，确认反而失去意义 | 判据在 `FieldControlService#create` 一处；`requireConfirmer` 已**快照落库**，改规则不影响历史指令 |
| **入口清单** | 不预置，改为**自建**：`/field/control` 页「入口配置」tab，运营自己录 | 场馆入口因活动而异，硬编码等于给每个活动造一条错误数据；`field_area` 表已在 V2 建好，补的是录入入口 | 有清单后可一次性导入（`POST /field/areas` 循环） |

> 若业务认为「全场 L1 也要双人确认」，改那一行判据即可，其余链路（含前端提示、41506 拦截）不用动。

### 11.2 交付范围

| 层 | 内容 |
|---|---|
| 迁移 | `V3__field_control.sql`：`field_control_order` / `field_control_ack` 两表 + MENU 2255 / BUTTON 2256~2262 + 三角色授权 |
| 后端 | `FieldControlService`（发起/确认/回报/解除/到期）+ `FieldAreaService` + `FieldControlController` 12 端点 + `FieldControlExpireJob`（每分钟） |
| PC | `/field/control`：进行中卡片 + 指令列表 + 发起弹层 + 详情抽屉（回执时间线 + 按权限裁剪的动作）+ 「入口配置」tab |
| 安卓 | `FieldControlScreen`：接收 → 确认收到 → 回报执行 → 现场解除。**不提供发起** |
| 契约 | `API-CONTRACTS.md` 新增 `API-FIELD-C`（状态机、双人确认判据、错误码 41501~41511） |

### 11.3 一条贯穿全局的文案纪律

**全站没有「已生效」这三个字。** 状态文案由服务端 `FieldControlItem.stateText` 单点给出，
两端只渲染该字段，不得按 `status` 二次拼装：

| 状态 | 服务端文案 |
|---|---|
| `ISSUED`（需确认） | 已发起 · 待第二人确认 |
| `ISSUED`（不需确认） | 已发起 · 待现场回报 |
| `CONFIRMED` | 已确认 · 待现场回报 |
| `EXECUTED` | 现场已回报执行 |
| `PARTIAL` / `FAILED` | 现场回报：部分执行 / 无法执行 |
| `RELEASED` | 已解除 |
| `EXPIRED` | **已到期（未解除，需复核）** |

为什么值得单独写一节：一条写着「已生效」但闸机没动的指令，会让现场按错误的容量判断放人。
这类功能的失败从来不是功能少，而是**说了一句系统其实不知道的话**。

### 11.4 安卓端为什么不做「发起」

发起要选范围（全场/入口）、级别、原因、计划时段 —— 手机上四步下去极易误触，
而误触的后果是「全场暂停入场」。现场真正需要的是「收到 → 执行 → 回报 → 解除」，
发起留给 PC 的负责人。**解除保留在手机**：拥堵缓解后等 PC 操作是来不及的。

### 11.5 验证

```bash
bash scripts/verify-migration.sh          # V1+V2+V3 → tables=5 / max_menu_id=2262
mvn -o -pl manzhan-api-admin -am test -Dtest='FieldEventServiceTest,FieldControlServiceTest' \
    -Dsurefire.failIfNoSpecifiedTests=false
#   8/8（事件 4 + 限流 4）
```

限流 4 个用例覆盖：发起判定与幂等 / 双人确认（自确认被拒、重复确认被拒）/
回报（未确认不能报执行、FAILED 必须写原因、重复回执幂等）/ 到期置位（已解除不被覆写）。

### 11.6 仍未做

| 项 | 说明 |
|---|---|
| 推送 | 无 SDK。指令靠列表刷新 + 待办红点；P1/限流类仍由 PC 人工通知 |
| 复盘 | 指令结束后没有「复盘记录」表单，审计靠 `admin_operation_log` + 回执时间线 |
| 设备控制 | 独立专项（§5.4 末段）：需命令签名、超时、断网降级、场馆安全审批 |
| 照片采集（B1 遗留） | 两端仍无选图上传入口 |
| B3 异常放行 | 需业务裁决 + 演练，暂不启动 |


---

## 12. 需求覆盖度盘点（2026-10-27）

对照 `MANAGEMENT-BOARD-V2-REQUIREMENTS.md` 全文 226 行逐条核。

### 12.1 逐章覆盖

| 需求章节 | 覆盖 | 说明 |
|---|---|---|
| §3 范围与不承诺项 | ✅ | 在场人数、设备在线率、一键控闸、渠道结算、用户画像一律未做 |
| §4.1 页面定位与筛选 | ⚠️ | 未另造看板 ✅ / 新鲜度与数据状态 ✅；**入口、票种筛选未接**（渠道无数据源） |
| §4.2 核心指标（7 项） | ✅ | 支付销售额、退款额、净销售额、订单数、售票数、库存四列、核销四指标全在；在场人数按需求不显示 |
| §4.3 图表与表格（7 项） | ⚠️ | 趋势/票种表/场次表/退款分析 ✅；**事件面板与限流状态未上看板**；趋势缺退款曲线；渠道表按需求不进入范围 |
| §4.4 待办与预警 | ⚠️ | 现有待办 ✅ / 事件待分派 ✅ / 数据链路异常 ✅；**库存阈值提醒未做**；审计查询缺时间与活动维 |
| §5.1 安卓首屏 | ⚠️ | 经营摘要、新鲜度 ✅；**事件与限流状态未上首屏** |
| §5.2 现场事件工单 | ⚠️ | 主体完整（含幂等、草稿、SLA、可见范围）；**「待同步」中间态未做**、**发起人补充信息未做**、照片已决定不做 |
| §5.3 异常核销快速处理 | ❌ | **整节基本未做**（详见 12.2-1） |
| §5.4 限流与入口协同 | ⚠️ | 发起/双人确认/回执/解除/到期全通；**「已送达」态、复盘、安卓人工联络入口未做** |
| §6 数据口径与刷新 | ✅ | `ReportCaliber` 单点；页面不可见暂停轮询（`LaunchedEffect` 驱动） |
| §7 权限安全审计 | ⚠️ | 权限点与审计 ✅；活动级授权已决策不做；异常放行的三个权限点未建（功能未做） |
| §8 接口与数据改造 | ⚠️ | 除「附件上传」（已决定不做）与「异常放行申请」（V2.1）外全部落地 |
| §9 交付阶段 | ⚠️ | V2.0-A 基本完成；V2.0-B 缺复盘；V2.1 未启动（待裁决） |
| §10 验收标准 | ⚠️ | 见 12.5 |
| §11 待评审 7 问 | ⚠️ | 已答 2 问（照片、SAFETY 覆盖），**5 问仍空白** |

### 12.2 真缺口（11 项，按影响排序）

| # | 需求条目 | 现状 | 成本 | 说明 |
|---|---|---|---|---|
| 1 | **§5.3 异常核销快速处理** | 核销失败页只有出错文案；**没有「查票」「发起求助」两个动作，没有异常处理记录，没有与工单关联** | 中 | 需求 §3 把「异常核销升级流程」列在本期范围内，是全文最大缺口 |
| 2 | **§4.3-6 PC 看板「现场事件面板」** | `/field/event` 是独立页；看板上只有待办条一个数字 | 小 | 需求 §4.1 原文「在现有 workplace 看板上增强，**不另造一套孤立看板**」——当前偏离了这句 |
| 3 | **§4.3-7 PC 看板「限流状态」** | `/field/control` 是独立页；看板上完全没有 | 小 | `GET /field/controls/active` 已在，缺一个卡片 |
| 4 | **§5.1 安卓首屏「事件与限流状态」** | 首屏只有经营指标 | 小 | 需求把这两项明确列进运营/超管首屏摘要 |
| 5 | **§4.4 库存阈值提醒** | 无。票种表有库存四列，但没有阈值配置与告警 | 中 | 需 `ticket_type.stock_alert_threshold` 列 + 迁移 + 提醒；需求要求「阈值由活动/票种配置，不以固定百分比硬编码」 |
| 6 | **§5.2「待同步」中间态** | 草稿落盘 ✅、幂等键 ✅、服务端确认后才出单号 ✅，但断网提交时用户看到的是失败提示，**不是「待同步」** | 中 | 需要本地待发队列 + 自动重试；需求 §10 明确要求「草稿、待同步、服务端已受理状态区分清楚」 |
| 7 | **§5.3-1 失败页三个动作** | 只有隐含的「重新扫码」 | 小 | 可拆出来先做，不必等整节 |
| 8 | **§4.3-1 趋势缺退款曲线** | `salesTrend` 只回 `time/salesAmount/orderCount` | 中 | 需后端补退款额分桶（按 `refund_time` 归集，与销售额不同轴，注释要写清） |
| 9 | **§5.2「发起人可补充信息」** | 发起人不能写处理记录（只有 assignee 或持 assign 者可写） | 小 | 设计上是刻意的（谁干活谁记录），但需求明写「发起人可补充信息」——需要区分「补充信息」与「处理记录」两种轨迹类型 |
| 10 | **§5.4「已送达」态 / 复盘 / 安卓人工联络入口** | 三者均无 | 中 | 「已送达」依赖推送通道；复盘需要表单设计；联络入口需要管理员手机号（涉及隐私，要单独裁决） |
| 11 | **§4.4 审计查询缺时间与活动维** | `system/op-log` 只有「操作人 / 模块 / 结果」三个筛选 | 小 | 需求要求「按活动、时间、操作者、状态查询」；活动维还取决于 `admin_operation_log` 是否记 `event_id` |

### 12.3 已决策不做（均有文档依据）

| 项 | 依据 |
|---|---|
| 现场照片采集 | §10.5 / §10.6（业务决定 2026-10-27） |
| `SAFETY`（人身安全）类型开放 | §10.2（需求 §11-1 的默认处理） |
| 活动级授权 `admin_event_scope` | §10.2（按发起人/被指派人自见已覆盖核销员边界） |
| 当前在场人数 | 需求 §3、§4.2-7 本身要求「默认不显示」 |
| 渠道对账表 | 需求 §4.3-5 自身标注为候选，且 `order.source` 只有 `MINIAPP` 一个值 |
| 设备控制 / 闸机接管 | 需求 §5.4 末段列为后续专项 |
| 人工放行 | 需求 §5.3-3、§9-V2.1 要求先专项评审 |
| 推送通知 | 工程无任何 push SDK（§2.7）；事件变更通知、限流到期提醒均受此限 |

### 12.4 仍待业务裁决（需求 §11 的 5 个空白项）

1. 现场负责人是否就用 `OPERATOR`？活动期间是否配值班表？（影响 P1 事件的「升级给谁」）
2. 限流哪些情况必须双人确认？（当前取默认：全场 + L2/L3，见 §11.1）
3. 是否确有需要「异常人工放行」的场景？条件、次数、复核人是什么？
4. 是否已有闸机出场记录 / 设备心跳 / 排队数据 / 渠道结算数据？
5. 是否需要定义 P1/P2/P3 响应时限与夜间升级联系人？（当前只配了 P1 = 5 分钟）

### 12.5 三处「做偏了」（不是没做，是不一致）

| 项 | 现状 | 是否需要改 |
|---|---|---|
| 权限点命名 | 实现用 `adm:field:event:*`，需求 §7 建议 `adm:field-event:*` | 不改。仓库既有风格是分段冒号（`adm:verify:*`、`adm:dashboard:*`），需求原文亦标注「最终编码与现有 RBAC 一起评审」 |
| 状态数 | 实现 6 态，需求列 7 态（含「已升级」） | 不改。`escalated` 作标记，理由见 §10.2 |
| `confirm` 缺身份校验 | 只要持 `adm:field:event:handle` 就能确认任何单（`handle` 有 assignee 校验，`confirm` 没有） | **建议补**：需求语义是「待发起人确认」。属一行校验的小改动，未做是因为要先确认「发起人离职/不在场时谁能代确认」 |

### 12.6 建议顺序

按「需求意图未达成」优先于「功能缺失」：

1. **看板/首屏接三个状态**（12.2 的 #2 #3 #4）—— 同一件事、共用现成接口、成本最小，
   且直接补上需求 §4.1 反复强调的「不要另一套孤立看板」。
2. **异常核销失败页的三个动作**（#7，再展开到 #1）—— 现场最高频的痛点。
3. 库存阈值（#5）、待同步态（#6）。
4. 其余按需。
