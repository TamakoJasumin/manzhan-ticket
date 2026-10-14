-- ============================================================
-- 新增运营账号 + 核销员账号（开发库 manzhan_ticket）
-- 用途：手机端联调 / 现场核销测试。
-- 密码规则：后端 AdminAuthService 校验 ^(?=.*[A-Za-z])(?=.*\d).{8,}$
--           哈希：BCrypt strength=10（与 V1 种子 / 后端一致，$2a$ 前缀）。
-- 说明：
--   - 初始密码仅为首次登录占位，need_change_pwd=1 强制登录后立即改密。
--   - 角色取自 V1 种子：OPERATOR=1002、VERIFIER=1005。
--   - 仅插入一次；重复执行会因主键/username 唯一约束报错（预期行为）。
-- ============================================================

-- ---------- 1. 运营账号（OPERATOR）----------
INSERT INTO `admin_user`
  (`id`, `username`, `password`, `nickname`, `real_name`, `status`, `is_super`,
   `need_change_pwd`, `remark`, `created_by`, `updated_by`)
VALUES
  (2, 'operator', '$2a$10$18KnuVfx9kBNoQoc1BWu0.9CTYQj6KdcbZgOF8g73POXTosIW6Kki',
   '运营', NULL, 'ENABLED', 0, 1, '运营账号（OPERATOR），手机联调用', 1, 1);

INSERT INTO `admin_user_role` (`id`, `admin_user_id`, `role_id`, `created_by`)
VALUES (2002, 2, 1002, 1);

-- ---------- 2. 核销员账号（VERIFIER）----------
INSERT INTO `admin_user`
  (`id`, `username`, `password`, `nickname`, `real_name`, `status`, `is_super`,
   `need_change_pwd`, `remark`, `created_by`, `updated_by`)
VALUES
  (3, 'verifier', '$2a$10$/.C9zNtkp6rJ6//eBlA1N.OndMiFTVILtUhkOh7DvH3eJHPLMsCLe',
   '核销员', NULL, 'ENABLED', 0, 1, '核销员账号（VERIFIER），手机现场核销用', 1, 1);

INSERT INTO `admin_user_role` (`id`, `admin_user_id`, `role_id`, `created_by`)
VALUES (3005, 3, 1005, 1);

-- ---------- 校验 ----------
-- SELECT id, username, nickname, status, need_change_pwd FROM admin_user WHERE id IN (2, 3);
-- SELECT aur.admin_user_id, ar.role_code, ar.role_name
--   FROM admin_user_role aur JOIN admin_role ar ON ar.id = aur.role_id
--  WHERE aur.admin_user_id IN (2, 3);
