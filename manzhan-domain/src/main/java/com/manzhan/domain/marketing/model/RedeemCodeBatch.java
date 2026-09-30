package com.manzhan.domain.marketing.model;

import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 兑换码批次聚合视图（MKT-06）。
 *
 * <p>{@code redeem_code} 是「一码一行」，批次维度由服务层 {@code GROUP BY batch_no}
 * 聚合后映射到本对象返回，避免为一个列表接口再建一张批次表。
 */
@Getter
@Setter
public class RedeemCodeBatch implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 批次号 */
    private String batchNo;

    /** 批次名称 */
    private String batchName;

    /** 关联优惠券模板 coupon.id */
    private Long couponId;

    /** 券名称快照 */
    private String couponName;

    /** 生成总量 */
    private Long totalCount;

    /** 已使用数量 */
    private Long usedCount;

    /** 未使用数量 */
    private Long unusedCount;

    /** 已作废数量 */
    private Long voidedCount;

    /** 最早生成时间 */
    private LocalDateTime createdAt;

    /** 有效期开始 */
    private LocalDateTime validStartTime;

    /** 有效期结束 */
    private LocalDateTime validEndTime;
}
