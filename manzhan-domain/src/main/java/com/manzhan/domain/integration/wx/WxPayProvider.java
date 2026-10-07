package com.manzhan.domain.integration.wx;

import java.util.Map;

/**
 * 微信支付抽象（JSAPI 统一下单 / 回调验签 / 查单 / 退款）。
 *
 * <p>纯接口、零外部依赖（ARCHITECTURE-C-EXPANSION §A.4）：实现类在 api 层按
 * {@code manzhan.wx.provider} 切换桩 / 真实。查询与退款结果以嵌套 record 承载，
 * 避免在 domain 层引入 SDK 类型。
 */
public interface WxPayProvider {

    /**
     * JSAPI 统一下单。
     *
     * @param outTradeNo 商户订单号（order.order_no）
     * @param totalFee   订单金额（分）
     * @param openid     支付人 openid
     * @param description 商品描述（活动名 + 票种名）
     * @param notifyUrl  支付回调地址
     * @return 小程序调起支付所需参数
     */
    WxPrepay jsapiPrepay(String outTradeNo, long totalFee, String openid,
                         String description, String notifyUrl);

    /**
     * 支付回调验签。
     *
     * @param headers 回调 HTTP 头（微信签名相关字段）
     * @param body    回调报文原文
     * @return 验签通过返回 true；失败由调用方按 40402 拒绝
     */
    boolean verifyNotify(Map<String, String> headers, String body);

    /**
     * 主动查单（对账 / 超时补偿）。
     *
     * @param outTradeNo 商户订单号
     * @return 微信侧订单状态
     */
    WxOrder queryOrder(String outTradeNo);

    /**
     * 申请退款。
     *
     * @param outTradeNo   商户订单号
     * @param outRefundNo  商户退款单号（refund_apply.refund_no）
     * @param refundFee    退款金额（分）
     * @param totalFee     原订单金额（分）
     * @return 微信侧退款受理结果
     */
    WxRefundResult refund(String outTradeNo, String outRefundNo, long refundFee, long totalFee);

    /** 查单结果：{@code tradeState ∈ SUCCESS / REFUND / NOTPAY / CLOSED / ...}（微信口径原样透传）。 */
    record WxOrder(String outTradeNo, String transactionId, String tradeState) {
    }

    /** 退款受理结果：{@code status ∈ ACCEPTED / PROCESSING / SUCCESS / ABNORMAL}。 */
    record WxRefundResult(String outRefundNo, String status) {
    }
}
