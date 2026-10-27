package com.manzhan.domain.field.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 现场入口 / 区域（表 {@code field_area}）。
 *
 * <p><b>为什么先建这张表</b>：现场事件要能说清「在哪个口发生的」，限流（B2）也要
 * 按入口下发指令。没有主数据时只能让人手填字符串 —— 那样「A1 口」和「A1入口」
 * 会变成两个地方，统计与限流目标都无从收敛。
 *
 * <p>首期允许为空（`area_id` 可空，工单退化为「全场」），不阻断 B1 上线；
 * B2 之前必须补齐。
 */
@Getter
@Setter
@TableName("field_area")
public class FieldArea extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 入口 */
    public static final String TYPE_ENTRANCE = "ENTRANCE";
    /** 区域（如 A 馆、舞台区） */
    public static final String TYPE_AREA = "AREA";

    public static final String STATUS_ENABLED = "ENABLED";
    public static final String STATUS_DISABLED = "DISABLED";

    private Long eventId;

    /** 活动内唯一编码，如 {@code A1} / {@code EAST_GATE} */
    private String code;

    private String name;

    /** {@link #TYPE_ENTRANCE} / {@link #TYPE_AREA} */
    private String type;

    /** 上级区域，0 = 根（自引用，不建物理外键） */
    private Long parentId;

    private Integer sort;

    private String status;
}
