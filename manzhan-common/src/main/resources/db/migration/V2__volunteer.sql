-- =====================================================================
-- V2__volunteer.sql —— 志愿者档案系统（2026-10-13）
-- =====================================================================
-- 业务裁决（用户逐条冻结，详见 BUSINESS-RULES.md BR-VOL-001~007）：
--   1. 志愿者从 STAFF 拆分为独立 pass.type = VOLUNTEER（七值 → 八值），
--      STAFF 只留给工作人员；
--   2. 志愿者档案为全局实体（挂主办方、不绑活动），一人一档；
--      每场活动再走「报名 + 排班」；
--   3. 等级制：0–2 次有效出勤 = 新志愿者 / ≥3 次 = 老志愿者，不设更高档；
--      等级只影响报名优先级排序与老志愿者免审快速通道，无荣誉展示；
--   4. 有效出勤 = 报名审核通过（signup_record.status = APPROVED）
--      且 现场签到成功，落独立流水表（uk signup_record_id 幂等）；
--   5. 累计满 3 次且无违规 → 系统自动点亮「专属资格」标识（recalc 驱动）；
--   6. 资格不失效、不降级；每次入场仍须逐届申请志愿者通行证
--      （pass_apply 审核 → 发放单届 pass，valid_end = event.end_time，
--      不突破 pass.event_id NOT NULL 与 BR-PASS-007 两条既有裁决）；
--   7. 拉黑 = 志愿者档案整体 BLACKLISTED：禁再报名志愿者、停累计、
--      资格失效；不触达 pass / order / ticket，购票入场完全不受影响。
-- =====================================================================

-- ---------- 41. volunteer_profile（志愿者档案，全局实体一人一档）----------
-- 等级不落列：level 由 attendance_count 派生（<3 新 / >=3 老），
-- 阈值走参数 volunteer.elite_threshold（默认 3），改参数不迁移。
CREATE TABLE `volunteer_profile` (
  `id`                    BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `user_id`               BIGINT UNSIGNED NOT NULL COMMENT '档案主人 user.id（一人一档，全局唯一）',
  `realname_id`           BIGINT UNSIGNED NOT NULL COMMENT '建档实名 realname.id（取志愿者报名实名的快照来源）',
  `realname_mask`         VARCHAR(64)     NOT NULL COMMENT '姓名脱敏快照',
  `attendance_count`      INT             NOT NULL DEFAULT 0 COMMENT '累计有效出勤次数（缓存，由 volunteer_attendance 流水驱动）',
  `violation_count`       INT             NOT NULL DEFAULT 0 COMMENT '违规次数（管理端手工记违规累加）',
  `exclusive_qualified`   TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '专属资格标识：0 未点亮 / 1 已点亮（满 3 次且无违规且在册时系统自动置 1，记违规/拉黑自动熄灭，解除后重算恢复）',
  `status`                VARCHAR(16)     NOT NULL DEFAULT 'ACTIVE' COMMENT '档案状态：ACTIVE 在册 / BLACKLISTED 已拉黑（拉黑后禁报名志愿者、停累计、资格失效；购票入场不受影响）',
  `blacklist_reason`      VARCHAR(255)    DEFAULT NULL COMMENT '拉黑原因（拉黑时必填）',
  `blacklisted_at`        DATETIME        DEFAULT NULL COMMENT '拉黑时间',
  `first_attendance_time` DATETIME        DEFAULT NULL COMMENT '首次有效出勤时间',
  `last_attendance_time`  DATETIME        DEFAULT NULL COMMENT '最近有效出勤时间',
  `remark`                VARCHAR(255)    DEFAULT NULL COMMENT '备注',
  `created_at`            DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（建档挂点：志愿者报名项审核通过）',
  `updated_at`            DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`            BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人（管理端审核动作触发建档时为 admin_user.id）',
  `updated_by`            BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人（管理端为 admin_user.id）',
  `version`               BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`               TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除（拉黑不删档，仅切 status）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_volunteer_profile_user` (`user_id`),
  KEY `idx_vp_status` (`status`, `exclusive_qualified`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '志愿者档案（全局实体一人一档，不绑活动；等级由出勤派生）';
-- 逻辑外键: volunteer_profile.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: volunteer_profile.realname_id -> realname.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 42. volunteer_attendance（有效出勤流水，仅追加，不启用逻辑删除）----------
-- 有效出勤口径（BR-VOL-003）：报名审核通过（APPROVED）且现场签到成功；
-- 写入挂点 = 两个签到事务尾部（C 端自助签到 + 管理端手工补签），
-- 且 signup_item.category = VOLUNTEER 才记。
CREATE TABLE `volunteer_attendance` (
  `id`               BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `signup_record_id` BIGINT UNSIGNED NOT NULL COMMENT '报名记录 signup_record.id（幂等锚点，一次报名至多记一次出勤）',
  `user_id`          BIGINT UNSIGNED NOT NULL COMMENT '志愿者 user.id',
  `event_id`         BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id',
  `signup_item_id`   BIGINT UNSIGNED NOT NULL COMMENT '报名项目 signup_item.id（category = VOLUNTEER）',
  `attended_at`      DATETIME        NOT NULL COMMENT '签到成功时刻',
  `source`           VARCHAR(16)     NOT NULL COMMENT '出勤来源：CHECKIN_SELF C 端自助签到 / CHECKIN_MANUAL 管理端手工补签',
  `created_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（本表不启用逻辑删除，仅追加）',
  `created_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人（C 端自助签到为本人 user.id / 管理端补签为 admin_user.id）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_volunteer_attendance_record` (`signup_record_id`),
  KEY `idx_va_user` (`user_id`, `attended_at`),
  KEY `idx_va_event` (`event_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '志愿者有效出勤流水（仅追加；重复签到由 uk 幂等去重）';
-- 逻辑外键: volunteer_attendance.signup_record_id -> signup_record.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: volunteer_attendance.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: volunteer_attendance.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: volunteer_attendance.signup_item_id -> signup_item.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- signup_item 加列：category（识别志愿者招募项目）----------
-- 项目名称是自由文本（如「志愿者招募」），不可作为判定依据；
-- 签到钩子与建档挂点一律按本列判定。
ALTER TABLE `signup_item`
  ADD COLUMN `category` VARCHAR(16) NOT NULL DEFAULT 'NORMAL'
    COMMENT '报名项类别：NORMAL 普通 / VOLUNTEER 志愿者招募（出勤累计与志愿者建档的判定依据） AFTER `name`',
  ADD KEY `idx_si_category` (`event_id`, `category`);


-- ---------- pass 域列注释对齐（纯注释变更，无结构变更）----------
-- pass.type：七值 → 八值（新增 VOLUNTEER）；STAFF 文案收窄为「工作人员」。
-- pass_apply.pass_type：两值 → 三值（志愿者走 C 端申请，BR-VOL-006）。
ALTER TABLE `pass`
  MODIFY COLUMN `type` VARCHAR(32) NOT NULL
    COMMENT '通行证类型（八值）：COSER_FREE COSER 自由行 / OFFICIAL_PHOTOGRAPHER 官方摄影师 / STAFF 工作人员 / VOLUNTEER 志愿者 / EXHIBITOR 摊位摊主与参展商 / PARTNER 合作伙伴 / GUEST 嘉宾 / PRESS 媒体。八类一律免门票';

ALTER TABLE `pass_apply`
  MODIFY COLUMN `pass_type` VARCHAR(32) NOT NULL
    COMMENT '申请类型（三值，仅可申请类型）：COSER_FREE COSER 自由行 / OFFICIAL_PHOTOGRAPHER 官方摄影师 / VOLUNTEER 志愿者。三者走 C 端申请 + 管理端审核；其余五类（STAFF 工作人员 / EXHIBITOR 摊位摊主与参展商 / PARTNER 合作伙伴 / GUEST 嘉宾 / PRESS 媒体）由主办方直接发放、不产生 pass_apply 记录（BR-PASS-005 / BR-PASS-006）。注意本列口径窄于 pass.type 的八值';


-- ---------- pass_type 字典补 VOLUNTEER（八值对齐）----------
INSERT IGNORE INTO `dict_data` (
  `id`, `dict_code`, `dict_type_id`, `label`, `value`,
  `sort`, `css_class`, `is_system`, `status`, `remark`,
  `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9005000000000000008, 'pass_type', 9004000000000000001, '志愿者凭证', 'VOLUNTEER', 8, NULL, 0, 'ENABLED', 'selfApply=true（C 端档案页逐届申证，管理端审核发放；V2 新增）', NULL, NULL, 0, 0);

UPDATE `dict_type`
SET `remark` = 'pass.type / pass_apply.pass_type 的八值枚举字典（V2 由七值扩展，VOLUNTEER 自 STAFF 拆分）'
WHERE `dict_code` = 'pass_type' AND `deleted` = 0;


-- =====================================================================
-- admin_menu 种子（志愿者模块，仅绑 SUPER_ADMIN，其余角色归属待评审，
-- 与 V9 票券模块 / V11 公共支撑同口径）
-- ⚠️ id 不按 menu_type 分区：V1 实测 BUTTON 最大 2195，但 2201~2235 已被
--    系统管理等的 MENU 行占用 ⇒ 本迁移 BUTTON 从 2236 起、MENU 从 2244 起
-- =====================================================================

-- DIR 2016 志愿者管理
INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2016, 0, '志愿者管理', 'DIR', '/volunteer', NULL, NULL, 'user-group', 16, 1);

-- BUTTON 2236~2243（8 个）
INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  -- 志愿者档案（5）
  (2236, 2016, '志愿者档案列表', 'BUTTON', NULL, NULL, 'adm:volunteer:list',        NULL, 1, 0),
  (2237, 2016, '志愿者档案详情', 'BUTTON', NULL, NULL, 'adm:volunteer:detail',     NULL, 2, 0),
  (2238, 2016, '记违规',         'BUTTON', NULL, NULL, 'adm:volunteer:violate',    NULL, 3, 0),
  (2239, 2016, '拉黑',           'BUTTON', NULL, NULL, 'adm:volunteer:blacklist',  NULL, 4, 0),
  (2240, 2016, '解除拉黑',       'BUTTON', NULL, NULL, 'adm:volunteer:unblacklist',NULL, 5, 0),
  -- 通行证申证审核（3；审核动作一个权限覆盖 approve/return/reject 三态）
  (2241, 2016, '申证列表',       'BUTTON', NULL, NULL, 'adm:pass:apply:list',      NULL, 6, 0),
  (2242, 2016, '申证详情',       'BUTTON', NULL, NULL, 'adm:pass:apply:detail',    NULL, 7, 0),
  (2243, 2016, '申证审核',       'BUTTON', NULL, NULL, 'adm:pass:audit',           NULL, 8, 0);

-- MENU 2244~2245（页面导航）
INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2244, 2016, '志愿者档案',     'MENU', '/volunteer/profile',    NULL, NULL, NULL, 1, 1),
  (2245, 2016, '通行证申证审核', 'MENU', '/volunteer/pass-apply', NULL, NULL, NULL, 2, 1);

-- 仅绑 SUPER_ADMIN（is_super = 1 鉴权直通，但前端菜单树按本映射渲染，故必须插满；
-- admin_role_menu.id 派生规则与 V11 一致：role_id * 100000 + menu_id）
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1001 * 100000 + m.`id`, 1001, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND (m.`id` = 2016 OR m.`id` BETWEEN 2236 AND 2245);


-- =====================================================================
-- 种子数据核对（初始化后执行，期望值）：
--   SELECT menu_type, COUNT(*) FROM admin_menu WHERE deleted = 0 GROUP BY menu_type;
--     → DIR = 16、MENU = 37、BUTTON = 103（V2 增 1 DIR / 2 MENU / 8 BUTTON）
--   SELECT COUNT(*) FROM dict_data WHERE dict_code='pass_type' AND deleted=0; → 8
--   SELECT COUNT(*) FROM volunteer_profile;     → 0（不种个人档案数据）
--   SELECT COUNT(*) FROM volunteer_attendance;  → 0
--   -- 拉黑不触达票务的反向核对（本期无数据，留作后续回归）：
--   -- BLACKLISTED 档案用户的 order / ticket 应照常存在
-- =====================================================================