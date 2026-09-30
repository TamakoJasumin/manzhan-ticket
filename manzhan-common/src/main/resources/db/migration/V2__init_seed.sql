-- =====================================================================
-- V2__init_seed.sql
-- ---------------------------------------------------------------------
-- 项目代号 : manzhan_ticket
-- 执行方   : 仅 manzhan-api-admin
--
-- 内容（管理端 RBAC 启动基线）：
--   1. admin_user          1 条    超级管理员账号（admin / 强制首登改密）
--   2. admin_role          6 条    SUPER_ADMIN / OPERATOR / AUDITOR / FINANCE / VERIFIER / VIEWER
--   3. admin_menu         13 条    模块目录（menu_type = DIR）
--   4. admin_menu         84 条    权限点（menu_type = BUTTON），逐字取自
--                                  docs/API-CONTRACT-ADMIN.md §7.2
--   5. admin_role_menu    若干     角色→权限映射，口径取自 §7.3，并参考 §7.1 的角色×接口矩阵
--   6. admin_user_role     1 条    超管 → SUPER_ADMIN
--
-- 为什么用固定 ID 而非雪花：
--   admin_role_menu 是关联表，靠雪花 ID 无法在 SQL 里表达引用关系，必须显式给定。
--   采用「role_id * 100000 + menu_id」的确定性派生，保证唯一、可读、可复算：
--     角色 1001 区间 100,100,001 ~ 100,102,184；角色 1006 区间 100,600,001 ~ 100,602,184。
--     menu_id 最大 2184，远小于 100000，因此各角色区间互不重叠。
--
-- 账号说明：
--   admin / Manzhan@2026  ——  BCrypt(strength=10) 哈希，need_change_pwd = 1 强制首次登录修改。
--   该口令为「首次登录用的临时口令」，上线前必须修改，且严禁在其他环境复用。
-- =====================================================================


-- =====================================================================
-- 一、超级管理员账号
-- =====================================================================
INSERT INTO `admin_user`
  (`id`, `username`, `password`, `nickname`, `real_name`, `status`, `is_super`,
   `need_change_pwd`, `remark`, `created_by`, `updated_by`)
VALUES
  (1, 'admin', '$2a$10$YBAt8Bn/all/rGXcX87/9umQwo9BuswSoK72jj3cIkOqaqHzx8myG', '超级管理员', NULL,
   'ENABLED', 1, 1, '初始超级管理员，首次登录须修改密码', 1, 1);


-- =====================================================================
-- 二、预置角色（is_system = 1，不可删除）
-- =====================================================================
INSERT INTO `admin_role`
  (`id`, `role_code`, `role_name`, `description`, `data_scope`, `sort`, `status`, `is_system`, `created_by`, `updated_by`)
VALUES
  (1001, 'SUPER_ADMIN', '超级管理员', '拥有全部权限；鉴权链对 is_super=1 直接放行，不校验权限集合', 'ALL', 1, 'ENABLED', 1, 1, 1),
  (1002, 'OPERATOR',    '运营',       '活动/票种全量、订单关单导出、退款初审、核销与撤销核销、报名留言营销 CMS、销售与核销报表', 'ALL', 2, 'ENABLED', 1, 1, 1),
  (1003, 'AUDITOR',     '审核员',     '报名审核与材料查看、留言审核与举报处置、敏感词库；不含实名查看', 'ALL', 3, 'ENABLED', 1, 1, 1),
  (1004, 'FINANCE',     '财务',       '订单查看导出、退款两级审批与执行、全部报表与支付对账、实名查看与实名审计', 'ALL', 4, 'ENABLED', 1, 1, 1),
  (1005, 'VERIFIER',    '核销员',     '仅扫码核销与核销记录查看、巡场看板；无撤销核销权限', 'ALL', 5, 'ENABLED', 1, 1, 1),
  (1006, 'VIEWER',      '只读观察者', '各业务模块只读权限与看板；无任何写权限、无任何导出权限、不可查看实名', 'ALL', 6, 'ENABLED', 1, 1, 1);


-- =====================================================================
-- 三、模块目录（menu_type = DIR，parent_id = 0）
-- =====================================================================
INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2001, 0, '系统管理', 'DIR', '/system',     NULL, NULL, 'settings', 1,  1),
  (2002, 0, '活动管理', 'DIR', '/event',      NULL, NULL, 'calendar', 2,  1),
  (2003, 0, '票种管理', 'DIR', '/ticket-type',NULL, NULL, 'tags',     3,  1),
  (2004, 0, '订单管理', 'DIR', '/order',      NULL, NULL, 'file',     4,  1),
  (2005, 0, '退款管理', 'DIR', '/refund',     NULL, NULL, 'rollback', 5,  1),
  (2006, 0, '核销管理', 'DIR', '/verify',     NULL, NULL, 'scan',     6,  1),
  (2007, 0, '报名管理', 'DIR', '/signup',     NULL, NULL, 'form',     7,  1),
  (2008, 0, '留言管理', 'DIR', '/message',    NULL, NULL, 'message',  8,  1),
  (2009, 0, '用户管理', 'DIR', '/user',       NULL, NULL, 'user',     9,  1),
  (2010, 0, '营销管理', 'DIR', '/marketing',  NULL, NULL, 'gift',     10, 1),
  (2011, 0, '报表对账', 'DIR', '/report',     NULL, NULL, 'chart',    11, 1),
  (2012, 0, '内容管理', 'DIR', '/cms',        NULL, NULL, 'layout',   12, 1),
  (2013, 0, '数据看板', 'DIR', '/dashboard',  NULL, NULL, 'dashboard',13, 1);


-- =====================================================================
-- 四、权限点（menu_type = BUTTON，共 84 个）
--     编号区间与模块对应关系：
--       system     2101-2118 (18)   event      2119-2126 (8)    tickettype 2127-2134 (8)
--       order      2135-2139 (5)    refund     2140-2143 (4)    verify     2144-2146 (3)
--       signup     2147-2152 (6)    message    2153-2157 (5)    user       2158-2163 (6)
--       marketing  2164-2169 (6)    report     2170-2175 (6)    cms        2176-2182 (7)
--       dashboard  2183-2184 (2)
-- =====================================================================
INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  -- ---------- system（18）----------
  (2101, 2001, '管理员列表',   'BUTTON', NULL, NULL, 'adm:system:admin:list',        NULL,  1, 0),
  (2102, 2001, '新增管理员',   'BUTTON', NULL, NULL, 'adm:system:admin:create',      NULL,  2, 0),
  (2103, 2001, '编辑管理员',   'BUTTON', NULL, NULL, 'adm:system:admin:update',      NULL,  3, 0),
  (2104, 2001, '启用停用',     'BUTTON', NULL, NULL, 'adm:system:admin:status',      NULL,  4, 0),
  (2105, 2001, '重置密码',     'BUTTON', NULL, NULL, 'adm:system:admin:password',    NULL,  5, 0),
  (2106, 2001, '分配角色',     'BUTTON', NULL, NULL, 'adm:system:admin:role',        NULL,  6, 0),
  (2107, 2001, '角色列表',     'BUTTON', NULL, NULL, 'adm:system:role:list',         NULL,  7, 0),
  (2108, 2001, '新增角色',     'BUTTON', NULL, NULL, 'adm:system:role:create',       NULL,  8, 0),
  (2109, 2001, '编辑角色',     'BUTTON', NULL, NULL, 'adm:system:role:update',       NULL,  9, 0),
  (2110, 2001, '删除角色',     'BUTTON', NULL, NULL, 'adm:system:role:delete',       NULL, 10, 0),
  (2111, 2001, '角色授权',     'BUTTON', NULL, NULL, 'adm:system:role:menu',         NULL, 11, 0),
  (2112, 2001, '菜单列表',     'BUTTON', NULL, NULL, 'adm:system:menu:list',         NULL, 12, 0),
  (2113, 2001, '新增菜单',     'BUTTON', NULL, NULL, 'adm:system:menu:create',       NULL, 13, 0),
  (2114, 2001, '编辑菜单',     'BUTTON', NULL, NULL, 'adm:system:menu:update',       NULL, 14, 0),
  (2115, 2001, '删除菜单',     'BUTTON', NULL, NULL, 'adm:system:menu:delete',       NULL, 15, 0),
  (2116, 2001, '操作日志',     'BUTTON', NULL, NULL, 'adm:system:log:view',          NULL, 16, 0),
  (2117, 2001, '字典查看',     'BUTTON', NULL, NULL, 'adm:system:dict:view',         NULL, 17, 0),
  (2118, 2001, '字典维护',     'BUTTON', NULL, NULL, 'adm:system:dict:edit',         NULL, 18, 0),

  -- ---------- event（8）----------
  (2119, 2002, '活动查看',     'BUTTON', NULL, NULL, 'adm:event:view',               NULL,  1, 0),
  (2120, 2002, '新增活动',     'BUTTON', NULL, NULL, 'adm:event:create',             NULL,  2, 0),
  (2121, 2002, '编辑活动',     'BUTTON', NULL, NULL, 'adm:event:update',             NULL,  3, 0),
  (2122, 2002, '删除活动',     'BUTTON', NULL, NULL, 'adm:event:delete',             NULL,  4, 0),
  (2123, 2002, '上架下架',     'BUTTON', NULL, NULL, 'adm:event:publish',            NULL,  5, 0),
  (2124, 2002, '场次管理',     'BUTTON', NULL, NULL, 'adm:event:session',            NULL,  6, 0),
  (2125, 2002, '活动复制',     'BUTTON', NULL, NULL, 'adm:event:copy',               NULL,  7, 0),
  (2126, 2002, '活动审核',     'BUTTON', NULL, NULL, 'adm:event:review',             NULL,  8, 0),

  -- ---------- tickettype（8）----------
  (2127, 2003, '票种查看',     'BUTTON', NULL, NULL, 'adm:tickettype:view',          NULL,  1, 0),
  (2128, 2003, '新增票种',     'BUTTON', NULL, NULL, 'adm:tickettype:create',        NULL,  2, 0),
  (2129, 2003, '编辑票种',     'BUTTON', NULL, NULL, 'adm:tickettype:update',        NULL,  3, 0),
  (2130, 2003, '开售停售',     'BUTTON', NULL, NULL, 'adm:tickettype:status',        NULL,  4, 0),
  (2131, 2003, '库存调整',     'BUTTON', NULL, NULL, 'adm:tickettype:stock',         NULL,  5, 0),
  (2132, 2003, '场次绑定',     'BUTTON', NULL, NULL, 'adm:tickettype:bind',          NULL,  6, 0),
  (2133, 2003, '排序调整',     'BUTTON', NULL, NULL, 'adm:tickettype:sort',          NULL,  7, 0),
  (2134, 2003, '批量操作',     'BUTTON', NULL, NULL, 'adm:tickettype:batch',         NULL,  8, 0),

  -- ---------- order（5）----------
  (2135, 2004, '订单查看',     'BUTTON', NULL, NULL, 'adm:order:view',               NULL,  1, 0),
  (2136, 2004, '关闭订单',     'BUTTON', NULL, NULL, 'adm:order:close',              NULL,  2, 0),
  (2137, 2004, '订单导出',     'BUTTON', NULL, NULL, 'adm:order:export',             NULL,  3, 0),
  (2138, 2004, '订单备注',     'BUTTON', NULL, NULL, 'adm:order:remark',             NULL,  4, 0),
  (2139, 2004, '订单对账',     'BUTTON', NULL, NULL, 'adm:order:reconcile',          NULL,  5, 0),

  -- ---------- refund（4）----------
  (2140, 2005, '退款查看',     'BUTTON', NULL, NULL, 'adm:refund:view',              NULL,  1, 0),
  (2141, 2005, '客服初审',     'BUTTON', NULL, NULL, 'adm:refund:first-review',      NULL,  2, 0),
  (2142, 2005, '财务复核',     'BUTTON', NULL, NULL, 'adm:refund:final-review',      NULL,  3, 0),
  (2143, 2005, '退款执行',     'BUTTON', NULL, NULL, 'adm:refund:execute',           NULL,  4, 0),

  -- ---------- verify（3）----------
  (2144, 2006, '扫码核销',     'BUTTON', NULL, NULL, 'adm:verify:scan',              NULL,  1, 0),
  (2145, 2006, '核销记录',     'BUTTON', NULL, NULL, 'adm:verify:view',              NULL,  2, 0),
  (2146, 2006, '撤销核销',     'BUTTON', NULL, NULL, 'adm:verify:revoke',            NULL,  3, 0),

  -- ---------- signup（6）----------
  (2147, 2007, '报名查看',     'BUTTON', NULL, NULL, 'adm:signup:view',              NULL,  1, 0),
  (2148, 2007, '报名项目',     'BUTTON', NULL, NULL, 'adm:signup:item',              NULL,  2, 0),
  (2149, 2007, '报名审核',     'BUTTON', NULL, NULL, 'adm:signup:audit',             NULL,  3, 0),
  (2150, 2007, '材料下载',     'BUTTON', NULL, NULL, 'adm:signup:material:download', NULL,  4, 0),
  (2151, 2007, '报名签到',     'BUTTON', NULL, NULL, 'adm:signup:checkin',           NULL,  5, 0),
  (2152, 2007, '报名导出',     'BUTTON', NULL, NULL, 'adm:signup:export',            NULL,  6, 0),

  -- ---------- message（5）----------
  (2153, 2008, '留言查看',     'BUTTON', NULL, NULL, 'adm:message:view',             NULL,  1, 0),
  (2154, 2008, '留言审核',     'BUTTON', NULL, NULL, 'adm:message:audit',            NULL,  2, 0),
  (2155, 2008, '敏感词库',     'BUTTON', NULL, NULL, 'adm:message:sensitive',        NULL,  3, 0),
  (2156, 2008, '举报处置',     'BUTTON', NULL, NULL, 'adm:message:report',           NULL,  4, 0),
  (2157, 2008, '回复置顶',     'BUTTON', NULL, NULL, 'adm:message:reply',            NULL,  5, 0),

  -- ---------- user（6）----------
  (2158, 2009, '用户查看',     'BUTTON', NULL, NULL, 'adm:user:view',                NULL,  1, 0),
  (2159, 2009, '实名脱敏查看', 'BUTTON', NULL, NULL, 'adm:user:realname:view',       NULL,  2, 0),
  (2160, 2009, '实名明文查看', 'BUTTON', NULL, NULL, 'adm:user:realname:reveal',     NULL,  3, 0),
  (2161, 2009, '封禁解封',     'BUTTON', NULL, NULL, 'adm:user:ban',                 NULL,  4, 0),
  (2162, 2009, '用户导出',     'BUTTON', NULL, NULL, 'adm:user:export',              NULL,  5, 0),
  (2163, 2009, '实名访问审计', 'BUTTON', NULL, NULL, 'adm:user:realname:audit',      NULL,  6, 0),

  -- ---------- marketing（6）----------
  (2164, 2010, '优惠券查看',   'BUTTON', NULL, NULL, 'adm:marketing:coupon:view',    NULL,  1, 0),
  (2165, 2010, '优惠券维护',   'BUTTON', NULL, NULL, 'adm:marketing:coupon:edit',    NULL,  2, 0),
  (2166, 2010, '优惠券发放',   'BUTTON', NULL, NULL, 'adm:marketing:coupon:grant',   NULL,  3, 0),
  (2167, 2010, '兑换码查看',   'BUTTON', NULL, NULL, 'adm:marketing:redeem:view',    NULL,  4, 0),
  (2168, 2010, '兑换码生成',   'BUTTON', NULL, NULL, 'adm:marketing:redeem:generate',NULL,  5, 0),
  (2169, 2010, '兑换码导出',   'BUTTON', NULL, NULL, 'adm:marketing:redeem:export',  NULL,  6, 0),

  -- ---------- report（6）----------
  (2170, 2011, '销售日报',     'BUTTON', NULL, NULL, 'adm:report:sales',             NULL,  1, 0),
  (2171, 2011, '场次报表',     'BUTTON', NULL, NULL, 'adm:report:session',           NULL,  2, 0),
  (2172, 2011, '退款报表',     'BUTTON', NULL, NULL, 'adm:report:refund',            NULL,  3, 0),
  (2173, 2011, '核销报表',     'BUTTON', NULL, NULL, 'adm:report:verify',            NULL,  4, 0),
  (2174, 2011, '支付对账',     'BUTTON', NULL, NULL, 'adm:report:reconcile',         NULL,  5, 0),
  (2175, 2011, '报表导出',     'BUTTON', NULL, NULL, 'adm:report:export',            NULL,  6, 0),

  -- ---------- cms（7）----------
  (2176, 2012, 'Banner 查看',  'BUTTON', NULL, NULL, 'adm:cms:banner:view',          NULL,  1, 0),
  (2177, 2012, 'Banner 维护',  'BUTTON', NULL, NULL, 'adm:cms:banner:edit',          NULL,  2, 0),
  (2180, 2012, '客服配置查看', 'BUTTON', NULL, NULL, 'adm:cms:config:view',          NULL,  3, 0),
  (2181, 2012, '客服配置维护', 'BUTTON', NULL, NULL, 'adm:cms:config:edit',          NULL,  4, 0),
  (2178, 2012, '公告查看',     'BUTTON', NULL, NULL, 'adm:cms:notice:view',          NULL,  5, 0),
  (2179, 2012, '公告维护',     'BUTTON', NULL, NULL, 'adm:cms:notice:edit',          NULL,  6, 0),
  (2182, 2012, '协议维护',     'BUTTON', NULL, NULL, 'adm:cms:agreement:edit',       NULL,  7, 0),

  -- ---------- dashboard（2）----------
  (2183, 2013, '数据看板',     'BUTTON', NULL, NULL, 'adm:dashboard:view',           NULL,  1, 0),
  (2184, 2013, '巡场看板',     'BUTTON', NULL, NULL, 'adm:dashboard:patrol',         NULL,  2, 0);


-- =====================================================================
-- 五、角色 → 权限映射
--     口径来源：docs/API-CONTRACT-ADMIN.md §7.3（预置角色权限包）
--               + §7.1（角色 × 接口矩阵）
--     凡文档未列、但按「最小可用」明显必需的权限，均以行内注释单独标注，便于评审。
-- =====================================================================

-- ---------- 5.1 SUPER_ADMIN：全部菜单 ----------
-- 说明：超管的鉴权链对 is_super=1 直接放行、不读权限集合，但前端菜单树仍按本映射渲染，
--       因此必须插满，否则超管登录后看不到任何菜单。
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1001 * 100000 + m.`id`, 1001, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0;

-- ---------- 5.2 OPERATOR：运营 ----------
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1002 * 100000 + m.`id`, 1002, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND m.`menu_type` = 'BUTTON'
  AND m.`perm_code` IN (
    -- 活动、票种：文档为 adm:event:* / adm:tickettype:*，全量授予
    'adm:event:view', 'adm:event:create', 'adm:event:update', 'adm:event:delete',
    'adm:event:publish', 'adm:event:session', 'adm:event:copy', 'adm:event:review',
    'adm:tickettype:view', 'adm:tickettype:create', 'adm:tickettype:update', 'adm:tickettype:status',
    'adm:tickettype:stock', 'adm:tickettype:bind', 'adm:tickettype:sort', 'adm:tickettype:batch',
    -- 订单：文档列 close / export；view 为操作前置，按最小可用补充
    'adm:order:view', 'adm:order:close', 'adm:order:export',
    -- 退款：仅初审；文档明确不含 final-review
    'adm:refund:view', 'adm:refund:first-review',
    -- 核销：文档列 revoke；§7.1 中运营对核销接口为 ●，故补 scan / view
    'adm:verify:scan', 'adm:verify:view', 'adm:verify:revoke',
    -- 报名、留言、营销、CMS：全量
    'adm:signup:view', 'adm:signup:item', 'adm:signup:audit',
    'adm:signup:material:download', 'adm:signup:checkin', 'adm:signup:export',
    'adm:message:view', 'adm:message:audit', 'adm:message:sensitive',
    'adm:message:report', 'adm:message:reply',
    'adm:marketing:coupon:view', 'adm:marketing:coupon:edit', 'adm:marketing:coupon:grant',
    'adm:marketing:redeem:view', 'adm:marketing:redeem:generate', 'adm:marketing:redeem:export',
    'adm:cms:banner:view', 'adm:cms:banner:edit', 'adm:cms:notice:view', 'adm:cms:notice:edit',
    'adm:cms:config:view', 'adm:cms:config:edit', 'adm:cms:agreement:edit',
    -- 用户：文档仅明确「不含 realname:view/reveal」，故授只读的 view
    'adm:user:view',
    -- 报表：仅销售与核销（不含 session / refund / reconcile / export）
    'adm:report:sales', 'adm:report:verify',
    -- 看板：全量
    'adm:dashboard:view', 'adm:dashboard:patrol'
  );

-- ---------- 5.3 AUDITOR：审核员 ----------
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1003 * 100000 + m.`id`, 1003, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND m.`menu_type` = 'BUTTON'
  AND m.`perm_code` IN (
    -- 报名：查看 / 项目 / 审核 / 材料下载 / 签到（不含 export）
    'adm:signup:view', 'adm:signup:item', 'adm:signup:audit',
    'adm:signup:material:download', 'adm:signup:checkin',
    -- 留言：查看 / 审核 / 举报处置 / 敏感词库（不含 reply）
    'adm:message:view', 'adm:message:audit', 'adm:message:report', 'adm:message:sensitive',
    -- 用户：仅查看；文档明确「不含实名查看/明文」
    'adm:user:view',
    -- 看板：仅总览（不含巡场）
    'adm:dashboard:view'
  );

-- ---------- 5.4 FINANCE：财务 ----------
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1004 * 100000 + m.`id`, 1004, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND m.`menu_type` = 'BUTTON'
  AND m.`perm_code` IN (
    -- 订单：查看 / 导出
    'adm:order:view', 'adm:order:export',
    -- 退款：两级审批 + 执行，全量
    'adm:refund:view', 'adm:refund:first-review', 'adm:refund:final-review', 'adm:refund:execute',
    -- 报表：全量（含支付对账与导出）
    'adm:report:sales', 'adm:report:session', 'adm:report:refund',
    'adm:report:verify', 'adm:report:reconcile', 'adm:report:export',
    -- 票种：仅查看（不含任何写操作）
    'adm:tickettype:view',
    -- 用户：查看 + 实名脱敏 + 实名明文 + 实名访问审计
    'adm:user:view', 'adm:user:realname:view', 'adm:user:realname:reveal', 'adm:user:realname:audit'
  );

-- ---------- 5.5 VERIFIER：核销员 ----------
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1005 * 100000 + m.`id`, 1005, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND m.`menu_type` = 'BUTTON'
  AND m.`perm_code` IN (
    -- 仅核销相关；文档明确「无 adm:verify:revoke」
    'adm:verify:scan', 'adm:verify:view',
    'adm:dashboard:patrol'
  );

-- ---------- 5.6 VIEWER：只读观察者 ----------
-- 构造方式：所有以 :view 结尾的权限，排除系统管理模块与实名脱敏查看；
--           另补报表类只读权限（report 模块的权限标识不以 :view 结尾）与敏感词库查看。
-- 排除项对齐 §7.3「无任何写权限、无任何导出权限」与 §7.1 中 VIEWER 列为 — 的接口。
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1006 * 100000 + m.`id`, 1006, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND m.`menu_type` = 'BUTTON'
  AND (
        (m.`perm_code` LIKE 'adm:%:view'
         AND m.`perm_code` NOT LIKE 'adm:system:%'
         AND m.`perm_code` <> 'adm:user:realname:view')
     OR m.`perm_code` IN (
          'adm:report:sales', 'adm:report:session', 'adm:report:refund',
          'adm:report:verify', 'adm:report:reconcile',
          'adm:message:sensitive'
        )
      );

-- ---------- 5.7 为上述 5 个非超管角色补齐「模块目录」节点 ----------
-- 规则：只要该角色在某个模块下拥有至少一个权限点，就授予该模块的 DIR 节点，
--       否则前端菜单树会缺少父节点而渲染不出子项。
-- 依赖顺序：必须在 5.2 ~ 5.6 的按钮权限插入之后执行。
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT r.`id` * 100000 + m.`id`, r.`id`, m.`id`, 1
FROM `admin_role` r
JOIN `admin_menu` m ON m.`parent_id` = 0 AND m.`menu_type` = 'DIR' AND m.`deleted` = 0
WHERE r.`id` IN (1002, 1003, 1004, 1005, 1006)
  AND r.`deleted` = 0
  AND EXISTS (
        SELECT 1
        FROM `admin_role_menu` rm
        JOIN `admin_menu` child ON child.`id` = rm.`menu_id`
        WHERE rm.`role_id` = r.`id`
          AND child.`parent_id` = m.`id`
      );


-- =====================================================================
-- 六、超管账号 → 角色
-- =====================================================================
INSERT INTO `admin_user_role` (`id`, `admin_user_id`, `role_id`, `created_by`)
VALUES (1, 1, 1001, 1);
