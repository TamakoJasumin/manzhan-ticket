package com.manzhan.domain.ticket.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 核销撤销申请（表 {@code verify_revoke_apply}）。
 *
 * <p><b>背景</b>：BR-VER-011 明确核销员（VERIFIER）不持有 {@code adm:verify:revoke} ——
 * 撤销权限仅 SUPER_ADMIN / OPERATOR。但现场误扫（扫错别人的码、重复扫）<b>必须当场可处理</b>，
 * 否则核销员只能干等。本表承载「A + 轻量申请通道」的申请侧：
 * 核销员发起，超管/运营审批后由 {@link VerifyService#revoke} 实际执行撤销。
 *
 * <p><b>★ 三态而非 pass_apply 的四态</b>：
 * {@link #AUDIT_PENDING} / {@link #AUDIT_APPROVED} / {@link #AUDIT_REJECTED}。
 * 刻意<b>没有</b> {@code RETURNED} —— 撤销申请不存在「退回重提」语义：
 * 核销记录始终在核销员自己的可见列表里，驳回后重新发起（新建 PENDING 行）即可。
 * 这正是本表与 {@link PassApply} 的行为分野。
 *
 * <p><b>★ 为什么没有唯一索引</b>（与 pass_apply 的 {@code uk_pass_apply} 相反）：
 * pass_apply 允许用唯一键幂等，前提是「一次审核产出一个 pass、终态不可重入」；
 * 而撤销申请<b>允许反复申请 → 驳回 → 再申请</b>，若给
 * {@code (verify_record_id, deleted, audit_status)} 加唯一键，
 * 同一条记录第二次 PENDING 会撞键。
 * 唯一性由 {@code VerifyRevokeApplyService} 在事务内查重保证，
 * 数据库侧只保留 {@code uk_vra_apply_no}（单号）这一条真实唯一约束。
 *
 * <p>审批通过时 Service 复用 {@link VerifyService#revoke}，不重写校验链
 * （40506/40507/40508、Redisson 同票锁、{@code used_count} 回退、USED→UNUSED）。
 */
@Getter
@Setter
@TableName("verify_revoke_apply")
public class VerifyRevokeApply extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 申请单号，全局唯一（VR + yyyyMMdd + 10 位随机大写十六进制） */
    private String applyNo;

    /** 目标核销记录 verify_record.id */
    private Long verifyRecordId;

    /** 票券码快照（现场口头核对用，避免审批人再查一次票） */
    private String ticketNo;

    /** 票券 ticket.id（冗余，便于按票聚合查询） */
    private Long ticketId;

    /** 活动 event.id */
    private Long eventId;

    /** 核销场次 event_session.id（可空：通用票无场次绑定） */
    private Long sessionId;

    /** 发起人 admin_user.id（核销员） */
    private Long applicantId;

    /** 发起人姓名快照 */
    private String applicantName;

    /** 申请原因（必填，现场必须说明为何要撤） */
    private String reason;

    /** 发起 IP */
    private String applyIp;

    /** 审核状态：PENDING 待审 / APPROVED 已批准(已执行撤销) / REJECTED 已驳回 */
    private String auditStatus;

    /** 审核人 admin_user.id */
    private Long auditorId;

    /** 审核人姓名快照 */
    private String auditorName;

    /** 审核时间 */
    private LocalDateTime auditTime;

    /** 审核意见（REJECTED 必填） */
    private String auditOpinion;

    /** 实际执行撤销的时间（APPROVED 时回填） */
    private LocalDateTime revokeTime;

    // ==================== audit_status 三值常量 ====================

    /** 待审（核销员发起后的初始态，也是唯一可被审核的态） */
    public static final String AUDIT_PENDING = "PENDING";

    /** 已批准（审批通过，撤销已由 VerifyService.revoke 执行） */
    public static final String AUDIT_APPROVED = "APPROVED";

    /** 已驳回（终态；重新发起须新建 PENDING 行） */
    public static final String AUDIT_REJECTED = "REJECTED";

    /** 审核状态白名单（三值）。 */
    public static final java.util.List<String> ALL_AUDIT_STATUSES = java.util.List.of(
            AUDIT_PENDING, AUDIT_APPROVED, AUDIT_REJECTED);
}
