package com.manzhan.domain.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 支付流水（表 {@code payment_record}，写入方：C 端 / 支付回调；管理端只读）。
 *
 * <p><b>{@code transactionId} 是支付回调的幂等去重键</b>：
 * {@code uk_payment_transaction_id} 唯一索引保证「同一笔微信交易只落一条流水」，
 * 是「微信至少一次投递」语义下不重复出票的最终保障（Redis 锁只做性能优化）。
 */
@Getter
@Setter
@TableName("payment_record")
public class PaymentRecord extends BaseEntity {

    private static final long serialVersionUID = 1L;

    private Long orderId;
    private String orderNo;
    private Long userId;
    private String outTradeNo;
    private String transactionId;
    private Long amount;
    private String payType;
    private String status;
    private String tradeState;
    private String openid;
    private String bankType;
    private String notifyId;
    private String callbackContent;
    private LocalDateTime callbackTime;

    // ==================== 状态常量（schema.sql 列注释口径） ====================

    /** 待支付 */
    public static final String STATUS_PENDING = "PENDING";

    /** 支付成功（幂等判定依据） */
    public static final String STATUS_SUCCESS = "SUCCESS";

    /** 支付失败 */
    public static final String STATUS_FAIL = "FAIL";

    /** 已关闭（超时关单） */
    public static final String STATUS_CLOSED = "CLOSED";

    /** 部分退款 */
    public static final String STATUS_PARTIAL_REFUND = "PARTIAL_REFUND";

    /** 已全额退款 */
    public static final String STATUS_REFUNDED = "REFUNDED";

    /** 支付方式：微信支付 */
    public static final String PAY_TYPE_WXPAY = "WXPAY";
}
