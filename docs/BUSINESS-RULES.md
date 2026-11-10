# 漫展票务项目 业务规则与状态机文档（BUSINESS-RULES）

> 🔴 **本文是「设计基线」，不是现状报告。** 本文 §10.1/§10.2 是参数的**权威登记册**（已全量冻结），引用时优先级最高。
> **现状（2026-11-11 复测）**：定时 12/14 落地、支付 SDK 已接入、退款审批人分离已落地并实测；下方历史完成度百分比为 2026-10-12 快照，**不得作为现状引用**
> → 实测数据见 [`ROADMAP-AND-STATUS.md §四`](ROADMAP-AND-STATUS.md)
>
> **本文与现状的已知差异（2026-11-11 复测）**：
>
> | 项 | 本文 | 实测 |
> |---|---|---|
> | §2 状态机（7 个） | 完整定义 | 🟡 **代码已实现**（幂等、乐观锁、dedup_key 设计到位）；`e4210f5` 后 3 条高危流转已激活，其余仍不触发 |
> | §9 定时任务（14 个） | api-c 8 + admin 6 | ✅ **12/14 已落地**（有效 `@Scheduled` = 12；剩 `order-pay-query` / `signup-notify` 阻塞外部资质） |
> | §9 分布式锁 | `biz:lock:job:{任务名}` | ✅ **已启用**（`JobLockGuard`，`e4210f5` 落地，锁 key 统一） |
> | 状态流转（生产不触发） | — | ✅ prod/remote 已随 `manzhan.job.enabled=true` 触发；**local/demo 仍关闭**，演示环境会停在 REFUNDING 等中间态，属档位设计 |
> | `StockService.reconcile()` | 库存对账 | ✅ **已被 `stock-reconcile` 任务调用**（`e4210f5`），不再是"半落地" |
> | 未闭环 TODO | — | 🟡 3 处：`AdminRoleService:150`（权限缓存）、`EventService:131`（关联订单拒绝）、`SensitiveWordService:289` |
>
> ⚠️ **最严重的连带后果**：过期票券仍可被核销 = **直接资损**。
> ⚠️ **参数口径陷阱**：`pass.type` **7 值**（COSER_FREE/OFFICIAL_PHOTOGRAPHER/STAFF/EXHIBITOR/PARTNER/GUEST/PRESS），
> 但 `pass_apply.pass_type` **只2 值**（其余 5 类主办方直接发放、不产生申请记录）；`pass.status` **3 值无 USED**
> （核验只认身份不改状态，BR-PASS-008），**不可复用 ticket 的六值**。
>
> ---
>
> 版本：v1.0 ｜ 日期：2026-09-28 ｜ 项目代号：`manzhan_ticket`
> 上游文档：`docs/PRD.md`（C 端小程序 PRD，v1.1）、`docs/PRD.md（管理端篇）`（管理端 PRD，v1.0）、`docs/ARCHITECTURE.md`（架构设计，v1.0）
> 文档定位：把 PRD 的功能需求**下沉为可直接编码的规则细则**（状态机、判定条件、提示文案、错误码、口径公式、边界处理）

---

## 1. 文档信息

### 1.1 版本与关系

| 项 | 内容 |
|---|---|
| 文档名称 | 漫展票务项目 业务规则与状态机文档 |
| 版本 | **v1.0** |
| 撰写日期 | 2026-09-28 |
| 文档语言 | 中文 |
| 上游文档 | `PRD.md`（需求编号 SYS / TIC / SIG / ME）、`PRD.md（管理端篇）`（需求编号 ADM-A ~ ADM-M）、`ARCHITECTURE.md`（服务划分 / 表写入归属 / Redis 前缀 / 定时任务归属） |
| 实施约束来源 | 本轮已确认的 11 项产品决策（见 1.3） |
| 术语基线 | 实体名、状态枚举、接口路径、Redis key 前缀一律沿用上述三份文档，**不另起一套** |

### 1.2 规则编号规范

| 前缀 | 含义 | 覆盖范围 | 对应 PRD 需求 |
|---|---|---|---|
| `BR-BUY-nnn` | 购票与下单 | 实名校验、限购、库存校验、开售校验、按天购票、加购与直购 | TIC-006 ~ TIC-012、ME-012 |
| `BR-STK-nnn` | 库存 | Redis 预扣、DB 最终一致、锁库存、释放、管理端调库存 | TIC-008/009、ADM-D03 |
| `BR-PAY-nnn` | 支付 | 统一下单、回调幂等、乱序、金额一致性、超时关单、出票 | TIC-010/011、ADM-E06 |
| `BR-VER-nnn` | 核销 | 核销校验清单、入场次数逻辑、撤销核销、异常核销 | ME-005、ADM-G01 ~ G06 |
| `BR-REF-nnn` | 退款 | 可退条件、两级审批、部分退款、金额计算、库存回滚、重试 | ME-013、ADM-E04、ADM-M03 |
| `BR-PASS-nnn` | 通行证 | 三类凭证申请条件、审核、有效期、核验方式、与门票关系、**不可转让** | ME-009 |
| `BR-SIG-nnn` | 报名 | 报名窗口、材料必填、审核流转、退回重提次数、现场签到 | SIG-004 ~ SIG-008、ADM-H01 ~ H07 |
| `BR-MSG-nnn` | 留言与转让 | 交易类内容拦截、审核流转、举报、官方转让全流程 | TIC-013、ME-012、ADM-I01 ~ I05、ADM-F05 |
| `BR-RN-nnn` | 实名与限购 | 证件号校验、脱敏、限购维度与计数口径、额度释放 | ME-008、SYS 权限、ADM-J01 ~ J06 |

> 编号规则：`BR-{分组}-{三位序号}`，序号连续且不复用；规则变更时**追加编号并标注 `（替代 BR-XXX-nnn）`**，不修改历史编号语义。

### 1.3 生效的硬约束（不可违反）

| # | 约束 | 规则文档落点 |
|---|---|---|
| 1 | 单体主办方自营，**无多租户**，不出现 `tenant_id` | 全篇 |
| 2 | 购票与核销入场**强制实名**；限购按**身份证**累计；每单上限可配置 | BR-BUY-001、BR-RN-004 |
| 3 | 留言板为**纯社区展示，禁止交易类内容**；命中拦截词即拦截或转人工审核；**转让不走留言板** | BR-MSG-001 ~ BR-MSG-005 |
| 4 | 通行证 `type` **七值**：`COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` / `STAFF` / `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS`；**持有通行证一律免门票**（入场凭实体通行证）；**通行证本身不是多次入场凭证**（入场次数由实体证线下管理） | BR-PASS-001、BR-PASS-009 |
| 5 | 多次入场是 **VIP 票种特权**：`ticket_type.entry_limit`（普通=1，VIP=N），`ticket.used_count` 累加 | BR-VER-005、BR-VER-006 |
| 6 | **不支持自助退票**：用户仅可提交退票申请，后台「客服初审 + 财务复核」两级审批后原路退回 | BR-REF-001 ~ BR-REF-006 |
| 7 | **本期不做积分**：规则文档中不得出现积分体系相关规则 | 全篇（已排除） |
| 8 | **本期不做黑卡会员** | 全篇 |
| 9 | 全新自建，无线下票务/ERP，**不做实体票认证** | 全篇 |
| 10 | C 端底部导航 **3 项**：购票 / 报名 / 我的 | 权限矩阵（第 8 章） |
| 11 | 核销**不做离线降级**（仅弱网提示 + 手工输码兜底）；管理员登录仅账号+密码+图形验证码；独立「核销员」角色**无撤销核销权限**（撤销归超管/运营） | BR-VER-011、BR-VER-012、权限矩阵 |

### 1.4 实现落点约定（据 `ARCHITECTURE.md`）

| 规则域 | 唯一实现入口 | 说明 |
|---|---|---|
| 库存增减 | `manzhan-domain` 的 `StockService` | 禁止任何直接 `UPDATE ticket_type SET stock=...`；必须写 `stock_adjust_log` |
| 订单状态 | `OrderStateMachine` | 非法流转直接抛异常；支付回调必须幂等 |
| 票券核销 | `VerifyService` | 加分布式锁 `biz:lock:ticket:verify:{ticketId}` |
| 退款状态 | `RefundService` | 含微信退款 API 调用与状态机流转 |
| Redis key | `c:`（C 端独占）/ `admin:`（管理端独占）/ `biz:`（跨端共享业务数据） | `biz:` 只允许经 `manzhan-domain` 工具类读写 |

---

## 2. 状态机总览

### 2.1 订单 `order.status`

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAY : 创建订单/锁库存
    PENDING_PAY --> PAID : 支付回调成功
    PENDING_PAY --> CLOSED : 超时关单/用户取消/管理端关单
    PAID --> REFUND_APPLYING : 用户提交退票申请
    REFUND_APPLYING --> PAID : 驳回/用户撤回/部分退款完成
    REFUND_APPLYING --> REFUNDED : 财务复核通过且微信退款成功(全额)
    PAID --> COMPLETED : 票券全部核销/活动结束批次置完成
    CLOSED --> [*]
    REFUNDED --> [*]
    COMPLETED --> [*]
```

### 2.2 票券 `ticket.status`

```mermaid
stateDiagram-v2
    [*] --> UNUSED : 支付成功出票
    UNUSED --> UNUSED : VIP票核销一次(未达入场上限)
    UNUSED --> USED : 核销成功(普通票首次/VIP达上限)
    UNUSED --> EXPIRED : 场次有效期届满
    UNUSED --> VOIDED : 退款成功作废 / 管理端人工作废
    UNUSED --> TRANSFERRING : 发起官方转让
    TRANSFERRING --> TRANSFERRED : 被领取(原票券标记为已转出)
    TRANSFERRING --> UNUSED : 转让取消/转让超时
    USED --> UNUSED : 撤销核销(仅超管/运营)
    USED --> [*]
    EXPIRED --> [*]
    VOIDED --> [*]
    TRANSFERRED --> [*]
```

### 2.3 退款申请 `refund_apply.status`

```mermaid
stateDiagram-v2
    [*] --> APPLIED : 用户提交退票申请
    APPLIED --> FIRST_APPROVED : 客服/运营初审通过
    APPLIED --> REJECTED : 初审驳回/用户撤回
    APPLIED --> APPROVED : 小额免复核直通(可配置)
    FIRST_APPROVED --> APPROVED : 财务复核通过
    FIRST_APPROVED --> REJECTED : 财务驳回
    APPROVED --> REFUNDING : 调用微信退款API
    REFUNDING --> REFUNDED : 微信退款成功
    REFUNDING --> REFUNDING : 退款失败重试中(未耗尽)
    REFUNDING --> FAILED : 微信退款重试耗尽
    FAILED --> REFUNDING : 人工重试
    FAILED --> REJECTED : 人工判定放弃
    REFUNDED --> [*]
    REJECTED --> [*]
```

> `REFUNDED` = **成功终态**；`REJECTED` = **放弃终态**；`FAILED` = **待人工介入的中间态**（非终态，可回 `REFUNDING` 重试或降级 `REJECTED`）。

### 2.4 报名记录 `signup_record.status`

```mermaid
stateDiagram-v2
    [*] --> PENDING : 用户提交报名
    PENDING --> APPROVED : 审核通过
    PENDING --> RETURNED : 退回(必填意见)
    PENDING --> REJECTED : 未通过(必填意见)
    RETURNED --> PENDING : 用户重新提交(限次)
    APPROVED --> [*]
    REJECTED --> [*]
```

### 2.5 活动 `event.status`

```mermaid
stateDiagram-v2
    [*] --> DRAFT : 创建活动
    DRAFT --> PENDING_REVIEW : 提交审核
    PENDING_REVIEW --> DRAFT : 审核驳回
    PENDING_REVIEW --> ON_SALE : 审核通过并上架
    DRAFT --> ON_SALE : 免审直接上架(可配置)
    ON_SALE --> OFF_SHELF : 手动下架
    OFF_SHELF --> ON_SALE : 重新上架
    ON_SALE --> FINISHED : 活动结束时间到达
    OFF_SHELF --> FINISHED : 活动结束时间到达
    FINISHED --> [*]
```

### 2.6 通行证 `pass.status`（**独立三值枚举，不复用 `ticket.status`**）

```mermaid
stateDiagram-v2
    [*] --> UNUSED : 资质审核通过并发放
    UNUSED --> EXPIRED : 超出有效期
    UNUSED --> VOIDED : 管理端吊销(作废)
    EXPIRED --> [*]
    VOIDED --> [*]
```

> **通行证不可转让**（用户已裁决）：无 `TRANSFERRING` / `TRANSFERRED` 状态，也不存在任何转让入口。`pass.status` 为**独立三值**：`UNUSED` / `EXPIRED` / `VOIDED`。
>
> **`USED` 已删除（2026-09-29 裁决）**：通行证核验的职责是**确认持证人身份**（人证一致性），**不改变通行证生命周期状态**，因此原 `USED`（已核验）成为**永远不可达的死状态**，予以删除。核验痕迹由 `verify_count` / `first_verify_time` / `last_verify_time` / `last_verify_admin_id` 四个字段承载 —— 这与 `ARCHITECTURE.md（数据模型篇）` §5.4.3 原本就写明的「**核验与否不改变生命周期状态**（故不设 `verify_status`）」完全一致，本次裁决只是清掉了与之矛盾的残留枚举值。
>
> **历史记录口径提示**：本文档下游的裁决记录（`D-08`、`C-3`、附录「枚举扩展汇总」等）此前曾出现「`pass.status` 独立四值」表述，与本节三值口径矛盾。**该等残留已于 2026-10-06 全部订正为三值**（D-08 / C-3 / 枚举扩展汇总 / 枚举扩展需下游同步 四处，另含 §3.6.1 核心定性一句与 §3.6.2 流转矩阵三行），现全文口径统一为：**独立三值 `UNUSED` / `EXPIRED` / `VOIDED`**。

### 2.7 转让记录 `transfer_record.status`（**已裁决 2026-09-29，见 D-15**）

```mermaid
stateDiagram-v2
    [*] --> PENDING : 发起转让
    PENDING --> CLAIMED : 领取成功
    PENDING --> CANCELLED : 发起人取消
    PENDING --> EXPIRED : 超过转让有效期
    CLAIMED --> [*]
    CANCELLED --> [*]
    EXPIRED --> [*]
```

> `transfer_record.status` 采用 `PENDING` / `CLAIMED` / `CANCELLED` / `EXPIRED` **四值，已冻结（2026-09-29，见 D-15）**。适用范围**仅门票**结。

---

## 3. 逐个状态机明细

### 3.1 订单状态机 `order.status`

#### 3.1.1 状态枚举

| 状态码 | 中文名 | 含义 | C 端展示 Tab（ME-003/ME-006） |
|---|---|---|---|
| `PENDING_PAY` | 待支付 | 订单已创建、库存已锁定，等待支付 | 待支付 |
| `PAID` | 已支付 | 支付成功已出票，可核销；未全部核销或未全部退款 | 处理中 |
| `CLOSED` | 已关闭 | 超时/取消/管理端关单，库存已释放 | 已完成（终态归档） |
| `REFUND_APPLYING` | 退款申请中 | 存在进行中的退款申请（不论全额/部分） | 售后 |
| `REFUNDED` | 已退款 | 订单下所有票券均已退款成功（全额退款） | 售后 |
| `COMPLETED` | 已完成 | 票券全部核销，或活动结束由定时任务批次置完成 | 已完成 |

#### 3.1.2 流转矩阵

| 当前状态 | 目标状态 | 触发动作 | 触发方 | 前置条件 | 副作用 |
|---|---|---|---|---|---|
| `PENDING_PAY` | `PAID` | 微信支付回调成功 | 系统（`/api/pay/notify`） | ①回调验签通过；②`payment_record` 按 `transaction_id` 未处理过；③回调金额 = 订单应付金额（分）；④订单当前为 `PENDING_PAY` | 写 `payment_record`；批量出票（`ticket.status=UNUSED`）；写操作日志；库存由「锁定」转「已售」；推送订阅消息（可配置） |
| `PENDING_PAY` | `CLOSED` | 超时关单 | 系统定时任务 | `now - order.created_at > pay_timeout_minutes` 且仍为 `PENDING_PAY` | 释放锁定库存；写操作日志；幂等（重复关单直接返回） |
| `PENDING_PAY` | `CLOSED` | 用户主动取消 | C 端 | 订单归属当前用户且为 `PENDING_PAY` | 释放锁定库存；写操作日志 |
| `PENDING_PAY` | `CLOSED` | 管理端关闭订单 | 管理端（`POST /api/admin/order/{id}/close`） | 订单为 `PENDING_PAY`；必填关单原因 | 释放锁定库存；写 `admin_operation_log` |
| `PAID` | `REFUND_APPLYING` | 用户提交退票申请 | C 端 | 见 BR-REF-002 全部通过 | 生成 `refund_apply(status=APPLIED)`；写操作日志 |
| `PAID` | `COMPLETED` | 票券全部终态化 | 系统（核销动作副作用） | 该订单下所有 `ticket.status ∈ {USED, EXPIRED, VOIDED, TRANSFERRED}`（**即无 `UNUSED`/`TRANSFERRING`**） | 写操作日志 |
| `PAID` | `COMPLETED` | 活动结束批次置完成 | 系统定时任务 | 活动已 `FINISHED` 且订单为 `PAID` | 未核销票券置 `EXPIRED`；写操作日志 |
| `REFUND_APPLYING` | `PAID` | 驳回（初审或复核） | 管理端 | 退款申请被驳回，或用户撤回 | 写 `admin_operation_log`；推送订阅消息告知用户 |
| `REFUND_APPLYING` | `PAID` | 部分退款完成 | 系统 | 该订单仍有**已核销票券**或**未发起退款的票券** | 仅累计 `order.refunded_amount`，订单状态回 `PAID` |
| `REFUND_APPLYING` | `REFUNDED` | 全额退款完成 | 系统 | 订单下所有票券均退款成功且**无已核销票券** | 相关票券置 **`VOIDED`**（`void_reason=REFUND`）；按规则回滚库存；写退款流水 + 操作日志 |
| `CLOSED` / `REFUNDED` / `COMPLETED` | — | 任何流转 | 任何方 | — | **终态，禁止任何流转**（含管理端） |

#### 3.1.3 非法流转处理

| 非法场景 | 处理 | 提示文案 | 错误码 |
|---|---|---|---|
| 对 `CLOSED` 订单发起支付 | 拒绝 | 「订单已关闭，无法支付」 | `40201` |
| 对 `PAID` 订单重复支付 | 拒绝（幂等返回原结果） | 「该订单已完成支付」 | `40202` |
| 管理端关闭 `PAID`/`REFUND_*` 订单 | 拒绝 | 「已支付订单不可直接关闭，请走退款流程」 | `40203` |
| `REFUNDED` 订单再次发起退款 | 拒绝 | 「该订单已完成退款」 | `40204` |
| 订单状态回退（如 `PAID → PENDING_PAY`） | 拒绝并抛异常 | （内部异常，日志告警） | `40205` |

> **实现要求**：所有订单状态变更必须经 `OrderStateMachine.transit(orderId, from, to, operator)`，非法流转抛 `IllegalStateTransitionException`，由统一异常处理器转为业务错误码。

---

### 3.2 票券状态机 `ticket.status`

#### 3.2.1 状态枚举

| 状态码 | 中文名 | 含义 | C 端票券 Tab（ME-004） |
|---|---|---|---|
| `UNUSED` | 待使用 | 已出票未核销；VIP 票在未达入场上限前**保持此状态** | 待使用 |
| `USED` | 已使用 | 普通票已核销 / VIP 票已核销且达入场上限 | 已使用 |
| `EXPIRED` | 已失效 | **仅**场次有效期届满的自然失效（不含退款/人工作废） | 已失效 |
| `VOIDED` | 已作废 | 被强制终止（退款成功 `void_reason=REFUND` / 管理端人工 `void_reason=ADMIN_VOID`），不可入场、不可转让 | 已失效（作废） |
| `TRANSFERRING` | 转让中 | 已发起官方转让，等待领取 | 转让中 |
| `TRANSFERRED` | 已转让 | 该票券已完成转出，归属已变更至受让人 | 已转让 |

> `ticket.used_count`（已入场次数）与 `ticket_type.entry_limit`（入场次数上限）为**独立字段**，不参与 `status` 枚举。仅当 `used_count >= entry_limit` 时 `status` 才由 `UNUSED` 转 `USED`。
>
> **`EXPIRED` 与 `VOIDED` 的语义边界（最终裁决）**：`status` 回答「**是否作废**」，`void_reason` 回答「**为何作废**」。`EXPIRED` = 时间到了自然失效；`VOIDED` = 被系统或人工强制终止。两者**均不可核销**。

#### 3.2.2 流转矩阵

| 当前状态 | 目标状态 | 触发动作 | 触发方 | 前置条件 | 副作用 |
|---|---|---|---|---|---|
| — | `UNUSED` | 支付成功出票 | 系统 | 订单 `PENDING_PAY → PAID` | 生成唯一票券码 + 二维码（含 HMAC 签名）；`used_count=0`；绑定 `user_id` / `event_id` / `session_id` / `ticket_type_id` |
| `UNUSED` | `UNUSED` | 核销一次（VIP 未达上限） | 管理端 `VerifyService` | 见 BR-VER-005：`entry_limit > 1` 且 `used_count + 1 < entry_limit` | `used_count += 1`；写 `verify_record`（标记第 N 次入场）；写操作日志 |
| `UNUSED` | `USED` | 核销成功 | 管理端 `VerifyService` | 普通票首次核销，或 VIP `used_count + 1 >= entry_limit` | `used_count += 1`；`status=USED`；`used_at=now`；写 `verify_record` |
| `UNUSED` | `EXPIRED` | 场次有效期届满 | 系统定时任务 | `session.end_time < now` 且状态为 `UNUSED` | 写过期日志；限购额度**不释放**（见 BR-RN-007） |
| `UNUSED` | `VOIDED` | 退款成功作废 | 系统（退款副作用） | 该票券所属退款申请 `REFUNDED` | 记录 `void_reason=REFUND`；该票券不可再核销、不可转让 |
| `UNUSED` | `VOIDED` | 管理端人工作废 | 管理端（`ADM-F04`） | 票券非 `USED`；必填原因；二次确认 | 记录 `void_reason=ADMIN_VOID`；写 `admin_operation_log` |
| `UNUSED` | `TRANSFERRING` | 发起官方转让 | C 端 | 见 BR-MSG-010 全部通过（**仅门票**） | 生成 `transfer_record(status=PENDING)`；原票券二维码临时冻结（不可核销） |
| `TRANSFERRING` | `TRANSFERRED` | 被领取 | C 端 | 见 BR-MSG-011（领取人已登录 + 已实名；非发起人本人；票券未过期） | 原票券 `status=TRANSFERRED`（归档留痕）；**新建一张 `UNUSED` 票券**归属领取人、新票券码；`used_count` 继承原值 |
| `TRANSFERRING` | `UNUSED` | 取消转让 | C 端发起人 | `transfer_record.status=PENDING` | `transfer_record.status=CANCELLED`；原二维码解冻恢复可核销 |
| `TRANSFERRING` | `UNUSED` | 转让超时 | 系统定时任务 | `now - transfer.created_at > transfer_expire_hours` | `transfer_record.status=EXPIRED`；原二维码解冻 |
| `USED` | `UNUSED` | 撤销核销 | 管理端 | 见 BR-VER-011 | `used_count -= 1`；`verify_record` 追加撤销信息；原核销记录不删除 |

#### 3.2.3 非法流转处理

| 非法场景 | 处理 | 提示文案 | 错误码 |
|---|---|---|---|
| 核销 `USED` 票券 | 拒绝 | 「该票券已于 {核销时间} 核销」 | `40501` |
| 核销 `EXPIRED` 票券（自然失效） | 拒绝 | 「该票券已失效，无法核销」 | `40502` |
| 核销 `VOIDED` 票券（通用作废） | 拒绝 | 「该票券已作废，无法核销」 | `40520` |
| 核销 `VOIDED` 票券（`void_reason=REFUND`，更具体文案优先） | 拒绝 | 「该票券已退款作废，无法核销」 | `40504` |
| 核销 `TRANSFERRING` 票券 | 拒绝 | 「该票券正在转让中，暂不可核销」 | `40503` |
| 对 `TRANSFERRED` 票券核销 | 拒绝 | 「该票券已转让，请核销受让人的新票券」 | `40505` |
| 撤销核销后二次撤销（`used_count=0`） | 拒绝 | 「该票券未处于已核销状态」 | `40506` |
| 对 `VOIDED` 票券发起转让 | 拒绝 | 「该票券已作废，无法转让」 | `40521` |

> **文案与错误码映射规则**：`VOIDED` 统一走 `40520`；当 `void_reason=REFUND` 时改用更具体的 `40504`。两者提示文案都属「已作废」语义，不得再复用 `EXPIRED` 的「已失效」文案。

---

### 3.3 退款申请状态机 `refund_apply.status`

#### 3.3.1 状态枚举

| 状态码 | 中文名 | 含义 | 责任角色 |
|---|---|---|---|
| `APPLIED` | 待初审 | 用户已提交，等待客服/运营初审 | 运营 / 客服（`adm:refund:first-review`） |
| `FIRST_APPROVED` | 待复核 | 初审通过，等待财务复核 | 财务（`adm:refund:final-review`） |
| `APPROVED` | 待退款 | 复核通过，等待系统调用微信退款 API | 系统 |
| `REFUNDING` | 退款中 | 已发起微信退款，等待结果（**重试未耗尽时**停留此态） | 系统 |
| `FAILED` | 退款失败 | 微信退款 API **重试耗尽**，待人工介入；可人工重试回 `REFUNDING`，或降级 `REJECTED` | 财务（`adm:refund:final-review`） |
| `REFUNDED` | 已退款 | 微信退款成功（**成功终态**） | —（终态） |
| `REJECTED` | 已驳回 | 初审/复核驳回，或用户撤回，或退款失败人工判定放弃（**放弃终态**） | —（终态） |

#### 3.3.2 流转矩阵

| 当前状态 | 目标状态 | 触发动作 | 触发方 | 前置条件 | 副作用 |
|---|---|---|---|---|---|
| — | `APPLIED` | 提交退票申请 | C 端 | 见 BR-REF-002 | 生成申请单，冻结关联票券（不可核销、不可转让） |
| `APPLIED` | `FIRST_APPROVED` | 初审通过 | 管理端 | 有 `adm:refund:first-review` 权限 | 记录审批人与意见；写 `admin_operation_log` |
| `APPLIED` | `APPROVED` | 小额免复核直通 | 系统/管理端 | 退款金额 ≤ `refund.auto_approve_amount`（**可配置，默认 0 元 = 关闭直通**） | 同上 |
| `APPLIED` | `REJECTED` | 初审驳回 | 管理端 | 必填驳回原因 | 解冻票券；订阅消息通知；写操作日志 |
| `APPLIED` | `REJECTED` | 用户撤回 | C 端 | 申请归属当前用户且为 `APPLIED` | 解冻票券 |
| `FIRST_APPROVED` | `APPROVED` | 财务复核通过 | 管理端 | 有 `adm:refund:final-review` 权限 | 记录审批人与意见；写操作日志 |
| `FIRST_APPROVED` | `REJECTED` | 财务驳回 | 管理端 | 必填驳回原因 | 解冻票券；通知用户；写操作日志 |
| `APPROVED` | `REFUNDING` | 发起微信退款 | 系统（`RefundService`） | 微信退款 API 调用已发出 | 写 `out_refund_no`；累加 `retry_count` |
| `REFUNDING` | `REFUNDED` | 微信退款成功 | 系统（退款回调/主动查单） | 微信返回 `SUCCESS` | 票券置 **`VOIDED`**（`void_reason=REFUND`）；库存回滚（BR-REF-023）；写退款流水；订单状态按 BR-REF-007 判定；通知用户 |
| `REFUNDING` | `REFUNDING` | 退款失败重试（未耗尽） | 系统定时任务 | 微信返回失败且 `retry_count < refund_max_retry`（**默认 3**） | `retry_count += 1`；记录 `fail_reason`；告警 |
| `REFUNDING` | `FAILED` | 微信退款重试耗尽 | 系统定时任务 | `retry_count >= refund_max_retry`（**默认 3**） | 置 `FAILED`；写 `fail_reason`；**进入管理端「退款失败待处理」待办视图**；触发告警 |
| `FAILED` | `REFUNDING` | 人工重试 | 管理端（财务） | 有 `adm:refund:final-review` 权限；已排查失败原因 | 重置 `retry_count=0`；重新调用微信退款 API |
| `FAILED` | `REJECTED` | 人工判定放弃 | 管理端（财务） | 有 `adm:refund:final-review` 权限；**必填原因** | 记录终止原因；告警；**需人工线下退款处理**；写 `admin_operation_log`；解冻票券 |

#### 3.3.3 关键规则补充

| 项 | 规则 |
|---|---|
| 状态不可逆（除重试） | 除 `REFUNDING → REFUNDING`（未耗尽重试）与 `FAILED → REFUNDING`（人工重试）外，其余流转**严格单向**，禁止回退（与 ADM-E04「状态机不可逆」一致） |
| 幂等 | 同一 `order_id` 在同一时刻**最多存在 1 条非终态**（`APPLIED`/`FIRST_APPROVED`/`APPROVED`/`REFUNDING`/`FAILED`）申请；重复提交返回既有申请单 |
| 并发审批 | 审批接口对 `refund_apply.id` 加分布式锁 `biz:lock:refund:review:{refundId}`，防同单双批 |
| **失败独立成态（最终裁决）** | 「退款失败」为**独立状态 `FAILED`**（非终态）：重试耗尽后由 `REFUNDING → FAILED`；`fail_reason` / `retry_count` 作为失败明细保留。`FAILED` 必须可被人工处置（重试回 `REFUNDING` 或放弃降级 `REJECTED`），与 `PRD.md（管理端篇）` 6.2 流程图「退款失败 + 告警 + 可重试」一致（见 D-03，**已裁决**） |
| **失败待办视图** | 管理端退款模块需提供「**退款失败待处理**」筛选视图，数据源 `refund_apply.status = FAILED`；该视图仅财务与超管可见（`adm:refund:final-review`） |

---

### 3.4 报名记录状态机 `signup_record.status`

#### 3.4.1 状态枚举

| 状态码 | 中文名 | 含义 | C 端 Tab（SIG-006） |
|---|---|---|---|
| `PENDING` | 申请中 | 已提交，等待审核 | 申请中 |
| `APPROVED` | 已通过 | 审核通过，可现场签到 | 已通过 |
| `RETURNED` | 退回 | 材料不合格，用户可修改后重新提交 | 退回 |
| `REJECTED` | 未通过 | 审核不通过，终态 | 未通过 |

> 现场签到状态使用**独立字段** `signup_record.checked_in`（`0/1`）+ `checkin_time`，**不为签到增设 status 枚举**（避免与审核状态语义混淆，对齐 SIG-008 / ADM-H07「不可重复签到」）。

#### 3.4.2 流转矩阵

| 当前状态 | 目标状态 | 触发动作 | 触发方 | 前置条件 | 副作用 |
|---|---|---|---|---|---|
| — | `PENDING` | 提交报名 | C 端 | 见 BR-SIG-001 ~ BR-SIG-004 | 保存表单与材料（OSS 路径）；推送审核待办（管理端角标） |
| `PENDING` | `APPROVED` | 审核通过 | 管理端 | 有 `adm:signup:audit` 权限 | 写审核人/意见/时间；订阅消息通知（SIG-007）；写操作日志 |
| `PENDING` | `RETURNED` | 退回 | 管理端 | **必填退回意见** | 同上；记录 `return_count`；用户可重新提交 |
| `PENDING` | `REJECTED` | 未通过 | 管理端 | **必填未通过意见** | 同上；终态 |
| `RETURNED` | `PENDING` | 重新提交 | C 端 | 申请归属当前用户；`return_count < signup_max_resubmit`（**默认 3**）；报名窗口仍在 | `return_count += 1`；覆盖表单与材料 |
| `RETURNED` | `RETURNED` | 超限后不可再提交 | C 端 | `return_count >= signup_max_resubmit` | 拒绝并提示；需联系主办方 |
| `APPROVED` | `APPROVED` | 现场签到 | C 端 / 管理端 | `checked_in=0`；已 `APPROVED`；在签到窗口内 | `checked_in=1`；`checkin_time=now`；记录签到方式（自助/管理员补签） |
| `APPROVED` / `REJECTED` | — | 任何审核流转 | — | — | **终态，不可再变更审核结论**（`APPROVED` 仅允许签到与撤销签到） |

#### 3.4.3 非法流转处理

| 非法场景 | 处理 | 提示文案 | 错误码 |
|---|---|---|---|
| 重复签到 | 拒绝 | 「您已完成签到，不可重复签到」 | `40701` |
| 未通过记录重新提交 | 拒绝 | 「该报名未通过，无法重新提交」 | `40702` |
| 退回后超次数重新提交 | 拒绝 | 「已超过重新提交次数上限，请联系主办方」 | `40703` |
| 报名窗口外提交 | 拒绝 | 「报名已结束，无法提交」/「报名尚未开始」 | `40704` |
| 审批 `RETURNED` 状态的记录（重复审核） | 拒绝 | 「该报名已退回，等待用户重新提交」 | `40705` |

---

### 3.5 活动状态机 `event.status`

#### 3.5.1 状态枚举

| 状态码 | 中文名 | 含义 | C 端可见性 |
|---|---|---|---|
| `DRAFT` | 草稿 | 新建未提交，可自由编辑 | 不可见 |
| `PENDING_REVIEW` | 待上架 | 已提交待内部审核 | 不可见 |
| `ON_SALE` | 已上架 | 已上架，票种按开售时间可购 | 列表可见，可购票（受票种开售时间约束） |
| `OFF_SHELF` | 已下架 | 手动下架，**已有票券仍可核销** | 列表不可见（已有票券用户可查票券） |
| `FINISHED` | 已结束 | 活动结束时间已过 | 不可见；票券批量置 `EXPIRED` 并由 BR-3.1 批次置订单完成 |

#### 3.5.2 流转矩阵

| 当前状态 | 目标状态 | 触发动作 | 触发方 | 前置条件 | 副作用 |
|---|---|---|---|---|---|
| — | `DRAFT` | 创建活动 | 管理端 | 标题/时间/地点必填 | — |
| `DRAFT` | `PENDING_REVIEW` | 提交审核 | 管理端 | **已配置 ≥1 场次且 ≥1 票种**（对齐 ADM-C02） | 生成审核待办 |
| `DRAFT` | `ON_SALE` | 免审直接上架 | 管理端 | 活动免审开关 `event.audit_required=false`（**可配置，默认 true**）；同上配置校验 | 对 C 端可见 |
| `PENDING_REVIEW` | `DRAFT` | 审核驳回 | 管理端 | 必填驳回原因 | 写操作日志 |
| `PENDING_REVIEW` | `ON_SALE` | 审核通过并上架 | 管理端 | 有审核权限 | 对 C 端可见；写操作日志 |
| `ON_SALE` | `OFF_SHELF` | 手动下架 | 管理端 | 无前置（随时可下架） | C 端列表不再展示；**不影响已有票券核销与订单** |
| `OFF_SHELF` | `ON_SALE` | 重新上架 | 管理端 | 活动结束时间未到 | 恢复 C 端可见 |
| `ON_SALE` | `FINISHED` | 活动结束 | 系统定时任务 | `now > event.end_time + event_finish_delay_hours`（**默认 0 小时**，即到点即结束） | 未核销票券置 `EXPIRED`；`PAID` 订单批次置 `COMPLETED`；写操作日志 |
| `OFF_SHELF` | `FINISHED` | 活动结束 | 系统定时任务 | 同上 | 同上 |
| `FINISHED` | — | 任何流转 | 任何方 | — | **终态**；如需复用请用「活动复制」（ADM-C05） |

#### 3.5.3 关键规则

| 项 | 规则 |
|---|---|
| 删除约束 | 已存在订单/票种的 `event` **禁止物理删除**，只能下架（对齐 ADM-C01） |
| 下架不阻断核销 | `OFF_SHELF` 后已出票券**仍可核销**（对齐 ADM-C02 验收要点），核销时**不校验 `event.status`**，只校验票券自身状态与场次时间 |
| 场次删除约束 | 已产生订单的 `event_session` 不可删除，仅可停用（对齐 ADM-C04） |
| 上架前置 | C 端可见性由 `event.status = ON_SALE` **且** 票种已开售共同决定（见 BR-BUY-007） |

---

### 3.6 通行证状态机 `pass`

#### 3.6.1 状态与类型

| 维度 | 取值 | 说明 |
|---|---|---|
| `pass.type` | `COSER_FREE` | coser 自由行 |
| `pass.type` | `OFFICIAL_PHOTOGRAPHER` | 官方摄影师 |
| `pass.type` | `STAFF` | 工作人员（志愿者已于 **V2 拆分为独立类型 `VOLUNTEER`**，见 BR-VOL-001） |
| `pass.type` | `VOLUNTEER` | **志愿者（V2 新增）**：走档案页逐届申证，见 §4.10 BR-VOL |
| `pass.type` | `EXHIBITOR` | 摊位摊主 / 参展商 |
| `pass.type` | `PARTNER` | 合作伙伴 |
| `pass.type` | `GUEST` | 嘉宾 |
| `pass.type` | `PRESS` | 媒体 |
| `pass.status` | **独立三值**：`UNUSED` / `EXPIRED` / `VOIDED` | **有效** / 已失效（超有效期）/ 已作废（管理端吊销），**不复用 `ticket.status`**；**核验不改状态**，故无「已核验」态（`USED` 已于 2026-09-29 删除）。⚠️ `UNUSED` 文案是「有效」不是「待使用」：通行证是资格，不存在票券那种「用一次即消耗」的动作（2026-10-20 口径修正） |

> **通行证不可转让（用户最终裁决）**：通行证是凭资质**人工审核发放**的身份类凭证，**不允许用户间转让、不可转借**。因此 `pass.status` **不存在** `TRANSFERRING` / `TRANSFERRED`，也没有任何转让入口。C 端「我的通行证」Tab 由原六态**收敛为三态**（有效 / 已失效 / 已作废，其中 `EXPIRED` 与 `VOIDED` 同归「已失效」）；**「已核验」Tab 已移除**（对应 `USED` 于 2026-09-29 删除）。⚠️ `UNUSED` 的用户可见文案是「有效」而非「待使用」——资格不存在「使用」动作（2026-10-20 修正）。
>
> **核心定性（硬约束 #4）**：通行证是**身份类资格凭证**（证明"我是 coser / 官方摄影师 / 工作人员"），**不是"多次入场凭证"**。**核验不改变 `pass.status`**（核验职责仅为确认人证一致性），也不做 `entry_limit` 计数 —— 故原 `USED`（已核验）态已于 2026-09-29 删除，核验痕迹由 `verify_count` / `first_verify_time` / `last_verify_time` / `last_verify_admin_id` 承载。多次入场只属于 VIP 票种（见 BR-VER-005）。
>
> **`EXPIRED` 与 `VOIDED` 的区别**：`EXPIRED` = 超出有效期自然失效；`VOIDED` = 管理端**主动吊销**（如发现转借、资质造假、离职停用），不可核验，吊销原因记录在 `revoke_reason` / `void_reason` 字段。

#### 3.6.2 流转矩阵

> **口径订正（2026-10-06）**：本矩阵原含 `→ USED`（现场核验）、`USED → UNUSED`（撤销核验）、`USED → VOIDED` 三行，与 §3.6.1「独立三值、核验不改状态」（`USED` 已删）**自相矛盾**。现按三值口径删除该三行；「撤销核销」不改变通行证状态，只累加核验痕迹（见 `BR-PASS-008`）。

| 当前状态 | 目标状态 | 触发动作 | 触发方 | 前置条件 | 副作用 |
|---|---|---|---|---|---|
| — | `UNUSED` | 审核通过并发放 | 管理端 | 用户已提交申请且审核通过（BR-PASS-002） | 生成通行证编号与二维码；绑定 `user_id` 与 `event_id`（如限定活动） |
| `UNUSED` | `UNUSED`（**状态不变**） | 现场核验 | 管理端 `VerifyService` | 通行证 `UNUSED`；在有效期内；场次（若有）匹配 | **仅累加核验痕迹**：写 `verify_record`（凭证类型=通行证）、`verify_count += 1`、更新 `first_verify_time` / `last_verify_time` / `last_verify_admin_id`；**`pass.status` 保持 `UNUSED`**（可反复核验，无次数上限） |
| `UNUSED` | `EXPIRED` | 超出有效期 | 系统定时任务 | `now > pass.valid_end` | 写过期日志 |
| `UNUSED` | `VOIDED` | 管理端吊销 | 管理端 | 必填吊销原因（`revoke_reason`）；二次确认 | 记录 `void_reason` / `revoke_reason` / 操作人 / 时间；写 `admin_operation_log` |
| `EXPIRED` / `VOIDED` | — | 任何流转 | 任何方 | — | **终态** |
| — | 任何状态 | **发起转让 / 领取转让** | 任何方 | — | **不允许**：通行证不可转让，接口直接拒绝（`40901`） |

#### 3.6.3 与门票（`ticket`）的关系

| 关系 | 规则 |
|---|---|
| 独立性 | 通行证与门票是**两类并列凭证**，但**持证人一律免门票**（2026-09-29 裁决，七类均适用）：工作人员 / 志愿者 / 摊位摊主 / 合作伙伴 / 嘉宾 / 媒体 / COSER 自由行 / 官方摄影师，**均凭实体通行证入场**，其电子通行证仅用于**人证一致性核验**。<br>**注意**：免票不等于「通行证可替代门票」—— 未持证的普通观众仍需购票；两类凭证在数据上依旧分表（`pass` / `ticket`）、分别核验、分别统计（见第 10 章 D-04） |
| 数据隔离 | 分别落 `pass` / `ticket` 两张表，分别核销，分别统计 |
| 展示 | C 端「我的票券」与「我的通行证」为两个独立入口（TIC-002 / ME-009） |
| 核销端 | 核销页同一扫码入口，按码前缀/码表路由到 `VerifyService.verifyTicket()` 或 `verifyPass()` |

---

### 3.7 转让记录状态机 `transfer_record`

#### 3.7.1 状态枚举（**已裁决 2026-09-29，见 D-15**）

| 状态码 | 中文名 | 含义 |
|---|---|---|
| `PENDING` | 待领取 | 已发起，二维码/链接已生成，等待对方领取 |
| `CLAIMED` | 已领取 | 领取成功，**票券**归属已变更 |
| `CANCELLED` | 已取消 | 发起人主动取消 |
| `EXPIRED` | 已过期 | 超过转让有效期未领取 |

> **适用范围：仅门票 `ticket`**（通行证不可转让，见 BR-PASS-010 / D-08 已裁决）。

#### 3.7.2 流转矩阵

| 当前状态 | 目标状态 | 触发动作 | 触发方 | 前置条件 | 副作用 |
|---|---|---|---|---|---|
| — | `PENDING` | 发起转让 | C 端 | 见 BR-MSG-010（**限门票**） | 原**票券**置 `TRANSFERRING`；生成转让记录（含发起人、原票券、有效期） |
| `PENDING` | `CLAIMED` | 领取 | C 端 | 见 BR-MSG-011 | 原**票券**置 `TRANSFERRED`；新建票券归属领取人；核销权限转移 |
| `PENDING` | `CANCELLED` | 取消 | C 端发起人 | `status=PENDING`；未被领取 | 原**票券**回 `UNUSED` |
| `PENDING` | `EXPIRED` | 超时 | 系统定时任务 | `now > created_at + transfer_expire_hours`（**默认 24 小时，可配置**） | 原**票券**回 `UNUSED`；写操作日志 |
| `CLAIMED` / `CANCELLED` / `EXPIRED` | — | 任何流转 | — | — | **终态**；同一**票券** `transfer_count += 1` |

#### 3.7.3 转让次数约束

| 项 | 规则 |
|---|---|
| 转让次数上限 | 同一**票券**最多可转让 `transfer_max_times` 次（**默认 1**，即"一票一转让"，可配置） |
| 已核销不可转让 | `ticket.status = USED` 或 `used_count > 0` 的票券**禁止发起转让** |
| 已作废/已失效不可转让 | `ticket.status ∈ {EXPIRED, VOIDED}` 的票券禁止发起转让 |
| **通行证一律不可转让** | `pass` 无论何种类型、何种状态，**均禁止转让**（D-08 已裁决） |
| 禁用场景 | 退款申请中的票券（`refund_apply` 非终态）禁止转让 |

---

## 4. 核心业务规则

> 每条规则 = 【规则编号 + 规则描述 + 触发场景 + 判定逻辑 + 违反处理与文案】。
> 判定逻辑尽量写成可直接翻译为 if-else / SQL 的形式。

### 4.1 BR-BUY 购票与下单

| 编号 | 规则描述 | 触发场景 | 判定逻辑 | 违反处理与提示文案 | 对应需求 |
|---|---|---|---|---|---|
| `BR-BUY-001` | 下单必须已登录 + 已实名 | `POST /api/orders` | `userId != null` **且** 该用户存在 `realname` 记录（`status=1`）**且** 订单中每位实际入场人已绑定实名 | 未实名：**不拒绝整单**，返回 `NEED_REALNAME` 引导补录 →「购票需完成实名认证，请先完成实名登记」；未登录：401 →「请先登录」 | ME-008、Q6 |
| `BR-BUY-002` | 按**身份证**累计限购 | 下单 | 对订单每个 `order_item`（**票种类别 × 场次**，即按 `ticket.ticket_category`，非 `ticket_type_id`）：`count(已购买该票种类别该场次的实名证件号) + 本次数量 ≤ ticket_type.limit_per_idcard`；**最终由数据库唯一约束 `uk_ticket_identity` 兜底**（同一证件 + 同一场次 + 同一票种类别最多一张有效票） | 拒绝并提示「该证件号已购买过本场次门票，超出限购数量（限购 {n} 张）」 | Q8、ADM-D04 |
| `BR-BUY-003` | 每单数量上限 | 下单 | 单个 `order_item.quantity ≤ ticket_type.limit_per_order`（**默认 6，可配置**） **且** 订单总票数 `≤ order_max_items`（**默认 6，可配置**） | 拒绝 →「单笔订单最多购买 {n} 张门票」 | Q8、ADM-D04 |
| `BR-BUY-004` | 至少 1 张、正整数 | 下单 / 加购 | `quantity` 为整数且 `1 ≤ quantity ≤ limit_per_order` | 拒绝 →「购买数量不合法」 | TIC-008/009 |
| `BR-BUY-005` | 库存校验（可售 > 0） | 下单 / 加购 | Redis 预扣成功（见 BR-STK-001） | 拒绝 →「当前票种库存不足，请选择其他票种」 | TIC-008 |
| `BR-BUY-006` | 票种开售/停售时间校验 | 加购 / 下单 | `now ∈ [ticket_type.sale_start_time, ticket_type.sale_end_time]` | 未开售 →「该票种暂未开售，开售时间 {time}」；已停售 →「该票种已停止售卖」 | ADM-D02 |
| `BR-BUY-007` | 活动状态校验 | 加购 / 下单 | `event.status = ON_SALE` | 拒绝 →「该活动已下架/已结束，无法购买」 | ADM-C02 |
| `BR-BUY-008` | **按天购票的场次日期匹配** | 加购 / 下单 | 若 `event` 开启按天购票（`event.by_day = true`）：订单项必须携带 `session_id`，且 `ticket_type` 与 `session_id` 存在绑定关系（`ticket_type_session`） | 未选日期 →「请选择要购买的场次日期」；日期与票种不匹配 →「所选票种不适用于该场次日期」 | TIC-012、ADM-D05 |
| `BR-BUY-009` | 单场次同一实名不可超容量 | 下单 | `count(该场次已售) + 本次 ≤ event_session.capacity` | 拒绝 →「该场次门票已售罄」 | ADM-C04 |
| `BR-BUY-010` | 加购（购物车）与直购差异 | 加购 / 下单 | **加购**只校验 `BR-BUY-005/006/007/008/009`（不校验实名/限购，允许先囤）；**下单（结算）**必须全量校验 `BR-BUY-001 ~ 009` | 加购阶段未实名允许通过；结算阶段按各规则提示 | TIC-008/009/014 |
| `BR-BUY-011` | 购物车失效票种处理 | 购物车列表 / 结算 | 结算时对每个购物车项重新判定：票种已停售 / 已停用 / 活动已下架 / 已过停售时间 / 场次已结束 → 标记**失效项** | 失效项不参与结算，界面置灰并提示「该票种已失效，无法结算」；全部失效 →「所选票种均已失效，请重新选择」 | TIC-014 |
| `BR-BUY-012` | 购物车库存部分不足 | 结算 | 逐项预扣库存；部分成功时**不整单回滚**，成功的项正常下单 | 提示「{票种名} 库存不足，已自动移除，其余票种可继续下单」 | TIC-014 |
| `BR-BUY-013` | 同一订单不可混合不同活动 | 下单 | 一个订单只能属于一个 `event_id` | 拒绝 →「不同活动的门票请分开下单」 | TIC-014 |
| `BR-BUY-014` | 下单必须绑定实名入场人 | 下单 | 每张票券（`ticket`）必须落一个 `realname_id`（一人一票一证）；**该「一证一票」由数据库唯一约束 `uk_ticket_identity` 在数据库层强制**（详见 BR-RN-014） | 未绑定 →「请为每张门票选择入场人实名信息」 | ME-008 |
| `BR-BUY-015` | 用户封禁不可下单 | 下单 | `user.status != BANNED` | 拒绝 →「账号已被限制交易，请联系客服」 | ADM-J04 |

---

### 4.2 BR-STK 库存

| 编号 | 规则描述 | 触发场景 | 判定逻辑 | 违反处理与提示文案 | 对应需求 |
|---|---|---|---|---|---|
| `BR-STK-001` | Redis 预扣 + Lua 原子 | 下单 | Lua 脚本对 `biz:stock:ticket_type:{id}` 执行「读值 → 判断 `available >= n` → `DECRBY n`」，**原子**执行 | 预扣失败 →「库存不足」；**超卖率必须为 0** | 非功能需求 |
| `BR-STK-002` | 库存口径 | 全流程 | `stock`（总库存）＝ `sold_stock`（已售/锁定）+ `available`（可售）；Redis 缓存的 `available` 必须与 DB `stock - sold_stock` 一致 | 不一致时以 DB 为准并经补偿任务修正（BR-STK-009） | ADM-D03 |
| `BR-STK-003` | 下单锁库存时长 | 下单 | 锁定时长 = `order_pay_timeout_minutes`（**默认 15 分钟，可配置**）；锁库存即 `sold_stock += n` + Redis `available -= n` | — | 非功能需求 |
| `BR-STK-004` | 超时释放 | 订单超时关单 | 关单成功时 `sold_stock -= n` 并 `available += n`（Redis + DB）；**幂等**（按 `order_id` 判重） | 重复释放（已关单再次触发）直接跳过 | TIC-010 |
| `BR-STK-005` | 支付成功不释放 | 支付回调 | `PAID` 状态下**不释放**，锁定量转为已售量（字段层面 `sold_stock` 不再变动） | — | TIC-010 |
| `BR-STK-006` | 管理端调库存 | `POST /api/admin/ticket-type/{id}/stock-adjust` | 只能经 `StockService`；必填调整原因；`adjust_type ∈ {INCREASE, DECREASE}`；调整后 `stock` 与 `sold_stock` 关系满足 `stock >= sold_stock` | 违反 →「调整后总库存不得小于已售数量（当前已售 {n}）」；写 `stock_adjust_log` | ADM-D03 |
| `BR-STK-007` | 可售库存不得为负 | 任何增减 | `available >= 0` 恒成立（DB 层加 `CHECK` 或 `UPDATE ... WHERE available >= n` 条件更新） | 负库存 → 抛异常 + 告警 + 事务回滚 | ADM-D03 |
| `BR-STK-008` | 库存变更唯一入口 | 全流程 | 所有 `ticket_type.stock` / `locked_stock` 修改**必须**经 `StockService`；表中带 `version` 乐观锁 `@Version` | Code Review 检查项；直改视为缺陷 | ARCHITECTURE 5.2 |
| `BR-STK-009` | Redis 与 DB 兜底补偿 | 定时任务 | 比对 `biz:stock:ticket_type:{id}` 与 DB `stock - sold_stock`；偏差 > 阈值（**默认 0**）→ 以 DB 值覆盖 Redis 并告警 | 记录差异日志；持续偏差触发告警 | 第 7 章 |
| `BR-STK-010` | 售罄票种自动置「售罄」标记 | 下单/查询 | `available = 0` 时 C 端票种标签展示「已售罄」且不可加购 | 「该票种已售罄」 | TIC-008 |
| `BR-STK-011` | 库存回滚的触发场景 | 退款/关单/作废 | ①超时关单 → 回滚；②管理端关单 → 回滚；③退款成功 → 回滚（**默认回滚**，见 BR-REF-023）；④票券作废 → **默认不回滚**（对齐 ADM-F04「规则待确认」，本文档默认不回滚） | 见各规则 | ADM-E03/E04、ADM-F04 |

---

### 4.3 BR-PAY 支付

| 编号 | 规则描述 | 触发场景 | 判定逻辑 | 违反处理与提示文案 | 对应需求 |
|---|---|---|---|---|---|
| `BR-PAY-001` | 统一下单前置 | `POST /api/orders/{id}/pay` | 订单归属当前用户；`order.status = PENDING_PAY`；`now < created_at + pay_timeout`；`pay_amount > 0` | 已关闭 →「订单已关闭，无法支付」；超时 →「订单已超时，请重新下单」 | TIC-010 |
| `BR-PAY-002` | 金额一致性校验 | 支付回调 | `回调 total_fee(分) == order.pay_amount(分)`（**以"分"为整数单位**） | 不一致 → **不出票**，写异常日志 + 告警，订单保持 `PENDING_PAY` 待人工核对 | 非功能需求 |
| `BR-PAY-003` | **回调幂等（按微信交易号去重）** | `/api/pay/notify` | 以 `transaction_id` 为唯一键查 `payment_record`：已存在且 `status=SUCCESS` → **直接返回成功，不重复出票** | 返回微信 SUCCESS（避免微信重复推送）；不重复出票 | TIC-010、ARCHITECTURE 风险 #6 |
| `BR-PAY-004` | 回调验签 | `/api/pay/notify` | 微信支付 APIv3 验签（或 v2 MD5/HMAC 按实际接入版本） | 验签失败 → 返回失败码，写安全日志，不改变任何状态 | 非功能需求 |
| `BR-PAY-005` | 回调乱序处理 | 支付回调 | 若订单已 `PAID`（之前回调已处理）→ 幂等跳过；若订单已 `CLOSED` 但收到**支付成功**回调（关单与支付竞态）→ **以支付为准**：订单置 `PAID` 并**补回库存占用**（`sold_stock += n`，Redis `available -= n`），出票，并记录「关单后补支付」异常日志 | 异常单打标「关单后支付」，供财务/运营复核；提示用户「支付成功，票券已生成」 | 第 7 章 |
| `BR-PAY-006` | 回调丢失兜底 | 定时任务 | 订单 `PENDING_PAY` 且接近超时前，**主动查单**（微信订单查询接口）确认是否已支付 | 若查得已支付 → 按 `BR-PAY-003` 幂等走支付成功逻辑；否则关单 | ARCHITECTURE 风险 #6 |
| `BR-PAY-007` | 超时关单 | 定时任务 | 每 1 分钟扫描 `status=PENDING_PAY AND created_at < now - {timeout}` | 关单 + 释放库存（BR-STK-004）；推送订阅消息（可配置） | TIC-010 |
| `BR-PAY-008` | 支付成功出票 | 支付回调副作用 | 按 `order_item` 逐张生成 `ticket`：数量 = Σ`order_item.quantity`；每张唯一 `ticket_code`（全局唯一，含 HMAC 签名二维码） | 出票失败 → 事务回滚，订单保持 `PENDING_PAY`，回调返回失败触发微信重推 | TIC-011 |
| `BR-PAY-009` | 状态不可逆 | 全流程 | 订单状态**只能** `PENDING_PAY → PAID`，禁止 `PAID → PENDING_PAY` | 违反 → 抛异常 + 告警 | 非功能需求 |
| `BR-PAY-010` | 支付流水落库 | 回调 | 写 `payment_record`：`order_id`、`transaction_id`、`amount`、`status`、`raw_notify`（回调原文）、`paid_at` | — | ADM-E06 |
| `BR-PAY-011` | 支付接口归属 | 全流程 | 统一下单与回调由 **`manzhan-api-c`** 承载（`payment_record` 唯一写入方为 C 端） | 管理端**只读** `payment_record` | ARCHITECTURE 5.1 |

---

### 4.4 BR-VER 核销（重点）

#### 4.4.1 核销校验项清单

核销接口：`POST /api/admin/verify/scan`（扫码/扫码枪）、`POST /api/admin/verify/manual`（手工输码）。

| 序 | 校验项 | 判定逻辑 | 失败文案 | 错误码 |
|---|---|---|---|---|
| 1 | 二维码/票券码可解析 | 码格式合法且 HMAC 签名校验通过 | 「票券码无效，请确认后重试」 | `40510` |
| 2 | 票券存在 | `ticket_code` 能查到记录 | 「票券不存在，请确认票券码是否正确」 | `40511` |
| 3 | 票券状态有效 | `status = UNUSED` | 见 3.2.3 各场景文案 | `40501`~`40505` |
| 4 | 未在退款流程中 | 不存在非终态 `refund_apply` 关联该票券 | 「该票券退款处理中，暂不可核销」 | `40512` |
| 5 | 未转让中 | `status != TRANSFERRING`（且未处于 `PENDING` 转让单） | 「该票券正在转让中，暂不可核销」 | `40503` |
| 6 | **场次日期匹配** | 票券 `session_id` 与当前核销场次一致（核销员须先选场次）；按天购票场景**强校验** | 「该票券不属于本场次，请核对日期（票券场次：{date}）」 | `40513` |
| 7 | **未过有效期** | `now <= session.end_time`（无场次则 `now <= event.end_time`） | 「该票券已过期（有效期至 {time}），无法核销」 | `40514` |
| 8 | 未提前入场（可选校验） | `now >= session.start_time - early_entry_minutes`（**默认 60 分钟，可配置**） | 「尚未到入场时间，请于 {time} 后入场」 | `40515` |
| 9 | 核销员权限 | 当前管理员有 `adm:verify:scan` 权限 | 403 →「无核销权限」 | 403 |
| 10 | 核销人角色归属场次（可选） | 如启用核销员绑定场次，则须匹配 | 「您无本场次核销权限」 | `40516` |

#### 4.4.2 入场次数逻辑（硬约束 #5）

| 编号 | 规则描述 | 判定逻辑 | 副作用 |
|---|---|---|---|
| `BR-VER-005` | 普通票 1 次即失效 | `entry_limit = 1`（默认）→ 核销时 `used_count += 1`，`status = USED` | 二维码失效（二次扫码提示已核销） |
| `BR-VER-006` | VIP 票累加至上限才失效 | `entry_limit = N > 1` → 核销时 `used_count += 1`；若 `used_count < entry_limit` 则 `status` **保持 `UNUSED`**，返回「核销成功（第 {used_count}/{N} 次入场）」；若 `used_count >= entry_limit` 则 `status = USED`，返回「核销成功（已达入场次数上限）」 | 每次核销均写一条 `verify_record`，`entry_seq` 记录第几次 |
| `BR-VER-006a` | **入场序号与有效次数解耦**（2026-10-13 新增） | `entry_seq` = `MAX(verify_record.entry_seq WHERE ticket_id=?) + 1`（**含已撤销行**），是「入场**尝试**的流水身份、**撤销不回收**」；`used_count` 是「当前**有效**入场次数、**撤销减 1**」 | 撤销后再核销 → 新序号不复用旧槽位，`used_count` 从 0 重新累加，流水呈 `seq=1(已撤销) + seq=2(有效)`；若误用 `used_count + 1` 当序号则撞 `uk_verify_ticket_seq` → **500 且该票永久卡死** |
| `BR-VER-007` | 同一自然日重复入场（可选限制） | 建议支持 `entry_limit` 附带 `entry_same_day_once`（**默认 false**）：开启后 VIP 票同一自然日只允许入场 1 次 | 拒绝 →「本票种每日限入场一次」 |
| `BR-VER-008` | 并发安全 | 核销前加分布式锁 `biz:lock:ticket:verify:{ticketId}`（Redisson，等待 ≤ 2s）；叠加 TB 乐观锁 `version` | 锁获取失败 →「该票券正在核销中，请稍后重试」（错误码 `40517`） |
| `BR-VER-009` | 核销落地（事务内） | ①更新 `ticket.status` / `used_count` / `used_at`；②插入 `verify_record`（票券、场次、核销人、核销方式、时间、`entry_seq`、IP） | 全部在同一事务；任一步失败整体回滚 |
| `BR-VER-010` | 核销方式标记 | `verify_record.verify_type ∈ {SCAN_PC, SCAN_MOBILE, SCAN_GUN, MANUAL}` | 手工核销（`MANUAL`）在记录中显著标记，报表可单独筛选（对齐 ADM-G03） |

#### 4.4.3 撤销核销

| 编号 | 规则描述 | 判定逻辑 | 违反处理与文案 |
|---|---|---|---|
| `BR-VER-011` | 撤销权限 | **仅超级管理员与运营**可撤销（权限点 `adm:verify:revoke`）；**核销员角色无此权限**（硬约束 #11） | 403 →「无撤销核销权限，请联系主管处理」 |
| `BR-VER-012` | 撤销条件 | ①票券当前 `USED` 或 `used_count > 0`；②在可撤销时间窗口内：`now - verify_time <= verify_revoke_window_minutes`（**默认 720 分钟 = 12 小时，可配置；0 表示不限**，已裁决）；③票券未 `EXPIRED` 且未 `VOIDED`；④该票券未发生转让。<br>**注意**：该窗口是**接口级前置校验、与角色无关** —— 超管与运营同样受约束。超窗口后唯一可用路径是「作废票券（`ADM-F04`）+ 补发新票（`ADM-F03`）」，而非再找更高权限的人撤销 | 超窗口 →「已超过可撤销时间范围（12 小时），请改用作废 + 补发处理」；已失效/已作废 →「票券已失效或已作废，无法撤销」 |
| `BR-VER-013` | 撤销副作用 | `used_count -= 1`；若原 `status=USED` 则回 `UNUSED`；`verify_record` **追加** `revoked_by` / `revoke_reason` / `revoked_at`（**不删除原记录**）；写 `admin_operation_log`（含前后值）；必填撤销原因 | 未填原因 →「请填写撤销原因」 |

#### 4.4.4 异常核销处理

| 编号 | 异常场景 | 处理策略 | 提示文案 |
|---|---|---|---|
| `BR-VER-014` | 重复扫码（同一码连续扫两次） | 第二次拦截，展示首次核销信息 | 「该票券已于 {时间} 由 {核销员} 核销」 |
| `BR-VER-015` | 跨场次核销 | 拦截；若核销员**选错场次**，提供「切换到票券所属场次」快捷操作（不直接放行） | 「该票券属于 {日期} 场次，与当前场次不符」 |
| `BR-VER-016` | 已退款票券核销 | 拦截 | 「该票券已退款作废，无法核销」 |
| `BR-VER-017` | 管理端作废票券核销 | 拦截 | 「该票券已被作废，无法核销」 |
| `BR-VER-018` | 弱网/断网 | **不做离线核销**（硬约束 #11）：核销请求超时 → 明确提示网络异常，引导重试或改用**手工输码**（仍需联网） | 「网络异常，核销未提交，请重试或使用手工输码」 |
| `BR-VER-019` | 二维码模糊/扫描失败 | 引导手工输码；手工核销记录标记 `MANUAL` | 「扫码失败，请手工输入票券码」 |
| `BR-VER-020` | 撤销后再次核销 | 允许（票券已回 `UNUSED`）；产生**新的** `verify_record`（原记录保留撤销留痕） | 「核销成功」 |

---

### 4.5 BR-REF 退款

#### 4.5.1 可退条件

| 编号 | 规则描述 | 判定逻辑 | 违反文案 |
|---|---|---|---|
| `BR-REF-001` | **不支持自助退票** | 用户只能提交**申请**（`POST /api/orders/{id}/refund`），不能直接触发退款 | 前端不提供"一键退票"按钮，只有"申请退票" |
| `BR-REF-002` | 可退条件（全部满足） | ①订单 `status ∈ {PAID, COMPLETED?}` → 实际为 `PAID`（`COMPLETED` 不可退）；②申请票券**未核销**（`status=UNUSED` 且 `used_count=0`）；③`now <= refund_deadline`：活动/场次开始时间前 `refund_deadline_hours`（**默认 24 小时，可配置；已裁决 2026-09-29，见 §10.1 第 9 项**）；④活动未被取消（取消则全额直退，见 `BR-REF-013`）；⑤票券未过期；⑥票券未 `TRANSFERRING` | 见下表 |
| `BR-REF-003` | 已核销不可退 | 申请单中若包含 `USED` 票券 → **剔除该票券**，仅对未核销票券部分退款 | 「已核销的门票不支持退款」 |
| `BR-REF-004` | 活动已开始/已结束 | `now > session.start_time` → 拒绝 | 「活动已开始，门票不支持退款」 |
| `BR-REF-005` | 超过退票截止时间 | `now > session.start_time - refund_deadline_hours` | 「已超过退票截止时间（活动开始前 {n} 小时），无法申请退票」 |
| `BR-REF-006` | 票券已失效 | `status=EXPIRED` | 「该门票已失效，无法申请退票」 |

#### 4.5.2 审批链路

| 编号 | 规则描述 | 判定逻辑 | 说明 |
|---|---|---|---|
| `BR-REF-007` | 两级审批 | `APPLIED`（客服/运营**初审**）→ `FIRST_APPROVED`（财务**复核**）→ `APPROVED` → `REFUNDING` → `REFUNDED` | 对齐 Q17/ADM-E04 |
| `BR-REF-007b` | 角色分离 | 初审权限 `adm:refund:first-review`（运营/客服/超管）；复核权限 `adm:refund:final-review`（财务/超管）；**同一申请单的初审人与复核人不得为同一账号**（可配置，默认强制） | 合规要求 |
| `BR-REF-008` | 驳回必填意见 | 初审/复核驳回时 `opinion` 非空 | 未填 →「请填写驳回原因」 |
| `BR-REF-009` | 小额免复核（可配置） | `refund_amount <= refund.auto_approve_amount`（**默认 0 元 = 关闭；已裁决 2026-09-29，见 §10.1 第 11 项**）时 `APPLIED → APPROVED` 直通 | — |
| `BR-REF-010` | 并发审批锁 | 审批时加锁 `biz:lock:refund:review:{refundId}` | 防双批 |

#### 4.5.3 部分退款

| 编号 | 规则描述 | 判定逻辑 |
|---|---|---|
| `BR-REF-011` | 支持部分退款 | 一个订单可对**部分票券**发起退款（如 3 张票退 1 张）；退款金额按票券维度计算（BR-REF-014） |
| `BR-REF-012` | 订单状态与部分退款 | 部分退款**不改订单为 `REFUNDED`**：审批中订单置 `REFUND_APPLYING`；退款成功后回 `PAID` 并累计 `order.refunded_amount`；仅当**订单下所有票券均退款成功且无已核销票券**时才置 `REFUNDED` |
| `BR-REF-013` | 活动取消的全额直退 | 若管理端将活动标记「取消」，`ON_SALE → OFF_SHELF` + `cancel_flag=true`，系统**自动为全部 `PAID` 订单生成退款申请**并跳过初审直入 `FIRST_APPROVED`，全额退款 | **已裁决 2026-09-29（D-05）：本期方案② —— 不做自动直退，仅支持运营批量代客发起**；上述「系统自动直退」为方案①，**本期不实现** |

#### 4.5.4 退款金额与资金

| 编号 | 规则描述 | 公式 / 判定 |
|---|---|---|
| `BR-REF-014` | 退款金额计算 | 退款金额 = 申请退款的票券所对应的**实付金额分摊值**；`票券退款额 = round(该票券的 order_item 小计 × (order.pay_amount / order.total_amount), 2)`，四舍五入到分；若 `order.pay_amount = order.total_amount`（无优惠），则 `票券退款额 = 该票券单价` |
| `BR-REF-015` | 优惠分摊 | 订单有优惠（`coupon` / 兑换码折扣）时，优惠**按票券数量/金额比例分摊**，退款时**不退还优惠金额**，只退实付部分 |
| `BR-REF-016` | 手续费 | 本期**免手续费**（`refund_fee = 0`，**可配置；已裁决 2026-09-29，见 §10.1 第 10 项**）；若启用，`实际退款额 = 应退额 - 手续费`（手续费不得为负） |
| `BR-REF-017` | 退款上限 | `Σ 已退金额 + 本次退款额 <= order.pay_amount`，禁止超额退款 |
| `BR-REF-018` | 退款幂等 | 以 `out_refund_no`（平台生成，唯一）为幂等键；同一申请单重复执行退款仅调用一次微信 API |
| `BR-REF-019` | 原路退回 | 退款统一走微信退款 API，退至用户**原支付账户**（JSAPI 原路退回） |
| `BR-REF-020` | 微信退款失败重试 | 失败后由定时任务重试，最多 `refund_max_retry`（**默认 3**）次，间隔 5 / 15 / 60 分钟（**可配置**）；**重试耗尽后置 `FAILED`**（独立状态，待人工介入），进入管理端「退款失败待处理」待办；人工可 `FAILED → REFUNDING`（重试，重置 `retry_count=0`）或 `FAILED → REJECTED`（放弃，需财务权限 + 必填原因） |

#### 4.5.5 退款与库存

| 编号 | 规则描述 | 判定 |
|---|---|---|
| `BR-REF-021` | 回滚口径为可选 | 是否回滚库存由票种配置 `ticket_type.refund_rollback_stock`（**默认 false，可配置**，**已裁决（2026-09-29）**）：本项目为**展会类**活动，退票不回滚库存（票已售出不补，库存只减不增，退款额照退）；如有驻场类票种需要回滚，由运营逐票种开启。见 D-06 / §10.1 第 12 项 |
| `BR-REF-022` | 回滚幂等 | 按 `refund_apply_id` 记录是否已回滚，重复触发跳过 |
| `BR-REF-023` | 库存回滚时机 | **退款成功（`REFUNDED`）时**回滚：`StockService.rollback(ticketTypeId, n)`；**审批中（`APPLIED`/`FIRST_APPROVED`/`APPROVED`/`REFUNDING`）不回滚库存**（防"退款中又被买走"导致的超卖与二次退款冲突） |

---

### 4.6 BR-PASS 通行证

| 编号 | 规则描述 | 触发场景 | 判定逻辑 | 违反处理与文案 | 对应需求 |
|---|---|---|---|---|---|
| `BR-PASS-001` | 八类凭证定性（**2026-10-20 修订：类型即现场通道**） | 全流程 | `type ∈ {COSER_FREE, OFFICIAL_PHOTOGRAPHER, STAFF, VOLUNTEER, EXHIBITOR, PARTNER, GUEST, PRESS}`。<br>**共同属性**：均为**凭资质审核或主办方发放**的身份资格凭证；**一律免门票**；**核验只确认身份、不改状态**（可反复核验）；非多次入场凭证；**不可转让**。<br>**类型语义（本次修订）**：`STAFF` = 工作人员 + **执勤志愿者**；`VOLUNTEER` = **老志愿者以观众身份入场的凭证**（非执勤）。现场据此分流：`STAFF` 走 staff 通道、`VOLUNTEER` 走 volunteer 通道（呼应 BR-PASS-011「类型即权限」）。<br>**获取路径（2026-10-20 收敛为四条，详见 BR-PASS-012）**：<br>① `COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` —— **报名项审核通过后自动发放**；<br>② `STAFF` —— 工作人员由主办方直发；**执勤志愿者在报名项签到成功后自动发放**；<br>③ `VOLUNTEER` —— 老志愿者**逐届申证 + 运营审核**（BR-VOL-006）；<br>④ `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS` —— 主办方直发（BR-PASS-005）。<br>**历史说明**：V2 曾把志愿者整体从 `STAFF` 拆为独立 `VOLUNTEER`；本次修订把「执勤」部分回填至 `STAFF`，`VOLUNTEER` 仅保留「非执勤老志愿者入场」一种语义 | 类型非法 →「通行证类型不合法」 | ME-009、硬约束 #4 |
| `BR-PASS-002` | 申请条件（通用） | 提交申请 | 用户已登录；已实名；未持有同活动同类型有效通行证（一活动一类型一份） | 「您已持有该活动的通行证，请勿重复申请」 | ME-009 |
| `BR-PASS-003` | `COSER_FREE` 申请条件 | 提交申请 | 需上传：①cos 照 ≥ 1 张；②角色名；③社交平台主页链接（**字段可配置，待业务确认**） | 材料不全 →「请完整填写 coser 信息并上传 cos 作品」 | ME-009 |
| `BR-PASS-004` | `OFFICIAL_PHOTOGRAPHER` 申请条件 | 提交申请 | 需上传：①作品集链接/附件；②设备清单（可选）；③主办方审核 | 材料不全 →「请上传摄影作品集以证明摄影资质」 | ME-009 |
| `BR-PASS-005` | **主办方直发类**的发放方式 | 发放方式 | 适用 `EXHIBITOR`（摊位摊主 / 参展商）、`PARTNER`（合作伙伴）、`GUEST`（嘉宾）、`PRESS`（媒体），以及 `STAFF` 中的**真·工作人员**：**由主办方在管理端直接发放/导入**，**不面向 C 端自主申请**，或凭内部邀请码领取。<br>发放时应一并录入**实体通行证编号** `physical_pass_no`（用于现场人证比对，同活动内不可重号）。<br>**划分依据**：这些类型基于**主办方的合作关系、内部身份或邀请**（工作、参展、合作、嘉宾、媒体邀请），由主办方单方认定，**无需申请人线上提交资质材料**。<br>**⚠️ 2026-10-20 修订**：`STAFF` 新增第二个来源 —— **执勤志愿者报名项签到成功后由系统自动发放**（见 BR-PASS-012），此类 `pass.source = SIGNUP`；主办方直发的 `pass.source = ADMIN` | 无邀请码 →「该通行证需由主办方发放」 | ME-009、ADM 侧 |
| `BR-PASS-006` | 审核流程（**2026-10-20 收窄：仅 `VOLUNTEER` 保留独立申证表**） | 管理端审核 | **`VOLUNTEER`（老志愿者非执勤入场）是唯一仍落 `pass_apply` 的类型**：C 端档案页按届提交 → 运营人工审核（通过 / 退回 / 拒绝，意见必填）→ 通过后生成单届 `pass`（`valid_end = event.end_time`）。<br>**`COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` 不再走 `pass_apply`**：资质审核已由「报名项审核」承担，审核通过即在**同一事务**内发放 `pass`（`pass.pass_apply_id` 为空，`pass.source = SIGNUP`），见 BR-PASS-012。<br>**免审类**（`STAFF` / `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS`）不产生 `pass_apply` 记录（见 BR-PASS-005）。<br>**D-07（不复用 `signup_record`）仍然有效**：`pass_apply` 依然是独立表，只是受理范围从三类收窄为一类 | 同报名审核文案 | ME-009 |
| `BR-PASS-012` | **报名联动发证（2026-10-20 新增）** | 报名审核 / 签到 | 报名项通过 `signup_item.grant_pass_type` 声明「通过后发什么证」，取值与时机如下：<br>· `NULL` —— 不发证（默认）；<br>· `COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` —— **报名审核通过时**发放；<br>· `STAFF` —— **现场签到成功时**发放（报名通过只代表录取，见 BR-VOL-003「有效出勤 = 报名通过 + 签到」）。<br>**生成规则**：`pass.type = grant_pass_type`、`pass.event_id = signup_record.event_id`、`pass.realname_id/mask` 复制自报名记录、`valid_start/valid_end` 取活动起止（BR-PASS-007）、`qr_version = 1`、`status = UNUSED`、`source = SIGNUP`、`source_signup_record_id = signup_record.id`、`pass_apply_id = NULL`。<br>**幂等**：`uk_pass_source_signup(source_signup_record_id)`，重复触发返回既有证不重复发放。<br>**事务**：与报名审核 / 签到**同一事务**，发证失败整体回滚（保证「审核通过必有证」，不引入补偿任务）。<br>**前置**：配置了 `grant_pass_type` 的报名项**必须 `require_realname = true`**（`pass.realname_id` 为 NOT NULL，缺实名物理上发不出证），管理端保存时强制校验 | 报名缺实名 →「报名缺少实名，无法发证」（`40002`） | ME-009 |
| `BR-PASS-013` | **实体证制卡与发放（2026-10-20 新增）** | 发证后 / 发卡 | 证发到系统后，运营在管理端「通行证发放记录」按批次打印实体卡：卡面 = **证号（大字，可手输）+ 脱敏姓名 + 活动名 + 二维码**。<br>**二维码内容 = `pass.qr_token`，由服务端渲染成 PNG**（token 不下发前端）—— 一是避免浏览器侧自行拼出可核验的码，二是保证「手机能扫、打印机也扫得出」（ECC M + 1 模块静默区，与小程序 `utils/qrcode.js` 同口径）。<br>**拒绝打印已作废证**（`VOIDED`）：否则吊销后补打的卡照样能扫，吊销形同虚设。<br>**卡面只印脱敏姓名**：实体证在线下流转，印明文实名等于泄露给任何捡到卡的人；人证比对由工作人员扫码后走 BR-RN-011 二次授权。<br>**打印不改库**：`physical_pass_no` 仍由主办方发卡时录入/预制，不在打印瞬间生成（否则「同活动内不可重号」失去线下核对意义）。持证人领卡后，当天扫实体证二维码或小程序通行证码入场（BR-PASS-009） | 已作废 →「通行证 xxx 已作废，不能打印实体证」；缺码 →「缺少二维码，请检查发证记录」 | ME-009 |
| `BR-PASS-007` | 有效期 | 核验 / 过期 | `pass.valid_end` = **所属活动 `event.end_time`**（**已裁决（2026-09-29）**；`pass.event_id` 为 `NOT NULL`，通行证必然绑定活动，故不存在「未绑定活动」的兜底场景 —— 原 `pass.expire_days` 参数已废除，见 §10.1 第 36 项） | 过期 →「通行证已失效」 | ME-009 |
| `BR-PASS-008` | 核验方式 | 现场核验 | 与管理端核销页同一扫码入口；按码路由到 `VerifyService.verifyPass()`。**核验不改状态**：仅累加 `pass.verify_count` 并更新 `first_verify_time` / `last_verify_time` / `last_verify_admin_id`，`pass.status` 保持 `UNUSED`；**可反复核验**（无次数上限，亦无 `entry_limit` 概念）。核验前置校验：`status = UNUSED` 且当前时间落在 `valid_start` ~ `valid_end` 内 | 已失效 →「通行证已失效，无法核验」；已作废 →「通行证已作废，无法核验」；非本人 →「该通行证仅限本人使用」 | ADM-G01/02 |
| `BR-PASS-009` | **持证人一律免门票** | 全流程 | **全部八类持证人免门票**（2026-09-29 裁决；V2 随 `VOLUNTEER` 并入由七类扩为八类），凭**实体通行证**入场；`pass` 的电子证**不承担入场凭证职责**，仅用于**人证一致性核验**。<br>**与门票的关系**：两类凭证在数据上分表（`pass` / `ticket`）、分别核验、分别统计；**未持证的普通观众仍需购票**，通行证不可替代门票。<br>**次数语义**：入场次数由**实体证线下管理**，`pass` 不承载 `entry_limit`，故与硬约束 #4「通行证不是多次入场凭证」不冲突 | 核验通行证但未购票 → 凭实体证放行，系统不校验门票 | 硬约束 #4 |
| `BR-PASS-011` | **通行权限的表达方式（2026-09-29 裁决）** | 全流程 | **类型即权限**：八类 `pass.type` 各自隐含一套通行规则（是否免票、可通行范围、可通行时段），规则以**文档 + 配置**表达，**不为 `pass` 引入区域 / 时段字段**。<br>**理由**：现场通行由**实体证 + 现场人员**执行，系统不承担「放行」职责，因此引入 `access_zones` 之类的区域维度属过度设计（且需要闸机或入口标识等硬件配套）。<br>**如需升级**（例如分区核销、闸机放行）：须先确认现场有分区布置，届时再引入区域维度并改造核销链路 —— 这是一次独立的需求评审 | 系统不校验通行区域与时段 | ME-009 |
| `BR-PASS-010` | **通行证不可转让（最终裁决）** | 全流程 | 通行证**不可转让、不可转借、不可赠予**。C 端不提供任何通行证转让入口；`POST /api/transfers` 仅接受票券转让请求，携带通行证 ID 一律拒绝。**一经发现转借/冒用**：管理端吊销该通行证（`pass.status=VOIDED`，记录 `revoke_reason`），情节严重可封禁账号（`ADM-J04`） | 请求转让通行证 →「通行证为实名资质凭证，不支持转让」（`40901`）；核验时发现非本人 → 现场拒绝入场并提示「该通行证仅限本人使用」 | ME-009、D-08 **已裁决** |

---

### 4.7 BR-SIG 报名

| 编号 | 规则描述 | 触发场景 | 判定逻辑 | 违反处理与文案 | 对应需求 |
|---|---|---|---|---|---|
| `BR-SIG-001` | 报名窗口校验 | 提交报名 | `now ∈ [signup_item.signup_start_time, signup_item.signup_end_time]` | 未开始 →「报名尚未开始（开始时间 {time}）」；已结束 →「报名已结束」 | SIG-004/005 |
| `BR-SIG-002` | 报名项目状态校验 | 提交报名 | `signup_item.status = OPEN`（未关闭、未结束） | 拒绝 →「该报名项目已结束」 | SIG-004 |
| `BR-SIG-003` | 名额上限校验 | 提交报名 | `count(该项目的 APPROVED + PENDING 记录) < signup_item.quota`（**不允许超额；已裁决 2026-09-29，见 `signup.allow_over_quota=false` / §10.1 第 20 项**） | 拒绝 →「该报名名额已满」 | ADM-H01 |
| `BR-SIG-004` | 材料必填项 | 提交报名 | 按 `signup_item` 配置的表单字段逐项校验：`required=true` 的字段非空；附件类型的字段数量 ≥ 配置下限 | 拒绝 →「请完整填写报名信息」/「请上传{字段名}」 | SIG-005 |
| `BR-SIG-005` | 附件规格校验 | 上传材料 | 单文件 ≤ `upload_max_size_mb`（**默认 10MB**）；格式白名单（`jpg/jpeg/png/pdf`，可配置）；数量 ≤ `upload_max_count`（**默认 5**） | 拒绝 →「文件大小不得超过 {n}MB」/「仅支持 jpg/png/pdf 格式」 | SIG-005 |
| `BR-SIG-006` | 重复报名校验 | 提交报名 | 同一用户对同一 `signup_item` 不存在非终态记录（`PENDING`/`APPROVED`/`RETURNED`） | 拒绝 →「您已报名该项目，请勿重复提交」 | SIG-005 |
| `BR-SIG-007` | 审核流转 | 管理端审核 | 见 3.4.2 状态机；`RETURNED` / `REJECTED` **必须填意见** | 未填 →「请填写审核意见」 | ADM-H03 |
| `BR-SIG-008` | **退回后可重新提交的次数限制** | 重新提交 | `return_count < signup_max_resubmit`（**默认 3，可配置；已裁决 2026-09-29，见 D-09 / §10.1 第 19 项**）；每次重新提交 `return_count += 1` | 超限 →「已超过重新提交次数上限（{n} 次），请联系主办方」 | SIG-007、D-09 |
| `BR-SIG-009` | 重新提交窗口 | 重新提交 | 需仍在报名窗口内且项目 `status=OPEN` | 拒绝 →「报名已结束，无法重新提交」 | SIG-007 |
| `BR-SIG-010` | 现场签到规则 | 签到 | ①记录 `status=APPROVED`；②`checked_in=0`（不可重复）；③在签到窗口内（建议 = 活动/场次起止时间，可配置提前量）；④签到时校验实名一致性（报名人 = 入场人） | 未通过 →「报名未通过，无法签到」；重复 →「您已完成签到，不可重复签到」；未开始 →「签到尚未开始」 | SIG-008、ADM-H07 |
| `BR-SIG-011` | 手工补签 | 管理端补签 | 需 `adm:signup:checkin` 权限；必填补签原因；记录操作人 | 未填原因 →「请填写补签原因」 | ADM-H07 |
| `BR-SIG-012` | 报名人数与签到率统计 | 报表 | 报名数 = 非 `REJECTED` 记录数？→ 口径见 6.5 | — | ADM-B05 |

---

### 4.8 BR-MSG 留言与转让

#### 4.8.1 留言板：交易类内容拦截（硬约束 #3）

| 编号 | 规则描述 | 判定逻辑 | 处理与文案 |
|---|---|---|---|
| `BR-MSG-001` | 交易类关键词拦截（**核心**） | 发布留言前，对内容做**敏感词/正则匹配**（词库见 4.8.2）。命中 → 按 `message.intercept_action` 策略处理 | 见下 |
| `BR-MSG-002` | 命中策略（可配置） | 策略三选一（`ADM-I03 命中策略`）：①`REJECT` 直接拦截不展示（**默认，已裁决 2026-09-29**）—— 留言仍**落库留痕**（`hit_sensitive=1` + `sensitive_words` 记录命中词），运营可经 `idx_msg_hit_sensitive` 索引主动复核；②`REVIEW` 转人工审核（留言落 `message.status=PENDING` 审核态，C 端暂不展示）；③`REPLACE` 替换为 `***` 后放行。**取值与 `message.intercept_type` 列同名（已对齐，无需映射）** | `REJECT` →「留言包含违规内容（涉及票务交易），请修改后再发布」 |
| `BR-MSG-003` | 联系方式拦截 | 正则匹配手机号（11 位）、QQ/微信号关键词（"微信""VX""加我""私聊""私信"）、URL、二维码图案文本 | 同上策略处理 |
| `BR-MSG-004` | 发布频率限制 | 同一用户对同一 `event`：`5 分钟 内 ≤ 3 条`（**默认，可配置**）；同一内容禁止重复（内容去重，1 小时内同内容重复 → 拒绝） | 拒绝 →「留言过于频繁，请稍后再试」/「请勿重复发布相同内容」 |
| `BR-MSG-005` | 公告与引导 | 留言板顶部固定展示官方提示条 | 文案：「留言板仅供交流，禁止发布出票、收票、换票等交易信息；如需转让门票请使用官方『领取转让』功能」 |
| `BR-MSG-006` | 留言审核流转（管理端） | 管理端可执行：通过 / 隐藏 / 删除（逻辑删除）。默认 `message.status` 建议：`VISIBLE`（展示）/ `HIDDEN`（隐藏）/ `PENDING`（待审）/ `DELETED`（逻辑删除）。**该枚举已冻结（2026-09-29，见 D-10）** | 隐藏后 C 端不展示；删除为逻辑删除 | 
| `BR-MSG-007` | 用户举报 | C 端可举报留言，举报落库（举报人、留言、原因、时间）；管理端处置：忽略 / 隐藏留言 / 封禁用户 | 举报成功 →「举报已提交，我们会尽快处理」 |
| `BR-MSG-008` | 禁言/封禁 | `user.status = BANNED` 的用户不可发布留言 | 拒绝 →「账号已被限制，暂无法发布留言」 |
| `BR-MSG-009` | 留言归属 | 留言必须绑定 `event_id`；活动下架/结束后留言板可读不可发 | — |

#### 4.8.2 敏感词库（初版，**可配置**）

| 类别 | 词/模式（初版清单） |
|---|---|
| 出票/售票类 | 出票、售、卖票、低价出、便宜出、转让票、原价出、加价、溢价、代购、黄牛 |
| 收票/求票类 | 收票、求票、求一张、求两张、谁有票、多余的票、想要票 |
| 换票类 | 换票、互换、置换、换个日期、换场次 |
| 询价类 | 多少钱、价格、报价、多少出、价格私聊、价格可议 |
| 引流类 | 加我、私聊、私信、加微信、加V、VX、微信、QQ、电话、手机号、微信号、联系方式、扫码加 |
| 其他违规 | 外挂、代抢、脚本、抢票软件、刷票 |

> 词库由管理端 `ADM-I03` 维护，**改动即时生效（缓存刷新）**；本期为**纯社区展示**定位，不承载任何交易（硬约束 #3）。

#### 4.8.3 官方「领取转让」（不走留言板，**适用范围：仅门票 `ticket`**）

> **范围限定（最终裁决）**：官方转让**只服务门票 `ticket`**，**不服务通行证 `pass`**（通行证不可转让，见 BR-PASS-010）。

| 编号 | 规则描述 | 判定逻辑 | 违反文案 |
|---|---|---|---|
| `BR-MSG-010` | 发起转让条件（**仅门票**） | ①**凭证必须为票券 `ticket`**（转让单不承载其他类型凭证）；②发起人 = 票券归属人（`user_id` 校验）；③该票券 `status=UNUSED`；④`used_count=0`（未入场）；⑤未过期；⑥未在退款流程中；⑦`transfer_count < transfer_max_times`（**默认 1**）；⑧**并发约束**：同一票券同时只允许存在 1 条 `PENDING` 转让单 | 「已核销/已失效/已作废/退款中的票券不支持转让」/「该票券已转让过，不可再次转让」/「该票券的转让正在处理中，请勿重复发起」/「通行证为实名资质凭证，不支持转让」（`40901`） |
| `BR-MSG-010b` | 转让单结构（**单态，仅门票**） | 转让单 `transfer_record` **仅承载票券（`ticket`）转让，不设类型字段**；关联字段仅 `ticket_id`（必填），`biz_no` 冗余票券码便于追溯。**不设 `pass_id`，不存在通行证分支**（已裁决，覆盖此前多态设计） | 请求携带通行证 ID → 拒绝（`40901`） |
| `BR-MSG-011` | 领取条件 | ①领取人已登录；②领取人**已实名**（硬约束 #2）；③领取人 ≠ 发起人；④票券仍在转让有效期内（`transfer_expire_hours`，**默认 24**）；⑤领票后**占用**领取人的限购额度（见 D-11，默认占用） | 「请先完成实名认证后再领取」/「不能领取自己发起的转让」/「该转让已过期」 |
| `BR-MSG-012` | **一票一码唯一归属** | 领取成功后：原票券 `status=TRANSFERRED`（原二维码**立即失效**）；**新建一张 `UNUSED` 票券**（新 `ticket_code` + 新 HMAC 二维码）归属领取人；同一时刻**全站同一票券仅有 1 个有效码** | 并发领取 → 分布式锁 `biz:lock:transfer:claim:{transferId}`，仅第一个成功，其余 →「该票券已被他人领取」 |
| `BR-MSG-013` | 实名归属转移 | 转让后票券的 `realname_id` 改为领取人的实名；发起人的实名与本票券解绑 | — |
| `BR-MSG-014` | 转让后原票券状态 | 见 `BR-MSG-012`：原票券 `TRANSFERRED`（终态归档，C 端 Tab「已转让」） | — |
| `BR-MSG-015` | 转让合规声明 | 转让仅在**平台内官方功能**完成，**一律不走留言板**；平台记录完整转让流水（`transfer_record`）供 ADM-F05 追溯；**通行证一律不可转让** | — |

---

### 4.9 BR-RN 实名与限购

| 编号 | 规则描述 | 触发场景 | 判定逻辑 | 违反处理与文案 | 对应需求 |
|---|---|---|---|---|---|
| `BR-RN-001` | 证件类型 | 新增实名 | 本期仅支持 `ID_CARD`（中华人民共和国居民身份证），字段枚举预留但**仅开放一种** | 「暂仅支持中华人民共和国居民身份证」 | ME-008 |
| `BR-RN-002` | 证件号格式与校验位 | 新增实名 | 18 位，正则 `^[1-9]\d{5}(18|19|20)\d{2}(0[1-9]|1[0-2])(0[1-9]|[12]\d|3[01])\d{3}[\dXx]$`；校验位按 **GB 11643-1999 加权模 11** 算法校验；出生日期须为合法日期 | 拒绝 →「身份证号格式不正确，请检查后重新输入」 | ME-008 |
| `BR-RN-003` | 姓名格式 | 新增实名 | 2–30 个字符；允许中文、字母、间隔号 `·`；禁止数字与特殊符号（`·` 除外） | 「请输入真实的姓名」 | ME-008 |
| `BR-RN-004` | 一人多证与去重 | 新增实名 | 同一 `user_id` 下 `(id_card_no, name)` 唯一；**同一证件号全局唯一绑定**（一个证件号只能被一个用户绑定） | 「该证件号已被其他账号绑定，请勿重复实名」 | ME-008 |
| `BR-RN-005` | 实名数量上限 | 新增实名 | 单个用户最多绑定 `realname_max_count` 条（**默认 5，可配置**，用于家庭代购） | 「实名信息最多添加 {n} 条」 | ME-008 |
| `BR-RN-006` | **限购维度与计数口径** | 下单 | 限购按**身份证号**在**票种类别 × 场次**维度累计（**默认口径**，按 `ticket.ticket_category` 而非 `ticket_type_id`，见下）；`已购数量 = count(ticket JOIN order WHERE order.status ∈ {PAID, COMPLETED} AND realname_idcard = X AND ticket_category = C AND session_id = S)`。<br>**`ticket_category` 仅二值 `NORMAL` / `VIP`**（2026-09-29 裁决，原四值收为二值）：媒体 / 嘉宾 / 工作人员等**持证人**走 `pass` 通道、系统不为其发票，故不参与本口径 | 超限 →「该证件号已购买过本场次门票，超出限购数量（限购 {n} 张）」 | Q8、ADM-D04 |
| `BR-RN-007` | **限购额度释放规则** | 取消/退款 | ①`PENDING_PAY`（未支付）订单**不占用**限购额度（占库存不占限购）；②`CLOSED`（超时/取消）**不计入**限购；③`PAID`/`COMPLETED` **计入**限购；④退款成功（`REFUNDED`）后**释放**该额度（可再次购买）；⑤票券 `EXPIRED`（过期未用）**不释放**（已实际占用资源） | 释放需同步更新限购计数缓存 |
| `BR-RN-008` | 限购维度可配置 | 配置 | `ticket_type.limit_scope ∈ {PER_EVENT（活动维度）, PER_SESSION（场次维度）, PER_TICKET_TYPE（票种类别维度，**已裁决为默认**）}`；`limit_per_idcard`（**默认 1，可配置**）。计数粒度见 `BR-RN-006`（按 `ticket.ticket_category`，非 `ticket_type_id`）。<br>**硬性约束**：该值**不得比 `uk_ticket_identity` 的口径（证件 × 场次 × 票种类别，见 `BR-RN-014`）更粗**，否则 `BR-RN-014` 允许的「同一证件不同票种类别各一张」将永远不可达 —— `PER_SESSION` 与 `PER_EVENT` 均属此类，故不可作为默认值 | 规则变更不影响已生成订单（对齐 ADM-D04） |
| `BR-RN-009` | 脱敏展示 | 列表 / 详情 | 证件号脱敏 `110***********1234`（保留前 3 + 后 4）；手机号脱敏 `138****8888`；C 端"我的实名"列表**也脱敏**（仅新增时输入明文） | — | ADM-J03、非功能需求 |
| `BR-RN-010` | 加密存储 | 落库 | 证件号 **AES/国密加密存储**（`id_card_cipher`），另存 `id_card_hash`（HMAC-SHA256，用于唯一定位与限购统计）；**禁止明文落库** | — | 非功能需求 |
| `BR-RN-011` | 明文查看审计 | 管理端 | 仅超管/财务可发起，需**二次授权**（再次输入密码），单次授权仅当次有效，**必写 `admin_realname_audit` 审计**（操作人/IP/时间/对象） | 无权限 → 403 →「无实名信息查看权限」 | ADM-J03/J06 |
| `BR-RN-012` | 实名不可修改 | 编辑 | 实名信息（姓名/证件号）**不可修改**，只能删除后新增（`DELETE /api/realname/{id}`）；已产生订单的实名**不可删除** | 「该实名已用于购票，不可删除」 | ME-008 |
| `BR-RN-013` | 未成年人处理 | 下单 | 本期**不做特殊处理**（不作年龄校验、不作特殊票种），与"全员强制实名"一致 | — | Q6 |
| `BR-RN-014` | 一人一票一证（**数据库级唯一约束**） | 下单 | **同一证件 + 同一场次 + 同一票种类别，最多一张有效票**，由数据库唯一约束 **`uk_ticket_identity`** 强制：生成列 `ticket.dedup_key = CONCAT(realname_id, '-', IFNULL(session_id,0), '-', ticket_category)` 组成唯一键，**仅 `status ∈ {UNUSED, USED, TRANSFERRING, TRANSFERRED}` 参与约束**，`EXPIRED` / `VOIDED` 置 `NULL` 自动释放；允许同一微信账号为多个证件代买、同一证件不同场次/不同票种类别各一张；**退票（`VOIDED`）或过期（`EXPIRED`）后可重新购票** | 「同一证件在同一场次只能购买 1 张门票」→ 冲突提示如「该证件在本场次已购买过同类门票，无法重复购买」 | ME-008 |

---

### 4.10 BR-VOL 志愿者档案（V2 新增，2026-10-12 用户逐条裁决）

> **定位**：志愿者是**长期角色**，档案为**全局实体**（挂主办方、不绑活动），一人一档，
> 跨展会存在（「新老志愿者」概念）；每场活动再走「报名 + 排班」。
> 专属资格是**资格标识 + 每届单独申证入口**，不产生跨展会长期凭证 ——
> **不突破** `pass.event_id NOT NULL` 与 BR-PASS-007（有效期 = 活动结束时间）两条既有裁决。

| 编号 | 规则描述 | 触发场景 | 判定逻辑 | 违反处理与文案 | 对应需求 |
|---|---|---|---|---|---|
| `BR-VOL-001` | 志愿者档案为全局实体 | 建档 | `volunteer_profile` 挂 `user_id`（`uk_volunteer_profile_user` 一人一档），**无 `event_id`**；不区分展会，跨展会复用。**建档挂点唯一**：志愿者报名项（`signup_item.category = VOLUNTEER`）审核通过（APPROVED）时懒建档（实名取报名实名；缺实名则告警跳过）。C 端**不自动建档** | — | ME-VOL-01 |
| `BR-VOL-002` | 等级制（两档，不设更高档） | 展示 / 流程 | 由 `attendance_count` 派生（**不落列**）：`0–2 次 = 新志愿者（NEW）`、`≥3 次 = 老志愿者（SENIOR）`；阈值 `volunteer.elite_threshold`（§10.1 第 40 项）。等级**只影响**报名优先级排序 + 老志愿者申证快速通道标记，**不做荣誉展示、无其他福利** | — | ME-VOL-01 |
| `BR-VOL-003` | 有效出勤口径 | 出勤累计 | **报名审核通过（`signup_record.status = APPROVED`）且现场签到成功** = 1 次有效出勤；落独立流水 `volunteer_attendance`（`uk(signup_record_id)` 幂等，重复签到不重复计）；写入挂点 = 两个签到事务尾部（C 端自助 `CHECKIN_SELF` / 管理端补签 `CHECKIN_MANUAL`），且 `signup_item.category = VOLUNTEER` 才记 | — | ADM-H07 |
| `BR-VOL-004` | 专属资格自动点亮 | 出勤累计后 | `attendance_count ≥ 阈值(3) && violation_count = 0 && status = ACTIVE` → `exclusive_qualified = 1`，**系统自动**维护（无需申请）；记违规 / 拉黑自动熄灭，解除拉黑后重算恢复 | — | ME-VOL-01 |
| `BR-VOL-005` | 资格不失效、不降级（**2026-10-20 明确：资格 ≠ 凭证**） | 全流程 | 资格（`exclusive_qualified`）一旦点亮**永久有效**（拉黑除外），不因长期未出勤降级 / 收回；**但它只是「有资格申请」**，不是「有资格入场」——**每届入场仍须单独申领该届凭证并经运营审核**（见 BR-VOL-006）。C 端必须把「申领资格（永久）」与「本届凭证（一次）」分两行展示，禁止合并成「已点亮即可免票」 | — | ME-VOL-01 |
| `BR-VOL-006` | 逐届申证（**2026-10-20 重写：仅服务「非执勤老志愿者入场」**） | 申证 | **志愿者招募报名与通行证无关**：报名只产档案与出勤记录，不再自动发证。`VOLUNTEER` 证只发给「**够资深（SENIOR）+ 本届不执勤**」、想以**观众身份**入场的志愿者，走 C 端档案页按届发起：`pass_apply`（`pass_type = VOLUNTEER`）→ 运营人工审核（**本届放行与否由运营说了算**）→ 通过后发放**单届** `pass`（`valid_end = event.end_time`，现场走 volunteer 通道）。<br>**三条守卫**：① 档案须为 `ACTIVE`（无档案或已拉黑 → `41303` / `41302`）；② 等级须为 `SENIOR`（累计有效出勤 ≥ `volunteer.elite_threshold`=3，未达 → **`41306`**）；③ **本届不得在执勤名单**（该活动下存在 `signup_item.category = VOLUNTEER` 且 `signup_record.status = APPROVED` 的报名记录 → **`41307`**，此类人员凭签到后发放的 `STAFF` 证走 staff 通道）。<br>无材料 / 表单要求。老志愿者（≥3 次）在管理端审核列表显示**快速通道**标记（实时计算不落库）。<br>**退回后重提（2026-10-20）**：C 端独立重提端点已删除，**用户再点一次「申证」即为重提** —— 后端复用原申请单（`audit_status` 回 `PENDING`、`return_count + 1`、清空上一轮结论），不再新建单据；超过 3 次抛 `40913`。`PENDING` 期间重复点击仍按 `40902` 拒绝 | `41303` / `41302` / `41306` / `41307` / `40902`（同活动同类型一份）/ `40913`（重提超限） | ME-VOL-01 |
| `BR-VOL-007` | 拉黑 = 档案整体 BLACKLISTED | 管理端拉黑 | `volunteer_profile.status = BLACKLISTED`（原因必填留痕）：**不能再报名任何展会的志愿者**（含重新从新志愿者做起）、出勤停止累计、专属资格失效；**购票与入场完全不受影响**（不触达 `pass` / `order` / `ticket`，无任何票务拦截）。解除拉黑后出勤累计保留、等级按累计值恢复 | 报名被拒 → `41302`「您已被列入志愿者黑名单，暂无法参与志愿者活动」 | ADM 侧 |

**与其他规则的关系**：
- 免门票：志愿者证属 `pass` 八类之一，同受 BR-PASS-009 约束（凭实体证入场）；
- 不可转让：同 BR-PASS-010；
- 管理端权限点：`adm:volunteer:list/detail/violate/blacklist/unblacklist` + `adm:pass:apply:list/detail/audit`（V2 迁移种子，当前仅绑 SUPER_ADMIN，角色归属待评审）。

### 4.11 BR-COUPON 优惠券（使用与抵扣，2026-10-16 新增）

> **定位**：优惠券 = 营销资产（`coupon` 模板 + `coupon_grant` 每张券）。本期启用
> **C 端下单抵扣**链路（建单可携带 1 张券），管理端模板 / 发放已有；与退款的
> 交互（退款成功后是否退券）见 **D-17（待裁决）**，裁决前退款链路不动券。

| 编号 | 规则描述 | 触发场景 | 判定逻辑 | 违反处理与文案 | 对应需求 |
|---|---|---|---|---|---|
| `BR-COUPON-001` | 券归属与可用性 | 建单携带 `couponGrantId` | 券存在、`coupon_grant.user_id = 当前用户`、`status = UNUSED`、已到生效时间（`valid_start_time` 为空或 ≤ now） | `41101`「优惠券不存在或不可用」 | ME-010 |
| `BR-COUPON-002` | 一券一单（并发防重） | 建单核销 | 条件更新 `WHERE id = ? AND user_id = ? AND status = 'UNUSED'`，**命中行数 = 1 才继续**；同券并发仅一单成功 | 并发失败方 `41102`「该优惠券已被使用」；同单重复提交由 `X-Idempotency-Key` 返回原订单 | ME-010 |
| `BR-COUPON-003` | 有效期校验 | 建单核销 | `now ≤ coupon.valid_end_time`（空 = 不限） | `41103`「该优惠券已过期」 | ME-010 |
| `BR-COUPON-004` | 门槛校验 | 建单核销 | **可用范围内**票种小计 ≥ `coupon.min_amount`（0 = 无门槛） | `41104`「订单金额未达到优惠券使用门槛（满 {n} 元可用）」 | ME-010 |
| `BR-COUPON-005` | 适用范围与抵扣基数 | 建单核销 | `scope_type`：`ALL` 全场 / `EVENT`（`scope_ids` 含本单活动）/ `TICKET_TYPE`（与订单明细票种有交集）；**抵扣基数 = 范围内票种小计**（`ALL` / `EVENT` = 订单总额；`TICKET_TYPE` = 交集票种小计） | `41105`「该优惠券不适用于当前活动或票种」 | ME-010 |
| `BR-COUPON-006` | 抵扣计算与上限 | 建单核销 | `FULL_REDUCTION` / `CASH` 取 `discount_amount`；`DISCOUNT` 按 `(100 − discount_rate) / 100 × 基数`（折 ×10 口径，85 = 8.5 折）、`max_discount` 封顶；**抵扣 ≤ 基数**（实付不为负） | — | ME-010 |
| `BR-COUPON-007` | 回滚（取消 / 超时关单） | 订单 `PENDING_PAY → CLOSED` | 按 `order_id` 找 `status = USED` 的券：**未过期 → `UNUSED`（可再用）；已过期 → `EXPIRED`**；清 `order_id` / `used_amount` / `used_time` 并 `remark` 追加回退留痕；`coupon.used_count − 1`（下限 0）；幂等（券已非 `USED` 直接跳过）。**退款成功路径的券处理见 D-17** | — | ME-010 |

**与其他规则的关系**：
- 每单限用 1 张（`coupon.per_order_limit`，§10.1 第 43 项）；
- 抵扣与核销发生在**建单同一事务**内：预扣失败 / 锁库失败时券核销随事务一并回滚；
- 券状态四值 `UNUSED` / `USED` / `VOIDED` / `EXPIRED` 沿用 `coupon_grant.status` 既有枚举，不新增。

---

## 5. 校验规则清单

> 错误码方案：`E4xxyy`（HTTP 层建议返回 `200` + 业务码，或参数类错误返回 `400`；鉴权类返回 `401/403`）。
> 分段：`400xx` 通用/参数/鉴权；`401xx` 实名；`402xx` 订单；`403xx` 库存；`404xx` 支付；`405xx` 核销；`406xx` 退款；`407xx` 报名；`408xx` 留言/转让；`409xx` 通行证；`410xx` 活动/票种；`411xx` 优惠券使用与抵扣（2026-10-16 新增）；`413xx` 志愿者档案（V2 新增）。

| 规则编号 | 适用场景（接口/页面） | 校验内容 | 失败提示文案 | 建议错误码 |
|---|---|---|---|---|
| `BR-VAL-001` | 全部需登录接口 | JWT 有效且未过期 | 「登录已过期，请重新登录」 | 401 / `40001` |
| `BR-VAL-002` | 全部写接口 | 请求参数非空 + 类型 + 长度 | 「参数不合法」 | `40002` |
| `BR-VAL-003` | 资源归属接口（订单/票券/报名详情） | 资源 `user_id` = 当前 `userId` | 「无权访问该资源」 | 403 / `40003` |
| `BR-VAL-004` | `POST /api/realname` | 身份证格式 + 校验位（BR-RN-002） | 「身份证号格式不正确，请检查后重新输入」 | `40101` |
| `BR-VAL-005` | `POST /api/realname` | 证件号全局唯一（BR-RN-004） | 「该证件号已被其他账号绑定，请勿重复实名」 | `40102` |
| `BR-VAL-006` | `POST /api/realname` | 实名数量上限（BR-RN-005） | 「实名信息最多添加 {n} 条」 | `40103` |
| `BR-VAL-007` | `DELETE /api/realname/{id}` | 未被订单引用 | 「该实名已用于购票，不可删除」 | `40104` |
| `BR-VAL-008` | `POST /api/cart/items` | 票种开售（BR-BUY-006） | 「该票种暂未开售」/「该票种已停止售卖」 | `41001` |
| `BR-VAL-009` | `POST /api/cart/items` | 票种可售库存 > 0（BR-BUY-005） | 「该票种已售罄」 | `40301` |
| `BR-VAL-010` | `POST /api/cart/items` | 活动状态 `ON_SALE`（BR-BUY-007） | 「该活动已下架，无法购买」 | `41002` |
| `BR-VAL-011` | `POST /api/orders` | 已实名（BR-BUY-001） | 「购票需完成实名认证，请先完成实名登记」 | `40110` |
| `BR-VAL-012` | `POST /api/orders` | 按身份证限购（BR-BUY-002） | 「该证件号已购买过本场次门票，超出限购数量（限购 {n} 张）」 | `40211` |
| `BR-VAL-013` | `POST /api/orders` | 每单上限（BR-BUY-003） | 「单笔订单最多购买 {n} 张门票」 | `40212` |
| `BR-VAL-014` | `POST /api/orders` | 场次日期匹配（BR-BUY-008） | 「请选择要购买的场次日期」/「所选票种不适用于该场次日期」 | `40213` |
| `BR-VAL-015` | `POST /api/orders` | 入场人实名绑定（BR-BUY-014） | 「请为每张门票选择入场人实名信息」 | `40214` |
| `BR-VAL-016` | `POST /api/orders` | 库存预扣（BR-STK-001） | 「当前票种库存不足，请选择其他票种」 | `40302` |
| `BR-VAL-017` | `POST /api/orders` | 用户未被封禁（BR-BUY-015） | 「账号已被限制交易，请联系客服」 | `40215` |
| `BR-VAL-018` | `POST /api/orders/{id}/pay` | 订单状态合法（BR-PAY-001） | 「订单已关闭，无法支付」/「订单已超时，请重新下单」 | `40401` |
| `BR-VAL-019` | `POST /api/pay/notify` | 回调验签（BR-PAY-004） | （内部）验签失败 | `40402` |
| `BR-VAL-020` | `POST /api/pay/notify` | 金额一致（BR-PAY-002） | （内部）金额不一致 | `40403` |
| `BR-VAL-021` | `POST /api/admin/verify/scan` | 二维码签名（BR-VER 校验项 1） | 「票券码无效，请确认后重试」 | `40510` |
| `BR-VAL-022` | `POST /api/admin/verify/scan` | 票券存在（校验项 2） | 「票券不存在，请确认票券码是否正确」 | `40511` |
| `BR-VAL-023` | `POST /api/admin/verify/scan` | 票券状态（校验项 3） | `EXPIRED` →「该票券已失效，无法核销」；`VOIDED` →「该票券已作废，无法核销」；已核销 →「该票券已于 {时间} 核销」 | `40501`~`40505` / `40520` |
| `BR-VAL-024` | `POST /api/admin/verify/scan` | 场次日期匹配（校验项 6） | 「该票券不属于本场次，请核对日期」 | `40513` |
| `BR-VAL-025` | `POST /api/admin/verify/scan` | 有效期（校验项 7） | 「该票券已过期（有效期至 {time}），无法核销」 | `40514` |
| `BR-VAL-026` | `POST /api/admin/verify/scan` | 退款流程中（校验项 4） | 「该票券退款处理中，暂不可核销」 | `40512` |
| `BR-VAL-027` | `POST /api/admin/verify/{id}/revoke` | 撤销权限 + 时间窗口（BR-VER-011/012） | 「无撤销核销权限，请联系主管处理」/「已超过可撤销时间范围」 | 403 / `40506` |
| `BR-VAL-028` | `POST /api/admin/verify/{id}/revoke` | 撤销原因必填（BR-VER-013） | 「请填写撤销原因」 | `40518` |
| `BR-VAL-029` | `POST /api/orders/{id}/refund` | 可退条件（BR-REF-002~006） | 「已超过退票截止时间（活动开始前 {n} 小时），无法申请退票」等 | `40601`~`40603` |
| `BR-VAL-030` | `POST /api/orders/{id}/refund` | 无进行中申请（幂等） | 「您已提交过退票申请，请勿重复提交」 | `40604` |
| `BR-VAL-031` | `POST /api/admin/refund/{id}/first-review` | 审批权限 + 状态（BR-REF-007/007b） | 「当前状态不可初审」 | 403 / `40605` |
| `BR-VAL-032` | `POST /api/admin/refund/{id}/final-review` | 审批权限 + 状态 + 非同一人 | 「初审与复核不可为同一人」 | 403 / `40222`（`OrderErrorCode.REFUND_SAME_APPROVER`；旧文档 `40606` 与 C 端「已核销不可退」撞码） |
| `BR-VAL-033` | `POST /api/admin/refund/{id}/*-review` | 驳回意见必填（BR-REF-008） | 「请填写驳回原因」 | `40607` |
| `BR-VAL-034` | `POST /api/signup-records` | 报名窗口（BR-SIG-001） | 「报名尚未开始」/「报名已结束」 | `40704` |
| `BR-VAL-035` | `POST /api/signup-records` | 必填字段（BR-SIG-004） | 「请完整填写报名信息」 | `40711` |
| `BR-VAL-036` | `POST /api/signup-records` | 附件规格（BR-SIG-005） | 「文件大小不得超过 {n}MB」/「仅支持 jpg/png/pdf 格式」 | `40712` |
| `BR-VAL-037` | `POST /api/signup-records` | 重复报名（BR-SIG-006） | 「您已报名该项目，请勿重复提交」 | `40713` |
| `BR-VAL-038` | `POST /api/signup-records/{id}/resubmit` | 重新提交次数（BR-SIG-008） | 「已超过重新提交次数上限（{n} 次），请联系主办方」 | `40703` |
| `BR-VAL-039` | `POST /api/signup-records/{id}/checkin` | 状态 + 不可重复签到（BR-SIG-010） | 「报名未通过，无法签到」/「您已完成签到，不可重复签到」 | `40701` |
| `BR-VAL-040` | `POST /api/events/{id}/messages` | 敏感词拦截（BR-MSG-001~003） | 「留言包含违规内容（涉及票务交易），请修改后再发布」 | `40801` |
| `BR-VAL-041` | `POST /api/events/{id}/messages` | 发布频率 + 内容去重（BR-MSG-004） | 「留言过于频繁，请稍后再试」/「请勿重复发布相同内容」 | `40802` |
| `BR-VAL-042` | `POST /api/events/{id}/messages` | 用户未被封禁（BR-MSG-008） | 「账号已被限制，暂无法发布留言」 | `40803` |
| `BR-VAL-043` | `POST /api/transfers` | 转让条件（BR-MSG-010，**仅门票**） | 「已核销/已失效/已作废/退款中的票券不支持转让」/「该票券已转让过，不可再次转让」 | `40811` |
| `BR-VAL-043b` | `POST /api/transfers` | **通行证禁止转让**（BR-PASS-010；请求携带通行证 ID） | 「通行证为实名资质凭证，不支持转让」 | `40901` |
| `BR-VAL-044` | `POST /api/transfers/{id}/claim` | 领取条件（BR-MSG-011） | 「请先完成实名认证后再领取」/「不能领取自己发起的转让」/「该转让已过期」 | `40812` |
| `BR-VAL-045` | `POST /api/transfers/{id}/claim` | 并发唯一归属（BR-MSG-012） | 「该票券已被他人领取」 | `40813` |
| `BR-VAL-045b` | `POST /api/admin/refund/{id}/retry` | `FAILED → REFUNDING` 人工重试（BR-REF-020） | 「当前状态不可重试」 | `40608` |
| `BR-VAL-045c` | `POST /api/admin/pass/{id}/revoke` | 通行证吊销（`UNUSED` → `VOIDED`；核验不改状态，故不存在 `USED`）原因必填（BR-PASS-010） | 「请填写吊销原因」 | `40902` |
| `BR-VAL-046` | 管理端活动上架 | 已配场次 + 票种（3.5.2） | 「未配置场次或票种，无法上架」 | `41011` |
| `BR-VAL-047` | 管理端票种保存 | 开售时间 < 停售时间；价格 > 0（ADM-D02） | 「开售时间必须早于停售时间」/「票价必须大于 0」 | `41012` |
| `BR-VAL-048` | 管理端库存调整 | 调整后 `stock >= sold_stock`（BR-STK-006） | 「调整后总库存不得小于已售数量（当前已售 {n}）」 | `40303` |
| `BR-VAL-049` | 管理端库存调整 | 调整原因必填 | 「请填写库存调整原因」 | `40304` |
| `BR-VAL-050` | 管理端关单/作废/撤销 | 原因必填 + 二次确认 | 「请填写{操作}原因」 | `40221` / `40519` |
| `BR-VAL-051` | 管理端登录 | 账号 + 密码 + 图形验证码（ADM-A01） | 「验证码错误或已过期」/「账号或密码错误」 | `40011` / `40012` |
| `BR-VAL-052` | 管理端登录 | 失败锁定（ADM-非功能） | 「账号已锁定，请 {n} 分钟后重试」 | `40013` |
| `BR-VAL-053` | 管理端全部接口 | 越权（`@PreAuthorize`） | 403 →「无操作权限」 | 403 / `40021` |
| `BR-VAL-054` | 管理端实名明文查看 | 二次授权 + 审计（BR-RN-011） | 「无实名信息查看权限」 | 403 / `40121` |
| `BR-VAL-055` | `POST /api/redeem` | 兑换码有效 + 未使用 + 未过期（ME-011） | 「兑换码无效或已使用」 | `41101` |
| `BR-VAL-056` | 管理端导出 | 只读观察者禁止导出（ADM-M06） | 403 →「只读账号无导出权限」 | 403 / `40022` |
| `BR-VAL-057` | `POST /api/volunteer/pass-apply` | 志愿者申证须**在册档案**（BR-VOL-006；无档案不自动建档） | 「请先报名志愿者招募项目，审核通过后再申领通行证」 | `41303` |
| `BR-VAL-057b` | `POST /api/volunteer/pass-apply` | 须为 `SENIOR`（累计有效出勤 ≥ 阈值，BR-VOL-006 守卫 ②） | 「仅累计出勤满 3 次的老志愿者可申领观众通行证」 | **`41306`** |
| `BR-VAL-057c` | `POST /api/volunteer/pass-apply` | 本届不得在执勤名单（BR-VOL-006 守卫 ③） | 「您本届已在志愿者执勤名单，凭执勤证走 staff 通道」 | **`41307`** |
| `BR-VAL-058` | `POST /api/volunteer/pass-apply`、`POST /api/signup-records`（VOLUNTEER 项目） | 拉黑档案禁申证 / 禁报名（BR-VOL-007） | 「您已被列入志愿者黑名单，暂无法参与志愿者活动」 | `41302` |
| `BR-VAL-058b` | `POST|PUT /api/admin/signup/items` | 发证配置校验（BR-PASS-012）：`grant_pass_type` 非空时 `require_realname` 必须为 true；`grant_pass_type = STAFF` 时 `category` 必须为 `VOLUNTEER`；`grant_pass_type` 不接受 `VOLUNTEER` | 「配置发证的报名项必须要求实名」/「工作人员证仅适用于志愿者招募项」/「志愿者证请通过档案页申领」 | `40002` |
| `BR-VAL-058c` | 报名审核通过 / 签到成功（BR-PASS-012） | 发证前置：报名记录有实名、活动有 `end_time`；同事务发证，失败整体回滚；`uk_pass_source_signup` 幂等 | 「报名缺少实名，无法发证」 | `40002` / `40915` |
| `BR-VAL-059` | `POST /api/admin/pass-applies/{id}/audit` | 退回 / 未通过意见必填；APPROVED 同事务发证（`valid_end = event.end_time`）；重复审核幂等返回既有证（`uk_pass_apply`） | 「退回或未通过必须填写审核意见」/「该申请当前状态不允许审核」 | `40916` / `40915` |
| `BR-VAL-060` | `POST /api/admin/pass-applies/{id}/audit` | 实体通行证编号同活动内不可重号（`uk_pass_physical`，BR-PASS-005） | 「实体通行证编号在该活动中已存在」 | `40917` |
| `BR-VAL-061` | `POST /api/admin/volunteers/{id}/violation|blacklist` | 原因必填；重复拉黑 / 对未拉黑档案解除拉黑拒绝 | 「请填写原因」/「档案状态不允许该操作」 | `41304` / `41305` |

---

## 6. 计算规则与口径

### 6.1 价格区间

| 项 | 公式 | 边界 |
|---|---|---|
| 票价区间（TIC-006） | `min_price = MIN(ticket_type.price WHERE event_id = E AND status = ENABLED AND sale_start_time <= now)`；`max_price = MAX(同条件)` | 仅统计**已开售且启用**的票种；无有效票种 → 展示「暂无可售票种」；单票种 → 展示单值 `¥N`（不展示区间）；`min = max` 时同样展示单值 |
| 票种数量（TIC-006） | `COUNT(ticket_type WHERE event_id = E AND status = ENABLED)` | 展示「共 N 种」 |
| 展示单位 | 元（保留 2 位小数）；**存储与计算单位一律为「分」整数** | 展示层做 `/100` 转换，禁止浮点参与金额运算 |

### 6.2 订单金额构成

| 项 | 公式 |
|---|---|
| 商品金额 `total_amount` | `Σ(order_item.unit_price × order_item.quantity)`（分） |
| 优惠金额 `discount_amount` | `Σ 命中优惠（券面额 / 折扣）`，不超过 `total_amount`（分） |
| 应付金额 `pay_amount` | `total_amount - discount_amount`（分），**下限 0** |
| 实付金额 | = 微信回调 `total_fee`，必须等于 `pay_amount`（BR-PAY-002） |
| 已退金额 `refunded_amount` | `Σ(已成功 refund_apply.refund_amount)`，累计不超过 `pay_amount` |
| 净收入 | `Σ pay_amount − Σ refunded_amount`（成功支付订单口径） |

### 6.3 退款金额

| 项 | 公式 |
|---|---|
| 单票券应退额 | `round(order_item.unit_price × (order.pay_amount / order.total_amount))`（分）；`total_amount=0` 时取 0 |
| 分摊说明 | 优惠按**金额比例**分摊到每张票券；不退还优惠部分 |
| 退款手续费 | `refund_fee = 0`（本期免手续费，**可配置**） |
| 本次实际退款 | `refund_amount = Σ(本次申请的票券应退额) − refund_fee`，且 `Σ 已退 + 本次 ≤ pay_amount` |
| 尾差处理 | 分摊后各票券应退额之和与 `pay_amount` 的差额（四舍五入尾差），**归入最后一张退款的票券**，保证不超额、不遗漏 |

### 6.4 库存口径

| 项 | 公式 | 边界 |
|---|---|---|
| 可售库存 `available` | `stock − sold_stock` | 不得为负（BR-STK-007） |
| 已售/锁定 `sold_stock` | `Σ(未支付订单 quantity) + Σ(已支付且未退款 quantity)` | — |
| 售罄判定 | `available == 0` | 展示「已售罄」 |
| 库存调整流水 | `stock_adjust_log`（调整前后值、差值、原因、操作人、时间） | **每次调整必写** |

### 6.5 核销率口径（**重点**）

| 指标 | 公式 | 说明 |
|---|---|---|
| **核销率（票券口径，ADM-B01 原始定义）** | `COUNT(ticket WHERE status='USED' AND event_id=E) / COUNT(ticket WHERE event_id=E)` | 对齐 ADM-B01：**已核销票券 / 已出票券**。分母 = 该活动/场次已出票券总数（含 `UNUSED`/`USED`/`EXPIRED`/`VOIDED`/转让态） |
| **核销率（推荐口径，D-12）** | `COUNT(ticket WHERE status='USED' AND event_id=E) / COUNT(ticket WHERE event_id=E AND status != 'VOIDED')` | **建议采用**：分母**排除已作废 `VOIDED`** 的票券（退款作废会拉低核销率，失真）。**需业务确认（D-12）**。注意：`EXPIRED`（自然失效）**保留在分母**，因为它代表「已出票但未使用」 |
| **入场人次口径** | `Σ verify_record（未撤销）` | VIP 票多次入场时，人次 > 票券数（BR-VER-006），与票券口径**不等价** |
| **免票人员不计入场人次** | 无需特殊处理，口径天然成立 | **工作人员与志愿者凭实体通行证入场，不产生票券、不写 `verify_record`**（`verify_record.ticket_id` 非空，只承载票券核销），因此不入「入场人次」与「核销率」统计。`pass` 的核验只累加 `pass.verify_count`，与报表口径完全隔离（2026-09-29 裁决） |
| 撤销核销的影响 | 已撤销的 `verify_record` **不计入**核销数与人次 | 以 `verify_record.revoked_at IS NULL` 过滤 |
| 上座率（ADM-M02） | `已售 / event_session.capacity` | `capacity` 缺失时展示「待配置」 |

### 6.6 销售统计口径

| 指标 | 公式 | 说明 |
|---|---|---|
| 销售额（GMV） | `Σ pay_amount WHERE order.status IN (PAID, COMPLETED, REFUND_APPLYING, REFUNDED 已支付部分)` | 以**支付成功**为准；`PENDING_PAY`/`CLOSED` 不计入 |
| 订单量 | `COUNT(order WHERE status != CLOSED 未支付)` → 建议 `COUNT(order WHERE status IN (PAID, COMPLETED, REFUND_APPLYING, REFUNDED))` | 区分「下单量（含未支付）」与「支付订单量」（ADM-B01 明确区分） |
| 下单量 | `COUNT(order)`（含 `PENDING_PAY`/`CLOSED`） | 用于转化率分析 |
| 支付订单量 | `COUNT(order WHERE status != PENDING_PAY AND status != CLOSED)` | — |
| 支付转化率 | `支付订单量 / 下单量` | 分母 0 → 展示 `—` |
| 退款额 | `Σ refund_amount WHERE refund_apply.status = REFUNDED` | 按退款成功时间归集：**归集到退款成功日**，非下单日（跨月场景需明确，见 D-13） |
| 净收入 | `销售额 − 退款额` | — |
| 报名数 | `COUNT(signup_record WHERE status != REJECTED)` → **建议口径**：审核通过率 = `APPROVED / (APPROVED + RETURNED + REJECTED)`，报名数 = 提交总数 | 需在管理端报表中标注口径 |
| 签到率 | `COUNT(signup_record WHERE checked_in=1 AND status=APPROVED) / COUNT(signup_record WHERE status=APPROVED)` | 分母 0 → 展示 `—` |
| 票种销量 | `Σ order_item.quantity WHERE order.status IN (PAID, COMPLETED,...)` | 按票种维度 |
| 统计时区 | 全部按 **Asia/Shanghai（UTC+8）** 自然日/自然时归集 | 见 7.6 |

### 6.7 报表口径边界

| 边界 | 处理 |
|---|---|
| 跨日订单 | 按**支付成功时间**归属统计日（非下单时间） |
| 部分退款 | 销售额按支付全额计入；退款额按实际退款额单列；净收入自然扣减 |
| 已取消活动 | 该活动订单仍计入历史报表（数据不删除） |
| 实时看板 vs 日报 | 看板走实时查询（含当日未闭合数据）；日报走**预计算**（每日 04:00 落库），两者口径**必须一致**（ADM-B01 验收要点） |
| 退款中的订单 | 销售额计入，退款额暂不计入（待 `REFUNDED` 后计入） |
| 空数据 | 展示空态，**不显示 0 值假数据**（ADM 10.2 规范） |

---

## 7. 异常分支与边界条件

> 每条 = 「现象 → 处理策略 → 兜底方案」。

### 7.1 并发抢票与超卖

| 项 | 内容 |
|---|---|
| **现象** | 高并发下多个请求同时扣减同一票种库存，导致超卖（`available < 0` 或 DB 与 Redis 不一致） |
| **处理策略** | ①Redis 预扣用 **Lua 原子脚本**（读-判-扣一步完成，BR-STK-001）；②DB 侧用 `version` 乐观锁 + 条件更新 `UPDATE ... SET sold_stock = sold_stock + n WHERE id = ? AND stock - sold_stock >= n`；③条件更新影响行数 = 0 → 视为并发失败，回滚 Redis 预扣并提示「库存不足」 |
| **兜底** | 库存对账补偿任务（BR-STK-009）以 DB 为准修正 Redis；**超卖率必须为 0**（非功能需求），若出现 `available < 0` 立即告警并人工介入 |

### 7.2 支付回调乱序 / 重复 / 丢失

| 场景 | 现象 | 处理策略 | 兜底方案 |
|---|---|---|---|
| 重复回调 | 微信多次推送同一笔支付 | 按 `transaction_id` 幂等去重（BR-PAY-003），已处理直接返回 SUCCESS | `payment_record` 唯一索引兜底 |
| 乱序回调（先成功后失败通知） | 极少见；支付成功回调晚于其他通知 | 以**支付成功**为终态，`PAID` 后其他通知一律幂等跳过 | 主动查单校正（BR-PAY-006） |
| **关单后收到成功回调** | 用户超时关单瞬间完成支付 | **以支付为准**：订单 `CLOSED → PAID`，补回库存占用，出票，标记「关单后补支付」（BR-PAY-005） | 异常单进运营复核列表，必要时协助退款 |
| 回调丢失 | 微信未成功推送 | 定时任务在超时前**主动查单**（BR-PAY-006） | 查单发现已支付 → 幂等补出票；对账任务（ADM-E06）日终核对差异单 |
| 回调金额不一致 | 篡改或配置错误 | 不出票，告警，人工核对（BR-PAY-002） | 冻结出票，客服介入 |

### 7.3 下单中途票种停售 / 活动下架

| 项 | 内容 |
|---|---|
| **现象** | 用户已在购物车/下单页停留，期间票种被停售或活动被下架 |
| **处理策略** | ①**加购**时已校验一次；②**点击结算/提交订单**时**重新全量校验**（BR-BUY-006/007），失败即拒绝；③购物车列表页对失效项**标灰**并给出提示（BR-BUY-011） |
| **兜底** | 已成功生成的订单**不受后续停售/下架影响**：仍可支付、仍可出票、**仍可核销**（3.5.3 下架不阻断核销） |

### 7.4 活动下架/结束后已有票券的核销

| 场景 | 规则 |
|---|---|
| 活动 `OFF_SHELF`（下架） | 已有票券**仍可核销**；核销只校验票券状态与场次时间，**不校验 `event.status`**（ADM-C02 验收要点） |
| 活动 `FINISHED`（结束） | 定时任务将未核销票券置 `EXPIRED`；此后**不可核销**；已核销票券保持 `USED` |
| 结束时刻正在核销 | 加锁保证原子性；以**核销请求落库时刻**是否 ≤ `session.end_time` 判定；临界点（±1 秒）以服务端时间为准 |
| 管理端误下架 | 支持重新上架（`OFF_SHELF → ON_SALE`），不影响票券 |

### 7.5 跨天场次与凌晨时段

| 项 | 内容 |
|---|---|
| **现象** | 漫展场次可能延续至次日凌晨（如 10:00–次日 02:00），"按天购票"的日期归属易错 |
| **处理策略** | ①`event_session` 使用 `session_date`（归属日）+ `start_time` + `end_time` **完整 DATETIME**；②凌晨时段**归属开始日**（即 `session_date = 开始日`），不按自然日 0 点切分；③票券有效期 = `[session.start_time − early_entry, session.end_time]`；④核销校验用**完整时间戳比较**，不比较"日期" |
| **兜底** | 管理端场次配置时校验 `end_time > start_time`；若 `end_time` 跨天则允许且明示「次日」；前端展示为「{日期} 10:00 – 次日 02:00」 |

### 7.6 时区处理

| 项 | 约定 |
|---|---|
| 统一时区 | **Asia/Shanghai（UTC+8）**，单地域业务，不做多时区 |
| JVM | `-Duser.timezone=Asia/Shanghai`（或 `spring.jackson.time-zone` + `connectionTimeZone`） |
| DB | MySQL 连接 `serverTimezone=Asia/Shanghai`；`DATETIME` 存东八区本地时间 |
| 前端 | 小程序/Web 均按东八区展示；跨端展示禁止使用设备本地时区做业务计算 |
| 定时任务 | 所有 cron 按东八区执行（`@Scheduled(cron=..., zone="Asia/Shanghai")`） |

### 7.7 库存不足时购物车部分结算

| 项 | 内容 |
|---|---|
| **现象** | 购物车 3 个票种，结算时其中 1 个库存不足 |
| **处理策略** | 逐项预扣；**部分成功不整单失败**（BR-BUY-012）：成功项继续下单，失败项剔除 |
| **兜底** | 返回明细（成功/失败项）；前端提示「{票种名} 库存不足，已自动移除」；用户可重新选择 |

### 7.8 VIP 票多次入场跨场次

| 项 | 内容 |
|---|---|
| **现象** | VIP 票 `entry_limit=N`，活动多日，用户跨场次多次入场 |
| **处理策略** | VIP 票**默认绑定活动维度**（不绑定单一 `session_id`）→ 可在活动内任意场次核销 `N` 次；每次核销 `used_count += 1`，达上限才 `USED`（BR-VER-006） |
| **兜底** | 若 VIP 票要求限定单场次，则 `session_id` 非空，核销时强校验场次匹配（校验项 6）；配置差异由 `ticket_type.session_bind_type ∈ {EVENT_WIDE, SINGLE_SESSION}` 控制（**已裁决 2026-09-29，见 D-14 / §10.1 第 8 项**） |
| **展示** | C 端票券详情展示「已入场 {used_count}/{N} 次」 |

### 7.9 退款时库存已被售出

| 项 | 内容 |
|---|---|
| **现象** | 退款申请审批期间，票种库存已售罄；退款成功后回滚库存，又出现可售名额 |
| **处理策略** | ①**审批期间不回滚**库存（BR-REF-023）；②退款成功才回滚（若 `refund_rollback_stock=true`）；③回滚经 `StockService` 原子操作，不影响已售数量一致性 |
| **兜底** | **本项目按展会类处理：默认 `refund_rollback_stock=false`**（**已裁决（2026-09-29）**），库存只减不增、退款额照退。如需回滚的驻场类票种，由运营逐票种开启 |

### 7.10 Redis 与 DB 数据不一致

| 项 | 内容 |
|---|---|
| **现象** | Redis 库存缓存与 DB `stock − sold_stock` 不一致（缓存击穿、实例重启、脚本异常） |
| **处理策略** | ①所有库存写操作**先 DB 后 Redis**（或先 Redis 预扣再 DB，失败回滚）；②库存对账补偿任务定期比对（BR-STK-009）；③偏差 > 阈值 → 以 **DB 为准**覆盖 Redis + 告警 |
| **兜底** | Redis 完全不可用 → 降级为**直连 DB 条件更新**扣库存（性能下降但保证正确性），并告警；恢复后重建缓存 |
| **幂等** | 补偿任务对同一票种加锁 `biz:lock:job:stock-reconcile`，避免多实例重复执行 |

### 7.11 其他边界

| # | 场景 | 处理 |
|---|---|---|
| 1 | 订单创建成功但库存回滚失败 | DB 事务保证「订单创建 + 库存预扣」原子；Redis 扣减失败则整体失败并提示重试 |
| 2 | 出票中途部分失败 | 出票在同一事务；任一张失败整体回滚，订单保持 `PENDING_PAY`，回调返回失败触发微信重推 |
| 3 | 用户重复点击"立即购买" | 前端置灰 + 服务端用请求幂等（`requestId`/防重令牌，**可配置**）；短时间重复订单可合并或提示「有未支付订单，是否继续支付」 |
| 4 | 二维码被截图分享给他人 | 二维码仅作**凭证载体**，核销时必须核对**票券实名**与入场人一致（建议核销页展示入场人姓名脱敏）；发现冒用 → 现场人工处置 |
| 5 | 实名信息被多账号使用 | BR-RN-004 全局唯一约束直接阻断 |
| 6 | 管理端并发审批同一退款单 | 分布式锁 `biz:lock:refund:review:{refundId}`（BR-REF-010） |
| 7 | 核销员账号在活动前离职 | 管理端批量停用（ADM-A02）；停用后在线令牌即刻失效 |
| 8 | 系统时间被篡改 | 服务端 NTP 同步；业务时间**只信任服务端时钟**，不信任客户端传参 |
| 9 | 优惠券/兑换码重复使用 | 兑换/核销幂等（`ME-011` 验收要点：兑换幂等）；券状态加唯一约束 |
| 10 | 报表导出大数据量阻塞 | 走异步任务 + 消息通知（ADM-E05/M06 阈值 > 1 万行，**已裁决 2026-09-29，见 `report.async_export_threshold=10000` / §10.1 第 35 项**） |

---

## 8. 权限规则矩阵

### 8.1 C 端：三态 × 操作

> 三态：**未登录** → **已登录** → **已实名**（实名是购票/核销入场的强制门槛，非全部操作门槛）。

| 操作 | 未登录 | 已登录（未实名） | 已实名 | 归属校验 | 备注 |
|---|:--:|:--:|:--:|---|---|
| 浏览活动列表/详情 | ✅ | ✅ | ✅ | — | 免登录（SYS-001） |
| 查看票种价格/库存 | ✅ | ✅ | ✅ | — | 只读 |
| 查看留言板 | ✅ | ✅ | ✅ | — | 免登录 |
| 微信授权登录 | ✅ | — | — | — | `/api/auth/wx-login` |
| 报名提交 | ❌ | ✅ | ✅ | — | 报名**不强制**实名（Q6） |
| 查看我的报名记录 | ❌ | ✅ | ✅ | ✅ 仅本人 | — |
| 现场签到 | ❌ | ✅ | ✅ | ✅ 仅本人 | 需报名已通过 |
| **加入购物车** | ❌ | ✅ | ✅ | — | 加购不强制实名（BR-BUY-010） |
| **下单（创建订单）** | ❌ | **❌（引导实名）** | ✅ | — | BR-BUY-001 |
| 支付 | ❌ | ❌ | ✅ | ✅ 仅本人订单 | BR-PAY-001 |
| 查看票券/订单 | ❌ | ✅ | ✅ | ✅ 仅本人 | — |
| **核销入场**（出示票券） | ❌ | ❌ | ✅ | ✅ 仅本人 | 核销由管理端执行 |
| 发布留言 | ❌ | ✅ | ✅ | — | 需过敏感词校验 |
| **发起转让（仅门票）** | ❌ | ❌ | ✅ | ✅ 仅本人票券 | ME-012；**通行证不可转让**（BR-PASS-010） |
| **领取转让（仅门票）** | ❌ | **❌（引导实名）** | ✅ | 非本人发起 | BR-MSG-011 |
| **查看我的通行证** | ❌ | ✅ | ✅ | ✅ 仅本人 | 三态 Tab（有效/已失效/已作废）；**无转让入口**；不展示核验次数（资格无「用几次」概念，2026-10-20） |
| 实名管理（新增/删除） | ❌ | ✅ | ✅ | ✅ 仅本人 | — |
| 申请退票 | ❌ | ❌ | ✅ | ✅ 仅本人订单 | BR-REF-001 |
| 优惠券/兑换码 | ❌ | ✅ | ✅ | ✅ 仅本人 | — |

### 8.2 管理端：6 类角色 × 关键操作

> 图例：`●` 允许　`◐` 受限/仅读　`—` 禁止。
> 角色来源 `PRD.md（管理端篇）` 3.2：超级管理员 / 运营 / 审核员 / 财务 / 核销员 / 只读观察者。

| 关键操作 | 权限点 | 超级管理员 | 运营 | 审核员 | 财务 | 核销员 | 只读观察者 |
|---|---|:--:|:--:|:--:|:--:|:--:|:--:|
| 活动创建/编辑/删除 | `adm:event:*` | ● | ● | — | — | — | — |
| 活动上架/下架 | `adm:event:publish` | ● | ● | — | — | — | — |
| 票种 CRUD / 价格 | `adm:tickettype:*` | ● | ● | — | ◐（仅价格只读） | — | — |
| 库存调整（含流水） | `adm:tickettype:stock` | ● | ● | — | — | — | — |
| 订单查询/详情 | `adm:order:view` | ● | ◐ | — | ● | — | ◐ |
| 关闭订单 | `adm:order:close` | ● | ● | — | — | — | — |
| 退款初审 | `adm:refund:first-review` | ● | ● | — | ● | — | — |
| **退款复核** | `adm:refund:final-review` | ● | — | — | ● | — | — |
| 执行退款（系统） | — | 系统自动 | — | — | — | — | — |
| 票券查询/详情 | `adm:ticket:view` | ● | ◐ | — | ◐ | ◐ | ◐ |
| 票券补发 | `adm:ticket:reissue` | ● | ● | — | — | — | — |
| 票券作废 | `adm:ticket:void` | ● | ● | — | — | — | — |
| **扫码/手工核销** | `adm:verify:scan` | ● | — | — | — | ● | — |
| **通行证扫码查身份**（只读，不核销） | `adm:pass:scan` | ● | ● | — | — | ●（**仅脱敏**） | — |
| 通行证实名明文查看 | `adm:pass:identity` | ● | ● | — | — | **—** | — |
| 核销记录查询 | `adm:verify:view`（全局另需 `adm:verify:view:all`） | ● | ●（全局） | — | — | ●（**仅本人**） | **—**（V14 已收回） |
| **撤销核销** | `adm:verify:revoke` | **●** | **●** | — | — | **—** | — |
| 报名项目 CRUD | `adm:signup:item` | ● | ◐ | — | — | — | — |
| 报名审核（通过/退回/未通过） | `adm:signup:audit` | ● | ◐ | ● | — | — | — |
| 报名材料下载 | `adm:signup:material:download` | ● | ◐ | ● | — | — | — |
| 现场签到/补签 | `adm:signup:checkin` | ● | ◐ | ● | — | — | — |
| 留言审核（通过/隐藏/删除） | `adm:message:audit` | ● | ◐ | ● | — | — | — |
| 敏感词库维护 | `adm:message:sensitive` | ● | ● | ◐ | — | — | — |
| 用户查询 | `adm:user:view` | ● | ◐ | ◐ | ◐ | — | ◐ |
| **实名信息查看（脱敏）** | `adm:user:realname:view` | ● | — | — | ● | — | — |
| **实名明文查看（二次授权）** | `adm:user:realname:reveal` | ● | **—** | **—** | ● | — | — |
| 用户封禁/解封 | `adm:user:ban` | ● | ◐ | — | — | — | — |
| 优惠券/兑换码管理 | `adm:marketing:*` | ● | ● | — | ◐ | — | — |
| 销售/核销报表 | `adm:report:sales` / `adm:report:verify` | ● | ◐ | — | ● | —（V13 已收回巡场看板） | ◐ |
| 支付对账 | `adm:report:reconcile` | ● | — | — | ● | — | ◐ |
| **导出文件** | `adm:*:export` | ● | ● | — | ● | — | **—**（只读禁导出） |
| 角色/账号/菜单管理 | `adm:system:*` | ● | — | — | — | — | — |
| 操作日志/登录日志 | `adm:system:log` | ● | — | — | — | — | ◐ |

**硬性约束（对齐 ADM 3.3 / Q18）**
1. **撤销核销仅超级管理员与运营可用**，核销员**无** `adm:verify:revoke` 权限（硬约束 #11）。
2. **核销员**登录后仅可见「核销管理」菜单（菜单级隔离）。
3. **只读观察者**可读全部业务模块，但**不允许任何写操作与导出**。**例外：核销管理模块整体不可见** —— `adm:verify:view` 已于 V14 从 VIEWER 收回，核销记录只给超管 / 运营 / 核销员。
4. **运营/审核员永久不可见实名明文**（ADM-J03）。
5. 所有越权请求后端必须返回 **403**，前端同时隐藏入口。
6. 退款**初审人与复核人不得为同一账号**（BR-REF-007b，可配置）。**2026-11-11 已落地**：`RefundReviewService#doReview` 复核分支比对 `first_reviewer_id`，命中即返回 `40222` / HTTP 403；实测同一账号初审+复核被拒、换账号复核放行。
7. **核销记录的数据可见性是后端硬约束**：不持 `adm:verify:view:all` 的账号查询 `/verify/records` 时，服务端**忽略**请求里的 `verifyAdminId` 并强制覆写为当前登录人（核销员只看得到自己的记录）。前端隐藏筛选器/按钮只是体验优化，不构成安全边界。

---

## 9. 定时任务规则

> **强制要求（ARCHITECTURE 第 8 章）**：所有定时任务方法必须带分布式锁，锁 key 统一 `biz:lock:job:{任务名}`；并提供配置开关 `manzhan.job.enabled`。

| # | 任务名 | 归属服务 | 执行频率 | 职责与判定逻辑 | 幂等设计 | 失败重试 | 分布式锁 key |
|---|---|---|---|---|---|---|---|
| 1 | `order-timeout-close` | `manzhan-api-c` | 每 1 分钟 | 扫描 `order.status=PENDING_PAY AND created_at < now - {pay_timeout_minutes}` → 关单 + 释放库存（BR-PAY-007、BR-STK-004） | 按 `order_id` 判重；已 `CLOSED` 直接跳过；单订单状态条件更新 `WHERE status='PENDING_PAY'` | 单条失败不影响其余；记录失败订单，下轮重扫 | `biz:lock:job:order-timeout-close` |
| 2 | `order-pay-query` | `manzhan-api-c` | 每 2 分钟 | 对接近超时（剩余 ≤ 3 分钟）仍为 `PENDING_PAY` 的订单**主动查单**（BR-PAY-006） | 按 `order_id` 幂等；查到已支付走 `BR-PAY-003` 幂等出票 | 微信查询失败重试（指数退避，最多 3 次） | `biz:lock:job:order-pay-query` |
| 3 | `ticket-expire` | `manzhan-api-c` | 每小时 | `ticket.status=UNUSED AND session.end_time < now` → 置 `EXPIRED`；`pass` 同规则按 `valid_end` | 条件更新 `WHERE status='UNUSED'`；重复执行无影响 | 分批（每批 1000）处理，失败重试下一轮 | `biz:lock:job:ticket-expire` |
| 4 | `event-finish` | `manzhan-api-c` | 每小时 | `event.status IN (ON_SALE, OFF_SHELF) AND now > event.end_time` → 置 `FINISHED`；未核销票券置 `EXPIRED`；`PAID` 订单批次置 `COMPLETED`（3.5.2） | 条件更新；按 `event_id` 分批 | 失败记录并重试 | `biz:lock:job:event-finish` |
| 5 | `signup-notify` | `manzhan-api-c` | 每 5 分钟 | 扫描待推送的报名审核结果（`notify_status=0`）→ 发送微信订阅消息（SIG-007） | 以 `signup_record.id + 消息类型` 为幂等键；推送成功后置 `notify_status=1` | 微信推送失败重试（最多 3 次），超限标失败待人工 | `biz:lock:job:signup-notify` |
| 6 | `transfer-expire` | `manzhan-api-c` | 每 10 分钟 | `transfer_record.status=PENDING AND now > created_at + {transfer_expire_hours}` → 置 `EXPIRED`，原**票券**回 `UNUSED`（BR-MSG-012/3.7.2；**仅门票，无通行证分支**） | 条件更新；原票券状态回退带 `WHERE status='TRANSFERRING'` | 失败重试下一轮 | `biz:lock:job:transfer-expire` |
| 7 | `stock-reconcile` | `manzhan-api-c` | 每 5 分钟 | 比对 `biz:stock:ticket_type:{id}` 与 DB `stock − sold_stock`，偏差则**以 DB 为准**覆盖 Redis + 告警（BR-STK-009、7.10） | 按票种加锁；覆盖写为全量赋值（天然幂等） | 偏差持续存在则重复告警（限频） | `biz:lock:job:stock-reconcile` |
| 8 | `refund-retry` | `manzhan-api-admin` | 每 5 分钟 | `refund_apply.status=REFUNDING AND retry_count < {refund_max_retry}` → 重新调用微信退款；`retry_count` 达上限时 **置 `FAILED`**（BR-REF-020） | 以 `out_refund_no` 幂等；微信重复退款请求返回原结果；置 `FAILED` 用条件更新 `WHERE status='REFUNDING'` 防重复 | 指数退避 5/15/60 分钟；转 `FAILED` 后进入**「退款失败待处理」视图**并告警 | `biz:lock:job:refund-retry` |
| 9 | `refund-query` | `manzhan-api-admin` | 每 10 分钟 | 对 `REFUNDING` 超 10 分钟未终态的单**主动查询**微信退款结果：成功则置 `REFUNDED` 并回滚库存；**`FAILED` 不参与自动重试**（`FAILED` 仅由人工触发 `FAILED → REFUNDING`） | 按 `out_refund_no` 幂等；已 `REFUNDED`/`FAILED` 跳过 | 查询失败重试 | `biz:lock:job:refund-query` |
| 10 | `pay-reconcile` | `manzhan-api-admin` | 每日 03:00 | 拉取/核对微信支付对账单，与 `payment_record` 比对，输出差异单（ADM-E06、ADM-M05） | 按对账日期幂等（同日重复对账覆盖结果）；结果留档只读 | 下载失败重试（最多 3 次）；次日补对 | `biz:lock:job:pay-reconcile` |
| 11 | `report-precompute` | `manzhan-api-admin` | 每日 04:00 | 预计算销售日报、场次报表并落库（ADM-M01/M02、6.6） | 按 `(报表类型, 统计日)` 唯一键 upsert；重复执行结果一致 | 失败重试 1 次；缺失日报次日回补 | `biz:lock:job:report-precompute` |
| 12 | `admin-log-archive` | `manzhan-api-admin` | 每月 1 日 | 归档 6 个月前的 `admin_operation_log` / `admin_login_log`（冷数据），**不删除**（ADM 非功能需求） | 按归档批次幂等；已归档跳过 | 失败重试；告警 | `biz:lock:job:admin-log-archive` |
| 13 | `signup-item-close` | `manzhan-api-admin` | 每小时 | 报名项目 `signup_end_time` 已过 → 置 `CLOSED`，停止接收报名 | 条件更新 | 失败重试 | `biz:lock:job:signup-item-close` |
| 14 | `order-completed-batch` | `manzhan-api-c` | 每小时 | 订单下票券全部为 `USED`/`EXPIRED`/`VOIDED`/`TRANSFERRED`（无 `UNUSED`/`TRANSFERRING`）且订单仍 `PAID` → 置 `COMPLETED`（3.1.2） | 条件更新 `WHERE status='PAID'` | 失败重试 | `biz:lock:job:order-completed-batch` |
| 15 | `file-object-gc` | `manzhan-api-admin` | 每日 03:30 | 回收**孤儿上传文件**：`file_object` 中「创建已超 `manzhan.storage.gc-retention-days`（默认 90 天）**且** 近期无访问 **且** 无业务引用」的条目 → 先删物理文件、成功后再逻辑删台账行 | 四条件与；删除前对 21 个引用列做实时扫描，**任一命中即不删** | 单条失败不中断整轮；**引用扫描失败则整轮失败、一个都不删** | `biz:lock:job:file-object-gc` |

**通用实现约定**

| 项 | 约定 |
|---|---|
| 锁实现 | Redisson `tryLock`（带 lease time，`waitTime=0`，拿不到锁直接跳过本轮），锁 key 前缀 `biz:lock:job:` |
| 任务开关 | `manzhan.job.enabled=false` 时所有任务不执行（本地调试用） |
| 执行归属 | 严格按上表；**同一任务不得在两个服务中都注册**（避免双跑） |
| 失败告警 | 任何任务连续失败 ≥ 3 次 → 告警（钉钉/邮件/日志 ERROR） |
| 执行日志 | 记录任务名、开始/结束时间、处理条数、成功/失败数、耗时；耗时超阈值告警 |
| 事务粒度 | 单条处理独立事务（避免大批量长事务锁表）；批量分页处理（每批 ≤ 1000） |

**`file-object-gc` 补充说明（2026-10-12 新增第 15 个任务）**

- 删除判据是**四个条件与**：① `created_at < now - N 天`；② `last_access_at < now - N 天` 或从未访问；
  ③ `ref_count = 0`（**仅便宜过滤器，不是正确性保证**）；④ 删除前**实时引用扫描无命中**（权威判据）。
- `last_access_at` 的刷新口径 = **签发即计访问**：管理端 `API-SIG-08`（材料列表）与
  `API-SIG-09`（材料下载）两处签发签名 URL 时刷新。口径偏保守 —— 宁可多留，不可误删证件影像。
- **被引用的文件永不删除**：引用扫描覆盖 21 个列，含 JSON 列与富文本列
  （`signup_material` / `export_task` / `user` / `admin_user` / `event` / `signup_item` /
  `banner` / `message` / `message_report` / `refund_apply` / `notice` / `cms_config` 等）。
- 台账只管**增量**：V3 迁移之前落盘的历史文件未补登记（无指纹、补不出访问时间），不进候选，
  由运维按需手工清理 —— 自动删「无指纹、无访问记录」的历史文件，风险与收益不成正比。
- 顺序不可反：**先删物理文件、成功后才逻辑删台账行**。反序失败会留下「记录指向不存在的文件」，
  读时 404 且永不再被扫到；正序失败只是留一个下轮还会再试的孤儿文件，可自愈。
- ⚠️ **新增「可能存放文件地址」的列时，必须在 `FileReferenceMapper` 加一支 UNION ALL**，
  并在 `FileReferenceChecker` 类注释的清单里登记。漏一支的后果是「文件被删了、页面裂图」，
  且**没有任何报错** —— 这是本项目最不愿意出现的一类静默缺口。

---

## 10. 默认参数清单与待业务确认项

### 10.1 关键默认参数（**全部可配置**）

| # | 配置项 | 建议默认值 | 说明 | 状态 |
|---|---|---|---|---|
| 1 | `order.pay_timeout_minutes` | **15 分钟** | 订单支付超时 / 订单锁库存时长 | 建议默认（源自 PRD 非功能需求） |
| 2 | `order.max_items` | **6 张** | 单笔订单总票数上限（一个账号为一家三口代买，取 6） | 已裁决（默认 6） |
| 3 | `ticket_type.limit_per_idcard` | **1 张** | 按身份证限购数量（默认按「票种类别 × 场次」维度累计；数据库级唯一约束 `uk_ticket_identity` 兜底） | 已裁决（一证一票，默认 1） |
| 4 | `ticket_type.limit_per_order` | **6 张** | 单次下单该票种数量上限（一个账号为一家三口代买，取 6） | 已裁决（默认 6） |
| 5 | `ticket_type.limit_scope` | **`PER_TICKET_TYPE`** | 限购维度：活动 / 场次 / 票种类别。**不得比 `uk_ticket_identity` 口径（证件 × 场次 × 票种类别）更粗**，否则跨票别放行不可达 | 已裁决（2026-09-29，默认取 `PER_TICKET_TYPE`，与 `V1__baseline.sql` 一致、无需迁移） |
| 6 | `ticket_type.entry_limit` | **1**（普通）/ **N**（VIP） | 入场次数上限（VIP 特权） | 业务规则（硬约束 #5） |
| 7 | `ticket_type.entry_same_day_once` | **false** | VIP 票是否每日限入场一次 | **已裁决（2026-09-29）** |
| 8 | `ticket_type.session_bind_type` | **`SINGLE_SESSION`**（列默认） | **列默认值** = 单场次（符合漫展「按天购票」主流形态）；VIP 双日票由运营在票种表单显式选 `EVENT_WIDE` | **已裁决（2026-09-29，列默认值由 `EVENT_WIDE` 改为 `SINGLE_SESSION`）** |
| 9 | `refund.deadline_hours` | **24 小时** | 活动/场次开始前可申请退票的截止时长 | **已裁决（2026-09-29）** |
| 10 | `refund.fee_rate` / `refund.fee_fixed` | **0**（免手续费） | 退票手续费率 / 固定手续费 | **已裁决（2026-09-29）** |
| 11 | `refund.auto_approve_amount` | **0 元**（关闭免复核） | 小额退款免复核阈值 | **已裁决（2026-09-29）** |
| 12 | `refund.rollback_stock` | **false** | 退款成功后**不回滚**库存（库存只减不增，退款额照退）。**注意**：这与「退款后释放限购额度」是**两个独立机制** —— 限购额度由票券转 `VOIDED`（`dedup_key` 置 `NULL`）自动释放，与库存回滚无关 | **已裁决（2026-09-29，取 `false` —— 覆盖原建议值 `true`）** |
| 13 | `refund.max_retry` | **3 次** | 微信退款失败最大重试次数 | 建议默认 |
| 14 | `refund.retry_intervals` | **5 / 15 / 60 分钟** | 退款重试间隔（指数退避） | 建议默认 |
| 15 | `refund.same_approver_allowed` → 实际配置键 `manzhan.c.refund.same-approver-allowed` | **false** | 初审与复核是否允许同一人 | 建议默认（合规）；**2026-11-11 已落地**：`application-shared.yml` 显式配置（两端共享），`RefundReviewService` 消费，实测同人复核返回 `40222` |
| 16 | `verify.revoke_window_minutes` | **720 分钟**（12 小时） | 核销后允许撤销的时间窗口（0 = 不限）。720 足以覆盖单个展期日的全部现场场景 | 已裁决（2026-09-29，取 720） |
| 17 | `verify.early_entry_minutes` | **60 分钟** | 场次开始前允许提前入场的时间 | **已裁决（2026-09-29）** |
| 18 | `verify.lock_wait_seconds` | **2 秒** | 核销分布式锁等待时长 | 建议默认 |
| 19 | `signup.max_resubmit` | **3 次** | 报名「退回」后允许重新提交的次数上限 | **已裁决（2026-09-29）** |
| 20 | `signup.allow_over_quota` | **false** | 名额满后是否允许超额报名 | **已裁决（2026-09-29）** |
| 21 | `transfer.expire_hours` | **24 小时** | 转让有效期（未领取自动失效） | **已裁决（2026-09-29）** |
| 22 | `transfer.max_times` | **1 次** | 同一凭证最多转让次数（一票一转让） | **已裁决（2026-09-29）** |
| 23 | `transfer.take_limit` | **占用** | 领取后是否占用领取人的限购额度 | **已裁决（2026-09-29）** |
| 24 | `message.intercept_action` | **`REJECT`** | 敏感词命中策略：`REJECT` / `REVIEW` / `REPLACE`。**取值已与 `message.intercept_type` 列对齐**（原列值为 `INTERCEPT` / `PENDING`，现统一为 `REJECT` / `REVIEW`），不再需要映射 | **已裁决（2026-09-29）** |
| 25 | `message.rate_limit` | **5 分钟 3 条** | 同一用户同一活动留言频率 | 建议默认 |
| 26 | `message.hide_on_report` | **false** | 被举报后是否自动隐藏 | 建议默认 |
| 27 | `realname.max_count` | **5 条** | 单用户可绑定的实名数量上限 | **已裁决（2026-09-29）** |
| 28 | `realname.reveal_reauth` | **true** | 实名明文查看是否强制二次授权 | 建议默认（合规强制） |
| 29 | `event.audit_required` | **true** | 活动上架**强制**走内部审核：**运营可建活动、配场次票种并提交审核，仅超管可审批**（`adm:event:review` 仅授予超管，运营不持有） | 已裁决（2026-09-29，保留强制审核 + 收紧审批权限） |
| 30 | `event.finish_delay_hours` | **0 小时** | 活动结束时间后再延迟多久置 `FINISHED` | 建议默认 |
| 31 | `admin.login_fail_lock` | **5 次 / 锁 15 分钟** | 管理端登录失败锁定阈值与时长 | 建议默认（源自 PRD-admin） |
| 32 | `admin.session_timeout_hours` | **2 小时** | 管理端会话超时 | 建议默认（源自 PRD-admin） |
| 33 | `admin.captcha_ttl_minutes` | **5 分钟** | 图形验证码有效期 | 建议默认（源自 PRD-admin） |
| 34 | `upload.max_size_mb` / `max_count` | **10MB / 5 个** | 报名材料上传规格 | **已裁决（2026-09-29）** |
| 35 | `report.async_export_threshold` | **10000 行** | 导出转异步任务的阈值 | **已裁决（2026-09-29）** |
| 36 | `pass.expire_days` | **已废除** | ~~通行证默认有效期（未绑定活动时 30 天）~~ —— **`pass.event_id` 为 `NOT NULL`，通行证必然绑定活动**（`BR-PASS-002` 一活动一类型一份），有效期恒取所属活动 `event.end_time`。本参数的适用场景不存在，故废除 | **已废除（2026-09-29）** |
| 37 | ~~`pass.transfer_types`~~ | **已废除** | ~~允许转让的通行证类型白名单~~ —— **通行证已裁决为不可转让，本配置项不再存在**（D-08 已裁决） | 已废除 |
| 38 | `pass.exempt_ticket` | **true** | **全部七类持证人一律免门票**（不含按类型细分）：凭**实体通行证**入场（线下发放的实物证件），**电子通行证**用于核验持有人是否为本人（与实体证显示信息相符），不承担入场凭证职责 | 已裁决（2026-09-29，D-04 由「不免票」改为「免票」；同日范围由「仅 STAFF」扩展为「全部持证人」，故配置项由 `staff_exempt_ticket` 更名为 `exempt_ticket`） |
| 39 | `refund.max_retry` → 转 `FAILED` | **3 次后置 `FAILED`** | 重试耗尽进入「退款失败待处理」视图，人工可重试或放弃 | 已裁决（D-03） |
| 40 | `jwt.c.access-ttl-seconds` | **7200 秒（2 小时）** | C 端 access token 有效期（与管理端会话语义对齐、兼顾安全；Redis 会话落库可吊销，滑动过期） | 已裁决（2026-10-01） |
| 41 | `jwt.c.refresh-ttl-seconds` | **2592000 秒（30 天）** | C 端 refresh token 有效期（移动端常驻体验；Redis 落库可吊销、一次性轮换）。**两把密钥必须不同**：`jwt.c.secret` ≠ `jwt.admin.secret` | 已裁决（2026-10-01） |
| 42 | `volunteer.elite_threshold` | **3 次** | 志愿者「老志愿者」门槛 = 累计有效出勤次数（0–2 新 / ≥3 老，**两档制不设更高档**）；同时是「专属资格」自动点亮的出勤门槛（满阈值且无违规且在册，系统自动点亮，见 BR-VOL-002/004） | 已裁决（2026-10-12，BR-VOL 批次） |
| 43 | `coupon.per_order_limit` | **1 张** | 单笔订单可使用的优惠券张数上限（本期链路仅支持 1 张/单；>1 张需改建单语义） | **待拍板（2026-10-16 登记，建议默认 1）** |
| 44 | `ticket_type.almost_sold_out_percent` | **10%** | C 端票种「即将售罄」角标阈值：`total_stock > 0` 且 `available_stock / total_stock ≤ 阈值` 时展示（仅展示层口径，不改变拦截） | **待拍板（2026-10-16 登记，建议默认 10%）** |

### 10.2 需要业务拍板的决策点

| # | 决策点 | 可选方案 | 建议默认 | 影响面 |
|---|---|---|---|---|
| ~~**D-01**~~ | ~~限购维度与上限~~ **【已裁决】** | ①按场次；②按活动；③按票种 | **裁定：按「票种类别 × 场次」维度累计（按 `ticket.ticket_category`），每证限 1 张（一证一票）；数据库唯一约束 `uk_ticket_identity` 兜底** | 下单校验、限购缓存、抢票策略 |
| ~~**D-02**~~ | ~~每单上限~~ **【已裁决】** | 建议 6 张 | **裁定：每单上限 6 张**（`limit_per_order` 默认 6、`order_max_items` 默认 6） | 下单校验、购物车 |
| ~~**D-03**~~ | ~~「退款失败」是否需独立状态~~ **【已裁决】** | **裁定：新增独立状态 `FAILED`** | `refund_apply.status` 由 6 值扩展为 **7 值**（新增 `FAILED`）；`FAILED` 为非终态，可 `→ REFUNDING` 人工重试或 `→ REJECTED` 放弃；`fail_reason`/`retry_count` 保留作失败明细；管理端需「退款失败待处理」视图（`status=FAILED`） | `refund_apply` 状态机、管理端待办、报表 |
| **D-04** | 通行证持有人是否免门票 | ①免票（凭通行证直接入场）；②不免票 | **已裁决（2026-09-29）：免票，且范围由「仅工作人员」扩展为「全部七类持证人」。**<br>适用：工作人员 / 志愿者（`STAFF`）、摊位摊主 / 参展商（`EXHIBITOR`）、合作伙伴（`PARTNER`）、嘉宾（`GUEST`）、媒体（`PRESS`）、COSER 自由行（`COSER_FREE`）、官方摄影师（`OFFICIAL_PHOTOGRAPHER`）。<br>**入场凭证是实体通行证**（线下发放的实物证件），**电子通行证只承担「人证一致性核验」职责** —— 确认持证人即本人、且与实体证显示信息相符。<br>这一形态绕开了「`pass` 无 `entry_limit`」的限制：入场次数由实体证线下管理，系统不承载多次入场语义，与硬约束 #4**不冲突** | 核销逻辑（`verifyPass()` 语义为「身份核验」而非「放行入场」）、收入口径（持证人不计门票收入）、入场人次统计口径 |
| **D-05** | 活动取消后的退款 | ①系统自动全额直退；②运营批量代客发起 | **已裁决（2026-09-29）** 本期方案②（不做自动直退） | 退款审批链路、批量操作 |
| **D-06** | 退款后是否回滚库存 | ①回滚（驻场类）；②不回滚（展会类） | **已裁决（2026-09-29）** **不回滚**（覆盖原建议「①回滚（驻场类）」）。取值口径见 §10.1 第 12 项 `refund.rollback_stock`，**两处已统一** | 库存口径、可售数量 |
| ~~**D-07**~~ | ~~通行证申请是否复用报名体系~~ **【已裁决】** | **裁定：独立 `pass_apply` 表**（与 `pass` 凭证表分离） | 已由 data-model-writer 落表，BR-PASS-006 已对齐 | 数据模型 |
| ~~**D-08**~~ | ~~通行证可否转让~~ **【已裁决】** | **裁定：通行证一律不可转让、不可转借** | `pass.status` 改为**独立三值** `UNUSED`/`EXPIRED`/`VOIDED`（无 `TRANSFERRING`/`TRANSFERRED`；**`USED` 已于 2026-09-29 删除** —— 核验只确认身份、不改生命周期状态，`USED` 为不可达死状态，核验痕迹由 `verify_count`/`first_verify_time`/`last_verify_time`/`last_verify_admin_id` 承载）；`transfer_record` **整列删除 `biz_type`**（不设类型字段），删除 `pass_id`；`pass.transfer_types` 配置项废除；发现转借按冒用处理（管理端可吊销 `VOIDED`） | 通行证状态机、转让逻辑、C 端 Tab（六态→**三态**）、身份安全 |

> **D-08 口径订正（2026-10-06）**：本决策点原文写「独立**四值** `UNUSED`/`USED`/`EXPIRED`/`VOIDED`」、影响面写「六态→**四态**」，与本文档 §2.6「`pass.status` 独立**三值** `UNUSED`/`EXPIRED`/`VOIDED`（`USED` 已删）」**自相矛盾**。经复核，**以 §2.6 为准**（2026-09-29 裁决删 `USED`，理由：核验只确认人证一致性、不改变生命周期，原 `USED` 为永远不可达的死状态）。现将本行订正为三值 / 三态口径。权威来源：§2.6、本文档第 10 章、`ARCHITECTURE.md（数据模型篇）` §5.4.3 与 §6`pass.status` 三行枚举、`API-CONTRACTS.md（C 端篇）` §8.1。**「不可转让 / 不可转借 / 删除 `biz_type` 与 `pass_id` / 废除 `pass.transfer_types`」这四项裁决内容不受本次订正影响，继续有效。**
| **D-09** | 报名退回后可重提次数 | 2 / 3 / 不限 | **已裁决（2026-09-29）** **3 次**。取值口径见 §10.1 第 19 项 `signup.max_resubmit`，**两处已统一** | 报名状态机、用户体验 |
| **D-10** | 留言 `status` 枚举 | 需冻结：`VISIBLE` / `HIDDEN` / `PENDING` / `DELETED` | **已裁决（2026-09-29）** 采用建议值 `VISIBLE` / `HIDDEN` / `PENDING` / `DELETED` | 留言审核、C 端展示 |
| **D-11** | 领取转让是否占用领取人限购额度 | ①占用；②不占用 | **已裁决（2026-09-29）** **占用**（防借道突破限购）。与 `ticket.dedup_key` 生成列口径天然一致（`TRANSFERRED` 计入占用态）。取值口径见 §10.1 第 23 项 `transfer.take_limit`，**两处已统一** | 限购统计口径 |
| **D-12** | 核销率分母是否剔除作废票券 | ①已出票券（含 `VOIDED`）；②已出票券 − `VOIDED` | **已裁决（2026-09-29）** 方案②（已出票券 − `VOIDED`） | 看板/报表口径一致 |
| **D-13** | 退款额归属统计日 | ①退款成功日；②原订单支付日 | **已裁决（2026-09-29）** 退款成功日 | 日报/月报口径 |
| **D-14** | VIP 票绑定维度 | ①活动维度（可跨场次，默认）；②单场次 | **已裁决（2026-09-29）** VIP 票**活动维度**（`EVENT_WIDE`）；但**列默认值改为 `SINGLE_SESSION`**。取值口径见 §10.1 第 8 项 `ticket_type.session_bind_type`，**两处已统一** | 核销场次校验、VIP 体验 |
| **D-15** | `transfer_record` 状态枚举冻结 | 建议 `PENDING` / `CLAIMED` / `CANCELLED` / `EXPIRED` | **已裁决（2026-09-29）** 采用建议值 `PENDING` / `CLAIMED` / `CANCELLED` / `EXPIRED`（**适用范围仅门票**） | 转让状态机 |
| ~~**D-16**~~ | ~~「票券作废」（ADM-F04）的落地状态~~ **【已裁决】** | **裁定：`ticket.status` 新增第六值 `VOIDED`** | `ticket.status` 由 5 值扩展为 **6 值**；作废统一置 `VOIDED`（**不再映射为 `EXPIRED`**）；`void_reason` 保留用于区分作废原因（`status` 答「是否作废」，`void_reason` 答「为何作废」）；`EXPIRED` **仅**表示场次有效期届满的自然失效 | 票券状态机、ADM-F01 筛选、C 端 Tab、报表 |
| **D-17** | 退款成功后优惠券是否退回 | ①退回未过期券（与取消 / 超时关单同口径）；②不退（券一经抵扣即消耗） | **待裁决（2026-10-16 登记）**。建议默认①：回滚语义统一、用户心智一致；实现落点 = 退款成功副作用（`BR-REF-007` 链路）；**裁决前退款链路不动券** | 退款链路、券回滚、客服口径 |
| **D-18** | 优惠券列表「过期 Tab」口径 | ①仅 `EXPIRED`（严格语义）；②`USED` / `EXPIRED` / `VOIDED` 全列并置灰 + 状态文案 | **待裁决（2026-10-16 登记）**。建议默认②：否则用户查不到已用券（PRD ME-010 只有「可用 / 过期」两个 Tab） | C 端券页 |

### 10.3 与冻结基线的枚举扩展记录（**C-1 / C-2 / C-3 已由 team-lead 裁决，本档已落地**）

| # | 事项 | 处理结果 |
|---|---|---|
| **C-1** ✅已裁决 | `ADM-F01` 票券状态含「**已作废**」 | **扩展枚举**：`ticket.status` 由冻结的 `UNUSED/USED/EXPIRED/TRANSFERRING/TRANSFERRED` **扩为 6 值，新增 `VOIDED`**。作废**统一置 `VOIDED`**（不再映射为 `EXPIRED`）；`EXPIRED` 仅表示自然失效。`void_reason` 保留用于区分 `REFUND` / `ADMIN_VOID` |
| **C-2** ✅已裁决 | `PRD.md（管理端篇）` 6.2 退款流程的「**退款失败**」节点 | **扩展枚举**：`refund_apply.status` 由 6 值 **扩为 7 值，新增 `FAILED`**（非终态，可人工重试回 `REFUNDING` 或放弃降级 `REJECTED`）；管理端需「退款失败待处理」视图 |
| **C-3** ✅已裁决 | `pass.status` 未在冻结清单中 | **改为独立三值枚举** `UNUSED` / `EXPIRED` / `VOIDED`，**不复用 `ticket.status`**；因通行证裁决为**不可转让**，`TRANSFERRING` / `TRANSFERRED` 两个状态被**删除**；**`USED`（已核验）已于 2026-09-29 删除** —— 核验只确认身份、不改生命周期状态，`USED` 为不可达死状态（订正于 2026-10-06：原写「独立四值」含 `USED`，与 §2.6 矛盾，以 §2.6 三值口径为准） |
| **C-4** ✅已裁决 | 冻结清单**未包含** `transfer_record.status` 与 `message.status` | **已裁决 2026-09-29**：`transfer_record.status` 采用 `PENDING` / `CLAIMED` / `CANCELLED` / `EXPIRED`（D-15，**适用范围仅门票**）；`message.status` 采用 `VISIBLE` / `HIDDEN` / `PENDING` / `DELETED`（D-10）。原文档中「建议，待确认」标注（§2.7 / §3.7.1 标题）已于 2026-10-01 同步改为「已裁决」 |
| **C-5** | ARCHITECTURE 第 8 章含「积分结算」定时任务，与硬约束 #7「本期不做积分」冲突 | 本文档**已排除**积分相关任务与规则；建议同步修订 `ARCHITECTURE.md` 与 `PRD.md`（现 PRD 仍有 PTS 模块与"积分"字样的 TabBar / 功能架构图，需一并清理）。**状态：本项仍未闭环，属文档债，不阻塞 T02/T03 编码**（积分相关表 / 接口本期均不落地） |

> **枚举扩展汇总（供下游同步）**：`ticket.status` 5→6 值（+`VOIDED`）；`refund_apply.status` 6→7 值（+`FAILED`）；`pass.status` 由「复用 ticket 六态」改为「独立**三值** `UNUSED`/`EXPIRED`/`VOIDED`」（−`TRANSFERRING` −`TRANSFERRED` +`VOIDED`，**−`USED`**，2026-09-29 删）；`transfer_record` **删除 `biz_type` 字段**（由多态收敛为仅票券）。**ARCHITECTURE.md（数据模型篇） 与两份 API 契约文档需同步此四处变更。**（2026-10-06 订正：原写「独立四值」，与 §2.6 矛盾，以三值为准。）

---

## 11. 需求编号映射索引（速查）

| 规则分组 | 主要对应 PRD 需求编号 |
|---|---|
| `BR-BUY-*` | TIC-006 / TIC-007 / TIC-008 / TIC-009 / TIC-012 / TIC-014、ME-008、ADM-D02 / D04 / D05 |
| `BR-STK-*` | TIC-008 / TIC-009、ADM-D03 |
| `BR-PAY-*` | TIC-010 / TIC-011、ADM-E03 / E06、非功能需求（支付安全） |
| `BR-VER-*` | ME-005、ADM-G01 ~ G06、非功能需求（防重复核销） |
| `BR-REF-*` | ME-013、ADM-E04 / E05、ADM-M03 |
| `BR-PASS-*` | ME-009 |
| `BR-SIG-*` | SIG-001 ~ SIG-008、ADM-H01 ~ H07 |
| `BR-MSG-*` | TIC-013、ME-012、ADM-I01 ~ I05、ADM-F05 |
| `BR-COUPON-*` | ME-010、ADM-K01 / K02 |
| `BR-RN-*` | ME-008、SYS-001、ADM-J01 ~ J06、非功能需求（实名合规） |
| 权限矩阵 | SYS-* 权限模型、ADM 3.3 角色矩阵 |
| 定时任务 | ARCHITECTURE 第 8 章 |

---

## 12. 与下游文档的衔接

| 下游文档 | 需从本文档承接的内容 |
|---|---|
| 数据模型设计（`ARCHITECTURE.md（数据模型篇）`） | ① `order` / `ticket` / `refund_apply` / `signup_record` / `event` / `pass` 的**状态字段与枚举值**；② 本文档新增的字段建议：`ticket.used_count`、`ticket.used_at`、`ticket.void_reason`、`ticket_type.entry_limit`、`refund_apply.out_refund_no`、`refund_apply.fail_reason`、`refund_apply.retry_count`、`order.refunded_amount`、`signup_record.return_count`、`signup_record.checked_in`、`signup_record.notify_status`、`transfer_record`（D-15 枚举）；③ `pass_apply` 独立表；④ Redis key 清单（`biz:stock:*`、`biz:lock:ticket:verify:*`、`biz:lock:refund:review:*`、`biz:lock:transfer:claim:*`、`biz:lock:job:*`） |
| 接口详细定义 | 第 5 章**校验规则清单**的错误码与提示文案（逐条落为接口的校验分支）；第 8 章权限矩阵的 `adm:*` 权限点 |
| 管理端 PRD 修订 | C-5（积分残留清理）需回填 `PRD.md（管理端篇）` 与 `PRD.md`；**C-1 / C-2 已裁决为"扩展枚举"，`PRD.md（管理端篇）` 的 ADM-F01 状态枚举需补 `VOIDED`、6.2 退款流程图需改 `FAILED` 为独立状态** |
| **枚举扩展需下游同步（本轮新裁决）** | ①**`ticket.status` 5→6 值（+`VOIDED`）**；②**`refund_apply.status` 6→7 值（+`FAILED`）**；③**`pass.status` 改为独立三值**（−`TRANSFERRING` −`TRANSFERRED`，+`VOIDED`，**−`USED`**），C 端通行证 Tab **六态→三态**；④**`transfer_record` 整列删除 `biz_type`**（删除 `PASS` 与 `pass_id`），仅承载票券。**`ARCHITECTURE.md（数据模型篇）` + `API-CONTRACTS.md（管理端篇）` + `API-CONTRACTS.md（C 端篇）` 三份文档需同步**（2026-10-06 订正：原写「四值 / 六态→四态」，与 §2.6 矛盾） |
| **《ARCHITECTURE.md（数据模型篇）》对齐记录（第一轮，部分条款已被本轮裁决覆盖）** | ①`pass_apply` 独立表 —— 与本档 BR-PASS-006 一致（**仍有效**）；②字段名对齐：`ticket.used_count`/`used_at`/`void_reason`、`ticket_type.limit_per_idcard`/`limit_scope`/`session_bind_type`/`refund_rollback_stock`、`order.refunded_amount`、`refund_apply.out_refund_no`/`fail_reason`/`retry_count`、`signup_record.return_count`/`checked_in`/`notify_status`、`realname` 用 HMAC-SHA256（**仍有效**）；③`message.status` 采用 VISIBLE/HIDDEN/PENDING/DELETED（**仍有效**）；④⚠️**已失效**：原「票券作废映射 `EXPIRED`」→ 改为独立 `VOIDED`；⑤⚠️**已失效**：原「`transfer_record.biz_type ∈ {TICKET, PASS}` + `pass_id` 多态」→ **整列删除 `biz_type`、删除 `pass_id`，仅承载票券单态** |
| **《ARCHITECTURE.md（数据模型篇）》对齐记录（第二轮 · 本轮六项裁决）** | ①**`verify_record` 只记成功核销**：删除 `status` 与 `fail_reason` 两列，语义收敛为「仅记录成功核销的入场事实」，核销失败不落此表（失败尝试与原因由 `admin_operation_log` 留痕，`result=FAIL` + `error_msg`），`uk_verify_ticket_seq(ticket_id, entry_seq)` 保留；②**`ticket` 新增 `transfer_count`**（`INT NOT NULL DEFAULT 0`，已发起转让次数，上限 `transfer_max_times` 默认 1）；③**实名只落票级**：删除 `order.realname_id`，实名绑定在票级 `ticket.realname_id`，新增数据库唯一约束 **`uk_ticket_identity`**（生成列 `ticket.dedup_key`，仅 `UNUSED/USED/TRANSFERRING/TRANSFERRED` 参与，`EXPIRED`/`VOIDED` 置 `NULL` 释放）；④**限购默认值调整**：`ticket_type.limit_per_order` 默认 **1→6**、`limit_per_idcard` 默认 **2→1**、业务参数 `order_max_items` 默认 **4→6**；⑤**删除 `user.gender`**（微信 `getUserProfile` 不再返回性别）；⑥**`pass` 表只留 `status`**：删除 `pass.audit_status`（审核状态归 `pass_apply.audit_status`）与 `pass.verify_status`（核验由 `pass.status` 单一表达），不变 `realname.verify_status` / `refund_apply.fail_reason` |
| 测试用例 | 第 7 章异常分支、第 4 章每条的「违反处理」即为负向用例基线 |

---

> **文档结束**。本文件为业务规则基线。**状态枚举已按 team-lead 最终裁决更新**：`ticket.status` 新增 `VOIDED`（6 值）、`refund_apply.status` 新增 `FAILED`（7 值）、`pass.status` 改为独立三值（去转让态、加 `VOIDED`，2026-09-29 再删 `USED`）、`transfer_record` 删除 `biz_type` 字段。**本轮六项数据模型裁决已同步**：① `verify_record` 只记成功核销（删 `status`/`fail_reason`）；② `ticket` 新增 `transfer_count`；③ 实名只落票级 + 数据库唯一约束 `uk_ticket_identity`（删 `order.realname_id`）；④ 限购默认值调整（`limit_per_order`=6、`limit_per_idcard`=1、`order_max_items`=6）；⑤ 删除 `user.gender`；⑥ `pass` 表只留 `status`（删 `audit_status`/`verify_status`）。**§10.2 决策点状态（2026-10-01 复核）：D-01 ~ D-16 全部已裁决关闭** —— D-04/05/06/09~15 的裁决内容均已回填至 §10.1 对应参数项与正文规则行；`transfer_record.status` 与 `message.status` 两个枚举亦已裁决（原 C-4，现已同步 §2.7 / §3.7.1 标题）。**C-5（ARCHITECTURE / PRD 中的积分模块清理）为唯一残留未闭环的文档债，不阻塞本期编码**（积分相关表 / 接口本期均不落地）。§10.1 全部 41 项参数中，**仅第 1 项 `order.pay_timeout_minutes` 状态列仍标「建议默认」**（取值 15 分钟已与 `BR-STK-003` 一致并冻结，仅措辞待业务方最终追认）。
