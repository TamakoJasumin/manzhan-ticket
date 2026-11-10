# 漫展票务项目 架构与数据模型设计文档（ARCHITECTURE + DATA-MODEL）

> 📌 **合并说明（2026-10-15）**：本文由原 `ARCHITECTURE.md`（架构设计）与 `DATA-MODEL.md`（数据模型，
> 字段级权威）合并而成。两部分正文逐字保留，章节编号沿用原文档。
> 引用优先级：`BUSINESS-RULES.md` §10.1（冻结参数） > 本文第二篇（字段） > `API-CONTRACTS.md`（接口） > `PRD.md`（需求）。
> 参数口径冲突时以 `BUSINESS-RULES.md` 为准；表数量以 `V1__baseline.sql` 实跑为准。

---

# 第一部分 · 架构设计（原 ARCHITECTURE）


> 🔴 **本文是「设计基线」，不是现状报告。**
> **现状（2026-11-11 复测）**：双端真实启动成功（health / doc.html / v3/api-docs = 200），下单→支付→出票→核销→退款闭环实测通过；下方历史完成度百分比是 2026-10-12 快照，**不得作为现状引用**
> → 逐项实测数据见 [`ROADMAP-AND-STATUS.md §四`](ROADMAP-AND-STATUS.md)
>
> **本文与现状的已知差异（2026-11-11 复测）**：
> | 项 | 本文设计 | 实测现状 |
> |---|---|---|
> | §8 定时任务 | api-c 8 个 + admin 6 个 = 14 | ✅ **12/14 已落地**（api-c 6 + api-admin 6，均为有效 `@Scheduled` + `JobLockGuard`；剩 2 项 `order-pay-query` / `signup-notify` 阻塞外部资质）。`manzhan.job.enabled` local=false、prod/remote=true |
> | 双应用隔离 | 双端口、双鉴权体系 | ✅ 成立（双密钥、主体表、过滤链均隔离） |
> | 共享单库 | `manzhan_ticket` | ✅ 成立，但表数已变：**51 张表**（基线 43 + V2~V4 增量 8 + `flyway_schema_history`）；正文「43 表」是 2026-10 设计快照 |
> | 环境分档 | local/dev/demo/prod/remote | ✅ 成立且设计水准较高（`demo` 档有三重 profile 守门） |
>
> ⚠️ **§8 的 14 个任务里 12 个已落地**；剩 2 项依赖微信支付 / 订阅消息资质，不再是「定时任务完全不跑」的生产阻断项。
> ✅ 支付相关设计（`prod`/`remote` 用 `provider: real`）**已可运行**：2026-10-14 接入微信支付 APIv3 官方 SDK，`WxPayProviderReal` 完成验签+解密 / 下单 / 退款实现（旧「pom 0 命中、4 方法抛异常」结论已作废）。
> ⚠️ 正文里其余「43 表 / 4/14 / 0 命中」均为 2026-10 设计快照，引用前以本速查框为准。
>
> ---
>
> 版本：v1.1 ｜ 日期：2026-09-28 ｜ 关联文档：`docs/PRD.md`（C 端小程序 v1.2）、`docs/PRD.md（管理端篇）`（管理端 v1.1）
>
> **修订记录**：2026-09-28 v1.1 —— 移除积分模块相关设计；`refund_apply` 写入方口径澄清。
>
> **核心决策**：双应用独立部署（B 档）+ 共享单库。面向小程序的端口与面向管理端的端口**物理分离、独立进程、独立发版**。

---

## 0. 决策记录

| 决策点 | 结论 | 备选与放弃原因 |
|---|---|---|
| 服务拆分粒度 | **B 档：两个独立 Spring Boot 应用** | 放弃 A 档（单应用双端口）：端口虽分开但同进程，无法独立发版/故障隔离/独立扩容；放弃 C 档（完整微服务）：单人全栈维护 Nacos + Gateway + 分布式事务的成本远高于项目规模所需 |
| 数据库 | **共享单库 `manzhan_ticket`** | 放弃拆双库：管理端报表需跨表 JOIN 业务数据，拆库后阻抗大于收益 |
| 服务间通信 | **不做 RPC**，靠共享库 + 共享 domain 层协作 | 见第 6 章 |
| 端口 | C 端 `8080` / 管理端 `8081`，均只监听本机或容器内网 | — |
| 技术栈基线 | **Java 21 + Spring Boot 3.5.16 + MyBatis-Plus 3.5.17 + Redisson 3.52.0 + Flyway 11.7.2 + Knife4j(Next) 5.7.5 + HikariCP** | 原定 Java 17 / Spring Boot 3；2026-09-29 按裁决升至 **Java 21**（本机默认 JDK 已是 Zulu 21，无需切换）。依赖版本一并锁定，理由见各条注释：Spring Boot 3.5.16 是 3.5.x 最后一个 OSS 版本；Redisson 必须用 3.x（4.x 默认捆绑 `redisson-spring-data-41`，与 SB 3.5 不兼容）；Knife4j 上游 `com.github.xiaoymin` 已停更且与 Spring Framework 6.2 不兼容，改用社区维护分支 `com.baizhukui`（Java 包名与配置键不变） |
| 数据库迁移 | **Flyway**，脚本放 `manzhan-common/src/main/resources/db/migration/`，**仅 `manzhan-api-admin` 执行**；2026-10-09 起为**单一全量基线** `V1__baseline.sql`（原 V1–V14 已压缩，见第 9 章「Flyway 归属」） | 放弃「两个应用各自执行」：两进程会争抢 `flyway_schema_history` 且脚本出现副本漂移。C 端不引入 Flyway 依赖，从物理上杜绝重复迁移 |

---

## 1. 架构总览

```mermaid
flowchart TB
  subgraph CLIENT["客户端"]
    MP["微信小程序<br/>(C 端观众)"]
    BR["浏览器 / 手机浏览器<br/>(运营人员)"]
  end

  subgraph EDGE["接入层 (Nginx 443)"]
    NG["Nginx<br/>按域名 + 路径分流"]
  end

  subgraph APP["应用层 (两个独立进程)"]
    C["manzhan-api-c<br/>:8080<br/>小程序端接口 /api/**"]
    A["manzhan-api-admin<br/>:8081<br/>管理端接口 /api/admin/**"]
  end

  subgraph DATA["数据层"]
    DB[("MySQL 8<br/>manzhan_ticket<br/>共享单库")]
    RD[("Redis<br/>key 命名空间隔离")]
    OS[("MinIO / OSS<br/>图片与报名附件")]
  end

  MP -->|"https://api.域名"| NG
  BR -->|"https://admin.域名"| NG
  NG -->|"/api/**"| C
  NG -->|"静态资源 + /api/admin/**"| A
  C --> DB
  A --> DB
  C --> RD
  A --> RD
  C --> OS
  A --> OS

  WX["微信开放平台<br/>登录 / 支付 / 订阅消息"] -.-> C
  WX -.-> A
```

**要点**
- 两个应用**共享同一个 MySQL 库和同一个 Redis 实例**，但**各自是独立 JVM 进程、独立端口、独立发版单元**。
- 两个应用都依赖同一个 `manzhan-domain` 模块（实体 + Mapper + 领域服务），因此业务规则只有一份实现。
- Nginx 是唯一对外入口，两个应用端口不对公网直接开放。

---

## 2. 服务划分

| 服务 | 职责 | 端口 | 对外暴露 | 扩容策略 |
|---|---|---|---|---|
| `manzhan-api-c` | 小程序 C 端全部接口：登录、活动浏览、下单、支付回调、出票、票券、报名提交、留言、个人中心 | **8080** | 经 Nginx 公网可达 | 大促期间水平扩容（无状态） |
| `manzhan-api-admin` | 管理端全部接口：RBAC、活动/票种/库存、订单与退款审批、票券补发作废、**核销**、报名审核、留言审核、用户实名、报表对账 | **8081** | **仅 Nginx / 内网可达，不对公网直开** | 常态 1 实例即可 |
| 公共模块 `manzhan-common` | 无独立进程 | — | — | — |
| 领域模块 `manzhan-domain` | 无独立进程 | — | — | — |

### 2.1 Maven 多模块结构

```
manzhan-ticket/                       (parent pom，统一版本与依赖管理)
├── pom.xml
├── manzhan-common/                   公共：统一响应体、异常体系、常量枚举、JWT 工具、Redis 工具、OSS 客户端
├── manzhan-domain/                   领域：Entity、Mapper(MyBatis-Plus)、领域服务(下单/库存/支付/退款/出票/核销/报名)
├── manzhan-api-c/                    小程序端：启动类、Controller、Security 配置、application.yml
│   └── src/main/java/.../MiniAppApplication.java
└── manzhan-api-admin/                管理端：启动类、Controller、Security 配置、application.yml
    └── src/main/java/.../AdminApplication.java
```

### 2.2 共享什么 / 不共享什么（关键）

| 内容 | 是否共享 | 说明 |
|---|---|---|
| Entity、Mapper、领域服务 | ✅ 共享（`manzhan-domain`） | 避免两边各写一套 SQL 导致规则漂移 |
| 统一响应体、异常、枚举、工具类 | ✅ 共享（`manzhan-common`） | — |
| Controller | ❌ 各自独立 | — |
| Spring Security 配置 | ❌ 各自独立 | 两套鉴权链，见第 4 章 |
| 启动类、`application.yml` | ❌ 各自独立 | — |
| Redis key 前缀 | ❌ 各自独立 | 见第 7 章 |
| 定时任务 | ⚠️ 明确归属 | 见第 8 章 |

> **纪律约束**：`manzhan-domain` 内**禁止**引入 `spring-boot-starter-web`、`spring-boot-starter-security`、任何 Controller 注解。它必须是一个纯粹的业务内核，否则两个入口会被迫加载无关依赖，也会让未来拆分微服务时无法切割。

---

## 3. 端口与网络暴露

| 项 | C 端 | 管理端 |
|---|---|---|
| 应用端口 | 8080 | 8081 |
| 监听地址 | `127.0.0.1:8080`（或 Docker 内网） | `127.0.0.1:8081` |
| 公网入口 | `https://api.<域名>/api/**` | `https://admin.<域名>/` |
| 健康检查 | `/actuator/health`（仅本机） | 同左 |
| 文档 | Knife4j `/doc.html`，**生产环境关闭** | 同左，**生产环境必须关闭或加 IP 白名单** |

### 3.1 Nginx 分流参考

```nginx
# 小程序端
server {
    listen 443 ssl http2;
    server_name api.manzhan.example.com;

    location /api/ {
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host              $host;
        proxy_set_header X-Real-IP         $remote_addr;
        proxy_set_header X-Forwarded-For   $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }
}

# 管理端（建议叠加 IP 白名单 / VPN，不要裸奔公网）
server {
    listen 443 ssl http2;
    server_name admin.manzhan.example.com;

    # allow 203.0.113.0/24;
    # deny all;

    location / {
        root  /var/www/manzhan-admin;      # Vue3 构建产物
        try_files $uri $uri/ /index.html;  # history 模式
    }

    location /api/admin/ {
        proxy_pass http://127.0.0.1:8081;
        proxy_set_header Host              $host;
        proxy_set_header X-Real-IP         $remote_addr;
        proxy_set_header X-Forwarded-For   $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }
}
```

### 3.2 Docker Compose 参考

```yaml
services:
  manzhan-api-c:
    build: ./manzhan-api-c
    environment:
      - SPRING_PROFILES_ACTIVE=prod
      - SERVER_PORT=8080
    ports:
      - "127.0.0.1:8080:8080"     # 只绑本机
    depends_on: [mysql, redis]

  manzhan-api-admin:
    build: ./manzhan-api-admin
    environment:
      - SPRING_PROFILES_ACTIVE=prod
      - SERVER_PORT=8081
    ports:
      - "127.0.0.1:8081:8081"
    depends_on: [mysql, redis]

  mysql:  { image: mysql:8.0, ports: ["127.0.0.1:3306:3306"] }
  redis:  { image: redis:7-alpine, ports: ["127.0.0.1:6379:6379"] }
```

> `ports` 一律写成 `127.0.0.1:PORT:PORT`，避免 Docker 直接把端口暴露到公网（常见事故）。

---

## 4. 鉴权双体系

两个应用各自持有一套 Spring Security 配置，令牌**互不通用**——管理端令牌拿去调小程序接口必须失败，反之亦然。

| 项 | C 端（`manzhan-api-c`） | 管理端（`manzhan-api-admin`） |
|---|---|---|
| 主体表 | `user`（微信用户） | `admin_user`（后台账号） |
| 登录方式 | 微信 `code2session` 换 openid | 账号 + 密码（BCrypt）+ 图形验证码 |
| 令牌 | JWT | JWT |
| Claims | `userId`、`openid` | `adminId`、`roles`、`perms` |
| 签名密钥 | `jwt.c.secret` | `jwt.admin.secret`（**必须与 C 端不同**） |
| 拦截路径 | `/api/**`，白名单放行活动浏览、支付回调等 | `/api/admin/**`，仅放行 `/auth/login`、`/auth/captcha` |
| 权限模型 | 资源归属校验（只能看自己的订单/票券） | `@PreAuthorize("hasAuthority('adm:order:refund')")` + 数据级隔离 |
| 失败响应 | 401 + 业务码 | 401（未登录）/ **403（越权）** |

**实现约定**
- 两套 `SecurityFilterChain` Bean 分别定义在各自模块，通过 `@ComponentScan` 扫描范围天然隔离。
- `manzhan-domain` 里做权限校验时，**只接收已解析出的当前身份参数**（如 `Long userId` / `AdminContext`），不直接读 `SecurityContextHolder`，避免领域层与 Web 安全耦合。
- 管理端新增的 `admin_*` 表只被 `manzhan-api-admin` 写入；C 端服务**不允许**出现 `admin_*` 的 Mapper 调用。

---

## 5. 数据层归属（共享单库 `manzhan_ticket`）

共享单库最大的风险是**写入方不清导致并发覆盖**。因此对每张表显式约定**唯一写入方**。

### 5.1 表写入归属

| 表 | 唯一写入方 | 双方可读 |
|---|---|---|
| `user`、`realname` | C 端 | 管理端可读（脱敏） |
| `event`、`event_session`、`ticket_type`、`cms_config`、`dict_type`、`dict_data` | **管理端** | C 端可读 |
| `order`、`order_item` | C 端（创建/支付/取消）；管理端（关闭、退款状态流转） | ✅ |
| `ticket`、`pass` | C 端（出票/转让）；管理端（补发、作废、核销） | ✅ |
| `payment_record` | C 端（支付回调写入） | 管理端可读 |
| `refund_apply` | C 端**仅 INSERT 申请记录**；其余全部状态流转与两级审批由**管理端**负责 | C 端可读（查进度） |
| `verify_record` | **管理端**（核销动作） | ✅ |
| `signup_item` | **管理端** | C 端可读 |
| `signup_record` | C 端（提交）；管理端（审核状态） | ✅ |
| `message` | C 端（发布）；管理端（审核状态） | ✅ |
| `cart`、`transfer_record` | C 端 | 管理端可读 |
| `coupon`、`redeem_code` | **P1 延后，本期不建表** | — |
| `stock_adjust_log` | **管理端** | — |
| `admin_user`、`admin_role`、`admin_menu`、`admin_role_menu`、`admin_user_role`、`admin_operation_log`、`admin_login_log` | **管理端** | C 端**禁止**访问 |

### 5.2 并发写冲突的硬性约定

有两个字段会被两个应用同时触碰，必须走**同一处代码**：

1. **`ticket_type.stock` / `locked_stock`**
   - C 端下单要扣减，管理端调整库存也要改。
   - 约定：**只有 `manzhan-domain` 的 `StockService` 能修改库存字段**，任何地方禁止直接 `UPDATE ticket_type SET stock = ...`。
   - 表上必须有 `version` 字段，用 MyBatis-Plus `@Version` 乐观锁；扣减库存叠加 Redis 预扣 + Lua 原子脚本。

2. **`order.status`**
   - C 端支付回调要改为「已支付」，管理端关单/退款要改为「已关闭 / 已退款」。
   - 约定：**状态机收敛在 `OrderStateMachine`**，非法流转直接抛异常。支付回调必须幂等（按微信交易号去重）。

3. **`ticket.status`**
   - 核销动作只在管理端发生，冲突面小，但仍需分布式锁保证「同一票券不可重复核销」。

### 5.3 索引与性能注意

- 管理端报表查询（销售日报、场次报表）会做大量聚合。建议：
  - 所有报表类查询走**只读事务**（`@Transactional(readOnly = true)`）；
  - 大报表走**异步导出**（见第 8 章），不阻塞 Web 线程；
  - 订单/票券表按 `created_at`、`event_id`、`user_id` 建复合索引；
  - 若后续报表压力大，再加从库，把报表查询指向从库（架构不变，仅换数据源）。

---

## 6. 服务间通信边界（B 档的关键设计）

**结论：B 档不做服务间 RPC。**

两个应用都依赖 `manzhan-domain`，各自进程内都持有同一份业务逻辑实现，通过**共享数据库**天然共享数据。因此：

| 场景 | 做法 |
|---|---|
| 管理端查订单 / 票券 / 报名记录 / 用户 | 直接调用本进程内 `manzhan-domain` 的 Service 读同一库，**不调 C 端接口** |
| 管理端触发退款 | 本进程内调用 `RefundService`（含微信退款 API 调用与状态机流转） |
| 管理端核销票券 | 本进程内调用 `VerifyService` |
| C 端出票后管理端要看见 | 共享库，天然可见 |
| 定时任务 | 见第 8 章，用分布式锁保证单实例执行 |

**这样做的好处**：零 RPC 成本、无跨服务事务、无分布式一致性难题、无接口契约同步成本。

**代价与缓解**：

| 代价 | 缓解措施 |
|---|---|
| 两服务必须同时升级 `manzhan-domain` 版本（否则行为不一致） | parent pom 统一版本；CI 同时构建两个 jar，禁止单独升级 |
| 边界靠纪律而非物理隔离 | Code Review 检查项：`admin_*` 表不得被 C 端访问；domain 不得引入 Web/Security 依赖 |
| 未来拆微服务时需要切割 | `manzhan-domain` 已按域分包（见下），拆分时是「移包 + 加注解」而非重写 |

### 6.1 domain 层按域分包（为未来微服务预留切割线）

```
manzhan-domain/src/main/java/.../domain/
├── user/        用户与实名
├── event/       活动、场次、票种、库存
├── order/       订单、支付、退款
├── ticket/      票券、通行证、核销
├── signup/      报名项目与记录
├── message/     留言
├── marketing/   优惠券、兑换码、转让
└── admin/       RBAC、日志、字典（仅管理端使用）
```

> 当业务量真正需要 C 档时，按包拆成独立服务，把包内 Service 抽成 Feign 接口即可，**业务代码基本不动**。

---

## 7. Redis 命名空间隔离

两个应用共用一个 Redis 实例，key 必须带前缀，避免误删。

| 前缀 | 归属 | 示例 |
|---|---|---|
| `c:` | 仅 C 端读写 | `c:session:{userId}`、`c:signup:remind:{userId}` |
| `admin:` | 仅管理端读写 | `admin:token:{adminId}`、`admin:captcha:{uuid}`、`admin:login:fail:{account}` |
| `biz:` | **双方共用**（同一份业务数据） | `biz:stock:ticket_type:{id}`、`biz:lock:order:close`、`biz:lock:ticket:verify:{ticketId}`、`biz:sensitive:refresh:topic`（RTopic 频道，非普通 key） |

规则：
- `biz:` 前缀的 key 只允许通过 `manzhan-domain` 中的工具类读写，禁止在 Controller 里裸写 `redisTemplate.opsForValue().set("biz:...")`。
- 库存预扣用 **Lua 脚本**保证「查库存 → 判断 → 扣减」的原子性。
- 分布式锁统一用 Redisson，锁 key 一律 `biz:lock:` 开头。
- **敏感词词表缓存**（✅ 2026-10-12）：各实例本地缓存启用词表（`SensitiveWordCacheSupport`，domain 层、两端共用），读路径零 DB 开销；管理端 `MSG-05/06` 写词库后 evict 自身 + 经 RTopic `biz:sensitive:refresh:topic` 广播所有实例失效。**pub/sub 是 fire-and-forget**，丢失场景由 60s 本地 TTL 兜底最终一致 —— 因此广播失败只记日志不阻断业务，且**写路径若将来加 `@Transactional` 必须把 publish 挪到 afterCommit**。将来匹配算法升级 Aho-Corasick 时只换缓存值（词表 → 自动机），失效机制不动。验证流程见 `ROADMAP-AND-STATUS.md §五` §6.3。

---

## 8. 定时任务归属

两个进程都会启动 `@Scheduled`，必须明确归属并加锁，否则将来多实例部署会重复执行。

| 任务 | 归属服务 | 频率 | 说明 |
|---|---|---|---|
| 超时未支付订单关单 + 释放库存 | `manzhan-api-c` | 每 1 分钟 | 与交易强相关 |
| 票券过期失效 | `manzhan-api-c` | 每小时 | — |
| 报名进度订阅消息推送 | `manzhan-api-c` | 每 5 分钟 | 依赖微信订阅消息 |
| 微信支付对账 | `manzhan-api-admin` | 每日 03:00 | 财务侧 |
| 报表预计算（日报/场次报） | `manzhan-api-admin` | 每日 04:00 | 供看板快速加载 |
| 操作日志归档 | `manzhan-api-admin` | 每月 1 日 | 冷数据清理 |

**强制要求**：所有定时任务方法必须带分布式锁（`@SchedulerLock` 或 Redisson `tryLock`），锁 key 用 `biz:lock:job:{任务名}`。同时提供配置开关 `manzhan.job.enabled`，便于本地调试时按需关闭。

> ### 现状速查 —— 定时任务落地情况（2026-10-12 实测）
>
> 权威的任务清单是 `BUSINESS-RULES.md §9`（**14 项**，本表上方只列了其中 6 项）。
> 下列数字来自**真机启动后的日志**，不是代码存在性统计。
>
> | 项 | 实测值 |
> |---|---:|
> | §9 定义任务总数 | **14** |
> | 已可被调度触发 | **4 / 14** |
> | 其中业务体完整 | **3**（`order-timeout-close`、`ticket-expire`、`stock-reconcile`） |
> | 🟡 仅调度壳（不执行实际动作） | **1**（`refund-retry` —— 只扫描并分类计数，不调退款、不置 `FAILED`，因微信支付未接入） |
> | 未落地 | **10**（`order-pay-query`、`event-finish`、`signup-notify`、`transfer-expire`、`refund-query`、`pay-reconcile`、`report-precompute`、`admin-log-archive`、`signup-item-close`、`order-completed-batch`） |
> | 锁实现 | `com.manzhan.common.redis.JobLockGuard`：Redisson `tryLock(waitTime=0, lease)`，key = `biz:lock:job:{任务名}`，`finally` 仅释放自己持有的锁 |
> | 开关 | `manzhan.job.enabled`：`application-shared.yml` 默认 `false`；**仅在 `prod` / `remote` 分档置 `true`**（分档配置，非改默认值） |
>
> **验证证据**（本机 MariaDB 11.8 + Redis 5.0.14，`SERVER_PORT=8080` 手工启动）：
> ```
> 01:33:50 定时任务完成：job=order-timeout-close, 处理=3, 失败=0, 耗时=567ms   ← 真实关掉 3 个超时订单
> 01:33:51 定时任务完成：job=stock-reconcile,     处理=10, 失败=0, 耗时=61ms
> 01:35:20 定时任务完成：job=ticket-expire,       处理=1, 失败=0, 耗时=25ms    ← 真实置过期 1 张票
> 01:40:15 refund-retry 扫描：可重试 1 条、重试已耗尽 0 条（支付未接入，不执行）
> 01:38:09 定时任务跳过本轮：未获取到锁 —— job=order-timeout-close          ← 人为占锁后生效
> 关闭开关启动 80s：定时任务日志命中 0 条                                    ← 默认关闭有效
> ```

---

## 9. 环境与配置

| 项 | C 端 | 管理端 |
|---|---|---|
| 配置文件 | `manzhan-api-c/src/main/resources/application.yml` + `application-{local,dev,remote,prod}.yml` | `manzhan-api-admin/src/main/resources/application.yml` + `application-{local,dev,remote,prod}.yml` |
| 端口 | `server.port: 8080` | `server.port: 8081` |
| Context Path | `/`（接口自身带 `/api` 前缀） | `/`（接口自身带 `/api/admin` 前缀） |
| 公共配置 | 抽到 `manzhan-common` 的 **`application-shared.yml`**，通过 `spring.config.import: classpath:application-shared.yml` 引入 | 同左 |
| 敏感配置 | 微信 AppSecret、支付密钥、数据库密码走环境变量或配置中心，**不入库不入 Git** | 同左 |

**profile 职责**

| profile | 连接目标 | 凭据存放 | 接口文档 | SQL 日志 |
|---|---|---|---|---|
| `local` | `127.0.0.1:3306/manzhan_ticket` | 明文写在**被 gitignore 忽略**的 `application-local.yml`，仓库只留 `.example` 模板 | 开 | 开 |
| `dev` | 开发共享库 | 全部 `${ENV_VAR}` 占位符 | 开 | 开 |
| `remote` | 远程 / 预发库 | 全部 `${ENV_VAR}` 占位符 | 开 | 关 |
| `prod` | 生产库 | 环境变量 / 配置中心 | **关** | **关** |

- 原文档中的 `druid` profile **已改名为 `remote`**：`druid` 是「连接池」语义，与它实际承担的「远程库环境」职责无关，会长期误导。连接池已确定为 Spring Boot 默认的 HikariCP。
- 原拟名 `application-common.yml` **已改名为 `application-shared.yml`**：`application-common.yml` 恰好匹配 Spring Boot 的 `application-{profile}.yml` 命名模式，一旦有人误设 `SPRING_PROFILES_ACTIVE=...,common` 会导致重复加载。
- `local` profile 的 `application-local.yml` 被 `.gitignore` 忽略，**不存在时应用会以「Failed to configure a DataSource」启动失败**——这是预期行为，克隆后第一步应执行 `cp application-local.yml.example application-local.yml` 并填写凭据。
- 本机开发注意：3306 端口实际由 **MariaDB 12.1** 提供服务，故 `local` 使用 MariaDB 驱动 + `jdbc:mariadb://`；`dev/remote/prod` 仍按技术栈使用 MySQL 8 驱动 + `jdbc:mysql://`。两个驱动同时存在于 classpath，由 profile 决定实际使用哪个。`utf8mb4_0900_ai_ci` 在 MySQL 8.0 与 MariaDB 12.1 上均已实测可用，因此 `V1__baseline.sql` 无需为兼容性降级排序规则。

**Flyway 归属（硬性）**

- 迁移脚本只有一份，放在 `manzhan-common/src/main/resources/db/migration/`（两个应用共同依赖 common，天然可见）。
- 只有 `manzhan-api-admin` 引入 Flyway 并设 `spring.flyway.enabled: true`；C 端 `enabled: false` 且**不引入依赖**。
- **2026-10-15：V2~V8 按原执行顺序并回基线，迁移目录重回唯一文件**（志愿者档案 / 文件对象台账 / 字典全量种子 / 加宽 `qr_token` / 读路径性能索引 / `refund_apply.ticket_ids`）。表数量 40 → **43 张**；`flyway_schema_history` 只需一行 `V1`。已实跑验证：空库全新执行 + 与顺序执行结果做 `information_schema` 全量 diff（表 / 列 / 索引 / 种子零差异）。
- **2026-10-12：收敛为单一 SQL 初始化文件 `V1__baseline.sql`**（原 `docs/schema.sql`、`V14__c_demo_seed_banner`、`V15__c_demo_seed_cover`、`V16__normalize_image_url` 均已删除）。V14/V15/V16 的内容按原顺序（seed banner → 修 cover → URL 归一化）并入基线末尾，**行为等价**；对应地 `flyway_schema_history` 中 version 14/15/16 三行已清理。`reinit-db.ps1` 改为直接执行 `V1__baseline.sql`。
- **2026-10-09：迁移压缩为单一全量基线 `V1__baseline.sql`**（原 V1–V14 逐版本脚本已删除）。改结构或种子时**只改 `V1__baseline.sql` 一处**，不再需要同步双源（已剥离 DB 级语句 `CREATE DATABASE` / `USE` / `SET NAMES` / `SET FOREIGN_KEY_CHECKS` / `IF NOT EXISTS`）。
  - 压缩理由：产品尚未上线、无生产库需要按版本升级；逐版本迁移的成本（每加一个权限点就要新开一个永不重放的迁移文件，且 `V1~V11` 的 `admin_role_menu` 授权与后续收回彼此叠加）已高于其价值。
  - 代价：失去按版本增量升级与回滚能力；代价可接受的前提是**上线前把基线冻结**。
- `baseline-on-migrate: true` 必须与 **`baseline-version: 1`** 成对出现：
  - 空库（零张表）→ Flyway 视作全新，执行 `V1__baseline.sql` 建表灌种子；
  - 非空库且无历史（手工跑过 `V1__baseline.sql`，或旧迁移链建过库）→ 自动记为「V1 已应用」并跳过，**不重复建表**；
  - ⚠️ **不能设 0**：设 0 时非空库被记为「V0 已应用」，但 Flyway 仍会执行 V1 ⇒ 在已有表的库上重复 `CREATE TABLE` 直接报错。
- 旧迁移链（V1~V8 任一版本）建过库的环境需**一次性重置历史**（先备份）：`DELETE FROM flyway_schema_history;` 然后重启，Flyway 会自动 baseline 到 1。
- `clean-disabled: true` 为生产铁律；`validate-on-migrate: true` 保证脚本被改动后立即暴露。

---

## 10. 演进到微服务的路径（预留，不现在做）

若将来要升级到 C 档（Nacos + Gateway + 按域拆服务），按以下顺序推进，**全程不推翻已写的业务代码**：

| 步骤 | 动作 | 影响面 |
|---|---|---|
| 1 | 引入 Nacos，两个应用注册为服务，配置迁移到配置中心 | 只加依赖与配置 |
| 2 | 把 `manzhan-domain` 按包拆为 `manzhan-svc-user` / `-event` / `-order` / `-ticket` / `-signup` 等独立工程 | 移包 + 各自加启动类 |
| 3 | 跨域调用改为 OpenFeign：把原来直接调的 `XxxService` 抽成 Feign 接口，原实现保留 | 加一层接口 |
| 4 | 引入 Spring Cloud Gateway，Nginx 只指向网关 | 网关配置 |
| 5 | 库按服务拆分（`manzhan_ticket` → 多库），跨库查询改为 API 聚合 | **成本最高的一步** |
| 6 | 跨服务事务：优先改造为「本地事务 + 领域事件 + 最终一致」，确需强一致再上 Seata | 业务改造 |

> 判断何时该升级：出现**独立团队 ownership 冲突**、**单域需要独立扩缩容到明显不同的规格**、或**数据库写入成为瓶颈**时再动。在单人维护阶段，B 档的收益/成本比最高。

---

## 11. 风险清单与注意事项

| # | 风险 | 影响 | 应对 |
|---|---|---|---|
| 1 | 两服务 domain 版本不一致 | 业务行为漂移 | parent pom 统一版本，CI 同时构建 |
| 2 | 共享库并发写覆盖 | 库存/订单状态错乱 | 唯一写入方约定 + 乐观锁 + 状态机 |
| 3 | C 端误访问 `admin_*` 表 | 越权/耦合 | Code Review 必查项；必要时在 C 端启动时校验 Mapper 包路径 |
| 4 | 管理端端口暴露公网 | 后台被扫描爆破 | 只监本机 + Nginx IP 白名单 + 登录失败锁定 |
| 5 | 两服务各自启动定时任务 | 任务重复执行 | 强制分布式锁 + `manzhan.job.enabled` 开关 |
| 6 | 微信支付回调重复/丢失 | 少发货或重复发货 | 回调幂等（交易号去重）+ 主动查单对账 |
| 7 | 生产环境 Knife4j 开放 | 接口全暴露 | prod profile 关闭 doc 与 swagger 资源 |
| 8 | Redis key 冲突 | 误删他方缓存 | 强制前缀规范（第 7 章） |
| 9 | 报表查询拖慢交易库 | C 端下单变慢 | 只读事务 + 异步导出 + 预留从库 |
| 10 | 实名/手机号明文泄露 | 合规风险 | 加密存储 + 脱敏展示 + 查看审计 |
| 11 | Spring Boot 3.5.x 已于 2026-06-30 终止 OSS 支持 | 长期无安全补丁 | 本项目锁定 3.5.16（该线最后一个 OSS 版本）。待业务稳定后评估升级 Spring Boot 4.x，届时需同步替换三处坐标：`mybatis-plus-spring-boot4-starter`、`redisson-spring-data-4x`、`knife4j-openapi3-boot4-spring-boot-starter`；升 4.x 前先确认 Jackson 3 迁移影响 |
| 12 | 本地开发库为 MariaDB，生产为 MySQL 8 | 方言/排序规则差异 | 已实测 `utf8mb4_0900_ai_ci` 与全部 DDL 在两者上均可执行；Flyway 对 MariaDB 12.1 会打「upgrade recommended」告警（其已测试上限为 11.2），不影响执行，但**本地上限不等于生产可用性**，上线前需在 MySQL 8 上完整跑一遍 V1/V2 |

---

## 12. 文档交付状态与下一步

**需求与设计文档已全部交付**，共 7 份：

| # | 文档 | 版本 | 说明 |
|---|---|---|---|
| 1 | `docs/PRD.md` | v1.2 | C 端微信小程序需求（Q1–Q18 决策已全部关闭） |
| 2 | `docs/PRD.md（管理端篇）` | v1.1 | 管理端需求（PC Web + 移动端响应式） |
| 3 | `docs/ARCHITECTURE.md` | v1.1 | 本文档（架构基线） |
| 4 | `docs/ARCHITECTURE.md（数据模型篇）` | — | 数据模型与字段级设计 |
| 5 | `docs/BUSINESS-RULES.md` | — | 业务规则与状态机 |
| 6 | `docs/API-CONTRACTS.md（C 端篇）` | — | C 端接口契约 |
| 7 | `docs/API-CONTRACTS.md（管理端篇）` | — | 管理端接口契约 |

**下一步（已改为检查点制，每步可独立验证后推进）**：

| 检查点 | 内容 | 状态 |
|---|---|---|
| 检查点 1 | Maven 多模块骨架 + 建库跑通：4 模块可编译打包、双应用可启动、MySQL 与 Redis 连通、Flyway 建出 33 张表 + RBAC 种子数据（6 角色 / 84 权限点 / 超管账号） | ✅ 已完成（2026-09-29） |
| 检查点 2 | `manzhan-api-admin` 的 RBAC 与活动 / 票种管理（C 端依赖其产出数据，故必须先行） | ⬜ 未开始 |
| 检查点 3 | 小程序端 MVP：浏览 → 下单 → 支付 → 出票 → 核销 | ⬜ 未开始 |
| 检查点 4 | 管理端增强：退款两级审批、报名审核、报表对账 | ⬜ 未开始 |

**检查点 1 的产物**：

```
manzhan-ticket/
├── pom.xml                    父 POM：Java 21 / Spring Boot 3.5.16 / 统一依赖版本
├── manzhan-common/            统一响应体 R<T>、异常体系、traceId、Redis 配置、Web 横切自动装配
│   └── resources/
│       ├── application-shared.yml              两端共用的公共配置
│       ├── META-INF/spring/...AutoConfiguration.imports
│       └── db/migration/V1__baseline.sql        全量基线：43 张表 + 全部种子数据
│                                                （原 docs/schema.sql、V14/V15/V16、V2~V8 已陆续并入；
│                                                 16 目录 / 37 菜单 / 103 权限点 + 6 角色 + 超管账号 + C 端演示种子）
├── manzhan-domain/            BaseEntity、MyBatis-Plus 拦截器、8 个域包（含 enforcer 依赖闸门）
├── manzhan-api-c/             :8080 ｜ com.manzhan.api.miniapp
└── manzhan-api-admin/         :8081 ｜ com.manzhan.api.admin（唯一执行 Flyway）
```

**本地启动速查**（两台应用需分别启动）：

```bash
mvn clean package -DskipTests
java -jar manzhan-api-admin/target/manzhan-api-admin-1.0.0-SNAPSHOT.jar   # :8081，先启动以完成迁移
java -jar manzhan-api-c/target/manzhan-api-c-1.0.0-SNAPSHOT.jar           # :8080
curl http://127.0.0.1:8081/actuator/health    # 期望 status=UP，db / redis 均 UP
```

---

> 本文档为架构基线。任何偏离（尤其第 5 章写入归属、第 6 章无 RPC、第 7 章 key 前缀）需评审后修订本文档再实施。

---

# 第二篇 · 数据模型（原 DATA-MODEL）


> 🔴 **本文是「设计基线」，不是现状报告。**
> **现状（2026-11-11 复测）**：库内 51 张表、`db/migration/` 4 个迁移文件；下方「43 表 / 唯一 SQL」均为 2026-10 设计快照，**不得作为现状引用**
> → 实测数据见 [`ROADMAP-AND-STATUS.md §四`](ROADMAP-AND-STATUS.md)
>
> **本文与现状的已知差异（2026-11-11 复测）**：
>
> | 项 | 本文 | 实测 |
> |---|---|---|
> | 表数量 | **§4 登记 43 张**（设计快照） | ✅ 2026-11-11 实测库内 **51 张**（基线 43 + V2~V4 增量 8 + `flyway_schema_history`）；§4 清单仍是基线的权威字段级定义 |
> | `manzhan-common/src/main/resources/db/migration/` | 权威 DDL 来源 | ✅ 2026-11-11 实测 **4 个迁移文件**：`V1__baseline.sql`（基线 43 表，§4 与之零差异）+ `V2__field_event.sql` / `V3__field_control.sql` / `V4__menu_dir_regroup.sql`；V1 严禁改动 |
> | Flyway 迁移链 | — | 🟢 V1 单基线（43 表 + 种子）曾收敛到无空洞；**2026-11-02 起新增 V2~V4 增量**（现场事件 / 现场限流 / 菜单重组），下一个新迁移应取 `V5` |
> | C 端 Flyway | 由 admin 独占 | ✅ 成立（api-c `flyway.enabled: false`） |
>
> 📌 **§4 表清单已补齐 40 张**（2026-10-12 复核）。**2026-10-13 V2 增补：40 → 42 张**（`volunteer_profile` / `volunteer_attendance`，见 §5.7.16~17 与 §4 补登记注）。字段级定义（§5）本身可信度高，优先以
> `V1__baseline.sql` 为准做交叉核对。枚举字典（§6）注意 `pass.type` **8值** / `pass_apply.pass_type` **3值** 的口径差异（V2：志愿者自 STAFF 拆分；**V7 起 `pass_apply` 实际只受理 `VOLUNTEER`**，见下）。
>
> 📌 **2026-10-20 基线并入（原 V7：报名 → 通行证打通）**：
> 本节描述的结构**已直接写入 `V1__baseline.sql`**（不再有 V7 迁移文件）——
> 当日把 V2~V7 全部按净效果并回基线，`db/migration/` 重新收敛为唯一一个 SQL。
> - `signup_item` + `grant_pass_type`（NULL 不发证 / `COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` 审核后发 / `STAFF` 签到后发）+ `idx_si_grant(event_id, grant_pass_type)`；
> - `pass` + `source`（`APPLY` 申证 / `SIGNUP` 报名 / `ADMIN` 直发）+ `source_signup_record_id`（**报名发证的幂等键**，`uk_pass_source_signup`，允许多 NULL）；
> - 发证收敛为「四种触发、一个 INSERT」：报名审核通过（COSER/摄影师）、签到成功（执勤志愿者 STAFF）、申证审核通过（VOLUNTEER）、主办方直发。**`pass_apply` 不再是必经环节**，`uk_pass_apply` 只对申证来源生效。
> - 语义变化：`pass.type` 从「身份标签」收敛为「**现场通道**」——`STAFF` 含执勤志愿者，`VOLUNTEER` 专指老志愿者以观众身份入场。
> - 同期并入的还有 `verify_revoke_apply`（核销撤销申请）与 `event_image`（活动详情图集）两张表，
>   以及 `banner.position` 收敛为仅 `HOME_TOP`。基线现状：**45 张表 / 45 主键 / 40 唯一键 / 120 二级索引**。
>
> ---
>
> 版本：v1.0　｜　撰写日期：2026-09-28　｜　项目代号：`manzhan_ticket`　｜　撰写：后端架构师

---

## 1. 文档信息

| 项 | 内容 |
|---|---|
| 文档名称 | 漫展票务项目 数据模型设计文档 |
| 版本 | **v1.0** |
| 撰写日期 | 2026-09-28 |
| 文档语言 | 中文 |
| 上游文档 | `docs/PRD.md`（C 端小程序 PRD v1.1）、`docs/PRD.md（管理端篇）`（管理端 PRD v1.0）、`docs/ARCHITECTURE.md`（架构设计 v1.0）、`docs/BUSINESS-RULES.md`（业务规则与状态机 v1.0） |
| 下游产物 | `V1__baseline.sql`（唯一建库脚本；原 `schema.sql` 已删除并入）、MyBatis-Plus Entity / Mapper、Knife4j 接口请求响应体 |
| 覆盖范围 | 数据库 `manzhan_ticket` 全部 **43 张表** 的字段级定义、索引、约束与量级预估（2026-10-01 由 33 张补为 40 张，新增 V10/V11 的 7 张，见 §5.7.9~§5.7.15；2026-10-12/13 再补 V3 文件台账 1 张、V2 志愿者 2 张） |
| 命名口径 | 实体名、表名、状态枚举**一律沿用** PRD / PRD-admin / ARCHITECTURE / BUSINESS-RULES 既有定义，不另起一套 |
| 修订记录 | **v1.0（2026-09-28）** 初版；同日与 `BUSINESS-RULES.md` 完成对齐（字段更名、枚举收敛、票券作废语义）；同日按用户裁决：**通行证定为不可转让的身份类凭证**，`pass.status` 独立四值，`transfer_record` 仅承载票券。详见第 10.1 节<br>**v1.1（2026-09-29）** `schema.sql` 已派生出 Flyway 迁移脚本 `V1__init_schema.sql`（去除 `CREATE DATABASE` / `USE` / `SET NAMES` / `SET FOREIGN_KEY_CHECKS` 与 `IF NOT EXISTS`，**DDL 本体逐字未改**），种子数据见 `V2__init_seed.sql`（6 角色 + 84 权限点 + 超管账号）。两个脚本位于 `manzhan-common/src/main/resources/db/migration/`，**仅 `manzhan-api-admin` 执行**。已实测全部 DDL 在 MySQL 8.0 与 MariaDB 12.1 上均可执行，`utf8mb4_0900_ai_ci` 无需降级<br>**v1.2（2026-09-29）** ①`pass.status` 由**独立四值收为三值**（删 `USED`）：核验只确认身份、不改生命周期状态，`USED` 为不可达死状态，核验痕迹由 `verify_count` / `first_verify_time` / `last_verify_time` 承载；C 端通行证 Tab 四态→三态。②`pass` 新增 **`physical_pass_no`**（实体通行证编号）+ 唯一键 `uk_pass_physical(event_id, physical_pass_no)`。③`STAFF` 明确涵盖「工作人员 / 志愿者」（二者不区分）。迁移脚本 `V4__add_pass_physical_pass_no.sql`<br>**v1.3（2026-09-29）** ①`pass.type` 由三值**扩展为七值**（新增 `EXHIBITOR` 摊位摊主·参展商 / `PARTNER` 合作伙伴 / `GUEST` 嘉宾 / `PRESS` 媒体），七类**一律免门票**；②`ticket_type.ticket_category` **由四值收为二值**（删 `PRESS` / `GUEST`）：媒体/嘉宾等持证人改走 `pass` 通道入场、系统不为其发票，原 `PRESS` / `GUEST` 票种类别失去存在前提，且与 `pass.type` 同名易混。迁移脚本 `V6__extend_pass_type_seven_values.sql`<br>**v1.4（2026-09-29）** 业务参数全量冻结（`BUSINESS-RULES.md` §10.1 的 17 项 + §10.2 的 9 个决策点全部关闭，`C-4` / `C-5` 随之关闭）。数据模型侧三处变更：①`ticket_type.session_bind_type` **列默认值 `EVENT_WIDE` → `SINGLE_SESSION`**（符合按天购票主流）；②`ticket_type.refund_rollback_stock` **列默认值 1 → 0**（展会类不回滚库存）；③`message.intercept_type` **取值 `INTERCEPT` / `PENDING` → `REJECT` / `REVIEW`**（与业务参数 `message.intercept_action` 同名，消除映射）。迁移脚本 `V8__freeze_business_params.sql`<br>**v1.5（2026-10-01）** 文档收口，**表清单 33 → 40 张**：①补登记 V10/V11 增补的 7 张表（`export_task` / `coupon` / `coupon_grant` / `redeem_code` / `notice` / `sensitive_word` / `signup_checkin`），字段级定义见 §5.7.9~§5.7.15，逻辑外键补 §5.8.2 S22~S33（21 → 33 行）；②第 6 章枚举字典由 52 组 / 186 项补为 **64 组 / 230 项**；③第 7 章索引计数由「113 个二级索引 + 33 个主键」订正为 **139 个二级索引（唯一 35 + 普通 104）+ 40 个主键**，并补录此前漏登记的 `uk_pass_physical`；④§8.1 唯一键清单由 30 条补为 **35 条**；⑤§9.2 量级预估补 7 张新表；⑥新增 §2「MariaDB 的 `JSON` 落地形态」环境说明（`JSON` ≡ `longtext`，6 列，比对时按等价处理）；⑦§10 的 `U9`（优惠券 / 兑换码是否建表）由「待确认」改为「已建表」，新增 `U13`（7 张表纳入基线）与 `U14`（归属域裁决）。**依据**：`schema.sql` 七·补节（`:1144`-`:1367`）+ `information_schema` 实测（40 张表逐表列名零差异），见 `IMPLEMENTATION-GAP-AUDIT.md` §5.5 / §5.6<br>**v1.6（2026-10-09）** **Flyway 迁移压缩为单一全量基线**：删除 V1–V14 逐版本脚本，改为 `manzhan-common/src/main/resources/db/migration/V1__baseline.sql`（由 `docs/schema.sql` 派生，仅剥离 `CREATE DATABASE` / `USE` / `SET NAMES` / `SET FOREIGN_KEY_CHECKS` / `IF NOT EXISTS`，DDL 与种子逐字一致）。同时 `docs/schema.sql` 合并至 V14 终态：新增 C 端演示业务种子（2 活动 / 4 场次 / 6 票种 / `pass_type` 七值字典）、3 个权限点（`adm:verify:view:all` / `adm:pass:scan` / `adm:pass:identity`）与角色收放（核销员收回巡场看板、只读观察者收回 `adm:verify:view`）。`spring.flyway.baseline-version` 由 0 改为 **1**（非空库自动记为「V1 已应用」并跳过，避免重复建表）。数据模型本身零变化（仍 40 表 / 139 二级索引）。**依据**：`docs/schema.sql`（已删，历史）头部「版本状态」+ `ARCHITECTURE.md` 第 9 章「Flyway 归属（硬性）」<br>**v1.7（2026-10-12）** **收敛为单一 SQL 初始化文件**：删除 `docs/schema.sql` 与 V14/V15/V16 三个迁移文件，内容按原顺序（seed banner → 修 cover → URL 归一化）并入 `V1__baseline.sql` 末尾，**行为等价**；`reinit-db.ps1` 改为直接执行基线。⚠️ 该改动**已入库**。数据模型零变化（仍 40 表 / 139 二级索引）<br>**v1.8（2026-10-15）** **迁移目录再收敛为唯一 SQL**：V2~V8（志愿者档案 / 文件对象台账 / 字典全量种子 / `qr_token` 加宽 / 读路径性能索引 / `refund_apply.ticket_ids`）按原执行顺序并入 `V1__baseline.sql`，目录重回单一文件。表清单 **43 张无变化**（V3 的 `file_object` 早已登记在第 43 行）；刷新项：第 7 章索引计数 139 → **154 个二级索引**（唯一 38 + 普通 116）、主键 40 → **43**，MariaDB `JSON` 落地形态 6 列 → **7 列**（新增 `refund_apply.ticket_ids`），头部现状表与「Flyway 归属」小节同步。`DictSeedConsistencyTest` 的种子文件指向由 V4/V5 两个文件改为单一基线。**依据**：合并后空库实跑 + 与顺序执行结果做 `information_schema` 全量 diff（表 / 列 / 索引 / 字典 / 菜单 / 角色种子零差异） |

### 1.1 与上游文档的关系

| 上游文档 | 本文档承接的内容 |
|---|---|
| `PRD.md` 第 8.1 节（业务实体清单） | 本文档把「实体职责」细化为**逐字段可建库定义**；**删除** `point_account` / `point_record`（本期不做积分） |
| `PRD.md（管理端篇）` 第 8.1 节（管理端新增实体 12 个） | 全部纳入本文档「管理域」，并补齐字段与索引 |
| `ARCHITECTURE.md` 第 5 章（表写入归属） | 作为本文档「第 4 章 表清单总览」中**唯一写入方**列的直接依据；冲突处以本文档标注为准 |
| `ARCHITECTURE.md` 第 5.2 节（并发写硬性约定） | 落实为本文档「第 8 章 关键约束」中的字段级约束 |

### 1.2 本轮已确认产品决策（对数据模型的硬约束）

| # | 决策 | 对表结构的影响 |
|---|---|---|
| D1 | 单体主办方自营 | **不引入 `tenant_id`**，无多租户字段 |
| D2 | 购票与核销入场强制实名 | `realname` 为下单/核销前置；限购按**身份证哈希**累计 |
| D3 | 留言板纯社区展示，禁止交易内容 | `message` 具备命中拦截词结果与审核状态；`message_report` 提供举报机制 |
| D4 | 通行证 = 身份类资格凭证 | `pass.type` 三值；**不设计为多次入场凭证** |
| D5 | 多次入场 = VIP 票种特权 | `ticket_type.entry_limit` + `ticket.used_count` / `ticket.entry_limit` |
| D6 | 退款仅人工审批 | `refund_apply` 两级审批（初审 / 复核）字段 |
| D7 | 本期不做积分 | **无 `point_account` / `point_record`，也不预留积分字段** |
| D8 | 本期不做黑卡会员 | **无会员等级表** |
| D9 | 全新自建，无第三方票务对接 | **无实体票认证表、无第三方对接表** |
| D10 | C 端为微信小程序原生 | 不影响数据模型 |

---

## 2. 设计约定

| 约定项 | 规定 | 理由与说明 |
|---|---|---|
| **主键策略** | 统一 `id BIGINT UNSIGNED NOT NULL`，应用侧由 MyBatis-Plus `ASSIGN_ID`（雪花算法）生成 | ① 双应用共享单库，雪花不依赖 DB、无跨进程自增争用；② 趋势递增，降低 InnoDB 页分裂；③ 对外不暴露业务体量（对比自增）；④ 未来分库无需改造。**展示用业务号另设 `*_no` 字段**（见下） |
| **业务展示号** | 订单 `order_no`、票券 `ticket_no`、退款 `refund_no`、报名 `signup_no`、通行证 `pass_no`、用户 `user_no` 等，`VARCHAR(32)` 全局唯一 | PRD 要求「展示用户ID（`ID 27435518445` 样式）」，雪花主键不便展示，故独立生成可读业务号 |
| **审计字段** | 所有业务表统一含：`created_at`、`updated_at`、`created_by`、`updated_by`、`version`、`deleted` | C 端写入的表 `created_by / updated_by` 存 `user_id`；管理端写入的表存 `admin_user.id` |
| **逻辑删除** | `deleted TINYINT NOT NULL DEFAULT 0`（0 未删除 / 1 已删除），MyBatis-Plus `@TableLogic` | 全部业务表启用；**日志类表（`admin_operation_log` / `admin_login_log` / `verify_record` / `stock_adjust_log`）不启用逻辑删除**，仅追加不可改 |
| **乐观锁** | `version BIGINT NOT NULL DEFAULT 0`，MyBatis-Plus `@Version` | 重点用于 `ticket_type`（库存）、`order`（状态机）、`ticket`（核销）、`refund_apply`（审批） |
| **金额单位** | **一律以「分」为单位的整数字段**，类型 `BIGINT` | 禁止 `DECIMAL`/浮点，规避精度误差；`BIGINT` 表示范围为业务预留充足余量；字段命名以 `_amount` 结尾 |
| **时间类型** | 统一 `DATETIME`（秒级），`created_at` / `updated_at` 由 DB `DEFAULT CURRENT_TIMESTAMP` / `ON UPDATE CURRENT_TIMESTAMP` 维护 | 本项目无毫秒级精度需求；对外展示统一按 `Asia/Shanghai` |
| **字符集 / 排序规则** | `utf8mb4` / `utf8mb4_0900_ai_ci` | 支持 emoji（用户昵称/留言必需）；`utf8mb4_0900_ai_ci` 为 MySQL 8.0 默认且性能优于 `unicode_ci` |
| **存储引擎** | `InnoDB`，`ROW_FORMAT=DYNAMIC` | 事务 + 行锁 + 大字段外置 |
| **布尔表示** | `TINYINT(1)`，`0` = 否 / `1` = 是，字段名以 `is_` / `has_` 语义前缀或 `_enabled` 结尾 | MySQL 无原生 BOOLEAN，统一约定避免 0/1/NULL 三态混淆 |
| **枚举存储** | **`VARCHAR(16~32)` 存储字符串枚举名**（如 `PAID`），不使用 MySQL `ENUM` 类型、不使用整型 magic number | ① 字符串枚举与代码里的常量名一一对应，免转换层；② 新增枚举值**无需 DDL**（MySQL ENUM 加值需 `ALTER TABLE` 锁表）；③ SQL / 日志 / 报表可读，排障成本低；④ 双应用共享 domain，不会出现「两边映射表漂移」；⑤ 显示名与排序由 `dict_data` 字典表配置，支持运营侧调整文案 |
| **字典表** | 见下方「字典的三档口径」——**不是**「所有下拉类枚举都进字典」；**系统内置字典不允许删除** | 对应 ADM-A07；⚠️ 2026-10-13 字典实装订正 |
| **索引命名** | 主键 `PRIMARY`；唯一键 `uk_<字段缩写>`；普通索引 `idx_<字段缩写>`；复合索引 `idx_<字段1>_<字段2>`；逻辑外键 `fk_` 前缀仅用于注释标注，不建物理外键 | 见第 8.2 节 |
| **表命名** | `snake_case` 小写单数；关联表用 `<主表>_<从表>`（如 `admin_role_menu`）；日志表以 `_log` / `_record` 结尾 | 与 PRD 实体名保持一致 |
| **字段命名** | `snake_case`；外键统一 `<实体>_id`；快照字段以 `_name` / `_snapshot` 结尾；脱敏字段以 `_mask` 结尾；密文以 `_cipher` 结尾；哈希以 `_hash` 结尾 | — |
| **IP 字段** | `VARCHAR(64)`（兼容 IPv6） | — |
| **URL 字段** | `VARCHAR(512)`，多图以 `JSON` 数组字符串存放 | 图片/附件走 MinIO/OSS，库内只存相对 key 或 URL |
| **JSON 字段** | MySQL 原生 `JSON` 类型（表单定义、表单提交值、回调原文） | 便于管理端按字段名检索（`->>`）；**不可用于需要索引过滤的高频列** |
| **分页** | 列表查询统一走 `created_at DESC, id DESC` 游标/深分页优化 | 管理端默认 20 条、最大 100 条 |
#### 字典的三档口径（2026-10-13 字典实装订正）

> ⚠️ 本节**订正**了 §2 原先「所有下拉类可配置枚举同步维护进 `dict_type` / `dict_data`」的表述。
> 那句话过头了：字典表能改的是 `label` / `sort` / `css_class`，**改不了 `value` 语义**——
> 业务逻辑读的是代码里的字符串常量，改字典的 `value` 不会让业务认识新值，
> 只会让存量数据变成字典里查不到的孤儿值。

| 档 | 判定 | 例子 | 字典里的角色 |
|---|---|---|---|
| **① 运营可调** | 值域由运营按业务决定，会随活动调整 | `refund_apply.reason_type`、`message_report.reason_type`、`banner.position`、`event_session.checkin_rule` | 全量可配：label / sort / css_class / 增删项 |
| **② 状态机不变量** | 值域由代码里的流转决定 | `order.status`、`ticket.status`、`refund_apply.status`、`signup_record.status`、`payment_record.status` | **只作文案覆盖**。`value` 锁死（`is_system = 1`，后端 40071 拒绝改 value）。删一项 = 该状态在下拉里消失、列表标签退化成原始值，且**没有任何报错** |
| **③ 历史事实** | 一旦入库就是已发生的事 | `ticket_type.ticket_category`、`coupon.coupon_type`、`admin_menu.menu_type`、`stock_adjust_log.adjust_type` | 仅展示其 label；`value` 同 ② 锁死 |

**落到代码上：**

| 层 | 机制 |
|---|---|
| 写入 | `DictService`：`is_system = 1` 的项禁止改 `value`（40071）、禁止删除（40068）；`css_class` 按 Arco 13 色相名白名单校验（40072） |
| 分组粒度 | `dict_code` 一律取 **`{表名}_{列名}`**（下划线），粒度严格等于「一张表的一个列」。**不可合并两个语义不同的域**——`CLOSED` 在订单域是中性终态、在报名域是异常终止，`APPROVED` / `REFUNDED` 同理，拍平成一张大表会串色 |
| 读出口 | 管理端 `GET /api/admin/system/dicts/batch`（SYS-23，渲染用，走缓存）；`GET /api/admin/system/dicts/{dictCode}/items`（SYS-21，维护用，直查全字段含停用项）。<br>C 端 `GET /api/dict?codes=`（117，批量）/ `GET /api/dict/{dictCode}`（116），**免登录** |
| 缓存 | `DictCacheSupport`：本地内存快照 + Redisson RTopic 广播失效（跨 admin / C 端两个进程）+ 60s TTL 兜底。只含 `status = ENABLED` 的项 |
| 前端 | **字典优先、本地兜底**：字典未加载 / 接口失败 / 该项缺失时回落到 `status-map.ts`（管理端）与 `constants/enums.js`（小程序）。字典是**展示增强不是运行前提**——拉不到只影响文案，不该让页面白屏 |

> **环境说明 · MariaDB 的 `JSON` 落地形态（2026-10-01 补充，非缺陷）**
>
> 本项目目标库为 **MariaDB 11.8**，其 `JSON` 是 **`LONGTEXT` + `CHECK (JSON_VALID(col))` 的别名**，**并非独立的二进制 JSON 类型**。因此 `V1__baseline.sql` 中声明为 `JSON` 的列，在 `information_schema.columns` 中会报为 **`longtext`** —— 共 **7 列**：`message.images`、`message_report.images`、`pass_apply.form_data`、`refund_apply.evidence_urls`、`refund_apply.ticket_ids`（V8 新增）、`signup_item.form_schema`、`signup_record.form_data`（已直连 `information_schema` 实测确认，见下方命令）。
>
> **这属 MariaDB 的正常行为，与 MySQL 8.0 的表现不同，不是实现缺口，也不是 schema 漂移。** 使用 `docs/_audit_schema.py` 做三方（DB / `V1__baseline.sql` / 本文档）比对时，须对上述 7 列按 **等价处理**（`JSON` ≡ `longtext`），否则会产生「假差异」误判为列类型不一致。
>
> 复核命令（直连 MariaDB 11.8，预期 6 行）：
>
> ```bash
> MYSQL="/c/Program Files/MariaDB 11.8/bin/mysql"
> "$MYSQL" -h 127.0.0.1 -P 3306 -u root -proot -N -e "\
>   SELECT table_name, column_name, column_type FROM information_schema.columns \
>    WHERE table_schema='manzhan_ticket' AND column_type LIKE '%text%';"
> ```
>
> 校验结论见 `IMPLEMENTATION-GAP-AUDIT.md` §5.6 与附录 A.2；**本次审计实测 40 张表逐表列名零差异**，本条仅为口径说明。

---

## 3. ER 关系图

> 仅覆盖核心业务表（RBAC 三张关联表与日志表的关系已用虚线语义表达，未全部展开以保持图可读）。
>
> **本图仅标注主键、外键与关键业务字段；完整字段定义见第 5 章。**
> 说明：Mermaid 属性类型不支持空格，`BIGINT UNSIGNED` 在图中统一写作 `BIGINT_UNSIGNED`，其余类型与第 5 章逐字一致。
>
> **⚠ 图纸范围说明（2026-10-01）**：本 ER 图为 **V1 基线（33 张表）**，**未绘制 V10 / V11 增补的 7 张表**（`export_task` / `coupon` / `coupon_grant` / `redeem_code` / `notice` / `sensitive_word` / `signup_checkin`）。这 7 张表的关系**一律以 §5.8.2 逻辑外键清单 S22~S33 为权威口径**（该节为逻辑外键的唯一权威来源）。为保持图可读性**本批不重绘 ER 图**；若后续需要，可在下一批文档收口中补绘（届时 Mermaid 实体数将达 40）。

```mermaid
erDiagram
    %% ===== 用户域 =====
    user ||--o{ realname : "拥有实名"
    user ||--o{ cart : "拥有购物车"
    user ||--o{ order : "下单"
    user ||--o{ ticket : "持有票券"
    user ||--o{ signup_record : "提交报名"
    user ||--o{ message : "发布留言"
    user ||--o{ message_report : "举报"
    user ||--o{ pass : "持有通行证"
    user ||--o{ pass_apply : "申请通行证"
    user ||--o{ transfer_record : "发起/接收"

    realname ||--o{ ticket : "绑证实名"

    %% ===== 活动域 =====
    event ||--o{ event_session : "包含场次"
    event ||--o{ ticket_type : "包含票种"
    event ||--o{ banner : "推广位"
    event ||--o{ order : "成交活动"
    event ||--o{ message : "留言归属"
    event ||--o{ signup_item : "报名项目"
    event ||--o{ signup_record : "报名归属"
    event ||--o{ pass : "绑定活动"
    dict_type ||--o{ dict_data : "包含字典项"

    %% ===== 交易域 =====
    event_session ||--o{ ticket_type : "场次票种"
    event_session ||--o{ ticket : "场次校验"
    ticket_type ||--o{ ticket : "出票"
    ticket_type ||--o{ cart_item : "加购"
    ticket_type ||--o{ stock_adjust_log : "库存流水"

    cart ||--o{ cart_item : "包含明细"
    order ||--o{ order_item : "包含明细"
    order ||--o{ payment_record : "支付流水"
    order ||--o{ refund_apply : "退款申请"
    order_item ||--o{ ticket : "出票"

    %% ===== 票务域 =====
    ticket ||--o{ verify_record : "核销记录"
    ticket ||--o{ transfer_record : "转让记录"

    pass_apply ||--o| pass : "审核通过生成"

    %% ===== 报名域 =====
    signup_item ||--o{ signup_record : "报名记录"
    signup_record ||--o{ signup_material : "资质材料"

    %% ===== 互动域 =====
    message ||--o{ message_report : "被举报"

    %% ===== 管理域 =====
    admin_user ||--o{ admin_user_role : "分配角色"
    admin_role ||--o{ admin_user_role : "被分配"
    admin_role ||--o{ admin_role_menu : "绑定菜单"
    admin_menu ||--o{ admin_role_menu : "被绑定"
    admin_user ||--o{ admin_operation_log : "写操作"
    admin_user ||--o{ admin_login_log : "登录"
    admin_user ||--o{ verify_record : "核销/撤销"
    admin_user ||--o{ refund_apply : "审批"
    admin_user ||--o{ stock_adjust_log : "调整库存"

    %% ===== 实体字段（主键 PK / 外键 FK / 关键业务字段）=====

    %% --- 用户域 ---
    user {
        BIGINT_UNSIGNED id PK "主键，雪花 ID"
        VARCHAR(20) user_no "用户展示 ID，全局唯一"
        VARCHAR(64) openid "微信 openid，唯一"
        VARCHAR(16) status "NORMAL 正常 / BANNED 已封禁 / CANCELLED 已注销"
        TINYINT(1) realname_verified "是否已完成实名，购票前置"
        DATETIME last_login_at "最近登录时间"
    }
    realname {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED user_id FK "所属用户 user.id"
        CHAR(64) id_card_hash "证件号 HMAC-SHA256，唯一约束与限购累计"
        VARCHAR(64) real_name_mask "姓名脱敏"
        VARCHAR(16) verify_status "UNVERIFIED / VERIFIED / FAILED"
        TINYINT(1) is_default "默认实名，下单选持票人时的首选"
    }

    %% --- 活动域 ---
    event {
        BIGINT_UNSIGNED id PK "主键"
        VARCHAR(128) title "活动标题"
        VARCHAR(16) event_type "TICKET 售票 / SIGNUP 报名 / MIXED 混合"
        DATETIME start_time "活动开始时间"
        DATETIME end_time "活动结束时间"
        VARCHAR(24) status "DRAFT / PENDING_REVIEW / ON_SALE / OFF_SHELF / FINISHED"
        DATETIME publish_time "上架时间"
    }
    event_session {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED event_id FK "所属活动 event.id"
        VARCHAR(64) session_name "场次名称"
        DATE session_date "场次日期，按天购票核心字段"
        VARCHAR(32) checkin_rule "DATE_MATCH / TIME_WINDOW / ANY_TIME"
        INT entry_limit_default "本场次默认入场次数上限"
        VARCHAR(16) status "ENABLED / DISABLED"
    }
    ticket_type {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED event_id FK "所属活动 event.id"
        BIGINT_UNSIGNED session_id FK "绑定场次 event_session.id，NULL 为通用票"
        VARCHAR(64) name "票种名称，活动内唯一"
        BIGINT price "单价，单位分"
        INT total_stock "总库存"
        INT available_stock "可售库存"
        INT entry_limit "入场次数上限，VIP 为 N"
        VARCHAR(16) status "DRAFT / ON_SALE / OFF_SHELF / SOLD_OUT"
    }
    banner {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED event_id FK "关联活动 event.id"
        VARCHAR(32) position "HOME_TOP / EVENT_DETAIL / SIGNUP_TOP"
        VARCHAR(16) jump_type "EVENT / URL / PAGE / NONE"
        VARCHAR(16) status "ONLINE / OFFLINE"
        INT sort "轮播顺序"
    }
    cms_config {
        BIGINT_UNSIGNED id PK "主键"
        VARCHAR(64) config_key "配置键，全局唯一"
        VARCHAR(32) config_group "AGREEMENT / CUSTOMER_SERVICE / PAGE / ANNOUNCEMENT / PAY"
        VARCHAR(16) content_type "TEXT / RICH_TEXT / JSON"
        VARCHAR(16) status "ENABLED / DISABLED"
        DATETIME effective_time "生效时间"
    }
    dict_type {
        BIGINT_UNSIGNED id PK "主键"
        VARCHAR(64) dict_code "字典编码，全局唯一"
        VARCHAR(64) dict_name "字典名称"
        TINYINT(1) is_system "系统内置，禁止删除"
        VARCHAR(16) status "ENABLED / DISABLED"
    }
    dict_data {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED dict_type_id FK "所属字典类型 dict_type.id"
        VARCHAR(64) dict_code "字典编码，冗余免回表"
        VARCHAR(64) label "展示名"
        VARCHAR(64) value "存储值，与业务表枚举名一致"
        VARCHAR(16) status "ENABLED / DISABLED"
    }

    %% --- 交易域 ---
    cart {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED user_id FK "用户 user.id"
        BIGINT_UNSIGNED event_id FK "活动 event.id"
        INT item_count "明细行数"
        INT total_quantity "票券总数量"
        INT selected_quantity "已选中数量"
    }
    cart_item {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED cart_id FK "购物车 cart.id"
        BIGINT_UNSIGNED session_id FK "场次 event_session.id，通用票为空"
        BIGINT_UNSIGNED ticket_type_id FK "票种 ticket_type.id"
        INT quantity "数量"
        BIGINT price_snapshot "加购时单价快照，单位分"
        VARCHAR(16) status "VALID / INVALID"
    }
    order {
        BIGINT_UNSIGNED id PK "主键"
        VARCHAR(32) order_no "订单号，全局唯一"
        BIGINT_UNSIGNED user_id FK "下单用户 user.id"
        BIGINT_UNSIGNED event_id FK "活动 event.id"
        BIGINT pay_amount "应付金额，单位分"
        VARCHAR(24) status "PENDING_PAY / PAID / CLOSED / REFUND_APPLYING / REFUNDED / COMPLETED"
        DATETIME expire_time "支付截止时间"
    }
    order_item {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED order_id FK "订单 order.id"
        VARCHAR(32) order_no "订单号，冗余"
        BIGINT_UNSIGNED session_id FK "场次 event_session.id"
        BIGINT_UNSIGNED ticket_type_id FK "票种 ticket_type.id"
        BIGINT unit_price "单价快照，单位分"
        INT quantity "数量"
        INT ticket_count "已出票数"
    }
    payment_record {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED order_id FK "订单 order.id"
        VARCHAR(32) out_trade_no "商户订单号，唯一"
        VARCHAR(64) transaction_id "微信支付交易号，回调幂等键"
        BIGINT amount "支付金额，单位分"
        VARCHAR(16) status "PENDING / SUCCESS / FAIL / CLOSED / PARTIAL_REFUND / REFUNDED"
        DATETIME callback_time "收到回调时间"
    }
    refund_apply {
        BIGINT_UNSIGNED id PK "主键"
        VARCHAR(32) refund_no "退款单号，全局唯一"
        BIGINT_UNSIGNED order_id FK "订单 order.id"
        BIGINT_UNSIGNED user_id FK "申请用户 user.id"
        BIGINT_UNSIGNED first_reviewer_id FK "初审人 admin_user.id"
        BIGINT_UNSIGNED final_reviewer_id FK "复核人 admin_user.id"
        BIGINT apply_amount "申请退款金额，单位分"
        VARCHAR(24) status "APPLIED / FIRST_APPROVED / APPROVED / REFUNDING / REFUNDED / FAILED / REJECTED"
    }

    %% --- 票务域 ---
    ticket {
        BIGINT_UNSIGNED id PK "主键"
        VARCHAR(32) ticket_no "票券码，全局唯一，核销入口"
        VARCHAR(128) qr_token "二维码签名串"
        BIGINT_UNSIGNED user_id FK "当前持有人 user.id"
        BIGINT_UNSIGNED order_id FK "来源订单 order.id"
        BIGINT_UNSIGNED order_item_id FK "来源订单明细 order_item.id"
        BIGINT_UNSIGNED session_id FK "场次 event_session.id，通用票为空"
        BIGINT_UNSIGNED ticket_type_id FK "票种 ticket_type.id"
        BIGINT_UNSIGNED realname_id FK "绑定实名 realname.id"
        BIGINT_UNSIGNED transfer_id FK "进行中的转让 transfer_record.id"
        INT transfer_count "已发起转让次数，上限取业务参数 transfer_max_times（默认 1）"
        INT used_count "已入场次数"
        INT entry_limit "入场次数上限快照"
        VARCHAR(16) status "UNUSED / USED / EXPIRED / TRANSFERRING / TRANSFERRED / VOIDED"
    }
    verify_record {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED ticket_id FK "票券 ticket.id"
        VARCHAR(32) ticket_no "票券码，冗余"
        BIGINT_UNSIGNED session_id FK "场次 event_session.id"
        BIGINT_UNSIGNED verify_admin_id FK "核销人 admin_user.id"
        INT entry_seq "第几次入场"
        VARCHAR(16) verify_method "CAMERA / SCANNER / MANUAL"
        DATETIME verify_time "核销时间"
    }
    pass_apply {
        BIGINT_UNSIGNED id PK "主键"
        VARCHAR(32) apply_no "申请单号，全局唯一"
        BIGINT_UNSIGNED user_id FK "申请人 user.id"
        VARCHAR(32) pass_type "COSER_FREE / OFFICIAL_PHOTOGRAPHER / STAFF / EXHIBITOR / PARTNER / GUEST / PRESS"
        BIGINT_UNSIGNED event_id FK "申请活动 event.id"
        BIGINT_UNSIGNED realname_id FK "申请实名 realname.id"
        BIGINT_UNSIGNED auditor_id FK "审核人 admin_user.id"
        BIGINT_UNSIGNED pass_id FK "审核通过后生成的通行证 pass.id"
        VARCHAR(16) audit_status "PENDING / APPROVED / RETURNED / REJECTED"
    }
    pass {
        BIGINT_UNSIGNED id PK "主键"
        VARCHAR(32) pass_no "通行证编号，全局唯一"
        BIGINT_UNSIGNED user_id FK "持有人 user.id"
        VARCHAR(32) type "COSER_FREE / OFFICIAL_PHOTOGRAPHER / STAFF / EXHIBITOR / PARTNER / GUEST / PRESS"
        BIGINT_UNSIGNED event_id FK "绑定活动 event.id"
        BIGINT_UNSIGNED pass_apply_id FK "来源申请 pass_apply.id"
        BIGINT_UNSIGNED realname_id FK "绑定实名 realname.id"
        DATETIME valid_end "有效期结束"
        VARCHAR(16) status "UNUSED / USED / EXPIRED / VOIDED"
    }
    transfer_record {
        BIGINT_UNSIGNED id PK "主键"
        VARCHAR(32) transfer_no "转让单号，全局唯一"
        BIGINT_UNSIGNED ticket_id FK "票券 ticket.id，本表仅承载票券转让"
        VARCHAR(32) ticket_no "票券码，冗余"
        BIGINT_UNSIGNED from_user_id FK "发起人 user.id"
        BIGINT_UNSIGNED to_user_id FK "接收人 user.id，领取后回填"
        VARCHAR(64) transfer_code "领取码 token，全局唯一"
        VARCHAR(16) status "PENDING / CLAIMED / CANCELLED / EXPIRED"
        DATETIME expire_time "领取截止时间"
    }

    %% --- 报名域 ---
    signup_item {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED event_id FK "所属活动 event.id"
        VARCHAR(128) name "项目名称"
        INT quota "名额上限，NULL 为不限"
        INT approved_count "已通过数量，冗余计数"
        DATETIME signup_end_time "报名截止时间"
        VARCHAR(16) status "DRAFT / NOT_STARTED / SIGNING / CLOSED / FINISHED"
    }
    signup_record {
        BIGINT_UNSIGNED id PK "主键"
        VARCHAR(32) signup_no "报名单号，全局唯一"
        BIGINT_UNSIGNED signup_item_id FK "报名项目 signup_item.id"
        BIGINT_UNSIGNED event_id FK "活动 event.id"
        BIGINT_UNSIGNED user_id FK "报名用户 user.id"
        BIGINT_UNSIGNED realname_id FK "实名 realname.id"
        BIGINT_UNSIGNED auditor_id FK "审核人 admin_user.id"
        VARCHAR(16) status "PENDING / APPROVED / RETURNED / REJECTED"
        TINYINT(1) checked_in "是否已签到"
        VARCHAR(16) notify_status "NOT_SENT / SENT / FAILED"
    }
    signup_material {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED signup_record_id FK "报名记录 signup_record.id"
        BIGINT_UNSIGNED user_id FK "上传用户 user.id，冗余"
        VARCHAR(32) material_type "ID_CARD / PHOTO / WORK_PROOF / PORTFOLIO / OTHER"
        VARCHAR(512) file_url "文件地址，下载走签名 URL"
        VARCHAR(32) file_type "IMAGE / PDF / DOC / OTHER"
    }

    %% --- 互动域 ---
    message {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED event_id FK "所属活动 event.id"
        BIGINT_UNSIGNED user_id FK "发布用户 user.id"
        BIGINT_UNSIGNED auditor_id FK "审核人 admin_user.id"
        VARCHAR(1000) content "留言内容"
        TINYINT(1) hit_sensitive "是否命中拦截词"
        VARCHAR(16) status "PENDING / VISIBLE / HIDDEN / DELETED"
        TINYINT(1) is_top "是否置顶"
    }
    message_report {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED message_id FK "被举报留言 message.id"
        BIGINT_UNSIGNED event_id FK "活动 event.id，冗余"
        BIGINT_UNSIGNED reporter_user_id FK "举报人 user.id"
        BIGINT_UNSIGNED handler_id FK "处理人 admin_user.id"
        VARCHAR(32) reason_type "TRADE / AD / ABUSE / PORN / FRAUD / OTHER"
        VARCHAR(16) status "PENDING / ACCEPTED / IGNORED"
    }

    %% --- 管理域 ---
    admin_user {
        BIGINT_UNSIGNED id PK "主键"
        VARCHAR(64) username "登录账号，全局唯一"
        VARCHAR(64) nickname "昵称"
        VARCHAR(16) status "ENABLED / DISABLED / LOCKED"
        TINYINT(1) is_super "是否超级管理员"
        DATETIME last_login_time "最近登录时间"
    }
    admin_role {
        BIGINT_UNSIGNED id PK "主键"
        VARCHAR(64) role_code "角色编码，全局唯一"
        VARCHAR(64) role_name "角色名称"
        VARCHAR(16) data_scope "ALL 全部数据"
        TINYINT(1) is_system "系统内置，不可删除"
        VARCHAR(16) status "ENABLED / DISABLED"
    }
    admin_menu {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED parent_id FK "父级菜单 admin_menu.id，0 为根"
        VARCHAR(64) menu_name "菜单名称"
        VARCHAR(16) menu_type "DIR / MENU / BUTTON"
        VARCHAR(128) perm_code "权限标识 adm 模块 动作，全局唯一"
        VARCHAR(16) status "ENABLED / DISABLED"
    }
    admin_role_menu {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED role_id FK "角色 admin_role.id"
        BIGINT_UNSIGNED menu_id FK "菜单或权限点 admin_menu.id"
    }
    admin_user_role {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED admin_user_id FK "管理员 admin_user.id"
        BIGINT_UNSIGNED role_id FK "角色 admin_role.id"
    }
    admin_operation_log {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED admin_user_id FK "操作人 admin_user.id"
        VARCHAR(64) module "模块"
        VARCHAR(64) action "动作"
        VARCHAR(64) target_type "操作对象类型"
        VARCHAR(64) target_id "操作对象主键"
        VARCHAR(16) result "SUCCESS / FAIL"
        DATETIME operate_time "操作时间，用于归档分区"
    }
    admin_login_log {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED admin_user_id FK "管理员 admin_user.id"
        VARCHAR(64) username "尝试登录的账号"
        VARCHAR(16) login_type "LOGIN / LOGOUT"
        VARCHAR(16) result "SUCCESS / FAIL"
        DATETIME login_time "登录时间"
    }
    stock_adjust_log {
        BIGINT_UNSIGNED id PK "主键"
        BIGINT_UNSIGNED ticket_type_id FK "票种 ticket_type.id"
        BIGINT_UNSIGNED event_id FK "活动 event.id"
        BIGINT_UNSIGNED related_order_id FK "关联订单 order.id"
        BIGINT_UNSIGNED operator_id FK "操作人 admin_user.id"
        VARCHAR(16) adjust_type "INCREASE / DECREASE / SET / LOCK / UNLOCK / SELL / ROLLBACK"
        VARCHAR(16) source "MANUAL / ORDER / PAY / CANCEL / REFUND / SYSTEM"
        INT change_value "变化量，正增负减"
        DATETIME operate_time "操作时间"
    }
```

**关系要点**

0. 图中每个实体只标注 **主键（`PK`）+ 外键（`FK`）+ 3~6 个最关键的业务字段**（状态、时间、金额、核心标识），**完整字段定义见第 5 章**；`cms_config` 为独立配置实体，与其他实体无外键关系，故仅以字段块呈现。
1. `ticket_type.session_id` **可为空**：空 = 通用票（跨场次通用），非空 = 绑定具体场次（按天购票）。
2. `ticket` 同时冗余 `ticket_type_name` / `session_name` / `entry_limit`，作为**下单快照**，避免票种改名或规则调整后影响已出票券。
3. `pass` 与 `ticket` **无继承关系**，是完全并列的两类凭证；`pass` 由 `pass_apply` 审核通过后生成。
4. `admin_*` 表与 `user` 表**物理分离**，无外键关联，令牌互不通用（`ARCHITECTURE.md` 第 4 章）。

---

## 4. 表清单总览

> 「唯一写入方」严格对齐 `ARCHITECTURE.md` 第 5.1 节；「双方可读方」标注除写入方外可读取数据的应用。
> 量级按**单场 5 万人规模漫展**估算（详见第 9 章）。

| 序号 | 表名 | 中文名 | 所属域 | 唯一写入方 | 双方可读方 | 预计量级 |
|---|---|---|---|---|---|---|
| 1 | `user` | 微信用户 | 用户域 | **C 端** | 管理端（脱敏） | 5 万～8 万 |
| 2 | `realname` | 实名信息 | 用户域 | **C 端** | 管理端（脱敏 / 二次授权才可看明文） | 5 万～8 万 |
| 3 | `event` | 漫展活动 | 活动域 | **管理端** | C 端可读 | 百级（含历史） |
| 4 | `event_session` | 活动场次 / 日期 | 活动域 | **管理端** | C 端可读 | 千级 |
| 5 | `ticket_type` | 票种 | 活动域 | **管理端**（库存字段走 `StockService`，见约束） | C 端可读 | 千级 |
| 6 | `banner` | 首页推广位 | 活动域 | **管理端** | C 端可读 | 百级 |
| 7 | `cms_config` | 协议 / 客服 / 页面配置 | 活动域 | **管理端** | C 端可读 | 百级 |
| 8 | `dict_type` | 字典类型 | 活动域 | **管理端** | C 端可读（只读缓存） | 数十 |
| 9 | `dict_data` | 字典项 | 活动域 | **管理端** | C 端可读（只读缓存） | 数百 |
| 10 | `cart` | 购物车 | 交易域 | **C 端** | 管理端可读 | 1 万～3 万 |
| 11 | `cart_item` | 购物车明细 | 交易域 | **C 端** | 管理端可读 | 2 万～6 万 |
| 12 | `order` | 订单主表 | 交易域 | **双方见约束**（C 端创建/支付/取消；管理端关闭/退款流转） | 双方均可读 | 3 万～5 万 |
| 13 | `order_item` | 订单明细 | 交易域 | **C 端**（出票后回写 `ticket_count` 由双方各自场景写入） | 双方均可读 | 6 万～10 万 |
| 14 | `payment_record` | 支付流水 | 交易域 | **C 端** | 管理端可读 | 3 万～5 万 |
| 15 | `refund_apply` | 退款申请与审批 | 交易域 | **双方见约束**（C 端仅新增申请；管理端负责全部状态流转） | 双方均可读 | 千级 |
| 16 | `ticket` | 电子票券 | 票务域 | **双方见约束**（C 端出票/转让；管理端补发/作废/核销） | 双方均可读 | 5 万～6 万 |
| 17 | `verify_record` | 核销记录 | 票务域 | **管理端** | 双方均可读 | 5 万～8 万 |
| 18 | `pass` | 通行证（身份类凭证） | 票务域 | **双方见约束**（C 端申请通过后生成；管理端核销/吊销） | 双方均可读 | 千级 |
| 19 | `pass_apply` | 通行证申请与资质审核 | 票务域 | **C 端**（提交）；**管理端**（审核结论） | 双方均可读 | 千级 |
| 20 | `transfer_record` | 官方转让记录 | 票务域 | **C 端** | 管理端可读 | 百级～千级 |
| 21 | `signup_item` | 报名项目 | 报名域 | **管理端** | C 端可读 | 百级 |
| 22 | `signup_record` | 报名记录 | 报名域 | **双方见约束**（C 端提交/重提；管理端审核/签到） | 双方均可读 | 1 万～3 万 |
| 23 | `signup_material` | 报名资质材料 | 报名域 | **C 端** | 管理端可读（签名 URL） | 2 万～6 万 |
| 24 | `message` | 留言 | 互动域 | **双方见约束**（C 端发布；管理端审核/回复/置顶） | 双方均可读 | 1 万～5 万 |
| 25 | `message_report` | 留言举报 | 互动域 | **C 端**（提交）；**管理端**（处置） | 双方均可读 | 百级～千级 |
| 26 | `admin_user` | 管理员账号 | 管理域 | **管理端** | C 端**禁止访问** | 数十 |
| 27 | `admin_role` | 角色 | 管理域 | **管理端** | C 端**禁止访问** | 十级 |
| 28 | `admin_menu` | 菜单 / 权限点 | 管理域 | **管理端** | C 端**禁止访问** | 百级 |
| 29 | `admin_role_menu` | 角色-菜单关联 | 管理域 | **管理端** | C 端**禁止访问** | 数百 |
| 30 | `admin_user_role` | 管理员-角色关联 | 管理域 | **管理端** | C 端**禁止访问** | 数十 |
| 31 | `admin_operation_log` | 管理端操作日志 | 管理域 | **管理端** | C 端**禁止访问** | 10 万～50 万/年 |
| 32 | `admin_login_log` | 管理员登录日志 | 管理域 | **管理端** | C 端**禁止访问** | 万级/年 |
| 33 | `stock_adjust_log` | 库存调整流水 | 管理域 | **管理端** | C 端**禁止访问** | 千级～万级 |
| 34 | `export_task` | 通用报表导出任务 | 管理域 | **管理端** | C 端**禁止访问** | 千级 |
| 35 | `coupon` | 优惠券模板（营销资产） | 管理域 | **管理端** | C 端可读（持券人查自己的券） | 百级 |
| 36 | `coupon_grant` | 优惠券发放记录（每行 = 一张券） | 管理域 | **双方见约束**（管理端定向/批量发放；C 端兑换码兑换时写入） | 双方均可读 | 万级～十万级 |
| 37 | `redeem_code` | 兑换码（批次与码同表） | 管理域 | **管理端** | C 端可读（凭码兑换） | 千级～万级 |
| 38 | `notice` | 公告 | 管理域 | **管理端** | C 端可读 | 百级 |
| 39 | `sensitive_word` | 留言敏感词库 | 管理域 | **管理端** | C 端**禁止访问**（仅应用层读取做拦截） | 数百～千级 |
| 40 | `signup_checkin` | 报名签到流水 | 管理域 | **管理端** | C 端可读（自助签到结果回显） | 万级 |
| 41 | `volunteer_profile` | 志愿者档案（**V2 新增**，全局实体一人一档） | 志愿者域 | **双方见约束**（管理端审核建档 / 记违规 / 拉黑；出勤流水驱动计数更新） | 双方均可读 | 千级 |
| 42 | `volunteer_attendance` | 志愿者有效出勤流水（**V2 新增**，仅追加） | 志愿者域 | **双方见约束**（C 端自助签到 / 管理端补签时写入） | 双方均可读 | 万级 |
| 43 | `file_object` | 文件对象台账（**V3 新增**，登记每次落盘的 objectKey / 指纹 / 归属） | 共享域 | **双方写入**（C 端与管理端各有上传入口）；**读取仅管理端**（GC 决策与跨表引用扫描需读 `admin_user`，物理上只放得下管理端） | 读写均受限，见 §5.5.4 | 万级～十万级 |

> **2026-10-01 补登记（33 → 40 张）**：第 34~40 张为 **Flyway V10 / V11 迁移增补表**，`schema.sql` 已合并（第七·补节，`:1144`-`:1367`），实际 MariaDB 库亦已建（`information_schema` 实测 40 张，与 `schema.sql` **逐表列名零差异**，见 `IMPLEMENTATION-GAP-AUDIT.md` §5.5）。字段级定义见 **§5.7.9 ~ §5.7.15**。
>
> **2026-10-13 补登记（40 → 42 张，V2）**：第 41~42 张为 **V1__baseline.sql 志愿者档案系统**新增表（BR-VOL-001~007，2026-10-12 用户裁决），字段级定义见 **§5.7.16 ~ §5.7.17**。注意：两表物理上随管理域迁移建表，但 **C 端亦有写入**（自助签到写出勤流水；计数由两端签到钩子驱动），属「双方见约束」，与 §5.7 管理域「C 端禁止访问」的默认口径不同——两表无 `admin_` 前缀、属共享业务域，不削弱 C 端禁访纪律。
>
> **2026-10-15 补注（第 43 张，V3）**：`file_object`（文件对象台账）为 2026-10-12 的 V3 迁移新增，行已随 V3 落地时登记在上表第 43 行；本次仅补此注记说明来源，字段级定义见 **§5.5.4**。2026-10-15 起 V2~V8 已全部并入 `V1__baseline.sql`（单一基线 43 张表），后续加表只走新迁移 `V2` 起步。
>
> **域归属口径**：7 张表按「**唯一写入方**」归入**管理域**（与 `schema.sql` 第七·补节的物理分组一致），不新开「营销域 / CMS 域」，以免打乱 §5.1~§5.7 的既有域编号与下游交叉引用。其中 `coupon_grant` 为「双方见约束」（管理端定向 / 批量发放，C 端兑换码兑换时写入），语义上属营销资产但物理上仍是管理端运营资产。
>
> **⚠ 与上游文档的一处待回填**：`ARCHITECTURE.md:229` 的写方对照表仍写「`coupon`、`redeem_code` —— **P1 延后，本期不建表**」，与 V11 已建表的事实不符。**以 `V1__baseline.sql` 与实际库为准（表已建、字段已冻结）**；`ARCHITECTURE.md` 该行的回填留待下一批文档收口，不在本批范围内（`ARCHITECTURE.md` 非本次 8 项冲突清单文件）。**对 T02/T03 无影响**：C 端 P0 的 43 条接口不读写这 7 张表中的任何一张（C 端仅 P1 的 `API-C-106`/`107` 涉及 `coupon_grant` / `redeem_code`，不在本期交付口径）。

---

## 5. 逐表字段级定义

> 通用约定：**除标注外，所有表均含第 2 章规定的审计字段**（`created_at` / `updated_at` / `created_by` / `updated_by` / `version` / `deleted`），下文各表中的审计字段统一在表尾以「【审计字段】」一行说明，不再逐行展开。
> 「允许空」列：`否` = `NOT NULL`；`是` = `NULL` 允许。
> 枚举字段在说明中标注取值集合，并指向第 6 章。

### 5.1 用户域

#### 5.1.1 `user`（微信用户）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键，雪花 ID |
| `user_no` | VARCHAR(20) | 否 | — | 用户展示 ID（PRD 样式 `27435518445`），全局唯一 |
| `openid` | VARCHAR(64) | 否 | — | 微信小程序 openid，唯一 |
| `unionid` | VARCHAR(64) | 是 | NULL | 微信开放平台 unionid |
| `nickname` | VARCHAR(64) | 是 | NULL | 昵称，支持 emoji |
| `avatar_url` | VARCHAR(512) | 是 | NULL | 头像地址 |
| `phone_cipher` | VARCHAR(512) | 是 | NULL | 手机号**密文**（AES-GCM） |
| `phone_hash` | CHAR(64) | 是 | NULL | 手机号 **HMAC-SHA256**（密钥独立于证件号），用于检索与去重 |
| `phone_mask` | VARCHAR(20) | 是 | NULL | 手机号脱敏展示（`138****8888`） |
| `status` | VARCHAR(16) | 否 | `NORMAL` | 用户状态，见枚举 `user.status` |
| `ban_reason` | VARCHAR(255) | 是 | NULL | 封禁原因（ADM-J04） |
| `ban_until` | DATETIME | 是 | NULL | 封禁到期时间，NULL = 永久 |
| `realname_verified` | TINYINT(1) | 否 | 0 | 是否已完成实名（冗余，加速购票前置校验） |
| `last_login_at` | DATETIME | 是 | NULL | 最近登录时间 |
| `register_source` | VARCHAR(16) | 否 | `MINIAPP` | 注册来源，固定 `MINIAPP`（预留，暂不外扩） |
| 【审计字段】 | — | — | — | `created_at` / `updated_at` / `created_by`（=自身 id）/ `updated_by` / `version` / `deleted` |

---

#### 5.1.2 `realname`（实名信息）

> **证件号三字段方案**（核心安全设计）：`id_card_cipher`（AES/国密密文，唯一可还原来源）+ `id_card_hash`（**HMAC-SHA256**，用于全局唯一约束与限购累计，不可逆）+ `id_card_mask`（脱敏展示，列表页直读）。**禁止明文落库**。参见第 8.4 节。该口径与 `BUSINESS-RULES.md` 一致。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `user_id` | BIGINT UNSIGNED | 否 | — | 所属用户 `user.id` |
| `real_name_cipher` | VARCHAR(512) | 否 | — | 姓名**密文**（AES-GCM，与证件号同密钥域） |
| `real_name_mask` | VARCHAR(64) | 否 | — | 姓名脱敏（`张*` / `*三`） |
| `id_type` | VARCHAR(32) | 否 | `ID_CARD` | 证件类型，见枚举 `realname.id_type` |
| `id_card_cipher` | VARCHAR(512) | 否 | — | 证件号**密文**（AES-GCM） |
| `id_card_hash` | CHAR(64) | 否 | — | 证件号 **HMAC-SHA256**（独立密钥），用于全局唯一约束、限购累计、去重检索 |
| `id_card_mask` | VARCHAR(32) | 否 | — | 证件号脱敏（`110***********1234`） |
| `verify_status` | VARCHAR(16) | 否 | `UNVERIFIED` | 校验状态，见枚举 `realname.verify_status` |
| `verify_channel` | VARCHAR(32) | 是 | NULL | 校验渠道（人工 / 三方实名核验，**待确认具体服务**） |
| `verify_time` | DATETIME | 是 | NULL | 校验通过时间 |
| `is_default` | TINYINT(1) | 否 | 0 | 是否该用户默认实名（**下单时选择持票人实名**，`is_default` 为首选） |
| `last_used_at` | DATETIME | 是 | NULL | 最近一次用于购票/核销的时间 |
| 【审计字段】 | — | — | — | 同通用约定，`created_by` / `updated_by` = `user_id` |

**约束**：`uk_realname_user_id_card`（`user_id`, `id_card_hash`, `deleted`）→ 同一用户下同一证件不可重复添加。
**待确认**：同一证件号是否允许被多个账号绑定（黄牛风险 vs. 家庭成员代买），建议限制为**同一证件最多绑定 3 个账号**并在下单时限购按证件累计。

---

### 5.2 活动域

#### 5.2.1 `event`（漫展活动）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `title` | VARCHAR(128) | 否 | — | 活动标题 |
| `subtitle` | VARCHAR(255) | 是 | NULL | 副标题 / 一句话卖点 |
| `cover_url` | VARCHAR(512) | 否 | — | 封面图 |
| `event_type` | VARCHAR(16) | 否 | `TICKET` | 活动类型，见枚举 `event.event_type`（区分购票态 / 报名态） |
| `start_time` | DATETIME | 否 | — | 活动开始时间 |
| `end_time` | DATETIME | 否 | — | 活动结束时间 |
| `city` | VARCHAR(64) | 是 | NULL | 城市 |
| `venue` | VARCHAR(255) | 是 | NULL | 场馆名称 |
| `address` | VARCHAR(512) | 是 | NULL | 详细地址 |
| `longitude` | DECIMAL(10,7) | 是 | NULL | 经度，用于活动详情页**地图导航**（用户裁决保留） |
| `latitude` | DECIMAL(10,7) | 是 | NULL | 纬度，用于活动详情页**地图导航**（用户裁决保留） |
| `area` | VARCHAR(64) | 是 | NULL | 展馆面积（详情页展示，如 `20000㎡`） |
| `detail_rich` | MEDIUMTEXT | 是 | NULL | 活动详情富文本 HTML |
| `rule_tips` | TEXT | 是 | NULL | 规则提示条文案（购物车规则、按天购票提示） |
| `announcement` | TEXT | 是 | NULL | 活动级公告（高频变更，与 `cms_config` 公告区分） |
| `status` | VARCHAR(24) | 否 | `DRAFT` | 活动状态，见枚举 `event.status` |
| `publish_time` | DATETIME | 是 | NULL | 上架时间 |
| `off_shelf_time` | DATETIME | 是 | NULL | 下架时间 |
| `sort` | INT | 否 | 0 | 列表排序（值大者靠前，可配置） |
| `view_count` | INT | 否 | 0 | 浏览量（异步累加，不参与事务） |
| `remark` | VARCHAR(255) | 是 | NULL | 管理端内部备注 |
| 【审计字段】 | — | — | — | 同通用约定，`created_by` / `updated_by` = `admin_user.id` |

---

#### 5.2.2 `event_session`（活动场次 / 日期）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `event_id` | BIGINT UNSIGNED | 否 | — | 所属活动 `event.id` |
| `session_name` | VARCHAR(64) | 否 | — | 场次名称（如 `8月15日` / `8月15日 上午场`） |
| `session_date` | DATE | 否 | — | 场次日期（**按天购票**核心字段） |
| `start_time` | DATETIME | 是 | NULL | 场次开始时间 |
| `end_time` | DATETIME | 是 | NULL | 场次结束时间 |
| `capacity` | INT | 是 | NULL | 容量上限（用于上座率报表，未配置时报表显示「待配置」） |
| `checkin_rule` | VARCHAR(32) | 否 | `DATE_MATCH` | 检票规则，见枚举 `event_session.checkin_rule` |
| `checkin_start_time` | DATETIME | 是 | NULL | 允许开始检票时间（`TIME_WINDOW` 规则生效） |
| `checkin_end_time` | DATETIME | 是 | NULL | 检票截止时间 |
| `entry_limit_default` | INT | 否 | 1 | 本场次默认入场次数上限（票种未单独配置时取此值） |
| `status` | VARCHAR(16) | 否 | `ENABLED` | 场次状态，见枚举 `event_session.status` |
| `sort` | INT | 否 | 0 | 排序 |
| 【审计字段】 | — | — | — | 同通用约定，写入方为管理端 |

**约束**：`uk_event_session_date`（`event_id`, `session_date`, `session_name`, `deleted`）→ 同一活动下同一日期+名称的场次不可重复。

---

#### 5.2.3 `ticket_type`（票种）

> **本表是库存唯一载体**：库存字段（`total_stock` / `sold_stock` / `locked_stock` / `available_stock`）**只能由 `manzhan-domain` 的 `StockService` 修改**，禁止任何直接 `UPDATE`（`ARCHITECTURE.md` 5.2 / `PRD.md（管理端篇）` ADM-D03）。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `event_id` | BIGINT UNSIGNED | 否 | — | 所属活动 |
| `session_id` | BIGINT UNSIGNED | 是 | NULL | 绑定场次；**NULL = 通用票（跨场次）**，非空 = 按天购票 |
| `session_bind_type` | VARCHAR(16) | 否 | `SINGLE_SESSION` | 场次绑定类型，见枚举 `ticket_type.session_bind_type`（`SINGLE_SESSION` 单场次／`EVENT_WIDE` 全场通用），与 `session_id` 空值语义一致。**列默认值 = `SINGLE_SESSION`**（2026-09-29 裁决）：符合漫展「按天购票」主流形态，VIP 双日票由运营显式选 `EVENT_WIDE` |
| `name` | VARCHAR(64) | 否 | — | 票种名称（活动内唯一） |
| `ticket_category` | VARCHAR(32) | 否 | `NORMAL` | 票种类别，见枚举 `ticket_type.category`（`NORMAL` 普通 / `VIP` 贵宾）。<br>**仅二值（2026-09-29 裁决，原四值收为二值）**：本字段只承载**可售门票**的**限购分组**语义（配合 `uk_ticket_identity`，允许「同一证件 + 同一场次的不同票种类别各持一张」，如 `NORMAL` 与 `VIP` 并存）。媒体 / 嘉宾 / 工作人员等**持证人**走 `pass` 通道入场、系统不为其生成票券，因此**不需要也不应有** `PRESS` / `GUEST` |
| `price` | BIGINT | 否 | 0 | 单价（**分**） |
| `original_price` | BIGINT | 是 | NULL | 划线原价（**分**），NULL 表示不展示划线价 |
| `price_desc` | VARCHAR(255) | 是 | NULL | 价格说明（如 `含周边礼包`） |
| `total_stock` | INT | 否 | 0 | **总库存**（该票种可售上限） |
| `sold_stock` | INT | 否 | 0 | **已售库存**（支付成功后累加） |
| `locked_stock` | INT | 否 | 0 | **锁定库存**（下单未支付期间占用） |
| `available_stock` | INT | 否 | 0 | **可售库存** = `total_stock - sold_stock - locked_stock`；由 `StockService` 与 Redis 预扣协同维护，**不得为负** |
| `entry_limit` | INT | 否 | 1 | **入场次数上限**：普通票 = 1，VIP 票 = N（产品决策 D5） |
| `sale_start_time` | DATETIME | 是 | NULL | 开售时间，NULL = 立即开售 |
| `sale_end_time` | DATETIME | 是 | NULL | 停售时间，NULL = 不限 |
| `limit_per_order` | INT | 否 | 6 | **每单上限**（单笔订单最多购买数量，**默认 6**；支持一次为多位持证人购票，单张仍受 `limit_per_idcard` 约束） |
| `limit_per_idcard` | INT | 否 | 1 | **每身份证累计上限**（按 `realname.id_card_hash` 累计） |
| `limit_per_user` | INT | 是 | NULL | 每账号累计上限（可空；为空则不限账号维度，仅按身份证） |
| `limit_scope` | VARCHAR(32) | 否 | `PER_TICKET_TYPE` | **限购累计口径**，见枚举 `ticket_type.limit_scope`（`PER_EVENT` 按活动 / `PER_SESSION` 按场次 / `PER_TICKET_TYPE` 按票种） |
| `refund_rollback_stock` | TINYINT(1) | 否 | 0 | 该票种退款成功后**是否回滚库存**（对应 `refund_apply.stock_rollback` 判定规则）。**列默认值 = 0（不回滚）**（2026-09-29 裁决，展会类口径）；驻场类票种由运营逐票种开启。<br>**注意**：库存回滚与「退款后释放限购额度」是**两个独立机制** —— 限购额度由票券转 `VOIDED`（`dedup_key` 置 `NULL`）自动释放，与本开关无关 |
| `description` | TEXT | 是 | NULL | 票种详情说明 |
| `purchase_notice` | TEXT | 是 | NULL | 购票须知 |
| `sort` | INT | 否 | 0 | C 端票种标签展示顺序 |
| `status` | VARCHAR(16) | 否 | `DRAFT` | 票种状态，见枚举 `ticket_type.status` |
| `version` | BIGINT | 否 | 0 | **乐观锁版本号**（`@Version`，库存并发控制核心） |
| 【审计字段】 | — | — | — | 同通用约定，写入方为管理端（库存字段由 `StockService` 统一写） |

**约束**：
- `uk_ticket_type_name`（`event_id`, `session_id`, `name`, `deleted`）→ 活动+场次内票种名唯一。
- `CHECK (total_stock >= 0 AND sold_stock >= 0 AND locked_stock >= 0 AND available_stock >= 0 AND price >= 0)`（应用层强校验，MySQL 8 支持 CHECK 但建议应用层兜底）。

---

#### 5.2.4 `banner`（首页推广位）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `title` | VARCHAR(128) | 否 | — | 标题（后台标识 + 无障碍文案） |
| `image_url` | VARCHAR(512) | 否 | — | 图片地址 |
| `position` | VARCHAR(32) | 否 | `HOME_TOP` | 展示位置，见枚举 `banner.position`（**2026-10-20 起仅 `HOME_TOP` 首页轮播位**，V6 收敛；`EVENT_DETAIL` 已由 `event_image` 详情图集接管、`SIGNUP_TOP` 历史无消费方） |
| `jump_type` | VARCHAR(16) | 否 | `NONE` | 跳转类型，见枚举 `banner.jump_type`（`EVENT` 活动 / `URL` 外链 / `PAGE` 小程序页 / `NONE`） |
| `jump_value` | VARCHAR(512) | 是 | NULL | 跳转目标（活动 ID / 外链 URL / 页面路径） |
| `event_id` | BIGINT UNSIGNED | 是 | NULL | 关联活动（`jump_type = EVENT` 时冗余，便于统计） |
| `start_time` | DATETIME | 是 | NULL | 生效开始时间 |
| `end_time` | DATETIME | 是 | NULL | 生效结束时间 |
| `sort` | INT | 否 | 0 | 轮播顺序 |
| `status` | VARCHAR(16) | 否 | `OFFLINE` | 状态，见枚举 `banner.status`（`ONLINE` / `OFFLINE`） |
| 【审计字段】 | — | — | — | 同通用约定 |

---

#### 5.2.5 `cms_config`（协议文案 / 客服配置 / 页面配置）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `config_key` | VARCHAR(64) | 否 | — | 配置键，全局唯一（如 `agreement.user`、`agreement.privacy`、`service.customer`） |
| `config_name` | VARCHAR(128) | 否 | — | 配置中文名 |
| `config_group` | VARCHAR(32) | 否 | — | 配置分组，见枚举 `cms_config.group`（`AGREEMENT` / `CUSTOMER_SERVICE` / `PAGE` / `ANNOUNCEMENT` / `PAY`） |
| `content` | MEDIUMTEXT | 是 | NULL | 配置内容（富文本 / 纯文本 / JSON） |
| `content_type` | VARCHAR(16) | 否 | `TEXT` | 内容类型，见枚举 `cms_config.content_type`（`TEXT` / `RICH_TEXT` / `JSON`） |
| `version_no` | VARCHAR(32) | 是 | NULL | 版本号（协议类配置必填，ADM-L04） |
| `effective_time` | DATETIME | 是 | NULL | 生效时间（协议版本管理） |
| `status` | VARCHAR(16) | 否 | `ENABLED` | 状态，见枚举 `cms_config.status` |
| `remark` | VARCHAR(255) | 是 | NULL | 备注 |
| 【审计字段】 | — | — | — | 同通用约定 |

---

#### 5.2.6 `dict_type`（字典类型）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `dict_code` | VARCHAR(64) | 否 | — | 字典编码，全局唯一（如 `order_status`） |
| `dict_name` | VARCHAR(64) | 否 | — | 字典名称（如 `订单状态`） |
| `is_system` | TINYINT(1) | 否 | 0 | 是否系统内置（内置字典**禁止删除**，ADM-A07） |
| `status` | VARCHAR(16) | 否 | `ENABLED` | 状态，见枚举 `common.enable_status` |
| `remark` | VARCHAR(255) | 是 | NULL | 备注 |
| 【审计字段】 | — | — | — | 同通用约定 |

---

#### 5.2.7 `dict_data`（字典项）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `dict_code` | VARCHAR(64) | 否 | — | 所属字典编码（**冗余**，避免查字典项时回表 `dict_type`） |
| `dict_type_id` | BIGINT UNSIGNED | 否 | — | 所属字典类型 `dict_type.id` |
| `label` | VARCHAR(64) | 否 | — | 展示名（中文） |
| `value` | VARCHAR(64) | 否 | — | 存储值（与业务表 VARCHAR 枚举名一致） |
| `sort` | INT | 否 | 0 | 排序 |
| `css_class` | VARCHAR(32) | 是 | NULL | 前端标签样式（如 `success` / `danger`，对应 Arco Tag 类型） |
| `is_system` | TINYINT(1) | 否 | 0 | 是否系统内置 |
| `status` | VARCHAR(16) | 否 | `ENABLED` | 状态，见枚举 `common.enable_status` |
| `remark` | VARCHAR(255) | 是 | NULL | 备注 |
| 【审计字段】 | — | — | — | 同通用约定 |

**约束**：`uk_dict_data_code_value`（`dict_code`, `value`）→ 同一字典下取值唯一。

---

### 5.3 交易域

#### 5.3.1 `cart`（购物车头）

> 设计为**一用户一活动一个购物车**（对应 C 端「活动详情页加购」场景）。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `user_id` | BIGINT UNSIGNED | 否 | — | 用户 |
| `event_id` | BIGINT UNSIGNED | 否 | — | 所属活动 |
| `item_count` | INT | 否 | 0 | 明细行数 |
| `total_quantity` | INT | 否 | 0 | 票券总数量（含未选中） |
| `selected_quantity` | INT | 否 | 0 | 已选中数量（结算用） |
| 【审计字段】 | — | — | — | 同通用约定，写入方为 C 端 |

**约束**：`uk_cart_user_event`（`user_id`, `event_id`）→ 一用户一活动仅一个购物车。

---

#### 5.3.2 `cart_item`（购物车明细）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `cart_id` | BIGINT UNSIGNED | 否 | — | 购物车 `cart.id` |
| `user_id` | BIGINT UNSIGNED | 否 | — | 用户（冗余，便于越权校验免回表） |
| `event_id` | BIGINT UNSIGNED | 否 | — | 活动 |
| `session_id` | BIGINT UNSIGNED | 是 | NULL | 场次（通用票为空） |
| `ticket_type_id` | BIGINT UNSIGNED | 否 | — | 票种 |
| `quantity` | INT | 否 | 1 | 数量 |
| `selected` | TINYINT(1) | 否 | 1 | 是否勾选结算 |
| `price_snapshot` | BIGINT | 否 | 0 | 加入购物车时的单价快照（**分**） |
| `status` | VARCHAR(16) | 否 | `VALID` | 明细状态，见枚举 `cart_item.status`（`VALID` 有效 / `INVALID` 已失效：票种停售/售罄/场次停用） |
| `invalid_reason` | VARCHAR(255) | 是 | NULL | 失效原因（C 端置灰展示） |
| 【审计字段】 | — | — | — | 同通用约定 |

**约束**：`uk_cart_item`（`cart_id`, `ticket_type_id`, `session_id`, `deleted`）→ 同一票种+场次在一车内只一行，重复加购走数量累加。

---

#### 5.3.3 `order`（订单主表）

> **状态机收敛在 `OrderStateMachine`**；C 端负责 `PENDING_PAY → PAID → CLOSED`，管理端负责 `→ REFUND_APPLYING → REFUNDED` 与 `COMPLETED`（`ARCHITECTURE.md` 5.2）。
> **实名归属**：实名绑定在**票级**（`ticket.realname_id`），订单不绑实名。下单时由所选票券的持票人实名完成校验。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `order_no` | VARCHAR(32) | 否 | — | 订单号（展示 + 微信商户订单号），全局唯一 |
| `user_id` | BIGINT UNSIGNED | 否 | — | 下单用户 |
| `event_id` | BIGINT UNSIGNED | 否 | — | 活动（订单仅属单活动，多活动需拆单） |
| `total_amount` | BIGINT | 否 | 0 | 订单总额（**分**） |
| `discount_amount` | BIGINT | 否 | 0 | 优惠金额（**分**），本期营销券未定，默认 0 |
| `pay_amount` | BIGINT | 否 | 0 | 应付金额 = `total_amount - discount_amount`（**分**） |
| `paid_amount` | BIGINT | 否 | 0 | 实付金额（**分**） |
| `refunded_amount` | BIGINT | 否 | 0 | **累计已退金额**（**分**），累加，支撑部分退款 |
| `item_count` | INT | 否 | 0 | 票券总数量 |
| `ticket_count` | INT | 否 | 0 | 已出票数量 |
| `status` | VARCHAR(24) | 否 | `PENDING_PAY` | 订单状态，见枚举 `order.status` |
| `pay_type` | VARCHAR(16) | 是 | NULL | 支付方式，见枚举 `order.pay_type`（本期仅 `WXPAY`） |
| `pay_time` | DATETIME | 是 | NULL | 支付成功时间 |
| `expire_time` | DATETIME | 否 | — | 支付截止时间（下单时间 + 配置的超时分钟数，默认 15 分钟） |
| `close_time` | DATETIME | 是 | NULL | 关闭时间 |
| `close_reason` | VARCHAR(255) | 是 | NULL | 关闭原因（超时未付 / 运营关单） |
| `finish_time` | DATETIME | 是 | NULL | 完成时间（全部票券核销或活动结束） |
| `contact_name` | VARCHAR(64) | 是 | NULL | 联系人（非实名，可空） |
| `contact_phone_mask` | VARCHAR(20) | 是 | NULL | 联系人手机（脱敏存储） |
| `user_remark` | VARCHAR(255) | 是 | NULL | 用户备注 |
| `admin_remark` | VARCHAR(500) | 是 | NULL | 客服内部备注（ADM-E07，用户不可见） |
| `source` | VARCHAR(16) | 否 | `MINIAPP` | 订单来源，见枚举 `order.source` |
| `version` | BIGINT | 否 | 0 | 乐观锁（状态机并发控制） |
| 【审计字段】 | — | — | — | 同通用约定，写入方双方见约束 |

**报表预留**：为「销售日报 / 场次报表」聚合效率，`created_at`（下单日）、`pay_time`（支付日）、`status`、`event_id` 均需索引（见第 7 章）。

---

#### 5.3.4 `order_item`（订单明细）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `order_id` | BIGINT UNSIGNED | 否 | — | 订单 `order.id` |
| `order_no` | VARCHAR(32) | 否 | — | 订单号（冗余，便于按订单号直查明细） |
| `user_id` | BIGINT UNSIGNED | 否 | — | 用户（冗余） |
| `event_id` | BIGINT UNSIGNED | 否 | — | 活动 |
| `session_id` | BIGINT UNSIGNED | 是 | NULL | 场次 |
| `ticket_type_id` | BIGINT UNSIGNED | 否 | — | 票种 |
| `ticket_type_name` | VARCHAR(64) | 否 | — | 票种名**快照** |
| `session_name` | VARCHAR(64) | 是 | NULL | 场次名**快照** |
| `ticket_category` | VARCHAR(32) | 否 | `NORMAL` | 票种类别**快照** |
| `unit_price` | BIGINT | 否 | 0 | 单价**快照**（**分**） |
| `quantity` | INT | 否 | 1 | 数量 |
| `total_amount` | BIGINT | 否 | 0 | 小计（**分**） |
| `ticket_count` | INT | 否 | 0 | 已出票数 |
| `refund_quantity` | INT | 否 | 0 | 已退款数量 |
| `entry_limit_snapshot` | INT | 否 | 1 | 入场次数上限**快照**（出票时写入 `ticket.entry_limit`） |
| 【审计字段】 | — | — | — | 同通用约定 |

---

#### 5.3.5 `payment_record`（支付流水）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `order_id` | BIGINT UNSIGNED | 否 | — | 订单 |
| `order_no` | VARCHAR(32) | 否 | — | 订单号 |
| `user_id` | BIGINT UNSIGNED | 否 | — | 用户 |
| `out_trade_no` | VARCHAR(32) | 否 | — | 商户订单号（对外唯一，一般 = `order_no`） |
| `transaction_id` | VARCHAR(64) | 是 | NULL | **微信支付交易号**（回调幂等去重键，全局唯一） |
| `amount` | BIGINT | 否 | 0 | 支付金额（**分**） |
| `pay_type` | VARCHAR(16) | 否 | `WXPAY` | 支付方式 |
| `status` | VARCHAR(16) | 否 | `PENDING` | 流水状态，见枚举 `payment_record.status`（`PENDING` / `SUCCESS` / `FAIL` / `CLOSED` / `PARTIAL_REFUND` / `REFUNDED`） |
| `trade_state` | VARCHAR(32) | 是 | NULL | 微信原始交易状态（`SUCCESS` / `NOTPAY` / `CLOSED` / `REFUND` …） |
| `openid` | VARCHAR(64) | 是 | NULL | 支付用户 openid |
| `bank_type` | VARCHAR(32) | 是 | NULL | 付款银行类型 |
| `notify_id` | VARCHAR(64) | 是 | NULL | 微信回调通知 ID |
| `callback_content` | TEXT | 是 | NULL | 回调**原文**（JSON 密文，排障用） |
| `callback_time` | DATETIME | 是 | NULL | 收到回调时间 |
| `version` | BIGINT | 否 | 0 | 乐观锁 |
| 【审计字段】 | — | — | — | 同通用约定，写入方为 C 端 |

**约束**：`uk_payment_transaction_id`（`transaction_id`）→ 支付回调幂等核心（`ARCHITECTURE.md` 风险 6）。

---

#### 5.3.6 `refund_apply`（退款申请与审批流）

> **两级审批**：`APPLIED`（待初审）→ `FIRST_APPROVED`（待复核）→ `APPROVED` → `REFUNDING` → `REFUNDED`（成功终态）；`REFUNDING` 重试耗尽转 `FAILED`（待人工），人工可重试回 `REFUNDING` 或降级 `REJECTED`；审批环节任一步可 `REJECTED`。
> **写入归属**：`ARCHITECTURE.md` 5.1 将本表列为「管理端」唯一写入；但 C 端需发起申请。建议：**C 端仅 INSERT 初始申请行（`status = APPLIED`），其余全部状态流转及字段更新由管理端完成**。该口径与 `ARCHITECTURE.md` 存在细微歧义，**待确认**是否回填架构文档。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `refund_no` | VARCHAR(32) | 否 | — | 退款单号（展示），全局唯一 |
| `order_id` | BIGINT UNSIGNED | 否 | — | 订单 |
| `order_no` | VARCHAR(32) | 否 | — | 订单号（冗余） |
| `user_id` | BIGINT UNSIGNED | 否 | — | 申请用户 |
| `event_id` | BIGINT UNSIGNED | 否 | — | 活动（冗余，便于按活动统计退款，ADM-M03） |
| `apply_amount` | BIGINT | 否 | 0 | 申请退款金额（**分**） |
| `actual_amount` | BIGINT | 是 | NULL | 实际退款金额（**分**），复核时确定 |
| `reason_type` | VARCHAR(32) | 否 | `OTHER` | 退款原因类型，见枚举 `refund_apply.reason_type` |
| `reason` | VARCHAR(500) | 否 | — | 申请原因（用户填写） |
| `evidence_urls` | JSON | 是 | NULL | 凭证图片 URL 数组 |
| `status` | VARCHAR(24) | 否 | `APPLIED` | 退款状态，**七值**，见枚举 `refund_apply.status` |
| `first_reviewer_id` | BIGINT UNSIGNED | 是 | NULL | **初审人**（`admin_user.id`） |
| `first_review_time` | DATETIME | 是 | NULL | **初审时间** |
| `first_review_opinion` | VARCHAR(500) | 是 | NULL | **初审意见** |
| `final_reviewer_id` | BIGINT UNSIGNED | 是 | NULL | **复核人**（`admin_user.id`） |
| `final_review_time` | DATETIME | 是 | NULL | **复核时间** |
| `final_review_opinion` | VARCHAR(500) | 是 | NULL | **复核意见** |
| `out_refund_no` | VARCHAR(32) | 是 | NULL | **商户退款单号**（对外唯一，微信退款 API 必填，一般 = `refund_no`） |
| `wx_refund_id` | VARCHAR(64) | 是 | NULL | 微信退款单号 |
| `wx_refund_status` | VARCHAR(32) | 是 | NULL | 微信退款状态（`SUCCESS` / `PROCESSING` / `CHANGE` …） |
| `refund_time` | DATETIME | 是 | NULL | 退款成功时间 |
| `fail_reason` | VARCHAR(500) | 是 | NULL | 退款失败原因明细（`REFUNDING` 重试期间记录；**重试耗尽后 `status` 转 `FAILED`**，本字段与 `retry_count` 共同保留失败明细） |
| `retry_count` | INT | 否 | 0 | 退款接口重试次数（失败后重试，成功才置 `REFUNDED`） |
| `stock_rollback` | TINYINT(1) | 否 | 0 | 是否已回滚库存（**库存回滚规则待确认**，见 8.3） |
| `remark` | VARCHAR(255) | 是 | NULL | 内部备注 |
| `version` | BIGINT | 否 | 0 | 乐观锁（审批并发控制） |
| 【审计字段】 | — | — | — | 同通用约定 |

---

### 5.4 票务域

#### 5.4.1 `ticket`（电子票券）

> **多次入场语义**（D5）：`status = UNUSED` 表示「仍可入场」，判定条件为 `used_count < entry_limit`；普通票 `entry_limit = 1`，首次核销即「已用完」；VIP 票累加至上限才用完。
> **作废的表示**：`ticket.status` 共六值，作废由 **`VOIDED`** 承载，**不再映射为 `EXPIRED`**。`EXPIRED` 仅表示「场次有效期届满的自然失效」。作废原因由 `void_reason` 区分（`REFUND` 退款导致作废 / `ADMIN_VOID` 管理端人工作废），作废审计由 `void_admin_id` / `void_time` 承载。C 端「我的票券」的「已失效」筛选页**同时展示 `EXPIRED` 与 `VOIDED`**，但文案区分：`EXPIRED` 显示「已失效」、`VOIDED` 显示「已作废」。
> **一证一票唯一约束**（用户裁决，落地字段 `dedup_key` + 唯一索引 `uk_ticket_identity`）：同一**证件**（`realname_id`）+ 同一**场次**（`session_id`，通用票以 `0` 为哨兵）+ 同一**票种类别**（`ticket_category`）在**有效期内最多一张票**。
> **允许的重复购票场景**（三者取值不同即互不冲突）：① 同一账号为**多个持证人**购票（`realname_id` 不同）；② 同一证件同日购买**不同票种类别**（`ticket_category` 不同，如 `NORMAL` 与 `VIP` 并存）；③ 同一证件购买**不同场次**（`session_id` 不同）。
> **`IFNULL(session_id, 0)` 哨兵的必要性**：MySQL 唯一索引**允许多个 `NULL`**（`NULL <> NULL`）；通用票 `session_id = NULL`，若直接拼接会使整个键为 `NULL` 而**失去唯一性**，故以 `0` 兜底使键恒非空。
> **状态过滤即「释放额度」**：仅当 `status` 为四值之一（`UNUSED` / `USED` / `TRANSFERRING` / `TRANSFERRED`）时生成键；`EXPIRED` / `VOIDED` 时键为 `NULL` 不参与唯一性，因此**退票（转 `VOIDED`）或自然失效（转 `EXPIRED`）后，同一证件可重新购票**。
> **为何用 `STORED`**：`VIRTUAL` 生成列不可建唯一索引，本列须落盘参与唯一约束。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `ticket_no` | VARCHAR(32) | 否 | — | **票券码**（人可读，用于手工输码核销），全局唯一 |
| `qr_token` | VARCHAR(128) | 否 | — | **二维码签名串**（含签名/ HMAC，防伪造） |
| `qr_version` | INT | 否 | 1 | 二维码版本号；**补发时 +1，旧码失效**（ADM-F03） |
| `user_id` | BIGINT UNSIGNED | 否 | — | 当前持有人 |
| `order_id` | BIGINT UNSIGNED | 否 | — | 来源订单 |
| `order_item_id` | BIGINT UNSIGNED | 否 | — | 来源订单明细 |
| `event_id` | BIGINT UNSIGNED | 否 | — | 活动 |
| `session_id` | BIGINT UNSIGNED | 是 | NULL | 场次（通用票为空） |
| `ticket_type_id` | BIGINT UNSIGNED | 否 | — | 票种 |
| `ticket_type_name` | VARCHAR(64) | 否 | — | 票种名**快照** |
| `session_name` | VARCHAR(64) | 是 | NULL | 场次名**快照** |
| `ticket_category` | VARCHAR(32) | 否 | `NORMAL` | 票种类别快照 |
| `realname_id` | BIGINT UNSIGNED | 否 | — | 持票人实名 `realname.id`（**一票一证，一对一绑定**；核销实名前置） |
| `realname_mask` | VARCHAR(64) | 否 | — | 持票人姓名脱敏快照 |
| `used_count` | INT | 否 | 0 | **已入场次数**（每次核销 +1） |
| `entry_limit` | INT | 否 | 1 | **入场次数上限**（下单/出票时快照自 `ticket_type.entry_limit`） |
| `status` | VARCHAR(16) | 否 | `UNUSED` | 票券状态，**六值**，见枚举 `ticket.status` |
| `void_reason` | VARCHAR(32) | 是 | NULL | 作废原因，枚举 `ticket.void_reason`（`REFUND` 退款作废 / `ADMIN_VOID` 管理端作废）；**仅当 `status = VOIDED` 时非空** |
| `void_admin_id` | BIGINT UNSIGNED | 是 | NULL | 作废操作人（退款作废为空，由退款流程触发） |
| `void_time` | DATETIME | 是 | NULL | 作废时间 |
| `first_verify_time` | DATETIME | 是 | NULL | 首次核销时间 |
| `used_at` | DATETIME | 是 | NULL | **最近一次入场时间**（VIP 多次入场时更新） |
| `expire_time` | DATETIME | 是 | NULL | 票券失效时间（一般 = 场次结束时间 / 活动结束时间） |
| `transfer_id` | BIGINT UNSIGNED | 是 | NULL | 当前进行中的转让记录 `transfer_record.id` |
| `transfer_count` | INT | 否 | 0 | **已发起转让次数**（含进行中与已完成），上限取业务参数 `transfer_max_times`（**默认 1**，可配置） |
| `source` | VARCHAR(16) | 否 | `PURCHASE` | 票券来源，见枚举 `ticket.source`（`PURCHASE` 购票 / `GIFT` 赠送 / `TRANSFER` 受让 / `REDEEM` 兑换 / `COMPENSATE` 客服补发） |
| `dedup_key` | VARCHAR(80) | 是 | 生成列 | **「一证一票」唯一性辅助列（`STORED` 生成列）**：`GENERATED ALWAYS AS (CASE WHEN status IN ('UNUSED','USED','TRANSFERRING','TRANSFERRED') THEN CONCAT(realname_id,'-',IFNULL(session_id,0),'-',ticket_category) ELSE NULL END) STORED`。有效期内（`status` 为四值之一）等于 `realname_id-session_id-ticket_category`，否则为 `NULL`；配合唯一索引 `uk_ticket_identity` 实现「同一证件 + 同一场次 + 同一票种类别最多一张有效票」 |
| `remark` | VARCHAR(255) | 是 | NULL | 备注（补发/作废说明） |
| `version` | BIGINT | 否 | 0 | 乐观锁（核销并发控制） |
| 【审计字段】 | — | — | — | 同通用约定，写入方双方见约束 |

**约束**：
- `uk_ticket_no`（`ticket_no`）→ 票券码全局唯一。
- `uk_ticket_identity`（`dedup_key`）→ **一证一票**：同一 `realname_id` + 同一 `session_id`（通用票以 `0` 为哨兵）+ 同一 `ticket_category` 最多一张**有效票**（`status` ∈ `UNUSED` / `USED` / `TRANSFERRING` / `TRANSFERRED`）；`EXPIRED` / `VOIDED` 时键为 `NULL`，**退票 / 作废后可重新购票**（落地方式详见上方表前说明）。
- 核销并发：Redis 分布式锁 `biz:lock:ticket:verify:{ticketId}` + `version` 乐观锁（`PRD.md（管理端篇）` 6.4）。

---

#### 5.4.2 `verify_record`（核销记录）

> 本表**仅记录成功核销的入场事实**，只追加不修改。**核销失败不落本表**，失败尝试与原因由 `admin_operation_log` 留痕（`result = FAIL` + `error_msg`，对应 ADM-G06 异常核销留痕）。撤销核销以新增撤销字段表达，保留原始核销事实（ADM-G05 要求留痕并显示前后值）。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `ticket_id` | BIGINT UNSIGNED | 否 | — | 票券 |
| `ticket_no` | VARCHAR(32) | 否 | — | 票券码（冗余，便于按码直查） |
| `user_id` | BIGINT UNSIGNED | 否 | — | 持票人 |
| `event_id` | BIGINT UNSIGNED | 否 | — | 活动 |
| `session_id` | BIGINT UNSIGNED | 是 | NULL | 场次 |
| `entry_seq` | INT | 否 | 1 | 第几次入场（VIP 票多次核销时递增） |
| `verify_method` | VARCHAR(16) | 否 | `SCANNER` | 核销方式，见枚举 `verify_record.verify_method`（`CAMERA` 摄像头 / `SCANNER` 扫码枪 / `MANUAL` 手工输码） |
| `verify_channel` | VARCHAR(16) | 否 | `PC` | 核销端，见枚举 `verify_record.client`（`PC` / `MOBILE`） |
| `verify_admin_id` | BIGINT UNSIGNED | 否 | — | 核销人 `admin_user.id` |
| `verify_admin_name` | VARCHAR(64) | 否 | — | 核销人姓名快照 |
| `verify_time` | DATETIME | 否 | — | 核销时间 |
| `verify_ip` | VARCHAR(64) | 是 | NULL | 核销端 IP |
| `device_info` | VARCHAR(255) | 是 | NULL | 设备信息 / UA |
| `is_revoked` | TINYINT(1) | 否 | 0 | 是否已撤销核销 |
| `revoke_admin_id` | BIGINT UNSIGNED | 是 | NULL | 撤销人（需 `adm:verify:revoke` 权限） |
| `revoke_admin_name` | VARCHAR(64) | 是 | NULL | 撤销人姓名快照 |
| `revoke_time` | DATETIME | 是 | NULL | 撤销时间 |
| `revoke_reason` | VARCHAR(500) | 是 | NULL | 撤销原因 |
| `revoke_ip` | VARCHAR(64) | 是 | NULL | 撤销端 IP |
| `created_at` | DATETIME | 否 | CURRENT_TIMESTAMP | 创建时间（本表不启用逻辑删除，仅追加） |

**约束**：
- `uk_verify_ticket_seq`（`ticket_id`, `entry_seq`）→ 同一票券的同一入场序号只允许一条记录（防重复落库）。**本表只记成功核销**，故 `entry_seq` 严格等于「第几次入场」，该唯一键天然安全。
- `entry_seq` 从 `1` 起递增，**仅在成功核销时生成**；VIP 票多次入场时，同一票券对应多条记录、`entry_seq` 依次递增。
- ⚠️ **`entry_seq` 一经分配即永久退役，撤销后不复用**：撤销核销（BR-VER-012）只把 `is_revoked` 置 1、**不删原行**，旧行仍占着 `(ticket_id, entry_seq)` 槽位。故新序号一律取 `MAX(entry_seq) + 1`（含已撤销行），**绝不可用 `used_count + 1`** —— `used_count` 会被撤销减回去，两者混用会使「撤销后重新核销」重算出已占用的序号 ⇒ 撞唯一键 ⇒ 接口 500，且事务回滚后票面无异常 ⇒ **该票从此永久无法核销**。
- **`entry_seq` ≠ `used_count`**：前者是「入场**尝试**的流水身份」（撤销不回收），后者是「当前**有效**入场次数」（撤销减 1）。管理端核销响应的 `entrySeq` 取 `used_count`（用户视角的「第几次入场」），流水原值另由 `attemptSeq` 返回。

---

#### 5.4.3 `pass`（通行证——身份类资格凭证）

> **产品决策 D4**：通行证是 **COSER 自由行 / 官方摄影师 / 工作人员** 三类**身份类资格凭证**，**不是多次入场凭证**（即 `pass` 不具备 `ticket.entry_limit` 的「入场次数」语义）。
> **核销语义**：`pass` 的核验是「凭证有效性核验」，支持按天多次核验（`verify_count`）。
> **状态枚举**：`pass.status` 为**独立三值枚举**（`UNUSED` / `EXPIRED` / `VOIDED`），**不复用 `ticket.status`**。通行证**不可转让**，因此无「转让中 / 已转让」状态；也**无「已核验」态** —— 核验不改状态（见下方第 2 点）。
> **状态字段收敛（用户裁决）**：`pass` 表**只保留 `status` 一个状态字段**，不再自带 `audit_status` / `verify_status`：
> 1. **资质审核状态归属申请单**：审核态由 `pass_apply.audit_status`（`PENDING` / `APPROVED` / `RETURNED` / `REJECTED`）承载，只在「申请 → 审核」环节有意义；通行证生成即已通过审核，`pass` 无需重复存储审核态；
> 2. **`status` 是唯一生命周期来源**：通行证的「待使用 / 已失效 / 已作废」三值全部由 `pass.status` 表达，核验次数由 `verify_count` 记录，**核验与否不改变生命周期状态**（故不设 `verify_status`）。<br>&nbsp;&nbsp;&nbsp;&nbsp;**推论（2026-09-29 裁决）**：既然核验不改状态，原先设想的 `USED`（已核验）就**永远不可达**，故已删除 —— 本点是该枚举收为三值的直接依据；
> 3. **后续语义扩展枚举、不加字段**：如未来出现「挂失」等新语义，应**在 `pass.status` 枚举内新增取值**（或经评审后另立字段），**不得为单一状态再引入并列状态字段**，以避免多字段状态互相矛盾。
> **不可转让依据**（用户已确认）：通行证是凭资质人工审核发放的身份类凭证（COSER 自由行 / 官方摄影师 / 工作人员），转让等同资质冒用；工作人员证属内部身份。竞品「良牙文化」的六态 Tab 不作为本项目设计依据。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `pass_no` | VARCHAR(32) | 否 | — | 通行证编号（展示），全局唯一 |
| `user_id` | BIGINT UNSIGNED | 否 | — | 持有人 |
| `type` | VARCHAR(32) | 否 | — | **通行证类型（七值）**，见枚举 `pass.type`：`COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` / `STAFF` / `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS`。<br>**注 1**：`STAFF` 涵盖「工作人员」与「志愿者」，二者**不作区分**（2026-09-29 裁决）。<br>**注 2**：七类**一律免门票**（BR-PASS-009）；其中 `STAFF` / `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS` 五类由**主办方直接发放**，`COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` 两类走 **C 端申请 + 资质审核** |
| `event_id` | BIGINT UNSIGNED | 否 | — | 绑定活动 |
| `pass_apply_id` | BIGINT UNSIGNED | 是 | NULL | 来源申请 `pass_apply.id` |
| `realname_id` | BIGINT UNSIGNED | 否 | — | 绑定实名（实名前置） |
| `realname_mask` | VARCHAR(64) | 否 | — | 持证人姓名脱敏快照 |
| `org_name` | VARCHAR(128) | 是 | NULL | 所属机构 / 社团（COSER、摄影师、工作人员填写） |
| `physical_pass_no` | VARCHAR(64) | 是 | NULL | **实体通行证编号**（线下发放的实物证件编号），用于现场人证比对（2026-09-29 裁决新增）。仅持实体证的通行证有值，故可空；唯一性作用域为 `(event_id, physical_pass_no)` —— 实体证编号由主办方按活动一轮编制，不同活动可重号、同活动内不可重号 |
| `valid_start` | DATETIME | 否 | — | 有效期开始 |
| `valid_end` | DATETIME | 否 | — | 有效期结束 |
| `verify_count` | INT | 否 | 0 | 累计核验次数（按天多次核验场景） |
| `first_verify_time` | DATETIME | 是 | NULL | 首次核验时间 |
| `last_verify_time` | DATETIME | 是 | NULL | 最近核验时间 |
| `last_verify_admin_id` | BIGINT UNSIGNED | 是 | NULL | 最近核验人 |
| `qr_token` | VARCHAR(128) | 否 | — | 二维码签名串 |
| `qr_version` | INT | 否 | 1 | 二维码版本号 |
| `status` | VARCHAR(16) | 否 | `UNUSED` | 通行证状态，**独立三值枚举**，见枚举 `pass.status`（`UNUSED` / `EXPIRED` / `VOIDED`）；**无转让态、无「已核验」态**（核验只累加 `verify_count`，不改本字段） |
| `revoke_reason` | VARCHAR(255) | 是 | NULL | 吊销原因（吊销时 `status = VOIDED`） |
| `remark` | VARCHAR(255) | 是 | NULL | 备注 |
| `version` | BIGINT | 否 | 0 | 乐观锁 |
| 【审计字段】 | — | — | — | 同通用约定 |

**约束**：`uk_pass_no`（`pass_no`）、`uk_pass_apply`（`pass_apply_id`）→ 一个申请最多生成一张通行证；`uk_pass_physical`（`event_id`, `physical_pass_no`）→ 同一活动内实体通行证编号不可重复（可空，多个 NULL 不冲突）。

---

#### 5.4.4 `pass_apply`（通行证申请与资质审核）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `apply_no` | VARCHAR(32) | 否 | — | 申请单号，全局唯一 |
| `user_id` | BIGINT UNSIGNED | 否 | — | 申请人 |
| `pass_type` | VARCHAR(32) | 否 | — | 申请类型，见枚举 `pass.type`（三值） |
| `event_id` | BIGINT UNSIGNED | 否 | — | 申请活动 |
| `realname_id` | BIGINT UNSIGNED | 否 | — | 申请实名 |
| `realname_mask` | VARCHAR(64) | 否 | — | 姓名脱敏快照 |
| `form_data` | JSON | 是 | NULL | 申请表单填写内容（键值对，字段由前端表单定义） |
| `contact_phone_mask` | VARCHAR(20) | 是 | NULL | 联系电话（脱敏） |
| `org_name` | VARCHAR(128) | 是 | NULL | 所属机构 / 社团 |
| `audit_status` | VARCHAR(16) | 否 | `PENDING` | 审核状态，见枚举 `pass_apply.audit_status` |
| `auditor_id` | BIGINT UNSIGNED | 是 | NULL | 审核人 `admin_user.id` |
| `auditor_name` | VARCHAR(64) | 是 | NULL | 审核人姓名快照 |
| `audit_time` | DATETIME | 是 | NULL | 审核时间 |
| `audit_opinion` | VARCHAR(500) | 是 | NULL | 审核意见（退回/未通过必填） |
| `return_count` | INT | 否 | 0 | **退回后可重提次数计数**（每次退回 +1，与 `signup_record.return_count` 口径一致） |
| `pass_id` | BIGINT UNSIGNED | 是 | NULL | 审核通过后生成的通行证 `pass.id` |
| `version` | BIGINT | 否 | 0 | 乐观锁 |
| 【审计字段】 | — | — | — | 同通用约定 |

---

#### 5.4.5 `transfer_record`（官方转让记录）

> 对应 C 端 ME-012「领取转让」。转让需登录 + 实名；一票一码唯一归属。
> **转让对象**：`transfer_record` 仅承载 `ticket`（票券）转让，**不设类型字段**；`ticket_id` 必填。**通行证不可转让**，因此无通行证转让记录。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `transfer_no` | VARCHAR(32) | 否 | — | 转让单号，全局唯一 |
| `ticket_id` | BIGINT UNSIGNED | 否 | — | 票券 `ticket.id`（**必填**；本表仅承载票券转让） |
| `ticket_no` | VARCHAR(32) | 否 | — | 票券码（冗余，便于按码直查） |
| `event_id` | BIGINT UNSIGNED | 否 | — | 活动 |
| `from_user_id` | BIGINT UNSIGNED | 否 | — | 发起人 |
| `from_realname_id` | BIGINT UNSIGNED | 否 | — | 发起人实名 |
| `to_user_id` | BIGINT UNSIGNED | 是 | NULL | 接收人（领取后回填） |
| `to_realname_id` | BIGINT UNSIGNED | 是 | NULL | 接收人实名 |
| `to_realname_mask` | VARCHAR(64) | 是 | NULL | 接收人姓名脱敏 |
| `transfer_code` | VARCHAR(64) | 否 | — | 领取码 / 领取链接 token，全局唯一 |
| `status` | VARCHAR(16) | 否 | `PENDING` | 转让状态，见枚举 `transfer_record.status`（`PENDING` 待领取 / `CLAIMED` 已领取 / `CANCELLED` 已取消 / `EXPIRED` 已过期） |
| `expire_time` | DATETIME | 否 | — | 领取截止时间 |
| `initiate_time` | DATETIME | 否 | — | 发起时间 |
| `claim_time` | DATETIME | 是 | NULL | 领取时间 |
| `remark` | VARCHAR(255) | 是 | NULL | 备注 |
| 【审计字段】 | — | — | — | 同通用约定，写入方为 C 端 |

---

### 5.5 报名域

#### 5.5.1 `signup_item`（报名项目）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `event_id` | BIGINT UNSIGNED | 否 | — | 所属活动 |
| `name` | VARCHAR(128) | 否 | — | 项目名称（如「志愿者招募」「COSER 自由行」） |
| `category` | VARCHAR(16) | 否 | `NORMAL` | **报名项类别（V2 新增列）**：`NORMAL` 普通 / `VOLUNTEER` 志愿者招募。**出勤累计与志愿者建档挂点的判定依据统一走本列**，不依赖自由文本名称（BR-VOL-001/003）；索引 `idx_si_category`（`event_id`, `category`） |
| `cover_url` | VARCHAR(512) | 是 | NULL | 项目封面 |
| `description` | TEXT | 是 | NULL | 项目说明 |
| `form_schema` | JSON | 是 | NULL | **报名表单字段定义**（字段名/类型/必填/选项），管理端配置、C 端渲染 |
| `require_realname` | TINYINT(1) | 否 | 0 | 是否要求实名 |
| `require_material` | TINYINT(1) | 否 | 0 | 是否要求上传资质材料 |
| `material_desc` | VARCHAR(500) | 是 | NULL | 材料要求说明 |
| `quota` | INT | 是 | NULL | 名额上限；NULL = 不限 |
| `approved_count` | INT | 否 | 0 | 已通过数量（**冗余计数**，用于名额控制） |
| `signup_start_time` | DATETIME | 否 | — | 报名开始时间 |
| `signup_end_time` | DATETIME | 否 | — | 报名截止时间 |
| `checkin_enabled` | TINYINT(1) | 否 | 0 | 是否启用现场签到（SIG-008 / ADM-H07） |
| `status` | VARCHAR(16) | 否 | `DRAFT` | 项目状态，见枚举 `signup_item.status`（`DRAFT` / `NOT_STARTED` / `SIGNING` / `CLOSED` / `FINISHED`） |
| `sort` | INT | 否 | 0 | 排序 |
| 【审计字段】 | — | — | — | 同通用约定，写入方为管理端 |

---

#### 5.5.2 `signup_record`（报名记录）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `signup_no` | VARCHAR(32) | 否 | — | 报名单号，全局唯一 |
| `signup_item_id` | BIGINT UNSIGNED | 否 | — | 报名项目 |
| `event_id` | BIGINT UNSIGNED | 否 | — | 活动（冗余，便于按活动统计） |
| `user_id` | BIGINT UNSIGNED | 否 | — | 报名用户 |
| `realname_id` | BIGINT UNSIGNED | 是 | NULL | 实名信息（项目要求实名时必填） |
| `realname_mask` | VARCHAR(64) | 是 | NULL | 姓名脱敏快照 |
| `form_data` | JSON | 是 | NULL | 报名表单提交值（与 `signup_item.form_schema` 对应） |
| `status` | VARCHAR(16) | 否 | `PENDING` | 报名状态，见枚举 `signup_record.status`：`PENDING` / `APPROVED` / `RETURNED` / `REJECTED` |
| `auditor_id` | BIGINT UNSIGNED | 是 | NULL | 审核人 |
| `auditor_name` | VARCHAR(64) | 是 | NULL | 审核人姓名快照 |
| `audit_time` | DATETIME | 是 | NULL | 审核时间 |
| `audit_opinion` | VARCHAR(500) | 是 | NULL | 审核意见（退回/未通过必填） |
| `return_count` | INT | 否 | 0 | **退回后可重提次数计数**（每次退回 +1） |
| `checked_in` | TINYINT(1) | 否 | 0 | **是否已签到**（独立字段，**不增设 status 枚举**，与 `BUSINESS-RULES.md` 一致） |
| `checkin_time` | DATETIME | 是 | NULL | 签到时间 |
| `checkin_admin_id` | BIGINT UNSIGNED | 是 | NULL | 签到操作人（手工补签时非空） |
| `checkin_type` | VARCHAR(16) | 是 | NULL | 签到方式，见枚举 `signup_record.checkin_type`（`SELF` 自助 / `ADMIN` 手工补签） |
| `notify_status` | VARCHAR(16) | 否 | `NOT_SENT` | **订阅消息推送状态**（幂等控制，防重复推送），见枚举 `signup_record.notify_status`（`NOT_SENT` / `SENT` / `FAILED`） |
| `version` | BIGINT | 否 | 0 | 乐观锁 |
| 【审计字段】 | — | — | — | 同通用约定，写入方双方见约束 |

---

#### 5.5.3 `signup_material`（报名资质材料）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `signup_record_id` | BIGINT UNSIGNED | 否 | — | 报名记录 |
| `user_id` | BIGINT UNSIGNED | 否 | — | 上传用户（冗余） |
| `material_type` | VARCHAR(32) | 否 | `OTHER` | 材料类型，见枚举 `signup_material.material_type`（`ID_CARD` / `PHOTO` / `WORK_PROOF` / `PORTFOLIO` / `OTHER`） |
| `material_name` | VARCHAR(255) | 否 | — | 材料名称（展示用） |
| `file_url` | VARCHAR(512) | 否 | — | 文件地址（OSS/MinIO object key，**下载走签名 URL**，ADM-H04） |
| `file_name` | VARCHAR(255) | 是 | NULL | 原始文件名 |
| `file_size` | BIGINT | 是 | NULL | 文件大小（字节） |
| `file_type` | VARCHAR(32) | 是 | NULL | 文件类型，见枚举 `signup_material.file_type`（`IMAGE` / `PDF` / `DOC` / `OTHER`） |
| `sort` | INT | 否 | 0 | 排序 |
| 【审计字段】 | — | — | — | 同通用约定，写入方为 C 端 |

---

#### 5.5.4 `file_object`（文件对象台账，V3 新增）

> **它解决什么问题**：此前 `FileStorage#delete()` 定义了却**零调用** —— 不是不想删，
> 而是删之前必须回答「还有没有人用这个文件」，而文件地址散落在 21 个列中、形态还不统一
> （裸 objectKey / `api/public/file/**` / `api/admin/common/download/**` / JSON 数组 / 富文本），
> **没有任何一处维护着完整的引用清单**，于是磁盘只增不减。
> 本表把「每个落盘文件」登记成一行，使回收成为可能。
>
> **⚠️ `ref_count` 只是观测字段，不是删除判据**：引用点分散且写入路径各异，
> 计数必然漂移；漂移一次就是误删一张证件影像。删除前一律以
> `FileReferenceChecker` 的实时扫描为准，**任一命中即不删**。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键（雪花 ID） |
| `object_key` | VARCHAR(512) | 否 | — | 存储相对键（唯一锚点）。C 端产物三段 `avatar/202610/<uuid>.jpg`；管理端产物两段 `202610/<uuid>.png`。**物理文件的存在与否只以此列判定** |
| `sha256` | CHAR(64) | 否 | — | 内容 SHA-256（边落盘边算，不为算指纹二次读文件） |
| `biz_type` | VARCHAR(32) | 否 | — | C 端：`signup` / `pass_apply` / `avatar` / `message` / `common`（**兜底目录，可能混有用户证件照**）；管理端：`admin-upload` |
| `object_url` | VARCHAR(512) | 否 | — | 落库可直接使用的地址。公开图为 `/api/public/file/**`；**敏感图保持裸 objectKey**（其访问路径是签名 URL，写进图片列等于开匿名读证件的洞） |
| `file_name` | VARCHAR(255) | 是 | NULL | 原始文件名（仅展示用，不参与路径拼装） |
| `file_size` | BIGINT | 是 | NULL | 文件大小（字节） |
| `content_type` | VARCHAR(128) | 是 | NULL | 客户端上报的 MIME（仅留档；**判定真实类型一律以魔数为准**） |
| `storage_type` | VARCHAR(16) | 否 | `local` | 存储实现：`local` / `oss`（预留）。换实现时用于区分两套键空间，避免误删 |
| `ref_count` | INT | 否 | 0 | 引用计数（**仅观测提示，不是删除判据**） |
| `last_access_at` | DATETIME | 是 | NULL | 最近一次**签发访问地址**的时刻（GC 保留依据之一） |
| `created_by` | BIGINT UNSIGNED | 是 | NULL | 上传人：C 端 `user.id` / 管理端 `admin_user.id`（双主体表隔离，故不建外键） |
| 【审计字段】 | — | — | — | 同通用约定（`created_at` / `updated_at` / `version` / `deleted`） |

**索引**

| 索引 | 列 | 用途 |
|---|---|---|
| `PRIMARY` | `id` | 主键 |
| `uk_fo_object_key` | `object_key` | 登记幂等锚点；重试不撞唯一键 |
| `idx_fo_sha256` | `sha256`, `created_at` | 识别「同一内容换名重传」，按时间序 |
| `idx_fo_gc` | `deleted`, `ref_count`, `created_at`, `last_access_at` | GC 候选筛选（覆盖「未删 + 计数 0 + 已过期」与「未删 + 长期无访问」） |

**V3 同时新增的索引**：`signup_material.idx_sm_file_url (file_url)` ——
GC 的引用扫描里该列走**精确等值**（敏感材料落的就是裸 objectKey，无前后缀），
无索引时每次扫描都是全表。

**⚠️ 只管增量**：V3 之前落盘的历史文件**不补登记**（没有指纹、补不出 `last_access_at`），
不进 GC 候选，由运维按需手工清理 —— 自动删「无指纹、无访问记录」的文件，
风险与收益不成正比。
| 【审计字段】 | — | — | — | 同通用约定，写入方为 C 端 |

---

### 5.6 互动域

#### 5.6.1 `message`（留言）

> **产品决策 D3**：纯社区展示，**禁止交易类内容**。交易敏感词（换票/求票/转让/出售/购买）由敏感词库拦截或转人工审核，拦截结果与审核状态必须落库留痕。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `event_id` | BIGINT UNSIGNED | 否 | — | 所属活动 |
| `user_id` | BIGINT UNSIGNED | 否 | — | 发布用户 |
| `content` | VARCHAR(1000) | 否 | — | 留言内容 |
| `images` | JSON | 是 | NULL | 图片 URL 数组 |
| `hit_sensitive` | TINYINT(1) | 否 | 0 | **是否命中拦截词** |
| `sensitive_words` | VARCHAR(255) | 是 | NULL | **命中的拦截词**（多个以 `,` 分隔） |
| `intercept_type` | VARCHAR(16) | 否 | `NONE` | 命中处理策略，见枚举 `message.intercept_type`（`NONE` 放行 / `REJECT` 拦截不展示 / `REVIEW` 转人工待审 / `REPLACE` 替换后放行）。**取值与业务参数 `message.intercept_action` 同名**（2026-09-29 对齐，实现时无需映射） |
| `status` | VARCHAR(16) | 否 | `PENDING` | **留言状态**，见枚举 `message.status`（`PENDING` 待审核 / `VISIBLE` 已通过展示 / `HIDDEN` 已隐藏 / `DELETED` 已删除），与 `BUSINESS-RULES.md` D-10 一致 |
| `auditor_id` | BIGINT UNSIGNED | 是 | NULL | 审核人 |
| `audit_time` | DATETIME | 是 | NULL | 审核时间 |
| `audit_opinion` | VARCHAR(500) | 是 | NULL | 审核意见 |
| `report_count` | INT | 否 | 0 | **举报次数**（冗余计数） |
| `like_count` | INT | 否 | 0 | 点赞数（社区互动，**后续版本启用**，本期仅预留字段、恒为 0；用户裁决保留） |
| `is_top` | TINYINT(1) | 否 | 0 | 是否置顶（**同一活动内最多一条**，ADM-I05；落地方式见下方约束） |
| `is_top_flag` | BIGINT UNSIGNED | 是 | 生成列 | **置顶唯一性辅助列（`STORED` 生成列）**：`GENERATED ALWAYS AS (CASE WHEN is_top = 1 THEN event_id ELSE NULL END) STORED`。仅 `is_top = 1` 时存 `event_id`，否则为 `NULL`；配合唯一索引 `uk_message_top` 实现「同一活动内最多一条置顶」 |
| `reply_content` | VARCHAR(1000) | 是 | NULL | 官方回复内容 |
| `reply_admin_id` | BIGINT UNSIGNED | 是 | NULL | 回复人 |
| `reply_time` | DATETIME | 是 | NULL | 回复时间 |
| `publish_ip` | VARCHAR(64) | 是 | NULL | 发布 IP（风控留存） |
| 【审计字段】 | — | — | — | 同通用约定，写入方双方见约束 |

**约束（置顶唯一性，ADM-I05）**：
- **问题**：MySQL **不支持部分索引**（`CREATE UNIQUE INDEX ... WHERE is_top = 1`），无法直接只对「`is_top = 1` 的行」建唯一约束。
- **方案**：新增 `STORED` 生成列 `is_top_flag`（`is_top = 1` 时等于 `event_id`，否则为 `NULL`），并对其建唯一索引 `uk_message_top (is_top_flag)`。
- **为何 `NULL` 不冲突**：MySQL 唯一索引**允许多个 `NULL`**（`NULL <> NULL`），因此同一活动内最多一条 `is_top = 1`（其 `is_top_flag = event_id` 唯一），其余行 `is_top_flag` 全为 `NULL`，互不冲突。
- **实现要点**：生成列类型必须与 `event_id` 一致（均为 `BIGINT UNSIGNED`）；因列值随 `is_top` / `event_id` 变化且需参与索引，必须使用 `STORED`（`VIRTUAL` 的生成列不可建唯一索引）。

---

#### 5.6.2 `message_report`（留言举报）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `message_id` | BIGINT UNSIGNED | 否 | — | 被举报留言 |
| `event_id` | BIGINT UNSIGNED | 否 | — | 活动（冗余） |
| `reporter_user_id` | BIGINT UNSIGNED | 否 | — | 举报人 |
| `reason_type` | VARCHAR(32) | 否 | `OTHER` | 举报原因类型，见枚举 `message_report.reason_type`（`TRADE` 交易内容 / `AD` 广告 / `ABUSE` 辱骂 / `PORN` 色情 / `FRAUD` 诈骗 / `OTHER`） |
| `reason` | VARCHAR(500) | 是 | NULL | 补充说明 |
| `images` | JSON | 是 | NULL | 举报凭证图片数组 |
| `status` | VARCHAR(16) | 否 | `PENDING` | 举报处理状态，见枚举 `message_report.status`（`PENDING` / `ACCEPTED` 已处置 / `IGNORED` 已忽略） |
| `handler_id` | BIGINT UNSIGNED | 是 | NULL | 处理人 |
| `handler_name` | VARCHAR(64) | 是 | NULL | 处理人姓名快照 |
| `handle_time` | DATETIME | 是 | NULL | 处理时间 |
| `handle_opinion` | VARCHAR(500) | 是 | NULL | 处理意见（处置动作说明） |
| 【审计字段】 | — | — | — | 同通用约定 |

**约束**：`uk_message_report_user`（`message_id`, `reporter_user_id`, `deleted`）→ 同一用户对同一留言只能举报一次。

---

### 5.7 管理域

#### 5.7.1 `admin_user`（管理员账号）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `username` | VARCHAR(64) | 否 | — | 登录账号，全局唯一 |
| `password` | VARCHAR(100) | 否 | — | **BCrypt** 加盐密码哈希（禁止 MD5/明文，ADM 第 9 章） |
| `nickname` | VARCHAR(64) | 否 | — | 昵称 |
| `real_name` | VARCHAR(64) | 是 | NULL | 真实姓名 |
| `phone` | VARCHAR(20) | 是 | NULL | 手机号 |
| `email` | VARCHAR(128) | 是 | NULL | 邮箱 |
| `avatar_url` | VARCHAR(512) | 是 | NULL | 头像 |
| `status` | VARCHAR(16) | 否 | `ENABLED` | 账号状态，见枚举 `admin_user.status`（`ENABLED` / `DISABLED` / `LOCKED`） |
| `is_super` | TINYINT(1) | 否 | 0 | 是否超级管理员（1 = 拥有全部权限，不可删除/停用） |
| `last_login_time` | DATETIME | 是 | NULL | 最近登录时间 |
| `last_login_ip` | VARCHAR(64) | 是 | NULL | 最近登录 IP |
| `pwd_update_time` | DATETIME | 是 | NULL | 密码最近修改时间 |
| `need_change_pwd` | TINYINT(1) | 否 | 0 | 是否强制下次登录修改密码（重置密码后置 1） |
| `remark` | VARCHAR(255) | 是 | NULL | 备注 |
| `version` | BIGINT | 否 | 0 | 乐观锁 |
| 【审计字段】 | — | — | — | 同通用约定 |

---

#### 5.7.2 `admin_role`（角色）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `role_code` | VARCHAR(64) | 否 | — | 角色编码，全局唯一（如 `SUPER_ADMIN` / `OPERATOR` / `AUDITOR` / `FINANCE` / `VERIFIER` / `VIEWER`） |
| `role_name` | VARCHAR(64) | 否 | — | 角色名称 |
| `description` | VARCHAR(255) | 是 | NULL | 描述 |
| `data_scope` | VARCHAR(16) | 否 | `ALL` | 数据范围，见枚举 `admin_role.data_scope`（本期固定 `ALL`，多主办方隔离见 Q14 不做） |
| `sort` | INT | 否 | 0 | 排序 |
| `status` | VARCHAR(16) | 否 | `ENABLED` | 状态，见枚举 `common.enable_status` |
| `is_system` | TINYINT(1) | 否 | 0 | 是否系统内置（内置角色不可删除） |
| `version` | BIGINT | 否 | 0 | 乐观锁 |
| 【审计字段】 | — | — | — | 同通用约定 |

---

#### 5.7.3 `admin_menu`（菜单 / 权限点）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `parent_id` | BIGINT UNSIGNED | 否 | 0 | 父级菜单 ID，0 = 根 |
| `menu_name` | VARCHAR(64) | 否 | — | 菜单名称 |
| `menu_type` | VARCHAR(16) | 否 | `MENU` | 类型，见枚举 `admin_menu.menu_type`（`DIR` 目录 / `MENU` 菜单 / `BUTTON` 按钮权限点） |
| `route_path` | VARCHAR(255) | 是 | NULL | 前端路由路径（`menu_type = MENU` 时必填） |
| `component` | VARCHAR(255) | 是 | NULL | 前端组件路径 |
| `perm_code` | VARCHAR(128) | 是 | NULL | **权限标识**，格式 `adm:{模块}:{动作}`，全局唯一（如 `adm:order:refund`） |
| `icon` | VARCHAR(64) | 是 | NULL | 图标 |
| `sort` | INT | 否 | 0 | 排序 |
| `visible` | TINYINT(1) | 否 | 1 | 是否在菜单中可见 |
| `status` | VARCHAR(16) | 否 | `ENABLED` | 状态，见枚举 `common.enable_status` |
| 【审计字段】 | — | — | — | 同通用约定 |

**约束**：`uk_admin_menu_perm`（`perm_code`）→ 权限标识全局唯一（ADM-A04）。

---

#### 5.7.4 `admin_role_menu`（角色-菜单关联）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `role_id` | BIGINT UNSIGNED | 否 | — | 角色 |
| `menu_id` | BIGINT UNSIGNED | 否 | — | 菜单 / 权限点 |
| `created_at` | DATETIME | 否 | CURRENT_TIMESTAMP | 创建时间（关联表无更新语义） |
| `created_by` | BIGINT UNSIGNED | 是 | NULL | 创建人 `admin_user.id` |

**约束**：`uk_role_menu`（`role_id`, `menu_id`）→ 同一角色同一权限不重复授权。

---

#### 5.7.5 `admin_user_role`（管理员-角色关联）

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `admin_user_id` | BIGINT UNSIGNED | 否 | — | 管理员 |
| `role_id` | BIGINT UNSIGNED | 否 | — | 角色（支持一人多角色） |
| `created_at` | DATETIME | 否 | CURRENT_TIMESTAMP | 创建时间 |
| `created_by` | BIGINT UNSIGNED | 是 | NULL | 创建人 |

**约束**：`uk_admin_user_role`（`admin_user_id`, `role_id`）→ 同一管理员同一角色不重复。

---

#### 5.7.6 `admin_operation_log`（管理端操作日志）

> **仅追加，不删除**（归档任务归属 `manzhan-api-admin`，每月 1 日，`ARCHITECTURE.md` 第 8 章）。本表**不启用逻辑删除，无 `updated_at` / `version`**。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `admin_user_id` | BIGINT UNSIGNED | 否 | — | **操作人** |
| `admin_username` | VARCHAR(64) | 否 | — | 操作人账号快照 |
| `module` | VARCHAR(64) | 否 | — | **模块**（如 `订单管理` / `退款审批`） |
| `action` | VARCHAR(64) | 否 | — | **动作**（如 `关闭订单` / `初审通过`） |
| `perm_code` | VARCHAR(128) | 是 | NULL | 命中的权限标识 `adm:order:close` |
| `request_method` | VARCHAR(10) | 否 | — | HTTP 方法 |
| `request_url` | VARCHAR(512) | 否 | — | 请求地址 |
| `request_params` | TEXT | 是 | NULL | **请求参数**（JSON，敏感字段脱敏后落库） |
| `before_value` | TEXT | 是 | NULL | **修改前值**（JSON） |
| `after_value` | TEXT | 是 | NULL | **修改后值**（JSON） |
| `target_type` | VARCHAR(64) | 是 | NULL | 操作对象类型（如 `order` / `ticket`） |
| `target_id` | VARCHAR(64) | 是 | NULL | 操作对象主键 |
| `result` | VARCHAR(16) | 否 | `SUCCESS` | **结果**，见枚举 `admin_operation_log.result`（`SUCCESS` / `FAIL`） |
| `error_msg` | VARCHAR(1000) | 是 | NULL | 失败异常摘要 |
| `ip` | VARCHAR(64) | 否 | — | **IP** |
| `user_agent` | VARCHAR(512) | 是 | NULL | UA |
| `duration` | INT | 是 | NULL | **耗时**（毫秒） |
| `operate_time` | DATETIME | 否 | — | 操作时间（业务时间，用于归档分区） |
| `created_at` | DATETIME | 否 | CURRENT_TIMESTAMP | 落库时间 |

---

#### 5.7.7 `admin_login_log`（管理员登录日志）

> 仅追加，不删除。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `admin_user_id` | BIGINT UNSIGNED | 是 | NULL | 管理员 ID（账号不存在时为空） |
| `username` | VARCHAR(64) | 否 | — | 尝试登录的账号 |
| `login_type` | VARCHAR(16) | 否 | `LOGIN` | 类型，见枚举 `admin_login_log.login_type`（`LOGIN` / `LOGOUT`） |
| `result` | VARCHAR(16) | 否 | — | 结果，见枚举 `admin_login_log.result`（`SUCCESS` / `FAIL`） |
| `fail_reason` | VARCHAR(255) | 是 | NULL | 失败原因（密码错误 / 验证码错误 / 账号锁定 / 账号停用） |
| `ip` | VARCHAR(64) | 否 | — | 登录 IP |
| `location` | VARCHAR(128) | 是 | NULL | 归属地（**待确认是否接入 IP 归属库**） |
| `user_agent` | VARCHAR(512) | 是 | NULL | UA |
| `login_time` | DATETIME | 否 | — | 登录时间 |
| `created_at` | DATETIME | 否 | CURRENT_TIMESTAMP | 落库时间 |

---

#### 5.7.8 `stock_adjust_log`（库存调整流水）

> 每次库存变更（管理端手动调整、下单锁定、支付售出、关单释放、退款回滚）均需留痕（ADM-D03）。
> 本表**仅追加**，无逻辑删除。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键 |
| `ticket_type_id` | BIGINT UNSIGNED | 否 | — | 票种 |
| `ticket_type_name` | VARCHAR(64) | 否 | — | 票种名快照 |
| `event_id` | BIGINT UNSIGNED | 否 | — | 活动（冗余，便于按活动统计） |
| `session_id` | BIGINT UNSIGNED | 是 | NULL | 场次 |
| `adjust_type` | VARCHAR(16) | 否 | — | 调整类型，见枚举 `stock_adjust_log.adjust_type`（`INCREASE` 增 / `DECREASE` 减 / `SET` 直接设置 / `LOCK` 锁定 / `UNLOCK` 释放 / `SELL` 售出 / `ROLLBACK` 退款回滚） |
| `source` | VARCHAR(16) | 否 | `MANUAL` | 变更来源，见枚举 `stock_adjust_log.source`（`MANUAL` 管理端手动 / `ORDER` 下单 / `PAY` 支付 / `CANCEL` 关单释放 / `REFUND` 退款回滚 / `SYSTEM` 系统） |
| `before_total_stock` | INT | 是 | NULL | 调整前总库存 |
| `after_total_stock` | INT | 是 | NULL | 调整后总库存 |
| `before_locked_stock` | INT | 是 | NULL | 调整前锁定库存 |
| `after_locked_stock` | INT | 是 | NULL | 调整后锁定库存 |
| `before_available_stock` | INT | 是 | NULL | 调整前可售库存 |
| `after_available_stock` | INT | 是 | NULL | 调整后可售库存 |
| `change_value` | INT | 否 | 0 | 变化量（正增负减，便于报表聚合） |
| `reason` | VARCHAR(500) | 否 | — | 调整原因（手动调整必填，ADM-D03） |
| `related_order_id` | BIGINT UNSIGNED | 是 | NULL | 关联订单（下单/支付/退款场景） |
| `operator_id` | BIGINT UNSIGNED | 是 | NULL | 操作人 `admin_user.id`（系统来源为空） |
| `operator_name` | VARCHAR(64) | 是 | NULL | 操作人姓名快照 |
| `operate_time` | DATETIME | 否 | — | 操作时间 |
| `created_at` | DATETIME | 否 | CURRENT_TIMESTAMP | 落库时间 |

---

#### 5.7.9 `export_task`（通用报表导出任务）

> **来源**：Flyway `V10__create_export_task.sql`（`schema.sql:1157`）。**2026-10-01 补登记**。
> 大数据量报表导出走异步任务 + 消息通知（ADM-E05 / ADM-M06），阈值 `report.async_export_threshold = 10000` 行（`BUSINESS-RULES.md` §10.1 第 35 项，**已裁决 2026-09-29**）。
> 本表**不支持删除，仅查询**（`deleted` 字段保留但业务层不提供删除入口）。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键，雪花 ID |
| `task_id` | VARCHAR(40) | 否 | — | **任务 ID（对外展示）**，`EXP` + 时间戳 + 随机；全局唯一（`uk_export_task_id`） |
| `export_type` | VARCHAR(32) | 否 | — | 导出类型：`ORDER` / `SIGNUP` / `VERIFY` / `SALES` / `SESSION` / `REFUND` / `USER` / `REDEEM_CODE` |
| `params` | TEXT | 是 | NULL | 筛选参数 JSON（与各列表 Query 一致） |
| `file_name` | VARCHAR(255) | 是 | NULL | 自定义文件名（为空则按 `export_type` + 时间生成） |
| `status` | VARCHAR(16) | 否 | `QUEUED` | 任务状态：`QUEUED` 排队 / `RUNNING` 执行中 / `SUCCESS` 成功 / `FAILED` 失败 |
| `total_rows` | INT | 是 | NULL | 实际导出行数 |
| `file_path` | VARCHAR(512) | 是 | NULL | 生成文件相对路径；**下载须经管理端鉴权接口** `GET /common/download/{month}/{name}`（已实现，`{month}` 正则放宽为 `exports\|\d{6}`，防目录穿越仍用绝对路径 `startsWith` 校验） |
| `error_msg` | VARCHAR(500) | 是 | NULL | 失败原因（`status = FAILED` 时非空） |
| `operator_id` | BIGINT UNSIGNED | 否 | — | 操作人 `admin_user.id`（文件水印 = 操作人 + 导出时间） |
| `operator_name` | VARCHAR(64) | 是 | NULL | 操作人姓名快照（水印） |
| `created_at` | DATETIME | 否 | CURRENT_TIMESTAMP | 创建时间（**任务创建即入队**） |
| `finished_at` | DATETIME | 是 | NULL | 完成时间（`SUCCESS` / `FAILED` 时写入） |
| 【审计字段】 | — | — | — | 本表**无** `updated_at` / `updated_by` / `version` / `deleted`（任务状态单向推进，不做乐观锁） |

**约束**：逻辑外键 `export_task.operator_id → admin_user.id`（不建物理外键，见 §5.8）；索引 `uk_export_task_id`（唯一）、`idx_export_task_operator`（`operator_id`, `created_at`）。

---

#### 5.7.10 `coupon`（优惠券模板）

> **来源**：Flyway `V11__p1_marketing_cms_tables_and_perms.sql`（`schema.sql:1180`）。**2026-10-01 补登记**。
> **模板与发放记录分离**：本表只描述「券长什么样」，具体发出去的**每一张**在 `coupon_grant`。
> **金额口径**：一律 BIGINT、单位「分」（第 2 章约定）；折扣券的折扣率用 INT 存「折 ×10」（`85` = 8.5 折），**不引入 DECIMAL** 以免与既有金额字段口径分裂。
> **管理端契约**：`/marketing/**`（MKT-01~09，ADM-K01~K04）。C 端仅 P1 的 `API-C-106` 查券，本期 P0 不涉及。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键，雪花 ID |
| `coupon_name` | VARCHAR(128) | 否 | — | 券名称（后台标识 + C 端展示） |
| `coupon_type` | VARCHAR(24) | 否 | `FULL_REDUCTION` | 券类型：`FULL_REDUCTION` 满减 / `DISCOUNT` 折扣 / `CASH` 无门槛现金券 |
| `discount_amount` | INT | 是 | NULL | 满减 / 现金券的优惠金额（分）；**`DISCOUNT` 类型本字段为空** |
| `discount_rate` | INT | 是 | NULL | 折扣券折扣率（**折 ×10**，如 `85` = 8.5 折）；**非 `DISCOUNT` 类型为空** |
| `min_amount` | INT | 否 | 0 | 使用门槛金额（分）；`0` = 无门槛 |
| `max_discount` | INT | 是 | NULL | 折扣券最多可优惠金额（分）；**为空表示不封顶** |
| `total_count` | INT | 否 | 0 | 计划发放总量；`0` = 不限量 |
| `issued_count` | INT | 否 | 0 | 已发放数量（**冗余**，避免每次 `count coupon_grant`） |
| `used_count` | INT | 否 | 0 | 已使用数量（**冗余**） |
| `per_limit` | INT | 否 | 1 | 每人限领张数 |
| `scope_type` | VARCHAR(24) | 否 | `ALL` | 适用范围：`ALL` 全场 / `EVENT` 指定活动 / `TICKET_TYPE` 指定票种 |
| `scope_ids` | VARCHAR(512) | 是 | NULL | 适用范围 ID 列表（**逗号分隔**，对应 `scope_type`） |
| `valid_start_time` | DATETIME | 是 | NULL | 有效期开始；为空表示自发放起即时生效 |
| `valid_end_time` | DATETIME | 是 | NULL | 有效期结束；为空表示长期有效 |
| `status` | VARCHAR(16) | 否 | `DISABLED` | 状态：`ENABLED` 启用 / `DISABLED` 停用。**新建默认停用，避免误发** |
| `remark` | VARCHAR(255) | 是 | NULL | 备注 |
| `version` | BIGINT | 否 | 0 | 乐观锁 |
| 【审计字段】 | — | — | — | 同通用约定（本表审计列为 `DATETIME(3)` 毫秒精度，与 V11 迁移一致） |

**约束**：逻辑外键无（模板表为父表）；索引 `idx_coupon_name`、`idx_coupon_status`（`status`, `valid_end_time`）、`idx_coupon_type`（`coupon_type`, `status`）。

---

#### 5.7.11 `coupon_grant`（优惠券发放记录）

> **来源**：Flyway `V11`（`schema.sql:1213`）。**2026-10-01 补登记**。
> **每行 = 发给某个用户的一张券**（与 `coupon` 模板分离）。
> **幂等口径**：`grant_no` 由业务层按「发放类型 + 券 ID + 批次号 + 用户 ID」**确定性拼出**，`uk_coupon_grant_no` 兜底；重复提交只会命中唯一键冲突并被业务层转成「已发放，跳过」。
> **唯一写入方为「双方见约束」**：管理端定向 / 批量发放；C 端 P1 的 `API-C-107` 兑换码兑换时亦写入。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键，雪花 ID |
| `grant_no` | VARCHAR(64) | 否 | — | **发放流水号（幂等键）**，业务层确定性生成；全局唯一 |
| `coupon_id` | BIGINT UNSIGNED | 否 | — | 优惠券模板 `coupon.id` |
| `coupon_name` | VARCHAR(128) | 是 | NULL | 券名称**快照**（模板改名后仍可追溯） |
| `user_id` | BIGINT UNSIGNED | 是 | NULL | 领取用户 `user.id`；批量预生成未发放时为空 |
| `batch_no` | VARCHAR(40) | 是 | NULL | 批量发放批次号（**定向发放为空**） |
| `grant_type` | VARCHAR(16) | 否 | `TARGETED` | 发放方式：`TARGETED` 定向 / `BATCH` 批量 / `REDEEM` 兑换码兑换 |
| `grant_amount` | INT | 是 | NULL | 本张券的优惠额度**快照**（分；`DISCOUNT` 券存折算上限） |
| `status` | VARCHAR(16) | 否 | `UNUSED` | 状态：`UNUSED` 未使用 / `USED` 已使用 / `VOIDED` 已作废 / `EXPIRED` 已过期 |
| `grant_time` | DATETIME | 是 | NULL | 发放时间 |
| `used_time` | DATETIME | 是 | NULL | 使用时间（`status = USED` 时非空） |
| `order_id` | BIGINT UNSIGNED | 是 | NULL | 核销该券的订单 `order`.id（**`order` 是 MySQL 保留字，写 SQL 必须加反引号**） |
| `used_amount` | INT | 是 | NULL | 实际抵扣金额（分） |
| `operator_id` | BIGINT UNSIGNED | 是 | NULL | 发放操作人 `admin_user.id`（C 端兑换时为空） |
| `remark` | VARCHAR(255) | 是 | NULL | 备注（批量发放时记录活动 / 用途） |
| `version` | BIGINT | 否 | 0 | 乐观锁 |
| 【审计字段】 | — | — | — | 同通用约定 |

**约束**：逻辑外键 `coupon_id → coupon.id`、`user_id → user.id`、`order_id → order.id`、`operator_id → admin_user.id`（均不建物理外键，见 §5.8.2）；索引 `uk_coupon_grant_no`（唯一）、`idx_coupon_grant_coupon`（`coupon_id`, `status`）、`idx_coupon_grant_user`（`user_id`, `status`）、`idx_coupon_grant_batch`、`idx_coupon_grant_time`。

---

#### 5.7.12 `redeem_code`（兑换码）

> **来源**：Flyway `V11`（`schema.sql:1250`）。**2026-10-01 补登记**。
> **批次与码同表，批次字段冗余**：契约 `MKT-06` 要批次列表、`MKT-07/08/09` 操作码，故采用「**每张码一行 + 批次字段冗余**」，批次列表由 service 层 `GROUP BY batch_no` 聚合。
> `code` 由业务层用**安全随机**生成，`uk_redeem_code` 兜底唯一（不可猜测）。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键，雪花 ID |
| `batch_no` | VARCHAR(40) | 否 | — | 批次号（`RC` + 时间戳 + 随机） |
| `batch_name` | VARCHAR(128) | 否 | — | 批次名称（如「2026 元旦活动兑换码」） |
| `code` | VARCHAR(32) | 否 | — | 兑换码（**安全随机，不可猜测**）；全局唯一 |
| `coupon_id` | BIGINT UNSIGNED | 是 | NULL | 关联优惠券模板 `coupon.id`；**为空表示仅兑换权益、无券** |
| `coupon_name` | VARCHAR(128) | 是 | NULL | 券名称快照 |
| `status` | VARCHAR(16) | 否 | `UNUSED` | 状态：`UNUSED` 未使用 / `USED` 已使用 / `VOIDED` 已作废 |
| `used_user_id` | BIGINT UNSIGNED | 是 | NULL | 使用人 `user.id` |
| `used_time` | DATETIME | 是 | NULL | 使用时间 |
| `order_id` | BIGINT UNSIGNED | 是 | NULL | 使用订单 `order`.id（保留字，写 SQL 加反引号） |
| `valid_start_time` | DATETIME | 是 | NULL | 有效期开始 |
| `valid_end_time` | DATETIME | 是 | NULL | 有效期结束 |
| `operator_id` | BIGINT UNSIGNED | 是 | NULL | 生成 / 作废操作人 `admin_user.id` |
| `remark` | VARCHAR(255) | 是 | NULL | 备注 |
| `version` | BIGINT | 否 | 0 | 乐观锁 |
| 【审计字段】 | — | — | — | 同通用约定 |

**约束**：逻辑外键 `coupon_id → coupon.id`、`used_user_id → user.id`（不建物理外键）；索引 `uk_redeem_code`（唯一）、`idx_redeem_batch`（`batch_no`, `status`）、`idx_redeem_status`（`status`, `valid_end_time`）、`idx_redeem_coupon`。
**已知设计缺口（非实现缺口）**：`MKT-09` 兑换码作废的**单码粒度不可达** —— `MKT-06` 只返回批次聚合、无单码 `id`，前端无从定位单码；`PUT /redeem-codes/{id}/invalid` 源码已实现（`MarketingController.java:200`）。**属设计口径问题，需产品先定「按批次列单码」还是「按 `batchNo` 整批作废」**，见 `IMPLEMENTATION-GAP-AUDIT.md` §3.4 第 2 项。

---

#### 5.7.13 `notice`（公告）

> **来源**：Flyway `V11`（`schema.sql:1283`）。**2026-10-01 补登记**。
> 公告需要**生效时段 / 置顶 / 草稿-发布态 / 按活动投放**，属**列表实体语义**而非配置项语义，故单独建表，与 `cms_config`（键值对配置）**互不干扰**。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键，雪花 ID |
| `title` | VARCHAR(128) | 否 | — | 公告标题 |
| `notice_type` | VARCHAR(24) | 否 | `SITE` | 公告类型：`SITE` 全站公告 / `HOME` 首页弹窗 / `EVENT` 活动公告 |
| `content` | MEDIUMTEXT | 是 | NULL | 公告正文（**富文本 HTML**） |
| `event_id` | BIGINT UNSIGNED | 是 | NULL | 关联活动 `event.id`（**`notice_type = EVENT` 时必填**） |
| `start_time` | DATETIME | 是 | NULL | 生效开始时间；为空表示立即生效 |
| `end_time` | DATETIME | 是 | NULL | 生效结束时间；为空表示长期有效 |
| `is_top` | TINYINT(1) | 否 | 0 | 是否置顶：0 否 / 1 是 |
| `sort` | INT | 否 | 0 | 排序（**升序，置顶项优先**） |
| `status` | VARCHAR(16) | 否 | `DRAFT` | 状态：`DRAFT` 草稿 / `PUBLISHED` 已发布 / `OFFLINE` 已下线 |
| `publish_time` | DATETIME | 是 | NULL | 发布时间（`status = PUBLISHED` 时写入） |
| `publisher_id` | BIGINT UNSIGNED | 是 | NULL | 发布人 `admin_user.id` |
| `remark` | VARCHAR(255) | 是 | NULL | 备注 |
| `version` | BIGINT | 否 | 0 | 乐观锁 |
| 【审计字段】 | — | — | — | 同通用约定 |

**约束**：逻辑外键 `event_id → event.id`、`publisher_id → admin_user.id`（不建物理外键）；索引 `idx_notice_status_time`（`status`, `start_time`, `end_time`）、`idx_notice_top_sort`（`is_top`, `sort`）、`idx_notice_event`、`idx_notice_type`（`notice_type`, `status`）。

---

#### 5.7.14 `sensitive_word`（留言敏感词库）

> **来源**：Flyway `V11`（`schema.sql:1315`）。**2026-10-01 补登记**。
> **命中动作与 `message.intercept_type`（`REJECT` / `REVIEW`）保持同一口径**；管理端写入后由**应用层**负责刷新缓存，库表本身只存词与命中动作。
> 对应 `BR-MSG-001`（交易类关键词拦截）、硬约束 #3（留言板禁止交易内容）、`message.intercept_action = REJECT`（`BUSINESS-RULES.md` §10.1 第 24 项，**已裁决 2026-09-29**）。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键，雪花 ID |
| `word` | VARCHAR(64) | 否 | — | 敏感词（**全局唯一**） |
| `level` | VARCHAR(16) | 否 | `INTERCEPT` | 命中动作：`WARN` 仅提示 / `REPLACE` 替换 / `INTERCEPT` 拦截待审 / `REJECT` 拒绝发布 |
| `replacement` | VARCHAR(64) | 是 | NULL | 替换字符（**`level = REPLACE` 时生效**，如 `**`） |
| `hit_count` | INT | 否 | 0 | 累计命中次数（**冗余**，用于词库运营分析） |
| `status` | VARCHAR(16) | 否 | `ENABLED` | 状态：`ENABLED` 启用 / `DISABLED` 停用 |
| `remark` | VARCHAR(255) | 是 | NULL | 备注 |
| `version` | BIGINT | 否 | 0 | 乐观锁 |
| 【审计字段】 | — | — | — | 同通用约定 |

**约束**：无逻辑外键（词库为独立运营数据）；索引 `uk_sensitive_word`（唯一，`word`）、`idx_sensitive_word_status`（`status`, `level`）。
**注意**：C 端 `POST /api/events/{id}/messages`（`API-C-032`）发布留言前需读此表做拦截，但 **`sensitive_word` 本身对 C 端只读不可写**（走缓存，不直接暴露管理端接口）。

---

#### 5.7.15 `signup_checkin`（报名签到流水）

> **来源**：Flyway `V11`（`schema.sql:1337`）。**2026-10-01 补登记**。
> **与状态字段互补而非替代**：`signup_record` 上已有 `checked_in` / `checkin_time` 等四个「**当前状态**」字段；本表是「**签到流水**」（一次报名可**多次补签 / 撤销留痕**）。**状态字段服务高频查询，流水服务审计追溯**。
> 对应契约 `SIG-12` / `SIG-13`（`/signup/**`）。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键，雪花 ID |
| `signup_record_id` | BIGINT UNSIGNED | 否 | — | 报名记录 `signup_record.id` |
| `signup_item_id` | BIGINT UNSIGNED | 是 | NULL | 报名项目 `signup_item.id`（**冗余**，便于按项目统计） |
| `event_id` | BIGINT UNSIGNED | 是 | NULL | 活动 `event.id`（**冗余**，便于按活动统计） |
| `session_id` | BIGINT UNSIGNED | 是 | NULL | 场次 `event_session.id` |
| `user_id` | BIGINT UNSIGNED | 是 | NULL | 签到用户 `user.id` |
| `checkin_type` | VARCHAR(16) | 否 | `SELF` | 签到方式：`SELF` 自助扫码 / `ADMIN` 手工补签 / `REVOKE` 撤销签到 |
| `checkin_code` | VARCHAR(64) | 是 | NULL | 签到码（自助扫码时为签到码值） |
| `checkin_time` | DATETIME | 否 | — | 签到时间 |
| `checkin_admin_id` | BIGINT UNSIGNED | 是 | NULL | 操作人 `admin_user.id`（**手工补签 / 撤销时非空**） |
| `checkin_remark` | VARCHAR(255) | 是 | NULL | 签到备注（**手工补签必填原因，SIG-13**） |
| `status` | VARCHAR(16) | 否 | `CHECKED_IN` | 状态：`CHECKED_IN` 已签到 / `CANCELLED` 已取消 |
| `remark` | VARCHAR(255) | 是 | NULL | 备注 |
| `version` | BIGINT | 否 | 0 | 乐观锁 |
| 【审计字段】 | — | — | — | 同通用约定 |

**约束**：逻辑外键 `signup_record_id → signup_record.id`、`signup_item_id → signup_item.id`（不建物理外键）；索引 `idx_signup_checkin_record`（`signup_record_id`, `status`）、`idx_signup_checkin_item`、`idx_signup_checkin_event`、`idx_signup_checkin_user`、`idx_signup_checkin_admin`。

---

#### 5.7.16 `volunteer_profile`（志愿者档案——**V2 新增**，全局实体一人一档）

> **来源**：Flyway `V1__baseline.sql`（2026-10-13）。业务裁决 BR-VOL-001~007（2026-10-12 用户逐条确认，权威口径见 `BUSINESS-RULES.md` §4.10）。
> **全局实体**：挂 `user_id`、**无 `event_id`**，跨展会复用（「新老志愿者」）；每场活动再走「报名 + 排班」。
> **等级不落列**：0–2 次 = 新志愿者（NEW）/ ≥3 次 = 老志愿者（SENIOR），由 `attendance_count` 派生，阈值参数 `volunteer.elite_threshold`（§10.1 第 42 项）。
> **专属资格**（`exclusive_qualified`）**系统自动维护**：满阈值且无违规且在册 → 1；记违规 / 拉黑自动熄灭；不失效、不降级（唯一熄灭途径是违规与拉黑）。
> **拉黑边界（BR-VOL-007）**：`status = BLACKLISTED` 只作用于志愿者域（禁报名 / 停累计 / 资格失效），**不触达 `pass` / `order` / `ticket`** —— 购票入场完全不受影响。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键，雪花 ID |
| `user_id` | BIGINT UNSIGNED | 否 | — | 档案主人 `user.id`（**一人一档**，`uk_volunteer_profile_user` 唯一） |
| `realname_id` | BIGINT UNSIGNED | 否 | — | 建档实名 `realname.id`（取志愿者报名实名的快照来源） |
| `realname_mask` | VARCHAR(64) | 否 | — | 姓名脱敏快照 |
| `attendance_count` | INT | 否 | 0 | 累计有效出勤次数（**缓存**，由 `volunteer_attendance` 流水驱动；等级派生依据） |
| `violation_count` | INT | 否 | 0 | 违规次数（管理端手工记违规累加；>0 即资格熄灭） |
| `exclusive_qualified` | TINYINT(1) | 否 | 0 | 专属资格标识：0 未点亮 / 1 已点亮（**recalc 驱动，不手工改**） |
| `status` | VARCHAR(16) | 否 | `ACTIVE` | 档案状态：`ACTIVE` 在册 / `BLACKLISTED` 已拉黑 |
| `blacklist_reason` | VARCHAR(255) | 是 | NULL | 拉黑原因（拉黑时必填） |
| `blacklisted_at` | DATETIME | 是 | NULL | 拉黑时间 |
| `first_attendance_time` | DATETIME | 是 | NULL | 首次有效出勤时间 |
| `last_attendance_time` | DATETIME | 是 | NULL | 最近有效出勤时间 |
| `remark` | VARCHAR(255) | 是 | NULL | 备注 |
| `version` | BIGINT | 否 | 0 | 乐观锁 |
| 【审计字段】 | — | — | — | 同通用约定（`deleted` 启用；拉黑不删档仅切 status） |

**约束**：`uk_volunteer_profile_user`（`user_id`）→ 一人一档（并发建档靠该键 DuplicateKey 兜底）；索引 `idx_vp_status`（`status`, `exclusive_qualified`）。逻辑外键 `user_id → user.id`、`realname_id → realname.id`（不建物理外键）。

---

#### 5.7.17 `volunteer_attendance`（志愿者有效出勤流水——**V2 新增**，仅追加）

> **来源**：Flyway `V1__baseline.sql`。**不启用逻辑删除**（与 `verify_record` 同范式，无 `updated_at` / `version` / `deleted`）。
> **有效出勤口径（BR-VOL-003）**：报名审核通过（`signup_record.status = APPROVED`）**且**现场签到成功；写入挂点 = 两个签到事务尾部（C 端自助 `CHECKIN_SELF` / 管理端补签 `CHECKIN_MANUAL`），且 `signup_item.category = VOLUNTEER` 才记。

| 字段名 | 类型 | 允许空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT UNSIGNED | 否 | — | 主键，雪花 ID |
| `signup_record_id` | BIGINT UNSIGNED | 否 | — | 报名记录 `signup_record.id`（**幂等锚点**：`uk_volunteer_attendance_record`，一次报名至多记一次出勤） |
| `user_id` | BIGINT UNSIGNED | 否 | — | 志愿者 `user.id` |
| `event_id` | BIGINT UNSIGNED | 否 | — | 活动 `event.id` |
| `signup_item_id` | BIGINT UNSIGNED | 否 | — | 报名项目 `signup_item.id`（`category = VOLUNTEER`） |
| `attended_at` | DATETIME | 否 | — | 签到成功时刻 |
| `source` | VARCHAR(16) | 否 | — | 出勤来源：`CHECKIN_SELF` C 端自助 / `CHECKIN_MANUAL` 管理端补签 |
| `created_at` | DATETIME | 否 | `CURRENT_TIMESTAMP` | 创建时间（仅追加） |
| `created_by` | BIGINT UNSIGNED | 是 | NULL | 创建人（自助签到 = 本人 `user.id` / 补签 = `admin_user.id`） |

**约束**：`uk_volunteer_attendance_record`（`signup_record_id`）；索引 `idx_va_user`（`user_id`, `attended_at`）、`idx_va_event`（`event_id`）。逻辑外键 `signup_record_id → signup_record.id`、`user_id → user.id`、`event_id → event.id`、`signup_item_id → signup_item.id`（不建物理外键）。

---

## 5.8 逻辑外键清单

> 本项目**有意不建物理外键**（决策与理由见 8.2 节）。物理外键缺失后，关系仅靠 ER 图表达无法校验，故此处把逻辑外键**显式化**为可逐行核对的清单。
> **本节是逻辑外键的唯一权威口径**；8.2 节的 `fk_` 代码块是其子集速查表，新增关系须**两处同步**。
> 「对应索引」列取自**第 7 章索引设计**；标注「无」者表示第 7 章未建索引（属文档内部待收敛项，**不在 `V1__baseline.sql` 中擅自补建**，详见 `V1__baseline.sql` 末尾「逻辑外键索引说明」）。
> 「约束与级联策略」列统一约定：**父表逻辑删除一律不级联到子表**（`deleted = 1` 仅影响父行自身可见性），子表数据的处置由业务层显式处理；删除父表业务数据的前置校验逐行写明。

### 5.8.1 ER 图覆盖的逻辑外键（60 行，完整覆盖第 3 章 ER 图全部 45 条关系）

| # | 子表.字段 | → 父表.字段 | 关联语义 | 基数 | 对应索引（来自 §7） | 约束与级联策略 |
|---|---|---|---|---|---|---|
| 1 | `realname.user_id` | `user.id` | 实名归属用户 | 1:N | `uk_realname_user_id_card`（`user_id`, `id_card_hash`, `deleted`） | **非空、必填**；父表软删**不级联**，子行保留（敏感数据走独立脱敏/清理流程）；删除用户前置校验：存在 `verify_status = VERIFIED` 的实名且已产生订单/票券时**禁止删除**，仅可置 `user.status = BANNED` |
| 2 | `cart.user_id` | `user.id` | 购物车归属用户 | 1:N | `uk_cart_user_event`（`user_id`, `event_id`） | **非空**；不级联；购物车为会话型数据，由 30 天未变更清理任务软删，不随用户软删 |
| 3 | `cart.event_id` | `event.id` | 购物车所属活动 | 1:N | `uk_cart_user_event`（`user_id`, `event_id`） | **非空**；不级联；加购时校验 `event.status = ON_SALE`，活动下架时明细批量置 `INVALID` |
| 4 | `order.user_id` | `user.id` | 下单用户 | 1:N | `idx_order_user_status`（`user_id`, `status`, `created_at`） | **非空**；不级联；订单为财务凭证**永不物理删除**；注销用户前置校验：存在非 `CLOSED` 订单时**禁止注销** |
| 5 | `ticket.user_id` | `user.id` | 当前持有人 | 1:N | `idx_ticket_user_status`（`user_id`, `status`, `created_at`） | **非空**；不级联；转让成功时回填新持有人，原持有人不再可见 |
| 6 | `signup_record.user_id` | `user.id` | 报名用户 | 1:N | `idx_sr_user_status`（`user_id`, `status`, `created_at`） | **非空**；不级联；报名记录保留用于统计与签到 |
| 7 | `message.user_id` | `user.id` | 发布用户 | 1:N | `idx_msg_user`（`user_id`, `created_at`） | **非空**；不级联；用户封禁后其留言由审核动作置 `HIDDEN`，不自动删除 |
| 8 | `message_report.reporter_user_id` | `user.id` | 举报人 | 1:N | `uk_message_report_user`（`message_id`, `reporter_user_id`, `deleted`） | **非空**；与 `message_id` **联合唯一**（同用户对同留言仅举报一次）；不级联 |
| 9 | `pass.user_id` | `user.id` | 通行证持有人 | 1:N | `idx_pass_user_status`（`user_id`, `status`） | **非空**；不级联；通行证**不可转让**，持有人终身不变（D4） |
| 10 | `pass_apply.user_id` | `user.id` | 申请人 | 1:N | `idx_pa_user_type_event`（`user_id`, `pass_type`, `event_id`） | **非空**；不级联；同活动同类型重复申请由应用层校验（该索引**非唯一**） |
| 11 | `transfer_record.from_user_id` | `user.id` | 转让发起人 | 1:N | `idx_transfer_from_user`（`from_user_id`, `status`） | **非空**；不级联 |
| 12 | `transfer_record.to_user_id` | `user.id` | 转让接收人（领取后回填） | 1:N | 无（`idx_transfer_from_user` 仅覆盖 `from_user_id`） | **可空**；领取成功后回填并在同一事务改 `ticket.user_id`；不级联 |
| 13 | `ticket.realname_id` | `realname.id` | 持票人实名，一票一证一对一（核销前置） | 1:N | `idx_ticket_realname`（`realname_id`） | **非空、必填（一票一证，一对一绑定）**；不级联；转让时按接收人实名重新绑定 |
| 14 | `event_session.event_id` | `event.id` | 场次归属活动 | 1:N | `uk_event_session_date` / `idx_session_event_status` | **非空**；不级联；**删除活动前置校验**：已产生订单或已出票券时**不可删除，仅可置 `OFF_SHELF`**；**删除场次前置校验**：已绑票种且 `sold_stock > 0` 时不可删，仅可置 `DISABLED` |
| 15 | `ticket_type.event_id` | `event.id` | 票种归属活动 | 1:N | `uk_ticket_type_name` / `idx_tt_event_status_sort` | **非空**；不级联；活动下架时票种由定时任务/人工置 `OFF_SHELF`，不删除 |
| 16 | `ticket_type.session_id` | `event_session.id` | 票种绑定场次（NULL = 通用票） | 1:N | `uk_ticket_type_name` / `idx_tt_session` | **可空**；与 `session_bind_type` 空值语义一致（`EVENT_WIDE` ⇔ NULL）；场次停用不级联 |
| 17 | `banner.event_id` | `event.id` | 推广位关联活动（冗余） | 1:N | 无（§7 未建索引） | **可空**（仅 `jump_type = EVENT` 时冗余）；不级联；活动下架时 Banner 由运营主动置 `OFFLINE` |
| 18 | `order.event_id` | `event.id` | 成交活动 | 1:N | `idx_order_event_pay_time`（`event_id`, `pay_time`, `status`） | **非空**；不级联；订单仅属单活动，多活动需拆单 |
| 19 | `message.event_id` | `event.id` | 留言归属活动 | 1:N | `idx_msg_event_status_top`（`event_id`, `status`, `is_top`, `created_at`） | **非空**；不级联 |
| 20 | `signup_item.event_id` | `event.id` | 报名项目归属活动 | 1:N | `idx_si_event_status`（`event_id`, `status`, `sort`） | **非空**；不级联；**删除活动前置校验**：项目下存在 `APPROVED` 报名记录时不可删除 |
| 21 | `signup_record.event_id` | `event.id` | 报名归属活动（冗余） | 1:N | `idx_sr_event`（`event_id`, `status`） | **非空**；不级联 |
| 22 | `pass.event_id` | `event.id` | 通行证绑定活动 | 1:N | `idx_pass_type_event`（`type`, `event_id`, `status`） | **非空**；不级联 |
| 23 | `pass_apply.event_id` | `event.id` | 申请活动 | 1:N | `idx_pa_user_type_event`（`user_id`, `pass_type`, `event_id`） | **非空**；不级联 |
| 24 | `dict_data.dict_type_id` | `dict_type.id` | 字典项归属字典类型 | 1:N | `idx_dict_data_type_sort`（`dict_type_id`, `status`, `sort`） | **非空**；不级联；**删除字典类型前置校验**：存在 `is_system = 1` 的字典项时禁止删除；字典类型 `is_system = 1` 时**不可删除**（ADM-A07） |
| 25 | `ticket.event_id` | `event.id` | 票券活动 | 1:N | `idx_ticket_event_session_status`（`event_id`, `session_id`, `status`） | **非空**；不级联 |
| 26 | `ticket.session_id` | `event_session.id` | 票券场次（通用票为空） | 1:N | `idx_ticket_event_session_status`（`event_id`, `session_id`, `status`） | **可空**；不级联；核销时按 `event_session.checkin_rule` 校验场次 |
| 27 | `ticket.ticket_type_id` | `ticket_type.id` | 出票票种 | 1:N | 无（§7 未建索引） | **非空**；不级联；票种软删不级联，已出票券保留快照 `ticket_type_name` / `entry_limit` |
| 28 | `cart_item.ticket_type_id` | `ticket_type.id` | 加购票种 | 1:N | `uk_cart_item`（`cart_id`, `ticket_type_id`, `session_id`, `deleted`） | **非空**；与 `cart_id` + `session_id` + `deleted` **联合唯一**（重复加购走数量累加）；不级联；票种停售/售罄时明细置 `INVALID` |
| 29 | `stock_adjust_log.ticket_type_id` | `ticket_type.id` | 库存流水票种 | 1:N | `idx_stocklog_tt_time`（`ticket_type_id`, `operate_time`） | **非空**；不级联；本表**仅追加不可删**，票种删除后流水仍保留 |
| 30 | `cart_item.cart_id` | `cart.id` | 明细归属购物车 | 1:N | `uk_cart_item`（`cart_id`, `ticket_type_id`, `session_id`, `deleted`） | **非空**；**唯一允许的级联软删场景**：购物车软删时其明细同步软删（业务层显式处理，非 DB 级联） |
| 31 | `cart_item.event_id` | `event.id` | 明细活动 | 1:N | 无（§7 未建索引） | **非空**（冗余，免回表）；不级联 |
| 32 | `cart_item.session_id` | `event_session.id` | 明细场次（通用票为空） | 1:N | `uk_cart_item`（`cart_id`, `ticket_type_id`, `session_id`, `deleted`） | **可空**；不级联 |
| 33 | `order_item.order_id` | `order.id` | 明细归属订单 | 1:N | `idx_oi_order`（`order_id`） | **非空**；订单软删时明细同步软删（业务层处理）；订单**不可物理删除**（财务凭证） |
| 34 | `payment_record.order_id` | `order.id` | 支付流水归属订单 | 1:N | `idx_pay_order`（`order_id`） | **非空**；不级联；`out_trade_no` **唯一**、`transaction_id` **唯一**（回调幂等键，约束 C5） |
| 35 | `refund_apply.order_id` | `order.id` | 退款申请归属订单 | 1:N | `idx_refund_order`（`order_id`） | **非空**；不级联；同一订单存在处理中申请时不允许再次申请（应用层 + `biz:lock:refund:review:{refundId}`） |
| 36 | `ticket.order_id` | `order.id` | 票券来源订单 | 1:N | `idx_ticket_order`（`order_id`） | **非空**；不级联 |
| 37 | `ticket.order_item_id` | `order_item.id` | 票券来源订单明细 | 1:N | 无（§7 未建索引） | **非空**；不级联；出票数校验 `order_item.ticket_count <= order_item.quantity` |
| 38 | `verify_record.ticket_id` | `ticket.id` | 核销记录归属票券 | 1:N | `uk_verify_ticket_seq`（`ticket_id`, `entry_seq`） | **非空**；不级联；本表**仅追加**，撤销核销以新增撤销字段表达（不删原记录）；（`ticket_id`, `entry_seq`）**联合唯一**防重复落库 |
| 39 | `transfer_record.ticket_id` | `ticket.id` | 转让记录归属票券 | 1:N | `idx_transfer_ticket`（`ticket_id`） | **非空**（本表仅承载票券转让，无类型字段）；不级联；同一票券同时仅允许一条 `PENDING` 转让（约束 C20） |
| 40 | `pass.pass_apply_id` | `pass_apply.id` | 申请审核通过生成通行证 | **1:1** | `uk_pass_apply`（`pass_apply_id`，**唯一**） | **可空**（非申请来源的通行证为空）；**强制唯一**，一个申请最多生成一张通行证；不级联 |
| 41 | `transfer_record.event_id` | `event.id` | 转让活动 | 1:N | 无（§7 未建索引） | **非空**；不级联 |
| 42 | `verify_record.event_id` | `event.id` | 核销活动 | 1:N | `idx_verify_event_session`（`event_id`, `session_id`, `verify_time`） | **非空**；不级联 |
| 43 | `verify_record.session_id` | `event_session.id` | 核销场次 | 1:N | `idx_verify_event_session`（`event_id`, `session_id`, `verify_time`） | **可空**（通用票核销时为空）；不级联 |
| 44 | `stock_adjust_log.event_id` | `event.id` | 库存流水活动（冗余） | 1:N | `idx_stocklog_event_time`（`event_id`, `operate_time`） | **非空**；不级联；仅追加 |
| 45 | `stock_adjust_log.session_id` | `event_session.id` | 库存流水场次 | 1:N | 无（§7 未建索引） | **可空**；不级联；仅追加 |
| 46 | `stock_adjust_log.related_order_id` | `order.id` | 库存流水关联订单 | 1:N | `idx_stocklog_order`（`related_order_id`） | **可空**（手动调整来源为空）；不级联；仅追加 |
| 47 | `signup_record.signup_item_id` | `signup_item.id` | 报名记录归属项目 | 1:N | `idx_sr_item_status` / `idx_sr_checkin` | **非空**；不级联；**删除报名项目前置校验**：存在非 `REJECTED` 报名记录时**不可删除，仅可置 `CLOSED`** |
| 48 | `signup_material.signup_record_id` | `signup_record.id` | 材料归属报名记录 | 1:N | `idx_sm_record`（`signup_record_id`） | **非空**；不级联；报名记录软删时材料同步软删（业务层显式处理） |
| 49 | `message_report.message_id` | `message.id` | 举报归属留言 | 1:N | `uk_message_report_user` / `idx_mr_message` | **非空**；不级联；留言隐藏/删除**不级联**举报单，举报单独立处置留痕 |
| 50 | `message_report.event_id` | `event.id` | 举报活动（冗余） | 1:N | 无（§7 未建索引） | **非空**；不级联 |
| 51 | `admin_user_role.admin_user_id` | `admin_user.id` | 管理员被分配角色 | 1:N | `uk_admin_user_role`（`admin_user_id`, `role_id`） | **非空**；与 `role_id` **联合唯一**；不级联；**删除管理员前置校验**：先解除全部角色关联；`is_super = 1` 的账号**不可删除**（ADM-A03） |
| 52 | `admin_user_role.role_id` | `admin_role.id` | 角色分配给管理员 | 1:N | `uk_admin_user_role` / `idx_user_role_role`（`role_id`） | **非空**；不级联；**删除角色前置校验**：先解除全部管理员关联（ADM-A03） |
| 53 | `admin_role_menu.role_id` | `admin_role.id` | 角色绑定菜单 | 1:N | `uk_role_menu`（`role_id`, `menu_id`） | **非空**；与 `menu_id` **联合唯一**；不级联；删除角色时**同步物理删除**其授权行（关联表无逻辑删除字段，业务层处理） |
| 54 | `admin_role_menu.menu_id` | `admin_menu.id` | 菜单被角色绑定 | 1:N | `uk_role_menu` / `idx_role_menu_menu`（`menu_id`） | **非空**；不级联；**删除菜单前置校验**：先解除全部角色授权 |
| 55 | `admin_operation_log.admin_user_id` | `admin_user.id` | 操作人 | 1:N | `idx_oplog_admin_time`（`admin_user_id`, `operate_time`） | **非空**；**永不级联删除**（审计留痕，按月归档不删，合规要求 ≥ 6 个月） |
| 56 | `admin_login_log.admin_user_id` | `admin_user.id` | 登录记录归属管理员 | 1:N | `idx_loginlog_username_time`（`username`, `login_time`） | **可空**（账号不存在时为空）；**永不级联删除**；审计留痕 |
| 57 | `verify_record.verify_admin_id` | `admin_user.id` | 核销人 | 1:N | `idx_verify_admin`（`verify_admin_id`, `verify_time`） | **非空**；不级联；同时存快照 `verify_admin_name`，管理员改名不影响历史 |
| 58 | `refund_apply.first_reviewer_id` | `admin_user.id` | 初审人 | 1:N | `idx_refund_reviewer`（`first_reviewer_id`, `final_reviewer_id`） | **可空**（未初审）；不级联；两级审批人**不可为同一人**（`first_reviewer_id <> final_reviewer_id`，应用层校验） |
| 59 | `refund_apply.final_reviewer_id` | `admin_user.id` | 复核人 | 1:N | `idx_refund_reviewer`（`first_reviewer_id`, `final_reviewer_id`） | **可空**（未复核）；不级联；复核权限与初审权限须为不同角色（D6） |
| 60 | `stock_adjust_log.operator_id` | `admin_user.id` | 库存调整操作人 | 1:N | 无（§7 未建索引） | **可空**（`source = SYSTEM` 等系统来源为空）；不级联；同时存快照 `operator_name` |

> **注 1（行数 vs 关系数）**：上表共 **60 行**，覆盖第 3 章 ER 图 **45 条关系**。行数多于关系数的原因有二：① 一条关系含多个外键字段时拆分多行（如 `admin_user → refund_apply` 拆为初审人 / 复核人两行）；② 同一父子的冗余外键字段一并列出（如 `cart.event_id`、`ticket.event_id`、`verify_record.session_id`、`stock_adjust_log.related_order_id` 等）。
>
> **注 2（关系条数演变）**：任务书称 ER 图有 39 条关系，实际清点原图为 **45 条**；上一轮为补齐「实体数 = 33」新增 `dict_type ||--o{ dict_data` 与 `cms_config` / `dict_type` / `dict_data` 三个字段块，曾达 46 条关系；**本轮裁决 3 已删除 `realname ||--o{ order : "下单实名"`**（门票实名下沉到票级），故现为 **45 条关系、33 个实体**。

### 5.8.2 补充：ER 图未绘制的逻辑外键（冗余字段与操作人字段）

> 下列字段在业务语义上同样是逻辑外键，但为避免 ER 图连线过度密集而未绘制（多为**冗余字段**或**审核/操作人字段**）。约束口径与 5.8.1 一致。

| # | 子表.字段 | → 父表.字段 | 关联语义 | 基数 | 对应索引（来自 §7） | 约束与级联策略 |
|---|---|---|---|---|---|---|
| S1 | `admin_menu.parent_id` | `admin_menu.id` | 菜单自引用（0 = 根节点） | 1:N（自引用） | `idx_admin_menu_parent_sort`（`parent_id`, `sort`） | **非空，默认 0**（非外键约束，0 为哨兵值）；不级联；**删除父菜单前置校验**：存在子菜单时不可删除；自引用**不建物理外键**，由业务层防环 |
| S2 | `order_item.user_id` | `user.id` | 明细用户（冗余） | 1:N | 无（§7 未建索引） | **非空**；不级联；冗余字段，与 `order.user_id` 由应用层保证一致 |
| S3 | `payment_record.user_id` | `user.id` | 支付用户 | 1:N | 无（§7 未建索引） | **非空**；不级联 |
| S4 | `cart_item.user_id` | `user.id` | 明细用户（冗余，越权校验） | 1:N | `idx_cart_item_user`（`user_id`） | **非空**；不级联 |
| S5 | `verify_record.user_id` | `user.id` | 核销时持票人 | 1:N | 无（§7 未建索引） | **非空**；不级联；核销时刻的持有人快照 |
| S6 | `signup_material.user_id` | `user.id` | 上传用户（冗余） | 1:N | `idx_sm_user`（`user_id`） | **非空**；不级联 |
| S7 | `signup_record.realname_id` | `realname.id` | 报名实名（项目要求实名时必填） | 1:N | 无（§7 未建索引） | **可空**（由 `signup_item.require_realname` 决定，要求实名时应用层强制非空）；不级联 |
| S8 | `signup_record.auditor_id` | `admin_user.id` | 报名审核人 | 1:N | 无（§7 未建索引） | **可空**（未审核）；不级联；同时存快照 `auditor_name` |
| S9 | `signup_record.checkin_admin_id` | `admin_user.id` | 签到操作人（手工补签） | 1:N | 无（§7 未建索引） | **可空**（`checkin_type = SELF` 时为空）；不级联 |
| S10 | `pass_apply.realname_id` | `realname.id` | 申请实名 | 1:N | 无（§7 未建索引） | **非空**（实名前置 D2）；不级联 |
| S11 | `pass_apply.auditor_id` | `admin_user.id` | 通行证资质审核人 | 1:N | 无（§7 未建索引） | **可空**（待审核）；不级联；同时存快照 `auditor_name` |
| S12 | `pass.realname_id` | `realname.id` | 通行证绑定实名 | 1:N | 无（§7 未建索引） | **非空**（实名前置 D2）；不级联 |
| S13 | `pass.last_verify_admin_id` | `admin_user.id` | 最近核验人 | 1:N | 无（§7 未建索引） | **可空**（未核验）；不级联 |
| S14 | `transfer_record.from_realname_id` | `realname.id` | 发起人实名 | 1:N | 无（§7 未建索引） | **非空**（转让需实名）；不级联 |
| S15 | `transfer_record.to_realname_id` | `realname.id` | 接收人实名（领取后回填） | 1:N | 无（§7 未建索引） | **可空**；领取成功后回填并同步 `ticket.realname_id`；不级联 |
| S16 | `ticket.void_admin_id` | `admin_user.id` | 票券作废操作人 | 1:N | 无（§7 未建索引） | **可空**（`void_reason = REFUND` 时为空，由退款流程触发）；不级联 |
| S17 | `message.auditor_id` | `admin_user.id` | 留言审核人 | 1:N | 无（§7 未建索引） | **可空**（待审核）；不级联 |
| S18 | `message.reply_admin_id` | `admin_user.id` | 官方回复人 | 1:N | 无（§7 未建索引） | **可空**（未回复）；不级联 |
| S19 | `message_report.handler_id` | `admin_user.id` | 举报处理人 | 1:N | 无（§7 未建索引） | **可空**（待处理）；不级联；同时存快照 `handler_name` |
| S20 | `verify_record.revoke_admin_id` | `admin_user.id` | 撤销核销操作人 | 1:N | 无（§7 未建索引） | **可空**（未撤销）；不级联；需 `adm:verify:revoke` 权限；同时存快照 `revoke_admin_name` |
| S21 | `pass_apply.pass_id` | `pass.id` | 申请生成的通行证反向引用 | 1:1 | 无（§7 未建索引） | **可空**（未通过审核）；与 `pass.pass_apply_id` **互为反向引用**（5.8.1 第 40 行），唯一性由 `pass.pass_apply_id` 侧 `uk_pass_apply` 保证，**本侧不另建唯一键**；不级联 |
| S22 | `export_task.operator_id` | `admin_user.id` | 导出任务操作人（水印来源） | 1:N | `idx_export_task_operator`（`operator_id`, `created_at`） | **非空**；不级联；同时存快照 `operator_name` |
| S23 | `coupon_grant.coupon_id` | `coupon.id` | 发放记录所属券模板 | 1:N | `idx_coupon_grant_coupon`（`coupon_id`, `status`） | **非空**；不级联；模板改名 / 改面额后**发放记录以自身快照为准**（`coupon_name` / `grant_amount`），不改写历史行 |
| S24 | `coupon_grant.user_id` | `user.id` | 领券用户 | 1:N | `idx_coupon_grant_user`（`user_id`, `status`） | **可空**（批量预生成未发放时为空）；不级联；**用户软删不回溯清空券记录** |
| S25 | `coupon_grant.order_id` | `order.id` | 核销该券的订单（保留字，SQL 须加反引号） | 1:N | 无（§7 未建索引） | **可空**（未核销）；不级联；订单退款 / 关闭**不自动作废已发放的券**（需运营显式处置） |
| S26 | `coupon_grant.operator_id` | `admin_user.id` | 发放操作人 | 1:N | 无（§7 未建索引） | **可空**（C 端兑换码兑换时为空）；不级联 |
| S27 | `redeem_code.coupon_id` | `coupon.id` | 兑换码关联的券模板 | 1:N | `idx_redeem_coupon`（`coupon_id`） | **可空**（**仅兑换权益、无券时为空**）；不级联 |
| S28 | `redeem_code.used_user_id` | `user.id` | 兑换码使用人 | 1:N | 无（§7 未建索引） | **可空**（未使用）；不级联 |
| S29 | `notice.event_id` | `event.id` | 活动公告关联的活动 | 1:N | `idx_notice_event`（`event_id`） | **可空**（`notice_type ≠ EVENT` 时为空，**应用层在 `EVENT` 时强制非空**）；不级联；**活动软删后公告不级联隐藏**，由运营显式下线 |
| S30 | `notice.publisher_id` | `admin_user.id` | 公告发布人 | 1:N | 无（§7 未建索引） | **可空**；不级联 |
| S31 | `signup_checkin.signup_record_id` | `signup_record.id` | 签到流水所属报名记录 | 1:N | `idx_signup_checkin_record`（`signup_record_id`, `status`） | **非空**；不级联；**允许一条报名多条流水**（补签 / 撤销各一行），与 `signup_record.checked_in` 当前状态字段互补 |
| S32 | `signup_checkin.signup_item_id` | `signup_item.id` | 报名项目（冗余） | 1:N | `idx_signup_checkin_item`（`signup_item_id`, `checkin_time`） | **可空**（冗余）；不级联 |
| S33 | `signup_checkin.checkin_admin_id` | `admin_user.id` | 手工补签 / 撤销操作人 | 1:N | `idx_signup_checkin_admin`（`checkin_admin_id`） | **可空**（`checkin_type = SELF` 时为空）；不级联；需 `adm:signup:checkin` 权限 |

> **本节行数自 2026-10-01 起由 21 行增至 33 行**（新增 S22~S33，对应 §5.7.9~§5.7.15 的 7 张 V10/V11 增补表）。ER 图（第 3 章）为 V1 基线，**未绘制这 7 张新表**；其关系一律以本节为权威口径。

### 5.8.3 级联策略总原则

1. **一律不建物理外键**，`ON DELETE CASCADE` / `ON UPDATE CASCADE` **全部禁止**（8.2 节）。
2. **父表逻辑删除不级联**：`deleted = 1` 只影响父行自身的可见性；子表是否同步软删由业务层按上表逐行约定执行，仅 `cart → cart_item`、`order → order_item`、`signup_record → signup_material`、`admin_role → admin_role_menu` 四处允许「同步处置」。
3. **财务与审计类子表永不删除**：`order` / `order_item` / `payment_record` / `refund_apply` / `verify_record` / `admin_operation_log` / `admin_login_log` / `stock_adjust_log` 仅追加或软删，**不做物理删除**。
4. **删除前置校验**（父表为配置/活动类时必做）：`event` / `event_session` / `ticket_type` / `signup_item` / `admin_role` / `admin_menu` / `admin_user` / `dict_type` 删除前必须校验子表引用；存在业务数据（订单/票券/报名/授权）时**一律禁止删除，改为停用**（置 `status` 为停用态）。
5. **孤儿数据巡检**：按上表逐行跑一致性巡检 SQL（子表外键字段 `NOT IN (SELECT id FROM 父表 WHERE deleted = 0)`），频率建议每周一次，结果进管理端运维看板。

---

## 6. 枚举字典

> 存储形式统一为 `VARCHAR` 字符串枚举（见第 2 章说明）；下表为**唯一权威定义**。
>
> ⚠️ **2026-10-13 字典实装：本表已由 `V1__baseline.sql` 全量落地**（64 组 / 231 项，
> 此前生产只种了 `pass_type` 一组，前端另有两份硬编码兜底表且已实测到文案漂移）。
> **2026-10-20 增补（V6）**：后续经运行时迁移，`banner_position` 收敛为仅 `HOME_TOP`
> （删 2 项 → 库内实取值 235 项 / 67 组）；本表枚举行随库同步收敛。
> 本表与下列三处**必须同步**，任一处不同步都会在用户眼前表现为文案不一致：
> <ol>
>   <li>本表（文档口径）；</li>
>   <li>`manzhan-common/.../db/migration/V1__baseline.sql`（入库内容，
>       由 `DictSeedConsistencyTest` 在构建期守）；</li>
>   <li>`admin-web/src/store/modules/dict/codes.ts` 的 `ALL_DICT_CODES`（管理端拉取范围）；
>       小程序侧对应 `manzhan-miniapp/utils/dict.js` 的 `C_END_DICT_CODES`。</li>
> </ol>
>
> **「枚举组」列是 `表.字段`（点号，仅文档可读）；`dict_code` 一律是 `{表名}_{列名}`
> （下划线，即 `dict_data.dict_code`）**。两套写法换来去只是点号与下划线之差，
> 但下划线版必须存在：`DictService#DICT_CODE_PATTERN` 只允许 `^[a-z][a-z0-9_]*$`。
> 例外一处：`ticket_type` 的类位列实名为 `ticket_category`（V1 baseline:191），
> 故其 `dict_code` 为 `ticket_type_ticket_category`。

| 枚举组 | 取值 | 中文名 | 说明 | 适用表.字段 |
|---|---|---|---|---|
| `user.status` | `NORMAL` | 正常 | 默认状态 | `user.status` |
| `user.status` | `BANNED` | 已封禁 | 禁止购票/报名/留言，ADM-J04 | `user.status` |
| `user.status` | `CANCELLED` | 已注销 | 用户注销账号（合规预留） | `user.status` |
| `realname.id_type` | `ID_CARD` | 中华人民共和国居民身份证 | 默认值（PRD ME-008 默认项） | `realname.id_type` |
| `realname.id_type` | `PASSPORT` | 护照 | — | `realname.id_type` |
| `realname.id_type` | `HK_MACAO_PASS` | 港澳居民来往内地通行证 | — | `realname.id_type` |
| `realname.id_type` | `TAIWAN_PASS` | 台湾居民来往大陆通行证 | — | `realname.id_type` |
| `realname.id_type` | `FOREIGNER_PERM` | 外国人永久居留证 | — | `realname.id_type` |
| `realname.id_type` | `OTHER` | 其他 | 兜底 | `realname.id_type` |
| `realname.verify_status` | `UNVERIFIED` | 未校验 | 仅录入未做真实性校验 | `realname.verify_status` |
| `realname.verify_status` | `VERIFIED` | 校验通过 | 可通过购票/核销前置校验 | `realname.verify_status` |
| `realname.verify_status` | `FAILED` | 校验失败 | 姓名与证件号不匹配 | `realname.verify_status` |
| `event.status` | `DRAFT` | 草稿 | 新建未提交 | `event.status` |
| `event.status` | `PENDING_REVIEW` | 待审核 | 提交内部审核（ADM-C07） | `event.status` |
| `event.status` | `ON_SALE` | 已上架 | C 端可见（对应 ADM-C02「已上架」） | `event.status` |
| `event.status` | `OFF_SHELF` | 已下架 | C 端不可见，已有票券仍可核销 | `event.status` |
| `event.status` | `FINISHED` | 已结束 | 活动时间到期自动置位 | `event.status` |
| `event.event_type` | `TICKET` | 售票活动 | 详情页展示购票态 | `event.event_type` |
| `event.event_type` | `SIGNUP` | 报名活动 | 详情页展示报名态 | `event.event_type` |
| `event.event_type` | `MIXED` | 售票 + 报名 | 两种态并存 | `event.event_type` |
| `event_session.status` | `ENABLED` | 启用 | 可绑票种、可核销 | `event_session.status` |
| `event_session.status` | `DISABLED` | 停用 | 不再售票，已有票券按规则处理 | `event_session.status` |
| `event_session.checkin_rule` | `DATE_MATCH` | 按日期匹配 | 核销时校验票券场次日期 = 当前日期 | `event_session.checkin_rule` |
| `event_session.checkin_rule` | `TIME_WINDOW` | 按时间窗匹配 | 在 `checkin_start_time` ~ `checkin_end_time` 内可核销 | `event_session.checkin_rule` |
| `event_session.checkin_rule` | `ANY_TIME` | 不限时段 | 活动期内任意时间可核销 | `event_session.checkin_rule` |
| `ticket_type.status` | `DRAFT` | 草稿 | 未开售 | `ticket_type.status` |
| `ticket_type.status` | `ON_SALE` | 已开售 | 在开售时间内且可售 | `ticket_type.status` |
| `ticket_type.status` | `OFF_SHELF` | 已停售 | 停售时间到达或人工停售 | `ticket_type.status` |
| `ticket_type.status` | `SOLD_OUT` | 已售罄 | `available_stock = 0` 由系统置位 | `ticket_type.status` |
| `ticket_type.category` | `NORMAL` | 普通票 | `entry_limit = 1`，仅入场一次 | `ticket_type.ticket_category` |
| `ticket_type.category` | `VIP` | 贵宾票 | `entry_limit = N`，**多次入场特权（D5）** | `ticket_type.ticket_category` |
| `ticket_type.session_bind_type` | `EVENT_WIDE` | 全场通用 | `session_id` 为空，跨场次通用票 | `ticket_type.session_bind_type` |
| `ticket_type.session_bind_type` | `SINGLE_SESSION` | 单场次 | 绑定具体场次，按天购票 | `ticket_type.session_bind_type` |
| `ticket_type.limit_scope` | `PER_EVENT` | 按活动累计 | 限购在活动维度累计 | `ticket_type.limit_scope` |
| `ticket_type.limit_scope` | `PER_SESSION` | 按场次累计 | 限购在场次维度累计 | `ticket_type.limit_scope` |
| `ticket_type.limit_scope` | `PER_TICKET_TYPE` | 按票种累计 | 默认，限购在票种维度累计 | `ticket_type.limit_scope` |
| `banner.position` | `HOME_TOP` | 首页顶部 | 小程序首页轮播位（**2026-10-20 起唯一取值**，V6） | `banner.position` |
| `banner.jump_type` | `EVENT` | 跳转活动 | `jump_value` = 活动 ID | `banner.jump_type` |
| `banner.jump_type` | `URL` | 跳转外链 | `jump_value` = URL | `banner.jump_type` |
| `banner.jump_type` | `PAGE` | 跳转小程序页 | `jump_value` = 页面路径 | `banner.jump_type` |
| `banner.jump_type` | `NONE` | 不跳转 | 仅展示 | `banner.jump_type` |
| `banner.status` | `ONLINE` | 已上线 | 展示中 | `banner.status` |
| `banner.status` | `OFFLINE` | 已下线 | 不展示 | `banner.status` |
| `cms_config.group` | `AGREEMENT` | 协议文案 | 用户协议 / 隐私政策（ADM-L04） | `cms_config.config_group` |
| `cms_config.group` | `CUSTOMER_SERVICE` | 客服配置 | 微信客服 / 电话 / 工作时间（ADM-L03） | `cms_config.config_group` |
| `cms_config.group` | `PAGE` | 页面配置 | 首页模块顺序与开关（ADM-L05） | `cms_config.config_group` |
| `cms_config.group` | `ANNOUNCEMENT` | 公告配置 | 首页 / 活动页公告（ADM-L02） | `cms_config.config_group` |
| `cms_config.group` | `PAY` | 支付配置 | 支付超时时间等参数 | `cms_config.config_group` |
| `cms_config.content_type` | `TEXT` | 纯文本 | — | `cms_config.content_type` |
| `cms_config.content_type` | `RICH_TEXT` | 富文本 HTML | — | `cms_config.content_type` |
| `cms_config.content_type` | `JSON` | JSON 结构 | 页面配置类 | `cms_config.content_type` |
| `cms_config.status` | `ENABLED` | 启用 | — | `cms_config.status` |
| `cms_config.status` | `DISABLED` | 停用 | — | `cms_config.status` |
| `common.enable_status` | `ENABLED` | 启用 | 字典 / 角色 / 菜单通用启用态 | `dict_type.status`、`dict_data.status`、`admin_role.status`、`admin_menu.status` |
| `common.enable_status` | `DISABLED` | 停用 | 同上停用态 | 同上 |
| `cart_item.status` | `VALID` | 有效 | 可结算 | `cart_item.status` |
| `cart_item.status` | `INVALID` | 已失效 | 票种停售 / 售罄 / 场次停用，C 端置灰 | `cart_item.status` |
| `order.status` | `PENDING_PAY` | 待支付 | 已锁库存，等待支付 | `order.status` |
| `order.status` | `PAID` | 已支付 | 支付成功已出票 | `order.status` |
| `order.status` | `CLOSED` | 已关闭 | 超时未付 / 运营关单，库存已释放 | `order.status` |
| `order.status` | `REFUND_APPLYING` | 退款处理中 | 存在处理中的退款申请 | `order.status` |
| `order.status` | `REFUNDED` | 已退款 | 退款完成 | `order.status` |
| `order.status` | `COMPLETED` | 已完成 | 票券全部核销或活动结束 | `order.status` |
| `order.pay_type` | `WXPAY` | 微信支付 | 本期唯一支付方式 | `order.pay_type`、`payment_record.pay_type` |
| `order.source` | `MINIAPP` | 微信小程序 | 本期唯一来源 | `order.source` |
| `payment_record.status` | `PENDING` | 待支付 | 已下单未支付 | `payment_record.status` |
| `payment_record.status` | `SUCCESS` | 支付成功 | — | `payment_record.status` |
| `payment_record.status` | `FAIL` | 支付失败 | — | `payment_record.status` |
| `payment_record.status` | `CLOSED` | 已关闭 | 关单 | `payment_record.status` |
| `payment_record.status` | `PARTIAL_REFUND` | 部分退款 | 部分退款场景（预留） | `payment_record.status` |
| `payment_record.status` | `REFUNDED` | 已全额退款 | — | `payment_record.status` |
| `refund_apply.status` | `APPLIED` | 待初审 | C 端提交后初始状态 | `refund_apply.status` |
| `refund_apply.status` | `FIRST_APPROVED` | 待复核 | 初审通过，等待财务复核 | `refund_apply.status` |
| `refund_apply.status` | `APPROVED` | 复核通过 | 等待执行退款 | `refund_apply.status` |
| `refund_apply.status` | `REFUNDING` | 退款中 | 已调用微信退款 API，等待结果 | `refund_apply.status` |
| `refund_apply.status` | `REFUNDED` | 已退款 | 退款成功（成功终态） | `refund_apply.status` |
| `refund_apply.status` | `FAILED` | 退款失败 | 微信退款 API 重试耗尽，**待人工介入**；可重试回 `REFUNDING`，或经人工判定降级 `REJECTED` | `refund_apply.status` |
| `refund_apply.status` | `REJECTED` | 已驳回 | 初审或复核驳回 | `refund_apply.status` |
| `refund_apply.reason_type` | `CHANGE_PLAN` | 行程有变 | — | `refund_apply.reason_type` |
| `refund_apply.reason_type` | `BUY_MISTAKE` | 买错票种 / 场次 | — | `refund_apply.reason_type` |
| `refund_apply.reason_type` | `EVENT_CHANGE` | 活动变更 / 取消 | 主办方原因 | `refund_apply.reason_type` |
| `refund_apply.reason_type` | `DUPLICATE` | 重复购买 | — | `refund_apply.reason_type` |
| `refund_apply.reason_type` | `OTHER` | 其他 | 需填写说明 | `refund_apply.reason_type` |
| `ticket.status` | `UNUSED` | 待使用 | 仍可入场（`used_count < entry_limit`） | `ticket.status` |
| `ticket.status` | `USED` | 已使用 | 入场次数已用尽 | `ticket.status` |
| `ticket.status` | `EXPIRED` | 已失效 | 过期未使用 | `ticket.status` |
| `ticket.status` | `TRANSFERRING` | 转让中 | 存在进行中的转让 | `ticket.status` |
| `ticket.status` | `TRANSFERRED` | 已转让 | 已完成转让，归属接收人 | `ticket.status` |
| `ticket.status` | `VOIDED` | 已作废 | 被强制终止，**不可入场、不可转让**。由管理端人工作废或退款成功触发，具体原因见 `ticket.void_reason` | `ticket.status` |
| `ticket.source` | `PURCHASE` | 购票获得 | — | `ticket.source` |
| `ticket.source` | `GIFT` | 赠送 | 官方赠送 | `ticket.source` |
| `ticket.source` | `TRANSFER` | 受让获得 | 受让他人票券 | `ticket.source` |
| `ticket.source` | `REDEEM` | 兑换获得 | 兑换码兑换（营销资产，本期 P1） | `ticket.source` |
| `ticket.source` | `COMPENSATE` | 客服补发 | ADM-F03 补发 | `ticket.source` |
| `ticket.void_reason` | `REFUND` | 退款作废 | 退款成功后票券作废（`status = VOIDED`） | `ticket.void_reason` |
| `ticket.void_reason` | `ADMIN_VOID` | 管理端作废 | ADM-F04 人工作废（`status = VOIDED`） | `ticket.void_reason` |
| `verify_record.verify_method` | `CAMERA` | 摄像头扫码 | PC / 移动端摄像头 | `verify_record.verify_method` |
| `verify_record.verify_method` | `SCANNER` | 扫码枪 | PC 扫码枪输入 | `verify_record.verify_method` |
| `verify_record.verify_method` | `MANUAL` | 手工输码 | 扫码失败兜底（ADM-G03） | `verify_record.verify_method` |
| `verify_record.client` | `PC` | PC 端 | — | `verify_record.verify_channel` |
| `verify_record.client` | `MOBILE` | 移动端 | — | `verify_record.verify_channel` |
| `pass.type` | `COSER_FREE` | COSER 自由行凭证 | 身份类资格凭证（D4）；**免门票**（八类持证人一律免票，见 BR-PASS-009） | `pass.type`、`pass_apply.pass_type` |
| `pass.type` | `OFFICIAL_PHOTOGRAPHER` | 官方摄影师凭证 | 身份类资格凭证（D4）；**免门票**（八类持证人一律免票，见 BR-PASS-009） | `pass.type`、`pass_apply.pass_type` |
| `pass.type` | `VOLUNTEER` | 志愿者凭证（**V2 新增**，自 STAFF 拆分） | 身份类资格凭证（D4）；**免门票**；C 端档案页逐届申证（BR-VOL-006） | `pass.type`、`pass_apply.pass_type` |
| `pass.type` | `STAFF` | 工作人员凭证（**V2 起不含志愿者**） | 身份类资格凭证（D4）；**免门票**（八类持证人一律免票，见 BR-PASS-009） | `pass.type`、`pass_apply.pass_type` |
| `pass.type` | `EXHIBITOR` | 摊位摊主 / 参展商凭证 | 身份类资格凭证（D4）；**免门票**（八类持证人一律免票，见 BR-PASS-009） | `pass.type`、`pass_apply.pass_type` |
| `pass.type` | `PARTNER` | 合作伙伴凭证 | 身份类资格凭证（D4）；**免门票**（八类持证人一律免票，见 BR-PASS-009） | `pass.type`、`pass_apply.pass_type` |
| `pass.type` | `GUEST` | 嘉宾凭证 | 身份类资格凭证（D4）；**免门票**（八类持证人一律免票，见 BR-PASS-009） | `pass.type`、`pass_apply.pass_type` |
| `pass.type` | `PRESS` | 媒体凭证 | 身份类资格凭证（D4）；**免门票**（八类持证人一律免票，见 BR-PASS-009） | `pass.type`、`pass_apply.pass_type` |
| `pass.status` | `UNUSED` | 待使用 | 有效期内可反复核验；**核验后仍为 `UNUSED`**（核验不改状态） | `pass.status` |
| `pass.status` | `EXPIRED` | 已失效 | 超出有效期 | `pass.status` |
| `pass.status` | `VOIDED` | 已作废 | 管理端吊销，不可核验（对应保留的吊销审计字段 `revoke_reason`） | `pass.status` |
| `pass_apply.audit_status` | `PENDING` | 审核中 | 初始状态 | `pass_apply.audit_status` |
| `pass_apply.audit_status` | `APPROVED` | 已通过 | 通过后生成 `pass` | `pass_apply.audit_status` |
| `pass_apply.audit_status` | `RETURNED` | 已退回 | 可修改后重新提交 | `pass_apply.audit_status` |
| `pass_apply.audit_status` | `REJECTED` | 未通过 | 终态 | `pass_apply.audit_status` |
| `transfer_record.status` | `PENDING` | 待领取 | 已发起，等待领取 | `transfer_record.status` |
| `transfer_record.status` | `CLAIMED` | 已领取 | 完成转让，凭证归属接收人 | `transfer_record.status` |
| `transfer_record.status` | `CANCELLED` | 已取消 | 发起人主动取消 | `transfer_record.status` |
| `transfer_record.status` | `EXPIRED` | 已过期 | 超时未领取 | `transfer_record.status` |
| `signup_item.status` | `DRAFT` | 草稿 | 未发布 | `signup_item.status` |
| `signup_item.status` | `NOT_STARTED` | 未开始 | 未到报名开始时间 | `signup_item.status` |
| `signup_item.status` | `SIGNING` | 报名中 | 报名窗口内 | `signup_item.status` |
| `signup_item.status` | `CLOSED` | 已结束 | 报名截止或名额满 | `signup_item.status` |
| `signup_item.status` | `FINISHED` | 已完结 | 活动结束 | `signup_item.status` |
| `signup_record.status` | `PENDING` | 申请中 | 已提交待审核 | `signup_record.status` |
| `signup_record.status` | `APPROVED` | 已通过 | 审核通过 | `signup_record.status` |
| `signup_record.status` | `RETURNED` | 已退回 | 可修改后重新提交 | `signup_record.status` |
| `signup_record.status` | `REJECTED` | 未通过 | 终态 | `signup_record.status` |
| `signup_record.notify_status` | `NOT_SENT` | 未推送 | 初始状态 | `signup_record.notify_status` |
| `signup_record.notify_status` | `SENT` | 已推送 | 订阅消息推送成功（幂等，不重复推送） | `signup_record.notify_status` |
| `signup_record.notify_status` | `FAILED` | 推送失败 | 可重试 | `signup_record.notify_status` |
| `signup_record.checkin_type` | `SELF` | 自助签到 | 扫码自助 | `signup_record.checkin_type` |
| `signup_record.checkin_type` | `ADMIN` | 手工补签 | 管理端补签并留痕 | `signup_record.checkin_type` |
| `signup_material.material_type` | `ID_CARD` | 身份证件 | — | `signup_material.material_type` |
| `signup_material.material_type` | `PHOTO` | 个人照片 | — | `signup_material.material_type` |
| `signup_material.material_type` | `WORK_PROOF` | 工作 / 任职证明 | — | `signup_material.material_type` |
| `signup_material.material_type` | `PORTFOLIO` | 作品集 | COSER / 摄影师资质 | `signup_material.material_type` |
| `signup_material.material_type` | `OTHER` | 其他 | 兜底 | `signup_material.material_type` |
| `signup_material.file_type` | `IMAGE` | 图片 | — | `signup_material.file_type` |
| `signup_material.file_type` | `PDF` | PDF | — | `signup_material.file_type` |
| `signup_material.file_type` | `DOC` | 文档 | — | `signup_material.file_type` |
| `signup_material.file_type` | `OTHER` | 其他 | — | `signup_material.file_type` |
| `message.intercept_type` | `NONE` | 未命中 | 正常发布 | `message.intercept_type` |
| `message.intercept_type` | `REPLACE` | 替换 | 敏感词替换为 `*` 后展示 | `message.intercept_type` |
| `message.intercept_type` | `REJECT` | 拦截不展示 | **默认策略**（2026-09-29 裁决）。不展示但**仍落库留痕**（`hit_sensitive=1` + `sensitive_words` 记录命中词），运营可经 `idx_msg_hit_sensitive` 索引主动复核 | `message.intercept_type` |
| `message.intercept_type` | `REVIEW` | 转人工待审 | 不展示（`message.status = PENDING`），等待人工审核 | `message.intercept_type` |
| `message.status` | `PENDING` | 待审核 | 初始状态，C 端不展示 | `message.status` |
| `message.status` | `VISIBLE` | 已展示 | 审核通过，C 端正常展示 | `message.status` |
| `message.status` | `HIDDEN` | 已隐藏 | C 端不展示，数据保留（ADM-I02） | `message.status` |
| `message.status` | `DELETED` | 已删除 | 逻辑删除（`deleted = 1`） | `message.status` |
| `message_report.reason_type` | `TRADE` | 交易内容 | 换票 / 求票 / 出售（**本项目重点拦截项，D3**） | `message_report.reason_type` |
| `message_report.reason_type` | `AD` | 广告 | — | `message_report.reason_type` |
| `message_report.reason_type` | `ABUSE` | 辱骂 / 人身攻击 | — | `message_report.reason_type` |
| `message_report.reason_type` | `PORN` | 色情低俗 | — | `message_report.reason_type` |
| `message_report.reason_type` | `FRAUD` | 诈骗 | — | `message_report.reason_type` |
| `message_report.reason_type` | `OTHER` | 其他 | — | `message_report.reason_type` |
| `message_report.status` | `PENDING` | 待处理 | — | `message_report.status` |
| `message_report.status` | `ACCEPTED` | 已处置 | 隐藏留言 / 封禁用户等 | `message_report.status` |
| `message_report.status` | `IGNORED` | 已忽略 | 举报不成立 | `message_report.status` |
| `admin_user.status` | `ENABLED` | 启用 | 可登录 | `admin_user.status` |
| `admin_user.status` | `DISABLED` | 停用 | 在线令牌立即失效（ADM-A02） | `admin_user.status` |
| `admin_user.status` | `LOCKED` | 已锁定 | 连续登录失败 5 次自动锁定（ADM-A01） | `admin_user.status` |
| `admin_role.data_scope` | `ALL` | 全部数据 | 本期唯一取值（单体主办方，Q14 不做多租户） | `admin_role.data_scope` |
| `admin_menu.menu_type` | `DIR` | 目录 | 一级分组 | `admin_menu.menu_type` |
| `admin_menu.menu_type` | `MENU` | 菜单 | 页面级 | `admin_menu.menu_type` |
| `admin_menu.menu_type` | `BUTTON` | 按钮 / 权限点 | 按钮级权限（`perm_code`） | `admin_menu.menu_type` |
| `admin_operation_log.result` | `SUCCESS` | 成功 | — | `admin_operation_log.result` |
| `admin_operation_log.result` | `FAIL` | 失败 | — | `admin_operation_log.result` |
| `admin_login_log.login_type` | `LOGIN` | 登录 | — | `admin_login_log.login_type` |
| `admin_login_log.login_type` | `LOGOUT` | 登出 | — | `admin_login_log.login_type` |
| `admin_login_log.result` | `SUCCESS` | 成功 | — | `admin_login_log.result` |
| `admin_login_log.result` | `FAIL` | 失败 | — | `admin_login_log.result` |
| `stock_adjust_log.adjust_type` | `INCREASE` | 增加 | 手动加库存 | `stock_adjust_log.adjust_type` |
| `stock_adjust_log.adjust_type` | `DECREASE` | 减少 | 手动减库存 | `stock_adjust_log.adjust_type` |
| `stock_adjust_log.adjust_type` | `SET` | 直接设置 | 覆盖式设置总库存 | `stock_adjust_log.adjust_type` |
| `stock_adjust_log.adjust_type` | `LOCK` | 锁定 | 下单锁定库存 | `stock_adjust_log.adjust_type` |
| `stock_adjust_log.adjust_type` | `UNLOCK` | 释放 | 关单 / 超时释放锁定 | `stock_adjust_log.adjust_type` |
| `stock_adjust_log.adjust_type` | `SELL` | 售出 | 支付成功，锁定转已售 | `stock_adjust_log.adjust_type` |
| `stock_adjust_log.adjust_type` | `ROLLBACK` | 回滚 | 退款回滚库存 | `stock_adjust_log.adjust_type` |
| `stock_adjust_log.source` | `MANUAL` | 管理端手动 | 运营调整（ADM-D03） | `stock_adjust_log.source` |
| `stock_adjust_log.source` | `ORDER` | 下单锁定 | C 端下单 | `stock_adjust_log.source` |
| `stock_adjust_log.source` | `PAY` | 支付售出 | C 端支付成功 | `stock_adjust_log.source` |
| `stock_adjust_log.source` | `CANCEL` | 关单释放 | 超时 / 运营关单 | `stock_adjust_log.source` |
| `stock_adjust_log.source` | `REFUND` | 退款回滚 | 退款成功 | `stock_adjust_log.source` |
| `stock_adjust_log.source` | `SYSTEM` | 系统任务 | 定时任务 / 初始化 | `stock_adjust_log.source` |
| `export_task.export_type` | `ORDER` | 订单导出 | ADM-E05 异步导出 | `export_task.export_type` |
| `export_task.export_type` | `SIGNUP` | 报名导出 | ADM-H 名单导出 | `export_task.export_type` |
| `export_task.export_type` | `VERIFY` | 核销记录导出 | ADM-M04 | `export_task.export_type` |
| `export_task.export_type` | `SALES` | 销售数据导出 | ADM-M01 | `export_task.export_type` |
| `export_task.export_type` | `SESSION` | 场次数据导出 | ADM-M02 | `export_task.export_type` |
| `export_task.export_type` | `REFUND` | 退款数据导出 | ADM-E04 | `export_task.export_type` |
| `export_task.export_type` | `USER` | 用户数据导出 | ADM-J | `export_task.export_type` |
| `export_task.export_type` | `REDEEM_CODE` | 兑换码导出 | MKT-06 | `export_task.export_type` |
| `export_task.status` | `QUEUED` | 排队中 | 任务已创建待执行 | `export_task.status` |
| `export_task.status` | `RUNNING` | 执行中 | — | `export_task.status` |
| `export_task.status` | `SUCCESS` | 成功 | `finished_at` 非空 | `export_task.status` |
| `export_task.status` | `FAILED` | 失败 | `error_msg` 非空 | `export_task.status` |
| `coupon.coupon_type` | `FULL_REDUCTION` | 满减券 | 用 `discount_amount` | `coupon.coupon_type` |
| `coupon.coupon_type` | `DISCOUNT` | 折扣券 | 用 `discount_rate`（折 ×10）/ `max_discount` | `coupon.coupon_type` |
| `coupon.coupon_type` | `CASH` | 无门槛现金券 | 用 `discount_amount`，`min_amount = 0` | `coupon.coupon_type` |
| `coupon.scope_type` | `ALL` | 全场通用 | `scope_ids` 为空 | `coupon.scope_type` |
| `coupon.scope_type` | `EVENT` | 指定活动 | `scope_ids` = 逗号分隔 `event.id` | `coupon.scope_type` |
| `coupon.scope_type` | `TICKET_TYPE` | 指定票种 | `scope_ids` = 逗号分隔 `ticket_type.id` | `coupon.scope_type` |
| `coupon_grant.grant_type` | `TARGETED` | 定向发放 | `batch_no` 为空 | `coupon_grant.grant_type` |
| `coupon_grant.grant_type` | `BATCH` | 批量发放 | `batch_no` 非空 | `coupon_grant.grant_type` |
| `coupon_grant.grant_type` | `REDEEM` | 兑换码兑换 | C 端 `API-C-107`（P1） | `coupon_grant.grant_type` |
| `coupon_grant.status` | `UNUSED` | 未使用 | 初始态 | `coupon_grant.status` |
| `coupon_grant.status` | `USED` | 已使用 | `used_time` / `order_id` / `used_amount` 非空 | `coupon_grant.status` |
| `coupon_grant.status` | `VOIDED` | 已作废 | 运营作废 | `coupon_grant.status` |
| `coupon_grant.status` | `EXPIRED` | 已过期 | 超 `valid_end_time` | `coupon_grant.status` |
| `redeem_code.status` | `UNUSED` | 未使用 | 初始态 | `redeem_code.status` |
| `redeem_code.status` | `USED` | 已使用 | `used_user_id` / `used_time` / `order_id` 非空 | `redeem_code.status` |
| `redeem_code.status` | `VOIDED` | 已作废 | `MKT-09`（**单码粒度不可达，见 §5.7.12 说明**） | `redeem_code.status` |
| `notice.notice_type` | `SITE` | 全站公告 | `event_id` 为空 | `notice.notice_type` |
| `notice.notice_type` | `HOME` | 首页弹窗 | `event_id` 为空 | `notice.notice_type` |
| `notice.notice_type` | `EVENT` | 活动公告 | **`event_id` 必填** | `notice.notice_type` |
| `notice.status` | `DRAFT` | 草稿 | 仅管理端可见 | `notice.status` |
| `notice.status` | `PUBLISHED` | 已发布 | C 端可见（须在生效时段内） | `notice.status` |
| `notice.status` | `OFFLINE` | 已下线 | C 端不可见 | `notice.status` |
| `sensitive_word.level` | `WARN` | 仅提示 | 命中仅告警，不拦截 | `sensitive_word.level` |
| `sensitive_word.level` | `REPLACE` | 替换 | 用 `replacement` 替换后放行 | `sensitive_word.level` |
| `sensitive_word.level` | `INTERCEPT` | 拦截待审 | 落 `message.status = PENDING` 转人工 | `sensitive_word.level` |
| `sensitive_word.level` | `REJECT` | 拒绝发布 | 返回 `40801`，不落库可见（**默认策略**，`message.intercept_action`） | `sensitive_word.level` |
| `signup_checkin.checkin_type` | `SELF` | 自助扫码 | `checkin_admin_id` 为空；C 端 `API-C-104`（P1） | `signup_checkin.checkin_type` |
| `signup_checkin.checkin_type` | `ADMIN` | 手工补签 | `checkin_admin_id` 非空、`checkin_remark` **必填**（SIG-13） | `signup_checkin.checkin_type` |
| `signup_checkin.checkin_type` | `REVOKE` | 撤销签到 | 回滚 `signup_record.checked_in` | `signup_checkin.checkin_type` |
| `signup_checkin.status` | `CHECKED_IN` | 已签到 | 初始态 | `signup_checkin.status` |

| `signup_checkin.status` | `CANCELLED` | 已取消 | 撤销后置此态，**流水保留供审计** | `signup_checkin.status` |
| `volunteer_profile.status` | `ACTIVE` | 在册 | 正常档案 | `volunteer_profile.status` |
| `volunteer_profile.status` | `BLACKLISTED` | 已拉黑 | 禁报名志愿者、停累计、资格失效；购票入场不受影响 | `volunteer_profile.status` |
| `volunteer_attendance.source` | `CHECKIN_SELF` | C 端自助签到 | — | `volunteer_attendance.source` |
| `volunteer_attendance.source` | `CHECKIN_MANUAL` | 管理端手工补签 | 需填补签备注（SIG-13 同口径） | `volunteer_attendance.source` |
| `signup_item.category` | `NORMAL` | 普通 | 普通报名项 | `signup_item.category` |
| `signup_item.category` | `VOLUNTEER` | 志愿者招募 | 出勤累计与志愿者建档的判定依据 | `signup_item.category` |

**枚举组小计：67 组**（2026-10-13 由 64 组增至 67 组：补 ``volunteer_profile.status`` / ``volunteer_attendance.source`` / ``signup_item.category`` —— V2 志愿者模块（2026-10-13）引入了两张新表与一个新列，但本表当时未同步更新，导致这三组**在库里完全没有字典**，管理端只能各自硬编码；由 ``V1__baseline.sql`` 补种。2026-10-01 由 52 组增至 64 组：新增 V10/V11 的 12 组枚举 —— `export_task.export_type` / `export_task.status` / `coupon.coupon_type` / `coupon.scope_type` / `coupon_grant.grant_type` / `coupon_grant.status` / `redeem_code.status` / `notice.notice_type` / `notice.status` / `sensitive_word.level` / `signup_checkin.checkin_type` / `signup_checkin.status`；此前两轮裁决累计删除 `verify_record.status` 与 `pass.verify_status` 两组，各 2 个取值一并删除），取值合计 **230 项**（逐行实测，2026-10-01）。

> **计数勘误（四轮）**：①本行旧值「约 161 项」为初版估算，与逐行实测不符 —— 54 组时实测为 **190 项**；②2026-10-01 复核发现 52 组时的 186 项亦差 1（实测 187 项），订正为 **230 项 / 64 组**（187 + 新增 43 项）；③**2026-10-13 字典实装**：`pass.type` 在 V2 新增 `VOLUNTEER`（七值 → 八值），实取值为 **237 项 / 67 组** —— `V1__baseline.sql` 种 64 组 223 项（+ `pass_type` 既有 8 = 231），`V1__baseline.sql` 补 3 组 6 项（231 + 6 = 237）；④**2026-10-20 V6（banner 收敛首页全局宣传位）**：删除 `banner_position` 的 `EVENT_DETAIL` / `SIGNUP_TOP` 两枚举项（运行时 `DELETE FROM dict_data`，注：`V1__baseline.sql` 文件本身的种子节**一字未动**，`DictSeedConsistencyTest` 的 229 条基线断言不受影响），实取值为 **235 项 / 67 组**。历史值均保留以便追溯。
>
> **本次实装同时订正了三处文案漂移**（裁决原则：**业务表 DDL 的 `COMMENT` 是最贴近运行的一层且不随前端改，故以其为准**）：
>
> | 取值 | 本表 / DDL 口径 | 当时的 `status-map.ts` | 当时的 `enums.js` |
> |---|---|---|---|
> | `refund_apply.status.APPROVED` | 复核通过 | 已通过 | 待退款 |
> | `signup_item.status.CLOSED` | 已结束 | 已结束 | 已截止 |
> | `ticket_type.status.ON_SALE` | 已开售 | 已开售 | 在售 |
>
> ⚠️ 注意 `event.status.ON_SALE` 的文案是「已上架」（活动域），与票种域的「已开售」是**两个不同字典组**，不可混用——这正是分组粒度必须等于「表.列」的一个实例。
>
> C 端若希望 `APPROVED` 显示为更贴切的「待退款」，**在字典管理页改 label 即可，无需改代码**——那正是字典存在的意义；此处取 DDL 口径只是为了让默认值不与文档打架。

> **注意 1（票券作废）**：`ticket.status` 共**六值**，作废由 **`VOIDED`** 承载，**不再映射为 `EXPIRED`**；`EXPIRED` 仅表示场次有效期届满的自然失效。作废原因由 `void_reason`（`REFUND` / `ADMIN_VOID`）承载，作废审计由 `void_admin_id` / `void_time` 记录。C 端「我的票券」「已失效」页同时展示 `EXPIRED`（文案「已失效」）与 `VOIDED`（文案「已作废」）。**U2 已裁决：新增 `VOIDED` 第六值**（由 team-lead 裁决，覆盖 `BUSINESS-RULES.md` C-1 / D-16 旧口径）。
>
> **注意 2（通行证状态）**：`pass.status` 为独立三值枚举（`UNUSED` / `EXPIRED` / `VOIDED`）。**通行证不支持转让**（用户已确认），因此 C 端「我的通行证」页收为**三态 Tab**（全部 / 待使用 / 已失效），无「转让中 / 已转让」，也**无「已核验」Tab**（`USED` 已于 2026-09-29 删除）。
>
> **注意 3（跨团队对齐）**：本枚举字典已与 `BUSINESS-RULES.md` 第 12 章「与下游文档的衔接」逐项核对；`transfer_record.status` 与 `message.status` 在 PRD 中未冻结，采用业务规则文档的建议值（其 D-15 / D-10 标注为待确认），本文档同步标注。
>
> **注意 4（team-lead 裁决，覆盖 BR 旧口径）**：
> 1. `ticket.status` **新增第六值 `VOIDED`（已作废）**，作废不再映射为 `EXPIRED`（覆盖 `BUSINESS-RULES.md` C-1 / D-16）；
> 2. `refund_apply.status` **新增 `FAILED`（退款失败待人工）**，`REFUNDING` 重试耗尽转 `FAILED`（覆盖 BR「失败不新增状态」口径）；
> 3. `pass.status` **独立为三值枚举**（`UNUSED` / `EXPIRED` / `VOIDED`），**不复用 `ticket.status`**；**通行证不可转让**（用户已确认），`transfer_record` 仅承载票券转让（覆盖 BR「复用六态」口径）。
>
> 上述三处以 **team-lead / 用户裁决为准**，并需同步至 `API-CONTRACTS.md（C 端篇）` / `API-CONTRACTS.md（管理端篇）`。

---

## 7. 索引设计

> 索引在 `schema.sql` 中通过 `CREATE TABLE` 内联或 `CREATE INDEX` 建立；下文按域罗列。
> 说明：`deleted` 为逻辑删除标记，参与唯一索引时置于末位，保证「软删后可重建同业务键记录」。
> 本章共定义 **154 个二级索引**（唯一索引 **38 个** + 普通 / 复合索引 **116 个**），另有 **43 个主键**，与 `V1__baseline.sql` 一致（2026-10-15 实跑实测：`information_schema` 内主键 43 个、唯一键 38 个、二级索引 116 个）。
>
> **2026-10-01 修订**：原记「113 个二级索引（唯一 30 + 普通 83）、33 个主键」，系 V10 / V11 增补 7 张表前的旧数；同时补录此前漏登记的 `uk_pass_physical`（V4 新增，`schema.sql:714`）。**现与 `schema.sql` 逐条对齐，零差异。**

### 7.1 用户域

| 表 | 索引名 | 类型 | 字段 | 用途说明 |
|---|---|---|---|---|
| `user` | `uk_user_no` | 唯一 | `user_no` | 业务展示 ID 唯一 |
| `user` | `uk_user_openid` | 唯一 | `openid` | 微信登录换取用户，最高频点查 |
| `user` | `idx_user_unionid` | 普通 | `unionid` | 开放平台账号打通（预留） |
| `user` | `idx_user_phone_hash` | 普通 | `phone_hash` | 管理端按手机号精确检索（ADM-E01 手机号查询） |
| `user` | `idx_user_status_created` | 复合 | `status`, `created_at` | 管理端用户列表按状态筛选 + 时间倒序分页 |
| `realname` | `uk_realname_user_id_card` | 唯一 | `user_id`, `id_card_hash`, `deleted` | 同一用户同证件不可重复 |
| `realname` | `idx_realname_id_card_hash` | 普通 | `id_card_hash` | **限购按身份证累计** 的核心检索路径 |
| `realname` | `idx_realname_user_status` | 复合 | `user_id`, `verify_status` | C 端实名列表按校验状态展示 |
| `realname` | `idx_realname_last_used` | 普通 | `last_used_at` | 实名信息「最近使用」排序 |

### 7.2 活动域

| 表 | 索引名 | 类型 | 字段 | 用途说明 |
|---|---|---|---|---|
| `event` | `idx_event_status_sort` | 复合 | `status`, `sort`, `start_time` | C 端活动列表：仅查 `ON_SALE` 且按排序/时间展示 |
| `event` | `idx_event_time` | 复合 | `start_time`, `end_time` | 活动状态自动流转定时任务扫描（到期置 `FINISHED`） |
| `event` | `idx_event_title` | 普通 | `title` | 管理端按名称模糊/前缀查询（ADM-C01） |
| `event_session` | `uk_event_session_date` | 唯一 | `event_id`, `session_date`, `session_name`, `deleted` | 场次日期+名称不可重复（ADM-C04） |
| `event_session` | `idx_session_event_status` | 复合 | `event_id`, `status`, `sort` | C 端按活动拉取可用场次 |
| `ticket_type` | `uk_ticket_type_name` | 唯一 | `event_id`, `session_id`, `name`, `deleted` | 活动+场次内票种名唯一（ADM-D01） |
| `ticket_type` | `idx_tt_event_status_sort` | 复合 | `event_id`, `status`, `sort` | C 端活动详情页票种标签（最高频读） |
| `ticket_type` | `idx_tt_session` | 普通 | `session_id` | 按场次聚合票种（场次报表 ADM-M02） |
| `ticket_type` | `idx_tt_sale_time` | 复合 | `sale_start_time`, `sale_end_time` | 定时任务批量「开售/停售」状态流转 |
| `banner` | `idx_banner_pos_status_sort` | 复合 | `position`, `status`, `sort` | C 端首页 Banner 轮播查询 |
| `banner` | `idx_banner_time` | 复合 | `start_time`, `end_time` | 定时上下线扫描 |
| `cms_config` | `uk_cms_config_key` | 唯一 | `config_key` | 配置按 key 点查（C 端高频、建议 Redis 缓存） |
| `cms_config` | `idx_cms_config_group` | 复合 | `config_group`, `status` | 管理端按分组列表 |
| `dict_type` | `uk_dict_type_code` | 唯一 | `dict_code` | 字典类型点查 |
| `dict_data` | `uk_dict_data_code_value` | 唯一 | `dict_code`, `value` | 同一字典下取值唯一 |
| `dict_data` | `idx_dict_data_type_sort` | 复合 | `dict_type_id`, `status`, `sort` | 管理端字典项列表 |

### 7.3 交易域

| 表 | 索引名 | 类型 | 字段 | 用途说明 |
|---|---|---|---|---|
| `cart` | `uk_cart_user_event` | 唯一 | `user_id`, `event_id` | 一用户一活动一车 |
| `cart_item` | `uk_cart_item` | 唯一 | `cart_id`, `ticket_type_id`, `session_id`, `deleted` | 同票种+场次在车内唯一，重复加购累加数量 |
| `cart_item` | `idx_cart_item_user` | 普通 | `user_id` | 越权校验与清理任务 |
| `order` | `uk_order_no` | 唯一 | `order_no` | 订单号全局唯一 |
| `order` | `idx_order_user_status` | 复合 | `user_id`, `status`, `created_at` | **C 端「我的订单」五态 Tab**（最高频） |
| `order` | `idx_order_status_expire` | 复合 | `status`, `expire_time` | **超时关单定时任务**（每 1 分钟扫描 `PENDING_PAY`） |
| `order` | `idx_order_event_pay_time` | 复合 | `event_id`, `pay_time`, `status` | **销售日报 / 场次报表聚合**（ADM-M01/M02） |
| `order` | `idx_order_created_at` | 普通 | `created_at` | 管理端订单列表默认时间倒序分页（ADM-E01） |
| `order` | `idx_order_status_created` | 复合 | `status`, `created_at` | 管理端按状态筛选 + 时间排序 |
| `order_item` | `idx_oi_order` | 普通 | `order_id` | 订单明细回表 |
| `order_item` | `idx_oi_order_no` | 普通 | `order_no` | 按订单号直查明细 |
| `order_item` | `idx_oi_tt_event` | 复合 | `ticket_type_id`, `event_id` | **票种销量统计**（ADM-D07 / ADM-B03 TOP 票种） |
| `order_item` | `idx_oi_session` | 普通 | `session_id` | 场次报表（ADM-M02） |
| `payment_record` | `uk_payment_out_trade_no` | 唯一 | `out_trade_no` | 商户订单号唯一 |
| `payment_record` | `uk_payment_transaction_id` | 唯一 | `transaction_id` | **支付回调幂等去重**（关键） |
| `payment_record` | `idx_pay_order` | 普通 | `order_id` | 订单详情展示支付流水（ADM-E02） |
| `payment_record` | `idx_pay_status_callback` | 复合 | `status`, `callback_time` | **微信支付对账**（ADM-M05） |
| `refund_apply` | `uk_refund_no` | 唯一 | `refund_no` | 退款单号唯一 |
| `refund_apply` | `idx_refund_order` | 普通 | `order_id` | 订单详情展示退款记录 |
| `refund_apply` | `idx_refund_status_created` | 复合 | `status`, `created_at` | **退款审批待办列表**（ADM-E04：待初审/待复核） |
| `refund_apply` | `idx_refund_failed` | 复合 | `status`, `retry_count`, `updated_at` | 筛选**退款失败待人工处理**的单据 |
| `refund_apply` | `idx_refund_user` | 复合 | `user_id`, `created_at` | C 端「售后进度」查询 |
| `refund_apply` | `idx_refund_reviewer` | 复合 | `first_reviewer_id`, `final_reviewer_id` | **退款报表按审批人统计**（ADM-M03） |
| `refund_apply` | `idx_refund_event` | 复合 | `event_id`, `status` | 退款报表按活动下钻 |

### 7.4 票务域

| 表 | 索引名 | 类型 | 字段 | 用途说明 |
|---|---|---|---|---|
| `ticket` | `uk_ticket_no` | 唯一 | `ticket_no` | **核销入口**：按票券码点查（最高频写前读） |
| `ticket` | `uk_ticket_identity` | 唯一 | `dedup_key` | **一证一票**：同一证件 + 同场次 + 同票种类别最多一张有效票（生成列方案，见 5.4.1 约束；`NULL` 不参与唯一性冲突） |
| `ticket` | `idx_ticket_user_status` | 复合 | `user_id`, `status`, `created_at` | **C 端「我的票券」六态 Tab** |
| `ticket` | `idx_ticket_order` | 普通 | `order_id` | 订单详情关联票券（ADM-E02） |
| `ticket` | `idx_ticket_event_session_status` | 复合 | `event_id`, `session_id`, `status` | **核销报表 / 场次入场统计**（ADM-M04/M02） |
| `ticket` | `idx_ticket_realname` | 普通 | `realname_id` | 实名维度票券查询 |
| `ticket` | `idx_ticket_status_expire` | 复合 | `status`, `expire_time` | **票券过期失效定时任务**（每小时扫描 `UNUSED`） |
| `ticket` | `idx_ticket_transfer` | 普通 | `transfer_id` | 转让中票券查询（ADM-F05） |
| `verify_record` | `uk_verify_ticket_seq` | 唯一 | `ticket_id`, `entry_seq` | 同一票券同入场序号唯一（防重复落库） |
| `verify_record` | `idx_verify_time` | 普通 | `verify_time` | **核销报表按时间聚合**（ADM-M04） |
| `verify_record` | `idx_verify_event_session` | 复合 | `event_id`, `session_id`, `verify_time` | **分场次核销进度**（ADM-B05） |
| `verify_record` | `idx_verify_admin` | 复合 | `verify_admin_id`, `verify_time` | **核销人工作量统计**（ADM-M04） |
| `verify_record` | `idx_verify_ticket_no` | 普通 | `ticket_no` | 按票券码追溯核销流水 |
| `verify_record` | `idx_verify_revoked` | 复合 | `is_revoked`, `revoke_time` | 撤销核销记录筛选 |
| `pass` | `uk_pass_no` | 唯一 | `pass_no` | 通行证编号唯一 |
| `pass` | `uk_pass_apply` | 唯一 | `pass_apply_id` | 一申请一通行证 |
| `pass` | `uk_pass_physical` | 唯一 | `event_id`, `physical_pass_no` | **同活动内实体通行证编号不可重号**（现场人证比对依据，V4 增补；`BR-PASS-005` 要求发放时一并录入 `physical_pass_no`） |
| `pass` | `idx_pass_user_status` | 复合 | `user_id`, `status` | C 端「我的通行证」列表 |
| `pass` | `idx_pass_type_event` | 复合 | `type`, `event_id`, `status` | 按类型/活动统计通行证发放量 |
| `pass` | `idx_pass_valid` | 复合 | `valid_end`, `status` | 通行证过期失效定时任务 |
| `pass_apply` | `uk_pass_apply_no` | 唯一 | `apply_no` | 申请单号唯一 |
| `pass_apply` | `idx_pa_status_created` | 复合 | `audit_status`, `created_at` | **通行证申请审核待办列表** |
| `pass_apply` | `idx_pa_user_type_event` | 复合 | `user_id`, `pass_type`, `event_id` | 防止同活动同类型重复申请 |
| `transfer_record` | `uk_transfer_no` | 唯一 | `transfer_no` | 转让单号唯一 |
| `transfer_record` | `uk_transfer_code` | 唯一 | `transfer_code` | 领取码唯一（对外暴露，防猜测） |
| `transfer_record` | `idx_transfer_ticket` | 普通 | `ticket_id` | 按票券查转让流水（ADM-F05） |
| `transfer_record` | `idx_transfer_ticket_no` | 普通 | `ticket_no` | 按票券码直查转让流水 |
| `transfer_record` | `idx_transfer_from_user` | 复合 | `from_user_id`, `status` | 用户发起的转让列表 |
| `transfer_record` | `idx_transfer_status_expire` | 复合 | `status`, `expire_time` | 转让超时过期定时任务 |

### 7.5 报名域

| 表 | 索引名 | 类型 | 字段 | 用途说明 |
|---|---|---|---|---|
| `signup_item` | `idx_si_event_status` | 复合 | `event_id`, `status`, `sort` | C 端活动详情报名态项目列表 |
| `signup_item` | `idx_si_time` | 复合 | `signup_start_time`, `signup_end_time` | 报名窗口状态自动流转 |
| `signup_record` | `uk_signup_no` | 唯一 | `signup_no` | 报名单号唯一 |
| `signup_record` | `idx_sr_user_status` | 复合 | `user_id`, `status`, `created_at` | **C 端「我的报名」五态 Tab** |
| `signup_record` | `idx_sr_item_status` | 复合 | `signup_item_id`, `status`, `created_at` | **管理端报名审核列表 + 各状态角标**（ADM-H02） |
| `signup_record` | `idx_sr_event` | 复合 | `event_id`, `status` | 报名统计按活动聚合 |
| `signup_record` | `idx_sr_checkin` | 复合 | `signup_item_id`, `checked_in` | 签到率统计（ADM-B05） |
| `signup_material` | `idx_sm_record` | 普通 | `signup_record_id` | 报名详情加载材料列表（ADM-H04） |
| `signup_material` | `idx_sm_user` | 普通 | `user_id` | 用户维度材料查询 |

### 7.6 互动域

| 表 | 索引名 | 类型 | 字段 | 用途说明 |
|---|---|---|---|---|
| `message` | `idx_msg_event_status_top` | 复合 | `event_id`, `status`, `is_top`, `created_at` | **C 端留言板**：仅展示 `status = VISIBLE`，置顶优先，时间倒序 |
| `message` | `idx_msg_user` | 复合 | `user_id`, `created_at` | 用户维度留言查询 |
| `message` | `idx_msg_audit_created` | 复合 | `status`, `created_at` | **管理端留言审核列表**（ADM-I01） |
| `message` | `idx_msg_hit_sensitive` | 复合 | `hit_sensitive`, `created_at` | 命中拦截词的留言优先复核 |
| `message` | `uk_message_top` | 唯一 | `is_top_flag` | **同一活动内最多一条置顶**（生成列方案，见 5.6.1 约束；`NULL` 不参与唯一性冲突） |
| `message` | `idx_msg_report_count` | 普通 | `report_count` | 按举报量排序优先处理（ADM-I04） |
| `message_report` | `uk_message_report_user` | 唯一 | `message_id`, `reporter_user_id`, `deleted` | 同一用户对同一留言只举报一次 |
| `message_report` | `idx_mr_status_created` | 复合 | `status`, `created_at` | 举报待处理列表 |
| `message_report` | `idx_mr_message` | 普通 | `message_id` | 按留言聚合举报 |

### 7.7 管理域

| 表 | 索引名 | 类型 | 字段 | 用途说明 |
|---|---|---|---|---|
| `admin_user` | `uk_admin_username` | 唯一 | `username` | 登录账号唯一 |
| `admin_user` | `idx_admin_user_status` | 普通 | `status` | 停用/锁定账号筛选 |
| `admin_role` | `uk_admin_role_code` | 唯一 | `role_code` | 角色编码唯一 |
| `admin_menu` | `uk_admin_menu_perm` | 唯一 | `perm_code` | 权限标识全局唯一（ADM-A04） |
| `admin_menu` | `idx_admin_menu_parent_sort` | 复合 | `parent_id`, `sort` | 菜单树构建 |
| `admin_role_menu` | `uk_role_menu` | 唯一 | `role_id`, `menu_id` | 授权关系唯一 |
| `admin_role_menu` | `idx_role_menu_menu` | 普通 | `menu_id` | 反向查「哪些角色拥有该权限」 |
| `admin_user_role` | `uk_admin_user_role` | 唯一 | `admin_user_id`, `role_id` | 角色分配唯一 |
| `admin_user_role` | `idx_user_role_role` | 普通 | `role_id` | 删除角色前校验是否被引用（ADM-A03） |
| `admin_operation_log` | `idx_oplog_admin_time` | 复合 | `admin_user_id`, `operate_time` | **按操作人 + 时间筛选审计**（ADM-A05） |
| `admin_operation_log` | `idx_oplog_module_time` | 复合 | `module`, `operate_time` | 按模块筛选 |
| `admin_operation_log` | `idx_oplog_target` | 复合 | `target_type`, `target_id` | 按业务对象追溯操作历史（订单/票券详情页时间轴） |
| `admin_operation_log` | `idx_oplog_time` | 普通 | `operate_time` | 归档任务按月扫描（`ARCHITECTURE.md` 第 8 章） |
| `admin_login_log` | `idx_loginlog_username_time` | 复合 | `username`, `login_time` | 登录审计按账号 + 时间 |
| `admin_login_log` | `idx_loginlog_result_time` | 复合 | `result`, `login_time` | 异常登录（失败）筛选 |
| `stock_adjust_log` | `idx_stocklog_tt_time` | 复合 | `ticket_type_id`, `operate_time` | **库存流水页按票种追溯**（ADM-D03） |
| `stock_adjust_log` | `idx_stocklog_event_time` | 复合 | `event_id`, `operate_time` | 按活动统计库存变更 |
| `stock_adjust_log` | `idx_stocklog_order` | 普通 | `related_order_id` | 按订单追溯库存流转 |
| `export_task` | `uk_export_task_id` | 唯一 | `task_id` | 对外任务 ID 点查（下载轮询） |
| `export_task` | `idx_export_task_operator` | 复合 | `operator_id`, `created_at` | **导出任务中心按操作人 + 时间列表**（ADM-E05 / M06） |
| `coupon` | `idx_coupon_name` | 普通 | `coupon_name` | 券名检索 |
| `coupon` | `idx_coupon_status` | 复合 | `status`, `valid_end_time` | 可用券筛选 + 过期扫描 |
| `coupon` | `idx_coupon_type` | 复合 | `coupon_type`, `status` | 按券类型筛选（MKT 分组） |
| `coupon_grant` | `uk_coupon_grant_no` | 唯一 | `grant_no` | **发放幂等键**（重复提交命中唯一键冲突后转「已发放，跳过」） |
| `coupon_grant` | `idx_coupon_grant_coupon` | 复合 | `coupon_id`, `status` | 券模板维度的发放 / 核销统计 |
| `coupon_grant` | `idx_coupon_grant_user` | 复合 | `user_id`, `status` | **C 端「我的优惠券」列表**（`API-C-106`，P1） |
| `coupon_grant` | `idx_coupon_grant_batch` | 普通 | `batch_no` | 批量发放批次追溯 |
| `coupon_grant` | `idx_coupon_grant_time` | 普通 | `grant_time` | 按发放时间统计 |
| `redeem_code` | `uk_redeem_code` | 唯一 | `code` | **兑换码点查 + 防撞码** |
| `redeem_code` | `idx_redeem_batch` | 复合 | `batch_no`, `status` | **批次列表聚合**（`MKT-06`）与按批次作废 |
| `redeem_code` | `idx_redeem_status` | 复合 | `status`, `valid_end_time` | 过期码扫描 |
| `redeem_code` | `idx_redeem_coupon` | 普通 | `coupon_id` | 按券模板反查兑换码 |
| `notice` | `idx_notice_status_time` | 复合 | `status`, `start_time`, `end_time` | **C 端公告列表**（生效时段过滤） |
| `notice` | `idx_notice_top_sort` | 复合 | `is_top`, `sort` | 置顶优先 + 升序排列 |
| `notice` | `idx_notice_event` | 普通 | `event_id` | 按活动取公告（`notice_type = EVENT`） |
| `notice` | `idx_notice_type` | 复合 | `notice_type`, `status` | 按公告类型筛选 |
| `sensitive_word` | `uk_sensitive_word` | 唯一 | `word` | 词条全局唯一（防重复入库） |
| `sensitive_word` | `idx_sensitive_word_status` | 复合 | `status`, `level` | 加载启用词库 + 按命中动作分组 |
| `signup_checkin` | `idx_signup_checkin_record` | 复合 | `signup_record_id`, `status` | **单条报名的签到流水追溯** |
| `signup_checkin` | `idx_signup_checkin_item` | 复合 | `signup_item_id`, `checkin_time` | 按项目统计签到 |
| `signup_checkin` | `idx_signup_checkin_event` | 复合 | `event_id`, `checkin_time` | 按活动统计签到（`ADM-H` 签到率看板） |
| `signup_checkin` | `idx_signup_checkin_user` | 复合 | `user_id`, `checkin_time` | 按用户统计签到 |
| `signup_checkin` | `idx_signup_checkin_admin` | 普通 | `checkin_admin_id` | **手工补签操作人工作量统计**（SIG-13 审计） |

### 7.8 索引设计要点小结

1. **索引宽度控制**：单表索引不超过 6 个，写密集表（`ticket` / `order` / `verify_record`）控制在 5 个以内，避免写放大。
2. **复合索引最左前缀**：所有 `(event_id, status, ...)` 类索引均按「高选择性 + 高频筛选」顺序排列。
3. **报表聚合索引**：`order(event_id, pay_time, status)`、`ticket(event_id, session_id, status)`、`verify_record(event_id, session_id, verify_time)` 三组为报表核心，缺失将导致全表扫描。
4. **定时任务索引**：`order(status, expire_time)`、`ticket(status, expire_time)`、`transfer_record(status, expire_time)`、`pass(valid_end, status)` 为四类定时任务专用，必须存在。
5. **不建议索引**：`status` 单列在低区分度大表上无独立价值，统一并入复合索引。

---

## 8. 关键约束与唯一性

### 8.1 唯一键清单

| 序号 | 表 | 唯一键 | 业务含义 |
|---|---|---|---|
| 1 | `user` | `user_no` | 用户展示 ID 唯一 |
| 2 | `user` | `openid` | 微信身份唯一 |
| 3 | `realname` | `(user_id, id_card_hash, deleted)` | 同一用户同证件不可重复 |
| 4 | `event_session` | `(event_id, session_date, session_name, deleted)` | 同活动同日同名场次唯一 |
| 5 | `ticket_type` | `(event_id, session_id, name, deleted)` | 活动+场次内票种名唯一 |
| 6 | `cart` | `(user_id, event_id)` | 一用户一活动一车 |
| 7 | `cart_item` | `(cart_id, ticket_type_id, session_id, deleted)` | 车内同票种场次唯一 |
| 8 | `order` | `order_no` | 订单号唯一（兼作微信商户订单号） |
| 9 | `payment_record` | `out_trade_no` | 商户订单号唯一 |
| 10 | `payment_record` | `transaction_id` | **微信交易号唯一（支付幂等键）** |
| 11 | `refund_apply` | `refund_no` | 退款单号唯一 |
| 12 | `ticket` | `ticket_no` | **票券码唯一（核销键）** |
| 13 | `verify_record` | `(ticket_id, entry_seq)` | 同票券同入场序号唯一 |
| 14 | `pass` | `pass_no` | 通行证编号唯一 |
| 15 | `pass` | `pass_apply_id` | 一申请一通行证 |
| 16 | `pass_apply` | `apply_no` | 通行证申请单号唯一 |
| 17 | `transfer_record` | `transfer_no` | 转让单号唯一 |
| 18 | `transfer_record` | `transfer_code` | 领取码唯一（对外暴露，防猜测） |
| 19 | `signup_record` | `signup_no` | 报名单号唯一 |
| 20 | `message_report` | `(message_id, reporter_user_id, deleted)` | 同一用户对同一留言只举报一次 |
| 21 | `admin_user` | `username` | 登录账号唯一 |
| 22 | `admin_role` | `role_code` | 角色编码唯一 |
| 23 | `admin_menu` | `perm_code` | 权限标识唯一 |
| 24 | `admin_role_menu` | `(role_id, menu_id)` | 授权关系唯一 |
| 25 | `admin_user_role` | `(admin_user_id, role_id)` | 角色分配唯一 |
| 26 | `cms_config` | `config_key` | 配置键唯一 |
| 27 | `dict_type` | `dict_code` | 字典编码唯一 |
| 28 | `dict_data` | `(dict_code, value)` | 同一字典内取值唯一 |
| 29 | `message` | `is_top_flag` | **同一活动内最多一条置顶**（`STORED` 生成列 + 唯一索引，见 5.6.1 约束） |
| 30 | `ticket` | `dedup_key` | **一证一票**：同一证件 + 同场次 + 同票种类别最多一张有效票（`STORED` 生成列 + 唯一索引，见 5.4.1 约束） |
| 31 | `pass` | `(event_id, physical_pass_no)` | **同活动内实体通行证编号不可重号**（现场人证比对依据，V4 增补，`uk_pass_physical`） |
| 32 | `export_task` | `task_id` | 对外任务 ID 唯一（导出中心轮询下载） |
| 33 | `coupon_grant` | `grant_no` | **发放幂等键**：业务层按「发放类型 + 券 ID + 批次号 + 用户 ID」确定性生成，重复提交转「已发放，跳过」 |
| 34 | `redeem_code` | `code` | **兑换码唯一 + 防撞码**（安全随机生成） |
| 35 | `sensitive_word` | `word` | 敏感词条全局唯一（防重复入库） |

### 8.2 外键关系说明（**建议不建物理外键**）

| 结论 | 建议 **不创建物理 `FOREIGN KEY`**，仅在应用层与文档中维护逻辑外键关系 |
|---|---|
| **理由 1** | 双应用共享单库，物理外键会把两张表的写入耦合到同一个 DDL 与锁资源上，增加死锁概率（尤其下单事务同时写 `order` / `order_item` / `ticket` / `ticket_type`） |
| **理由 2** | 逻辑删除（`deleted`）与物理外键天然冲突：软删父行后子行外键仍有效，语义混乱 |
| **理由 3** | 数据归档 / 批量清理（如日志归档、活动历史清理）会被外键阻塞 |
| **理由 4** | 未来按域拆库（`ARCHITECTURE.md` 第 10 章）时，物理外键将直接阻断拆分 |
| **替代方案** | ① 所有逻辑外键字段建立普通索引（见第 7 章）；② 应用层在 Service 内做归属校验；③ 定期跑一致性巡检 SQL（孤儿数据检测） |
| **例外** | 纯关联表（`admin_role_menu` / `admin_user_role`）可考虑物理外键，但为口径统一仍建议不建 |

> **权威口径指向**：逻辑外键的完整清单（含**基数、对应索引、约束与级联策略**）见 **5.8 逻辑外键清单**；本节保留架构决策说明，下方 `fk_` 代码块为**速查子集**（仅列父子字段映射），新增或变更关系时须**两处同步**。
> **索引缺口提示**：8.2 节替代方案第 ① 条要求「所有逻辑外键字段建立普通索引」，但第 7 章实际索引清单未覆盖全部外键字段（详见 5.8 各表「对应索引」列标注为「无」的行，共 27 个字段）。该缺口**未在 `schema.sql` 中擅自补建**，列为待评审项上报。

**逻辑外键（`fk_` 标注，仅文档层）清单**：

```
fk_user_realname              realname.user_id            -> user.id
fk_user_order                 order.user_id               -> user.id
fk_event_session              event_session.event_id      -> event.id
fk_ticket_type_event          ticket_type.event_id        -> event.id
fk_ticket_type_session        ticket_type.session_id      -> event_session.id
fk_order_item_order           order_item.order_id         -> order.id
fk_order_item_ticket_type     order_item.ticket_type_id   -> ticket_type.id
fk_payment_order              payment_record.order_id     -> order.id
fk_refund_order               refund_apply.order_id       -> order.id
fk_ticket_order               ticket.order_id             -> order.id
fk_ticket_ticket_type         ticket.ticket_type_id       -> ticket_type.id
fk_ticket_realname            ticket.realname_id          -> realname.id
fk_verify_ticket              verify_record.ticket_id     -> ticket.id
fk_verify_admin               verify_record.verify_admin_id -> admin_user.id
fk_pass_apply                 pass.pass_apply_id          -> pass_apply.id
fk_pass_realname              pass.realname_id            -> realname.id
fk_transfer_ticket            transfer_record.ticket_id   -> ticket.id
fk_signup_record_item         signup_record.signup_item_id -> signup_item.id
fk_signup_material_record     signup_material.signup_record_id -> signup_record.id
fk_message_event              message.event_id            -> event.id
fk_report_message             message_report.message_id   -> message.id
fk_role_menu_role             admin_role_menu.role_id     -> admin_role.id
fk_role_menu_menu             admin_role_menu.menu_id     -> admin_menu.id
fk_user_role_admin            admin_user_role.admin_user_id -> admin_user.id
fk_user_role_role             admin_user_role.role_id     -> admin_role.id
fk_stocklog_tt                stock_adjust_log.ticket_type_id -> ticket_type.id
```

### 8.3 关键业务约束清单

| # | 约束 | 落地位置 | 说明 |
|---|---|---|---|
| C1 | **库存四字段非负** | `StockService` + 应用层断言 | `total_stock` / `sold_stock` / `locked_stock` / `available_stock` 均 `>= 0`，且 `available_stock = total - sold - locked` |
| C2 | **库存字段唯一入口** | `manzhan-domain` `StockService` | 禁止任何直接 `UPDATE ticket_type SET stock...`（`ARCHITECTURE.md` 5.2）；每次变更写 `stock_adjust_log` |
| C3 | **金额非负** | 应用层 | 所有 `*_amount` 字段 `>= 0`；`pay_amount = total_amount - discount_amount`；`paid_amount <= pay_amount`；`refunded_amount <= paid_amount` |
| C4 | **订单状态机不可逆** | `OrderStateMachine` | 合法流转白名单；`PAID` 不可回退 `PENDING_PAY`；非法流转抛异常（`ARCHITECTURE.md` 5.2） |
| C5 | **支付回调幂等** | `uk_payment_transaction_id` | 以微信交易号去重，重复回调直接返回成功 |
| C6 | **核销防重复** | `biz:lock:ticket:verify:{ticketId}` + `ticket.version` + `uk_verify_ticket_seq` | 同一票券同一时刻仅一个核销事务成功 |
| C7 | **入场次数语义** | `ticket.used_count <= ticket.entry_limit` | 核销时若 `used_count >= entry_limit` 则拒绝；普通票 `entry_limit = 1`，VIP 票 = N（D5） |
| C8 | **实名前置** | 应用层 | 下单、核销、转让、通行证申请均要求 `realname.verify_status = VERIFIED`（D2） |
| C9 | **限购累计口径** | `realname.id_card_hash` + `ticket_type.limit_scope` | 按**身份证哈希**在 `limit_scope` 指定维度（活动/场次/票种）累计已购数量，`< ticket_type.limit_per_idcard` 才可下单；单笔数量 `<= limit_per_order` |
| C10 | **退款状态机** | 应用层 + `biz:lock:refund:review:{refundId}` | `APPLIED → FIRST_APPROVED → APPROVED → REFUNDING → REFUNDED`，任一环节可 `→ REJECTED`；不可跳级（D6）；审批与退款执行加分布式锁防并发重复审批 |
| C11 | **报名名额控制** | 应用层 | `signup_item.approved_count <= quota`（`quota` 为空时不限） |
| C12 | **留言交易内容拦截** | `sensitive_word` 词库 + `message.intercept_type` | 命中交易类词按策略 `REJECT`（默认，`message.intercept_action` 已裁决）/ `REVIEW` / `REPLACE`；**无论采用哪种策略都必须落库留痕**（D3）—— 落 `message.hit_sensitive` / `sensitive_words` / `intercept_type` 三字段，并累加 `sensitive_word.hit_count`。**词库存于 `sensitive_word` 表**（V11 增补，§5.7.14），管理端写入后由**应用层**刷新缓存 |
| C13 | **通行证类型受控** | 应用层 | `pass.type` 仅允许七值 `COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` / `STAFF` / `EXHIBITOR` / `PARTNER` / `GUEST` / `PRESS`（D4；2026-09-29 由三值扩展）。七类**一律免门票** |
| C14 | **不可转让对象** | 应用层 | `pass` 不支持转让；`ticket` 仅在 `status = UNUSED` 且未核销时可转让 |
| C15 | **逻辑删除一致性** | MyBatis-Plus `@TableLogic` | 所有业务查询自动追加 `deleted = 0`；日志表不使用逻辑删除 |
| C16 | **凭证二维码版本** | `qr_version` | 补发/挂失后 `qr_version + 1`，旧版本二维码校验失败（ADM-F03） |
| C17 | **管理员账号保护** | 应用层 | `is_super = 1` 的账号不可删除、不可停用、不可自我降权（ADM-A03） |
| C18 | **敏感字段脱敏** | 应用层 | `*_mask` 字段为唯一列表展示来源；明文仅通过 `*_cipher` 解密后二次授权返回（ADM-J03） |
| C19 | **凭证作废语义** | 应用层 | 作废由 `ticket.status = VOIDED` 表示；原因见 `void_reason`（`REFUND` / `ADMIN_VOID`）；`EXPIRED` 仅用于有效期届满 |
| C20 | **转让唯一性与并发** | 应用层 + `biz:lock:transfer:claim:{transferId}` | `transfer_record.ticket_id` **必填**（仅票券可转让）；同一票券同时只允许一条 `PENDING` 转让；领取动作加分布式锁防并发重复领取；**`ticket.transfer_count < transfer_max_times`（默认 1，可配置）方可再次发起转让**（`BR-MSG-010` ⑦，落地字段见 5.4.1） |
| C21 | **签到幂等** | `signup_record.checked_in` + `checkin_time` + `signup_checkin` | 已签到不可重复签到（`checked_in = 1` 时再次签到返回业务异常），**不新增 `signup_record.status` 枚举**。<br>**签到流水另落 `signup_checkin` 表**（V11 增补，§5.7.15）：允许一条报名**多条流水**（`SELF` 自助扫码 / `ADMIN` 手工补签 / `REVOKE` 撤销签到各一行），与 `signup_record` 上的「当前状态」字段**互补而非替代** —— 状态字段服务高频查询，流水服务审计追溯（`SIG-13` 手工补签必填 `checkin_remark` 原因） |
| C22 | **订阅消息幂等** | `signup_record.notify_status` | 审核结果推送以 `notify_status` 控制，`SENT` 后不再重复推送 |
| C23 | **退款失败状态** | `refund_apply.status` | `refund_apply.status` 新增 `FAILED`（退款失败待人工）；`REFUNDING` 重试耗尽后转 `FAILED`，人工可重试回 `REFUNDING` 或降级 `REJECTED`；`fail_reason` / `retry_count` 保留作为失败明细 |
| C24 | **通行证不可转让** | `pass.status` + `transfer_record` | `pass.status` 独立三值（`UNUSED` / `EXPIRED` / `VOIDED`）；`transfer_record` 仅承载票券转让，不设类型字段，无通行证转让记录 |
| C25 | **一证一票（票券唯一性）** | `uk_ticket_identity`（`ticket.dedup_key` 生成列） | 同一 `realname_id` + 同一 `session_id`（通用票以 `0` 为哨兵）+ 同一 `ticket_category` 在**有效期内**（`status` ∈ `UNUSED` / `USED` / `TRANSFERRING` / `TRANSFERRED`）最多一张票；`EXPIRED` / `VOIDED` 后键置 `NULL`，**退票 / 作废后可重新购票**（落地字段见 5.4.1） |

### 8.4 敏感数据存储方案（证件号三字段）

| 字段 | 内容 | 用途 | 安全等级 |
|---|---|---|---|
| `id_card_cipher` | **AES-256-GCM / 国密 SM4** 密文（含随机 IV） | **唯一可还原来源**，仅在实名核验、实名审计授权时解密 | 最高 |
| `id_card_hash` | `HMAC-SHA256(密钥, 证件号)` 十六进制 | **全局唯一约束、限购累计、重复性校验、去重检索**；不可逆 | 中（不可还原） |
| `id_card_mask` | 脱敏串（`110***********1234`） | **列表页、详情页直接展示**，避免解密 | 低 |

- 加密密钥走**环境变量 / KMS**，**不入库、不入 Git**（`ARCHITECTURE.md` 第 9 章）。
- 姓名采用同样三字段思路：`real_name_cipher`（密文）+ `real_name_mask`（脱敏）；姓名不参与检索，故**不设哈希字段**。
- 手机号同样处理：`phone_cipher` + `phone_hash` + `phone_mask`（管理端按手机号精确检索走 `phone_hash`，ADM-E01）。
- 所有 `*_cipher` 字段类型 `VARCHAR(512)`（GCM 密文 + Base64 膨胀预留）。
- 加密算法最终选型（AES-256-GCM 或国密 SM4）**待确认**，取决于合规与运维 KMS 能力。

### 8.5 Redis Key 与数据模型对应关系

> 前缀规范遵循 `ARCHITECTURE.md` 第 7 章；key 清单与 `BUSINESS-RULES.md` 第 4 节一致。

| Redis Key | 前缀归属 | 对应数据模型字段 | 用途 |
|---|---|---|---|
| `biz:stock:ticket_type:{id}` | 双方共用 | `ticket_type.total_stock` / `locked_stock` / `available_stock` | 库存预扣（Lua 原子脚本） |
| `biz:lock:ticket:verify:{ticketId}` | 双方共用 | `ticket.id` / `ticket.version` | 防重复核销（约束 C6） |
| `biz:lock:refund:review:{refundId}` | 双方共用 | `refund_apply.id` / `refund_apply.version` | 防重复审批与重复退款（约束 C10） |
| `biz:lock:transfer:claim:{transferId}` | 双方共用 | `transfer_record.id` / `transfer_record.status` | 防并发重复领取（约束 C20） |
| `biz:lock:job:{任务名}` | 双方共用 | 定时任务（关单/过期/对账） | 定时任务单实例执行（`ARCHITECTURE.md` 第 8 章） |
| `c:session:{userId}` | 仅 C 端 | `user.id` | C 端登录会话 |
| `c:signup:remind:{userId}` | 仅 C 端 | `user.id` | 报名进度提醒订阅 |
| `admin:token:{adminId}` | 仅管理端 | `admin_user.id` | 管理端令牌 |
| `admin:captcha:{uuid}` | 仅管理端 | — | 登录图形验证码（5 分钟有效） |
| `admin:login:fail:{account}` | 仅管理端 | `admin_user.username` | 登录失败锁定计数（5 次锁 15 分钟） |

> **纪律**：`biz:` 前缀 key 只允许通过 `manzhan-domain` 工具类读写，禁止在 Controller 裸写（`ARCHITECTURE.md` 第 7 章）。

---

## 9. 数据量与性能预估

### 9.1 量级测算前提

**场景**：单场 5 万人规模漫展，售票周期 30 天，日均下单峰值 3000 单、活动前 3 天为抢票高峰（峰值 QPS 目标 ≥ 500，`PRD.md` 第 9 章）。

| 假设项 | 取值（示例，非真实业务数据） |
|---|---|
| 到访观众（去重用户） | 5 万人 |
| 注册用户（含未购票） | 6～8 万 |
| 出票量 | 5 万～6 万张（含少量 VIP 多次入场） |
| 订单量 | 3 万～5 万单（客单价 1~2 张为主） |
| 单人平均实名数 | 1.05（少量用户多证件） |
| 报名量 | 1 万～3 万（志愿者 / COSER 等） |
| 留言量 | 1 万～5 万 |
| 核销量 | 5 万～8 万人次（VIP 多次入场推高） |

### 9.2 各表量级预估

| 表 | 单场量级 | 一年 4 场累积 | 增长特性 | 是否需重点优化 |
|---|---|---|---|---|
| `user` | 6～8 万 | 20～30 万 | 线性（跨场复用） | 否 |
| `realname` | 5～8 万 | 20～30 万 | 线性 | **是**（`id_card_hash` 检索 + 加密字段） |
| `event` | 1～2 | 5～10 | 极低 | 否 |
| `event_session` | 3～10 | 20～50 | 极低 | 否 |
| `ticket_type` | 20～50 | 100～300 | 极低 | 否 |
| `banner` | 5～10 | 20～50 | 极低 | 否 |
| `cms_config` | 10～30 | 30～50 | 极低 | 否 |
| `dict_type` / `dict_data` | 50 / 200 | 60 / 300 | 极低 | 否 |
| `cart` | 1～3 万 | 5～10 万 | 会话型，可定期清理 | **是**（失效清理） |
| `cart_item` | 2～6 万 | 10～20 万 | 同上 | **是** |
| `order` | 3～5 万 | 15～25 万 | 线性 | **是**（核心交易表） |
| `order_item` | 6～10 万 | 30～50 万 | 线性 | **是**（销量聚合） |
| `payment_record` | 3～5 万 | 15～25 万 | 线性 | **是**（对账） |
| `refund_apply` | 1～3 千 | 5 千～1 万 | 低（人工审批，量小） | 否 |
| `ticket` | 5～6 万 | 25～35 万 | 线性 | **是**（核销高频读） |
| `verify_record` | 5～8 万 | 25～50 万 | 线性 | **是**（报表聚合） |
| `pass` | 1～3 千 | 5 千～1 万 | 低 | 否 |
| `pass_apply` | 1～3 千 | 5 千～1 万 | 低 | 否 |
| `transfer_record` | 100～1000 | 千级 | 低 | 否 |
| `signup_item` | 5～20 | 50～100 | 极低 | 否 |
| `signup_record` | 1～3 万 | 5～10 万 | 线性 | **是**（审核列表） |
| `signup_material` | 2～6 万 | 10～20 万 | 线性 | **是**（附件存储） |
| `message` | 1～5 万 | 5～20 万 | 线性 | **是**（列表分页 + 审核） |
| `message_report` | 100～1000 | 千级 | 低 | 否 |
| `admin_user` / `admin_role` / `admin_menu` | 数十 / 十级 / 百级 | 不增长 | 极低 | 否 |
| `admin_role_menu` / `admin_user_role` | 数百 / 数十 | 不增长 | 极低 | 否 |
| `admin_operation_log` | 10～50 万/年 | **100 万+/3 年** | 高（每次写操作落一条） | **是**（分区 / 归档） |
| `admin_login_log` | 1～5 万/年 | 10 万+/3 年 | 中 | **是**（归档） |
| `stock_adjust_log` | 1 万～5 万 | 10 万～30 万 | 中高（含下单/支付/关单来源） | **是**（需评估是否记录全部来源） |
| `export_task` | 100～1000 | 千级 | 低（人工触发） | 否 |
| `coupon` | 10～100 | 百级 | 极低 | 否 |
| `coupon_grant` | 1～10 万 | 50 万+ | 线性（每行 = 一张券，可批量发放） | **是**（`issued_count` / `used_count` 冗余计数已避免 count） |
| `redeem_code` | 100～1 万 | 万级 | 低（按批次生成） | 否 |
| `notice` | 10～100 | 百级 | 极低 | 否 |
| `sensitive_word` | 100～1000 | 千级 | 极低 | 否（走缓存） |
| `signup_checkin` | 1～5 万 | 10～25 万 | 线性（含补签 / 撤销流水） | **是**（审计追溯） |

### 9.3 需重点优化的表与策略

| # | 表 | 瓶颈点 | 优化策略 |
|---|---|---|---|
| 1 | `ticket_type` | **抢票并发扣库存** | Redis Lua 预扣 + MySQL 乐观锁最终一致；热点行按票种分片（`biz:stock:ticket_type:{id}`） |
| 2 | `ticket` | 核销入口点查 + 「我的票券」分页 | `uk_ticket_no` 覆盖核销点查；`idx_ticket_user_status` 覆盖列表；列表查询走覆盖索引避免回表 |
| 3 | `order` | 管理端多条件查询 + 报表聚合 | 复合索引覆盖（`event_id, pay_time, status`）；报表走只读事务；后续可上从库（`ARCHITECTURE.md` 5.3） |
| 4 | `order_item` | TOP 票种 / 场次销量聚合 | `idx_oi_tt_event` / `idx_oi_session`；避免 `JOIN order`（`event_id`/`session_id` 已冗余在明细行） |
| 5 | `verify_record` | 核销报表按场次 / 时段 / 人聚合 | 索引已覆盖；数据量增长后按 `verify_time` 月分区 |
| 6 | `admin_operation_log` | 3 年累积百万级且持续写入 | **按 `operate_time` 做 RANGE 月分区**；归档任务每月 1 日迁移冷数据（归属管理端） |
| 7 | `message` | C 端留言板高频读 | `idx_msg_event_status_top` 复合覆盖；热点活动留言走 Redis 缓存列表页 |
| 8 | `cart` / `cart_item` | 会话型数据膨胀 | 定时任务清理 30 天未变更的购物车；失效明细软删 |
| 9 | `stock_adjust_log` | 若记录下单/支付全量流水将快速膨胀 | **建议：手动调整（MANUAL）全量记录；系统来源（ORDER/PAY/CANCEL）仅记录差额汇总或按日聚合**，避免与订单量同级（**待确认**） |
| 10 | `signup_material` | 附件存储压力 | 文件一律外置 OSS/MinIO，库内仅存 key；大文件走 CDN 或签名直传 |

### 9.4 容量与分区建议

| 项 | 建议 |
|---|---|
| **单表告警阈值** | 单表 > 1000 万行或 > 50 GB 触发优化评估 |
| **即时分区对象** | `admin_operation_log`（按 `operate_time` 月分区）、`admin_login_log`（按 `login_time` 月分区） |
| **半年后评估分区** | `verify_record`、`ticket`、`order`（按活动或按 `created_at` 季度分区） |
| **归档策略** | 操作日志留存 ≥ 6 个月（合规要求待确认），超期迁移至 `*_archive` 冷表或对象存储 |
| **读扩展路径** | 报表压力增大时引入只读从库，报表查询切数据源（架构不变，`ARCHITECTURE.md` 5.3） |
| **缓存策略** | `event`（列表/详情）、`ticket_type`（票种+库存）、`cms_config`、`dict_data` 走 Redis；库存走 Redis 预扣（`biz:stock:*`） |

---

## 10. 待确认事项汇总

| # | 事项 | 影响对象 | 建议默认 |
|---|---|---|---|
> 说明：U2、U7 已由 `BUSINESS-RULES.md` 裁决并**关闭**，见下表标注。

| # | 事项 | 影响对象 | 状态与结论 |
|---|---|---|---|
| U1 | `refund_apply` 唯一写入方与 `ARCHITECTURE.md` 5.1「管理端」的歧义 | 第 4 章、5.3.6 | **待确认**：按「C 端仅 INSERT 申请，管理端负责全部流转」执行，建议回填 `ARCHITECTURE.md` |
| U2 | `ticket.status` 是否新增 `VOID`（作废）第六值 | 5.4.1、第 6 章 | **已裁决**（team-lead）：`ticket.status` 新增第六值 **`VOIDED`（已作废）**，原因由 `void_reason`（`REFUND` / `ADMIN_VOID`）承载 |
| U3 | 同一证件号是否允许多账号绑定 | `realname` | 待确认：建议最多绑定 3 个账号，限购按证件累计 |
| U4 | `stock_adjust_log` 是否记录下单/支付全量流水 | 5.7.8、9.3 | 待确认：建议系统来源仅记聚合或按日汇总 |
| U5 | 身份证实名校验渠道（人工 / 三方） | `realname.verify_channel` | 待确认：若接三方需评估合规与成本 |
| U6 | 退款后库存是否回滚、回滚规则 | `ticket_type.refund_rollback_stock` | **已裁决（2026-09-29）**：列默认值 **0（不回滚）** —— 本项目为**展会类**活动，退票不回滚库存（票已售出不补，库存只减不增，退款额照退）；驻场类票种由运营逐票种开启 |
| U7 | `pass` 是否支持转让 / 六态 Tab 是否保留 | 5.4.3、5.4.5、PRD ME-009 | **已裁决（用户确认）：通行证不可转让**。`pass.status` 独立三值（`UNUSED` / `EXPIRED` / `VOIDED`，`USED` 于 2026-09-29 删除）；`transfer_record` 仅承载票券转让、不设类型字段（已删除 `pass_id`）；C 端「我的通行证」收为**三态 Tab**（覆盖 `BUSINESS-RULES.md` 复用六态口径；`USED` 于 2026-09-29 删除后由四态再收为三态） |
| U8 | 微信支付对账单存储方式（入库 or 对象存储） | 新增对账表 | 待确认：本期建议不入库，对象存储 + 差异表（如需另立表） |
| U9 | 优惠券 / 兑换码（PRD ME-010/011、ADM-K）是否本期建表 | 第 4 章表清单、§5.7.10~§5.7.12 | **已建表（2026-10-01，V11 迁移落地）**：Flyway `V11__p1_marketing_cms_tables_and_perms.sql` 已建 `coupon` / `coupon_grant` / `redeem_code` **3 张表**（**不叫 `coupon_template`**，模板即 `coupon`），`schema.sql:1180/1213/1250` 已合并，实际库已建。字段级定义见 §5.7.10~§5.7.12。<br>**注意**：`ARCHITECTURE.md:229` 仍写「P1 延后，本期不建表」，属**上游文档待回填项**（以 `V1__baseline.sql` 与实际库为准）；**C 端侧仅 P1 接口 `API-C-106` / `API-C-107` 消费，本期 P0 的 43 条接口不涉及** |
| U10 | 留言点赞（`message.like_count`）是否本期实现 | 5.6.1 | 待确认：预留字段，本期不实现则置 0 |
| U11 | `transfer_record.status` / `message.status` 枚举值未在 PRD 冻结 | 第 6 章 | **已裁决（2026-09-29）**：采用 `BUSINESS-RULES.md` **D-15**（`transfer_record.status` = `PENDING` / `CLAIMED` / `CANCELLED` / `EXPIRED`，适用范围仅门票）与 **D-10**（`message.status` = `VISIBLE` / `HIDDEN` / `PENDING` / `DELETED`）。**PRD 回填仍待办**（PRD 文本尚未同步这两个枚举），但**编码依据已冻结**，不阻塞实现 |
| U12 | `ticket_type.limit_scope` 限购累计维度的业务取值 | 5.2.3、C9 | **已裁决（2026-09-29）：默认 `PER_TICKET_TYPE`**，由运营按活动配置。计数粒度对齐 `ticket.ticket_category`（与 `uk_ticket_identity` 的证件 × 场次 × 票种类别口径一致）；不得取 `PER_SESSION` / `PER_EVENT` 作为默认，否则唯一约束允许的跨票别放行将不可达 |
| U13 | V10 / V11 增补的 7 张表是否纳入本文档基线 | 第 4 章、§5.7.9~§5.7.15 | **已裁决（2026-10-01）**：**纳入**。表清单由 33 张补为 **40 张**，与 `schema.sql`（`七·补` 节 `:1144`-`:1367`）及实际 MariaDB 库**逐表列名零差异**（`information_schema` 实测）。依据：`IMPLEMENTATION-GAP-AUDIT.md` §5.5 |
| U14 | `export_task` / `notice` / `sensitive_word` / `signup_checkin` 四表的归属域 | 第 4 章「所属域」列 | **已裁决（2026-10-01）**：按「唯一写入方」一律归入**管理域**（与 `schema.sql` 第七·补节物理分组一致），**不新开「营销域 / CMS 域」**，以免打乱 §5.1~§5.7 既有域编号与下游交叉引用。其中 `coupon_grant` 为「双方见约束」（管理端定向/批量发放；C 端兑换码兑换时写入） |

### 10.1 与 `BUSINESS-RULES.md` 的对齐记录

| 对齐项 | 业务规则文档要求 | 本文档处置 |
|---|---|---|
| `ticket.used_count` / `used_at` / `void_reason` / `realname_id` / `version` | 要求新增 | **已采纳**：`entry_count` 更名为 `used_count`，`last_verify_time` 更名为 `used_at`，`void_reason` 改为枚举（`REFUND` / `ADMIN_VOID`）并去掉冗余 `voided` 布尔 |
| `ticket_type.entry_limit` / `limit_per_idcard` / `limit_per_order` / `limit_scope` / `session_bind_type` / `refund_rollback_stock` / `version` | 要求新增 | **已采纳**：`limit_per_identity` 更名为 `limit_per_idcard`；新增 `limit_scope` / `session_bind_type` / `refund_rollback_stock` |
| `order.refunded_amount` | 要求新增 | **已采纳**：原 `refund_amount` 更名为 `refunded_amount` |
| `refund_apply.fail_reason` / `retry_count` / `out_refund_no` | 要求新增 | **已采纳**：新增 `out_refund_no`；`fail_reason` / `retry_count` 作为失败明细。**注**：`refund_apply.status` 的 `FAILED` 取值由 team-lead 另行裁决新增，覆盖 BR 旧口径（约束 C23） |
| `signup_record.return_count` / `checked_in` / `checkin_time` / `notify_status` | 要求新增，签到不增设枚举 | **已采纳**：`submit_count` 更名为 `return_count`，`checkin_status` 改为 `checked_in` 布尔，新增 `notify_status` |
| `realname.id_card_cipher` / `id_card_hash`（HMAC-SHA256） | 要求，禁止明文 | **已采纳**：哈希算法由 SHA-256 改为 **HMAC-SHA256** |
| `event_session.session_date` / `start_time` / `end_time` | 要求 | **已采纳**：字段已存在；补充「跨天场次凌晨时段归属开始日」语义 |
| `pass_apply` 独立表 | 业务侧建议独立 | **已采纳**：本档自始即设计为独立 `pass_apply` 表，无需调整 |
| Redis key 清单 | 与 ARCHITECTURE 前缀规范一致 | **已对齐**：`biz:stock:*` / `biz:lock:ticket:verify:*` / `biz:lock:refund:review:*` / `biz:lock:transfer:claim:*` / `biz:lock:job:*` 均已在本档第 7 / 8 章引用 |

---

> 文档结束。本数据模型为 `schema.sql` 与 `manzhan-domain` 实体映射的直接依据；任何字段级偏离需评审后修订本文档。文中示例数值（票价、库存、量级）均为**示例估算**，非真实业务数据。
