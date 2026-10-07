package com.manzhan.domain.message.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 留言（表 {@code message}，写入方：C 端发布 / 管理端审核）。
 *
 * <p>纯社区展示、禁交易内容（BR：命中拦截词 PENDING/INTERCEPT/REPLACE）；
 * 置顶同活动最多一条（is_top_flag 生成列 + uk_message_top）。
 */
@Getter
@Setter
@TableName("message")
public class Message extends BaseEntity {

    private static final long serialVersionUID = 1L;

    private Long eventId;
    private Long userId;
    private String content;

    /**
     * 图片 URL 数组（{@code images} JSON 列）。
     *
     * <p>Java 侧以 {@link String} 承载 JSON 文本，与 {@code signup_record.form_data}、
     * {@code pass_apply.form_data} 同口径 —— 统一用 String 而非 {@code List<String>}，
     * 避免为了三个 JSON 列各引一次 Jackson 序列化配置；
     * 出网时由 Controller 层的 DTO 转成 {@code array<string>}。
     */
    private String images;

    /** 是否命中拦截词 */
    private Boolean hitSensitive;

    /** 命中的拦截词（逗号分隔） */
    private String sensitiveWords;

    /** 命中策略：NONE / REPLACE / INTERCEPT / PENDING */
    private String interceptType;

    /** 状态：PENDING / VISIBLE / HIDDEN / DELETED */
    private String status;

    private Long auditorId;
    private LocalDateTime auditTime;
    private String auditOpinion;

    /** 举报次数（冗余） */
    private Integer reportCount;

    private Integer likeCount;

    /** 是否置顶（同活动最多一条） */
    private Boolean isTop;

    private String replyContent;
    private Long replyAdminId;
    private LocalDateTime replyTime;
    private String publishIp;

    // ==================== 常量 ====================

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_VISIBLE = "VISIBLE";
    public static final String STATUS_HIDDEN = "HIDDEN";
    public static final String STATUS_DELETED = "DELETED";
}
