# MINIAPP T03 复验报告（公共组件与 behaviors）

> 复验人：Yan（QA，独立取证，不采信工程师自测输出）
> 复验对象：commit `2fda9f7`（35 文件，+1858/−3，未 push）
> 方法：静态取证（git show / grep / node --check）+ 自写 stub 冒烟（stub wx + Component/Behavior 沙盒，node 22.22.2 实跑）
> 日期：2026-10-07

---

## TL;DR

**结论：PASS（放行 T04）。**
🔴 0 ｜ 🟠 0 ｜ 🟡 3（均为不可达路径的防御性缺口 / 注释失准，不阻塞）

- 15 项验收（A1~A5、B6~B11、C12~C15）全部实测通过：冒烟主套件 **75 PASS / 1 注记**（注记项为真实运行时不可达场景，见 B9 说明），补充套件 **14 PASS / 0 FAIL**。
- 偏差①（auth.wxLogin 补 mock 分支）：**判定正当**。git 取证坐实 T02 漏接，diff 仅此一处；refresh 不接 mock 经链路分析为**更安全**的选择。
- 偏差②（list-footer 第四取值 'none'）：**判定不破坏口径**。权威口径本身写明「其它值整块隐藏」，'none' 只是把「其它」具名化。

---

## 一、组件规范核对表（A 组）

| # | 验收项 | 实测命令 / 方法 | 结果 | 判定 |
|---|--------|----------------|------|------|
| A1-1 | 6 组件 json 均含 `"component": true` | `cat components/*/index.json`（6/6 命中） | 6/6 | ✅ |
| A1-2 | 演示页四件套齐备且 app.json 注册 | `ls pages/dev/`（4 件）；`app.json` pages 含 `pages/dev/board`，tabBar 仍 3 项（购票/报名/我的）未变 | ✅ | ✅ |
| A2-1 | 全部 .js `node --check` | 遍历 `find . -name "*.js"` 逐个 `node --check`，`FAIL=0` | 0 语法错 | ✅ |
| A2-2 | WXSS 无 `&` 嵌套 | `grep -rn "&" --include="*.wxss" .` → 零命中 | 0 | ✅ |
| A2-3 | require 路径全部可解析 | 提取 behaviors/components/pages/dev 全部 require（13 条）逐一对照文件层级映射 | 13/13 可解析 | ✅ |
| A3-1 | components/ 下 `wx.request` | `grep -rn "wx.request" components/` → 零命中 | 0 | ✅ |
| A3-2 | components/ services 依赖 | 仅 `components/auth-sheet/index.js:19` require `../../services/auth` 一处 | 恰好 1 | ✅ |
| A4 | 金额出口唯一性（`/100`、`toFixed`） | 全工程 grep：代码命中仅 `utils/format.js:86`（fen2yuan 唯一出口）；`components/price` 仅注释；`countdown /1000` 为时间毫秒换算非金额 | 0 违例 | ✅ |
| A5 | 资产纪律 | 脚本实测：4 key（ticket/pass/box/error），全部 `data:image/svg+xml;base64,` 前缀、可解码、解码后为 `<svg`，**最大单张 902 字符**（≤5KB） | ✅ | ✅ |

**附注（非违例）**：全工程 grep `\.png` 命中 5 处，均为 `services/mock/fixtures/*.js` 与 `services/mock/index.js` 内的**远端 URL 字符串**（如 `avatarUrl: 'https://cdn.manzhan.example.com/avatar/a1b2c3.png'`），无任何打包位图资源进主包。

---

## 二、行为实测记录（B 组，stub 冒烟自写场景）

冒烟环境：stub `wx`（storage/showToast/login，`wx.request` 注入「mock 模式禁止调用」哨兵——全程未被触发，反证组件/behaviors 在 mock 链路下零真实网络）、stub `Component()/Behavior()` 沙盒、真实 require 全部 T03 模块。

### B6 paging behavior —— 21 项全过
- 三页数据（10/10/5）实测：首屏 `refresh()` → list=10、pageNum=1、hasNext=true → footerStatus=none ✅
- **防连击**：请求中并发两次 `loadNext`，第二次 resolve false 被吞 ✅
- **第 2 页失败**：错误上抛（boom-page2）、footerStatus=error、**pageNum 仍=1 不前滚**、列表不回滚不追加（仍 10 条）✅
- **重试请求同一页**：`pageNum=2` 调用记录共 2 次，成功后 list=20 ✅
- 第 3 页追加 → list=25、hasNext=false → **footerStatus=no-more** ✅
- **再触底被忽略**：ok=false 且 fetchPage 调用数零新增，footer 保持 no-more ✅
- **pageSize 钳位**：0→20、150→100、undefined→20、"abc"→20 ✅
- 页面未实现 fetchPage → 显式 reject（接线错误不静默）✅

### B7 load-status behavior —— 8 项全过
- 四态切换 loading→content→empty→error 全通；默认文案「暂无数据」✅
- **页面 data 同名覆盖**：票券口径 `emptyTitle: '票券空空捏' / emptyActionText: '去发现活动'` 生效 ✅
- error→retry 链路三级：有 `onLoadRetry` 调之（1 次）→ 无则自动 `refresh()`（paging 协作，1 次）→ 皆无回 loading ✅
- empty 态 → 调 `onEmptyAction` ✅

### B8 need-login behavior —— 11 项（10 过 + 1 🟡）
- 未登录 `runWithAuth` → 返回 false、showAuthSheet=true、desc 透传、原动作不执行 ✅
- cancel → 弹层关闭、**动作作废**（后续伪 success 不重放）✅
- success → 原动作**恰好重放一次** + `afterAuthSuccess` 钩子恰好一次 ✅
- 已登录 → 直接执行返回 true、不弹层 ✅
- `ApiError(40110)` → `handleAuthError` 返回 true，toast 实测文案=**「请先完成实名认证后再继续」**；非 40110 返回 false 交回页面 ✅
- 🟡 见「遗留项」#1

### B9 countdown 组件 —— 9 项（8 过 + 1 注记）
- target 已过 → text=00:00、**finish 恰好一次** ✅
- 未来 target → 立即 tick 展示 mm:ss；hide → `_timer` 清空；show → 续表重算（时间戳差值，不跳秒）；detached → `_timer` 清空 ✅
- 快进时间越过 target → finish 恰好一次；重复 `_tick` 不重复 emit ✅
- target 变更重设（且再次过期）→ `_finished` 正确重置、可再次 finish（订单重开计时器场景）✅
- **注记**：验收项「重入（重复 attached）不重复 emit」——实测重复 attached 会重置 `_finished` 并再 emit。但**微信运行时 attached 每实例仅触发一次，该场景不可达**；可达的重入向量（pageLifetimes show 重入、重复 tick、target 变更）守卫全部正确。判无缺陷；若追求字面完备可把 attached 内 `_finished=false` 移到 target observer，非必需。

### B10 price 组件 —— 7 项全过
- 5600→`56.00`、0→`0.00`、`'abc'`→`0.00`、null→`0.00`（全走 fen2yuan）✅
- original=8800 → 划线 `88.00` 渲染；无 original / original=0 → 不渲染 ✅

### B11 auth-sheet 组件 —— 8 项全过
- mock 链路实测：`onLogin` → `wx.login` 恰好 1 次 → `services/auth.wxLogin`（useMock=true 走 mock，**wx.request 哨兵零触发**）→ loading 复位 + emit success 恰好一次 + accessToken 写入 storage ✅
- 取消 → 仅 emit cancel，不跳页 ✅；loading 中点击 onLogin/onCancel 均被吞 ✅
- show 受控：wxml `wx:if="{{show}}"`，外部置 false 能关闭 ✅
- 🟡 见「遗留项」#2

### B-supp 补充 —— 14 项全过
- skeleton count 钳位：0→3、15→10、5→5、"x"→3、undefined→3、1→1 ✅
- empty-state 未知 icon 回落 box（实测 imageSrc === assets.box，永不空图）✅；actionText 为空时 onAction 不 emit ✅
- list-footer wxml 三态覆盖 + 无 `wx:else`（其它值含 'none' 整块隐藏）✅

---

## 三、偏差独立评估

### 偏差①：`services/auth.js` wxLogin 补 mock 分支 —— 🟢 判定正当，同意收口

**a) T02 确实漏接（git 取证）**：`git show 76191de:manzhan-miniapp/services/auth.js` 的 `wxLogin()` 无任何 mock 分支；而 `services/mock/fixtures/auth.js` 在 T02 已注册 `wxLogin` fixture。本批 `git show 2fda9f7 -- services/auth.js` 实测 **+7 行且仅此一 hunk**（2 个 require + 1 个 `if (env.useMock) return mock.resolve(...)`），`refresh()/ensureToken()/logout()` 零改动。当前 15 个 services 全部有 useMock 分支（grep 实测 auth=1、event=7、order=7……），auth 恰好补齐最后一个缺口。

**b) refresh() 不接 mock 的链路分析（重点核验）**：
1. **useMock=true 时业务流量根本不进 request.js**：mock 分支在 service 层短路（`mock.resolve`），`utils/request.js` 的 401→refresh 单飞链路在 mock 模式下**整体不可达**。因此「token 过期→refresh 静默续期」在 mock 模式下无论接不接 mock 都**不会被触发**——主理人提示的「refresh 永远不会被触发」属实，但这是 mock 架构的固有属性，不是 refresh 不接 mock 造成的缺口；真正的 401 续期语义已在 T02 用 stub 网络实测过。
2. **若 refresh 接 mock 反而引入假通过风险**：`ensureToken` 无任何外部调用方（grep 实测）；refresh 唯一调用点是 request.js 的 401 分支。一旦未来某 service 回归出「漏接 mock 分支」（正如本次 wxLogin），该请求会打真实网络：refresh 不接 mock 时，失败归因清晰（网络错→立刻暴露漏接）；若 refresh 接 mock，则 401 会被 mock 假 token「续期成功」并重放，把「漏接 mock」的接线错误掩盖成一层假成功，干扰归因。
3. **结论**：工程师「wxLogin 接 mock（登录是 mock 模式的入口必需）+ refresh 不接（保住单飞语义的真实性、失败归因显性）」的切分是正确的。fixtures/auth.js 里 refresh fixture 处于注册未接线状态，建议加一行注释说明「有意不接线」防止后人误补（🟡 #3）。

### 偏差②：list-footer 增加第四取值 'none' —— 🟢 判定不破坏口径

权威口径原文即「status(loading/no-more/error/**其它隐藏**)」。wxml 实测只有三个显式分支、无 `wx:else`——'none' 与任何未知值走的是同一条「整块隐藏」路径，'none' 只是把 paging behavior 的默认值（footerStatus='none'，语义「尚无 footer」）具名化。三态的渲染与事件语义（loading 转圈 / no-more 文案 / error 可点 emit retry）零改动。**不构成口径破坏。**

---

## 四、回归与纪律表（C 组）

| # | 验收项 | 实测 | 判定 |
|---|--------|------|------|
| C12-1 | fen2yuan(5600) | 实跑 = '56.00' | ✅ |
| C12-2 | messageOf(40110) | 实跑 = '请先完成实名认证后再继续' | ✅ |
| C12-3 | idgen.uuid() | 实跑 36 位 UUID 格式 | ✅ |
| C12-4 | emitter on/emit/off | 实跑收发 1 次 | ✅ |
| C12-5 | request 导出 10 键 | 实测 `request,get,post,put,del,setTokens,clearTokens,getAccessToken,getLastTraceId,ApiError` | ✅ |
| C12-6 | services/auth 导出 5 键 | 实测 `wxLogin,refresh,ensureToken,logout,getSession` 不变 | ✅ |
| C13 | 四条 grep 纪律 | pages 下 `utils/request`=0、`'/api`=0、`ENV = `（全 miniapp）=0、`pages/mine`=0 | ✅ |
| C14-1 | 35 文件全在 miniapp 下 | `git show 2fda9f7 --stat`：35 文件路径全部 `manzhan-miniapp/`，无 docs/、无 manzhan-api*、无 admin-web | ✅ |
| C14-2 | 未 push | `git log origin..HEAD` 计 5（T01fix+T02×2+T03 等），`branch -vv` ahead 5 | ✅ |
| C15-1 | TEMP-T03 标记 | `pages/dev/board.js` 文件头第 2 行即 TEMP-T03 | ✅ |
| C15-2 | README 删除时点记录 | README L198-199：T05 收口必须删除四件套并移出 app.json，注明 QA grep TEMP-T03 验证 | ✅ |
| C15-3 | 演示页是唯一带 mockScene 的页面 | `grep -rn mockScene pages/` 仅命中 `pages/dev/board.*` | ✅ |
| C-extra | 无越界内容 | pages 仅 dev/index/signup/user 四目录；无实名页/T06 内容；board.json usingComponents 引用 6 组件齐备 | ✅ |

---

## 五、遗留项（🟡 ×3，均不阻塞 T04）

| # | 级别 | 描述 | 建议闭环时点 |
|---|------|------|--------------|
| 1 | 🟡 | `behaviors/need-login.js#onAuthSheetSuccess`：`afterAuthSuccess` 钩子在**无 pending 动作**的伪 success 下也会触发（实测）。真实事件流中 auth-sheet 仅在登录成功时 emit 一次 success、且 behavior 收到后即关弹层，**不可达**；防御性做法是钩子也纳入 `pending !== null` 门控 | T04 首个业务页接入 need-login 时顺手收口（1 行改动） |
| 2 | 🟡 | `components/auth-sheet/index.js` 头注释称「弹层已自行关闭（组件自治）」，实际 `show` 是受控 prop、组件并未 setData 关闭，关闭依赖页面/behavior（need-login 已正确做）。**行为正确、注释失准**，独立复用该组件的 T04+ 开发者可能被误导 | T04 文档/注释修正（1 行） |
| 3 | 🟡 | `services/mock/fixtures/auth.js#refresh` fixture 注册但**有意不接线**，文件内无注释说明意图，易被后人当缺陷误补 | 下次触碰 fixtures 时补 1 行注释 |

**结论：可进 T04。** 上述 🟡 均为不可达路径的防御性缺口或注释问题，不影响本批任何验收口径；建议按表中时点随手闭环，无需单独返工批次。
