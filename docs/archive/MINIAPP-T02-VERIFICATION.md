# MINIAPP T02 复验报告（网络底座 + services 契约层 + mock adapter）

> 复验人：严过关（QA Edward/Yan）｜日期：2026-10-07｜对象：提交 `76191de`（37 文件，+3583/-175，未 push）
> 方法：只读验证。静态审计（契约逐条对账 + 源码走读）+ 动态实测（stub `wx` 后以托管 Node 22.22.2 跑 55 项断言冒烟脚本，脚本置于系统临时目录、报告落盘后已删除）。
> **未采信工程师任何自测输出，全部结论基于本报告内列出的独立执行记录。**
>
> 📦 **归档说明（2026-10-08 追加）**：本文为**针对特定 commit（`76191de`）的独立复验取证**，
> commit hash 与其中全部数字**永久有效，不会过期**，**任何情况下不得改写本文数据**。
> **现状请查 [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md)（唯一活文档）**，不要引用本文数字作为现状。

---

## 0. TL;DR

| 项 | 结论 |
|---|---|
| **总体判定** | **~~有条件通过~~ → 第 2 轮回归后收口：PASS（放行 T03）**。43 条 P0 对账全过、单飞/重放/幂等键核心状态机全部实测正确、T01 零回归、纪律全绿；🟠-1 已由 `5fc0733` 修复并复验通过（22/22 断言） |
| 🔴 致命缺陷 | **0** |
| 🟠 重要缺陷 | **0**（🟠-1 已修复闭环，见 §7） |
| 🟡 低危观察 | **3**（§6 缺 C-119；useMock 下幂等链路不执行；🟠-1 修复后新增 1 条极窄竞态残余观察，见 §7.4，不要求修复） |
| **放行建议** | **可进 T03**。🟠-1 建议在 T03 批次内闭环（修一行级代码，改动面极小）；🟡-1 允许延后到订阅消息功能实际排期时；🟡-2 记入验收单备注 |

---

## 1. 验收项 A：43 条接口对账（本批核心）

对账方法：从契约 §4 清单逐条提取（43 条，A~L 十二组），再以 `grep -rn "url:|'/[a-z]" manzhan-miniapp/services/` 提取全部 URL 字面量与 HTTP 方法（`request.get/post/put/del`），**双向比对**。

### 1.1 对账总表（43/43）

| # | 编号 | 契约方法+路径 | services 落点（方法+路径） | 结论 |
|---|---|---|---|---|
| 1 | C-001 | POST /api/auth/wx-login | auth.wxLogin → POST /auth/wx-login (skipAuth) | ✅ |
| 2 | C-002 | POST /api/auth/refresh | auth.refresh → POST /auth/refresh (skipAuth) | ✅ |
| 3 | C-003 | GET /api/user/profile | user.profile → GET /user/profile | ✅ |
| 4 | C-004 | PUT /api/user/profile | user.updateProfile → PUT /user/profile | ✅ |
| 5 | C-005 | GET /api/events | event.list → GET /events | ✅ |
| 6 | C-006 | GET /api/events/{id} | event.detail → GET /events/{id} | ✅ |
| 7 | C-007 | GET /api/events/{id}/sessions | event.sessions → GET /events/{id}/sessions | ✅ |
| 8 | C-008 | GET /api/events/{id}/ticket-types | event.ticketTypes → GET /events/{id}/ticket-types | ✅ |
| 9 | C-009 | POST /api/cart/items | cart.add → POST /cart/items | ✅ |
| 10 | C-010 | GET /api/cart | cart.list → GET /cart | ✅ |
| 11 | C-011 | PUT /api/cart/items/{id} | cart.update → PUT /cart/items/{id} | ✅ |
| 12 | C-012 | DELETE /api/cart/items/{id} | cart.remove → DELETE /cart/items/{id} | ✅ |
| 13 | C-013 | POST /api/orders（X-Idempotency-Key 必填） | order.createOrder → POST /orders + idemKey('order',24h) | ✅ |
| 14 | C-014 | GET /api/orders | order.list → GET /orders | ✅ |
| 15 | C-015 | GET /api/orders/summary | order.summary → GET /orders/summary | ✅ |
| 16 | C-016 | GET /api/orders/{id} | order.detail → GET /orders/{id} | ✅ |
| 17 | C-017 | POST /api/orders/{id}/cancel | order.cancel → POST /orders/{id}/cancel | ✅ |
| 18 | C-018 | POST /api/orders/{id}/pay | pay.pay → POST /orders/{id}/pay | ✅ |
| 19 | C-019 | POST /api/pay/notify | pay.notify() → **恒 reject**（无 URL，见 §6 偏差②） | ✅* |
| 20 | C-020 | GET /api/tickets | ticket.list → GET /tickets | ✅ |
| 21 | C-021 | GET /api/tickets/summary | ticket.summary → GET /tickets/summary | ✅ |
| 22 | C-022 | GET /api/tickets/{id} | ticket.detail → GET /tickets/{id} | ✅ |
| 23 | C-023 | GET /api/events/{id}/signup-items | signup.items → GET /events/{id}/signup-items | ✅ |
| 24 | C-024 | POST /api/signup-records（幂等） | signup.submit → POST /signup-records + idemKey('signup',10min) | ✅ |
| 25 | C-025 | GET /api/signup-records | signup.list → GET /signup-records | ✅ |
| 26 | C-026 | GET /api/signup-records/summary | signup.summary → GET /signup-records/summary | ✅ |
| 27 | C-027 | GET /api/signup-records/{id} | signup.detail → GET /signup-records/{id} | ✅ |
| 28 | C-028 | GET /api/realname | realname.list → GET /realname | ✅ |
| 29 | C-029 | POST /api/realname | realname.add → POST /realname（幂等键契约仅「建议」，未带，可接受） | ✅ |
| 30 | C-030 | DELETE /api/realname/{id} | realname.remove → DELETE /realname/{id} | ✅ |
| 31 | C-031 | GET /api/events/{id}/messages | message.list → GET /events/{id}/messages | ✅ |
| 32 | C-032 | POST /api/events/{id}/messages（幂等） | message.publish → POST /events/{id}/messages + idemKey('message',1h) | ✅ |
| 33 | C-033 | POST /api/orders/{id}/refund | refund.apply → POST /orders/{id}/refund | ✅ |
| 34 | C-034 | GET /api/refunds | refund.list → GET /refunds | ✅ |
| 35 | C-035 | GET /api/refunds/{id} | refund.detail → GET /refunds/{id} | ✅ |
| 36 | C-036 | GET /api/passes | pass.list → GET /passes | ✅ |
| 37 | C-037 | GET /api/passes/{id} | pass.detail → GET /passes/{id} | ✅ |
| 38 | C-038 | POST /api/pass-applies | pass.apply → POST /pass-applies | ✅ |
| 39 | C-039 | GET /api/pass-applies | pass.applies → GET /pass-applies | ✅ |
| 40 | C-040 | POST /api/transfers | transfer.initiate → POST /transfers | ✅ |
| 41 | C-041 | GET /api/transfers/{id} | transfer.detail → GET /transfers/{id} | ✅ |
| 42 | C-042 | POST /api/transfers/{id}/claim | transfer.claim → POST /transfers/{id}/claim | ✅ |
| 43 | C-043 | POST /api/files/upload（multipart） | file.upload → wx.uploadFile + `/api/files/upload`（豁免 request.js 合理：wx.uploadFile 不走 wx.request，鉴权头/幂等键/R<T> 解析口径一致，见 file.js L76-114） | ✅ |

**双向对账结果**：
- 契约有而 services 无：**仅 C-019**（已按约定以恒 reject 方法收口，见 §6 偏差②）；
- services 有而契约 §4 无（臆造）：**0 条**——services 中其余 19 个 URL 全部对应契约 §6 清单（见 §1.2）；
- URL/方法逐条核对：**42/42 全量核对通过**（超出任务要求的 15 条抽查，采用 grep 全量比对，覆盖全部 14 个 service 文件）。

### 1.2 §6 消费点对账（实际 19/20，声称口径核实）

工程师 commit message 声称覆盖「C-101~118/120」= 19 条。实测 services 落点：

| §6 编号 | 路径 | 落点 | 结论 |
|---|---|---|---|
| C-101 | GET /banners | event.js | ✅ |
| C-102 | GET /events/{id}/announcement | event.js | ✅ |
| C-103 | PUT /signup-records/{id} | signup.js | ✅ |
| C-104 | POST /signup-records/{id}/checkin | signup.js | ✅ |
| C-105 | PUT /user/signup-remind | user.js | ✅ |
| C-106 | GET /coupons | order.js | ✅ |
| C-107 | POST /redeem | order.js | ✅ |
| C-108 | POST /messages/{id}/report | message.js | ✅ |
| C-109 | GET /my/messages | message.js | ✅ |
| C-110 | POST /pass-applies/{id}/resubmit | pass.js | ✅ |
| C-111 | DELETE /transfers/{id} | transfer.js | ✅ |
| C-112 | GET /my/transfers | transfer.js | ✅ |
| C-113 | GET /orders/{id}/pay-status | pay.js | ✅ |
| C-114 | GET /cms/config | cms.js | ✅ |
| C-115 | GET /cms/agreement | cms.js | ✅ |
| C-116 | GET /dict/{code} | cms.js | ✅ |
| C-117 | POST /user/phone（P2） | user.js | ✅ |
| C-118 | POST /user/cancel（P2） | user.js | ✅ |
| C-120 | GET /events/{id}/venue-map（P2，待确认启用） | event.js | ✅ |
| **C-119** | **POST /api/subscribe/template（P2）** | **无** | 🟡-1 缺失 |

> 🟡-1：C-119（订阅消息模板 ID 下发）未实现，§6 覆盖 19/20。该条 P2 且消费方是 T05+ 的订阅消息功能，**不阻塞本批**；建议在订阅消息功能排期批补齐。（注：任务简报所传「§6 消费点 17 条」与实际 19 条不符，以本表实测为准。）

---

## 2. 验收项 B：fixture 字段一致性抽查

抽查 7 组（超出任务要求的 5 组）：auth / user / event / ticket / order(+pay+refund) / pass / realname，逐字段比对契约 §5 响应表：

| fixture | 对应接口 | 关键字段核对 | 漂移 |
|---|---|---|---|
| fixtures/auth.js wxLogin | C-001 | accessToken/refreshToken/expiresIn/tokenType/isNewUser/realnameVerified/userInfo{userId,userNo,nickname,avatarUrl} 全齐，类型一致 | 无 |
| fixtures/auth.js refresh | C-002 | 轮换双 token + expiresIn + tokenType（契约明确 refresh 响应无 userInfo/realnameVerified，fixture 正确未含） | 无 |
| fixtures/user.js profile/updateProfile | C-003/004 | 9 字段全齐（含 phoneMask/status/realnameCount/lastLoginAt） | 无 |
| fixtures/event.js list/detail/sessions/ticketTypes | C-005~008 | detail 21 字段含 byDay/signupItemCount/sessions 嵌套；ticketTypes list[] 21 字段含 limitPerOrder/limitPerIdcard/limitScope | 无 |
| fixtures/ticket.js list/summary/detail | C-020~022 | detail 含 qrToken/qrVersion/entryText/transferCount/transferId/qrAvailable；summary 六计数字段 | 无 |
| fixtures/order.js create/list/summary/detail/cancel/pay/refundApply/refundList/refundDetail | C-013~018/033~035 | detail 含 tickets[]/refundApplies[]/actions；pay 七字段与 wx.requestPayment 参数对齐；refundDetail.progressNodes 四节点形状一致 | 无 |
| fixtures/pass.js list/detail/apply/applies | C-036~039 | detail 含 qrToken/verifyCount/revokeReason/qrAvailable；apply 七字段 | 无 |

- 实测 mock.resolve('ticket.summary') 返回 `allCount===4` 与契约示例一致（stub 脚本 B5 断言）。
- mock.resolve 四场景 ok/empty/error/loading 行为齐全且可切换（stub 实测：ok 返回 fixture、empty 空分页、error reject ApiError、loading ≥700ms 延迟、缺省走 env.mockScene）。
- ⚠️ 非漂移备注：event.list fixture `pageSize:20`（契约示例为 10）——分页参数非契约字段口径，不算漂移。

---

## 3. 验收项 D：回归与纪律核对表

| # | 检查项 | 命令/证据 | 结论 |
|---|---|---|---|
| 1 | 40 个 .js 全部 `node --check` | 托管 Node v22.22.2，逐文件执行，0 报错 | ✅ |
| 2 | require 环可解析、无循环崩溃 | request.js L312 对 auth 为**惰性 require**（401 分支运行时才加载）；stub 实测 request→auth→request 全链路 55 断言无加载错误 | ✅ |
| 3 | pages 下 `utils/request` | grep 零命中 | ✅ |
| 4 | pages 下 `'/api` | grep 零命中 | ✅ |
| 5 | `ENV = ` | grep 零命中（全仓 js） | ✅ |
| 6 | `pages/mine` | grep 零命中 | ✅ |
| 7 | 页面无 wx.request | 仅 app.js(pingHealth,dev-only)/utils/request.js 两处真实调用；file.js/pay.js/fixtures 命中均为注释或 `wx.requestPayment` | ✅ |
| 8 | 无越界 components/ behaviors/ | 目录不存在；pages 下 mockScene 零命中（T03-05 预演看板未提前做） | ✅ |
| 9 | 提交范围 | `git show 76191de --name-only`：37 文件全部位于 manzhan-miniapp/，越界 0 个；docs/、后端模块未被动 | ✅ |
| 10 | 未 push | `git branch -vv` → `[origin/main: ahead 3]`（b44b3c4/b9c4b69/76191de 均未 push） | ✅ |
| 11 | T01 回归 | stub 实测：fen2yuan(5600)='56.00'、fen2yuan(32800)='328.00'、dateTime 非空、uuid 36 位×2 不等、emitter on/emit、messageOf(40110) 中文兜底且空码走兜底、env 三环境映射 develop→127.0.0.1:8080 / trial/release→HTTPS | ✅ |
| 12 | D-4R：codes.isForbidden 已删 | codes.js 仅存注释说明，函数已删，判定收口 ApiError.isForbidden() | ✅ |
| 13 | globalData 收敛 | app.js globalData 仅 env/session/redirectUrl 三字段 | ✅ |

---

## 4. 验收项 C：并发与状态机实测记录（stub 脚本 55 断言）

脚本：`%TEMP%/t02-verify/t02_smoke.js`（stub `wx.request`/storage/emitter 全局对象，异步响应模拟真实时序；用后已删）。

### 4.1 通过的实测（摘要）

| 场景 | 实测结果 |
|---|---|
| **C6-1 单飞**：过期 token + 并发 3 请求 | `/auth/refresh` **恰好 1 次**；3 业务请求全部 resolve；业务尝试恰 6 次（3×401 + 3×重放）；storage 双 token 轮换为 new-access/new-refresh；成功路径 0 次 auth:expired |
| **C7-1**：refresh 在途时第 4 个请求到达 | 第 4 请求正确挂起、共享同一次 refresh（仍仅 1 次）、随队重放成功 |
| **C7-2**：重放后新 token 仍 401 | refresh 1 次、业务请求恰 2 次（首 + 一次重放），**无无限循环**，最终 reject ApiError(isExpired) |
| **C8-1**：HTTP 401 + 空体 | `isExpired()===true` 且 `isNetworkError()===false`，httpStatus=401 透传（T02-01 硬性要求①） |
| **C8-2**：HTTP 429 + 空体 | `isRateLimited()===true` 且 `isExpired()===false`（要求②） |
| **C8-3**：非 JSON 502（HTML 体） | code=-2、文案「响应格式异常，请稍后重试」、isNetworkError=false（要求③） |
| **C8-4**：网络 fail | code=-1、isNetworkError=true，与 -2 严格区分（要求④） |
| **C8-5**：契约头 | X-Request-Id 36 位 / X-Client-Version=1.0.0 / X-Channel=MINIAPP / content-type;charset=UTF-8 全齐；X-Trace-Id 响应头优先存储（响应头优先于 body traceId 实测成立）；15s 超时常量核实（REQUEST_TIMEOUT=15000） |
| **C9-1 幂等键** | 同 scope 持有期内稳定；release 后新键；TTL 过期翻新；TTL 三档 24h/1h/10min 与后端窗口对齐 |
| **C9-2 下单链路**（注入 useMock=false 走真实分支） | 网络失败（-1）重试**复用同一 key**；成功释放后再下单生成**新 key**。message/signup 同构接线（代码走读核实 1h/10min） |
| **B5 mock 四场景** | ok/empty/error/loading 行为齐全可切换（见 §2） |

### 4.2 🔴→🟠 确证缺陷（本轮唯一实测 FAIL）

**🟠-1：refresh 失败（40014）时 `auth:expired` 触发次数 = 并发挂起请求数，而非 1 次**

- **复现**（stub 实测，C6-2）：storage 置过期 accessToken + refreshToken → 并发 3 个业务请求均 401 挂起 → stub `/auth/refresh` 返回 `HTTP 401 + code 40014`。
- **实测输出**：
  ```
  == C6-2 refresh 返回 40014 → auth:expired、tokens 清空、无死循环 ==
    PASS refresh 恰好 1 次
    PASS 双 token 已清空（storage API 口径）
    PASS auth:expired 有广播
      [观测] auth:expired 触发次数 = 3（挂起请求数=3）
    PASS 3 个请求均 reject ApiError
  ```
- **根因**（request.js L318-326）：外层 rejection handler 对**每个挂起的调用方各自执行** `clearTokens() + emitter.emit('auth:expired')`；单飞只保证了 refresh 请求本身唯一，没有保证失败副作用的唯一。
- **影响**：app.js 的 `auth:expired` 出口**无节流**——并发 N 个请求过期会连弹 N 次「登录状态已失效」toast + 连调 N 次 `wx.switchTab`（首页）。功能不中断、无死循环，属并发 UX 缺陷。
- **建议修法**（T03 批内闭环）：把 `clearTokens()+emit('auth:expired')` 从 request.js 的 per-caller handler **下沉到 auth.refresh() 自身的 rejection 分支**（`refreshInFlight` 的失败回调天然只执行一次），per-caller 只 rethrow；或最低成本在 app.js 的 `auth:expired` 订阅处加与 `rate:limited` 同款节流。

### 4.3 🟡 观察项（不阻塞）

- **🟡-2**：`useMock=true`（默认）时 order/message/signup 的幂等键分支**完全不执行**（mock.resolve 在 idgen 之前短路）——T02-05 的验收只能在 `useMock=false` 后真机/联调环境完成。本报告 §4.1 C9-2 已通过注入 fake env 提前代验通过，建议在验收单注明「幂等链路真机复验待 useMock 关闭」。
- 备注（非缺陷）：pay.notify() 恒 reject 用的是原生 Error 而非 ApiError——语义可接受（防误用哨兵，非业务错误），注释完备。

---

## 5. 工程师偏差评估

| # | 偏差 | 独立核验 | 结论 |
|---|---|---|---|
| ① | 改动 pages/user/index.js 与 pages/index/index.js | `git show 76191de -- manzhan-miniapp/pages/` 全量 diff 审阅：index.js 仅 1 行注释措辞（`utils/request.js`→`统一网络层`）；user/index.js 仅 require 由 `getAccessToken` 换为 `services/auth`（`hasToken: auth.getSession().hasToken`，其内部实现即 `!!getAccessToken()`，行为等价）+ 1 行纪律注释。**无任何业务逻辑变更**，且恰好是「页面禁止直接依赖网络层」纪律的自我修正 | ✅ 合理 |
| ② | C-019 `/pay/notify` 无 URL 恒 reject | pay.js L39-41：`notify()` 恒 `Promise.reject(new Error('API-C-019 为微信服务端回调接口，前端禁止调用'))`，注释完备。该接口是微信服务端→后端的回调（APIv3 验签、免 JWT、响应非 R<T> 结构），前端本无可调用场景；保留空方法仅为 43 条对账完整性且防误用 | ✅ 合理 |

---

## 6. 最终放行建议

**放行：可进 T03。** 依据：

1. 43 条 P0 契约对账 42 实接 + 1 恒 reject 收口，零臆造零遗漏（除 C-119 P2 观察项）；
2. 本批最高风险面（单飞队列 / 401 重放 / token 轮换 / 幂等键生命周期 / ApiError 双通道判定）全部 stub 实测通过，55/55 断言（唯一 FAIL 已定性为 🟠-1 并给出修法）；
3. T01 功能零回归，四条 grep 纪律 + 无越界 + 未 push 全部核实。

**必须闭环事项（按时点标注）**：

| 事项 | 时点 |
|---|---|
| 🟠-1 auth:expired 并发重复 emit（修法见 §4.2） | **T03 批内**（改动一行级，且 T03-04 登录拦截 behaviors 会消费该事件，晚修代价高） |
| 🟡-2 幂等链路真机复验（useMock=false 后） | T05/T06 联调批 |
| 🟡-1 C-119 subscribe/template 补齐 | 订阅消息功能排期批 |

> 复验证据链：临时 stub 脚本与全部中间产物已按「只读验证」纪律删除；本报告为唯一落盘产物。

---

## 7. 第 2 轮回归（🟠-1 修复 `5fc0733`，2026-10-07）

> 修复提交：`5fc0733`（仅 2 文件：`services/auth.js` +15、`utils/request.js` +50/-13；越界 0 个）。复验方法同第 1 轮：只读 + stub 实测（22 项断言，脚本用后已删）。

### 7.1 修复生效实测（原缺陷场景）

| 场景 | 实测输出 | 结论 |
|---|---|---|
| **R2-1**（第 1 轮 C6-2 原样重跑）：并发 3 请求 + refresh 40014 | refresh 恰 1 次；**auth:expired 恰好 1 次（原为 3）**；双 token 已清；session 快照已清；3 请求均 reject isExpired ApiError；无死循环 | ✅ 修复生效 |
| **R2-3** 单请求 401 + refresh 40014 | emit 1 次 | ✅ |
| **R2-2** 回归不破坏：并发 3 + refresh 成功 | 3 请求全部成功、emit **0 次**、双 token 轮换写回 | ✅ |

### 7.2 工程师自加兜底（emitAuthExpiredOnce，800ms 同波去重）评估与实测

设计评估：**正确**。去重只挂在 request.js 的两个「直连 401/40014」分支（不经 refresh 的路径，如未登录直连、重放后仍 401、skipAuth 例外），语义是「同一波并发失败折叠为 1 次广播」；续期链路（401→refresh 失败）的广播在 auth.refresh() 单飞失败回调中，天然一次且**不走**该去重（注释明确互斥，无重复计数风险）。跨波语义：上次 emit 后 800ms 内折叠、超窗后正常再触发——实测：

| 场景 | 实测 | 结论 |
|---|---|---|
| **R2-4** 并发 3 直连 401（无 refreshToken） | 折叠为 1 次 | ✅ |
| **R2-5** 同波折叠 + 跨波触发 | 波 1 emit → +50ms 波 2 折叠（仍 1 次）→ +870ms 波 3 正常 emit（共 2 次） | ✅ 窗口语义符合「同波去重」预期 |
| **R2-6** 并发 3 直连业务码 40014（HTTP 200 + code 40014） | 折叠为 1 次 | ✅ |

### 7.3 副作用下沉根因验证 + 行为变化确认 + 导出比对

| 项 | 核验 | 结论 |
|---|---|---|
| per-caller handler 零副作用 | diff + 源码走读：request.js 外层 rejection 回调现仅做「ApiError 语义转译 + rethrow」，`clearTokens/emit` 已全部移入 auth.refresh() 单飞失败回调（该回调挂在共享 Promise 上，天然恰好执行一次） | ✅ 与第 1 轮报告 §4.2 建议修法一致 |
| **行为变化**：refresh 失败额外清 session 快照 | 实测 R2-1：session 置入脏数据后 refresh 40014 → 快照被清。**判断：可接受且更正确**——refreshToken 已失效即会话终局，残留快照会让「我的」页等消费方（getSession）读到假登录态，与 logout() 行为对齐消除两套口径 | ✅ 认可 |
| 导出键逐个比对 | git 跨提交 diff + 运行时 `Object.keys()` 双重比对：request.js 10 键、auth.js 5 键完全不变 | ✅ |
| 常规回归 | 40 个 .js `node --check` 全过；四条 grep 纪律零命中；T01 抽查（fen2yuan/messageOf(40110)/uuid）正常；`git branch -vv` → `ahead 4` 未 push；`5fc0733` 仅含 2 个 miniapp 文件 | ✅ |

### 7.4 新增 🟡 残余观察（记录，不要求修复）

- **🟡-3**：去重窗口只覆盖直连分支，auth.refresh() 失败回调的 emit 不查询 `lastExpiredEmitAt`。理论上存在极窄竞态：请求 A 触发续期失败广播后的 800ms 内，若请求 B 恰在 tokens 被清前后走直连分支，可能出现 2 次广播。两波语义上本就是两次独立的会话失效判定，且窗口极难命中（需同一事件循环内混布两条路径），**评估为可接受残余，不阻塞**；若追求绝对一致，可让 app.js 的 `auth:expired` 订阅端做同款节流（一行）。

### 7.5 第 2 轮最终结论

**PASS —— T02 收口，放行 T03。**

| 缺陷计数变化 | 第 1 轮 | 第 2 轮 |
|---|---|---|
| 🔴 | 0 | 0 |
| 🟠 | 1（auth:expired 连发 N 次） | **0（已修复闭环）** |
| 🟡 | 2 | 3（+🟡-3 残余观察，不要求修复） |

遗留事项台账：🟡-1（C-119，订阅消息排期批）、🟡-2（幂等链路真机复验，useMock=false 后）、🟡-3（可选：app.js 订阅端节流，不强制）。
