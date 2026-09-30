package com.manzhan.domain.ticket.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 核销记录（表 {@code verify_record}）。
 *
 * <p><b>仅追加、不可删除、只记成功核销</b>（核销失败写 admin_operation_log）；
 * 撤销为<b>追加标记</b>（is_revoked 等列），不删原记录。不继承 BaseEntity
 * （无 updated_at / version / deleted），与 schema.sql 一致。
 */
@Getter
@Setter
@TableName("verify_record")
public class VerifyRecord implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 票券 ticket.id */
    private Long ticketId;

    /** 票券码（冗余） */
    private String ticketNo;

    /** 持票人 user.id */
    private Long userId;

    private Long eventId;

    /** 场次（通用票为空） */
    private Long sessionId;

    /** 第几次入场（VIP 多次核销递增） */
    private Integer entrySeq;

    /** 核销方式：CAMERA / SCANNER / MANUAL */
    private String verifyMethod;

    /** 核销端：PC / MOBILE */
    private String verifyChannel;

    private Long verifyAdminId;
    private String verifyAdminName;
    private LocalDateTime verifyTime;
    private String verifyIp;
    private String deviceInfo;

    /** 是否已撤销核销 */
    private Boolean isRevoked;

    private Long revokeAdminId;
    private String revokeAdminName;
    private LocalDateTime revokeTime;
    private String revokeReason;
    private String revokeIp;

    private LocalDateTime createdAt;

    // ==================== 常量 ====================

    public static final String METHOD_CAMERA = "CAMERA";
    public static final String METHOD_SCANNER = "SCANNER";
    public static final String METHOD_MANUAL = "MANUAL";
    public static final String CHANNEL_PC = "PC";
    public static final String CHANNEL_MOBILE = "MOBILE";
}
