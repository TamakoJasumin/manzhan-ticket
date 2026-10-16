package com.manzhan.api.admin.service;

import com.manzhan.common.constant.RedisPrefix;
import com.manzhan.domain.admin.error.AdminErrorCode;
import com.manzhan.common.error.BizException;
import com.manzhan.common.config.CommonProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;

/**
 * 图形验证码服务（契约 API-AUTH-01）。
 *
 * <p>用 JDK 自带的 Java2D 手绘，**不引入第三方验证码库** —— 少一个依赖、少一份供应链风险，
 * 且样式完全可控。Spring Boot 启动时会把 {@code java.awt.headless} 置为 true，
 * 因此无图形界面环境也能正常生成图片。
 *
 * <p>契约要点：
 * <ul>
 *   <li>key 为 {@code admin:captcha:{uuid}}，前缀来自 {@link RedisPrefix}</li>
 *   <li>有效期 {@code admin.captcha_ttl_minutes}（默认 5 分钟）</li>
 *   <li><b>一次性</b>：校验后立即删除（成功与失败都删），防止同一验证码被爆破重试</li>
 *   <li>每次请求生成新 uuid，旧验证码自然过期</li>
 * </ul>
 */
@Service
public class CaptchaService {

    /** 去掉易混淆字符（0/O、1/I/l），降低人工识别错误率 */
    private static final char[] ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ".toCharArray();

    /**
     * 验证码长度：4 → <b>6</b>（2026-10-16 核销员 H5 适配）。
     *
     * <p>为什么不「减干扰」一条路走到黑：纯降干扰会削弱防爆破能力，
     * 6 位把枚举空间从 32⁴ 抬到 32⁶（约 1000 倍），
     * 与降干扰形成「更易认 + 更难猜」的组合。
     * 一次性消费 + 5 分钟 TTL 不变，爆破面不扩大。
     */
    private static final int CODE_LENGTH = 6;

    /**
     * 画布宽度：130 → <b>300</b>。
     *
     * <p>为什么不是 220：6 位 + 字号 40 时字符实测宽 22~39px，而 220px 的
     * 槽宽只有 220/7 ≈ 31px，最宽字符<b>会重叠</b>（已用 docs/tests/CaptchaRenderCheck.java
     * 实测）。300px 槽宽 42px > 39px，留足余量。
     */
    private static final int WIDTH = 300;

    /** 画布高度：44 → 88（与字号 40 + ascent 40 / descent 8 匹配，纵向不越界） */
    private static final int HEIGHT = 88;

    /** 干扰线：6 条 → 2 条，且颜色更淡（只做底噪，不做遮挡） */
    private static final int LINE_COUNT = 2;

    /** 字号：原 26~31 抖动 → 固定 40（抖动是误识来源之一；40 在 300px 内不重叠） */
    private static final int FONT_SIZE = 40;

    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate redisTemplate;
    private final CommonProperties properties;

    public CaptchaService(StringRedisTemplate redisTemplate, CommonProperties properties) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
    }

    /** 生成验证码，返回值用于组装 API-AUTH-01 的响应。 */
    public Captcha generate() {
        String code = randomCode();
        String uuid = UUID.randomUUID().toString().replace("-", "");
        Duration ttl = Duration.ofMinutes(properties.getAdmin().getCaptchaTtlMinutes());

        // 存储时统一大写，校验时也统一大写 —— 避免大小写敏感带来的「明明输对了却报错」
        redisTemplate.opsForValue().set(RedisPrefix.ADMIN_CAPTCHA + uuid, code, ttl);

        return new Captcha(uuid, renderBase64(code), (int) ttl.getSeconds());
    }

    /**
     * 校验并消费验证码。
     *
     * <p>无论成功与否都删除 key（一次性），失败抛 {@code 40011}（HTTP 400）。
     */
    public void verifyAndConsume(String uuid, String input) {
        if (uuid == null || input == null) {
            throw new BizException(AdminErrorCode.CAPTCHA_INVALID);
        }
        String key = RedisPrefix.ADMIN_CAPTCHA + uuid;
        String expected = redisTemplate.opsForValue().get(key);
        // 先删再判，保证「一次性」：即使本次校验失败，该验证码也不能复用
        redisTemplate.delete(key);

        if (expected == null || !expected.equalsIgnoreCase(input.trim())) {
            throw new BizException(AdminErrorCode.CAPTCHA_INVALID);
        }
    }

    private String randomCode() {
        StringBuilder sb = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            sb.append(ALPHABET[RANDOM.nextInt(ALPHABET.length)]);
        }
        return sb.toString();
    }

    /** 绘制验证码图片并编码为 {@code data:image/png;base64,...}（契约要求的响应格式）。 */
    private String renderBase64(String code) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            g.setColor(new Color(245, 247, 250));
            g.fillRect(0, 0, WIDTH, HEIGHT);

            // 干扰线：颜色接近背景、可辨但不遮挡（原 150~210 更深，且多达 6 条）
            g.setStroke(new BasicStroke(1.2f));
            for (int i = 0; i < LINE_COUNT; i++) {
                g.setColor(randomColor(215, 235));
                g.drawLine(RANDOM.nextInt(WIDTH), RANDOM.nextInt(HEIGHT),
                        RANDOM.nextInt(WIDTH), RANDOM.nextInt(HEIGHT));
            }

            int charWidth = WIDTH / (CODE_LENGTH + 1);
            for (int i = 0; i < code.length(); i++) {
                g.setColor(randomColor(20, 110));
                // 固定字号、无旋转、无上下浮动 —— 三者都是手机上的主要误识来源
                g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, FONT_SIZE));
                int x = charWidth / 2 + i * charWidth;
                int y = HEIGHT / 2 + FONT_SIZE / 3;
                g.drawString(String.valueOf(code.charAt(i)), x, y);
            }
        } finally {
            g.dispose();
        }

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (IOException ex) {
            // 图片生成失败属于系统级异常（不是用户输入问题），交给兜底返回 50000
            throw new IllegalStateException("验证码图片生成失败", ex);
        }
    }

    private Color randomColor(int min, int max) {
        int range = max - min;
        return new Color(min + RANDOM.nextInt(range), min + RANDOM.nextInt(range), min + RANDOM.nextInt(range));
    }

    /** API-AUTH-01 的数据载体。 */
    public record Captcha(String uuid, String captchaImage, int expireSeconds) {
    }
}
