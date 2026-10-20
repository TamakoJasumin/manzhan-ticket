-- ============================================================================
-- V5：安卓值班台 P0 —— 权限两处调整（收回 + 补授）
--
-- 需求来源：docs/MOBILE-APP-MVP.md §3 权限矩阵 / §7 改动清单 B2 + B3
--           docs/START-P0-ANDROID-APP.md §2（B2 + B3 写在同一迁移）
--
-- 本迁移只改「角色-权限点」绑定关系，**不新增 admin_menu 节点、不建表、不改表结构**
-- （2241/2242/2243 已存在；2016/2244/2245 也已存在，见 V1 第 3 节与 V13 段）。
--
-- ⚠️ 迁移纪律：
--   · V1–V4 已由 Flyway 执行（flyway_schema_history 四行 success=1），**一字不动**；
--   · admin_menu.id 不按 menu_type 分区：BUTTON 从 2236 起、MENU 从 2246 起，
--     2201~2235 被 MENU 占用，不得回填；
--   · admin_role_menu.id 沿用 V1 规则：role_id * 100000 + menu_id；
--   · 只查表不够 —— 必须用真实账号登录验 JWT 里的 perms（V2 漏绑、V3 才补的教训），
--     验证命令见文末核对段；
--   · 迁移目录有变动必须 mvn clean package，否则 jar 里残留旧迁移文件。
-- ============================================================================


-- ---------------------------------------------------------------------------
-- 1. 收回 VERIFIER（role_id 1005）的 adm:signup:checkin
--
--    为什么收：V2 第 3 段曾专门为「核销员 H5 做志愿者签到」补绑该权限；
--    MOBILE-APP-MVP §1 裁决 5 改为「志愿者签到归超管 / 运营，核销员不可见」。
--    V2 已执行，严禁回改 → 只能在此增量收回。
--
--    注：admin_role_menu 有 uk_role_menu(role_id, menu_id)，按 perm_code 反查 menu_id
--    再删，避免硬编码 2151（节点 id 属于事实，不该在迁移里复述第二遍）。
-- ---------------------------------------------------------------------------
DELETE rm
FROM `admin_role_menu` rm
JOIN `admin_menu` m ON m.`id` = rm.`menu_id`
WHERE rm.`role_id` = 1005
  AND m.`perm_code` = 'adm:signup:checkin';


-- ---------------------------------------------------------------------------
-- 1.1 连带清理导航节点（V1 §6.7 推导规则的反向）
--
--    V1 §6.7 的规则是「只要该角色在某模块下有至少一个权限点，就授予该模块的 DIR
--    与 MENU」。收回 checkin 后，VERIFIER 在「报名管理」下已无任何权限点，
--    但 6.7 当初推导出来的 DIR 2007（报名管理）与 MENU 2216/2217/2218
--    （报名项目 / 报名记录 / 现场签到）仍留在库里 —— 导航上会出现一个
--    「点得进去、里面一个按钮都没有」的空模块。
--
--    故按同一套规则反向回收。用派生表包一层是必需的：MySQL / MariaDB 不允许
--    在 DELETE 的子查询里直接引用被删的表（1093），派生表会先物化。
--    guard：仅当该角色在 DIR 2007 下确实一个 BUTTON 都不剩时才删。
-- ---------------------------------------------------------------------------
DELETE rm
FROM `admin_role_menu` rm
WHERE rm.`role_id` = 1005
  AND rm.`menu_id` IN (2007, 2216, 2217, 2218)
  AND (SELECT cnt FROM (
        SELECT COUNT(*) AS cnt
        FROM `admin_role_menu` rm2
        JOIN `admin_menu` b ON b.`id` = rm2.`menu_id`
        WHERE rm2.`role_id` = 1005
          AND b.`parent_id` = 2007
          AND b.`menu_type` = 'BUTTON'
          AND b.`deleted` = 0
      ) t) = 0;


-- ---------------------------------------------------------------------------
-- 2. 补授 OPERATOR（role_id 1002）的申证审核三权限点
--
--    为什么补：adm:pass:apply:list / adm:pass:apply:detail / adm:pass:audit
--    （admin_menu 2241 / 2242 / 2243，父节点 2016 志愿者管理）在 V1 里**只绑了超管**，
--    导致运营待办少一项（申证只能超管审）。移动端待办把「项数」当主内容区，
--    缺一项是可见的功能缺口。pass:audit 不触碰金额，风险低。
--
--    INSERT IGNORE：依赖 uk_role_menu(role_id, menu_id) 做幂等 ——
--    重复执行本段不会抛 1062，也不会产生孤儿行。
-- ---------------------------------------------------------------------------
INSERT IGNORE INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1002 * 100000 + m.`id`, 1002, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND m.`menu_type` = 'BUTTON'
  AND m.`perm_code` IN (
    'adm:pass:apply:list',
    'adm:pass:apply:detail',
    'adm:pass:audit'
  );


-- ---------------------------------------------------------------------------
-- 2.1 连带补导航节点（V1 §6.7 推导规则的正向）
--
--    只给 BUTTON 不给 DIR/MENU，运营在 PC 侧导航里看不到「志愿者管理」目录，
--    MENU 2244（志愿者档案）/ 2245（通行证申证审核）也不会出现 ——
--    权限点有了但「没有入口」，等于没补（V2 漏绑的同类错误）。
-- ---------------------------------------------------------------------------
INSERT IGNORE INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1002 * 100000 + m.`id`, 1002, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND m.`id` IN (2016, 2244, 2245)
  AND EXISTS (
        SELECT 1
        FROM `admin_role_menu` rm
        JOIN `admin_menu` b ON b.`id` = rm.`menu_id`
        WHERE rm.`role_id` = 1002
          AND b.`parent_id` = 2016
          AND b.`menu_type` = 'BUTTON'
          AND b.`deleted` = 0
      );


-- =====================================================================
-- 核对（执行后逐条跑，期望值写在各行后面）
--
--   -- 1) 核销员不再有志愿者签到：期望 0
--   SELECT COUNT(*) FROM admin_role_menu rm JOIN admin_menu m ON m.id = rm.menu_id
--    WHERE rm.role_id = 1005 AND m.perm_code = 'adm:signup:checkin';
--
--   -- 2) 核销员报名模块已清空：期望 0
--   SELECT COUNT(*) FROM admin_role_menu
--    WHERE role_id = 1005 AND menu_id IN (2007, 2216, 2217, 2218);
--
--   -- 3) 运营拿到申证三权限点：期望 3
--   SELECT COUNT(*) FROM admin_role_menu rm JOIN admin_menu m ON m.id = rm.menu_id
--    WHERE rm.role_id = 1002 AND m.perm_code IN
--          ('adm:pass:apply:list','adm:pass:apply:detail','adm:pass:audit');
--
--   -- 4) 运营拿到志愿者管理目录与页面：期望 3
--   SELECT COUNT(*) FROM admin_role_menu
--    WHERE role_id = 1002 AND menu_id IN (2016, 2244, 2245);
--
--   -- 5) 只查表不算数 —— 必须实测 JWT（scripts/smoke_android_app_p0.py 覆盖）：
--   --    verifier  的 perms 不含 adm:signup:checkin，仍含 adm:verify:scan / view / pass:scan；
--   --    operator  的 perms 含 adm:pass:apply:list / detail / adm:pass:audit。
-- =====================================================================
