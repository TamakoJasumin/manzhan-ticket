# 漫展票务 · C 端后端增量建设 + 管理端缺口补齐 架构设计与任务分解

> 版本：v1.0 ｜ 日期：2026-09-30 ｜ 作者：架构师（高见远）
> 范围：`manzhan-api-c`（C 端小程序后端，端口 8080，从零到 43 接口全量）+ `manzhan-api-admin`（11 项契约缺口 + 2 个已确认 Bug）
> 权威依据：`docs/API-CONTRACT-MINIAPP.md`（C 端 43 接口）、`docs/API-CONTRACT-ADMIN.md`（管理端缺口字段）、`docs/BUSINESS-RULES.md` §10（39 参数 / 16 决策点已冻结）、`docs/schema.sql`（33 表终态）、`docs/ARCHITECTURE.md`（双应用/共享单库/双鉴权/key 前缀）

---

## Part A：实现方案 + 框架选型确认

### A.1 现状与核心难点

| 项 | 现状（已实测，直接采信） | 本设计处置 |
|---|---|---|
| api-c 业务代码 | 0 行，仅 `MiniAppApplication` + 4 个 config | 全量新建（Controller/DTO/security/job/integration） |
| api-c 鉴权 | **缺 `spring-boot-starter-security`** → 无过滤链 | 补依赖 + 新建 C 端独立鉴权链（与 admin 物理隔离） |
| api-c 配置 | 无 `jwt.c.secret` 段 | 新增 `jwt.c.*` 配置段与 `CJwtProperties` |
| domain 表覆盖 | 37 entity / 36 mapper，**缺 `cart`/`cart_item`/`pass`/`pass_apply`** | 补 4 表 entity + mapper |
| domain service 语义 | 现有 service **全部是管理端语义**（审批/后台管用户/后台管报名） | **新增 C 端用户侧 service，严禁语义复用**（见 A.3 边界裁决） |
| 微信依赖 | 资质未到位 | Provider 抽象 + 本地桩（可配置切换），主流程本地可跑通 |
| 文件存储 | 本地磁盘，未升级 OSS | 定义 `FileStorage` 接口，`LocalFileStorage` 现用，OSS/MinIO 后置替换 |
| 定时任务 | **全项目 `@Scheduled` = 0** | C 端 8 个 + 管理端 6 个任务落地（带分布式锁 + 开关） |
| 管理端契约 | 139/143 ≈ 97% | 补 11 项缺口（3 P0 骨架 + 8 P2 完整）+ 2 Bug |

**三个真正的技术难点**
1. **双鉴权隔离**：C 端令牌必须与管理端互不通用 —— 靠「不同主体表（user vs admin_user）+ 不同密钥（jwt.c.secret vs jwt.admin.secret）+ 不同过滤链 + 不同 MapperScan 范围」四重保障。
2. **下单锁库存的并发正确性**：Redis Lua 原子预扣 → DB 条件更新 `locked_stock`，任一步失败整体回滚；退款「库存不回滚」与「限购额度释放」是两个独立机制（`refund.rollback_stock=false`，额度由票券转 `VOIDED` 释放 `dedup_key`）。
3. **微信外部依赖的隔离**：`WxAuthProvider`（code2session）/`WxPayProvider`（JSAPI 下单/回调验签/查单/退款）以接口收敛，业务代码只依赖接口，桩与真实实现按配置切换，**换真实实现零改业务代码**。

### A.2 框架与库选型（已冻结，不新增重量级依赖）

| 层 | 选型 | 说明 |
|---|---|---|
| Web | Spring Boot 3.5.16 + Spring Web MVC | 与现有工程一致 |
| 安全 | **Spring Security 6.x（api-c 新增引入）** | 照搬 admin 过滤链模式，换主体表与密钥 |
| 持久层 | MyBatis-Plus 3.5.17（+ `mybatis-plus-jsqlparser`，bannedDependencies 已约束） | 分页拦截器已在 `MybatisPlusConfig` |
| 缓存/锁 | Redisson 3.52.0（**必须 3.x**） | 分布式锁 `biz:lock:*` |
| 文档 | Knife4j(Next) 5.7.5 | C 端补 JWT securityScheme |
| 参数校验 | spring-boot-starter-validation | 与全局异常处理器联动 |
| 微信 SDK | **暂不引入（资质未到）** | 以 Provider 接口 + 桩替代；真实实现落地时再引入 `wechatpay-java`，不改业务代码 |
| 定时任务 | Spring `@Scheduled` + Redisson `tryLock` | 遵循 ARCHITECTURE §8 |

**架构模式**：分层单体（Controller → 领域 Service → Mapper），两应用共享 `manzhan-domain` 业务内核，**不做 RPC**（ARCHITECTURE §6）。C 端不引入 Flyway（迁移由 admin 独占）。

### A.3 「复用 / 新增 / 扩展」边界裁决（关键 → 防语义污染）

| 资源 | 裁决 | 理由 |
|---|---|---|
| 全部 **Entity / Mapper**（含新增 4 表） | **复用** | 数据结构天然共享，字段以 schema.sql 为准 |
| `SensitiveWordService`（留言敏感词/词库） | **复用** | C 端发布与 admin 审核共用同一词库与策略 |
| `TicketTypeService.stockAdjust`（**total_stock** 调整，必写流水） | **复用（仅 admin 调用）** | 供给侧总库存调整语义唯一 |
| **`StockService`（库存预扣/锁/释放）** | **新增（`domain/event`）** | ARCHITECTURE §5.2 要求「只有 StockService 能改库存字段」；当前不存在，C 端下单必须经它 |
| C 端用户登录/资料（`user` 表） | **新增 `UserAccountService`** | `UserAdminService` 是后台管用户语义，不可复用 |
| C 端实名（新增/删除/脱敏列表） | **新增 `RealnameUserService`** | `UserAdminService.revealRealname` 是「后台查明文+留痕」语义，与 C 端「本人脱敏只读」相反 |
| C 端下单/支付/出票 | **新增 `OrderCreateService` / `PayService`** | `OrderService` 是管理端（分页/对账/关单）语义 |
| C 端退票申请（**仅 INSERT**） | **新增 `RefundApplyService`** | `RefundReviewService` 是两级审批语义；C 端只写 `APPLIED` 初始行 |
| C 端报名提交/我的记录 | **新增 `SignupSubmitService`** | `SignupService` 是审核/导出/后台签到语义 |
| C 端留言列表/发布 | **新增 `MessagePublishService`**（内部复用 `SensitiveWordService`） | `MessageService` 是后台审核语义 |
| C 端票券列表/详情/二维码 | **新增 `TicketQueryService`** | `TicketService` 是补发/作废语义 |
| C 端通行证（列表/详情/申请） | **新增 `PassService`** | 通行证 C 端独占写入方 |
| C 端转让（发起/详情/领取） | **新增 `TransferService`（`domain/ticket`）** | `TransferRecord` 实体已在 ticket 包，无既有 service |
| C 端活动浏览（列表/详情/场次/票种） | **新增 `EventBrowseService`（`domain/event`）** | 只读、只返回 `ON_SALE`、含 C 端专属缓存与 `ruleTips/byDay`，与 admin 管理语义不同 |
| C 端购物车 | **新增 `CartService`（`domain/order`）** | 4 表代码从零 |
| 管理端缺口 service（退款执行/对账/活动复制等） | **新增或最小扩展**，不破坏现有方法签名 | 见 Part B 的「modify」标注 |

> **包归属**：`cart`/`cart_item` → `domain/order`（下单前置）；`pass`/`pass_apply` → `domain/ticket`（票券与通行证域）。符合 ARCHITECTURE §6.1 分包。

### A.4 微信 Provider 桩设计（本地可跑通 + 换真实零改动）

```
com.manzhan.domain.integration.wx     ← 纯接口（零外部依赖，SSH 核心契约）
  ├─ WxAuthProvider  : code2Session(code) → { openid, unionid }
  └─ WxPayProvider   : jsapiPrepay(...) / verifyNotify(headers,body) / queryOrder(outTradeNo) / refund(...)
com.manzhan.api.miniapp.integration.wx ← 实现（Spring Bean，按配置切换）
  ├─ WxAuthProviderStub  @ConditionalOnProperty(manzhan.wx.provider=stub, matchIfMissing=true)
  ├─ WxPayProviderStub   （同前缀）→ 生成可预测的假 openid / 假 prepay_id / 假验签通过
  └─ WxAuthProviderReal / WxPayProviderReal  @ConditionalOnProperty(manzhan.wx.provider=real)  ← 资质到位后实现
```

- 业务 Service 只 `@Autowired WxAuthProvider / WxPayProvider`（注入接口），**不感知实现**。
- 桩的 `code2Session` 以 `code` 稳定派生 openid（`"stub_openid_" + md5(code)`），保证反复联调同一用户同一账号。
- 桩的支付回调：`verifyNotify` 返回通过、`jsapiPrepay` 返回 `prepay_id=stub_...`，便于本地把「下单→支付→回调→出票」整链跑通。
- 切换只需改一行配置 `manzhan.wx.provider=real`，不加任何 `if/else` 到业务代码。

### A.5 文件存储抽象（本地 → OSS/MinIO 无痛切换）

```
com.manzhan.common.storage.FileStorage          ← 接口
   String store(InputStream, bizType, originalFilename, contentType) → objectKey/URL
   String presignedUrl(objectKey, ttlSeconds)     → 本地实现返回带 HMAC 令牌的本机 URL；OSS 返回签名 URL
   void  delete(objectKey)
com.manzhan.common.storage.LocalFileStorage     ← 默认实现（@ConditionalOnProperty(manzhan.storage.type=local, matchIfMissing=true)）
com.manzhan.common.storage.OssFileStorage       ← 预留（未来 @ConditionalOnProperty(manzhan.storage.type=oss)）
```

- C 端 `FileController`（API-C-043）与 admin `CommonController` 统一走 `FileStorage`。
- **admin `CommonController` 现有逻辑**保留不动，但**下载接口的 `{month}` 校验需兼容 `exports` 目录**（见 T04 Bug 修复）。
- 签名 URL：本地实现用 `biz:storage:sign:{key}` 短期令牌近似「签名 URL」语义，接口契约字段（`fileUrl`/`downloadUrl`/`expiresIn`）在两种实现下一致。

---

## Part B：文件列表（相对路径，包结构，标注 新增/修改）

> 约定：`domain` = `manzhan-domain/src/main/java/com/manzhan/domain`；`c` = `manzhan-api-c/src/main/java/com/manzhan/api/miniapp`；`admin` = `manzhan-api-admin/src/main/java/com/manzhan/api/admin`；`common` = `manzhan-common/src/main/java/com/manzhan/common`。

### B.1 manzhan-common（公共，修改 + 少量新增）

| 文件 | 动作 | 说明 |
|---|---|---|
| `common/constant/RedisPrefix.java` | 修改 | 补 C 端 key 常量（session/refresh/idem/limit/cache/prepay） |
| `common/constant/GlobalConstants.java` | 修改 | 补 C 端请求头常量（X-Request-Id / X-Idempotency-Key / X-Client-Version / X-Channel） |
| `common/storage/FileStorage.java` | 新增 | 存储抽象接口 |
| `common/storage/LocalFileStorage.java` | 新增 | 本地磁盘实现（默认） |
| `common/storage/StorageProperties.java` | 新增 | `manzhan.storage.*`（type/dir/maxSizeMb/maxCount/urlTtlSeconds） |
| `common/config/CommonProperties.java` | 修改 | 补 C 端业务参数（realname/refund/transfer/message/upload/order 默认值） |
| `common/error/BizException.java` | 不改 | 已有 `BizException(int code, String msg, args)`（默认 HTTP 200），C 端复用 |
| `common/error/CommonErrorCode.java` | 不改 | C 端复用 40001/40002/40003；C 端额外码在 api-c 定义 |

### B.2 manzhan-domain（领域层：4 表补全 + C 端用户侧 service + 集成接口）

**新增实体 / Mapper（4 张缺失表，字段严格照 schema.sql）**

| 文件 | 动作 |
|---|---|
| `domain/order/entity/Cart.java` | 新增（表 `cart`） |
| `domain/order/entity/CartItem.java` | 新增（表 `cart_item`） |
| `domain/order/mapper/CartMapper.java` | 新增 |
| `domain/order/mapper/CartItemMapper.java` | 新增 |
| `domain/ticket/entity/Pass.java` | 新增（表 `pass`，`status` **三值** UNUSED/EXPIRED/VOIDED） |
| `domain/ticket/entity/PassApply.java` | 新增（表 `pass_apply`，`audit_status` 四值） |
| `domain/ticket/mapper/PassMapper.java` | 新增 |
| `domain/ticket/mapper/PassApplyMapper.java` | 新增 |

**新增 C 端错误码（per-domain，`C` 前缀，与 admin 语义区分；HTTP 默认 200）**

| 文件 | 覆盖号段 |
|---|---|
| `domain/user/error/CUserErrorCode.java` | 40011~40015、40101~40111 |
| `domain/event/error/CEventErrorCode.java` | 41001~41012、40301~40303 |
| `domain/order/error/COrderErrorCode.java` | 40201~40218、40401~40405 |
| `domain/order/error/CRefundErrorCode.java` | 40601~40608 |
| `domain/ticket/error/CTicketErrorCode.java` | 40811~40815、40901~40907 |
| `domain/signup/error/CSignupErrorCode.java` | 40701~40714 |
| `domain/message/error/CMessageErrorCode.java` | 40801~40805 |

**新增集成接口（纯接口，零外部依赖）**

| 文件 | 动作 |
|---|---|
| `domain/integration/wx/WxAuthProvider.java` | 新增（code2session 抽象） |
| `domain/integration/wx/WxPayProvider.java` | 新增（JSAPI 下单/验签/查单/退款抽象） |
| `domain/integration/wx/WxSession.java` / `WxPrepay.java` | 新增（DTO） |

**新增 / 扩展 domain service（C 端用户侧 + 库存内核）**

| 文件 | 动作 | 关键方法（示意） |
|---|---|---|
| `domain/event/service/StockService.java` | 新增 | `reserve(...)` Lua 预扣、`lockDb(...)` 条件更新、`release(...)`、`reconcile(...)` |
| `domain/event/service/EventBrowseService.java` | 新增 | `pageOnSale` / `detail` / `sessions` / `ticketTypes`（只读，C 缓存） |
| `domain/event/service/EventCopyService.java` | 新增 | `copy(operatorId, id)`（admin 缺口 EVT-14） |
| `domain/event/service/TicketTypeStatsService.java` | 新增 | `stats(ticketTypeId)`（admin 缺口 TT-11） |
| `domain/user/service/UserAccountService.java` | 新增 | `loginByWx(...)` upsert、`profile` / `updateProfile`、`requireRealnameVerified` |
| `domain/user/service/RealnameUserService.java` | 新增 | `list`(脱敏) / `add`(加密+校验位+去重) / `delete`(引用校验) |
| `domain/user/service/UserExportService.java` | 新增 | `exportUsers(...)`（admin USER-05，不含实名明文） |
| `domain/order/service/CartService.java` | 新增 | `addItem` / `list` / `updateItem` / `removeItem` |
| `domain/order/service/OrderCreateService.java` | 新增 | `create(...)`（锁库存+限购+实名+拆单） |
| `domain/order/service/OrderQueryService.java` | 新增 | C 端 `pageOrders` / `summary` / `detail` / `cancel` |
| `domain/order/service/PayService.java` | 新增 | `prepay(...)` / `handleNotify(...)`（出票）/ `queryOrder(...)` |
| `domain/order/service/RefundApplyService.java` | 新增 | `submit`(仅 INSERT `APPLIED`) / `pageRefunds` / `refundDetail` |
| `domain/order/service/RefundService.java` | 新增 | `execute`/`retry`/`query`（admin REF-05 骨架，走 WxPayProvider） |
| `domain/order/service/PayReconcileService.java` | 新增 | `reconcile(date)` / `trigger(date,fileUrl)`（admin RPT-03/04） |
| `domain/ticket/service/TicketQueryService.java` | 新增 | C 端 `pageTickets` / `summary` / `detail` + `qrToken` 生成 |
| `domain/ticket/service/PassService.java` | 新增 | `pagePasses` / `detail` / `submitApply` / `pageApplies` |
| `domain/ticket/service/TransferService.java` | 新增 | `initiate` / `detail` / `claim` |
| `domain/signup/service/SignupSubmitService.java` | 新增 | `pageItems` / `submit` / `pageRecords` / `summary` / `recordDetail` |
| `domain/signup/service/SignupMaterialService.java` | 新增 | `materials` / `downloadUrl`（admin SIG-08/09，签名 URL + 留痕） |
| `domain/message/service/MessagePublishService.java` | 新增 | `pageMessages` / `publish`（复用 SensitiveWordService） |
| `domain/message/service/MessageReplyService.java` | 新增 | `reply` / `top`（admin MSG-09/10） |
| `domain/order/service/OrderRemarkService.java` | 新增 | `appendRemark`（admin ORD-06，追加不覆盖） |
| `domain/admin/service/CmsAuditRuleService.java` | 新增 | `list` / `save`（admin CMS-12） |
| `domain/ticket/service/QrTokenService.java` | 新增 | `sign(v,t,k,e)` / `verify(token)`（HMAC-SHA256，常量时间比较） |
| `domain/order/service/OrderJobService.java` | 新增 | 定时任务领域逻辑（超时关单/查单/完成批次） |
| `domain/ticket/service/TicketJobService.java` | 新增 | 票券/通行证过期、转让过期 |
| `domain/event/service/EventJobService.java` | 新增 | 活动结束、库存对账 |
| `domain/signup/service/SignupJobService.java` | 新增 | 报名订阅消息推送（依赖 wx，可桩） |

> 说明：`InvoiceErrorCode`/`VerifyService`/`TicketService`/`OrderService`/`SignupService`/`MessageService`/`CmsService`/`UserAdminService`/`RefundReviewService` **均不改签名**，仅在必要处**追加**方法（如 `EventService.copy` 若选择扩展方案）。

### B.3 manzhan-api-c（C 端应用：全量新建）

**pom / 配置**

| 文件 | 动作 |
|---|---|
| `manzhan-api-c/pom.xml` | 修改（**新增 `spring-boot-starter-security`**；`spring-boot-starter-cache`、`spring-boot-starter-aop` 视需要） |
| `c/config/CJwtProperties.java` | 新增（`jwt.c.secret` / `access-ttl-seconds` / `refresh-ttl-seconds`） |
| `c/config/WxProperties.java` | 新增（`manzhan.wx.*` 切换开关与（未来）凭据占位） |
| `c/config/SecurityConfig.java` | 新增（C 鉴权链 + 白名单 + 401/403 统一体） |
| `c/config/Knife4jConfig.java` | 修改（补 Bearer securityScheme） |
| `c/config/MiniAppBizProperties.java` | 新增（`manzhan.biz.c.*` 若不复用 common） |
| `c/config/WebConfig.java` | 不改（已存在） |
| `c/config/JacksonConfig.java` | 不改（已存在，Long→String 已对齐） |
| `c/config/SchedulingConfig.java` | 修改（`@Scheduled` 落地或在 job 类上） |
| `manzhan-api-c/src/main/resources/application.yml` | 修改（`jwt.c.secret: ${JWT_C_SECRET}` 无默认值，fail-fast） |
| `manzhan-api-c/src/main/resources/application-local.yml.example` | 修改（补 `jwt.c.secret` 本地值 + `manzhan.wx.provider=stub`） |
| `manzhan-api-c/src/main/resources/application-{dev,remote,prod}.yml` | 修改（`jwt.c.secret` 占位符 + `manzhan.wx.provider=real`） |

**security（C 鉴权四件套 + 会话/刷新）**

| 文件 | 动作 |
|---|---|
| `c/security/CUserPrincipal.java` | 新增（`userId` / `openid` / claims） |
| `c/security/CJwtTokenProvider.java` | 新增（签发/解析，`typ=ACCESS/REFRESH`、`jti`） |
| `c/security/CJwtAuthFilter.java` | 新增（照搬 admin 模式） |
| `c/security/CSessionStore.java` | 新增（Redis `c:session:{userId}`，封禁即时失效） |
| `c/security/CRefreshTokenStore.java` | 新增（Redis `c:refresh:{jti}` 一次性轮换） |
| `c/security/CSecurityUtils.java` | 新增（`currentUserId()`；注入到 Controller → 传 domain） |
| `c/security/IdempotencySupport.java` | 新增（`X-Idempotency-Key` 通用去重组件，`c:idem:*`） |
| `c/security/RateLimitSupport.java` | 新增（Redis 令牌桶 `c:limit:*`，429+40004） |

**integration（微信桩 + 存储接线）**

| 文件 | 动作 |
|---|---|
| `c/integration/wx/WxAuthProviderStub.java` | 新增 |
| `c/integration/wx/WxPayProviderStub.java` | 新增 |
| `c/integration/wx/WxAuthProviderReal.java` | 新增（占位，`manzhan.wx.provider=real` 时启用，资质到位后实现） |
| `c/integration/wx/WxPayProviderReal.java` | 新增（同上占位） |

**controller（43 接口，按组）**

| 文件 | 覆盖接口 |
|---|---|
| `c/controller/AuthController.java` | API-C-001/002 |
| `c/controller/UserController.java` | API-C-003/004 |
| `c/controller/EventBrowseController.java` | API-C-005/006/007/008 |
| `c/controller/CartController.java` | API-C-009/010/011/012 |
| `c/controller/OrderController.java` | API-C-013/014/015/016/017/018 |
| `c/controller/PayNotifyController.java` | API-C-019 |
| `c/controller/TicketController.java` | API-C-020/021/022 |
| `c/controller/SignupController.java` | API-C-023/024/025/026/027 |
| `c/controller/RealnameController.java` | API-C-028/029/030 |
| `c/controller/MessageController.java` | API-C-031/032 |
| `c/controller/RefundController.java` | API-C-033/034/035 |
| `c/controller/PassController.java` | API-C-036/037/038/039 |
| `c/controller/TransferController.java` | API-C-040/041/042 |
| `c/controller/FileController.java` | API-C-043 |

**dto（按域）**

| 文件 | 动作 |
|---|---|
| `c/dto/auth/*.java`（`WxLoginRequest` / `RefreshRequest` / `LoginResponse`） | 新增 |
| `c/dto/user/*.java`（`UserProfileVo` / `UpdateProfileRequest`） | 新增 |
| `c/dto/event/*.java`（`EventListItem` / `EventDetailVo` / `SessionVo` / `TicketTypeVo`） | 新增 |
| `c/dto/cart/*.java`（`CartAddRequest` / `CartUpdateRequest` / `CartVo` / `CartItemVo`） | 新增 |
| `c/dto/order/*.java`（`OrderCreateRequest` / `OrderCreateItem` / `OrderVo` / `OrderDetailVo` / `OrderSummaryVo` / `PayRequest`） | 新增 |
| `c/dto/ticket/*.java`（`TicketVo` / `TicketDetailVo` / `TicketSummaryVo`） | 新增 |
| `c/dto/signup/*.java`（`SignupItemVo` / `SignupSubmitRequest` / `MaterialDto` / `SignupRecordVo`） | 新增 |
| `c/dto/realname/*.java`（`RealnameVo` / `RealnameAddRequest`） | 新增 |
| `c/dto/message/*.java`（`MessageListItem` / `MessagePublishRequest`） | 新增 |
| `c/dto/refund/*.java`（`RefundSubmitRequest` / `RefundVo` / `RefundDetailVo`） | 新增 |
| `c/dto/pass/*.java`（`PassVo` / `PassDetailVo` / `PassApplyRequest` / `PassApplyVo`） | 新增 |
| `c/dto/transfer/*.java`（`TransferInitiateRequest` / `TransferVo` / `TransferClaimRequest`） | 新增 |
| `c/dto/file/UploadResultVo.java` | 新增 |
| `c/dto/PageVo.java` | 新增（C 端分页含 `hasNext`，**新增字段**） |

**job（C 端 8 个定时任务，带锁+开关）**

| 文件 | 任务名 |
|---|---|
| `c/job/OrderTimeoutCloseJob.java` | `order-timeout-close` |
| `c/job/OrderPayQueryJob.java` | `order-pay-query`（依赖 wx，桩可跑） |
| `c/job/TicketExpireJob.java` | `ticket-expire` |
| `c/job/EventFinishJob.java` | `event-finish` |
| `c/job/SignupNotifyJob.java` | `signup-notify`（依赖 wx，桩可跑） |
| `c/job/TransferExpireJob.java` | `transfer-expire` |
| `c/job/StockReconcileJob.java` | `stock-reconcile` |
| `c/job/OrderCompletedBatchJob.java` | `order-completed-batch` |

**error / exception**

| 文件 | 动作 |
|---|---|
| `c/error/CExtraErrorCode.java` | 新增（C 端通用码 40004/40005/40006/40071，401xx 见 domain C 枚举） |
| `c/web/CMiniExceptionAdvice.java` | 新增（仅当需要 C 端 HTTP 200 语义覆盖时；见待明确事项） |

### B.4 manzhan-api-admin（11 缺口 + 2 Bug）

| 文件 | 动作 | 覆盖 |
|---|---|---|
| `admin/controller/RefundController.java` | 修改 | REF-05 `retry` 骨架（走 `RefundService`+WxPayProvider） |
| `admin/controller/ReportController.java` | 修改 | RPT-03 `reconcile`、RPT-04 `reconcile/trigger` |
| `admin/controller/SignupController.java` | 修改 | SIG-08 `records/{id}/materials`（对齐字段）、SIG-09 `materials/{id}/download` |
| `admin/controller/TicketTypeController.java` | 修改 | TT-11 `{id}/stats` |
| `admin/controller/EventController.java` | 修改 | EVT-14 `{id}/copy` |
| `admin/controller/MessageController.java` | 修改 | MSG-09 `{id}/reply`、MSG-10 `{id}/top` |
| `admin/controller/OrderController.java` | 修改 | ORD-06 `{id}/remark` |
| `admin/controller/CmsController.java` | 修改 | CMS-12 `cms/audit-rules`（GET/POST） |
| `admin/controller/UserAdminController.java` | 修改 | USER-05 `user/export` |
| `admin/controller/CommonController.java` | 修改 | **Bug 修复**：下载 `{month}` 兼容 `exports`（导出文件可下载）；确认目录穿越校验为绝对路径 |
| `admin/config/SchedulingConfig.java` | 修改 | 管理端开启调度（`@Scheduled`） |
| `admin/job/RefundRetryJob.java` | 新增 | `refund-retry` |
| `admin/job/RefundQueryJob.java` | 新增 | `refund-query` |
| `admin/job/PayReconcileJob.java` | 新增 | `pay-reconcile` |
| `admin/job/ReportPrecomputeJob.java` | 新增 | `report-precompute` |
| `admin/job/SignupItemCloseJob.java` | 新增 | `signup-item-close` |
| `admin/job/AdminLogArchiveJob.java` | 新增 | `admin-log-archive` |
| `admin/dto/**` 新增 DTO | 新增 | `RefundRetryRequest` / `ReconcileTriggerRequest` / `MessageReplyRequest` / `OrderRemarkRequest` / `UserExportRequest` / `AuditRuleSaveRequest` |

> **无新增 Flyway 迁移**：4 张表（cart/cart_item/pass/pass_apply）已在 `V1__init_schema.sql` 建表；`schema.sql` 与迁移终态一致。**若实现中确实发现缺列，只能新增 V12+，且文件放 `manzhan-common/src/main/resources/db/migration/`，不得修改 V1~V11。**

---

## Part C：数据结构与接口（Mermaid 类图）

> 完整类图另存 `docs/class-diagram-c.mermaid`。仅列关键类与关系。

```mermaid
classDiagram
    class BaseEntity {
        +Long id
        +LocalDateTime createdAt
        +LocalDateTime updatedAt
        +Long createdBy
        +Long updatedBy
        +Long version
        +Integer deleted
    }
    class Cart { +Long userId +Long eventId +Integer itemCount +Integer totalQuantity +Integer selectedQuantity }
    class CartItem { +Long cartId +Long userId +Long eventId +Long sessionId +Long ticketTypeId +Integer quantity +Boolean selected +Long priceSnapshot +String status +String invalidReason }
    class Pass { +String passNo +Long userId +String type +Long eventId +Long passApplyId +Long realnameId +String realnameMask +String orgName +String physicalPassNo +LocalDateTime validStart +LocalDateTime validEnd +Integer verifyCount +String qrToken +Integer qrVersion +String status +String revokeReason }
    class PassApply { +String applyNo +Long userId +String passType +Long eventId +Long realnameId +String realnameMask +String formData +String contactPhoneMask +String orgName +String auditStatus +Long auditorId +String auditorName +LocalDateTime auditTime +String auditOpinion +Integer returnCount +Long passId }
    Cart "1" --> "*" CartItem : contains
    PassApply "1" --> "0..1" Pass : generates

    class StockService {
        +boolean reserve(Long ticketTypeId, int qty)
        +boolean lockDb(Long ticketTypeId, int qty)
        +void release(Long ticketTypeId, int qty)
        +void reconcile(Long ticketTypeId)
    }
    class EventBrowseService { +Page pageOnSale() +EventDetailVo detail(Long id) +List sessions(Long id) +TicketTypesVo ticketTypes(Long id, Long sessionId) }
    class UserAccountService { +LoginResult loginByWx(String code) +UserProfileVo profile(Long userId) +UserProfileVo updateProfile(Long userId, UpdReq r) +void requireRealnameVerified(Long userId) }
    class RealnameUserService { +RealnameListView list(Long userId, String idType) +RealnameVo add(Long userId, AddReq r) +void delete(Long userId, Long realnameId) }
    class CartService { +CartAddVo addItem(Long userId, AddReq r) +CartVo list(Long userId, Long eventId) +CartAddVo updateItem(Long userId, Long id, UpdReq r) +CartRemoveVo removeItem(Long userId, Long id) }
    class OrderCreateService { +OrderCreateVo create(Long userId, CreateReq r, String idemKey) }
    class OrderQueryService { +Page pageOrders(Long userId, Query q) +OrderSummaryVo summary(Long userId) +OrderDetailVo detail(Long userId, Long id) +CancelVo cancel(Long userId, Long id, String reason) }
    class PayService { +PrepayVo prepay(Long userId, Long orderId, String openid) +void handleNotify(headers, body) +PayStatusVo queryOrder(Long orderId) }
    class RefundApplyService { +RefundApplyVo submit(Long userId, Long orderId, SubmitReq r) +Page pageRefunds(Long userId, Query q) +RefundDetailVo detail(Long userId, Long id) }
    class TicketQueryService { +Page pageTickets(Long userId, Query q) +TicketSummaryVo summary(Long userId) +TicketDetailVo detail(Long userId, Long id) }
    class QrTokenService { +String sign(int v, String t, String k, long e) +QrPayload verify(String token) }
    class PassService { +Page pagePasses(Long userId, Query q) +PassDetailVo detail(Long userId, Long id) +PassApplyVo submitApply(Long userId, ApplyReq r) +Page pageApplies(Long userId, Query q) }
    class TransferService { +TransferVo initiate(Long userId, String ticketId) +TransferDetailVo detail(Long userId, String id) +TransferClaimVo claim(Long userId, String id, String realnameId) }
    class SignupSubmitService { +List items(Long eventId) +SignupRecordVo submit(Long userId, SubmitReq r) +Page records(Long userId, Query q) +SignupSummaryVo summary(Long userId) +SignupDetailVo detail(Long userId, Long id) }
    class MessagePublishService { +MessageListView page(Long eventId, Query q) +MessagePublishVo publish(Long userId, Long eventId, PubReq r, String idemKey) }
    class RefundService { +RefundRetryVo retry(Long adminId, Long id, String reason) +void query(Long id) }
    class PayReconcileService { +ReconcileVo reconcile(String date) +ReconcileTriggerVo trigger(String date, String fileUrl) }
    class WxAuthProvider { <<interface>> +WxSession code2Session(String code) }
    class WxPayProvider { <<interface>> +WxPrepay jsapiPrepay(req) +boolean verifyNotify(h,b) +WxOrder queryOrder(String outTradeNo) +WxRefundResult refund(req) }
    class FileStorage { <<interface>> +String store(stream,bizType,name,ct) +String presignedUrl(key,ttl) }
    class WxAuthProviderStub
    class WxAuthProviderReal
    class WxPayProviderStub
    class WxPayProviderReal
    class LocalFileStorage
    class OssFileStorage

    UserAccountService --> WxAuthProvider
    PayService --> WxPayProvider
    RefundService --> WxPayProvider
    OrderCreateService --> StockService
    OrderCreateService --> CartService
    OrderQueryService --> StockService
    CartService --> Cart
    CartService --> CartItem
    PassService --> Pass
    PassService --> PassApply
    TransferService --> QrTokenService
    TicketQueryService --> QrTokenService
    WxAuthProvider <|.. WxAuthProviderStub
    WxAuthProvider <|.. WxAuthProviderReal
    WxPayProvider <|.. WxPayProviderStub
    WxPayProvider <|.. WxPayProviderReal
    FileStorage <|.. LocalFileStorage
    FileStorage <|.. OssFileStorage
    Cart --|> BaseEntity
    CartItem --|> BaseEntity
    Pass --|> BaseEntity
    PassApply --|> BaseEntity
```

---

## Part D：程序调用流程（Mermaid 时序图）

> 完整时序图另存 `docs/sequence-diagram-c.mermaid`。以下覆盖 5 条关键链路。

### D.1 C 端扫码登录（API-C-001）

```mermaid
sequenceDiagram
    actor MP as 小程序
    participant C as AuthController
    participant UA as UserAccountService
    participant WX as WxAuthProvider(桩/真实)
    participant SS as CSessionStore
    participant DB as user 表
    MP->>C: POST /api/auth/wx-login {code}
    C->>WX: code2Session(code)
    WX-->>C: {openid, unionid}  (桩: 由 code 派生)
    C->>UA: loginByWx(openid)
    UA->>DB: upsert by uk_user_openid
    alt 新用户
        UA->>DB: INSERT user(user_no,...,realname_verified=0)
    end
    UA-->>C: {userId, openid, isNewUser, realnameVerified}
    C->>C: sign ACCESS(2h)+REFRESH(30d), jti
    C->>SS: SET c:session:{userId} = jti  TTL=access-ttl
    C-->>MP: {accessToken, refreshToken, expiresIn, userInfo}
```

### D.2 下单锁库存（API-C-013）

```mermaid
sequenceDiagram
    actor MP as 小程序
    participant OC as OrderController
    participant Idem as IdempotencySupport
    participant OS as OrderCreateService
    participant ST as StockService
    participant R as Redis
    participant DB as order/order_item/ticket_type
    MP->>OC: POST /api/orders (X-Idempotency-Key)
    OC->>Idem: 命中 c:idem:order:{userId}:{key}?
    alt 命中
        Idem-->>OC: 返回首次订单
        OC-->>MP: 首次订单(不重复锁库存)
    end
    OC->>OS: create(userId, req)
    OS->>OS: 校验实名/封禁/活动ON_SALE/开售/场次/限购(一证一票)
    loop 每个票种项
        OS->>ST: reserve(ticketTypeId, qty)  (Lua 原子 读-判-扣)
        alt 预扣失败
            ST-->>OS: false
            OS->>ST: release(已预扣项)  (部分成功不整单回滚, BR-BUY-012)
            OS-->>OC: 40302/40303
        end
    end
    OS->>DB: 事务: INSERT order + order_item; UPDATE ticket_type SET locked_stock+=n WHERE available_stock>=n
    alt DB 影响行数=0
        OS->>ST: release 回滚 Redis 预扣
        OS-->>OC: 40302
    end
    OS->>Idem: SET c:idem:order:{userId}:{key} TTL=24h
    OS-->>OC: orderVo(PENDING_PAY, expireTime=+15min)
    OC-->>MP: 200 {orderId, orderNo, payAmount}
```

### D.3 支付回调出票（API-C-019）

```mermaid
sequenceDiagram
    participant WX as 微信支付(桩/真实)
    participant PN as PayNotifyController
    participant PS as PayService
    participant WPP as WxPayProvider
    participant R as Redis
    participant DB as payment_record/order/ticket
    WX->>PN: POST /api/pay/notify (验签头 + body)
    PN->>PS: handleNotify(headers, body)
    PS->>WPP: verifyNotify(headers, body)
    alt 验签失败
        PS-->>PN: 40402
        PN-->>WX: {"code":"FAIL"}
    end
    PS->>R: tryLock biz:lock:order:pay-notify:{transactionId}
    PS->>DB: 按 uk_payment_transaction_id 查 payment_record
    alt 已 SUCCESS
        PS-->>PN: 幂等成功
        PN-->>WX: {"code":"SUCCESS"}
    end
    PS->>DB: 校验 amount.total == order.pay_amount
    alt 金额不符(40403)
        PS-->>PN: 告警, 不出票
        PN-->>WX: {"code":"FAIL"}
    end
    PS->>DB: 事务: order PENDING_PAY(或CLOSED补付)→PAID; INSERT payment_record; 逐张 INSERT ticket(UNUSED, 唯一ticket_no, qr_token); 锁定库存→已售
    PS-->>PN: 成功
    PN-->>WX: {"code":"SUCCESS"}
```

### D.4 核销（管理端 VerifyService，供 C 端扫码后展示的凭证被核销）

```mermaid
sequenceDiagram
    actor SC as 核销端(管理端小程序/PC)
    participant VC as VerifyController(admin)
    participant VS as VerifyService
    participant QRS as QrTokenService
    participant R as Redis
    participant DB as ticket/verify_record
    SC->>VC: POST /api/admin/verify/scan {qrToken}
    VC->>VS: verifyTicket(qrToken, adminId)
    VS->>QRS: verify(token)  (HMAC 常量时间比较)
    VS->>DB: 按 t 查 ticket; 比对 qr_version
    VS->>VS: 校验 status(USED/EXPIRED/VOIDED/TRANSFERRING/TRANSFERRED)+场次日期+有效期+退款中
    VS->>R: tryLock biz:lock:ticket:verify:{ticketId} (等待≤2s)
    VS->>DB: 事务: used_count+=1; 达 entry_limit→USED; INSERT verify_record(entry_seq); version 乐观锁
    VS-->>VC: 核销结果
    VC-->>SC: 200 {结果, 持票人脱敏}
```

### D.5 退票申请（API-C-033，仅 INSERT）

```mermaid
sequenceDiagram
    actor MP as 小程序
    participant RC as RefundController
    participant RS as RefundApplyService
    participant R as Redis
    participant DB as order/ticket/refund_apply
    MP->>RC: POST /api/orders/{id}/refund {ticketIds, reasonType, reason}
    RC->>RS: submit(userId, orderId, req)
    RS->>DB: 校验归属; order.status=PAID; 票券未核销/未失效/未转让; 活动未开始; 截止内(refund.deadline_hours=24)
    RS->>DB: 是否已有非终态申请? 有则返回既有(40604 / BR-VAL-030)
    RS->>R: tryLock biz:lock:refund:apply:{orderId}
    RS->>RS: 按 BR-REF-014 分摊计算 applyAmount
    RS->>DB: 事务: INSERT refund_apply(status=APPLIED); 冻结票券(不可核销/转让)
    RS-->>RC: refundVo(APPLIED, 待初审)
    RC-->>MP: 200 {refundApplyId, refundNo, applyAmount}
    Note over RS,DB: C 端仅 INSERT; 后续流转全部由管理端 RefundReviewService/RefundService 负责
```

---

## Part E：任务列表（有序 · 依赖 · 接口分类 · 预估文件数）

> **严格 5 个任务（硬性上限）**，按功能层次分组。每条 C 端接口显式标注 **【无微信依赖】**（本次完整实现，可联调）/ **【依赖微信】**（本次骨架：Provider 接口 + 本地桩，主流程可跑通）。

### T01 项目基础设施与 C 端鉴权地基 ｜ P0 ｜ 依赖：无 ｜ 预估文件：≈22

- **pom/config**：api-c `pom.xml`（+security）、`CJwtProperties`、`WxProperties`、`SecurityConfig`、`Knife4jConfig`(改)、`application*.yml` 补齐 `jwt.c.secret`。
- **鉴权四件套**：`CUserPrincipal`/`CJwtTokenProvider`/`CJwtAuthFilter`/`CSecurityUtils` + `CSessionStore`/`CRefreshTokenStore` + `IdempotencySupport`/`RateLimitSupport`。
- **公共**：`RedisPrefix`/`GlobalConstants` 补常量；`FileStorage`+`LocalFileStorage`+`StorageProperties`；`CommonProperties` 补 C 参数。
- **集成接口**：`WxAuthProvider`/`WxPayProvider` 接口 + DTO。
- **错误码铺底**：7 个 C 端 domain 错误枚举 + `CExtraErrorCode`。
- 接口分类：**地基，无接口**（为后续所有接口服务）。

### T02 领域层补全（4 表 + C 端用户侧 service + 微信桩 + 库存内核）｜ P0 ｜ 依赖：T01 ｜ 预估文件：≈40

- **4 表**：`Cart`/`CartItem`/`Pass`/`PassApply` 实体 + 4 Mapper。
- **库存内核**：`StockService`（Lua 预扣 + DB 条件更新 + 释放 + 对账）。
- **C 端 service**：`UserAccountService`/`RealnameUserService`/`EventBrowseService`/`CartService`/`OrderCreateService`/`OrderQueryService`/`PayService`/`RefundApplyService`/`TicketQueryService`/`QrTokenService`/`PassService`/`TransferService`/`SignupSubmitService`/`MessagePublishService`。
- **微信桩**：`WxAuthProviderStub`/`WxPayProviderStub`（`matchIfMissing=true`）+ Real 占位。
- 接口分类：**领域逻辑，无接口**（承载全部 43 接口的业务内核）。
  - 领域内方法已按【无微信依赖】/【依赖微信】切分：`PayService.prepay/handleNotify`、`UserAccountService.loginByWx`、`SignupJobService.push` 属【依赖微信】，其余属【无微信依赖】。

### T03 C 端 Controller 全量（43 接口 + DTO）｜ P0 ｜ 依赖：T02 ｜ 预估文件：≈40

- 14 个 Controller + 13 组 DTO + `PageVo`。
- 接口分类总表：

| 组 | 接口 | 分类 | 说明 |
|---|---|---|---|
| A | 001 wx-login | **【依赖微信】** | 骨架（桩由 code 派生 openid） |
| A | 002 refresh | 【无微信依赖】 | 完整 |
| A | 003 profile / 004 update | 【无微信依赖】 | 完整 |
| B | 005~008 活动/场次/票种 | 【无微信依赖】 | 完整 |
| C | 009~012 购物车 | 【无微信依赖】 | 完整 |
| D | 013 下单 | 【无微信依赖】 | 完整（锁库存核心） |
| D | 014 列表 / 015 统计 / 016 详情 / 017 取消 | 【无微信依赖】 | 完整 |
| D | 018 发起支付 | **【依赖微信】** | 骨架（桩返回 prepay_id） |
| D | 019 支付回调 | **【依赖微信】** | 骨架（桩验签通过，出票链路完整） |
| E | 020~022 票券 | 【无微信依赖】 | 完整（含 qrToken） |
| F | 023~027 报名 | 【无微信依赖】 | 完整 |
| G | 028~030 实名 | 【无微信依赖】 | 完整（AES-GCM 加密落库） |
| H | 031 留言列表 / 032 发布 | 【无微信依赖】 | 完整（敏感词） |
| I | 033 退票申请 / 034 列表 / 035 详情 | 【无微信依赖】 | 完整（仅 INSERT + 查询） |
| J | 036~039 通行证 | 【无微信依赖】 | 完整 |
| K | 040~042 转让 | 【无微信依赖】 | 完整 |
| L | 043 文件上传 | 【无微信依赖】 | 完整（FileStorage） |

> 统计：**无微信依赖 = 39 条**（完整），**依赖微信 = 4 条**（001/002? 注：002 refresh 不依赖微信，实际依赖微信为 001/018/019 = 3 条，加 002 归无微信）。精确口径：依赖微信 = {001, 018, 019} 共 3 条；无微信依赖 = 其余 40 条。

### T04 管理端 11 项缺口 + 2 Bug 修复 ｜ P0 ｜ 依赖：T01（可与 T03 并行）｜ 预估文件：≈26

- **P0 骨架（依赖微信）**：REF-05 `refund/{id}/retry`、RPT-03 `report/reconcile`、RPT-04 `report/reconcile/trigger` —— 定义 `RefundService`/`PayReconcileService` + WxPayProvider 桩，主流程可跑通。
- **P2 完整（不依赖微信）**：SIG-08/09、TT-11、EVT-14、MSG-09/10、ORD-06、CMS-12、USER-05。
- **Bug 修复**：
  1. `CommonController.download` 的 `{month}` 正则放宽以匹配 `exports` 目录（导出文件下载恢复）；确认防穿越用绝对规范化路径。
  2. 导出文件 URL 与下载路由口径对齐（`filePath`/URL 生成与 `download/{month}/{name}` 路由匹配）。
- **管理端定时任务**：6 个 Job（refund-retry/refund-query/pay-reconcile/report-precompute/signup-item-close/admin-log-archive）。
- 分类：**P0 3 条【依赖微信（骨架）】** + **P2 9 条【无微信依赖】**。

### T05 定时任务实现 + 端到端集成联调 ｜ P0 ｜ 依赖：T03、T04 ｜ 预估文件：≈10

- C 端 8 个 Job 落地（`@Scheduled` + Redisson `biz:lock:job:*` + `manzhan.job.enabled` 开关）。
- 微信桩自测闭环：下单→018 支付→019 回调→出票→020/022 查券→033 退票申请。
- 校验：双鉴权隔离（C 令牌调 admin 必须失败，反之亦然）；`jwt.c.secret` 与 `jwt.admin.secret` 不同；Redis 无密码时 `application-*.yml` 省略 password 键；`order` 表 `@TableName("`order`")` 反引号；Long→String 序列化生效（ID 为字符串）；金额为分；`hasNext` 正确。
- 交付：`mvn clean package -DskipTests` 通过、双应用可启动、`/actuator/health` UP。

### 任务依赖图

```mermaid
graph LR
    T01[T01 基础设施+C端鉴权地基] --> T02[T02 领域层补全 4表+用户侧service+微信桩]
    T01 --> T04[T04 管理端11缺口+2Bug+admin定时任务]
    T02 --> T03[T03 C端Controller 43接口+DTO]
    T03 --> T05[T05 定时任务+端到端联调]
    T04 --> T05
```

---

## Part F：依赖包列表（Maven）

### F.1 新增依赖（仅 api-c，版本由 parent `dependencyManagement` 统一）

```
- org.springframework.boot:spring-boot-starter-security      # C 端鉴权链（当前缺失，必须补）
- org.springframework.boot:spring-boot-starter-cache         # C 端 summary/event 缓存（与 admin 一致做法）[可选]
- org.springframework.boot:spring-boot-starter-aop           # 若 C 端需操作日志切面 [可选]
```

> **版本策略**：不写 `<version>`，全部继承 parent 的统一管理（Spring Boot 3.5.16 BOM）。**禁止**引入 `spring-boot-starter-web`（已在 api-c）。**禁止**引入 Flyway（api-c 不得执行迁移）。**禁止** Redisson 4.x、禁止 MyBatis-Plus 缺 `mybatis-plus-jsqlparser`（enforcer `bannedDependencies` 已兜底）。

### F.2 未来（资质到位后，本次不引入）

```
- com.github.wechatpay-apiv3:wechatpay-java   # 微信支付 APIv3（仅替换 WxPayProviderReal 实现时引入）
```

### F.3 已存在、本次复用（无需改动）

```
Spring Boot 3.5.16 / Spring Web MVC / Validation / Actuator
MyBatis-Plus 3.5.17 (+ mybatis-plus-jsqlparser)
Redisson 3.52.0 / MySQL8 driver + MariaDB driver / Knife4j(Next) 5.7.5 / HikariCP / Lombok / jjwt
```

---

## Part G：共享知识（跨文件约定）

**响应与字段**
- 统一响应体 `R<T> = {code, message, data, traceId}`；`code=0` 成功；`data` 无值时输出 `null`（**不省略字段**）；`traceId` 同时回响应头 `X-Trace-Id`。
- **一切 ID 字段用包装类型 `Long` → 序列化为字符串**（雪花 ID 超 JS 安全整数）；基本类型 `long`（`total`/计数）保持数字。Controller/DTO/VO 中 ID 一律 `String`。
- **金额一律整数「分」**，字段名以 `Amount` 结尾。
- 时间出站 `yyyy-MM-dd HH:mm:ss`（`LocalDateTime` 由各端 `JacksonConfig` 注册，**不能依赖 yml**）；`LocalDate` 为 `yyyy-MM-dd`；时区 `Asia/Shanghai`。
- 可选字段无值返回 `null`，不返回空串。

**分页**
- 请求 `pageNum`（默认 1）/`pageSize`（默认 20，最大 100）；C 端响应含 `hasNext = pageNum*pageSize < total`；列表排序统一 `created_at DESC, id DESC`。

**错误码**
- 号段：`400xx` 通用/鉴权、`401xx` 实名、`402xx` 订单、`403xx` 库存、`404xx` 支付、`405xx` 核销(管理端)、`406xx` 退款、`407xx` 报名、`408xx` 留言/转让、`409xx` 通行证、`410xx` 活动/票种、`411xx` 营销。
- **C 端与管理端码位可重号但语义以各自契约文档为准**；C 端错误码定义在 domain 的 `C*ErrorCode`（`C` 前缀），管理端沿用现有 `*ErrorCode`。
- C 端 `40001`→HTTP 401、`40003`→HTTP 403、限流 `40004`→HTTP 429、系统异常 `40000`→HTTP 500；**其余业务失败默认 HTTP 200**（见待明确事项 §H-2）。
- 消息占位符统一 `{0}`/`{1}`（由 `GlobalExceptionHandler` 替换）。

**鉴权（双体系隔离）**
- C 端主体 `user` 表，令牌密钥 `jwt.c.secret`，Claims `sub/userId/openid/typ/jti/iat/exp`，`typ ∈ {ACCESS, REFRESH}`；接口前缀 `/api/**`。
- 管理端主体 `admin_user`，密钥 `jwt.admin.secret`，前缀 `/api/admin/**`。
- **两把密钥必须不同**（违反则令牌互通 = 越权）；密钥走环境变量，不入库不入 Git。
- 领域层**不读 `SecurityContextHolder`**；Controller 解析出 `userId`/`adminId` 后作为参数传入 domain。

**Redis Key 前缀（ARCHITECTURE §7）**
- `c:` 仅 C 端：`c:session:{userId}`、`c:refresh:{jti}`、`c:idem:order|msg|signup:{userId}:{key}`、`c:limit:{scene}:{dim}`、`c:cache:order:summary:{userId}`、`c:cache:ticket:summary:{userId}`、`c:pay:prepay:{orderId}`。
- `admin:` 仅管理端：`admin:token:{adminId}`、`admin:captcha:{uuid}`、`admin:login:fail:{account}`。
- `biz:` **双方共用**（只经 domain 工具类读写）：`biz:stock:ticket_type:{id}`、`biz:cache:event:list|detail|sessions`、`biz:cache:msg:list:{eventId}:{page}`、`biz:cache:signup:schema:{itemId}`、`biz:cache:signup:schema`。
- 锁统一 `biz:lock:`：`biz:lock:order:pay:{orderId}`、`biz:lock:order:pay-notify:{transactionId}`、`biz:lock:order:close`、`biz:lock:refund:apply:{orderId}`、`biz:lock:refund:review:{refundId}`、`biz:lock:ticket:verify:{ticketId}`、`biz:lock:transfer:claim:{transferId}`、`biz:lock:signup:submit:{itemId}`、`biz:lock:job:{jobName}`。

**枚举（以 §8.1 契约口径为准，勿混淆同名不同义）**
- `order.status`：PENDING_PAY/PAID/CLOSED/REFUND_APPLYING/REFUNDED/COMPLETED。
- `ticket.status` **6 值**：UNUSED/USED/EXPIRED/TRANSFERRING/TRANSFERRED/**VOIDED**；`void_reason ∈ {REFUND, ADMIN_VOID}`（非状态值）。
- `pass.status` **3 值**：UNUSED/EXPIRED/VOIDED（**不**复用 ticket 六态）。
- `pass.type` **7 值**（七类一律免门票）；`ticket_category` **仅二值** NORMAL/VIP。
- `refund_apply.status` **7 值**：APPLIED/FIRST_APPROVED/APPROVED/REFUNDING/REFUNDED/**FAILED**/REJECTED（`FAILED` 对外文案「退款处理中」，不暴露「失败」）。
- `signup_record.status`：PENDING/APPROVED/RETURNED/REJECTED；`pass_apply.audit_status`：PENDING/APPROVED/RETURNED/REJECTED。
- `transfer_record.status`：PENDING/CLAIMED/CANCELLED/EXPIRED（**仅票券，无通行证转让**）。
- `cart_item.status`：VALID/INVALID。
- 枚举以 `VARCHAR` 存储枚举名。

**持久层纪律**
- `order` 表 `@TableName("`order`")` **必须带反引号**（SQL 保留字）。
- 不建物理外键；审计列由 `BaseEntity` + `MyMetaObjectHandler` 填充；`createdBy/updatedBy` 由业务层显式赋值。
- 唯一写入方（ARCHITECTURE §5.1）：`user`/`realname`/`cart`/`transfer_record`/出票 归 C 端；`refund_apply` C 端**仅 INSERT**；库存字段**只经 `StockService`**。
- C 端 `@MapperScan` **不含** `com.manzhan.domain.admin.mapper`（启动期即杜绝越权）。

**其他**
- 幂等键：下单 `X-Idempotency-Key`（24h）、留言（1h）、报名（10min）、回调按 `transaction_id`、支付按 `order_no`、退票按 `order_id`、转让按 `ticketId`、通行证按 `user+event+type`。
- 通行证核验**不改状态**，只累加 `verify_count`；通行证免票入场**不计人次**。
- `refund.rollback_stock=false` 与「限购额度释放」是**两个独立机制**（额度由票券 `VOIDED` 置 `dedup_key=NULL` 释放）。

---

## Part H：待明确事项

**H-1（建议主理人拍板）C 端 Token 有效期未冻结**（契约 §9 Q4/Q5）
- 契约 §2.2/§7.2 已写 accessToken=2h、refreshToken=30 天，但 `BUSINESS-RULES.md §10.1` 仅有管理端 `admin.session_timeout_hours=2h`，**C 端值未回填上游**。
- **建议裁决**：`jwt.c.access-ttl-seconds=7200`（2h，与管理端会话语义对齐、兼顾安全）、`jwt.c.refresh-ttl-seconds=2592000`（30 天，移动端常驻体验）。二者均可配置。**同时请回填 `BUSINESS-RULES.md §10.1`**。

**H-2（建议主理人拍板）C 端 `40002` 的 HTTP 状态冲突**
- C 契约 §3.1 标注 `40002 → HTTP 200`；但共享 `GlobalExceptionHandler` 对 Bean Validation 失败返回 **HTTP 400**（`CommonErrorCode.PARAM_ERROR=400`），且管理端契约本身要求 400。
- **建议方案**：C 端沿用共享处理器（参数错误 HTTP 400，语义最正确、两端一致），并把 `API-CONTRACT-MINIAPP.md §3.1` 的 `40002` HTTP 列**修正为 400**；仅业务层 `throw new BizException(40002, ...)` 走 HTTP 200。若坚持严格按现契约，则需在 api-c 增加 `CMiniExceptionAdvice` 覆盖（不推荐，双实现易漂移）。

**H-3（文档同步问题）**：契约 §9 的 Q6~Q15 实际已在 `BUSINESS-RULES.md §10.1/§10.2` 冻结（`limit_per_idcard=1`、`refund.deadline_hours=24`、`realname.max_count=5`、`signup.max_resubmit=3`、`transfer.expire_hours=24`、`transfer.max_times=1`、`message.intercept_action=REJECT`、`upload=10MB/5`、`pay_timeout_minutes=15`、`transfer.take_limit=占用` 等），仅契约文档未回填「已裁决」。**请统一回填三份文档**（契约/PRD/DATA-MODEL）以避免实现方误判为「未决」。

**H-4 微信 Provider 切换时点**：`manzhan.wx.provider` 默认 `stub`；`dev/remote/prod` 预置 `real`。资质与商户号到位后，仅需实现两个 `*ProviderReal` 并不改业务代码。**请确认切换凭据（AppSecret/商户私钥/APIv3Key/证书序列号）的注入方式（环境变量 vs 配置中心）**。

**H-5 文件存储切换**：本期 `manzhan.storage.type=local`；OSS/MinIO 接入为后续独立批次，届时新增 `OssFileStorage` 并切配置。**C 端材料下载（SIG-09/SIG-08）在 local 实现下用短期令牌近似签名 URL，契约字段不变**。请确认是否有 OSS 选型（阿里云 OSS / MinIO）时间表。

**H-6 `pass`/`pass_apply` 与 `cart`/`cart_item` 的包归属**：本设计置于 `domain/ticket` 与 `domain/order`（符合 §6.1 分包与「未来按包拆微服务」）。若产品希望 C 端通行证独立成域，请在实施前确认。

**H-7 通行证核验（核销）是否需 C 端界面**：按硬约束 #4 与 D-04，电子通行证仅作「人证一致性核验」，**核验动作在管理端核销端**，C 端只展示二维码与 `verify_count`。**C 端本期无核验接口**，请确认无遗漏需求。

**H-8 Flyway**：本批**不新增迁移**（4 表已在 V1 建）。若实现中确需补列，仅允许新增 V12+ 且置于 `manzhan-common/src/main/resources/db/migration/`，**严禁改动 V1~V11**。请确认无需 V12 前置变更。

---

> **交付物清单**：`docs/ARCHITECTURE-C-EXPANSION.md`（本文）、`docs/class-diagram-c.mermaid`、`docs/sequence-diagram-c.mermaid`。
> **实施纪律**：不改既有 Flyway；不改冻结参数；两密钥保持不同；`order` 表反引号；Redis 无密码时省略 password 键；C 端不得访问 `admin_*` 表。
