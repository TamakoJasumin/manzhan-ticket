package com.manzhan.domain.crypto;

import com.manzhan.common.error.BizException;
import com.manzhan.domain.config.CryptoProperties;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * 敏感字段加解密 / 哈希 / 脱敏工具（实名与手机号的唯一编解码实现）。
 *
 * <p><b>三列方案（ARCHITECTURE.md（数据模型篇） §8.4）</b>，本类是其唯一实现：
 * <ul>
 *   <li>{@code *_cipher} —— AES-256-GCM 密文，<b>唯一可还原来源</b>，格式
 *       {@code base64(iv ‖ ciphertext ‖ tag)}；IV 每次随机（12 字节），
 *       因此同一明文两次加密结果不同 —— 这是 GCM 的正确用法，也意味着<b>无法按密文比对</b>，
 *       故去重必须走 {@code *_hash}。</li>
 *   <li>{@code *_hash} —— HMAC-SHA256(独立密钥, 规范化明文) 的十六进制小写，
 *       用于<b>全局唯一约束 / 限购累计 / 检索</b>。选 HMAC 而非裸 SHA-256：
 *       证件号空间小，裸哈希可被彩虹表直接反查。</li>
 *   <li>{@code *_mask} —— 脱敏展示，仅出网用，不可还原。</li>
 * </ul>
 *
 * <p><b>为什么用「格式化明文」做规范化输入</b>：身份证大小写混输（末位 {@code x} / {@code X}）
 * 与前后空白必须归一，否则同一证件会算出两个 hash，绕过
 * {@code uk_realname_user_id_card} 与全局唯一约束。
 *
 * <p><b>失败策略</b>：密钥缺失 / 密文损坏一律抛 {@link BizException}，
 * <b>绝不返回明文或静默跳过</b> —— 后者等于把 PII 明文写进数据库。
 */
@Component
public class SensitiveCrypto {

    /** AES-GCM 密钥字节长度（AES-256） */
    private static final int AES_KEY_BYTES = 32;

    /** GCM 推荐 IV 长度（字节） */
    private static final int GCM_IV_BYTES = 12;

    /** GCM 认证标签长度（位） */
    private static final int GCM_TAG_BITS = 128;

    private static final String CIPHER_TRANSFORM = "AES/GCM/NoPadding";
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    /** {@link SecureRandom} 线程安全且内部已加熵池，全局共用一个实例即可 */
    private static final SecureRandom RANDOM = new SecureRandom();

    private final CryptoProperties properties;

    public SensitiveCrypto(CryptoProperties properties) {
        this.properties = properties;
    }

    // ==================== 加密 / 解密 ====================

    /**
     * AES-256-GCM 加密。
     *
     * @param plain 明文（PII，仅存在于请求体内存中，禁止写日志）
     * @return {@code base64(iv ‖ ciphertext ‖ tag)}，可直接落 {@code *_cipher}（VARCHAR(512)）
     * @throws BizException 密钥未配置 / 加密失败（40002）
     */
    public String encrypt(String plain) {
        if (plain == null) {
            return null;
        }
        try {
            byte[] iv = new byte[GCM_IV_BYTES];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(CIPHER_TRANSFORM);
            cipher.init(Cipher.ENCRYPT_MODE, aesKey(), new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] cipherText = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] merged = new byte[iv.length + cipherText.length];
            System.arraycopy(iv, 0, merged, 0, iv.length);
            System.arraycopy(cipherText, 0, merged, iv.length, cipherText.length);
            return Base64.getEncoder().encodeToString(merged);
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BizException(40002, "敏感数据加密失败");
        }
    }

    /**
     * AES-256-GCM 解密（管理端实名明文查看的唯一入口）。
     *
     * @param cipherText {@link #encrypt} 的产物
     * @return 明文
     * @throws BizException 密钥未配置 / 密文损坏或被篡改（GCM 认证失败）
     */
    public String decrypt(String cipherText) {
        if (cipherText == null) {
            return null;
        }
        try {
            byte[] merged = Base64.getDecoder().decode(cipherText);
            if (merged.length <= GCM_IV_BYTES) {
                throw new BizException(40002, "实名解密失败：密文格式不正确");
            }
            byte[] iv = new byte[GCM_IV_BYTES];
            System.arraycopy(merged, 0, iv, 0, GCM_IV_BYTES);
            byte[] cipherTextBytes = new byte[merged.length - GCM_IV_BYTES];
            System.arraycopy(merged, GCM_IV_BYTES, cipherTextBytes, 0, cipherTextBytes.length);
            Cipher cipher = Cipher.getInstance(CIPHER_TRANSFORM);
            cipher.init(Cipher.DECRYPT_MODE, aesKey(), new GCMParameterSpec(GCM_TAG_BITS, iv));
            return new String(cipher.doFinal(cipherTextBytes), StandardCharsets.UTF_8);
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            // 含 GCM 认证标签校验失败 —— 说明密文被篡改或密钥不对，一律按失败处理
            throw new BizException(40002, "实名解密失败：密文损坏或密钥不匹配");
        }
    }

    // ==================== 哈希（唯一约束 / 检索） ====================

    /**
     * HMAC-SHA256 哈希（十六进制小写 64 字符，对齐 {@code id_card_hash CHAR(64)}）。
     *
     * @param plain  明文
     * @param domain 哈希域分隔符：不同用途用不同域，避免同一证件号在不同语义下哈希值相同
     *               （如实名去重用 {@code "realname:"}，限购累计仍复用同一域以保证口径一致）
     */
    public String hash(String plain, String domain) {
        if (plain == null) {
            return null;
        }
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(
                    properties.getHmacKey().getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            byte[] digest = mac.doFinal(
                    ((domain == null ? "" : domain) + plain).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new BizException(40002, "敏感数据哈希失败");
        }
    }

    /** 证件号哈希域（实名唯一约束与限购累计<b>共用</b>同一域，保证限购口径与去重口径一致）。 */
    public static final String HASH_DOMAIN_ID_CARD = "idcard:";

    /**
     * 手机号哈希域（<b>运行时真实写入口径</b>）。
     *
     * <p>⚠️ 值刻意<b>不带冒号</b>：{@code UserAccountService#bindPhone} 是 {@code user.phone_hash}
     * 的唯一写入点，历史上用的是 {@code "phone"}。2026-10-24 收口前本常量误写为 {@code "phone:"}
     * 且无人引用，若照抄它去查会恒查不到。
     *
     * <p>检索侧请用 {@link #HASH_DOMAIN_PHONE} + {@link #HASH_DOMAIN_PHONE_LEGACY} 双值匹配，
     * 见 {@code OrderService#pageOrders} 的 {@code phone} 参数。
     */
    public static final String HASH_DOMAIN_PHONE = "phone";

    /**
     * 手机号哈希域的<b>历史口径</b>（带冒号）。
     *
     * <p>仅 {@code scripts/gen_demo_dataset.py} 早期版本按 {@code "phone:"} 生成过演示数据
     * （1 万用户），与运行时口径不一致。为免重灌演示库，检索时两值一起匹配；
     * 脚本已同步修正，新生成的数据只会命中 {@link #HASH_DOMAIN_PHONE}。
     */
    public static final String HASH_DOMAIN_PHONE_LEGACY = "phone:";

    /**
     * 证件号规范化：去空白 + 转大写。
     *
     * <p>末位校验位允许 {@code x} / {@code X} 两种写法，必须归一，否则同一证件算两个 hash。
     */
    public static String normalizeIdCard(String idCardNo) {
        if (idCardNo == null) {
            return null;
        }
        return idCardNo.replaceAll("\\s", "").toUpperCase();
    }

    // ==================== 脱敏 ====================

    /** 姓名脱敏：保留首字，其余以 {@code *} 替代（{@code 张*} / {@code 张*三} / {@code *}）。 */
    public static String maskName(String realName) {
        if (realName == null || realName.isEmpty()) {
            return null;
        }
        int len = realName.length();
        if (len == 1) {
            return "*";
        }
        if (len == 2) {
            return realName.charAt(0) + "*";
        }
        // 三字及以上：首字 + 星号 + 末字（契约示例「张*三」）
        return realName.charAt(0) + "*" + realName.charAt(len - 1);
    }

    /** 证件号脱敏：保留前 3 + 后 4，中间 {@code *}（{@code 110***********123X}）。 */
    public static String maskIdCard(String idCardNo) {
        if (idCardNo == null || idCardNo.length() < 8) {
            return null;
        }
        StringBuilder sb = new StringBuilder(idCardNo.substring(0, 3));
        for (int i = 0; i < idCardNo.length() - 7; i++) {
            sb.append('*');
        }
        sb.append(idCardNo.substring(idCardNo.length() - 4));
        return sb.toString();
    }

    /** 手机号脱敏：前 3 + 后 4（{@code 138****8888}）。 */
    public static String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) {
            return null;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    // ==================== 常量时间比较（防时序攻击） ====================

    /** 常量时间字符串比较；任一为 null 视为不相等。 */
    public static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8));
    }

    // ==================== 内部 ====================

    /** 取 AES 密钥；未配置或长度不符一律 fail-fast（避免退化为明文存储）。 */
    private SecretKeySpec aesKey() {
        String configured = properties.getAesKey();
        if (configured == null || configured.isBlank()) {
            throw new BizException(40002, "敏感数据加密密钥未配置（manzhan.crypto.aes-key）");
        }
        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(configured);
        } catch (IllegalArgumentException ex) {
            throw new BizException(40002, "敏感数据加密密钥格式错误（需 Base64）");
        }
        if (keyBytes.length != AES_KEY_BYTES) {
            throw new BizException(40002,
                    "敏感数据加密密钥长度必须为 " + AES_KEY_BYTES + " 字节（AES-256）");
        }
        return new SecretKeySpec(keyBytes, "AES");
    }
}