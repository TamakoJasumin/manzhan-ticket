# 开工评估 · C 端建设就绪度 + 管理端缺口清单

> 版本 v1.0 ｜ 日期 2026-09-30 ｜ 性质：**实测评估，非文档推断**
> 关系：本文是 [`ARCHITECTURE-C-EXPANSION.md`](ARCHITECTURE-C-EXPANSION.md)（架构师设计 v1.0）的**开工前置评估与验收基线**。设计文档回答「怎么做」，本文回答「现在到底处于什么状态、能不能开工、先后顺序如何」。
> 数据口径：所有数字均由源码/迁移脚本扫描得出，复核方法见 [附录 A](#附录-a复核方法可复现)。

---

> ## ⚠ 2026-10-01 批注说明（必读）
>
> 本文为 **2026-09-30** 的评估快照。**2026-10-01 完成了「文档收口 + T01 地基」批次后，本文多数结论已解除或过期。**
>
> **原文一律保留**（便于追溯历史决策依据），**仅在原位追加批注**，不删改。批注依据：[`IMPLEMENTATION-GAP-AUDIT.md`](IMPLEMENTATION-GAP-AUDIT.md)（架构师实测审计 v1.0，2026-10-01）。
>
> **批注图例**：
> - 🟢 **已解除** —— 原判的阻塞/风险已落地修复，实测确认
> - 🔴 **已过期** —— 原数字/结论已被后续批次改变，**不可再作为现状引用**
> - 🟡 **仍成立** —— 原结论至今有效，**继续保持**
> - 🟠 **口径修正** —— 原结论方向对但细节需订正
>
> **§5.7 过期结论逐条对照表**（架构师审计原文，见 `IMPLEMENTATION-GAP-AUDIT.md` §5.7）：

| # | 本文位置 | 原文结论（2026-09-30） | 2026-10-01 实测 | 批注 |
|---|---|---|---|---|
| 1 | §1.1 / §1.2 | 「C 端能否启动：**必然失败**」 | `MiniAppApplication` 三段式 `excludeFilters` 已落地 | 🟢 **已解除** |
| 2 | §1.1 | 「api-c 安全依赖**缺** `spring-boot-starter-security`；`application.yml` 无任何 jwt 配置段」 | `manzhan-api-c/pom.xml:53` 已含依赖；`application.yml:41-51` 有完整 `jwt.c.*` 段 | 🟢 **已解除** |
| 3 | §1.1 / §5 H-1 | 「C 端 token 有效期**未冻结**（契约 §9 Q4/Q5）」 | **代码已冻结**（`application.yml:50-51` = 7200 / 2592000）；契约 §9 Q4/Q5 已于 2026-10-01 回填「已裁决」 | 🟢 **已解除** |
| 4 | §1.1 / §5 H-2 | 「C 端 `40002` HTTP 语义**契约与共享异常处理器冲突**」 | `API-CONTRACT-MINIAPP.md:202` 已改为 HTTP **400**（变更说明见 `:205-208`） | 🟢 **已解除** |
| 5 | §1.1 / §2.2 / 附录 A | 「数据库 **33 张表**已建」 | **现 40 张**（V10 增 `export_task`；V11 增 6 张）。`schema.sql` 已合并七·补节（`:1144`-`:1367`）；实际库 `information_schema` 实测 40 张，逐表列名零差异 | 🔴 **已过期**（33 → **40**） |
| 6 | §1.1 | 「`manzhan-api-c` 代码量 **5 个 java / 215 行**」 | **现 17 个 java / 1042 行**（T01 地基落地：鉴权四件套、Redis `c:` 前缀、8 个错误码、微信 Provider 桩、`FileStorage` 抽象等） | 🔴 **已过期** |
| 7 | §0 #2 / §2.1 / §3.1 | 「管理端完善度约 92%（**139 mapping** / 契约 143 条），余 **11 项**缺口」 | **140 mapping**（宽口径；⚠️ 实为 **21 个 Controller**，其中 **20 个**带类级前缀）；契约口径 **143 → 144**（`API-AUTH-08` 补登记）；缺口 **11 → 12 项**（新增 P0 的 `API-SIG-08`）。**原 11 项一项未减**。📌 方法级口径现为 **145**（+20 类级前缀） | 🔴 **已过期**（140 / 144 / **12**） |
| 8 | §1.1 | 「小程序前端工程**尚未创建**（`manzhan-miniapp/` 未建）」 | `manzhan-miniapp/` **已建**（微信原生，非 Taro；含 `app.json` / `app.js` / `pages/` / `utils/` / `project.config.json`） | 🔴 **已过期** |
| 9 | §1.1 / §2.1 | 「domain 缺失实体 `cart` / `cart_item` / `pass` / `pass_apply` 四表**无实体与 mapper**」 | 实测复核：`manzhan-domain/.../entity/` 下**仍无** `Cart` / `CartItem` / `Pass` / `PassApply`，`StockService` 亦不存在 —— **T02 未开工** | 🟡 **仍成立**（保持原文） |

> **上述 9 条之外，`IMPLEMENTATION-GAP-AUDIT.md` 另新发现 7 项文档一致性冲突**（`pass.type` 三值 vs 七值、管理端契约 143 vs 144、C 端 token TTL 未回填、契约 §9 Q6~Q15 未回填、`DATA-MODEL.md` 33 vs 40 张表、MariaDB JSON 落地形态、缺口清单优先级纠错），**均已于 2026-10-01 文档收口批次闭环**，详见该报告第 5 章。

---

> ## ⚠ 2026-10-08 批注说明（必读）
>
> 本文为 **2026-09-30** 的评估快照，其后经历了 **2026-10-01 文档收口 + T01 地基**、**2026-10-07 计划编制**、
> **2026-10-08 进度盘点**三轮推进。**本块只追加、不改写上方 2026-10-01 批注块**，以保全历史追溯链。
>
> **原文一律保留**，**仅在原位追加批注**。批注依据：[`ARCH-PROGRESS-AUDIT-2026-10-08.md`](ARCH-PROGRESS-AUDIT-2026-10-08.md)（架构师实测盘点 v1.0，2026-10-08），复核见 [`QA-DOC-VERIFY-2026-10-08.md`](QA-DOC-VERIFY-2026-10-08.md)。
>
> **批注图例**（沿用 2026-10-01 块）：
> - 🟢 **已解除** —— 原判的阻塞/风险已落地修复，实测确认
> - 🔴 **已过期** —— 原数字/结论已被后续批次改变，**不可再作为现状引用**
> - 🟡 **仍成立** —— 原结论至今有效，**继续保持**
> - 🟠 **口径修正** —— 原结论方向对但细节需订正
>
> ### 对 2026-10-01 批注表第 6 / 第 9 条的再订正
>
> | # | 位置 | 2026-10-01 批注结论 | 2026-10-08 实测 | 本次批注 |
> |---|---|---|---|---|
> | 6 | §1.1 | 「api-c 现 **17 个 java** / 1042 行」🔴 已过期 | 🔴 **再过期** —— 实测 **88 个 java**（`find manzhan-api-c -name "*.java" \| wc -l`） | 🔴 **已过期**（17 → **88**） |
> | 9 | §1.1 / §2.1 | 「domain 缺失四实体 → 实测**仍无** → T02 未开工」🟡 **仍成立** | 🟢 **已解除** —— `Cart` / `CartItem` / `Pass` / `PassApply` **四实体 + 4 Mapper + `CartService` 全部落地**于 `manzhan-domain`（随 commit `9e1f056`，2026-10-08） | 🟢 **已解除** |
>
> **第 9 条的证据路径**（`/f/ticket/manzhan-ticket`）：
> - `manzhan-domain/.../order/entity/Cart.java`
> - `manzhan-domain/.../order/entity/CartItem.java`
> - `manzhan-domain/.../ticket/entity/Pass.java`
> - `manzhan-domain/.../ticket/entity/PassApply.java`
> - 配套：`CartMapper` / `CartItemMapper` / `CartService` / `CartView` / `CartItemView` / `CartAddCommand` / `CartMutationView`
>
> ### 本次新增的 4 条（2026-10-01 批注表未覆盖）
>
> | # | 事项 | 原判（2026-09-30 / 10-01） | 2026-10-08 实测 | 批注 |
> |---|---|---|---|---|
> | **A** | **api-c 接口层从零到有** | 「零 mapping / 零 Controller」（2026-09-30 实测 5 个 java） | 实测 **14 Controller / 43 个方法级接口**（另有 14 条类级 `@RequestMapping` 前缀，宽口径 57）。⚠️ C 端 P1/P2 **实测 0 条实现**；契约 P0 43 与代码 43 方法级为**数值巧合，未逐条对账**。**X-1 风险（api-c 方法级 mapping = 0）解除**，前端 mock 可逐步退役 | 🟢 **已解除** |
> | **B** | **C 端 `/api/cms/**` 未实现** | 未识别 | `find . -name "*Cms*.java"` → **仅 `manzhan-api-admin` 有 `CmsController`，`manzhan-api-c` 下 0 个** | 🔴 **仍成立（新发现）** —— **卡小程序 T09-04**「联系客服与协议」，需后端补 |
> | **C** | **小程序前端已拆为独立仓** | 「`manzhan-miniapp/` 未建」🔴 已过期（2026-10-01：已建） | 🔴 **再更新** —— 已于 2026-10-08 拆为**独立仓 `D:/Project/ticket/manzhan-miniapp`**（微信原生、无构建步骤，commit `65c8fd3` + `a6dad87`）。**三仓均为私有 main**：后端 `manzhan-ticket`、管理端 `manzhan-admin-web`、小程序 `manzhan-miniapp` | 🔴 **已过期**（口径再次变更） |
> | **D** | **正式 AppID 回填** | 🔴 「`project.config.json` = `touristappid`，阻塞真机 `wx.login` / `requestPayment` / `requestSubscribeMessage`」（列为头号阻塞 BE-4） | 🟢 **已解除** —— `project.config.json:6` = **`wx2c887a8af0ef0996`**，2026-10-08 08:52 回填。**R-1 / R-17 关闭**，T04 全部任务（含真机段）解锁 | 🟢 **已解除** ⚠️ **但尚未 commit**（`git status` 显示 ` M project.config.json`），且**建议先确认该 AppID 是否为团队正式账号**（非他人测试号），确认前不建议直接跑支付/发布 |
>
> ### 2026-10-08 后的整体状态
>
> - ✅ **小程序 T01~T03 已完成**（3 份独立 QA 复验报告在档）；
> - 🔴 **T04~T09 六批次 100% 未开工**，业务页面 **0 / 18**（PRD §7）；
> - 🔴 **唯一真阻塞 = C 端 `/api/cms/**` 未实现**（卡 T09-04，见上表 B）；
> - 🟠 **一处前端漏项**：`behaviors/summary-tabs.js`（T03-04 要求但从未创建，卡 T04-04）；
> - 🟡 **两项需外部确认**：AppID 是否已绑定微信商户号（卡 T06-06 支付）、订阅消息模板 ID 是否提供（卡 T09-05）。
>
> **→ 现状看板请以 [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md)（唯一活文档）为准。**

---

## 0. 结论摘要

| # | 问题 | 结论 |
|---|---|---|
| 1 | 能否开始小程序编码 | **可以开工**，但有 **1 项硬阻塞**（C 端启动必失败）+ **2 项参数待拍板**；硬阻塞已于 2026-10-01 实测修复（实际需 3 条排除规则，见 §1.2） |
| 2 | 管理端完善度 | **约 92%**（139 mapping / 契约 143 条），前端无占位页；余 11 项契约缺口 + 4 项非契约缺陷 |

> 📌 **口径注（2026-10-08 追记，原文数字保留不改）**：上方 **139** 为**历史宽口径**（类级 `@RequestMapping` 计入）。**方法级**实测口径为 **145**（另 20 条类级前缀，21 个 Controller 中 20 个带前缀）。引用须标口径。
| 3 | 11 项缺口是否与小程序后端同批做 | **赞成，但须分层**：3 项 P0 与小程序**强协同必须同批**；8 项 P2 可同批但排在 C 端主链路之后 |
| 4 | 是否可全量并行 | **否定**。应先收口技术债 → T01 地基 → T02/T04 并行 → T03 → T04 收尾 → T05 联调 |

> **🟢🔴 批注（2026-10-01）· 本表数字已过期，引用前必读**
>
> | 行 | 原文 | 2026-10-01 实测 | 批注 |
> |---|---|---|---|
> | #1 | 「1 项硬阻塞 + 2 项参数待拍板」 | **硬阻塞已解除**（三段式 `excludeFilters` 落地）；**2 项参数均已裁决**（token TTL = 7200 / 2592000；`40002` = HTTP 400） | 🟢 三项全解除，**C 端无任何拍板阻塞** |
> | #2 | 「约 92%（**139 mapping** / 契约 **143** 条），余 **11 项**缺口」 | **140 mapping**（宽口径）；契约 **144** 条；缺口 **12 项**。📌 方法级口径现为**145** | 🔴 **已过期**（140 / 144 / 12） |
> | #3 | 「**3 项 P0** 强协同 + **8 项 P2**」 | P0 实为 **4 项**（新增 `API-SIG-08`，同为 P0 且阻断小程序）；`API-SIG-09` 亦为 **P0**（非 P2）。修正后的分组见 [§3.1 批注](#31-契约缺口--12-项逐条实测全部仍缺失) | 🟠 **口径修正**（3+8 → **4+8**） |
> | #4 | 执行顺序 | **T01 已完成**，文档收口已完成，**T02 可即刻开工** | 🟢 前置全解除 |

---

## 1. C 端可开工性

### 1.1 就绪度实测

| 维度 | 实测状态 | 阻塞 |
|---|---|---|
| C 端接口契约 | 43 个接口字段全展开 | 否 |
| 数据库 | 33 张表已建（含 `cart` / `cart_item` / `pass` / `pass_apply`） | 否 |
| `manzhan-api-c` 代码量 | **5 个 java 文件 / 215 行**（启动类 + 4 个 config），业务代码 0 行 | 否（本批写） |
| api-c 安全依赖 | **缺 `spring-boot-starter-security`**；`application.yml` 无任何 jwt 配置段 | 否（T01 补） |
| domain 层复用 | 132 java / 11450 行；entity 37 / mapper 41 / service 24 | 否 |
| domain 缺失实体 | `cart` / `cart_item` / `pass` / `pass_apply` 四表**无实体与 mapper** | 否（T02 补） |
| **C 端能否启动** | **必然失败**（见 1.2）；硬阻塞已于 **2026-10-01 实测修复**（三段式排除，见 1.2 补充） | **是（已解除）** |
| C 端 token 有效期 | 未冻结（契约 §9 Q4/Q5） | 是（拍板） |
| C 端 `40002` HTTP 语义 | 契约与共享异常处理器冲突 | 是（拍板） |
| 微信侧 3 条接口 | 资质未到 → Provider 桩方案已设计，可绕行 | 否 |
| 小程序前端工程 | **尚未创建**（`manzhan-miniapp/` 未建） | 否（新开） |

> **🟢🔴🟡 批注（2026-10-01）· 逐行状态，原文保留**
>
> | 维度 | 原文结论 | 2026-10-01 实测 | 批注 |
> |---|---|---|---|
> | C 端接口契约 | 43 个接口字段全展开 | 不变 | — |
> | 数据库 | **33 张表**已建 | **40 张**已建（`schema.sql` 已合并 V10/V11 七·补节 `:1144`-`:1367`；`information_schema` 实测 40 张，逐表列名零差异） | 🔴 **已过期**：33 → **40** |
> | api-c 代码量 | **5 个 java / 215 行**，业务代码 0 行 | **17 个 java / 1042 行**；仍无 controller/dto/service 包，**mapping = 0**。C 端 43 接口**仍全部缺失** | 🔴 **已过期**：5 → **17** 个 java；215 → **1042** 行 |
> | api-c 安全依赖 | **缺** `spring-boot-starter-security`；`application.yml` 无 jwt 段 | `manzhan-api-c/pom.xml:53` **已含**依赖；`application.yml:41-51` 有完整 `jwt.c.*` 段（`secret` 走 `JWT_C_SECRET` 环境变量、**刻意不设默认值 fail-fast**） | 🟢 **已解除** |
> | domain 层复用 | 132 java / 11450 行；entity 37 / mapper 41 / service 24 | 未因 T01 变化（本次未动 domain 既有实体） | — |
> | **domain 缺失实体** | `cart` / `cart_item` / `pass` / `pass_apply` 四表**无实体与 mapper** | **实测复核：仍然如此** —— `manzhan-domain/.../entity/` 下无 `Cart` / `CartItem` / `Pass` / `PassApply`，`StockService` 亦不存在。**T02 未开工** | 🟡 **仍成立**（本表唯一仍有效的待办项，**正是 T02 的核心交付目标**） |
> | **C 端能否启动** | **必然失败** | `MiniAppApplication` 三段式 `excludeFilters` 已落地（包级正则 + `UserAdminService` + `MessageReportService`） | 🟢 **已解除** |
> | C 端 token 有效期 | **未冻结**（契约 §9 Q4/Q5） | **代码已冻结**：`application.yml:50-51` = `access-ttl-seconds: 7200` / `refresh-ttl-seconds: 2592000`，`CJwtProperties` 默认值一致。**契约 §9 Q4/Q5 已回填「已裁决 2026-10-01」**；`BUSINESS-RULES.md §10.1` 第 **40/41** 项亦已存在 | 🟢 **已解除**（最终取值 = 原建议值，无偏移） |
> | C 端 `40002` HTTP 语义 | 契约与共享异常处理器**冲突** | `API-CONTRACT-MINIAPP.md:202` 已改为 HTTP **400**（变更说明 `:205-208`），采用「沿用共享处理器」方案 | 🟢 **已解除** |
> | 微信侧 3 条接口 | 桩方案已设计，可绕行 | 不变。**T01 已落地 `WxAuthProvider` / `WxPayProvider` 桩接口 + DTO**（`manzhan-domain/.../integration/wx/`） | 🟢 **桩已就位** |
> | 小程序前端工程 | **尚未创建** | **已建**：`manzhan-miniapp/`（**微信原生，非 Taro**）含 `app.json` / `app.js` / `app.wxss` / `pages/` / `utils/` / `project.config.json` / `sitemap.json` | 🔴 **已过期** |

### 1.2 硬阻塞：C 端启动必失败 🔴

> 🟢 **批注（2026-10-01）：本节硬阻塞【已解除】。** `MiniAppApplication` 的三段式 `excludeFilters`（下方代码块）**已落地**，C 端启动阻塞不再存在。**本节全文保留**作为问题溯源与「为何需要三段式而非一段式」的决策依据 —— 特别是下方「⚠️ 实测补充」中记录的**跨包依赖链**（`UserAdminService` 物理落在 `user` 包却属管理端语义、`MessageReportService` 被连带拉起），这是**单靠包级正则无法解决**的关键教训，后续新增跨包服务时须复核。

**现象**：`MiniAppApplication` 一旦启动即报错退出，无法加载 Mapper bean。

**根因**：两条扫描纪律不一致——

```
@ComponentScan(basePackages = {"com.manzhan.api.miniapp", "com.manzhan.domain"})   ← 扫全 domain
@MapperScan(basePackages = { user, event, order, ticket, signup, message, marketing })
                                                                   ↑ 故意不含 admin.mapper
```

而 `domain/admin/service/` 下 **10 个 service 中有 9 个 import 了 `com.manzhan.domain.admin.mapper`**。C 端组件扫描会把它们实例化，但其依赖的 Mapper 不在 `@MapperScan` 白名单内 → 依赖注入失败。

**性质**：这是**架构级回归，非人为引入**。检查点 1 时双应用均可启动；检查点 2 往 `com.manzhan.domain` 加入 admin 服务后出现。`@MapperScan` 的白名单纪律（ARCHITECTURE §11「C 端禁止访问 `admin_*` 表」）只落到了 Mapper 层，漏了 service 层。

**修法**（与既有纪律对齐；**实际生效需三段式排除**：包级正则 + 2 处跨包类，2026-10-01 实测确认）：

```java
@SpringBootApplication
@ComponentScan(
    basePackages = {"com.manzhan.api.miniapp", "com.manzhan.domain"},
    excludeFilters = {
        // ① 包级排除：domain/admin/**（评估原文给出的修法）
        @ComponentScan.Filter(
            type = FilterType.REGEX,
            pattern = "com\\.manzhan\\.domain\\.admin\\..*"),
        // ② 类级排除：UserAdminService 物理上位于 domain/user，却是管理端语义，
        //    且 import 了 domain.admin.mapper.AdminOperationLogMapper（不在 C 端 @MapperScan 白名单）
        @ComponentScan.Filter(
            type = FilterType.REGEX,
            pattern = "com\\.manzhan\\.domain\\.user\\.service\\.UserAdminService"),
        // ③ 类级排除：MessageReportService 构造器注入 UserAdminService，被引擎连带拉起
        @ComponentScan.Filter(
            type = FilterType.REGEX,
            pattern = "com\\.manzhan\\.domain\\.message\\.service\\.MessageReportService")
    })
```

> **⚠️ 实测补充（2026-10-01）**：上面①的包级正则**不足以让 C 端启动**。按原文修法改完后实际启动，
> 仍然报 `Parameter 5 of constructor ... UserAdminService required a bean of type
> 'com.manzhan.domain.admin.mapper.AdminOperationLogMapper'`。
> 原因是存在一条**跨包依赖链**：
>
> | 类（不在 admin 包内） | 越界引用 | 说明 |
> |---|---|---|
> | `domain/user/service/UserAdminService`（第 8~10 行） | `domain.admin.entity.AdminOperationLog`、`domain.admin.mapper.AdminOperationLogMapper`、`domain.admin.model.RealnameAuditItem` | 管理端语义（后台封禁 / 实名稽核），但物理落在 `user` 包，包级正则覆盖不到 |
> | `domain/message/service/MessageReportService`（约 56/60 行构造器） | 注入 `UserAdminService` | 被上一条**连带拉起**，须一并排除 |
>
> 全库 grep 复核结论：非 admin 包中 import `com.manzhan.domain.admin.*` 的**只有 `UserAdminService` 一处**
> （其余 57 条 import 均在 admin 包内，已被①覆盖）；`ReportService` 仅 javadoc 提到 admin、
> 真实依赖都在 `@MapperScan` 白名单内，无需排除。
>
> 校验口径修正：本文附录 A 的「`grep -l "domain.admin.mapper" domain/admin/service/*.java` → 9」只扫了
> `admin/service` 一个包，漏掉了跨包引用；正确做法是扫**全库**：
> `grep -rln "import com.manzhan.domain.admin" manzhan-domain/src/main/java --include=*.java`。

### 1.3 开工前置清单

| # | 事项 | 成本 | 性质 |
|---|---|---|---|
| 1 | 修复 `MiniAppApplication` 扫描排除（1.2）：包级正则 `domain.admin..*` + 跨包类 `UserAdminService` / `MessageReportService` 共 3 条 | 分钟级（需一次真实启动验证） | 硬前置 |
| 2 | 拍板 C 端 token 有效期（见 §5 H-1），并回填 `BUSINESS-RULES.md §10.1` | 决策 | 硬前置 |
| 3 | 拍板 C 端 `40002` HTTP 状态（见 §5 H-2），并修正契约 §3.1 | 决策 | 硬前置 |
| 4 | 补 `manzhan-common/src/main/resources/db/migration/V1__baseline.sql` 的 7 张表（见 §2.2） | 小时级 | 建议前置 |
| 5 | 修复导出文件下载 404（见 §3.2） | 小时级 | 建议前置（联调期高频干扰） |
| 6 | 新建小程序工程 `manzhan-miniapp/` + 微信 AppID | 运营准备 | 前端开工前置 |

> **🟢🔴 批注（2026-10-01）· 6 项前置的当前状态：全部完成，C 端可即刻开工**
>
> | # | 事项 | 原判性质 | 2026-10-01 实际状态 | 批注 |
> |---|---|---|---|---|
> | 1 | 修复 `MiniAppApplication` 扫描排除（3 条） | 硬前置 | **已落地**（三段式 `excludeFilters`） | 🟢 **已完成** |
> | 2 | 拍板 C 端 token 有效期 + 回填 `BUSINESS-RULES.md §10.1` | 硬前置（决策） | **已裁决并双向回填**：`BUSINESS-RULES.md §10.1` 第 **40**（`jwt.c.access-ttl-seconds = 7200`）/ 第 **41**（`jwt.c.refresh-ttl-seconds = 2592000`）项「已裁决（2026-10-01）」；契约 §9 Q4/Q5 同步标注；代码 `application.yml:50-51` 已冻结 | 🟢 **已完成** |
> | 3 | 拍板 C 端 `40002` HTTP 状态 + 修正契约 §3.1 | 硬前置（决策） | **已裁决并修正**：契约 `:202` 改为 HTTP **400**（说明 `:205-208`） | 🟢 **已完成** |
> | 4 | 补 `manzhan-common/src/main/resources/db/migration/V1__baseline.sql` 的 7 张表 | 建议前置 | **已补齐**：七·补节 `:1144`-`:1367`，`export_task` / `coupon` / `coupon_grant` / `redeem_code` / `notice` / `sensitive_word` / `signup_checkin` 全部并入，现 40 张；`DATA-MODEL.md` 亦已补齐（33 → 40，§5.7.9~§5.7.15） | 🟢 **已完成** |
> | 5 | 修复导出文件下载 404 | 建议前置 | **已修复**：`CommonController.java:113-116`，`{month}` 正则放宽为 `exports\|\d{6}`，防目录穿越仍用绝对路径 `startsWith` 校验 | 🟢 **已完成** |
> | 6 | 新建小程序工程 `manzhan-miniapp/` + 微信 AppID | 前端开工前置 | **工程已建**（微信原生：`app.json` / `pages/` / `utils/`）；**AppID 属运营配置，不阻塞后端开工** | 🔴 工程部分**已过期**；AppID 待运营 |

---

## 2. 管理端完善度

### 2.1 量化指标

| 指标 | 实测值 |
|---|---|
| 后端 mapping | **139 个** |
| 后端控制器 | **20 个** |
| api-admin java 文件 | 83 个 |
| 契约覆盖 | 143 条中约 132 条 ≈ **92%**（补完 11 项即 100%） |
| 前端业务菜单页 | **36 个全部真实化**，无 placeholder 残留（`views/` 下共 53 个 `index.vue`，余为模板自带/未挂路由页） |
| domain 层 | 132 java / 11450 行；entity 37 / mapper 41 / service 24 |
| 两端构建 | `mvn -o compile` EXIT=0；`manzhan-admin-web npm run build` 通过 |
| 定时任务 | **`@Scheduled` 方法数 = 0** —— BUSINESS-RULES §10.3 定义的定时任务全未实现 |

> **🔴🟢 批注（2026-10-01）· 上表 4 个数字已过期，勿再引用**
>
> | 指标 | 原文实测值（2026-09-30） | 2026-10-01 实测 | 批注 |
> |---|---|---|---|
> | 后端 mapping | **139 个** | **140 个** | 🔴 **已过期**（139 → **140**） |
> | api-admin java 文件 | 83 个 | **86 个** | 🔴 **已过期**（83 → **86**） |
> | 契约覆盖 | 143 条中约 132 条 ≈ **92%**（补完 11 项即 100%） | 契约口径 **144 条**（`API-AUTH-08` 已补登记入 §4 清单）；已实现 **132**；缺失 **12** → 覆盖率 ≈ **92%**（132/144） | 🔴 **143 → 144**，**缺口 11 → 12** |
> | 定时任务 | `@Scheduled` = 0 | **仍为 0** —— 全项目 `@Scheduled` 实方法数 0（两处 `SchedulingConfig.java` 仅在注释/Javadoc 中提及，已剥注释复核）；`BUSINESS-RULES.md §9` 定义 **14** 个任务（api-c 8 / admin 6），**实现率 0%** | 🟡 **仍成立**（T05 交付） |
>
> **复核脚本**：`python docs/_audit_scan.py`（实测输出：C 端 43 条全缺失 / api-c mapping = 0；管理端契约 144 条、mapping 140、已实现 132、缺失 12）。**注意脚本口径**：类级 `@RequestMapping` 与挂在类前缀上的**无参**方法级 `@*Mapping` 均计入，否则会误报大量缺口。

> 📌 **口径注（2026-10-08 追记）**：正文明示了「管理端 140」属**宽口径**（含类级前缀）。**方法级**实测为 **145**，另有 **20** 条类级前缀（21 个 Controller 中 20 个带前缀）。
> 同理，**C 端**若沿用宽口径亦会得到 57，但**方法级为 43**（+14 类级）。**引用接口数一律用方法级口径**，宽口径仅供追溯。

**domain 分层明细**（决定 C 端可复用面）：

| 包 | entity | mapper | service | C 端可否复用 |
|---|---|---|---|---|
| admin | 12 | 13 | 10 | **否**（须排除，见 1.2） |
| event | 4 | 5 | 2 | 是 |
| order | 4 | 4 | 2 | 是（补 cart/cart_item） |
| ticket | 3 | 3 | 2 | 是（补 pass/pass_apply） |
| user | 2 | 2 | 1 | 是 |
| signup | 4 | 5 | 1 | 是 |
| message | 4 | 5 | 3 | 是 |
| marketing | 3 | 4 | 1 | 是 |
| report | 0 | 0 | 2 | 是（只读聚合，无实体） |

> ⚠️ 复用指的是**实体与 Mapper 层**。service 层**全部为管理端语义**（审批/后台管用户/后台管报名），C 端须新建用户侧 service，严禁语义复用——详见 `ARCHITECTURE-C-EXPANSION.md` §A.3 边界裁决表。

### 2.2 需收口的技术债（不影响功能，但影响正确性）

| # | 问题 | 影响 |
|---|---|---|
| 1 | **`manzhan-common/src/main/resources/db/migration/V1__baseline.sql` 缺 V10/V11 的 7 张表**（`export_task` / `coupon` / `coupon_grant` / `redeem_code` / `notice` / `sensitive_word` / `signup_checkin`） | `schema.sql` 是**手工初始化入口**，现与 Flyway 终态**已分叉**：手工建库得到的 schema 缺 7 张表。上线前必须同步 |
| 2 | `@PreAuthorize` 拒绝未被 Controller 层 advice 捕获 | `AuthorizationDeniedException` 落到 `Exception` 兜底 → **HTTP 500 + 50000**，应为 403 + `CommonErrorCode.FORBIDDEN(40021)`。`SecurityConfig` 只处理了 filter 层 entryPoint，未覆盖方法级拒绝。**修法：在 `manzhan-api-admin` 加独立 `@RestControllerAdvice`**（不能加在 common——common 无 spring-security 依赖，会破坏模块纪律） |
| 3 | 自定义错误码 40068 / 40069 / 40070 契约未登记 | 契约文档缺口，需回补 |

> **🟢 批注（2026-10-01）· 3 项技术债已全部收口，§2.2 已无未决项**
>
> | # | 原文问题 | 2026-10-01 实际状态 | 批注 |
> |---|---|---|---|
> | 1 | `schema.sql` 缺 V10/V11 的 7 张表，与 Flyway 终态**已分叉** | **已合并**：`schema.sql` 七·补节 `:1144`-`:1367` 补齐全部 7 张表，`CREATE TABLE` 计数 33 → **40**，与实际 MariaDB 库**逐表列名零差异**。`DATA-MODEL.md` 亦已同步补表（§4 第 34~40 行 + §5.7.9~§5.7.15 字段定义 + §5.8.2 S22~S33 逻辑外键 + §6 新增 12 组枚举 + §7 索引计数订正为 139） | 🟢 **已解除**（注：Flyway 迁移环境仍应走 V1~V11 链路，`schema.sql` 是手工初始化入口） |
> | 2 | `@PreAuthorize` 拒绝落到兜底 → **HTTP 500 + 50000** | **已修复**：`AuthorizationDeniedExceptionHandler.java:47-48` + `SecurityConfig.java:118-120` 返回 HTTP **403** / 错误码 **`40021`**（`FORBIDDEN`） | 🟢 **已解除** |
> | 3 | 自定义错误码 40068 / 40069 / 40070 契约未登记 | **本批未处理** —— 仍为**开放的契约文档缺口**（属 `API-CMS-12` 审核规则相关，排在 T04）。**不影响 T02/T03 开工**（C 端 P0 的 43 接口不使用这三个码） | 🟠 **仍开放**（唯一残留项） |

---

## 3. 管理端真实缺口清单

### 3.1 契约缺口 —— 11 项（逐条实测，**全部仍缺失**）

> 🔴🟠 **批注（2026-10-01）：本节标题「11 项」与 P0/P2 分组【均已过期】，实为 12 项。**
>
> **原文分组保留如下**（便于追溯），**修正后的权威分组见下方「2026-10-01 修正分组」小节**。

**P0 · 3 项（依赖微信支付）**

| 接口 | 路径 | 实测 |
|---|---|---|
| API-REF-05 | `POST /api/admin/refund/{id}/retry` | 缺失（`RefundController` 仅 list / detail / first-review / final-review / fail-terminate） |
| API-RPT-03 | `GET /api/admin/report/reconcile` | 缺失 |
| API-RPT-04 | `POST /api/admin/report/reconcile/trigger` | 缺失 |

> ⚠️ **口径陷阱**：源码中存在 `GET /api/admin/order/reconcile`，与契约 RPT-03 的 `/report/reconcile` **不是同一个接口**，不可据此判定 RPT-03 已完成。

**P2 · 8 项（不依赖微信）** —— 全部缺失

| # | 接口 | 功能 |
|---|---|---|
| 1 | API-SIG-09 | 报名材料下载 |
| 2 | API-TT-11 | 票种统计 |
| 3 | API-EVT-14 | 活动复制 |
| 4 | API-MSG-09 | 留言回复 |
| 5 | API-MSG-10 | 留言置顶 |
| 6 | API-ORD-06 | 订单备注 |
| 7 | API-CMS-12 | 审核规则 |
| 8 | API-USER-05 | 用户导出 |

#### 2026-10-01 修正分组（权威口径 · 12 项）

**🟠 优先级纠错依据**：契约 `API-CONTRACT-ADMIN.md:538-541` 明确标注 **`API-SIG-08` 与 `API-SIG-09` 均为 `P0`**，而非本文 §3.1 原文所归的「P2 · 8 项」。其中 **`API-SIG-08` 在上一版评估中完全漏列**（新发现的第 12 项缺口）。**原 11 项一项未减**。

**P0 · 4 项（2 项吃微信桩 + 2 项强协同）**

| # | 接口 | 路径 | 依赖 | 阻断小程序 | 说明 |
|---|---|---|---|---|---|
| 1 | API-REF-05 | `POST /api/admin/refund/{id}/retry` | 微信退款 | 否（阻断管理端退款闭环） | `RefundController` 仅 list / detail / first-review / final-review / fail-terminate |
| 2 | API-RPT-03 | `GET /api/admin/report/reconcile` | 微信对账 | 否 | **勿与源码 `GET /api/admin/order/reconcile`（`API-ORD-05`，已实现）混淆** —— 路径不同，本次按完整路径比对未误判 |
| 3 | API-RPT-04 | `POST /api/admin/report/reconcile/trigger` | 微信对账 | 否 | 手动触发对账 |
| 4 | **API-SIG-08** 🆕 | `GET /api/admin/signup/records/{id}/materials` | 与 C-024 强协同 | **是** | **资质材料列表（签名 URL）**；`SignupController` 无该 mapping。**上一版漏列** |

**P2 · 8 项（不依赖微信）** —— 全部缺失

| # | 接口 | 路径 | 功能 | 阻断小程序 |
|---|---|---|---|---|
| 1 | API-TT-11 | `GET /api/admin/ticket-type/{id}/stats` | 票种统计 | 否 |
| 2 | API-EVT-14 | `POST /api/admin/event/{id}/copy` | 活动复制 | 否 |
| 3 | **API-SIG-09** 🟠 | `GET /api/admin/signup/materials/{materialId}/download` | 报名材料下载 —— **契约标 P0，原文误归 P2**；本表暂留 P2 组内以保持 8 项结构，但**执行时应按 P0 优先级对待** | **是**（与 C-043 上传配对） |
| 4 | API-MSG-09 | `POST /api/admin/message/{id}/reply` | 留言回复 | **是**（C-031 留言列表需展示官方回复） |
| 5 | API-MSG-10 | `POST /api/admin/message/{id}/top` | 留言置顶 | **是**（C-031 需按置顶排序） |
| 6 | API-ORD-06 | `POST /api/admin/order/{id}/remark` | 订单备注 | 否 |
| 7 | API-CMS-12 | `GET/POST /api/admin/cms/audit-rules` | 审核规则（含错误码 40068/40069/40070 登记） | 否 |
| 8 | API-USER-05 | `POST /api/admin/user/export` | 用户导出 | 否 |

> **修正后的净结论**：
> - **严格按契约优先级**：P0 = REF-05 / RPT-03 / RPT-04 / **SIG-08** / **SIG-09**（**5 项**）；P2 = 7 项。
> - **本表按「小批次可执行结构」列 4 + 8**（SIG-09 留在 P2 组内并加 🟠 标记），以便与原文 3+8 的分组结构逐行对照；**执行顺序上 SIG-09 应随 SIG-08 一并优先做**（两者共用 `FileStorage` 签名 URL 出口，与 C-043 强协同）。
> - **缺口总数 11 → 12**，管理端已实现数 131 → **132**（口径随契约 143 → 144 同步）。
> - 依据：`IMPLEMENTATION-GAP-AUDIT.md` §3.1 / §3.2（脚本实测 `docs/_audit_scan.py`）。

### 3.2 非契约缺口 —— 4 项（实测发现的既有缺陷）

| # | 问题 | 类型 | 备注 |
|---|---|---|---|
| 1 | 导出文件下载恒 404 | Bug | 导出 URL 拼为 `/common/download/exports/xxx.csv`，但 download 要求 `{month}` 匹配 `\d{6}` → 路径段非法。**导出中心拿不到文件** |
| 2 | MKT-09 兑换码作废不可达 | 设计缺口 | MKT-06 返回**批次聚合**（无单码 id），MKT-09 却要求 `/{id}/invalid` → 前端无从获取 id。需补「按批次列单码」接口或改为按 `batchNo` 作废 |
| 3 | MSG-07/08 处置粒度不一致 | 设计缺陷 | MSG-07 按留言分组（返回 `latestReportId`），MSG-08 处理单条举报 → 一次只能处置最新一条 |
| 4 | `@PreAuthorize` 拒绝返回 500 | Bug | 见 §2.2 第 2 项 |

> **🟢🟡 批注（2026-10-01）· 4 项中 2 项已修复、2 项仍开放**
>
> | # | 问题 | 原判类型 | 2026-10-01 实际状态 | 批注 |
> |---|---|---|---|---|
> | 1 | 导出文件下载恒 404 | Bug | **已修复** —— `CommonController.java:113-116`，`{month}` 正则放宽为 `exports\|\d{6}`（原 `\d{6}`），**防目录穿越仍用绝对路径 `startsWith` 校验**（修复时未削弱安全） | 🟢 **已修复** |
> | 2 | MKT-09 兑换码作废不可达 | 设计缺口 | **仍开放** —— `PUT /redeem-codes/{id}/invalid` **源码已实现**（`MarketingController.java:200`），但 `MKT-06` 仍返回**批次聚合、无单码 `id`**，前端无从定位单码。**属设计口径问题，非实现缺口**，需产品先定「按批次列单码」还是「按 `batchNo` 整批作废」 | 🟡 **仍开放**（排独立批次） |
> | 3 | MSG-07/08 处置粒度不一致 | 设计缺陷 | **仍开放** —— `/message/reports`（`:167`）与 `/message/reports/{id}/handle`（`:179`）均已实现，粒度问题属**设计口径**，需产品定粒度 | 🟡 **仍开放**（排独立批次） |
> | 4 | `@PreAuthorize` 拒绝返回 500 | Bug | **已修复** —— `AuthorizationDeniedExceptionHandler.java:47-48` + `SecurityConfig.java:118-120` → HTTP **403** / 码 **`40021`** | 🟢 **已修复** |

> 已完成修复（留档备查）：`CommonController` 的 upload / download **相对路径 vs 绝对路径**问题——upload 曾把相对路径解析到 Tomcat 临时 work 目录（上传恒 500），download 曾拿相对路径比绝对 root（下载恒 404）。已统一为 `Paths.get(uploadDir).toAbsolutePath().normalize()`，并新增 `PUBLIC_IMAGE_WHITELIST` 让图片免鉴权。

---

## 4. 批次建议

### 4.1 协同强度分析

**强协同 —— 与小程序共享实现，必须同批**（拆开做等于重复劳动 + 语义漂移风险）：

| 共享件 | 管理端用途 | C 端用途 |
|---|---|---|
| `WxPayProvider` 桩 | REF-05 退款重试、RPT-03/04 对账 | 018 发起支付、019 支付回调 |
| `FileStorage` 抽象 | SIG-09 材料下载（签名 URL） | 043 文件上传 |
| `StockService` 库存内核 | —— | 013 下单锁库存 |
| `QrTokenService` 二维码签发 | 核销端扫码验证 | 020~022 票券二维码 |

**弱协同 —— 管理端独占，可同批也可后置**：§3.1 的 8 项 P2。

> 🟠 **批注（2026-10-01）**：`API-SIG-09` 虽列于上表「8 项 P2」，但**契约标注为 P0**（`API-CONTRACT-ADMIN.md:541`），与 C-043 上传强协同，**应随 `API-SIG-08` 优先做**。「8 项 P2」的措辞请按 [§3.1 修正分组](#2026-10-01-修正分组权威口径--12-项) 理解。

- **同批的好处**：联调期后端无需反复切分支/重启，一次编译一次验证；
- **同批的代价**：挤占小程序工期（8 项约占 T04 的 2/3 文件量）；
- **建议**：**同批做，但排在 C 端主链路（T03）之后**作为 T04 收尾。理由是其内部耦合低、不反向阻塞小程序；但不可插队到 T03 之前，否则小程序前端建好却无接口可调。

### 4.2 任务依赖与执行顺序

```
        T01 地基（双鉴权链 · 存储抽象 · 微信桩）
         │  ✅ 已完成（2026-10-01）
         ├────────────────┬──────────────────┐
         ▼                ▼                  │
    T02 领域层      T04 管理端 11 缺口        │
    （4 表 + 库存内核  （P0 3 项吃 T01 的桩）   │
      + C 端服务）      + 2 Bug + 8 项 P2 收尾  │
         │◀ 当前所处位置  │                  │
         ▼                │                  │
    T03 C 端 43 接口      │                  │
    （无微信依赖 40 条     │                  │
      依赖微信 3 条）      │                  │
         └────────┬───────┘                  │
                  ▼                          │
        T05 定时任务 + 端到端联调 ◄───────────┘
```

> **🟢🔴 批注（2026-10-01）· 进度状态与数字修正**
>
> - **T01 已完成**，**文档收口已完成**（8 项冲突闭环），**当前应执行 T02**。
> - 「T04 管理端 **11 缺口**」应订正为 **12 缺口**（新增 P0 的 `API-SIG-08`）；「**2 Bug**」中的两项（导出 404、`@PreAuthorize` 500）**已修复**，T04 现只剩 **12 项契约缺口 + 2 项开放的设计缺口**（MKT-09 / MSG-07 粒度，可后置）。
> - T02 / T03 强烈建议**同批**（C 端 43 接口零实现，T03 直接调用 T02 的 service，拆开写等于返工）。

**推荐执行序列**：

1. **收口**（小时级）：修 C 端扫描排除 → 补 `schema.sql` 7 张表 → 修导出下载 404 → 修 `@PreAuthorize` 500
2. **T01 地基**：api-c 补 security 依赖、C 端鉴权四件套、`FileStorage`、微信 Provider 桩、C 端错误码铺底
3. **T02 ∥ T04(P0)**：T02 走 C 端领域层；T04 走 3 项 P0（共享 T01 的桩）
4. **T03**：C 端 43 接口（其中 **40 条无微信依赖，立即可联调**）
5. **T04 收尾**：8 项 P2 + 管理端 6 个定时任务
6. **T05**：双端 `@Scheduled` 落地 + 双鉴权隔离校验 + 全链路自测

### 4.3 接口分类口径

| 分类 | 数量 | 说明 |
|---|---|---|
| C 端 · 无微信依赖 | **40 条** | 本批完整实现，可立即联调 |
| C 端 · 依赖微信 | **3 条**（001 wx-login / 018 发起支付 / 019 支付回调） | 桩驱动，主流程可跑通；资质到位后仅替换 Provider 实现 |
| 管理端 · P0 依赖微信 | 3 条 | 同上，走桩 |
| 管理端 · P2 无微信依赖 | 8 条 | 独立实现 |

> 🟠 **批注（2026-10-01）**：「管理端 · P0 依赖微信 3 条」不变；「管理端 · P2 无微信依赖 8 条」中的 **`API-SIG-09` 契约标 P0**，且 `API-SIG-08` 为**新增的 P0**（不依赖微信但阻断 C-024 报名链路）—— 故**管理端实际 P0 为 5 项**（REF-05 / RPT-03 / RPT-04 吃微信桩 + SIG-08 / SIG-09 走存储抽象）。

---

## 5. 待拍板事项

> 🟢 **批注（2026-10-01）：本节 H-1 / H-2 / H-3 三项【全部已闭环】，当前无待拍板事项。**
>
> | 事项 | 状态 | 裁决结果与回填位置 |
> |---|---|---|
> | H-1 token TTL | 🟢 **已闭环** | 采纳原建议值：`jwt.c.access-ttl-seconds = 7200`（2h）/ `jwt.c.refresh-ttl-seconds = 2592000`（30 天），均**可配置**。三处已同步：`BUSINESS-RULES.md §10.1` 第 **40/41** 项「已裁决（2026-10-01）」；契约 §9 **Q4/Q5** 回填「已裁决」；契约 §7.2 删除「待业务确认」标注。代码 `application.yml:50-51` 已冻结 |
> | H-2 `40002` HTTP | 🟢 **已闭环** | 采纳原建议方案（沿用共享 `GlobalExceptionHandler`）：契约 `:202` `40002` → HTTP **400**（变更说明 `:205-208`）；仅业务层 `throw new BizException(40002, ...)` 走 HTTP 200。**未**新增 `CMiniExceptionAdvice`，无双实现漂移风险 |
> | H-3 文档同步 | 🟢 **已闭环** | 契约 §9 **Q6~Q13、Q15 已逐条回填「已裁决 + 取值 + 权威来源条目号」**；`DATA-MODEL.md` 亦已补齐。**Q14（场馆地图导航，P2）无权威来源可引，仍为未决，但不阻塞本期 P0 交付** |

### H-1 C 端 token 有效期未冻结（契约 §9 Q4/Q5）

契约 §2.2/§7.2 已写 `accessToken=2h` / `refreshToken=30 天`，但 `BUSINESS-RULES.md §10.1` 仅有管理端 `admin.session_timeout_hours=2h`，**C 端值未回填上游**。

**建议裁决**：

```
jwt.c.access-ttl-seconds  = 7200      # 2h，与管理端会话语义对齐、兼顾安全
jwt.c.refresh-ttl-seconds = 2592000   # 30 天，移动端常驻体验
```

两者均须可配置；裁决后**同时回填 `BUSINESS-RULES.md §10.1`**。

### H-2 C 端 `40002` 的 HTTP 状态冲突

C 契约 §3.1 标注 `40002 → HTTP 200`；但共享 `GlobalExceptionHandler` 对 Bean Validation 失败返回 **HTTP 400**（`CommonErrorCode.PARAM_ERROR`），且管理端契约本身要求 400。

**建议方案**：C 端**沿用共享处理器**（参数错误 HTTP 400，语义最正确、两端一致），并把 `API-CONTRACT-MINIAPP.md §3.1` 的 `40002` HTTP 列修正为 400；仅业务层 `throw new BizException(40002, ...)` 走 HTTP 200。

> 若坚持严格按现契约，须在 api-c 增加 `CMiniExceptionAdvice` 覆盖——**不推荐**，双实现易漂移。

### H-3 文档同步

契约 §9 的 Q6~Q15 实际已在 `BUSINESS-RULES.md §10.1/§10.2` 冻结（`limit_per_idcard=1`、`refund.deadline_hours=24`、`realname.max_count=5`、`signup.max_resubmit=3`、`transfer.expire_hours=24`、`transfer.max_times=1`、`message.intercept_action=REJECT`、`upload=10MB/5`、`pay_timeout_minutes=15` 等），仅契约文档未回填「已裁决」。**请统一回填三份文档**（契约 / PRD / DATA-MODEL），避免实现方误判为「未决」。

---

## 附录 A：复核方法（可复现）

本文所有数字均可通过以下命令复现。

**管理端 mapping 与控制器计数**（Python 解析类级 `@RequestMapping` + 方法级 `@*Mapping`）：

```bash
cd manzhan-ticket
python -c "
import re,os,glob
total=0; res=[]
for f in glob.glob('manzhan-api-admin/src/main/java/**/*.java',recursive=True):
    s=open(f,encoding='utf-8').read()
    c=re.search(r'@RequestMapping\(\s*\"([^\"]+)\"',s)
    base=c.group(1) if c else ''
    for m in re.finditer(r'@(Get|Post|Put|Delete|Patch)Mapping(?:\(\s*(?:value\s*=\s*)?\"([^\"]*)\")?',s):
        total+=1; res.append((m.group(1).upper(),base+(m.group(2) or ''),os.path.basename(f)))
print('mapping:',total,'controllers:',len(set(r[2] for r in res)))
"
```

> ⚠️ 正则必须同时兼容**无参 `@GetMapping`**（挂在类前缀上）与带参形式，否则会漏计并误报缺口。

**C 端启动阻塞验证**：

```bash
grep -l "domain.admin.mapper" manzhan-domain/src/main/java/com/manzhan/domain/admin/service/*.java | wc -l
# 期望输出：9  → 而 C 端 @MapperScan 不含 admin.mapper ⇒ 启动必失败
```

> **⚠️ 该命令口径不全（2026-10-01 修正）**：只扫了 `admin/service` 一个包，漏掉了跨包引用
> （`domain/user/service/UserAdminService`）。正确做法是**全库扫描**：
>
> ```bash
> grep -rln "import com.manzhan.domain.admin" manzhan-domain/src/main/java --include=*.java \
>   | grep -v "/domain/admin/"
> # 修复前期望输出：…/domain/user/service/UserAdminService.java（即需额外排除的跨包类）
> # 修复后期望输出：为空（除被排除者外，无其他非 admin 包引用 admin.*）
> ```

**api-c 规模与依赖**：

```bash
find manzhan-api-c/src -name '*.java' -exec cat {} + | wc -l          # 215
grep "artifactId" manzhan-api-c/pom.xml | grep -c security            # 0
```

**schema.sql 与 Flyway 分叉**：

```bash
grep -c "^CREATE TABLE" manzhan-common/src/main/resources/db/migration/V1__baseline.sql                               # 33
ls manzhan-common/src/main/resources/db/migration/                    # V1~V11
for t in export_task coupon coupon_grant redeem_code notice sensitive_word signup_checkin; do
  grep -q "CREATE TABLE.*\`$t\`" manzhan-common/src/main/resources/db/migration/V1__baseline.sql && echo "$t 有" || echo "$t 缺"
done
```

**domain 分层规模**：

```bash
find manzhan-domain/src -name '*.java' -exec cat {} + | wc -l         # 11450
for d in manzhan-domain/src/main/java/com/manzhan/domain/*/; do
  echo "$(basename $d): entity=$(ls $d/entity/*.java 2>/dev/null|wc -l) mapper=$(ls $d/mapper/*.java 2>/dev/null|wc -l) service=$(ls $d/service/*.java 2>/dev/null|wc -l)"
done
```

---

## 附录 B：本评估**未**做的事

为避免误解，明确边界：

- 本文为**只读评估**，除修复既有 upload/download 缺陷外未改动任何业务代码
- **未做浏览器级 E2E**（缺 admin 密码）
- 定时任务未实现（`@Scheduled` = 0）属**已确认事实**，非本评估新发现，但被列为上线前必办
- C 端启动阻塞为**静态分析 + 依赖链推导**确认，未实际启动 api-c 复现（因依赖链上 L1 已必然失败，启动无信息增量）

---

> ## 2026-10-01 批注收尾 · 本文现状一句话总结
>
> **本文 9 条过期结论已就地标注完毕（8 条解除 / 过期，1 条「4 表无实体」仍成立），6 项开工前置全部完成，3 项待拍板事项全部闭环，12 项契约缺口与 2 项设计缺口为唯一剩余工作。**
>
> **下一个动作**：**T02 领域层**（`Cart` / `CartItem` / `Pass` / `PassApply` 四表实体 + Mapper、`StockService` 库存内核、C 端 service、微信桩接线）。开工前须先读 [`IMPLEMENTATION-GAP-AUDIT.md`](IMPLEMENTATION-GAP-AUDIT.md) §2.1（T01 地基核验）与 §6（补齐顺序），**并特别注意 `pass.type` 为七值**（`API-CONTRACT-MINIAPP.md` §8.1，2026-10-01 已从三值补齐）。
>
> **未闭环项一览（供排期）**：
> | # | 项 | 性质 | 归属批次 |
> |---|---|---|---|
> | 1 | T02 4 表实体 / Mapper / `StockService` | 🟡 **仍成立**（KICKOFF §1.1） | **T02（当前）** |
> | 2 | C 端 43 接口 + DTO | 零实现 | T03 |
> | 3 | 管理端 12 项契约缺口（含 P0 的 SIG-08 / SIG-09） | 依赖项 | T04 |
> | 4 | 14 个定时任务（`@Scheduled` = 0） | 兜底，主链路通后验证 | T05（api-c 8 + api-admin 6） |
> | 5 | 错误码 40068 / 40069 / 40070 契约未登记 | 文档缺口 | T04（随 `API-CMS-12`） |
> | 6 | MKT-09 兑换码单码粒度 / MSG-07·08 处置粒度 | **设计口径**，需产品拍板 | 独立批次 |
> | 7 | `ARCHITECTURE.md:229` 写「`coupon`/`redeem_code` P1 延后不建表」与 V11 已建表不符 | 文档回填 | 下一批文档收口（**不影响编码**） |
> | 8 | `BUSINESS-RULES.md C-5`：`ARCHITECTURE.md` / `PRD.md` 的积分模块待清理 | 文档债 | 下一批文档收口（积分本期不落地） |
> | 9 | `DATA-MODEL.md` ER 图未含 7 张新表 | 图纸范围 | 下一批文档收口（§5.8.2 逻辑外键清单为准） |
