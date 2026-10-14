package com.manzhan.domain.integration.wx;

import java.util.Map;

/**
 * 微信支付抽象（JSAPI 统一下单 / 回调验签解密 / 查单 / 申请退款 / 查退款）。
 *
 * <p>本接口的签名<b>不出现任何 SDK 类型</b>：入参只有 JDK 与业务类型，
 * 出参一律用嵌套 {@code record} 承载。这样 domain 层即使引入 SDK，
 * 也只是<b>实现类</b>在用它，接口本身仍可被替换 / 被桩实现。
 *
 * <h3>★ 2026-10-14 变更：{@code verifyNotify} → {@code verifyAndDecrypt}</h3>
 * <p>原签名是 {@code boolean verifyNotify(headers, body)}，只回一个布尔值。
 * 这在<b>真实接入</b>时是一条死路：微信 APIv3 的回调 body 是
 * {@code {"resource":{"ciphertext":...}}} 的<b>密文信封</b>，
 * 必须用 APIv3 密钥做 AES-256-GCM 解密后才能拿到
 * {@code out_trade_no / transaction_id / amount.total} 这些业务字段。
 * 而布尔返回值<b>无处安放解密结果</b> —— 调用方只能拿到「验过了」这个事实，
 * 拿不到明文，于是 {@code PayNotifyController} 只能去解析密文，
 * 结果就是「验签通过但字段全为 null」。
 *
 * <p>改成返回 {@link WxNotifyResult}（验签结论 + 解密明文）后，
 * 「验签」与「解密」这两件必须成对发生的事被绑定在同一个方法里，
 * 调用方不可能只要其一。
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
     * 支付回调<b>验签 + 解密</b>（资金安全边界，两个动作必须同时成立）。
     *
     * <p>真实实现下「验签」= 用微信平台证书公钥做 RSA-SHA256 校验
     * {@code Wechatpay-Signature}；「解密」= 用 APIv3 密钥对
     * {@code resource} 做 AES-256-GCM 解密。二者缺一不可：
     * 只验签不解密则拿不到业务字段，只解密不验签则任何人都能伪造支付成功回调。
     *
     * @param headers 回调 HTTP 头（{@code Wechatpay-Signature/Timestamp/Nonce/Serial}）
     * @param body    回调报文原文（真实实现下为密文信封）
     * @return 验签结论 + 解密后的明文报文；验签失败时 {@code verified=false}，
     *         调用方须以 40402 拒绝并返回 {@code FAIL} 触发微信重推
     */
    WxNotifyResult verifyAndDecrypt(Map<String, String> headers, String body);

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
     * <p><b>注意</b>：本方法返回的通常是「受理结果」而非终态 ——
     * 微信退款多数异步完成，{@code status=PROCESSING} 需要靠
     * {@link #queryRefund(String)} 轮询到终态。退款执行方（管理端）必须据此设计重试。
     *
     * @param outTradeNo   商户订单号
     * @param outRefundNo  商户退款单号（refund_apply.refund_no）
     * @param refundFee    退款金额（分）
     * @param totalFee     原订单金额（分）
     * @return 微信侧退款受理结果
     */
    WxRefundResult refund(String outTradeNo, String outRefundNo, long refundFee, long totalFee);

    /**
     * 查询退款结果（2026-10-14 新增，补退款闭环缺口）。
     *
     * <p>没有它，退款链路只能停在「已受理」：微信对同一 {@code out_refund_no}
     * 重复申请是幂等的（返回原结果），但<b>无法把 PROCESSING 推进到 SUCCESS</b>。
     * 退款重试任务必须先查一次，避免重复发起，并在终态时回写业务状态。
     *
     * @param outRefundNo 商户退款单号（refund_apply.refund_no）
     * @return 微信侧退款状态（{@code status ∈ SUCCESS / CLOSED / PROCESSING / ABNORMAL}）
     */
    WxRefundResult queryRefund(String outRefundNo);

    /** 查单结果：{@code tradeState ∈ SUCCESS / REFUND / NOTPAY / CLOSED / ...}（微信口径原样透传）。 */
    record WxOrder(String outTradeNo, String transactionId, String tradeState) {
    }

    /** 退款结果：{@code status ∈ ACCEPTED / PROCESSING / SUCCESS / CLOSED / ABNORMAL}。 */
    record WxRefundResult(String outRefundNo, String status) {
    }

    /**
     * 回调验签解密结果。
     *
     * @param verified  验签是否通过（真实实现下只有「签名匹配 且 解密成功 且
     *                  平台证书序列号对得上」三者同时成立才为 {@code true}）
     * @param plaintext 解密后的明文报文 JSON；{@code verified=false} 时为 {@code null}。
     *                  <b>桩 / 演示档位</b>下因为不做解密，此值即传来的 body 原文。
     */
    record WxNotifyResult(boolean verified, String plaintext) {

        /** 验签通过的便捷构造（桩 / 演示档位用：明文即原文）。 */
        public static WxNotifyResult ok(String plaintext) {
            return new WxNotifyResult(true, plaintext);
        }

        /** 验签失败的便捷构造（明文必定为 null）。 */
        public static WxNotifyResult rejected() {
            return new WxNotifyResult(false, null);
        }
    }
}
