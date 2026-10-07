package com.manzhan.domain.order.model;

/**
 * 微信支付回调的<b>已解析</b>报文（值对象）。
 *
 * <p>把「解析微信报文」与「处理业务」分开，好处是：
 * <ul>
 *   <li>{@code PayService} 不需要知道 JSON 长什么样，也不依赖任何 JSON 库；</li>
 *   <li>解析失败（报文格式不对）与业务失败（金额不符）可以返回不同的错误码；</li>
 *   <li>桩实现与真实实现的回调解析可复用同一份解析逻辑。</li>
 * </ul>
 *
 * <p>字段取自契约 API-C-019 的「Body（微信解密后原文，关键字段）」表。
 *
 * @param outTradeNo    商户订单号（= {@code order.order_no}）
 * @param transactionId 微信支付交易号（<b>幂等去重键</b>，对应 {@code uk_payment_transaction_id}）
 * @param tradeState    交易状态（成功为 {@code SUCCESS}）
 * @param totalAmount   支付金额（<b>分</b>；必须等于 {@code order.pay_amount}）
 * @param payerOpenid   支付人 openid
 */
public record PayNotifyPayload(
        String outTradeNo,
        String transactionId,
        String tradeState,
        Long totalAmount,
        String payerOpenid) {

    /** 微信成功态。 */
    public static final String TRADE_STATE_SUCCESS = "SUCCESS";

    /** 是否为支付成功通知。 */
    public boolean isSuccess() {
        return TRADE_STATE_SUCCESS.equals(tradeState);
    }
}