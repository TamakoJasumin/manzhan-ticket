package com.manzhan.domain.order.model;

import java.time.LocalDateTime;

/**
 * 退款审批链路节点（契约 API-C-035 {@code progressNodes[]}）。
 *
 * <p><b>四个节点固定</b>：提交申请 → 客服初审 → 财务复核 → 原路退款。
 * 前端直接按数组顺序画时间轴，无需再判断「下一步是谁」——
 * 两端审批逻辑分离后最容易出的错就是前端漏渲染某个节点。
 *
 * @param nodeName 节点名（提交申请 / 客服初审 / 财务复核 / 原路退款；FAILED 时末节点显示「退款处理中」）
 * @param status   节点状态：DONE 已完成 / DOING 进行中 / TODO 未开始 / RETRY 人工重试中
 * @param time     发生时间（TODO 时为 null）
 * @param opinion  处理意见（可为 null）
 */
public record RefundProgressNode(
        String nodeName,
        String status,
        LocalDateTime time,
        String opinion) {

    /** 已完成。 */
    public static final String DONE = "DONE";

    /** 进行中。 */
    public static final String DOING = "DOING";

    /** 未开始。 */
    public static final String TODO = "TODO";

    /** 人工重试中（仅 FAILED 的「原路退款」节点）。 */
    public static final String RETRY = "RETRY";
}
