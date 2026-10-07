package com.manzhan.domain.integration.wx;

/**
 * JSAPI 下单结果（值对象）：字段即小程序端 {@code wx.requestPayment} 所需参数。
 *
 * <p>桩实现返回 {@code prepayId = stub_...}；真实实现返回微信支付的 prepay_id，
 * 并按微信签名规则填好其余字段，前端拿到即可直接调起支付。
 *
 * @param prepayId     预支付交易会话标识
 * @param timeStamp    时间戳（秒）
 * @param nonceStr     随机字符串
 * @param packageValue 统一下单返回的 prepay_id 参数（格式 {@code prepay_id=xxx}）
 * @param signType     签名类型（RSA）
 * @param paySign      签名
 */
public record WxPrepay(String prepayId,
                       String timeStamp,
                       String nonceStr,
                       String packageValue,
                       String signType,
                       String paySign) {
}
