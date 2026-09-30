package com.manzhan.domain.user.model;

/**
 * 用户业务量统计（USER-02 用户详情概览，ADM-J02）。
 *
 * <p>口径说明：统计值均为「该用户作为归属人」的记录数，
 * 且因为各实体继承 {@code BaseEntity} 带逻辑删除列，MyBatis-Plus 会自动追加
 * {@code deleted = 0}，故已注销 / 已删除的单据不计入。
 *
 * @param orderCount      订单总数
 * @param paidOrderCount  已支付过的订单数（PAID / REFUND_APPLYING / REFUNDED / COMPLETED）
 * @param ticketCount     票券总数
 * @param validTicketCount 未使用且未作废的票券数（本期「有效票」口径）
 * @param signupCount     报名记录总数
 * @param approvedSignupCount 审核通过的报名记录数
 */
public record UserStatsView(
        long orderCount,
        long paidOrderCount,
        long ticketCount,
        long validTicketCount,
        long signupCount,
        long approvedSignupCount) {
}
