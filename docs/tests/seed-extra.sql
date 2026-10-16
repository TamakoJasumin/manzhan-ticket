-- =====================================================================
-- 漫展票务系统 · 开发库补充种子脚本（docs/tests/seed-extra.sql）
-- =====================================================================
-- 定位：seed.sql 的**补充篇**。seed.sql 已覆盖 V1 主干（活动/订单/票券/
--   退款/报名/社区/营销/管理端）的五态六态；本文件补齐 seed.sql 之后
--   **新增能力（V2 志愿者 / V3 文件台账）** 与 **尚未落数据的状态枚举**，
--   使管理端与小程序每一个筛选器/状态标签都有可点数据。
--
-- 【三条纪律，与 seed.sql 完全一致】
--   1. 本文件是**独立开发种子脚本**，不是 Flyway 迁移。不进 db/migration，
--      不写 flyway_schema_history。手工执行：
--        mariadb --default-character-set=utf8mb4 -u root -p manzhan_ticket < docs/tests/seed-extra.sql
--   2. 涉及个人身份（realname 新增 3 条、volunteer_profile 姓名脱敏快照）：
--      **只允许用于本地演示库**，严禁进入 dev / remote / prod。
--      证件号均为虚构段号，姓名脱敏与密文均用 local profile 密钥现算。
--   3. 执行顺序：**先 seed.sql，后本文件**。
--      原因：本文件给志愿者报名项（signup_item）打 category=VOLUNTEER 标记、
--      并为 seed.sql 写入的报名/签到记录补出勤流水；反过来先跑本文件则
--      UPDATE 找不到目标行（不报错但静默无效）。
--      重跑建议：seed.sql 的 DELETE 段会连带清掉本文件用「同前缀高段位」
--      写入的行（见下 ID 规划），所以**重跑 seed.sql 后必须重跑本文件**。
--
-- 【覆盖范围】（与 seed.sql 互补，不重复其已有覆盖）
--   志愿者模块（V2，本文件主力）：
--     · signup_item.category=VOLUNTEER（4 项既有 + 新增 2 个往届志愿岗）
--     · volunteer_profile 7 份：ACTIVE 老志愿者×2（资格点亮）/ 新志愿者×4 /
--       BLACKLISTED 已拉黑×1（含黑名单原因）；含「出勤达标但违规熄灭」样本
--     · volunteer_attendance 15 条：CHECKIN_SELF / CHECKIN_MANUAL 双来源
--     · pass_apply VOLUNTEER 申证 5 条（PENDING/RETURNED/REJECTED/APPROVED×2）
--     · pass.type=VOLUNTEER 2 张（UNUSED 当届 + EXPIRED 往届，HMAC 真签名）
--   文件台账：file_object 14 条（avatar/signup/pass_apply/message/common/
--     admin-upload 六种 biz_type；含 ref_count=0 与逻辑删除样本）
--   枚举补齐：
--     · ticket.status=EXPIRED（+3 张，含对应已完成订单/流水）
--     · payment_record.status=FAIL（+1 笔，等待重试的待支付订单）
--     · ticket_type.limit_scope=PER_SESSION（+1 个票种）
--     · realname.id_type 补 TAIWAN_PASS / FOREIGNER_PERM / OTHER（+3 条）
--     · coupon.scope_type=TICKET_TYPE（+1 张券 +2 笔定向发放）
--     · export_task.export_type 补 SESSION / REDEEM_CODE（+2 条）
--     · banner.jump_type 补 URL / NONE（+2 条）
--     · cms_config.status=DISABLED（+1 条，验证不下发）
--     · message_report.reason_type=OTHER（+1 条）
--     · signup_material 补 material_type=OTHER 与 file_type=DOC/OTHER（+2 条）
--     · signup_record.notify_status=FAILED（并入新增往届记录）
--     · admin_user.status=LOCKED（+1 账号 + 1 条锁定登录日志）
--     · admin_operation_log 补「志愿者管理」模块（+3 条）
--
-- 【ID 段规划】
--   A. 复用 seed.sql 各表前缀 + 高位后缀（040~099 段），
--      好处：seed.sql 的 DELETE 段能一并清理本文件行（全量复位只需跑 seed.sql+本文件）；
--      9011 realname 037~039 / 9014 order 040~042 / 9015 order_item 040~042 /
--      9016 payment 040~042 / 9018 ticket 044~046 / 9020 pass_apply 009~013 /
--      9021 pass 011~012 / 9023 signup_item 008~009 / 9024 signup_record 032~037 /
--      9025 signup_material 016~017 / 9026 signup_checkin 015~020 /
--      9028 message_report 007 / 9029 admin_user 008 / 9030 op_log 025~028 /
--      9031 login_log 015 / 9033 export 007~008 / 9003 ticket_type 024 /
--      9006 banner 015~016 / 9034 coupon 006 / 9035 coupon_grant 016~017 /
--      9039 cms_config 012
--   B. 新增独立前缀（V2/V3 专属，seed.sql 不管这两张表）：
--      9043 volunteer_profile / 9044 volunteer_attendance / 9045 file_object
-- =====================================================================

SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 第 0 步：清理本文件历史数据（可反复执行）
-- ---------------------------------------------------------------------
DELETE FROM `volunteer_attendance` WHERE `id` BETWEEN 9044000000000000001 AND 9044000000000000099;
DELETE FROM `volunteer_profile`    WHERE `id` BETWEEN 9043000000000000001 AND 9043000000000000099;
DELETE FROM `file_object`          WHERE `id` BETWEEN 9045000000000000001 AND 9045000000000000099;
DELETE FROM `realname`             WHERE `id` BETWEEN 9011000000000000037 AND 9011000000000000049;
DELETE FROM `order_item`           WHERE `id` BETWEEN 9015000000000000040 AND 9015000000000000049;
DELETE FROM `ticket`               WHERE `id` BETWEEN 9018000000000000044 AND 9018000000000000049;
DELETE FROM `payment_record`       WHERE `id` BETWEEN 9016000000000000040 AND 9016000000000000049;
DELETE FROM `order`                WHERE `id` BETWEEN 9014000000000000040 AND 9014000000000000049;
DELETE FROM `pass`                 WHERE `id` BETWEEN 9021000000000000011 AND 9021000000000000020;
DELETE FROM `pass_apply`           WHERE `id` BETWEEN 9020000000000000009 AND 9020000000000000020;
DELETE FROM `signup_checkin`       WHERE `id` BETWEEN 9026000000000000015 AND 9026000000000000030;
DELETE FROM `signup_material`      WHERE `id` BETWEEN 9025000000000000016 AND 9025000000000000030;
DELETE FROM `signup_record`        WHERE `id` BETWEEN 9024000000000000032 AND 9024000000000000049;
DELETE FROM `signup_item`          WHERE `id` BETWEEN 9023000000000000008 AND 9023000000000000020;
DELETE FROM `message_report`       WHERE `id` BETWEEN 9028000000000000007 AND 9028000000000000020;
DELETE FROM `admin_operation_log`  WHERE `id` BETWEEN 9030000000000000025 AND 9030000000000000040;
DELETE FROM `admin_login_log`      WHERE `id` BETWEEN 9031000000000000015 AND 9031000000000000030;
DELETE FROM `admin_user`           WHERE `id` BETWEEN 9029000000000000008 AND 9029000000000000020;
DELETE FROM `export_task`          WHERE `id` BETWEEN 9033000000000000007 AND 9033000000000000020;
DELETE FROM `coupon_grant`         WHERE `id` BETWEEN 9035000000000000016 AND 9035000000000000030;
DELETE FROM `coupon`               WHERE `id` BETWEEN 9034000000000000006 AND 9034000000000000020;
DELETE FROM `cms_config`           WHERE `id` BETWEEN 9039000000000000012 AND 9039000000000000030;
DELETE FROM `banner`               WHERE `id` BETWEEN 9006000000000000015 AND 9006000000000000025;
DELETE FROM `ticket_type`          WHERE `id` BETWEEN 9003000000000000024 AND 9003000000000000030;


-- =====================================================================
-- 一、枚举/状态补齐
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1.1 ticket.status = EXPIRED（补齐 6 态中的缺口）
--   口径：EXPIRED 由 ticket-expire 定时任务把「UNUSED 且 expire_time 已过」
--   翻过来。这里直接落终态，expire_time 与场次结束时间一致（E10 第一天
--   18:00 / E11 跨年夜场 23:30），两单均 COMPLETED，票未被使用而自然过期。
--   dedup_key 置 NULL（EXPIRED 不占一证一票额度，与 VOIDED 同口径）。
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `order` (
  `id`, `order_no`, `user_id`, `event_id`,
  `total_amount`, `discount_amount`, `pay_amount`, `paid_amount`, `refunded_amount`,
  `item_count`, `ticket_count`, `status`, `pay_type`, `pay_time`, `expire_time`,
  `close_time`, `close_reason`, `finish_time`,
  `contact_name`, `contact_phone_mask`, `user_remark`, `admin_remark`, `source`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9014000000000000040, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 100 DAY), '%Y%m%d'), '71201105'),
 9010000000000000003, 9001000000000000018, 23600, 0, 23600, 23600, 0, 2, 2, 'COMPLETED', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 100 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 100 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, DATE_SUB(NOW(), INTERVAL 93 DAY), '江*野', '138****1003', '两天都去', NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 100 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9014000000000000041, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 130 DAY), '%Y%m%d'), '81302216'),
 9010000000000000005, 9001000000000000019, 15800, 0, 15800, 15800, 0, 1, 1, 'COMPLETED', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 130 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 130 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, DATE_SUB(NOW(), INTERVAL 125 DAY), '邵*川', '138****1005', '跨年场', NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 130 DAY), NOW(), 9010000000000000005, 9010000000000000005, 0, 0);

INSERT IGNORE INTO `order_item` (
  `id`, `order_id`, `order_no`, `user_id`, `event_id`, `session_id`, `ticket_type_id`,
  `ticket_type_name`, `session_name`, `ticket_category`,
  `unit_price`, `quantity`, `total_amount`, `ticket_count`, `refund_quantity`, `entry_limit_snapshot`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9015000000000000040, 9014000000000000040, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 100 DAY), '%Y%m%d'), '71201105'), 9010000000000000003, 9001000000000000018, 9002000000000000018, 9003000000000000019, '春日单日票', '第一天', 'NORMAL', 11800, 2, 23600, 2, 0, 1, DATE_SUB(NOW(), INTERVAL 100 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9015000000000000041, 9014000000000000041, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 130 DAY), '%Y%m%d'), '81302216'), 9010000000000000005, 9001000000000000019, 9002000000000000020, 9003000000000000021, '跨年场票', '跨年夜场', 'NORMAL', 15800, 1, 15800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 130 DAY), NOW(), 9010000000000000005, 9010000000000000005, 0, 0);

INSERT IGNORE INTO `payment_record` (
  `id`, `order_id`, `order_no`, `user_id`, `out_trade_no`, `transaction_id`,
  `amount`, `pay_type`, `status`, `trade_state`, `openid`, `bank_type`,
  `notify_id`, `callback_content`, `callback_time`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9016000000000000040, 9014000000000000040, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 100 DAY), '%Y%m%d'), '71201105'), 9010000000000000003, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 100 DAY), '%Y%m%d'), '71201105'), '42000DEMO712011050040', 23600, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001003', 'CFT', 'notify-demo-0040', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 100 DAY), DATE_SUB(NOW(), INTERVAL 100 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9016000000000000041, 9014000000000000041, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 130 DAY), '%Y%m%d'), '81302216'), 9010000000000000005, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 130 DAY), '%Y%m%d'), '81302216'), '42000DEMO813022160041', 15800, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001005', 'CFT', 'notify-demo-0041', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 130 DAY), DATE_SUB(NOW(), INTERVAL 130 DAY), NOW(), 9010000000000000005, 9010000000000000005, 0, 0);

-- 过期票（qr_token 为 local 盐真签名：v=1, k=TICKET, e=场次结束 epoch）
INSERT IGNORE INTO `ticket` (
  `id`, `ticket_no`, `qr_token`, `qr_version`,
  `user_id`, `order_id`, `order_item_id`, `event_id`, `session_id`, `ticket_type_id`,
  `ticket_type_name`, `session_name`, `ticket_category`,
  `realname_id`, `realname_mask`, `used_count`, `entry_limit`,
  `status`, `void_reason`, `void_admin_id`, `void_time`,
  `first_verify_time`, `used_at`, `expire_time`,
  `transfer_id`, `transfer_count`, `source`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9018000000000000044, 'TK20260708006001', 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDcwODAwNjAwMSIsImsiOiJUSUNLRVQiLCJlIjoxNzgzNjc3NjAwfQ.8zIm6KNWkAvAk-zmW_i1sPWWo7F0tKyhp-8sILuvn_0', 1,
 9010000000000000003, 9014000000000000040, 9015000000000000040, 9001000000000000018, 9002000000000000018, 9003000000000000019,
 '春日单日票', '第一天', 'NORMAL', 9011000000000000007, '江*野', 0, 1,
 'EXPIRED', NULL, NULL, NULL, NULL, NULL, '2026-07-10 18:00:00', NULL, 0, 'PURCHASE', '未使用，场次结束后由过期任务置 EXPIRED',
 DATE_SUB(NOW(), INTERVAL 100 DAY), NOW(), 9010000000000000003, NULL, 0, 0),
(9018000000000000045, 'TK20260708006002', 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDcwODAwNjAwMiIsImsiOiJUSUNLRVQiLCJlIjoxNzgzNjc3NjAwfQ.7baU5F5OjapXB1v-YkkbeQcb1uXyzUMYwGwl-B_R6ws', 1,
 9010000000000000003, 9014000000000000040, 9015000000000000040, 9001000000000000018, 9002000000000000018, 9003000000000000019,
 '春日单日票', '第一天', 'NORMAL', 9011000000000000008, '宋*', 0, 1,
 'EXPIRED', NULL, NULL, NULL, NULL, NULL, '2026-07-10 18:00:00', NULL, 0, 'PURCHASE', '未使用，场次结束后由过期任务置 EXPIRED',
 DATE_SUB(NOW(), INTERVAL 100 DAY), NOW(), 9010000000000000003, NULL, 0, 0),
(9018000000000000046, 'TK20260606006003', 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDYwNjAwNjAwMyIsImsiOiJUSUNLRVQiLCJlIjoxNzgwNzU5ODAwfQ.hNu1y0dQoSx8rzaRrLHLcLeLtS4AAlAYeCMsbrftVUw', 1,
 9010000000000000005, 9014000000000000041, 9015000000000000041, 9001000000000000019, 9002000000000000020, 9003000000000000021,
 '跨年场票', '跨年夜场', 'NORMAL', 9011000000000000013, '邵*川', 0, 1,
 'EXPIRED', NULL, NULL, NULL, NULL, NULL, '2026-06-06 23:30:00', NULL, 0, 'PURCHASE', '未使用，场次结束后由过期任务置 EXPIRED',
 DATE_SUB(NOW(), INTERVAL 130 DAY), NOW(), 9010000000000000005, NULL, 0, 0);


-- ---------------------------------------------------------------------
-- 1.2 payment_record.status = FAIL（「用户首次支付失败，等待重试」）
--   挂在新增 PENDING_PAY 订单 042 上：管理端订单详情「支付流水」区
--   因此能看到一条失败流水 + 订单仍处待支付（可重试）。
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `order` (
  `id`, `order_no`, `user_id`, `event_id`,
  `total_amount`, `discount_amount`, `pay_amount`, `paid_amount`, `refunded_amount`,
  `item_count`, `ticket_count`, `status`, `pay_type`, `pay_time`, `expire_time`,
  `close_time`, `close_reason`, `finish_time`,
  `contact_name`, `contact_phone_mask`, `user_remark`, `admin_remark`, `source`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9014000000000000042, CONCAT('MZ', DATE_FORMAT(NOW(), '%Y%m%d'), '91403327'),
 9010000000000000018, 9001000000000000011, 12800, 0, 12800, 0, 0, 1, 0, 'PENDING_PAY', 'WXPAY',
 NULL, DATE_ADD(NOW(), INTERVAL 10 MINUTE), NULL, NULL, NULL, '翟*冰', '138****1018',
 '首次微信支付失败（PAYERROR），等待用户重试', NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 4 MINUTE), NOW(), 9010000000000000018, 9010000000000000018, 0, 0);

INSERT IGNORE INTO `order_item` (
  `id`, `order_id`, `order_no`, `user_id`, `event_id`, `session_id`, `ticket_type_id`,
  `ticket_type_name`, `session_name`, `ticket_category`,
  `unit_price`, `quantity`, `total_amount`, `ticket_count`, `refund_quantity`, `entry_limit_snapshot`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9015000000000000042, 9014000000000000042, CONCAT('MZ', DATE_FORMAT(NOW(), '%Y%m%d'), '91403327'), 9010000000000000018, 9001000000000000011, 9002000000000000011, 9003000000000000011, '单日普通票', '第一天（上午场）', 'NORMAL', 12800, 1, 12800, 0, 0, 1, DATE_SUB(NOW(), INTERVAL 4 MINUTE), NOW(), 9010000000000000018, 9010000000000000018, 0, 0);

INSERT IGNORE INTO `payment_record` (
  `id`, `order_id`, `order_no`, `user_id`, `out_trade_no`, `transaction_id`,
  `amount`, `pay_type`, `status`, `trade_state`, `openid`, `bank_type`,
  `notify_id`, `callback_content`, `callback_time`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9016000000000000042, 9014000000000000042, CONCAT('MZ', DATE_FORMAT(NOW(), '%Y%m%d'), '91403327'), 9010000000000000018, CONCAT('MZ', DATE_FORMAT(NOW(), '%Y%m%d'), '91403327'), NULL, 12800, 'WXPAY', 'FAIL', 'PAYERROR', 'oDEMOmanzhan_99000001018', NULL, NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 3 MINUTE), NOW(), 9010000000000000018, 9010000000000000018, 0, 0);


-- ---------------------------------------------------------------------
-- 1.3 ticket_type.limit_scope = PER_SESSION（补齐三值口径）
--   双人同行票：限购按「场次」累计——同一证件在该场次下所有订单合并计数。
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `ticket_type` (
  `id`, `event_id`, `session_id`, `session_bind_type`,
  `name`, `ticket_category`, `price`, `original_price`, `price_desc`,
  `total_stock`, `sold_stock`, `locked_stock`, `available_stock`, `entry_limit`,
  `sale_start_time`, `sale_end_time`,
  `limit_per_order`, `limit_per_idcard`, `limit_per_user`, `limit_scope`, `refund_rollback_stock`,
  `description`, `purchase_notice`, `sort`, `status`,
  `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9003000000000000024, 9001000000000000011, 9002000000000000012, 'SINGLE_SESSION',
 '双人同行票', 'NORMAL', 24000, 28000, '次日双人套票，同进同出',
 80, 12, 0, 68, 1, NULL, NULL, 6, 1, NULL, 'PER_SESSION', 0,
 '次日双人套票：限第二天场次使用，一票两人同进，限购口径为「同场次累计」（PER_SESSION）。',
 '实名核验入场，一票两人需同时入场。', 6, 'ON_SALE', 1, 1, 0, 0);


-- ---------------------------------------------------------------------
-- 1.4 realname.id_type 补齐：TAIWAN_PASS / FOREIGNER_PERM / OTHER
--   密文用 local profile 的 aes-key 现算（管理端「查看明文」可解）。
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `realname` (
  `id`, `user_id`, `real_name_cipher`, `real_name_mask`,
  `id_type`, `id_card_cipher`, `id_card_hash`, `id_card_mask`,
  `verify_status`, `verify_channel`, `verify_time`, `is_default`, `last_used_at`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9011000000000000037, 9010000000000000014, 'j+d/3XNdQLT4KgfvuCrX4IZ4zHpw1ACT/K+m/oeOEIYmtMhz2Q==', '戚*山',
  'TAIWAN_PASS', 'iK8vThR9fZodWxlZ9dW1yJOJpYGcO/2PO1mSgxIVrg/Rcmwmclk=', 'eabde24ac4867165c3685f09be58c408bce35e9300c686fe3083c9b7b962ba18', 'T11***2344',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 46 DAY), 0, NULL,
  DATE_SUB(NOW(), INTERVAL 46 DAY), NOW(), 9010000000000000014, 9010000000000000014, 0, 0),
(9011000000000000038, 9010000000000000016, 'oyE+29oyfnZxIAL/R7IQELpTsQZCrFZU2A3gI13SYpj6+2L46Q==', '贺*亭',
  'FOREIGNER_PERM', '6Gkcuk+jjoyoZvA4tGX34n4quuyJ3OiJWIfumm2o/Lcv/qBPWJY=', '2c0678a82f45ea0955c1062d4d2e26f3763c5fd02fa7b3abf32fc0ca5b422101', 'F22***4455',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 44 DAY), 0, NULL,
  DATE_SUB(NOW(), INTERVAL 44 DAY), NOW(), 9010000000000000016, 9010000000000000016, 0, 0),
(9011000000000000039, 9010000000000000018, 'BmsVYvX1kQokiIGJdJ/7+tMTWn0alWTyJF3uy1yyoo9F1TA3hg==', '翟*冰',
  'OTHER', 'Eix16MAfp0uUSTbcZ2vMYCdxEMJWeq2Yv9xyvGXTkxykQA74cPM=', '623e5b4f449ad8fb265b4a45c45f98aa6880e74b359fe6d28473a37b165ad34d', 'O33***5566',
  'UNVERIFIED', NULL, NULL, 0, NULL,
  DATE_SUB(NOW(), INTERVAL 40 DAY), NOW(), 9010000000000000018, 9010000000000000018, 0, 0);


-- ---------------------------------------------------------------------
-- 1.5 coupon.scope_type = TICKET_TYPE（券范围三值补齐）
--   双日 VIP 专享立减 30 元：scope_ids 为票种 id（逗号分隔格式）。
--   issued_count=2 / used_count=0 与 coupon_grant 实际行数一致（断言 h）。
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `coupon` (
  `id`, `coupon_name`, `coupon_type`, `discount_amount`, `discount_rate`, `min_amount`, `max_discount`,
  `total_count`, `issued_count`, `used_count`, `per_limit`, `scope_type`, `scope_ids`,
  `valid_start_time`, `valid_end_time`, `status`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9034000000000000006, '双日 VIP 票专享立减 30 元', 'FULL_REDUCTION', 3000, NULL, 0, NULL,
 100, 2, 0, 1, 'TICKET_TYPE', '9003000000000000013',
 DATE_SUB(NOW(), INTERVAL 10 DAY), DATE_ADD(CURDATE(), INTERVAL 60 DAY), 'ENABLED',
 '仅限「双日 VIP 票」（票种 id 9003000000000000013）使用；TICKET_TYPE 范围演示',
 DATE_SUB(NOW(), INTERVAL 10 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0);

INSERT IGNORE INTO `coupon_grant` (
  `id`, `grant_no`, `coupon_id`, `coupon_name`, `user_id`, `batch_no`, `grant_type`, `grant_amount`,
  `status`, `grant_time`, `used_time`, `order_id`, `used_amount`, `operator_id`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9035000000000000016, 'G-TARGETED-9034000000000000006-9010000000000000001', 9034000000000000006, '双日 VIP 票专享立减 30 元', 9010000000000000001, NULL, 'TARGETED', 3000,
 'UNUSED', DATE_SUB(NOW(), INTERVAL 2 DAY), NULL, NULL, NULL, 9029000000000000003, '定向发放：VIP 购票回访', DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9035000000000000017, 'G-TARGETED-9034000000000000006-9010000000000000004', 9034000000000000006, '双日 VIP 票专享立减 30 元', 9010000000000000004, NULL, 'TARGETED', 3000,
 'UNUSED', DATE_SUB(NOW(), INTERVAL 2 DAY), NULL, NULL, NULL, 9029000000000000003, '定向发放：VIP 购票回访', DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0);


-- ---------------------------------------------------------------------
-- 1.6 export_task.export_type 补齐：SESSION / REDEEM_CODE
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `export_task` (
  `id`, `task_id`, `export_type`, `params`, `file_name`, `status`, `total_rows`,
  `file_path`, `error_msg`, `operator_id`, `operator_name`, `created_at`, `finished_at`
) VALUES
(9033000000000000007, 'EXP202610151200007', 'SESSION', '{"eventId":"9001000000000000011"}', '春日樱见-场次名单', 'SUCCESS', 2, 'uploads/exports/EXP202610151200007.csv', NULL, 9029000000000000001, '运营01', DATE_SUB(NOW(), INTERVAL 30 MINUTE), DATE_SUB(NOW(), INTERVAL 30 MINUTE)),
(9033000000000000008, 'EXP202610151205008', 'REDEEM_CODE', '{"batchNo":"RC20260930030813M4DP"}', '中秋预热-兑换码明细', 'SUCCESS', 8, 'uploads/exports/EXP202610151205008.csv', NULL, 9029000000000000003, '财务01', DATE_SUB(NOW(), INTERVAL 50 MINUTE), DATE_SUB(NOW(), INTERVAL 50 MINUTE));


-- ---------------------------------------------------------------------
-- 1.7 banner.jump_type 补齐：URL（外链）/ NONE（纯展示位）
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `banner` (
  `id`, `title`, `image_url`, `position`, `jump_type`, `jump_value`, `event_id`,
  `start_time`, `end_time`, `sort`, `status`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9006000000000000015, '平台活动精选（外链跳转演示）', '/demo/banner/summer.svg', 'HOME_TOP', 'URL', 'https://www.manzhan.example.com/featured/2026-spring.html', NULL,
 DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_ADD(CURDATE(), INTERVAL 30 DAY), 20, 'ONLINE', 9029000000000000001, 9029000000000000001, 0, 0),
(9006000000000000016, '春日樱见·入场核验须知（纯展示位）', '/demo/banner/verify-notice.svg', 'EVENT_DETAIL', 'NONE', NULL, 9001000000000000011,
 DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_ADD(CURDATE(), INTERVAL 70 DAY), 7, 'ONLINE', 9029000000000000001, 9029000000000000001, 0, 0);


-- ---------------------------------------------------------------------
-- 1.8 cms_config.status = DISABLED（验证 C 端不下发）
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `cms_config` (
  `id`, `config_key`, `config_name`, `config_group`, `content`, `content_type`,
  `version_no`, `effective_time`, `status`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9039000000000000012, 'page.springFestivalPreview', '春季活动预告（未发布）', 'PAGE',
 '<p>春季系列活动排期即将公布，敬请期待。</p>', 'RICH_TEXT', NULL, NULL, 'DISABLED',
 'DISABLED 状态验证：当日即使分组在白名单内，C 端也应过滤不下发',
 DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0);


-- ---------------------------------------------------------------------
-- 1.9 message_report.reason_type = OTHER
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `message_report` (
  `id`, `message_id`, `event_id`, `reporter_user_id`, `reason_type`, `reason`, `images`,
  `status`, `handler_id`, `handler_name`, `handle_time`, `handle_opinion`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9028000000000000007, 9027000000000000007, 9001000000000000011, 9010000000000000003, 'OTHER', '该留言引导关注外部公众号，疑似营销引流', NULL,
 'PENDING', NULL, NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0);


-- ---------------------------------------------------------------------
-- 1.10 signup_material 补齐 material_type=OTHER 与 file_type=DOC/OTHER
--   敏感材料 file_url 存**裸 objectKey**（V3 口径，FileReferenceChecker 精确匹配）。
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `signup_material` (
  `id`, `signup_record_id`, `user_id`, `material_type`, `material_name`,
  `file_url`, `file_name`, `file_size`, `file_type`, `sort`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9025000000000000016, 9024000000000000001, 9010000000000000001, 'OTHER', '志愿服务承诺书', 'signup/202610/demo-commitment-01.docx', 'commitment.docx', 45120, 'DOC', 3, DATE_SUB(NOW(), INTERVAL 9 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9025000000000000017, 9024000000000000029, 9010000000000000001, 'WORK_PROOF', '往届志愿服务证明（扫描打包）', 'signup/202609/demo-volunteer-proof-29.zip', 'volunteer-proof.zip', 128640, 'OTHER', 2, DATE_SUB(NOW(), INTERVAL 55 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0);


-- ---------------------------------------------------------------------
-- 1.11 admin_user.status = LOCKED + 锁定登录日志
--   LOCKED 为人工/风控锁定态（登录被 40013 拒绝），与 DISABLED 并存演示。
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `admin_user` (
  `id`, `username`, `password`, `nickname`, `real_name`, `phone`, `email`, `avatar_url`,
  `status`, `is_super`, `last_login_time`, `last_login_ip`, `pwd_update_time`, `need_change_pwd`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9029000000000000008, 'locked01', '$2a$10$i9ldNGnB1bBnbeoMeggc7eINj3LJZi54XC7f.2TXd1QH7oUx4lGG.', '锁定01', '演示锁定一', '13900000008', 'locked01@example-manzhan.cn', NULL,
 'LOCKED', 0, DATE_SUB(NOW(), INTERVAL 20 DAY), '203.0.113.88', DATE_SUB(NOW(), INTERVAL 60 DAY), 1, '演示账号：疑似撞库锁定，登录应被 40013 拒绝',
 DATE_SUB(NOW(), INTERVAL 60 DAY), NOW(), 1, 1, 0, 0);

INSERT IGNORE INTO `admin_login_log` (
  `id`, `admin_user_id`, `username`, `login_type`, `result`, `fail_reason`,
  `ip`, `location`, `user_agent`, `login_time`, `created_at`
) VALUES
(9031000000000000015, NULL, 'locked01', 'LOGIN', 'FAIL', '账号锁定', '203.0.113.88', '境外 / 未知', 'python-requests/2.32', DATE_SUB(NOW(), INTERVAL 18 DAY), DATE_SUB(NOW(), INTERVAL 18 DAY));


-- ---------------------------------------------------------------------
-- 1.12 admin_operation_log 补「志愿者管理」模块（+ 申证审核）
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `admin_operation_log` (
  `id`, `admin_user_id`, `admin_username`, `module`, `action`, `perm_code`,
  `request_method`, `request_url`, `request_params`, `before_value`, `after_value`,
  `target_type`, `target_id`, `result`, `error_msg`, `ip`, `user_agent`, `duration`, `operate_time`, `created_at`
) VALUES
(9030000000000000025, 9029000000000000001, 'operator01', '志愿者管理', '记违规', 'adm:volunteer:violate', 'POST', '/api/admin/volunteers/9043000000000000004/violation',
 '{"reason":"活动现场擅离岗位 2 小时（ADM-V01）"}', '{"violationCount":0}', '{"violationCount":1}', 'volunteer_profile', '9043000000000000004', 'SUCCESS', NULL, '10.20.30.11', 'Chrome 141 / Windows 11', 132, DATE_SUB(NOW(), INTERVAL 14 DAY), DATE_SUB(NOW(), INTERVAL 14 DAY)),
(9030000000000000026, 9029000000000000001, 'operator01', '志愿者管理', '记违规', 'adm:volunteer:violate', 'POST', '/api/admin/volunteers/9043000000000000006/violation',
 '{"reason":"排班爽约未提前报备（ADM-V02）"}', '{"violationCount":1}', '{"violationCount":2}', 'volunteer_profile', '9043000000000000006', 'SUCCESS', NULL, '10.20.30.11', 'Chrome 141 / Windows 11', 118, DATE_SUB(NOW(), INTERVAL 13 DAY), DATE_SUB(NOW(), INTERVAL 13 DAY)),
(9030000000000000027, 9029000000000000001, 'operator01', '志愿者管理', '拉黑志愿者', 'adm:volunteer:blacklist', 'POST', '/api/admin/volunteers/9043000000000000006/blacklist',
 '{"reason":"两次排班缺席且电话失联，违反《志愿者服务承诺》第 3 条"}', '{"status":"ACTIVE"}', '{"status":"BLACKLISTED","exclusiveQualified":false}', 'volunteer_profile', '9043000000000000006', 'SUCCESS', NULL, '10.20.30.11', 'Chrome 141 / Windows 11', 156, DATE_SUB(NOW(), INTERVAL 12 DAY), DATE_SUB(NOW(), INTERVAL 12 DAY)),
(9030000000000000028, 9029000000000000002, 'auditor01', '志愿者管理', '申证审核通过', 'adm:pass:audit', 'POST', '/api/admin/pass-applies/9020000000000000009/audit',
 '{"auditStatus":"APPROVED","opinion":"老志愿者免审快速通道（quickLane），准予发放"}', '{"auditStatus":"PENDING"}', '{"auditStatus":"APPROVED","passId":"9021000000000000011"}', 'pass_apply', '9020000000000000009', 'SUCCESS', NULL, '10.20.30.12', 'Chrome 141 / macOS 16', 187, DATE_SUB(NOW(), INTERVAL 5 DAY), DATE_SUB(NOW(), INTERVAL 5 DAY));


-- =====================================================================
-- 二、V2 志愿者模块数据（本文件主力）
-- =====================================================================

-- ---------------------------------------------------------------------
-- 2.1 志愿者报名项的类别标记
--   V2 起「是否志愿者招募」以 signup_item.category 判定（不再看名称）。
--   以下 4 项语义即志愿者岗（含草稿），统一打标；
--   其余（COSER 自由行 / 摊主报名 / 媒体接待）保持 NORMAL。
-- ---------------------------------------------------------------------
UPDATE `signup_item` SET `category` = 'VOLUNTEER', `updated_at` = NOW()
 WHERE `id` IN (9023000000000000001,   -- 现场志愿者招募（E3，SIGNING）
                9023000000000000003,   -- 同人展位志愿者（补录）（E3，NOT_STARTED）
                9023000000000000006,   -- 往届志愿者（存档）（E8，FINISHED）
                9023000000000000007);  -- 英文志愿者岗（草稿）（E3，DRAFT）

-- 新增 2 个往届志愿岗（为 volunteer_attendance 的历史出勤提供合法挂点，
-- 同时让「档案 → 出勤流水」在管理端能看到跨活动记录）
INSERT IGNORE INTO `signup_item` (
  `id`, `event_id`, `name`, `category`, `cover_url`, `description`,
  `form_schema`, `require_realname`, `require_material`, `material_desc`,
  `quota`, `approved_count`, `signup_start_time`, `signup_end_time`, `checkin_enabled`,
  `status`, `sort`, `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9023000000000000008, 9001000000000000018, '志愿者服务岗（往届·检票引导）', 'VOLUNTEER', '/demo/cover/summer.svg',
 '往届志愿者存档岗：检票引导、秩序维护、物资协助。',
 '[{"field":"phone","label":"联系电话","type":"input","required":true},{"field":"post","label":"服务岗位","type":"input","required":true}]',
 1, 0, NULL, 40, 3, DATE_SUB(NOW(), INTERVAL 120 DAY), DATE_SUB(NOW(), INTERVAL 100 DAY), 1,
 'FINISHED', 9, DATE_SUB(NOW(), INTERVAL 125 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9023000000000000009, 9001000000000000019, '志愿者服务岗（跨年场）', 'VOLUNTEER', '/demo/cover/winter.svg',
 '跨年场志愿者存档岗：入场引导与秩序维护。',
 '[{"field":"phone","label":"联系电话","type":"input","required":true},{"field":"post","label":"服务岗位","type":"input","required":true}]',
 1, 0, NULL, 30, 3, DATE_SUB(NOW(), INTERVAL 150 DAY), DATE_SUB(NOW(), INTERVAL 130 DAY), 1,
 'FINISHED', 10, DATE_SUB(NOW(), INTERVAL 155 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0);


-- ---------------------------------------------------------------------
-- 2.2 新增报名记录（6 条：往届志愿岗，全部 APPROVED + 已签到）
--   approved_count：SI8=3 / SI9=3，与断言 g 严格一致。
--   其中 SG...006 的 notify_status=FAILED（补齐通知发送失败态）。
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `signup_record` (
  `id`, `signup_no`, `signup_item_id`, `event_id`, `user_id`, `realname_id`, `realname_mask`,
  `form_data`, `status`, `auditor_id`, `auditor_name`, `audit_time`, `audit_opinion`, `return_count`,
  `checked_in`, `checkin_time`, `checkin_admin_id`, `checkin_type`, `notify_status`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9024000000000000032, 'SG20260710006001', 9023000000000000008, 9001000000000000018, 9010000000000000001, 9011000000000000001, '林*晴',
 '{"phone":"13800001001","post":"检票引导"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 100 DAY), '通过', 0,
 1, '2026-07-10 08:15:00', 9029000000000000004, 'ADMIN', 'SENT', DATE_SUB(NOW(), INTERVAL 105 DAY), NOW(), 9010000000000000001, 9029000000000000004, 0, 0),
(9024000000000000033, 'SG20260710006002', 9023000000000000008, 9001000000000000018, 9010000000000000004, 9011000000000000010, '傅*年',
 '{"phone":"13800001004","post":"秩序维护"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 100 DAY), '通过', 0,
 1, '2026-07-10 08:18:00', 9029000000000000004, 'ADMIN', 'SENT', DATE_SUB(NOW(), INTERVAL 105 DAY), NOW(), 9010000000000000004, 9029000000000000004, 0, 0),
(9024000000000000034, 'SG20260710006003', 9023000000000000008, 9001000000000000018, 9010000000000000006, 9011000000000000016, '岑*',
 '{"phone":"13800001006","post":"机动支援"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 100 DAY), '通过', 0,
 1, '2026-07-10 08:22:00', 9029000000000000004, 'ADMIN', 'SENT', DATE_SUB(NOW(), INTERVAL 105 DAY), NOW(), 9010000000000000006, 9029000000000000004, 0, 0),
(9024000000000000035, 'SG20260606006004', 9023000000000000009, 9001000000000000019, 9010000000000000002, 9011000000000000004, '苏*航',
 '{"phone":"13800001002","post":"秩序维护"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 130 DAY), '通过', 0,
 1, '2026-06-06 18:40:00', 9029000000000000004, 'ADMIN', 'SENT', DATE_SUB(NOW(), INTERVAL 135 DAY), NOW(), 9010000000000000002, 9029000000000000004, 0, 0),
(9024000000000000036, 'SG20260606006005', 9023000000000000009, 9001000000000000019, 9010000000000000004, 9011000000000000010, '傅*年',
 '{"phone":"13800001004","post":"检票引导"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 130 DAY), '通过', 0,
 1, '2026-06-06 18:42:00', 9029000000000000004, 'ADMIN', 'SENT', DATE_SUB(NOW(), INTERVAL 135 DAY), NOW(), 9010000000000000004, 9029000000000000004, 0, 0),
(9024000000000000037, 'SG20260606006006', 9023000000000000009, 9001000000000000019, 9010000000000000005, 9011000000000000013, '邵*川',
 '{"phone":"13800001005","post":"入场引导"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 130 DAY), '通过', 0,
 1, '2026-06-06 18:45:00', 9029000000000000004, 'ADMIN', 'FAILED', DATE_SUB(NOW(), INTERVAL 135 DAY), NOW(), 9010000000000000005, 9029000000000000004, 0, 0);

INSERT IGNORE INTO `signup_checkin` (
  `id`, `signup_record_id`, `signup_item_id`, `event_id`, `session_id`, `user_id`,
  `checkin_type`, `checkin_code`, `checkin_time`, `checkin_admin_id`, `checkin_remark`, `status`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9026000000000000015, 9024000000000000032, 9023000000000000008, 9001000000000000018, 9002000000000000018, 9010000000000000001, 'ADMIN', NULL, '2026-07-10 08:15:00', 9029000000000000004, '往届纸质名单补录', 'CHECKED_IN', '历史数据补录', '2026-07-10 08:15:00', '2026-07-10 08:15:00', 9029000000000000004, 9029000000000000004, 0, 0),
(9026000000000000016, 9024000000000000033, 9023000000000000008, 9001000000000000018, 9002000000000000018, 9010000000000000004, 'ADMIN', NULL, '2026-07-10 08:18:00', 9029000000000000004, '往届纸质名单补录', 'CHECKED_IN', '历史数据补录', '2026-07-10 08:18:00', '2026-07-10 08:18:00', 9029000000000000004, 9029000000000000004, 0, 0),
(9026000000000000017, 9024000000000000034, 9023000000000000008, 9001000000000000018, 9002000000000000018, 9010000000000000006, 'ADMIN', NULL, '2026-07-10 08:22:00', 9029000000000000004, '往届纸质名单补录', 'CHECKED_IN', '历史数据补录', '2026-07-10 08:22:00', '2026-07-10 08:22:00', 9029000000000000004, 9029000000000000004, 0, 0),
(9026000000000000018, 9024000000000000035, 9023000000000000009, 9001000000000000019, 9002000000000000020, 9010000000000000002, 'ADMIN', NULL, '2026-06-06 18:40:00', 9029000000000000004, '跨年场集合点统一签到', 'CHECKED_IN', '历史数据补录', '2026-06-06 18:40:00', '2026-06-06 18:40:00', 9029000000000000004, 9029000000000000004, 0, 0),
(9026000000000000019, 9024000000000000036, 9023000000000000009, 9001000000000000019, 9002000000000000020, 9010000000000000004, 'ADMIN', NULL, '2026-06-06 18:42:00', 9029000000000000004, '跨年场集合点统一签到', 'CHECKED_IN', '历史数据补录', '2026-06-06 18:42:00', '2026-06-06 18:42:00', 9029000000000000004, 9029000000000000004, 0, 0),
(9026000000000000020, 9024000000000000037, 9023000000000000009, 9001000000000000019, 9002000000000000020, 9010000000000000005, 'ADMIN', NULL, '2026-06-06 18:45:00', 9029000000000000004, '跨年场集合点统一签到', 'CHECKED_IN', '历史数据补录', '2026-06-06 18:45:00', '2026-06-06 18:45:00', 9029000000000000004, 9029000000000000004, 0, 0);


-- ---------------------------------------------------------------------
-- 2.3 volunteer_attendance：15 条有效出勤流水（与 seed 已签到的报名一一对应）
--   来源口径：checkin_type=SELF → CHECKIN_SELF；ADMIN → CHECKIN_MANUAL。
--   每用户出勤合计 = volunteer_profile.attendance_count（见核对段）。
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `volunteer_attendance` (
  `id`, `signup_record_id`, `user_id`, `event_id`, `signup_item_id`,
  `attended_at`, `source`, `created_at`, `created_by`
) VALUES
-- E3 春日樱见 · 现场志愿者招募（seed 记录 001~006）
(9044000000000000001, 9024000000000000001, 9010000000000000001, 9001000000000000011, 9023000000000000001, '2026-12-19 08:30:12', 'CHECKIN_SELF',   '2026-12-19 08:30:12', 9010000000000000001),
(9044000000000000002, 9024000000000000002, 9010000000000000002, 9001000000000000011, 9023000000000000001, '2026-12-19 08:33:47', 'CHECKIN_MANUAL', '2026-12-19 08:33:47', 9029000000000000004),
(9044000000000000003, 9024000000000000003, 9010000000000000003, 9001000000000000011, 9023000000000000001, '2026-12-20 08:41:05', 'CHECKIN_SELF',   '2026-12-20 08:41:05', 9010000000000000003),
(9044000000000000004, 9024000000000000004, 9010000000000000004, 9001000000000000011, 9023000000000000001, '2026-12-19 09:20:41', 'CHECKIN_SELF',   '2026-12-19 09:20:41', 9010000000000000004),
(9044000000000000005, 9024000000000000005, 9010000000000000005, 9001000000000000011, 9023000000000000001, '2026-12-20 08:47:19', 'CHECKIN_SELF',   '2026-12-20 08:47:19', 9010000000000000005),
(9044000000000000006, 9024000000000000006, 9010000000000000007, 9001000000000000011, 9023000000000000001, '2026-12-19 09:02:44', 'CHECKIN_MANUAL', '2026-12-19 09:02:44', 9029000000000000004),
-- E8 夏日漫展 · 往届志愿者（seed 记录 029~031）
(9044000000000000007, 9024000000000000029, 9010000000000000001, 9001000000000000016, 9023000000000000006, '2026-09-05 08:12:00', 'CHECKIN_MANUAL', '2026-09-05 08:12:00', 9029000000000000004),
(9044000000000000008, 9024000000000000030, 9010000000000000002, 9001000000000000016, 9023000000000000006, '2026-09-05 08:14:30', 'CHECKIN_MANUAL', '2026-09-05 08:14:30', 9029000000000000004),
(9044000000000000009, 9024000000000000031, 9010000000000000003, 9001000000000000016, 9023000000000000006, '2026-09-06 08:20:15', 'CHECKIN_MANUAL', '2026-09-06 08:20:15', 9029000000000000006),
-- E10 春日漫展 · 往届检票引导（本文件记录 032~034）
(9044000000000000010, 9024000000000000032, 9010000000000000001, 9001000000000000018, 9023000000000000008, '2026-07-10 08:15:00', 'CHECKIN_MANUAL', '2026-07-10 08:15:00', 9029000000000000004),
(9044000000000000011, 9024000000000000033, 9010000000000000004, 9001000000000000018, 9023000000000000008, '2026-07-10 08:18:00', 'CHECKIN_MANUAL', '2026-07-10 08:18:00', 9029000000000000004),
(9044000000000000012, 9024000000000000034, 9010000000000000006, 9001000000000000018, 9023000000000000008, '2026-07-10 08:22:00', 'CHECKIN_MANUAL', '2026-07-10 08:22:00', 9029000000000000004),
-- E11 跨年特别场 · 跨年场志愿岗（本文件记录 035~037）
(9044000000000000013, 9024000000000000035, 9010000000000000002, 9001000000000000019, 9023000000000000009, '2026-06-06 18:40:00', 'CHECKIN_MANUAL', '2026-06-06 18:40:00', 9029000000000000004),
(9044000000000000014, 9024000000000000036, 9010000000000000004, 9001000000000000019, 9023000000000000009, '2026-06-06 18:42:00', 'CHECKIN_MANUAL', '2026-06-06 18:42:00', 9029000000000000004),
(9044000000000000015, 9024000000000000037, 9010000000000000005, 9001000000000000019, 9023000000000000009, '2026-06-06 18:45:00', 'CHECKIN_MANUAL', '2026-06-06 18:45:00', 9029000000000000004);


-- ---------------------------------------------------------------------
-- 2.4 volunteer_profile：7 份档案
--   覆盖：ACTIVE 老志愿者（资格点亮 ×2）/ 新志愿者 ×3 /
--         「出勤达标但记违规 → 资格熄灭」×1 / BLACKLISTED 已拉黑 ×1。
--   exclusive_qualified 与 (count>=3 && violation=0 && ACTIVE) 严格一致。
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `volunteer_profile` (
  `id`, `user_id`, `realname_id`, `realname_mask`,
  `attendance_count`, `violation_count`, `exclusive_qualified`, `status`,
  `blacklist_reason`, `blacklisted_at`,
  `first_attendance_time`, `last_attendance_time`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9043000000000000001, 9010000000000000001, 9011000000000000001, '林*晴',
 3, 0, 1, 'ACTIVE', NULL, NULL,
 '2026-09-05 08:12:00', '2026-12-19 08:30:12', '累计 3 次有效出勤（E8/E10/E3），专属资格已点亮',
 DATE_SUB(NOW(), INTERVAL 50 DAY), NOW(), 9029000000000000002, 9029000000000000002, 0, 0),
(9043000000000000002, 9010000000000000002, 9011000000000000004, '苏*航',
 3, 0, 1, 'ACTIVE', NULL, NULL,
 '2026-09-05 08:14:30', '2026-12-19 08:33:47', '累计 3 次有效出勤（E8/E11/E3），专属资格已点亮',
 DATE_SUB(NOW(), INTERVAL 50 DAY), NOW(), 9029000000000000002, 9029000000000000002, 0, 0),
(9043000000000000003, 9010000000000000003, 9011000000000000007, '江*野',
 2, 0, 0, 'ACTIVE', NULL, NULL,
 '2026-09-06 08:20:15', '2026-12-20 08:41:05', '累计 2 次有效出勤，距离老志愿者还差 1 次',
 DATE_SUB(NOW(), INTERVAL 50 DAY), NOW(), 9029000000000000002, 9029000000000000002, 0, 0),
(9043000000000000004, 9010000000000000004, 9011000000000000010, '傅*年',
 3, 1, 0, 'ACTIVE', NULL, NULL,
 '2026-06-06 18:42:00', '2026-12-19 09:20:41', '出勤 3 次但记违规 1 次，专属资格已熄灭（BR-VOL-005）',
 DATE_SUB(NOW(), INTERVAL 130 DAY), NOW(), 9029000000000000002, 9029000000000000001, 0, 0),
(9043000000000000005, 9010000000000000005, 9011000000000000013, '邵*川',
 2, 0, 0, 'ACTIVE', NULL, NULL,
 '2026-06-06 18:45:00', '2026-12-20 08:47:19', '累计 2 次有效出勤（E11/E3）',
 DATE_SUB(NOW(), INTERVAL 130 DAY), NOW(), 9029000000000000002, 9029000000000000002, 0, 0),
(9043000000000000006, 9010000000000000006, 9011000000000000016, '岑*',
 1, 2, 0, 'BLACKLISTED', '两次排班缺席且电话失联，违反《志愿者服务承诺》第 3 条', DATE_SUB(NOW(), INTERVAL 12 DAY),
 '2026-07-10 08:22:00', '2026-07-10 08:22:00', '拉黑不删档（仅切 status），解除后出勤累计保留',
 DATE_SUB(NOW(), INTERVAL 100 DAY), NOW(), 9029000000000000002, 9029000000000000001, 0, 0),
(9043000000000000007, 9010000000000000007, 9011000000000000019, '孟*光',
 1, 0, 0, 'ACTIVE', NULL, NULL,
 '2026-12-19 09:02:44', '2026-12-19 09:02:44', '首次出勤（E3 现场志愿岗）',
 DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9029000000000000002, 9029000000000000002, 0, 0);


-- ---------------------------------------------------------------------
-- 2.5 志愿者通行证申证（pass_apply.pass_type=VOLUNTEER）五态 + pass 两张
--   对齐 BR-VOL-006「逐届申证」：审核四态 + 「已持证」终态由 pass 体现。
--   pass.qr_token 为 local 盐真签名：v=1, k=PASS, e=valid_end epoch。
--   物理证号：E3 顺延 0005、E8 顺延 0003（uk_pass_physical 不冲突）。
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `pass_apply` (
  `id`, `apply_no`, `user_id`, `pass_type`, `event_id`, `realname_id`, `realname_mask`,
  `form_data`, `contact_phone_mask`, `org_name`,
  `audit_status`, `auditor_id`, `auditor_name`, `audit_time`, `audit_opinion`, `return_count`, `pass_id`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9020000000000000009, 'PA20261010006001', 9010000000000000002, 'VOLUNTEER', 9001000000000000011,
 9011000000000000004, '苏*航',
 '{"serviceDate":"第一天","experience":"2025 冬漫展检票引导志愿者","agree":true}',
 '138****1002', NULL, 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 5 DAY),
 '老志愿者免审快速通道（quickLane），准予发放', 0, 9021000000000000011,
 DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000002, 9029000000000000002, 0, 0),
(9020000000000000010, 'PA20261015006002', 9010000000000000001, 'VOLUNTEER', 9001000000000000011,
 9011000000000000001, '林*晴',
 '{"serviceDate":"第二天","experience":"往届志愿者 3 次服务经历","agree":true}',
 '138****1001', NULL, 'PENDING', NULL, NULL, NULL, NULL, 0, NULL,
 DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9020000000000000011, 'PA20261011006003', 9010000000000000004, 'VOLUNTEER', 9001000000000000011,
 9011000000000000010, '傅*年',
 '{"serviceDate":"","agree":false}',
 '138****1004', NULL, 'RETURNED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 4 DAY),
 '未选择可服务日期，且未勾选志愿服务承诺，请补充后重新提交', 1, NULL,
 DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000004, 9029000000000000002, 0, 0),
(9020000000000000012, 'PA20261008006004', 9010000000000000005, 'VOLUNTEER', 9001000000000000011,
 9011000000000000013, '邵*川',
 '{"serviceDate":"第二天","agree":true}',
 '138****1005', NULL, 'REJECTED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 7 DAY),
 '第一日岗位名额已满，本场暂不接受新增申请', 0, NULL,
 DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000005, 9029000000000000002, 0, 0),
(9020000000000000013, 'PA20260901006005', 9010000000000000001, 'VOLUNTEER', 9001000000000000016,
 9011000000000000001, '林*晴',
 '{"serviceDate":"第一天","post":"检票引导"}',
 '138****1001', NULL, 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 44 DAY),
 '往届志愿服务记录良好，准予发放', 0, 9021000000000000012,
 DATE_SUB(NOW(), INTERVAL 45 DAY), NOW(), 9010000000000000001, 9029000000000000002, 0, 0);

INSERT IGNORE INTO `pass` (
  `id`, `pass_no`, `user_id`, `type`, `event_id`, `pass_apply_id`,
  `realname_id`, `realname_mask`, `org_name`, `physical_pass_no`,
  `valid_start`, `valid_end`, `verify_count`, `first_verify_time`, `last_verify_time`, `last_verify_admin_id`,
  `qr_token`, `qr_version`, `status`, `revoke_reason`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9021000000000000011, 'PS20261011006001', 9010000000000000002, 'VOLUNTEER', 9001000000000000011, 9020000000000000009,
 9011000000000000004, '苏*航', NULL, 'PS-E3-2026-0005',
 '2026-12-19 08:00:00', '2026-12-20 20:00:00', 0, NULL, NULL, NULL,
 'eyJ2IjoxLCJ0IjoiUFMyMDI2MTAxMTAwNjAwMSIsImsiOiJQQVNTIiwiZSI6MTc5Nzc2ODAwMH0.yFu_v548O4k_5rPZ90Gl3G1AgZ2G_nZOaPHg9VVxy8A', 1, 'UNUSED', NULL,
 '志愿者申证审核通过后自动发放（BR-VOL-006）',
 DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9029000000000000002, 9029000000000000002, 0, 0),
(9021000000000000012, 'PS20260901006002', 9010000000000000001, 'VOLUNTEER', 9001000000000000016, 9020000000000000013,
 9011000000000000001, '林*晴', NULL, 'PS-E8-2026-0003',
 '2026-09-05 08:00:00', '2026-09-06 18:00:00', 1, '2026-09-05 09:58:22', '2026-09-05 09:58:22', 9029000000000000004,
 'eyJ2IjoxLCJ0IjoiUFMyMDI2MDkwMTAwNjAwMiIsImsiOiJQQVNTIiwiZSI6MTc4ODY4ODgwMH0.KV51HNJTNRbYCmjAwEH6D5-Wp3n4P9bxaJ_YmKGIh_o', 1, 'EXPIRED', NULL,
 '往届志愿者凭证，活动结束后自然失效',
 DATE_SUB(NOW(), INTERVAL 45 DAY), NOW(), 9029000000000000002, 9029000000000000004, 0, 0);


-- =====================================================================
-- 三、文件对象台账（file_object，V3 新增表——seed.sql 未覆盖）
--   6 种 biz_type 全覆盖：avatar / signup / pass_apply / message /
--   common / admin-upload；含 ref_count=0（未引用）与逻辑删除样本。
--   ⚠ GC 保留期 90 天：所有未删除行的 created_at 均在近期，
--     不会成为 GC 候选；deleted=1 行本身被逻辑删除过滤。
--   真实落盘文件（uploads/202610/*.png）的 sha256 为实际计算值。
-- =====================================================================
INSERT IGNORE INTO `file_object` (
  `id`, `object_key`, `sha256`, `biz_type`, `object_url`, `file_name`, `file_size`, `content_type`,
  `storage_type`, `ref_count`, `last_access_at`, `created_at`, `updated_at`, `created_by`, `version`, `deleted`
) VALUES
-- C 端 avatar（公开图，object_url 为可直用地址）
(9045000000000000001, 'avatar/202610/9f1c2b3a4d5e6f708192a3b4c5d6e7f8.jpg', 'db16901f5b7ab2514eeb28c7b574b9158e47b584a1fec655a30aad0e7f5e238f', 'avatar', '/api/public/file/avatar/202610/9f1c2b3a4d5e6f708192a3b4c5d6e7f8.jpg', 'selfie.jpg', 245760, 'image/jpeg', 'local', 1, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_SUB(NOW(), INTERVAL 20 DAY), NOW(), 9010000000000000001, 0, 0),
(9045000000000000002, 'avatar/202610/0a1b2c3d4e5f60718293a4b5c6d7e8f9.jpg', '43b150f65eb8111e4f90534fc93078bc18640234a0727123c9f6d18e032ad8ae', 'avatar', '/api/public/file/avatar/202610/0a1b2c3d4e5f60718293a4b5c6d7e8f9.jpg', 'avatar.jpg', 198656, 'image/jpeg', 'local', 1, DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_SUB(NOW(), INTERVAL 21 DAY), NOW(), 9010000000000000002, 0, 0),
(9045000000000000012, 'avatar/202610/b2c3d4e5f60718293a4b5c6d7e8f90a1.png', 'deb7050394695f18938168e729d80bb6e03a9fb5cc52128ed76780801b33b150', 'avatar', '/api/public/file/avatar/202610/b2c3d4e5f60718293a4b5c6d7e8f90a1.png', 'avatar-new.png', 88320, 'image/png', 'local', 2, DATE_SUB(NOW(), INTERVAL 4 DAY), DATE_SUB(NOW(), INTERVAL 15 DAY), NOW(), 9010000000000000005, 0, 0),
-- C 端 signup（敏感材料，object_url 保持裸 objectKey，访问走签名 URL）
(9045000000000000003, 'signup/202610/demo-commitment-01.docx', 'a2c15ea7bb7935a0e6b86841d93c6e53ba8c838f8e4b60dfffcdd96f5c1c2383', 'signup', 'signup/202610/demo-commitment-01.docx', '志愿服务承诺书.docx', 45120, 'application/vnd.openxmlformats-officedocument.wordprocessingml.document', 'local', 1, NULL, DATE_SUB(NOW(), INTERVAL 9 DAY), NOW(), 9010000000000000001, 0, 0),
(9045000000000000004, 'signup/202609/demo-volunteer-proof-29.zip', '2c8b23d45d4ad3d28315f9e3f345e11186db021487004f66f081d0d8ca2aa418', 'signup', 'signup/202609/demo-volunteer-proof-29.zip', 'volunteer-proof.zip', 128640, 'application/zip', 'local', 1, DATE_SUB(NOW(), INTERVAL 30 DAY), DATE_SUB(NOW(), INTERVAL 55 DAY), NOW(), 9010000000000000001, 0, 0),
-- C 端 pass_apply（敏感材料）
(9045000000000000005, 'pass_apply/202610/demo-portfolio-volunteer-02.pdf', '54142b93fa0185381911f22aef25617bed01852433c1f74d9211b6f6199dbd78', 'pass_apply', 'pass_apply/202610/demo-portfolio-volunteer-02.pdf', 'portfolio-volunteer.pdf', 512004, 'application/pdf', 'local', 1, DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_SUB(NOW(), INTERVAL 3 DAY), NOW(), 9010000000000000002, 0, 0),
(9045000000000000011, 'pass_apply/202610/demo-id-card-scan-05.png', '1f809eca7f408f2e575f2956ef1c77019dfac80953f7f7541eda707b4c322ce7', 'pass_apply', 'pass_apply/202610/demo-id-card-scan-05.png', 'id-scan.png', 171233, 'image/png', 'local', 0, DATE_SUB(NOW(), INTERVAL 10 DAY), DATE_SUB(NOW(), INTERVAL 40 DAY), NOW(), 9010000000000000005, 0, 0),
-- C 端 message（公开图）
(9045000000000000006, 'message/202610/demo-msg-07.png', '334af48cc75059324cc374f2ee78b885c1301592de4e6e652b330bc8714c0811', 'message', '/api/public/file/message/202610/demo-msg-07.png', 'msg-07.png', 96410, 'image/png', 'local', 1, DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9010000000000000008, 0, 0),
(9045000000000000007, 'message/202610/5e6f708192a3b4c5d6e7f8091a2b3c4d.jpg', '63bdc248c741e71f1916b4a390195f8a8a7bc849287a3dd87805db8af9d6cfb5', 'message', '/api/public/file/message/202610/5e6f708192a3b4c5d6e7f8091a2b3c4d.jpg', 'reply-photo.jpg', 133120, 'image/jpeg', 'local', 1, DATE_SUB(NOW(), INTERVAL 35 DAY), DATE_SUB(NOW(), INTERVAL 35 DAY), NOW(), 9010000000000000003, 0, 0),
-- C 端 common（bizType 非法时的兜底目录；未引用样本）
(9045000000000000008, 'common/202610/a1b2c3d4e5f60718293a4b5c6d7e8f90.jpg', '6dac67716adfed28ff91a54445685664de15e38f333c298076a268f63f384c02', 'common', 'common/202610/a1b2c3d4e5f60718293a4b5c6d7e8f90.jpg', 'upload.jpg', 220118, 'image/jpeg', 'local', 0, NULL, DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000006, 0, 0),
-- 管理端上传（两段键；与 uploads/202610/ 真实文件对应，sha256 为实际值）
(9045000000000000009, '202610/4a309ffe740f4a1ab3a56c3d94cbfc9d.png', '73124ca1c633eb6b108dd5cf283da28fe7ac390bc3b715f6043e5fa5b35bf5bc', 'admin-upload', '/api/public/file/202610/4a309ffe740f4a1ab3a56c3d94cbfc9d.png', 'screenshot-01.png', 969613, 'image/png', 'local', 1, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 1, 0, 0),
(9045000000000000010, '202610/0e89435c570943ea8666a2d11fdfdb57.png', '09d5f5f5f1ab91b7b3240ae0fad0e569a9d8f880a8a21302807f315dd36338e2', 'admin-upload', '/api/public/file/202610/0e89435c570943ea8666a2d11fdfdb57.png', 'upload-02.png', 139418, 'image/png', 'local', 1, DATE_SUB(NOW(), INTERVAL 3 DAY), DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 1, 0, 0),
-- 管理端上传 3（与上一行内容相同——演示「同一内容多键」）
(9045000000000000013, '202610/93db0b5f3ad34fb39348c6abccbe5e97.png', '09d5f5f5f1ab91b7b3240ae0fad0e569a9d8f880a8a21302807f315dd36338e2', 'admin-upload', '/api/public/file/202610/93db0b5f3ad34fb39348c6abccbe5e97.png', 'upload-03.png', 139418, 'image/png', 'local', 1, DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 1, 0, 0),
-- 逻辑删除样本（GC 回收成功后的台账终态）
(9045000000000000014, 'common/202610/deleted-gc-sample.jpg', 'db16901f5b7ab2514eeb28c7b574b9158e47b584a1fec655a30aad0e7f5e238f', 'common', 'common/202610/deleted-gc-sample.jpg', 'old.jpg', 104857, 'image/jpeg', 'local', 0, DATE_SUB(NOW(), INTERVAL 180 DAY), DATE_SUB(NOW(), INTERVAL 200 DAY), NOW(), 9010000000000000001, 0, 1);


-- =====================================================================
-- 四、核对（导入后请逐条确认；与前文 ID 规划一一对应）
-- =====================================================================
SELECT '① 志愿者档案' AS `项目`, status, exclusive_qualified, COUNT(*) AS `数量`
  FROM `volunteer_profile` WHERE deleted = 0 GROUP BY status, exclusive_qualified ORDER BY status;
SELECT '② 出勤流水' AS `项目`, source, COUNT(*) AS `数量`
  FROM `volunteer_attendance` GROUP BY source ORDER BY source;
SELECT '③ 志愿者申证' AS `项目`, audit_status, COUNT(*) AS `数量`
  FROM `pass_apply` WHERE deleted = 0 AND pass_type = 'VOLUNTEER' GROUP BY audit_status ORDER BY audit_status;
SELECT '④ 志愿者通行证' AS `项目`, status, COUNT(*) AS `数量`
  FROM `pass` WHERE deleted = 0 AND type = 'VOLUNTEER' GROUP BY status ORDER BY status;
SELECT '⑤ 文件台账' AS `项目`, biz_type, deleted, COUNT(*) AS `数量`
  FROM `file_object` GROUP BY biz_type, deleted ORDER BY biz_type, deleted;
SELECT '⑥ 票券六态' AS `项目`, status, COUNT(*) AS `数量` FROM `ticket` WHERE deleted = 0 GROUP BY status ORDER BY status;
SELECT '⑦ 支付流水' AS `项目`, status, COUNT(*) AS `数量` FROM `payment_record` WHERE deleted = 0 GROUP BY status ORDER BY status;
SELECT '⑧ 票种限购口径' AS `项目`, limit_scope, COUNT(*) AS `数量` FROM `ticket_type` WHERE deleted = 0 GROUP BY limit_scope ORDER BY limit_scope;
SELECT '⑨ 证件类型' AS `项目`, id_type, COUNT(*) AS `数量` FROM `realname` WHERE deleted = 0 GROUP BY id_type ORDER BY id_type;
SELECT '⑩ 券适用范围' AS `项目`, scope_type, COUNT(*) AS `数量` FROM `coupon` WHERE deleted = 0 GROUP BY scope_type ORDER BY scope_type;
SELECT '⑪ 导出类型' AS `项目`, export_type, COUNT(*) AS `数量` FROM `export_task` GROUP BY export_type ORDER BY export_type;
SELECT '⑫ 横幅跳转' AS `项目`, jump_type, COUNT(*) AS `数量` FROM `banner` WHERE deleted = 0 GROUP BY jump_type ORDER BY jump_type;
SELECT '⑬ 管理员状态' AS `项目`, status, COUNT(*) AS `数量` FROM `admin_user` WHERE deleted = 0 GROUP BY status ORDER BY status;

-- ⛔ 一致性断言：以下查询必须全部返回 0 行
-- a) 出勤累计与流水数不一致（volunteer_profile.attendance_count ≠ 实际流水数）
SELECT '✗ 出勤计数不一致' AS `断言`, p.id, p.attendance_count AS `档案计数`, COUNT(a.id) AS `流水数`
  FROM `volunteer_profile` p LEFT JOIN `volunteer_attendance` a ON a.user_id = p.user_id
  WHERE p.deleted = 0 GROUP BY p.id, p.attendance_count HAVING p.attendance_count <> COUNT(a.id);
-- b) 专属资格与 (≥3 次 && 无违规 && 在册) 规则不一致
SELECT '✗ 资格计算不一致' AS `断言`, id, attendance_count, violation_count, status, exclusive_qualified
  FROM `volunteer_profile`
  WHERE deleted = 0 AND exclusive_qualified <> (status = 'ACTIVE' AND violation_count = 0 AND attendance_count >= 3);
-- c) 出勤流水指向的报名未通过 / 未签到 / 非志愿项目
SELECT '✗ 出勤挂点非法' AS `断言`, a.id, r.status, r.checked_in, i.category
  FROM `volunteer_attendance` a
  JOIN `signup_record` r ON r.id = a.signup_record_id
  JOIN `signup_item` i ON i.id = a.signup_item_id
  WHERE r.status <> 'APPROVED' OR r.checked_in <> 1 OR i.category <> 'VOLUNTEER';
-- d) 已签到的志愿报名缺出勤流水
SELECT '✗ 志愿签到缺流水' AS `断言`, r.id, r.signup_no
  FROM `signup_record` r JOIN `signup_item` i ON i.id = r.signup_item_id
  LEFT JOIN `volunteer_attendance` a ON a.signup_record_id = r.id
  WHERE r.deleted = 0 AND i.category = 'VOLUNTEER' AND r.status = 'APPROVED'
    AND r.checked_in = 1 AND a.id IS NULL;
-- e) 志愿者申证与所持凭证类型的「双向」匹配（VOLUNTEER ↔ VOLUNTEER）
SELECT '✗ 申证凭证不匹配' AS `断言`, pa.id, pa.pass_type, pa.audit_status, p.type, p.status
  FROM `pass_apply` pa JOIN `pass` p ON p.id = pa.pass_id AND p.deleted = 0
  WHERE pa.deleted = 0 AND pa.audit_status = 'APPROVED'
    AND ((pa.pass_type = 'VOLUNTEER' AND p.type <> 'VOLUNTEER')
      OR (pa.pass_type <> 'VOLUNTEER' AND p.type = 'VOLUNTEER'));
-- f) 二维码签名仍是占位值（新增票券 / 通行证）
SELECT '✗ 签名未写入' AS `断言`, 'ticket' AS t, ticket_no AS no FROM `ticket`
  WHERE deleted = 0 AND (qr_token LIKE 'MZ-DEMO-QR-%' OR CHAR_LENGTH(qr_token) > 128)
UNION ALL
SELECT '✗ 签名未写入', 'pass', pass_no FROM `pass`
  WHERE deleted = 0 AND (qr_token LIKE 'MZ-DEMO-PASS-%' OR CHAR_LENGTH(qr_token) > 128);
-- g) 新增已完成订单的票数 / 金额 / 明细不闭合
SELECT '✗ 订单不闭合' AS `断言`, o.order_no, o.item_count, o.ticket_count, o.pay_amount,
       (SELECT COUNT(*) FROM `ticket` t WHERE t.order_id = o.id AND t.deleted = 0) AS `实际票数`,
       (SELECT IFNULL(SUM(i.quantity), 0) FROM `order_item` i WHERE i.order_id = o.id AND i.deleted = 0) AS `明细合计`
  FROM `order` o
  WHERE o.deleted = 0 AND o.id BETWEEN 9014000000000000040 AND 9014000000000000042
    AND (o.ticket_count <> (SELECT COUNT(*) FROM `ticket` t WHERE t.order_id = o.id AND t.deleted = 0)
      OR o.item_count <> (SELECT IFNULL(SUM(i.quantity), 0) FROM `order_item` i WHERE i.order_id = o.id AND i.deleted = 0));
-- h) 新增券的发放/使用计数与发放记录不一致
SELECT '✗ 券计数不一致' AS `断言`, c.coupon_name, c.issued_count, c.used_count,
       COUNT(g.id) AS `实际发放`, SUM(g.status = 'USED') AS `实际使用`
  FROM `coupon` c LEFT JOIN `coupon_grant` g ON g.coupon_id = c.id AND g.deleted = 0
  WHERE c.deleted = 0 AND c.id = 9034000000000000006
  GROUP BY c.id, c.coupon_name, c.issued_count, c.used_count
  HAVING c.issued_count <> COUNT(g.id) OR c.used_count <> COALESCE(SUM(g.status = 'USED'), 0);
