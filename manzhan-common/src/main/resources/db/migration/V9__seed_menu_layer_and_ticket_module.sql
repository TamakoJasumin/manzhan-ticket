-- =====================================================================
-- V9__seed_menu_layer_and_ticket_module.sql
-- ---------------------------------------------------------------------
-- 项目代号 : manzhan_ticket
-- 执行方   : 仅 manzhan-api-admin
--
-- 背景（2026-09-29，实现管理端 RBAC 登录闭环时发现的两处种子缺口）：
--
-- 【缺口一】菜单表缺整个 MENU 层
--   V2 只种了 DIR（13 个模块目录）+ BUTTON（84 个权限点），**一条 MENU 都没有**。
--   而接口契约 API-AUTH-04 规定 /auth/profile 返回的 menus
--   「仅 menu_type ∈ {DIR, MENU} 且 visible = 1 且 status = ENABLED」
--   —— BUTTON 是按钮权限点、不进导航。
--   结果：前端拿到的导航树会是 13 个空目录，一个页面都点不进去。
--   本迁移按 PRD-admin 第 5 章「页面清单」的路由补齐 MENU 层。
--
-- 【缺口二】缺「票券管理」模块与 3 个权限点
--   接口契约 §9.1 补充的 /ticket/** 组引用 adm:ticket:view / reissue / void，
--   但 §7.2 的 13 个模块不含 ticket，84 个权限点里也没有这 3 个。
--   已用「契约引用的 adm:* 集合 − 种子集合」严格比对确认：**恰好缺这 3 个，无多余**。
--
-- 【本迁移不做的事】不决定 adm:ticket:* 的**角色归属**
--   契约 §7.1 的角色×接口矩阵未覆盖 /ticket/**，§7.3 的角色权限包也未提，
--   故不擅自把票券权限授予运营/财务（那属于业务决策）。
--   本迁移只保证：权限点存在（满足契约）、超级管理员可用（is_super 放行 + 菜单已绑）。
--   其余角色的归属待「检查点 4 · 票券管理」实现时评审确定。
--
-- ID 规划（延续 V2 的分配，互不冲突）：
--   DIR    2014         票券管理（新增，其余 2001–2013 不变）
--   BUTTON 2185–2187    adm:ticket:view / reissue / void
--   MENU   2201–2234    P0/P1 页面（PRD-admin 页面清单）
--   role_menu id 仍用「role_id * 100000 + menu_id」确定性派生
-- =====================================================================

-- =====================================================================
-- 一、票券管理模块目录 + 3 个权限点
-- =====================================================================
INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2014, 0, '票券管理', 'DIR', '/ticket', NULL, NULL, 'ticket', 14, 1);

INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2185, 2014, '票券查询', 'BUTTON', NULL, NULL, 'adm:ticket:view',    NULL, 1, 0),
  (2186, 2014, '票券补发', 'BUTTON', NULL, NULL, 'adm:ticket:reissue', NULL, 2, 0),
  (2187, 2014, '票券作废', 'BUTTON', NULL, NULL, 'adm:ticket:void',    NULL, 3, 0);


-- =====================================================================
-- 二、MENU 层（页面导航）
--     路由取自 docs/PRD-admin.md 第 5 章「页面清单」。
--     component 一律留 NULL —— 前端工程 manzhan-admin-web 尚未创建，
--     组件路径待其路由结构确定后再回填（前端可按 route_path 映射）。
--     带 :id 的详情/编辑页（如 /event/edit/:id）不进导航，故不建 MENU 行。
-- =====================================================================
INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  -- 系统管理（2001）
  (2201, 2001, '管理员账号', 'MENU', '/system/admin',       NULL, NULL, NULL, 1, 1),
  (2202, 2001, '角色管理',   'MENU', '/system/role',        NULL, NULL, NULL, 2, 1),
  (2203, 2001, '菜单权限',   'MENU', '/system/menu',        NULL, NULL, NULL, 3, 1),
  (2204, 2001, '操作日志',   'MENU', '/system/op-log',      NULL, NULL, NULL, 4, 1),
  (2205, 2001, '登录日志',   'MENU', '/system/login-log',   NULL, NULL, NULL, 5, 1),
  (2206, 2001, '数据字典',   'MENU', '/system/dict',        NULL, NULL, NULL, 6, 1),

  -- 活动管理（2002）
  (2207, 2002, '活动列表',   'MENU', '/event/list',         NULL, NULL, NULL, 1, 1),
  (2208, 2002, '场次管理',   'MENU', '/event/session',      NULL, NULL, NULL, 2, 1),

  -- 票种管理（2003）
  (2209, 2003, '票种列表',   'MENU', '/ticket-type/list',   NULL, NULL, NULL, 1, 1),
  (2210, 2003, '库存流水',   'MENU', '/ticket-type/stock-log', NULL, NULL, NULL, 2, 1),

  -- 订单管理（2004）
  (2211, 2004, '订单列表',   'MENU', '/order/list',         NULL, NULL, NULL, 1, 1),

  -- 退款管理（2005）
  (2212, 2005, '退款审批',   'MENU', '/refund/apply',       NULL, NULL, NULL, 1, 1),

  -- 核销管理（2006）
  (2213, 2006, '核销台',     'MENU', '/verify/scan',        NULL, NULL, NULL, 1, 1),
  (2214, 2006, '核销记录',   'MENU', '/verify/records',     NULL, NULL, NULL, 2, 1),
  (2215, 2006, '核销工作台', 'MENU', '/verify/workbench',   NULL, NULL, NULL, 3, 1),

  -- 报名管理（2007）
  (2216, 2007, '报名项目',   'MENU', '/signup/item',        NULL, NULL, NULL, 1, 1),
  (2217, 2007, '报名记录',   'MENU', '/signup/record',      NULL, NULL, NULL, 2, 1),
  (2218, 2007, '现场签到',   'MENU', '/signup/checkin',     NULL, NULL, NULL, 3, 1),

  -- 留言管理（2008）
  (2219, 2008, '留言列表',   'MENU', '/message/list',       NULL, NULL, NULL, 1, 1),
  (2220, 2008, '敏感词库',   'MENU', '/message/sensitive',  NULL, NULL, NULL, 2, 1),

  -- 用户管理（2009）
  (2221, 2009, '用户列表',   'MENU', '/user/list',          NULL, NULL, NULL, 1, 1),
  (2222, 2009, '实名审计',   'MENU', '/user/realname-audit',NULL, NULL, NULL, 2, 1),

  -- 营销管理（2010）
  (2223, 2010, '优惠券',     'MENU', '/marketing/coupon',   NULL, NULL, NULL, 1, 1),
  (2224, 2010, '兑换码',     'MENU', '/marketing/redeem',   NULL, NULL, NULL, 2, 1),

  -- 报表对账（2011）
  (2225, 2011, '销售日报',   'MENU', '/report/sales',       NULL, NULL, NULL, 1, 1),
  (2226, 2011, '场次报表',   'MENU', '/report/session',     NULL, NULL, NULL, 2, 1),
  (2227, 2011, '退款报表',   'MENU', '/report/refund',      NULL, NULL, NULL, 3, 1),
  (2228, 2011, '核销报表',   'MENU', '/report/verify',      NULL, NULL, NULL, 4, 1),
  (2229, 2011, '支付对账',   'MENU', '/report/reconcile',   NULL, NULL, NULL, 5, 1),

  -- 内容管理（2012）
  (2230, 2012, 'Banner 管理', 'MENU', '/cms/banner',        NULL, NULL, NULL, 1, 1),
  (2231, 2012, '公告管理',   'MENU', '/cms/notice',         NULL, NULL, NULL, 2, 1),
  (2232, 2012, '客服与协议', 'MENU', '/cms/config',         NULL, NULL, NULL, 3, 1),

  -- 数据看板（2013）
  (2233, 2013, '数据看板',   'MENU', '/dashboard',          NULL, NULL, NULL, 1, 1),

  -- 票券管理（2014，本迁移新增）
  (2234, 2014, '票券列表',   'MENU', '/ticket/list',        NULL, NULL, NULL, 1, 1);


-- =====================================================================
-- 三、角色 → 新增菜单的绑定
-- =====================================================================

-- ---------- 3.1 SUPER_ADMIN：本次新增的全部节点 ----------
-- 超管鉴权链对 is_super=1 直接放行、不读权限集合，但前端菜单树仍按本表渲染，故必须绑满。
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1001 * 100000 + m.`id`, 1001, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND (m.`id` = 2014 OR m.`id` BETWEEN 2185 AND 2187 OR m.`id` BETWEEN 2201 AND 2234);

-- ---------- 3.2 其余角色：按「该角色在同一模块下已有权限」授予页面 ----------
-- 与 V2 中 DIR 的推导规则一致：只要某角色在某个模块下拥有至少一个权限点，
-- 就授予该模块下的 MENU 页面，否则导航树里点不进任何东西。
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT r.`id` * 100000 + m.`id`, r.`id`, m.`id`, 1
FROM `admin_role` r
JOIN `admin_menu` m
  ON m.`menu_type` = 'MENU' AND m.`id` BETWEEN 2201 AND 2234 AND m.`deleted` = 0
WHERE r.`id` IN (1002, 1003, 1004, 1005, 1006)
  AND r.`deleted` = 0
  AND EXISTS (
        SELECT 1
        FROM `admin_role_menu` rm
        JOIN `admin_menu` b ON b.`id` = rm.`menu_id`
        WHERE rm.`role_id` = r.`id`
          AND b.`parent_id` = m.`parent_id`
      );

-- ---------- 3.3 票券管理模块的**非超管**角色归属：本迁移暂不授予 ----------
-- 说明见文件头「本迁移不做的事」。若要授予运营/财务，请以新迁移追加，
-- 不要修改本迁移（已执行的迁移不可回改，否则 Flyway checksum 校验失败）。
--
-- 参考语句（待评审后使用）：
--   INSERT INTO admin_role_menu (id, role_id, menu_id, created_by)
--   SELECT 1002 * 100000 + m.id, 1002, m.id, 1
--   FROM admin_menu m
--   WHERE m.deleted = 0 AND (m.id IN (2014, 2234) OR m.perm_code IN ('adm:ticket:view','adm:ticket:reissue','adm:ticket:void'));


-- =====================================================================
-- 执行后人工核对：
--   SELECT menu_type, COUNT(*) FROM manzhan_ticket.admin_menu GROUP BY menu_type;
--   期望 DIR = 14、MENU = 34、BUTTON = 87。
--
--   SELECT r.role_code, m.menu_type, COUNT(*)
--   FROM manzhan_ticket.admin_role_menu rm
--   JOIN manzhan_ticket.admin_role r ON r.id = rm.role_id
--   JOIN manzhan_ticket.admin_menu m ON m.id = rm.menu_id
--   GROUP BY r.role_code, m.menu_type ORDER BY r.role_code, m.menu_type;
--   期望每个非超管角色都有 MENU 计数（不为 0），否则导航树为空。
-- =====================================================================
