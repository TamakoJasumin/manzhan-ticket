# 小程序开发进度看板（manzhan-miniapp）

> 版本 **v2.2** ｜ 快照日期 **2026-10-09** ｜ 维护者：架构师 高见远（Gao）｜ 文档维护：工程师 Alex
> 性质：**唯一活文档（living document）**。**每次批次交付后必须更新本文**；
> 其余 `docs/*.md`（共 17 份）均为**不可变快照**，**不得引用其数字作为现状**。
> 盘点依据：[`ARCH-PROGRESS-AUDIT-2026-10-08.md`](ARCH-PROGRESS-AUDIT-2026-10-08.md)（架构师实测盘点 v1.0，2026-10-08）｜复核报告：[`QA-DOC-VERIFY-2026-10-08.md`](QA-DOC-VERIFY-2026-10-08.md)
> 复核命令见 [§6](#6-架构纪律-7-条--复核命令)（Git Bash）。
>
> ⚠️ **路径口径订正（v2.1 二次订正，务必先读）**：v2.0 曾把三仓路径订正为 `D:/Project/ticket/...`，
> **该订正是错的** —— 当前实际工作区为 **`F:/ticket`**（Git Bash 下 `/f/ticket`）。
> v2.1 已全部改回 **`F:/ticket/manzhan-miniapp` / `F:/ticket/manzhan-ticket` / `F:/ticket/manzhan-admin-web`**。
> 📌 **教训**（与 §6.1 的 grep 口径陷阱同源）：**订正本身也会过期**。
> 路径、HEAD、计数这类易变量，**落笔前必须复测**，不能引用上一次的结论 —— v2.0 的三仓表就是因为直接
> 抄了上一版的表而 6 项数字全错。§9 的「现行路径一律为 `F:/ticket`」一直是正确的，
> 当初不该被表头的反向订正覆盖。

---

## 1. 一句话现状

> **T01~T09 九批次全部完成**；业务页面完成度 **18 / 18 = 100%**（PRD §7）；
> 工程 **153 个跟踪文件 / 23613 行代码**，**5 次提交**，✅ **工作区干净**（HEAD `f3aea52`）。
> **正式 AppID `wx2c887a8af0ef0996` 已回填并已 commit**（**B5 解除**）。
>
> ### 🆕 v2.2 相对 v2.1 的两处实质变化
> 1. **B2 已解除** —— C 端 `/api/cms/**` 落地（`CmsController` 2 条 GET），**后端阻塞清零**（详见下方与 §4）。
> 2. **三仓工作区全部收敛为干净，且已全部推送** —— v2.1 登记的「两仓未提交」风险已消除：后端 `b652821`（20 提交）、
>    小程序 `f3aea52`（5 提交）、管理端 `abc49f2`（14 提交），三仓已 **push 到 origin/main**（`origin/main..HEAD` 均为 0）。
>
> ### 🆕 v2.1 相对 v2.0 的三处实质变化
> 1. **演示闭环（DEMO-LOOP）已在两个仓库的工作区落地完毕**（尚未 commit）。其中 `config/env.js` 的
>    `useMock` 由「硬编码 `true`」改为**派生值** `MOCK_DEV_ENABLED && isDevelop` ——
>    这意味着**默认值已 equivalent to 「mock 已关闭」**，代码默认走真实后端，
>    develop 下自动进入演示闭环档位。**8 条安全断言已实测全绿**（详见 §3.2）。
> 2. **api-c 从 14 Controller / 43 方法级接口增至 15 / 45** —— 新增 `DemoPayConfirmController`，
>    并补齐 `GET /orders/{id}/pay-status`（API-C-113，原 S3 断点）。**后端引入 V12 迁移**（演示种子）。
> 3. **§6.1 的纪律复核命令存在「自指涉假命中」陷阱**，v2.0 记录的「0 命中」实为**口径失真**，
>    按原命令复核会得到 38 / 14 / 14 / 1 命中。已给出精确口径，见 §6.1。
>
> ✅ **B2 已解除（2026-10-09）** —— C 端 `/api/cms/**` 已实现
> （`CmsController`：`GET /api/cms/config` = API-C-114、`GET /api/cms/agreement` = API-C-115），
> `SecurityConfig` 已放行两条免登录 GET。**后端阻塞清零**：
> api-c 现为 **16 Controller / 47 方法级接口**（见 §6.4 N16/N17）。
> 前端此前的「读接口失败即提示未开放」降级可摘除。
> 其余外部依赖：🟡 **B3** 商户号绑定（仅 `wx.requestPayment` 真机起调）、
> 🟡 **B4** 订阅消息模板 ID（报名提醒入口已按「未配置」降级提示）、
> 🟡 **B7** 通行证「已使用」Tab 数据源口径（前端四态已落地，等后端确认）。
>
> **T09-06 mock 退役：已完成 90%（机制已落地，尚未逐域验证）** —— 见 §7 TD-9。
> 与 v2.0 的「未做」判断不同：**开关面已默认关闭**，剩余工作是「按域轮流验证 + 回收 fixtures 代码」，
> **不再是阻塞项**。

**任务完成度合计：50 / 51 = 98%（另 1 项部分）**（详见 §3；九批次已全部交付，其中 T09 的 1 项为部分完成）。

---

## 2. 三仓状态一览

> 实测时点 **2026-10-09**（**v2.2 逐项复测**）；三仓均为**私有仓库**、分支均为 `main`。
> ⚠️ **本表历史错误记录**：v2.0 版本 6 项数字全错（直接沿用了上一版表格）；v2.1 已复测纠正
> 但**工作区状态已再次过期**，v2.2 再次逐项复测 —— 印证「易变量落笔前必须复测」。
> 📌 **快照口径**：上表为**复测时点的值，不含本次 v2.2 看板文档提交自身**（否则每提交一次文档，数字即失效 —— 自指涉问题）。
> 引用时请以复测时点为准，或重新执行下方命令复测。

| 仓库 | 绝对路径 | 分支 | HEAD sha | 工作区是否干净 | 提交数 | 跟踪文件数 | 最近提交日期 |
|---|---|---|---|---|---:|---:|---|
| 后端 `manzhan-ticket` | `F:/ticket/manzhan-ticket` | `main` | **`b652821`**（v2.1 记 `6ba7370`） | ✅ 干净（演示闭环 + B2 已 commit） | **20** | **531** | 2026-10-09 |
| 管理端 `manzhan-admin-web` | `F:/ticket/manzhan-admin-web` | `main` | **`abc49f2`**（v2.1 记 `db7478c`） | ✅ 干净 | **14** | **198** | 2026-10-09 |
| 小程序 `manzhan-miniapp` | `F:/ticket/manzhan-miniapp` | `main` | **`f3aea52`**（v2.1 记 `5d5e552`） | ✅ 干净（演示闭环已 commit） | **5** | **153** | 2026-10-09 |

> 📌 **管理端文件数 273 → 198 的差额**：主因是 2026-10-08 的模板残留清理
> （删除 11 个模板页面目录 + 5 个 api + `src/mock/` 体系，−76），2026-10-09 又 +1（构建环境自检脚本）。

**📌 六点说明**：
1. **小程序已于 2026-10-08 拆为独立仓**（commit `a6dad87`），**微信原生、无构建步骤**，`miniprogramRoot` = `./`。
   因此 PLAN 附录 A 等历史文档中「仓库根 = `manzhan-ticket`」的单仓口径**已失效**，见 §9。
2. **小程序 5 次提交**：`a6dad87`（T01~T03 建仓）→ `91d5937`（T04 登录 + 我的）→
   `108b7ee`（活动详情 + 模拟支付确认）→ `5d5e552`（T05~T09 业务页面全量落地，55 文件 +8283/−536）→
   **`f3aea52`（演示闭环接入真实后端，支付页改走 pay-status 主动查询）**。
   ⚠️ 业务页面批次**未按任务ID 拆 commit**：`app.json` 的 pages 数组与 `pages/` 文件强耦合，
   拆批会产生「路由已注册但页面文件未加」的不可运行中间态 commit，故按「一次可运行交付」为单位提交。
3. **管理端本次未做进度盘点**（架构师 UNCLEAR-U4：本次聚焦小程序）。表中仅给出仓库基本状态，**不代表其完成度结论**。
4. **B5 已解除**：`project.config.json:6` 的 AppID `wx2c887a8af0ef0996` 随 `5d5e552` 提交。
5. ✅ **三仓工作区均已收敛（v2.2 更新）** —— v2.1 登记的「两仓未提交（后端 demo provider 6 项 + 小程序演示闭环 5 文件）」
   **已由 2026-10-09 的自动提交消除**，演示闭环整条链路已进入版本控制，**不再有「误操作即无声消失」的可追溯性风险**。
6. ✅ **三仓均已推送至 origin/main（v2.2 更新）** —— v2.1 的「本地改动尚未同步」遗留已消除：
   后端 `6ba7370..b652821`、小程序 `5d5e552..f3aea52`、管理端 `db7478c..abc49f2` 均推送成功，
   `git rev-list --count origin/main..HEAD` 三仓均为 **0（无待推送提交）**。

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
| **T09** P1 收尾 | 6 | **5** | **1** | 0 | +4 | 28 | 🟡 **部分**（T09-06 mock 退役：**机制已落地**，剩「逐域验证 + 回收 fixtures」） | `5d5e552` |
| **合计** | **51** | **50** | **1** | **0** | **+18** | 28 | **完成度 ≈98%（50/51 + 1 项部分）** | 5 次提交 |

> ⚠️ **P0 累计口径声明**：上表 P0 列为**理论累计值**（假设「前端 UI 完成 + 后端对应 Controller 已就绪 + mock 已退役」三者同时成立）。
> **当前 mock 开关虽已默认关闭、B2 后端缺口亦已解除，但尚未做脱 mock 全链路回归**，故**不得据此宣称 P0 100% 达成** ——
> 真实达成率须由 QA 在**脱 mock 全链路回归通过**后确认（TD-7 同源问题）。

**状态取值**：🔴 未开工 / 🟡 部分（含阻塞原因）/ ✅ 完成 / ⛔ 卡外部依赖

> 🚨 **数字巧合警告（务必先读）**：§5.1「契约 P0 = **43** 条」与 §6.4 N17「方法级 mapping = **47**」**不是同一个数**，
> 且历史上曾同为 43（v2.0 时点）—— **那正是巧合，现已自然分离，反而更容易误读**。
> - 契约 **43** 条 = **文档侧** `API-CONTRACT-MINIAPP.md` §4 的 **P0 登记条数**
>   （另有 `/api/cms` 2 条 = **API-C-114 / 115**，原列 P1/P2，**v2.2 已实现**）；
> - 方法级 **47** 个 = **代码侧** `manzhan-api-c` 真实接口数（N17，**v2.2 实测**）。
> **二者从未逐条对齐**：代码比已登记契约（P0 43 + CMS 2 = 45）多 2 个
> （一个是**非契约**的 `DemoPayConfirmController`，另一个待对账）。
> 禁止用「代码有 47 个」反推「契约 43 条已 100% 覆盖」，也禁止反推「实现超契约」。
> 真实覆盖率**只能**由 QA 按契约逐条对账得出（TD-7 / §5.1 均为🟡 挂起状态）。

**逐批证据摘要**：
- **T01 ✅**：`config/env.js` 136 行；`utils/{format,idgen,emitter,ui,api-error}.js`；`constants/{codes,enums}.js`；`app.json` tabBar 三项已改「购票/报名/我的」；`pages/mine` 已不存在；`project.config.json:6` = `wx2c887a8af0ef0996`（T01-06 已完成）。
- **T02 ✅**：`utils/request.js` 单飞续期；`services/` **15** 个服务文件；`services/mock/fixtures/` **11** 组 + `mock/index.js`；
  ⚠️ **v2.1 订正**：原记「`config/env.js:108 useMock=true`」**已失效** —— 该行现为 `const MOCK_DEV_ENABLED = false`，
  `useMock` 已是派生值（见 §3.2）。
- **T03 ✅**：组件 **6** 个（`auth-sheet`/`countdown`/`empty-state`/`list-footer`/`price`/`skeleton`）+ `assets.js`；behaviors **4/4**（`summary-tabs.js` **262 行**已补做，QA 三轮复验 R3 46/46 判定 NoOne）。
- **T04~T09 ✅（v2.1 刷新，原为 🔴 已过期）**：`pages/auth/login`（286 行）、`components/avatar-nickname`、`pages/user/index.js`（589 行）、
  `pages/index/index.wxml`（四宫格 + 列表）、`pages/signup/index.wxml`（报名闭环）**全部落地**，
  随 `91d5937` / `108b7ee` / `5d5e552` 交付。**18 页四件套实测 0 缺失**（N8）。

### 3.1 页面完成度（对齐 PRD §7 的 18 页）

| 状态 | 页数 | 页面 |
|---|---:|---|
| ✅ 正式实现（承载 PRD 关键元素） | **16** | `index/index`、`signup/index`、`signup/records`、`user/index`、`auth/login`、`event/detail`、`cart/index`、`pay/result`、`ticket/list`、`ticket/detail`、`order/list`、`order/detail`、`realname/index`、`pass/list`、`redeem/index`、`transfer/index` |
| ⬜ 占位（设计如此，非未完成） | **2** | `event/message`（U9 决策：留言板内嵌详情页，本页仅作深链转发）、`coupon/list`（T09-02：契约 C-106 字段未展开，定位即「入口 + 未开放占位」） |
| ⚠️ 临时演示页 | **0** | ~~`pages/dev/board`~~ ✅ **已删除**（四件套 + `app.json` 路由，随 `5d5e552`） |

**页面完成率 = 18 / 18 = 100%**（`app.json` 注册的 18 页四件套齐全，实测 0 缺失）。

> 📌 **T03-05 清理状态：✅ 已收口（2026-10-09）**。
> `grep -rn "mockScene" pages/` → **0 命中**（仅 `services/` 内正常引用 `env.mockScene`）。
> 该动作原登记为 TD-3（PLAN §3.5 T05-01 覆盖缺口），现已闭环。
> ⚠️ **复核提醒（v2.1 修正，重要）**：若按**全仓** `grep -rn TEMP-T03`（含 `README.md`）会命中历史说明文字。
> v2.0 曾据此写「代码目录口径 0 命中」，**但该结论本身也站不住** —— v2.1 实测
> `grep -rn "TEMP-T03" pages/ components/ services/ utils/ behaviors/ app.js` = **1 命中**，
> 位于 `pages/index/index.js:17` 的**注释**（描述「dev/board 已删除」），是**自指涉文本**而非残留代码。
> **真正的 0 命中口径见 §6.1**，不要再用裸 grep 判定此类纪律。

### 3.2 🆕 演示闭环安全隔离 —— 实测验证（v2.1 新增）

> 这组验证是 v2.1 的**核心新增证据**。此前 `config/env.js` 只在**注释里声称**
> 「release 包结构上不可能吃 mock / 起模拟支付」，从未被实测。本次用仓库外探针
> （`os.tmpdir()`，**不落进小程序仓** —— 该仓 `packOptions.ignore` 为空，仓内任何文件都会进主包）
> 打桩 `wx.getAccountInfoSync().miniProgram.envVersion`，逐档位实测。

**矩阵 A：默认配置（`MOCK_DEV_ENABLED = false`）**

| envVersion | isDevelop | useMock | simulatePay | 运行档位 |
|---|---|---|---|---|
| `develop` | `true` | **`false`** | **`true`** | 演示闭环 |
| `trial` | `false` | `false` | `false` | 真实后端联调 |
| `release` | `false` | `false` | `false` | 真实后端联调 |

**矩阵 B：篡改场景（把 `MOCK_DEV_ENABLED` 强行改成 `true`，模拟「发版前忘了改回来」）**

| envVersion | useMock | simulatePay | 结论 |
|---|---|---|---|
| `develop` | `true` | `false` | 开关生效（可脱离后端调 UI）；`simulatePay` 被强制 `false`，**禁止组合生效** |
| `trial` | **`false`** | `false` | ✅ 开关**无效** |
| `release` | **`false`** | `false` | ✅ 开关**无效** —— **文档声称的安全保证被实测证实** |

**8 条断言全绿**：

| # | 断言 | 结果 |
|---|---|---|
| 1 | release 包 `useMock=false`（不吃 mock） | ✅ |
| 2 | release 包 `simulatePay=false`（无模拟支付） | ✅ |
| 3 | trial 包 `simulatePay=false` | ✅ |
| 4 | develop 默认即演示闭环（`simulatePay=true`） | ✅ |
| 5 | `MOCK_DEV_ENABLED` 已导出 | ✅ |
| 6 | **篡改后** release 仍 `useMock=false` | ✅ |
| 7 | **篡改后** trial 仍 `useMock=false` | ✅ |
| 8 | **篡改后** develop+mock 下 `simulatePay` 被强制 `false` | ✅ |

> 🎯 **结论**：演示闭环的隔离**不依赖人工纪律**，而是结构性保证 ——
> `envVersion` 由微信宿主注入、业务代码既不能伪造也无需维护。
> 这使「发版前记得关开关」这一失败模式**从根上被消除**（与 `useMock` 原有的
> 「默认值 == 危险值」隐患恰好相反）。**该结论已从「注释声称」升级为「实测证据」。**

> ⚠️ **同时暴露的缺口（已在本次修复）**：`config/env.js` 导出的 `inspectRuntimeMode()`
> **原本无人调用**（纯死代码），开发者无法在 Console 看到当前档位。
> 本次已在 `app.js#onLaunch` 接线（并补齐 `globalData.env.simulatePay` 快照），
> 启动时按档位打印 `[manzhan] 运行档位：…`（mock 档走 `console.warn` 提请注意）。
> **该改动已随 `f3aea52` 提交**（v2.2 复测：`git status --short` 为空）。

---

## 4. 阻塞项登记

| ID | 阻塞项 | 卡住哪些任务 | 类型 | 责任人 | 状态 | 解除条件 | 登记日期 |
|---|---|---|---|---|---|---|---|
| **B2** | ✅ **已解除** —— `API-C-114`（`GET /api/cms/config`）、`API-C-115`（`GET /api/cms/agreement`）均已实现：新增 `manzhan-api-c/.../controller/CmsController.java` + `dto/cms/AgreementVo.java` + domain 侧 `cms/{entity,mapper,service}`；`SecurityConfig` 已放行两条免登录 GET | **T09-04** 联系客服与协议 | 后端 | **后端** | ✅ **已解除**（2026-10-09） | 实测 `grep -rn "/api/cms" manzhan-api-c/src/main/java` ≥1 命中；契约 114/115 与实现逐条对齐 | 2026-10-09 |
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
| ✅ **BE-3** | api-c 接口组为空（零 mapping / 零 Controller） | 卡各批脱 mock | **14 Controller / 43 个方法级接口**（另有 14 条类级前缀，宽口径 57）（X-1 风险解除）｜**v2.1 已增至 15 / 45，v2.2 增至 16 / 47**（见 N16/N17） | 2026-10-08 |
| ✅ **B1** | **前端漏项 `behaviors/summary-tabs.js`**（T03-04 要求 4 个 behaviors，实交 3 个） | 卡 T04-04 三分组卡与状态角标 | `behaviors/summary-tabs.js` **262 行**已建；`ls behaviors/` = **4 个文件**；**代码目录** grep `summary-tabs` 命中。QA **三轮**复验：R1 **31/31** 判 Engineer（`hideWhenZero` 命名误导 + 3 项 P2）→ R2 **29/30** 判 Engineer（**P1：`created` 写进 `methods`，真机永不执行**）→ R3 **46/46 全绿、判定 NoOne（0 P0/P1/P2）**。⚠️ 字段名最终为 **`alwaysHideBadge`**（非 `hideWhenZero`，破坏性改名无兼容别名）；⚠️ **仍未 commit**（`?? behaviors/summary-tabs.js`） | 2026-10-08 |

---

## 5. 后端就绪度对照

### 5.1 接口覆盖

| 契约分组 | 契约条数 | 已实现 | 缺口 | 备注 |
|---|---:|---:|---:|---|
| **§4 P0 接口** | **43** | ⚪ **逐条对账未做** | ⚪ **待对账** | ⚪ **待对账** —— ⚠️ **v2.2 更新**：代码侧方法级 mapping 已增至 **47**（N17）。**两个 43 的巧合已自然分离**。但**对账结论不变且更紧迫**：以已登记契约（P0 43 + CMS 2 = 45）为基准，代码**多出 2 个**（1 个是**非契约**的 `DemoPayConfirm`，另 1 个待查）。**二者从未逐条对齐，禁止互相套用**；覆盖率以 QA 逐条对账结论为准（TD-7） |
| **§6 P1/P2 接口** | **20** | 🟡 **待 QA 逐条对账** | 🟡 待定 | ⚠️ `IMPLEMENTATION-GAP-AUDIT.md:93` 记「20 条全部缺失」**已挂起**，须由 QA 按契约 §6 逐条复核后再更新，**不要先改数字** |
| **`/api/cms/*`（P1）** | **2**（`API-C-114`/`115`） | **2** | **0** | ✅ 已实现（`CmsController`，免登录只读）；**B2 已解除** |
| **C 端合计（实测）** | — | **16 Controller / 47 个方法级接口**（+16 类级前缀，宽口径 63） | 0 | **47 为方法级真实接口数**（v2.2 实测；v2.1 为 45、v2.0 为 43）；另有 16 条类级 `@RequestMapping` 仅为路径前缀、不计入接口数。⚠️ 原「57 含 P0 + P1/P2」表述**不成立** —— P1/P2 中仅 `/api/cms` 2 条（API-C-114/115）已于 **v2.2 实现**，其余 P1/P2 仍 **0 条实现**。⚠️ **47 中的 `DemoPayConfirmController` 非契约接口**（演示闭环专用），对账时须单列 |

**Controller 清单（16 个，2026-10-09 实测）**：
`AuthController`、`CartController`、`CmsController`★、`DemoPayConfirmController`（非契约）、`EventBrowseController`、`FileController`、`MessageController`、`OrderController`、`PassController`、`PayNotifyController`、`RealnameController`、`RefundController`、`SignupController`、`TicketController`、`TransferController`、`UserController`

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
| **`/api/cms/config`、`/api/cms/agreement`** | GET | ✅ **已放行且已实现** | API-C-114 / 115 —— B2 已解除 |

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

**Flyway 迁移版本**：已至 **V12**（`V11__p1_marketing_cms_tables_and_perms.sql` 建 cms 表；**V12 为演示闭环种子**，由 `ed84f01` 引入）。✅ **C 端接口层已于 2026-10-09 补齐（B2 解除）**。
> 📌 **纪律核对**：V12 的引入方式**符合**「V1~V11 严禁改动、缺列只能新增 V12+」的既定纪律（新增文件，未改历史迁移）。

---

## 6. 架构纪律 7 条 + 复核命令

> 全部命令在 **Git Bash** 下执行。小程序命令在 `/f/ticket/manzhan-miniapp`，后端命令在 `/f/ticket/manzhan-ticket`。

### 6.1 纪律复核（小程序侧）

> 🚨🚨 **口径陷阱警告（v2.1 新增，先读再执行）** —— **本节 v2.0 的命令会给出「假命中」，请务必用下表的新命令。**
>
> **问题**：每个业务页的文件头注释里都写了一句纪律自述，形如
> `* - ❌ 不出现 \`wx.request\` / \`utils/request\` / \`'/api'\` 字面量；`（14 个页面都有）。
> 这些**自述文本本身**会被原来那几条裸 `grep` 命中 —— 于是「纪律的自述」伪装成了「纪律的违反」。
>
> **实测对比（v2.1，2026-10-09）** —— 统一过滤器 `FILTER` = `grep -vE '❌|^[^:]+:[0-9]+:[[:space:]]*\*'`（剔除注释行）：
>
> | 检查项 | v2.0 命令（**失真的**） | 失真命中 | 其中真违规 | v2.1 精确命令（**+ 统一 FILTER**） | 精确命中 |
> |---|---|---|---:|---|---:|
> | D1 | `grep -rn "wx.request" pages/` | 38 | **0** | `grep -rnE "wx\.request\s*\(" pages/` | **0** |
> | D2 | `grep -rn "utils/request" pages/` | 14 | **0** | `grep -rnE "require\([^)]*utils/request'\)" pages/` | **0** |
> | D3 | `grep -rnE "'/api" pages/` | 14 | **0** | `grep -rnE "['\"]/api" pages/` | **0** |
> | D4 | `grep -rn "TEMP-T03" <代码目录>` | 1 | **0** | `grep -rn "TEMP-T03" <代码目录>` | **0** |
>
> ⚠️ **D2 必须带 FILTER（v2.1 自我纠正）**：`pages/cart/index.js:16` 的注释里写的是**完整形式**
> `require('utils/request')`（不像其他 13 个页面用简写 `utils/request`），因此**仅换正则会漏掉它**，
> 命令会输出 **1 命中**。这正是「修了一条命令却引入新假阳性」的实例 ——
> **本节所有 D 类命令必须统一追加 FILTER**，不要逐条手写例外。
>
> **D1 的 38 命中构成**（v2.1 实测 `grep -rnoE "wx\.request[A-Za-z]*" pages/ | sort | uniq -c`）：
> `wx.request` 28（**全部是注释文本**）+ `wx.requestPayment` 6 + `wx.requestSubscribeMessage` 4。
> ⚠️ **注意后两者的前缀误匹配**：「裸 `wx.request`」零命中，但 `wx.requestPayment` 是**支付必需 API**、
> `wx.requestSubscribeMessage` 是**订阅消息必需 API**，两者都**不是违规** —— 用 `wx.request` 这个子串去卡，
> 会把**合规的支付/订阅调用一起判为违规**。这正是「裸调用」必须写成 `wx\.request\s*\(` 的原因。
>
> 🎯 **教训（与表头的路径订正同源）**：**「0 命中」可能是「命令错了」而不是「纪律守住了」。**
> 凡是用裸子串做红线门禁，**必须先验证「故意违规时能命中」**（正向对照），
> 否则门禁会退化成一句安慰。本表命令已做过**双向对照**（v2.1 实测）：
> - **正向**：植入 4 类违规 → **4/4 全部命中**（门禁有效）；
> - **反向**：植入合规的 `wx.requestPayment` / `wx.requestSubscribeMessage` → **0 误判**。

**统一过滤器（本节所有 D 类命令通用）**：

```bash
# 追加在每条 grep 之后，用于剔除「纪律自述注释行」带来的假命中
grep -vE '❌|^[^:]+:[0-9]+:[[:space:]]*\*'
```

| # | 纪律 | 检查命令（v2.1 精确口径 + FILTER） | 期望 | 2026-10-09 实测 | 结论 |
|---|---|---|---|---|---|
| **D1** | 🔴【红线】页面不得出现原生 `wx.request`，必须走统一网络层 | `grep -rnE "wx\.request\s*\(" pages/ \| FILTER` | 0 命中 | **0 命中**（裸调用；`requestPayment`/`requestSubscribeMessage` 不计） | ✅ **通过** |
| **D2** | 🔴【红线】页面不得直接 require 网络层（只准依赖 `services/`） | `grep -rnE "require\([^)]*utils/request'\)" pages/ \| FILTER` | 0 命中 | **0 命中**（无 FILTER 会得 1 假命中，见上） | ✅ **通过** |
| **D3** | 🔴【红线】URL 字面量只准出现在 `services/` | `grep -rnE "['\"]/api" pages/ \| FILTER` | 0 命中 | **0 命中**（14 命中全为注释自述） | ✅ **通过** |
| **D4** | 🟠【临时页】`TEMP-T03` 标记不得残留 | `grep -rn "TEMP-T03" pages/ components/ services/ utils/ behaviors/ app.js \| FILTER` | 0 命中 | **0 命中**（1 命中为 `pages/index/index.js:17` 注释） | ✅ **通过** |
| **D5** | 🟠【临时页】`mockScene` 不得残留在 `pages/` | `grep -rn "mockScene" pages/ \| FILTER` | 0 命中 | **0 命中**（仅 `services/` 内正常引用 `env.mockScene`） | ✅ **通过** |
| **D6** | 【金额出口唯一】`/100` 与 `toFixed` 只准出现在 `utils/format.js` | `grep -n "value / 100" utils/format.js` | 1 命中（`fen2yuan`） | **1 命中**（`countdown` 的 `/1000` 为时间换算，合规） | ✅ **通过** |
| **D7** | 【样式纪律】WXSS 禁 SCSS 嵌套 `&-` | `grep -rn "^\s*&-" --include="*.wxss" .` | 0 命中 | **0 命中** | ✅ **通过** |

> ⚠️ **FILTER 的局限（诚实声明）**：它依赖「自述行带 `❌`」或「行首是 JSDoc 的 `*`」两个特征。
> 若日后有人在**非注释**位置写下这些词（如字符串常量、日志文案），**会被误判为违规** —— 这属于保守失败（宁多报不漏报），可接受。
> 反之，若纪律自述改成**不带 `❌` 的行尾注释**，FILTER 会失效 → **需同步更新 FILTER**。
> **判断 FILTER 是否仍有效的快捷方式**：`grep -rn "wx.request" pages/` 的命中数应 **> 0**（说明自述还在、被正确剔除）；若为 0，可能是自述被删了、也可能是命令又坏了。

**补充纪律 D8（框架纯净）**：`grep -rniE "taro\|uni-app\|@tarojs\|dcloudio" . | grep -vE "^\./README\.md"`
→ **0 命中**，无 Taro/uni-app 污染。✅ **通过**

### 6.2 文件与规模计数

> 实测时点 **2026-10-09**（commit **`f3aea52`** 之后，**v2.2 复测，工作区干净**）。

| # | 项 | 命令 | 期望 | 实测 | 结论 |
|---|---|---|---|---:|---|
| N1 | 跟踪文件总数 | `git ls-files \| wc -l` | — | **153**（演示闭环改动均为改现有文件，不增文件数） | ✅ |
| N2 | 代码行数（js+json+wxml+wxss，不含 README） | `find . -type f \( -name "*.js" -o -name "*.json" -o -name "*.wxml" -o -name "*.wxss" \) -not -path "./.git/*" -exec cat {} + \| wc -l` | — | **23613**（已全部 commit；v2.0 记 23343，**+270 = 演示闭环 + `app.js` 接线**） | ✅ |
| N3 | 提交数 / HEAD | `git log --oneline \| wc -l && git log --oneline -1` | — | **5 次 / `f3aea52`** | ✅ |
| N4 | 工作区干净 | `git status --short` | 空 | ✅ **空（已收敛）** —— v2.1 曾 5 文件（`app.js`/`config/env.js`/`pages/pay/result.{js,wxml,wxss}`），已随 `f3aea52` 提交 | ✅ **已提交** |
| N5 | 分层文件数 | `for d in behaviors components config constants pages services utils; do printf "%-12s %s\n" "$d" "$(find $d -type f \| wc -l)"; done` | behaviors 4 | **behaviors 4 / components 33 / config 1 / constants 2 / pages 72 / services 27 / utils 7** | ✅ **全绿** |
| N6 | services 服务文件 | `ls services/*.js \| wc -l` | 15 | **15** | ✅ |
| N7 | mock fixtures 组数 | `ls services/mock/fixtures/*.js \| wc -l` | 11 | **11** | ✅ |
| N8 | 页面四件套齐全（18 页） | 逐个 `ls pages/.../{js,json,wxml,wxss}` | 0 缺失 | **0 缺失** | ✅ |
| N9 | wxml 绑定方法均已定义 | 静态对账（方法名 ↔ 同名 js） | 0 未定义 | **0 未定义** | ✅ |
| N10 | 🆕 mock 分支残留量 | `grep -rn "useMock" services/*.js \| wc -l` | TD-9 第二步待清 | **79 处**，分布在**全部 15 个** service 文件 | 🟡 见 TD-9 / §8.3 纪律订正 |

> 📌 **N2 时点说明（v2.2 刷新）**：**23613** 行为 **2026-10-09（演示闭环已 commit 后）**快照；
> 不含演示闭环改动则为 **23343**（v2.0 值）；再往前 2026-10-08 为 **8008** 行（T03 补做 `summary-tabs.js` 后）。
> **引用时务必注明时点** —— 本表三个数字（8008 / 23343 / 23613）分别对应三个不同时点，混用即失真。

### 6.3 底座就绪度

| # | 项 | 命令 | 期望 | 实测 | 结论 |
|---|---|---|---|---|---|
| N13 | 正式 AppID | `grep -n '"appid"' project.config.json` | wx 开头 32 位 | **`:6 "appid": "wx2c887a8af0ef0996"`** | 🟢 **已回填** |
| N13b | AppID 回填是否已提交 | `git status --short project.config.json` | 空输出 | ✅ **空输出**（随 `5d5e552` 提交） | 🟢 **B5 已解除** |
| N13c | README 口径是否跟上 | `grep -n "touristappid\|等运营提供" README.md` | 0 命中 | **0 命中**（已同步） | ✅ |
| N14 | mock 开关现状 | `grep -n "MOCK_DEV_ENABLED\|^const useMock\|^const simulatePay" config/env.js` | v2.0：恒为 true；**v2.1：应为派生值** | **`MOCK_DEV_ENABLED=false`、`useMock = MOCK_DEV_ENABLED && isDevelop`（⇒ 默认 false）、`simulatePay = !useMock && isDevelop`（⇒ develop 下 true）** | 🟢 **机制已落地（T09-06 主体完成，见 §3.2）** |
| N12 | `pages/mine` 是否残留 | `ls pages/mine 2>/dev/null \|\| echo "✅ 已不存在"` | 不存在 | **✅ 已不存在**（T01-02 收口） | ✅ |
| N15 | `pages/dev/board` 是否残留 | `ls pages/dev 2>/dev/null \|\| echo "✅ 已不存在"` | 不存在 | **✅ 已不存在**（T05 收口，TD-3 闭环） | ✅ |
| N23 | 🆕 `inspectRuntimeMode` 是否已接线 | `grep -n "inspectRuntimeMode" app.js config/env.js` | 两文件均命中 | **`app.js:169` 调用 + `config/env.js` 定义并导出**（**v2.1 本次修复：此前是死代码**） | ✅ **已接线** |

### 6.4 后端就绪度（`F:/ticket/manzhan-ticket`）

| # | 项 | 命令 | 期望 | 实测 | 结论 |
|---|---|---|---|---:|---|
| N16 | C 端 Controller 数 | `ls manzhan-api-c/src/main/java/com/manzhan/api/miniapp/controller/*.java \| wc -l` | v2.0：14 ／ v2.1：15 ／ **v2.2 实测** | **16**（新增 `DemoPayConfirmController`〔非契约〕+ `CmsController`〔契约 114/115〕） | ✅ |
| N17 | **方法级** mapping（= 真实接口数） | `grep -rE "^\s+@(Get\|Post\|Put\|Delete\|Patch)Mapping" manzhan-api-c/.../controller/ \| wc -l` | v2.0：43 ／ v2.1：45 ／ **v2.2 实测** | **47**（+2 = CMS 的 114/115） | ✅ |
| N17b | **类级** `@RequestMapping`（= 路径前缀，**不计入接口数**） | `grep -rE "^\s*@RequestMapping" manzhan-api-c/.../controller/ \| wc -l` | 14 | **16**（随新 Controller +1） | ✅ |
| N17c | 宽口径合计（N17 + N17b，历史口径） | （N17 + N17b 手工相加） | v2.0：57 | **60** | ⚠️ 仅供追溯，**勿作接口数引用** |
| N18 | api-c java 总数 | `find manzhan-api-c -name "*.java" \| wc -l` | 88 | **88** | ✅ |
| N19 | BE-1 游客白名单 | `sed -n '85,105p' manzhan-api-c/.../config/SecurityConfig.java` | 6 条 GET | **6 条 GET 已放行** | 🟢 **BE-1 解除** |
| N20 | BE-2 领域四实体 | `find manzhan-domain -name "Cart*.java" -o -name "CartItem*.java" -o -name "Pass.java" -o -name "PassApply.java"` | **有输出** | **11 个文件有输出** | 🟢 **BE-2 解除** |
| N21 | BE-5 C 端 cms | `grep -rn "/api/cms" --include="*.java" manzhan-api-c/src/main/java` | v2.0：0 命中 = 卡点 | **≥1 命中**（`CmsController` + `SecurityConfig` 放行） | 🟢 **B2 已解除** |
| N22 | Flyway 迁移版本 | `find . -path "*db/migration*" -name "V*.sql" \| sed 's\|.*/\|\|' \| sort -uV \| tail -3` | 至 V11 | **至 V12**（`ed84f01` 引入 V12 演示种子 —— 遵守「V1~V11 禁改、缺列只能新增 V12+」既定纪律） | ✅ |
| N25 | 🆕 `pay-status` 断点是否补齐 | `grep -rn "pay-status" --include="*.java" manzhan-api-c/src/main/java` | v2.0：0 命中（S3 断点） | **2 命中**（`OrderController:261` + `dto/order/PayStatusVo.java`） | 🟢 **已补齐** |
| N24 | 残留旧盘符 `D:/Project` | `grep -rn "D:/Project" *.md` | 0 命中 | ⚠️ **本文 v2.0 自身曾含 4 处**（表头、§2 表、§6 标题），**v2.1 已全部清除** | ✅ 已订正 |

---

## 7. 遗留技术债登记

| ID | 描述 | 来源报告 | 影响面 | 计划闭环批次 | 状态 |
|---|---|---|---|---|---|
| **TD-1** | ~~`behaviors/summary-tabs.js` 漏项（T03-04 要求 4 个，实交 3 个）~~ | [`MINIAPP-T03-VERIFICATION.md`](MINIAPP-T03-VERIFICATION.md) §九 | ~~T04-04 卡住~~ | ✅ **已闭环（2026-10-08）** —— 262 行已补做，QA 三轮复验 R3 46/46 判定 NoOne | 🟢 **已闭环**（B1 同步解除，⚠️ 未 commit） |
| **TD-2** | `need-login.js#onAuthSheetSuccess` 的 `afterAuthSuccess` 钩子在无 pending 动作的伪 success 下也会触发（实测不可达路径，防御性缺口） | T03-V §五 遗留项 1 | T04+ 接入 `need-login` 的页面 | T04 首个业务页接入时顺手收口（1 行） | 🟡 已知，不阻塞 |
| **TD-3** | **PLAN §3.5 T05-01/02「修改文件」列原不含 `pages/dev/board`** —— 按 PLAN 逐条执行 T05 不会有任何任务触发删除，演示页将永久残留进正式包 | `ARCH-PROGRESS-AUDIT.md` §1.3 | 正式包体积与 `/100` 纪律 | ✅ **已闭环（2026-10-09）** —— 四件套删除 + `app.json` 路由移除，随 `5d5e552` | 🟢 **已闭环** |
| **TD-8** | **40110 实名门槛只做「回跳 + 提示」，未做完全自动重放原动作** —— 自动重放要求每个来源页注册「动作名 → 处理函数」，而 40110 可能发生在任意购票/退款/通行证场景，逐一注册会让动作表腐化 | 本次交付（T06-02） | 购票/退款/通行证被实名门槛打断后的连续性 | 后端确认高频场景后，针对 2~3 个高频页补注册（不追求全覆盖） | 🟡 **已知取舍**，理由已写进 `pages/realname/index.js#_afterAddSuccess` 注释 |
| **TD-9** | **mock 退役（T09-06）** —— ⚠️ **v2.1 状态更新**：v2.0 记「`useMock` 仍为 true / 未做」**已过期**。现 `useMock` 已是派生值 `MOCK_DEV_ENABLED && isDevelop`，**默认即关闭**（走真实后端），develop 下自动进演示闭环 | 本次交付（T09-06）+ v2.1 复测 | 全部页面的真实联调 | ① **逐域跑一次真实回归**（§8.3 四轮，不允许「说关了其实没关」）；② 回归通过后回收 `services/mock/` + 各 `services/*.js` 的 79 处 `env.useMock` 分支 | 🟡 **机制已落地，待逐域验证**（**已非阻塞项**） |
| **TD-11** | 🆕 **纪律门禁的「自指涉假命中」** —— 14 个页面头注释都写了纪律自述（`❌ 不出现 \`wx.request\`/…`），**自述文本本身会被裸 grep 命中**，导致 §6.1 原命令输出 38/14/14/1 命中，**看似违规遍地、实则 0 违规**。反向危害更大：后人见「命中一堆」会以为门禁坏了而弃用，或见「0 命中」而**误以为门禁有效**（实际是命令失效） | v2.1 本次复测发现 | **全部红线纪律的可验证性** | ✅ **已处置（2026-10-09）** —— §6.1 换成精确口径（`wx\.request\s*\(` + 统一注释过滤 `grep -vE '❌\|^[^:]+:[0-9]+:[[:space:]]*\*'`），**并已做正向/反向对照**：故意植入 4 类违规 → 4/4 均能命中；植入合规的 `wx.requestPayment`/`requestSubscribeMessage` → **0 误判** | 🟢 **已闭环** |
| **TD-12** | 🆕 **`config/env.js#inspectRuntimeMode` 是死代码** —— 已定义并导出，但**全仓无人调用**，开发者无法在 Console 看到当前档位，「页面全是假数据」时需翻源码排查 | v2.1 本次复测发现 | 开发期诊断效率 | ✅ **已修复（2026-10-09）** —— `app.js#onLaunch` 接线按档位打印（mock 档走 `console.warn`），并补齐 `globalData.env.simulatePay` 快照。**已随 `f3aea52` 提交** | 🟢 **已闭环** |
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
| T09 | 🟢 **BE-5 C 端 cms（B2 已解除）**；🟡 订阅模板 ID（B4）**仅 T09-05 需要** | 🟡 部分待外部 |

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

> ⚠️ **纪律（v2.1 订正）**：v2.0 写「`grep -rn useMock services/` 的结果必须与登记表一致」——
> **该断言在 v2.1 已不成立**：`useMock` 现在是**派生值**而非人工开关，
> `services/*.js` 里那 **79 处 `env.useMock` 分支仍全部存在**（只是默认不生效）。
> ⇒ **脱 mock 的真实口径应改为「该域回归是否在真实后端下通过」，而不是 grep 某个开关的值。**
> 这也意味着 **TD-9 的剩余工作有两步**（见 §7）：先验回归，**再回收代码**；只做前者会让
> `services/` 永久带着一层永不执行的 mock 分支（体积与可读性双重负担）。

**并行支线（不阻塞主线）**
- 🟡 **B3**：确认 AppID 已绑商户号 → 才能真机验证 `wx.requestPayment`（当前走 `env.simulatePay` 演示态）；
- 🟡 **B4**：产品提供订阅消息模板 ID → 填入 `pages/signup/index.js#SUBSCRIBE_TMPL_IDS`（当前为空数组，入口降级为「暂未开放」提示）；
- 🟡 **B7**：确认通行证「已使用」Tab 数据源 → 只改 `constants/enums.js#PASS_TABS`；
- 🟡 **B6**：UI 稿（tabBar 图标）与主色冻结 → 主色已抽为 CSS 变量，换色只改 `app.wxss` 一处 + `app.json` 的 `tabBar.selectedColor`。

### 8.4 🆕 立即可执行的工作清单（v2.1 新增，v2.2 刷新）

> 回答「除了等外部依赖，现在还能干什么」。**按「是否被外部卡住」「是否可独立验证」排序**，
> 全部为**前端/后端自身可完成、无需等运营或产品**的项。

| 优先级 | 工作 | 依据 | 是否被外部卡 | 可独立验证 |
|---|---|---|---|---|
| ~~**P0**~~ ✅ | ~~提交两仓未提交改动~~ —— **已于 2026-10-09 完成**：后端演示闭环 + B2（`b652821`）、小程序演示闭环（`f3aea52`）均已 commit，三仓工作区干净 | §2 说明 5 —— 原风险「演示闭环只活在工作区」**已消除** | ✅ **已完成** | ✅ `git status --short` 三仓均为空 |
| ~~**P0**~~ ✅ | ~~推送三仓到 origin~~ —— **已完成（2026-10-09，网络恢复后）**：后端 `6ba7370..b652821`、小程序 `5d5e552..f3aea52`、管理端 `db7478c..abc49f2` 推送成功 | §2 说明 6 | ✅ **已完成** | ✅ `git rev-list --count origin/main..HEAD` 三仓均为 0 |
| ~~**P0**~~ ✅ | ~~解除 B2：实现 api-c 的 C 端 `CmsController`~~ —— **已于 2026-10-09 完成**：2 条 GET（`API-C-114` config、`API-C-115` agreement）+ `SecurityConfig` 放行，实测 N21 已 ≥1 命中，**8 项启动期实机验证全通过** | §4 B2 / §5.1 / N21 | ✅ **已完成** | ✅ 后端阻塞清零；下一步可摘除前端「未开放」降级 |
| **P1** | **契约逐条对账（TD-7）** —— 现代码 **47** 方法级 vs 已登记契约（P0 43 + CMS 2 = 45），**差 2 个待解释**（1 个是 `DemoPayConfirm`，另 1 个待查） | §3 数字巧合警告 / §5.1 / TD-7 | ❌ 不卡 | ✅ 产出「契约条目 ↔ 实现方法」对照表 |
| **P1** | **摘除前端「CMS 未开放」降级提示** —— B2 已解除，C 端 `/api/cms/**` 可用 | §4 B2 / N21 | ❌ 不卡 | ✅ 客服/协议页走真实配置 |
| **P1** | **逐域脱 mock 真实回归** —— §8.3 四轮；每轮跑该域页面并在真实后端下走通 | §8.3 / TD-9 | 🟡 第 3 轮需 B3（支付起调）；1/2/4 轮不卡 | ✅ 每轮可独立跑 |
| **P2** | **TD-2 / TD-4 / TD-5 的「1 行注释」收口** —— 均为当日可清的存量小债 | §7 | ❌ 不卡 | ✅ 改动极小 |
| **P2** | **`Services` mock 分支回收（TD-9 第二步）** —— 需在 P1 各域回归**通过之后**再做 | §7 TD-9 / §8.3 纪律订正 | ❌ 不卡 | ✅ 删除后跑该域回归 |
| — | B3 / B4 / B6 / B7 | §4 | ✅ **卡外部** | — |

> 🎯 **建议执行顺序**：`P1 对账` → `P1 摘降级` → `P1 逐域回归` → `P2 清债`。
> **三条原 P0 均已闭环**（提交两仓 → 解 B2 → 推送三仓）；其余全部为**输入最小、可直接推进**的项。

---

## 9. 文档地图与快照状态

> **规则**：**只有本文是活文档**；其余均为**不可变快照**，**不得引用其数字作为现状**。

| 文档 | 版本 | 日期 | 性质 | 可否引为现状 | 批注块日期 |
|---|---|---|---|---|---|
| **`MINIAPP-PROGRESS-STATUS.md`（本文）** | **v2.2** | **2026-10-09** | 🟢 **活文档** | ✅ **唯一权威现状** | — |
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
> ⚠️ **v2.1 补记**：v2.0 的**本文自身**（活文档）也曾错误采用 `D:/Project/ticket/...`，
> 这比历史快照的问题更严重 —— 活文档是唯一被允许引为现状的来源，一旦它写错，**下游会整体跟着错**。
> v2.1 已清除本文内全部 `D:/Project` 残留（N24 已由「仅历史快照内保留」改为「本文自身已订正」）。

---

## 10. 变更记录

| 日期 | 版本 | 变更 | 依据 |
|---|---|---|---|
| 2026-10-08 | **v1.0** | **本文建立** —— 作为唯一活文档，汇总三仓状态、批次完成度 15/51、8 条阻塞项、后端就绪度、7 条架构纪律、7 条技术债、DoR 与文档地图 | `ARCH-PROGRESS-AUDIT.md`（架构师实测盘点 v1.0）+ 本次文档治理批次 |
| 2026-10-08 | v1.0 | 同步更新 6 份既有文档：`MINIAPP-IMPLEMENTATION-PLAN.md`（附录 A 双仓口径 + T05-01 补清理动作 + BE-1/BE-2/AppID 订正）、`IMPLEMENTATION-GAP-AUDIT.md`（批注块 + 88 java + 四实体解除）、`MINIAPP-FRONTEND-AUDIT.md`（状态声明块）、`KICKOFF-ASSESSMENT.md`（2026-10-08 批注块）、`MINIAPP-ARCHITECTURE-REVIEW.md`（时效标注）、T01/T02/T03-V（归档标注，T03-V 加 §九 补记） | 同上 |
| 2026-10-08 | v1.0 | 同步 `manzhan-miniapp/README.md` 的 AppID 口径（`:209`/`:230` 由「TODO / 等运营提供」改为已回填） | `project.config.json:6` 实测 |
| 2026-10-08 | **v1.1** | **`behaviors/summary-tabs.js` 补做完成，B1 解除** —— §1 现状（15/51 → **16/51≈31.4%**，漏项改「已补做」）；§3 T03 **4/5 → 5/5**、合计 **15 → 16**；§3 证据 behaviors **3/4 → 4/4**；§4 **B1 移入 §4.1 已解除留档**；§6.2 N2 **7746 → 8008**（+262 与新文件行数一致）、N4 脏文件 **2 → 3**、N5 behaviors **3 → 4 全绿**；§7 **TD-1 闭环**；§8.1 条件 3 🟢、结论改为「可启动 T04」；§8.2 T04 🟢；§8.3 第一个动作改为「提交工作区 + 启动 T04」；§9 新增 `EXTERNAL-COMPLIANCE-ITEMS.md`。**页面完成度 0/18 与「T04~T09 未开工」不变**（本文件是逻辑底座非页面） | `ls behaviors/` = 4；代码目录 grep `summary-tabs` 命中；`wc -l` = 262；QA 复验**共三轮**：R1 31/31、R2 29/30、**R3 46/46 判定 NoOne（0 P0/P1/P2）** |
| 2026-10-08 | v1.1 | （承接上条）T04 已于 2026-10-08 交付并 commit `91d5937`；活动详情页与模拟支付确认 commit `108b7ee`。**当时本文未同步**，故 v1.1 快照的「T04~T09 未开工」与代码实际状态**严重脱节** —— 这是本次 v2.0 大改的直接原因，也提醒：**活文档必须在每次 commit 后同步，否则会误导排期** | 小程序仓 `git log` |
| **2026-10-09** | **v2.2** | **B2 解除 + 三仓工作区收敛 + 全文数字一致性修复** —— ✅ C 端 `/api/cms/**` 已实现（`CmsController`：API-C-114 config / API-C-115 agreement，含 `dto/cms/AgreementVo` + domain 侧 `cms/{entity,mapper,service}`），`SecurityConfig` 已放行两条免登录 GET，**后端阻塞清零**（§4 B2 转✅、放行表转✅、N21 转🟢、：§8.4 两条 P0 关闭）。§6.4 实测刷新：N16 Controller **15→16**、N17 方法级 mapping **45→47**、N17b 类级 **15→16**。**本次补齐 v2.1 遗留的不一致**：§1 提交数 **4→5**、HEAD **`5d5e552`→`f3aea52`**、工作区**转 ✅ 干净**；§2 三仓表逐项复测（后端 `b652821`/20/531、管理端 `abc49f2`/14/198、小程序 `f3aea52`/5/153，**三仓均干净且已全部 push 到 origin/main**）；§3 合计提交数 **4→5**、「51/51=100%」**订正为 50/51=98%**（与核心表 T09 部分项一致）；§3 数字巧合警告、§5.1 BE-3 / P0 接口 / C 端合计、§8.4 P1 对账 **45→47 及「多 2 个」口径同步**；§6.2 N2/N3/N4 时点刷新；§9 本文版本号；§10 变更记录 | 本次实测：三仓 `git log -1`/`git rev-list --count`/`git status --porcelain`/`git ls-files`；`find api-c -name "*Controller.java"`=**16**；`grep -rE '^\s+@(Get\|Post\|Put\|Delete\|Patch)Mapping'`=**47**；小程序代码行数 `find ... -exec cat {} + \| wc -l`=**23613**；`mvn -o -DskipTests compile`=**BUILD SUCCESS**、`WxAuthProviderConditionTest`=**7/7 绿**（须带 `-am`） |
| **2026-10-09** | **v2.0** | **T05~T09 交付，本文整体刷新** —— §1 现状改为「T01~T09 全部完成、页面 18/18、153 文件 / 23343 行、4 次提交、工作区干净」；§2 三仓表刷新（小程序 HEAD **`5d5e552`** / 4 次提交 / 153 文件 / ✅ 干净）+ **路径口径订正为 `D:/Project/ticket/...`**；§3 看板 T04~T09 全部转 ✅（T09 = 5 完成 + 1 部分，合计 **50/51 + 1 部分**）+ 新增「P0 为理论值、不得据此宣称 100%」声明；§3.1 页面完成度 **0/18 → 18/18**，dev/board 删除收口，**T03-05 清理转 ✅**；§4 **B5 解除**、**B8 处置**（通行证详情用半屏弹层），B2/B3/B4/B6/B7 保留；§6.1 **D4/D5 转 0 命中 ✅**，§6.2 N1~N7 数字刷新并新增 **N8/N9**，§6.3 **N13b 转 ✅**、新增 **N15**；§7 **TD-3 闭环**，新增 **TD-8（40110 自动重放降级）/ TD-9（mock 未退役）/ TD-10（报名首页不翻页取舍）**；同步刷新小程序仓 `README.md`（工程结构 18 页、批次表 T04~T09 ✅、遗留事项 #3） | commit **`5d5e552`**（小程序仓）+ 本次实测：`git ls-files\|wc -l`=**153**、代码行数=**23343**、`git status --short`=**空**、`grep TEMP-T03`=**0 命中** |
| **2026-10-09** | **v2.1** | **三仓复测 + 演示闭环取证，并纠正 v2.0 的三类系统性错误** —— ① **路径口径**：v2.0 把三仓路径误订正为 `D:/Project/ticket/...`，**实际为 `F:/ticket`**，已全部改回（含 §2 表、§6.4 标题、§6 引言）；② **三仓表 6 项数字全错**（后端 `8c084a5`/13 → **`6ba7370`/19**；管理端 `3caf202`/6/273 → **`db7478c`/13/197**；小程序工作区干净 → **5 文件未提交**），已逐项复测纠正；③ **§6.1 纪律命令全部失真**（自指涉假命中 38/14/14/1，真违规 0），已换精确口径并做正向/反向对照。**新增** §3.2 演示闭环 8 条安全断言实测（含篡改场景，全部通过）、§6.2 N23、§6.3 N14 订正、§6.4 N16/N17/N17b/N17c/N22/N25、§7 **TD-9 状态更新 + TD-11/TD-12 新登记**、§8.4 **立即可执行清单**、§1 三处实质变化摘要。**代码侧本次修复**：`app.js` 接线 `inspectRuntimeMode()`（原为死代码）+ 补 `globalData.env.simulatePay` 快照 | 本次实测：三仓 `git log`/`git status`/`ls-files`；`env.js` 仓库外探针（`os.tmpdir()`，不落小程序仓）；契约/纪律命令正向反向对照 |
| | | | |
| ✅ **已完成** | v2.2 | ~~**B2（`/api/cms/**`）解除后**：回填 §4、§5.1、N21，并把客服/协议从「未开放提示」切到真实配置~~ —— **v2.2 已执行完毕**（§1/§2/§3/§5.1/§6.2/§6.4/§8.4/§9/§10 全部回填；「前端摘除未开放降级」转列 §8.4 P1） | 后端 api-c |
| **待补** | v2.3 | **逐域脱 mock 回归通过后**：回填 §3 T09-06 为 ✅、§8.3 四轮结果，并执行 TD-9 第二步（回收 `services/mock/` 与 79 处 `env.useMock` 分支） | 后端各组交付节奏 |
| ✅ **已完成** | v2.4 | ~~**三仓 push 成功后**：更新 §2 说明 6（提交全部同步到 origin），并把 §8.4 的 P0 push 项转 ✅~~ —— **v2.4 已执行完毕**（三仓推送成功，§2 说明 6、§8.4 P0 均已转 ✅） | 网络已恢复 |

---

## 附：本文数字的复核方式

本文所有实测数字均可用 §6 的命令在 Git Bash 下复现。若复核时点与 2026-10-08 不同，
**以命令的实时输出为准**，并在 §10 追加一行变更记录说明差异原因。

**唯一例外**：`ARCH-PROGRESS-AUDIT.md` §6 的 **UNCLEAR 项**（U1~U9）为架构师盘点时点的待确认事项，
其中 **U3（契约 §6 的 20 条 P1/P2 实现度）已明确要求「不要先改数字」**，本文 §5.1 已按此挂起。
