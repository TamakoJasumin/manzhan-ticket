# 三屏回归对齐 · 决策记录（2026-10-20）

> 对齐目标：`docs/archive/root/UI-UPGRADE-PREVIEW.html`（v2，4 屏稿）里的
> **首页 / 活动详情 / 确认订单 / 选券**。理由：用户评「这版最好看」。
> 验收页：`docs/ALIGN-PREVIEW.html`（脚本 `scripts/preview_aligned_screens.py` 生成，
> 样式直接读 miniapp 的 wxss，1rpx = 0.5px，`?only=1|2|3|4` 单屏）。

---

## 一、改了什么

### 1. 首页 `pages/index`

| 项 | 改前 | 改后 |
|---|---|---|
| 运营位（Banner） | 264rpx swiper + 长短条指示器 + 计数 | **整块删除**（含 4 个方法与全部样式） |
| 快捷入口条（四宫格） | 140rpx 图标条 | **整块删除**（含 `gridEntries` / `onTapGridEntry` / 登录重放动作 / `need-login` behavior） |
| 横滑板块名 | 近期开展 | **为你推荐** |
| 横滑「全部 ›」 | 死标签 | 删除（搜索页空关键词是 idle 态） |

第一屏 = 搜索 → 为你推荐 → 在售列表，与稿面一致。

> 🔴 **2026-10-20 补记（真机看不到「为你推荐」）**
> 成因是数据 + 逻辑叠加：演示库在售**票务**活动只有 **2 场**（`event_type=TICKET` + `ON_SALE`：
> 夏日幻境 / 冬日星光），而旧逻辑是 `n > 3 才渲染横滑` → 整块 `wx:if` 为假，首屏只剩搜索 + 列表。
>
> **定稿口径（稿面照搬）**：
> - 横滑「为你推荐」= 列表前 3 条，**不足 3 条也渲染**；
> - 「在售活动」= **全量**（同一个活动会在两块都出现）。
>
> 中间试过「剩余才进列表」（`slice(3)`），n ≤ 3 时列表为空、首屏只剩两张大图 + 一大片空白，
> 比重复更难看。稿面本来就是「推荐是入口、下面是完整清单」，两块职责也不同：
> 横滑看图，列表看价格 / 票种 / 场馆。
>
> 2 场活动时的首屏基线图：`scripts/images/_build/demo-2events.png`。票券 / 订单 / 实名 / 通行证在「我的」页都有入口，
不构成功能缺失（交易 3 行 + 功能宫格 + 服务列表）。

### 2. 活动详情 `pages/event/detail`

| 项 | 改前 | 改后 |
|---|---|---|
| 图头 | 416rpx 封面图（3:4 海报被裁成一条） | **16:9 横图相册**：`swiper` 横滑多图、**不压字、不加遮罩**，多图才有指示器；点图进 `wx.previewImage` |
| 面板标题 | —— | 标题回到纸面板第一行（图头不再承担标题） |
| 入场人卡 | 灰底「管理」按钮 | 墨底圆勾 +「管理 ›」文字链 |
| 底栏购物车 | 96rpx 灰底图标块 | 128rpx 描边胶囊次按钮 |

**为什么墨罩是 0.82 而不是 0.55**：演示封面本身就是墨底大字海报，压到 0.55 时它自己的
「04.18 — 04.20」会浮在最上层和我们的标题打架（截图实测）。0.82 之后它退成纸张纹理。

### 3. 确认订单 `components/settle-sheet`

按稿面重排成「单据卡 + 须知行 + 分组行」：

- **单据卡**：56×74pt（3:4）封面 + 标题 + 「单日票 · 4/18 周六　共 1 张」+ 原价；无封面时**不留灰框**
- **须知行**：`!` + 「退款需人工审核（两级），非即时到账」+ 须知 ›（`rule` 事件上抛给页面）
- **优惠券**：分组标题 + 一行（已选券名 + −金额 + ›）
- **入场人**：分组标题（已选 x/N）+ 勾选行
- **底栏**：有券「已减」（价格色）/ 无券「应付」（墨色）

新增三个**展示型** props：`coverUrl` / `summaryText` / `couponHint`。场次名由页面拼
（`_settleSummaryOf`），组件不猜 —— 否则详情页换了场次，弹层还念旧的。

### 4. 选券 `components/coupon-sheet`

底部随状态：有券「已减 ¥X」/ 无券「应付 ¥X」；其余（单选、虚线分组、可用/不可用）本轮未动。

---

## 二、仍然是「有意偏离」的四处

| 位置 | 稿面 | 实现 | 理由 |
|---|---|---|---|
| 底栏按钮数 | 购物车 + 立即购买（2 个） | 购物车 128rpx + 加入购物车 26 + 立即购买 74（3 个） | 加购是既有能力；稿面的 78pt 会把「加入购物车」挤换行 |
| 图头右下角 | 稿面是一张纯排版海报 | 封面压暗当纹理 | 我们的封面是运营上传的 3:4 竖版海报，全丢掉可惜；压到 0.82 后不再和标题打架 |
| 详情页多出的区块 | 稿面只有票种 | 还有场次 chip / 数量步进 / 公告 / 须知 / 留言板 | 业务需要的区块，按同一套「墨线 + 字阶」语言排 |
| 选券「不使用」行 | 稿面没有 | 保留 | 选了券之后必须能取消；点已选中的行也取消，但显式一行更好找 |

---

## 三、图头裁图这件事的结论

3:4 竖版封面塞进 416rpx（2:1）横条，必然只露出中间一条（演示封面只剩「04.18 — 04.20」）。
本轮的处理是**承认它会被裁**，然后把标题交给排版层自己写 —— 底图降级为纹理。
如果以后想要「完整海报」，可选：图头改 3:4（首屏被图吃掉一半），或改成「左 3:4 海报 + 右信息栏」。

## 四、全局废除 Banner：可行性

### 4.1 现状盘点（实测）

| 面 | 落点 | 规模 |
|---|---|---|
| 库 | `banner` 表 | 10 行；`position` / `jump_type` / `event_id` / `sort` / `status` / 软删 |
| C 端后端 | `BannerController`（`GET /api/banners`，skipAuth）+ `BannerVo` / `BannerListVo` | 1 个接口 |
| C 端小程序 | `services/event#banners`（**现 0 调用点**）、`fixtures/event#banners`、`enums.BANNER_POSITION / BANNER_JUMP_TYPE`、`components/assets.js` 里 4 张内联 banner SVG、`utils/demo-image` 的 4 条 `demo://banner/*` 映射 | 6 处 |
| 管理端后端 | `CmsController` 的 `/banners` 五连（list / create / update / delete / status）+ `BannerSaveRequest` + 权限 `adm:cms:banner:*` | 5 个接口 |
| 管理端前端 | `views/cms/banner/index.vue`（548 行）+ `api/cms.ts` + `router/routes/modules/cms.ts` + 字典 `banner.position` / `banner.jump_type` | 4 处 |
| 契约 | API-C-101；管理端 CMS-01~05 | 6 条 |

**没有反向依赖**：除首页外没有任何页面/服务读 banner；banner 也不参与订单、核销、库存。
所以「废除」在结构上是**摘叶子**，不是拆承重墙。

### 4.2 三条路径

| 路径 | 动作 | 结果 | 风险 |
|---|---|---|---|
| **A 只删 C 端渲染**（本次已做） | 首页不渲染 | 运营还能配，但**配了没效果** | 运营会以为系统坏了；不建议停留在这个状态超过一个版本 |
| **B 下线运营入口**（推荐） | 管理端菜单隐藏 + 接口标 deprecated；C 端 `GET /api/banners` **保留并恒返回空列表**；表保留只读 | 能力下线，历史数据与接口兼容都在 | 低。老版本小程序仍会请求，返回空数组即静默（首页本来就对 banner 失败做了静默） |
| **C 彻底删除** | B + 新迁移 `drop table banner` + 回收 `admin_menu` 菜单/按钮种子 + 契约条目删除 + 删 4 张内联 banner SVG | 干净，主包还能省几 KB | 不可逆：历史运营数据没了；契约编号 101 / CMS-01~05 会被复用的风险 |

### 4.3 必须注意的三个坑

1. **不能直接下掉接口**：线上老版本小程序还在请求 `/api/banners`。返回 404 会让一批用户首页多一次失败请求（虽然被静默），返回 `[]` 是零成本的兼容。
2. **管理端 CMS 是合一的**：`CmsController` 里 banner 与公告/客服/协议同属一个类、同一套 `adm:cms:*` 权限组。删 banner 必须回归公告与协议页，别把 `@PreAuthorize` 的表达式写串。
3. **已执行迁移禁改**：删表只能新增迁移（当前下一个是 `V4`）；并且迁移目录一有变动就要 `mvn clean package`，否则 jar 里残留旧迁移会让 Flyway 校验失败。

### 4.4 结论与建议

- **技术上完全可行**，工作量约：B 半天（后端 2 处 + 管理端 3 处 + 文档），C 再加 1 天（迁移 + 种子回收 + 契约改）。
- **但先回答一个产品问题**：去掉 banner 之后，「首页运营」还剩什么？现在是**用结构推荐换掉人工运营位** ——「为你推荐」取的是在售列表前 3 条，运营无法干预。
- 若要保留人工干预，**比 banner 更省的替代方案**：给 `event` 加 `home_featured`（或 `home_weight`）字段，
  让「为你推荐」读它。好处是：推荐的目标本身就是活动（不会出现「点了 banner 进详情发现没票」），
  少一张表、少一套 CRUD、少一组权限、少一份契约，运营操作也还是在自己熟悉的活动编辑页里。
- **推荐节奏**：本次停在 A（已完成）→ 与运营确认是否真的不再需要大图位 → 若需要人工干预就走 `home_featured`，
  若能彻底放弃就走 B，稳定一个版本后再评估 C。


### 4.5 补记（2026-10-20 当晚）：裁决已落地 —— 不走 B/C，banner 返场

当天晚些时候与产品确认了 §4.4 提出的那个问题，结论超出了本文 §4.2 三条路径的预设：

- **需要「全局宣传位」，且现在就要** —— banner 的不可替代价值是「不依附活动」的
  首页触达（全局须知 / 招募 / 外链）：`notice` / `announcement` 全挂在活动详情页
  （API-C-102），这是唯一的全局运营面；库里演示种子恰好是这三类内容的画像。
- 形态定为**首页恢复大图轮播（多条）**，即撤销当天上午「删除首页 Banner」的动作；
  `event.home_featured` 方案（人工干预推荐）本轮不做。
- `position` 收敛：`EVENT_DETAIL` / `SIGNUP_TOP` 移除（第①位上「banner 是横幅广告」
  已被活动页图集替换；第②位历史无消费方）→ 迁移 `V6__banner_home_top.sql`
  存量行并入 `HOME_TOP` + 字典删 2 枚举项；**表 / 接口 / 权限 / 管理端页面全部保留**。

### 4.5.1 落地差异

| 面 | 动作 |
|---|---|
| 小程序 | `pages/index`（wxml / wxss / js）从 `f0f7f51` 整段找回 swiper（含指示器加强态、无标题压图）；`constants/enums.js` 的 `BANNER_POSITION` 收敛为仅 HOME_TOP；`components/assets.js` 的 750x280 注释订正为 `.hd-banner{height:264rpx}` |
| 后端 | 仅新增 `V6__banner_home_top.sql`（数据 + 字典收敛）+ value 域注释/死常量清理（`Banner` 两常量删除，编译零断裂） |
| 管理端 | 仅字典兜底口径收敛 3 行（`api/cms.ts` 注释、`banner/index.vue` 兜底表与窄列短文案），页面逻辑零变更 |
| 契约 | API-C-101 描述改「首页全局宣传位」；`banner.position` 枚举条目删 2 留 1 |
| 架构文档 | §5.2.4 / §6 枚举表同步；计数勘误补第④轮（237 → 235 项，67 组不变） |



---

## 五、详情图集（16:9 多图）· 2026-10-20

### 5.1 为什么不复用封面

封面（`event.cover_url`）是运营给列表/分享卡片做的 **3:4 竖版海报**，塞进 416rpx 的横条
必然只露出中间一条（演示封面只剩日期带）。套墨罩压字虽然能救，但等于把封面的信息废掉再手写一遍。
结论：**详情页单独一套 16:9 横图**，两端各司其职。

### 5.2 改动面

| 层 | 改动 |
|---|---|
| 库 | 新表 `event_image`（`V4__event_image.sql`）：`event_id` / `image_url` / `sort` + 审计列；索引 `(event_id, sort)` |
| domain | `EventImage` 实体 + `EventImageMapper` + `EventImageService`（`listUrls` / `replace` / `deleteByEvent`，上限 9 张） |
| 管理端接口 | `GET /api/admin/event/{id}` 增加 `images`；新增 **API-EVT-15 `PUT /api/admin/event/{id}/images`**（整组替换，`adm:event:update`），保存后立刻 `evictCaches` |
| C 端接口 | `API-C-006` 响应增加 `images: string[]`（`EventDetailView` 同步加，缓存里旧对象为 null → `imagesOrEmpty()` 兜底） |
| 管理端 UI | 活动编辑页新增「详情图集」区块：16:9 缩略图 + ←/→ 调序 + 删除 + 多选上传（上限 9），随「保存」一起提交；`isDirty` 纳入图集 |
| 小程序 | 详情图头换成 `swiper`（422rpx = 16:9），无遮罩无文字，点图 `wx.previewImage`；没有配图时回退封面 |
| 素材 | `scripts/gen_detail_art.py` 生成两张 1280×720 演示横图（`scripts/images/detail/202610/`） |

### 5.3 三个必须知道的坑

1. **图片地址前缀决定生死**：上传（COM-01）返回的是 `/api/public/file/{yyyyMM}/{name}`，
   这个前缀**两个应用都注册**。而历史遗留的 `/api/admin/common/download/**` 只注册在 api-admin，
   小程序连的是 api-c → 拼出来 404。故 `API-EVT-15` 落库前会把旧前缀归一成 `/api/public/file/**`。
2. **不做 URL 解析再写回**：管理端详情返回 `images` 的**库里原值**，前端 `resolveImageUrl` 只负责显示。
   若在接口层 resolve 成 `http://host:8081/...` 再存回去，换域名/换环境整组图全废。
3. **缓存**：详情缓存 TTL 5 分钟，保存图集后必须显式 `evictCaches`（已接），
   否则运营改完图要等 5 分钟才生效。

### 5.4 冒烟结论（18080 / 18081 临时实例，均已停止）

```
Flyway:  Migrating schema `manzhan_ticket` to version "4 - event image"  → 成功
admin:   GET  detail.images = []
         PUT  /event/{id}/images  [2 张]            → 200，返回有序数组
         GET  detail.images  = 同样的 2 张（顺序一致）
         PUT  10 张                                  → 400「详情图最多 9 张」
         PUT  []                                     → 200（清空）
cache:   admin 改图后 C 端立刻返回新图（不需要等 TTL）
C 端:    GET /api/events/{id} → images 2 条
         GET 每张 /api/public/file/202610/*.png → 200 image/png，字节数与源文件一致
```
