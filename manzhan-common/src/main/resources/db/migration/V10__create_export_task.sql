-- =====================================================================
-- V10：导出任务表（ADM-M06，API-RPT-05/06 通用报表导出）
-- 异步导出任务留档：状态 / 行数 / 文件路径 / 操作人；不支持删除（仅查询）。
-- =====================================================================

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
