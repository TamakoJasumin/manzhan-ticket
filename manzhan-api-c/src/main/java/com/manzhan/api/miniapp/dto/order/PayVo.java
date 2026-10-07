package com.manzhan.api.miniapp.dto.order;

/**
 * API-C-018 发起支付响应（小程序 {@code wx.requestPayment} 所需参数）。
 *
 * <p><b>{@code timeStamp} 是字符串</b>：契约明确要求字符串。
 * 微信 JSAPI 的时间戳参与签名，前端若当数字处理会丢精度导致验签失败，
 * 故这里以 String 下发，前端不做数字转换。
 *
 * @param orderNo   订单号（商户订单号 out_trade_no）
 * @param timeStamp 时间戳（秒，字符串）
 * @param nonceStr  随机字符串
 * @param packageValue 统一下单返回的 prepay_id（契约字段名为 {@code package}）
 * @param signType  签名类型（RSA）
 * @param paySign   签名
 * @param payAmount 应付金额（分）
 */
public record PayVo(
        String orderNo,
        String timeStamp,
        String nonceStr,
        String packageValue,
        String signType,
        String paySign,
        long payAmount) {
}
