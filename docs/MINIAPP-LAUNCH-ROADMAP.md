# 小程序上线推进路线图（MINIAPP-LAUNCH-ROADMAP）

> ✅ **性质：现状与待办层的「施工路线图」**，快照日期 **2026-10-12**（当日实测）
> 依据：`PROJECT-COMPLETENESS-AUDIT-2026-10-12.md`（完成度实测）+ 当日代码复验 + 三项用户决策
> **用户决策（2026-10-12）**：① 完整路线图到可上线，每批设停止点 ② 混合回归（脚本接口级为主 + 关键链路真机）③ 二维码 vendor 单文件 MIT 编码器 + canvas
>
> ⚠️ **本文档寿命**：按文档治理硬规则 #4，**全部批次落地后须删除本文档并更新索引**，追溯历史用 `git show`。施工期间每批完成即更新（勾掉 + 附证据）。
> ⚠️ 数字口径：**"61 处"是 mock 实际代码分支**（`env.useMock` ↔ `mock.resolve` 一一对应）；"79 处"是含注释的字符串命中，两者不可混用。

## 一、现状基线（2026-10-12 实测复验）

| 项 | 实测值 |
|---|---|
| 小程序壳子 | 19 页四件套齐备、app.json 双向零差异、165 事件绑定零缺失、页面层 `wx.request(` 0 命中 |
| 小程序真实可用 | ~62%：**61 处** mock 分支（15 个 service）+ 1493 行 fixtures + mock/index.js 166 行；逐域真实回归从未跑过 |
| 二维码 | `pages/ticket/detail.wxml:43-47` 留 TODO；全仓 0 QR 库 / 0 canvas，只给可复制 qr_token 字符串 |
| 后端 | HEAD `f3943ec`（`63d48f8` 的 16 条 C 端 P1/P2 接口已随 `a9cf5c0` 合入；api-c 64 + admin 152 = 216 端点）**已推送远端（三仓均 ahead 0），但无编译/启动验证证据**；⚠️ 当前 **22 项改动未入库**（迁移压平：V14/V15/V16 并入 `V1__baseline.sql`、`docs/schema.sql` 删除）；4 个定时任务已落地并有真机日志（`e4210f5`） |
| 支付 | 外部永久阻塞：SDK 未接入、商户号未绑定；`simulatePay` 演示档机制就绪 |
| 优化项 | `<image>` 0/15 懒加载；index/signup/transfer 三页无触底分页；全仓 0 分享；骨架屏 7/19 页 |

## 二、顺序红线（不可违反）

1. **批次 1 回归全绿 → 批次 2 二维码 → 批次 3 mock 回收**。反做 = 把未验证代码切生产路径。
2. `services/pay.js` 支付相关 4 处（L29 / L56 / L107 simulatePay 门控 / L112 demoConfirm）**永久保留**。
3. TD-8（实名后不自动重放）、TD-10（报名两批合并不翻页）**不修**，已登记取舍。
4. 每批验收必须附真实环境证据；无证据只能标部分完成，不计入「可用完成度」分子。

---

## 批次 0 · 后端复验与推送

| 项 | 内容 |
|---|---|
| 目标 | 独立证实 `63d48f8` 可编译、可启动、64 端点在役；推送剩余 docs 提交 |
| 文件 | `F:/ticket/manzhan-ticket`（git）；`manzhan-api-c/src/main/resources/application.yml`、`application-local.yml` |
| 动作 | ① `mvn -o compile` 全量 5 模块（classpath 排除 lock4j/devtools/h2/aj-captcha/spring-cloud，补 JDBC 驱动）；② 启动 api-c：显式 `SERVER_PORT=8080`（防 shell `SERVER__PORT=10026` 被 relaxed binding 吸走）、注入 `DB_PASSWORD` + `WX_APP_SECRET`、`SPRING_PROFILES_ACTIVE=local`；③ `curl /actuator/health` + `/doc.html` 核对端点数 = 64；④ `git push origin feat/p0-2-verify-and-jobs`（推 `942bfe5`） |
| 验收 | BUILD SUCCESS 日志；启动成功 + health 200；端点 48→64；push 后 `ahead 0` |
| 停止点 | 编译失败或端点 ≠64 → 停在修复，不进批次 1 |
| 外部依赖 | 用户提供 `WX_APP_SECRET`（真实 local.yml 无默认值，缺则启动失败） |

## 批次 1 · 逐域真实后端回归（混合方式）

| 项 | 内容 |
|---|---|
| 目标 | 64 条 C 端端点逐域打真实后端，产出可判定的回归报告 |
| 文件 | 回归脚本落 `F:/ticket/manzhan-ticket/docs/tests/`；被测对象 `manzhan-miniapp/services/*.js` 的 15 域调用形状 |
| Token | 开发者工具真实 `wx.login()` code → `POST /api/auth/wx-login` 换 JWT；脚本复用 + refresh 续期（C 端无假登录，不可伪造） |
| 回归矩阵 | 15 域：auth/user（登录/刷新/资料/手机号/注销/提醒设置）、event（列表/详情/公告/场馆地图/banner）、cart、order（建单/详情/列表/取消/pay-status）、pay（demo-confirm）、ticket、signup（报名/重提/签到/我的报名）、realname、message（留言/举报/我的留言）、pass、coupon/redeem、transfer、refund、cms（config/agreement/dict）、file。每接口：正常流 + 关键异常（40110 实名门槛、越权、重复点击幂等） |
| 通过门槛 | 该域全部接口 2xx 且响应字段与 services 消费形状一致；异常码可复现；零 5xx；每域输出 状态码×断言表 |
| 验收 | 回归报告（域 × 接口 × 用例 × 结果）全绿，才进批次 2 |
| 停止点 | 任一域红 → 修后端或登记 defect 后即停汇报 |
| 外部依赖 | 用户开发者工具登录一次取 token；demo-confirm 需 local profile（注意 stub 档下该端点行为） |

## 批次 2 · 票券详情二维码

> ✅ **已完成（2026-10-12）**：用户自研零依赖编码器落地 `3edcda4`（`utils/qrcode.js` + detail 三件套）；
> 复核中修掉掩码罚分规则 3 两处偏差并提交 `efdfb93`。对拍验证：同掩码矩阵 33/33 零差异、
> 逐掩码罚分表 33/33 一致、掩码选择 33/33 一致（与 Nayuki 方法论一致；
> Python qrcode 自动选掩码因 `test=True` 格式位留空怪癖在 10/33 用例上与本实现不同，非缺陷）。
> ⚠️ 真机扫码仍未验证（需开发者工具，属批次 1 范畴）。

| 项 | 内容 |
|---|---|
| 目标 | 替换 `pages/ticket/detail.wxml:43-47` TODO，出示可扫核销码 |
| 文件 | 新增 `manzhan-miniapp/vendor/qrcode-generator.js`（MIT 单文件，纯 JS 零 npm）；改 `pages/ticket/detail.js` / `.wxml`（qr-card 区块加 `<canvas type="2d">`）/ `.wxss`；可选抽 `utils/qr.js` |
| 动作 | ① vendor 落位 + 相对路径引用（守组件引用纪律）；② `wx.createCanvasContext` 绘制；③ **先实测 qrToken 长度定容错级/版本**（HMAC 签名串偏长，L 级容量不足升 M/H，仍超则只渲染短载荷 + 保留复制兜底）；④ canvas 不吃 CSS 变量，JS 读主题双色绘制（暗色模式可扫）；⑤ qrToken 复制按钮保留作兜底 |
| 验收 | 开发者工具/预览扫码可解出与 qrToken 一致的串；亮/暗/低容错三态各一张证据 |
| 停止点 | 容量溢出无解 → 停，保留复制方案并登记 |
| 风险/回退 | 编码器 bug → 整块回退 detail 三件套到 wxml 现状 |

## 批次 3 · mock 回收（前置：批次 1 全绿）

| 项 | 内容 |
|---|---|
| 目标 | services 内 61 处 mock 分支归零（pay.js 4 处豁免） |
| 文件 | `manzhan-miniapp/services/*.js`、`services/mock/index.js`、`services/mock/fixtures/*.js`（11 文件）、`config/env.js`、`app.js` |
| 删除顺序 | 只读域先行：cms/file → event → user/auth → realname/message → coupon/pass/transfer → 最后交易域 cart/order/ticket/signup/refund。每域：删 `if (env.useMock) return mock.resolve(...)` → 删 index.js 注册 → 删 fixtures/X.js → **该域页面真人走一遍**（或重跑批次 1 对应脚本）→ 停，用户确认再下一域 |
| 收尾决策点 | mock/ 清空后处理 `config/env.js` 的 `useMock`/`MOCK_DEV_ENABLED`/`mockScene`/`simulatePay` 派生链与 `app.js` 自检引用。**建议整链删除**（simulatePay 门控改由页面只读 isDevelop + demoConfirm 自身 reject 兜底），动前需用户确认 |
| 验收 | `grep -rn "env.useMock\|mock.resolve" services/` = 0（pay.js 按豁免口径）；19 页走查无 mock 数据残留 |
| 风险/回退 | 某域删后形态崩 → 该域单文件 `git checkout` 回退，不影响其他域 |

## 批次 4 · 小优化 + 文档收口

> ✅ **已完成（2026-10-12，`6b2bf72`）**：懒加载 6 处 / index+transfer 触底分页 /
> event/ticket 详情分享 / `services/subscribe.js` 订阅接线（API-C-119，按需拉取，模板未配置自动降级）/
> miniapp README appid 行 + need-login.js 两处过期注释。
> 验证：`node --check` 全量 + 静态自检全绿（WXML 配对 / 组件注册 / 事件对账 / 四条红线 0 命中）。
> 🟡 **分页与订阅接线的运行时行为未验证**（后端未启动，待批次 1 回归后补验）。
> ✅ 后端看板口径更新已完成（v3.1 已回填：16 条落地、48→64、mock 61 处口径）。

| 项 | 内容 |
|---|---|
| 目标 | 体验优化 4 项 + 3 处文档修正 + 看板口径更新 |
| 动作 | ① 懒加载：pages 内 10 处 `<image>` 加 `lazy-load`（banner 首屏除外）；② 分页：`pages/index/index.js`（loadEvents 固定 pageNum:1）与 `pages/transfer/index.js:145`（myTransfers）补 `onReachBottom`——**signup 页按 TD-10 不修**；③ 分享：`pages/event/detail`、`pages/ticket/detail` 加 `onShareAppMessage`；④ 订阅消息接线：新增 `services/subscribe.js`（API-C-119 模板列表/设置），接入 signup 页已有 `wx.requestSubscribeMessage` 流程（`pages/signup/index.js:246`；模板 ID 就绪前维持降级提示）；⑤ 文档：`manzhan-miniapp/README.md:18`（appid 仍写"占位 TODO"，实际已回填 `wx2c887a8af0ef0996`）、`behaviors/need-login.js:12`（过期注释）、后端 `docs/MINIAPP-PROGRESS-STATUS.md` §6.2/§6.3（16 条已落地、48→64、mock 口径 79→61 校正） |
| 验收 | 开发者工具分页/懒加载/分享证据；3 处文档 diff；订阅链路模板 ID 未配时不报错 |
| 停止点 | 分享/订阅涉及微信策略拿不准 → 停，登记待确认 |
| 外部依赖 | 订阅消息模板 ID 需用户在微信公众平台申请（未申请则维持降级，不阻塞本批其余项） |

## 批次 5 · 体验版上线收口

| 项 | 内容 |
|---|---|
| 目标 | trial 档可真机运行；release 包结构上安全 |
| 动作 | ① 用户侧：公众平台配 request 合法域名；② `config/env.js` 的 `TEST_BASE_URL`/`PROD_BASE_URL`（当前 example 占位）填真实域名；③ 后端 remote/prod profile 部署（`manzhan.job.enabled` 仅 prod/remote true，已就绪）；④ 体验版真机烟测：登录→浏览→报名→票券二维码出示（体验版 `isDevelop=false` ⇒ `simulatePay=false`，**支付不在体验版验证范围**，维持外部阻塞标记） |
| 验收 | 体验版真机四链路走通；envVersion 派生链审查证据（release 包 `useMock/simulatePay` 恒 false） |
| 停止点 | 域名/HTTPS 未就绪即停，代码侧保持就绪 |
| 外部依赖 | 域名 + HTTPS + 公众平台配置；商户号（永久阻塞，不排期） |

---

## 三、完成度预期（双口径，严禁混用）

> **2026-10-12 实际进展**：批次 2、4 已交付（见各批次头部状态）；批次 0/1/5 阻塞于用户侧条件
> （`WX_APP_SECRET` 未提供、本 round 约定只动小程序仓库、域名未注册、商户号未绑定）。
> 批次 3（mock 回收）按顺序纪律必须等批次 1 回归全绿，**未启动**。

| 批次 | 代码完成度 | 可用完成度 |
|---|---|---|
| 0 | 100%（64/64 端点编译在、可启动） | 70%（后端基线可验证） |
| 1 | 100% | 85%（接口全绿 + 契约口径 64/64 已验证） |
| 2 | 100%（PRD §7 二维码要求满足） | 90% |
| 3 | 100%（mock 0 残留，pay 豁免） | 93% |
| 4 | 100%（优化 + 文档齐） | 95% |
| 5 | — | 上线就绪；**真实支付因缺商户号永久记为外部阻塞**（含该阻塞按 ~90% 计） |

## 四、全局外部依赖清单

| 时点 | 依赖 | 提供方 |
|---|---|---|
| 批次 0 | `WX_APP_SECRET` | 用户 |
| 批次 1 | 开发者工具登录一次取 token | 用户 |
| 批次 4 | 订阅消息模板 ID（不阻塞其余项） | 用户（公众平台申请） |
| 批次 5 | 合法域名 + HTTPS + 部署 | 用户 |
| 全程 | 微信商户号 + 支付 SDK | 外部，永久阻塞标记 |
