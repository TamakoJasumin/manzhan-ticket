-- =====================================================================
-- V14__c_demo_seed_banner.sql
-- ---------------------------------------------------------------------
-- 项目代号 : manzhan_ticket
-- 执行方   : 仅 manzhan-api-admin（Flyway 唯一执行方，见 docs/ARCHITECTURE.md §9）
--
-- ⚠️ 为什么编号是 V14 而不是 V2 / V13（落笔前请先读，避免将来"顺手改成 V2"）：
--   工作区正处于一次**迁移历史压平**改造中：V1~V13 被合并为单份
--   `V1__baseline.sql`（40 表 + 全部种子 = 原 V1~V13 内容的并集）。
--   该改动**尚未提交**，因此存在两种可能的世界：
--     ① 压平落地 → 迁移历史只剩 V1，下一个可用编号是 V2；
--     ② 压平被回滚 → V1~V13 回归，其中 **V13 = 核销台权限点**
--        （2193 adm:verify:view:all / 2194 adm:pass:scan / 2195 adm:pass:identity）。
--   **取 V14 在两种世界下都安全**：Flyway 允许版本号跳号（gap），
--   而若取 V13，一旦压平被回滚就会与 `V13__verify_console_perms_and_pass_scan`
--   撞版本号（Flyway 直接报 duplicate version）；若取 V2，一旦压平落地
--   又与将来的 V2 抢号。
--
-- 背景（2026-10-09 「小程序首页看不到 Banner」排查）：
--   C 端 Banner 链路**代码全通**，逐环实测结论：
--     ① 前端 pages/index/index.wxml swiper —— 有，且空数组时整块不渲染
--        （`wx:if="{{banners.length}}"`，T05-01 的验收设计，避免留白块）；
--     ② services/event.js#banners —— 请求 GET /api/banners，skipAuth；
--     ③ BannerController —— 存在，且 /api/banners 已在免登录白名单；
--     ④ PublicBannerService#list —— 正确过滤 status=ONLINE + position；
--     ⑤ **banner 表里没有一条 C 端可见的记录** ← 真正的根因。
--   实测当时库里仅 5 条历史 E2E 测试残留，且**两条过滤条件全部不满足**：
--     · position 全为 'HOME'（合法值是 HOME_TOP / EVENT_DETAIL / SIGNUP_TOP，
--       管理端下拉里根本没有 'HOME' —— 那是 notice 表的取值）；
--     · status 全为 'OFFLINE'；
--     · 且 5 条中 4 条 deleted=1。
--   ⇒ `WHERE status='ONLINE' AND position='HOME_TOP'` 命中 0 行 →
--     接口返回 `list: []` → 前端按设计整块不渲染。
--     **行为完全符合设计，不是代码 bug，而是没有可用数据。**
--
--   连带发现：压平后的 `V1__baseline.sql` 种了 event / event_session /
--   ticket_type / dict_*，**唯独漏了 banner**（表建了、Banner 管理菜单
--   2176 / 2177 / 2230 也种了，就是一条展示数据都没有）。
--
-- 本迁移只做一件事：种入 **4 条已上线 Banner**（覆盖三个展示位）。
--
-- ⚠️ 纪律一：只新增，不改任何已有迁移
--   Flyway 已执行的迁移**严禁修改**（校验和不一致会导致 validate 失败、
--   且已应用的环境不会重跑）。本文件是新增而非改动。
--
-- ⚠️ 纪律二：幂等安全（可重复执行不报错）
--   采用 **INSERT IGNORE** + 固定主键 id，理由与 V12 完全一致：
--     · MySQL 8 与 MariaDB 的**共同子集**（ON DUPLICATE KEY UPDATE 的
--       新旧语法在两库上无法取交集，V12 注释已论证）；
--     · 重复执行时主键冲突被忽略，first-run 写入、后续是 no-op。
--     ⚠️ 代价：INSERT IGNORE 不会「更新」已存在的同 id 行。若本文件曾被
--       执行过旧版本再改内容，需先 DELETE 再重跑（开发期一次性动作）。
--
-- ⚠️ 纪律三：不新增任何表 / 列 / 索引，零 DDL。
--
-- ⚠️ 纪律四：id 段隔离
--   baseline 已占用 9001xxxx（event）/ 9002xxxx（event_session）/
--   9003xxxx（ticket_type）/ 9004xxxx / 9005xxxx（dict），
--   本迁移取 **9006xxxx**，与将来任何真实数据的雪花 ID 都不会碰撞。
--   （实测 baseline 现有 id 最大段止于 9005000000000000007。）
--
-- ⚠️ 纪律五：本地 MariaDB 12.1、线上 MySQL 8
--   只用共同语法：INSERT IGNORE / NOW()。
-- =====================================================================


-- =====================================================================
-- 一、首页顶部 Banner（HOME_TOP）—— 2 条
-- ---------------------------------------------------------------------
-- 字段取值依据：
--   status     = 'ONLINE'      PublicBannerService 只返回 ONLINE；OFFLINE 一条不下发
--   jump_type  = 'EVENT'       首页两条均可点进活动详情（演示闭环入口）
--   event_id   = 冗余统计字段（jump_type=EVENT 时），与 jump_value 同值
--   sort       = 10 / 20       运营视角「第 1 张」= 数值最小，升序即轮播顺序
--   image_url  = 'demo://banner/<key>'  ★ 见下方「演示图片口径」
--   title≤ 128与 event.title 同量级，不超限
--   start_time = NULL,end_time = NULL
--                **刻意不设生效窗口**：PublicBannerService 只按 status 过滤、
--                不判时间窗；此处留空= 永不过期，避免「种了但过期」的老问题。
--   version= 0 / deleted = 0   与其他种子一致
--
-- ★ 演示图片口径（2026-10-09 追加，务必先读）：
--   本列**不能**直接存包内图片的 data URI ——
--     `image_url` 是 VARCHAR(512)，而一张 750x280 的 base64 内联 SVG 约 1330 字符，
--     **物理上装不下**（写入会被静默截断，得到一张半截图）。
--   仓库内又无可用位图，且 manzhan-miniapp/components/assets.js 明令
--     **禁止位图直塞主包**（2MB 主包限制），统一走 base64 内联 SVG。
--   故此处只存**短标记** `demo://banner/<key>`：
--     库内标记                      → 小程序渲染值
--     demo://banner/summer          → assets.bannerSummer
--     demo://banner/winter          → assets.bannerWinter
--     demo://banner/verify-notice   → assets.bannerVerifyNotice
--     demo://banner/coser-signup    → assets.bannerCoserSignup
--   解析在 manzhan-miniapp/utils/banner.js#resolveImage 完成。
--
--   ⚠️ 这是**演示期临时桥**，不是长期形态：
--      运营在管理端 CMS-02 配上真实 CDN 图片后，本列存 https 地址，
--      resolveImage 对非 `demo://` 前缀**原样透传**，本机制自动旁路。
--      上线前须把本迁移种的 4 条换成真实图片地址（或直接 OFFLINE 掉）。
-- =====================================================================

INSERT IGNORE INTO `banner` (
  `id`, `title`, `image_url`,
  `position`, `jump_type`, `jump_value`, `event_id`,
  `start_time`, `end_time`, `sort`, `status`,
  `created_at`, `updated_at`,
  `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(
  9006000000000000001,
  '夏日漫展·幻境嘉年华',
  'demo://banner/summer',
  'HOME_TOP',
  'EVENT',
  '9001000000000000001',
  9001000000000000001,
  NULL, NULL,
  10,
  'ONLINE',
  NOW(), NOW(),
  NULL, NULL, 0, 0
),
(
  9006000000000000002,
  '冬日漫展·星光剧场',
  'demo://banner/winter',
  'HOME_TOP',
  'EVENT',
  '9001000000000000002',
  9001000000000000002,
  NULL, NULL,
  20,
  'ONLINE',
  NOW(), NOW(),
  NULL, NULL, 0, 0
);


-- =====================================================================
-- 二、活动详情页 Banner（EVENT_DETAIL）—— 1 条，不跳转
-- ---------------------------------------------------------------------
-- jump_type = 'NONE'：演示**一条不可跳的横幅**，用于验证前端
-- onTapBanner 的降级分支（无 eventId → toast「该推广位暂不支持跳转」）。
-- 前端 pages/index/index.wxml 只在首页渲染 swiper，本条供后续
-- 活动详情页接入时消费，属预置。
-- =====================================================================

INSERT IGNORE INTO `banner` (
  `id`, `title`, `image_url`,
  `position`, `jump_type`, `jump_value`, `event_id`,
  `start_time`, `end_time`, `sort`, `status`,
  `created_at`, `updated_at`,
  `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(
  9006000000000000003,
  '现场实名核验入场须知',
  'demo://banner/verify-notice',
  'EVENT_DETAIL',
  'NONE',
  NULL,
  NULL,
  NULL, NULL,
  10,
  'ONLINE',
  NOW(), NOW(),
  NULL, NULL, 0, 0
);


-- =====================================================================
-- 三、报名页顶部 Banner（SIGNUP_TOP）—— 1 条
-- ---------------------------------------------------------------------
-- 演示报名入口。start_time 刻意不设：报名类活动无开售期概念，
-- 且与上面两条保持「永不过期」的一致口径。
-- =====================================================================

INSERT IGNORE INTO `banner` (
  `id`, `title`, `image_url`,
  `position`, `jump_type`, `jump_value`, `event_id`,
  `start_time`, `end_time`, `sort`, `status`,
  `created_at`, `updated_at`,
  `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(
  9006000000000000004,
  'Coser 团体报名通道已开启',
  'demo://banner/coser-signup',
  'SIGNUP_TOP',
  'NONE',
  NULL,
  NULL,
  NULL, NULL,
  10,
  'ONLINE',
  NOW(), NOW(),
  NULL, NULL, 0, 0
);


-- =====================================================================
-- 四、核对 SELECT（迁移末尾自带验证，肉眼可查）
-- =====================================================================

SELECT `id`, `title`, `image_url`, `position`, `jump_type`, `jump_value`, `sort`, `status`
FROM `banner`
WHERE `id` BETWEEN 9006000000000000001 AND 9006000000000000004
ORDER BY `position`, `sort`;
-- 期望：4 行；HOME_TOP 2 行（sort 10/20）/ EVENT_DETAIL 1 行 / SIGNUP_TOP 1 行
-- image_url 应形如 demo://banner/<key>（4 个 key：summer / winter / verify-notice / coser-signup）
-- ⚠️ 若出现 https:// 地址，说明本迁移被改回了真实地址口径 —— 演示期会加载失败。
-- =====================================================================