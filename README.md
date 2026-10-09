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

需求与设计已全部完成，另附开工评估，共 9 份：

| # | 文档 | 内容 |
|---|---|---|
| 1 | [`docs/PRD.md`](docs/PRD.md) | C 端小程序产品需求（v1.2，Q1–Q18 决策已全部关闭，P0 29 条） |
| 2 | [`docs/PRD-admin.md`](docs/PRD-admin.md) | 管理端产品需求（v1.1，13 个功能模块，P0 44 条） |
| 3 | [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) | 架构设计（v1.1，部署拓扑、数据写入归属、演进路径） |
| 4 | [`docs/DATA-MODEL.md`](docs/DATA-MODEL.md) | 数据模型（33 张表字段级定义、54 组枚举、索引设计，**可直接建库**） |
| 5 | [`docs/BUSINESS-RULES.md`](docs/BUSINESS-RULES.md) | 业务规则与状态机（7 个状态机、129 条规则、59 条校验规则） |
| 6 | [`docs/API-CONTRACT-MINIAPP.md`](docs/API-CONTRACT-MINIAPP.md) | C 端接口契约（43 个接口全展开、87 个错误码） |
| 7 | [`docs/API-CONTRACT-ADMIN.md`](docs/API-CONTRACT-ADMIN.md) | 管理端接口契约（85 个 P0 接口、113 个错误码、87 个权限标识） |
| 8 | [`docs/ARCHITECTURE-C-EXPANSION.md`](docs/ARCHITECTURE-C-EXPANSION.md) | C 端增量建设 + 管理端缺口补全架构设计（v1.0，5 任务制、微信 Provider 桩、存储抽象；附 [类图](docs/class-diagram-c.mermaid) / [时序图](docs/sequence-diagram-c.mermaid)） |
| 9 | [`docs/KICKOFF-ASSESSMENT.md`](docs/KICKOFF-ASSESSMENT.md) | **开工评估**（v1.0，C 端就绪度实测、管理端 92% 量化、11 项缺口清单、批次建议、待拍板事项） |

原始竞品界面截图存于 [`docs/screenshots/`](docs/screenshots/)，作为需求反推的依据留档。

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
│                                                     （由 docs/schema.sql 派生；15 目录 / 35 菜单 /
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
| 1 | 搭 Maven 多模块骨架 + 建库跑通（可编译、可启动、MySQL/Redis 连通、Flyway 建出 33 张表与 RBAC 种子数据） | ✅ 已完成 |
| 2 | **先落 `manzhan-api-admin` 的 RBAC 与活动/票种管理** —— 小程序端依赖其产出活动与票种数据，否则无法联调 | 🔄 进行中 —— **P0 需求全部闭环（79 接口 + 11 页面）**：auth / 系统管理 / 活动 / 票种 / 订单 / 退款审批 / 票券 / 核销 / 报名 / 留言 / 用户；剩余 P1/P2（看板、营销、内容、报表、导出类、活动审核流、文件上传）⬜ |
| 3 | 小程序端 MVP（浏览 → 下单 → 支付 → 出票 → 核销） | ⬜ 未开始 |
| 4 | 管理端增强（退款审批、核销、报名审核、报表对账） | ⬜ 未开始 |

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

| 阶段 | 状态 |
|---|---|
| 需求分析（PRD） | ✅ 完成 |
| 架构设计 | ✅ 完成 |
| 数据模型设计 | ✅ 完成 |
| 业务规则与状态机 | ✅ 完成 |
| 接口契约 | ✅ 完成 |
| 工程骨架（检查点 1） | ✅ 完成 —— 4 模块可编译打包（Java 21 + Spring Boot 3.5.16）；MySQL 与 Redis 连通；Flyway 已建出 33 张表 + 6 角色 + 84 权限点 + 超管账号 |
| 管理端后端（检查点 2） | ✅ **≈92%** —— 139 个 mapping / 20 个控制器（契约 143 条）；domain 层 132 文件 / 11450 行 |
| 管理端前端 | ✅ 完成 —— 36 个业务菜单页全部真实化，无占位页；`npm run build` 通过 |
| C 端后端（检查点 3） | ⬜ 未开工 —— 仅 215 行骨架（启动类 + 4 个 config）；⚠️ **当前无法启动**（`@ComponentScan` 扫描冲突，见 [`docs/KICKOFF-ASSESSMENT.md`](docs/KICKOFF-ASSESSMENT.md) §1.2） |
| 小程序前端 | 🔄 进行中 —— 已拆为独立仓库 [`manzhan-miniapp`](https://github.com/TamakoJasumin/manzhan-miniapp)；T01 地基 / T02 网络底座 / T03 公共组件与 behaviors 已完成，页面主链路未开工 |
| 定时任务 | ⬜ 未实现 —— `@Scheduled` 方法数 = 0，BUSINESS-RULES §10.3 全部待办 |

**待办汇总**：管理端 11 项契约缺口（3 项 P0 + 8 项 P2）+ 4 项既存缺陷 + C 端 43 个接口，批次编排与开工前置见 [`docs/KICKOFF-ASSESSMENT.md`](docs/KICKOFF-ASSESSMENT.md) §4。

> 业务参数现状：`BUSINESS-RULES.md` §10.1（39 个参数）/ §10.2（16 个决策点）**已全量冻结**，是参数的权威登记册。仅剩两项待拍板 —— C 端 token 有效期（H-1）与 C 端 `40002` 的 HTTP 语义（H-2），见 `KICKOFF-ASSESSMENT.md` §5。此外契约 §9 的 Q6~Q15 实际已在 §10.1 冻结，但契约文档未回填「已裁决」，需统一回补（H-3）。
