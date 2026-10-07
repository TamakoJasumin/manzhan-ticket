package com.manzhan.domain.order.model;

/**
 * C 端发起支付结果（API-C-018 {@code data}）。
 *
 * <p>字段即小程序 {@code wx.requestPayment} 所需参数；
 * {@link #packageValue()} 对应契约的 {@code package} 字段（格式 {@code prepay_id=xxx}）。
 *
 * @param orderNo      订单号（商户订单号 out_trade_no）
 * @param timeStamp    时间戳（秒，<b>字符串</b> —— 契约明确要求字符串，避免小程序端精度问题）
 * @param nonceStr     随机字符串
 * @param packageValue 统一下单返回的 prepay_id 参数
 * @param signType     签名类型（RSA）
 * @param paySign      签名
 * @param payAmount    应付金额（分）
 */
public record PrepayView(
        String orderNo,
        String timeStamp,
        String nonceStr,
        String packageValue,
        String signType,
        String paySign,
        long payAmount) {
}