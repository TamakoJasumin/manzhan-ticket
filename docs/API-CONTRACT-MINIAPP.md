# 漫展票务系统 微信小程序 C 端接口契约文档（API-CONTRACT-MINIAPP）

> 🔴 **本文是「契约基线」，不是现状报告。**
> **现状（2026-10-14 复核）**：§4 的 43 条 **P0 全数落地（100%）**；§6 的 20 条 P1/P2
> **16 条已落地（48 → 64 端点），编译 + 冒烟已通过**（health / doc.html / pay-notify 全绿）；
> **逐域真实回归仍未跑**（见 [`MINIAPP-LAUNCH-ROADMAP.md`](MINIAPP-LAUNCH-ROADMAP.md) 批次 1）。
> 端点层口径 **62 / 63**（唯一未匹配 `API-C-114` 为 `?group=xxx` 查询串造成的比对假阴性，端点实存）。
> 小程序前端**真实可用完成度 62%**（见 [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md)）。
> → 后端实测数据见 [`PROJECT-COMPLETENESS-AUDIT-2026-10-12.md`](PROJECT-COMPLETENESS-AUDIT-2026-10-12.md)（文首含 2026-10-14 复核块）
>
> **本文与现状的已知差异（2026-10-14 复核）**：
>
> **① §6的 20 条 P1/P2，16 条已落地**（编译/冒烟已过，逐域回归验证前不得计入可用完成度）
>
> | 优先级 | 状态 | 编号 |
> |---|---:|---|
> | P1 | **12 条已落地** | `API-C-102/103/104/105/106/107/108/109/110/111/112/116` |
> | P2 | **4 条已落地** | `API-C-117/118/119/120` |
> | **P0** | **0** | ✅ §4 的 43 条（P0 31 + P1★ 12）全部落地 |
>
> **② 文档数字巧合警告（必须先读）**
> §4 登记 **43** 条P0 与代码侧**47** 个方法级 mapping **不是同一个数**，历史上曾同为 43（v2.0 时点）——
> **那正是巧合**。且「代码有 47 个」**不可反推**「契约 43 条已100% 覆盖」，也不可反推「实现超契约」。
> 契约与代码**从未逐条对齐**，需要时须按 `(HTTP方法, 路径)` 双向差集实测。
>
> **③ 前端尚未联调**
> 后端接口存在 ≠ 前端可用。61 处 `mock.resolve` 分支 + 1493 行 fixtures 一行未回收，
> **逐域真实后端回归从未跑过**，支付链路结构性降级（演示档跳过 `wx.requestPayment`）。
>
> **④ 支付相关（SDK 已接入，真实起调待商户号）**
> `API-C-114/115`（`/api/cms/**`）已落地，B2 阻塞清零 ✅。
> `WxPayProviderReal` 四方法已全部实现（`wechatpay-java` 0.2.17，2026-10-14），`PayNotifyController` 验签链路已通；
> **真实验签与真实退款尚未实测**（商户号材料未到位）。不安全默认值已拆除：
> `WxPayProviderStartupGuard` 对空白/非法值/生产类 profile+stub 拒绝启动（stub 档 `verifyNotify` 恒 true 仅存于本地显式声明场景）。
>
> ---
>
> 版本：**v1.0** ｜ 日期：2026-09-28 ｜ 项目代号：`manzhan_ticket` ｜ 服务：`manzhan-api-c`
> 定位：本文件是 C 端前后端**并行开发**的唯一接口依据；前端按本文构造请求、后端按本文实现契约。

---

## 1. 文档信息

| 项 | 内容 |
|---|---|
| 文档名称 | 漫展票务系统 微信小程序 C 端接口契约文档 |
| 版本 | **v1.0** |
| 日期 | 2026-09-28 |
| 语言 | 中文 |
| 对应服务 | `manzhan-api-c`（Spring Boot 3 独立进程） |
| 服务端口 | **8080**（仅监听 `127.0.0.1`，经 Nginx 对外） |
| 接口前缀 | `/api/**`（**不含** `/api/admin/**`，后者由 `manzhan-api-admin` 承载） |
| 上游文档 | `PRD.md`（C 端需求，编号 SYS/TIC/SIG/ME）、`PRD-admin.md`、`ARCHITECTURE.md`（双应用部署与鉴权双体系）、`DATA-MODEL.md`（33 表字段级定义 + 枚举字典，**字段命名唯一来源**）、`BUSINESS-RULES.md`（7 状态机 + 业务规则 + 校验规则，**规则编号唯一来源**） |
| 下游产物 | 小程序端请求封装、后端 Controller / DTO、Knife4j 接口定义、接口测试用例 |
| 技术栈 | Java 21 + Spring Boot 3.5 + MyBatis-Plus + MySQL 8 + Redis + Spring Security + JWT + Knife4j |
| 取值范围 | 仅覆盖 C 端（微信小程序）接口；管理端接口见 `API-CONTRACT-ADMIN.md` |

### 1.1 本期硬约束（接口层必须遵守）

| # | 约束 | 接口层体现 |
|---|---|---|
| 1 | 单体主办方自营，无多租户 | 所有接口无 `tenantId` 参数 |
| 2 | 购票与入场强制实名 | 下单/支付/申请退票/发起转让/领取转让/通行证申请均要求已实名 |
| 3 | 留言板纯社区展示，禁止交易内容 | 发布留言前敏感词拦截（`BR-MSG-001~003`） |
| 4 | 通行证 `pass.type` 七值（STAFF / EXHIBITOR / PARTNER / GUEST / PRESS / COSER_FREE / OFFICIAL_PHOTOGRAPHER），全部类型**免门票**，**不可转让** | 无通行证转让接口；转让接口仅接受 `ticket` |
| 5 | 多次入场是 VIP 票种特权 | 票券详情返回 `usedCount` / `entryLimit` |
| 6 | 退款不支持自助退票 | C 端仅 `POST /api/orders/{id}/refund` 提交申请；**无退款执行/审批接口** |
| 7 | **本期不做积分** | 全文**无** `/api/points/**`、积分账户、积分流水 |
| 8 | 本期不做黑卡会员 | 无会员等级接口 |
| 9 | 全新自建，不做实体票认证 | 无实体票认证接口 |
| 10 | C 端底部导航 3 项：购票 / 报名 / 我的 | 无独立积分 Tab 接口 |
| 11 | C 端原生小程序 | 全部接口返回 JSON，无 SSR |

---

## 2. 通用约定

### 2.1 环境与地址

| 项 | dev | prod |
|---|---|---|
| BaseURL | `http://127.0.0.1:8080` | `https://api.manzhan.example.com` |
| 路径前缀 | `/api` | `/api` |
| Knife4j 文档 | `http://127.0.0.1:8080/doc.html` | **生产环境关闭** |
| 健康检查 | `/actuator/health`（仅本机） | 同左 |

| 通用项 | 约定 |
|---|---|
| 字符集 | UTF-8（`Content-Type: application/json;charset=UTF-8`） |
| 请求方法 | GET（查询）/ POST（创建、动作）/ PUT（更新）/ DELETE（删除） |
| 时间格式 | `yyyy-MM-dd HH:mm:ss`，时区固定 **GMT+8（Asia/Shanghai）**；`DATE` 类型字段格式 `yyyy-MM-dd` |
| **金额格式** | **一律整数「分」**（`BIGINT`），字段名以 `Amount` 结尾；前端展示层自行 `/100` 保留 2 位小数，**接口不得传「元」或小数** |
| 布尔格式 | 接口层统一 `true` / `false`（DB 层 `TINYINT(1)` 0/1） |
| Long 精度 | 所有 ID 类字段（雪花 ID）后端序列化为 **字符串**，前端按 `string` 处理，避免 JS 精度丢失 |
| 空值 | 可选字段无值时返回 `null`，不返回空字符串 |
| 时区计算 | 所有业务时间以服务端时钟为准，**不信任客户端传入时间** |

### 2.2 鉴权方式

| 项 | 约定 |
|---|---|
| 登录换取 | `POST /api/auth/wx-login`（微信 `code` → `openid` → 签发 JWT） |
| 传递方式 | 请求头 `Authorization: Bearer <accessToken>` |
| 令牌类型 | JWT，签名密钥 `jwt.c.secret`（管理端 `jwt.admin.secret` 与之不同，令牌互不通用） |
| Claims | `userId`（`user.id`）、`openid`、`iat`、`exp`、`jti`、`typ`（`ACCESS` / `REFRESH`） |
| accessToken 有效期 | **2 小时**（可配置，`jwt.c.access-ttl`） |
| refreshToken 有效期 | **30 天**（可配置，`jwt.c.refresh-ttl`；**待业务确认**） |
| 刷新策略 | accessToken 过期 → `POST /api/auth/refresh` 静默续期；refreshToken 失效 → 前端引导重新登录 |
| 会话缓存 | Redis `c:session:{userId}`，登出/封禁时失效（封禁即时生效） |
| 鉴权失败 | 统一返回 HTTP `401` + 业务码 `40001` |

**免登录白名单（`permitAll`）**

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/auth/wx-login` | 微信登录 |
| POST | `/api/auth/refresh` | 刷新令牌 |
| POST | `/api/pay/notify` | 微信支付回调（**另走验签，不走 JWT**） |
| GET | `/api/events` | 活动列表（游客可见） |
| GET | `/api/events/{id}` | 活动详情（游客可见） |
| GET | `/api/events/{id}/sessions` | 场次列表（游客可见） |
| GET | `/api/events/{id}/ticket-types` | 票种列表（游客可见） |
| GET | `/api/events/{id}/signup-items` | 报名项目列表（游客可见） |
| GET | `/api/events/{id}/messages` | 留言列表（游客可见） |
| GET | `/api/banners` | Banner（P1） |
| GET | `/api/cms/**` | 协议/客服/公告配置（P1） |

> 其余全部接口**必须登录**；标注「需实名」的接口在登录基础上校验 `user.realname_verified = 1` 且存在 `realname.verify_status = VERIFIED` 记录。

### 2.3 统一响应体

```json
{
  "code": 0,
  "message": "success",
  "data": {},
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `code` | int | 业务状态码。`0` = 成功；非 0 = 业务失败，取值见第 3 章 |
| `message` | string | 用户可见提示文案（成功固定 `success`；失败为可直接 Toast 的中文文案） |
| `data` | object / array / null | 业务数据；无数据返回 `null`（**不省略字段**） |
| `traceId` | string | 服务端生成的链路追踪 ID，同时通过响应头 `X-Trace-Id` 返回，排障时提供给客服 |

**约定**
- HTTP 状态码与业务码解耦：业务失败默认 HTTP `200` + 非 0 业务码；仅**鉴权失败**返回 `401`、**越权**返回 `403`、**限流**返回 `429`、**系统异常**返回 `500`。
- 前端判定标准：**只认 `code`**；`code === 0` 为成功，否则取 `message` 提示。
- 成功码：`0`。参数校验失败统一 `40002`。

### 2.4 分页约定

**请求参数（Query / Body 通用）**

| 参数名 | 类型 | 必填 | 默认值 | 说明 |
|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | 页码，从 1 开始 |
| `pageSize` | int | 否 | 20 | 每页条数，**最大 100**，超过则取 100 |

**响应结构（`data` 内）**

```json
{
  "list": [],
  "total": 137,
  "pageNum": 1,
  "pageSize": 20,
  "hasNext": true
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `list` | array | 当前页数据列表 |
| `total` | long | 总条数 |
| `pageNum` | int | 当前页码 |
| `pageSize` | int | 每页条数 |
| `hasNext` | boolean | 是否还有下一页（`pageNum * pageSize < total`） |

> 列表统一 `created_at DESC, id DESC` 排序；票种标签按 `sort` 升序。底部无更多数据时 `hasNext = false`，对应 PRD「没有更多活动啦~」占位。

### 2.5 幂等约定

| 接口 | 幂等键 | 实现 |
|---|---|---|
| `POST /api/orders` 创建订单 | Header `X-Idempotency-Key`（客户端 UUID） | Redis `c:idem:order:{userId}:{key}`，TTL 24h，命中直接返回首次订单 |
| `POST /api/orders/{id}/pay` 发起支付 | 订单 `order_no` | 同一订单重复调用返回缓存的 `prepay_id` 与支付参数；已 `PAID` 直接返回 `40202` |
| `POST /api/pay/notify` 支付回调 | 微信 `transaction_id` | 唯一键 `uk_payment_transaction_id` 去重（`BR-PAY-003`），重复回调直接返回成功 |
| `POST /api/events/{id}/messages` 发布留言 | Header `X-Idempotency-Key` | Redis `c:idem:msg:{userId}:{key}` TTL 1h + 内容 1 小时内去重（`BR-MSG-004`） |
| `POST /api/signup-records` 提交报名 | Header `X-Idempotency-Key` | Redis `c:idem:signup:{userId}:{key}` TTL 10min + 非终态唯一（`BR-SIG-006`） |
| `POST /api/orders/{id}/refund` 退票申请 | 订单 `order_id` | 同一订单同一时刻最多 1 条非终态申请（`BR-VAL-030`），重复提交返回既有申请单 |
| `POST /api/transfers` 发起转让 | 凭证 ID（`ticketId`） | 同一凭证同时最多 1 条 `PENDING` 转让单 |
| `POST /api/transfers/{id}/claim` 领取转让 | 转让单 ID | 分布式锁 `biz:lock:transfer:claim:{transferId}`（`BR-MSG-012`） |
| `POST /api/pass-applies` 通行证申请 | 用户 + 活动 + 类型 | 同活动同类型仅允许 1 条非终态申请（`BR-PASS-002`） |
| `POST /api/files/upload` 文件上传 | Header `X-Idempotency-Key`（可选） | 按文件 SHA-256 去重，重复返回同一 URL |

### 2.6 限流约定

| 接口/场景 | 限流维度 | 阈值（默认，可配置） |
|---|---|---|
| `POST /api/orders` | 用户 | 10 次 / 分钟 |
| `POST /api/orders/{id}/pay` | 用户 | 10 次 / 分钟 |
| `POST /api/auth/wx-login` | IP | 20 次 / 分钟 |
| `POST /api/events/{id}/messages` | 用户 + 活动 | 5 分钟 3 条（`BR-MSG-004`） |
| `POST /api/realname` | 用户 | 10 次 / 小时 |
| `POST /api/files/upload` | 用户 | 30 次 / 小时 |
| 其余读接口 | 用户 / IP | 120 次 / 分钟 |

> 触发限流返回 HTTP `429` + 业务码 `40004`；实现用 Redis 令牌桶，key 前缀 `c:limit:`。

### 2.7 埋点 / 追踪头

| 方向 | Header | 必填 | 说明 |
|---|---|---|---|
| 请求 | `X-Request-Id` | 是 | 客户端生成的请求唯一 ID（UUID），服务端透传并写入日志 |
| 请求 | `X-Client-Version` | 是 | 小程序版本号，如 `1.0.0` |
| 请求 | `X-Channel` | 否 | 固定 `MINIAPP`（默认） |
| 请求 | `X-Device-Id` | 否 | 设备标识（用于风控，非实名） |
| 响应 | `X-Trace-Id` | 是 | 服务端链路 ID（与响应体 `traceId` 一致） |

---

## 3. 统一错误码总表

> 错误码沿用 `BUSINESS-RULES.md` 第 5 章分段规则：`400xx` 通用/鉴权、`401xx` 实名、`402xx` 订单、`403xx` 库存、`404xx` 支付、`405xx` 核销（管理端）、`406xx` 退款、`407xx` 报名、`408xx` 留言/转让、`409xx` 通行证、`410xx` 活动/票种、`411xx` 营销。
> 「HTTP 状态」列为该业务码对应的 HTTP 状态码；提示文案为**用户可见的实际文案**（`{n}` 为运行时替换变量）。

### 3.1 通用

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `0` | 200 | success | 成功 | — |
| `40000` | 500 | 系统繁忙，请稍后重试 | 未捕获异常 / DB 异常 / Redis 异常 | — |
| `40002` | 400 | 参数不合法 | 请求参数非空 / 类型 / 长度校验失败 | `BR-VAL-002` |
| `40004` | 429 | 操作过于频繁，请稍后再试 | 触发限流 | — |
| `40005` | 200 | 请求重复提交，请勿重复操作 | 幂等键命中且首次请求仍在处理中 | — |
| `40006` | 200 | 文件上传失败，请重试 | OSS/MinIO 上传异常 | — |

> **变更说明（2026-10-01 拍板）**：C 端沿用共享 `GlobalExceptionHandler`，Bean Validation
> 参数校验失败统一返回 **HTTP 400**（与管理端口径一致）；业务层显式
> `throw new BizException(40002, ...)`（int 构造）仍为 HTTP 200。

### 3.2 鉴权与用户

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `40001` | 401 | 登录已过期，请重新登录 | JWT 缺失 / 过期 / 签名失败 / 会话已失效 | `BR-VAL-001` |
| `40003` | 403 | 无权访问该资源 | 资源归属校验失败（访问他人订单/票券/报名） | `BR-VAL-003` |
| `40011` | 200 | 微信登录失败，请重试 | `code2session` 调用失败 / code 无效 | SYS-001 |
| `40012` | 200 | 账号已被限制，请联系客服 | `user.status = BANNED` | `BR-BUY-015` |
| `40013` | 200 | 账号已注销 | `user.status = CANCELLED` | — |
| `40014` | 401 | 登录状态已失效，请重新登录 | refreshToken 无效 / 过期 / 已使用 | SYS-001 |
| `40015` | 200 | 昵称或头像不合法 | 资料更新字段校验失败 | SYS-002 |

### 3.3 活动与票务（活动 / 场次 / 票种 / 购物车 / 库存）

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `41001` | 200 | 该票种暂未开售，开售时间 {time} | `now < ticket_type.sale_start_time` | `BR-BUY-006` / `BR-VAL-008` |
| `41002` | 200 | 该活动已下架，无法购买 | `event.status != ON_SALE` | `BR-BUY-007` / `BR-VAL-010` |
| `41003` | 200 | 该票种已停止售卖 | 超过 `sale_end_time` 或 `status = OFF_SHELF` | `BR-BUY-006` |
| `41004` | 200 | 该活动已结束，无法购买 | `event.status = FINISHED` | `BR-BUY-007` |
| `41005` | 200 | 该活动不存在或已下架 | 活动不存在 / 非 `ON_SALE` 且非本人历史订单 | 3.5 活动状态机 |
| `41006` | 200 | 该票种不存在或不可售 | 票种不存在 / `status = DRAFT` | ADM-D02 |
| `41007` | 200 | 该场次门票已售罄 | 场次容量已满 | `BR-BUY-009` |
| `41008` | 200 | 该场次暂不可用 | `event_session.status = DISABLED` | ADM-C04 |
| `41009` | 200 | 不同活动的门票请分开下单 | 一个订单跨多个活动 | `BR-BUY-013` |
| `41010` | 200 | 该票种已失效，无法结算 | 购物车项 `status = INVALID` | `BR-BUY-011` |
| `41011` | 200 | 所选票种均已失效，请重新选择 | 购物车内全部项失效 | `BR-BUY-011` |
| `41012` | 200 | 购物车记录不存在 | `cart_item` 不存在 / 归属他人 | `BR-VAL-003` |
| `40301` | 200 | 该票种已售罄 | 加购时可售库存为 0 | `BR-VAL-009` / `BR-STK-010` |
| `40302` | 200 | 当前票种库存不足，请选择其他票种 | Redis 预扣失败 | `BR-STK-001` / `BR-VAL-016` |
| `40303` | 200 | {票种名} 库存不足，已自动移除，其余票种可继续下单 | 购物车部分项预扣失败 | `BR-BUY-012` |

> 管理端/核销端专用（`404xx` 以外）：`405xx` 核销、`40303`/`40304` 库存调整、`41011`~`41012` 管理端配置类校验不在 C 端契约范围，详见 `API-CONTRACT-ADMIN.md`。

### 3.4 订单与支付

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `40201` | 200 | 订单已关闭，无法支付 | 对 `CLOSED` 订单发起支付 | 3.1.3 |
| `40202` | 200 | 该订单已完成支付 | 对 `PAID` 订单重复支付 | `BR-PAY-003` |
| `40204` | 200 | 该订单已完成退款 | 对 `REFUNDED` 订单发起支付 | 3.1.3 |
| `40205` | 200 | 订单状态不支持该操作 | 非法状态流转 | `C4` 订单状态机不可逆 |
| `40211` | 200 | 该证件号已购买过本场次门票，超出限购数量（限购 {n} 张） | 按身份证限购超限 | `BR-BUY-002` / `BR-RN-006` / `BR-VAL-012` |
| `40212` | 200 | 单笔订单最多购买 {n} 张门票 | 每单上限超限 | `BR-BUY-003` / `BR-VAL-013` |
| `40213` | 200 | 请选择要购买的场次日期 | 按天购票未传 `sessionId` | `BR-BUY-008` / `BR-VAL-014` |
| `40213` | 200 | 所选票种不适用于该场次日期 | 票种与场次不匹配 | `BR-BUY-008` |
| `40214` | 200 | 请为每张门票选择入场人实名信息 | 票券未绑定 `realnameId` | `BR-BUY-014` / `BR-VAL-015` |
| `40215` | 200 | 账号已被限制交易，请联系客服 | 封禁用户下单 | `BR-BUY-015` / `BR-VAL-017` |
| `40216` | 200 | 订单不存在或无权访问 | 订单不存在 / 归属他人 | `BR-VAL-003` |
| `40217` | 200 | 订单已超时，请重新下单 | 支付时已过 `expire_time` | `BR-PAY-001` |
| `40218` | 200 | 该证件在本场次已购买过同类门票，无法重复购买 | 命中数据库唯一约束 `uk_ticket_identity`（同一证件 + 同一场次 + 同一票种类别已存在有效票） | `BR-BUY-002` / `BR-BUY-014` / `BR-RN-014` |
| `40401` | 200 | 订单已关闭，无法支付 | 支付前置校验失败（同 `40201`） | `BR-PAY-001` / `BR-VAL-018` |
| `40402` | 500 | 支付回调验签失败 | 微信回调验签不通过 | `BR-PAY-004` / `BR-VAL-019` |
| `40403` | 500 | 支付金额不一致 | 回调金额 ≠ `order.pay_amount` | `BR-PAY-002` / `BR-VAL-020` |
| `40404` | 200 | 微信下单失败，请稍后重试 | 微信统一下单 API 异常 | TIC-010 |
| `40405` | 200 | 支付结果处理中，请稍后查看 | 主动查单未终态 | `BR-PAY-006` |

### 3.5 退款（申请与进度查询）

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `40601` | 200 | 活动已开始，门票不支持退款 | `now > session.start_time` | `BR-REF-004` / `BR-VAL-029` |
| `40602` | 200 | 已超过退票截止时间（活动开始前 {n} 小时），无法申请退票 | 超过 `refund.deadline_hours` | `BR-REF-005` / `BR-VAL-029` |
| `40603` | 200 | 该门票已失效，无法申请退票 | 票券 `status = EXPIRED` | `BR-REF-006` / `BR-VAL-029` |
| `40604` | 200 | 您已提交过退票申请，请勿重复提交 | 存在非终态退款申请 | `BR-VAL-030` |
| `40605` | 200 | 该订单当前状态不支持申请退票 | 订单非 `PAID` | `BR-REF-002` |
| `40606` | 200 | 已核销的门票不支持退款 | 申请含 `USED` 票券且全部不可退 | `BR-REF-003` |
| `40607` | 200 | 退款申请不存在或无权访问 | 越权访问退款单 | `BR-VAL-003` |
| `40608` | 200 | 该票券正在转让中，暂不可申请退款 | 票券 `status = TRANSFERRING` | `BR-REF-002` |

### 3.6 报名

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `40701` | 200 | 您已完成签到，不可重复签到 | 重复签到 | `BR-SIG-010` / `BR-VAL-039` |
| `40702` | 200 | 该报名未通过，无法重新提交 | `REJECTED` 记录重新提交 | 3.4.3 |
| `40703` | 200 | 已超过重新提交次数上限（{n} 次），请联系主办方 | `return_count >= signup.max_resubmit` | `BR-SIG-008` / `BR-VAL-038` |
| `40704` | 200 | 报名已结束，无法提交 | 超出报名窗口 | `BR-SIG-001` / `BR-VAL-034` |
| `40704` | 200 | 报名尚未开始 | 早于 `signup_start_time` | `BR-SIG-001` |
| `40705` | 200 | 该报名已退回，等待用户重新提交 | 管理端重复审核 | 3.4.3 |
| `40706` | 200 | 该报名项目已结束 | `signup_item.status` 为 `CLOSED`/`FINISHED` | `BR-SIG-002` |
| `40707` | 200 | 该报名名额已满 | `quota` 已满 | `BR-SIG-003` |
| `40711` | 200 | 请完整填写报名信息 | 必填字段缺失 | `BR-SIG-004` / `BR-VAL-035` |
| `40712` | 200 | 文件大小不得超过 {n}MB | 附件超限 | `BR-SIG-005` / `BR-VAL-036` |
| `40712` | 200 | 仅支持 jpg/png/pdf 格式 | 附件格式非法 | `BR-SIG-005` |
| `40713` | 200 | 您已报名该项目，请勿重复提交 | 存在非终态报名记录 | `BR-SIG-006` / `BR-VAL-037` |
| `40714` | 200 | 报名记录不存在或无权访问 | 越权访问报名记录 | `BR-VAL-003` |

### 3.7 实名

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `40101` | 200 | 身份证号格式不正确，请检查后重新输入 | 格式 / 校验位不符 | `BR-RN-002` / `BR-VAL-004` |
| `40102` | 200 | 该证件号已被其他账号绑定，请勿重复实名 | 证件号全局唯一冲突 | `BR-RN-004` / `BR-VAL-005` |
| `40103` | 200 | 实名信息最多添加 {n} 条 | 实名数量超上限 | `BR-RN-005` / `BR-VAL-006` |
| `40104` | 200 | 该实名已用于购票，不可删除 | 实名已被订单引用 | `BR-RN-012` / `BR-VAL-007` |
| `40105` | 200 | 请输入真实的姓名 | 姓名格式不符 | `BR-RN-003` |
| `40106` | 200 | 暂仅支持中华人民共和国居民身份证 | 证件类型非 `ID_CARD` | `BR-RN-001` |
| `40110` | 200 | 购票需完成实名认证，请先完成实名登记 | 未完成实名即下单/支付/申请退款等 | `BR-BUY-001` / `BR-VAL-011` |
| `40111` | 200 | 实名信息不存在或无权访问 | 越权访问实名记录 | `BR-VAL-003` |

### 3.8 留言与转让

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `40801` | 200 | 留言包含违规内容（涉及票务交易），请修改后再发布 | 命中敏感词且策略为 `REJECT` | `BR-MSG-001~003` / `BR-VAL-040` |
| `40802` | 200 | 留言过于频繁，请稍后再试 | 触发留言频率限制 | `BR-MSG-004` / `BR-VAL-041` |
| `40802` | 200 | 请勿重复发布相同内容 | 内容 1 小时内重复 | `BR-MSG-004` |
| `40803` | 200 | 账号已被限制，暂无法发布留言 | `user.status = BANNED` | `BR-MSG-008` / `BR-VAL-042` |
| `40804` | 200 | 留言内容长度需在 1-1000 字之间 | 内容长度越界 | — |
| `40805` | 200 | 该活动已结束，留言板已关闭 | 活动 `FINISHED` 后发布 | `BR-MSG-009` |
| `40811` | 200 | 已核销/已失效/退款中的票券不支持转让 | 转让前置条件不满足 | `BR-MSG-010` / `BR-VAL-043` |
| `40814` | 200 | 该票券已转让过，不可再次转让 | 超过 `transfer.max_times` | `BR-MSG-010` |
| `40812` | 200 | 请先完成实名认证后再领取 | 领取人未实名 | `BR-MSG-011` / `BR-VAL-044` |
| `40812` | 200 | 不能领取自己发起的转让 | 领取人 = 发起人 | `BR-MSG-011` |
| `40812` | 200 | 该转让已过期 | 转让单已 `EXPIRED`/`CANCELLED` | `BR-MSG-011` |
| `40813` | 200 | 该票券已被他人领取 | 并发领取 | `BR-MSG-012` / `BR-VAL-045` |

### 3.9 通行证

| 错误码 | HTTP | 提示文案 | 触发条件 | 校验规则编号 |
|---|---|---|---|---|
| `40901` | 200 | 通行证类型不合法 | `pass.type` 不在七值枚举内 | `BR-PASS-001` |
| `40902` | 200 | 您已持有该活动的通行证，请勿重复申请 | 同活动同类型存在有效通行证 / 非终态申请 | `BR-PASS-002` |
| `40903` | 200 | 请完整填写 coser 信息并上传 cos 作品 | `COSER_FREE` 材料缺失 | `BR-PASS-003` |
| `40904` | 200 | 请上传摄影作品集以证明摄影资质 | `OFFICIAL_PHOTOGRAPHER` 材料缺失 | `BR-PASS-004` |
| `40905` | 200 | 工作人员通行证需由主办方发放 | 自助申请 `STAFF` | `BR-PASS-005` |
| `40906` | 200 | 通行证不存在或无权访问 | 越权访问通行证 | `BR-VAL-003` |
| `40907` | 200 | 该活动暂不开放通行证申请 | 活动未开放对应类型申请 | — |
| `40815` | 200 | 该类型通行证不支持转让 | 通行证转让（本期全部禁止） | 产品决策 #4 |

---

## 4. 接口清单总览

> 「优先级」以 PRD 为准；标 `★` 的接口虽 PRD 为 P1，但按本项目团队决策**随 MVP 一并交付**并在第 5 章展开。
> 「需登录」「需实名」：`Y` 是，`N` 否，`—` 不适用。

| 接口编号 | 方法 | 路径 | 用途 | 需求编号 | 优先级 | 需登录 | 需实名 |
|---|---|---|---|---|---|:--:|:--:|
| **A. 登录与用户** | | | | | | | |
| API-C-001 | POST | `/api/auth/wx-login` | 微信 code 换登录态（JWT） | SYS-001 | P0 | N | N |
| API-C-002 | POST | `/api/auth/refresh` | 刷新令牌 | SYS-001 | P0 | N | N |
| API-C-003 | GET | `/api/user/profile` | 获取当前用户资料 | SYS-002 / ME-001 | P0 | Y | N |
| API-C-004 | PUT | `/api/user/profile` | 更新昵称 / 头像 | SYS-002 | P0 | Y | N |
| **B. 活动浏览** | | | | | | | |
| API-C-005 | GET | `/api/events` | 活动列表（分页） | TIC-003 | P0 | N | N |
| API-C-006 | GET | `/api/events/{id}` | 活动详情（含规则富文本） | TIC-004 / TIC-005 | P0 | N | N |
| API-C-007 | GET | `/api/events/{id}/sessions` | 场次列表（按天购票） | TIC-012 | P0 | N | N |
| API-C-008 | GET | `/api/events/{id}/ticket-types` | 票种列表（价格区间 / 可售状态） | TIC-006 / TIC-007 | P0 | N | N |
| **C. 购物车** | | | | | | | |
| API-C-009 | POST | `/api/cart/items` | 加入购物车 | TIC-008 | P0 | Y | N |
| API-C-010 | GET | `/api/cart` | 购物车列表（含失效项） | TIC-008 | P0 | Y | N |
| API-C-011 | PUT | `/api/cart/items/{id}` | 修改数量 / 勾选状态 | TIC-008 | P0 | Y | N |
| API-C-012 | DELETE | `/api/cart/items/{id}` | 删除购物车项 | TIC-008 | P0 | Y | N |
| **D. 下单与支付** | | | | | | | |
| API-C-013 | POST | `/api/orders` | 创建订单（库存预占 + 实名校验） | TIC-009 | P0 | Y | **Y** |
| API-C-014 | GET | `/api/orders` | 订单列表（按 Tab 筛选） | ME-003 / ME-006 | P0 | Y | N |
| API-C-015 | GET | `/api/orders/summary` | 订单状态统计（Tab 角标） | ME-003 | P0 | Y | N |
| API-C-016 | GET | `/api/orders/{id}` | 订单详情 | ME-007 | P0 | Y | N |
| API-C-017 | POST | `/api/orders/{id}/cancel` | 取消订单并释放库存 | ME-006 / TIC-009 | P0 | Y | Y |
| API-C-018 | POST | `/api/orders/{id}/pay` | 发起支付（返回微信支付参数） | TIC-010 | P0 | Y | **Y** |
| API-C-019 | POST | `/api/pay/notify` | 微信支付回调通知（幂等） | TIC-010 | P0 | N | N |
| **E. 票券** | | | | | | | |
| API-C-020 | GET | `/api/tickets` | 票券列表（按状态筛选） | ME-002 / ME-004 | P0 | Y | N |
| API-C-021 | GET | `/api/tickets/summary` | 票券状态统计（Tab 角标） | ME-002 | P0 | Y | N |
| API-C-022 | GET | `/api/tickets/{id}` | 票券详情（含核销二维码） | ME-005 | P0 | Y | N |
| **F. 报名** | | | | | | | |
| API-C-023 | GET | `/api/events/{id}/signup-items` | 报名项目列表 | SIG-004 | P0 | N | N |
| API-C-024 | POST | `/api/signup-records` | 提交报名（含材料上传） | SIG-005 | P0 | Y | N |
| API-C-025 | GET | `/api/signup-records` | 我的报名记录（状态筛选） | SIG-002 / SIG-006 | P0 | Y | N |
| API-C-026 | GET | `/api/signup-records/summary` | 报名状态统计（Tab 角标） | SIG-006 | P0 | Y | N |
| API-C-027 | GET | `/api/signup-records/{id}` | 报名详情与审核意见 | SIG-006 | P0 | Y | N |
| **G. 实名** | | | | | | | |
| API-C-028 | GET | `/api/realname` | 实名列表（脱敏） | ME-008 | P0 | Y | N |
| API-C-029 | POST | `/api/realname` | 新增实名 | ME-008 | P0 | Y | N |
| API-C-030 | DELETE | `/api/realname/{id}` | 删除实名 | ME-008 | P0 | Y | N |
| **H. 留言板** | | | | | | | |
| API-C-031 | GET | `/api/events/{id}/messages` | 留言列表（分页） | TIC-013 ★ | P1★ | N | N |
| API-C-032 | POST | `/api/events/{id}/messages` | 发布留言（敏感词拦截） | TIC-013 ★ | P1★ | Y | N |
| **I. 退款** | | | | | | | |
| API-C-033 | POST | `/api/orders/{id}/refund` | 提交退票申请（仅 INSERT） | ME-013 ★ | P1★ | Y | **Y** |
| API-C-034 | GET | `/api/refunds` | 退款进度列表 | ME-013 ★ | P1★ | Y | N |
| API-C-035 | GET | `/api/refunds/{id}` | 退款进度详情 | ME-013 ★ | P1★ | Y | N |
| **J. 通行证** | | | | | | | |
| API-C-036 | GET | `/api/passes` | 我的通行证列表 | ME-009 ★ | P1★ | Y | N |
| API-C-037 | GET | `/api/passes/{id}` | 通行证详情（含核验二维码） | ME-009 ★ | P1★ | Y | N |
| API-C-038 | POST | `/api/pass-applies` | 通行证申请提交 | ME-009 ★ | P1★ | Y | **Y** |
| API-C-039 | GET | `/api/pass-applies` | 我的通行证申请列表 | ME-009 ★ | P1★ | Y | N |
| **K. 转让** | | | | | | | |
| API-C-040 | POST | `/api/transfers` | 发起票券转让 | ME-012 ★ | P1★ | Y | **Y** |
| API-C-041 | GET | `/api/transfers/{id}` | 转让详情（领取页） | ME-012 ★ | P1★ | Y | N |
| API-C-042 | POST | `/api/transfers/{id}/claim` | 领取转让 | ME-012 ★ | P1★ | Y | **Y** |
| **L. 通用** | | | | | | | |
| API-C-043 | POST | `/api/files/upload` | 文件上传（报名/通行证材料） | SIG-005 / ME-009 | P0 | Y | N |

**接口总数：43 条**，全部在第 5 章展开。

| 口径 | 数量 | 说明 |
|---|---|---|
| 纯 P0（A/B/C/D/E/F/G/L 组） | **31 条** | `4+4+4+7+3+5+3+1` |
| P1★（H/I/J/K 组，PRD 标注 P1 但按团队决策随 MVP 交付） | **12 条** | `2+3+4+3`（留言板 / 退款 / 通行证 / 转让） |
| 合计展开 | **43 条** | — |
| 仅列表不展开（P1/P2，第 6 章） | **20 条** | — |

> **需求覆盖说明**
> - `SYS-003`（底部 TabBar）、`SYS-004`（空态/加载态）：纯前端 UI 规范，**无需接口**。
> - `SYS-005`（运营后台）：属管理端，见 `API-CONTRACT-ADMIN.md`。
> - `TIC-001`（Banner）、`TIC-004`~`TIC-007`（详情框架/富文本/票种标签/票种详情）：数据由 `API-C-006` / `API-C-008` 承载，Banner 见第 6 章 P1。
> - `TIC-002`（快捷四宫格）、`ME-001`（我的首页）：入口为导航，数据由 `API-C-003` + 各 summary 接口聚合。
> - `SIG-001`（报名 Tab 首页）、`SIG-002`（报名记录入口）：由 `API-C-005` / `API-C-025` / `API-C-026` 组合承载。

---

## 5. 逐接口详细契约

> 通用说明（以下各接口不再重复）：
> - 除白名单外，请求头必须携带 `Authorization: Bearer <accessToken>`；缺失/失效返回 `401` + `40001`。
> - 所有响应外层统一为 `{code, message, data, traceId}`，下表「响应参数」描述的是 `data` 内部结构。
> - 所有 ID 字段为**字符串**；所有金额字段为**整数分**；时间格式 `yyyy-MM-dd HH:mm:ss`。

---

### 5.1 A 组：登录与用户

#### API-C-001 微信登录 code 换登录态

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-001 |
| 名称 | 微信登录 |
| 方法 + 路径 | `POST /api/auth/wx-login` |
| 需求编号 | SYS-001 |
| 业务规则 | `BR-VAL-001`、`BR-RN-010`；`ARCHITECTURE.md` 第 4 章鉴权双体系 |
| 鉴权 | 免登录（白名单） |
| 前置条件 | 小程序端已通过 `wx.login()` 获得临时 `code` |

**请求头**：`X-Request-Id`、`X-Client-Version`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `code` | string | 是 | `0a3Xy1Ga1xYzZb0` | `wx.login()` 返回的临时登录凭证，5 分钟有效且仅可用一次 | 非空、长度 ≤ 128 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `accessToken` | string | 访问令牌（JWT，2 小时） |
| `refreshToken` | string | 刷新令牌（JWT，30 天） |
| `expiresIn` | int | accessToken 剩余有效秒数（示例 `7200`） |
| `tokenType` | string | 固定 `Bearer` |
| `isNewUser` | boolean | 是否本次新注册用户（用于前端引导完善资料） |
| `realnameVerified` | boolean | 是否已完成实名（`user.realname_verified = 1`），前端据此决定是否引导实名 |
| `userInfo` | object | 用户概要，见下 |

**`userInfo` 子对象**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `userId` | string | 用户主键 `user.id`（雪花，字符串） |
| `userNo` | string | 用户展示 ID（`user.user_no`，如 `27435518445`） |
| `nickname` | string | 昵称（可空） |
| `avatarUrl` | string | 头像地址（可空） |

**请求示例**

```json
POST /api/auth/wx-login
Authorization: (无)
X-Request-Id: 3f2b8c1a-9d4e-4a71-b2c3-5e6f7a8b9c0d
X-Client-Version: 1.0.0

{
  "code": "0a3Xy1Ga1xYzZb0"
}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "accessToken": "eyJhbGciOiJIUzI1NiJ9.eyJ1c2VySWQiOiIxOTIzNDU2Nzg5MDEyMzQ1Njc4Iiwib3BlbmlkIjoib19xxxxxxIn0.xxxxx",
    "refreshToken": "eyJhbGciOiJIUzI1NiJ9.eyJ0eXAiOiJSRUZSRVNIIiwidXNlcklkIjoiMTkyMy4uLiJ9.yyyyy",
    "expiresIn": 7200,
    "tokenType": "Bearer",
    "isNewUser": false,
    "realnameVerified": true,
    "userInfo": {
      "userId": "1923456789012345678",
      "userNo": "27435518445",
      "nickname": "阿宅本宅",
      "avatarUrl": "https://cdn.manzhan.example.com/avatar/a1b2c3.png"
    }
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40011`（微信登录失败，请重试）、`40004`（限流）、`40002`（code 缺失）

**幂等 / 并发 / 限流**：以 `openid` 唯一键 upsert `user`（`uk_user_openid`），天然幂等；同 IP 20 次/分钟限流。

---

#### API-C-002 刷新令牌

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-002 |
| 名称 | 刷新令牌 |
| 方法 + 路径 | `POST /api/auth/refresh` |
| 需求编号 | SYS-001 |
| 业务规则 | `BR-VAL-001`；`ARCHITECTURE.md` 第 4 章 |
| 鉴权 | 免登录（携带 refreshToken 校验） |
| 前置条件 | accessToken 已过期或即将过期，本地存有 refreshToken |

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `refreshToken` | string | 是 | `eyJ...` | 刷新令牌 | JWT 有效、`typ = REFRESH`、未过期、会话未失效 |

**响应参数（`data`）**：同 `API-C-001` 的 `accessToken` / `refreshToken` / `expiresIn` / `tokenType`（**轮换刷新令牌**，旧 refreshToken 立即失效）。

**请求示例**

```json
POST /api/auth/refresh
Content-Type: application/json

{ "refreshToken": "eyJhbGciOiJIUzI1NiJ9.eyJ0eXAiOiJSRUZSRVNIIi...yyyyy" }
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "accessToken": "eyJhbGciOiJIUzI1NiJ9.eyJ1c2VySWQiOiIxOTIzLi4uIn0.newtoken",
    "refreshToken": "eyJhbGciOiJIUzI1NiJ9.eyJ0eXAiOiJSRUZSRVNIIi4uLn0.newrefresh",
    "expiresIn": 7200,
    "tokenType": "Bearer"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40014`（登录状态已失效，请重新登录）、`40012`（账号已被限制）

**幂等 / 并发 / 限流**：refreshToken 一次性轮换（Redis `c:refresh:{jti}` 标记已用），重复使用旧令牌返回 `40014`。

---

#### API-C-003 获取当前用户资料

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-003 |
| 名称 | 获取用户资料 |
| 方法 + 路径 | `GET /api/user/profile` |
| 需求编号 | SYS-002 / ME-001 |
| 业务规则 | SYS-002；`BR-RN-009`（脱敏） |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**：无

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `userId` | string | 用户主键 |
| `userNo` | string | 展示 ID |
| `nickname` | string | 昵称 |
| `avatarUrl` | string | 头像 |
| `phoneMask` | string | 手机号脱敏（`138****8888`），未绑定为 `null` |
| `status` | string | `user.status`：`NORMAL` / `BANNED` / `CANCELLED` |
| `realnameVerified` | boolean | 是否已完成实名 |
| `realnameCount` | int | 已绑定实名条数（用于 ME-008 入口角标） |
| `lastLoginAt` | string | 最近登录时间 |

**请求示例**

```
GET /api/user/profile
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "userId": "1923456789012345678",
    "userNo": "27435518445",
    "nickname": "阿宅本宅",
    "avatarUrl": "https://cdn.manzhan.example.com/avatar/a1b2c3.png",
    "phoneMask": "138****8888",
    "status": "NORMAL",
    "realnameVerified": true,
    "realnameCount": 2,
    "lastLoginAt": "2026-09-28 10:12:33"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`

**幂等**：读接口，天然幂等。

---

#### API-C-004 更新用户资料

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-004 |
| 名称 | 更新昵称 / 头像 |
| 方法 + 路径 | `PUT /api/user/profile` |
| 需求编号 | SYS-002 |
| 业务规则 | SYS-002 |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `nickname` | string | 否 | `阿宅本宅` | 昵称，1–64 字符，支持 emoji | 长度 1–64 |
| `avatarUrl` | string | 否 | `https://.../a.png` | 头像地址（建议先走 `API-C-043` 上传） | 长度 ≤ 512，需为 http(s) |

> `nickname` 与 `avatarUrl` 至少传一个；未传字段保持原值。

**响应参数（`data`）**：同 `API-C-003` 的完整资料对象。

**请求示例**

```json
PUT /api/user/profile
Authorization: Bearer <accessToken>

{ "nickname": "宅宅本宅", "avatarUrl": "https://cdn.manzhan.example.com/avatar/new.png" }
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "userId": "1923456789012345678",
    "userNo": "27435518445",
    "nickname": "宅宅本宅",
    "avatarUrl": "https://cdn.manzhan.example.com/avatar/new.png",
    "phoneMask": "138****8888",
    "status": "NORMAL",
    "realnameVerified": true,
    "realnameCount": 2,
    "lastLoginAt": "2026-09-28 10:12:33"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40015`、`40002`

**幂等 / 并发**：`PUT` 全量覆盖语义；`version` 乐观锁，并发冲突重试即可。

---

### 5.2 B 组：活动浏览

#### API-C-005 活动列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-005 |
| 名称 | 活动列表 |
| 方法 + 路径 | `GET /api/events` |
| 需求编号 | TIC-003 / SIG-001 |
| 业务规则 | 3.5 活动状态机；仅返回 `ON_SALE`；索引 `idx_event_status_sort` |
| 鉴权 | 免登录（白名单） |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 默认 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | `1` | 页码 | ≥ 1 |
| `pageSize` | int | 否 | 20 | `10` | 每页条数 | 1–100 |
| `eventType` | string | 否 | — | `TICKET` | 活动类型：`TICKET` / `SIGNUP` / `MIXED`（报名 Tab 传 `SIGNUP`/`MIXED`） | 枚举内 |
| `city` | string | 否 | — | `上海` | 城市筛选 | 长度 ≤ 64 |
| `keyword` | string | 否 | — | `漫展` | 标题关键词 | 长度 ≤ 64 |

**响应参数（`data`，分页结构 `{list,total,pageNum,pageSize,hasNext}`）**

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `eventId` | string | 活动 ID |
| `title` | string | 活动标题 |
| `subtitle` | string | 副标题（可空） |
| `coverUrl` | string | 封面图 |
| `eventType` | string | `TICKET` / `SIGNUP` / `MIXED` |
| `startTime` | string | 开始时间 |
| `endTime` | string | 结束时间 |
| `city` | string | 城市 |
| `venue` | string | 场馆 |
| `status` | string | 固定 `ON_SALE` |
| `minPrice` | long | 最低票价（**分**），无有效票种为 `null` |
| `maxPrice` | long | 最高票价（**分**），无有效票种为 `null` |
| `ticketTypeCount` | int | 可售票种数量 |

> `minPrice` / `maxPrice` 口径见 `BUSINESS_RULES` 6.1：仅统计**已开售且可售**票种；`min == max` 时前端展示单值。

**请求示例**

```
GET /api/events?pageNum=1&pageSize=10&eventType=TICKET&city=上海
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "list": [
      {
        "eventId": "1880011223344556677",
        "title": "2026 星梦动漫嘉年华",
        "subtitle": "华东最大同人展",
        "coverUrl": "https://cdn.manzhan.example.com/event/e1.jpg",
        "eventType": "TICKET",
        "startTime": "2026-11-15 09:00:00",
        "endTime": "2026-11-16 18:00:00",
        "city": "上海",
        "venue": "国家会展中心 5.1 馆",
        "status": "ON_SALE",
        "minPrice": 5600,
        "maxPrice": 32800,
        "ticketTypeCount": 5
      }
    ],
    "total": 1,
    "pageNum": 1,
    "pageSize": 10,
    "hasNext": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40002`（分页参数越界自动纠正，仅参数类型错误才报错）

**幂等 / 并发 / 限流**：读接口；结果走 Redis 缓存 `biz:cache:event:list:*`（TTL 60s，可配置）；读限流 120 次/分钟。

---

#### API-C-006 活动详情

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-006 |
| 名称 | 活动详情 |
| 方法 + 路径 | `GET /api/events/{id}` |
| 需求编号 | TIC-004 / TIC-005 |
| 业务规则 | 3.5 活动状态机；下架不阻断核销（3.5.3） |
| 鉴权 | 免登录（白名单） |
| 前置条件 | 无（`OFF_SHELF` / `FINISHED` 活动仍可被已购票用户访问详情） |

**Path 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 |
|---|---|---|---|---|
| `id` | string | 是 | `1880011223344556677` | 活动 ID |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `eventId` | string | 活动 ID |
| `title` | string | 标题 |
| `subtitle` | string | 副标题 |
| `coverUrl` | string | 封面 |
| `eventType` | string | `TICKET` / `SIGNUP` / `MIXED` |
| `startTime` | string | 活动开始时间 |
| `endTime` | string | 活动结束时间 |
| `city` | string | 城市 |
| `venue` | string | 场馆 |
| `address` | string | 详细地址 |
| `area` | string | 展馆面积（如 `20000㎡`） |
| `detailRich` | string | 活动详情富文本 HTML（前端按富文本渲染） |
| `ruleTips` | string | 规则提示条文案（购物车规则、按天购票提示） |
| `announcement` | string | 活动级公告（可空） |
| `status` | string | `event.status`：`ON_SALE` / `OFF_SHELF` / `FINISHED` 等 |
| `minPrice` | long | 最低票价（分） |
| `maxPrice` | long | 最高票价（分） |
| `ticketTypeCount` | int | 票种数量 |
| `byDay` | boolean | 是否按天购票（前端据此决定是否强制选场次） |
| `signupItemCount` | int | 报名项目数量（`eventType` 含 `SIGNUP` 时 > 0） |
| `sessions` | array | 场次概要（见 `API-C-007` 子对象，仅 `isEnabled = true` 的场次） |

**请求示例**

```
GET /api/events/1880011223344556677
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "eventId": "1880011223344556677",
    "title": "2026 星梦动漫嘉年华",
    "subtitle": "华东最大同人展",
    "coverUrl": "https://cdn.manzhan.example.com/event/e1.jpg",
    "eventType": "MIXED",
    "startTime": "2026-11-15 09:00:00",
    "endTime": "2026-11-16 18:00:00",
    "city": "上海",
    "venue": "国家会展中心 5.1 馆",
    "address": "上海市青浦区崧泽大道 333 号",
    "area": "20000㎡",
    "detailRich": "<p>本届展会汇聚 500+ 同人摊主……</p>",
    "ruleTips": "每个票种单独下单，一单仅支持一个活动；按天购票请先选择日期。",
    "announcement": "现场需持身份证原件核验入场",
    "status": "ON_SALE",
    "minPrice": 5600,
    "maxPrice": 32800,
    "ticketTypeCount": 5,
    "byDay": true,
    "signupItemCount": 2,
    "sessions": [
      { "sessionId": "1880011223344557001", "sessionName": "11月15日", "sessionDate": "2026-11-15", "status": "ENABLED", "checkinRule": "DATE_MATCH" },
      { "sessionId": "1880011223344557002", "sessionName": "11月16日", "sessionDate": "2026-11-16", "status": "ENABLED", "checkinRule": "DATE_MATCH" }
    ]
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`41005`（该活动不存在或已下架）

**幂等 / 并发 / 限流**：读接口，Redis 缓存 `biz:cache:event:detail:{id}`（TTL 60s）；`view_count` 异步累加，不进事务。

---

#### API-C-007 场次列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-007 |
| 名称 | 场次列表 |
| 方法 + 路径 | `GET /api/events/{id}/sessions` |
| 需求编号 | TIC-012 |
| 业务规则 | `BR-BUY-008`（按天购票场次匹配）、`BR-BUY-009`（场次容量） |
| 鉴权 | 免登录（白名单） |
| 前置条件 | 无 |

**Path 参数**：`id`（活动 ID，必填）

**响应参数（`data`）**：数组，元素如下

| 字段名 | 类型 | 说明 |
|---|---|---|
| `sessionId` | string | 场次 ID |
| `sessionName` | string | 场次名称（如 `11月15日`） |
| `sessionDate` | string | 场次日期（`yyyy-MM-dd`） |
| `startTime` | string | 场次开始时间（可空） |
| `endTime` | string | 场次结束时间（可空，跨天时为次日） |
| `checkinRule` | string | `DATE_MATCH` / `TIME_WINDOW` / `ANY_TIME` |
| `entryLimitDefault` | int | 本场次默认入场次数上限（票种未单独配置时取此值） |
| `capacity` | int | 容量上限（可空） |
| `status` | string | `ENABLED` / `DISABLED` |
| `soldOut` | boolean | 是否已售罄（`available = 0`） |

**请求示例**

```
GET /api/events/1880011223344556677/sessions
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": [
    {
      "sessionId": "1880011223344557001",
      "sessionName": "11月15日",
      "sessionDate": "2026-11-15",
      "startTime": "2026-11-15 09:00:00",
      "endTime": "2026-11-15 18:00:00",
      "checkinRule": "DATE_MATCH",
      "entryLimitDefault": 1,
      "capacity": 30000,
      "status": "ENABLED",
      "soldOut": false
    }
  ],
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`41005`（活动不存在）

**幂等 / 并发 / 限流**：读接口，缓存 `biz:cache:event:sessions:{eventId}`（TTL 30s）。

---

#### API-C-008 票种列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-008 |
| 名称 | 票种列表 |
| 方法 + 路径 | `GET /api/events/{id}/ticket-types` |
| 需求编号 | TIC-006 / TIC-007 |
| 业务规则 | `BR-BUY-006`（开售时间）、`BR-STK-010`（售罄）、6.1 价格区间口径 |
| 鉴权 | 免登录（白名单） |
| 前置条件 | 无 |

**Path 参数**：`id`（活动 ID，必填）

**Query 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 |
|---|---|---|---|---|
| `sessionId` | string | 否 | `1880011223344557001` | 按场次筛选（按天购票场景必传） |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `ticketTypeCount` | int | 票种数量（「共 N 种」） |
| `priceRange` | string | 价格区间展示串，如 `56-328`；单票种为 `56`；无有效票种为 `null` |
| `list` | array | 票种数组，见下 |

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `ticketTypeId` | string | 票种 ID |
| `name` | string | 票种名称 |
| `sessionId` | string | 绑定场次（通用票为 `null`） |
| `sessionBindType` | string | `EVENT_WIDE`（全场通用）/ `SINGLE_SESSION` |
| `ticketCategory` | string | `NORMAL` / `VIP` |
| `price` | long | 单价（**分**） |
| `originalPrice` | long | 划线原价（分，可空） |
| `priceDesc` | string | 价格说明（如 `含周边礼包`） |
| `availableStock` | int | 可售库存（`available_stock`） |
| `totalStock` | int | 总库存 |
| `entryLimit` | int | 入场次数上限（普通 1 / VIP N） |
| `limitPerOrder` | int | 每单上限（**默认 6**） |
| `limitPerIdcard` | int | 每身份证累计上限（**默认 1**，一证一票） |
| `limitScope` | string | `PER_EVENT` / `PER_SESSION` / `PER_TICKET_TYPE` |
| `saleStartTime` | string | 开售时间（可空 = 立即开售） |
| `saleEndTime` | string | 停售时间（可空 = 不限） |
| `status` | string | `DRAFT` / `ON_SALE` / `OFF_SHELF` / `SOLD_OUT` |
| `onSale` | boolean | 当前是否可售（`status = ON_SALE` 且库存 > 0 且在售期内） |
| `soldOut` | boolean | 是否售罄 |
| `description` | string | 票种详情说明（TIC-007 展示） |
| `purchaseNotice` | string | 购票须知 |

**请求示例**

```
GET /api/events/1880011223344556677/ticket-types?sessionId=1880011223344557001
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "ticketTypeCount": 2,
    "priceRange": "56-328",
    "list": [
      {
        "ticketTypeId": "1880011223344558001",
        "name": "单日普通票",
        "sessionId": "1880011223344557001",
        "sessionBindType": "SINGLE_SESSION",
        "ticketCategory": "NORMAL",
        "price": 5600,
        "originalPrice": 6800,
        "priceDesc": "含随机周边一份",
        "availableStock": 1280,
        "totalStock": 3000,
        "entryLimit": 1,
        "limitPerOrder": 6,
        "limitPerIdcard": 1,
        "limitScope": "PER_SESSION",
        "saleStartTime": "2026-10-01 10:00:00",
        "saleEndTime": "2026-11-14 23:59:59",
        "status": "ON_SALE",
        "onSale": true,
        "soldOut": false,
        "description": "开放时间 09:00-18:00，凭身份证入场",
        "purchaseNotice": "本票种不支持退票，请合理安排行程"
      },
      {
        "ticketTypeId": "1880011223344558002",
        "name": "全程 VIP 通票",
        "sessionId": null,
        "sessionBindType": "EVENT_WIDE",
        "ticketCategory": "VIP",
        "price": 32800,
        "originalPrice": null,
        "priceDesc": "两天多次入场 + 快速通道",
        "availableStock": 88,
        "totalStock": 100,
        "entryLimit": 4,
        "limitPerOrder": 6,
        "limitPerIdcard": 1,
        "limitScope": "PER_EVENT",
        "saleStartTime": "2026-10-01 10:00:00",
        "saleEndTime": null,
        "status": "ON_SALE",
        "onSale": true,
        "soldOut": false,
        "description": "全程有效，单日可多次入场",
        "purchaseNotice": "VIP 通票需实名入场，不可转让"
      }
    ]
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`41005`（活动不存在）、`41006`（票种不存在）

**幂等 / 并发 / 限流**：读接口；库存字段实时读取 Redis `biz:stock:ticket_type:{id}`（DB 为兜底），缓存 TTL 5s。

---

### 5.3 C 组：购物车

#### API-C-009 加入购物车

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-009 |
| 名称 | 加入购物车 |
| 方法 + 路径 | `POST /api/cart/items` |
| 需求编号 | TIC-008 |
| 业务规则 | `BR-BUY-005/006/007/008/009/010`（加购只校验库存/开售/活动状态/场次，**不校验实名与限购**）、`BR-BUY-004`（数量 1..limit_per_order）、`BR-STK-010`（售罄） |
| 鉴权 | 需登录（**不要求实名**，允许先囤） |
| 前置条件 | 活动 `ON_SALE`；票种可售；购物车按「一用户一活动一车」（`uk_cart_user_event`）自动创建 |

**请求头**：`Authorization`、`X-Request-Id`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `eventId` | string | 是 | `1880011223344556677` | 活动 ID | 存在且 `ON_SALE`（`BR-BUY-007`） |
| `ticketTypeId` | string | 是 | `1880011223344558001` | 票种 ID | 存在且可售（`BR-BUY-006`） |
| `sessionId` | string | 条件 | `1880011223344557001` | 场次 ID；按天购票必填 | `BR-BUY-008` |
| `quantity` | int | 是 | `2` | 数量 | 1 – `limit_per_order`（`BR-BUY-004`） |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `cartId` | string | 购物车 ID |
| `cartItemId` | string | 明细 ID |
| `itemCount` | int | 车内明细行数 |
| `totalQuantity` | int | 车内票券总数量（含未勾选） |
| `selectedQuantity` | int | 已勾选数量 |

**请求示例**

```json
POST /api/cart/items
Authorization: Bearer <accessToken>

{
  "eventId": "1880011223344556677",
  "ticketTypeId": "1880011223344558001",
  "sessionId": "1880011223344557001",
  "quantity": 2
}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "cartId": "1880011223344560001",
    "cartItemId": "1880011223344561001",
    "itemCount": 2,
    "totalQuantity": 3,
    "selectedQuantity": 3
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`41001`（未开售）、`41002`（活动已下架）、`41003`（已停售）、`41004`（活动已结束）、`41008`（场次不可用）、`40213`（未选日期/票种与场次不匹配）、`40301`（售罄）、`40002`（数量非法）

**幂等 / 并发**：同一 `cartId + ticketTypeId + sessionId` 命中 `uk_cart_item` 时**数量累加**（不新增行），按 `BR-BUY-004` 校验累加后的总量；加购不预扣库存，仅校验 `available_stock > 0`。

---

#### API-C-010 购物车列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-010 |
| 名称 | 购物车列表 |
| 方法 + 路径 | `GET /api/cart` |
| 需求编号 | TIC-008 |
| 业务规则 | `BR-BUY-011`（失效项标记）、`BR-BUY-012`（部分库存不足） |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 |
|---|---|---|---|---|
| `eventId` | string | 是 | `1880011223344556677` | 活动 ID（一用户一活动一车） |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `cartId` | string | 购物车 ID（无车时为 `null`） |
| `eventId` | string | 活动 ID |
| `eventTitle` | string | 活动标题 |
| `itemCount` | int | 明细行数 |
| `totalQuantity` | int | 总数量（含失效） |
| `selectedQuantity` | int | 已勾选数量 |
| `selectedAmount` | long | 已勾选小计（**分**） |
| `invalidCount` | int | 失效项数量 |
| `items` | array | 明细数组，见下 |

**`items[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `cartItemId` | string | 明细 ID |
| `ticketTypeId` | string | 票种 ID |
| `ticketTypeName` | string | 票种名称快照 |
| `sessionId` | string | 场次 ID |
| `sessionName` | string | 场次名称快照 |
| `ticketCategory` | string | 票种类别快照 |
| `unitPrice` | long | 当前单价（分） |
| `priceSnapshot` | long | 加购时单价快照（分） |
| `priceChanged` | boolean | 价格是否变动（前端提示） |
| `quantity` | int | 数量 |
| `selected` | boolean | 是否勾选 |
| `status` | string | `VALID` / `INVALID` |
| `invalidReason` | string | 失效原因（`INVALID` 时非空，如「该票种已停售」） |
| `availableStock` | int | 可售库存 |
| `entryLimit` | int | 入场次数上限 |
| `limitPerOrder` | int | 每单上限（**默认 6**） |

**请求示例**

```
GET /api/cart?eventId=1880011223344556677
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "cartId": "1880011223344560001",
    "eventId": "1880011223344556677",
    "eventTitle": "2026 星梦动漫嘉年华",
    "itemCount": 2,
    "totalQuantity": 3,
    "selectedQuantity": 2,
    "selectedAmount": 11200,
    "invalidCount": 1,
    "items": [
      {
        "cartItemId": "1880011223344561001",
        "ticketTypeId": "1880011223344558001",
        "ticketTypeName": "单日普通票",
        "sessionId": "1880011223344557001",
        "sessionName": "11月15日",
        "ticketCategory": "NORMAL",
        "unitPrice": 5600,
        "priceSnapshot": 5600,
        "priceChanged": false,
        "quantity": 2,
        "selected": true,
        "status": "VALID",
        "invalidReason": null,
        "availableStock": 1280,
        "entryLimit": 1,
        "limitPerOrder": 6
      },
      {
        "cartItemId": "1880011223344561002",
        "ticketTypeId": "1880011223344558003",
        "ticketTypeName": "限量早鸟票",
        "sessionId": "1880011223344557001",
        "sessionName": "11月15日",
        "ticketCategory": "NORMAL",
        "unitPrice": 3800,
        "priceSnapshot": 3800,
        "priceChanged": false,
        "quantity": 1,
        "selected": false,
        "status": "INVALID",
        "invalidReason": "该票种已停售",
        "availableStock": 0,
        "entryLimit": 1,
        "limitPerOrder": 6
      }
    ]
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40002`（eventId 缺失）

**幂等 / 并发**：读接口；列表每次实时重算失效状态（`BR-BUY-011`），不依赖历史标记。

---

#### API-C-011 修改购物车项

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-011 |
| 名称 | 修改数量 / 勾选状态 |
| 方法 + 路径 | `PUT /api/cart/items/{id}` |
| 需求编号 | TIC-008 |
| 业务规则 | `BR-BUY-004`（数量）、`BR-BUY-010`（加购与结算校验差异） |
| 鉴权 | 需登录 |
| 前置条件 | 明细归属当前用户 |

**Path 参数**：`id`（购物车明细 ID，必填）

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `quantity` | int | 否 | `3` | 新数量 | 1 – `limit_per_order` |
| `selected` | boolean | 否 | `true` | 是否勾选 | — |

> 两字段至少传一个。

**响应参数（`data`）**：同 `API-C-009` 的 `cartId` / `cartItemId` / `itemCount` / `totalQuantity` / `selectedQuantity`。

**请求示例**

```json
PUT /api/cart/items/1880011223344561001
Authorization: Bearer <accessToken>

{ "quantity": 3, "selected": true }
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "cartId": "1880011223344560001",
    "cartItemId": "1880011223344561001",
    "itemCount": 2,
    "totalQuantity": 4,
    "selectedQuantity": 3
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`（越权）、`40002`、`41012`（购物车记录不存在）、`40301`（数量超过可售库存）

**幂等 / 并发**：`PUT` 覆盖语义，天然幂等；数量上限同时受 `limit_per_order` 与 `available_stock` 约束。

---

#### API-C-012 删除购物车项

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-012 |
| 名称 | 删除购物车项 |
| 方法 + 路径 | `DELETE /api/cart/items/{id}` |
| 需求编号 | TIC-008 |
| 业务规则 | TIC-008 验收要点「购物车可查看/删除/改数量」 |
| 鉴权 | 需登录 |
| 前置条件 | 明细归属当前用户 |

**Path 参数**：`id`（购物车明细 ID，必填）

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `cartId` | string | 购物车 ID |
| `itemCount` | int | 删除后明细行数 |
| `totalQuantity` | int | 删除后总数量 |
| `selectedQuantity` | int | 删除后已勾选数量 |

**请求示例**

```
DELETE /api/cart/items/1880011223344561002
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": { "cartId": "1880011223344560001", "itemCount": 1, "totalQuantity": 2, "selectedQuantity": 2 },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`、`41012`

**幂等 / 并发**：逻辑删除（`deleted = 1`）；重复删除返回成功（幂等）。

---

### 5.4 D 组：下单与支付

#### API-C-013 创建订单

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-013 |
| 名称 | 创建订单（立即购买 / 购物车结算） |
| 方法 + 路径 | `POST /api/orders` |
| 需求编号 | TIC-009 |
| 业务规则 | `BR-BUY-001`（实名）、`002`（限购）、`003`（每单上限）、`004`（数量）、`005`（库存）、`006`（开售）、`007`（活动状态）、`008`（场次）、`013`（单活动）、`014`（绑定实名）、`015`（封禁）；`BR-STK-001/003`（Redis 预扣 + 锁库存） |
| 鉴权 | 需登录 **+ 需实名** |
| 前置条件 | 活动 `ON_SALE`；票种可售；用户未封禁；订单所属唯一活动 |

**请求头**：`Authorization`、`X-Idempotency-Key`（**必填**，客户端 UUID）、`X-Request-Id`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `source` | string | 是 | `DIRECT` | 下单来源：`DIRECT` 立即购买 / `CART` 购物车结算 | 枚举内 |
| `eventId` | string | 是 | `1880011223344556677` | 活动 ID（**单订单仅一个活动**） | `BR-BUY-013` |
| `items` | array | 是 | — | 明细数组，见下（`source = CART` 时为空则结算全部勾选项） | 非空 |
| `contactName` | string | 否 | `张三` | 联系人（非实名） | 长度 ≤ 64 |
| `contactPhone` | string | 否 | `13800008888` | 联系电话（服务端脱敏存储） | 手机号格式 |
| `userRemark` | string | 否 | `需要纸质票` | 用户备注 | 长度 ≤ 255 |

**`items[]` 元素**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `ticketTypeId` | string | 是 | `1880011223344558001` | 票种 ID | 存在可售 |
| `sessionId` | string | 条件 | `1880011223344557001` | 场次 ID；按天购票必填 | `BR-BUY-008` |
| `quantity` | int | 是 | `2` | 数量 | 1–`limit_per_order` |
| `realnameIds` | array | 是 | `["1880011223344559001","1880011223344559002"]` | **入场人实名 ID 列表，长度必须等于 `quantity`**（一人一票一证）；**同一场次内每个实名只能出现一次**（受数据库唯一约束 `uk_ticket_identity` 强制，同一证件 + 同一场次 + 同一票种类别最多一张有效票） | `BR-BUY-014` / `BR-RN-014` |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `orderId` | string | 订单 ID |
| `orderNo` | string | 订单号（展示 + 微信商户订单号） |
| `status` | string | `PENDING_PAY` |
| `totalAmount` | long | 订单总额（分） |
| `discountAmount` | long | 优惠金额（分，本期默认 0） |
| `payAmount` | long | 应付金额（分） |
| `itemCount` | int | 票券总数量 |
| `expireTime` | string | 支付截止时间（下单时间 + 15 分钟，可配置） |
| `items` | array | 明细，见下 |

**`items[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `orderItemId` | string | 明细 ID |
| `ticketTypeId` | string | 票种 ID |
| `ticketTypeName` | string | 票种名快照 |
| `sessionId` | string | 场次 ID |
| `sessionName` | string | 场次名快照 |
| `ticketCategory` | string | 票种类别快照 |
| `unitPrice` | long | 单价快照（分） |
| `quantity` | int | 数量 |
| `totalAmount` | long | 小计（分） |

**请求示例**

```json
POST /api/orders
Authorization: Bearer <accessToken>
X-Idempotency-Key: 7c1e2d3f-4a5b-6c7d-8e9f-0a1b2c3d4e5f
X-Request-Id: 3f2b8c1a-9d4e-4a71-b2c3-5e6f7a8b9c0d

{
  "source": "DIRECT",
  "eventId": "1880011223344556677",
  "items": [
    {
      "ticketTypeId": "1880011223344558001",
      "sessionId": "1880011223344557001",
      "quantity": 2,
      "realnameIds": ["1880011223344559001", "1880011223344559002"]
    }
  ],
  "contactName": "张三",
  "contactPhone": "13800008888",
  "userRemark": "需要纸质票"
}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "orderId": "1880011223344570001",
    "orderNo": "MZ2026111500012345",
    "status": "PENDING_PAY",
    "totalAmount": 11200,
    "discountAmount": 0,
    "payAmount": 11200,
    "itemCount": 2,
    "expireTime": "2026-09-28 10:30:00",
    "items": [
      {
        "orderItemId": "1880011223344571001",
        "ticketTypeId": "1880011223344558001",
        "ticketTypeName": "单日普通票",
        "sessionId": "1880011223344557001",
        "sessionName": "11月15日",
        "ticketCategory": "NORMAL",
        "unitPrice": 5600,
        "quantity": 2,
        "totalAmount": 11200
      }
    ]
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40110`（未实名）、`40211`（限购）、`40212`（每单上限）、`40213`（场次日期）、`40214`（入场人实名）、`40218`（一证一票冲突）、`40215`（封禁）、`40302`（库存不足）、`40303`（部分库存不足）、`41001`~`41004`（开售/活动状态）、`40005`（重复提交）

**幂等 / 并发 / 限流**
- **幂等**：`X-Idempotency-Key` 必填，Redis `c:idem:order:{userId}:{key}`（TTL 24h），命中返回首次订单，**不重复锁库存**。
- **并发**：Redis Lua 预扣（`biz:stock:ticket_type:{id}`，原子「读-判-扣」）→ 成功则事务内创建 `order` + `order_item` 并 `locked_stock += n`；DB 条件更新影响行数为 0 视为并发失败，回滚 Redis 预扣并返回 `40302`。购物车结算逐项预扣，**部分成功不整单回滚**（`BR-BUY-012`，返回 `40303` 提示已移除项）。
- **限流**：10 次/分钟/用户。

---

#### API-C-014 订单列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-014 |
| 名称 | 订单列表 |
| 方法 + 路径 | `GET /api/orders` |
| 需求编号 | ME-003 / ME-006 |
| 业务规则 | 3.1 订单状态机；索引 `idx_order_user_status` |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 默认 | 示例 | 说明 |
|---|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | `1` | 页码 |
| `pageSize` | int | 否 | 20 | `10` | 每页条数，最大 100 |
| `tab` | string | 否 | `ALL` | `COMPLETED` | Tab 筛选，**唯一筛选写法**；不传视同 `ALL`；非法值返回 `40002` |

**`tab` 取值**（服务端唯一事实源 `OrderTab`；前端只记 Tab 名，**不必知道内部状态合并规则**）

| `tab` | 含义 | 内部状态组（服务端归并，前端不传） |
|---|---|---|
| `ALL` | 全部 | 不加状态条件 |
| `PENDING_PAY` | 待支付 | `PENDING_PAY` |
| `PROCESSING` | 处理中 | `PAID` |
| `COMPLETED` | 已完成 | `CLOSED` + `COMPLETED` |
| `AFTER_SALE` | 售后 | `REFUND_APPLYING` + `REFUNDED` |

> ℹ️ **为何只留一个 `tab`**：此前同时支持 `status` 单值、`status` 逗号分隔、`statuses` 数组三种写法，等于把一个业务概念拆成三个入口，前端爱用哪个用哪个。而「已完成」「售后」是**多状态合并**的组，用单值写法永远取不全 —— 这正是历史上「角标 4、列表空」的根因。
>
> 现在分组规则收进 `OrderTab` 字典，`list` 与 `summary` **共用同一份**：
> - 角标数与对应 `tab` 的列表条数**必然一致**，不会再漂移；
> - 调整状态合并规则（加状态 / 挪 Tab）只改服务端一处，**前端零改动**；
> - 非法 `tab` 走枚举解析统一返回 `40002`，比旧实现的「静默返空列表」好排查。

**响应参数（`data`，分页结构）**

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `orderId` | string | 订单 ID |
| `orderNo` | string | 订单号 |
| `eventId` | string | 活动 ID |
| `eventTitle` | string | 活动标题 |
| `coverUrl` | string | 活动封面 |
| `status` | string | 订单状态 |
| `statusText` | string | 状态中文名（前端兜底，建议以本地字典为准） |
| `itemCount` | int | 票券总数量 |
| `payAmount` | long | 应付金额（分） |
| `paidAmount` | long | 实付金额（分） |
| `refundedAmount` | long | 累计已退金额（分） |
| `createdAt` | string | 下单时间 |
| `payTime` | string | 支付时间（可空） |
| `expireTime` | string | 支付截止时间 |
| `itemSummary` | array | 明细摘要（票种名 + 数量），见下 |
| `actions` | array | 可用操作：`PAY` / `CANCEL` / `REFUND` / `VIEW_TICKET` |

**`itemSummary[]` 元素**：`ticketTypeName`（string）、`sessionName`（string）、`quantity`（int）

**请求示例**

```
GET /api/orders?tab=PROCESSING&pageNum=1&pageSize=10
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "list": [
      {
        "orderId": "1880011223344570001",
        "orderNo": "MZ2026111500012345",
        "eventId": "1880011223344556677",
        "eventTitle": "2026 星梦动漫嘉年华",
        "coverUrl": "https://cdn.manzhan.example.com/event/e1.jpg",
        "status": "PAID",
        "statusText": "已支付",
        "itemCount": 2,
        "payAmount": 11200,
        "paidAmount": 11200,
        "refundedAmount": 0,
        "createdAt": "2026-09-28 10:15:00",
        "payTime": "2026-09-28 10:16:22",
        "expireTime": "2026-09-28 10:30:00",
        "itemSummary": [
          { "ticketTypeName": "单日普通票", "sessionName": "11月15日", "quantity": 2 }
        ],
        "actions": ["REFUND", "VIEW_TICKET"]
      }
    ],
    "total": 1,
    "pageNum": 1,
    "pageSize": 10,
    "hasNext": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`（未登录）、`40002`（`tab` 非枚举值）

**幂等 / 并发 / 限流**：读接口；仅返回 `user_id = 当前用户` 的订单（`BR-VAL-003`）。

---

#### API-C-015 订单状态统计

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-015 |
| 名称 | 订单状态统计 |
| 方法 + 路径 | `GET /api/orders/summary` |
| 需求编号 | ME-003 |
| 业务规则 | 3.1 订单状态机 |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `allCount` | int | 全部订单数 |
| `pendingPayCount` | int | 待支付（`PENDING_PAY`） |
| `processingCount` | int | 处理中（`PAID`） |
| `completedCount` | int | 已完成（`CLOSED` + `COMPLETED`） |
| `afterSaleCount` | int | 售后（`REFUND_APPLYING` + `REFUNDED`） |

> ℹ️ 分组口径与 API-C-014 的 `tab` **共用同一份字典**（服务端 `OrderTab`）：每个 `xxxCount` 必然等于「`tab` 取对应值时列表的总条数」，且四者之和恒等于 `allCount`。两个接口之间不可能再出现「角标 4、列表空」这类口径漂移。

**请求示例**

```
GET /api/orders/summary
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "allCount": 6,
    "pendingPayCount": 1,
    "processingCount": 2,
    "completedCount": 2,
    "afterSaleCount": 1
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`

**幂等 / 并发 / 限流**：读接口；结果缓存 `c:cache:order:summary:{userId}`（TTL 10s）。

---

#### API-C-016 订单详情

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-016 |
| 名称 | 订单详情 |
| 方法 + 路径 | `GET /api/orders/{id}` |
| 需求编号 | ME-007 |
| 业务规则 | 3.1 订单状态机；6.2 订单金额构成 |
| 鉴权 | 需登录（越权校验：`order.user_id = 当前用户`） |
| 前置条件 | 无 |

**Path 参数**：`id`（订单 ID，必填）

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `orderId` | string | 订单 ID |
| `orderNo` | string | 订单号 |
| `status` | string | 订单状态 |
| `statusText` | string | 状态中文名 |
| `eventId` | string | 活动 ID |
| `eventTitle` | string | 活动标题 |
| `eventStartTime` | string | 活动开始时间 |
| `eventEndTime` | string | 活动结束时间 |
| `venue` | string | 场馆 |
| `totalAmount` | long | 订单总额（分） |
| `discountAmount` | long | 优惠金额（分） |
| `payAmount` | long | 应付金额（分） |
| `paidAmount` | long | 实付金额（分） |
| `refundedAmount` | long | 累计已退金额（分） |
| `itemCount` | int | 票券总数量 |
| `ticketCount` | int | 已出票数量 |
| `createdAt` | string | 下单时间 |
| `payTime` | string | 支付时间（可空） |
| `expireTime` | string | 支付截止时间 |
| `closeTime` | string | 关闭时间（可空） |
| `closeReason` | string | 关闭原因（可空） |
| `contactName` | string | 联系人（可空） |
| `contactPhoneMask` | string | 联系人手机（脱敏） |
| `userRemark` | string | 用户备注 |
| `payType` | string | 支付方式（`WXPAY`） |
| `items` | array | 明细，见下 |
| `tickets` | array | 关联票券摘要（票券 ID / 票券码 / 状态 / 持票人脱敏），见下 |
| `refundApplies` | array | 关联退款申请摘要（退款单号 / 状态 / 金额 / 时间） |
| `actions` | array | 可用操作：`PAY` / `CANCEL` / `REFUND` |

**`items[]` 元素**：`orderItemId`、`ticketTypeId`、`ticketTypeName`、`sessionName`、`ticketCategory`、`unitPrice`、`quantity`、`totalAmount`、`ticketCount`、`refundQuantity`、`entryLimitSnapshot`

**`tickets[]` 元素**：`ticketId`、`ticketNo`、`status`、`realnameMask`、`entryLimit`、`usedCount`

**请求示例**

```
GET /api/orders/1880011223344570001
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "orderId": "1880011223344570001",
    "orderNo": "MZ2026111500012345",
    "status": "PAID",
    "statusText": "已支付",
    "eventId": "1880011223344556677",
    "eventTitle": "2026 星梦动漫嘉年华",
    "eventStartTime": "2026-11-15 09:00:00",
    "eventEndTime": "2026-11-16 18:00:00",
    "venue": "国家会展中心 5.1 馆",
    "totalAmount": 11200,
    "discountAmount": 0,
    "payAmount": 11200,
    "paidAmount": 11200,
    "refundedAmount": 0,
    "itemCount": 2,
    "ticketCount": 2,
    "createdAt": "2026-09-28 10:15:00",
    "payTime": "2026-09-28 10:16:22",
    "expireTime": "2026-09-28 10:30:00",
    "closeTime": null,
    "closeReason": null,
    "contactName": "张三",
    "contactPhoneMask": "138****8888",
    "userRemark": "需要纸质票",
    "payType": "WXPAY",
    "items": [
      {
        "orderItemId": "1880011223344571001",
        "ticketTypeId": "1880011223344558001",
        "ticketTypeName": "单日普通票",
        "sessionName": "11月15日",
        "ticketCategory": "NORMAL",
        "unitPrice": 5600,
        "quantity": 2,
        "totalAmount": 11200,
        "ticketCount": 2,
        "refundQuantity": 0,
        "entryLimitSnapshot": 1
      }
    ],
    "tickets": [
      { "ticketId": "1880011223344580001", "ticketNo": "TK20261115000001", "status": "UNUSED", "realnameMask": "张*", "entryLimit": 1, "usedCount": 0 },
      { "ticketId": "1880011223344580002", "ticketNo": "TK20261115000002", "status": "UNUSED", "realnameMask": "李*", "entryLimit": 1, "usedCount": 0 }
    ],
    "refundApplies": [],
    "actions": ["REFUND"]
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40216`（订单不存在或无权访问）

**幂等 / 并发 / 限流**：读接口。

---

#### API-C-017 取消订单

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-017 |
| 名称 | 取消订单 |
| 方法 + 路径 | `POST /api/orders/{id}/cancel` |
| 需求编号 | ME-006 / TIC-009 |
| 业务规则 | 3.1.2 `PENDING_PAY → CLOSED`；`BR-STK-004`（释放锁定库存，幂等） |
| 鉴权 | 需登录 + 需实名 |
| 前置条件 | 订单归属当前用户；`order.status = PENDING_PAY` |

**Path 参数**：`id`（订单 ID，必填）

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 |
|---|---|---|---|---|
| `reason` | string | 否 | `不想买了` | 取消原因（可空） |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `orderId` | string | 订单 ID |
| `status` | string | 固定 `CLOSED` |
| `closeTime` | string | 关闭时间 |
| `closeReason` | string | 关闭原因 |

**请求示例**

```json
POST /api/orders/1880011223344570001/cancel
Authorization: Bearer <accessToken>

{ "reason": "不想买了" }
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "orderId": "1880011223344570001",
    "status": "CLOSED",
    "closeTime": "2026-09-28 10:20:11",
    "closeReason": "用户取消"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`、`40216`、`40205`（订单状态不支持该操作）、`40110`

**幂等 / 并发**：按 `order_id` + 条件更新 `WHERE status = 'PENDING_PAY'` 保证幂等；重复取消直接返回成功且**不重复释放库存**（`BR-STK-004`）。

---

#### API-C-018 发起支付

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-018 |
| 名称 | 发起支付（微信 JSAPI 统一下单） |
| 方法 + 路径 | `POST /api/orders/{id}/pay` |
| 需求编号 | TIC-010 |
| 业务规则 | `BR-PAY-001`（下单前置）、`BR-PAY-011`（归属 C 端）；`ARCHITECTURE.md` 第 4 章 |
| 鉴权 | 需登录 + 需实名 |
| 前置条件 | 订单归属当前用户；`status = PENDING_PAY`；`now < expire_time`；`pay_amount > 0` |

**Path 参数**：`id`（订单 ID，必填）

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 |
|---|---|---|---|---|
| `openid` | string | 否 | `o_xxxx` | 可空，默认取 JWT claims 中的 `openid` |

**响应参数（`data`）**：微信小程序 `wx.requestPayment` 所需参数

| 字段名 | 类型 | 说明 |
|---|---|---|
| `orderNo` | string | 订单号（商户订单号 `out_trade_no`） |
| `timeStamp` | string | 时间戳（秒，字符串） |
| `nonceStr` | string | 随机字符串 |
| `package` | string | 统一下单返回的 `prepay_id`，格式 `prepay_id=wx281015...` |
| `signType` | string | `RSA`（APIv3） |
| `paySign` | string | 签名 |
| `payAmount` | long | 应付金额（分） |

**请求示例**

```json
POST /api/orders/1880011223344570001/pay
Authorization: Bearer <accessToken>

{}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "orderNo": "MZ2026111500012345",
    "timeStamp": "1790583382",
    "nonceStr": "8f3a1c9e4b7d4e2f",
    "package": "prepay_id=wx2810152233445566778899aabb",
    "signType": "RSA",
    "paySign": "MEUCIQDx...xxxx",
    "payAmount": 11200
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40110`、`40003`、`40216`、`40201`（订单已关闭）、`40217`（订单已超时）、`40202`（已完成支付）、`40404`（微信下单失败）

**幂等 / 并发 / 限流**
- **幂等**：同一订单重复调用返回**缓存的支付参数**（`c:pay:prepay:{orderId}`，TTL 至 `expire_time`），不重复调用微信统一下单。
- **并发**：订单维度加分布式锁 `biz:lock:order:pay:{orderId}`，防并发下单。
- **限流**：10 次/分钟/用户。

---

#### API-C-019 微信支付回调通知

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-019 |
| 名称 | 微信支付回调通知 |
| 方法 + 路径 | `POST /api/pay/notify` |
| 需求编号 | TIC-010 / TIC-011 |
| 业务规则 | `BR-PAY-002`（金额一致）、`BR-PAY-003`（**按 `transaction_id` 幂等**）、`BR-PAY-004`（验签）、`BR-PAY-005`（乱序/关单后补支付）、`BR-PAY-008`（出票） |
| 鉴权 | **免 JWT**，微信 APIv3 平台证书验签 |
| 前置条件 | 微信支付成功通知 |

**请求头**

| Header | 说明 |
|---|---|
| `Wechatpay-Signature` | 微信签名（验签用） |
| `Wechatpay-Timestamp`、`Wechatpay-Nonce`、`Wechatpay-Serial` | 验签配套头 |

**Body（微信解密后原文，关键字段）**

| 字段 | 说明 |
|---|---|
| `out_trade_no` | 商户订单号（= `order.order_no`） |
| `transaction_id` | 微信支付交易号（**幂等去重键**） |
| `trade_state` | 交易状态（成功为 `SUCCESS`） |
| `amount.total` | 支付金额（**分**） |
| `payer.openid` | 支付用户 openid |

**响应体**：直接返回微信约定的结构（**非统一响应体**）

```json
{ "code": "SUCCESS", "message": "成功" }
```

失败时返回 `{"code":"FAIL","message":"..."}` 触发微信重推。

**处理逻辑（后端）**
1. 验签（`BR-PAY-004`），失败返回 FAIL 且不改状态（`40402`）。
2. 按 `transaction_id` 查 `payment_record`：已 `SUCCESS` → 直接返回成功（`BR-PAY-003`）。
3. 校验 `amount.total == order.pay_amount`，不等 → 不出票、告警（`BR-PAY-002` / `40403`）。
4. 订单 `PENDING_PAY → PAID`（`OrderStateMachine`），写 `payment_record`（含 `callback_content` 原文）。
5. 按 `order_item` 逐张生成 `ticket`（`status = UNUSED`、唯一 `ticket_no`、带 HMAC 签名的 `qr_token`），库存由「锁定」转「已售」。
6. 若订单已 `CLOSED` 但收到成功回调 → **以支付为准**，置 `PAID`、补回库存占用、出票，打标「关单后补支付」（`BR-PAY-005`）。

**幂等 / 并发**：`uk_payment_transaction_id` 唯一索引 + Redis 锁 `biz:lock:order:pay-notify:{transactionId}`；出票在**单事务**内，任一张失败整体回滚并返回 FAIL（`BR-PAY-008`）。

---

### 5.5 E 组：票券

#### API-C-020 票券列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-020 |
| 名称 | 票券列表 |
| 方法 + 路径 | `GET /api/tickets` |
| 需求编号 | ME-002 / ME-004 |
| 业务规则 | 3.2 票券状态机；索引 `idx_ticket_user_status` |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 默认 | 示例 | 说明 |
|---|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | `1` | 页码 |
| `pageSize` | int | 否 | 20 | `10` | 每页条数，最大 100 |
| `status` | string | 否 | — | `UNUSED` | 票券状态：`UNUSED`/`USED`/`EXPIRED`/`TRANSFERRING`/`TRANSFERRED`/`VOIDED` |
| `eventId` | string | 否 | — | `1880011223344556677` | 按活动筛选 |

**Tab 对应**：全部（不传）；待使用 `UNUSED`；已使用 `USED`；已失效 `EXPIRED` **与** `VOIDED` **两者均归入此 Tab**；转让中 `TRANSFERRING`；已转让 `TRANSFERRED`。
> **前端文案需区分**：`EXPIRED` 显示「已失效」（场次有效期届满的自然失效）；`VOIDED` 显示「已作废」（被强制终止：退款作废 / 管理端人工作废）。传入 `status=EXPIRED` 时，服务端返回 `EXPIRED` 与 `VOIDED` 两类记录。

**响应参数（`data`，分页结构）**

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `ticketId` | string | 票券 ID |
| `ticketNo` | string | 票券码 |
| `eventId` | string | 活动 ID |
| `eventTitle` | string | 活动标题 |
| `coverUrl` | string | 活动封面 |
| `sessionName` | string | 场次名称快照 |
| `ticketTypeName` | string | 票种名称快照 |
| `ticketCategory` | string | 票种类别快照 |
| `status` | string | 票券状态 |
| `statusText` | string | 状态中文名 |
| `realnameMask` | string | 持票人姓名脱敏 |
| `entryLimit` | int | 入场次数上限 |
| `usedCount` | int | 已入场次数（前端展示「已入场 {usedCount}/{entryLimit} 次」） |
| `firstVerifyTime` | string | 首次核销时间（可空） |
| `expireTime` | string | 失效时间 |
| `voidReason` | string | 作废原因，取值 `REFUND`（退款导致作废）/ `ADMIN_VOID`（管理端人工作废）；仅当 `status = VOIDED` 时非空 |
| `source` | string | 票券来源：`PURCHASE`/`GIFT`/`TRANSFER`/`REDEEM`/`COMPENSATE` |
| `actions` | array | 可用操作：`VIEW_QR` / `TRANSFER` |

**请求示例**

```
GET /api/tickets?status=UNUSED&pageNum=1&pageSize=10
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "list": [
      {
        "ticketId": "1880011223344580001",
        "ticketNo": "TK20261115000001",
        "eventId": "1880011223344556677",
        "eventTitle": "2026 星梦动漫嘉年华",
        "coverUrl": "https://cdn.manzhan.example.com/event/e1.jpg",
        "sessionName": "11月15日",
        "ticketTypeName": "单日普通票",
        "ticketCategory": "NORMAL",
        "status": "UNUSED",
        "statusText": "待使用",
        "realnameMask": "张*",
        "entryLimit": 1,
        "usedCount": 0,
        "firstVerifyTime": null,
        "expireTime": "2026-11-15 18:00:00",
        "voidReason": null,
        "source": "PURCHASE",
        "actions": ["VIEW_QR", "TRANSFER"]
      }
    ],
    "total": 1,
    "pageNum": 1,
    "pageSize": 10,
    "hasNext": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40002`

**幂等 / 并发 / 限流**：读接口；仅返回 `user_id = 当前用户` 的票券。

---

#### API-C-021 票券状态统计

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-021 |
| 名称 | 票券状态统计 |
| 方法 + 路径 | `GET /api/tickets/summary` |
| 需求编号 | ME-002 |
| 业务规则 | 3.2 票券状态机 |
| 鉴权 | 需登录 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `allCount` | int | 全部 |
| `unusedCount` | int | 待使用（`UNUSED`） |
| `usedCount` | int | 已使用（`USED`） |
| `expiredCount` | int | 已失效计数（`EXPIRED` + `VOIDED` 合计） |
| `transferringCount` | int | 转让中（`TRANSFERRING`） |
| `transferredCount` | int | 已转让（`TRANSFERRED`） |

**请求示例**

```
GET /api/tickets/summary
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "allCount": 4,
    "unusedCount": 2,
    "usedCount": 1,
    "expiredCount": 1,
    "transferringCount": 0,
    "transferredCount": 0
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`

**幂等 / 并发 / 限流**：读接口；缓存 `c:cache:ticket:summary:{userId}`（TTL 10s）。

---

#### API-C-022 票券详情（含核销二维码）

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-022 |
| 名称 | 票券详情 |
| 方法 + 路径 | `GET /api/tickets/{id}` |
| 需求编号 | ME-005 |
| 业务规则 | 3.2 票券状态机；`BR-VER-005/006`（入场次数）；附录 8.2 二维码方案 |
| 鉴权 | 需登录（越权校验：`ticket.user_id = 当前用户`） |
| 前置条件 | 无 |

**Path 参数**：`id`（票券 ID，必填）

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `ticketId` | string | 票券 ID |
| `ticketNo` | string | 票券码（人可读，用于手工输码兜底） |
| `qrToken` | string | **二维码签名串**（前端据此生成二维码图片；`qr_version` 变更后旧码失效） |
| `qrVersion` | int | 二维码版本号 |
| `status` | string | 票券状态 |
| `statusText` | string | 状态中文名 |
| `eventId` | string | 活动 ID |
| `eventTitle` | string | 活动标题 |
| `eventStartTime` / `eventEndTime` | string | 活动起止时间 |
| `venue` | string | 场馆 |
| `sessionId` | string | 场次 ID（可空） |
| `sessionName` | string | 场次名称 |
| `ticketTypeName` | string | 票种名称 |
| `ticketCategory` | string | 票种类别 |
| `realnameMask` | string | 持票人姓名脱敏 |
| `entryLimit` | int | 入场次数上限 |
| `usedCount` | int | 已入场次数 |
| `entryText` | string | 入场次数展示文案（如 `已入场 1/4 次`） |
| `firstVerifyTime` | string | 首次核销时间 |
| `usedAt` | string | 最近一次入场时间 |
| `expireTime` | string | 失效时间 |
| `voidReason` | string | 作废原因，取值 `REFUND` / `ADMIN_VOID`；可空（仅 `status = VOIDED` 时非空） |
| `source` | string | 票券来源 |
| `transferCount` | int | **已发起转让次数**（含进行中与已完成，上限 `transfer_max_times` 默认 1） |
| `transferId` | string | 进行中的转让单 ID（可空） |
| `qrAvailable` | boolean | 当前是否可出示核销（仅 `UNUSED` 且未在退款/转让中为 `true`） |

**请求示例**

```
GET /api/tickets/1880011223344580001
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "ticketId": "1880011223344580001",
    "ticketNo": "TK20261115000001",
    "qrToken": "eyJ2IjoxLCJ0IjoiVEsyMDI2MTExNTAwMDAwMSIsInMiOiI3ZjNhMWM5ZTRiN2Q0ZTJmIn0.hmacsign",
    "qrVersion": 1,
    "status": "UNUSED",
    "statusText": "待使用",
    "eventId": "1880011223344556677",
    "eventTitle": "2026 星梦动漫嘉年华",
    "eventStartTime": "2026-11-15 09:00:00",
    "eventEndTime": "2026-11-15 18:00:00",
    "venue": "国家会展中心 5.1 馆",
    "sessionId": "1880011223344557001",
    "sessionName": "11月15日",
    "ticketTypeName": "单日普通票",
    "ticketCategory": "NORMAL",
    "realnameMask": "张*",
    "entryLimit": 1,
    "usedCount": 0,
    "entryText": "可入场 1 次",
    "firstVerifyTime": null,
    "usedAt": null,
    "expireTime": "2026-11-15 18:00:00",
    "voidReason": null,
    "source": "PURCHASE",
    "transferCount": 0,
    "transferId": null,
    "qrAvailable": true
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`、`40216`（票券不存在或无权访问）

**幂等 / 并发 / 限流**：读接口；`qrToken` 每次返回当前有效版本，**不缓存**（补发后 `qr_version + 1` 立即生效）。

---

### 5.6 F 组：报名

#### API-C-023 报名项目列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-023 |
| 名称 | 报名项目列表 |
| 方法 + 路径 | `GET /api/events/{id}/signup-items` |
| 需求编号 | SIG-004 |
| 业务规则 | `BR-SIG-001`（报名窗口）、`BR-SIG-002`（项目状态）、`BR-SIG-003`（名额）；索引 `idx_si_event_status` |
| 鉴权 | 免登录（白名单） |
| 前置条件 | 无 |

**Path 参数**：`id`（活动 ID，必填）

**响应参数（`data`）**：数组，元素如下

| 字段名 | 类型 | 说明 |
|---|---|---|
| `signupItemId` | string | 项目 ID |
| `eventId` | string | 活动 ID |
| `name` | string | 项目名称（如「志愿者招募」「COSER 自由行」） |
| `coverUrl` | string | 项目封面（可空） |
| `description` | string | 项目说明 |
| `status` | string | `DRAFT` / `NOT_STARTED` / `SIGNING` / `CLOSED` / `FINISHED` |
| `statusText` | string | 状态中文名（如「已结束」） |
| `signupStartTime` | string | 报名开始时间 |
| `signupEndTime` | string | 报名截止时间 |
| `signupable` | boolean | 当前是否可报名（窗口内 + `SIGNING` + 名额未满） |
| `requireRealname` | boolean | 是否要求实名 |
| `requireMaterial` | boolean | 是否要求上传资质材料 |
| `materialDesc` | string | 材料要求说明 |
| `quota` | int | 名额上限（可空 = 不限） |
| `approvedCount` | int | 已通过数量 |
| `checkinEnabled` | boolean | 是否启用现场签到 |
| `formSchema` | array | 报名表单字段定义（前端据此动态渲染），见下 |
| `myRecordStatus` | string | 当前用户对该项目的报名状态（未登录或未报名为 `null`） |

**`formSchema[]` 元素**（由管理端配置）

| 字段名 | 类型 | 说明 |
|---|---|---|
| `fieldKey` | string | 字段键 |
| `label` | string | 字段名称 |
| `fieldType` | string | `TEXT` / `TEXTAREA` / `NUMBER` / `DATE` / `SELECT` / `MULTI_SELECT` / `IMAGE` / `FILE` |
| `required` | boolean | 是否必填 |
| `options` | array | 选项（`SELECT`/`MULTI_SELECT` 时） |
| `placeholder` | string | 占位提示 |
| `maxLength` | int | 文本长度上限 |
| `maxCount` | int | 附件数量上限 |

**请求示例**

```
GET /api/events/1880011223344556677/signup-items
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": [
    {
      "signupItemId": "1880011223344590001",
      "eventId": "1880011223344556677",
      "name": "志愿者招募",
      "coverUrl": "https://cdn.manzhan.example.com/signup/s1.jpg",
      "description": "协助现场秩序维护，提供工作餐与证明",
      "status": "SIGNING",
      "statusText": "报名中",
      "signupStartTime": "2026-10-01 00:00:00",
      "signupEndTime": "2026-11-01 23:59:59",
      "signupable": true,
      "requireRealname": true,
      "requireMaterial": true,
      "materialDesc": "请上传本人身份证正面照与个人近照各 1 张",
      "quota": 100,
      "approvedCount": 37,
      "checkinEnabled": true,
      "formSchema": [
        { "fieldKey": "realnameId", "label": "实名信息", "fieldType": "SELECT", "required": true, "options": [], "placeholder": "请选择已实名信息", "maxLength": null, "maxCount": null },
        { "fieldKey": "skill", "label": "特长", "fieldType": "TEXTAREA", "required": false, "options": [], "placeholder": "如：摄影、日语翻译", "maxLength": 200, "maxCount": null },
        { "fieldKey": "materials", "label": "资质材料", "fieldType": "IMAGE", "required": true, "options": [], "placeholder": null, "maxLength": null, "maxCount": 5 }
      ],
      "myRecordStatus": null
    }
  ],
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`41005`（活动不存在）

**幂等 / 并发 / 限流**：读接口；缓存 `biz:cache:signup:schema:{itemId}`（TTL 300s）。

---

#### API-C-024 提交报名

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-024 |
| 名称 | 提交报名 |
| 方法 + 路径 | `POST /api/signup-records` |
| 需求编号 | SIG-005 |
| 业务规则 | `BR-SIG-001`（窗口）、`002`（项目状态）、`003`（名额）、`004`（必填）、`005`（附件规格）、`006`（重复报名） |
| 鉴权 | 需登录（**报名不强制实名**；仅当项目 `requireRealname = true` 时校验） |
| 前置条件 | 项目 `SIGNING` 且在报名窗口内；名额未满；无同项目非终态记录 |

**请求头**：`Authorization`、`X-Idempotency-Key`（必填）、`X-Request-Id`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `signupItemId` | string | 是 | `1880011223344590001` | 报名项目 ID | 存在且 `SIGNING`（`BR-SIG-002`） |
| `realnameId` | string | 条件 | `1880011223344559001` | 实名 ID；项目 `requireRealname = true` 时必填 | `BR-SIG-004` |
| `formData` | object | 是 | `{"skill":"摄影"}` | 表单提交值，键与 `formSchema.fieldKey` 对应 | 按 schema 逐项校验（`BR-SIG-004`） |
| `materials` | array | 条件 | — | 材料数组；项目 `requireMaterial = true` 时至少 1 项 | `BR-SIG-005` |

**`materials[]` 元素**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `materialType` | string | 是 | `PHOTO` | `ID_CARD`/`PHOTO`/`WORK_PROOF`/`PORTFOLIO`/`OTHER` | 枚举内 |
| `materialName` | string | 是 | `个人近照` | 材料名称（展示用） | 长度 ≤ 255 |
| `fileUrl` | string | 是 | `https://oss.../xxx.jpg` | 文件地址（**先经 `API-C-043` 上传获得**） | 非空；**同一次提交内各材料的 `fileUrl` 必须互不相同**（2026-10-12 补：否则同一上传结果反复放进数组即可刷满 5 份上限，审核方看到 5 份重复材料而库内 file_url 全同） |
| `fileName` | string | 否 | `photo.jpg` | 原始文件名 | — |
| `fileSize` | long | 否 | `204800` | 文件大小（字节） | ≤ `upload.max_size_mb` |
| `fileType` | string | 否 | `IMAGE` | `IMAGE`/`PDF`/`DOC`/`OTHER` | 白名单 `jpg/jpeg/png/pdf` |
| `sort` | int | 否 | `0` | 排序 | — |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `signupRecordId` | string | 报名记录 ID |
| `signupNo` | string | 报名单号 |
| `status` | string | 固定 `PENDING`（申请中） |
| `statusText` | string | `申请中` |
| `submitTime` | string | 提交时间 |
| `returnCount` | int | 退回重提次数（初始 0） |

**请求示例**

```json
POST /api/signup-records
Authorization: Bearer <accessToken>
X-Idempotency-Key: 1a2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d

{
  "signupItemId": "1880011223344590001",
  "realnameId": "1880011223344559001",
  "formData": { "skill": "摄影与日语翻译" },
  "materials": [
    { "materialType": "ID_CARD", "materialName": "身份证正面", "fileUrl": "https://oss.manzhan.example.com/signup/a1.jpg", "fileName": "idcard.jpg", "fileSize": 204800, "fileType": "IMAGE", "sort": 0 },
    { "materialType": "PHOTO", "materialName": "个人近照", "fileUrl": "https://oss.manzhan.example.com/signup/a2.jpg", "fileName": "photo.jpg", "fileSize": 180000, "fileType": "IMAGE", "sort": 1 }
  ]
}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "signupRecordId": "1880011223344600001",
    "signupNo": "SU20260928000001",
    "status": "PENDING",
    "statusText": "申请中",
    "submitTime": "2026-09-28 11:02:15",
    "returnCount": 0
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40704`（窗口外）、`40706`（项目已结束）、`40707`（名额已满）、`40711`（必填缺失）、`40712`（附件规格）、`40713`（重复报名）、`40005`（重复提交）

**幂等 / 并发**：`X-Idempotency-Key` + 非终态唯一（`BR-SIG-006`）；名额并发用 `signup_item.approved_count` 条件更新 + 分布式锁 `biz:lock:signup:submit:{itemId}`。

---

#### API-C-025 我的报名记录

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-025 |
| 名称 | 我的报名记录 |
| 方法 + 路径 | `GET /api/signup-records` |
| 需求编号 | SIG-002 / SIG-006 |
| 业务规则 | 3.4 报名状态机；索引 `idx_sr_user_status` |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 默认 | 示例 | 说明 |
|---|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | `1` | 页码 |
| `pageSize` | int | 否 | 20 | `10` | 每页条数，最大 100 |
| `status` | string | 否 | — | `APPROVED` | `PENDING`/`APPROVED`/`RETURNED`/`REJECTED`；不传 = 全部 |

**响应参数（`data`，分页结构）**

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `signupRecordId` | string | 报名记录 ID |
| `signupNo` | string | 报名单号 |
| `signupItemId` | string | 项目 ID |
| `itemName` | string | 项目名称 |
| `eventId` | string | 活动 ID |
| `eventTitle` | string | 活动标题 |
| `coverUrl` | string | 项目封面 |
| `status` | string | 报名状态 |
| `statusText` | string | 状态中文名 |
| `auditOpinion` | string | 审核意见（`RETURNED`/`REJECTED` 时非空） |
| `returnCount` | int | 退回重提次数 |
| `canResubmit` | boolean | 是否可重新提交（`RETURNED` 且未超次数且窗口内） |
| `checkedIn` | boolean | 是否已签到 |
| `checkinTime` | string | 签到时间（可空） |
| `submitTime` | string | 提交时间 |
| `realnameMask` | string | 报名人姓名脱敏（可空） |

**请求示例**

```
GET /api/signup-records?status=RETURNED&pageNum=1&pageSize=10
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "list": [
      {
        "signupRecordId": "1880011223344600001",
        "signupNo": "SU20260928000001",
        "signupItemId": "1880011223344590001",
        "itemName": "志愿者招募",
        "eventId": "1880011223344556677",
        "eventTitle": "2026 星梦动漫嘉年华",
        "coverUrl": "https://cdn.manzhan.example.com/signup/s1.jpg",
        "status": "RETURNED",
        "statusText": "已退回",
        "auditOpinion": "个人近照不清晰，请重新上传",
        "returnCount": 1,
        "canResubmit": true,
        "checkedIn": false,
        "checkinTime": null,
        "submitTime": "2026-09-28 11:02:15",
        "realnameMask": "张*"
      }
    ],
    "total": 1,
    "pageNum": 1,
    "pageSize": 10,
    "hasNext": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40002`

**幂等 / 并发 / 限流**：读接口；仅返回当前用户记录。

---

#### API-C-026 报名状态统计

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-026 |
| 名称 | 报名状态统计 |
| 方法 + 路径 | `GET /api/signup-records/summary` |
| 需求编号 | SIG-006 |
| 业务规则 | 3.4 报名状态机 |
| 鉴权 | 需登录 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `allCount` | int | 全部 |
| `pendingCount` | int | 申请中（`PENDING`） |
| `approvedCount` | int | 已通过（`APPROVED`） |
| `returnedCount` | int | 退回（`RETURNED`） |
| `rejectedCount` | int | 未通过（`REJECTED`） |

**请求示例**

```
GET /api/signup-records/summary
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": { "allCount": 3, "pendingCount": 1, "approvedCount": 1, "returnedCount": 1, "rejectedCount": 0 },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`

**幂等 / 并发 / 限流**：读接口。

---

#### API-C-027 报名详情

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-027 |
| 名称 | 报名详情 |
| 方法 + 路径 | `GET /api/signup-records/{id}` |
| 需求编号 | SIG-006 |
| 业务规则 | 3.4 报名状态机；`BR-SIG-007`（审核意见） |
| 鉴权 | 需登录（越权校验：`signup_record.user_id = 当前用户`） |
| 前置条件 | 无 |

**Path 参数**：`id`（报名记录 ID，必填）

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `signupRecordId` | string | 记录 ID |
| `signupNo` | string | 报名单号 |
| `signupItemId` | string | 项目 ID |
| `itemName` | string | 项目名称 |
| `itemDescription` | string | 项目说明 |
| `eventId` | string | 活动 ID |
| `eventTitle` | string | 活动标题 |
| `status` | string | 报名状态 |
| `statusText` | string | 状态中文名 |
| `realnameId` / `realnameMask` | string | 实名 ID / 姓名脱敏 |
| `formData` | object | 表单提交值 |
| `materials` | array | 已上传材料（`materialId`/`materialType`/`materialName`/`fileUrl`/`fileType`/`fileSize`） |
| `auditOpinion` | string | 审核意见 |
| `auditorName` | string | 审核人姓名快照（可空） |
| `auditTime` | string | 审核时间 |
| `returnCount` | int | 退回重提次数 |
| `canResubmit` | boolean | 是否可重新提交 |
| `checkedIn` | boolean | 是否已签到 |
| `checkinTime` | string | 签到时间 |
| `checkinType` | string | `SELF` / `ADMIN` |
| `submitTime` | string | 提交时间 |

**请求示例**

```
GET /api/signup-records/1880011223344600001
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "signupRecordId": "1880011223344600001",
    "signupNo": "SU20260928000001",
    "signupItemId": "1880011223344590001",
    "itemName": "志愿者招募",
    "itemDescription": "协助现场秩序维护，提供工作餐与证明",
    "eventId": "1880011223344556677",
    "eventTitle": "2026 星梦动漫嘉年华",
    "status": "RETURNED",
    "statusText": "已退回",
    "realnameId": "1880011223344559001",
    "realnameMask": "张*",
    "formData": { "skill": "摄影与日语翻译" },
    "materials": [
      { "materialId": "1880011223344610001", "materialType": "ID_CARD", "materialName": "身份证正面", "fileUrl": "https://oss.manzhan.example.com/signup/a1.jpg", "fileType": "IMAGE", "fileSize": 204800 }
    ],
    "auditOpinion": "个人近照不清晰，请重新上传",
    "auditorName": "运营小美",
    "auditTime": "2026-09-28 15:20:00",
    "returnCount": 1,
    "canResubmit": true,
    "checkedIn": false,
    "checkinTime": null,
    "checkinType": null,
    "submitTime": "2026-09-28 11:02:15"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`、`40714`（报名记录不存在或无权访问）

**幂等 / 并发 / 限流**：读接口；材料下载走 OSS 签名 URL（有效期 15 分钟，可配置）。

> **重新提交报名**：本期复用同一接口语义，前端在 `canResubmit = true` 时调用 `PUT /api/signup-records/{id}`（**P1，见第 6 章**），逻辑为 `RETURNED → PENDING`（`return_count += 1`，`BR-SIG-008`）。

---

### 5.7 G 组：实名

#### API-C-028 实名列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-028 |
| 名称 | 实名列表 |
| 方法 + 路径 | `GET /api/realname` |
| 需求编号 | ME-008 |
| 业务规则 | `BR-RN-009`（脱敏展示）、`BR-RN-012`（不可修改） |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 |
|---|---|---|---|---|
| `idType` | string | 否 | `ID_CARD` | 证件类型筛选，默认 `ID_CARD` |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `idTypeOptions` | array | 证件类型下拉（本期仅 `ID_CARD`），元素 `{idType, idTypeName, enabled}` |
| `maxCount` | int | 单用户实名数量上限（`realname.max_count`，默认 5） |
| `total` | int | 已绑定条数 |
| `list` | array | 实名列表，见下 |

**`list[]` 元素**（**全部脱敏**，不含明文）

| 字段名 | 类型 | 说明 |
|---|---|---|
| `realnameId` | string | 实名 ID |
| `realNameMask` | string | 姓名脱敏（`张*`） |
| `idType` | string | 证件类型 |
| `idTypeName` | string | 证件类型中文名 |
| `idCardMask` | string | 证件号脱敏（`110***********1234`） |
| `verifyStatus` | string | `UNVERIFIED` / `VERIFIED` / `FAILED` |
| `verifyStatusText` | string | 校验状态中文名 |
| `isDefault` | boolean | 是否默认实名 |
| `lastUsedAt` | string | 最近使用时间（可空） |
| `deletable` | boolean | 是否可删除（未被订单引用） |
| `createdAt` | string | 添加时间 |

**请求示例**

```
GET /api/realname?idType=ID_CARD
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "idTypeOptions": [
      { "idType": "ID_CARD", "idTypeName": "中华人民共和国居民身份证", "enabled": true }
    ],
    "maxCount": 5,
    "total": 2,
    "list": [
      {
        "realnameId": "1880011223344559001",
        "realNameMask": "张*",
        "idType": "ID_CARD",
        "idTypeName": "中华人民共和国居民身份证",
        "idCardMask": "110***********1234",
        "verifyStatus": "VERIFIED",
        "verifyStatusText": "校验通过",
        "isDefault": true,
        "lastUsedAt": "2026-09-28 10:15:00",
        "deletable": false,
        "createdAt": "2026-09-01 09:00:00"
      }
    ]
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`

**幂等 / 并发 / 限流**：读接口；**仅返回 `*_mask` 字段，绝不返回明文或密文**（`BR-RN-009`）。

---

#### API-C-029 新增实名

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-029 |
| 名称 | 新增实名 |
| 方法 + 路径 | `POST /api/realname` |
| 需求编号 | ME-008 |
| 业务规则 | `BR-RN-001`（证件类型）、`002`（格式与校验位）、`003`（姓名格式）、`004`（全局唯一）、`005`（数量上限）、`010`（加密存储） |
| 鉴权 | 需登录 |
| 前置条件 | 已登录；未超实名数量上限 |

**请求头**：`Authorization`、`X-Idempotency-Key`（建议）、`X-Request-Id`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `realName` | string | 是 | `张三` | 真实姓名（**明文传入，服务端加密落库**） | 2–30 字符，中文/字母/间隔号（`BR-RN-003`） |
| `idType` | string | 是 | `ID_CARD` | 证件类型，本期仅 `ID_CARD` | `BR-RN-001` |
| `idCardNo` | string | 是 | `11010119900307123X` | 证件号（**明文传入，服务端加密 + 哈希落库**） | 18 位，校验位算法（`BR-RN-002`） |
| `isDefault` | boolean | 否 | `true` | 是否设为默认实名 | — |

**响应参数（`data`）**：新增后的实名对象（**脱敏**），字段同 `API-C-028` 的 `list[]` 元素。

**请求示例**

```json
POST /api/realname
Authorization: Bearer <accessToken>
X-Idempotency-Key: 2b3c4d5e-6f7a-8b9c-0d1e-2f3a4b5c6d7e

{
  "realName": "张三",
  "idType": "ID_CARD",
  "idCardNo": "11010119900307123X",
  "isDefault": true
}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "realnameId": "1880011223344559001",
    "realNameMask": "张*",
    "idType": "ID_CARD",
    "idTypeName": "中华人民共和国居民身份证",
    "idCardMask": "110***********123X",
    "verifyStatus": "UNVERIFIED",
    "verifyStatusText": "未校验",
    "isDefault": true,
    "lastUsedAt": null,
    "deletable": true,
    "createdAt": "2026-09-28 11:30:00"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40101`（格式/校验位）、`40102`（证件号已绑定）、`40103`（数量上限）、`40105`（姓名格式）、`40106`（证件类型不支持）

**幂等 / 并发**：`uk_realname_user_id_card`（`user_id + id_card_hash + deleted`）保证同一用户同证件不重复；证件号全局唯一（`BR-RN-004`）冲突返回 `40102`。限流 10 次/小时/用户。

> **合规**：明文仅在请求体传输（HTTPS 加密），服务端**不落明文**，只存 `real_name_cipher` / `id_card_cipher`（AES-GCM）+ `id_card_hash`（HMAC-SHA256）+ `*_mask`（`BR-RN-010`）。

---

#### API-C-030 删除实名

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-030 |
| 名称 | 删除实名 |
| 方法 + 路径 | `DELETE /api/realname/{id}` |
| 需求编号 | ME-008 |
| 业务规则 | `BR-RN-012`（已产生订单的实名不可删除） |
| 鉴权 | 需登录 |
| 前置条件 | 实名归属当前用户；**未被任何订单/票券引用** |

**Path 参数**：`id`（实名 ID，必填）

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `realnameId` | string | 实名 ID |
| `total` | int | 删除后剩余实名条数 |

**请求示例**

```
DELETE /api/realname/1880011223344559002
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": { "realnameId": "1880011223344559002", "total": 1 },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`、`40104`（该实名已用于购票，不可删除）、`40111`（实名信息不存在或无权访问）

**幂等 / 并发**：逻辑删除；重复删除返回成功。判断「已用于购票」= 存在 `order.realname_id` 或 `ticket.realname_id` 引用。

---

### 5.8 H 组：留言板

#### API-C-031 留言列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-031 |
| 名称 | 留言列表 |
| 方法 + 路径 | `GET /api/events/{id}/messages` |
| 需求编号 | TIC-013 |
| 业务规则 | `BR-MSG-005`（公告提示条）、`BR-MSG-006`（审核流转，C 端仅展示 `VISIBLE`）；索引 `idx_msg_event_status_top` |
| 鉴权 | 免登录（白名单） |
| 前置条件 | 无 |

**Path 参数**：`id`（活动 ID，必填）

**Query 参数**

| 参数名 | 类型 | 必填 | 默认 | 示例 | 说明 |
|---|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | `1` | 页码 |
| `pageSize` | int | 否 | 20 | `10` | 每页条数，最大 100 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `notice` | string | 留言板顶部官方提示条文案（`BR-MSG-005` 固定文案） |
| `canPublish` | boolean | 当前是否可发布（登录 + 活动未 `FINISHED`；游客为 `false`） |
| `list` | array | 留言列表（**仅 `VISIBLE`**，置顶优先，时间倒序） |
| `total` / `pageNum` / `pageSize` / `hasNext` | — | 分页字段 |

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `messageId` | string | 留言 ID |
| `userId` | string | 发布用户 ID |
| `nickname` | string | 昵称快照 |
| `avatarUrl` | string | 头像快照 |
| `content` | string | 留言内容（已按敏感词策略处理的最终展示文本） |
| `images` | array | 图片 URL 数组 |
| `isTop` | boolean | 是否置顶 |
| `replyContent` | string | 官方回复内容（可空） |
| `replyTime` | string | 官方回复时间（可空） |
| `createdAt` | string | 发布时间 |

**请求示例**

```
GET /api/events/1880011223344556677/messages?pageNum=1&pageSize=20
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "notice": "留言板仅供交流，禁止发布出票、收票、换票等交易信息；如需转让门票请使用官方『领取转让』功能",
    "canPublish": true,
    "list": [
      {
        "messageId": "1880011223344620001",
        "userId": "1923456789012345678",
        "nickname": "阿宅本宅",
        "avatarUrl": "https://cdn.manzhan.example.com/avatar/a1b2c3.png",
        "content": "现场有哪些摊位呀，第一次来求攻略！",
        "images": [],
        "isTop": false,
        "replyContent": "本届共有 500+ 同人摊位，详见活动详情页地图。",
        "replyTime": "2026-09-27 20:10:00",
        "createdAt": "2026-09-27 19:55:00"
      }
    ],
    "total": 1,
    "pageNum": 1,
    "pageSize": 20,
    "hasNext": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`41005`（活动不存在）

**幂等 / 并发 / 限流**：读接口；活动留言列表走 Redis 缓存 `biz:cache:msg:list:{eventId}:{page}`（TTL 30s）。

---

#### API-C-032 发布留言

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-032 |
| 名称 | 发布留言 |
| 方法 + 路径 | `POST /api/events/{id}/messages` |
| 需求编号 | TIC-013 |
| 业务规则 | `BR-MSG-001`（敏感词拦截）、`002`（命中策略）、`003`（联系方式拦截）、`004`（频率 + 去重）、`008`（封禁）、`009`（活动可读不可发） |
| 鉴权 | 需登录（**不要求实名**） |
| 前置条件 | 活动未 `FINISHED`；用户未封禁；未触发频率限制 |

**Path 参数**：`id`（活动 ID，必填）

**请求头**：`Authorization`、`X-Idempotency-Key`（必填）、`X-Request-Id`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `content` | string | 是 | `现场有哪些摊位呀` | 留言内容，1–1000 字 | 长度校验；**服务端敏感词过滤**（`BR-MSG-001`） |
| `images` | array | 否 | `["https://oss.../m1.jpg"]` | 图片 URL 数组，最多 9 张 | 数量 ≤ 9 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `messageId` | string | 留言 ID |
| `status` | string | `message.status`：`VISIBLE`（放行展示）/ `PENDING`（转人工待审，**C 端暂不展示**）/ `HIDDEN` |
| `statusText` | string | 状态中文名 |
| `hitSensitive` | boolean | 是否命中敏感词 |
| `interceptType` | string | `NONE` / `REJECT` / `REVIEW` / `REPLACE` |
| `content` | string | 落库后的最终内容（`REPLACE` 策略下为替换后的文本） |
| `createdAt` | string | 发布时间 |

**请求示例**

```json
POST /api/events/1880011223344556677/messages
Authorization: Bearer <accessToken>
X-Idempotency-Key: 3c4d5e6f-7a8b-9c0d-1e2f-3a4b5c6d7e8f

{
  "content": "现场有哪些摊位呀，第一次来求攻略！",
  "images": []
}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "messageId": "1880011223344620001",
    "status": "VISIBLE",
    "statusText": "已展示",
    "hitSensitive": false,
    "interceptType": "NONE",
    "content": "现场有哪些摊位呀，第一次来求攻略！",
    "createdAt": "2026-09-28 11:45:00"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40801`（敏感词拦截）、`40802`（过于频繁 / 重复内容）、`40803`（账号已被限制）、`40804`（长度越界）、`40805`（留言板已关闭）、`40005`（重复提交）

**幂等 / 并发 / 限流**
- **幂等**：`X-Idempotency-Key` + 同一用户同一活动 1 小时内相同内容去重（`BR-MSG-004`）。
- **限流**：同一用户同一活动 **5 分钟 3 条**（可配置，`message.rate_limit`）。
- **拦截策略**：默认 `REJECT`（返回 `40801`）；策略为 `REVIEW` 时留言落 `PENDING` 且**返回成功**（`status = PENDING`，C 端提示「留言已提交，审核通过后展示」）；策略为 `REPLACE` 时替换敏感词后 `VISIBLE`。词库改动即时生效（`ADM-I03`）。

---

### 5.9 I 组：退款

#### API-C-033 提交退票申请

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-033 |
| 名称 | 提交退票申请 |
| 方法 + 路径 | `POST /api/orders/{id}/refund` |
| 需求编号 | ME-013 |
| 业务规则 | `BR-REF-001`（**不支持自助退票，仅提交申请**）、`002`（可退条件）、`003`（已核销剔除）、`004`（活动已开始）、`005`（截止时间）、`006`（票券失效）、`011`（部分退款）；写归属：**C 端仅 INSERT 初始申请行（`status = APPLIED`）** |
| 鉴权 | 需登录 + 需实名 |
| 前置条件 | 订单归属当前用户；`order.status = PAID`；申请票据未核销、未失效、未在转让中；在退票截止时间内 |

**Path 参数**：`id`（订单 ID，必填）

**请求头**：`Authorization`、`X-Request-Id`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `ticketIds` | array | 是 | `["1880011223344580001"]` | 申请退款的票券 ID 列表（支持部分退款）；**必须属于该订单** | 非空；`BR-REF-011` |
| `reasonType` | string | 是 | `CHANGE_PLAN` | `CHANGE_PLAN`/`BUY_MISTAKE`/`EVENT_CHANGE`/`DUPLICATE`/`OTHER` | 枚举内 |
| `reason` | string | 是 | `行程冲突去不了` | 申请原因（用户填写） | 长度 ≤ 500 |
| `evidenceUrls` | array | 否 | `["https://oss.../e1.jpg"]` | 凭证图片 URL 数组（最多 6 张） | 数量 ≤ 6 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `refundApplyId` | string | 退款申请 ID |
| `refundNo` | string | 退款单号（展示） |
| `orderId` | string | 订单 ID |
| `status` | string | 固定 `APPLIED`（待初审） |
| `statusText` | string | `待初审` |
| `applyAmount` | long | 申请退款金额（**分**，按 `BR-REF-014` 分摊计算） |
| `ticketCount` | int | 申请退款的票券数量 |
| `submitTime` | string | 提交时间 |
| `estimatedNote` | string | 进度说明文案，如「申请已提交，客服将在 1-3 个工作日内审核」 |

**请求示例**

```json
POST /api/orders/1880011223344570001/refund
Authorization: Bearer <accessToken>

{
  "ticketIds": ["1880011223344580001"],
  "reasonType": "CHANGE_PLAN",
  "reason": "行程冲突去不了",
  "evidenceUrls": []
}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "refundApplyId": "1880011223344630001",
    "refundNo": "RF20260928000001",
    "orderId": "1880011223344570001",
    "status": "APPLIED",
    "statusText": "待初审",
    "applyAmount": 5600,
    "ticketCount": 1,
    "submitTime": "2026-09-28 12:00:00",
    "estimatedNote": "申请已提交，客服将在 1-3 个工作日内审核"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40110`、`40003`、`40601`（活动已开始）、`40602`（超过退票截止时间）、`40603`（门票已失效）、`40604`（重复提交）、`40605`（订单状态不支持）、`40606`（已核销不可退）、`40608`（转让中）

**幂等 / 并发**
- **幂等**：同一 `order_id` 同时最多 1 条非终态申请（`APPLIED`/`FIRST_APPROVED`/`APPROVED`/`REFUNDING`）；重复提交返回既有申请单（`BR-VAL-030`）。
- **并发**：订单维度锁 `biz:lock:refund:apply:{orderId}`；申请成功后**冻结关联票券**（不可核销、不可转让）。
- **归属纪律**：C 端**只 INSERT**，`status` 固定 `APPLIED`；其余流转由管理端负责（`ARCHITECTURE.md` 5.1）。

---

#### API-C-034 退款进度列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-034 |
| 名称 | 退款进度列表 |
| 方法 + 路径 | `GET /api/refunds` |
| 需求编号 | ME-013 |
| 业务规则 | 3.3 退款状态机；索引 `idx_refund_user` |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 默认 | 示例 | 说明 |
|---|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | `1` | 页码 |
| `pageSize` | int | 否 | 20 | `10` | 每页条数，最大 100 |
| `status` | string | 否 | — | `APPLIED` | 退款状态筛选 |
| `orderId` | string | 否 | — | `1880011223344570001` | 按订单筛选 |

**响应参数（`data`，分页结构）**

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `refundApplyId` | string | 退款申请 ID |
| `refundNo` | string | 退款单号 |
| `orderId` | string | 订单 ID |
| `orderNo` | string | 订单号 |
| `eventTitle` | string | 活动标题 |
| `status` | string | `APPLIED`/`FIRST_APPROVED`/`APPROVED`/`REFUNDING`/`REFUNDED`/`FAILED`/`REJECTED` |
| `statusText` | string | 状态中文名（**用户可见**；`FAILED` 对外固定为「退款处理中」，不暴露「失败」字样） |
| `applyAmount` | long | 申请退款金额（分） |
| `actualAmount` | long | 实际退款金额（分，可空） |
| `reasonType` | string | 退款原因类型 |
| `reason` | string | 申请原因 |
| `ticketCount` | int | 退款票券数量 |
| `submitTime` | string | 提交时间 |
| `refundTime` | string | 退款成功时间（可空） |
| `progressNode` | string | 进度节点文案（`客服初审中` / `财务复核中` / `退款处理中` / `退款成功` / `已驳回`）；`FAILED` 时对外为「退款处理中」 |

**请求示例**

```
GET /api/refunds?status=APPLIED&pageNum=1&pageSize=10
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "list": [
      {
        "refundApplyId": "1880011223344630001",
        "refundNo": "RF20260928000001",
        "orderId": "1880011223344570001",
        "orderNo": "MZ2026111500012345",
        "eventTitle": "2026 星梦动漫嘉年华",
        "status": "APPLIED",
        "statusText": "待初审",
        "applyAmount": 5600,
        "actualAmount": null,
        "reasonType": "CHANGE_PLAN",
        "reason": "行程冲突去不了",
        "ticketCount": 1,
        "submitTime": "2026-09-28 12:00:00",
        "refundTime": null,
        "progressNode": "客服初审中"
      }
    ],
    "total": 1,
    "pageNum": 1,
    "pageSize": 10,
    "hasNext": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40002`

**幂等 / 并发 / 限流**：读接口；仅返回 `user_id = 当前用户` 的退款单。

> **状态说明**
> - `REFUNDING` 表示已调用微信退款 API 等待结果；`FAILED` 表示退款失败、**待人工介入重试**。
> - **对外展示口径（重要）**：`FAILED` 内部状态为「退款失败待人工」，但**面向用户的文案统一为「退款处理中，请稍后关注」**（或同等中性表述），**不得向用户暴露「失败」字样以免引起恐慌**；具体文案由前端按 `status` 映射，接口同时返回 `statusText`（`FAILED` 时为「退款处理中」）与 `progressNode`（`FAILED` 时为「退款处理中」）。
> - **人工重试分支**：`FAILED` 可由管理端人工重试回到 `REFUNDING`（`REFUNDING → REFUNDING` 重试口径的扩展）；重试成功最终置 `REFUNDED`，人工判定不可退则置 `REJECTED`。C 端仅展示，不参与流转。
> - `FAILED` 与 `REJECTED` 均为终态展示口径，但 `FAILED` 可经人工重试流转，`REJECTED` 不可逆。

---

#### API-C-035 退款进度详情

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-035 |
| 名称 | 退款进度详情 |
| 方法 + 路径 | `GET /api/refunds/{id}` |
| 需求编号 | ME-013 |
| 业务规则 | 3.3 退款状态机；`BR-REF-007`（两级审批） |
| 鉴权 | 需登录（越权校验：`refund_apply.user_id = 当前用户`） |
| 前置条件 | 无 |

**Path 参数**：`id`（退款申请 ID，必填）

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `refundApplyId` | string | 退款申请 ID |
| `refundNo` | string | 退款单号 |
| `orderId` / `orderNo` | string | 订单 ID / 订单号 |
| `eventTitle` | string | 活动标题 |
| `status` | string | 退款状态 |
| `statusText` | string | 状态中文名 |
| `applyAmount` | long | 申请退款金额（分） |
| `actualAmount` | long | 实际退款金额（分，可空） |
| `reasonType` / `reason` | string | 原因类型 / 原因 |
| `evidenceUrls` | array | 凭证图片 URL 数组 |
| `tickets` | array | 退款票券明细（`ticketId`/`ticketNo`/`ticketTypeName`/`sessionName`/`refundAmount`） |
| `submitTime` | string | 提交时间 |
| `firstReviewTime` / `firstReviewOpinion` | string | 初审时间 / 初审意见（可空） |
| `finalReviewTime` / `finalReviewOpinion` | string | 复核时间 / 复核意见（可空） |
| `refundTime` | string | 退款成功时间（可空） |
| `failReason` | string | 失败原因（可空；仅 `status = FAILED` 时非空，**内部排障字段，前端不直接展示**） |
| `progressNodes` | array | 审批链路节点（`nodeName`/`status`/`time`/`opinion`），用于前端时间轴展示；节点 `status` 取值 `DONE` / `DOING` / `TODO` / `RETRY` |
| `progressNodes[].nodeName` | string | 节点名：`提交申请` / `客服初审` / `财务复核` / `原路退款`；`FAILED` 时「原路退款」节点 `status = RETRY`、`nodeName` 展示为「退款处理中」 |

> **`FAILED` 的时间线表现**：内部状态 `FAILED` 时，「原路退款」节点回退为 `RETRY`（人工重试中），对外展示文案为「退款处理中」；人工重试成功后节点流转为 `DONE` 且 `status = REFUNDED`；人工判定不可退则节点转为 `DONE` 且 `status = REJECTED`（意见含终止原因）。

**请求示例**

```
GET /api/refunds/1880011223344630001
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "refundApplyId": "1880011223344630001",
    "refundNo": "RF20260928000001",
    "orderId": "1880011223344570001",
    "orderNo": "MZ2026111500012345",
    "eventTitle": "2026 星梦动漫嘉年华",
    "status": "FIRST_APPROVED",
    "statusText": "待复核",
    "applyAmount": 5600,
    "actualAmount": null,
    "reasonType": "CHANGE_PLAN",
    "reason": "行程冲突去不了",
    "evidenceUrls": [],
    "tickets": [
      { "ticketId": "1880011223344580001", "ticketNo": "TK20261115000001", "ticketTypeName": "单日普通票", "sessionName": "11月15日", "refundAmount": 5600 }
    ],
    "submitTime": "2026-09-28 12:00:00",
    "firstReviewTime": "2026-09-28 14:00:00",
    "firstReviewOpinion": "情况属实，同意退款",
    "finalReviewTime": null,
    "finalReviewOpinion": null,
    "refundTime": null,
    "failReason": null,
    "progressNodes": [
      { "nodeName": "提交申请", "status": "DONE", "time": "2026-09-28 12:00:00", "opinion": null },
      { "nodeName": "客服初审", "status": "DONE", "time": "2026-09-28 14:00:00", "opinion": "情况属实，同意退款" },
      { "nodeName": "财务复核", "status": "DOING", "time": null, "opinion": null },
      { "nodeName": "原路退款", "status": "TODO", "time": null, "opinion": null }
    ]
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`、`40607`（退款申请不存在或无权访问）

**幂等 / 并发 / 限流**：读接口。

---

### 5.10 J 组：通行证

#### API-C-036 我的通行证列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-036 |
| 名称 | 我的通行证列表 |
| 方法 + 路径 | `GET /api/passes` |
| 需求编号 | ME-009 |
| 业务规则 | `BR-PASS-001`（**七类型**）、`BR-PASS-007`（有效期）；索引 `idx_pass_user_status` |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 默认 | 示例 | 说明 |
|---|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | `1` | 页码 |
| `pageSize` | int | 否 | 20 | `10` | 每页条数，最大 100 |
| `status` | string | 否 | — | `UNUSED` | `UNUSED`/`EXPIRED`/`VOIDED`（**通行证为独立三值枚举，不复用 `ticket.status`；本期不可转让，无 `TRANSFERRING`/`TRANSFERRED`；核验不改状态，无 `USED`**） |
| `type` | string | 否 | — | `COSER_FREE` | `COSER_FREE`/`OFFICIAL_PHOTOGRAPHER`/`STAFF`/`EXHIBITOR`/`PARTNER`/`GUEST`/`PRESS` |

**Tab 对应**：全部；待使用 `UNUSED`；已使用 `USED`；已失效 `EXPIRED` **与** `VOIDED` **两者均归入此 Tab**。

**响应参数（`data`，分页结构）**

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `passId` | string | 通行证 ID |
| `passNo` | string | 通行证编号 |
| `type` | string | `COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` / `STAFF` / `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS` |
| `typeName` | string | 类型中文名（`COSER 自由行` / `官方摄影师` / `工作人员` / `参展商` / `合作伙伴` / `嘉宾` / `媒体`，与 `type` 七值一一对应） |
| `eventId` | string | 绑定活动 ID |
| `eventTitle` | string | 活动标题 |
| `coverUrl` | string | 活动封面 |
| `orgName` | string | 所属机构 / 社团（可空） |
| `realnameMask` | string | 持证人姓名脱敏 |
| `validStart` / `validEnd` | string | 有效期起止 |
| `status` | string | 通行证状态 |
| `statusText` | string | 状态中文名 |
| `actions` | array | 可用操作：`VIEW_QR` |

**请求示例**

```
GET /api/passes?status=UNUSED&pageNum=1&pageSize=10
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "list": [
      {
        "passId": "1880011223344640001",
        "passNo": "PS20261115000001",
        "type": "COSER_FREE",
        "typeName": "COSER 自由行",
        "eventId": "1880011223344556677",
        "eventTitle": "2026 星梦动漫嘉年华",
        "coverUrl": "https://cdn.manzhan.example.com/event/e1.jpg",
        "orgName": "星尘社",
        "realnameMask": "张*",
        "validStart": "2026-11-15 09:00:00",
        "validEnd": "2026-11-16 18:00:00",
        "status": "UNUSED",
        "statusText": "待使用",
        "actions": ["VIEW_QR"]
      }
    ],
    "total": 1,
    "pageNum": 1,
    "pageSize": 10,
    "hasNext": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40002`

**幂等 / 并发 / 限流**：读接口；仅返回 `user_id = 当前用户` 的通行证。

---

#### API-C-037 通行证详情

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-037 |
| 名称 | 通行证详情 |
| 方法 + 路径 | `GET /api/passes/{id}` |
| 需求编号 | ME-009 |
| 业务规则 | `BR-PASS-001`、`BR-PASS-008`（核销方式）；附录 8.2 二维码方案 |
| 鉴权 | 需登录（越权校验：`pass.user_id = 当前用户`） |
| 前置条件 | 无 |

**Path 参数**：`id`（通行证 ID，必填）

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `passId` | string | 通行证 ID |
| `passNo` | string | 通行证编号 |
| `qrToken` | string | 二维码签名串（前端生成二维码） |
| `qrVersion` | int | 二维码版本号 |
| `type` / `typeName` | string | 类型 / 类型中文名 |
| `eventId` / `eventTitle` | string | 活动 ID / 标题 |
| `eventStartTime` / `eventEndTime` | string | 活动起止时间 |
| `venue` | string | 场馆 |
| `orgName` | string | 所属机构 / 社团 |
| `realnameMask` | string | 持证人姓名脱敏 |
| `validStart` / `validEnd` | string | 有效期起止 |
| `status` / `statusText` | string | 状态 / 状态中文名 |
| `verifyCount` | int | 累计核验次数 |
| `firstVerifyTime` / `lastVerifyTime` | string | 首次 / 最近核验时间 |
| `revokeReason` | string | 吊销原因（可空） |
| `qrAvailable` | boolean | 当前是否可出示核验（有效期内 + `UNUSED`） |

**请求示例**

```
GET /api/passes/1880011223344640001
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "passId": "1880011223344640001",
    "passNo": "PS20261115000001",
    "qrToken": "eyJ2IjoxLCJ0IjoiUFMyMDI2MTExNTAwMDAwMSIsInMiOiI5YzFkMmUzZjRhNWIifQ.hmacsign",
    "qrVersion": 1,
    "type": "COSER_FREE",
    "typeName": "COSER 自由行",
    "eventId": "1880011223344556677",
    "eventTitle": "2026 星梦动漫嘉年华",
    "eventStartTime": "2026-11-15 09:00:00",
    "eventEndTime": "2026-11-16 18:00:00",
    "venue": "国家会展中心 5.1 馆",
    "orgName": "星尘社",
    "realnameMask": "张*",
    "validStart": "2026-11-15 09:00:00",
    "validEnd": "2026-11-16 18:00:00",
    "status": "UNUSED",
    "statusText": "待使用",
    "verifyCount": 0,
    "firstVerifyTime": null,
    "lastVerifyTime": null,
    "revokeReason": null,
    "qrAvailable": true
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40003`、`40906`（通行证不存在或无权访问）

**幂等 / 并发 / 限流**：读接口。

---

#### API-C-038 通行证申请提交

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-038 |
| 名称 | 通行证申请提交 |
| 方法 + 路径 | `POST /api/pass-applies` |
| 需求编号 | ME-009 |
| 业务规则 | `BR-PASS-002`（一活动一类型一份）、`003`（COSER_FREE 材料）、`004`（OFFICIAL_PHOTOGRAPHER 材料）、`005`（`STAFF`/`EXHIBITOR`/`PARTNER`/`GUEST`/`PRESS` 五类不面向 C 端申请，由主办方直接发放）、`006`（审核流）、`009`（七类持证人一律免门票） |
| 鉴权 | 需登录 + **需实名** |
| 前置条件 | 未持有该活动同类型有效通行证；无同项目非终态申请 |

**请求头**：`Authorization`、`X-Idempotency-Key`（必填）、`X-Request-Id`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `eventId` | string | 是 | `1880011223344556677` | 活动 ID | 存在且开放该类型申请 |
| `passType` | string | 是 | `COSER_FREE` | `COSER_FREE` / `OFFICIAL_PHOTOGRAPHER`；**`STAFF` / `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS` 五类不允许自助申请**（由主办方直接发放） | `BR-PASS-001` / `BR-PASS-005` / `BR-PASS-006` |
| `realnameId` | string | 是 | `1880011223344559001` | 申请人实名 ID | 归属当前用户且 `VERIFIED` |
| `orgName` | string | 否 | `星尘社` | 所属机构 / 社团 | 长度 ≤ 128 |
| `contactPhone` | string | 否 | `13800008888` | 联系电话（服务端脱敏存储） | 手机号格式 |
| `formData` | object | 是 | `{"coserName":"夜莺","socialUrl":"https://weibo.com/xxx"}` | 申请表单值（按类型要求：`COSER_FREE` 需 cos 照 / 角色名 / 社交主页；`OFFICIAL_PHOTOGRAPHER` 需作品集链接 / 设备清单） | `BR-PASS-003` / `BR-PASS-004` |
| `materials` | array | 条件 | — | 材料数组（cos 照、作品集等），结构同 `API-C-024` 的 `materials` | 按类型要求非空 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `passApplyId` | string | 申请单 ID |
| `applyNo` | string | 申请单号 |
| `passType` / `passTypeName` | string | 申请类型 / 中文名 |
| `auditStatus` | string | 固定 `PENDING`（审核中） |
| `auditStatusText` | string | `审核中` |
| `returnCount` | int | 退回重提次数（初始 0） |
| `submitTime` | string | 提交时间 |

**请求示例**

```json
POST /api/pass-applies
Authorization: Bearer <accessToken>
X-Idempotency-Key: 4d5e6f7a-8b9c-0d1e-2f3a-4b5c6d7e8f9a

{
  "eventId": "1880011223344556677",
  "passType": "COSER_FREE",
  "realnameId": "1880011223344559001",
  "orgName": "星尘社",
  "contactPhone": "13800008888",
  "formData": { "coserName": "夜莺", "socialUrl": "https://weibo.com/nightingale" },
  "materials": [
    { "materialType": "PHOTO", "materialName": "cos 作品 1", "fileUrl": "https://oss.manzhan.example.com/pass/p1.jpg", "fileType": "IMAGE", "fileSize": 320000, "sort": 0 }
  ]
}
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "passApplyId": "1880011223344650001",
    "applyNo": "PA20260928000001",
    "passType": "COSER_FREE",
    "passTypeName": "COSER 自由行",
    "auditStatus": "PENDING",
    "auditStatusText": "审核中",
    "returnCount": 0,
    "submitTime": "2026-09-28 13:10:00"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40110`、`40901`（类型不合法）、`40902`（重复申请）、`40903`（coser 材料不全）、`40904`（摄影师材料不全）、`40905`（STAFF 不可自助申请）、`40907`（活动未开放申请）、`40005`

**幂等 / 并发**：`uk_pa_user_type_event` 维度唯一（同用户同活动同类型仅 1 条非终态）；`X-Idempotency-Key` 防重复提交。

---

#### API-C-039 我的通行证申请列表

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-039 |
| 名称 | 我的通行证申请列表 |
| 方法 + 路径 | `GET /api/pass-applies` |
| 需求编号 | ME-009 |
| 业务规则 | `pass_apply.audit_status`：`PENDING`/`APPROVED`/`RETURNED`/`REJECTED`；索引 `idx_pa_user_type_event` |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Query 参数**

| 参数名 | 类型 | 必填 | 默认 | 示例 | 说明 |
|---|---|---|---|---|---|
| `pageNum` | int | 否 | 1 | `1` | 页码 |
| `pageSize` | int | 否 | 20 | `10` | 每页条数，最大 100 |
| `auditStatus` | string | 否 | — | `PENDING` | 审核状态筛选 |

**响应参数（`data`，分页结构）**

**`list[]` 元素**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `passApplyId` | string | 申请单 ID |
| `applyNo` | string | 申请单号 |
| `passType` / `passTypeName` | string | 类型 / 中文名 |
| `eventId` / `eventTitle` | string | 活动 ID / 标题 |
| `auditStatus` / `auditStatusText` | string | 审核状态 / 中文名 |
| `auditOpinion` | string | 审核意见（退回/未通过时非空） |
| `returnCount` | int | 退回重提次数 |
| `canResubmit` | boolean | 是否可重新提交（`RETURNED` 且未超次数） |
| `passId` | string | 审核通过后生成的通行证 ID（可空） |
| `auditTime` | string | 审核时间（可空） |
| `submitTime` | string | 提交时间 |

**请求示例**

```
GET /api/pass-applies?auditStatus=PENDING&pageNum=1&pageSize=10
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "list": [
      {
        "passApplyId": "1880011223344650001",
        "applyNo": "PA20260928000001",
        "passType": "COSER_FREE",
        "passTypeName": "COSER 自由行",
        "eventId": "1880011223344556677",
        "eventTitle": "2026 星梦动漫嘉年华",
        "auditStatus": "PENDING",
        "auditStatusText": "审核中",
        "auditOpinion": null,
        "returnCount": 0,
        "canResubmit": false,
        "passId": null,
        "auditTime": null,
        "submitTime": "2026-09-28 13:10:00"
      }
    ],
    "total": 1,
    "pageNum": 1,
    "pageSize": 10,
    "hasNext": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40002`

**幂等 / 并发 / 限流**：读接口。

---

### 5.11 K 组：转让（票券）

> **范围界定**：转让仅作用于 `ticket`（票券）。**通行证不可转让**（产品决策 #4），故无 `/api/passes/**/transfer` 接口。

#### API-C-040 发起票券转让

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-040 |
| 名称 | 发起转让 |
| 方法 + 路径 | `POST /api/transfers` |
| 需求编号 | ME-012 |
| 业务规则 | `BR-MSG-010`（发起条件）、`BR-MSG-012`（一票一码唯一归属）、`BR-MSG-014`（原票券 `TRANSFERRED`）、`BR-VAL-043` |
| 鉴权 | 需登录 + 需实名 |
| 前置条件 | 票券归属当前用户；`status = UNUSED`；`used_count = 0`；未过期；未在退款流程；未超过转让次数上限 |

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `ticketId` | string | 是 | `1880011223344580001` | 票券 ID | 归属当前用户且满足发起条件（`BR-MSG-010`） |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `transferId` | string | 转让单 ID |
| `transferNo` | string | 转让单号 |
| `ticketId` / `ticketNo` | string | 票券 ID / 票券码 |
| `status` | string | `PENDING`（待领取） |
| `statusText` | string | `待领取` |
| `transferCode` | string | 领取码 / 领取链接 token（用于分享；对接小程序分享卡片） |
| `expireTime` | string | 领取截止时间（发起 + 24 小时，可配置） |
| `initiateTime` | string | 发起时间 |

**请求示例**

```json
POST /api/transfers
Authorization: Bearer <accessToken>

{ "ticketId": "1880011223344580001" }
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "transferId": "1880011223344660001",
    "transferNo": "TR20260928000001",
    "ticketId": "1880011223344580001",
    "ticketNo": "TK20261115000001",
    "status": "PENDING",
    "statusText": "待领取",
    "transferCode": "tc_9f8e7d6c5b4a39281706",
    "expireTime": "2026-09-29 12:00:00",
    "initiateTime": "2026-09-28 12:00:00"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40110`、`40003`、`40811`（已核销/已失效/退款中）、`40814`（已转让过）、`40608`（退款中）

**幂等 / 并发**：同一票券同时最多 1 条 `PENDING` 转让单；发起后原票券 `status → TRANSFERRING`，二维码**临时冻结**（不可核销）。

---

#### API-C-041 转让详情

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-041 |
| 名称 | 转让详情（领取页） |
| 方法 + 路径 | `GET /api/transfers/{id}` |
| 需求编号 | ME-012 |
| 业务规则 | 3.7 转让状态机；`BR-MSG-011`（领取条件） |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Path 参数**：`id`（转让单 ID，必填）

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `transferId` | string | 转让单 ID |
| `transferNo` | string | 转让单号 |
| `bizType` | string | 固定 `TICKET` |
| `ticketId` / `ticketNo` | string | 票券 ID / 票券码（票券码在领取成功前对非发起人**脱敏或不下发**，可配置） |
| `eventId` / `eventTitle` | string | 活动 ID / 标题 |
| `coverUrl` | string | 活动封面 |
| `sessionName` | string | 场次名称 |
| `ticketTypeName` | string | 票种名称 |
| `fromUserName` | string | 发起人昵称（脱敏展示，如 `阿宅**`） |
| `status` | string | `PENDING`/`CLAIMED`/`CANCELLED`/`EXPIRED` |
| `statusText` | string | 状态中文名 |
| `expireTime` | string | 领取截止时间 |
| `claimable` | boolean | 当前用户是否可领取（已登录 + 已实名 + 非发起人 + `PENDING` + 未过期） |
| `isSelf` | boolean | 是否为当前用户发起的转让 |

**请求示例**

```
GET /api/transfers/1880011223344660001
Authorization: Bearer <accessToken>
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "transferId": "1880011223344660001",
    "transferNo": "TR20260928000001",
    "bizType": "TICKET",
    "ticketId": "1880011223344580001",
    "ticketNo": "TK20261115000001",
    "eventId": "1880011223344556677",
    "eventTitle": "2026 星梦动漫嘉年华",
    "coverUrl": "https://cdn.manzhan.example.com/event/e1.jpg",
    "sessionName": "11月15日",
    "ticketTypeName": "单日普通票",
    "fromUserName": "阿宅**",
    "status": "PENDING",
    "statusText": "待领取",
    "expireTime": "2026-09-29 12:00:00",
    "claimable": true,
    "isSelf": false
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40812`（转让已过期/不存在）

**幂等 / 并发 / 限流**：读接口。

---

#### API-C-042 领取转让

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-042 |
| 名称 | 领取转让 |
| 方法 + 路径 | `POST /api/transfers/{id}/claim` |
| 需求编号 | ME-012 |
| 业务规则 | `BR-MSG-011`（领取条件：已实名、非本人）、`BR-MSG-012`（**一票一码唯一归属，并发仅一人成功**）、`BR-MSG-013`（实名归属转移） |
| 鉴权 | 需登录 + 需实名 |
| 前置条件 | 转让单 `status = PENDING` 且未过期；领取人 ≠ 发起人；领取人已实名 |

**Path 参数**：`id`（转让单 ID，必填）

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `realnameId` | string | 是 | `1880011223344559002` | 领取人实名 ID（归属当前用户且 `VERIFIED`） | `BR-MSG-011` |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `transferId` | string | 转让单 ID |
| `status` | string | `CLAIMED` |
| `statusText` | string | `已领取` |
| `newTicketId` | string | **新生成的票券 ID**（归属领取人） |
| `newTicketNo` | string | 新票券码 |
| `ticketTypeName` | string | 票种名称 |
| `sessionName` | string | 场次名称 |
| `entryLimit` | int | 入场次数上限（继承原值） |
| `usedCount` | int | 已入场次数（继承原值） |
| `claimTime` | string | 领取时间 |
| `validUntil` | string | 票券有效期（`expire_time`） |

**请求示例**

```json
POST /api/transfers/1880011223344660001/claim
Authorization: Bearer <accessToken>

{ "realnameId": "1880011223344559002" }
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "transferId": "1880011223344660001",
    "status": "CLAIMED",
    "statusText": "已领取",
    "newTicketId": "1880011223344580003",
    "newTicketNo": "TK20260928000003",
    "ticketTypeName": "单日普通票",
    "sessionName": "11月15日",
    "entryLimit": 1,
    "usedCount": 0,
    "claimTime": "2026-09-28 12:05:00",
    "validUntil": "2026-11-15 18:00:00"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40110`、`40812`（未实名/领取自己/已过期）、`40813`（已被他人领取）

**幂等 / 并发**
- **并发**：分布式锁 `biz:lock:transfer:claim:{transferId}`，仅第一个请求成功，其余返回 `40813`。
- **事务**：原票券 `status → TRANSFERRED`（终态归档，二维码立即失效）；**新建**一张 `UNUSED` 票券（新 `ticket_no` / 新 HMAC 二维码）归属领取人；`realname_id` 改为领取人实名（`BR-MSG-013`）。全站同一时刻仅有 1 个有效码（`BR-MSG-012`）。
- **幂等**：同一领取人重复领取同一单返回已生成的 `newTicketId`。

---

### 5.12 L 组：通用

#### API-C-043 文件上传

| 项 | 内容 |
|---|---|
| 接口编号 | API-C-043 |
| 名称 | 文件上传（报名 / 通行证材料） |
| 方法 + 路径 | `POST /api/files/upload` |
| 需求编号 | SIG-005 / ME-009 |
| 业务规则 | `BR-SIG-005`（附件规格：单文件 ≤ 10MB、格式 `jpg/jpeg/png/pdf`、数量 ≤ 5）**+ 文件魔数须与扩展名一致**（2026-10-12 补，防「改后缀绕过」） |
| 鉴权 | 需登录 |
| 前置条件 | 无 |

**Content-Type**：`multipart/form-data`

**Body 参数**

| 参数名 | 类型 | 必填 | 示例 | 说明 | 校验规则 |
|---|---|---|---|---|---|
| `file` | file | 是 | `photo.jpg` | 文件二进制 | 大小 ≤ `upload.max_size_mb`（默认 10MB）；扩展名/魔数白名单 `jpg/jpeg/png/pdf` |
| `bizType` | string | 否 | `SIGNUP` | 业务类型：`SIGNUP`（报名材料）/ `PASS_APPLY`（通行证材料）/ `AVATAR`（头像）/ `MESSAGE`（留言图片） | 枚举内 |
| `materialType` | string | 否 | `PHOTO` | 材料类型（`bizType = SIGNUP` 时），取值同 `signup_material.material_type` | 枚举内 |

**响应参数（`data`）**

| 字段名 | 类型 | 说明 |
|---|---|---|
| `fileUrl` | string | 文件访问地址（object key / URL，落库用） |
| `fileName` | string | 原始文件名 |
| `fileSize` | long | 文件大小（字节） |
| `fileType` | string | `IMAGE` / `PDF` / `DOC` / `OTHER` |
| `contentType` | string | MIME 类型 |
| `sha256` | string | 文件 SHA-256（幂等去重键） |

**请求示例**

```
POST /api/files/upload
Authorization: Bearer <accessToken>
Content-Type: multipart/form-data; boundary=----WebKitFormBoundary

------WebKitFormBoundary
Content-Disposition: form-data; name="file"; filename="photo.jpg"
Content-Type: image/jpeg

<binary>
------WebKitFormBoundary
Content-Disposition: form-data; name="bizType"

SIGNUP
------WebKitFormBoundary--
```

**响应示例**

```json
{
  "code": 0,
  "message": "success",
  "data": {
    "fileUrl": "https://oss.manzhan.example.com/signup/2026/09/a1b2c3d4.jpg",
    "fileName": "photo.jpg",
    "fileSize": 204800,
    "fileType": "IMAGE",
    "contentType": "image/jpeg",
    "sha256": "9f8e7d6c5b4a39281706a1b2c3d4e5f6"
  },
  "traceId": "8f3a1c9e4b7d4e2f"
}
```

**错误码**：`40001`、`40002`、`40006`（上传失败）、`40712`（文件过大 / 格式不支持）

**幂等 / 并发 / 限流**
- **幂等**：按文件 `sha256` 去重，命中返回同一 `fileUrl`（不重复占用存储）。
- **限流**：30 次/小时/用户。
- **安全**：扩展名 + 魔数双校验；图片重编码去除 EXIF；存储外置 OSS/MinIO，下载走**签名 URL**（有效期 15 分钟，可配置）。

---

## 6. P1 / P2 接口清单（仅清单，不展开字段）

| 接口编号 | 方法 | 路径 | 用途 | 需求编号 | 优先级 |
|---|---|---|---|---|---|
| API-C-101 | GET | `/api/banners` | 首页 / 活动详情 Banner 轮播（按 `position` 查询） | TIC-001 | P1 |
| API-C-102 | GET | `/api/events/{id}/announcement` | 活动级公告（高频变更，与 `cms_config` 区分） | TIC-005 | P1 |
| API-C-103 | PUT | `/api/signup-records/{id}` | 报名退回后重新提交（`RETURNED → PENDING`，限 `signup.max_resubmit` 次） | SIG-007 | P1 |
| API-C-104 | POST | `/api/signup-records/{id}/checkin` | 现场自助签到（`checked_in=0` 且 `APPROVED`） | SIG-008 | P1 |
| API-C-105 | PUT | `/api/user/signup-remind` | 报名进度提醒设置（订阅消息授权状态记录） | SIG-003 | P1 |
| API-C-106 | GET | `/api/coupons` | 优惠券列表（可用 / 过期） | ME-010 | P1 |
| API-C-107 | POST | `/api/redeem` | 兑换码兑换票券 / 权益（兑换幂等） | ME-011 | P1 |
| API-C-108 | POST | `/api/messages/{id}/report` | 留言举报（同一用户对同一留言仅一次） | TIC-013 | P1 |
| API-C-109 | GET | `/api/my/messages` | 我的留言列表 | TIC-013 | P1 |
| API-C-110 | POST | `/api/pass-applies/{id}/resubmit` | 通行证申请退回后重新提交 | ME-009 | P1 |
| API-C-111 | DELETE | `/api/transfers/{id}` | 取消转让（发起人主动取消，原票券回 `UNUSED`） | ME-012 | P1 |
| API-C-112 | GET | `/api/my/transfers` | 我发起 / 我领取的转让记录列表 | ME-012 | P1 |
| API-C-113 | GET | `/api/orders/{id}/pay-status` | 支付结果主动查询（回调丢失兜底，前端轮询） | TIC-010 | P1 |
| API-C-114 | GET | `/api/cms/config?group=xxx` | 客服配置 / 关注公众号配置（微信客服、电话、工作时间） | ME-014 / ME-015 | P1 |
| API-C-115 | GET | `/api/cms/agreement` | 用户协议 / 隐私政策（协议版本管理） | SYS-004 | P1 |
| API-C-116 | GET | `/api/dict/{dictCode}` | 通用字典项（前端下拉/标签文案统一来源） | SYS-004 | P1 |
| API-C-117 | POST | `/api/user/phone` | 绑定手机号（微信手机号快捷验证，密文存储） | SYS-002 | P2 |
| API-C-118 | POST | `/api/user/cancel` | 账号注销（合规预留，`user.status = CANCELLED`） | SYS-002 | P2 |
| API-C-119 | POST | `/api/subscribe/template` | 订阅消息模板 ID 下发与授权记录 | SIG-003 / SIG-007 | P2 |
| API-C-120 | GET | `/api/events/{id}/venue-map` | 场馆地图 / 导航（经纬度，**待确认是否启用**） | TIC-005 | P2 |
| API-C-121 | GET | `/api/volunteer/profile` | 我的志愿者档案（`exists=false` 为未建档空态，不自动建档；`level` 派生 NEW/SENIOR；`exclusiveQualified` 专属资格标识） | ME-VOL-01 | P1 |
| API-C-122 | GET | `/api/volunteer/pass-events` | 可申证活动列表（`signup_item.category=VOLUNTEER` ⊕ 活动与本人申证状态；`canApply` 服务端判定） | ME-VOL-01 | P1 |
| API-C-123 | POST | `/api/volunteer/pass-apply` | 提交志愿者通行证申证（`passType` 固定 `VOLUNTEER`；须有 ACTIVE 档案 `41303` / 未拉黑 `41302`；审核与到岗确认在管理端，BR-VOL-007） | ME-VOL-01 | P1 |
| API-C-124 | GET | `/api/volunteer/pass-applies` | 我的志愿者申证进度（等价 API-C-039 `passType=VOLUNTEER` 过滤视图） | ME-VOL-01 | P1 |
| API-C-125 | GET | `/api/dict?codes=a,b,c` | **批量**通用字典项（2026-10-13 新增）。返回 `{dictCode: [{value,label}]}`；未知编码返回空数组不报错 | SYS-004 | P1 |
> **2026-10-13 字典实装对 §4「鉴权」列的变更**：
>
> | 接口 | 原口径 | 现口径 | 理由 |
> |---|---|---|---|
> | `API-C-116 GET /api/dict/{dictCode}` | **需登录** | **免登录（白名单）** | 小程序首屏的首页 / 活动列表 / 活动详情都要按 `event_status` / `ticket_status` / `signup_item_status` 渲染文案；要求登录意味着**游客第一屏全是原始枚举值**（`ON_SALE` 而不是「已上架」）。与 `/api/cms/config`、`/api/banners` 放行同源：未登录用户同样需要看懂页面 |
> | `API-C-125 GET /api/dict?codes=` | — | **免登录（白名单）**，新增 | 同上；且「批量」是「字典全局可用」能落地的前提——首屏要同时渲染七八组，逐个调 116 就是七八次往返 |
>
> **安全前提**：字典是纯展示元数据（`label` / `sort` / 标签色），不含 `remark` / `isSystem`
> 等内部字段，也不含任何用户数据；且 `DictController` **只有 GET、没有写端点**
> （唯一写入口在管理端 `/api/admin/system/dicts`），故免登录不扩大任何数据面。
>
> **原口径的自我评估**：`DictController` 类注释曾写「不向匿名开放可避免被批量爬取用于
> 构造枚举攻击面」。该顾虑**不成立**——攻击者要构造枚举攻击面，需要的恰恰是**业务表里的
> 真实取值**，而那些值本来就在列表接口的响应里（订单列表会返回 `status: "PENDING_PAY"`）。
> 字典反而是这些取值的**文档**，挡掉它挡不住枚举本身。

> **V2 志愿者批次补登记（2026-10-13）**：`API-C-121~124` 为志愿者档案页（对标黑卡福利页形态）四端点；
> 同时 `API-C-038` 的 `passType` 白名单**由两值扩为三值**（+`VOLUNTEER`），
> `API-C-039` 新增可选 `passType` 查询参数。业务裁决见 `BUSINESS-RULES.md` §4.10 BR-VOL-001~007：
> 档案全局一人一档；有效出勤 = 报名 APPROVED + 签到（流水幂等）；满 3 次且无违规自动点亮专属资格；
> 资格不失效不降级、每届入场仍须逐届申证（运营人工审核含到岗确认）；
> 拉黑 = 档案整体 BLACKLISTED（禁报名志愿者、购票入场不受影响）。
> 错误码新增 `413xx` 号段（志愿者档案）：`41301` 档案不存在 / `41302` 已拉黑 / `41303` 无档案。

> **明确排除（本期不提供接口）**：积分中心 / 积分账户 / 积分流水 / 积分抵扣（`PTS-001~004`，本期不做）；黑卡会员与等级权益（`ME-017`，本期不做）；实体票认证（`ME-016`，本期不做）；多主办方 / 租户相关接口（单体主办方自营）。

---

## 7. 鉴权与权限说明

### 7.1 JWT 结构

**Header**

```json
{ "alg": "HS256", "typ": "JWT" }
```

**Payload（Claims）**

| Claim | 类型 | 说明 |
|---|---|---|
| `sub` | string | 主体标识，= `userId`（字符串） |
| `userId` | string | 用户主键 `user.id` |
| `openid` | string | 微信小程序 openid |
| `typ` | string | `ACCESS` / `REFRESH` |
| `jti` | string | 令牌唯一 ID（用于黑名单 / 刷新轮换） |
| `iat` | long | 签发时间（秒） |
| `exp` | long | 过期时间（秒） |

> **签名密钥**：`jwt.c.secret`（C 端专用）；管理端使用 `jwt.admin.secret`，两者**必须不同**，令牌互不通用（`ARCHITECTURE.md` 第 4 章）。密钥走环境变量，不入库、不入 Git。

### 7.2 令牌有效期与刷新策略

| 项 | 约定 |
|---|---|
| accessToken | **2 小时**（`jwt.c.access-ttl-seconds = 7200`，可配置；**已裁决 2026-10-01**） |
| refreshToken | **30 天**（`jwt.c.refresh-ttl-seconds = 2592000`，可配置；**已裁决 2026-10-01**） |
| 刷新方式 | `POST /api/auth/refresh` 携带 refreshToken → 返回**新 accessToken + 新 refreshToken**（轮换） |
| 旧令牌处理 | 刷新后旧 refreshToken 立即失效（Redis `c:refresh:{jti}` 标记已用，TTL 同 refreshToken） |
| 会话失效 | 用户封禁 / 注销 → 清 Redis `c:session:{userId}`，accessToken 立即失效（**封禁即时生效**） |
| 前端策略 | 收到 `401` + `40001` → 自动静默刷新一次；刷新失败 → 清理本地令牌并引导重新登录 |

### 7.3 免登录白名单

见 2.2 节。原则：**浏览类只读接口免登录**（活动列表/详情/场次/票种/报名项目/留言列表/Banner/协议文案）；**交易类、资产类、写操作全部需登录**；**购票、支付、申请退票、发起/领取转让、通行证申请需已实名**。

### 7.4 实名门槛矩阵（`BUSINESS-RULES.md` 8.1）

| 操作 | 未登录 | 已登录未实名 | 已实名 | 归属校验 |
|---|:--:|:--:|:--:|---|
| 浏览活动 / 票种 / 留言 | ✅ | ✅ | ✅ | — |
| 加入购物车 | ❌ | ✅ | ✅ | — |
| **创建订单** | ❌ | ❌（`40110` 引导实名） | ✅ | — |
| **发起支付** | ❌ | ❌ | ✅ | 仅本人订单 |
| 查看订单 / 票券 | ❌ | ✅ | ✅ | 仅本人 |
| **取消订单** | ❌ | ❌ | ✅ | 仅本人订单 |
| 报名提交 | ❌ | ✅ | ✅ | — |
| 报名记录查询 | ❌ | ✅ | ✅ | 仅本人 |
| **提交退票申请** | ❌ | ❌ | ✅ | 仅本人订单 |
| 实名管理 | ❌ | ✅ | ✅ | 仅本人 |
| 发布留言 | ❌ | ✅ | ✅ | — |
| **发起转让 / 领取转让** | ❌ | ❌ | ✅ | 仅本人凭证 / 非本人发起 |
| **通行证申请** | ❌ | ❌ | ✅ | — |

### 7.5 越权校验（资源归属）

| 资源 | 校验规则 | 失败返回 |
|---|---|---|
| 订单 | `order.user_id = 当前 userId` | `403` + `40216` |
| 票券 | `ticket.user_id = 当前 userId` | `403` + `40216` |
| 退款单 | `refund_apply.user_id = 当前 userId` | `403` + `40607` |
| 报名记录 | `signup_record.user_id = 当前 userId` | `403` + `40714` |
| 实名 | `realname.user_id = 当前 userId` | `403` + `40111` |
| 购物车项 | `cart_item.user_id = 当前 userId` | `403` + `41012` |
| 通行证 | `pass.user_id = 当前 userId` | `403` + `40906` |
| 通行证申请 | `pass_apply.user_id = 当前 userId` | `403` + `40906` |

> 实现约定：Controller 层注入 `userId`（`manzhan-domain` 只接收已解析的身份参数，**不直接读 `SecurityContextHolder`**，见 `ARCHITECTURE.md` 第 4 章）；所有查询 SQL 强制带 `user_id` 条件。

---

## 8. 附录

### 8.1 枚举值对照表（前后端共享）

> 存储形式一律 `VARCHAR` 字符串枚举名；`dict_data` 按此初始化，前端标签文案可由字典下发。**本表为 C 端契约使用口径**。

**订单 `order.status`**

| 值 | 中文名 | 前端 Tab | 说明 |
|---|---|---|---|
| `PENDING_PAY` | 待支付 | 待支付 | 已锁库存，等待支付 |
| `PAID` | 已支付 | 处理中 | 支付成功已出票 |
| `CLOSED` | 已关闭 | 已完成 | 超时 / 取消 / 运营关单，库存已释放 |
| `REFUND_APPLYING` | 退款处理中 | 售后 | 存在处理中的退款申请 |
| `REFUNDED` | 已退款 | 售后 | 全额退款完成 |
| `COMPLETED` | 已完成 | 已完成 | 票券全部核销或活动结束 |

**票券 `ticket.status`**

| 值 | 中文名 | 前端 Tab | 说明 |
|---|---|---|---|
| `UNUSED` | 待使用 | 待使用 | 仍可入场（`used_count < entry_limit`） |
| `USED` | 已使用 | 已使用 | 入场次数已用尽 |
| `EXPIRED` | 已失效 | 已失效 | **场次有效期届满的自然失效**（前端文案「已失效」） |
| `TRANSFERRING` | 转让中 | 转让中 | 存在进行中的转让 |
| `TRANSFERRED` | 已转让 | 已转让 | 已完成转让，归属接收人 |
| **`VOIDED`** | **已作废** | 已失效 | **被强制终止（退款作废 / 管理端人工作废），不可入场、不可转让**（团队最终口径；前端文案「已作废」；与 `EXPIRED` 同归「已失效」Tab 但文案区分，见下方冲突说明） |

**报名 `signup_record.status`**

| 值 | 中文名 | 前端 Tab |
|---|---|---|
| `PENDING` | 申请中 | 申请中 |
| `APPROVED` | 已通过 | 已通过 |
| `RETURNED` | 已退回 | 退回 |
| `REJECTED` | 未通过 | 未通过 |

**退款 `refund_apply.status`**

| 值 | 中文名 | 说明 |
|---|---|---|
| `APPLIED` | 待初审 | C 端提交后初始状态 |
| `FIRST_APPROVED` | 待复核 | 初审通过，等待财务复核 |
| `APPROVED` | 待退款 | 复核通过，等待执行退款 |
| `REFUNDING` | 退款中 | 已调用微信退款 API |
| `REFUNDED` | 已退款 | 退款成功（终态） |
| **`FAILED`** | **退款失败待人工** | 微信退款失败，等待人工重试；**可经人工重试回到 `REFUNDING`**，重试成功转 `REFUNDED`、判定不可退转 `REJECTED`；**对外展示文案为「退款处理中，请稍后关注」**（团队最终口径；见下方冲突说明） |
| `REJECTED` | 已驳回 | 初审/复核驳回或人工终止（终态） |

**通行证 `pass.type`（八值，口径以硬约束 #4 与 `BR-PASS-001` 为准；V2 由七值扩展 +`VOLUNTEER`）**

| 值 | 中文名 | 说明 |
|---|---|---|
| `COSER_FREE` | COSER 自由行凭证 | 身份类资格凭证；**走 C 端申请 + 资质审核**（`BR-PASS-003`） |
| `OFFICIAL_PHOTOGRAPHER` | 官方摄影师凭证 | 身份类资格凭证；**走 C 端申请 + 资质审核**（`BR-PASS-004`） |
| `VOLUNTEER` | 志愿者凭证（**V2 新增**，自 STAFF 拆分） | 身份类资格凭证；**走 C 端档案页逐届申证**（`API-C-123`，须有 ACTIVE 志愿者档案，`BR-VOL-006`）；免门票，凭实体通行证入场，电子证仅作人证一致性核验 |
| `STAFF` | 工作人员凭证（**V2 起不含志愿者**） | 身份类资格凭证；由主办方发放，不面向 C 端自助申请；免门票，凭实体通行证入场，电子证仅作人证一致性核验 |
| `EXHIBITOR` | 摊位摊主 / 参展商凭证 | 身份类资格凭证；由主办方发放，不面向 C 端自助申请；免门票，凭实体通行证入场，电子证仅作人证一致性核验 |
| `PARTNER` | 合作伙伴凭证 | 身份类资格凭证；由主办方发放，不面向 C 端自助申请；免门票，凭实体通行证入场，电子证仅作人证一致性核验 |
| `GUEST` | 嘉宾凭证 | 身份类资格凭证；由主办方发放，不面向 C 端自助申请；免门票，凭实体通行证入场，电子证仅作人证一致性核验 |
| `PRESS` | 媒体凭证 | 身份类资格凭证；由主办方发放，不面向 C 端自助申请；免门票，凭实体通行证入场，电子证仅作人证一致性核验 |

> **八类一致语义（`BR-PASS-001` / `BR-PASS-009` / `pass.exempt_ticket=true`）**：
> - **一律免门票**：八类持证人均免门票，凭**实体通行证**入场；**电子通行证不承担入场凭证职责**，只做「持证人即本人、且与实体证显示信息相符」的一致性核验。
> - **一律不可转让**：`pass.status` 无 `TRANSFERRING` / `TRANSFERRED`，转让接口仅接受 `ticket`（硬约束 #4）。
> - **核验不改状态**：核验只确认身份，`pass.status` 保持 `UNUSED`，可反复核验（`verifyCount` 累加）。
> - **获取路径二分**：`COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` / `VOLUNTEER` 三类走 C 端申请 + 管理端资质审核（落 `pass_apply`，`BR-VOL-006`）；`STAFF` / `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS` 五类由主办方直接发放，**不产生 `pass_apply` 记录**（`BR-PASS-005` / `BR-PASS-006`）。
> - **权威来源**：本节 1.1 硬约束 #4、`BUSINESS-RULES.md` §1 #4（`BR-PASS-001` / `BR-PASS-009`）、`DATA-MODEL.md` §6 `pass.type` 八行枚举。数据库列 `pass.type VARCHAR(32)` / `pass_apply.pass_type VARCHAR(32)` 容量充足，**八值无需改列**（V2 仅对齐列注释与字典）。
> - **修订记录**：2026-10-01 本节原仅列 3 值（漏 `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS`），与上述权威来源不一致，按硬约束 #4 补齐为七值（见 `IMPLEMENTATION-GAP-AUDIT.md` §5.1）；2026-10-13 V2 志愿者批次由七值扩为八值（+`VOLUNTEER`，`STAFF` 文案收窄为「工作人员」）。

**通行证 `pass.status`（独立三值枚举，不复用 `ticket.status`）**：`UNUSED`（待使用）/ `EXPIRED`（已失效）/ `VOIDED`（已作废）。**本期通行证不可转让**，无 `TRANSFERRING` / `TRANSFERRED`；**核验不改状态**，故无「已核验」态。C 端展示 **3 个 Tab**（全部 / 待使用 / 已失效，其中 `EXPIRED` 与 `VOIDED` 同归「已失效」）。**核验详情由 `verifyCount` + `firstVerifyTime` + `lastVerifyTime` 承载**。

**活动 `event.status`**：`DRAFT` / `PENDING_REVIEW` / `ON_SALE` / `OFF_SHELF` / `FINISHED`（C 端仅可见 `ON_SALE`）。

**其他**

| 枚举组 | 取值 |
|---|---|
| `event.event_type` | `TICKET` / `SIGNUP` / `MIXED` |
| `ticket_type.ticket_category` | `NORMAL` / `VIP`（**仅二值**） |
| `ticket_type.status` | `DRAFT` / `ON_SALE` / `OFF_SHELF` / `SOLD_OUT` |
| `ticket_type.session_bind_type` | `EVENT_WIDE` / `SINGLE_SESSION` |
| `ticket_type.limit_scope` | `PER_EVENT` / `PER_SESSION` / `PER_TICKET_TYPE` |
| `ticket.source` | `PURCHASE` / `GIFT` / `TRANSFER` / `REDEEM` / `COMPENSATE` |
| `ticket.void_reason` | `REFUND`（退款作废）/ `ADMIN_VOID`（管理端作废） |
| `realname.id_type` | `ID_CARD`（本期唯一开放）/ `PASSPORT` / `HK_MACAO_PASS` / `TAIWAN_PASS` / `FOREIGNER_PERM` / `OTHER` |
| `realname.verify_status` | `UNVERIFIED` / `VERIFIED` / `FAILED` |
| `cart_item.status` | `VALID` / `INVALID` |
| `order.pay_type` | `WXPAY` |
| `order.source` | `MINIAPP` |
| `refund_apply.reason_type` | `CHANGE_PLAN` / `BUY_MISTAKE` / `EVENT_CHANGE` / `DUPLICATE` / `OTHER` |
| `signup_item.status` | `DRAFT` / `NOT_STARTED` / `SIGNING` / `CLOSED` / `FINISHED` |
| `signup_material.material_type` | `ID_CARD` / `PHOTO` / `WORK_PROOF` / `PORTFOLIO` / `OTHER` |
| `signup_material.file_type` | `IMAGE` / `PDF` / `DOC` / `OTHER` |
| `signup_record.checkin_type` | `SELF` / `ADMIN` |
| `message.intercept_type` | `NONE` / `REJECT` / `REVIEW` / `REPLACE` |
| `message.status` | `PENDING` / `VISIBLE` / `HIDDEN` / `DELETED` |
| `pass_apply.audit_status` | `PENDING` / `APPROVED` / `RETURNED` / `REJECTED` |
| `transfer_record.status` | `PENDING` / `CLAIMED` / `CANCELLED` / `EXPIRED` |
| `banner.position` | `HOME_TOP` / `EVENT_DETAIL` / `SIGNUP_TOP` |
| `banner.jump_type` | `EVENT` / `URL` / `PAGE` / `NONE` |
| `common.enable_status` | `ENABLED` / `DISABLED` |

> **⚠ 枚举口径与上游文档的差异（已按团队最终裁决执行，需回填上游文档）**
> 1. **`ticket.status = VOIDED`（已裁决）**：采用 **6 值**（`UNUSED` / `USED` / `EXPIRED` / `TRANSFERRING` / `TRANSFERRED` / `VOIDED`）。与 `DATA-MODEL.md` 5.4.1 / `BUSINESS-RULES.md` C-1·D-16 的「5 值、作废映射为 `EXPIRED` + `void_reason`」不一致，**需回填上述文档**。
>    - 语义区分：`EXPIRED` = 场次有效期届满的**自然失效**；`VOIDED` = **被强制终止**（退款作废 / 管理端人工作废）。
>    - `voidReason` 取值仅 `REFUND` / `ADMIN_VOID`，**不是状态值**；仅 `status = VOIDED` 时非空。
>    - C 端「已失效」Tab 同时包含 `EXPIRED` 与 `VOIDED`，前端文案分别为「已失效」/「已作废」。
> 2. **`refund_apply.status = FAILED`（已裁决）**：采用 **7 值**（`APPLIED` / `FIRST_APPROVED` / `APPROVED` / `REFUNDING` / `REFUNDED` / `FAILED` / `REJECTED`）。与 `BUSINESS-RULES.md` D-03·C-2「退款失败不是独立状态，停留 `REFUNDING`」不一致，**需回填 `BUSINESS-RULES.md`**。
>    - `FAILED` = 退款失败**待人工**，可经人工重试回到 `REFUNDING`；对外展示文案统一为「退款处理中，请稍后关注」，不向用户暴露「失败」字样。
> 3. **通行证不可转让（已裁决）**：按团队硬约束 #4 执行，无通行证转让接口。与 `DATA-MODEL.md` U7（已关闭）及 `BUSINESS-RULES.md` `BR-PASS-010`「仅 `COSER_FREE` 允许转让」不一致，**需回填上述文档**（`pass.status` 中 `TRANSFERRING`/`TRANSFERRED` 本期 C 端不展示、不产生）。

---

### 8.2 票券二维码生成与校验方案

**设计目标**：防伪造、防重放、防截图冒用、支持补发失效旧码、支持弱网手工输码兜底。

#### 8.2.1 二维码 payload

`qrToken` 为 **Base64Url(JSON) + "." + HMAC-SHA256 签名**（三段式），内容如下：

```json
{
  "v": 1,
  "t": "TK20261115000001",
  "k": "TICKET",
  "e": 1794746400
}
```

| 字段 | 含义 |
|---|---|
| `v` | `qr_version`（二维码版本号；补发 +1，旧码校验失败） |
| `t` | `ticket_no`（票券码，全局唯一，核销点查键） |
| `k` | 凭证类型，`TICKET`（票券）/ `PASS`（通行证），核销端据此路由 `verifyTicket()` / `verifyPass()` |
| `e` | 过期时间戳（秒）= `ticket.expire_time`，前端据此展示与提前提示 |

**签名算法**

```
signContent = "{v}.{t}.{k}.{e}"
signature   = Base64Url( HMAC-SHA256(signContent, qr.sign.secret) )
qrToken     = Base64Url( signContent ) + "." + signature
```

| 项 | 约定 |
|---|---|
| 密钥 | `qr.sign.secret`（独立于 JWT 密钥），走环境变量，不入库不入 Git |
| 算法 | HMAC-SHA256，签名比对使用**常量时间比较**（防时序攻击） |
| 长度 | `qr_token` ≤ 128 字符（`DATA-MODEL.md` 5.4.1） |

#### 8.2.2 生成时机

| 时机 | 动作 |
|---|---|
| 支付成功出票 | 生成 `ticket_no` + `qr_token`（`v = 1`） |
| 票券补发（管理端 ADM-F03） | `qr_version + 1`，重新生成 `qr_token`，**旧码立即失效** |
| 转让领取成功 | 原票券置 `TRANSFERRED`（旧码失效）；**新建**票券生成新 `qr_token`（`BR-MSG-012`） |

#### 8.2.3 校验流程（管理端核销端调用）

```
1. 解析 qrToken → 验签（失败 → 40510「票券码无效」）
2. 按 t 查 ticket（不存在 → 40511）
3. 比对 v == ticket.qr_version（不等 → 40510，旧码已失效）
4. 校验 ticket.status：
   - USED   → 40501「该票券已于 {时间} 核销」
   - EXPIRED → 40502「该票券已失效（有效期至 {time}），无法核销」
   - VOIDED  → 40502 / 40504「该票券已作废，无法核销」/「该票券已退款作废，无法核销」（按 `void_reason` 区分：`ADMIN_VOID` → 「已被作废」；`REFUND` → 「已退款作废」）
   - TRANSFERRING → 40503「该票券正在转让中，暂不可核销」
   - TRANSFERRED  → 40505「该票券已转让，请核销受让人的新票券」
5. 校验场次日期匹配（BR-VER 校验项 6 → 40513）
6. 校验未过有效期（BR-VER 校验项 7 → 40514）
7. 校验不在退款流程中的票券（40512）
8. 加分布式锁 biz:lock:ticket:verify:{ticketId}（Redisson，等待 ≤ 2s）
   └ 获取失败 → 40517「该票券正在核销中，请稍后重试」
9. 更新 used_count / status（乐观锁 version）；写 verify_record（entry_seq）
```

**防重放**：核销状态机（`UNUSED → USED`）+ 分布式锁 + `version` 乐观锁 + 唯一键 `uk_verify_ticket_seq` 四重保障，同一票券同一入场序号仅允许一条成功记录（`DATA-MODEL.md` 8.3 C6）。

**防截图冒用**：二维码仅为凭证载体，**核销时必须核对票券实名与入场人是否一致**（核销端展示持票人姓名脱敏供人工比对，`BUSINESS-RULES.md` 7.11 第 4 条）。

**弱网 / 手工输码兜底**：核销端扫码失败时支持手工输入 `ticket_no`（`verify_method = MANUAL`，显著标记，报表可筛选）；**不做离线核销**（硬约束 #11）。

---

### 8.3 敏感数据脱敏展示规则

| 数据 | 存储 | C 端展示（接口返回） | 规则 |
|---|---|---|---|
| 姓名 | `real_name_cipher`（AES-GCM）+ `real_name_mask` | `realNameMask` | 保留首字，其余 `*`（`张*` / `张*三`） |
| 证件号 | `id_card_cipher`（AES-GCM）+ `id_card_hash`（HMAC-SHA256）+ `id_card_mask` | `idCardMask` | 保留前 3 + 后 4，中间 `*`（`110***********123X`） |
| 手机号 | `phone_cipher` + `phone_hash` + `phone_mask` | `phoneMask` / `contactPhoneMask` | `138****8888` |
| 持票人 | 快照 `ticket.realname_mask` / `pass.realname_mask` | `realnameMask` | 同姓名规则 |

**硬性规定**
1. C 端接口**任何情况下不返回** `*_cipher`、`*_hash`、明文姓名与证件号；列表与详情**只返回 `*_mask`**（`BR-RN-009`）。
2. 明文**仅在请求体传输**（如 `API-C-029` 新增实名），服务端落库前即加密，**不落明文、不写日志**。
3. 日志脱敏：接口出入参日志对 `realName` / `idCardNo` / `phone` / `*_cipher` 字段统一打码。
4. 加密密钥走环境变量 / KMS，不入库、不入 Git（`ARCHITECTURE.md` 第 9 章）。

---

### 8.4 微信侧依赖说明

| 能力 | 调用时机 | 调用方 | 说明 |
|---|---|---|---|
| **code2session** | `POST /api/auth/wx-login` | `manzhan-api-c` | 用 `code` 换 `openid` / `unionid`；失败返回 `40011` |
| **统一下单（JSAPI）** | `POST /api/orders/{id}/pay` | `manzhan-api-c` | 生成 `prepay_id`，返回小程序 `wx.requestPayment` 参数；`out_trade_no = order_no` |
| **支付回调通知** | 微信推送至 `POST /api/pay/notify` | 微信 → `manzhan-api-c` | APIv3 验签；以 `transaction_id` 幂等；出票 |
| **订单查询（主动查单）** | 定时任务 `order-pay-query`（每 2 分钟，`manzhan-api-c`） | `manzhan-api-c` | 对接近超时的 `PENDING_PAY` 订单主动查单，兜底回调丢失（`BR-PAY-006`） |
| **微信退款** | 管理端审批通过后（`APPROVED → REFUNDING`） | `manzhan-api-admin`（`RefundService`） | **C 端不直接调用**；C 端仅提交申请（`BR-REF-001`）。`out_refund_no = refund_no` |
| **退款结果查询 / 重试** | 定时任务 `refund-retry` / `refund-query`（`manzhan-api-admin`） | `manzhan-api-admin` | 失败重试 ≤ 3 次（间隔 5/15/60 分钟） |
| **订阅消息推送** | 支付成功、报名审核结果、退款进度（定时任务 `signup-notify`，每 5 分钟，`manzhan-api-c`） | `manzhan-api-c` | 以 `signup_record.id + 消息类型` 幂等；推送后置 `notify_status = SENT` |
| **支付对账** | 定时任务 `pay-reconcile`（每日 03:00，`manzhan-api-admin`） | `manzhan-api-admin` | 拉取微信对账单与 `payment_record` 比对，输出差异单 |

> **前端注意**：小程序端需在 `app.json` 配置 `request` 合法域名（`https://api.manzhan.example.com`）、微信支付商户号绑定、订阅消息模板 ID（P2 `API-C-119` 下发）。

---

## 9. 待确认事项汇总

| # | 事项 | 影响接口 | 状态与取值 / 权威来源 |
|---|---|---|---|
| Q1 | ~~`ticket.status` 是否含 `VOIDED`~~ **已裁决：含，共 6 值** | `API-C-020` / `API-C-022` / 8.1 枚举 | 已按 6 值实现；待回填 `DATA-MODEL.md` / `BUSINESS-RULES.md`（`voidReason` 仅 `REFUND`/`ADMIN_VOID`，非状态值） |
| Q2 | ~~`refund_apply.status` 是否含 `FAILED`~~ **已裁决：含，共 7 值** | `API-C-034` / `API-C-035` / 8.1 枚举 | 已按 7 值实现；对外文案统一「退款处理中」；待回填 `BUSINESS-RULES.md` D-03 |
| Q3 | ~~通行证是否可转让~~ **已裁决：不可转让** | 5.10 / 5.11 / 8.1 | 已按不可转让实现；待回填 `BR-PASS-010` / `DATA-MODEL.md` U7 |
| Q4 | ~~refreshToken 有效期~~ **已裁决** | `API-C-002` / 全局 / 7.2 | **`jwt.c.refresh-ttl-seconds = 2592000`（30 天，可配置）**。权威来源：`BUSINESS-RULES.md` §10.1 第 **41** 项「已裁决（2026-10-01）」；代码已冻结于 `manzhan-api-c/src/main/resources/application.yml:51`（`refresh-ttl-seconds: 2592000`），`CJwtProperties` 默认值一致 |
| Q5 | ~~accessToken 有效期~~ **已裁决** | 全局 / 7.2 | **`jwt.c.access-ttl-seconds = 7200`（2 小时，可配置）**。权威来源：`BUSINESS-RULES.md` §10.1 第 **40** 项「已裁决（2026-10-01）」；代码已冻结于 `application.yml:50`（`access-ttl-seconds: 7200`）。刷新为**轮换制**：旧 refreshToken 立即失效（Redis `c:refresh:{jti}` 标记已用，TTL 同 refreshToken） |
| Q6 | ~~单用户实名数量上限 `realname.max_count`~~ **已裁决** | `API-C-029` | **5 条（可配置）**。权威来源：`BUSINESS-RULES.md` §10.1 第 **27** 项「已裁决（2026-09-29）」、`BR-RN-005`；超限文案「实名信息最多添加 {n} 条」 |
| Q7 | ~~退票截止时间 `refund.deadline_hours`~~ **已裁决** | `API-C-033` | **24 小时**。判定式：`now <= session.start_time - refund_deadline_hours`（`BR-REF-005`）。权威来源：`BUSINESS-RULES.md` §10.1 第 **9** 项「已裁决（2026-09-29）」、`BR-REF-002` 条件③ |
| Q8 | ~~报名退回重提次数 `signup.max_resubmit`~~ **已裁决** | `API-C-103`（P1） | **3 次（可配置）**。判定式：`return_count < signup_max_resubmit`，每次重提 `return_count += 1`；超限拒绝并提示「已超过重新提交次数上限（{n} 次），请联系主办方」。权威来源：`BUSINESS-RULES.md` §10.1 第 **19** 项「已裁决（2026-09-29）」、**D-09**、`BR-SIG-008` |
| Q9 | ~~转让有效期 / 次数 `transfer.expire_hours` / `transfer.max_times`~~ **已裁决** | `API-C-040` | **24 小时 / 1 次（均可配置）**。有效期判定：`now > created_at + transfer_expire_hours` → `transfer_record.status = EXPIRED`、原票券回 `UNUSED`（`transfer-expire` 定时任务，每 10 分钟）；次数判定：`ticket.transfer_count < transfer_max_times`（一票一转让）。权威来源：`BUSINESS-RULES.md` §10.1 第 **21**（`transfer.expire_hours`）、第 **22**（`transfer.max_times`）两项，均「已裁决（2026-09-29）」；`BR-MSG-010` 条件⑦⑧、`BR-MSG-011` 条件④ |
| Q10 | ~~留言敏感词命中策略 `message.intercept_action`~~ **已裁决** | `API-C-032` | **`REJECT`**（命中即拒绝，返回 `40801`）。可选值 `REJECT` / `REVIEW` / `REPLACE`，**取值已与 `message.intercept_type` 列对齐**（原列值 `INTERCEPT` / `PENDING` 已统一为 `REJECT` / `REVIEW`），无需映射。权威来源：`BUSINESS-RULES.md` §10.1 第 **24** 项「已裁决（2026-09-29）」、`BR-MSG-001` |
| Q11 | ~~消息/文件上传规格 `upload.max_size_mb` / `max_count`~~ **已裁决** | `API-C-043` | **10MB / 5 个（均可配置）**；格式白名单 `jpg` / `jpeg` / `png` / `pdf`。权威来源：`BUSINESS-RULES.md` §10.1 第 **34** 项「已裁决（2026-09-29）」、`BR-SIG-005` |
| Q12 | ~~单笔订单上限 `order.max_items` / 每证限购 `limit_per_idcard`~~ **已裁决** | `API-C-013` | 已定：单笔订单上限 **6 张**、每证限购 **1 张**（一证一票）；另 `limit_per_order` 默认 **6 张**（可配置）。限购按「票种类别 × 场次」维度累计（依 `ticket.ticket_category`，非 `ticket_type_id`），数据库唯一约束 `uk_ticket_identity` 兜底；`limit_scope` 默认 `PER_TICKET_TYPE`。权威来源：`BUSINESS-RULES.md` §10.1 第 **1**（`pay_timeout_minutes`）/ **2**（`order.max_items`）/ **3**（`limit_per_idcard`）/ **4**（`limit_per_order`）/ **5**（`limit_scope`）项、`BR-BUY-002`、`BR-RN-008`、**D-01** / **D-02** |
| Q13 | 支付超时 `order.pay_timeout_minutes` | `API-C-013` / `API-C-018` | **15 分钟（可配置）**。双重语义：①订单支付超时关闭；②**下单锁库存时长**（`sold_stock += n` 且 Redis `available -= n` 的锁定窗口，`BR-STK-003`）。权威来源：`BUSINESS-RULES.md` §10.1 第 **1** 项（取值源自 PRD 非功能需求，状态列标注为「建议默认」；其与 `BR-STK-003`「默认 15 分钟」一致，**取值已冻结，实现按 15 分钟落地**）、`BR-STK-003` |
| Q14 | 场馆地图导航是否启用（经纬度） | `API-C-120`（P2） | **仍未决**：建议本期关闭。`BUSINESS-RULES.md §10.1/§10.2` 无对应冻结条目（全库检索 `经纬度` / `场馆地图` 仅命中本契约），**无权威来源可引**；`API-C-120` 为 P2，不影响 T02/T03 的 P0 43 条 |
| Q15 | ~~领取转让是否占用领取人限购额度~~ **已裁决** | `API-C-042` | **占用**（防借道突破限购）。与 `ticket.dedup_key` 生成列口径天然一致 —— `TRANSFERRED` 计入占用态，仅 `EXPIRED` / `VOIDED` 置 `NULL` 释放额度。权威来源：`BUSINESS-RULES.md` §10.1 第 **23** 项「已裁决（2026-09-29）」、**D-11**、`BR-MSG-011` 条件⑤；额度释放总规则见 `BR-RN-007`（`PENDING_PAY` / `CLOSED` 不占用，`PAID` / `COMPLETED` 占用，退款成功释放，`EXPIRED` 不释放） |

> **2026-10-01 回填说明（Q4~Q15）**：Q4~Q13、Q15 原均标「建议 …」，但取值早已在 `BUSINESS-RULES.md §10.1` 冻结并在代码/规则中落地，现统一改为「已裁决」并标注权威来源条目号，**闭环 C 端增量建设的 H-3**。**Q14 是本批唯一仍为「未决」的条目**（P2，无权威来源，不阻塞本期）。复核依据：2026-10-12 实测审计（`PROJECT-COMPLETENESS-AUDIT-2026-10-12.md`）。

---

> **文档结束**。本契约为 C 端前后端并行开发的接口基线；字段命名以 `DATA-MODEL.md` 为准，规则编号以 `BUSINESS-RULES.md` 为准。任何字段级偏离需评审后修订本文件。
>
> **2026-10-01 收口状态**：第 9 章 Q1~Q13、Q15 **已全部裁决并回填取值与权威来源**，**仅 Q14（场馆地图导航，P2）仍为未决** —— 无权威来源可引，不阻塞本期 P0 交付。8.1 节 `pass.type` 已按硬约束 #4 补齐为**七值**。本次收口共闭环 8 项文档一致性冲突（`pass.type` 三值、token TTL 未回填、Q6~Q15 未回填、枚举与上游不一致等），详见 `IMPLEMENTATION-GAP-AUDIT.md` §5.1 / §5.3 / §5.4。





