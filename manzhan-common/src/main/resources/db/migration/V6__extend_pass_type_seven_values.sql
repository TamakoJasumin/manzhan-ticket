-- =====================================================================
-- V6__extend_pass_type_seven_values.sql
-- ---------------------------------------------------------------------
-- 项目代号 : manzhan_ticket
-- 执行方   : 仅 manzhan-api-admin
--
-- 背景（2026-09-29 裁决，见 docs/BUSINESS-RULES.md BR-PASS-001 / 005 / 006 / 009）：
--   1) `pass.type` / `pass_apply.pass_type` 由**三值扩展为七值**，
--      新增 `EXHIBITOR`（摊位摊主 / 参展商）、`PARTNER`（合作伙伴）、
--      `GUEST`（嘉宾）、`PRESS`（媒体）。
--   2) **全部七类持证人一律免门票**（原裁决仅覆盖 STAFF），
--      凭实体通行证入场，电子通行证只做「人证一致性核验」。
--
-- 为什么本迁移只改注释、没有 DDL 结构变更：
--   `pass.type` 与 `pass_apply.pass_type` 均为 VARCHAR(32)，
--   取值由应用层控制（非数据库 ENUM，同 DATA-MODEL §8 C13 的约定），
--   因此**新增枚举取值不需要改列类型**，只需同步注释使其自描述。
--
-- 无需数据迁移：扩展是**向后兼容**的（原有三值的行仍然合法，语义不变）。
-- =====================================================================

-- ---------- 1) pass.type 注释同步为七值 ----------
ALTER TABLE `pass`
  MODIFY COLUMN `type` VARCHAR(32) NOT NULL
    COMMENT '通行证类型（七值）：COSER_FREE COSER 自由行 / OFFICIAL_PHOTOGRAPHER 官方摄影师 / STAFF 工作人员与志愿者（不区分）/ EXHIBITOR 摊位摊主与参展商 / PARTNER 合作伙伴 / GUEST 嘉宾 / PRESS 媒体。七类一律免门票';

-- ---------- 2) pass_apply.pass_type 注释同步为七值 ----------
ALTER TABLE `pass_apply`
  MODIFY COLUMN `pass_type` VARCHAR(32) NOT NULL
    COMMENT '申请类型（七值）：COSER_FREE COSER 自由行 / OFFICIAL_PHOTOGRAPHER 官方摄影师 / STAFF 工作人员与志愿者 / EXHIBITOR 摊位摊主与参展商 / PARTNER 合作伙伴 / GUEST 嘉宾 / PRESS 媒体';


-- =====================================================================
-- 执行后人工核对：
--   SELECT TABLE_NAME, COLUMN_NAME, COLUMN_COMMENT
--   FROM information_schema.COLUMNS
--   WHERE TABLE_SCHEMA = 'manzhan_ticket'
--     AND ((TABLE_NAME='pass' AND COLUMN_NAME='type')
--       OR (TABLE_NAME='pass_apply' AND COLUMN_NAME='pass_type'));
--   期望两条注释均以「七值」开头且含 EXHIBITOR / PARTNER / GUEST / PRESS。
-- =====================================================================
