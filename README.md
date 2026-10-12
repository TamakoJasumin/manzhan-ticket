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

### 关键业务规则

- **实名制**：购票、入场、报名通过后发放通行证，三者均需实名；限购按**身份证**累计
- **多次入场**：VIP 票种特权。`ticket_type.entry_limit`（普通票 = 1，VIP 票 = N），普通票首次核销即失效，VIP 票累加至上限才失效
- **通行证**：凭资质人工审核发放的**身份类凭证**（coser 自由行 / 官方摄影师 / 工作人员），**不可转让**
- **退款**：**不支持自助退票**，用户仅可提交申请，后台「客服初审 + 财务复核」两级审批后原路退回
- **留言板**：**纯社区展示，禁止交易类内容**（关键词拦截）；门票转让走官方「领取转让」功能，不依托留言板
- **票券状态**：`UNUSED` / `USED` / `EXPIRED`（自然失效）/ `TRANSFERRING` / `TRANSFERRED` / `VOIDED`（作废）

---

## 四、文档导航

📌 **唯一入口：[`docs/README.md`](docs/README.md)** —— 文档按「设计基线 / 现状快照 / 历史归档 / 专项」四层组织，
并标注每份能否作为现状引用。**请从那里进入，不要直接翻本节。**

需求与设计基线 7 份（🔴 是需求/契约的权威来源，**不代表代码现状**）：

| # | 文档 | 内容 |
|---|---|---|
| 1 | [`docs/PRD.md`](docs/PRD.md) | C 端小程序产品需求（v1.2，Q1–Q18 决策已全部关闭，P0 29 条） |
| 2 | [`docs/PRD-admin.md`](docs/PRD-admin.md) | 管理端产品需求（v1.1，13 个功能模块，P0 44 条） |
| 3 | [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) | 架构设计（v1.1，部署拓扑、数据写入归属、演进路径） |
| 4 | [`docs/DATA-MODEL.md`](docs/DATA-MODEL.md) | 数据模型（**40 张表**字段级定义、54 组枚举、索引设计，**可直接建库**） |
| 5 | [`docs/BUSINESS-RULES.md`](docs/BUSINESS-RULES.md) | 业务规则与状态机（7 个状态机、129 条规则、59 条校验规则；**参数权威登记册**） |
| 6 | [`docs/API-CONTRACT-MINIAPP.md`](docs/API-CONTRACT-MINIAPP.md) | C 端接口契约（63 条：P0 43 + P1/P2 20；87 个错误码） |
| 7 | [`docs/API-CONTRACT-ADMIN.md`](docs/API-CONTRACT-ADMIN.md) | 管理端接口契约（149 条：P0 86 + P1 56 + P2 7；113 个错误码、87 个权限标识） |

**现状与待办 4 份**（✅ 唯一可汇报完成度的来源，引用前须核对快照日期）：

| 文档 | 内容 |
|---|---|
| [`docs/PROJECT-COMPLETENESS-AUDIT-2026-10-12.md`](docs/PROJECT-COMPLETENESS-AUDIT-2026-10-12.md) | 🆕 **三仓完成度实测审计**（最新、最权威） |
| [`docs/MINIAPP-PROGRESS-STATUS.md`](docs/MINIAPP-PROGRESS-STATUS.md) | 小程序进度看板 v3.0（唯一活文档，每次提交必更） |
| [`docs/WECHAT-PAY-OPTIONS-ASSESSMENT.md`](docs/WECHAT-PAY-OPTIONS-ASSESSMENT.md) | 微信支付方案与资质查证（**结论：必须接入普通支付**） |
| [`docs/EXTERNAL-COMPLIANCE-ITEMS.md`](docs/EXTERNAL-COMPLIANCE-ITEMS.md) | 外部依赖与资质材料清单 |

**历史归档**：[`docs/archive/`](docs/archive/) 10 份 —— 已被后续实测推翻的快照，**仅供追溯决策依据，不可作为现状引用**。

原始竞品界面截图存于 [`docs/screenshots/`](docs/screenshots/)，作为需求反推的依据留档（**第三方素材，不得对外传播**）。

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
│       └── db/migration/V1__baseline.sql             全量基线：40 张表 + 全部种子数据
│                                                     （原 schema.sql 与 V14/V15/V16 已并入；15 目录 / 35 菜单 /
│                                                      95 权限点 + 6 角色 + 超管 + C 端演示种子）
├── manzhan-domain/                   ✅ BaseEntity、MyBatis-Plus 拦截器、8 个域包（enforcer 依赖闸门）
├── manzhan-api-c/                    ✅ 小程序端  :8080 ｜ com.manzhan.api.miniapp
├── manzhan-api-admin/                ✅ 管理端    :8081 ｜ com.manzhan.api.admin（唯一执行 Flyway）
├── manzhan-admin-web/                ✅ 管理端前端：Vue3 + Vite + TypeScript + Arco Design Pro（脚手架就绪，代理 /api → :8081）
└── docs/                             ✅ 需求与设计文档
```

> `manzhan-miniapp/`（微信小程序，原生工程）已于 2026-10-08 迁出为独立仓库
> https://github.com/TamakoJasumin/manzhan-miniapp ，不再作为本仓子目录。
> 其历史提交仍保留在本仓 git 记录中。

> `manzhan-common` 中的 `db/migration` 是两个应用共享的唯一一份迁移脚本；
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
| 1 | 搭 Maven 多模块骨架 + 建库跑通（可编译、可启动、MySQL/Redis 连通、Flyway 建出 40 张表与 RBAC 种子数据） | ✅ 已完成 |
| 2 | **先落 `manzhan-api-admin` 的 RBAC 与活动/票种管理** —— 小程序端依赖其产出活动与票种数据，否则无法联调 | ✅ **基本完成**：152 端点 / 37 页业务页全部真实调 API（零 UI 壳子）；收口批次 D0~D2 已交付，**剩余 13 条 UI 缺口**见 [`docs/ADMIN-WEB-CLOSURE-ROADMAP.md`](docs/ADMIN-WEB-CLOSURE-ROADMAP.md) D3~D8 |
| 3 | 小程序端 MVP（浏览 → 下单 → 支付 → 出票 → 核销） | 🔄 **进行中**：C 端 64 端点 + 小程序 19 页壳子 100%（含二维码）；**逐域真实回归未跑、61 处 mock 未回收**（见 [`docs/MINIAPP-LAUNCH-ROADMAP.md`](docs/MINIAPP-LAUNCH-ROADMAP.md)）；支付外部阻塞（商户号） |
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

初始超管账号：`admin` / `Manzhan@2026`（`need_change_pwd=1`，首次登录强制改密）。

管理端前端（manzhan-admin-web）：

```bash
cd manzhan-admin-web
npm install        # 首次
npm run dev        # :5173，已配置 /api 代理到 http://127.0.0.1:8081
npm run build      # 生产构建（build:typecheck 含 vue-tsc 类型检查）
```

---

## 七、隐私与合规提示

- 本项目文档中的实名、支付、手机号等字段均按**加密存储 + 脱敏展示 + 访问审计**设计
- 微信支付密钥、数据库密码等敏感配置**严禁入库**，请通过环境变量或配置中心注入
- `docs/screenshots/` 中的界面截图为第三方产品，仅作内部需求分析留档，**不得用于对外传播**

---

## 八、状态

> 📌 **快照日期 2026-10-12**，依据[`docs/PROJECT-COMPLETENESS-AUDIT-2026-10-12.md`](docs/PROJECT-COMPLETENESS-AUDIT-2026-10-12.md) 实测。
> ⚠️ **两套完成度口径必须分开报**：「代码完成度」= 存在性；「可用完成度」= 真实环境验证过。**严禁混用。**

| 阶段 | 代码完成度 | 可用完成度 | 实测依据 |
|---|---|---|---|
| 需求分析（PRD） | ✅ 100% | — | C 端 18 页 + 管理端 13 模块 |
| 架构设计 | ✅ 100% | — | 双应用隔离、共享单库均成立 |
| 数据模型设计 | ✅ 100% | 🟢 85~90% | 40 表与 `schema.sql` 零差异；V2~V13 版本空洞 + V1 曾半途失败 |
| 业务规则与状态机 | ✅ 100% | 🟡 50~60% | **规则代码已实现**；`e4210f5` 后 4/14 任务落地并验证，其余流转仍不触发 |
| 接口契约 | ✅ 100% | 🟢 85~98% | 管理端 147/149（`942bfe5` 补登记 5 条，144 → 149）；C 端 P0 43/43 + P1/P2 16 条已提交待验（`63d48f8`） |
| 工程骨架 | ✅ 100% | ✅ 可编译 | 4 模块，Java 21 + Spring Boot 3.5.16 |
| 管理端后端 | ✅ 100% | 🟡 95~98% | **152 个端点 / 22 Controller**；缺 3 条 P0（全归因支付未接入） |
| **C 端后端** | ✅ 100% | 🟡 68~72% | **64 个端点**（`63d48f8` 补 16 条 P1/P2，48 → 64；编译/启动未验证，不得计入可用完成度） |
| 管理端前端 | ✅ 100% | 🟢 85~90% | 35/35 页真实接后端，**零 UI 壳子**；契约路径接入 109/128 |
| 小程序前端 | ✅ 96% | 🔴 **62%** | 19 页四件套齐备；二维码已出（`3edcda4`）；**79 处 mock 分支未回收、逐域回归从未跑过** |
| **支付与资金链路** | 🔴 0~10% | 🔴 **0** | **微信支付 SDK 在 pom 中 0 命中**；`WxPayProviderReal` 4 方法全抛异常 |
| **定时任务** | 🔴 **4/14** | 🟢 **4/14** | `e4210f5` 落地 4 个并真机验证（order-timeout-close / ticket-expire / stock-reconcile / refund-retry 壳）；剩 10 个未实现（3 个非支付 admin 任务可排期） |
| 测试 | 🔴 2~5% | 🔴 2~5% | 全项目 **11 个 `@Test`**；`domain`/`api-admin` **无 src/test 目录** |

### 上线阻断项（2026-10-12 晚复核：3 个中 1 个仍硬阻断、1 个大部分解除、1 个已解除）

| # | 阻断项 | 实测事实 |
|---|---|---|
| 1 | **支付默认值不安全** 🔴 仍阻断 | `manzhan.wx.provider` 默认 `stub`，而 `WxPayProviderStub.verifyNotify` **恒返回 true** → 伪造回调即可 0 元出票。同时 `prod`/`remote` 指向的 `WxPayProviderReal` 4 方法全抛异常 |
| 2 | **定时任务 0/14** 🟡 大部分解除 | `e4210f5` 落地 4/14 并真机验证：超时关单 / 票券过期 / 库存对账已激活，退款重试为调度壳（业务体待支付）。剩 10 个：api-c 5 个（order-pay-query / event-finish / signup-notify / transfer-expire / order-completed-batch）+ admin 5 个（refund-query / pay-reconcile / report-precompute / admin-log-archive / signup-item-close） |
| 3 | **管理端 42 项改动未入库** ✅ 已解除 | `d33f935` 全部入库（含 `scripts/verify-tag-color.mjs`），`d3053bb` 回填 admin-web README 并记教训；当前工作区干净 |

### 综合完成度

> **能演示约 85%｜能上线约 25~30%**（支付未接入前不会更高；`e4210f5` / `d33f935` 后自 25% 小幅上调）

📌 **禁止用以下三种口径汇报完成度**（三者都会高估）：任务勾选率、接口覆盖率、文件/方法计数
（`StockService.reconcile()` 等**方法体已存在但无调用方**的「半落地」代码会被全额计入）。

### 待办优先级

| 优先级 | 事项 |
|---|---|
| **P0** | 接微信支付 SDK + `provider` 默认值改启动期 fail-fast（唯一剩余硬阻断；api-c `SecurityConfig` 已于 `60b3b4f` 提交，跨端图片白名单已核对逐条一致） |
| **P1** | 4 个高危定时任务已落地（`e4210f5` ✅）；剩余：admin 侧 3 个非支付任务（`signup-item-close` / `admin-log-archive` / `report-precompute`）+ api-c 5 个 + 管理端前端 14 条契约 UI 入口 |
| **P2** | 小程序：跑完逐域真实回归 → **才**回收 79 处 mock 分支（顺序不可反；二维码已由 `3edcda4` 落地，该前置已满足） |
| **P3** | `domain` / `api-admin` 建 test 骨架，优先资金链路（支付验签 / 退款状态机 / 库存幂等） |

📌 **参数现状**：`BUSINESS-RULES.md` §10.1（39 个参数）/ §10.2（16 个决策点）**已全量冻结**，是参数的权威登记册。
业务参数冲突时以该文档为准。
