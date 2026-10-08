package com.manzhan.domain.integration.wx;

import com.manzhan.domain.config.WxProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;

/**
 * 微信支付<b>真实实现</b>（{@code manzhan.wx.provider=real} 时启用）。
 *
 * <h3>★ 当前状态：<b>「显式失败」骨架</b>，尚未接入微信支付 SDK</h3>
 * <p>本类的 4 个方法<b>仍全部抛 {@link WxPayNotImplementedException}</b>，
 * 这是<b>刻意保留</b>的，不是遗漏。理由见 {@link #NOT_IMPLEMENTED} 的说明。
 *
 * <p>本轮相比原版<b>只做了零风险的部分</b>（DEMO-LOOP-DESIGN §6.1 移交清单里
 * 「<b>零资质依赖</b>」的那几项）：
 * <ol>
 *   <li>{@link WxProperties} 补齐 {@code apiV3Key / privateKeyPath / apiV3SerialNo}
 *       三个占位字段，且带<b>脱敏 toString</b>；</li>
 *   <li>{@link #missingConfig()} 从「只查 mchId」<b>补齐为 6 项</b>检查；</li>
 *   <li>构造时做 <b>fail-fast 自检</b>：{@code provider=real} 却缺配置 → 启动即失败
 *       （而不是等到用户点了支付才发现）；</li>
 *   <li>新增 {@link #readPrivateKey()}，把「读 PEM 文件」这一步真正跑通
 *       （文件不存在 / 不可读 → fail-fast），使「配了路径但文件没挂载」这类事故
 *       从运行时提前到启动时。</li>
 * </ol>
 *
 * <h3>为什么 4 个方法仍是骨架（而不是「假装成功」）</h3>
 * <p>实现这 4 个方法必须引入 {@code com.github.wechatpay-apiv3:wechatpay-java}，
 * 而<b>加依赖需要先经团队确认</b>（本轮硬约束第7 条）。
 * 在没有 SDK 的前提下，只有两种写法，<b>两种都是错的</b>：
 * <table border="1">
 *   <caption>两种写法的后果对比</caption>
 *   <tr><th>写法</th><th>后果</th></tr>
 *   <tr><td>抛异常（本类现状）</td>
 *       <td>误配 real 时「支付立刻失败」。<b>吵闹但安全</b>。</td></tr>
 *   <tr><td>返回假成功（如 prepay_id 填常量、verifyNotify 返 true）</td>
 *       <td>⛔ <b>比抛异常危险得多</b>：{@code verifyNotify} 返 true 等于
 *           「任何人都能构造支付成功回调 → 订单置PAID → 免费出票」；
 *           prepay_id 填假值则会让前端调起一个必然失败的支付弹窗，
 *           而日志里一切「正常」。<b>静默的资金安全漏洞。</b></td></tr>
 * </table>
 * <p>本项目在这条上的既有先例：{@link WxPayProviderStub} 的 {@code verifyNotify}
 * 恒返回 true，但那<b>只在 stub 档位</b>生效，且类注释里逐条写明了「绝不能出现在生产」。
 * {@code real} 档位没有这层「桩」语义豁免，因此宁可显式失败。
 *
 * <h3>资质到位后的实现清单（按此顺序做，每步都可独立验证）</h3>
 * <ol>
 *   <li><b>加依赖</b>（需团队确认）：
 *       {@code com.github.wechatpay-apiv3:wechatpay-java}。当前 {@code pom.xml}
 *       <b>无任何微信支付 SDK</b>（本轮已实测grep 确认），本类因此不引用其任何类型，
 *       保持 domain 层零 SDK 依赖（ARCHITECTURE-C-EXPANSION §A.4 的原意）。</li>
 *   <li>{@link #jsapiPrepay}：调 {@code POST /v3/pay/transactions/jsapi}，
 *       用 {@link #readPrivateKey()} 读到的商户私钥做 RSA-SHA256 签名，
 *       回调 {@code prepay_id}；再用 {@code apiV3Key} 对
 *       「{@code appId}\n{时间戳}\n{随机串}\n{prepay_id}\n」生成 {@code paySign}
 *       （前端 {@code wx.requestPayment} 所需）。</li>
 *   <li>{@link #verifyNotify}：<b>本项是资金安全边界</b>。用平台证书公钥
 *       （按 {@code apiV3SerialNo} 选取）校验 {@code Wechatpay-Signature}
 *       （HMAC-SHA256，密钥为 {@code apiV3Key}），并<b>解密</b>
 *       {@code Wechatpay-Serial} 对应的 AES-256-GCM 报文。
 *       ⛔ 绝不可返回 {@code true} 蒙混：失败必须返 {@code false}，
 *       让上层抛 40402 并返回 FAIL 触发微信重推。</li>
 *   <li>{@link #queryOrder}：调 {@code GET /v3/pay/transactions/out-trade-no/{outTradeNo}}。</li>
 *   <li>{@link #refund}：调 {@code POST /v3/refund/domestic/refunds}，
 *       {@code out_refund_no} 一般 = {@code refund_apply.refund_no}。</li>
 *   <li>回归 {@link com.manzhan.domain.order.service.PayService} 的五道防线
 *       （尤其「关单后补支付」分支在 stub 档位走不到，必须用真实报文验一次）。</li>
 * </ol>
 *
 * <p>凭据注入方式：yml 里<b>只准写 {@code ${ENV_VAR}} 占位符</b>，
 * 严禁明文（项目铁律，见 {@code application-prod.yml} 文件头）。
 */
@Component
@ConditionalOnProperty(prefix = "manzhan.wx", name = "provider", havingValue = "real")
public class WxPayProviderReal implements WxPayProvider {

    private static final Logger log = LoggerFactory.getLogger(WxPayProviderReal.class);

    /**
     * 未接入 SDK 时的统一异常消息。
     *
     * <p>刻意写得较长：运维在生产日志里看到这条消息时，
     * 应当<b>不需要翻代码</b>就知道「缺 SDK + 缺哪些配置 + 下一步做什么」。
     */
    static final String NOT_IMPLEMENTED =
            "微信支付真实实现尚未接入：需引入 com.github.wechatpay-apiv3:wechatpay-java "
                    + "并完成 4 个方法的实现（本类 Javadoc 有逐项清单）。"
                    + "在此之前 provider=real 会使支付链路立即失败——"
                    + "这是刻意的显式失败，不是缺陷；切勿用返回假成功的方式绕过。";

    /** 商户私钥 PEM 的最小长度（字节）：短于此值说明文件内容明显不完整 */
    private static final int PRIVATE_KEY_MIN_BYTES = 64;

    private final WxProperties properties;

    /**
     * 构造时做凭据 fail-fast 自检。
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
     * @throws IllegalStateException 凭据缺失或私钥文件不可读时抛出（fail-fast，拒绝启动）
     */
    public WxPayProviderReal(WxProperties properties) {
        this.properties = properties;
        String missing = missingConfig();
        if (missing != null) {
            throw new IllegalStateException(
                    "manzhan.wx.provider=real 但凭据配置不完整，缺失项：" + missing
                            + "。请在对应 profile 的 yml 中以 ${ENV_VAR} 占位符注入"
                            + "（严禁明文入库），或把 provider 改回 stub/demo。"
                            + "详见 WxPayProviderReal 类注释的资质到位清单。");
        }
        // 文件存在性再单独确认一次：missingConfig 只看「路径配了没」，
        // 而「路径配了但容器里没挂载文件」是更常见的一类部署失误
        String privateKey = readPrivateKey();
        log.info("微信支付真实实现已装载：mchId={}，私钥长度={} 字节（内容不打印）",
                properties.getMchId(), privateKey.length());
    }

    @Override
    public WxPrepay jsapiPrepay(String outTradeNo, long totalFee, String openid,
                                String description, String notifyUrl) {
        log.error("微信支付真实实现未接入，收到统一下单请求：outTradeNo={}", outTradeNo);
        throw new WxPayNotImplementedException("jsapiPrepay（JSAPI 统一下单）", NOT_IMPLEMENTED);
    }

    /**
     * 支付回调验签。
     *
     * <p><b>⚠️ 这里必须真实验签</b>：当前实现「直接抛异常」而非「返回 false」，
     * 是为了让误配 real 时的故障表现为「立即失败」，
     * 而不是被上层当成「验签通过」继续出票。
     *
     * <p>⚠️ 接入 SDK 后，此方法的<b>返回值</b>是资金安全边界：
     * 只有「签名匹配 <b>且</b> 密文解密成功 <b>且</b> 平台证书序列号对得上」
     * 三者同时成立才可返回 true。
     */
    @Override
    public boolean verifyNotify(Map<String, String> headers, String body) {
        log.error("微信支付真实实现未接入，收到支付回调；绝不能在未验签的情况下放行");
        throw new WxPayNotImplementedException("verifyNotify（回调验签）", NOT_IMPLEMENTED);
    }

    @Override
    public WxOrder queryOrder(String outTradeNo) {
        log.error("微信支付真实实现未接入，收到查单请求：outTradeNo={}", outTradeNo);
        throw new WxPayNotImplementedException("queryOrder（主动查单）", NOT_IMPLEMENTED);
    }

    @Override
    public WxRefundResult refund(String outTradeNo, String outRefundNo, long refundFee, long totalFee) {
        log.error("微信支付真实实现未接入，收到退款请求：outRefundNo={}", outRefundNo);
        throw new WxPayNotImplementedException("refund（申请退款）", NOT_IMPLEMENTED);
    }

    // ==================== 凭据自检 ====================

    /**
     * 凭据配置完整性自检（供启动时快速失败）。
     *
     * <p>相比原版（只查 {@code mchId}）补齐为<b> 6 项</b>，
     * 每项都对应「切real 后忘记配」的高频事故：
     * <ol>
     *   <li>{@code mchId}：商户号，漏配则所有 API 调用都404；</li>
     *   <li>{@code appId}：小程序 AppID，漏配则 JSAPI 下单被拒；</li>
     *   <li>{@code apiV3Key}：漏配则既无法签名也无法验签（<b>最关键的一项</b>）；</li>
     *   <li>{@code privateKeyPath}：漏配则无法请求签名；</li>
     *   <li>{@code privateKeyPath} 指向的文件<b>实际可读</b>：路径配了但没挂载；</li>
     *   <li>{@code apiV3SerialNo}：漏配则无法选出平台证书解密回调。</li>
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
            return "manzhan.wx.api-v3-serial-no（平台证书序列号）";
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
     * <p><b>为什么这一步值得单独抽出来</b>：它把「路径配了但容器里没挂载文件」
     * 这一类<b>部署失误</b>从「首次支付时才发现」提前到「服务启动时」。
     * 文件内容<b>绝不进日志</b>（只打长度）。
     *
     * <p>本轮<b>刻意不解析 PEM 内容</b>（不生成 {@code PrivateKey} 对象）：
     * 那需要 {@code KeyFactory} + PKCS#8 解码，而 SDK 到位后
     * {@code wechatpay-java} 会自行加载并解析。此处只做「文件可读 + 长度合理」的
     * 基础校验 —— 它已能覆盖绝大多数部署失误，且不引入任何 SDK 依赖。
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

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /**
     * 供未来「请求签名」实现复用的摘要工具（当前未调用，避免无用代码）。
     *
     * <p>刻意保留为私有静态方法而非删除：SDK 接入时它是必需的一环，
     * 而现在删掉、接入时再写一遍，反而更容易写错。
     *
     * @param content 待摘要内容
     * @return 十六进制小写摘要
     */
    static String sha256Hex(String content) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            // SHA-256 是 JDK 必备算法，走到这里说明运行环境异常
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }
}