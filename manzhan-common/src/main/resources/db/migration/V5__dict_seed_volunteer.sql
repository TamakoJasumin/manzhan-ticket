-- =====================================================================
-- V5：字典补种 —— V2 志愿者模块引入的 3 组枚举
-- =====================================================================
-- 起因（2026-10-13 字典实装的第二批盘查）：
--   V2__volunteer.sql（2026-10-13）新增 volunteer_profile / volunteer_attendance
--   两张表、并给 signup_item 加了 category 列，但 DATA-MODEL §6 的枚举字典表
--   **没有跟着更新** —— 它停在 V11 时代的 64 组。于是这 3 个列在库里没有任何字典，
--   管理端只能各自硬编码，等于「字典全局可用」名不副实。
--
--   ⚠️ 为什么不是改 V4__dict_seed.sql：V4 已提交推送，Flyway 会校验已执行迁移的
--   checksum，改历史迁移会让所有跑过 V4 的库直接启动失败。补种一律走新迁移。
--
-- 字典组由 64 → 67，取值由 231 → 236。
-- =====================================================================

INSERT IGNORE INTO `dict_type`
(`id`, `dict_code`, `dict_name`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9050000000000000065, 'volunteer_profile_status',   '志愿者档案状态',      1, 'ENABLED', '适用 volunteer_profile.status（V2 志愿者模块引入）',                          NULL, NULL, 0, 0),
(9050000000000000066, 'volunteer_attendance_source', '志愿者出勤来源',      1, 'ENABLED', '适用 volunteer_attendance.source（V2 志愿者模块引入）',                       NULL, NULL, 0, 0),
(9050000000000000067, 'signup_item_category',       '报名项类别',          1, 'ENABLED', '适用 signup_item.category（V2 追加列；出勤累计与志愿者建档的判定依据）',    NULL, NULL, 0, 0);


INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
-- ① volunteer_profile.status（2）
--   ⚠️ BLACKLISTED（已拉黑）刻意用 danger：拉黑后禁报名志愿者、停累计、资格失效，
--   购票入场不受影响 —— 是一个**破坏性**状态，不是中性态。
(9051000000000000224, 'volunteer_profile_status',    9050000000000000065, '在册',   'ACTIVE',       1, 'green',  1, 'ENABLED', '正常档案', NULL, NULL, 0, 0),
(9051000000000000225, 'volunteer_profile_status',    9050000000000000065, '已拉黑', 'BLACKLISTED',  2, 'red',    1, 'ENABLED', '禁报名志愿者、停累计、资格失效；购票入场不受影响', NULL, NULL, 0, 0),

-- ② volunteer_attendance.source（2）—— 非状态类，无颜色语义
(9051000000000000226, 'volunteer_attendance_source', 9050000000000000066, 'C 端自助签到',   'CHECKIN_SELF',   1, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000227, 'volunteer_attendance_source', 9050000000000000066, '管理端手工补签', 'CHECKIN_MANUAL', 2, NULL, 1, 'ENABLED', '需填补签备注（SIG-13 同口径）', NULL, NULL, 0, 0),

-- ③ signup_item.category（2）
--   VOLUNTEER 用 gold 与 NORMAL 区分：它是**招募属性标识**（决定是否建档、是否累计出勤），
--   不是状态也不是错误，用 success/danger 都会误导。
(9051000000000000228, 'signup_item_category',        9050000000000000067, '普通',     'NORMAL',    1, 'arcoblue', 1, 'ENABLED', '普通报名项', NULL, NULL, 0, 0),
(9051000000000000229, 'signup_item_category',        9050000000000000067, '志愿者招募', 'VOLUNTEER', 2, 'gold',     1, 'ENABLED', '出勤累计与志愿者建档的判定依据', NULL, NULL, 0, 0);