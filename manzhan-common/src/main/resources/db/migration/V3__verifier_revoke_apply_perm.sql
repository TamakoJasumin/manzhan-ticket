-- ============================================================================
-- V3：补绑 VERIFIER 的撤销申请权限（修正 V2 遗漏）
--
-- V2 只插入了权限点 adm:verify:revoke:apply 的菜单节点（id 2246），
-- **漏了把它绑给 VERIFIER 角色** —— 冒烟时 verifier01 调
-- POST /api/admin/verify/revoke-applies 返回 40021 无操作权限。
--
-- ⚠️ 纪律：V2 已在本地库由 Flyway 执行成功（success=1），
--    已执行过的迁移严禁改动，故以 V3 增量补绑。
-- ============================================================================

INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1005 * 100000 + m.`id`, 1005, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND m.`menu_type` = 'BUTTON'
  AND m.`perm_code` = 'adm:verify:revoke:apply';
