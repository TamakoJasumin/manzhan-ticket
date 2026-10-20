# 开工提示词 · 安卓值班台 P0（后端）

> 用法：新会话开头把这整段（或本文件）粘进去。**需求已定稿，不要重新设计、不要改需求文档。**

---

## 0. 你是谁 / 在哪

你是一名资深后端工程师，接手 **manzhan-ticket**（漫展票务系统）的**管理端安卓值班台**项目。

- 仓库根：`F:/ticket`
- 后端：`F:/ticket/manzhan-ticket`（Maven 多模块，Java 21 + Spring Boot 3.5.16 + MyBatis-Plus 3.5.17 + Flyway 11.7.2 + Redisson 3.52.0 + MySQL8/MariaDB + Redis）
- 管理端前端：`F:/ticket/manzhan-admin-web`（Vue3+Vite+TS+Arco）
- C 端小程序：`F:/ticket/manzhan-miniapp`（微信原生，无构建）
- 核销 H5：`F:/ticket/manzhan-verify-h5`
- **本批只动 `manzhan-ticket`（后端），不动另外三个仓库。**

---

## 1. 先读这些（顺序读，读完再动手）

| # | 文件 | 读它干什么 |
|---|---|---|
| 1 | `manzhan-ticket/docs/MOBILE-APP-MVP.md` | **唯一事实源**。权限矩阵、两套 IA、4 个端点契约、后端改动清单 B1–B5、验收清单 |
| 2 | `manzhan-ticket/docs/MOBILE-APP-UI.html` | 已定稿的 UI（12 幅画面）。**只读参考，不要改、不要重新设计** |
| 3 | `manzhan-ticket/docs/API-CONTRACTS.md` | 现有 149 条契约、§7.3 角色权限包、错误码编号规则 |
| 4 | `manzhan-ticket/docs/BUSINESS-RULES.md` | 业务规则（BR-VER-011 等）与 §10.1 冻结参数 |
| 5 | `manzhan-ticket/manzhan-common/src/main/resources/db/migration/V1__baseline.sql` 第 6.1–6.6 段 | 6 个角色当前真实绑定的权限点 |
| 6 | `manzhan-ticket/manzhan-api-admin/src/main/java/com/manzhan/api/admin/security/AdminTokenStore.java`<br>`.../service/AdminLoginService.java`<br>`manzhan-domain/.../ticket/service/VerifyService.java` | 本批要改的三处既有代码 |

---

## 2. 本批（P0）要做的四件事

### B1 · `workbench` 按权限裁剪（改既有方法）

文件：`manzhan-domain/.../ticket/service/VerifyService.java#workbench`（约 407–466 行）

现在它同时返回**全馆** `verifiedCount` 与**个人** `myVerifiedCount`，且 `sessions[]` 每行带 `ticketCount` / `capacity` / `verifiedTicketCount` / `verifiedEntryCount` / `progress`。
**核销员现在能读到「本场卖了 1,240 张 / 容量 1,500」——这是经营数据。**

改成两套返回，由 `adm:verify:view:all` 决定：

- **有 `view:all`（超管 / 运营）**：保持现状结构不变。
- **无 `view:all`（核销员）**：
  - `today` 只返回 `myVerifiedCount` / `myRevokedCount` / `myManualCount` / **新增 `myHourly[]`**（`{hour, count}`，按小时聚合**本人**记录）
  - `sessions[]` 只保留 `sessionId` / `sessionName` / `sessionDate` / `startTime` / `endTime` / `status`
  - **去掉** `verifiedCount`（全馆）、`capacity`、`ticketCount`、`verifiedTicketCount`、`verifiedEntryCount`、`progress`

> 判定方式与 `VerifyController#resolveVerifyAdminId`（第 167 行）同构：走 `AdminPermissionChecker`（`@admAuth.has`），不要在领域层读安全上下文 —— **权限判断放在 Web 层，结果作为布尔参数下传**。

### B2 + B3 · V5 迁移（新增一个文件，不改任何旧迁移）

目录：`manzhan-ticket/manzhan-common/src/main/resources/db/migration/V5__*.sql`（命名自定）

- **收回**：`VERIFIER`（role_id 1005）的 `adm:signup:checkin` 绑定。
  *原因：V2 第 3 段专门为「核销员 H5 做志愿者签到」补的绑；现在签到归超管/运营。⚠️ **V2 已执行，严禁回改 V2。***
- **补授**：`OPERATOR`（role_id 1002）的 `adm:pass:apply:list` / `adm:pass:apply:detail` / `adm:pass:audit`。
  *原因：这三个权限点（`admin_menu` 2241/2242/2243）当前**只绑超管**，导致运营待办少一项。**此项已按「补」默认裁决**，若不同意先停下来说。*

**迁移纪律（红线）**
- 目录现有 `V1__baseline.sql` / `V2` / `V3` / `V4`，**新迁移从 V5 起**，V1–V4 一字不动。
- `admin_menu.id` **不按 menu_type 分区**：`BUTTON` 从 **2236** 起、`MENU` 从 **2246** 起；**2201~2235 已被 MENU 占用，不得回填**。
- 只改绑定关系的话**不需要**新增 `admin_menu` 节点（2241/2242/2243 已存在）。
- `admin_role_menu.id` 沿用 V1 规则：`role_id * 100000 + menu_id`。
- **权限种子必须「建节点 + 绑角色」两步都做**，且**用真实账号登录验证 JWT 里的 `perms` 是否真的含该权限点** —— 只查 `admin_menu` 表会漏（V2 就这么漏过，V3 才补）。

### B4 · 新增 4 个端点

契约见 `MOBILE-APP-MVP.md` §8，逐字按那里实现。

| 端点 | 权限 | 要点 |
|---|---|---|
| `GET /api/admin/dashboard/mobile` | 仅登录，**内部逐块**用 `@admAuth.has()` 裁剪 | 单端点多权限点（本项目首个此形态）。**部分失败绝不整体 500**：单块异常 → 该块 `null` + `modules.x="FAILED"`，其余照常返回。无权 → 返回 `null`（**不是 0**）。`overview` 与 `overviewPrev` 两期并发，上期失败只降级环比角标。场次进度取 `workbench.sessions`（**运营没有 `adm:report:session`，不能用 `/report/sessions`**）。`todo` 新增 `passApplyPendingCount`（`PassApplyMapper` count PENDING）与 `revokeApplyPendingCount`（`VerifyRevokeApplyMapper` count `audit_status='PENDING'`） |
| `GET /api/admin/auth/sessions`<br>`DELETE /api/admin/auth/sessions/{sid}`<br>`DELETE /api/admin/auth/sessions` | 仅登录（操作自己） | **前置改造 `AdminTokenStore`**：加 `admin:session:meta:{adminId}:{sid}`（Hash：`deviceId/deviceName/ip/loginAt/lastSeenAt`，TTL 同 refreshTtl）；登录时写；**refresh 时把 meta 从旧 sid 复制到新 sid**（`AdminLoginService#refresh` 里 `removeSession(旧)` 之前读）—— 因为 **refresh 每次都会轮换 sid**（`AdminLoginService:182-190`），不迁移就拿不到。`deviceId` 由客户端生成并持久化，随请求头 `X-Device-Id` 上报，服务端不信任 UA |
| `GET /api/admin/app/version` | **放行**（加进 Security 白名单） | 强制升级必须发生在**登录之前**，否则旧版本用户会先撞一个跑不通的登录页。`downloadUrl` 必须走 `/api/public/file/**`（两端都注册），`/api/admin/common/download/**` 只有 api-admin 有 → 换域名即 404 |

**错误码**：`AdminErrorCode` 续延（当前最大 40074）
- `40075 SESSION_NOT_FOUND`
- `40076 APP_VERSION_UNSUPPORTED`

### B5 · 冒烟与验证

写一个可重复执行的冒烟脚本（放 `manzhan-ticket/scripts/`），至少覆盖：

1. `verifier01` 登录 → JWT `perms` **不含** `adm:signup:checkin`，**含** `adm:verify:scan` / `adm:verify:view` / `adm:pass:scan` / `adm:verify:revoke:apply`
2. `operator` 登录 → JWT `perms` **含** `adm:pass:apply:list` / `adm:pass:apply:detail` / `adm:pass:audit`
3. `verifier01` 调 `GET /verify/workbench` → 响应里**没有** `ticketCount` / `capacity` / 全馆 `verifiedCount`，**有** `myVerifiedCount` / `myHourly`
4. `operator` 调同一端点 → **有** `ticketCount` / `capacity`（两套返回都要验）
5. `verifier01` 调 `POST /signup/records/{id}/checkin` → 40021
6. `operator` 调 `POST /refund/{id}/final-review` → 40021
7. `GET /dashboard/mobile` 三个角色各调一次 → 核对 `todo` 段各权限项为数字或 `null`（**null = 无权，0 = 真的没有**）
8. `GET /auth/sessions` → `list` 长度、`current` 标记正确；`DELETE /auth/sessions/{sid}` 后另一台设备请求收到 40015
9. `GET /app/version` 未登录可访问

---

## 3. 红线（违反即返工）

1. **不改 V1–V4 任何一行**；新迁移从 V5 起。
2. **不改需求文档**。若发现文档与代码矛盾：**以代码为准**，在报告里列出来，**不要自行改文档**。
3. **不碰** `manzhan-miniapp` / `manzhan-admin-web` / `manzhan-verify-h5`。
4. **不新增表、不改表结构**（本批零建表）。
5. **前端权限判定一律 `meta.perms` + `hasPerm()`**；后端一律 `@admAuth.has(...)`。
6. **金额单位是「分」**；**ID 是雪花字符串**，前端禁 `parseInt`。
7. **不引入新依赖**；不加未经声明的框架/库。
8. **不改版本号**。
9. 涉及**生产变更**（改配置/升级依赖/改路由/部署方式）先在本地验并说明风险。
10. `verify_channel` / `client` 是自由字符串 → 安卓传 `ANDROID` 即可，**不要为此加字段**。
11. 领域层**不读安全上下文**：权限判断在 Web 层，领域层只收布尔参数。

---

## 4. 环境速查（本机已踩过的坑）

- **数据库**：本地 3306 是 **MariaDB 12.1**（root/root），**只能走 named pipe，TCP 一律不通**。上线前必须在真实 MySQL 8 重跑迁移。
- **Redis**：6379。**api-c 启动依赖 Redis**，起 jar 前先确认它在跑。
- **端口**：api-c `https://127.0.0.1:8080`、api-admin `https://127.0.0.1:8081`，**都开 SSL**。curl 必须 `-k --noproxy '*'`。
- **TUN 劫持**：FlClash TUN 会劫持 loopback，表现为随机 refused/timeout —— 遇到随机失败先怀疑它，别改代码。curl 打 127.0.0.1 可能 `http=000`，改用 Node 的 http/https 客户端。
- **Maven**：
  - 输出是 GBK，需要时 `| iconv -f GBK -t UTF-8`；**管道后的 `$?` 不可信**。
  - `-pl` 单模块必须配 `-am`。
  - `mvn -pl <module> -am spring-boot:run` 会把聚合父模块也带起来 → 报「Unable to find a suitable main class」。正确姿势：先在根目录 `mvn -o install -pl manzhan-common,manzhan-domain -DskipTests`，再 `mvn -o -pl manzhan-api-admin spring-boot:run`。
  - **迁移目录有变动必须 `mvn clean package`**，否则 jar 里残留旧迁移文件，Flyway 会重复执行报错。
- **管理端账号**（冒烟用）：`admin` / `Manzhan@2027`（`Manzhan@2026` 因首登强制改密已失效）。登录需图形验证码：`GET /api/admin/auth/captcha` 拿 uuid → `redis-cli GET admin:captcha:{uuid}` 取明文。
- **Git**：
  - backend 仓长期有他人暂存改动 → 提交必须 `git commit -F msg -- <路径白名单>`，且**提交前先 `git status` 确认索引干净**。
  - 推送 `git push origin main`（全局已配 7890 代理）。**严禁** `-c "http.https://github.com.proxy="` 覆盖。
- 前端（不在本批）：`npm run build` 本机必失败（winmm.dll / esbuild 环境问题），验证用 `lint` + `type:check`。

---

## 5. 交付要求

1. **P0 四个改动全部完成并自测通过**后再停。不要顺手做 P1。
2. 每个改动点给出：**改了什么 / 为什么 / 怎么验的**。
3. 冒烟脚本的**实际输出**贴进报告（不是「应该通过」）。
4. 列出**你发现但没动**的问题（例如文档与代码不一致、既有缺陷、顺带发现的风险），单独一节。
5. 提交信息建议：
   ```
   feat(admin): 安卓值班台 P0 —— workbench 个人裁剪 + V5 权限调整 + 4 个移动端端点

   - B1 VerifyService#workbench 按 adm:verify:view:all 分两套返回，新增 myHourly
   - B2 V5 收回 VERIFIER 的 adm:signup:checkin（V2 曾为 H5 签到补绑）
   - B3 V5 补 OPERATOR 的 pass:apply:list/detail + pass:audit
   - B4 新增 /dashboard/mobile、/auth/sessions、/app/version
   - B5 新增 scripts/smoke_android_app_p0.sh
   ```
   提交前 `git status` 看清索引，**只提交本批相关路径**。

---

## 6. 开工前请先回答这 3 个问题（写在最终报告里）

1. `VerifyService#workbench` 的权限裁剪，你打算把 `AdminPermissionChecker` 怎么传进领域层？（提示：照抄 `VerifyController#resolveVerifyAdminId` 的做法）
2. `AdminTokenStore` 扩 meta 后，**哪些既有方法要跟着改**？`createSession` / `removeSession` / `revokeAll` / `assertAccess` / `touchAccess` 各是什么影响？
3. `GET /dashboard/mobile` 的 `sessions` 段，你用 `workbench.sessions` 还是别的？运营缺 `adm:report:session` 这个坑你怎么绕？

---

## 7. 一句话收尾

> 需求已定稿、UI 已定稿，**你的任务是把它变成能跑的后端**。
> 遇到文档与代码矛盾 → 报告，不要自行改文档；
> 遇到权限/业务规则不明确 → 停下来问，不要自己拍板。
