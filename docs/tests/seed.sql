-- =====================================================================
-- 漫展票务系统 · 开发库种子脚本（docs/tests/seed.sql）
-- =====================================================================
-- 本文件由三个原独立脚本于 2026-10-15 合并而成（内容逐字保留，仅更新引用）：
--   第一部分 · 全功能演示数据      ← 原 demo-seed-full.sql
--   第二部分 · 运营/核销员账号     ← 原 create-operator-verifier.sql
--   第三部分 · CMS 验证用临时数据  ← 原 cms-verify-seed.sql
--
-- 【三条纪律，务必先读】（沿用原 demo-seed-full.sql 头部，仍然有效）
--   1. 本文件是**独立开发种子脚本**，不是 Flyway 迁移。
--      不进 db/migration，不写 flyway_schema_history，不参与 validate-on-migrate。
--      手工执行：`mariadb --default-character-set=utf8mb4 -u root -p manzhan_ticket < docs/tests/seed.sql`
--   2. 涉及个人身份（user / realname / pass / pass_apply / ticket.realname_id）。
--      本项目的铁律是「个人身份数据严禁入库」，因此本文件**只允许用于本地演示库**，
--      严禁进入 dev / remote / prod 任何环境，严禁被复制进 V1__baseline.sql。
--   3. 密文列（*_cipher）是用 **local profile 的密钥** 现算的，换环境换密钥后
--      管理端「实名明文查看」会返回 40002 密钥不匹配 —— 预期行为。
--
-- 执行顺序建议：先跑 Flyway 基线（V1__baseline.sql，由 api-admin 启动完成），
--   再按需跑本文件的第一/二部分；第三部分是验证 fixture，含 DELETE 清理，
--   可单独重复执行。
--
-- 【扩展数据】V2 志愿者模块 / V3 文件台账 / 若干枚举状态补齐见同目录
--   docs/tests/seed-extra.sql：**先跑本文件、后跑它**；
--   重跑任一文件后，请两个文件按相同顺序都重跑一次（ID 段互有覆盖）。
-- =====================================================================


-- =====================================================================
-- 第一部分 · 全功能演示数据（原 demo-seed-full.sql）
-- =====================================================================

-- =====================================================================
-- 漫展票务系统 · 全功能演示数据（开发库专用）
-- =====================================================================
-- 用途：一次性铺满 40 张业务表，使**管理端**与**小程序**的每一个列表页、
--       详情页、状态机分支都有可点的数据。
--
-- 【三条纪律，务必先读】
--   1. 本文件是**独立开发种子脚本**，不是 Flyway 迁移。
--      不进 db/migration，不写 flyway_schema_history，不参与 validate-on-migrate。
--      手工执行：`mariadb --default-character-set=utf8mb4 -u root -p manzhan_ticket < docs/tests/seed.sql`
--   2. 涉及个人身份（user / realname / pass / pass_apply / ticket.realname_id）。
--      本项目的铁律是「个人身份数据严禁入库」，因此本文件**只允许用于本地演示库**，
--      严禁进入 dev / remote / prod 任何环境，严禁被复制进 V1__baseline.sql。
--      所有姓名/证件号/手机号均为虚构：证件号用 GB 11643-1999 校验位正确的
--      测试段号码（110101 / 310115 / 330106 / 440305 / 510107 / 320106 等），
--      手机号统一 138000010xx，昵称、机构名、活动名一律带「演示」字样。
--   3. 密文列（*_cipher）是用 **local profile 的密钥** 现算的：
--        manzhan.crypto.aes-key  = bWFuemhhbi10MDMtbG9jYWwtMzJieXRlLWFlc2tleSE=
--        manzhan.crypto.hmac-key = manzhan-local-crypto-hmac-key-change-me-please
--      换环境换密钥后，管理端「实名明文查看」会返回 40002 密钥不匹配 ——
--      这是预期行为，届时用 C 端 /api/realname 重新录入即可。
--
-- 【覆盖范围】
--   活动：5 种状态（ON_SALE / OFF_SHELF / FINISHED / DRAFT / PENDING_REVIEW）、
--         3 种 event_type（TICKET / SIGNUP / MIXED）、3 种检票规则、
--         ENABLED + DISABLED 场次、4 种票种状态、含 SOLD_OUT 售罄票档
--   交易：6 种订单状态全覆盖（PENDING_PAY/PAID/CLOSED/REFUND_APPLYING/REFUNDED/COMPLETED），
--         含优惠券抵扣、购物车有效行与失效行
--   票务：全部 6 种票券状态（UNUSED/USED/EXPIRED/TRANSFERRING/TRANSFERRED/VOIDED）、
--         多次入场 VIP、撤销核销、客服补发（qr_version+1）、管理端作废
--   通行证：pass.type 七类全覆盖 + 审核四态 + 过期与吊销
--   退款：refund_apply 七种状态全覆盖（含失败待人工）
--   转让：PENDING / CLAIMED / CANCELLED / EXPIRED
--   报名：五种项目状态 + 四种审核结果 + 签到流水 + 资质材料
--   社区：留言四态 + 敏感词命中三种处理策略 + 举报三态 + 置顶
--   营销：三种券类型 + 发放四态 + 兑换码批次
--   管理：6 个角色、7 个管理员、操作日志、登录日志（含失败/锁定）、导出任务
--
-- 【ID 段规划】（与 V12 演示种子 9001~9006 完全隔离，互不覆盖）
--   9001_0000_0000_000_01x ~ 019  event
--   9002_0000_0000_000_01x ~ 020  event_session
--   9003_0000_0000_000_01x ~ 023  ticket_type
--   9006_0000_0000_000_01x ~ 014  banner
--   9010 user / 9011 realname / 9012 cart / 9013 cart_item
--   9014 order / 9015 order_item / 9016 payment_record / 9017 refund_apply
--   9018 ticket / 9019 verify_record
--   9020 pass_apply / 9021 pass / 9022 transfer_record
--   9023 signup_item / 9024 signup_record / 9025 signup_material / 9026 signup_checkin
--   9027 message / 9028 message_report
--   9029 admin_user / 9042 admin_user_role
--   9030 admin_operation_log / 9031 admin_login_log / 9032 stock_adjust_log
--   9033 export_task / 9034 coupon / 9035 coupon_grant / 9036 redeem_code
--   9037 notice / 9038 sensitive_word / 9039 cms_config
--   9040 dict_type / 9041 dict_data —— ⚠️ 2026-10-13 字典实装后**本文件不再种字典**
--   （全量 64 组由 manzhan-common 的 V1__baseline.sql 承担，demo 与生产同源）；
--   开头仍保留这两段的 DELETE，用于清理历史版本导入过的 5 组。
--
-- 【幂等】全文件 INSERT 均为 INSERT IGNORE；开头 DELETE 仅清理本文件自己的
--        ID 段，不碰 V12/V14/V15 的 9001~9006 演示数据，也不动 admin_user.id=1。
-- =====================================================================

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ---------------------------------------------------------------------
-- 第 0 步：清理本文件的历史数据（可反复执行）
-- ---------------------------------------------------------------------
DELETE FROM `signup_checkin`   WHERE `id` BETWEEN 9026000000000000001 AND 9026000000000000099;
DELETE FROM `signup_material`  WHERE `id` BETWEEN 9025000000000000001 AND 9025000000000000099;
DELETE FROM `signup_record`    WHERE `id` BETWEEN 9024000000000000001 AND 9024000000000000099;
DELETE FROM `signup_item`      WHERE `id` BETWEEN 9023000000000000001 AND 9023000000000000099;
DELETE FROM `message_report`   WHERE `id` BETWEEN 9028000000000000001 AND 9028000000000000099;
DELETE FROM `message`          WHERE `id` BETWEEN 9027000000000000001 AND 9027000000000000099;
DELETE FROM `transfer_record`  WHERE `id` BETWEEN 9022000000000000001 AND 9022000000000000099;
DELETE FROM `pass`             WHERE `id` BETWEEN 9021000000000000001 AND 9021000000000000099;
DELETE FROM `pass_apply`       WHERE `id` BETWEEN 9020000000000000001 AND 9020000000000000099;
DELETE FROM `verify_record`    WHERE `id` BETWEEN 9019000000000000001 AND 9019000000000000099;
DELETE FROM `ticket`           WHERE `id` BETWEEN 9018000000000000001 AND 9018000000000000099;
DELETE FROM `refund_apply`     WHERE `id` BETWEEN 9017000000000000001 AND 9017000000000000099;
DELETE FROM `payment_record`   WHERE `id` BETWEEN 9016000000000000001 AND 9016000000000000099;
DELETE FROM `order_item`       WHERE `id` BETWEEN 9015000000000000001 AND 9015000000000000099;
DELETE FROM `order`            WHERE `id` BETWEEN 9014000000000000001 AND 9014000000000000099;
DELETE FROM `cart_item`        WHERE `id` BETWEEN 9013000000000000001 AND 9013000000000000099;
DELETE FROM `cart`             WHERE `id` BETWEEN 9012000000000000001 AND 9012000000000000099;
DELETE FROM `realname`         WHERE `id` BETWEEN 9011000000000000001 AND 9011000000000000099;
DELETE FROM `user`             WHERE `id` BETWEEN 9010000000000000001 AND 9010000000000000099;
DELETE FROM `stock_adjust_log` WHERE `id` BETWEEN 9032000000000000001 AND 9032000000000000099;
DELETE FROM `admin_operation_log` WHERE `id` BETWEEN 9030000000000000001 AND 9030000000000000099;
DELETE FROM `admin_login_log`     WHERE `id` BETWEEN 9031000000000000001 AND 9031000000000000099;
DELETE FROM `admin_user_role`     WHERE `id` BETWEEN 9042000000000000001 AND 9042000000000000099;
DELETE FROM `admin_user`          WHERE `id` BETWEEN 9029000000000000001 AND 9029000000000000099;
DELETE FROM `export_task`         WHERE `id` BETWEEN 9033000000000000001 AND 9033000000000000099;
DELETE FROM `coupon_grant`        WHERE `id` BETWEEN 9035000000000000001 AND 9035000000000000099;
DELETE FROM `coupon`              WHERE `id` BETWEEN 9034000000000000001 AND 9034000000000000099;
DELETE FROM `redeem_code`         WHERE `id` BETWEEN 9036000000000000001 AND 9036000000000000099;
DELETE FROM `notice`              WHERE `id` BETWEEN 9037000000000000001 AND 9037000000000000099;
DELETE FROM `sensitive_word`      WHERE `id` BETWEEN 9038000000000000001 AND 9038000000000000099;
DELETE FROM `cms_config`          WHERE `id` BETWEEN 9039000000000000001 AND 9039000000000000099;
-- dict_type / dict_data 的 9040/9041 段清理**保留**：那 5 组种子本文件不再种了
--   （改由 V1__baseline.sql 承担），但已导入过旧版本文件的库必须先清掉，
--   否则 uk_dict_type_code 冲突会让 V3 的 INSERT IGNORE 跳过这 5 组，
--   留下旧文案与「success/danger」这类 Arco 无效标签色。
DELETE FROM `dict_data`           WHERE `id` BETWEEN 9041000000000000001 AND 9041000000000000099;
DELETE FROM `dict_type`           WHERE `id` BETWEEN 9040000000000000001 AND 9040000000000000099;
DELETE FROM `banner`              WHERE `id` BETWEEN 9006000000000000011 AND 9006000000000000099;
DELETE FROM `ticket_type`         WHERE `id` BETWEEN 9003000000000000011 AND 9003000000000000099;
DELETE FROM `event_session`       WHERE `id` BETWEEN 9002000000000000011 AND 9002000000000000099;
DELETE FROM `event`               WHERE `id` BETWEEN 9001000000000000011 AND 9001000000000000099;


-- =====================================================================
-- 一、C 端用户与实名（管理端「用户管理 / 实名审核」页的数据源）
-- ---------------------------------------------------------------------
-- 20 位微信用户（user_no 99000001001~99000001020，openid 均为 DEMO 前缀）：
--   u01~u18  NORMAL 且已实名
--   u19      BANNED 封禁中（演示「用户封禁」按钮与封禁到期）
--   u20      CANCELLED 已注销
-- 36 条实名：u01~u10 各 3 条（支持一单多票、各票绑不同实名），u11~u20 各 1 条；
--   其中 r27 = FAILED（校验失败，演示实名审核驳回）
--        r29 = UNVERIFIED（未核验）
--        r32 = PASSPORT 护照、r35 = HK_MACAO_PASS 港澳通行证（非身份证证件类型）
-- =====================================================================
INSERT IGNORE INTO `user` (
  `id`, `user_no`, `openid`, `unionid`, `nickname`, `avatar_url`,
  `phone_cipher`, `phone_hash`, `phone_mask`,
  `status`, `ban_reason`, `ban_until`, `realname_verified`, `last_login_at`,
  `register_source`, `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9010000000000000001, '99000001001', 'oDEMOmanzhan_99000001001', NULL, '晚晴不晚', '/demo/avatar/u01.svg',
  'paCuTazCXJxBL8XbOFLvMSPOCJRkQJTj5Ud1d3/8VP3NRJjDRj2Y', 'f0fe6d5e8dd4724feb57b2c3c9a94a70c4ce9b11485dc0564f4da5c537b12ff1', '138****1001',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 7 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 31 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9010000000000000002, '99000001002', 'oDEMOmanzhan_99000001002', NULL, '南舟', '/demo/avatar/u02.svg',
  'X3mh+luYyczQARHvMC8PZyzRLeg03omytVcEm7Sc+yTAnhZrkKFK', '7026c6d68f94385f3424af174a3011b78928f68d55aab335aa7b27cb5b265cc4', '138****1002',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 14 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 32 DAY), NOW(), 9010000000000000002, 9010000000000000002, 0, 0),
(9010000000000000003, '99000001003', 'oDEMOmanzhan_99000001003', NULL, '一只白团子', '/demo/avatar/u03.svg',
  'XBrFUWRbXcKxTmJxCKUocUMAlGnfEINCS0KLU7v5yV4Nj32OL91m', '5e4dc90daed940fcc2175c06e083fcbfcca24ae672da27ef09c5b120cfa160eb', '138****1003',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 21 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 33 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9010000000000000004, '99000001004', 'oDEMOmanzhan_99000001004', NULL, '清和', '/demo/avatar/u04.svg',
  'ge6Ds18j92gsDIBJUMhH0RWFrCIc01vVvVb+vDvx8Qx65jia+/jc', 'b001ad0b317286668e0ac7a4487cf986e8219161b5fb7bae722f315302ffbf92', '138****1004',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 28 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 34 DAY), NOW(), 9010000000000000004, 9010000000000000004, 0, 0),
(9010000000000000005, '99000001005', 'oDEMOmanzhan_99000001005', NULL, '小薛不吃香菜', '/demo/avatar/u05.svg',
  'V7SHgH9u8L8iHNLjSj5GLXbyZxyaQZvMFdvMCExdXkIXgniF2a1/', '5d48f538e43f1dd52b71b72afb6a154df46c28dddc894128fb542bc8f24afbdd', '138****1005',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 35 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 35 DAY), NOW(), 9010000000000000005, 9010000000000000005, 0, 0),
(9010000000000000006, '99000001006', 'oDEMOmanzhan_99000001006', NULL, '亦航', '/demo/avatar/u06.svg',
  'ouGopMFWWOpmFrqhGavP4gKtC7naxyNwlkY+V9jqxZmzgLeIbtKA', 'b943995892d8381a752371673dc0f097bc6f850a8d5993589b19c56eeaf2356b', '138****1006',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 42 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 36 DAY), NOW(), 9010000000000000006, 9010000000000000006, 0, 0),
(9010000000000000007, '99000001007', 'oDEMOmanzhan_99000001007', NULL, '照野', '/demo/avatar/u07.svg',
  'irhhP0ccINa9zs3ka0/iw8IX7vsphMEmURJ1P8zFFdlR8zUIaZw+', 'b6c4d9cfb3e93deeb8b0a1d8b9949dff2f9a6cac57414c04333887f4bd2c4f64', '138****1007',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 49 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 37 DAY), NOW(), 9010000000000000007, 9010000000000000007, 0, 0),
(9010000000000000008, '99000001008', 'oDEMOmanzhan_99000001008', NULL, '宋辞辞', '/demo/avatar/u08.svg',
  'trnCs11T+dtoqlqf13EcvrFYRoi6zJ7M3aSYgLCheCGq1DEJdZIH', '975a50b5f763e1aa0d726e81a869a4956a8171e0bc37448ab3a42878039d1f6f', '138****1008',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 56 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 38 DAY), NOW(), 9010000000000000008, 9010000000000000008, 0, 0),
(9010000000000000009, '99000001009', 'oDEMOmanzhan_99000001009', NULL, '时安', '/demo/avatar/u09.svg',
  'zPuhJEMTvNnS1RciaBojVbn1kkcu2ur83/ZOoHDIqCXds/32AP7O', '3a6bbb0777dc452a67135e51c93f1a0fd29798503bf32480044947f7e8165ed3', '138****1009',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 63 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 39 DAY), NOW(), 9010000000000000009, 9010000000000000009, 0, 0),
(9010000000000000010, '99000001010', 'oDEMOmanzhan_99000001010', NULL, '斯年', '/demo/avatar/u10.svg',
  '4EdryLJW04iGSK357Q50Z/zQOE3xCnfKa2d86WBJW5dUd4QVRZ73', 'ec88d752b5f1b9ce36d57fb7307bf8a855695c82b1eef6b5839c38ceeb7fdf30', '138****1010',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 70 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 40 DAY), NOW(), 9010000000000000010, 9010000000000000010, 0, 0),
(9010000000000000011, '99000001011', 'oDEMOmanzhan_99000001011', NULL, '白鹿殿下', '/demo/avatar/u11.svg',
  'cPTKnB71zEfy4dljC3VHqJfSUSH7ykGKDTX8dZUGw/e3DQWHG6Rz', 'cd88d12462dfa4307563214485419b2a0836ff4db584c7a0a962840c5eec00d7', '138****1011',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 77 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 41 DAY), NOW(), 9010000000000000011, 9010000000000000011, 0, 0),
(9010000000000000012, '99000001012', 'oDEMOmanzhan_99000001012', NULL, '知微姐姐', '/demo/avatar/u12.svg',
  'SosydM7Ho2nVSdfmCxCmnOinKXciYYD+3zmWy5W25ks4/1BbnIr8', '0e0e078e97330cbb92f31a10210502ce3096a42ecdf7c6de9142ac5fa9cd4406', '138****1012',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 84 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 42 DAY), NOW(), 9010000000000000012, 9010000000000000012, 0, 0),
(9010000000000000013, '99000001013', 'oDEMOmanzhan_99000001013', NULL, '延川', '/demo/avatar/u13.svg',
  'bw0JYmgx8z9bLY7+l8NZZsPIJFHdw3F2AzyYCUFflsfBJkErd0zS', 'd8ae49443d2e63fd0eaa83559206417c0ef90e228adcad18bf5408d24e0732a9', '138****1013',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 91 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 43 DAY), NOW(), 9010000000000000013, 9010000000000000013, 0, 0),
(9010000000000000014, '99000001014', 'oDEMOmanzhan_99000001014', NULL, '元夕', '/demo/avatar/u14.svg',
  'GBK2nb2ZkSvJs7trRlG67WTDHroQcK0KEhKvK61z69CJcAiX3AJj', '14b3b0277b927bef3529b2ea0c3ae1232de1f7035c9ed42f928cc9976057efe5', '138****1014',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 98 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 44 DAY), NOW(), 9010000000000000014, 9010000000000000014, 0, 0),
(9010000000000000015, '99000001015', 'oDEMOmanzhan_99000001015', NULL, '昭昭', '/demo/avatar/u15.svg',
  'K/vE1Icqyggj8KYSTkJJ8lYWEYjZdR8kCuD2vUe7Rhk2p/KY3A9r', 'a270f2f47034db97a8e87effc8ccbf014200f94e387e16896dbe71e29c100fd2', '138****1015',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 105 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 45 DAY), NOW(), 9010000000000000015, 9010000000000000015, 0, 0),
(9010000000000000016, '99000001016', 'oDEMOmanzhan_99000001016', NULL, '越越', '/demo/avatar/u16.svg',
  'IyRh+MWKggDsJGlPtNApnPO0e252LyN7YvXDqov6ccYWbNuMc5XI', '172494690b9d5f77d130321795b57f91ed828be487f3530e29d22511d4b5fbb4', '138****1016',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 112 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 46 DAY), NOW(), 9010000000000000016, 9010000000000000016, 0, 0),
(9010000000000000017, '99000001017', 'oDEMOmanzhan_99000001017', NULL, '微尘', '/demo/avatar/u17.svg',
  '5uopGqBV6WoMVsXufil6yqkMYP7AyKrjFW44sZ8H+VeFp5rKy1tN', '02c2ab6137a7df6514a28b3deed8e6f797282fd0f4249e8334c4402d90679213', '138****1017',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 119 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 47 DAY), NOW(), 9010000000000000017, 9010000000000000017, 0, 0),
(9010000000000000018, '99000001018', 'oDEMOmanzhan_99000001018', NULL, '听澜', '/demo/avatar/u18.svg',
  'wbEGjZvKG+Do1SfFLX6AQUs+wlOrfNklKpCt94JU2eGJv79gAgkE', '3fc814e28613a47cef0acf2ce6edde6653db97e061fa9a27486fbd4d9f068350', '138****1018',
  'NORMAL', NULL, NULL, 1, DATE_SUB(NOW(), INTERVAL 126 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 48 DAY), NOW(), 9010000000000000018, 9010000000000000018, 0, 0),
(9010000000000000019, '99000001019', 'oDEMOmanzhan_99000001019', NULL, '拾光', '/demo/avatar/u19.svg',
  'po/yNIaSF6Rv4Fola0Xc9F41gOYAgYrCp/0a9APeAtrY3R6qX4F9', '562cf3ce9f47488ccd18bac44f7fdb02d7b7fffe154f56a06a8c88ac4095b959', '138****1019',
  'BANNED', '多次在活动留言区发布广告内容，违反社区规范（ADM-U03）', DATE_ADD(NOW(), INTERVAL 30 DAY), 0, DATE_SUB(NOW(), INTERVAL 133 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 49 DAY), NOW(), 9010000000000000019, 9010000000000000019, 0, 0),
(9010000000000000020, '99000001020', 'oDEMOmanzhan_99000001020', NULL, '万里无云', '/demo/avatar/u20.svg',
  'mJ99eJ4h2Iur8dB72Z8a5FkNEwkgUcJfqmkR7LyLvbXvzAuoSrYD', 'caab2e4e0ead50578efb94b94da63ab617ce74083b44b941e35130eda0cb184b', '138****1020',
  'CANCELLED', '用户主动注销账号（ADM-U04）', NULL, 0, DATE_SUB(NOW(), INTERVAL 140 HOUR),
  'MINIAPP', DATE_SUB(NOW(), INTERVAL 50 DAY), NOW(), 9010000000000000020, 9010000000000000020, 0, 0);


INSERT IGNORE INTO `realname` (
  `id`, `user_id`, `real_name_cipher`, `real_name_mask`,
  `id_type`, `id_card_cipher`, `id_card_hash`, `id_card_mask`,
  `verify_status`, `verify_channel`, `verify_time`, `is_default`, `last_used_at`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9011000000000000001, 9010000000000000001, 'XVvrrOhIoZvlJG0uNayCbRdtftxgVf3FblwHfPCKZ8GZ8yZiVw==', '林*晴',
  'ID_CARD', 'XLVgrEnWd9Za+dYKQ606xukX+A3m/J11JLDBcKz+3l6zmOz6zS9Ln7AGy+VTAg==', 'd5433a82e9a9a3aa4705af543d758fc3218178959167543a49a581179ccf57a6', '110***********0218',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 20 DAY), 1, DATE_SUB(NOW(), INTERVAL 10 DAY),
  DATE_SUB(NOW(), INTERVAL 25 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9011000000000000002, 9010000000000000001, 'YLZVyMGfgKRO9vh4pimLg6sH64FRPnmwtq5ahJG/3jGuk4woWw==', '顾*舟',
  'ID_CARD', '5Wdtg9fOZ5TZiHqFB+1RrQn5yFEoUSV++aGLEG/74QRumMNpt3ENAPiE85phpQ==', 'c2a4bfa46d8e8af6112a3b8cca3db71585d58589a9d60a0aeaa16ae122647482', '110***********1454',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 21 DAY), 0, DATE_SUB(NOW(), INTERVAL 11 DAY),
  DATE_SUB(NOW(), INTERVAL 26 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9011000000000000003, 9010000000000000001, 'bCyKaxFpB9jS7lXfzMgjeQ1/O354Gvy1NFsOsU937kLGeaBnHw==', '沈*白',
  'ID_CARD', '26YMHa0+wLAUgMWwBSyntzwfwOKcp+WfN1j+rO71kXYN8AmkexQFTHlz/3QseA==', '00b14e866abdce99d10dfcc18c28fb9b11c4f7d19aecc23e6f4c7296f6922ea2', '110***********0633',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 22 DAY), 0, DATE_SUB(NOW(), INTERVAL 12 DAY),
  DATE_SUB(NOW(), INTERVAL 27 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9011000000000000004, 9010000000000000002, '9MrnohFbd43FkgkAxwAWoX0aB45OvmYXgOmSEV0b/8Fqmh74lA==', '苏*航',
  'ID_CARD', 'XX8JG/0zi9k51VWuLV93RLQLcFJXc0y9HUGemDowAwvrAJibZLQTN0QmfKhw2Q==', 'ea07c330c583a9841bc1aa165efacba724d2e4dffea83c9c73cb53130eddc305', '310***********2336',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 23 DAY), 1, DATE_SUB(NOW(), INTERVAL 13 DAY),
  DATE_SUB(NOW(), INTERVAL 28 DAY), NOW(), 9010000000000000002, 9010000000000000002, 0, 0),
(9011000000000000005, 9010000000000000002, 'mifdlCTJ8E1JwSodfnhEjv/TH6XE52+lhxVpnSzNwIbYX7G7uQ==', '许*和',
  'ID_CARD', 'Xp0OE1AgdhCLS3aL5tgn4Z+0/109E0bxQpPMypA2WeT2EFyQKkQ11NwOWR5OYg==', 'c02c8be84c67f14580598f73b305e8577338f0ef0354dfd05e0733d3d5353ee4', '310***********1181',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 24 DAY), 0, DATE_SUB(NOW(), INTERVAL 14 DAY),
  DATE_SUB(NOW(), INTERVAL 29 DAY), NOW(), 9010000000000000002, 9010000000000000002, 0, 0),
(9011000000000000006, 9010000000000000002, 'vx64MKe4mrcxp6SZ0bQCgWMhOZYGfgSRiMxAMobDj4K5+mPAqQ==', '薛*山',
  'ID_CARD', 'No7psnCoyi4TX9zXjJz3HwPOBfwA0AT/L2y+n6mgq9ijw8QGzDr9sM0AKKIUQA==', 'c5577a9a80330b3c6ff47d2772e8efd8c11408f2223f62603fbc1e545d14a967', '310***********0729',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 25 DAY), 0, DATE_SUB(NOW(), INTERVAL 15 DAY),
  DATE_SUB(NOW(), INTERVAL 30 DAY), NOW(), 9010000000000000002, 9010000000000000002, 0, 0),
(9011000000000000007, 9010000000000000003, 'UYAGEV/kOEh9gkKxKNCrGSJviDTJtKqsBA5Ln4XM7UI5y8SR+w==', '江*野',
  'ID_CARD', 'l9BSgrzwQGfCXYxkR6krrpAl3UOp+DyR0SAnMUk/YxjxFkVGWT0O3fxCBtFJ9w==', 'c14e759428726169f7b102acf7069caedf4b4c255497cf74153bfdea0942a040', '330***********0163',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 26 DAY), 1, DATE_SUB(NOW(), INTERVAL 16 DAY),
  DATE_SUB(NOW(), INTERVAL 31 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9011000000000000008, 9010000000000000003, '7F/snXSmvEJIGeptVKzX2ehQwlDo+GabzV0VunPOMwY08A==', '宋*',
  'ID_CARD', 'pIAcBL/pbuplaE0+LcZ17X0XVfbu9VLpCbCqHh7HeN5RQaQCAaXrNQBx4WETCg==', '0aed80fb20971ad9745fe8788f162c97bc4ccd7cc9f18a93f67ffd6e647096a0', '330***********0949',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 27 DAY), 0, DATE_SUB(NOW(), INTERVAL 17 DAY),
  DATE_SUB(NOW(), INTERVAL 32 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9011000000000000009, 9010000000000000003, 'ijdpwSlLSI62pFMOJLvn3+WMtLzekqfGzmxtCxaLkETSL8eciA==', '柳*安',
  'ID_CARD', '3/vjMFWGRJEriTOukpAIHCn3adIQK0ZzZ6uOM9DlXYqzNV4EmkxspNcWbYsXbQ==', 'c5c905eac3019452026424f3ee440536f7722eb086a351b4820a1a7f9c2f7896', '330***********0519',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 28 DAY), 0, DATE_SUB(NOW(), INTERVAL 18 DAY),
  DATE_SUB(NOW(), INTERVAL 33 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9011000000000000010, 9010000000000000004, 'JT98sRjvgT2oW6RkRx3mnxizcsPQeUbOXegsIUZ1+axfO/wArQ==', '傅*年',
  'ID_CARD', 'uvNcrLUlsngXwuRN8ofGQYHgJpjFINlR7vEF7t5UZ99q6grQy/fRNjl8BCUzpQ==', 'a2585cbde9dad0f33e63e81f493838246ea294e3681f115bf99db870f86565fb', '440***********2034',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 29 DAY), 1, DATE_SUB(NOW(), INTERVAL 19 DAY),
  DATE_SUB(NOW(), INTERVAL 34 DAY), NOW(), 9010000000000000004, 9010000000000000004, 0, 0),
(9011000000000000011, 9010000000000000004, 'V0fSaY68zUBA8URPnWz4K8G+WaZOmJFHX2UxqX5BOpAxDg==', '白*',
  'ID_CARD', 'OFmzF8xPmmFyFr+KgshjcdY/UxKiRNYGyZ0RtW1nr2bkyD4wat+vj0kndxBs0Q==', '4d78ef493c7d42a8097d645ccb0ca25a412e1fd3f63b949ebf5debbe083c2dea', '440***********1375',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 30 DAY), 0, DATE_SUB(NOW(), INTERVAL 20 DAY),
  DATE_SUB(NOW(), INTERVAL 35 DAY), NOW(), 9010000000000000004, 9010000000000000004, 0, 0),
(9011000000000000012, 9010000000000000004, 'PdIIu2lUcQqpIgGyCkjHnpPq5juTX1JWfSONuB1zuvDoBkDUfg==', '崔*微',
  'ID_CARD', 'j+UbNfbqrJox1ju15KbMER1Eo+QT/E0AbdnU/Oe1CmEGE998eRi+Cph7lxBCzQ==', '1c243777352c8ae71fe09d2358581a2c4a50ca5378e8d23cb54526745e4c95d5', '440***********0501',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 31 DAY), 0, DATE_SUB(NOW(), INTERVAL 21 DAY),
  DATE_SUB(NOW(), INTERVAL 36 DAY), NOW(), 9010000000000000004, 9010000000000000004, 0, 0),
(9011000000000000013, 9010000000000000005, '6nJaJlaNaqq8eiOsqPr9LwbzZ04Mkm9TkYeuearHmgyi+RwsKg==', '邵*川',
  'ID_CARD', 'yZTKb3DDc3luv1BU43yxrFnnVaIe4P4oX9W7s0gOCKIXumTX38C2dWSXHV7d8g==', '763339e878486acbf09ebf6be53306c8a098cc04ec25e270675f9f4a22c84bf8', '510***********0880',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 32 DAY), 1, DATE_SUB(NOW(), INTERVAL 22 DAY),
  DATE_SUB(NOW(), INTERVAL 37 DAY), NOW(), 9010000000000000005, 9010000000000000005, 0, 0),
(9011000000000000014, 9010000000000000005, 'gY+CVUAwUOPibKWwh/6xZFdXdVLb/m36nN1GmtJdoz51JA==', '元*',
  'ID_CARD', 'UgRdzMryR7EQANlaz/JL5eTCXMKXEBZ6hr4CHmWaN+G290i4nyOa7gXBoQqfvw==', '3e927fea80dc88509a33a4df0fa0930b7315843c46dd108b4add764fdb426f17', '510***********176X',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 33 DAY), 0, DATE_SUB(NOW(), INTERVAL 23 DAY),
  DATE_SUB(NOW(), INTERVAL 38 DAY), NOW(), 9010000000000000005, 9010000000000000005, 0, 0),
(9011000000000000015, 9010000000000000005, 'PxVAX6qfs1FvEfGPwmj/jJ8DIIVf0CCU0tFqMZQagnSaWQ==', '尹*',
  'ID_CARD', 'SdhpA3Hq7ofbH+GaGWS+bw7vxgPpfnpGIbTlH5CenWkg3dYXwExyaEuYhMk4xQ==', 'b27246599a56f68f614ca96b2aa3bbd1d9711ea7bbfec87249c95b30726fbba8', '510***********0242',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 34 DAY), 0, DATE_SUB(NOW(), INTERVAL 24 DAY),
  DATE_SUB(NOW(), INTERVAL 39 DAY), NOW(), 9010000000000000005, 9010000000000000005, 0, 0),
(9011000000000000016, 9010000000000000006, 'vUL9tn6S0nQ1WNuKG56Pf36DpdMeks3ZHIYmew+Rz1UU1g==', '岑*',
  'ID_CARD', 'R+z/c09hDdPiP0eZO7DY10V6muTQP4ikKbKPgDUTsLR3FgnyNA2odlFTFj3zkg==', '7f6ae2116d11e257339655033313b8d93367e421585caa66974a60d54699e394', '320***********1196',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 35 DAY), 1, DATE_SUB(NOW(), INTERVAL 25 DAY),
  DATE_SUB(NOW(), INTERVAL 40 DAY), NOW(), 9010000000000000006, 9010000000000000006, 0, 0),
(9011000000000000017, 9010000000000000006, 'sfTlrtLG9GKV93SSVcEiJHxVLWORBYRYahbI15WPF8ACZmKRiA==', '罗*尘',
  'ID_CARD', 'aHK5C0MpAuH9DjYdcug5ohG/lYjZLEhlJTMvOaHLSQt9cXUmboAn39+s/XfGxA==', '1b251623b55f2e997e8c9dbc9116623138434a0ec3b91afb2d81fee5d9055b73', '320***********160X',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 36 DAY), 0, DATE_SUB(NOW(), INTERVAL 26 DAY),
  DATE_SUB(NOW(), INTERVAL 41 DAY), NOW(), 9010000000000000006, 9010000000000000006, 0, 0),
(9011000000000000018, 9010000000000000006, 'GAXOJRtdwGIdfbcxTYiPCL4s1/Rd+Gf6+xN+MKcfsUnlrOTsfQ==', '侯*澜',
  'ID_CARD', 'ODRj+lpe+fVx50J6ux+OrR9qT5ip3Hopxgs7hkbLtlCPSP4Y4mFFHI5mEFJQow==', 'edc01c7d95fe08bc1d557d181944f9347443c5ad5ae693dbaa3d5dd9594b0fc0', '320***********0421',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 37 DAY), 0, DATE_SUB(NOW(), INTERVAL 27 DAY),
  DATE_SUB(NOW(), INTERVAL 42 DAY), NOW(), 9010000000000000006, 9010000000000000006, 0, 0),
(9011000000000000019, 9010000000000000007, 'en2WQN4hkWKnyYvGrnNA9d1V3Oo37zEl4pC7f3mri+bCLXpagg==', '孟*光',
  'ID_CARD', 'WCLMnD+VBZOpS99k08MDBurNqlK5Ji1pxKsHJCvYYl1eXVnK70yKkvdo2/V1cg==', 'cd74809a553327c9657562ceb2ec1ddbaacbb2eb2615cc6659773090b2b76b5d', '110***********0716',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 38 DAY), 1, DATE_SUB(NOW(), INTERVAL 28 DAY),
  DATE_SUB(NOW(), INTERVAL 43 DAY), NOW(), 9010000000000000007, 9010000000000000007, 0, 0),
(9011000000000000020, 9010000000000000007, '1/fU3i1U1v2KhvMjmxNCgl4WA1q+B1HaGK2WFhwRbiJCYw==', '万*',
  'ID_CARD', 'WgqdS6gDRkLWaH+4+CEfj89mAUkI94BqEH6nb0NcSrxehDDSA91IqrC1Fkm4wg==', 'ee35c7b0d99b7d37609a2ab7ae2bf44b87f359399919e8d543544469d7ad9734', '110***********1956',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 39 DAY), 0, DATE_SUB(NOW(), INTERVAL 29 DAY),
  DATE_SUB(NOW(), INTERVAL 44 DAY), NOW(), 9010000000000000007, 9010000000000000007, 0, 0),
(9011000000000000021, 9010000000000000007, 'rS9CTq/+XXNOrvpVyp7LErSEAfHIWCEvhs0lRn+caeUfpKTpJA==', '章*明',
  'ID_CARD', 'J0n1STf3EsPn6PU8xmVJzKygE2yTjKK20uroHPLNvLurK3NTPccGQsRj/3SYVw==', 'cee0f622c40928019629bcbdd7a69aeb6fe54e1edb54140f3ccfa331a777483b', '110***********0295',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 40 DAY), 0, DATE_SUB(NOW(), INTERVAL 30 DAY),
  DATE_SUB(NOW(), INTERVAL 45 DAY), NOW(), 9010000000000000007, 9010000000000000007, 0, 0),
(9011000000000000022, 9010000000000000008, '9G7TqPflMe1ROpUO6CAVcAbbZxs3ZihOwuesXy7dttF6mz6nRA==', '施*堂',
  'ID_CARD', 'CGCx9A3uOJvjbK4xqMBLxb2mn8kAwS4XSlRt1NDNl8Y2ZpIyoPoMBVx0yi+1Ag==', '6e5a39837b2bf7720c541230fa53c6dd6f7300710abb913d17795c54051464bc', '330***********1330',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 41 DAY), 1, DATE_SUB(NOW(), INTERVAL 31 DAY),
  DATE_SUB(NOW(), INTERVAL 46 DAY), NOW(), 9010000000000000008, 9010000000000000008, 0, 0),
(9011000000000000023, 9010000000000000008, 'tby4xph429NJKglrhWVNVRnMZsQK3Dr8eqF/c3KIL1Yje/H+bg==', '简*竹',
  'ID_CARD', '9ErbznNSDFAhMgDawEXFd/0X8nhhRzTXOwPWqCUMckgzuLW8jlw1l3CFhl4AwQ==', '6c8540cb6793fce054a15dc471c6c5f4686937434f4d3f1a2c9abb0b9b5c8d96', '330***********0476',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 42 DAY), 0, DATE_SUB(NOW(), INTERVAL 32 DAY),
  DATE_SUB(NOW(), INTERVAL 47 DAY), NOW(), 9010000000000000008, 9010000000000000008, 0, 0),
(9011000000000000024, 9010000000000000008, '0iPPlpEZJ5z1PgyIqYSho7VQwEKqT+vW6CtvAXGeH4m/8gZUwQ==', '谷*眠',
  'ID_CARD', 's6F3JuI3tskckqbYyq7t+rlJEa3IQXSQ3dBWPPnDhOjSofImr8K9j0oET4aCzg==', '4fe3e3eb1cb121897af8d78ed195cf4f7e4dc6dd899296a4858055aca6ea3910', '330***********1810',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 43 DAY), 0, DATE_SUB(NOW(), INTERVAL 33 DAY),
  DATE_SUB(NOW(), INTERVAL 48 DAY), NOW(), 9010000000000000008, 9010000000000000008, 0, 0),
(9011000000000000025, 9010000000000000009, 'D07INAITdsepPNBI1Z/t72Ed+3HkHTmqrw4OQxqtrnxMzjZBxw==', '席*欢',
  'ID_CARD', 'envjzKkUC+X+QlVEZffcaaQRXgB2t6HEJmaAyMxGF6ThY6QDP9kzw9O4YcMytg==', 'f8bf4fb32bb712b7bedab9aed8497898a4ae776a1e92306e1a278c04a5fa4278', '510***********1043',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 44 DAY), 1, DATE_SUB(NOW(), INTERVAL 34 DAY),
  DATE_SUB(NOW(), INTERVAL 49 DAY), NOW(), 9010000000000000009, 9010000000000000009, 0, 0),
(9011000000000000026, 9010000000000000010, 'nVtiaagZi57p4gkajwXxt2fNPYm1sF/7X/uu+eeL0rxsdXnUAQ==', '阮*禾',
  'ID_CARD', '4L3+kg0FQ+nisrSOqrdautsU5gJBWi9dsG8S3Ci8d+E9wlUll9IIN1xd9jTswA==', 'cab8a1b615a5256c3271881208c01c145d0d0e3256def4ed4200be785af63adf', '320***********0129',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 45 DAY), 0, DATE_SUB(NOW(), INTERVAL 35 DAY),
  DATE_SUB(NOW(), INTERVAL 50 DAY), NOW(), 9010000000000000010, 9010000000000000010, 0, 0),
(9011000000000000027, 9010000000000000011, 'kzrdwGLgr7Zz4QAtEdTtxMZR7jBTeMyoWwPbMAgKR9F1jg==', '殷*',
  'ID_CARD', 'O4mg9g2K8Pbca4n9Q4Aog7lSotW3z3CglFUx5Ll5M3aDGPxIBZasreTWqSf0ug==', '958faa7c322513c8d274ea2ff9d0ac4164de9c0bce489776628730e2a1f65556', '440***********1576',
  'FAILED', 'THIRD_PARTY', NULL, 0, NULL,
  DATE_SUB(NOW(), INTERVAL 51 DAY), NOW(), 9010000000000000011, 9010000000000000011, 0, 0),
(9011000000000000028, 9010000000000000012, 'OIPwaFP8nCf7w1QA4XGLWcpOs/niBLeiLq02Zw+Qsov0/iB8cg==', '陆*回',
  'ID_CARD', 'JMpWF3Z4fzfzZprKjy3xkjjKchnchE+D3MB/kKp4nhkgm1vwIOWPVSv3GwyXcA==', '9ef5ca6d69cd2aa2b26d2d6ec1bbfcc667e38093164c88d0afb456bdff2c84c6', '110***********0652',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 47 DAY), 1, DATE_SUB(NOW(), INTERVAL 37 DAY),
  DATE_SUB(NOW(), INTERVAL 52 DAY), NOW(), 9010000000000000012, 9010000000000000012, 0, 0),
(9011000000000000029, 9010000000000000013, 'r15d7YiflnVJZRWIo+1pdZsKWZiXTxJINXFEvZgmMGXVFg==', '汤*',
  'ID_CARD', 'XUGIMR1+8fpCRMpC0qpFbNTdrYk8Y3fZZBls412emjaADpugt8LfKSnnFfzuFw==', 'd0437988968246f99fc123d2e9efc3bce0ca8ff83711830fc12f80b58b6b00aa', '330***********0318',
  'UNVERIFIED', NULL, NULL, 0, NULL,
  DATE_SUB(NOW(), INTERVAL 53 DAY), NOW(), 9010000000000000013, 9010000000000000013, 0, 0),
(9011000000000000030, 9010000000000000014, 'at4abi63y6+Tzi0CPtHeycAZIdibATZV79FzXtZ/hMhnLNyt9g==', '戚*山',
  'ID_CARD', 'gG3C3N5lQP52asqrBNFt7FJXRTkpIW9T23gtPNfDi+OLfta5LKZrYbrLDaiZfA==', '8d89547fc8cda3318895320e42087609f0c1fff962f63c58e055e82c966a1cd7', '330***********0982',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 49 DAY), 0, DATE_SUB(NOW(), INTERVAL 39 DAY),
  DATE_SUB(NOW(), INTERVAL 54 DAY), NOW(), 9010000000000000014, 9010000000000000014, 0, 0),
(9011000000000000031, 9010000000000000015, 'mMFKJRX/ek1nPgnLppcs+nWyo08/FDr3wNmXVJgIrLqKJQ==', '桑*',
  'ID_CARD', 'CnVrGI2WiMHEY1D5Lcx9kmOLtycuVz52wbpw1MN7xxSyEOYI8qH9t7ot1cw5WQ==', 'fd6e3aa4e841393eac06e988e884f8d7cf1ea61050671aa8f020eb246b263328', '510***********1434',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 50 DAY), 1, DATE_SUB(NOW(), INTERVAL 40 DAY),
  DATE_SUB(NOW(), INTERVAL 55 DAY), NOW(), 9010000000000000015, 9010000000000000015, 0, 0),
(9011000000000000032, 9010000000000000016, 'N/2xQ4ciwmuG5bPDrDPpSlbilRet+JZ3UumWlddwsdVimx0leg==', '贺*亭',
  'PASSPORT', 'QymOkpv6CRJHuPE2Kt8jjmMwBRfxg0ebHZnijwvRc1EH/hw+TQ==', 'a45f778a08635fb77c31455eb4da7ad8602059f69b2e456924c2d0a9055d23ac', 'E48**1376',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 51 DAY), 0, DATE_SUB(NOW(), INTERVAL 41 DAY),
  DATE_SUB(NOW(), INTERVAL 56 DAY), NOW(), 9010000000000000016, 9010000000000000016, 0, 0),
(9011000000000000033, 9010000000000000017, '+hHYqgl5aXZoH0bE8pHdT0qvaJOD/5N3PaIqVNgYERxzTBN7uA==', '苗*忧',
  'ID_CARD', 'nFZXD2KzeMA+6FVjALvAu8JqR8NMxVqBt87REsgjYM2WP+oCRRIwtQKZ7/ATXw==', 'cd8f13405e6352712851b64e8979ea30f825121690137a9d272ce0abb7724c9f', '110***********1124',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 52 DAY), 0, DATE_SUB(NOW(), INTERVAL 42 DAY),
  DATE_SUB(NOW(), INTERVAL 57 DAY), NOW(), 9010000000000000017, 9010000000000000017, 0, 0),
(9011000000000000034, 9010000000000000018, '5mbfOJ5TsIIWDmapUdUPefOWPCr8oWdd/ffDkMo1Ev5y4TuxCw==', '翟*冰',
  'ID_CARD', 'sK7vzDe0PKSLPXBlPJRQTUO3EjQhjQ/dJItLc08oVclWdnusxK8UYL9fx+ph6g==', 'e0a822315d7be14a026bcdd4357cd9416c507e37c9624c755f24dafb732ec176', '320***********0204',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 53 DAY), 1, DATE_SUB(NOW(), INTERVAL 43 DAY),
  DATE_SUB(NOW(), INTERVAL 58 DAY), NOW(), 9010000000000000018, 9010000000000000018, 0, 0),
(9011000000000000035, 9010000000000000019, 'pz/1ubxmxBilixDW3hnQ/FJc12x0Jth5MHjgdJdAD5MIy5Q04g==', '安*宁',
  'HK_MACAO_PASS', 'LFrUXnkDo33Q4DQamsQ2U6PdCBpo1+09RvDBOo3JwuGsH3wWvw==', '7e30c3d1ec22e1bad0c6a8eff40021309c5cb6dad12c41d2c1ac6e05552d66da', 'H10**3456',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 54 DAY), 0, DATE_SUB(NOW(), INTERVAL 44 DAY),
  DATE_SUB(NOW(), INTERVAL 59 DAY), NOW(), 9010000000000000019, 9010000000000000019, 0, 0),
(9011000000000000036, 9010000000000000020, 'h6EcU88jBTZqOExh1lMwSg45xnx/lcbfR5KOLEtqoGqIdXKdnw==', '滕*风',
  'ID_CARD', 'Uq5E5jCA8vA3Nz+gpWsmvzguVk4R905dfIu8Ohiwb5d5t654XvRdEVdNbKpcow==', '95512c796b0461620af1d825d84c0b05cbc550c0053409a628bd81bd7dc90b06', '440***********0772',
  'VERIFIED', 'MANUAL_AUDIT', DATE_SUB(NOW(), INTERVAL 55 DAY), 0, DATE_SUB(NOW(), INTERVAL 45 DAY),
  DATE_SUB(NOW(), INTERVAL 60 DAY), NOW(), 9010000000000000020, 9010000000000000020, 0, 0);

-- =====================================================================
-- 二、活动 / 场次 / 票种
-- ---------------------------------------------------------------------
-- 覆盖 event.status 五态 + event_type 三型（E1/E2 为 V12 已有，本文件只引用）：
--   E1  夏日漫展·幻境嘉年华（V12 已有，ON_SALE/TICKET）
--   E2  冬日漫展·星光剧场（V12 已有，ON_SALE/TICKET）
--   E3  春日樱见·漫展嘉年华  ON_SALE / MIXED（售票 + 报名，本文件主力活动）
--   E4  国风动漫嘉年华·上海站 ON_SALE / SIGNUP（纯报名，无票种）
--   E5  冬季漫展·预热场      DRAFT 草稿（管理端新建态）
--   E6  星海漫展·待审核      PENDING_REVIEW（演示送审 → 审批流）
--   E7  秋季漫展·已下架      OFF_SHELF
--   E8  夏日漫展·第六届      FINISHED（-35/-34 天，核销与报表数据源）
--   E9  冬日快闪·已结束      FINISHED（-65 天）
--   E10 春日漫展·已结束      FINISHED（-95/-94 天）
--   E11 跨年特别场·已结束    FINISHED（-125 天）
--
-- ⚠ 为什么新活动用**固定日期**而不是 CURDATE() 相对日期：
--   ticket.qr_token 的签名内容含过期戳（QrTokenService 的 {v,t,k,e}），
--   而签名串是在生成 SQL 时算好的。若场次日期随 CURDATE 漂移，
--   种子里的签名串就会与 ticket.expire_time 对不上，扫码核销直接 40510。
--   故 E3~E11 锚定固定日期（V12 的 E1/E2 仍是相对日期，不影响本文件签名）。
-- =====================================================================

INSERT IGNORE INTO `event` (
  `id`, `title`, `subtitle`, `cover_url`, `event_type`,
  `start_time`, `end_time`, `city`, `venue`, `address`,
  `longitude`, `latitude`, `area`,
  `detail_rich`, `rule_tips`, `announcement`,
  `status`, `publish_time`, `off_shelf_time`, `sort`, `view_count`, `remark`,
  `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(
  9001000000000000011, '春日樱见·漫展嘉年华（演示活动）',
  '售票 + 报名双通道，含摊位、通告与志愿者招募',
  '/api/public/file/cover/202610/demo-summer.png', 'MIXED',
  '2026-12-19 09:00:00', '2026-12-20 20:00:00',
  '上海', '国家会展中心（上海）2 号馆', '上海市青浦区崧泽大道 333 号',
  121.289500, 31.187800, '18000',
  '<p>本活动为<b>演示数据</b>，不构成真实交易凭证。</p><p>本场为售票与报名混合型：门票按天购买，另开放志愿者与 COSER 自由行报名通道。</p><ul><li>普通票按天入场，VIP 双日票两日通用；</li><li>每单最多 6 张，每张票须绑定不同实名；</li><li>志愿者 / COSER 需通过资质审核后领取电子通行证，免门票。</li></ul>',
  '1. 一票一证，入场需携带证件原件；<br/>2. 退票不退库存；<br/>3. 本活动为系统演示用途。',
  '【演示公告】本活动含早鸟票（已售罄）与停售票档，用于演示库存与票种状态。',
  'ON_SALE', NOW(), NULL, 120, 0,
  '演示种子数据（非真实运营活动）', 1, 1, 0, 0
),
(
  9001000000000000012, '国风动漫嘉年华·上海站（演示活动）',
  '纯报名制：摊位申请、社团展、媒体登记',
  '/api/public/file/cover/202610/demo-winter.png', 'SIGNUP',
  '2026-11-14 10:00:00', '2026-11-15 18:00:00',
  '上海', '上海世博展览馆 H3 馆', '上海市浦东新区世博大道 1099 号',
  121.489700, 31.183600, '9000',
  '<p>本活动为<b>演示数据</b>。</p><p>本场<b>只开放报名、不售票</b>：摊位与社团展位需提交资质材料，媒体登记需提供从业证明。</p>',
  '1. 报名通过后颁发电子凭证，凭编码核销；<br/>2. 材料需真实有效，审核不通过将退回并可修改后重提；<br/>3. 本活动为系统演示用途。',
  NULL,
  'ON_SALE', NOW(), NULL, 110, 0,
  '演示种子数据（SIGNUP 型，无 ticket_type）', 1, 1, 0, 0
),
(
  9001000000000000013, '冬季漫展·预热场（演示草稿）',
  '尚未提交审核的管理端草稿',
  '/api/public/file/cover/202610/demo-summer.png', 'TICKET',
  '2027-02-06 09:00:00', '2027-02-07 18:00:00',
  '北京', '国家会议中心 4 号馆', '北京市朝阳区天辰东路 7 号',
  116.380000, 39.998000, '6000',
  '<p>草稿态演示：草稿活动<b>不会出现在 C 端首页</b>，仅管理端列表可见。</p>',
  NULL, NULL,
  'DRAFT', NULL, NULL, 50, 0,
  '演示 DRAFT 态', 1, 1, 0, 0
),
(
  9001000000000000014, '星海漫展·审核中（演示待审核）',
  '已送审，等待超级管理员审批',
  '/api/public/file/cover/202610/demo-winter.png', 'TICKET',
  '2027-03-20 09:00:00', '2027-03-21 18:00:00',
  '广州', '广交会展馆 B 区', '广州市海珠区阅江中路 380 号',
  113.324000, 23.106000, '7500',
  '<p>PENDING_REVIEW 态演示：运营提交后进入审批流，超管可在「活动管理 → 待审核」审批。</p>',
  NULL, NULL,
  'PENDING_REVIEW', NULL, NULL, 45, 0,
  '演示 PENDING_REVIEW 态', 1, 1, 0, 0
),
(
  9001000000000000015, '秋季漫展·已下架（演示）',
  '曾上架，现已手动下架',
  '/api/public/file/cover/202610/demo-summer.png', 'TICKET',
  '2026-08-21 09:00:00', '2026-08-23 18:00:00',
  '成都', '中国西部国际博览城 3 号馆', '成都市天府新区福州路东段',
  104.070000, 30.412000, '5200',
  '<p>OFF_SHELF 态演示：活动已结束档期但状态为「已下架」，C 端列表不再展示。</p>',
  NULL, NULL,
  'OFF_SHELF', DATE_SUB(NOW(), INTERVAL 60 DAY), DATE_SUB(NOW(), INTERVAL 42 DAY), 40, 0,
  '演示 OFF_SHELF 态', 1, 1, 0, 0
),
(
  9001000000000000016, '夏日漫展·第六届（往届存档）',
  '已结束活动：核销、退款与报表的数据源',
  '/api/public/file/cover/202610/demo-summer.png', 'MIXED',
  '2026-09-05 09:00:00', '2026-09-06 18:00:00',
  '上海', '国家会展中心（上海）1 号馆', '上海市青浦区崧泽大道 333 号',
  121.288970, 31.187400, '12000',
  '<p>往届存档：核销记录、退款流水、销量报表均取自本活动。</p>',
  NULL,
  '【存档】本届累计售出 504 张，退款 3 笔。',
  'FINISHED', DATE_SUB(NOW(), INTERVAL 70 DAY), DATE_SUB(NOW(), INTERVAL 34 DAY), 30, 1286,
  '演示 FINISHED 态（历史数据）', 1, 1, 0, 0
),
(
  9001000000000000017, '冬日快闪·已结束（往届存档）',
  '单日快闪，售罄',
  '/api/public/file/cover/202610/demo-winter.png', 'TICKET',
  '2026-08-07 10:00:00', '2026-08-07 18:00:00',
  '杭州', '杭州国际博览中心 3 号馆', '杭州市萧山区奔竞大道 1818 号',
  120.211700, 30.191300, '4500',
  '<p>往届存档：全部票种售罄。</p>', NULL, NULL,
  'FINISHED', DATE_SUB(NOW(), INTERVAL 100 DAY), DATE_SUB(NOW(), INTERVAL 65 DAY), 25, 892,
  '演示 FINISHED 态（历史数据）', 1, 1, 0, 0
),
(
  9001000000000000018, '春日漫展·已结束（往届存档）',
  '两日场，往届数据',
  '/api/public/file/cover/202610/demo-summer.png', 'TICKET',
  '2026-07-10 09:00:00', '2026-07-11 18:00:00',
  '南京', '南京国际博览中心 4 号馆', '南京市建邺区江东中路 300 号',
  118.735000, 32.000000, '9500',
  '<p>往届存档：用于销售趋势报表的更早月份取数。</p>', NULL, NULL,
  'FINISHED', DATE_SUB(NOW(), INTERVAL 130 DAY), DATE_SUB(NOW(), INTERVAL 94 DAY), 20, 1533,
  '演示 FINISHED 态（历史数据）', 1, 1, 0, 0
),
(
  9001000000000000019, '跨年特别场·已结束（往届存档）',
  '跨年场，往届数据',
  '/api/public/file/cover/202610/demo-winter.png', 'TICKET',
  '2026-06-06 19:00:00', '2026-06-06 23:30:00',
  '上海', '梅赛德斯奔驰文化中心', '上海市浦东新区世博大道 1088 号',
  121.461400, 31.187400, '3200',
  '<p>往届存档：用于销售趋势报表的最早月份取数。</p>', NULL, NULL,
  'FINISHED', DATE_SUB(NOW(), INTERVAL 160 DAY), DATE_SUB(NOW(), INTERVAL 125 DAY), 15, 648,
  '演示 FINISHED 态（历史数据）', 1, 1, 0, 0
);


-- ---------------------------------------------------------------------
-- 场次：覆盖 DATE_MATCH / TIME_WINDOW / ANY_TIME 与 ENABLED / DISABLED
--   S11/S12  E3  春日樱见（+60 / +61 天）
--   S13      E4  国风嘉年华（+14 天，ANY_TIME）
--   S14      E6  星海漫展（DISABLED，演示停用场次不进 C 端详情）
--   S15/S16  E8  往届（-35 / -34 天）
--   S17      E9  往届（-65 天）
--   S18/S19  E10 往届（-95 / -94 天）
--   S20      E11 往届（-125 天，跨夜场 TIME_WINDOW）
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `event_session` (
  `id`, `event_id`, `session_name`, `session_date`,
  `start_time`, `end_time`, `capacity`,
  `checkin_rule`, `checkin_start_time`, `checkin_end_time`, `entry_limit_default`,
  `status`, `sort`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9002000000000000011, 9001000000000000011, '第一天（上午场）', '2026-12-19',
 '2026-12-19 09:00:00', '2026-12-19 17:00:00',
 500, 'DATE_MATCH', NULL, NULL, 1, 'ENABLED', 1, 1, 1, 0, 0),
(9002000000000000012, 9001000000000000011, '第二天（全天场）', '2026-12-20',
 '2026-12-20 09:00:00', '2026-12-20 20:00:00',
 500, 'DATE_MATCH', NULL, NULL, 1, 'ENABLED', 2, 1, 1, 0, 0),
(9002000000000000013, 9001000000000000012, '开展日（全天场）', '2026-11-14',
 '2026-11-14 10:00:00', '2026-11-14 18:00:00',
 300, 'ANY_TIME', '2026-11-14 08:00:00', '2026-11-14 19:00:00',
 1, 'ENABLED', 1, 1, 1, 0, 0),
(9002000000000000014, 9001000000000000014, '待定场次（已停用）', '2027-03-20',
 '2027-03-20 09:00:00', '2027-03-20 18:00:00',
 200, 'DATE_MATCH', NULL, NULL, 1, 'DISABLED', 1, 1, 1, 0, 0),
(9002000000000000015, 9001000000000000016, '第一天', '2026-09-05',
 '2026-09-05 09:00:00', '2026-09-05 18:00:00',
 300, 'DATE_MATCH', NULL, NULL, 1, 'ENABLED', 1, 1, 1, 0, 0),
(9002000000000000016, 9001000000000000016, '第二天', '2026-09-06',
 '2026-09-06 09:00:00', '2026-09-06 18:00:00',
 300, 'DATE_MATCH', NULL, NULL, 1, 'ENABLED', 2, 1, 1, 0, 0),
(9002000000000000017, 9001000000000000017, '开展日（全天场）', '2026-08-07',
 '2026-08-07 10:00:00', '2026-08-07 18:00:00',
 150, 'DATE_MATCH', NULL, NULL, 1, 'ENABLED', 1, 1, 1, 0, 0),
(9002000000000000018, 9001000000000000018, '第一天', '2026-07-10',
 '2026-07-10 09:00:00', '2026-07-10 18:00:00',
 400, 'DATE_MATCH', NULL, NULL, 1, 'ENABLED', 1, 1, 1, 0, 0),
(9002000000000000019, 9001000000000000018, '第二天', '2026-07-11',
 '2026-07-11 09:00:00', '2026-07-11 18:00:00',
 400, 'DATE_MATCH', NULL, NULL, 1, 'ENABLED', 2, 1, 1, 0, 0),
(9002000000000000020, 9001000000000000019, '跨年夜场', '2026-06-06',
 '2026-06-06 19:00:00', '2026-06-06 23:30:00',
 200, 'TIME_WINDOW', '2026-06-06 18:30:00', '2026-06-06 23:45:00',
 1, 'ENABLED', 1, 1, 1, 0, 0);

-- 今日场次（演示核销正向闭环用）：session_date 取相对「今天」，脚本重跑后永远落在当天，
-- 工作台 VER-05（session_date = today）不再为空；checkin_rule = ANY_TIME 不被 40515 挡。
INSERT IGNORE INTO `event_session` (
  `id`, `event_id`, `session_name`, `session_date`,
  `start_time`, `end_time`, `capacity`,
  `checkin_rule`, `checkin_start_time`, `checkin_end_time`, `entry_limit_default`,
  `status`, `sort`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9002000000000000050, 9001000000000000001, '演示今日场（Demo Today）', CURDATE(),
 CONCAT(CURDATE(), ' 00:00:00'), CONCAT(CURDATE(), ' 23:59:59'),
 200, 'ANY_TIME', NULL, NULL, 1, 'ENABLED', 99, 1, 1, 0, 0);


-- ---------------------------------------------------------------------
-- 票种：覆盖 ON_SALE / SOLD_OUT / OFF_SHELF / DRAFT 四种状态
--   库存三列口径：available = total - sold - locked（种子阶段自洽即可，
--   真正的加减由 StockService 维护，本文件只落一个「看起来合理」的快照）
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
-- E3 · 第一天 · 普通票（高热度：已售 380、锁定 35、仅剩 85）
(9003000000000000011, 9001000000000000011, 9002000000000000011, 'SINGLE_SESSION',
 '单日普通票', 'NORMAL', 12800, 15800, '首日入场，含基础周边礼包',
 500, 380, 35, 85, 1, NULL, NULL, 6, 1, NULL, 'PER_TICKET_TYPE', 0,
 '春日樱见首日普通票：仅限第一天场次当日入场一次。',
 '实名核验入场，一票一证；门票一经核销不可再次入场。',
 1, 'ON_SALE', 1, 1, 0, 0),
-- E3 · 第二天 · 普通票
(9003000000000000012, 9001000000000000011, 9002000000000000012, 'SINGLE_SESSION',
 '单日普通票', 'NORMAL', 12800, 15800, '次日入场，含基础周边礼包',
 500, 260, 20, 220, 1, NULL, NULL, 6, 1, NULL, 'PER_TICKET_TYPE', 0,
 '春日樱见次日普通票：仅限第二天场次当日入场一次。',
 '实名核验入场，一票一证。', 2, 'ON_SALE', 1, 1, 0, 0),
-- E3 · 双日 VIP（EVENT_WIDE：session_id 为空，dedup_key 以 0 为哨兵）
(9003000000000000013, 9001000000000000011, NULL, 'EVENT_WIDE',
 '双日 VIP 票', 'VIP', 38800, 45800, '两日通用，含限定周边与快速通道',
 120, 86, 8, 26, 3, NULL, NULL, 6, 1, NULL, 'PER_EVENT', 0,
 '双日 VIP 票：两日均可入场，每日限入场一次（共 3 次）；含限定周边与快速通道。',
 '实名核验入场；VIP 每日可入场一次，两日共 3 次，不可转让。', 3, 'ON_SALE', 1, 1, 0, 0),
-- E3 · 早鸟票（SOLD_OUT：售罄态，C 端置灰）
(9003000000000000014, 9001000000000000011, 9002000000000000011, 'SINGLE_SESSION',
 '首日早鸟票', 'NORMAL', 9800, 12800, '限量 100 张，已售罄',
 100, 100, 0, 0, 1, DATE_SUB(NOW(), INTERVAL 20 DAY), DATE_ADD(CURDATE(), INTERVAL 30 DAY),
 6, 1, NULL, 'PER_TICKET_TYPE', 0,
 '早鸟票：限量发售，售完即止，不可补票。',
 '实名核验入场，一票一证。', 4, 'SOLD_OUT', 1, 1, 0, 0),
-- E3 · 团体票（OFF_SHELF：已停售，但库存未售出）
(9003000000000000015, 9001000000000000011, 9002000000000000012, 'SINGLE_SESSION',
 '社团团体票', 'NORMAL', 19800, 22800, '10 人起购，已停止售卖',
 200, 0, 0, 200, 1, DATE_SUB(NOW(), INTERVAL 10 DAY), DATE_SUB(NOW(), INTERVAL 2 DAY),
 6, 1, NULL, 'PER_TICKET_TYPE', 0,
 '社团团体票：面向 10 人以上社团的打包票，需联系客服开票。',
 '团体票需统一联系人，需实名核验入场。', 5, 'OFF_SHELF', 1, 1, 0, 0),
-- E6 · 待审核票种（DRAFT）
(9003000000000000022, 9001000000000000014, 9002000000000000014, 'SINGLE_SESSION',
 '星海漫展预售票（草稿）', 'NORMAL', 12800, NULL, '审核通过后开售',
 200, 0, 0, 200, 1, NULL, NULL, 6, 1, NULL, 'PER_TICKET_TYPE', 0,
 'DRAFT 态演示：票种未发布，C 端不可见。', NULL, 1, 'DRAFT', 1, 1, 0, 0),
-- E8 往届 · 第一天票（几乎售罄）
(9003000000000000016, 9001000000000000016, 9002000000000000015, 'SINGLE_SESSION',
 '往届单日票', 'NORMAL', 11800, 14800, '已结束，仅作存档展示',
 300, 298, 0, 2, 1, NULL, '2026-08-20 23:59:59', 6, 1, NULL, 'PER_TICKET_TYPE', 0,
 '往届票档（存档）。', '存档数据，不可再售。', 1, 'OFF_SHELF', 1, 1, 0, 0),
-- E8 往届 · 第二天票
(9003000000000000017, 9001000000000000016, 9002000000000000016, 'SINGLE_SESSION',
 '往届单日票', 'NORMAL', 11800, 14800, '已结束，仅作存档展示',
 300, 241, 0, 59, 1, NULL, '2026-08-20 23:59:59', 6, 1, NULL, 'PER_TICKET_TYPE', 0,
 '往届票档（存档）。', '存档数据，不可再售。', 2, 'OFF_SHELF', 1, 1, 0, 0),
-- E8 往届 · 双日 VIP（entry_limit=3，用于演示多次入场核销）
(9003000000000000023, 9001000000000000016, NULL, 'EVENT_WIDE',
 '往届双日 VIP 票', 'VIP', 36800, 42800, '两日通用，可每日入场一次',
 60, 41, 0, 19, 3, NULL, DATE_SUB(NOW(), INTERVAL 40 DAY), 6, 1, NULL, 'PER_EVENT', 0,
 '往届 VIP 票档（存档）：两日共 3 次入场。', '存档数据。', 3, 'OFF_SHELF', 1, 1, 0, 0),
-- E9 往届 · 快闪票（售罄）
(9003000000000000018, 9001000000000000017, 9002000000000000017, 'SINGLE_SESSION',
 '冬日快闪票', 'NORMAL', 8800, NULL, '已结束，售罄',
 150, 150, 0, 0, 1, NULL, '2026-07-15 23:59:59', 6, 1, NULL, 'PER_TICKET_TYPE', 0,
 '往届票档（存档）。', '存档数据。', 1, 'OFF_SHELF', 1, 1, 0, 0),
-- E10 往届 · 第一天票
(9003000000000000019, 9001000000000000018, 9002000000000000018, 'SINGLE_SESSION',
 '春日单日票', 'NORMAL', 10800, 13800, '已结束，仅作存档展示',
 400, 372, 0, 28, 1, NULL, '2026-06-25 23:59:59', 6, 1, NULL, 'PER_TICKET_TYPE', 0,
 '往届票档（存档）。', '存档数据。', 1, 'OFF_SHELF', 1, 1, 0, 0),
-- E10 往届 · 第二天票
(9003000000000000020, 9001000000000000018, 9002000000000000019, 'SINGLE_SESSION',
 '春日单日票', 'NORMAL', 10800, 13800, '已结束，仅作存档展示',
 400, 305, 0, 95, 1, NULL, '2026-06-25 23:59:59', 6, 1, NULL, 'PER_TICKET_TYPE', 0,
 '往届票档（存档）。', '存档数据。', 2, 'OFF_SHELF', 1, 1, 0, 0),
-- E11 往届 · 跨年场票
(9003000000000000021, 9001000000000000019, 9002000000000000020, 'SINGLE_SESSION',
 '跨年场票', 'NORMAL', 15800, 18800, '已结束，仅作存档展示',
 200, 176, 0, 24, 1, NULL, '2026-05-20 23:59:59', 6, 1, NULL, 'PER_TICKET_TYPE', 0,
 '往届票档（存档）。', '存档数据。', 1, 'OFF_SHELF', 1, 1, 0, 0);


-- ---------------------------------------------------------------------
-- 首页推广位（banner）：跳转目标与时段演示（⚠️ 2026-10-20 V6 起 position 仅 HOME_TOP，
--   原 EVENT_DETAIL / SIGNUP_TOP 行按新口径并入 HOME_TOP —— 详情图集接管 / 历史无消费方）
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `banner` (
  `id`, `title`, `image_url`, `position`, `jump_type`, `jump_value`, `event_id`,
  `start_time`, `end_time`, `sort`, `status`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9006000000000000011, '春日樱见·漫展嘉年华', '/api/public/file/banner/202610/demo-summer.png', 'HOME_TOP', 'EVENT', '9001000000000000011', 9001000000000000011,
 DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_ADD(CURDATE(), INTERVAL 70 DAY), 10, 'ONLINE', 1, 1, 0, 0),
(9006000000000000012, '国风动漫嘉年华·摊位招募', '/api/public/file/banner/202610/demo-coser-signup.png', 'HOME_TOP', 'EVENT', '9001000000000000012', 9001000000000000012,
 DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_ADD(CURDATE(), INTERVAL 13 DAY), 10, 'ONLINE', 1, 1, 0, 0),
(9006000000000000013, '春日樱见·购票须知', '/api/public/file/banner/202610/demo-verify-notice.png', 'HOME_TOP', 'PAGE', '/pages/event/rule/index?eventId=9001000000000000011', 9001000000000000011,
 DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_ADD(CURDATE(), INTERVAL 70 DAY), 5, 'ONLINE', 1, 1, 0, 0),
(9006000000000000014, '往届回顾（已下线，不应下发）', '/api/public/file/banner/202610/demo-winter.png', 'HOME_TOP', 'EVENT', '9001000000000000016', 9001000000000000016,
 DATE_SUB(NOW(), INTERVAL 40 DAY), DATE_SUB(NOW(), INTERVAL 34 DAY), 1, 'OFFLINE', 1, 1, 0, 0);


-- =====================================================================
-- 三、订单 / 订单明细 / 支付流水
-- ---------------------------------------------------------------------
-- 35 笔订单覆盖 **6 种订单状态全部分支**：
--   PENDING_PAY     007（未到期）/ 011（已过期待关单）/ 016（未到期）
--   CLOSED          008、012（超时未付）/ 029（超时未付）/ 012（运营关单）
--   PAID            001~004、009、010、013~015、017~019、030、031
--   REFUND_APPLYING 006、032、033、034、035（分别对应退款流程的五个阶段）
--   REFUNDED        005（部分退 1 张）、023（全额退）
--   COMPLETED       020~022、024~028（往届活动，全票核销完毕）
--
-- 订单号格式对齐 OrderCreateService：MZ + yyyyMMdd + 8 位随机数字。
-- 下文统一用 CONCAT('MZ', DATE_FORMAT(...)) 生成，保证日期段与 created_at 自洽。
--
-- 金额自洽约定：pay_amount = total_amount - discount_amount；
--               paid_amount = pay_amount（已支付态）或 0（未支付态）；
--               refunded_amount ≤ paid_amount；
--               item_count = Σ 明细 quantity；ticket_count = 实际已出票数。
-- =====================================================================

INSERT IGNORE INTO `order` (
  `id`, `order_no`, `user_id`, `event_id`,
  `total_amount`, `discount_amount`, `pay_amount`, `paid_amount`, `refunded_amount`,
  `item_count`, `ticket_count`, `status`, `pay_type`, `pay_time`, `expire_time`,
  `close_time`, `close_reason`, `finish_time`,
  `contact_name`, `contact_phone_mask`, `user_remark`, `admin_remark`, `source`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
-- --- E1 夏日漫展（V12 活动）+30 天，订单集中在最近 12 天 ---
(9014000000000000001, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 3 DAY), '%Y%m%d'), '10043012'),
 9010000000000000001, 9001000000000000001, 25600, 0, 25600, 25600, 0, 2, 4, 'PAID', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 3 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 3 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '林*晴', '138****1001', '和朋友一起去看展', NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 3 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9014000000000000002, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 6 DAY), '%Y%m%d'), '22114708'),
 9010000000000000002, 9001000000000000001, 38800, 0, 38800, 38800, 0, 1, 1, 'PAID', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 6 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 6 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '许*和', '138****1002', NULL, NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000002, 9010000000000000002, 0, 0),
(9014000000000000003, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 5 DAY), '%Y%m%d'), '33205814'),
 9010000000000000003, 9001000000000000001, 38400, 0, 38400, 38400, 0, 3, 3, 'PAID', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 5 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 5 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '江*野', '138****1003', '两天都去', NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9014000000000000004, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 7 DAY), '%Y%m%d'), '44390176'),
 9010000000000000004, 9001000000000000001, 38400, 0, 38400, 38400, 0, 3, 3, 'PAID', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 7 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 7 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '傅*年', '138****1004', NULL, '已电话确认可入场', 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 7 DAY), NOW(), 9010000000000000004, 9010000000000000004, 0, 0),
(9014000000000000005, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 12 DAY), '%Y%m%d'), '55476203'),
 9010000000000000005, 9001000000000000001, 25600, 0, 25600, 25600, 12800, 2, 2, 'REFUNDED', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 12 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 12 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, DATE_SUB(NOW(), INTERVAL 8 DAY), '邵*川', '138****1005', '同行一人临时有事',
 '已退 1 张，另 1 张保留', 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 12 DAY), NOW(), 9010000000000000005, 9029000000000000003, 0, 0),
(9014000000000000006, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 4 DAY), '%Y%m%d'), '66501982'),
 9010000000000000006, 9001000000000000001, 12800, 0, 12800, 12800, 0, 1, 1, 'REFUND_APPLYING', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 4 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 4 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '岑*', '138****1006', '行程冲突申请退票', NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 4 DAY), NOW(), 9010000000000000006, 9010000000000000006, 0, 0),
(9014000000000000007, CONCAT('MZ', DATE_FORMAT(NOW(), '%Y%m%d'), '77812340'),
 9010000000000000007, 9001000000000000001, 25600, 0, 25600, 0, 0, 2, 0, 'PENDING_PAY', NULL,
 NULL, DATE_ADD(NOW(), INTERVAL 12 MINUTE), NULL, NULL, NULL, '孟*光', '138****1007', '第二天两张',
 NULL, 'MINIAPP', DATE_SUB(NOW(), INTERVAL 3 MINUTE), NOW(), 9010000000000000007, 9010000000000000007, 0, 0),
(9014000000000000008, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 1 DAY), '%Y%m%d'), '88665521'),
 9010000000000000008, 9001000000000000001, 12800, 0, 12800, 0, 0, 1, 0, 'CLOSED', NULL,
 NULL, DATE_ADD(DATE_SUB(NOW(), INTERVAL 1 DAY), INTERVAL 15 MINUTE),
 DATE_SUB(NOW(), INTERVAL 1 DAY), '支付超时自动关闭（BR-ORD-002）', NULL, '施*堂', '138****1008', NULL, NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000008, NULL, 0, 0),
(9014000000000000009, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 2 DAY), '%Y%m%d'), '99002117'),
 9010000000000000009, 9001000000000000001, 12800, 0, 12800, 12800, 0, 1, 1, 'PAID', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 2 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '席*欢', '138****1009', NULL, NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9010000000000000009, 9010000000000000009, 0, 0),
-- --- E2 冬日漫展（V12 活动）+45 天 ---
(9014000000000000010, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 8 DAY), '%Y%m%d'), '11334908'),
 9010000000000000010, 9001000000000000002, 15600, 0, 15600, 15600, 0, 2, 2, 'PAID', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 8 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 8 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '阮*禾', '138****1010', '白天 + 夜场', NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000010, 9010000000000000010, 0, 0),
(9014000000000000011, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 1 HOUR), '%Y%m%d'), '22456019'),
 9010000000000000011, 9001000000000000002, 8800, 0, 8800, 0, 0, 1, 0, 'PENDING_PAY', NULL,
 NULL, DATE_SUB(NOW(), INTERVAL 45 MINUTE), NULL, NULL, NULL, '殷*', '138****1011', NULL, NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 1 HOUR), NOW(), 9010000000000000011, 9010000000000000011, 0, 0),
(9014000000000000012, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 9 DAY), '%Y%m%d'), '33577120'),
 9010000000000000012, 9001000000000000002, 18800, 0, 18800, 0, 0, 1, 0, 'CLOSED', NULL,
 NULL, DATE_ADD(DATE_SUB(NOW(), INTERVAL 9 DAY), INTERVAL 15 MINUTE),
 DATE_SUB(NOW(), INTERVAL 9 DAY), '用户重复下单，客服关单（ADM-E03）', NULL, '陆*回', '138****1012', '下单了两遍',
 '已电话告知用户重新下单', 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 9 DAY), NOW(), 9010000000000000012, 9029000000000000001, 0, 0),
(9014000000000000013, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 4 DAY), '%Y%m%d'), '44688231'),
 9010000000000000014, 9001000000000000002, 18800, 0, 18800, 18800, 0, 1, 1, 'PAID', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 4 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 4 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '戚*山', '138****1014', NULL, NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 4 DAY), NOW(), 9010000000000000014, 9010000000000000014, 0, 0),
(9014000000000000030, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 9 DAY), '%Y%m%d'), '55799342'),
 9010000000000000010, 9001000000000000002, 8800, 0, 8800, 8800, 0, 1, 1, 'PAID', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 9 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 9 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '阮*禾', '138****1010', NULL, '与订单 010 同活动分两笔支付', 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 9 DAY), NOW(), 9010000000000000010, 9010000000000000010, 0, 0),
(9014000000000000031, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 6 DAY), '%Y%m%d'), '66900453'),
 9010000000000000011, 9001000000000000002, 6800, 0, 6800, 6800, 0, 1, 1, 'PAID', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 6 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 6 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '殷*', '138****1011', '夜场票，退款申请被驳回', '已超出演期，按规则不予退款（ADM-M01）', 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000011, 9029000000000000003, 0, 0),
-- --- E3 春日樱见（MIXED）+60 天，含优惠券抵扣 ---
(9014000000000000014, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 1 DAY), '%Y%m%d'), '77011564'),
 9010000000000000015, 9001000000000000011, 51600, 5000, 46600, 46600, 0, 2, 2, 'PAID', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 1 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '桑*', '138****1015', '首日票 + VIP', '使用「夏日漫展满500减50」券', 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000015, 9010000000000000015, 0, 0),
(9014000000000000015, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 2 DAY), '%Y%m%d'), '88122675'),
 9010000000000000016, 9001000000000000011, 38800, 3000, 35800, 35800, 0, 1, 1, 'PAID', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 2 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '贺*亭', '138****1016', NULL, '8.5 折，优惠封顶 30 元', 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9010000000000000016, 9010000000000000016, 0, 0),
(9014000000000000016, CONCAT('MZ', DATE_FORMAT(NOW(), '%Y%m%d'), '99233786'),
 9010000000000000017, 9001000000000000011, 25600, 0, 25600, 0, 0, 2, 0, 'PENDING_PAY', NULL,
 NULL, DATE_ADD(NOW(), INTERVAL 12 MINUTE), NULL, NULL, NULL, '苗*忧', '138****1017', '首日两张',
 NULL, 'MINIAPP', DATE_SUB(NOW(), INTERVAL 3 MINUTE), NOW(), 9010000000000000017, 9010000000000000017, 0, 0),
(9014000000000000017, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 5 DAY), '%Y%m%d'), '10344897'),
 9010000000000000018, 9001000000000000011, 12800, 0, 12800, 12800, 0, 1, 1, 'PAID', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 5 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 5 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '翟*冰', '138****1018', NULL, NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000018, 9010000000000000018, 0, 0),
-- ⚠ 018 的 ticket_count = 2：出票时出票 1 张，客服补发又生成 1 张（T21 作废 + T22 新票），
--   故订单侧的累计出票数为 2（BR-F03 补发不另起订单）。
(9014000000000000018, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 10 DAY), '%Y%m%d'), '21455008'),
 9010000000000000020, 9001000000000000011, 12800, 0, 12800, 12800, 0, 1, 2, 'PAID', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 10 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 10 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '滕*风', '138****1020', '出票二维码异常，客服已补发', '已补发新二维码（ADM-F03）', 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 10 DAY), NOW(), 9010000000000000020, 9029000000000000001, 0, 0),
(9014000000000000019, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 10 DAY), '%Y%m%d'), '32566119'),
 9010000000000000020, 9001000000000000011, 12800, 0, 12800, 12800, 0, 1, 1, 'PAID', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 10 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 10 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '滕*风', '138****1020', '首日一张', NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 10 DAY), NOW(), 9010000000000000020, 9010000000000000020, 0, 0),
-- --- E8 / E9 / E10 / E11 往届（FINISHED）：核销、退款与报表数据源 ---
(9014000000000000020, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 40 DAY), '%Y%m%d'), '43677220'),
 9010000000000000001, 9001000000000000016, 23600, 0, 23600, 23600, 0, 2, 2, 'COMPLETED', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 40 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 40 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, DATE_SUB(NOW(), INTERVAL 34 DAY), '林*晴', '138****1001', NULL, NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 40 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9014000000000000021, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 41 DAY), '%Y%m%d'), '54788331'),
 9010000000000000002, 9001000000000000016, 48600, 0, 48600, 48600, 0, 2, 2, 'COMPLETED', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 41 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 41 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, DATE_SUB(NOW(), INTERVAL 33 DAY), '许*和', '138****1002', '两天都去', NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 41 DAY), NOW(), 9010000000000000002, 9010000000000000002, 0, 0),
(9014000000000000022, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 42 DAY), '%Y%m%d'), '65899442'),
 9010000000000000003, 9001000000000000016, 35400, 0, 35400, 35400, 0, 3, 3, 'COMPLETED', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 42 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 42 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, DATE_SUB(NOW(), INTERVAL 33 DAY), '江*野', '138****1003', '社团三人同行', NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 42 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9014000000000000023, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 41 DAY), '%Y%m%d'), '76900553'),
 9010000000000000004, 9001000000000000016, 11800, 0, 11800, 11800, 11800, 1, 1, 'REFUNDED', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 41 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 41 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, DATE_SUB(NOW(), INTERVAL 36 DAY), '白*', '138****1004', '活动取消', '主办方取消该场次，全额退', 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 41 DAY), NOW(), 9010000000000000004, 9029000000000000003, 0, 0),
(9014000000000000024, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 70 DAY), '%Y%m%d'), '87011664'),
 9010000000000000005, 9001000000000000017, 17600, 0, 17600, 17600, 0, 2, 2, 'COMPLETED', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 70 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 70 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, DATE_SUB(NOW(), INTERVAL 65 DAY), '邵*川', '138****1005', NULL, NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 70 DAY), NOW(), 9010000000000000005, 9010000000000000005, 0, 0),
(9014000000000000025, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 71 DAY), '%Y%m%d'), '98122775'),
 9010000000000000006, 9001000000000000017, 8800, 500, 8300, 8300, 0, 1, 1, 'COMPLETED', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 71 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 71 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, DATE_SUB(NOW(), INTERVAL 65 DAY), '岑*', '138****1006', NULL, '使用「冬日快闪现金补贴5元」券', 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 71 DAY), NOW(), 9010000000000000006, 9010000000000000006, 0, 0),
(9014000000000000026, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 100 DAY), '%Y%m%d'), '19233886'),
 9010000000000000007, 9001000000000000018, 21600, 0, 21600, 21600, 0, 2, 2, 'COMPLETED', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 100 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 100 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, DATE_SUB(NOW(), INTERVAL 93 DAY), '孟*光', '138****1007', NULL, NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 100 DAY), NOW(), 9010000000000000007, 9010000000000000007, 0, 0),
(9014000000000000027, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 101 DAY), '%Y%m%d'), '20344997'),
 9010000000000000008, 9001000000000000018, 21600, 0, 21600, 21600, 0, 2, 2, 'COMPLETED', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 101 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 101 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, DATE_SUB(NOW(), INTERVAL 93 DAY), '简*竹', '138****1008', NULL, NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 101 DAY), NOW(), 9010000000000000008, 9010000000000000008, 0, 0),
(9014000000000000028, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 130 DAY), '%Y%m%d'), '31455008'),
 9010000000000000009, 9001000000000000019, 15800, 0, 15800, 15800, 0, 1, 1, 'COMPLETED', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 130 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 130 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, DATE_SUB(NOW(), INTERVAL 125 DAY), '席*欢', '138****1009', '跨年场', NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 130 DAY), NOW(), 9010000000000000009, 9010000000000000009, 0, 0),
(9014000000000000029, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 131 DAY), '%Y%m%d'), '42566119'),
 9010000000000000010, 9001000000000000019, 15800, 0, 15800, 0, 0, 1, 0, 'CLOSED', NULL,
 NULL, DATE_ADD(DATE_SUB(NOW(), INTERVAL 131 DAY), INTERVAL 15 MINUTE),
 DATE_SUB(NOW(), INTERVAL 131 DAY), '支付超时自动关闭（BR-ORD-002）', NULL, '阮*禾', '138****1010', NULL, NULL, 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 131 DAY), NOW(), 9010000000000000010, NULL, 0, 0),
-- --- 退款流程五个阶段的载体订单 ---
(9014000000000000032, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 5 DAY), '%Y%m%d'), '53677220'),
 9010000000000000012, 9001000000000000001, 12800, 0, 12800, 12800, 0, 1, 1, 'REFUND_APPLYING', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 5 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 5 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '陆*回', '138****1012', '撞档了申请退款', '初审已通过，等待财务复核', 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000012, 9029000000000000002, 0, 0),
(9014000000000000033, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 6 DAY), '%Y%m%d'), '64788331'),
 9010000000000000019, 9001000000000000001, 12800, 0, 12800, 12800, 0, 1, 1, 'REFUND_APPLYING', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 6 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 6 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '安*宁', '138****1019', '重复下单了', '复核通过，待发起微信退款', 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000019, 9029000000000000002, 0, 0),
(9014000000000000034, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 8 DAY), '%Y%m%d'), '75899442'),
 9010000000000000017, 9001000000000000002, 8800, 0, 8800, 8800, 0, 1, 1, 'REFUND_APPLYING', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 8 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 8 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '苗*忧', '138****1017', '买错场次了', '复核通过，退款处理中', 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000017, 9029000000000000002, 0, 0),
(9014000000000000035, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 10 DAY), '%Y%m%d'), '86900553'),
 9010000000000000020, 9001000000000000002, 6800, 0, 6800, 6800, 0, 1, 1, 'REFUND_APPLYING', 'WXPAY',
 DATE_SUB(NOW(), INTERVAL 10 DAY), DATE_ADD(DATE_SUB(NOW(), INTERVAL 10 DAY), INTERVAL 15 MINUTE),
 NULL, NULL, NULL, '滕*风', '138****1020', '计划有变', '微信退款连续失败，转人工处理', 'MINIAPP',
 DATE_SUB(NOW(), INTERVAL 10 DAY), NOW(), 9010000000000000020, 9029000000000000002, 0, 0);


-- ---------------------------------------------------------------------
-- 订单明细（39 行）：一张订单可含多个票种（如「首日普通票 + 双日 VIP」）
-- 注意 order_item.session_id 对 EVENT_WIDE 票种为 NULL，session_name 同步为 NULL。
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `order_item` (
  `id`, `order_id`, `order_no`, `user_id`, `event_id`, `session_id`, `ticket_type_id`,
  `ticket_type_name`, `session_name`, `ticket_category`,
  `unit_price`, `quantity`, `total_amount`, `ticket_count`, `refund_quantity`, `entry_limit_snapshot`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9015000000000000001, 9014000000000000001, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 3 DAY), '%Y%m%d'), '10043012'), 9010000000000000001, 9001000000000000001, 9002000000000000001, 9003000000000000001, '单日普通票', '第一天（上午场）', 'NORMAL', 12800, 2, 25600, 4, 1, 1, DATE_SUB(NOW(), INTERVAL 3 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9015000000000000002, 9014000000000000002, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 6 DAY), '%Y%m%d'), '22114708'), 9010000000000000002, 9001000000000000001, NULL, 9003000000000000003, '双日 VIP 票', NULL, 'VIP', 38800, 1, 38800, 1, 0, 3, DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000002, 9010000000000000002, 0, 0),
(9015000000000000003, 9014000000000000003, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 5 DAY), '%Y%m%d'), '33205814'), 9010000000000000003, 9001000000000000001, 9002000000000000001, 9003000000000000001, '单日普通票', '第一天（上午场）', 'NORMAL', 12800, 2, 25600, 2, 0, 1, DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9015000000000000004, 9014000000000000003, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 5 DAY), '%Y%m%d'), '33205814'), 9010000000000000003, 9001000000000000001, 9002000000000000002, 9003000000000000002, '单日普通票', '第二天（全天场）', 'NORMAL', 12800, 1, 12800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9015000000000000005, 9014000000000000004, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 7 DAY), '%Y%m%d'), '44390176'), 9010000000000000004, 9001000000000000001, 9002000000000000001, 9003000000000000001, '单日普通票', '第一天（上午场）', 'NORMAL', 12800, 3, 38400, 3, 0, 1, DATE_SUB(NOW(), INTERVAL 7 DAY), NOW(), 9010000000000000004, 9010000000000000004, 0, 0),
(9015000000000000006, 9014000000000000005, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 12 DAY), '%Y%m%d'), '55476203'), 9010000000000000005, 9001000000000000001, 9002000000000000001, 9003000000000000001, '单日普通票', '第一天（上午场）', 'NORMAL', 12800, 2, 25600, 2, 1, 1, DATE_SUB(NOW(), INTERVAL 12 DAY), NOW(), 9010000000000000005, 9010000000000000005, 0, 0),
(9015000000000000007, 9014000000000000006, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 4 DAY), '%Y%m%d'), '66501982'), 9010000000000000006, 9001000000000000001, 9002000000000000001, 9003000000000000001, '单日普通票', '第一天（上午场）', 'NORMAL', 12800, 1, 12800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 4 DAY), NOW(), 9010000000000000006, 9010000000000000006, 0, 0),
(9015000000000000008, 9014000000000000007, CONCAT('MZ', DATE_FORMAT(NOW(), '%Y%m%d'), '77812340'), 9010000000000000007, 9001000000000000001, 9002000000000000002, 9003000000000000002, '单日普通票', '第二天（全天场）', 'NORMAL', 12800, 2, 25600, 0, 0, 1, DATE_SUB(NOW(), INTERVAL 3 MINUTE), NOW(), 9010000000000000007, 9010000000000000007, 0, 0),
(9015000000000000009, 9014000000000000008, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 1 DAY), '%Y%m%d'), '88665521'), 9010000000000000008, 9001000000000000001, 9002000000000000001, 9003000000000000001, '单日普通票', '第一天（上午场）', 'NORMAL', 12800, 1, 12800, 0, 0, 1, DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000008, 9010000000000000008, 0, 0),
(9015000000000000010, 9014000000000000009, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 2 DAY), '%Y%m%d'), '99002117'), 9010000000000000009, 9001000000000000001, 9002000000000000002, 9003000000000000002, '单日普通票', '第二天（全天场）', 'NORMAL', 12800, 1, 12800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9010000000000000009, 9010000000000000009, 0, 0),
(9015000000000000011, 9014000000000000010, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 8 DAY), '%Y%m%d'), '11334908'), 9010000000000000010, 9001000000000000002, 9002000000000000004, 9003000000000000005, '快闪展夜场票', '开展日（夜场）', 'NORMAL', 6800, 1, 6800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000010, 9010000000000000010, 0, 0),
(9015000000000000012, 9014000000000000010, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 8 DAY), '%Y%m%d'), '11334908'), 9010000000000000010, 9001000000000000002, 9002000000000000003, 9003000000000000004, '快闪展普通票', '开展日（全天场）', 'NORMAL', 8800, 1, 8800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000010, 9010000000000000010, 0, 0),
(9015000000000000013, 9014000000000000011, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 1 HOUR), '%Y%m%d'), '22456019'), 9010000000000000011, 9001000000000000002, 9002000000000000003, 9003000000000000004, '快闪展普通票', '开展日（全天场）', 'NORMAL', 8800, 1, 8800, 0, 0, 1, DATE_SUB(NOW(), INTERVAL 1 HOUR), NOW(), 9010000000000000011, 9010000000000000011, 0, 0),
(9015000000000000014, 9014000000000000012, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 9 DAY), '%Y%m%d'), '33577120'), 9010000000000000012, 9001000000000000002, 9002000000000000003, 9003000000000000006, '快闪展 VIP 票', '开展日（全天场）', 'VIP', 18800, 1, 18800, 0, 0, 3, DATE_SUB(NOW(), INTERVAL 9 DAY), NOW(), 9010000000000000012, 9010000000000000012, 0, 0),
(9015000000000000015, 9014000000000000013, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 4 DAY), '%Y%m%d'), '44688231'), 9010000000000000014, 9001000000000000002, 9002000000000000003, 9003000000000000006, '快闪展 VIP 票', '开展日（全天场）', 'VIP', 18800, 1, 18800, 1, 0, 3, DATE_SUB(NOW(), INTERVAL 4 DAY), NOW(), 9010000000000000014, 9010000000000000014, 0, 0),
(9015000000000000016, 9014000000000000014, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 1 DAY), '%Y%m%d'), '77011564'), 9010000000000000015, 9001000000000000011, 9002000000000000011, 9003000000000000011, '单日普通票', '第一天（上午场）', 'NORMAL', 12800, 1, 12800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000015, 9010000000000000015, 0, 0),
(9015000000000000017, 9014000000000000014, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 1 DAY), '%Y%m%d'), '77011564'), 9010000000000000015, 9001000000000000011, NULL, 9003000000000000013, '双日 VIP 票', NULL, 'VIP', 38800, 1, 38800, 1, 0, 3, DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000015, 9010000000000000015, 0, 0),
(9015000000000000018, 9014000000000000015, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 2 DAY), '%Y%m%d'), '88122675'), 9010000000000000016, 9001000000000000011, NULL, 9003000000000000013, '双日 VIP 票', NULL, 'VIP', 38800, 1, 38800, 1, 0, 3, DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9010000000000000016, 9010000000000000016, 0, 0),
(9015000000000000019, 9014000000000000016, CONCAT('MZ', DATE_FORMAT(NOW(), '%Y%m%d'), '99233786'), 9010000000000000017, 9001000000000000011, 9002000000000000011, 9003000000000000011, '单日普通票', '第一天（上午场）', 'NORMAL', 12800, 2, 25600, 0, 0, 1, DATE_SUB(NOW(), INTERVAL 3 MINUTE), NOW(), 9010000000000000017, 9010000000000000017, 0, 0),
(9015000000000000020, 9014000000000000017, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 5 DAY), '%Y%m%d'), '10344897'), 9010000000000000018, 9001000000000000011, 9002000000000000012, 9003000000000000012, '单日普通票', '第二天（全天场）', 'NORMAL', 12800, 1, 12800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000018, 9010000000000000018, 0, 0),
(9015000000000000021, 9014000000000000018, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 10 DAY), '%Y%m%d'), '21455008'), 9010000000000000020, 9001000000000000011, 9002000000000000012, 9003000000000000012, '单日普通票', '第二天（全天场）', 'NORMAL', 12800, 1, 12800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 10 DAY), NOW(), 9010000000000000020, 9029000000000000001, 0, 0),
(9015000000000000022, 9014000000000000019, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 10 DAY), '%Y%m%d'), '32566119'), 9010000000000000020, 9001000000000000011, 9002000000000000011, 9003000000000000011, '单日普通票', '第一天（上午场）', 'NORMAL', 12800, 1, 12800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 10 DAY), NOW(), 9010000000000000020, 9029000000000000001, 0, 0),
(9015000000000000023, 9014000000000000020, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 40 DAY), '%Y%m%d'), '43677220'), 9010000000000000001, 9001000000000000016, 9002000000000000015, 9003000000000000016, '往届单日票', '第一天', 'NORMAL', 11800, 2, 23600, 2, 0, 1, DATE_SUB(NOW(), INTERVAL 40 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9015000000000000024, 9014000000000000021, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 41 DAY), '%Y%m%d'), '54788331'), 9010000000000000002, 9001000000000000016, 9002000000000000015, 9003000000000000016, '往届单日票', '第一天', 'NORMAL', 11800, 1, 11800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 41 DAY), NOW(), 9010000000000000002, 9010000000000000002, 0, 0),
(9015000000000000025, 9014000000000000021, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 41 DAY), '%Y%m%d'), '54788331'), 9010000000000000002, 9001000000000000016, NULL, 9003000000000000023, '往届双日 VIP 票', NULL, 'VIP', 36800, 1, 36800, 1, 0, 3, DATE_SUB(NOW(), INTERVAL 41 DAY), NOW(), 9010000000000000002, 9010000000000000002, 0, 0),
(9015000000000000026, 9014000000000000022, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 42 DAY), '%Y%m%d'), '65899442'), 9010000000000000003, 9001000000000000016, 9002000000000000016, 9003000000000000017, '往届单日票', '第二天', 'NORMAL', 11800, 3, 35400, 3, 0, 1, DATE_SUB(NOW(), INTERVAL 42 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9015000000000000027, 9014000000000000023, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 41 DAY), '%Y%m%d'), '76900553'), 9010000000000000004, 9001000000000000016, 9002000000000000015, 9003000000000000016, '往届单日票', '第一天', 'NORMAL', 11800, 1, 11800, 1, 1, 1, DATE_SUB(NOW(), INTERVAL 41 DAY), NOW(), 9010000000000000004, 9010000000000000004, 0, 0),
(9015000000000000028, 9014000000000000024, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 70 DAY), '%Y%m%d'), '87011664'), 9010000000000000005, 9001000000000000017, 9002000000000000017, 9003000000000000018, '冬日快闪票', '开展日（全天场）', 'NORMAL', 8800, 2, 17600, 2, 0, 1, DATE_SUB(NOW(), INTERVAL 70 DAY), NOW(), 9010000000000000005, 9010000000000000005, 0, 0),
(9015000000000000029, 9014000000000000025, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 71 DAY), '%Y%m%d'), '98122775'), 9010000000000000006, 9001000000000000017, 9002000000000000017, 9003000000000000018, '冬日快闪票', '开展日（全天场）', 'NORMAL', 8800, 1, 8800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 71 DAY), NOW(), 9010000000000000006, 9010000000000000006, 0, 0),
(9015000000000000030, 9014000000000000026, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 100 DAY), '%Y%m%d'), '19233886'), 9010000000000000007, 9001000000000000018, 9002000000000000018, 9003000000000000019, '春日单日票', '第一天', 'NORMAL', 10800, 2, 21600, 2, 0, 1, DATE_SUB(NOW(), INTERVAL 100 DAY), NOW(), 9010000000000000007, 9010000000000000007, 0, 0),
(9015000000000000031, 9014000000000000027, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 101 DAY), '%Y%m%d'), '20344997'), 9010000000000000008, 9001000000000000018, 9002000000000000019, 9003000000000000020, '春日单日票', '第二天', 'NORMAL', 10800, 2, 21600, 2, 0, 1, DATE_SUB(NOW(), INTERVAL 101 DAY), NOW(), 9010000000000000008, 9010000000000000008, 0, 0),
(9015000000000000032, 9014000000000000028, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 130 DAY), '%Y%m%d'), '31455008'), 9010000000000000009, 9001000000000000019, 9002000000000000020, 9003000000000000021, '跨年场票', '跨年夜场', 'NORMAL', 15800, 1, 15800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 130 DAY), NOW(), 9010000000000000009, 9010000000000000009, 0, 0),
(9015000000000000033, 9014000000000000029, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 131 DAY), '%Y%m%d'), '42566119'), 9010000000000000010, 9001000000000000019, 9002000000000000020, 9003000000000000021, '跨年场票', '跨年夜场', 'NORMAL', 15800, 1, 15800, 0, 0, 1, DATE_SUB(NOW(), INTERVAL 131 DAY), NOW(), 9010000000000000010, 9010000000000000010, 0, 0),
(9015000000000000034, 9014000000000000030, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 9 DAY), '%Y%m%d'), '55799342'), 9010000000000000010, 9001000000000000002, 9002000000000000003, 9003000000000000004, '快闪展普通票', '开展日（全天场）', 'NORMAL', 8800, 1, 8800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 9 DAY), NOW(), 9010000000000000010, 9010000000000000010, 0, 0),
(9015000000000000035, 9014000000000000031, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 6 DAY), '%Y%m%d'), '66900453'), 9010000000000000011, 9001000000000000002, 9002000000000000004, 9003000000000000005, '快闪展夜场票', '开展日（夜场）', 'NORMAL', 6800, 1, 6800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000011, 9010000000000000011, 0, 0),
(9015000000000000036, 9014000000000000032, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 5 DAY), '%Y%m%d'), '53677220'), 9010000000000000012, 9001000000000000001, 9002000000000000001, 9003000000000000001, '单日普通票', '第一天（上午场）', 'NORMAL', 12800, 1, 12800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000012, 9010000000000000012, 0, 0),
(9015000000000000037, 9014000000000000033, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 6 DAY), '%Y%m%d'), '64788331'), 9010000000000000019, 9001000000000000001, 9002000000000000002, 9003000000000000002, '单日普通票', '第二天（全天场）', 'NORMAL', 12800, 1, 12800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000019, 9010000000000000019, 0, 0),
(9015000000000000038, 9014000000000000034, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 8 DAY), '%Y%m%d'), '75899442'), 9010000000000000017, 9001000000000000002, 9002000000000000003, 9003000000000000004, '快闪展普通票', '开展日（全天场）', 'NORMAL', 8800, 1, 8800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000017, 9010000000000000017, 0, 0),
(9015000000000000039, 9014000000000000035, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 10 DAY), '%Y%m%d'), '86900553'), 9010000000000000020, 9001000000000000002, 9002000000000000004, 9003000000000000005, '快闪展夜场票', '开展日（夜场）', 'NORMAL', 6800, 1, 6800, 1, 0, 1, DATE_SUB(NOW(), INTERVAL 10 DAY), NOW(), 9010000000000000020, 9010000000000000020, 0, 0);


-- ---------------------------------------------------------------------
-- 支付流水（35 行，与订单一一对应）
--   status 口径：SUCCESS 已付 / PENDING 待付 / CLOSED 已关闭
--               PARTIAL_REFUND 部分退 / REFUNDED 全额退
--   transaction_id 为微信交易号，演示数据用可读占位串；生产必须为真实微信返回值。
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `payment_record` (
  `id`, `order_id`, `order_no`, `user_id`, `out_trade_no`, `transaction_id`,
  `amount`, `pay_type`, `status`, `trade_state`, `openid`, `bank_type`,
  `notify_id`, `callback_content`, `callback_time`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9016000000000000001, 9014000000000000001, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 3 DAY), '%Y%m%d'), '10043012'), 9010000000000000001, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 3 DAY), '%Y%m%d'), '10043012'), '42000DEMO100430120001', 25600, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001001', 'CFT', 'notify-demo-0001', '{"mch_billno":"MZ-DEMO-0001","result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 3 DAY), DATE_SUB(NOW(), INTERVAL 3 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9016000000000000002, 9014000000000000002, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 6 DAY), '%Y%m%d'), '22114708'), 9010000000000000002, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 6 DAY), '%Y%m%d'), '22114708'), '42000DEMO221147080002', 38800, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001002', 'CFT', 'notify-demo-0002', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 6 DAY), DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000002, 9010000000000000002, 0, 0),
(9016000000000000003, 9014000000000000003, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 5 DAY), '%Y%m%d'), '33205814'), 9010000000000000003, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 5 DAY), '%Y%m%d'), '33205814'), '42000DEMO332058140003', 38400, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001003', 'CFT', 'notify-demo-0003', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 5 DAY), DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9016000000000000004, 9014000000000000004, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 7 DAY), '%Y%m%d'), '44390176'), 9010000000000000004, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 7 DAY), '%Y%m%d'), '44390176'), '42000DEMO443901760004', 38400, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001004', 'CFT', 'notify-demo-0004', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 7 DAY), DATE_SUB(NOW(), INTERVAL 7 DAY), NOW(), 9010000000000000004, 9010000000000000004, 0, 0),
(9016000000000000005, 9014000000000000005, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 12 DAY), '%Y%m%d'), '55476203'), 9010000000000000005, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 12 DAY), '%Y%m%d'), '55476203'), '42000DEMO554762030005', 25600, 'WXPAY', 'PARTIAL_REFUND', 'SUCCESS', 'oDEMOmanzhan_99000001005', 'CFT', 'notify-demo-0005', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 12 DAY), DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000005, 9029000000000000003, 0, 0),
(9016000000000000006, 9014000000000000006, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 4 DAY), '%Y%m%d'), '66501982'), 9010000000000000006, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 4 DAY), '%Y%m%d'), '66501982'), '42000DEMO665019820006', 12800, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001006', 'CFT', 'notify-demo-0006', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 4 DAY), DATE_SUB(NOW(), INTERVAL 4 DAY), NOW(), 9010000000000000006, 9010000000000000006, 0, 0),
(9016000000000000007, 9014000000000000007, CONCAT('MZ', DATE_FORMAT(NOW(), '%Y%m%d'), '77812340'), 9010000000000000007, CONCAT('MZ', DATE_FORMAT(NOW(), '%Y%m%d'), '77812340'), NULL, 25600, 'WXPAY', 'PENDING', 'NOTPAY', 'oDEMOmanzhan_99000001007', NULL, NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 3 MINUTE), NOW(), 9010000000000000007, 9010000000000000007, 0, 0),
(9016000000000000008, 9014000000000000008, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 1 DAY), '%Y%m%d'), '88665521'), 9010000000000000008, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 1 DAY), '%Y%m%d'), '88665521'), NULL, 12800, 'WXPAY', 'CLOSED', 'CLOSED', 'oDEMOmanzhan_99000001008', NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000008, NULL, 0, 0),
(9016000000000000009, 9014000000000000009, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 2 DAY), '%Y%m%d'), '99002117'), 9010000000000000009, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 2 DAY), '%Y%m%d'), '99002117'), '42000DEMO990021170009', 12800, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001009', 'CFT', 'notify-demo-0009', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9010000000000000009, 9010000000000000009, 0, 0),
(9016000000000000010, 9014000000000000010, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 8 DAY), '%Y%m%d'), '11334908'), 9010000000000000010, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 8 DAY), '%Y%m%d'), '11334908'), '42000DEMO113349080010', 15600, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001010', 'CFT', 'notify-demo-0010', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 8 DAY), DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000010, 9010000000000000010, 0, 0),
(9016000000000000011, 9014000000000000011, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 1 HOUR), '%Y%m%d'), '22456019'), 9010000000000000011, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 1 HOUR), '%Y%m%d'), '22456019'), NULL, 8800, 'WXPAY', 'PENDING', 'NOTPAY', 'oDEMOmanzhan_99000001011', NULL, NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 1 HOUR), NOW(), 9010000000000000011, 9010000000000000011, 0, 0),
(9016000000000000012, 9014000000000000012, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 9 DAY), '%Y%m%d'), '33577120'), 9010000000000000012, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 9 DAY), '%Y%m%d'), '33577120'), NULL, 18800, 'WXPAY', 'CLOSED', 'CLOSED', 'oDEMOmanzhan_99000001012', NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 9 DAY), DATE_SUB(NOW(), INTERVAL 9 DAY), NOW(), 9010000000000000012, 9029000000000000001, 0, 0),
(9016000000000000013, 9014000000000000013, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 4 DAY), '%Y%m%d'), '44688231'), 9010000000000000014, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 4 DAY), '%Y%m%d'), '44688231'), '42000DEMO446882310013', 18800, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001014', 'CFT', 'notify-demo-0013', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 4 DAY), DATE_SUB(NOW(), INTERVAL 4 DAY), NOW(), 9010000000000000014, 9010000000000000014, 0, 0),
(9016000000000000014, 9014000000000000014, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 1 DAY), '%Y%m%d'), '77011564'), 9010000000000000015, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 1 DAY), '%Y%m%d'), '77011564'), '42000DEMO770115640014', 46600, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001015', 'CFT', 'notify-demo-0014', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000015, 9010000000000000015, 0, 0),
(9016000000000000015, 9014000000000000015, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 2 DAY), '%Y%m%d'), '88122675'), 9010000000000000016, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 2 DAY), '%Y%m%d'), '88122675'), '42000DEMO881226750015', 35800, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001016', 'CFT', 'notify-demo-0015', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9010000000000000016, 9010000000000000016, 0, 0),
(9016000000000000016, 9014000000000000016, CONCAT('MZ', DATE_FORMAT(NOW(), '%Y%m%d'), '99233786'), 9010000000000000017, CONCAT('MZ', DATE_FORMAT(NOW(), '%Y%m%d'), '99233786'), NULL, 25600, 'WXPAY', 'PENDING', 'NOTPAY', 'oDEMOmanzhan_99000001017', NULL, NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 3 MINUTE), NOW(), 9010000000000000017, 9010000000000000017, 0, 0),
(9016000000000000017, 9014000000000000017, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 5 DAY), '%Y%m%d'), '10344897'), 9010000000000000018, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 5 DAY), '%Y%m%d'), '10344897'), '42000DEMO103448970017', 12800, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001018', 'CFT', 'notify-demo-0017', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 5 DAY), DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000018, 9010000000000000018, 0, 0),
(9016000000000000018, 9014000000000000018, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 10 DAY), '%Y%m%d'), '21455008'), 9010000000000000020, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 10 DAY), '%Y%m%d'), '21455008'), '42000DEMO214550080018', 12800, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001020', 'CFT', 'notify-demo-0018', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 10 DAY), DATE_SUB(NOW(), INTERVAL 10 DAY), NOW(), 9010000000000000020, 9010000000000000020, 0, 0),
(9016000000000000019, 9014000000000000019, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 10 DAY), '%Y%m%d'), '32566119'), 9010000000000000020, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 10 DAY), '%Y%m%d'), '32566119'), '42000DEMO325661190019', 12800, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001020', 'CFT', 'notify-demo-0019', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 10 DAY), DATE_SUB(NOW(), INTERVAL 10 DAY), NOW(), 9010000000000000020, 9010000000000000020, 0, 0),
(9016000000000000020, 9014000000000000020, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 40 DAY), '%Y%m%d'), '43677220'), 9010000000000000001, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 40 DAY), '%Y%m%d'), '43677220'), '42000DEMO436772200020', 23600, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001001', 'CFT', 'notify-demo-0020', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 40 DAY), DATE_SUB(NOW(), INTERVAL 40 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9016000000000000021, 9014000000000000021, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 41 DAY), '%Y%m%d'), '54788331'), 9010000000000000002, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 41 DAY), '%Y%m%d'), '54788331'), '42000DEMO547883310021', 48600, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001002', 'CFT', 'notify-demo-0021', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 41 DAY), DATE_SUB(NOW(), INTERVAL 41 DAY), NOW(), 9010000000000000002, 9010000000000000002, 0, 0),
(9016000000000000022, 9014000000000000022, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 42 DAY), '%Y%m%d'), '65899442'), 9010000000000000003, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 42 DAY), '%Y%m%d'), '65899442'), '42000DEMO658994420022', 35400, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001003', 'CFT', 'notify-demo-0022', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 42 DAY), DATE_SUB(NOW(), INTERVAL 42 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9016000000000000023, 9014000000000000023, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 41 DAY), '%Y%m%d'), '76900553'), 9010000000000000004, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 41 DAY), '%Y%m%d'), '76900553'), '42000DEMO769005530023', 11800, 'WXPAY', 'REFUNDED', 'REFUND', 'oDEMOmanzhan_99000001004', 'CFT', 'notify-demo-0023', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 41 DAY), DATE_SUB(NOW(), INTERVAL 36 DAY), NOW(), 9010000000000000004, 9029000000000000003, 0, 0),
(9016000000000000024, 9014000000000000024, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 70 DAY), '%Y%m%d'), '87011664'), 9010000000000000005, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 70 DAY), '%Y%m%d'), '87011664'), '42000DEMO870116640024', 17600, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001005', 'CFT', 'notify-demo-0024', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 70 DAY), DATE_SUB(NOW(), INTERVAL 70 DAY), NOW(), 9010000000000000005, 9010000000000000005, 0, 0),
(9016000000000000025, 9014000000000000025, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 71 DAY), '%Y%m%d'), '98122775'), 9010000000000000006, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 71 DAY), '%Y%m%d'), '98122775'), '42000DEMO981227750025', 8300, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001006', 'CFT', 'notify-demo-0025', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 71 DAY), DATE_SUB(NOW(), INTERVAL 71 DAY), NOW(), 9010000000000000006, 9010000000000000006, 0, 0),
(9016000000000000026, 9014000000000000026, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 100 DAY), '%Y%m%d'), '19233886'), 9010000000000000007, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 100 DAY), '%Y%m%d'), '19233886'), '42000DEMO192338860026', 21600, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001007', 'CFT', 'notify-demo-0026', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 100 DAY), DATE_SUB(NOW(), INTERVAL 100 DAY), NOW(), 9010000000000000007, 9010000000000000007, 0, 0),
(9016000000000000027, 9014000000000000027, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 101 DAY), '%Y%m%d'), '20344997'), 9010000000000000008, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 101 DAY), '%Y%m%d'), '20344997'), '42000DEMO203449970027', 21600, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001008', 'CFT', 'notify-demo-0027', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 101 DAY), DATE_SUB(NOW(), INTERVAL 101 DAY), NOW(), 9010000000000000008, 9010000000000000008, 0, 0),
(9016000000000000028, 9014000000000000028, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 130 DAY), '%Y%m%d'), '31455008'), 9010000000000000009, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 130 DAY), '%Y%m%d'), '31455008'), '42000DEMO314550080028', 15800, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001009', 'CFT', 'notify-demo-0028', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 130 DAY), DATE_SUB(NOW(), INTERVAL 130 DAY), NOW(), 9010000000000000009, 9010000000000000009, 0, 0),
(9016000000000000029, 9014000000000000029, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 131 DAY), '%Y%m%d'), '42566119'), 9010000000000000010, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 131 DAY), '%Y%m%d'), '42566119'), NULL, 15800, 'WXPAY', 'CLOSED', 'CLOSED', 'oDEMOmanzhan_99000001010', NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 131 DAY), DATE_SUB(NOW(), INTERVAL 131 DAY), NOW(), 9010000000000000010, NULL, 0, 0),
(9016000000000000030, 9014000000000000030, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 9 DAY), '%Y%m%d'), '55799342'), 9010000000000000010, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 9 DAY), '%Y%m%d'), '55799342'), '42000DEMO557993420030', 8800, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001010', 'CFT', 'notify-demo-0030', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 9 DAY), DATE_SUB(NOW(), INTERVAL 9 DAY), NOW(), 9010000000000000010, 9010000000000000010, 0, 0),
(9016000000000000031, 9014000000000000031, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 6 DAY), '%Y%m%d'), '66900453'), 9010000000000000011, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 6 DAY), '%Y%m%d'), '66900453'), '42000DEMO669004530031', 6800, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001011', 'CFT', 'notify-demo-0031', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 6 DAY), DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000011, 9010000000000000011, 0, 0),
(9016000000000000032, 9014000000000000032, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 5 DAY), '%Y%m%d'), '53677220'), 9010000000000000012, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 5 DAY), '%Y%m%d'), '53677220'), '42000DEMO536772200032', 12800, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001012', 'CFT', 'notify-demo-0032', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 5 DAY), DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000012, 9010000000000000012, 0, 0),
(9016000000000000033, 9014000000000000033, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 6 DAY), '%Y%m%d'), '64788331'), 9010000000000000019, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 6 DAY), '%Y%m%d'), '64788331'), '42000DEMO647883310033', 12800, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001019', 'CFT', 'notify-demo-0033', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 6 DAY), DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000019, 9010000000000000019, 0, 0),
(9016000000000000034, 9014000000000000034, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 8 DAY), '%Y%m%d'), '75899442'), 9010000000000000017, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 8 DAY), '%Y%m%d'), '75899442'), '42000DEMO758994420034', 8800, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001017', 'CFT', 'notify-demo-0034', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 8 DAY), DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000017, 9010000000000000017, 0, 0),
(9016000000000000035, 9014000000000000035, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 10 DAY), '%Y%m%d'), '86900553'), 9010000000000000020, CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 10 DAY), '%Y%m%d'), '86900553'), '42000DEMO869005530035', 6800, 'WXPAY', 'SUCCESS', 'SUCCESS', 'oDEMOmanzhan_99000001020', 'CFT', 'notify-demo-0035', '{"result_code":"SUCCESS"}', DATE_SUB(NOW(), INTERVAL 10 DAY), DATE_SUB(NOW(), INTERVAL 10 DAY), NOW(), 9010000000000000020, 9010000000000000020, 0, 0);


-- =====================================================================
-- 四、退款申请与审批流（refund_apply）
-- ---------------------------------------------------------------------
-- **7 种状态全覆盖**，与订单状态严格对应：
--   APPLIED          待初审      ← 订单 006（REFUND_APPLYING）
--   FIRST_APPROVED   待复核      ← 订单 032
--   APPROVED         复核通过    ← 订单 033
--   REFUNDING        退款中      ← 订单 034（微信侧 PROCESSING）
--   FAILED           退款失败待人工 ← 订单 035（重试 5 次仍失败）
--   REFUNDED         已退款      ← 订单 005（部分退 1 张）、023（全额退）
--   REJECTED         已驳回      ← 订单 031（驳回后订单仍为 PAID）
--
-- ⚠ refund_rollback_stock 全部为 0：与 ticket_type.refund_rollback_stock=0 同口径
--   （展会类不退库存，见 DATA-MODEL.md 8.3）。
-- =====================================================================
INSERT IGNORE INTO `refund_apply` (
  `id`, `refund_no`, `order_id`, `order_no`, `user_id`, `event_id`,
  `apply_amount`, `actual_amount`, `reason_type`, `reason`, `evidence_urls`,
  `status`,
  `first_reviewer_id`, `first_review_time`, `first_review_opinion`,
  `final_reviewer_id`, `final_review_time`, `final_review_opinion`,
  `out_refund_no`, `wx_refund_id`, `wx_refund_status`, `refund_time`,
  `fail_reason`, `retry_count`, `stock_rollback`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9017000000000000001, 'RF20261008001001', 9014000000000000006,
 CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 4 DAY), '%Y%m%d'), '66501982'), 9010000000000000006, 9001000000000000001,
 12800, NULL, 'CHANGE_PLAN', '临时有课，无法到场，申请退票',
 '["/api/public/file/signup/demo-refund-evidence-1.png"]',
 'APPLIED', NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0, 0,
 '用户提交于开演前 30 天，等待初审', DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9010000000000000006, 9010000000000000006, 0, 0),
(9017000000000000002, 'RF20261006001002', 9014000000000000032,
 CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 5 DAY), '%Y%m%d'), '53677220'), 9010000000000000012, 9001000000000000001,
 12800, NULL, 'CHANGE_PLAN', '当天要出差，申请退掉首日票',
 NULL,
 'FIRST_APPROVED', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 1 DAY), '情况属实，同意退款，转财务复核',
 NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0, 0,
 '初审已通过，等待财务复核', DATE_SUB(NOW(), INTERVAL 3 DAY), NOW(), 9010000000000000012, 9029000000000000002, 0, 0),
(9017000000000000003, 'RF20261005001003', 9014000000000000033,
 CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 6 DAY), '%Y%m%d'), '64788331'), 9010000000000000019, 9001000000000000001,
 12800, 12800, 'DUPLICATE', '下重复了，同一证件已有票，请退这张',
 NULL,
 'APPROVED', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 3 DAY), '初审通过：确为重复下单',
 9029000000000000003, DATE_SUB(NOW(), INTERVAL 1 DAY), '复核通过，同意按原路退回',
 'RF20261005001003', NULL, NULL, NULL, NULL, 0, 0,
 '复核通过，等待发起微信退款', DATE_SUB(NOW(), INTERVAL 4 DAY), NOW(), 9010000000000000019, 9029000000000000003, 0, 0),
(9017000000000000004, 'RF20261003001004', 9014000000000000034,
 CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 8 DAY), '%Y%m%d'), '75899442'), 9010000000000000017, 9001000000000000002,
 8800, 8800, 'BUY_MISTAKE', '买错场次了，本想去夜场',
 NULL,
 'REFUNDING', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 5 DAY), '初审通过',
 9029000000000000003, DATE_SUB(NOW(), INTERVAL 3 DAY), '复核通过，已发起微信退款',
 'RF20261003001004', '50300000020261001DEMO0004', 'PROCESSING', NULL, NULL, 1, 0,
 '微信退款处理中', DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000017, 9029000000000000003, 0, 0),
(9017000000000000005, 'RF20261001001005', 9014000000000000035,
 CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 10 DAY), '%Y%m%d'), '86900553'), 9010000000000000020, 9001000000000000002,
 6800, NULL, 'CHANGE_PLAN', '临时加班，夜场去不了了',
 NULL,
 'FAILED', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 7 DAY), '初审通过',
 9029000000000000003, DATE_SUB(NOW(), INTERVAL 5 DAY), '复核通过',
 'RF20261001001005', '50300000020261001DEMO0005', 'CHANGE', NULL,
 '微信侧返回 SYSTEM_ERROR：用户零钱退款通道关闭，已重试 5 次仍未成功，需转人工处理（ADM-M06）',
 5, 0, '已通知客服联系用户改走原路退回', DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000020, 9029000000000000003, 0, 0),
(9017000000000000006, 'RF20260929001006', 9014000000000000005,
 CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 12 DAY), '%Y%m%d'), '55476203'), 9010000000000000005, 9001000000000000001,
 12800, 12800, 'CHANGE_PLAN', '同行一人临时有事，退其中一张',
 '["/api/public/file/signup/demo-refund-evidence-2.png","/api/public/file/signup/demo-refund-evidence-3.png"]',
 'REFUNDED', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 10 DAY), '初审通过：退其中 1 张',
 9029000000000000003, DATE_SUB(NOW(), INTERVAL 9 DAY), '复核通过，部分退款',
 'RF20260929001006', '50300000020261001DEMO0006', 'SUCCESS', DATE_SUB(NOW(), INTERVAL 8 DAY),
 NULL, 0, 0, '部分退款：2 张退 1 张', DATE_SUB(NOW(), INTERVAL 11 DAY), NOW(), 9010000000000000005, 9029000000000000003, 0, 0),
(9017000000000000007, 'RF20260831001007', 9014000000000000023,
 CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 41 DAY), '%Y%m%d'), '76900553'), 9010000000000000004, 9001000000000000016,
 11800, 11800, 'EVENT_CHANGE', '主办方取消了该场次',
 NULL,
 'REFUNDED', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 40 DAY), '活动取消，同意全额退',
 9029000000000000003, DATE_SUB(NOW(), INTERVAL 39 DAY), '全额退款',
 'RF20260831001007', '50300000020261001DEMO0007', 'SUCCESS', DATE_SUB(NOW(), INTERVAL 36 DAY),
 NULL, 0, 0, '活动方原因全额退款', DATE_SUB(NOW(), INTERVAL 41 DAY), NOW(), 9010000000000000004, 9029000000000000003, 0, 0),
(9017000000000000008, 'RF20261005001008', 9014000000000000031,
 CONCAT('MZ', DATE_FORMAT(DATE_SUB(NOW(), INTERVAL 6 DAY), '%Y%m%d'), '66900453'), 9010000000000000011, 9001000000000000002,
 6800, 0, 'OTHER', '活动还有 40 天就开了，我想取消',
 NULL,
'REJECTED', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 4 DAY), '已超过「开演前 7 天可退」时限，按 ADM-M01 不予退款',
 NULL, NULL, NULL, NULL, NULL, NULL, NULL, '开演前 7 天以上不予退款（BR-REF-003）',
 0, 0, '已电话告知用户规则，订单保持 PAID', DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000011, 9029000000000000002, 0, 0);


-- =====================================================================
-- 五、电子票券（ticket）
-- ---------------------------------------------------------------------
-- **6 种状态全覆盖**：
--   UNUSED       待使用（含「核销已撤销」的 T24）
--   USED         已使用（含 2 次入场的 VIP T26）
--   TRANSFERRING 转让中（T02）
--   TRANSFERRED  已转让（T07，持有人已变更为受让人）
--   VOIDED       已作废（退款作废 T10/T30、管理端作废 T21）
--   EXPIRED      由场次结束时间自然到期产生，**不单独造数据**
--     —— 留空是为了不造「假的过期态」：往届票要么已核销、要么已作废。
--     EXPIRED 的产生路径是定时任务，跑一次 demo 数据后自然会出现。
--
-- ⚠ qr_token / expire_time 由本节末尾的 UPDATE 统一写入真实 HMAC 签名串，
--   此处先落占位值（CONCAT('MZ-DEMO-QR-', id) / '2026-12-31 23:59:59'）。
--   签名串与 QrTokenService 的格式、密钥完全一致，见该 UPDATE 上方注释。
--
-- ⚠ 一证一票唯一性（uk_ticket_identity / dedup_key）：
--   dedup_key = realname_id - session_id(通用票 0) - ticket_category，
--   仅对 UNUSED/USED/TRANSFERRING/TRANSFERRED 生效，VOIDED/EXPIRED 为 NULL。
--   本节所有「有效票」两两不重复；T21 与 T22 同证件同场次，
--   靠 T21 已 VOIDED（dedup_key 置 NULL）让位给补发的新票 T22。
-- =====================================================================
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
(9018000000000000001, 'TK20261008001001', CONCAT('MZ-DEMO-QR-', 9018000000000000001), 1,
 9010000000000000001, 9014000000000000001, 9015000000000000001, 9001000000000000001, 9002000000000000001, 9003000000000000001,
 '单日普通票', '第一天（上午场）', 'NORMAL', 9011000000000000001, '林*晴', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 3 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9018000000000000002, 'TK20261008001002', CONCAT('MZ-DEMO-QR-', 9018000000000000002), 1,
 9010000000000000001, 9014000000000000001, 9015000000000000001, 9001000000000000001, 9002000000000000001, 9003000000000000001,
 '单日普通票', '第一天（上午场）', 'NORMAL', 9011000000000000002, '顾*舟', 0, 1,
 'TRANSFERRING', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', 9022000000000000001, 1, 'PURCHASE', '转让给朋友，待领取',
 DATE_SUB(NOW(), INTERVAL 3 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9018000000000000003, 'TK20261005001003', CONCAT('MZ-DEMO-QR-', 9018000000000000003), 1,
 9010000000000000002, 9014000000000000002, 9015000000000000002, 9001000000000000001, NULL, 9003000000000000003,
 '双日 VIP 票', NULL, 'VIP', 9011000000000000004, '苏*航', 0, 3,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000002, 9010000000000000002, 0, 0),
(9018000000000000004, 'TK20261006001004', CONCAT('MZ-DEMO-QR-', 9018000000000000004), 1,
 9010000000000000003, 9014000000000000003, 9015000000000000003, 9001000000000000001, 9002000000000000001, 9003000000000000001,
 '单日普通票', '第一天（上午场）', 'NORMAL', 9011000000000000007, '江*野', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9018000000000000005, 'TK20261006001005', CONCAT('MZ-DEMO-QR-', 9018000000000000005), 1,
 9010000000000000003, 9014000000000000003, 9015000000000000003, 9001000000000000001, 9002000000000000001, 9003000000000000001,
 '单日普通票', '第一天（上午场）', 'NORMAL', 9011000000000000008, '宋*', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9018000000000000006, 'TK20261006001006', CONCAT('MZ-DEMO-QR-', 9018000000000000006), 1,
 9010000000000000003, 9014000000000000003, 9015000000000000004, 9001000000000000001, 9002000000000000002, 9003000000000000002,
 '单日普通票', '第二天（全天场）', 'NORMAL', 9011000000000000009, '柳*安', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9018000000000000007, 'TK20261004001007', CONCAT('MZ-DEMO-QR-', 9018000000000000007), 1,
 9010000000000000019, 9014000000000000004, 9015000000000000005, 9001000000000000001, 9002000000000000001, 9003000000000000001,
 '单日普通票', '第一天（上午场）', 'NORMAL', 9011000000000000035, '安*宁', 0, 1,
 'TRANSFERRED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', 9022000000000000002, 1, 'TRANSFER', '由傅*年转让而来（BR-TR-003）',
 DATE_SUB(NOW(), INTERVAL 7 DAY), NOW(), 9010000000000000004, 9010000000000000019, 0, 0),
(9018000000000000008, 'TK20261004001008', CONCAT('MZ-DEMO-QR-', 9018000000000000008), 1,
 9010000000000000004, 9014000000000000004, 9015000000000000005, 9001000000000000001, 9002000000000000001, 9003000000000000001,
 '单日普通票', '第一天（上午场）', 'NORMAL', 9011000000000000011, '白*', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 1, 'PURCHASE', '曾发起转让，对方取消',
 DATE_SUB(NOW(), INTERVAL 7 DAY), NOW(), 9010000000000000004, 9010000000000000004, 0, 0),
(9018000000000000009, 'TK20261004001009', CONCAT('MZ-DEMO-QR-', 9018000000000000009), 1,
 9010000000000000004, 9014000000000000004, 9015000000000000005, 9001000000000000001, 9002000000000000001, 9003000000000000001,
 '单日普通票', '第一天（上午场）', 'NORMAL', 9011000000000000012, '崔*微', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 1, 'PURCHASE', '曾发起转让，超时未领取',
 DATE_SUB(NOW(), INTERVAL 7 DAY), NOW(), 9010000000000000004, 9010000000000000004, 0, 0),
(9018000000000000010, 'TK20260929001010', CONCAT('MZ-DEMO-QR-', 9018000000000000010), 1,
 9010000000000000005, 9014000000000000005, 9015000000000000006, 9001000000000000001, 9002000000000000001, 9003000000000000001,
 '单日普通票', '第一天（上午场）', 'NORMAL', 9011000000000000013, '邵*川', 0, 1,
 'VOIDED', 'REFUND', NULL, DATE_SUB(NOW(), INTERVAL 8 DAY), NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', '退款成功后自动作废（ADM-M04）',
 DATE_SUB(NOW(), INTERVAL 12 DAY), NOW(), 9010000000000000005, 9029000000000000003, 0, 0),
(9018000000000000011, 'TK20260929001011', CONCAT('MZ-DEMO-QR-', 9018000000000000011), 1,
 9010000000000000005, 9014000000000000005, 9015000000000000006, 9001000000000000001, 9002000000000000001, 9003000000000000001,
 '单日普通票', '第一天（上午场）', 'NORMAL', 9011000000000000014, '元*', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', '同订单另一张，退款未涉及本张',
 DATE_SUB(NOW(), INTERVAL 12 DAY), NOW(), 9010000000000000005, 9010000000000000005, 0, 0),
(9018000000000000012, 'TK20261007001012', CONCAT('MZ-DEMO-QR-', 9018000000000000012), 1,
 9010000000000000006, 9014000000000000006, 9015000000000000007, 9001000000000000001, 9002000000000000001, 9003000000000000001,
 '单日普通票', '第一天（上午场）', 'NORMAL', 9011000000000000016, '岑*', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', '退款审核中，票暂不冻结',
 DATE_SUB(NOW(), INTERVAL 4 DAY), NOW(), 9010000000000000006, 9010000000000000006, 0, 0),
(9018000000000000013, 'TK20261009001013', CONCAT('MZ-DEMO-QR-', 9018000000000000013), 1,
 9010000000000000009, 9014000000000000009, 9015000000000000010, 9001000000000000001, 9002000000000000002, 9003000000000000002,
 '单日普通票', '第二天（全天场）', 'NORMAL', 9011000000000000025, '席*欢', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9010000000000000009, 9010000000000000009, 0, 0),
(9018000000000000014, 'TK20261003001014', CONCAT('MZ-DEMO-QR-', 9018000000000000014), 1,
 9010000000000000010, 9014000000000000010, 9015000000000000011, 9001000000000000002, 9002000000000000004, 9003000000000000005,
 '快闪展夜场票', '开展日（夜场）', 'NORMAL', 9011000000000000026, '阮*禾', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000010, 9010000000000000010, 0, 0),
(9018000000000000015, 'TK20261003001015', CONCAT('MZ-DEMO-QR-', 9018000000000000015), 1,
 9010000000000000010, 9014000000000000010, 9015000000000000012, 9001000000000000002, 9002000000000000003, 9003000000000000004,
 '快闪展普通票', '开展日（全天场）', 'NORMAL', 9011000000000000026, '阮*禾', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', '与夜场票同证件、不同场次',
 DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000010, 9010000000000000010, 0, 0),
(9018000000000000016, 'TK20261007001016', CONCAT('MZ-DEMO-QR-', 9018000000000000016), 1,
 9010000000000000014, 9014000000000000013, 9015000000000000015, 9001000000000000002, 9002000000000000003, 9003000000000000006,
 '快闪展 VIP 票', '开展日（全天场）', 'VIP', 9011000000000000030, '戚*山', 0, 3,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 4 DAY), NOW(), 9010000000000000014, 9010000000000000014, 0, 0),
(9018000000000000017, 'TK20261010001017', CONCAT('MZ-DEMO-QR-', 9018000000000000017), 1,
 9010000000000000015, 9014000000000000014, 9015000000000000016, 9001000000000000011, 9002000000000000011, 9003000000000000011,
 '单日普通票', '第一天（上午场）', 'NORMAL', 9011000000000000031, '桑*', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', '与 VIP 票同证件、不同票种类别',
 DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000015, 9010000000000000015, 0, 0),
(9018000000000000018, 'TK20261010001018', CONCAT('MZ-DEMO-QR-', 9018000000000000018), 1,
 9010000000000000015, 9014000000000000014, 9015000000000000017, 9001000000000000011, NULL, 9003000000000000013,
 '双日 VIP 票', NULL, 'VIP', 9011000000000000031, '桑*', 0, 3,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', 'EVENT_WIDE 通用票，session_id 为空',
 DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000015, 9010000000000000015, 0, 0),
(9018000000000000019, 'TK20261009001019', CONCAT('MZ-DEMO-QR-', 9018000000000000019), 1,
 9010000000000000016, 9014000000000000015, 9015000000000000018, 9001000000000000011, NULL, 9003000000000000013,
 '双日 VIP 票', NULL, 'VIP', 9011000000000000032, '贺*亭', 0, 3,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', '护照实名购票',
 DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9010000000000000016, 9010000000000000016, 0, 0),
(9018000000000000020, 'TK20261006001020', CONCAT('MZ-DEMO-QR-', 9018000000000000020), 1,
 9010000000000000018, 9014000000000000017, 9015000000000000020, 9001000000000000011, 9002000000000000012, 9003000000000000012,
 '单日普通票', '第二天（全天场）', 'NORMAL', 9011000000000000034, '翟*冰', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000018, 9010000000000000018, 0, 0),
(9018000000000000021, 'TK20261001001021', CONCAT('MZ-DEMO-QR-', 9018000000000000021), 1,
 9010000000000000020, 9014000000000000018, 9015000000000000021, 9001000000000000011, 9002000000000000012, 9003000000000000012,
 '单日普通票', '第二天（全天场）', 'NORMAL', 9011000000000000036, '滕*风', 0, 1,
 'VOIDED', 'ADMIN_VOID', 9029000000000000001, DATE_SUB(NOW(), INTERVAL 6 DAY), NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', '客服误操作重复出票，管理端作废（ADM-F02）',
 DATE_SUB(NOW(), INTERVAL 10 DAY), NOW(), 9010000000000000020, 9029000000000000001, 0, 0),
(9018000000000000022, 'TK20261001001022', CONCAT('MZ-DEMO-QR-', 9018000000000000022), 2,
 9010000000000000020, 9014000000000000018, 9015000000000000021, 9001000000000000011, 9002000000000000012, 9003000000000000012,
 '单日普通票', '第二天（全天场）', 'NORMAL', 9011000000000000036, '滕*风', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'COMPENSATE', '客服补发：首张票二维码异常，补发后 qr_version=1→2，旧码立即失效（ADM-F03）',
 DATE_SUB(NOW(), INTERVAL 10 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9018000000000000023, 'TK20260901001023', CONCAT('MZ-DEMO-QR-', 9018000000000000023), 1,
 9010000000000000001, 9014000000000000020, 9015000000000000023, 9001000000000000016, 9002000000000000015, 9003000000000000016,
 '往届单日票', '第一天', 'NORMAL', 9011000000000000001, '林*晴', 1, 1,
 'USED', NULL, NULL, NULL, '2026-09-05 10:12:33', '2026-09-05 10:12:33', '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 40 DAY), NOW(), 9010000000000000001, 9029000000000000004, 0, 0),
(9018000000000000024, 'TK20260901001024', CONCAT('MZ-DEMO-QR-', 9018000000000000024), 1,
 9010000000000000001, 9014000000000000020, 9015000000000000023, 9001000000000000016, 9002000000000000015, 9003000000000000016,
 '往届单日票', '第一天', 'NORMAL', 9011000000000000002, '顾*舟', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', '核销后因设备故障撤销核销，票回到待使用（ADM-G03）',
 DATE_SUB(NOW(), INTERVAL 40 DAY), NOW(), 9010000000000000001, 9029000000000000004, 0, 0),
(9018000000000000025, 'TK20260831001025', CONCAT('MZ-DEMO-QR-', 9018000000000000025), 1,
 9010000000000000002, 9014000000000000021, 9015000000000000024, 9001000000000000016, 9002000000000000015, 9003000000000000016,
 '往届单日票', '第一天', 'NORMAL', 9011000000000000005, '许*和', 1, 1,
 'USED', NULL, NULL, NULL, '2026-09-05 10:20:41', '2026-09-05 10:20:41', '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 41 DAY), NOW(), 9010000000000000002, 9029000000000000004, 0, 0),
(9018000000000000026, 'TK20260831001026', CONCAT('MZ-DEMO-QR-', 9018000000000000026), 1,
 9010000000000000002, 9014000000000000021, 9015000000000000025, 9001000000000000016, NULL, 9003000000000000023,
 '往届双日 VIP 票', NULL, 'VIP', 9011000000000000005, '许*和', 2, 3,
 'USED', NULL, NULL, NULL, '2026-09-05 10:25:00', '2026-09-06 09:30:12', '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', 'VIP 两日各入场一次，entry_limit=3 还剩 1 次',
 DATE_SUB(NOW(), INTERVAL 41 DAY), NOW(), 9010000000000000002, 9029000000000000004, 0, 0),
(9018000000000000027, 'TK20260830001027', CONCAT('MZ-DEMO-QR-', 9018000000000000027), 1,
 9010000000000000003, 9014000000000000022, 9015000000000000026, 9001000000000000016, 9002000000000000016, 9003000000000000017,
 '往届单日票', '第二天', 'NORMAL', 9011000000000000007, '江*野', 1, 1,
 'USED', NULL, NULL, NULL, '2026-09-06 09:05:10', '2026-09-06 09:05:10', '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 42 DAY), NOW(), 9010000000000000003, 9029000000000000004, 0, 0),
(9018000000000000028, 'TK20260830001028', CONCAT('MZ-DEMO-QR-', 9018000000000000028), 1,
 9010000000000000003, 9014000000000000022, 9015000000000000026, 9001000000000000016, 9002000000000000016, 9003000000000000017,
 '往届单日票', '第二天', 'NORMAL', 9011000000000000008, '宋*', 1, 1,
 'USED', NULL, NULL, NULL, '2026-09-06 09:06:22', '2026-09-06 09:06:22', '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 42 DAY), NOW(), 9010000000000000003, 9029000000000000004, 0, 0),
(9018000000000000029, 'TK20260830001029', CONCAT('MZ-DEMO-QR-', 9018000000000000029), 1,
 9010000000000000003, 9014000000000000022, 9015000000000000026, 9001000000000000016, 9002000000000000016, 9003000000000000017,
 '往届单日票', '第二天', 'NORMAL', 9011000000000000009, '柳*安', 1, 1,
 'USED', NULL, NULL, NULL, '2026-09-06 09:11:58', '2026-09-06 09:11:58', '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', '手工输码核销',
 DATE_SUB(NOW(), INTERVAL 42 DAY), NOW(), 9010000000000000003, 9029000000000000004, 0, 0),
(9018000000000000030, 'TK20260831001030', CONCAT('MZ-DEMO-QR-', 9018000000000000030), 1,
 9010000000000000004, 9014000000000000023, 9015000000000000027, 9001000000000000016, 9002000000000000015, 9003000000000000016,
 '往届单日票', '第一天', 'NORMAL', 9011000000000000011, '白*', 0, 1,
 'VOIDED', 'REFUND', NULL, DATE_SUB(NOW(), INTERVAL 36 DAY), NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', '活动取消全额退款，票作废',
 DATE_SUB(NOW(), INTERVAL 41 DAY), NOW(), 9010000000000000004, 9029000000000000003, 0, 0),
(9018000000000000031, 'TK20260802001031', CONCAT('MZ-DEMO-QR-', 9018000000000000031), 1,
 9010000000000000005, 9014000000000000024, 9015000000000000028, 9001000000000000017, 9002000000000000017, 9003000000000000018,
 '冬日快闪票', '开展日（全天场）', 'NORMAL', 9011000000000000013, '邵*川', 1, 1,
 'USED', NULL, NULL, NULL, '2026-08-07 10:12:00', '2026-08-07 10:12:00', '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 70 DAY), NOW(), 9010000000000000005, 9029000000000000004, 0, 0),
(9018000000000000032, 'TK20260802001032', CONCAT('MZ-DEMO-QR-', 9018000000000000032), 1,
 9010000000000000005, 9014000000000000024, 9015000000000000028, 9001000000000000017, 9002000000000000017, 9003000000000000018,
 '冬日快闪票', '开展日（全天场）', 'NORMAL', 9011000000000000014, '元*', 1, 1,
 'USED', NULL, NULL, NULL, '2026-08-07 10:13:20', '2026-08-07 10:13:20', '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 70 DAY), NOW(), 9010000000000000005, 9029000000000000004, 0, 0),
(9018000000000000033, 'TK20260801001033', CONCAT('MZ-DEMO-QR-', 9018000000000000033), 1,
 9010000000000000006, 9014000000000000025, 9015000000000000029, 9001000000000000017, 9002000000000000017, 9003000000000000018,
 '冬日快闪票', '开展日（全天场）', 'NORMAL', 9011000000000000017, '罗*尘', 1, 1,
 'USED', NULL, NULL, NULL, '2026-08-07 10:20:45', '2026-08-07 10:20:45', '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 71 DAY), NOW(), 9010000000000000006, 9029000000000000004, 0, 0),
(9018000000000000034, 'TK20260703001034', CONCAT('MZ-DEMO-QR-', 9018000000000000034), 1,
 9010000000000000007, 9014000000000000026, 9015000000000000030, 9001000000000000018, 9002000000000000018, 9003000000000000019,
 '春日单日票', '第一天', 'NORMAL', 9011000000000000019, '孟*光', 1, 1,
 'USED', NULL, NULL, NULL, '2026-07-10 09:10:00', '2026-07-10 09:10:00', '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 100 DAY), NOW(), 9010000000000000007, 9029000000000000004, 0, 0),
(9018000000000000035, 'TK20260703001035', CONCAT('MZ-DEMO-QR-', 9018000000000000035), 1,
 9010000000000000007, 9014000000000000026, 9015000000000000030, 9001000000000000018, 9002000000000000018, 9003000000000000019,
 '春日单日票', '第一天', 'NORMAL', 9011000000000000020, '万里', 1, 1,
 'USED', NULL, NULL, NULL, '2026-07-10 09:11:30', '2026-07-10 09:11:30', '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 100 DAY), NOW(), 9010000000000000007, 9029000000000000004, 0, 0),
(9018000000000000036, 'TK20260702001036', CONCAT('MZ-DEMO-QR-', 9018000000000000036), 1,
 9010000000000000008, 9014000000000000027, 9015000000000000031, 9001000000000000018, 9002000000000000019, 9003000000000000020,
 '春日单日票', '第二天', 'NORMAL', 9011000000000000023, '简*竹', 1, 1,
 'USED', NULL, NULL, NULL, '2026-07-11 09:20:15', '2026-07-11 09:20:15', '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 101 DAY), NOW(), 9010000000000000008, 9029000000000000004, 0, 0),
(9018000000000000037, 'TK20260702001037', CONCAT('MZ-DEMO-QR-', 9018000000000000037), 1,
 9010000000000000008, 9014000000000000027, 9015000000000000031, 9001000000000000018, 9002000000000000019, 9003000000000000020,
 '春日单日票', '第二天', 'NORMAL', 9011000000000000024, '谷*眠', 1, 1,
 'USED', NULL, NULL, NULL, '2026-07-11 09:21:44', '2026-07-11 09:21:44', '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 DATE_SUB(NOW(), INTERVAL 101 DAY), NOW(), 9010000000000000008, 9029000000000000004, 0, 0),
(9018000000000000038, 'TK20260603001038', CONCAT('MZ-DEMO-QR-', 9018000000000000038), 1,
 9010000000000000009, 9014000000000000028, 9015000000000000032, 9001000000000000019, 9002000000000000020, 9003000000000000021,
 '跨年场票', '跨年夜场', 'NORMAL', 9011000000000000025, '席*欢', 1, 1,
 'USED', NULL, NULL, NULL, '2026-06-06 19:40:00', '2026-06-06 19:40:00', '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', 'TIME_WINDOW 场次，19:40 在 18:30-23:45 检票窗内',
 DATE_SUB(NOW(), INTERVAL 130 DAY), NOW(), 9010000000000000009, 9029000000000000004, 0, 0),
(9018000000000000039, 'TK20261005001039', CONCAT('MZ-DEMO-QR-', 9018000000000000039), 1,
 9010000000000000011, 9014000000000000031, 9015000000000000035, 9001000000000000002, 9002000000000000004, 9003000000000000005,
 '快闪展夜场票', '开展日（夜场）', 'NORMAL', 9011000000000000027, '殷*', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', '用户退款申请已被驳回，票继续有效',
 DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000011, 9010000000000000011, 0, 0),
(9018000000000000040, 'TK20261006001040', CONCAT('MZ-DEMO-QR-', 9018000000000000040), 1,
 9010000000000000012, 9014000000000000032, 9015000000000000036, 9001000000000000001, 9002000000000000001, 9003000000000000001,
 '单日普通票', '第一天（上午场）', 'NORMAL', 9011000000000000028, '陆*回', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', '退款初审已过，待复核',
 DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000012, 9010000000000000012, 0, 0),
(9018000000000000041, 'TK20261005001041', CONCAT('MZ-DEMO-QR-', 9018000000000000041), 1,
 9010000000000000019, 9014000000000000033, 9015000000000000037, 9001000000000000001, 9002000000000000002, 9003000000000000002,
 '单日普通票', '第二天（全天场）', 'NORMAL', 9011000000000000035, '安*宁', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', '退款复核已通过，待发起微信退款',
 DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000019, 9010000000000000019, 0, 0),
(9018000000000000042, 'TK20261003001042', CONCAT('MZ-DEMO-QR-', 9018000000000000042), 1,
 9010000000000000017, 9014000000000000034, 9015000000000000038, 9001000000000000002, 9002000000000000003, 9003000000000000004,
 '快闪展普通票', '开展日（全天场）', 'NORMAL', 9011000000000000033, '苗*忧', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', '退款处理中',
 DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000017, 9010000000000000017, 0, 0),
(9018000000000000043, 'TK20261001001043', CONCAT('MZ-DEMO-QR-', 9018000000000000043), 1,
 9010000000000000020, 9014000000000000035, 9015000000000000039, 9001000000000000002, 9002000000000000004, 9003000000000000005,
 '快闪展夜场票', '开展日（夜场）', 'NORMAL', 9011000000000000036, '滕*风', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2026-12-31 23:59:59', NULL, 0, 'PURCHASE', '退款失败待人工处理，票暂不冻结',
 DATE_SUB(NOW(), INTERVAL 10 DAY), NOW(), 9010000000000000020, 9010000000000000020, 0, 0);


-- 写入真实的二维码签名串（与 QrTokenService 同算法、同密钥）
--   payload  = {"v":qr_version,"t":ticket_no,"k":"TICKET","e":expireEpoch}
--   signature= Base64Url(HMAC-SHA256("v.t.k.e", manzhan.crypto.qr-sign-secret))
--   qr_token = Base64Url(payload) + "." + signature
-- 密钥取 application-local.yml 的 qr-sign-secret；核销端 manzhan-api-admin 不跑 demo profile，
-- 用的是同一把盐，故这些签名串在核销工作台可被扫码枪 / 摄像头正常验签。
UPDATE `ticket` t
JOIN (
  SELECT 'TK20261008001001' AS `ticket_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwODAwMTAwMSIsImsiOiJUSUNLRVQiLCJlIjoxODE0MzcxMTk5fQ.0bp3vPNnFAV60-Y9Ui3_n_-rPg8mI35lkN3jJYdKnXI' AS `qr_token`
  UNION ALL SELECT 'TK20261008001002' AS `ticket_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwODAwMTAwMiIsImsiOiJUSUNLRVQiLCJlIjoxODE0MzcxMTk5fQ.vd9c2tCLnZpGg_-CecWtnzujFGAG55xVhme0S0u27Sc' AS `qr_token`
  UNION ALL SELECT 'TK20261005001003' AS `ticket_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwNTAwMTAwMyIsImsiOiJUSUNLRVQiLCJlIjoxODE0MzcxMTk5fQ.Q6LawZHkEzK6IXdGI3iEy8RUrapsrBJV8KO4Vf9Tw4s' AS `qr_token`
  UNION ALL SELECT 'TK20261006001004' AS `ticket_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwNjAwMTAwNCIsImsiOiJUSUNLRVQiLCJlIjoxODE0MzcxMTk5fQ.fO5aYKRY4gbpcrQvZQle0d31T8yxJByjbylgAtmWGKk' AS `qr_token`
  UNION ALL SELECT 'TK20261006001005' AS `ticket_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwNjAwMTAwNSIsImsiOiJUSUNLRVQiLCJlIjoxODE0MzcxMTk5fQ.cgULwl5y9Cr96tmf8vLnQ-2v1SQ8QK6D6N-xzqkVZIo' AS `qr_token`
  UNION ALL SELECT 'TK20261006001006' AS `ticket_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwNjAwMTAwNiIsImsiOiJUSUNLRVQiLCJlIjoxODE0MzcxMTk5fQ.JlNhCUS3cUeDciBPXJBaSGYlNTtZTSTdKxqC8c0rT_E' AS `qr_token`
  UNION ALL SELECT 'TK20261004001007' AS `ticket_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwNDAwMTAwNyIsImsiOiJUSUNLRVQiLCJlIjoxODE0MzcxMTk5fQ.vUaDkbVjCkrynDdBFTCSkeavkP8WDl2OwyZe7Fo54mA' AS `qr_token`
  UNION ALL SELECT 'TK20261004001008' AS `ticket_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwNDAwMTAwOCIsImsiOiJUSUNLRVQiLCJlIjoxODE0MzcxMTk5fQ.D1rhxZf6VjwcYlTjJMdZeVdxpD_ap6DhhNp6YpGkXyY' AS `qr_token`
  UNION ALL SELECT 'TK20261004001009' AS `ticket_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwNDAwMTAwOSIsImsiOiJUSUNLRVQiLCJlIjoxODE0MzcxMTk5fQ.c_VUqZZ0nUgUTcDCU9gnFfn4GPOeIheiC8kFxLb2F4M' AS `qr_token`
  UNION ALL SELECT 'TK20260929001010' AS `ticket_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDkyOTAwMTAxMCIsImsiOiJUSUNLRVQiLCJlIjoxODE0MzcxMTk5fQ.WAVXxrpqiGI4A0mpAyAGmEvNUlS9LSSZ2R-GaEKjaq8' AS `qr_token`
  UNION ALL SELECT 'TK20260929001011' AS `ticket_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDkyOTAwMTAxMSIsImsiOiJUSUNLRVQiLCJlIjoxODE0MzcxMTk5fQ.3qAQCJSByLwNVNcSeRUtULHLdg7vDmU16iGpNvagqkk' AS `qr_token`
  UNION ALL SELECT 'TK20261007001012' AS `ticket_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwNzAwMTAxMiIsImsiOiJUSUNLRVQiLCJlIjoxODE0MzcxMTk5fQ.tsWBwCLBXlDYNlbQ_SNjQuLlzqeE2FnCVj0hKJ0Tnr0' AS `qr_token`
  UNION ALL SELECT 'TK20261009001013' AS `ticket_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwOTAwMTAxMyIsImsiOiJUSUNLRVQiLCJlIjoxODE0MzcxMTk5fQ.VefnPqHBEiYhhBCzW3fc-zcToarOShndDpUh5TjePAA' AS `qr_token`
  UNION ALL SELECT 'TK20261003001014' AS `ticket_no`, 1 AS `qr_version`, '2027-08-31 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwMzAwMTAxNCIsImsiOiJUSUNLRVQiLCJlIjoxODE5NzI3OTk5fQ.92ZKXK2rp1yFd7BTK7mpczfYu0A11vKIxJ5NqVZKWrE' AS `qr_token`
  UNION ALL SELECT 'TK20261003001015' AS `ticket_no`, 1 AS `qr_version`, '2027-08-31 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwMzAwMTAxNSIsImsiOiJUSUNLRVQiLCJlIjoxODE5NzI3OTk5fQ._WmZ9hHzOfATM9GkhDlGnIOMyzHXiz67y-oorRzENtM' AS `qr_token`
  UNION ALL SELECT 'TK20261007001016' AS `ticket_no`, 1 AS `qr_version`, '2027-08-31 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwNzAwMTAxNiIsImsiOiJUSUNLRVQiLCJlIjoxODE5NzI3OTk5fQ.0j30ZcnZqb4WR5v67Z3fLg6zsC5HuRl3oi4epqS8w6w' AS `qr_token`
  UNION ALL SELECT 'TK20261010001017' AS `ticket_no`, 1 AS `qr_version`, '2026-12-20 20:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAxMDAwMTAxNyIsImsiOiJUSUNLRVQiLCJlIjoxNzk3NzY4MDAwfQ.oAVzdgL2HgPKMemICI6D7Pvbhx_rX_hwDYCeJyj164Q' AS `qr_token`
  UNION ALL SELECT 'TK20261010001018' AS `ticket_no`, 1 AS `qr_version`, '2026-12-20 20:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAxMDAwMTAxOCIsImsiOiJUSUNLRVQiLCJlIjoxNzk3NzY4MDAwfQ.WuJDYtwaHKUjRFD3EoIlH6Crx2v5ne0XAD_haGvK9GQ' AS `qr_token`
  UNION ALL SELECT 'TK20261009001019' AS `ticket_no`, 1 AS `qr_version`, '2026-12-20 20:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwOTAwMTAxOSIsImsiOiJUSUNLRVQiLCJlIjoxNzk3NzY4MDAwfQ.CSJZRSFz5QvlOTREdxkT_XeQstINf3CzGBam5QmzS7U' AS `qr_token`
  UNION ALL SELECT 'TK20261006001020' AS `ticket_no`, 1 AS `qr_version`, '2026-12-20 20:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwNjAwMTAyMCIsImsiOiJUSUNLRVQiLCJlIjoxNzk3NzY4MDAwfQ.6WR9U925cEEIJbVXMRDw_Tdtz8H1hY3421RkG9yPvgQ' AS `qr_token`
  UNION ALL SELECT 'TK20261001001021' AS `ticket_no`, 1 AS `qr_version`, '2026-12-20 20:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwMTAwMTAyMSIsImsiOiJUSUNLRVQiLCJlIjoxNzk3NzY4MDAwfQ.fMovvLm0L016KscoWnyJrrFNCB91mKC2mvE5z8HpY7A' AS `qr_token`
  UNION ALL SELECT 'TK20261001001022' AS `ticket_no`, 2 AS `qr_version`, '2026-12-20 20:00:00' AS `expire_time`, 'eyJ2IjoyLCJ0IjoiVEsyMDI2MTAwMTAwMTAyMiIsImsiOiJUSUNLRVQiLCJlIjoxNzk3NzY4MDAwfQ.Owrc0_rObTT8wZofJaxtFs2t9FmeqaGtIw_G5Wa2jgw' AS `qr_token`
  UNION ALL SELECT 'TK20260901001023' AS `ticket_no`, 1 AS `qr_version`, '2026-09-06 18:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDkwMTAwMTAyMyIsImsiOiJUSUNLRVQiLCJlIjoxNzg4Njg4ODAwfQ.xqei5iixzgspw1zV7M-or6eoYJVzlJ0sZtErtKRth5E' AS `qr_token`
  UNION ALL SELECT 'TK20260901001024' AS `ticket_no`, 1 AS `qr_version`, '2026-09-06 18:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDkwMTAwMTAyNCIsImsiOiJUSUNLRVQiLCJlIjoxNzg4Njg4ODAwfQ.OaN9YxcB188zAn_sgjBx7ml4R6mWSAJ9CbpbPOaC-Ls' AS `qr_token`
  UNION ALL SELECT 'TK20260831001025' AS `ticket_no`, 1 AS `qr_version`, '2026-09-06 18:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDgzMTAwMTAyNSIsImsiOiJUSUNLRVQiLCJlIjoxNzg4Njg4ODAwfQ.7lE--clwLrQvcSHJjbK2WSXcYyU2u_rJhdMNIBdBrvA' AS `qr_token`
  UNION ALL SELECT 'TK20260831001026' AS `ticket_no`, 1 AS `qr_version`, '2026-09-06 18:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDgzMTAwMTAyNiIsImsiOiJUSUNLRVQiLCJlIjoxNzg4Njg4ODAwfQ.GZ8C13fNEOCDsDViEW_c4nu1W-Riq8sHotagomVPHLE' AS `qr_token`
  UNION ALL SELECT 'TK20260830001027' AS `ticket_no`, 1 AS `qr_version`, '2026-09-06 18:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDgzMDAwMTAyNyIsImsiOiJUSUNLRVQiLCJlIjoxNzg4Njg4ODAwfQ.VXg0e6i6khCrp2KM8O4RoChk7XI1LTqM-sjcz3XOXs4' AS `qr_token`
  UNION ALL SELECT 'TK20260830001028' AS `ticket_no`, 1 AS `qr_version`, '2026-09-06 18:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDgzMDAwMTAyOCIsImsiOiJUSUNLRVQiLCJlIjoxNzg4Njg4ODAwfQ.lblaFcc89lSYPkybAQmViuJLGFufFHTb_VM5qtU5Vts' AS `qr_token`
  UNION ALL SELECT 'TK20260830001029' AS `ticket_no`, 1 AS `qr_version`, '2026-09-06 18:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDgzMDAwMTAyOSIsImsiOiJUSUNLRVQiLCJlIjoxNzg4Njg4ODAwfQ.hI__tblACwsFoL04mdTakrF1x6LTjm4lgDoDdONEPh8' AS `qr_token`
  UNION ALL SELECT 'TK20260831001030' AS `ticket_no`, 1 AS `qr_version`, '2026-09-06 18:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDgzMTAwMTAzMCIsImsiOiJUSUNLRVQiLCJlIjoxNzg4Njg4ODAwfQ.pI3TQ3fHDMNBc112O73Vx9AZc7xT1jEZkki3nyH9gvo' AS `qr_token`
  UNION ALL SELECT 'TK20260802001031' AS `ticket_no`, 1 AS `qr_version`, '2026-08-07 18:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDgwMjAwMTAzMSIsImsiOiJUSUNLRVQiLCJlIjoxNzg2MDk2ODAwfQ.1kAfrVmAj-8_e5HIgDquo041wU5XHPVGMGQYBwe7d6c' AS `qr_token`
  UNION ALL SELECT 'TK20260802001032' AS `ticket_no`, 1 AS `qr_version`, '2026-08-07 18:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDgwMjAwMTAzMiIsImsiOiJUSUNLRVQiLCJlIjoxNzg2MDk2ODAwfQ.Hi2hDT1YvR0i3_gCzloXxnxYPtqhy_LijMxsiZ-qlXc' AS `qr_token`
  UNION ALL SELECT 'TK20260801001033' AS `ticket_no`, 1 AS `qr_version`, '2026-08-07 18:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDgwMTAwMTAzMyIsImsiOiJUSUNLRVQiLCJlIjoxNzg2MDk2ODAwfQ.cqBiFLuVEiE9cdzTksvxP02yu83ajNINktF3BWed2T4' AS `qr_token`
  UNION ALL SELECT 'TK20260703001034' AS `ticket_no`, 1 AS `qr_version`, '2026-07-11 18:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDcwMzAwMTAzNCIsImsiOiJUSUNLRVQiLCJlIjoxNzgzNzY0MDAwfQ.pa3Ho8-wdEf_BW5RPZmlBllXtZjdF8Usv9NeDVKeVv0' AS `qr_token`
  UNION ALL SELECT 'TK20260703001035' AS `ticket_no`, 1 AS `qr_version`, '2026-07-11 18:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDcwMzAwMTAzNSIsImsiOiJUSUNLRVQiLCJlIjoxNzgzNzY0MDAwfQ.iYWOedzevdDMNMGqePaSM0-EDOt_p18nQlfVR8mLz-E' AS `qr_token`
  UNION ALL SELECT 'TK20260702001036' AS `ticket_no`, 1 AS `qr_version`, '2026-07-11 18:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDcwMjAwMTAzNiIsImsiOiJUSUNLRVQiLCJlIjoxNzgzNzY0MDAwfQ.8vh09tHOFY3IVA_Mdm-Ugtz_k1cPUBrpVhYvmQRKmGg' AS `qr_token`
  UNION ALL SELECT 'TK20260702001037' AS `ticket_no`, 1 AS `qr_version`, '2026-07-11 18:00:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDcwMjAwMTAzNyIsImsiOiJUSUNLRVQiLCJlIjoxNzgzNzY0MDAwfQ.pgZMWG7cnIp_V0_34Xcwo0swCqQTdNceBL6KutRXgqY' AS `qr_token`
  UNION ALL SELECT 'TK20260603001038' AS `ticket_no`, 1 AS `qr_version`, '2026-06-06 23:30:00' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MDYwMzAwMTAzOCIsImsiOiJUSUNLRVQiLCJlIjoxNzgwNzU5ODAwfQ.jbewmnlj81mgNYN2-dXpBYJVguxumhFyNxTg8809l90' AS `qr_token`
  UNION ALL SELECT 'TK20261005001039' AS `ticket_no`, 1 AS `qr_version`, '2027-08-31 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwNTAwMTAzOSIsImsiOiJUSUNLRVQiLCJlIjoxODE5NzI3OTk5fQ.ME88VoKRZRpO-AUsi5PI5iQLI1m_swHbV1PaRaHBggc' AS `qr_token`
  UNION ALL SELECT 'TK20261006001040' AS `ticket_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwNjAwMTA0MCIsImsiOiJUSUNLRVQiLCJlIjoxODE0MzcxMTk5fQ.6i1xOTi86g497FmFYw45JhnUJsO980qoytvP4T1xUFs' AS `qr_token`
  UNION ALL SELECT 'TK20261005001041' AS `ticket_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwNTAwMTA0MSIsImsiOiJUSUNLRVQiLCJlIjoxODE0MzcxMTk5fQ.ZKXwRRbsbGFvVLyf0LIsTOR0yUhnEP51Vjn7gp0mfNk' AS `qr_token`
  UNION ALL SELECT 'TK20261003001042' AS `ticket_no`, 1 AS `qr_version`, '2027-08-31 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwMzAwMTA0MiIsImsiOiJUSUNLRVQiLCJlIjoxODE5NzI3OTk5fQ.GiPTgLahbdzGhR2v2BfTvvpPGnO4kJPP8GEJ8c4UBgA' AS `qr_token`
  UNION ALL SELECT 'TK20261001001043' AS `ticket_no`, 1 AS `qr_version`, '2027-08-31 23:59:59' AS `expire_time`, 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAwMTAwMTA0MyIsImsiOiJUSUNLRVQiLCJlIjoxODE5NzI3OTk5fQ.aKSdAbQ4m1ATDNygoNF4fYtapBXeYHrBRTWgsGRuaFA' AS `qr_token`
) s ON s.`ticket_no` = t.`ticket_no`
SET t.`qr_token` = s.`qr_token`, t.`qr_version` = s.`qr_version`, t.`expire_time` = s.`expire_time`;

-- 今日场次的可核销票（演示核销正向闭环用）：绑定上面的今日场次 9002000000000000050，
-- qr_token 为本地盐（application-local.yml 的 qr-sign-secret）签出的真实 HMAC 串，
-- 故核销端（local profile）扫码 / 手工输码均可走通。expire_time 远未过期。
-- ⚠ 本二票同样计入订单 001 / 明细 001 的 ticket_count（合计口径 = 4 张）——
--   修正自旧版的 2，否则违反「断言 b 出票数一致」。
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
(9018000000000000501, 'TK20261013005001', 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAxMzAwNTAwMSIsImsiOiJUSUNLRVQiLCJlIjoxODMwMjY4Nzk5fQ.RrRdaWuf2HcXfZVGqNZaJAtazRtwYfPmRZWlCO4Yu7I', 1,
 9010000000000000001, 9014000000000000001, 9015000000000000001, 9001000000000000001, 9002000000000000050, 9003000000000000001,
 '单日普通票', '演示今日场（Demo Today）', 'NORMAL', 9011000000000000001, '林*晴', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2027-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 NOW(), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9018000000000000502, 'TK20261013005002', 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTAxMzAwNTAwMiIsImsiOiJUSUNLRVQiLCJlIjoxODMwMjY4Nzk5fQ.y4KDkjA1D8cUDc8SMucfSQ75QkKYWr__Daydlaq7ytg', 1,
 9010000000000000001, 9014000000000000001, 9015000000000000001, 9001000000000000001, 9002000000000000050, 9003000000000000001,
 '单日普通票', '演示今日场（Demo Today）', 'NORMAL', 9011000000000000002, '顾*舟', 0, 1,
 'UNUSED', NULL, NULL, NULL, NULL, NULL, '2027-12-31 23:59:59', NULL, 0, 'PURCHASE', NULL,
 NOW(), NOW(), 9010000000000000001, 9010000000000000001, 0, 0);


-- =====================================================================
-- 六、核销记录（verify_record）
-- ---------------------------------------------------------------------
-- 覆盖 3 种核销方式（CAMERA / SCANNER / MANUAL）× 2 种核销端（PC / MOBILE），
-- 并含一条**已撤销核销**（is_revoked=1）用于演示「核销记录 → 撤销」。
-- 唯一键 uk_verify_ticket_seq(ticket_id, entry_seq)：
--   VIP 票 T26 有 entry_seq=1/2 两条（多次入场），其余票各 1 条。
-- used_count 与本表行数严格一致。
-- =====================================================================
INSERT IGNORE INTO `verify_record` (
  `id`, `ticket_id`, `ticket_no`, `user_id`, `event_id`, `session_id`, `entry_seq`,
  `verify_method`, `verify_channel`, `verify_admin_id`, `verify_admin_name`,
  `verify_time`, `verify_ip`, `device_info`,
  `is_revoked`, `revoke_admin_id`, `revoke_admin_name`, `revoke_time`, `revoke_reason`, `revoke_ip`,
  `created_at`
) VALUES
(9019000000000000001, 9018000000000000023, 'TK20260901001023', 9010000000000000001, 9001000000000000016, 9002000000000000015, 1,
 'CAMERA', 'PC', 9029000000000000004, '核销员01', '2026-09-05 10:12:33', '10.20.30.41', 'Chrome 141 / Windows 11 / IPCAM-01', 0, NULL, NULL, NULL, NULL, NULL, '2026-09-05 10:12:33'),
(9019000000000000002, 9018000000000000024, 'TK20260901001024', 9010000000000000001, 9001000000000000016, 9002000000000000015, 1,
 'SCANNER', 'MOBILE', 9029000000000000004, '核销员01', '2026-09-05 10:15:02', '10.20.30.88', 'Android 16 / handheld scanner M2', 1,
 9029000000000000001, '超级管理员', '2026-09-05 10:18:40', '手持终端与闸机重复扫码，同一张票被记了两次入场，撤销本次核销（ADM-G03）', '10.20.30.41', '2026-09-05 10:15:02'),
(9019000000000000003, 9018000000000000025, 'TK20260831001025', 9010000000000000002, 9001000000000000016, 9002000000000000015, 1,
 'CAMERA', 'PC', 9029000000000000004, '核销员01', '2026-09-05 10:20:41', '10.20.30.41', 'Chrome 141 / Windows 11 / IPCAM-01', 0, NULL, NULL, NULL, NULL, NULL, '2026-09-05 10:20:41'),
(9019000000000000004, 9018000000000000026, 'TK20260831001026', 9010000000000000002, 9001000000000000016, NULL, 1,
 'CAMERA', 'PC', 9029000000000000004, '核销员01', '2026-09-05 10:25:00', '10.20.30.41', 'Chrome 141 / Windows 11 / IPCAM-01', 0, NULL, NULL, NULL, NULL, NULL, '2026-09-05 10:25:00'),
(9019000000000000005, 9018000000000000026, 'TK20260831001026', 9010000000000000002, 9001000000000000016, NULL, 2,
 'SCANNER', 'PC', 9029000000000000006, '核销员02', '2026-09-06 09:30:12', '10.20.30.52', 'Chrome 141 / Windows 11 / handheld scanner M1', 0, NULL, NULL, NULL, NULL, NULL, '2026-09-06 09:30:12'),
(9019000000000000006, 9018000000000000027, 'TK20260830001027', 9010000000000000003, 9001000000000000016, 9002000000000000016, 1,
 'SCANNER', 'PC', 9029000000000000004, '核销员01', '2026-09-06 09:05:10', '10.20.30.52', 'Chrome 141 / Windows 11 / handheld scanner M1', 0, NULL, NULL, NULL, NULL, NULL, '2026-09-06 09:05:10'),
(9019000000000000007, 9018000000000000028, 'TK20260830001028', 9010000000000000003, 9001000000000000016, 9002000000000000016, 1,
 'SCANNER', 'PC', 9029000000000000004, '核销员01', '2026-09-06 09:06:22', '10.20.30.52', 'Chrome 141 / Windows 11 / handheld scanner M1', 0, NULL, NULL, NULL, NULL, NULL, '2026-09-06 09:06:22'),
(9019000000000000008, 9018000000000000029, 'TK20260830001029', 9010000000000000003, 9001000000000000016, 9002000000000000016, 1,
 'MANUAL', 'PC', 9029000000000000004, '核销员01', '2026-09-06 09:11:58', '10.20.30.41', 'Chrome 141 / Windows 11', 0, NULL, NULL, NULL, NULL, NULL, '2026-09-06 09:11:58'),
(9019000000000000009, 9018000000000000031, 'TK20260802001031', 9010000000000000005, 9001000000000000017, 9002000000000000017, 1,
 'CAMERA', 'MOBILE', 9029000000000000006, '核销员02', '2026-08-07 10:12:00', '10.20.30.88', 'Android 16 / handheld scanner M2', 0, NULL, NULL, NULL, NULL, NULL, '2026-08-07 10:12:00'),
(9019000000000000010, 9018000000000000032, 'TK20260802001032', 9010000000000000005, 9001000000000000017, 9002000000000000017, 1,
 'CAMERA', 'MOBILE', 9029000000000000006, '核销员02', '2026-08-07 10:13:20', '10.20.30.88', 'Android 16 / handheld scanner M2', 0, NULL, NULL, NULL, NULL, NULL, '2026-08-07 10:13:20'),
(9019000000000000011, 9018000000000000033, 'TK20260801001033', 9010000000000000006, 9001000000000000017, 9002000000000000017, 1,
 'SCANNER', 'PC', 9029000000000000004, '核销员01', '2026-08-07 10:20:45', '10.20.30.52', 'Chrome 141 / Windows 11 / handheld scanner M1', 0, NULL, NULL, NULL, NULL, NULL, '2026-08-07 10:20:45'),
(9019000000000000012, 9018000000000000034, 'TK20260703001034', 9010000000000000007, 9001000000000000018, 9002000000000000018, 1,
 'CAMERA', 'PC', 9029000000000000004, '核销员01', '2026-07-10 09:10:00', '10.20.30.41', 'Chrome 141 / Windows 11 / IPCAM-01', 0, NULL, NULL, NULL, NULL, NULL, '2026-07-10 09:10:00'),
(9019000000000000013, 9018000000000000035, 'TK20260703001035', 9010000000000000007, 9001000000000000018, 9002000000000000018, 1,
 'CAMERA', 'PC', 9029000000000000004, '核销员01', '2026-07-10 09:11:30', '10.20.30.41', 'Chrome 141 / Windows 11 / IPCAM-01', 0, NULL, NULL, NULL, NULL, NULL, '2026-07-10 09:11:30'),
(9019000000000000014, 9018000000000000036, 'TK20260702001036', 9010000000000000008, 9001000000000000018, 9002000000000000019, 1,
 'SCANNER', 'PC', 9029000000000000004, '核销员01', '2026-07-11 09:20:15', '10.20.30.52', 'Chrome 141 / Windows 11 / handheld scanner M1', 0, NULL, NULL, NULL, NULL, NULL, '2026-07-11 09:20:15'),
(9019000000000000015, 9018000000000000037, 'TK20260702001037', 9010000000000000008, 9001000000000000018, 9002000000000000019, 1,
 'SCANNER', 'PC', 9029000000000000004, '核销员01', '2026-07-11 09:21:44', '10.20.30.52', 'Chrome 141 / Windows 11 / handheld scanner M1', 0, NULL, NULL, NULL, NULL, NULL, '2026-07-11 09:21:44'),
(9019000000000000016, 9018000000000000038, 'TK20260603001038', 9010000000000000009, 9001000000000000019, 9002000000000000020, 1,
 'CAMERA', 'MOBILE', 9029000000000000006, '核销员02', '2026-06-06 19:40:00', '10.20.30.88', 'Android 16 / handheld scanner M2', 0, NULL, NULL, NULL, NULL, NULL, '2026-06-06 19:40:00');


-- =====================================================================
-- 七、票券转让（transfer_record）
-- ---------------------------------------------------------------------
-- 4 种状态全覆盖：PENDING 待领取 / CLAIMED 已领取 / CANCELLED 已取消 / EXPIRED 已过期
-- 转让只改 ticket 的持有人，票码与订单归属不变（BR-TR-004）。
-- =====================================================================
INSERT IGNORE INTO `transfer_record` (
  `id`, `transfer_no`, `ticket_id`, `ticket_no`, `event_id`,
  `from_user_id`, `from_realname_id`, `to_user_id`, `to_realname_id`, `to_realname_mask`,
  `transfer_code`, `status`, `expire_time`, `initiate_time`, `claim_time`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9022000000000000001, 'TR20261008001001', 9018000000000000002, 'TK20261008001002', 9001000000000000001,
 9010000000000000001, 9011000000000000002, NULL, NULL, NULL,
 'tc_demo8f3a2b1c9d4e7f60', 'PENDING', DATE_ADD(NOW(), INTERVAL 18 HOUR), DATE_SUB(NOW(), INTERVAL 6 HOUR), NULL,
 '对方尚未领取，可在 C 端「我的 → 票券转让」中取消',
 DATE_SUB(NOW(), INTERVAL 6 HOUR), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9022000000000000002, 'TR20261004001002', 9018000000000000007, 'TK20261004001007', 9001000000000000001,
 9010000000000000004, 9011000000000000010, 9010000000000000019, 9011000000000000035, '安*宁',
 'tc_demo1a2b3c4d5e6f7081', 'CLAIMED', DATE_SUB(NOW(), INTERVAL 16 HOUR), DATE_SUB(NOW(), INTERVAL 20 HOUR), DATE_SUB(NOW(), INTERVAL 18 HOUR),
 '已完成转让，票券持有人变更为安*宁',
 DATE_SUB(NOW(), INTERVAL 20 HOUR), NOW(), 9010000000000000004, 9010000000000000019, 0, 0),
(9022000000000000003, 'TR20261004001003', 9018000000000000008, 'TK20261004001008', 9001000000000000001,
 9010000000000000004, 9011000000000000011, NULL, NULL, NULL,
 'tc_demo2b3c4d5e6f708192', 'CANCELLED', DATE_SUB(NOW(), INTERVAL 17 HOUR), DATE_SUB(NOW(), INTERVAL 19 HOUR), NULL,
 '受让人主动取消',
 DATE_SUB(NOW(), INTERVAL 19 HOUR), NOW(), 9010000000000000004, 9010000000000000004, 0, 0),
(9022000000000000004, 'TR20261004001004', 9018000000000000009, 'TK20261004001009', 9001000000000000001,
 9010000000000000004, 9011000000000000012, NULL, NULL, NULL,
 'tc_demo3c4d5e6f708192a3', 'EXPIRED', DATE_SUB(NOW(), INTERVAL 6 HOUR), DATE_SUB(NOW(), INTERVAL 30 HOUR), NULL,
 '超过领取时限未领取，转让单自动过期',
 DATE_SUB(NOW(), INTERVAL 30 HOUR), NOW(), 9010000000000000004, NULL, 0, 0);


-- =====================================================================
-- 八、通行证申请与凭证（pass_apply / pass）
-- ---------------------------------------------------------------------
-- pass_apply.pass_type 只有两个可申请值（COSER_FREE / OFFICIAL_PHOTOGRAPHER，
-- BR-PASS-005/006）；其余五类由主办方直接发放、不产生申请记录。
-- 审核四态全覆盖：PENDING / APPROVED / RETURNED（可重提）/ REJECTED。
-- =====================================================================
INSERT IGNORE INTO `pass_apply` (
  `id`, `apply_no`, `user_id`, `pass_type`, `event_id`, `realname_id`, `realname_mask`,
  `form_data`, `contact_phone_mask`, `org_name`,
  `audit_status`, `auditor_id`, `auditor_name`, `audit_time`, `audit_opinion`, `return_count`, `pass_id`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9020000000000000001, 'PA20261005001001', 9010000000000000001, 'COSER_FREE', 9001000000000000011,
 9011000000000000001, '林*晴',
 '{"coserName":"林晚晴","socialAccount":"@晚晴不晚","works":"独立插画师，作品《幻境》系列","experience":"参加过 2025 上海冬漫展 Cosplay 巡游"}',
 '138****1001', NULL, 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 5 DAY),
 '作品集与巡游经历符合要求，准予发放', 0, 9021000000000000001,
 DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000001, 9029000000000000002, 0, 0),
(9020000000000000002, 'PA20261006001002', 9010000000000000002, 'OFFICIAL_PHOTOGRAPHER', 9001000000000000011,
 9011000000000000004, '苏*航',
 '{"realName":"苏亦航","mediaName":"自由摄影师","portfolioUrl":"/api/public/file/signup/demo-portfolio-01.pdf","shootCategory":"活动纪实","certNo":"摄影家协会会员证"}',
 '138****1002', '独立摄影师', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 4 DAY),
 '资质齐全，准予发放', 0, 9021000000000000002,
 DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000002, 9029000000000000002, 0, 0),
(9020000000000000003, 'PA20261008001003', 9010000000000000003, 'COSER_FREE', 9001000000000000001,
 9011000000000000007, '江*野',
 '{"coserName":"江照野","socialAccount":"@照野","works":"古风剑客，扮相参考《剑风》","experience":"2024 年起参与漫展巡游"}',
 '138****1003', NULL, 'PENDING', NULL, NULL, NULL, NULL, 0, NULL,
 DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9020000000000000004, 'PA20261007001004', 9010000000000000005, 'OFFICIAL_PHOTOGRAPHER', 9001000000000000001,
 9011000000000000013, '邵*川',
 '{"realName":"邵延川","mediaName":"风物摄影工作室","portfolioUrl":"","shootCategory":"人像","certNo":""}',
 '138****1005', '风物摄影工作室', 'RETURNED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 3 DAY),
 '作品集链接为空且未填写从业证明编号，请补充后重新提交', 1, NULL,
 DATE_SUB(NOW(), INTERVAL 4 DAY), NOW(), 9010000000000000005, 9029000000000000002, 0, 0),
(9020000000000000005, 'PA20261004001005', 9010000000000000006, 'COSER_FREE', 9001000000000000001,
 9011000000000000016, '岑*',
 '{"coserName":"","socialAccount":"","works":"","experience":""}',
 '138****1006', NULL, 'REJECTED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 6 DAY),
 '表单全部为空且未附作品说明，不符合发放条件（ADM-P02）', 0, NULL,
 DATE_SUB(NOW(), INTERVAL 7 DAY), NOW(), 9010000000000000006, 9029000000000000002, 0, 0),
(9020000000000000006, 'PA20261009001006', 9010000000000000007, 'COSER_FREE', 9001000000000000011,
 9011000000000000019, '孟*光',
 '{"coserName":"孟拾光","socialAccount":"@拾光拾光","works":"机甲战士，自制道具","experience":"三年 cos 制作经验，接过 6 场漫展"}',
 '138****1007', '拾光道具工坊', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 2 DAY),
 '道具原创性说明充分，准予发放', 0, 9021000000000000003,
 DATE_SUB(NOW(), INTERVAL 3 DAY), NOW(), 9010000000000000007, 9029000000000000002, 0, 0),
(9020000000000000007, 'PA20261010001007', 9010000000000000008, 'OFFICIAL_PHOTOGRAPHER', 9001000000000000001,
 9011000000000000022, '施*堂',
 '{"realName":"施明堂","mediaName":"城市影像","portfolioUrl":"/api/public/file/signup/demo-portfolio-02.pdf","shootCategory":"城市纪实","certNo":"CP"}',
 '138****1008', '城市影像', 'PENDING', NULL, NULL, NULL, NULL, 0, NULL,
 DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000008, 9010000000000000008, 0, 0),
(9020000000000000008, 'PA20261009001008', 9010000000000000015, 'COSER_FREE', 9001000000000000011,
 9011000000000000031, '桑*',
 '{"coserName":"桑晚","socialAccount":"@晚桑","works":"汉服 /Lolita","experience":""}',
 '138****1015', NULL, 'RETURNED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 3 DAY),
 '未填写参展或巡游经历，且缺少一张正面照，请补充后重新提交', 1, NULL,
 DATE_SUB(NOW(), INTERVAL 4 DAY), NOW(), 9010000000000000015, 9029000000000000002, 0, 0);


-- =====================================================================
-- 九、通行证（pass）
-- ---------------------------------------------------------------------
-- pass.type **七类全覆盖**：
--   COSER_FREE / OFFICIAL_PHOTOGRAPHER 来自 pass_apply（3 份）
--   STAFF / EXHIBITOR / PARTNER / GUEST / PRESS 主办方直接发放（pass_apply_id 为空）
-- 状态三值全覆盖：UNUSED / EXPIRED（往届通行证自然到期）/ VOIDED（吊销）
-- 唯一键 uk_pass_physical(event_id, physical_pass_no)：
--   嘉宾证 P7 只发电子证（physical_pass_no 为空），故 E1 下只有 0001~0004 四张实体证。
-- =====================================================================
INSERT IGNORE INTO `pass` (
  `id`, `pass_no`, `user_id`, `type`, `event_id`, `pass_apply_id`,
  `realname_id`, `realname_mask`, `org_name`, `physical_pass_no`,
  `valid_start`, `valid_end`, `verify_count`, `first_verify_time`, `last_verify_time`, `last_verify_admin_id`,
  `qr_token`, `qr_version`, `status`, `revoke_reason`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9021000000000000001, 'PS20261010020001', 9010000000000000001, 'COSER_FREE', 9001000000000000011, 9020000000000000001,
 9011000000000000001, '林*晴', NULL, 'PS-E3-2026-0001', '2026-12-19 08:00:00', '2026-12-20 20:00:00',
 0, NULL, NULL, NULL, CONCAT('MZ-DEMO-PASS-', 9021000000000000001), 1, 'UNUSED', NULL, '由 COSER 自由行申请审核通过后自动发放',
 DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9029000000000000002, 9029000000000000002, 0, 0),
(9021000000000000002, 'PS20261010020002', 9010000000000000002, 'OFFICIAL_PHOTOGRAPHER', 9001000000000000011, 9020000000000000002,
 9011000000000000004, '苏*航', '独立摄影师', 'PS-E3-2026-0002', '2026-12-19 08:00:00', '2026-12-20 20:00:00',
 0, NULL, NULL, NULL, CONCAT('MZ-DEMO-PASS-', 9021000000000000002), 1, 'UNUSED', NULL, '官方摄影师凭证',
 DATE_SUB(NOW(), INTERVAL 4 DAY), NOW(), 9029000000000000002, 9029000000000000002, 0, 0),
(9021000000000000003, 'PS20261008020003', 9010000000000000007, 'COSER_FREE', 9001000000000000011, 9020000000000000006,
 9011000000000000019, '孟*光', '拾光道具工坊', 'PS-E3-2026-0003', '2026-12-19 08:00:00', '2026-12-20 20:00:00',
 0, NULL, NULL, NULL, CONCAT('MZ-DEMO-PASS-', 9021000000000000003), 1, 'UNUSED', NULL, NULL,
 DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9029000000000000002, 9029000000000000002, 0, 0),
(9021000000000000004, 'PS20261008020004', 9010000000000000002, 'STAFF', 9001000000000000001, NULL,
 9011000000000000005, '许*和', '漫展组委会', 'PS-E1-2026-0001', '2026-12-19 07:00:00', '2026-12-20 23:00:00',
 3, '2026-12-19 08:02:10', '2026-12-20 20:05:44', 9029000000000000004, CONCAT('MZ-DEMO-PASS-', 9021000000000000004), 1, 'UNUSED', NULL,
 '工作人员证：多日多次核验（verify_count 累加，不改 status）',
 DATE_SUB(NOW(), INTERVAL 20 DAY), NOW(), 9029000000000000001, 9029000000000000004, 0, 0),
(9021000000000000005, 'PS20261008020005', 9010000000000000004, 'EXHIBITOR', 9001000000000000001, NULL,
 9011000000000000012, '崔*微', '山与海手作', 'PS-E1-2026-0002', '2026-12-19 08:00:00', '2026-12-20 20:00:00',
 0, NULL, NULL, NULL, CONCAT('MZ-DEMO-PASS-', 9021000000000000005), 1, 'UNUSED', NULL, '摊位摊主凭证，主办方直接发放',
 DATE_SUB(NOW(), INTERVAL 20 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9021000000000000006, 'PS20261007020006', 9010000000000000005, 'PARTNER', 9001000000000000001, NULL,
 9011000000000000015, '尹*', '星漫传媒', 'PS-E1-2026-0003', '2026-12-19 08:00:00', '2026-12-20 20:00:00',
 0, NULL, NULL, NULL, CONCAT('MZ-DEMO-PASS-', 9021000000000000006), 1, 'UNUSED', NULL, '合作伙伴凭证',
 DATE_SUB(NOW(), INTERVAL 20 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9021000000000000007, 'PS20261006020007', 9010000000000000008, 'GUEST', 9001000000000000001, NULL,
 9011000000000000023, '简*竹', NULL, NULL, '2026-12-19 08:00:00', '2026-12-20 20:00:00',
 0, NULL, NULL, NULL, CONCAT('MZ-DEMO-PASS-', 9021000000000000007), 1, 'UNUSED', NULL, '嘉宾凭证：只发电子证，无实体编号',
 DATE_SUB(NOW(), INTERVAL 20 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9021000000000000008, 'PS20261005020008', 9010000000000000009, 'PRESS', 9001000000000000001, NULL,
 9011000000000000025, '席*欢', '漫研快讯', 'PS-E1-2026-0004', '2026-12-19 08:00:00', '2026-12-20 20:00:00',
 0, NULL, NULL, NULL, CONCAT('MZ-DEMO-PASS-', 9021000000000000008), 1, 'VOIDED',
 '媒体信息登记有误（机构名与从业证明不符），已吊销并要求重新申请（ADM-P05）', '媒体凭证',
 DATE_SUB(NOW(), INTERVAL 20 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9021000000000000009, 'PS20260915020009', 9010000000000000001, 'COSER_FREE', 9001000000000000016, NULL,
 9011000000000000001, '林*晴', NULL, 'PS-E8-2026-0001', '2026-09-05 08:00:00', '2026-09-06 18:00:00',
 1, '2026-09-05 09:58:22', '2026-09-05 09:58:22', 9029000000000000004, CONCAT('MZ-DEMO-PASS-', 9021000000000000009), 1, 'EXPIRED', NULL,
 '往届通行证，有效期已过，自然失效',
 DATE_SUB(NOW(), INTERVAL 60 DAY), NOW(), 9029000000000000001, NULL, 0, 0),
(9021000000000000010, 'PS20260915020010', 9010000000000000002, 'OFFICIAL_PHOTOGRAPHER', 9001000000000000016, NULL,
 9011000000000000004, '苏*航', '独立摄影师', 'PS-E8-2026-0002', '2026-09-05 08:00:00', '2026-09-06 18:00:00',
 2, '2026-09-05 09:55:10', '2026-09-06 09:41:03', 9029000000000000004, CONCAT('MZ-DEMO-PASS-', 9021000000000000010), 1, 'EXPIRED', NULL,
 '往届官方摄影师凭证，两日各核验一次',
 DATE_SUB(NOW(), INTERVAL 60 DAY), NOW(), 9029000000000000001, 9029000000000000004, 0, 0);

UPDATE `pass` p
JOIN (
  SELECT 'PS20261010020001' AS `pass_no`, 1 AS `qr_version`, '2026-12-20 20:00:00' AS `valid_end`, 'eyJ2IjoxLCJ0IjoiUFMyMDI2MTAxMDAyMDAwMSIsImsiOiJQQVNTIiwiZSI6MTc5Nzc2ODAwMH0.wf3p3OCYobs8NSaoG3MZ4HAsjahXP3b64EuzL6QKEcA' AS `qr_token`
  UNION ALL SELECT 'PS20261010020002' AS `pass_no`, 1 AS `qr_version`, '2026-12-20 20:00:00' AS `valid_end`, 'eyJ2IjoxLCJ0IjoiUFMyMDI2MTAxMDAyMDAwMiIsImsiOiJQQVNTIiwiZSI6MTc5Nzc2ODAwMH0.fvTaJI7zNT1ULfDyRfz__kYJ5-k35TGnaGN6CXRte9s' AS `qr_token`
  UNION ALL SELECT 'PS20261008020003' AS `pass_no`, 1 AS `qr_version`, '2026-12-20 20:00:00' AS `valid_end`, 'eyJ2IjoxLCJ0IjoiUFMyMDI2MTAwODAyMDAwMyIsImsiOiJQQVNTIiwiZSI6MTc5Nzc2ODAwMH0.AczNzxJK5L1ezdVwWqk2bMX_xTLD-XcxmYFCWb_v9-Q' AS `qr_token`
  UNION ALL SELECT 'PS20261008020004' AS `pass_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `valid_end`, 'eyJ2IjoxLCJ0IjoiUFMyMDI2MTAwODAyMDAwNCIsImsiOiJQQVNTIiwiZSI6MTgxNDM3MTE5OX0.IJK0RoEOvyhuUmiHNS7Fxy6eXfRvy8EJGDzGzEhR5d8' AS `qr_token`
  UNION ALL SELECT 'PS20261008020005' AS `pass_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `valid_end`, 'eyJ2IjoxLCJ0IjoiUFMyMDI2MTAwODAyMDAwNSIsImsiOiJQQVNTIiwiZSI6MTgxNDM3MTE5OX0.I32knMZFsaBNmMMQohsPiFIc4coodmDt-JvfNQKZy3I' AS `qr_token`
  UNION ALL SELECT 'PS20261007020006' AS `pass_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `valid_end`, 'eyJ2IjoxLCJ0IjoiUFMyMDI2MTAwNzAyMDAwNiIsImsiOiJQQVNTIiwiZSI6MTgxNDM3MTE5OX0.jnw7dnzXSYdyBGXZSlhSvXcFoexv-KYKYDU90-b1Cmw' AS `qr_token`
  UNION ALL SELECT 'PS20261006020007' AS `pass_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `valid_end`, 'eyJ2IjoxLCJ0IjoiUFMyMDI2MTAwNjAyMDAwNyIsImsiOiJQQVNTIiwiZSI6MTgxNDM3MTE5OX0.1OumJOpYOx3i0uMcQEvYfrbSlIZCJLEd-TqzLcz5U6Q' AS `qr_token`
  UNION ALL SELECT 'PS20261005020008' AS `pass_no`, 1 AS `qr_version`, '2027-06-30 23:59:59' AS `valid_end`, 'eyJ2IjoxLCJ0IjoiUFMyMDI2MTAwNTAyMDAwOCIsImsiOiJQQVNTIiwiZSI6MTgxNDM3MTE5OX0.Sqxp0rAJUmbgThv9Ib3HOxCiRC--Qv034ZoQslBJDd8' AS `qr_token`
  UNION ALL SELECT 'PS20260915020009' AS `pass_no`, 1 AS `qr_version`, '2026-09-06 18:00:00' AS `valid_end`, 'eyJ2IjoxLCJ0IjoiUFMyMDI2MDkxNTAyMDAwOSIsImsiOiJQQVNTIiwiZSI6MTc4ODY4ODgwMH0.0bqwtEPVSLlMR0CbXt891pNmJ6If0Vyfri_IDakxQMo' AS `qr_token`
  UNION ALL SELECT 'PS20260915020010' AS `pass_no`, 1 AS `qr_version`, '2026-09-06 18:00:00' AS `valid_end`, 'eyJ2IjoxLCJ0IjoiUFMyMDI2MDkxNTAyMDAxMCIsImsiOiJQQVNTIiwiZSI6MTc4ODY4ODgwMH0.YabcaTc78RrAeoYkyiGGsWBupM84eClqj5vaxeFE--w' AS `qr_token`
) s ON s.`pass_no` = p.`pass_no`
SET p.`qr_token` = s.`qr_token`, p.`qr_version` = s.`qr_version`, p.`valid_end` = s.`valid_end`;


-- =====================================================================
-- 十、购物车（cart / cart_item）
-- ---------------------------------------------------------------------
-- 设计口径「一用户一活动一个购物车」（uk_cart_user_event）：
--   CA1 有效 + 未勾选 + 已勾选三种行都出现，用于演示结算页的勾选联动
--   CA2 含一条 INVALID 行（票种售罄 → C 端置灰并显示 invalid_reason）
--   CA3 满 3 件（接近 limit_per_order=6 上限的一半）
-- =====================================================================
INSERT IGNORE INTO `cart` (
  `id`, `user_id`, `event_id`, `item_count`, `total_quantity`, `selected_quantity`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9012000000000000001, 9010000000000000007, 9001000000000000001, 2, 3, 2, DATE_SUB(NOW(), INTERVAL 2 HOUR), NOW(), 9010000000000000007, 9010000000000000007, 0, 0),
(9012000000000000002, 9010000000000000010, 9001000000000000002, 2, 2, 0, DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000010, 9010000000000000010, 0, 0),
(9012000000000000003, 9010000000000000017, 9001000000000000011, 2, 3, 2, DATE_SUB(NOW(), INTERVAL 30 MINUTE), NOW(), 9010000000000000017, 9010000000000000017, 0, 0);

INSERT IGNORE INTO `cart_item` (
  `id`, `cart_id`, `user_id`, `event_id`, `session_id`, `ticket_type_id`,
  `quantity`, `selected`, `price_snapshot`, `status`, `invalid_reason`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9013000000000000001, 9012000000000000001, 9010000000000000007, 9001000000000000001, 9002000000000000001, 9003000000000000001, 2, 1, 12800, 'VALID', NULL, DATE_SUB(NOW(), INTERVAL 2 HOUR), NOW(), 9010000000000000007, 9010000000000000007, 0, 0),
(9013000000000000002, 9012000000000000001, 9010000000000000007, 9001000000000000001, 9002000000000000002, 9003000000000000002, 1, 1, 12800, 'VALID', NULL, DATE_SUB(NOW(), INTERVAL 2 HOUR), NOW(), 9010000000000000007, 9010000000000000007, 0, 0),
(9013000000000000003, 9012000000000000002, 9010000000000000010, 9001000000000000002, 9002000000000000004, 9003000000000000005, 1, 0, 6800, 'INVALID', '该票种已售罄，无法购买', DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000010, 9010000000000000010, 0, 0),
(9013000000000000004, 9012000000000000002, 9010000000000000010, 9001000000000000002, 9002000000000000003, 9003000000000000004, 1, 0, 8800, 'VALID', NULL, DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000010, 9010000000000000010, 0, 0),
(9013000000000000005, 9012000000000000003, 9010000000000000017, 9001000000000000011, 9002000000000000011, 9003000000000000011, 2, 1, 12800, 'VALID', NULL, DATE_SUB(NOW(), INTERVAL 30 MINUTE), NOW(), 9010000000000000017, 9010000000000000017, 0, 0),
(9013000000000000006, 9012000000000000003, 9010000000000000017, 9001000000000000011, 9002000000000000012, 9003000000000000012, 1, 1, 12800, 'VALID', NULL, DATE_SUB(NOW(), INTERVAL 30 MINUTE), NOW(), 9010000000000000017, 9010000000000000017, 0, 0);


-- =====================================================================
-- 十一、报名（signup_item / signup_record / signup_material / signup_checkin）
-- ---------------------------------------------------------------------
-- 5 种项目状态全覆盖：DRAFT / NOT_STARTED / SIGNING / CLOSED / FINISHED
-- 4 种审核结果全覆盖：PENDING / APPROVED / RETURNED（可重提）/ REJECTED
-- signup_item.approved_count 与本文件实际写入的 APPROVED 记录数严格一致
--   SI1 = 6、SI2 = 5、SI3 = 0、SI4 = 3、SI5 = 2、SI6 = 3
-- =====================================================================
INSERT IGNORE INTO `signup_item` (
  `id`, `event_id`, `name`, `cover_url`, `description`,
  `form_schema`, `require_realname`, `require_material`, `material_desc`,
  `quota`, `approved_count`, `signup_start_time`, `signup_end_time`, `checkin_enabled`,
  `status`, `sort`, `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9023000000000000001, 9001000000000000011, '现场志愿者招募', '/api/public/file/cover/202610/demo-summer.png',
 '协助检票、指引、清洁，每日服务满 4 小时可兑换周边礼包。',
 '[{"field":"phone","label":"联系电话","type":"input","required":true},{"field":"availableDate","label":"可服务日期","type":"select","required":true,"options":["第一天","第二天"]},{"field":"skills","label":"特长","type":"textarea","required":false},{"field":"agree","label":"志愿服务承诺","type":"checkbox","required":true}]',
 1, 1, '需上传：① 身份证正反面；② 清晰个人照；③ 在职/在读证明（学生证、工作证均可）。',
 80, 6, DATE_SUB(NOW(), INTERVAL 10 DAY), DATE_ADD(CURDATE(), INTERVAL 55 DAY), 1,
 'SIGNING', 1, DATE_SUB(NOW(), INTERVAL 15 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9023000000000000002, 9001000000000000011, 'COSER 自由行招募', '/api/public/file/cover/202610/demo-winter.png',
 '持证 COSER 免门票入场，需提供作品说明与巡游经历。',
 '[{"field":"coserName","label":"Cosplay 角色名","type":"input","required":true},{"field":"socialAccount","label":"社交账号","type":"input","required":true},{"field":"works","label":"作品说明","type":"textarea","required":true},{"field":"experience","label":"参展经历","type":"textarea","required":false}]',
 1, 0, '无需上传材料，但需在审核通过后携带本人证件原件。',
 200, 5, DATE_SUB(NOW(), INTERVAL 8 DAY), DATE_ADD(CURDATE(), INTERVAL 58 DAY), 1,
 'SIGNING', 2, DATE_SUB(NOW(), INTERVAL 12 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9023000000000000003, 9001000000000000011, '同人展位志愿者（补录）', '/api/public/file/cover/202610/demo-summer.png',
 '面向社团同人的展位值守岗位，开演前一周开放报名。',
 '[{"field":"clubName","label":"社团名称","type":"input","required":true},{"field":"post","label":"值守岗位","type":"select","required":true,"options":["前台接待","秩序维护"]}]',
 1, 0, '无需上传材料。', 30, 0, DATE_ADD(CURDATE(), INTERVAL 40 DAY), DATE_ADD(CURDATE(), INTERVAL 65 DAY), 0,
 'NOT_STARTED', 3, DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9023000000000000004, 9001000000000000011, '媒体接待（已截止）', '/api/public/file/cover/202610/demo-winter.png',
 '媒体签到台接待岗位，本轮报名已截止。',
 '[{"field":"mediaName","label":"媒体名称","type":"input","required":true},{"field":"reporter","label":"到场记者","type":"input","required":true},{"field":"cert","label":"记者证编号","type":"input","required":true}]',
 0, 1, '需上传记者证扫描件。', 40, 3, DATE_SUB(NOW(), INTERVAL 20 DAY), DATE_SUB(NOW(), INTERVAL 2 DAY), 0,
 'CLOSED', 4, DATE_SUB(NOW(), INTERVAL 25 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9023000000000000005, 9001000000000000012, '摊主 / 社团展位报名', '/api/public/file/cover/202610/demo-summer.png',
 '面向手作摊主与社团集市的展位申请，通过后免门票入场并发放摊位证。',
 '[{"field":"clubName","label":"社团/摊位名称","type":"input","required":true},{"field":"category","label":"主营类目","type":"select","required":true,"options":["手作","同人周边","食品","其他"]},{"field":"boothSize","label":"摊位规格","type":"select","required":true,"options":["1m×1m","2m×1m","3m×3m"]},{"field":"license","label":"经营/社团资质编号","type":"input","required":true}]',
 1, 1, '需上传：① 营业执照或社团备案证明；② 展品清单 PDF。',
 120, 2, DATE_SUB(NOW(), INTERVAL 12 DAY), DATE_ADD(CURDATE(), INTERVAL 10 DAY), 0,
 'SIGNING', 1, DATE_SUB(NOW(), INTERVAL 18 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9023000000000000006, 9001000000000000016, '往届志愿者（存档）', '/api/public/file/cover/202610/demo-summer.png',
 '往届志愿者名单归档，仅作审核与签到流水演示。',
 '[{"field":"phone","label":"联系电话","type":"input","required":true},{"field":"post","label":"服务岗位","type":"input","required":true}]',
 1, 1, '需上传个人照片与证件扫描件。', 60, 3, DATE_SUB(NOW(), INTERVAL 80 DAY), DATE_SUB(NOW(), INTERVAL 36 DAY), 1,
 'FINISHED', 9, DATE_SUB(NOW(), INTERVAL 90 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9023000000000000007, 9001000000000000011, '英文志愿者岗（草稿）', NULL,
 'DRAFT 态演示：配置未完成，C 端不展示。',
 '[{"field":"phone","label":"联系电话","type":"input","required":true}]',
 1, 0, NULL, 20, 0, DATE_ADD(CURDATE(), INTERVAL 70 DAY), DATE_ADD(CURDATE(), INTERVAL 75 DAY), 0,
 'DRAFT', 9, DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0);


INSERT IGNORE INTO `signup_record` (
  `id`, `signup_no`, `signup_item_id`, `event_id`, `user_id`, `realname_id`, `realname_mask`,
  `form_data`, `status`, `auditor_id`, `auditor_name`, `audit_time`, `audit_opinion`, `return_count`,
  `checked_in`, `checkin_time`, `checkin_admin_id`, `checkin_type`, `notify_status`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
-- SI1 现场志愿者招募（E3）
(9024000000000000001, 'SG20261005001001', 9023000000000000001, 9001000000000000011, 9010000000000000001, 9011000000000000001, '林*晴',
 '{"phone":"13800001001","availableDate":"第一天","skills":"美工","agree":true}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 8 DAY), '材料齐全，通过', 0,
 1, '2026-12-19 08:30:12', NULL, 'SELF', 'SENT', DATE_SUB(NOW(), INTERVAL 9 DAY), NOW(), 9010000000000000001, 9029000000000000002, 0, 0),
(9024000000000000002, 'SG20261005001002', 9023000000000000001, 9001000000000000011, 9010000000000000002, 9011000000000000005, '许*和',
 '{"phone":"13800001002","availableDate":"第一天","skills":"现场调度","agree":true}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 8 DAY), '通过', 0,
 1, '2026-12-19 08:33:47', 9029000000000000004, 'ADMIN', 'SENT', DATE_SUB(NOW(), INTERVAL 9 DAY), NOW(), 9010000000000000002, 9029000000000000004, 0, 0),
(9024000000000000003, 'SG20261006001003', 9023000000000000001, 9001000000000000011, 9010000000000000003, 9011000000000000007, '江*野',
 '{"phone":"13800001003","availableDate":"第二天","skills":"翻译","agree":true}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 7 DAY), '通过', 0,
 1, '2026-12-20 08:41:05', NULL, 'SELF', 'SENT', DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000003, 9029000000000000002, 0, 0),
(9024000000000000004, 'SG20261006001004', 9023000000000000001, 9001000000000000011, 9010000000000000004, 9011000000000000010, '傅*年',
 '{"phone":"13800001004","availableDate":"第一天","skills":"搬运","agree":true}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 7 DAY), '通过', 0,
 1, '2026-12-19 08:55:30', NULL, 'SELF', 'SENT', DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000004, 9029000000000000002, 0, 0),
(9024000000000000005, 'SG20261007001005', 9023000000000000001, 9001000000000000011, 9010000000000000005, 9011000000000000013, '邵*川',
 '{"phone":"13800001005","availableDate":"第二天","skills":"拍照","agree":true}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 6 DAY), '通过', 0,
 1, '2026-12-20 08:47:19', NULL, 'SELF', 'SENT', DATE_SUB(NOW(), INTERVAL 7 DAY), NOW(), 9010000000000000005, 9029000000000000002, 0, 0),
(9024000000000000006, 'SG20261007001006', 9023000000000000001, 9001000000000000011, 9010000000000000007, 9011000000000000019, '孟*光',
 '{"phone":"13800001007","availableDate":"第一天","skills":"搭建","agree":true}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 6 DAY), '通过', 0,
 1, '2026-12-19 09:02:44', 9029000000000000004, 'ADMIN', 'SENT', DATE_SUB(NOW(), INTERVAL 7 DAY), NOW(), 9010000000000000007, 9029000000000000004, 0, 0),
(9024000000000000007, 'SG20261009001007', 9023000000000000001, 9001000000000000011, 9010000000000000009, 9011000000000000025, '席*欢',
 '{"phone":"13800001009","availableDate":"第二天","skills":"","agree":true}', 'PENDING', NULL, NULL, NULL, NULL, 0,
 0, NULL, NULL, NULL, 'NOT_SENT', DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9010000000000000009, 9010000000000000009, 0, 0),
(9024000000000000008, 'SG20261010001008', 9023000000000000001, 9001000000000000011, 9010000000000000010, 9011000000000000026, '阮*禾',
 '{"phone":"13800001010","availableDate":"第一天","skills":"","agree":true}', 'PENDING', NULL, NULL, NULL, NULL, 0,
 0, NULL, NULL, NULL, 'NOT_SENT', DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000010, 9010000000000000010, 0, 0),
(9024000000000000009, 'SG20261008001009', 9023000000000000001, 9001000000000000011, 9010000000000000011, 9011000000000000027, '殷*',
 '{"phone":"13800001011","availableDate":"第一天","skills":"收银","agree":true}', 'RETURNED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 3 DAY),
 '身份证照片反光看不清，请重新上传清晰件后再次提交', 1, 0, NULL, NULL, NULL, 'NOT_SENT',
 DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000011, 9029000000000000002, 0, 0),
(9024000000000000010, 'SG20261004001010', 9023000000000000001, 9001000000000000011, 9010000000000000012, 9011000000000000028, '陆*回',
 '{"phone":"13800001012","availableDate":"第二天","skills":"","agree":true}', 'REJECTED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 7 DAY),
 '本次志愿者岗位已满，且该证件在其他场次已报名同类岗位，不予通过（ADM-H03）', 0,
 0, NULL, NULL, NULL, 'NOT_SENT', DATE_SUB(NOW(), INTERVAL 9 DAY), NOW(), 9010000000000000012, 9029000000000000002, 0, 0),
-- SI2 COSER 自由行招募（E3）
(9024000000000000011, 'SG20261006001011', 9023000000000000002, 9001000000000000011, 9010000000000000001, 9011000000000000001, '林*晴',
 '{"coserName":"林晚晴","socialAccount":"@晚晴不晚","works":"《幻境》系列插画角色","experience":"2025 冬漫展巡游"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 7 DAY), '通过', 0,
 1, '2026-12-19 08:35:02', NULL, 'SELF', 'SENT', DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000001, 9029000000000000002, 0, 0),
(9024000000000000012, 'SG20261006001012', 9023000000000000002, 9001000000000000011, 9010000000000000003, 9011000000000000007, '江*野',
 '{"coserName":"江照野","socialAccount":"@照野","works":"古风剑客","experience":"2024 起参与漫展"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 6 DAY), '通过', 0,
 1, '2026-12-19 08:44:19', NULL, 'SELF', 'SENT', DATE_SUB(NOW(), INTERVAL 7 DAY), NOW(), 9010000000000000003, 9029000000000000002, 0, 0),
(9024000000000000013, 'SG20261007001013', 9023000000000000002, 9001000000000000011, 9010000000000000004, 9011000000000000010, '傅*年',
 '{"coserName":"傅斯年","socialAccount":"@斯年","works":"蒸汽朋克乐队","experience":""}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 5 DAY), '通过', 0,
 0, NULL, NULL, NULL, 'SENT', DATE_SUB(NOW(), INTERVAL 7 DAY), NOW(), 9010000000000000004, 9029000000000000002, 0, 0),
(9024000000000000014, 'SG20261008001014', 9023000000000000002, 9001000000000000011, 9010000000000000007, 9011000000000000019, '孟*光',
 '{"coserName":"孟拾光","socialAccount":"@拾光","works":"机甲战士","experience":"三年 cos 制作"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 5 DAY), '通过', 0,
 1, '2026-12-19 09:05:31', 9029000000000000006, 'ADMIN', 'SENT', DATE_SUB(NOW(), INTERVAL 7 DAY), NOW(), 9010000000000000007, 9029000000000000006, 0, 0),
(9024000000000000015, 'SG20261009001015', 9023000000000000002, 9001000000000000011, 9010000000000000008, 9011000000000000022, '施*堂',
 '{"coserName":"施明堂","socialAccount":"@明堂","works":"精灵王子","experience":"2023 年漫展获奖"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 4 DAY), '通过', 0,
 1, '2026-12-20 08:51:08', NULL, 'SELF', 'SENT', DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000008, 9029000000000000002, 0, 0),
(9024000000000000016, 'SG20261010001016', 9023000000000000002, 9001000000000000011, 9010000000000000012, 9011000000000000028, '陆*回',
 '{"coserName":"陆星回","socialAccount":"@星回","works":"星际驾驶员","experience":""}', 'PENDING', NULL, NULL, NULL, NULL, 0,
 0, NULL, NULL, NULL, 'NOT_SENT', DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000012, 9010000000000000012, 0, 0),
(9024000000000000017, 'SG20261009001017', 9023000000000000002, 9001000000000000011, 9010000000000000015, 9011000000000000031, '桑*',
 '{"coserName":"","socialAccount":"","works":"","experience":""}', 'REJECTED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 4 DAY),
 '表单未填写任何内容，不予通过', 0, 0, NULL, NULL, NULL, 'NOT_SENT',
 DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000015, 9029000000000000002, 0, 0),
(9024000000000000018, 'SG20261009001018', 9023000000000000002, 9001000000000000011, 9010000000000000016, 9011000000000000032, '贺*亭',
 '{"coserName":"贺兰亭","socialAccount":"@兰亭","works":"汉服","experience":""}', 'RETURNED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 4 DAY),
 '未填写参展经历且无作品链接，请补充后重新提交', 1, 0, NULL, NULL, NULL, 'NOT_SENT',
 DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000016, 9029000000000000002, 0, 0),
-- SI4 媒体接待（E3，已截止）
(9024000000000000019, 'SG20260921001019', 9023000000000000004, 9001000000000000011, 9010000000000000002, NULL, NULL,
 '{"mediaName":"漫研快讯","reporter":"许和","cert":"CY-2026-0088"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 18 DAY), '通过', 0,
 0, NULL, NULL, NULL, 'SENT', DATE_SUB(NOW(), INTERVAL 19 DAY), NOW(), 9010000000000000002, 9029000000000000002, 0, 0),
(9024000000000000020, 'SG20260922001020', 9023000000000000004, 9001000000000000011, 9010000000000000005, NULL, NULL,
 '{"mediaName":"风物摄影工作室","reporter":"邵延川","cert":"FW-2026-0031"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 17 DAY), '通过', 0,
 0, NULL, NULL, NULL, 'SENT', DATE_SUB(NOW(), INTERVAL 18 DAY), NOW(), 9010000000000000005, 9029000000000000002, 0, 0),
(9024000000000000021, 'SG20260923001021', 9023000000000000004, 9001000000000000011, 9010000000000000009, NULL, NULL,
 '{"mediaName":"星漫传媒","reporter":"席清欢","cert":"XM-2026-0107"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 16 DAY), '通过', 0,
 0, NULL, NULL, NULL, 'SENT', DATE_SUB(NOW(), INTERVAL 17 DAY), NOW(), 9010000000000000009, 9029000000000000002, 0, 0),
(9024000000000000022, 'SG20260925001022', 9023000000000000004, 9001000000000000011, 9010000000000000010, NULL, NULL,
 '{"mediaName":"城市影像","reporter":"阮青禾","cert":"CS-2026-0002"}', 'PENDING', NULL, NULL, NULL, NULL, 0,
 0, NULL, NULL, NULL, 'NOT_SENT', DATE_SUB(NOW(), INTERVAL 15 DAY), NOW(), 9010000000000000010, 9010000000000000010, 0, 0),
-- SI5 摊主 / 社团展位报名（E4）
(9024000000000000023, 'SG20260929001023', 9023000000000000005, 9001000000000000012, 9010000000000000001, 9011000000000000001, '林*晴',
 '{"clubName":"幻境手作社","category":"手作","boothSize":"2m×1m","license":"SH-2026-1120"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 6 DAY), '资质齐全，通过', 0,
 0, NULL, NULL, NULL, 'SENT', DATE_SUB(NOW(), INTERVAL 10 DAY), NOW(), 9010000000000000001, 9029000000000000002, 0, 0),
(9024000000000000024, 'SG20261007001024', 9023000000000000005, 9001000000000000012, 9010000000000000002, 9011000000000000004, '苏*航',
 '{"clubName":"清和摄影联盟","category":"其他","boothSize":"3m×3m","license":""}', 'PENDING', NULL, NULL, NULL, NULL, 0,
 0, NULL, NULL, NULL, 'NOT_SENT', DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9010000000000000002, 9010000000000000002, 0, 0),
(9024000000000000025, 'SG20261007001025', 9023000000000000005, 9001000000000000012, 9010000000000000003, 9011000000000000007, '江*野',
 '{"clubName":"照野同人志工坊","category":"同人周边","boothSize":"2m×1m","license":"SH-2026-1245"}', 'PENDING', NULL, NULL, NULL, NULL, 0,
 0, NULL, NULL, NULL, 'NOT_SENT', DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9024000000000000026, 'SG20261006001026', 9023000000000000005, 9001000000000000012, 9010000000000000004, 9011000000000000010, '傅*年',
 '{"clubName":"斯年文创","category":"手作","boothSize":"2m×1m","license":"SH-2026-0999"}', 'RETURNED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 4 DAY),
 '展品清单 PDF 中缺少材质说明，请补充后重新提交', 1, 0, NULL, NULL, NULL, 'NOT_SENT',
 DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000004, 9029000000000000002, 0, 0),
(9024000000000000027, 'SG20260930001027', 9023000000000000005, 9001000000000000012, 9010000000000000005, 9011000000000000013, '邵*川',
 '{"clubName":"元夕茶点","category":"食品","boothSize":"1m×1m","license":""}', 'REJECTED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 5 DAY),
 '食品类摊位需提供食品经营许可证编号，当前为空，不予通过', 0, 0, NULL, NULL, NULL, 'NOT_SENT',
 DATE_SUB(NOW(), INTERVAL 7 DAY), NOW(), 9010000000000000005, 9029000000000000002, 0, 0),
(9024000000000000028, 'SG20260929001028', 9023000000000000005, 9001000000000000012, 9010000000000000008, 9011000000000000023, '简*竹',
 '{"clubName":"未眠杂货铺","category":"同人周边","boothSize":"1m×1m","license":"SH-2026-1310"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 5 DAY), '通过', 0,
 0, NULL, NULL, NULL, 'SENT', DATE_SUB(NOW(), INTERVAL 11 DAY), NOW(), 9010000000000000008, 9029000000000000002, 0, 0),
-- SI6 往届志愿者（E8，FINISHED，手工补签）
(9024000000000000029, 'SG20260701001029', 9023000000000000006, 9001000000000000016, 9010000000000000001, 9011000000000000001, '林*晴',
 '{"phone":"13800001001","post":"检票引导"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 50 DAY), '通过', 0,
 1, '2026-09-05 08:12:00', 9029000000000000004, 'ADMIN', 'SENT', DATE_SUB(NOW(), INTERVAL 55 DAY), NOW(), 9010000000000000001, 9029000000000000004, 0, 0),
(9024000000000000030, 'SG20260701001030', 9023000000000000006, 9001000000000000016, 9010000000000000002, 9011000000000000004, '苏*航',
 '{"phone":"13800001002","post":"证件核验"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 50 DAY), '通过', 0,
 1, '2026-09-05 08:14:30', 9029000000000000004, 'ADMIN', 'SENT', DATE_SUB(NOW(), INTERVAL 55 DAY), NOW(), 9010000000000000002, 9029000000000000004, 0, 0),
(9024000000000000031, 'SG20260701001031', 9023000000000000006, 9001000000000000016, 9010000000000000003, 9011000000000000007, '江*野',
 '{"phone":"13800001003","post":"秩序维护"}', 'APPROVED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 50 DAY), '通过', 0,
 1, '2026-09-06 08:20:15', 9029000000000000006, 'ADMIN', 'SENT', DATE_SUB(NOW(), INTERVAL 55 DAY), NOW(), 9010000000000000003, 9029000000000000006, 0, 0);


INSERT IGNORE INTO `signup_material` (
  `id`, `signup_record_id`, `user_id`, `material_type`, `material_name`,
  `file_url`, `file_name`, `file_size`, `file_type`, `sort`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9025000000000000001, 9024000000000000001, 9010000000000000001, 'ID_CARD', '身份证正面', '/api/public/file/signup/demo-id-front-01.png', 'id-front.png', 182340, 'IMAGE', 1, DATE_SUB(NOW(), INTERVAL 9 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9025000000000000002, 9024000000000000001, 9010000000000000001, 'PHOTO', '个人形象照', '/api/public/file/signup/demo-photo-01.png', 'photo.png', 96410, 'IMAGE', 2, DATE_SUB(NOW(), INTERVAL 9 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9025000000000000003, 9024000000000000002, 9010000000000000002, 'PHOTO', '个人形象照', '/api/public/file/signup/demo-photo-02.png', 'photo.png', 102338, 'IMAGE', 1, DATE_SUB(NOW(), INTERVAL 9 DAY), NOW(), 9010000000000000002, 9010000000000000002, 0, 0),
(9025000000000000004, 9024000000000000002, 9010000000000000002, 'WORK_PROOF', '在职证明', '/api/public/file/signup/demo-work-02.pdf', 'work-proof.pdf', 240118, 'PDF', 2, DATE_SUB(NOW(), INTERVAL 9 DAY), NOW(), 9010000000000000002, 9010000000000000002, 0, 0),
(9025000000000000005, 9024000000000000003, 9010000000000000003, 'PHOTO', '个人形象照', '/api/public/file/signup/demo-photo-03.png', 'photo.png', 88450, 'IMAGE', 1, DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9025000000000000006, 9024000000000000004, 9010000000000000004, 'PORTFOLIO', '社团活动证明', '/api/public/file/signup/demo-portfolio-03.pdf', 'club-proof.pdf', 512004, 'PDF', 1, DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9010000000000000004, 9010000000000000004, 0, 0),
(9025000000000000007, 9024000000000000005, 9010000000000000005, 'PHOTO', '个人形象照', '/api/public/file/signup/demo-photo-05.png', 'photo.png', 75902, 'IMAGE', 1, DATE_SUB(NOW(), INTERVAL 7 DAY), NOW(), 9010000000000000005, 9010000000000000005, 0, 0),
(9025000000000000008, 9024000000000000006, 9010000000000000007, 'WORK_PROOF', '拾光道具工坊在职证明', '/api/public/file/signup/demo-work-06.pdf', 'work-proof.pdf', 198450, 'PDF', 1, DATE_SUB(NOW(), INTERVAL 7 DAY), NOW(), 9010000000000000007, 9010000000000000007, 0, 0),
(9025000000000000009, 9024000000000000009, 9010000000000000011, 'ID_CARD', '身份证正面（反光，需重传）', '/api/public/file/signup/demo-id-front-09.png', 'id-front.png', 171233, 'IMAGE', 1, DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000011, 9010000000000000011, 0, 0),
(9025000000000000010, 9024000000000000023, 9010000000000000001, 'PORTFOLIO', '幻境手作社展品清单', '/api/public/file/signup/demo-booth-list-23.pdf', 'exhibit-list.pdf', 302877, 'PDF', 1, DATE_SUB(NOW(), INTERVAL 10 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9025000000000000011, 9024000000000000023, 9010000000000000001, 'WORK_PROOF', '幻境手作社营业执照', '/api/public/file/signup/demo-license-23.pdf', 'business-license.pdf', 421003, 'PDF', 2, DATE_SUB(NOW(), INTERVAL 10 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9025000000000000012, 9024000000000000028, 9010000000000000008, 'PORTFOLIO', '未眠杂货铺展品清单', '/api/public/file/signup/demo-booth-list-28.pdf', 'exhibit-list.pdf', 288140, 'PDF', 1, DATE_SUB(NOW(), INTERVAL 11 DAY), NOW(), 9010000000000000008, 9010000000000000008, 0, 0),
(9025000000000000013, 9024000000000000029, 9010000000000000001, 'PHOTO', '往届志愿者照片', '/api/public/file/signup/demo-photo-29.png', 'photo.png', 81320, 'IMAGE', 1, DATE_SUB(NOW(), INTERVAL 55 DAY), NOW(), 9010000000000000001, 9010000000000000001, 0, 0),
(9025000000000000014, 9024000000000000030, 9010000000000000002, 'WORK_PROOF', '往届志愿者在职证明', '/api/public/file/signup/demo-work-30.pdf', 'work-proof.pdf', 211776, 'PDF', 1, DATE_SUB(NOW(), INTERVAL 55 DAY), NOW(), 9010000000000000002, 9010000000000000002, 0, 0),
(9025000000000000015, 9024000000000000031, 9010000000000000003, 'PHOTO', '往届志愿者照片', '/api/public/file/signup/demo-photo-31.png', 'photo.png', 90211, 'IMAGE', 1, DATE_SUB(NOW(), INTERVAL 55 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0);


INSERT IGNORE INTO `signup_checkin` (
  `id`, `signup_record_id`, `signup_item_id`, `event_id`, `session_id`, `user_id`,
  `checkin_type`, `checkin_code`, `checkin_time`, `checkin_admin_id`, `checkin_remark`, `status`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9026000000000000001, 9024000000000000001, 9023000000000000001, 9001000000000000011, 9002000000000000011, 9010000000000000001, 'SELF', 'SC20261219A1F7K3', '2026-12-19 08:30:12', NULL, NULL, 'CHECKED_IN', NULL, '2026-12-19 08:30:12', '2026-12-19 08:30:12', 9010000000000000001, 9010000000000000001, 0, 0),
(9026000000000000002, 9024000000000000002, 9023000000000000001, 9001000000000000011, 9002000000000000011, 9010000000000000002, 'ADMIN', NULL, '2026-12-19 08:33:47', 9029000000000000004, '现场未找到该志愿者，核验身份后代为补签', 'CHECKED_IN', '手工补签（ADM-H07）', '2026-12-19 08:33:47', '2026-12-19 08:33:47', 9029000000000000004, 9029000000000000004, 0, 0),
(9026000000000000003, 9024000000000000003, 9023000000000000001, 9001000000000000011, 9002000000000000012, 9010000000000000003, 'SELF', 'SC20261220B9Q2M8', '2026-12-20 08:41:05', NULL, NULL, 'CHECKED_IN', NULL, '2026-12-20 08:41:05', '2026-12-20 08:41:05', 9010000000000000003, 9010000000000000003, 0, 0),
(9026000000000000004, 9024000000000000004, 9023000000000000001, 9001000000000000011, 9002000000000000011, 9010000000000000004, 'REVOKE', 'SC20261219C3R5T1', '2026-12-19 09:05:12', 9029000000000000004, '志愿者临时离岗，撤销签到', 'CANCELLED', '撤销签到（ADM-H08）', '2026-12-19 09:05:12', '2026-12-19 09:05:12', 9029000000000000004, 9029000000000000004, 0, 0),
(9026000000000000005, 9024000000000000005, 9023000000000000001, 9001000000000000011, 9002000000000000012, 9010000000000000005, 'SELF', 'SC20261220D7W4P6', '2026-12-20 08:47:19', NULL, NULL, 'CHECKED_IN', NULL, '2026-12-20 08:47:19', '2026-12-20 08:47:19', 9010000000000000005, 9010000000000000005, 0, 0),
(9026000000000000006, 9024000000000000006, 9023000000000000001, 9001000000000000011, 9002000000000000011, 9010000000000000007, 'ADMIN', NULL, '2026-12-19 09:02:44', 9029000000000000004, '本人忘带签到码，核验证件后补签', 'CHECKED_IN', '手工补签（ADM-H07）', '2026-12-19 09:02:44', '2026-12-19 09:02:44', 9029000000000000004, 9029000000000000004, 0, 0),
(9026000000000000007, 9024000000000000011, 9023000000000000002, 9001000000000000011, 9002000000000000011, 9010000000000000001, 'SELF', 'SC20261219E2H8L4', '2026-12-19 08:35:02', NULL, NULL, 'CHECKED_IN', NULL, '2026-12-19 08:35:02', '2026-12-19 08:35:02', 9010000000000000001, 9010000000000000001, 0, 0),
(9026000000000000008, 9024000000000000012, 9023000000000000002, 9001000000000000011, 9002000000000000011, 9010000000000000003, 'SELF', 'SC20261219F5J1N7', '2026-12-19 08:44:19', NULL, NULL, 'CHECKED_IN', NULL, '2026-12-19 08:44:19', '2026-12-19 08:44:19', 9010000000000000003, 9010000000000000003, 0, 0),
(9026000000000000009, 9024000000000000014, 9023000000000000002, 9001000000000000011, 9002000000000000011, 9010000000000000007, 'ADMIN', NULL, '2026-12-19 09:05:31', 9029000000000000006, '巡游集合点集中签到', 'CHECKED_IN', '手工补签（ADM-H07）', '2026-12-19 09:05:31', '2026-12-19 09:05:31', 9029000000000000006, 9029000000000000006, 0, 0),
(9026000000000000010, 9024000000000000015, 9023000000000000002, 9001000000000000011, 9002000000000000012, 9010000000000000008, 'SELF', 'SC20261220G8K3S9', '2026-12-20 08:51:08', NULL, NULL, 'CHECKED_IN', NULL, '2026-12-20 08:51:08', '2026-12-20 08:51:08', 9010000000000000008, 9010000000000000008, 0, 0),
(9026000000000000011, 9024000000000000029, 9023000000000000006, 9001000000000000016, 9002000000000000015, 9010000000000000001, 'ADMIN', NULL, '2026-09-05 08:12:00', 9029000000000000004, '往届现场纸质名单补录', 'CHECKED_IN', '历史数据补录', '2026-09-05 08:12:00', '2026-09-05 08:12:00', 9029000000000000004, 9029000000000000004, 0, 0),
(9026000000000000012, 9024000000000000030, 9023000000000000006, 9001000000000000016, 9002000000000000015, 9010000000000000002, 'ADMIN', NULL, '2026-09-05 08:14:30', 9029000000000000004, '往届现场纸质名单补录', 'CHECKED_IN', '历史数据补录', '2026-09-05 08:14:30', '2026-09-05 08:14:30', 9029000000000000004, 9029000000000000004, 0, 0),
(9026000000000000013, 9024000000000000031, 9023000000000000006, 9001000000000000016, 9002000000000000016, 9010000000000000003, 'ADMIN', NULL, '2026-09-06 08:20:15', 9029000000000000006, '往届现场纸质名单补录', 'CHECKED_IN', '历史数据补录', '2026-09-06 08:20:15', '2026-09-06 08:20:15', 9029000000000000006, 9029000000000000006, 0, 0),
(9026000000000000014, 9024000000000000004, 9023000000000000001, 9001000000000000011, 9002000000000000011, 9010000000000000004, 'SELF', 'SC20261219C3R5T1', '2026-12-19 09:20:41', NULL, NULL, 'CHECKED_IN', '离岗返岗后重新签到（原 REVOKE 流水见 id=9026000000000000004）', '2026-12-19 09:20:41', '2026-12-19 09:20:41', 9010000000000000004, 9010000000000000004, 0, 0);


-- =====================================================================
-- 十二、互动社区（message / message_report / sensitive_word）
-- ---------------------------------------------------------------------
-- message.status 四态全覆盖：VISIBLE / PENDING / HIDDEN / DELETED
-- message.intercept_type 覆盖命中敏感词后的四种处理策略：
--   NONE 未命中 / REVIEW 转人工待审 / REJECT 拦截不展示 / REPLACE 替换后放行
-- 置顶唯一性 uk_message_top(is_top_flag)：每个活动最多一条置顶
--   ⇒ E3 置顶 1 条、E1 置顶 1 条、E4 置顶 1 条，共 3 条，其余 is_top=0。
-- =====================================================================
INSERT IGNORE INTO `message` (
  `id`, `event_id`, `user_id`, `content`, `images`,
  `hit_sensitive`, `sensitive_words`, `intercept_type`, `status`,
  `auditor_id`, `audit_time`, `audit_opinion`, `report_count`, `like_count`, `is_top`,
  `reply_content`, `reply_admin_id`, `reply_time`, `publish_ip`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9027000000000000001, 9001000000000000011, 9010000000000000001,
 '【置顶】春日樱见购票与入场全流程说明：早鸟票已售罄，普通票按场次入场，VIP 双日通用；志愿者报名将于下月截止。',
 NULL, 0, NULL, 'NONE', 'VISIBLE', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 5 DAY), '正常内容，放行', 0, 128, 1,
 '以上规则以购票页为准，如有疑问可在本留言区追问，运营会集中回复。', 9029000000000000001, DATE_SUB(NOW(), INTERVAL 5 DAY), '116.25.18.203',
 DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000001, 9029000000000000002, 0, 0),
(9027000000000000002, 9001000000000000011, 9010000000000000003,
 '第一天上午场的排队入口是在南门还是北门？去年是南门。',
 NULL, 0, NULL, 'NONE', 'VISIBLE', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 4 DAY), '正常', 1, 36, 0,
 NULL, NULL, NULL, '116.25.18.77', DATE_SUB(NOW(), INTERVAL 4 DAY), NOW(), 9010000000000000003, 9029000000000000002, 0, 0),
(9027000000000000003, 9001000000000000011, 9010000000000000005,
 '求问现场有没有存包区？带大件行李方便吗。',
 NULL, 0, NULL, 'NONE', 'VISIBLE', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 4 DAY), '正常', 0, 21, 0,
 '馆内 B1 有付费存包区，可容纳 28 寸行李箱；也可以寄存在 2 号门外的寄存柜。', 9029000000000000001, DATE_SUB(NOW(), INTERVAL 3 DAY), '116.25.18.91',
 DATE_SUB(NOW(), INTERVAL 4 DAY), NOW(), 9010000000000000005, 9029000000000000001, 0, 0),
(9027000000000000004, 9001000000000000011, 9010000000000000007,
 '有同行的吗？想找人拼车从虹桥过去。',
 NULL, 0, NULL, 'NONE', 'PENDING', NULL, NULL, NULL, 0, 0, 0, NULL, NULL, NULL, '116.25.18.44',
 DATE_SUB(NOW(), INTERVAL 30 MINUTE), NOW(), 9010000000000000007, 9010000000000000007, 0, 0),
(9027000000000000005, 9001000000000000011, 9010000000000000019,
 '票很便宜，加微信 abc123 私聊我，能给折扣，还能代抢。',
 NULL, 1, '微信', 'REJECT', 'HIDDEN', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 1 DAY),
 '命中拦截词且属于站外导流，隐藏处理（ADM-I02）', 0, 0, 0, NULL, NULL, NULL, '116.25.18.155',
 DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9010000000000000019, 9029000000000000002, 0, 0),
(9027000000000000006, 9001000000000000011, 9010000000000000011,
 '出高价回收门票，加微信 yy88888 详聊。',
 NULL, 1, '微信', 'REJECT', 'DELETED', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 3 DAY),
 '命中拦截词，涉及黄牛倒卖，按社区规范删除（ADM-I02 / D-3 禁止交易）', 0, 0, 0, NULL, NULL, NULL, '116.25.18.201',
 DATE_SUB(NOW(), INTERVAL 4 DAY), NOW(), 9010000000000000011, 9029000000000000002, 0, 0),
(9027000000000000007, 9001000000000000011, 9010000000000000008,
 '官方公众号发过嘉宾名单了，大家可以去**号看。',
 '["/api/public/file/signup/demo-msg-07.png"]', 1, '微信', 'REPLACE', 'VISIBLE', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 2 DAY),
 '敏感词已替换为 ** 后放行', 0, 8, 0, NULL, NULL, NULL, '116.25.18.60',
 DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9010000000000000008, 9029000000000000002, 0, 0),
(9027000000000000008, 9001000000000000001, 9010000000000000001,
 '【置顶】夏日漫展购票须知：一票一证、按场次入场、退票需在开演前 7 天申请。',
 NULL, 0, NULL, 'NONE', 'VISIBLE', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 10 DAY), '正常', 0, 256, 1,
 '祝大家玩得开心！', 9029000000000000001, DATE_SUB(NOW(), INTERVAL 10 DAY), '116.25.18.203',
 DATE_SUB(NOW(), INTERVAL 11 DAY), NOW(), 9010000000000000001, 9029000000000000002, 0, 0),
(9027000000000000009, 9001000000000000001, 9010000000000000012,
 '你们 organizers 是不是偷工减料了？第一天排队排了三个小时，垃圾活动。',
 NULL, 0, NULL, 'NONE', 'VISIBLE', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 6 DAY), '措辞不当但无违规词，放行', 1, 4, 0,
 '抱歉给您带来不便。首日排队时间较长是我们排布不足，已增加引导人力。', 9029000000000000001, DATE_SUB(NOW(), INTERVAL 5 DAY), '116.25.18.233',
 DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000012, 9029000000000000001, 0, 0),
(9027000000000000010, 9001000000000000001, 9010000000000000014,
 '第二轮早鸟票什么时候开？蹲一个。',
 NULL, 0, NULL, 'NONE', 'PENDING', NULL, NULL, NULL, 0, 0, 0, NULL, NULL, NULL, '116.25.18.122',
 DATE_SUB(NOW(), INTERVAL 2 HOUR), NOW(), 9010000000000000014, 9010000000000000014, 0, 0),
(9027000000000000011, 9001000000000000001, 9010000000000000016,
 '有人在展馆里发小卡片，印着奇怪联系方式，大家注意别扫码。',
 NULL, 0, NULL, 'NONE', 'HIDDEN', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 5 DAY),
 '内容含未经核实的指控，隐藏处理（ADM-I02）', 3, 0, 0, NULL, NULL, NULL, '116.25.18.88',
 DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9010000000000000016, 9029000000000000002, 0, 0),
(9027000000000000012, 9001000000000000012, 9010000000000000002,
 '【置顶】国风动漫嘉年华摊位报名今日 20:00 截止，请及时提交资质材料。',
 NULL, 0, NULL, 'NONE', 'VISIBLE', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 2 DAY), '正常', 0, 64, 1,
 NULL, NULL, NULL, '116.25.18.31', DATE_SUB(NOW(), INTERVAL 3 DAY), NOW(), 9010000000000000002, 9029000000000000002, 0, 0),
(9027000000000000013, 9001000000000000012, 9010000000000000004,
 '展位费多少？可以用社团名义报名吗？',
 NULL, 0, NULL, 'NONE', 'VISIBLE', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 2 DAY), '正常', 1, 12, 0,
 '可以。展位费与规格见报名页说明，社团需提供备案证明。', 9029000000000000001, DATE_SUB(NOW(), INTERVAL 1 DAY), '116.25.18.31',
 DATE_SUB(NOW(), INTERVAL 3 DAY), NOW(), 9010000000000000004, 9029000000000000001, 0, 0),
(9027000000000000014, 9001000000000000012, 9010000000000000016,
 '宣传片里那个国风舞蹈的编舞是谁啊？求教学视频。',
 NULL, 1, '加微信', 'REVIEW', 'PENDING', NULL, NULL, NULL, 0, 0, 0, NULL, NULL, NULL, '116.25.18.99',
 DATE_SUB(NOW(), INTERVAL 4 HOUR), NOW(), 9010000000000000016, 9010000000000000016, 0, 0),
(9027000000000000015, 9001000000000000016, 9010000000000000003,
 '往届回顾：第六届漫展现场人流照片已整理，欢迎大家补充。',
 '["/api/public/file/signup/demo-msg-15.png","/api/public/file/signup/demo-msg-16.png"]', 0, NULL, 'NONE', 'VISIBLE',
 9029000000000000002, DATE_SUB(NOW(), INTERVAL 34 DAY), '正常', 1, 97, 0, NULL, NULL, NULL, '116.25.18.77',
 DATE_SUB(NOW(), INTERVAL 35 DAY), NOW(), 9010000000000000003, 9029000000000000002, 0, 0),
(9027000000000000016, 9001000000000000001, 9010000000000000010,
 '提醒一下：VIP 双日票是可以两场都进的，但每天只能进一次哦。',
 NULL, 0, NULL, 'NONE', 'VISIBLE', 9029000000000000002, DATE_SUB(NOW(), INTERVAL 4 DAY), '正常', 0, 45, 0,
 NULL, NULL, NULL, '116.25.18.140', DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000010, 9029000000000000002, 0, 0);


INSERT IGNORE INTO `message_report` (
  `id`, `message_id`, `event_id`, `reporter_user_id`, `reason_type`, `reason`, `images`,
  `status`, `handler_id`, `handler_name`, `handle_time`, `handle_opinion`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9028000000000000001, 9027000000000000011, 9001000000000000001, 9010000000000000003, 'FRAUD', '这条留言像是在编造事实骗人', NULL, 'PENDING', NULL, NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 3 DAY), NOW(), 9010000000000000003, 9010000000000000003, 0, 0),
(9028000000000000002, 9027000000000000011, 9001000000000000001, 9010000000000000005, 'ABUSE', '言辞过于激烈', NULL, 'PENDING', NULL, NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9010000000000000005, 9010000000000000005, 0, 0),
(9028000000000000003, 9027000000000000009, 9001000000000000001, 9010000000000000007, 'ABUSE', '发布者态度很差', NULL, 'ACCEPTED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 5 DAY), '核实后保留留言并由官方回复安抚（ADM-I03）', DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000007, 9029000000000000002, 0, 0),
(9028000000000000004, 9027000000000000002, 9001000000000000011, 9010000000000000011, 'AD', '疑似广告', NULL, 'IGNORED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 3 DAY), '核实为普通提问，不构成广告，忽略该举报（ADM-I03）', DATE_SUB(NOW(), INTERVAL 3 DAY), NOW(), 9010000000000000011, 9029000000000000002, 0, 0),
(9028000000000000005, 9027000000000000013, 9001000000000000012, 9010000000000000009, 'TRADE', '在社区里谈展位费，涉嫌交易', NULL, 'PENDING', NULL, NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000009, 9010000000000000009, 0, 0),
(9028000000000000006, 9027000000000000015, 9001000000000000016, 9010000000000000011, 'PORN', '图片内容不当', '["/api/public/file/signup/demo-report-06.png"]', 'ACCEPTED', 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 33 DAY), '举报成立，隐藏留言并清退相关内容（ADM-I02）', DATE_SUB(NOW(), INTERVAL 34 DAY), NOW(), 9010000000000000011, 9029000000000000002, 0, 0);


-- 敏感词库：覆盖 4 种命中动作 WARN / REPLACE / INTERCEPT / REJECT
INSERT IGNORE INTO `sensitive_word` (
  `id`, `word`, `level`, `replacement`, `hit_count`, `status`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9038000000000000001, '微信', 'REPLACE', '**', 14, 'ENABLED', '引导站外联系的常见词，替换后放行', DATE_SUB(NOW(), INTERVAL 40 DAY), NOW(), 1, 1, 0, 0),
(9038000000000000002, '加微信', 'INTERCEPT', NULL, 9, 'ENABLED', '明确导流，转人工待审', DATE_SUB(NOW(), INTERVAL 40 DAY), NOW(), 1, 1, 0, 0),
(9038000000000000003, 'QQ', 'REPLACE', '**', 6, 'ENABLED', NULL, DATE_SUB(NOW(), INTERVAL 40 DAY), NOW(), 1, 1, 0, 0),
(9038000000000000004, '私聊', 'WARN', NULL, 3, 'ENABLED', '仅提示，不拦截', DATE_SUB(NOW(), INTERVAL 38 DAY), NOW(), 1, 1, 0, 0),
(9038000000000000005, '代抢', 'REJECT', NULL, 5, 'ENABLED', '黄牛倒卖，直接拒绝发布', DATE_SUB(NOW(), INTERVAL 38 DAY), NOW(), 1, 1, 0, 0),
(9038000000000000006, '高价收', 'REJECT', NULL, 4, 'ENABLED', '回收门票，倒卖', DATE_SUB(NOW(), INTERVAL 38 DAY), NOW(), 1, 1, 0, 0),
(9038000000000000007, '黄牛', 'INTERCEPT', NULL, 7, 'ENABLED', NULL, DATE_SUB(NOW(), INTERVAL 35 DAY), NOW(), 1, 1, 0, 0),
(9038000000000000008, '兼职刷单', 'REJECT', NULL, 0, 'ENABLED', NULL, DATE_SUB(NOW(), INTERVAL 35 DAY), NOW(), 1, 1, 0, 0),
(9038000000000000009, '赌博', 'REJECT', NULL, 0, 'ENABLED', NULL, DATE_SUB(NOW(), INTERVAL 35 DAY), NOW(), 1, 1, 0, 0),
(9038000000000000010, '色情', 'REJECT', NULL, 2, 'ENABLED', NULL, DATE_SUB(NOW(), INTERVAL 30 DAY), NOW(), 1, 1, 0, 0),
(9038000000000000011, '低俗', 'INTERCEPT', NULL, 1, 'ENABLED', NULL, DATE_SUB(NOW(), INTERVAL 30 DAY), NOW(), 1, 1, 0, 0),
(9038000000000000012, '垃圾活动', 'WARN', NULL, 1, 'ENABLED', '情绪化措辞，仅提示', DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 1, 1, 0, 0),
(9038000000000000013, '骗子', 'INTERCEPT', NULL, 0, 'ENABLED', '需人工判断是否诬告', DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 1, 1, 0, 0),
(9038000000000000014, '加群', 'REPLACE', '**', 3, 'ENABLED', NULL, DATE_SUB(NOW(), INTERVAL 20 DAY), NOW(), 1, 1, 0, 0),
(9038000000000000015, '刷单', 'INTERCEPT', NULL, 0, 'DISABLED', '误伤率高，已停用', DATE_SUB(NOW(), INTERVAL 20 DAY), NOW(), 1, 1, 0, 0),
(9038000000000000016, '代拍', 'INTERCEPT', NULL, 0, 'ENABLED', NULL, DATE_SUB(NOW(), INTERVAL 12 DAY), NOW(), 1, 1, 0, 0);


-- =====================================================================
-- 十三、管理端账号、日志、导出任务
-- ---------------------------------------------------------------------
-- 7 个管理员：超管 admin（id=1，V1 种子）+ 本文件新增 6 个
-- 全部使用 V1 基线里 admin 的同一 BCrypt 哈希 ⇒ **统一口令 Manzhan@2026**。
-- ⚠ 这是开发演示库专用口令；生产必须重置，且不得沿用。
--   need_change_pwd 全部置 1，强制首次登录改密。
-- admin_user_role 支持一人多角色：核销员02 同时是 OPERATOR + VERIFIER。
-- =====================================================================
INSERT IGNORE INTO `admin_user` (
  `id`, `username`, `password`, `nickname`, `real_name`, `phone`, `email`, `avatar_url`,
  `status`, `is_super`, `last_login_time`, `last_login_ip`, `pwd_update_time`, `need_change_pwd`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9029000000000000001, 'operator01', '$2a$10$i9ldNGnB1bBnbeoMeggc7eINj3LJZi54XC7f.2TXd1QH7oUx4lGG.', '运营01', '演示运营一', '13900000001', 'operator01@example-manzhan.cn', '/demo/avatar/admin-01.svg',
 'ENABLED', 0, DATE_SUB(NOW(), INTERVAL 2 HOUR), '10.20.30.11', DATE_SUB(NOW(), INTERVAL 60 DAY), 1, '演示账号：运营，可建活动/送审/报名审核',
 DATE_SUB(NOW(), INTERVAL 60 DAY), NOW(), 1, 1, 0, 0),
(9029000000000000002, 'auditor01', '$2a$10$i9ldNGnB1bBnbeoMeggc7eINj3LJZi54XC7f.2TXd1QH7oUx4lGG.', '审核员01', '演示审核一', '13900000002', 'auditor01@example-manzhan.cn', '/demo/avatar/admin-02.svg',
 'ENABLED', 0, DATE_SUB(NOW(), INTERVAL 5 HOUR), '10.20.30.12', DATE_SUB(NOW(), INTERVAL 60 DAY), 1, '演示账号：审核（报名 / 通行证 / 留言）',
 DATE_SUB(NOW(), INTERVAL 60 DAY), NOW(), 1, 1, 0, 0),
(9029000000000000003, 'finance01', '$2a$10$i9ldNGnB1bBnbeoMeggc7eINj3LJZi54XC7f.2TXd1QH7oUx4lGG.', '财务01', '演示财务一', '13900000003', 'finance01@example-manzhan.cn', '/demo/avatar/admin-03.svg',
 'ENABLED', 0, DATE_SUB(NOW(), INTERVAL 1 DAY), '10.20.30.13', DATE_SUB(NOW(), INTERVAL 60 DAY), 1, '演示账号：财务（退款复核 + 营销）',
 DATE_SUB(NOW(), INTERVAL 60 DAY), NOW(), 1, 1, 0, 0),
(9029000000000000004, 'verifier01', '$2a$10$i9ldNGnB1bBnbeoMeggc7eINj3LJZi54XC7f.2TXd1QH7oUx4lGG.', '核销员01', '演示核销一', '13900000004', 'verifier01@example-manzhan.cn', '/demo/avatar/admin-04.svg',
 'ENABLED', 0, DATE_SUB(NOW(), INTERVAL 3 HOUR), '10.20.30.14', DATE_SUB(NOW(), INTERVAL 60 DAY), 1, '演示账号：核销员，仅核销与巡场看板',
 DATE_SUB(NOW(), INTERVAL 60 DAY), NOW(), 1, 1, 0, 0),
(9029000000000000005, 'viewer01', '$2a$10$i9ldNGnB1bBnbeoMeggc7eINj3LJZi54XC7f.2TXd1QH7oUx4lGG.', '只读01', '演示只读一', '13900000005', 'viewer01@example-manzhan.cn', '/demo/avatar/admin-05.svg',
 'ENABLED', 0, DATE_SUB(NOW(), INTERVAL 2 DAY), '10.20.30.15', DATE_SUB(NOW(), INTERVAL 60 DAY), 1, '演示账号：只读，用于验证权限收放效果',
 DATE_SUB(NOW(), INTERVAL 60 DAY), NOW(), 1, 1, 0, 0),
(9029000000000000006, 'operator02', '$2a$10$i9ldNGnB1bBnbeoMeggc7eINj3LJZi54XC7f.2TXd1QH7oUx4lGG.', '核销员02', '演示运营兼核销二', '13900000006', 'operator02@example-manzhan.cn', '/demo/avatar/admin-06.svg',
 'ENABLED', 0, DATE_SUB(NOW(), INTERVAL 6 HOUR), '10.20.30.52', DATE_SUB(NOW(), INTERVAL 60 DAY), 1, '演示账号：一人双角色（运营 + 核销）',
 DATE_SUB(NOW(), INTERVAL 60 DAY), NOW(), 1, 1, 0, 0),
(9029000000000000007, 'disabled01', '$2a$10$i9ldNGnB1bBnbeoMeggc7eINj3LJZi54XC7f.2TXd1QH7oUx4lGG.', '停用01', '演示停用一', '13900000007', 'disabled01@example-manzhan.cn', NULL,
 'DISABLED', 0, DATE_SUB(NOW(), INTERVAL 20 DAY), '10.20.30.17', DATE_SUB(NOW(), INTERVAL 60 DAY), 1, '演示账号：已停用，登录应被拒绝',
 DATE_SUB(NOW(), INTERVAL 60 DAY), NOW(), 1, 9029000000000000001, 0, 0);

INSERT IGNORE INTO `admin_user_role` (`id`, `admin_user_id`, `role_id`, `created_at`, `created_by`) VALUES
(9042000000000000001, 9029000000000000001, 1002, DATE_SUB(NOW(), INTERVAL 60 DAY), 1),
(9042000000000000002, 9029000000000000002, 1003, DATE_SUB(NOW(), INTERVAL 60 DAY), 1),
(9042000000000000003, 9029000000000000003, 1004, DATE_SUB(NOW(), INTERVAL 60 DAY), 1),
(9042000000000000004, 9029000000000000004, 1005, DATE_SUB(NOW(), INTERVAL 60 DAY), 1),
(9042000000000000005, 9029000000000000005, 1006, DATE_SUB(NOW(), INTERVAL 60 DAY), 1),
(9042000000000000006, 9029000000000000006, 1002, DATE_SUB(NOW(), INTERVAL 60 DAY), 1),
(9042000000000000007, 9029000000000000006, 1005, DATE_SUB(NOW(), INTERVAL 60 DAY), 1);


-- 登录日志：成功 / 失败（密码错误 / 验证码错误 / 账号停用 / 账号锁定）+ 登出
INSERT IGNORE INTO `admin_login_log` (
  `id`, `admin_user_id`, `username`, `login_type`, `result`, `fail_reason`,
  `ip`, `location`, `user_agent`, `login_time`, `created_at`
) VALUES
(9031000000000000001, 1, 'admin', 'LOGIN', 'SUCCESS', NULL, '10.20.30.10', '内网 / 上海', 'Chrome 141 / Windows 11', DATE_SUB(NOW(), INTERVAL 30 MINUTE), DATE_SUB(NOW(), INTERVAL 30 MINUTE)),
(9031000000000000002, 9029000000000000004, 'verifier01', 'LOGIN', 'SUCCESS', NULL, '10.20.30.52', '内网 / 上海', 'Chrome 141 / Windows 11 / handheld scanner M1', DATE_SUB(NOW(), INTERVAL 3 HOUR), DATE_SUB(NOW(), INTERVAL 3 HOUR)),
(9031000000000000003, 9029000000000000004, 'verifier01', 'LOGOUT', 'SUCCESS', NULL, '10.20.30.52', '内网 / 上海', 'Chrome 141 / Windows 11', DATE_SUB(NOW(), INTERVAL 3 HOUR), DATE_SUB(NOW(), INTERVAL 3 HOUR)),
(9031000000000000004, 9029000000000000002, 'auditor01', 'LOGIN', 'SUCCESS', NULL, '10.20.30.12', '内网 / 上海', 'Chrome 141 / macOS 16', DATE_SUB(NOW(), INTERVAL 5 HOUR), DATE_SUB(NOW(), INTERVAL 5 HOUR)),
(9031000000000000005, 9029000000000000001, 'operator01', 'LOGIN', 'SUCCESS', NULL, '10.20.30.11', '内网 / 上海', 'Chrome 141 / Windows 11', DATE_SUB(NOW(), INTERVAL 2 HOUR), DATE_SUB(NOW(), INTERVAL 2 HOUR)),
(9031000000000000006, 9029000000000000006, 'operator02', 'LOGIN', 'SUCCESS', NULL, '10.20.30.52', '内网 / 上海', 'Chrome 141 / Windows 11', DATE_SUB(NOW(), INTERVAL 6 HOUR), DATE_SUB(NOW(), INTERVAL 6 HOUR)),
(9031000000000000007, 9029000000000000003, 'finance01', 'LOGIN', 'SUCCESS', NULL, '10.20.30.13', '内网 / 上海', 'Edge 141 / Windows 11', DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_SUB(NOW(), INTERVAL 1 DAY)),
(9031000000000000008, NULL, 'viewer01', 'LOGIN', 'FAIL', '密码错误', '10.20.30.15', '内网 / 上海', 'Chrome 141 / Windows 11', DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_SUB(NOW(), INTERVAL 2 DAY)),
(9031000000000000009, 9029000000000000005, 'viewer01', 'LOGIN', 'SUCCESS', NULL, '10.20.30.15', '内网 / 上海', 'Chrome 141 / Windows 11', DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_SUB(NOW(), INTERVAL 2 DAY)),
(9031000000000000010, NULL, 'admin', 'LOGIN', 'FAIL', '验证码错误', '203.0.113.66', '境外 / 未知', 'curl/8.7.1', DATE_SUB(NOW(), INTERVAL 3 DAY), DATE_SUB(NOW(), INTERVAL 3 DAY)),
(9031000000000000011, NULL, 'admin', 'LOGIN', 'FAIL', '密码错误', '203.0.113.66', '境外 / 未知', 'curl/8.7.1', DATE_SUB(NOW(), INTERVAL 3 DAY), DATE_SUB(NOW(), INTERVAL 3 DAY)),
(9031000000000000012, NULL, 'disabled01', 'LOGIN', 'FAIL', '账号停用', '10.20.30.17', '内网 / 上海', 'Chrome 141 / Windows 11', DATE_SUB(NOW(), INTERVAL 20 DAY), DATE_SUB(NOW(), INTERVAL 20 DAY)),
(9031000000000000013, NULL, 'admin', 'LOGIN', 'FAIL', '账号锁定', '203.0.113.66', '境外 / 未知', 'python-requests/2.32', DATE_SUB(NOW(), INTERVAL 20 DAY), DATE_SUB(NOW(), INTERVAL 20 DAY)),
(9031000000000000014, 1, 'admin', 'LOGOUT', 'SUCCESS', NULL, '10.20.30.10', '内网 / 上海', 'Chrome 141 / Windows 11', DATE_SUB(NOW(), INTERVAL 45 MINUTE), DATE_SUB(NOW(), INTERVAL 45 MINUTE));


-- 操作日志：覆盖 12 个模块，含成功与失败各若干条
INSERT IGNORE INTO `admin_operation_log` (
  `id`, `admin_user_id`, `admin_username`, `module`, `action`, `perm_code`,
  `request_method`, `request_url`, `request_params`, `before_value`, `after_value`,
  `target_type`, `target_id`, `result`, `error_msg`, `ip`, `user_agent`, `duration`, `operate_time`, `created_at`
) VALUES
(9030000000000000001, 9029000000000000001, 'operator01', '活动管理', '新增活动', 'adm:event:add', 'POST', '/api/admin/event',
 '{"title":"春日樱见·漫展嘉年华","eventType":"MIXED"}', NULL, '{"status":"DRAFT"}', 'event', '9001000000000000011', 'SUCCESS', NULL, '10.20.30.11', 'Chrome 141 / Windows 11', 286, DATE_SUB(NOW(), INTERVAL 20 DAY), DATE_SUB(NOW(), INTERVAL 20 DAY)),
(9030000000000000002, 9029000000000000001, 'operator01', '活动管理', '配置场次', 'adm:event:session:add', 'POST', '/api/admin/event/9001000000000000011/sessions',
 '{"sessionName":"第一天（上午场）","capacity":500}', NULL, '{"id":"9002000000000000011"}', 'event_session', '9002000000000000011', 'SUCCESS', NULL, '10.20.30.11', 'Chrome 141 / Windows 11', 194, DATE_SUB(NOW(), INTERVAL 20 DAY), DATE_SUB(NOW(), INTERVAL 20 DAY)),
(9030000000000000003, 9029000000000000001, 'operator01', '活动管理', '提交审核', 'adm:event:submit', 'POST', '/api/admin/event/9001000000000000014/submit-review',
 '{}', '{"status":"DRAFT"}', '{"status":"PENDING_REVIEW"}', 'event', '9001000000000000014', 'SUCCESS', NULL, '10.20.30.11', 'Chrome 141 / Windows 11', 121, DATE_SUB(NOW(), INTERVAL 12 DAY), DATE_SUB(NOW(), INTERVAL 12 DAY)),
(9030000000000000004, 1, 'admin', '活动管理', '活动审批通过', 'adm:event:review', 'POST', '/api/admin/event/9001000000000000014/review',
 '{"approved":true}', '{"status":"PENDING_REVIEW"}', '{"status":"ON_SALE"}', 'event', '9001000000000000014', 'SUCCESS', NULL, '10.20.30.10', 'Chrome 141 / Windows 11', 143, DATE_SUB(NOW(), INTERVAL 11 DAY), DATE_SUB(NOW(), INTERVAL 11 DAY)),
(9030000000000000005, 1, 'admin', '活动管理', '活动下架', 'adm:event:off-shelf', 'POST', '/api/admin/event/9001000000000000015/off-shelf',
 '{}', '{"status":"ON_SALE"}', '{"status":"OFF_SHELF"}', 'event', '9001000000000000015', 'SUCCESS', NULL, '10.20.30.10', 'Chrome 141 / Windows 11', 118, DATE_SUB(NOW(), INTERVAL 42 DAY), DATE_SUB(NOW(), INTERVAL 42 DAY)),
(9030000000000000006, 9029000000000000001, 'operator01', '票种管理', '调整库存', 'adm:ticket-type:stock', 'POST', '/api/admin/ticket-type/9003000000000000014/stock-adjust',
 '{"adjustType":"DECREASE","changeValue":20,"reason":"活动方主动下调早鸟票总量"}',
 '{"totalStock":120,"availableStock":120}', '{"totalStock":100,"availableStock":100}',
 'ticket_type', '9003000000000000014', 'SUCCESS', NULL, '10.20.30.11', 'Chrome 141 / Windows 11', 207, DATE_SUB(NOW(), INTERVAL 20 DAY), DATE_SUB(NOW(), INTERVAL 20 DAY)),
(9030000000000000007, 9029000000000000001, 'operator01', '票种管理', '设置库存', 'adm:ticket-type:stock', 'POST', '/api/admin/ticket-type/9003000000000000015/stock-adjust',
 '{"adjustType":"SET","changeValue":200,"reason":"团体票按社团预估规模设置 200 张"}',
 '{"totalStock":100}', '{"totalStock":200}',
 'ticket_type', '9003000000000000015', 'SUCCESS', NULL, '10.20.30.11', 'Chrome 141 / Windows 11', 176, DATE_SUB(NOW(), INTERVAL 15 DAY), DATE_SUB(NOW(), INTERVAL 15 DAY)),
(9030000000000000008, 9029000000000000010, 'operator01', '票种管理', '停售票种', 'adm:ticket-type:status', 'PUT', '/api/admin/ticket-type/9003000000000000015/status',
 '{"status":"OFF_SHELF"}', '{"status":"ON_SALE"}', '{"status":"OFF_SHELF"}', 'ticket_type', '9003000000000000015', 'SUCCESS', NULL, '10.20.30.11', 'Chrome 141 / Windows 11', 98, DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_SUB(NOW(), INTERVAL 2 DAY)),
(9030000000000000009, 9029000000000000001, 'operator01', '订单管理', '运营关单', 'adm:order:close', 'POST', '/api/admin/order/9014000000000000012/close',
 '{"closeReason":"用户重复下单，客服关单（ADM-E03）"}', '{"status":"PENDING_PAY"}', '{"status":"CLOSED"}', 'order', '9014000000000000012', 'SUCCESS', NULL, '10.20.30.11', 'Chrome 141 / Windows 11', 167, DATE_SUB(NOW(), INTERVAL 9 DAY), DATE_SUB(NOW(), INTERVAL 9 DAY)),
(9030000000000000010, 9029000000000000002, 'auditor01', '退款审批', '初审通过', 'adm:refund:first', 'POST', '/api/admin/refund/9017000000000000002/first-review',
 '{"opinion":"情况属实，同意退款，转财务复核"}', '{"status":"APPLIED"}', '{"status":"FIRST_APPROVED"}', 'refund_apply', '9017000000000000002', 'SUCCESS', NULL, '10.20.30.12', 'Chrome 141 / macOS 16', 231, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_SUB(NOW(), INTERVAL 1 DAY)),
(9030000000000000011, 9029000000000000003, 'finance01', '退款审批', '复核通过', 'adm:refund:final', 'POST', '/api/admin/refund/9017000000000000003/final-review',
 '{"opinion":"复核通过，同意按原路退回","actualAmount":12800}', '{"status":"FIRST_APPROVED"}', '{"status":"APPROVED"}', 'refund_apply', '9017000000000000003', 'SUCCESS', NULL, '10.20.30.13', 'Edge 141 / Windows 11', 312, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_SUB(NOW(), INTERVAL 1 DAY)),
(9030000000000000012, 9029000000000000003, 'finance01', '退款审批', '退款失败转人工', 'adm:refund:fail', 'POST', '/api/admin/refund/9017000000000000005/fail-terminate',
 '{"failReason":"微信侧返回 SYSTEM_ERROR，重试 5 次仍未成功"}', '{"status":"REFUNDING"}', '{"status":"FAILED"}', 'refund_apply', '9017000000000000005', 'SUCCESS', NULL, '10.20.30.13', 'Edge 141 / Windows 11', 154, DATE_SUB(NOW(), INTERVAL 5 DAY), DATE_SUB(NOW(), INTERVAL 5 DAY)),
(9030000000000000013, 9029000000000000002, 'auditor01', '退款审批', '初审驳回', 'adm:refund:first', 'POST', '/api/admin/refund/9017000000000000008/first-review',
 '{"approved":false,"opinion":"已超过开演前 7 天可退时限"}', '{"status":"APPLIED"}', '{"status":"REJECTED"}', 'refund_apply', '9017000000000000008', 'SUCCESS', NULL, '10.20.30.12', 'Chrome 141 / macOS 16', 188, DATE_SUB(NOW(), INTERVAL 4 DAY), DATE_SUB(NOW(), INTERVAL 4 DAY)),
(9030000000000000014, 9029000000000000004, 'verifier01', '核销管理', '扫码核销', 'adm:verify:scan', 'POST', '/api/admin/verify/scan',
 '{"qrToken":"<已脱敏>","verifyChannel":"PC"}', '{"status":"UNUSED","usedCount":0}', '{"status":"USED","usedCount":1}', 'ticket', 'TK20260830001027', 'SUCCESS', NULL, '10.20.30.52', 'Chrome 141 / Windows 11', 96, '2026-09-06 09:05:10', '2026-09-06 09:05:10'),
(9030000000000000015, 9029000000000000004, 'verifier01', '核销管理', '扫码核销失败', 'adm:verify:scan', 'POST', '/api/admin/verify/scan',
 '{"qrToken":"<已脱敏>"}', NULL, NULL, 'ticket', 'TK20260702001036', 'FAIL', '该票券所属场次未到检票时间（BR-VER-004）', '10.20.30.52', 'Chrome 141 / Windows 11', 71, '2026-07-11 08:50:03', '2026-07-11 08:50:03'),
(9030000000000000016, 1, 'admin', '核销管理', '撤销核销', 'adm:verify:revoke', 'POST', '/api/admin/verify/9019000000000000002/revoke',
 '{"reason":"手持终端与闸机重复扫码，撤销本次核销"}', '{"isRevoked":0}', '{"isRevoked":1}', 'verify_record', '9019000000000000002', 'SUCCESS', NULL, '10.20.30.10', 'Chrome 141 / Windows 11', 143, '2026-09-05 10:18:40', '2026-09-05 10:18:40'),
(9030000000000000017, 9029000000000000004, 'verifier01', '核销管理', '手工输码核销', 'adm:verify:manual', 'POST', '/api/admin/verify/manual',
 '{"ticketNo":"TK20260830001029"}', '{"status":"UNUSED"}', '{"status":"USED"}', 'ticket', 'TK20260830001029', 'SUCCESS', NULL, '10.20.30.41', 'Chrome 141 / Windows 11', 88, '2026-09-06 09:11:58', '2026-09-06 09:11:58'),
(9030000000000000018, 9029000000000000001, 'operator01', '票券管理', '作废票券', 'adm:ticket:void', 'POST', '/api/admin/ticket/9018000000000000021/void',
 '{"reason":"客服误操作重复出票，管理端作废"}', '{"status":"UNUSED"}', '{"status":"VOIDED"}', 'ticket', '9018000000000000021', 'SUCCESS', NULL, '10.20.30.11', 'Chrome 141 / Windows 11', 136, DATE_SUB(NOW(), INTERVAL 6 DAY), DATE_SUB(NOW(), INTERVAL 6 DAY)),
(9030000000000000019, 9029000000000000001, 'operator01', '票券管理', '补发票券', 'adm:ticket:reissue', 'POST', '/api/admin/ticket/9018000000000000021/reissue',
 '{"reason":"首次出票二维码异常，补发"}', '{"qrVersion":1}', '{"qrVersion":2}', 'ticket', '9018000000000000022', 'SUCCESS', NULL, '10.20.30.11', 'Chrome 141 / Windows 11', 197, DATE_SUB(NOW(), INTERVAL 6 DAY), DATE_SUB(NOW(), INTERVAL 6 DAY)),
(9030000000000000020, 9029000000000000002, 'auditor01', '报名管理', '报名审核通过', 'adm:signup:audit', 'POST', '/api/admin/signup/records/9024000000000000013/audit',
 '{"status":"APPROVED","opinion":"通过"}', '{"status":"PENDING"}', '{"status":"APPROVED"}', 'signup_record', '9024000000000000023', 'SUCCESS', NULL, '10.20.30.12', 'Chrome 141 / macOS 16', 174, DATE_SUB(NOW(), INTERVAL 6 DAY), DATE_SUB(NOW(), INTERVAL 6 DAY)),
(9030000000000000021, 9029000000000000004, 'verifier01', '报名管理', '手工补签', 'adm:signup:checkin', 'POST', '/api/admin/signup/records/9024000000000000002/checkin',
 '{"remark":"现场未找到该志愿者，核验身份后代为补签"}', '{"checkedIn":0}', '{"checkedIn":1}', 'signup_record', '9024000000000000002', 'SUCCESS', NULL, '10.20.30.52', 'Chrome 141 / Windows 11', 121, '2026-12-19 08:33:47', '2026-12-19 08:33:47'),
(9030000000000000022, 9029000000000000002, 'auditor01', '留言管理', '审核通过', 'adm:message:audit', 'POST', '/api/admin/message/9027000000000000003/audit',
 '{"status":"VISIBLE","opinion":"正常"}', '{"status":"PENDING"}', '{"status":"VISIBLE"}', 'message', '9027000000000000003', 'SUCCESS', NULL, '10.20.30.12', 'Chrome 141 / macOS 16', 89, DATE_SUB(NOW(), INTERVAL 4 DAY), DATE_SUB(NOW(), INTERVAL 4 DAY)),
(9030000000000000023, 9029000000000000002, 'auditor01', '留言管理', '举报处置', 'adm:message:report:handle', 'POST', '/api/admin/message/reports/9028000000000000003/handle',
 '{"status":"ACCEPTED","handleOpinion":"核实后保留留言并由官方回复安抚"}', '{"status":"PENDING"}', '{"status":"ACCEPTED"}', 'message_report', '9028000000000000003', 'SUCCESS', NULL, '10.20.30.12', 'Chrome 141 / macOS 16', 112, DATE_SUB(NOW(), INTERVAL 5 DAY), DATE_SUB(NOW(), INTERVAL 5 DAY)),
(9030000000000000024, 9029000000000000005, 'viewer01', '系统管理', '无权访问', NULL, 'GET', '/api/admin/order/list',
 '{"pageNo":1,"pageSize":10}', NULL, NULL, NULL, NULL, 'FAIL', '无权限：缺少 adm:order:view（40301）', '10.20.30.15', 'Chrome 141 / Windows 11', 34, DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_SUB(NOW(), INTERVAL 2 DAY));


-- 导出任务：QUEUED / RUNNING / SUCCESS / FAILED 四态
INSERT IGNORE INTO `export_task` (
  `id`, `task_id`, `export_type`, `params`, `file_name`, `status`, `total_rows`,
  `file_path`, `error_msg`, `operator_id`, `operator_name`, `created_at`, `finished_at`
) VALUES
(9033000000000000001, 'EXP202610101030001', 'ORDER', '{"eventId":"9001000000000000011","status":"PAID","startDate":"2026-10-01","endDate":"2026-10-11"}', '春日樱见-订单导出', 'SUCCESS', 12, 'uploads/exports/EXP202610101030001.csv', NULL, 9029000000000000001, '运营01', DATE_SUB(NOW(), INTERVAL 20 MINUTE), DATE_SUB(NOW(), INTERVAL 20 MINUTE)),
(9033000000000000002, 'EXP202610101030002', 'VERIFY', '{"eventId":"9001000000000000016","sessionId":"9002000000000000015"}', '夏日漫展往届-核销记录', 'SUCCESS', 3, 'uploads/exports/EXP202610101030002.csv', NULL, 9029000000000000004, '核销员01', DATE_SUB(NOW(), INTERVAL 1 HOUR), DATE_SUB(NOW(), INTERVAL 1 HOUR)),
(9033000000000000003, 'EXP202610101030003', 'SIGNUP', '{"eventId":"9001000000000000011","status":"APPROVED"}', '春日樱见-报名名单', 'SUCCESS', 9, 'uploads/exports/EXP202610101030003.csv', NULL, 9029000000000000002, '审核员01', DATE_SUB(NOW(), INTERVAL 3 HOUR), DATE_SUB(NOW(), INTERVAL 3 HOUR)),
(9033000000000000004, 'EXP202610101030004', 'REFUND', '{"status":"REFUNDING"}', '退款中-明细', 'RUNNING', NULL, NULL, NULL, 9029000000000000003, '财务01', DATE_SUB(NOW(), INTERVAL 5 MINUTE), NULL),
(9033000000000000005, 'EXP202610101030005', 'SALES', '{"startDate":"2026-06-01","endDate":"2026-10-11"}', '近四个月-销售汇总', 'QUEUED', NULL, NULL, NULL, 9029000000000000003, '财务01', DATE_SUB(NOW(), INTERVAL 2 MINUTE), NULL),
(9033000000000000006, 'EXP202610101030006', 'USER', '{"startDate":"2020-01-01","endDate":"2026-10-11"}', '用户全量导出（时间跨度超限）', 'FAILED', NULL, NULL, '导出时间跨度超过 90 天上限，请缩小范围后重试', 9029000000000000003, '财务01', DATE_SUB(NOW(), INTERVAL 4 HOUR), DATE_SUB(NOW(), INTERVAL 4 HOUR));


-- 库存调整流水：7 种 adjust_type × 6 种 source
INSERT IGNORE INTO `stock_adjust_log` (
  `id`, `ticket_type_id`, `ticket_type_name`, `event_id`, `session_id`, `adjust_type`, `source`,
  `before_total_stock`, `after_total_stock`, `before_locked_stock`, `after_locked_stock`,
  `before_available_stock`, `after_available_stock`, `change_value`, `reason`,
  `related_order_id`, `operator_id`, `operator_name`, `operate_time`, `created_at`
) VALUES
(9032000000000000001, 9003000000000000011, '单日普通票', 9001000000000000011, 9002000000000000011, 'INCREASE', 'MANUAL', 300, 500, 0, 0, 300, 500, 200, '主办方追加首日名额', NULL, 9029000000000000001, '运营01', DATE_SUB(NOW(), INTERVAL 40 DAY), DATE_SUB(NOW(), INTERVAL 40 DAY)),
(9032000000000000002, 9003000000000000014, '首日早鸟票', 9001000000000000011, 9002000000000000011, 'SET', 'MANUAL', 0, 120, 0, 0, 0, 120, 120, '早鸟票总量设为 120 张', NULL, 9029000000000000001, '运营01', DATE_SUB(NOW(), INTERVAL 30 DAY), DATE_SUB(NOW(), INTERVAL 30 DAY)),
(9032000000000000003, 9003000000000000014, '首日早鸟票', 9001000000000000011, 9002000000000000011, 'DECREASE', 'MANUAL', 120, 100, 0, 0, 120, 100, -20, '活动方主动下调早鸟票总量', NULL, 9029000000000000001, '运营01', DATE_SUB(NOW(), INTERVAL 20 DAY), DATE_SUB(NOW(), INTERVAL 20 DAY)),
(9032000000000000004, 9003000000000000015, '社团团体票', 9001000000000000011, 9002000000000000012, 'SET', 'MANUAL', 100, 200, 0, 0, 100, 200, 100, '团体票按社团预估规模设置 200 张', NULL, 9029000000000000001, '运营01', DATE_SUB(NOW(), INTERVAL 15 DAY), DATE_SUB(NOW(), INTERVAL 15 DAY)),
(9032000000000000005, 9003000000000000011, '单日普通票', 9001000000000000011, 9002000000000000011, 'LOCK', 'ORDER', 500, 500, 0, 2, 218, 216, 2, '用户下单锁定（BR-ORD-005）', 9014000000000000004, NULL, NULL, DATE_SUB(NOW(), INTERVAL 7 DAY), DATE_SUB(NOW(), INTERVAL 7 DAY)),
(9032000000000000006, 9003000000000000011, '单日普通票', 9001000000000000011, 9002000000000000011, 'UNLOCK', 'CANCEL', 500, 500, 2, 0, 216, 218, 2, '订单超时未支付，释放锁定库存', 9014000000000000008, NULL, NULL, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_SUB(NOW(), INTERVAL 1 DAY)),
(9032000000000000007, 9003000000000000011, '单日普通票', 9001000000000000011, 9002000000000000011, 'SELL', 'PAY', 500, 500, 0, 0, 218, 215, -3, '支付成功，锁定转已售', 9014000000000000004, NULL, NULL, DATE_SUB(NOW(), INTERVAL 7 DAY), DATE_SUB(NOW(), INTERVAL 7 DAY)),
(9032000000000000008, 9003000000000000014, '首日早鸟票', 9001000000000000011, 9002000000000000011, 'SELL', 'PAY', 100, 100, 0, 0, 22, 20, -2, '早鸟票支付成功', NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 25 DAY), DATE_SUB(NOW(), INTERVAL 25 DAY)),
(9032000000000000009, 9003000000000000011, '单日普通票', 9001000000000000011, 9002000000000000011, 'SELL', 'PAY', 500, 500, 2, 0, 215, 214, -1, '订单 001 支付成功，出票 2 张', 9014000000000000001, NULL, NULL, DATE_SUB(NOW(), INTERVAL 3 DAY), DATE_SUB(NOW(), INTERVAL 3 DAY)),
(9032000000000000010, 9003000000000000013, '双日 VIP 票', 9001000000000000011, NULL, 'LOCK', 'ORDER', 120, 120, 7, 8, 27, 26, 1, '订单 015 下单锁定 VIP 票', 9014000000000000015, NULL, NULL, DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_SUB(NOW(), INTERVAL 2 DAY)),
(9032000000000000011, 9003000000000000013, '双日 VIP 票', 9001000000000000011, NULL, 'SELL', 'PAY', 120, 120, 8, 0, 26, 25, -1, '订单 015 支付成功', 9014000000000000015, NULL, NULL, DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_SUB(NOW(), INTERVAL 2 DAY)),
(9032000000000000012, 9003000000000000001, '单日普通票', 9001000000000000001, 9002000000000000001, 'ROLLBACK', 'REFUND', 300, 300, 0, 0, 0, 0, 0, '订单 005 部分退款：展会类口径不回滚库存（refund_rollback_stock=0）', 9014000000000000005, 9029000000000000003, '财务01', DATE_SUB(NOW(), INTERVAL 8 DAY), DATE_SUB(NOW(), INTERVAL 8 DAY)),
(9032000000000000013, 9003000000000000004, '快闪展普通票', 9001000000000000002, 9002000000000000003, 'UNLOCK', 'CANCEL', 150, 150, 1, 0, 0, 1, 1, '订单 011 超时未支付，释放锁定', 9014000000000000011, NULL, NULL, DATE_SUB(NOW(), INTERVAL 45 MINUTE), DATE_SUB(NOW(), INTERVAL 45 MINUTE)),
(9032000000000000014, 9003000000000000021, '跨年场票', 9001000000000000019, 9002000000000000020, 'SELL', 'PAY', 200, 200, 1, 0, 25, 24, -1, '跨年场支付成功', 9014000000000000028, NULL, NULL, DATE_SUB(NOW(), INTERVAL 130 DAY), DATE_SUB(NOW(), INTERVAL 130 DAY)),
(9032000000000000015, 9003000000000000011, '单日普通票', 9001000000000000011, 9002000000000000011, 'LOCK', 'SYSTEM', 500, 500, 0, 35, 218, 183, 35, '秒杀活动开启，系统批量预扣 35 张', NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 6 HOUR), DATE_SUB(NOW(), INTERVAL 6 HOUR)),
(9032000000000000016, 9003000000000000023, '往届双日 VIP 票', 9001000000000000016, NULL, 'SELL', 'PAY', 60, 60, 1, 0, 20, 19, -1, '往届 VIP 支付成功', 9014000000000000021, NULL, NULL, DATE_SUB(NOW(), INTERVAL 41 DAY), DATE_SUB(NOW(), INTERVAL 41 DAY));


-- =====================================================================
-- 十四、营销（coupon / coupon_grant / redeem_code）
-- ---------------------------------------------------------------------
-- 三种券类型全覆盖：FULL_REDUCTION 满减 / DISCOUNT 折扣 / CASH 无门槛现金券
-- 发放四态全覆盖：UNUSED / USED / VOIDED / EXPIRED
-- 券的 used 记录与订单 discount_amount 严格对应：
--   券 2 → 订单 014 抵 5000；券 3 → 订单 015 抵 3000（折扣封顶）；券 4 → 订单 025 抵 500
-- =====================================================================
INSERT IGNORE INTO `coupon` (
  `id`, `coupon_name`, `coupon_type`, `discount_amount`, `discount_rate`, `min_amount`, `max_discount`,
  `total_count`, `issued_count`, `used_count`, `per_limit`, `scope_type`, `scope_ids`,
  `valid_start_time`, `valid_end_time`, `status`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9034000000000000001, '新客立减 20 元券', 'FULL_REDUCTION', 2000, NULL, 0, NULL,
 500, 9, 0, 1, 'ALL', NULL, DATE_SUB(NOW(), INTERVAL 30 DAY), DATE_ADD(CURDATE(), INTERVAL 60 DAY), 'ENABLED',
 '全活动通用，无门槛，每人限领 1 张；共发放 9 张（4 张定向 + 4 张批量 + 1 张兑换码）',
 DATE_SUB(NOW(), INTERVAL 30 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9034000000000000002, '夏日漫展满 500 减 50', 'FULL_REDUCTION', 5000, NULL, 50000, NULL,
 200, 2, 1, 1, 'EVENT', '9001000000000000001', DATE_SUB(NOW(), INTERVAL 20 DAY), DATE_ADD(CURDATE(), INTERVAL 30 DAY), 'ENABLED',
 '仅限夏日漫展使用；实际被订单 014 跨活动核销（演示数据故意如此，便于验证 scope 校验日志）',
 DATE_SUB(NOW(), INTERVAL 20 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9034000000000000003, '春日樱见 8.5 折券', 'DISCOUNT', NULL, 85, 30000, 30000,
 100, 2, 1, 1, 'EVENT', '9001000000000000011', DATE_SUB(NOW(), INTERVAL 15 DAY), DATE_ADD(CURDATE(), INTERVAL 45 DAY), 'ENABLED',
 'discount_rate 存「折×10」，85 = 8.5 折；最多优惠 30 元（订单 015 原价 388 元，85 折省 58.2 元，封顶退 30）',
 DATE_SUB(NOW(), INTERVAL 15 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9034000000000000004, '冬日快闪现金补贴 5 元', 'CASH', 500, NULL, 0, NULL,
 300, 1, 1, 1, 'EVENT', '9001000000000000017', DATE_SUB(NOW(), INTERVAL 80 DAY), '2026-08-31 23:59:59', 'ENABLED',
 '无门槛现金券，已被订单 025 核销',
 DATE_SUB(NOW(), INTERVAL 80 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9034000000000000005, '已停用专享大额券', 'FULL_REDUCTION', 10000, NULL, 80000, NULL,
 50, 1, 0, 1, 'EVENT', '9001000000000000011', DATE_SUB(NOW(), INTERVAL 60 DAY), DATE_SUB(NOW(), INTERVAL 5 DAY), 'DISABLED',
 '已过有效期并停用；发放记录 status = VOIDED',
 DATE_SUB(NOW(), INTERVAL 60 DAY), NOW(), 9029000000000000003, 9029000000000000001, 0, 0);


INSERT IGNORE INTO `coupon_grant` (
  `id`, `grant_no`, `coupon_id`, `coupon_name`, `user_id`, `batch_no`, `grant_type`, `grant_amount`,
  `status`, `grant_time`, `used_time`, `order_id`, `used_amount`, `operator_id`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9035000000000000001, 'G-TARGETED-9034000000000000002-9010000000000000014', 9034000000000000002, '夏日漫展满 500 减 50', 9010000000000000014, NULL, 'TARGETED', 5000,
 'UNUSED', DATE_SUB(NOW(), INTERVAL 5 DAY), NULL, NULL, NULL, 9029000000000000003, '定向发放：老客回馈', DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9035000000000000002, 'G-TARGETED-9034000000000000002-9010000000000000015', 9034000000000000002, '夏日漫展满 500 减 50', 9010000000000000015, NULL, 'TARGETED', 5000,
 'USED', DATE_SUB(NOW(), INTERVAL 6 DAY), DATE_SUB(NOW(), INTERVAL 1 DAY), 9014000000000000014, 5000, 9029000000000000003, '订单 014 结算时核销', DATE_SUB(NOW(), INTERVAL 6 DAY), NOW(), 9029000000000000015, 9010000000000000015, 0, 0),
(9035000000000000003, 'G-TARGETED-9034000000000000003-9010000000000000016', 9034000000000000003, '春日樱见 8.5 折券', 9010000000000000016, NULL, 'TARGETED', 30000,
 'USED', DATE_SUB(NOW(), INTERVAL 5 DAY), DATE_SUB(NOW(), INTERVAL 2 DAY), 9014000000000000015, 3000, 9029000000000000003, '订单 015 结算时核销（封顶 30 元）', DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9010000000000000016, 9010000000000000016, 0, 0),
(9035000000000000004, 'G-TARGETED-9034000000000000004-9010000000000000006', 9034000000000000004, '冬日快闪现金补贴 5 元', 9010000000000000006, NULL, 'TARGETED', 500,
 'USED', DATE_SUB(NOW(), INTERVAL 75 DAY), DATE_SUB(NOW(), INTERVAL 71 DAY), 9014000000000000025, 500, 9029000000000000003, '订单 025 结算时核销', DATE_SUB(NOW(), INTERVAL 75 DAY), NOW(), 9010000000000000006, 9010000000000000006, 0, 0),
(9035000000000000005, 'G-TARGETED-9034000000000000001-9010000000000000001', 9034000000000000001, '新客立减 20 元券', 9010000000000000001, NULL, 'TARGETED', 2000,
 'UNUSED', DATE_SUB(NOW(), INTERVAL 3 DAY), NULL, NULL, NULL, 9029000000000000003, '定向发放', DATE_SUB(NOW(), INTERVAL 3 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9035000000000000006, 'G-TARGETED-9034000000000000001-9010000000000000002', 9034000000000000001, '新客立减 20 元券', 9010000000000000002, NULL, 'TARGETED', 2000,
 'UNUSED', DATE_SUB(NOW(), INTERVAL 3 DAY), NULL, NULL, NULL, 9029000000000000003, '定向发放', DATE_SUB(NOW(), INTERVAL 3 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9035000000000000007, 'G-TARGETED-9034000000000000001-9010000000000000003', 9034000000000000001, '新客立减 20 元券', 9010000000000000003, NULL, 'TARGETED', 2000,
 'EXPIRED', DATE_SUB(NOW(), INTERVAL 90 DAY), NULL, NULL, NULL, 9029000000000000003, '超过有效期未使用', DATE_SUB(NOW(), INTERVAL 90 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9035000000000000008, 'G-TARGETED-9034000000000000001-9010000000000000005', 9034000000000000001, '新客立减 20 元券', 9010000000000000005, NULL, 'TARGETED', 2000,
 'VOIDED', DATE_SUB(NOW(), INTERVAL 60 DAY), NULL, NULL, NULL, 9029000000000000001, '违规刷单，作废（ADM-MK03）', DATE_SUB(NOW(), INTERVAL 60 DAY), NOW(), 9029000000000000003, 9029000000000000001, 0, 0),
(9035000000000000009, 'G-BATCH-BC20261010093012-9034000000000000001-9010000000000000007', 9034000000000000001, '新客立减 20 元券', 9010000000000000007, 'BC20261010093012', 'BATCH', 2000,
 'UNUSED', DATE_SUB(NOW(), INTERVAL 2 DAY), NULL, NULL, NULL, 9029000000000000003, '批量发放：站内信召回活动', DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9035000000000000010, 'G-BATCH-BC20261010093012-9034000000000000001-9010000000000000008', 9034000000000000001, '新客立减 20 元券', 9010000000000000008, 'BC20261010093012', 'BATCH', 2000,
 'UNUSED', DATE_SUB(NOW(), INTERVAL 2 DAY), NULL, NULL, NULL, 9029000000000000003, '批量发放：站内信召回活动', DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9035000000000000011, 'G-BATCH-BC20261010093012-9034000000000000001-9010000000000000009', 9034000000000000001, '新客立减 20 元券', 9010000000000000009, 'BC20261010093012', 'BATCH', 2000,
 'UNUSED', DATE_SUB(NOW(), INTERVAL 2 DAY), NULL, NULL, NULL, 9029000000000000003, '批量发放：站内信召回活动', DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9035000000000000012, 'G-BATCH-BC20261010093012-9034000000000000001-9010000000000000010', 9034000000000000001, '新客立减 20 元券', 9010000000000000010, 'BC20261010093012', 'BATCH', 2000,
 'UNUSED', DATE_SUB(NOW(), INTERVAL 2 DAY), NULL, NULL, NULL, 9029000000000000003, '批量发放：站内信召回活动', DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9035000000000000013, 'G-TARGETED-9034000000000000003-9010000000000000017', 9034000000000000003, '春日樱见 8.5 折券', 9010000000000000017, NULL, 'TARGETED', 30000,
 'UNUSED', DATE_SUB(NOW(), INTERVAL 1 DAY), NULL, NULL, NULL, 9029000000000000003, '定向发放：COSER 招募联动', DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9035000000000000014, 'G-TARGETED-9034000000000000005-9010000000000000019', 9034000000000000005, '已停用专享大额券', 9010000000000000019, NULL, 'TARGETED', 10000,
 'VOIDED', DATE_SUB(NOW(), INTERVAL 50 DAY), NULL, NULL, NULL, 9029000000000000001, '券模板停用，批量作废', DATE_SUB(NOW(), INTERVAL 50 DAY), NOW(), 9029000000000000003, 9029000000000000001, 0, 0),
(9035000000000000015, 'G-REDEEM-DZZMREKMZFAU-9034000000000000001-9010000000000000011', 9034000000000000001, '新客立减 20 元券', 9010000000000000011, 'RC20260930030813M4DP', 'REDEEM', 2000,
 'UNUSED', DATE_SUB(NOW(), INTERVAL 1 DAY), NULL, NULL, NULL, NULL, '兑换码 DZZMREKMZFAU 兑换所得', DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9010000000000000011, 9010000000000000011, 0, 0);


-- 兑换码：两个批次，覆盖 UNUSED / USED / VOIDED
INSERT IGNORE INTO `redeem_code` (
  `id`, `batch_no`, `batch_name`, `code`, `coupon_id`, `coupon_name`,
  `status`, `used_user_id`, `used_time`, `order_id`,
  `valid_start_time`, `valid_end_time`, `operator_id`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9036000000000000001, 'RC20260930030813M4DP', '2026 中秋预热兑换码', 'DZZMREKMZFAU', 9034000000000000001, '新客立减 20 元券', 'USED', 9010000000000000011, DATE_SUB(NOW(), INTERVAL 1 DAY), NULL, DATE_SUB(NOW(), INTERVAL 30 DAY), DATE_ADD(CURDATE(), INTERVAL 60 DAY), 9029000000000000003, '批次首码', DATE_SUB(NOW(), INTERVAL 30 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9036000000000000002, 'RC20260930030813M4DP', '2026 中秋预热兑换码', 'KZ8PNR3WQTYB', 9034000000000000001, '新客立减 20 元券', 'UNUSED', NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 30 DAY), DATE_ADD(CURDATE(), INTERVAL 60 DAY), 9029000000000000003, NULL, DATE_SUB(NOW(), INTERVAL 30 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9036000000000000003, 'RC20260930030813M4DP', '2026 中秋预热兑换码', 'R7MVXC9DH2KF', 9034000000000000001, '新客立减 20 元券', 'UNUSED', NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 30 DAY), DATE_ADD(CURDATE(), INTERVAL 60 DAY), 9029000000000000003, NULL, DATE_SUB(NOW(), INTERVAL 30 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9036000000000000004, 'RC20260930030813M4DP', '2026 中秋预热兑换码', 'W2JFT6Y9BN3D', 9034000000000000001, '新客立减 20 元券', 'UNUSED', NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 30 DAY), DATE_ADD(CURDATE(), INTERVAL 60 DAY), 9029000000000000003, NULL, DATE_SUB(NOW(), INTERVAL 30 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9036000000000000005, 'RC20260930030813M4DP', '2026 中秋预热兑换码', 'H5QKX8M3TV7P', 9034000000000000001, '新客立减 20 元券', 'UNUSED', NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 30 DAY), DATE_ADD(CURDATE(), INTERVAL 60 DAY), 9029000000000000003, NULL, DATE_SUB(NOW(), INTERVAL 30 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9036000000000000006, 'RC20260930030813M4DP', '2026 中秋预热兑换码', 'N4ZQD2LW6JYC', 9034000000000000001, '新客立减 20 元券', 'UNUSED', NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 30 DAY), DATE_ADD(CURDATE(), INTERVAL 60 DAY), 9029000000000000003, NULL, DATE_SUB(NOW(), INTERVAL 30 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9036000000000000007, 'RC20260930030813M4DP', '2026 中秋预热兑换码', 'XB7GSW4KQ2RM', 9034000000000000001, '新客立减 20 元券', 'VOIDED', NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 30 DAY), DATE_ADD(CURDATE(), INTERVAL 60 DAY), 9029000000000000001, '疑似外泄，人工作废（MKT-09）', DATE_SUB(NOW(), INTERVAL 30 DAY), NOW(), 9029000000000000003, 9029000000000000001, 0, 0),
(9036000000000000008, 'RC20260930030813M4DP', '2026 中秋预热兑换码', 'T9DCW6YH3FJL', 9034000000000000001, '新客立减 20 元券', 'UNUSED', NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 30 DAY), DATE_ADD(CURDATE(), INTERVAL 60 DAY), 9029000000000000003, NULL, DATE_SUB(NOW(), INTERVAL 30 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9036000000000000009, 'RC20261026091500K7QX', '冬日漫展早鸟兑换码', 'K7QXP4M8RB2N', 9034000000000000002, '夏日漫展满 500 减 50', 'UNUSED', NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 15 DAY), DATE_ADD(CURDATE(), INTERVAL 30 DAY), 9029000000000000003, '仅限夏日漫展核销', DATE_SUB(NOW(), INTERVAL 15 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9036000000000000010, 'RC20261026091500K7QX', '冬日漫展早鸟兑换码', 'V3JHS6QD9WCT', 9034000000000000002, '夏日漫展满 500 减 50', 'UNUSED', NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 15 DAY), DATE_ADD(CURDATE(), INTERVAL 30 DAY), 9029000000000000003, NULL, DATE_SUB(NOW(), INTERVAL 15 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9036000000000000011, 'RC20261026091500K7QX', '冬日漫展早鸟兑换码', 'B8NRT5K2XYG7', 9034000000000000002, '夏日漫展满 500 减 50', 'UNUSED', NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 15 DAY), DATE_ADD(CURDATE(), INTERVAL 30 DAY), 9029000000000000003, NULL, DATE_SUB(NOW(), INTERVAL 15 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9036000000000000012, 'RC20261026091500K7QX', '冬日漫展早鸟兑换码', 'M4XGW9F3QD7Z', 9034000000000000003, '春日樱见 8.5 折券', 'UNUSED', NULL, NULL, NULL, DATE_SUB(NOW(), INTERVAL 15 DAY), DATE_ADD(CURDATE(), INTERVAL 45 DAY), 9029000000000000003, NULL, DATE_SUB(NOW(), INTERVAL 15 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0);


-- =====================================================================
-- 十五、内容管理（notice / cms_config / banner 补充；字典见下方说明，已移交 V3）
-- =====================================================================
INSERT IGNORE INTO `notice` (
  `id`, `title`, `notice_type`, `content`, `event_id`, `start_time`, `end_time`,
  `is_top`, `sort`, `status`, `publish_time`, `publisher_id`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9037000000000000001, '【置顶】系统维护通知：10 月 20 日 02:00-04:00 暂停服务', 'SITE',
 '<p>为进行数据库升级，期间小程序与管理端将暂停服务，请提前完成购票与核销。</p>',
 NULL, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(CURDATE(), INTERVAL 7 DAY), 1, 1, 'PUBLISHED', DATE_SUB(NOW(), INTERVAL 1 DAY), 1,
 '全站公告',
 DATE_SUB(NOW(), INTERVAL 2 DAY), NOW(), 1, 1, 0, 0),
(9037000000000000002, '春日樱见·志愿者招募进行中', 'EVENT',
 '<p>现场志愿者招募已开放，名额 80 人，通过审核后颁发电子凭证并兑换周边礼包。</p>',
 9001000000000000011, DATE_SUB(NOW(), INTERVAL 10 DAY), DATE_ADD(CURDATE(), INTERVAL 55 DAY), 0, 10, 'PUBLISHED', DATE_SUB(NOW(), INTERVAL 10 DAY), 9029000000000000001,
 '活动公告',
 DATE_SUB(NOW(), INTERVAL 10 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9037000000000000003, '夏日漫展·首日排队时间较长说明', 'EVENT',
 '<p>首日 09:00-10:00 为入场高峰，建议错峰到场。现场将增派引导人力。</p>',
 9001000000000000001, DATE_SUB(NOW(), INTERVAL 8 DAY), NULL, 0, 20, 'PUBLISHED', DATE_SUB(NOW(), INTERVAL 8 DAY), 9029000000000000001,
 '活动公告',
 DATE_SUB(NOW(), INTERVAL 8 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9037000000000000004, '国风动漫嘉年华·摊位报名即将截止', 'EVENT',
 '<p>摊位 / 社团展位报名将于本月 25 日 20:00 截止，请及时提交资质材料。</p>',
 9001000000000000012, DATE_SUB(NOW(), INTERVAL 5 DAY), DATE_ADD(CURDATE(), INTERVAL 14 DAY), 1, 5, 'PUBLISHED', DATE_SUB(NOW(), INTERVAL 5 DAY), 9029000000000000001,
 '活动公告',
 DATE_SUB(NOW(), INTERVAL 5 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9037000000000000005, '【首页弹窗】新用户首次购票立减 20 元', 'HOME',
 '<p>点击领取「新客立减 20 元券」，全活动通用无门槛，有效期 60 天。</p>',
 NULL, DATE_SUB(NOW(), INTERVAL 3 DAY), DATE_ADD(CURDATE(), INTERVAL 60 DAY), 0, 1, 'PUBLISHED', DATE_SUB(NOW(), INTERVAL 3 DAY), 9029000000000000003,
 '首页弹窗公告',
 DATE_SUB(NOW(), INTERVAL 3 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0),
(9037000000000000006, '春季活动排期预告（草稿）', 'SITE',
 '<p>拟于下月上线春季系列活动，具体排期待定。</p>',
 NULL, NULL, NULL, 0, 99, 'DRAFT', NULL, NULL,
 '草稿态，不应出现在任何端',
 DATE_SUB(NOW(), INTERVAL 1 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0);


-- 协议 / 客服 / 页面配置：C 端 GET /api/cms/config 只下发白名单分组
--   AGREEMENT / CUSTOMER_SERVICE / PAGE / ANNOUNCEMENT
--   ⇒ 故意放一条 PAY 分组的假配置（9039000000000000011），验证「不下发」
INSERT IGNORE INTO `cms_config` (
  `id`, `config_key`, `config_name`, `config_group`, `content`, `content_type`,
  `version_no`, `effective_time`, `status`, `remark`,
  `created_at`, `updated_at`, `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9039000000000000001, 'agreement.user', '用户服务协议', 'AGREEMENT',
 '{"url":"https://www.manzhan.example.com/agreement/user.html","version":"3.2"}', 'JSON', '3.2', '2026-06-01 00:00:00', 'ENABLED',
 '已在生效期内，C 端协议页可正常获取',
 DATE_SUB(NOW(), INTERVAL 120 DAY), NOW(), 1, 1, 0, 0),
(9039000000000000002, 'agreement.privacy', '隐私政策', 'AGREEMENT',
 '{"url":"https://www.manzhan.example.com/agreement/privacy.html","version":"3.2"}', 'JSON', '3.2', '2026-06-01 00:00:00', 'ENABLED', NULL,
 DATE_SUB(NOW(), INTERVAL 120 DAY), NOW(), 1, 1, 0, 0),
(9039000000000000003, 'agreement.refund', '退票规则', 'AGREEMENT',
 '<h3>退票规则</h3><p>1. 开演前 7 天以上不予退款；</p><p>2. 开演前 7 天内按票面价全额退款；</p><p>3. 部分退款按张数计算，退款成功后对应票券自动作废。</p>',
 'RICH_TEXT', '2.1', '2026-06-01 00:00:00', 'ENABLED', '富文本协议示例',
 DATE_SUB(NOW(), INTERVAL 120 DAY), NOW(), 1, 1, 0, 0),
(9039000000000000004, 'service.wechatCsrUrl', '企业微信客服链接', 'CUSTOMER_SERVICE',
 'https://work.weixin.qq.com/kfid/kfctest0001', 'TEXT', NULL, NULL, 'ENABLED', NULL,
 DATE_SUB(NOW(), INTERVAL 90 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9039000000000000005, 'service.servicePhone', '客服电话', 'CUSTOMER_SERVICE',
 '400-000-0000（演示号码，请勿拨打）', 'TEXT', NULL, NULL, 'ENABLED', NULL,
 DATE_SUB(NOW(), INTERVAL 90 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9039000000000000006, 'service.serviceHours', '客服工作时间', 'CUSTOMER_SERVICE',
 '每日 10:00 - 22:00（法定节假日不休）', 'TEXT', NULL, NULL, 'ENABLED', NULL,
 DATE_SUB(NOW(), INTERVAL 90 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9039000000000000007, 'page.homeNotice', '首页公告位', 'PAGE',
 '{"noticeId":"9037000000000000005","popup":true}', 'JSON', NULL, NULL, 'ENABLED', NULL,
 DATE_SUB(NOW(), INTERVAL 30 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9039000000000000008, 'page.aboutUs', '关于我们', 'PAGE',
 '<p>漫展票务平台是一个用于漫展门票预售、实名核销与现场服务的演示系统。</p>', 'RICH_TEXT', NULL, NULL, 'ENABLED', NULL,
 DATE_SUB(NOW(), INTERVAL 30 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9039000000000000009, 'page.faq', '常见问题', 'PAGE',
 '[{"q":"购票后可以改名吗？","a":"开演前 7 天可在订单详情自助换绑实名；开演前 7 天内需联系客服处理。"},{"q":"VIP 票可以每天入场吗？","a":"可以。VIP 票每日限入场一次，入场次数以票面标注为准。"},{"q":"退款多久到账？","a":"审核通过后 1-3 个工作日原路退回。"}]',
 'JSON', NULL, NULL, 'ENABLED', 'JSON 数组内容类型示例',
 DATE_SUB(NOW(), INTERVAL 30 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9039000000000000010, 'announcement.global', '全局公告兜底文案', 'ANNOUNCEMENT',
 '系统维护期间暂停服务，请稍后再试。', 'TEXT', NULL, NULL, 'ENABLED', NULL,
 DATE_SUB(NOW(), INTERVAL 30 DAY), NOW(), 9029000000000000001, 9029000000000000001, 0, 0),
(9039000000000000011, 'pay.demoNotForProduction', '支付配置（演示占位，不应下发到 C 端）', 'PAY',
 '{"merchantId":"DEMO-NOT-REAL","apiKey":"SHOULD-NOT-LEAK"}', 'JSON', NULL, NULL, 'ENABLED',
 'PAY 分组不在 C 端下发白名单内，用于验证「配置不会泄漏到小程序」',
 DATE_SUB(NOW(), INTERVAL 30 DAY), NOW(), 9029000000000000003, 9029000000000000003, 0, 0);


-- 字典：全部 64 组已由 manzhan-common/src/main/resources/db/migration/V1__baseline.sql 种入
--   （2026-10-13 字典实装）。本文件**不再种字典**。
--
--   此前这里另种了 5 组（order_status / ticket_status / refund_status / event_status /
--   signup_status，id 段 9040/9041），注释自承「便于管理端字典管理页有数据」——那是为了让
--   页面不空而种，不是为了被消费，于是与 V3 的正式种子形成了两份来源，且已实测到文案漂移：
--       refund_apply.status.APPROVED  本文件「复核通过」 vs 当时的 status-map「已通过」
--   两份来源里失败的是「更早写入的那份」不可见 —— 静默、不报错、只在用户眼前发生。
--   故删除。demo 档位的字典数据现在与生产同源（都来自 V3）。


SET FOREIGN_KEY_CHECKS = 1;


-- =====================================================================
-- 十六、核对（导入后请逐条确认）
-- =====================================================================
SELECT '① 活动' AS `项目`, status, COUNT(*) AS `数量` FROM `event` WHERE deleted = 0 GROUP BY status ORDER BY status;
SELECT '② 场次' AS `项目`, checkin_rule, status, COUNT(*) AS `数量` FROM `event_session` WHERE deleted = 0 GROUP BY checkin_rule, status ORDER BY checkin_rule, status;
SELECT '③ 票种' AS `项目`, status, COUNT(*) AS `数量` FROM `ticket_type` WHERE deleted = 0 GROUP BY status ORDER BY status;
SELECT '④ 订单' AS `项目`, status, COUNT(*) AS `数量` FROM `order` WHERE deleted = 0 GROUP BY status ORDER BY status;
SELECT '⑤ 票券' AS `项目`, status, COUNT(*) AS `数量` FROM `ticket` WHERE deleted = 0 GROUP BY status ORDER BY status;
SELECT '⑥ 退款单' AS `项目`, status, COUNT(*) AS `数量` FROM `refund_apply` WHERE deleted = 0 GROUP BY status ORDER BY status;
SELECT '⑦ 通行证申请' AS `项目`, audit_status, COUNT(*) AS `数量` FROM `pass_apply` WHERE deleted = 0 GROUP BY audit_status ORDER BY audit_status;
SELECT '⑧ 通行证' AS `项目`, type, status, COUNT(*) AS `数量` FROM `pass` WHERE deleted = 0 GROUP BY type, status ORDER BY type, status;
SELECT '⑨ 转让单' AS `项目`, status, COUNT(*) AS `数量` FROM `transfer_record` WHERE deleted = 0 GROUP BY status ORDER BY status;
SELECT '⑩ 报名项目' AS `项目`, status, COUNT(*) AS `数量` FROM `signup_item` WHERE deleted = 0 GROUP BY status ORDER BY status;
SELECT '⑪ 报名记录' AS `项目`, status, COUNT(*) AS `数量` FROM `signup_record` WHERE deleted = 0 GROUP BY status ORDER BY status;
SELECT '⑫ 留言' AS `项目`, intercept_type, status, COUNT(*) AS `数量` FROM `message` WHERE deleted = 0 GROUP BY intercept_type, status ORDER BY intercept_type, status;
SELECT '⑬ 举报' AS `项目`, status, COUNT(*) AS `数量` FROM `message_report` WHERE deleted = 0 GROUP BY status ORDER BY status;
SELECT '⑭ 券发放' AS `项目`, status, COUNT(*) AS `数量` FROM `coupon_grant` WHERE deleted = 0 GROUP BY status ORDER BY status;
SELECT '⑮ 兑换码' AS `项目`, status, COUNT(*) AS `数量` FROM `redeem_code` WHERE deleted = 0 GROUP BY status ORDER BY status;
SELECT '⑯ 导出任务' AS `项目`, status, COUNT(*) AS `数量` FROM `export_task` GROUP BY status ORDER BY status;
SELECT '⑰ 核销记录（含撤销）' AS `项目`, verify_method, verify_channel, is_revoked, COUNT(*) AS `数量`
  FROM `verify_record` GROUP BY verify_method, verify_channel, is_revoked ORDER BY verify_method, is_revoked;

-- ⛔ 一致性断言：以下查询必须全部返回 0 行，否则说明数据有矛盾
-- a) 一证一票唯一性被破坏（dedup_key 生效中的票出现重复）
SELECT '✗ dedup 冲突' AS `断言`, dedup_key, COUNT(*) AS `数量`
  FROM `ticket` WHERE deleted = 0 AND dedup_key IS NOT NULL
  GROUP BY dedup_key HAVING COUNT(*) > 1;
-- b) 已出票但订单 ticket_count 为 0
SELECT '✗ 出票数不一致' AS `断言`, o.order_no, o.ticket_count AS `订单票数`, COUNT(t.id) AS `实际票数`
  FROM `order` o JOIN `ticket` t ON t.order_id = o.id AND t.deleted = 0
  WHERE o.deleted = 0 GROUP BY o.id, o.order_no, o.ticket_count HAVING COUNT(t.id) <> o.ticket_count;
-- c) 金额不平：pay_amount ≠ total_amount - discount_amount
SELECT '✗ 金额不平' AS `断言`, order_no, total_amount, discount_amount, pay_amount
  FROM `order` WHERE deleted = 0 AND pay_amount <> total_amount - discount_amount;
-- d) 已支付但 paid_amount 为 0，或未支付却 paid_amount > 0
SELECT '✗ 实付金额异常' AS `断言`, order_no, status, pay_amount, paid_amount FROM `order`
  WHERE deleted = 0
    AND ((status IN ('PAID','COMPLETED','REFUNDED','REFUND_APPLYING') AND paid_amount <> pay_amount)
      OR (status IN ('PENDING_PAY','CLOSED') AND paid_amount <> 0));
-- e) 已退款金额超过实付
SELECT '✗ 退款超额' AS `断言`, order_no, paid_amount, refunded_amount FROM `order`
  WHERE deleted = 0 AND refunded_amount > paid_amount;
-- f) 已用次数与未撤销核销记录数不一致
SELECT '✗ 核销次数不一致' AS `断言`, t.ticket_no, t.used_count, COUNT(v.id) AS `核销记录数`
  FROM `ticket` t JOIN `verify_record` v ON v.ticket_id = t.id AND v.is_revoked = 0
  WHERE t.deleted = 0 GROUP BY t.id, t.ticket_no, t.used_count HAVING COUNT(v.id) <> t.used_count;
-- g) 报名项目 approved_count 与实际通过数不一致
SELECT '✗ 通过数不一致' AS `断言`, s.name, s.approved_count, COUNT(r.id) AS `实际通过数`
  FROM `signup_item` s LEFT JOIN `signup_record` r ON r.signup_item_id = s.id AND r.status = 'APPROVED' AND r.deleted = 0
  WHERE s.deleted = 0 GROUP BY s.id, s.name, s.approved_count HAVING s.approved_count <> COUNT(r.id);
-- h) 券的 issued_count / used_count 与发放记录不一致
SELECT '✗ 券计数不一致' AS `断言`, c.coupon_name, c.total_count, c.issued_count, c.used_count,
       COUNT(g.id) AS `实际发放`, SUM(g.status = 'USED') AS `实际使用`
  FROM `coupon` c LEFT JOIN `coupon_grant` g ON g.coupon_id = c.id AND g.deleted = 0
  WHERE c.deleted = 0 GROUP BY c.id, c.coupon_name, c.total_count, c.issued_count, c.used_count
  HAVING c.issued_count <> COUNT(g.id) OR c.used_count <> COALESCE(SUM(g.status = 'USED'), 0);
-- i) 同一活动出现多条置顶留言（uk_message_top 的语义校验）
SELECT '✗ 置顶冲突' AS `断言`, event_id, COUNT(*) AS `置顶数` FROM `message`
  WHERE deleted = 0 AND is_top = 1 GROUP BY event_id HAVING COUNT(*) > 1;
-- j) 同一活动出现重复实体通行证编号
SELECT '✗ 实体证冲突' AS `断言`, event_id, physical_pass_no, COUNT(*) AS `数量` FROM `pass`
  WHERE deleted = 0 AND physical_pass_no IS NOT NULL
  GROUP BY event_id, physical_pass_no HAVING COUNT(*) > 1;
-- k) 二维码签名串仍是占位值（说明上面的 UPDATE 没生效）
SELECT '✗ 签名未写入' AS `断言`, ticket_no, qr_token FROM `ticket`
  WHERE deleted = 0 AND qr_token LIKE 'MZ-DEMO-QR-%';
-- l) 二维码签名串超长（VARCHAR(128) 会被截断导致验签失败）
SELECT '✗ 签名超长' AS `断言`, ticket_no, CHAR_LENGTH(qr_token) AS `长度` FROM `ticket`
  WHERE deleted = 0 AND CHAR_LENGTH(qr_token) > 128;
-- m) 通行证签名串仍是占位值
SELECT '✗ 通行证签名未写入' AS `断言`, pass_no, qr_token FROM `pass`
  WHERE deleted = 0 AND qr_token LIKE 'MZ-DEMO-PASS-%';
-- n) 发放流水号重复（grant_no VARCHAR(64) 过长会被静默截断成同一个值）
SELECT '✗ 发放流水号重复' AS `断言`, grant_no, COUNT(*) AS `数量` FROM `coupon_grant`
  WHERE deleted = 0 GROUP BY grant_no HAVING COUNT(*) > 1;
-- o) 订单 item_count 与明细 quantity 之和不一致
SELECT '✗ 明细数量不一致' AS `断言`, o.order_no, o.item_count, SUM(i.quantity) AS `明细合计`
  FROM `order` o JOIN `order_item` i ON i.order_id = o.id AND i.deleted = 0
  WHERE o.deleted = 0 GROUP BY o.id, o.order_no, o.item_count HAVING SUM(i.quantity) <> o.item_count;
-- p) ⚠ 以下几条**预期有命中**，不属于错误：
--    往届活动的票券 expire_time 已过期（USED / 已撤销后回到 UNUSED 的那张），
--    现场扫码核销会被正确拒绝，属于业务预期而非数据矛盾。


-- =====================================================================
-- 第二部分 · 运营/核销员账号（原 create-operator-verifier.sql）
-- =====================================================================

-- ============================================================
-- 新增运营账号 + 核销员账号（开发库 manzhan_ticket）
-- 用途：手机端联调 / 现场核销测试。
-- 密码规则：后端 AdminAuthService 校验 ^(?=.*[A-Za-z])(?=.*\d).{8,}$
--           哈希：BCrypt strength=10（与 V1 种子 / 后端一致，$2a$ 前缀）。
-- 说明：
--   - 初始密码仅为首次登录占位，need_change_pwd=1 强制登录后立即改密。
--   - 角色取自 V1 种子：OPERATOR=1002、VERIFIER=1005。
--   - 仅插入一次；重复执行会因主键/username 唯一约束报错（预期行为）。
-- ============================================================

-- ---------- 1. 运营账号（OPERATOR）----------
INSERT INTO `admin_user`
  (`id`, `username`, `password`, `nickname`, `real_name`, `status`, `is_super`,
   `need_change_pwd`, `remark`, `created_by`, `updated_by`)
VALUES
  (2, 'operator', '$2a$10$18KnuVfx9kBNoQoc1BWu0.9CTYQj6KdcbZgOF8g73POXTosIW6Kki',
   '运营', NULL, 'ENABLED', 0, 1, '运营账号（OPERATOR），手机联调用', 1, 1);

INSERT INTO `admin_user_role` (`id`, `admin_user_id`, `role_id`, `created_by`)
VALUES (2002, 2, 1002, 1);

-- ---------- 2. 核销员账号（VERIFIER）----------
INSERT INTO `admin_user`
  (`id`, `username`, `password`, `nickname`, `real_name`, `status`, `is_super`,
   `need_change_pwd`, `remark`, `created_by`, `updated_by`)
VALUES
  (3, 'verifier', '$2a$10$/.C9zNtkp6rJ6//eBlA1N.OndMiFTVILtUhkOh7DvH3eJHPLMsCLe',
   '核销员', NULL, 'ENABLED', 0, 1, '核销员账号（VERIFIER），手机现场核销用', 1, 1);

INSERT INTO `admin_user_role` (`id`, `admin_user_id`, `role_id`, `created_by`)
VALUES (3005, 3, 1005, 1);

-- ---------- 校验 ----------
-- SELECT id, username, nickname, status, need_change_pwd FROM admin_user WHERE id IN (2, 3);
-- SELECT aur.admin_user_id, ar.role_code, ar.role_name
--   FROM admin_user_role aur JOIN admin_role ar ON ar.id = aur.role_id
--  WHERE aur.admin_user_id IN (2, 3);


-- =====================================================================
-- 第三部分 · CMS 验证用临时数据（原 cms-verify-seed.sql）
-- 用途：验证 API-C-114/115 的四类过滤行为；验证后必须执行文末 DELETE 清理。
-- =====================================================================

-- ============================================================
-- CmsController 启动验证用临时数据（开发库 manzhan_ticket）
-- 用途：验证 API-C-114/115 的四类过滤行为
--   A. 白名单分组返回 / 非白名单分组拦截
--   B. status=DISABLED 不下发
--   C. JSON 型 content 解析为对象
--   D. 协议 effective_time 未来生效不下发
-- 纪律：验证后必须 DELETE 清理（见文件末尾）
-- ============================================================
DELETE FROM cms_config WHERE id >= 9000000000000000001 AND id <= 9000000000000000009;

INSERT INTO cms_config (id, config_key, config_name, config_group, content, content_type, version_no, effective_time, status, created_at, updated_at, version, deleted) VALUES
-- A1. CUSTOMER_SERVICE 组：应返回（TEXT）
(9000000000000000001, 'service.wechatCsrUrl', '企微客服链接', 'CUSTOMER_SERVICE', 'https://work.weixin.qq.com/kfid/kfctest0001', 'TEXT', NULL, NULL, 'ENABLED', NOW(), NOW(), 0, 0),
(9000000000000000002, 'service.servicePhone', '客服电话', 'CUSTOMER_SERVICE', '400-000-0000', 'TEXT', NULL, NULL, 'ENABLED', NOW(), NOW(), 0, 0),
(9000000000000000003, 'service.officialAccountQrUrl', '公众号二维码', 'CUSTOMER_SERVICE', 'https://cdn.example.com/oa-qr.png', 'TEXT', NULL, NULL, 'ENABLED', NOW(), NOW(), 0, 0),
-- B. 同组但 DISABLED：不应返回
(9000000000000000004, 'service.disabledItem', '已停用项', 'CUSTOMER_SERVICE', 'SHOULD-NOT-APPEAR', 'TEXT', NULL, NULL, 'DISABLED', NOW(), NOW(), 0, 0),
-- A2. 非白名单分组：不应返回（PAY 含疑似敏感项）
(9000000000000000005, 'pay.merchantId', '商户号', 'PAY', 'SHOULD-NOT-LEAK', 'TEXT', NULL, NULL, 'ENABLED', NOW(), NOW(), 0, 0),
(9000000000000000006, 'audit.rulesDemo', '审核规则', 'AUDIT', '{"defaultAction":"REJECT"}', 'JSON', NULL, NULL, 'ENABLED', NOW(), NOW(), 0, 0),
-- C. PAGE 组 JSON：应解析为对象
(9000000000000000007, 'page.homeBanner', '首页Banner', 'PAGE', '{"url":"https://cdn.example.com/b.png","sort":1}', 'JSON', NULL, NULL, 'ENABLED', NOW(), NOW(), 0, 0),
-- D1. 协议已生效：应返回，URL 从 JSON 的 url 字段提取
(9000000000000000008, 'agreement.user', '用户协议', 'AGREEMENT', '{"url":"https://www.manzhan.example.com/agreement/user.html"}', 'JSON', '1.0.0', '2026-01-01 00:00:00', 'ENABLED', NOW(), NOW(), 0, 0),
-- D2. 协议未来生效：不应返回
(9000000000000000009, 'agreement.privacy', '隐私政策', 'AGREEMENT', '{"url":"https://future.invalid/privacy.html"}', 'JSON', '2.0.0', '2099-01-01 00:00:00', 'ENABLED', NOW(), NOW(), 0, 0);
