package com.manzhan.domain.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 订单明细（表 {@code order_item}，写入方：C 端；管理端只读）。
 */
@Getter
@Setter
@TableName("order_item")
public class OrderItem extends BaseEntity {

    private static final long serialVersionUID = 1L;

    private Long orderId;
    private String orderNo;
    private Long userId;
    private Long eventId;
    private Long sessionId;
    private Long ticketTypeId;
    private String ticketTypeName;
    private String sessionName;
    private String ticketCategory;
    private Long unitPrice;
    private Integer quantity;
    private Long totalAmount;
    private Integer ticketCount;
    private Integer refundQuantity;
    private Integer entryLimitSnapshot;
}
