-- =====================================================================
-- V5__pass_status_three_values.sql
-- ---------------------------------------------------------------------
-- 项目代号 : manzhan_ticket
-- 执行方   : 仅 manzhan-api-admin
--
-- 背景（2026-09-29 裁决，见 docs/BUSINESS-RULES.md §2.6 与 §10.1 第 38 项）：
--   `pass.status` 由**独立四值收为三值**，删除 `USED`（已核验）。
--
--   依据：通行证核验的职责是**确认持证人身份**（人证一致性），
--   **不改变通行证生命周期状态** —— 这一点 DATA-MODEL §5.4.3 原本就已写明
--   （「核验与否不改变生命周期状态（故不设 verify_status）」）。
--   既然核验不改状态，`USED` 就**永远不可达**，是死状态。
--   核验痕迹由 `verify_count` / `first_verify_time` / `last_verify_time` /
--   `last_verify_admin_id` 承载，不需要状态字段参与。
--
-- 本迁移做两件事：
--   1) 数据修正（防御性）：把可能存在的 `status = 'USED'` 行回退为 `'UNUSED'`。
--      按新语义，已核验的通行证其余生周期状态本就是 `UNUSED`。
--      本地库实测 pass 表为 0 行，故该语句实际为空操作；
--      保留它是为了让任何已产生数据的库都能安全升级。
--   2) 修正列注释与表注释，使 DB 内自描述与文档一致。
--
-- 为什么没有 ALTER 枚举约束：
--   `pass.status` 是 VARCHAR(16)，取值由应用层控制（DATA-MODEL §8 C13 同类约定），
--   并非数据库 ENUM 类型，因此删除一个取值不需要改列类型，只需改注释 + 清数据。
-- =====================================================================

-- ---------- 1) 数据修正：USED → UNUSED（幂等） ----------
UPDATE `pass`
SET `status` = 'UNUSED'
WHERE `status` = 'USED';

-- ---------- 2) 同步列注释 ----------
ALTER TABLE `pass`
  MODIFY COLUMN `status` VARCHAR(16) NOT NULL DEFAULT 'UNUSED'
    COMMENT '通行证状态（独立三值）：UNUSED 待使用 / EXPIRED 已失效 / VOIDED 已作废。核验不改状态（只累加 verify_count），故无「已核验」态';

-- ---------- 3) 同步表注释 ----------
ALTER TABLE `pass`
  COMMENT = '通行证（身份类资格凭证；生命周期仅 pass.status 三值，审核态在 pass_apply.audit_status）';


-- =====================================================================
-- 执行后人工核对：
--   SELECT COLUMN_NAME, COLUMN_COMMENT
--   FROM information_schema.COLUMNS
--   WHERE TABLE_SCHEMA='manzhan_ticket' AND TABLE_NAME='pass' AND COLUMN_NAME='status';
--   期望注释以「通行证状态（独立三值）」开头。
--
--   SELECT COUNT(*) FROM manzhan_ticket.pass WHERE status = 'USED';
--   期望 0。
-- =====================================================================
