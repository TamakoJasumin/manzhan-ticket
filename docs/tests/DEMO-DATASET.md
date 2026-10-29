# 示例数据集说明（10–11 月 · 1 万用户）

> 生成器：`scripts/gen_demo_dataset.py`
> 一键脚本：`scripts/reseed_demo.ps1`
> 本文件是**数据的说明书**：规模、时间轴、账号、每个状态的样本在哪、怎么复现、怎么回滚。

---

## 1. 怎么用

```powershell
cd F:\ticket\manzhan-ticket

# 全量重建（清空 + 生成 + 导入 + 校验）—— 约 1 分钟
powershell -File scripts/reseed_demo.ps1

# 只生成不导入（产出唯一的填充 SQL：docs/tests/seed_demo_data.sql，可人工 review）
python scripts/gen_demo_dataset.py --scale 10000

# 只跑一致性校验
python scripts/gen_demo_dataset.py --verify

# 看各表行数
python scripts/gen_demo_dataset.py --stats

# 把「全状态样本」铺到你自己的微信账号（昵称或 user_id 都行）
python scripts/gen_demo_dataset.py --seed-me 风
```

脚本用 `C:/Users/Admin/.workbuddy/binaries/python/envs/default/Scripts/python.exe`
（需要 `cryptography`；不引入 pymysql —— 走「生成 SQL + mariadb CLI 导入」）。

### 仓库里的 SQL 只有两份

| 用途 | 文件 | 入 git？ |
|---|---|---|
| 初始化（建表 + 系统种子） | `manzhan-common/src/main/resources/db/migration/V1__baseline.sql` | ✅ |
| 填充（示例数据，约 31MB） | `docs/tests/seed_demo_data.sql` | ❌ 已 gitignore，随时可重生 |

手工导入填充数据：

```bash
mariadb -uroot -p --default-character-set=utf8mb4 manzhan_ticket < docs/tests/seed_demo_data.sql
# 然后清 Redis：biz:stock:ticket_type:*  c:cache:order:summary:*  c:cache:ticket:summary:*
```

---

## 2. 数据规模（scale = 10000）

| 表 | 行数 | 说明 |
|---|---:|---|
| `user` | 10 002 | 10 000 演示 + 2 个真实微信账号 |
| `realname` | 11 620 | 78% 已实名，35% 带一位同行人 |
| `event` / `event_session` / `ticket_type` | 10 / 29 / 24 | 五态活动 + 停用场次 + 售罄/待开售票档 |
| `ticket` | 10 082 | 六态全覆盖 |
| `order` / `order_item` | 5 283 / 7 019 | 六态全覆盖，转化率约 42% |
| `payment_record` | 5 283 | 含 PENDING / CLOSED / REFUNDED |
| `verify_record` | 5 910 | 今天 300+ 条，喂看板与值班台 |
| `refund_apply` | 741 | 七态全覆盖（含 FAILED 待人工） |
| `transfer_record` | 150 | 四态全覆盖 |
| `pass` / `pass_apply` | 309 / 200 | 八类通行证 / 四审核态 |
| `signup_item` / `signup_record` | 10 / 665 | 五项目态 / 四审核态 + 签到 |
| `volunteer_profile` / `volunteer_attendance` | 107 / 110 | 含老志愿者（≥3 次）与 1 个拉黑 |
| `message` / `message_report` | 800 / 64 | 四态 + 敏感词三策略 + 举报三态 |
| `coupon` / `coupon_grant` / `redeem_code` | 6 / 3 000 / 150 | 券四态 + 3 批次兑换码 |
| `admin_operation_log` / `admin_login_log` | 12 000 / 800 | 含 FAIL 与锁定 |
| `stock_adjust_log` | 6 337 | 七种 adjust_type 全覆盖 |

合计约 **6.6 万行**，SQL 分片 30 MB，库体积约 60–90 MB。

---

## 3. 时间轴（锚点 = 运行当天，整季随之滚动）

三段式，让「历史报表 / 今日看板 / 未来预售」同时有数据。

**档期是滚动的，不是写死的**：脚本契约是「锚点 = 运行当天」，活动日期按
「锚点 ± N 天」推算，任何一天重建都有「今天正在进行的活动」——否则
「今天必须有启用场次」这条校验必然失败，值班台/看板当天就没数据了。

节庆活动（万圣夜 / 双十一 / 国庆）是例外：它们**锁定真实节日日期**
（10-31 / 11-11 / 10-01），否则会出现「双十一办在 11 月 3 日」这种自相矛盾。
标题里的季节词与月份词也一律由算出来的日期生成（「秋日漫游」在冬天自动变「冬日漫游」）。

以锚点 = 2026-10-29 为例：

| 阶段 | 日期 | 活动 |
|---|---|---|
| 已结束 | 10-01 ~ 10-18 | 国庆 · 南宁动漫游戏展（10-01~03）、南宁秋日漫游·前夜祭（10-11~12）、南宁校园联动展（10-16~17，已下架）、南宁快闪市集（10-17~18，纯报名） |
| **进行中** | **10-27 ~ 10-29** | **南宁秋日漫游 · ACG 嘉年华**（今天有场次：当日订单 200+、已核销 500+） |
| 在售/待审 | 10-31 ~ 11-29 | 万圣夜 Cosplay 狂欢夜（10-31~11-01）、双十一壮乡国风动漫节（11-11~12）、冬日星轨同人志展（11-21~22）、新番预热场（11-28~29，待审核）、十一月南宁动漫周（11-07~08，草稿） |

### 3.1 场馆与地理口径（南宁本地）

10 个活动分布在 **8 个南宁真实场馆**，坐标取自腾讯位置服务 POI（非编造），
`manzhan.map.default-region` 同步锁定为「南宁」：

| 场馆 | 地址 | 经纬度 | 交通 |
|---|---|---|---|
| 南宁国际会展中心 B 区 | 青秀区民族大道 106 号 | 108.379797, 22.808795 | 地铁 1 号线会展中心站 |
| 南宁会展动漫城 | 会展中心 A 区负一层 | 108.382629, 22.812426 | 地铁 1 号线会展中心站 B 口 |
| 百益上河城 | 江南区亭洪路 45 号 | 108.305896, 22.78737 | 地铁 2 号线亭洪路站 |
| 凤岭万达广场 | 青秀区高坡岭路 3 号 | 108.427044, 22.817906 | 地铁 1 号线百花岭站 |
| 水明漾宴会中心 | 西乡塘区安武大道 2 号 | 108.338338, 22.87719 | 地铁 3 号线邕武路站 A 口 |
| 广西体育中心 | 良庆区五象大道 669 号 | 108.393611, 22.759818 | 地铁 4 号线良庆大桥南站 |
| 广西文化艺术中心 | 良庆区龙堤路 12 号 | 108.369381, 22.776993 | 地铁 3 号线总部基地站 |
| 南宁天禧万瑾酒店 | 兴宁区厢竹大道 65 号 | 108.367421, 22.855514 | 地铁 3 号线长堽路站 |

演示用户的身份证行政区划码取广西（`4501xx` 为主），与本地票务画像一致。

- **注册与下单最晚到今天** —— 未来日期不产生订单，这是真实行为，不是缺失。
- **注册窗口 = 锚点前 45 天** —— 订单必须晚于注册，而最早一场活动开售在锚点前
  约 50 天，窗口太窄会把那批订单整体丢弃（订单量掉到目标以下）。
- 少量注册/订单落在 9-28 ~ 9-30（预售期），使国庆展有正常的预售数据。

---

## 4. 账号

### 4.1 管理端（密码与 `admin` 相同）

| 账号 | 角色 | 用途 |
|---|---|---|
| `admin` | SUPER_ADMIN | 全部权限 |
| `operator` | OPERATOR | 运营：活动/订单/报名/留言/发券 |
| `verifier` | VERIFIER | 核销员：只能看自己的核销记录 |
| `auditor01` | AUDITOR | 审核员（报名/申证/实名审核） |
| `finance01` | FINANCE | 财务（退款复核/对账） |
| `viewer01` | VIEWER | 只读，用于权限验证 |

验证码走 Redis：`redis-cli GET admin:captcha:{uuid}`。

### 4.2 小程序

| 账号 | user_id | 状态 |
|---|---|---|
| 风 | `2110996857801744386` | 已铺「全状态样本」（见 §5） |
| 秋山澪 | `2110995294366539777` | 同上 |

> 这两个是**真实微信 openid**，重建后依然保留，重新登录不会变成空账号。

---

## 5. 每个状态的样本在哪（`--seed-me` 之后）

```sql
-- 换成你自己的 user_id
SET @u := 2110996857801744386;

SELECT status, COUNT(*) FROM `order`          WHERE user_id = @u GROUP BY status;  -- 六态齐全
SELECT status, COUNT(*) FROM ticket           WHERE user_id = @u GROUP BY status;  -- UNUSED/USED/EXPIRED/VOIDED/TRANSFERRING
SELECT status, COUNT(*) FROM refund_apply     WHERE user_id = @u GROUP BY status;  -- APPLIED/FAILED/REFUNDED
SELECT status, COUNT(*) FROM transfer_record  WHERE from_user_id = @u GROUP BY status; -- PENDING/CLAIMED
SELECT `type`, status FROM pass               WHERE user_id = @u;   -- COSER_FREE / STAFF / VOLUNTEER
SELECT pass_type, audit_status FROM pass_apply WHERE user_id = @u;  -- APPROVED / PENDING / RETURNED
SELECT status, checked_in FROM signup_record  WHERE user_id = @u;
SELECT status, COUNT(*) FROM coupon_grant     WHERE user_id = @u GROUP BY status;
```

`TRANSFERRED` 那张票**不属于你**（已转出给受让方），这是正确语义，不是缺数据。

---

## 6. 全局样本（不用登录也能在管理端看到）

```sql
-- 待办类：管理端 / 安卓值班台的待办徽标靠这些
SELECT '退款待初审' k, COUNT(*) v FROM refund_apply WHERE status = 'APPLIED'
UNION ALL SELECT '退款待复核', COUNT(*) FROM refund_apply WHERE status = 'FIRST_APPROVED'
UNION ALL SELECT '退款失败待人工', COUNT(*) FROM refund_apply WHERE status = 'FAILED'
UNION ALL SELECT '报名待审', COUNT(*) FROM signup_record WHERE status = 'PENDING'
UNION ALL SELECT '留言待审', COUNT(*) FROM message WHERE status = 'PENDING'
UNION ALL SELECT '申证待审', COUNT(*) FROM pass_apply WHERE audit_status = 'PENDING'
UNION ALL SELECT '撤销申请待审', COUNT(*) FROM verify_revoke_apply WHERE audit_status = 'PENDING';

-- 今天的现场数据（看板 / 值班台 / 核销记录）
SELECT COUNT(*) FROM `order` WHERE DATE(created_at) = CURDATE();
SELECT COUNT(*) FROM verify_record WHERE DATE(verify_time) = CURDATE();
SELECT * FROM event_session WHERE session_date = CURDATE() AND status = 'ENABLED';

-- 活动五态 / 票档四态
SELECT status, COUNT(*) FROM event GROUP BY status;
SELECT status, COUNT(*) FROM ticket_type GROUP BY status;
```

---

## 7. 稳定性：定时任务会改哪些状态

`manzhan.job.enabled` 在 `application-shared.yml` 里**默认 false**（本地不注册任务），
所以数据不会自己流转。开启任务后请注意：

| 任务 | 影响 | 生成器已做的规避 |
|---|---|---|
| `ticket-expire` | UNUSED 且 `expire_time < now` → EXPIRED | 所有 UNUSED 票的有效期都 ≥ 今天+30 天 |
| `order-timeout-close` | PENDING_PAY 超时 → CLOSED | 60% 的待支付单 `expire_time = 今天+7 天` |
| `transfer-expire` | PENDING 转让超时 → EXPIRED | PENDING 转让 `expire_time = 今天+5 天` |
| `signup-item-close` | SIGNING 且截止 → CLOSED | 所有 SIGNING 项目截止 ≥ 今天+3 天 |
| `refund-retry` | REFUNDING → REFUNDED/FAILED | `retry_count=0`，保留 1 条会流转的样本 |

灌数后清一次 Redis 缓存（`reseed_demo.ps1` 已含）：

```
biz:stock:ticket_type:*     库存余量缓存
c:cache:order:summary:*     用户订单角标
c:cache:ticket:summary:*    用户票券角标
```

---

## 8. 一致性校验（42 项，必须全绿）

`python scripts/gen_demo_dataset.py --verify`，覆盖：

- 库存恒等 `total = sold + locked + available`、不得为负
- 订单金额 / 明细 / 票数三者一致；未支付订单无票
- `ticket.used_count` 与有效核销记录数一致；`USED` 必须用尽入场次数、`UNUSED` 必须未用尽
- 一证一票（`uk_ticket_identity`）由生成器维护占用集合保证
- 退款七态字段完整性（`REFUNDED` 必有 `refund_time` / `wx_refund_id`；`FAILED` 必有 `fail_reason`）
- 券发放数 / 使用数、报名已通过数、留言举报数、志愿者出勤数与流水一致
- 通行证八类全覆盖、申证通过必须有证、实体证编号不重复
- 活动五态、今天必须有启用场次、场次售票不超容量

---

## 9. 已删除的旧脚本（2026-10-23 清理）

仓库整理后 SQL 只剩「初始化 + 填充」两份，下列旧文件**已从工作区删除**
（都仍在 git 历史里，需要时 `git checkout <commit> -- <path>` 可取回）：

| 文件 | 原用途 | 为什么删 |
|---|---|---|
| `docs/tests/seed.sql` | 旧演示种子（`90xx` 号段、20 个 `oDEMOmanzhan_*` 账号） | 依赖的活动已不存在，且与新数据集号段冲突 |
| `docs/tests/seed-extra.sql` | 志愿者/文件台账补充种子 | 同上 |
| `docs/tests/seed-user-<id>.sql` | 单账号状态克隆 | 被 `--seed-me` 取代 |
| `scripts/seed_user_demo.py` | 上述克隆脚本的生成器 | 同上 |
| `docs/tests/gen/`（38 个分片） | 分表 SQL 中间物 | 已改为输出单一 `seed_demo_data.sql`，分片只写 `.verify-tmp/gen/`（gitignore） |

新数据集号段：主集 `3001–3099 × 1e15`，`--seed-me` 按账号分块 `5e18 + (uid % 10000) × 1e12`。

---

## 10. 回滚

| 场景 | 做法 |
|---|---|
| 只撤 `--seed-me` | 删该账号号段 `id BETWEEN 5e18+(uid%10000)*1e12 AND +1e12` 的业务行（**不要**删 `realname`，那是账号的实名）；或直接对该账号再跑一次 `--seed-me`（自带幂等清理） |
| 全部撤回 | 直接重跑 `scripts/reseed_demo.ps1`（自带 `--reset`） |
| 回到重建前的库 | 恢复最近一次备份：`.verify-tmp/backup-before-reseed-*.sql`（`reseed_demo.ps1` 每次运行都会生成一份，仅保留最新）；或 `reinit-db.ps1` 重建基线（注意：会打回超管密码并置 `need_change_pwd=1`） |

---

## 11. 已知取舍

1. **封面图复用**：10 个活动共用 6 张现有封面（`uploads/202610/`），未新出图。
   换主题封面走管理端「活动编辑 → 封面上传」即可。
2. **头像**：60% 用户 `avatar_url = NULL`（微信真实常态），其余复用 20 张头像池。
3. **订单量 5 283** 略低于设计值 6 000 —— 约 12% 的组合因「下单时间早于该用户注册时间」
   被丢弃（宁可少几条也不造出「先下单后注册」的假数据）。
4. **`TRANSFERRED` 票会换持有人**：转让领取后 `ticket.user_id` / `realname_id` 指向受让方，
   所以原持有人的「已转让」列表里看到的是一张不再属于自己的票 —— 与真实一致。
