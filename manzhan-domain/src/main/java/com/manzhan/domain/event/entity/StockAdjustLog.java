package com.manzhan.domain.event.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 库存调整流水（表 {@code stock_adjust_log}）。
 *
 * <p><b>仅追加、不可删除、不可修改</b>（ADM-D03），因此不继承 BaseEntity
 * （无 updated_at / version / deleted），与 schema.sql 一致。
 * 前后值三组库存快照 + changeValue（正增负减）供报表聚合。
 */
@Getter
@Setter
@TableName("stock_adjust_log")
public class StockAdjustLog implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 主键：雪花 ID */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 票种 ticket_type.id */
    private Long ticketTypeId;

    /** 票种名快照 */
    private String ticketTypeName;

    /** 活动 event.id（冗余，便于按活动统计） */
    private Long eventId;

    /** 场次 event_session.id */
    private Long sessionId;

    /** 调整类型：INCREASE / DECREASE / SET / LOCK / UNLOCK / SELL / ROLLBACK */
    private String adjustType;

    /** 变更来源：MANUAL / ORDER / PAY / CANCEL / REFUND / SYSTEM */
    private String source;

    private Integer beforeTotalStock;
    private Integer afterTotalStock;
    private Integer beforeLockedStock;
    private Integer afterLockedStock;
    private Integer beforeAvailableStock;
    private Integer afterAvailableStock;

    /** 变化量（正增负减） */
    private Integer changeValue;

    /** 调整原因（手动调整必填） */
    private String reason;

    /** 关联订单 order.id（下单 / 支付 / 退款场景） */
    private Long relatedOrderId;

    /** 操作人 admin_user.id（系统来源为空） */
    private Long operatorId;

    /** 操作人姓名快照 */
    private String operatorName;

    /** 操作时间 */
    private LocalDateTime operateTime;

    /** 落库时间 */
    private LocalDateTime createdAt;

    // ==================== 常量 ====================

    public static final String TYPE_INCREASE = "INCREASE";
    public static final String TYPE_DECREASE = "DECREASE";
    public static final String TYPE_SET = "SET";
    public static final String TYPE_LOCK = "LOCK";
    public static final String TYPE_UNLOCK = "UNLOCK";
    public static final String TYPE_SELL = "SELL";
    public static final String TYPE_ROLLBACK = "ROLLBACK";
    public static final String SOURCE_MANUAL = "MANUAL";
    public static final String SOURCE_ORDER = "ORDER";
    public static final String SOURCE_PAY = "PAY";
    public static final String SOURCE_CANCEL = "CANCEL";
    public static final String SOURCE_REFUND = "REFUND";
    public static final String SOURCE_SYSTEM = "SYSTEM";
}
