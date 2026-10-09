-- =====================================================================
-- V15__c_demo_seed_cover.sql
-- ---------------------------------------------------------------------
-- 项目代号 : manzhan_ticket
-- 执行方   : 仅 manzhan-api-admin（Flyway 唯一执行方，见 docs/ARCHITECTURE.md §9）
--
-- 背景（2026-10-09 「补齐两端缺图」）：
--   V1__baseline 种的 2 个演示活动，`cover_url` 指向占位域名
--   `https://cdn.example-manzhan.cn/demo/event-*-cover.jpg` —— 该域名不存在，
--   小程序 `<image>` 全部加载失败：
--     · 首页列表卡片 → 灰底空块（wx:if 只判了「有无 coverUrl」，判不了「可达性」）
--     · 活动详情页 → 750x420 全宽灰块
--   同日 banner 已走「库内短标记 + 前端解析」桥（V14 + utils/demo-image.js），
--   封面与之**完全同范式**：`event.cover_url` 同为 VARCHAR(512)，装不下
--   base64 SVG（实测 3046 / 3326 字符），故库内改存 `demo://cover/<key>`：
--     demo://cover/summer → assets.coverSummer
--     demo://cover/winter → assets.coverWinter
--
--   ⚠️ 同为演示期临时桥：运营配真实 CDN 后本列存 https 地址，前端原样透传。
--      上线前须把本迁移种的 2 条换成真实图片地址。
--
-- ⚠️ 纪律一：为什么是 V15 的 UPDATE 而不是改 V1__baseline
--   Flyway 已执行的迁移**严禁修改**（校验和不一致会导致 validate 失败）。
--   baseline（rank 1）已在 2026-10-09 16:43:50 对本库执行过，只能追加。
--
-- ⚠️ 纪律二：幂等（可重复执行不报错、不重复生效）
--   WHERE 追加 `cover_url LIKE '%example-manzhan%'`：
--   首次执行命中 2 行改写；重复执行时该条件已不命中（值已变）→ **0 行 no-op**。
--   不用固定 id 兜底全改：万一运营已手工换成真实地址，固定 id 的 UPDATE 会
--   把真实地址**冲掉**——按「还是占位域名」作为前置条件才是安全的幂等口径。
--
-- ⚠️ 纪律三：零 DDL，不动任何表结构。
-- =====================================================================

-- ---------- 夏日漫展·幻境嘉年华（9001000000000000001）----------
UPDATE `event`
SET `cover_url` = 'demo://cover/summer'
WHERE `id` = 9001000000000000001
  AND `cover_url` LIKE '%example-manzhan%';

-- ---------- 冬日漫展·星光剧场（9001000000000000002）----------
UPDATE `event`
SET `cover_url` = 'demo://cover/winter'
WHERE `id` = 9001000000000000002
  AND `cover_url` LIKE '%example-manzhan%';

-- ---------- 核对 SELECT ----------
SELECT `id`, `title`, `cover_url`
FROM `event`
WHERE `id` IN (9001000000000000001, 9001000000000000002)
ORDER BY `id`;
-- 期望：2 行，cover_url 分别为 demo://cover/summer / demo://cover/winter
-- =====================================================================
