package com.manzhan.domain.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 订单（表 {@code order}，写入方：C 端下单 / 管理端关单与备注）。
 *
 * <p>⚠️ {@code order} 是 SQL 保留字：@TableName 必须写成 {@code "`order`"}
 * （带反引号），否则 MyBatis-Plus 生成的 {@code FROM order} 直接语法错误。
 */
@Getter
@Setter
@TableName("`order`")
public class Order extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 订单号（展示 + 微信商户订单号），全局唯一 */
    private String orderNo;

    /** 下单用户 user.id */
    private Long userId;

    /** 活动 event.id（订单仅属单活动） */
    private Long eventId;

    private Long totalAmount;
    private Long discountAmount;
    private Long payAmount;
    private Long paidAmount;
    private Long refundedAmount;

    /** 票券总数量 */
    private Integer itemCount;

    /** 已出票数量 */
    private Integer ticketCount;

    /** 状态：PENDING_PAY / PAID / CLOSED / REFUND_APPLYING / REFUNDED / COMPLETED */
    private String status;

    /** 支付方式：WXPAY */
    private String payType;

    private LocalDateTime payTime;
    private LocalDateTime expireTime;
    private LocalDateTime closeTime;
    private String closeReason;
    private LocalDateTime finishTime;

    private String contactName;
    private String contactPhoneMask;
    private String userRemark;
    private String adminRemark;

    /** 来源：MINIAPP */
    private String source;

    // ==================== 状态常量 ====================

    public static final String STATUS_PENDING_PAY = "PENDING_PAY";
    public static final String STATUS_PAID = "PAID";
    public static final String STATUS_CLOSED = "CLOSED";
    public static final String STATUS_REFUND_APPLYING = "REFUND_APPLYING";
    public static final String STATUS_REFUNDED = "REFUNDED";
    public static final String STATUS_COMPLETED = "COMPLETED";
}
