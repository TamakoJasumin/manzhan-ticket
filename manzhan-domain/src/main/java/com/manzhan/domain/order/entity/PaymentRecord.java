package com.manzhan.domain.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 支付流水（表 {@code payment_record}，写入方：C 端 / 支付回调；管理端只读）。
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
}
