package com.manzhan.domain.ticket.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 官方转让记录（表 {@code transfer_record}，写入方：C 端发起/领取，管理端只读）。
 *
 * <p><b>只承载票券转让</b>：通行证（`pass`）不可转让，故本表没有对应入口，
 * 与契约 §9.1 API-TKT-05 的口径一致。
 *
 * <p>字段严格对齐 {@code V1__baseline.sql} 第 720 ~ 752 行的 DDL；
 * 管理端仅读取，不参与写入链路。
 */
@Getter
@Setter
@TableName("transfer_record")
public class TransferRecord extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 转让单号，全局唯一 */
    private String transferNo;

    /** 票券 ticket.id（必填；本表仅承载票券转让） */
    private Long ticketId;

    /** 票券码（冗余，便于按码直查） */
    private String ticketNo;

    /** 活动 event.id */
    private Long eventId;

    /** 发起人 user.id */
    private Long fromUserId;

    /** 发起人实名 realname.id */
    private Long fromRealnameId;

    /** 接收人 user.id（领取后回填） */
    private Long toUserId;

    /** 接收人实名 realname.id */
    private Long toRealnameId;

    /** 接收人姓名脱敏 */
    private String toRealnameMask;

    /** 领取码 / 领取链接 token，全局唯一 */
    private String transferCode;

    /** 转让状态：PENDING / CLAIMED / CANCELLED / EXPIRED */
    private String status;

    /** 领取截止时间 */
    private LocalDateTime expireTime;

    /** 发起时间 */
    private LocalDateTime initiateTime;

    /** 领取时间 */
    private LocalDateTime claimTime;

    /** 备注 */
    private String remark;

    // ==================== 状态常量 ====================

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_CLAIMED = "CLAIMED";
    public static final String STATUS_CANCELLED = "CANCELLED";
    public static final String STATUS_EXPIRED = "EXPIRED";
}
