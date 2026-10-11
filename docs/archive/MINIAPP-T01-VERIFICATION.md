# T01「地基收口」交付质量 · 独立复验报告

> 复验人：严过关（QA） ｜ 复验方式：**只读取证**（未修改 `manzhan-miniapp/` 下任何文件）
> 被验对象：第 1 轮 `b44b3c4`（28 文件）＋ 第 2 轮 `b9c4b69`（5 文件修复）
> 验收基线：`docs/MINIAPP-IMPLEMENTATION-PLAN.md` §3.1（第 136~149 行）
> 运行环境：Node `C:/Users/e1154/.workbuddy/binaries/node/versions/22.22.2-6/node.exe`
> 本报告所有结论均来自**复验人实际执行的命令输出**，未采信工程师自测结果。
>
> ⚠️ **第 1~五 章为第 1 轮结论（提交 `b44b3c4`），保留原貌；最终结论以「六 · 第 2 轮回归」与「七 · 最终结论」为准。**
>
> 📦 **归档说明（2026-10-08 追加）**：本文为**针对特定 commit（`b44b3c4` / `b9c4b69`）的独立复验取证**，
> commit hash 与其中全部数字**永久有效，不会过期**，**任何情况下不得改写本文数据**。
> **现状请查 [`MINIAPP-PROGRESS-STATUS.md`](MINIAPP-PROGRESS-STATUS.md)（唯一活文档）**，不要引用本文数字作为现状。
> 📌 **一条补记**：本报告覆盖的 T01-06「正式 AppID 回填」条件项，已于 **2026-10-08 08:52** 实际回填
> （`wx2c887a8af0ef0996`），**⚠️ 尚未 commit** —— 详见 `MINIAPP-PROGRESS-STATUS.md` §4 阻塞项 B5。

---

## TL;DR

**最终结论（第 2 轮后）：PASS-with-issues —— 放行进入 T02**

| 严重度 | 数量 | 说明 |
|---|---|---|
| 🔴 阻塞 | **0** | 无编译阻塞、无路径解析失败、无跨批越界 |
| 🟠 重要 | **0**（T01 范围内） | 见 D-9：1 条跨批硬性要求归属 **T02-01**，非 T01 缺陷 |
| 🟡 轻微 | **7** | 5 项修复已生效，余 3 条第 1 轮遗留 + 4 条修复残留，均不阻塞 T02 |

- **第 1 轮**：157 条断言，155 PASS / 2 FAIL（2 项 FAIL 为口径观察项，转 🟡-3、🟡-4）。
- **第 2 轮**：154 条断言，151 PASS / 3 FAIL；另加 Bash 侧 `node --check`（14/14 OK）与 6 项 git 回归全绿。3 项 FAIL 均为**真实残留**，已转为 D-2R / D-4R / D-5R。
- **5 项修复复验结论**：D-1 ✅ 完全生效 ｜ D-2 ✅ 生效（1 条业务不可达残留）｜ D-4 ✅ 生效（1 条口径残留）｜ D-5 ✅ 生效（1 条注释计数不准）｜ D-8 ✅ 生效，折中方案认可。
- 详细逐项证据见 **第六章**。

- **自动化冒烟：157 项断言，155 PASS / 2 FAIL**。2 项 FAIL 均为**口径观察项**（`PASS_TABS`「已使用」无数据源；`api-error.js` 未按计划承载语义判定），非代码错误，已转为缺陷 🟡-3 / 🟡-4。
- 结构与编译：**全绿**。14 个 `.js` 全部 `node --check` 通过；6 个 `.json` 全部可 `JSON.parse`；12 个页面四件套齐备；WXSS 无 SCSS 嵌套（括号最大深度 = 1）；8 处 `require` 全部可解析。
- 行为：**全绿**。`fen2yuan` 在 24 组含异常输入的测试下**零抛错、零 NaN**；`dateTime` 在**模拟 iOS（拒绝 `YYYY-MM-DD HH:mm:ss`）**下仍正确；`env.js` 三种 `envVersion` 逐一实测符合计划验收口径。
- 纪律与回归：**全绿**。`pages` 下 `wx.request` 零命中；`ENV = ` 零命中；无 `pages/mine` 残留；无 `services/`/`components/`/`behaviors/` 越界；**未 push**（`origin/main` = `7034e45` = `b44b3c4` 的父提交）。

---

## 一、验收项核对表

### A. 结构与编译正确性

| # | 验收项 | 实测命令 | 实际输出（节选） | 结论 |
|---|---|---|---|---|
| A1 | `app.json` 页面四件套齐备 | `node -e "遍历 app.json.pages × {js,json,wxml,wxss} 并 fs.existsSync"` | `pages/index/index.*` / `pages/signup/index.*` / `pages/user/index.*` **12/12 OK**，0 MISS | ✅ PASS |
| A2 | `tabBar` 项数 / text / pagePath 合法性 | 同上脚本读 `app.json.tabBar.list` | `list.length=3`；`text=购票/报名/我的`；三个 `pagePath`（`pages/index/index`、`pages/signup/index`、`pages/user/index`）**均在 `pages` 数组内** | ✅ PASS |
| A3 | 全部 `.js` 语法校验 | `for f in $(find . -name "*.js"); do node --check $f; done` | 14/14 **OK**（app.js、config/env.js、constants/{codes,enums}.js、pages×3、utils×7） | ✅ PASS |
| A4 | 全部 `.json` 可解析 | `node -e "JSON.parse(readFileSync(f))"` | 6/6 **VALID**（app.json、3×page.json、project.config.json、sitemap.json） | ✅ PASS |
| A5 | WXSS 无 SCSS 嵌套 | `grep -rnE '(^\s*&)|(\{\s*&)|(\$[\w-]+\s*:)|(@import)|(@mixin)|(@include)|(@extend)|(^\s*//)' --include="*.wxss" .` | **exit=1（零命中）** | ✅ PASS |
| A5b | WXSS 括号嵌套深度 = 1 | 逐字符扫描 `{`/`}` 计数 | `app.wxss max_depth=1`、`pages/index max_depth=1`、`pages/signup max_depth=1`、`pages/user max_depth=1`（末尾深度均为 0） | ✅ PASS |
| A6 | 全部 `require` 路径可解析 | 自写脚本提取 8 处 `require()` 并按 Node 规则解析 | 8/8 **PASS**：`app.js→./config/env`、`app.js→./utils/config`、`pages/index→../../config/env`、`pages/index→../../utils/ui`、`pages/user→../../utils/request`、`utils/config.js→../config/env`、`utils/request.js→./config`、`utils/request.js→./api-error` | ✅ PASS |
| A7 | 无 `pages/mine` 残留 | `ls manzhan-miniapp/pages/mine`；`grep -rn "pages/mine\|/mine" manzhan-miniapp/` | `ls: No such file or directory`；grep **exit=1（零命中）** | ✅ PASS |
| A8 | 无手工 `ENV` 常量残留 | `grep -rn "ENV = " manzhan-miniapp/`（计划 §3.1 T01-03 验收③原文口径） | **exit=1（零命中）**；仅 `utils/config.js:25` 的转发字段 `ENV_VERSION` 与注释文字命中 | ✅ PASS |
| A9 | 入库完整性（T01-01） | `git ls-files manzhan-miniapp \| wc -l`；`git status --short \| grep manzhan-miniapp` | **28**（≥16 达标）；grep **exit=1**（无 `?? manzhan-miniapp/`） | ✅ PASS |

### B. 行为正确性（Node 冒烟实测，非源码审阅）

| # | 验收项 | 实测命令 | 实际输出 | 结论 |
|---|---|---|---|---|
| B1 | `fen2yuan` 计划指定用例 | `node verify.js`（自写 157 断言） | `fen2yuan(5600)="56.00"` ✅ / `fen2yuan(32800)="328.00"` ✅ / `(0)="0.00"` ✅ / `(1)="0.01"` ✅ / `(99)="0.99"` ✅ / `(100000)="1000.00"` ✅ | ✅ PASS |
| B2 | `fen2yuan` 异常输入不崩、不产 NaN | 遍历 `null/undefined/''/'abc'/{}/[]/true/false/NaN/-1/-5600/0.5/56.789/'5600'/' 5600 '/MAX_SAFE_INTEGER/1e21/±Infinity` 共 18 组 | **18/18 不抛错**；无一处输出含 `NaN`。`null→0.00`、`'abc'→0.00`、`9007199254740991→90071992547409.91`、`Infinity→"Infinity"`（见 🟡-2） | ✅ PASS（含 1 处轻微） |
| B3 | `yuan()` | 同上 | `yuan(5600)="¥56.00"`；`yuan(undefined)="¥0.00"`（无 NaN） | ✅ PASS |
| B4 | `dateTime` 系列 · iOS 兼容 | **模拟 iOS**：劫持全局 `Date`，令 `"含 - 且不含 /"` 的串返回 Invalid Date，再调用 `format.*` | 模拟下原生 `new Date("2026-11-15 09:00:00")=Invalid Date`，而 `format.dateTime("2026-11-15 09:00:00")="2026-11-15 09:00"` ✅；`dateTimeSec="2026-11-15 09:00:00"` ✅；`date="2026-11-15"` ✅；`time="09:00"` ✅；`dateTime("2026-11-15T09:00:00")="2026-11-15 09:00"` ✅ | ✅ PASS（兼容有效，未退化为空串） |
| B5 | 时间无时区偏移 | `format.dateTime("2026-11-15 09:00:00")`（本机 TZ=UTC+8） | `"2026-11-15 09:00"`（**未被 +8 挪动**）；带 Z 串 `"2026-11-15T09:00:00Z"→"2026-11-15 17:00"`（显式时区按 UTC 折算，符合预期） | ✅ PASS |
| B6 | 时间非法输入兜底 | `dateTime(null)` / `dateTime('not-a-date')` / `dateTime('not-a-date','-')` / `parseDate('zzz')` | `""` / `""` / `"-"` / `null` —— 均不抛错 | ✅ PASS |
| B7 | 脱敏函数 | `maskPhone` / `maskIdCard` / `maskName` | `13800008888→138****8888`；`110101199003071234→110***********1234`（与契约 §8.3/PRD §9 逐字符一致）；`张三→张*`；`欧阳娜娜→欧***`；`maskIdCard(null)=""` 不抛错 | ✅ PASS |
| B8 | `uuid()` 长度 / 唯一 / 形态 | `uuid()` ×2002 | `len=36` ✅；两次不等 ✅；正则 `^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$` **2000/2000 命中**（版本位 4、变体位 8~b 均正确） | ✅ PASS |
| B9 | `idemKey(scope)` | `idemKey('order')` ×2、`idemKey()` | `order_mux2hi7g_914d3fe02745c54f` / `order_mux2hi7g_79e22a2ffb996ebb`（带前缀、两次不等）；无参时 `idem_mux2hi7g_7442250c3cd4311b` | ✅ PASS |
| B10 | `emitter` 语义 | 12 组断言：on/off/once/payload 透传/抛错隔离/回调内自 off/off(event) 清空/unsubscribe/clear/未知事件/非法入参 | `on+emit=1` ✅；`off 后=1`（不再触达）✅；`once 触发 2 次仍=1` ✅；`payload={"a":1}` ✅；**监听抛错不影响其它监听（a1=1,a2=1）且 `console.error` 已留痕** ✅；`回调内 off 自己=1`（遍历不错乱）✅；`off(event)` 清空 ✅；`unsubscribe` 生效 ✅；`clear()` 生效 ✅ | ✅ PASS |
| B11 | `codes.messageOf(40110)` 中文兜底 | `messageOf(40110)` | `"需完成实名认证后才能继续操作"`（非空、含中文、非 undefined） | ✅ PASS |
| B12 | `codes` 全量码无空文案 | 遍历 88 个业务码常量 + 89 条 `CODE_MESSAGE` | **88/88 有非空中文兜底，0 缺失**；**89/89 值非空字符串**；`CODE_MESSAGE` 无孤立键；`messageOf(99999)="请求失败，请稍后重试"` | ✅ PASS |
| B13 | 服务端 message 优先 | `messageOf(40110,'服务端自定义文案')` / `messageOf(40110,'')` | `'服务端自定义文案'`（优先）✅；`''` 时回落兜底 ✅ | ✅ PASS |
| B14 | `codes` 与契约错误码总表覆盖率 | 从 `docs/API-CONTRACT-MINIAPP.md` 提取全部 5 位码做集合比对 | 契约含 **104** 个 5 位串；剔除误命中（`11200`/`32800` 为金额、`20000` 为面积、`30000` 为容量）与契约第 243 行**明确声明"不在 C 端契约范围"**的 `405xx`（核销）与 `40304`（库存调整）后：**C 端范围内 0 遗漏、0 冗余** | ✅ PASS |
| B15 | 兜底文案与契约原文一致性 | 逐条比对 88 条 | **74 条完全一致**；14 条有字面差异（8 条为刻意剥离服务端占位符 `{n}/{time}/{票种名}`，6 条为措辞改写）→ 见 🟡-5 | ✅ PASS（含 1 处轻微） |
| B16 | `enums` 关键枚举数量 | 读 `constants/enums.js` 断言 | 通行证七类 `COSER_FREE,OFFICIAL_PHOTOGRAPHER,STAFF,EXHIBITOR,PARTNER,GUEST,PRESS` ✅；通行证 Tab **四态** `全部/待使用/已使用/已失效` ✅；票券六态 ✅；票券 Tab 六态 ✅；订单 Tab 五态 ✅；报名 Tab 五态 ✅ | ✅ PASS（四态正确，非三态） |
| B17 | `enums` 内部一致性 | 全部 `*_MAP` 与源数组比对；label 非空；value 去重 | **全部一一对应**；**全部 label 非空**；**无重复 value** | ✅ PASS |
| B18 | `config/env.js` 三种 `envVersion` | 逐个 stub `global.wx.getAccountInfoSync` 后 `require('config/env.js')` | `develop→{envVersion:develop, apiBaseUrl:http://127.0.0.1:8080, isDevelop:true}`；`trial→{…apiBaseUrl:https://test-api.example-manzhan.cn, isTrial:true}`；`release→{…apiBaseUrl:https://api.example-manzhan.cn, isRelease:true}` | ✅ PASS |
| B19 | `env.js` 异常兜底 | stub：`wx` 不存在 / `getAccountInfoSync` 抛错 / 返回 `{}` / 返回未知 `envVersion` | **四种情况全部回落 `develop`**（`http://127.0.0.1:8080`） | ✅ PASS |
| B20 | `utils/config.js` 转发层 | stub `trial` 后 `require('utils/config.js')` | `ENV_VERSION='trial'` ✅；`API_BASE_URL === env.apiBaseUrl` ✅；`STORAGE_KEYS={accessToken,refreshToken}` ✅；导出键 `ENV_VERSION,API_BASE_URL,IS_DEVELOP,DEV_BASE_URL,TEST_BASE_URL,PROD_BASE_URL,STORAGE_KEYS,env`（**无 `ENV` 手工开关**） | ✅ PASS |
| B21 | `api-error.js` 行为 | 12 组断言 | `instanceof Error` ✅；`code/message/traceId/name` ✅；`toString()="ApiError(40303): 部分库存不足（traceId=trace-1）"` ✅；`isNetworkError(-1)=true` ✅；`networkError()` 默认文案含"网络" ✅；空 message 兜底 `"请求失败"` ✅ | ✅ PASS（结构层面；职责范围见 🟡-4） |

### C. 纪律与回归

| # | 验收项 | 实测命令 | 实际输出 | 结论 |
|---|---|---|---|---|
| C1 | 页面不得直连网络层 | `grep -rn "wx.request" manzhan-miniapp/pages` | **exit=1（零命中）**。全仓仅 2 处真实调用：`app.js:71`（App 方法 `pingHealth`）与 `utils/request.js:120`（网络层本体），均不在 `pages/` | ✅ PASS |
| C2 | `utils/request.js` 改动是否最小化、导出是否不变 | 见 §四·③（git 无基线，改用行号锚点交叉验证） | 改动前/后行号呈**严格 +2 / −14 双段位移**，与「顶部 +2 行、删除原 ~14 行内联 `ApiError` 换 1 行注释」完全吻合；导出 9 项含 `ApiError`，无删改 | ✅ PASS |
| C3 | 无跨批越界目录 | `ls -d manzhan-miniapp/{services,components,behaviors}` | 三个目录**均不存在**（`No such file or directory`） | ✅ PASS |
| C4 | 未改动 `docs/` 与后端 | `git show --name-status b44b3c4`；`git diff --cached --stat`；mtime 窗口比对 | 提交文件清单 **28/28 全部位于 `manzhan-miniapp/`**；`git status --short` 中 108 行其它模块改动**全部为 `M`/`??` 未暂存**状态；非 miniapp 文件最新 mtime 均早于 miniapp 文件写入窗口（`miniapp` 文件 mtime 上限 `03:11:28` < 提交时间 `03:13:13`） | ✅ PASS |
| C5 | 未执行 push | `git remote -v`；`git rev-parse origin/main`；`git rev-parse HEAD`；`git log --oneline origin..HEAD` | `origin/main = 7034e45f11f8…` = `b44b3c4` 的父提交；`HEAD = b44b3c4d2dc9…`；`git branch -vv` 显示 `[origin/main: ahead 1]`；`git log --oneline --all --not --remotes` 仅列出 `b44b3c4` 一条 | ✅ PASS（**确认未 push**） |
| C6 | dev-only 按钮（T01-05） | 读 `pages/index/index.wxml` + `index.js` | 按钮与调试面板整体包在 `wx:if="{{isDevelop}}"` 内；`isDevelop` 由 `env.isDevelop` 注入；`pingHealth()` 首行 `if (!this.data.isDevelop) return` 二次拦截；`App#pingHealth()` 另有 `if (!env.isDevelop) reject` 三重拦截 | ✅ PASS |
| C7 | AppID TODO（T01-06） | 读 `project.config.json` + README | `"appid": "touristappid"`（**仍为占位，符合预期**）；README「使用步骤 2」「遗留事项 1」已明确记为 ★ TODO 并标注阻塞面（T04 真机验证 + `wx.login`） | ✅ PASS（按计划「记 TODO」口径达标） |

---

## 二、缺陷清单

> 严重度定义：🔴 阻塞 = 编译失败 / 运行崩溃 / 阻断 T02；🟠 重要 = 行为错误或数据口径错误；🟡 轻微 = 不影响本批交付、但需在后续批次闭环。

| 编号 | 严重度 | 位置（文件:行） | 问题描述 | 影响 | 建议修复（明确到怎么改） |
|---|---|---|---|---|---|
| **D-1** | 🟡 | `constants/codes.js:351-353` `isSuccess()`；`:338-343` `messageOf()` | `Number(null)===0` / `Number('')===0` / `Number(false)===0` / `Number([])===0`。实测：`isSuccess(null)===true`、`isSuccess('')===true`、`isSuccess(false)===true`、`isSuccess([])===true`；`messageOf(null)==='success'`。**缺失/空业务码会被静默判为成功** | 后续 18 页若用 `isSuccess(res.code)` 判定，字段缺失时会把失败当成功，且**无任何报错**，属最难排查的一类静默缺陷。当前触发概率低（`ApiError.code` 恒有值），但一旦 T02 引入更多调用方即成隐患 | 二选一：① `isSuccess` 改为 `function isSuccess(code){ return code !== null && code !== undefined && code !== '' && Number(code) === CODE_SUCCESS }`；② 在 `messageOf` 开头加 `if (code === null \|\| code === undefined \|\| code === '') return FALLBACK_MESSAGE`。建议两条都加，另把 `isUnauthorized/isForbidden/isNeedRealname/isRateLimited/isPartialFailure/isDuplicateSubmit` 统一走一个内部 `toCode()`（空值返回 `NaN`） |
| **D-2** | 🟡 | `utils/format.js:75-79` `fen2yuan()` | 未守卫非有限数：`fen2yuan(Infinity)==='Infinity'`、`fen2yuan(-Infinity)==='-Infinity'`、`fen2yuan('1e999')==='Infinity'`；负数产出 `fen2yuan(-1)==='-0.01'`、`yuan(-5600)==='¥-56.00'` | 若某处把「元」当「分」二次传入或后端字段异常，会渲染出 `Infinity` / 负价。**实际不可由后端 JSON 触发**（JSON 无 `Infinity` 字面量，已实测验证），故不阻塞 | 在第 76 行后加一行：`if (!isFinite(value)) return '0.00'`；负数是否归零请产品裁决，若需保留负号则维持现状并在注释写明「负数由业务层保证不出现」 |
| **D-3** | 🟡 | `constants/enums.js:297-301` `PASS_STATUS` + `:310-315` `PASS_TABS` | 四态 Tab 结构**正确**（PRD `ME-009` / §7 `pages/pass/list` / PRD:300 明确四态），但 `PASS_TABS` 第 3 项 `{key:'USED', statuses:['USED']}` 中的 `USED` **不在 `PASS_STATUS`**（`UNUSED/EXPIRED/VOIDED`）里。实测：可命中状态数 = **0** | T09 通行证列表上线后，「已使用」Tab **恒为空**（用户看到有 Tab 无数据），且不会报错。契约 `pass.status` 仅三值、核验不改状态，判定口径未定 | 在 T09-01 与后端确认前，先在本数组加注释锁定候选口径（建议 `verifyCount > 0` 判「已使用」）；确认后二选一：① 给 `PASS_STATUS` 增 `USED` 值；② 把 `PASS_TABS[USED]` 改为 `{ key:'USED', label:'已使用', match: 'verifyCount>0' }` 并在列表页按 `match` 过滤。**T09 前必须闭环** |
| **D-4** | 🟡 | `utils/api-error.js:65-69`（导出） | 计划 §T01-04 与 `ARCHITECTURE-REVIEW.md:168/434` 把本文件职责写为「`ApiError` **+ 语义判定（`isExpired` / `isRealnameRequired` / `isRateLimited`）唯一定义处**」，实际仅导出 `ApiError, NETWORK_ERROR_CODE, networkError`；等价判定散落在 `constants/codes.js`（`isUnauthorized` / `isNeedRealname` / `isRateLimited`） | 「唯一定义处」口径分裂。T02-03 要订阅 `auth:expired` / `auth:need-realname` / `rate:limited` 三个全局事件，届时极可能出现**两边各写一份判定** | 二选一（推荐①）：① 在 `api-error.js` 增加三个薄转发：`isExpired = codes.isUnauthorized`、`isRealnameRequired = codes.isNeedRealname`、`isRateLimited = codes.isRateLimited`，保持 codes.js 为唯一真源；② 更正计划文档 §T01-04 与评审 §目录的职责描述。**T02-03 开工前必须定死** |
| **D-5** | 🟡 | `constants/codes.js:226-324` `CODE_MESSAGE` | 14 条兜底文案与契约 §3 原文有字面差异：8 条为刻意剥离 `{n}`/`{time}`/`{票种名}` 占位符（合理，前端填不了、服务端 message 优先）；6 条为措辞改写。其中 `40110` 由契约「购票需完成实名认证，请先完成实名登记」泛化为「需完成实名认证后才能继续操作」，**丢失动作指向** | 兜底仅在服务端未返回 message 时触发，影响面小；但 `40110` 是 PRD Q6 的实名门槛拦截点，文案应直接引导用户去做什么 | 建议 `40110` 改为「请先完成实名认证后再继续」；其余 5 条（`40402`「支付回调验签失败」→「支付异常，请稍后重试」、`40403`、`40811`、`40812`、`40712`）属合理的对外收窄，可保留，但请在行尾注释标注「契约原文为 X，此处对外收窄」以便后续对账 |
| **D-6** | 🟡 | `app.json:19-32` `tabBar.list` | 三项均**无 `iconPath` / `selectedIconPath`**，为纯文字 Tab | 微信允许（不影响编译），但 Tab 区视觉粗糙；与 PRD IMG 截图口径不符 | 随 UI 稿（U5）补齐 6 个图标文件并在 `app.json` 增 `iconPath`/`selectedIconPath`；README「遗留事项 4」已挂 U5，T03/T04 执行即可 |
| **D-7** | 🟡 | `utils/request.js:33`（注释） | 注释仍写「登录页在 T03 批次落地后改为 `'/pages/login/index'`」，而 PRD §7 为 `pages/auth/login`。审计 `R-3` 已指出该不一致，**非 T01 引入**，但工程师本批改过本文件却未顺手修正 | 后续按注释建目录会建错，导致 401 跳转报「页面不存在」 | 计划 T04-01 已列「`request.js` 中 `/pages/login/index` 字面量消失」。建议 T04-01 一并改为 `/pages/auth/login` 并把 `switchTab` 换 `reLaunch` |
| **D-8** | 🟡 | `app.js:37` `wx.getSystemInfoSync()` | 该 API 在基础库 2.20.1+ 已标记废弃，此处仅为取 `SDKVersion` 做启动日志 | 不影响运行（仍可用），但会在开发者工具告警面板产生废弃提示，长期会被移除 | 后续批次改为 `wx.getAppBaseInfo().SDKVersion`（并保留 `try/catch`，低版本基础库无此 API 时回落 `wx.getSystemInfoSync()`） |

---

## 三、工程师报告的 3 处偏离项 · 独立评估

### ① trial 环境落为 HTTPS 测试地址（而非开发机 `127.0.0.1`）

**判断：工程师口径正确，且严格符合计划书面验收标准。**

证据链：
1. 计划 §3.1 T01-03 验收标准 ②原文（第 144 行）：「『预览』生成的 trial 环境下 Console 显示 **HTTPS BaseURL 且不含 `127.0.0.1`**」。
2. 实测：`envVersion='trial'` → `apiBaseUrl = https://test-api.example-manzhan.cn`，`indexOf('127.0.0.1') === -1`，`isTrial=true`。**字面命中验收标准。**
3. 技术理由成立：trial（体验版）跑在真机，真机与开发机不在同一网络命名空间，`127.0.0.1` 指向手机自身，物理上不可达；且小程序对非 `develop` 环境强制 HTTPS + 合法域名白名单，HTTP 明文 + 回环地址会被宿主直接拒绝。

补充建议（不阻塞）：若确有「真机连开发机联调」诉求，正确解法不是复用 `127.0.0.1`，而是再加一档**局域网地址**（如 `http://192.168.x.x:8080`）并配合 `urlCheck:false` + 关闭域名校验，可作为可选通道，但**不应覆盖 trial 的默认取值**。

### ② `pingHealth()` 收口到 `app.js` 的 App 方法，而非新增文件

**判断：合理，且两个约束可同时满足——实测已同时满足。**

- 「不新增文件」：计划 §3.1 T01-05 的「新增文件」列明写为**「无」**，实际提交中 T01-05 未产生任何新文件 ✅（`git show --name-status b44b3c4` 可核）。
- 「`pages` 下 `wx.request` 零命中」：`grep -rn "wx.request" manzhan-miniapp/pages` → **exit=1 零命中** ✅。
- 边界澄清：`wx.request` 确实出现在 `app.js:71`，但计划约束的 grep 作用域**仅为 `pages` 目录**，`app.js` 不在其内，故未违反书面纪律；且这是「不新增文件」与「页面不直连」两条约束下的**唯一可行解**。
- 额外确认：`pingHealth()` 做了三重 dev 拦截（页面 `wx:if` → 页面方法首行 `if(!isDevelop) return` → App 方法 `if(!env.isDevelop) reject`），非 develop 环境既不可见也不可调用；页面侧 `.catch()` 已兜住 reject，无未捕获 Promise。

### ③ `utils/request.js` 最小化改动（仅抽取 ApiError）

**判断：属实，无业务逻辑变更。**（注意：`git show b44b3c4^:manzhan-miniapp/utils/request.js` **取不到基线**——整个 `manzhan-miniapp` 在 `b44b3c4` 首次入库，`git log --all -- manzhan-miniapp` 仅此一条提交，故改用下列独立证据链。）

**证据：改动前既有审计文档的行号锚点 × 现行文件行号交叉验证。**
`docs/MINIAPP-FRONTEND-AUDIT.md` 与 `docs/MINIAPP-ARCHITECTURE-REVIEW.md` 均成文于 T01 之前，其中引用了改动前 `request.js` 的行号。逐一比对：

| 改动前引用（审计文档） | 改动前行号 | 现行行号 | 位移 |
|---|---|---|---|
| 注释「登录页尚未落地」（FRONTEND-AUDIT:61/184） | 30-31 | **32-33** | **+2** |
| `LOGIN_FALLBACK_PAGE`（ARCH-REVIEW:38） | 34 | **36** | **+2** |
| `getAccessToken/setTokens/clearTokens`（FRONTEND-AUDIT:103） | 38-50 | **40-52** | **+2** |
| `handleUnauthorized`（FRONTEND-AUDIT:103/239） | 68-77 | **70-79** | **+2** |
| `wx.switchTab`（ARCH-REVIEW:85） | 76 | **78** | **+2** |
| `ApiError` 内联定义区（ARCH-REVIEW:357） | 82-95 | **81（单行注释）** | 删除 |
| `skipAuth`（ARCH-REVIEW:359） | 118 / 126 | **104 / 112** | **−14** |
| header 组装 / `X-Request-Id` / `X-Idempotency-Key`（ARCH-REVIEW:360-361） | 121-131 / 123 / 129-131 | **107-117 / 109 / 115-117** | **−14** |
| 401/40001/40014/429/40004 五分支（ARCH-REVIEW:358） | 146-157 | **132-143** | **−14** |
| 非 0 码统一 toast（FRONTEND-AUDIT:242） | 167-172 | **154-158** | **−14** |
| `post(url, body, key)`（ARCH-REVIEW:361） | 193-195 | **179-181** | **−14** |

位移呈**严格的双段常数**（类定义之前 +2，之后 −14），这是「顶部插入 2 行（1 行注释 + 1 行 `require('./api-error')`）、删除原 ~14 行内联 `ApiError` 类并替换为 1 行注释」的**充分必要特征**。若工程师顺手改过任何业务逻辑（如 401 分支、header 组装、超时、toast），位移不可能保持常数。

现行导出对象（`utils/request.js:193-203`）：`request, get, post, put, del, setTokens, clearTokens, getAccessToken, ApiError` —— 9 项，`ApiError` 仍导出，调用方 `pages/user/index.js:4`（`require('../../utils/request').getAccessToken`）不受影响。

---

## 四、回归确认

| 回归项 | 实测命令 | 实际输出 | 结论 |
|---|---|---|---|
| 未 push | `git rev-parse origin/main` / `git rev-parse HEAD` / `git branch -vv` / `git log --oneline --all --not --remotes` | `origin/main=7034e45…`（= `b44b3c4^`）；`HEAD=b44b3c4…`；`[origin/main: ahead 1]`；未推送提交仅 `b44b3c4` 一条 | ✅ 确认未 push |
| 提交范围纯净化 | `git show --name-status b44b3c4` | 28 个 `A` 条目，**路径 100% 在 `manzhan-miniapp/` 下**，无一条 docs/ 或后端路径 | ✅ 无越界 |
| 其它 108 行修改未被暂存 | `git status --short` / `git diff --cached --stat` | 全部为 ` M`（工作区修改）或 `??`（未跟踪），**无 `M ` 形式的已暂存项** | ✅ 未被提交 |
| 其它模块未被本批改动 | mtime 窗口比对：`find manzhan-miniapp -type f -printf '%T@…'` vs 非 miniapp 变更文件 | `manzhan-miniapp` 文件 mtime 上限 `2026-10-07 03:11:28` < 提交时间 `03:13:13`；提交清单已证明不含其它路径 | ✅ 未受影响 |
| 未越界建 T02/T03 目录 | `ls -d manzhan-miniapp/{services,components,behaviors}` | 三者均 `No such file or directory` | ✅ 无偷跑 |
| 未改动基线文档 | `git show --name-status b44b3c4` + `git status --short` | 提交内无 `docs/`；工作区 `docs/*` 的 `M` 均为 T01 之前既有的未暂存修改（批次铁律 #5 未被违反） | ✅ 未改动 |

---

## 五、结论与放行建议

**结论：PASS-with-issues —— 建议放行进入 T02。**

放行理由：
1. **编译面零风险**：14 个 `.js` 语法全通过、6 个 `.json` 可解析、12 个四件套齐备、WXSS 无嵌套、8 处 `require` 全可解析——微信开发者工具「编译失败」的四个常见根因已全部排除。
2. **行为面零崩溃风险**：18 页共用的 `format.fen2yuan` 在 24 组含异常输入的测试下零抛错零 NaN；时间函数在模拟 iOS 场景下不退化；`env.js` 四种异常兜底齐全。
3. **口径面关键决策正确**：通行证 Tab **四态**（非三态）与 PRD `ME-009` / §7 / PRD:300 三处一致；订单 Tab 采用 `ME-006` + §7 M3 流程图口径（2:1 多数）且冲突已注释留痕；报名 Tab 顺序与 `SIG-006` 逐字一致。
4. **纪律面全绿**：页面零 `wx.request`、零手工 `ENV`、无 `pages/mine` 残留、无越界目录、未 push、其它模块未受影响。

进入 T02 前**必须闭环**（否则会滚雪球）：
- **D-4**（`api-error.js` 语义判定归属）—— **T02-03 订阅三个全局事件前必须定死**，否则 `auth:expired` / `auth:need-realname` / `rate:limited` 会出现两份判定实现。
- **D-1**（`isSuccess(null)===true`）—— T02 大规模引入 `codes.*` 调用方前修掉，成本一行。

其余 6 项 🟡（D-2、D-3、D-5、D-6、D-7、D-8）按各自批次（T03/T04/T09）跟进即可，均不阻塞 T02。

## 六、第 2 轮回归复验（提交 `b9c4b69`）

> 复验对象：`b9c4b69 fix(miniapp): T01 复验缺陷收口——空值守卫、金额守卫、ApiError 状态判定、兜底文案对齐`
> 实际改动文件（Bash 实测 `git show --name-status --pretty=format: b9c4b69`）：
> `README.md` / `app.js` / `constants/codes.js` / `utils/api-error.js` / `utils/format.js` —— **恰 5 个，全部在 `manzhan-miniapp/` 下，`utils/request.js` 未被改动** ✅
> 断言总计 **154 条，151 PASS / 3 FAIL**（3 条 FAIL 为真实残留，见 D-2R / D-4R / D-5R）。

### 6.1 五项修复复验表

| # | 修复项 | 实测命令 / 断言 | 实际输出 | 结论 |
|---|---|---|---|---|
| **D-1** | `codes` 空值守卫 | `node verify-r2.js`（R1 段，27 条断言） | `isSuccess(0)=true` ✅；`isSuccess(null/''/undefined/false/[]/{}/NaN/'0'/1)` **全部 false** ✅；`messageOf(null/''/undefined/[]/false/{})` **全部 = "请求失败，请稍后重试"**（修复前 `null`/`[]` 误返回 `'success'`）✅；`messageOf(0)`/`messageOf('0')` 仍 = `"success"` ✅；`messageOf(40110)` 与 `messageOf("40110")` 仍取到兜底 ✅；服务端 `preferred` 优先级未被破坏（`messageOf(40110,'服务端自定义')='服务端自定义'`）✅ | ✅ **完全生效** |
| **D-2** | `fen2yuan` 守卫 | R2 段（46 条断言，含 43 组输入矩阵） | `Infinity/-Infinity/NaN/'abc'/null/undefined/'1e999'` **全部 `'0.00'`** ✅；`fen2yuan(-0)='0.00'`、`fen2yuan(-0.4)='0.00'`（**无 `-0.00`**）✅；`fen2yuan(-1)='-0.01'`、`(-100)='-1.00'`、`(-5600)='-56.00'`（**负号保留**）✅；常规值 `5600→'56.00'`/`32800→'328.00'`/`0→'0.00'`/`1→'0.01'`/`99→'0.99'`/`100000→'1000.00'` **全部不变** ✅；矩阵内**绝不出现 NaN/Infinity 字面量** ✅；`yuan()` 同样安全（`yuan(Infinity)='¥0.00'`）✅ | ✅ **生效**（1 条业务不可达残留 → D-2R） |
| **D-4** | `ApiError` 三个判定 | R3 段（33 条断言） | `isExpired()`：40001 ✅ / 40014 ✅ / **httpStatus=401 ✅** / 40003 ❌ / 40303 ❌ / -1 ❌ / 0 ❌；`isRealnameRequired()`：40110 ✅ / 40001 ❌ / 40111 ❌；`isRateLimited()`：40004 ✅ / **httpStatus=429 ✅** / 40003 ❌ / 40303 ❌；`isForbidden()`：40003 ✅ / 40001 ❌；**3 参构造 httpStatus 缺省为 0，既有调用判定不变** ✅；`httpStatus` 传非数字归一为 0 ✅；码值引用 `codes.CODE_*` 常量非硬编码 ✅ | ✅ **生效**（1 条口径残留 → D-4R） |
| **D-4b** | 移除导出的破坏性 | 全仓 grep + 导出项枚举 | `codes.js` 导出已无 `isUnauthorized`/`isNeedRealname`/`isRateLimited` ✅；**miniapp 内 grep 这三个名字零命中** ✅；全仓仅剩 `docs/`（2 份计划/评审文档 + 本报告）与 `api-error.js` 注释提及，**无任何代码调用方** ✅；`api-error.js → constants/codes` 单向依赖，**无循环** ✅；`utils/request.js` 导出仍为 9 项 `request,get,post,put,del,setTokens,clearTokens,getAccessToken,ApiError` ✅ 且本轮未被改动 ✅ | ✅ **无破坏** |
| **D-5** | 兜底文案 | R4 段（13 条断言） | `40110='请先完成实名认证后再继续'` ✅（动作指向已补）；`40403='支付金额不一致，请重新下单'` ✅（契约字面已含）；`40811='已核销、已失效或退款中的票券不支持转让'` ✅（语义对齐）；`40402` 保持内部术语不外露 ✅；`40704`/`40812` 同码多文案合并 ✅；**89 条兜底文案无残留 `{占位符}`** ✅；**契约 88 个码仍 0 缺失** ✅ | ✅ **生效**（1 条注释计数不准 → D-5R） |
| **D-8** | `app.js` 废弃 API | R5 段（stub `wx` 后 `require('app.js')` 并显式触发 `onLaunch`，6 组场景） | 两 API 都有 → `SDK=3.5.5`（**新 API 优先**）✅；只有旧 API → `SDK=2.15.0`（**回落**）✅；只有新 API → `SDK=3.5.5` ✅；两 API 都没有 → `SDK=` 空串**不崩溃** ✅；API 返回空对象 → 不崩溃 ✅；`getSystemInfoSync` 非注释行仅 **2 处**（`typeof` 守卫 + 回落分支调用），已不在主路径 ✅ | ✅ **生效**，折中方案认可（见 6.3） |

### 6.2 回归确认（防止修出新问题）

| 回归项 | 实测命令 | 实际输出 | 结论 |
|---|---|---|---|
| 全部 `.js` 语法 | `for f in $(find manzhan-miniapp -name "*.js"); do node --check $f; done` | **14/14 OK**（app.js、config/env.js、constants×2、pages×3、utils×7） | ✅ |
| 全部 `.json` 可解析 | 脚本内 `JSON.parse` | 6/6 VALID | ✅ |
| `require` 全可解析 | 脚本提取（**现 9 处**，含新增 `api-error → ../constants/codes`） | 9/9 命中目标文件，0 失败 | ✅ |
| WXSS 无 SCSS 嵌套 | 脚本内正则 + 括号深度扫描 | 零命中；`&` 在 `*.wxss` **零命中** | ✅ |
| 纪律 grep 四条 | 脚本内全量扫描（不依赖 grep 子进程） | `ENV = ` **零命中**；`wx.request` in pages **零命中**；`pages/mine` **零命中**；`&` in wxss **零命中** | ✅ |
| 附加纪律 | 页面直调 `wx.showToast/wx.showModal` 扫描 | **零命中**（README 纪律 2 未被违反） | ✅ |
| `dateTime` 无时区偏移 | `format.dateTime('2026-11-15 09:00:00')` | `'2026-11-15 09:00'`（未挪动）；`dateTimeSec`/`date`/`time` 均正确 | ✅ |
| 脱敏 | `maskIdCard('110101199003071234')` / `maskPhone` / `maskName` | `110***********1234` / `138****8888` / `张*` | ✅ |
| `uuid`/`idemKey` | 长度 / 两次不等 / 形态正则 | 36 位、两次不等、UUIDv4 形态合法；`idemKey('order')` 前缀正确且两次不等 | ✅ |
| `emitter` | on/off/once | `on+emit=1`、`off 后=1`、`once 触发 2 次仍=1` | ✅ |
| `enums` 数量 | 断言 | 通行证七类、PASS_TABS 四态、票券六态、订单五态、报名五态 —— 与第 1 轮一致 | ✅ |
| `env.js` 三态映射 | stub 三种 `envVersion` | `develop→http://127.0.0.1:8080`；`trial→https://test-api.example-manzhan.cn`；`release→https://api.example-manzhan.cn`；无 `wx` 回落 develop | ✅ |
| `config.js` 转发层 | stub `trial` | `ENV_VERSION='trial'`、`API_BASE_URL===env.apiBaseUrl`、无 `ENV` 手工开关 | ✅ |
| tabBar / 四件套 | 读 `app.json` + `fs.existsSync` | 3 项、文案「购票/报名/我的」、pagePath 均在 pages 内、12 个四件套齐备 | ✅ |
| 未越界 | `fs.existsSync` 三个目录 | `services/` `components/` `behaviors/` **均不存在** | ✅ |
| 未 push | `git rev-parse HEAD/HEAD^/origin/main`；`git log --oneline origin..HEAD` | `HEAD=b9c4b69`、`HEAD^=b44b3c4`、**`origin/main=7034e45`**（= 两提交的父）；本地领先远端恰 2 条 | ✅ |
| 其它模块未被暂存 | `git diff --cached --name-only \| wc -l` | **0** | ✅ |
| miniapp 工作区干净 | `git status --short manzhan-miniapp \| wc -l` | **0** | ✅ |

### 6.3 对工程师两处自主选择的独立判断

**① D-2「负金额保留负号、不取绝对值」—— 认可。**

理由（与工程师一致，但我独立复核过）：`fen2yuan` 是全站唯一的 `/100` 出口，也是**金额异常唯一的可见哨兵**。若用 `Math.abs` 归一，订单/优惠计算一旦算出负数，UI 会显示一个"看起来正常"的正价，缺陷被抹平且对账时对不上；保留负号则让 bug 在页面上一眼可见。而归零（`Math.abs` 之外另一选项）同样会掩盖问题。唯一代价是用户可能看到 `¥-56.00`，但这本身就是"应当被看见"的信号。
实测确认该选择没有牺牲安全性：`fen2yuan(-0)` 与 `fen2yuan(-0.4)` 已归一为 `'0.00'`，**不会**出现 `-0.00` 这种刺眼形态。

**② D-8「能力探测而非硬替换」—— 认可，这是对的选择。**

工程师的理由成立且可验证：硬换成 `wx.getAppBaseInfo()` 会把最低基础库要求从 2.10.0 抬到 **2.20.1**，等于用一个启动日志用的取值去动全工程的兼容基线，收益（消除一条废弃告警）远小于风险。能力探测两种 stub 场景实测均正确（新 API 优先 / 旧 API 回落 / 两者都没有时空串不崩溃）。
唯一瑕疵：`getSdkVersion()` **未包 `try/catch`**（实测：stub `getAppBaseInfo` 抛错时 `onLaunch` 崩溃），而同工程的 `config/env.js` 对宿主 API 是做了 `try/catch` 的。概率极低（同步宿主 API），已记为 D-8R。

### 6.4 修复残留与新增发现（第 2 轮）

| 编号 | 严重度 | 位置 | 问题描述 | 实测证据 | 建议 |
|---|---|---|---|---|---|
| **D-2R** | 🟡 | `utils/format.js:87-91` `fen2yuan()` | `isFinite` 守卫之外，**未守卫 `toFixed` 的指数记数法边界**：`≥ 1e24 分（=1e22 元）` 时 `toFixed` 返回指数串，不再匹配 `/^-?\d+\.\d{2}$/` | 边界探测实测：`fen2yuan(1e23)="999999999999999868928.00"` 仍合法；`fen2yuan(1e24)="1e+22"` ❌；`fen2yuan(Number.MAX_VALUE)="1.7976931348623156e+306"` ❌。`0 / 1 / 1e8 / 1e11 / MAX_SAFE_INTEGER` 全部合法 ✅ | 业务上不可达（票价 10²² 元），**不阻塞**。若要彻底收口，在 `isFinite` 后加 `if (Math.abs(value) >= 1e21) return '0.00'`（注意是除 100 **之前**的量级判断写成 `>= 1e23`） |
| **D-4R** | 🟡 | `constants/codes.js:392-400` + `utils/api-error.js:96-102` | **D-4 修得不彻底**：工程师移除了 `isUnauthorized`/`isNeedRealname`/`isRateLimited` 三个重复判定，但**保留了 `codes.isForbidden()` 函数**，同时在 `ApiError` 上**新增了 `isForbidden()` 实例方法** —— 越权判定重又变成两处并存，正是 D-4 要消除的「两处口径」问题 | 脚本实测：`codes.js` 导出含 `isForbidden` = **true**；`api-error.js` 导出 `ApiError,NETWORK_ERROR_CODE,HTTP_UNAUTHORIZED,HTTP_TOO_MANY_REQUESTS,networkError`；`codes.js` 剩余函数导出 = `messageOf,isSuccess,isForbidden,isPartialFailure,isDuplicateSubmit` | 二选一：**① 移除 `codes.isForbidden()`**（推荐，判定统一收敛到 ApiError 实例方法）；② 若确实需要对**裸码**判定，则移除 `ApiError#isForbidden()` 并保留全局函数。**T02-03 前定死**。另注：`codes.isForbidden/isPartialFailure/isDuplicateSubmit` 仍用 `Number(code)`，与新 `isSuccess` 的严格相等风格不一致，建议统一 |
| **D-5R** | 🟡 | `constants/codes.js:226-240` 注释 | 注释声明「现存 **12 条**与契约字面不一致」，脚本严格比对仍为 **14 条** —— 因为被宣称「已对齐」的 `40403`（追加了「，请重新下单」）与 `40811`（斜杠改顿号+「或」）**字面仍不相同**，只是语义对齐 | 逐条比对输出：一致 74 条、差异 14 条；差异清单含 `40403 契约=「支付金额不一致」 现行=「支付金额不一致，请重新下单」`、`40811 契约=「已核销/已失效/退款中的票券不支持转让」 现行=「已核销、已失效或退款中的票券不支持转让」` | 无害，但口径不严谨。建议把注释改为「12 条有意语义偏离 + 2 条已对齐语义但字面有增删」，或直接把这两条写成契约字面。**不影响功能** |
| **D-8R** | 🟡 | `app.js:32-45` `getSdkVersion()` | 宿主 API 调用**未包 `try/catch`**，与 `config/env.js` 的防御风格不一致 | stub `wx.getAppBaseInfo` 抛错 → `onLaunch` 崩溃（`crashed=host down`）；其余 5 组场景均正常 | 概率极低（同步宿主 API 不会抛）。建议加 `try/catch` 兜底返回 `''`，与 `env.js` 风格对齐。**不阻塞** |

### 6.5 关于工程师提出的 T02-01 接缝 —— 我的判断

工程师的说法：**「`httpStatus` 是可选第 4 参，`request.js` 目前只传 3 个，故 HTTP 401 但响应体无 JSON 时 `isExpired()` 暂只靠业务码判定」**。

**我的判断：属实，且应作为 T02-01 的硬性要求写进结论（但不构成 T01 的阻塞项）。**

我用 stub `wx.request` 实跑了 7 种响应场景（`D:/tmp/qa-t01/t0201.js`），实测结果：

| 场景 | `ApiError.code` | `httpStatus` | `isExpired()` | `isNetworkError()` | 副作用（toast/switchTab/清 key） |
|---|---|---|---|---|---|
| **HTTP 401 + 空响应体** | **-1** | **0** | **false** ❌ | **true** ❌ | 1 / 1 / 清 accessToken+refreshToken |
| **HTTP 401 + 非 JSON 字符串** | **-1** | **0** | **false** ❌ | **true** ❌ | 1 / 1 / 清两个 key |
| HTTP 401 + 业务码 40001 | 40001 | 0 | **true** ✅ | false | 1 / 1 / 清两个 key |
| HTTP 200 + 业务码 40001 | 40001 | 0 | **true** ✅ | false | 1 / 1 / 清两个 key |
| HTTP 429 + 空体 | -1 | 0 | false | true | 1 / 0 / 无 |
| HTTP 500 + 空体 | -1 | 0 | false | true | 1 / 0 / 无 |
| 网络层失败（fail 回调） | -1 | 0 | false | true | 1 / 0 / 无 |

**两点实测结论：**

1. **`code` 语义撞车（比工程师说得更严重）**：`request.js:129` 在响应体无 `code` 字段时统一置 `-1`，而 `-1` 正是 `NETWORK_ERROR_CODE`。结果 —— **「HTTP 401 空体」与「网络不通」产出完全相同的 `ApiError(-1)`**，调用方用 `err.code` 根本无法区分。这不止是 `isExpired()` 退化，是整条错误语义丢了。
2. **`httpStatus` 未透传使新加的判定方法在本批无法生效**：7 个场景的 `httpStatus` **全部为 0**，故 `isExpired()`/`isRateLimited()` 的 HTTP 通道分支在 T02-01 之前**一条都走不到**。

**为什么不算 T01 缺陷**：`request.js` 本轮零改动，该行为与 T01 之前完全一致；且 401 分支自身的 `handleUnauthorized()` 仍然执行了清态 + toast + 跳首页，**当前用户可感知行为是正确的**（见上表副作用列），只是 `ApiError` 对象上丢了语义。

**为什么必须是 T02-01 的硬性要求**：
- T02-02/02-03 要把「清态踢首页」换成「refresh 静默续期 + `auth:expired` 广播」。届时 `auth:expired` 由订阅 `ApiError` 语义驱动，**HTTP 401 空体这一类会整类漏掉** —— 用户不是被踢到首页，而是看到一个「网络异常」toast 后卡死，无法自动恢复。这属于"改造后才暴露"的隐患，必须在改造的同一批（T02-01，该任务本就是「`request.js` 契约头与健壮性增强」）一次性做完。
- 成本极低：三处 `new ApiError(...)` 各补一个 `statusCode` 实参即可，第 4 参可选、缺省归一为 0，**向后完全兼容**（已实测非数字入参也归一为 0）。

**建议写入 T02-01 验收标准的原文：**

> ① `utils/request.js` 中**所有** `new ApiError(...)` 必须透传 `statusCode` 作为第 4 参；
> ② 非 JSON 响应体不得复用 `NETWORK_ERROR_CODE(-1)`，另立专用码（如 `-2`），使「网络层失败」与「HTTP 非 2xx 但无响应体」可区分；
> ③ 可实测验收项：mock 返回 **HTTP 401 + 空响应体** → `err.isExpired() === true` 且 `err.isNetworkError() === false`；mock 返回 **HTTP 429 + 空响应体** → `err.isRateLimited() === true`。

---

## 七、最终结论与放行建议

**最终结论：PASS-with-issues —— 放行进入 T02。**

| 严重度 | 数量 | 明细 |
|---|---|---|
| 🔴 阻塞 | **0** | — |
| 🟠 重要 | **0**（T01 范围内） | D-9（HTTP 401 空体语义丢失）为**跨批硬性要求，归属 T02-01**，不计入 T01 缺陷 |
| 🟡 轻微 | **7** | 第 1 轮遗留 3 条（D-3 / D-6 / D-7）＋ 第 2 轮残留 4 条（D-2R / D-4R / D-5R / D-8R） |

**放行理由：**
1. 第 1 轮 8 项缺陷中 5 项（D-1/D-2/D-4/D-5/D-8）**已实测确认生效**，无一"假修"。
2. 第 2 轮 **154 条断言 + Bash 侧 14 项 `node --check` + 6 项 git 回归**全部通过，剩余 3 条 FAIL 均为低危残留，无一影响编译或主流程。
3. 回归面全绿：结构/编译/纪律 grep/既有功能（`dateTime`/脱敏/`uuid`/`emitter`/`enums`/`env.js`/`config`/tabBar）**无一被本轮修复破坏**；`utils/request.js` 本轮零改动，导出对象仍是 9 项。
4. 移除 `isUnauthorized`/`isNeedRealname`/`isRateLimited` **无破坏性**：miniapp 内零引用，全仓仅 `docs/` 与注释提及。

**进入 T02 后的闭环时点（必须遵守）：**

| 缺陷 | 闭环时点 | 动作 |
|---|---|---|
| **D-9**（HTTP 401 空体语义丢失 + `-1` 码撞车） | **T02-01**（`request.js` 契约头与健壮性增强） | 透传 `statusCode` 为第 4 参；非 JSON 响应另立专用码；验收项见 6.5 |
| **D-4R**（`isForbidden` 两处并存） | **T02-03 开工前** | 判定口径收敛到 `ApiError` 实例方法（推荐移除 `codes.isForbidden()`） |
| **D-3**（PASS_TABS「已使用」无数据源） | **T09-01** | 与后端确认 `status` vs `verifyCount>0` 口径 |
| **D-7**（`request.js:33` 注释写 `/pages/login/index`） | **T04-01** | 改为 `/pages/auth/login` 并换 `reLaunch` |
| **D-6**（tabBar 无图标） | **T03 / T04** | 随 UI 稿补 `iconPath`/`selectedIconPath` |
| **D-2R / D-5R / D-8R** | 不阻塞，任意批次顺手 | 分别为 `fen2yuan` 大数边界、注释计数口径、`getSdkVersion` 加 `try/catch` |

### 附：复验资产

| 资产 | 路径 | 说明 |
|---|---|---|
| 第 1 轮主脚本 | `D:/tmp/qa-t01/verify.js` | 157 条断言（A~J 十组） |
| 第 1 轮边界专项 | `D:/tmp/qa-t01/edge.js` | `codes` 假值语义、`fen2yuan` 非有限数、时区复核 |
| 第 1 轮 iOS 专项 | `D:/tmp/qa-t01/ios.js` | 劫持全局 `Date` 模拟 iOS 拒绝连字符时间串 |
| **第 2 轮主脚本** | `D:/tmp/qa-t01/verify-r2.js` | 154 条断言（R1~R9 九组，覆盖 5 项修复 + 全量回归） |
| **T02-01 接缝专项** | `D:/tmp/qa-t01/t0201.js` | stub `wx.request` 实跑 7 种响应场景，产出 6.5 节表格 |
| `fen2yuan` 边界探测 | 内联 `-e` 脚本 | 定位指数记数法破坏点 = `≥1e24 分` |
