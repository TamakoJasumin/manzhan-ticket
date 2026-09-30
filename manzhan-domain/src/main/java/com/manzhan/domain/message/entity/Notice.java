package com.manzhan.domain.message.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 公告（表 {@code notice}，V11 迁移新建；CMS-06/07，ADM-L02）。
 *
 * <p><b>为什么不放在 {@code cms_config}</b>：cms_config 是键值对型配置
 * （schema 里也为公告预留了 ANNOUNCEMENT 分组），但公告需要<b>生效时段、置顶、
 * 草稿 / 发布态、按活动投放</b>，这些是列表实体语义而非配置项语义，故单独建表。
 */
@Getter
@Setter
@TableName("notice")
public class Notice extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 公告标题 */
    private String title;

    /** 公告类型：SITE 全站公告 / HOME 首页弹窗 / EVENT 活动公告 */
    private String noticeType;

    /** 公告正文（富文本 HTML） */
    private String content;

    /** 关联活动 event.id（notice_type = EVENT 时必填） */
    private Long eventId;

    /** 生效开始时间 */
    private LocalDateTime startTime;

    /** 生效结束时间 */
    private LocalDateTime endTime;

    /** 是否置顶：0 否 / 1 是 */
    private Boolean isTop;

    /** 排序（升序） */
    private Integer sort;

    /** 状态：DRAFT 草稿 / PUBLISHED 已发布 / OFFLINE 已下线 */
    private String status;

    /** 发布时间 */
    private LocalDateTime publishTime;

    /** 发布人 admin_user.id */
    private Long publisherId;

    private String remark;

    // ==================== 常量 ====================

    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_PUBLISHED = "PUBLISHED";
    public static final String STATUS_OFFLINE = "OFFLINE";

    public static final String TYPE_SITE = "SITE";
    public static final String TYPE_HOME = "HOME";
    public static final String TYPE_EVENT = "EVENT";
}
