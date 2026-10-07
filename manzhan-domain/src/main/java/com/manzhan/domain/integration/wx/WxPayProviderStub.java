package com.manzhan.domain.integration.wx;

import com.manzhan.domain.config.WxProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 微信支付<b>本地桩</b>（默认启用：{@code manzhan.wx.provider=stub} 或缺省）。
 *
 * <p><b>让整链本地跑通的三个关键行为</b>：
 * <ol>
 *   <li>{@link #jsapiPrepay} 返回 {@code prepay_id = "stub_..."}，
 *       让前端 {@code wx.requestPayment} 有东西可传（小程序端在开发者工具里可跳过真实支付，
 *       直接用 stub prepay_id 调 {@code /api/pay/notify} 触发回调）；</li>
 *   <li>{@link #verifyNotify} <b>恒返回 true</b> —— 桩阶段无平台证书可验签；
 *       生产实现必须真实验签（否则任何人都能伪造支付成功通知，直接造成「0 元出票」）；</li>
 *   <li>{@link #queryOrder} 返回可预测状态，供超时查单任务联调。</li>
 * </ol>
 *
 * <p><b>⚠️ 安全提醒</b>：{@link #verifyNotify} 恒真是<b>桩特有</b>的宽松行为，
 * 它使「伪造回调 → 免费出票」在本地成为可能。这在本地是<b>刻意</b>的
 *（否则本地根本无法测试回调链路），但绝不能出现在生产：
 * 生产由 {@link WxPayProviderReal} 承接，用微信平台证书做真实验签。
 * 两者的切换只靠 {@code manzhan.wx.provider} 一个配置项。
 *
 * <p><b>回调解析</b>：桩的 {@link #verifyNotify} 会把 body 原文缓存到
 * {@link #lastNotifyBody}，供 Controller 解析出 {@code out_trade_no} 等字段 ——
 * 这样本地联调不必额外造一份可被解析的报文。
 */
@Component
@ConditionalOnProperty(prefix = "manzhan.wx", name = "provider", havingValue = "stub",
        matchIfMissing = true)
public class WxPayProviderStub implements WxPayProvider {

    /** 桩 prepay_id 前缀 */
    static final String PREPAY_ID_PREFIX = "stub_prepay_";

    /** 桩交易号前缀 */
    static final String TRANSACTION_ID_PREFIX = "stub_txn_";

    /** 桩签名类型：桩不做真实验签，故固定为 NONE（真实实现为 RSA） */
    private static final String SIGN_TYPE_STUB = "NONE";

    /** 微信交易成功态（与 {@code PayNotifyPayload.TRADE_STATE_SUCCESS} 同值，避免桩依赖上层模型） */
    private static final String TRADE_STATE_SUCCESS = "SUCCESS";

    /** 微信退款受理中（{@code WxRefundResult.status} 取值之一） */
    private static final String REFUND_STATUS_PROCESSING = "PROCESSING";

    private final WxProperties properties;

    /**
     * 最近一次回调报文原文。
     *
     * <p><b>仅桩使用</b>：让本地联调可以从「微信发来的报文」拿到 {@code out_trade_no} /
     * {@code transaction_id} / {@code amount.total}，而不必在 Controller 里为桩另写一套解析。
     * 真实实现下该字段永远为 {@code null}，Controller 走正常的报文解密路径。
     *
     * <p><b>线程安全</b>：用 {@code volatile} 引用整体替换（而非拼接），
     * 保证读到的报文是完整的，不会出现「读到一半被另一请求改写」。
     * 桩本身是本地联调工具，不追求高并发正确性。
     */
    private volatile String lastNotifyBody;

    public WxPayProviderStub(WxProperties properties) {
        this.properties = properties;
    }

    @Override
    public WxPrepay jsapiPrepay(String outTradeNo, long totalFee, String openid,
                                String description, String notifyUrl) {
        if (outTradeNo == null || outTradeNo.isBlank()) {
            return null;
        }
        long timestamp = Instant.now().getEpochSecond();
        String nonceStr = randomHex(16);
        String prepayId = PREPAY_ID_PREFIX + digest(outTradeNo + totalFee + nonceStr);
        String paySign = "stub_sign_" + digest(prepayId + nonceStr + timestamp);
        return new WxPrepay(prepayId, String.valueOf(timestamp), nonceStr,
                "prepay_id=" + prepayId, SIGN_TYPE_STUB, paySign);
    }

    /**
     * 桩验签：<b>恒返回 true</b>。
     *
     * <p>真实实现必须用微信支付平台证书验 {@code Wechatpay-Signature}，
     * 失败返回 false 让 {@code PayService} 抛 40402 并返回 FAIL 触发微信重推。
     * 详见 {@link WxPayProviderReal}。
     *
     * <p>副作用：把 body 缓存下来供本地解析。
     */
    @Override
    public boolean verifyNotify(Map<String, String> headers, String body) {
        this.lastNotifyBody = body;
        return true;
    }

    @Override
    public WxOrder queryOrder(String outTradeNo) {
        if (outTradeNo == null || outTradeNo.isBlank()) {
            return null;
        }
        // 桩统一返回「已支付」：这样主动查单任务（order-pay-query）在本地能走通补出票链路。
        // 代价是本地无法演练「用户没付钱」的场景 —— 那是真实实现与集成环境的职责。
        return new WxOrder(outTradeNo, TRANSACTION_ID_PREFIX + digest(outTradeNo), TRADE_STATE_SUCCESS);
    }

    @Override
    public WxRefundResult refund(String outTradeNo, String outRefundNo, long refundFee, long totalFee) {
        if (outRefundNo == null || outRefundNo.isBlank()) {
            return null;
        }
        // 桩返回「处理中」而非「成功」：让管理端重试 / 查单任务在本地也有东西可跑，
        // 且不会把本地测试数据写成「已退款」
        return new WxRefundResult(outRefundNo, REFUND_STATUS_PROCESSING);
    }

    /**
     * 最近一次回调报文原文（仅桩；无回调时为 {@code null}）。
     *
     * <p>供 Controller 在桩模式下提取 {@code out_trade_no} 等字段。
     * 真实实现下 Controller 不会调用本方法。
     */
    public String lastNotifyBody() {
        return lastNotifyBody;
    }

    /** 桩模式下「是否为桩实例」的判断（供 Controller 决定解析路径）。 */
    public boolean isStub() {
        return properties == null || "stub".equals(properties.getProvider());
    }

    // ==================== 内部 ====================

    private String digest(String content) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            return HexFormat.of().formatHex(
                    md.digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            // 同 WxAuthProviderStub：摘要不可用说明运行环境异常，按下单失败处理
            return "stub" + Math.abs(content.hashCode());
        }
    }

    private String randomHex(int length) {
        byte[] bytes = new byte[Math.max(1, length / 2)];
        ThreadLocalRandom.current().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    /** 桩生成的交易号（供本地构造回调报文时保持同一格式）。 */
    public String buildTransactionId(String outTradeNo) {
        return TRANSACTION_ID_PREFIX + digest(outTradeNo);
    }

    /** 桩生成的通知 ID（{@code payment_record.notify_id} 用；本地构造回调报文时保持同一格式）。 */
    public String buildNotifyId() {
        return "stub_notify_" + randomHex(16);
    }
}
