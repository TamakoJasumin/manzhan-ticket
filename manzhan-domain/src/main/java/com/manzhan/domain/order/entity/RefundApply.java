package com.manzhan.domain.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 退款申请（表 {@code refund_apply}，唯一写入方：管理端审批链 + C 端提交）。
 *
 * <p>七值状态机：APPLIED → FIRST_APPROVED → APPROVED → REFUNDING → REFUNDED；
 * 任一审批环节可 REJECTED；REFUNDING 失败 → FAILED（可重试回 REFUNDING，或财务降级 REJECTED）。
 */
@Getter
@Setter
@TableName("refund_apply")
public class RefundApply extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 退款单号，全局唯一 */
    private String refundNo;

    private Long orderId;
    private String orderNo;
    private Long userId;
    private Long eventId;

    /** 申请退款金额（分） */
    private Long applyAmount;

    /** 实际退款金额（分），复核时确定 */
    private Long actualAmount;

    /** 原因类型：CHANGE_PLAN / BUY_MISTAKE / EVENT_CHANGE / DUPLICATE / OTHER */
    private String reasonType;

    /** 申请原因（用户填写） */
    private String reason;

    private String evidenceUrls;

    /**
     * 本次退款涉及的票券 id 数组（JSON，部分退款范围）。
     *
     * <p>2026-10-15（审查修复 P0-2）新增：提交时按 ticketIds 精确选票，
     * 此前该范围只存在于请求里、不落库，导致执行时只能按订单全量作废
     * （退 1 张废整单）。NULL = 历史数据，按订单全量兜底。
     */
    private String ticketIds;

    /** 状态（七值，见类注释） */
    private String status;

    private Long firstReviewerId;
    private LocalDateTime firstReviewTime;
    private String firstReviewOpinion;

    private Long finalReviewerId;
    private LocalDateTime finalReviewTime;
    private String finalReviewOpinion;

    private String outRefundNo;
    private String wxRefundId;
    private String wxRefundStatus;
    private LocalDateTime refundTime;
    private String failReason;
    private Integer retryCount;

    /** 是否已回滚库存 */
    private Boolean stockRollback;

    private String remark;

    // ==================== 状态常量 ====================

    public static final String STATUS_APPLIED = "APPLIED";
    public static final String STATUS_FIRST_APPROVED = "FIRST_APPROVED";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REFUNDING = "REFUNDING";
    public static final String STATUS_REFUNDED = "REFUNDED";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_REJECTED = "REJECTED";
}
