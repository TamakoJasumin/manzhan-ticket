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
 * <p><b>让整链本地跑通的四个关键行为</b>：
 * <ol>
 *   <li>{@link #jsapiPrepay} 返回 {@code prepay_id = "stub_..."}，
 *       让前端 {@code wx.requestPayment} 有东西可传（小程序端在开发者工具里可跳过真实支付，
 *       直接用 stub prepay_id 调 {@code /api/pay/notify} 触发回调）；</li>
 *   <li>{@link #verifyAndDecrypt} <b>恒返回 {@code verified=true}</b> 且<b>不做解密</b>
 *       —— 桩阶段无平台证书可验签，也无需解密密文信封；
 *       生产实现必须真实验签并解密（否则任何人都能伪造支付成功通知，直接造成「0 元出票」）；</li>
 *   <li>{@link #queryOrder} 返回可预测状态，供超时查单任务联调；</li>
 *   <li>{@link #refund} 返回 {@code PROCESSING}、{@link #queryRefund} 返回 {@code SUCCESS}
 *       —— 刻意拆成「受理 → 完成」两阶段，让本地能完整演练异步退款的真实节奏。</li>
 * </ol>
 *
 * <p><b>⚠️ 安全提醒</b>：{@link #verifyAndDecrypt} 恒返回验签通过是<b>桩特有</b>的宽松行为，
 * 它使「伪造回调 → 免费出票」在本地成为可能。这在本地是<b>刻意</b>的
 * （否则本地根本无法测试回调链路），但绝不能出现在生产：
 * 生产由 {@link WxPayProviderReal} 承接，用微信平台证书做真实验签。
 * 两者的切换只靠 {@code manzhan.wx.provider} 一个配置项。
 *
 * <p><b>回调解析</b>：桩<b>不解密</b>，{@link #verifyAndDecrypt} 直接把 body 原文
 * 当作明文返回 —— 本地联调时 body 本身就是可解析的明文 JSON，不必构造密文信封。
 * 同时仍把 body 缓存到 {@link #lastNotifyBody}，保留给本地排障使用。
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

    /** 微信退款成功（{@code WxRefundResult.status} 取值之一） */
    private static final String REFUND_STATUS_SUCCESS = "SUCCESS";

    private final WxProperties properties;

    /**
     * 最近一次回调报文原文。
     *
     * <p><b>仅桩使用</b>：让本地排障可以看到「微信发来的报文」长什么样。
     * 注意桩<b>不</b>依赖它来解析业务字段 —— 明文字段由
     * {@link #verifyAndDecrypt} 的返回值直接交给调用方。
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
     * 桩验签解密：<b>恒返回 {@code verified=true}</b>，且<b>不解密</b>。
     *
     * <p>真实实现必须用微信支付平台证书验 {@code Wechatpay-Signature}，
     * 并用 APIv3 密钥做 AES-256-GCM 解密，失败返回 {@code verified=false}
     * 让 {@code PayService} 抛 40402 并返回 FAIL 触发微信重推。
     * 详见 {@link WxPayProviderReal}。
     *
     * <p>桩把 body 原文直接当作明文交出：本地联调传入的 body 就是明文 JSON。
     *
     * <p>副作用：把 body 缓存下来供本地排障（{@link #lastNotifyBody()}）。
     */
    @Override
    public WxNotifyResult verifyAndDecrypt(Map<String, String> headers, String body) {
        this.lastNotifyBody = body;
        return WxNotifyResult.ok(body);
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
        // 桩返回「处理中」而非「成功」：模拟微信退款的**受理**语义
        //（真实微信退款多为异步，下发 API 只回受理结果）。
        // 与 queryRefund 返回 SUCCESS 组合，本地即可完整演练「受理 → 完成」两阶段。
        return new WxRefundResult(outRefundNo, REFUND_STATUS_PROCESSING);
    }

    /**
     * 桩查退款：直接返回<b>成功</b>。
     *
     * <p><b>为什么与 {@link #refund} 的返回值刻意不同</b>：
     * 退款是异步的，真实链路必然是「{@code refund} 回 PROCESSING →
     * 重试任务轮询 {@code queryRefund} → 拿到 SUCCESS 才算完成」。
     * 若两者都回 PROCESSING，本地就永远走不到退款终态，
     * 「票券置 VOIDED / 订单置 REFUNDED」这条主路径<b>无法在本地验证</b>。
     * 故桩模拟「微信很快就处理完了」这一最常见情形。
     *
     * <p>⚠️ 因此本地产生的 {@code REFUNDED} 订单是桩造出来的，不可当作真实退款凭据。
     */
    @Override
    public WxRefundResult queryRefund(String outRefundNo) {
        if (outRefundNo == null || outRefundNo.isBlank()) {
            return null;
        }
        return new WxRefundResult(outRefundNo, REFUND_STATUS_SUCCESS);
    }

    /**
     * 最近一次回调报文原文（仅桩；无回调时为 {@code null}）。
     *
     * <p>保留给本地排障：可直接看到微信（或本地构造）发来的报文原文。
     * 桩的业务字段解析不依赖本方法。
     */
    public String lastNotifyBody() {
        return lastNotifyBody;
    }

    /** 桩模式下「是否为桩实例」的判断（供本地工具决定分支）。 */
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
            // 摘要算法在标准 JDK 中必然可用；真出现说明运行环境异常，按下单失败处理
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
