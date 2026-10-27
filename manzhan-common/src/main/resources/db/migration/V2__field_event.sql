-- =====================================================================
-- V2：现场事件工单（管理看板与现场值班台 V2 · B1）
-- =====================================================================
-- 背景：主办方现场需要「发现问题 → 建单 → 指派 → 追踪 → 确认解决」的闭环，
--       且核销员只能看到与自己相关的事件（不能翻别人的单）。
-- 依据：docs/MANAGEMENT-BOARD-V2-REQUIREMENTS.md §5.2 / §7 / §8
--       docs/MANAGEMENT-BOARD-V2-FEASIBILITY.md §3（数据模型建议）
--
-- 三张表：
--   field_area        入口 / 区域主数据（限流与事件定位都靠它，B2 复用）
--   field_event       工单主表（当前状态）
--   field_event_log   状态与处理轨迹（仅追加）
--
-- 纪律：
--   1. **不建物理外键**（ARCHITECTURE.md §5），只写逻辑外键注释；
--   2. 幂等靠唯一键 `uk_*_idem (operator_admin_id, client_request_id)` ——
--      弱网重试必须能安全重放，且**冲突时返回已存在的那条记录**，不抛 409；
--   3. `client_request_id` 可空（PC 端不需要幂等键；MySQL 唯一键允许多个 NULL）；
--   4. 状态是 6 个，**不含「已升级」** —— 升级是 `escalated` 标记而不是状态，
--      否则「升级后还能不能追加处理记录」会变成没有答案的问题
--      （详见 FEASIBILITY §5.1 的修订建议）；
--   5. 不做 `admin_event_scope`（§2.6 的折中方案推迟）：本期现场事件按
--      「发起人 / 被指派人」强制自见即可满足核销员边界，活动级授权留到出现
--      「一个运营只管某一场」的真实诉求时再做，避免空表先跑。
-- =====================================================================

-- ---------- 1. field_area（入口 / 区域主数据，唯一写入方：管理端） ----------
CREATE TABLE `field_area` (
  `id`         BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `event_id`   BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id',
  `code`       VARCHAR(32)     NOT NULL COMMENT '区域内编码（活动内唯一，如 A1 / EAST_GATE）',
  `name`       VARCHAR(64)     NOT NULL COMMENT '名称（如 A1 入口 / 东侧检票口）',
  `type`       VARCHAR(16)     NOT NULL DEFAULT 'ENTRANCE' COMMENT '类型：ENTRANCE 入口 / AREA 区域',
  `parent_id`  BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '上级区域 field_area.id，0 = 根',
  `sort`       INT             NOT NULL DEFAULT 0 COMMENT '排序',
  `status`     VARCHAR(16)     NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED / DISABLED',
  `created_at` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by` BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by` BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`    BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`    TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_field_area_code` (`event_id`, `code`, `deleted`),
  KEY `idx_field_area_event` (`event_id`, `type`, `sort`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '现场入口 / 区域主数据';
-- 逻辑外键: field_area.event_id -> event.id
-- 逻辑外键: field_area.parent_id -> field_area.id（自引用，0 表示根）


-- ---------- 2. field_event（现场事件工单，唯一写入方：管理端） ----------
-- 状态机（6 态，见 FieldEventService）：
--   PENDING 待分派 → CLAIMED 已认领 → HANDLING 处理中 → PENDING_CONFIRM 待确认 → RESOLVED 已解决
--   任意非终态 → CLOSED 已关闭（必须写 close_reason）
-- `escalated` 是标记不是状态：升级只提升通知优先级，工单仍在原状态继续流转。
CREATE TABLE `field_event` (
  `id`                 BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `event_no`           VARCHAR(32)     NOT NULL COMMENT '工单号（人可读，FE + yyyyMMdd + 6 位），全局唯一',
  `event_id`           BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id',
  `session_id`         BIGINT UNSIGNED DEFAULT NULL COMMENT '场次 event_session.id（可空 = 全场）',
  `area_id`            BIGINT UNSIGNED DEFAULT NULL COMMENT '区域 field_area.id（可空 = 未指定）',
  `area_name`          VARCHAR(64)     DEFAULT NULL COMMENT '区域名快照（区域改名后历史单不变）',
  `type`               VARCHAR(16)     NOT NULL COMMENT '类型：VERIFY 核销 / DEVICE 设备 / QUEUE 排队 / DISPUTE 票务纠纷 / OTHER 其他',
  `severity`           VARCHAR(8)      NOT NULL DEFAULT 'P3' COMMENT '严重级别：P1 人身安全或全场中断 / P2 区域或多用户 / P3 单票或咨询',
  `title`              VARCHAR(120)    NOT NULL COMMENT '一句话描述（列表直接展示）',
  `content`            VARCHAR(1000)   DEFAULT NULL COMMENT '详细描述',
  -- 🔴 存 objectKey（形如 field-event/202610/xxx.jpg），**不是** URL，**不走** COM-01。
  --    现场照片含大面积人脸，属敏感材料：读取必须经 FileStorage#presignedUrl 签发短时效地址
  --    （GET /api/admin/common/file/**，HMAC + TTL + no-store），与 signup 证件材料同一条通道。
  --    /api/public/file/** 是 permitAll 且 ImagePolicy.PUBLIC_BIZ_TYPES 只含 avatar/cover/banner，
  --    把现场照片塞进那条路 = 工单文字受权限保护、照片却谁拿到地址谁能看。
  `photo_urls`         JSON            DEFAULT NULL COMMENT '现场照片 objectKey 数组（非 URL）；读取时签发短时效地址，禁止匿名公开地址',
  `status`             VARCHAR(20)     NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING/CLAIMED/HANDLING/PENDING_CONFIRM/RESOLVED/CLOSED',
  `reporter_admin_id`  BIGINT UNSIGNED NOT NULL COMMENT '发起人 admin_user.id（核销员可发起）',
  `reporter_name`      VARCHAR(64)     NOT NULL COMMENT '发起人姓名快照（人员离职后仍可追溯）',
  `source`             VARCHAR(16)     NOT NULL DEFAULT 'PHONE' COMMENT '来源：PHONE 值班台 / PC 管理端',
  `device_id`          VARCHAR(64)     DEFAULT NULL COMMENT '客户端设备标识（现场定位问题机型用）',
  `client_request_id`  VARCHAR(64)     DEFAULT NULL COMMENT '客户端幂等键（弱网重试去重的唯一支点）',
  `assignee_admin_id`  BIGINT UNSIGNED DEFAULT NULL COMMENT '当前负责人 admin_user.id',
  `assignee_name`      VARCHAR(64)     DEFAULT NULL COMMENT '负责人姓名快照',
  `assign_time`        DATETIME        DEFAULT NULL COMMENT '最近一次指派 / 认领时间',
  `escalated`          TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否已升级：0 否 / 1 是（标记，不是状态）',
  `escalate_time`      DATETIME        DEFAULT NULL COMMENT '升级时间',
  `resolve_time`       DATETIME        DEFAULT NULL COMMENT '标记解决时间',
  `close_reason`       VARCHAR(255)    DEFAULT NULL COMMENT '关闭原因（仅 status = CLOSED 时非空）',
  `version`            BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号（状态机并发控制）',
  `created_at`         DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`         DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`         BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`         BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `deleted`            TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_field_event_no` (`event_no`),
  UNIQUE KEY `uk_field_event_idem` (`reporter_admin_id`, `client_request_id`),
  KEY `idx_field_event_board` (`event_id`, `status`, `severity`, `created_at`),
  KEY `idx_field_event_assignee` (`assignee_admin_id`, `status`),
  KEY `idx_field_event_reporter` (`reporter_admin_id`, `created_at`),
  KEY `idx_field_event_session` (`session_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '现场事件工单';
-- 逻辑外键: field_event.event_id -> event.id
-- 逻辑外键: field_event.session_id -> event_session.id
-- 逻辑外键: field_event.area_id -> field_area.id
-- 逻辑外键: field_event.reporter_admin_id -> admin_user.id
-- 逻辑外键: field_event.assignee_admin_id -> admin_user.id


-- ---------- 3. field_event_log（处理轨迹，仅追加，不启用逻辑删除） ----------
CREATE TABLE `field_event_log` (
  `id`                BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `field_event_id`    BIGINT UNSIGNED NOT NULL COMMENT '工单 field_event.id',
  `action`            VARCHAR(20)     NOT NULL COMMENT '动作：CREATE/CLAIM/ASSIGN/TRANSFER/HANDLE/ESCALATE/RESOLVE/CONFIRM/CLOSE/COMMENT',
  `from_status`       VARCHAR(20)     DEFAULT NULL COMMENT '变更前状态（CREATE 为空）',
  `to_status`         VARCHAR(20)     DEFAULT NULL COMMENT '变更后状态（HANDLE / COMMENT 与原状态相同）',
  `from_assignee_id`  BIGINT UNSIGNED DEFAULT NULL COMMENT '转派前负责人（仅 ASSIGN / TRANSFER 有意义）',
  `to_assignee_id`    BIGINT UNSIGNED DEFAULT NULL COMMENT '转派后负责人',
  `content`           VARCHAR(1000)   DEFAULT NULL COMMENT '处理记录 / 原因 / 说明',
  `operator_admin_id` BIGINT UNSIGNED NOT NULL COMMENT '操作人 admin_user.id',
  `operator_name`     VARCHAR(64)     NOT NULL COMMENT '操作人姓名快照',
  `client_request_id` VARCHAR(64)     DEFAULT NULL COMMENT '客户端幂等键（重复提交不产生第二条轨迹）',
  `created_at`        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间（本表仅追加）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_field_event_log_idem` (`operator_admin_id`, `client_request_id`),
  KEY `idx_field_event_log_event` (`field_event_id`, `created_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '现场事件处理轨迹（仅追加）';
-- 逻辑外键: field_event_log.field_event_id -> field_event.id
-- 逻辑外键: field_event_log.operator_admin_id -> admin_user.id


-- =====================================================================
-- 权限点
-- ---------------------------------------------------------------------
-- 号段：DIR 2017（2016 志愿者之后）、MENU 2249（基线最大 2248）、BUTTON 2250~2254。
-- ⚠️ 新增前必须 `SELECT MAX(id) FROM admin_menu` 复核，别照抄本注释。
-- 命名沿用仓库既有风格 `adm:{模块}:{动作}`（评审 §5.6 已否决字段文档里的
-- `adm:field-event:*` 连字符写法）。
-- =====================================================================

INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2017, 0, '现场管理', 'DIR', '/field', NULL, NULL, 'location', 17, 1);

INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2249, 2017, '现场事件', 'MENU', '/field/event', NULL, NULL, NULL, 1, 1);

INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2250, 2017, '事件列表',   'BUTTON', NULL, NULL, 'adm:field:event:list',   NULL, 1, 0),
  (2251, 2017, '发起求助',   'BUTTON', NULL, NULL, 'adm:field:event:create', NULL, 2, 0),
  (2252, 2017, '认领/指派',  'BUTTON', NULL, NULL, 'adm:field:event:assign', NULL, 3, 0),
  (2253, 2017, '处理记录',   'BUTTON', NULL, NULL, 'adm:field:event:handle', NULL, 4, 0),
  (2254, 2017, '关闭事件',   'BUTTON', NULL, NULL, 'adm:field:event:close',  NULL, 5, 0);


-- =====================================================================
-- 角色授权（必须在上面 INSERT 之后执行：INSERT…SELECT 只能匹配已存在的行）
-- =====================================================================

-- 超管：全量（is_super 本就放行，这里补上是为了「菜单权限」页显示完整）
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1001 * 100000 + m.`id`, 1001, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND (m.`id` = 2017 OR m.`id` BETWEEN 2249 AND 2254);

-- 运营：全部现场动作（现场负责人首期就映射到 OPERATOR，见评审 §6 第 2 条）
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1002 * 100000 + m.`id`, 1002, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND (m.`id` IN (2017, 2249) OR m.`id` BETWEEN 2250 AND 2254);

-- 核销员：只看自己 / 发起 / 处理「指派给自己」的（不能指派、不能关闭）
-- 这三项是 V2 §2 明确的核销员新增边界，且不扩大其经营数据权限
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1005 * 100000 + m.`id`, 1005, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND m.`id` IN (2017, 2249, 2250, 2251, 2253);

-- 只读观察者：仅列表（写操作一律不给）
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1006 * 100000 + m.`id`, 1006, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND m.`id` IN (2017, 2249, 2250);

-- AUDITOR(1003) / FINANCE(1004) 不授权：现场事件与审核、财务职责无关，
-- 给了反而扩大他们的可见范围（尤其是「人身安全」类事件）。
