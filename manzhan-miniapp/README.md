# manzhan-miniapp · 漫展票务 C 端小程序（**微信原生**）

> 本工程为**微信原生小程序**：无 Taro / 无 React / 无构建步骤、无 npm 框架依赖，
> 直接以 `wx.*` 原生 API 实现。用微信开发者工具打开本目录即可运行。
> 后端对接 [`manzhan-api-c`](../manzhan-api-c)（契约见 `docs/API-CONTRACT-MINIAPP.md`）。

## 工程结构

```
manzhan-miniapp/
├─ app.js                  App()：启动自检（基础库/环境）+ globalData + dev-only 连通性自检
├─ app.json                pages（3）/ window / tabBar（购票 · 报名 · 我的）
├─ app.wxss                全局样式 + 主题 CSS 变量（--color-primary 等）
├─ project.config.json     开发者工具配置（miniprogramRoot "./"、appid 占位 ★TODO）
├─ sitemap.json            索引配置
├─ config/
│  └─ env.js               环境自动感知：按宿主 envVersion 选 BaseURL（唯一环境真源）
├─ constants/
│  ├─ codes.js             业务码常量 + 中文兜底文案映射（含实名门槛 40110）
│  └─ enums.js             全站枚举集中定义（活动/票种/票券/订单/退款/报名/实名/留言/通行证/转让…）
├─ utils/
│  ├─ config.js            转发层（转发 config/env.js + storage key），**不再持有环境开关**
│  ├─ request.js           wx.request 统一封装（见下）
│  ├─ api-error.js         ApiError：业务错误统一契约对象 + 状态判定（isExpired/isRealnameRequired/isRateLimited）
│  ├─ format.js            金额（分→元，全站唯一 /100）/ 时间（无时区偏移）/ 脱敏
│  ├─ idgen.js             uuid() / idemKey(scope)
│  ├─ emitter.js           事件总线（on/once/off/emit/clear）
│  └─ ui.js                toast / loading / confirm / modal 封装
├─ pages/
│  ├─ index/index.{js,wxml,wxss,json}    首页（tabBar「购票」）占位 + develop 连通性自测
│  ├─ signup/index.{js,wxml,wxss,json}   报名首页（tabBar「报名」）占位
│  └─ user/index.{js,wxml,wxss,json}     「我的」占位（tabBar「我的」）
└─ README.md
```

> 路径口径：`config/`、`constants/`、`utils/`、`pages/` 四者平级，
> 页面 require 一律用三级相对路径，如 `require('../../config/env')`。

## 环境自动感知（config/env.js）

**不要再手工切换环境。** 地址由微信小程序宿主的 `wx.getAccountInfoSync().miniProgram.envVersion`
自动决定（取值固定 develop / trial / release）：

| envVersion | 场景                                    | BaseURL                            |
|------------|-----------------------------------------|------------------------------------|
| `develop`  | 开发者工具 / 预览                        | `http://127.0.0.1:8080`            |
| `trial`    | 体验版（真机，**到不了开发机回环地址**）  | HTTPS 测试域名（占位，部署时替换）  |
| `release`  | 正式版                                   | HTTPS 生产域名（占位，部署时替换）  |

- 改地址只改 `config/env.js` 顶部的 `DEV_BASE_URL` / `TEST_BASE_URL` / `PROD_BASE_URL` 三行；
- 之所以废弃 `utils/config.js` 里的手工 `ENV` 常量：**release 发版忘改开关会把线上请求打到本机
  127.0.0.1 而白屏**，且该故障只能等发版后暴露；现在由运行时自动判定，从根子上消除该类事故；
- `trial` / `release` 必须先到**微信公众平台 → 开发管理 → 服务器域名**配置 request 合法域名（强制 HTTPS）；
- 开发者工具本机联调需在「详情 → 本地设置」勾选**「不校验合法域名、web-view、TLS 版本」**
  （`project.config.json` 的 `urlCheck` 已置 false，此步为双重保险）。

## 网络层约定（utils/request.js）

- **base URL**：取 `config/env.js` 的 `apiBaseUrl`，自动拼契约前缀 `/api`；调用只写契约路径（如 `/events`）。
- **鉴权**：自动携带 `Authorization: Bearer <accessToken>`（storage key = `accessToken`）。
- **幂等**：`post(url, body, idempotencyKey)` 自动带 `X-Idempotency-Key`（下单 24h / 留言 1h / 报名 10min）。
- **链路**：每次请求自动带 `X-Request-Id`。
- **响应**：统一解 `R<T> = {code, message, data, traceId}`，`code=0` 才 resolve `data`；
  - HTTP 401 或 `code ∈ {40001, 40014}` → 清 `accessToken`/`refreshToken` + toast「登录已过期，请重新登录」；
    ⚠️ 登录页尚未落地，现阶段回首页 tab（代码中已标注：T03 批次落地后改 `/pages/login/index` 并用 `reLaunch`）；
  - HTTP 429 或 `code=40004` → 限流 toast；
  - 其余非 0 码 → toast `message` 并 reject `ApiError`（含 `code` / `message` / `traceId`）。
- 页面用法：`const { get, post } = require('../../utils/request')`。

### 页面纪律（T01 起生效）

| # | 纪律 | 校验方式 |
|---|---|---|
| 1 | **页面不得出现 `wx.request`** | `grep -rn "wx.request" manzhan-miniapp/pages` 零命中 |
| 2 | 提示交互统一走 `utils/ui.js` | 页面不得直接调用 `wx.showToast` / `wx.showModal`（除 dev-only 分支） |
| 3 | 金额展示统一走 `utils/format.js` 的 `fen2yuan` / `yuan` | 全站再无第二处 `/100` |
| 4 | 枚举与状态文案统一取自 `constants/enums.js` | 页面不得出现第二份状态中文映射 |
| 5 | **tabBar 页面用 `wx.switchTab`**，非 tabBar 页面用 `wx.navigateTo` / `wx.redirectTo` | — |

> `/actuator/health` **不是契约接口**，且生产 Nginx 只分流 `/api/`（生产不可达），
> 故：**首页连通性自测按钮只在 `develop` 环境渲染**，真正的请求由 `App#pingHealth()` 发出，
> 不进 `utils/request.js`（该层固定拼 `/api` 前缀）。

## 使用步骤（微信开发者工具）

1. 打开微信开发者工具 → 「导入项目」→ 目录选择 **`manzhan-miniapp/`**（`miniprogramRoot` 为 `./`，无构建产物）。
2. AppID：★ **TODO（T01-06 遗留）** —— 当前为占位 `touristappid`，团队尚未拿到正式 AppID。
   拿到后在 `project.config.json` 的 `"appid"` 处替换为真实 AppID，或在开发者工具
   「详情 → 基本信息」中修改。未替换前可用「测试号」或个人 AppID 预览；
   涉及 `wx.login` 的登录接口（API-C-001）需真实 AppID 才能跑通，**这会阻塞 T04 的真机验证**。
3. 本地联调：确认 `manzhan-api-c` 已启动（默认 `127.0.0.1:8080`），并勾选上述「不校验合法域名」。
4. 首页 **develop 环境**下点「连通性测试」按钮，请求 `/actuator/health` 验证后端可达；
   体验版 / 正式版该按钮**不渲染**。

## 页面批次说明

| 批次 | 页面 | 说明 |
|---|---|---|
| T01（本批） | `pages/index`、`pages/signup`、`pages/user` | 购票首页占位（develop 连通性自测）、报名首页占位、我的占位；tabBar 三项 |
| 后续 | 活动 / 购物车 / 订单 / 票券 / 报名 / 实名 / 留言 / 退款 / 通行证 / 转让 / 登录 | 随后端 T03 接口批次同步补充页面与 `app.json` 路由 |

## 遗留事项

| # | 事项 | 阻塞面 | 状态 |
|---|---|---|---|
| 1 | 正式 AppID 回填（`project.config.json` 的 `appid`） | 阻塞 T04 真机验证与 `wx.login` 联调 | ★ TODO，等运营提供 |
| 2 | `trial` / `release` 占位域名待替换为真实域名 | 体验版 / 正式版发版前 | ★ TODO，部署阶段执行 |
| 3 | 通行证「已使用」Tab 的数据源口径（契约 `pass.status` 仅三值、核验不改状态） | T09-01 | U8 已决策四态结构；数据源待与后端确认 |
| 4 | tabBar 图标（U5）、`pages/pass/detail` 是否新增（U2）、coupon/redeem 字段（U3） | T03 / T09 | 待 UI 稿与后端字段展开 |
| 5 | 主色 `#ff5a5f`（U7）已抽为 CSS 变量，PRD §10「主操作蓝」口径待产品冻结 | 全站 | 现状值冻结沿用 |
