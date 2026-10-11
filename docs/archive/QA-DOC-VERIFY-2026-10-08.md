# QA 复核报告：小程序文档更新正确性

> 复核者：严过关（Yan）· QA Engineer ｜ 复核日期 2026-10-08 ｜ 轮次 **Round 1**
> 范围：`D:/Project/ticket/manzhan-ticket/docs/*.md` 口径残留 + 数字复现 + 架构纪律 7 条
> **路由判定：🔴 Engineer** —— 源码未被动过（✅ 验证通过），但**文档存在 15 处 Bug**

---

## 0. 一句话结论

工程师声称 `IS_PASS: YES`，但**独立复跑否证**：后端代码零改动 ✅，架构纪律 7 条全绿 ✅，**但文档数字层错误 15 处**，
其中 **3 处是主理人点名的高危项**（57 口径 × 12 处、43/43 违规 × 1 处、管理端 145 口径缺失 × 6 处），
另有 **4 处实测数字与文档不符**（TEMP-T03、summary-tabs、README 漏报、admin Controller 数）。

---

## 1. 「57」全域扫描 —— 12 处真实残留（主理人报 8 处，**实际多 4 处**）

### 1.1 判定为真· 错误（必须改）

| # | 文件:行号 | 现文（摘） | 应改为 |
|---|---|---|---|
| E1 | `MINIAPP-PROGRESS-STATUS.md:203` | `N17｜mapping 标注总数｜grep -rE "@(Get\|Post\|Put\|Delete\|Request)Mapping" ｜期望 57｜**57**｜✅` | **根因**。该 grep 把类级 `@RequestMapping` 计入 → 43+14=57。应改为 `grep -rE "^\s+@(Get\|Post\|Put\|Delete\|Patch)Mapping"` 期望 **43**（方法级），并另立`N17b` 类级 14 |
| E2 | `MINIAPP-PROGRESS-STATUS.md:111` | `§4 P0 接口｜**43**｜**43**｜0｜🟢 已全部落地（计入下方 **57** 条 mapping 之中）` | 🔴🔴 **违反主理人禁令**（详见 §3）。应改为「契约 P0 43 条 / 方法级 43 条 / **逐条对账未做**」，已实现与缺口列**不得填 43 与 0** |
| E3 | `MINIAPP-PROGRESS-STATUS.md:114` | `C 端合计（实测）｜14 Controller / **57 mapping**｜2｜**57 含 P0 + P1/P2**` | `14 Controller / **43 方法级 mapping**（+ 14 类级 @RequestMapping，宽口径 57）`；删除「57 含 P1/P2」（实测 P1/P2 = 0 实现） |
| E4 | `MINIAPP-PROGRESS-STATUS.md:101` | `BE-3｜**14 Controller / 57 mapping**（X-1 风险解除）` | `14 Controller / 43 方法级 mapping` |
| E5 | `MINIAPP-PROGRESS-STATUS.md:260` | `后端 **57 接口**就绪` | `后端 **43 个方法级接口**就绪`（现文「57 接口」直接声称 57 个接口，与 43 冲突） |
| E6 | `IMPLEMENTATION-GAP-AUDIT.md:26` | `14 Controller / **57 mapping**…注：契约 P0 为 43 条，**57 含 P1/P2**` | `14 Controller / **43 方法级 mapping**（另14 条类级 @RequestMapping 为路径前缀，不计入接口数）`；**删除「57 含 P1/P2」** |
| E7 | `IMPLEMENTATION-GAP-AUDIT.md:54` | `14 Controller / **57 mapping**（契约 P0 43 条为子集，**57 含 P1/P2**）` | 同 E6 |
| E8 | `KICKOFF-ASSESSMENT.md:70` | `14 Controller / **57 mapping**（契约 P0 为 43 条，**57 含 P1/P2**）` | 同 E6 |
| E9 | `MINIAPP-ARCHITECTURE-REVIEW.md:16` | `**88 个 java / 14 Controller / 57 mapping**` | `88 个 java / 14 Controller / **43 方法级 mapping**` |
| E10 | `MINIAPP-FRONTEND-AUDIT.md:45` | `**14 Controller / 57 mapping**` | `14 Controller / 43 方法级 mapping` |
| E11 | `MINIAPP-IMPLEMENTATION-PLAN.md:597` | `实测 14 Controller / **57 mapping**` | `实测 14 Controller / 43 方法级 mapping` |
| E12 | `MINIAPP-IMPLEMENTATION-PLAN.md:750` | `14 Controller / **57 mapping**（注意：契约 P0 为 43 条，**57 含 P1/P2**）` | 同 E6 |

### 1.2 判定为假· 无关数字（**不要动**，避免误伤）

`API-CONTRACT-ADMIN.md:3385/3650`（`0.5793` 小数）· `API-CONTRACT-MINIAPP.md` 12 处（sessionId/orderId 数字串含 "57"）·
`DATA-MODEL.md:1422`（`schema.sql:1157`）、`:1686`（表格行号 57）· `KICKOFF-ASSESSMENT.md:193`（「其余 57 条 import」，与 mapping 无关）·
`MINIAPP-ARCHITECTURE-REVIEW.md:388`（`request.js:146-157` 行号）· `MINIAPP-IMPLEMENTATION-PLAN.md:537/553`（`57.1%` 百分比）·
`MINIAPP-T01-VERIFICATION.md:29/34/62/151/154/323`（`157 条断言`、行号）

---

## 2. 「165」扫描 —— ✅ 零残留

`grep -rn "165" *.md` 仅命中 `PRD.md:194/195/198/279` 的 `IMG_0165`（原型图编号），与 mapping 无关。

**但**：`grep -rE "@(Get|Post|Put|Delete|Request)Mapping" manzhan-api-admin/src/main/java/ | wc -l` = **165**（= 145 + 20）。
文档目前未写 165 ✅，但**必须显式声明管理端口径**，否则下一个读者用同一条 grep 会得出 165 并再次引发口径漂移。

---

## 3. 「43/43」高危项 —— 1 处违规（`MINIAPP-PROGRESS-STATUS.md:111`）

**实测依据**：
```
$ ls manzhan-api-c/.../miniapp/controller/     → 14 个 Controller
  AuthController  CartController  EventBrowseController  FileController
  MessageController  OrderController  PassController  PayNotifyController
  RealnameController  RefundController  SignupController  TicketController
  TransferController  UserController
$ grep -rniE "banner|cms|coupon|redeem|checkin" controller/
  → 仅命中 checkinRule / signing / checkedIn **字段**，无任何 1xx 端点
$ grep -rn "/api/cms" --include="*.java" manzhan-api-c/src/main/java | wc -l → 0
$ find manzhan-api-admin -name "CmsController.java" → manzhan-api-admin/.../CmsController.java（存在）
```
→ **C 端 P1/P2（API-C-1xx）实测 0 实现**，「57 含 P1/P2」**事实不成立**。

**结论**：`43`（方法级）与 `43`（契约 P0）是**数值巧合**，两者从未逐条对齐。文档 `:111` 写成
`契约 43 | 已实现 43 | 缺口 0 | 🟢 已全部落地` ——这正是主理人明令禁止的「43/43 已覆盖 / P0 100% 完成」表述。
`grep "43/43\|100%.*P0\|P0.*100%"` 命中 3 处，另 2 处（`MINIAPP-ARCHITECTURE-REVIEW.md:45/282/349`）为
**2026-10-06 历史原文「43 条 P0 接口 100% 未实现」**，方向相反且属快照原文，**判定：不改**（但须确认其批注块已声明过期）。

---

## 4. 管理端 139/140 —— 6 处需补口径说明（原值保留）

实测：`145 方法级 + 20 类级 = 165 宽口径`，21 个 Controller 中 20 个带类级前缀。
文档中的 `139 / 140` 是**2026-09~10 月的宽口径历史计数**，与145（方法级）**不可直接比**。

| 文件:行号 | 现文 | 处置 |
|---|---|---|
| `IMPLEMENTATION-GAP-AUDIT.md:58` | `139 mapping / 11 项缺口` → `**140 mapping** / 12 项缺口` | 保留原值，**补口径注** |
| `IMPLEMENTATION-GAP-AUDIT.md:287` | `现 **140 mapping**，12 项缺口` | 同上 |
| `KICKOFF-ASSESSMENT.md:31` | `**140 mapping**（20 个 Controller）` | ⚠️ 除口径外，**Controller 数也错**：实测 **21 个**（20 个带类级前缀）。应写「21 个 Controller，其中 20 个带类级 `@RequestMapping`」 |
| `KICKOFF-ASSESSMENT.md:92` | `约 92%（139 mapping / 契约 143 条）` | 原文保留，批注补口径 |
| `KICKOFF-ASSESSMENT.md:101` | `**140 mapping**；契约 144 条；缺口 12 项` | 补口径注 |
| `KICKOFF-ASSESSMENT.md:248` | `管理端契约 144 条、mapping 140、已实现 132、缺失 12` | 补口径注 |

**建议统一口径句**（写入各批注块）：
> 口径说明：本文 140 mapping 为 2026-10-01 **宽口径**历史计数（含类级 `@RequestMapping`）。
> 2026-10-08 复测：**方法级 145 条 + 类级 20 条 = 宽口径 165 条**，21 个 Controller。
> 与 145（方法级）**不可直接比较**。

---

## 5. 实测数字 vs 文档数字差异表

| 项 | 实测值 | 文档值 | 结论 |
|---|---:|---:|---|
| C 端方法级 mapping | **43** | 57（12 处） | 🔴 **口径错**，虚高 14（把类级前缀当接口） |
| C 端类级 `@RequestMapping` | **14** | 未区分 | 🔴 缺失 |
| C 端 Controller | 14 | 14 | ✅ |
| C 端 java 文件 | 88 | 88 | ✅ |
| **C 端 P1/P2（1xx）实现** | **0** | 「57 含 P1/P2」 | 🔴 **事实错误** |
| admin 方法级 mapping | **145** | 未声明 | 🔴 缺失 |
| admin 类级 `@RequestMapping` | **20** | 未声明 | 🔴 缺失 |
| admin Controller | **21** | 20（`KICKOFF:31`） | 🔴 错 1（20 是「带前缀」数） |
| admin 宽口径 | 165 | 文档无 | ✅ 无残留 |
| 小程序文件总数 | 89（含未跟踪） | — | ℹ️ `git ls-files` = 88 ✅ 文档口径正确 |
| 小程序代码行数 | **7746** | 7746 | ✅ |
| `pages/` 子目录 | dev/index/signup/user（4 个） | 4 个 | ✅ |
| `project.config.json:6` appid | `wx2c887a8af0ef0996` | 同 | ✅ |
| **TEMP-T03 命中数** | **4** | 3（`PROGRESS:76`、`:164`） | 🔴 **实测 4**（board.js:2、board.js:5、board.wxml:1、board.wxss:1） |
| **summary-tabs 全仓命中** | **2** | 0（`PROGRESS:85` B1） | 🔴 **实测 2**（README.md:225/226 文字提及）。代码 0 命中 ✅，验收条件应写「`behaviors/` 下 0 命中且文件不存在」 |
| **miniapp 工作区脏文件** | **2**（`project.config.json` + `README.md`） | 1（`:32` / `:179` N4） | 🔴 **漏报 `README.md`**（本次同步了 AppID 口径） |
| 后端仓 `.java` 变更 | 0 | — | ✅ **工程师未碰代码** |
| 后端仓 git status | 8 M(docs) + 1 ??(新文件) | 「8 份文档」 | ⚠️ 表述漏新文件本身（§2 已说明性质，可接受） |
| 后端 HEAD / 提交 / 文件 | 8c084a5 / 13 / 497 | 同 | ✅ |
| admin HEAD / 提交 / 文件 / 干净 | 3caf202 / 6 / 273 / ✅干净 | 同 | ✅ |
| miniapp HEAD / 提交 / 文件 | a6dad87 / 1 / 88 | 同 | ✅ |
| Flyway 版本 | V9/V10/V11（至 V11） | 至 V11 | ✅ |
| 白名单 `PUBLIC_GET_PATHS` | 6 条 GET | 6 条 | ✅ |
| `summary-tabs.js` 文件 | 不存在（behaviors 仅 3 个） | 缺失 | ✅ |
| services / fixtures | 15 / 11 | 15 / 11 | ✅ |
| 分层文件数 | 3/25/1/2/16/27/7 | 同 | ✅ |

---

## 6. 架构纪律 7 条 —— ✅ **全部通过**（工程师未碰代码）

| 纪律 | 期望 | 实测 | 结论 |
|---|---:|---:|---|
| D1 `wx.request` in pages | 0 | **0** | ✅ |
| D2 `utils/request` in pages | 0 | **0** | ✅ |
| D3 `'/api` in pages | 0 | **0** | ✅ |
| D4 `TEMP-T03` | 收口后 0 | 4（全在 dev/board） | 🟡 预期内，**但数字应记4 非 3** |
| D5 `mockScene` in pages | 收口后 0 | 7（全在 dev/board） | 🟡 预期内 ✅ |
| D6 `value / 100` in format.js | 1 | **1**（`:86`） | ✅（`countdown/index.js:30` 的 `/1000` 合规） |
| D7 WXSS `&-` 嵌套 | 0 | **0** | ✅ |
| D8 Taro/uni-app 污染 | 0 | **0** | ✅ |
| 后端仓变更范围 | 仅 docs | 仅 `docs/*.md` | ✅ **零 .java 变更** |

---

## 7. 批次看板 §3 —— ✅ **数字全部正确**

| 批次 | 计划 | 完成 | 未开工 | 页面净增 | 核对 |
|---|---:|---:|---:|---:|---|
| T01 | 6 | 6 | 0 | 0 | ✅ |
| T02 | 5 | 5 | 0 | 0 | ✅ |
| T03 | 5 | 4 | 1 | 0 | ✅ |
| T04 | 5 | 0 | 5 | +2 | ✅ |
| T05 | 7 | 0 | 7 | +3 | ✅ |
| T06 | 6 | 0 | 6 | +3 | ✅ |
| T07 | 6 | 0 | 6 | +4 | ✅ |
| T08 | 5 | 0 | 5 | +2 | ✅ |
| T09 | 6 | 0 | 6 | +4 | ✅ |
| **合计** | **51**（6+5+5+5+7+6+6+5+6） | **15**（6+5+4） | **36**（1+5+7+6+6+5+6） | **+18** | ✅ |
| **完成度** | — | **15/51 = 29.41%** | 36/51 = 70.59% | — | ✅ |
| **页面完成率** | — | **0 / 18 = 0%** | — | — | ✅ |

§10 章节齐全性：§1 一句话现状 ✅ / §2 三仓表 ✅ / §3 批次看板 ✅ / §4 阻塞项 ✅ / §5 后端就绪度 ✅ /
§6 纪律 ✅ / §7 技术债 ✅ / §8 DoR ✅ / §9 文档地图 ✅ / §10 变更记录 ✅ —— **10 章齐全**

---

## 8. 修复清单（交回工程师，按优先级）

### P0 — 口径错误（必改，12 处）
E1 ~ E12，见 §1.1 表格。**E1 是根因**，先改 E1 再改其余；E2 须同时去掉「已全部落地 / 缺口 0」。

### P1 — 缺失口径声明（6 处）
§4 表格 6 处 `139/140` 补口径注；`KICKOFF:31` Controller 数 20 → **21**（20 个带类级前缀）。

### P1 — 实测数字纠偏（4 处）
- `PROGRESS:76` 与 `:164`：`TEMP-T03` **3 处 → 4 处**
- `PROGRESS:85` B1：`全仓 grep summary-tabs 0 命中` → **`behaviors/` 下 0 命中、文件不存在；全仓 2 命中均为 README 文字提及**；B1 验收条件同步改写
- `PROGRESS:32` 与 `:179` N4：工作区脏文件补 **`README.md`**

### P2 — 建议（非阻塞）
- `PROGRESS:112` §6 P1/P2 行：按主理人「不要先改数字」保持挂起 ✅，但可补一句实测旁证「`ls controller/` 14 个中无 Banner/Cms/Coupon/Redeem 相关 Controller，`grep -rn "/api/cms" api-c` = 0」，强化「0 实现」结论
- `MINIAPP-ARCHITECTURE-REVIEW.md:45/282/349` 的「43 条 P0 100% 未实现」为快照原文，方向与现文相反，**确认其 2026-10-08 批注块已声明过期即可，不必改原文**

---

## 9. 智能路由判定

### 🔴 **Send To: Engineer**

**理由**：
1. **源码侧全部通过** —— 后端仓 `git status` 仅 `docs/*.md` 变更，**零 `.java` 改动**；小程序仓仅 `project.config.json`（AppID 回填）+ `README.md`，均为文档/配置，**架构纪律 7 条 + D8 全绿**。
2. **文档侧 15 处 Bug**，其中主理人点名的 3 类高危项**全部命中且比预估更多**：
   - 「57」真实残留 **12 处**（预估 8 处，**漏报 4 处**：`PROGRESS:111/203/260`、`ARCH-REVIEW:16` 中的后两处计数）
   - 「43/43 已全部落地」**确实存在**于 `PROGRESS:111`，违反明令禁令
   - 管理端 145 口径**完全缺失**，且 `KICKOFF:31` Controller 数错 1
3. **超出工程师自测能力边界**：其N17 复核命令 `grep -rE "@(Get|Post|Put|Delete|Request)Mapping"` **把类级 `@RequestMapping` 计入**，因而恒等于 43+14=57，自测「✅ 通过」。这不是执行疏忽，而是**复核命令本身口径错误**——必须更换 grep 模式（加 `^\s+` 锚定缩进 + 排除 `Request`）后重跑。

**测试脚本**：本轮全部为shell 复跑（幂等、可重现），无需落盘脚本；实测命令已逐条列于 §5/§6，可直接复现。

**Round 1 结束 → 交回工程师修复上述 P0/P1 共 16 项，修复后我执行 Round 2 回归。**
