package com.manzhan.domain.ticket.service;

import com.manzhan.common.error.BizException;
import com.manzhan.domain.config.CryptoProperties;
import com.manzhan.domain.crypto.SensitiveCrypto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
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

    /** 默认有效期（秒）：qr_token 必填 e 字段，缺省给 1 天，避免调用方漏传 */
    private static final long DEFAULT_TTL_SECONDS = 86400L;

    /** payload 字段名（保持与契约示例一致，便于排障对照） */
    private static final String FIELD_VERSION = "v";
    private static final String FIELD_CODE = "t";
    private static final String FIELD_KIND = "k";
    private static final String FIELD_EXPIRE = "e";

    private final CryptoProperties properties;

    public QrTokenService(CryptoProperties properties) {
        this.properties = properties;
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
     * 校验二维码签名串。
     *
     * <p><b>三道校验，缺一不可</b>：
     * <ol>
     *   <li>格式可解析（两段、payload 可 base64url 解码）；</li>
     *   <li><b>签名常量时间比对通过</b>；</li>
     *   <li>未过期。</li>
     * </ol>
     * <b>版本号比对不在此处做</b> —— 核销服务需要拿到 {@code version} 才能与
     * {@code ticket.qr_version} 比对，而 {@code version} 只在验签通过后才可信。
     *
     * @param token 二维码串
     * @return 解析结果；验签失败或过期返回 {@code null}（调用方按 40510 处理）
     */
    public QrPayload verify(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String[] parts = token.split("\\.");
        if (parts.length != 2) {
            return null;
        }
        QrPayload payload = parsePayload(parts[0]);
        if (payload == null) {
            return null;
        }
        String expected = sign(signContent(payload.version(), payload.code(), payload.kind(),
                payload.expireAtEpoch()));
        if (!SensitiveCrypto.constantTimeEquals(expected, parts[1])) {
            // 验签失败不打印 token 本身 —— 那是凭证，逐字打日志等于泄漏
            log.warn("二维码验签失败：kind={}, code={}", payload.kind(), payload.code());
            return null;
        }
        if (payload.expireAtEpoch() > 0
                && payload.expireAtEpoch() < Instant.now().getEpochSecond()) {
            return null;
        }
        return payload;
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

    /** HMAC-SHA256 + Base64Url。 */
    private String sign(String signContent) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(
                    properties.getQrSignSecret().getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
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