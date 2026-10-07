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
│  └─ env.js               环境自动感知：按宿主 envVersion 选 BaseURL（唯一环境真源）+ useMock/mockScene
├─ constants/
│  ├─ codes.js             业务码常量 + 中文兜底文案映射（含实名门槛 40110、客户端本地码 -1/-2）
│  └─ enums.js             全站枚举集中定义（活动/票种/票券/订单/退款/报名/实名/留言/通行证/转让…）
├─ utils/
│  ├─ config.js            转发层（转发 config/env.js + storage key），**不再持有环境开关**
│  ├─ request.js           wx.request 统一封装（契约头 / 401 静默续期重放 / 事件广播，见下）
│  ├─ api-error.js         ApiError：业务错误统一契约对象 + 状态判定（唯一判定收口处）
│  ├─ format.js            金额（分→元，全站唯一 /100）/ 时间（无时区偏移）/ 脱敏
│  ├─ idgen.js             uuid() / idemKey(scope) 持有机制 / release / releaseAll
│  ├─ emitter.js           事件总线（on/once/off/emit/clear）
│  └─ ui.js                toast / loading / confirm / modal 封装
├─ services/               **契约层（T02-04）：URL 字面量只准出现在本目录**
│  ├─ auth.js              登录 / 401 单飞续期 / 登出 / 会话快照（API-C-001/002）
│  ├─ user.js              用户资料（API-C-003/004；§6 C-105/117/118）
│  ├─ event.js             活动浏览（API-C-005~008；§6 C-101/102/120）
│  ├─ cart.js              购物车（API-C-009~012）
│  ├─ order.js             订单（API-C-013~017，下单幂等 24h；§6 C-106/107）
│  ├─ pay.js               支付（API-C-018；C-019 为服务端回调、前端禁调；§6 C-113）
│  ├─ ticket.js            票券（API-C-020~022）
│  ├─ signup.js            报名（API-C-023~027，提交幂等 10min；§6 C-103/104）
│  ├─ realname.js          实名（API-C-028~030）
│  ├─ message.js           留言板（API-C-031/032，发布幂等 1h；§6 C-108/109）
│  ├─ refund.js            退款（API-C-033~035）
│  ├─ pass.js              通行证（API-C-036~039；§6 C-110）
│  ├─ transfer.js          转让（API-C-040~042；§6 C-111/112）
│  ├─ file.js              文件上传（API-C-043，wx.uploadFile，幂等按 filePath 派生）
│  ├─ cms.js               CMS 配置（§6 C-114/115/116）
│  └─ mock/                mock adapter + fixtures（11 组，字段对齐契约 §5）
├─ components/             **公共组件（T03）：纯展示，组件内零网络访问**（auth-sheet 是唯一例外）
│  ├─ assets.js            空态插画统一出口（base64 内联 SVG，单张 ≤ 5KB，严禁 PNG 直塞主包）
│  ├─ empty-state/         空态：插画 + 主/副文案 + 可选引导按钮（点击 emit action）
│  ├─ list-footer/         列表底部三态：loading / no-more / error（error 可点 emit retry）
│  ├─ skeleton/            骨架屏：card（活动卡片形）/ list（列表行形），纯 WXSS shimmer，零图片
│  ├─ price/               金额展示：props 传「分」，内部只调 utils/format.fen2yuan
│  ├─ countdown/           倒计时：props 传目标时间戳，归零 emit finish；时间戳差值防漂移
│  └─ auth-sheet/          半屏登录弹层：wx.login → services/auth.wxLogin → emit success/cancel
├─ behaviors/               **页面级 behaviors（T03）**
│  ├─ paging.js            分页：onReachBottom 翻页 / refresh() / footer 三态（页面实现 fetchPage）
│  ├─ load-status.js       加载状态机：status ∈ loading/content/empty/error
│  └─ need-login.js        登录拦截：runWithAuth 包装原动作，未登录唤起 auth-sheet 成功后重放
├─ pages/
│  ├─ index/index.{js,wxml,wxss,json}    首页（tabBar「购票」）占位 + develop 连通性自测
│  ├─ signup/index.{js,wxml,wxss,json}   报名首页（tabBar「报名」）占位
│  ├─ user/index.{js,wxml,wxss,json}     「我的」占位（tabBar「我的」）
│  └─ dev/board.{js,wxml,wxss,json}      ⚠️ TEMP-T03 临时组件演示页（T05 收口时删除）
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
- **契约头（T02-01）**：每个请求自动携带 `X-Request-Id`（36 位 UUID）、`X-Client-Version`
  （`config/env.js#CLIENT_VERSION`）、`X-Channel: MINIAPP`、
  `content-type: application/json;charset=UTF-8`；`X-Trace-Id` 优先取响应头存储
  （`request.getLastTraceId()` 读取，排障对账用）；弱网 15s 超时，错误 toast 2s 节流只弹一次。
- **幂等**：`post(url, body, idempotencyKey)` 自动带 `X-Idempotency-Key`（键的生成与持有见下节）。
- **401 静默续期（T02-02，页面无感）**：HTTP 401 / code=40001 → 进入**单飞队列**——
  首个 401 触发一次 `/auth/refresh`（`services/auth.js#refresh` 内部单飞），并发的其他 401
  请求挂起等待；成功 → 各挂起请求换新 token **各重放一次**（原 promise 直接 resolve）；
  失败（40014）→ 清态 + emit `auth:expired`。页面**无**跳登录、**无**「登录已过期」toast。
- **错误分类全局出口（T02-03，app.js 订阅 emitter）**：
  | 事件 | 触发 | 出口动作 |
  |---|---|---|
  | `auth:expired` | 401 续期真失败 / 40014 / 未登录 401 | 记录 `globalData.redirectUrl` + 刷新 session + 提示 + 回首页 tab（登录页 T04 落地后改 reLaunch） |
  | `auth:need-realname` | code=40110 | emit 事件 + `globalData.redirectUrl` 记录当前页全路径（含参数）+ 来源动作；实名页 T06 落地后接通回跳重放 |
  | `rate:limited` | HTTP 429 / code=40004 | **仅一次**限流 toast（3s 节流，防连击轰炸） |
  | `auth:logout` | `auth.logout()` | 刷新 session 镜像 |
- **响应码口径（T02-01）**：`code=0` 才 resolve `data`；所有 `ApiError` 均透传 `httpStatus`；
  - 响应体无业务码时：HTTP 401 → 补 40001、HTTP 429 → 补 40004、其余 → **-2（响应格式异常）**；
  - **-1 只表示网络不通**（超时/断网），与 -2 严格区分——空体 401 可被 `error.isExpired()`
    识别、空体 429 可被 `error.isRateLimited()` 识别（T01 复验缺陷 D-4R 修复）；
  - 状态判定（`isExpired` / `isRealnameRequired` / `isRateLimited` / `isForbidden` /
    `isNetworkError` / `isResponseFormatError`）**只收口在 ApiError 实例方法上**
    （D-4R：`codes.isForbidden` 已删除，勿再新建第二处判定）。
- **页面用法**：`const event = require('../../services/event')` —— 见下节纪律。

### 服务层与页面纪律（T02-04 起生效）

**URL 字面量只准出现在 `services/` 下；`pages/` 下禁止 require `utils/request`、
禁止出现 `'/api` 字面量。** 页面只依赖 services，services 决定走 mock 还是真实网络。

| # | 纪律 | 校验方式 |
|---|---|---|
| 1 | **页面不得出现 `wx.request`** | `grep -rn "wx.request" manzhan-miniapp/pages` 零命中 |
| 2 | **页面禁止 `require utils/request`** | `grep -rn "utils/request" manzhan-miniapp/pages` 零命中 |
| 3 | **URL 字面量只准出现在 services/** | `grep -rnE "'/api" manzhan-miniapp/pages` 零命中 |
| 4 | 提示交互统一走 `utils/ui.js` | 页面不得直接调用 `wx.showToast` / `wx.showModal`（除 dev-only 分支） |
| 5 | 金额展示统一走 `utils/format.js` 的 `fen2yuan` / `yuan` | 全站再无第二处 `/100` |
| 6 | 枚举与状态文案统一取自 `constants/enums.js` | 页面不得出现第二份状态中文映射 |
| 7 | **tabBar 页面用 `wx.switchTab`**，非 tabBar 页面用 `wx.navigateTo` / `wx.redirectTo` | — |

> `/actuator/health` **不是契约接口**，且生产 Nginx 只分流 `/api/`（生产不可达），
> 故：**首页连通性自测按钮只在 `develop` 环境渲染**，真正的请求由 `App#pingHealth()` 发出，
> 不进 `utils/request.js`（该层固定拼 `/api` 前缀）。

## mock adapter（services/mock，T02-04）

- 总开关 `config/env.js#useMock`（**默认 true**）：`true` 时 14 个 services 全部返回本地
  fixture，不发真实网络请求——前端脱离后端进度独立推进；**后端某组就绪并联调通过后只置
  false，页面零改动**。⚠️ release 发版前必须确认为 false。
- 场景 `config/env.js#mockScene ∈ { ok, empty, error, loading }`：
  `ok` 正常数据 / `empty` 空态（验空态组件）/ `error` reject 携带业务码的 ApiError
  （验错误出口）/ `loading` 延迟约 800ms 返回（验骨架屏）。
- fixtures 11 组（`fixtures/{auth,user,event,cart,order,ticket,signup,realname,message,pass,transfer}.js`），
  **字段与契约 §5 逐接口响应表逐字段一致，字段漂移即视为缺陷**；`pay / refund` 按领域归属
  并入 `order.js`，`file / cms` 极短内联在 `mock/index.js` 的 BUILTIN。

## 幂等键生命周期（T02-05，`utils/idgen.js`）

| 业务动作 | 生成时机 | 复用范围 | 失效时机（release 时机） |
|---|---|---|---|
| 创建订单 | 打开结算确认弹层时 | 同一弹层内所有重试（TTL 24h） | 下单成功 / 收到明确业务拒绝（非网络错误） |
| 发布留言 | 打开留言输入框时 | 同一内容的一次提交（TTL 1h） | 发布成功 / 被限流或敏感词拒绝 |
| 提交报名 | 打开报名表单时 | 同一份表单的多次重试（TTL 10min） | 提交成功 / 明确拒绝 |
| 文件上传 | 选择文件时按 `filePath` 派生 | 同一文件重传 | 上传成功 |

- 用法：`idgen.idemKey(scope[, ttlMs])` —— 同一 scope 在持有期内重复调用返回**同一个 key**
  （连点两次「提交」，Network 中两次 `X-Idempotency-Key` 完全相同）；
  `idgen.releaseIdemKey(scope)` 在成功/明确拒绝时释放；`idgen.releaseAllIdemKeys()` 兜底清空；
- 网络类失败（code=-1）**不算**明确拒绝：key 保持持有，原样重试仍命中同一幂等键；
- services/{order,message,signup,file}.js 已接入（含 TTL 与释放时机），页面无需直接操作。

## 公共组件与 behaviors 使用约定（T03）

### 组件 props / events 一览

| 组件 | props | events | 说明 |
|---|---|---|---|
| `empty-state` | `icon`（ticket/pass/box/error，默认 box）、`title`、`desc`、`actionText`（空则无按钮） | `action` | 空态/错误形态；插画取 `components/assets.js`（base64 SVG ≤ 5KB） |
| `list-footer` | `status`：`loading` / `no-more` / `error` / 其它（隐藏） | `retry` | 配合 paging 的 `footerStatus` 使用 |
| `skeleton` | `type`：`card` / `list`；`count`（1~10，默认 3） | 无 | 纯 WXSS shimmer，零图片 |
| `price` | `value`（**单位分**）、`original`（划线原价，分，≤0/非法不渲染）、`size`：`lg/md/sm` | 无 | 渲染如 `¥56.00` |
| `countdown` | `target`（目标时间戳 ms）、`prefix`（前缀文案） | `finish`（恰好一次） | 时间戳差值防漂移；hide 停表 / show 续表 / detached 清理 |
| `auth-sheet` | `show`（受控）、`desc`（说明文案） | `success` / `cancel` | **全站唯一允许调 services 的组件**；取消不跳页 |

### Behaviors props / events 一览

| behavior | 页面需实现 | 注入的关键 data / 方法 |
|---|---|---|
| `behaviors/paging` | `fetchPage(pageNum, pageSize)` → `Promise<{list,total,hasNext}>`；json 按需开 `enablePullDownRefresh` | data：`list/total/hasNext/pageNum/pageSize/footerStatus`；方法：`initPaging(size)`（默认 20、上限 100）、`refresh()`、`loadNext()`、`onReachBottom`、`onPullDownRefresh` |
| `behaviors/load-status` | （可选）`onLoadRetry`（重试）、`onEmptyAction`（空态引导跳转） | data：`status`（loading/content/empty/error）+ 空/错文案字段（页面 data 同名可覆盖）；方法：`setStatus/showLoading/showContent/showEmpty/showError`；wxml 固定绑定 `handleLoadAction` |
| `behaviors/need-login` | （可选）`afterAuthSuccess()` 钩子 | data：`showAuthSheet/authSheetDesc`；方法：`runWithAuth(action, desc)`（未登录唤起 auth-sheet，成功自动重放 action）、`handleAuthError(error)`（40110 → toast「请先完成实名认证后再继续」兜底，T06 实名页落地后接通回跳） |

### 空态规范文案对照表（PRD §10.4，文案由页面传入，组件不写死）

| 场景 | title | desc（建议） | actionText |
|---|---|---|---|
| 票券 | 票券空空捏 | 去逛逛在售活动吧 | 去发现活动 |
| 通行证 | 证件空空捏 | 该活动暂无可展示的通行证 | — |
| 订单 | 暂无订单 | 买好票就会出现在这里哦 | 去发现活动 |
| 报名 | 暂无报名记录 | 报名通过后会在这里展示 | 去发现活动 |
| 错误 | 加载失败 | 网络不太顺畅，请稍后重试 | 点击重试 |

### 纪律与清理时点

- **金额出口唯一**：全站金额只准走 `components/price` 或 `utils/format.js`（`fen2yuan`/`yuan`），
  页面/组件内**禁止**再出现金额 `/100` 或 `toFixed`（`format.js` 之外零命中，QA 会 grep）。
- **组件零网络**：组件只渲染与 emit；`auth-sheet` 调 `services/auth` 是唯一显式例外。
- **临时演示页**：`pages/dev/board`（文件头标 `TEMP-T03`）仅开发期验证组件用，
  **T05 批次收口时必须删除四件套并从 `app.json` 的 pages 移除**（QA grep「TEMP-T03」验证）。
- 组件 wxss 一律扁平书写（禁 `&` 嵌套），主色统一引用 `--color-primary` 等全局 CSS 变量。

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
| T01 | `pages/index`、`pages/signup`、`pages/user` | 购票首页占位（develop 连通性自测）、报名首页占位、我的占位；tabBar 三项 |
| T02 | 无新页面 | 网络底座（契约头 / 401 静默续期）、services 契约层（43 条 P0 + §6 消费点）、mock adapter、幂等键生命周期 |
| T03（本批） | 无业务页面（+ `pages/dev/board` 临时演示页） | 公共组件 6 个 + behaviors 3 个（空态/分页/金额/倒计时/登录拦截，SYS-004 达成「满足」） |
| 后续 | 活动 / 购物车 / 订单 / 票券 / 报名 / 实名 / 留言 / 退款 / 通行证 / 转让 / 登录 | 随后端 T03 接口批次同步补充页面与 `app.json` 路由 |

## 遗留事项

| # | 事项 | 阻塞面 | 状态 |
|---|---|---|---|
| 1 | 正式 AppID 回填（`project.config.json` 的 `appid`） | 阻塞 T04 真机验证与 `wx.login` 联调 | ★ TODO，等运营提供 |
| 2 | `trial` / `release` 占位域名待替换为真实域名 | 体验版 / 正式版发版前 | ★ TODO，部署阶段执行 |
| 3 | 通行证「已使用」Tab 的数据源口径（契约 `pass.status` 仅三值、核验不改状态） | T09-01 | U8 已决策四态结构；数据源待与后端确认 |
| 4 | tabBar 图标（U5）、`pages/pass/detail` 是否新增（U2）、coupon/redeem 字段（U3） | T03 / T09 | 待 UI 稿与后端字段展开 |
| 5 | 主色 `#ff5a5f`（U7）已抽为 CSS 变量，PRD §10「主操作蓝」口径待产品冻结 | 全站 | 现状值冻结沿用 |
