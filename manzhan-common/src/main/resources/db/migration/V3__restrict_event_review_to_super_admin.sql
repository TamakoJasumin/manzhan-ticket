-- =====================================================================
-- V3__restrict_event_review_to_super_admin.sql
-- ---------------------------------------------------------------------
-- 项目代号 : manzhan_ticket
-- 执行方   : 仅 manzhan-api-admin
--
-- 背景（2026-09-29 裁决，见 docs/BUSINESS-RULES.md §10.1 第 29 项）：
--   「运营可建活动，但活动审核只给超管」。
--
--   V2 的种子数据按当时契约把 OPERATOR 的权限包写成 `adm:event:*` 全量授予，
--   其中包含 `adm:event:review`（活动审核 = 审批通过并上架）。
--   本轮裁决把该权限从 OPERATOR 收回，只保留超级管理员。
--
-- 为什么新增 V3 而不是直接改 V2：
--   V2 已在本机执行，其 checksum 已写入 flyway_schema_history。
--   回头修改 V2 会导致 Flyway validate 失败（checksum mismatch 而启动失败），
--   因此对已执行的迁移只能以新迁移增量修正。
--
-- 影响范围（精确到一行映射）：
--   admin_role_menu 中 role_id = 1002（OPERATOR）× `adm:event:review`。
--
--   OPERATOR 仍保留 `adm:event:publish` —— 该权限点是「提交审核 / 上架 / 下架」的入口
--   （见接口契约 API-EVT-06 / EVT-07 / EVT-12），因此运营依然可以发起送审与下架，
--   只是不能自行审批通过 —— 这正是「运营建活动、超管审批」的落地形态。
--   同时 `event.audit_required = true` 使 publish 只接受 PENDING_REVIEW 状态，
--   运营无法绕过审核直达 ON_SALE。
--
-- 幂等性：DELETE 天然幂等，重复执行结果一致。
-- =====================================================================

DELETE FROM `admin_role_menu`
WHERE `role_id` = 1002
  AND `menu_id` = (
        SELECT `id`
        FROM `admin_menu`
        WHERE `perm_code` = 'adm:event:review'
        LIMIT 1
      );


-- =====================================================================
-- 执行后人工核对，期望只返回超级管理员一行：
--
--   SELECT r.role_code, m.perm_code
--   FROM admin_role_menu rm
--   JOIN admin_role r ON r.id = rm.role_id
--   JOIN admin_menu m ON m.id = rm.menu_id
--   WHERE m.perm_code = 'adm:event:review';
--
-- 注：`admin_menu` 中该权限点本身保留（超管仍需要它），
--     本迁移只解除 OPERATOR 的绑定，不删除权限点。
-- =====================================================================
