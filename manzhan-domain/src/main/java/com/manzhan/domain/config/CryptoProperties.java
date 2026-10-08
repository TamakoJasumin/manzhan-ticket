package com.manzhan.domain.config;

import lombok.Getter;
import lombok.Setter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 敏感数据加解密与二维码签名配置（{@code manzhan.crypto.*} / {@code manzhan.qr.*}）。
 *
 * <p><b>为什么放在 domain</b>：实名加密（C 端 {@code RealnameUserService} 写入）、
 * 二维码签名（C 端 {@code QrTokenService} 生成、管理端核销端校验）都在领域层，
 * 且两端共用同一套密钥与编码格式，故配置与实现同处 domain，不各写一份。
 *
 * <p><b>密钥纪律（ARCHITECTURE.md 第 9 章）</b>：走环境变量 / KMS，不入库、不入 Git。
 * 这里的默认值<b>只用于本地联调</b>，与 {@code StorageProperties.signKey} 同一处置口径 ——
 * 生产沿用默认值等于「 anyone 可解出实名 / 可伪造二维码」，必须在部署时覆盖。
 *
 * <p><b>本类的存在不意味着密钥已配置</b>：{@link com.manzhan.domain.crypto.SensitiveCrypto}
 * 在密钥缺失时 fail-fast（抛业务异常），而不是静默退化为明文存储 ——
 * 后者会导致 PII 明文落库且无人察觉。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "manzhan.crypto")
public class CryptoProperties {

    /**
     * 实名 / 手机号 AES-256-GCM 主密钥（Base64 编码，<b>解码后必须恰好 32 字节</b>）。
     *
     * <p>生产经环境变量 {@code MANZHAN_CRYPTO_AES_KEY} 注入。
     *
     * <h3>★ 默认值的由来：曾经踩过的坑（2026-10-06 修正）</h3>
     * 原默认值是 {@code bWFuZHpoYW4tbG9jYWwtYWVzLWtleS0zMi1ieXRlLWxvY2Fs}，
     * 解码明文为 {@code mandzhan-local-aes-key-32-byte-local} ——
     * <b>{@code mandzhan} 多了一个 {@code d}</b>（应为 {@code manzhan}），
     * 于是解码结果是 <b>36 字节</b>而非 32。
     * 后果：应用能正常启动、直到用户「新增实名」才抛
     * 「敏感数据加密密钥长度必须为 32 字节」——
     * <b>报错完全指不到真实原因</b>（开发者只会去检查用户输入或加密实现），
     * 是一条典型的「配置类沉默失效」缺陷。
     * <p>现默认��解码明文 {@code manzhan-t03-local-32byte-aeskey!}，
     * <b>恰好 32 字节</b>（已用 {@link #LOCAL_AES_KEY_BYTES} 自检，见类底静态块）。
     */
    private String aesKey = DEFAULT_AES_KEY;

    /**
     * 证件号 / 手机号检索用 HMAC-SHA256 密钥。
     *
     * <p><b>必须与 {@link #aesKey} 不同</b>：密文要可逆、哈希要不可逆，
     * 共用密钥会让「拿到哈希即可离线枚举明文」成为可能。
     */
    private String hmacKey = DEFAULT_HMAC_KEY;

    /**
     * 二维码签名密钥（HMAC-SHA256，契约附录 8.2 的 {@code qr.sign.secret}）。
     *
     * <p>独立于 JWT 密钥：二维码签名密钥泄漏只影响核销伪造，不影响登录态安全；
     * 反之亦然，故不复用。
     */
    private String qrSignSecret = DEFAULT_QR_SIGN_SECRET;

    /**
     * <b>demo profile 专用的二维码签名盐</b>（DEMO-LOOP-DESIGN §7.4 D-4）。
     *
     * <p><b>为什么需要它</b>：{@code qr_token} 是用 {@link #qrSignSecret} HMAC 签名的，
     * 而 {@code manzhan-api-admin} <b>没有 application-demo.yml</b>
     * ⇒ 核销端永远不跑 demo profile、永远用生产盐。
     * 若演示票也用生产盐，则演示票的签名在核销端<b>天然可验通</b> ——
     * 把演示票拿到真实核销台扫一下就能成功核销，
     * 这正是 D-4 要消除的「假票核销」事故面。
     * 改用独立盐后，跨档位验签<b>必然失败</b>（HMAC 输出随密钥变化）。
     *
     * <p><b>⛔ 默认值刻意为 {@code null}，且本类不提供任何内置默认 demo 盐</b>：
     * <ul>
     *   <li>默认 null ⇒ {@code QrTokenService} 在 demo profile 下<b>启动即失败</b>
     *       （fail-fast），而不是静默回落到生产盐 ——
     *       后者会让 D-4「以为加固了、实际没加固」，是最危险的静默失效；</li>
     *   <li>不提供内置默认值 ⇒ 盐值只能来自环境变量，
     *       不会以明文形式进入 Git（与本类 aesKey/hmacKey 的处置口径一致）。</li>
     * </ul>
     *
     * <p>注入位置：{@code application-demo.yml} 的
     * {@code ${MANZHAN_DEMO_QR_SIGN_SECRET}}，需与生产
     * {@code ${MANZHAN_CRYPTO_QR_SIGN_SECRET}} <b>取不同值</b>；
     * {@code QrTokenService} 启动时会断言两者不相等，相同即拒绝启动。
     */
    private String demoQrSignSecret;

    // ==================== 本地默认密钥（仅供联调，生产必须用环境变量覆盖）====================

    /**
     * 本地默认 AES 密钥（Base64，解码后恰好 32 字节）。
     *
     * <p>提为常量而非直接写进字段，是为了让下方静态自检块能引用它
     * （静态块不能读实例字段）。
     */
    private static final String DEFAULT_AES_KEY = "bWFuemhhbi10MDMtbG9jYWwtMzJieXRlLWFlc2tleSE=";

    /** 本地默认 HMAC 检索密钥。 */
    private static final String DEFAULT_HMAC_KEY = "manzhan-local-crypto-hmac-key-change-me-please";

    /** 本地默认二维码签名密钥。 */
    private static final String DEFAULT_QR_SIGN_SECRET = "manzhan-local-qr-sign-secret-change-me-please";

    /** AES-256 要求的密钥字节数。 */
    private static final int AES_KEY_BYTES = 32;

    private static final Logger log = LoggerFactory.getLogger(CryptoProperties.class);

    /**
     * 启动即校验「本地默认密钥」确实是合法长度。
     *
     * <p><b>为什么必须自检</b>：本类的默认值是<b>硬编码字符串</b>，
     * 而 Base64 字符串<b>肉眼无法判断解码后是几字节</b>
     * （原默认值 {@code mandzhan-...} 拼错一个字母，解码 36 字节，
     * 而字符串本身长度完全正常，肉眼与代码审查都发现不了）。
     * 加上这道断言后，<b>改错默认值会在类加载时立刻失败</b>，
     * 而不是等到用户「新增实名」时才抛一个指向错误方向的异常。
     *
     * <p><b>只校验、不阻断生产</b>：生产用环境变量注入真实密钥，
     * 本地默认值不参与；此处校验的是<b>默认值本身</b>，
     * 失败说明<b>代码里的默认配置写错了</b>，必须立刻修，不允许「改配置绕过」。
     */
    static {
        assertDefaultKeyLength(DEFAULT_AES_KEY, "manzhan.crypto.aes-key");
        // 其余两把密钥无固定长度要求，只提示「生产必须覆盖」
        warnIfLocalDefault(DEFAULT_HMAC_KEY, "manzhan.crypto.hmac-key");
        warnIfLocalDefault(DEFAULT_QR_SIGN_SECRET, "manzhan.crypto.qr-sign-secret");
    }

    /**
     * 校验给定的 Base64 密钥解码后是否为 {@code expected} 字节，不符则抛异常（fail-fast）。
     *
     * @param base64    Base64 密钥串
     * @param keyName   配置项名（用于错误信息）
     * @param expected  期望的解码字节数
     */
    private static void assertDefaultKeyLength(String base64, String keyName, int expected) {
        byte[] decoded;
        try {
            decoded = java.util.Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException(
                    "内置默认密钥 " + keyName + " 不是合法 Base64，请检查源码中的默认值", ex);
        }
        if (decoded.length != expected) {
            throw new IllegalStateException(String.format(
                    "内置默认密钥 %s 解码后为 %d 字节，应为 %d 字节。"
                            + "这通常是明文拼写错误（如 manzhan 误写成 mandzhan）导致的，"
                            + "请修正源码中的默认值后重试",
                    keyName, decoded.length, expected));
        }
        log.info("默认密钥自检通过：{} 解码后 {} 字节（生产环境请用环境变量覆盖）",
                keyName, decoded.length);
    }

    private static void assertDefaultKeyLength(String base64, String keyName) {
        assertDefaultKeyLength(base64, keyName, AES_KEY_BYTES);
    }

    /** 本地默认密钥（非环境变量注入）在生产是安全隐患，统一打 WARN 提示。 */
    private static void warnIfLocalDefault(String value, String keyName) {
        if (value != null && value.contains("local")) {
            log.warn("{} 当前为代码内置的本地默认值（仅供联调）。"
                    + "生产部署必须用环境变量覆盖，否则任何人都可解密实名数据 / 伪造核验二维码。", keyName);
        }
    }
}