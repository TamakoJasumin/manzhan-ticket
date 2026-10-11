# 漫展票务小程序（manzhan-miniapp）工程结构与接口契约符合性评审

> 评审人：高见远（架构师） ｜ 日期：2026-10-06 ｜ 性质：**只读评审，未修改任何文件**
> 评审对象：`manzhan-miniapp/`（16 个文件）、`manzhan-api-c/`（21 个 java 文件）
> 基线依据：`docs/API-CONTRACT-MINIAPP.md`（v1.0，43 条 P0 接口）、`docs/PRD.md` §1.3 / §5 / §7 / §10.6、`docs/ARCHITECTURE.md`
> 交叉印证：`docs/IMPLEMENTATION-GAP-AUDIT.md`、`docs/KICKOFF-ASSESSMENT.md`（仅用于核对后端实测结论）
> 判定口径：**PASS** = 符合；**WARN** = 不阻断但须整改；**FAIL** = 违反契约/PRD，必须在本批或下一批修正

> ### ⚠ 2026-10-08 时效标注（必读）
>
> **本文为 2026-10-06 的 T01 期评审快照。评审结论的方向性价值成立，但「评审对象」的规模与部分结论已过期。**
> **原文一律保留**，**仅追加本标注**，不删改。
>
> **① 评审对象文件数已变（🔴 已过期）**：`:4` 的「`manzhan-miniapp/`（**16 个文件**）、`manzhan-api-c/`（21 个 java 文件）」为 2026-10-06 实测值。
> 2026-10-08 实测：小程序已拆为独立仓 `D:/Project/ticket/manzhan-miniapp`，共 **88 个跟踪文件 / 7712 行**；
> `manzhan-api-c` 已由 21 个 java 增至 **88 个 java / 14 Controller / 43 个方法级接口**（另有 14 条类级 `@RequestMapping` 路径前缀，宽口径 57）。
> ⚠️ **口径说明**：43 为**方法级**（`^\s+@(Get|Post|Put|Delete|Patch)Mapping`）真实接口数；类级前缀不计入接口数，**勿再引用「57 mapping」作为接口数**。
>
> **② 本文提出的 3 条网络层硬缺口已全部消解（🟢 已解除）**：
>
> | 本文 `:14` 提出的缺口 | 消解方式 | 状态 |
> |---|---|---|
> | 缺契约必填头 `X-Client-Version` | T02-01（`utils/request.js` 统一请求头） | 🟢 **已解除** |
> | 完全没有 `refresh` 静默续期（accessToken 仅 2h，每 2h 必踢一次，违反 PRD SYS-001） | T02-02（单飞队列 + 静默续期） | 🟢 **已解除** |
> | 环境开关手工切、无 `trial/release` 自动感知（release 包会请求 `127.0.0.1` 白屏） | T01-03（`config/env.js` 136 行，自动感知） | 🟢 **已解除** |
>
> **③ 另一条风险亦已消解（🟢）**：「API-C-032 POST 共用路径」的匿名发留言风险，
> 后端已用 `PUBLIC_GET_PATHS` / `PUBLIC_POST_PATHS` **按 HTTP 方法分别声明**规避（`SecurityConfig.java:79-105`）。
>
> **④ 仍未解除的两项（🔴 卡点）**：
> - **C 端 `/api/cms/**` 未实现**（api-c 下 0 个 `CmsController`，管理端有但 C 端无）→ **卡小程序 T09-04**；
> - `behaviors/summary-tabs.js` 漏项（T03-04 要求但从未创建）→ **卡 T04-04**。
>
> **⑤ 一项需运营确认（🟡）**：`project.config.json` 的 `appid` 已于 2026-10-08 08:52 由 `touristappid`
> 回填为 **`wx2c887a8af0ef0996`**（🟢 本文「AppID 占位」相关结论已过期），
> 但 **⚠️ 该改动尚未 commit**，且**是否已绑定微信商户号**未知（卡 T06-06 支付）。
>
> **→ 现状看板见 [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md)（唯一活文档）。**

---

## TL;DR

1. **骨架是对的**：纯微信原生、无构建无框架依赖、`request.js` 已按契约 §2 搭出 `R<T>` 解包 + `401/40001/40014/429/40004` 分支 + 幂等头 + `X-Request-Id` 的雏形，方向正确、可继续叠加。
2. **但网络层有 3 条硬缺口**：缺契约必填头 `X-Client-Version`、**完全没有 `refresh` 静默续期**（accessToken 仅 2h，现网每 2 小时必踢一次，直接违反 PRD SYS-001 验收点）、环境开关手工切且无 `trial/release` 自动感知（release 包忘改 `ENV` 会请求 `127.0.0.1` 线上白屏）。
3. **最大的排期硬约束在后端**：`manzhan-api-c` 实测 **21 个 java 文件 / 0 个 mapping / 无 controller·dto·service 包**，契约 43 条 P0 接口 **100% 未实现**；且 `SecurityConfig.WHITELIST` 只有 3 条，**漏了契约 §2.2 的 8 条游客免登录放行**，即使 Controller 补齐，`GET /api/events` 等浏览接口仍会被 401 拦下——SYS-001「未登录可浏览」无法实现。
4. **路由/目录必须现在重构**：现有 `app.json` 只有 2 页 + tabBar 2 项，而 PRD §7 是 18 页、SYS-003 明确要求 tabBar **三项**（购票/报名/我的）；且当前 `pages/mine/index` 与 PRD 的 `pages/user/index` 命名冲突。缺 `components/`、`services/`、`behaviors/` 三层，18 页规模下必然产生空态/加载态/分页/金额格式的重复实现与文案漂移。
5. **结论**：骨架可留（约 20% 复用：request/config 两个文件再加工），但**必须先做一轮"地基加固批"**（config/env 重构、request 增强、services/components/behaviors 骨架、app.json 三 Tab + 目录重命名），再铺业务页；否则每新增一个页面都在放大技术债。同时**前端 UI 进度被后端 T03 硬卡死**，建议 UI 层先走 mock 模式平行推进。

---

## 1. 契约一致性核对表

> 契约条款出处：`docs/API-CONTRACT-MINIAPP.md` §1 / §2 / §3 / §5 / §7
> 现状出处：`manzhan-miniapp/utils/request.js`、`manzhan-miniapp/utils/config.js`、`pages/*`、`app.js`、`app.json`

### 1.1 网络层（`utils/request.js`）

| # | 契约条款（原文位置） | 现状实现 | 结论 | 说明 / 整改动作 |
|---|---|---|---|---|
| N1 | §2.1 dev BaseURL = `http://127.0.0.1:8080` | `DEV_BASE_URL = 'http://127.0.0.1:8080'` | ✅ PASS | 与后端 `application.yml:32-35`（`port: 8080` / `address: 127.0.0.1`）一致 |
| N2 | §2.1 prod BaseURL = `https://api.manzhan.example.com` | `PROD_BASE_URL = 'https://api.example-manzhan.cn'` | ⚠️ WARN | 域名与契约 **不一致**（契约 §2.1 与 §8.4「前端注意」均写 `api.manzhan.example.com`）。上线时配错域名会全站不可用，须以契约为准统一 |
| N3 | §2.1 路径前缀 `/api`；调用只写契约路径 | `API_PREFIX='/api'`，`url = API_BASE_URL + '/api' + url` | ✅ PASS | 封装正确，页面只需写 `/events` |
| N4 | §2.2 `Authorization: Bearer <accessToken>` | `header.Authorization = 'Bearer ' + token`；`skipAuth` 可跳过 | ✅ PASS | 登录/刷新接口用 `skipAuth: true` 即可 |
| N5 | §2.3 只认 `code`；`code === 0` → resolve(`data`) | `if (code !== 0) reject(...)`，最终 `resolve(body.data)` | ✅ PASS | 完全对齐 |
| N6 | §2.3 失败取 `message` 做用户提示 | `toastError(body.message)` | ✅ PASS | 但 `message` 为空时无兜底，见 N18 |
| N7 | §2.3 `data` 无值时返回 `null`（不省略字段） | `resolve(null)`，页面自行判空 | ⚠️ WARN | 无统一空值兜底；建议 `request` 增加 `defaultValue` 或在 `behaviors/load-status.js` 统一判空 |
| N8 | §2.2/§7.2 accessToken 过期 → `POST /api/auth/refresh` **静默续期**；refresh 失效才引导重新登录 | **完全缺失**：401 直接 `clearTokens()` + 踢首页 | ❌ **FAIL** | **P0 最高优先级**。PRD SYS-001 验收点原文「登录态过期可静默续期」。accessToken TTL = 7200s（`application.yml:50`），现网每 2 小时必被踢。须引入 `services/auth.js` + 单飞刷新队列 + 原请求重试一次 |
| N9 | §3.2 `40001`（JWT 失效）/ `40014`（refresh 失效）→ 引导重新登录 | 识别了这两个码，但落地页为 `wx.switchTab → /pages/index/index` | ❌ **FAIL** | ① 落地页应为 `pages/auth/login`（PRD §7），代码注释与 README 却写 `/pages/login/index`，路径不一致；② 过期后应回到**原页面**并等用户授权后重放，而非回首页 tab；③ `request.js:34` 硬编码 fallback 属临时技术债，须在登录页落地时同步摘除 |
| N10 | §2.6/§3.1 `429` 或 `40004` → 限流提示 | `statusCode===429 \|\| code===40004` → toast「操作过于频繁，请稍后再试」 | ✅ PASS | 分支正确，文案与契约 §3.1 一致 |
| N11 | §2.5 幂等：`X-Idempotency-Key`（下单 24h / 留言 1h / 报名 10min） | `post(url, body, idempotencyKey)` 支持透传 | ✅ PASS | 挂载点正确 |
| N12 | §2.5 幂等键由**客户端生成 UUID** | 无生成工具；且**未提供"同一动作重试复用同一 key"的约定** | ⚠️ WARN | 缺 `utils/idgen.js`。业务风险：用户连点两次「提交订单」若每次现生成 key，会真的创建两个订单；正确做法是打开结算页时生成一次并持有到成功/失败为止 |
| N13 | §2.7 `X-Request-Id` **必填**（客户端 UUID） | 自动透传，但值为 `Date.now().toString(36) + random` 非 UUID | ⚠️ WARN | 功能可用、格式不符。低风险，建议换标准 UUID `utils/idgen.js` |
| N14 | §2.7 `X-Client-Version` **必填**（如 `1.0.0`） | **完全未发送** | ❌ **FAIL** | 契约 §2.7 标「是」，且 API-C-001 请求头清单明确列出。若后端按契约做 Filter/Interceptor 强校验，登录即失败。须从 `wx.getAccountInfoSync().miniProgram.version` 读取并兜底常量 |
| N15 | §2.7 `X-Channel` / `X-Device-Id`（可选） | 未发送 | ✅ PASS | 契约标「否」，非缺陷；后续做风控时可补 `MINIAPP` / 设备指纹 |
| N16 | §2.7 响应头 `X-Trace-Id` | 只读 `body.traceId`，未读 `res.header['X-Trace-Id']` | ⚠️ WARN | 业务异常时 body 可能不可解析，traceId 丢失会影响客服排障。建议 header 优先、body 兜底 |
| N17 | §2.1 Content-Type = `application/json;charset=UTF-8` | `'content-type': 'application/json'` | ⚠️ WARN | 后端 `server.servlet.encoding.force: true`，实际无影响，但字面不符，统一即可 |
| N18 | §3 错误码→文案 | `toastError(body.message)`；`message` 为空时落到默认文案 | ⚠️ WARN | 建议建 `constants/codes.js` 做「业务码 → 兜底文案」映射，避免后端漏给 message 时用户看到「undefined」 |
| N19 | §7.4 `40110`（未完成实名即下单/支付/退票/转让/通行证申请）→ **引导实名** | 与其余非 0 码一样走普通 toast | ❌ **FAIL** | 契约 §7.4 实名门槛矩阵涉及 **6 类操作**，必须走「跳转实名页」而非 toast。现状用户看到提示后无处可去，流程断掉 |
| N20 | §7.5 越权返回 `403` + `40003`/`40216`/`40607`/`40714` | 无专门分支，落到「非 2xx → 请求失败」 | ⚠️ WARN | 影响较小（toast 文案会取不到 body.message，落到通用文案）。建议增加 403 分支并优先用 `body.message` |
| N21 | 请求超时 | 未设置 `timeout`（wx.request 默认 60000ms） | ⚠️ WARN | 弱网下 60s 无反馈 ≈ 卡死体验。建议 `timeout: 15000` + 页面级 loading |
| N22 | 并发 401 处理 | 无节流/队列，多请求同时 401 会多次 toast + 多次 `switchTab` | ⚠️ WARN | 见 N8 的刷新队列，一并解决 |
| N23 | §8.3 敏感数据：C 端**只返回 `*_mask`** | 前端无脱敏处理工具（后端已保证） | ✅ PASS | 后端侧已兜底，前端只需原样渲染 mask 字段，切勿自行拼接/缓存明文 |

### 1.2 环境配置（`utils/config.js`）

| # | 契约/PRD 条款 | 现状 | 结论 | 说明 / 整改动作 |
|---|---|---|---|---|
| E1 | §2.1 dev/prod 双地址 | `ENV='dev'` 手工切换的单一常量 | ⚠️ WARN | 机制可用但**靠人记**：无 CI 注入、无构建期常量（原生小程序固有），只能在 `config.js` 里集中——现状已集中，这点是对的 |
| E2 | 微信三档环境 `develop / trial / release`（`app.js:26-29` 已读取 `envVersion`） | 读取了 `envVersion` 但**只写进 globalData，未用于选择 base URL** | ❌ **FAIL** | **高危**：打正式发布包时若忘记把 `ENV` 改成 `'prod'`，线上所有请求打向 `http://127.0.0.1:8080`，且在真机（非开发者工具）上失败无任何提示 → 白屏。整改：`config/env.js` 按 `wx.getAccountInfoSync().miniProgram.envVersion` 自动选 base URL，**仅 develop 允许 127.0.0.1**，trial/release 强制 HTTPS 域名 |
| E3 | §2.1 prod 强制 HTTPS + 微信合法域名 | `PROD_BASE_URL` 已是 HTTPS；README §环境切换已写明「须在微信公众平台配置 request 合法域名」 | ✅ PASS | 文档说明到位。**但 §8.4 说的"在 `app.json` 配置合法域名"是契约笔误**——合法域名在微信公众平台后台配置，`app.json` 无此项；README 的写法才是正确的 |
| E4 | storage key 命名 | `accessToken` / `refreshToken` 集中在 `STORAGE_KEYS` | ✅ PASS | 契约未规定具体 key 名，属实现自由；集中定义便于后续加前缀隔离 |
| E5 | §2.2 accessToken 2h / refreshToken 30 天 | `STORAGE_KEYS.REFRESH_TOKEN` 已定义，但**全工程无任何读写处**（仅 `setTokens` 写入） | ❌ **FAIL** | 存了却不用 = 静默续期没做（同 N8）。`services/auth.js` 必须消费它 |
| E6 | 健康检查 §2.1 仅本机可达 | `index.js` 的「连通性测试」按钮直连 `/actuator/health` | ⚠️ WARN | 该路径不在 `/api` 下，生产 Nginx 只分流 `location /api/`（`ARCHITECTURE.md:126`），生产必失败；且绕过 request.js 自成一套。建议标注 dev-only 并 `if (ENV !== 'dev') 隐藏`，或后端补 `/api/ping`（需增补契约） |

### 1.3 全局约定落地点

| # | 契约条款 | 现状 | 结论 | 整改动作 |
|---|---|---|---|---|
| G1 | §2.1 金额一律**整数分**，前端 `/100` 保留 2 位 | 无 `fen2yuan()` 工具 | ⚠️ WARN | 新增 `utils/format.js`；所有 `*Amount` 字段渲染必须过此函数，18 页 × 多处金额，靠自觉必出 bug |
| G2 | §2.1 时间 GMT+8 `yyyy-MM-dd HH:mm:ss` | 无时间格式化工具 | ⚠️ WARN | 同上；倒计时（订单 `expire_time`）、场次日期均需 |
| G3 | §2.1 Long（雪花 ID）后端序列化为字符串，前端按 string 处理 | 后端 `JacksonConfig.java:68-71` 已注册 `ToStringSerializer` ✅；前端暂无 ID 处理 | ✅ PASS | 需在《共用知识》中固化纪律：**禁止 `Number(id)`、`id + 1`、`===` 数字比较** |
| G4 | §2.4 分页 `{list, total, pageNum, pageSize, hasNext}`，默认 `pageNum=1/pageSize=20`，最大 100 | 无分页组件/behavior | ⚠️ WARN | PRD §5 至少 5 个列表页（活动/订单/票券/报名/通行证/留言）都需要；必须抽 `behaviors/paging.js` + `components/list-footer` |
| G5 | §3 业务码分类分支 | 仅有 `ApiError`（含 code/message/traceId） | ✅ PASS | 设计良好，页面可按 `err.code` 分支（如注释提到的 `40303` 部分库存失败） |

---

## 2. 技术约束合规表（微信原生）

| # | 约束（出处） | 现状核验 | 结论 |
|---|---|---|---|
| T1 | 前端选型：**微信原生** WXML/WXSS/JS，无 Taro/uni-app（PRD §1.2、Q11） | 无任何构建配置、无 npm 框架；`project.config.json` `nodeModules:false` | ✅ PASS |
| T2 | 无构建 ⇒ 无 npm 依赖可用（无 moment/dayjs/lodash/uuid） | 16 个文件纯原生；无可疑依赖 | ✅ PASS（但意味着日期/金额/UUID **必须自写**，见 W9） |
| T3 | **WXSS 不支持 SCSS 嵌套** | `pages/index/index.wxss:1` 注释已明确"全部扁平书写"，实测无嵌套选择器 | ✅ PASS（注释意识很好） |
| T4 | tabBar **至少 2 项**（至多 5 项） | 现状 2 项（首页/我的） | ⚠️ WARN（数量合法，但**低于 PRD 要求**，见 R5） |
| T5 | tabBar 页必须 `wx.switchTab`，非 tabBar 页用 `navigateTo/redirectTo` | `request.js:76` 用 `switchTab` 跳 `/pages/index/index`（tabBar 页）✅；README 底部已写明纪律 ✅；当前无其它跳转代码 | ✅ PASS（机制合规，语义见 N9） |
| T6 | **tabBar 页面不能通过 navigateTo 传 query 参数** | 暂未涉及 | ✅ PASS（须写入共用知识：活动详情 → tabBar 页不可带参，需走 storage/globalData 中转） |
| T7 | 主包 ≤ 2MB | 现状 16 个文件 < 10KB，无图片资源 | ✅ PASS（**但趋势高危**：18 页 + 空态插画若放 PNG 会迅速逼近，建议插图用 SVG/base64 或 CDN，CDN 需配置 downloadFile 合法域名） |
| T8 | 生产必须 HTTPS + 微信后台 request 合法域名；本地可 `urlCheck:false` | `project.config.json:8` `urlCheck:false` ✅；README §步骤 3 写明本地需勾选"不校验合法域名" ✅ | ✅ PASS |
| T9 | `checkSiteMap` + `sitemap.json` | `checkSiteMap:true`，`sitemap.json` rules=`allow *` | ✅ PASS |
| T10 | `ignoreUploadUnusedFiles` 减小上传包体 | `true` | ✅ PASS |
| T11 | 基础库低版本降级（app.js 自注：低于 2.10.0 不保证 `Promise.finally`） | `app.js:23-24` 仅 `console.log(SDKVersion)`，**无降级处理、无最小版本提示** | ⚠️ WARN（request.js 未用 `finally`，实际不炸；建议加低于 2.10.0 的友好提示） |
| T12 | 头像昵称获取能力变更（2022 起 `wx.getUserProfile` 受限，须用 `<button open-type="chooseAvatar">` + `<input type="nickname">`） | 未涉及（SYS-002 尚未实现） | ⚠️ WARN（**提前预警**：API-C-004 更新昵称/头像必须走新能力，不能 `wx.getUserProfile`，否则审核不过。建议预留 `components/avatar-nickname`） |
| T13 | AppID 占位 `touristappid` | `project.config.json:6` | ⚠️ WARN（`wx.login` / `wx.requestPayment` / 订阅消息在测试号下均不可用，须运营提供正式 AppID 并绑定商户号） |
| T14 | 支付：`wx.requestPayment` + 商户号绑定 AppID | 未涉及 | ⚠️ WARN（TIC-010 前置，非代码问题） |
| T15 | 订阅消息 SIG-003/SIG-007：`wx.requestSubscribeMessage` + 模板 ID（API-C-119 P2 下发） | 未涉及 | ⚠️ WARN（同上） |

---

## 3. 页面与路由架构

### 3.1 现状 vs PRD §7 差距

> **判定口径（与 `MINIAPP-FRONTEND-AUDIT.md` 对齐后的修订说明）**
> 本表「完成度」**严格依据「文件是否存在 + 内容是否承载 PRD 关键元素」**，**优先级不参与判定**——仅作分组。
> （v1.0 曾把 P1 页面判为 ⚠️ WARN，那是"阻塞严重度"而非"完成度"，与 `software-qa-engineer` 的完成度量化表混用会产生歧义，现统一为 ❌ 未实现；严重度改由「说明 / 修复批次」列承载。）
>
> ⚠️ **两条不同文档的「优先级」不可互相套用**：PRD §7 的是**页面**优先级，契约 §4 的是**接口**优先级。
> 例：购物车 —— 契约 `API-C-009`~`API-C-012` 四条全标 **P0**（能力必须交付），而 PRD §7 `pages/cart/index` 标 **P1**（独立结算页可后置）。二者是「能力」与「页面」之别，不构成冲突。
> 因此：**判断一个页面是否完成，只看文件与关键元素；判断它多紧急，看它挂在哪条 P0 需求上。**

| PRD §7 页面路径 | 页面名 | 页面优先级 | 现状 | 完成度 | 说明 / 修复批次 |
|---|---|:--:|---|---|---|
| `pages/index/index` | 购票首页（Tab1 购票） | P0 | 文件已建，仅占位 + 连通性自测 | ⚠️ 占位 | 未承载 PRD §10.1 关键元素（Banner / 快捷四宫格 / 活动卡片列表）；归 **T-E 浏览域** |
| `pages/signup/index` | 报名首页（**Tab2 报名**） | P0 | 未建 | ❌ 未实现 | SYS-003 P0 三 Tab 缺其一；归 **T-D 路由** + **T-E** |
| `pages/signup/records` | 报名记录 | P0 | 未建 | ❌ 未实现 | T-E 报名域 |
| `pages/event/detail` | 活动详情（三 Tab） | P0 | 未建 | ❌ 未实现 | T-E 浏览域；富文本须用 `<rich-text>` 渲染 |
| `pages/event/message` | 留言板 | P1 | 未建 | ❌ 未实现 | 契约 §4 标 **P1★ 随 MVP 一并交付**；T-E |
| `pages/cart/index` | 购物车 | P1 | 未建 | ❌ 未实现 | 🚨 **双重阻塞**：① 契约/领域缺 `Cart`/`CartItem` 实体（T02 未开工）；② 依赖 API-C-009~012（接口优先级 P0） |
| `pages/pay/result` | 支付结果 | P0 | 未建 | ❌ 未实现 | T-E 交易域；依赖 `wx.requestPayment` + 商户号绑定 AppID |
| `pages/ticket/list` | 票券列表 | P0 | 未建 | ❌ 未实现 | T-E 资产域；票券六态 Tab（ME-002/004） |
| `pages/ticket/detail` | 票券详情 | P0 | 未建 | ❌ 未实现 | T-E；二维码方案见契约 §8.2 |
| `pages/order/list` | 订单列表 | P0 | 未建 | ❌ 未实现 | T-E 资产域；订单五态 Tab（ME-003/006） |
| `pages/order/detail` | 订单详情 | P0 | 未建 | ❌ 未实现 | T-E |
| `pages/realname/index` | 实名管理 | P0 | 未建 | ❌ 未实现 | T-E；**必须排在交易域之前**（契约 §7.4 六类操作以已实名为前置） |
| `pages/pass/list` | 我的通行证 | P1 | 未建 | ❌ 未实现 | P1★ 随 MVP；建议补 `pages/pass/detail`（见 U2） |
| `pages/coupon/list` | 优惠券 | P1 | 未建 | ❌ 未实现 | 🚨 **契约仅在 §6 清单列出、未展开字段**，前端无从开发，须先拍板 U3 |
| `pages/redeem/index` | 兑换码 | P1 | 未建 | ❌ 未实现 | 同上（U3）；且 `API-C-107` 的幂等键方式契约未定义 |
| `pages/transfer/index` | 领取转让 | P1 | 未建 | ❌ 未实现 | P1★ 随 MVP；发起/领取均需实名前置（契约 §7.4） |
| `pages/user/index` | 我的（**Tab3 我的**） | P0 | 文件已建但路径为 `pages/mine/index` | ⚠️ 占位 | **路径不符 PRD**（另 tabBar text 为「我的」但 page 名 mine）；占位未承载 ME-001 关键元素；归 **T-D 重命名** + **T-E** |
| `pages/auth/login` | 登录授权 | P0 | 未建 | ❌ 未实现 | `request.js:31` 注释写 `/pages/login/index`，路径须与 PRD 统一 |

**量化**（与 `MINIAPP-FRONTEND-AUDIT.md` 口径一致）

| 口径 | 计算 | 页面完成率 |
|---|---|---|
| 宽松（仅看文件是否存在） | 2 / 18 | **11.1%** |
| 严格（路径亦须符合 PRD，`pages/mine` 不计） | 1 / 18 | **5.6%** |
| 承载 PRD 关键元素（两个占位页均不计） | 0 / 18 | **0%** |

> 另：tabBar 应为 **3 项**（购票/报名/我的），现状 **2 项**，缺「报名」。
> **资源盘点**（供包体与静态资源规划参考）：16 个文件 = `5 json` + `5 js` + `3 wxss` + `2 wxml` + `1 md`，**图片/资源类文件 = 0**。
> 即 18 页铺开时空态插画资源需从零引入，务必优先 SVG / base64 / CDN，避免 PNG 直塞主包（见 §2 T7）。

### 3.2 评审结论

1. **`pages/mine/index` → `pages/user/index` 必须现在重命名**。现在只有 1 个页面受影响、改 3 处（`app.json` pages + tabBar、`wxml` 无引用）；等 18 页铺开后每个页面都会写死跳转路径，改名成本呈平方级上升。
2. **必须补 `signup/index` 并把 tabBar 提到 3 项**。这是 PRD SYS-003 P0 与契约 §1.1 硬约束 #10 的双重要求（契约原文："C 端底部导航 3 项：购票 / 报名 / 我的"）。
3. **必须引入 `services/` 接口层**。契约 43 条接口 + P1/P2 清单 20 条 = 63 个 URL，若按 README 现在的用法（页面直接 `require('../../utils/request')` 写 URL 字符串），18 页 × 平均 4 个请求 = 约 70 处字符串字面量，改契约时无法定位、无法 diff、易拼错。约定：**`services/` 是唯一允许出现 URL 字面量的目录**。
4. **必须引入 `components/` 公共组件**。PRD §10.6 对空态/加载态有明确视觉规范，且 §10.4 规定了 4 处空态文案（票券「票券空空捏」/ 通行证「证件空空捏」/ 订单「暂无订单」/ 报名「暂无报名记录」）。无公共组件 ⇒ 至少 6 个列表页各写一遍，文案与样式必然漂移。
5. **必须引入 `behaviors/`**（微信原生唯一的逻辑复用机制，等价 mixin）。分页、登录拦截、状态 Tab 列表这三件事在 18 页中高度重复。
6. **暂时不需要分包**。18 页全部主包，包体远低于 2MB；过早分包徒增 `subpackages` 配置与跨包跳转约束。待后续出现「商城 / 直播 / 社区」等独立模块时再评估。

### 3.3 建议目录结构

```
manzhan-miniapp/
├─ app.js                       仅做：环境解析 + 全局登录态 + 事件总线挂载（不再塞业务逻辑）
├─ app.json                     pages(18) / tabBar(3) / window / "lazyCodeLoading":"requiredComponents"
├─ app.wxss                     全局样式 + CSS 变量（主色 #ff5a5f、文字灰阶、圆角、间距）
├─ project.config.json          appid 替换为正式 AppID；保留 urlCheck:false + ignoreUploadUnusedFiles:true
├─ sitemap.json
├─ config/
│  └─ env.js                    ★ 按 wx.getAccountInfoSync().miniProgram.envVersion 自动选 base URL
│                                  develop→127.0.0.1:8080；trial/release→HTTPS（禁止回落 127.0.0.1）
├─ utils/
│  ├─ request.js                ★ 增强：+X-Client-Version / timeout / 401 单飞刷新队列 /
│  │                                 X-Trace-Id(header 优先) / allowAnonymous / 403 分支
│  ├─ api-error.js              ApiError + 语义判定（isExpired / isRealnameRequired / isRateLimited）
│  ├─ format.js                 ★ fen2yuan / dateTime / date / countdown / mask 原样渲染辅助
│  ├─ idgen.js                  ★ uuid()：requestId 与 idempotencyKey 的唯一来源（含 key 复用约定）
│  ├─ emitter.js                极简事件总线（发布 auth:expired / auth:need-realname）
│  └─ ui.js                     toast / loading / modal 统一出口（含 loading 计数去重）
├─ constants/
│  ├─ codes.js                  业务码常量 + 兜底文案映射（解决 N18）
│  └─ enums.js                  票券6态/订单5态/报名5态/通行证4态 ↔ 中文文案 ↔ Tab 列表
├─ services/                    ★★ 唯一允许出现 URL 字面量的地方；页面禁止直接 require request.js
│  ├─ auth.js                   wxLogin / refresh / logout / getSession
│  ├─ user.js  event.js  cart.js  order.js  pay.js  ticket.js
│  ├─ signup.js  realname.js  message.js  refund.js  pass.js
│  └─ transfer.js  file.js  cms.js
├─ behaviors/                   ★★ 微信原生逻辑复用（等价 mixin）
│  ├─ paging.js                 分页：pageNum/hasNext/list + onReachBottom + onPullDownRefresh + 重试
│  ├─ need-login.js             ★ 登录拦截 + 实名门槛（PRD SYS-001 / 契约 §7.4）
│  ├─ summary-tabs.js           状态 Tab 列表页（订单五态/票券六态/报名五态/通行证四态）
│  └─ load-status.js            首屏骨架屏 / 空态 / 错误态+重试（PRD SYS-004）
├─ components/                  ★★ 公共组件
│  ├─ empty-state/              空态：插画 + 主文案 + 副文案 + 引导按钮（PRD §10.6）
│  ├─ list-footer/              加载中 / 没有更多 / 加载失败点击重试
│  ├─ skeleton/                 骨架屏（卡片列表通用）
│  ├─ status-tabs/              横向状态 Tab（选中蓝字加粗 + 下划线，PRD §10.4）
│  ├─ price/                    金额统一渲染（分 → ¥xx.xx）
│  ├─ countdown/                支付倒计时（订单 expire_time）
│  ├─ event-card/               活动卡片（首页/报名首页复用）
│  ├─ ticket-type-tag/          票种横滑标签（TIC-006）
│  ├─ cart-item/  order-card/  ticket-card/  realname-item/
│  └─ auth-sheet/               登录授权半屏弹层（登录不需要打断浏览链路，PRD SYS-001「未登录可浏览」）
└─ pages/                       ★ 严格对齐 PRD §7 的 18 页
   ├─ index/index               购票首页（Tab1）
   ├─ signup/index              报名首页（Tab2）
   ├─ signup/records            报名记录
   ├─ event/detail              活动详情（三 Tab）
   ├─ event/message             留言板
   ├─ cart/index                购物车
   ├─ pay/result                支付结果
   ├─ ticket/list  ticket/detail
   ├─ order/list   order/detail
   ├─ realname/index
   ├─ pass/list
   ├─ coupon/list
   ├─ redeem/index
   ├─ transfer/index
   ├─ user/index                我的（Tab3，由 mine 重命名而来）
   └─ auth/login                登录授权
```

### 3.4 登录态与登录拦截设计（PRD SYS-001）

**现状问题**：`globalData.hasToken = !!wx.getStorageSync('accessToken')` 只是"有没有 token"的粗判，18 页规模下会演变为每个页面 `onShow` 里各写一遍 `setData({hasToken})`（`pages/mine/index.js:10-13` 已这么做）× 18 次，且**粗判为真不代表有效**（JWT 可能已过期/会话已被挤下线），页面据此渲染"我的票券"会先把 UI 画出来再被 401 打断，出现闪烁。

**建议结构**（三层）：

```
第 1 层 · 网络层（被动兜底）—— utils/request.js
  401 / 40001  →  services/auth.js.refresh()  [单飞队列，并发只发一次]
                   ├ 成功 → 写回 token → 重放原请求（页面完全无感 = 静默续期）
                   └ 失败(40014) → clearTokens() → emitter.emit('auth:expired')
  40110 / 429  →  emitter.emit('auth:need-realname') / 'rate:limited'

第 2 层 · 全局出口（单次处理）—— app.js 监听事件总线
  auth:expired        → 记录 currentPage 全路径到 globalData.redirectUrl
                      → setData 让当前页弹出 components/auth-sheet（半屏，不跳页，保住浏览上下文）
  auth:need-realname  → wx.navigateTo('/pages/realname/index?from=<动作>')
  登录/实名成功        → 读 redirectUrl，navigateBack 或 reLaunch 回原页并重放业务动作

第 3 层 · 页面声明（主动拦截）—— behaviors/need-login.js
  Page({ behaviors: [needLogin], data:{ requireAuth:true, requireRealname:false } })
  ├ requireAuth=false 的浏览页（index/signup/index/event/detail/event/message）→ 不拦截，符合"未登录可浏览"
  └ 交易类动作（加购/结算/支付/订单/票券/实名/转让/通行证申请/发布留言）
     → methods.requireLogin({ realname: true }) 包裹，内部自动续期 + 拦截 + 回跳
```

**关键点**：微信原生**没有路由守卫**，所以不能像 Vue-Router 那样全局 beforeEach；必须用「behavior 声明 + 事件总线兜底」双保险，两者缺一都会漏。

---

## 4. 前端页面 → 后端端点依赖映射表（含后端实现状态）

> **后端实现状态判定依据（实测，非推测）**
> - `find manzhan-api-c -name "*.java" | wc -l` → **21**
> - `manzhan-api-c/src/main/java` 下包目录只有 `config` / `error` / `integration/wx` / `security`
> - `grep -rEc "@(Get|Post|Put|Delete|Request)Mapping" manzhan-api-c/src/main/java` → **全部文件计数 0**
> - 结论：**无 controller / dto / service 包，mapping 数 = 0**，契约 43 条 P0 接口 **100% 未实现**（与 `IMPLEMENTATION-GAP-AUDIT.md §2` 复核一致）

### 4.1 P0 页面（必须先具备可联调后端）

| 前端页面 | 依赖端点（契约 §4 编号） | 后端实现 | 备注 |
|---|---|:--:|---|
| `auth/login` | API-C-001 `POST /api/auth/wx-login`；API-C-002 `POST /api/auth/refresh` | ❌ **未实现** | `application.yml:56` `provider: stub`，登录走 `WxAuthProviderStub`；需真实 AppID + code2session |
| `index/index`（Tab1 购票） | API-C-005 `GET /api/events`；API-C-003 `GET /api/user/profile`（可选首屏）<br>〔P1〕API-C-101 `GET /api/banners` | ❌ **未实现** | `/events` 属游客可见（契约 §2.2），但 **`SecurityConfig.java:50-54` WHITELIST 未放行** → 补 Controller 后游客仍会 401 |
| `signup/index`（Tab2 报名） | API-C-005 `GET /api/events`（signupable 过滤）；API-C-025 `GET /api/signup-records`；API-C-026 `GET /api/signup-records/summary`<br>〔P1〕API-C-105 `PUT /api/user/signup-remind` | ❌ **未实现** | 契约 §4 未明确 `/events` 的报名态过滤参数，联调前需确认（见 §5 待澄清） |
| `signup/records` | API-C-025 / API-C-026 / API-C-027 `GET /api/signup-records/{id}`<br>〔P1〕API-C-103 `PUT /api/signup-records/{id}`（退回重提） | ❌ **未实现** | — |
| `event/detail` | API-C-006 `GET /api/events/{id}`；API-C-007 `/sessions`；API-C-008 `/ticket-types`；API-C-023 `/signup-items`；API-C-009 `POST /api/cart/items`（加购）<br>〔P1〕API-C-102 `GET /api/events/{id}/announcement` | ❌ **未实现** | 007/008/023 均属游客可见，**同样被 WHITELIST 遗漏**；006 富文本需 `<rich-text>` 渲染 |
| `pay/result` | API-C-018 `POST /api/orders/{id}/pay` → `wx.requestPayment`<br>〔P1〕API-C-113 `GET /api/orders/{id}/pay-status`（回调丢失兜底轮询） | ❌ **未实现** | `WxPayProviderStub`；且需 AppID 绑定微信支付商户号 |
| `ticket/list`（Tab 来源） | API-C-020 `GET /api/tickets`；API-C-021 `GET /api/tickets/summary` | ❌ **未实现** | 票券 6 态 Tab（ME-002/004） |
| `ticket/detail` | API-C-022 `GET /api/tickets/{id}`（含核销二维码 `qr_token`） | ❌ **未实现** | 二维码生成方案见契约 §8.2 |
| `order/list` | API-C-014 `GET /api/orders`；API-C-015 `GET /api/orders/summary` | ❌ **未实现** | 订单 5 态 Tab（ME-003/006） |
| `order/detail` | API-C-016 `GET /api/orders/{id}`；API-C-017 `POST /api/orders/{id}/cancel`；API-C-018 pay<br>〔P1★〕API-C-033 `POST /api/orders/{id}/refund` | ❌ **未实现** | API-C-019 `POST /api/pay/notify` 属服务端回调，前端不调（**已在 WHITELIST 中** ✅） |
| `realname/index` | API-C-028 `GET /api/realname`；API-C-029 `POST /api/realname`；API-C-030 `DELETE /api/realname/{id}` | ❌ **未实现** | 契约 §8.3：列表只返回 `*_mask`，明文仅在请求体传输 |
| `user/index`（Tab3 我的） | API-C-003 / API-C-004 `PUT /api/user/profile`；API-C-021 tickets/summary；API-C-015 orders/summary；API-C-026 signup summary<br>〔P1〕API-C-114 `GET /api/cms/config`、API-C-115 `GET /api/cms/agreement` | ❌ **未实现** | `cms/**` 亦在契约 §2.2 白名单，**同样被 WHITELIST 遗漏** |

### 4.2 P1★ / P1 页面（契约注明"随 MVP 一并交付"）

| 前端页面 | 依赖端点 | 后端实现 | 备注 |
|---|---|:--:|---|
| `event/message` 留言板 | API-C-031 `GET /api/events/{id}/messages`；API-C-032 `POST /api/events/{id}/messages`（需 `X-Idempotency-Key`，TTL 1h）<br>〔P1〕API-C-108 举报、API-C-109 我的留言 | ❌ **未实现** | 031 游客可见，**被 WHITELIST 遗漏**；032 需敏感词拦截（REJECT 策略，契约 §9 Q10） |
| `pass/list` 通行证 | API-C-036/037/038/039<br>〔P1〕API-C-110 `POST /api/pass-applies/{id}/resubmit` | ❌ **未实现** | 七类通行证；038/101 之外的明细页契约未单列页面，建议复用 `/pages/pass/detail` 或嵌入弹层 |
| `transfer/index` 转让 | API-C-040 `POST /api/transfers`；API-C-041 `GET /api/transfers/{id}`；API-C-042 `POST /api/transfers/{id}/claim`<br>〔P1〕API-C-111 取消转让、API-C-112 我的转让 | ❌ **未实现** | 040/042 需实名（契约 §7.4）；一票一转让（`max_times=1`，24h 过期） |
| `cart/index` 购物车 | API-C-010 `GET /api/cart`；API-C-011 `PUT /api/cart/items/{id}`；API-C-012 `DELETE /api/cart/items/{id}`；API-C-013 `POST /api/orders` | ❌ **未实现** | 🚨 **额外阻塞**：`manzhan-domain` 缺 `Cart`/`CartItem` 实体与 Mapper（`KICKOFF-ASSESSMENT.md:86` 复核仍成立），T02 未开工 |
| `coupon/list` 优惠券 | 〔P1〕API-C-106 `GET /api/coupons` | ❌ **未实现** | ⚠️ **契约仅在 §6 清单列出、未展开字段**，前端无法据此开发，需先补字段契约 |
| `redeem/index` 兑换码 | 〔P1〕API-C-107 `POST /api/redeem` | ❌ **未实现** | ⚠️ 同上（仅清单级）；且"兑换幂等"的幂等键方式契约未定义 |

### 4.3 汇总与排期硬约束

| 口径 | 数量 |
|---|---:|
| 前端目标页面（PRD §7） | **18** |
| 依赖的 P0 契约接口 | **43**（另有 P1/P2 清单 20 条） |
| 后端已实现 | **0** |
| 后端 Controller / mapping | **0** |
| **可直接联调的页面** | **0**（连 `/api/auth/wx-login` 都是桩） |
| 需在后端补齐 Controller **同时**修改的现存配置 | **`SecurityConfig.java:50-54` WHITELIST**（缺 8 条免登录放行） |

**必须在后端同步修正的白名单**（契约 §2.2 vs `SecurityConfig.java:50-54` 实测对比）：

| 契约要求 permitAll | 是否在 `SecurityConfig.WHITELIST` |
|---|:--:|
| `POST /api/auth/wx-login` | ✅ 已有 |
| `POST /api/auth/refresh` | ✅ 已有 |
| `POST /api/pay/notify` | ✅ 已有 |
| `GET /api/events` | ❌ **缺** |
| `GET /api/events/{id}` | ❌ **缺** |
| `GET /api/events/{id}/sessions` | ❌ **缺** |
| `GET /api/events/{id}/ticket-types` | ❌ **缺** |
| `GET /api/events/{id}/signup-items` | ❌ **缺** |
| `GET /api/events/{id}/messages` | ❌ **缺** |
| `GET /api/banners` | ❌ **缺** |
| `GET /api/cms/**` | ❌ **缺** |

> 这是本次评审**最需要被排期吸收的一条**：不改这 8 条，PRD SYS-001「未登录可浏览」在任何实现下都不成立，而修复成本只有 8 行代码——属于典型的"低成本高阻断"。

---

## 5. 风险清单（按优先级）

### P0（必须在下一批工程开始前落地）

| ID | 风险 | 影响 | 整改建议 |
|---|---|---|---|
| **R1** 🔴 **后端零实现 + 安全白名单漏 8 条放行** | 43 条 P0 接口 100% 未实现；且即便 Controller 补齐，`GET /api/events` 等浏览接口仍被 `anyRequest().authenticated()` 拦 401 | ① 后端 T03 与本批次同步排：Controller 与 `SecurityConfig.WHITELIST` 必须**同批修改**；<br>② 前端 UI 期改用 **mock adapter**：`services/*.js` 内部 `if (env.useMock) return mock(index)`，后端就绪后只切开关，页面代码零改动。<br>③ 每日同步一次后端 mapping 计数（`grep -rEc "@.*Mapping" manzhan-api-c/src/main/java`）作为联调放行卡尺 |
| **R2** 🔴 **无静默续期，2h 必掉线** | `request.js:146-149` 401 直接清态踢首页；accessToken TTL 7200s。违反 PRD SYS-001 验收点 | 建 `services/auth.js`：`refresh()`（单飞队列 + 失败后广播 `auth:expired`）+ `request.js` 401 分支先刷新再重放一次；`STORAGE_KEYS.REFRESH_TOKEN` 必须开始消费 |
| **R3** 🔴 **缺契约必填头 `X-Client-Version`** | 契约 §2.7 标"是"、API-C-001 请求头清单明确列出；后端一旦强校验，登录即失败 | `request.js` header 增加 `X-Client-Version: wx.getAccountInfoSync().miniProgram.version \|\| 'dev'`，连同 N13/N14 一并补 `X-Request-Id` UUID 化 |
| **R4** 🔴 **环境开关手工切 + 无 trial/release 感知** | `ENV='dev'` 常量；`app.js` 读了 `envVersion` 却没用它选 base URL。release 包忘改 ⇒ 线上请求 `127.0.0.1` 全站白屏，且真机无报错线索 | `config/env.js`：按 `wx.getAccountInfoSync().miniProgram.envVersion` 自动选；`develop` 允许 127.0.0.1，`trial/release` 强制 HTTPS；删除手工 `ENV` 开关或降级为"仅 develop 可覆盖" |

### P1（叠加业务代码前必须成型）

| ID | 风险 | 影响 | 整改建议 |
|---|---|---|---|
| **R5** 🟠 **登录拦截缺统一机制** | 18 页各自写 `onShow` 判 `hasToken`（`pages/mine/index.js:10-13` 已是雏形）→ 重复 18 份 + "粗判为真但已过期"导致 UI 闪烁 | 按 §3.4 三层方案落地：`request.js` 兜底 + `app.js` 事件总线 + `behaviors/need-login.js` 声明式；`components/auth-sheet` 半屏授权，不打断浏览 |
| **R6** 🟠 **40110 需实名被当普通 toast** | 契约 §7.4 有 6 类操作需实名（创建订单/支付/取消订单/退票/转让/通行证申请），现状 toast 后用户无处可去 | `constants/codes.js` + `request.js` 分流：`40110` → `emitter.emit('auth:need-realname')` → 跳 `/pages/realname/index?from=xxx`，完成后回跳重放 |
| **R7** 🟠 **缺 `services/` 层** | 63 个 URL 字面量散落在 18 页，契约变更无法定位；幂等键/参数拼装易漏 | 页面**禁止** `require('utils/request')`；URL 只出现在 `services/`。这是唯一能低成本对齐契约的抓手 |
| **R8** 🟠 **缺 `components/` + `behaviors/`** | PRD SYS-004（P0）空态/加载态/骨架屏无公共实现，至少 6 个列表页重复；§10.4/§10.6 文案规范必然漂移 | 先落地"最小四件套"：`empty-state` + `list-footer` + `skeleton` + `status-tabs`，配 `behaviors/paging.js` + `behaviors/load-status.js`，再铺列表页 |
| **R9** 🟠 **缺金额/时间统一格式化** | 契约要求金额"分"前端 `/100` 保留 2 位；无统一出口 ⇒ 必然出现 `¥11200` / `¥112` / `¥11200.0` 三种形态 | `utils/format.js`：`fen2yuan()` / `dateTime()` / `date()` / `countdown()`；`components/price` 统一渲染 `*Amount` 字段 |
| **R10** 🟠 **幂等键无生成/复用约定** | 连点提交可能真的创建两个订单；`X-Idempotency-Key` 契约要求客户端 UUID | `utils/idgen.js uuid()`；约定："每个业务动作在其生命周期内持有同一个 key，成功或被明确拒绝后才允许更换" |
| **R11** 🟠 **tabBar 少一项 + 和 PRD 路径不一致** | 违反 PRD SYS-003 P0（三 Tab）与契约 §1.1 硬约束 #10；`pages/mine` ≠ `pages/user` | 本批即做：`pages/mine/index` → `pages/user/index`；新增 `pages/signup/index`；tabBar 补齐三项。**现在只有 1 个页面受影响，是重命名的成本最低窗口**，越晚改成本越高。|

### P2（可后置，但需排期）

| ID | 风险 | 整改建议 |
|---|---|---|
| **R12** 🟡 `/actuator/health` 连通性按钮生产必失败（非 `/api` 路径，Nginx 不分流）且绕过 request.js | 标注 `dev-only`（`ENV!=='dev'` 隐藏该按钮），或后端补 `/api/ping` 并增补契约 |
| **R13** 🟡 并发 401 无节流 → 多次 toast + 多次 `switchTab` | R2 的刷新队列一并解决 |
| **R14** 🟡 无 `timeout`（默认 60s），弱网卡死无反馈 | `wx.request({ timeout: 15000 })` + `utils/ui.js` loading 计数去重 |
| **R15** 🟡 `pages/{signup,event,cart,pay,ticket,order,realname,pass,coupon,redeem,transfer,user,auth}` 13 个模块目录全部未建 | 随 §3.3 目录结构一次性建齐（`app.json` pages 同步注册） |
| **R16** 🟡 `domain` 缺 `Cart`/`CartItem`/`Pass`/`PassApply` 实体与 Mapper（T02 未开工） | 购物车页与通行证页排期须以 T02 完成为前提 |
| **R17** 🟡 `AppID = touristappid` + `wx.provider: stub` | 运营前置：正式 AppID + 微信支付商户号绑定；否则登录/支付链路在真机无法验证 |
| **R18** 🟡 包体：空态插画若用 PNG，18 页后逼近 2MB | 插图优先 SVG / base64 / CDN（CDN 需配 downloadFile 合法域名） |
| **R19** 🟡 头像昵称能力变更（`wx.getUserProfile` 受限） | API-C-004 必须走 `<button open-type="chooseAvatar">` + `<input type="nickname">`，预留 `components/avatar-nickname` |
| **R20** 🟡 `message` 为空时 toast 内容不可控 | `constants/codes.js` 建「业务码 → 兜底文案」映射 |

---

## 6. 做得好的地方（应当保留）

| 项 | 位置 | 价值 |
|---|---|---|
| 纯原生无构建、严格遵循 PRD §1.2 选型 | 全工程 16 文件 | 包体小、兼容性最好，符合"仅面向微信端"的定位 |
| `R<T>` 解包 + `ApiError`（含 code/message/traceId） | `request.js:82-95`、`139-174` | 契约 §2.3 / §3 的核心约定已正确落地，页面可按业务码分支 |
| `401 / 40001 / 40014 / 429 / 40004` 五个分支齐全 | `request.js:146-157` | 错误语义分层清晰，只在"处置动作"（续期/落地页）上需要升级 |
| `skipAuth` 设计 | `request.js:118`、`126` | 已为登录/刷新接口的免鉴权调用预留 |
| `X-Request-Id` 每次请求透传 | `request.js:123` | 契约 §2.7 必填项已满足其一，排障链路已通 |
| 幂等头挂载点 `post(url, body, key)` | `request.js:129-131`、`193-195` | 与契约 §2.5 对齐，只需补 key 生成与管理 |
| base URL 与 storage key 集中定义 | `utils/config.js` | 避免各页硬编码，README 也明确写了这条纪律 |
| WXSS 扁平书写并写明原因 | `pages/index/index.wxss:1` | 主动规避了原生 WXSS 不支持嵌套的坑 |
| README 记录了 tabBar/navigateTo 跳转纪律 | `README.md:60` | 约束前置到文档，降低后人踩坑概率 |
| `project.config.json` `urlCheck:false` + `ignoreUploadUnusedFiles:true` | `:8` / `:38` | 本地联调友好 + 上传包体可控 |

---

## 7. 待澄清事项（UNCLEAR）

> 以下为评审中发现的契约/PRD 未定义或存在歧义之处，**建议在下批开工前拍板并回填文档**，否则前端会各自发挥。

| # | 事项 | 疑问 | 建议结论 |
|---|---|---|---|
| U1 | `GET /api/events` 的报名态过滤参数 | 契约 §4 注脚称 `pages/signup` 首页由 `API-C-005` + `API-C-025/026` 组合承载，但未定义"只看可报名活动"的查询参数名（如 `signupable=true` / `type`） | 增补查询参数定义；否则报名 Tab 只能拉全量活动在前端过滤，分页会错乱 |
| U2 | `pages/pass/list` 的详情页 | PRD §7 只有 `pass/list`，无 `pass/detail`；但契约有 API-C-037 通行证详情（含核验二维码） | 建议补 `pages/pass/detail`（与 ticket/detail 对称），或明确"详情页用半屏弹层承载" |
| U3 | 优惠券 / 兑换码 | `coupon/list`、`redeem/index` 在 PRD §7 存在（P1），但契约**仅在 §6 清单列出、未展开字段**；且 `API-C-107` 的幂等键方式未定义 | 若要交付这两页，**必须先补契约字段**；否则建议本期明确"不交付"。注：不要因为 PRD 标 P1 就默认可延后——`ME-010/011` 是"我的"页的直接入口，砍掉会影响 §10.3 的 UI 一致性 |
| U4 | 契约 §8.4 表述错误 | 原文"小程序端需在 `app.json` 配置 request 合法域名"——微信合法域名在**公众平台后台**配置，`app.json` 无此项 | 修正契约措辞（README 现有写法是正确的） |
| U5 | tabBar 是否需要图标 | PRD §7/SYS-003 只说三 Tab 文字；参照截图（IMG_0162/0163/0166）应为图标+文字 | 建议确认 UI 稿后再定 `tabBar.list[].iconPath/selectedIconPath`，避免返工 |
| U6 | 登录页形态 | PRD §7 定义为独立页 `pages/auth/login`，但 `request.js` 注释写的是顶部跳 `/pages/login/index` | 统一为 `pages/auth/login`；同时建议**兼顾半屏弹层**（`components/auth-sheet`），因为登录过期若跳整页会丢失用户当前浏览上下文 |
| U7 | 主色 | 现状 `app.json` tabBar `selectedColor:#ff5a5f`、`index.wxss` 按钮同色，但 PRD §10 未定义主色 | 建议冻结为品牌色并抽成 WXSS 变量，否则 18 页各写一遍色值 |

---

## 8. 下一批工程实施建议（任务批次）

> 评审结论若要变成生产力，建议按以下顺序推进；**T-A 与 T-B 未完成前，不要开始铺业务页**。

| 批次 | 内容 | 产出 | 前置 |
|---|---|---|---|
| **T-A 后端解阻塞**（与前端并行，由后端承担） | ① `SecurityConfig.WHITELIST` 补 8 条契约放行；② 落地 T03 至少 A/B 两组 Controller（`auth` / `events`）；③ T02 补 domain 四实体 | 至少 `/api/auth/wx-login`、`/api/events`、`/api/events/{id}`、`/ticket-types`、`/sessions` 可真机联调 | 正式 AppID、`JWT_C_SECRET` 注入 |
| **T-B 前端地基加固** | `config/env.js`（自动环境）+ `utils/{format,idgen,emitter,ui,api-error}.js` + `constants/{codes,enums}.js` + `services/auth.js` + `request.js` 增强（X-Client-Version / timeout / 401 单飞刷新 / 40110 分流 / X-Trace-Id） | 契约符合性从现状 ~60% 提升到 100% | T-A ①②至少 `/auth` 可用以便验证续期链路 |
| **T-C 公共能力** | `components/{empty-state,list-footer,skeleton,status-tabs,price,auth-sheet}` + `behaviors/{paging,need-login,load-status,summary-tabs}` | 18 页复用底座（PRD SYS-004 落地） | T-B |
| **T-D 路由与骨架** | `pages/mine`→`pages/user`；新建 13 个模块目录 + `app.json` 18 页 + tabBar 3 项；各页仅放 UI 骨架 | 全站路由可点通 | T-C |
| **T-E 业务页填充**（按串行闭环分批） | 浏览域（index/signup/index/event/*）→ 交易域（cart/order/pay）→ 资产域（ticket/realname/pass/transfer）→ 我的域（user/coupon/redeem） | MVP 交付 | 各域对应的后端 Controller 就绪 |

**排序铁律**：先把"底座"（T-B/T-C）做扎实，再让 18 页站在底座上——否则每新增一页都在为未来增加一份返工成本。

---

## 附录 A：本次评审使用的可复现命令

```bash
# 1. 小程序文件清单与数量（实测 16）
find manzhan-miniapp -type f | sort
find manzhan-miniapp -type f | wc -l

# 2. 后端 C 端 java 文件数与包结构（实测 21 个文件 / 无 controller·dto·service）
find manzhan-api-c -name "*.java" | wc -l
find manzhan-api-c/src/main/java -type d

# 3. 后端 C 端 mapping 计数（实测 0 —— 43 条接口全部未实现）
grep -rEc --include=*.java "@(Get|Post|Put|Delete|Request)Mapping" manzhan-api-c/src/main/java

# 4. 免登录白名单 vs 契约（实测 WHITELIST 只有 3 条）
sed -n '50,54p' manzhan-api-c/src/main/java/com/manzhan/api/miniapp/config/SecurityConfig.java

# 5. JWT TTL 冻结值（access 7200s / refresh 2592000s）
sed -n '48,51p' manzhan-api-c/src/main/resources/application.yml

# 6. 微信 Provider 当前为桩
grep -n "provider:" manzhan-api-c/src/main/resources/application.yml
```

## 附录 B：判定为 PASS 的契约条款速览

`BaseURL(dev)` · `/api` 前缀 · `Authorization: Bearer` · `skipAuth` · `code===0 → resolve(data)` ·
`message` 取用 · `429/40004` 限流分支 · `40001/40014` 识别 · `X-Idempotency-Key` 透传 ·
`X-Request-Id` 透传 · `X-Channel/X-Device-Id` 可选故未实现 · `ApiError` 结构 ·
storage key 集中定义 · 敏感数据仅渲染 `*_mask` · Long 前端按 string（后端已 ToString）

---

> **本次评审为只读操作，未修改 `manzhan-miniapp/`、`manzhan-api-c/`、`docs/` 下任何既有文件。**
> 如需将上述整改项转为可执行的设计文档（含 `request.js` 改造后的完整代码、各 `services/*.js` 的方法签名清单、
> `behaviors` 的完整实现骨架），请指定范围后继续。
