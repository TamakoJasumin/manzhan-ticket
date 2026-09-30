-- =====================================================================
-- V1__init_schema.sql
-- ---------------------------------------------------------------------
-- 项目代号   : manzhan_ticket
-- 数据库     : manzhan_ticket（C 端 manzhan-api-c 与管理端 manzhan-api-admin 共享单库）
-- 来源       : 由 docs/schema.sql 机械转换而来（docs/DATA-MODEL.md v1.0）
--              33 张表 + 33 个主键 + 113 个二级索引
--
-- 转换规则（仅做「去壳」，不改动任何 DDL 本体）：
--   1) 移除 SET NAMES utf8mb4              —— 字符集由 JDBC URL 与 spring.flyway.encoding 决定
--   2) 移除 CREATE DATABASE / USE          —— schema 由 JDBC URL 指定，迁移脚本不应建库
--   3) 移除 SET FOREIGN_KEY_CHECKS = 0/1   —— 本项目不建物理外键，该语句为空操作
--   4) CREATE TABLE IF NOT EXISTS → CREATE TABLE
--                                          —— 版本控制交给 Flyway；IF NOT EXISTS 会掩盖结构漂移
--   5) 保留全部表/列注释与末尾的「待补索引」清单
--
-- 执行方     : 仅 manzhan-api-admin（C 端不引入 Flyway，杜绝双进程重复迁移）
-- 重要约定   : 不建物理外键；金额一律 BIGINT 单位「分」；时间一律 DATETIME 秒级；
--              枚举以 VARCHAR 存字符串枚举名；逻辑删除字段 deleted 参与唯一键时置于末位。
-- 兼容性     : utf8mb4_0900_ai_ci 在 MySQL 8.0 与 MariaDB 12.1 上均已实测可用。
-- =====================================================================
-- =====================================================================
-- 一、用户域（2 张表）
-- =====================================================================

-- ---------- 01. user（微信用户，唯一写入方：C 端）----------
CREATE TABLE `user` (
  `id`               BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID（MyBatis-Plus ASSIGN_ID）',
  `user_no`          VARCHAR(20)      NOT NULL COMMENT '用户展示 ID（如 27435518445），全局唯一',
  `openid`           VARCHAR(64)      NOT NULL COMMENT '微信小程序 openid，唯一',
  `unionid`          VARCHAR(64)      DEFAULT NULL COMMENT '微信开放平台 unionid',
  `nickname`         VARCHAR(64)      DEFAULT NULL COMMENT '昵称，支持 emoji',
  `avatar_url`       VARCHAR(512)     DEFAULT NULL COMMENT '头像地址',
  `phone_cipher`     VARCHAR(512)     DEFAULT NULL COMMENT '手机号密文（AES-GCM），唯一可还原来源',
  `phone_hash`       CHAR(64)         DEFAULT NULL COMMENT '手机号 HMAC-SHA256（独立密钥），用于检索与去重',
  `phone_mask`       VARCHAR(20)      DEFAULT NULL COMMENT '手机号脱敏展示（138****8888）',
  `status`           VARCHAR(16)      NOT NULL DEFAULT 'NORMAL' COMMENT '用户状态：NORMAL 正常 / BANNED 已封禁 / CANCELLED 已注销',
  `ban_reason`       VARCHAR(255)     DEFAULT NULL COMMENT '封禁原因（ADM-J04）',
  `ban_until`        DATETIME         DEFAULT NULL COMMENT '封禁到期时间，NULL = 永久',
  `realname_verified` TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否已完成实名：0 否 / 1 是（冗余，加速购票前置校验）',
  `last_login_at`    DATETIME         DEFAULT NULL COMMENT '最近登录时间',
  `register_source`  VARCHAR(16)      NOT NULL DEFAULT 'MINIAPP' COMMENT '注册来源：MINIAPP 微信小程序',
  `created_at`       DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`       DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`       BIGINT UNSIGNED  DEFAULT NULL COMMENT '创建人，C 端写入为自身 user.id',
  `updated_by`       BIGINT UNSIGNED  DEFAULT NULL COMMENT '更新人，C 端写入为自身 user.id',
  `version`          BIGINT           NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`          TINYINT          NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_no` (`user_no`),
  UNIQUE KEY `uk_user_openid` (`openid`),
  KEY `idx_user_unionid` (`unionid`),
  KEY `idx_user_phone_hash` (`phone_hash`),
  KEY `idx_user_status_created` (`status`, `created_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '微信用户';


-- ---------- 02. realname（实名信息，唯一写入方：C 端）----------
-- 证件号三字段方案：id_card_cipher（密文，唯一可还原）/ id_card_hash（HMAC-SHA256，不可逆，用于唯一约束与限购累计）/ id_card_mask（脱敏展示）。禁止明文落库，见 DATA-MODEL.md 8.4。
CREATE TABLE `realname` (
  `id`              BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `user_id`         BIGINT UNSIGNED NOT NULL COMMENT '所属用户 user.id',
  `real_name_cipher` VARCHAR(512)    NOT NULL COMMENT '姓名密文（AES-GCM，与证件号同密钥域）',
  `real_name_mask`  VARCHAR(64)     NOT NULL COMMENT '姓名脱敏（张* / *三）',
  `id_type`         VARCHAR(32)     NOT NULL DEFAULT 'ID_CARD' COMMENT '证件类型：ID_CARD 居民身份证 / PASSPORT 护照 / HK_MACAO_PASS 港澳居民来往内地通行证 / TAIWAN_PASS 台湾居民来往大陆通行证 / FOREIGNER_PERM 外国人永久居留证 / OTHER 其他',
  `id_card_cipher`  VARCHAR(512)    NOT NULL COMMENT '证件号密文（AES-GCM），唯一可还原来源',
  `id_card_hash`    CHAR(64)        NOT NULL COMMENT '证件号 HMAC-SHA256（独立密钥），用于全局唯一约束、限购累计、去重检索',
  `id_card_mask`    VARCHAR(32)     NOT NULL COMMENT '证件号脱敏（110***********1234）',
  `verify_status`   VARCHAR(16)     NOT NULL DEFAULT 'UNVERIFIED' COMMENT '校验状态：UNVERIFIED 未校验 / VERIFIED 校验通过 / FAILED 校验失败',
  `verify_channel`  VARCHAR(32)     DEFAULT NULL COMMENT '校验渠道（人工 / 三方实名核验，具体服务待确认）',
  `verify_time`     DATETIME        DEFAULT NULL COMMENT '校验通过时间',
  `is_default`      TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否该用户默认实名：0 否 / 1 是（下单默认带入）',
  `last_used_at`    DATETIME        DEFAULT NULL COMMENT '最近一次用于购票或核销的时间',
  `created_at`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`      BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人，C 端写入为 user_id',
  `updated_by`      BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人，C 端写入为 user_id',
  `version`         BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`         TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_realname_user_id_card` (`user_id`, `id_card_hash`, `deleted`),
  KEY `idx_realname_id_card_hash` (`id_card_hash`),
  KEY `idx_realname_user_status` (`user_id`, `verify_status`),
  KEY `idx_realname_last_used` (`last_used_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '实名信息';
-- 逻辑外键: realname.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）


-- =====================================================================
-- 二、活动域（7 张表）
-- =====================================================================

-- ---------- 03. event（漫展活动，唯一写入方：管理端）----------
CREATE TABLE `event` (
  `id`            BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `title`         VARCHAR(128)    NOT NULL COMMENT '活动标题',
  `subtitle`      VARCHAR(255)    DEFAULT NULL COMMENT '副标题 / 一句话卖点',
  `cover_url`     VARCHAR(512)    NOT NULL COMMENT '封面图',
  `event_type`    VARCHAR(16)     NOT NULL DEFAULT 'TICKET' COMMENT '活动类型：TICKET 售票活动 / SIGNUP 报名活动 / MIXED 售票+报名',
  `start_time`    DATETIME        NOT NULL COMMENT '活动开始时间',
  `end_time`      DATETIME        NOT NULL COMMENT '活动结束时间',
  `city`          VARCHAR(64)     DEFAULT NULL COMMENT '城市',
  `venue`         VARCHAR(255)    DEFAULT NULL COMMENT '场馆名称',
  `address`       VARCHAR(512)    DEFAULT NULL COMMENT '详细地址',
  `longitude`     DECIMAL(10,7)   DEFAULT NULL COMMENT '经度，用于活动详情页地图导航（用户裁决保留）',
  `latitude`      DECIMAL(10,7)   DEFAULT NULL COMMENT '纬度，用于活动详情页地图导航（用户裁决保留）',
  `area`          VARCHAR(64)     DEFAULT NULL COMMENT '展馆面积（详情页展示，如 20000㎡）',
  `detail_rich`   MEDIUMTEXT      DEFAULT NULL COMMENT '活动详情富文本 HTML',
  `rule_tips`     TEXT            DEFAULT NULL COMMENT '规则提示条文案（购物车规则、按天购票提示）',
  `announcement`  TEXT            DEFAULT NULL COMMENT '活动级公告（高频变更，与 cms_config 公告区分）',
  `status`        VARCHAR(24)     NOT NULL DEFAULT 'DRAFT' COMMENT '活动状态：DRAFT 草稿 / PENDING_REVIEW 待审核 / ON_SALE 已上架 / OFF_SHELF 已下架 / FINISHED 已结束',
  `publish_time`  DATETIME        DEFAULT NULL COMMENT '上架时间',
  `off_shelf_time` DATETIME       DEFAULT NULL COMMENT '下架时间',
  `sort`          INT             NOT NULL DEFAULT 0 COMMENT '列表排序，值大者靠前',
  `view_count`    INT             NOT NULL DEFAULT 0 COMMENT '浏览量（异步累加，不参与事务）',
  `remark`        VARCHAR(255)    DEFAULT NULL COMMENT '管理端内部备注',
  `created_at`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`    BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`    BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`       BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`       TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  KEY `idx_event_status_sort` (`status`, `sort`, `start_time`),
  KEY `idx_event_time` (`start_time`, `end_time`),
  KEY `idx_event_title` (`title`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '漫展活动';


-- ---------- 04. event_session（活动场次 / 日期，唯一写入方：管理端）----------
CREATE TABLE `event_session` (
  `id`                  BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `event_id`            BIGINT UNSIGNED NOT NULL COMMENT '所属活动 event.id',
  `session_name`        VARCHAR(64)     NOT NULL COMMENT '场次名称（如 8月15日 / 8月15日 上午场）',
  `session_date`        DATE            NOT NULL COMMENT '场次日期（按天购票核心字段）',
  `start_time`          DATETIME        DEFAULT NULL COMMENT '场次开始时间',
  `end_time`            DATETIME        DEFAULT NULL COMMENT '场次结束时间',
  `capacity`            INT             DEFAULT NULL COMMENT '容量上限（用于上座率报表，未配置时报表显示「待配置」）',
  `checkin_rule`        VARCHAR(32)     NOT NULL DEFAULT 'DATE_MATCH' COMMENT '检票规则：DATE_MATCH 按日期匹配 / TIME_WINDOW 按时间窗匹配 / ANY_TIME 不限时段',
  `checkin_start_time`  DATETIME        DEFAULT NULL COMMENT '允许开始检票时间（TIME_WINDOW 规则生效）',
  `checkin_end_time`    DATETIME        DEFAULT NULL COMMENT '检票截止时间',
  `entry_limit_default` INT             NOT NULL DEFAULT 1 COMMENT '本场次默认入场次数上限（票种未单独配置时取此值）',
  `status`              VARCHAR(16)     NOT NULL DEFAULT 'ENABLED' COMMENT '场次状态：ENABLED 启用 / DISABLED 停用',
  `sort`                INT             NOT NULL DEFAULT 0 COMMENT '排序',
  `created_at`          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`          BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`          BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`             BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`             TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_event_session_date` (`event_id`, `session_date`, `session_name`, `deleted`),
  KEY `idx_session_event_status` (`event_id`, `status`, `sort`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '活动场次 / 日期';
-- 逻辑外键: event_session.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 05. ticket_type（票种，唯一写入方：管理端；库存字段仅 StockService 可改）----------
CREATE TABLE `ticket_type` (
  `id`                    BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `event_id`              BIGINT UNSIGNED NOT NULL COMMENT '所属活动 event.id',
  `session_id`            BIGINT UNSIGNED DEFAULT NULL COMMENT '绑定场次 event_session.id；NULL = 通用票（跨场次），非空 = 按天购票',
  `session_bind_type`     VARCHAR(16)     NOT NULL DEFAULT 'EVENT_WIDE' COMMENT '场次绑定类型：EVENT_WIDE 全场通用 / SINGLE_SESSION 单场次；与 session_id 空值语义一致',
  `name`                  VARCHAR(64)     NOT NULL COMMENT '票种名称（活动内唯一）',
  `ticket_category`       VARCHAR(32)     NOT NULL DEFAULT 'NORMAL' COMMENT '票种类别：NORMAL 普通票 / VIP 贵宾票 / PRESS 媒体票 / GUEST 嘉宾票',
  `price`                 BIGINT          NOT NULL DEFAULT 0 COMMENT '单价，单位「分」',
  `original_price`        BIGINT          DEFAULT NULL COMMENT '划线原价，单位「分」；NULL 表示不展示划线价',
  `price_desc`            VARCHAR(255)    DEFAULT NULL COMMENT '价格说明（如 含周边礼包）',
  `total_stock`           INT             NOT NULL DEFAULT 0 COMMENT '总库存（该票种可售上限）',
  `sold_stock`            INT             NOT NULL DEFAULT 0 COMMENT '已售库存（支付成功后累加）',
  `locked_stock`          INT             NOT NULL DEFAULT 0 COMMENT '锁定库存（下单未支付期间占用）',
  `available_stock`       INT             NOT NULL DEFAULT 0 COMMENT '可售库存 = total_stock - sold_stock - locked_stock，由 StockService 与 Redis 预扣协同维护，不得为负',
  `entry_limit`           INT             NOT NULL DEFAULT 1 COMMENT '入场次数上限：普通票 = 1，VIP 票 = N（产品决策 D5）',
  `sale_start_time`       DATETIME        DEFAULT NULL COMMENT '开售时间，NULL = 立即开售',
  `sale_end_time`         DATETIME        DEFAULT NULL COMMENT '停售时间，NULL = 不限',
  `limit_per_order`       INT             NOT NULL DEFAULT 6 COMMENT '每单上限（单笔订单最多购买数量，默认 6；支持一次为多位持证人购票，单张仍受 limit_per_idcard 约束）',
  `limit_per_idcard`      INT             NOT NULL DEFAULT 1 COMMENT '每身份证累计上限（按 realname.id_card_hash 累计）',
  `limit_per_user`        INT             DEFAULT NULL COMMENT '每账号累计上限，NULL = 不限账号维度（仅按身份证）',
  `limit_scope`           VARCHAR(32)     NOT NULL DEFAULT 'PER_TICKET_TYPE' COMMENT '限购累计口径：PER_EVENT 按活动 / PER_SESSION 按场次 / PER_TICKET_TYPE 按票种',
  `refund_rollback_stock` TINYINT(1)      NOT NULL DEFAULT 1 COMMENT '退款成功后是否回滚库存：0 否 / 1 是（对应 refund_apply.stock_rollback）',
  `description`           TEXT            DEFAULT NULL COMMENT '票种详情说明',
  `purchase_notice`       TEXT            DEFAULT NULL COMMENT '购票须知',
  `sort`                  INT             NOT NULL DEFAULT 0 COMMENT 'C 端票种标签展示顺序',
  `status`                VARCHAR(16)     NOT NULL DEFAULT 'DRAFT' COMMENT '票种状态：DRAFT 草稿 / ON_SALE 已开售 / OFF_SHELF 已停售 / SOLD_OUT 已售罄',
  `created_at`            DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`            DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`            BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`            BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`               BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号（库存并发控制核心）',
  `deleted`               TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ticket_type_name` (`event_id`, `session_id`, `name`, `deleted`),
  KEY `idx_tt_event_status_sort` (`event_id`, `status`, `sort`),
  KEY `idx_tt_session` (`session_id`),
  KEY `idx_tt_sale_time` (`sale_start_time`, `sale_end_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '票种';
-- 逻辑外键: ticket_type.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: ticket_type.session_id -> event_session.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 06. banner（首页推广位，唯一写入方：管理端）----------
CREATE TABLE `banner` (
  `id`         BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `title`      VARCHAR(128)    NOT NULL COMMENT '标题（后台标识 + 无障碍文案）',
  `image_url`  VARCHAR(512)    NOT NULL COMMENT '图片地址',
  `position`   VARCHAR(32)     NOT NULL DEFAULT 'HOME_TOP' COMMENT '展示位置：HOME_TOP 首页顶部 / EVENT_DETAIL 活动详情 / SIGNUP_TOP 报名页顶部',
  `jump_type`  VARCHAR(16)     NOT NULL DEFAULT 'NONE' COMMENT '跳转类型：EVENT 活动 / URL 外链 / PAGE 小程序页 / NONE 不跳转',
  `jump_value` VARCHAR(512)    DEFAULT NULL COMMENT '跳转目标（活动 ID / 外链 URL / 页面路径）',
  `event_id`   BIGINT UNSIGNED DEFAULT NULL COMMENT '关联活动 event.id（jump_type = EVENT 时冗余，便于统计）',
  `start_time` DATETIME        DEFAULT NULL COMMENT '生效开始时间',
  `end_time`   DATETIME        DEFAULT NULL COMMENT '生效结束时间',
  `sort`       INT             NOT NULL DEFAULT 0 COMMENT '轮播顺序',
  `status`     VARCHAR(16)     NOT NULL DEFAULT 'OFFLINE' COMMENT '状态：ONLINE 已上线 / OFFLINE 已下线',
  `created_at` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by` BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by` BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`    BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`    TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  KEY `idx_banner_pos_status_sort` (`position`, `status`, `sort`),
  KEY `idx_banner_time` (`start_time`, `end_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '首页推广位';
-- 逻辑外键: banner.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 07. cms_config（协议 / 客服 / 页面配置，唯一写入方：管理端）----------
CREATE TABLE `cms_config` (
  `id`             BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `config_key`     VARCHAR(64)     NOT NULL COMMENT '配置键，全局唯一（如 agreement.user / agreement.privacy / service.customer）',
  `config_name`    VARCHAR(128)    NOT NULL COMMENT '配置中文名',
  `config_group`   VARCHAR(32)     NOT NULL COMMENT '配置分组：AGREEMENT 协议文案 / CUSTOMER_SERVICE 客服配置 / PAGE 页面配置 / ANNOUNCEMENT 公告配置 / PAY 支付配置',
  `content`        MEDIUMTEXT      DEFAULT NULL COMMENT '配置内容（富文本 / 纯文本 / JSON）',
  `content_type`   VARCHAR(16)     NOT NULL DEFAULT 'TEXT' COMMENT '内容类型：TEXT 纯文本 / RICH_TEXT 富文本 HTML / JSON JSON 结构',
  `version_no`     VARCHAR(32)     DEFAULT NULL COMMENT '版本号（协议类配置必填，ADM-L04）',
  `effective_time` DATETIME        DEFAULT NULL COMMENT '生效时间（协议版本管理）',
  `status`         VARCHAR(16)     NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED 启用 / DISABLED 停用',
  `remark`         VARCHAR(255)    DEFAULT NULL COMMENT '备注',
  `created_at`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`     BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`     BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`        BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`        TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_cms_config_key` (`config_key`),
  KEY `idx_cms_config_group` (`config_group`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '协议文案 / 客服配置 / 页面配置';


-- ---------- 08. dict_type（字典类型，唯一写入方：管理端）----------
CREATE TABLE `dict_type` (
  `id`         BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `dict_code`  VARCHAR(64)     NOT NULL COMMENT '字典编码，全局唯一（如 order_status）',
  `dict_name`  VARCHAR(64)     NOT NULL COMMENT '字典名称（如 订单状态）',
  `is_system`  TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否系统内置：0 否 / 1 是（内置字典禁止删除，ADM-A07）',
  `status`     VARCHAR(16)     NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED 启用 / DISABLED 停用',
  `remark`     VARCHAR(255)    DEFAULT NULL COMMENT '备注',
  `created_at` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by` BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by` BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`    BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`    TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_dict_type_code` (`dict_code`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '字典类型';


-- ---------- 09. dict_data（字典项，唯一写入方：管理端）----------
CREATE TABLE `dict_data` (
  `id`           BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `dict_code`    VARCHAR(64)     NOT NULL COMMENT '所属字典编码（冗余，避免查字典项时回表 dict_type）',
  `dict_type_id` BIGINT UNSIGNED NOT NULL COMMENT '所属字典类型 dict_type.id',
  `label`        VARCHAR(64)     NOT NULL COMMENT '展示名（中文）',
  `value`        VARCHAR(64)     NOT NULL COMMENT '存储值（与业务表 VARCHAR 枚举名一致）',
  `sort`         INT             NOT NULL DEFAULT 0 COMMENT '排序',
  `css_class`    VARCHAR(32)     DEFAULT NULL COMMENT '前端标签样式（如 success / danger，对应 Arco Tag 类型）',
  `is_system`    TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否系统内置：0 否 / 1 是',
  `status`       VARCHAR(16)     NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED 启用 / DISABLED 停用',
  `remark`       VARCHAR(255)    DEFAULT NULL COMMENT '备注',
  `created_at`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`   BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`   BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`      BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`      TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_dict_data_code_value` (`dict_code`, `value`),
  KEY `idx_dict_data_type_sort` (`dict_type_id`, `status`, `sort`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '字典项';
-- 逻辑外键: dict_data.dict_type_id -> dict_type.id（不建物理外键，见 ARCHITECTURE.md §5）


-- =====================================================================
-- 三、交易域（6 张表）
-- =====================================================================

-- ---------- 10. cart（购物车头，唯一写入方：C 端）----------
-- 设计口径：一用户一活动一个购物车。
CREATE TABLE `cart` (
  `id`                BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `user_id`           BIGINT UNSIGNED NOT NULL COMMENT '用户 user.id',
  `event_id`          BIGINT UNSIGNED NOT NULL COMMENT '所属活动 event.id',
  `item_count`        INT             NOT NULL DEFAULT 0 COMMENT '明细行数',
  `total_quantity`    INT             NOT NULL DEFAULT 0 COMMENT '票券总数量（含未选中）',
  `selected_quantity` INT             NOT NULL DEFAULT 0 COMMENT '已选中数量（结算用）',
  `created_at`        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`        BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人，C 端写入为 user_id',
  `updated_by`        BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人，C 端写入为 user_id',
  `version`           BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`           TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_cart_user_event` (`user_id`, `event_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '购物车头';
-- 逻辑外键: cart.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: cart.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 11. cart_item（购物车明细，唯一写入方：C 端）----------
CREATE TABLE `cart_item` (
  `id`              BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `cart_id`         BIGINT UNSIGNED NOT NULL COMMENT '购物车 cart.id',
  `user_id`         BIGINT UNSIGNED NOT NULL COMMENT '用户 user.id（冗余，便于越权校验免回表）',
  `event_id`        BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id',
  `session_id`      BIGINT UNSIGNED DEFAULT NULL COMMENT '场次 event_session.id（通用票为空）',
  `ticket_type_id`  BIGINT UNSIGNED NOT NULL COMMENT '票种 ticket_type.id',
  `quantity`        INT             NOT NULL DEFAULT 1 COMMENT '数量',
  `selected`        TINYINT(1)      NOT NULL DEFAULT 1 COMMENT '是否勾选结算：0 否 / 1 是',
  `price_snapshot`  BIGINT          NOT NULL DEFAULT 0 COMMENT '加入购物车时的单价快照，单位「分」',
  `status`          VARCHAR(16)     NOT NULL DEFAULT 'VALID' COMMENT '明细状态：VALID 有效 / INVALID 已失效（票种停售 / 售罄 / 场次停用）',
  `invalid_reason`  VARCHAR(255)    DEFAULT NULL COMMENT '失效原因（C 端置灰展示）',
  `created_at`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`      BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人，C 端写入为 user_id',
  `updated_by`      BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人，C 端写入为 user_id',
  `version`         BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`         TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_cart_item` (`cart_id`, `ticket_type_id`, `session_id`, `deleted`),
  KEY `idx_cart_item_user` (`user_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '购物车明细';
-- 逻辑外键: cart_item.cart_id -> cart.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: cart_item.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: cart_item.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: cart_item.session_id -> event_session.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: cart_item.ticket_type_id -> ticket_type.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 12. order（订单主表，写入方：C 端创建/支付/取消，管理端关闭/退款流转）----------
CREATE TABLE `order` (
  `id`                BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `order_no`          VARCHAR(32)     NOT NULL COMMENT '订单号（展示 + 微信商户订单号），全局唯一',
  `user_id`           BIGINT UNSIGNED NOT NULL COMMENT '下单用户 user.id',
  `event_id`          BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id（订单仅属单活动，多活动需拆单）',
  `total_amount`      BIGINT          NOT NULL DEFAULT 0 COMMENT '订单总额，单位「分」',
  `discount_amount`   BIGINT          NOT NULL DEFAULT 0 COMMENT '优惠金额，单位「分」（本期营销券未定，默认 0）',
  `pay_amount`        BIGINT          NOT NULL DEFAULT 0 COMMENT '应付金额 = total_amount - discount_amount，单位「分」',
  `paid_amount`       BIGINT          NOT NULL DEFAULT 0 COMMENT '实付金额，单位「分」',
  `refunded_amount`   BIGINT          NOT NULL DEFAULT 0 COMMENT '累计已退金额，单位「分」；累加，支撑部分退款',
  `item_count`        INT             NOT NULL DEFAULT 0 COMMENT '票券总数量',
  `ticket_count`      INT             NOT NULL DEFAULT 0 COMMENT '已出票数量',
  `status`            VARCHAR(24)     NOT NULL DEFAULT 'PENDING_PAY' COMMENT '订单状态：PENDING_PAY 待支付 / PAID 已支付 / CLOSED 已关闭 / REFUND_APPLYING 退款处理中 / REFUNDED 已退款 / COMPLETED 已完成',
  `pay_type`          VARCHAR(16)     DEFAULT NULL COMMENT '支付方式：WXPAY 微信支付',
  `pay_time`          DATETIME        DEFAULT NULL COMMENT '支付成功时间',
  `expire_time`       DATETIME        NOT NULL COMMENT '支付截止时间（下单时间 + 超时分钟数，默认 15 分钟）',
  `close_time`        DATETIME        DEFAULT NULL COMMENT '关闭时间',
  `close_reason`      VARCHAR(255)    DEFAULT NULL COMMENT '关闭原因（超时未付 / 运营关单）',
  `finish_time`       DATETIME        DEFAULT NULL COMMENT '完成时间（全部票券核销或活动结束）',
  `contact_name`      VARCHAR(64)     DEFAULT NULL COMMENT '联系人（非实名，可空）',
  `contact_phone_mask` VARCHAR(20)    DEFAULT NULL COMMENT '联系人手机（脱敏存储）',
  `user_remark`       VARCHAR(255)    DEFAULT NULL COMMENT '用户备注',
  `admin_remark`      VARCHAR(500)    DEFAULT NULL COMMENT '客服内部备注（ADM-E07，用户不可见）',
  `source`            VARCHAR(16)     NOT NULL DEFAULT 'MINIAPP' COMMENT '订单来源：MINIAPP 微信小程序',
  `created_at`        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（下单日，报表聚合维度）',
  `updated_at`        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`        BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人（C 端为 user.id / 管理端为 admin_user.id）',
  `updated_by`        BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人（C 端为 user.id / 管理端为 admin_user.id）',
  `version`           BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号（状态机并发控制）',
  `deleted`           TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_order_no` (`order_no`),
  KEY `idx_order_user_status` (`user_id`, `status`, `created_at`),
  KEY `idx_order_status_expire` (`status`, `expire_time`),
  KEY `idx_order_event_pay_time` (`event_id`, `pay_time`, `status`),
  KEY `idx_order_created_at` (`created_at`),
  KEY `idx_order_status_created` (`status`, `created_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '订单主表（实名绑定在票级 ticket.realname_id，订单不绑实名）';
-- 逻辑外键: order.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: order.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 13. order_item（订单明细，唯一写入方：C 端）----------
CREATE TABLE `order_item` (
  `id`                   BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `order_id`             BIGINT UNSIGNED NOT NULL COMMENT '订单 order.id',
  `order_no`             VARCHAR(32)     NOT NULL COMMENT '订单号（冗余，便于按订单号直查明细）',
  `user_id`              BIGINT UNSIGNED NOT NULL COMMENT '用户 user.id（冗余）',
  `event_id`             BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id',
  `session_id`           BIGINT UNSIGNED DEFAULT NULL COMMENT '场次 event_session.id',
  `ticket_type_id`       BIGINT UNSIGNED NOT NULL COMMENT '票种 ticket_type.id',
  `ticket_type_name`     VARCHAR(64)     NOT NULL COMMENT '票种名快照',
  `session_name`         VARCHAR(64)     DEFAULT NULL COMMENT '场次名快照',
  `ticket_category`      VARCHAR(32)     NOT NULL DEFAULT 'NORMAL' COMMENT '票种类别快照：NORMAL 普通票 / VIP 贵宾票 / PRESS 媒体票 / GUEST 嘉宾票',
  `unit_price`           BIGINT          NOT NULL DEFAULT 0 COMMENT '单价快照，单位「分」',
  `quantity`             INT             NOT NULL DEFAULT 1 COMMENT '数量',
  `total_amount`         BIGINT          NOT NULL DEFAULT 0 COMMENT '小计，单位「分」',
  `ticket_count`         INT             NOT NULL DEFAULT 0 COMMENT '已出票数',
  `refund_quantity`      INT             NOT NULL DEFAULT 0 COMMENT '已退款数量',
  `entry_limit_snapshot` INT             NOT NULL DEFAULT 1 COMMENT '入场次数上限快照（出票时写入 ticket.entry_limit）',
  `created_at`           DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`           DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`           BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人（C 端为 user.id / 管理端为 admin_user.id）',
  `updated_by`           BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人（C 端为 user.id / 管理端为 admin_user.id）',
  `version`              BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`              TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  KEY `idx_oi_order` (`order_id`),
  KEY `idx_oi_order_no` (`order_no`),
  KEY `idx_oi_tt_event` (`ticket_type_id`, `event_id`),
  KEY `idx_oi_session` (`session_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '订单明细';
-- 逻辑外键: order_item.order_id -> order.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: order_item.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: order_item.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: order_item.session_id -> event_session.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: order_item.ticket_type_id -> ticket_type.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 14. payment_record（支付流水，唯一写入方：C 端）----------
CREATE TABLE `payment_record` (
  `id`               BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `order_id`         BIGINT UNSIGNED NOT NULL COMMENT '订单 order.id',
  `order_no`         VARCHAR(32)     NOT NULL COMMENT '订单号',
  `user_id`          BIGINT UNSIGNED NOT NULL COMMENT '用户 user.id',
  `out_trade_no`     VARCHAR(32)     NOT NULL COMMENT '商户订单号（对外唯一，一般 = order_no）',
  `transaction_id`   VARCHAR(64)     DEFAULT NULL COMMENT '微信支付交易号（回调幂等去重键，全局唯一）',
  `amount`           BIGINT          NOT NULL DEFAULT 0 COMMENT '支付金额，单位「分」',
  `pay_type`         VARCHAR(16)     NOT NULL DEFAULT 'WXPAY' COMMENT '支付方式：WXPAY 微信支付',
  `status`           VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT '流水状态：PENDING 待支付 / SUCCESS 支付成功 / FAIL 支付失败 / CLOSED 已关闭 / PARTIAL_REFUND 部分退款 / REFUNDED 已全额退款',
  `trade_state`      VARCHAR(32)     DEFAULT NULL COMMENT '微信原始交易状态（SUCCESS / NOTPAY / CLOSED / REFUND 等）',
  `openid`           VARCHAR(64)     DEFAULT NULL COMMENT '支付用户 openid',
  `bank_type`        VARCHAR(32)     DEFAULT NULL COMMENT '付款银行类型',
  `notify_id`        VARCHAR(64)     DEFAULT NULL COMMENT '微信回调通知 ID',
  `callback_content` TEXT            DEFAULT NULL COMMENT '回调原文（JSON 密文，排障用）',
  `callback_time`    DATETIME        DEFAULT NULL COMMENT '收到回调时间',
  `created_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人，C 端写入为 user_id',
  `updated_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人，C 端写入为 user_id',
  `version`          BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`          TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_payment_out_trade_no` (`out_trade_no`),
  UNIQUE KEY `uk_payment_transaction_id` (`transaction_id`),
  KEY `idx_pay_order` (`order_id`),
  KEY `idx_pay_status_callback` (`status`, `callback_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '支付流水';
-- 逻辑外键: payment_record.order_id -> order.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: payment_record.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 15. refund_apply（退款申请与审批流，C 端仅新增申请，管理端负责全部流转）----------
CREATE TABLE `refund_apply` (
  `id`                   BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `refund_no`            VARCHAR(32)     NOT NULL COMMENT '退款单号（展示），全局唯一',
  `order_id`             BIGINT UNSIGNED NOT NULL COMMENT '订单 order.id',
  `order_no`             VARCHAR(32)     NOT NULL COMMENT '订单号（冗余）',
  `user_id`              BIGINT UNSIGNED NOT NULL COMMENT '申请用户 user.id',
  `event_id`             BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id（冗余，便于按活动统计退款，ADM-M03）',
  `apply_amount`         BIGINT          NOT NULL DEFAULT 0 COMMENT '申请退款金额，单位「分」',
  `actual_amount`        BIGINT          DEFAULT NULL COMMENT '实际退款金额，单位「分」；复核时确定',
  `reason_type`          VARCHAR(32)     NOT NULL DEFAULT 'OTHER' COMMENT '退款原因类型：CHANGE_PLAN 行程有变 / BUY_MISTAKE 买错票种或场次 / EVENT_CHANGE 活动变更或取消 / DUPLICATE 重复购买 / OTHER 其他',
  `reason`               VARCHAR(500)    NOT NULL COMMENT '申请原因（用户填写）',
  `evidence_urls`        JSON            DEFAULT NULL COMMENT '凭证图片 URL 数组',
  `status`               VARCHAR(24)     NOT NULL DEFAULT 'APPLIED' COMMENT '退款状态：APPLIED 待初审 / FIRST_APPROVED 待复核 / APPROVED 复核通过 / REFUNDING 退款中 / REFUNDED 已退款 / FAILED 退款失败待人工 / REJECTED 已驳回',
  `first_reviewer_id`    BIGINT UNSIGNED DEFAULT NULL COMMENT '初审人 admin_user.id',
  `first_review_time`    DATETIME        DEFAULT NULL COMMENT '初审时间',
  `first_review_opinion` VARCHAR(500)    DEFAULT NULL COMMENT '初审意见',
  `final_reviewer_id`    BIGINT UNSIGNED DEFAULT NULL COMMENT '复核人 admin_user.id',
  `final_review_time`    DATETIME        DEFAULT NULL COMMENT '复核时间',
  `final_review_opinion` VARCHAR(500)    DEFAULT NULL COMMENT '复核意见',
  `out_refund_no`        VARCHAR(32)     DEFAULT NULL COMMENT '商户退款单号（对外唯一，微信退款 API 必填，一般 = refund_no）',
  `wx_refund_id`         VARCHAR(64)     DEFAULT NULL COMMENT '微信退款单号',
  `wx_refund_status`     VARCHAR(32)     DEFAULT NULL COMMENT '微信退款状态（SUCCESS / PROCESSING / CHANGE 等）',
  `refund_time`          DATETIME        DEFAULT NULL COMMENT '退款成功时间',
  `fail_reason`          VARCHAR(500)    DEFAULT NULL COMMENT '退款失败原因明细（REFUNDING 重试期间记录，重试耗尽后 status 转 FAILED）',
  `retry_count`          INT             NOT NULL DEFAULT 0 COMMENT '退款接口重试次数（失败后重试，成功才置 REFUNDED）',
  `stock_rollback`       TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否已回滚库存：0 否 / 1 是（库存回滚规则见 DATA-MODEL.md 8.3）',
  `remark`               VARCHAR(255)    DEFAULT NULL COMMENT '内部备注',
  `created_at`           DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`           DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`           BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人（C 端为 user.id / 管理端为 admin_user.id）',
  `updated_by`           BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人（管理端为 admin_user.id）',
  `version`              BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号（审批并发控制）',
  `deleted`              TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_refund_no` (`refund_no`),
  KEY `idx_refund_order` (`order_id`),
  KEY `idx_refund_status_created` (`status`, `created_at`),
  KEY `idx_refund_failed` (`status`, `retry_count`, `updated_at`),
  KEY `idx_refund_user` (`user_id`, `created_at`),
  KEY `idx_refund_reviewer` (`first_reviewer_id`, `final_reviewer_id`),
  KEY `idx_refund_event` (`event_id`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '退款申请与审批流';
-- 逻辑外键: refund_apply.order_id -> order.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: refund_apply.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: refund_apply.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: refund_apply.first_reviewer_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: refund_apply.final_reviewer_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）


-- =====================================================================
-- 四、票务域（5 张表）
-- =====================================================================

-- ---------- 16. ticket（电子票券，写入方：C 端出票/转让，管理端补发/作废/核销）----------
-- 多次入场语义（D5）：status = UNUSED 表示「仍可入场」，判定条件为 used_count < entry_limit；
-- 作废由 VOIDED 承载，EXPIRED 仅表示场次有效期届满的自然失效；作废原因见 void_reason。
-- 一证一票唯一性（用户裁决）：dedup_key 生成列 + 唯一索引 uk_ticket_identity，实现「同一证件（realname_id）
-- + 同场次（session_id，通用票以 0 为哨兵）+ 同票种类别（ticket_category）在有效期内最多一张票」；
-- EXPIRED / VOIDED 时 dedup_key 为 NULL（不参与唯一性），故退票 / 作废后可重新购票。
CREATE TABLE `ticket` (
  `id`               BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `ticket_no`        VARCHAR(32)     NOT NULL COMMENT '票券码（人可读，用于手工输码核销），全局唯一',
  `qr_token`         VARCHAR(128)    NOT NULL COMMENT '二维码签名串（含签名 / HMAC，防伪造）',
  `qr_version`       INT             NOT NULL DEFAULT 1 COMMENT '二维码版本号；补发时 +1，旧码失效（ADM-F03）',
  `user_id`          BIGINT UNSIGNED NOT NULL COMMENT '当前持有人 user.id',
  `order_id`         BIGINT UNSIGNED NOT NULL COMMENT '来源订单 order.id',
  `order_item_id`    BIGINT UNSIGNED NOT NULL COMMENT '来源订单明细 order_item.id',
  `event_id`         BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id',
  `session_id`       BIGINT UNSIGNED DEFAULT NULL COMMENT '场次 event_session.id（通用票为空）',
  `ticket_type_id`   BIGINT UNSIGNED NOT NULL COMMENT '票种 ticket_type.id',
  `ticket_type_name` VARCHAR(64)     NOT NULL COMMENT '票种名快照',
  `session_name`     VARCHAR(64)     DEFAULT NULL COMMENT '场次名快照',
  `ticket_category`  VARCHAR(32)     NOT NULL DEFAULT 'NORMAL' COMMENT '票种类别快照：NORMAL 普通票 / VIP 贵宾票 / PRESS 媒体票 / GUEST 嘉宾票',
  `realname_id`      BIGINT UNSIGNED NOT NULL COMMENT '持票人实名 realname.id（一票一证，一对一绑定；核销实名前置）',
  `realname_mask`    VARCHAR(64)     NOT NULL COMMENT '持票人姓名脱敏快照',
  `used_count`       INT             NOT NULL DEFAULT 0 COMMENT '已入场次数（每次核销 +1）',
  `entry_limit`      INT             NOT NULL DEFAULT 1 COMMENT '入场次数上限（下单 / 出票时快照自 ticket_type.entry_limit）',
  `status`           VARCHAR(16)     NOT NULL DEFAULT 'UNUSED' COMMENT '票券状态：UNUSED 待使用 / USED 已使用 / EXPIRED 已失效 / TRANSFERRING 转让中 / TRANSFERRED 已转让 / VOIDED 已作废',
  `void_reason`      VARCHAR(32)     DEFAULT NULL COMMENT '作废原因：REFUND 退款作废 / ADMIN_VOID 管理端作废；仅当 status = VOIDED 时非空',
  `void_admin_id`    BIGINT UNSIGNED DEFAULT NULL COMMENT '作废操作人 admin_user.id（退款作废为空，由退款流程触发）',
  `void_time`        DATETIME        DEFAULT NULL COMMENT '作废时间',
  `first_verify_time` DATETIME       DEFAULT NULL COMMENT '首次核销时间',
  `used_at`          DATETIME        DEFAULT NULL COMMENT '最近一次入场时间（VIP 多次入场时更新）',
  `expire_time`      DATETIME        DEFAULT NULL COMMENT '票券失效时间（一般 = 场次结束时间 / 活动结束时间）',
  `transfer_id`      BIGINT UNSIGNED DEFAULT NULL COMMENT '当前进行中的转让记录 transfer_record.id',
  `transfer_count`   INT             NOT NULL DEFAULT 0 COMMENT '已发起转让次数（含进行中与已完成），上限取业务参数 transfer_max_times（默认 1，可配置）',
  `source`           VARCHAR(16)     NOT NULL DEFAULT 'PURCHASE' COMMENT '票券来源：PURCHASE 购票 / GIFT 赠送 / TRANSFER 受让 / REDEEM 兑换 / COMPENSATE 客服补发',
  `dedup_key`        VARCHAR(80)     GENERATED ALWAYS AS (CASE WHEN `status` IN ('UNUSED','USED','TRANSFERRING','TRANSFERRED') THEN CONCAT(`realname_id`,'-',IFNULL(`session_id`,0),'-',`ticket_category`) ELSE NULL END) STORED COMMENT '一证一票唯一性辅助列：有效期内（status 为 UNUSED/USED/TRANSFERRING/TRANSFERRED）等于 realname_id-session_id(通用票以0为哨兵)-ticket_category，否则为 NULL；配合 uk_ticket_identity 实现同一证件+同场次+同票种类别最多一张有效票',
  `remark`           VARCHAR(255)    DEFAULT NULL COMMENT '备注（补发 / 作废说明）',
  `created_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人（C 端为 user.id / 管理端为 admin_user.id）',
  `updated_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人（C 端为 user.id / 管理端为 admin_user.id）',
  `version`          BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号（核销并发控制）',
  `deleted`          TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ticket_no` (`ticket_no`),
  UNIQUE KEY `uk_ticket_identity` (`dedup_key`),
  KEY `idx_ticket_user_status` (`user_id`, `status`, `created_at`),
  KEY `idx_ticket_order` (`order_id`),
  KEY `idx_ticket_event_session_status` (`event_id`, `session_id`, `status`),
  KEY `idx_ticket_realname` (`realname_id`),
  KEY `idx_ticket_status_expire` (`status`, `expire_time`),
  KEY `idx_ticket_transfer` (`transfer_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '电子票券';
-- 逻辑外键: ticket.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: ticket.order_id -> order.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: ticket.order_item_id -> order_item.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: ticket.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: ticket.session_id -> event_session.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: ticket.ticket_type_id -> ticket_type.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: ticket.realname_id -> realname.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: ticket.transfer_id -> transfer_record.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: ticket.void_admin_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 17. verify_record（核销记录，唯一写入方：管理端；仅追加，不启用逻辑删除）----------
CREATE TABLE `verify_record` (
  `id`                 BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `ticket_id`          BIGINT UNSIGNED NOT NULL COMMENT '票券 ticket.id',
  `ticket_no`          VARCHAR(32)     NOT NULL COMMENT '票券码（冗余，便于按码直查）',
  `user_id`            BIGINT UNSIGNED NOT NULL COMMENT '持票人 user.id',
  `event_id`           BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id',
  `session_id`         BIGINT UNSIGNED DEFAULT NULL COMMENT '场次 event_session.id',
  `entry_seq`          INT             NOT NULL DEFAULT 1 COMMENT '第几次入场（VIP 票多次核销时递增）',
  `verify_method`      VARCHAR(16)     NOT NULL DEFAULT 'SCANNER' COMMENT '核销方式：CAMERA 摄像头 / SCANNER 扫码枪 / MANUAL 手工输码',
  `verify_channel`     VARCHAR(16)     NOT NULL DEFAULT 'PC' COMMENT '核销端：PC 电脑端 / MOBILE 移动端',
  `verify_admin_id`    BIGINT UNSIGNED NOT NULL COMMENT '核销人 admin_user.id',
  `verify_admin_name`  VARCHAR(64)     NOT NULL COMMENT '核销人姓名快照',
  `verify_time`        DATETIME        NOT NULL COMMENT '核销时间',
  `verify_ip`          VARCHAR(64)     DEFAULT NULL COMMENT '核销端 IP',
  `device_info`        VARCHAR(255)    DEFAULT NULL COMMENT '设备信息 / UA',
  `is_revoked`         TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否已撤销核销：0 否 / 1 是',
  `revoke_admin_id`    BIGINT UNSIGNED DEFAULT NULL COMMENT '撤销人 admin_user.id（需 adm:verify:revoke 权限）',
  `revoke_admin_name`  VARCHAR(64)     DEFAULT NULL COMMENT '撤销人姓名快照',
  `revoke_time`        DATETIME        DEFAULT NULL COMMENT '撤销时间',
  `revoke_reason`      VARCHAR(500)    DEFAULT NULL COMMENT '撤销原因',
  `revoke_ip`          VARCHAR(64)     DEFAULT NULL COMMENT '撤销端 IP',
  `created_at`         DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（本表不启用逻辑删除，仅追加）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_verify_ticket_seq` (`ticket_id`, `entry_seq`),
  KEY `idx_verify_time` (`verify_time`),
  KEY `idx_verify_event_session` (`event_id`, `session_id`, `verify_time`),
  KEY `idx_verify_admin` (`verify_admin_id`, `verify_time`),
  KEY `idx_verify_ticket_no` (`ticket_no`),
  KEY `idx_verify_revoked` (`is_revoked`, `revoke_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '核销记录（仅记录成功核销的入场事实；核销失败由 admin_operation_log 留痕）';
-- 逻辑外键: verify_record.ticket_id -> ticket.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: verify_record.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: verify_record.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: verify_record.session_id -> event_session.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: verify_record.verify_admin_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: verify_record.revoke_admin_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 18. pass_apply（通行证申请与资质审核，C 端提交 / 管理端审核）----------
CREATE TABLE `pass_apply` (
  `id`                BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `apply_no`          VARCHAR(32)     NOT NULL COMMENT '申请单号，全局唯一',
  `user_id`           BIGINT UNSIGNED NOT NULL COMMENT '申请人 user.id',
  `pass_type`         VARCHAR(32)     NOT NULL COMMENT '申请类型：COSER_FREE COSER 自由行 / OFFICIAL_PHOTOGRAPHER 官方摄影师 / STAFF 工作人员',
  `event_id`          BIGINT UNSIGNED NOT NULL COMMENT '申请活动 event.id',
  `realname_id`       BIGINT UNSIGNED NOT NULL COMMENT '申请实名 realname.id',
  `realname_mask`     VARCHAR(64)     NOT NULL COMMENT '姓名脱敏快照',
  `form_data`         JSON            DEFAULT NULL COMMENT '申请表单填写内容（键值对，字段由前端表单定义）',
  `contact_phone_mask` VARCHAR(20)    DEFAULT NULL COMMENT '联系电话（脱敏）',
  `org_name`          VARCHAR(128)    DEFAULT NULL COMMENT '所属机构 / 社团',
  `audit_status`      VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT '审核状态：PENDING 审核中 / APPROVED 已通过 / RETURNED 已退回 / REJECTED 未通过',
  `auditor_id`        BIGINT UNSIGNED DEFAULT NULL COMMENT '审核人 admin_user.id',
  `auditor_name`      VARCHAR(64)     DEFAULT NULL COMMENT '审核人姓名快照',
  `audit_time`        DATETIME        DEFAULT NULL COMMENT '审核时间',
  `audit_opinion`     VARCHAR(500)    DEFAULT NULL COMMENT '审核意见（退回 / 未通过必填）',
  `return_count`      INT             NOT NULL DEFAULT 0 COMMENT '退回后可重提次数计数（每次退回 +1）',
  `pass_id`           BIGINT UNSIGNED DEFAULT NULL COMMENT '审核通过后生成的通行证 pass.id',
  `created_at`        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`        BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人（C 端为 user.id / 管理端为 admin_user.id）',
  `updated_by`        BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人（管理端为 admin_user.id）',
  `version`           BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`           TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pass_apply_no` (`apply_no`),
  KEY `idx_pa_status_created` (`audit_status`, `created_at`),
  KEY `idx_pa_user_type_event` (`user_id`, `pass_type`, `event_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '通行证申请与资质审核';
-- 逻辑外键: pass_apply.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: pass_apply.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: pass_apply.realname_id -> realname.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: pass_apply.auditor_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: pass_apply.pass_id -> pass.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 19. pass（通行证——身份类资格凭证，C 端申请通过后生成 / 管理端核销吊销）----------
-- 产品决策 D4：通行证为身份类资格凭证，不是多次入场凭证；不可转让，故无转让态。
-- 状态收敛（用户裁决）：pass 仅保留 status（独立四值 UNUSED/USED/EXPIRED/VOIDED）承载生命周期；
-- 资质审核态归属 pass_apply.audit_status，核验次数见 verify_count（不再设 audit_status / verify_status）。
CREATE TABLE `pass` (
  `id`                    BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `pass_no`               VARCHAR(32)     NOT NULL COMMENT '通行证编号（展示），全局唯一',
  `user_id`               BIGINT UNSIGNED NOT NULL COMMENT '持有人 user.id',
  `type`                  VARCHAR(32)     NOT NULL COMMENT '通行证类型：COSER_FREE COSER 自由行 / OFFICIAL_PHOTOGRAPHER 官方摄影师 / STAFF 工作人员',
  `event_id`              BIGINT UNSIGNED NOT NULL COMMENT '绑定活动 event.id',
  `pass_apply_id`         BIGINT UNSIGNED DEFAULT NULL COMMENT '来源申请 pass_apply.id',
  `realname_id`           BIGINT UNSIGNED NOT NULL COMMENT '绑定实名 realname.id（实名前置）',
  `realname_mask`         VARCHAR(64)     NOT NULL COMMENT '持证人姓名脱敏快照',
  `org_name`              VARCHAR(128)    DEFAULT NULL COMMENT '所属机构 / 社团',
  `valid_start`           DATETIME        NOT NULL COMMENT '有效期开始',
  `valid_end`             DATETIME        NOT NULL COMMENT '有效期结束',
  `verify_count`          INT             NOT NULL DEFAULT 0 COMMENT '累计核验次数（按天多次核验场景）',
  `first_verify_time`     DATETIME        DEFAULT NULL COMMENT '首次核验时间',
  `last_verify_time`      DATETIME        DEFAULT NULL COMMENT '最近核验时间',
  `last_verify_admin_id`  BIGINT UNSIGNED DEFAULT NULL COMMENT '最近核验人 admin_user.id',
  `qr_token`              VARCHAR(128)    NOT NULL COMMENT '二维码签名串',
  `qr_version`            INT             NOT NULL DEFAULT 1 COMMENT '二维码版本号',
  `status`                VARCHAR(16)     NOT NULL DEFAULT 'UNUSED' COMMENT '通行证状态（独立四值）：UNUSED 待使用 / USED 已使用 / EXPIRED 已失效 / VOIDED 已作废',
  `revoke_reason`         VARCHAR(255)    DEFAULT NULL COMMENT '吊销原因（吊销时 status = VOIDED）',
  `remark`                VARCHAR(255)    DEFAULT NULL COMMENT '备注',
  `created_at`            DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`            DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`            BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人（C 端为 user.id / 管理端为 admin_user.id）',
  `updated_by`            BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人（管理端为 admin_user.id）',
  `version`               BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`               TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pass_no` (`pass_no`),
  UNIQUE KEY `uk_pass_apply` (`pass_apply_id`),
  KEY `idx_pass_user_status` (`user_id`, `status`),
  KEY `idx_pass_type_event` (`type`, `event_id`, `status`),
  KEY `idx_pass_valid` (`valid_end`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '通行证（身份类资格凭证；生命周期仅 pass.status 四值，审核态在 pass_apply.audit_status）';
-- 逻辑外键: pass.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: pass.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: pass.pass_apply_id -> pass_apply.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: pass.realname_id -> realname.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: pass.last_verify_admin_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 20. transfer_record（官方转让记录，唯一写入方：C 端）----------
-- 转让对象仅承载 ticket（票券）；通行证不可转让，故无通行证转让记录。
CREATE TABLE `transfer_record` (
  `id`              BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `transfer_no`     VARCHAR(32)     NOT NULL COMMENT '转让单号，全局唯一',
  `ticket_id`       BIGINT UNSIGNED NOT NULL COMMENT '票券 ticket.id（必填；本表仅承载票券转让）',
  `ticket_no`       VARCHAR(32)     NOT NULL COMMENT '票券码（冗余，便于按码直查）',
  `event_id`        BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id',
  `from_user_id`    BIGINT UNSIGNED NOT NULL COMMENT '发起人 user.id',
  `from_realname_id` BIGINT UNSIGNED NOT NULL COMMENT '发起人实名 realname.id',
  `to_user_id`      BIGINT UNSIGNED DEFAULT NULL COMMENT '接收人 user.id（领取后回填）',
  `to_realname_id`  BIGINT UNSIGNED DEFAULT NULL COMMENT '接收人实名 realname.id',
  `to_realname_mask` VARCHAR(64)    DEFAULT NULL COMMENT '接收人姓名脱敏',
  `transfer_code`   VARCHAR(64)     NOT NULL COMMENT '领取码 / 领取链接 token，全局唯一',
  `status`          VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT '转让状态：PENDING 待领取 / CLAIMED 已领取 / CANCELLED 已取消 / EXPIRED 已过期',
  `expire_time`     DATETIME        NOT NULL COMMENT '领取截止时间',
  `initiate_time`   DATETIME        NOT NULL COMMENT '发起时间',
  `claim_time`      DATETIME        DEFAULT NULL COMMENT '领取时间',
  `remark`          VARCHAR(255)    DEFAULT NULL COMMENT '备注',
  `created_at`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`      BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人，C 端写入为 user_id',
  `updated_by`      BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人，C 端写入为 user_id',
  `version`         BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`         TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_transfer_no` (`transfer_no`),
  UNIQUE KEY `uk_transfer_code` (`transfer_code`),
  KEY `idx_transfer_ticket` (`ticket_id`),
  KEY `idx_transfer_ticket_no` (`ticket_no`),
  KEY `idx_transfer_from_user` (`from_user_id`, `status`),
  KEY `idx_transfer_status_expire` (`status`, `expire_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '官方转让记录';
-- 逻辑外键: transfer_record.ticket_id -> ticket.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: transfer_record.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: transfer_record.from_user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: transfer_record.from_realname_id -> realname.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: transfer_record.to_user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: transfer_record.to_realname_id -> realname.id（不建物理外键，见 ARCHITECTURE.md §5）


-- =====================================================================
-- 五、报名域（3 张表）
-- =====================================================================

-- ---------- 21. signup_item（报名项目，唯一写入方：管理端）----------
CREATE TABLE `signup_item` (
  `id`                BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `event_id`          BIGINT UNSIGNED NOT NULL COMMENT '所属活动 event.id',
  `name`              VARCHAR(128)    NOT NULL COMMENT '项目名称（如 志愿者招募 / COSER 自由行）',
  `cover_url`         VARCHAR(512)    DEFAULT NULL COMMENT '项目封面',
  `description`       TEXT            DEFAULT NULL COMMENT '项目说明',
  `form_schema`       JSON            DEFAULT NULL COMMENT '报名表单字段定义（字段名 / 类型 / 必填 / 选项），管理端配置、C 端渲染',
  `require_realname`  TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否要求实名：0 否 / 1 是',
  `require_material`  TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否要求上传资质材料：0 否 / 1 是',
  `material_desc`     VARCHAR(500)    DEFAULT NULL COMMENT '材料要求说明',
  `quota`             INT             DEFAULT NULL COMMENT '名额上限；NULL = 不限',
  `approved_count`    INT             NOT NULL DEFAULT 0 COMMENT '已通过数量（冗余计数，用于名额控制）',
  `signup_start_time` DATETIME        NOT NULL COMMENT '报名开始时间',
  `signup_end_time`   DATETIME        NOT NULL COMMENT '报名截止时间',
  `checkin_enabled`   TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否启用现场签到：0 否 / 1 是（SIG-008 / ADM-H07）',
  `status`            VARCHAR(16)     NOT NULL DEFAULT 'DRAFT' COMMENT '项目状态：DRAFT 草稿 / NOT_STARTED 未开始 / SIGNING 报名中 / CLOSED 已结束 / FINISHED 已完结',
  `sort`              INT             NOT NULL DEFAULT 0 COMMENT '排序',
  `created_at`        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`        BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`        BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`           BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`           TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  KEY `idx_si_event_status` (`event_id`, `status`, `sort`),
  KEY `idx_si_time` (`signup_start_time`, `signup_end_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '报名项目';
-- 逻辑外键: signup_item.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 22. signup_record（报名记录，C 端提交 / 管理端审核签到）----------
CREATE TABLE `signup_record` (
  `id`               BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `signup_no`        VARCHAR(32)     NOT NULL COMMENT '报名单号，全局唯一',
  `signup_item_id`   BIGINT UNSIGNED NOT NULL COMMENT '报名项目 signup_item.id',
  `event_id`         BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id（冗余，便于按活动统计）',
  `user_id`          BIGINT UNSIGNED NOT NULL COMMENT '报名用户 user.id',
  `realname_id`      BIGINT UNSIGNED DEFAULT NULL COMMENT '实名信息 realname.id（项目要求实名时必填）',
  `realname_mask`    VARCHAR(64)     DEFAULT NULL COMMENT '姓名脱敏快照',
  `form_data`        JSON            DEFAULT NULL COMMENT '报名表单提交值（与 signup_item.form_schema 对应）',
  `status`           VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT '报名状态：PENDING 申请中 / APPROVED 已通过 / RETURNED 已退回 / REJECTED 未通过',
  `auditor_id`       BIGINT UNSIGNED DEFAULT NULL COMMENT '审核人 admin_user.id',
  `auditor_name`     VARCHAR(64)     DEFAULT NULL COMMENT '审核人姓名快照',
  `audit_time`       DATETIME        DEFAULT NULL COMMENT '审核时间',
  `audit_opinion`    VARCHAR(500)    DEFAULT NULL COMMENT '审核意见（退回 / 未通过必填）',
  `return_count`     INT             NOT NULL DEFAULT 0 COMMENT '退回后可重提次数计数（每次退回 +1）',
  `checked_in`       TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否已签到：0 否 / 1 是（独立字段，不增设状态枚举）',
  `checkin_time`     DATETIME        DEFAULT NULL COMMENT '签到时间',
  `checkin_admin_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '签到操作人 admin_user.id（手工补签时非空）',
  `checkin_type`     VARCHAR(16)     DEFAULT NULL COMMENT '签到方式：SELF 自助签到 / ADMIN 手工补签',
  `notify_status`    VARCHAR(16)     NOT NULL DEFAULT 'NOT_SENT' COMMENT '订阅消息推送状态：NOT_SENT 未推送 / SENT 已推送 / FAILED 推送失败',
  `created_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人（C 端为 user.id / 管理端为 admin_user.id）',
  `updated_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人（管理端为 admin_user.id）',
  `version`          BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`          TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_signup_no` (`signup_no`),
  KEY `idx_sr_user_status` (`user_id`, `status`, `created_at`),
  KEY `idx_sr_item_status` (`signup_item_id`, `status`, `created_at`),
  KEY `idx_sr_event` (`event_id`, `status`),
  KEY `idx_sr_checkin` (`signup_item_id`, `checked_in`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '报名记录';
-- 逻辑外键: signup_record.signup_item_id -> signup_item.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: signup_record.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: signup_record.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: signup_record.realname_id -> realname.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: signup_record.auditor_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: signup_record.checkin_admin_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 23. signup_material（报名资质材料，唯一写入方：C 端）----------
CREATE TABLE `signup_material` (
  `id`               BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `signup_record_id` BIGINT UNSIGNED NOT NULL COMMENT '报名记录 signup_record.id',
  `user_id`          BIGINT UNSIGNED NOT NULL COMMENT '上传用户 user.id（冗余）',
  `material_type`    VARCHAR(32)     NOT NULL DEFAULT 'OTHER' COMMENT '材料类型：ID_CARD 身份证件 / PHOTO 个人照片 / WORK_PROOF 工作或任职证明 / PORTFOLIO 作品集 / OTHER 其他',
  `material_name`    VARCHAR(255)    NOT NULL COMMENT '材料名称（展示用）',
  `file_url`         VARCHAR(512)    NOT NULL COMMENT '文件地址（OSS / MinIO object key，下载走签名 URL，ADM-H04）',
  `file_name`        VARCHAR(255)    DEFAULT NULL COMMENT '原始文件名',
  `file_size`        BIGINT          DEFAULT NULL COMMENT '文件大小（字节）',
  `file_type`        VARCHAR(32)     DEFAULT NULL COMMENT '文件类型：IMAGE 图片 / PDF / DOC 文档 / OTHER 其他',
  `sort`             INT             NOT NULL DEFAULT 0 COMMENT '排序',
  `created_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人，C 端写入为 user_id',
  `updated_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人，C 端写入为 user_id',
  `version`          BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`          TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  KEY `idx_sm_record` (`signup_record_id`),
  KEY `idx_sm_user` (`user_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '报名资质材料';
-- 逻辑外键: signup_material.signup_record_id -> signup_record.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: signup_material.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）


-- =====================================================================
-- 六、互动域（2 张表）
-- =====================================================================

-- ---------- 24. message（留言，C 端发布 / 管理端审核回复置顶）----------
-- 产品决策 D3：纯社区展示，禁止交易类内容；命中拦截词结果与审核状态必须落库留痕。
CREATE TABLE `message` (
  `id`             BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `event_id`       BIGINT UNSIGNED NOT NULL COMMENT '所属活动 event.id',
  `user_id`        BIGINT UNSIGNED NOT NULL COMMENT '发布用户 user.id',
  `content`        VARCHAR(1000)   NOT NULL COMMENT '留言内容',
  `images`         JSON            DEFAULT NULL COMMENT '图片 URL 数组',
  `hit_sensitive`  TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否命中拦截词：0 否 / 1 是',
  `sensitive_words` VARCHAR(255)   DEFAULT NULL COMMENT '命中的拦截词（多个以英文逗号分隔）',
  `intercept_type` VARCHAR(16)     NOT NULL DEFAULT 'NONE' COMMENT '命中处理策略：NONE 未命中放行 / REPLACE 替换 / INTERCEPT 拦截不展示 / PENDING 转人工待审',
  `status`         VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT '留言状态：PENDING 待审核 / VISIBLE 已展示 / HIDDEN 已隐藏 / DELETED 已删除',
  `auditor_id`     BIGINT UNSIGNED DEFAULT NULL COMMENT '审核人 admin_user.id',
  `audit_time`     DATETIME        DEFAULT NULL COMMENT '审核时间',
  `audit_opinion`  VARCHAR(500)    DEFAULT NULL COMMENT '审核意见',
  `report_count`   INT             NOT NULL DEFAULT 0 COMMENT '举报次数（冗余计数）',
  `like_count`     INT             NOT NULL DEFAULT 0 COMMENT '点赞数（社区互动，后续版本启用，本期仅预留字段、恒为 0；用户裁决保留）',
  `is_top`         TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否置顶：0 否 / 1 是（同一活动内最多一条，ADM-I05）',
  `is_top_flag`    BIGINT UNSIGNED GENERATED ALWAYS AS (CASE WHEN `is_top` = 1 THEN `event_id` ELSE NULL END) STORED COMMENT '置顶唯一性辅助列：仅 is_top=1 时存 event_id，否则为 NULL（配合 uk_message_top 实现同一活动内最多一条置顶）',
  `reply_content`  VARCHAR(1000)   DEFAULT NULL COMMENT '官方回复内容',
  `reply_admin_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '回复人 admin_user.id',
  `reply_time`     DATETIME        DEFAULT NULL COMMENT '回复时间',
  `publish_ip`     VARCHAR(64)     DEFAULT NULL COMMENT '发布 IP（风控留存）',
  `created_at`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`     BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人（C 端为 user.id / 管理端为 admin_user.id）',
  `updated_by`     BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人（管理端为 admin_user.id）',
  `version`        BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`        TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  KEY `idx_msg_event_status_top` (`event_id`, `status`, `is_top`, `created_at`),
  KEY `idx_msg_user` (`user_id`, `created_at`),
  KEY `idx_msg_audit_created` (`status`, `created_at`),
  KEY `idx_msg_hit_sensitive` (`hit_sensitive`, `created_at`),
  UNIQUE KEY `uk_message_top` (`is_top_flag`),
  KEY `idx_msg_report_count` (`report_count`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '留言';
-- 逻辑外键: message.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: message.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: message.auditor_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: message.reply_admin_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 25. message_report（留言举报，C 端提交 / 管理端处置）----------
CREATE TABLE `message_report` (
  `id`               BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `message_id`       BIGINT UNSIGNED NOT NULL COMMENT '被举报留言 message.id',
  `event_id`         BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id（冗余）',
  `reporter_user_id` BIGINT UNSIGNED NOT NULL COMMENT '举报人 user.id',
  `reason_type`      VARCHAR(32)     NOT NULL DEFAULT 'OTHER' COMMENT '举报原因类型：TRADE 交易内容 / AD 广告 / ABUSE 辱骂 / PORN 色情 / FRAUD 诈骗 / OTHER 其他',
  `reason`           VARCHAR(500)    DEFAULT NULL COMMENT '补充说明',
  `images`           JSON            DEFAULT NULL COMMENT '举报凭证图片数组',
  `status`           VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT '举报处理状态：PENDING 待处理 / ACCEPTED 已处置 / IGNORED 已忽略',
  `handler_id`       BIGINT UNSIGNED DEFAULT NULL COMMENT '处理人 admin_user.id',
  `handler_name`     VARCHAR(64)     DEFAULT NULL COMMENT '处理人姓名快照',
  `handle_time`      DATETIME        DEFAULT NULL COMMENT '处理时间',
  `handle_opinion`   VARCHAR(500)    DEFAULT NULL COMMENT '处理意见（处置动作说明）',
  `created_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人（C 端为 user.id / 管理端为 admin_user.id）',
  `updated_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人（管理端为 admin_user.id）',
  `version`          BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`          TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_message_report_user` (`message_id`, `reporter_user_id`, `deleted`),
  KEY `idx_mr_status_created` (`status`, `created_at`),
  KEY `idx_mr_message` (`message_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '留言举报';
-- 逻辑外键: message_report.message_id -> message.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: message_report.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: message_report.reporter_user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: message_report.handler_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）


-- =====================================================================
-- 七、管理域（8 张表）
-- =====================================================================

-- ---------- 26. admin_user（管理员账号，唯一写入方：管理端）----------
CREATE TABLE `admin_user` (
  `id`               BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `username`         VARCHAR(64)     NOT NULL COMMENT '登录账号，全局唯一',
  `password`         VARCHAR(100)    NOT NULL COMMENT 'BCrypt 加盐密码哈希（禁止 MD5 / 明文）',
  `nickname`         VARCHAR(64)     NOT NULL COMMENT '昵称',
  `real_name`        VARCHAR(64)     DEFAULT NULL COMMENT '真实姓名',
  `phone`            VARCHAR(20)     DEFAULT NULL COMMENT '手机号',
  `email`            VARCHAR(128)    DEFAULT NULL COMMENT '邮箱',
  `avatar_url`       VARCHAR(512)    DEFAULT NULL COMMENT '头像',
  `status`           VARCHAR(16)     NOT NULL DEFAULT 'ENABLED' COMMENT '账号状态：ENABLED 启用 / DISABLED 停用 / LOCKED 已锁定',
  `is_super`         TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否超级管理员：0 否 / 1 是（拥有全部权限，不可删除或停用）',
  `last_login_time`  DATETIME        DEFAULT NULL COMMENT '最近登录时间',
  `last_login_ip`    VARCHAR(64)     DEFAULT NULL COMMENT '最近登录 IP',
  `pwd_update_time`  DATETIME        DEFAULT NULL COMMENT '密码最近修改时间',
  `need_change_pwd`  TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否强制下次登录修改密码：0 否 / 1 是（重置密码后置 1）',
  `remark`           VARCHAR(255)    DEFAULT NULL COMMENT '备注',
  `created_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`          BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`          TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_admin_username` (`username`),
  KEY `idx_admin_user_status` (`status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '管理员账号';


-- ---------- 27. admin_role（角色，唯一写入方：管理端）----------
CREATE TABLE `admin_role` (
  `id`          BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `role_code`   VARCHAR(64)     NOT NULL COMMENT '角色编码，全局唯一（SUPER_ADMIN / OPERATOR / AUDITOR / FINANCE / VERIFIER / VIEWER）',
  `role_name`   VARCHAR(64)     NOT NULL COMMENT '角色名称',
  `description` VARCHAR(255)    DEFAULT NULL COMMENT '描述',
  `data_scope`  VARCHAR(16)     NOT NULL DEFAULT 'ALL' COMMENT '数据范围：ALL 全部数据（本期唯一取值）',
  `sort`        INT             NOT NULL DEFAULT 0 COMMENT '排序',
  `status`      VARCHAR(16)     NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED 启用 / DISABLED 停用',
  `is_system`   TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否系统内置：0 否 / 1 是（内置角色不可删除）',
  `created_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`  BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`  BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`     BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`     TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_admin_role_code` (`role_code`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '角色';


-- ---------- 28. admin_menu（菜单 / 权限点，唯一写入方：管理端）----------
CREATE TABLE `admin_menu` (
  `id`         BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `parent_id`  BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '父级菜单 admin_menu.id，0 = 根',
  `menu_name`  VARCHAR(64)     NOT NULL COMMENT '菜单名称',
  `menu_type`  VARCHAR(16)     NOT NULL DEFAULT 'MENU' COMMENT '类型：DIR 目录 / MENU 菜单 / BUTTON 按钮或权限点',
  `route_path` VARCHAR(255)    DEFAULT NULL COMMENT '前端路由路径（menu_type = MENU 时必填）',
  `component`  VARCHAR(255)    DEFAULT NULL COMMENT '前端组件路径',
  `perm_code`  VARCHAR(128)    DEFAULT NULL COMMENT '权限标识，格式 adm:{模块}:{动作}，全局唯一（如 adm:order:refund）',
  `icon`       VARCHAR(64)     DEFAULT NULL COMMENT '图标',
  `sort`       INT             NOT NULL DEFAULT 0 COMMENT '排序',
  `visible`    TINYINT(1)      NOT NULL DEFAULT 1 COMMENT '是否在菜单中可见：0 否 / 1 是',
  `status`     VARCHAR(16)     NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED 启用 / DISABLED 停用',
  `created_at` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by` BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by` BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`    BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`    TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_admin_menu_perm` (`perm_code`),
  KEY `idx_admin_menu_parent_sort` (`parent_id`, `sort`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '菜单 / 权限点';
-- 逻辑外键: admin_menu.parent_id -> admin_menu.id（自引用，0 表示根节点；不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 29. admin_role_menu（角色-菜单关联，唯一写入方：管理端）----------
-- 关联表：无更新语义与逻辑删除，仅保留 created_at / created_by。
CREATE TABLE `admin_role_menu` (
  `id`         BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `role_id`    BIGINT UNSIGNED NOT NULL COMMENT '角色 admin_role.id',
  `menu_id`    BIGINT UNSIGNED NOT NULL COMMENT '菜单 / 权限点 admin_menu.id',
  `created_at` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（关联表无更新语义）',
  `created_by` BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_menu` (`role_id`, `menu_id`),
  KEY `idx_role_menu_menu` (`menu_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '角色-菜单关联';
-- 逻辑外键: admin_role_menu.role_id -> admin_role.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: admin_role_menu.menu_id -> admin_menu.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 30. admin_user_role（管理员-角色关联，唯一写入方：管理端）----------
CREATE TABLE `admin_user_role` (
  `id`            BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `admin_user_id` BIGINT UNSIGNED NOT NULL COMMENT '管理员 admin_user.id',
  `role_id`       BIGINT UNSIGNED NOT NULL COMMENT '角色 admin_role.id（支持一人多角色）',
  `created_at`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `created_by`    BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_admin_user_role` (`admin_user_id`, `role_id`),
  KEY `idx_user_role_role` (`role_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '管理员-角色关联';
-- 逻辑外键: admin_user_role.admin_user_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: admin_user_role.role_id -> admin_role.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 31. admin_operation_log（管理端操作日志，仅追加，不启用逻辑删除）----------
CREATE TABLE `admin_operation_log` (
  `id`              BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `admin_user_id`   BIGINT UNSIGNED NOT NULL COMMENT '操作人 admin_user.id',
  `admin_username`  VARCHAR(64)     NOT NULL COMMENT '操作人账号快照',
  `module`          VARCHAR(64)     NOT NULL COMMENT '模块（如 订单管理 / 退款审批）',
  `action`          VARCHAR(64)     NOT NULL COMMENT '动作（如 关闭订单 / 初审通过）',
  `perm_code`       VARCHAR(128)    DEFAULT NULL COMMENT '命中的权限标识（如 adm:order:close）',
  `request_method`  VARCHAR(10)     NOT NULL COMMENT 'HTTP 方法',
  `request_url`     VARCHAR(512)    NOT NULL COMMENT '请求地址',
  `request_params`  TEXT            DEFAULT NULL COMMENT '请求参数（JSON，敏感字段脱敏后落库）',
  `before_value`    TEXT            DEFAULT NULL COMMENT '修改前值（JSON）',
  `after_value`     TEXT            DEFAULT NULL COMMENT '修改后值（JSON）',
  `target_type`     VARCHAR(64)     DEFAULT NULL COMMENT '操作对象类型（如 order / ticket）',
  `target_id`       VARCHAR(64)     DEFAULT NULL COMMENT '操作对象主键',
  `result`          VARCHAR(16)     NOT NULL DEFAULT 'SUCCESS' COMMENT '结果：SUCCESS 成功 / FAIL 失败',
  `error_msg`       VARCHAR(1000)   DEFAULT NULL COMMENT '失败异常摘要',
  `ip`              VARCHAR(64)     NOT NULL COMMENT '操作端 IP',
  `user_agent`      VARCHAR(512)    DEFAULT NULL COMMENT 'UA',
  `duration`        INT             DEFAULT NULL COMMENT '耗时（毫秒）',
  `operate_time`    DATETIME        NOT NULL COMMENT '操作时间（业务时间，用于归档分区）',
  `created_at`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '落库时间',
  PRIMARY KEY (`id`),
  KEY `idx_oplog_admin_time` (`admin_user_id`, `operate_time`),
  KEY `idx_oplog_module_time` (`module`, `operate_time`),
  KEY `idx_oplog_target` (`target_type`, `target_id`),
  KEY `idx_oplog_time` (`operate_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '管理端操作日志';
-- 逻辑外键: admin_operation_log.admin_user_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 32. admin_login_log（管理员登录日志，仅追加，不启用逻辑删除）----------
CREATE TABLE `admin_login_log` (
  `id`             BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `admin_user_id`  BIGINT UNSIGNED DEFAULT NULL COMMENT '管理员 admin_user.id（账号不存在时为空）',
  `username`       VARCHAR(64)     NOT NULL COMMENT '尝试登录的账号',
  `login_type`     VARCHAR(16)     NOT NULL DEFAULT 'LOGIN' COMMENT '类型：LOGIN 登录 / LOGOUT 登出',
  `result`         VARCHAR(16)     NOT NULL COMMENT '结果：SUCCESS 成功 / FAIL 失败',
  `fail_reason`    VARCHAR(255)    DEFAULT NULL COMMENT '失败原因（密码错误 / 验证码错误 / 账号锁定 / 账号停用）',
  `ip`             VARCHAR(64)     NOT NULL COMMENT '登录 IP',
  `location`       VARCHAR(128)    DEFAULT NULL COMMENT '归属地（是否接入 IP 归属库待确认）',
  `user_agent`     VARCHAR(512)    DEFAULT NULL COMMENT 'UA',
  `login_time`     DATETIME        NOT NULL COMMENT '登录时间',
  `created_at`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '落库时间',
  PRIMARY KEY (`id`),
  KEY `idx_loginlog_username_time` (`username`, `login_time`),
  KEY `idx_loginlog_result_time` (`result`, `login_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '管理员登录日志';
-- 逻辑外键: admin_login_log.admin_user_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 33. stock_adjust_log（库存调整流水，唯一写入方：管理端；仅追加，不启用逻辑删除）----------
CREATE TABLE `stock_adjust_log` (
  `id`                    BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `ticket_type_id`        BIGINT UNSIGNED NOT NULL COMMENT '票种 ticket_type.id',
  `ticket_type_name`      VARCHAR(64)     NOT NULL COMMENT '票种名快照',
  `event_id`              BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id（冗余，便于按活动统计）',
  `session_id`            BIGINT UNSIGNED DEFAULT NULL COMMENT '场次 event_session.id',
  `adjust_type`           VARCHAR(16)     NOT NULL COMMENT '调整类型：INCREASE 增加 / DECREASE 减少 / SET 直接设置 / LOCK 锁定 / UNLOCK 释放 / SELL 售出 / ROLLBACK 回滚',
  `source`                VARCHAR(16)     NOT NULL DEFAULT 'MANUAL' COMMENT '变更来源：MANUAL 管理端手动 / ORDER 下单 / PAY 支付 / CANCEL 关单释放 / REFUND 退款回滚 / SYSTEM 系统',
  `before_total_stock`    INT             DEFAULT NULL COMMENT '调整前总库存',
  `after_total_stock`     INT             DEFAULT NULL COMMENT '调整后总库存',
  `before_locked_stock`   INT             DEFAULT NULL COMMENT '调整前锁定库存',
  `after_locked_stock`    INT             DEFAULT NULL COMMENT '调整后锁定库存',
  `before_available_stock` INT            DEFAULT NULL COMMENT '调整前可售库存',
  `after_available_stock` INT             DEFAULT NULL COMMENT '调整后可售库存',
  `change_value`          INT             NOT NULL DEFAULT 0 COMMENT '变化量（正增负减，便于报表聚合）',
  `reason`                VARCHAR(500)    NOT NULL COMMENT '调整原因（手动调整必填，ADM-D03）',
  `related_order_id`      BIGINT UNSIGNED DEFAULT NULL COMMENT '关联订单 order.id（下单 / 支付 / 退款场景）',
  `operator_id`           BIGINT UNSIGNED DEFAULT NULL COMMENT '操作人 admin_user.id（系统来源为空）',
  `operator_name`         VARCHAR(64)     DEFAULT NULL COMMENT '操作人姓名快照',
  `operate_time`          DATETIME        NOT NULL COMMENT '操作时间',
  `created_at`            DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '落库时间',
  PRIMARY KEY (`id`),
  KEY `idx_stocklog_tt_time` (`ticket_type_id`, `operate_time`),
  KEY `idx_stocklog_event_time` (`event_id`, `operate_time`),
  KEY `idx_stocklog_order` (`related_order_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '库存调整流水';
-- 逻辑外键: stock_adjust_log.ticket_type_id -> ticket_type.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: stock_adjust_log.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: stock_adjust_log.session_id -> event_session.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: stock_adjust_log.related_order_id -> order.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: stock_adjust_log.operator_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）


-- =====================================================================
-- ===== 逻辑外键索引说明 =====
-- ---------------------------------------------------------------------
-- 本项目不建物理外键，逻辑外键的查询性能依赖普通索引。DATA-MODEL.md 第 7 章
-- 已为大部分逻辑外键字段建立了索引，但下列外键字段在第 7 章中**未被任何索引
-- 覆盖**（既非索引首列，也不在复合索引内）。
--
-- 本次建库脚本严格按第 7 章落地索引（共 113 个二级索引 + 33 个主键），
-- 未擅自新增索引以免与文档口径漂移（`order.realname_id` 已按裁决 3 删除，故本清单相应少一项）；
-- 下表仅作为**待评审补充项**列出，
-- 待 team-lead 裁决后再决定是否追加（追加后需同步修订 DATA-MODEL.md 第 7 章）。
--
-- 说明：「① 所有逻辑外键字段建立普通索引」是第 8.2 节替代方案的第 ① 条，
-- 与第 7 章实际索引清单存在如下缺口，属于文档内部待收敛项。
--
-- 序号 | 子表.字段                              | 建议索引名
-- -----|---------------------------------------|-------------------
--  1   | banner.event_id                       | idx_banner_event
--  2   | cart_item.event_id                    | idx_cart_item_event
--  3   | order_item.user_id                    | idx_oi_user
--  4   | payment_record.user_id                | idx_pay_user
--  5   | ticket.ticket_type_id                 | idx_ticket_tt
--  6   | ticket.order_item_id                  | idx_ticket_order_item
--  7   | verify_record.user_id                 | idx_verify_user
--  8   | verify_record.revoke_admin_id         | idx_verify_revoke_admin
--  9   | pass.realname_id                      | idx_pass_realname
--  10  | pass.last_verify_admin_id             | idx_pass_verify_admin
--  11  | pass_apply.realname_id                | idx_pa_realname
--  12  | pass_apply.auditor_id                 | idx_pa_auditor
--  13  | pass_apply.pass_id                    | idx_pa_pass
--  14  | transfer_record.event_id              | idx_transfer_event
--  15  | transfer_record.to_user_id            | idx_transfer_to_user
--  16  | transfer_record.from_realname_id      | idx_transfer_from_realname
--  17  | transfer_record.to_realname_id        | idx_transfer_to_realname
--  18  | signup_record.realname_id             | idx_sr_realname
--  19  | signup_record.auditor_id              | idx_sr_auditor
--  20  | signup_record.checkin_admin_id        | idx_sr_checkin_admin
--  21  | message.auditor_id                    | idx_msg_auditor
--  22  | message.reply_admin_id                | idx_msg_reply_admin
--  23  | message_report.event_id               | idx_mr_event
--  24  | message_report.handler_id             | idx_mr_handler
--  25  | ticket.void_admin_id                  | idx_ticket_void_admin
--  26  | stock_adjust_log.session_id           | idx_stocklog_session
--  27  | stock_adjust_log.operator_id          | idx_stocklog_operator
--
-- 以上字段均为逻辑外键但缺少索引；在补建索引前，相关查询走全表扫描，
-- 需要业务层注意（这些字段多用于审计追溯与管理端低频筛选）。
-- =====================================================================

