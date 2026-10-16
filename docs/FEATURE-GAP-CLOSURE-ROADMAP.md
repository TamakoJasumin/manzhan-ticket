# 功能缺口收口路线图（FEATURE-GAP-CLOSURE-ROADMAP）

> ✅ **性质：现状与待办层的「施工路线图」**（对标 `ROADMAP-AND-STATUS.md §一/§二` 同规格），快照日期 **2026-10-16**（当日实测）
> **依据**：`docs/screenshots/` 19 张竞品（良牙文化）截图逐张比对 + 三仓代码级复验（本文各条均附文件/行号级证据）
> **范围**：仅承接「竞品有、本项目没有」的 **A 类真实缺口**（A1~A7）；已裁决不做项与待裁决项见 §一
>
> ⚠️ **文档寿命**：按文档治理硬规则 #4，本路线图全部批次落地后须删除（产出回填 `ROADMAP-AND-STATUS.md §三/§四` 并更新 `README.md` 索引），追溯历史用 `git show`。施工期间每批完成即更新（勾掉 + 附证据）。
> ⚠️ **口径纪律**：两套完成度（代码 / 可用）分开报；**「验过才算完成」= 门禁通过 + 真实环境证据双达标**，否则只能标 🟡 部分，不计入分子。
> ⚠️ **易变数字纪律**：本文件所有数字来自 2026-10-16 实测；引用前先复测。

---

## 一、范围与除外（铁律，不排期）

### 1.1 已裁决不做 / 延后（**严禁**本次顺手带入）

| 项 | 截图 | 裁决出处 |
|---|---|---|
| 积分中心（Tab 入口） | IMG_0162/0163/0166 | PRD Q4：不做 |
| 实体票认证 / 实体票实名登记 | IMG_0166、IMG_0325 | PRD Q1：不做（无线下票务体系） |
| 黑卡福利 / 会员 | IMG_0166、IMG_0322 | PRD Q12：延后 P2，C 端维持占位 toast |
| 通行证转让 | IMG_0170 | BUSINESS-RULES D-08：通行证一律不可转让（`pass` 无转让态） |
| 留言板交易类内容 | IMG_0173 | 项目规则：交易类关键词拦截，转让走官方「领取转让」 |
| 自助退票（条件退款直退） | IMG_0177/0178 | PRD Q7：仅提交申请 + 客服初审 + 财务复核 |

### 1.2 待裁决（本路线图**不排批次**，仅登记）

| 项 | 截图 | 说明 |
|---|---|---|
| 合作售票（第三方票） | IMG_0177「万象滑冰场入场券」 | 需产品级新增（跨商家票模型），先登记 |
| 限定 / 定向购买链接 | IMG_0177「测试专用链接，限定购买」 | 语义待确认（疑似白名单购买链接），先登记 |

### 1.3 截图映射补登记（批次 0 执行）

IMG_0322（黑卡福利完整页）/ IMG_0323（兑换码完整页）/ IMG_0324（领取转让完整页）/ IMG_0325（实体票实名登记）**目前未在 PRD 任何条目中引用**（实测 grep `IMG_032` 全仓 0 命中），需按 §三 批次 0 补映射。

---

## 二、缺口基线（2026-10-16 实测）

| 编号 | 截图 | 需求出处 | 现状实测（代码级证据） | 目标状态 |
|---|---|---|---|---|
| **A1** | IMG_0166 / IMG_0178 | PRD ME-010（P1「下单可用券」） | ① C 端 `pages/coupon/list.js` 仍 `PLACEHOLDER_MODE=true`；② 结算链路 grep `优惠/coupon/券` **pages/cart 0 命中**、`pages/order/detail.js` 仅展示 `discountAmount`；③ 后端 `GET /api/coupons` 已实现（`CouponController.java:50`，支持 status=UNUSED/USED/EXPIRED）、`coupon`/`coupon_grant` 表已建（`V1__baseline.sql:1188/1221`，`coupon_grant` 已预留 `order_id`/`used_amount`/`status=USED`）；④ `OrderCreateRequest` **无券字段**（`OrderCreateRequest.java:30-37`）、`OrderVo` 注释「discountAmount 本期恒 0」 | 券全链路可用：C 端券页（可用/过期）+ 结算选券 + 建单抵扣 + 取消/超时回滚 |
| **A2** | IMG_0171/0172/0173 | PRD TIC-004/005/006/007（**P0**） | `pages/event/detail.wxml` 为单页滚动（封面/信息/公告/场次/票种/数量/实名/购票须知/留言板），**无三 Tab、无票种横滑 chips、无价格区间**；数据侧已就绪：`services/event.js:65` 声明 `{ticketTypeCount, priceRange, list}`、`pages/index` 已用 `ticketTypeCount`、「共 N 种」/`priceRange` 前端 0 使用（grep 实测）；留言板内嵌有 U9 决策放行，三 Tab/横滑/价格区间**无放行记录** | 三 Tab（活动详情/票种详情/留言板）+ 票种横滑标签 + 价格区间「¥xx-xx 共 N 种」+ 票种详情空态 |
| **A3** | IMG_0177 | 无对应 PRD 条目 | `ticket_type.ticket_category` 仅二值 `NORMAL/VIP`（`V1__baseline.sql:195`，注释自述仅 NORMAL/VIP），无分组字段、无分组 UI | （待拍板）票种分组展示；合作售票另见 §1.2 |
| **A4** | IMG_0177 | PRD TIC-004 相关 | 前端仅两态：`disabledReason = soldOut ? '已售罄' : (!onSale ? '暂未开售')`（`pages/event/detail.js:400`）；**停售窗口结束被误显示为「暂未开售」**；无「即将售罄」；数据侧 `TicketTypeVo` 已含 `availableStock/totalStock/saleStartTime/saleEndTime`（`TicketTypeVo.java:39-46`）→ **纯前端可算，零后端改动** | 四态角标：暂无库存 / 待开售 / 已截售 / 即将售罄 |
| **A5** | IMG_0178 | PRD Q7（退款规则）+ ME-013 | 活动详情有「购票须知」区块（`event/detail.wxml:148-152`）；结算/确认环节无「查看购买须知 / 查看退款规则」入口（grep 0 命中）；`cms_config` 支持 `AGREEMENT` 分组任意 key（ADM-L04 + API-CMS-10/11），C 端 `GET /api/cms/agreement` 已返回 `agreements[]`（`CmsController.java:124`，免登白名单）；无 `agreement.refund` 种子 | 结算两入口可用；退款规则内容 = Q7 口径 |
| **A6** | IMG_0323 | 无对应 PRD 条目 | `redeem_code` 表已含 `used_user_id`/`used_time`（`V1__baseline.sql:1266-1267`）→ 零建表；C 端无兑换记录接口与页面（grep `兑换记录` 0 命中） | 兑换记录页（后端新端点 + C 端新页） |
| **A7** | IMG_0324 | 无对应 PRD 条目 | `pages/transfer` 无「使用说明」区块（grep 命中 0） | 转让页底部使用说明卡（文案对齐既有转让规则） |

> 配套数字（实测）：小程序 `app.json` 21 页 / 3 Tab；`db/migration` 仅 `V1__baseline.sql` 一个文件；管理端券域（模板/定向发放）已完整，不在本路线图内。

---

## 三、批次（施工中 · 状态同步日期 2026-10-16）

### 批次 0 · 登记与裁决收口（前置批次，先文档后代码）✅ 已完成（2026-10-16）

> ✅ **完成记录（2026-10-16）**：
> ① `PRD.md`：ME-011 补「兑换记录」+ IMG_0323、ME-012 补「使用说明」+ IMG_0324、ME-016/ME-017 补 IMG_0325/IMG_0322；
> ② `API-CONTRACTS.md`：API-C-013 请求体新增 `couponGrantId`、响应 `discountAmount` 口径改写、错误码新增
> `411xx`（新增 §3.10 表）、§6 清单新增 `API-C-126`、`API-C-106` 行更新、补登记说明块；
> ③ `BUSINESS-RULES.md`：新增 §4.11 BR-COUPON-001~007、§5 号段补 `411xx`、§10.1 新增第 43/44 项
> （`coupon.per_order_limit` / `ticket_type.almost_sold_out_percent`，均标记待拍板+建议默认）、
> §10.2 新增 D-17/D-18（待裁决）、§11 映射补 `BR-COUPON-*`；
> ④ `ROADMAP-AND-STATUS.md §三` 挂接本路线图。
> 证据：以上四份文档 diff（可 `git diff` 复核）。

| 项 | 内容 |
|---|---|
| 目标 | 消灭「文档滞后于代码」：契约/参数/决策/截图映射先登记，再开工 |
| 文件 | `docs/PRD.md`、`docs/BUSINESS-RULES.md`、`docs/API-CONTRACTS.md`、`docs/ARCHITECTURE.md`（仅 A3 需要） |
| 动作 | ① PRD 补 IMG_0322~0325 映射：ME-011 补「兑换记录」、ME-012 补「转让使用说明」、ME-016/ME-017 维持不做仅补截图引用；<br>② `API-CONTRACTS.md`：API-C-013 请求体登记新增可选字段 `couponGrantId` + 新增错误码（券不可用/归属不符/门槛未达/已使用，编号按 §8 错误码表顺延）；新增登记 `GET /api/redeem/records`（编号顺延，暂编 **API-C-126**，以登记落笔为准）；<br>③ `BUSINESS-RULES.md`：新增「优惠券使用规则」小节（核销时点/单数限制/范围匹配/门槛口径/回滚语义/并发口径）+ §10.1 新增参数（`ticket_type.almost_sold_out_percent`，建议默认 **10**；`coupon.per_order_limit`，建议 **1 张/单**）+ §10.2 新增决策点（见 §五）；<br>④ 更新 `ROADMAP-AND-STATUS.md §三` 活文档挂接本路线图 |
| 验收 | 4 份文档 diff；引用链 grep 无死链；新增参数/决策点均有编号 |
| 停止点 | 任一登记项未落笔 → 对应批次不得开工 |

### 批次 1 · 优惠券后端扣减链路（A1-后端）🟡 代码已完成（2026-10-16），待真实环境验证

> 🟡 **代码完成记录（2026-10-16，两套口径分开报）**：
> - **代码完成度**：新增 `CMarketingErrorCode`（41101~41105）与 `CouponDeductService`
>   （`preview` 试算 / `claim` 条件更新核销 / `rollbackByOrder` 回滚）；`OrderCreateService` 接入
>   试算（**置于 Redis 预扣之前**，无效券不白占库存）与核销（订单落库后、同一事务）；
>   `OrderService#closeOrder`（覆盖管理端关单 + 超时任务）与 `OrderQueryService#cancel` 接入回滚；
>   `CouponGrantView` / `CouponGrantVo` 补 `minAmount` / `validEndTime`（`usable` 含有效期判定）；
>   `OrderCreateCommand` / `OrderCreateRequest` / `OrderController` 全链路加 `couponGrantId`。
>   证据：`mvn -o compile` **BUILD SUCCESS**（EXITCODE=0）；`mvn -o install -DskipTests` BUILD SUCCESS（刷新 m2）；
>   **启动冒烟**：另起验证实例（`SERVER_PORT=18080` + `SPRING_PROFILES_ACTIVE=local`，不动运行中的 8080/8081）
>   → `/actuator/health` 全 UP（db/redis），日志 `Started MiniAppApplication in 5.359 seconds`（Tomcat 18080），
>   **零 ERROR/Exception** —— 新增服务与三处构造器变更（OrderCreateService / OrderService / OrderQueryService）
>   Spring 装配验证通过。验证实例已关闭（手动停止后 mvn run 报 `Process terminated ... exit code -1`，属主动终止，非启动失败）。
> - **可用完成度**：🔴 尚未跑「验收」行 curl 真库清单（并发双用 / 取消回滚 / 超时回滚 / 门槛与范围拒绝），
>   通过前不计入分子。
>
> ⚠️ 实现取舍（与批次 0 登记口径一致）：试算不落库、核销靠 `WHERE status='UNUSED'` 条件更新抢占
> （BR-COUPON-002）；回滚清 `order_id/used_amount/used_time` 并写 `remark` 留痕，`used_count` 有下限保护；
> 退款成功路径的券处理按 D-17 **暂不接入**。

| 项 | 内容 |
|---|---|
| 目标 | 建单支持用券、退单可回滚；接口/错误码/规则齐备 |
| 依赖 | 批次 0（字段与规则登记） |
| 文件 | `manzhan-api-c`：`OrderCreateRequest.java`、`OrderController.java`、`dto/marketing/CouponGrantVo.java`（补 `minAmount`/`validEndTime`）；`manzhan-domain`：订单建单服务 + marketing 包新增券核销/回滚逻辑；超时关单任务（order-timeout-close，已激活）与取消订单（API-C-017）接入回滚 |
| 动作 | ① 请求体加 `couponGrantId`（可选）；② 校验链：券归属本人 → `status=UNUSED` → 在有效期 → 范围匹配（`scope_type` ALL/EVENT/TICKET_TYPE）→ 门槛 `min_amount` → 每单 1 张；③ 抵扣计算：FULL_REDUCTION/CASH 取 `discount_amount`；DISCOUNT 按 `discount_rate/10` 折 × 基数、`max_discount` 封顶、实付不为负；④ 落账：`order.discount_amount`、`coupon_grant{status=USED, order_id, used_amount, used_time}`、`coupon.used_count+1`（乐观锁防同券并发）；⑤ 回滚：取消/超时关单 → 券 `USED→UNUSED`（未过期）或 `EXPIRED`（已过期），`used_count-1`，按 `order_id` 幂等；⑥ 更新 `OrderVo` 注释（去掉「本期恒 0」）；⑦ 错误码落契约 |
| 验收 | **curl 真库清单**：带券建单成功且 `discount_amount/pay_amount` 正确 → 门槛不足/他人券/过期券/已用券各被拒且返回新错误码 → 双开并发同券仅一单成功 → 取消订单券回 UNUSED → 超时关单（测试缩短时长）券回滚；管理端 `coupon_grant` 置 USED 可在发放记录观察 |
| 停止点 | 券并发双用或回滚丢失 → 修后重验，不带病进批次 2 |
| 回填 | API-CONTRACTS（C-013/错误码）、BUSINESS-RULES（券规则）、`ROADMAP-AND-STATUS §三` |

### 批次 2 · 优惠券 C 端（券页 + 结算选券）（A1-前端）

| 项 | 内容 |
|---|---|
| 目标 | 用户「看得到券、下单选得到券、实付减得对」 |
| 依赖 | 批次 1 |
| 文件 | `pages/coupon/list.{js,wxml,wxss}`（去 `PLACEHOLDER_MODE`）、`pages/cart/index.*`（结算弹层加券行）、`pages/event/detail.js`（`onBuyNow` 改为轻量下单确认弹层，与购物车共用券选择组件）、新增 `components/coupon-picker/`（可用券列表 + 「不使用优惠券」）、`services/order.js`（`createOrder` payload 加 `couponGrantId`；`coupons` 已接线）、`services/mock/**`（券域 mock 按既有回收纪律处理：该域页面真人走查后再删分支） |
| 动作 | ① 券页两 Tab：可用（`status=UNUSED`）/ 过期（建议含 `USED/EXPIRED/VOIDED` 并置灰 + 状态文案，见 §五拍板）；卡片：券名/面额/门槛/有效期/状态（依赖批次 1 VO 补字段）；② 结算/确认弹层新增「优惠券」行 → 弹选择器 → 选中后实付刷新；金额换算**只走 `components/price` / `utils/format`**（页面层金额红线的既有纪律）；③ 下单 payload 带券 ID；④ 过期券置灰不可选 |
| 验收 | 开发者工具真机四步留证：领券（管理端发）→ 选券下单（实付减对）→ 取消订单券回卡包 → 过期券置灰；前端展示金额 == 订单详情接口 `discountAmount/payAmount`；`grep -rn "wx.request(" pages/ = 0` 红线不破 |
| 停止点 | 实付不一致或页面层出现金额换算 → 停 |
| 回填 | PRD ME-010 状态勾销、`ROADMAP-AND-STATUS §三` |

### 批次 3 · 活动详情三 Tab 重构（A2）

| 项 | 内容 |
|---|---|
| 目标 | 对齐 PRD P0（TIC-004/005/006/007）与竞品形态 |
| 依赖 | 无（独立批次） |
| 文件 | `pages/event/detail.{js,wxml,wxss}`；建议按旧规划抽 `components/ticket-type-tag/`（票种横滑标签）；`pages/event/message` 深链转发保留（Tab 直达留言板） |
| 动作 | ① 头部（封面/标题/时间/地点）下方加 **票种横滑 chips**：票种名 + 尾部「共 N 种」（`ticketTypeCount`）；价格区间「¥min-max」直接取接口 `priceRange`（**零金额换算**，展示口径对齐 price 组件；若接口返回为字符串则原样渲染）；② **三 Tab**：`活动详情`= 公告/富文本/时间地点/购票须知；`票种详情`= 场次选择（byDay 必选保留）+ 票种列表/选中明细 + 购买数量 + 入场人实名；`留言板`= 现留言区块整体迁入；③ 未选票种时空态「你还没有选择票种噢~」（对齐 PRD TIC-007 原文）；④ chips 点击 = 选票种并切换至票种详情 Tab |
| 验收 | 三 Tab 各 1 张证据 + chips 横滑证据；价格区间与后端 `priceRange` 对拍一致；空态文案一致；**购买主链路回归**（加购/直购/模拟支付/实名选择）全绿；留言板在 Tab 内可发布/列表正常 |
| 停止点 | 购买主链路任一红 → 整页三件套 `git checkout` 回退，不影响其他批次 |
| 回填 | PRD TIC-004/006/007 勾销、`ROADMAP-AND-STATUS §三` |

### 批次 4 · 票种角标补全（A4）

| 项 | 内容 |
|---|---|
| 目标 | 四态角标与竞品对齐，修正「停售误显示为暂未开售」 |
| 依赖 | 批次 0（阈值参数登记） |
| 文件 | `pages/event/detail.js`（`disabledReason` 计算处，L389-400）+ `.wxml/.wxss` 角标；backend **零改动**（`TicketTypeVo` 已含 `availableStock/totalStock/saleStartTime/saleEndTime`） |
| 动作 | ① 三分支文案：`已售罄`（soldOut）/ `已截售`（`saleEndTime` 已过）/ `暂未开售`（`saleStartTime` 未到）；② 「即将售罄」角标：`totalStock>0 && availableStock/totalStock ≤ 阈值`（参数取 §10.1 登记值，建议 10%）；③ 优先级：售罄 > 已截售 > 即将售罄 > 剩余张数 |
| 验收 | 造三张票（剩少量 / 停售窗口 / 未开售）各 1 张开发者工具证据；加购/下单拦截行为仍正确（不因展示改动放行） |
| 停止点 | 阈值未登记者先停（不得硬编码魔法数） |
| 回填 | `ROADMAP-AND-STATUS §三` |

### 批次 5 · 兑换记录（A6）

| 项 | 内容 |
|---|---|
| 目标 | C 端可查本人兑换历史（对齐 IMG_0323） |
| 依赖 | 批次 0（契约编号先登记） |
| 文件 | 后端：`CouponController` 加 `GET /api/redeem/records`（登录 + 只查本人，`redeem_code.used_user_id`）+ 领域查询；前端：`pages/redeem/index` 加「兑换记录」入口、新页 `pages/redeem/records`（四件套 + `app.json` 登记 + skeleton/list-footer/empty-state 规范） |
| 动作 | ① 返回字段：批次名/券名快照/兑换时间/状态（code 建议脱敏后 4 位，见 §五）；② 分页 + 空态「暂无兑换记录」；③ 探明：管理端「兑换码导出」不受影响 |
| 验收 | 兑换 1 笔 → 记录可见且字段与 `redeem_code` 一致；空态；分页；契约编号与实现一致 |
| 停止点 | 未登记契约编号就开工 → 回批次 0 补登记 |
| 回填 | API-CONTRACTS §6、PRD ME-011、`ROADMAP-AND-STATUS §三` |

### 批次 6 · 转让页「使用说明」（A7）

| 项 | 内容 |
|---|---|
| 目标 | 补齐防交易纠纷/防诈骗提示（对齐 IMG_0324 六条形态） |
| 依赖 | 无 |
| 文件 | `pages/transfer/index.wxml/.wxss`（页面底部说明卡） |
| 动作 | 按**项目自身规则**改写六条：仅票券可转让·通行证不可 / 领取成功即原票失效、新票归领取人 / 转让码 = 唯一凭证须保密 / 有效期 24 小时（`transfer.expire_hours`）· 每张票仅可转让 1 次（`transfer.max_times`）/ 平台不参与线下交易、不代为退款与担保 / 谨防「帮忙转让·高价收票」诈骗 |
| 验收 | 真机截图；与 `BR-MSG-010/011` 与转让参数 grep 对拍无冲突 |
| 停止点 | 文案与规则冲突 → 停等修正（文案不得扩大或缩小规则） |
| 回填 | PRD ME-012、`ROADMAP-AND-STATUS §三` |

### 批次 7 · 购买须知 / 退款规则入口（A5）

| 项 | 内容 |
|---|---|
| 目标 | 结算环节把「购票须知 + 退款规则」讲清楚（**不改「申请制退票」决策**） |
| 依赖 | 批次 0（`agreement.refund` 是否随批次登记，见 §五） |
| 文件 | 种子：`V1__baseline.sql` 的 `cms_config` 新增 `agreement.refund`（口径 = Q7：仅申请不直退 / 两级审批 / 手续费 0 / 截止活动开始前 24h / 原路退回），并入基线 + `reinit-db.ps1` 重建；前端：结算/确认弹层加两行链接——「查看购买须知」（渲染当前票种 `purchaseNotice` / 活动 `ruleTips`）、「查看退款规则」（按 key 渲染 `agreement.refund`，复用 `GET /api/cms/agreement`，免登白名单已含） |
| 动作 | ① 管理端 CMS 协议页无需改（按 key 列出即可见到新行）；② 票种「条件退款」标识：按 §五拍板执行（建议 v1 不做，只留两入口） |
| 验收 | 两链接可用；退款规则文案与 Q7 逐条一致；未登录路径可见性正确 |
| 停止点 | 规则文案未经运营确认 → 停（不得自编规则文案） |
| 回填 | PRD ME-013/Q7 引用、`ROADMAP-AND-STATUS §三` |

### 批次 8（可选 · 待拍板）· 票种分组展示（A3a）

| 项 | 内容 |
|---|---|
| 目标 | 选票区按分组（如「漫展门票 / 专场票」）分节展示；**合作售票/限定购买不在本批次**（§1.2 待裁决） |
| 依赖 | 用户拍板「做不做」 |
| 文件 | DDL：`ticket_type` 新增 `group_name VARCHAR(32) NULL`（NULL = 不分组，兼容存量；并入 V1 基线 + `reinit-db.ps1`，改后按 README 纪律 `mvn clean package`）；管理端 `views/event/edit` 票种表单加字段；C 端 `TicketTypeVo` 下发 `groupName` 并按组渲染分组标题；文档字段级回填 `ARCHITECTURE.md`/`DATA-MODEL.md` |
| 验收 | 配 2 组票 → C 端分组正确（组内按现有 `sort`）；存量 NULL 数据不崩；管理端可保存可回显 |
| 停止点 | Flyway 校验和/增量构建问题 → 按 `README.md` 迁移纪律处理（clean package + 重建库） |
| 回填 | ARCHITECTURE/DATA-MODEL 字段、PRD（如需条目）、`ROADMAP-AND-STATUS §三` |

---

## 四、顺序红线（不可违反）

1. **批次 0 先行**：契约字段/错误码/新端点/参数未登记，对应批次不得开工（防「文档滞后于代码」的既有教训）。
2. **A1 链不可反**：批次 1（后端）→ 批次 2（前端）；券结束并发/回滚未验收通过，不做前端选券。
3. 批次 2~7 相互独立，可按 ROI 穿插，但**每批独立关闭**（各自附证据），不合并验收。
4. **mock 回收纪律照旧**：本路线图新增/改动的 C 端域（coupon、redeem、transfer、event.detail）涉及 mock 分支时，遵循「该域页面真人走查后 → 再删 `mock.resolve`/fixtures」的既有顺序，禁止反向操作。
5. 每批验收必须附真实环境证据；无证据只能标 🟡，不计入可用完成度。

---

## 五、需用户拍板 / 外部依赖

| # | 事项 | 影响批次 | 建议默认（待拍板） |
|---|---|---|---|
| 1 | 退款成功后券是否退回 | 批次 1 | 建议：**退回未过期券 / 已过期置 EXPIRED**（与取消订单同口径） |
| 2 | 「即将售罄」阈值参数默认值 | 批次 4 | 建议：剩余占总库存 **≤10%** 且总库存 > 0 |
| 3 | 票种分组（A3a）做不做 | 批次 8 | 建议：**先不做**，等「合作售票」一并裁决 |
| 4 | 「条件退款」票种标识做不做 | 批次 7 | 建议：**v1 不做**（仅两入口；避免与「仅申请不直退」口径冲突） |
| 5 | 退款规则 / 使用说明文案 | 批次 6/7 | 运营/法务提供或确认（暂拟稿需过审） |
| 6 | 券「过期 Tab」口径 | 批次 2 | 建议：`USED/EXPIRED/VOIDED` 全列并置灰 + 状态文案（否则用户找不到已用券） |
| 7 | 兑换记录 code 是否脱敏 | 批次 5 | 建议：脱敏后 4 位 |
| 8 | 保证金/外部材料类依赖 | 全程 | **无新增**（本路线图不触支付/商户号链路） |

---

## 六、每批通用验收方法（沿用既有规范）

1. **管理端门禁**：`npm run gate:local` + `npm run build`（build 已含类型检查）。
2. **后端**：`mvn -o compile` 全模块；改过 common/domain 后**先刷新 m2 jar**（`ROADMAP-AND-STATUS §五` 既有坑）；`SERVER_PORT` 显式指定启动；验收用**临时超管账号**（验毕删除）。
3. **curl**：localhost 必须加 `--noproxy "*"`。
4. **小程序**：`node --check` 全量 + 静态自检；开发者工具真机留证；页面纪律红线复跑（`wx.request(` 0 命中 / 金额换算只在组件层 / `app.json` ↔ 磁盘双向零差异）。
5. **测试数据**：自建临时行跑链路，验毕按外键子表精确删除。
6. **回填**：每批完成即更新本文件状态 + `ROADMAP-AND-STATUS.md §三`（活文档）。

---

## 七、完成度预期（双口径）

> 本路线图**不做数字预测**（易变数字必须复测后落笔）。各批「完成」的判绿条件如下，达成即记可用完成度分子：

| 批次 | 判绿条件（可用完成度口径） |
|---|---|
| 0 | 4 份文档登记齐全、引用无死链 |
| 1 | curl 清单全绿（含并发/回滚） |
| 2 | 真机四步 + 金额一致性 |
| 3 | 三 Tab/横滑/价格区间证据 + 购买主链路回归全绿 |
| 4 | 四态角标证据 + 拦截行为不变 |
| 5 | 兑换记录真数据可见 + 分页/空态 |
| 6 | 真机截图 + 文案与规则对拍 |
| 7 | 两入口可用 + 文案过审 |
| 8 | 分组显示 + 存量兼容（若拍板做） |

---

## 八、变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| v1.0 | 2026-10-16 | 初版：基于 19 张竞品截图比对 + 三仓代码复验，登记 A1~A7 缺口与批次 0~8 施工计划 |
| v1.1 | 2026-10-16 | 批次 0 ✅ 完成（四份文档登记收口）；批次 1 🟡 代码完成（`mvn -o compile` BUILD SUCCESS），curl 真库验收清单待跑 |
