package com.manzhan.domain.admin.model;

import java.util.List;

/**
 * COM-02 站内消息 / 待办角标（管理端顶部栏）。
 *
 * <p><b>全部走 count 聚合、只读</b>：角标刷新的调用频率是「每次进后台 + 定时轮询」，
 * 因此这里只允许出现 count 查询，不得携带任何明细列表（明细去各自的待办页拉）。
 *
 * @param refundFirstReviewCount 退款待初审数（refund_apply.status = APPLIED）
 * @param refundFinalReviewCount 退款待复核数（status = FIRST_APPROVED）
 * @param signupPendingCount     报名待审数（signup_record.status = PENDING）
 * @param messagePendingCount    留言待审数（message.status = PENDING）
 * @param fieldEventPendingCount 现场事件未完结数（PENDING/CLAIMED/HANDLING/PENDING_CONFIRM）
 * @param totalCount             总计（给顶部栏红点用）
 * @param notices                最近若干条站内公告提示
 */
public record AdminTodoBadge(
        long refundFirstReviewCount,
        long refundFinalReviewCount,
        long signupPendingCount,
        long messagePendingCount,
        long fieldEventPendingCount,
        long totalCount,
        List<AdminNoticeItem> notices) {
}
