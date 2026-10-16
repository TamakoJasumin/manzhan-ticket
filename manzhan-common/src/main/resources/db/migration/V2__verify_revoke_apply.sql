-- ============================================================================
-- V2：核销撤销申请 + 核销员登录/签到权限补齐
--
-- 背景（docs/VERIFY-H5-CONSOLE-DESIGN-2026-10-16.md）：
--   核销员专用 H5 需要一条「误扫可当场处理」的通道，但 BR-VER-011 明确
--   核销员不持有 adm:verify:revoke（撤销仅超管/运营）。本迁移按用户裁决
--   实现「A + 轻量申请通道」：核销员发起申请，超管/运营审批后复用
--   VerifyService.revoke 执行撤销。
--
-- 三处内容：
--   1. verify_revoke_apply 表（撤销申请）
--   2. 新权限点 adm:verify:revoke:apply（BUTTON）
--   3. 补 VERIFIER 绑 adm:signup:checkin（H5 要做志愿者签到，原种子漏绑）
--
-- ⚠️ 迁移纪律：
--   · admin_menu.id 不按 menu_type 分区：实测 V1 基线内
--     BUTTON 最大 2243、MENU 最大 2245（2236~2243 为 V13 志愿者批次，
--     2244~2245 为 MENU）。新 BUTTON 从 **2246** 起，
--     **不得回填任何 ≤2245 的 ID**。
--   · 本文件执行后必须 mvn clean package 再启动，否则 jar 残留旧迁移文件
--     会导致 Flyway 重复执行报错。
--   · V1 已执行且本地库已有 flyway_schema_history 单行 V1 success，
--     本文件可直接执行。
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 1. verify_revoke_apply 撤销申请表
--
--    范式来源：pass_apply（apply_no 单号 + 审核快照 + version 乐观锁 + 逻辑删除）
--
--    ★ 与 pass_apply 的关键差异 —— 唯一索引：
--      pass_apply 用 uk_pass_apply(pass_apply_id) 做幂等，其成立前提是
--      「一次审核产出一个 pass、终态不可重入」。而撤销申请
--      **允许反复申请 → 驳回 → 再申请**，若照抄唯一索引，
--      同一条核销记录第二次 PENDING 会撞唯一键。
--      因此此处只用普通索引，唯一性由 Service 层在事务内查重保证。
--
--    ★ 三态而非 pass_apply 的四态：PENDING / APPROVED / REJECTED。
--      无 RETURNED —— 撤销申请没有「退回重提」语义，驳回后重新发起即可
--      （新建 PENDING 行），核销记录始终在核销员自己的列表里可见。
-- ---------------------------------------------------------------------------
CREATE TABLE `verify_revoke_apply` (
  `id`               BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `apply_no`         VARCHAR(32)     NOT NULL COMMENT '申请单号，全局唯一（VR+yyyyMMdd+10位随机）',
  `verify_record_id` BIGINT UNSIGNED NOT NULL COMMENT '目标核销记录 verify_record.id',
  `ticket_no`        VARCHAR(64)     NOT NULL COMMENT '票券码快照（现场口头核对用）',
  `ticket_id`        BIGINT UNSIGNED NOT NULL COMMENT '票券 ticket.id（冗余，便于按票聚合）',
  `event_id`         BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id',
  `session_id`       BIGINT UNSIGNED DEFAULT NULL COMMENT '核销场次 event_session.id（可空：通用票）',
  `applicant_id`     BIGINT UNSIGNED NOT NULL COMMENT '发起人 admin_user.id（核销员）',
  `applicant_name`   VARCHAR(64)     NOT NULL COMMENT '发起人姓名快照',
  `reason`           VARCHAR(500)    NOT NULL COMMENT '申请原因（必填，现场必须说明为何要撤）',
  `apply_ip`         VARCHAR(64)     DEFAULT NULL COMMENT '发起 IP',
  `audit_status`     VARCHAR(16)     NOT NULL DEFAULT 'PENDING'
                     COMMENT '审核状态：PENDING 待审 / APPROVED 已批准(已执行撤销) / REJECTED 已驳回',
  `auditor_id`       BIGINT UNSIGNED DEFAULT NULL COMMENT '审核人 admin_user.id',
  `auditor_name`     VARCHAR(64)     DEFAULT NULL COMMENT '审核人姓名快照',
  `audit_time`       DATETIME        DEFAULT NULL COMMENT '审核时间',
  `audit_opinion`    VARCHAR(500)    DEFAULT NULL COMMENT '审核意见（REJECTED 必填）',
  `revoke_time`      DATETIME        DEFAULT NULL COMMENT '实际执行撤销的时间（APPROVED 时回填）',
  `created_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`          BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`          TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_vra_apply_no` (`apply_no`),
  -- ★ 刻意不加唯一键：见文件头「与 pass_apply 的关键差异」
  KEY `idx_vra_record_pending` (`verify_record_id`, `audit_status`)
       COMMENT '非唯一：供「该记录是否已有 PENDING 申请」查询；唯一性由 Service 层事务内查重',
  KEY `idx_vra_status_created` (`audit_status`, `created_at`),
  KEY `idx_vra_applicant` (`applicant_id`, `created_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci
  ROW_FORMAT = DYNAMIC COMMENT = '核销撤销申请（核销员发起，超管/运营审批）';

-- ---------------------------------------------------------------------------
-- 2. 新权限点 adm:verify:revoke:apply
--
--    授权策略：仅 VERIFIER（核销员）。
--    超管/运营已持有 adm:verify:revoke（直接撤销），无需申请通道；
--    其余角色（AUDITOR/FINANCE/VIEWER）与撤销无关，不授予。
--    ⚠️ 故意**不**放进 admin_role_menu 的 6.2/6.3 块 —— 那会改变既有角色的
--    权限面，超出本迁移范围。
-- ---------------------------------------------------------------------------
INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2246, 2006, '撤销核销申请', 'BUTTON', NULL, NULL, 'adm:verify:revoke:apply', NULL, 7, 0);

-- ---------------------------------------------------------------------------
-- 3. 补 VERIFIER 绑 adm:signup:checkin
--
--    现状：V1 种子只把 adm:signup:checkin（menu_id 2151）绑给了
--    OPERATOR（6.2）与 AUDITOR（6.3），VERIFIER 未绑。
--    核销员 H5 要承载志愿者签到（钩子在 SignupSubmitService#checkin /
--    SignupService#manualCheckin，均在 api-admin），故补绑。
--
--    id 生成规则沿用 V1：role_id * 100000 + menu_id。
-- ---------------------------------------------------------------------------
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1005 * 100000 + m.`id`, 1005, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND m.`menu_type` = 'BUTTON'
  AND m.`perm_code` = 'adm:signup:checkin';
