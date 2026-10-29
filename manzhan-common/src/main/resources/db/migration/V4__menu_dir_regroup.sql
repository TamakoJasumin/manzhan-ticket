-- =====================================================================
-- V4 菜单目录归组：17 个 DIR → 10 个（2026-10-28）
--
-- ## 为什么
--
-- 管理端侧边栏在 2026-10-28 由 16 组精简为 10 组（纯前端静态路由改动）。
-- 而 admin_menu 里的导航目录仍是老的 17 个 DIR，「系统管理 → 菜单权限」页的
-- 授权树与侧边栏对不上，配权限时按旧分组找页面。本迁移把库里的分组对齐。
--
-- ## 影响面（重要）
--
-- 前端**不消费** /auth/profile 的 menus 字段（侧边栏走静态路由），因此本迁移
-- 对运行时界面零影响。它改变的是：菜单权限页的树、角色授权的勾选粒度。
--
-- ## 只改结构，不改权限
--
-- - 不动 perm_code，不动 BUTTON 行本身，不动「角色 → BUTTON」绑定；
--   所以任何角色的**实际鉴权结果完全不变**。
-- - BUTTON 全部直接挂在 DIR 下（117 个都是），因此必须随 DIR 一起改 parent_id，
--   否则 buildTree 会把「父目录不存在的节点丢弃」，46 个权限点从授权树里消失。
-- - 合并后补充 3 条「角色 → 新父目录」绑定：这些角色原本绑了子页面却没有新父目录，
--   少这一条，它们的子菜单会从导航树里被整枝丢弃（已逐角色核算，见文末校验 SQL）。
--
-- ## 幂等性
--
-- 全部是按主键 UPDATE + ON DUPLICATE KEY UPDATE + 按主键 DELETE，重跑结果一致。
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1) 保留的 10 个 DIR：改名 + 重排（id 不变，故角色绑定天然沿用）
-- ---------------------------------------------------------------------
UPDATE `admin_menu` SET `menu_name` = '数据看板', `sort` = 1, `updated_by` = 1
 WHERE `id` = 2013 AND `menu_type` = 'DIR';
UPDATE `admin_menu` SET `menu_name` = '活动与票种', `sort` = 2, `updated_by` = 1
 WHERE `id` = 2002 AND `menu_type` = 'DIR';
UPDATE `admin_menu` SET `menu_name` = '订单与票券', `sort` = 3, `updated_by` = 1
 WHERE `id` = 2004 AND `menu_type` = 'DIR';
UPDATE `admin_menu` SET `menu_name` = '报名与志愿者', `sort` = 4, `updated_by` = 1
 WHERE `id` = 2007 AND `menu_type` = 'DIR';
UPDATE `admin_menu` SET `menu_name` = '现场与核销', `sort` = 5, `updated_by` = 1
 WHERE `id` = 2006 AND `menu_type` = 'DIR';
UPDATE `admin_menu` SET `menu_name` = '用户与实名', `sort` = 6, `updated_by` = 1
 WHERE `id` = 2009 AND `menu_type` = 'DIR';
UPDATE `admin_menu` SET `menu_name` = '内容运营', `sort` = 7, `updated_by` = 1
 WHERE `id` = 2012 AND `menu_type` = 'DIR';
UPDATE `admin_menu` SET `menu_name` = '营销资产', `sort` = 8, `updated_by` = 1
 WHERE `id` = 2010 AND `menu_type` = 'DIR';
UPDATE `admin_menu` SET `menu_name` = '报表与对账', `sort` = 9, `updated_by` = 1
 WHERE `id` = 2011 AND `menu_type` = 'DIR';
UPDATE `admin_menu` SET `menu_name` = '系统管理', `sort` = 10, `updated_by` = 1
 WHERE `id` = 2001 AND `menu_type` = 'DIR';

-- ---------------------------------------------------------------------
-- 2) MENU 改挂 + 组内重排（按前端侧边栏顺序）
--    2208「场次管理」保留在末尾：前端已无独立场次页（并入活动编辑的 Tab），
--    但该行仍被角色绑定，本次只归位不删除。
-- ---------------------------------------------------------------------
-- DIR 2013
UPDATE `admin_menu` SET `parent_id` = 2013, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2233 AND `menu_type` = 'MENU';
-- DIR 2002
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2207 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2209 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 3, `updated_by` = 1
 WHERE `id` = 2210 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 9, `updated_by` = 1
 WHERE `id` = 2208 AND `menu_type` = 'MENU';
-- DIR 2004
UPDATE `admin_menu` SET `parent_id` = 2004, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2211 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2004, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2234 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2004, `sort` = 3, `updated_by` = 1
 WHERE `id` = 2212 AND `menu_type` = 'MENU';
-- DIR 2007
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2216 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2217 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 3, `updated_by` = 1
 WHERE `id` = 2218 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 4, `updated_by` = 1
 WHERE `id` = 2244 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 5, `updated_by` = 1
 WHERE `id` = 2245 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 6, `updated_by` = 1
 WHERE `id` = 2248 AND `menu_type` = 'MENU';
-- DIR 2006
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2213 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2214 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 3, `updated_by` = 1
 WHERE `id` = 2215 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 4, `updated_by` = 1
 WHERE `id` = 2249 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 5, `updated_by` = 1
 WHERE `id` = 2255 AND `menu_type` = 'MENU';
-- DIR 2009
UPDATE `admin_menu` SET `parent_id` = 2009, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2221 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2009, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2222 AND `menu_type` = 'MENU';
-- DIR 2012
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2230 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2231 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 3, `updated_by` = 1
 WHERE `id` = 2232 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 4, `updated_by` = 1
 WHERE `id` = 2219 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 5, `updated_by` = 1
 WHERE `id` = 2220 AND `menu_type` = 'MENU';
-- DIR 2010
UPDATE `admin_menu` SET `parent_id` = 2010, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2223 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2010, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2224 AND `menu_type` = 'MENU';
-- DIR 2011
UPDATE `admin_menu` SET `parent_id` = 2011, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2225 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2011, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2226 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2011, `sort` = 3, `updated_by` = 1
 WHERE `id` = 2227 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2011, `sort` = 4, `updated_by` = 1
 WHERE `id` = 2228 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2011, `sort` = 5, `updated_by` = 1
 WHERE `id` = 2229 AND `menu_type` = 'MENU';
-- DIR 2001
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2201 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2202 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 3, `updated_by` = 1
 WHERE `id` = 2203 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 4, `updated_by` = 1
 WHERE `id` = 2204 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 5, `updated_by` = 1
 WHERE `id` = 2205 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 6, `updated_by` = 1
 WHERE `id` = 2206 AND `menu_type` = 'MENU';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 7, `updated_by` = 1
 WHERE `id` = 2235 AND `menu_type` = 'MENU';

-- ---------------------------------------------------------------------
-- 3) BUTTON 权限点改挂 + 组内重排（46 个来自被合并目录）
--    不改 perm_code；角色对这些权限点的绑定仍按 menu_id，全部沿用。
-- ---------------------------------------------------------------------
-- DIR 2013（2 个权限点）
UPDATE `admin_menu` SET `parent_id` = 2013, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2183 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2013, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2184 AND `menu_type` = 'BUTTON';
-- DIR 2002（16 个权限点）
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2119 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2120 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 3, `updated_by` = 1
 WHERE `id` = 2121 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 4, `updated_by` = 1
 WHERE `id` = 2122 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 5, `updated_by` = 1
 WHERE `id` = 2123 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 6, `updated_by` = 1
 WHERE `id` = 2124 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 7, `updated_by` = 1
 WHERE `id` = 2125 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 8, `updated_by` = 1
 WHERE `id` = 2126 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 9, `updated_by` = 1
 WHERE `id` = 2127 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 10, `updated_by` = 1
 WHERE `id` = 2128 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 11, `updated_by` = 1
 WHERE `id` = 2129 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 12, `updated_by` = 1
 WHERE `id` = 2130 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 13, `updated_by` = 1
 WHERE `id` = 2131 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 14, `updated_by` = 1
 WHERE `id` = 2132 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 15, `updated_by` = 1
 WHERE `id` = 2133 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2002, `sort` = 16, `updated_by` = 1
 WHERE `id` = 2134 AND `menu_type` = 'BUTTON';
-- DIR 2004（12 个权限点）
UPDATE `admin_menu` SET `parent_id` = 2004, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2135 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2004, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2136 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2004, `sort` = 3, `updated_by` = 1
 WHERE `id` = 2137 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2004, `sort` = 4, `updated_by` = 1
 WHERE `id` = 2138 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2004, `sort` = 5, `updated_by` = 1
 WHERE `id` = 2139 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2004, `sort` = 6, `updated_by` = 1
 WHERE `id` = 2185 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2004, `sort` = 7, `updated_by` = 1
 WHERE `id` = 2186 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2004, `sort` = 8, `updated_by` = 1
 WHERE `id` = 2187 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2004, `sort` = 9, `updated_by` = 1
 WHERE `id` = 2140 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2004, `sort` = 10, `updated_by` = 1
 WHERE `id` = 2141 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2004, `sort` = 11, `updated_by` = 1
 WHERE `id` = 2142 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2004, `sort` = 12, `updated_by` = 1
 WHERE `id` = 2143 AND `menu_type` = 'BUTTON';
-- DIR 2007（15 个权限点）
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2147 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2148 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 3, `updated_by` = 1
 WHERE `id` = 2149 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 4, `updated_by` = 1
 WHERE `id` = 2150 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 5, `updated_by` = 1
 WHERE `id` = 2151 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 6, `updated_by` = 1
 WHERE `id` = 2152 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 7, `updated_by` = 1
 WHERE `id` = 2236 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 8, `updated_by` = 1
 WHERE `id` = 2237 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 9, `updated_by` = 1
 WHERE `id` = 2238 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 10, `updated_by` = 1
 WHERE `id` = 2239 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 11, `updated_by` = 1
 WHERE `id` = 2240 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 12, `updated_by` = 1
 WHERE `id` = 2241 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 13, `updated_by` = 1
 WHERE `id` = 2242 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 14, `updated_by` = 1
 WHERE `id` = 2243 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2007, `sort` = 15, `updated_by` = 1
 WHERE `id` = 2247 AND `menu_type` = 'BUTTON';
-- DIR 2006（19 个权限点）
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2144 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2145 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 3, `updated_by` = 1
 WHERE `id` = 2146 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 4, `updated_by` = 1
 WHERE `id` = 2193 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 5, `updated_by` = 1
 WHERE `id` = 2194 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 6, `updated_by` = 1
 WHERE `id` = 2195 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 7, `updated_by` = 1
 WHERE `id` = 2246 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 8, `updated_by` = 1
 WHERE `id` = 2250 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 9, `updated_by` = 1
 WHERE `id` = 2251 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 10, `updated_by` = 1
 WHERE `id` = 2252 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 11, `updated_by` = 1
 WHERE `id` = 2253 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 12, `updated_by` = 1
 WHERE `id` = 2254 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 13, `updated_by` = 1
 WHERE `id` = 2256 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 14, `updated_by` = 1
 WHERE `id` = 2257 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 15, `updated_by` = 1
 WHERE `id` = 2258 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 16, `updated_by` = 1
 WHERE `id` = 2259 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 17, `updated_by` = 1
 WHERE `id` = 2260 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 18, `updated_by` = 1
 WHERE `id` = 2261 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2006, `sort` = 19, `updated_by` = 1
 WHERE `id` = 2262 AND `menu_type` = 'BUTTON';
-- DIR 2009（6 个权限点）
UPDATE `admin_menu` SET `parent_id` = 2009, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2158 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2009, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2159 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2009, `sort` = 3, `updated_by` = 1
 WHERE `id` = 2160 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2009, `sort` = 4, `updated_by` = 1
 WHERE `id` = 2161 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2009, `sort` = 5, `updated_by` = 1
 WHERE `id` = 2162 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2009, `sort` = 6, `updated_by` = 1
 WHERE `id` = 2163 AND `menu_type` = 'BUTTON';
-- DIR 2012（15 个权限点）
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2176 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2177 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 3, `updated_by` = 1
 WHERE `id` = 2180 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 4, `updated_by` = 1
 WHERE `id` = 2181 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 5, `updated_by` = 1
 WHERE `id` = 2178 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 6, `updated_by` = 1
 WHERE `id` = 2179 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 7, `updated_by` = 1
 WHERE `id` = 2182 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 8, `updated_by` = 1
 WHERE `id` = 2153 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 9, `updated_by` = 1
 WHERE `id` = 2154 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 10, `updated_by` = 1
 WHERE `id` = 2155 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 11, `updated_by` = 1
 WHERE `id` = 2156 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 12, `updated_by` = 1
 WHERE `id` = 2157 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 13, `updated_by` = 1
 WHERE `id` = 2188 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 14, `updated_by` = 1
 WHERE `id` = 2189 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2012, `sort` = 15, `updated_by` = 1
 WHERE `id` = 2190 AND `menu_type` = 'BUTTON';
-- DIR 2010（6 个权限点）
UPDATE `admin_menu` SET `parent_id` = 2010, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2164 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2010, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2165 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2010, `sort` = 3, `updated_by` = 1
 WHERE `id` = 2166 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2010, `sort` = 4, `updated_by` = 1
 WHERE `id` = 2167 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2010, `sort` = 5, `updated_by` = 1
 WHERE `id` = 2168 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2010, `sort` = 6, `updated_by` = 1
 WHERE `id` = 2169 AND `menu_type` = 'BUTTON';
-- DIR 2011（6 个权限点）
UPDATE `admin_menu` SET `parent_id` = 2011, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2170 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2011, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2171 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2011, `sort` = 3, `updated_by` = 1
 WHERE `id` = 2172 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2011, `sort` = 4, `updated_by` = 1
 WHERE `id` = 2173 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2011, `sort` = 5, `updated_by` = 1
 WHERE `id` = 2174 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2011, `sort` = 6, `updated_by` = 1
 WHERE `id` = 2175 AND `menu_type` = 'BUTTON';
-- DIR 2001（20 个权限点）
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 1, `updated_by` = 1
 WHERE `id` = 2101 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 2, `updated_by` = 1
 WHERE `id` = 2102 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 3, `updated_by` = 1
 WHERE `id` = 2103 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 4, `updated_by` = 1
 WHERE `id` = 2104 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 5, `updated_by` = 1
 WHERE `id` = 2105 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 6, `updated_by` = 1
 WHERE `id` = 2106 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 7, `updated_by` = 1
 WHERE `id` = 2107 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 8, `updated_by` = 1
 WHERE `id` = 2108 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 9, `updated_by` = 1
 WHERE `id` = 2109 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 10, `updated_by` = 1
 WHERE `id` = 2110 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 11, `updated_by` = 1
 WHERE `id` = 2111 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 12, `updated_by` = 1
 WHERE `id` = 2112 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 13, `updated_by` = 1
 WHERE `id` = 2113 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 14, `updated_by` = 1
 WHERE `id` = 2114 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 15, `updated_by` = 1
 WHERE `id` = 2115 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 16, `updated_by` = 1
 WHERE `id` = 2116 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 17, `updated_by` = 1
 WHERE `id` = 2117 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 18, `updated_by` = 1
 WHERE `id` = 2118 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 19, `updated_by` = 1
 WHERE `id` = 2191 AND `menu_type` = 'BUTTON';
UPDATE `admin_menu` SET `parent_id` = 2001, `sort` = 20, `updated_by` = 1
 WHERE `id` = 2192 AND `menu_type` = 'BUTTON';

-- ---------------------------------------------------------------------
-- 4) 补「角色 → 新父目录」绑定（不加则子菜单被整枝丢弃）
--    主键沿用种子约定 id = role_id * 100000 + menu_id；
--    ON DUPLICATE KEY UPDATE 只为幂等（唯一键 uk_role_menu 命中时不改任何值）。
-- ---------------------------------------------------------------------
-- 1003 → 2012：审核员绑了留言列表/敏感词库（原 2008），未绑内容管理
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
VALUES (100302012, 1003, 2012, 1)
ON DUPLICATE KEY UPDATE `menu_id` = `menu_id`;
-- 1004 → 2002：财务绑了票种列表/库存流水（原 2003），未绑活动管理
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
VALUES (100402002, 1004, 2002, 1)
ON DUPLICATE KEY UPDATE `menu_id` = `menu_id`;
-- 1006 → 2006：只读绑了现场事件（原 2017），未绑核销管理
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
VALUES (100602006, 1006, 2006, 1)
ON DUPLICATE KEY UPDATE `menu_id` = `menu_id`;

-- ---------------------------------------------------------------------
-- 5) 清掉指向被合并目录的角色绑定（目录即将删除，留着是悬空引用）
-- ---------------------------------------------------------------------
DELETE FROM `admin_role_menu` WHERE `menu_id` IN (2003, 2005, 2008, 2014, 2015, 2016, 2017);

-- ---------------------------------------------------------------------
-- 6) 逻辑删除被合并的 7 个 DIR
--    逻辑删（deleted = 1）而非物理删：保留 id 便于追溯，
--    MyBatis-Plus 全局 logic-delete 与导航 SQL 的 deleted = 0 都会自动过滤。
-- ---------------------------------------------------------------------
UPDATE `admin_menu`
   SET `deleted` = 1, `visible` = 0, `status` = 'DISABLED', `updated_by` = 1
 WHERE `menu_type` = 'DIR'
   AND `id` IN (2003, 2005, 2008, 2014, 2015, 2016, 2017);

-- =====================================================================
-- 校验（迁移后手工执行，期望值见注释）
-- =====================================================================
-- ① 可见 DIR 应为 10 个：
--    SELECT COUNT(*) FROM admin_menu WHERE menu_type='DIR' AND deleted=0 AND visible=1;  -- 10
-- ② 不得出现「父目录不在导航集合里」的 MENU/BUTTON（应为 0 行）：
--    SELECT c.id, c.menu_name, c.parent_id FROM admin_menu c
--     WHERE c.deleted = 0 AND c.parent_id <> 0
--       AND NOT EXISTS (SELECT 1 FROM admin_menu p
--                        WHERE p.id = c.parent_id AND p.deleted = 0);
-- ③ 权限点总数应仍为 117，且 perm_code 一个不少：
--    SELECT COUNT(*) FROM admin_menu WHERE menu_type='BUTTON' AND deleted=0;  -- 117
-- ④ 逐角色确认「有子项但无父目录」为 0（下面的 orphan_menus / orphan_buttons 都应为 0）：
--    SELECT rm.role_id,
--           SUM(c.menu_type='MENU'   AND p.id IS NULL) AS orphan_menus,
--           SUM(c.menu_type='BUTTON' AND p.id IS NULL) AS orphan_buttons
--      FROM admin_role_menu rm
--      JOIN admin_menu c ON c.id = rm.menu_id AND c.deleted = 0
--      LEFT JOIN admin_menu p ON p.id = c.parent_id AND p.deleted = 0
--     WHERE c.menu_type IN ('MENU','BUTTON')
--     GROUP BY rm.role_id;
