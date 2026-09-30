package com.manzhan.domain.event.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 票种（表 {@code ticket_type}，唯一写入方：管理端；库存字段只能由
 * {@code TicketTypeService#stockAdjust} 与订单链路的 StockService 修改）。
 */
@Getter
@Setter
@TableName("ticket_type")
public class TicketType extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 所属活动 event.id */
    private Long eventId;

    /** 绑定场次 event_session.id；NULL = 通用票 */
    private Long sessionId;

    /** 场次绑定类型：EVENT_WIDE 全场通用 / SINGLE_SESSION 单场次 */
    private String sessionBindType;

    /** 票种名称（活动内唯一） */
    private String name;

    /** 票种类别：NORMAL / VIP（媒体/嘉宾走 pass 通道，2026-09-29 裁决） */
    private String ticketCategory;

    /** 单价，单位「分」 */
    private Long price;

    /** 划线原价，单位「分」；NULL 不展示 */
    private Long originalPrice;

    /** 价格说明（如 含周边礼包） */
    private String priceDesc;

    /** 总库存 */
    private Integer totalStock;

    /** 已售库存（支付成功后累加） */
    private Integer soldStock;

    /** 锁定库存（下单未支付期间占用） */
    private Integer lockedStock;

    /** 可售库存 = total - sold - locked，不得为负 */
    private Integer availableStock;

    /** 入场次数上限：普通票 = 1，VIP 票 = N */
    private Integer entryLimit;

    /** 开售时间，NULL = 立即开售 */
    private LocalDateTime saleStartTime;

    /** 停售时间，NULL = 不限 */
    private LocalDateTime saleEndTime;

    /** 每单上限（默认 6） */
    private Integer limitPerOrder;

    /** 每身份证累计上限（默认 1，一证一票） */
    private Integer limitPerIdcard;

    /** 每账号累计上限，NULL = 不限 */
    private Integer limitPerUser;

    /** 限购累计口径：PER_EVENT / PER_SESSION / PER_TICKET_TYPE */
    private String limitScope;

    /** 退款成功后是否回滚库存 */
    private Boolean refundRollbackStock;

    /** 票种详情说明 */
    private String description;

    /** 购票须知 */
    private String purchaseNotice;

    /** C 端票种标签展示顺序 */
    private Integer sort;

    /** 状态：DRAFT / ON_SALE / OFF_SHELF / SOLD_OUT */
    private String status;

    // ==================== 状态常量 ====================

    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_ON_SALE = "ON_SALE";
    public static final String STATUS_OFF_SHELF = "OFF_SHELF";
    public static final String STATUS_SOLD_OUT = "SOLD_OUT";

    public static final String BIND_EVENT_WIDE = "EVENT_WIDE";
    public static final String BIND_SINGLE_SESSION = "SINGLE_SESSION";

    public static final String CATEGORY_NORMAL = "NORMAL";
    public static final String CATEGORY_VIP = "VIP";

    public static final String SCOPE_PER_EVENT = "PER_EVENT";
    public static final String SCOPE_PER_SESSION = "PER_SESSION";
    public static final String SCOPE_PER_TICKET_TYPE = "PER_TICKET_TYPE";
}
