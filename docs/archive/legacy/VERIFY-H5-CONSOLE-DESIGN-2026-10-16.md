# 核销员专用端（H5）技术方案与撤销申请轻量通道

> 状态：**待裁决**（撤销通道已按用户裁决定为「A + 发起申请」）
> 日期：2026-10-16
> 相关：`docs/BUSINESS-RULES.md`（BR-VER-011/012）、`docs/API-CONTRACTS.md`（VER-01~05、SIG-07）
> 决策依赖：`manzhan.crypto.qr-sign-secret`（离线方案已否决，见 §7）

---

## 1. 结论摘要

**做，且后端几乎无需改动。** 现有核销能力完备，成本全在前端入口这一段。

| 判断 | 结论 |
|---|---|
| 必要性 | 成立。痛点不在「核销台功能」，在「每天进场这一段」 |
| 后端改动 | 5 处，其中 3 处是新增表/端点，复用现有校验链 |
| 撤销策略 | **A + 轻量申请通道**（已裁决）：核销员无 `adm:verify:revoke`，但可发起申请 |
| 部署 | 独立 H5 项目 + PWA，零后端架构改动 |
| 离线核销 | **不可行**，密钥下发即泄露（§7） |
| 下一个迁移 | `V2`（迁移目录现唯一文件 `V1__baseline.sql`） |

---

## 2. 现状盘点（实测，非推断）

### 2.1 核销台**已经**做过移动端优化

`manzhan-admin-web/src/views/verify/scan/index.vue` 现有能力：

| 已具备 | 实现要点 |
|---|---|
| PC 端完全屏蔽核销台 | `meta.mobileOnly = true`，在 `permission.ts` 的 `accessRouter` 内**先于** perms 判定，菜单/守卫/登录分流三处统一收口 |
| 移动端进页即开摄像头 | `cameraActive` 初值 = `device === 'mobile'`，另有 `watch(appStore.device)` 兜设备判定时序 |
| 结果大字不缩小反放大 | 22px → 窄屏 24px |
| 防连扫 | `verifying` 期间直接丢弃触发（扫码枪连发 Enter 挡不住按钮禁用） |
| 场次零重复选择 | 自动选中 + localStorage 记忆 |
| 撤销入口指引 | `canRevoke` 时提示「撤销请到核销记录页」 |

> ⚠️ 因此**不能**把问题归结为「没适配移动端」。`mobileOnly` 的存在恰恰证明现场扫码场景已被识别。

### 2.2 后端接口完备

`VerifyController`（`/api/admin/verify`）五端点齐备：

| 端点 | 权限点 | 用途 |
|---|---|---|
| `POST /scan` | `adm:verify:scan` | 扫码核销 |
| `POST /manual` | `adm:verify:scan` | 手工输码 |
| `GET /records` | `adm:verify:view` | 核销记录 |
| `POST /{id}/revoke` | `adm:verify:revoke` | 撤销核销 |
| `GET /workbench` | `adm:verify:view` | 工作台（VER-05，注释原文即「为核销员与移动端设计」） |

`VerifyService.revoke` 校验链完整可复用：记录存在且未撤销(40506) → 票未 EXPIRED/VOIDED(40508) → 未转让 → 窗口 720 分钟(40507) → Redisson 同票锁 + 乐观锁。

### 2.3 真实痛点定位

核销员每日路径：**输验证码登录 → 侧栏找「核销管理」→ 进核销台**。前两步零价值：

1. **图形验证码是硬门槛**（`CaptchaService`）：4 位字符、6 条干扰线、逐字随机旋转 ±0.25rad、字号抖动、上下浮动挤乱基线；**一次性**、TTL 5 分钟。手机上辨认成功率显著低于电脑，而核销员每天开场必过一次，失败即作废。
2. **管理端外壳全量加载**：核销台首屏实测 arco chunk **291KB(gz)** + vue chunk **30KB(gz)**，侧栏/面包屑/TabBar/i18n 一并初始化。4G 首屏仍需 1~2s。
3. **唯一入口且无降级**：`mobileOnly` 意味着核销员不能用电脑 → 手机是唯一入口，设备/网络故障无兜底。

---

## 3. 方案选型

| 方案 | 后端改动 | 成本 | 结论 |
|---|---|---|---|
| **独立核销 H5 + PWA** | 5 处（新增为主） | 中 | ✅ **推荐** |
| 小程序做核销端 | 需破双鉴权隔离 | 中 | ❌ 见下 |
| 原生 App | 零 | 高 | ❌ 个人项目不划算 |

**小程序方案否决理由（架构层面）**：api-c 是 `CUserPrincipal` + `user` 表，与 `admin_user` **物理隔离、JWT 密钥不同**（`application-shared.yml` 分别配置）。要让核销员在小程序内核销，就得在小程序 storage 存 admin token —— 要么 api-c 开 admin 鉴权通道（破坏既有隔离裁决），要么反向信任 api-admin 令牌。两者都是为一个本可绕开的场景动安全边界。

---

## 4. 撤销申请轻量通道（已裁决：A + 轻量通道）

### 4.1 裁决内容

**保留 BR-VER-011 现状**：核销员**不授予** `adm:verify:revoke`，撤销权限仍仅 SUPER_ADMIN / OPERATOR。
**新增**：`adm:verify:revoke:apply`，核销员可**发起**撤销申请，超管/运营在管理端一键批准/驳回。

### 4.2 设计理由

现场误扫（扫错别人的码、重复扫）**必须当场可处理**，否则核销员只能干等。纯 A 方案下现场会卡住；纯 B 方案（直接放权）则失去第三方复核、误撤销无法挽回。A + 申请通道同时保住「不破坏既有裁决」与「现场不卡住」。

### 4.3 状态机

```
        核销员发起                    超管/运营
  (无 verify:revoke)          (有 verify:revoke)
            │                        │
            ▼                        ▼
       ┌─────────┐  approve   ┌──────────────┐
       │ PENDING │───────────▶│ 已执行撤销    │  ← 复用 VerifyService.revoke
       └─────────┘            │ (verify_record│
            │                  │  is_revoked=1)│
            │ reject           └──────────────┘
            ▼
       ┌──────────┐
       │ REJECTED │ 终态
       └──────────┘
```

> **三态而非四态**：PENDING / APPROVED / REJECTED。与 `pass_apply`（四态含 RETURNED，因为用户可重提）不同 —— 撤销申请**无重提语义**，误扫后原记录仍在核销员列表里，重新发起即可，故不需要 RETURNED。
> **approve 复用 `VerifyService.revoke` 而非重写**：审批通过时在同一事务内调用既有方法，校验链、Redisson 锁、`used_count` 回退、状态 USED→UNUSED 回滚全部原样生效，零重复实现风险。

### 4.4 数据模型（新增表 `verify_revoke_apply`）

严格对齐 `pass_apply` 的审批范式（`apply_no` 单号 + 审计快照 + `version` 乐观锁 + 逻辑删除）：

```sql
CREATE TABLE `verify_revoke_apply` (
  `id`               BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `apply_no`         VARCHAR(32)     NOT NULL COMMENT '申请单号，全局唯一（VR+yyyyMMdd+10位随机）',
  `verify_record_id` BIGINT UNSIGNED NOT NULL COMMENT '目标核销记录 verify_record.id',
  `ticket_no`        VARCHAR(64)     NOT NULL COMMENT '票券码快照（现场口头核对用）',
  `ticket_id`        BIGINT UNSIGNED NOT NULL COMMENT '票券 ticket.id（冗余，便于按票聚合）',
  `event_id`         BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id',
  `session_id`       BIGINT UNSIGNED DEFAULT NULL COMMENT '核销场次 event_session.id（可空：通用票）',
  `applicant_id`     BIGINT UNSIGNED NOT NULL COMMENT '发起人 admin_user.id（核销员）',
  `applicant_name`   VARCHAR(64)     NOT NULL COMMENT '发起人姓名快照',
  `reason`           VARCHAR(500)    NOT NULL COMMENT '申请原因（必填，现场必须说明为何要撤）',
  `apply_ip`         VARCHAR(64)     DEFAULT NULL COMMENT '发起 IP',
  `audit_status`     VARCHAR(16)     NOT NULL DEFAULT 'PENDING'
                     COMMENT '审核状态：PENDING 待审 / APPROVED 已批准(已执行撤销) / REJECTED 已驳回',
  `auditor_id`       BIGINT UNSIGNED DEFAULT NULL COMMENT '审核人 admin_user.id',
  `auditor_name`     VARCHAR(64)     DEFAULT NULL COMMENT '审核人姓名快照',
  `audit_time`       DATETIME        DEFAULT NULL COMMENT '审核时间',
  `audit_opinion`    VARCHAR(500)    DEFAULT NULL COMMENT '审核意见（REJECTED 必填）',
  `revoke_time`      DATETIME        DEFAULT NULL COMMENT '实际执行撤销的时间（APPROVED 时回填）',
  `created_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`          BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`          TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_vra_apply_no` (`apply_no`),
  UNIQUE KEY `uk_vra_record_pending` (`verify_record_id`, `deleted`, `audit_status`)
                     COMMENT '防重：同一核销记录仅允许一条 PENDING 申请（配合 deleted 复用 uk）',
  KEY `idx_vra_status_created` (`audit_status`, `created_at`),
  KEY `idx_vra_applicant` (`applicant_id`, `created_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci
  ROW_FORMAT = DYNAMIC COMMENT '核销撤销申请（核销员发起，超管/运营审批）';
```

**关于 `uk_vra_record_pending`**：MySQL 唯一索引不做部分索引，常规做法是把**状态**拼进索引。这里 `(verify_record_id, deleted, audit_status)` 意味着「一条记录只能有一条 PENDING、也只能有一条 APPROVED、也只能有一条 REJECTED」—— 实际业务中同一记录被反复申请-驳回-再申请时会撞键。

**修正方案**：改为仅 `(verify_record_id, audit_status)` 仍不成立。正确做法是**去掉唯一约束，改由业务层校验**：

```sql
  KEY `idx_vra_record_pending` (`verify_record_id`, `audit_status`)
       COMMENT '非唯一：供「该记录是否已有 PENDING」查询；唯一性由业务层在提交时校验'
```

> 🔴 **这里必须留给实现者一个明确的坑**：`pass_apply` 用 `uk_pass_apply(pass_apply_id)` 做幂等是因为它「一次审核产出一个 pass，终态不可重入」；撤销申请**允许反复发起**，不能照抄唯一索引。最终校验：事务内 `SELECT ... WHERE verify_record_id=? AND audit_status='PENDING'` 存在则抛「已有待审申请」。

### 4.5 接口设计

| 端点 | 权限点 | 说明 |
|---|---|---|
| `POST /api/admin/verify/revoke-applies` | `adm:verify:revoke:apply` | 核销员发起（reason 必填，400） |
| `GET /api/admin/verify/revoke-applies` | `adm:verify:view` | 列表：核销员只看到自己发起的（后端强制覆写 `applicantId`），超管看全部 |
| `GET /api/admin/verify/revoke-applies/{id}` | `adm:verify:view` | 详情 |
| `POST /api/admin/verify/revoke-applies/{id}/approve` | `adm:verify:revoke` | 批准 → 同事务调 `VerifyService.revoke` |
| `POST /api/admin/verify/revoke-applies/{id}/reject` | `adm:verify:revoke` | 驳回（opinion 必填） |

**数据可见性**：与 VER-03 同构 —— 无 `adm:verify:view:all` 时后端强制 `applicantId = 当前 adminId`，忽略请求参数。**这一点必须在后端实现，前端过滤挡不住直调接口。**

### 4.6 错误码（405xx 号段续延）

`TicketErrorCode` 当前最大 40522（`PASS_CODE_SCANNED`），40520 为**历史空洞禁止回填**。

| 码 | 常量 | 含义 |
|---|---|---|
| 40523 | `REVOKE_APPLY_EXISTS` | 该核销记录已有待审申请，请等待审批 |
| 40524 | `REVOKE_APPLY_NOT_FOUND` | 撤销申请不存在 |
| 40525 | `REVOKE_APPLY_STATUS_NOT_ALLOWED` | 该申请当前状态不允许审核 |
| 40526 | `REVOKE_APPLY_OPINION_REQUIRED` | 驳回必须填写审核意见 |

> 沿用 `TicketErrorCode`（非 `CTicketErrorCode`）：核销域错误码本就在 405xx，`CTicketErrorCode` 是 C 端转让/通行证域（408xx/409xx）。

---

## 5. 志愿者签到

| 项 | 结论 |
|---|---|
| 签到动作 | `POST /api/admin/signup/records/{id}/checkin` **已存在**（`remark` 必填） |
| 出勤归档 | 事务尾部 `incrementAttendance` → `recalcExclusive`，幂等（`uk(signup_record_id)`） |
| Mapper | 全部在 api-admin，**不涉及 `MiniAppApplication` 的窄 `@MapperScan` 白名单** |
| 待签到名单 | **V4 新增** `GET /api/admin/signup/checkin-queue`（见 §9.1） |

**两个缺口的处置**：

1. `adm:signup:checkin`（menu_id **2151**）原只绑 OPERATOR（6.2）/ AUDITOR（6.3），**未绑 VERIFIER** —— 已由 **V2** 补绑。
2. 名单端点 `GET /admin/signup/records` 需 `adm:signup:view`，而 VERIFIER **无此权限** —— 已由 **V4** 新增专用队列端点解决（方案 B）。详见 §9.1。

---

## 6. 前端方案

### 6.1 信息架构

```
独立 H5（Vue3 + Vite + TS，可加主屏全屏）
├── 登录  账密 + 图形验证码（保留，按 §6.3 降干扰）
├── 核销台  扫码/手工核销 + 通行证查验 + 大字结果
├── 我的记录  /verify/records（后端已强制只看自己）
├── 工作台  /verify/workbench
└── 志愿者签到  /signup/checkin-queue + 签到操作
```

### 6.2 复用策略

| 来源 | 复用内容 |
|---|---|
| `views/verify/scan/components/camera-scanner.vue` | 取景/解码逻辑，直接搬 |
| `hooks/use-session-cascade.ts` | 场次级联 + 记忆 |
| `hooks/use-verify-permission.ts` | 权限判定口径 |
| `api/ticket.ts` | 接口封装 |

**不复用**：Arco 全量布局（DEFAULT_LAYOUT / 侧栏 / TabBar / i18n）—— 这正是要去掉的开销。

### 6.3 图形验证码改造（用户裁决：保留验证码，仅降干扰）

`CaptchaService` 调整项（**不改安全强度，只改人机可读性**）：

| 项 | 现值 | 建议 |
|---|---|---|
| 位数 | 4 | 6（降低误识率） |
| 画布 | 130×44 | **220×88**（手机上 2 倍以上物理尺寸） |
| 干扰线 | 6 条，色域 150~210 | 2~3 条，色域 200~225（更淡） |
| 旋转 | ±0.25 rad | **0**（旋转是最大误识来源） |
| 字号抖动 | 26~31 | 固定 44 |
| 上下浮动 | 有 | **去除**（挤压基线） |

> 字母表已刻意剔除 `0/O/1/I/l`，保持不变。

### 6.4 PWA

`manifest.webmanifest` + service worker 预缓存应用壳 → 二维码扫码即开；「添加到主屏幕」后全屏无地址栏。**注意**：不做离线核销缓存（§7）。

---

## 7. 已否决：离线核销

`QrTokenService` 用 `HMAC-SHA256("v.t.k.e")` 签名 + `constantTimeEquals` 常量时间比对。客户端要离线验签，必须把 `manzhan.crypto.qr-sign-secret` 下发到前端 —— **密钥下发即密钥泄露**，可离线伪造任意合法票码。**此路不通，不做。**

弱网对策只能是：请求超时重试 + 明确错误文案（「网络异常，请重试」），而非本地放行。

---

## 8. 后端改动清单

| # | 改动 | 类型 | 风险 |
|---|---|---|---|
| 1 | `CaptchaService` 降干扰 | 改现有方法 | 低 |
| 2 | `verify_revoke_apply` 表 | **V2 迁移** | 低 |
| 3 | `VerifyRevokeApplyService` + Mapper/Entity | 新增（照 `PassApplyAdminService`） | 低 |
| 4 | `VerifyRevokeApplyController` | 新增 5 端点 | 低 |
| 5 | 权限种子：`adm:verify:revoke:apply`(BUTTON) + VERIFIER 绑 `adm:signup:checkin` | **V2 迁移** | 低 |
| 6 | 待签到队列端点（方案 B） | **无迁移**（复用既有权限点） | 低 |

> ⚠️ **实施后修正（2026-10-16 实测）**：V2 漏了「把 `adm:verify:revoke:apply` 绑给 VERIFIER 角色」
> —— 只插了菜单节点、没插 `admin_role_menu`，导致 verifier01 调用发起端点返回 40021。
> 已用 **V3** 增量补绑（V2 已执行成功，严禁回改）。
> **教训**：权限种子必须「建节点 + 绑角色」两步都做，且要用真实账号登录验证 JWT 的 `perms` 是否含该权限点，只查 `admin_menu` 表会漏。
>
> **实测另发现两处文档错误已修正**：
> ① BUTTON 空闲起点不是 2236 而是 **2246**（2236~2243 被 V13 志愿者批次占用，2244/2245 为 MENU）；
> ② MENU 最大为 2245（非 2246）。

**迁移纪律**：编号 `V2`；`admin_menu` BUTTON 从 **2236** 起（MENU 2246 起）；⚠️ `admin_menu.id` **不按 menu_type 分区**，2201~2235 已被 MENU 占用，**不得填 2201~2235**。⚠️ 迁移目录有变动必须 `mvn clean package`，否则 jar 残留旧文件导致 Flyway 重复执行报错。

---

## 9. 未决 / 风险

1. ~~**🔴 志愿者签到的「读」侧权限缺口**~~ → **已按方案 B 解决（2026-10-16）**
   - 新增 `GET /api/admin/signup/checkin-queue`，权限 **`adm:signup:checkin`**（VERIFIER 已持有），
     核销员不再需要 `adm:signup:view` 即可看到待签到名单。
   - 队列过滤条件与 `manualCheckin` 校验链**严格一致**（`status=APPROVED` + `checkedIn != true`），
     保证队列里每一条点签到都能成功。
   - ⚠️ `checkedIn` 用 `ne(true)` 而非 `eq(false)`：历史数据 `checked_in` 可为 NULL，
     `eq(false)` 会漏掉那些**能签到**的记录。
   - ⚠️ **不按 `signup_item.checkin_enabled` 过滤**：该开关尚未接入 `manualCheckin`
     （只在项目增改时写入）。若队列按它过滤，会出现「队列没有、但直接调签到仍成功」的不一致。
     故仅在 VO 中透出 `itemCheckinEnabled`，由前端提示、不禁用按钮。
   - **实测通过**（verifier01）：队列 200（无需 signup:view）→ 签到成功 → 队列 6→5 →
     重复签到 40701 → 已签到记录离开队列 → 缺 remark 被拒。

2. **核销台场次来源的局限**：H5 的可选场次取自 `GET /admin/verify/workbench` 的 `sessions`（仅**今日有票**场次，权限 `adm:verify:view` 已授 VERIFIER）。未来场次的提前核销无法在 H5 完成，需回管理端。已在前端 hint 中明示。

3. **`emptyOutDir: false` 导致 dist 脏产物**：`vite.config.prod.ts` 因本机删除保护 fail-closed 而关闭清空目录，当前 dist 已堆积 1635 文件、5 个 hash 并存的同名 `chart.js`。**勿引用 dist 总量评估体积**；建议手动 `rm -rf dist` 后重建。

4. **`npm run build` / `npm run dev` 本机均失败**：esbuild 二进制报 `winmm.dll not found`（沙箱限制加载 System32 DLL），连 `vite.config.ts` 的加载都需要 esbuild。npm 安装需 `--ignore-scripts` + 单独装 `@esbuild/win32-x64`（仍无效）。**本机验证上限为 `vue-tsc --noEmit`**。

5. **审批时效**：申请到批准可能有延迟，期间核销员无法自行撤销。若现场需要更快，可考虑「超管在场时一键直接批」，但这属运营流程非技术问题。

6. **驳回后的体验**：核销员被驳回后应能重新发起（新建 PENDING 行），前端需明确提示而非静默失败。

7. **签到 `remark` 缺填的错误码是 40002 而非 40724**：`SignupCheckinRequest.remark` 上的 `@NotBlank`
   在 Controller 入口先于 Service 层触发，故走通用参数错误 40002（文案同为「请填写补签原因」）。
   Service 层的 40724（`CHECKIN_REMARK_REQUIRED`）仍保留，供绕过 `@Valid` 的直调场景兜底。

---

## 10. 验收口径

- [ ] 核销员在手机上从打开到完成首次核销，**点击数 ≤ 2**（登录 → 扫码自动提交）
- [ ] 图形验证码在 375px 宽度下可稳定辨认
- [ ] 核销员**看不到**任何管理菜单（侧栏仅核销相关 4 项）
- [ ] 撤销申请：发起 → 驳回（必填意见）→ 重新发起 → 批准，**批准后 `ticket.used_count` 减 1、`verify_record.is_revoked=1`**
- [ ] 核销员**无法**调用 `/verify/{id}/revoke`（直调 403）
- [ ] 核销员签到后，志愿者档案出勤 +1 且幂等（重复签到不加两次）

---

## 11. 后端实测记录（2026-10-16，已全部通过）

环境：本地 MariaDB 12.1 + api-admin @ 18081，账号 `verifier01`（VERIFIER）/ `operator`（OPERATOR）。

| # | 场景 | 结果 |
|---|---|---|
| 1 | V2 由 Flyway 执行（表 + 2246 权限点 + VERIFIER 绑 checkin） | ✅ `success=1` |
| 2 | `verifier01` 登录后 JWT `perms` 含 `adm:signup:checkin` | ✅ V2 补绑生效 |
| 3 | `verifier01` 调发起端点 | ❌ 40021 —— **发现 V2 漏绑 `adm:verify:revoke:apply`** |
| 4 | V3 增量补绑后，JWT `perms` 含 `adm:verify:revoke:apply` | ✅ |
| 5 | `verifier01` 发起撤销申请 | ✅ 快照 ticketNo/ticketId/eventId/sessionId 全回填 |
| 6 | 同一记录重复发起 | ✅ 40523 拦截 |
| 7 | `verifier01` 调 approve/reject | ✅ 40021 拒绝（BR-VER-011 边界） |
| 8 | `verifier01` 直调 `/verify/{id}/revoke` | ✅ 40021 拒绝 |
| 9 | operator 驳回但不填意见 | ✅ 40526 |
| 10 | operator 带意见驳回，票券不变 | ✅ REJECTED，ticket 仍 `USED/1` |
| 11 | 重复审批已驳回申请 | ✅ 40525 |
| 12 | 驳回后重新发起 | ✅ 成功（证明可反复申请） |
| 13 | operator 批准 | ✅ `ticket: USED/1 → UNUSED/0`，`verify_record.is_revoked=1`，撤销原因带申请单号 |
| 14 | 已撤销记录再申请 | ✅ 40507（窗口校验链复用生效） |
| 15 | 图形验证码接口 | ✅ PNG 300×88（`iVBOR...AAASwAAABY`） |
| 16 | `verifier01` 调待签到队列（方案 B，无需 `adm:signup:view`） | ✅ 200 |
| 17 | 从队列签到一条 | ✅ 成功，`checkinType=ADMIN`，remark 留痕 |
| 18 | 签到后队列总数 | ✅ 6 → 5，已签到记录离开队列 |
| 19 | 对已签到记录重复签到 | ✅ 40701 拒绝 |
| 20 | 缺 remark 签到 | ✅ 被拒（错误码 **40002**，`@NotBlank` 先于 Service 触发） |
| 21 | 非志愿者类项目签到不出勤 | ✅ `category=NORMAL`，`volunteer_attendance` 0 行（正确） |

**结论**：撤销申请链路端到端可用，权限边界与设计完全一致。
