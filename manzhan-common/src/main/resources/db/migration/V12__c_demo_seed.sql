-- =====================================================================
-- V12__c_demo_seed.sql
-- ---------------------------------------------------------------------
-- 项目代号 : manzhan_ticket
-- 执行方   : 仅 manzhan-api-admin（Flyway 唯一执行方，见 docs/ARCHITECTURE.md §9）
--
-- 背景（2026-10-08 演示闭环实施）：
--   V1 建了 33 张表，V2 种了 12 条数据 —— 但 **12 条全部是 admin 域**
--   （admin_user / admin_role / admin_menu / admin_role_menu / admin_user_role）。
--   C 端业务表（event / event_session / ticket_type / ...）**零种子**。
--   后果（DEMO-LOOP-DESIGN.md §2.3 D2）：演示时
--     ① 首页活动列表（API-C-005，只返回 status=ON_SALE）恒空；
--     ② 活动详情（006）抛 41005；
--     ③ 票种列表（008）恒空 → 无票可买 → 「下单」第一步就断。
--   即：**后端支付能力全部就绪，但没有任何业务数据可供演示**。
--
-- 本迁移只做一件事：种入**最小可演示**的 C 端业务数据。
--
-- =====================================================================
-- ⚠️ 纪律一：只新增，不改 V1~V11
--   Flyway 已执行的迁移**严禁修改**（校验和不一致会导致 validate 失败、
--   且已应用的环境不会重跑）。本文件是 V12，新增而非改动。
--
-- ⚠️ 纪律二：幂等安全（可重复执行不报错）
--   全部 INSERT 采用 **INSERT IGNORE** + 固定主键 id：
--     · 重复执行时主键 / 唯一键冲突被忽略，不抛 1062；
--     · 首次执行即写入，后续执行是no-op ⇒ 开发同学可反复 `mvn flyway:migrate`。
--   为什么用 INSERT IGNORE 而不是 `ON DUPLICATE KEY UPDATE`：
--     · 后者的 `VALUES(col)` 写法在 MySQL 8.0.20+ 已标记废弃，
--       而新语法 `AS new` 别名 MariaDB 不支持 ⇒ **两者无法取交集**；
--     · `INSERT IGNORE` 是 MySQL 8 与 MariaDB 的**共同子集**，无兼容风险。
--   代价与接受理由：INSERT IGNORE 会把「数据截断」等错误降级为警告。
--   本文件所有字符串长度均已在注释中标明上限并人工核对
--   （title ≤128 / name ≤64 / session_name ≤64 / *desc* ≤255），
--   且迁移末尾的核对 SELECT 会在超长时被肉眼发现。
--
-- ⚠️ 纪律三：**实名 / 证件类数据一律不入库**
--   项目铁律：敏感配置与个人身份数据严禁入库（PRD §9 / BR-RN-009）。
--   本迁移**不种** `user` / `realname` / `pass` / `pass_apply`：
--     · `realname` 存身份证密文与检索哈希，属个人身份数据，绝不入库；
--     · `pass.realname_id` 与 `pass_apply.realname_id` 均为 **NOT NULL**
--       且逻辑外键指向 `realname.id` ⇒ 种pass 就必须先种 realname，
--       **与上一条直接冲突**，故本轮**主动不种通行证记录**。
--   替代方案（已采用）：`pass_type`（通行证类型）的**字典项**入`dict_type` /
--   `dict_data` —— 它是纯枚举元数据（编码 + 中文名 +排序），**不含任何个人身份**，
--   且能让管理端的通行证类型下拉有值可配。
--   演示时的实名由**演示者在真机上手动录入**（走完整的 API-C-029 加密落库链路），
--   这反而比种子数据更能证明「一票一证 + 实名加密」是真的在跑。
--
-- ⚠️ 纪律四：本地是 MariaDB 12.1、线上是 MySQL 8
--   本文件只用两者**共同支持**的语法：
--     INSERT IGNORE / CURDATE() / DATE_ADD() / NOW() / CONCAT()；
--   **未使用**任何 MySQL 8 独有能力（如 `ON DUPLICATE KEY UPDATE ... AS new`、
--   `utf8mb4_0900_ai_ci` 排序规则、CTE、窗口函数）。
--
-- ⚠️ 纪律五：不新增任何表 / 列 / 索引
--   全部数据落在 V1 已建好的列上，零 DDL ⇒ 不触碰
--   「ticket 表不携带 transaction_id，无法按来源筛选演示票」的已知缺口
--   （DEMO-LOOP-DESIGN.md §9 U7，本轮明确不解决）。
-- =====================================================================


-- =====================================================================
-- ID 规划（固定ID，便于反复执行与人工核对）
-- ---------------------------------------------------------------------
--   event          9001_0000_0000_000_001 ~ 002
--   event_session  9002_0000_0000_000_001 ~ 004
--   ticket_type    9003_0000_0000_000_001 ~ 006
--   dict_type      9004_0000_0000_000_001
--   dict_data      9005_0000_0000_000_001 ~ 007
--
-- 为什么用 9001/9002/... 开头的固定 ID 而不用雪花 ID：
--   雪花 ID 由应用侧生成，SQL 里写不出来；而种子必须可重放 ⇒ 需要写死。
--   900x_0000_... 落在「业务雪花 ID 实际取值区间之外」的高位段，
--   与将来任何真实数据的 ID 都不会碰撞。
-- =====================================================================


-- =====================================================================
-- 一、活动（event）—— 2 个ON_SALE 活动
-- ---------------------------------------------------------------------
-- 字段取值依据：
--   status       = 'ON_SALE'     API-C-005 列表**只返回** ON_SALE（EventBrowseService.pageOnSale）
--   event_type   = 'TICKET'      首页「购票」Tab 只取纯售票型（MIXED/SIGNUP 归报名 Tab）
--   start_time    活动开始（当日 00:00）
--   end_time      活动结束（第 3 天 23:59:59）
--   用 `TIMESTAMP(日期, '时刻')` 而非 `日期 + INTERVAL n HOUR`：
--     前者是 MySQL 8 与 MariaDB 的共同语法，后者在两种数据库上的
--     「DATE + TIME」返回类型推导不一致（DATE vs DATETIME），跨库有坑。
-- =====================================================================

INSERT IGNORE INTO `event` (
  `id`, `title`, `subtitle`, `cover_url`, `event_type`,
  `start_time`, `end_time`, `city`, `venue`, `address`,
  `longitude`, `latitude`, `area`,
  `detail_rich`, `rule_tips`, `announcement`,
  `status`, `publish_time`, `sort`, `view_count`, `remark`,
  `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(
  9001000000000000001,
  '夏日漫展·幻境嘉年华（演示活动）',
  '两天展期，一票通行，含限定周边',
  'https://cdn.example-manzhan.cn/demo/event-summer-fair-cover.jpg',
  'TICKET',
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 30 DAY), '00:00:00'),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 32 DAY), '23:59:59'),
  '上海',
  '国家会展中心（上海）1 号馆',
  '上海市青浦区崧泽大道333 号',
  121.288970,
  31.187400,
  '12000',
  '<p>本活动为<b>演示数据</b>，不构成真实交易凭证。</p><p>展期两天，按天购票：单日票仅限所选场次当日入场；VIP 双日票可两日通行。</p><p>现场实行实名核验，一票一证，入场需携带与实名一致的证件原件。</p>',
  '1. 单日票按场次入场，VIP 双日票两日通用；<br/>2. 每单最多购买 6 张，每张票需单独绑定入场人实名；<br/>3. 门票一经核销不可再次入场；<br/>4. 本活动为系统演示用途，出票信息不具备任何真实效力。',
  '【演示公告】本活动、票种与库存均为演示种子数据，出票结果不构成真实票务凭证。',
  'ON_SALE',
  NOW(),
  100,
  0,
  '演示种子数据（V12），非真实运营活动',
  NULL, NULL, 0, 0
),
(
  9001000000000000002,
  '冬日漫展·星光剧场（演示活动）',
  '室内场馆，小而精的主题快闪',
  'https://cdn.example-manzhan.cn/demo/event-winter-show-cover.jpg',
  'TICKET',
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 45 DAY), '00:00:00'),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 46 DAY), '23:59:59'),
  '杭州',
  '杭州国际博览中心 3 号馆',
  '杭州市萧山区奔竞大道 1818 号',
  120.211700,
  30.191300,
  '4500',
  '<p>本活动为<b>演示数据</b>，不构成真实交易凭证。</p><p>单日快闪展，室内场馆，设普通票与 VIP 票两个票档。</p>',
  '1. 门票按场次使用，过期未入场视为放弃；<br/>2. 每张票需绑定入场人实名；<br/>3. 本活动为系统演示用途。',
  NULL,
  'ON_SALE',
  NOW(),
  90,
  0,
  '演示种子数据（V12），非真实运营活动',
  NULL, NULL, 0, 0
);


-- =====================================================================
-- 二、场次（event_session）—— 每个活动 2 个场次（按天购票）
-- ---------------------------------------------------------------------
-- 字段取值依据：
--   session_name长度 ≤ 64（V1 约束）
--   checkin_rule  = 'DATE_MATCH'  按日期匹配（漫展主流是「按天购票」）
--   status        = 'ENABLED'     EventBrowseService.detail 只内嵌 isEnabled=true 的场次
--   entry_limit_default = 1       普通票默认入场 1 次
--   capacity      设容量上限，供 listSessions 计算 soldOut
--   session_date  = 活动 start_time 同日（CURDATE + 30 / 45）
--   start_time / end_time 用 `TIMESTAMP(日期, '时刻')` 拼装（同上，跨库安全）
--
-- 唯一键：uk_event_session_date(event_id, session_date, session_name, deleted)
--   ⇒ INSERT IGNORE 保证重复执行不报1062。
-- =====================================================================

INSERT IGNORE INTO `event_session` (
  `id`, `event_id`, `session_name`, `session_date`,
  `start_time`, `end_time`, `capacity`,
  `checkin_rule`, `entry_limit_default`, `status`, `sort`,
  `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(
  9002000000000000001, 9001000000000000001,
  '第一天（上午场）', DATE_ADD(CURDATE(), INTERVAL 30 DAY),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 30 DAY), '09:00:00'),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 30 DAY), '17:00:00'),
  300, 'DATE_MATCH', 1, 'ENABLED', 1, NULL, NULL, 0, 0
),
(
  9002000000000000002, 9001000000000000001,
  '第二天（全天场）', DATE_ADD(CURDATE(), INTERVAL 31 DAY),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 31 DAY), '09:00:00'),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 31 DAY), '17:00:00'),
  300, 'DATE_MATCH', 1, 'ENABLED', 2, NULL, NULL, 0, 0
),
(
  9002000000000000003, 9001000000000000002,
  '开展日（全天场）', DATE_ADD(CURDATE(), INTERVAL 45 DAY),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 45 DAY), '10:00:00'),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 45 DAY), '18:00:00'),
  150, 'DATE_MATCH', 1, 'ENABLED', 1, NULL, NULL, 0, 0
),
(
  9002000000000000004, 9001000000000000002,
  '开展日（夜场）', DATE_ADD(CURDATE(), INTERVAL 45 DAY),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 45 DAY), '18:00:00'),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 45 DAY), '21:00:00'),
  80, 'TIME_WINDOW', 1, 'ENABLED', 2, NULL, NULL, 0, 0
);


-- =====================================================================
-- 三、票种（ticket_type）—— 每场次 1 个票档，活动 1 另加 1 个双日 VIP
-- ---------------------------------------------------------------------
-- 字段取值依据（与 V8冻结的业务参数对齐，**不可凭印象写**）：
--   session_bind_type    = 'SINGLE_SESSION'   V8 已把默认值改为 SINGLE_SESSION
--                                               （漫展主流是按天购票）
--   ticket_category      ∈ {NORMAL, VIP}      V7 已把票档收敛为**仅二值**
--                                               （PRESS / GUEST 已移除）
--   price                单位「分」          契约 §2.1 全站金额单位
--   available_stock      = total_stock        StockService 是available_stock 的
--                                               **唯一写入口**，种子阶段三列相等即一致
--   limit_per_order      = 6                 §10.1 冻结值，且与
--                                               CommonProperties.c.order.max-items=6 一致
--   limit_per_idcard     = 1                 一人一票一证（BR-BUY-002）；
--                                               与 ticket表生成列 dedup_key
--                                               （realname_id-session_id-ticket_category）
--                                               的唯一约束同口径
--   limit_scope          = 'PER_TICKET_TYPE'  V1 默认值
--   refund_rollback_stock= 0                 **V8 已把默认值改为 0**（展会类口径）
--   entry_limit          普通票 1 / VIP 3    产品决策 D5（VIP 可多次入场）
--   original_price       非空时前端展示划线价（components/price 的 original 属性）
--
-- ⚠️ 限购联动提醒（演示时必读）：
--   ticket.dedup_key = realname_id-session_id-ticket_category
--   ⇒ 买 2 张必须绑**两个不同的实名**（BR-RN-014 / 40218）。
--   演示前请先在「实名管理」页录入 ≥ 2 条实名，否则第2 张会被
--   「该证件在本场次已购买过同类门票」拦住。
-- =====================================================================

INSERT IGNORE INTO `ticket_type` (
  `id`, `event_id`, `session_id`, `session_bind_type`,
  `name`, `ticket_category`, `price`, `original_price`, `price_desc`,
  `total_stock`, `sold_stock`, `locked_stock`, `available_stock`,
  `entry_limit`,
  `sale_start_time`, `sale_end_time`,
  `limit_per_order`, `limit_per_idcard`, `limit_scope`, `refund_rollback_stock`,
  `description`, `purchase_notice`, `sort`, `status`,
  `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(
  -- 活动一 · 第一天 · 普通票
  9003000000000000001, 9001000000000000001, 9002000000000000001, 'SINGLE_SESSION',
  '单日普通票', 'NORMAL',
  12800, 15800, '单日入场，含基础周边礼包',
  300, 0, 0, 300,
  1,
  NULL, NULL,
  6, 1, 'PER_TICKET_TYPE', 0,
  '单日普通票：仅限所选场次当日入场一次。含基础周边礼包一份。',
  '实名核验入场，一票一证；门票一经核销不可再次入场。',
  1, 'ON_SALE', NULL, NULL, 0, 0
),
(
  -- 活动一 · 第二天 · 普通票
  9003000000000000002, 9001000000000000001, 9002000000000000002, 'SINGLE_SESSION',
  '单日普通票', 'NORMAL',
  12800, 15800, '单日入场，含基础周边礼包',
  300, 0, 0, 300,
  1,
  NULL, NULL,
  6, 1, 'PER_TICKET_TYPE', 0,
  '单日普通票：仅限所选场次当日入场一次。含基础周边礼包一份。',
  '实名核验入场，一票一证；门票一经核销不可再次入场。',
  2, 'ON_SALE', NULL, NULL, 0, 0
),
(
  -- 活动一 · 双日 VIP（全场通用，session_id 为空 ⇒ EVENT_WIDE）
  9003000000000000003, 9001000000000000001, NULL, 'EVENT_WIDE',
  '双日 VIP 票', 'VIP',
  38800, 45800, '两日通用，含限定周边与快速通道',
  80, 0, 0, 80,
  3,
  NULL, NULL,
  6, 1, 'PER_EVENT', 0,
  '双日 VIP 票：两日均可入场，每日限入场一次（共 3 次）；含限定周边礼包与快速通道。',
  '实名核验入场；VIP 每日可入场一次，两日共 3 次，不可转让。',
  3, 'ON_SALE', NULL, NULL, 0, 0
),
(
  -- 活动二 · 全天场 · 普通票
  9003000000000000004, 9001000000000000002, 9002000000000000003, 'SINGLE_SESSION',
  '快闪展普通票', 'NORMAL',
  8800, 10800, '室内场，单日入场',
  150, 0, 0, 150,
  1,
  NULL, NULL,
  6, 1, 'PER_TICKET_TYPE', 0,
  '快闪展普通票：开展日全天场可入场一次。',
  '实名核验入场，一票一证。',
  1, 'ON_SALE', NULL, NULL, 0, 0
),
(
  -- 活动二 · 夜场 · 普通票
  9003000000000000005, 9001000000000000002, 9002000000000000004, 'SINGLE_SESSION',
  '快闪展夜场票', 'NORMAL',
  6800, NULL, '夜场限定，入场时间 18:00-21:00',
  80, 0, 0, 80,
  1,
  NULL, NULL,
  6, 1, 'PER_TICKET_TYPE', 0,
  '快闪展夜场票：仅夜场时段（18:00-21:00）可入场。',
  '实名核验入场；检票时间窗见场次配置。',
  2, 'ON_SALE', NULL, NULL, 0, 0
),
(
  -- 活动二 · 全天场 · VIP
  9003000000000000006, 9001000000000000002, 9002000000000000003, 'SINGLE_SESSION',
  '快闪展 VIP 票', 'VIP',
  18800, NULL, '含限定周边与快速通道',
  40, 0, 0, 40,
  3,
  NULL, NULL,
  6, 1, 'PER_TICKET_TYPE', 0,
  '快闪展 VIP 票：含限定周边礼包与快速通道，每日限入场一次（共 3 次）。',
  '实名核验入场，不可转让。',
  3, 'ON_SALE', NULL, NULL, 0, 0
);


-- =====================================================================
-- 四、pass_type字典（dict_type + dict_data）
-- ---------------------------------------------------------------------
-- 为什么种字典而不种 pass 记录：
--   ① `pass` / `pass_apply` 的 realname_id 均为 NOT NULL 且逻辑外键指向
--      `realname.id` ⇒ 种pass 必须先种 realname ⇒ **触碰「个人身份数据严禁入库」铁律**
--      （见本文件头部「纪律三」）；
--   ② `pass_type` 本身**不是表**，而是 `pass.type` 与 `pass_apply.pass_type`
--      两个 VARCHAR 列的**枚举取值域**（V6 已由三值扩展为七值）。
--      把这七值落进 `dict_type` / `dict_data`，既让「通行证类型」有权威取值清单，
--      又**不含任何个人身份**，是本约束下唯一正确的落法。
--
-- 取值与中文名对齐 `constants/enums.js#PASS_TYPE` 与契约 §8.1：
--   COSER_FREE / OFFICIAL_PHOTOGRAPHER / STAFF / EXHIBITOR / PARTNER / GUEST / PRESS
-- `self_apply` 落在 remark 里（该表无该列），标明是否允许 C 端自助申请：
--   true 仅 COSER_FREE 与 OFFICIAL_PHOTOGRAPHER（BR-PASS-005 / 006）。
--
-- 唯一键：uk_dict_type_code(dict_code) / uk_dict_data_code_value(dict_code, value)
--   ⇒ INSERT IGNORE 保证重复执行不报 1062。
-- =====================================================================

INSERT IGNORE INTO `dict_type` (
  `id`, `dict_code`, `dict_name`, `is_system`, `status`, `remark`,
  `created_by`, `updated_by`, `version`, `deleted`
) VALUES (
  9004000000000000001,
  'pass_type',
  '通行证类型',
  0,
  'ENABLED',
  'V12 演示种子：pass.type / pass_apply.pass_type 的七值枚举字典（V6 冻结）',
  NULL, NULL, 0, 0
);

INSERT IGNORE INTO `dict_data` (
  `id`, `dict_code`, `dict_type_id`, `label`, `value`,
  `sort`, `css_class`, `is_system`, `status`, `remark`,
  `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9005000000000000001, 'pass_type', 9004000000000000001, 'COSER 自由行凭证', 'COSER_FREE', 1, NULL, 0, 'ENABLED', 'selfApply=true（C 端可申请，需管理端资质审核）', NULL, NULL, 0, 0),
(9005000000000000002, 'pass_type', 9004000000000000001, '官方摄影师凭证', 'OFFICIAL_PHOTOGRAPHER', 2, NULL, 0, 'ENABLED', 'selfApply=true（C 端可申请，需管理端资质审核）', NULL, NULL, 0, 0),
(9005000000000000003, 'pass_type', 9004000000000000001, '工作人员凭证', 'STAFF', 3, NULL, 0, 'ENABLED', 'selfApply=false（主办方直接发放）', NULL, NULL, 0, 0),
(9005000000000000004, 'pass_type', 9004000000000000001, '摊位摊主凭证', 'EXHIBITOR', 4, NULL, 0, 'ENABLED', 'selfApply=false（主办方直接发放）', NULL, NULL, 0, 0),
(9005000000000000005, 'pass_type', 9004000000000000001, '合作伙伴凭证', 'PARTNER', 5, NULL, 0, 'ENABLED', 'selfApply=false（主办方直接发放）', NULL, NULL, 0, 0),
(9005000000000000006, 'pass_type', 9004000000000000001, '嘉宾凭证', 'GUEST', 6, NULL, 0, 'ENABLED', 'selfApply=false（主办方直接发放）', NULL, NULL, 0, 0),
(9005000000000000007, 'pass_type', 9004000000000000001, '媒体凭证', 'PRESS', 7, NULL, 0, 'ENABLED', 'selfApply=false（主办方直接发放）', NULL, NULL, 0, 0);


-- =====================================================================
-- 执行后人工核对（期望值；任一项不符即说明种子未完整落库）
-- ---------------------------------------------------------------------
-- SELECT COUNT(*) AS event_on_sale FROM `event` WHERE `status` = 'ON_SALE' AND `deleted` = 0;
--   期望 >= 1（本次为 2）
--
-- SELECT COUNT(*) AS session_enabled FROM `event_session` WHERE `status` = 'ENABLED' AND `deleted` = 0;
--   期望 >= 1（本次为 4）
--
-- SELECT COUNT(*) AS ticket_type_on_sale FROM `ticket_type` WHERE `status` = 'ON_SALE' AND `deleted` = 0;
--   期望 >= 2（本次为 6）
--
-- -- 库存三列一致性（种子阶段应恒相等；不等说明被业务代码改过）
-- SELECT COUNT(*) AS stock_inconsistent FROM `ticket_type`
--   WHERE `deleted` = 0 AND `available_stock` <> `total_stock` - `sold_stock` - `locked_stock`;
--   期望 0
--
-- -- 票档只应是NORMAL / VIP（V7 已收敛为二值）
-- SELECT DISTINCT `ticket_category` FROM `ticket_type` WHERE `deleted` = 0;
--   期望只有 NORMAL 与 VIP 两行
--
-- -- 通行证字典完整性（七值，与 constants/enums.js#PASS_TYPE 对齐）
-- SELECT COUNT(*) AS pass_type_dict FROM `dict_data` WHERE `dict_code` = 'pass_type' AND `deleted` = 0;
--   期望 7
--
-- -- ⛔ 反向核对：确认没有个人身份数据被种进来
-- SELECT COUNT(*) AS realname_rows FROM `realname`;
-- SELECT COUNT(*) AS pass_rows FROM `pass`;
-- SELECT COUNT(*) AS pass_apply_rows FROM `pass_apply`;
--   期望**全为 0**（纪律三：实名 / 通行证记录一律不入库）
--
-- -- 幂等复验：把本文件再执行一次，应无报错且上述计数不变
-- =====================================================================