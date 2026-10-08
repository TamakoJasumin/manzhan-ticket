# 演示闭环 + 保留后端支付能力·设计方案（漫展票务小程序）

> 版本 v1.0 ｜ 日期 2026-10-08 ｜ 编制：架构师 高见远（Gao）
> 性质：**架构设计**（本次**未修改任何业务代码**，唯一新增为本文件）
> 触发问题：用户两条硬约束不可协商 —— ① 小程序主体为「个人」且暂时改不了 → 商户号（mchId）路径封死；② 无《营业性演出许可证》→ 票务类目本身可能过不了审。用户诉求：**「保留后端能力的同时前端功能闭环，至少能演示并模拟支付」**
> 结论可信度标注：🟢**官方明文** ｜ 🟡**官方口径但非承诺** ｜ 🔴**推断/待实测**
> 前置文档：支付选型结论见 [`WECHAT-PAY-OPTIONS-ASSESSMENT.md`](WECHAT-PAY-OPTIONS-ASSESSMENT.md)（虚拟支付不适用、主体一致性硬约束）；活文档进度见 [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md)

---

## 1. 结论先行

### 1.1 一句话推荐

> **推荐「方案丁：后端新增 `demo` 档位（`manzhan.wx.provider=demo`）+ 复用现有 `/api/pay/notify` 走真实出票逻辑」；前端 `services/pay.js` 在 `demo` 档位下跳过 `wx.requestPayment`、改调后端「模拟支付确认」接口。** 资质到位后**只改1 行配置**（`provider: demo` → `provider: real`）+ 前端 `env.js` 一个常量回退，业务代码与契约零改动。

### 1.2 三个必须先讲清的事实（纠正了若干常见误解）

| # | 事实 | 依据 | 对方案的意义 |
|---|---|---|---|
| **F1** | ⚠️ **`wx.requestPayment` 无法用假参数成功** —— 它是宿主 API，参数由微信支付网关校验（`prepay_id` 须真实存在且与 `appId/timeStamp/nonceStr/package` 绑定）。假参数在真机必然 `fail` | 🟢 微信支付 APIv3 下单返回 `prepay_id` 的定义 | **「不接真微信就让 `wx.requestPayment` 成功」在技术上无解**。必须绕过它，而不是伪造它 |
| **F2** | ✅ **后端出票逻辑已完整可用，且与微信解耦度高于预期** —— `PayService.handleNotify` 只依赖 `WxPayProvider` 接口的 `verifyNotify`；`PayNotifyController.parsePayload` 已**兼容明文 JSON**（非仅密文信封） | `manzhan-api-c/.../PayNotifyController.java:147-163`、`manzhan-domain/.../PayService.java:224-320` | **「模拟支付」不需要新写出票代码**，只需造一个能通过验签的报文 |
| **F3** | ✅ **`WxPayProviderStub.matchIfMissing = true`** —— 未配置 `manzhan.wx.provider` 时桩自动生效 | `manzhan-domain/.../WxPayProviderStub.java:38-39` | 演示环境「不配置即桩」，误漏配置的后果是**退化为桩**而非启动失败 —— 这在生产是**危险方向**（见 §3.4） |

### 1.3 关键纠正（与初始假设不符，实测后修正）

| 初始假设 | 实测结论 | 影响 |
|---|---|---|
| 「yml 中无任何 mchId 配置项」 | ⚠️ 部分不准确：`WxProperties.java:55` **已有 `mchId` 字段**（yml 里确实没有值） | 保留后端能力的成本比预期**更低**：绑定骨架已存在，只差私钥/APIv3Key/证书三项 |
| 「已有 `/orders/{id}/pay-status` 轮询接口」 | ❌ **不成立**：全项目 grep 该路径**零命中**，仅存在于契约 `API-C-113`（P1，§6 仅清单）。`PayService.statusOf/queryAndSync` 已实现但**无Controller 暴露** | 支付结果页的兜底轮询**当前无后端支撑**，闭环演示需补一个 Controller（3 个方法内，零逻辑） |
| 「`@Scheduled` 有效方法数 = 0」 | ✅ 成立（3 处命中全是 Javadoc）。但 `@EnableScheduling` **已就位**（api-c/api-admin 各 1 个 `SchedulingConfig`），且 `manzhan.job.enabled=false`（`application-shared.yml:60-63`） | 定时任务**只剩「写方法」这一步**，开关与调度基建已通 |
| 「P0 接口 43 条」 | ⚠️ 口径混淆：`API-CONTRACT-MINIAPP.md` 摘要表 **P0 = 31 条**，契约条目**总计 43 条**（含 P1/P2） | 对账文档须写「契约条目 43 条，其中 P0 31 条」，⛔ 不写「43 条 P0」 |

---

## 2. 现状盘点（实测口径）

### 2.1 后端支付能力

| 组件 | 路径 | 状态（实测） |
|---|---|---|
| 支付抽象 | `manzhan-domain/.../integration/wx/WxPayProvider.java` | **4 方法**接口：`jsapiPrepay` / `verifyNotify` / `queryOrder` / `refund`；查询与退款以嵌套 record 承载，domain层零 SDK 依赖 ✅ |
| 桩实现 | `.../WxPayProviderStub.java` | `@ConditionalOnProperty(havingValue="stub", matchIfMissing=**true**)`；`jsapiPrepay` 返回 `prepay_id = "stub_prepay_"`+MD5；`verifyNotify` **恒 true** 并缓存 body；`queryOrder` 恒返回 `SUCCESS`；`refund` 恒返回 `PROCESSING`。另含 3 个**联调用公开方法**：`lastNotifyBody()` / `isStub()` / `buildTransactionId()` / `buildNotifyId()` |
| 真实实现 | `.../WxPayProviderReal.java` | `@ConditionalOnProperty(havingValue="real")`（**无** `matchIfMissing`）；**4 个方法共 4 处** `throw new UnsupportedOperationException`（团队口径「5 处」实测为 **4 处**，口径差见 §9 U11：`UnsupportedOperationException` 字符串共 5 次命中，第 5 次在 `:15` 的 **Javadoc** `{@link}`，非真实 throw）；另有一个 `missingConfig()` 自检方法（`:96-105`）会**返回**配置项名而非抛异常 |
| 支付回调 | `manzhan-api-c/.../PayNotifyController.java` | ✅ **已完整实现**：`POST /api/pay/notify` **免 JWT**（`SecurityConfig.java:102-106` 白名单 `PUBLIC_POST_PATHS`）；响应 `{"code":"SUCCESS"\|"FAIL"}` **刻意绕开统一 `R` 包装**（`:108-113`）；**固定 HTTP 200**（官方「请重试」信号） |
| 回调解析 | `PayNotifyController.parsePayload` | ✅ **关键发现**（`:155-156`）：`root.has("resource") && root.get("resource").has("out_trade_no") ? resource : root` —— **明文 JSON 与密文信封双形态兼容**。这正是方案丁的技术地基 |
| 支付领域服务 | `manzhan-domain/.../PayService.java` | ✅ **五道防线完整**：①验签 ②`biz:lock:order:pay-notify:{transactionId}` 分布式锁 ③`uk_payment_transaction_id` 幂等 ④金额校验 ⑤单事务（order→PAID + `payment_record` + 逐张出票 + 库存转已售）。支持**关单后补支付**（BR-PAY-005，以支付为准） |
| 出票 | `PayService.issueTickets` | ✅ 逐张生成 `ticket`（唯一 `ticket_no`、HMAC 二维码、`status=UNUSED`），实名取不到即抛 40214 **整单回滚**（不降级出票，符合「一票一证」） |
| 配置绑定 | `manzhan-domain/.../config/WxProperties.java` | `@Component` + `@ConfigurationProperties(prefix="manzhan.wx")`，字段：`provider`(默认 `stub`) / `appId` / `appSecret` / **`mchId`**。类注释明确「本类只保留占位字段，当前不参与校验」 |
| 切换开关 | `manzhan-api-c/.../application.yml:53-56` | `manzhan.wx.provider: stub`（主配置，**所有未覆盖的profile 继承此值**） |
| profile 覆盖 | `application-prod.yml:63-65` | 🟢 `provider: real` —— **生产已预设 real**，这是重要的安全底座 |
| ⚠️ 缺口 1 | `application-local/dev/remote.yml` | **均无 `wx:` 段** → 全部继承主配置的 `stub` |
| ⚠️ 缺口 2 | `application-admin/*.yml` | 管理端**完全没有 `manzhan.wx` 段**（主配置也无）。`AdminApplication` 的 `@ComponentScan` 扫 `com.manzhan.domain` → **`WxPayProviderStub` 会在管理端也注册**（`matchIfMissing=true`）。当前管理端未注入 `WxPayProvider`（grep 零命中）故无害，但一旦实现 `refund-retry` 任务就会踩到 |

### 2.2 前端支付能力

| 组件 | 状态（实测） |
|---|---|
| 环境开关 | `config/env.js:108` `useMock = true`（**总开关**）；`:117` `mockScene = 'ok'`；`getEnvVersion()` 走 `wx.getAccountInfoSync().miniProgram.envVersion`，取值 `develop/trial/release`，**无法伪造**（`:68-82`） |
| 支付服务 | `services/pay.js`：`pay(orderId, openid)`（API-C-018）→ mock 或 `POST /orders/{id}/pay`；`payStatus(orderId)`（API-C-113）→ mock 或 `GET /orders/{id}/pay-status`；`notify()` **恒 reject**（`:39-41`，防误用微信回调） |
| mock 适配器 | `services/mock/index.js`（166 行）：`resolve(name, scene, params)`，4 场景 `ok/empty/error/loading`；12 个 fixtures 文件 + 3 个内联组（`file`/`cms`）；深拷贝防污染 |
| 支付 fixture | `services/mock/fixtures/order.js:166-191`：`pay` 返回**6 参数 + payAmount**，`payStatus` 返回 `{orderId,status:'PAID',payTime}` |
| T06 页面 | ❌ **`pages/{cart,realname,pay}` 目录不存在**；`app.json` 仅注册 5 页（`index`/`signup`/`user`/`auth/login` + 临时 `dev/board`） |
| 交易域 services | ✅ **14 个全部就绪**：`cart.js`（addItem/list/updateItem/removeItem）、`order.js`（createOrder/list/summary/detail/cancel/coupons/redeem）、`pay.js`、`realname.js`（list/add/remove）、`ticket.js`（list/summary/detail）、`refund.js`（apply/list/detail）—— 全部 `if (env.useMock) return mock.resolve(...)` 形态 |
| 架构红线 | ①URL 字面量**只准在 `services/`** ②页面禁止 `require('utils/request')`、禁止 `wx.request`、禁止 `wx.showToast`（评审 R7，`MINIAPP-ARCHITECTURE-REVIEW.md:361`） |

### 2.3 演示闭环的隐藏依赖（实测发现，**均未被登记在现有文档**）

| # | 依赖 | 风险 | 说明 |
|---|---|---|---|
| **D1** | 🔴 **实名绑定存 Redis，TTL 48 小时** | `OrderRealnameBindingStore`（`manzhan-domain/.../order/service/OrderRealnameBindingStore.java`）用 `c:order:realnames:{orderId}` 暂存「票种×序号→实名ID」，下单写（`OrderCreateService.java:274`）、回调读（`PayService.java:339`）。类注释自述：**Redis 数据丢失 → 该订单无法出票**（回调返回 FAIL → 重推仍失败 → 人工介入） | 演示前必须确认 Redis 可用；且**下单到支付不得超过 48h**（演示场景自然满足） |
| **D2** | 🔴 **C 端无业务种子数据** | `V2__init_seed.sql` 的12 条 INSERT **全部是admin 域**（`admin_user` / `admin_role` / `admin_menu` / `admin_role_menu` / `admin_user_role`），`event` / `ticket_type` / `event_session` **零种子数据** | 演示前必须手工造数（活动 ON_SALE + 场次 + 票种 ON_SALE + 库存），否则「首页→详情→下单」第一步就断 |
| **D3** | 🟡 **`@Scheduled` 有效方法 = 0** | 3 处命中全是 Javadoc；但 `@EnableScheduling` 已就位（`manzhan-api-c/.../SchedulingConfig.java:17`）+ 开关 `manzhan.job.enabled=false`（`application-shared.yml:60-63`）。`BUSINESS-RULES.md:1095` 定义 13 个任务，`order-timeout-close`（BR-PAY-007，1 分钟）为 #1 | 演示态订单**永不过期**（`expire_time` 只在 `prepay` 里被**校验**、靠 `order-timeout-close` **主动改状态**）。演示可接受（见 §6.4） |
| **D4** | 🟡 **`/pay-status`（API-C-113）后端未实现** | 契约有（`API-CONTRACT-MINIAPP.md:3927`，P1），`PayService.statusOf()` 已实现，**但无 Controller 暴露**（grep `pay-status` 零命中） | 支付结果页的「回调丢失兜底」当前无支撑；演示闭环若要展示轮询兜底，需补 Controller |
| **D5** | 🟡 **管理端会注册 `WxPayProviderStub`** | `@ComponentScan` 扫 `com.manzhan.domain` + `matchIfMissing=true` → 管理端也拿到桩。`admin` 的4 个 yml 均无 `wx:` 段 | 当前无害（管理端零注入）；实现 `refund-retry` 任务时**必须先确认**注入的是哪个 Provider |

### 2.4 两条硬约束的性质判定

| 约束 | 阻断什么 | **不**阻断什么 | 性质 |
|---|---|---|---|
| **主体是个人** | 🟢 **官方明文**：JSAPI 权限申请要求「小程序APPID...要求申请主体一致」→ 企业/个体户商户号与小微商户路径**全部封死** | 开发、联调、演示、页面闭环、**出票逻辑验证** | **支付通道约束**，独立存在 |
| **无《营业性演出许可证》** | 🟡 **官方口径**：「小程序涉及从事经营性演出票务活动平台...建议补充选择生活服务-营业性演出票务类目，小程序提交类目资质主体需与小程序注册主体一致」→ **票务类目可能无法过审** | 同上（与支付通道**无关、独立存在**） | **类目准入约束**，比商户号更硬 |

> 🔴 **重要判定**：这两条约束**都不阻断本方案的任何一个技术动作**。它们只阻断「真实上线收款」与「正式发布过审」。因此本方案的全部内容**零资质依赖**。

---

## 3. 方案对比（4 个候选）

### 3.1 总览对比表

| 维度 | **方案甲** 后端 Stub 承接模拟支付 | **方案乙** 前端 mock + 后端真实回调 | **方案丙** 后端加`sandbox` profile | **方案丁** 后端 `demo` 档位 ★推荐 |
|---|---|---|---|---|
| **核心做法** | 让 `WxPayProviderStub.jsapiPrepay` 返回**结构完整**的 prepay 参数，前端照常调 `wx.requestPayment`（**会失败**），改由人工/脚本打 `/api/pay/notify` | 前端 `mock.resolve` 造出参数字段，支付动作**完全不发后端请求**，「成功」由前端本地状态机推进；回调仍打后端 | 新增 `provider=sandbox`，真跑 APIv3 签名/验签，用**假商户号 + 自签证书** |新增 `provider=demo`（第三档），**复用 stub 的宽松验签 + 新增一个「模拟支付确认」端点**，该端点内部**直接调用 `PayService.handleNotify`** 并伪造 `PayNotifyPayload` |
| **改动面** | 后端：改 `WxPayProviderStub`（**污染生产桩语义**）<br>前端：改 `services/pay.js` | 后端：**0**<br>前端：改 `services/pay.js` + 支付结果页 | 后端：新增 `WxPayProviderSandbox`（**4 方法全部真实实现签名/验签**）+ 加依赖 `wechatpay-java` + 证书体系 | 后端：新增 `WxPayProviderDemo`（薄壳）+ 新增 1 个 Controller（≈80 行）<br>前端：改 `services/pay.js`（≈15 行） |
| **保真度** | 🟡 中（出票链路真、支付动作假） | 🔴 低（**状态机在浏览器里跑**，与后端无关） | 🟢 高（协议层最接近真实） | 🟢 **高**（出票链路全真，**仅支付网关一步为模拟**） |
| **对「保留后端能力」的贡献** | 🟡 中（把桩做成半个真实现，增加将来切真实的改写量） | 🔴 **负**（后端支付路径完全未被验证，真实上线时是「第一次跑」） | 🟢 最高（把真实实现的签名/验签提前跑通） | 🟢 高（**真实支付的唯一调用方 `PayService.prepay/handleNotify` 被完整执行**） |
| **未来切真实的成本** | 🟡 中（须回滚 stub 的改动） | 🔴 高（`pay.js` 演示分支须整体重写，真实链路从未联调） | 🟢 低（只改配置 + 换证书） | 🟢 **低**（1 行配置 + `env.js` 1 个常量；契约与页面零改动） |
| **能否真机演示** | ❌ 否（`wx.requestPayment` 必然 fail） | ✅ 是（但**没有真实出票**） | ❌ 否（假商户号同样过不了微信网关） | ✅ **是**（跳过 `requestPayment` 直调后端，出票真实落库） |
| **主要风险** | 微信 API 行为误判（以为能过） | 演示与真实的差距最大，最容易「演示通过、上线炸」 | 需引入 SDK + 自签证书，**投入产出比低**（资质一到就有真环境可测） | 需新增 1 个端点（**须严格 profile 门禁**） |

### 3.2 方案甲的关键难点：必须在设计中明说

> **问题**：「如何在不接真微信的情况下让 `wx.requestPayment` 成功？」

**答案：做不到。** 🟢 **这是 F1，必须在设计中明说，不能含糊过去。**

理由：`wx.requestPayment` 是微信小程序宿主提供的**原生支付弹窗 API**，其参数 `package = "prepay_id=xxx"` 中的 `prepay_id` 由微信支付网关在「统一下单」时签发，并与 `appId` + `timeStamp` + `nonceStr` + `paySign`（RSA 签名）**四者绑定**。宿主会用这组参数向微信支付网关发起真实扣款请求，网关校验签名与 `prepay_id` 有效性。假参数必然被拒：
- 开发者工具：可选择「模拟支付成功」，但这是**工具层的行为**，真机（`develop` 预览 / `trial` 体验版）**无效**
- 真机：`requestPayment:fail`，错误码形如 `requestPayment:fail invalid prepay id`

🟡 **唯一例外**：微信支付确实提供**支付沙箱**环境（`api.mch.weixin.qq.com/sandboxnew`），但它仍要求**真实商户号 + 有效签名**，只是不真实扣款。本项目**没有商户号**（F1 前提），故沙箱也用不了 → **这正是团队提到的「方案丙」在本题下的真实价值与真实边界**。

⛔ **结论：任何以「让 `wx.requestPayment` 成功」为目标的设计都是错的。正确做法是绕过它。**

### 3.3 方案甲/乙/丙的关键取舍补充

- **方案乙的致命处**：`useMock = true` 时**整个交易域不发任何网络请求**（`services/*.js` 每个方法首行都是 `if (env.useMock) return mock.resolve(...)`）。出票、`payment_record` 落库、库存转已售、实名绑定写入**全都不发生**。这违背用户「不是假 mock 按钮，而是走通真实的订单状态机与出票逻辑」的明确诉求 → **否决**。
- **方案丙的价值与边界**：🟢 官方确实提供支付沙箱，但它解决的是「不真实扣款」，**不解决「无商户号」**。本项目约束是主体不一致导致**申请不到商户号**，故沙箱路径**在本约束下不成立**。若将来拿到商户号，方案丙的「真签名验签」价值会重新显现——建议**届时**再考虑，本轮不投入。
- **方案甲的次生问题**：若把 `WxPayProviderStub` 改成「返回结构完整的 prepay 参数」，就**污染了桩的语义**（桩的定位是「让前端有东西可传」，不是「让支付成功」），且 `verifyNotify恒 true` 已经是桩特有的宽松行为，再叠加一层会让人误以为「桩能跑通支付」→ **对未来切真实产生认知污染**。

### 3.4 推荐：方案丁的完整技术路径

**新增两处后端改动（都不碰 `WxPayProviderReal`、不碰 `PayService`、不碰 `PayNotifyController`）：**

#### 改动 1：新增 `WxPayProviderDemo`（`manzhan-domain/.../integration/wx/WxPayProviderDemo.java`）

- 定位：`@ConditionalOnProperty(prefix="manzhan.wx", name="provider", havingValue="demo")`
- `verifyNotify`：**恒 true**（同 stub，且**必须在类注释里写明「演示档位禁止上生产」**）
- `jsapiPrepay`：返回 `prepay_id="demo_prepay_"` + MD5，并**在 `WxPrepay` 上打一个可识别标记**（见下方「方案丁的数据标记」）
- `queryOrder`：同 stub返回 `SUCCESS`（供`order-pay-query` 任务演示）
- `refund`：返回 `PROCESSING`（同 stub）
- **关键设计**：`demo` 与 `stub` **分成两个类**而非「一个类加开关」。理由：①`matchIfMissing` 语义相反 —— `stub` 是缺省兜底（`true`），`demo` 必须**显式开启**（`false`，即不配就不生效）；②二者的 `verifyNotify` 宽松程度将来可能分化；③**代码评审时 grep `demo` 就能列出全部演示面**。

#### 改动 2：新增「模拟支付确认」端点（建议放`manzhan-api-c/.../controller/`）

- 路径：`POST /api/pay/demo-confirm`（**新增契约条目 API-C-019D**）
- 鉴权：**要求 JWT**（与 `/api/pay/notify` 相反 —— 后者免鉴权是靠平台证书验签担保的，演示端点没有任何真实性凭据，**必须靠登录态+订单归属校验**）
- 逻辑（**必须是薄壳，不复制出票逻辑**）：

  ```
  1. 从 JWT 取 userId，校验订单归属（复用 orderQueryService.requireOwned）
  2. 校验订单状态 == PENDING_PAY 且未过expire_time
  3. 用订单真实金额构造 PayNotifyPayload：
       outTradeNo    = order.orderNo
       transactionId = "demo_txn_" + md5(orderNo)   // 稳定，便于幂等重放
       tradeState    = "SUCCESS"
       totalAmount   = order.payAmount// ★ 必须取DB 值，绝不接受前端传参
       payerOpenid   = 当前用户 openid
  4. 调 payService.handleNotify(headers={}, body=null, payload)
  5. 返回 R<PayStatusView>
  ```

- ⛔ **铁律一**：`totalAmount` **必须从 DB 读**，⛔ 严禁接受前端传入的金额。否则「1 元钱买十张票」的最后一道闸（`PayService` 防线 4）就被演示端点自己拆掉了。
- ⛔ **铁律二**：`headers = {}`、`body = null`（桩/演示档位不验签，无意义）。`body=null` 时 `writePaymentRecord` 会跳过 `callback_content` 写入，符合「非真实回调」语义。
- ⛔ **铁律三**：`transactionId` 必须**稳定派生**（`md5(orderNo)`），这样重复点击「模拟支付」会命中 `uk_payment_transaction_id` 幂等，**不会重复出票** —— 这正是要向用户演示的「幂等双保险」。

**这套设计让演示真正跑通的东西**（对照用户诉求「走通真实的订单状态机与出票逻辑」）：

| 环节 | 演示中是否真实 |
|---|---|
| 登录（`wx.login` → `code2Session`，桩派生稳定 openid） | ✅ 真实（`WxAuthProviderStub`） |
| 实名新增与脱敏 | ✅ 真实 |
| 购物车增删改 | ✅ 真实 |
| 创建订单（幂等键、库存 Redis 预扣、限购、`realnameIds` 数量校验） | ✅ 真实（`OrderCreateService` 全部校验） |
| 实名绑定写入 Redis | ✅ 真实（**D1 依赖**） |
| `PayService.prepay` 全部门禁（状态/超时/金额/缓存/锁） | ✅ 真实 |
| **回调五道防线**（验签/锁/幂等/金额/单事务） | ✅ 真实（`handleNotify` 完整执行） |
| **出票**（逐张 `ticket`、唯一票号、HMAC 二维码、实名绑定） | ✅ 真实 |
| **库存转已售** | ✅ 真实 |
| 支付网关的签名与真实扣款 | ❌ **唯一为模拟的一步** |

**⇒ 结论：全链路只有「向微信支付网关下单+扣款」这一步是模拟的，出票/状态机/幂等/金额校验全部是生产同一条代码。这正是「演示闭环但不是假 mock 按钮」的技术含义。**

#### 方案丁的前端改动（仅 `services/pay.js`，≈15 行）

```
// services/pay.js新增（设计稿，轮次后续实施）
function demoConfirm(orderId) {
  if (env.useMock) return mock.resolve('order.payStatus', env.mockScene, { orderId })
  return request.post('/pay/demo-confirm', { orderId: orderId })
}
```

**对架构红线的影响评估（结论：零违反）**：

| 红线 | 是否违反 | 说明 |
|---|---|---|
| URL 字面量只准在 `services/` | ✅ **不违反** | `/pay/demo-confirm` 写在 `services/pay.js` 内 |
| 页面禁止 `require('utils/request')` | ✅ **不违反** | 页面只调 `services/pay.js` |
| 页面禁止 `wx.request` | ✅ **不违反** | 走 `services` |
| 页面禁止 `wx.showToast` | ✅ **不违反** | 提示由页面统一出口处理 |
| `services/pay.js` 内 `if (env.useMock)` 分支形态 | ✅ **不违反** | 与该文件既有 3 个方法完全同构 |
| 演示代码是否进包 | ⚠️ **需门禁** | 见 §4.3 |

**「跳过 `wx.requestPayment`」放在哪一层？** —— 放在**页面层**，而非 `services/pay.js` 内部。理由：①`services/` 的契约是「返回后端给的参数」，让service 内部对参数是真假做分支会**污染契约语义**；②「演示态不调起支付弹窗」是**UI 决策**，不是接口语义；③`pay.js` 的 `notify()` 已有「恒 reject 防误用」的先例，说明该文件接受「防御性分支」。

⛔ 因此**必须约束**：演示分支的判断条件只能读 `config/env.js` 的一个导出常量，**⛔ 严禁在页面里出现 `provider === 'demo'` 这类后端配置字面量**（前端不应知道后端档位名）。建议 `env.js` 新增导出 `simulatePay`（由 `envVersion === 'develop' && !isRelease` 等本地条件派生），页面只读 `env.simulatePay`。

---

## 4. 演示环境与真实环境的隔离设计

### 4.1 profile 分法：新增 `demo` profile，**而不是**复用 `local` + 开关

| 方案 | 评价 |
|---|---|
| ❌ 复用 `local` + 一个 `manzhan.wx.provider=demo` 开关 | `local` 是**开发者日常联调**环境。把演示态塞进去，会让「本地跑起来」和「演示跑起来」两件事配置不同，**每次演示前都要改配置、演完再改回**——这是最容易出错的操作方式。且 `local` 的 `application-local.yml` **被 `.gitignore` 忽略**（`:6-8`注释说明），演示配置放这里**无法入库、无法团队共享** |
| ✅ **新增 `demo` profile** |①配置**入库**（`application-demo.yml` 不含明文凭据，故不必 gitignore）→ 团队/客户演示任何人 clone 即可跑；②与 `local`（开发）、`remote`（测试）、`prod`（生产）**语义并列**；③前端 `envVersion` 已有 `develop/trial/release` 三档可对应 |

**`application-demo.yml` 的内容边界**（设计稿）：

| 配置项 | demo 取值 | 说明 |
|---|---|---|
| `manzhan.wx.provider` | `demo` | **唯一开关** |
| `manzhan.job.enabled` | `false` | 演示态**不跑定时任务**（见 §6.4） |
| `spring.datasource` | 指向**独立演示库**（`manzhan_ticket_demo`） | ⛔ 防污染真实数据，见 §4.4 |
| `jwt.c.secret` | `${DEMO_JWT_SECRET}` | 纪律：**只写占位符，不写真值**（铁律） |

### 4.2 前后端档位对照与「开关一致性」

| 层 | 开关 | 值 | 谁来保证一致 |
|---|---|---|---|
| 后端 | `manzhan.wx.provider` | `stub`(默认/缺省) / `demo` / `real` | — |
| 后端 | `SPRING_PROFILES_ACTIVE` | `local` / `demo` / `dev` / `remote` / `prod` | — |
| 前端 | `config/env.js#useMock` | `true` / `false` | 人工（纪律） |
| 前端 | `config/env.js#envVersion` | `develop` / `trial` / `release` | **微信宿主注入，无法伪造**（`env.js:68-82`） |
| 前端 | `config/env.js#simulatePay`（**建议新增**） | `true` / `false` | 由 `envVersion` + `useMock` 派生 |

⛔ **`useMock` 与 `provider` 的组合矩阵必须被约束**，否则会出现荒谬状态：

| `useMock` | `provider` | 语义 | 允许？ |
|---|---|---|---|
| `true` | `stub` | 纯前端 mock，后端不参与 | ✅ 现状默认（页面开发态） |
| `true` | `demo` | 🔴 **前端出参是假的，后端也跑模拟确认** —— 会造成「后端出票了但前端拿着假参数」 | ⛔ **禁止** |
| `false` | `stub` | 🟡 后端桩模式：真实出票 + 桩 prepay_id，`wx.requestPayment` 会 fail | 🟡 可用（联调态，本项目实际主用） |
| `false` | `demo` | ✅ **演示态**（推荐）：真实出票 + 跳过 `requestPayment` | ✅ **本次目标** |
| `false` | `real` | ✅ 生产真实支付 | ✅ 资质到位后 |

⇒ **「`useMock=true` + `provider=demo`」必须在代码评审清单里列为禁止组合**。这是本隔离设计中最容易踩的一个坑。

### 4.3 🔴 防止演示代码误入生产（后端侧的「三道闸」）

前端已有天然保护：`envVersion` 由**微信宿主注入**（`develop`/`trial`/`release`），业务代码无法伪造，且 `release` 下 `useMock` 必须为 `false`（`env.js:106` 注释已声明该纪律）。**后端没有任何等价保护**——`manzhan.wx.provider` 就是一个可以随便改成 `demo` 的字符串。三道闸设计：

#### 闸 1：profile 强绑定 —— `provider: demo` 只在 `demo` profile 生效

- `application-demo.yml` 写 `manzhan.wx.provider: demo`
- 其余 profile（`local`/`dev`/`remote`/`prod`）**一律不出现 `demo` 字样**
- 🟢 **效果**：`manzhan.wx.provider` 这个配置项在**非 demo profile 下等于只读**——运营/运维无法在 prod 上误开演示（要误开必须同时改 `SPRING_PROFILES_ACTIVE`，那是明确的越权动作，会留痕）

#### 闸 2：`WxPayProviderDemo` 加 profile 二次校验（**建议实现**）

`@ConditionalOnProperty` 只能挡「没配」，挡不住「配错了 profile」。在 Bean 里注入 `${spring.profiles.active}`，构造时断言：

```
若 active profile 不含 "demo" → 启动即失败（fail-fast）
```

⛔ 理由：这是一个**资金安全相关**的组件。宁可起不来，也不要「以为在演示、其实在生产跑宽松验签」。

#### 闸 3：`/api/pay/demo-confirm` 加 profile 双重门禁

- `@Profile("demo")` **或** 控制器内显式 `@ConditionalOnProperty(havingValue="demo")`
- 🟢 效果：该端点在**任何非 demo profile 下都不存在**（404），不依赖「前端不调用」这种约定

⚠️ **必须诚实说明的一个残余风险** 🟡：以上三闸能防「配置层误开」，但**防不住**「有人主动用 `SPRING_PROFILES_ACTIVE=demo` 部署一个对外服务」。若要更强保证，需在 Nginx 层按环境变量路由到不同后端实例（演示域名 → demo 实例），这是**部署层**的事，本设计范围外。→ 列入 §7 UNCLEAR U4请用户决策是否需要。

### 4.4 演示态数据与真实数据的隔离

**结论：必须用独立数据库，这是不可协商的一条。**

理由（不是洁癖，是硬风险）：

| 风险 | 后果 |
|---|---|
| 演示会**真实扣库存**（`stockService.sell` 改 `sold_stock`） | 若与真实库同库，**演示售出会吃掉真实活动的库存** |
| 演示会**真实出票**（写 `ticket` 表） | 真实库出现大量假票，核销现场扫到演示票 |
| 演示会**真实写 `payment_record`**（`pay_type=WXPAY`） | 财务对账出现无法解释的「微信支付」流水，**且`BR-PAY-011` 规定 C 端是唯一写入方**，不会被自动清理 |
| 演示会**真实写 `refund_apply`** | 退款流程被演示数据污染 |

⇒ 隔离手段（按成本从低到高）：

1. **必须做**：演示 profile 指向独立库 `manzhan_ticket_demo`（`CREATE DATABASE ... ` 一次成本）
2. **强烈建议**：Redis 演示库用不同 `database` 索引或不同实例（`c:order:realnames:*` 的 key 天然带 `c:` 前缀但**无环境维度**，同Redis 实例会**跨环境串号** —— 这是 D1 的隐藏放大器）
3. **可选**：演示数据的**可识别标记**（见下）

### 4.5 演示态数据的可识别标记（方案丁的增强项）

⛔ **不建议**在 `order` / `ticket` 表加「是否演示」字段。理由：①需**新增 Flyway 迁移**（`V12+`），触及「严禁改动 V1~V11」纪律的边界；②每个查询都要带这个条件，**漏一处就污染**；③真实上线后这批演示数据要清理，又引入新风险。

**推荐做法：利用已有的 `transaction_id` 前缀做「无侵入标记」。**

- 桩的交易号前缀是 `stub_txn_`（`WxPayProviderStub.java:46`），演示档位用 `demo_txn_`
- `payment_record.transaction_id` 因此天然携带来源信息：`SELECT ... WHERE transaction_id LIKE 'demo_txn_%'` 即可一键筛出全部演示流水
- ⛔ 但**`ticket` 表不带该前缀**（出票时不写 `transaction_id`）。若需要按票追溯，⛔ 当前**做不到**——这是一个**已知的、本轮不解决**的缺口（记入 §7 U7）

**「订单号前缀」方案的评估**：给演示订单用特殊 `order_no` 前缀，思路同上，但同样无法传播到 `ticket`。**结论一致：不做DB 改动，用 `transaction_id` 前缀 + 独立库双保险。**

---

## 5. 前端需补的页面：可演示的最小页面集

### 5.1 三档划分

| 档 | 页面 | PRD 优先级 | 依赖 API-C | mock 度 | 演示必要性 |
|---|---|---|---|---|---|
| **A档·闭环必需**（5 页） | `pages/realname/index` | P0 | 028/029/030 | 🟢 完全可 mock | 🔴 **不可省**：`OrderCreateService.resolveRealnames` 无实名即抛 40214，**没有实名页就下不了单** |
| | `pages/pay/result` | P0 | 018 +113 | 🟢 可 mock | 🔴 **不可省**：闭环的「落点」，且是 `payStatus` 兜底的唯一展示处 |
| | `pages/ticket/list` | P0 | 020/021 | 🟢 完全可 mock | 🔴 **不可省**：出票的**唯一验证面**（票真生成了吗、票号对吗） |
| | `pages/ticket/detail` | P0 | 022（含 `qr_token`） | 🟢 完全可 mock | 🔴 **不可省**：二维码核销码的展示，闭环的终点 |
| | `pages/event/detail` | P0 | 004/005/006等 | 🟢 完全可 mock | 🔴 **不可省**：`pages/index` 的卡片点进去就是它，**没有它连购物车/下单的入口都没有** |
| **B 档·闭环增强**（3 页） | `pages/cart/index` | **P1** | 010/011/012 | 🟢 完全可 mock | 🟡 **可省**（可先用「立即购买」直达下单），但**建议做**——它是PRD 里唯一标了「接口 P0 / 页面 P1」的反例页 |
| | `pages/order/list` | P0 | 014/015 | 🟢 完全可 mock | 🟡 可省（可从支付结果页直达票券）。⚠️ 页面标 P0但闭环不依赖，**建议随B 档做** |
| | `pages/order/detail` | P0 | 016/017 | 🟢 完全可 mock | 🟡 可省。**但它是退票申请的入口**（`refund.apply(orderId)` 需要 orderId，通常从订单详情发起）→ 决定 B 档顺序 |
| **C 档·后置**（10 页） | `pages/pass/list`、`coupon/list`、`redeem/index`、`transfer/index`、`signup/records` 等 | P1 | — | 🟢 | ⛔ 不影响支付闭环 |
| **T09 阻塞** | `cms` 相关 | — | 114/115/116 | — | 🔴 `pages/user/index` 已依赖（客服/协议），**唯一真阻塞是后端 `/api/cms/**` 未实现** |

**A 档 5 页**即「可演示的最小闭环」：`index`(已有) → `event/detail` → `realname/index` → 下单（服务已就绪） → `pay/result` → `ticket/list` → `ticket/detail`。

### 5.2 依赖顺序与并行度

```
   [已有] pages/index
        │
        ▼
   ┌─ A组（串行，有真实数据依赖）────────────────────────┐
   │pages/event/detail ──加购/立即购买──▶ 下单 API-C-013│
   │        │需 eventId/ticketTypeId/sessionId        │
   │        │                                        │
   │pages/realname/index ──新增实名──▶ 028/029        │
   │        │  （下单携带 realnameIds，长度须= quantity）│
   │        │                                        │
   │        └──▶ 创建订单 ──▶ orderId                  │
   │                │                                │
   │                ▼                                │
   │pages/pay/result ◀── 018 pay / demo-confirm──────┘
   │        │
   │        ▼
   │pages/ticket/list ──▶ pages/ticket/detail         │
   └────────────────────────────────────────────────┘

   ┌─ B 组（可与 A 组完全并行）───────────────────────┐
   │pages/cart/index   （依赖 cart 服务，与订单无耦合）│
   │pages/order/list ──▶ pages/order/detail          │
   │        │                                        │
   │        └──▶ refund.apply（退票申请 BR-REF-001） │
   └────────────────────────────────────────────────┘
```

**并行度结论**：

| 并行组 | 页面 | 可并行理由 |
|---|---|---|
| **A 组内部** | `realname/index` ∥ `event/detail` | 两者数据源独立（`/realname` vs `/events/{id}/ticket-types`），**无依赖关系**，只是「下单」这一个动作同时需要两者 |
| **B 组 vs A 组** | 全部 B 组 | `cart`、`order/list`、`order/detail`、`refund` 均无「已支付订单」的前置依赖（`order/list` 空态也有意义） |
| **B 组内部** | `order/list` → `order/detail` **有**依赖（详情需 `orderId`，通常从列表跳）；`cart/index` 独立 |

**⚠️ 关键路径**：`pages/event/detail`（卡住整个入口）→ `pages/realname/index`（卡住下单）→ `pages/pay/result`（卡住闭环）→ `pages/ticket/list` + `detail`（卡住出票验证）。**4 页串行，建议按此顺序排期。**

**各页「脱离后端能否 mock 演示」评估**（回答「可 mock 度」）：

- 🟢 **完全可 mock**：`realname/index`、`cart/index`、`order/list`、`order/detail`、`ticket/list`、`ticket/detail`、`pay/result` —— 全部有 fixtures（`fixtures/realname.js` / `cart.js` / `order.js` / `ticket.js` 已存在）
- 🟡 **`event/detail` 需后端配合**：mock 态可演示 UI，但要让「加购/立即购买」产生**真实订单**，必须 `useMock=false` + 后端有种子数据（D2）。**这是 mock 态与演示态的分界线**
- ⛔ **A 档的 mock 态演示**只能验证「UI 流程」，**不能**验证「出票逻辑」。用户诉求明确要后者⇒ **A 档必须在 `useMock=false` + `provider=demo` 下做真机演示**

---

## 6. 保留后端支付能力的具体做法

### 6.1 `WxPayProviderReal` 的 4 处 `throw`：**本轮不补**，但补「配置自检」

**为什么不补**（三条硬理由）：

| 理由 | 说明 |
|---|---|
| **无法验证** | 补完后**没有任何途径测试**——没有商户号、证书、APIv3Key，代码写完只能靠 `mvn compile` 证明它能编译，**逻辑正确性零保证**。这类「写了但从未运行」的 200 行支付代码，上线时是**负债不是资产**（比 4 处 `throw` 更危险，因为它看起来是完成的） |
| **沙箱也测不了** | 🟢 微信支付沙箱需真实商户号（见§3.3），本项目约束下**用不了** → 即便补了也仍是「未运行代码」 |
| **官方SDK 版本会变** | 需引入 `wechatpay-java`，其 API 随版本变动。当前锁定版本写完，资质到位时该版本可能已不适用 → 届时需重写而非修补 |

**那么切real 前还需做什么？**（明确的移交清单）：

| # | 事项 | 现状 | 切 real 前必须完成 |
|---|---|---|---|
| 1 | 引入 `com.github.wechatpay-apiv3:wechatpay-java` | ❌ 无 | ✅ 加依赖，**并在有商户号后立刻用沙箱验证** |
| 2 | 实现 `jsapiPrepay` | 🔴 `throw` | ✅ `POST /v3/pay/transactions/jsapi` + 商户私钥 RSA 签名 + APIv3Key 生成 `paySign` |
| 3 | 实现 `verifyNotify` | 🔴 `throw` | ✅ **本项是资金安全边界**：`Wechatpay-Signature`（HMAC-SHA256，密钥 APIv3Key）+ 平台证书公钥解密 AES-256-GCM。⛔ 绝不可返回 `true` |
| 4 | 实现 `queryOrder` | 🔴 `throw` | ✅ `GET /v3/pay/transactions/out-trade-no/{no}` |
| 5 | 实现 `refund` | 🔴 `throw` | ✅ `POST /v3/refund/domestic/refunds`，`out_refund_no` = `refund_apply.refund_no` |
| 6 | 扩展 `WxProperties` | 🟡 **已有** `mchId`/`appId`/`appSecret` | ➕ 补 `privateKey`(或 `privateKeyPath`)/ `apiV3Key` / `platformCert`(或 `serialNo`) |
| 7 | 完善 `missingConfig()` | 🟡 存在，**只查 `mchId`**（`:100-102`），注释已写「私钥/APIv3Key/平台证书尚无配置项，接入时在此追加检查」 | ✅ 补齐 6 项检查，并**在 `provider=real` 时启动即校验**（fail-fast） |
| 8 | `application-{demo,prod}.yml` 配置 | 🟡 `prod.yml:63-65` 已有 `provider: real` | ➕ 补 6 项 `${ENV_VAR}` 占位符 |
| 9 | **`PayNotifyController` 密文分支实测** | 🟡 代码已写「解密后放回 body」的兼容逻辑，但 `verifyNotify` 未实现 → **该分支从未被真实报文验证过** | ✅ 资质到位后用**真实回调报文**回归一次 |
| 10 | 部署配置：`JSAPI` 支付权限 + 主体一致性 | ❌ | ✅ 商务/运营动作，非代码 |

**⇒ 切真实的代码改动量：1 行配置 + `WxPayProviderReal` 的 4 个方法 + `WxProperties` 3 个字段 + yml 6 个占位符。`PayService` / `PayNotifyController` / `services/pay.js` / 契约 / 页面 ——全部零改动。**

**本轮唯一建议补的东西**：`missingConfig()` 的**自检调用点**（在 `provider=real` 时启动即校验配置完整性，缺项则启动失败）。理由：它**现在就能写、现在就能测**（配一个假 real + 空配置，断言启动失败），且能把「切 real 后忘记配密钥」这类事故从「运行时才炸」提前到「启动就炸」。**这是零资质依赖的。**

### 6.2 yml 里的 mchId / 证书配置：现在就加占位，**但只加「非敏感」项**

**项目铁律：敏感配置严禁入库**（`application-prod.yml:5`「只准出现 `${ENV_VAR}` 占位符，不准出现明文密码」）。因此占位必须分两类：

| 类别 | 例子 | 占位写法 | 现在能加吗 |
|---|---|---|---|
| 🟢 **非敏感标识** | `mchId`（商户号，公开标识）、`apiV3SerialNo`（平台证书序列号，公开） | `mch-id: ${WX_MCH_ID}` | ✅ **能加**。它们虽是「占位符」但非密文；且**加进 `demo`/`prod` yml 可让配置结构显式化** |
| 🔴 **敏感机密** | `apiV3Key`（32 字节密钥）、`privateKey`（商户私钥全文）、`platformCert`（平台证书） | `api-v3-key: ${WX_API_V3_KEY}`（**只写占位符，值由环境变量注入**） | 🟡 **能加占位符，但 `demo` profile 绝不配值**（本地无真实密钥） |

⛔ **铁律**：`application-demo.yml` 里**只能出现占位符，且不得给敏感项设置默认值**。反例（⛔ 绝对禁止）：

```yaml
#⛔ 错误示范：默认值即泄露，且会被误当成可用配置
api-v3-key: ${WX_API_V3_KEY:changeme_default_key_32bytes}
```

✅ **正确示范**：`demo` profile 用 `provider: demo`，**根本不读**这些配置项（`WxPayProviderDemo` 不需要密钥）⇒ **敏感配置在 demo 环境下完全不出现在内存里**，这是隔离设计的一个额外收益。

⚠️ 另注：私钥**建议不配进 yml**（多行 PEM 在 yml 里转义易错、且会被 Spring 的属性上报机制记录）→ 🛡️ **推荐 `private-key-path: ${WX_PRIVATE_KEY_PATH}` 指向容器内挂载的文件**，`WxPayProviderReal` 用 `Files.readString` 读。这是更安全的选择。

### 6.3 支付相关定时任务（BR-PAY-007 超时关单）：演示闭环里**不必须**，但**建议本轮就补**

**先答问题：没有它，演示时订单永不过期，可接受吗？—— 可接受，但有一个例外。**

**为什么可接受**：
- `PayService.prepay` **主动校验** `order.getExpireTime().isBefore(now)` → 抛 40217（`PayService.java:167-169`）。即**下单后放置过久再支付，前端会收到「订单已过期」**，状态机**不会错乱**
- 演示时用户通常在下单后几分钟内完成支付，不会碰到超时
- 演示态`manzhan.job.enabled=false`（设计稿），本就**不该**跑定时任务

**⚠️ 唯一的例外（这是本项不能简单说「不必须」的原因）**：

`PayNotifyController` 与 `PayService` 的 Javadoc **多处引用**「由定时任务 `order-timeout-close` 关单」（如 `PayService` 类注释、`BR-PAY-005` 关单后补支付）。`BUSINESS-RULES.md:1095` 定义 13 个任务，`order-timeout-close` 排第 1。**「关单后补支付」这条分支（`PayService.java:296-298`）在演示中永远走不到**，因为没有任务去关单 ⇒ 演示时**看不到「订单已关闭」状态**，也就无法演示 PRD 要求的「超时未付展示『订单已关闭』」（T06-06 验收标准之一）。

**⇒ 建议：把 `order-timeout-close` 作为本轮后端的唯一任务落地**，理由与投入产出：

| 维度 | 评估 |
|---|---|
| 投入 | **小**：`@EnableScheduling` 已就位 + `manzhan.job.enabled` 开关已就位（都实测确认）⇒ **只需写 1 个方法**（扫 `PENDING_PAY` 超时 → 关单 + 释放库存 + `biz:lock:job:order-timeout-close` 锁） |
| 是否隐藏依赖 | 🟡 **半是**。它不是「支付闭环能跑」的依赖（`prepay` 有主动校验兜底），但是「**能演示订单超时态**」的依赖 |
| 是否演示态启用 | 🟡 **建议不启用**（`demo` profile `job.enabled=false`），而是在**`local` profile** 手动置 `true` 做「超时演示」 |
| 风险 | 🟢 低。⚠️ 但⚠️ **`stock-reconcile`（任务 #7）等其余 12 个任务本轮仍不实现** ⇒ `order-timeout-close` 释放的库存**不会**被 `stock-reconcile` 对账（可接受，释放库存本身是 `StockService` 内的原子操作） |

⚠️ **必须说明的局限**：`order-timeout-close` 会**真的把订单置为CLOSED、真的释放库存**。在演示库上这没问题；但若与真实库同库，会**真实吃掉库存**⇒ **再次印证 §4.4「独立演示库」是必需的**。

### 6.4 任务清单该不该本轮补？（对team-lead 问题的直接回答）

**答：`order-timeout-close` 建议本轮补（投入小、补全超时态演示）；其余 12 个任务本轮不补（与支付闭环无关）。**

排序依据（按「是否阻断演示闭环」）：

| 任务 | 阻断演示闭环？ | 本轮建议 |
|---|---|---|
| #1 `order-timeout-close` | 🟡 否（`prepay` 有兜底校验）但**阻断「订单已关闭」态的演示** | ✅ **补** |
| #2 `order-pay-query` | 🟡 否；但**阻断「回调丢失兜底」的演示**（且 `WxPayProviderStub.queryOrder` 恒返回 `SUCCESS` ⇒ 本地会**立即补出票**，正好可演示「回调没来，查单补票」） | 🟡 **可选**，若补则与 #1 同批 |
| #3~#13 | ⛔ 否 | ⛔ 不补 |
| 🛡️ **新增安全闸** | — | 🔴 **强烈建议**：给`@ConditionalOnProperty(provider="real")` 加上「**若在非 demo/非 prod profile 下启用则告警**」 |

---

## 7. 两条约束的解耦与解除路径

### 7.1 主体是个人 → 企业/个体户

| 阶段 | 动作 | 代码影响 |
|---|---|---|
| 现状 | 小程序主体 =个人 | — |
| 解除动作 | ① 取得营业执照 ② 小程序主体升级为企业/个体工商户 ③ 申请 JSAPI 支付权限（🟢 官方：小程序支付与JSAPI 共用一个权限） ④ 主体一致性校验通过 | — |
| **代码影响** | | ✅ **零改动**。理想答案成立：`WxPayProvider` 已是接口抽象，`PayService` 只依赖接口，`PayNotifyController` 已按 APIv3 格式实现（🟢 字段与官方回调**完全对应**），`API-C-018` 返回的就是标准 `wx.requestPayment` 参数。**只改 `provider: real` + 补4 个方法** |

⚠️ **主体升级的连带项**（🟡 易漏）：小程序主体变更会**变更 AppID 吗**？🟢 官方：主体变更（个人 → 企业）通常**保留原 AppID**，但⚠️ **需实线确认**，因为 `WxProperties.appId` 与商户号绑定相关。这是 §7 的一个 UNCLEAR 项。

### 7.2 没有演出许可证

**性质判定（必须分清，这是本节的核心）**：

| 类别 | 内容 |
|---|---|
| ✅ **现在就能做完的（零资质依赖）** | ① 后端交易域全部业务逻辑（下单/支付/出票/退票/核销）② 前端 18 个页面 ③ `WxPayProviderReal` 4 个方法实现（写完待用）④ 13 个定时任务 ⑤ 管理端 ⑥ 演示闭环 ⑦ 协议 `MchId` 占位与配置骨架 |
| ⛔ **必须等资质的** | ① 小程序**类目审核过审**（生活服务-营业性演出票务，需许可证）② **真实收款**（商户号 + 主体一致性）③ 正式发布 |
| 🟡 **属地裁量、需咨询的** | 漫展是否被认定为「营业性演出」——🟡 官方文档只给类目建议，未给漫展定性；由**属地文旅部门**裁量 |

**⇒ 关键结论：这条约束是「上线门槛」而非「开发门槛」。本方案全部内容都在「现在就能做完」这一侧，因此**不被它阻塞**。**

⚠️ **必须同时提示的风险**（🔴，已在此前评估文档登记，此处重申因其严重性）：🔴 第三方来源（非官方，**不构成法律意见**）有真实处罚案例——某公司未办《营业性演出许可证》通过小程序销售电音节门票 25 张、收款 2200 元，被认定违反《营业性演出管理条例》第六条、依第四十三条**罚款 9000 元**并责令退票下架。⇒ **本项目的「模拟支付」在合规上有一个易被误用的空间：若有人用演示态真实售票收款，就落入与上例相同的情形。** 详见 §7.4 的处置建议。

### 7.3 「个人主体也能上线的合规路径」评估

用户设想：改成非票务类目以规避许可证。**结论：技术上可行，业务上会让产品变形，不推荐。**

| 维度 | 评估 |
|---|---|
| 官方口径 | 🟡 官方建议选「生活服务-营业性演出票务」类目，且「小程序提交类目资质主体需与小程序注册主体一致，如小程序主体无相关资质，建议用资质主体申请小程序」 |
| 可行性 | 🟢 **推断**：改类目（如「工具-报名」或「活动-赛事」）**技术上能过审**，因为类目审核只看**提交的资质材料**是否匹配所选类目 |
| 🔴 **致命问题1：类目与实际经营不符** | 类目是**承诺**。选了「工具」类目却售卖演出门票，属**类目与实际业务不一致**，一旦被举报或被平台巡查发现，**后果比「资质不齐」更严重**（可能被下架、封禁） |
| 🔴 **致命问题 2：产品变形** | 票务的核心是「**一票一证 + 现场核销 + 实名**」。若被迫弱化或去除票务属性来适配类目，PRD 的 ME-005（扫码核销）、ME-008（实名）、一票一证约束**全部要改** ⇒ **这不是「换个类目」，是「重做产品」** |
| 🔴 **致命问题 3：治标不治本** | 即使类目过了，**许可证的行政要求并未消失**。属地文旅部门若查，仍适用《营业性演出管理条例》。规避的是「平台审核」，不是「法律责任」 |
| ✅ **正解** | ① 主体升级为企业/个体户（打通商户号）② 办理《营业性演出许可证》③ 类目选「生活服务-营业性演出票务」并提交许可证 ⇒ **三者齐全即完全合规，无任何代码改动** |
| 🟡 **若急需试点** | **保留票务类目与产品形态不变**，用「**免费测试/内部调试**」名义做**不收款**的演示（详见 §7.4） |

### 7.4 演示态的合规处置建议（🔴 必读，建议转给用户）

本方案让「演示支付」成为可能，带来一个**新的合规面**。建议明确以下纪律并写入演示须知：

| 纪律 | 理由 |
|---|---|
| **D-1：演示态不得产生任何真实收款** | 无商户号 ⇒技术上也无法真实收款（不是「不配置」，是**没有 mchId 就调不通网关**）。⇒ **演示态天然不可能收款**，这是本方案的一个安全特性 |
| **D-2：演示库必须独立**（§4.4） | 防演示订单/票券/流水混入真实数据 |
| **D-3：演示环境不得对外暴露** | 若演示态被当作真实售票渠道对外使用 ⇒落入 §7.2 的执法风险场景。⇒ 部署层应限制访问（内网/白名单） |
| **D-4：演示页须标注「演示数据，不构成真实交易凭证」** | 生成的 `ticket` 有**真实 QR 码**（HMAC 签名可用核销）⇒ 若流入真实核销环节即为「假票核销」事故。⇒ **建议 `demo` profile 下 `qr_token` 注入不同的签名盐**（`QrTokenService` 加一个 `demo` 盐值分支），使演示票码在真实核销端**验签必失败** |
| **D-5：不得用演示态代收真实票款** | 违反 §7.3 的正解，且无合规路径 |

**D-4 是本设计识别出的最高价值的合规加固项**，且成本低（1 处盐值分支）。它把「假票」变成「**技术上不可能被核销的**票」。

---

## 8. 零资质依赖的落地顺序

> ✅ **全部步骤都不依赖商户号、许可证、类目审核**。每步都有可独立验收的产出。

### 阶段一：隔离地基（**最高优先级 —— 它决定后续所有步骤是否安全**）

| # | 步骤 | 产出 | 验收方式 | 依赖 |
|---|---|---|---|---|
| **1** | 建独立演示库 `manzhan_ticket_demo` + `application-demo.yml` | 1 个 SQL + 1 个 yml | `SPRING_PROFILES_ACTIVE=demo` 启动 api-c，`/actuator/health` UP 且连的是 demo 库 | 无 |
| **2** | 演示库**造业务种子数据**（D2） | 1 个 V12 迁移或 1 份 SQL 脚本 | `SELECT COUNT(*) FROM event WHERE status='ON_SALE'` ≥ 1；票种/场次/库存齐备 | 步骤 1 |
| **3** | 新增 `WxPayProviderDemo`（`havingValue="demo"`，**不加 `matchIfMissing`**）+ **profile fail-fast 断言**（§4.3 闸 2） | 1 个 Java 类 | ① `provider=demo` 启动成功；② `provider=demo` + `active=prod` 启动**失败** | 无 |
| **4** | 新增 `POST /api/pay/demo-confirm`（薄壳，**profile 双重门禁** §4.3 闸 3）+ 契约条目 API-C-019D | 1 个 Controller + 契约文档条目 | ① `demo` profile 下调用成功并出票；② `local` profile 下该路径**404** | 步骤 3 |
| **5** | ⚠️ **`demo` profile 下 `manzhan.wx.provider` 显式置 `demo`；其余 4 个 profile 复核无 `demo` 字样** | 5 个 yml 的复核 | `grep -rn "provider: demo" manzhan-*/src/main/resources/` 命中数 = 1 | 步骤 1 |

**阶段一的自我验收（一条命令级验收）**：
```
SPRING_PROFILES_ACTIVE=demo 起服务 →
① wx-login 拿 token →② realname 新增实名 →③ 加购 →④ 下单
→⑤ POST /pay/demo-confirm →⑥ SELECT * FROM ticket WHERE order_id=? 应有 N 行且带qr_token
→⑦ SELECT * FROM payment_record 应有 1 行且 transaction_id LIKE 'demo_txn_%'
→⑧ 重复调 ⑤ →⑥ 票数**不变**（幂等生效）
```
**这条验收通过 = 演示闭环的后端地基完成。** 前端页面全部就绪前就能演示（用 Postman/curl）。

### 阶段二：前端页面（A 档 5 页 → B 档 3 页）

| # | 步骤 | 产出 | 验收方式 | 并行度 |
|---|---|---|---|---|
| **6** | `config/env.js` 新增 `simulatePay` 导出（派生自 `envVersion`） | env.js 改动 | `develop` 下 `true`、`release` 下 `false`（**不可被手改伪造**） | — |
| **7** | `services/pay.js` 新增 `demoConfirm()`（≈15 行） | pay.js 改动 | `useMock=false && simulatePay` 时打 `/pay/demo-confirm`；`grep` 确认**新增 URL 字面量只在 services 内** | — |
| **8** | `pages/realname/index`（A档，**优先**） | 4 件套 | 只渲染 `*_mask`；空态；新增本地校验 | ∥9 |
| **9** | `pages/event/detail`（A档，**最优先**） | 4 件套 | 票种按钮开售/库存双校验；加购 + 立即购买 | ∥8 |
| **10** | `pages/pay/result`（A档） | 4 件套 | 成功→票券；失败/取消→订单详情仍待支付；`payStatus` 轮询兜底 | 需 8/9 |
| **11** | `pages/ticket/list` + `pages/ticket/detail`（A档） | 4×2 件套 | 六态 Tab + 角标 + 空态「票券空空捏」；详情出二维码 | 需 10 |
| **12** | **★ 首次端到端演示**（`develop` + `useMock=false` + `provider=demo`） | — | 真机走通：首页→详情→实名→下单→模拟支付→出票→票券→二维码 | 需 6~11 |
| **13** | `pages/cart/index`、`order/list`、`order/detail`（B档） | 4×3 件套 | 各自验收标准见 T06-04 / T07-01 | ∥8~11（**但 `order/detail` 需 `order/list` 先有 `orderId`**） |
| **14** | 退票申请入口（`refund.apply`）挂在 `pages/order/detail` | — | 提交后仅 INSERT（BR-REF-001：不支持自助退票）；⛔ 不做「原路退回」按钮 | 需 13 |

### 阶段三：补齐后端零依赖项

| # | 步骤 | 产出 | 验收方式 | 优先级 |
|---|---|---|---|---|
| **15** | ⚠️ **补 `API-C-113` `/orders/{id}/pay-status` Controller**（D4：`PayService.statusOf` 已实现，只差暴露） | 1 个方法（3 行） | 支付后调该接口返回 `PAID` | 🔴 高（`pay/result` 的兜底轮询需要它） |
| **16** | `order-timeout-close` 定时任务（§6.4） | 1 个方法 + `manzhan.job.enabled` 开关 | `local` profile 置 `job.enabled=true`，下单后等超时 → 订单 `CLOSED` 且库存释放 | 🟡 中 |
| **17** | `WxPayProviderReal` 的 `missingConfig()` 补齐 6 项检查 + **`provider=real` 时启动 fail-fast**（§6.1 移交清单 #7） | 1 个方法 | `provider=real` + 缺配置 → 启动失败并打印缺项名 | 🟡 中（零资质依赖的**防呆**） |
| **18** | `WxProperties` 补3 个非敏感/占位字段（`apiV3SerialNo` / `api-v3-key` 占位 / `private-key-path` 占位） | 字段声明 | ⛔ demo/local yml **不配值**；`grep` 确认无明文密钥入库 | 🟢 中 |
| **19** | `demo` profile 下 `qr_token` 使用独立盐值（§7.4 D-4） | `QrTokenService` 1 处分支 | 演示票码在**核销端验签必失败** | 🔴 高（合规加固） |
| **20** | 补C 端业务种子数据迁移（若步骤 2 采用 V12） | V12 | `flyway_schema_history` 有V12 记录；`clean-disabled: true` 仍生效 | 🟡 中 |

### 阶段四：真实支付就绪（**⛔ 本轮不做，仅登记**）

| # | 步骤 | 触发条件 |
|---|---|---|
| 21 | 取得营业执照 → 小程序主体升级 → 申请 JSAPI 权限 | 商务 |
| 22 | 取得《营业性演出许可证》→ 提交「生活服务-营业性演出票务」类目 | 运营/法务 |
| 23 | 补 `WxPayProviderReal` 4 方法 → 微信沙箱联调 → 切 `provider: real` | 步骤 21 完成 |
| 24 | 前端 `env.js` 关闭 `simulatePay`（若已加） | 步骤 23 完成 |

### 8.1 全局风险与前置依赖汇总

| 依赖 | 谁依赖它 | 不满足的后果 | 建议 |
|---|---|---|---|
| **Redis 可用**（D1） | 出票、分布式锁、预支付缓存 | 🔴 **无法出票**，回调返回 FAIL | **演示前必须验证**（`redis-cli ping`） |
| **演示库独立**（§4.4） | 阶段一全部 | 🔴 污染真实库存/流水 | 阶段一步骤 1 |
| **C 端业务种子数据**（D2） | A 档页面全部 | 🔴 首页无数据 | 阶段一步骤 2 |
| `/pay-status`（D4） | `pay/result` 兜底 | 🟡 轮询 404 | 阶段三步骤 15 |
| `wx2c887a8af0ef0996`（AppID已回填） | `wx.login` | 🟡 开发工具可预览，但真机体验版受 `envVersion` 限制 | 已就绪（`project.config.json:6`） |

---

## 9. UNCLEAR 清单

| # | 事项 | 为何重要 | 暂定处理 | 待谁确认 |
|---|---|---|---|---|
| **U1** | 🔴 **`demo` 档位是否会被要求/允许提交小程序审核** | 若演示代码（`demo-confirm` 端点）随包提交，可能被审核员发现「存在绕过支付的模拟支付接口」⇒ **可能直接导致类目审核更严** | 本设计已把它限制在 `demo` profile（**不进包**）。但⛔ **若 `trial` 体验版需要演示能力，则会进包** ⇒ 见 U2 | 运营 + 法务 |
| **U2** | 🔴 **「演示」要在哪个环境演示？** |①`develop`（开发者工具/预览）：AppID 是**正式的**`wx2c887a8af0ef0996`，工具可预览，但**体验版与正式版行为不同**；②`trial`（体验版）：**必须把 `provider=demo` 部署到测试环境** ⇒ 会进包、需 HTTPS 域名、需过审（触发 U1） | 🟡 **建议 `develop` 环境 + 本机后端**（零风险）。若必须用 `trial` 演示，则 U1 变成 🔴 高危，**建议届时再讨论** | **用户**（须拍板） |
| **U3** | 🟡 小程序主体从个人升级为企业后，**AppID 是否保留** | 影响 `WxProperties.appId` 与商户号绑定的重新配置量 | 🟢 推断：主体变更通常保留 AppID；🟢 官方：改主体后需重新做「小程序支付」绑定 | 微信官方文档/服务商核实 |
| **U4** | 🟡 演示环境**是否需要部署层访问控制**（Nginx 限流/内网/白名单） | §4.3 残余风险：三闸防「配置误开」，防不住「主动用 demo profile 部署对外服务」 | 本设计范围外 | **用户**（须拍板是否需要） |
| **U5** | 🟡 `order-timeout-close` 释放库存后，`stock-reconcile`（任务 #7）本轮不实现 | Redis 库存与 DB `sold_stock` 是否可能漂移 | 🟡 释放库存是 `StockService` 内的原子操作，漂移风险低；⛔ 但需在实施后验证一次 | 实施时确认 |
| **U6** | 🟡 管理端会注册 `WxPayProviderStub`（D5，`matchIfMissing=true`） | 一旦实现 `refund-retry`（任务 #8，管理端），注入的是桩 ⇒ 退款永远返回 `PROCESSING` | 本轮不碰；⛔ 实现 `refund-retry` 前**必须**先给 admin yml 加 `wx.provider` 显式值 | 实施 `refund-retry` 时 |
| **U7** | 🟡 `ticket` 表**不携带** `transaction_id`，无法按来源筛选演示票 | 演示票流入真实核销的风险（§7.4 D-4） | 🟢 缓解：`qr_token` 独立盐（阶段三步骤 19）使演示票**技术上不可核销**；⛔ 不为此新增迁移 | 🟡 接受现状（记入遗留项） |
| **U8** | 🟡 `PayNotifyController` 的**密文信封分支从未被真实报文验证** | 切 real 后该分支是唯一出口，未经真实报文验证 | 🟢 `provider=real` 时 fail-fast（阶段三步骤 17）可保证不带着未验证代码上线；真实报文回归须在步骤 23 | 步骤 23 |
| **U9** | 🟢（复核确认，非UNCLEAR）`WxPayProviderStub.matchIfMissing = true` | 决定「演示/桩」的缺省行为 | 🔴 **已实测确认为 `true`**。这是**生产方向的危险默认值**，但 `prod.yml` 已预设 `real` 补偿 | 已解决 |
| **U10** | 🟡 口径修正：P0 接口为**31条**（契约摘要表），契约条目**总计 43 条** | 对账文档须避免「43 条 P0」的混用 | 🟢 **已实测**（`grep -cE "^\| API-C-[0-9]+ \|.*P0"` = 31；`#### API-C-` 标题 = 43） | 已解决（须同步修正 `services/pay.js:6` 的注释口径） |
| **U11** | 🟡 口径修正：`WxPayProviderReal` 的 `throw` 实为**4 处**（团队口径「5 处」） | 影响「切真实前还需做什么」的清单条数 | 🟢 **已实测**：`grep -c "throw new UnsupportedOperationException"` = **4**（`:63` / `:76` / `:82` / `:88`）。`UnsupportedOperationException` 字符串共 **5** 次命中，第 5 次在 `:15` 的 **Javadoc** `{@link}`，非真实 throw；另`missingConfig()`（`:96-105`）只**返回**配置项名不抛异常 | 已解决 |

---

## 附录 A：本文引用的仓内相对路径

| 路径 | 引用位置 |
|---|---|
| `docs/WECHAT-PAY-OPTIONS-ASSESSMENT.md` | §1 结论依据 |
| `docs/MINIAPP-PROGRESS-STATUS.md` | §2 前端现状 |
| `docs/MINIAPP-IMPLEMENTATION-PLAN.md` | §5 T06/T07 计划 |
| `docs/MINIAPP-ARCHITECTURE-REVIEW.md` | §2.2 架构红线（R7） |
| `docs/BUSINESS-RULES.md` | §2.3 BR-PAY-007/008、§7 许可证 |
| `docs/API-CONTRACT-MINIAPP.md` | §2.1 API-C 编号与口径 |
| `docs/ARCHITECTURE.md` | §2.3 定时任务归属 |
| `manzhan-domain/src/main/java/com/manzhan/domain/integration/wx/WxPayProvider.java` | §2.1 接口 |
| `manzhan-domain/src/main/java/com/manzhan/domain/integration/wx/WxPayProviderStub.java` | §2.1 桩 |
| `manzhan-domain/src/main/java/com/manzhan/domain/integration/wx/WxPayProviderReal.java` | §2.1 真实实现占位 |
| `manzhan-domain/src/main/java/com/manzhan/domain/config/WxProperties.java` | §2.1 配置绑定 |
| `manzhan-domain/src/main/java/com/manzhan/domain/order/service/PayService.java` | §2.1 五道防线 |
| `manzhan-domain/src/main/java/com/manzhan/domain/order/service/OrderRealnameBindingStore.java` | §2.3 D1 |
| `manzhan-domain/src/main/java/com/manzhan/domain/order/service/OrderCreateService.java` | §5 下单校验 |
| `manzhan-api-c/src/main/java/com/manzhan/api/miniapp/controller/PayNotifyController.java` | §2.1 回调 |
| `manzhan-api-c/src/main/java/com/manzhan/api/miniapp/config/SchedulingConfig.java` | §2.3 D3 |
| `manzhan-api-c/src/main/java/com/manzhan/api/miniapp/config/SecurityConfig.java` | §2.1 白名单 |
| `manzhan-api-c/src/main/resources/application.yml` | §2.1 开关 |
| `manzhan-api-c/src/main/resources/application-prod.yml` | §2.1 prod 预设 real |
| `manzhan-common/src/main/resources/application-shared.yml` | §2.3 D3 任务开关 |
| `manzhan-common/src/main/resources/db/migration/V2__init_seed.sql` | §2.3 D2 种子数据 |
| `manzhan-miniapp/config/env.js` | §2.2 环境开关 |
| `manzhan-miniapp/services/pay.js` | §2.2 支付服务 |
| `manzhan-miniapp/services/mock/index.js` | §2.2 mock 适配器 |
| `manzhan-miniapp/services/mock/fixtures/order.js` | §2.2 支付 fixture |
| `manzhan-miniapp/project.config.json` | §8 AppID |

## 附录 B：关键实测命令（可复现）

```bash
# ①桩的 matchIfMissing
grep -n "ConditionalOnProperty" -A 2 manzhan-domain/src/main/java/com/manzhan/domain/integration/wx/WxPayProviderStub.java

# ② WxPayProviderReal 的 throw 处数（实测 4）
grep -c "UnsupportedOperationException" manzhan-domain/src/main/java/com/manzhan/domain/integration/wx/WxPayProviderReal.java

# ③ /pay-status 是否实现（实测 0 命中）
grep -rn "pay-status" --include=*.java . | grep -v target

# ④ @Scheduled 有效方法（实测 3 处全为 Javadoc）
grep -rn "@Scheduled" --include=*.java . | grep -v target

# ⑤ mchId 字段是否存在（实测存在于 WxProperties，不在 yml）
grep -n "mchId" manzhan-domain/src/main/java/com/manzhan/domain/config/WxProperties.java

# ⑥ P0 接口数（实测 31；契约条目总计 43）
grep -cE "^\| API-C-[0-9]+ \|.*P0" docs/API-CONTRACT-MINIAPP.md
grep -cE "^#### API-C-" docs/API-CONTRACT-MINIAPP.md

# ⑦ C 端业务种子数据（实测 0）
grep -icE "insert into .*event" manzhan-common/src/main/resources/db/migration/V2__init_seed.sql
```
