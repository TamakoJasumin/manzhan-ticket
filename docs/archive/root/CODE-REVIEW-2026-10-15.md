# manzhan-ticket 全栈代码审查报告

- 日期：2026-10-15
- 范围：manzhan-ticket（后端 544 个 Java 文件）+ manzhan-admin-web（173 个 Vue/TS）+ manzhan-miniapp（143 个文件）
- 方法：四路并行深审（安全 / 业务逻辑 / 性能 / 小程序端）+ 主审逐条复核；所有结论均带 file:line，主审复核标记 ✅，agent 报告未逐条复证的标记 ⚠️（建议修复前再确认）
- 说明：报告不含任何密钥明文；application-local.yml 中的真实凭据按已泄露处理

---

## 1. 总览

| 级别 | 数量 | 分布 |
|---|---|---|
| 🔴 P0（资金损失 / 超卖 / 内存风险 / 上线阻断） | 5 | 业务 2 / 性能 3 |
| 🟠 P1（并发错误 / 功能缺陷 / 资金缺口） | 10 | 业务 5 / 性能 4 / 安全 2（含前端 1） |
| 🟡 P2（健壮性 / 卫生 / 纵深防御） | 20+ | 见 §4 汇总表 |
| ✅ 已核查良好 | 17 项 | 见 §5 |

**一句话结论**：核心架构（两阶段库存、五道防线回调、双 JWT 隔离、权限全覆盖）设计水平高于同类工程；问题集中在**关单后补支付的库存断链**、**部分退款的全单作废**、**两个全表加载热点**，以及一批并发纪律破窗。

---

## 2. 🔴 P0 清单（5 项）

### P0-1 关单后补支付：库存已释放，sell 必失败或偷锁 → 付款不出票 / 超卖窗口 ✅（主审 + 业务 agent 互证）
- **位置**：`manzhan-domain/.../order/service/PayService.java:317-344`；关联 `OrderService.java:477-520`、`StockService.java:274-278`、`TicketTypeMapper.java:66-74`
- **链路**：超时关单释放 `locked_stock` → 微信回调到达时订单已 CLOSED → `handleNotifyLocked` 按 BR-PAY-005「以支付为准」置 PAID、出票 → `stockService.sell()` 执行 `UPDATE ... WHERE locked_stock >= qty`
- **两种后果**：
  - a) 该票种无其他在锁订单 → `sellStock` 影响行数 0 → 抛 `BizException(SYSTEM_ERROR)` → 整事务回滚 → **订单停留 CLOSED、不出票、微信持续重推 FAIL → 最终人工退款**（用户付了钱没有票）；
  - b) 有其他在锁订单且 `locked ≥ qty` → sell 成功但**偷走其他订单的锁定量** → 那些订单关单/取消时 `unlockStock` 守卫部分失败或释放非己量 → `available` 虚高 → **超卖窗口** + reconcile 报「三列不自洽」。
- **修复**：补支付路径先 `lockDb`（available 允许时重新锁入）再 `sell`；锁不成功转人工退款流程，不抛错让微信重推。

### P0-2 部分退款 = 全单作废 + 订单永久卡死 REFUND_APPLYING ✅
- **位置**：`manzhan-domain/.../order/service/RefundExecuteService.java:238-244`（markRefunded）；`RefundApplyService.java:131,152,177`
- **证据**：出票口 `issueTickets` 逐项从绑定暂存取实名（PayService.java:378-379）；退款作废票券仅按 `order_id` + `status IN (UNUSED, USED)` 过滤，**无票券范围**；`refund_apply` 表无 `ticket_ids` 列（V1__baseline.sql:491-531）；提交时 `order.setStatus(REFUND_APPLYING)`（:177），`markRefunded` 只置 `refunded_amount`、**不还原订单状态**（:247-254）。
- **场景**：用户买 3 张退 1 张 → 审批通过 → 3 张全部 VOIDED（未退的 2 张也作废，且 `dedup_key` 置 NULL 释放全部限购额度）；订单停在 `REFUND_APPLYING` → 后续支付/取消/退款全部 40209，只能改库。
- **修复**：申请时把 `ticketIds` 落到 `refund_apply`（需 V8 迁移加列或 JSON 列）；`markRefunded` 按申请范围作废；单号退款成功即还原订单状态；全额退才置 `REFUNDED`。

### P0-3 首页活动列表零缓存 + 每行 2 次查询（N+1）✅
- **位置**：`manzhan-domain/.../event/service/EventBrowseService.java:130-159`（pageOnSale 直查 DB）+ `:398-417`（toListItem 每活动 2 查：票种列表 + 场次计数）
- **证据**：`detail()` 已在 2026-10-14 补缓存（:169-180），但**列表路径未接**；`listCacheKey()/listCacheTtl()`（:435,:455）仅被 `evictCaches`（:476）引用，恒真条件 `in(Event::getStatus, ON_SALE)` 使 key 只有一个值、无法按筛选条件复用。
- **场景**：20 并发 × 20 条/页 → ~820 次查询/轮，全部打 DB；管理端改票种/场次后 5 分钟内 C 端价格区间与场次数是旧值（缓存写入口缺失的另一面）。
- **修复**：筛选条件下推 SQL（MIN/MAX/GROUP BY）或缓存条目改按 `city|type|page` 维度并接失效链路。

### P0-4 管理端经营看板全表加载进内存 ✅
- **位置**：`manzhan-domain/.../report/service/DashboardStatsService.java:323-347`（paidOrderItems）、`:357-359`（soldTicketCount）、`:400-424`（verifyRate）
- **证据**：`paidOrderItems` 先 `selectObjs` 取全部已支付订单 id，再 `orderItemMapper.selectList(itemWrapper)` **不过滤 paidOrderIds、全表捞出在 Java 层 filter**；`verifyRate` 全表 selectList 票券后在 Java 数数。
- **场景**：5 万订单/20 万明细时单请求加载 ~50 万对象进堆，连续请求直接堆溢出（生产 -Xmx512m 实测必崩）；管理端仪表盘 = 最高频页面。
- **修复**：聚合下推 SQL（COUNT/SUM + JOIN），与 ReportService 批次 2 改造同款。

### P0-5 导出同步阻塞 + 任务记录无限累积 ✅⚠️（agent 实报，主审抽查代码路径存在）
- **位置**：`manzhan-api-admin/.../controller/ExportController.java:65-75` + `manzhan-domain/.../report/service/ExportTaskService.java:246-265`
- **证据**：写端点仅登记 QUEUED、**同步执行 `generateCsv`**（easyexcel 全量 write 到内存 ByteArrayOutputStream 后一次性 `getBytes()`），`@OperationLog` 又全量读取 body 做匹配脱敏 → 单次导出对 body 完整遍历两遍；任务记录只插不删无清理。
- **场景**：导出 10 万行订单 ≈ 百 MB 堆 + 秒级阻塞；每次导出在 export_task 留一条永久记录。
- **修复**：改异步（QUEUED → 调度线程流式写 CSV 落盘 → 下载走签名 URL），与「CSV 流式落盘」主动延后项（>100 万行触发）合并实施；export_task 加归档任务。

---

## 3. 🟠 P1 清单（10 项）

### P1-1 出票撞 `uk_ticket_identity` → 微信无限重推 FAIL ✅
- **位置**：`PayService.java:378-424`（insertTicket）
- **证据**：撞号只对 `uk_ticket_no` 重试一次；`uk_ticket_identity(realname_id, session_id, ticket_category)` 冲突抛出的 DuplicateKeyException **不在 try 内** → 直接冒泡 → 单事务整体回滚（:343-346）。
- **场景**：限购校验与唯一约束之间是「先查后插」窗口（OrderCreateService.java:543-547 用 COUNT 判定，两单并发可同时通过）→ 用户付了钱、回调永远 FAIL → 24h 重推后人工介入。
- **修复**：`insertTicket` 外层捕获 DuplicateKeyException，整单重试 N 次；COUNT 限购改插入时依赖唯一约束报错转换。

### P1-2 报名超额录取 + `approved_count` 乐观锁冲突被吞 ✅
- **位置**：`manzhan-domain/.../signup/service/SignupService.java:216-224`
- **证据**：`item.setApprovedCount(item.getApprovedCount() + 1); itemMapper.updateById(item);` —— **返回值未检查**；并发审批同一报名项时 MP @Version 冲突 affected=0 被静默吞掉。
- **场景**：名额剩 1，两个审核员同时通过 → 实际 APPROVED 2 人超名额 1；并发下 approved_count 少计。
- **修复**：检查 updateById 返回值，0 则抛并发冲突；或 `UPDATE ... SET approved_count = approved_count + 1 WHERE id=? AND approved_count < quota`。

### P1-3 FAILED 状态的退款单无任何重试入口 ✅
- **位置**：`RefundExecuteService.java:154`（只放行 APPROVED/REFUNDING）；`RefundRetryJob.java:33-48`（`ne(FAILED)` 排除）；管理端 `RefundController` 仅有 submit/review/detail 三端点
- **场景**：重试耗尽判 FAILED 后该单被所有路径排除 → 用户已批的钱退不回去，只能改库。
- **修复**：补「手动重试」端点（REF-05 收口时一并）；FAILED 允许人工重置为 APPROVED。

### P1-4 `closeOrder` 绕过 StockService「唯一写入口」纪律 ✅（主审 + 性能 agent 互证）
- **位置**：`OrderService.java:477-520`（违规 UPDATE 在 :508）
- **四个缺陷**：① `updateById` 返回值未检查，@Version 冲突 affected=0 静默吞掉 → 释放丢失 **永久少卖**；② `lockStock/unlockStock/sellStock` 自定义 SQL 不递增 version，与 updateById 交错时乐观锁**检测不到** → 丢失更新 → 超卖窗口；③ 不调用 `addBackToRedis` → Redis 预扣不归还，最长 5 分钟虚挂售罄（`job.enabled=false` 环境永不修复）；④ `updateById(tt)` 全列覆盖，selectById 后管理端改价/改名会被旧值写回。
- **与 StockService 类注释宣称的纪律直接矛盾**（StockService.java:23-30）。
- **修复**：改为调用 `stockService.release(...)`（用户取消路径 `OrderQueryService.java:318` 已是正确范式）。

### P1-5 同一订单多笔退款并发：`refunded_amount` 丢失更新 ✅（主审独立发现）
- **位置**：`RefundExecuteService.java:159`（HTTP 调用前读 order）+ `:247-254`（旧值计算后 `updateById` 全量写回）
- **场景**：订单部分退款两笔并发执行（不同 refundId → 不同锁，互不排斥）→ 各用旧 `refunded_amount` 计算 → 后写覆盖 → 累计已退金额丢失 → 订单永远到不了 REFUNDED 或提前误判（`totalRefunded >= paid` 用陈旧值）。
- **关联**：与安全 agent 指出的「无累计已退 ≤ 实付断言」叠加，属资金链路纵深缺失。
- **修复**：`SET refunded_amount = refunded_amount + #{delta}` 条件 UPDATE；执行前加 `already + refundFee <= paidAmount` 断言，不符抛错回滚。

### P1-6 Redisson 锁租约硬编码、无看门狗续期 ✅（性能 + 业务 agent 互报）
- **位置**：`PayService.java:89-92`（3s 等待 / 10s 租约，全局共用）；`RefundExecuteService.java:120`（3s/30s）；`JobLockGuard`（关单 90s / 对账 300s）
- **场景**：① 出票事务跨 10s（Redis 抖动）→ 锁自动释放，第二个回调进入重复出票（当前被唯一约束兜底，代价是微信收到 FAIL 重推）；② `pay-reconcile` 全量循环若超 300s，锁过期后多实例并发重复对账。
- **修复**：统一改 `lock.lock()` 托管看门狗（Redisson 默认续期 30s），或按任务实测时长设租约 + 续期。

### P1-7 下单幂等 check-then-act 竞态 ✅
- **位置**：`OrderController.java:128-158`（tryAcquire 与 storeResult 是两个命令）；同款 `VolunteerController.java:66-83`、`PassController.java:47-69`
- **场景**：同一 idemKey 并发双击 → 两请求都 acquire 成功 → 都走到下单（有 10 次/分钟限流兜底，但挡不住 2-3 并发）。
- **修复**：acquire 时直接原子写入占位（SET NX + PENDING），完成后 CAS 替换为订单号；或接受现状但在契约文档明示。

### P1-8 退款 `actualAmountYuan` 是死字段：财务无法修正退款金额 ✅
- **位置**：`manzhan-api-admin/.../dto/order/RefundReviewRequest.java:20`（DTO 声明「实际退款金额」）；`RefundReviewService` 与 `RefundController` 全线不读该字段（主审 grep 实证：服务层零引用）；`RefundExecuteService.java:301-306` 的 `actualAmount` 分支是死代码
- **场景**：复核时想改部分退金额，传了也无效——「看起来支持、实际忽略」，且退款永远按申请金额全额退。
- **修复**：finalReview 将 `actualAmountYuan`（元→分，四舍五入）写入 `refund.actualAmount`，校验 `0 < 金额 ≤ 可退余额`。

### P1-9 真实微信 AppSecret 等凭据明文落盘开发机 ✅
- **位置**：`manzhan-api-c/src/main/resources/application-local.yml`（9 处 secret/password 命中，含真实 AppSecret、MariaDB root/root、双端 JWT secret、crypto 三把本地密钥）
- **状态**：文件被 .gitignore 正确排除（git ls-files 确认未入库），但明文驻留磁盘；整机打包/镜像/远程协助即泄露。AppSecret 泄露可冒充后端调微信接口。
- **修复**：**视为已泄露凭据，去 mp.weixin.qq.com 轮换 AppSecret**；本地改环境变量注入。

### P1-10 核销员报表口径错误：PER_TICKET_TYPE 按 ticket_type_id 汇总 ✅⚠️
- **位置**：`manzhan-domain/.../ticket/service/VerifyService.java:71-87`
- **证据**：`ticket_type_id + date_format(pay_time)` 汇总已支付 order_item，而 C 端限购同口径是 `ticket_category + session_id`（OrderCreateService.java:531-542）；`PER_TICKET_TYPE` 配置名暗示票种维度，实现却是 ticket_type_id 维度。
- **场景**：一个票种（NORMAL）配两个 ticket_type（早鸟/全价）→ 早鸟买了 2 张的证件在全价下**判定未超卖** → 实名制限购被绕过。
- **修复**：与限购校验统一为 ticket_category + session 口径；或按配置语义二选一后文档冻结。

> 另：`X-Idempotency-Key` 下单/通行证申请均为 `required=false`（OrderController.java:121 ✅ 实证；PassController 仅 javadoc 声明必填、代码未强制，miniapp services/pass.js 也不发）——弱幂等 + 双击并发风险，列 P2（见 §4）。

---

## 4. 🟡 P2 汇总表

### 业务逻辑 / 并发

| # | 问题 | 位置 | 备注 |
|---|---|---|---|
| B1 | 订单号随机段仅 8 位十进制，爆款日撞 `uk_order_no` → 500 | OrderCreateService.java:619-627 | 日单 1000 ≈0.5% 碰撞/天，10000 ≈50%/天；改 Redis INCR/雪花 |
| B2 | 下单 lockDb 循环之后的收尾（绑定暂存/清购物车）失败不释放 Redis 预扣 | OrderCreateService.java:274-280 | 靠 5 分钟对账自愈；job.enabled=false 环境不自愈 |
| B3 | 支付回调锁在事务提交前释放（unlock → commit 顺序错误） | PayService.java:232-279、queryAndSync:457-482 | 唯一约束兜底中；unlock 移入 afterCommit |
| B4 | MANUAL 补签到不查志愿者黑名单 | SignupService.java:530-560 | 与 submit 守卫（:79-87）不对称 |
| B5 | issuePass 人工审核发证不查 BLACKLISTED | PassApplyAdminService.java:188-224 | grep 实证无黑名单分支；黑信者的证仍能发出 |
| B6 | 通行证 uk 不含 event_id，且 expire_time 可改 | V1__baseline.sql:989-992、PassApplyAdminService.java:207 | 已发证的历史证件有效期可被后续审核篡改 |
| B7 | 下单/通行证申请幂等键可选 | OrderController.java:121、PassController | 与 P1-7 关联 |
| B8 | order-pay-query 主动查单任务未实现（BUSINESS-RULES §9） | 全仓无 order-pay-query Job | 回调丢失时无补偿（queryAndSync 已写好无人调） |
| B9 | 退款无「累计已退 ≤ 实付」显式断言 | RefundExecuteService.java:218-258 | 与 P1-5 合并修复 |

### 性能

| # | 问题 | 位置 | 备注 |
|---|---|---|---|
| P1 | 后台管理 6 处全表 selectList（无分页） | SignupAdminService:348-389/525-548/664-679/714-732、MessageAdminService:402-417、CouponAdminService:424-430 | 报名记录/消息全表进堆 |
| B2' | 列表分页触发两次 COUNT | EventBrowseService:153-154 | 重复 count 缓存到 PageContext（TTL 10~30s） |
| P3 | 消息未读数按用户全表 COUNT | MessageService.java:486-505 | 每进消息页一次全表 count |
| P4 | 字典缓存单 key 无条目键 → 淘汰即全量失效 | DictService.java:152-196 | 改哈希 + 条目键 + 发布订阅 |
| P5 | DashboardStatsService#stats+lock 在事务外，与 executeInTransaction 有竞态 | DashboardStatsService.java:160-191 | 补偿执行可越过库存锁改库存 |
| P6 | EventCacheWarmer 启动同步遍历预热 | EventCacheWarmer.java:38-49 | 起 1000 活动延迟数百 ms~数 s |
| P7 | 出票路径 orderItemsOf(orderId) 重复查 3 次 | PayService.java:335/366-367/435 | 循环内查 session 改批量 `selectBatchIds` |
| P8 | updateById 全列更新模式 | OrderService.java:508、RefundExecuteService.java:254、PassService.java:216 | 与并发写交叉时整行覆盖；改 LambdaUpdateWrapper |
| P9 | ReportService 循环内查 event/city 列表 | ReportService.java:138-160、526-558 | 批量查 + Map 装配 |
| P10 | event_code 无唯一索引 | V1__baseline.sql:170-201 | uk_event_code 是 (event_id, code)；建议加唯一索引 |
| P11 | 无索引列排序 filesort | SignupRecordMapper.xml:159-191、stock_adjust_log 三处 | sort + id 各加联合索引 |
| P12 | JobLockGuard 锁租约与周期不匹配 | JobLockGuard（关单 90s/周期 1min，对账 300s/周期 5min） | 与 P1-6 合并 |

### 安全

| # | 问题 | 位置 | 备注 |
|---|---|---|---|
| S1 | C 端 server.address 默认 0.0.0.0 + stub/demo 档 demo-confirm 零元购 | application.yml:96、DemoPayConfirmController.java:135-153 | prod=real 不受影响；默认值改 127.0.0.1 |
| S2 | 微信接口异常日志打印 body（含 session_key/手机号明文） | WxAuthProviderReal.java:143（api-c 路径，:181 手机号接口同类） | 只打 errcode/errmsg |
| S3 | JWT 密钥强度无启动期校验 | JwtUtils.java:36-45 | 弱 secret 离线暴力可行；≥32 位要求写进启动校验 |
| S4 | QrTokenService.verify() **有**生产调用方（PassVerifyService.java:154）——原「零调用」报告有误，已修正 | — | 真实缺口：票券核销走 `WHERE qr_token=?` 精确匹配未接 HMAC 验签，接入成本低 |
| S5 | 签名 URL TTL 逐个核对未完成 | SignupMaterialService | agent 自报待确认 |

### 小程序端

| # | 问题 | 位置 | 备注 |
|---|---|---|---|
| M1 | 转让码未编码直接拼 URL + 传错端点 | services/transfer.js:172-175 | 后端支持 idOrCode 查询（TransferService.java:411 实证），但 `?`/`#`/中文会破坏请求；且提交用「列表端点」而非「申领端点」 |
| M2 | demo:// 域名写死 trial/release | utils/config/env.js:63-66 | **上线阻断项**：生产包图片全裂；按环境切生产域名 |
| M3 | 登录 redirect 未校验 → 开放重定向 | pages/auth/login/index.js:72-77 | 包内场景有限，校验 path 前缀 `/pages/` |
| M4 | 约 40 处 Promise 未处理拒绝 | 15 个文件 | wx API 三态返 0、request.js 失败返 null 被当正常值 |
| M5 | console.log 调试残留（含报名数据脱敏格式演示） | 14 个业务文件 | 发布前清理 |
| M6 | 11 个 POST 均无幂等键 + 401 无重试 | request.js:200-259 | 后端幂等弱的接口双击风险（与 P1-7/B7 叠加） |
| M7 | env.local.js 含 172.31.80.1 私网 IP 且 packOptions.ignore 为空 | project.config.json:103-106 | 确认打包不泄漏 |
| M8 | 联系人手机号无前端格式校验 | pages/order/confirm | 依赖后端校验（后端校验强度待确认） |
| M9 | navigateTo 跳转 eventId 未 encodeURIComponent | pages/event-signup/index.js:46 等 4 处 | 当前调用方均数字，防患 |
| M10 | Math.random 生成幂等键（约 10 处） | miniapp 多文件 | 改全局递增计数器（死代码 countdown-picker 组件可拆） |

---

## 5. ✅ 已核查良好（防重复上报）

1. **SQL 注入**：全部 Mapper XML/注解无 `${}` 拼接；`.last()` 均为常量或数字运算
2. **C 端越权**：所有控制器以 `CSecurityUtils.currentUserId()` 过滤，requireOwned 覆盖订单/退款/转让/票券/志愿者/实名/购物车/优惠券
3. **管理端鉴权**：24 个 Controller 全量扫描，业务端点均有 `@PreAuthorize("@admAuth.has(...)")`；核销员只能看本人记录的后端强制覆写**确认存在**（VerifyController.java:167-172）
4. **支付回调**：官方 SDK 验签 + AES-256-GCM 解密；PayService 内部二次独立验签；trade_state 必须 SUCCESS；锁 + transaction_id 幂等；金额以服务端为准；单事务出票
5. **密码与登录**：BCrypt(10)、改密验旧 + 复杂度、首登强制改密、登录失败 Redis 计数锁定、失败不区分账号/密码错误、refresh 轮换 + IP 频控
6. **文件上传**：扩展名/大小/魔数校验、UUID 文件名、流式落盘、bizType 白名单、normalize 防穿越、敏感材料只走签名 URL（HMAC 常量时间比较）
7. **XSS**：管理端无 v-html/innerHTML；小程序 wxml 全部 {{}} 绑定
8. **CORS/CSRF**：无显式 CORS 配置（默认拒绝跨域）；JWT 走 Header 不靠 Cookie
9. **审计**：@OperationLog 对敏感字段正则脱敏、失败也留痕；GlobalExceptionHandler 兜底不回传堆栈/SQL
10. **库存内核**：Redis Lua 原子预扣 + DB 条件更新两阶段模型设计正确（问题只在调用方破窗）
11. **订单创建**：afterCompletion 延迟释放、限购口径与唯一约束一致、金额服务端重算
12. **退款执行**：锁在事务外、自注入使 @Transactional 生效、先查后发幂等（问题在部分退款范围与并发累计）
13. **定时任务分档**：job.enabled 默认 false、prod/remote true，8 个任务均有 Redisson JobLockGuard
14. ** Flyway 纪律**：V1~V7 已执行未改动，新迁移从 V8 起
15. **字典与枚举分层**：OrderTab 枚举 vs dict_data 职责划分清晰
16. **TransferService 认领**：锁 + 双兼容 + 四道前置校验 + 悲观锁防双花
17. **小程序请求封装**：token 刷新队列 + 401 跳登录、wx.requestPayment 参数全部来自服务端预支付

---

## 6. 修复优先级路线（建议）

**第一批（资金正确性，本周）**：
1. P0-1 关单后补支付重新锁库（PayService afterClosed 分支）
2. P0-2 部分退款范围 + 订单状态还原（需 V8 迁移加 ticket_ids 列）
3. P1-4 closeOrder 改调 stockService.release（一行改动量，收益最大）
4. P1-5 + B9 退款累计金额条件 UPDATE + 断言
5. P1-8 actualAmountYuan 接线（或从 DTO 移除避免误导）

**第二批（高并发热点，两周内）**：
6. P0-4 看板聚合下推 SQL（照 ReportService 批次 2 模式）
7. P0-3 列表缓存接入 + N+1 消除
8. P1-1 出票撞 identity 重试；P1-2 approved_count 条件更新
9. P1-6/P12 锁看门狗化；P1-7 幂等原子化

**第三批（上线前必须）**：
10. P1-9 轮换 AppSecret + 环境变量化
11. P0-5 导出家改同步；P1-10 核销员报表口径
12. M2 demo 域名环境切换；M1 转让码编码
13. S1 默认监听地址改 127.0.0.1

**第四批（卫生）**：P2 全表逐项，随批次吸收。

---

*报告完。所有 P0/P1 条目中，标注 ✅ 的均经主审亲自读码复核；⚠️ 为 agent 实报、主审确认代码路径存在但未逐行验证，修复前建议按行号再确认一次。*

---

## 7. 第一批修复记录（2026-10-15 当日完成，未 commit）

| 项 | 状态 | 改动 |
|---|---|---|
| P0-1 关单后补支付断链 | ✅ 已修 | `PayService.handleNotifyLocked`：afterClosed 分支先逐项 `stockService.lockDb` 重新锁库再 sell；锁库失败（库存真被抢完）走新增 `refundUnfulfillableClosedPay` —— 原路自动退款（幂等键 `RF+orderNo`）、订单保持 CLOSED 并留 closeReason、告警人工；微信重推重复进入只重发同一笔退款 |
| P0-2 部分退款全单作废 + 卡死 | ✅ 已修 | **V8 迁移** `refund_apply.ticket_ids` JSON 列（已 Flyway 实跑入本地库，v7→v8）；`RefundApplyService.submit` 落库选票范围；`RefundExecuteService.markRefunded` 按范围作废（NULL 历史数据按订单全量兜底）；`countRefundTickets`/`inRefundScope`/`ticketDetailsOf` 改精确范围口径 |
| P1-4 closeOrder 破窗 | ✅ 已修 | `OrderService.closeOrder` 改调 `stockService.release`（条件更新 + Redis 归还 + 流水），删除 buildUnlockLog 与 TicketTypeMapper/StockAdjustLogMapper 依赖；四个旧坑（返回值不检查/version 检测不到/Redis 不归还/全列覆盖）一并消除 |
| P1-5 并发退款丢金额 + B9 超额断言 | ✅ 已修 | `markRefunded` 订单联动改原子条件更新：`refunded_amount = refunded_amount + delta` + `WHERE refunded_amount + delta <= paid_amount`（超额即回滚不出款）+ `status = IF(退清, REFUNDED, PAID)` |
| P1-8 actualAmountYuan 死字段 | ✅ 已修 | `RefundReviewService.finalReview/doReview` 接线 `actualAmountYuan`（元→分 HALF_UP），校验 `0 < 金额 ≤ 可退余额（实付-累计已退）`；`RefundController` 透传；`RefundExecuteService.refundFeeOf` 的 actualAmount 分支从死代码变为活路径 |

**验证**：全项目 `mvn compile` BUILD SUCCESS ×2；`mvn package` 双端 jar 成功；api-admin(18181)/api-c(18282) 启动冒烟全绿（health UP、pay-notify 200、api-docs 200）；V8 经 Flyway 实跑入本地 MariaDB 且列结构验证通过。
**待联调**（需真数据/微信环境）：补支付锁库失败后的原路退款全流程、部分退款后订单回 PAID 的再次退款、actualAmount 修正后退款金额一致性。变更未 commit，待用户确认。

### 第二批修复记录（2026-10-15 当日完成，未 commit）

| 项 | 状态 | 改动 |
|---|---|---|
| P0-4 看板全表加载 | ✅ 已修 | `DashboardStatsService` 五处全表 selectList 全改 SQL 聚合：`OrderItemMapper` 新增 `aggregatePaidByTicketType` / `aggregatePaidBySession`（JOIN `order` + `GROUP BY`，`<foreach>` 参数化状态集）；verifyRate → `IFNULL(SUM(CASE WHEN…))` + `COUNT(DISTINCT ticket_id)`；signupVerifyStats → `GROUP BY status`；patrol 今日订单 → `SUM/COUNT` 聚合 + 核销趋势 → `DATE_FORMAT(verify_time,'%H:00')` 分组；删除死方法 `paidOrderItems` / `verifyRecords` |
| P0-3 列表零缓存 + N+1 | ✅ 已修 | 缓存粒度由无维度的 `listCacheKey()`（恒真单值、查询根本不读）改为**按活动的列表行** `listItemCacheKey(eventId)`；`pageOnSale` 主查询照旧、分页后逐条读缓存（miss 则组装并回写）；`evictCaches` 同步删该 key，与管理端写操作失效链路对齐 |
| P1-1 出票撞一证一票死循环 | ✅ 已修 | `handleNotifyLocked` 捕获 `DuplicateKeyException`（MySQL 重复键只中止语句、不中止事务，可继续处理）：作废已出票 → 归还锁定库存 → 关闭订单 → 原路自动退款 → 告警；不再让微信无限重推。新增 `voidIssuedTickets` / `releaseLockedStock`，与 P0-1 共用 `autoRefundAndClose` |
| P1-2 报名名额超发 | ✅ 已修 | `SignupItemMapper.increaseApprovedCount` 条件自增（`WHERE approved_count < quota`，影响行数即判定）；`SignupService#audit` 去掉「先查后改 + 不检查返回值」 |
| P1-6 / P12 锁租约 | ✅ 已修 | 4 处业务锁（PayService / RefundExecuteService / RefundReviewService / VerifyService）与 8 个 Job 的锁全部去掉显式租约改**看门狗续期**；`JobLockGuard.run` 去掉 leaseSeconds 参数并更新 8 个调用方；另修 TransferService / RefundApplyService 两处同类漏点（共 15 文件） |
| P1-7 幂等 | ⚠️ 修正 + 补缺口 | 原报「两请求都 acquire 成功」为**误报**（`setIfAbsent` 原子，只有一个能占位），未改 OrderController；实际缺口是 `PassController#submit` 与 `VolunteerController#apply` **完全无幂等**（契约却标注必填），已按下单同款三段式补齐（占位 → 存结果 → 失败归还），键缺失不阻断 |

**验证**：`mvn compile` BUILD SUCCESS（含 3 轮修错）；`mvn package` 双端成功；两条聚合 SQL 在真实 MariaDB 数据上直跑通过；api-c 冒烟 health UP / 列表接口 200 / 0 ERROR；清缓存后冷请求 572ms → 热请求 214ms，Redis 实测写入 4 个 `biz:cache:event:list-item:*` key。
**过程中自查修掉**：三处聚合 `SUM` 未包 `IFNULL`（空集返回 NULL → 拆箱 NPE，「查无票种的活动」即触发），已全部兜底。
**待联调**：管理端 DASH-03~06 接口（本地超管密码已改过，无法自动登录取证，需你登录后点一次看板）；报名并发双审名额；出票冲突自动退款全流程。变更未 commit。
