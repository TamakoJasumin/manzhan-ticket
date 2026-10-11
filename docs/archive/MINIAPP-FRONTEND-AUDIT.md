# 小程序前端实现完成度审计报告（manzhan-miniapp）

> 版本 **v1.1** ｜ 日期 2026-10-06 ｜ 审计人：QA 严过关（Yan）
> 性质：**实测审计** —— 全部结论来自对 `manzhan-miniapp/` 全部 **16** 个文件的逐行读取与全仓 grep，未采用文档推断
> 上游基线：`docs/PRD.md`（v1.2，§5 需求池 / §7 页面清单 / §10 UI / §11 决策）、`docs/API-CONTRACT-MINIAPP.md`（v1.0，§1~§4）、`docs/ARCHITECTURE.md`（v1.1）、`docs/IMPLEMENTATION-GAP-AUDIT.md`（后端缺口，本报告不重复其结论）
> 交叉印证：`docs/MINIAPP-ARCHITECTURE-REVIEW.md`（架构师 高见远 同期评审，网络层/目录结构口径以其为准，本报告只补「完成度量化」视角）
> **审计纪律**：本次审计**未修改任何既有文件**，唯一新增为本报告 `docs/MINIAPP-FRONTEND-AUDIT.md`
>
> ### ⚠ 2026-10-08 状态声明（必读 · 本文数字不可再作为现状引用）
>
> **本文为 2026-10-06 的 T01 期快照。审计对象已于 2026-10-07 / 10-08 被整体重建，本文全部数字已过期。**
> **原文一律保留**（保留历史取证价值），**仅在原位追加批注**，不删改、不重审。
>
> **审计对象的重建事实（2026-10-08 实测）**：
> | 维度 | 本文（2026-10-06 快照） | 2026-10-08 现状 |
> |---|---:|---:|
> | 跟踪文件数 | **16** | **88** |
> | 代码行数（js/json/wxml/wxss） | **490** | **7712** |
> | 批次完成度 | T01 未开工 | **T01~T03 已完成**（3 份 QA 复验在档） |
> | 页面完成度 | 0 / 18（2 占位） | **0 / 18**（3 占位 tab + 1 临时演示页 `pages/dev/board`） |
>
> **⚠️ 页面完成率 `0 / 18` 这一核心结论未变**（仍为「严格已实现」口径），本文该结论**依然有效**；
> 过期的是「文件规模」「占位数」「零条需求满足」等过程数字。
>
> **本文关键结论的 2026-10-08 批注对照**：
>
> 📌 **行号说明**：下表行号均为**本文当前行号**（已含本批注块占用的第 9~46 行）。
> 若按 2026-10-06 原版行号查找，请在「当前行号」基础上 **−38**。
>
> | 本文位置 | 原文结论（2026-10-06） | 2026-10-08 实测 | 批注 |
> |---|---|---|---|
> | `:4` / `:59` / `:320` | 审计对象共 **16 个文件 / 490 行** | **88 个文件 / 7746 行** | 🔴 **已过期**（历史快照口径，保留原数字） |
> | `:58` / `:67` | 「18 个 PRD 页面仅落地 **2 个占位页**，44 条需求**零条真正满足**」 | 页面为 **3 占位 tab + 1 临时演示页**；「零条满足」口径已变 —— **SYS-004** 等已由 T03 达成「满足」 | 🔴 **已过期**（占位数）/ 🟠 **口径修正**（需求满足数） |
> | `:63` | 「页面完成率 0%（含骨架占位 11.1%）」，骨架为 `pages/index`、`pages/mine` | 路径已由 **`pages/mine` 收口为 `pages/user`**（T01-02 完成）；`pages/signup` 为 T01-02 新增占位 | 🔴 **已过期**（路径已变） |
> | `:76` / `:96` / `:140` / `:141` 等 | 大量 `pages/mine/index.*` 引用 | 该路径**已不存在**（收口为 `pages/user`） | 🟢 **已解除**（**不必逐条改**，保留历史取证价值） |
> | `:269`（R-1） | 「AppID 仍为占位 `touristappid`」 | 🟢 **已解除** —— `project.config.json:6` = `wx2c887a8af0ef0996`（2026-10-08 08:52 回填，**⚠️ 尚未 commit**） | 🟢 **已解除** |
> | `:279`（R-11） | 「缺 `utils/format.js`」 | 🟢 **已解除** —— `utils/format.js` 已落地（212 行，`fen2yuan` 等） | 🟢 **已解除** |
> | `:320`（附录 A） | 「预期 16 个文件 / 490 行」 | 88 文件 / 7746 行 | 🔴 **已过期** |
>
> 📌 **代码行数口径说明**：架构师 08:45~08:55 快照测得 **7712** 行；本次复测为 **7746** 行，
> 差异 **+34 行**来自开发者工具补写 `project.config.json`（`compileWorklet` / `packOptions` / `babelSetting`）。
> **两个数字按各自时点都成立**，引用时请注明时点（现况以 [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md) §6.2 N2 为准）。
>
> **另需注意（本文未覆盖的新增事实）**：
> ① 后端已从「零 mapping」推进到 **14 Controller / 43 个方法级接口**（另有 14 条类级 `@RequestMapping` 前缀，宽口径 57）（本文 `:30` 「契约接口调用数 0 / 43」指前端调用数，该结论**仍成立**）；
> ② 小程序**T04~T09 六批次 100% 未开工**；
> ③ 存在一处 **T03-04 漏项**：计划要求的 `behaviors/summary-tabs.js` **从未创建**（全仓 `grep summary-tabs` 0 命中），T03 验证报告判 PASS 时未覆盖该项 —— 详见 [`MINIAPP-T03-VERIFICATION.md`](MINIAPP-T03-VERIFICATION.md) 文末「复验后补记」。
>
> **→ 现状看板请以 [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md)（唯一活文档）为准。**
> 盘点依据：`ARCH-PROGRESS-AUDIT.md`（架构师 2026-10-08）。
>
> **修订记录**
> | 版本 | 修订内容 |
> |---|---|
> | v1.0 | 初版审计 |
> | **v1.1** | ① 订正文件总数 15 → **16**（实测 `find -type f | wc -l`，5 js + 5 json + 3 wxss + 2 wxml + 1 md）；② 采纳架构师评审：首页 `/actuator/health` 按钮标注 **dev-only** 并说明生产 Nginx 不分流；③ 新增 R-9~R-12 四条风险（环境开关手工切、`40110` 未实名被当 toast、缺金额/时间格式化工具、幂等键无生成器）；④ 页面完成度表新增「路径偏差」单独列，不计入完成 |

---

## 1. TL;DR

**一句话结论：`manzhan-miniapp` 目前只是一个「工程骨架 + 网络层」的空壳，18 个 PRD 页面仅落地 2 个占位页，44 条需求零条真正满足，43 条契约接口零调用，距离 PRD §12.2 的 29 条 P0 MVP 尚缺整条主链路。**

| 指标 | 数值 | 口径说明 |
|---|---:|---|
| 审计范围内文件总数 | **16** | 全目录 `find -type f`（**5 js + 5 json + 3 wxss + 2 wxml + 1 md**）；JS/WXML/WXSS 合计代码 **490 行** |
| **P0 完成度** | **0%**（加权 3.6%） | 严格「满足」口径 **0 / 28**（PRD 29 条 P0 剔除属管理端的 SYS-005）；2 条「部分满足」按 0.5 加权 |
| **P1 完成度** | **0%** | **0 / 12** 满足 |
| P2 完成度 | **0%** | **0 / 2** 满足（ME-017 已由 Q12 裁决本期不做） |
| **页面完成率** | **0%**（含骨架占位 11.1%） | 严格「已实现」**0 / 18**；骨架占位 2 个（`pages/index`、`pages/mine`） |
| 需求总完成度 | **0 / 44** 满足 | 部分满足 2 ｜ 未实现 40 ｜ 不适用 2 |
| TabBar 项数 | **2 / 3** | PRD SYS-003 要求「购票 / 报名 / 我的」三项，实际「首页 / 我的」两项 + 文案不符 + 路径偏离 |
| 契约接口调用数 | **0 / 43** | 全仓仅有 `getAccessToken` 一处引用 `utils/request`，无任何 `get/post/put/del` 业务调用 |
| PRD §10 关键 UI 元素命中 | **0** | Banner / 四宫格 / 活动卡片 / 三 Tab / 六态票券 Tab / 空态文案，grep **零命中** |

> **与后端审计的联动提示**（非本报告结论，仅为排期依赖）：`IMPLEMENTATION-GAP-AUDIT.md` 实测 C 端 43 条接口 **mapping = 0**。即前后端**双侧均为零实现**，任何页面落地都无法联调取数，前端批次须与后端 T03 批次同步推进。

---

## 2. 页面完成度表（对照 PRD §7 的 18 个页面）

**判定口径**：`app.json` 的 `pages` 注册 + 实际文件存在性 + 文件内容是否承载 PRD「关键元素」。
`app.json:2-5` 实际注册仅 2 项：`pages/index/index`、`pages/mine/index`。

| # | PRD 页面路径 | 页面名称 | 优先级 | 状态 | 证据 / 缺口 |
|---|---|---|:--:|---|---|
| 1 | `pages/index/index` | 购票首页 | P0 | ⚠️ **部分实现（骨架占位）** | 文件齐备（`index.js` 41 行 / `.wxml` 12 行 / `.wxss` / `.json`）。内容仅标题 + 一句描述 + 「连通性测试」按钮（`index.wxml:5-7`），`onLoad` 注释自认「占位页：后续批次按 T03 接口落地 Banner + 在售活动列表」（`index.js:13`）。**缺 Banner、快捷四宫格、活动卡片列表、分页与「没有更多活动啦~」**。<br>⚠️ **该按钮属 dev-only**：它绕过 `utils/request` 直连 `/actuator/health`（`index.js:23`），该路径**不在 `/api` 下**，而生产 Nginx 只分流 `location /api/`（`ARCHITECTURE.md:126`），**生产环境必然失败**；且它不返回 `R<T>`、不解 `code`。**它只能证明本机后端进程存活，不代表业务链路可用** |
| 2 | `pages/signup/index` | 报名首页 | P0 | ❌ **未实现** | `app.json` 未注册，`pages/` 下无 `signup` 目录 |
| 3 | `pages/signup/records` | 报名记录 | P0 | ❌ **未实现** | 无目录、无注册 |
| 4 | `pages/event/detail` | 活动详情 | P0 | ❌ **未实现** | 无 `pages/event` 目录 |
| 5 | `pages/event/message` | 留言板（详情内 Tab） | P1 | ❌ **未实现** | 无目录 |
| 6 | `pages/cart/index` | 购物车 | P1 | ❌ **未实现** | 无目录 |
| 7 | `pages/pay/result` | 支付结果 | P0 | ❌ **未实现** | 无 `pages/pay` 目录 |
| 8 | `pages/ticket/list` | 票券列表 | P0 | ❌ **未实现** | 无 `pages/ticket` 目录 |
| 9 | `pages/ticket/detail` | 票券详情 | P0 | ❌ **未实现** | 无目录 |
| 10 | `pages/order/list` | 订单列表 | P0 | ❌ **未实现** | 无 `pages/order` 目录 |
| 11 | `pages/order/detail` | 订单详情 | P0 | ❌ **未实现** | 无目录 |
| 12 | `pages/realname/index` | 实名管理 | P0 | ❌ **未实现** | 无 `pages/realname` 目录 |
| 13 | `pages/pass/list` | 我的通行证 | P1 | ❌ **未实现** | 无 `pages/pass` 目录 |
| 14 | `pages/coupon/list` | 优惠券 | P1 | ❌ **未实现** | 无目录 |
| 15 | `pages/redeem/index` | 兑换码 | P1 | ❌ **未实现** | 无目录 |
| 16 | `pages/transfer/index` | 领取转让 | P1 | ❌ **未实现** | 无目录 |
| 17 | `pages/user/index` | 我的 | P0 | ⚠️ **部分实现（骨架占位 + 路径偏离）** | PRD 路径为 `pages/user/index`，**实际路径为 `pages/mine/index`**（`app.json:4`），属路径口径偏离。内容仅标题 + 「个人中心待 T03 批次落地」描述 + 登录态粗判（`mine/index.wxml:1-8`、`mine/index.js:10-13`）。**缺用户卡片（昵称/用户ID/头像编辑）、三张分组卡（票券/订单/功能）、五项列表项** |
| 18 | `pages/auth/login` | 登录授权 | P0 | ❌ **未实现** | 无 `pages/auth` 目录；`utils/request.js:30-31` 注释自认「⚠️ 现阶段登录页尚未落地」 |

### 2.1 页面完成度汇总

> **判定口径声明**（回应架构师评审 §3 建议）：本表**按「UI 结构 / 契约调用点是否就位」计，不按「接口是否接通」计** —— 因后端 43 条接口 mapping = 0，当前**不存在任何可接通的业务接口**，若按联调口径计则全部为 0%，将掩盖「骨架已建」与「目录未建」的差异。

| 口径 | 数量 | 占比 |
|---|---:|---:|
| 已实现（满足 PRD 关键元素） | **0** | **0%** |
| 部分实现（骨架占位） | **2**（#1 首页、#17 我的） | 11.1% |
| 未实现（无文件无注册） | **16** | 88.9% |
| 合计 | **18** | 100% |

**路径偏差（单独列示，不计入完成度）**

| PRD 路径 | 实际路径 | 性质 | 处置 |
|---|---|---|---|
| `pages/user/index`（我的，P0） | `pages/mine/index` | 页面已建但**路径与 PRD §7 不符**（`app.json:4`） | 重命名计入「部分实现」但**标注偏差**；完成度分子仍按 0.5 计，偏差本身作为独立整改项（R-4 / 批次 F0）。**现在只有 1 个页面受影响，是重命名成本最低的窗口** |

> 口径说明：#17 若严格按「路径也必须符合 PRD」判定，则应归为「未实现」，页面完成率将降为 **5.6%**（1/18）。本报告取较宽松口径（骨架占位 2/18 = 11.1%），**差异已在此显式说明，不隐藏**。

| 按优先级拆分 | P0 页面 | P1 页面 |
|---|---:|---:|
| 总数 | **12** | **6** |
| 已实现 | 0 | 0 |
| 骨架占位 | 2（首页、我的） | 0 |
| 未实现 | **10** | **6** |

### 2.2 额外发现：小程序工程未纳入版本控制

`git ls-files manzhan-miniapp` 返回**空**，`git status` 显示 `?? manzhan-miniapp/`（整目录 untracked），且 `.gitignore` 中**无**任何 miniapp/miniprogram 相关规则。即该工程**自创建起从未提交过任何 commit**，存在丢失风险。

---

## 3. 需求完成度表（对照 PRD §5 全部 44 条）

**判定口径**：✅ 满足 ｜ ⚠️ 部分满足 ｜ ❌ 未实现 ｜ — 不适用（管理端承载 / 已裁决不做）

### 3.1 基础与通用（SYS，5 条）

| 编号 | 需求名称 | 优先级 | 状态 | 证据 / 缺口说明 |
|---|---|:--:|---|---|
| SYS-001 | 微信登录与鉴权 | P0 | ❌ **未实现** | 无登录页（PRD `pages/auth/login` 不存在）；全仓 grep `wx.login` **零命中**（仅 README:43 文字提及）；无 `POST /api/auth/wx-login`、无 `POST /api/auth/refresh` 静默续期调用。**网络层仅做好 token 存取**：`request.js:38-50` 有 `getAccessToken/setTokens/clearTokens`，但全仓**无任何调用方**。验收要点「登录态过期可静默续期」未实现——`request.js:68-77` 的 `handleUnauthorized` 是「清态 + toast + 跳首页 tab」，非续期 |
| SYS-002 | 用户资料（昵称/用户ID/头像） | P0 | ❌ **未实现** | 无 `GET/PUT /api/user/profile` 调用；`pages/mine` 仅展示 `{{hasToken ? '已持有登录态' : '未登录'}}`（`mine/index.wxml:6`），无昵称、无用户ID、无头像、无编辑入口 |
| SYS-003 | 底部 TabBar 三项（购票/报名/我的） | P0 | ⚠️ **部分满足** | `app.json:13-28` 实际 **2 项**：`pages/index/index`（文案「**首页**」，PRD 要求「**购票**」）、`pages/mine/index`（文案「我的」）。**缺「报名」Tab**；第 1 项文案不符；「我的」路径 `mine` 偏离 PRD 的 `user`。选中色 `#ff5a5f` 已配（PRD §10 主色为红，符合价格/警示用红，但 §10 描述主操作为蓝色系，色值口径待产品确认） |
| SYS-004 | 统一空态/加载态（空态/骨架屏/loading/重试） | P0 | ❌ **未实现** | 无空态组件、无骨架屏、无 loading、无错误重试。grep `骨架/加载失败/点击重试` **零命中**；`utils/` 下仅 `config.js` 与 `request.js`，无 UI 公共组件目录；PRD §10.4 全部空态文案（「票券空空捏」「证件空空捏」「暂无订单」）**零命中** |
| SYS-005 | 运营后台 | P0 | — **不适用** | 属管理端（`PRD-admin.md` + `manzhan-api-admin`），小程序前端不承载 |

### 3.2 购票模块（TIC，14 条）

| 编号 | 需求名称 | 优先级 | 状态 | 证据 / 缺口说明 |
|---|---|:--:|---|---|
| TIC-001 | 首页 Banner 推广位 | P1 | ❌ 未实现 | 无 `swiper`/`banner` 元素，无 `GET /api/banners` 调用（契约 §2.2 白名单已含该接口，前端未接） |
| TIC-002 | 首页快捷四宫格（票券/订单/实名/通行证） | P0 | ❌ 未实现 | `index.wxml` 全文 12 行，无宫格容器与图标；四入口点击引导登录逻辑不存在 |
| TIC-003 | 活动列表（卡片 + 分页 + 「没有更多活动」） | P0 | ❌ 未实现 | 无卡片模板、无 `GET /api/events` 调用、无分页（`pageNum/pageSize/hasNext` 契约 §2.4 未使用）、无底部占位文案 |
| TIC-004 | 活动详情页框架（三 Tab + 底部操作栏） | P0 | ❌ 未实现 | `pages/event/detail` 不存在；无 `GET /api/events/{id}` 调用 |
| TIC-005 | 活动详情 Tab（图文富文本 + 规则提示） | P0 | ❌ 未实现 | 无 `rich-text` 渲染、无黄色提示条（购物车规则 / 按天购票提示） |
| TIC-006 | 票种横滑标签 + 价格区间（¥56-328 / 共 N 种） | P0 | ❌ 未实现 | 无 `scroll-view` 横向票种标签，无 `GET /api/events/{id}/ticket-types` 调用，无价格区间计算 |
| TIC-007 | 票种详情 Tab（空态「你还没有选择票种噢~」） | P0 | ❌ 未实现 | 页面不存在；空态文案 grep 零命中 |
| TIC-008 | 加入购物车（库存/开售校验） | P0 | ❌ 未实现 | 无 `POST /api/cart/items` 调用，无「未开售/无库存禁止加购」校验分支 |
| TIC-009 | 立即购买（下单） | P0 | ❌ 未实现 | 无 `POST /api/orders` 调用；契约 §2.5 要求下单带 `X-Idempotency-Key`，`request.js` 虽支持该头（`request.js:129-131`）但**无调用方** |
| TIC-010 | 微信支付（JSAPI） | P0 | ❌ 未实现 | 无 `wx.requestPayment` 调用（grep 零命中），无 `POST /api/orders/{id}/pay` 调用，无 `pages/pay/result` 结果页 |
| TIC-011 | 出票（电子票二维码） | P0 | ❌ 未实现 | 无 `GET /api/tickets` / `/api/tickets/{id}` 调用，无二维码展示页 |
| TIC-012 | 按天购票（场次/日期） | P0 | ❌ 未实现 | 无 `GET /api/events/{id}/sessions` 调用，无日期选择器 |
| TIC-013 | 留言板（列表 + 我要留言 + 关键词拦截） | P1 | ❌ 未实现 | 无 `pages/event/message`，无 `GET/POST /api/events/{id}/messages` 调用 |
| TIC-014 | 购物车页（多选 + 合并结算 + 失效标记） | P1 | ❌ 未实现 | 无 `pages/cart`，无 `GET /api/cart`、`PUT/DELETE /api/cart/items/{id}` 调用 |

### 3.3 报名模块（SIG，8 条）

| 编号 | 需求名称 | 优先级 | 状态 | 证据 / 缺口说明 |
|---|---|:--:|---|---|
| SIG-001 | 报名 Tab 首页（记录入口 + 提醒 + 活动列表） | P0 | ❌ 未实现 | `pages/signup/index` 不存在；因 TabBar 缺「报名」项，该 Tab 亦无法进入 |
| SIG-002 | 报名记录入口卡片 | P0 | ❌ 未实现 | 无入口；无 `GET /api/signup-records` 调用 |
| SIG-003 | 报名进度提醒设置（订阅消息授权） | P1 | ❌ 未实现 | 无 `wx.requestSubscribeMessage` 调用（grep 零命中） |
| SIG-004 | 报名项目列表（状态标签 / 起止时间） | P0 | ❌ 未实现 | 无 `GET /api/events/{id}/signup-items` 调用 |
| SIG-005 | 报名表单提交（含附件上传） | P0 | ❌ 未实现 | 无 `POST /api/signup-records`、无 `POST /api/files/upload` 调用；无 `wx.chooseMedia`/`wx.uploadFile`（grep 零命中） |
| SIG-006 | 报名记录列表与状态筛选（全部/已通过/退回/申请中/未通过 + 空态） | P0 | ❌ 未实现 | `pages/signup/records` 不存在；无 `/api/signup-records/summary` 角标调用 |
| SIG-007 | 审核结果与进度通知 | P1 | ❌ 未实现 | 无订阅消息接收与展示 |
| SIG-008 | 现场签到 | P1 | ❌ 未实现 | 无 `POST /api/signup-records/{id}/checkin` 调用 |

### 3.4 我的模块（ME，17 条）

| 编号 | 需求名称 | 优先级 | 状态 | 证据 / 缺口说明 |
|---|---|:--:|---|---|
| ME-001 | 我的首页（用户卡片 + 三分组卡 + 列表项） | P0 | ⚠️ **部分实现（骨架占位）** | `pages/mine/index.*` 存在但仅 3 个文本节点（`mine/index.wxml:1-8`）。**缺**用户卡片（昵称 + 编辑图标 + `ID xxx` + 头像）、**缺**三张分组卡（我的票券 / 我的订单 / 功能）、**缺**列表项（关注公众号 / 联系客服 / 实体票认证 / 我的通行证 / 黑卡福利）。且路径 `mine` 偏离 PRD 的 `user` |
| ME-002 | 我的票券入口（六态） | P0 | ❌ 未实现 | 无六态入口，无 `GET /api/tickets/summary` 角标调用 |
| ME-003 | 我的订单入口（五态） | P0 | ❌ 未实现 | 无五态入口，无 `GET /api/orders/summary` 角标调用 |
| ME-004 | 票券列表页（六态 Tab + 空态「票券空空捏」） | P0 | ❌ 未实现 | `pages/ticket/list` 不存在 |
| ME-005 | 票券详情 / 核销码 | P0 | ❌ 未实现 | `pages/ticket/detail` 不存在；无二维码渲染 |
| ME-006 | 订单列表页（五态 Tab + 空态「暂无订单」+ 支付/取消/退款） | P0 | ❌ 未实现 | `pages/order/list` 不存在；无 `POST /api/orders/{id}/cancel` 调用 |
| ME-007 | 订单详情（商品/金额/状态/支付信息） | P0 | ❌ 未实现 | `pages/order/detail` 不存在；无 `GET /api/orders/{id}` 调用 |
| ME-008 | 实名管理（类型下拉 + 列表 + 新增/刷新 + 空态「暂无实名信息」） | P0 | ❌ 未实现 | `pages/realname/index` 不存在；无 `GET/POST/DELETE /api/realname` 调用。**注：PRD Q6 购票强制实名，本条缺失将硬阻塞 TIC-009/010/012 全链路** |
| ME-009 | 我的通行证（七类身份凭证 + 全部/待使用/已失效 + 空态「证件空空捏」） | P1 | ❌ 未实现 | `pages/pass/list` 不存在；无 `GET /api/passes` 调用。契约 §1.1 硬约束 #4 要求七值 `COSER_FREE`/`OFFICIAL_PHOTOGRAPHER`/`STAFF`/`EXHIBITOR`/`PARTNER`/`GUEST`/`PRESS` 且不可转让，前端无对应枚举或页面 |
| ME-010 | 优惠券 | P1 | ❌ 未实现 | `pages/coupon/list` 不存在 |
| ME-011 | 兑换码 | P1 | ❌ 未实现 | `pages/redeem/index` 不存在；无 `POST /api/redeem` 调用 |
| ME-012 | 领取转让（仅票券，不含通行证） | P1 | ❌ 未实现 | `pages/transfer/index` 不存在；无 `POST /api/transfers`、`/claim` 调用 |
| ME-013 | 售后服务 / 退票申请（非自助，仅提交申请 + 进度展示） | P1 | ❌ 未实现 | 无 `POST /api/orders/{id}/refund`、`GET /api/refunds` 调用 |
| ME-014 | 关注微信公众号 | P2 | ❌ 未实现 | 无 `official-account` 组件或长按识别引导 |
| ME-015 | 联系客服 | P1 | ❌ 未实现 | 无客服入口；无 `GET /api/cms/**` 配置拉取 |
| ME-016 | 实体票认证 | **不做** | — **不适用** | PRD §11 Q1 已裁决不做，前端无实现**属正确**（无违规） |
| ME-017 | 黑卡福利 / 会员 | P2 | ❌ 未实现（已裁决延后） | PRD §11 Q12「本期不做，延后 P2」，前端无实现**符合决策**；不计入缺口 |

### 3.5 需求完成度汇总

| 优先级 | 总数 | ✅ 满足 | ⚠️ 部分满足 | ❌ 未实现 | — 不适用 |
|---|---:|---:|---:|---:|---:|
| **P0** | 29（小程序侧 28） | **0** | **2**（SYS-003、ME-001） | **26** | 1（SYS-005 管理端） |
| **P1** | 12 | 0 | 0 | **12** | 0 |
| **P2** | 2 | 0 | 0 | **2** | 0 |
| **不做** | 1 | 0 | 0 | 0 | 1（ME-016） |
| **合计** | **44** | **0** | **2** | **40** | **2** |

> P0 完成度 **0%**（严格口径 0/28）；若「部分满足」按 0.5 加权则为 **3.6%**。
> P1 完成度 **0%**（0/12）。

---

## 4. 阻塞性缺口清单

### 4.1 P0 阻塞（MVP 不可上线，共 9 组）

| # | 缺口 | 关联需求 | 现状证据 | 建议补齐动作 |
|---|---|---|---|---|
| **B-1** | **登录链路完全缺失** | SYS-001 | 无 `pages/auth/login`；`wx.login` 零命中；`request.js:30-31` 注释自认「登录页尚未落地，跳到不存在的 /pages/login/index 会报错」；无静默续期 | 建 `pages/auth/login`（**按 PRD §7 路径 `pages/auth/login`，勿按 request.js 注释中的 `/pages/login/index`**）；`wx.login` → `POST /api/auth/wx-login` → `setTokens`；在 `request.js` 401 分支插入 refresh 静默续期（`POST /api/auth/refresh`），失败才清态跳登录；落地后把 `LOGIN_FALLBACK_PAGE` 改为登录页 + `reLaunch` |
| **B-2** | **TabBar 仅 2 项，缺「报名」；文案与路径不符** | SYS-003 | `app.json:18-27` 仅「首页」「我的」两项 | 新增第 3 项 `pages/signup/index`（text「报名」）；第 1 项 text 由「首页」改为「**购票**」；「我的」按 PRD 统一路径为 `pages/user/index`（现有 `pages/mine/index` 需重命名并同步 `app.json`） |
| **B-3** | **首页三要素全缺** | TIC-002（P0）、TIC-003（P0）、TIC-001（P1） | `index.wxml` 仅 12 行占位 | 重写 `pages/index`：Banner `swiper`（`/api/banners`）+ 快捷四宫格（票券/订单/实名/通行证，未登录引导登录）+ 活动卡片列表（`/api/events` 分页 + `hasNext` + 「没有更多活动啦~」） |
| **B-4** | **活动详情整页缺失（浏览主链路断点）** | TIC-004/005/006/007/012 | 无 `pages/event` 目录 | 建 `pages/event/detail`：封面 + 标题/时间/地点 + 横向票种标签（`scroll-view`，价格区间 + 共 N 种）+ 三 Tab（活动详情富文本 + 黄色提示条 / 票种详情 + 空态「你还没有选择票种噢~」/ 留言板）+ 底部操作栏（购物车 / 加入购物车 / 立即购买）+ 场次日期选择（`/api/events/{id}/sessions`） |
| **B-5** | **交易链路缺失（加购→下单→支付→结果）** | TIC-008/009/010 | 无 `wx.requestPayment`（grep 零命中）、无 `POST /api/orders`、无 `pages/pay/result` | 建 `pages/cart/index`（P1）与 `pages/pay/result`（P0）；接 `/api/cart*`、`POST /api/orders`（带 `X-Idempotency-Key`）、`POST /api/orders/{id}/pay` → `wx.requestPayment` → 支付结果页（成功跳票券 / 失败回订单） |
| **B-6** | **出票与票券资产缺失** | TIC-011、ME-002/004/005 | 无 `pages/ticket`，无 `/api/tickets` 调用 | 建 `pages/ticket/list`（六态 Tab + 空态「**票券空空捏**」+ `/api/tickets/summary` 角标）与 `pages/ticket/detail`（二维码 + `usedCount/entryLimit` 展示，VIP 多次入场用） |
| **B-7** | **订单资产缺失** | ME-003/006/007 | 无 `pages/order` | 建 `pages/order/list`（五态 Tab + 空态「**暂无订单**」+ `/api/orders/summary` 角标）与 `pages/order/detail`（商品/金额/状态/支付信息 + 发起支付 / 取消 / 退票申请入口） |
| **B-8** | **实名管理缺失（硬阻塞购票）** | ME-008 | 无 `pages/realname`，无 `/api/realname` 调用 | 建 `pages/realname/index`：类型下拉（默认「中华人民共和国居民身份证」）+ 列表（脱敏展示）+ 空态「**暂无实名信息**」+ 底部「新增 / 刷新」。**PRD Q6 购票强制实名，须与 B-5 同批或先于 B-5 落地**，并在下单前插入实名校验引导 |
| **B-9** | **空态 / 加载态规范缺失（所有列表页依赖）** | SYS-004 | `utils/` 仅 `config.js`+`request.js`，无公共组件；PRD §10.4/§10.6 文案全部零命中 | 新增 `components/empty`（插画 + 主文案 + 副文案/按钮）、`components/skeleton`（列表首屏骨架屏）、`components/load-more`（分页 loading / 无更多）；统一 `wx.showLoading` 封装与「加载失败，点击重试」错误态。**应在 B-3 之前或同批落地**，否则每个列表页都要返工 |

### 4.2 P1 缺口（12 条，全部未实现）

| # | 缺口 | 编号 | 建议补齐动作 |
|---|---|---|---|
| 1 | 首页 Banner 推广位 | TIC-001 | 随 B-3 同批落地（`GET /api/banners`，白名单接口，可先做） |
| 2 | 留言板（列表 + 发布 + 交易类词拦截提示） | TIC-013 | 建 `pages/event/message`；`/api/events/{id}/messages` GET/POST；命中拦截时展示后端返回的 `message` |
| 3 | 购物车页 | TIC-014 | 建 `pages/cart/index`；`/api/cart` 列表 + `PUT/DELETE /api/cart/items/{id}`；失效票种置灰标记 |
| 4 | 报名进度提醒设置 | SIG-003 | `wx.requestSubscribeMessage` 授权引导，落 `pages/signup/index`「接收报名进度提醒 / 去设置」 |
| 5 | 审核结果与进度通知 | SIG-007 | 报名详情页展示审核意见；退回可重新提交 |
| 6 | 现场签到 | SIG-008 | `POST /api/signup-records/{id}/checkin`；防重复签到 |
| 7 | 我的通行证（七类） | ME-009 | 建 `pages/pass/list`（Tab：全部/待使用/已失效；空态「**证件空空捏**」）；`GET /api/passes`；**注意七值枚举且无「转让中/已转让」态**（契约 §1.1 硬约束 #4） |
| 8 | 优惠券 | ME-010 | 建 `pages/coupon/list`；可用/过期 Tab |
| 9 | 兑换码 | ME-011 | 建 `pages/redeem/index`；`POST /api/redeem`，幂等 + 无效码提示 |
| 10 | 领取转让（仅票券） | ME-012 | 建 `pages/transfer/index`；`/api/transfers` 与 `/claim`；**不含通行证** |
| 11 | 售后服务 / 退票申请 | ME-013 | 订单详情内「申请退票」→ `POST /api/orders/{id}/refund`；`GET /api/refunds` 进度页；提示「不支持自助退票，需客服初审 + 财务复核」 |
| 12 | 联系客服 | ME-015 | 客服入口（微信客服 / 电话），文案走 `GET /api/cms/**` 配置 |

### 4.3 P2 与「不做」项

| # | 项 | 编号 | 优先级 | 处置 |
|---|---|---|---|---|
| 1 | 关注微信公众号 | ME-014 | P2 | 延后；`official-account` 组件或长按识别 |
| 2 | 黑卡福利 / 会员 | ME-017 | P2 | **Q12 已裁决本期不做**；前端无实现符合决策，不需补齐 |
| 3 | 实体票认证 | ME-016 | **不做** | **Q1 已裁决不做**；前端无实现符合决策，**不得补做** |

---

## 5. 工程约定校验结果（逐条 PASS / FAIL）

| # | 约定 | 结论 | 实测说明 |
|---|---|---|---|
| **F-1** | 确为**微信原生小程序**：不得出现 Taro / uni-app 痕迹，不得有 `package.json` 构建依赖 | ✅ **PASS** | 全仓 grep `taro\|uni-app\|uniapp\|@tarojs\|dcloudio\|webpack\|vite\|node_modules` —— 除 `README.md:3` 的说明性文字外**零命中**；目录中**无 `package.json`、无 `node_modules`、无构建产物**；`project.config.json:3-6` 为 `"compileType": "miniprogram"`、`"miniprogramRoot": "./"`、`"packNpmManually": false`、`"packNpmRelationList": []`；`app.js:9` 用 `require()` CommonJS 引入 `utils/config`；页面用 `Page()` / `App()` 原生构造（`app.js:11`、`pages/*/index.js`） |
| **F-2** | WXSS **不得出现 SCSS 嵌套写法**（`&-xxx`）—— 微信原生编译会失败 | ✅ **PASS** | grep `^\s*&-` 在全部 3 个 `.wxss`（`app.wxss`、`pages/index/index.wxss`、`pages/mine/index.wxss`）中**零命中**；且两个页面 wxss 首行均自带约定注释「微信原生 WXSS：不支持 SCSS 嵌套，故全部扁平书写」（`index.wxss:1`、`mine/index.wxss:1`）；全部选择器为扁平类选择器（` .index` / `.index-title` / `.mine-status-text` 等），无嵌套父级 |
| **F-3** | tabBar 页跳转用 `wx.switchTab`，非 tabBar 页用 `wx.navigateTo` / `wx.redirectTo` | ✅ **PASS**（当前无违规，但样本仅 1 处） | 全仓唯一实际跳转调用为 `utils/request.js:76` `wx.switchTab({ url: LOGIN_FALLBACK_PAGE })`，`LOGIN_FALLBACK_PAGE = '/pages/index/index'`（`request.js:34`）**确为 tabBar 页**（`app.json:20`），用法正确。非 tabBar 页跳转调用数 = **0**（因尚无第二个页面，无法验证 navigateTo 用法）；`README.md:60` 已把该规则写入文档供后续批次遵循 |

### 5.1 工程约定的附带风险提示（不计为 FAIL，但需提前处理）

| # | 事项 | 证据 | 建议 |
|---|---|---|---|
| R-1 | **AppID 仍为占位 `touristappid`** | `project.config.json:6` | `wx.login` 需真实 AppID 才能跑通（`README.md:43` 已注明）。拿到正式 AppID 后立即替换，否则 B-1 登录链路无法真机验证 |
| R-2 | **`request.js` 缺失契约必填头 `X-Client-Version`** | 契约 §2.7 要求请求头 `X-Request-Id`（必填）、`X-Client-Version`（必填）、`X-Channel`（可选）、`X-Device-Id`（可选）；`request.js:121-131` 仅组了 `content-type` + `X-Request-Id` + `Authorization` + `X-Idempotency-Key` | 在 `request.js` 补 `X-Client-Version`（版本号常量，建议放 `utils/config.js`）与 `X-Channel: MINIAPP` |
| R-3 | **登录页路径口径不一致**：PRD §7 为 `pages/auth/login`，`request.js:31/75` 注释却写 `/pages/login/index` | `PRD.md:293` vs `request.js:31,75` | 以 PRD 为准，建 `pages/auth/login`；同步修正注释，避免落地时建错目录导致 401 跳转报错 |
| R-4 | **「我的」页路径口径不一致**：PRD §7 为 `pages/user/index`，实际为 `pages/mine/index` | `PRD.md:292` vs `app.json:4` | 统一为 PRD 路径 `pages/user/index`（重命名目录 + 改 `app.json` + 改 README 结构说明），否则后续所有跳转都要写两套路径 |
| R-5 | **`urlCheck: false` 已开** | `project.config.json:8` | 仅本地联调可开；提测/提审前必须关闭并配置合法域名，否则上线被拒 |
| R-6 | **小程序工程从未提交 git** | `git ls-files manzhan-miniapp` 为空；`git status` 显示 `?? manzhan-miniapp/` | 尽快 `git add manzhan-miniapp` 建立首个 commit，避免工程丢失 |
| R-7 | **`handleUnauthorized` 无条件 `switchTab`** | `request.js:68-77` | 登录过期时在任意页面都会强制跳首页 tab，且 `switchTab` 不支持带参回跳。登录页落地后应改为记录来源路径 + `reLaunch` 并在登录后回跳 |
| R-8 | **首页连通性测试绕过 `utils/request`，且生产必失败** | `pages/index/index.js:23` 直接 `wx.request` 打 `/actuator/health`；该路径不在 `/api` 下，生产 Nginx 只分流 `location /api/`（`ARCHITECTURE.md:126`） | 标为 **dev-only**：`if (ENV !== 'dev')` 隐藏该按钮；或后端补 `/api/ping` 并增补契约。业务接口一律不得绕过 `utils/request`。**与架构师评审 R12 同源** |
| **R-9** 🔴 | **环境开关手工切，无 `trial/release` 自动感知** | `config.js:15` `ENV='dev'` 为手工常量；`app.js:26-29` 读了 `envVersion` 却**只写进 globalData，未用于选择 base URL** | 打正式发布包时若忘记把 `ENV` 改成 `'prod'`，线上所有请求打向 `http://127.0.0.1:8080`，真机失败无提示 → **全站白屏**。整改：`config/env.js` 按 `wx.getAccountInfoSync().miniProgram.envVersion` 自动选；develop 允许 127.0.0.1，trial/release 强制 HTTPS。**与架构师评审 E2/R4 同源，评级 P0 高危** |
| **R-10** 🔴 | **`40110`（未实名）被当作普通 toast，流程断头** | `request.js:167-172` 所有非 0 码统一 `toastError(body.message)`，无 `40110` 专属分支 | 契约 §7.4 实名门槛矩阵涉及 **6 类操作**（创建订单 / 支付 / 取消订单 / 退票申请 / 发起转让 / 通行证申请）。现状用户看到「请先完成实名」后**无处可去**。整改：`40110` → 跳 `/pages/realname/index` 并在完成后回跳重放。**与 ME-008 缺失构成组合阻塞** |
| **R-11** 🟠 | **缺金额 / 时间统一格式化工具** | `utils/` 下仅 `config.js`、`request.js`，无 `format.js`；契约 §2.1 要求金额**整数分**、前端 `/100` 保留 2 位；时间 GMT+8 `yyyy-MM-dd HH:mm:ss` | 18 页 × 多处金额/时间，靠各页自觉必出现 `¥11200` / `¥112` / `¥11200.0` 三种形态并存。整改：`utils/format.js` 提供 `fen2yuan()` / `dateTime()` / `date()` / `countdown()`。**与契约 G1/G2 同源** |
| **R-12** 🟠 | **幂等键无生成器、无复用约定** | `request.js:55-60` 的 `newRequestId()` 仅用于 `X-Request-Id`；`post(url, body, idempotencyKey)` 需调用方自备 key，全仓**无生成工具、无调用方** | 契约 §2.5 要求客户端生成 UUID 幂等键（下单 24h / 留言 1h / 报名 10min）。业务风险：用户连点两次「提交订单」若每次现生成 key，会**真的创建两个订单**。正确做法：打开结算页时生成一次并持有到成功/被明确拒绝为止。整改：`utils/idgen.js` + 生命周期约定 |

---

## 6. 建议的实施顺序（小批次增量推进）

> 前提：**后端 T03 的 43 条 C 端接口当前 mapping = 0**（见 `IMPLEMENTATION-GAP-AUDIT.md` §2）。前端 F2 及以后的批次**必须与后端接口同批落地**，否则无数据可联调。建议先与后端约定「接口与页面成对交付」的批次节奏。

| 批次 | 内容 | 覆盖需求 | 交付物 | 依赖 |
|---|---|---|---|---|
| **F0** | **地基收口**（半天～1 天） | — | ① 修正 R-3/R-4 路径口径（`pages/mine/index` → `pages/user/index`，登录页统一 `pages/auth/login`）；② 补 `X-Client-Version` 头（R-2）；③ **R-9 环境自动感知**（`config/env.js` 按 `envVersion` 选 base URL）；④ 首个 git commit（R-6）；⑤ 首页 health 按钮标 dev-only（R-8） | 无 |
| **F0.5** | **底座加固**（建议，与 F1 合并亦可） | 支撑 SYS-001/004 | 新增 `utils/format.js`（R-11 金额分→元 / 时间）、`utils/idgen.js`（R-12 幂等键 UUID）、`constants/codes.js`（`40110` 未实名分流，R-10）、`services/` 接口层（URL 字面量只出现在该目录）、`components/`（`empty-state` + `skeleton` + `list-footer` + `status-tabs`）、`behaviors/`（`paging` + `need-login`） | F0 |
| **F1** | **登录 + TabBar + 空态/加载态 + 我的骨架** | SYS-001、SYS-002、SYS-003、SYS-004、ME-001 | `pages/auth/login`（+ `wx.login` + **静默续期单飞队列**）、TabBar 三项（新增 `pages/signup/index` 占位）、空态/骨架/分页组件 + loading/toast 封装、我的首页用户卡片与三分组卡 | 后端 API-C-001/002/003/004 |
| **F2** | **首页浏览** | TIC-001（P1）、TIC-002、TIC-003 | `pages/index` 重写：Banner + 四宫格 + 活动列表分页 | 后端 API-C-005 + `/api/banners` |
| **F3** | **活动详情 + 实名** | TIC-004/005/006/007/012、ME-008 | `pages/event/detail`（三 Tab + 票种横滑 + 场次日期 + 底部操作栏）、`pages/realname/index` | 后端 API-C-006/007/008、028/029/030。**ME-008 实名必须先于 F4 可用（PRD Q6 购票强制实名）** |
| **F4** | **交易闭环** | TIC-008/009/010、TIC-014（P1） | 加购 + `pages/cart/index` + 下单（幂等键）+ `wx.requestPayment` + `pages/pay/result` | 后端 API-C-009~019 |
| **F5** | **资产闭环** | TIC-011、ME-002~007 | `pages/ticket/list`（六态 + 「票券空空捏」）、`pages/ticket/detail`（二维码）、`pages/order/list`（五态 + 「暂无订单」）、`pages/order/detail`（支付/取消/退票入口） | 后端 API-C-014~022 |
| **F6** | **报名闭环** | SIG-001/002/004/005/006 | `pages/signup/index`（记录卡 + 提醒设置 + 活动列表）、`pages/signup/records`（五态 + 「暂无报名记录 / 您还没有报名任何活动」+ 「去发现活动」）、报名表单 + 材料上传 | 后端 API-C-023~027、043 |
| **F7** | **P1 资产与运营增强** | TIC-013、SIG-003/007/008、ME-009~013、ME-015 | 留言板、通行证（七类）、优惠券、兑换码、转让、售后/退票、联系客服、订阅消息与签到 | 后端 API-C-031~042 |
| **F8** | **P2 延后** | ME-014、ME-017 | 关注公众号；黑卡按 Q12 不做 | — |

**每批次验收标准（建议）**：页面在 `app.json` 注册 → 四件套（`.js`/`.wxml`/`.wxss`/`.json`）齐备 → 对应契约接口已由 `utils/request` 调用 → PRD §10 关键元素齐备 → 空态/加载态/错误态三态齐全 → WXSS 无 `&-` 嵌套 → tabBar 页用 `switchTab`。

### 6.1 跨团队排期硬约束（后端侧，经本次审计独立复核确认）

以下三条**不在本报告审计范围内**（属后端），但因直接卡死前端批次，单独列出以便排期：

| # | 后端现状（实测复核） | 卡死的前端批次 | 建议 |
|---|---|---|---|
| **X-1** | `manzhan-api-c` mapping 数 = **0**，无 `controller`/`dto`/`service` 包（本次复核：`grep -rEc "@.*Mapping" manzhan-api-c/src/main/java` 非 0 行数 = **0**） | F1 起全部 | 前端 UI 期改用 **mock adapter**（`services/*.js` 内 `if (useMock) return mock()`），后端就绪后只切开关，页面代码零改动 |
| **X-2** | `SecurityConfig.java:50-54` 的 `WHITELIST` 实测**只有 3 条**（wx-login / refresh / pay-notify），缺契约 §2.2 的 **8 条游客免登录放行** | **F2**（`GET /api/events`）、**F3**（`/events/{id}`、`/sessions`、`/ticket-types`、`/signup-items`）、**F7**（`GET /api/events/{id}/messages`） | 不改这 8 条，PRD SYS-001「**未登录可浏览**」在任何前端实现下都不成立；修复成本仅 8 行，属典型「低成本高阻断」，须与 Controller **同批修改** |
| **X-3** | `manzhan-domain` 缺 `Cart`/`CartItem`/`Pass`/`PassApply` 实体与 Mapper（T02 未开工） | **F4**（购物车页）、**F7**（通行证页） | 以 T02 完成为前提排期 |

---

## 7. 附录：复核命令（可复现）

> 在仓库根目录 `D:/Project/ticket/manzhan-ticket` 下执行。

```bash
# A. 小程序文件全集与行数（预期 16 个文件 / 490 行）
find manzhan-miniapp -type f | sort
find manzhan-miniapp -type f | wc -l          # 预期 16
find manzhan-miniapp -type f | sed 's/.*\.//' | sort | uniq -c
#  预期：5 js / 5 json / 3 wxss / 2 wxml / 1 md
wc -l manzhan-miniapp/app.js manzhan-miniapp/utils/*.js \
      manzhan-miniapp/pages/*/*.js manzhan-miniapp/pages/*/*.wxml

# B. 页面注册清单（预期 2 项）
cat manzhan-miniapp/app.json

# C. 工程约定 F-2：SCSS 嵌套检查（预期零命中）
grep -rn "^\s*&-" --include="*.wxss" manzhan-miniapp/

# D. 工程约定 F-1：跨端框架 / 构建痕迹（预期仅 README 说明文字命中）
grep -rniE "taro|uni-app|uniapp|@tarojs|dcloudio|webpack|vite|node_modules" manzhan-miniapp/

# E. 工程约定 F-3：跳转 API（预期仅 request.js:76 一处 switchTab）
grep -rnE "wx\.(navigateTo|switchTab|redirectTo|reLaunch|navigateBack)" manzhan-miniapp/

# F. 登录 / 支付关键 API 调用（预期零命中）
grep -rnE "wx\.login|wx\.requestPayment|wx\.requestSubscribeMessage|wx\.uploadFile" manzhan-miniapp/

# G. 契约接口调用点（预期仅 mine/index.js 引用 getAccessToken，无 get/post 业务调用）
grep -rn "utils/request" manzhan-miniapp/

# H. PRD §10 关键 UI 元素（预期零命中）
grep -rnE "票券空空捏|证件空空捏|暂无订单|暂无实名信息|你还没有选择票种|没有更多活动|暂无报名记录|去发现活动|swiper|banner|立即参与|加入购物车|立即购买" manzhan-miniapp/

# I. git 跟踪状态（预期 manzhan-miniapp/ 为 untracked）
git ls-files manzhan-miniapp | wc -l      # 预期 0
git status --short | grep "^??"
```

---

> **审计纪律声明**：本报告未修改任何既有代码或既有文档，唯一新增为 `docs/MINIAPP-FRONTEND-AUDIT.md`。所有「已实现 / 部分实现 / 未实现」判定均指向具体文件与行号；凡读不到实现的一律判定为「未实现」，未采用文档推断。后端接口缺口结论不在本报告重复，详见 `docs/IMPLEMENTATION-GAP-AUDIT.md` 与 `docs/MINIAPP-ARCHITECTURE-REVIEW.md`。
>
> **与架构师评审的分工**：`MINIAPP-ARCHITECTURE-REVIEW.md` 负责**契约符合性与工程结构**（网络层 23 条、环境配置 6 条、技术约束 15 条、目录与分层设计），本报告负责**完成度量化**（页面 18 项 / 需求 44 项 / 阻塞缺口分档 / 批次排期）。两者在同一批实测上结论**完全一致，无冲突**；v1.1 版已采纳其 E2/N12/N19/G1/G2/E6 共 5 条结论补入本报告 R-8~R-12。
