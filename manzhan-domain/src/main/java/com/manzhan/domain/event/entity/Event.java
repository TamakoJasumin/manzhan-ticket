package com.manzhan.domain.event.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 漫展活动（表 {@code event}，唯一写入方：管理端）。
 */
@Getter
@Setter
@TableName("event")
public class Event extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 活动标题（≤128） */
    private String title;

    /** 副标题 / 一句话卖点 */
    private String subtitle;

    /** 封面图 */
    private String coverUrl;

    /** 活动类型：TICKET 售票 / SIGNUP 报名 / MIXED 售票+报名 */
    private String eventType;

    /** 活动开始时间 */
    private LocalDateTime startTime;

    /** 活动结束时间 */
    private LocalDateTime endTime;

    /** 城市 */
    private String city;

    /** 场馆名称 */
    private String venue;

    /** 详细地址 */
    private String address;

    /** 经度（详情页地图导航） */
    private BigDecimal longitude;

    /** 纬度 */
    private BigDecimal latitude;

    /** 展馆面积（如 20000㎡） */
    private String area;

    /** 活动详情富文本 HTML */
    private String detailRich;

    /** 规则提示条文案 */
    private String ruleTips;

    /** 活动级公告 */
    private String announcement;

    /** 状态：DRAFT / PENDING_REVIEW / ON_SALE / OFF_SHELF / FINISHED */
    private String status;

    /** 上架时间 */
    private LocalDateTime publishTime;

    /** 下架时间 */
    private LocalDateTime offShelfTime;

    /** 列表排序，值大者靠前 */
    private Integer sort;

    /** 浏览量（异步累加，不参与事务） */
    private Integer viewCount;

    /** 管理端内部备注 */
    private String remark;

    // ==================== 状态常量 ====================

    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_PENDING_REVIEW = "PENDING_REVIEW";
    public static final String STATUS_ON_SALE = "ON_SALE";
    public static final String STATUS_OFF_SHELF = "OFF_SHELF";
    public static final String STATUS_FINISHED = "FINISHED";

    public static final String TYPE_TICKET = "TICKET";
    public static final String TYPE_SIGNUP = "SIGNUP";
    public static final String TYPE_MIXED = "MIXED";
}
