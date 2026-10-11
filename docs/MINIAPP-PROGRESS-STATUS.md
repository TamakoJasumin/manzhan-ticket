# 小程序开发进度看板（manzhan-miniapp）

> 版本 **v3.0** ｜ 快照日期 **2026-10-12** ｜ 性质：**唯一活文档（living document）**
> **每次批次交付后必须更新本文**，否则排期会被带偏。
> 盘点依据：[`PROJECT-COMPLETENESS-AUDIT-2026-10-12.md`](PROJECT-COMPLETENESS-AUDIT-2026-10-12.md)（三仓实测审计，静态扫描 + 双口径交叉验证）
> 复核命令见 [§7](#7-复核命令)（Git Bash）。文档地图见 [`README.md`](README.md)。
>
> 📌 **v3.0 是口径重写版**。v2.x 曾用「任务勾选率 50/51 = 98%」代表完成度，
> 该口径把"代码写完"当成了"功能可用"，**已废弃**。详见 [§2](#2-两套完成度口径不可混用)。
>
> 📌 **路径**：`D:/Project/ticket/manzhan-miniapp`（Git Bash 下 `/d/Project/ticket/manzhan-miniapp`）。
> v2.1 曾把路径"订正"成 `F:/ticket`（2026-10-12 全文订正回 `D:/`，63 处）。
> **教训仍然成立**：路径、HEAD、计数这类易变量，落笔前必须复测。

---

## 1. 一句话现状

> **页面壳子 96%**（19 页四件套齐备、路由双向零差异、165个事件绑定零缺失）；
> **真实可用约 62%**（79 处 mock 分支未回收、逐域真实后端回归从未跑过、支付跳过 `wx.requestPayment`）。
>
> **两者的差，就是"写完"到"验过"之间没走完的路。**
>
> T01~T09 九批次的**代码交付确已完成**；`config/env.js` 的 `useMock` 已派生为 `false`（开关面默认关闭）；
> 正式 AppID `wx2c887a8af0ef0996` 已回填并commit。

---

## 2. 两套完成度口径（不可混用）

> ⚠️ **这是 v3.0 最重要的一条纪律。** 引用本仓完成度时，**必须标明用的是哪一套**。

| 口径 | 含义 | 当前值| 适用场景 |
|---|---|---:|---|
| **代码完成度** | 文件/页面/任务的存在性 | **96%** | 排期、估工作量 |
| **可用完成度** | 真实环境验证过、能跑通| **62%** | 对外汇报、上线判断 |

**三种常见口径都会高估，禁止用于汇报**：

| 口径 | 数字 | 为什么骗人 |
|---|---:|---|
| 任务勾选率 | ~~98%~~ | 勾的是"代码写完"，不是"功能可用"；且"待验证"项被计入分子 |
| 接口覆盖率 | — | 小程序侧 P0 接口 43/43 全落地，但"接口存在"≠"前端已联调" |
| 文件/方法计数 | — | 方法体存在但无调用方的"半落地"代码被全额计入 |

**门禁**：任何任务勾选为"完成"前，**必须附真实环境验证证据**；否则只能标🟡 部分，不计入分子。

---

## 3. 三仓状态一览

> 实测时点 **2026-10-12**。引用前请复测——本文数字已滞后过一次（v2.2 锚`5d5e552`，实际已到 `7f6a31a`）。

| 仓库 | 绝对路径 | HEAD | 工作区 | 提交数 | 跟踪文件 | 代码行数 |
|---|---|---|---|---:|---:|---:|
| 小程序 `manzhan-miniapp` | `D:/Project/ticket/manzhan-miniapp` | **`7f6a31a`** | ✅ 干净 | **9** | **170** | **24923** |
| 后端 `manzhan-ticket` | `D:/Project/ticket/manzhan-ticket` | **`ee186b5`** | ⚠️ 3 项未提交 | **25** | — | — |
| 管理端 `manzhan-admin-web` | `D:/Project/ticket/manzhan-admin-web` | **`f796770`** | ⚠️ **42 项未提交** | **19** | **203** | **24562** |

**小程序 9 次提交**：`a6dad87`（T01~T03 建仓）→ `91d5937`（T04 登录+我的）→ `108b7ee`（活动详情+模拟支付）→ `5d5e552`（T05~T09 业务页面全量）→ `f3aea52`（演示闭环接真实后端）→ `f3b7cee`（登录门槛收敛+Banner 图）→ `8801d7f`（tabBar 图标）→ `e7e70e0`（品牌视觉）→ `7f6a31a`（实名提交页）。

> ⚠️ **管理端 42 项未提交是当前最紧急的工程风险**：`scripts/verify-tag-color.mjs` 已被 `package.json` 的
> `check:tag-color` 引用，一次 `git checkout` 即让 CI 三道闸门全崩。详见完成度审计 §D4。

---

## 4. 页面完成度

### 4.1 壳子完成度 96%

| 维度 | 实测 | 判定 |
|---|---|---|
| 四件套齐备 | **19/19 = 100%** | ✅ |
| `app.json` 注册 ↔ 磁盘 | 19 ↔ 19，**双向零差异** | ✅ |
| tabBar 引用 | 3 个 `pagePath` 全部有效 | ✅ |
| PRD §7 覆盖 | **18/18 全实现**（另 1 页超范围） | ✅ |
| 事件绑定健全性 | **165/165 有定义，零缺失** | ✅ |
| 页面层 `wx.request(` | **0 命中**（红线守住） | ✅ |
| `wx:for` 遍历对象 | **0**（全部数组语义） | ✅ |
| **票券详情二维码** | **未渲染图形码** | ❌ 唯一扣分项 |

> **超出 PRD 的一项**：`pages/realname/add`（实名提交页）。PRD §7 只列了 `pages/realname/index`，
> 但新增实名后必须有提交页 —— 属T06-02 实名闭环的必要环节，合理扩张。

### 4.2 页面清单（19 页）

| 域 | 页面 |
|---|---|
| 首页 | `index/index` |
| 活动 | `event/detail`、`event/message`（PRD 已声明的占位转发页） |
| 登录 | `auth/login` |
| 报名 | `signup/index`、`signup/records` |
| 交易 | `cart/index`、`pay/result` |
| 资产 | `ticket/list`、`ticket/detail`、`order/list`、`order/detail` |
| 通行证 | `pass/list` |
| 优惠 | `coupon/list`、`redeem/index` |
| 转让 | `transfer/index` |
| 实名 | `realname/index`、`realname/add` |
| 我的 | `user/index` |

### 4.3 唯一功能缺口：票券详情不出示二维码

`pages/ticket/detail.wxml:46`留有TODO：**引入 QR 生成库后在此渲染图形码**。
实测确认全仓 **0 个 QR 库 / 0 个 canvas**（`grep -rn "qrcode|QRCode|canvas" pages/ components/` → 0 命中）。

**当前表现**：只给一串可复制的 `qr_token` 签名串（+ 「复制核销码」按钮）。

**为什么这是 P1**：
- PRD §7 明确把「二维码」列为该页关键元素；
- 票券详情是**购票闭环的终点**，也是**核销闭环的起点**；
- 现场核验场景出示一串字符不成立，扫码枪/核销台无法消费纯文本。

> ⚠️ 本项**在v2.x 的 TD 表中未被登记**，是2026-10-12 审计新发现的缺口。

---

## 5. 真实可用完成度 62%

### 5.1 差距来源（这是"62%"的构成）

| 项| 实测 | 性质 |
|---|---|---|
| mock 分支未回收 | **79 处**，分布于**全部 15 个** service | 代码债 |
| mock fixtures 未删 | **1493 行**（11 个域文件）+ 166 行 `mock/index.js` | 代码债 |
| 逐域真实后端回归 | **从未跑过** | 🔴 无任何证据 |
| 真实扣款能力 | **0** —— `simulatePay = !useMock && isDevelop` ⇒ 演示态跳过 `wx.requestPayment` | 🔴 结构性降级 |
| 票券详情二维码 | 未渲染图形码 | 功能缺口 |

### 5.2 mock 机制状态（机制已落地，代码未回收）

`config/env.js` 链路：

```js
const MOCK_DEV_ENABLED = false                    // L131唯一人工输入
const useMock = MOCK_DEV_ENABLED && isDevelop     // L167 派生值
const simulatePay = !useMock && isDevelop         // L218
```

✅ **开关面已默认关闭**（`MOCK_DEV_ENABLED = false`），trial/release 恒为 false，设计成立。
❌ **代码一行未回收**：79 处 `env.useMock` 分支 + 1493 行 fixtures 全部在库。
mock 域覆盖**完整无缺口**（11 个域 + cms/file 以 BUILTIN 内联）。

> 📌 因此"mock 退役"这件事的状态是：**机制 90%，代码 0%，验证 0%**。v2.x 写"不再是阻塞项"——
> 机制层面没错，但**在回归跑完前回收 mock 分支反而会放大风险**（等于把未验证代码切到生产路径）。

### 5.3 三条已登记取舍（v3.0 复核：全部仍是现状，文档零虚报）

| 项 | 内容 | 2026-10-12 复核 |
|---|---|---|
| **TD-8** | 40110 实名门槛只做「跳实名页 + 保存后回退 + 提示」，**未做完全自动重放原动作** | ✅ 仍为现状（`realname/index.js` L204-228 仅 `navigateBack`） |
| **TD-9** | mock 退役：机制已落地，待逐域验证 | ✅ 仍为现状（79 处与文档记录**完全一致**） |
| **TD-10** | 报名首页 SIGNUP ∪ MIXED 两批合并后**不翻页**（契约 `eventType` 只支持单值） | ✅ 仍为现状（`signup/index.js` L5-6, L130-131） |

> 📌 **附带发现**：`behaviors/need-login.js:12` 的注释仍写「实名页 T06 落地后接通回跳重放」，
> 但 T06 已落地、回跳重放仍未接通 —— 该注释已过期，应同步。

### 5.4 静态健全性（值得肯定的部分）

| 项 | 实测 |
|---|---|
| 事件绑定 ↔ 方法定义 | 19 页 165 个绑定**零缺失**（含 behavior 混入方法） |
| `wx:for` 规范 | 42 个标签中 3 个显式 `wx:for-item`；其余无命名冲突，不构成缺陷 |
| 组件 | 9 个组件四件套**100% 齐备**，复用 4 个 behavior 合理 |
| 分层红线 | 页面层 0 直连 `wx.request`，网络访问 100% 收敛 `services → utils/request` |
| 金额口径 | 一律整数分，只由 `components/price` / `utils/format.fen2yuan` 换算 |

---

## 6. 阻塞项与遗留

### 6.1 后端依赖

| 项 | 状态 |
|---|---|
| ~~B2 `/api/cms/**` 未实现~~ | ✅ **已解除**（`CmsController` 2 条 GET：`API-C-114/115`） |
| **B3 商户号绑定** | 🟡仅阻塞 `wx.requestPayment` 真机起调 |
| **B4 订阅消息模板ID** | 🟡 报名提醒入口已按「未配置」降级提示 |
| **B7 通行证「已使用」Tab 数据源** | 🟡 前端四态已落地，等后端口径确认 |

### 6.2 C 端接口缺口（2026-10-12 实测）

| 优先级 | 数量 | 详情 |
|---|---:|---|
| P0 | **0** | 契约 §4 的 43 条（P0 31 + P1★ 12）**全部落地** |
| P1 | **12** | `API-C-102/103/104/105/106/107/108/109/110/111/112/116` |
| P2 | **4** | `API-C-117/118/119/120` |

> 📌 文档总量口径 43/63 ≈ 68%。**禁止用"契约有 63 条"反推"代码实现了 63 条"。**

### 6.3 前端待办（按 ROI）

| # | 事项 | 前置条件 | 说明 |
|---|---|---|---|
| 1 | **跑完逐域真实后端回归** | 后端可启动 | 🔴 **唯一能把 62% 推到 90% 的动作** |
| 2 | **票券详情接二维码图形渲染** | 选型（Canvas / WXS / 服务端生图） | PRD §7 明确要求 |
| 3 | 回收 79 处 mock 分支 + 1493 行 fixtures | **#1 通过后** | ⚠️ 顺序不可反 |
| 4 | 同步 `behaviors/need-login.js:12` 过期注释 | — | 一行改动 |

> ⚠️ **顺序纪律**：#1 → #2 → #3。反过来做等于把未验证代码切到生产路径。

### 6.4 工程遗留

- **AppID**：`wx2c887a8af0ef0996` 已回填（`project.config.json:6`），B5 解除
- **建仓**：2026-10-08 从 monorepo 拆出（`a6dad87`），微信原生、无构建、`miniprogramRoot = ./`
- **无 CI**：微信原生小程序无构建步骤，依赖开发者工具本地验证；**没有自动化门禁**是结构性事实

---

## 7. 复核命令

> 每批次交付后请跑一遍，任何一项偏离预期都先查清再改文档。

```bash
cd D:/Project/ticket/manzhan-miniapp

# 1. 四件套齐备（四个数字应相等；当前各 19）
for e in js wxml wxss json; do echo "$e: $(find pages -mindepth 2 -name "*.$e" | wc -l)"; done

# 2. git 状态与规模
git log --oneline -5
git status --short                                    # 应为空
git rev-list --count HEAD                              # 提交数
git ls-files | wc -l# 跟踪文件数，当前 170
git ls-files | grep -E '\.(js|wxml|wxss|json)$' | xargs wc -l | tail -1   # 代码行数

# 3. 页面层红线（应全部 0 命中；注意剔除纪律自述注释行）
grep -rn "wx\.request(" pages/ components/
grep -rn "require(.*utils/request" pages/
grep -rnE "('/api|\"/api)" pages/
grep -rn "^\s*&-" --include="*.wxss" .

# 4. app.json 路由 vs 磁盘（应双向零差异）
python -c "
import json,re
s=re.sub(r'//.*','',open('app.json',encoding='utf-8').read())
d=json.loads(s)
import glob,os
disk=sorted(f[:-3].replace(os.sep,'/') for f in glob.glob('pages/*/*.js'))
reg=sorted(d['pages'])
print('registered:',len(reg),'disk:',len(disk))
print('reg-not-disk:',set(reg)-set(disk))
print('disk-not-reg:',set(disk)-set(reg))
"

# 5. mock 残留（应逐步下降，当前 79 / 1493 行）
grep -rn "useMock" services/*.js | wc -l
wc -l services/mock/fixtures/*.js | tail -1

# 6. 二维码缺口（收口后应 > 0）
grep -rn "qrcode\|QRCode\|canvas" pages/ components/ | wc -l
```

> ⚠️ **口径陷阱**：命令 3 的第2、3 项会产生**假命中** —— 命中行是页面头部「本页面不出现 `wx.request` / `'/api'`」的
> 纪律自述注释本身。过滤口径：`grep -vE '❌|^[^:]+:[0-9]+:[[:space:]]*\*'`。

---

## 8. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| **v3.0** | **2026-10-12** | **口径重写**：拆「代码完成度 96% / 可用完成度 62%」两套口径；废弃任务勾选率；数字全量复测（19 页 / 9 提交 / 170 文件 / 24923 行）；补登二维码缺口；订正路径`F:/ticket` → `D:/Project/ticket`（63 处）；历史快照移入 `archive/` |
| v2.2 | 2026-10-09 | C 端 CMS 落地（B2 解除）；三仓全部推送；**已滞后 5 个提交** |
| v2.1 | 2026-10-09 | 演示闭环落地；`useMock` 改派生值；**路径误订正为 `F:/ticket`** |
| v2.0 | 2026-10-07 | T05~T09 交付后全量刷新；**三仓表 6 项数字全错**（直接抄上版表格） |

> 📌 **三版连续在同一个地方翻车**（路径与易变数字），根因都是**引用了上一版的结论而没有复测**。
> 2026-10-12 起，所有易变数字必须来自本节命令的实跑输出。
