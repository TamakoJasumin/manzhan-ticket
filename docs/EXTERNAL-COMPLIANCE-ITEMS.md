# 外部依赖与资质材料清单（需要你 / 运营 / 产品 / 后端提供）

> **一句话现状（2026-10-12 v1.1 复核）**：小程序前端 19 页全部交付、C 端接口 64 端点在役
> （P0 43/43 + P1/P2 16 条），**C 端 CMS 已解除**；仍卡外部材料的是**支付商户号、订阅消息模板 ID、
> 体验/正式域名**三类——这些材料**全部不在代码里**，只能由你 / 运营 / 产品从微信平台提供。
> 本文是一份**可逐项勾销的登记表**：每项写清「是什么 / 为什么需要 / 现状证据 / 你要做什么 / 验收标准」。
>
> **快照日期**：2026-10-12（v1.1 复核；v1.0 建立于 2026-10-08）
> **现状权威口径**：见同目录 [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md)（唯一活文档）。
> 本文只登记「要你提供什么」，不重复批次进度数字的推导过程。

---

## 1. 速查表（一屏看完）

| # | 材料 | 归属 | 状态 | 卡住什么 | 解除后能干什么 |
|---|---|---|---|---|---|
| **A** | **微信 AppID 归属确认** | 用户 / 运营 | 🟢 值已回填**且已 commit**（`91d5937` 起在库）；**归属待确认** | 不卡开发；卡提审与发布 | 小程序可正常提审发布；`wx.login` 真机联调 |
| **B** | **微信支付商户号 mchId + APIv3 密钥 + 证书** | 用户 / 财务 / 运营 | 🔴 **完全缺失**（代码为「显式失败」骨架，SDK 依赖 0） | `wx.requestPayment` 支付起调 | 微信支付真实下单、出票闭环跑通 |
| **C** | **订阅消息模板 ID**（每类消息一个） | 产品 | 🟡 **代码侧已接线**（授权入口 + API-C-119）；**缺模板 ID + `signup-notify` 任务** | 订阅消息真正推送 | 报名审核结果 / 支付成功 / 退款进度能推送到微信 |
| **D** | **C 端 CMS 接口**（`/api/cms/**`、`/api/dict`） | ~~后端~~ | ✅ **已解除**（api-c `CmsController` + `DictController` 均已实现） | — | 「我的」页客服入口、用户协议/隐私政策可展示 |
| **E** | **体验版/正式版域名** + 服务器域名白名单 | 运维 / 后端 | ★TODO（占位值，2026-10-12 复核仍在） | 体验版 / 正式版发版 | 体验版真机可用、正式版可发布 |

> 🟡 = 可并行推进，不挡主线　🔴 = 硬阻塞对应批次　★ = 部署阶段执行
> **注意 B 与 D 不同**：**D 是后端的活**（管理端已有CMS 配置能力，只是C 端读不到），
> 你不需要提供任何材料；**B、C、E 才需要你去要东西**。

---

## 2. 逐项详述

### A. 微信 AppID（已有值，但两件事要你拍板）

**是什么**
小程序在微信侧的唯一身份。当前值为 **`wx2c887a8af0ef0996`**。

**为什么需要**
所有微信能力（`wx.login`、支付、订阅消息、提审）都挂在这个 AppID 上。

**项目现状（证据）**
- `manzhan-miniapp/project.config.json:6` = `"appid": "wx2c887a8af0ef0996"`
- ✅ **该改动已 commit**（2026-10-12 复核：工作区干净，`91d5937` 起在库）。
- ⚠️ **归属待确认**：**无法从代码判断这是不是团队自己的正式账号**（还是他人测试号）。
  代码里没有任何能证明归属的注释或标记。

**你要做什么**
1. 确认 `wx2c887a8af0ef0996` **是否是你/团队的正式小程序账号**；
   若不是（是他人测试号），需换成自己的正式账号并回填。
2. 顺带确认它**是否已绑定微信商户号** —— 这是下面 B 项的前置。

**验收标准**
- [ ] 明确回答「`wx2c887a8af0ef0996` 是我方正式账号」
- [x] `git status --short project.config.json` 输出为空（已提交）✅ 2026-10-12 复核
- [ ] 明确回答「是否已绑定商户号」（是 → 勾销 B 的前半部分）

> ⚠️ 若该 AppID 是他人账号，**提审会被拒**，且代码里的 AppID 需连带回填。

---

### B. 微信支付商户号（mchId）+ APIv3 密钥 + 证书 🔴

**是什么**
- **商户号 mchId**（形如 `1600000000`）：微信支付的主体身份；
- **APIv3 密钥**：服务端调用支付接口的签名密钥；
- **API 证书**（`apiclient_key.pem` / `apiclient_cert.pem`）：退款等敏感操作需要；
- 二者与 AppID 是**双向绑定**关系，缺一不可。

**为什么需要**
微信支付是 **AppID ↔ 商户号双向绑定**机制：只有 AppID 没有商户号，
`wx.requestPayment` **无法发起**，真实支付与出票闭环整条链路都跑不通。

**项目现状（证据）**
- **代码框架已备但是「显式失败」骨架**（2026-10-12 复核）：
  `manzhan-domain/src/main/java/com/manzhan/domain/integration/wx/WxPayProviderReal.java`
  4 个方法抛 `WxPayNotImplementedException`（刻意保留，非假装成功）；构造期 **6 项配置 fail-fast 自检** + 私钥 PEM 读取已跑通。
- **切换开关在** `manzhan-api-c/src/main/resources/application.yml` = `provider: ${MANZHAN_WX_PROVIDER:stub}`
  （⚠️ 默认值仍为 `stub`——不安全默认值待改 fail-fast，见 `PROJECT-COMPLETENESS-AUDIT-2026-10-12.md` §P0-2）。
- yml 中 **mchId / APIv3 密钥 / 证书配置项 0 命中**（`grep` 校验为0）；pom **支付 SDK 依赖 0**。
- ✅ **但回调已完整实现**：`manzhan-api-c/.../controller/PayNotifyController.java`
  （幂等 + 验签 + 金额校验 + 批量出票）。
- ⚠️ **另需公网可达**：微信服务器要能回调 `/api/pay/notify`，
  **本地 `127.0.0.1` 不行**，必须域名 + HTTPS（与 E 项联动）。

**你要做什么**
1. 到微信支付商户平台申请/确认商户号（需营业执照、法人信息）。
2. 在商户平台把商户号与 AppID `wx2c887a8af0ef0996` **绑定**。
3. 生成 APIv3 密钥与 API 证书，安全地交给后端配置（**不要提交进 git**）。
4. 把 `/api/pay/notify` 部署到**公网 HTTPS 域名**并确保微信能回调。

**验收标准**
- [ ] 商户号已开通，且已与 AppID 绑定
- [ ] APIv3 密钥与证书已交付后端（**未入 git**）
- [ ] 后端 `application.yml` 中 `provider` 切到 `real`（不再是 `stub`）
- [ ] `WxPayProviderReal.java` 的桩方法全部实现，`grep UnsupportedOperationException` → 0
- [ ] `/api/pay/notify` 公网可访问，微信回调能收到
- [ ] 真机可完成一次「下单 → 支付 → 回调 → 出票」全链路

> 关联契约：`API-C-018`（发起支付）、`API-C-019`（微信回调，**C 端禁调**）。

---

### C. 订阅消息模板 ID 🔴

**是什么**
形如 `BEwX0BO-Txxxxxxxxxxxxxxxx` 的字符串，在微信公众平台「订阅消息」里选模板后取得。
**每类消息一个模板 ID**。

**为什么需要**
微信规定订阅消息必须**用户主动点击触发**授权（`wx.requestSubscribeMessage`），
且推送需要平台侧的模板 ID 作为目标。

**项目现状（证据，2026-10-12 复核）**
- ✅ 契约 `API-C-119 POST /api/subscribe/template` **已实现**（`63d48f8`，16 条 P1/P2 之一）。
- ✅ **小程序授权入口已接线**：`services/subscribe.js` + `pages/signup/index.js` 调 `wx.requestSubscribeMessage`（实测有命中）。
- 项目规划用到的场景：
  - **报名审核结果**（SIG-003 / SIG-007，业务规则 BR-SIG）← 最需要
  - **支付成功**（可配置）
  - **退款 / 超时关单进度**（可配置）
- ⚠️ **推送实现依赖定时任务 `signup-notify`**（每 5 分钟，`biz:lock:job:signup-notify`）。
  `@Scheduled` 有效方法数 = **4**（`e4210f5`：order-timeout-close / ticket-expire /
  stock-reconcile / refund-retry），但 **`signup-notify` 本身仍未实现**（BUSINESS-RULES §9 剩余 10 个之一）。
- ⚠️ **缺模板 ID 依旧**：授权入口在、模板 ID 不在 ⇒ 运行时维持降级提示。

**你要做什么**
1. 到微信公众平台「订阅消息」为上述场景**各选一个模板**，记录模板 ID 与字段映射。
2. 把模板 ID 交给后端配置。

**验收标准**
- [ ] 报名审核结果模板 ID 已提供（含字段映射表）
- [ ] 支付成功 / 退款进度模板 ID 已提供（或明确不做）
- [x] 小程序端 `wx.requestSubscribeMessage` 已实现（`grep` 有命中）✅ 2026-10-12 复核
- [ ] 后端 `signup-notify` 定时任务已落地且 `@Scheduled` **有效**方法数 > 0

> ⚠️ **重要**：即使现在给了模板 ID，**推送侧仍缺 `signup-notify` 定时任务**（材料到手 ≠ 功能可用）。

---

### D. C 端 CMS 接口 —— ✅ 已解除（2026-10-12）

**原阻塞**：小程序要读站点配置（客服 / 协议 / 字典），管理端已有 CMS 配置能力但 api-c 读不到（「运营后台配好了，小程序读不到」）。

**现状（实测）**：
- ✅ api-c `CmsController` 已实现 `API-C-114 GET /api/cms/config` 与 `API-C-115 GET /api/cms/agreement`（配 `domain.cms` 只读域包 + SecurityConfig 放行）；
- ✅ `DictController`（`@RequestMapping("/api/dict")`）实现 `API-C-116 GET /api/dict/{dictCode}`；
- ✅ 小程序侧 `services/cms.js` 三方法齐备，关闭 mock 后可直连真实后端。

**你要做什么**：**无需提供任何材料**。

---

### E. 体验版 / 正式版域名（★TODO，部署阶段执行）

**是什么**
`trial`（体验版）与 `release`（正式版）环境的后端 HTTPS 域名。

**为什么需要**
微信**强制要求 HTTPS**，且域名须在公众平台「开发管理 → 服务器域名」登记为
**request 合法域名**，否则真机请求直接被拦。

**项目现状（证据）**
- `manzhan-miniapp/config/env.js:41` `TEST_BASE_URL`、`config/env.js:43` `PROD_BASE_URL`
  **仍是占位值**（`example-manzhan.cn`）。
- ✅ 本机开发者工具联调不受影响：`project.config.json:8` `urlCheck` 已置 `false`
  （勾选「不校验合法域名」即可）。

**你要做什么**
1. 准备两个（或共用一个）HTTPS 域名，指向后端服务。
2. 在微信公众平台「开发管理 → 服务器域名」配置 **request 合法域名**（强制 HTTPS）。
3. 替换 `config/env.js` 的 `TEST_BASE_URL` / `PROD_BASE_URL`。
4. 同时保证 `/api/pay/notify` 公网可达（与 B 项联动）。

**验收标准**
- [ ] 两个占位域名已替换为真实 HTTPS 域名
- [ ] 公众平台 request 合法域名已配置
- [ ] 体验版真机可正常拉取数据（非127.0.0.1）
- [ ] ⚠️ **发版前确认** `config/env.js#useMock` 已置 `false`

---

## 3. 勾销清单（可 grep / 逐项打勾）

**A. AppID**
- [ ] 确认 `wx2c887a8af0ef0996` 是我方正式账号（非他人测试号）
- [ ] 确认是否已绑定微信商户号
- [x] `project.config.json` 的 AppID 改动已 commit ✅ 2026-10-12 复核（工作区干净）

**B. 微信支付**
- [ ] 商户号 mchId 已开通
- [ ] 商户号已与 AppID 绑定
- [ ] APIv3 密钥已交付后端（未入 git）
- [ ] API 证书已交付后端（未入 git）
- [ ] 后端 `provider` 由 `stub` 切为 `real`
- [ ] `/api/pay/notify` 公网 HTTPS 可达
- [ ] 真机跑通一次完整支付 + 出票

**C. 订阅消息**
- [ ] 报名审核结果模板 ID + 字段映射已提供
- [ ] 支付成功模板 ID 已提供（或明确不做）
- [ ] 退款/超时关单进度模板 ID 已提供（或明确不做）
- [x] 小程序端授权入口已实现（`services/subscribe.js`）✅ 2026-10-12 复核
- [ ] 后端 `signup-notify` 定时任务已落地

**D. C 端 CMS（后端）—— ✅ 全部完成**
- [x] api-c 新增 `CmsController`，实现 `/cms/config` 与 `/cms/agreement`
- [x] `/api/dict/{dictCode}` 已实现

**E. 域名**
- [ ] `TEST_BASE_URL` 已替换
- [ ] `PROD_BASE_URL` 已替换
- [ ] 公众平台 request 合法域名已配置
- [ ] 发版前 `useMock` 已置 `false`

---

## 4. 建议的提交顺序

结合批次推进（T04~T09 三线并行，见
[`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md) §8.3），
**不必等所有材料都到手才开工**：

### 🟢 代码侧已全部就绪（2026-10-12 复核）

T01~T09 九批次全部交付；C 端接口 64 端点在役；二维码 / 订阅授权入口 / CMS 读取均落地。
剩余代码工作见 [`MINIAPP-LAUNCH-ROADMAP.md`](MINIAPP-LAUNCH-ROADMAP.md)（批次 1 逐域回归 → 批次 3 mock 回收，顺序不可反）。

### 🟡 等外部材料，但材料不影响其余链路

| 事项 | 拿到材料前能做什么 |
|---|---|
| **B 微信支付** | 除「支付起调」外全链路已就绪；材料到位后按 `WxPayProviderReal` 类内 TODO 补四方法 |
| **C 订阅消息** | 授权入口已接线，维持降级；模板 ID 到位 + `signup-notify` 落地后即通 |
| **E 域名** | develop 环境本机联调不受影响；域名只在体验版/正式版发版时需要 |

### 🔴 建议尽早推动（因为是别人的活）

| 事项 | 责任人 | 建议 |
|---|---|---|
| **B 商户号** | 用户 / 财务 | **申请周期最长**（营业执照审核），建议**今天就发起**，别等代码写完才去申请 |
| **类目资质** | 用户 | 《营业性演出许可证》与支付通道无关、独立存在，办理周期不短于商户号（见 `WECHAT-PAY-OPTIONS-ASSESSMENT.md` §3） |

### 关键路径提示

```
A(确认账号) ──→ B(申请商户号，最长周期，建议最先发起)
                │
                ├──→ E(域名) ──→ 体验版发版
                │└──→ B 的支付回调可达性依赖它
                └──→ C(模板ID) ──→ signup-notify 任务落地 ──→ 订阅推送可用

D(CMS) ──→ ✅ 已解除（2026-10-12）
```

**一句话**：**B 的申请周期最长且依赖 A 的确认 → 请优先处理 A、B；C 可并行；D 已解除；E 留到发版前。**

---

## 5. 相关文档

| 文档 | 用途 |
|---|---|
| [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md) | 现状看板（唯一活文档）：批次进度、阻塞项 B1~B8 登记 |
| [`API-CONTRACT-MINIAPP.md`](API-CONTRACT-MINIAPP.md) | 接口契约：§5 P0 接口、§6 P1/P2 清单（C-114/115/116/119） |
| [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md) | 小程序进度看板（含批次交付状态与遗留事项；T01~T09 计划已全部执行完毕） |
| `manzhan-miniapp/README.md`（**另一仓**：`F:/ticket/manzhan-miniapp/README.md`） | 小程序工程说明：behaviors/services 约定、遗留事项 |

> 📌本文只登记「**需要外部提供什么**」。批次进度、阻塞项状态等**动态口径一律以
> [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md) 为准**，本文不重复推导。

---

| 版本 | 日期 | 变更 |
|---|---|---|
| **v1.1** | **2026-10-12** | **逐项实测复核**：D 项 C 端 CMS 改 ✅ 已解除（api-c `CmsController` + `DictController`）；C 项改 🟡（授权入口 + API-C-119 已落地，缺模板 ID + `signup-notify`）；A 项 commit 已勾销（归属确认仍开放）；B 项证据更新（现为「显式失败」骨架 + fail-fast 自检）；§4 重写为现状版；路径订正 `D:/Project` → `F:/ticket` |
| v1.0 | 2026-10-08 | **本文建立** —— 登记 AppID / 支付商户号 / 订阅模板 ID / C 端 CMS / 域名 五类外部依赖材料，含速查表、逐项详述、勾销清单、建议提交顺序 |