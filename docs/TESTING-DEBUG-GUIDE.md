# 后端测试与调试流程指南

> 建立日期：**2026-10-12** ｜ **2026-11-11 复测更新**（路径 / 端口 / 账号 / 构建测试能力 / 缺口表）｜ 性质：**操作指南（HOWTO）**
> 本文**不定义需求**（见 🔴 权威基线）、**不汇报完成度**（见 ✅ 现状与待办），
> 只回答三个问题：**怎么跑起来 / 怎么把接口调通 / 出问题先看哪里**。
> 定位说明见 [`README.md`](README.md)「四、操作指南」。

---

## 0. 可信度标记约定

本项目要求区分事实档次，全文用三个标记：

| 标记 | 含义 |
|---|---|
| ✅ **实测** | 2026-10-12 在本机实跑，附命令与结果 |
| 📖 **源码** | 从源码 / 配置读出（附 `文件:行号`），**未做运行时验证** |
| ⚠️ **未验证** | 推断或已知缺口，**不要当成已确认** |

> 📌 **2026-11-11 已实跑复核**：§4 的文档地址（`/doc.html`、`/v3/api-docs` 均 200）与 §5 的取 token 流程，
> 均已在本机真实启动的服务上验证通过；下文标 📖 的条目仍是源码级结论，**有冲突时以实测为准**。

---

## 1. 前置条件

| 项 | 值 | 来源 |
|---|---|---|
| JDK | 21（实测 `21.0.6`，Microsoft build） | ✅ |
| Maven | `3.9.14` | ✅ |
| 数据库 | MariaDB `127.0.0.1:3306`，库 `manzhan_ticket`；local 档用 `org.mariadb.jdbc.Driver` + `jdbc:mariadb://` | 📖 `manzhan-api-c/.../application-local.yml:18-21` |
| Redis | `127.0.0.1:6379`，**无密码** | 📖 同上 `:34-46` |
| 本地凭据 | `application-local.yml`（已被 gitignore，本机已存在）；缺失时从 `.example` 复制 | 📖 |

### 1.1 启动前必须准备的环境变量

真实 `application-local.yml` 与 `.example` **并不一致**，以下三项按真实文件核实：

| 变量 | 适用 | 为什么必须 | 来源 |
|---|---|---|---|
| **`WX_APP_SECRET`** | **仅 C 端** | 真实 local.yml 写的是 `${WX_APP_SECRET}`（**无默认值**），而登录侧唯一实现恒为真实 `jscode2session`，缺失即启动失败（`WxAuthProviderReal.verifyConfig`）。AppID `wx2c887a8af0ef0996` 已写死在文件里，只有 Secret 需要注入 | 📖 `manzhan-api-c/.../application-local.yml:66-69` |
| **`STORAGE_DIR`** | **两端必须同一个绝对路径** | 真实 local.yml 里 C 端是相对路径 `uploads`，管理端**完全未配置**（走 `application.yml` 默认 `uploads`）。相对路径按**各自进程的工作目录**解析 ⇒ 两个目录分叉，C 端上传的图管理端永远读不到，**表现为列表页裂图而两边日志都干净** | 📖 C 端 `:72` + 管理端 `application.yml` |
| **`SERVER_PORT`** | 两端 | 本机 shell 有 `SERVER__PORT`（2026-11-11 实测值 **6507**，随环境变化），会被 Spring relaxed binding 吸走 | ✅ 实测 |

### 1.2 三个会直接导致启动失败的细节

> 🔴 **provider 必须显式声明（2026-10-12 B1 落地）**：`manzhan.wx.provider` 已无隐式默认——
> 空白 / 非法取值由 `WxPayProviderStartupGuard`（BFPP 前置）在 Bean 实例化前拒绝启动并给出修复指引。
> local.yml 显式 `stub`、demo.yml 显式 `demo`、prod/remote 显式 `real`，正常分档不受影响；
> 新建 profile 或临时覆盖时记得带 `--manzhan.wx.provider=stub|demo|real`。

1. **Redis 无密码时【不要写 `password` 键】**。写成 `password: ${REDIS_PASSWORD:}` 会被解析为**空字符串**（而非 null），Redisson 据此认为需要认证并发送 `AUTH`，Redis 返回
   `ERR AUTH <password> called without any password configured` → 启动失败。
2. **本机 Redis 为 5.0.14** —— 低于 6.2 时**不能用 `getAndDelete()`**（底层是 `GETDEL`，6.2 才引入），必须用 Lua `GET`+`DEL`。

---

## 2. 构建能力（本机实测）

| 命令 | 状态 | 证据 |
|---|---|---|
| `mvn -o compile` | ✅ **可用** | 全量 5 模块 `BUILD SUCCESS`（2026-10-12 33.9s；2026-11-11 增量 5s 复测通过） |
| `mvn -o dependency:resolve` | ❌ 不可用 | `maven-dependency-plugin:3.8.1` 离线缺失 |
| `mvn -o install` / `package` | ❌ 不可用 | 离线 m2 缺件（历史结论） |
| `mvn -o spring-boot:run` | ✅ **可用** | 2026-11-11 实测两端均以单模块 `spring-boot:run` 启动成功（8080/8081 health=UP） |
| `mvn -o test` | ✅ **可用** | surefire 3.5.6 在离线 m2；2026-11-11 实测 **EXIT=0**。**前置**：管理端 8 个集成测试硬编码连 `manzhan_ticket_verify` 库，须先建库并灌 V1~V4（见 §2.2），否则报 `Unknown database` / `Table ... doesn't exist` |

> 📌 **历史结论修正（2026-10-12 复测）**：曾记录「mvn 全部不可用」，实测**至少 `compile` 可用**。
> 准确表述是：**不可用的是 install / package / dependency 插件系列**（2026-11-11 追加：`test` 与 `spring-boot:run` 也已实测可用）。

### 2.2 `mvn -o test` 的前置：独立验证库（✅ 2026-11-11 实测）

`FieldControlServiceTest` / `FieldEventServiceTest` 用 `@SpringBootTest(properties = "spring.datasource.url=.../manzhan_ticket_verify")`
连**独立库**，不会自动建库建表。缺库时 8 个用例全报 `Could not open JDBC Connection`：

```bash
mysql -u root -proot -e "CREATE DATABASE IF NOT EXISTS manzhan_ticket_verify DEFAULT CHARACTER SET utf8mb4;"
cd manzhan-common/src/main/resources/db/migration
for f in V1__baseline.sql V2__field_event.sql V3__field_control.sql V4__menu_dir_regroup.sql; do
  mysql -u root -proot --default-character-set=utf8mb4 manzhan_ticket_verify < "$f"
done
cd ../../../../..
mvn -o test     # 实测 EXIT=0
```

> 2026-11-11 同时修正了 `DictSeedConsistencyTest` 的过时断言：V7 提交有意删掉 `banner_position`
> 的 2 个取值，基线种子节由 229 条降为 **227** 条，总量 **235**（含 pass_type 8 条），旧断言 229/237 已同步。

**`clean` 的坑**：`mvn -o clean compile` 会清掉 `manzhan-common/target/classes/application-shared.yml`，
随后启动报 `Config data resource [application-shared.yml] does not exist`。
要么不 clean，要么跑**完整多模块** `compile`（只跑单模块 `resources:resources` 补不回来）。

### 2.1 改了 common / domain 后，单模块启动必刷 m2 jar（✅ 2026-10-12 实测）

`mvn -o -pl manzhan-api-admin spring-boot:run` 是**单模块**构建，`manzhan-common` /
`manzhan-domain` 不走 reactor，而是从**本地 m2 仓库**解析 jar。改了这两个模块的代码后，
如果 m2 里的 jar 是旧的，会直接编译失败（症状：`找不到符号 类 JobLockGuard` 等新增类）。
`-am` 也不行——聚合根没有 mainClass，`spring-boot:run` 在根模块就抛
`Unable to find a suitable main class`。

**正确做法**（三步，实测 21~33s）：

```bash
# ① 编译 + 打 jar（compile 阶段含 process-resources，资源会进 jar）
mvn -o -pl manzhan-common,manzhan-domain compile jar:jar

# ② 拷进 m2 覆盖旧 jar
cp manzhan-common/target/manzhan-common-1.0.0-SNAPSHOT.jar \
   ~/.m2/repository/com/manzhan/manzhan-common/1.0.0-SNAPSHOT/
cp manzhan-domain/target/manzhan-domain-1.0.0-SNAPSHOT.jar \
   ~/.m2/repository/com/manzhan/manzhan-domain/1.0.0-SNAPSHOT/

# ③ 再单模块启动（管理端）
SERVER_PORT=8081 SPRING_PROFILES_ACTIVE=local mvn -o -pl manzhan-api-admin spring-boot:run
```

**验收取 token 的账号问题**（✅ 2026-11-11 复测）：初始口令 `admin`/`Manzhan@2026` 实测返回 `40012`（已失效），
演示账号（operator01 等）的种子口令也无记录。做法是**建临时超管账号**，验毕删除：

```bash
# ① 生成 BCrypt 哈希（venv 的 python 在 Scripts/ 下，不在 bin/）
~/.workbuddy/binaries/python/envs/default/Scripts/python.exe -c \
  "import bcrypt; print(bcrypt.hashpw(b'QaTest@2026', bcrypt.gensalt()).decode())"

# ② 插入 is_super=1 的临时账号（perms 天然 ["*"]）
mysql -h 127.0.0.1 -u root -proot manzhan_ticket -e \
  "INSERT INTO admin_user (id, username, password, nickname, status, is_super, need_change_pwd, remark) \
   VALUES (9029000000000000999, 'qatest_temp', '<哈希>', '临时验收账号', 'ENABLED', 1, 0, '验收用，测完删除');"

# ③ 验毕删除（admin_operation_log 按审计完整性保留，不删）
mysql -h 127.0.0.1 -u root -proot manzhan_ticket -e "DELETE FROM admin_user WHERE username='qatest_temp';"
```

**本机 curl 走代理**：访问 `127.0.0.1` 必须加 `--noproxy "*"`，否则报
`upstream connect failed`（端口没监听时该错误同样出现，别误判为服务没起——先看启动日志）。

**演示数据保护**：验收用自建临时行跑链路，验毕按外键子表精确删除
（票种无删除端点，走 DB；`stock_adjust_log` 等子表先查再删）。

---

## 3. 启动

```bash
cd D:/Project/ticket/manzhan-ticket

# 两端共用的上传目录（必须是同一个绝对路径，见 §1.1）
export STORAGE_DIR=D:/Project/ticket/manzhan-ticket/uploads

# C 端 → 8080（WX_APP_SECRET 必填，缺失即启动失败）
SERVER_PORT=8080 SPRING_PROFILES_ACTIVE=local WX_APP_SECRET=<你的小程序 AppSecret> \
  mvn -o -pl manzhan-api-c spring-boot:run

# 管理端 → 8081（会执行 Flyway 迁移）
SERVER_PORT=8081 SPRING_PROFILES_ACTIVE=local \
  mvn -o -pl manzhan-api-admin spring-boot:run
```

| 注意点 | 说明 | 来源 |
|---|---|---|
| **`SERVER_PORT` 必须显式写** | 本机 shell 有 `SERVER__PORT` 环境变量（2026-11-11 实测 6507），会被 Spring relaxed binding 吸走，不覆盖就跑在该端口 | ✅ 实测 |
| 监听地址 | 两端当前均为 `address: ${SERVER_ADDRESS:0.0.0.0}`，**默认监听全网卡**；旧注释「默认只听本机回环」与配置不符，生产请显式注入 `SERVER_ADDRESS=127.0.0.1` 并靠 Nginx 反代 | ✅ 2026-11-11 核对 `application.yml` |
| **C 端不执行迁移** | `spring.flyway.enabled: false` 且不引入 Flyway 依赖；迁移的唯一执行方是管理端 | 📖 |

**启动成功判定**（先过这一关再去开文档页）：

```bash
curl -s http://127.0.0.1:8080/actuator/health   # 期望 {"status":"UP"}
```

---

## 4. 接口文档（Knife4j）

| 项 | 值 |
|---|---|
| 版本 | **Knife4j Next 5.7.5** —— 社区维护分支，因上游 `com.github.xiaoymin` 末版 4.5.0 已停更且与 Spring Framework 6.2 不兼容（📖 `pom.xml:36-38`）。Java 包名 / `knife4j.*` 配置键 / `/doc.html` 路径**均与官方一致** |
| C 端 | `http://127.0.0.1:8080/doc.html`（接口前缀 `/api/**`） |
| 管理端 | `http://127.0.0.1:8081/doc.html`（接口前缀 `/api/admin/**`） |
| 生效 profile | **仅 `local` / `dev` / `remote`**（`Knife4jConfig` 上的 `@Profile`）📖 |
| prod | 四行双层关闭：`knife4j.enable=false` + `knife4j.production=true` + `springdoc.api-docs.enabled=false` + `swagger-ui.enabled=false` 📖 `application-prod.yml` |
| 分组 | **只有默认单分组** —— 两个 `Knife4jConfig` 只声明 `OpenAPI` bean + 全局 `bearerAuth`，**无 `GroupedOpenApi`**，别去找分组下拉 |

**已确认的三件事（📖 源码）**：

1. 两端 `SecurityConfig#INFRA_WHITELIST` **已放行** `/doc.html`、`/webjars/**`、`/v3/api-docs`、`/v3/api-docs/**`、`/swagger-ui/**`、`/swagger-resources/**`。
2. `CJwtAuthFilter` / `JwtAuthFilter` 在 token **缺失或解析失败时是「放行」而非中止** ⇒ 即使全局参数里填了过期 token，`/v3/api-docs` 也不会被打成 401 导致文档页白屏。
3. ⚠️ 但两个 `Knife4jConfig` 都声明了**全局** `bearerAuth` ⇒ **白名单接口也显示锁图标**，这不代表必须登录。

**值得用的功能**：左侧按 `@Tag` 分的接口树 / 右侧「调试」页签直接发请求 / **「离线文档」导出**（OpenAPI JSON、Markdown、HTML）—— 导出来可与 `API-CONTRACT-ADMIN.md`、`API-CONTRACT-MINIAPP.md` 做接口对账。

---

## 5. 获取 accessToken

### 5.1 管理端（可全程自动化，推荐先拿它练手）

```bash
BASE=http://127.0.0.1:8081

# ① 取验证码（免登录）
UUID=$(curl -s $BASE/api/admin/auth/captcha | python -c "import sys,json;print(json.load(sys.stdin)['data']['uuid'])")

# ② 本地捷径：验证码明文就存在 Redis，不必识图
CODE=$(redis-cli GET "admin:captcha:$UUID")

# ③ 登录
curl -s -X POST $BASE/api/admin/auth/login \
  -H 'Content-Type: application/json' \
  -d "{\"username\":\"qatest_temp\",\"password\":\"QaTest@2026\",\"captchaUuid\":\"$UUID\",\"captchaCode\":\"$CODE\"}"
```

| 项 | 值 | 来源 |
|---|---|---|
| 请求字段 | `username` / `password` / `captchaUuid` / `captchaCode` | 📖 `LoginRequest.java` |
| 响应 token 字段 | **`token`** + `tokenType` / `expiresIn` / `refreshToken` / `roles` / `perms` / `menus` | 📖 `LoginResponse.java` |
| 初始超管 | `admin` / `Manzhan@2026` **已失效**（2026-11-10 实测 `40012`）；本示例用 §2.1 建的临时超管 `qatest_temp` / `QaTest@2026` | ✅ 实测 |
| 验证码规则 | 4 位、**大小写不敏感**、**一次性**（校验即删，**失败也删**）、TTL 5 分钟；键 `admin:captcha:{uuid}` | 📖 `CaptchaService.java` |

### 5.2 C 端

- **11 条白名单 GET 接口免 token 可直接调**：活动列表/详情/场次/票种、报名项目、留言列表、`/api/cms/config`、`/api/cms/agreement`、`/api/banners`（📖 `SecurityConfig#PUBLIC_GET_PATHS`）。
- 需登录接口**必须用真实 code**：2026-10-10 已删除全部假登录档，唯一实现恒为真实 `jscode2session`
  ⇒ 在**微信开发者工具控制台**执行 `wx.login()` 取 code（**5 分钟有效、一次性**）。

```bash
curl -s -X POST http://127.0.0.1:8080/api/auth/wx-login \
  -H 'Content-Type: application/json' -d "{\"code\":\"<wx.login() 返回的 code>\"}"
```

| 项 | 值 | 来源 |
|---|---|---|
| 请求字段 | `code`（非空，≤128） | 📖 `WxLoginRequest.java` |
| 响应 token 字段 | **`accessToken`** + `refreshToken` / `expiresIn` / `tokenType` | 📖 C 端 `LoginResponse.java` |

> ⚠️ **两端 token 字段名不同，最易踩**：管理端是 `data.token`，C 端是 `data.accessToken`。
> 这不是笔误 —— 两端 DTO 各自独立演进。

### 5.3 把 token 填进文档页

文档页右上角 **「Authorize」**（或「全局参数」）填 `Bearer <token>` ——
**别漏掉 `Bearer ` 前缀和后面的空格**，之后所有接口自动带 `Authorization` 头。

### 5.4 统一响应体

```json
{ "code": 0, "message": "success", "data": {}, "traceId": "..." }
```

- 成功码是 **`0`**，不是 200（📖 `CommonErrorCode.SUCCESS(0, "success", 200)`）。
- 排障时**优先看 `traceId`**：服务端日志 pattern 里打了同一个值（`%X{traceId:-}`，📖 `application-shared.yml:57`），可据此直接定位到那一次请求的日志。

---

## 6. 冒烟流程

### 6.1 管理端最小闭环

1. `GET /actuator/health` → `{"status":"UP"}`
2. `GET /api/admin/auth/captcha` → 拿 `uuid`
3. `POST /api/admin/auth/login` → 拿 `token`
4. 带 `Authorization: Bearer <token>` 调 `GET /api/admin/auth/profile` → 应返回身份信息 + `perms`（超管为 `["*"]`）
5. 任选一个业务查询接口（如活动列表）→ 验证 RBAC 链贯通

### 6.2 C 端白名单冒烟（无需 token）

```
GET /api/events
GET /api/events/{id}
GET /api/events/{id}/sessions
GET /api/events/{id}/ticket-types
GET /api/banners
```

> ⚠️ **demo 档的端到端闭环（下单 → 模拟支付 → 出票）未纳入本文**：它依赖独立演示库
> `manzhan_ticket_demo` 与 6 个环境变量（含两个**必须互不相等**的二维码签名盐）。
> 完整步骤见 `manzhan-api-c/src/main/resources/application-demo.yml` 文件尾注释（「使用方式 1~5」+「验收命令 ①~⑦」）。

### 6.3 敏感词缓存刷新验证（双端闭环，✅ 2026-10-12 随 SensitiveWordCacheSupport 落地）

> 背景：词表缓存在各实例本地（api-admin / api-c 共用 `SensitiveWordCacheSupport`），
> 管理端改词库后经 Redisson RTopic（`biz:sensitive:refresh:topic`）广播失效，
> pub/sub 丢失由 60s TTL 兜底。本节验证「立即刷新」契约（MSG-05/06）真实生效。

前置：两端已启动（§3）、双端 token 已取（§5.1 / §5.2）、已有一个进行中（非 `FINISHED`）的活动。

1. **导入新词**（管理端）：
   ```bash
   curl -s -X POST http://127.0.0.1:8081/api/admin/message/sensitive-words \
     -H "Authorization: Bearer <管理端token>" -H 'Content-Type: application/json' \
     -d '{"word":"测试敏感词XYZ","level":"REJECT"}'
   ```
2. **C 端立即发布含该词的留言（不重启、不等待）**：
   ```bash
   curl -s -X POST http://127.0.0.1:8080/api/events/{活动id}/messages \
     -H "Authorization: Bearer <C端token>" -H 'Content-Type: application/json' \
     -d '{"content":"这句话包含测试敏感词XYZ"}'
   ```
   预期：`interceptType=REJECT`、`status=HIDDEN`（拦截不展示、仍落库留痕）——
   **证明广播失效生效**；`NONE`/`VISIBLE` 则说明缓存没刷新，转 §7 故障对照表。
3. **停用该词后再发**：`PUT /api/admin/message/sensitive-words/{id}/status?status=DISABLED`
   → C 端再发同词留言 → 预期 `interceptType=NONE`、`status=VISIBLE`（启停实时生效）。
4. **TTL 兜底路径**（模拟 pub/sub 消息丢失）：重启 api-c → 不改词库直接发留言 →
   首次 `scan` 走 miss 查库，行为与第 2 步一致；停用词同理最迟 60s 生效。
5. **广播观察（可选）**：另开终端 `redis-cli SUBSCRIBE biz:sensitive:refresh:topic`，
   重复第 1 步应收到 `refresh` 消息；同时两端日志出现
   `敏感词缓存已刷新（收到广播 biz:sensitive:refresh:topic）`（INFO 级）。

---

## 7. 故障对照表

| 现象 | 原因 | 处置 |
|---|---|---|
| `/doc.html` 404 | 跑在 `prod` 档，或没传 profile | 用 `SPRING_PROFILES_ACTIVE=local` |
| `/doc.html` 401 | `INFRA_WHITELIST` 被改动，或过滤链顺序变了 | 核对 `SecurityConfig#INFRA_WHITELIST` |
| 文档页能开但接口树为空 | Spring 上下文没起来 | **先看启动日志**；C 端漏排除 `domain.admin` 包会直接启动失败 |
| 全部接口 401 | token 未填 / 漏 `Bearer ` 前缀 / 会话被踢 | 重取 token；C 端会话失效码 `40001`、管理端 `40015` |
| 管理端登录报 `40011` | 验证码一次性且手输易错 | 改用 `redis-cli` 直读 |
| 服务跑到了 `SERVER__PORT` 指定的端口（本机实测 6507） | 环境变量被 relaxed binding 吸收 | 显式 `SERVER_PORT=8080` |
| 启动报 `Config data resource [application-shared.yml] does not exist` | 跑过 `mvn -o clean compile` 清掉了 resources | 重跑完整 `compile`（不要 clean） |
| 启动报 `Table "ADMIN_USER" not found` | 手工拼 classpath 时混进了 h2 | 从 classpath 排除 h2 |
| 图片 401 / 页面裂图 | 两端图片白名单必须**逐条一致** | 核对两端 `SecurityConfig` 的图片白名单 |
| 管理端导入/停用敏感词后 C 端扫描**不生效** | 广播失败或订阅未注册 | 两端日志搜 `敏感词缓存刷新广播失败`（WARN，Redis 抖动时出现）；60s 内会由本地缓存 TTL 兜底自动恢复，超 60s 仍不生效则确认 api-c 日志有 `敏感词缓存已刷新（收到广播`（INFO，订阅已注册的标志） |
| 改了 C 端 `/uploads` 目录下的图，管理端看不到 | `STORAGE_DIR` 两端不一致导致目录分叉 | 两端注入**同一个绝对路径**（§1.1） |
| 改了 `application-local.yml` 的 `crypto.*` 却**不生效** | 管理端真实 local.yml 里 `crypto:` 被误缩进到 `logging:` 之下，实际落到了 `logging.crypto.*` | 把该块移回 `manzhan:` 下（对照 `application-local.yml.example`）。**当前不影响启动**：`CryptoProperties` 三字段均有内置默认值且与 local.yml 想写的值完全相同，行为一致 —— 但将来改配置会**静默无效** |

---

## 8. 已知缺口（诚实登记）

| # | 缺口 | 依据 |
|---|---|---|
| 1 | **测试规模仍小**：全项目 `@Test` 实测 **68 个**；`src/test` 存在于 `manzhan-api-c` / `manzhan-common` / `manzhan-api-admin`，`manzhan-domain` 仍无 | ✅ 2026-11-11 实测 `grep -rn "@Test" --include="*.java"` = 68；`mvn -o test` EXIT=0（前置见 §2.2） |
| 2 | local 档支付为 `stub`，`WxPayProviderStub.verifyAndDecrypt` **恒返回验签通过** ⇒ 本地伪造回调即可出票，**本地调 `/api/pay/notify` 的结果不能代表生产行为** | 📖 源码 + 2026-11-10 实测 |

---

## 8.5 示例数据：把自己的账号铺满（小程序验收用）

演示数据是 `scripts/gen_demo_dataset.py` 批量生成的（1 万个新用户），
而小程序登录拿的是**你自己的 openid** —— 于是我的票券 / 订单 / 报名全是空的。

```bash
cd manzhan-ticket
python scripts/gen_demo_dataset.py --seed-me 风            # 昵称或 user.id 都行
```

它按「一个状态至少一条」为目标账号现造一套样本（同一账号可反复跑，自带幂等清理）：

| 表 | 覆盖 |
|---|---|
| `order` | PENDING_PAY / PAID / COMPLETED / CLOSED / REFUND_APPLYING / REFUNDED |
| `ticket` | UNUSED / USED / EXPIRED / TRANSFERRING / VOIDED |
| `refund_apply` | APPLIED / FAILED / REFUNDED |
| `signup_record` | APPROVED / PENDING（含签到、志愿者档案与出勤） |
| `coupon_grant` | UNUSED / USED / EXPIRED |
| `pass` / `pass_apply` | 3 类证件 + 3 种审核态 |

主键按账号分块：`5e18 + (uid % 10000) × 1e12`，与主数据集的 `3.0xx × 1e15` 不冲突。

> 旧脚本 `scripts/seed_user_demo.py` 与 `docs/tests/seed*.sql` 已于 2026-10-23 删除，
> 由 `gen_demo_dataset.py` 取代。完整数据说明见 `docs/tests/DEMO-DATASET.md`。

## 8.6 演示档期会过期：刷新一次（2026-11-11 新增）

V1 基线里的活动 / 场次 / 票种是**绝对日期**，过季后会出现「活动仍 `ON_SALE` 但 `end_time` 已过、
票种 `onSale=false`」，首页看得到却买不了（下单报 `41004`）。local 档 `manzhan.job.enabled=false`，
`EventFinishJob` 不会自动纠正。建库或演示前执行一次（以当天为锚，可重复执行）：

```bash
mysql -h127.0.0.1 -uroot -proot --default-character-set=utf8mb4 \
  manzhan_ticket < scripts/refresh_demo_schedule.sql
```

脚本只 UPDATE `event` / `event_session` / `ticket_type` 三张表，不改交易流水、不改 DDL、不改库存。
2026-11-11 实测：刷新后 10 个活动全部落在 T-14~T+13，首页 3 个 `ON_SALE` 活动票种 `onSale=true`，
活动 1 下单返回 `code=0`（刷新前为 `41004`）；重跑一次结果完全一致（幂等）。

## 9. 维护规则

1. 本文的**易变数字**（版本号、命令结果、测试计数）改动后**必须复测再落笔** —— 与仓库根 `README.md` 硬规则 #1 一致。
2. 新增调试手段（换用其他 API 客户端、加断点调试方式等）→ **追加到 §4~§7**，不要新建平行文档。
3. §8 的缺口一旦关闭 → **删除对应行**，不要留作「历史记录」（硬规则 #4）。
