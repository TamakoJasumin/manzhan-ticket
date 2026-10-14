package com.manzhan.domain.integration.wx;

import com.manzhan.domain.config.WxProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 微信支付<b>演示档位</b>（{@code manzhan.wx.provider=demo} 时启用）。
 *
 * <h3>⛔⛔ 本档位禁止上生产（安全底线）</h3>
 * <p>{@link #verifyAndDecrypt} 与 {@link WxPayProviderStub} 一样<b>恒返回验签通过</b>，
 * 即<b>不验签、不解密</b>。这意味着<b>任何人都能构造一个「支付成功」回调</b>
 * ⇒ 订单被置PAID ⇒ 免费出票。这在演示/本地是<b>刻意为之</b>
 * （否则本地根本无法测试回调链路），但<b>在生产是资金漏洞</b>。
 *
 * <p>因此本类设了<b>三重闸门</b>，任一不满足即启动失败：
 * <ol>
 *   <li><b>profile 强断言</b>（本类构造器）：{@code spring.profiles.active} 必须
 *       包含 {@code demo}，否则抛异常拒绝启动。
 *       {@code @ConditionalOnProperty} 只能挡「没配」，
 *       <b>挡不住「配错了 profile」</b> —— 比如有人把
 *       {@code SPRING_PROFILES_ACTIVE=demo} 设到了生产机上。
 *       这是资金安全相关组件，<b>宁可起不来，也不要「以为在演示、其实在生产跑宽松验签」</b>；</li>
 *   <li><b>profile 绑定</b>：{@code provider: demo} <b>只写在
 *       {@code application-demo.yml}</b>，其余profile 一律不出现该字样
 *       ⇒ 运维在 prod 上无法误开（要误开必须同时改 SPRING_PROFILES_ACTIVE，
 *       那是明确的越权动作、会留痕）；</li>
 *   <li><b>端点门禁</b>：{@code POST /api/pay/demo-confirm} 带
 *       {@code @Profile({"demo","local"})} ⇒ 其余 profile 下该路径<b>直接 404</b>，
 *       不依赖「前端不调用」这种约定（2026-10-13 起 local 档也注册该端点：
 *       本地统一以 {@code provider=stub} 起服务，那种情况下本类不参与，
 *       详见该 Controller 的类注释）。</li>
 * </ol>
 *
 * <h3>为什么与 {@link WxPayProviderStub} 分成两个类（而非一个类加开关）</h3>
 * <ol>
 *   <li><b>{@code matchIfMissing} 语义相反</b>：{@code stub} 是<b>缺省兜底</b>
 *       （{@code matchIfMissing = true}，不配就生效）；{@code demo} 必须<b>显式开启</b>
 *       （不配就不生效）。一个类无法同时表达这两种相反语义；</li>
 *   <li><b>二者的宽松程度将来可能分化</b>：例如未来要给 demo 加「订单号前缀」
 *       或「限流」，这些都不该影响 stub；</li>
 *   <li><b>代码评审可 grep</b>：{@code grep -rn "Demo" .../wx/} 就能列出全部
 *       演示专属面，评审时不必逐个类确认「有没有混进演示逻辑」。</li>
 * </ol>
 *
 * <h3>演示数据可识别标记（无侵入）</h3>
 * <p>本类的交易号前缀是 {@code demo_txn_}（桩是 {@code stub_txn_}），
 * 因此 {@code payment_record.transaction_id} 天然携带来源信息：
 * <pre>{@code SELECT * FROM payment_record WHERE transaction_id LIKE 'demo_txn_%'}</pre>
 * 可一键筛出全部演示流水，<b>无需给任何表加「是否演示」字段</b>
 * （加字段会触及「新增迁移 + 每处查询都要带条件 + 漏一处就污染」三重风险）。
 * ⚠️已知缺口：{@code ticket} 表<b>不携带</b>该前缀（出票时不写 transaction_id），
 * 故按票追溯演示来源当前做不到（DEMO-LOOP-DESIGN §9 U7，本轮明确不解决）。
 */
@Component
@ConditionalOnProperty(prefix = "manzhan.wx", name = "provider", havingValue = "demo")
public class WxPayProviderDemo implements WxPayProvider {

    private static final Logger log = LoggerFactory.getLogger(WxPayProviderDemo.class);

    /** ⛔ 唯一允许启用本档位的 profile 名 */
    public static final String REQUIRED_PROFILE = "demo";

    /** 演示档位 prepay_id 前缀（便于在日志中一眼识别） */
    static final String PREPAY_ID_PREFIX = "demo_prepay_";

    /** 演示档位交易号前缀（演示流水的可识别标记，见类注释） */
    static final String TRANSACTION_ID_PREFIX = "demo_txn_";

    /** 演示档位签名类型：不做真实验签，故固定为 NONE（真实实现为 RSA） */
    private static final String SIGN_TYPE_DEMO = "NONE";

    /** 微信交易成功态（与 {@code PayNotifyPayload.TRADE_STATE_SUCCESS} 同值，避免依赖上层模型） */
    private static final String TRADE_STATE_SUCCESS = "SUCCESS";

    /** 微信退款受理中（{@code WxRefundResult.status} 取值之一） */
    private static final String REFUND_STATUS_PROCESSING = "PROCESSING";

    /** 微信退款成功（{@code WxRefundResult.status} 取值之一） */
    private static final String REFUND_STATUS_SUCCESS = "SUCCESS";

    private final WxProperties properties;

    /**
     * 最近一次回调报文原文（仅演示档位使用，供本地排障）。
     *
     * <p>用 {@code volatile} 引用整体替换，保证读到的是完整报文。
     */
    private volatile String lastNotifyBody;

    /**
     * 构造时做 profile fail-fast 断言（闸门 1）。
     *
     * @param properties 微信配置
     * @param activeProfiles 当前激活的 profile 列表（由 Spring 注入 {@code ${spring.profiles.active}}）
     * @throws IllegalStateException profile 不含 {@code demo} 时抛出，**拒绝启动**
     */
    public WxPayProviderDemo(WxProperties properties,
                             @Value("${spring.profiles.active:}") String activeProfiles) {
        this.properties = properties;
        // 空 profile 时按"未显式配置"处理：Spring 在未设置 SPRING_PROFILES_ACTIVE 时
        // 可能给出空串，此时本档位不应生效（application.yml 的默认是 local）
        String[] profiles = activeProfiles == null ? new String[0] : activeProfiles.split(",");
        boolean matched = Arrays.stream(profiles)
                .map(String::trim)
                .anyMatch(REQUIRED_PROFILE::equalsIgnoreCase);
        if (!matched) {
            throw new IllegalStateException(String.format(
                    "manzhan.wx.provider=demo 但当前 spring.profiles.active=[%s] 不包含 '%s'。"
                            + "演示档位会跳过支付回调验签（任何人可伪造支付成功回调 → 免费出票），"
                            + "禁止在任何非演示环境启用。请改用 provider=stub（本地联调）"
                            + "或 provider=real（生产）。",
                    activeProfiles, REQUIRED_PROFILE));
        }
        log.warn("⛔⛔ 微信支付【演示档位】已启用（profile=demo）：不会真实收款，"
                + "支付回调【不验签】，任何人可伪造支付成功回调。"
                + "本档位仅用于本地演示，严禁部署到任何对外环境。");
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
        String paySign = "demo_sign_" + digest(prepayId + nonceStr + timestamp);
        return new WxPrepay(prepayId, String.valueOf(timestamp), nonceStr,
                "prepay_id=" + prepayId, SIGN_TYPE_DEMO, paySign);
    }

    /**
     * 演示档位验签解密：<b>恒返回 {@code verified=true}</b>，且不解密。
     *
     * <p>⛔ <b>这是本档位最危险的一处</b>，见类注释的「禁止上生产」。
     * 之所以仍做成「恒通过」而非「抛异常」：演示闭环需要
     * 「下单 → 出票」这条链在本机跑通，若这里抛异常则演示无法进行。
     * 安全性改由<b>三重 profile 闸门</b>保障，而不是靠本方法的返回值。
     *
     * <p>副作用：把 body 缓存下来供本地排障（与 stub 同构）。
     */
    @Override
    public WxNotifyResult verifyAndDecrypt(Map<String, String> headers, String body) {
        this.lastNotifyBody = body;
        log.warn("演示档位 verifyAndDecrypt 恒返回验签通过（不验签、不解密），transactionBodyLength={}",
                body == null ? 0 : body.length());
        return WxNotifyResult.ok(body);
    }

    @Override
    public WxOrder queryOrder(String outTradeNo) {
        if (outTradeNo == null || outTradeNo.isBlank()) {
            return null;
        }
        // 与 stub 同构：统一返回「已支付」，让查单补票任务在演示态能走通。
        // 代价是演示态无法演练「用户没付钱」的场景。
        return new WxOrder(outTradeNo, TRANSACTION_ID_PREFIX + digest(outTradeNo), TRADE_STATE_SUCCESS);
    }

    @Override
    public WxRefundResult refund(String outTradeNo, String outRefundNo, long refundFee, long totalFee) {
        if (outRefundNo == null || outRefundNo.isBlank()) {
            return null;
        }
        // 受理语义：与真实微信一致（异步退款只回受理结果）
        return new WxRefundResult(outRefundNo, REFUND_STATUS_PROCESSING);
    }

    /**
     * 演示档位查退款：直接返回<b>成功</b>（与 {@link WxPayProviderStub} 同构）。
     *
     * <p>理由同桩：退款是异步的，若 {@code refund} 与 {@code queryRefund} 都回
     * PROCESSING，演示态就永远走不到「票券 VOIDED / 订单 REFUNDED」的终态，
     * 那条主路径无法被演示。这里模拟「微信很快处理完」。
     */
    @Override
    public WxRefundResult queryRefund(String outRefundNo) {
        if (outRefundNo == null || outRefundNo.isBlank()) {
            return null;
        }
        return new WxRefundResult(outRefundNo, REFUND_STATUS_SUCCESS);
    }

    // ==================== 联调辅助（仅演示档位） ====================

    /** 最近一次回调报文原文（无回调时为 {@code null}）。 */
    public String lastNotifyBody() {
        return lastNotifyBody;
    }

    /** 演示档位下的交易号（供构造报文时保持同一格式）。 */
    public String buildTransactionId(String outTradeNo) {
        return TRANSACTION_ID_PREFIX + digest(outTradeNo);
    }

    /** 演示档位下的通知 ID（{@code payment_record} 未落该字段，留作联调对照）。 */
    public String buildNotifyId() {
        return "demo_notify_" + randomHex(16);
    }

    /** 所属配置（供启动守门读取 provider 值）。 */
    public WxProperties getProperties() {
        return properties;
    }

    // ==================== 内部 ====================

    private String digest(String content) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            return HexFormat.of().formatHex(
                    md.digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            // 与 stub 同构：摘要不可用说明运行环境异常
            return "demo" + Math.abs(content.hashCode());
        }
    }

    private String randomHex(int length) {
        byte[] bytes = new byte[Math.max(1, length / 2)];
        ThreadLocalRandom.current().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
