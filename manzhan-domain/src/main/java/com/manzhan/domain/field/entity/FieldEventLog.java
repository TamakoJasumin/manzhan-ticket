package com.manzhan.domain.field.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 现场事件处理轨迹（表 {@code field_event_log}）。
 *
 * <p><b>仅追加、不启用逻辑删除</b>，故不继承 {@code BaseEntity}
 * （与 {@code verify_record} / {@code admin_operation_log} 同款）。
 *
 * <h3>为什么它和 admin_operation_log 并存</h3>
 * 后者是**按请求**的横切审计（request_url / duration / ip），回答「谁调了哪个接口」；
 * 本表是**按业务**的轨迹，回答「这张单发生了什么」。两者视角不同，不能合并：
 * 一张工单可能因一次请求产生两条轨迹（如指派 + 自动升级），
 * 而归一化到请求维度后，现场回看时根本读不出「谁把单转给了谁」。
 *
 * <p>唯一的重复是 `ADMIN_OPERATION_LOG` 也会记一条 —— 这是**刻意冗余**：
 * 审计表可能被归档/清理策略裁剪，而工单轨迹必须跟业务同寿命。
 */
@Getter
@Setter
@TableName("field_event_log")
public class FieldEventLog implements Serializable {

    private static final long serialVersionUID = 1L;

    // ==================== 动作 ====================

    public static final String ACTION_CREATE = "CREATE";
    public static final String ACTION_CLAIM = "CLAIM";
    public static final String ACTION_ASSIGN = "ASSIGN";
    public static final String ACTION_TRANSFER = "TRANSFER";
    public static final String ACTION_HANDLE = "HANDLE";
    public static final String ACTION_ESCALATE = "ESCALATE";
    public static final String ACTION_RESOLVE = "RESOLVE";
    public static final String ACTION_CONFIRM = "CONFIRM";
    public static final String ACTION_CLOSE = "CLOSE";
    public static final String ACTION_COMMENT = "COMMENT";

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long fieldEventId;

    private String action;

    private String fromStatus;

    private String toStatus;

    private Long fromAssigneeId;

    private Long toAssigneeId;

    private String content;

    private Long operatorAdminId;

    private String operatorName;

    /** 幂等键：同一个人同一个 key 只落一条轨迹（弱网连点不会刷屏） */
    private String clientRequestId;

    private LocalDateTime createdAt;
}
