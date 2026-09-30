package com.manzhan.domain.message.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 留言举报（表 {@code message_report}，V1 已建表；MSG-07/08，ADM-I04）。
 *
 * <p><b>举报粒度</b>：一人对一个留言只能举报一次（唯一键
 * {@code uk_message_report_user(message_id, reporter_user_id, deleted)}），
 * 因此「同一留言的举报数」= 该 {@code message_id} 下的记录条数，
 * 这也是 MSG-07「按举报量排序」的聚合口径。
 *
 * <p><b>处置</b>：MSG-08 对单条举报记录做终态推进（PENDING → ACCEPTED / IGNORED），
 * 并可能联动「隐藏留言」或「封禁留言作者」。处置意见必填，且写入处置人快照与时间，
 * 保证事后可追溯谁在何时处理了哪条举报。
 */
@Getter
@Setter
@TableName("message_report")
public class MessageReport extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 被举报留言 message.id */
    private Long messageId;

    /** 活动 event.id（冗余） */
    private Long eventId;

    /** 举报人 user.id */
    private Long reporterUserId;

    /** 举报原因类型：TRADE / AD / ABUSE / PORN / FRAUD / OTHER */
    private String reasonType;

    /** 补充说明 */
    private String reason;

    /** 举报凭证图片数组（JSON 字符串） */
    private String images;

    /** 处理状态：PENDING 待处理 / ACCEPTED 已处置 / IGNORED 已忽略 */
    private String status;

    /** 处理人 admin_user.id */
    private Long handlerId;

    /** 处理人姓名快照 */
    private String handlerName;

    /** 处理时间 */
    private LocalDateTime handleTime;

    /** 处理意见（处置动作说明） */
    private String handleOpinion;

    // ==================== 常量 ====================

    /** 待处理（唯一可处置的状态） */
    public static final String STATUS_PENDING = "PENDING";

    /** 已处置（MSG-08 HIDE / BAN 后置本状态） */
    public static final String STATUS_ACCEPTED = "ACCEPTED";

    /** 已忽略（MSG-08 IGNORE 后置本状态） */
    public static final String STATUS_IGNORED = "IGNORED";

    /** MSG-08 处置动作：仅标记忽略，留言保持可见 */
    public static final String ACTION_IGNORE = "IGNORE";

    /** MSG-08 处置动作：隐藏被举报留言 */
    public static final String ACTION_HIDE = "HIDE";

    /** MSG-08 处置动作：封禁留言作者（并连带隐藏该违规留言） */
    public static final String ACTION_BAN = "BAN";

    public static final String REASON_TRADE = "TRADE";
    public static final String REASON_AD = "AD";
    public static final String REASON_ABUSE = "ABUSE";
    public static final String REASON_PORN = "PORN";
    public static final String REASON_FRAUD = "FRAUD";
    public static final String REASON_OTHER = "OTHER";

    /** 是否仍处于待处置（终态判定：非 PENDING 即不可重复处置，错误码 {@code 40815}）。 */
    public boolean isPending() {
        return STATUS_PENDING.equals(this.status);
    }
}
