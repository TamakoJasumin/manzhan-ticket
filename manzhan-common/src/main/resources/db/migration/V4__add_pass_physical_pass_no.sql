-- =====================================================================
-- V4__add_pass_physical_pass_no.sql
-- ---------------------------------------------------------------------
-- 项目代号 : manzhan_ticket
-- 执行方   : 仅 manzhan-api-admin
--
-- 背景（2026-09-29 裁决，见 docs/BUSINESS-RULES.md §10.1 第 38 项与 D-04）：
--   工作人员与志愿者**免门票**，凭**实体通行证**（线下发放的实物证件）入场；
--   **电子通行证只承担「人证一致性核验」职责** —— 确认持证人即本人、
--   且与实体证显示信息相符。
--
--   既然要「与实体证显示信息相符」，系统就必须知道实体证上的编号，
--   否则现场无法比对。故新增 `pass.physical_pass_no`。
--
-- 为什么唯一键是 (event_id, physical_pass_no) 而不是全局唯一：
--   实体通行证编号由主办方线下编制，实际形态是**按活动一轮发放**的
--   （如「2026 国庆漫展 W-001」）。不同活动之间编号可以重号，
--   同一活动内不应重号 —— 故唯一性作用域取 (活动, 编号)。
--   该列**可空**：仅持实体证的通行证有值（COSER 自由行 / 官方摄影师
--   是否发实体证尚未确认，若不发则该列为 NULL）。
--   注意 MySQL / MariaDB 的唯一索引允许多个 NULL，因此大量
--   `physical_pass_no IS NULL` 的行不会互相冲突。
--
-- 幂等性：本迁移由 Flyway 版本控制保证只执行一次，不需要 IF NOT EXISTS。
-- =====================================================================

ALTER TABLE `pass`
  ADD COLUMN `physical_pass_no` VARCHAR(64) DEFAULT NULL
    COMMENT '实体通行证编号（线下发放的实物证件编号），用于现场人证比对；仅实体证持有人有值，故可空'
    AFTER `org_name`,
  ADD UNIQUE KEY `uk_pass_physical` (`event_id`, `physical_pass_no`);


-- =====================================================================
-- 执行后人工核对：
--   SHOW CREATE TABLE manzhan_ticket.pass\G
--   期望看到：
--     `physical_pass_no` varchar(64) DEFAULT NULL COMMENT '实体通行证编号...'
--     UNIQUE KEY `uk_pass_physical` (`event_id`,`physical_pass_no`)
-- =====================================================================
