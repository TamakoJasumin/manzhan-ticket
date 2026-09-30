package com.manzhan.domain.marketing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 优惠券发放记录（表 {@code coupon_grant}，V11 迁移新建；MKT-04/05，ADM-K02）。
 *
 * <p>每一行 = 发给某个用户的一张券。
 *
 * <p><b>幂等口径</b>：契约 MKT-04 标注「定向/批量发放（幂等）」。
 * {@code grantNo} 由业务层按「发放方式 + 券 ID + 批次号 + 用户 ID」确定性拼出，
 * 配合 uk_coupon_grant_no 兜底，重复提交只会被识别为「已发放」并跳过，绝不重复发券。
 */
@Getter
@Setter
@TableName("coupon_grant")
public class CouponGrant extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 发放流水号（幂等键） */
    private String grantNo;

    /** 优惠券模板 coupon.id */
    private Long couponId;

    /** 券名称快照（模板改名后仍可追溯） */
    private String couponName;

    /** 领取用户 user.id */
    private Long userId;

    /** 批量发放批次号（定向发放为空） */
    private String batchNo;

    /** 发放方式：TARGETED / BATCH / REDEEM */
    private String grantType;

    /** 本张券的优惠额度快照（分） */
    private Integer grantAmount;

    /** 状态：UNUSED / USED / VOIDED / EXPIRED */
    private String status;

    private LocalDateTime grantTime;
    private LocalDateTime usedTime;

    /** 核销该券的订单 order.id */
    private Long orderId;

    /** 实际抵扣金额（分） */
    private Integer usedAmount;

    /** 发放操作人 admin_user.id */
    private Long operatorId;

    private String remark;

    // ==================== 常量 ====================

    public static final String STATUS_UNUSED = "UNUSED";
    public static final String STATUS_USED = "USED";
    public static final String STATUS_VOIDED = "VOIDED";
    public static final String STATUS_EXPIRED = "EXPIRED";

    public static final String GRANT_TARGETED = "TARGETED";
    public static final String GRANT_BATCH = "BATCH";
    public static final String GRANT_REDEEM = "REDEEM";
}
