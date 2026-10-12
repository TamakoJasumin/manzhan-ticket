package com.manzhan.common.storage;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/**
 * 本地存储 HMAC 签名密钥的生产档启动期校验（fail-fast）。
 *
 * <h3>★ 为什么必须有它</h3>
 * <p>{@code StorageProperties#signKey} 有一个可用的默认值（本地联调用）。
 * 一旦生产沿用了这个默认值，任何人都能用同一把公开的密钥重算出合法签名，
 * 从而拿到 {@code /api/admin/common/file/**} 的签名 URL、匿名读取报名证件材料 ——
 * 而该端点<b>刻意是免鉴权的</b>（凭证就是 URL 本身），所以这里没有任何第二道防线。
 * 也就是说：默认值泄漏 = 敏感材料全量泄漏，且日志里不会留下一丝异常。
 *
 * <h3>为什么只在 prod / remote 强校验</h3>
 * <p>本地与 demo 环境必须能零配置启动（默认值就是为了这个），
 * 若不加 profile 判断，本地开发者每次跑都要先设环境变量，违背默认值存在的意义。
 * 生产 / 远程环境的正确做法是<b>漏配就启动失败</b>，
 * 与既有 {@code jwt.admin.secret: ${JWT_ADMIN_SECRET}} 的纪律一致。
 *
 * <h3>为什么用 Bean + PostConstruct 而不是 {@code @Validated}</h3>
 * <p>{@code @ConfigurationProperties} 类上的 {@code @PostConstruct} <b>不会被自动调用</b>
 * （它不是 Spring 管理的 bean 生命周期回调目标）；
 * 而 {@code @Validated} 只能表达「长度」「非空」这类<b>可比较</b>约束，
 * 表达不了「不等于某个默认值」这种语义。故注册为一个普通 Bean。
 */
public class StorageKeyGuard {

    /** 生产必须注入的最小长度。HMAC-SHA256 密钥短于 32 字符（256 位）即削弱安全性。 */
    public static final int MIN_KEY_LENGTH = 32;

    private final String signKey;

    /** 仅生产 / 远程档需要强校验；本地与 demo 必须零配置可跑。 */
    private final boolean strict;

    public StorageKeyGuard(StorageProperties properties, Environment environment) {
        this.signKey = properties.getSignKey();
        this.strict = environment.acceptsProfiles(Profiles.of("prod", "remote"));
    }

    /**
     * 启动即校验（由 {@code StorageAutoConfiguration} 注册时触发）。
     *
     * <p>抛 {@link IllegalStateException} 会让 Spring 启动失败 —— 这是<b>刻意</b>的：
     * 「签名密钥沿用默认值」这种错配若放过去，线上一旦被探测到就是数据泄漏，
     * 而留痕只会是一条 info 日志。故宁可启动不了。
     */
    @jakarta.annotation.PostConstruct
    public void verify() {
        if (!strict) {
            // 本地 / demo：允许默认值，零配置可跑
            return;
        }
        if (signKey == null || signKey.isBlank()) {
            throw new IllegalStateException(
                    "生产环境必须注入文件存储签名密钥：请设置环境变量 STORAGE_SIGN_KEY"
                            + "（对应配置项 manzhan.storage.sign-key）");
        }
        if (StorageProperties.DEFAULT_SIGN_KEY.equals(signKey)) {
            throw new IllegalStateException(
                    "生产环境仍在使用文件存储签名密钥的默认值，该值已随代码公开，签名可被伪造。"
                            + " 请设置环境变量 STORAGE_SIGN_KEY（manzhan.storage.sign-key）覆盖");
        }
        if (signKey.length() < MIN_KEY_LENGTH) {
            throw new IllegalStateException(
                    "文件存储签名密钥长度不足 " + MIN_KEY_LENGTH + " 字符（当前 " + signKey.length()
                            + "），HMAC-SHA256 会被削弱。请设置环境变量 STORAGE_SIGN_KEY");
        }
    }
}