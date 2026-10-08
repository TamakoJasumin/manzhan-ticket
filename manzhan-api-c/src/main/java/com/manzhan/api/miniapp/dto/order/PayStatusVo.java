package com.manzhan.api.miniapp.dto.order;

import java.time.LocalDateTime;

/**
 * API-C-113 支付结果查询响应（GET /orders/{id}/pay-status）。
 *
 * <h3>为什么需要它</h3>
 * <p>契约 §5.4 里 {@code API-C-018 发起支付} 之后<b>没有</b>「支付结果查询」，
 * 但页面链路 TIC-010 明确要求：{@code wx.requestPayment} 返回后
 * <b>以主动查询为准</b>，因为支付结果通知（API-C-019）是微信服务端推给后端的，
 * 用户端「点了取消/返回」与「后端是否已收到通知」<b>没有任何因果关系</b>。
 * 没有这个接口，前端只能靠猜：
 * <ul>
 *   <li>猜「成功」→ 用户看到成功但票还没出（回调在路上/失败了）；</li>
 *   <li>猜「失败」→ 用户已付款却看到失败（回调还没到），且会引导用户重复下单。</li>
 * </ul>
 * 这就是 DEMO-LOOP-DESIGN §2.3 D4 说的「回调丢失兜底」。
 *
 * <h3>字段口径</h3>
 * <ul>
 *   <li>{@code status} / {@code statusText}：<b>订单</b>状态（不是支付流水状态），
 *       取值见 {@code constants/enums.js#ORDER_STATUS}；</li>
 *   <li>{@code payStatus}：<b>支付流水</b>状态（{@code payment_record.status}），
 *       无流水时为 {@code null}（尚未支付）；前端<b>不要</b>拿它替代 {@code status}；</li>
 *   <li>{@code paid}：是否已支付成功 —— <b>前端据此决定是否刷新票券</b>，
 *       是本接口最关键的布尔位；</li>
 *   <li>{@code ticketCount}：已出票数量。{@code paid=true} 但 {@code ticketCount=0}
 *       说明回调处理中或出票失败（此时应提示「稍后查看」而非「支付失败」）；
 *       </li>
 *   <li>{@code expireTime} / {@code closeReason}：供前端展示
 *       「订单已超时」/「订单已关闭」；</li>
 *   <li>{@code lastQueryTime}：本次查询时间（服务端填充，非客户端时钟，
 *       避免客户端时间被改导致倒计时错乱）。</li>
 * </ul>
 *
 * @param orderId       订单 ID
 * @param orderNo       订单号
 * @param status        订单状态
 * @param statusText    订单状态中文名
 * @param payStatus     支付流水状态（无流水为 null）
 * @param paid          是否已支付成功
 * @param paidAmount    实付金额（分）
 * @param payTime       支付时间
 * @param ticketCount   已出票数量
 * @param expireTime    支付截止时间
 * @param closeReason   关闭原因（已关闭时非空）
 * @param lastQueryTime 本次查询时间
 */
public record PayStatusVo(
        Long orderId,
        String orderNo,
        String status,
        String statusText,
        String payStatus,
        boolean paid,
        long paidAmount,
        LocalDateTime payTime,
        int ticketCount,
        LocalDateTime expireTime,
        String closeReason,
        LocalDateTime lastQueryTime) {
}