# 图标源对比（2026-10-20）

> 由 `scripts/_preview_open_icons.py` 生成，数据来自 `gen_icons.py` 的手绘 `BODIES`
> 与 `scripts/svg/*.{lucide,tabler}.svg`（lucide-static 1.59.0 / @tabler/icons 3.49.0）。

## 结论速览

| 项 | 结论 |
|---|---|
| 能不能用开源 SVG 图标 | 能。两家都是 24×24 viewBox + stroke 2 + round cap，与本项目 `gen_icons.py` 规范**逐项一致**，管线一行不用改 |
| 要不要用开源组件库（TDesign/Vant） | 不要。为 23 个图标引整套设计语言 + 包体积，且其 icon 组件走 SVG/mask，安卓 X5 上仍会踩渲染坑 |
| 许可证 | Lucide = ISC，Tabler = MIT。可商用、可修改、可闭源衍生，需保留版权声明 |
| 图形质量实测 | 23 个里 19 个开源版明显更好；`ticket` / `coupon` 两家都有同族票形，差别只在圆角/直角（见下） |
| 顺带发现的体积问题 | `icons.generated.js` 261.4KB，但 4 个 tone 里**只有 `ink` 被用到**（4 个调用点全是 `tone="ink"`），约 196KB 是死数据 |

## 逐项判断（详见 HTML 的 20/24/32px 三档对比）

明显变好：`check`（勾太小）、`warning`（三角歪）、`refund`（箭头过短）、`transferred`（箭头+勾挤成团）、`pass`（卡片+星 20px 糊）、`service`（耳机四段线糊）、`close`、`all`、`clock`、`realname`、`redeem`、`wallet`、`officialAccount`、`blackCard`、`cart`、`order`、`signup`、`transfer`、`transferring`

票券类的差异（原判断需修正）：
- Lucide 的 `ticket` / `ticket-percent` 同样是**左右半圆缺口**（`a3 3 0 0 1 0 6`），与 `mz-stub` 票根卡同族，不是锯齿
- 真正差别只有一处：Lucide 票身是**直角**，手绘是**圆角**（`a2 2`）
- 所以「是否保留手绘票券」是圆角/直角的取舍，不是语言冲突。要圆角就留手绘，否则全量 Lucide 即可
- Tabler 的 `discount` 只剩一个圆圈 %，丢了票形，不建议用于 `coupon`

有语义歧义（需定夺）：
- `transferred`：Lucide `send` 是纸飞机，语义偏「发送」；备选 `forward`（箭头+底线，更贴「已转出」）
- `volunteer`：Lucide `hand-heart` 语义最准，但 4 条曲线共 295 字符（`check` 只有 18），20px 下会比别家糊；备选 `handshake` / `users-round`
- `blackCard`：Lucide `crown` 极清晰，但丢掉了「卡片」语义

## 待定方案

- **A（推荐）** Lucide 为主，`ticket`/`coupon` 保留手绘圆角票形，只生成 `ink` 一档（261KB → ~65KB）
- **B** 全量 Lucide（最统一；票身变直角，与 `mz-stub` 的圆角票根略有出入）
- **C** Tabler 为主（线条更细密、更工程师感；`coupon` 需另找图形）
- **D** 不换源，只把 `check`/`warning`/`refund` 等几个明显歪的重画

### 落地时要一起做的三件事
1. **vendor 图形源**：把拉下来的 SVG 存进 `scripts/vendor/lucide/`（配 `LICENSE` + 版本号），
   让 `gen_icons.py` 读本地文件而不是每次联网。当前 46 个 SVG 在 `scripts/svg/` 下（未提交）。
2. **砍死 tone**：`TONES` 只留 `ink`（可加 `ink-3` 备用），92 张 → 23~46 张。
   页面侧零改动 —— 因为调用点本来就只传 `tone="ink"`。
3. **保留回退开关**：`gen_icons.py` 里加 `SOURCE = 'lucide' | 'own'` 常量，`own` 走原 `BODIES`，
   一旦不满意可一条命令切回。

### 候选映射清单（A 方案，已逐个拉取验证可用）

| key | 用途 | Lucide | 备注 |
|---|---|---|---|
| ticket | 票券 | `ticket` | 保留手绘（圆角票身） |
| order | 订单 | `file-text` | 原先试的 `receipt-text` 锯齿 path 太长（20px 糊），改用折角文档 |
| cart | 购物车 | `shopping-cart` | |
| realname | 实名 | `id-card` | |
| pass | 通行证 | `badge-check` | |
| volunteer | 志愿者 | `hand-heart` | 歧义项 |
| coupon | 优惠券 | `ticket-percent` | 保留手绘（圆角票身） |
| redeem | 兑换码 | `gift` | |
| transfer | 领取转让 | `arrow-down-to-line` | |
| signup | 报名 | `clipboard-list` | |
| all | 全部 | `layout-grid` | |
| check | 已完成 | `circle-check` | |
| clock | 处理中 | `clock` | |
| warning | 已失效 | `triangle-alert` | |
| close | 已拒绝 | `circle-x` | |
| refund | 退回/售后 | `undo-2` | |
| transferring | 转让中 | `arrow-left-right` | |
| transferred | 已转赠 | `send` | 歧义项，备选 `forward` |
| wallet | 待付款 | `wallet` | |
| officialAccount | 公众号 | `message-circle-more` | |
| service | 客服 | `headset` | |
| blackCard | 黑卡 | `crown` | 歧义项 |
| user | 我的 | `user` | |

共 23 项：21 项取自 Lucide，2 项（ticket / coupon）保留手绘。

### 一条附带的好消息

Lucide 的圆形图标用 `r=10`（24 网格 = **2px 边距**），现有手绘版用 `r=8.6`（3.4px 边距）。
项目规范写的就是「内容边距 2px（光学对齐）」，所以换 Lucide 反而是**回归了自己定的规范** ——
这也是对比图里 Lucide 的 check / clock / close 看起来比手绘更「撑得住」格位的原因。

---

## 落地记录（2026-10-20 已完成）

**决策**：全量 Lucide 1.59.0 + 全留 23 key + 只出 `ink` 一档 + `transferred`→`forward`、`volunteer`→`handshake`、`blackCard`→`crown`。

### 三步分离实施（先零 diff 重构，再换图形，最后砍体积）

| 步 | 做法 | 验证结果 |
|---|---|---|
| 重构 | `gen_icons.py` 拆成 `PALETTE`（色值）/ `TONES`（生成哪几档）/ `LUCIDE`（key→图形名）；`BODIES` 改名 `BODIES_OWN` 原样保留 | `ICON_SOURCE=own` 重跑：**98 张 PNG md5 全部一致**，92 条 base64 逐条相同 |
| 换源 | `SOURCE=lucide` 读 `scripts/vendor/lucide/` | 92 张图标 + 6 张 tabBar 全成功；contact sheet 过 20px 档，无一黑块/空白 |
| 砍体积 | `TONES=('ink',)` | 23 张；`icons.generated.js` 267,684 → **74,016 B** |

### 体积

- `icons.generated.js`：267,684 → **74,016 B（-72.3%）**
- 主包：1,338,751 → **1,147,883 B（-190,868 B / -14.3%）**，占 2MB 上限 63.8% → 54.7%
- 图标 PNG 合计 53.1 KB（23 张 96×96），tabBar 11.9 KB（6 张 81×81）

### 关键实现点

1. **抽取器用 ElementTree + 属性白名单**（`GEOM_ATTRS`），不用正则：
   `class` / `stroke="currentColor"` / 节点级 `stroke-width` 自动不落地，
   线宽一律由 `svg_of()` 给 2 —— 这是 23 个图标图形语言一致的硬约束。
   同时显式跳过 `fill="none"` / `stroke="none"` 的占位节点（Tabler 的透明底 path 会变成黑方块）。
2. **tone 三重回落**：`mz-icon` 未登记 → `DEFAULT_TONE` → `toSrc` 第二层 `|| GEN[name|ink]`。
   传任何未生成的 tone 都退化成墨色 + 一次 `console.warn`，绝不白框。
3. **`render()` 防静默成功**：先删目标文件 + PNG 尺寸断言 + 体积断言。
   tabBar 的 png 是入库二进制，没有这三条「ok=6 fail=0」会是假阳性。
4. **vendor 进仓库**（`scripts/vendor/lucide/`，23 SVG + LICENSE + VERSION），
   `gen_icons.py` 不联网、不随上游漂移。

### 回退

```bash
# 整体回手绘
ICON_SOURCE=own python scripts/gen_icons.py
# 单个图标回手绘：把 LUCIDE['volunteer'] 改成 None 后重跑
python scripts/gen_icons.py
```

### 已知取舍

- `ticket` / `coupon` 的票身从**圆角**变成**直角**（Lucide 原样）。缺口仍是左右半圆，与 `mz-stub` 票根卡同族；若在意圆角，把这两个 key 设为 `None` 单独回退。
- `handshake`（志愿者）在 20px 下比其它图标略密，仍在可辨认范围。
- `project.config.json` 的 `ignoreUploadUnusedFiles: true` 救不了这 193KB —— 死数据是「被引用文件内部的字符串」，不是未引用文件。
