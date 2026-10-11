# 漫展票务小程序 · 进度盘点 + 文档更新方案

> 版本v1.0 ｜ 日期 2026-10-08 ｜ 编制：架构师 高见远（Gao）
> 性质：**实测盘点 + 文档治理方案**（本次**未修改任何业务文件**，唯一新增为本文件）
> 复核基线：`docs/MINIAPP-IMPLEMENTATION-PLAN.md` §3/§7/§9、`docs/PRD.md` §7、`manzhan-miniapp/` 全部 88 个跟踪文件、`manzhan-api-c/` 全部 Controller
> 下游：本文为 QA 复核与后续批次排期的**单一事实源**

---

## 0. TL;DR（结论先行）

| # | 结论 | 判定 |
|---|---|---|
| 1 | **T01~T03 已完成并通过 QA 复验**（3 份独立复验报告在档），但 **T03 存在 1 处漏项**：`behaviors/summary-tabs.js` 从未创建，T03-04 的「状态Tab behavior + 角标」未交付 | 🟠 需回填 |
| 2 | **T04~T09 六批次 100% 未开工**，实测 **0/18** 业务页面（`pages/` 下仅 3 个占位 tab + 1 个临时演示页），计划要求的 8 个组件与 15 个页面**全部缺失** | 🔴 确认初判 |
| 3 | **初判「后端已就绪」需一处订正**：api-c 实为 **14Controller / 57 mapping**（非 43；43 是契约 P0 子集）。但 **C 端 `cms` 接口 0 个**，BE-4（客服/协议）仍卡死 | 🟠 口径修正 |
| 4 | **BE-2 已解除**：`Cart`/`CartItem`/`Pass`/`PassApply` 四实体 + Mapper + Service **均已落地**（GAP-AUDIT §5.7 第 9 条「仍成立」已过期） | 🟢 已解除 |
| 5 | **BE-1 大部分解除**：`PUBLIC_GET_PATHS` 6 条游客放行已落地（events/detail/sessions/ticket-types/signup-items/messages GET），T05 真机硬卡点**已解锁** | 🟢 已解除 |
| 6 | 🔴🔴 **【盘点期间突变】正式 AppID 已回填** —— `project.config.json:6` 现为 `wx2c887a8af0ef0996`（本审计 08:52 快照时点由外部写入，**非本审计所为**），但**该改动尚未 commit**，`README.md:209/230` 仍写「TODO / 等运营提供」→ **原唯一硬阻塞已解除，文档口径需立即跟上** | 🔴→🟢 **阻塞解除** |
| 7 | **T03-05的清理时点已过期**：其验收标准「T05 结束后 `grep mockScene pages/` 零命中」当前**必然失败**（`pages/dev/board` 有 7 处命中），须在T05 收口执行 | 🟠 待执行 |
| 8 | 文档侧需**就地更新 5 份 + 新增 1 份进度看板**，共 6 处动作，详见 §3 | 📋 方案 |

> ### 🔴🔴 盘点期间的重大状态突变（务必先读）
>
> **本审计执行过程中（2026-10-08 约 08:52），`manzhan-miniapp/project.config.json` 被外部写入：**
>
> ```diff
> -  "appid": "touristappid",
> +  "appid": "wx2c887a8af0ef0996",
> ```
>
> 同时开发者工具补写了 `compileWorklet` / `packOptions` / `babelSetting` 等字段并去掉了文件末尾换行。
>
> **三点关键影响：**
> 1. **T01-06「正式 AppID 回填」这一条件项已完成** —— 原判定为「T01 唯一未完成任务」需改为「T01 全部完成」。
> 2. **§4排序建议中的线 B（等 AppID）整体解锁** —— 真机 `wx.login`、`wx.requestPayment`、`wx.requestSubscribeMessage`
>    三项原本的头号阻塞消失，**T04 全部任务（含真机段）均可立即开工**。
> 3. **该改动尚未 commit**（`git status` 显示 ` M project.config.json`），且**文档口径完全没跟上**
>    （`README.md:209` 与 `:230` 仍写「TODO / 等运营提供」，PLAN §3.1 T01-06 与 §9 T01 清单末项仍挂条件未勾）。
>    → **建议第一动作：提交该文件 + 同步 3 处文档口径**，否则下一个读者会得到「AppID 还没拿到」的错误结论。
>
> ⚠️ 本审计为**只读**任务，未修改、未提交任何业务文件；上述改动系外部（疑似微信开发者工具打开工程）写入。

---

## 1. 逐批次完成度复核（对照 PLAN §3逐行核对代码）

### 1.1 总表

| 批次 | 计划任务数 | 已完成 | 部分完成 | 未开工 | 证据（文件路径 / 行数） | 状态 |
|---|---:|---:|---:|---:|---|---|
| **T01** 地基收口 | 6 | **6** | 0 | 0 | `config/env.js` 136 行；`utils/{format,idgen,emitter,ui,api-error}.js`；`constants/{codes,enums}.js`；`app.json` tabBar 三项已改「购票/报名/我的」；`pages/mine` 已不存在；`pages/` 下 `wx.request` 零命中；`project.config.json:6` = `wx2c887a8af0ef0996` | ✅ **完成**（T01-06 AppID 已于 08-52 回填，**待 commit**） |
| **T02** 网络底座 + services + mock | 5 | **5** | 0 | 0 | `utils/request.js` 单飞续期；`services/` **15 个**服务文件共 1305 行；`services/mock/fixtures/` 11 组 + `mock/index.js`；`config/env.js:108 useMock=true`、`:117 mockScene='ok'` | ✅ 完成 |
| **T03** 组件与 behaviors | 5 | **4** | 0 | 1 | 组件 **6 个**（auth-sheet/countdown/empty-state/list-footer/price/skeleton）+ `assets.js`；behaviors **3/4**；`pages/dev/board` 209 行演示页已建 | 🟠 **T03-04 部分**：`behaviors/summary-tabs.js` 缺失 |
| **T04** 登录 + 我的 | 5 | 0 | 0 | **5** | 缺 `pages/auth/login`；缺 `components/avatar-nickname`；`pages/user/index.js` 仅 **17 行**（仅 `auth.getSession().hasToken`）| 🔴 未开工 |
| **T05** 浏览域 | 7 | 0 | 0 | **7** | 缺 `pages/event/detail`、`pages/event/message`；缺 `components/{event-card,ticket-type-tag}`；`pages/index/index.wxml` 仅 **22 行**（标题+dev 面板），无 Banner/四宫格/列表 | 🔴 未开工 |
| **T06** 交易域 | 6 | 0 | 0 | **6** | 缺 `pages/{realname/index,cart/index,pay/result}`；缺 `components/{realname-item,cart-item}`；`services/realname.js` 51 行但零页面调用方 | 🔴 未开工 |
| **T07** 资产域 | 6 | 0 | 0 | **6** | 缺 `pages/{order/list,order/detail,ticket/list,ticket/detail}`；缺 `components/{order-card,ticket-card}` | 🔴 未开工 |
| **T08** 报名闭环 | 5 | 0 | 0 | **5** | `pages/signup/index.wxml` 仅 **8 行**（「功能建设中」）；缺 `pages/signup/records` | 🔴 未开工 |
| **T09** P1 收尾 | 6 | 0 | 0 | **6** | 缺 `pages/{pass/list,coupon/list,redeem/index,transfer/index}` | 🔴 未开工 |
| **合计** | **51** | **15** | 0 | **36** | — | 完成度 **29.4%**（15/51），未开工 **70.6%** |

> **口径说明**：T03-05（组件预演看板）计入 T03 的 5 项之内但其**验收标准尚未满足**（见 §1.3），
> 故 T03 实为「4 完成 + 1 待收口」而非「4/5 达成」。

### 1.2 页面完成度（对齐 PRD §7 的 18 页）

| 状态 | 页数 | 页面 |
|---|---:|---|
| ✅ 正式实现（承载 PRD 关键元素） | **0** | — |
| ⬜ 占位骨架 | **3** | `pages/index/index`（22 行 wxml）、`pages/signup/index`（8 行）、`pages/user/index`（8 行） |
| ⚠️ 临时演示页（PRD §7 之外，须删） | 1 | `pages/dev/board`（209 行 js / 131 行 wxml） |
| ⬜ 完全缺失 | **15** | `auth/login`、`signup/records`、`event/detail`、`event/message`、`cart/index`、`pay/result`、`ticket/list`、`ticket/detail`、`order/list`、`order/detail`、`realname/index`、`pass/list`、`coupon/list`、`redeem/index`、`transfer/index` |

**页面完成率 = 0 / 18 = 0%**（与 PLAN §7 表中 T03 行「页面累计 0」的记法一致 —— 该行口径为「严格已实现」，**无需订正**）。

> ✅ **初判确认**：PLAN §7 的完成度曲线（起点/T01/T02/T03 页面均为 0）**与代码完全吻合**，不需修正。
> 唯一需在文档中显式说明的是：PLAN §7「起点（现状）」行写 `0（2 占位）`，
> 而当前实测为 `0（3 占位 tab + 1 临时演示页）` —— 因 T01-02 新增了 `pages/signup` 占位，属**预期演进**，仅需在看板注明。

### 1.3 T05 批次是否包含删除 `pages/dev/board` 的收口动作？—— **是，且当前未执行**

三处独立来源相互印证：

| 来源 | 行号 | 原文 | 判定 |
|---|---|---|---|
| PLAN §3.3 T03-05 验收标准 | `:214` | 「**T05 结束后演示入口必须删除**（`grep -rn mockScene manzhan-miniapp/pages` 零命中）」 | T05 收口动作 |
| PLAN §3.3 T05 各任务「修改文件」列 | `:242`-`:248` | T05-01/02 均修改 `pages/index/index.*`，**未列** `pages/dev/board` | ⚠️ **覆盖缺口**（见下） |
| 小程序 README「纪律与清理时点」 | `:202-203` | 「`pages/dev/board`（文件头标 `TEMP-T03`）… **T05 批次收口时必须删除四件套并从 `app.json` 的 pages 移除**（QA grep「TEMP-T03」验证）」 | T05 收口动作 |

**实测当前状态（未收口）**：

```
$ grep -rn "TEMP-T03" manzhan-miniapp/
pages/dev/board.js:2    * TEMP-T03 · 组件/behavior 演示页（开发期专用）。
pages/dev/board.js:5    * （QA 会 grep「TEMP-T03」验证清理完成…）
pages/dev/board.wxml:1  <!-- TEMP-T03 · …（T05 收口时删除本页并从 app.json 移除） -->

$ grep -rn "mockScene" manzhan-miniapp/pages/
pages/dev/board.js:27,29,64,71,72,74   # 6 处命中
pages/dev/board.wxml:8# 1 处命中
```

**⚠️ 发现一处计划覆盖缺口（须补）**：T03-05 的清理对象写的是 `pages/index/index.js/.wxml` 里的「演示入口」，
而实际落地形态是**另建的 `pages/dev/board` 独立页**（README 已按实际形态更新）。
PLAN §3.5 T05-01/02 的「修改文件」列**没有一行包含 `pages/dev/board`**，
导致按PLAN 逐条执行 T05 时，**不会有任何一条任务触发该删除** → 演示页会永久残留进正式包。

> **处置建议**：在 PLAN §3.5 T05-01 的「修改文件」列补入
> `pages/dev/board.*`（删除四件套）+ `app.json`（移除 pages 第 4 项），
> 使清理动作与 T05-02「重写首页」同批落地。这是**计划本身的缺陷**，不是执行偏差。

---

## 2. 已过时文档的逐份诊断（含具体行号）

### 2.1 `MINIAPP-IMPLEMENTATION-PLAN.md`（71.9 KB）—— 🔴 需更新

| 行号 | 现文 | 过时原因 | 建议改法 |
|---|---|---|---|
| `:706` | `## 附录 A：批次执行可复核命令（仓库根 D:/Project/ticket/manzhan-ticket 下执行）` | ① 仓库根已拆为三仓，小程序在 **`D:/Project/ticket/manzhan-miniapp`**（独立仓）；② Windows 盘符已变 | 改为分仓双根表述：前端命令在 `manzhan-miniapp/` 下执行、后端命令在 `manzhan-ticket/` 下执行；盘符改 `D:/Project/ticket/…`，Git Bash 风格 `/f/ticket/…` |
| `:722` | `git ls-files manzhan-miniapp \| wc -l   # T01 前应为 0，T01 后 > 0` | 命令在独立仓执行会恒为 **0**（路径前缀不存在），且已被实际完成 | 改为 `git ls-files \| wc -l`（当前 88）；备注「拆仓后 T01 已完成，现 88」 |
| `:725-727` | `grep -rn "utils/request" manzhan-miniapp/pages` | 同上，路径前缀失效，恒0 命中 = **假通过**（纪律检查形同虚设） | 去掉 `manzhan-miniapp/` 前缀，否则复核会误判为通过 |
| `:730-731` | `ls manzhan-miniapp/pages` ＋「期望与 PRD §7 的 18 页目录一致」 | 同上失效；且「期望一致」在 T04~T09 未开工时**必然不成立**，会制造假告警 | 改为 `ls pages` ＋ 期望口径改为「T09 后与 18 页一致；当前 3 占位 + 1 临时页属预期」 |
| `:710-711` | `# 空输出 = 仍 0 个 mapping（2026-10-07 复核结果）` | 注释已过期：**14 Controller / 57 mapping** | 注释改为「2026-10-08 实测 14 Controller / 57 mapping；43 为契约 P0 子集」 |
| `:714-715` | `sed -n '45,60p' …SecurityConfig.java` ＋「期望出现 … 等 8 条」 | 行号漂移（白名单已移至 `:85-105`），且**实际是 6 条 GET + 3 条 POST**；`/api/cms/**` 未实现 → 期望值本身错 | 改行号为 `:85-105`；期望改为「6 条 GET 游客放行已就绪；`/api/cms/**` 待补（T09-04 卡点）」 |
| `:718-719` | `ls …/order/entity/ …/ticket/entity/ \| grep -E "Cart\|Pass"` | **已全部落地**，该检查现为负向断言 | 反转为「期望有输出」；并注明Cart/Pass 四实体 + Mapper + Service 已于 10-08 提交就绪 |
| `:512` | 起点行 `0（2 占位）` | 当前为 3 占位 tab（signup 为 T01-02 新增） | 加脚注「T01-02 新增 signup 占位，实为 3 占位 + 1 临时演示页」 |
| `:236`、`:252` | T05 标题「真机『未登录可浏览』被 BE-1 硬卡死」＋ `:252` 单点依赖警告框 | **BE-1 已解除**（6 条 GET 放行） | 改为「BE-1 已解除（2026-10-08），真机『未登录可浏览』可验收」；警告框改为绿色 ✅ 状态说明 |
| `:561`、`:579`、`:580` | R16「domain 缺 Cart/CartItem/Pass/PassApply → 后端 BE-2」、X-3 同款 | BE-2 已解除 | 风险表标注「🟢 已解除（2026-10-08）」 |
| `:214` | T03-05「T05 结束后删除演示入口（grep mockScene pages 零命中）」 | 计划未把 `pages/dev/board` 列入 T05 任何任务的修改文件（见 §1.3） | 在 §3.5 T05-01 修改文件列补`pages/dev/board.*` + `app.json` |
| `:736-737` | 尾注「下一步建议：从 **T01** 开工」 | T01~T03 已完成 | 改为「T01~T03 已完成（QA 复验在档）；下一步 T04；AppID 已回填（未 commit）」 |
| `:147`（§3.1 T01-06行） | 「若本批拿不到则在验收单记 TODO」 | AppID 已拿到 | 该条件项改为 ✅ 已完成，建议在验收单勾掉并补commit 记录 |
| `:602`（§9 T01 清单末项） | 「（条件项）正式 AppID 已回填，或验收单明确记录 TODO」 | 同上 | 勾选为已完成|

> 📌 **规模提示**：全文共 **20 处** `manzhan-miniapp/` 路径前缀（PLAN 内嵌于后端仓语境），
> 拆仓后这些引用需统一加一句「小程序路径相对 `manzhan-miniapp/` 仓根」的口径说明，
> 避免逐行改 20 处造成 diff 噪音。

### 2.2 `KICKOFF-ASSESSMENT.md`（40.9 KB）—— 🟡 已有批注层，需补第 9 条

| 行号 | 现状 | 建议 |
|---|---|---|
| `:7-9` | 已有 `2026-10-01` 批注说明块 + 9 条对照表，图例完备（🟢已解除/🔴已过期/🟡仍成立/🟠口径修正） | **保留，勿删**。这套批注机制就是本仓文档治理的既定范式 |
| `:24`（表第 9 条） | 「domain 缺失实体 cart/cart_item/pass/pass_apply →实测**仍无**…**T02 未开工**」判🟡仍成立 | **必须订正为 🟢 已解除** —— 实测 `Cart`/`CartItem`/`Pass`/`PassApply` 四实体 + 4 Mapper + `CartService` 全部存在于 `manzhan-domain`，随commit `9e1f056`（10-08）落地 |
| 表第 6 条 | 「api-c 现 17 个 java / 1042 行」 | **已过期** → 实测 **88 个 java**（`find manzhan-api-c -name "*.java" \| wc -l`） |
| — | 无「api-c 零 Controller」条 | **新增一条**：原判「零 mapping/零 Controller」→ 现**14 Controller / 57 mapping**，X-1 风险解除 |
| — | 无拆仓说明 | **新增一条**：小程序前端已拆为独立仓 `manzhan-miniapp`（commit `65c8fd3` + `a6dad87`） |
| — | 无 AppID 条 | **新增一条**：🔴 原判「AppID 占位 `touristappid` 阻塞真机」→ 🟢 **已解除**（`wx2c887a8af0ef0996`，2026-10-08 08:52 回填，**⚠️ 尚未 commit**）。R-1/R-17 关闭 |

> 💡 建议在现有 `2026-10-01` 批注块**之后**新起一个 `## ⚠2026-10-08 批注说明（必读）` 块，
> 沿用同一图例，**追加** 10-08 批次结论 —— 与既有风格一致，且不破坏 10-01 的历史追溯链。

### 2.3 `IMPLEMENTATION-GAP-AUDIT.md`（38.2 KB）—— 🔴 核心结论已过期，必须加批注

| 行号 | 现文 | 过时原因 | 建议 |
|---|---|---|---|
| `:12` | 「C 端…**零 mapping、零 Controller、零 DTO**…T02～T05 全部未开工」 | 与代码完全脱节 | 顶加`2026-10-08` 批注块；该行原位加 🟢 批注脚注 |
| `:242` | 「api-c 现 17 个 java」 | → **88 个 java** | 数字更新 |
| `:245` | 「domain 缺失四实体 → ✅ **仍然成立**」 | → **已解除** | 翻转为 🟢 已解除，附证据路径 |
| `:292` | 「全部命令在仓库根 `D:/Project/ticket/manzhan-ticket` 下执行」 | 盘符 + 拆仓双失效 | 改盘符；后端命令保留在该仓（但须标注小程序相关命令已移至独立仓） |
| `:93` | §6 的 `API-C-101`~`120` 共 20 条「**全部缺失**」 | 需实测确认（本次未逐条对账） | 建议由 QA 按契约 §6 逐条复核后再改，**不要先改数字** |

> ⚠️ 该文档是 GAP-AUDIT 与 FRONTEND-AUDIT 的**上游基线**（FRONTEND-AUDIT `:4` 明确引用它），
> 它的过期会**连带**使两份报告的引用失效。**必须加批注块，不能沉默。**

### 2.4 `MINIAPP-FRONTEND-AUDIT.md`（38.5 KB）—— 🔴 审计对象已整体重建，需加定位声明

| 行号 | 现文 | 过时原因 | 建议 |
|---|---|---|---|
| `:4` | 「全部 **16** 个文件的逐行读取」 | 现为 **88 个文件 / 7712 行** | 加定位声明（见下） |
| `:19` | 「18 个 PRD 页面仅落地 2 个占位页，44 条需求零条真正满足」 | 现为 3 占位（signup 为后增）；**「零条满足」口径已变** —— SYS-004（T03 达成「满足」）等已达成 | 加批注 |
| `:23` | 「审计范围内文件总数 **16**…代码 **490 行**」 | → **88 文件 / 7712 行** | 加批注；**保留原数字**（审计快照性质） |
| `:27` | 「页面完成率 0%（含骨架占位 11.1%）」，`pages/mine` | 路径已由 `mine` 改为 `user`（T01-02 完成） | 加批注 |
| `:44`、`:60`、`:145`、`:275` | 大量 `pages/mine/index.*` 引用 | 路径已不存在 | 加批注说明路径已收口，**不必逐条改**（历史取证价值） |
| `:243` | 「R-11缺 `utils/format.js`」 | 已落地（`utils/format.js` 212 行） | 加批注 |
| `:233` | 「R-1 AppID 仍为占位 `touristappid`」 | 🟢 **已解除**（08-52 回填 `wx2c887a8af0ef0996`，待 commit） | 标注「🟢 已解除」 |
| `:284` | 附录 A「预期 16 个文件 / 490 行」 | → 88 文件 | 加批注 |

> **定位建议（二选一，推荐前者）**：
> **方案 A（推荐）**：就地加顶部「⚠ 2026-10-08 状态声明」块——本文为 **2026-10-06 的 T01期快照**，
> 审计对象已于 10-07/10-08 重建为 88 文件 / T01~T03 已完成态；**本文数字不可再作为现状引用**，
> 现状见 `MINIAPP-PROGRESS-STATUS.md`。保留全文供追溯。
> **方案 B**：另起 v2.0 重审。**不推荐** —— 16→88 文件的重审成本高，而 10-08 已有 3 份 T0x 复验报告覆盖了T01~T03 的验收，v2.0 会与之重复。

### 2.5 `MINIAPP-T01/T02/T03-VERIFICATION.md`（45.0 / 21.9 / 12.6 KB）—— 🟢 定位为「基线验证档案」，但 T03 需补漏项

三份报告**性质是「对特定 commit 的独立复验取证」**，commit hash（`b44b3c4`/`b9c4b69`、`76191de`、`2fda9f7`）永久有效，
**本身不会过期**，**不应改数字**。建议：

| 文档 | 定位 | 建议动作 |
|---|---|---|
| T01-V（`:12` 已自带两轮结论说明） | 基线验证档案 | 顶部加一行「归档说明：本文为commit 快照，现状见 PROGRESS-STATUS」 |
| T02-V | 基线验证档案 | 同上 |
| **T03-V** | 基线验证档案 **+ 需补一处漏项** | 🟠 **`behaviors/summary-tabs.js` 从未创建**，而 PLAN §3.3 T03-04（`:213`）明确要求「`behaviors/summary-tabs.js`」；T03 报告 `:12` 判 PASS 但未覆盖该文件（全仓 `grep summary-tabs` **0 命中**） |

> 🔴 **这是一个真实的交付漏项，不是文档问题**：T03-04 计划 4 个 behaviors，实交 3 个。
> T04-04 将要依赖 `summary-tabs.js`（「三分组卡与状态角标」依赖它渲染 summary 角标）。
> **必须在启动 T04 前补做**（约 40 行），否则 T04-04 会卡住。
> 建议：**新增** `MINIAPP-T03-GAP-CLOSURE.md`（或在 T03-V 末尾追加「八 · 复验后补记」章节），
> 记录该漏项的发现、原因、修复人与修复时点。

### 2.6 `MINIAPP-ARCHITECTURE-REVIEW.md`（47.8 KB）—— 🟡 结论方向仍有效，需加时效标注

| 行号 | 现文 | 判定 |
|---|---|---|
| `:4` | 「评审对象：`manzhan-miniapp/`（**16 个文件**）」 | 🔴 文件数已变（88），加批注 |
| `:11` | 「缺契约必填头 `X-Client-Version`」 | 🟢 **已解除**（T02-01 完成） |
| `:11` | 「完全没有 `refresh` 静默续期」 | 🟢 **已解除**（T02-02 单飞队列完成） |
| `:11` | 「环境开关手工切且无 trial/release 感知」 | 🟢 **已解除**（T01-03 `config/env.js` 完成） |
| — | 「API-C-032 POST 共用路径」的匿名发留言风险 | 🟢后端已用 `PUBLIC_GET/POST_PATHS` 按方法声明规避（`SecurityConfig.java:79-105`） |

> **结论**：评审提出的 3 条网络层硬缺口**已全部消解**，评审的**前瞻性价值成立**。
> 建议顶部加「本文为 T01 期评审，3 条网络层缺口已由 T01/T02 消解」的时效标注。

---

## 3. 「改」还是「新写」的判断

### 3.1 判定原则（沿用本仓既有范式）

本仓已确立「**原文一律保留，仅在原位追加批注，不删改**」的文档治理传统
（见 `KICKOFF-ASSESSMENT.md:7-9` 批注说明块）。**沿用此范式**——
审计类/评估类文档的历史数字本身就是决策依据，删改会破坏追溯链。

### 3.2 逐份「就地更新」清单

| # | 文档 | 动作 | 优先级 | 预估工作量 |
|---|---|---|---|---|
| U1 | `MINIAPP-IMPLEMENTATION-PLAN.md` | 附录 A 全部命令改双仓路径与新期望值；§3.5 T05-01 补 `pages/dev/board` 删除动作；§7 起点行加脚注；R16/X-3/§3.5 的 BE-1/BE-2 标「已解除」；尾注改为「T04 下一步」 | **P0** | 约 1.5 h |
| U2 | `IMPLEMENTATION-GAP-AUDIT.md` | 顶部加 `2026-10-08` 批注块（沿用 KICKOFF 图例）；`:245` 四实体条翻转；`:242` java 数更新；`:292` 盘符修正 | **P0** | 0.5 h |
| U3 | `MINIAPP-FRONTEND-AUDIT.md` | 顶部加「状态声明」块，声明本文为 10-06 快照、16→88 文件、路径 mine→user 已收口 | **P0** | 0.5 h |
| U4 | `KICKOFF-ASSESSMENT.md` | 追加 `2026-10-08` 批注块：订正第 6/9 条、新增 4 条（Controller 落地 / cms 缺失 / 拆仓 / **AppID 已解除**） | **P1** | 0.5 h |
| U5 | `MINIAPP-ARCHITECTURE-REVIEW.md` + T01/T02/T03-V 三份 | 各加一行归档/时效标注（T03-V 另加漏项补记章节） | **P1** | 0.5 h |

### 3.3 建议「新增」清单

| # | 新文档 | 是否必要 | 理由 |
|---|---|---|---|
| **N1** | **`MINIAPP-PROGRESS-STATUS.md`** | ✅ **强烈建议** | 现有 17 份文档**全部是「某一时刻的快照」**，没有任何一份能回答「现在到哪了」。这是本次任务暴露的核心文档缺口。详见 §3.4 完整大纲 |
| **N2** | `MINIAPP-T03-GAP-CLOSURE.md` | 🟡 可选 | 记录 `summary-tabs.js` 漏项。若团队偏好「一个commit 一份验证报告」，则追加到 T03-V 末尾而不新建 |
| ~~N3~~ | ~~新的逐批次验证报告~~ | ❌ 不建 | 未来 T04~T09 的验证报告应按现有 T0x-V 命名法顺延 |

### 3.4 `MINIAPP-PROGRESS-STATUS.md` 完整大纲

>定位：**唯一活文档（living document）**，每次批次交付后更新；其余 17 份均为不可变快照。

```markdown
# 小程序开发进度看板（manzhan-miniapp）

> 版本 v1.0 ｜ 快照日期 YYYY-MM-DD ｜ 维护者：架构师
> 定位：**唯一活文档**。每次批次交付后更新；其余 docs/*.md 为不可变快照，不得引用其数字作为现状。
> 复核命令见 §6（一律在 /f/ticket/manzhan-miniapp 下执行，Git Bash）。

## 1. 一句话现状
   [T01~T03 已完成（3 份 QA 复验在档）；T04~T09 未开工；页面 0/18；
    正式 AppID 已回填 wx2c887a8af0ef0996（⚠️ 待 commit）；
    唯一真阻塞 = C 端 /api/cms/** 未实现（卡 T09-04）]

## 2. 三仓状态一览
   表格：仓库 | 路径 | 分支 | HEAD | 工作区 | 最近提交日期 | 文件数

## 3. 批次完成度看板   ← 本文核心表
   表格列：
   | 批次 | 计划任务 | 完成 | 部分 | 未开工 | 页面净增 | P0 累计(/28) | 状态 | QA 报告 |
   状态取值：🔴未开工 / 🟡部分（含阻塞原因）/ ✅完成 /⛔卡外部依赖
   每批下方挂该批的「验收卡链接」

## 4. 阻塞项登记
   表格列：
   | ID | 阻塞项 | 卡住哪些任务 | 类型 | 责任人 | 状态 | 解除条件 | 登记日期 |
   类型取值：外部依赖（UI 稿/商户号/模板 ID）/ 后端 / 前端待补 / 环境
   当前初始行：B1 前端漏项 behaviors/summary-tabs.js（卡 T04-04）★ 需最优先
                B2 C 端 /api/cms/** 未实现（卡 T09-04）★ 需后端
                B3 AppID 未绑定商户号（卡 T06-06 支付）★ 需运营
                B4 订阅消息模板 ID 未提供（卡 T09-05）★ 需产品
                B5 project.config.json 的 AppID 回填未 commit（卡文档口径）
                B3 behaviors/summary-tabs.js 漏项（卡 T04-04）

## 5. 后端就绪度对照
   5.1 接口覆盖：| 契约分组 | 契约条数 | 已实现 | 缺口 | 备注 |
       （P0 43 /§6 P1-P2 20 / cms 2 条未实现）
   5.2 免登录白名单：| 路径 | 方法 | 状态 | 契约编号 |
   5.3 领域实体：Cart / CartItem / Pass / PassApply 四实体落地状态

## 6. 架构纪律 7 条 + 复核命令
   逐条：纪律 | 检查命令 | 期望 | 当前实测 | 结论
   （命令清单直接复用本审计 §5，Git Bash 可跑）

## 7. 遗留技术债登记
   表格：ID | 描述 | 来源报告 | 影响面 | 计划闭环批次 | 状态

## 8. 下一批次启动条件（Definition of Ready）
   逐条勾选式；未全绿不启动 T0x

## 9. 文档地图与快照状态
   表格：文档 | 版本 | 日期 | 性质（活文档/快照） | 是否可引为现状 | 批注块日期

## 10. 变更记录
   表格：日期 | 版本 | 变更 | 依据提交
```

**需要填的表格字段清单**（供 Engineer/QA 后续维护时对齐，避免每次重新想列）：

| 表 | 必填字段 |
|---|---|
| §2 三仓 | 仓库名 / 绝对路径 / 分支 / HEAD sha / 工作区是否干净 / 提交数 / 跟踪文件数 |
| §3 批次看板 | 批次号 / 计划任务数 / 完成数 / 部分完成数 / 未开工数 / 页面净增数 / P0 累计分子 / 状态 / QA 报告文件名 |
| §4 阻塞项 | 阻塞ID / 描述 / 卡住的任务号 / 类型 / 责任人 / 状态 / 解除条件 / 登记日期 |
| §5.1 接口 | 契约分组 / 契约条数 / 已实现条数 / 缺口条数 / 备注 |
| §5.2 白名单 | 路径 / HTTP 方法 / 是否放行 / 对应契约编号 |
| §6 纪律 | 纪律条目 / 检查命令 / 期望结果 / 实测结果 / 结论 |
| §7 技术债 | 债务ID / 描述 / 来源报告行号 / 影响面 / 计划闭环批次 / 状态 |
| §9 文档地图 | 文档名 / 版本 / 日期 / 性质 / 可否引为现状 / 批注块日期 |

---

## 4. 下一步批次排序建议（T04~T09）

### 4.1 前置阻塞澄清（实测结论）

| 阻塞 | 原判| 实测 | 结论 |
|---|---|---|---|
| **BE-4 正式 AppID** | 卡 T04 | 🔴~~`project.config.json:6` = `touristappid`~~ → ✅ 现为 `wx2c887a8af0ef0996`（08-52 回填，**待 commit**） | 🟢 **已解除**，线B 全部解锁 |
| **BE-1 游客白名单** | 卡 T05 真机 | `SecurityConfig.java:85-105` 已放行 6 条 GET | 🟢 **已解除**，T05 真机可验收 |
| **BE-2 四实体** | 卡 T06/T09 | 四实体 + Mapper + Service 全落地 | 🟢 **已解除** |
| **BE-3 后端接口组** | 卡各批| 14 Controller / 57 mapping | 🟢 大部分就绪 |
| **BE-5 C 端 cms** | 卡 T09-04 | `find . -name "*Cms*.java"` → 仅 `manzhan-api-admin`，**api-c 下 0 个** | 🔴 **仍成立**（新发现） |

### 4.2 排序建议：**不必严格按T04→T09 串行**，建议按「可推进度」重排为3 条并行线

> 理据：T01~T03 已完工、后端 57 接口就绪、**正式 AppID 已回填** → **当前已无「等外部」的前置阻塞**。
> 唯一需要前端先补的是自身漏项 `behaviors/summary-tabs.js`。
> 因此**可以且应该立刻全速推进**，但仍建议按依赖分线，避免 T04~T09 盲目铺开。

#### 线 A（纯 UI + mock，可立即开工）—— 建议主线

| 序 | 批次/任务 | 为何可推进 | 依赖 |
|---|---|---|---|
| **A0** | 🔧 **补做 `behaviors/summary-tabs.js`**（约 40 行） | T03-04 漏项；**T04-04 的前置**，不补则 T04-04 卡住。**建议作为 T04 启动前的第一个动作** | 无 |
| A1 | **T04-01** 登录授权页 `pages/auth/login`（页面 + 交互 + 回落链路） | AppID 已就绪，`wx.login` → API-C-001 可**直接真机联调**；mock 通路亦可先搭 | A0 |
| A2 | **T04-03 + T04-04 + T04-05** 我的首页重写 + 三分组卡 + 首页四宫格（改用 mock 角标） | 全为 UI + services 已有方法；角标数据 mock 可造（但依赖 A0 的 `summary-tabs`） | A0 |
| A3 | **T05-01~T05-06** 浏览域全部（Banner / 活动列表 / 详情三Tab / 票种 / 场次） | `useMock=true` 下 fixture 已就绪（`fixtures/event.js`）；**BE-1 已解除**，后端已通，**甚至可直连真接口验收** | A1/A2 |
| A4 | **T05 收口**：删除 `pages/dev/board` 四件套 + 从 `app.json` 移除 | T03-05 的验收标准（`grep mockScene pages/` 零命中）| A3 |
| A5 | **T06-01 + T06-02** 实名管理页 + `40110` 分流回跳 | 不依赖支付；实名接口 API-C-028~030 已实现 | A3 |
| A6 | **T08-01~T08-03** 报名首页 / 项目列表 / 报名记录 | 报名接口 API-C-023~027 已实现；纯 UI+列表 | A3 |
| A7 | **T07-01~T07-05** 订单 + 票券列表详情 | 订单/票券接口 API-C-014~022 已实现；退款 API-C-033~035 已实现 | A5 |
| A8 | **T06-03~T06-05** 购物车 + 加购 + 下单（**不含支付起调**） | Cart 接口 API-C-009~012 已实现（BE-2 已解除） | A5, A7 |
| A9 | **T09-01 / T09-03** 通行证 + 转让 | Pass/Transfer 接口已实现（API-C-036~042） | A5 |
| A10 | **T09-02** 优惠券/兑换码**占位页** | 契约 §6 仅清单 → 按计划只做「未开放」占位，不调接口 | — |

#### 线 B（**原等 AppID，现已解锁**）—— 真机 / 支付 / 订阅消息

> ✅ **AppID 已回填，线 B 不再被外部阻塞**，可与线 A 并行推进。
> ⚠️ 但**仍需真机环境 + 后端联调就绪**；其中 B3 支付额外要求**AppID 已绑定商户号**、`/api/pay/notify` 公网可达，
> B4 订阅消息额外要求**产品提供订阅模板 ID**（这两项属运营/产品侧，非前端可自解）。

| 序 | 任务 | 前置条件 | 备注 |
|---|---|---|---|
| **B1** | **T04-01 真机段** `wx.login` → API-C-001 换 token → 回来源页 | AppID ✅ + 后端 `wx-login` 可用 | **可立即做**，验证 N9/重开登录链路 |
| **B2** | **T04-02 真机段** 半屏授权弹层真机表现 | 真机 | 与 B1 同批验证 |
| **B3** | **T06-06** `wx.requestPayment` 支付起调 + 支付结果页 | ⚠️ AppID **绑定商户号** + `/api/pay/notify` 公网可达 | **需运营确认商户号绑定**，非纯前端可解 |
| **B4** | **T09-05** `wx.requestSubscribeMessage` 订阅消息授权 | ⚠️ 真机 + **订阅模板 ID（产品提供）** | **需产品给模板 ID** |
| **B5** | **T09-06** mock 分批退役 + 全链路回归（`useMock=false` 走真接口） | 全部域联调通过 | 建议**最后**做，随 T09 收口 |

#### 线 C（**需外部/后端补齐**）—— 不由前端单独决定

| 序 | 阻塞 | 卡住 | 需要谁 |
|---|---|---|---|
| **C1** | 🟢 **正式 AppID 回填** —— **已完成**（`wx2c887a8af0ef0996`），但 ⚠️ **改动未 commit**，且 `README.md:209/230` 仍写「TODO / 等运营提供」 | 文档口径（不卡开发） | **前端**（提交 + 同步文档，本审计无权代做） |
| **C2** | 🔴 **C 端 `/api/cms/config`、`/api/cms/agreement` 未实现** | **T09-04** 联系客服与协议 | **后端**（api-c 缺 CmsController，管理端有 CmsController 但 C 端无） |
| **C3** | 🟡 tabBar 图标（U5）、主色冻结（U7）| 体验观感 | **UI / 产品** |
| **C4** | 🟡 `pass.status` 数据源口径（README 遗留 #3） | T09-01 四态 Tab | **后端/产品** |
| **C5** | 🟡 **AppID 是否已绑定微信商户号** | **T06-06** `wx.requestPayment` | **运营**（B3 的真实前置） |
| **C6** | 🟡 **订阅消息模板 ID** | **T09-05** `wx.requestSubscribeMessage` | **产品**（B4 的真实前置） |

### 4.3 关键排序结论（一句话）

> **T01~T03 已完工、正式 AppID 已回填 → 当前无任何外部前置阻塞，可以立即全速推进 T04。**
>
> **建议的第一个动作不是写页面，而是两件收口事：**
> ① **提交 `project.config.json`**（AppID 已到位但未 commit，且 README 口径未跟上）；
> ② **补做 `behaviors/summary-tabs.js`**（T03-04 漏项，约 40 行，不补则 T04-04 卡住）。
>
> 之后主线顺序：**T04 登录页 +「我的」首页（A1/A2）→ 浏览域 A3 → T05 末尾删演示页 A4**
> → 实名 A5 → 报名 A6 → 资产域 A7 → 购物车下单 A8 → 通行证/转让 A9 → 占位页 A10，
> 期间并行推线 B（真机/支付/订阅），最后随 T09 做 mock 退役回归（B5）。
>
> **唯一真正需要别人给东西的只剩两件**：C2（C端 cms 接口，后端）与 C5/C6（商户号、订阅模板 ID，运营/产品）。
> **不建议**严格按 T04→T09 串行铺开——按依赖分线推进效率更高，且能尽早让 `summary-tabs`、演示页清理这类漏项暴露出来。

---

## 5. 可复核命令清单（Git Bash，路径 `/f/ticket/...`）

> 全部命令可在 **Git Bash** 下直接粘贴执行。小程序命令在 `/f/ticket/manzhan-miniapp`，后端命令在 `/f/ticket/manzhan-ticket`。
> 每条均给出 **2026-10-08 实测期望值**，便于 QA 快速判定通过/失败。

### 5.1 文件与规模计数

```bash
cd /f/ticket/manzhan-miniapp

# N1 跟踪文件总数（期望 88）
git ls-files | wc -l

# N2 代码行数（js+json+wxml+wxss，不含 README；期望 7712）
find . -type f \( -name "*.js" -o -name "*.json" -o -name "*.wxml" -o -name "*.wxss" \) \
  -not -path "./.git/*" -exec cat {} + | wc -l

# N3 提交数与 HEAD（期望 1 次提交 a6dad87）
git log --oneline | wc -l && git log --oneline -1

# N4 工作区是否干净（期望空输出）
git status --short

# N5 分层文件数（期望 behaviors3 / components25 / config1 / constants2 / pages16 / services27 / utils7）
for d in behaviors components config constants pages services utils; do
  printf "%-12s %s\n" "$d" "$(find $d -type f | wc -l)"
done

# N6 services 层规模（期望 15 个服务文件）
ls services/*.js | wc -l

# N7 mock fixtures 组数（期望 11）
ls services/mock/fixtures/*.js | wc -l
```

### 5.2 页面计数与PRD 对账

```bash
cd /f/ticket/manzhan-miniapp

# N8 页面目录（期望仅 4 个子目录：dev / index / signup / user）
find pages -type d

# N9 正式页面数（期望 3，全部为占位；PRD §7 要求 18 → 完成度 0/18）
for p in index/index signup/index user/index auth/login signup/records \
         event/detail event/message cart/index pay/result ticket/list ticket/detail \
         order/list order/detail realname/index pass/list coupon/list redeem/index \
         transfer/index; do
  [ -f "pages/$p.js" ] && echo "✅ $p" || echo "⬜ $p"
done

# N10 app.json 注册页面（期望 4 条，含 pages/dev/board）
grep -oE '"pages/[a-z/]+"' app.json

# N11 app.json tabBar 三项（期望 购票/报名/我的，且第3项 = pages/user/index）
grep -A2 '"pagePath"' app.json | grep -E "pagePath|text"

# N12 是否残留 pages/mine（T01-02 已收口，期望不存在）
ls pages/mine 2>/dev/null || echo "✅ pages/mine 已不存在"
```

### 5.3 架构纪律 7 条（核心，全部期望零命中/合规）

```bash
cd /f/ticket/manzhan-miniapp

# D1【红线】页面不得出现原生 wx.request —— 页面必须走统一网络层
#    期望 0 命中
grep -rn "wx.request" pages/ || echo "✅ D1 通过"

# D2【红线】页面不得直接 require 网络层
#    期望 0 命中（页面只准依赖 services/）
grep -rn "utils/request" pages/ || echo "✅ D2 通过"

# D3【红线】URL 字面量只准出现在 services/
#    期望 pages/ 下 0 命中
grep -rnE "'/api" pages/ || echo "✅ D3 通过"

# D4【临时页纪律】TEMP-T03 标记必须只出现在 pages/dev/board
#    ⚠️ 期望（当前）：3 处命中，全在 pages/dev/board —— T05 收口后应为 0
grep -rn "TEMP-T03" pages/ components/ services/ utils/ behaviors/ app.js

# D5【临时页纪律】mockScene 不得残留在pages/
#    ⚠️ 期望（T05 收口后）：0 命中；当前 7 处，全在 pages/dev/board
grep -rn "mockScene" pages/ || echo "✅ D5 通过（T05 收口后）"

# D6【金额出口唯一】/100 与 toFixed 只能出现在 utils/format.js
#    期望：仅 format.js:86 命中；countdown 的 /1000 是时间换算，合规
grep -rn "/100\|toFixed" --include="*.js" --include="*.wxml" . | grep -v "utils/format.js"
#    或精确核验唯一出口
grep -n "value / 100" utils/format.js     # 期望 1 命中（fen2yuan）

# D7【样式纪律】WXSS 禁 SCSS 嵌套 &-（期望 0 命中）
grep -rn "^\s*&-" --include="*.wxss" . || echo "✅ D7 通过"

# D8【框架纪律】无 Taro/uni-app 污染
#    期望：仅 README 说明行 + .gitignore 的 node_modules 忽略规则命中
grep -rniE "taro|uni-app|@tarojs|dcloudio|node_modules" . \
  | grep -vE "^\./README\.md|^\./\.gitignore" || echo "✅ D8 通过"
```

### 5.4 底座就绪度（验证 AppID 阻塞与 mock 状态）

```bash
cd /f/ticket/manzhan-miniapp

# N13 正式 AppID（T01-06）
#     ✅ 已回填：期望 wx 开头 32 位；实测 wx2c887a8af0ef0996（2026-10-08 08:52）
grep -n '"appid"' project.config.json

# N13b ★该回填尚未 commit —— 期望：git status 中不再出现 project.config.json
git status --short project.config.json || echo "✅ 已提交"
#    若有输出（如 " M project.config.json"）→ 需提交，否则文档口径与代码不一致

# N13c ★文档口径是否跟上（期望 0 命中，即已无「等运营提供」）
grep -n "touristappid\|等运营提供" README.md \
  || echo "✅ README 口径已同步（当前仍有命中 = 待更新）"

# N14 mock 开关现状（T09-06 逐步退役前恒为 true）
grep -n "useMock\|mockScene" config/env.js

# N15 免登录可浏览真机自测前置（dev环境点首页连通性按钮）
#      期望后端已启动 → "后端连通 ✓"
curl -s -o /dev/null -w "%{http_code}" http://127.0.0.1:8080/actuator/health
```

### 5.5 后端就绪度（独立仓 `manzhan-ticket`）

```bash
cd /f/ticket/manzhan-ticket

# N16 C 端 Controller 数（期望 14）
ls manzhan-api-c/src/main/java/com/manzhan/api/miniapp/controller/*.java | wc -l

# N17 C 端 mapping 标注总数（期望 57；注意：契约 P0 为 43 条，57 含 P1/P2）
grep -rE "@(Get|Post|Put|Delete|Request)Mapping" \
  manzhan-api-c/src/main/java/com/manzhan/api/miniapp/controller/ | wc -l

# N18 api-c java 文件总数（期望 88）
find manzhan-api-c -name "*.java" | wc -l

# N19 ★BE-1 免登录白名单：游客 GET 放行（期望 6 条，位于 SecurityConfig:85-105）
sed -n '85,105p' manzhan-api-c/src/main/java/com/manzhan/api/miniapp/config/SecurityConfig.java

# N20 ★BE-2 领域四实体（期望全部有输出= 已解除）
find manzhan-domain -name "Cart*.java" -o -name "CartItem*.java" \
  -o -name "Pass.java" -o -name "PassApply.java" | sed 's|.*/||' | sort -u

# N21 ★BE-5 C 端 cms 接口（⚠️ 期望 0命中 = T09-04 卡点）
grep -rn "/api/cms" --include="*.java" manzhan-api-c/src/main/java \
  || echo "🔴 C 端 cms 未实现（T09-04 阻塞）"

# N22 Flyway 迁移版本（期望至V11）
find . -path "*db/migration*" -name "V*.sql" | sed 's|.*/||' | sort -V | tail -3

# N23 服务端启动可验证（登录接口免登录，应返回业务错误码而非 401）
curl -s -X POST http://127.0.0.1:8080/api/auth/refresh \
  -H 'Content-Type: application/json' -d '{}' | head -c200
```

### 5.6 文档治理复核

```bash
cd /f/ticket/manzhan-ticket/docs

# N24 残留旧盘符 D:/Project（期望 0 命中）
grep -rn "D:/Project" *.md || echo "✅ 旧盘符已清理"

# N25 缺 2026-10-08 批注块的过期文档（人工确认是否已打标）
for f in IMPLEMENTATION-GAP-AUDIT.md MINIAPP-FRONTEND-AUDIT.md KICKOFF-ASSESSMENT.md; do
  printf "%-36s 批注块: " "$f"
  grep -c "2026-10-08" "$f"
done

# N26 附录 A 命令仍用 manzhan-miniapp/ 前缀（拆仓后失效，期望 0 命中）
grep -n "manzhan-miniapp/pages\|manzhan-miniapp/;" MINIAPP-IMPLEMENTATION-PLAN.md \
  || echo "✅ 附录A 已改双仓路径"
```

---

## 6. 待确认事项（UNCLEAR）

| # | 事项 | 说明 / 暂定假设 |
|---|---|---|
| U1 | **P0 分子口径**是否随SYS-004 已达成而变化 | PLAN §7 记 T03 后 P0 累计 1/28（3.6%）。本审计沿用该口径，**未改动**；若产品认为 SYS-004 达成应更靠后，需在看板注明 |
| U2 | **`behaviors/summary-tabs.js` 是漏项还是主动裁剪** | 计划 §3.3 明确要求、T03 报告未覆盖。**暂按漏项处理**（建议 T04 前补做）。若团队曾决定改用组件内实现，需在 PLAN 注明「裁剪决定 + 替代方案」 |
| U3 | **契约 §6 的 20 条 P1/P2 接口实现度** | 本次仅实测「C 端无 cms」，未逐条对账 `API-C-101~120`。建议 QA 按契约 §6 逐条复核后再更新 GAP-AUDIT `:93` 的「全部缺失」，**不要先改数字** |
| U4 | **管理端仓 `manzhan-admin-web` 是否纳入本看板** | 本次聚焦小程序，未核验管理端。若要三仓统一看板，需补管理端的提交/文件/缺口口径 |
| U5 | **`pages/dev/board` 的删除归属** | PLAN 说 T05 收口、README 也说 T05，但 PLAN §3.5 任务表未列入。**建议归入 T05-01**，避免遗漏（§1.3） |
| U6 | **AppID 回填的写入方与是否需再确认** | AppID 已于 08-52 出现在 `project.config.json`，**但非本审计所为、且未 commit**。需确认：① 这个 AppID 是否为团队正式账号（而非他人测试号）；② 是否需补commit。**在确认前不建议直接拿它跑支付/发布** |
| U7 | **是否需要 `pages/pass/detail`** | PLAN §11 U2 未确认，README 遗留 #4 亦列。T09-01 前需产品拍板（独立页 or 半屏弹层） |
| U8 | **AppID 是否已绑定商户号** | 决定 T06-06 支付能否真机起调。本审计无法从代码判断，须运营确认（线 C 的 C5） |
| U9 | **本审计快照时点** | 全部代码实测基于 **2026-10-08 约 08:45~08:55**。AppID 突变发生于其间，**§1.1 之后的所有结论均已按突变后状态修正**；若读者复核时点更晚，请以 `git status` 与 `grep appid` 的实时输出为准 |

---

## 附录A：本审计的取证方法

```bash
# 全部结论均来自以下实测，未采信任何文档推断
cd /f/ticket/manzhan-miniapp && git ls-files | wc -l# 88
find . -type f \( -name "*.js" -o -name "*.json" -o -name "*.wxml" -o -name "*.wxss" \) \
  -not -path "./.git/*" -exec cat {} + | wc -l              # 7712
git log --oneline                                            # 1 条a6dad87
wc -l pages/*/*.js pages/*/*.wxml# 4 页共 479 行
cd /f/ticket/manzhan-ticket && \
  ls manzhan-api-c/src/main/java/com/manzhan/api/miniapp/controller/*.java | wc -l   # 14
grep -rE "@(Get|Post|Put|Delete|Request)Mapping" \
  manzhan-api-c/src/main/java/com/manzhan/api/miniapp/controller/ | wc -l         # 57
```

**未修改任何业务文件**。本审计唯一新增文件为 `ARCH-PROGRESS-AUDIT.md`（本文），
位于 `/f/ticket/.workbuddy/tmp/`（工作区临时目录，**不在任何仓库内**）。

> **归档说明（2026-10-08 09:22 补记）**：本文与 `QA-DOC-VERIFY-2026-10-08.md` 原先生成于工作区临时目录，
> 而 `MINIAPP-PROGRESS-STATUS.md` 等活文档曾引用该路径 → **构成死链**（临时目录被清空即失效）。
> 现已**归档进 `docs/`** 并改为仓内相对链接。
> 若日后临时目录被清理，请以 `docs/` 下这两份为准。

> ⚠️ **唯一例外需说明**：`manzhan-miniapp/project.config.json` 在本审计执行期间被**外部**修改
> （AppID → `wx2c887a8af0ef0996`），该改动**非本审计所为**，且**本审计未提交它**。
> 三仓 `git status`现状：`manzhan-ticket` ✅ 干净；`manzhan-miniapp` 仅 ` M project.config.json`（上述外部改动）。