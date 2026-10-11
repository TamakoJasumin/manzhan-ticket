# 漫展票务小程序（manzhan-miniapp）前端实施计划与任务分解

> 版本 **v1.0** ｜ 日期 **2026-10-07** ｜ 编制：架构师 高见远（Gao）
> 性质：**新增计划文档** —— 本计划为只读分析后的新增产出，**未修改任何既有代码与既有文档**（`PRD.md` / `API-CONTRACT-MINIAPP.md` / `MINIAPP-ARCHITECTURE-REVIEW.md` / `MINIAPP-FRONTEND-AUDIT.md` / `IMPLEMENTATION-GAP-AUDIT.md` 一律未动）
>
> **上游基线（本计划全部结论可追溯，禁止臆造）**
> 1. `docs/MINIAPP-ARCHITECTURE-REVIEW.md`（架构评审 v1.1）—— 契约核对 N1~N23 / E1~E6 / G1~G5、技术约束 T1~T15、18 页→端点依赖映射、风险 R1~R20、建议目录结构 §3.3、批次建议 T-A~T-E
> 2. `docs/MINIAPP-FRONTEND-AUDIT.md`（QA 审计 v1.1）—— 44 条需求完成度、18 页完成率、阻塞 B-1~B-9、批次建议 F0~F8、风险 R-1~R-12、跨团队约束 X-1~X-3
> 3. `docs/PRD.md` v1.2 —— §5 需求池 44 条、§7 页面清单 18 页、§10 UI 规范、§11 决策 Q1~Q18、§12.2 MVP 29 条 P0
> 4. `docs/API-CONTRACT-MINIAPP.md` v1.0 —— §2 通用约定、§4 接口总览 43 条、§6 P1/P2 清单 20 条、§7 鉴权与实名门槛矩阵
> 5. `docs/IMPLEMENTATION-GAP-AUDIT.md` —— 后端 T01 已完成 / T02~T05 未开工 / api-c mapping = 0
>
> **实测起点**：`manzhan-miniapp` 共 **16 个文件 / 490 行**，`app.json` 注册 **2 页**、tabBar **2 项**，契约接口调用数 **0**，P0 完成度 **0%**，且工程**从未提交 git**（`?? manzhan-miniapp/`）。
>
> ### ⚠ 2026-10-08 批注说明（必读）
>
> 上面的「实测起点」为 **2026-10-07 计划编制时的快照，已彻底过期，不可再作为现状引用**。
> **2026-10-08 实测现状**：小程序已拆为独立仓 `D:/Project/ticket/manzhan-miniapp`，共 **88 个跟踪文件 / 7712 行**，
> **T01~T03 已完成**（3 份 QA 复验在档）、**T04~T09 未开工**、业务页面 **0 / 18**、
> 正式 AppID 已回填 `wx2c887a8af0ef0996`（⚠️ 待 commit）。
> **唯一真阻塞 = C 端 `/api/cms/**` 未实现（卡 T09-04）**；另有一处前端漏项 `behaviors/summary-tabs.js`（T03-04 要求，卡 T04-04）。
>
> **→ 现状看板请以 [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md)（唯一活文档）为准**，
> 不要引用本文任何历史数字作为现状。盘点依据：`ARCH-PROGRESS-AUDIT.md`（架构师 2026-10-08）。

---

## 1. TL;DR

1. **唯一口径**：本计划确立 **T01~T09 九个批次**为唯一权威批次号；架构师此前 `T-A~T-E`、QA `F0~F8` 自此不再作为排期依据，仅保留 §2 映射表用于追溯。
2. **第一批不被后端阻塞**：`T01 地基收口`（`pages/mine`→`pages/user` 重命名、tabBar 三项、环境自动感知、工具层、git 首提交）纯前端、可立即开工、当日可交付可验证。
3. **后端 api-c mapping = 0** 的现实解法：`T02` 落地 **`services/*.js` + `services/mock/` 双通道**，`env.useMock` 开关切换，**页面代码零改动**；后端按组交付后逐批关 mock。
4. **三条硬卡点必须在 T05/T06/T09 前由后端消除**：`SecurityConfig.WHITELIST` 补 8 条放行（否则「未登录可浏览」不成立）、`manzhan-domain` 补 `Cart`/`CartItem`/`Pass`/`PassApply` 四实体（否则购物车、通行证无从联调）、正式 AppID + 商户号绑定（否则真机登录与支付无法验证）。
5. **增量节奏**：每批次交付「只见本批文件」的变更清单 + 可打勾验收清单，批次结束即停、汇报确认后再开下一批；全程**不一次性铺满 18 页**。

### 1.1 批次总览图

```mermaid
flowchart TB
  subgraph FE["小程序前端批次（增量交付）"]
    direction TB
    T01["T01 地基收口<br/>路径/tabBar/env/utils/git｜0.5d"] --> T02["T02 网络底座 + services + mock<br/>契约头/401单飞续期/幂等键｜1.5d"]
    T02 --> T03["T03 公共组件 + behaviors<br/>SYS-004 空态/骨架/分页/登录拦截｜1.5d"]
    T03 --> T04["T04 登录链路 + 我的首页<br/>SYS-001/002/003, ME-001｜2d"]
    T04 --> T05["T05 浏览域<br/>index / event-detail / 留言板<br/>TIC-001~007,012,013｜3d"]
    T04 --> T06["T06 交易域<br/>实名+购物车+下单+支付结果<br/>ME-008, TIC-008/009/010/014｜3d"]
    T04 --> T07["T07 资产域<br/>订单/票券/退票/出票<br/>ME-002~007, TIC-011, ME-013｜3d"]
    T04 --> T08["T08 报名闭环<br/>signup首页/记录/表单+上传<br/>SIG-001/002/004/005/006｜3d"]
    T04 --> T09["T09 P1 收尾<br/>通行证/券/码/转让/客服/签到<br/>ME-009~015, SIG-003/007/008｜3d"]
    T05 --> T06
    T06 --> T07
    T08 --> T09
  end

  subgraph BE["后端配合（manzhan-api-c）"]
    direction TB
    B1["BE-1 SecurityConfig.WHITELIST 补 8 条放行（8 行代码）"]
    B2["BE-2 T02 领域层：Cart/CartItem/Pass/PassApply"]
    B3A["BE-3a A组 Controller：auth / user"]
    B3B["BE-3b B组 Controller：events*"]
    B3C["BE-3c C/D组：cart + orders + pay"]
    B3D["BE-3d E/F/G/L组：tickets + signup + realname + upload"]
    B3E["BE-3e H/I/J/K组：留言/退款/通行证/转让"]
    B4["BE-4 正式 AppID + 微信支付商户号绑定"]
    B5["BE-5 契约 §6：coupon / redeem 字段展开"]
  end

  B1 -. "硬卡点：不改则游客浏览 401" .-> T05
  B2 -. "硬卡点：无 Cart 实体则无购物车接口" .-> T06
  B2 -. "硬卡点：无 Pass 实体则无通行证接口" .-> T09
  B4 -. "硬卡点：真机登录/支付验证" .-> T04
  B5 -. "未展开则只能占位" .-> T09
  B3A -. "脱 mock 前置" .-> T04
  B3B -. "脱 mock 前置" .-> T05
  B3C -. "脱 mock 前置" .-> T06
  B3D -. "脱 mock 前置" .-> T07
  B3D -. "脱 mock 前置" .-> T08
  B3E -. "脱 mock 前置" .-> T09
```

**图例**：虚线全部为后端依赖；其中 **BE-1 / BE-2 / BE-4 / BE-5 为前置硬卡点**（不满足则该批次无法真机验收，只能停在 mock 态），**BE-3a~3e 为脱 mock 前置**（不影响 UI 推进）。

### 1.2 甘特示意（人日估算，后端等待并行不计）

```mermaid
gantt
  dateFormat YYYY-MM-DD
  title 小程序前端批次甘特（示意，起始日待定）
  section 地基（必须串行）
  T01 地基收口          :t01, 2026-10-08, 1d
  T02 网络底座+services :t02, after t01, 2d
  T03 组件与 behaviors  :t03, after t02, 2d
  section 主链路
  T04 登录+我的         :t04, after t03, 2d
  T05 浏览域            :t05, after t04, 3d
  T06 交易域            :t06, after t05, 3d
  T07 资产域            :t07, after t06, 3d
  section 报名与收尾
  T08 报名闭环          :t08, after t04, 3d
  T09 P1 收尾           :t09, after t08, 3d
```

> 合计约 **22 人日**前端净工作量；T08 与 T05~T07 文件无交集可并行，T09 建议在 T07 之后、T08 之后启动。

---

## 2. 批次口径统一说明

> **自本计划发布起，批次号以 T01~T09 为唯一权威口径。**

| 本计划批次 | 名称 | ≈ QA 批次 | ≈ 架构评审批次 | 差异说明（为何调整） |
|---|---|---|---|---|
| **T01** | 地基收口 | F0 | T-B（环境部分）+ T-D（重命名部分） | 合并为「可立即开工的最小闭环」；重命名必须在只有 1 个页面受影响时做（评审 §3.2①） |
| **T02** | 网络底座 + services/mock | F0.5 前半 | T-B | services + mock adapter **提前到业务页之前**（评审 R7 / QA X-1），是后端零实现下唯一解耦手段 |
| **T03** | 公共组件 + behaviors | F0.5 后半 + F1 的 SYS-004 | T-C | 先组件后列表页，避免 6 个列表页返工（QA B-9） |
| **T04** | 登录 + 我的首页 | F1 | T-C + T-E 我的域 | 与 QA F1 一致；tabBar 三项实体已在 T01 建好，本批只填内容 |
| **T05** | 浏览域（首页 + 活动详情 + 留言板） | F2 + F3 的活动详情部分 | T-E 浏览域 | 合并 QA 的 F2/F3 浏览部分，**一次交付完整浏览闭环**（首页→详情→留言） |
| **T06** | 交易域（实名 + 购物车 + 下单 + 支付结果） | F3 的实名部分 + F4 | T-E 交易域 | **主动调整**：把 QA 放在 F3 的实名页前移到本批首位（T06-01），紧贴交易动作，落实评审 R6；订单/票券页留在 T07 |
| **T07** | 资产域（订单 + 票券 + 退票 + 出票） | F5 | T-E 资产域 | 与 QA F5 一致；退票进度**不新增页面**（PRD §7 无此页），内联于订单详情 |
| **T08** | 报名闭环 | F6 | T-E 报名域 | 与 QA F6 一致 |
| **T09** | P1 收尾（通行证/券/码/转让/客服/签到） | F7 | T-E 我的域 + 运营增强 | 与 QA F7 一致；`coupon`/`redeem` 因契约字段未展开，降级为**入口 + 未开放占位** |
| — | P2 延后 | F8 | — | `ME-014` 关注公众号（P2）、`ME-017` 黑卡（Q12 裁决本期不做）**不列入批次**；`ME-016` 实体票认证（Q1）**明确不做** |

**批次铁律**

| # | 铁律 |
|---|---|
| 1 | **T01/T02/T03 未完成前不得开始任何业务页**（评审 §8 排序原则） |
| 2 | 每批次结束停机汇报，确认后再开下一批（用户明确偏好：增量式小批次） |
| 3 | 每批交付「只见本批文件」的变更清单 + 可打勾验收单，禁止跨批偷跑文件 |
| 4 | 页面进入 UI 前，对应 `services/*.js` 方法签名必须已存在（可先 mock） |
| 5 | 任何批次不得修改既有五份基线文档；需改契约/PRD 的走「待确认」上报 |
| 6 | **页面优先级 ≠ 接口优先级**：`pages/cart/index` 页面标 P1，但 `API-C-009~012` 四条是 P0，**排期不让路**（评审 §3.1 判订） |

---

## 3. 逐批次任务分解

> **列口径**
> - **前置依赖**：`本批` = 同批次内任务链；`跨批 T0x` = 依赖前序批次产出
> - **是否被后端阻塞**：`否` = 纯前端可独立完成并验收；`mock 可推进` = UI/交互可验收，真机数据与支付需后端；`是（硬卡点）` = 该任务无法验收
> - **验收标准**：均可在微信开发者工具 / 命令行直接复现
> - 页面文件以「四件套」表述：`<page>.js` / `.json` / `.wxml` / `.wxss`

---

### 3.1 T01 · 地基收口（0.5 人日 ｜ **不被后端阻塞，可立即开工**）

**覆盖**：评审 N18/R4/R11/R12/R20、QA R-3/R-4/R-6/R-8/R-9、B-2 部分。本批不产生需求完成度，但决定后续返工成本。

| 任务ID | 任务名 | 对应 PRD 编号 | 对应页面/接口 | 前置依赖 | 新增文件 | 修改文件 | 是否被后端阻塞 | 验收标准（可实测） |
|---|---|---|---|---|---|---|---|---|
| T01-01 | 工程纳入版本控制 | —（基建） | — | 无 | 无 | 无（仅仓库状态） | 否 | `git ls-files manzhan-miniapp \| wc -l` ≥ 16；`git log --oneline` 出现首条含 `manzhan-miniapp` 的提交；`git status` 无 `?? manzhan-miniapp/` |
| T01-02 | 路径收口 `pages/mine`→`pages/user` + tabBar 三项 | SYS-003、ME-001（路径口径） | `pages/user/index`、`pages/signup/index`（占位） | 本批 T01-01 | `pages/user/index.{js,json,wxml,wxss}`（由 mine 整体迁移）、`pages/signup/index.{js,json,wxml,wxss}`（占位四件套） | `app.json`（pages 2→3、tabBar list 2→3、第 1 项 text「首页」→「**购票**」、第 3 项 pagePath 改 `pages/user/index`）、`README.md`（目录结构说明） | 否 | ① tabBar 显示「购票 / 报名 / 我的」且可 `switchTab`，Console 无「页面不存在」报错；② `ls manzhan-miniapp/pages/mine` 报目录不存在；③ 「报名」可进入并显示占位文案 |
| T01-03 | 环境自动感知 `config/env.js` | SYS-001（环境前提） | dev `http://127.0.0.1:8080`（契约 §2.1） | 本批 T01-02 | `config/env.js` | `utils/config.js`（降级为转发层，删手工 `ENV` 开关）、`app.js`（require 切换）、`README.md`（环境章节改写） | 否 | ① develop 下 Console 打印 `envVersion + API_BASE_URL` 为 `127.0.0.1:8080`；② 「预览」生成的 trial 环境下 Console 显示 HTTPS BaseURL 且**不含** `127.0.0.1`；③ `grep -rn "ENV = " manzhan-miniapp/` 零命中 |
| T01-04 | 工具层与常量层补齐 | SYS-004（兜底文案前提） | — | 本批 T01-03 | `utils/format.js`、`utils/idgen.js`、`utils/emitter.js`、`utils/ui.js`、`utils/api-error.js`、`constants/codes.js`、`constants/enums.js` | 无 | 否 | Console 断言：`format.fen2yuan(5600)==='56.00'`、`format.fen2yuan(32800)==='328.00'`、`format.dateTime('2026-11-15 09:00:00')` 无时区偏移、`idgen.uuid()` 长 36 且两次不等、`codes` 中 `40110` 有中文兜底文案 |
| T01-05 | `/actuator/health` 自测按钮标注 dev-only | —（消缺） | `pages/index/index` | 本批 T01-03 | 无 | `pages/index/index.js`、`pages/index/index.wxml` | 否 | 非 develop 下按钮不渲染；`grep -rn "wx.request" manzhan-miniapp/pages` 零命中（页面不得绕过网络层） |
| T01-06 | 正式 AppID 回填（拿到后执行） | SYS-001（真机前提） | `project.config.json` `appid` | ~~运营提供 AppID（外部依赖）~~ 🟢 **已解除：AppID 已于 2026-10-08 08:52 回填** | 无 | `project.config.json` | ~~是（硬卡点，但**仅影响 T04 真机验证**，不阻塞本批交付）~~ 🟢 **已解除** | ✅ **已完成（2026-10-08）**：`project.config.json:6` = `wx2c887a8af0ef0996`，非 `touristappid`。⚠️ **该改动尚未 commit**（`git status` 显示 ` M project.config.json`），须补一次提交；补提交前**不建议直接拿它跑支付/发布** |

**T01 交付物**：进 git 的、三 Tab 可切换的、环境自动感知的工程地基。消解 R4/R11/R12/R20、QA R-3/R-4/R-6/R-8/R-9。

---

### 3.2 T02 · 网络底座 + services 契约层 + mock adapter（1.5 人日 ｜ **不被后端阻塞**）

**覆盖**：评审 N8/N9/N12/N13/N14/N16/N17/N21/N22/R2/R3/R7/R10、QA R-2/R-7/R-12/X-1；对应 PRD **SYS-001「登录态过期可静默续期」**。

| 任务ID | 任务名 | 对应 PRD 编号 | 对应页面/接口 | 前置依赖 | 新增文件 | 修改文件 | 是否被后端阻塞 | 验收标准（可实测） |
|---|---|---|---|---|---|---|---|---|
| T02-01 | `request.js` 契约头与健壮性增强 | SYS-001 | 43 条接口的请求头 | 跨批 T01-04 | 无 | `utils/request.js` | 否 | Network 任取一请求，请求头同时含 `X-Request-Id`（36 位 UUID）、`X-Client-Version`、`X-Channel: MINIAPP`、`content-type: application/json;charset=UTF-8`；`X-Trace-Id` 优先取响应头；弱网下 15s 超时后仅弹一次 toast |
| T02-02 | `services/auth.js` + 401 静默续期单飞队列 | SYS-001 | API-C-001、API-C-002 | 本批 T02-01 | `services/auth.js` | `utils/request.js`（401 分支改「先刷新再重放一次」）、`app.js` | mock 可推进（真机需 BE-3a + BE-4） | 把 storage 中 accessToken 换成过期串后并发发 3 个请求：Network 中 `/api/auth/refresh` **只出现 1 次**，3 个业务请求**全部最终成功**，页面**无**跳登录、**无**「登录已过期」toast |
| T02-03 | 事件总线与全局出口 | SYS-001、ME-008（前置埋点） | `auth:expired` / `auth:need-realname` / `rate:limited` | 本批 T02-02 | 无 | `app.js`（订阅总线；`globalData` 收敛为 env/session/redirectUrl）、`utils/emitter.js` | 否 | mock 返回 `40110` → Console 输出 `auth:need-realname` 且 `globalData.redirectUrl` 记录当前页全路径 + 来源动作；mock 返回 `429` → 仅一次限流 toast |
| T02-04 | services 契约层全量骨架 + mock adapter | —（架构前提） | 43 条 P0 + §6 中前端消费点 | 本批 T02-01 | `services/{user,event,cart,order,pay,ticket,signup,realname,message,refund,pass,transfer,file,cms}.js`、`services/mock/index.js`、`services/mock/fixtures/{auth,user,event,cart,order,ticket,signup,realname,message,pass,transfer}.js` | `config/env.js`（增 `useMock` / `mockScene`）、`README.md`（写入「URL 字面量只准出现在 services/」纪律） | 否（本任务正是 X-1 的解药） | ① `grep -rn "utils/request" manzhan-miniapp/pages` 零命中；② `grep -rnE "'/api" manzhan-miniapp/pages` 零命中；③ `useMock=true` 时 14 个服务逐个调用均返回各自 fixture（Console 打印 14 行 OK） |
| T02-05 | 幂等键生成与生命周期约定 | TIC-009/013、SIG-005（幂等前提） | 契约 §2.5：`/orders`(24h)、`/messages`(1h)、`/signup-records`(10min)、`/files/upload` | 本批 T02-04 | 无（复用 T01-04） | `utils/idgen.js`（增 `idemKey(scope)` + 持有机制）、`services/{order,message,signup,file}.js` | 否 | 连点两次「提交」：Network 中两次 `X-Idempotency-Key` **完全相同**；动作成功（或收到明确业务拒绝）后再次进入结算页生成**新的** key |

#### 关键结构性示例（非实现代码）

**`services/auth.js` 方法签名清单**

```
module.exports = {
  wxLogin(code)            // POST /api/auth/wx-login  {skipAuth:true} → 写 tokens + session
  refresh(refreshToken)    // POST /api/auth/refresh   {skipAuth:true}【内部单飞，页面禁止直接调用】
  ensureToken()            // 返回可用 accessToken；过期则内部触发 refresh 后返回
  logout()                 // 清 storage + globalData，emit('auth:logout')
  getSession()             // { userId, userNo, hasToken, realnameVerified } 本地快照（非网络请求）
}
```

**mock adapter 结构（每个 service 内部统一形状）**

```
const env = require('../../config/env')
const mock = require('./mock')

function detail(id) {
  if (env.useMock) return mock.resolve('event.detail', env.mockScene, { id })
  return request.get('/events/' + id)
}
// 约定：① mockScene ∈ {ok, empty, error, loading}；② fixture 字段必须与契约 §5 逐接口响应表一致，
//       字段漂移即视为缺陷；③ 后端该组就绪后只置 useMock=false，页面零改动。
```

**幂等键生命周期约定（写入 README 共用知识）**

| 业务动作 | 生成时机 | 复用范围 | 失效时机 |
|---|---|---|---|
| 创建订单 | 打开结算确认弹层时 | 同一弹层内所有重试 | 下单成功 / 收到明确业务拒绝（非网络错误） |
| 发布留言 | 打开留言输入框时 | 同一内容的一次提交 | 发布成功 / 被限流或敏感词拒绝 |
| 提交报名 | 打开报名表单时 | 同一份表单的多次重试 | 提交成功 / 明确拒绝 |
| 文件上传 | 选择文件时按 `filePath` 派生 | 同一文件重传 | 上传成功 |

---

### 3.3 T03 · 公共组件与 behaviors（1.5 人日 ｜ **不被后端阻塞**）

**覆盖**：评审 R5/R8/R9、QA B-9；对应 PRD **SYS-004**（P0，本批使其达成「满足」）。

| 任务ID | 任务名 | 对应 PRD 编号 | 对应页面/接口 | 前置依赖 | 新增文件 | 修改文件 | 是否被后端阻塞 | 验收标准（可实测） |
|---|---|---|---|---|---|---|---|---|
| T03-01 | 空态 / 列表加载态 / 错误重试 | SYS-004（§10.6、§10.4） | 全部列表页共用 | 跨批 T01-04、T02-04 | `components/empty-state/*`、`components/list-footer/*` | 无 | 否 | `empty-state` 支持插画 + 主文案 + 副文案 + 引导按钮四插槽；`mockScene=empty` 显示「暂无订单」；`mockScene=error` 时列表底部显示「加载失败，点击重试」且点击后重发请求 |
| T03-02 | 骨架屏 + 金额 + 倒计时 + 包体资产 | SYS-004、TIC-006、ME-006 | 契约 §2.1 金额分 / 订单 `expire_time` | 本批 T03-01 | `components/skeleton/*`、`components/price/*`、`components/countdown/*`、`assets/index.js`（base64/SVG 插画，单张 ≤ 5KB，**禁止 PNG 直塞**） | `app.wxss`（CSS 变量：`--color-primary` 等，主色口径待 U7 冻结，换色只改此处） | 否 | `price` 传 `5600` 渲染 `¥56.00`（全站再无第二处 `/100`）；`loading` 场景列表首屏渲染 skeleton；`countdown` 归零时 emit 事件；打包后主包 < 1MB |
| T03-03 | 分页与加载状态 behaviors | SYS-004（§10.1 到底占位） | 契约 §2.4 `{list,total,pageNum,pageSize,hasNext}` | 本批 T03-01 | `behaviors/paging.js`、`behaviors/load-status.js` | 无 | 否 | 挂了 behavior 的页面自动具备：骨架 → 列表 → `onReachBottom` 翻页 → `hasNext=false` 显示「没有更多活动啦~」→ 下拉刷新重置；`pageSize` 默认 20 且 ≤ 100 |
| T03-04 | 登录拦截 / 实名门槛 / 状态 Tab behaviors + 授权弹层 | SYS-001、ME-008（前置） | 契约 §7.4 实名门槛矩阵 | 跨批 T02-03、本批 T03-01 | `behaviors/need-login.js`、`behaviors/summary-tabs.js`、`components/auth-sheet/*` | 无 | 否 | ① `requireAuth:true` 页面未登录时唤起 `auth-sheet` **半屏**（不跳页、保留浏览上下文与滚动位置）；② `requireRealname:true` 动作触发实名门槛（实名页 T06 落地前先 Console 告警 + toast 兜底）；③ `summary-tabs` 传入 Tab 定义 + summary API 即渲染角标 |
| T03-05 | 组件/behaviors 预演看板（**临时**） | SYS-004 | `pages/index` | 本批 T03-01~04 | 无 | `pages/index/index.js/.wxml`（临时演示入口，T04/T05 逐步覆盖） | 否 | 通过 `env.mockScene` 切换 `ok/empty/error/loading` 四态，四组件 + paging 在同一页肉眼可验三态齐全；**T05 结束后演示入口必须删除**（`grep -rn mockScene manzhan-miniapp/pages` 零命中）。<br>🟠 **2026-10-08 订正**：① 实际落地形态为**独立页 `pages/dev/board`**（非首页内演示入口）；② 当前**未收口**（`mockScene` 在 `pages/` 下 7 处命中、`TEMP-T03` 3 处命中，全在 `pages/dev/board`）；③ 本条验收标准的**执行归属已补入 §3.5 T05-01「修改文件」列**，按 T05 逐条执行时即可触发删除 |

**T03 交付物**：18 页复用的 UI/逻辑底座。此处 P0 累计 **1 条**（SYS-004）。

---

### 3.4 T04 · 登录链路 + 「我的」首页（2 人日 ｜ mock 可推进，真机需 BE-4）

**覆盖**：评审 N9/R5/R19、QA B-1/B-2、F1；对应 PRD **SYS-001 / SYS-002 / SYS-003 / ME-001**。

| 任务ID | 任务名 | 对应 PRD 编号 | 对应页面/接口 | 前置依赖 | 新增文件 | 修改文件 | 是否被后端阻塞 | 验收标准（可实测） |
|---|---|---|---|---|---|---|---|---|
| T04-01 | 登录授权页与回落链路 | SYS-001 | `pages/auth/login`；API-C-001 | 跨批 T02-02、T03-04 | `pages/auth/login.{js,json,wxml,wxss}` | `utils/request.js`（摘除 `LOGIN_FALLBACK_PAGE` 硬编码，改 `reLaunch` 到 `/pages/auth/login` 并记录来源页） | mock 可推进；**真机登录需 BE-3a + BE-4** | `wx.login` → 换 token → 回到**来源页**并重放动作（评审 N9 三点全部消解）；`request.js` 中 `/pages/login/index` 字面量消失 |
| T04-02 | 半屏授权弹层接入浏览链路 | SYS-001（未登录可浏览） | `components/auth-sheet` | 本批 T04-01 | 无 | `behaviors/need-login.js`、`components/auth-sheet/*` | 否 | 浏览态页面（首页/活动详情）触发需登录动作时弹半屏授权，取消后**停留在原页**且滚动位置不变 |
| T04-03 | 「我的」首页重写（用户卡片 + 头像昵称新能力） | ME-001、SYS-002 | `pages/user/index`；API-C-003、API-C-004 | 本批 T04-01 | `components/avatar-nickname/*` | `pages/user/index.*` 四件套 | mock 可推进；受 T12 约束 | 用户卡片含头像 + 昵称 + 编辑图标 + `ID <userNo>`；改昵称/头像走 `PUT /api/user/profile`；源码中 `wx.getUserProfile` **零命中**（否则提审会被拒） |
| T04-04 | 三分组卡与状态角标 | ME-002、ME-003、TIC-002 | API-C-021、API-C-015、API-C-026 | 本批 T04-03 | 无 | `pages/user/index.*`、`behaviors/summary-tabs.js` | mock 可推进（真实角标需对应后端组） | 三张分组卡（我的票券 / 我的订单 / 功能）图标 + 文案网格齐全（§10.3）；六态/五态入口可见可点（目标页 T07/T08 落地，本批跳占位） |
| T04-05 | 首页四宫格入口与登录引导 | TIC-002 | `pages/index` | 本批 T04-04 | 无 | `pages/index/index.js/.wxml`（T03-05 演示入口替换为空宫格容器） | 否 | 四宫格（我的票券/我的订单/实名管理/我的通行证）渲染完整；未登录点击任意一格均唤起授权弹层（TIC-002 验收要点） |

**T04 交付物**：可登录、可登出、来源页回放正确的身份链路 + 完整「我的」首页。P0 累计 **5 条**。

---

### 3.5 T05 · 浏览域（首页 + 活动详情 + 留言板）（3 人日 ｜ UI mock 可推进，~~真机「未登录可浏览」被 BE-1 硬卡死~~ 🟢 **BE-1 已解除（2026-10-08）**）

**覆盖**：QA B-3/B-4、F2 + F3 详情部分；对应 PRD **TIC-001(P1)/002/003/004/005/006/007/012/013(P1★)**。

| 任务ID | 任务名 | 对应 PRD 编号 | 对应页面/接口 | 前置依赖 | 新增文件 | 修改文件 | 是否被后端阻塞 | 验收标准（可实测） |
|---|---|---|---|---|---|---|---|---|
| T05-01 | 首页 Banner 推广位 | TIC-001（P1） | API-C-101（§6 仅清单 → mock 优先 + 保留接口位） | 跨批 T03-02 | 无 | `pages/index/index.wxml/.js/.wxss`、**`pages/dev/board.*`（删除四件套，T03-05 临时演示页收口）**、**`app.json`（移除 pages 第 4 项 `pages/dev/board`）** | mock 可推进（接口属 §6「仅清单」） | `swiper` 可滑动、可点跳活动；无数据时 Banner 区**整体隐藏**而非留白块。**＋ 🟠 2026-10-08 补：本任务同时承担 T03-05 的清理收口** —— 删除 `pages/dev/board.{js,json,wxml,wxss}` 四件套并从 `app.json` 的 `pages` 数组移除该项，收口后 `grep -rn "TEMP-T03" .` 与 `grep -rn "mockScene" pages/` 均应 0 命中 |
| T05-02 | 首页活动卡片列表（分页 + 到底占位） | TIC-003 | API-C-005 `GET /api/events` | 跨批 T03-03、T03-04 | `components/event-card/*` | `pages/index/index.*`（重写，覆盖演示内容）、`services/event.js`（填充） | mock 可推进；**清理 token 后能浏览需 BE-1（WHITELIST 放行 `GET /api/events`）** | 未登录（清掉 storage token）能拉到列表；上拉分页正确；滚到底显示「没有更多活动啦~」；空列表走 `empty-state` |
| T05-03 | 活动详情页框架（三 Tab + 底部操作栏） | TIC-004 | API-C-006 `GET /api/events/{id}` | 本批 T05-02 | `pages/event/detail.{js,json,wxml,wxss}` | 无 | 同上（需 BE-1 放行 `/events/{id}`） | 三 Tab（活动详情/票种详情/留言板）切换正常，选中态下划线加粗（§10.2）；底部操作栏：购物车图标 + 加入购物车 + 立即购买（红色主按钮）；购票态与报名态按 `eventType` 区分渲染 |
| T05-04 | 活动详情 Tab：富文本 + 规则提示条 | TIC-005 | API-C-006 的 `detailRich` / `ruleTips` | 本批 T05-03 | 无 | `pages/event/detail.wxml`（`<rich-text>`） | 同上 | `<rich-text>` 正确渲染后端 HTML；黄色提示条展示 `ruleTips`；简介/时间/地点/面积齐全 |
| T05-05 | 票种横滑标签 + 价格区间 + 票种详情空态 | TIC-006、TIC-007 | API-C-008 `/ticket-types` | 本批 T05-03 | `components/ticket-type-tag/*` | `pages/event/detail.*` | 同上（需 BE-1 放行 `/ticket-types`） | 票种 ≥ 2 时横向可滑；显示「共 N 种」与价格区间（`min==max` 时显示单值）；未选票种时票种详情 Tab 显示「你还没有选择票种噢~」 |
| T05-06 | 场次/日期选择（按天购票） | TIC-012 | API-C-007 `/sessions` | 本批 T05-05 | 无 | `pages/event/detail.*`、`services/event.js` | 同上（需 BE-1 放行 `/sessions`） | `byDay=true` 时强制先选场次才能看票种；切换场次按 `sessionId` 重拉票种；`soldOut=true` 场次置灰不可选 |
| T05-07 | 留言板（作为活动详情第三 Tab 落地） | TIC-013（P1★） | API-C-031 `GET`、API-C-032 `POST` | 本批 T05-03 | `pages/event/message.{js,json,wxml,wxss}`（**占位路由**，供未来深链/通知跳转；首版 UI 作为第三 Tab 内嵌 —— 依 PRD §7「留言板（可为详情内 Tab）」） | `pages/event/detail.*`、`services/message.js` | mock 可推进；真机需 BE-1 放行 `/messages` + BE-3e | 未登录可看列表（游客可见）；按时间倒序；「+ 我要留言」需登录（走 `auth-sheet`）；发布带 1h 幂等键；命中敏感词时展示后端返回的 `message`；（**U9 已决策 2026-10-07：内嵌实现，不做独立页**） |

**T05 交付物**：完整浏览闭环。P0 累计 **12 条**（本批贡献 TIC-002/003/004/005/006/007/012 共 7 条）。

> 🟢 **2026-10-08 批注：BE-1 已解除，本批真机验收无单点依赖。**
>
> ~~⚠️ **本批真机验收的单点依赖**：`GET /api/events`、`/events/{id}`、`/sessions`、`/ticket-types`、`/signup-items`、`/messages` 六条游客放行若不在 `SecurityConfig.WHITELIST`（实测仅 3 条），清理 token 后浏览必 401 → **PRD SYS-001「未登录可浏览」无法验收**。修复成本 8 行，见 §6 BE-1。~~
>
> **实测（2026-10-08）**：`SecurityConfig.java:85-105` 的 `PUBLIC_GET_PATHS` **6 条游客 GET 放行已全部就绪**
> （events / events/{id} / sessions / ticket-types / signup-items / messages），BE-1 **已解除**，
> **PRD SYS-001「未登录可浏览」现在可以直接在真机验收**。
> 唯一残留的 `/api/cms/**` 缺失属 **T09-04** 卡点，**不影响 T05**。

---

### 3.6 T06 · 交易域（实名 + 购物车 + 下单 + 支付结果）（3 人日 ｜ UI mock 可推进，**支付/购物车真机被 BE-2、BE-4 卡死**）

**覆盖**：QA B-5/B-8、F3 实名部分 + F4；对应 PRD **ME-008、TIC-008/009/010/014(P1)**。

| 任务ID | 任务名 | 对应 PRD 编号 | 对应页面/接口 | 前置依赖 | 新增文件 | 修改文件 | 是否被后端阻塞 | 验收标准（可实测） |
|---|---|---|---|---|---|---|---|---|
| T06-01 | 实名管理页（**优先于一切交易动作**） | ME-008 | API-C-028/029/030 | 跨批 T03-01、T04-01 | `pages/realname/index.{js,json,wxml,wxss}`、`components/realname-item/*`、`services/realname.js` | 无 | mock 可推进（真实数据需 BE-3d） | 类型下拉默认「中华人民共和国居民身份证」；列表**只渲染 `*_mask`**（前端不拼接、不缓存明文）；空态「暂无实名信息」；底部「新增 / 刷新」；新增含姓名 + 证件号本地校验 |
| T06-02 | `40110` 未实名分流到实名页并回跳重放 | ME-008、SYS-001 | 契约 §7.4 六类操作 | 本批 T06-01 | 无 | `utils/request.js`（40110 专属分支）、`app.js`（`auth:need-realname` 出口落地） | 否 | mock 下单返回 `40110` → 自动 `navigateTo /pages/realname/index?from=createOrder`；实名保存成功后回跳原页并**自动重放**原动作（消解评审 R6 / QA R-10）；全程不出现「看到提示却无处可去」 |
| T06-03 | 加入购物车（开售 + 库存双校验） | TIC-008 | API-C-009 `POST /api/cart/items` | 跨批 T05-05、本批 T06-02 | `services/cart.js` | `pages/event/detail.js` | mock 可推进；**真机需 BE-2（Cart/CartItem 实体）+ BE-3c** | `onSale=false` 或 `availableStock=0` 的票种按钮置灰且点击提示（禁止加购）；加购成功后购物车角标更新；连点两次只加一次（UI 禁用 + 幂等） |
| T06-04 | 购物车页（多选 + 合并结算 + 失效标记） | TIC-014（**页面 P1 / 接口 P0**） | API-C-010/011/012 | 本批 T06-03 | `pages/cart/index.{js,json,wxml,wxss}`、`components/cart-item/*` | `services/cart.js` | 同上 | 列表可勾选、改量、删除；失效票种置灰并标记原因（非 `ON_SALE`/售罄）；多选后可合并进入下单 |
| T06-05 | 立即购买 / 创建订单（幂等 24h） | TIC-009 | API-C-013 `POST /api/orders`（需登录 + 需实名） | 本批 T06-02、T06-04 | 无 | `services/order.js`、`pages/event/detail.js`（结算确认弹层） | 同上 | 未实名用户点「立即购买」直接走 T06-02 实名引导（契约 §7.4 创建订单需实名）；下单携带 24h 幂等键，重复提交返回同一订单（不产生第二单） |
| T06-06 | 微信支付与支付结果页 | TIC-010 | API-C-018 `/pay` → `wx.requestPayment`；P1 兜底 API-C-113 | 本批 T06-05 | `pages/pay/result.{js,json,wxml,wxss}`、`services/pay.js` | 无 | mock 可推进；**`wx.requestPayment` 真机起调必须 BE-4（AppID 绑定商户号）** | 成功 → 跳票券列表（T07 页）；失败/取消 → 回订单详情且订单仍为待支付；回调丢失时用 API-C-113 轮询兜底；超时未付（后端自动关单）展示「订单已关闭」 |

**T06 交付物**：实名 → 加购 → 下单 → 支付 → 结果的完整交易闭环。P0 累计 **16 条**（本批贡献 ME-008、TIC-008/009/010 共 4 条）。

---

### 3.7 T07 · 资产域（订单 + 票券 + 退票 + 出票）（3 人日 ｜ UI mock 可推进）

**覆盖**：QA B-6/B-7、F5；对应 PRD **TIC-011、ME-002/003/004/005/006/007、ME-013(P1★)**。

| 任务ID | 任务名 | 对应 PRD 编号 | 对应页面/接口 | 前置依赖 | 新增文件 | 修改文件 | 是否被后端阻塞 | 验收标准（可实测） |
|---|---|---|---|---|---|---|---|---|
| T07-01 | 订单列表（五态 Tab + 空态 + 角标） | ME-003、ME-006 | API-C-014、API-C-015 | 跨批 T03-03、T03-04、T06-06 | `pages/order/list.{js,json,wxml,wxss}`、`components/order-card/*` | `services/order.js` | mock 可推进（真实数据需 BE-3c） | 五态 Tab（全部/待支付/处理中/已完成/售后）切换正确，选中蓝字加粗 + 下划线；`summary` 角标与列表一致；空态「暂无订单」；待支付可在列表内发起支付 |
| T07-02 | 订单详情（金额/状态/支付信息/取消） | ME-007、ME-006 | API-C-016、API-C-017 | 本批 T07-01 | `pages/order/detail.{js,json,wxml,wxss}` | 无 | 同上 | 商品、金额（全部由 `components/price` 渲染）、状态、支付信息齐全；待支付可「取消订单」（017，需实名）与「继续支付」；取消后列表/角标即时刷新 |
| T07-03 | 退票（售后）申请与进度 | ME-013（P1★） | API-C-033/034/035 | 本批 T07-02 | 无（**不新增页面**：PRD §7 无退款页，进度内联于订单详情） | `pages/order/detail.*`、`services/refund.js` | 同上（需 BE-3e） | 明确展示「不支持自助退票，需客服初审 + 财务复核」（Q7/Q17）；提交后展示进度节点；同一订单重复点击不产生第二张申请单（后端幂等 + 前端按钮禁用） |
| T07-04 | 票券列表（六态 Tab + 空态） | ME-002、ME-004、TIC-011 | API-C-020、API-C-021 | 跨批 T03-03、T06-06 | `pages/ticket/list.{js,json,wxml,wxss}`、`components/ticket-card/*`、`services/ticket.js` | 无 | 同上（需 BE-3d） | 六态 Tab（全部/待使用/已使用/已失效/转让中/已转让）切换正确；空态「**票券空空捏**」；角标与列表一致；支付成功后由结果页「查看票券」直达并落到「待使用」 |
| T07-05 | 票券详情与核销二维码 | ME-005、TIC-011 | API-C-022（含 `qr_token`） | 本批 T07-04 | `pages/ticket/detail.{js,json,wxml,wxss}` | 无 | 同上 | 二维码可被管理端核销端扫码识别（契约 §8.2 方案）；VIP 票展示 `entryCount/entryLimit` 多次入场剩余次数；已使用/已失效明确提示不可重复核销（PRD §9 防重复核销） |
| T07-06 | 资产域与首页/TabBar 角标联动 | ME-002、ME-003、TIC-002 | — | 本批 T07-01、T07-04 | 无 | `pages/user/index.js`、`pages/index/index.js`（四宫格角标） | 否 | 支付成功 / 取消订单 / 退票提交后，返回「我的」时 summary 自动重拉、角标刷新（不出现「列表已变但角标未变」） |

**T07 交付物**：出票与票券/订单资产闭环。P0 累计 **23 条**（本批贡献 TIC-011、ME-002/003/004/005/006/007 共 7 条）。

---

### 3.8 T08 · 报名闭环（3 人日 ｜ UI mock 可推进）

**覆盖**：QA F6 与 P0 报名缺口；对应 PRD **SIG-001/002/004/005/006**（5 条 P0，MVP 必需）。

| 任务ID | 任务名 | 对应 PRD 编号 | 对应页面/接口 | 前置依赖 | 新增文件 | 修改文件 | 是否被后端阻塞 | 验收标准（可实测） |
|---|---|---|---|---|---|---|---|---|
| T08-01 | 报名 Tab 首页（记录卡 + 提醒入口 + 活动列表） | SIG-001、SIG-002 | API-C-005（`eventType=SIGNUP`/`MIXED` 过滤，**解掉评审 U1**）、API-C-025/026 | 跨批 T03-03、T04-01 | 无 | `pages/signup/index.*`（由 T01 占位重写为正式页）、`services/signup.js`、`services/event.js` | mock 可推进；真实过滤行为需 BE-3b | 「报名记录 / 查看我的活动报名」卡片可见且可跳 `pages/signup/records`；活动列表只含可报名活动（`eventType != TICKET`）；到底显示「没有更多活动啦~」 |
| T08-02 | 报名项目列表（活动详情报名态 / 报名首页） | SIG-004 | API-C-023 `/signup-items` | 跨批 T05-03、本批 T08-01 | 无 | `pages/event/detail.*`（报名态渲染）、`pages/signup/index.*` | mock 可推进；真实数据需 BE-1 放行 `/signup-items` + BE-3d | 展示项目名称、状态标签（未开始/进行中/已结束）、报名起止时间；窗口外不可点击（灰显 + 文案）；无项目时显示占位 |
| T08-03 | 报名记录列表与状态筛选 | SIG-006 | API-C-025、API-C-026 | 本批 T08-01 | `pages/signup/records.{js,json,wxml,wxss}` | 无 | 同上 | 五态 Tab（全部/已通过/退回/申请中/未通过）切换正确；空态「暂无报名记录 / 您还没有报名任何活动」+「去发现活动」按钮；角标与列表一致 |
| T08-04 | 报名表单 + 资质材料上传 | SIG-005 | API-C-024（10min 幂等）、API-C-043 `POST /api/files/upload` | 本批 T08-02 | `services/file.js` | `services/signup.js`、`utils/idgen.js`（scope=signup） | mock 可推进；`wx.uploadFile` 真机需 BE-3d（FileStorage） | 必填本地校验齐全；`wx.chooseMedia` 选图/附件可上传并回填 URL；提交后状态「申请中」；连点提交只产生一条记录 |
| T08-05 | 报名详情与审核意见 | SIG-006（详情部分） | API-C-027 | 本批 T08-03 | 无（详情以半屏弹层承载，**不新增 PRD 之外的页面**） | `pages/signup/records.*` | 同上 | 点击记录查看审核意见；「退回」态显示退回原因（重提入口 API-C-103 属 P1，留到 T09-05） |

**T08 交付物**：报名主闭环齐备，**P0 累计 28 条 = 小程序侧 P0 全部达成**（分母 29 含管理端 SYS-005）。

---

### 3.9 T09 · P1 收尾（3 人日 ｜ UI mock 可推进）

**覆盖**：QA F7 与 §4.2 的 P1 缺口；对应 PRD **ME-009/010/011/012/015、SIG-003/007/008**。

| 任务ID | 任务名 | 对应 PRD 编号 | 对应页面/接口 | 前置依赖 | 新增文件 | 修改文件 | 是否被后端阻塞 | 验收标准（可实测） |
|---|---|---|---|---|---|---|---|---|
| T09-01 | 我的通行证（七类身份凭证） | ME-009 | API-C-036/037/038/039 | 跨批 T03-03、T06-01（申请需实名） | `pages/pass/list.{js,json,wxml,wxss}`、`services/pass.js` | `constants/enums.js`（补七类 `COSER_FREE`/`OFFICIAL_PHOTOGRAPHER`/`STAFF`/`EXHIBITOR`/`PARTNER`/`GUEST`/`PRESS` 文案） | **是（硬卡点：BE-2 缺 Pass/PassApply + BE-3e）**；UI 可 mock 先行 | 七类命名与 Q10 一致；空态「证件空空捏」；**无「转让中/已转让」态**（通行证不可转让）；详情复用 T07-05 二维码样式，是否独立页见 U2（未确认前用半屏弹层）；**Tab 为四态「全部/待使用/已使用/已失效」（U8 已决策 2026-10-07），枚举只在 `constants/enums.js` 一处定义** |
| T09-02 | 优惠券 + 兑换码（**入口 + 未开放占位**） | ME-010、ME-011 | API-C-106、API-C-107（契约 §6 仅清单，字段未展开） | 跨批 T03-01 | `pages/coupon/list.*`、`pages/redeem/index.*` | 无（占位页不调接口） | **是（硬卡点：BE-5 字段未展开）** | 「我的」页两入口可见；进入显示「功能即将开放」占位 + 返回入口（不白屏、不报错）；字段展开后单开补做批次，届时 UI 骨架已就位 |
| T09-03 | 领取转让（仅票券） | ME-012 | API-C-040/041/042（附加 111/112） | 跨批 T07-04、T06-01（转让需实名） | `pages/transfer/index.{js,json,wxml,wxss}`、`services/transfer.js` | 无 | 同上（需 BE-3e） | 发起/领取两条路径均需登录 + 实名（契约 §7.4）；一票一转让、24h 过期由后端保证，前端只展示状态文案；**不出现通行证转让入口**（Q10） |
| T09-04 | 联系客服与站点配置 | ME-015 | API-C-114 `GET /api/cms/config`、API-C-115 `GET /api/cms/agreement` | 跨批 T04-03 | 无（客服入口落在「我的」页） | `pages/user/index.*`、`services/cms.js` | 是（需 BE-3e） | 客服入口可点（微信客服/电话按 cms 配置渲染）；协议文案来自 `cms/agreement` 而非前端硬编码；`cms/**` 属游客放行，未登录也能打开 |
| T09-05 | 报名提醒 + 审核通知 + 现场签到 | SIG-003、SIG-007、SIG-008 | API-C-105、API-C-103、API-C-104（API-C-119 模板下发属 P2） | 跨批 T08-03 | 无 | `pages/signup/index.*`（「接收报名进度提醒 / 去设置」入口）、`pages/signup/records.*`（退回重提、签到） | 是（需 BE-3e；订阅消息另需模板 ID） | `wx.requestSubscribeMessage` 授权引导可拉起（**需真机 + 正式 AppID**）；退回记录可重提并重回「申请中」；签到防重复（已签到显示状态） |
| T09-06 | mock 分批退役与全链路回归 | —（收口） | 全部已对接接口 | 各后端组就绪 | 无 | `config/env.js`（按域下线的分区开关） | 以各组 BE-3 就绪为准 | 每关一个域的 mock 即跑一次该域回归；最终 `useMock=false` 走真接口全链路；`grep -rn useMock manzhan-miniapp/services` 结果与登记表一致（不允许「说关了其实没关」） |

**T09 之后**：`ME-014`（P2 关注公众号）、`ME-017`（P2 黑卡，Q12 裁决不做）、`ME-016`（Q1 明确不做）——**不在本计划排期**，若要求补做须另开计划。

---

## 4. 文件清单总表

> 路径 → 所属批次 → 职责一句话。**页面四件套合并为一行**（`.js`/`.json`/`.wxml`/`.wxss` 同批同职责）。

### 4.1 工程根与新分层

| 文件路径 | 批次 | 职责（一句话） |
|---|---|---|
| `config/env.js` | T01 新增 / T02 修改 / T09 修改 | 唯一环境真源：按 `envVersion` 选 BaseURL，承载 `useMock`/`mockScene`/超时/版本常量 |
| `utils/config.js` | T01 修改 | 降级为 `env.js` 转发层（保留 `STORAGE_KEYS`），删除手工 `ENV` 开关 |
| `utils/request.js` | T02/T04/T06 修改 | 唯一网络出口：契约头、超时、`R<T>` 解包、401 单飞续期、40110/429/403 分流 |
| `utils/api-error.js` | T01 新增 | `ApiError` 与语义判定（`isExpired`/`isRealnameRequired`/`isRateLimited`）唯一定义处 |
| `utils/format.js` | T01 新增 | 金额分→元、时间 GMT+8、`DATE`、倒计时、脱敏渲染辅助（**全站唯一金额换算源**） |
| `utils/idgen.js` | T01 新增 / T02 修改 | UUID 生成：`X-Request-Id` 与 `X-Idempotency-Key` 唯一来源（含复用持有机制） |
| `utils/emitter.js` | T01 新增 | 极简事件总线：`auth:expired`/`auth:need-realname`/`rate:limited` 发布订阅 |
| `utils/ui.js` | T01 新增 | toast / loading（计数去重）/ modal 统一出口 |
| `constants/codes.js` | T01 新增 | 业务码常量 + 中文兜底文案映射（后端漏 `message` 时不出现 undefined） |
| `constants/enums.js` | T01 新增 / T07 T08 T09 修改 | 票券六态 / 订单五态 / 报名五态 / 通行证七类 ↔ 中文 ↔ Tab 定义唯一对照表 |
| `assets/index.js` | T03 新增 | base64/SVG 空态插画导出（≤5KB/张，避免 PNG 撑爆 2MB 主包） |
| `app.js` | T02/T06 修改 | 仅做：环境注入、事件总线订阅与全局出口、`globalData`(env/session/redirectUrl) |
| `app.json` | T01 修改 | pages 18 项 + tabBar 3 项 + `lazyCodeLoading: requiredComponents` |
| `app.wxss` | T03 修改 | 全局样式与 CSS 变量（主色/灰阶/圆角/间距），换肤只改此处 |
| `project.config.json` | T01 修改 | AppID 回填正式值；保留 `urlCheck:false`（提测前关）、`ignoreUploadUnusedFiles:true` |
| `README.md` | T01/T02 修改 | 目录结构、环境自增、`services/` URL 纪律、幂等键约定、验收命令 |

### 4.2 services 层（**唯一允许出现 URL 字面量的目录**）

| 文件路径 | 批次 | 职责（一句话） |
|---|---|---|
| `services/auth.js` | T02 | 登录/刷新/单飞续期/登出/本地会话快照（001、002） |
| `services/user.js` | T02 骨架 / T04 填充 | 用户资料读写（003、004） |
| `services/event.js` | T02 骨架 / T05 T08 填充 | 活动列表/详情/场次/票种/报名项目（005~008、023） |
| `services/cart.js` | T02 骨架 / T06 填充 | 购物车增删改（009~012） |
| `services/order.js` | T02 骨架 / T06 T07 填充 | 下单、取消、列表、详情、summary（013~017） |
| `services/pay.js` | T02 骨架 / T06 填充 | 发起支付 + `wx.requestPayment` + 状态兜底轮询（018、113） |
| `services/ticket.js` | T02 骨架 / T07 填充 | 票券列表/summary/详情（020~022） |
| `services/signup.js` | T02 骨架 / T08 填充 | 报名记录列表/summary/详情/提交（024~027、103/104） |
| `services/realname.js` | T02 骨架 / T06 填充 | 实名列表/新增/删除（028~030） |
| `services/message.js` | T02 骨架 / T05 填充 | 留言列表与发布（031、032、108/109） |
| `services/refund.js` | T02 骨架 / T07 填充 | 退票申请与进度（033~035） |
| `services/pass.js` | T02 骨架 / T09 填充 | 通行证列表/详情/申请/申请列表（036~039、110） |
| `services/transfer.js` | T02 骨架 / T09 填充 | 转让发起/详情/领取（040~042、111/112） |
| `services/file.js` | T02 骨架 / T08 填充 | 材料上传统一出口（`wx.uploadFile`，043） |
| `services/cms.js` | T02 骨架 / T09 填充 | 站点配置与协议文案（114、115） |
| `services/mock/index.js` | T02 新增 / 各批维护 | mock 适配器：按域 + 场景返回 fixture，前端脱钩后端的总开关 |
| `services/mock/fixtures/*.js` | T02 新增 / 各批扩充 | 各域 fixture（字段必须与契约 §5 响应表逐字段一致） |

### 4.3 behaviors 与 components

| 文件路径 | 批次 | 职责（一句话） |
|---|---|---|
| `behaviors/paging.js` | T03 | 分页：pageNum/hasNext/list + `onReachBottom` + 下拉刷新 + 重试 |
| `behaviors/load-status.js` | T03 | 首屏骨架 / 内容 / 空态 / 错误重试四态机（SYS-004） |
| `behaviors/need-login.js` | T03 新增 / T04 T06 修改 | 声明式登录拦截 + 实名门槛（SYS-001、契约 §7.4） |
| `behaviors/summary-tabs.js` | T03 | 状态 Tab 列表页通用行为（Tab 定义 + summary 角标） |
| `components/empty-state/*` | T03 | 空态：插画 + 主文案 + 副文案 + 引导按钮（§10.6） |
| `components/list-footer/*` | T03 | 加载中 / 没有更多 / 加载失败点击重试 |
| `components/skeleton/*` | T03 | 首屏骨架屏（卡片列表通用） |
| `components/status-tabs/*` | T03 | 横向状态 Tab（选中蓝字加粗 + 下划线，§10.4） |
| `components/price/*` | T03 | 金额统一渲染（整数分 → `¥xx.xx`） |
| `components/countdown/*` | T03 | 支付倒计时（订单 `expire_time`） |
| `components/auth-sheet/*` | T03 新增 / T04 接线 | 半屏登录授权弹层（不打断浏览上下文） |
| `components/avatar-nickname/*` | T04 | 头像/昵称新能力（`chooseAvatar` + nickname input，规避 T12） |
| `components/event-card/*` | T05 | 活动卡片（首页与报名首页复用） |
| `components/ticket-type-tag/*` | T05 | 票种横滑标签 + 价格区间（TIC-006） |
| `components/cart-item/*` | T06 | 购物车行项（勾选/改量/失效标记） |
| `components/realname-item/*` | T06 | 实名列表项（只渲染 `*_mask`） |
| `components/order-card/*` | T07 | 订单卡片（列表复用，含状态操作区） |
| `components/ticket-card/*` | T07 | 票券卡片（含六态视觉） |

### 4.4 pages（严格对齐 PRD §7 的 18 页）

| 页面四件套 | 批次 | 职责（一句话） |
|---|---|---|
| `pages/index/index.*` | T01 修改 / T03 临时 / T04 宫格 / T05 重写 | 购票首页（Tab1）：Banner + 四宫格 + 活动列表 |
| `pages/signup/index.*` | T01 新增占位 / T08 重写 | 报名首页（Tab2）：记录卡 + 提醒入口 + 可报名活动列表 |
| `pages/signup/records.*` | T08 | 报名记录：五态 Tab + 空态 + 详情（P1 重提/签到在 T09） |
| `pages/event/detail.*` | T05 | 活动详情：三 Tab + 票种/场次 + 底部操作栏 |
| `pages/event/message.*` | T05 | 留言板（**本计划作为 `event/detail` 第三 Tab 渲染**（PRD §7 允许「可为详情内 Tab」），本目录保留占位路由供未来深链） |
| `pages/cart/index.*` | T06 | 购物车：多选 + 合并结算 + 失效标记 |
| `pages/pay/result.*` | T06 | 支付结果：成功跳票券 / 失败回订单 |
| `pages/ticket/list.*` | T07 | 票券列表：六态 Tab + 空态「票券空空捏」 |
| `pages/ticket/detail.*` | T07 | 票券详情：核销二维码 + VIP 多次入场次数 |
| `pages/order/list.*` | T07 | 订单列表：五态 Tab + 空态「暂无订单」 |
| `pages/order/detail.*` | T07 | 订单详情：金额/状态/支付 + 取消/支付/退票（退票进度内联） |
| `pages/realname/index.*` | T06 | 实名管理：类型下拉 + 列表 + 新增/刷新（交易链路前置） |
| `pages/pass/list.*` | T09 | 通行证：七类凭证 + 空态「证件空空捏」（无转让态） |
| `pages/coupon/list.*` | T09 | 优惠券：**入口 + 未开放占位**（契约字段未展开） |
| `pages/redeem/index.*` | T09 | 兑换码：**入口 + 未开放占位**（契约字段未展开） |
| `pages/transfer/index.*` | T09 | 领取转让：发起/领取（仅票券，需实名） |
| `pages/user/index.*` | **T01 由 `pages/mine/index.*` 重命名** / T04 重写 / T07 T09 小改 | 我的（Tab3）：用户卡片 + 三分组卡 + 列表项 |
| `pages/auth/login.*` | T04 | 登录授权：授权按钮 + 来源页回跳重放 |

> **重命名动作（T01-02）**：删除 `pages/mine/` 目录，新建 `pages/user/` 并迁入 4 个文件；同步改 `app.json` 的 `pages[1]` 与 `tabBar.list[2].pagePath`、README 目录说明。**现在只有「我的」一个页面受影响，是重命名成本最低窗口**（评审 §3.2①）。

---

## 5. 建议目录结构树

```
manzhan-miniapp/
├─ app.js                         仅：环境注入 + 事件总线订阅 + globalData(env/session/redirectUrl)
├─ app.json                       pages(18) / tabBar(3: 购票·报名·我的) / lazyCodeLoading
├─ app.wxss                       全局样式 + CSS 变量（--color-primary 等）
├─ project.config.json            appid=正式值（待回填）｜urlCheck:false｜ignoreUploadUnusedFiles:true
├─ sitemap.json                   （不变）
├─ README.md                      环境自增 / services 纪律 / 幂等约定 / 验收命令
├─ config/
│  └─ env.js                      ★ 唯一环境真源：envVersion→BaseURL + useMock + mockScene + timeout
├─ utils/
│  ├─ request.js                  ★ 改造：契约头/超时/401单飞续期/40110分流/X-Trace-Id/403分支
│  ├─ api-error.js                ApiError + isExpired/isRealnameRequired/isRateLimited
│  ├─ format.js                   ★ fen2yuan / dateTime / date / countdown
│  ├─ idgen.js                    ★ uuid() + idemKey(scope)
│  ├─ emitter.js                  事件总线
│  ├─ ui.js                       toast / loading(计数去重) / modal
│  └─ config.js                   （deprecated）转发 env.js，仅留 STORAGE_KEYS
├─ constants/
│  ├─ codes.js                    业务码 + 中文兜底文案
│  └─ enums.js                    票券6态/订单5态/报名5态/通行证7类 ↔ 中文 ↔ Tab
├─ assets/
│  └─ index.js                    base64/SVG 空态插画（≤5KB/张）
├─ services/                      ★★ 唯一允许 URL 字面量的目录；页面禁止 require utils/request
│  ├─ auth.js  user.js  event.js  cart.js  order.js  pay.js  ticket.js
│  ├─ signup.js  realname.js  message.js  refund.js  pass.js  transfer.js
│  ├─ file.js  cms.js
│  └─ mock/
│     ├─ index.js                 适配器：domain + api + scene → fixture
│     └─ fixtures/*.js            各域 fixture（逐字段对齐契约 §5）
├─ behaviors/                     ★★ 微信原生逻辑复用（等价 mixin）
│  ├─ paging.js  load-status.js  need-login.js  summary-tabs.js
├─ components/                    ★★ 公共组件
│  ├─ empty-state/  list-footer/  skeleton/  status-tabs/  price/  countdown/
│  ├─ auth-sheet/  avatar-nickname/
│  └─ event-card/  ticket-type-tag/  cart-item/  realname-item/  order-card/  ticket-card/
└─ pages/                         ★ 严格对齐 PRD §7
   ├─ index/index                 购票首页（Tab1）
   ├─ signup/index                报名首页（Tab2）      signup/records
   ├─ event/detail                活动详情（三 Tab）    event/message（占位路由）
   ├─ cart/index                  购物车
   ├─ pay/result                  支付结果
   ├─ ticket/list   ticket/detail
   ├─ order/list    order/detail
   ├─ realname/index
   ├─ pass/list
   ├─ coupon/list   redeem/index   transfer/index
   ├─ user/index                  ← 由 pages/mine/index 重命名而来（Tab3）
   └─ auth/login
```

---

## 6. 后端配合项清单

> 「硬卡点」= 不满足则对应前端批次**无法完成验收**（不只是上线受阻）。

| # | 后端动作 | 依据出处 | 卡住的前端批次 | 硬卡点 | 现状（实测） |
|---|---|---|:--:|:--:|---|
| **BE-1** | `SecurityConfig.java:50-54` `WHITELIST` 补 **8 条**放行：`GET /api/events`、`/events/{id}`、`/sessions`、`/ticket-types`、`/signup-items`、`/events/{id}/messages`、`/banners`、`/cms/**` | 契约 §2.2 vs `SecurityConfig.java:50-54`（仅 3 条） | **T05**、T09 | ✅ 是 | 未修（修复量 8 行） |
| **BE-2** | `manzhan-domain` 补 `Cart` / `CartItem` / `Pass` / `PassApply` 四实体与 Mapper（原 T02 未开工） | `KICKOFF-ASSESSMENT.md:86`、`IMPLEMENTATION-GAP-AUDIT.md` §2 | **T06**、**T09** | ✅ 是 | **进行中**：本次复核（2026-10-07）`git status` 显示工作区已存在 `Cart/CartItem/Pass/PassApply` 实体与各 Mapper、以及 `CartService`/`OrderCreateService`/`PayService`/`PassService` 等领域服务，但**全部为 untracked（未提交）**，需确认能否编译通过并进 C 端使用 |
| **BE-3a** | A 组 Controller：`/auth/wx-login`、`/auth/refresh`、`/user/profile`(GET/PUT) | 契约 §4 A 组 | T04 | ❌ 软（UI 可 mock；真机需 BE-3a + BE-4） | mapping = 0 |
| **BE-3b** | B 组 Controller：`/api/events`(含 `eventType` 过滤)、`/events/{id}`、`/sessions`、`/ticket-types` | 契约 §4 B 组 | T05 | ❌ 软 | mapping = 0 |
| **BE-3c** | C + D 组：`/api/cart*`（009~012）、`/orders`、`/orders/{id}`、`/orders/summary`、`/cancel`、`/pay`、`/pay/notify` | 契约 §4 C/D 组 | T06、T07 | ❌ 软 | mapping = 0 |
| **BE-3d** | E + F + G + L 组：`/tickets*`（020~022）、`/signup-records*`（023~027）、`/realname*`（028~030）、`/files/upload`（043） | 契约 §4 E/F/G/L 组 | T06（实名）、T07（票券）、T08（报名） | ❌ 软 | mapping = 0 |
| **BE-3e** | H + I + J + K 组：留言（031/032）、退款（033~035）、通行证（036~039）、转让（040~042）+ §6 的 103~115 | 契约 §4 H/I/J/K 组、§6 | T09 | ❌ 软 | mapping = 0 |
| **BE-4** | 正式 AppID + 微信支付商户号绑定（`project.config.json` appid、`wx.provider` 由 `stub` 切真、`WxAuthProvider` 走 code2session） | QA R-1、评审 T13/T14/R17、`application.yml:56 provider: stub` | T04、T06、T09 | ✅ 是 | 占位 `touristappid` + 桩 provider |
| **BE-5** | 契约 §6 的 `/api/coupons`（106）、`/api/redeem`（107）**字段展开**（现仅清单级） | 评审 U3、契约 §6 | T09-02 | ✅ 是（无字段只能占位） | 未展开 |
| **BE-6** | 业务异常务必返回 `message`；业务码稳定（`40110`/`40001`/`40014`/`40004`/`40303`） | 契约 §2.3、§3 | T02、T06 | ❌ 软（前端已有兜底，但不替代） | 待测 |
| **BE-7** | 每日发布接口进度卡尺：`grep -rEc "@(Get\|Post\|Put\|Delete\|Request)Mapping" manzhan-api-c/src/main/java` | 评审 R1③ | 全部含「脱 mock」批次 | ❌ 软（进度可视化） | 2026-10-07 复核仍为 **0**；同期 `SecurityConfig.WHITELIST` 实测仍只有 3 条（BE-1 未做），故本计划的后端阻塞判断**仍然成立** |

> **复核时点声明**：上表「现状」列以 **2026-10-07** 的实测为准（命令见 §附录 A）。其中 BE-2（domain 四实体）在本次复核时已出现于工作区但未提交，后端若在此期间继续推进，**请以实际 mapping 计数与 `git status` 为准重新校准 T06/T09 的阻塞判定**。

**建议的「后端组 ↔ 前端批次」成对节奏**

| 轮次 | 后端交付 | 前端获益 |
|---|---|---|
| 第 1 轮 | BE-1（8 行）+ BE-3a | T04 可真机登录、T05 可真机浏览 —— **收益最大、成本最小** |
| 第 2 轮 | BE-2 + BE-3d（realname/tickets/signup/upload） | T06 实名、T07 票券、T08 报名 |
| 第 3 轮 | BE-2(Cart) + BE-3c | T06 购物车/下单/支付、T07 订单 |
| 第 4 轮 | BE-3e + BE-5 | T09 全量 + coupon/redeem 转正 |

---

## 7. 里程碑与完成度曲线

**口径**：P0 分子 = PRD §12.2 的 29 条中**由小程序承载的 28 条**（SYS-005 属管理端，不计）；页面完成率 = PRD §7 的 18 页中**承载 PRD 关键元素**（非占位）的页数。

| 批次 | 本批达成 P0 | P0 累计（/28） | P0 完成率 | 占 29 条口径 | 页面累计（/18） | 页面完成率 | 里程碑含义 |
|---|---|---:|---:|---:|---:|---:|---|
| 起点（现状） | — | 0 | 0% | 0% | 0（2 占位） | 0% | 空壳工程 |
| ↑ 🟢 **2026-10-08 脚注** | — | — | — | — | — | — | **本行的「2 占位」为 2026-10-07 计划编制时的实测值。** T01-02 另新增了 `pages/signup` 占位，故 2026-10-08 实测为 **3 占位 tab（index / signup / user）+ 1 临时演示页（`pages/dev/board`，T05 收口时删除）**。**页面完成率 0/18 的结论不变且与代码完全吻合**（0 为「严格已实现」口径），此处仅订正占位页计数 |
| **T01** | — | 0 | 0% | 0% | 0 | 0% | 地基可开工（不产出需求完成度） |
| **T02** | — | 0 | 0% | 0% | 0 | 0% | 网络契约合规 + mock 解耦 |
| **T03** | SYS-004 | 1 | 3.6% | 3.4% | 0 | 0% | 空态/加载/错误三态底座 |
| **T04** | SYS-001/002/003、ME-001 | 5 | 17.9% | 17.2% | 2 | 11.1% | **身份链路打通** |
| **T05** | TIC-002/003/004/005/006/007/012 | 12 | 42.9% | 41.4% | 5 | 27.8% | **浏览闭环打通**（SYS-001 终验依赖 BE-1） |
| **T06** | ME-008、TIC-008/009/010 | 16 | 57.1% | 55.2% | 8 | 44.4% | **交易闭环打通**（支付真机依赖 BE-4） |
| **T07** | TIC-011、ME-002/003/004/005/006/007 | 23 | 82.1% | 79.3% | 12 | 66.7% | **出票与资产闭环打通** |
| **T08** | SIG-001/002/004/005/006 | **28** | **100%** | 96.6% | 14 | 77.8% | **小程序侧 P0 全达成**（MVP 双主线闭环齐备） |
| **T09** | P1 收尾（不增 P0） | 28 | 100% | 96.6% | 18 | **100%** | 18 页全量齐备；剩余 3.4% 为管理端 SYS-005 |

```mermaid
---
config:
  xyChart:
    width: 720
    height: 320
---
xychart-beta
  title "完成度累计曲线（%）"
  x-axis ["起点", "T01", "T02", "T03", "T04", "T05", "T06", "T07", "T08", "T09"]
  y-axis "完成度 %" 0 --> 100
  line "P0 完成率(/28)" [0, 0, 0, 3.6, 17.9, 42.9, 57.1, 82.1, 100, 100]
  line "页面完成率(/18)" [0, 0, 0, 0, 11.1, 27.8, 44.4, 66.7, 77.8, 100]
```

> ⚠️ **口径提醒**：上表为**理论累计值**，假设「前端 UI 完成 + 后端对应 Controller 同批就绪 + mock 已退役」同时成立。若某批次后端组未就绪，则该批次只能记「UI 完成度」，**P0 分子暂不计**——避免用 mock 冒充交付。

---

## 8. 风险登记表（继承 R1~R20 / R-1~R-12 / X-1~X-3）

| 风险ID | 来源 | 等级 | 风险一句话 | 消解批次 |
|---|---|:--:|---|---|
| R1 | 架构 | 🔴 P0 | 后端零实现 + 白名单漏 8 条放行 | T02（mock 解耦）/ **后端 BE-1** |
| R2 | 架构 | 🔴 P0 | 无静默续期，2h 必掉线 | T02-02 |
| R3 | 架构 | 🔴 P0 | 缺契约必填头 `X-Client-Version` | T02-01 |
| R4 | 架构 | 🔴 P0 | 环境开关手工切 + 无 trial/release 感知 | T01-03 |
| R5 | 架构 | 🟠 P1 | 登录拦截缺统一机制 | T03-04 + T04-02 |
| R6 | 架构 | 🟠 P1 | `40110` 当普通 toast，流程断头 | T02-03 + **T06-02** |
| R7 | 架构 | 🟠 P1 | 缺 `services/` 层，URL 散落 18 页 | T02-04 |
| R8 | 架构 | 🟠 P1 | 缺 `components/` + `behaviors/` | T03-01~04 |
| R9 | 架构 | 🟠 P1 | 缺金额/时间统一格式化 | T01-04 + T03-02 |
| R10 | 架构 | 🟠 P1 | 幂等键无生成/复用约定 | T01-04 + T02-05 |
| R11 | 架构 | 🟠 P1 | tabBar 少一项 + 路径不符 PRD | T01-02 |
| R12 | 架构 | 🟡 P2 | `/actuator/health` 生产必失败且绕过 request | T01-05 |
| R13 | 架构 | 🟡 P2 | 并发 401 多次 toast / 多次跳转 | T02-02（单飞队列） |
| R14 | 架构 | 🟡 P2 | 无 timeout，弱网卡死无反馈 | T02-01 |
| R15 | 架构 | 🟡 P2 | 13 个页面模块目录未建 | T01-02 + T05~T09 |
| R16 | 架构 | 🟡 P2 | domain 缺 Cart/CartItem/Pass/PassApply | 🟢 **已解除（2026-10-08）** —— 四实体 + Mapper + Service 已落地（BE-2 解除） |
| R17 | 架构 | 🟡 P2 | AppID=touristappid + `wx.provider: stub` | T01-06 + **运营 BE-4** |
| R18 | 架构 | 🟡 P2 | 包体趋势：PNG 空态插画逼近 2MB | T03-02（SVG/base64，预留 CDN） |
| R19 | 架构 | 🟡 P2 | 头像昵称能力变更（`wx.getUserProfile` 受限） | T04-03（`chooseAvatar` + nickname input） |
| R20 | 架构 | 🟡 P2 | `message` 为空时 toast 内容不可控 | T01-04（`constants/codes.js`） |
| R-1 | QA | 🟡 | AppID 占位 | T01-06 + BE-4 |
| R-2 | QA | 🟠 | 缺 `X-Client-Version` | T02-01 |
| R-3 | QA | 🟠 | 登录页路径口径不一致 | T01-02（统一 `pages/auth/login`）+ T04-01 |
| R-4 | QA | 🟠 | 「我的」页路径口径不一致 | T01-02（重命名） |
| R-5 | QA | 🟡 | `urlCheck:false` 提测前须关闭 | README 上线检查表（每批通用项） |
| R-6 | QA | 🟠 | 工程从未提交 git | T01-01 |
| R-7 | QA | 🟠 | `handleUnauthorized` 无条件 `switchTab` | T04-01（`reLaunch` + 来源页回跳） |
| R-8 | QA | 🟡 | 首页 health 按钮绕过 request | T01-05 |
| R-9 | QA | 🔴 | 环境开关手工切 ⇒ release 白屏 | T01-03 |
| R-10 | QA | 🔴 | `40110` 当普通 toast | T06-02 |
| R-11 | QA | 🟠 | 缺金额/时间格式化 | T01-04 |
| R-12 | QA | 🟠 | 幂等键无生成器/无复用约定 | T02-05 |
| X-1 | QA | 🔴 | api-c mapping = 0 | 🟢 **已解除（2026-10-08）** —— 实测 14 Controller / **43 个方法级接口**（另有 14 条类级前缀，宽口径 57），mock 可逐步退役 |
| X-2 | QA | 🔴 | WHITELIST 缺 8 条游客放行 | 🟢 **已解除（2026-10-08）** —— 6 条 GET 已放行（BE-1 解除）；`/api/cms/**` 待补，卡 T09-04 |
| X-3 | QA | 🟠 | domain 缺四实体 | 🟢 **已解除（2026-10-08）** —— 四实体已落地（BE-2 解除） |

---

## 9. 每批次验收检查清单

> 每批交付逐条打勾；**未全部打勾不得进入下一批**。

**通用（每批必核）**
- [ ] 变更表与本报告 §3「新增文件/修改文件」列一致，无跨批偷跑文件
- [ ] 未修改五份基线文档（PRD / 契约 / 两份评审报告 / 缺口审计）
- [ ] `grep -rn "^\s*&-" --include="*.wxss" manzhan-miniapp/` 零命中（WXSS 不支持 SCSS 嵌套，评审 T3）
- [ ] `grep -rniE "taro|uni-app|@tarojs|dcloudio|webpack|vite|node_modules" manzhan-miniapp/` 除 README 说明外零命中（评审 T1）
- [ ] 开发者工具 Console 无报错；上传预览包体 < 2MB

### T01 地基收口
- [ ] `git log` 出现首个包含 `manzhan-miniapp/` 的提交；`git status` 无 `??`
- [ ] tabBar 三项「**购票 / 报名 / 我的**」可 `switchTab`；第 3 项 pagePath = `pages/user/index`
- [ ] `pages/mine/` 目录已不存在
- [ ] `grep -rn "ENV = " manzhan-miniapp/` 零命中；trial 预览时 BaseURL 为 HTTPS 且不含 `127.0.0.1`
- [ ] `format.fen2yuan(5600) === '56.00'`；`codes` 的 `40110` 有中文兜底文案
- [ ] health 按钮在非 develop 环境不渲染；`pages/` 下无裸 `wx.request`
- [x] ✅ **（原条件项）正式 AppID 已回填** —— `project.config.json:6` = `wx2c887a8af0ef0996`（2026-10-08 08:52）；⚠️ **待 commit**
- [ ] ⚠️ **（2026-10-08 新增，待补）提交 `project.config.json` 的 AppID 回填**，使 `git status --short project.config.json` 输出为空

### T02 网络底座 + services + mock
- [ ] 任一请求头同时含 `X-Request-Id`(UUID 36) / `X-Client-Version` / `X-Channel` / `Authorization`
- [ ] `grep -rn "utils/request" manzhan-miniapp/pages` 零命中；`grep -rnE "'/api" manzhan-miniapp/pages` 零命中
- [ ] 14 个 services 在 `useMock=true` 下逐个可返回 fixture
- [ ] 过期 token + 并发 3 请求 → `/auth/refresh` 仅 1 次、业务全成功、无跳登录页
- [ ] mock 返回 `40110` → 触发 `auth:need-realname`；返回 `429` → 仅一次限流 toast
- [ ] 连点两次提交，`X-Idempotency-Key` 相同

### T03 组件与 behaviors
- [ ] 四场景（`ok/empty/error/loading`）在演示看板可切换且三态齐全
- [ ] `price` 是全站唯一金额换算点（无第二处 `/100`）
- [ ] 列表页具备：骨架屏 → 分页 →「没有更多活动啦~」→ 下拉刷新 → 错误重试
- [ ] `need-login` 声明式拦截生效；未登录触发半屏授权且**不跳页**
- [ ] 主包 < 1MB；插画均 < 5KB

### T04 登录 + 我的
- [ ] `wx.login` 全流程可通（真机需 BE-4）；登录后回到**来源页**并重放动作
- [ ] `request.js` 中 `/pages/login/index` 字面量消失
- [ ] 用户卡片含头像 / 昵称 / `ID userNo` / 编辑入口；`wx.getUserProfile` 零命中
- [ ] `PUT /api/user/profile` 可改昵称头像
- [ ] 三分组卡齐全；未登录点四宫格唤起授权弹层

### T05 浏览域
- [ ] **清理 token 后**首页能拉到活动列表（SYS-001「未登录可浏览」，**需 BE-1**）
- [ ] Banner 轮播可点跳活动；无数据时整区隐藏
- [ ] 活动详情三 Tab + `<rich-text>` + 黄色提示条 + 底部操作栏齐全
- [ ] 票种横滑 +「共 N 种」+ 价格区间（`min==max` 显示单值）
- [ ] 未选票种显示「你还没有选择票种噢~」
- [ ] 按天购票：`byDay=true` 强制选场次、切换场次票种刷新、售罄场次置灰
- [ ] 留言板：游客可读、发布需登录、带 1h 幂等键、敏感词提示来自后端 `message`

### T06 交易域
- [ ] 实名页：下拉默认身份证、列表仅 `*_mask`、空态「暂无实名信息」
- [ ] mock `40110` → 自动跳实名页 → 完成后回跳**自动重放**
- [ ] 未开售 / 无库存票种禁止加购并提示
- [ ] 购物车：勾选 / 改量 / 删除 / 失效标记 / 合并结算
- [ ] 下单带 24h 幂等键，重复提交返回同一订单
- [ ] 支付成功→票券、失败/取消→回订单且仍为待支付；回调丢失有轮询兜底

### T07 资产域
- [ ] 订单五态 Tab + summary 角标一致 + 空态「暂无订单」
- [ ] 订单详情金额/状态/支付信息齐全；待支付可取消 / 续付
- [ ] 退票：明确「非自助」，可提交并展示进度；不产生重复申请单
- [ ] 票券六态 Tab +「票券空空捏」；支付成功直达「待使用」
- [ ] 票券二维码可被核销端识别；VIP 显示多次入场剩余次数
- [ ] 返回「我的」/ 首页时 summary 与角标已刷新

### T08 报名闭环
- [ ] 报名首页：记录卡可跳、列表仅含 `eventType=SIGNUP/MIXED`、到底占位
- [ ] 报名项目：状态（未开始/进行中/已结束）与时间正确，窗口外不可点
- [ ] 报名记录五态 Tab + 空态「暂无报名记录 / 您还没有报名任何活动」+「去发现活动」
- [ ] 表单必填校验 + 材料上传回填 URL；提交后「申请中」；连点只产生一条
- [ ] 详情可看审核意见（退回显示原因）

### T09 P1 收尾
- [ ] 通行证七类命名与 Q10 一致；**无**转让相关状态；空态「证件空空捏」
- [ ] 优惠券 / 兑换码入口可见、进入显示未开放占位（不白屏不报错）
- [ ] 转让：发起 / 领取均需登录 + 实名；无通行证转让入口
- [ ] 客服入口与协议文案来自 `cms/**`；未登录也能打开
- [ ] 订阅消息授权可拉起（真机 + 正式 AppID）；退回可重提；签到防重复
- [ ] `env.useMock` 状态与「已就绪后端组」登记表一致，真接口全链路回归通过

---

## 10. 共用知识（Shared Knowledge）

| # | 纪律 | 落地/校验点 |
|---|---|---|
| 1 | **`services/` 是唯一允许 URL 字面量的目录**；页面禁止 `require('utils/request')` | T02-04 验收 grep |
| 2 | 只认 `code`：`code===0` 成功，否则取 `message`；HTTP 401/403/429/500 另有分支 | `utils/request.js` |
| 3 | 金额**一律整数分**，只在 `components/price` / `utils/format.fen2yuan` 换算 | T01-04 / T03-02 |
| 4 | 所有 ID 是**字符串**（雪花），禁止 `Number(id)`、`id+1`、与数字 `===` 比较 | README 纪律 |
| 5 | 实名敏感字段**只渲染 `*_mask`**，前端不拼接、不缓存明文 | T06-01 |
| 6 | 幂等键「一动作一 key」，成功或被明确拒绝后才允许更换 | T02-05 + README |
| 7 | tabBar 页只能 `wx.switchTab` 且**不可 URL 带参**，跨页数据走 `globalData`/storage 中转 | README（沿用既有纪律） |
| 8 | WXSS 扁平书写（禁 `&-`）、无构建无 npm 依赖，日期/金额/UUID 均自写 | 每批通用检查项 |
| 9 | 空态 / 加载态 / 错误态是每个列表页的**必交付项**，不允许只做 happy path | T03 + §9 清单 |
| 10 | 新页面 / 新接口必须先在任务表登记，禁止跳过计划自行加页面 | 全流程 |
| 11 | 提交粒度：一个 commit 对应一个任务ID（便于回滚与追溯） | git 约定 |
| 12 | 提测 / 提审前：关闭 `urlCheck:false`、配置 request 合法域名、关闭 mock | README 上线检查表 |

---

## 11. 前提与待确认事项（UNCLEAR）

> 继承评审 U1~U7，并补充本轮新发现项。**凡标「待确认」的项，前端不得自行发挥。**

| # | 事项 | 本计划处理 | 状态 |
|---|---|---|---|
| U1 | `GET /api/events` 的「只看可报名活动」过滤参数 | ✅ **已解决**：契约 §5.1 `API-C-005` Query 含 `eventType`（`TICKET`/`SIGNUP`/`MIXED`），报名 Tab 传 `SIGNUP`/`MIXED`，**无需改契约** | 已关闭 |
| U2 | `pages/pass/detail` 是否新增（PRD §7 无此页，契约有 API-C-037 详情） | 本计划**不新增页面**（不臆造 PRD 外页面），通行证详情先用半屏弹层；若产品确认需独立页，另开补丁批次 | 待产品确认 |
| U3 | `coupon` / `redeem` 契约字段未展开 | T09-02 只做**入口 + 未开放占位**；字段展开（BE-5）后单开补做批次 | 待后端/产品 |
| U4 | 契约 §8.4 称「在 `app.json` 配置合法域名」为措辞错误 | 前端以 README 为准（合法域名在微信公众平台配置）；契约文本不在前端批次修改范围，已上报 | 待文档维护者 |
| U5 | tabBar 是否需要图标 | T01 只落文字（PRD §7 / SYS-003 字面要求）；确认后仅改 `app.json` 的 `iconPath/selectedIconPath` | 待 UI 稿 |
| U6 | 登录页形态：PRD 独立页 vs 半屏弹层 | **两者并存**：`pages/auth/login` 作独立页（PRD §7），`components/auth-sheet` 作浏览链路内的半屏授权（不打断浏览） | 已由本计划裁决 |
| U7 | 主色（现状 `#ff5a5f` 与 PRD §10「主操作蓝、价格红」不一致） | 抽为 `app.wxss` CSS 变量，现状值冻结沿用；一处置换即可全站生效 | 待产品冻结 |
| **U8** | **新增**：`pages/pass/list` 的 Tab 数量冲突 —— PRD §7 写「四态（全部/待使用/已使用/已失效）」，而 ME-009 写「三态（全部/待使用/已失效）」 | ✅ **已决策（2026-10-07 产品拍板）**：**按 PRD §7 四态实现**。T09-01 落四态 Tab；枚举集中放在 `constants/enums.js`，改口径只改一处 | **已关闭** |
| **U9** | **新增**：`pages/event/message` 是独立页还是详情页内 Tab | ✅ **已决策（2026-10-07 产品拍板）**：**活动详情第三 Tab 内嵌实现**，不做独立页；保留 `pages/event/message` 占位路由供未来深链/通知跳转 | **已关闭** |
| **U10** | PRD §7 表头「优先级」易被当作接口优先级用于排期 | ✅ **已决策（2026-10-07 产品拍板）**：PRD §7 表头已改为「**页面优先级**」，并在表下补「页面优先级 ≠ 接口优先级」口径说明（含购物车反例）；本计划 §批次铁律同步引用 | **已关闭** |

---

## 附录 A：批次执行可复核命令

> ### ⚠ 2026-10-08 批注（命令口径已更新，务必先读）
>
> **本附录原为单仓（后端仓根 `D:/Project/ticket/manzhan-ticket`）语境，2026-10-08 起已失效**，原因有二：
> ① 仓库根已拆为**三仓**（后端 `manzhan-ticket/`、管理端 `manzhan-admin-web/`、小程序 `manzhan-miniapp/`）；
> ② Windows 盘符已由 `D:/Project/ticket/` 迁至 **`D:/Project/ticket/`**。
>
> **新口径（Git Bash）**：
> - **前端命令**（第 4/5/6 条）在 **`/f/ticket/manzhan-miniapp`** 下执行；
> - **后端命令**（第 1/2/3 条）在 **`/f/ticket/manzhan-ticket`** 下执行；
> - Windows 写法分别为 `D:/Project/ticket/manzhan-miniapp`、`D:/Project/ticket/manzhan-ticket`。
>
> **📌 关于下文仍存的 `manzhan-miniapp/` 路径前缀**：本文为 2026-10-07 编制时按单仓语境书写，
> 全文共 **20 处**该前缀。**为避免逐行改造成 20 行 diff 噪音，此处统一声明**：
> **正文中所有 `manzhan-miniapp/xxx` 路径，一律理解为「相对 `manzhan-miniapp/` 仓根」**，
> 即在 `/f/ticket/manzhan-miniapp` 下执行时应写为 `xxx`（如 `manzhan-miniapp/pages` ≡ `pages`）。
> **唯独第 1/2/3 条的后端命令中的 `manzhan-api-c/` / `manzhan-domain/` 前缀保持不变**（那是后端仓根的模块目录）。
>
> **下方第 1/2/3/4/5/6 条的期望值均已按 2026-10-08 实测结果更新**（标注 🟢/🔴 者为本次修正项）。

```bash
# 1. 后端(api-c)是否已具备 Controller —— 决定前端能否脱 mock
grep -rEc "^\s+@(Get|Post|Put|Delete|Patch)Mapping" manzhan-api-c/src/main/java | grep -v ":0"
#    🟢 2026-10-08 实测：14 Controller / 43 个方法级接口（另有 14 条类级 @RequestMapping 前缀，宽口径 57）
#    ⚠️ 口径：方法级 = 真实接口数；类级前缀勿计入。原「57 含 P0 + P1/P2」不成立 —— C端 P1/P2 实测 0 条实现。

# 2. 免登录白名单是否满足契约 §2.2（决定是否解锁「未登录可浏览」）
sed -n '85,105p' manzhan-api-c/src/main/java/com/manzhan/api/miniapp/config/SecurityConfig.java
#    🟢 2026-10-08 实测：6 条 GET 游客放行已就绪（events/detail/sessions/ticket-types/signup-items/messages）
#    → BE-1 已解除，T05 真机「未登录可浏览」可验收
#    ⚠️ 仍缺：/api/cms/**（T09-04 卡点，api-c 下 0 个 CmsController）

# 3. 领域层四实体是否落地（决定 T06 购物车 / T09 通行证）
find manzhan-domain -name "Cart*.java" -o -name "CartItem*.java" \
  -o -name "Pass.java" -o -name "PassApply.java" | sed 's|.*/||' | sort -u
#    🟢 2026-10-08 实测：期望**有输出**（四实体 + Mapper + Service 已落地）→ BE-2 已解除
#    ⚠️ 反向断言：若此命令**空输出**才说明未落地（原文档为正向 ls，已按实测反转）

# 4. 小程序工程是否已入 git（T01-01 验收）
git ls-files | wc -l          # 🟢 2026-10-08 实测 88（拆仓后无路径前缀；拆仓前 T01 前应为 0、T01 后 > 0）

# 5. 前端架构纪律三连（每批次通用检查；在 /f/ticket/manzhan-miniapp 下执行）
grep -rn "utils/request" pages          # 期望 0 命中（T02 起）
grep -rnE "'/api" pages                 # 期望 0 命中（T02 起）
grep -rn "^\s*&-" --include="*.wxss" .  # 期望 0 命中（WXSS 禁嵌套）
#    ⚠️ 2026-10-08 修正：原三行带 `manzhan-miniapp/` 前缀，拆仓后路径不存在将**恒 0 命中 = 假通过**，
#       故已去掉前缀（详见顶部口径说明）

# 6. 是否存在 PRD §7 之外的页面（防止臆造页面）
ls pages
#    🟢 2026-10-08 期望口径修正：T09 完成后与 PRD §7 的 18 页目录一致；
#       **当前（T04~T09 未开工）为 3 占位 tab + 1 临时演示页，属预期状态，不算告警**
```

---

> **本计划为新增文档，未修改 `manzhan-miniapp/`、`manzhan-api-c/`、`docs/` 下任何既有文件。**
>
> ### 🟢 2026-10-08 批注：本文档现状已过期，尾注订正如下
>
> **原文尾注（2026-10-07）**：「下一步建议：从 **T01** 开工」——**该建议已执行完毕**。
>
> **截至 2026-10-08 的实测状态**：
> - ✅ **T01~T03 已完成**（3 份独立 QA 复验报告在档：`MINIAPP-T01/T02/T03-VERIFICATION.md`）；
> - 🔴 **T04~T09 六批次 100% 未开工**，业务页面完成度 **0 / 18**（PRD §7）；
> - 🟢 **正式 AppID 已回填** `wx2c887a8af0ef0996`（2026-10-08 08:52 写入 `project.config.json`），
>   **⚠️ 该改动尚未 commit**（`git status` 显示 ` M project.config.json`）；
> - 🔴 **唯一真阻塞**：C 端 `/api/cms/**` 未实现（卡 **T09-04**）。
>
> **→ 下一步建议改为：从 **T04** 开工**，但启动前须先补做 `behaviors/summary-tabs.js`
> （T03-04 漏项，约 40 行，T04-04 依赖它渲染 summary 角标）。**
>
> 完整现状看板见 [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md)（**唯一活文档**），
> 盘点依据见 `ARCH-PROGRESS-AUDIT.md`（架构师 2026-10-08）。
