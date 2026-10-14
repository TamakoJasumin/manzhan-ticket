package com.manzhan.domain.integration.wx;

import com.manzhan.domain.config.WxProperties;
import com.wechat.pay.java.core.RSAAutoCertificateConfig;
import com.wechat.pay.java.core.exception.ValidationException;
import com.wechat.pay.java.core.notification.NotificationParser;
import com.wechat.pay.java.core.notification.RequestParam;
import com.wechat.pay.java.core.util.GsonUtil;
import com.wechat.pay.java.service.payments.jsapi.JsapiServiceExtension;
import com.wechat.pay.java.service.payments.jsapi.model.Amount;
import com.wechat.pay.java.service.payments.jsapi.model.Payer;
import com.wechat.pay.java.service.payments.jsapi.model.PrepayRequest;
import com.wechat.pay.java.service.payments.jsapi.model.PrepayWithRequestPaymentResponse;
import com.wechat.pay.java.service.payments.jsapi.model.QueryOrderByOutTradeNoRequest;
import com.wechat.pay.java.service.payments.model.Transaction;
import com.wechat.pay.java.service.refund.RefundService;
import com.wechat.pay.java.service.refund.model.AmountReq;
import com.wechat.pay.java.service.refund.model.CreateRequest;
import com.wechat.pay.java.service.refund.model.QueryByOutRefundNoRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * 微信支付<b>真实实现</b>（{@code manzhan.wx.provider=real} 时启用）。
 *
 * <h3>★ 2026-10-14：已接入微信支付 APIv3 官方 SDK</h3>
 * <p>本类此前是「显式失败骨架」，四个方法全抛 {@link WxPayNotImplementedException}。
 * 现已接入 {@code com.github.wechatpay-apiv3:wechatpay-java:0.2.17} 并完成全部实现。
 *
 * <h3>三个刻意的设计取舍</h3>
 * <ol>
 *   <li><b>构造期 fail-fast + 一次性建连</b>：SDK 配置在构造器里建立，
 *       它包含一次<b>联网下载微信支付平台证书</b>的动作，失败即抛异常让服务起不来。
 *       理由：把「密钥配错 / 网络不通 / 商户号无效」这类事故从
 *       「用户点了支付才发现」提前到「部署时立即可见」。
 *       代价是本类<b>不能在没有真实凭据的环境被实例化</b> —— 但它由
 *       {@code provider=real} 条件装配，本地 stub / 演示档位不会走到这里。</li>
 *   <li><b>用 {@code RSAAutoCertificateConfig} 而非手工加载平台证书</b>：
 *       它会自动下载并按 60 分钟周期<b>轮换</b>平台证书。
 *       平台证书是会过期的，手工维护序列号是这类接入最常见的故障源。</li>
 *   <li><b>验签与解密绑定在一个方法里</b>（{@link #verifyAndDecrypt}）：
 *       不提供「只验签」或「只解密」的入口。这两个动作在资金安全上不可分割，
 *       拆开就等于给出「验签过了但没解密」或「解密了但没验签」的错误用法。</li>
 * </ol>
 *
 * <h3>⚠️ 配置项命名的一处历史遗留订正</h3>
 * <p>{@code manzhan.wx.api-v3-serial-no} 此前在 {@link WxProperties} 中被注释为
 * 「微信支付<b>平台</b>证书序列号」。实际 SDK 的
 * {@code RSAAutoCertificateConfig.Builder.merchantSerialNumber()} 要的是
 * <b>商户证书序列号</b>（商户 API 证书的序列号，在商户平台可见，用于<b>请求</b>签名）；
 * 平台证书由 SDK 自动获取，<b>不需要也不应该手工配置</b>。
 * 配置键名保持不变以免影响既有部署，但语义已订正。
 *
 * <p>凭据注入方式：yml 里<b>只准写 {@code ${ENV_VAR}} 占位符</b>，
 * 严禁明文（项目铁律，见 {@code application-prod.yml} 文件头）。
 */
@Component
@ConditionalOnProperty(prefix = "manzhan.wx", name = "provider", havingValue = "real")
public class WxPayProviderReal implements WxPayProvider {

    private static final Logger log = LoggerFactory.getLogger(WxPayProviderReal.class);

    /** 商户私钥 PEM 的最小长度（字节）：短于此值说明文件内容明显不完整 */
    private static final int PRIVATE_KEY_MIN_BYTES = 64;

    /** 人民币币种代码（微信金额字段要求显式指定）。 */
    private static final String CURRENCY_CNY = "CNY";

    /** 小程序调起支付参数中 {@code package} 字段的前缀。 */
    private static final String PACKAGE_PREPAY_PREFIX = "prepay_id=";

    /** 回调签名相关请求头（与 {@code PayNotifyController} 收集的一致）。 */
    private static final String HEADER_SERIAL = "Wechatpay-Serial";
    private static final String HEADER_TIMESTAMP = "Wechatpay-Timestamp";
    private static final String HEADER_NONCE = "Wechatpay-Nonce";
    private static final String HEADER_SIGNATURE = "Wechatpay-Signature";

    private final WxProperties properties;

    /** 验签+解密解析器（线程安全，SDK 建议全局复用）。 */
    private final NotificationParser notificationParser;

    /** JSAPI 服务：下单 + 查单，同时提供前端调起支付所需参数的生成。 */
    private final JsapiServiceExtension jsapiService;

    /** 退款服务：申请退款 + 查询退款结果。 */
    private final RefundService refundService;

    /**
     * 构造时做凭据 fail-fast 自检，并建立 SDK 配置（含平台证书下载）。
     *
     * <p><b>为什么在构造器里查而不在每次调用时查</b>：
     * 「切 real 后忘记配密钥」这类事故，如果留到运行时才炸，会表现为
     * 「用户点了支付、报了个看不懂的错」，排查成本极高；
     * 改成构造期检查后，它表现为「服务根本起不来，日志里直接列出缺哪几项」，
     * <b>把事故从「线上用户可感知」提前到「部署时立即可见」</b>。
     *
     * <p>本类由 {@code @ConditionalOnProperty(havingValue = "real")} 控制，
     * <b>只有 provider=real 时才会被实例化</b>，故这段检查不会影响 stub / demo 档位。
     *
     * @param properties 微信配置（由 domain 扫描注入）
     * @throws IllegalStateException 凭据缺失、私钥不可读或 SDK 初始化失败时抛出（fail-fast，拒绝启动）
     */
    public WxPayProviderReal(WxProperties properties) {
        this.properties = properties;
        String missing = missingConfig();
        if (missing != null) {
            throw new IllegalStateException(
                    "manzhan.wx.provider=real 但凭据配置不完整，缺失项：" + missing
                            + "。请在对应 profile 的 yml 中以 ${ENV_VAR} 占位符注入"
                            + "（严禁明文入库），或把 provider 改回 stub/demo。");
        }
        // 文件存在性再单独确认一次：missingConfig 只看「路径配了没」，
        // 而「路径配了但容器里没挂载文件」是更常见的一类部署失误
        String privateKey = readPrivateKey();
        log.info("微信支付真实实现正在装载：mchId={}，私钥长度={} 字节（内容不打印）",
                properties.getMchId(), privateKey.length());

        // ---- SDK 配置：这一步会联网下载平台证书，失败即 fail-fast ----
        RSAAutoCertificateConfig config;
        try {
            config = new RSAAutoCertificateConfig.Builder()
                    .merchantId(properties.getMchId().trim())
                    .privateKeyFromPath(properties.getPrivateKeyPath().trim())
                    // 注意：这里是**商户证书序列号**（用于请求签名），不是平台证书序列号
                    .merchantSerialNumber(properties.getApiV3SerialNo().trim())
                    .apiV3Key(properties.getApiV3Key())
                    .build();
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "微信支付 SDK 初始化失败：通常是 mchId / 商户私钥 / 商户证书序列号 / APIv3 密钥 "
                            + "其中一项有误，或当前网络无法访问微信支付接口下载平台证书。"
                            + "原始错误：" + ex.getMessage(), ex);
        }
        this.notificationParser = new NotificationParser(config);
        this.jsapiService = new JsapiServiceExtension.Builder().config(config).build();
        this.refundService = new RefundService.Builder().config(config).build();
        log.info("微信支付真实实现已装载完成（平台证书已就绪，SDK 将自动轮换）。");
    }

    // ==================== 下单 ====================

    /**
     * JSAPI 统一下单。
     *
     * <p>用 SDK 的 {@code prepayWithRequestPayment} 而非裸的 {@code prepay}：
     * 前者直接返回小程序 {@code wx.requestPayment} 所需的<b>全部</b>参数（含 {@code paySign}），
     * 后者只返回 {@code prepay_id}，签名串需要自行拼接
     * （{@code appId\ntimeStamp\nnonceStr\npackage\n} + RSA-SHA256）—— 那是一处极易写错的地方。
     */
    @Override
    public WxPrepay jsapiPrepay(String outTradeNo, long totalFee, String openid,
                                String description, String notifyUrl) {
        PrepayRequest request = new PrepayRequest();
        request.setAppid(properties.getAppId().trim());
        request.setMchid(properties.getMchId().trim());
        request.setDescription(description);
        request.setOutTradeNo(outTradeNo);
        request.setNotifyUrl(notifyUrl);

        Amount amount = new Amount();
        // 微信 amount.total 是 Integer（单位：分）。toIntExact 在金额异常巨大时抛异常，
        // 比静默截断成一个错误金额安全。
        amount.setTotal(Math.toIntExact(totalFee));
        amount.setCurrency(CURRENCY_CNY);
        request.setAmount(amount);

        Payer payer = new Payer();
        payer.setOpenid(openid);
        request.setPayer(payer);

        PrepayWithRequestPaymentResponse response = jsapiService.prepayWithRequestPayment(request);
        String packageVal = response.getPackageVal();
        return new WxPrepay(stripPrepayPrefix(packageVal), response.getTimeStamp(),
                response.getNonceStr(), packageVal, response.getSignType(), response.getPaySign());
    }

    // ==================== 回调验签 + 解密 ====================

    /**
     * 支付回调<b>验签 + 解密</b>。
     *
     * <p>SDK 的 {@code NotificationParser.parse} 一步完成两件事：
     * 用 {@code Wechatpay-Serial} 对应的<b>平台证书公钥</b>做 RSA-SHA256 验签，
     * 再用 APIv3 密钥对 {@code resource} 做 AES-256-GCM 解密并反序列化。
     * 任一环节失败都会抛 {@link ValidationException}（验签不过）
     * 或 {@code MalformedMessageException}（报文/密文异常）。
     *
     * <p><b>返回值把 SDK 对象转回明文 JSON</b>：下游
     * （{@code PayNotifyController#parsePayload} 与 {@code PayService}）消费的是
     * 微信原生字段格式的 JSON 字符串。用 SDK 自带的 {@code GsonUtil.toJson}
     * 序列化 {@code Transaction} 得到的正是该格式（字段名带下划线、{@code amount} 为嵌套对象），
     * 且不会把 gson 类型暴露到本模块的编译期。
     *
     * <p>⚠️ 验证的是「微信给的报文」，因此 {@code body} 必须是<b>原始字符串</b>，
     * 不能是反序列化后再序列化的结果（字段顺序与空白会变，签名对不上）。
     */
    @Override
    public WxNotifyResult verifyAndDecrypt(Map<String, String> headers, String body) {
        if (headers == null || body == null || body.isBlank()) {
            log.error("支付回调缺少报文或签名头，拒绝；bodyLength={}",
                    body == null ? 0 : body.length());
            return WxNotifyResult.rejected();
        }
        RequestParam requestParam = new RequestParam.Builder()
                .serialNumber(header(headers, HEADER_SERIAL))
                .timestamp(header(headers, HEADER_TIMESTAMP))
                .nonce(header(headers, HEADER_NONCE))
                .signature(header(headers, HEADER_SIGNATURE))
                .body(body)
                .build();
        try {
            Transaction transaction = notificationParser.parse(requestParam, Transaction.class);
            return WxNotifyResult.ok(GsonUtil.toJson(transaction));
        } catch (ValidationException ex) {
            // 验签不通过：不可放行。返回 rejected 让上层抛 40402 并回 FAIL 触发微信重推。
            log.error("支付回调验签失败：{}", ex.getMessage());
            return WxNotifyResult.rejected();
        } catch (Exception ex) {
            // 解密失败 / 报文结构异常 / 平台证书未就绪等，一律按「不可信」处理
            log.error("支付回调解密或解析失败：{}", ex.getMessage(), ex);
            return WxNotifyResult.rejected();
        }
    }

    // ==================== 查单 ====================

    @Override
    public WxOrder queryOrder(String outTradeNo) {
        QueryOrderByOutTradeNoRequest request = new QueryOrderByOutTradeNoRequest();
        request.setOutTradeNo(outTradeNo);
        request.setMchid(properties.getMchId().trim());
        Transaction transaction = jsapiService.queryOrderByOutTradeNo(request);
        return new WxOrder(
                transaction.getOutTradeNo(),
                transaction.getTransactionId(),
                transaction.getTradeState() == null ? null : transaction.getTradeState().name());
    }

    // ==================== 退款 ====================

    /**
     * 申请退款。
     *
     * <p>返回的是<b>受理结果</b>：微信退款多数异步完成，此处常见
     * {@code status=PROCESSING}，需要靠 {@link #queryRefund} 轮询到终态。
     * 调用方（退款执行链路）必须据此设计重试，不能把「受理成功」当成「退款成功」。
     */
    @Override
    public WxRefundResult refund(String outTradeNo, String outRefundNo, long refundFee, long totalFee) {
        CreateRequest request = new CreateRequest();
        request.setOutTradeNo(outTradeNo);
        request.setOutRefundNo(outRefundNo);

        AmountReq amount = new AmountReq();
        amount.setRefund(refundFee);
        amount.setTotal(totalFee);
        amount.setCurrency(CURRENCY_CNY);
        request.setAmount(amount);

        com.wechat.pay.java.service.refund.model.Refund refund = refundService.create(request);
        return new WxRefundResult(refund.getOutRefundNo(), statusName(refund));
    }

    @Override
    public WxRefundResult queryRefund(String outRefundNo) {
        QueryByOutRefundNoRequest request = new QueryByOutRefundNoRequest();
        request.setOutRefundNo(outRefundNo);
        com.wechat.pay.java.service.refund.model.Refund refund =
                refundService.queryByOutRefundNo(request);
        return new WxRefundResult(refund.getOutRefundNo(), statusName(refund));
    }

    // ==================== 凭据自检 ====================

    /**
     * 凭据配置完整性自检（供启动时快速失败）。
     *
     * <p>逐项对应「切 real 后忘记配」的高频事故：
     * <ol>
     *   <li>{@code mchId}：商户号，漏配则所有 API 调用都 404；</li>
     *   <li>{@code appId}：小程序 AppID，漏配则 JSAPI 下单被拒；</li>
     *   <li>{@code apiV3Key}：漏配则既无法签名也无法解密回调（<b>最关键的一项</b>）；</li>
     *   <li>{@code privateKeyPath}：漏配则无法请求签名；</li>
     *   <li>{@code privateKeyPath} 指向的文件<b>实际可读</b>：路径配了但没挂载；</li>
     *   <li>{@code apiV3SerialNo}：<b>商户证书序列号</b>，漏配则 SDK 无法构造 Config。</li>
     * </ol>
     *
     * @return 首个缺失项的描述（形如 {@code "manzhan.wx.api-v3-key"}，可能附带原因）；
     *         全部就绪返回 {@code null}
     */
    public String missingConfig() {
        if (properties == null) {
            return "manzhan.wx（配置 Bean 未注入）";
        }
        if (isBlank(properties.getMchId())) {
            return "manzhan.wx.mch-id（商户号）";
        }
        if (isBlank(properties.getAppId())) {
            return "manzhan.wx.app-id（小程序 AppID）";
        }
        if (isBlank(properties.getApiV3Key())) {
            return "manzhan.wx.api-v3-key（APIv3 密钥，敏感，32 字节）";
        }
        if (isBlank(properties.getPrivateKeyPath())) {
            return "manzhan.wx.private-key-path（商户私钥文件路径）";
        }
        if (isBlank(properties.getApiV3SerialNo())) {
            return "manzhan.wx.api-v3-serial-no（商户证书序列号）";
        }
        // 路径配了但文件读不到：单独报，否则错误信息会误导去检查 yml
        try {
            readPrivateKey();
        } catch (IllegalStateException ex) {
            return "manzhan.wx.private-key-path 指向的文件不可用（" + ex.getMessage() + "）";
        }
        return null;
    }

    /**
     * 读取并校验商户私钥 PEM 文件内容。
     *
     * <p>它把「路径配了但容器里没挂载文件」这一类<b>部署失误</b>
     * 从「首次支付时才发现」提前到「服务启动时」。
     * 文件内容<b>绝不进日志</b>（只打长度）。
     *
     * <p>这里只做「文件可读 + 长度合理」的基础校验，不解析 PEM 内容 ——
     * 真正的加载与解析由 SDK 完成（{@code privateKeyFromPath}）。
     *
     * @return PEM 文件全文
     * @throws IllegalStateException 文件不存在 / 不可读 / 内容明显不完整时抛出
     */
    private String readPrivateKey() {
        String path = properties == null ? null : properties.getPrivateKeyPath();
        if (isBlank(path)) {
            throw new IllegalStateException("未配置 manzhan.wx.private-key-path");
        }
        Path file = Path.of(path.trim());
        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException("私钥文件不存在或不是普通文件：" + path);
        }
        if (!Files.isReadable(file)) {
            throw new IllegalStateException("私钥文件不可读（权限不足）：" + path);
        }
        String content;
        try {
            content = Files.readString(file, StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new IllegalStateException("私钥文件读取失败：" + path + "（" + ex.getMessage() + "）");
        }
        if (content.isBlank() || content.length() < PRIVATE_KEY_MIN_BYTES) {
            throw new IllegalStateException(
                    "私钥文件内容明显不完整（长度 " + content.length() + " 字节）：" + path);
        }
        return content;
    }

    // ==================== 内部工具 ====================

    /** 从 {@code prepay_id=xxx} 中取出 {@code xxx}；格式不符时原样返回。 */
    private static String stripPrepayPrefix(String packageVal) {
        if (packageVal == null) {
            return null;
        }
        return packageVal.startsWith(PACKAGE_PREPAY_PREFIX)
                ? packageVal.substring(PACKAGE_PREPAY_PREFIX.length())
                : packageVal;
    }

    /** 取退款状态名；SDK 返回 null 时给出 null（由上层判定为不可信）。 */
    private static String statusName(com.wechat.pay.java.service.refund.model.Refund refund) {
        return refund.getStatus() == null ? null : refund.getStatus().name();
    }

    /**
     * 取请求头（大小写不敏感）。
     *
     * <p>Servlet 容器的 {@code getHeader} 已大小写不敏感，但本方法接收的是
     * {@code PayNotifyController} 收集好的 Map，其 key 由该 Controller 固定书写，
     * 故这里再做一次宽松查找以防御不同容器/代理的大小写改写。
     */
    private static String header(Map<String, String> headers, String name) {
        String direct = headers.get(name);
        if (direct != null) {
            return direct;
        }
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
