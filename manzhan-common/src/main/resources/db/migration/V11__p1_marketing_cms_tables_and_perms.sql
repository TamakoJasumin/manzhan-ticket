-- =====================================================================
-- V11__p1_marketing_cms_tables_and_perms.sql
-- ---------------------------------------------------------------------
-- 项目代号 : manzhan_ticket
-- 执行方   : 仅 manzhan-api-admin（本工程唯一的 Flyway 执行方）
--
-- 【为什么是 V11 而不是 V10】
--   V10__create_export_task.sql 已被「通用报表导出任务（RPT-05/06，ADM-M06）」占用，
--   export_task 表及其实体 / Mapper / Service 均已落地。因此本批次顺延为 V11，
--   且**不再重复创建 export_task** —— 兑换码导出（MKT-08）直接复用既有
--   ExportTaskService（export_type = REDEEM_CODE）。
--
-- 【本迁移做三件事】
--   1. 新建 P1 业务表 6 张：coupon / coupon_grant / redeem_code / notice /
--      sensitive_word / signup_checkin（第 7 张 export_task 已在 V10 落地）。
--   2. 补齐 RBAC 权限点中**确实缺失**的 5 个（2188~2192）+ 承载它们的 1 个新目录（2015）。
--   3. 只把新增节点绑定到**超级管理员**（admin_role.id = 1001，is_super = 1）。
--
-- 【表设计口径（与 docs/schema.sql 现有 33 张表严格对齐）】
--   · 主键 id BIGINT UNSIGNED，MyBatis-Plus 雪花 ID（ASSIGN_ID）
--   · 审计列 created_at / updated_at DATETIME(3)、created_by / updated_by BIGINT
--   · 乐观锁 version BIGINT（Java 侧 Long，见 BaseEntity 注释）
--   · 逻辑删除 deleted TINYINT DEFAULT 0
--   · **不建任何物理外键**（ARCHITECTURE.md §5：靠应用层保证，逻辑外键仅注释说明）
--   · 金额一律 INT 单位「分」（与 `order` / `ticket_type` 一致）
--   · 状态一律大写英文字符串（ENABLED/DISABLED、UNUSED/USED/VOIDED 等），不用 tinyint 枚举
--   · 索引沿用 uk_xxx / idx_xxx 命名
--
-- 【本迁移不做的事】不决定新权限点的**角色归属**
--   契约 §7.3 的角色权限包未覆盖这些细粒度权限点，是否授予运营/财务属于业务决策。
--   本迁移只保证「权限点存在 + 超级管理员可用」（超管鉴权链对 is_super=1 直接放行，
--   绑定 role_menu 仅为让前端菜单树可渲染）。其余角色待评审后以**新迁移**追加，
--   切勿回改本文件（已执行迁移的 checksum 变更会导致 Flyway 校验失败）。
--
-- ID 规划（延续 V2 / V9 的分配，互不冲突）：
--   DIR    2015              公共支撑（新增；2001–2014 已存在）
--   BUTTON 2188–2192         5 个缺失权限点（2185–2187 已被 V9 的票券模块占用）
--   MENU   2235              导出任务中心（2201–2234 已被 V9 占用）
--   admin_role_menu.id 仍用「role_id * 100000 + menu_id」确定性派生
--
-- 2188 → adm:message:sensitive:view   → DIR 2008 留言管理
-- 2189 → adm:message:sensitive:edit   → DIR 2008 留言管理
-- 2190 → adm:message:report:handle    → DIR 2008 留言管理
-- 2191 → adm:common:message           → DIR 2015 公共支撑（新增）
-- 2192 → adm:common:export            → DIR 2015 公共支撑（新增）
-- =====================================================================


-- =====================================================================
-- 一、P1 业务表（6 张）
-- =====================================================================

-- ---------- 1. coupon（优惠券模板，MKT-01/02/03，ADM-K01）----------
-- 唯一写入方：管理端。模板与发放记录分离：本表只描述「券长什么样」，
-- 具体发出去的每一张在 coupon_grant（MKT-04/05）。
-- 金额单位统一「分」；折扣券的折扣率用 INT 存「折 ×10」（85 = 8.5 折），
-- 不引入 DECIMAL 以免与既有金额字段口径分裂。
CREATE TABLE IF NOT EXISTS `coupon` (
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


-- ---------- 2. coupon_grant（优惠券发放记录，MKT-04/05，ADM-K02）----------
-- 每一行 = 发给某个用户的一张券。
-- 【幂等口径】契约 MKT-04 标注「定向/批量发放（幂等）」：grant_no 由业务层按
-- 「发放类型 + 券 ID + 批次号 + 用户 ID」确定性拼出，uk_coupon_grant_no 兜底，
-- 重复提交只会命中唯一键冲突并被业务层转成「已发放，跳过」，绝不重复发券。
CREATE TABLE IF NOT EXISTS `coupon_grant` (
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


-- ---------- 3. redeem_code（兑换码，MKT-06/07/08/09，ADM-K03/K04）----------
-- 【一表承载「批次 + 码」的取舍】
--   契约 MKT-06 要的是**批次列表**，MKT-07/08/09 操作的是**码**。DATA-MODEL.md 未给
--   字段级定义，本表采用「每张码一行 + 批次字段冗余」：
--     · 优点：码的查询/导出/作废全部走单表，无需 join，导出百万级也不放大；
--     · 代价：batch_name 等批次字段在每行重复（写多读少场景可接受，已在本注释固化口径）；
--     · 批次列表由 service 层 GROUP BY batch_no 聚合得出（见 RedeemCodeBatch）。
-- 【码值不可猜】code 由业务层用安全随机生成，uk_redeem_code 兜底唯一。
CREATE TABLE IF NOT EXISTS `redeem_code` (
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


-- ---------- 4. notice（公告，CMS-06/07，ADM-L02）----------
-- 为什么不用 cms_config：cms_config 是「键值对配置」（config_group = ANNOUNCEMENT 分组在
-- schema 里也预留了），但公告需要**生效时段、置顶、草稿/发布态、按活动投放**，
-- 这些是典型的列表实体语义而非配置项语义，故单独建表，与 cms_config 互不干扰。
CREATE TABLE IF NOT EXISTS `notice` (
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


-- ---------- 5. sensitive_word（留言敏感词，MSG-04/05/06，ADM-I03）----------
-- 契约 MSG-05 要求「新增/批量导入敏感词（立即刷新缓存）」，故本表在管理端写入后
-- 由应用层负责刷新缓存；库表本身只存词与命中动作，不做触发器。
-- 命中动作与 message.intercept_type（NONE/REPLACE/INTERCEPT/PENDING）保持同一口径。
CREATE TABLE IF NOT EXISTS `sensitive_word` (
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


-- ---------- 6. signup_checkin（报名签到记录，SIG-12/13，ADM-H07）----------
-- signup_record 上已有 checked_in / checkin_time / checkin_admin_id / checkin_type
-- 四个「当前状态」字段；本表是**签到流水**（一次报名可多次补签/撤销留痕），
-- 与 signup_record 的状态字段互补而非替代：状态字段服务高频查询，流水服务审计追溯。
CREATE TABLE IF NOT EXISTS `signup_checkin` (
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
-- 二、补齐 RBAC 缺失权限点
-- ---------------------------------------------------------------------
-- 先用「契约引用的权限集合 − V2/V9 种子集合」比对，结论：
--   · 营销（adm:marketing:*）、内容（adm:cms:* 含 banner/notice/config）、
--     报表（adm:report:session/refund）、看板（adm:dashboard:view/patrol）、
--     用户（adm:user:view/ban/export）、报名签到（adm:signup:checkin）、
--     订单（adm:order:export/reconcile/remark）、活动（adm:event:publish/review）、
--     票种（adm:tickettype:sort/batch）、票券（adm:ticket:view）、
--     核销（adm:verify:view） —— **V2 已全部存在，本迁移不重复插入**。
--   · 真正缺失的只有下列 5 个（V2 的 84 + V9 的 3 = 87 个之外的新增）。
--
-- ⚠️ 口径提示（实现者注，供评审裁决）：契约 §7.2 声明「共 84 个权限标识」为唯一口径，
--    其中留言模块只定义了 adm:message:sensitive（读写合一）与 adm:message:report（处置）；
--    而 /common/** 两个接口（COM-02 站内消息、COM-03 导出任务中心）在 §4.15 的权限列为
--    「—」（仅需登录）。本迁移按任务要求补插下列 5 个**细粒度**权限点，它们是
--    对 §7.2 的**增量扩展**而非替换：原有的 adm:message:sensitive / adm:message:report
--    仍然存在且继续被 MSG-05/06/08 使用，新旧权限点互不冲突。
--    若评审决定回到 §7.2 的 84 个口径，请以新迁移删除 2188~2192，不要回改本文件。
-- =====================================================================

-- ---------- 2.1 新模块目录：公共支撑（承载 adm:common:*）----------
-- /common/** 在契约 §4.15 是「补充分组」，V2 的 13 个模块目录里没有它；
-- 权限点必须挂在某个 DIR 下才能被菜单树/权限树正常渲染，故新增 DIR 2015。
INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2015, 0, '公共支撑', 'DIR', '/common', NULL, NULL, 'tool', 15, 0);

-- ---------- 2.2 缺失的 5 个权限点 ----------
INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2188, 2008, '敏感词查看',   'BUTTON', NULL, NULL, 'adm:message:sensitive:view', NULL, 6, 0),
  (2189, 2008, '敏感词维护',   'BUTTON', NULL, NULL, 'adm:message:sensitive:edit', NULL, 7, 0),
  (2190, 2008, '举报处置',     'BUTTON', NULL, NULL, 'adm:message:report:handle',  NULL, 8, 0),
  (2191, 2015, '站内消息',     'BUTTON', NULL, NULL, 'adm:common:message',         NULL, 1, 0),
  (2192, 2015, '导出任务中心', 'BUTTON', NULL, NULL, 'adm:common:export',          NULL, 2, 0);

-- ---------- 2.3 公共支撑下的页面节点（否则新目录在导航树里是空的）----------
INSERT INTO `admin_menu`
  (`id`, `parent_id`, `menu_name`, `menu_type`, `route_path`, `component`, `perm_code`, `icon`, `sort`, `visible`)
VALUES
  (2235, 2015, '导出任务中心', 'MENU', '/common/export-tasks', NULL, NULL, NULL, 1, 1);


-- =====================================================================
-- 三、角色 → 新增节点的绑定
-- =====================================================================

-- ---------- 3.1 仅 SUPER_ADMIN（admin_role.id = 1001，is_super = 1）----------
-- 超管鉴权链对 is_super=1 直接放行、不读权限集合，但前端菜单树仍按本表渲染，故必须绑满。
INSERT INTO `admin_role_menu` (`id`, `role_id`, `menu_id`, `created_by`)
SELECT 1001 * 100000 + m.`id`, 1001, m.`id`, 1
FROM `admin_menu` m
WHERE m.`deleted` = 0
  AND (m.`id` = 2015 OR m.`id` BETWEEN 2188 AND 2192 OR m.`id` = 2235);

-- ---------- 3.2 其余角色：**本迁移不授予** ----------
-- 理由见文件头「本迁移不做的事」。运营/财务/审核员/核销员/只读观察者是否应拿到
-- adm:message:sensitive:* / adm:message:report:handle / adm:common:* 属于业务决策，
-- 契约 §7.3 的角色权限包未覆盖，故保持与 V9「票券模块」一致的处理方式：
-- 只保证权限点存在 + 超管可用，其余角色的归属待评审后以新迁移追加。
--
-- 参考语句（待评审后启用，切勿写入本文件）：
--   INSERT INTO admin_role_menu (id, role_id, menu_id, created_by)
--   SELECT 1002 * 100000 + m.id, 1002, m.id, 1
--   FROM admin_menu m
--   WHERE m.deleted = 0
--     AND m.perm_code IN ('adm:message:sensitive:view', 'adm:message:sensitive:edit',
--                         'adm:message:report:handle', 'adm:common:message', 'adm:common:export');


-- =====================================================================
-- 执行后人工核对：
--   SELECT COUNT(*) FROM admin_menu WHERE menu_type = 'DIR';      → 期望 15（原 14 + 公共支撑）
--   SELECT COUNT(*) FROM admin_menu WHERE menu_type = 'BUTTON';   → 期望 92（原 87 + 5）
--   SELECT COUNT(*) FROM admin_menu WHERE menu_type = 'MENU';     → 期望 35（原 34 + 导出任务中心）
--   SELECT COUNT(*) FROM admin_role_menu WHERE role_id = 1001;    → 期望 = 全部菜单节点数
--   SELECT COUNT(*) FROM admin_role_menu WHERE role_id <> 1001
--     AND menu_id IN (2015, 2235) OR menu_id BETWEEN 2188 AND 2192; → 期望 0（未授予非超管角色）
--   SHOW TABLES LIKE 'coupon%';  → coupon / coupon_grant
-- =====================================================================
