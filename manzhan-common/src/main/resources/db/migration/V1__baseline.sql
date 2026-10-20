-- =====================================================================
-- 漫展票务项目 建库基线（V1__baseline.sql · 迁移目录唯一文件）
-- ---------------------------------------------------------------------
-- 项目代号   : manzhan_ticket
-- 数据库     : manzhan_ticket（C 端 manzhan-api-c 与管理端 manzhan-api-admin 共享单库）
-- 依据文档   : docs/ARCHITECTURE.md 第二篇「数据模型」（原 DATA-MODEL.md，
--              第 2 章设计约定 / 第 5 章逐表字段定义 / 第 6 章枚举字典 /
--              第 7 章索引设计 / 第 8 章关键约束）
-- 版本状态   : **全量单基线**。本文件是 db/migration 下唯一的 SQL，历经四轮收敛：
--               · 2026-10-09：旧 V1–V14 逐版本迁移压缩成本基线；
--               · 2026-10-12：V14/V15/V16（演示种子与图片 URL 归一化）按序并入
--                 基线末尾，docs/schema.sql 删除，消除双源；
--               · 2026-10-15：压缩后新增的 V2~V8 全部并回本文件，
--                 迁移目录重新收敛为唯一一个 SQL；
--               · 2026-10-20：**V2~V7（新一轮编号）全部并回本文件**，
--                 迁移目录再次收敛为唯一一个 SQL。
--             【2026-10-20 并入清单（原文件 → 内容）】
--               V2__verify_revoke_apply     核销撤销申请：verify_revoke_apply 表（44）、
--                                           adm:verify:revoke:apply 权限点（2246）、
--                                           为 VERIFIER 补绑 adm:signup:checkin
--               V3__verifier_revoke_apply_perm
--                                           补绑 VERIFIER 的撤销申请权限（修 V2 漏绑）
--               V4__event_image             event_image 表（43，活动详情横屏图集）
--               V5__android_ops_p0_perms    收回 VERIFIER 的 adm:signup:checkin 并连带清理
--                                           报名模块导航；OPERATOR 补申证审核三权限点
--               V6__banner_home_top         banner.position 收敛为仅 HOME_TOP（含 demo 种子
--                                           与 dict_data / dict_type 同步）
--               V7__signup_pass_grant       报名 → 通行证打通：signup_item.grant_pass_type、
--                                           pass.source / source_signup_record_id、
--                                           adm:pass:list 权限点（2247/2248）
--               **并入方式不是简单拼接**：按最终状态取净效果 ——
--                 · V2 绑、V5 收回的 VERIFIER→adm:signup:checkin **在基线中不存在**
--                   （6.5 已注明「不要补回」）；
--                 · V5 手工补的 DIR/MENU 导航节点**不再单列** —— 基线 6.7 的推导规则
--                   会依「有权限点即有目录/页面」自动补齐（V5 当时只能手工补，
--                   是因为增量迁移跑在 6.7 之后）；
--                 · V3 对 V2 的补绑直接合并为 6.5 的 perm_code 列表项；
--                 · V6 的 UPDATE/DELETE 在基线里体现为「种子直接写最终值」，
--                   不再有 UPDATE/DELETE 语句。
-- 表数量     : 45 张（43 张 + verify_revoke_apply / event_image）
-- 索引数量   : 45 个主键 + 40 个唯一键 + 120 个二级索引（2026-10-20 空库实跑后按
--              information_schema 实测；含 pass 的 uk_pass_source_signup、
--              signup_item 的 idx_si_grant、event_image 与 verify_revoke_apply 的全部索引）
-- 用途       : Flyway 全量基线。改结构或种子**只改本文件一处**。
--               已执行过任一旧版本（含 V2~V7）的环境：先备份，再清空
--               flyway_schema_history（或直接重建库）后重启 api-admin。
--               baseline-on-migrate=true + baseline-version=1：
--               空库 → 全新执行本文件；非空库 → 自动记为「V1 已应用」并跳过。
-- 建表顺序   : 按依赖排列，父表在前（用户域 → 活动域 → 交易域 → 票务域 →
--              报名域 → 互动域 → 管理域 → 志愿者域 → 文件台账 →
--              2026-10-20 追加的两张表（见 43/44 号注释））
-- 重要约定   : 1) 不建物理外键（FOREIGN KEY），仅以注释标注逻辑外键，
--                 原因见 docs/ARCHITECTURE.md 第 5 章；
--              2) 金额一律 BIGINT，单位「分」；时间一律 DATETIME（秒级）；
--              3) 枚举以 VARCHAR 存储字符串枚举名，注释中列出全部取值；
--              4) 逻辑删除字段 deleted 参与唯一键时置于末位。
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
  `session_bind_type`     VARCHAR(16)     NOT NULL DEFAULT 'SINGLE_SESSION' COMMENT '场次绑定类型：SINGLE_SESSION 单场次（默认，符合按天购票主流）/ EVENT_WIDE 全场通用（VIP 双日票）；与 session_id 空值语义一致',
  `name`                  VARCHAR(64)     NOT NULL COMMENT '票种名称（活动内唯一）',
  `ticket_category`       VARCHAR(32)     NOT NULL DEFAULT 'NORMAL' COMMENT '票种类别（二值，仅可售门票）：NORMAL 普通票 / VIP 贵宾票。媒体/嘉宾/工作人员等持证人走 pass 通道、系统不为其发票，故无 PRESS/GUEST',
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
  `refund_rollback_stock` TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '退款成功后是否回滚库存：0 不回滚（默认，展会类口径）/ 1 回滚（驻场类）（对应 refund_apply.stock_rollback）',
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
  `position`   VARCHAR(32)     NOT NULL DEFAULT 'HOME_TOP' COMMENT '展示位置：2026-10-20 起仅 HOME_TOP 首页顶部（EVENT_DETAIL 已由 event_image 详情图集接管、SIGNUP_TOP 历史无消费方，均已移除）',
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
  `ticket_category`      VARCHAR(32)     NOT NULL DEFAULT 'NORMAL' COMMENT '票种类别快照（二值）：NORMAL 普通票 / VIP 贵宾票',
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
  `ticket_category`  VARCHAR(32)     NOT NULL DEFAULT 'NORMAL' COMMENT '票种类别快照（二值）：NORMAL 普通票 / VIP 贵宾票',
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
  `pass_type`         VARCHAR(32)     NOT NULL COMMENT '申请类型（两值，仅可申请类型）：COSER_FREE COSER 自由行 / OFFICIAL_PHOTOGRAPHER 官方摄影师。二者走 C 端申请 + 资质审核；其余五类（STAFF 工作人员与志愿者 / EXHIBITOR 摊位摊主与参展商 / PARTNER 合作伙伴 / GUEST 嘉宾 / PRESS 媒体）由主办方直接发放、不产生 pass_apply 记录（BR-PASS-005 / BR-PASS-006）。注意本列口径窄于 pass.type 的七值',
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


-- ---------- 19. pass（通行证——身份/通道类资格凭证，四条路径发放 / 管理端吊销）----------
-- 产品决策 D4：通行证为身份类资格凭证，不是多次入场凭证；不可转让，故无转让态。
-- 状态收敛（用户裁决）：pass 仅保留 status（独立三值 UNUSED/EXPIRED/VOIDED）承载生命周期；
-- 资质审核态归属 pass_apply.audit_status，核验次数见 verify_count（不再设 audit_status / verify_status）。
-- ★ 2026-10-20（V7 并入）：type 语义收敛为「现场通道」，并新增 source 溯源 + 报名来源幂等键。
CREATE TABLE `pass` (
  `id`                    BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `pass_no`               VARCHAR(32)     NOT NULL COMMENT '通行证编号（展示），全局唯一',
  `user_id`               BIGINT UNSIGNED NOT NULL COMMENT '持有人 user.id',
  `type`                  VARCHAR(32)     NOT NULL COMMENT '通行证类型（八值）：COSER_FREE COSER 自由行 / OFFICIAL_PHOTOGRAPHER 官方摄影师 / STAFF 工作人员与执勤志愿者（staff 通道）/ VOLUNTEER 非执勤老志愿者以观众身份入场（volunteer 通道）/ EXHIBITOR 摊位摊主与参展商 / PARTNER 合作伙伴 / GUEST 嘉宾 / PRESS 媒体。八类一律免门票',
  `event_id`              BIGINT UNSIGNED NOT NULL COMMENT '绑定活动 event.id',
  `pass_apply_id`         BIGINT UNSIGNED DEFAULT NULL COMMENT '来源申请 pass_apply.id（仅 VOLUNTEER 申证有值）',
  `realname_id`           BIGINT UNSIGNED NOT NULL COMMENT '绑定实名 realname.id（实名前置）',
  `realname_mask`         VARCHAR(64)     NOT NULL COMMENT '持证人姓名脱敏快照',
  `org_name`              VARCHAR(128)    DEFAULT NULL COMMENT '所属机构 / 社团',
  `physical_pass_no`      VARCHAR(64)     DEFAULT NULL COMMENT '实体通行证编号（线下发放的实物证件编号），用于现场人证比对；仅实体证持有人有值，故可空',
  `valid_start`           DATETIME        NOT NULL COMMENT '有效期开始',
  `valid_end`             DATETIME        NOT NULL COMMENT '有效期结束',
  `verify_count`          INT             NOT NULL DEFAULT 0 COMMENT '累计核验次数（按天多次核验场景）',
  `first_verify_time`     DATETIME        DEFAULT NULL COMMENT '首次核验时间',
  `last_verify_time`      DATETIME        DEFAULT NULL COMMENT '最近核验时间',
  `last_verify_admin_id`  BIGINT UNSIGNED DEFAULT NULL COMMENT '最近核验人 admin_user.id',
  `qr_token`              VARCHAR(128)    NOT NULL COMMENT '二维码签名串',
  `qr_version`            INT             NOT NULL DEFAULT 1 COMMENT '二维码版本号',
  `status`                VARCHAR(16)     NOT NULL DEFAULT 'UNUSED' COMMENT '通行证状态（独立三值）：UNUSED 待使用 / EXPIRED 已失效 / VOIDED 已作废。核验不改状态（只累加 verify_count），故无「已核验」态',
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
  UNIQUE KEY `uk_pass_physical` (`event_id`, `physical_pass_no`),
  KEY `idx_pass_user_status` (`user_id`, `status`),
  KEY `idx_pass_type_event` (`type`, `event_id`, `status`),
  KEY `idx_pass_valid` (`valid_end`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '通行证（身份/通道类资格凭证；生命周期仅 pass.status 三值，审核态在 pass_apply.audit_status）';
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
  `intercept_type` VARCHAR(16)     NOT NULL DEFAULT 'NONE' COMMENT '命中处理策略（取值与业务参数 message.intercept_action 同名）：NONE 未命中放行 / REJECT 拦截不展示（仍落库留痕）/ REVIEW 转人工待审 / REPLACE 替换后放行',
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
-- 七·补、V10/V11 增补表（7 张，2026-10-01 合并）
-- ---------------------------------------------------------------------
-- 来源：V10__create_export_task.sql（export_task）
--       + V11__p1_marketing_cms_tables_and_perms.sql（coupon / coupon_grant /
--         redeem_code / notice / sensitive_word / signup_checkin）
-- 说明：字段定义与 Flyway 迁移文件**逐列一致**（含 DATETIME(3) 审计列口径），
--       本节只承担「手工建库入口与迁移终态不再分叉」的职责。
--       V11 同批还插入了 RBAC 增量（目录 2015 / 权限点 2188~2192 / 页面 2235 /
--       超管 role_menu 绑定），见本文件末尾「种子数据 · V11 增量」一节。
-- =====================================================================

-- ---------- 34. export_task（通用报表导出任务，唯一写入方：管理端；不支持删除仅查询）----------
CREATE TABLE `export_task` (
  `id`            BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `task_id`       VARCHAR(40)     NOT NULL COMMENT '任务 ID（对外展示，EXP + 时间戳 + 随机）',
  `export_type`   VARCHAR(32)     NOT NULL COMMENT '导出类型：ORDER / SIGNUP / VERIFY / SALES / SESSION / REFUND / USER / REDEEM_CODE',
  `params`        TEXT            DEFAULT NULL COMMENT '筛选参数 JSON（与各列表 Query 一致）',
  `file_name`     VARCHAR(255)    DEFAULT NULL COMMENT '自定义文件名',
  `status`        VARCHAR(16)     NOT NULL DEFAULT 'QUEUED' COMMENT '任务状态：QUEUED 排队 / RUNNING 执行中 / SUCCESS 成功 / FAILED 失败',
  `total_rows`    INT             DEFAULT NULL COMMENT '实际行数',
  `file_path`     VARCHAR(512)    DEFAULT NULL COMMENT '生成文件相对路径（下载经管理端鉴权接口）',
  `error_msg`     VARCHAR(500)    DEFAULT NULL COMMENT '失败原因',
  `operator_id`   BIGINT UNSIGNED NOT NULL COMMENT '操作人 admin_user.id（文件水印 = 操作人 + 导出时间）',
  `operator_name` VARCHAR(64)     DEFAULT NULL COMMENT '操作人姓名快照（水印）',
  `created_at`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `finished_at`   DATETIME        DEFAULT NULL COMMENT '完成时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_export_task_id` (`task_id`),
  KEY `idx_export_task_operator` (`operator_id`, `created_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '通用报表导出任务';
-- 逻辑外键: export_task.operator_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）

-- ---------- 35. coupon（优惠券模板，唯一写入方：管理端）----------
-- 模板与发放记录分离：本表只描述「券长什么样」，具体发出去的每一张在 coupon_grant。
-- 折扣券的折扣率用 INT 存「折 ×10」（85 = 8.5 折），不引入 DECIMAL 以免与既有金额字段口径分裂。
CREATE TABLE `coupon` (
  `id`               BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `coupon_name`      VARCHAR(128)    NOT NULL COMMENT '券名称（后台标识 + C 端展示）',
  `coupon_type`      VARCHAR(24)     NOT NULL DEFAULT 'FULL_REDUCTION' COMMENT '券类型：FULL_REDUCTION 满减 / DISCOUNT 折扣 / CASH 无门槛现金券',
  `discount_amount`  INT             DEFAULT NULL COMMENT '满减/现金券的优惠金额（分）；DISCOUNT 类型的券本字段为空',
  `discount_rate`    INT             DEFAULT NULL COMMENT '折扣券折扣率（折 ×10，如 85 = 8.5 折）；非 DISCOUNT 类型为空',
  `min_amount`       INT             NOT NULL DEFAULT 0 COMMENT '使用门槛金额（分）；0 = 无门槛',
  `max_discount`     INT             DEFAULT NULL COMMENT '折扣券最多可优惠金额（分）；为空表示不封顶',
  `total_count`      INT             NOT NULL DEFAULT 0 COMMENT '计划发放总量；0 = 不限量',
  `issued_count`     INT             NOT NULL DEFAULT 0 COMMENT '已发放数量（冗余，避免每次 count coupon_grant）',
  `used_count`       INT             NOT NULL DEFAULT 0 COMMENT '已使用数量（冗余）',
  `per_limit`        INT             NOT NULL DEFAULT 1 COMMENT '每人限领张数',
  `scope_type`       VARCHAR(24)     NOT NULL DEFAULT 'ALL' COMMENT '适用范围：ALL 全场 / EVENT 指定活动 / TICKET_TYPE 指定票种',
  `scope_ids`        VARCHAR(512)    DEFAULT NULL COMMENT '适用范围 ID 列表（逗号分隔，对应 scope_type）',
  `valid_start_time` DATETIME        DEFAULT NULL COMMENT '有效期开始（为空表示自发放起即时生效）',
  `valid_end_time`   DATETIME        DEFAULT NULL COMMENT '有效期结束（为空表示长期有效）',
  `status`           VARCHAR(16)     NOT NULL DEFAULT 'DISABLED' COMMENT '状态：ENABLED 启用 / DISABLED 停用（新建默认停用，避免误发）',
  `remark`           VARCHAR(255)    DEFAULT NULL COMMENT '备注',
  `created_at`       DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at`       DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `created_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`          BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`          TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  KEY `idx_coupon_name` (`coupon_name`),
  KEY `idx_coupon_status` (`status`, `valid_end_time`),
  KEY `idx_coupon_type` (`coupon_type`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '优惠券模板';

-- ---------- 36. coupon_grant（优惠券发放记录，每行 = 发给某个用户的一张券）----------
-- 幂等口径：grant_no 由业务层按「发放类型 + 券 ID + 批次号 + 用户 ID」确定性拼出，
-- uk_coupon_grant_no 兜底，重复提交只会命中唯一键冲突并被业务层转成「已发放，跳过」。
CREATE TABLE `coupon_grant` (
  `id`           BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `grant_no`     VARCHAR(64)     NOT NULL COMMENT '发放流水号（幂等键，业务层确定性生成）',
  `coupon_id`    BIGINT UNSIGNED NOT NULL COMMENT '优惠券模板 coupon.id',
  `coupon_name`  VARCHAR(128)    DEFAULT NULL COMMENT '券名称快照（模板改名后仍可追溯）',
  `user_id`      BIGINT UNSIGNED DEFAULT NULL COMMENT '领取用户 user.id',
  `batch_no`     VARCHAR(40)     DEFAULT NULL COMMENT '批量发放批次号（定向发放为空）',
  `grant_type`   VARCHAR(16)     NOT NULL DEFAULT 'TARGETED' COMMENT '发放方式：TARGETED 定向 / BATCH 批量 / REDEEM 兑换码兑换',
  `grant_amount` INT             DEFAULT NULL COMMENT '本张券的优惠额度快照（分；DISCOUNT 券存折算上限）',
  `status`       VARCHAR(16)     NOT NULL DEFAULT 'UNUSED' COMMENT '状态：UNUSED 未使用 / USED 已使用 / VOIDED 已作废 / EXPIRED 已过期',
  `grant_time`   DATETIME        DEFAULT NULL COMMENT '发放时间',
  `used_time`    DATETIME        DEFAULT NULL COMMENT '使用时间',
  `order_id`     BIGINT UNSIGNED DEFAULT NULL COMMENT '核销该券的订单 `order`.id',
  `used_amount`  INT             DEFAULT NULL COMMENT '实际抵扣金额（分）',
  `operator_id`  BIGINT UNSIGNED DEFAULT NULL COMMENT '发放操作人 admin_user.id',
  `remark`       VARCHAR(255)    DEFAULT NULL COMMENT '备注（批量发放时记录活动/用途）',
  `created_at`   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at`   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `created_by`   BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`   BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`      BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`      TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_coupon_grant_no` (`grant_no`),
  KEY `idx_coupon_grant_coupon` (`coupon_id`, `status`),
  KEY `idx_coupon_grant_user` (`user_id`, `status`),
  KEY `idx_coupon_grant_batch` (`batch_no`),
  KEY `idx_coupon_grant_time` (`grant_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '优惠券发放记录';
-- 逻辑外键: coupon_grant.coupon_id -> coupon.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: coupon_grant.user_id   -> user.id（不建物理外键）
-- 逻辑外键: coupon_grant.order_id  -> `order`.id（不建物理外键；`order` 是 MySQL 保留字，写 SQL 必须加反引号）
-- 逻辑外键: coupon_grant.operator_id -> admin_user.id（不建物理外键）

-- ---------- 37. redeem_code（兑换码，批次与码同表，批次字段冗余）----------
-- 契约 MKT-06 要批次列表，MKT-07/08/09 操作码：采用「每张码一行 + 批次字段冗余」，
-- 批次列表由 service 层 GROUP BY batch_no 聚合。code 由业务层用安全随机生成，uk_redeem_code 兜底唯一。
CREATE TABLE `redeem_code` (
  `id`           BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `batch_no`     VARCHAR(40)     NOT NULL COMMENT '批次号（RC + 时间戳 + 随机）',
  `batch_name`   VARCHAR(128)    NOT NULL COMMENT '批次名称（如 2026 元旦活动兑换码）',
  `code`         VARCHAR(32)     NOT NULL COMMENT '兑换码（安全随机，不可猜测）',
  `coupon_id`    BIGINT UNSIGNED DEFAULT NULL COMMENT '关联优惠券模板 coupon.id（为空表示仅兑换权益无券）',
  `coupon_name`  VARCHAR(128)    DEFAULT NULL COMMENT '券名称快照',
  `status`       VARCHAR(16)     NOT NULL DEFAULT 'UNUSED' COMMENT '状态：UNUSED 未使用 / USED 已使用 / VOIDED 已作废',
  `used_user_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '使用人 user.id',
  `used_time`    DATETIME        DEFAULT NULL COMMENT '使用时间',
  `order_id`     BIGINT UNSIGNED DEFAULT NULL COMMENT '使用订单 `order`.id',
  `valid_start_time` DATETIME    DEFAULT NULL COMMENT '有效期开始',
  `valid_end_time`   DATETIME    DEFAULT NULL COMMENT '有效期结束',
  `operator_id`  BIGINT UNSIGNED DEFAULT NULL COMMENT '生成/作废操作人 admin_user.id',
  `remark`       VARCHAR(255)    DEFAULT NULL COMMENT '备注',
  `created_at`   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at`   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `created_by`   BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`   BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`      BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`      TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_redeem_code` (`code`),
  KEY `idx_redeem_batch` (`batch_no`, `status`),
  KEY `idx_redeem_status` (`status`, `valid_end_time`),
  KEY `idx_redeem_coupon` (`coupon_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '兑换码（批次与码同表，批次字段冗余）';
-- 逻辑外键: redeem_code.coupon_id -> coupon.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: redeem_code.used_user_id -> user.id（不建物理外键）

-- ---------- 38. notice（公告，唯一写入方：管理端）----------
-- 公告需要生效时段、置顶、草稿/发布态、按活动投放，属列表实体语义而非配置项语义，
-- 故单独建表，与 cms_config（键值对配置）互不干扰。
CREATE TABLE `notice` (
  `id`           BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `title`        VARCHAR(128)    NOT NULL COMMENT '公告标题',
  `notice_type`  VARCHAR(24)     NOT NULL DEFAULT 'SITE' COMMENT '公告类型：SITE 全站公告 / HOME 首页弹窗 / EVENT 活动公告',
  `content`      MEDIUMTEXT      DEFAULT NULL COMMENT '公告正文（富文本 HTML）',
  `event_id`     BIGINT UNSIGNED DEFAULT NULL COMMENT '关联活动 event.id（notice_type = EVENT 时必填）',
  `start_time`   DATETIME        DEFAULT NULL COMMENT '生效开始时间（为空表示立即生效）',
  `end_time`     DATETIME        DEFAULT NULL COMMENT '生效结束时间（为空表示长期有效）',
  `is_top`       TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否置顶：0 否 / 1 是',
  `sort`         INT             NOT NULL DEFAULT 0 COMMENT '排序（升序，置顶项优先）',
  `status`       VARCHAR(16)     NOT NULL DEFAULT 'DRAFT' COMMENT '状态：DRAFT 草稿 / PUBLISHED 已发布 / OFFLINE 已下线',
  `publish_time` DATETIME        DEFAULT NULL COMMENT '发布时间',
  `publisher_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '发布人 admin_user.id',
  `remark`       VARCHAR(255)    DEFAULT NULL COMMENT '备注',
  `created_at`   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at`   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `created_by`   BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`   BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`      BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`      TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  KEY `idx_notice_status_time` (`status`, `start_time`, `end_time`),
  KEY `idx_notice_top_sort` (`is_top`, `sort`),
  KEY `idx_notice_event` (`event_id`),
  KEY `idx_notice_type` (`notice_type`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '公告';
-- 逻辑外键: notice.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: notice.publisher_id -> admin_user.id（不建物理外键）

-- ---------- 39. sensitive_word（留言敏感词库，唯一写入方：管理端）----------
-- 命中动作与 message.intercept_type（REJECT/REVIEW）保持同一口径；
-- 管理端写入后由应用层负责刷新缓存，库表本身只存词与命中动作。
CREATE TABLE `sensitive_word` (
  `id`          BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `word`        VARCHAR(64)     NOT NULL COMMENT '敏感词（全局唯一）',
  `level`       VARCHAR(16)     NOT NULL DEFAULT 'INTERCEPT' COMMENT '命中动作：WARN 仅提示 / REPLACE 替换 / INTERCEPT 拦截待审 / REJECT 拒绝发布',
  `replacement` VARCHAR(64)     DEFAULT NULL COMMENT '替换字符（level = REPLACE 时生效，如 **）',
  `hit_count`   INT             NOT NULL DEFAULT 0 COMMENT '累计命中次数（冗余，用于词库运营分析）',
  `status`      VARCHAR(16)     NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED 启用 / DISABLED 停用',
  `remark`      VARCHAR(255)    DEFAULT NULL COMMENT '备注',
  `created_at`  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at`  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `created_by`  BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`  BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`     BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`     TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sensitive_word` (`word`),
  KEY `idx_sensitive_word_status` (`status`, `level`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '留言敏感词库';

-- ---------- 40. signup_checkin（报名签到流水，唯一写入方：管理端）----------
-- signup_record 上已有 checked_in / checkin_time 等四个「当前状态」字段；本表是**签到流水**
-- （一次报名可多次补签/撤销留痕），与状态字段互补而非替代：状态服务高频查询，流水服务审计追溯。
CREATE TABLE `signup_checkin` (
  `id`                BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `signup_record_id`  BIGINT UNSIGNED NOT NULL COMMENT '报名记录 signup_record.id',
  `signup_item_id`    BIGINT UNSIGNED DEFAULT NULL COMMENT '报名项目 signup_item.id（冗余，便于按项目统计）',
  `event_id`          BIGINT UNSIGNED DEFAULT NULL COMMENT '活动 event.id（冗余，便于按活动统计）',
  `session_id`        BIGINT UNSIGNED DEFAULT NULL COMMENT '场次 event_session.id',
  `user_id`           BIGINT UNSIGNED DEFAULT NULL COMMENT '签到用户 user.id',
  `checkin_type`      VARCHAR(16)     NOT NULL DEFAULT 'SELF' COMMENT '签到方式：SELF 自助扫码 / ADMIN 手工补签 / REVOKE 撤销签到',
  `checkin_code`      VARCHAR(64)     DEFAULT NULL COMMENT '签到码（自助扫码时为签到码值）',
  `checkin_time`      DATETIME        NOT NULL COMMENT '签到时间',
  `checkin_admin_id`  BIGINT UNSIGNED DEFAULT NULL COMMENT '操作人 admin_user.id（手工补签 / 撤销时非空）',
  `checkin_remark`    VARCHAR(255)    DEFAULT NULL COMMENT '签到备注（手工补签必填原因，SIG-13）',
  `status`            VARCHAR(16)     NOT NULL DEFAULT 'CHECKED_IN' COMMENT '状态：CHECKED_IN 已签到 / CANCELLED 已取消',
  `remark`            VARCHAR(255)    DEFAULT NULL COMMENT '备注',
  `created_at`        DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at`        DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  `created_by`        BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`        BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`           BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`           TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  KEY `idx_signup_checkin_record` (`signup_record_id`, `status`),
  KEY `idx_signup_checkin_item` (`signup_item_id`, `checkin_time`),
  KEY `idx_signup_checkin_event` (`event_id`, `checkin_time`),
  KEY `idx_signup_checkin_user` (`user_id`, `checkin_time`),
  KEY `idx_signup_checkin_admin` (`checkin_admin_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '报名签到流水';
-- 逻辑外键: signup_checkin.signup_record_id -> signup_record.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: signup_checkin.signup_item_id   -> signup_item.id（不建物理外键）
-- 逻辑外键: signup_checkin.event_id         -> event.id（不建物理外键）
-- 逻辑外键: signup_checkin.checkin_admin_id -> admin_user.id（不建物理外键）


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
--  28  | verify_revoke_apply.ticket_id         | （无；按票聚合撤销记录时用）
--  29  | verify_revoke_apply.event_id          | （无；按活动筛撤销申请时用）
--  30  | verify_revoke_apply.session_id        | （无；通用票为 NULL，选择性差）
--  31  | verify_revoke_apply.auditor_id        | （无；审计追溯属低频）
--
-- 以上字段均为逻辑外键但缺少索引；在补建索引前，相关查询走全表扫描，
-- 需要业务层注意（这些字段多用于审计追溯与管理端低频筛选）。
-- =====================================================================

-- =====================================================================
-- 二、种子数据（管理端 RBAC 启动基线）
-- ---------------------------------------------------------------------
-- 来源：V2__init_seed.sql 全量
--       + V3（收回 OPERATOR 的 adm:event:review —— 运营可建活动/送审，审批仅超管）
--       + V9（补齐 MENU 层 34 条 + 票券管理模块目录与 3 个权限点）
--       + V13（3 个权限点 2193~2195 + 运营/核销员绑定；收回核销员巡场看板）
--       + V14（从 VIEWER 收回 adm:verify:view，连带核销管理 DIR/MENU）
--     注意：V13/V14 是「收放」而非新增，已**直接体现为最终授权语句**
--           （6.5 的权限清单、6.6 的 NOT IN 条件），不再用 DELETE 模拟历史。
-- 说明：
--   1. 固定 ID 采用「role_id * 100000 + menu_id」确定性派生，保证唯一、可读、可复算。
--   2. 初始超管 admin / Manzhan@2027（BCrypt strength=10），need_change_pwd=1
--      强制首次登录改密；该口令仅限首次登录，严禁在其他环境复用。
--      ⚠️ 2026-10-20：原种子为 Manzhan@2026，本机已改密为 @2027 且该口令长期在用，
--         故基线同步为 @2027 —— 否则每次重建库都会把本机口令打回旧值。
--   3. 本节仅在**空库初始化**时执行一次；各表非空时重复执行会因主键冲突失败（预期行为）。
-- =====================================================================

-- ---------- 1. 超级管理员账号 ----------
INSERT INTO `admin_user`
  (`id`, `username`, `password`, `nickname`, `real_name`, `status`, `is_super`,
   `need_change_pwd`, `remark`, `created_by`, `updated_by`)
VALUES
  (1, 'admin', '$2a$10$Yl1KMYbA/YA.S.3g7mndHOHbxcG7PSt2QwWP9We98BYcwtBn11p36', '超级管理员', NULL,
   'ENABLED', 1, 1, '初始超级管理员，首次登录须修改密码', 1, 1);

-- ---------- 2. 预置角色（is_system = 1，不可删除） ----------
INSERT INTO `admin_role`
  (`id`, `role_code`, `role_name`, `description`, `data_scope`, `sort`, `status`, `is_system`, `created_by`, `updated_by`)
VALUES
  (1001, 'SUPER_ADMIN', '超级管理员', '拥有全部权限；鉴权链对 is_super=1 直接放行，不校验权限集合', 'ALL', 1, 'ENABLED', 1, 1, 1),
  (1002, 'OPERATOR',    '运营',       '活动/票种全量、订单关单导出、退款初审、核销与撤销核销、报名留言营销 CMS、销售与核销报表', 'ALL', 2, 'ENABLED', 1, 1, 1),
  (1003, 'AUDITOR',     '审核员',     '报名审核与材料查看、留言审核与举报处置、敏感词库；不含实名查看', 'ALL', 3, 'ENABLED', 1, 1, 1),
  (1004, 'FINANCE',     '财务',       '订单查看导出、退款两级审批与执行、全部报表与支付对账、实名查看与实名审计', 'ALL', 4, 'ENABLED', 1, 1, 1),
  (1005, 'VERIFIER',    '核销员',     '仅扫码核销与核销记录查看、巡场看板；无撤销核销权限', 'ALL', 5, 'ENABLED', 1, 1, 1),
  (1006, 'VIEWER',      '只读观察者', '各业务模块只读权限与看板；无任何写权限、无任何导出权限、不可查看实名', 'ALL', 6, 'ENABLED', 1, 1, 1);

-- ---------- 3. 模块目录（menu_type = DIR，共 14 个：V9 新增票券管理） ----------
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
  (2013, 0, '数据看板', 'DIR', '/dashboard',  NULL, NULL, 'dashboard',13, 1),
  (2014, 0, '票券管理', 'DIR', '/ticket',     NULL, NULL, 'ticket',   14, 1);

-- ---------- 4. 权限点（menu_type = BUTTON，本节 91 个：V2 的 84 + V9 的 3 票券 + V13 的 3 + 2026-10-20 的 1 撤销申请）----------
--             （另有 V11 在本文件末「V11 增量种子」节追加 5 个，全库合计 95 个）
--     编号区间与模块对应关系：
--       system     2101-2118 (18)   event      2119-2126 (8)    tickettype 2127-2134 (8)
--       order      2135-2139 (5)    refund     2140-2143 (4)    verify     2144-2146 (3)
--       signup     2147-2152 (6)    message    2153-2157 (5)    user       2158-2163 (6)
--       marketing  2164-2169 (6)    report     2170-2175 (6)    cms        2176-2182 (7)
--       dashboard  2183-2184 (2)    ticket     2185-2187 (3，V9 新增)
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

  -- ---------- verify（3 + V13 增量 3 + 2026-10-20 增量 1）----------
  (2144, 2006, '扫码核销',     'BUTTON', NULL, NULL, 'adm:verify:scan',              NULL,  1, 0),
  (2145, 2006, '核销记录',     'BUTTON', NULL, NULL, 'adm:verify:view',              NULL,  2, 0),
  (2146, 2006, '撤销核销',     'BUTTON', NULL, NULL, 'adm:verify:revoke',            NULL,  3, 0),
  -- V13 新增：核销记录的两级可见性 + 通行证扫码（只读查身份）
  (2193, 2006, '查看全部核销记录', 'BUTTON', NULL, NULL, 'adm:verify:view:all',      NULL,  4, 0),
  (2194, 2006, '通行证扫码',       'BUTTON', NULL, NULL, 'adm:pass:scan',            NULL,  5, 0),
  (2195, 2006, '通行证实名明文',   'BUTTON', NULL, NULL, 'adm:pass:identity',        NULL,  6, 0),
  -- 2026-10-20 新增：核销员「误扫可当场处理」的轻量申请通道
  --   核销员不持有 adm:verify:revoke（BR-VER-011），撤销由超管/运营审批后执行；
  --   仅授予 VERIFIER（见 6.5），其余角色与撤销无关，不授予。
  (2246, 2006, '撤销核销申请',     'BUTTON', NULL, NULL, 'adm:verify:revoke:apply',  NULL,  7, 0),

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
  (2184, 2013, '巡场看板',     'BUTTON', NULL, NULL, 'adm:dashboard:patrol',         NULL,  2, 0),

  -- ---------- ticket（3，V9 新增）----------
  (2185, 2014, '票券查询',     'BUTTON', NULL, NULL, 'adm:ticket:view',              NULL,  1, 0),
  (2186, 2014, '票券补发',     'BUTTON', NULL, NULL, 'adm:ticket:reissue',           NULL,  2, 0),
  (2187, 2014, '票券作废',     'BUTTON', NULL, NULL, 'adm:ticket:void',              NULL,  3, 0);

-- ---------- 5. 页面导航（menu_type = MENU，共 34 条，V9 新增） ----------
-- 路由取自 docs/PRD-admin.md 第 5 章「页面清单」；component 留 NULL，
-- 待前端工程 manzhan-admin-web 路由结构确定后按 route_path 回填。
-- 带 :id 的详情/编辑页（如 /event/edit/:id）不进导航，故不建行。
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

  -- 票券管理（2014）
  (2234, 2014, '票券列表',   'MENU', '/ticket/list',        NULL, NULL, NULL, 1, 1);

-- ---------- 6. 角色 → 权限映射（口径：API-CONTRACT-ADMIN.md §7.3 + §7.1） ----------

-- 6.1 SUPER_ADMIN：全部菜单（含 V9 新增节点）
--     超管鉴权链对 is_super=1 直接放行、不读权限集合，但前端菜单树仍按本映射渲染，故必须插满。
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1001 * 100000 + m.`id`, 1001, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0;

-- 6.2 OPERATOR：运营
--     注意（V3 裁决）：**不含 adm:event:review** —— 运营可建活动/送审/上下架，审批仅超管。
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1002 * 100000 + m.`id`, 1002, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND m.`menu_type` = 'BUTTON'
  AND m.`perm_code` IN (
    -- 活动、票种：全量授予，但活动审核（adm:event:review）已按 V3 收回，仅超管保留
    'adm:event:view', 'adm:event:create', 'adm:event:update', 'adm:event:delete',
    'adm:event:publish', 'adm:event:session', 'adm:event:copy',
    'adm:tickettype:view', 'adm:tickettype:create', 'adm:tickettype:update', 'adm:tickettype:status',
    'adm:tickettype:stock', 'adm:tickettype:bind', 'adm:tickettype:sort', 'adm:tickettype:batch',
    -- 订单：文档列 close / export；view 为操作前置，按最小可用补充
    'adm:order:view', 'adm:order:close', 'adm:order:export',
    -- 退款：仅初审；文档明确不含 final-review
    'adm:refund:view', 'adm:refund:first-review',
    -- 核销：文档列 revoke；§7.1 中运营对核销接口为 ●，故补 scan / view
    --      V13：运营额外持有 view:all（看全局核销记录）与通行证扫码/明文
    'adm:verify:scan', 'adm:verify:view', 'adm:verify:view:all', 'adm:verify:revoke',
    'adm:pass:scan', 'adm:pass:identity',
    -- ⚠️ 运营的志愿者模块授权（adm:pass:apply:* / adm:pass:audit / adm:pass:list）
    --    **不在这里**：2241~2248 在文件后半的志愿者批次才插入，本段执行时它们还不存在，
    --    写在这里会静默匹配 0 行。授权见「志愿者批次」段末尾的 2026-10-20 并入块。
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

-- 6.3 AUDITOR：审核员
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

-- 6.4 FINANCE：财务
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

-- 6.5 VERIFIER：核销员
--     文档明确「无 adm:verify:revoke」；V13 又收紧两处：
--       · 收回 adm:dashboard:patrol 巡场看板 —— 连带 DIR 2013 与 MENU 2233
--         由 6.7 的推导规则自动不再授予（无权限点 ⇒ 无目录 ⇒ 无页面）；
--       · 核销记录**只看得到自己的** —— 所以刻意**不给** adm:verify:view:all，
--         后端在无该权限时会把 verifyAdminId 强制覆写为当前登录人。
--     V13 新增 adm:pass:scan（通行证扫码查身份，只读不核销）；
--     刻意**不给** adm:pass:identity —— 核销员确认「是不是本人」用脱敏 + 证件尾号已足够。
--     2026-10-20 新增 adm:verify:revoke:apply：核销员「误扫可当场处理」的轻量申请通道
--     （自己不能撤，发起申请由超管/运营审批后执行）。
--     ⚠️ **刻意不给 adm:signup:checkin**：历史上曾为「核销员 H5 做志愿者签到」绑过，
--        后按 MOBILE-APP-MVP §1 裁决 5「志愿者签到归超管/运营，核销员不可见」收回。
--        基线已按净效果收敛（不再出现该绑定），**不要补回**。
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1005 * 100000 + m.`id`, 1005, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND m.`menu_type` = 'BUTTON'
  AND m.`perm_code` IN (
    'adm:verify:scan', 'adm:verify:view', 'adm:verify:revoke:apply',
    'adm:pass:scan'
  );

-- 6.6 VIEWER：只读观察者
--     所有以 :view 结尾的权限，排除系统管理模块、实名脱敏查看、**核销记录**；
--     另补报表类只读权限（report 模块的权限标识不以 :view 结尾）与敏感词库查看。
--     注意 1：排除票券模块（adm:ticket:*）—— V9 裁决其角色归属待检查点 4 评审，
--     在此之前除 SUPER_ADMIN 外任何角色不得自动获得。
--     注意 2（V14）：排除 adm:verify:view —— 产品口径明确「核销记录只给超管/运营/核销员」。
--     观察者既不核销、也不会被授予 view:all，留着它只会得到一个恒空页面；
--     排除后 6.7 推导规则顺带不再授予 DIR 2006 与 MENU 2213/2214/2215。
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1006 * 100000 + m.`id`, 1006, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND m.`menu_type` = 'BUTTON'
  AND m.`perm_code` NOT LIKE 'adm:ticket:%'
  AND (
        (m.`perm_code` LIKE 'adm:%:view'
         AND m.`perm_code` NOT LIKE 'adm:system:%'
         AND m.`perm_code` NOT IN ('adm:user:realname:view', 'adm:verify:view'))
     OR m.`perm_code` IN (
          'adm:report:sales', 'adm:report:session', 'adm:report:refund',
          'adm:report:verify', 'adm:report:reconcile',
          'adm:message:sensitive'
        )
      );

-- 6.7 为非超管角色补齐「模块目录 + 页面」节点
--     规则：只要该角色在某个模块下拥有至少一个权限点，就授予该模块的 DIR 节点，
--           以及该模块下的 MENU 页面（V9 扩展），否则导航树点不进任何东西。
--     依赖顺序：必须在 6.2 ~ 6.6 的按钮权限插入之后执行。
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

INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT r.`id` * 100000 + m.`id`, r.`id`, m.`id`, 1
FROM `admin_role` r
JOIN `admin_menu` m
  ON m.`menu_type` = 'MENU' AND m.`deleted` = 0
WHERE r.`id` IN (1002, 1003, 1004, 1005, 1006)
  AND r.`deleted` = 0
  AND EXISTS (
        SELECT 1
        FROM `admin_role_menu` rm
        JOIN `admin_menu` b ON b.`id` = rm.`menu_id`
        WHERE rm.`role_id` = r.`id`
          AND b.`parent_id` = m.`parent_id`
      );

-- ---------- 7. 超管账号 → 角色 ----------
INSERT INTO `admin_user_role` (`id`, `admin_user_id`, `role_id`, `created_by`)
VALUES (1, 1, 1001, 1);

-- =====================================================================
-- 种子数据核对（初始化后执行，期望值 —— 2026-10-20 空库实跑实测）：
--   SELECT menu_type, COUNT(*) FROM admin_menu GROUP BY menu_type;
--     → DIR = 16、MENU = 38、BUTTON = 105
--       构成：V2 基础 13 DIR / 84 BUTTON、V9 票券 1 DIR / 34 MENU / 3 BUTTON、
--             V11 公共支撑 1 DIR / 1 MENU / 5 BUTTON、V13 志愿者 1 DIR / 2 MENU / 8 BUTTON、
--             2026-10-20 增量 2 BUTTON（2246 撤销申请 / 2247 发放记录）+ 1 MENU（2248）。
--       ⚠️ 本段历史版本只统计到 95/15/36 —— 漏了 V13 志愿者批次的 8 BUTTON / 1 DIR / 2 MENU。
--          已按实跑校正，改基线后请重新跑一遍本查询，不要沿用旧数字。
--   SELECT COUNT(*) FROM admin_user;                       → 1
--   SELECT COUNT(*) FROM admin_role;                       → 6
--   SELECT COUNT(*) FROM admin_role_menu rm
--     JOIN admin_menu m ON m.id = rm.menu_id
--    WHERE m.perm_code = 'adm:event:review' AND rm.role_id = 1002;
--     → 0（V3：活动审核已从 OPERATOR 收回，仅 SUPER_ADMIN 可审）
--
-- 【V13/V14 专项核对】
--   -- 核销记录权限归属：期望 超管/运营/核销员 各 1，只读观察者 0（V14）
--   SELECT r.role_code, COUNT(*) FROM admin_role_menu rm
--     JOIN admin_role r ON r.id = rm.role_id
--    WHERE rm.menu_id = 2145 GROUP BY r.role_code ORDER BY r.role_code;
--
--   -- 查看全部核销记录：期望仅 超管 + 运营（V13）
--   SELECT r.role_code FROM admin_role_menu rm
--     JOIN admin_role r ON r.id = rm.role_id
--    WHERE rm.menu_id = 2193 ORDER BY r.role_code;
--
--   -- 只读观察者在核销管理模块下应为 0 行（V14）
--   SELECT COUNT(*) FROM admin_role_menu
--    WHERE role_id = 1006 AND menu_id IN (2006, 2145, 2213, 2214, 2215);
--
--   -- 核销员不应再有巡场看板（V13）：期望 0
--   SELECT COUNT(*) FROM admin_role_menu
--    WHERE role_id = 1005 AND menu_id IN (2013, 2184, 2233);
--
-- 【V12 演示种子核对】
--   SELECT COUNT(*) FROM `event` WHERE status='ON_SALE' AND deleted=0;        → 2
--   SELECT COUNT(*) FROM `event_session` WHERE status='ENABLED' AND deleted=0; → 4
--   SELECT COUNT(*) FROM `ticket_type` WHERE status='ON_SALE' AND deleted=0;  → 6
--   SELECT COUNT(*) FROM `dict_data` WHERE dict_code='pass_type' AND deleted=0; → 7
--   -- ⛔ 反向核对：确认没有个人身份数据被种进来（期望全为 0）
--   SELECT COUNT(*) FROM `realname`; SELECT COUNT(*) FROM `pass`; SELECT COUNT(*) FROM `pass_apply`;
-- =====================================================================


-- =====================================================================
-- V11 增量种子（公共支撑目录 + 5 权限点 + 导出任务中心页面，仅绑超管）
-- ---------------------------------------------------------------------
-- 与 V11__p1_marketing_cms_tables_and_perms.sql 逐条一致：
--   · DIR 2015 公共支撑（承载 adm:common:*，2001–2014 已被既有目录占用）
--   · BUTTON 2188–2192 五个细粒度权限点（对 §7.2 的 84 个口径是增量扩展，
--     原 adm:message:sensitive / adm:message:report 仍存在且继续使用）
--   · MENU 2235 导出任务中心
--   · 仅绑定 SUPER_ADMIN（admin_role.id = 1001，is_super = 1）；其余角色归属待评审，
--     与 V9「票券模块」同口径处理。admin_role_menu.id 用「role_id * 100000 + menu_id」派生。
-- =====================================================================

INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2015, 0, '公共支撑', 'DIR', '/common', NULL, NULL, 'tool', 15, 0);

INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2188, 2008, '敏感词查看',   'BUTTON', NULL, NULL, 'adm:message:sensitive:view', NULL, 6, 0),
  (2189, 2008, '敏感词维护',   'BUTTON', NULL, NULL, 'adm:message:sensitive:edit', NULL, 7, 0),
  (2190, 2008, '举报处置',     'BUTTON', NULL, NULL, 'adm:message:report:handle',  NULL, 8, 0),
  (2191, 2015, '站内消息',     'BUTTON', NULL, NULL, 'adm:common:message',         NULL, 1, 0),
  (2192, 2015, '导出任务中心', 'BUTTON', NULL, NULL, 'adm:common:export',          NULL, 2, 0);

INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2235, 2015, '导出任务中心', 'MENU', '/common/export-tasks', NULL, NULL, NULL, 1, 1);

INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1001 * 100000 + m.`id`, 1001, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND (m.`id` = 2015 OR m.`id` BETWEEN 2188 AND 2192 OR m.`id` = 2235);


-- =====================================================================
-- V12 增量种子（C 端演示业务数据；纯业务数据，无 RBAC 改动）
-- ---------------------------------------------------------------------
-- 来源：V12__c_demo_seed.sql 全量（该迁移已并入本基线，故不再单列迁移文件）。
-- 目的：让「首页活动列表 → 活动详情 → 票种 → 下单」演示闭环有数据可跑 ——
--       此前 C 端业务表**零种子**：列表恒空、详情 41005、下单第一步即断。
-- 纪律：本节 INSERT 一律 INSERT IGNORE（允许反复执行，冲突不抛 1062）；
--       固定 ID 取 900x_0000_0000_000_xxx 高位段，与雪花 ID 不会碰撞；
--       **不种** user / realname / pass / pass_apply —— 实名与证件类数据严禁入库，
--       而 pass.realname_id 为 NOT NULL 且逻辑外键指向 realname.id，
--       种 pass 就必须先种实名 ⇒ 与铁律冲突，故主动不种通行证记录；
--       通行证类型改以 dict_type / dict_data 表达（纯枚举元数据，无个人身份）。
-- 核对：见上方「种子数据核对」的 V12 专项 5 条。
-- =====================================================================

-- =====================================================================
-- 一、活动（event）—— 2 个ON_SALE 活动
-- ---------------------------------------------------------------------
-- 字段取值依据：
--   status       = 'ON_SALE'     API-C-005 列表**只返回** ON_SALE（EventBrowseService.pageOnSale）
--   event_type   = 'TICKET'      首页「购票」Tab 只取纯售票型（MIXED/SIGNUP 归报名 Tab）
--   start_time    活动开始（当日 00:00）
--   end_time      活动结束（第 3 天 23:59:59）
--   用 `TIMESTAMP(日期, '时刻')` 而非 `日期 + INTERVAL n HOUR`：
--     前者是 MySQL 8 与 MariaDB 的共同语法，后者在两种数据库上的
--     「DATE + TIME」返回类型推导不一致（DATE vs DATETIME），跨库有坑。
-- =====================================================================

INSERT IGNORE INTO `event` (
  `id`, `title`, `subtitle`, `cover_url`, `event_type`,
  `start_time`, `end_time`, `city`, `venue`, `address`,
  `longitude`, `latitude`, `area`,
  `detail_rich`, `rule_tips`, `announcement`,
  `status`, `publish_time`, `sort`, `view_count`, `remark`,
  `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(
  9001000000000000001,
  '夏日漫展·幻境嘉年华（演示活动）',
  '两天展期，一票通行，含限定周边',
  'https://cdn.example-manzhan.cn/demo/event-summer-fair-cover.jpg',
  'TICKET',
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 30 DAY), '00:00:00'),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 32 DAY), '23:59:59'),
  '上海',
  '国家会展中心（上海）1 号馆',
  '上海市青浦区崧泽大道333 号',
  121.288970,
  31.187400,
  '12000',
  '<p>本活动为<b>演示数据</b>，不构成真实交易凭证。</p><p>展期两天，按天购票：单日票仅限所选场次当日入场；VIP 双日票可两日通行。</p><p>现场实行实名核验，一票一证，入场需携带与实名一致的证件原件。</p>',
  '1. 单日票按场次入场，VIP 双日票两日通用；<br/>2. 每单最多购买 6 张，每张票需单独绑定入场人实名；<br/>3. 门票一经核销不可再次入场；<br/>4. 本活动为系统演示用途，出票信息不具备任何真实效力。',
  '【演示公告】本活动、票种与库存均为演示种子数据，出票结果不构成真实票务凭证。',
  'ON_SALE',
  NOW(),
  100,
  0,
  '演示种子数据（V12），非真实运营活动',
  NULL, NULL, 0, 0
),
(
  9001000000000000002,
  '冬日漫展·星光剧场（演示活动）',
  '室内场馆，小而精的主题快闪',
  'https://cdn.example-manzhan.cn/demo/event-winter-show-cover.jpg',
  'TICKET',
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 45 DAY), '00:00:00'),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 46 DAY), '23:59:59'),
  '杭州',
  '杭州国际博览中心 3 号馆',
  '杭州市萧山区奔竞大道 1818 号',
  120.211700,
  30.191300,
  '4500',
  '<p>本活动为<b>演示数据</b>，不构成真实交易凭证。</p><p>单日快闪展，室内场馆，设普通票与 VIP 票两个票档。</p>',
  '1. 门票按场次使用，过期未入场视为放弃；<br/>2. 每张票需绑定入场人实名；<br/>3. 本活动为系统演示用途。',
  NULL,
  'ON_SALE',
  NOW(),
  90,
  0,
  '演示种子数据（V12），非真实运营活动',
  NULL, NULL, 0, 0
);


-- =====================================================================
-- 二、场次（event_session）—— 每个活动 2 个场次（按天购票）
-- ---------------------------------------------------------------------
-- 字段取值依据：
--   session_name长度 ≤ 64（V1 约束）
--   checkin_rule  = 'DATE_MATCH'  按日期匹配（漫展主流是「按天购票」）
--   status        = 'ENABLED'     EventBrowseService.detail 只内嵌 isEnabled=true 的场次
--   entry_limit_default = 1       普通票默认入场 1 次
--   capacity      设容量上限，供 listSessions 计算 soldOut
--   session_date  = 活动 start_time 同日（CURDATE + 30 / 45）
--   start_time / end_time 用 `TIMESTAMP(日期, '时刻')` 拼装（同上，跨库安全）
--
-- 唯一键：uk_event_session_date(event_id, session_date, session_name, deleted)
--   ⇒ INSERT IGNORE 保证重复执行不报1062。
-- =====================================================================

INSERT IGNORE INTO `event_session` (
  `id`, `event_id`, `session_name`, `session_date`,
  `start_time`, `end_time`, `capacity`,
  `checkin_rule`, `entry_limit_default`, `status`, `sort`,
  `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(
  9002000000000000001, 9001000000000000001,
  '第一天（上午场）', DATE_ADD(CURDATE(), INTERVAL 30 DAY),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 30 DAY), '09:00:00'),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 30 DAY), '17:00:00'),
  300, 'DATE_MATCH', 1, 'ENABLED', 1, NULL, NULL, 0, 0
),
(
  9002000000000000002, 9001000000000000001,
  '第二天（全天场）', DATE_ADD(CURDATE(), INTERVAL 31 DAY),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 31 DAY), '09:00:00'),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 31 DAY), '17:00:00'),
  300, 'DATE_MATCH', 1, 'ENABLED', 2, NULL, NULL, 0, 0
),
(
  9002000000000000003, 9001000000000000002,
  '开展日（全天场）', DATE_ADD(CURDATE(), INTERVAL 45 DAY),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 45 DAY), '10:00:00'),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 45 DAY), '18:00:00'),
  150, 'DATE_MATCH', 1, 'ENABLED', 1, NULL, NULL, 0, 0
),
(
  9002000000000000004, 9001000000000000002,
  '开展日（夜场）', DATE_ADD(CURDATE(), INTERVAL 45 DAY),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 45 DAY), '18:00:00'),
  TIMESTAMP(DATE_ADD(CURDATE(), INTERVAL 45 DAY), '21:00:00'),
  80, 'TIME_WINDOW', 1, 'ENABLED', 2, NULL, NULL, 0, 0
);


-- =====================================================================
-- 三、票种（ticket_type）—— 每场次 1 个票档，活动 1 另加 1 个双日 VIP
-- ---------------------------------------------------------------------
-- 字段取值依据（与 V8冻结的业务参数对齐，**不可凭印象写**）：
--   session_bind_type    = 'SINGLE_SESSION'   V8 已把默认值改为 SINGLE_SESSION
--                                               （漫展主流是按天购票）
--   ticket_category      ∈ {NORMAL, VIP}      V7 已把票档收敛为**仅二值**
--                                               （PRESS / GUEST 已移除）
--   price                单位「分」          契约 §2.1 全站金额单位
--   available_stock      = total_stock        StockService 是available_stock 的
--                                               **唯一写入口**，种子阶段三列相等即一致
--   limit_per_order      = 6                 §10.1 冻结值，且与
--                                               CommonProperties.c.order.max-items=6 一致
--   limit_per_idcard     = 1                 一人一票一证（BR-BUY-002）；
--                                               与 ticket表生成列 dedup_key
--                                               （realname_id-session_id-ticket_category）
--                                               的唯一约束同口径
--   limit_scope          = 'PER_TICKET_TYPE'  V1 默认值
--   refund_rollback_stock= 0                 **V8 已把默认值改为 0**（展会类口径）
--   entry_limit          普通票 1 / VIP 3    产品决策 D5（VIP 可多次入场）
--   original_price       非空时前端展示划线价（components/price 的 original 属性）
--
-- ⚠️ 限购联动提醒（演示时必读）：
--   ticket.dedup_key = realname_id-session_id-ticket_category
--   ⇒ 买 2 张必须绑**两个不同的实名**（BR-RN-014 / 40218）。
--   演示前请先在「实名管理」页录入 ≥ 2 条实名，否则第2 张会被
--   「该证件在本场次已购买过同类门票」拦住。
-- =====================================================================

INSERT IGNORE INTO `ticket_type` (
  `id`, `event_id`, `session_id`, `session_bind_type`,
  `name`, `ticket_category`, `price`, `original_price`, `price_desc`,
  `total_stock`, `sold_stock`, `locked_stock`, `available_stock`,
  `entry_limit`,
  `sale_start_time`, `sale_end_time`,
  `limit_per_order`, `limit_per_idcard`, `limit_scope`, `refund_rollback_stock`,
  `description`, `purchase_notice`, `sort`, `status`,
  `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(
  -- 活动一 · 第一天 · 普通票
  9003000000000000001, 9001000000000000001, 9002000000000000001, 'SINGLE_SESSION',
  '单日普通票', 'NORMAL',
  12800, 15800, '单日入场，含基础周边礼包',
  300, 0, 0, 300,
  1,
  NULL, NULL,
  6, 1, 'PER_TICKET_TYPE', 0,
  '单日普通票：仅限所选场次当日入场一次。含基础周边礼包一份。',
  '实名核验入场，一票一证；门票一经核销不可再次入场。',
  1, 'ON_SALE', NULL, NULL, 0, 0
),
(
  -- 活动一 · 第二天 · 普通票
  9003000000000000002, 9001000000000000001, 9002000000000000002, 'SINGLE_SESSION',
  '单日普通票', 'NORMAL',
  12800, 15800, '单日入场，含基础周边礼包',
  300, 0, 0, 300,
  1,
  NULL, NULL,
  6, 1, 'PER_TICKET_TYPE', 0,
  '单日普通票：仅限所选场次当日入场一次。含基础周边礼包一份。',
  '实名核验入场，一票一证；门票一经核销不可再次入场。',
  2, 'ON_SALE', NULL, NULL, 0, 0
),
(
  -- 活动一 · 双日 VIP（全场通用，session_id 为空 ⇒ EVENT_WIDE）
  9003000000000000003, 9001000000000000001, NULL, 'EVENT_WIDE',
  '双日 VIP 票', 'VIP',
  38800, 45800, '两日通用，含限定周边与快速通道',
  80, 0, 0, 80,
  3,
  NULL, NULL,
  6, 1, 'PER_EVENT', 0,
  '双日 VIP 票：两日均可入场，每日限入场一次（共 3 次）；含限定周边礼包与快速通道。',
  '实名核验入场；VIP 每日可入场一次，两日共 3 次，不可转让。',
  3, 'ON_SALE', NULL, NULL, 0, 0
),
(
  -- 活动二 · 全天场 · 普通票
  9003000000000000004, 9001000000000000002, 9002000000000000003, 'SINGLE_SESSION',
  '快闪展普通票', 'NORMAL',
  8800, 10800, '室内场，单日入场',
  150, 0, 0, 150,
  1,
  NULL, NULL,
  6, 1, 'PER_TICKET_TYPE', 0,
  '快闪展普通票：开展日全天场可入场一次。',
  '实名核验入场，一票一证。',
  1, 'ON_SALE', NULL, NULL, 0, 0
),
(
  -- 活动二 · 夜场 · 普通票
  9003000000000000005, 9001000000000000002, 9002000000000000004, 'SINGLE_SESSION',
  '快闪展夜场票', 'NORMAL',
  6800, NULL, '夜场限定，入场时间 18:00-21:00',
  80, 0, 0, 80,
  1,
  NULL, NULL,
  6, 1, 'PER_TICKET_TYPE', 0,
  '快闪展夜场票：仅夜场时段（18:00-21:00）可入场。',
  '实名核验入场；检票时间窗见场次配置。',
  2, 'ON_SALE', NULL, NULL, 0, 0
),
(
  -- 活动二 · 全天场 · VIP
  9003000000000000006, 9001000000000000002, 9002000000000000003, 'SINGLE_SESSION',
  '快闪展 VIP 票', 'VIP',
  18800, NULL, '含限定周边与快速通道',
  40, 0, 0, 40,
  3,
  NULL, NULL,
  6, 1, 'PER_TICKET_TYPE', 0,
  '快闪展 VIP 票：含限定周边礼包与快速通道，每日限入场一次（共 3 次）。',
  '实名核验入场，不可转让。',
  3, 'ON_SALE', NULL, NULL, 0, 0
);


-- =====================================================================
-- 四、pass_type字典（dict_type + dict_data）
-- ---------------------------------------------------------------------
-- 为什么种字典而不种 pass 记录：
--   ① `pass` / `pass_apply` 的 realname_id 均为 NOT NULL 且逻辑外键指向
--      `realname.id` ⇒ 种pass 必须先种 realname ⇒ **触碰「个人身份数据严禁入库」铁律**
--      （见本文件头部「纪律三」）；
--   ② `pass_type` 本身**不是表**，而是 `pass.type` 与 `pass_apply.pass_type`
--      两个 VARCHAR 列的**枚举取值域**（V6 已由三值扩展为七值）。
--      把这七值落进 `dict_type` / `dict_data`，既让「通行证类型」有权威取值清单，
--      又**不含任何个人身份**，是本约束下唯一正确的落法。
--
-- 取值与中文名对齐 `constants/enums.js#PASS_TYPE` 与契约 §8.1：
--   COSER_FREE / OFFICIAL_PHOTOGRAPHER / STAFF / EXHIBITOR / PARTNER / GUEST / PRESS
-- `self_apply` 落在 remark 里（该表无该列），标明是否允许 C 端自助申请：
--   true 仅 COSER_FREE 与 OFFICIAL_PHOTOGRAPHER（BR-PASS-005 / 006）。
--
-- 唯一键：uk_dict_type_code(dict_code) / uk_dict_data_code_value(dict_code, value)
--   ⇒ INSERT IGNORE 保证重复执行不报 1062。
-- =====================================================================

INSERT IGNORE INTO `dict_type` (
  `id`, `dict_code`, `dict_name`, `is_system`, `status`, `remark`,
  `created_by`, `updated_by`, `version`, `deleted`
) VALUES (
  9004000000000000001,
  'pass_type',
  '通行证类型',
  0,
  'ENABLED',
  'V12 演示种子：pass.type / pass_apply.pass_type 的七值枚举字典（V6 冻结）',
  NULL, NULL, 0, 0
);

INSERT IGNORE INTO `dict_data` (
  `id`, `dict_code`, `dict_type_id`, `label`, `value`,
  `sort`, `css_class`, `is_system`, `status`, `remark`,
  `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9005000000000000001, 'pass_type', 9004000000000000001, 'COSER 自由行凭证', 'COSER_FREE', 1, NULL, 0, 'ENABLED', 'selfApply=true（C 端可申请，需管理端资质审核）', NULL, NULL, 0, 0),
(9005000000000000002, 'pass_type', 9004000000000000001, '官方摄影师凭证', 'OFFICIAL_PHOTOGRAPHER', 2, NULL, 0, 'ENABLED', 'selfApply=true（C 端可申请，需管理端资质审核）', NULL, NULL, 0, 0),
(9005000000000000003, 'pass_type', 9004000000000000001, '工作人员凭证', 'STAFF', 3, NULL, 0, 'ENABLED', 'selfApply=false（主办方直接发放）', NULL, NULL, 0, 0),
(9005000000000000004, 'pass_type', 9004000000000000001, '摊位摊主凭证', 'EXHIBITOR', 4, NULL, 0, 'ENABLED', 'selfApply=false（主办方直接发放）', NULL, NULL, 0, 0),
(9005000000000000005, 'pass_type', 9004000000000000001, '合作伙伴凭证', 'PARTNER', 5, NULL, 0, 'ENABLED', 'selfApply=false（主办方直接发放）', NULL, NULL, 0, 0),
(9005000000000000006, 'pass_type', 9004000000000000001, '嘉宾凭证', 'GUEST', 6, NULL, 0, 'ENABLED', 'selfApply=false（主办方直接发放）', NULL, NULL, 0, 0),
(9005000000000000007, 'pass_type', 9004000000000000001, '媒体凭证', 'PRESS', 7, NULL, 0, 'ENABLED', 'selfApply=false（主办方直接发放）', NULL, NULL, 0, 0);




-- =====================================================================
-- 以下种子/归一化段（2026-10-13 合并）
--   原 V14__c_demo_seed_banner.sql  -> banner 演示种子 4 条
--   原 V15__c_demo_seed_cover.sql    -> 2 个演示活动 cover_url 占位修正
--   原 V16__normalize_image_url.sql  -> 图片 URL 三类形态归一化（10 条 UPDATE）
-- 合并原因：项目收敛为单一 SQL 初始化文件，V1 基线作为唯一来源。
-- 顺序固定：seed banner(V14) -> 修 cover(V15) -> URL 归一化(V16)，等价原链路。
-- =====================================================================

-- ---- 原 V14：banner 演示种子 ----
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
-- 二、首页轮播补充 2 条（2026-10-20 position 收敛后并入）
-- ---------------------------------------------------------------------
-- 原 position 为 EVENT_DETAIL（活动详情页）与 SIGNUP_TOP（报名页顶部）。
-- 2026-10-20 裁决：C 端详情页图头已由 event_image（16:9 图集，见 43 号表）接管，
-- EVENT_DETAIL 不再有语义空间；SIGNUP_TOP 自建库起从未在任何页面落地。
-- banner 因此收敛为「不依附活动」的全局运营面（须知 / 招募 / 外链），
-- position 取值域仅剩 HOME_TOP（dict_data 已同步删去另两个枚举项）。
--
-- 这两条内容本就是全局性质，归入首页轮播语义正确；若运营不希望它出现在轮播，
-- 走管理端下线（status = OFFLINE）即可，无需改数据。
-- sort 顺延为 30 / 40，与前两条（10 / 20）并列会打乱轮播顺序。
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
  'HOME_TOP',
  'NONE',
  NULL,
  NULL,
  NULL, NULL,
  30,
  'ONLINE',
  NOW(), NOW(),
  NULL, NULL, 0, 0
),
(
  -- jump_type = 'NONE' 的一条同时用于验证前端 onTapBanner 的降级分支
  -- （无 eventId → toast「该推广位暂不支持跳转」）。
  9006000000000000004,
  'Coser 团体报名通道已开启',
  'demo://banner/coser-signup',
  'HOME_TOP',
  'NONE',
  NULL,
  NULL,
  NULL, NULL,
  40,
  'ONLINE',
  NOW(), NOW(),
  NULL, NULL, 0, 0
);

-- ---- 原 V15：演示活动 cover_url 占位修正 ----
UPDATE `event`
SET `cover_url` = 'demo://cover/summer'
WHERE `id` = 9001000000000000001
  AND `cover_url` LIKE '%example-manzhan%';

-- ---------- 冬日漫展·星光剧场（9001000000000000002）----------
UPDATE `event`
SET `cover_url` = 'demo://cover/winter'
WHERE `id` = 9001000000000000002
  AND `cover_url` LIKE '%example-manzhan%';

-- ---- 原 V16：演示图 URL 归一化（2026-10-16 改走普通上传通道）----
-- 微信 <image> 组件在真机上不支持 SVG，且 classpath 静态资源 /demo/** 已删除；
-- 演示图统一改为物理 PNG（uploads/banner|cover/202610/demo-<key>.png，
-- 由 scripts/gen_demo_png.py 产出、运维手动拷入），经 /api/public/file/** 提供
-- （PublicFileController 按 ImagePolicy 三段公开形状放行，banner/cover 均在白名单），
-- 管理端与小程序不改前端即可加载。对应 file_object 台账行见下方建表语句之后。
-- SUBSTRING 位置：'demo://banner/' 共 14 字符，key 从第 15 位起；
--                 'demo://cover/'  共 13 字符，key 从第 14 位起。
UPDATE `banner`
SET `image_url` = CONCAT('/api/public/file/banner/202610/demo-', SUBSTRING(`image_url`, 15), '.png')
WHERE `image_url` LIKE 'demo://banner/%';

UPDATE `event`
SET `cover_url` = CONCAT('/api/public/file/cover/202610/demo-', SUBSTRING(`cover_url`, 14), '.png')
WHERE `cover_url` LIKE 'demo://cover/%';

-- ---- 2) 形状 3：裸 objectKey → 站内路径（仅公开 bizType）------------------------
-- SUBSTRING_INDEX(..., '/', 2) 取前两段，SUBSTRING_INDEX(..., '/', -2) 取后两段，
-- 等价于把 'avatar/202610/u.jpg' 重写为 '/api/public/file/avatar/202610/u.jpg'。
-- CONCAT 前缀与 StorageProperties#publicUrlPrefix 默认值一致；
-- 运营若改了该配置，需同步改这里（迁移是历史数据的一次性归一，不读配置）。
UPDATE `user`
SET `avatar_url` = CONCAT('/api/public/file/', `avatar_url`)
WHERE `avatar_url` REGEXP '^(avatar|cover|banner)/[0-9]{6}/[A-Za-z0-9._-]+$';

UPDATE `event`
SET `cover_url` = CONCAT('/api/public/file/', `cover_url`)
WHERE `cover_url` REGEXP '^(avatar|cover|banner)/[0-9]{6}/[A-Za-z0-9._-]+$';

UPDATE `banner`
SET `image_url` = CONCAT('/api/public/file/', `image_url`)
WHERE `image_url` REGEXP '^(avatar|cover|banner)/[0-9]{6}/[A-Za-z0-9._-]+$';

-- signup_item.cover_url（项目封面）同理：
UPDATE `signup_item`
SET `cover_url` = CONCAT('/api/public/file/', `cover_url`)
WHERE `cover_url` REGEXP '^(avatar|cover|banner)/[0-9]{6}/[A-Za-z0-9._-]+$';

-- ---- 4) 形状 2：管理端自上传的两段地址 → 同样挪到 /api/public/file ----------------
-- 旧值 '/api/admin/common/download/202610/u.png' 只在管理端 :8081 上有路由；
-- 小程序连的是 C 端 :8080，用旧值必然裂图。统一改写到两个应用都提供的公开端点。
-- 注：这批文件本来就是匿名可读的（/api/admin/common/download/*.jpg 早已在
-- SecurityConfig 白名单里），改写只是换入口，不扩大匿名可读范围。
-- 只改图片扩展名：pdf / csv 仍需登录下载，路径语义不同，不能一并挪走。
UPDATE `banner`
SET `image_url` = REPLACE(`image_url`, '/api/admin/common/download/', '/api/public/file/')
WHERE `image_url` REGEXP '^/api/admin/common/download/[0-9]{6}/[A-Za-z0-9._-]+\\.(jpg|jpeg|png|gif|webp)$';

UPDATE `event`
SET `cover_url` = REPLACE(`cover_url`, '/api/admin/common/download/', '/api/public/file/')
WHERE `cover_url` REGEXP '^/api/admin/common/download/[0-9]{6}/[A-Za-z0-9._-]+\\.(jpg|jpeg|png|gif|webp)$';

UPDATE `user`
SET `avatar_url` = REPLACE(`avatar_url`, '/api/admin/common/download/', '/api/public/file/')
WHERE `avatar_url` REGEXP '^/api/admin/common/download/[0-9]{6}/[A-Za-z0-9._-]+\\.(jpg|jpeg|png|gif|webp)$';

UPDATE `signup_item`
SET `cover_url` = REPLACE(`cover_url`, '/api/admin/common/download/', '/api/public/file/')
WHERE `cover_url` REGEXP '^/api/admin/common/download/[0-9]{6}/[A-Za-z0-9._-]+\\.(jpg|jpeg|png|gif|webp)$';



-- =====================================================================
-- ▶ 原 V2__volunteer（内容逐字保留）
-- =====================================================================
-- =====================================================================
-- V2__volunteer.sql —— 志愿者档案系统（2026-10-13）
-- =====================================================================
-- 业务裁决（用户逐条冻结，详见 BUSINESS-RULES.md BR-VOL-001~007）：
--   1. 志愿者从 STAFF 拆分为独立 pass.type = VOLUNTEER（七值 → 八值），
--      STAFF 只留给工作人员；
--   2. 志愿者档案为全局实体（挂主办方、不绑活动），一人一档；
--      每场活动再走「报名 + 排班」；
--   3. 等级制：0–2 次有效出勤 = 新志愿者 / ≥3 次 = 老志愿者，不设更高档；
--      等级只影响报名优先级排序与老志愿者免审快速通道，无荣誉展示；
--   4. 有效出勤 = 报名审核通过（signup_record.status = APPROVED）
--      且 现场签到成功，落独立流水表（uk signup_record_id 幂等）；
--   5. 累计满 3 次且无违规 → 系统自动点亮「专属资格」标识（recalc 驱动）；
--   6. 资格不失效、不降级；每次入场仍须逐届申请志愿者通行证
--      （pass_apply 审核 → 发放单届 pass，valid_end = event.end_time，
--      不突破 pass.event_id NOT NULL 与 BR-PASS-007 两条既有裁决）；
--   7. 拉黑 = 志愿者档案整体 BLACKLISTED：禁再报名志愿者、停累计、
--      资格失效；不触达 pass / order / ticket，购票入场完全不受影响。
-- =====================================================================

-- ---------- 41. volunteer_profile（志愿者档案，全局实体一人一档）----------
-- 等级不落列：level 由 attendance_count 派生（<3 新 / >=3 老），
-- 阈值走参数 volunteer.elite_threshold（默认 3），改参数不迁移。
CREATE TABLE `volunteer_profile` (
  `id`                    BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `user_id`               BIGINT UNSIGNED NOT NULL COMMENT '档案主人 user.id（一人一档，全局唯一）',
  `realname_id`           BIGINT UNSIGNED NOT NULL COMMENT '建档实名 realname.id（取志愿者报名实名的快照来源）',
  `realname_mask`         VARCHAR(64)     NOT NULL COMMENT '姓名脱敏快照',
  `attendance_count`      INT             NOT NULL DEFAULT 0 COMMENT '累计有效出勤次数（缓存，由 volunteer_attendance 流水驱动）',
  `violation_count`       INT             NOT NULL DEFAULT 0 COMMENT '违规次数（管理端手工记违规累加）',
  `exclusive_qualified`   TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '专属资格标识：0 未点亮 / 1 已点亮（满 3 次且无违规且在册时系统自动置 1，记违规/拉黑自动熄灭，解除后重算恢复）',
  `status`                VARCHAR(16)     NOT NULL DEFAULT 'ACTIVE' COMMENT '档案状态：ACTIVE 在册 / BLACKLISTED 已拉黑（拉黑后禁报名志愿者、停累计、资格失效；购票入场不受影响）',
  `blacklist_reason`      VARCHAR(255)    DEFAULT NULL COMMENT '拉黑原因（拉黑时必填）',
  `blacklisted_at`        DATETIME        DEFAULT NULL COMMENT '拉黑时间',
  `first_attendance_time` DATETIME        DEFAULT NULL COMMENT '首次有效出勤时间',
  `last_attendance_time`  DATETIME        DEFAULT NULL COMMENT '最近有效出勤时间',
  `remark`                VARCHAR(255)    DEFAULT NULL COMMENT '备注',
  `created_at`            DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（建档挂点：志愿者报名项审核通过）',
  `updated_at`            DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`            BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人（管理端审核动作触发建档时为 admin_user.id）',
  `updated_by`            BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人（管理端为 admin_user.id）',
  `version`               BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`               TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除（拉黑不删档，仅切 status）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_volunteer_profile_user` (`user_id`),
  KEY `idx_vp_status` (`status`, `exclusive_qualified`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '志愿者档案（全局实体一人一档，不绑活动；等级由出勤派生）';
-- 逻辑外键: volunteer_profile.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: volunteer_profile.realname_id -> realname.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 42. volunteer_attendance（有效出勤流水，仅追加，不启用逻辑删除）----------
-- 有效出勤口径（BR-VOL-003）：报名审核通过（APPROVED）且现场签到成功；
-- 写入挂点 = 两个签到事务尾部（C 端自助签到 + 管理端手工补签），
-- 且 signup_item.category = VOLUNTEER 才记。
CREATE TABLE `volunteer_attendance` (
  `id`               BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `signup_record_id` BIGINT UNSIGNED NOT NULL COMMENT '报名记录 signup_record.id（幂等锚点，一次报名至多记一次出勤）',
  `user_id`          BIGINT UNSIGNED NOT NULL COMMENT '志愿者 user.id',
  `event_id`         BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id',
  `signup_item_id`   BIGINT UNSIGNED NOT NULL COMMENT '报名项目 signup_item.id（category = VOLUNTEER）',
  `attended_at`      DATETIME        NOT NULL COMMENT '签到成功时刻',
  `source`           VARCHAR(16)     NOT NULL COMMENT '出勤来源：CHECKIN_SELF C 端自助签到 / CHECKIN_MANUAL 管理端手工补签',
  `created_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（本表不启用逻辑删除，仅追加）',
  `created_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人（C 端自助签到为本人 user.id / 管理端补签为 admin_user.id）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_volunteer_attendance_record` (`signup_record_id`),
  KEY `idx_va_user` (`user_id`, `attended_at`),
  KEY `idx_va_event` (`event_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '志愿者有效出勤流水（仅追加；重复签到由 uk 幂等去重）';
-- 逻辑外键: volunteer_attendance.signup_record_id -> signup_record.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: volunteer_attendance.user_id -> user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: volunteer_attendance.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: volunteer_attendance.signup_item_id -> signup_item.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 43. event_image（活动详情图集，唯一写入方：管理端；2026-10-20 并入）----------
-- 语义属「活动域」（排在 event_session 之后更合适），因增量合并追加在表序列末尾。
-- 背景：详情页图头从「单张 3:4 封面 + 墨罩压字」改为「横屏多图横滑、不压字」。
-- 封面 event.cover_url 仍只用于列表 / 分享卡片（3:4 竖图），与详情图集用途不同，不合并。
-- 约定：sort 升序即展示顺序；管理端「整组替换」写入（先删后插），不做逐条 CRUD；
--       单活动最多 9 张（应用层校验 —— 上限是产品规则，不是数据完整性）。
CREATE TABLE `event_image` (
  `id`         BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `event_id`   BIGINT UNSIGNED NOT NULL COMMENT '所属活动 event.id',
  `image_url`  VARCHAR(512)    NOT NULL COMMENT '图片地址（站内相对路径或外链）',
  `sort`       INT             NOT NULL DEFAULT 0 COMMENT '展示顺序，升序',
  `created_at` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by` BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by` BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`    BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`    TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  KEY `idx_event_image_event` (`event_id`, `sort`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '活动详情图集（横屏多图）';
-- 逻辑外键: event_image.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- 44. verify_revoke_apply（核销撤销申请，核销员发起 / 超管与运营审批；2026-10-20 并入）----------
-- 语义属「票务域」（排在 verify_record 之后更合适），因增量合并追加在表序列末尾。
-- 背景（docs/VERIFY-H5-CONSOLE-DESIGN-2026-10-16.md）：BR-VER-011 明确核销员不持有
-- adm:verify:revoke。本表实现「A + 轻量申请通道」：核销员发起申请，超管/运营审批后
-- 复用 VerifyService.revoke 执行撤销。
--
-- ★ 与 pass_apply 的关键差异 —— 唯一索引：
--   pass_apply 用 uk_pass_apply(pass_apply_id) 做幂等，前提是「一次审核产出一个 pass、
--   终态不可重入」。而撤销申请**允许反复申请 → 驳回 → 再申请**，照抄唯一索引会让
--   同一条核销记录第二次 PENDING 撞唯一键。故此处只用普通索引，唯一性由 Service 层
--   在事务内查重保证。
-- ★ 三态而非 pass_apply 的四态：PENDING / APPROVED / REJECTED。
--   无 RETURNED —— 撤销申请没有「退回重提」语义，驳回后重新发起即可（新建 PENDING 行）。
CREATE TABLE `verify_revoke_apply` (
  `id`               BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `apply_no`         VARCHAR(32)     NOT NULL COMMENT '申请单号，全局唯一（VR+yyyyMMdd+10位随机）',
  `verify_record_id` BIGINT UNSIGNED NOT NULL COMMENT '目标核销记录 verify_record.id',
  `ticket_no`        VARCHAR(64)     NOT NULL COMMENT '票券码快照（现场口头核对用）',
  `ticket_id`        BIGINT UNSIGNED NOT NULL COMMENT '票券 ticket.id（冗余，便于按票聚合）',
  `event_id`         BIGINT UNSIGNED NOT NULL COMMENT '活动 event.id',
  `session_id`       BIGINT UNSIGNED DEFAULT NULL COMMENT '核销场次 event_session.id（可空：通用票）',
  `applicant_id`     BIGINT UNSIGNED NOT NULL COMMENT '发起人 admin_user.id（核销员）',
  `applicant_name`   VARCHAR(64)     NOT NULL COMMENT '发起人姓名快照',
  `reason`           VARCHAR(500)    NOT NULL COMMENT '申请原因（必填，现场必须说明为何要撤）',
  `apply_ip`         VARCHAR(64)     DEFAULT NULL COMMENT '发起 IP',
  `audit_status`     VARCHAR(16)     NOT NULL DEFAULT 'PENDING'
                     COMMENT '审核状态：PENDING 待审 / APPROVED 已批准(已执行撤销) / REJECTED 已驳回',
  `auditor_id`       BIGINT UNSIGNED DEFAULT NULL COMMENT '审核人 admin_user.id',
  `auditor_name`     VARCHAR(64)     DEFAULT NULL COMMENT '审核人姓名快照',
  `audit_time`       DATETIME        DEFAULT NULL COMMENT '审核时间',
  `audit_opinion`    VARCHAR(500)    DEFAULT NULL COMMENT '审核意见（REJECTED 必填）',
  `revoke_time`      DATETIME        DEFAULT NULL COMMENT '实际执行撤销的时间（APPROVED 时回填）',
  `created_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '创建人 admin_user.id',
  `updated_by`       BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人 admin_user.id',
  `version`          BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`          TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_vra_apply_no` (`apply_no`),
  -- ★ 刻意不加唯一键：见上方「与 pass_apply 的关键差异」
  KEY `idx_vra_record_pending` (`verify_record_id`, `audit_status`)
      COMMENT '非唯一：供「该记录是否已有 PENDING 申请」查询；唯一性由 Service 层事务内查重',
  KEY `idx_vra_status_created` (`audit_status`, `created_at`),
  KEY `idx_vra_applicant` (`applicant_id`, `created_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '核销撤销申请（核销员发起，超管/运营审批）';
-- 逻辑外键: verify_revoke_apply.verify_record_id -> verify_record.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: verify_revoke_apply.ticket_id -> ticket.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: verify_revoke_apply.event_id -> event.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: verify_revoke_apply.session_id -> event_session.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: verify_revoke_apply.applicant_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）
-- 逻辑外键: verify_revoke_apply.auditor_id -> admin_user.id（不建物理外键，见 ARCHITECTURE.md §5）


-- ---------- signup_item 加列：category（识别志愿者招募项目）----------
-- 项目名称是自由文本（如「志愿者招募」），不可作为判定依据；
-- 签到钩子与建档挂点一律按本列判定。
ALTER TABLE `signup_item`
  ADD COLUMN `category` VARCHAR(16) NOT NULL DEFAULT 'NORMAL'
    COMMENT '报名项类别：NORMAL 普通 / VOLUNTEER 志愿者招募（出勤累计与志愿者建档的判定依据） AFTER `name`',
  ADD KEY `idx_si_category` (`event_id`, `category`);


-- ---------- signup_item 加列：grant_pass_type（报名联动发证，2026-10-20 并入）----------
-- 发什么证取决于「项目性质」而不是「谁报了名」，故配置在 item 上：
-- 运营配一次，该项目所有通过者按同一规则发证。
--   NULL                   不发证（历史数据默认值，行为与加列前完全一致）
--   COSER_FREE             报名审核通过 → COSER 自由行证
--   OFFICIAL_PHOTOGRAPHER  报名审核通过 → 官方摄影师证
--   STAFF                  现场签到成功 → 工作人员证（执勤志愿者）
--   ❌ VOLUNTEER           不进本列：该类型只由 pass_apply + 运营审核产生（BR-VOL-006）
-- 「审核后发」与「签到后发」的区别是刻意的：执勤志愿者的资格确认点是到岗
-- （BR-VOL-003 有效出勤 = 报名通过 + 签到），报名通过即发证会让放鸽子的人
-- 拿到全展期免票证，只能事后人工吊销。
ALTER TABLE `signup_item`
  ADD COLUMN `grant_pass_type` VARCHAR(32) DEFAULT NULL
    COMMENT '联动发证类型：NULL 不发证；COSER_FREE / OFFICIAL_PHOTOGRAPHER（报名审核通过后发）；STAFF（现场签到后发）。VOLUNTEER 不在此列（走 pass_apply，BR-VOL-006）'
    AFTER `category`,
  ADD KEY `idx_si_grant` (`event_id`, `grant_pass_type`);


-- ---------- pass 加列：source / source_signup_record_id（来源溯源 + 报名发证幂等，2026-10-20 并入）----------
-- source 回答「这张证从哪来」，服务三件事：发放记录页按来源筛选、审核台排障、
-- 报名转化统计（将来若要区分口径，有据可依）。
-- source_signup_record_id 是本轮唯一的报名侧幂等键：报名审核通过 / 签到成功
-- 各触发一次发证，重复触发（并发、重试、批量审核）必须只产生一张证 ——
-- 由下面的 UNIQUE 兜底，而不是靠应用层「先查后插」。
-- MySQL / MariaDB 的唯一索引允许多个 NULL，故「非报名来源」的证（申证发放、
-- 主办方直发）该列保持 NULL 即可，不受约束。
-- 注意：pass.pass_apply_id 已有 uk_pass_apply，那是「申证来源」的幂等；
-- 本条是「报名来源」的幂等，两者互不干扰（一张证不会同时来自两条路径）。
ALTER TABLE `pass`
  ADD COLUMN `source` VARCHAR(16) NOT NULL DEFAULT 'APPLY'
    COMMENT '来源：APPLY C 端申证 / SIGNUP 报名联动（审核或签到触发）/ ADMIN 主办方直发'
    AFTER `pass_apply_id`,
  ADD COLUMN `source_signup_record_id` BIGINT UNSIGNED DEFAULT NULL
    COMMENT '来源报名记录 signup_record.id（source=SIGNUP 时有值，同时是报名发证的幂等键）'
    AFTER `source`,
  ADD UNIQUE KEY `uk_pass_source_signup` (`source_signup_record_id`);


-- ---------- pass 域列注释对齐（纯注释变更，无结构变更）----------
-- pass.type：七值 → 八值（新增 VOLUNTEER）；STAFF 文案收窄为「工作人员」。
-- pass_apply.pass_type：两值 → 三值（志愿者走 C 端申请，BR-VOL-006）。
ALTER TABLE `pass`
  MODIFY COLUMN `type` VARCHAR(32) NOT NULL
    COMMENT '通行证类型（八值）：COSER_FREE COSER 自由行 / OFFICIAL_PHOTOGRAPHER 官方摄影师 / STAFF 工作人员 / VOLUNTEER 志愿者 / EXHIBITOR 摊位摊主与参展商 / PARTNER 合作伙伴 / GUEST 嘉宾 / PRESS 媒体。八类一律免门票';

ALTER TABLE `pass_apply`
  MODIFY COLUMN `pass_type` VARCHAR(32) NOT NULL
    COMMENT '申请类型（三值，仅可申请类型）：COSER_FREE COSER 自由行 / OFFICIAL_PHOTOGRAPHER 官方摄影师 / VOLUNTEER 志愿者。三者走 C 端申请 + 管理端审核；其余五类（STAFF 工作人员 / EXHIBITOR 摊位摊主与参展商 / PARTNER 合作伙伴 / GUEST 嘉宾 / PRESS 媒体）由主办方直接发放、不产生 pass_apply 记录（BR-PASS-005 / BR-PASS-006）。注意本列口径窄于 pass.type 的八值';


-- ---------- pass_type 字典补 VOLUNTEER（八值对齐）----------
INSERT IGNORE INTO `dict_data` (
  `id`, `dict_code`, `dict_type_id`, `label`, `value`,
  `sort`, `css_class`, `is_system`, `status`, `remark`,
  `created_by`, `updated_by`, `version`, `deleted`
) VALUES
(9005000000000000008, 'pass_type', 9004000000000000001, '志愿者凭证', 'VOLUNTEER', 8, NULL, 0, 'ENABLED', 'selfApply=true（C 端档案页逐届申证，管理端审核发放；V2 新增）', NULL, NULL, 0, 0);

UPDATE `dict_type`
SET `remark` = 'pass.type / pass_apply.pass_type 的八值枚举字典（V2 由七值扩展，VOLUNTEER 自 STAFF 拆分）'
WHERE `dict_code` = 'pass_type' AND `deleted` = 0;


-- =====================================================================
-- admin_menu 种子（志愿者模块，仅绑 SUPER_ADMIN，其余角色归属待评审，
-- 与 V9 票券模块 / V11 公共支撑同口径）
-- ⚠️ id 不按 menu_type 分区：V1 实测 BUTTON 最大 2195，但 2201~2235 已被
--    系统管理等的 MENU 行占用 ⇒ 本迁移 BUTTON 从 2236 起、MENU 从 2244 起
-- =====================================================================

-- DIR 2016 志愿者管理
INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2016, 0, '志愿者管理', 'DIR', '/volunteer', NULL, NULL, 'user-group', 16, 1);

-- BUTTON 2236~2243（8 个）+ 2246~2247（2 个，2026-10-20 并入）
INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  -- 志愿者档案（5）
  (2236, 2016, '志愿者档案列表', 'BUTTON', NULL, NULL, 'adm:volunteer:list',        NULL, 1, 0),
  (2237, 2016, '志愿者档案详情', 'BUTTON', NULL, NULL, 'adm:volunteer:detail',     NULL, 2, 0),
  (2238, 2016, '记违规',         'BUTTON', NULL, NULL, 'adm:volunteer:violate',    NULL, 3, 0),
  (2239, 2016, '拉黑',           'BUTTON', NULL, NULL, 'adm:volunteer:blacklist',  NULL, 4, 0),
  (2240, 2016, '解除拉黑',       'BUTTON', NULL, NULL, 'adm:volunteer:unblacklist',NULL, 5, 0),
  -- 通行证申证审核（3；审核动作一个权限覆盖 approve/return/reject 三态）
  (2241, 2016, '申证列表',       'BUTTON', NULL, NULL, 'adm:pass:apply:list',      NULL, 6, 0),
  (2242, 2016, '申证详情',       'BUTTON', NULL, NULL, 'adm:pass:apply:detail',    NULL, 7, 0),
  (2243, 2016, '申证审核',       'BUTTON', NULL, NULL, 'adm:pass:audit',           NULL, 8, 0),
  -- 通行证发放记录（1，2026-10-20）：报名直发的证不进申证列表，运营需要看全部证的地方
  (2247, 2016, '通行证发放记录', 'BUTTON', NULL, NULL, 'adm:pass:list',            NULL, 9, 0);

-- MENU 2244~2245（页面导航）+ 2248（2026-10-20 并入）
INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2244, 2016, '志愿者档案',     'MENU', '/volunteer/profile',    NULL, NULL, NULL, 1, 1),
  (2245, 2016, '通行证申证审核', 'MENU', '/volunteer/pass-apply', NULL, NULL, NULL, 2, 1),
  (2248, 2016, '通行证发放记录', 'MENU', '/volunteer/pass-list',  NULL, NULL, NULL, 3, 1);

-- 仅绑 SUPER_ADMIN（is_super = 1 鉴权直通，但前端菜单树按本映射渲染，故必须插满；
-- admin_role_menu.id 派生规则与 V11 一致：role_id * 100000 + menu_id）
-- ⚠️ 范围说明：6.1 的「全部菜单」SELECT 已经覆盖了本段之前插入的节点（含 2246，
--    它在 §4 的 verify 组里），这里只需补本段新加的 2016 / 2236~2245 / 2247~2248。
--    写 INSERT IGNORE：反复调整范围时不会因撞主键中止整个基线。
INSERT IGNORE INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1001 * 100000 + m.`id`, 1001, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND (m.`id` = 2016 OR m.`id` BETWEEN 2236 AND 2245 OR m.`id` IN (2247, 2248));


-- ---------------------------------------------------------------------
-- 2026-10-20 并入：非超管角色的志愿者模块授权（原 V5 第 2 段净效果 + V7）
-- ---------------------------------------------------------------------
-- ★ 为什么放在这里，而不是前面 6.2~6.6：
--   2241~2248 是本段刚插入的节点，而 6.2~6.6 在文件前半执行（那时它们还不存在），
--   6.7 的自动推导也早已跑完。这与 V5 当初「只能手工补 DIR/MENU」是同一个原因 ——
--   增量迁移天然跑在 6.7 之后。基线里把它并到节点插入之后，才不用手工模拟历史。
--
-- 授权范围（逐条对应业务理由）：
--   OPERATOR 1002 —— 申证三权限点（移动端待办项数）+ 发放记录。
--                    原只绑超管，导致「申证只能超管审」，运营待办少一项是可见缺口。
--   AUDITOR  1003 —— 发放记录**只读**：审核时需要对照片「此人是否已有本届证」。
--   VIEWER   1006 —— 发放记录**只读**：纯读页（唯一写动作是打印，不改库）。
--   ❌ VERIFIER 1005 —— 现场扫码即可，看全量证既不必要也会放大脱敏面。
--   ❌ FINANCE  1004 —— 与财务口径无关。
--   ❌ adm:volunteer:* —— 档案写操作（记违规 / 拉黑）仍仅超管（V13 裁决）。
--
-- 导航节点按角色精确给，不套 6.7 的「有任一 BUTTON 就给该模块全部 MENU」：
-- 那会让只读角色点进「志愿者档案 / 申证审核」两个空页面（无对应权限点）。
--   OPERATOR → DIR 2016 + MENU 2244（档案）/ 2245（申证审核）/ 2248（发放记录）
--   AUDITOR、VIEWER → DIR 2016 + MENU 2248（只有发放记录）
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1002 * 100000 + m.`id`, 1002, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND m.`menu_type` = 'BUTTON'
  AND m.`perm_code` IN (
    'adm:pass:apply:list', 'adm:pass:apply:detail', 'adm:pass:audit', 'adm:pass:list');

INSERT IGNORE INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT r.`id` * 100000 + m.`id`, r.`id`, m.`id`, 1
FROM `admin_role` r
JOIN `admin_menu` m ON m.`deleted` = 0 AND m.`menu_type` = 'BUTTON'
WHERE r.`id` IN (1003, 1006)
  AND m.`perm_code` = 'adm:pass:list';

INSERT IGNORE INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1002 * 100000 + m.`id`, 1002, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND m.`id` IN (2016, 2244, 2245, 2248);

INSERT IGNORE INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT r.`id` * 100000 + m.`id`, r.`id`, m.`id`, 1
FROM `admin_role` r
JOIN `admin_menu` m ON m.`deleted` = 0 AND m.`id` IN (2016, 2248)
WHERE r.`id` IN (1003, 1006);


-- =====================================================================
-- 种子数据核对（初始化后执行，期望值 —— 含 2026-10-20 并入的 2246~2248）：
--   SELECT menu_type, COUNT(*) FROM admin_menu WHERE deleted = 0 GROUP BY menu_type;
--     → DIR = 16、MENU = 38、BUTTON = 105
--       （志愿者批次贡献 1 DIR / 2 MENU / 8 BUTTON；
--         2026-10-20 再增 2 BUTTON（2246 / 2247）+ 1 MENU（2248））
--   SELECT COUNT(*) FROM dict_data WHERE dict_code='pass_type' AND deleted=0; → 8
--   SELECT COUNT(*) FROM volunteer_profile;     → 0（不种个人档案数据）
--   SELECT COUNT(*) FROM volunteer_attendance;  → 0
--   -- 运营 / 审核员 / 只读观察者的志愿者模块授权：
--   SELECT rm.role_id, COUNT(*) FROM admin_role_menu rm
--     JOIN admin_menu m ON m.id = rm.menu_id
--    WHERE m.perm_code IN ('adm:pass:apply:list','adm:pass:apply:detail',
--                          'adm:pass:audit','adm:pass:list')
--    GROUP BY rm.role_id;   → 1002 = 4、1003 = 1、1006 = 1（其余角色 0 行）
--   -- 拉黑不触达票务的反向核对（本期无数据，留作后续回归）：
--   -- BLACKLISTED 档案用户的 order / ticket 应照常存在
-- =====================================================================


-- =====================================================================
-- ▶ 原 V3__file_object（内容逐字保留）
-- =====================================================================
-- =====================================================================
-- V3__file_object.sql —— 文件对象台账（2026-10-12）
-- =====================================================================
-- 背景（本次整改的起因，均为实测事实而非推测）：
--   1. FileStorage#delete() 定义了但**全项目零调用** ⇒ 文件只增不减，
--      磁盘单调增长；用户传错的证件照、重复上传的同一张图都会永久留存；
--   2. C 端 FileController 已经算出 sha256 并随 UploadResultVo 返回，
--      但**没有任何去重消费方** ⇒「材料数量上限 5」可被同一份文件刷满
--      （换文件名重传即绕过）；
--   3. 引用点分散在 8~10 张表、形态还不统一（裸 objectKey / /api/public/file/**
--      /api/admin/common/download/** / demo:// 标记），
--      没有一处能回答「这个文件还有没有人用」—— 于是既不敢删，也删不掉。
--
-- 本表是「回答第三个问题」所需的最小数据结构：
--   * 每落一个文件登记一条（object_key 是唯一锚点）；
--   * 记 sha256 → 为将来的实体复用留出数据基础；
--   * 记 last_access_at → 敏感材料的「最近被人看过」是保留依据之一；
--   * 记 ref_count → **仅作观测提示，不是删除判据**
--     （权威判据是删除前对全部引用位置做实时扫描，见 FileReferenceChecker）。
--
-- 【只加不加删】：不改 V1 / V2 任何既有表的结构与数据，
--   唯一例外是 signup_material 加一个索引（纯加列，不动既有列语义）。
-- =====================================================================

-- ---------- 43. file_object（文件对象台账，两端共享）----------
-- ⚠️ 不建物理外键（见 ARCHITECTURE.md §5）：
--    created_by 可能指向 user.id（C 端上传）也可能指向 admin_user.id（管理端上传），
--    两个主体表物理隔离，单一外键无法表达，故一律逻辑外键。
CREATE TABLE `file_object` (
  `id`             BIGINT UNSIGNED NOT NULL COMMENT '主键，雪花 ID',
  `object_key`     VARCHAR(512)    NOT NULL COMMENT '存储相对键（唯一锚点）。C 端产物形如 avatar/202610/<uuid>.jpg（三段，bizType/yyyyMM/文件名）；管理端产物形如 202610/<uuid>.png（两段，无 bizType）。**物理文件的存在与否以此列判定**，不因任何业务列变化而改变',
  `sha256`         CHAR(64)        NOT NULL COMMENT '内容 SHA-256（小写 hex），边落盘边算，不为算指纹二次读文件。用途：识别「同一份内容被换名重传」',
  `biz_type`       VARCHAR(32)     NOT NULL COMMENT '业务目录类型：C 端为 signup / pass_apply / avatar / message / common（common 是 bizType 非法的兜底目录，**可能混有用户证件照**）；管理端为 admin-upload（两段键，无对应目录段）',
  `object_url`     VARCHAR(512)    NOT NULL COMMENT '落库可直接使用的地址。公开图（avatar/cover/banner 与管理端上传）为 /api/public/file/**；敏感图（signup/pass_apply/common）保持**裸 objectKey**——它们的访问路径是签名 URL，写进图片列等于开匿名读证件的洞（见 ImagePolicy / ImageUrlResolver）',
  `file_name`      VARCHAR(255)    DEFAULT NULL COMMENT '原始文件名（仅展示用，不参与路径拼装）',
  `file_size`      BIGINT          DEFAULT NULL COMMENT '文件大小（字节）',
  `content_type`   VARCHAR(128)    DEFAULT NULL COMMENT '客户端上报的 MIME（仅留档；**判定真实类型一律以魔数为准**，见 FileGuard）',
  `storage_type`   VARCHAR(16)     NOT NULL DEFAULT 'local' COMMENT '存储实现：local 本地磁盘 / oss 对象存储（预留）。换实现时本列用于区分两套键空间，避免误删',
  `ref_count`      INT             NOT NULL DEFAULT 0 COMMENT '**引用计数（仅观测提示，不是删除判据）**。引用点分散在 8+ 张表且形态不一，维护计数必然漂移；删除前一律以 FileReferenceChecker 的实时扫描为准，任一命中即不删',
  `last_access_at` DATETIME        DEFAULT NULL COMMENT '最近一次「签发访问地址」的时刻（签名 URL 签发即计访问），GC 清理任务据此保留近期仍被查阅的敏感材料',
  `created_at`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（= 落盘时间）。GC 的「创建超 N 天」以本列为准',
  `updated_at`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `created_by`     BIGINT UNSIGNED DEFAULT NULL COMMENT '上传人：C 端为 user.id，管理端为 admin_user.id（两者主体表隔离，故不建外键）',
  -- ⚠️ 本列**必须存在**：实体 FileObject 继承 BaseEntity，而 BaseEntity 声明了 updatedBy，
  --    MyBatis-Plus 生成的 SELECT 会带上本列（连 selectOne 都带）——
  --    缺列 ⇒ 每次上传台账登记都抛「Unknown column 'updated_by' in 'SELECT'」，
  --    上传本身虽不受影响，但台账一行都写不进，GC 形同虚设。
  `updated_by`     BIGINT UNSIGNED DEFAULT NULL COMMENT '更新人：与 created_by 同主体口径（C 端 user.id / 管理端 admin_user.id）。仅在幂等重登记刷新元信息时变化',
  `version`        BIGINT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号（与 BaseEntity 对齐；本表无并发写热点，列保留是为了与全库审计列口径一致）',
  `deleted`        TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除（**GC 删除物理文件成功后**才置 1；顺序不可反，见 FileObjectGcJob）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_fo_object_key` (`object_key`),
  -- sha256 + 创建时间：支持「找同内容的文件」，且天然按时间序，便于将来开启实体复用时只看近期记录
  KEY `idx_fo_sha256` (`sha256`, `created_at`),
  -- GC 主索引：覆盖「未删除 + 计数为 0 + 已过期」与「未删除 + 长期无访问」两条候选筛选
  KEY `idx_fo_gc` (`deleted`, `ref_count`, `created_at`, `last_access_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci ROW_FORMAT = DYNAMIC COMMENT = '文件对象台账（登记每次落盘的 objectKey / 指纹 / 归属，供孤儿文件回收判定）';
-- 逻辑外键: file_object.created_by -> user.id 或 admin_user.id（双主体，不建物理外键）


-- ---------- signup_material 加索引（GC 的精确匹配查询用）----------
-- 为什么需要：GC 的引用扫描里 signup_material.file_url 用**精确等值**匹配
-- （敏感材料落的就是裸 objectKey，无前后缀），而该表当前只有
-- idx_sm_record / idx_sm_user 两个索引，file_url 无索引 ⇒ 每次扫描都是全表。
-- signup_material 单个报名记录 1~5 份、全表量级在万级以内，
-- 加一个索引的成本远低于每日一次的全表扫。
-- 纯 ADD KEY，不动任何既有列。
ALTER TABLE `signup_material`
  ADD KEY `idx_sm_file_url` (`file_url`);


-- ---------- 44. 演示图 file_object 台账行（2026-10-16）----------
-- 原 V16 归一化把演示图 URL 改写为 /api/public/file/banner|cover/202610/demo-*.png，
-- 物理 PNG 由运维手动拷入 uploads/banner|cover/202610/（scripts/gen_demo_png.py 产出，
-- 交付目录 scripts/demo-assets/）。手动放置的文件没有上传链路为其登记台账，
-- 而 GC（gcRetentionDays=90）会把「ref_count=0 且无访问」的文件清掉 ——
-- 故此处按普通上传的同口径补 6 条台账行保活：
--   * sha256 / file_size 为脚本产物的实测值（脚本重跑产物逐字节一致，值稳定）；
--   * ref_count = 1 使其永不进入 GC 候选（ref_count 仅观测、判删走实时引用扫描，
--     填 1 表达「banner.image_url / event.cover_url 正在引用」这一事实）；
--   * id 段 9008…（避开既有 9006 banner / 9001 event / 9050 dict 种子段）。
INSERT IGNORE INTO `file_object`
  (`id`, `object_key`, `sha256`, `biz_type`, `object_url`,
   `file_name`, `file_size`, `content_type`, `storage_type`,
   `ref_count`, `created_at`, `updated_at`, `version`, `deleted`)
VALUES
  (9008000000000000001, 'banner/202610/demo-summer.png',        'adda01d6d51e5cb149e1d73ff0d827434569c6feaf4fad80e2b4cc8a1b2b95a7', 'banner', '/api/public/file/banner/202610/demo-summer.png',        'demo-summer.png',        35284, 'image/png', 'local', 1, NOW(), NOW(), 0, 0),
  (9008000000000000002, 'banner/202610/demo-winter.png',        '64de04ab8277ac7de0d365245cbf4a85b453bba354977817633b9033df34d97a', 'banner', '/api/public/file/banner/202610/demo-winter.png',        'demo-winter.png',        31019, 'image/png', 'local', 1, NOW(), NOW(), 0, 0),
  (9008000000000000003, 'banner/202610/demo-verify-notice.png', 'f87117f0f58ea23142fec64b58963db6318f4d9daa0639b7c6ab84e0bb7e4447', 'banner', '/api/public/file/banner/202610/demo-verify-notice.png', 'demo-verify-notice.png', 33494, 'image/png', 'local', 1, NOW(), NOW(), 0, 0),
  (9008000000000000004, 'banner/202610/demo-coser-signup.png',  'bf0e99440ea3c533573c09a36e4252dc49eb266d30f823d57fa5cf50f7f3c094', 'banner', '/api/public/file/banner/202610/demo-coser-signup.png',  'demo-coser-signup.png',  29255, 'image/png', 'local', 1, NOW(), NOW(), 0, 0),
  (9008000000000000005, 'cover/202610/demo-summer.png',         'bcca8a96d322062ca46389e7e9d53130b5b137878e1b1ab86e123955a27ff144', 'cover',  '/api/public/file/cover/202610/demo-summer.png',         'demo-summer.png',        37050, 'image/png', 'local', 1, NOW(), NOW(), 0, 0),
  (9008000000000000006, 'cover/202610/demo-winter.png',         '234aefb4e09f2ce1327325af71e7d27b8313b6716e2374f8f2b52c1f4b902c3f', 'cover',  '/api/public/file/cover/202610/demo-winter.png',         'demo-winter.png',        43112, 'image/png', 'local', 1, NOW(), NOW(), 0, 0);


-- =====================================================================
-- 种子数据核对（初始化后执行）：
--   SELECT COUNT(*) FROM file_object;  → 6（仅演示图台账行，历史文件不补登记）
--
-- ⚠️ 为什么**不补登记**历史文件：历史文件没有 sha256（未记录），
--   补登记只能靠「先读一遍文件算指纹」——那是一次全量 IO 批处理，
--   且补出来的 last_access_at 无从得知（统一填 created_at 会让所有历史文件
--   看起来「刚被访问过」而永不清理）。
--   处理方式：**历史文件一律不进 GC 候选**（候选只从「本迁移之后登记的行」产生），
--   即台账只管增量。历史孤儿文件由运维按需手工清理，不进自动流程——
--   自动删没有指纹、没有访问记录的文件，风险与收益不成正比。
-- =====================================================================


-- =====================================================================
-- ▶ 原 V4__dict_seed（内容逐字保留）
-- =====================================================================
-- =====================================================================
-- V4：字典全量种子（64 组 / 231 项）
-- =====================================================================
-- 目的
--   把 DATA-MODEL.md §6「枚举字典」表里的**全部**枚举组落进 dict_type / dict_data，
--   使字典从「一个没人读的表」变成前端文案 / 排序 / 样式的运行时来源。
--
-- 背景（本次实装的起因）
--   生产迁移此前只种了 pass_type 一组（V1 baseline），其余 63 组只存在于
--   docs/DATA-MODEL.md 的权威表里；docs/tests/seed.sql 另种了 5 组，
--   且注释自承「便于管理端字典管理页有数据」—— 那是为了页面不空而种，不是为了被消费。
--   结果是管理端 src/utils/status-map.ts（502 行 / 18 组硬编码）与小程序
--   constants/enums.js（34 组硬编码）成了真正的事实来源，字典表形同虚设。
--
-- 命名规范（本次确立）
--   dict_code 一律取 `{表名}_{列名}`，下划线连接，全小写。
--   理由：DictService#DICT_CODE_PATTERN 只允许 ^[a-z][a-z0-9_]*$，
--   而 DATA-MODEL §6 原用 `表.字段` 点号写法，两者对不上，本迁移统一到下划线。
--   粒度严格等于「一张表的一个列」—— **不可合并两个语义不同的域**，
--   因为 status-map.ts 文件头记录了三处真实的「同值不同语义色」冲突：
--       CLOSED    订单域=已关闭(gray) / 报名域=已结束(red)
--       APPROVED  报名域=已通过(green) / 退款域=已通过(success)
--       REFUNDED  订单域=已退款(red) / 退款域=已退款(green)
--   拍平成一张大表会导致串色，按表.列分组是唯一能表达域差异的形状。
--
-- ⚠️ css_class 取值域：**Arco a-tag 的 13 个合法色相名**，不是语义名
--   Arco 把 color 当**类名片段**拼接：class="arco-tag arco-tag-{color}"，
--   而 TAG_COLORS 只有 13 个色相名，不含 success/warning/danger 等语义名。
--   传语义名会静默渲染成无背景空白块（TS 不报错、构建不报错、页面不报错）。
--   语义→色相的换算沿用 admin-web/src/utils/status-map.ts 的 SEMANTIC_TO_TAG：
--       success→green  warning→orange  danger→red  neutral→gray
--       info→arcoblue  primary→arcoblue
--   DictService#CSS_CLASS_PATTERN 已在后端按同一份白名单强制校验。
--
-- 幂等：INSERT IGNORE + uk_dict_type_code / uk_dict_data_code_value 双重保证。
-- id 段：9050…（dict_type）/ 9051…（dict_data）。
--       避开 V1 的 9004/9005（pass_type）与 demo-seed 的 9040/9041。
--
-- 文案口径：label 一律以**业务表列注释**为准（V1 baseline 的 COMMENT），
--   DATA-MODEL §6 与之对齐。本次一并订正了三处前端漂移（见文末「本次裁决」）。
-- =====================================================================


-- =====================================================================
-- 一、pass_type 存量修正（V1 已种，V2 扩到八值）
--   is_system 由 0 改 1：内置字典不允许被运营删掉/停用（ADM-A07）。
--   remark 同步为八值口径（V2 加 VOLUNTEER 后 V1 的「七值」描述已过期）。
--   dict_name「通行证类型」本就正确，无需改动。
-- =====================================================================
UPDATE `dict_type`
SET `is_system` = 1,
    `remark`    = 'pass.type / pass_apply.pass_type 的八值枚举字典（V2 由七值扩展，VOLUNTEER 自 STAFF 拆分）'
WHERE `dict_code` = 'pass_type' AND `deleted` = 0;

UPDATE `dict_data`
SET `is_system` = 1
WHERE `dict_code` = 'pass_type' AND `deleted` = 0;


-- =====================================================================
-- 二、dict_type：64 组
--   第 24 行 pass_type 因 uk_dict_type_code 冲突被 IGNORE 跳过，
--   沿用 V1 建的那一行（id = 9004000000000000001）——这是刻意的，
--   避免 dict_data.dict_type_id 的冗余外键指向一个不存在的 id。
-- =====================================================================
INSERT IGNORE INTO `dict_type`
(`id`, `dict_code`, `dict_name`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
-- ① 用户 / 实名
(9050000000000000001, 'user_status',                          '用户状态',                1, 'ENABLED', '适用 user.status（用户账户状态）',                                   NULL, NULL, 0, 0),
(9050000000000000002, 'realname_id_type',                     '实名证件类型',            1, 'ENABLED', '适用 realname.id_type',                                              NULL, NULL, 0, 0),
(9050000000000000003, 'realname_verify_status',               '实名核验状态',            1, 'ENABLED', '适用 realname.verify_status',                                        NULL, NULL, 0, 0),
-- ② 活动 / 场次
(9050000000000000004, 'event_status',                         '活动状态',                1, 'ENABLED', '适用 event.status',                                                  NULL, NULL, 0, 0),
(9050000000000000005, 'event_event_type',                    '活动类型',                1, 'ENABLED', '适用 event.event_type',                                             NULL, NULL, 0, 0),
(9050000000000000006, 'event_session_status',                 '场次状态',                1, 'ENABLED', '适用 event_session.status',                                          NULL, NULL, 0, 0),
(9050000000000000007, 'event_session_checkin_rule',           '场次核销匹配规则',        1, 'ENABLED', '适用 event_session.checkin_rule',                                    NULL, NULL, 0, 0),
-- ③ 票种
(9050000000000000008, 'ticket_type_status',                   '票种状态',                1, 'ENABLED', '适用 ticket_type.status',                                            NULL, NULL, 0, 0),
(9050000000000000009, 'ticket_type_ticket_category',         '票种类别',                1, 'ENABLED', '适用 ticket_type.ticket_category',                                    NULL, NULL, 0, 0),
(9050000000000000010, 'ticket_type_session_bind_type',       '票种场次绑定方式',        1, 'ENABLED', '适用 ticket_type.session_bind_type',                                 NULL, NULL, 0, 0),
(9050000000000000011, 'ticket_type_limit_scope',             '票种限购维度',            1, 'ENABLED', '适用 ticket_type.limit_scope',                                       NULL, NULL, 0, 0),
-- ④ 票券
(9050000000000000012, 'ticket_status',                        '票券状态',                1, 'ENABLED', '适用 ticket.status',                                                 NULL, NULL, 0, 0),
(9050000000000000013, 'ticket_source',                        '票券来源',                1, 'ENABLED', '适用 ticket.source',                                                 NULL, NULL, 0, 0),
(9050000000000000014, 'ticket_void_reason',                  '票券作废原因',            1, 'ENABLED', '适用 ticket.void_reason',                                             NULL, NULL, 0, 0),
-- ⑤ 购物车 / 订单 / 支付 / 退款
(9050000000000000015, 'cart_item_status',                     '购物车项状态',            1, 'ENABLED', '适用 cart_item.status',                                              NULL, NULL, 0, 0),
(9050000000000000016, 'order_status',                         '订单状态',                1, 'ENABLED', '适用 order.status',                                                  NULL, NULL, 0, 0),
(9050000000000000017, 'order_pay_type',                       '订单支付方式',            1, 'ENABLED', '适用 order.pay_type / payment_record.pay_type',                      NULL, NULL, 0, 0),
(9050000000000000018, 'order_source',                         '订单下单来源',            1, 'ENABLED', '适用 order.source',                                                  NULL, NULL, 0, 0),
(9050000000000000019, 'payment_record_status',                '支付流水状态',            1, 'ENABLED', '适用 payment_record.status',                                         NULL, NULL, 0, 0),
(9050000000000000020, 'refund_apply_status',                  '退款单状态',              1, 'ENABLED', '适用 refund_apply.status',                                           NULL, NULL, 0, 0),
(9050000000000000021, 'refund_apply_reason_type',             '退款原因类型',            1, 'ENABLED', '适用 refund_apply.reason_type（运营常调，C 端下拉）',               NULL, NULL, 0, 0),
-- ⑥ 核销
(9050000000000000022, 'verify_record_verify_method',          '核销方式',                1, 'ENABLED', '适用 verify_record.verify_method',                                   NULL, NULL, 0, 0),
(9050000000000000023, 'verify_record_client',                 '核销端',                  1, 'ENABLED', '适用 verify_record.verify_channel',                                 NULL, NULL, 0, 0),
-- ⑦ 通行证
(9050000000000000024, 'pass_type',                            '通行证类型',              1, 'ENABLED', '适用 pass.type / pass_apply.pass_type（八值，V1 已种）',            NULL, NULL, 0, 0),
(9050000000000000025, 'pass_status',                          '通行证状态',              1, 'ENABLED', '适用 pass.status（独立三值，不复用 ticket.status）',                 NULL, NULL, 0, 0),
(9050000000000000026, 'pass_apply_audit_status',              '通行证申请审核状态',      1, 'ENABLED', '适用 pass_apply.audit_status',                                      NULL, NULL, 0, 0),
(9050000000000000027, 'transfer_record_status',               '转让单状态',              1, 'ENABLED', '适用 transfer_record.status',                                        NULL, NULL, 0, 0),
-- ⑧ 报名
(9050000000000000028, 'signup_item_status',                   '报名项目状态',            1, 'ENABLED', '适用 signup_item.status',                                           NULL, NULL, 0, 0),
(9050000000000000029, 'signup_record_status',                 '报名记录状态',            1, 'ENABLED', '适用 signup_record.status',                                          NULL, NULL, 0, 0),
(9050000000000000030, 'signup_record_notify_status',          '报名通知推送状态',        1, 'ENABLED', '适用 signup_record.notify_status',                                   NULL, NULL, 0, 0),
(9050000000000000031, 'signup_record_checkin_type',           '报名签到方式',            1, 'ENABLED', '适用 signup_record.checkin_type',                                    NULL, NULL, 0, 0),
(9050000000000000032, 'signup_material_material_type',        '报名材料类型',            1, 'ENABLED', '适用 signup_material.material_type',                                 NULL, NULL, 0, 0),
(9050000000000000033, 'signup_material_file_type',            '报名材料文件类型',        1, 'ENABLED', '适用 signup_material.file_type',                                     NULL, NULL, 0, 0),
(9050000000000000034, 'signup_checkin_checkin_type',          '签到流水类型',            1, 'ENABLED', '适用 signup_checkin.checkin_type',                                    NULL, NULL, 0, 0),
(9050000000000000035, 'signup_checkin_status',                '签到流水状态',            1, 'ENABLED', '适用 signup_checkin.status',                                         NULL, NULL, 0, 0),
-- ⑨ 留言 / 举报 / 敏感词
(9050000000000000036, 'message_status',                       '留言状态',                1, 'ENABLED', '适用 message.status',                                                NULL, NULL, 0, 0),
(9050000000000000037, 'message_intercept_type',               '敏感词拦截策略',          1, 'ENABLED', '适用 message.intercept_type',                                        NULL, NULL, 0, 0),
(9050000000000000038, 'message_report_reason_type',           '留言举报原因',            1, 'ENABLED', '适用 message_report.reason_type',                                    NULL, NULL, 0, 0),
(9050000000000000039, 'message_report_status',                '举报处理状态',            1, 'ENABLED', '适用 message_report.status',                                         NULL, NULL, 0, 0),
(9050000000000000040, 'sensitive_word_level',                 '敏感词处置等级',          1, 'ENABLED', '适用 sensitive_word.level / message.intercept_action',              NULL, NULL, 0, 0),
-- ⑩ 公告 / Banner / 内容配置
(9050000000000000041, 'notice_notice_type',                   '公告类型',                1, 'ENABLED', '适用 notice.notice_type',                                            NULL, NULL, 0, 0),
(9050000000000000042, 'notice_status',                        '公告状态',                1, 'ENABLED', '适用 notice.status',                                                 NULL, NULL, 0, 0),
(9050000000000000043, 'banner_position',                      'Banner 位置',             1, 'ENABLED', '适用 banner.position（2026-10-20 起仅 HOME_TOP；EVENT_DETAIL 已由 event_image 详情图集接管、SIGNUP_TOP 历史无消费方，均已移除）', NULL, NULL, 0, 0),
(9050000000000000044, 'banner_jump_type',                     'Banner 跳转类型',         1, 'ENABLED', '适用 banner.jump_type',                                              NULL, NULL, 0, 0),
(9050000000000000045, 'banner_status',                        'Banner 状态',             1, 'ENABLED', '适用 banner.status',                                                NULL, NULL, 0, 0),
(9050000000000000046, 'cms_config_group',                     '内容配置分组',            1, 'ENABLED', '适用 cms_config.config_group',                                       NULL, NULL, 0, 0),
(9050000000000000047, 'cms_config_content_type',              '内容配置类型',            1, 'ENABLED', '适用 cms_config.content_type',                                       NULL, NULL, 0, 0),
(9050000000000000048, 'cms_config_status',                    '内容配置状态',            1, 'ENABLED', '适用 cms_config.status',                                             NULL, NULL, 0, 0),
-- ⑪ 营销
(9050000000000000049, 'coupon_coupon_type',                   '优惠券类型',              1, 'ENABLED', '适用 coupon.coupon_type',                                            NULL, NULL, 0, 0),
(9050000000000000050, 'coupon_scope_type',                    '优惠券适用范围',          1, 'ENABLED', '适用 coupon.scope_type',                                             NULL, NULL, 0, 0),
(9050000000000000051, 'coupon_grant_grant_type',              '优惠券发放类型',          1, 'ENABLED', '适用 coupon_grant.grant_type',                                        NULL, NULL, 0, 0),
(9050000000000000052, 'coupon_grant_status',                  '优惠券发放记录状态',      1, 'ENABLED', '适用 coupon_grant.status',                                           NULL, NULL, 0, 0),
(9050000000000000053, 'redeem_code_status',                   '兑换码状态',              1, 'ENABLED', '适用 redeem_code.status',                                            NULL, NULL, 0, 0),
-- ⑫ 库存 / 导出
(9050000000000000054, 'stock_adjust_log_adjust_type',         '库存调整类型',            1, 'ENABLED', '适用 stock_adjust_log.adjust_type',                                  NULL, NULL, 0, 0),
(9050000000000000055, 'stock_adjust_log_source',              '库存调整来源',            1, 'ENABLED', '适用 stock_adjust_log.source',                                       NULL, NULL, 0, 0),
(9050000000000000056, 'export_task_export_type',              '导出任务类型',            1, 'ENABLED', '适用 export_task.export_type',                                       NULL, NULL, 0, 0),
(9050000000000000057, 'export_task_status',                   '导出任务状态',            1, 'ENABLED', '适用 export_task.status',                                            NULL, NULL, 0, 0),
-- ⑬ 管理端
(9050000000000000058, 'admin_user_status',                    '管理员状态',              1, 'ENABLED', '适用 admin_user.status',                                             NULL, NULL, 0, 0),
(9050000000000000059, 'admin_role_data_scope',                '角色数据范围',            1, 'ENABLED', '适用 admin_role.data_scope',                                         NULL, NULL, 0, 0),
(9050000000000000060, 'admin_menu_menu_type',                 '菜单类型',                1, 'ENABLED', '适用 admin_menu.menu_type',                                          NULL, NULL, 0, 0),
(9050000000000000061, 'admin_operation_log_result',           '操作日志结果',            1, 'ENABLED', '适用 admin_operation_log.result',                                    NULL, NULL, 0, 0),
(9050000000000000062, 'admin_login_log_login_type',           '登录日志类型',            1, 'ENABLED', '适用 admin_login_log.login_type',                                     NULL, NULL, 0, 0),
(9050000000000000063, 'admin_login_log_result',               '登录日志结果',            1, 'ENABLED', '适用 admin_login_log.result',                                        NULL, NULL, 0, 0),
-- ⑭ 通用
(9050000000000000064, 'common_enable_status',                 '通用启用状态',            1, 'ENABLED', '适用 dict_type.status / dict_data.status / admin_role.status / admin_menu.status', NULL, NULL, 0, 0);


-- =====================================================================
-- 三、dict_data：230 项
--   列序：id, dict_code, dict_type_id, label, value, sort, css_class, is_system, status, remark, created_by, updated_by, version, deleted
--
--   css_class 取值为 Arco 13 色相名（red/orangered/orange/gold/lime/green/
--   cyan/blue/arcoblue/purple/pinkpurple/magenta/gray），
--   语义→色相换算见文件头，颜色语义定义见 admin-web/src/utils/status-map.ts。
--   非状态类字段（原因类型 / 位置 / 绑定方式等）没有「状态色」语义，一律 NULL。
-- =====================================================================

-- ① user.status（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000001, 'user_status',                9050000000000000001, '正常',       'NORMAL',    1, 'green',    1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000002, 'user_status',                9050000000000000001, '已封禁',     'BANNED',    2, 'red',      1, 'ENABLED', '禁止购票 / 报名 / 留言（ADM-J04）', NULL, NULL, 0, 0),
(9051000000000000003, 'user_status',                9050000000000000001, '已注销',     'CANCELLED', 3, 'gray',     1, 'ENABLED', '用户注销账号（合规预留）', NULL, NULL, 0, 0);

-- ② realname.id_type（6）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000004, 'realname_id_type',           9050000000000000002, '中华人民共和国居民身份证',   'ID_CARD',        1, NULL, 1, 'ENABLED', '默认值（PRD ME-008 默认项）', NULL, NULL, 0, 0),
(9051000000000000005, 'realname_id_type',           9050000000000000002, '护照',                      'PASSPORT',       2, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000006, 'realname_id_type',           9050000000000000002, '港澳居民来往内地通行证',     'HK_MACAO_PASS',  3, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000007, 'realname_id_type',           9050000000000000002, '台湾居民来往大陆通行证',     'TAIWAN_PASS',    4, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000008, 'realname_id_type',           9050000000000000002, '外国人永久居留证',           'FOREIGNER_PERM', 5, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000009, 'realname_id_type',           9050000000000000002, '其他',                      'OTHER',          6, NULL, 1, 'ENABLED', '兜底', NULL, NULL, 0, 0);

-- ③ realname.verify_status（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000010, 'realname_verify_status',     9050000000000000003, '未校验',     'UNVERIFIED', 1, 'gray',  1, 'ENABLED', '仅录入未做真实性校验', NULL, NULL, 0, 0),
(9051000000000000011, 'realname_verify_status',     9050000000000000003, '校验通过',   'VERIFIED',   2, 'green', 1, 'ENABLED', '可通过购票 / 核销前置校验', NULL, NULL, 0, 0),
(9051000000000000012, 'realname_verify_status',     9050000000000000003, '校验失败',   'FAILED',     3, 'red',   1, 'ENABLED', '姓名与证件号不匹配', NULL, NULL, 0, 0);

-- ④ event.status（5）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000013, 'event_status',               9050000000000000004, '草稿',       'DRAFT',          1, 'gray',     1, 'ENABLED', '新建未提交', NULL, NULL, 0, 0),
(9051000000000000014, 'event_status',               9050000000000000004, '待审核',     'PENDING_REVIEW', 2, 'orange',   1, 'ENABLED', '提交内部审核（ADM-C07）', NULL, NULL, 0, 0),
(9051000000000000015, 'event_status',               9050000000000000004, '已上架',     'ON_SALE',        3, 'green',    1, 'ENABLED', 'C 端可见（ADM-C02）', NULL, NULL, 0, 0),
(9051000000000000016, 'event_status',               9050000000000000004, '已下架',     'OFF_SHELF',      4, 'red',      1, 'ENABLED', 'C 端不可见，已有票券仍可核销', NULL, NULL, 0, 0),
(9051000000000000017, 'event_status',               9050000000000000004, '已结束',     'FINISHED',       5, 'gray',     1, 'ENABLED', '活动时间到期自动置位', NULL, NULL, 0, 0);

-- ⑤ event.event_type（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000018, 'event_event_type',           9050000000000000005, '售票活动',     'TICKET', 1, NULL, 1, 'ENABLED', '详情页展示购票态', NULL, NULL, 0, 0),
(9051000000000000019, 'event_event_type',           9050000000000000005, '报名活动',     'SIGNUP', 2, NULL, 1, 'ENABLED', '详情页展示报名态', NULL, NULL, 0, 0),
(9051000000000000020, 'event_event_type',           9050000000000000005, '售票 + 报名', 'MIXED',  3, NULL, 1, 'ENABLED', '两种态并存', NULL, NULL, 0, 0);

-- ⑥ event_session.status（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000021, 'event_session_status',       9050000000000000006, '启用',       'ENABLED',  1, 'green', 1, 'ENABLED', '可绑票种、可核销', NULL, NULL, 0, 0),
(9051000000000000022, 'event_session_status',       9050000000000000006, '停用',       'DISABLED', 2, 'gray',  1, 'ENABLED', '不再售票，已有票券按规则处理', NULL, NULL, 0, 0);

-- ⑦ event_session.checkin_rule（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000023, 'event_session_checkin_rule', 9050000000000000007, '按日期匹配',   'DATE_MATCH',  1, NULL, 1, 'ENABLED', '核销时校验票券场次日期 = 当前日期', NULL, NULL, 0, 0),
(9051000000000000024, 'event_session_checkin_rule', 9050000000000000007, '按时间窗匹配', 'TIME_WINDOW', 2, NULL, 1, 'ENABLED', '在 checkin_start_time ~ checkin_end_time 内可核销', NULL, NULL, 0, 0),
(9051000000000000025, 'event_session_checkin_rule', 9050000000000000007, '不限时段',     'ANY_TIME',   3, NULL, 1, 'ENABLED', '活动期内任意时间可核销', NULL, NULL, 0, 0);

-- ⑧ ticket_type.status（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000026, 'ticket_type_status',         9050000000000000008, '草稿',     'DRAFT',     1, 'gray',   1, 'ENABLED', '未开售', NULL, NULL, 0, 0),
(9051000000000000027, 'ticket_type_status',         9050000000000000008, '已开售',   'ON_SALE',   2, 'green',  1, 'ENABLED', '在开售时间内且可售', NULL, NULL, 0, 0),
(9051000000000000028, 'ticket_type_status',         9050000000000000008, '已停售',   'OFF_SHELF', 3, 'red',    1, 'ENABLED', '停售时间到达或人工停售', NULL, NULL, 0, 0),
(9051000000000000029, 'ticket_type_status',         9050000000000000008, '已售罄',   'SOLD_OUT',  4, 'orange', 1, 'ENABLED', 'available_stock = 0 由系统置位', NULL, NULL, 0, 0);

-- ⑨ ticket_type.ticket_category（2）—— VIP 是「强调」不是「错误」，故 orangered
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000030, 'ticket_type_ticket_category', 9050000000000000009, '普通票',   'NORMAL', 1, 'arcoblue',   1, 'ENABLED', 'entry_limit = 1，仅入场一次', NULL, NULL, 0, 0),
(9051000000000000031, 'ticket_type_ticket_category', 9050000000000000009, '贵宾票',   'VIP',     2, 'orangered',  1, 'ENABLED', 'entry_limit = N，多次入场特权（D5）', NULL, NULL, 0, 0);

-- ⑩ ticket_type.session_bind_type（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000032, 'ticket_type_session_bind_type', 9050000000000000010, '全场通用', 'EVENT_WIDE',     1, NULL, 1, 'ENABLED', 'session_id 为空，跨场次通用票', NULL, NULL, 0, 0),
(9051000000000000033, 'ticket_type_session_bind_type', 9050000000000000010, '单场次',   'SINGLE_SESSION', 2, NULL, 1, 'ENABLED', '绑定具体场次，按天购票', NULL, NULL, 0, 0);

-- ⑪ ticket_type.limit_scope（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000034, 'ticket_type_limit_scope',    9050000000000000011, '按活动累计', 'PER_EVENT',       1, NULL, 1, 'ENABLED', '限购在活动维度累计', NULL, NULL, 0, 0),
(9051000000000000035, 'ticket_type_limit_scope',    9050000000000000011, '按场次累计', 'PER_SESSION',     2, NULL, 1, 'ENABLED', '限购在场次维度累计', NULL, NULL, 0, 0),
(9051000000000000036, 'ticket_type_limit_scope',    9050000000000000011, '按票种累计', 'PER_TICKET_TYPE', 3, NULL, 1, 'ENABLED', '默认，限购在票种维度累计', NULL, NULL, 0, 0);

-- ⑫ ticket.status（6）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000037, 'ticket_status',              9050000000000000012, '待使用',   'UNUSED',       1, 'green',    1, 'ENABLED', '仍可入场（used_count < entry_limit）', NULL, NULL, 0, 0),
(9051000000000000038, 'ticket_status',              9050000000000000012, '已使用',   'USED',         2, 'arcoblue', 1, 'ENABLED', '入场次数已用尽', NULL, NULL, 0, 0),
(9051000000000000039, 'ticket_status',              9050000000000000012, '已失效',   'EXPIRED',      3, 'gray',     1, 'ENABLED', '过期未使用', NULL, NULL, 0, 0),
(9051000000000000040, 'ticket_status',              9050000000000000012, '转让中',   'TRANSFERRING', 4, 'orange',   1, 'ENABLED', '存在进行中的转让', NULL, NULL, 0, 0),
(9051000000000000041, 'ticket_status',              9050000000000000012, '已转让',   'TRANSFERRED',  5, 'gray',     1, 'ENABLED', '已完成转让，归属接收人', NULL, NULL, 0, 0),
(9051000000000000042, 'ticket_status',              9050000000000000012, '已作废',   'VOIDED',       6, 'red',      1, 'ENABLED', '被强制终止，不可入场不可转让；原因见 ticket.void_reason', NULL, NULL, 0, 0);

-- ⑬ ticket.source（5）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000043, 'ticket_source',              9050000000000000013, '购票获得', 'PURCHASE',   1, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000044, 'ticket_source',              9050000000000000013, '赠送',     'GIFT',       2, NULL, 1, 'ENABLED', '官方赠送', NULL, NULL, 0, 0),
(9051000000000000045, 'ticket_source',              9050000000000000013, '受让获得', 'TRANSFER',   3, NULL, 1, 'ENABLED', '受让他人票券', NULL, NULL, 0, 0),
(9051000000000000046, 'ticket_source',              9050000000000000013, '兑换获得', 'REDEEM',     4, NULL, 1, 'ENABLED', '兑换码兑换（营销资产，本期 P1）', NULL, NULL, 0, 0),
(9051000000000000047, 'ticket_source',              9050000000000000013, '客服补发', 'COMPENSATE', 5, NULL, 1, 'ENABLED', 'ADM-F03 补发', NULL, NULL, 0, 0);

-- ⑭ ticket.void_reason（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000048, 'ticket_void_reason',         9050000000000000014, '退款作废',   'REFUND',     1, NULL, 1, 'ENABLED', '退款成功后票券作废（status = VOIDED）', NULL, NULL, 0, 0),
(9051000000000000049, 'ticket_void_reason',         9050000000000000014, '管理端作废', 'ADMIN_VOID', 2, NULL, 1, 'ENABLED', 'ADM-F04 人工作废（status = VOIDED）', NULL, NULL, 0, 0);

-- ⑮ cart_item.status（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000050, 'cart_item_status',           9050000000000000015, '有效',   'VALID',   1, 'green', 1, 'ENABLED', '可结算', NULL, NULL, 0, 0),
(9051000000000000051, 'cart_item_status',           9050000000000000015, '已失效', 'INVALID', 2, 'gray',  1, 'ENABLED', '票种停售 / 售罄 / 场次停用，C 端置灰', NULL, NULL, 0, 0);

-- ⑯ order.status（6）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000052, 'order_status',               9050000000000000016, '待支付',       'PENDING_PAY',     1, 'orange',   1, 'ENABLED', '已锁库存，等待支付', NULL, NULL, 0, 0),
(9051000000000000053, 'order_status',               9050000000000000016, '已支付',       'PAID',            2, 'green',    1, 'ENABLED', '支付成功已出票', NULL, NULL, 0, 0),
(9051000000000000054, 'order_status',               9050000000000000016, '已关闭',       'CLOSED',          3, 'gray',     1, 'ENABLED', '超时未付 / 运营关单，库存已释放', NULL, NULL, 0, 0),
(9051000000000000055, 'order_status',               9050000000000000016, '退款处理中',   'REFUND_APPLYING', 4, 'arcoblue', 1, 'ENABLED', '存在处理中的退款申请', NULL, NULL, 0, 0),
(9051000000000000056, 'order_status',               9050000000000000016, '已退款',       'REFUNDED',        5, 'red',      1, 'ENABLED', '退款完成。订单视角下「钱已退出」，故用 danger 而非 success', NULL, NULL, 0, 0),
(9051000000000000057, 'order_status',               9050000000000000016, '已完成',       'COMPLETED',       6, 'arcoblue', 1, 'ENABLED', '票券全部核销或活动结束', NULL, NULL, 0, 0);

-- ⑰ order.pay_type / payment_record.pay_type（1）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000058, 'order_pay_type',             9050000000000000017, '微信支付', 'WXPAY', 1, NULL, 1, 'ENABLED', '本期唯一支付方式；同时适用 payment_record.pay_type', NULL, NULL, 0, 0);

-- ⑱ order.source（1）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000059, 'order_source',               9050000000000000018, '微信小程序', 'MINIAPP', 1, NULL, 1, 'ENABLED', '本期唯一来源', NULL, NULL, 0, 0);

-- ⑲ payment_record.status（6）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000060, 'payment_record_status',      9050000000000000019, '待支付',       'PENDING',        1, 'orange',   1, 'ENABLED', '已下单未支付', NULL, NULL, 0, 0),
(9051000000000000061, 'payment_record_status',      9050000000000000019, '支付成功',     'SUCCESS',        2, 'green',    1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000062, 'payment_record_status',      9050000000000000019, '支付失败',     'FAIL',           3, 'red',      1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000063, 'payment_record_status',      9050000000000000019, '已关闭',       'CLOSED',         4, 'gray',     1, 'ENABLED', '关单', NULL, NULL, 0, 0),
(9051000000000000064, 'payment_record_status',      9050000000000000019, '部分退款',     'PARTIAL_REFUND', 5, 'arcoblue', 1, 'ENABLED', '部分退款场景（预留）', NULL, NULL, 0, 0),
(9051000000000000065, 'payment_record_status',      9050000000000000019, '已全额退款',   'REFUNDED',       6, 'red',      1, 'ENABLED', NULL, NULL, NULL, 0, 0);

-- ⑳ refund_apply.status（7）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000066, 'refund_apply_status',        9050000000000000020, '待初审',     'APPLIED',        1, 'orange',   1, 'ENABLED', 'C 端提交后初始状态', NULL, NULL, 0, 0),
(9051000000000000067, 'refund_apply_status',        9050000000000000020, '待复核',     'FIRST_APPROVED', 2, 'arcoblue', 1, 'ENABLED', '初审通过，等待财务复核', NULL, NULL, 0, 0),
(9051000000000000068, 'refund_apply_status',        9050000000000000020, '复核通过',   'APPROVED',       3, 'green',    1, 'ENABLED', '等待执行退款', NULL, NULL, 0, 0),
(9051000000000000069, 'refund_apply_status',        9050000000000000020, '退款中',     'REFUNDING',      4, 'arcoblue', 1, 'ENABLED', '已调用微信退款 API，等待结果', NULL, NULL, 0, 0),
(9051000000000000070, 'refund_apply_status',        9050000000000000020, '已退款',     'REFUNDED',       5, 'green',    1, 'ENABLED', '退款成功（成功终态）', NULL, NULL, 0, 0),
(9051000000000000071, 'refund_apply_status',        9050000000000000020, '退款失败',   'FAILED',         6, 'red',      1, 'ENABLED', '微信退款重试耗尽，待人工介入', NULL, NULL, 0, 0),
(9051000000000000072, 'refund_apply_status',        9050000000000000020, '已驳回',     'REJECTED',       7, 'gray',     1, 'ENABLED', '初审或复核驳回', NULL, NULL, 0, 0);

-- ㉑ refund_apply.reason_type（5）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000073, 'refund_apply_reason_type',   9050000000000000021, '行程有变',       'CHANGE_PLAN', 1, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000074, 'refund_apply_reason_type',   9050000000000000021, '买错票种 / 场次', 'BUY_MISTAKE', 2, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000075, 'refund_apply_reason_type',   9050000000000000021, '活动变更 / 取消', 'EVENT_CHANGE', 3, NULL, 1, 'ENABLED', '主办方原因', NULL, NULL, 0, 0),
(9051000000000000076, 'refund_apply_reason_type',   9050000000000000021, '重复购买',       'DUPLICATE',    4, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000077, 'refund_apply_reason_type',   9050000000000000021, '其他',           'OTHER',        5, NULL, 1, 'ENABLED', '需填写说明', NULL, NULL, 0, 0);

-- ㉒ verify_record.verify_method（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000078, 'verify_record_verify_method', 9050000000000000022, '摄像头扫码', 'CAMERA',  1, NULL, 1, 'ENABLED', 'PC / 移动端摄像头', NULL, NULL, 0, 0),
(9051000000000000079, 'verify_record_verify_method', 9050000000000000022, '扫码枪',     'SCANNER', 2, NULL, 1, 'ENABLED', 'PC 扫码枪输入', NULL, NULL, 0, 0),
(9051000000000000080, 'verify_record_verify_method', 9050000000000000022, '手工输码',   'MANUAL',  3, NULL, 1, 'ENABLED', '扫码失败兜底（ADM-G03）', NULL, NULL, 0, 0);

-- ㉓ verify_record.verify_channel（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000081, 'verify_record_client',        9050000000000000023, 'PC 端',     'PC',     1, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000082, 'verify_record_client',        9050000000000000023, '移动端',   'MOBILE', 2, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0);

-- ㉔ pass.type（8）—— 类型已在 V1/V2 种过，这里只做口径对齐，不重复插入取值
--     （dict_type / dict_data 的 INSERT IGNORE 在下方统一执行）

-- ㉕ pass.status（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000083, 'pass_status',                 9050000000000000025, '待使用',   'UNUSED',  1, 'green', 1, 'ENABLED', '有效期内可反复核验；核验后仍为 UNUSED', NULL, NULL, 0, 0),
(9051000000000000084, 'pass_status',                 9050000000000000025, '已失效',   'EXPIRED', 2, 'gray',  1, 'ENABLED', '超出有效期', NULL, NULL, 0, 0),
(9051000000000000085, 'pass_status',                 9050000000000000025, '已作废',   'VOIDED',  3, 'red',   1, 'ENABLED', '管理端吊销，不可核验', NULL, NULL, 0, 0);

-- ㉖ pass_apply.audit_status（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000086, 'pass_apply_audit_status',     9050000000000000026, '审核中',   'PENDING',  1, 'orange',   1, 'ENABLED', '初始状态', NULL, NULL, 0, 0),
(9051000000000000087, 'pass_apply_audit_status',     9050000000000000026, '已通过',   'APPROVED',  2, 'green',    1, 'ENABLED', '通过后生成 pass', NULL, NULL, 0, 0),
(9051000000000000088, 'pass_apply_audit_status',     9050000000000000026, '已退回',   'RETURNED',  3, 'arcoblue', 1, 'ENABLED', '可修改后重新提交', NULL, NULL, 0, 0),
(9051000000000000089, 'pass_apply_audit_status',     9050000000000000026, '未通过',   'REJECTED',  4, 'red',      1, 'ENABLED', '终态', NULL, NULL, 0, 0);

-- ㉗ transfer_record.status（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000090, 'transfer_record_status',      9050000000000000027, '待领取',   'PENDING',   1, 'orange',   1, 'ENABLED', '已发起，等待领取', NULL, NULL, 0, 0),
(9051000000000000091, 'transfer_record_status',      9050000000000000027, '已领取',   'CLAIMED',   2, 'green',    1, 'ENABLED', '完成转让，凭证归属接收人', NULL, NULL, 0, 0),
(9051000000000000092, 'transfer_record_status',      9050000000000000027, '已取消',   'CANCELLED', 3, 'gray',     1, 'ENABLED', '发起人主动取消', NULL, NULL, 0, 0),
(9051000000000000093, 'transfer_record_status',      9050000000000000027, '已过期',   'EXPIRED',   4, 'gray',     1, 'ENABLED', '超时未领取', NULL, NULL, 0, 0);

-- ㉘ signup_item.status（5）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000094, 'signup_item_status',          9050000000000000028, '草稿',     'DRAFT',       1, 'gray',   1, 'ENABLED', '未发布', NULL, NULL, 0, 0),
(9051000000000000095, 'signup_item_status',          9050000000000000028, '未开始',   'NOT_STARTED', 2, 'orange', 1, 'ENABLED', '未到报名开始时间', NULL, NULL, 0, 0),
(9051000000000000096, 'signup_item_status',          9050000000000000028, '报名中',   'SIGNING',      3, 'green',  1, 'ENABLED', '报名窗口内', NULL, NULL, 0, 0),
(9051000000000000097, 'signup_item_status',          9050000000000000028, '已结束',   'CLOSED',       4, 'red',    1, 'ENABLED', '名额已锁定且不可再报名，故用 danger（非中性）', NULL, NULL, 0, 0),
(9051000000000000098, 'signup_item_status',          9050000000000000028, '已完结',   'FINISHED',     5, 'gray',   1, 'ENABLED', '活动结束', NULL, NULL, 0, 0);

-- ㉙ signup_record.status（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000099, 'signup_record_status',        9050000000000000029, '申请中',   'PENDING',  1, 'orange',   1, 'ENABLED', '已提交待审核', NULL, NULL, 0, 0),
(9051000000000000100, 'signup_record_status',        9050000000000000029, '已通过',   'APPROVED',  2, 'green',    1, 'ENABLED', '审核通过', NULL, NULL, 0, 0),
(9051000000000000101, 'signup_record_status',        9050000000000000029, '已退回',   'RETURNED',  3, 'arcoblue', 1, 'ENABLED', '可修改后重新提交，非终态', NULL, NULL, 0, 0),
(9051000000000000102, 'signup_record_status',        9050000000000000029, '未通过',   'REJECTED',  4, 'red',      1, 'ENABLED', '终态且不可逆', NULL, NULL, 0, 0);

-- ㉚ signup_record.notify_status（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000103, 'signup_record_notify_status', 9050000000000000030, '未推送',   'NOT_SENT', 1, 'gray',   1, 'ENABLED', '初始状态', NULL, NULL, 0, 0),
(9051000000000000104, 'signup_record_notify_status', 9050000000000000030, '已推送',   'SENT',     2, 'green',  1, 'ENABLED', '订阅消息推送成功（幂等，不重复推送）', NULL, NULL, 0, 0),
(9051000000000000105, 'signup_record_notify_status', 9050000000000000030, '推送失败', 'FAILED',   3, 'red',    1, 'ENABLED', '可重试', NULL, NULL, 0, 0);

-- ㉛ signup_record.checkin_type（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000106, 'signup_record_checkin_type',  9050000000000000031, '自助签到', 'SELF',  1, NULL, 1, 'ENABLED', '扫码自助', NULL, NULL, 0, 0),
(9051000000000000107, 'signup_record_checkin_type',  9050000000000000031, '手工补签', 'ADMIN', 2, NULL, 1, 'ENABLED', '管理端补签并留痕', NULL, NULL, 0, 0);

-- ㉜ signup_material.material_type（5）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000108, 'signup_material_material_type', 9050000000000000032, '身份证件',        'ID_CARD',    1, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000109, 'signup_material_material_type', 9050000000000000032, '个人照片',        'PHOTO',      2, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000110, 'signup_material_material_type', 9050000000000000032, '工作 / 任职证明', 'WORK_PROOF', 3, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000111, 'signup_material_material_type', 9050000000000000032, '作品集',          'PORTFOLIO',  4, NULL, 1, 'ENABLED', 'COSER / 摄影师资质', NULL, NULL, 0, 0),
(9051000000000000112, 'signup_material_material_type', 9050000000000000032, '其他',            'OTHER',      5, NULL, 1, 'ENABLED', '兜底', NULL, NULL, 0, 0);

-- ㉝ signup_material.file_type（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000113, 'signup_material_file_type',   9050000000000000033, '图片', 'IMAGE', 1, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000114, 'signup_material_file_type',   9050000000000000033, 'PDF',  'PDF',   2, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000115, 'signup_material_file_type',   9050000000000000033, '文档', 'DOC',   3, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000116, 'signup_material_file_type',   9050000000000000033, '其他', 'OTHER', 4, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0);

-- ㉞ signup_checkin.checkin_type（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000117, 'signup_checkin_checkin_type', 9050000000000000034, '自助扫码', 'SELF',    1, NULL, 1, 'ENABLED', 'C 端 API-C-104；checkin_admin_id 为空', NULL, NULL, 0, 0),
(9051000000000000118, 'signup_checkin_checkin_type', 9050000000000000034, '手工补签', 'ADMIN',   2, NULL, 1, 'ENABLED', 'checkin_admin_id 非空、checkin_remark 必填（SIG-13）', NULL, NULL, 0, 0),
(9051000000000000119, 'signup_checkin_checkin_type', 9050000000000000034, '撤销签到', 'REVOKE',  3, NULL, 1, 'ENABLED', '回滚 signup_record.checked_in', NULL, NULL, 0, 0);

-- ㉟ signup_checkin.status（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000120, 'signup_checkin_status',       9050000000000000035, '已签到',   'CHECKED_IN', 1, 'green', 1, 'ENABLED', '初始态', NULL, NULL, 0, 0),
(9051000000000000121, 'signup_checkin_status',       9050000000000000035, '已取消',   'CANCELLED',  2, 'gray',  1, 'ENABLED', '撤销后置此态，流水保留供审计', NULL, NULL, 0, 0);

-- ㊱ message.status（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000122, 'message_status',              9050000000000000036, '待审核',   'PENDING',  1, 'orange', 1, 'ENABLED', '初始状态，C 端不展示', NULL, NULL, 0, 0),
(9051000000000000123, 'message_status',              9050000000000000036, '已展示',   'VISIBLE',  2, 'green',  1, 'ENABLED', '审核通过，C 端正常展示', NULL, NULL, 0, 0),
(9051000000000000124, 'message_status',              9050000000000000036, '已隐藏',   'HIDDEN',   3, 'gray',   1, 'ENABLED', 'C 端不展示，数据保留（ADM-I02）', NULL, NULL, 0, 0),
(9051000000000000125, 'message_status',              9050000000000000036, '已删除',   'DELETED',  4, 'red',    1, 'ENABLED', '逻辑删除（deleted = 1）', NULL, NULL, 0, 0);

-- ㊲ message.intercept_type（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000126, 'message_intercept_type',      9050000000000000037, '未命中',       'NONE',     1, 'gray',     1, 'ENABLED', '正常发布', NULL, NULL, 0, 0),
(9051000000000000127, 'message_intercept_type',      9050000000000000037, '替换',         'REPLACE',  2, 'arcoblue', 1, 'ENABLED', '敏感词替换为 * 后展示', NULL, NULL, 0, 0),
(9051000000000000128, 'message_intercept_type',      9050000000000000037, '拦截不展示',   'REJECT',   3, 'red',      1, 'ENABLED', '默认策略（2026-09-29 裁决），仍落库留痕', NULL, NULL, 0, 0),
(9051000000000000129, 'message_intercept_type',      9050000000000000037, '转人工待审',   'REVIEW',   4, 'orange',   1, 'ENABLED', '不展示（message.status = PENDING），等待人工审核', NULL, NULL, 0, 0);

-- ㊳ message_report.reason_type（6）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000130, 'message_report_reason_type',  9050000000000000038, '交易内容',       'TRADE',  1, NULL, 1, 'ENABLED', '换票 / 求票 / 出售（本项目重点拦截项 D3）', NULL, NULL, 0, 0),
(9051000000000000131, 'message_report_reason_type',  9050000000000000038, '广告',           'AD',     2, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000132, 'message_report_reason_type',  9050000000000000038, '辱骂 / 人身攻击', 'ABUSE',  3, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000133, 'message_report_reason_type',  9050000000000000038, '色情低俗',       'PORN',   4, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000134, 'message_report_reason_type',  9050000000000000038, '诈骗',           'FRAUD',  5, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000135, 'message_report_reason_type',  9050000000000000038, '其他',           'OTHER',  6, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0);

-- ㊴ message_report.status（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000136, 'message_report_status',       9050000000000000039, '待处理',   'PENDING',  1, 'orange', 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000137, 'message_report_status',       9050000000000000039, '已处置',   'ACCEPTED', 2, 'green',  1, 'ENABLED', '隐藏留言 / 封禁用户等', NULL, NULL, 0, 0),
(9051000000000000138, 'message_report_status',       9050000000000000039, '已忽略',   'IGNORED',  3, 'gray',   1, 'ENABLED', '举报不成立', NULL, NULL, 0, 0);

-- ㊵ sensitive_word.level（4）—— 色阶递进：处置动作越强，视觉紧迫感越高
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000139, 'sensitive_word_level',        9050000000000000040, '仅提示',   'WARN',      1, 'orange', 1, 'ENABLED', '命中仅告警，不拦截', NULL, NULL, 0, 0),
(9051000000000000140, 'sensitive_word_level',        9050000000000000040, '替换',     'REPLACE',   2, 'arcoblue', 1, 'ENABLED', '用 replacement 替换后放行', NULL, NULL, 0, 0),
(9051000000000000141, 'sensitive_word_level',        9050000000000000040, '拦截待审', 'INTERCEPT', 3, 'red',    1, 'ENABLED', '落 message.status = PENDING 转人工', NULL, NULL, 0, 0),
(9051000000000000142, 'sensitive_word_level',        9050000000000000040, '拒绝发布', 'REJECT',    4, 'red',    1, 'ENABLED', '返回 40801，不落库可见（默认策略）', NULL, NULL, 0, 0);

-- ㊶ notice.notice_type（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000143, 'notice_notice_type',          9050000000000000041, '全站公告',   'SITE',  1, NULL, 1, 'ENABLED', 'event_id 为空', NULL, NULL, 0, 0),
(9051000000000000144, 'notice_notice_type',          9050000000000000041, '首页弹窗',   'HOME',  2, NULL, 1, 'ENABLED', 'event_id 为空', NULL, NULL, 0, 0),
(9051000000000000145, 'notice_notice_type',          9050000000000000041, '活动公告',   'EVENT', 3, NULL, 1, 'ENABLED', 'event_id 必填', NULL, NULL, 0, 0);

-- ㊷ notice.status（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000146, 'notice_status',               9050000000000000042, '草稿',     'DRAFT',     1, 'gray',   1, 'ENABLED', '仅管理端可见', NULL, NULL, 0, 0),
(9051000000000000147, 'notice_status',               9050000000000000042, '已发布',   'PUBLISHED', 2, 'green',  1, 'ENABLED', 'C 端可见（须在生效时段内）', NULL, NULL, 0, 0),
(9051000000000000148, 'notice_status',               9050000000000000042, '已下线',   'OFFLINE',   3, 'orange', 1, 'ENABLED', 'C 端不可视', NULL, NULL, 0, 0);

-- ㊸ banner.position（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000149, 'banner_position',             9050000000000000043, '首页顶部',   'HOME_TOP',    1, NULL, 1, 'ENABLED', '小程序首页轮播位（2026-10-20 起 position 仅此一值）', NULL, NULL, 0, 0);

-- ㊹ banner.jump_type（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000152, 'banner_jump_type',            9050000000000000044, '跳转活动',     'EVENT', 1, NULL, 1, 'ENABLED', 'jump_value = 活动 ID', NULL, NULL, 0, 0),
(9051000000000000153, 'banner_jump_type',            9050000000000000044, '跳转外链',     'URL',   2, NULL, 1, 'ENABLED', 'jump_value = URL', NULL, NULL, 0, 0),
(9051000000000000154, 'banner_jump_type',            9050000000000000044, '跳转小程序页', 'PAGE',  3, NULL, 1, 'ENABLED', 'jump_value = 页面路径', NULL, NULL, 0, 0),
(9051000000000000155, 'banner_jump_type',            9050000000000000044, '不跳转',       'NONE',  4, NULL, 1, 'ENABLED', '仅展示', NULL, NULL, 0, 0);

-- ㊺ banner.status（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000156, 'banner_status',               9050000000000000045, '已上线', 'ONLINE',  1, 'green',  1, 'ENABLED', '展示中', NULL, NULL, 0, 0),
(9051000000000000157, 'banner_status',               9050000000000000045, '已下线', 'OFFLINE', 2, 'orange', 1, 'ENABLED', '不展示。下线是可逆操作，用 warning 而非 danger', NULL, NULL, 0, 0);

-- ㊻ cms_config.config_group（5）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000158, 'cms_config_group',            9050000000000000046, '协议文案',   'AGREEMENT',        1, NULL, 1, 'ENABLED', '用户协议 / 隐私政策（ADM-L04）', NULL, NULL, 0, 0),
(9051000000000000159, 'cms_config_group',            9050000000000000046, '客服配置',   'CUSTOMER_SERVICE', 2, NULL, 1, 'ENABLED', '微信客服 / 电话 / 工作时间（ADM-L03）', NULL, NULL, 0, 0),
(9051000000000000160, 'cms_config_group',            9050000000000000046, '页面配置',   'PAGE',              3, NULL, 1, 'ENABLED', '首页模块顺序与开关（ADM-L05）', NULL, NULL, 0, 0),
(9051000000000000161, 'cms_config_group',            9050000000000000046, '公告配置',   'ANNOUNCEMENT',      4, NULL, 1, 'ENABLED', '首页 / 活动页公告（ADM-L02）', NULL, NULL, 0, 0),
(9051000000000000162, 'cms_config_group',            9050000000000000046, '支付配置',   'PAY',               5, NULL, 1, 'ENABLED', '支付超时时间等参数', NULL, NULL, 0, 0);

-- ㊼ cms_config.content_type（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000163, 'cms_config_content_type',     9050000000000000047, '纯文本',       'TEXT',      1, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000164, 'cms_config_content_type',     9050000000000000047, '富文本 HTML', 'RICH_TEXT', 2, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000165, 'cms_config_content_type',     9050000000000000047, 'JSON 结构',    'JSON',      3, NULL, 1, 'ENABLED', '页面配置类', NULL, NULL, 0, 0);

-- ㊽ cms_config.status（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000166, 'cms_config_status',           9050000000000000048, '启用',   'ENABLED',  1, 'green', 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000167, 'cms_config_status',           9050000000000000048, '停用',   'DISABLED', 2, 'gray',  1, 'ENABLED', NULL, NULL, NULL, 0, 0);

-- ㊾ coupon.coupon_type（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000168, 'coupon_coupon_type',          9050000000000000049, '满减券',         'FULL_REDUCTION', 1, NULL, 1, 'ENABLED', '用 discount_amount', NULL, NULL, 0, 0),
(9051000000000000169, 'coupon_coupon_type',          9050000000000000049, '折扣券',         'DISCOUNT',       2, NULL, 1, 'ENABLED', '用 discount_rate（折 ×10）/ max_discount', NULL, NULL, 0, 0),
(9051000000000000170, 'coupon_coupon_type',          9050000000000000049, '无门槛现金券',   'CASH',           3, NULL, 1, 'ENABLED', '用 discount_amount，min_amount = 0', NULL, NULL, 0, 0);

-- ㊿ coupon.scope_type（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000171, 'coupon_scope_type',           9050000000000000050, '全场通用',   'ALL',         1, NULL, 1, 'ENABLED', 'scope_ids 为空', NULL, NULL, 0, 0),
(9051000000000000172, 'coupon_scope_type',           9050000000000000050, '指定活动',   'EVENT',       2, NULL, 1, 'ENABLED', 'scope_ids = 逗号分隔 event.id', NULL, NULL, 0, 0),
(9051000000000000173, 'coupon_scope_type',           9050000000000000050, '指定票种',   'TICKET_TYPE', 3, NULL, 1, 'ENABLED', 'scope_ids = 逗号分隔 ticket_type.id', NULL, NULL, 0, 0);

-- 51 coupon_grant.grant_type（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000174, 'coupon_grant_grant_type',     9050000000000000051, '定向发放',   'TARGETED', 1, NULL, 1, 'ENABLED', 'batch_no 为空', NULL, NULL, 0, 0),
(9051000000000000175, 'coupon_grant_grant_type',     9050000000000000051, '批量发放',   'BATCH',    2, NULL, 1, 'ENABLED', 'batch_no 非空', NULL, NULL, 0, 0),
(9051000000000000176, 'coupon_grant_grant_type',     9050000000000000051, '兑换码兑换', 'REDEEM',   3, NULL, 1, 'ENABLED', 'C 端 API-C-107（P1）', NULL, NULL, 0, 0);

-- 52 coupon_grant.status（4）—— USED 是「已核销」正向终态，与 ticket_status.USED 的「已使用」刻意不同色
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000177, 'coupon_grant_status',         9050000000000000052, '未使用',   'UNUSED',  1, 'arcoblue', 1, 'ENABLED', '初始态', NULL, NULL, 0, 0),
(9051000000000000178, 'coupon_grant_status',         9050000000000000052, '已使用',   'USED',    2, 'green',    1, 'ENABLED', 'used_time / order_id / used_amount 非空', NULL, NULL, 0, 0),
(9051000000000000179, 'coupon_grant_status',         9050000000000000052, '已作废',   'VOIDED',  3, 'gray',     1, 'ENABLED', '运营作废', NULL, NULL, 0, 0),
(9051000000000000180, 'coupon_grant_status',         9050000000000000052, '已过期',   'EXPIRED', 4, 'orange',   1, 'ENABLED', '超 valid_end_time，仍需运营关注', NULL, NULL, 0, 0);

-- 53 redeem_code.status（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000181, 'redeem_code_status',          9050000000000000053, '未使用',   'UNUSED',  1, 'arcoblue', 1, 'ENABLED', '初始态', NULL, NULL, 0, 0),
(9051000000000000182, 'redeem_code_status',          9050000000000000053, '已使用',   'USED',    2, 'green',    1, 'ENABLED', 'used_user_id / used_time / order_id 非空', NULL, NULL, 0, 0),
(9051000000000000183, 'redeem_code_status',          9050000000000000053, '已作废',   'VOIDED',  3, 'gray',     1, 'ENABLED', 'MKT-09（单码粒度不可达，见 DATA-MODEL §5.7.12）', NULL, NULL, 0, 0);

-- 54 stock_adjust_log.adjust_type（7）—— 色阶表达动作性质而非好坏
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000184, 'stock_adjust_log_adjust_type', 9050000000000000054, '增加',       'INCREASE', 1, 'green',    1, 'ENABLED', '手动加库存', NULL, NULL, 0, 0),
(9051000000000000185, 'stock_adjust_log_adjust_type', 9050000000000000054, '减少',       'DECREASE', 2, 'red',      1, 'ENABLED', '手动减库存', NULL, NULL, 0, 0),
(9051000000000000186, 'stock_adjust_log_adjust_type', 9050000000000000054, '直接设置',   'SET',      3, 'arcoblue', 1, 'ENABLED', '覆盖式设置总库存', NULL, NULL, 0, 0),
(9051000000000000187, 'stock_adjust_log_adjust_type', 9050000000000000054, '锁定',       'LOCK',     4, 'orange',   1, 'ENABLED', '下单锁定库存', NULL, NULL, 0, 0),
(9051000000000000188, 'stock_adjust_log_adjust_type', 9050000000000000054, '释放',       'UNLOCK',   5, 'arcoblue', 1, 'ENABLED', '关单 / 超时释放锁定', NULL, NULL, 0, 0),
(9051000000000000189, 'stock_adjust_log_adjust_type', 9050000000000000054, '售出',       'SELL',     6, 'green',    1, 'ENABLED', '支付成功，锁定转已售', NULL, NULL, 0, 0),
(9051000000000000190, 'stock_adjust_log_adjust_type', 9050000000000000054, '回滚',       'ROLLBACK', 7, 'orange',   1, 'ENABLED', '退款回滚库存', NULL, NULL, 0, 0);

-- 55 stock_adjust_log.source（6）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000191, 'stock_adjust_log_source',      9050000000000000055, '管理端手动',   'MANUAL',  1, NULL, 1, 'ENABLED', '运营调整（ADM-D03）', NULL, NULL, 0, 0),
(9051000000000000192, 'stock_adjust_log_source',      9050000000000000055, '下单锁定',     'ORDER',  2, NULL, 1, 'ENABLED', 'C 端下单', NULL, NULL, 0, 0),
(9051000000000000193, 'stock_adjust_log_source',      9050000000000000055, '支付售出',     'PAY',    3, NULL, 1, 'ENABLED', 'C 端支付成功', NULL, NULL, 0, 0),
(9051000000000000194, 'stock_adjust_log_source',      9050000000000000055, '关单释放',     'CANCEL', 4, NULL, 1, 'ENABLED', '超时 / 运营关单', NULL, NULL, 0, 0),
(9051000000000000195, 'stock_adjust_log_source',      9050000000000000055, '退款回滚',     'REFUND', 5, NULL, 1, 'ENABLED', '退款成功', NULL, NULL, 0, 0),
(9051000000000000196, 'stock_adjust_log_source',      9050000000000000055, '系统任务',     'SYSTEM', 6, NULL, 1, 'ENABLED', '定时任务 / 初始化', NULL, NULL, 0, 0);

-- 56 export_task.export_type（8）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000197, 'export_task_export_type',      9050000000000000056, '订单导出',       'ORDER',       1, NULL, 1, 'ENABLED', 'ADM-E05 异步导出', NULL, NULL, 0, 0),
(9051000000000000198, 'export_task_export_type',      9050000000000000056, '报名导出',       'SIGNUP',      2, NULL, 1, 'ENABLED', 'ADM-H 名单导出', NULL, NULL, 0, 0),
(9051000000000000199, 'export_task_export_type',      9050000000000000056, '核销记录导出',   'VERIFY',      3, NULL, 1, 'ENABLED', 'ADM-M04', NULL, NULL, 0, 0),
(9051000000000000200, 'export_task_export_type',      9050000000000000056, '销售数据导出',   'SALES',       4, NULL, 1, 'ENABLED', 'ADM-M01', NULL, NULL, 0, 0),
(9051000000000000201, 'export_task_export_type',      9050000000000000056, '场次数据导出',   'SESSION',     5, NULL, 1, 'ENABLED', 'ADM-M02', NULL, NULL, 0, 0),
(9051000000000000202, 'export_task_export_type',      9050000000000000056, '退款数据导出',   'REFUND',      6, NULL, 1, 'ENABLED', 'ADM-E04', NULL, NULL, 0, 0),
(9051000000000000203, 'export_task_export_type',      9050000000000000056, '用户数据导出',   'USER',        7, NULL, 1, 'ENABLED', 'ADM-J', NULL, NULL, 0, 0),
(9051000000000000204, 'export_task_export_type',      9050000000000000056, '兑换码导出',     'REDEEM_CODE', 8, NULL, 1, 'ENABLED', 'MKT-06', NULL, NULL, 0, 0);

-- 57 export_task.status（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000205, 'export_task_status',           9050000000000000057, '排队中',   'QUEUED',  1, 'gray',     1, 'ENABLED', '任务已创建待执行', NULL, NULL, 0, 0),
(9051000000000000206, 'export_task_status',           9050000000000000057, '执行中',   'RUNNING', 2, 'arcoblue', 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000207, 'export_task_status',           9050000000000000057, '成功',     'SUCCESS', 3, 'green',    1, 'ENABLED', 'finished_at 非空', NULL, NULL, 0, 0),
(9051000000000000208, 'export_task_status',           9050000000000000057, '失败',     'FAILED',  4, 'red',      1, 'ENABLED', 'error_msg 非空', NULL, NULL, 0, 0);

-- 58 admin_user.status（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000209, 'admin_user_status',            9050000000000000058, '启用',   'ENABLED',  1, 'green', 1, 'ENABLED', '可登录', NULL, NULL, 0, 0),
(9051000000000000210, 'admin_user_status',            9050000000000000058, '停用',   'DISABLED', 2, 'gray',  1, 'ENABLED', '在线令牌立即失效（ADM-A02）', NULL, NULL, 0, 0),
(9051000000000000211, 'admin_user_status',            9050000000000000058, '已锁定', 'LOCKED',   3, 'red',   1, 'ENABLED', '连续登录失败 5 次自动锁定（ADM-A01）', NULL, NULL, 0, 0);

-- 59 admin_role.data_scope（1）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000212, 'admin_role_data_scope',        9050000000000000059, '全部数据', 'ALL', 1, NULL, 1, 'ENABLED', '本期唯一取值（单体主办方，Q14 不做多租户）', NULL, NULL, 0, 0);

-- 60 admin_menu.menu_type（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000213, 'admin_menu_menu_type',         9050000000000000060, '目录',           'DIR',    1, NULL, 1, 'ENABLED', '一级分组', NULL, NULL, 0, 0),
(9051000000000000214, 'admin_menu_menu_type',         9050000000000000060, '菜单',           'MENU',   2, NULL, 1, 'ENABLED', '页面级', NULL, NULL, 0, 0),
(9051000000000000215, 'admin_menu_menu_type',         9050000000000000060, '按钮 / 权限点',  'BUTTON', 3, NULL, 1, 'ENABLED', '按钮级权限 perm_code', NULL, NULL, 0, 0);

-- 61 admin_operation_log.result（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000216, 'admin_operation_log_result',   9050000000000000061, '成功', 'SUCCESS', 1, 'green', 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000217, 'admin_operation_log_result',   9050000000000000061, '失败', 'FAIL',    2, 'red',   1, 'ENABLED', NULL, NULL, NULL, 0, 0);

-- 62 admin_login_log.login_type（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000218, 'admin_login_log_login_type',   9050000000000000062, '登录', 'LOGIN',  1, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000219, 'admin_login_log_login_type',   9050000000000000062, '登出', 'LOGOUT', 2, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0);

-- 63 admin_login_log.result（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000220, 'admin_login_log_result',       9050000000000000063, '成功', 'SUCCESS', 1, 'green', 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000221, 'admin_login_log_result',       9050000000000000063, '失败', 'FAIL',    2, 'red',   1, 'ENABLED', NULL, NULL, NULL, 0, 0);

-- 64 common.enable_status（2）—— 字典 / 角色 / 菜单 / 内容配置通用启用态
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000222, 'common_enable_status',         9050000000000000064, '启用',   'ENABLED',  1, 'green', 1, 'ENABLED', 'dict_type.status / dict_data.status / admin_role.status / admin_menu.status', NULL, NULL, 0, 0),
(9051000000000000223, 'common_enable_status',         9050000000000000064, '停用',   'DISABLED', 2, 'gray',  1, 'ENABLED', '同上停用态', NULL, NULL, 0, 0);


-- =====================================================================
-- 四、pass.type 八值的样式与内置标记对齐
--   V1 种了 7 条、V2 加了 VOLUNTEER，共 8 条，取值与本迁移口径一致，此处只补 css_class
--   （V1 建表时该列存在但未填值，导致字典页上的标签取不到色）。
-- =====================================================================
UPDATE `dict_data`
SET `css_class` = 'arcoblue',
    `is_system` = 1
WHERE `dict_code` = 'pass_type' AND `deleted` = 0;

-- 「工作人员凭证」与「志愿者凭证」是**强调标识**（身份类凭证），改用 gold 与其余区分
UPDATE `dict_data`
SET `css_class` = 'gold'
WHERE `dict_code` = 'pass_type' AND `value` = 'STAFF' AND `deleted` = 0;

UPDATE `dict_data`
SET `css_class` = 'gold'
WHERE `dict_code` = 'pass_type' AND `value` = 'VOLUNTEER' AND `deleted` = 0;


-- =====================================================================
-- 五、本次裁决（订正三处历史漂移，文案以**业务表列注释**为准）
--   裁决原则：业务表 DDL 的 COMMENT 是最贴近运行的一层且不随前端改，
--             故以其为准；DATA-MODEL §6 与之对齐；前端硬编码按本结果订正。
--
--   ① refund_apply.status.APPROVED
--      DATA-MODEL §6「复核通过」= V1 列注释「复核通过」= 本迁移 ✓
--      status-map.ts 原写「已通过」、enums.js 原写「待退款」→ 均以本迁移为准。
--      注：C 端看到的其实是「已通过复核，等待打款」，若运营想对 C 端显示
--      「待退款」更贴切，应在字典管理页改 label 即可，无需改代码 —— 这正是
--      字典存在的意义；但**默认值**取 DDL 口径，避免与文档打架。
--
--   ② signup_item.status.CLOSED
--      DATA-MODEL §6「已结束」= V1 列注释「已结束」= 本迁移 ✓
--      enums.js 原写「已截止」→ 订正。
--
--   ③ ticket_type.status.ON_SALE
--      DATA-MODEL §6「已开售」= V1 列注释「已开售」= 本迁移 ✓
--      enums.js 原写「在售」→ 订正。
--      ⚠️ 注意 event.status.ON_SALE 的文案是「已上架」（活动域），
--        与票种域的「已开售」是两个不同的字典组，不可混用。
--
--   ④ ticket_type 的类位列名是 `ticket_category`（V1:191 确认），
--      DATA-MODEL §6 组名写作 `ticket_type.category` 有歧义，
--      本迁移据实际列名定 dict_code = `ticket_type_ticket_category`。
--
--   ⑤ pass.type 已是**八值**（V2 加 VOLUNTEER），
--      DATA-MODEL §6「七值」与 miniapp constants/enums.js 的 7 条均已过期。
-- =====================================================================


-- =====================================================================
-- ▶ 原 V5__dict_seed_volunteer（内容逐字保留）
-- =====================================================================
-- =====================================================================
-- V5：字典补种 —— V2 志愿者模块引入的 3 组枚举
-- =====================================================================
-- 起因（2026-10-13 字典实装的第二批盘查）：
--   V2__volunteer.sql（2026-10-13）新增 volunteer_profile / volunteer_attendance
--   两张表、并给 signup_item 加了 category 列，但 DATA-MODEL §6 的枚举字典表
--   **没有跟着更新** —— 它停在 V11 时代的 64 组。于是这 3 个列在库里没有任何字典，
--   管理端只能各自硬编码，等于「字典全局可用」名不副实。
--
--   ⚠️ 为什么不是改 V4__dict_seed.sql：V4 已提交推送，Flyway 会校验已执行迁移的
--   checksum，改历史迁移会让所有跑过 V4 的库直接启动失败。补种一律走新迁移。
--
-- 字典组由 64 → 67，取值由 231 → 236。
-- =====================================================================

INSERT IGNORE INTO `dict_type`
(`id`, `dict_code`, `dict_name`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9050000000000000065, 'volunteer_profile_status',   '志愿者档案状态',      1, 'ENABLED', '适用 volunteer_profile.status（V2 志愿者模块引入）',                          NULL, NULL, 0, 0),
(9050000000000000066, 'volunteer_attendance_source', '志愿者出勤来源',      1, 'ENABLED', '适用 volunteer_attendance.source（V2 志愿者模块引入）',                       NULL, NULL, 0, 0),
(9050000000000000067, 'signup_item_category',       '报名项类别',          1, 'ENABLED', '适用 signup_item.category（V2 追加列；出勤累计与志愿者建档的判定依据）',    NULL, NULL, 0, 0);


INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
-- ① volunteer_profile.status（2）
--   ⚠️ BLACKLISTED（已拉黑）刻意用 danger：拉黑后禁报名志愿者、停累计、资格失效，
--   购票入场不受影响 —— 是一个**破坏性**状态，不是中性态。
(9051000000000000224, 'volunteer_profile_status',    9050000000000000065, '在册',   'ACTIVE',       1, 'green',  1, 'ENABLED', '正常档案', NULL, NULL, 0, 0),
(9051000000000000225, 'volunteer_profile_status',    9050000000000000065, '已拉黑', 'BLACKLISTED',  2, 'red',    1, 'ENABLED', '禁报名志愿者、停累计、资格失效；购票入场不受影响', NULL, NULL, 0, 0),

-- ② volunteer_attendance.source（2）—— 非状态类，无颜色语义
(9051000000000000226, 'volunteer_attendance_source', 9050000000000000066, 'C 端自助签到',   'CHECKIN_SELF',   1, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000227, 'volunteer_attendance_source', 9050000000000000066, '管理端手工补签', 'CHECKIN_MANUAL', 2, NULL, 1, 'ENABLED', '需填补签备注（SIG-13 同口径）', NULL, NULL, 0, 0),

-- ③ signup_item.category（2）
--   VOLUNTEER 用 gold 与 NORMAL 区分：它是**招募属性标识**（决定是否建档、是否累计出勤），
--   不是状态也不是错误，用 success/danger 都会误导。
(9051000000000000228, 'signup_item_category',        9050000000000000067, '普通',     'NORMAL',    1, 'arcoblue', 1, 'ENABLED', '普通报名项', NULL, NULL, 0, 0),
(9051000000000000229, 'signup_item_category',        9050000000000000067, '志愿者招募', 'VOLUNTEER', 2, 'gold',     1, 'ENABLED', '出勤累计与志愿者建档的判定依据', NULL, NULL, 0, 0);


-- =====================================================================
-- ▶ 原 V6__widen_qr_token（内容逐字保留）
-- =====================================================================
-- =====================================================================
-- V6：加宽 qr_token 列宽（128 → 160）
--
-- 背景（见 working memory 2026-10-13 核销链路遗留问题核实）：
--   ticket.qr_token / pass.qr_token 在 V1 基线为 VARCHAR(128)。
--   新格式票号 = "TK" + 13 位时间戳 + 6 位随机 = 21 字符，
--   生成的签名串 = base64url(payload 63B)=84 + "." + base64url(HMAC-SHA256)=43
--   = 正好 128 字符，零余量。票号再长 1 字符 / qr_version 到两位数 /
--   payload 加字段，任一发生即溢出（MySQL 严格模式 → Data too long → 500）。
--   ticket_no 自身是 VARCHAR(32)，schema 层面允许 143 字符的 token。
--
-- 处置：拓宽到 VARCHAR(160) 给足余量。qr_token 两表均无索引，
--   MODIFY COLUMN 为纯元数据变更，代价极低。
--
-- 纪律：本变更已于 2026-10-15 并入 V1__baseline.sql；基线同样受 Flyway checksum 约束。
-- =====================================================================
ALTER TABLE `ticket`
  MODIFY COLUMN `qr_token` VARCHAR(160) NOT NULL
  COMMENT '二维码签名串（含签名 / HMAC，防伪造）';

ALTER TABLE `pass`
  MODIFY COLUMN `qr_token` VARCHAR(160) NOT NULL
  COMMENT '二维码签名串';



-- =====================================================================
-- ▶ 原 V7__perf_indexes（内容逐字保留）
-- =====================================================================
-- =====================================================================
-- V7：读路径性能索引（2026-10-14，批次 2「读路径与容量基线」）
-- =====================================================================
-- 背景：报表已从「全量取数 + 内存分组」改造为 SQL 聚合
--       （GROUP BY / COUNT(DISTINCT) / SUM(CASE WHEN ...)）。
--       这些查询的 where 组合与既有索引的**前导列不匹配**，会退化为
--       「前缀扫描 + 回表过滤」，在 10 万级数据下依然慢。
--       本迁移补齐与真实查询形态匹配的索引。
--
-- 加索引原则：**只加「有明确查询形态支撑」的索引**，不加「将来可能有用」的。
--             每条索引上方注明它服务于哪个查询。
--
-- 生产环境提示：MySQL 8 加二级索引默认走 ONLINE DDL（INPLACE、不锁表）。
--             若届时表已很大，可先手动确认再执行。
--             本脚本**刻意不写** ALGORITHM / LOCK 子句 ——
--             保证在 MariaDB（本地开发）与 MySQL（生产）各版本上都能执行。
--
-- ⚠️ 已于 2026-10-15 并入 V1__baseline.sql；本基线是唯一写入点。
-- =====================================================================

-- 1) 管理端订单列表：按「活动 + 状态 + 下单时间」筛选与排序
--    既有 idx_order_event_pay_time(event_id, pay_time, status) 的第二列是 pay_time，
--    无法支撑按 created_at 的排序，此处补一条匹配列序。
ALTER TABLE `order`
    ADD INDEX idx_order_event_status_created (event_id, status, created_at);

-- 2) 管理端订单列表 / 对账：按「支付方式 + 时间」筛选
--    （支付方式为空的是未支付订单，筛选时通常带具体值，故选择性可接受）
ALTER TABLE `order`
    ADD INDEX idx_order_pay_type_created (pay_type, created_at);

-- 3) 核销报表 / 场次报表：按「活动 + 核销时间范围」聚合
--    既有 idx_verify_event_session(event_id, session_id, verify_time) 必须带 session_id
--    才能用到第三列；不带场次筛选的报表查询用不上它，会退化成按 event_id 扫全部记录。
ALTER TABLE verify_record
    ADD INDEX idx_verify_event_time (event_id, verify_time);

-- 4) 票种维度统计（RPT-07 ticketTypeStats）：按「票种 + 票券状态」聚合
ALTER TABLE ticket
    ADD INDEX idx_ticket_type_status (ticket_type_id, status);



-- =====================================================================
-- ▶ 原 V8__refund_ticket_ids（内容逐字保留）
-- =====================================================================
-- =====================================================================
-- V8：部分退款范围 ticket_ids（2026-10-15，审查修复第一批 P0-2）
-- =====================================================================
-- 背景：refund_apply 提交时按 ticketIds 精确选票（支持部分退款，
--       RefundApplyService#resolveTickets），但退款执行时
--       RefundExecuteService#markRefunded 作废票券只按 order_id 过滤
--       —— 申请退 1 张却把整单 3 张全部 VOIDED（未退的票也作废、
--       dedup_key 全部释放），且订单停留在 REFUND_APPLYING 无法再退。
--
-- 本迁移给 refund_apply 增加 ticket_ids JSON 列，把「退哪些票」落库：
--   - 执行时按 ticket_ids 范围作废票券；
--   - 展示（票券明细/张数）按同一范围，不再「按订单近似」。
--
-- 兼容：历史数据 ticket_ids 为 NULL，代码层按「订单全量」兜底（行为不变）。
--
-- ⚠️ 已于 2026-10-15 并入 V1__baseline.sql；本基线是唯一写入点。
-- =====================================================================

ALTER TABLE `refund_apply`
    ADD COLUMN `ticket_ids` JSON DEFAULT NULL
        COMMENT '本次退款涉及的票券 id 数组（部分退款范围；NULL=历史数据，按订单全量兜底）'
        AFTER `evidence_urls`;

