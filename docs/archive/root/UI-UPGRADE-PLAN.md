# 漫展票务小程序 · UI 全面升级实施方案

> 配套视觉稿：`UI-UPGRADE-PREVIEW.html`（可交互） / `UI-UPGRADE-PREVIEW.png`（4 屏静帧，3440×3040）
> 依据：`赛事小程序-设计分析与复刻规范.md` §10（链路结论） + §11（10 条视觉手法）
> 现有定调：`DESIGN-TOKENS.sample.wxss`（票根体系） + `UI-REDESIGN-PREVIEW.html`（方向对比稿）
> 版本：v1.0 ｜ 2026-10-19

---

## 1. 目标（可量化，不是"更好看"）

| # | 目标 | 现状 | 目标值 | 怎么验 |
|---|---|---|---|---|
| G1 | 详情页到下单的转化 | 底栏无金额，券不可用 | 底栏有合计；券可选 | 走通「详情→选券→支付」两条路径（直购/购物车） |
| G2 | 视觉一致性 | 字号 13 档 / 圆角 20 档 / 图标单色 | 字号 6 档 / 圆角 4 档 / 图标 4 色阶 | 全仓 grep 统计，档位数硬性收敛 |
| G3 | 点击反馈覆盖 | `bindtap` 132 / `hover-class` 88 | 覆盖率 ≥ 95% | 脚本比对 wxml 中 bindtap 与 hover-class 配对 |
| G4 | 首屏信息效率 | 详情 CTA 需滚 1.5 屏（对标模板） | 首屏可见「价格 + 主 CTA」 | 真机 375×812 截图核对 |
| G5 | 未使用能力接线 | 券后端全通、前端零调用 | 券链路打通 | 券核销后订单 `discount_amount` 正确 |

**非目标**：不改业务规则、不改接口契约、不引入第三方 UI 框架、不做深色模式。

---

## 2. 设计定调（Direction Lock）

**方向**：`Editorial / 印刷票根` —— 单一方向，不混搭。

| 项 | 决策 | 理由 |
|---|---|---|
| 底 | 暖白纸 `#FAF7F2`，卡片纯白 `#FFFFFF` | 与「票」的物理原型对齐；比冷灰底更有温度 |
| 主色 | 墨 `#14110F`（60%） | 文字、边框、主按钮都是墨，一个色管三件事，克制 |
| 强调 | 品牌红 `#FF4D57`（10%）+ 酸性黄 `#D9F73C`（≤5%） | 红只做「价格 / 主按钮投影 / 优惠」；黄只做「限时 / 剩余」 |
| 字体 | **系统字**（PingFang / 思源）+ 字重 + 字距 + **等宽数字** | 小程序无法可靠加载网络字体，层级只能靠字重/字距；数字用 `ui-monospace` + `tabular-nums` |
| 分隔 | **1.5px 墨线** + 虚线撕口，**不用模糊阴影** | 印刷感来源；且 1.5px 规避了 1rpx 在部分安卓消失的老问题 |
| 阴影 | 只允许**硬投影**：卡片 `4rpx 4rpx 0`、按钮 `6rpx 6rpx 0`（墨或红），只用于"可点/选中" | 硬投影是识别度，模糊阴影会糊掉纸感；偏移量随元素尺寸递增，视觉重量才对得上 |
| 记忆点 | **撕票缺口 + 等宽票号 + 硬投影** | 三件套只在票券/选中态出现，稀缺才有记忆 |

**红线**：不出现渐变皮肤、不出现圆角糊（除全圆按钮/chip）、不出现紫蓝渐变、不出现 3D 彩色图标。

---

## 3. 落地范围

| 页面 | 处理 | 批次 |
|---|---|---|
| `pages/index/index` 购票首页 | 改（封面 3:4 / 搜索入口 / 标签语义 / 横滑露半张） | B2 |
| `pages/event/detail` 活动详情 | **重排**（块级节奏 / 服务承诺 / 票种卡 / 底栏金额） | B1 |
| 选券半屏 + `pages/cart/index` 结算 | 改（新增 coupon-sheet、传 `couponGrantId`） | B1 |
| `pages/ticket/list` · `pages/ticket/detail` | 改（票根卡 + 等宽票号 + 二维码） | B3 |
| `pages/order/list` · `pages/order/detail` | 改（行组化 + 状态色阶） | B3 |
| `pages/user/index` | 轻改（列表项 + 入口图标 tone） | B3 |
| `pages/coupon/list` | 改（分组 + 空态） | B3 |
| `pages/realname/*` · `pages/pass/list` · `pages/signup/*` | **只换 token，不改结构** | B0 自动生效 |
| `pages/volunteer/profile` | **不动**（深色金卡是独立语言，硬改会毁掉黑卡感） | — |
| 搜索页 `pages/search/index` | 新增（后端 `keyword` 已支持） | B2 |

---

## 4. 五个批次

### B0 · 地基（无视觉产出，但后面全靠它）

**做什么**
1. 用 `DESIGN-TOKENS.sample.wxss` 覆盖 `app.wxss` 的 `page` 段（7 个变量 → 40+ 个）
2. **补尺寸层**（§11.4，这是竞品实测值，票根 token 原先缺这一层）：
   ```css
   --h-btn: 88rpx; --h-btn-sm: 72rpx; --h-cell: 92rpx;
   --h-chip: 52rpx; --h-bar: 112rpx; --h-tabbar: 100rpx;
   --ratio-cover: 0.75; --w-thumb: 152rpx; --tap-min: 88rpx;
   ```
3. 建 4 个原子类：`.mz-card` / `.mz-tap`(`.mz-tap-hover`) / `.mz-num` / `.mz-tag`
4. `components/price` 挂 `.mz-num`，新增 `from`（"起"）prop
5. `components/mz-icon` 新增 `tone` prop（`ink | ink-3 | primary | inverse`），内部按 tone 生成并**缓存** base64
6. 收口重复类名（实测：`.card` 在 **8** 个 wxss 里各写一遍、`.section-title` **6** 个、`.btn` **5** 个、`.tab` **5** 个、`.row` **5** 个、`.footer` **4** 个；全仓唯一类名 **605** 个 / 30 个 wxss）

**验收**
- `app.wxss` 变量全覆盖：全仓裸 hex 从 **243** 处降到 < 40（当前 `var(--` 引用 414 处，说明变量机制已在用，只是没铺满）
- 图标 `tone="ink-3"` 生效（灰）且不新增网络请求

**风险**：token 一换全站跳变。**必须在独立分支上做，且先只改 token 不改页面结构**，用截图逐页 diff。

---

### B1 · 交易链路（唯一直接影响收入的一批）

**做什么**
1. **详情页重排**（按预览稿顺序，块级节奏）：
   图头 208 → 上圆角 20 面板 → 标题/主办 → 行组（售票/入场，无线框仅分隔线）→ 服务承诺条 → 票种卡（选中：微黄底 + 2px 墨边 + 左黄条 + 硬投影；售罄：删除线 + 灰底，**不用整体 opacity**）→ 入场人 → 底栏
2. **底栏加合计**：`合计 ¥X · 已选 N 张`（金额走 `price` 组件），主次按钮 **74:26**
3. **服务承诺行**（真实口径，**禁止抄"不支持退"**）：实名一票一证 / 电子票二维码 / 退款需人工审核（附规则页）
4. **券接入**：`components/coupon-sheet`（显式单选 + 分组 + 不可用置灰）+ 两处 `createOrder` 传 `couponGrantId`
5. 详情页 `DIRECT` 直购补一个确认半屏（复用 cart 的 settle），否则直购永远用不上券

**验收**
- 直购 / 购物车两条路径都能选券，总价实时变化
- 券不可用（门槛/范围/过期）置灰并给原因
- 下单失败回滚后券回到 `UNUSED`（后端已实现 BR-COUPON-007）
- 首屏（812pt）可见价格 + 主 CTA

**风险**：详情页是最高频页，重排会引起"找不到入口"的肌肉记忆反弹。**保留字段顺序不变**（时间→场馆→票种→实名），只改视觉容器。

---

### B2 · 列表与首页

**做什么**
1. `.event-cover` `200×140rpx` → `152×200rpx`（3:4）+ `--r-sm`
2. 管理端 `event/edit` 封面项加"建议 750×1000（3:4）"提示；`scripts/` demo 封面按 3:4 重出
3. 首页加搜索条 → 新增 `pages/search/index`（`placeholder="搜漫展名称"`，**不可写"场馆/城市"**，后端只 `like(title)`）
4. 标签四类落地：剩票→`acid`、优惠→`primary-soft`、官方→墨线描边、状态→灰
5. 推荐位横滑（若做）：卡 400rpx、右溢出露 40rpx

**验收**
- 同一张竖版海报在列表里主体完整度 ≥ 80%
- 搜索 300ms 防抖生效，空结果走 `empty-state`
- 一屏内标签不超过 2 枚

---

### B3 · 票券 / 订单 / 我的

**做什么**
1. 票根卡（`mz-stub`）：1.5px 墨线 + 硬投影 + 左侧 5px 黄条（待使用）+ 虚线撕口 + 左右半圆缺口 + 等宽票号
2. 分段控（待使用/已使用/已失效）用墨底反白，不用下划线
3. 已核销卡不用 `opacity`，改灰底 + 灰线 + "已于 xx 核销"
4. 订单列表/详情：行组化（去卡片堆叠），状态用 `success/warn/danger` 三阶
5. 我的页：入口图标统一 `tone`，分组标题用 `--fs-h2`

**验收**
- 票券卡在 320pt 窄屏不破版（缺口不错位）
- 已核销文字对比度 ≥ 4.5:1（**不是**整体透明）

---

### B4 · 收口

1. 按压反馈补齐（132 处 bindtap，缺 44 处）
2. a11y P0 过一遍（见 §7）
3. 一致性巡检：同一组件在三处以上出现必须抽组件
4. `prefers-reduced-motion` 降级（`.mz-tap` 已有）
5. 逐页真机截图存档，作为后续回归基线

---

## 5. Token 落地（可直接贴）

```css
/* ============ 追加到 DESIGN-TOKENS.sample.wxss ============ */
/* 尺寸层：对齐竞品实测（44pt 按钮 / 26pt chip / 3:4 封面 / 136pt 条目节距） */
--h-btn: 88rpx;        --h-btn-sm: 72rpx;   --h-cell: 92rpx;
--h-chip: 52rpx;       --h-bar: 112rpx;     --h-tabbar: 100rpx;
--tap-min: 88rpx;
--ratio-cover: 0.75;   --w-thumb: 152rpx;   --w-thumb-h: 200rpx;

/* 票根专用 */
--stub-notch: 36rpx;   /* 缺口直径 */
--stub-dash: rgba(20,17,15,.4);
```

---

## 6. 组件改造清单

| 组件 | 改动 | 关键点 |
|---|---|---|
| `components/price` | 加 `from` prop + `.mz-num` | 金额仍只走 `format.fen2yuan`，**不得新增除法** |
| `components/mz-icon` | 加 `tone` prop | 按 tone 生成 4 份 base64 并缓存；**不要**在页面里改 stroke |
| `components/empty-state` | 换 token，加 `action` 插槽 | 空态必须有 1 个动作（UX-084） |
| `components/skeleton` | 换 token，比例对齐新列表 | 骨架块高度必须等于真实条目高度，否则 CLS |
| `components/list-footer` | 换 token | 三态文案统一 |
| **`components/coupon-sheet`（新）** | 选券半屏 | 显式单选、分组、不可用置灰、底部合计 |
| **`components/mz-stub`（新）** | 票根卡 | 缺口用负 margin + `overflow:hidden` 裁半 |
| **`components/mz-btn`（新）** | 主/次按钮 | 高度 88rpx、全圆、硬投影 + 位移反馈 |

---

## 7. 关键技术实现（可直接抄，已按小程序约束调过）

### 7.1 票根缺口（最容易翻车的一个）

```css
/* 结构：<view class="mz-stub"><view class="mz-stub__top">…</view>
        <view class="mz-stub__perf"></view><view class="mz-stub__bot">…</view></view> */
.mz-stub{
  position:relative; overflow:hidden;              /* 必须：裁出半圆 */
  background:var(--c-surface);
  border:1.5px solid var(--c-line-strong);         /* 1.5px 而非 1rpx，安卓不丢线 */
  border-radius:var(--r-md);
  box-shadow:var(--sh-hard);
}
.mz-stub__perf{
  position:relative;
  margin:0 calc(var(--sp-3) * -1);                 /* 负边距抵掉卡片 padding，让缺口落在边框上 */
  border-top:1px dashed var(--stub-dash);
}
.mz-stub__perf::before,
.mz-stub__perf::after{
  content:''; position:absolute; top:calc(var(--stub-notch) / -2);
  width:var(--stub-notch); height:var(--stub-notch);
  background:var(--c-paper);                       /* 与页面底色一致，才是"洞" */
  border:1.5px solid var(--c-line-strong);
  border-radius:50%; z-index:3;
}
.mz-stub__perf::before{ left:calc(var(--stub-notch) / -2); }
.mz-stub__perf::after { right:calc(var(--stub-notch) / -2); }
```

**坑**：① 缺口必须挂在 `__perf` 上（跟随虚线位置），不要写死在卡片 `top`，否则内容行数一变就错位；② `background` 必须用**页面底色**而不是透明，否则会露出卡片白底变成"圆圈"；③ 不要用 `-webkit-mask` 做缺口——Android X5 支持不稳。

### 7.2 硬投影按压（位移 + 收影，比缩放更有"按下去"的实感）

```css
.mz-btn--pri{
  height:var(--h-btn); border-radius:var(--r-pill);
  background:var(--c-ink); color:var(--c-paper);
  box-shadow:6rpx 6rpx 0 var(--c-primary);
  transition:transform var(--dur-fast) var(--ease-out),
             box-shadow var(--dur-fast) var(--ease-out);
}
.mz-btn--pri-hover{ transform:translate(6rpx,6rpx); box-shadow:none; }
```
```html
<view class="mz-btn--pri" hover-class="mz-btn--pri-hover" hover-stay-time="80">立即购买</view>
```
**坑**：小程序 `:active` 在部分安卓不稳，**统一用 `hover-class`**；`hover-stay-time` 给 80ms，否则快速点击时看不到反馈。

### 7.3 等宽数字（价格/票号/日期）

```css
.mz-num{
  font-family: ui-monospace, 'SF Mono', Menlo, Consolas, monospace;
  font-variant-numeric: tabular-nums;
  letter-spacing: -.02em;
}
```
**坑**：Android 无 SF Mono 会回退到 `monospace`（等宽但字形一般）——所以**只给纯数字/日期/票号用**，中文绝对不要加这个类，否则会掉字重观感。

### 7.4 标签四类（颜色必须带语义，且不只靠颜色）

```css
.mz-tag{ display:inline-flex; align-items:center; height:36rpx; padding:0 10rpx;
  border-radius:6rpx; font-size:var(--fs-cap); font-weight:700; }
.mz-tag--acid  { background:var(--c-acid);        color:var(--c-ink); }   /* 限时/剩余 */
.mz-tag--off   { background:var(--c-primary-soft);color:var(--c-primary); } /* 优惠 */
.mz-tag--line  { border:1.5px solid var(--c-ink); color:var(--c-ink); }   /* 官方/主办 */
.mz-tag--mute  { background:rgba(20,17,15,.07);   color:var(--c-ink-3); } /* 状态 */
```
**坑（UX-003）**：售罄/失效**不能只靠颜色**——必须"文案 + 删除线/灰底"双保险，预览稿里售罄票种就是这么做的。

### 7.5 图标 tone（改渲染，不改 SVG 源）

```js
// components/mz-icon/index.js 增补
const TONES = { 'ink':'#14110F', 'ink-3':'#8A8078', primary:'#FF4D57', inverse:'#FAF7F2' }
const cache = Object.create(null)          // key: name + tone
// _render 内：
const tone = TONES[this.data.tone] || TONES.ink
const key = this.data.name + '|' + this.data.tone
this.setData({ src: cache[key] || (cache[key] = icons.toSrc(this.data.name, tone)) })
```
**坑**：`constants/icons.js` 现在把 stroke 写死在 `stroke(body, PRIMARY)`，要在导出层加一个"按色取 URI"的函数（保留原 key 不变，避免 22 个调用点全改）。

---

## 8. 质量门禁（P0 逐条对）

| 门禁 | 要求 | 本方案怎么满足 |
|---|---|---|
| 对比度 | 正文 ≥4.5:1 | 墨 on 纸 = 16.5:1；`--c-ink-2` = 8.2:1；`--c-ink-3` **只用于 ≥24rpx**；白 on 墨 = 15.8:1 |
| 不靠颜色 | UX-003 | 售罄 = 文案 + 删除线 + 灰底；状态 = 文案 + 图标 |
| 拇指可达 | UX-013 | 主按钮固定右下，占底栏 2/3 |
| 热区 | ≥ 88×88rpx | `--tap-min: 88rpx`，chip 行高 52 但热区上下各补 18rpx |
| 单主 CTA | UX-028 | 每屏只有 1 个实心主按钮，次按钮描边 |
| 反馈 <100ms | UX-058 | `hover-class` + `hover-stay-time=80` |
| 组件一致 | UX-070 | 重复类名收口到 `.mz-*`，页面不再自写按钮 |
| 无死路 | UX-084 | 空态/错误态都带 1 个动作 |
| 无横向滚动 | UX-024 | 全站 `overflow-x:hidden`（已有），横滑容器用 `scroll-view` 不撑破 |

**有意偏离**：UX-033「正文 ≥16px」——本产品正文 28rpx（14pt），这是中文小程序的通行做法（16px 中文会明显偏大、单屏信息量掉 20%+）。**补偿措施**：长文段落（须知/协议）用 30rpx，并保证行高 1.6。

---

## 9. 风险与回滚

| 风险 | 触发条件 | 应对 |
|---|---|---|
| token 全局替换导致旧页错位 | B0 后任意页出现挤压/溢出 | 独立分支；B0 只改变量不改结构；逐页截图 diff 后再进 B1 |
| 详情页重排引起"找不到按钮" | 上线后转化下降 | 保留字段顺序；主 CTA 位置不动（右下）；灰度观察 3 天 |
| 券接入后金额计算异常 | 折后价 ≠ 预期 | 券金额只由后端 `discountAmount` 决定，前端**不得自行计算**；上线前用 3 组券（门槛内/外/过期）跑通 |
| 票根缺口在窄屏错位 | 320pt 屏 | 缺口尺寸用 rpx 且挂 `__perf`，随内容流动；320 屏必测 |
| 图标 4 份 base64 撑大包体 | 单图标 >5KB | 22 图标 × 4 tone，单图标约 0.4KB，总计 <40KB，可接受；超限则降为 2 tone |

**回滚**：每个批次一个 commit（`feat(ui): B1 交易链路`），可单独 revert；token 在 `app.wxss` 单文件，回滚只动一处。

---

## 10. 排期与验收节奏

| 批次 | 内容 | 估时 | 交付物 | 验收方式 |
|---|---|---|---|---|
| B0 | token + 4 原子类 + price/icon | 1.5 人日 | `app.wxss` + 2 组件 | 全站截图 diff，无结构变化 |
| B1 | 详情重排 + 底栏金额 + 券链路 | 3 人日 | 详情页 + coupon-sheet | 两条下单路径走通 |
| B2 | 3:4 封面 + 搜索 + 标签 | 2 人日 | 首页 + search 页 + admin 提示 | 海报完整度 / 搜索空态 |
| B3 | 票券/订单/我的 | 2 人日 | mz-stub + 4 页 | 320/375/414 三档屏 |
| B4 | a11y + 反馈 + 巡检 | 1.5 人日 | 回归基线截图 | 门禁表逐条打勾 |

**建议节奏**：B0 先合、观察一天；B1 单独灰度（它改的是最贵的页）；B2/B3 可并行；B4 收尾。

---

## 11. 与既有材料的关系

| 文件 | 角色 |
|---|---|
| `赛事小程序-设计分析与复刻规范.md` | **方法论来源**（§2 基准值 / §10 链路 / §11 手法），本方案不重复论证 |
| `DESIGN-TOKENS.sample.wxss` | **token 源**，本方案仅追加尺寸层与票根专用变量 |
| `UI-REDESIGN-PREVIEW.html` | 方向对比稿（现状 vs 提案），用于说服/对齐 |
| `UI-UPGRADE-PREVIEW.html` · `.png` | **本方案的实施态**，4 屏 1:1 可落地稿 |
| 本文件 | 执行计划（批次 / 改动点 / 代码 / 门禁 / 风险） |

> 落地顺序只有一个建议：**先把 B0+B1 做掉**（能直接少漏单），再谈视觉统一。反过来先铺满全站视觉、券还是用不了，等于把漂亮的外壳套在漏水的桶上。
