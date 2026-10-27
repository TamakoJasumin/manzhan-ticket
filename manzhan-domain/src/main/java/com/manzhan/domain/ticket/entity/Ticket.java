package com.manzhan.domain.ticket.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 票券（表 {@code ticket}，写入方：C 端出票 / 管理端补发作废；管理端本批只读）。
 */
@Getter
@Setter
@TableName("ticket")
public class Ticket extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 票券码（人可读，手工输码核销用），全局唯一 */
    private String ticketNo;

    private String qrToken;
    private Integer qrVersion;

    /** 当前持有人 user.id */
    private Long userId;

    private Long orderId;
    private Long orderItemId;
    private Long eventId;
    private Long sessionId;
    private Long ticketTypeId;
    private String ticketTypeName;
    private String sessionName;
    private String ticketCategory;

    /** 持票人实名 realname.id（一票一证） */
    private Long realnameId;

    /** 持票人姓名脱敏快照 */
    private String realnameMask;

    private Integer usedCount;
    private Integer entryLimit;

    /** 状态：UNUSED / USED / EXPIRED / TRANSFERRING / TRANSFERRED / VOIDED */
    private String status;

    private String voidReason;
    private Long voidAdminId;
    private LocalDateTime voidTime;
    private LocalDateTime firstVerifyTime;
    private LocalDateTime usedAt;
    private LocalDateTime expireTime;
    private Long transferId;
    private Integer transferCount;

    /** 来源：PURCHASE / GIFT / TRANSFER / REDEEM / COMPENSATE */
    private String source;

    private String remark;

    // ==================== 状态常量 ====================

    public static final String STATUS_UNUSED = "UNUSED";
    public static final String STATUS_USED = "USED";
    public static final String STATUS_EXPIRED = "EXPIRED";
    public static final String STATUS_TRANSFERRING = "TRANSFERRING";
    public static final String STATUS_TRANSFERRED = "TRANSFERRED";
    public static final String STATUS_VOIDED = "VOIDED";

    public static final String VOID_REFUND = "REFUND";
    public static final String VOID_ADMIN_VOID = "ADMIN_VOID";

    /** 购票（下单支付后首次出票）。 */
    public static final String SOURCE_PURCHASE = "PURCHASE";
    /** 受让（转让领取时新建的票，原票留在转账人账下并置 TRANSFERRED）。 */
    public static final String SOURCE_TRANSFER = "TRANSFER";
    /** 客服补发（原票丢失/损坏后管理端重出的一张）。 */
    public static final String SOURCE_COMPENSATE = "COMPENSATE";
}
