package com.manzhan.domain.ticket.service;

import com.manzhan.common.error.BizException;
import com.manzhan.domain.config.CryptoProperties;
import com.manzhan.domain.crypto.SensitiveCrypto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 凭证二维码签名串服务（契约附录 8.2）。
 *
 * <p><b>三段式格式</b>（票券与通行证共用，靠 {@code k} 区分）：
 * <pre>
 *   payload    = {v, t, k, e}          （v=版本号, t=凭证码, k=类型, e=过期 epoch 秒）
 *   signContent = "{v}.{t}.{k}.{e}"     （定长数值 + 不可控字符，拼接口径唯一）
 *   signature   = Base64Url(HMAC-SHA256(signContent, qr.sign.secret))
 *   qrToken     = Base64Url(JSON(payload)) + "." + signature
 * </pre>
 *
 * <p><b>为什么 payload 要 Base64Url 编码后再拼签名</b>：签的是<b>字段值序列</b>而非 JSON 串，
 * 这样 JSON 的空格 / 键序 / 转义差异不会导致验签失败；同时 {@code qr_token VARCHAR(128)}
 * 的长度约束要求 base64 而非明文 JSON。
 *
 * <p><b>三条安全设计</b>：
 * <ol>
 *   <li><b>常量时间比较</b>（{@link SensitiveCrypto#constantTimeEquals}）：
 *       逐字符 {@code equals} 会在首个不同字符处提前返回，攻击者可通过响应时间
 *       逐字节爆破签名。必须用 {@code MessageDigest.isEqual}。</li>
 *   <li><b>{@code e} 过期戳进签名</b>：过期时间被篡改会导致签名不匹配，
 *       攻击者无法把过期码「延长」成长期有效。</li>
 *   <li><b>密钥独立于 JWT</b>：二维码密钥泄漏只影响核销伪造，不影响登录态安全；
 *       反之亦然，故不复用（{@link CryptoProperties#getQrSignSecret()}）。</li>
 * </ol>
 *
 * <p><b>版本号</b>：补发时 {@code v + 1}，核销端比对 {@code v == ticket.qr_version}，
 * 旧码立即失效 —— 这是「补发」能作废旧码的机制基础。
 *
 * <h3>⛔ demo 档位的独立签名盐（D-4 合规加固）</h3>
 * <p><b>要解决的问题</b>：本类的 {@code qr_token} 是用
 * {@link CryptoProperties#getQrSignSecret()} HMAC 签名的。若演示票与生产票用<b>同一个盐</b>，
 * 那么演示票的签名在生产核销端<b>同样能验通</b> —— 有人把演示票拿到真实核销台
 * 扫一下即可「核销成功」，即 D-4 所述的< b>假票核销</b>事故面。
 * <p><b>加固手段</b>：{@code demo} profile 改用独立盐
 * {@link CryptoProperties#getDemoQrSignSecret()}（{@code MANZHAN_DEMO_QR_SIGN_SECRET}）。
 * 由于 {@code manzhan-api-admin} <b>不存在 application-demo.yml</b>，
 * 核销端永远不跑 demo profile、永远用生产盐 ⇒ <b>跨档位验签必然失败</b>
 * （HMAC 输出随密钥变化，无可用「兼容模式」绕过）。
 * <p><b>三条纪律</b>：
 * <ol>
 *   <li><b>不提供内置 demo 默认盐</b>：缺失即<b>启动失败</b>（fail-fast），
 *       而不是静默回落到生产盐 —— 后者会让加固「看起来做了、实际没做」；</li>
 *   <li><b>断言 demo 盐 ≠ 生产盐</b>：配成同一个值时拒绝启动，
 *       杜绝「注入时手滑复制了生产值」这一最可能的失效方式；</li>
 *   <li><b>只用 profile 判断，不用支付渠道/provider</b>（见 {@link #resolveSignSecret}）。</li>
 * </ol>
 * <p><b>⚠️ 当前核销链路的已知缺口（不属本次改动范围）</b>：
 * {@link #verify} 目前<b>尚无生产调用方</b>，
 * {@code VerifyService.verify} 走的是 {@code WHERE qr_token = ?}
 * <b>精确匹配</b>（其注释「验签待签名组件落地，当前按精确匹配」即指此）。
 * 因此本类加盐后，<b>核销端要真正「验签失败」仍需接入 {@link #verify}</b>；
 * 但独立盐是这条链路接入时的<b>必要前置</b>，
 * 且此刻已消除「演示票与生产票签名不可区分」这一根因。
 */
@Service
public class QrTokenService {

    private static final Logger log = LoggerFactory.getLogger(QrTokenService.class);

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    /** Base64Url 编码器（无填充，符合 URL 安全场景） */
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();

    /** Base64Url 解码器（必须与编码器同为「无填充」模式，否则尾部 {@code =} 处理不一致） */
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();

    /** 凭证类型：票券 */
    public static final String KIND_TICKET = "TICKET";

    /** 凭证类型：通行证 */
    public static final String KIND_PASS = "PASS";

    /**
     * ⛔唯一允许使用「演示独立盐」的 profile 名（DEMO-LOOP-DESIGN §7.4 D-4）。
     *
     * <p>与 {@code WxPayProviderDemo.REQUIRED_PROFILE} 同名同义：
     * 二者都是「演示档位的唯一通行证」，只是守的东西不同
     * （一个守支付验签放宽，一个守二维码签名可被真实核销）。
     */
    public static final String DEMO_PROFILE = "demo";

    /** 默认有效期（秒）：qr_token 必填e 字段，缺省给 1 天，避免调用方漏传 */
    private static final long DEFAULT_TTL_SECONDS = 86400L;

    /** payload 字段名（保持与契约示例一致，便于排障对照） */
    private static final String FIELD_VERSION = "v";
    private static final String FIELD_CODE = "t";
    private static final String FIELD_KIND = "k";
    private static final String FIELD_EXPIRE = "e";

    private final CryptoProperties properties;

    /**
     * 本进程实际使用的签名盐（构造时按profile 定死，运行期不可变）。
     *
     * <p><b>为什么不在 {@link #sign} 里每次读properties</b>：那样虽然也能取到对的盐，
     * 但「用哪个盐」就退化成每次签名的隐式判断；定成final 字段后，
     * 一个进程的生命周期内盐不可能变，跨档位混签在结构上就不可能发生。
     */
    private final String activeSignSecret;

    /**
     * 构造时选定签名盐，并对 demo 档位做 fail-fast 断言。
     *
     * @param properties     密钥配置
     * @param activeProfiles 当前激活 profile（{@code ${spring.profiles.active}}）
     * @throws IllegalStateException demo 档位下演示盐缺失、或与生产盐相同（拒绝启动）
     */
    public QrTokenService(CryptoProperties properties,
                           @Value("${spring.profiles.active:}") String activeProfiles) {
        this.properties = properties;
        this.activeSignSecret = resolveSignSecret(properties, activeProfiles);
    }

    /**
     * 按profile 选定签名盐。
     *
     * <p><b>选择规则（唯一分支，grep 即得全貌）</b>：
     * <pre>
     *   profile 含 demo →用 demo-qr-sign-secret（缺失/与生产同值 ⇒ 拒绝启动）
     *   其他 profile     → 用 qr-sign-secret（生产行为，与改动前逐字节一致）
     * </pre>
     *
     * <p><b>为什么用「profile」而不是「支付渠道/provider」</b>（闸 1硬性要求）：
     * 支付渠道回答的是「钱怎么收」，二维码签名回答的是「这张票能不能被核销」，
     * 两者是<b>正交</b>concern。demo 库的票也可能走 stub 支付、
     * 生产库里未来也可能有别的免支付活动 ⇒ 用 provider 判断会让安全属性
     * 随支付配置漂移。profile 是<b>部署维度</b>，与「这张票属于哪个环境」一一对应，
     * 是唯一能承载此语义的显式开关。
     *
     * <p><b>为什么不选方案 B（签名串加环境前缀）</b>：那需要核销端校验前缀，
     * 而核销端在 {@code manzhan-api-admin}（本轮禁改）⇒ 必须改管理端才能拦住，
     * 且前缀是明文可见的，只能防「误扫」防不了「有人刻意构造」。
     * 盐值隔离则是<b>密码学层面</b>的：不懂密钥就构造不出合法签名。
     */
    private static String resolveSignSecret(CryptoProperties props, String activeProfiles) {
        String[] profiles = activeProfiles == null ? new String[0] : activeProfiles.split(",");
        boolean demo = Arrays.stream(profiles)
                .map(String::trim)
                .anyMatch(DEMO_PROFILE::equalsIgnoreCase);

        String prodSecret = props.getQrSignSecret();
        if (!demo) {
            // 非 demo 档位：与改动前完全一致，不做任何额外校验、不改变任何行为
            return prodSecret;
        }

        // ---- 以下仅 demo profile 才会走到 ----
        String demoSecret = props.getDemoQrSignSecret();
        if (demoSecret == null || demoSecret.isBlank()) {
            throw new IllegalStateException(String.format(
                    "profile=demo 但 manzhan.crypto.demo-qr-sign-secret 未配置。"
                            + "演示票必须使用独立签名盐（DEMO-LOOP-DESIGN §7.4 D-4），"
                            + "否则演示票的qr_token 在生产核销端可以验签通过，"
                            + "存在「假票被真实核销」事故面。"
                            + "请注入环境变量 MANZHAN_DEMO_QR_SIGN_SECRET，"
                            + "且其值必须与生产 MANZHAN_CRYPTO_QR_SIGN_SECRET 不同。"
                            + "（此处刻意不提供内置默认值：静默回落到生产盐 = 加固形同虚设）",
                    activeProfiles));
        }
        if (demoSecret.equals(prodSecret)) {
            throw new IllegalStateException(String.format(
                    "profile=demo 且 manzhan.crypto.demo-qr-sign-secret 与生产 qr-sign-secret "
                            + "取值相同 —— 二者必须不同，否则演示票仍可在生产核销端验签通过，"
                            + "D-4 加固等于没做。请为 MANZHAN_DEMO_QR_SIGN_SECRET 注入独立随机值。",
                    activeProfiles));
        }
        log.warn("⛔⛔ 二维码签名【演示独立盐】已启用（profile=demo）："
                + "本环境签发的 qr_token 使用与生产不同的盐，"
                + "拿到真实核销端（prod/real，永远不跑 demo profile）验签【必然失败】。"
                + "这是有意为之，不是故障 —— 演示票在技术上不可能被真实核销。");
        return demoSecret;
    }

    // ==================== 签名 ====================

    /**
     * 生成二维码签名串。
     *
     * @param version    版本号（{@code ticket.qr_version}，补发时 +1）
     * @param code       凭证码（{@code ticket_no} / {@code pass_no}，核销点查键）
     * @param kind       凭证类型（{@link #KIND_TICKET} / {@link #KIND_PASS}）
     * @param expireAtEpoch 过期时间戳（秒）；≤ 0 时用「当前时间 + 1 天」
     * @return {@code Base64Url(payload) + "." + signature}
     * @throws BizException 参数非法
     */
    public String sign(int version, String code, String kind, long expireAtEpoch) {
        if (code == null || code.isBlank()) {
            throw new BizException(40002, "凭证码不能为空");
        }
        if (kind == null || kind.isBlank()) {
            throw new BizException(40002, "凭证类型不能为空");
        }
        long expire = expireAtEpoch > 0 ? expireAtEpoch
                : Instant.now().plusSeconds(DEFAULT_TTL_SECONDS).getEpochSecond();

        // 字段顺序固定（LinkedHashMap），保证 payload 序列化结果稳定
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put(FIELD_VERSION, version);
        payload.put(FIELD_CODE, code);
        payload.put(FIELD_KIND, kind);
        payload.put(FIELD_EXPIRE, expire);

        String payloadJson = toJson(payload);
        String payloadB64 = URL_ENCODER.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        String signContent = signContent(version, code, kind, expire);
        return payloadB64 + "." + sign(signContent);
    }

    /** 票券二维码快捷入口。 */
    public String signTicket(String ticketNo, int qrVersion, long expireAtEpoch) {
        return sign(qrVersion, ticketNo, KIND_TICKET, expireAtEpoch);
    }

    /** 通行证二维码快捷入口。 */
    public String signPass(String passNo, int qrVersion, long expireAtEpoch) {
        return sign(qrVersion, passNo, KIND_PASS, expireAtEpoch);
    }

    // ==================== 验签 ====================

    /**
     * 校验二维码签名串（向后兼容入口）。
     *
     * <p>返回 {@code null} 表示「验签失败」或「已过期」——历史上两者混为一谈，
     * 调用方统一按 40510 处理。需要区分时请用 {@link #verifyOutcome}。
     *
     * @param token 二维码串
     * @return 解析结果；验签失败或过期返回 {@code null}
     */
    public QrPayload verify(String token) {
        VerifyOutcome outcome = verifyOutcome(token);
        return outcome instanceof VerifyOutcome.Valid v ? v.payload() : null;
    }

    /**
     * 二维码验签结果（细分「无效签名」与「已过期」）。
     *
     * <p><b>为什么要有它</b>：{@link #verify} 历史返回 {@code null} 把二者混为一谈，
     * 导致现场分不清「码输错」（40510）与「票过期」（40514）。本方法把三态拆开，
     * 但保留 {@link #verify} 的 {@code null} 语义以兼容 {@code PassVerifyService}
     * （通行证侧仍按「不存在」统一处理，不泄露码是否合法）。
     */
    public sealed interface VerifyOutcome
            permits VerifyOutcome.Valid, VerifyOutcome.Invalid, VerifyOutcome.Expired {
        /** 验签通过且未过期；携带可信 {@code payload}（{@code version} 等字段此时才可信）。 */
        record Valid(QrPayload payload) implements VerifyOutcome {}
        /** 格式不可解析 / 验签失败（= 历史 {@link #verify} 返回 {@code null} 的大部分情况）。 */
        record Invalid() implements VerifyOutcome {}
        /** 签名有效，但 {@code e} 过期戳已过期。 */
        record Expired() implements VerifyOutcome {}
    }

    /**
     * 校验二维码签名串并返回结构化结果（{@link #verify} 的精细化版本）。
     *
     * <p>三道校验，缺一不可：格式可解析 → 签名常量时间比对通过 → 未过期。
     * 版本号比对不在此处做——核销服务需拿到 {@code version} 才能与
     * {@code ticket.qr_version} 比对，而 {@code version} 只验签通过后才可信。
     *
     * @param token 二维码串
     * @return 三态结果
     */
    public VerifyOutcome verifyOutcome(String token) {
        if (token == null || token.isBlank()) {
            return new VerifyOutcome.Invalid();
        }
        String[] parts = token.split("\\.");
        if (parts.length != 2) {
            return new VerifyOutcome.Invalid();
        }
        QrPayload payload = parsePayload(parts[0]);
        if (payload == null) {
            return new VerifyOutcome.Invalid();
        }
        String expected = sign(signContent(payload.version(), payload.code(), payload.kind(),
                payload.expireAtEpoch()));
        if (!SensitiveCrypto.constantTimeEquals(expected, parts[1])) {
            // 验签失败不打印 token 本身 —— 那是凭证，逐字打日志等于泄漏
            log.warn("二维码验签失败：kind={}, code={}", payload.kind(), payload.code());
            return new VerifyOutcome.Invalid();
        }
        if (payload.expireAtEpoch() > 0
                && payload.expireAtEpoch() < Instant.now().getEpochSecond()) {
            return new VerifyOutcome.Expired();
        }
        return new VerifyOutcome.Valid(payload);
    }

    /** 仅解析不验签（排障用；<b>核销链路禁止使用</b>）。 */
    public QrPayload peek(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String[] parts = token.split("\\.");
        return parts.length == 2 ? parsePayload(parts[0]) : null;
    }

    // ==================== 内部 ====================

    /** 签名内容串：{@code v.t.k.e}。 */
    private String signContent(int version, String code, String kind, long expireAtEpoch) {
        return version + "." + code + "." + kind + "." + expireAtEpoch;
    }

    /** HMAC-SHA256 + Base64Url。<b>用构造期定死的 {@link #activeSignSecret}</b>，不读 properties。 */
    private String sign(String signContent) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(
                    activeSignSecret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            byte[] digest = mac.doFinal(signContent.getBytes(StandardCharsets.UTF_8));
            return URL_ENCODER.encodeToString(digest);
        } catch (Exception ex) {
            throw new BizException(40002, "二维码签名失败");
        }
    }

    /**
     * 解析 payload 段。
     *
     * <p><b>刻意手写解析而非引入 JSON 库</b>：payload 是本类自己生成的固定四字段结构，
     * 用正则提取可避免「反序列化不可信输入」的面（RedisConfig 的注释已警告过这一点）。
     */
    private QrPayload parsePayload(String payloadB64) {
        try {
            String json = new String(URL_DECODER.decode(payloadB64), StandardCharsets.UTF_8);
            Integer version = extractInt(json, FIELD_VERSION);
            String code = extractString(json, FIELD_CODE);
            String kind = extractString(json, FIELD_KIND);
            Long expire = extractLong(json, FIELD_EXPIRE);
            if (version == null || code == null || kind == null || expire == null) {
                return null;
            }
            return new QrPayload(version, code, kind, expire);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private Integer extractInt(String json, String field) {
        Long value = extractLong(json, field);
        return value == null ? null : value.intValue();
    }

    /** 提取 {@code "field": value} 中的数值（整数或字符串型数值）。 */
    private Long extractLong(String json, String field) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("\"" + field + "\"\\s*:\\s*\"?(\\d+)\"?")
                .matcher(json);
        if (!matcher.find()) {
            return null;
        }
        try {
            return Long.valueOf(matcher.group(1));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** 提取 {@code "field":"value"} 中的字符串（值内不含双引号，由本类生成故安全）。 */
    private String extractString(String json, String field) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("\"" + field + "\"\\s*:\\s*\"([^\"]*)\"")
                .matcher(json);
        return matcher.find() ? matcher.group(1) : null;
    }

    /** 极简 JSON 序列化（固定四字段，无需通用库）。 */
    private String toJson(Map<String, Object> payload) {
        StringBuilder sb = new StringBuilder(64).append('{');
        boolean first = true;
        for (Map.Entry<String, Object> entry : payload.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('"').append(entry.getKey()).append("\":");
            Object value = entry.getValue();
            if (value instanceof Number) {
                sb.append(value);
            } else {
                sb.append('"').append(value).append('"');
            }
        }
        return sb.append('}').toString();
    }

    /**
     * 二维码解析结果（值对象）。
     *
     * @param version       版本号（与 {@code ticket.qr_version} 比对）
     * @param code          凭证码（{@code ticket_no} / {@code pass_no}）
     * @param kind          凭证类型（TICKET / PASS）
     * @param expireAtEpoch 过期时间戳（秒）
     */
    public record QrPayload(int version, String code, String kind, long expireAtEpoch) {
    }
}