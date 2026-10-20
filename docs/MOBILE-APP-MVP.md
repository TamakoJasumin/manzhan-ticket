# 管理端移动端（安卓值班台）· 需求文档

> 状态：**需求已确认，UI 待定稿**（代码未动）
> 日期：2026-10-20 ｜ **单一事实源 = 本文**（原 `MOBILE-APP-REQUIREMENTS.md` 已并入，勿再单独维护）
> UI 演示：[`MOBILE-APP-UI.html`](MOBILE-APP-UI.html)（11 页面 / 12 画面状态 · 两套 IA · 沿用 `manzhan-miniapp/app.wxss` 令牌，1rpx = 0.5px）
> 上游：`archive/legacy/VERIFY-H5-CONSOLE-DESIGN-2026-10-16.md`（核销 H5，本文为其续篇）
> 依据：`API-CONTRACTS.md`（§5.x / §7.3）、`BUSINESS-RULES.md`（BR-VER-011）、`V1__baseline.sql`（6.1–6.6 角色绑定，实测）

---

## 0. 结论摘要

| 维度 | 结论 |
|---|---|
| 定位 | **值班台**，不是缩小版后台：**看**（看板）/ **批**（待办）/ **干**（现场核销） |
| 装给谁 | **只做三个角色**：`SUPER_ADMIN` / `OPERATOR` / `VERIFIER` |
| 形态 | **两套 IA**：超管·运营 4 tab；核销员 3 tab（核销员**没有**待办 tab） |
| 规模 | **11 个页面 / 12 个画面状态**（A 段 6 屏 + B 段 6 幅，其中核销台含「取景中 / 核销成功」两态），不是 44 页 |
| 后端 | 4 个新端点 + **1 处既有方法裁剪** + **1 个迁移（V5）**；零建表 |
| 不动的部分 | 鉴权、RBAC、会话、报表、`VerifyService.verify/revoke`、撤销申请链路 |

---

## 1. 七项裁决（2026-10-20 确认）

| # | 议题 | 结论 |
|---|---|---|
| 1 | App 装给谁 | **只做三个角色**；财务 / 审核员 / 只读观察者**不装** |
| 2 | 核销员的看板边界 | **纯个人**：只看「我」的核销数据；全馆计数、场次售票量、容量、余票**一律不给** |
| 3 | 核销员 tab 结构 | **3 tab**：`现场`（个人数据）/ `核销`（扫码台）/ `我的`；记录、撤销申请是「现场」二级页 |
| 4 | 撤销申请（发起） | **保留**给核销员（现场误扫必须能当场处理）；审批仍归超管/运营 |
| 5 | 志愿者签到归属 | **超管 / 运营**（核销员不可见）→ 需回收 V2 的补绑 |
| 6 | 实名明文 | **仅 PC**，App 内无入口 |
| 7 | 退款双人审 | **保持现状**，不加强制「初审 ≠ 复核」；UI 不写后端不存在的约束 |

---

## 2. 角色准入与连带后果

| 角色 | 装 App | 说明 |
|---|---|---|
| `SUPER_ADMIN` | ✅ | `is_super` 直通全部权限；4 tab 全量；**唯一能复核退款的角色** |
| `OPERATOR` | ✅ | 日常运营 + 现场值守；无 `refund:final-review`、无 `pass:audit`（见 §7 B3） |
| `VERIFIER` | ✅ | 只有核销 + 个人数据；**无待办 tab** |
| `FINANCE` | ❌ | **后果：退款复核在手机上只剩超管能做**（等于超管一人点两级）。裁决 7 已同意不强制双人审，故可接受；若日后要在手机复核，必须给财务装 App |
| `AUDITOR` | ❌ | 报名 / 留言审核由运营兜住 |
| `VIEWER` | ❌ | 无写操作，不需要现场端 |

---

## 3. 权限矩阵（最终口径）

「现」= 当前已绑；「补」= 需迁移授予；「收」= 需迁移收回。全部经 `V1__baseline.sql` 6.1–6.6 实测。

| 功能 | 超管 | 运营 | 核销员 | 权限点 | 动作 |
|---|---|---|---|---|---|
| 全馆看板（GMV/客单/核销率/销量） | ✅现 | ✅现 | ❌ | `adm:dashboard:view` | — |
| 巡场看板（今日入场趋势/待办数） | ✅现 | ✅现 | ❌ | `adm:dashboard:patrol` | — |
| 场次进度（售票/入场/核销率/上座率） | ✅现 | ✅现 | ❌ | `adm:verify:view`（走 workbench） | **B1 裁剪** |
| 个人数据（我核销/我入场/我撤销/时段） | ✅ | ✅ | ✅现 | `adm:verify:view` | **B1 裁剪** |
| 核销台（扫码 / 手输） | ✅现 | ✅现 | ✅现 | `adm:verify:scan` | — |
| 通行证查验（只读脱敏） | ✅现 | ✅现 | ✅现 | `adm:pass:scan` | — |
| 核销记录·全部 | ✅现 | ✅现 | ❌ | `adm:verify:view:all` | — |
| 核销记录·仅自己 | ✅ | ✅ | ✅现 | `adm:verify:view`（后端强制覆写） | — |
| 撤销核销（直接撤） | ✅现 | ✅现 | ❌ | `adm:verify:revoke` | — |
| 撤销申请（发起） | ✅现 | — | ✅现 | `adm:verify:revoke:apply`（V3 补绑） | — |
| 撤销申请（审批） | ✅现 | ✅现 | ❌ | `adm:verify:revoke` | — |
| 志愿者签到 | ✅现 | ✅现 | 🔴 **收** | `adm:signup:checkin` | **B2**（V2 曾专为 H5 补给核销员） |
| 退款初审 | ✅现 | ✅现 | ❌ | `adm:refund:first-review` | — |
| 退款复核 | ✅现 | ❌现 | ❌ | `adm:refund:final-review` | 运营无此权 → 待办里对运营不显示 |
| 报名审核 | ✅现 | ✅现 | ❌ | `adm:signup:audit` | — |
| 留言审核 | ✅现 | ✅现 | ❌ | `adm:message:audit` | — |
| 申证审核 | ✅现 | 🔴 **补** | ❌ | `adm:pass:apply:list/detail` + `adm:pass:audit` | **B3**（见 §7） |
| 志愿者档案（拉黑/记违规） | ✅现 | ❌ | ❌ | `adm:volunteer:*` | **不上手机**（误操作代价高） |
| 实名明文 | ❌ | ❌ | ❌ | `adm:user:realname:reveal` | 仅 PC |

---

## 4. IA A · 超管 / 运营（4 tab）

```
① 看板            ② 待办              ③ 现场工作台        ④ 我的
   全馆 4 卡          退款初审            今日全场概览         账号 / 角色
   今日入场趋势       退款复核(仅超管)     扫码核销 ›           设备会话
   场次进度           报名审核            志愿者签到 ›         当前活动/场次
                      留言审核            核销记录 ›           退出
                      申证审核
                      撤销审批
```

「现场」页是 **hub**：运营进现场的第一动作不一定扫码（也可能给人签到），所以做成三入口 + 全场今日概览；核销员只干扫码，所以他的 tab 直接进取景（§5）。

| # | 页面 | 入口 | 接口 | 权限 | 谁能进 |
|---|---|---|---|---|---|
| O1 | 值班看板 | tab① | `GET /dashboard/mobile` | `dashboard:view` + `patrol` | 超管/运营 |
| O2 | 待办中心 | tab② | 同上 `todo` 段 | 按项裁剪 | 超管/运营 |
| O3 | 退款初审详情 | O2 | `GET /refund/{id}`、`POST .../first-review` | `refund:first-review` | 超管/运营 |
| O4 | 退款复核详情 | O2 | `POST .../final-review` | `refund:final-review` | **仅超管** |
| O5 | 报名审核详情 | O2 | `GET/POST /signup/records/{id}` | `signup:view` + `signup:audit` | 超管/运营 |
| O6 | 留言审核 | O2 | `GET /message/list`、`POST /{id}/audit` | `message:view` + `message:audit` | 超管/运营 |
| O7 | 申证审核 | O2 | `GET /pass-applies`、`POST /{id}/audit` | `pass:apply:*` + `pass:audit` | 超管（运营 B3 补权后） |
| O8 | 撤销申请审批 | O2 | `GET /verify/revoke-applies`、`POST .../approve\|reject` | `verify:view` + `verify:revoke` | 超管/运营 |
| O9 | 现场工作台 | tab③ | `GET /verify/workbench` | `verify:view` | 超管/运营 |
| O10 | 核销台（**含成功态**） | O9 | `POST /verify/scan\|manual`、`POST /pass/scan` | `verify:scan` / `pass:scan` | 超管/运营 |
| O11 | 志愿者签到 | O9 | `GET /signup/checkin-queue`、`POST .../checkin` | `signup:checkin` | 超管/运营 |
| O12 | 核销记录（全部） | O9 | `GET /verify/records` | `verify:view`（+`view:all` 看他人） | 超管/运营 |
| O13 | 我的 · 设备/活动 | tab④ | `GET /auth/sessions` | 登录即可 | 三角色 |

## 5. IA B · 核销员（3 tab）

```
① 现场                                   ② 核销                  ③ 我的
   今日我核销 128 张                        扫码台（大取景）          账号
   我处理入场 412 次 · 我发起撤销 1           场次切换（只名称/时间）    设备会话
   我的时段分布（按小时柱）                   上次核销记录              当前活动
   ─────────────────────                  手输 / 通行证 / 补光       退出
   我的核销记录 ›
   撤销申请 ›
   查票查单 ›
```

核销员**没有**待办 tab：现有待办里没有一项他能处理（退款 / 报名 / 留言 / 申证 / 撤销审批全部无权）。

| # | 页面 | 入口 | 接口 | 权限 |
|---|---|---|---|---|
| V1 | 我的现场 | tab① | `GET /verify/workbench`（**B1 裁剪版**） | `verify:view` |
| V2 | 我的核销记录 | V1 | `GET /verify/records`（后端强制只看自己） | `verify:view` |
| V3 | 撤销申请发起 | V1 / 核销成功卡（原地） | `POST /verify/revoke-applies` | `verify:revoke:apply` |
| V4 | 查票查单（只读） | V1 | `GET /order/list`、`GET /order/{id}` | `verify:view` |
| V5 | 核销台（**含成功态**） | tab② | 同 O10 | `verify:scan` / `pass:scan` |
| V6 | 我的 · 设备/活动 | tab③ | 同 O13 | 登录即可 |

> 🔴 **原「核销结果」独立页已取消（2026-10-20 用户裁决）**：扫码成功后**原地覆盖取景区**展示结果，**不跳转**。
> 理由：跳转 = 重启相机 + 重授权 + 白闪一下，弱网现场最易在这时候掉链子；而且连续扫码每次都跳一次，节奏全断。
> 结果卡自带「撤销申请 / 继续扫码」，误扫当场处理不用再走一层；底部 3 秒倒计时进度条结束后自动回落取景。
> 实现要点见 §10「核销成功态」。

---

## 6. 现状盘点（2026-10-20 实测）

### 6.1 已就绪、无需改动

| 能力 | 端点 | 权限点 | 源码 |
|---|---|---|---|
| 核心指标 / 趋势 / TOP / 分布 / 报名核销 | `GET /dashboard/{overview,sales-trend,top-ticket-types,session-distribution,signup-verify}` | `adm:dashboard:view` | `DashboardController:55-113` |
| 巡场看板 | `GET /dashboard/patrol` | `adm:dashboard:patrol` | `:120` |
| 待办角标 | `GET /common/messages` | 仅登录 | `CommonController:230` |
| 退款初审 / 复核 | `POST /refund/{id}/{first,final}-review` | `adm:refund:*` | `RefundController:70/83` |
| 报名 / 留言 / 申证审核 | `POST /signup/records/{id}/audit` 等 | `signup:audit` / `message:audit` / `pass:audit` | 各 Controller |
| 核销 / 记录 / 工作台 | `POST /verify/scan`、`GET /verify/records`、`GET /verify/workbench` | `adm:verify:scan` / `view` | `VerifyController:81/99/146` |
| 通行证查验 | `POST /pass/scan` | `adm:pass:scan` | `PassAdminController:74` |
| 待签到队列 / 签到 | `GET /signup/checkin-queue`、`POST /signup/records/{id}/checkin` | `adm:signup:checkin` | `SignupController:414/431` |
| 撤销申请全套 | `POST/GET /verify/revoke-applies`、`.../approve\|reject` | `revoke:apply` / `view` / `revoke` | `VerifyRevokeApplyController` |
| 登录 / 验证码 / 刷新 | `POST /auth/login`、`GET /auth/captcha`、`POST /auth/refresh` | 放行 | `AuthController:60/66/92` |

**可直接吃的既有设计**：
- `verify_channel` / `client` 是自由字符串 → 安卓传 `ANDROID` **零迁移**。
- `GET /verify/records` 在无 `view:all` 时**后端强制覆写**为当前登录人（`VerifyController:167`）→ 客户端不做任何过滤。
- `refresh-token` 每次轮换且**重置 7 天 TTL**（`AdminLoginService:182-190`）→ **「免验证码续登」不需要新后端**。
- 撤销申请 `approve` 复用 `VerifyService.revoke` → 手机审批零重复实现。

### 6.2 四处缺口（会改需求，已在 §7 落到改动项）

**① `VerifyService.workbench` 没有个人裁剪（🔴 卡住裁决 2）**

`:407-466` 同时返回 `verifiedCount`（**全馆**）+ `myVerifiedCount`（我），`sessions[]` 每行还带 `ticketCount` / `capacity` / `verifiedTicketCount` / `progress`。

即：核销员现在能读到「本场卖了 1,240 张 / 容量 1,500」—— 这是经营数据，不是个人数据。UI 拦不住，必须后端裁剪。

**② 志愿者签到的补绑是 V2 专门做的（🔴 要反悔）**

`V2__verify_revoke_apply.sql` 第 3 段写明「核销员 H5 要承载志愿者签到，故补绑 `adm:signup:checkin`」。按裁决 5 要收回 → 只能**新增 V5**，V2 已执行严禁改。

连带：`manzhan-verify-h5` 的 `Checkin.vue` 对核销员立刻 403，该页需删或改成仅超管/运营可用。

**③ 运营没法审申证（🔴 待办少一项）**

`adm:pass:apply:list/detail` + `adm:pass:audit`（`admin_menu` 2241/2242/2243，父节点 2016）在 V1 里**只绑了超管**，`OPERATOR` 的 IN 列表没有。

后果（按现状）：运营待办只有 **4 项** —— 退款初审 / 报名审核 / 留言审核 / 撤销审批。

**④ 运营没有 `adm:report:session`**

所以「场次进度」**不能**走 `/report/sessions`（403），只能走 `workbench.sessions`（`verify:view` 运营有）。这条限定了 §8 的取数口径。

**⑤ 待办角标不按权限裁剪**

`AdminTodoService.badge()`（`:59-71`）四类计数**全量**查询，不判断权限点。PC 上只是红点，移动端待办 tab 是主内容区 → 聚合端点必须服务端裁剪，且返回 `null` 而非 0。

---

## 7. 后端改动清单（需求，不是代码）

| # | 改动 | 类型 | 原因 |
|---|---|---|---|
| **B1** | `VerifyService.workbench` 按权限裁剪：无 `view:all` 时——<br>· `today` 只返回 `myVerifiedCount` / `myRevokedCount` / `myManualCount` / `myHourly[]`<br>· `sessions[]` 只保留 `sessionId / sessionName / sessionDate / startTime / endTime / status`<br>· **去掉** `verifiedCount`（全馆）、`capacity`、`ticketCount`、`verifiedTicketCount`、`verifiedEntryCount`、`progress` | 改既有方法 | 裁决 2「纯个人」。这是本轮**唯一必须改的既有业务方法** |
| **B2** | `V5` 迁移：收回 `VERIFIER` 的 `adm:signup:checkin` | 新迁移 | V2 专为 H5 签到补绑；签到归超管/运营。**严禁改 V2** |
| **B3** | `V5` 迁移：补 `OPERATOR` 的 `adm:pass:apply:list` / `adm:pass:apply:detail` / `adm:pass:audit` | 新迁移 | 否则运营待办只有 4 项，申证只能超管审。`pass:audit` 不碰金额，风险低 |
| **B4** | `GET /dashboard/mobile` 的 `patrol` 段对核销员返 `null`（核销员本就不调该端点） | 新增端点自带 | 权限裁剪一致性 |
| **B5** | 无需改动 | — | 表结构、`verify_record`、`pass`、`refund_apply` 一律不动 |

> ⚠️ 迁移纪律：目录现有 `V1~V4`，新迁移从 **V5** 起；`admin_menu` BUTTON 从 2236 起、MENU 从 2246 起，**不按 menu_type 分区**（2201~2235 被 MENU 占用，不得回填）。迁移目录有变动必须 `mvn clean package`。

---

## 8. 新增端点契约（4 个，零建表）

### 8.1 `DASH-07` 移动端聚合

```
GET /api/admin/dashboard/mobile?eventId=&range=1|7|30
```

- **权限**：仅登录；各数据块内部用 `@admAuth.has()` 逐块裁剪 —— 与 `COM-02` 同口径。
  > 这是本项目首个「一端点多权限点」形态。理由：首屏若按权限拆成 3~5 个请求，弱网 4G 会回到 3~5 秒；且各块失败/无权必须**互不牵连**（对齐 `workplace/index.vue:550-560` 的模块级降级结论）。
- **为什么不能复用三次请求**：`overview` 需两期并发（本期 + 环比），`patrol` 独立权限，场次进度是另一权限点 → 客户端编排会产生 4~5 个请求 + 3 套降级逻辑。

**响应**（`R<MobileBoardVo>`）：

```jsonc
{
  "scope": { "eventId": null, "rangeDays": 1, "startTime": "…", "endTime": "…" },
  "updatedAt": "2026-10-20 11:30:00",
  "modules": { "overview": "OK", "patrol": "DENIED", "sessions": "OK", "todo": "OK" },
  "overview":  { /* DASH-01 原样字段 */ },
  "overviewPrev": { /* 上一同长区间，仅环比用；失败为 null */ },
  "patrol": null,
  "sessions": { "summary": {…}, "list": [ /* ≤5 条，按核销率降序 */ ] },
  "todo": {
    "refundFirstReviewCount": 3,
    "refundFinalReviewCount": null,      // 无 refund:final-review → null
    "signupPendingCount": 5,
    "messagePendingCount": null,         // 无 message:audit → null
    "passApplyPendingCount": 2,          // 新增：通行证/志愿者申证待审
    "revokeApplyPendingCount": null      // 新增：撤销申请待审（无 verify:revoke → null）
  }
}
```

**实现要点**

| 项 | 要求 |
|---|---|
| 部分失败 | **绝不整体 500**：单块异常 → 该块 `null` + `modules.x="FAILED"`，其余照常返回 |
| 裁剪语义 | 无权 → `null`（**不是 0**），客户端据此整块/整行不渲染 |
| 两期并发 | `overview` 与 `overviewPrev` 并发；上期失败只降级环比角标 |
| 场次进度取数 | 走 `workbench.sessions`（运营无 `report:session`），**不走** `/report/sessions` |
| 新增两计数 | 走 `PassApplyMapper` / `VerifyRevokeApplyMapper` 的 count，复用既有 Mapper，无新表 |
| 缓存 | **不缓存**（现场数据必须实时；报表已是 SQL 聚合） |

### 8.2 `AUTH-08` / `AUTH-09` 在线设备与会话吊销

```
GET    /api/admin/auth/sessions
DELETE /api/admin/auth/sessions/{sid}
DELETE /api/admin/auth/sessions          → 吊销除当前外全部
```

**权限**：仅登录（操作自己，与 `PUT /auth/password` 同口径）。

**前置改造（必须，否则踢不中）**：`AdminTokenStore` 目前只存 `"1"` 标记，无元数据，且 `sid` 每次 refresh 轮换（`AdminLoginService:182-190`）。

| 改造点 | 做法 |
|---|---|
| meta | `admin:session:meta:{adminId}:{sid}` → Hash `{deviceId, deviceName, ip, loginAt, lastSeenAt}`，TTL 同 `refreshTtl` |
| 写入时机 | 登录时写；**refresh 时从旧 sid 复制到新 sid**（`removeSession(旧)` 之前读） |
| `deviceId` | **客户端生成并持久化**（EncryptedSharedPreferences），随请求头 `X-Device-Id` 上报；服务端不信任 UA |
| `assertAccess` | 不改；`lastSeenAt` 由 `touchAccess` 顺带刷新 |

```jsonc
{ "list": [ { "sid": "…", "deviceId": "a1b2…", "deviceName": "Xiaomi 14 · Android 15",
              "ip": "10.0.0.5", "loginAt": "2026-10-20 09:12:00",
              "lastSeenAt": "2026-10-20 11:28:00", "current": true } ], "total": 2 }
```

**边界**：不踢自己（走 `/auth/logout`）；踢已失效 sid 按幂等处理返回 200。

### 8.3 `APP-01` 版本检查（放行）

```
GET /api/admin/app/version?platform=ANDROID&versionCode=12
```

**必须加入 Security 白名单** —— 强制升级要在登录前生效，否则旧版本用户会先撞一个跑不通的登录页。

```jsonc
{ "latestVersionCode": 14, "latestVersionName": "1.3.0",
  "minSupportedVersionCode": 12, "downloadUrl": "/api/public/file/app/manzhan-ops-1.3.0.apk",
  "releaseNotes": "…", "forceUpdate": false }
```

**分发**：不上架，侧载 APK + 自建版本检查。⚠️ APK 地址必须走 `/api/public/file/**`（两端都注册），`/api/admin/common/download/**` 只有 api-admin 有 → 换域名即 404。

### 8.4 B1 改造后的 `workbench` 契约（核销员视角）

```jsonc
{
  "today": {
    "date": "2026-10-20",
    "myVerifiedCount": 128,      // 我核销的记录数
    "myRevokedCount": 1,
    "myManualCount": 4,
    "myHourly": [ { "hour": "09", "count": 18 }, … ]   // 我的时段分布（新增）
  },
  "sessions": [
    { "sessionId": "…", "sessionName": "第二天（全天场）", "sessionDate": "…",
      "startTime": "…", "endTime": "…", "status": "IN_PROGRESS" }
  ]
}
```

> 超管 / 运营（有 `view:all`）仍拿原结构（全馆 `verifiedCount` + 每场 `ticketCount`/`capacity`/`progress`）。**同一个端点、两套返回**，由权限点决定 —— 与 `records` 覆写 `verifyAdminId` 是同一手法。

### 8.5 错误码（`AdminErrorCode` 续延，当前最大 40074）

| 码 | 常量 | 含义 |
|---|---|---|
| 40075 | `SESSION_NOT_FOUND` | 会话不存在或已失效 |
| 40076 | `APP_VERSION_UNSUPPORTED` | 客户端版本过低（服务端兜底） |

---

## 9. 图表降维与数字排版

| PC 形态 | 手机形态 | 数据来源 |
|---|---|---|
| 4 张大号指标卡 | **田字格 + 发丝线**（不是 4 张卡） | `overview` + `overviewPrev` |
| 双轴销售趋势（金额+订单） | **单条 sparkline** + 今日峰值虚线与标注 | `sales-trend` |
| 堆叠柱（场次 × 票种） | **票据尺**：每场次一行，10% 刻度 + 值标记线 | `session-distribution` |
| TOP 票种（10 行表格） | 3 行列表，超出折叠 | `top-ticket-types?limit=3` |
| 退款原因饼图 | 3 行列表（原因 + 笔数 + 占比），无图 | `report/refunds` |
| 场次报表（宽表） | 票根卡 + 双尺（核销率 / 上座率） | `workbench.sessions` |
| 核销员个人数据 | **按小时柱**（只含自己） | `workbench.today.myHourly` |

**硬约束**：
- 金额单位是**分**，统一格式化为 `¥ x,xxx.xx`；比率是 **0~1 小数**，`null` 显示「—」不显示 `0.00%`。
- ID 是**雪花字符串**，禁止 `parseInt`。
- 涨用品牌红 ▲、跌用成功绿 ▼，**同时**带箭头与正负号 —— 不靠颜色单独表意。
- 数字一律 `tabular-nums`；符号上标小号、小数降一级灰。**中文不套等宽类**（安卓会掉字重）。

---

## 10. 弱网与数据新鲜度

沿用 `workplace/index.vue:317-337` 已付过代价的结论：

| 状态 | 文案 | 规则 |
|---|---|---|
| 从未成功 | 「正在加载…」/「尚未获取到数据」 | `lastSuccessAt == null` |
| 部分成功 | 「HH:mm 更新」 | **有任一模块成功即推进 `lastSuccessAt`** |
| 持续失败 | 「刷新失败 · 数据可能已过期（HH:mm 更新）」橙色 | 失败且距上次成功 > 2 个轮询周期（120s） |

🔴 **绝不**把「全部失败」显示成「刚刚刷新」—— 现场会据此放人进场。

**登录体验**：验证码保留（`CaptchaService` 返回 `uuid + data:image/png;base64`，原生直接渲染，**不改后端**）；refreshToken 存 Keystore，轮换自动续 7 天 → 常态下几天才输一次验证码。

**幂等**：审批/核销按钮请求期禁用 + 300ms 防抖 + **结果反馈**；核销台 `verifying` 期间丢弃触发；后端兜底靠 Redisson 同票锁 / `inLock` / `uk(signup_record_id)`。

**核销成功态（原地覆盖，不跳转）**

| 项 | 口径 |
|---|---|
| 载体 | 结果卡**覆盖取景区**（暗色遮罩 74% + 纸面结果卡），相机预览**不中断**、不重新申请权限 |
| 内容 | 成功徽标 + 「核销成功」21px 大字 + 「第 n/m 次入场」+ 票号块 + 持票人/场次/方式/时间四格 + 双按钮（撤销申请 / 继续扫码） |
| 次数口径 | 必须用 `usedCount` 而非流水 `entrySeq` —— 否则撤销再核销会出现「第 2/1 次入场」 |
| 自动回落 | 卡片底部 3 秒倒计时进度线；结束自动收回取景，也可手动「继续扫码」立即收回 |
| 防连点 | 结果展示期间**忽略新的扫码触发**（否则第二张票的结果会把第一张顶掉）；「继续扫码」才重新开火 |
| 失败态 | 同样原地覆盖，但用红/琥珀色 + 明确原因；**校验失败**与**网络异常**必须不同文案 |
| 撤销入口 | 「撤销申请」直接长在结果卡上 → 误扫当场可处理（仍是发起，不是直接撤销） |

**不做离线核销**：`QrTokenService` 是 `HMAC-SHA256` + 常量时间比对，离线验签必须下发 `qr-sign-secret` → **密钥下发即密钥泄露**。弱网对策只能是重试 + 明确文案。

---

## 11. 合规与分发

| 项 | 要求 |
|---|---|
| 分发 | 不上架，侧载 + 版本检查 + `minSupportedVersionCode` 强制最低版本 |
| 数据落手机 | 实名、手机号、订单金额落到员工私人设备 → **设备白名单** + `sid` 级会话吊销做远程下线 + 离职清数据 |
| 实名明文 | **仅 PC**；App 只显示 `realnameMask` / `phoneMask` |
| 防截屏 | 默认**不做**：`FLAG_SECURE` 会让扫码取景黑屏，代价大于收益 |
| 相机权限 | 最小化：仅核销台前台申请，拒绝后降级手输（不阻断登录与看板） |
| 首启 | 隐私政策弹窗，同意后才进登录页 |

---

## 12. 里程碑与验收

| 阶段 | 内容 | 前置 |
|---|---|---|
| **P0** | B1 裁剪 + B2/B3 迁移 + 4 端点（§8） | 需求签字 |
| **P1** | UI 定稿（11 页面）→ 登录 / O1 看板 / O9 现场 / V1 我的现场 / V5 核销台（含成功态） | P0 |
| **P2** | 待办与五类审批（O2~O8） | P1 |
| **P3** | 签到 / 撤销申请 / 记录 / 查票查单 | P1 |
| **P4** | 下线 `manzhan-verify-h5` + 管理端 `mobileOnly` 核销台（App 成唯一现场入口） | P3 |

**验收要点**

- [ ] 核销员登录后**只有 3 个 tab**，看不到「待办」「志愿者签到」「全馆 GMV」「场次售票量」
- [ ] 核销员直调 `GET /verify/workbench` 拿不到 `ticketCount` / `capacity` / 全馆 `verifiedCount`（**抓包验证，不是看界面**）
- [ ] 核销员直调 `POST /signup/records/{id}/checkin` → 40021；直调 `POST /verify/{id}/revoke` → 40021
- [ ] 运营直调 `POST /refund/{id}/final-review` → 40021（只有超管能做）
- [ ] 运营待办显示 **5 项**（B3 补权后）
- [ ] 弱网（200kbps / 10% 丢包）首屏 ≤ 3s；失败显示「数据可能已过期」而非「刚刚刷新」
- [ ] 核销成功后**不跳转**：相机预览不中断（不重新申请权限、不黑屏），结果原地覆盖取景
- [ ] 结果展示期间扫第二张码**不会**顶掉第一张结果；点「继续扫码」才重新开火
- [ ] 连续扫码 20 张不出现相机重启 / 白闪；每张都追加到「上一次」历史
- [ ] 远程踢出：A 设备踢 B → B 下次请求 40015 并回登录页
- [ ] 强制升级：`minSupportedVersionCode` 调高 → 启动即拦，**不先撞登录页**

---

## 13. 风险与未决

| # | 项 | 状态 |
|---|---|---|
| 1 | **财务不装 App** → 退款复核在手机只剩超管，一人可点两级 | 已接受（裁决 7）；若日后要给财务装，需加 `FINANCE` 的 tab 裁剪 |
| 2 | **B2 会让 H5 签到页对核销员 403** | 需同步删 `manzhan-verify-h5/src/pages/Checkin.vue` 或改为仅超管/运营可用。P4 前 H5 仍需兜底 |
| 3 | **`workbench` 一端点两套返回** | 与 `records` 覆写 `verifyAdminId` 同手法，但需补单测覆盖「有/无 `view:all`」两分支 |
| 4 | **核销员的「场次切换」只剩名称/时间** | 他仍需 sessionId 才能扫码；若同日多场名称相近，需补 `sort` 或时段提示 |
| 5 | 志愿者档案不上手机 | 超管也只能回 PC 拉黑，现场遇突发需电话协调 |
| 6 | `V5` 需同时做「收回 + 补授」两件事 | 两段写在同一迁移，务必实测 `verifier01` 与 `operator` 的 JWT `perms`（V2 漏绑的教训） |

---

## 附录 A · 聚合端点字段来源

| 响应字段 | 来源 | 备注 |
|---|---|---|
| `overview` / `overviewPrev` | `ReportService.overview` | 原样透传，不重算 |
| `patrol` | `DashboardStatsService.patrol` | `PatrolBoardVo` |
| `sessions` | `VerifyService.workbench` 的 `sessions` | 截断 5 条；运营无 `report:session` |
| `todo.refund*` / `signup` / `message` | `AdminTodoService` 的私有 count（提取为包内可见） | — |
| `todo.passApplyPendingCount` | `PassApplyMapper` count(`PENDING`) | 新增查询 |
| `todo.revokeApplyPendingCount` | `VerifyRevokeApplyMapper` count(`audit_status=PENDING`) | 新增查询 |

## 附录 B · 与 H5 的关系（下线路径）

| H5 页面 | 安卓对应 | 下线条件 |
|---|---|---|
| `Login.vue` | 登录 | P1 |
| `Scan.vue` | V5 / O10（同一屏两态：取景中 / 核销成功） | P1 |
| `Records.vue` | V2 / O12 | P1 |
| `Workbench.vue` | V1 我的现场 | P1 |
| `Checkin.vue` | O11 志愿者签到 | P3（且 B2 后对核销员 403） |

> `manzhan-verify-h5` 在 P4 前**保留可运行**：安卓端首发遇阻（设备兼容 / 分发）时它是唯一兜底。

## 附录 C · 视觉一致性

- 令牌同源 `manzhan-miniapp/app.wxss`，**1rpx = 0.5px**；票根卡照抄 `mz-stub`（左色条 + 虚线撕口 + 半圆缺口，缺口底色取 paper）。
- **三级卡片制**：`panel`（1.5px 墨线 + 硬投影，每屏最多 1 个）/ `plane`（1px 淡线无投影）/ `well`（凹陷无边框）。这是「不像线框稿」的关键。
- 建议回填 `app.wxss` 的两个 token：`--c-line-2`（发丝线 `rgba(20,17,15,.06)`）、`--fs-meter 40rpx / --fs-metric 22rpx`。
- 界面内阴影**只有硬投影**；手机框的柔和投影属「实物」例外，不进 token。
