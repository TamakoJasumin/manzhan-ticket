package com.manzhan.domain.event.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 活动场次 / 日期（表 {@code event_session}，唯一写入方：管理端）。
 */
@Getter
@Setter
@TableName("event_session")
public class EventSession extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 所属活动 event.id */
    private Long eventId;

    /** 场次名称（如 8月15日 上午场） */
    private String sessionName;

    /** 场次日期（按天购票核心字段） */
    private LocalDate sessionDate;

    /** 场次开始时间（可空；跨天允许） */
    private LocalDateTime startTime;

    /** 场次结束时间 */
    private LocalDateTime endTime;

    /** 容量上限（可空 = 未配置，报表显示「待配置」） */
    private Integer capacity;

    /** 检票规则：DATE_MATCH / TIME_WINDOW / ANY_TIME */
    private String checkinRule;

    /** 允许开始检票时间（TIME_WINDOW 生效） */
    private LocalDateTime checkinStartTime;

    /** 检票截止时间 */
    private LocalDateTime checkinEndTime;

    /** 本场次默认入场次数上限（票种未单独配置时取此值） */
    private Integer entryLimitDefault;

    /** 状态：ENABLED / DISABLED */
    private String status;

    /** 排序 */
    private Integer sort;

    // ==================== 常量 ====================

    public static final String STATUS_ENABLED = "ENABLED";
    public static final String RULE_DATE_MATCH = "DATE_MATCH";
    public static final String RULE_TIME_WINDOW = "TIME_WINDOW";
    public static final String RULE_ANY_TIME = "ANY_TIME";
}
