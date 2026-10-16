package com.manzhan.domain.ticket.model;

import com.manzhan.domain.ticket.entity.VerifyRevokeApply;

import java.time.LocalDateTime;

/**
 * 管理端 / H5「核销撤销申请」列表与详情行。
 *
 * <p>刻意<b>不</b>直接返回 {@link VerifyRevokeApply} 实体：
 * <ul>
 *   <li>实体带 {@code createdBy/updatedBy/version/deleted} 等审计字段，前端不需要；</li>
 *   <li>需要 {@code auditStatusText} 这类派生文案（与 {@link PassApplyAdminItem} 同口径）。</li>
 * </ul>
 *
 * <p>{@code canApprove} 由前端权限判定（{@code adm:verify:revoke}）决定是否展示审批按钮，
 * <b>真正的安全边界在后端 {@code @PreAuthorize}</b>。
 */
public record VerifyRevokeApplyItem(
        Long id,
        String applyNo,
        Long verifyRecordId,
        String ticketNo,
        Long ticketId,
        Long eventId,
        Long sessionId,
        Long applicantId,
        String applicantName,
        String reason,
        String applyIp,
        String auditStatus,
        String auditStatusText,
        Long auditorId,
        String auditorName,
        LocalDateTime auditTime,
        String auditOpinion,
        LocalDateTime revokeTime,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    /** 审核状态中文文案（三态；与实体常量一一对应）。 */
    public static String statusText(String auditStatus) {
        if (auditStatus == null) {
            return "";
        }
        return switch (auditStatus) {
            case VerifyRevokeApply.AUDIT_PENDING -> "待审批";
            case VerifyRevokeApply.AUDIT_APPROVED -> "已批准（已撤销）";
            case VerifyRevokeApply.AUDIT_REJECTED -> "已驳回";
            default -> auditStatus;
        };
    }

    /** 从实体装配（供 Service / Controller 复用）。 */
    public static VerifyRevokeApplyItem from(VerifyRevokeApply apply) {
        return new VerifyRevokeApplyItem(
                apply.getId(),
                apply.getApplyNo(),
                apply.getVerifyRecordId(),
                apply.getTicketNo(),
                apply.getTicketId(),
                apply.getEventId(),
                apply.getSessionId(),
                apply.getApplicantId(),
                apply.getApplicantName(),
                apply.getReason(),
                apply.getApplyIp(),
                apply.getAuditStatus(),
                statusText(apply.getAuditStatus()),
                apply.getAuditorId(),
                apply.getAuditorName(),
                apply.getAuditTime(),
                apply.getAuditOpinion(),
                apply.getRevokeTime(),
                apply.getCreatedAt(),
                apply.getUpdatedAt());
    }
}
