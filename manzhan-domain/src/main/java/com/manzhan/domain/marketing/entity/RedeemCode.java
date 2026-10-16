package com.manzhan.domain.marketing.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 兑换码（表 {@code redeem_code}，V11 迁移新建；MKT-06 ~ MKT-09，ADM-K03/K04）。
 *
 * <p><b>一表承载「批次 + 码」的取舍</b>：契约 MKT-06 要的是批次列表，
 * MKT-07/08/09 操作的是码。ARCHITECTURE.md（数据模型篇） 未给字段级定义，本表采用
 * 「每张码一行 + 批次字段冗余」：
 * <ul>
 *   <li>优点：码的查询 / 导出 / 作废全部单表完成，无需 join，导出量大时也不放大；</li>
 *   <li>代价：{@code batchName} 等批次字段在每行重复（写多读少场景可接受）；</li>
 *   <li>批次列表由服务层 {@code GROUP BY batch_no} 聚合得出。</li>
 * </ul>
 *
 * <p><b>码值不可猜</b>：{@code code} 由业务层用 {@link java.security.SecureRandom} 生成，
 * uk_redeem_code 兜底唯一。
 */
@Getter
@Setter
@TableName("redeem_code")
public class RedeemCode extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 批次号（RC + 时间戳 + 随机） */
    private String batchNo;

    /** 批次名称 */
    private String batchName;

    /** 兑换码（安全随机，不可猜测） */
    private String code;

    /** 关联优惠券模板 coupon.id */
    private Long couponId;

    /** 券名称快照 */
    private String couponName;

    /** 状态：UNUSED / USED / VOIDED */
    private String status;

    /** 使用人 user.id */
    private Long usedUserId;

    private LocalDateTime usedTime;

    /** 使用订单 order.id */
    private Long orderId;

    private LocalDateTime validStartTime;
    private LocalDateTime validEndTime;

    /** 生成 / 作废操作人 admin_user.id */
    private Long operatorId;

    private String remark;

    // ==================== 常量 ====================

    public static final String STATUS_UNUSED = "UNUSED";
    public static final String STATUS_USED = "USED";
    public static final String STATUS_VOIDED = "VOIDED";
}
