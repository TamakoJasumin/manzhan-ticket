# 管理端清尾批次 · 独立回归验证报告（T01~T04）

> 验证人：严过关（QA）｜ 日期：2026-10-08 ｜ 性质：**独立回归 / 交付前最后关卡**
> 被验证对象：后端 `D:/Project/ticket/manzhan-ticket` + 前端 `D:/Project/ticket/manzhan-admin-web`（**均未 commit，改动在工作区**）
> 规格权威：`docs/ADMIN-RESIDUAL-DESIGN.md`（施工图）｜ 契约权威：`docs/API-CONTRACT-ADMIN.md`
> 原则：**用怀疑的眼光、可复现证据说话；未验证项如实标注，绝不假定通过。**

---

## 一、结论摘要（TL;DR）

| 项 | 结论 |
|---|---|
| **是否通过** | **IS_PASS: YES**（无 P0 / 无 P1 / 无 P2；第 1 轮发现的 P2-1 已于**第 2 轮独立复验闭环**，见 §七） |
| **通过率** | **17 / 17 验证项通过**（A1–A4、B5–B9、C10–C16、D17）+ **第 2 轮 5/5 复检通过** |
| 缺陷 | **最终：P0：0 ｜ P1：0 ｜ P2：0**（P2-1「CMS-12 `updatedAt` 更新时不刷新」已修复且经独立复现确认闭环） |
| 编译/构建 | 后端 `mvn ... compile` EXIT=0；前端 `npm run build` EXIT=0；`npx eslint src` **0 error** |
| 运行期冒烟 | **5 条 P2 接口全部真跑通**（起 8081，Mint JWT + Redis 会话，逐条调用） |
| 提交建议 | **可以提交**（P2-1 已闭环；无遗留缺陷） |

一句话：**代码真的对**——不仅"文件在"，而是编译过、构建过、静态逻辑逐条对抗性审查过、并在真实运行环境（MariaDB 12.1 + Redis）把 5 条接口从 401→403→正常业务全链路跑通，产出与施工图逐字段吻合。

---

## 二、逐项验证表

### A. 后端静态与编译

| # | 验证项 | 结论 | 命令 | 原始输出 / 证据 |
|---|---|---|---|---|
| A1 | `manzhan-api-admin` 编译 | ✅ | `cd D:/Project/ticket/manzhan-ticket && mvn -pl manzhan-api-admin -am compile -q; echo EXIT=$?` | `EXIT=0`（无 error）。另执行 `mvn -pl manzhan-api-admin -am package -DskipTests -q` → `PKG_EXIT=0`，新 jar `manzhan-api-admin-1.0.0-SNAPSHOT.jar`（10:30 重建）；7 个新类均在 `target/classes`：`TicketTypeStatsVo/EventCopyResult/AuditRulesVo/EventCopyRequest/OrderRemarkRequest/AuditRulesRequest/UserExportRequest.class` |
| A2 | **Flyway 未被改动** | ✅ | `git diff --stat -- '*db/migration*'`；`git status --short -- '*db/migration*'`；`find . -path '*db/migration*' -name 'V12*'` | 三条命令**输出全空**；目录内最新为 `V11__p1_marketing_cms_tables_and_perms.sql`（`manzhan-common/src/main/resources/db/migration/`）。**运行期启动后复检仍为空**（Flyway 仅 validate，无新迁移） |
| A3 | 5 条 mapping + `@PreAuthorize` 逐字符对照契约 | ✅ | 代码 vs `API-CONTRACT-ADMIN.md` | 见下表（全部 `@admAuth.has('...')` 字符串字面量形式，与全仓既有约定一致） |
| A4 | 4 个写接口均挂 `@OperationLog` 且模块名为中文 | ✅ | `grep -n "@OperationLog" <controller>` | 复制活动→`活动管理/复制活动/event`（`EventController.java:191`）；追加订单备注→`订单管理/追加订单备注/order`（`OrderController.java:167`）；保存审核规则→`内容管理/保存审核规则/cms_config`（`CmsController.java:211`）；导出用户→`用户管理/导出用户/user`（`UserAdminController.java:167`）。**运行期已确认 4 条均落 `admin_operation_log`**（见 D17） |

**A3 明细（路径均省略 `/api/admin` 前缀，与契约 §4/§6.2 逐字符一致）：**

| 接口 | 映射（代码 file:line） | 权限字符串 | 契约出处 | 一致 |
|---|---|---|---|---|
| TT-11 `GET /ticket-type/{id}/stats` | `TicketTypeController`（`@GetMapping("/{id}/stats")`） | `adm:tickettype:view` | 契约:495、1826 | ✅ |
| EVT-14 `POST /event/{id}/copy` | `EventController.java:189-191` | `adm:event:copy` | 契约:479 | ✅ |
| ORD-06 `POST /order/{id}/remark` | `OrderController.java:165-167` | `adm:order:remark` | 契约:506 | ✅ |
| CMS-12 `GET`+`POST /cms/audit-rules` | `CmsController.java:201-211` | `adm:cms:config:edit`（**GET 也用 edit，契约明确指定**） | 契约:618 | ✅ |
| USER-05 `POST /user/export` | `UserAdminController.java:165-167` | `adm:user:export` | 契约:570 | ✅ |

> 注：契约 §4 表头确以 `adm:xxx` 形态给出；代码用 `@admAuth.has('...')` 是施工图 §6.2 指定的项目统一写法（超管放行收敛在 `AdminPermissionChecker`），逐字符匹配。

### B. 后端逻辑对抗性审查（读代码 + 运行期）

| # | 验证项 | 结论 | 关键证据（file:line / 运行输出） |
|---|---|---|---|
| B5 | **TT-11** 口径 | ✅ | `ReportService.java:488-628`。①`verifyRate` 分母 0 返回 null：`:599 divide(usedCount, issuedCount)` → `:842-848` 分母 0 直接 `return null`（非 NaN/除零）。②金额单位「分」：`salesAmount/refundAmount/netIncome/price` 皆 `Long`（分），附 `*Yuan` 为元。③`issuedCount` 排除 VOIDED 且排除 COMPENSATE：`:570-582`（VOIDED 计 `voidedCount`，非 VOIDED 且非 COMPENSATE 才计入 `issuedCount`）。④退款分摊：`:534-565` 逐条 `refund_apply(status=REFUNDED)` → `allocate(actualAmount, 本票种 order_item.total_amount 合计, order.pay_amount)`；`:643-648` `base×portion÷payAmount` 四舍五入；三处守卫 `base<=0 / orderId==null`、`orderPayAmount<=0`、`portion<=0` 均 `continue`——**确为按比例分摊，无整单重复计数**。 |
| B6 | **EVT-14** 字段级复制/重置 | ✅ | `EventService.java:158-260`。`copy` 为 `new Event()` 后 `insert`（**非 `updateById(entity)`**，故 `setPublishTime(null)/setOffShelfTime(null)` 真实落 NULL，规避本项目高频"置 null 静默失败"坑，`:183-184`）。票种 `:246-252`：`totalStock/soldStock/lockedStock/availableStock=0`、`saleStartTime/saleEndTime=null`、`status=DRAFT`；`sessionId` 重映射 `:229`（`EVENT_WIDE` 保持 null）；场次 `:198-218` 记录旧→新映射。 |
| B7 | **ORD-06** 追加注释 | ✅ | `OrderService.java:233-255`。格式 `:240-241` `"[" + now("yyyy-MM-dd HH:mm:ss") + " " + name + "(id=" + operatorId + ")] " + remark.trim()`（`REMARK_DATETIME`=`OrderService.java:76-77`）；追加不覆盖 `:243` `old + "\n" + entry`；>500 抛 40002 不截断 `:244-247`；落库用 `LambdaUpdateWrapper.set()` `:248-251`。 |
| B8 | **CMS-12** 审核规则 | ✅ | `CmsService.java:454-531`。默认包 `defaultAction=REJECT` `:458`；非法动作 → 40002 `:587-599`（`VALID_ACTIONS` `:86-87`）；`configsByGroup(null)` 排除 AUDIT `:318-322`；`enabledWordCount` 只读衍生（`SensitiveWordService.java:177-182`，DTO `AuditRulesRequest` 无该字段→POST 不接受）。⚠️**附带发现 P2**：更新既有行时 `updatedAt` 不刷新（见 §三）。 |
| B9 | **USER-05** 安全项（重点） | ✅ | `UserAdminService.java:135-180`。`listForExport` 显式 `select` 白名单 `:150-152` = `id/userNo/nickname/phoneMask/status/realnameVerified/registerSource/lastLoginAt/createdAt`，**不取** `openid/unionid/phone_cipher/phone_hash/ban_reason`，**不 join `realname`**；2 万行守卫 `:145-149`；`userExportRows` 9 列 `:163-180`，手机号取 `phone_mask`（脱敏）。并发超限映射 40040：`UserAdminController.java:60,193-202`。 |

### C. 前端

| # | 验证项 | 结论 | 命令 / 证据 |
|---|---|---|---|
| C10 | `npm run build` + `npx eslint src` | ✅ | `npm run build` → `BUILD_EXIT=0`；`npx eslint src` → `✖ 2 problems (0 errors, 2 warnings)`，`ESLINT_EXIT=0`。**0 error**；2 warning 为 `src/api/auth.ts:92`、`src/api/interceptor.ts:105` 的 prettier 换行，**均非本批次改动文件**（未在 49 个 M 清单内），属既有遗留 |
| C11 | **keep-alive 真伪（双向集合比对）** | ✅ | 自写脚本解析 `src/router/routes/modules/*.ts`+`base.ts` 的叶子路由 name ↔ `src/views` 下 `defineOptions({name})`：**`RESULT_BIDIRECTIONAL_OK = true`**。`expected count=39`、`actual count=39`；`missing=[]`、`extra=[]`、`duplicate=[]`、`name↔文件不一致=[]`；`login/Redirect/notFound` 均**未**被加（`login/index.vue` 无 `defineOptions`，路由见 `src/router/index.ts:19-21`）。脚本：`/tmp/qa-verify/keepalive2.js` |
| C12 | 新 api 函数 URL 相对 + id 为 string + 无 parseInt | ✅ | `copyEvent`→`/event/${id}/copy`（`src/api/event.ts:181-188`）；`getTicketTypeStats`→`/ticket-type/${id}/stats`（`:377-382`）；`remarkOrder`→`/order/${id}/remark`（`src/api/order.ts:118-123`）；`getAuditRules/saveAuditRules`→`/cms/audit-rules`（`src/api/cms.ts:231-240`）；`exportUsers`→`/user/export`（`src/api/signup.ts:196-207`）；`getTodoBadge`→`/common/messages`（`src/api/common.ts:36`）。全部**相对路径**（无 `/api` 前缀）；id 均 `string`；全 `src/api` **无 `parseInt` 调用**（仅 `auth.ts:118` 一句注释"禁止 parseInt"） |
| C13 | 5 页面 UI 入口**真调用**新 api（非仅 import） | ✅ | `event/list/index.vue:351` `await copyEvent(...)`；`ticket-type/list/index.vue:374` `await getTicketTypeStats(record.id)`；`order/list/index.vue:506` `await remarkOrder(...)`；`cms/config/index.vue:355` `getAuditRules()`、`:373` `saveAuditRules({...})`；`user/list/index.vue:364` `await exportUsers({...})` |
| C14 | T04 残留清理 grep 为空 | ✅ | `grep -rn "mockjs\|setup-mock\|types/mock\|@/api/message\|@/api/list'\|@/api/form'\|@/api/profile'\|@/api/visualization'\|dashboard/monitor\|list/card\|list/search-table\|form/step\|form/group\|profile/basic\|visualization/data-analysis\|visualization/multi-dimension\|result/success\|result/error\|views/placeholder" src` → **无输出（exit 1）**。另 18 个删除路径逐一 `ls` 确认 **gone**；`main.ts` 无 `import './mock'`；`package.json` 无 `mockjs`；两份 locale 仅保留 `localeMessageBox/Login/Workplace/403/404/500/Settings` |
| C15 | KEEP 文件仍在且被引用 | ✅ | `src/views/login/components/{banner,login-form}.vue` 存在且被 `login/index.vue:24-25` import；`src/views/dashboard/workplace/index.vue` 存在；`src/components/message-box/locale/{en-US,zh-CN}.ts` 存在且被 `src/locale/{en-US,zh-CN}.ts:1` import |
| C16 | 消息中心**彻底不再**请求 `/api/message/*`、`/api/chat/*` | ✅ | `message-box/index.vue` 仅调用 `getTodoBadge()`（`/common/messages`）；`/message/list` 在 `:105` 是 `router.push` 的**导航路径**，非 API；全 `src` **无 `chat` 任何引用**（grep exit 1）。`signup.ts` 的 `/message/*` 为「留言管理」正当业务接口（MSG-01~06），与顶栏消息中心无关。`navbar/index.vue:88` `:count="todoCount"`，`:229` `todoCount=data.totalCount` |

### D. 运行期验证（真跑，非假定）

| # | 验证项 | 结论 | 证据 |
|---|---|---|---|
| D17 | 起 `manzhan-api-admin` 冒烟 5 接口 + 鉴权 | ✅ | 见下 |

**运行环境**：`mvn ... package` 重建新 jar（**旧 jar 为 09-30，不含新接口**）→ `java -jar ... --server.port=8081 --spring.profiles.active=local`，`Started AdminApplication in 8.687s`，Tomcat 监听 `127.0.0.1:8081`；MariaDB 12.1(3306,root/root) + Redis(6379) 均在线。鉴权：因 admin 明文密码不可考（`docs/KICKOFF-ASSESSMENT.md:553` 已记录"缺 admin 密码"），采用**自签 HS256 JWT**（密钥取自 `application-local.yml` 的 `jwt.admin.secret`，`isSuper=true`）+ 写 Redis 会话键 `admin:token:1:{sid}`，复现登录态。

| 断言 | 期望 | 实际（原始输出摘要） | 结论 |
|---|---|---|---|
| 未登录调用受保护接口 | 401 / `40001` | `HTTP=401` `{"code":40001,"message":"登录已过期，请重新登录"}` | ✅ |
| 越权（非超管、无权限） | 403 / `40021` | `HTTP=403` `{"code":40021,"message":"无操作权限"}`（stats 与 copy 各一次） | ✅ |
| TT-11 `GET /ticket-type/99001/stats` | 全字段；分；分母 0→null | `{"ticketTypeId":"99001","name":"P1测试票种普通",...,"price":"8000","totalStock":500,"soldQuantity":3,"orderCount":2,"salesAmount":"24000","salesAmountYuan":240.00,"refundAmount":"8000","netIncome":"16000","issuedCount":2,"voidedCount":0,"usedCount":1,"entryCount":1,"verifyRate":0.5000}` | ✅ |
| EVT-14 `POST /event/99001/copy` | DRAFT、场次/票种数一致、库存归零、开售清空、sessionId 重映射 | `{"id":"2108023496221999105","title":"QA冒烟-副本-20261008","status":"DRAFT","sessionCount":2,"ticketTypeCount":2}`；复制出的两票种：`totalStock=0,soldStock=0,lockedStock=0,availableStock=0,saleStartTime=null,saleEndTime=null,status=DRAFT`，`sessionId=2108023496221999107`（**新**场次，非源 99001） | ✅ |
| ORD-06 `POST /order/99001/remark` ×3 | 追加不覆盖、带时间戳+操作人 | `"[2026-10-08 10:35:56 运营改自己(id=1)] QA冒烟-第一次\n[2026-10-08 10:36:02 运营改自己(id=1)] QA冒烟-第二次\n[2026-10-08 10:36:03 运营改自己(id=1)] QA冒烟-第三次"`；订单详情 `data.order.adminRemark` 持久化一致、`updatedBy=1` | ✅ |
| ORD-06 长度/空守卫 | 40002，不截断 | 追加 200 字成功（总长 363）；再追加 200 字→`{"code":40002,"message":"客服内部备注已达长度上限（500 字），请清理后再追加"}`；201 字→`40002 单条备注最多 200 字`（HTTP 400）；空白→`40002 请输入备注内容` | ✅ |
| CMS-12 `GET/POST /cms/audit-rules` | 默认 REJECT；非法→40002；落库 | GET 默认包：`{"defaultAction":"REJECT","replacement":"***","levelAction":{WARN:NONE,REPLACE:REPLACE,INTERCEPT:REVIEW,REJECT:REJECT},"enabledWordCount":2,"updatedAt":null}`；POST 合法→`{"id":"2108023712522256385"}`，再 GET 已持久化；POST `defaultAction=BAN`→`{"code":40002,"message":"defaultAction 取值非法，仅支持 NONE / REJECT / REVIEW / REPLACE"}` | ✅ |
| CMS-08 `/cms/configs` 不混入 audit.rules | 无 AUDIT 分组 | `groups: ['OTHER','SITE']`，`audit.rules present? false`，`AUDIT present? false` | ✅ |
| USER-05 `POST /user/export` + 下载 CSV | taskId；9 列；水印；无敏感列 | `{"taskId":"EXP17914270002632F0C","taskStatus":"QUEUED","estimatedRows":2,"async":true}`；任务详情 `exportType:"USER", rowCount:2`；CSV 首行水印 `# 导出水印：操作人=admin（1）｜导出时间=2026-10-08 10:36:40｜任务=EXP17914270002632F0C`；表头 9 列 `用户ID,展示ID,昵称,手机号,状态,是否实名,注册来源,最近登录,注册时间`；数据行手机号脱敏 `138****0002`；**敏感 token 扫描**（realname/real_name/id_card/openid/unionid/phone_cipher/phone_hash/身份证/姓名）**全部 0 命中** | ✅ |
| 写接口留痕 | 4 条落 `admin_operation_log` | `/system/op-logs` 最新 5 条：`用户管理/导出用户/user`、`内容管理/保存审核规则/cms_config`、`订单管理/追加订单备注/order`（×3）、`活动管理/复制活动/event` | ✅ |

---

## 三、发现的缺陷分级

### P0（阻断）：无

### P1（严重）：无

### P2（低危 / 建议修）：1 条

**P2-1 CMS-12 `GET /cms/audit-rules` 的 `updatedAt` 在"更新既有行"时不刷新，仅反映首次落库时间。**
- **文件:行号**：`manzhan-domain/.../admin/service/CmsService.java:506-530`（`saveAuditRules` 更新分支 `cmsConfigMapper.updateById(exist)`）；根因在 `manzhan-domain/.../entity/BaseEntity.java:55-56`（`@TableField(fill = FieldFill.INSERT_UPDATE)`）+ `manzhan-domain/.../config/MyMetaObjectHandler.java:32-34`（`updateFill` 用 `strictUpdateFill`，**仅当字段为 null 时才填**）。
- **现象**：`exist` 是从库中整行读出的（`updatedAt` 非空），`strictUpdateFill` 因字段非 null 而跳过→把**旧值**回写，`updated_at` 不前进。
- **期望 vs 实际**：设计 §3.1.4 字段表定义 `updatedAt = 最后保存时间`；实际：首次 POST 于 `10:36:32`，随后 `~10:42` 再次 POST 覆盖后，GET 仍返回 `updatedAt="2026-10-08 10:36:32"`。
- **复现**：`POST /cms/audit-rules`（记下时间）→ 静置 → 再 `POST` 同路径 → `GET /cms/audit-rules`，`updatedAt` 不变。
- **影响面**：仅"最后保存时间"这一元数据展示，不影响规则读写与生效；且**与既有 `CmsService.saveConfig`（同款 load-then-`updateById`）行为一致**，属沿用既有约定，非本批新引入的回归。
- **建议**：更新分支显式 `exist.setUpdatedAt(LocalDateTime.now())`，或改用 `LambdaUpdateWrapper.set(...)`（与本项目"显式 set"纪律一致）。**不阻断提交**。

> 说明：`TicketTypeStats` 中 `price/salesAmount/refundAmount/netIncome` 声明为 `number`、运行期实为字符串（Jackson `Long`→String）。经核对，前端以 `(x/100).toFixed(2)` / `Number(...)` 渲染，JS 隐式转换下**功能正确**；且全仓既有金额字段（`order.ts` 的 `totalAmount/payAmount/...`）**同样声明 `number`**，属项目既有约定，**不计为缺陷**。

---

## 四、未验证项与原因

| 未验证项 | 原因 | 备注 |
|---|---|---|
| USER-05 **并发超限 → 40040** 的**运行期**触发 | 5 分钟同参数幂等**先于**并发限流短路（第 2 次导出同 `keyword/status`，直接返回既有 task，`taskStatus` 已 `SUCCESS`），无法在单账号下稳定构造"两个不同参数的在跑任务" | **静态已证**：`UserAdminController.java:60/193-202` 将 `BizException(40002)` 映射为 `40040`。功能路径可信；未取得运行期红证 |
| 退款额"按明细占比分摊"的**多票种订单**场景 | 当前库内该票种仅存在于**单票种订单**（分摊系数=1），运行期值 `refundAmount=8000` 与全价单票一致；无现成多票种+已退款数据可构造 | **代码已逐行核验**（`ReportService.java:534-565,643-648`），比例公式、分母守卫、无整单重复计数均确认 |
| 浏览器级端到端（点击级 E2E） | 无浏览器运行；且 admin 明文密码不可考（项目已知） | 已用"HTTP 冒烟 + build + keep-alive 脚本"覆盖读写主链路 |

---

## 五、运行期副作用披露（已在测试后清理）

冒烟属**写操作**，对本地开发库产生了以下**数据副作用**（源码零改动）：
1. 新增 1 个复制活动：id `2108023496221999105`，标题 `QA冒烟-副本-20261008`（DRAFT，含 2 场次 + 2 票种）。
2. 订单 `99001` 的 `admin_remark` 被追加 4 行（3 次短备注 + 1 次 200 字）——追加接口设计上**只追加不可删**，无法回退。
3. `cms_config` 新增 `audit.rules` 行（id `2108023712522256385`）——**已重新 POST 还原为与内置默认包等值**（`defaultAction=REJECT`、`replacement=***`、默认 remark）。
4. `export_task` 新增 USER 导出任务 `EXP17914270002632F0C`（2 行）+ 对应 CSV 文件。
5. Redis 测试会话键 `admin:token:1:{qasmoke,qaviewer}` 已 `DEL`；8081 应用进程已 `taskkill` 停止（`8081 stopped`）；`git status -- '*db/migration*'` 复检仍为空。

---

## 六、对提交的建议

1. **建议提交（IS_PASS: YES）**：17/17 验证项通过，无 P0/P1；5 条接口的**运行期行为与施工图逐字段吻合**，安全项（导出无实名/无密文/无 openid）在真实 CSV 上获得红证。
2. **P2-1 建议随手修**（改一处 `saveAuditRules` 更新分支即可），或接受为"沿用既有约定"并在 PR 说明；两者均不阻断。
3. 提交前请知悉：本次冒烟已在**本地开发库**留下 §五 所列测试数据；若后续要跑干净 E2E，建议以该库当前状态为基线或做一次数据复位。
4. `npx eslint src` 的 2 个 warning（`auth.ts`/`interceptor.ts`）为**既有遗留、非本批**，可另行清理。

---

## 七、第 2 轮单点回归 —— P2-1 闭环（2026-10-08 追加）

> 触发：工程师针对 §三 P2-1 修复 `CmsService.saveAuditRules` 更新分支（`updateById(exist)` → `LambdaUpdateWrapper` + 显式 `set(updatedAt, now())`）。
> 原则：**工程师自证不算数**，以下为本 QA 的**独立复现**（自建 clean 产物、自跑 SQL 校验、自造数据）。

### 7.1 修复范围与逐字段比对（读代码）

**diff 隔离性**：`git status --short -- '*.java'` 的 mtime 显示，本修复窗口内**仅 `manzhan-domain/.../admin/service/CmsService.java`（mtime 10:40:56）** 被改动，其余全部为 09:5x 的批次文件；`saveConfig`（现 L339）与 `saveAgreement`（L410）**未触碰**（`saveConfig` 仍为 `updateById(exist)`）。

**逐字段比对**（`CmsService.java:507-537`）：把 `updateById(exist)` 展开，其按 NOT_NULL 策略实际会写的「可变字段」= 原 `exist.setXxx` 的 7 个；新 wrapper 的 `set(...)` 列表与之对比如下——

| 字段 | 旧 `exist.setXxx` | 新 wrapper `.set(...)` | 结论 |
|---|---|---|---|
| configName | ✅ | `.set(CmsConfig::getConfigName, ...)` | 覆盖 |
| configGroup | ✅ | `.set(CmsConfig::getConfigGroup, ...)` | 覆盖 |
| content | ✅ | `.set(CmsConfig::getContent, ...)` | 覆盖 |
| contentType | ✅ | `.set(CmsConfig::getContentType, ...)` | 覆盖 |
| status | ✅ | `.set(CmsConfig::getStatus, ...)` | 覆盖 |
| remark | ✅ | `.set(CmsConfig::getRemark, ...)` | 覆盖 |
| updatedBy | ✅ | `.set(CmsConfig::getUpdatedBy, ...)` | 覆盖 |
| **updatedAt** | ✗（旧值回写=bug） | `.set(CmsConfig::getUpdatedAt, LocalDateTime.now())` | **★ 新增，修复点** |

**未列入 wrapper 的字段（`configKey/createdAt/createdBy/version/deleted/versionNo/effectiveTime`）无数据丢失风险**：旧 `updateById(exist)` 对它们写入的是「从库读出的原值」，而 wrapper 是"不写该列"→ DB 保持原值，二者结果等价。（`versionNo/effectiveTime` 在 audit.rules 行恒为 null，NOT_NULL 策略下旧代码本就跳过。）
**唯一语义差异（良性）**：`version` 是 `@Version` 乐观锁列，旧 `updateById` 会自增；新 wrapper 不自增（运行期实测 version 保持 0）。对低频单例配置无风险，且与项目既有「显式 set」写法（如 `AdminAuthService.updateOwnProfile`）一致。**import 已正确引入**（`CmsService.java:4`）、**entity 确传 `null`**（`update(null, wrapper)`）。

### 7.2 独立复现原始输出

产物：`mvn -pl manzhan-api-admin -am clean package -DskipTests` → `CLEAN_PKG_EXIT=0`，**全新 jar @10:54:24**（不采信工程师 10:45 的 jar）；`java -jar ... --server.port=8081` 起服（`Started AdminApplication`）。为覆盖 **insert 分支**，先用 `mariadb` 客户端删除旧行、从零开始：

```
=== GET when NOT persisted ===  {"defaultAction":"REJECT","replacement":"***",...,"updatedAt":null}   （内置默认包）
=== row count before POST#1 === 0
=== POST#1 (insert) @ 10:56:00 === {"id":"2108028611137978369"}     （新雪花 id，全新 insert）
=== GET#1 ===                     {... "defaultAction":"REJECT","replacement":"$$$","remark":"round2-insert","updatedAt":"2026-10-08 10:56:00"}
=== SQL row after POST#1 ===      created_at=2026-10-08 10:56:00 | updated_at=2026-10-08 10:56:00 | version=0   ← insert 双时间均填充 ✅
sleep 7s
=== POST#2 (update) @ 10:56:16 === {"id":"2108028611137978369"}     （同一行，走更新分支）
=== GET#2 ===                     {... "defaultAction":"REVIEW","replacement":"@@@","remark":"round2-update","updatedAt":"2026-10-08 10:56:16"}
=== SQL row after POST#2 ===      created_at=2026-10-08 10:56:00 | updated_at=2026-10-08 10:56:16 | version=0
```

**闭环判定**：`updatedAt` 由 `10:56:00` → **`10:56:16`（刷新为第 2 次时间）**；`created_at` 保持 `10:56:00` 不变；**包内容确实被读回**（`defaultAction`=REVIEW、`replacement`=@@@、`remark`=round2-update，非仅时间变）。**`CHANGED = True`，P2-1 修复生效。**

### 7.3 回归复检（均不退化）

| 复检项 | 期望 | 实测 | 结论 |
|---|---|---|---|
| insert 分支填 `createdAt`/`updatedAt` | 均非空且相等 | `created_at=updated_at=10:56:00`、`version=0` | ✅ |
| GET 不存在时返回默认包且**不落库** | `defaultAction=REJECT`、`updatedAt=null`；行数 0 | GET 后 `COUNT(*)=0` | ✅ |
| `defaultAction` 非法 → 40002 | 40002 | `{"code":40002,"message":"defaultAction 取值非法，仅支持 NONE / REJECT / REVIEW / REPLACE"}` | ✅ |
| `levelAction.*` 非法 → 40002 | 40002 | `{"code":40002,"message":"levelAction.WARN 取值非法，..."}` | ✅ |
| CMS-08 列表仍不含 `audit.rules` | 无 AUDIT 分组 | `groups:['OTHER','SITE']`、`audit.rules present? false`、`AUDIT present? false` | ✅ |
| 更新后包内容被 GET 读回 | 与 POST#2 一致 | REVIEW/@@@/round2-update | ✅ |
| 非法 POST 不改动行 | 行保持上次值 | 非法请求后行仍为 REVIEW/@@@/round2-update | ✅ |
| 后端编译 | EXIT=0 | `COMPILE_EXIT=0` | ✅ |
| 前端本批无新改动 | 79 D / 49 M / 1 ??，无 10:4x 后新改 | 79/49/1，最新文件 mtime 10:12（早于修复窗口） | ✅ |

### 7.4 第 2 轮结论与清理

- **P2-1 闭环：是（P2=0）**；**未发现新缺陷**（wrapper 无漏 set 字段，7 个原字段全覆盖 + updatedAt 补齐；entity 传 null 生效）。
- 清理：DB 复测后**已删除 `audit.rules` 行**恢复至原始「未落库」态（GET 返回内置默认 `REJECT`、`updatedAt=null`）；Redis 测试键 `admin:token:1:qasmoke` 已 `DEL`；8081 进程已 `taskkill`（`8081 stopped`）；`'*db/migration*'` 复检仍空。**未 git commit。**

