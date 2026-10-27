-- =====================================================================
-- V3：现场限流协同（管理看板与现场值班台 V2 · B2）
-- =====================================================================
-- 背景：入口拥堵/超容量时，主办方需要「发一条限流指令 → 双人确认 → 现场确认收到
--       → 回报已执行/部分执行/无法执行 → 到点解除」的受控流程。
--
-- 🔴 本批**不接设备**（§5.4）：系统只协同人，不控制闸机。因此：
--    - 不存在 `EXECUTED_BY_DEVICE` 这类状态；
--    - 界面任何位置都不许出现「已生效」——没有设备 ACK 就没有「生效」这个概念，
--      只有「已下发 / 已确认 / 已回报执行」。
--
-- 两张表：
--   field_control_order  限流指令主表（含双人确认信息）
--   field_control_ack    收到 / 执行回执（按人按类型幂等）
--
-- 与 field_event 的关系：**不合并**。工单是「有人报了个问题」，
-- 限流是「管理者下的一个动作」，两者的生命周期、权限、审计要求都不同；
-- 合并后 field_event 会变成一半字段恒为空的宽表。
-- =====================================================================

-- ---------- 1. field_control_order（限流指令，唯一写入方：管理端） ----------
-- 状态机：
--   ISSUED 已发起 → CONFIRMED 已确认（仅高风险需要）→ EXECUTED/PARTIAL/FAILED 回报结果
--   任何非终态 → RELEASED 已解除（人工）；超过 plan_end_time 未解除 → EXPIRED（定时任务置位）
CREATE TABLE `field_control_order` (
  `id`                   BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `control_no`           VARCHAR(32)     NOT NULL COMMENT '指令号（FC + yyyyMMdd + 6 位），全局唯一',
  `event_id`             BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id',
  `session_id`           BIGINT UNSIGNED DEFAULT NULL COMMENT '场次 event_session.id（可空 = 全场次）',
  `scope`                VARCHAR(16)     NOT NULL DEFAULT 'ALL' COMMENT '作用范围：ALL 全场 / AREA 指定入口',
  `area_ids`             JSON            DEFAULT NULL COMMENT '入口 id 数组（scope=AREA 时必填）',
  `level`                VARCHAR(8)      NOT NULL DEFAULT 'L1' COMMENT '级别：L1 提示 / L2 限流 / L3 暂停入场',
  `reason_code`          VARCHAR(32)     NOT NULL DEFAULT 'OTHER' COMMENT '原因：CAPACITY 超容量 / SAFETY 安全 / EQUIPMENT 设备 / OTHER',
  `reason`               VARCHAR(500)    NOT NULL COMMENT '具体原因（对现场人员可读）',
  `instruction`          VARCHAR(500)    DEFAULT NULL COMMENT '执行说明（如「只放预约票，间隔 30 秒放 10 人」）',
  `plan_start_time`      DATETIME        NOT NULL COMMENT '计划开始时间',
  `plan_end_time`        DATETIME        DEFAULT NULL COMMENT '计划结束时间；NULL = 直到人工解除',
  `status`               VARCHAR(16)     NOT NULL DEFAULT 'ISSUED' COMMENT '状态：ISSUED/CONFIRMED/EXECUTED/PARTIAL/FAILED/RELEASED/EXPIRED',
  `require_confirmer`    TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否需要第二人确认（scope=ALL 且 level>=L2 时为 1）',
  `initiator_admin_id`   BIGINT UNSIGNED NOT NULL COMMENT '发起人 admin_user.id',
  `initiator_name`       VARCHAR(64)     NOT NULL COMMENT '发起人姓名快照',
  `confirmer_admin_id`   BIGINT UNSIGNED DEFAULT NULL COMMENT '确认人 admin_user.id（必须 != 发起人）',
  `confirmer_name`       VARCHAR(64)     DEFAULT NULL COMMENT '确认人姓名快照',
  `confirm_time`         DATETIME        DEFAULT NULL COMMENT '确认时间',
  `execute_result`       VARCHAR(16)     DEFAULT NULL COMMENT '现场回报结果：EXECUTED/PARTIAL/FAILED（取最早一条负责人回报）',
  `execute_time`         DATETIME        DEFAULT NULL COMMENT '现场回报时间',
  `release_admin_id`     BIGINT UNSIGNED DEFAULT NULL COMMENT '解除人 admin_user.id',
  `release_name`         VARCHAR(64)     DEFAULT NULL COMMENT '解除人姓名快照',
  `release_time`         DATETIME        DEFAULT NULL COMMENT '解除时间',
  `release_reason`       VARCHAR(255)    DEFAULT NULL COMMENT '解除原因',
  `client_request_id`    VARCHAR(64)     DEFAULT NULL COMMENT '发起幂等键（弱网重试不产生第二条指令）',
  `version`              BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号（状态机并发控制）',
  `created_at`           DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`           DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`           BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`           BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `deleted`              TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_field_control_no` (`control_no`),
  UNIQUE KEY `uk_field_control_idem` (`initiator_admin_id`, `client_request_id`),
  KEY `idx_field_control_board` (`event_id`, `status`, `plan_start_time`),
  KEY `idx_field_control_expire` (`status`, `plan_end_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '现场限流指令（协同人工执行，不控设备）';
-- 逻辑外键: field_control_order.event_id -> event.id
-- 逻辑外键: field_control_order.session_id -> event_session.id
-- 逻辑外键: field_control_order.initiator_admin_id -> admin_user.id
-- 逻辑外键: field_control_order.confirmer_admin_id -> admin_user.id


-- ---------- 2. field_control_ack（收到 / 执行回执，仅追加） ----------
-- 一个指令 × 一个人 × 一种回执 = 一条（uk_field_control_ack），
-- 重复点击「已收到」不产生第二条，也不报错。
CREATE TABLE `field_control_ack` (
  `id`              BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `control_id`      BIGINT UNSIGNED NOT NULL COMMENT '指令 field_control_order.id',
  `target_admin_id` BIGINT UNSIGNED NOT NULL COMMENT '回执人 admin_user.id',
  `target_name`     VARCHAR(64)     NOT NULL COMMENT '回执人姓名快照',
  `ack_type`        VARCHAR(16)     NOT NULL COMMENT '回执类型：RECEIVED 已收到 / EXECUTED 已执行 / PARTIAL 部分执行 / FAILED 无法执行',
  `remark`          VARCHAR(255)    DEFAULT NULL COMMENT '说明（无法执行时必须写原因）',
  `ack_time`        DATETIME        NOT NULL COMMENT '回执时间',
  `created_at`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '落库时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_field_control_ack` (`control_id`, `target_admin_id`, `ack_type`),
  KEY `idx_field_control_ack_control` (`control_id`, `ack_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '限流指令回执（仅追加）';
-- 逻辑外键: field_control_ack.control_id -> field_control_order.id
-- 逻辑外键: field_control_ack.target_admin_id -> admin_user.id


-- =====================================================================
-- 权限点
-- ---------------------------------------------------------------------
-- MENU 2255（V2 用到 2254）、BUTTON 2256~2262。
-- ⚠️ 新增前必须 `SELECT MAX(id) FROM admin_menu` 复核。
--
-- 命名：与 V2 一致用 `adm:field:control:*`；区域配置归 `adm:field:area:*`。
-- =====================================================================

INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2255, 2017, '现场限流', 'MENU', '/field/control', NULL, NULL, NULL, 2, 1);

INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2256, 2017, '限流列表',   'BUTTON', NULL, NULL, 'adm:field:control:list',    NULL, 6, 0),
  (2257, 2017, '发起限流',   'BUTTON', NULL, NULL, 'adm:field:control:create',  NULL, 7, 0),
  (2258, 2017, '二次确认',   'BUTTON', NULL, NULL, 'adm:field:control:confirm', NULL, 8, 0),
  (2259, 2017, '执行回报',   'BUTTON', NULL, NULL, 'adm:field:control:report',  NULL, 9, 0),
  (2260, 2017, '解除限流',   'BUTTON', NULL, NULL, 'adm:field:control:close',   NULL, 10, 0),
  (2261, 2017, '区域配置查看', 'BUTTON', NULL, NULL, 'adm:field:area:list',     NULL, 11, 0),
  (2262, 2017, '区域配置维护', 'BUTTON', NULL, NULL, 'adm:field:area:edit',     NULL, 12, 0);


-- =====================================================================
-- 角色授权（必须在上面的 INSERT 之后）
-- =====================================================================

-- 超管：全量
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1001 * 100000 + m.`id`, 1001, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND (m.`id` = 2255 OR m.`id` BETWEEN 2256 AND 2262);

-- 运营：可发起/确认/解除/回报 + 区域配置（现场负责人首期映射到 OPERATOR）
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1002 * 100000 + m.`id`, 1002, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND (m.`id` = 2255 OR m.`id` BETWEEN 2256 AND 2262);

-- 核销员：**只看得到与自己入口相关的指令 + 回报执行结果**，
-- 不能发起、不能确认、不能解除（V2 §2：核销员不得单独审批全场限流）
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1005 * 100000 + m.`id`, 1005, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND m.`id` IN (2255, 2256, 2259);

-- VIEWER / AUDITOR / FINANCE 不授权：限流是执行类动作，观察者看板不承担现场职责。
