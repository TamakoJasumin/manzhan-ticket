# 漫展票务项目 架构设计文档

> 🔴 **本文是「设计基线」，不是现状报告。**
> **现状（2026-10-12 实测）**：后端 55~65%｜管理端 85~90%｜小程序可用 62%｜**能上线约 25%**
> → 逐项实测数据见 [`PROJECT-COMPLETENESS-AUDIT-2026-10-12.md`](PROJECT-COMPLETENESS-AUDIT-2026-10-12.md)
>
> **本文与现状的已知差异（2026-10-12 实测）**：
> | 项 | 本文设计 | 实测现状 |
> |---|---|---|
> | §8 定时任务 | api-c 8 个 + admin 6 个 = 14 | 🟡 **4/14 已落地**（`e4210f5`：order-timeout-close / ticket-expire / stock-reconcile / refund-retry，已有真机日志；`manzhan.job.enabled` 仅 prod/remote 置 true，其余 10 个未实现） |
> | 双应用隔离 | 双端口、双鉴权体系 | ✅ 成立（双密钥、主体表、过滤链均隔离） |
> | 共享单库 | `manzhan_ticket` | ✅ 成立（40 表，`schema.sql` 与 `V1__baseline.sql` 完全一致） |
> | 环境分档 | local/dev/demo/prod/remote | ✅ 成立且设计水准较高（`demo` 档有三重 profile 守门） |
>
> ⚠️ **§8 的14 个任务不是"待办"而是"生产阻断项"** —— 过期票仍可核销 = 直接资损。
> ⚠️ 支付相关设计（`prod`/`remote` 用 `provider: real`）**尚未可运行**：微信支付 SDK 在 pom 中 **0 命中**，
> `WxPayProviderReal` 4 个方法全抛 `WxPayNotImplementedException`。
>
> ---
>
> 版本：v1.1 ｜ 日期：2026-09-28 ｜ 关联文档：`docs/PRD.md`（C 端小程序 v1.2）、`docs/PRD-admin.md`（管理端 v1.1）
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
- **敏感词词表缓存**（✅ 2026-10-12）：各实例本地缓存启用词表（`SensitiveWordCacheSupport`，domain 层、两端共用），读路径零 DB 开销；管理端 `MSG-05/06` 写词库后 evict 自身 + 经 RTopic `biz:sensitive:refresh:topic` 广播所有实例失效。**pub/sub 是 fire-and-forget**，丢失场景由 60s 本地 TTL 兜底最终一致 —— 因此广播失败只记日志不阻断业务，且**写路径若将来加 `@Transactional` 必须把 publish 挪到 afterCommit**。将来匹配算法升级 Aho-Corasick 时只换缓存值（词表 → 自动机），失效机制不动。验证流程见 `TESTING-DEBUG-GUIDE.md` §6.3。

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
- 本机开发注意：3306 端口实际由 **MariaDB 12.1** 提供服务，故 `local` 使用 MariaDB 驱动 + `jdbc:mariadb://`；`dev/remote/prod` 仍按技术栈使用 MySQL 8 驱动 + `jdbc:mysql://`。两个驱动同时存在于 classpath，由 profile 决定实际使用哪个。`utf8mb4_0900_ai_ci` 在 MySQL 8.0 与 MariaDB 12.1 上均已实测可用，因此 `schema.sql` 无需为兼容性降级排序规则。

**Flyway 归属（硬性）**

- 迁移脚本只有一份，放在 `manzhan-common/src/main/resources/db/migration/`（两个应用共同依赖 common，天然可见）。
- 只有 `manzhan-api-admin` 引入 Flyway 并设 `spring.flyway.enabled: true`；C 端 `enabled: false` 且**不引入依赖**。
- **2026-10-12：收敛为单一 SQL 初始化文件 `V1__baseline.sql`**（原 `docs/schema.sql`、`V14__c_demo_seed_banner`、`V15__c_demo_seed_cover`、`V16__normalize_image_url` 均已删除）。V14/V15/V16 的内容按原顺序（seed banner → 修 cover → URL 归一化）并入基线末尾，**行为等价**；对应地 `flyway_schema_history` 中 version 14/15/16 三行已清理。`reinit-db.ps1` 改为直接执行 `V1__baseline.sql`。⚠️ **该改动尚未入库（在途）**。
- **2026-10-09：迁移压缩为单一全量基线 `V1__baseline.sql`**（原 V1–V14 逐版本脚本已删除）。改结构或种子时**只改 `V1__baseline.sql` 一处**，不再需要同步双源（已剥离 DB 级语句 `CREATE DATABASE` / `USE` / `SET NAMES` / `SET FOREIGN_KEY_CHECKS` / `IF NOT EXISTS`）。
  - 压缩理由：产品尚未上线、无生产库需要按版本升级；逐版本迁移的成本（每加一个权限点就要新开一个永不重放的迁移文件，且 `V1~V11` 的 `admin_role_menu` 授权与后续收回彼此叠加）已高于其价值。
  - 代价：失去按版本增量升级与回滚能力；代价可接受的前提是**上线前把基线冻结**。
- `baseline-on-migrate: true` 必须与 **`baseline-version: 1`** 成对出现：
  - 空库（零张表）→ Flyway 视作全新，执行 `V1__baseline.sql` 建表灌种子；
  - 非空库且无历史（手工跑过 `V1__baseline.sql`，或旧迁移链建过库）→ 自动记为「V1 已应用」并跳过，**不重复建表**；
  - ⚠️ **不能设 0**：设 0 时非空库被记为「V0 已应用」，但 Flyway 仍会执行 V1 ⇒ 在已有表的库上重复 `CREATE TABLE` 直接报错。
- 旧迁移链（V1–V14 逐版本）建过库的环境需**一次性重置历史**（先备份）：`DELETE FROM flyway_schema_history;` 然后重启，Flyway 会自动 baseline 到 1。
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
| 2 | `docs/PRD-admin.md` | v1.1 | 管理端需求（PC Web + 移动端响应式） |
| 3 | `docs/ARCHITECTURE.md` | v1.1 | 本文档（架构基线） |
| 4 | `docs/DATA-MODEL.md` | — | 数据模型与字段级设计 |
| 5 | `docs/BUSINESS-RULES.md` | — | 业务规则与状态机 |
| 6 | `docs/API-CONTRACT-MINIAPP.md` | — | C 端接口契约 |
| 7 | `docs/API-CONTRACT-ADMIN.md` | — | 管理端接口契约 |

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
│       └── db/migration/V1__baseline.sql        全量基线：40 张表 + 全部种子数据
│                                                （原 docs/schema.sql + V14/V15/V16 已并入；15 目录 / 35 菜单 /
│                                                 95 权限点 + 6 角色 + 超管账号 + C 端演示种子）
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
