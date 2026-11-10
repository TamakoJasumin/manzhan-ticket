# 漫展票务小程序 · manzhan-ticket

> 面向漫展（ACG 展会）的**票务 + 活动报名**一体化系统
> 微信小程序 C 端 + Web 管理端 + Java 后端（双应用独立部署）
> 📦 本仓库仅含**后端**（Java / Maven 多模块），两个前端均为**平级独立仓库**：
> - Web 管理端 → https://github.com/TamakoJasumin/manzhan-admin-web
> - 微信小程序 C 端 → https://github.com/TamakoJasumin/manzhan-miniapp（2026-10-08 起从本仓拆出，微信原生、无构建步骤）

项目以竞品「良牙文化」小程序的界面为功能对标基线，完成从需求反推到接口契约的完整设计。当前处于**编码阶段**：设计文档已全部交付，**检查点 1（工程骨架 + 建库跑通）已完成**，业务编码自检查点 2 起推进。

---

## 一、项目定位

一句话：**让观众在小程序里完成「看活动 → 买票 → 支付 → 出示二维码入场」，让主办方在后台完成「配活动 → 配票种库存 → 审报名 → 核销 → 对账」的完整闭环。**

三条正交产品目标：

1. **完成票务线上闭环** —— 浏览活动 → 选票种 → 下单 → 微信支付 → 出电子票 → 现场扫码核销
2. **承载活动报名与审核** —— 发布志愿/招募类项目，用户提交资质材料，运营侧审核并推送进度
3. **构建用户资产与复访入口** —— 以「票券 / 订单 / 实名 / 通行证 / 优惠券」沉淀用户资产

---

## 二、系统组成

| 端 | 形态 | 技术栈 | 端口 |
|---|---|---|---|
| C 端 | 微信小程序（原生 WXML/WXSS/JS） | 微信小程序原生 | — |
| 管理端 | Web 后台（PC 为主 + 移动端响应式） | Vue3 + Vite + TypeScript + Arco Design Pro + Pinia + ECharts | — |
| 后端 · 小程序服务 | Spring Boot 应用 | Java 21 + Spring Boot 3.5 + MyBatis-Plus | **8080** |
| 后端 · 管理端服务 | Spring Boot 应用 | Java 21 + Spring Boot 3.5 + MyBatis-Plus | **8081** |

数据层：MySQL 8.0（**共享单库** `manzhan_ticket`）+ Redis + MinIO/OSS。
接入层：Nginx（唯一对外入口，应用端口只监听本机）。

---

## 三、核心技术决策

| 决策 | 结论 | 说明 |
|---|---|---|
| 服务拆分 | **双应用独立部署** | `manzhan-api-c`(:8080) / `manzhan-api-admin`(:8081) 两个独立进程，可独立发版、独立扩容、故障隔离 |
| 数据库 | **共享单库** | 两应用共用 `manzhan_ticket`，避免跨库 JOIN 阻抗 |
| 服务间通信 | **不做 RPC** | 靠共享库 + 共享 `manzhan-domain` 领域层协作，无跨服务事务 |
| 鉴权 | **双体系隔离** | C 端 `user`（微信登录）与 `admin_user`（账号密码）物理分离，JWT 密钥不同、互不通用 |
| 领域层 | 共享 `manzhan-domain` | 业务规则只有一份实现；domain 内禁止引入 Web/Security 依赖 |
| 多租户 | **不做** | 单体主办方自营，不引入 `tenant_id` |
| 数据库迁移 | **Flyway 基线 + 增量迁移** | `db/migration/` 现为 4 个文件：`V1__baseline.sql`（基线 43 表 + 种子）与 `V2__field_event.sql` / `V3__field_control.sql` / `V4__menu_dir_regroup.sql`；2026-11-11 实测库内 **51 张表**（含 `flyway_schema_history`），仍仅 api-admin 执行 |

### 关键业务规则

- **实名制**：购票、入场、报名通过后发放通行证，三者均需实名；限购按**身份证**累计
- **多次入场**：VIP 票种特权。`ticket_type.entry_limit`（普通票 = 1，VIP 票 = N），普通票首次核销即失效，VIP 票累加至上限才失效
- **通行证**：凭资质人工审核发放的**身份类凭证**（八类：coser 自由行 / 官方摄影师 / 志愿者 / 工作人员 / 摊位摊主 / 合作伙伴 / 嘉宾 / 媒体），**不可转让**
- **退款**：**不支持自助退票**，用户仅可提交申请，后台「客服初审 + 财务复核」两级审批后原路退回
- **留言板**：**纯社区展示，禁止交易类内容**（关键词拦截）；门票转让走官方「领取转让」功能，不依托留言板
- **票券状态**：`UNUSED` / `USED` / `EXPIRED`（自然失效）/ `TRANSFERRING` / `TRANSFERRED` / `VOIDED`（作废）

---

## 四、文档导航

📌 **正式文档共 9 份**（2026-10-15 首轮合并 15 份 → 6 份；2026-10-19 二次收敛：
补入测试指南 / UI 稿 / UI 基线，同时把已并入 `ARCHITECTURE.md` 的 `DATA-MODEL.md`、
三份专项设计与四张类图时序图移入 `docs/archive/legacy/`。原文一律保留，不删内容）：

| 文档 | 性质 | 作用 |
|---|---|---|
| `README.md`（本文件） | 入口 | 项目总览、快速开始、维护纪律 |
| [`docs/PRD.md`](docs/PRD.md) | 🔴 需求基线 | C 端 + 管理端产品需求（原 `PRD.md` + `PRD-admin.md`） |
| [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) | 🔴 设计基线 | 架构设计 + 数据模型字段级（基线 43 表；V2~V4 另增 8 表，正文数字是 2026-10 设计快照，以文首「现状速查」框为准） |
| [`docs/BUSINESS-RULES.md`](docs/BUSINESS-RULES.md) | 🔴 规则基线 | 状态机与**冻结参数权威登记册**，引用优先级最高 |
| [`docs/API-CONTRACTS.md`](docs/API-CONTRACTS.md) | 🔴 契约基线 | 管理端 149 条 + C 端接口契约（原 `API-CONTRACT-ADMIN.md` + `API-CONTRACT-MINIAPP.md`） |
| [`docs/ROADMAP-AND-STATUS.md`](docs/ROADMAP-AND-STATUS.md) | ✅ 现状与待办 | 两份路线图 + 进度看板 + 完整度审计 + 外部合规事项 + 12 份历史归档 |
| [`docs/TESTING-DEBUG-GUIDE.md`](docs/TESTING-DEBUG-GUIDE.md) | 🔧 操作指南 | 怎么跑起来 / 怎么把接口调通 / 出问题先看哪里（HOWTO，不定义需求也不报进度） |
| [`docs/UI-SCREENS.html`](docs/UI-SCREENS.html) | 🎨 视觉基线 | **22 屏设计稿**（P1~P5），单文件、双击即看；实现以此为准 |
| [`docs/UI-BASELINE.md`](docs/UI-BASELINE.md) | 🎨 视觉验收 | 全局口径表 + 22 页逐页验收点 + **8 条「有意偏离稿子」清单** + 截图要求 |

速记（省一次跳转）：

- 需求与契约 → `docs/PRD.md` / `docs/API-CONTRACTS.md`
- 完成度只认 → `docs/ROADMAP-AND-STATUS.md` **第四篇**（完整度审计，文首含 2026-10-14 复核块）
- 外部材料（商户号 / 模板 ID / 域名 / 演出许可证）→ `docs/ROADMAP-AND-STATUS.md` **第六篇**
- 怎么跑 / 怎么调 / 出问题看哪里 → `docs/ROADMAP-AND-STATUS.md` **第五篇**
- 视觉怎么长 → `docs/UI-SCREENS.html`（稿）+ `docs/UI-BASELINE.md`（验收口径与有意偏离）
- 原始竞品界面截图 → `docs/screenshots/`（第三方素材，**不得对外传播**；仓库为 private，故随仓入库）

> 📌 **引用优先级**：`BUSINESS-RULES.md` §10.1（冻结参数） > `ARCHITECTURE.md` 第二篇（字段） > `API-CONTRACTS.md`（接口） > `PRD.md`（需求）。参数口径冲突时以 `BUSINESS-RULES.md` 为准。

### 维护纪律（三条硬规则）

1. **易变数字必须复测后落笔。** 路径、HEAD、提交数、文件数、行数、接口数、表数量 —— 全部来自实跑命令。
2. **两套完成度口径必须分开报。** 「代码完成度」= 文件/接口存在性；「可用完成度」= 真实环境验证过。**严禁用前者冒充后者。**
3. **「验过才算完成」。** 任何任务勾选为完成前，必须附真实环境验证证据；否则只能标🟡 部分。
4. **施工文档在任务落地后即删除**（如两份路线图的全部批次完成后），追溯历史用 `git`。

### 其他资产（非 Markdown）

| 路径 | 内容 |
|---|---|
| `manzhan-common/src/main/resources/db/migration/` | **迁移目录（4 个文件）**：`V1__baseline.sql` 为基线 43 表权威 DDL + 种子，V2~V4 为增量；**已应用的 V1 严禁改动**（Flyway checksum 校验） |
| `docs/tests/seed_demo_data.sql` | **唯一 SQL 填充文件**：1 万用户示例数据（约 31MB，gitignore，由 `scripts/gen_demo_dataset.py` 生成；说明见 `docs/tests/DEMO-DATASET.md`） |
| `scripts/gen_demo_dataset.py` | 示例数据生成器（`--reset --scale --apply --verify --stats --seed-me`） |
| `scripts/reseed_demo.ps1` | 一键重灌（备份 → 生成 → 导入 → 42 项校验 → 清 Redis） |
| `scripts/refresh_demo_schedule.sql` | **演示档期刷新**：以执行当天为锚，把活动/场次/票种平移到最近半个月并同步状态；可重复执行，建库或演示前跑一次（见 `docs/TESTING-DEBUG-GUIDE.md` §8.6） |
| `reinit-db.ps1` | 一键重建本地库（DROP → CREATE → 执行基线） |
| `docs/archive/` | 归档区：`legacy/`（已并入主文档的旧稿 + 类图时序图）、`root/`（容器根目录的中间产物与专项分析） |
| `docs/screenshots/` | 竞品界面截图（第三方，仅内部留档；**仓库 private，随仓入库**） |

---

## 五、工程结构

实际落地的结构（✅ = 检查点 1 已建；⬜ = 后续检查点待建）：

```
manzhan-ticket/                       (parent pom · Java 21 · Spring Boot 3.5.16)
├── pom.xml                           ✅ 统一依赖版本管理
├── manzhan-common/                   ✅ 统一响应体 R<T>、异常体系、traceId、Redis 配置、Web 横切自动装配
│   └── resources/
│       ├── application-shared.yml                    两端共用的公共配置
│       ├── META-INF/spring/...AutoConfiguration.imports
│       └── db/migration/                            V1__baseline.sql（基线 43 表）+ V2~V4 增量，共 4 文件
│                                                     （schema.sql、V14/V15/V16、V2~V8 已陆续并入；
│                                                      16 目录 / 37 菜单 / 103 权限点 + 6 角色 + 超管）
├── manzhan-domain/                   ✅ BaseEntity、MyBatis-Plus 拦截器、8 个域包（enforcer 依赖闸门）
├── manzhan-api-c/                    ✅ 小程序端  :8080 ｜ com.manzhan.api.miniapp
├── manzhan-api-admin/                ✅ 管理端    :8081 ｜ com.manzhan.api.admin（唯一执行 Flyway）
├── manzhan-admin-web/                ✅ 管理端前端：Vue3 + Vite + TypeScript + Arco Design Pro（脚手架就绪，代理 /api → :8081）
└── docs/                             ✅ 需求与设计文档（正式 9 份，见「文档导航」）
```

> `manzhan-miniapp/`（微信小程序，原生工程）已于 2026-10-08 迁出为独立仓库
> https://github.com/TamakoJasumin/manzhan-miniapp ，不再作为本仓子目录。
> 其历史提交仍保留在本仓 git 记录中。

> `manzhan-common` 中的 `db/migration` 是两个应用共享的唯一一份迁移脚本（2026-11-11 实测 4 个文件：V1 基线 + V2~V4 增量）；
> **只有 `manzhan-api-admin` 引入 Flyway 并执行迁移**，C 端不引入该依赖，从物理上杜绝双进程重复迁移。

`manzhan-domain` 按域分包，为将来拆微服务预留切割线（包已建，含 `mapper` 子包）：

```
domain/
├── user/       用户与实名
├── event/      活动、场次、票种、库存
├── order/      订单、支付、退款
├── ticket/     票券、通行证、核销
├── signup/     报名项目与记录
├── message/    留言
├── marketing/  优惠券、兑换码、转让
└── admin/      RBAC、日志、字典（仅管理端扫描）
```

---

## 六、实施顺序

按**检查点**推进，每步可独立验证后再继续：

| 检查点 | 内容 | 状态 |
|---|---|---|
| 1 | 搭 Maven 多模块骨架 + 建库跑通（可编译、可启动、MySQL/Redis 连通、Flyway 建出 51 张表——基线 43 + 增量 8，含迁移历史表——与 RBAC 种子数据） | ✅ 已完成 |
| 2 | **先落 `manzhan-api-admin` 的 RBAC 与活动/票种管理** —— 小程序端依赖其产出活动与票种数据，否则无法联调 | ✅ **基本完成**：152 端点 / 37 页业务页全部真实调 API（零 UI 壳子）；收口批次 D0~D2 已交付，**剩余 13 条 UI 缺口**见 [`docs/ROADMAP-AND-STATUS.md`](docs/ROADMAP-AND-STATUS.md) 第二篇 D3~D8 |
| 3 | 小程序端 MVP（浏览 → 下单 → 支付 → 出票 → 核销） | 🔄 **进行中**：C 端实测 61 端点 + 小程序 25 页（含二维码）；**逐域真实回归未跑、111 处 `useMock` 命中（含注释）未回收**，但 `useMock` 默认已为 false（见 [`docs/ROADMAP-AND-STATUS.md`](docs/ROADMAP-AND-STATUS.md) 第一篇）；支付外部阻塞（商户号） |
| 4 | 管理端增强（退款审批、核销、报名审核、报表对账） | 🔄 **部分完成**：核销台 / 退款审批 / 报名审核 / 留言已上线；**对账 RPT-03/04 阻塞于微信支付** |

### 本地启动

```bash
# 1) 准备本地 profile（application-local.yml 被 gitignore 忽略，仓库只留 .example 模板）
cp manzhan-api-admin/src/main/resources/application-local.yml.example \
   manzhan-api-admin/src/main/resources/application-local.yml
cp manzhan-api-c/src/main/resources/application-local.yml.example \
   manzhan-api-c/src/main/resources/application-local.yml
#   然后填入本机数据库凭据

# 2) 建库（Flyway 不负责建库，只负责建表）
mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS manzhan_ticket \
  DEFAULT CHARACTER SET utf8mb4 DEFAULT COLLATE utf8mb4_0900_ai_ci;"

# 3) 构建与启动
mvn clean package -DskipTests
java -jar manzhan-api-admin/target/manzhan-api-admin-1.0.0-SNAPSHOT.jar   # :8081，先启动以完成迁移
java -jar manzhan-api-c/target/manzhan-api-c-1.0.0-SNAPSHOT.jar           # :8080

# 4) 验证
curl http://127.0.0.1:8081/actuator/health   # 期望 status=UP，db / redis 均 UP
```

> ⚠️ **增量构建不会清理 `target/classes` 里的旧资源**。2026-10-15 合并迁移时曾因增量构建导致 jar 内残留已删除的 V2~V8 文件、Flyway 重复执行报错；**迁移目录有变动时必须 `mvn clean package`**。

初始超管 `admin` / `Manzhan@2026` **已失效**（2026-11-10 实测登录返回 `40012`）。需要验收账号时按
[`docs/TESTING-DEBUG-GUIDE.md`](docs/TESTING-DEBUG-GUIDE.md) §2.1 建临时超管，或用自己已有的运营账号。

本地演示数据（可选）：用 `scripts/gen_demo_dataset.py` 生成 `docs/tests/seed_demo_data.sql` 后导入
（1 万用户示例数据；该文件 gitignore，**仅限本地库**。旧的 `docs/tests/seed.sql` 已于 2026-10-23 删除，
不要再用那条命令；完整说明见 `docs/tests/DEMO-DATASET.md`）。

> ⚠️ **演示档期会过期**：基线种子里的活动日期是绝对值，过季后会出现「ON_SALE 但已结束、票种不可售」。
> 建库或演示前执行一次 `mysql -u root -p manzhan_ticket < scripts/refresh_demo_schedule.sql`
> （以当天为锚平移到最近半个月，可重复执行；2026-11-11 实测刷新后活动 1 可正常下单）。

管理端前端（manzhan-admin-web）：

```bash
cd manzhan-admin-web
npm install        # 首次
npm run dev        # :5173，已配置 /api 代理到 http://127.0.0.1:8081
npm run build      # 生产构建（build:typecheck 含 vue-tsc 类型检查）
```

> ☁️ **线上部署**有两条路线，互不影响：
> - 微信云托管（镜像由 GitHub Actions 构建，云托管只负责发布）：见 [`deploy/WXCLOUD.md`](deploy/WXCLOUD.md)；
> - 单机 1Panel + Docker Compose：见 [`deploy/README.md`](deploy/README.md)。

---

## 七、隐私与合规提示

- 本项目文档中的实名、支付、手机号等字段均按**加密存储 + 脱敏展示 + 访问审计**设计
- 微信支付密钥、数据库密码等敏感配置**严禁入库**，请通过环境变量或配置中心注入
- `docs/screenshots/` 中的界面截图为第三方产品，仅作内部需求分析留档，**不得用于对外传播**；
  该目录随仓入库（仓库为 private，2026-10-20 决策）。**仓库转 public 前必须先清理**：
  `git filter-repo --path docs/screenshots --invert-paths`

---

## 八、状态

> 📌 **快照日期 2026-10-12，2026-10-23 复核刷新**，依据 [`docs/ROADMAP-AND-STATUS.md`](docs/ROADMAP-AND-STATUS.md) 第四篇实测。
> ⚠️ **两套完成度口径必须分开报**：「代码完成度」= 存在性；「可用完成度」= 真实环境验证过。**严禁混用。**

| 阶段 | 代码完成度 | 可用完成度 |
|---|---|---|
| 需求 / 架构 / 数据模型 / 契约 | ✅ 100% | 🟢 85~98% |
| 管理端后端（152 端点） | ✅ 100% | 🟡 95~98%（缺 RPT-03/04，阻塞对账） |
| C 端后端（64 端点） | ✅ 100% | 🟡 68~72%（编译/冒烟已过，逐域回归未跑） |
| 管理端前端（35 页零壳子） | ✅ 100% | 🟢 85~90% |
| 小程序前端（19 页） | ✅ 100% | 🔴 62%（61 处 mock 未回收、回归未跑） |
| 支付与资金链路 | 🟡 SDK 已接入 | 🔴 真实起调 0（商户号材料未到位） |
| 定时任务 | 10/14 | 🟢 10/14（`event-finish` / `order-completed-batch` 于 2026-10-23 落地并有集成测试；剩余 4 个全部阻塞微信支付 / 订阅消息资质） |
| 测试 | 🔴 2~5% | 🟢 api-c 新增 event-finish / order-completed-batch 全上下文集成测试（3 用例，@Transactional 零数据痕迹）；整体覆盖率仍低 |

### 上线阻断项（2026-10-14 复核）

| # | 阻断项 | 实测事实 |
|---|---|---|
| 1 | **商户号材料** 🔴 唯一硬阻断 | SDK 已接入、`WxPayProviderReal` 四方法已实现、fail-fast 守门已落地；缺 mchId / APIv3 密钥 / 证书，真实验签与退款未跑过一笔 |
| 2 | **小程序逐域回归 + mock 回收** 🟡 | 顺序不可反：回归全绿 → 才回收 61 处 mock（见 `docs/ROADMAP-AND-STATUS.md` 第一篇） |
| 3 | 域名 / 演出许可证 / 订阅模板 ID | 外部材料，见 [`docs/ROADMAP-AND-STATUS.md`](docs/ROADMAP-AND-STATUS.md) 第六篇 |

### 综合完成度

> **能演示约 85%｜能上线约 25~30%**（支付材料到位 + 回归跑完前不会更高）。

📌 **禁止用以下三种口径汇报完成度**（三者都会高估）：任务勾选率、接口覆盖率、文件/方法计数。
完整待办优先级（P0~P5）与逐项实测依据见 `docs/ROADMAP-AND-STATUS.md` 第四篇 §4。
