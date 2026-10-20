package com.manzhan.domain.ticket.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 电子通行证（表 {@code pass}）。
 *
 * <p><b>三条硬约束（架构师交接口径，写错必返工）</b>：
 * <ol>
 *   <li><b>{@code type} 八值</b>：{@link #TYPE_COSER_FREE} / {@link #TYPE_OFFICIAL_PHOTOGRAPHER} /
 *       {@link #TYPE_STAFF} / {@link #TYPE_VOLUNTEER} / {@link #TYPE_EXHIBITOR} /
 *       {@link #TYPE_PARTNER} / {@link #TYPE_GUEST} / {@link #TYPE_PRESS}。
 *       <b>八类持证人一律免门票</b>（BR-PASS-009 / §10.1 第 38 项 {@code pass.exempt_ticket=true}）。
 *       ⚠️ 与 {@link PassApply#getPassType()} 区分：<b>本表 8 值</b>，
 *       但 {@code pass_apply.pass_type} <b>只接受 3 值</b>（见 {@link PassApply}）。</li>
 *   <li><b>{@code status} 独立三值</b>：{@link #STATUS_UNUSED} / {@link #STATUS_EXPIRED} /
 *       {@link #STATUS_VOIDED}。<b>不复用</b> {@code ticket.status} 的六值 ——
 *       通行证<b>不可转让</b>（无 TRANSFERRING / TRANSFERRED，BR-PASS-010），
 *       且<b>核验不改状态</b>（只累加 {@code verifyCount}），因此<b>无 USED 态</b>。</li>
 *   <li><b>有效期恒取所属活动</b>：{@code pass.event_id} 为 NOT NULL，
 *       故 {@code validEnd} 恒 = {@code event.end_time}；不存在「未绑定活动的通行证」，
 *       参数 {@code pass.expire_days} 已废除（§10.1 第 36 项）。</li>
 * </ol>
 *
 * <p><b>免票与入场语义</b>：入场凭证是<b>实体通行证</b>（线下发放，对应 {@code physicalPassNo}），
 * 电子通行证只承担「人证一致性核验」职责，因此本表<b>不需要</b> {@code entryLimit} /
 * {@code usedCount} 字段，多人多次入场由线下实体证管理（§10.2 D-04）。
 */
@Getter
@Setter
@TableName("pass")
public class Pass extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 通行证编号（展示），全局唯一 */
    private String passNo;

    /** 持有人 user.id */
    private Long userId;

    /** 通行证类型（七值，见类注释第 1 条） */
    private String type;

    /** 绑定活动 event.id（NOT NULL：有效期恒取活动结束时间） */
    private Long eventId;

    /** 来源申请 pass_apply.id（主办方直接发放的通行证为 null） */
    private Long passApplyId;

    /**
     * 来源（V7 新增列，BR-PASS-012）：{@link #SOURCE_APPLY} / {@link #SOURCE_SIGNUP} / {@link #SOURCE_ADMIN}。
     *
     * <p><b>为什么需要</b>：报名联动发证（审核通过 / 签到成功）不产生 {@code pass_apply} 行，
     * 若只看 {@code pass_apply_id} 是否为空，无法区分「报名发的」与「主办方直发的」。
     */
    private String source;

    /**
     * 来源报名记录 {@code signup_record.id}（V7 新增列）。
     *
     * <p><b>同时是报名发证的幂等键</b>：{@code uk_pass_source_signup} 保证同一条报名记录
     * 无论被并发审核、批量审核还是重试多少次，都只产出一张证。
     * 非报名来源的证该列为 null（唯一索引允许多个 NULL）。
     */
    private Long sourceSignupRecordId;

    /** 绑定实名 realname.id（实名前置，BR-PASS-001） */
    private Long realnameId;

    /** 持证人姓名脱敏快照（张*） */
    private String realnameMask;

    /** 所属机构 / 社团 */
    private String orgName;

    /** 实体通行证编号（线下实物证件编号，仅实体证持有人有值） */
    private String physicalPassNo;

    /** 有效期开始（一般 = event.start_time） */
    private LocalDateTime validStart;

    /** 有效期结束（恒 = event.end_time） */
    private LocalDateTime validEnd;

    /** 累计核验次数（按天多次核验场景；核验不改 status） */
    private Integer verifyCount;

    /** 首次核验时间 */
    private LocalDateTime firstVerifyTime;

    /** 最近核验时间 */
    private LocalDateTime lastVerifyTime;

    /** 最近核验人 admin_user.id */
    private Long lastVerifyAdminId;

    /** 二维码签名串（Base64Url(payload) + "." + HMAC-SHA256，见契约附录 8.2） */
    private String qrToken;

    /** 二维码版本号（补发时 +1，旧码立即失效） */
    private Integer qrVersion;

    /** 状态（独立三值：UNUSED / EXPIRED / VOIDED，见类注释第 2 条） */
    private String status;

    /** 吊销原因（吊销时 status = VOIDED） */
    private String revokeReason;

    /** 备注 */
    private String remark;

    // ==================== type 八值常量（BR-PASS-001；V2 新增 VOLUNTEER） ====================

    /** COSER 自由行（可自助申请） */
    public static final String TYPE_COSER_FREE = "COSER_FREE";

    /** 官方摄影师（可自助申请） */
    public static final String TYPE_OFFICIAL_PHOTOGRAPHER = "OFFICIAL_PHOTOGRAPHER";

    /** 工作人员（由主办方直接发放；志愿者已于 V2 拆分为 {@link #TYPE_VOLUNTEER}） */
    public static final String TYPE_STAFF = "STAFF";

    /**
     * 志愿者（V2 自 STAFF 拆分，BR-VOL-00x）。
     *
     * <p>走 C 端档案页逐届申证（pass_apply 审核 → 发单届 pass），
     * 与「专属资格」标识联动；档案见 {@code volunteer_profile}。
     */
    public static final String TYPE_VOLUNTEER = "VOLUNTEER";

    /** 摊位摊主与参展商（由主办方直接发放） */
    public static final String TYPE_EXHIBITOR = "EXHIBITOR";

    /** 合作伙伴（由主办方直接发放） */
    public static final String TYPE_PARTNER = "PARTNER";

    /** 嘉宾（由主办方直接发放） */
    public static final String TYPE_GUEST = "GUEST";

    /** 媒体（由主办方直接发放） */
    public static final String TYPE_PRESS = "PRESS";

    /**
     * 八值白名单（顺序与契约一致）。
     *
     * <p>用于管理端发放 / 审核时的入参校验；<b>不等于</b>「需要人工审核的申证类型」
     * （后者见 {@link PassApply#APPLYABLE_TYPES}，2026-10-20 起仅 {@code VOLUNTEER} 1 值）。
     */
    public static final java.util.List<String> ALL_TYPES = java.util.List.of(
            TYPE_COSER_FREE, TYPE_OFFICIAL_PHOTOGRAPHER, TYPE_STAFF, TYPE_VOLUNTEER,
            TYPE_EXHIBITOR, TYPE_PARTNER, TYPE_GUEST, TYPE_PRESS);

    // ==================== source 三值常量（V7 新增，BR-PASS-012） ====================

    /** C 端申证（pass_apply 审核通过后发证，{@code pass_apply_id} 有值） */
    public static final String SOURCE_APPLY = "APPLY";

    /** 报名联动（报名审核通过 / 现场签到成功时发证，{@code source_signup_record_id} 有值） */
    public static final String SOURCE_SIGNUP = "SIGNUP";

    /** 主办方直发（管理端录入/导入，两个来源列均为空） */
    public static final String SOURCE_ADMIN = "ADMIN";

    /** 来源白名单（三值）。 */
    public static final java.util.List<String> ALL_SOURCES = java.util.List.of(
            SOURCE_APPLY, SOURCE_SIGNUP, SOURCE_ADMIN);

    // ==================== status 独立三值常量 ====================

    /** 待使用（唯一「有效」态；核验后仍停留此态） */
    public static final String STATUS_UNUSED = "UNUSED";

    /** 已失效（有效期届满的自然失效） */
    public static final String STATUS_EXPIRED = "EXPIRED";

    /** 已作废（管理端吊销 / 发现转借冒用） */
    public static final String STATUS_VOIDED = "VOIDED";

    /**
     * 状态白名单（三值）。
     *
     * <p><b>刻意不含 USED / TRANSFERRING / TRANSFERRED</b>：通行证不可转让（BR-PASS-010）、
     * 核验只认身份不改状态，故不存在这三个态。
     */
    public static final java.util.List<String> ALL_STATUSES = java.util.List.of(
            STATUS_UNUSED, STATUS_EXPIRED, STATUS_VOIDED);

    /** 是否为合法的八值类型。 */
    public static boolean validType(String type) {
        return type != null && ALL_TYPES.contains(type);
    }

    /** 是否为合法的三值状态。 */
    public static boolean validStatus(String status) {
        return status != null && ALL_STATUSES.contains(status);
    }
}