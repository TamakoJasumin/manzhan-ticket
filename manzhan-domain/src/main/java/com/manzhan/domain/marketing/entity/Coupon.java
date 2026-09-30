package com.manzhan.domain.marketing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 优惠券模板（表 {@code coupon}，V11 迁移新建；唯一写入方：管理端）。
 *
 * <p>模板与发放实例分离：本表只描述「券长什么样」，发出去的每一张在
 * {@link CouponGrant}。金额相关字段一律 <b>单位「分」</b>；
 * 折扣券的折扣率用整数存「折 ×10」（85 = 8.5 折），不引入 DECIMAL，
 * 以免与 {@code order} / {@code ticket_type} 的金额口径分裂。
 */
@Getter
@Setter
@TableName("coupon")
public class Coupon extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 券名称 */
    private String couponName;

    /** 券类型：FULL_REDUCTION / DISCOUNT / CASH */
    private String couponType;

    /** 满减 / 现金券的优惠金额（分） */
    private Integer discountAmount;

    /** 折扣券折扣率（折 ×10） */
    private Integer discountRate;

    /** 使用门槛金额（分），0 = 无门槛 */
    private Integer minAmount;

    /** 折扣券最多可优惠金额（分） */
    private Integer maxDiscount;

    /** 计划发放总量，0 = 不限量 */
    private Integer totalCount;

    /** 已发放数量（冗余） */
    private Integer issuedCount;

    /** 已使用数量（冗余） */
    private Integer usedCount;

    /** 每人限领张数 */
    private Integer perLimit;

    /** 适用范围：ALL / EVENT / TICKET_TYPE */
    private String scopeType;

    /** 适用范围 ID 列表（逗号分隔） */
    private String scopeIds;

    private LocalDateTime validStartTime;
    private LocalDateTime validEndTime;

    /** 状态：ENABLED / DISABLED */
    private String status;

    private String remark;

    // ==================== 常量 ====================

    public static final String STATUS_ENABLED = "ENABLED";
    public static final String STATUS_DISABLED = "DISABLED";

    public static final String TYPE_FULL_REDUCTION = "FULL_REDUCTION";
    public static final String TYPE_DISCOUNT = "DISCOUNT";
    public static final String TYPE_CASH = "CASH";

    public static final String SCOPE_ALL = "ALL";
    public static final String SCOPE_EVENT = "EVENT";
    public static final String SCOPE_TICKET_TYPE = "TICKET_TYPE";
}
