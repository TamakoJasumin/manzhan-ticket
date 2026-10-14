# 项目完成度实测审计（文档 ↔ 代码）

> 版本 **v1.0** ｜ 日期 **2026-10-12** ｜ 性质：**实测审计**（全部结论由grep /脚本 / 直读源码得出，附可复现命令）
> 审计范围：三仓全部代码 + `docs/` 全部 25 份文档
> 审计方式：三路并行静态实测（后端 / 小程序 / 管理端），关键结论由主审独立复核
> ⚠️ **本报告是一次"文档可信度"审计**：结论重点不在"做了多少"，而在**文档说的和代码做的差多少**。

---

## 0. 一句话结论

> **代码质量真实且不低，但"完成度"被系统性高估。**
>
> 分层看：**"能演示"约 85%，"能上线"约 25%**。
>
> 最刺眼的一处偏差：小程序看板自称 **50/51 = 98%**，实测**页面壳子 96%、真实可用约 62%**。
> 差的36 个百分点不在代码质量，而在**"写完"到"验过"这一步从未走完**。

---

## 0.5 晚间复核块（2026-10-12 主审补记，引用以此块为准）

> ✅ **已落地但报告正文未及回填的项**：
> ① 票券二维码（`3edcda4`/`efdfb93`，真机扫码待验）；
> ② 管理端 **MSG-05 敏感词导入 UI 已接线**（`src/views/message/sensitive/index.vue` 调 `importSensitiveWords`）——`ADMIN-WEB-CLOSURE-ROADMAP.md` D6③ 应勾销，管理端真实缺口 14 → **13 条**；
> ③ **C 端 CMS 已解除**（api-c `CmsController` + `DictController`）——`EXTERNAL-COMPLIANCE-ITEMS.md` D 项应改 ✅；
> ④ 订阅消息授权入口已接线（`services/subscribe.js` + signup 页）、AppID 已 commit、`DATA-MODEL.md` §4 已补齐 **40 表**（与 `V1__baseline.sql` 零差异）。
>
> 🔵 **口径统一**：小程序 mock 分支按 `mock.resolve` 一一对应为 **61 处**；正文 §D3 的「79 处」是含注释的字符串命中，两者不可混用。
>
> 🔴 **路径**：工作区实为 **`F:/ticket`**；v3.0 的「63 处订正」把正确的 `F:` 改成了错误的 `D:/Project/ticket`，**方向完全搞反**。本版已全文订正回 `F:`（§D5 重写）。
>
> 🔴 **新增风险（比任何待办都优先）**：后端 **22 项改动未入库**，含 `V1__baseline.sql` 被改（V14/V15/V16 并入，+176 行）+ `docs/schema.sql` 被删 + 基线首行被加 BOM。**已执行迁移被改动**，真实库上 Flyway 校验和会失败；`docs/README.md` 已按「已并入」描述——**文档超前于提交**。
>
> ❌ **仍空缺**：`POST /user/menu` 后端无任何映射（`UserAdminController` 无 menu 端点），前端 `src/api/user.ts:33` 仍在调（§D7#7 未决）。

---

## 0.6 2026-10-14 复核块（资金链路 + 读路径批次落地后，**引用以此块为准**）

> ✅ **已落地、正文未及回填的项**：
> ① **支付 SDK 已接入**（`wechatpay-java` 0.2.17，放 domain 层）；`WxPayProviderReal` 四方法全部实现
> （`jsapiPrepay`/`verifyAndDecrypt`/`queryOrder`/`refund`，另新增 `queryRefund`）→ **§D1 与 §P0-1 已解决**；
> **真实验签与真实退款仍未跑过一笔**（商户号材料未到位），支付「真实起调」仍为 0。
> ② **不安全默认值已拆除**：`WxPayProviderStartupGuard`（BFPP 前置）对空白/非法值/生产类 profile+stub 拒绝启动
> → §D1 风险 1（伪造回调 0 元出票）已消除。
> ③ **REF-05 退款重试已解决**（`RefundExecuteService`：APPROVED→REFUNDING→REFUNDED/FAILED，Redisson 锁在事务外；
> 终审 afterCommit 触发）→ 管理端真实功能缺口 14 → **13 条**，契约 P0 缺口 3 → **2 条**（RPT-03/04 对账报表）。
> ④ **D7 三个管理端定时任务已在库**（`c9f7bf0`：signup-item-close 完整实现 + admin-log-archive / report-precompute 扫描壳）
> → 定时任务 **7/14**。
> ⑤ **C 端 16 条 P1/P2 编译 + 冒烟已过**（全项目 compile SUCCESS；18080 health / doc.html / pay-notify 全绿）；
> **逐域真实回归仍未跑**，不得计入可用完成度。
> ⑥ **V2 志愿者档案批次全量落地**（档案全局一人一档 / 有效出勤流水 / 拉黑守卫 / 双端管理界面，双端启动冒烟过）。
> ⑦ **读路径优化**：`ReportService` 13 处全表扫描 → SQL 聚合；`EventBrowseService` 缓存实读实写 + 14 处写操作接入失效。
> ⑧ **订单 Tab 筛选收敛**为 `OrderTab` 枚举（`939b5fa`，C 端订单列表只剩 `tab` 一个筛选参数）。
>
> ⚠️ **仍空缺**：RPT-03/04 对账报表（阻塞于支付数据源）；api-c 5 个定时任务；小程序逐域回归 + mock 回收；
> 商户号 / 演出许可证 / 模板 ID / 域名四类外部材料（见 `EXTERNAL-COMPLIANCE-ITEMS.md`）。
> ⚠️ **工作区状态**：批次 1/2 与 V2 改动**尚未 commit**（含未跟踪的 `V7__perf_indexes.sql` 与 `RefundExecuteService.java`），
> 引用提交号前先 `git status` 核对。

---

## 1. 总完成度（三仓实测）

| 仓库 | 规模实测 | 文档声称 | 实测完成度 | 判定 |
|---|---|---|---:|---|
| **manzhan-admin-web** | 68 vue / 94 ts / 24562 行 | **未盘点**（看板 §2 说明「本次聚焦小程序」） | **85~90%** | 🟢 最高，但有未入库风险 |
| **manzhan-api-c + api-admin** | 216 端点 / 502 java（src/main）/ 40 表 | **接口层"基本齐备"** | **55~65%** | 🟡 接口高、质量高、可运行性低 |
| **manzhan-miniapp** | 172 文件 / 25946 行 / 19 页 | **98%（50/51 任务）** | **壳子 100% / 真实可用 62%** | 🔴 口径混淆最严重（二维码已由 `3edcda4` 落地，mock 回收与回归仍未做） |

### 1.1 分维度加权

| 维度 | 完成度 | 实测依据 |
|---|---:|---|
| **管理端页面接线** | **85~90%** | 35/35 页面真实调 API；契约 133 条唯一路径接入 114 条（85.7%，`942bfe5` 补登记 5 条均已接线）；真实功能缺口 14 条 |
| **后端接口层（admin）** | **95~98%** | 契约 149 条 → 147 条有实现（`942bfe5` 后） |
| **后端接口层（C 端）** | **68~72%** | P0 43/43 全落地；P1/P2 16 条已落地且编译/冒烟通过（`63d48f8`，逐域回归未跑，见 §0.6⑤） |
| **数据库 schema** | **85~90%** | 40 表 ≡ `schema.sql`，但迁移链脆弱 |
| **业务规则落地** | **50~60%** | 定时任务 **7/14**（`e4210f5` 4 个 + 2026-10-12 下午 B2 批次 3 个：signup-item-close 完整实现并实测翻状态，admin-log-archive/report-precompute 扫描壳）→ 高危流转 3 条已激活 |
| **支付与资金链路** | **0~10%** | **微信支付 SDK 依赖数 = 0** |
| **测试** | **2~5%** | 11 个 `@Test` / 216 端点 / 40 表 |
| **运维能力** | **15~25%** | 4/14 任务已落地（Spring `@Scheduled` + Redisson 锁，无 xxl-job/quartz）；`manzhan.job.enabled` 仅 prod/remote 开 |
| **文档完备性** | **90~95%** | 契约编号自洽；5 条未登记接口已补登记（`942bfe5`） |

---

## 2. 与文档的偏差清单（按严重度）

### 🔴 D1｜支付 provider 默认值是**不安全默认值**

**文档**：未在任何显眼位置提示此风险。
**实测**（`manzhan-api-c/src/main/resources/`）：

| profile | provider |
|---|---|
| `application.yml`（默认） | `${MANZHAN_WX_PROVIDER:**stub**}` |
| `application-local.yml` | `stub` |
| `application-demo.yml` | `demo` |
| `application-prod.yml` | **`real`** |
| `application-remote.yml` | **`real`** |

`WxPayProviderStub.verifyNotify` **恒返回 `true`**（第 100-103 行），类注释自己写明：

> 「生产实现必须真实验签（否则任何人都能伪造支付成功通知，直接造成「0 元出票」）」

**双重风险**：
1. **未设`MANZHAN_WX_PROVIDER` 时默认落到 stub** → 任何人都能构造支付成功回调 → 订单置 PAID → 免费出票。
2. **`prod`/`remote` 指向 `WxPayProviderReal`，而该类 4 个方法全部抛 `WxPayNotImplementedException`** → 生产点支付必然失败（吵闹但安全）。
3. `grep -rniE "wechatpay|wxpay" --include=pom.xml .` → **0 命中**，支付 SDK 根本没进依赖。

> 📌 **团队是知情的**（注释有完整论证），但知情≠解决。**这是全项目最重的一笔安全债。**

---

### 🔴 D2｜定时任务 0/14，状态机在生产永不流转

> ✅ **2026-10-12 后续更新（`e4210f5`）**：本节「0/14」结论**已部分过期**。现已落地 **4/14**
> （order-timeout-close / ticket-expire / stock-reconcile / refund-retry 壳）并真机验证，
> 超时关单、票券过期、库存对账三条高危流转已激活；`SchedulingConfig` 也已加上
> `@EnableScheduling` + `@ConditionalOnProperty` 分档开关。剩余 10 个未实现
> （api-c 5：order-pay-query / event-finish / signup-notify / transfer-expire / order-completed-batch；
> admin 5：refund-query / pay-reconcile / report-precompute / admin-log-archive / signup-item-close）。
> 下文保留原始实测记录供追溯。

**文档**：`BUSINESS-RULES.md` §9 定义 14 个任务；`ARCHITECTURE.md` §8 分配归属（api-c 8 / admin 6）。
**实测**：`@Scheduled` 全项目 **3 处命中，全部在 Javadoc 注释里**；两个 `SchedulingConfig.java` 是**空类体**，注释自认：

> `manzhan-api-admin/config/SchedulingConfig.java:10`：*「本检查点无任何 `@Scheduled` 方法。」*

无 xxl-job / quartz 依赖（pom 0 命中）；`biz:lock:job:` 锁 key 实际使用 0 次（4 处命中全为注释）。
且 `manzhan.job.enabled: false` 是默认开关。

**连带后果**——这 9 条状态流转在生产**永远不会自动发生**，只能靠改库或人工干预：

| 未触发的流转 | 后果 |
|---|---|
| PENDING_PAY → CLOSED | 超时未付订单永远挂着，占用库存 |
| UNUSED → EXPIRED | 过期票券仍显示有效，可被核销 |
| TRANSFERRING → UNUSED | 转让中断卡死，用户资产悬空 |
| 票券过期 / 通行证过期 / 报名截止 | 过期票仍可核销 = **资损** |
| PAID → COMPLETED | 订单永不完成，对账基数错 |
| 退款失败重试 | 用户退款卡死 |

> ⚠️ 已存在的"半落地"：`StockService.reconcile()` 方法体已写好，但**无任何调用方**，注释自认「待落地 `@Scheduled`」。按文件数统计会严重高估。

---

### 🔴 D3｜小程序"98%"是**口径混淆**，真实可用约 62%

**文档**：`MINIAPP-PROGRESS-STATUS.md` v2.2 → **任务完成度 50/51 = 98%**。
**实测拆解**：

| 事实 | 实测值 | 对 98% 的影响 |
|---|---|---|
| 页面四件套齐备 | **19/19 = 100%** | ✅ 加分 |
| app.json 注册 ↔ 磁盘 | 19 ↔ 19，**零差异** | ✅ 加分 |
| 事件绑定有定义 | **165/165，零缺失** | ✅ 加分 |
| `wx.request(` 在页面层 | **0 命中**（红线守住） | ✅ 加分 |
| **mock 分支未回收** | **61 处 / 全15 个 service / 1493 行 fixtures**（79 处为含注释的字符串命中，口径见 §0.5） | ❌ 未计入扣分 |
| **逐域真实后端回归** | **未跑过**（看板 §8.3 标注"待执行"） | ❌ 未计入扣分 |
| **真实扣款能力** | **0**（`simulatePay` 跳过 `wx.requestPayment`） | ❌ 未计入扣分 |
| **票券详情不出示二维码** | 全仓 0 个 QR 库 | ❌ 文档 TD 表未登记 |

**差距的五个来源**：

1. **口径错位（最主要）** — "50/51" 计的是**任务勾选率**，判定依据是"代码存在 + 纪律自检通过"，**不是"功能在真实环境可用"**。用勾选率冒充产品完成度。
2. **已标注"待验证"的项被计入分子** — TD-9 明写「机制已落地，**待逐域验证**」，但 T09-06 的 5/6 仍全额进 50。
3. **快照过期 5 个提交** — 文档锚 `5d5e552`，实际 HEAD `7f6a31a`。这 5 个提交（含新增第 19 页、tabBar 图标、demo 图片桥）**无任何文档回填**，尽管文档自称每次批次交付后必须更新本文。（✅ 晚间复核：看板 v3.1 已回填至 `0f96906`/16 提交。）
4. **未登记的缺口** — `ticket/detail` 二维码未渲染，TD 表里没有这一条。**已知问题清单本身不完整。**（✅ 晚间复核：二维码已补齐，`3edcda4`/`efdfb93`。）
5. **结构性降级未扣分** — 支付跳过 `wx.requestPayment`，核心交易闭环最后一跳从未真正跑通。

---

### 🟠 D4｜管理端 42 项改动未入库，其中含 CI 门禁脚本

> ✅ **2026-10-12 后续更新（`d33f935`）**：42 项已**全部入库**（含 `scripts/verify-tag-color.mjs`），
> 依赖倒挂解除；`d3053bb` 回填 admin-web README 并记下「门禁全绿后才提交」≠「验证过再入库」的教训。
> 下文保留原始实测记录供追溯。

**实测**（`manzhan-admin-web`）：
```
git status --short | wc -l          → 42   (38 改 + 4 未跟踪)
git rev-list --count origin/main..HEAD → 0  (main 是绿的)
```
未跟踪的 4 个文件：
```
?? scripts/verify-tag-color.mjs    ← 危险
?? src/assets/style/tokens.less
?? src/utils/chart-theme.ts
?? src/utils/status-map.ts
```
`package.json:19` → `"check:tag-color": "node scripts/verify-tag-color.mjs"`，且被 `gate:local` 与 `verify` 引用。

> **一次 `git checkout` 或误操作即让 CI 崩**（脚本丢失 → node 报module not found → 三道闸门全红）。远端 main 目前是绿的，掩盖了这个依赖倒挂。

---

### 🟠 D5｜文档路径口径错，且「订正」订反了方向

**事实链**（git 历史 + 实测）：工作区实际在 **`F:/ticket`**（Git Bash 下 `/f/ticket`）。
`MINIAPP-PROGRESS-STATUS.md` v2.x 通篇写 `D:/Project/ticket`；2026-10-12 的 v3.0 做了一次「63 处订正」——但**把正确的 `F:/ticket` 改成了错误的 `D:/Project/ticket`**，方向完全搞反。文档自述教训「订正本身也会过期」，结果它自己又制造了一次新的错。这是一份**主动加了免责声明却仍然错的**文档。

**处置（2026-10-12 晚间）**：v3.1 已全文订正回 `F:/ticket`，覆盖看板 / 本报告 / 两份路线图 / EXTERNAL / 索引 / 测试指南共 **13 个在役文件**；`archive/` 内历史快照不改（归档即当时原样）。

---

### 🟡 D6｜契约缺口清单（文档有、代码无）

**api-admin — 3 条 P0 硬缺口，全部同源于支付未接入**：

| 编号 | 方法 | 路径 | 源码核实 |
|---|---|---|---|
| `API-REF-05` | POST | `/refund/{id}/retry` | `RefundController:31` 注释自认「REF-05 retry 待 wxpay 集成」 |
| `API-RPT-03` | GET | `/report/reconcile` | `ReportController` 6 个映射中确无（⚠️ **不要与 `/order/reconcile`（API-ORD-05）混为一谈**） |
| `API-RPT-04` | POST | `/report/reconcile/trigger` | 同上 |

**api-c — 16 条 P1/P2 缺口，无 P0**：`API-C-102/103/104/105/106/107/108/109/110/111/112/116`（P1 12 条）、`API-C-117/118/119/120`（P2 4 条）。§6 的 20 条仅落地 4 条。
> ✅ **2026-10-12 后续更新（`63d48f8`）**：16 条已全部提交（48 → 64 端点），**但编译/启动/回归均未验证**，
> 按「验过才算完成」不得计入可用完成度。详见 `MINIAPP-LAUNCH-ROADMAP.md` 批次 0/1。

**管理端未接入的 19 条**（扣除 5 条有合理替代的，如 `ORD-04`走通用导出、`SIG-08/09`材料内联）→ **真实功能缺口 14 条**，含 P0 级 2 条（`REF-05` 退款重试页面无入口、`RPT-04` 手动对账无 UI）。
**注意区分**：前端**零个** UI 壳子页面 —— 这些是**入口连UI 都没有**，属需求未开工，不是做了假页面。

---

### 🟡 D7｜其他口径与治理问题

| # | 项 | 文档 | 实测 |
|---|---|---|---|
| 1 | 小程序页面数 | 18| **19**（`pages/realname/add`，PRD §7 未列，属合理范围扩张） |
| 2 | 小程序提交数 | 5 | **9** |
| 3 | 小程序文件数 / 行数 | 153 / 23343 | **170 / 24923** |
| 4 | `DATA-MODEL.md` 表数 | 33 | **40**（`schema.sql` 与 `V1__baseline.sql` 均 40，表名集合完全一致） |
| 5 | `V2~V13` 迁移版本 | — | **12 个版本号空洞**（`d896253` 把 V1–V14 压成单基线）；`reinit-db.ps1` 注释自述「Flyway V1 failed halfway」→ **基线曾半途失败** |
| 6 | `reinit-db.ps1` | — | **未入库**（手工救火脚本应版本控制） |
| 7 | 管理端 `POST /user/menu` | 契约无 | ✅ **已闭环（2026-10-12 下午，B3 批次）**：实测为运行时死代码——`getMenuList` 三处调用全部被开关关闭（`menuFromServer:false`/`globalSettings:false`），运行时永不执行。处置：**整体移除 Arco Pro「服务端菜单」死链**（user.ts / app store / user store / permission 守卫 / use-menu-tree / global-setting / settings.json / locales 共 11 文件），vue-tsc + eslint 全绿。无需补后端端点 |
| 8 | `API-SYS-22` | `DELETE /dicts/{id}/items` | ✅ **已订正（`942bfe5`）**：代码实为 `DELETE /dicts/items/{id}`，§4 与 §5 均已按代码统一 |
| 9 | api-c `SecurityConfig` | — | ✅ **已提交（`60b3b4f`）且 2026-10-12 复核跨端图片白名单逐条一致**（DEMO 5 条 + public/file 1 条） |
| 10 | 管理端构建脚本 | — | `build` **不含**类型检查，`build:typecheck` 需显式调用（CI 已单独跑，不漏，但易误用） |

---

## 3. 假绿风险：为什么"看起来完成"却有这么多缺口

三种统计口径都会高估，必须显式区分：

| 口径 | 数字 | 为什么骗人 |
|---|---|---|
| 任务勾选率 | 98% | 勾的是"代码写完"，不是"功能可用" |
| 接口覆盖率 | admin 98.6% | 缺的 3 条恰好是**资金与对账**的核心，不是边角 |
| 文件/方法计数 | 高 | `StockService.reconcile()` 等**方法体已写、无调用方**的"半落地"代码被全额计入 |

> **结论**：不宜按接口数或文件数线性折算完成度。项目的真实状态是**"结构完整、纪律到位，但最后一段路没走"**。

---

## 4. 完善方向（按 ROI 排序）

### P0｜安全与资损（不做不能上线）

| # | 事项 | 依据 | 验收标准 |
|---|---|---|---|
| 1 | ~~**接入微信支付 SDK**，`WxPayProviderReal` 真实可用~~ ✅ **已完成（2026-10-14，见 §0.6①）** | pom 中 SDK 依赖 = 0；real档 4 方法全抛异常 | 沙箱完成一笔真实预支付 + 回调验签 + 查单 + 退款（**待商户号材料**） |
| 2 | ~~**改掉不安全默认值**：`manzhan.wx.provider` 从 `stub` 改为**启动期 fail-fast 校验**（未显式设置即拒绝启动）~~ ✅ **已完成（2026-10-12 下午，B1 批次）**：base yml 去 `${MANZHAN_WX_PROVIDER:stub}` 隐式默认；`WxPayProviderStartupGuard` 改为 BFPP 前置守门（闸 0 空白拒绝 / 闸 0.5 非法值拒绝 / 闸 1 生产类 profile+stub 拒绝）。实测三态：空白→拒绝并给修复指引、bogus→拒绝、local 显式 stub→放行+醒目告警 | `WxPayProviderStub.verifyNotify` 恒 true | 不设 provider 启动 → **启动失败**而非静默落到 stub |
| 3 | ~~提交管理端 42 项改动（**优先 `scripts/verify-tag-color.mjs`**）~~ ✅ **已完成 `d33f935`** | `package.json:19` 已引用该脚本 | 干净工作区 + CI 全绿 |
| 4 | ~~提交 api-c `SecurityConfig` 改动并对齐管理端图片白名单~~ ✅ **已完成 `60b3b4f`**（2026-10-12 复核：两端 `DEMO_IMAGE_WHITELIST` 5 条 + `PUBLIC_FILE_WHITELIST` 逐条一致） | 未提交 + 跨端一致性要求 | 两端白名单逐条 diff 一致 |

### P1｜让状态机活起来（定时任务）

> ✅ **2026-10-12 后续更新（`e4210f5`）**：4 个高危任务**已全部落地并真机验证**（refund-retry 为调度壳，
> 业务体待支付接入）。剩余 10 个：api-c 5（order-pay-query / event-finish / signup-notify /
> transfer-expire / order-completed-batch）+ admin 5（refund-query / pay-reconcile /
> report-precompute / admin-log-archive / signup-item-close，其中 3 个非支付任务可立即排期）。

| 任务 | 归属 | 为什么最急 | 状态 |
|---|---|---|---|
| `order-timeout-close` | api-c | 超时订单不关 → 库存被占死 | ✅ `e4210f5` |
| `ticket-expire` | api-c | 过期票可核销 = **直接资损** | ✅ `e4210f5` |
| `refund-retry` | admin | 退款卡死，用户投诉 | 🟡 调度壳（业务体待支付） |
| `stock-reconcile` | api-c | **方法体已存在**，只需加 `@Scheduled` + 锁，性价比最高 | ✅ `e4210f5` |

落地时一并解决：`manzhan.job.enabled` 默认值、所有任务加 `biz:lock:job:{任务名}` 分布式锁、补执行日志与失败告警。
（✅ 已一并解决：`JobLockGuard` / `JobStats` 已落地，锁 key 统一 `biz:lock:job:{任务名}`。）

### P2｜回归债清零（把 62% 推到 90%）

小程序**真实可用完成度**卡在 62%，唯一原因是"从没验过"。顺序不能反：

1. **跑完 §8.3 四轮逐域真实后端回归**，留存证据（截图/日志/用例结果）
2. ~~**票券详情接入二维码图形渲染**~~ ✅ **已完成（`3edcda4`，自研零依赖 QR 生成器 + canvas 2d）**
3. **回归通过后回收 61 处 mock 分支 + 1493 行 fixtures**
4. 顺带补 `behaviors/need-login.js:12` 的过期注释（写"T06 落地后接通回跳重放"，但 T06 已落地仍未接通）

> ⚠️ 前两步不做，第3 步回收 mock 等于**把未验证的代码切到生产路径**，风险剧增。

### P3｜测试骨架（防回归）

`domain`（246 文件）与 `api-admin`（94 文件）**连 `src/test` 目录都没有**。

建议按资金风险排序建首批用例：
1. 支付回调验签（伪造回调必须被拒）
2. 退款状态机（初审/复核/重试/终止 的合法迁移）
3. 库存扣减与 `stock-reconcile` 幂等
4. 订单超时关单与库存回滚的并发场景

### P4｜契约与文档治理（防止再次高估）

| 事项 | 说明 |
|---|---|
| 拆分两套完成度口径 | 「代码完成度」与「可用完成度」分开报，禁止用前者冒充后者 |
| **建立"验过才算完成"的门禁** | 任务勾选前必须附真实环境验证证据，否则只能标 🟡部分 |
| 回填小程序看板 | ✅ **已完成（v3.1）**：三仓表刷新至 `0f96906`/`f3943ec`/`e5d0a76`（此前 `a3eeb18` 部分同步，HEAD 已走远） |
| **订正文档路径** | ❌ **未完成（且做错）**：v3.0 把 `F:/ticket` 误改为 `D:/Project/ticket`（63 处）；v3.1 已订正回 `F:/ticket` |
| 补登 5 条未登记 admin 接口 | `PUT /auth/profile`、`GET /common/download/...`、`GET /common/file/{*objectKey}`、`POST /pass/scan`（**整组缺失**）、`GET /system/admins/{id}` |
| 订正 `API-SYS-22` 路径形状 | 统一为 `/dicts/items/{id}` |
| 决策 `POST /user/menu` | ❌ **仍未决**：后端确认无此映射（`UserAdminController` 无 menu 端点），前端 `src/api/user.ts:33` 仍在调 |
| `DATA-MODEL.md` 表数 33 → 40 | ✅ **已完成**：§4 清单 40 张，与 `V1__baseline.sql` 表名集合零差异 |
| 把 `manzhan.job.enabled` 与 provider 默认值写进 README 部署须知 | 避免"默认值即事故" |

### P5｜工程基建（有余力再做）

- **迁移链加固**：V2–V13 空洞 + V1 曾半途失败 → 在干净库上复跑一次 V1 基线验证可重复性；纳入 `reinit-db.ps1`
- **执行可观测**：定时任务补执行日志、失败告警、耗时统计（当前0）
- **C 端接口风格统一**：`PassController`/`RefundController`/`SignupController` 三个类共用 `/api` 裸前缀，与其余 14 个带域前缀的风格不一致
- **`@PatchMapping` 0 条**：确认是否真的不需要部分更新语义

---

## 5. 值得肯定的部分（避免被上面的负面数字误导）

审计不是为了否定。这个项目的工程质量在多个维度**真实高于一般水平**：

- **架构纪律真的守住了**：C 端页面层 `wx.request(` **0 命中**，165 个事件绑定**零缺失**，网络访问 100% 收敛到 services → utils/request
- **文档治理有意识**：主动识别了"自指涉假命中"陷阱并在 §6.1 换用过滤口径；主动区分 stub/demo/real 三档并在注释里论证取舍 —— **这是知道自己在做什么的团队**
- **技术债逐条登记且零虚报**：TD-8/TD-9/TD-10 三项在代码中**逐条核实为现状**，mock 分支数与文档记录**完全一致**（61 处 `mock.resolve` 一一对应；说明文档是实测写的，不是估的）
- **管理端工程门禁完备**：lint + vue-tsc + build + husky + commitlint + CI 五道闸门，还记录了「曾因 eslint 漏 `--ext` 假绿」的踩坑并修复
- **Flyway baseline + 环境分档 + fail-fast 自检**设计水准明显高于一般项目（`CryptoProperties` 静态块自检、`DemoPayConfirm` 三重 profile 守门）
- **零 UI 壳子**：管理端 35/35 页面真实接后端，与 2026-10-01 审计记录的"大量壳子"已完全反转

---

## 6. 复现命令（Git Bash）

```bash
# 三仓 git 状态
for r in manzhan-ticket manzhan-miniapp manzhan-admin-web; do
  echo "== $r"; git -C "F:/ticket/$r" log --oneline -3
  git -C "F:/ticket/$r" status --short | wc -l
  git -C "F:/ticket/$r" rev-list --count origin/main..HEAD
done

# 端点计数（两种口径交叉验证）
grep -rhoE "@(Get|Post|Put|Delete|Patch)Mapping\b" F:/ticket/manzhan-ticket/manzhan-api-admin/src/main/java | wc -l   # 152
grep -rhoE "@(Get|Post|Put|Delete|Patch)Mapping\b" F:/ticket/manzhan-ticket/manzhan-api-c/src/main/java     | wc -l   # 64

# 定时任务实况（4 个有效方法 + 若干注释命中）
grep -rn "@Scheduled" --include=*.java F:/ticket/manzhan-ticket/

# 支付依赖（应 0 命中）
grep -rniE "wechatpay|wxpay|weixinpay" --include=pom.xml F:/ticket/manzhan-ticket/

# 小程序四件套 + 页面红线
cd F:/ticket/manzhan-miniapp
for e in js wxml wxss json; do echo "$e: $(find pages -name "*.$e" | wc -l)"; done   # 各 19
grep -rn "wx\.request(" pages/ components/ | wc -l                                      # 0

# 表数比对（schema.sql 已删除，以唯一基线为准）
grep -ci "CREATE TABLE" F:/ticket/manzhan-ticket/manzhan-common/src/main/resources/db/migration/V1__baseline.sql   # 40
```

---

## 7. 审计局限（如实声明）

1. **纯静态审计，未启动任何服务** —— Knife4j 可达性、Flyway 实际执行、Bean 装配冲突、支付沙箱均**未做运行时验证**
2. 契约比对基于 `(HTTP方法, 路径)` 集合，**无法判断方法体内部逻辑**是否符合契约（已单列 3 处 TODO）
3. 文档中的**合并单元格行**（`API-SYS-22`、`API-CMS-12`）需拆为多条比对，部分"缺口"是解析假阳性，已逐条标注
4. 小程序"真实可用 62%"是**在无运行时证据下的保守估计**，实际值可能略高（若有未记录的联调记录）；但**在无证据前不应上调**
5. 完成度百分比均为**区间估计**，非精确度量；依据已逐项列出，读者可自行重算

---

> **→ 现状结论以本报告实测为准。`MINIAPP-PROGRESS-STATUS.md` 的 98%、`IMPLEMENTATION-GAP-AUDIT.md` 的"接口零实现"均已过期，不得再作为现状引用。**
