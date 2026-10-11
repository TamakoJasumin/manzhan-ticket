# manzhan-ticket 文档索引

> 建立日期：**2026-10-12** ｜ 性质：**文档唯一入口**
> 目的：让任何人 30 秒内判断「这份文档能不能作为现状引用」。

---

## ⚠️ 先读这条：两类文档必须分开

| 类别 | 标记 | 能不能当现状引用 |
|---|---|---|
| **设计基线** | 🔴 顶部有「本文是设计基线，不是现状报告」 | ❌ **不能**。它是需求/契约的**权威来源**，但不代表代码状态 |
| **现状快照** | ✅ 顶部有实测日期 | ✅ **可以**，但必须核对快照日期是否过期 |
| **历史归档** | 位于 `archive/` | ❌ **不能**。仅供追溯决策依据 |

## 三层结构

| 层 | 数量 | 能不能当现状引用 |
|---|---:|---|
| **权威基线** 🔴 | **7** | ❌ 不能。是需求/契约的**权威来源**，但不代表代码状态 |
| **现状与待办** ✅ | **4** | ✅ 可以，但须核对快照日期 |
| **历史归档** 📦 | **10** | ❌ 不能。仅供追溯决策依据 |

> 🎯 **2026-10-12 之前，三层平铺在同一层**——过期快照与权威文档在文件名上无法区分，
> 导致「小程序进度看板说 98%，实际 62%」这类偏差肉眼无法发现。分层是本次整理的核心目的。

---

## 一、权威基线（🔴 7 份）

需求与契约的**唯一权威来源**。改代码前先查这里；**但不要用它判断"做完了没有"**。
每份顶部都有「现状速查（2026-10-12 实测）」框 —— **先看框，再看正文**。

| 文档 | 规模 | 作用 | 2026-10-12 现状 |
|---|---:|---|---|
| [`PRD.md`](PRD.md) | 510 行 | C 端小程序需求（18 页清单） | 🟡 页面全实现，**缺二维码** |
| [`PRD-admin.md`](PRD-admin.md) | 722 行 | 管理端需求（13 模块） | 🟢 85~90%，**零 UI 壳子** |
| [`ARCHITECTURE.md`](ARCHITECTURE.md) | 462 行 | 架构设计（双应用、端口、定时任务归属） | 🟡 结构成立，**定时任务 0/14** |
| [`DATA-MODEL.md`](DATA-MODEL.md) | 2473 行 | 数据模型（40 表字段级） | 🟡 schema 一致，**表清单缺 7 张** |
| [`BUSINESS-RULES.md`](BUSINESS-RULES.md) | 1243 行 | 业务规则与状态机（**参数权威登记册**） | 🟡 规则已实现，**流转不触发** |
| [`API-CONTRACT-ADMIN.md`](API-CONTRACT-ADMIN.md) | 4247 行 | 管理端契约（144 条） | 🟢 142/144，**缺 3 条 P0** |
| [`API-CONTRACT-MINIAPP.md`](API-CONTRACT-MINIAPP.md) | 4266 行 | C 端契约（63 条） | 🟡 P0 全落地，**P1/P2 缺 16 条** |

> 📌 **引用优先级**：`BUSINESS-RULES.md` §10.1（冻结参数） > `DATA-MODEL.md`（字段） > 契约（接口） > PRD（需求）。
> 参数口径冲突时以 `BUSINESS-RULES.md` 为准。
> 📌 **表数量以 `schema.sql` 为准**（40 张），`DATA-MODEL.md` §4 只登记 33 张，缺 7 张。

---

## 二、现状与待办（✅ 4 份）

**唯一可以汇报完成度的文档。** 每份都标注了快照日期 —— 引用前先看日期。

| 文档 | 快照日期 | 作用 |
|---|---|---|
| [`PROJECT-COMPLETENESS-AUDIT-2026-10-12.md`](PROJECT-COMPLETENESS-AUDIT-2026-10-12.md) | **2026-10-12** | 🆕 **三仓完成度实测审计**（最新、最权威） |
| [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md) | **2026-10-12**（v3.0） | 小程序进度看板（唯一活文档，每次提交必更） |
| [`WECHAT-PAY-OPTIONS-ASSESSMENT.md`](WECHAT-PAY-OPTIONS-ASSESSMENT.md) | 2026-10-08 | 微信支付方案与资质查证（**结论：必须接入普通支付**） |
| [`EXTERNAL-COMPLIANCE-ITEMS.md`](EXTERNAL-COMPLIANCE-ITEMS.md) | 2026-10-08 | 外部依赖与资质材料清单（🟡 部分待补） |

---

## 三、历史归档（📦 `archive/`，10 份）

**已被后续审计推翻的快照。** 保留是为了追溯决策依据（当时为何那么判断），**不可作为现状引用**。
归档原因统一为：**结论已被后续实测证伪或过期**。

| 文档 | 归档时的快照日 | 被什么推翻 |
|---|---|---|
| `archive/KICKOFF-ASSESSMENT.md` | 2026-10-01 | 写「C 端未开工、仅 215 行骨架」→ 实测 200 端点 |
| `archive/IMPLEMENTATION-GAP-AUDIT.md` | 2026-10-01 | 写「契约 43 条零实现」→ 实测 P0 全落地 |
| `archive/ARCH-PROGRESS-AUDIT-2026-10-08.md` | 2026-10-08 | 已被 2026-10-12 审计全面取代 |
| `archive/MINIAPP-FRONTEND-AUDIT.md` | 2026-10-01 | 写「16 个文件 / 2 页注册」→ 实测 170 文件 / 19 页 |
| `archive/MINIAPP-ARCHITECTURE-REVIEW.md` | 2026-10-01 | 写「后端 0 mapping」→ 实测 48 端点 |
| `archive/MINIAPP-T01-VERIFICATION.md` | 2026-10-08 | T01 批次复验记录，批次已完成 |
| `archive/MINIAPP-T02-VERIFICATION.md` | 2026-10-08 | 同上 |
| `archive/MINIAPP-T03-VERIFICATION.md` | 2026-10-08 | 同上 |
| `archive/QA-DOC-VERIFY-2026-10-08.md` | 2026-10-08 | 文档治理复验，已并入 10-12 审计 |
| `archive/QA-ADMIN-RESIDUAL-VERIFY-2026-10-08.md` | 2026-10-08 | 管理端清尾复验，已被实测推翻 |

---

## 四、其他资产（非Markdown）

| 路径 | 内容 |
|---|---|
| `schema.sql` | **40 张表**权威 DDL（与 `V1__baseline.sql` 表名集合零差异） |
| `manzhan-common/src/main/resources/db/migration/` | Flyway 迁移（V1 基线 + V14/V15/V16） |
| `class-diagram-c.mermaid` / `sequence-diagram-c.mermaid` | C 端类图 / 时序图 |
| `class-diagram-admin-residual.mermaid` / `sequence-diagram-admin-residual.mermaid` | 管理端清尾图 |
| `screenshots/` | 竞品界面截图（第三方，**仅内部留档，不得对外传播**） |
| `tests/` | 演示种子 SQL 等测试资产 |
| `_audit_scan.py` / `_audit_schema.py` | 历史审计脚本（口径已演进，勿直接复用） |

> 📌 **归档 = git mv，不是删除**，全部历史可追溯。
> 2026-10-12 另删除 4 份**已施工完毕的设计文档**（任务全部落地，无前瞻价值）：
> `ADMIN-RESIDUAL-DESIGN` / `ARCHITECTURE-C-EXPANSION` / `MINIAPP-IMPLEMENTATION-PLAN` / `DEMO-LOOP-DESIGN`。
> 如需查证当时的施工细节，用 `git show 7d82901^:<路径>`（或 `backup/docs-before-cleanup` 分支）。

---

## 六、维护纪律

### 📌 三条硬规则

1. **易变数字必须复测后落笔。**
   路径、HEAD、提交数、文件数、行数、接口数 —— 全部来自实跑命令。
   > 教训：`MINIAPP-PROGRESS-STATUS.md` 连续三版（v2.0/2.1/2.2）在同一个地方翻车，
   > 根因都是**引用了上一版的结论而没有复测**。v3.0 起所有数字必须来自其 §7 的命令输出。

2. **两套完成度口径必须分开报。**
   「代码完成度」= 文件/接口存在性；「可用完成度」= 真实环境验证过。
   **严禁用前者冒充后者。**
   > 教训：v2.x 用任务勾选率 98% 代表完成度，而"待逐域验证"的项目被计入了分子。

3. **「验过才算完成」。**
   任何任务勾选为完成前，**必须附真实环境验证证据**；否则只能标🟡 部分，不计入分子。

4. **文档在任务落地后即失去价值，及时删除。**
   设计/施工类文档（施工图、任务分解、实施计划）的价值只在于**施工期间**；
   任务全部完成后应删除，**不要留作"历史参考"** —— 留着的唯一后果是
   让人误以为那是现状。追溯历史请用 `git`。
   > 2026-10-12 清理：删除 4 份已施工完毕的设计文档，活文档 16 → 12 份。

### 🔄 更新触发条件

| 触发 | 该更新哪份 |
|---|---|
| 小程序每次 commit | `MINIAPP-PROGRESS-STATUS.md`（**必做**） |
| 后端接口增减 | 对应契约文档的「现状速查」头 + `PROJECT-COMPLETENESS-AUDIT` |
| 新增/废弃一份文档 | 本文件索引 |
| **某份设计文档的任务全部落地** | **删除它** + 更新本索引 |
| 每季度 | 全量复测三仓 + 刷新审计报告 |
| 代码状态变化 | `manzhan-ticket/README.md` §八 状态表 |

### 🚫 禁止行为

- ❌ 把`archive/` 里的文档当现状引用
- ❌ 在设计基线（🔴）里直接改现状数字 —— 现状写在顶部的「现状速查」框里
- ❌ 引用 N天前的快照日期而不核对
- ❌ 用「任务勾选率 / 接口覆盖率 / 文件计数」汇报完成度（三者都会高估）

---

## 附：仓库位置

```
D:/Project/ticket/← 工作区父目录（本身不是 git 仓库）
├── manzhan-ticket/     后端 Java 多模块（docs/ 在这里）
├── manzhan-admin-web/  管理端 Vue3
└── manzhan-miniapp/    小程序微信原生
```

> 📌 Git Bash 下为 `/d/Project/ticket/...`。
> ⚠️ 曾误记为 `F:/ticket` —— 2026-10-12 已全文订正（63 处）。
