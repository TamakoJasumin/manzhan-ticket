package com.manzhan.domain.ticket.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 通行证申请（表 {@code pass_apply}）。
 *
 * <p><b>★ 最易写错的一条口径（架构师交接第 2 条，V2 修订）</b>：
 * <b>{@code pass_type} 接受 3 值</b> —— {@link #PASS_TYPE_COSER_FREE} /
 * {@link #PASS_TYPE_OFFICIAL_PHOTOGRAPHER} / {@link #PASS_TYPE_VOLUNTEER}（V2 新增，BR-VOL-006）。
 * 其余 4 类（{@code STAFF} / {@code EXHIBITOR} / {@code PARTNER} / {@code GUEST} / {@code PRESS}）
 * <b>由主办方直接发放，不产生 {@code pass_apply} 记录</b>（BR-PASS-005 / BR-PASS-006）。
 * 因此：
 * <ul>
 *   <li>{@link Pass#getType()} 是<b>八值</b>；</li>
 *   <li>本表 {@code pass_type} 是<b>三值</b>；</li>
 *   <li>{@link #APPLYABLE_TYPES} 与 {@link Pass#ALL_TYPES} <b>不是同一个集合</b>。</li>
 * </ul>
 *
 * <p>{@code formData} 为 JSON 列，Java 侧以 String 承载（与 {@code SignupRecord.formData} 同口径）；
 * 材料文件走 {@code signup_material} 的同构结构（{@code material_type / file_url}）。
 *
 * <p>{@code auditStatus} 四值：PENDING / APPROVED / RETURNED / REJECTED，
 * 其中 {@code RETURNED} 允许用户重提，重提上限 {@code signup.max_resubmit = 3}（§10.1 第 19 项）。
 */
@Getter
@Setter
@TableName("pass_apply")
public class PassApply extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 申请单号，全局唯一 */
    private String applyNo;

    /** 申请人 user.id */
    private Long userId;

    /** 申请类型（<b>仅 2 值</b>，见类注释） */
    private String passType;

    /** 申请活动 event.id */
    private Long eventId;

    /** 申请实名 realname.id（实名前置） */
    private Long realnameId;

    /** 姓名脱敏快照 */
    private String realnameMask;

    /** 申请表单填写内容（JSON 文本，字段由前端表单定义） */
    private String formData;

    /** 联系电话（脱敏存储） */
    private String contactPhoneMask;

    /** 所属机构 / 社团 */
    private String orgName;

    /** 审核状态：PENDING 审核中 / APPROVED 已通过 / RETURNED 已退回 / REJECTED 未通过 */
    private String auditStatus;

    /** 审核人 admin_user.id */
    private Long auditorId;

    /** 审核人姓名快照 */
    private String auditorName;

    /** 审核时间 */
    private LocalDateTime auditTime;

    /** 审核意见（退回 / 未通过必填） */
    private String auditOpinion;

    /** 退回后可重提次数计数（每次退回 +1，上限 signup.max_resubmit = 3） */
    private Integer returnCount;

    /** 审核通过后生成的通行证 pass.id */
    private Long passId;

    // ==================== pass_type 常量 ====================

    /**
     * COSER 自由行。
     *
     * <p>⚠️ 2026-10-20 起<b>不再产生申请单</b>：资质审核前移到报名项，审核通过即发证
     * （BR-PASS-012）。常量保留是因为 {@code pass.type} 仍需要它，
     * 且历史 {@code pass_apply} 行里存着这个值。
     */
    public static final String PASS_TYPE_COSER_FREE = "COSER_FREE";

    /** 官方摄影师。同 {@link #PASS_TYPE_COSER_FREE}，已不再产生申请单。 */
    public static final String PASS_TYPE_OFFICIAL_PHOTOGRAPHER = "OFFICIAL_PHOTOGRAPHER";

    /** 志愿者（老志愿者非执勤入场；C 端档案页逐届申证，BR-VOL-006） */
    public static final String PASS_TYPE_VOLUNTEER = "VOLUNTEER";

    /**
     * {@code pass_apply} <b>当前唯一受理</b>的申请类型。
     *
     * <p><b>2026-10-20 收窄（原三值 → 单值）</b>：
     * <ul>
     *   <li>COSER / 摄影师 —— 报名审核通过自动发证，不再走申证；</li>
     *   <li>执勤志愿者 —— 现场签到后发 {@code STAFF} 证，也不走申证；</li>
     *   <li>只剩「老志愿者以观众身份入场」需要运营逐届放行。</li>
     * </ul>
     *
     * <p>⚠️ 与 {@link Pass#ALL_TYPES}（八值）严格区分：本表是「谁需要人工审核」，
     * 那张表是「有哪些证」。
     */
    public static final java.util.List<String> APPLYABLE_TYPES = java.util.List.of(
            PASS_TYPE_VOLUNTEER);

    /** 是否为当前仍受理的申证类型（见 {@link #APPLYABLE_TYPES} 的收窄说明）。 */
    public static boolean applyableType(String passType) {
        return passType != null && APPLYABLE_TYPES.contains(passType);
    }

    // ==================== audit_status 四值常量 ====================

    /** 审核中（C 端提交后的初始态，唯一由 C 端写入的值） */
    public static final String AUDIT_PENDING = "PENDING";

    /** 已通过（管理端审核，生成 pass 并回填 passId） */
    public static final String AUDIT_APPROVED = "APPROVED";

    /** 已退回（用户可重新提交，returnCount +1） */
    public static final String AUDIT_RETURNED = "RETURNED";

    /** 未通过（终态，不可重提） */
    public static final String AUDIT_REJECTED = "REJECTED";

    /** 审核状态白名单（四值）。 */
    public static final java.util.List<String> ALL_AUDIT_STATUSES = java.util.List.of(
            AUDIT_PENDING, AUDIT_APPROVED, AUDIT_RETURNED, AUDIT_REJECTED);

    /** 非终态（PENDING / RETURNED）：同活动同类型存在这些状态时不允许再次申请（BR-PASS-002）。 */
    public static final java.util.List<String> NON_FINAL_AUDIT_STATUSES = java.util.List.of(
            AUDIT_PENDING, AUDIT_RETURNED);
}