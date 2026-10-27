package com.manzhan.domain.field.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Set;

/**
 * 限流指令回执（表 {@code field_control_ack}）。
 *
 * <p><b>仅追加</b>，不继承 {@code BaseEntity}（无 updated_at / version / deleted）。
 *
 * <p>「一个指令 × 一个人 × 一种回执」唯一（{@code uk_field_control_ack}）：
 * 现场信号差时人会反复点「已收到」，重复点击必须是**幂等**的 ——
 * 不产生第二条、也不报错。
 */
@Getter
@Setter
@TableName("field_control_ack")
public class FieldControlAck implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 已收到（仅表示看到指令，不代表执行） */
    public static final String ACK_RECEIVED = "RECEIVED";
    /** 已执行 */
    public static final String ACK_EXECUTED = "EXECUTED";
    /** 部分执行 */
    public static final String ACK_PARTIAL = "PARTIAL";
    /** 无法执行（必须写原因） */
    public static final String ACK_FAILED = "FAILED";

    public static final Set<String> RESULT_ACKS = Set.of(ACK_EXECUTED, ACK_PARTIAL, ACK_FAILED);
    public static final Set<String> ALL_ACKS = Set.of(ACK_RECEIVED, ACK_EXECUTED, ACK_PARTIAL, ACK_FAILED);

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long controlId;

    private Long targetAdminId;

    private String targetName;

    private String ackType;

    private String remark;

    private LocalDateTime ackTime;

    private LocalDateTime createdAt;
}
