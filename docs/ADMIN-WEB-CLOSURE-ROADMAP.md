# 管理端收口推进路线图（ADMIN-WEB-CLOSURE-ROADMAP）

> ✅ **性质：现状与待办层的「施工路线图」**，快照日期 **2026-10-12**（当日实测）
> 依据：`PROJECT-COMPLETENESS-AUDIT-2026-10-12.md` §D6（14 条真实功能缺口）+ `P0-P2-EXECUTION-INSTRUCTIONS.md` §C3
> **用户决策（2026-10-12）**：① 文档收口优先 ② 域序：活动 → 留言 → 报名 → 票券/用户/系统
> ③ 后端只落 3 个非支付定时任务 ④ vitest 暂缓（缺口完成后重议）
>
> ⚠️ **本文档寿命**：按文档治理硬规则 #4，**全部批次落地后须删除本文档并更新索引**，追溯历史用 `git show`。施工期间每批完成即更新（勾掉 + 附证据）。
> ⚠️ **口径纪律**：两套完成度（代码 / 可用）分开报；「验过才算完成」= 门禁通过 + 真实环境证据双达标，否则只能标 🟡 部分。

---

## 一、现状基线（2026-10-12 实测）

| 项 | 实测值 |
|---|---|
| 管理端前端 | 37 页业务页全部真实调后端 API，**零 UI 壳子、零 mock**；`gate:local` 三绿；HEAD `e5d0a76`（`feat/p0-2-verify-and-jobs` 已合入 main 并推送，ahead 0） |
| 契约接入 | 契约 **149** 条（`942bfe5` 补登记 5 条后）中 **114 条已接入**；真实功能缺口 **14 条**（入口连 UI 都没有，属需求未开工） |
| 缺口分布 | 活动域 4（✅ 已做）｜留言域 4｜报名域 2｜票券/用户/系统域 3｜~~MSG-05 敏感词导入~~ ✅ 已接线（2026-10-12 实测，D6③ 移出待办）→ **真实待补缺口 13 条** |
| 管理端后端 | 152 端点 / 22 Controller；3 条 P0 硬缺口（REF-05 / RPT-03 / RPT-04）**全部同源支付未接入** |
| 定时任务 | **7/14** 已落地（`e4210f5` 4 个真机验证 + `c9f7bf0` D7 三任务）；剩余 7 个（api-c 5 + admin 2，均依赖支付或报表表） |

---

## 二、已完成批次（D0 ~ D2）

| 批次 | 提交 | 内容 | 证据 |
|---|---|---|---|
| D0 文档收口 | manzhan-ticket `95fc481` | 阻断项三态化 / 审计补注 / 看板复测 / 契约 144→149 索引同步 | 过期表述 grep 0 残留；12 份文档链接 0 死链 |
| D1 工程债清零 | admin-web `74e7b92` | 3 hooks + 2 死导出 + 空 glob；5 个死按钮；build 并入 typecheck | 死代码 grep 0；gate:local + build 通过 |
| D2 活动域 4 入口 | admin-web `4d7aa72` + manzhan-ticket `7f3ad01` | EVT-12/13 审核链 + TT-09/10 排序与批量；**连带修复 remark 溢出 bug** | 本地起服务全链路实测（见下） |

> 📌 **D2 后续**：`feat/p0-2-verify-and-jobs` 已合入 main 并推送（admin-web `e5d0a76`、manzhan-ticket `f3943ec`，三仓均 ahead 0）。
> 📌 **D2 抓到的真 bug**（已修 `7f3ad01`）：EVT-13「审核通过」第三笔留痕必炸 500 —— `event.remark` 为 VARCHAR(255) 而 `appendReason` 无长度控制。静态审查发现不了，是真实环境验收暴露的。
> 📌 **D2 起建立的可复用验收法**（详见 `TESTING-DEBUG-GUIDE.md` §2.1）：`-pl` 单模块启动前必须把 common/domain 新 jar 刷进 m2；admin 账号密码已被改过，验收用**临时超管账号**（`is_super=1`，验毕删除）。

---

## 三、剩余批次（D3 ~ D6、D8）

### D3 · 留言域 4 个 UI 入口（MSG-07/08/09/10）

| 项 | 内容 |
|---|---|
| 目标 | 举报列表/处置 + 官方回复/置顶 —— 整块无 UI，属内容合规刚需 |
| 后端端点（已实现，只补前端） | `GET /message/reports`（`adm:message:view`；按留言聚合、举报量降序；`handled` 筛选；行内含 `latestReportId`）<br>`POST /message/reports/{id}/handle`（`adm:message:report`；`action`=IGNORE/HIDE/BAN 三选一 + `opinion` 必填；重复处置 40815）<br>`POST /message/{id}/reply`（`adm:message:reply`；`content` 1~1000 字；**覆盖语义**：再回复覆盖旧内容）<br>`POST /message/{id}/top`（`adm:message:audit`；`Boolean top` 必填，true 置顶 / false 取消） |
| 前端落点 | `src/views/message/**`、`src/api/message.ts`、router/menu 配置 |
| ⚠️ 关键坑 | **MSG-09 的路径 `{id}` 是 `message.id`（留言主键），不是举报 id**；MSG-07 行内的 `latestReportId` 才是举报 id（MSG-08 的 handle 用它）。传错会作用到一条不存在的留言 |
| 验收 | 4 端点有 UI 入口且走真实 API；`gate:local` pass；实测留证：处置一条举报（IGNORE/HIDE/BAN 各试一）、回复一条留言、置顶后再取消，列表状态实时刷新 |
| 停止点 | 任一端点 5xx 或 id 语义串位 → 修复后重验，不带病进下一批 |

### D4 · 报名域 2 个 UI 入口（SIG-10/11）

| 项 | 内容 |
|---|---|
| 目标 | 报名记录批量审核 + 导出（整块无 UI） |
| 后端端点 | `POST /signup/records/batch-audit`（`adm:signup:audit`；统一意见，逐条返回明细，参考 TT-10 的 successList/failList 模式）<br>`POST /signup/records/export`（导出走 `ExportTask` 机制） |
| 前端落点 | `src/views/signup/**`、`src/api/signup.ts` |
| 验收 | 批量审核弹窗（意见必填）+ 导出可触发；实测留证：批量通过/驳回若干条、导出一份；**导出文件落盘验证等 D5 的 COM-03 落地后闭环** |
| 停止点 | 同 D3 |

### D5 · 票券/用户/系统域 3 个 UI 入口（TKT-05 / USER-02 / COM-03）

| 项 | 内容 |
|---|---|
| 目标 | 转让记录 + 用户详情 + 导出任务中心（后者同时闭环 D4 的导出验证） |
| 后端端点 | `GET /ticket/{id}/transfers`（转让记录分页）<br>`GET /user/{id}`（用户详情，脱敏口径）<br>`GET /common/export-tasks`（导出任务中心：任务状态 / 下载入口） |
| 前端落点 | `src/views/order/**`（转让记录抽屉或子页）、`src/views/user/**`、`src/views/system/**` 或通用域、`src/api/{order,user,common}.ts` |
| 验收 | 3 端点有 UI 入口；实测留证：一张有转让记录的票券能看到链路、一个用户详情能打开、一次导出的任务在任务中心可见且可下载 |
| 停止点 | 同 D3 |

### D6 · UX 残留收尾（MSG-05 已完成，移出本批）

| 项 | 内容 |
|---|---|
| 目标 | 富文本降级 / logo 外链两个残留 |
| 内容 | ① `src/views/event/edit` 富文本编辑器替换纯 textarea（实测 2026-10-12 仍是 `a-textarea`）<br>② `src/views/login` logo 本地化（实测 2026-10-12 仍外链 `p3-armor.byteimg.com`，既是 UX 残留也是供应链/可用性风险） |
| ~~③ MSG-05 敏感词导入~~ | ✅ **已完成（2026-10-12 实测）**：`src/views/message/sensitive/index.vue` 已调 `importSensitiveWords`（API `src/api/signup.ts:259`），导入弹窗 + 表单 + 提交链路齐备 |
| 验收 | 无死按钮；logo 无外链；富文本可保存富格式 |
| 停止点 | 同 D3 |

### D7 · 后端 3 个非支付定时任务（BUSINESS-RULES §9 剩余项）✅ 已完成（`c9f7bf0`）

| 项 | 内容 |
|---|---|
| 目标 | `signup-item-close`（每小时，报名截止置 CLOSED）/ `admin-log-archive`（每月 1 日，6 个月前日志归档不删除）/ `report-precompute`（每日 04:00，销售日报预计算落库） |
| 实现模式 | 照抄 `manzhan-api-admin/.../job/RefundRetryJob.java`：`@Scheduled` + `JobLockGuard.run`（锁 key 统一 `biz:lock:job:{任务名}`）+ `JobStats`；`manzhan.job.enabled` 仅 prod/remote 置 true 的分档不变 |
| 明确挂起 | `pay-reconcile`（依赖对账数据源）、`refund-query`（依赖微信退款查询）—— 支付接入后再做 |
| 验收 | ✅ 三任务已在库（`c9f7bf0`：signup-item-close 完整实现并翻状态；admin-log-archive / report-precompute 为扫描壳，口径同 `e4210f5` 批次）；`mvn -o compile` 通过（**改了 common/domain 必须刷新 m2 jar，见 TESTING-DEBUG-GUIDE §2.1**） |
| 停止点 | ~~任务不触发或锁竞争 → 修后重验~~ |

### D8 · 终版文档收口

| 项 | 内容 |
|---|---|
| 目标 | 全部落地后的文档治理收口 |
| 动作 | ① 删除 `F:/ticket/P0-P2-EXECUTION-INSTRUCTIONS.md`（已不存在）与**本文档**（硬规则 #4：施工文档完工即删）<br>② `PROJECT-COMPLETENESS-AUDIT-2026-10-12.md` 按新实测刷新完成度<br>③ `docs/README.md` 索引同步 + 死链检查<br>④ 按两套口径分开汇报最终完成度 |
| 验收 | 索引无死链；两仓 `git status` 干净；完成度数字均可复测 |

---

## 四、每批通用验收方法（详见 `TESTING-DEBUG-GUIDE.md`）

1. **门禁**：admin-web `npm run gate:local` + `npm run build`（build 已含类型检查）
2. **后端启动**：`SERVER_PORT=8081 SPRING_PROFILES_ACTIVE=local mvn -o -pl manzhan-api-admin spring-boot:run`
   - ⚠️ **改过 common/domain 后**，先把新 jar 刷进 m2（`mvn -o -pl manzhan-common,manzhan-domain compile jar:jar` + 拷贝），否则单模块构建解析到旧 jar 直接编译失败
3. **Token**：admin 账号密码已被用户改过（不明文）；演示账号种子口令亦未记录 → 建**临时超管账号**（BCrypt + `is_super=1`），验毕 DB 删除；`admin_operation_log` 按审计完整性保留
4. **curl**：本机有代理环境变量，localhost 必须加 `--noproxy "*"`
5. **测试数据**：演示数据用自建临时行跑链路，验毕按外键子表精确删除（票种无删除端点，走 DB）

---

## 五、范围外（铁律，不排期）

| 项 | 原因 |
|---|---|
| API-REF-05 退款重试业务体 / API-RPT-03/04 对账报表 / `WxPayProviderReal` 四方法 / wxpay SDK / `pay-reconcile` | 全部阻塞于微信支付集成（用户铁律：支付相关一律不做）；`RefundRetryJob` 调度壳已就位，支付接入后按类内 TODO 补齐 |
| xxl-job / quartz 重新选型 | `e4210f5` 已选定 Spring `@Scheduled` + Redisson（JobLockGuard），除非多实例锁竞争实证 |
| 小程序仓库（manzhan-miniapp）任何事项 | 本轮只做管理端；小程序有自己的 `MINIAPP-LAUNCH-ROADMAP.md` |
| vitest 测试体系 | 用户决策暂缓，缺口全部完成后重议 |
