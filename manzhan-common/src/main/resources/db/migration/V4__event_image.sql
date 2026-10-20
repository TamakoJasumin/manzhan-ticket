-- ============================================================================
-- V4：活动详情图集（横屏多图）
--
-- 背景：详情页图头从「单张 3:4 封面 + 墨罩压字」改成「横屏多图横滑、不压字」。
-- 封面（event.cover_url）仍只用于列表 / 分享卡片（3:4 竖图），
-- 详情页改用本表的横图（16:9），两者用途不同，不合并。
--
-- 约定：
--  * sort 升序即展示顺序；管理端「整组替换」写入（先删后插），不做逐条 CRUD
--  * 图片地址与 event.cover_url 同口径：站内相对路径或外链，长度上限 512
--  * 单活动最多 9 张（应用层校验，DB 不设约束 —— 上限是产品规则不是数据完整性）
-- ============================================================================

CREATE TABLE IF NOT EXISTS `event_image` (
  `id`         bigint(20) unsigned NOT NULL COMMENT '雪花 ID',
  `event_id`   bigint(20) unsigned NOT NULL COMMENT '所属活动 event.id',
  `image_url`  varchar(512) NOT NULL COMMENT '图片地址（站内相对路径或外链）',
  `sort`       int(11) NOT NULL DEFAULT 0 COMMENT '展示顺序，升序',
  `created_by` bigint(20) unsigned DEFAULT NULL,
  `updated_by` bigint(20) unsigned DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT current_timestamp(),
  `updated_at` datetime NOT NULL DEFAULT current_timestamp() ON UPDATE current_timestamp(),
  `version`    bigint(20) NOT NULL DEFAULT 0,
  `deleted`    tinyint(4) NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  KEY `idx_event_image_event` (`event_id`, `sort`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='活动详情图集（横屏多图）';
