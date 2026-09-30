package com.manzhan.domain.admin.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 通用报表导出任务（表 {@code export_task}，V10 迁移新建）。
 *
 * <p>仅追加 + 状态推进，不继承 BaseEntity（无 version / deleted）。
 * 幂等（RPT-05）：同操作人 5 分钟内相同类型 + 参数返回同一 taskId。
 */
@Getter
@Setter
@TableName("export_task")
public class ExportTask implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 任务 ID（对外展示，EXP + 时间戳 + 随机） */
    private String taskId;

    /** 导出类型：ORDER / SIGNUP / VERIFY / SALES / SESSION / REFUND / USER / REDEEM_CODE */
    private String exportType;

    /** 筛选参数 JSON */
    private String params;

    private String fileName;

    /** 状态：QUEUED / RUNNING / SUCCESS / FAILED */
    private String status;

    private Integer totalRows;

    /** 生成文件相对路径（下载经管理端鉴权接口） */
    private String filePath;

    private String errorMsg;

    private Long operatorId;
    private String operatorName;
    private LocalDateTime createdAt;
    private LocalDateTime finishedAt;

    // ==================== 常量 ====================

    public static final String STATUS_QUEUED = "QUEUED";
    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";
}
