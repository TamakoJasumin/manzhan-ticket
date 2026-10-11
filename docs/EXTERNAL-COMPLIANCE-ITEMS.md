# 外部依赖与资质材料清单（需要你 / 运营 / 产品 / 后端提供）

> **一句话现状**：小程序前端已具备完整页面与交互能力（T01~T03 已完工，业务页面 0/18），
> 但**支付、订阅消息、C 端 CMS 配置、体验/正式域名四类能力卡在外部材料上**——
> 这些材料**全部不在代码里**，只能由你 / 运营 / 产品 / 后端从微信平台与后端侧提供。
> 本文是一份**可逐项勾销的登记表**：每项写清「是什么 / 为什么需要 / 现状证据 / 你要做什么 / 验收标准」。
>
> **快照日期**：2026-10-08　**批次进度**：15 / 51（29.4%），业务页面 0 / 18
> **现状权威口径**：见同目录 [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md)（唯一活文档）。
> 本文只登记「要你提供什么」，不重复批次进度数字的推导过程。

---

## 1. 速查表（一屏看完）

| # | 材料 | 归属 | 状态 | 卡住什么 | 解除后能干什么 |
|---|---|---|---|---|---|
| **A** | **微信 AppID 归属确认** + 是否已提交 | 用户 / 运营 |🟡 值已回填，**归属待确认 + 未 commit** | 不卡开发；卡提审与发布 | 小程序可正常提审发布；`wx.login` 真机联调 |
| **B** | **微信支付商户号 mchId + APIv3 密钥 + 证书** | 用户 / 财务 / 运营 | 🔴 **完全缺失**（代码全是桩） | **T06-06** `wx.requestPayment` 支付起调 | 微信支付真实下单、出票闭环跑通 |
| **C** | **订阅消息模板 ID**（每类消息一个） | 产品 | 🔴 **完全缺失** | **T09-05** `wx.requestSubscribeMessage` | 报名审核结果 / 支付成功 / 退款进度能推送到微信 |
| **D** | **C 端 CMS 接口**（`/api/cms/**`） | **后端**（非你） | 🔴 **未实现**（唯一真阻塞） | **T09-04** 联系客服与协议 | 「我的」页客服入口、用户协议/隐私政策可展示 |
| **E** | **体验版/正式版域名** + 服务器域名白名单 | 运维 / 后端 | ★TODO（占位值） | 体验版 / 正式版发版 | 体验版真机可用、正式版可发布 |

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
- 回填时间 **2026-10-08 08:52**，由外部写入。
- ⚠️ **该改动尚未 git commit** —— `git status --short` 显示 ` M project.config.json`。
- ⚠️ **归属待确认**：**无法从代码判断这是不是团队自己的正式账号**（还是他人测试号）。
  代码里没有任何能证明归属的注释或标记。

**你要做什么**
1. 确认 `wx2c887a8af0ef0996` **是否是你/团队的正式小程序账号**；
   若不是（是他人测试号），需换成自己的正式账号并回填。
2. 决定是否提交这次改动（建议提交，但**先做完第1 步确认**）。
3. 顺带确认它**是否已绑定微信商户号** —— 这是下面 B 项的前置。

**验收标准**
- [ ] 明确回答「`wx2c887a8af0ef0996` 是我方正式账号」
- [ ] `git status --short project.config.json` 输出为空（已提交）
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
- **代码框架已备但全是桩**：
  `manzhan-domain/src/main/java/com/manzhan/domain/integration/wx/WxPayProviderReal.java`
  方法体是 `throw new UnsupportedOperationException`（**该文件 5 处命中**）。
- **切换开关在** `manzhan-api-c/src/main/resources/application.yml:56` = `provider: stub`
  （注释原文：「stub 本地桩（默认，资质未到位）/ real 真实实现（资质到位后启用）」）。
- yml 中 **mchId / APIv3 密钥 / 证书配置项 0 命中**（`grep` 校验为0）。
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

**项目现状（证据）**
- 契约 `API-C-119POST /api/subscribe/template`（**P2**，模板 ID 下发与授权记录）—— **未实现**。
- 项目规划用到的场景：
  - **报名审核结果**（SIG-003 / SIG-007，业务规则 BR-SIG）← 最需要
  - **支付成功**（可配置）
  - **退款 / 超时关单进度**（可配置）
- ⚠️ **推送实现依赖定时任务 `signup-notify`**（每 5 分钟，`biz:lock:job:signup-notify`）。
  项目 `@Scheduled` 有效方法数已从 0 → **4**（`e4210f5`：order-timeout-close / ticket-expire /
  stock-reconcile / refund-retry），但 **`signup-notify` 本身仍未实现**（BUSINESS-RULES §9 剩余 10 个之一）。
- ⚠️ 小程序端必须调 `wx.requestSubscribeMessage`，**实测全仓该 API 0 命中**（页面未实现）。

**你要做什么**
1. 到微信公众平台「订阅消息」为上述场景**各选一个模板**，记录模板 ID 与字段映射。
2. 把模板 ID 交给后端配置。

**验收标准**
- [ ] 报名审核结果模板 ID 已提供（含字段映射表）
- [ ] 支付成功 / 退款进度模板 ID 已提供（或明确不做）
- [ ] 小程序端 `wx.requestSubscribeMessage` 已实现（`grep` 有命中）
- [ ] 后端 `signup-notify` 定时任务已落地且 `@Scheduled` **有效**方法数 > 0

> ⚠️ **重要**：即使现在给了模板 ID，**推送代码还得先写**（定时任务 + 页面授权入口都缺）。
> 这是「材料到手 ≠ 功能可用」的典型项，务必知悉。

---

### D. C 端 CMS 接口（**后端的活，你不需要提供材料**）🔴

**是什么**
小程序端要读的站点配置接口，共 3 条，**全在契约 §6（P1，非 P0）**：
- `API-C-114GET /api/cms/config?group=` —— 客服配置 / 关注公众号（ME-014/015）
- `API-C-115GET /api/cms/agreement` —— 用户协议 / 隐私政策（**带版本号**，SYS-004）
- `API-C-116  GET /api/dict/{dictCode}` —— 通用字典

**为什么需要**
「我的」页的**联系客服**与**用户协议/隐私政策**入口需要这些配置。

**项目现状（证据）**
- ✅ **管理端已有**：`manzhan-api-admin/.../controller/CmsController.java`，
  `@RequestMapping("/api/admin/cms")`，**11 个端点**（banners / notices / configs / agreements 齐全）。
- ❌ **但 `manzhan-api-c` 下 0 个 cms 类** → **「运营后台配好了，小程序读不到」**。
- ✅ **小程序侧代码已写好**：`services/cms.js` 三个方法齐备，mock 有内联fixture。
  → **卡的是后端，不是前端。**

**你要做什么**
1. **无需提供材料**。若需要推进，可向后端确认「何时补 api-c 的CmsController」。
2. 若想临时绕过：小程序侧可先在UI 上**隐掉**客服/协议入口（优先级低，不阻塞主线）。

**验收标准**
- [ ] `manzhan-api-c` 新增 `CmsController` 并实现 2 条 GET（`/cms/config`、`/cms/agreement`）
- [ ] `grep -rn "/api/cms" manzhan-api-c` 从 0 变为有命中
- [ ] 关闭 mock 后小程序仍能读到客服与协议配置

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
- [ ] `project.config.json` 的 AppID 改动已 commit（`git status --short` 该文件输出为空）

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

**D. C 端 CMS（后端）**
- [ ] api-c 新增 `CmsController`，实现 `/cms/config` 与 `/cms/agreement`
- [ ] `/api/dict/{dictCode}` 已实现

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

### 🟢 现在就能做，完全不等外部（建议立刻开始）

| 事项 | 说明 |
|---|---|
| **T04 登录页 + 「我的」首页** | 后端 43 个方法级接口已就绪（另有 14 条类级前缀，宽口径 57），mock 可推进 |
| **T04-04 三分组卡与状态角标** | 依赖的 `behaviors/summary-tabs.js` **已于 2026-10-08 补做完成**，前置已解除 |
| **T05 浏览域**（Banner/列表/详情/票种/场次） | 游客白名单已放行，未登录可浏览 |
| **T06 实名管理**、**T08 报名**、**T07 订单+票券** | 均可用 mock 推进 |
| **A 项的 commit 决策** | 顺手提交即可 |

### 🟡 需要你先给材料，但拿到前也能继续 mock 开发

| 事项 | 拿到材料前能做什么 |
|---|---|
| **B 微信支付** | T06 购物车 + 下单可做；**仅「支付起调」这一步等材料** |
| **C 订阅消息** | 报名/订单页面可做；**推送与授权入口等材料**（且推送代码本身还要写） |
| **E 域名** | develop 环境本机联调完全不受影响；域名只在体验版/正式版发版时需要 |

### 🔴 建议尽早推动（因为是别人的活）

| 事项 | 责任人 | 建议 |
|---|---|---|
| **D C 端 CMS** | **后端** | 唯一真阻塞，卡 T09-04。**不阻塞主线**，可最后做；催后端排期即可 |
| **B 商户号** | 用户 / 财务 | **申请周期最长**（营业执照审核），建议**今天就发起**，别等代码写完才去申请 |

### 关键路径提示

```
A(确认账号) ──→ B(申请商户号，最长周期，建议最先发起)
                │
                ├──→ E(域名) ──→ 体验版发版
                │└──→ B 的支付回调可达性依赖它
                └──→ C(模板ID) ──→ 推送代码 ──→ T09-05

D(CMS) ──→ T09-04（可最后做，不挡主线）
```

**一句话**：**B 的申请周期最长且依赖 A 的确认 → 请优先处理 A、B；C 可并行；D 交给后端；E 留到发版前。**

---

## 5. 相关文档

| 文档 | 用途 |
|---|---|
| [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md) | 现状看板（唯一活文档）：批次进度、阻塞项 B1~B8 登记 |
| [`API-CONTRACT-MINIAPP.md`](API-CONTRACT-MINIAPP.md) | 接口契约：§5 P0 接口、§6 P1/P2 清单（C-114/115/116/119） |
| [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md) | 小程序进度看板（含批次交付状态与遗留事项；T01~T09 计划已全部执行完毕） |
| `manzhan-miniapp/README.md`（**另一仓**：`D:/Project/ticket/manzhan-miniapp/README.md`） | 小程序工程说明：behaviors/services 约定、遗留事项 |

> 📌本文只登记「**需要外部提供什么**」。批次进度、阻塞项状态等**动态口径一律以
> [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md) 为准**，本文不重复推导。

---

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-10-08 | **本文建立** —— 登记 AppID / 支付商户号 / 订阅模板 ID / C 端 CMS / 域名 五类外部依赖材料，含速查表、逐项详述、勾销清单、建议提交顺序 |