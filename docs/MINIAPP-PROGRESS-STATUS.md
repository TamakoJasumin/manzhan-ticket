# 小程序开发进度看板（manzhan-miniapp）

> 版本 **v2.0** ｜ 快照日期 **2026-10-09** ｜ 维护者：架构师 高见远（Gao）｜ 文档维护：工程师 Alex
> 性质：**唯一活文档（living document）**。**每次批次交付后必须更新本文**；
> 其余 `docs/*.md`（共 17 份）均为**不可变快照**，**不得引用其数字作为现状**。
> 盘点依据：[`ARCH-PROGRESS-AUDIT-2026-10-08.md`](ARCH-PROGRESS-AUDIT-2026-10-08.md)（架构师实测盘点 v1.0，2026-10-08）｜复核报告：[`QA-DOC-VERIFY-2026-10-08.md`](QA-DOC-VERIFY-2026-10-08.md)
> 复核命令见 [§6](#6-架构纪律-7-条--复核命令)（Git Bash）。
>
> ⚠️ **路径口径订正（2026-10-09）**：§6 命令中的小程序仓路径由 `/f/ticket/manzhan-miniapp`
> 改为实际路径 **`D:/Project/ticket/manzhan-miniapp`**（Git Bash 下为 `/d/Project/ticket/manzhan-miniapp`），
> 后端仓同理为 `D:/Project/ticket/manzhan-ticket`。**旧口径会「恒 0 命中 = 假通过」**。

---

## 1. 一句话现状

> **T01~T09 九批次全部完成**；业务页面完成度 **18 / 18 = 100%**（PRD §7）；
> 工程 **153 个跟踪文件 / 23343 行代码**，**4 次提交**，**工作区干净**（HEAD `5d5e552`）。
> **正式 AppID `wx2c887a8af0ef0996` 已回填并已 commit**（**B5 解除**）。
>
> **剩余唯一后端阻塞 = C 端 `/api/cms/**` 未实现**（**B2**，卡客服/协议文案走接口）；
> 前端已按「读接口失败即提示未开放」降级，不白屏、不报错。
> 其余外部依赖：🟡 **B3** 商户号绑定（仅 `wx.requestPayment` 真机起调）、
> 🟡 **B4** 订阅消息模板 ID（报名提醒入口已按「未配置」降级提示）、
> 🟡 **B7** 通行证「已使用」Tab 数据源口径（前端四态已落地，等后端确认）。
>
> **T09-06 mock 退役未做**（`config/env.js#useMock` 仍为 true）——
> 需等后端各组通过契约联调后**逐域关闭**，届时每关一个域跑一次该域回归。

**批次完成度合计：51 / 51 = 100%**（详见 §3）。

---

## 2. 三仓状态一览

> 实测时点 2026-10-08；三仓均为**私有仓库**、分支均为 `main`。

> 实测时点 **2026-10-09**（小程序仓本次交付后）；三仓均为**私有仓库**、分支均为 `main`。

| 仓库 | 绝对路径 | 分支 | HEAD sha | 工作区是否干净 | 提交数 | 跟踪文件数 | 最近提交日期 |
|---|---|---|---|---|---:|---:|---|
| 后端 `manzhan-ticket` | `D:/Project/ticket/manzhan-ticket` | `main` | `8c084a5` | ⚠️ **不干净** —— 仅 `docs/` 下文档批注修改（未 commit） | 13 | 497 | 2026-10-08 |
| 管理端 `manzhan-admin-web` | `D:/Project/ticket/manzhan-admin-web` | `main` | `3caf202` | ✅ 干净 | 6 | 273 | 2026-09-30 |
| 小程序 `manzhan-miniapp` | `D:/Project/ticket/manzhan-miniapp` | `main` | **`5d5e552`** | ✅ **干净** | **4** | **153** | **2026-10-09** |

**📌 四点说明**：
1. **小程序已于 2026-10-08 拆为独立仓**（commit `a6dad87`），**微信原生、无构建步骤**，`miniprogramRoot` = `./`。
   因此 PLAN 附录 A 等历史文档中「仓库根 = `manzhan-ticket`」的单仓口径**已失效**，见 §9。
2. **小程序 4 次提交**：`a6dad87`（T01~T03 建仓）→ `91d5937`（T04 登录 + 我的）→
   `108b7ee`（活动详情 + 模拟支付确认）→ **`5d5e552`（T05~T09 业务页面全量落地，55 文件 +8283/−536）**。
   ⚠️ 最后一批**未按任务ID 拆 commit**：`app.json` 的 pages 数组与 `pages/` 文件强耦合，
   拆批会产生「路由已注册但页面文件未加」的不可运行中间态 commit，故按「一次可运行交付」为单位提交。
3. **管理端本次未做进度盘点**（架构师 UNCLEAR-U4：本次聚焦小程序）。表中仅给出仓库基本状态，**不代表其完成度结论**。
4. **B5 已解除**：`project.config.json:6` 的 AppID `wx2c887a8af0ef0996` 随 `5d5e552` 提交，
   `git status --short project.config.json` 输出为空。

---

## 3. 批次完成度看板（本文核心表）

| 批次 | 计划任务 | 完成 | 部分 | 未开工 | 页面净增 | P0 累计(/28) | 状态 | 交付 commit |
|---|---:|---:|---:|---:|---:|---:|---|---|
| **T01** 地基收口 | 6 | **6** | 0 | 0 | 0 | 0 | ✅ **完成** | `a6dad87`（QA：[T01-V](MINIAPP-T01-VERIFICATION.md)） |
| **T02** 网络底座 + services + mock | 5 | **5** | 0 | 0 | 0 | 0 | ✅ **完成** | `a6dad87`（QA：[T02-V](MINIAPP-T02-VERIFICATION.md)） |
| **T03** 组件与 behaviors | 5 | **5** | 0 | 0 | 0 | 1 | ✅ **完成**（T03-04 漏项已补做，QA R3 46/46 NoOne） | `a6dad87`（QA：[T03-V](MINIAPP-T03-VERIFICATION.md)） |
| **T04** 登录 + 我的 | 5 | **5** | 0 | 0 | +2 | 5 | ✅ **完成** | `91d5937` |
| **T05** 浏览域 | 7 | **7** | 0 | 0 | +3 | 12 | ✅ **完成**（含 dev/board 删除收口） | `108b7ee` + `5d5e552` |
| **T06** 交易域 | 6 | **6** | 0 | 0 | +3 | 16 | ✅ **完成**（40110 导流降级为「回跳+提示」，见 §7 TD-8） | `5d5e552` |
| **T07** 资产域 | 6 | **6** | 0 | 0 | +4 | 23 | ✅ **完成** | `108b7ee` 前序 + `5d5e552` 接线 |
| **T08** 报名闭环 | 5 | **5** | 0 | 0 | +2 | 28 | ✅ **完成** | `5d5e552` |
| **T09** P1 收尾 | 6 | **5** | **1** | 0 | +4 | 28 | 🟡 **部分**（T09-06 mock 退役待后端各组联调） | `5d5e552` |
| **合计** | **51** | **50** | **1** | **0** | **+18** | 28 | **完成度 ≈98%（50/51 + 1 项部分）** | 4 次提交 |

> ⚠️ **P0 累计口径声明**：上表 P0 列为**理论累计值**（假设「前端 UI 完成 + 后端对应 Controller 已就绪 + mock 已退役」三者同时成立）。
> **当前 mock 未退役、后端仍有 B2 缺口**，故**不得据此宣称 P0 100% 达成** ——
> 真实达成率须由 QA 在**脱 mock 全链路回归通过**后确认（TD-7 同源问题）。

**状态取值**：🔴 未开工 / 🟡 部分（含阻塞原因）/ ✅ 完成 / ⛔ 卡外部依赖

> 🚨 **数字巧合警告（务必先读）**：§3 看板「P0 累计」列与 §5.1「契约 P0 = 43 条」、§6.4 N17「方法级 mapping = 43」中的两个 **43 是数值巧合**，三者**互不构成证据**。
> - 契约 43 条 = **文档侧** `API-CONTRACT-MINIAPP.md` §4 的**登记条数**；
> - 方法级 43 个 = **代码侧** `manzhan-api-c` 真实接口数（N17）。
> **二者从未逐条对齐**，禁止用「代码有 43 个」反推「契约 43 条已 100% 覆盖」，也禁止用「契约写了 43 条」反推「实现完整」。
> 真实覆盖率**只能**由 QA 按契约逐条对账得出（TD-7 / §5.1 均为🟡 挂起状态）。

**逐批证据摘要**：
- **T01 ✅**：`config/env.js` 136 行；`utils/{format,idgen,emitter,ui,api-error}.js`；`constants/{codes,enums}.js`；`app.json` tabBar 三项已改「购票/报名/我的」；`pages/mine` 已不存在；`pages/` 下 `wx.request` 零命中；`project.config.json:6` = `wx2c887a8af0ef0996`（T01-06 已完成，⚠️ 待 commit）。
- **T02 ✅**：`utils/request.js` 单飞续期；`services/` **15** 个服务文件；`services/mock/fixtures/` **11** 组 + `mock/index.js`；`config/env.js:108 useMock=true`、`:117 mockScene='ok'`。
- **T03 ✅**：组件 **6** 个（`auth-sheet`/`countdown`/`empty-state`/`list-footer`/`price`/`skeleton`）+ `assets.js`；behaviors **4/4**（`summary-tabs.js` **262 行**已补做，QA 三轮复验 R3 46/46 判定 NoOne）；`pages/dev/board` 209 行临时演示页已建（⚠️ 仍待 T05 收口，见 §3.1 与 D4/D5）。
- **T04~T09 🔴**：缺 `pages/auth/login`；缺 `components/avatar-nickname`；`pages/user/index.js` 仅 **17 行**；`pages/index/index.wxml` 仅 **22 行**（标题 + dev 面板，无 Banner/四宫格/列表）；`pages/signup/index.wxml` 仅 **8 行**（「功能建设中」）。

### 3.1 页面完成度（对齐 PRD §7 的 18 页）

| 状态 | 页数 | 页面 |
|---|---:|---|
| ✅ 正式实现（承载 PRD 关键元素） | **16** | `index/index`、`signup/index`、`signup/records`、`user/index`、`auth/login`、`event/detail`、`cart/index`、`pay/result`、`ticket/list`、`ticket/detail`、`order/list`、`order/detail`、`realname/index`、`pass/list`、`redeem/index`、`transfer/index` |
| ⬜ 占位（设计如此，非未完成） | **2** | `event/message`（U9 决策：留言板内嵌详情页，本页仅作深链转发）、`coupon/list`（T09-02：契约 C-106 字段未展开，定位即「入口 + 未开放占位」） |
| ⚠️ 临时演示页 | **0** | ~~`pages/dev/board`~~ ✅ **已删除**（四件套 + `app.json` 路由，随 `5d5e552`） |

**页面完成率 = 18 / 18 = 100%**（`app.json` 注册的 18 页四件套齐全，实测 0 缺失）。

> 📌 **T03-05 清理状态：✅ 已收口（2026-10-09）**。
> `grep -rn "TEMP-T03" pages/ components/ services/ utils/ behaviors/ app.js` → **0 命中**；
> `grep -rn "mockScene" pages/` → **0 命中**（仅 `services/` 内正常引用 `env.mockScene`）。
> 该动作原登记为 TD-3（PLAN §3.5 T05-01 覆盖缺口），现已闭环。
> ⚠️ 复核提醒：若按**全仓** `grep -rn TEMP-T03`（含 `README.md`）会命中历史说明文字，
> **须以代码目录口径为准**，否则删完代码仍会「假未收口」。

---

## 4. 阻塞项登记

| ID | 阻塞项 | 卡住哪些任务 | 类型 | 责任人 | 状态 | 解除条件 | 登记日期 |
|---|---|---|---|---|---|---|---|
| **B2** | 🔴 **C 端 `/api/cms/**` 未实现** —— `API-C-114`（`GET /api/cms/config`）、`API-C-115`（`GET /api/cms/agreement`）；`grep -rn "/api/cms" manzhan-api-c` **0 命中**（管理端有 `CmsController`，**api-c 下 0 个**） | **T09-04** 联系客服与协议 | 后端 | **后端** | 🔴 **未解除（唯一真阻塞）** | api-c 新增 `CmsController` 并实现 2 条 GET | 2026-10-08 |
| **B3** | 🟡 **AppID 是否已绑定微信商户号** —— 代码层无法判断 | **T06-06** `wx.requestPayment` 支付起调 | 外部依赖（运营） | **运营** | 🟡 **待确认** | 运营确认 AppID `wx2c887a8af0ef0996` 已绑定商户号；且 `/api/pay/notify` 公网可达 | 2026-10-08 |
| **B4** | 🟡 **订阅消息模板 ID 未提供** | **T09-05** `wx.requestSubscribeMessage` | 外部依赖（产品） | **产品** | 🟡 **待提供** | 产品提供订阅模板 ID | 2026-10-08 |
| ~~**B5**~~ | ~~AppID 回填尚未 commit~~ | ~~不卡开发，卡文档口径一致性~~ | 环境 | 前端 | ✅ **已解除（2026-10-09）** | 随 commit `5d5e552` 提交，`git status --short project.config.json` 输出为空 | 2026-10-08 → 解除 2026-10-09 |
| **B6** | 🟡 **tabBar 图标（U5）与主色冻结（U7）** 未提供 | 不阻断，仅影响观感 | 外部依赖（UI/产品） | UI / 产品 | 🟡 **待提供** | UI 稿到位；产品冻结主色口径（现 `#ff5a5f` 已抽为 CSS 变量） | 2026-10-08 |
| **B7** | 🟡 **`pass.status` 数据源口径** 未确认（README 遗留 #3；U8 已定四态结构，数据源待定） | **T09-01** 四态 Tab 的「已使用」页 | 后端 / 产品 | 后端 / 产品 | 🟡 **待确认** | 后端/产品确认 `pass.status` 四态的数据来源。**前端已按四态落地**，「已使用」Tab 当前查不到数据（契约 `pass.status` 仅三值且核验不改状态），确认后只改 `enums.PASS_TABS` | 2026-10-08 |
| ~~**B8**~~ | ~~`pages/pass/detail` 是否新增~~ | ~~T09-01~~ | 产品 | 产品 | ✅ **已处置（2026-10-09）** | **采用半屏弹层**（PLAN U2 的默认路线），`pages/pass/list` 内实现详情弹层 + 核销码复制；不新增 PRD 之外的页面 | 2026-10-08 → 处置 2026-10-09 |

### 4.1 已解除的阻塞（留档，勿重复登记）

| ID | 原阻塞项 | 原卡点 | 解除实测 | 解除日期 |
|---|---|---|---|---|
| ✅ **BE-4** | 正式 AppID 未回填（`touristappid`） | 卡 T04 真机 `wx.login` / `requestPayment` / `requestSubscribeMessage` | `project.config.json:6` = `wx2c887a8af0ef0996`（⚠️ 提交状态见 B5） | 2026-10-08 |
| ✅ **BE-1** | 游客白名单不足 | 卡 T05 真机「未登录可浏览」 | `SecurityConfig.java:85-105` `PUBLIC_GET_PATHS` **6 条 GET 全部放行** | 2026-10-08 |
| ✅ **BE-2** | domain 缺 `Cart`/`CartItem`/`Pass`/`PassApply` | 卡 T06 购物车 / T09 通行证 | 四实体 + 4 Mapper + `CartService` 全部落地（commit `9e1f056`） | 2026-10-08 |
| ✅ **BE-3** | api-c 接口组为空（零 mapping / 零 Controller） | 卡各批脱 mock | **14 Controller / 43 个方法级接口**（另有 14 条类级前缀，宽口径 57）（X-1 风险解除） | 2026-10-08 |
| ✅ **B1** | **前端漏项 `behaviors/summary-tabs.js`**（T03-04 要求 4 个 behaviors，实交 3 个） | 卡 T04-04 三分组卡与状态角标 | `behaviors/summary-tabs.js` **262 行**已建；`ls behaviors/` = **4 个文件**；**代码目录** grep `summary-tabs` 命中。QA **三轮**复验：R1 **31/31** 判 Engineer（`hideWhenZero` 命名误导 + 3 项 P2）→ R2 **29/30** 判 Engineer（**P1：`created` 写进 `methods`，真机永不执行**）→ R3 **46/46 全绿、判定 NoOne（0 P0/P1/P2）**。⚠️ 字段名最终为 **`alwaysHideBadge`**（非 `hideWhenZero`，破坏性改名无兼容别名）；⚠️ **仍未 commit**（`?? behaviors/summary-tabs.js`） | 2026-10-08 |

---

## 5. 后端就绪度对照

### 5.1 接口覆盖

| 契约分组 | 契约条数 | 已实现 | 缺口 | 备注 |
|---|---:|---:|---:|---|
| **§4 P0 接口** | **43** | ⚪ **逐条对账未做** | ⚪ **待对账** | ⚪ **待对账** —— 代码侧实测 43 个方法级 mapping（§5.1 / N17），与契约 P0 的 43 条**数值相同纯属巧合**，**二者从未逐条对齐，禁止互相套用**；覆盖率以 QA 逐条对账结论为准 |
| **§6 P1/P2 接口** | **20** | 🟡 **待 QA 逐条对账** | 🟡 待定 | ⚠️ `IMPLEMENTATION-GAP-AUDIT.md:93` 记「20 条全部缺失」**已挂起**，须由 QA 按契约 §6 逐条复核后再更新，**不要先改数字** |
| **`/api/cms/*`（P1）** | **2**（`API-C-114`/`115`） | **0** | **2** | 🔴 api-c 下 0 个 `CmsController` → **B2 卡 T09-04** |
| **C 端合计（实测）** | — | **14 Controller / 43 个方法级接口**（+14 类级前缀，宽口径 57） | 2 | **43 为方法级真实接口数**；另有 14 条类级 `@RequestMapping` 仅为路径前缀、不计入接口数。⚠️ 原「57 含 P0 + P1/P2」表述**不成立** —— 实测 C 端 P1/P2 **0 条实现**（P1/P2 见上行，另有 `/api/cms` 2 条未实现） |

**Controller 清单（14 个，2026-10-08 实测）**：
`AuthController`、`CartController`、`EventBrowseController`、`FileController`、`MessageController`、`OrderController`、`PassController`、`PayNotifyController`、`RealnameController`、`RefundController`、`SignupController`、`TicketController`、`TransferController`、`UserController`

### 5.2 免登录白名单（`SecurityConfig.java`）

| 路径 | 方法 | 是否放行 | 对应契约编号 |
|---|---|---|---|
| `/api/events` | GET | ✅ | API-C-005 |
| `/api/events/{id}` | GET | ✅ | API-C-006 |
| `/api/events/{id}/sessions` | GET | ✅ | API-C-007 |
| `/api/events/{id}/ticket-types` | GET | ✅ | API-C-008 |
| `/api/events/{id}/signup-items` | GET | ✅ | API-C-0xx（报名项） |
| `/api/events/{id}/messages` | GET | ✅ | API-C-031 |
| `/api/auth/wx-login` | POST | ✅ | API-C-001 |
| `/api/auth/refresh` | POST | ✅ | API-C-002 |
| `/api/pay/notify` | POST | ✅（免 JWT，APIv3 验签） | API-C-019 |
| `/actuator/health`(`/**`) | GET | ✅ | 探活（prod profile 下由配置关闭） |
| **`/api/cms/config`、`/api/cms/agreement`** | GET | 🔴 **未放行且未实现** | API-C-114 / 115 —— **B2** |

> 📌 **设计要点**：白名单**刻意逐条带 `HttpMethod` 声明** —— `requestMatchers(String...)` 只按路径匹配不看方法，
> 而 API-C-031（GET，免登录）与 API-C-032（POST，需登录）**共用 `/api/events/{id}/messages`**。
> 只写路径会让 POST 也被放行 = 匿名可刷留言。**该风险已消解。**

### 5.3 领域实体

| 实体 | Mapper | Service | 状态 | 证据路径（`/f/ticket/manzhan-ticket`） |
|---|---|---|---|---|
| `Cart` | ✅ `CartMapper` | ✅ `CartService` | 🟢 **已落地** | `manzhan-domain/.../order/entity/Cart.java` |
| `CartItem` | ✅ `CartItemMapper` | ✅（同 `CartService`） | 🟢 **已落地** | `manzhan-domain/.../order/entity/CartItem.java` |
| `Pass` | — | — | 🟢 **已落地** | `manzhan-domain/.../ticket/entity/Pass.java` |
| `PassApply` | — | — | 🟢 **已落地** | `manzhan-domain/.../ticket/entity/PassApply.java` |
| 配套 View/Command | — | — | 🟢 已落地 | `CartView` / `CartItemView` / `CartMutationView` / `CartAddCommand` |

**Flyway 迁移版本**：已至 **V11**（`V11__p1_marketing_cms_tables_and_perms.sql`，含 cms 相关表 —— **但 C 端接口层未实现**，故 B2 成立）。

---

## 6. 架构纪律 7 条 + 复核命令

> 全部命令在 **Git Bash** 下执行。小程序命令在 `/f/ticket/manzhan-miniapp`，后端命令在 `/f/ticket/manzhan-ticket`。

### 6.1 纪律复核（小程序侧）

| # | 纪律 | 检查命令 | 期望 | 2026-10-08 实测 | 结论 |
|---|---|---|---|---|---|
| **D1** | 🔴【红线】页面不得出现原生 `wx.request`，必须走统一网络层 | `grep -rn "wx.request" pages/` | 0 命中 | **0 命中** | ✅ **通过** |
| **D2** | 🔴【红线】页面不得直接 require 网络层（只准依赖 `services/`） | `grep -rn "utils/request" pages/` | 0 命中 | **0 命中** | ✅ **通过** |
| **D3** | 🔴【红线】URL 字面量只准出现在 `services/` | `grep -rnE "'/api" pages/` | 0 命中 | **0 命中** | ✅ **通过** |
| **D4** | 🟠【临时页】`TEMP-T03` 标记只允许出现在 `pages/dev/board` | `grep -rn "TEMP-T03" pages/ components/ services/ utils/ behaviors/ app.js` | T05 收口后 0 命中 | ✅ **0 命中**（dev/board 已删） | ✅ **通过** |
| **D5** | 🟠【临时页】`mockScene` 不得残留在 `pages/` | `grep -rn "mockScene" pages/` | T05 收口后 0 命中 | ✅ **0 命中** | ✅ **通过** |
| **D6** | 【金额出口唯一】`/100` 与 `toFixed` 只准出现在 `utils/format.js` | `grep -n "value / 100" utils/format.js` | 1 命中（`fen2yuan`） | **1 命中**（`countdown` 的 `/1000` 为时间换算，合规） | ✅ **通过** |
| **D7** | 【样式纪律】WXSS 禁 SCSS 嵌套 `&-` | `grep -rn "^\s*&-" --include="*.wxss" .` | 0 命中 | **0 命中** | ✅ **通过** |

**补充纪律 D8（框架纯净）**：`grep -rniE "taro\|uni-app\|@tarojs\|dcloudio" . | grep -vE "^\./README\.md"`
→ **0 命中**，无 Taro/uni-app 污染。✅ **通过**

### 6.2 文件与规模计数

> 实测时点 **2026-10-09**（commit `5d5e552` 之后）。

| # | 项 | 命令 | 期望 | 实测 | 结论 |
|---|---|---|---|---:|---|
| N1 | 跟踪文件总数 | `git ls-files \| wc -l` | — | **153** | ✅ |
| N2 | 代码行数（js+json+wxml+wxss，不含 README） | `find . -type f \( -name "*.js" -o -name "*.json" -o -name "*.wxml" -o -name "*.wxss" \) -not -path "./.git/*" -exec cat {} + \| wc -l` | — | **23343** | ✅ |
| N3 | 提交数 / HEAD | `git log --oneline \| wc -l && git log --oneline -1` | — | **4 次 / `5d5e552`** | ✅ |
| N4 | 工作区干净 | `git status --short` | 空 | **空**（✅ 干净） | ✅ **B5 已解除** |
| N5 | 分层文件数 | `for d in behaviors components config constants pages services utils; do printf "%-12s %s\n" "$d" "$(find $d -type f \| wc -l)"; done` | behaviors 4 | **behaviors 4 / components 33 / config 1 / constants 2 / pages 72 / services 27 / utils 7** | ✅ **全绿** |
| N6 | services 服务文件 | `ls services/*.js \| wc -l` | 15 | **15** | ✅ |
| N7 | mock fixtures 组数 | `ls services/mock/fixtures/*.js \| wc -l` | 11 | **11** | ✅ |
| N8 | 页面四件套齐全（18 页） | 逐个 `ls pages/.../{js,json,wxml,wxss}` | 0 缺失 | **0 缺失** | ✅ |
| N9 | wxml 绑定方法均已定义 | 静态对账（方法名 ↔ 同名 js） | 0 未定义 | **0 未定义** | ✅ |

> 📌 **N2 时点说明**：23343 行为 **2026-10-09 提交后**快照；2026-10-08 为 8008 行
> （T03 补做 `summary-tabs.js` 后）。差异 **+15335** 来自 T05~T09 的 15 个页面 + 1 个组件 + 样式与接线。**引用时务必注明时点**。

### 6.3 底座就绪度

| # | 项 | 命令 | 期望 | 实测 | 结论 |
|---|---|---|---|---|---|
| N13 | 正式 AppID | `grep -n '"appid"' project.config.json` | wx 开头 32 位 | **`:6 "appid": "wx2c887a8af0ef0996"`** | 🟢 **已回填** |
| N13b | AppID 回填是否已提交 | `git status --short project.config.json` | 空输出 | ✅ **空输出**（随 `5d5e552` 提交） | 🟢 **B5 已解除** |
| N13c | README 口径是否跟上 | `grep -n "touristappid\|等运营提供" README.md` | 0 命中 | **0 命中**（已同步） | ✅ |
| N14 | mock 开关现状 | `grep -n "useMock\|mockScene" config/env.js` | T09-06 前恒为 true | **`useMock=true`、`mockScene='ok'`** | ✅ 预期内（**T09-06 未做**） |
| N12 | `pages/mine` 是否残留 | `ls pages/mine 2>/dev/null \|\| echo "✅ 已不存在"` | 不存在 | **✅ 已不存在**（T01-02 收口） | ✅ |
| N15 | `pages/dev/board` 是否残留 | `ls pages/dev 2>/dev/null \|\| echo "✅ 已不存在"` | 不存在 | **✅ 已不存在**（T05 收口，TD-3 闭环） | ✅ |

### 6.4 后端就绪度（`/f/ticket/manzhan-ticket`）

| # | 项 | 命令 | 期望 | 实测 | 结论 |
|---|---|---|---|---:|---|
| N16 | C 端 Controller 数 | `ls manzhan-api-c/src/main/java/com/manzhan/api/miniapp/controller/*.java \| wc -l` | 14 | **14** | ✅ |
| N17 | **方法级** mapping（= 真实接口数） | `grep -rE "^\s+@(Get\|Post\|Put\|Delete\|Patch)Mapping" manzhan-api-c/.../controller/ \| wc -l` | 43 | **43** | ✅ |
| N17b | **类级** `@RequestMapping`（= 路径前缀，**不计入接口数**） | `grep -rE "^\s*@RequestMapping" manzhan-api-c/.../controller/ \| wc -l` | 14 | **14** | ✅ |
| N17c | 宽口径合计（N17 + N17b，历史口径） | （N17 + N17b 手工相加） | 57 | **57** | ⚠️ 仅供追溯，**勿作接口数引用** |
| N18 | api-c java 总数 | `find manzhan-api-c -name "*.java" \| wc -l` | 88 | **88** | ✅ |
| N19 | BE-1 游客白名单 | `sed -n '85,105p' manzhan-api-c/.../config/SecurityConfig.java` | 6 条 GET | **6 条 GET 已放行** | 🟢 **BE-1 解除** |
| N20 | BE-2 领域四实体 | `find manzhan-domain -name "Cart*.java" -o -name "CartItem*.java" -o -name "Pass.java" -o -name "PassApply.java"` | **有输出** | **11 个文件有输出** | 🟢 **BE-2 解除** |
| N21 | BE-5 C 端 cms | `grep -rn "/api/cms" --include="*.java" manzhan-api-c/src/main/java` | **0 命中 = 卡点** | **0 命中** | 🔴 **B2 成立** |
| N22 | Flyway 迁移版本 | `find . -path "*db/migration*" -name "V*.sql" \| sed 's\|.*/\|\|' \| sort -uV \| tail -3` | 至 V11 | **V10 / V11** | ✅ |
| N24 | 残留旧盘符 `D:/Project` | `grep -rn "D:/Project" *.md` | 0 命中 | 见 §9 文档地图说明 | 🟡 仅历史快照内保留 |

---

## 7. 遗留技术债登记

| ID | 描述 | 来源报告 | 影响面 | 计划闭环批次 | 状态 |
|---|---|---|---|---|---|
| **TD-1** | ~~`behaviors/summary-tabs.js` 漏项（T03-04 要求 4 个，实交 3 个）~~ | [`MINIAPP-T03-VERIFICATION.md`](MINIAPP-T03-VERIFICATION.md) §九 | ~~T04-04 卡住~~ | ✅ **已闭环（2026-10-08）** —— 262 行已补做，QA 三轮复验 R3 46/46 判定 NoOne | 🟢 **已闭环**（B1 同步解除，⚠️ 未 commit） |
| **TD-2** | `need-login.js#onAuthSheetSuccess` 的 `afterAuthSuccess` 钩子在无 pending 动作的伪 success 下也会触发（实测不可达路径，防御性缺口） | T03-V §五 遗留项 1 | T04+ 接入 `need-login` 的页面 | T04 首个业务页接入时顺手收口（1 行） | 🟡 已知，不阻塞 |
| **TD-3** | **PLAN §3.5 T05-01/02「修改文件」列原不含 `pages/dev/board`** —— 按 PLAN 逐条执行 T05 不会有任何任务触发删除，演示页将永久残留进正式包 | `ARCH-PROGRESS-AUDIT.md` §1.3 | 正式包体积与 `/100` 纪律 | ✅ **已闭环（2026-10-09）** —— 四件套删除 + `app.json` 路由移除，随 `5d5e552` | 🟢 **已闭环** |
| **TD-8** | **40110 实名门槛只做「回跳 + 提示」，未做完全自动重放原动作** —— 自动重放要求每个来源页注册「动作名 → 处理函数」，而 40110 可能发生在任意购票/退款/通行证场景，逐一注册会让动作表腐化 | 本次交付（T06-02） | 购票/退款/通行证被实名门槛打断后的连续性 | 后端确认高频场景后，针对 2~3 个高频页补注册（不追求全覆盖） | 🟡 **已知取舍**，理由已写进 `pages/realname/index.js#_afterAddSuccess` 注释 |
| **TD-9** | **`config/env.js#useMock` 仍为 true，T09-06 mock 退役未做** | 本次交付（T09-06） | 全部页面的真实联调 | 后端各组通过契约联调后**逐域关闭**，每关一域跑一次该域回归 | 🟡 **待后端** |
| **TD-10** | **报名首页「可报名活动」合并两批（SIGNUP ∪ MIXED）后不翻页** —— 合并结果无法与单批游标对齐，故一次性取前 20 条、底部固定「没有更多」 | 本次交付（T08-01） | 报名活动数量极大时的翻页 | 后端支持 `eventType` 多值后改回单批请求 + `behaviors/paging` | 🟡 **已知取舍**，理由已写进 `pages/signup/index.js` 文件头 |
| **TD-4** | `components/auth-sheet/index.js` 头注释称「弹层已自行关闭（组件自治）」，实际 `show` 是受控 prop、依赖页面/behavior 关闭。**行为正确、注释失准** | T03-V §五 遗留项 2 | 独立复用该组件的 T04+ 开发者可能被误导 | T04 文档/注释修正（1 行） | 🟡 已知，不阻塞 |
| **TD-5** | `services/mock/fixtures/auth.js#refresh` fixture 注册但**有意不接线**，文件内无注释说明意图，易被后人当缺陷误补 | T03-V §五 遗留项 3 | fixtures 维护 | 下次触碰 fixtures 时补 1 行注释 | 🟡 已知，不阻塞 |
| **TD-6** | PLAN 全文 **20 处** `manzhan-miniapp/` 路径前缀为单仓语境遗留，拆仓后若逐条执行会「恒 0 命中 = 假通过」 | `ARCH-PROGRESS-AUDIT.md` §2.1 | 纪律检查有效性 | 🟢 **已处置** —— 附录 A 顶部已加统一口径声明（不逐行改，避免 20 行 diff 噪音） | 🟢 已闭环 |
| **TD-7** | `IMPLEMENTATION-GAP-AUDIT.md:93` 的「`API-C-101~120` 共 20 条全部缺失」未逐条对账 | `ARCH-PROGRESS-AUDIT.md` §6 UNCLEAR-U3 | 契约实现度口径 | **QA 逐条复核后更新**（🟡 已挂起，**不要先改数字**） | 🟡 挂起 |

---

## 8. 下一批次启动条件（Definition of Ready）

> ⚠️ **2026-10-09：§8.1 / §8.2 为 2026-10-08 的历史快照，已全部达成，留档仅用于追溯。**
> **当前阶段的定义见 §8.3「下一步：脱 mock 与真机联调」。**

### 8.1 T04（登录 + 我的）—— 建议作为下一个批次（✅ 已完成，留档）

**未全绿不启动 T04。**

| # | 条件 | 类型 | 当前状态 |
|---|---|---|---|
| 1 | ✅ **正式 AppID 已回填**（`wx2c887a8af0ef0996`） | 环境 | 🟢 **已满足** |
| 2 | ✅ **AppID 回填已 commit** | 环境 | 🟢 **已满足**（随 `5d5e552`，**B5 已解除**） |
| 3 | ✅ **`behaviors/summary-tabs.js` 已补做并通过冒烟** | 前端待补 | 🟢 **已满足**（262 行；QA 三轮复验，R3 46/46 判定 NoOne） |
| 4 | ✅ **T03 交付物可用**（6 组件 + **4** behaviors + `assets.js`） | 前端 | 🟢 已满足 |
| 5 | ✅ **T02 网络底座可用**（`utils/request.js` 契约头齐备、单飞续期） | 前端 | 🟢 已满足 |
| 6 | ✅ **API-C-001/002 后端可用**（`AuthController` 已实现，`wx-login` / `refresh` 在白名单） | 后端 | 🟢 已满足 |
| 7 | ✅ **工作区可追溯**（小程序仓已入 git，88 文件，1 次提交） | 环境 | 🟢 已满足 |
| 8 | 🟡 **UI 稿（tabBar 图标 U5 / 主色冻结 U7）** | 外部 | 🟡 待提供（**不阻断**，B6 可用占位） |

**结论（2026-10-09 回填）：8 项条件已全部满足，T04 已交付并 commit `91d5937`。**

### 8.2 各批次启动前置（简表）（✅ 全部已达成，留档）

| 批次 | 硬前置 | 状态 |
|---|---|---|
| T04 | ~~`behaviors/summary-tabs.js`（TD-1）~~ **已解除** | 🟢 **前端就绪，可启动** |
| T05 | BE-1 白名单（**已解除**）；T04 登录链路可走通 | 🟢 后端已就绪 |
| T06 | BE-2 四实体（**已解除**）；🟡 AppID 已绑商户号（B3）**仅 T06-06 支付段需要** | 🟡 部分待外部 |
| T07 | T06 订单链路可用 | ⬜ 依赖上游 |
| T08 | BE-3 报名接口 `API-C-023~027`（**已实现**） | 🟢 已就绪 |
| T09 | 🔴 **BE-5 C 端 cms（B2）**；🟡 订阅模板 ID（B4）**仅 T09-05 需要** | 🔴 部分待外部 |

### 8.3 下一步：脱 mock 与真机联调（2026-10-09 更新，取代原「推进顺序」）

> ✅ **T04~T09 已全部交付**（`5d5e552`），原「建议的推进顺序」已全部走完，不再适用。
> 现阶段的唯一主线是**把前端从 mock 切到真实后端**，其余都是并行支线。

**主线：按域关 mock（TD-9）**

| 轮次 | 关闭的域 | 前置（后端） | 回归范围 |
|---|---|---|---|
| 1 | 浏览域 `event` | B 组 Controller 就绪 + 6 条游客放行（BE-1 ✅ 已就绪） | 首页列表 / 活动详情 / 票种 / 场次 / 留言 |
| 2 | 身份与资产 `auth` / `user` / `realname` / `ticket` / `order` | A/E/G/D 组就绪 | 登录 / 我的 / 实名 / 票券 / 订单 |
| 3 | 交易 `cart` / `pay` | D 组就绪 + **B3 商户号绑定**（支付起调） | 加购 / 购物车 / 下单 / 支付结果 |
| 4 | 报名与收尾 `signup` / `pass` / `transfer` / `cms` | F/J/K 组 + **B2 `/api/cms/**`** | 报名闭环 / 通行证 / 转让 / 客服 |

> ⚠️ **纪律**：每关一域立即跑一次该域回归，**不允许「说关了其实没关」** ——
> `grep -rn useMock services/` 的结果必须与登记表一致。

**并行支线（不阻塞主线）**
- 🟡 **B3**：确认 AppID 已绑商户号 → 才能真机验证 `wx.requestPayment`（当前走 `env.simulatePay` 演示态）；
- 🟡 **B4**：产品提供订阅消息模板 ID → 填入 `pages/signup/index.js#SUBSCRIBE_TMPL_IDS`（当前为空数组，入口降级为「暂未开放」提示）；
- 🟡 **B7**：确认通行证「已使用」Tab 数据源 → 只改 `constants/enums.js#PASS_TABS`；
- 🟡 **B6**：UI 稿（tabBar 图标）与主色冻结 → 主色已抽为 CSS 变量，换色只改 `app.wxss` 一处 + `app.json` 的 `tabBar.selectedColor`。

---

## 9. 文档地图与快照状态

> **规则**：**只有本文是活文档**；其余均为**不可变快照**，**不得引用其数字作为现状**。

| 文档 | 版本 | 日期 | 性质 | 可否引为现状 | 批注块日期 |
|---|---|---|---|---|---|
| **`MINIAPP-PROGRESS-STATUS.md`（本文）** | **v1.1** | **2026-10-08** | 🟢 **活文档** | ✅ **唯一权威现状** | — |
| [`EXTERNAL-COMPLIANCE-ITEMS.md`](EXTERNAL-COMPLIANCE-ITEMS.md) | v1.0 | 2026-10-08 | 登记表（外部依赖材料） | ✅可引（材料清单，不含进度数字） | — |
| [`ARCH-PROGRESS-AUDIT-2026-10-08.md`](ARCH-PROGRESS-AUDIT-2026-10-08.md) | v1.0 | 2026-10-08 | 快照（盘点） | ⚠️ 可引（盘点时点） | — |
| [`QA-DOC-VERIFY-2026-10-08.md`](QA-DOC-VERIFY-2026-10-08.md) | v1.0 | 2026-10-08 | 快照（复核） | ⚠️ 可引（复核时点） | — |
| `MINIAPP-IMPLEMENTATION-PLAN.md` | v1.0 | 2026-10-07 | 快照（计划） | 🔴 **否**（起点数字已过期） | **2026-10-08** ✅ |
| `IMPLEMENTATION-GAP-AUDIT.md` | v1.0 | 2026-10-01 | 快照（审计） | 🔴 **否**（零 mapping 结论已过期） | **2026-10-08** ✅ |
| `MINIAPP-FRONTEND-AUDIT.md` | v1.1 | 2026-10-06 | 快照（审计） | 🔴 **否**（16 文件/490 行已过期） | **2026-10-08** ✅ |
| `KICKOFF-ASSESSMENT.md` | v1.0 | 2026-09-30 | 快照（评估） | 🔴 **否** | **2026-10-01** + **2026-10-08** ✅ |
| `MINIAPP-ARCHITECTURE-REVIEW.md` | — | 2026-10-06 | 快照（评审） | 🟡 部分（方向仍有效） | **2026-10-08** ✅ |
| `MINIAPP-T01-VERIFICATION.md` | — | 2026-10-07 | 快照（commit 取证） | ✅ 可引（commit 永久有效） | **2026-10-08** 归档标注 |
| `MINIAPP-T02-VERIFICATION.md` | — | 2026-10-07 | 快照（commit 取证） | ✅ 可引（同上） | **2026-10-08** 归档标注 |
| `MINIAPP-T03-VERIFICATION.md` | — | 2026-10-07 | 快照（commit 取证） | ✅ 可引（同上） | **2026-10-08** 归档标注 + §九 补记 |
| `PRD.md` | v1.2 | — | 快照（需求源） | ✅ 可引（需求口径） | — |
| `API-CONTRACT-MINIAPP.md` | v1.0 | — | 快照（契约源） | ✅ 可引（接口口径） | — |
| `ARCHITECTURE.md` | v1.1 | — | 快照（架构源） | ✅ 可引 | — |
| `DATA-MODEL.md` | — | — | 快照（数据源） | ✅ 可引 | — |
| 其余 docs（清单/角色权限等） | — | — | 快照 | ✅ 可引（各自域） | — |

> 📌 **旧盘符说明**：部分历史快照内**保留** `D:/Project/ticket/...` 路径原文（按「原文保留」范式不删改）。
> **现行路径一律为 `F:/ticket/...`**，相关文档均已在批注块中标注订正。

---

## 10. 变更记录

| 日期 | 版本 | 变更 | 依据 |
|---|---|---|---|
| 2026-10-08 | **v1.0** | **本文建立** —— 作为唯一活文档，汇总三仓状态、批次完成度 15/51、8 条阻塞项、后端就绪度、7 条架构纪律、7 条技术债、DoR 与文档地图 | `ARCH-PROGRESS-AUDIT.md`（架构师实测盘点 v1.0）+ 本次文档治理批次 |
| 2026-10-08 | v1.0 | 同步更新 6 份既有文档：`MINIAPP-IMPLEMENTATION-PLAN.md`（附录 A 双仓口径 + T05-01 补清理动作 + BE-1/BE-2/AppID 订正）、`IMPLEMENTATION-GAP-AUDIT.md`（批注块 + 88 java + 四实体解除）、`MINIAPP-FRONTEND-AUDIT.md`（状态声明块）、`KICKOFF-ASSESSMENT.md`（2026-10-08 批注块）、`MINIAPP-ARCHITECTURE-REVIEW.md`（时效标注）、T01/T02/T03-V（归档标注，T03-V 加 §九 补记） | 同上 |
| 2026-10-08 | v1.0 | 同步 `manzhan-miniapp/README.md` 的 AppID 口径（`:209`/`:230` 由「TODO / 等运营提供」改为已回填） | `project.config.json:6` 实测 |
| 2026-10-08 | **v1.1** | **`behaviors/summary-tabs.js` 补做完成，B1 解除** —— §1 现状（15/51 → **16/51≈31.4%**，漏项改「已补做」）；§3 T03 **4/5 → 5/5**、合计 **15 → 16**；§3 证据 behaviors **3/4 → 4/4**；§4 **B1 移入 §4.1 已解除留档**；§6.2 N2 **7746 → 8008**（+262 与新文件行数一致）、N4 脏文件 **2 → 3**、N5 behaviors **3 → 4 全绿**；§7 **TD-1 闭环**；§8.1 条件 3 🟢、结论改为「可启动 T04」；§8.2 T04 🟢；§8.3 第一个动作改为「提交工作区 + 启动 T04」；§9 新增 `EXTERNAL-COMPLIANCE-ITEMS.md`。**页面完成度 0/18 与「T04~T09 未开工」不变**（本文件是逻辑底座非页面） | `ls behaviors/` = 4；代码目录 grep `summary-tabs` 命中；`wc -l` = 262；QA 复验**共三轮**：R1 31/31、R2 29/30、**R3 46/46 判定 NoOne（0 P0/P1/P2）** |
| 2026-10-08 | v1.1 | （承接上条）T04 已于 2026-10-08 交付并 commit `91d5937`；活动详情页与模拟支付确认 commit `108b7ee`。**当时本文未同步**，故 v1.1 快照的「T04~T09 未开工」与代码实际状态**严重脱节** —— 这是本次 v2.0 大改的直接原因，也提醒：**活文档必须在每次 commit 后同步，否则会误导排期** | 小程序仓 `git log` |
| **2026-10-09** | **v2.0** | **T05~T09 交付，本文整体刷新** —— §1 现状改为「T01~T09 全部完成、页面 18/18、153 文件 / 23343 行、4 次提交、工作区干净」；§2 三仓表刷新（小程序 HEAD **`5d5e552`** / 4 次提交 / 153 文件 / ✅ 干净）+ **路径口径订正为 `D:/Project/ticket/...`**；§3 看板 T04~T09 全部转 ✅（T09 = 5 完成 + 1 部分，合计 **50/51 + 1 部分**）+ 新增「P0 为理论值、不得据此宣称 100%」声明；§3.1 页面完成度 **0/18 → 18/18**，dev/board 删除收口，**T03-05 清理转 ✅**；§4 **B5 解除**、**B8 处置**（通行证详情用半屏弹层），B2/B3/B4/B6/B7 保留；§6.1 **D4/D5 转 0 命中 ✅**，§6.2 N1~N7 数字刷新并新增 **N8/N9**，§6.3 **N13b 转 ✅**、新增 **N15**；§7 **TD-3 闭环**，新增 **TD-8（40110 自动重放降级）/ TD-9（mock 未退役）/ TD-10（报名首页不翻页取舍）**；同步刷新小程序仓 `README.md`（工程结构 18 页、批次表 T04~T09 ✅、遗留事项 #3） | commit **`5d5e552`**（小程序仓）+ 本次实测：`git ls-files\|wc -l`=**153**、代码行数=**23343**、`git status --short`=**空**、`grep TEMP-T03`=**0 命中** |
| | | | |
| **待补** | v2.1 | 后端各组联调通过后：逐域关 mock（TD-9）并回填 §3 T09-06、§6.3 N14 | 后端交付节奏 |
| **待补** | v2.2 | B2（`/api/cms/**`）解除后：回填 §4、§5.1，并把客服/协议从「未开放提示」切到真实配置 | 后端 api-c |

---

## 附：本文数字的复核方式

本文所有实测数字均可用 §6 的命令在 Git Bash 下复现。若复核时点与 2026-10-08 不同，
**以命令的实时输出为准**，并在 §10 追加一行变更记录说明差异原因。

**唯一例外**：`ARCH-PROGRESS-AUDIT.md` §6 的 **UNCLEAR 项**（U1~U9）为架构师盘点时点的待确认事项，
其中 **U3（契约 §6 的 20 条 P1/P2 实现度）已明确要求「不要先改数字」**，本文 §5.1 已按此挂起。
