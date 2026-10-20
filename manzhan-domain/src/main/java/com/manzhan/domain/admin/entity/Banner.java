package com.manzhan.domain.admin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 首页推广位（表 {@code banner}，schema.sql 已存在；CMS-01 ~ CMS-05，ADM-C06 / ADM-L01）。
 *
 * <p>字段与 manzhan-common/src/main/resources/db/migration/V1__baseline.sql 中 {@code banner} 的 DDL 严格一一对应。
 * 与 {@link CmsConfig} 同放在 admin 域：两者都是「唯一写入方为管理端」的内容配置。
 */
@Getter
@Setter
@TableName("banner")
public class Banner extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 标题（后台标识 + 无障碍文案） */
    private String title;

    /** 图片地址 */
    private String imageUrl;

    /**
     * 展示位置。⚠️ 2026-10-20（V6）起取值域收敛为仅 {@code HOME_TOP}：
     * {@code EVENT_DETAIL} 已由 {@code event_image} 详情图集接管、
     * {@code SIGNUP_TOP} 历史无消费方，字典枚举已同步移除。
     */
    private String position;

    /** 跳转类型：EVENT / URL / PAGE / NONE */
    private String jumpType;

    /** 跳转目标（活动 ID / 外链 URL / 页面路径） */
    private String jumpValue;

    /** 关联活动 event.id（jump_type = EVENT 时冗余，便于统计） */
    private Long eventId;

    /** 生效开始时间 */
    private LocalDateTime startTime;

    /** 生效结束时间 */
    private LocalDateTime endTime;

    /** 轮播顺序 */
    private Integer sort;

    /** 状态：ONLINE 已上线 / OFFLINE 已下线 */
    private String status;

    // ==================== 常量 ====================

    public static final String STATUS_ONLINE = "ONLINE";
    public static final String STATUS_OFFLINE = "OFFLINE";

    public static final String POSITION_HOME_TOP = "HOME_TOP";
    // POSITION_EVENT_DETAIL / POSITION_SIGNUP_TOP 已随 V6（2026-10-20）移除：
    // 无任何引用方且值域收敛为 HOME_TOP，留死常量会诱导后来者把字典枚举补回去
    // （详情见 docs/ALIGN-NOTES-2026-10-20.md §4.5 与 V6__banner_home_top.sql 头注）。

    public static final String JUMP_NONE = "NONE";
    public static final String JUMP_EVENT = "EVENT";
    public static final String JUMP_URL = "URL";
    public static final String JUMP_PAGE = "PAGE";
}
