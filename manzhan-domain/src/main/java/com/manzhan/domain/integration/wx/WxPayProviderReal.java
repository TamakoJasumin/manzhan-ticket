package com.manzhan.domain.integration.wx;

import com.manzhan.domain.config.WxProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 微信支付<b>真实实现占位</b>（{@code manzhan.wx.provider=real} 时启用）。
 *
 * <p><b>本类当前是「显式失败」而非「静默返回」</b>：每个方法都抛
 * {@link UnsupportedOperationException}。
 *
 * <p><b>为什么不能像桩一样宽松</b>：真实实现下
 * {@link #verifyNotify} 是<b>资金安全边界</b>。它若返回 true 而实际未验签，
 * 任何人都能构造一个「支付成功」回调 → 订单被置 PAID → 免费出票。
 * 因此本类在这一处<b>明确写出「必须用平台证书验签」</b>，
 * 宁可启动后调用即失败，也不要留一个「看起来能用」的假实现。
 *
 * <h3>资质到位后的实现清单</h3>
 * <ol>
 *   <li>引入 {@code com.github.wechatpay-apiv3:wechatpay-java}（§F.2）与商户私钥 /
 *       APIv3Key / 平台证书；</li>
 *   <li>{@link #jsapiPrepay}：调 {@code POST /v3/pay/transactions/jsapi}，
 *       按 APIv3 规则用商户私钥 RSA 签名，回调 {@code prepay_id}；
 *       再用 APIv3Key 对「{@code appId}\n{时间戳}\n{随机串}\n{prepay_id}\n」生成
 *       {@code paySign}（前端 {@code wx.requestPayment} 所需）；</li>
 *   <li>{@link #verifyNotify}：用<b>微信支付平台证书</b>校验
 *       {@code Wechatpay-Signature}（HMAC-SHA256，密钥为 APIv3Key），
 *       并用平台证书公钥<b>解密 {@code Wechatpay-Serial} 对应的 AES-256-GCM 报文</b>，
 *       校验失败返回 false（上层抛 40402 并返回 FAIL 触发重推）；</li>
 *   <li>{@link #queryOrder}：调 {@code GET /v3/pay/transactions/out-trade-no/{outTradeNo}}；</li>
 *   <li>{@link #refund}：调 {@code POST /v3/refund/domestic/refunds}，
 *       {@code out_refund_no} 一般 = {@code refund_apply.refund_no}。</li>
 * </ol>
 *
 * <p>凭据注入方式见 ARCHITECTURE-C-EXPANSION §H-4（环境变量 vs 配置中心待拍板）；
 * {@link WxProperties} 已有 {@code mchId} 占位。
 */
@Component
@ConditionalOnProperty(prefix = "manzhan.wx", name = "provider", havingValue = "real")
public class WxPayProviderReal implements WxPayProvider {

    private static final Logger log = LoggerFactory.getLogger(WxPayProviderReal.class);

    private static final String NOT_IMPLEMENTED =
            "微信支付真实实现尚未接入：需引入 wechatpay-java 并配置商户私钥 / APIv3Key / "
                    + "平台证书（见本类 Javadoc 的实现清单）";

    private final WxProperties properties;

    public WxPayProviderReal(WxProperties properties) {
        this.properties = properties;
    }

    @Override
    public WxPrepay jsapiPrepay(String outTradeNo, long totalFee, String openid,
                                String description, String notifyUrl) {
        log.error("微信支付真实实现未接入，收到统一下单请求：outTradeNo={}", outTradeNo);
        throw new UnsupportedOperationException(NOT_IMPLEMENTED);
    }

    /**
     * 支付回调验签。
     *
     * <p><b>⚠️ 这里必须真实验签</b>：当前实现「直接抛异常」而非「返回 false」，
     * 是为了让误配 real 时的故障表现为「立即失败」，
     * 而不是被上层当成「验签通过」继续出票。
     */
    @Override
    public boolean verifyNotify(Map<String, String> headers, String body) {
        log.error("微信支付真实实现未接入，收到支付回调；绝不能在未验签的情况下放行");
        throw new UnsupportedOperationException(NOT_IMPLEMENTED);
    }

    @Override
    public WxOrder queryOrder(String outTradeNo) {
        log.error("微信支付真实实现未接入，收到查单请求：outTradeNo={}", outTradeNo);
        throw new UnsupportedOperationException(NOT_IMPLEMENTED);
    }

    @Override
    public WxRefundResult refund(String outTradeNo, String outRefundNo, long refundFee, long totalFee) {
        log.error("微信支付真实实现未接入，收到退款请求：outRefundNo={}", outRefundNo);
        throw new UnsupportedOperationException(NOT_IMPLEMENTED);
    }

    /**
     * 凭据配置完整性自检（供启动时快速失败）。
     *
     * @return 缺失的配置项名；全部就绪返回 {@code null}
     */
    public String missingConfig() {
        if (properties == null) {
            return "manzhan.wx";
        }
        if (properties.getMchId() == null || properties.getMchId().isBlank()) {
            return "manzhan.wx.mch-id";
        }
        // 私钥 / APIv3Key / 平台证书尚无配置项，接入时在此追加检查
        return null;
    }
}