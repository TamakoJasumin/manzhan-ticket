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


-- =====================================================================
-- 种子数据核对（初始化后执行）：
--   SELECT COUNT(*) FROM file_object;  → 0（不对历史文件做补登记）
--
-- ⚠️ 为什么**不补登记**历史文件：历史文件没有 sha256（未记录），
--   补登记只能靠「先读一遍文件算指纹」——那是一次全量 IO 批处理，
--   且补出来的 last_access_at 无从得知（统一填 created_at 会让所有历史文件
--   看起来「刚被访问过」而永不清理）。
--   处理方式：**历史文件一律不进 GC 候选**（候选只从「本迁移之后登记的行」产生），
--   即台账只管增量。历史孤儿文件由运维按需手工清理，不进自动流程——
--   自动删没有指纹、没有访问记录的文件，风险与收益不成正比。
-- =====================================================================