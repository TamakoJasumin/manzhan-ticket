package com.manzhan.domain.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 微信接入配置（{@code manzhan.wx.*}）。
 *
 * <p>资质未到位期间 {@code provider=stub}（默认）：桩以 code 稳定派生 openid、
 * 返回可预测的 prepay_id，本地即可把「下单 → 支付 → 回调 → 出票」整链跑通。
 * 资质到位后改 {@code provider=real}，业务代码零改动（ARCHITECTURE-C-EXPANSION §A.4）。
 *
 * <h3>★ 敏感字段纪律（2026-10-08 补齐）</h3>
 * <p>本类的 {@link #apiV3Key} 是 <b>32 字节 APIv3 密钥</b>，
 * 与 {@link #privateKeyPath} 指向的<b>商户私钥</b>同为资金级机密：
 * <ul>
 *   <li><b>严禁入库</b>：yml 里只准写 {@code ${ENV_VAR}} 占位符，
 *       私钥<b>连占位内容都不写</b>（多行 PEM 在 yml 里转义易错，
 *       且会被 Spring 的属性上报机制记录），一律走
 *       {@code private-key-path: ${WX_PRIVATE_KEY_PATH}} 指向容器内挂载文件；</li>
 *   <li><b>严禁进日志</b>：本类覆写了 {@link #toString()} 做全字段脱敏
 *       （{@link #mask}），因为 {@code @ConfigurationProperties} Bean 极易被
 *       debug 日志 / actuator 的 {@code /configprops} 整体打印。</li>
 * </ul>
 *
 * <h3>为什么私钥用「路径」而不是「内容」</h3>
 * <p>{@code privateKey}（PEM 全文）作为配置项有三个具体问题：
 * 多行字符串在 yml 里的转义极易出错、Spring Actuator 的配置上报会把它原样吐出来、
 * 以及容器重建时密钥内容会留在镜像层。{@code private-key-path} 三条全避开了。
 * 若部署环境确实只能走配置中心（如配置中心已有加密存储能力），
 * 届时再加一个 {@code private-key} 字段即可，读取入口收敛在
 * {@link com.manzhan.domain.integration.wx.WxPayProviderReal} 内部。
 *
 * <h3>为什么在 domain 而不是 api-c（2026-10-06 修正）</h3>
 * <p>本类原先位于 {@code com.manzhan.api.miniapp.config}，但
 * {@link com.manzhan.domain.integration.wx.WxPayProvider} 的<b>三个实现类
 * （stub / demo / real）都在 domain</b>，且它们在构造器里注入本类。
 * 由于 {@code AdminApplication} 的 {@code @ComponentScan} 只扫
 * {@code com.manzhan.api.admin} 与 {@code com.manzhan.domain}，
 * 把本类留在 api-c 会导致<b>管理端找不到该 Bean</b> ——
 * 报 {@code No qualifying bean of type 'WxProperties'}，管理端直接起不来。
 * 随实现类一同下沉到 domain 后，两端都扫描得到，配置与消费方同域。
 *
 * <h3>★ 为什么必须有 {@code @Component}</h3>
 * <p>{@link ConfigurationProperties} <b>本身不注册 Bean</b>，只有两种方式能让本类生效：
 * <ol>
 *   <li>类上标 {@code @Component}（本类采用，与同包的 {@link CryptoProperties} 同一惯例）；</li>
 *   <li>在某个 {@code @Configuration} 上写
 *       {@code @EnableConfigurationProperties(WxProperties.class)}。</li>
 * </ol>
 * 漏掉两者时，本类不会报错、也不会有任何提示，
 * <b>只在第一个 Bean 真的来注入它时才炸</b>（即 T03 建 Controller 的那一刻），
 * 属于典型的「配置类沉默失效」缺陷。
 *
 * @see com.manzhan.domain.integration.wx.WxPayProviderStub
 * @see com.manzhan.domain.integration.wx.WxPayProviderDemo
 * @see com.manzhan.domain.integration.wx.WxPayProviderReal
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "manzhan.wx")
public class WxProperties {

    /**
     * 实现切换四档（DEMO-LOOP-DESIGN §3.4 / §4.1）：
     * <ul>
     *   <li>{@code stub}（默认 / 缺省）：本地桩。{@code matchIfMissing = true}，
     *       未配置时自动生效 —— 代价是「忘配」的后果是<b>退化为桩</b>而非启动失败，
     *       故 {@link #PROD_SAFE_PROVIDERS} 的 fail-fast 守门是必须的安全底线；</li>
     *   <li>{@code demo}：演示档位（仅 {@code demo} profile 生效）。
     *       与 stub 分成两个类而非「一个类加开关」，理由见 {@code WxPayProviderDemo}；</li>
     *   <li>{@code real}：真实实现（资质到位后启用）。</li>
     * </ul>
     */
    private String provider = "stub";

    /** 小程序 AppID（真实实现启用后使用） */
    private String appId;

    /** 小程序 AppSecret（真实实现启用后经环境变量注入） */
    private String appSecret;

    /** 商户号 mchId（真实实现启用后使用；<b>非敏感</b>，是公开标识） */
    private String mchId;

    /**
     * APIv3 密钥（<b>敏感</b>，32 字节）。
     *
     * <p>用于：① 生成 {@code paySign}（小程序唤起支付签名）；
     * ② 校验支付回调的 {@code Wechatpay-Signature}（HMAC-SHA256）；
     * ③ AES-256-GCM 解密回调报文的 {@code resource}。
     *
     * <p>🔴 <b>严禁写入任何 yml</b>，只准 {@code ${WX_API_V3_KEY}} 占位。
     * 缺失时 {@link com.manzhan.domain.integration.wx.WxPayProviderReal}
     * 在 {@code provider=real} 下启动即失败。
     */
    private String apiV3Key;

    /**
     * 商户私钥文件的**容器内路径**（<b>敏感，但配置项本身非机密</b>）。
     *
     * <p>指向挂载进来的 PEM 文件（PKCS#8），由
     * {@code WxPayProviderReal} 用 {@code Files.readString} 读取。
     * 刻意<b>不提供</b> {@code privateKey}（PEM 全文）字段，理由见类注释。
     *
     * <p>示例：{@code private-key-path: ${WX_PRIVATE_KEY_PATH}}。
     */
    private String privateKeyPath;

    /**
     * 微信支付平台证书序列号（<b>非敏感</b>，公开标识）。
     *
     * <p>用于在验签时选出对应的平台证书公钥解密 {@code resource.ciphertext}。
     */
    private String apiV3SerialNo;

    /**
     * 演示档位的<b>固定 openid</b>（{@code provider=demo} 时使用）。
     *
     * <h3>为什么必须有它（不能像 {@code WxAuthProviderStub} 那样派生自 code）</h3>
     * <p>桩的 {@code openid = "stub_openid_" + md5(code)} 只保证「<b>同一个</b> code
     * ⇒ 同一个 openid」，而 {@code wx.login()} <b>每次返回新的 code</b>
     * ⇒ 真机上<b>每登录一次就是一个全新用户</b>。
     * <p>本地联调可以把 code 固定，所以该问题一直没暴露；
     * 但演示是<b>真机真登录</b>，会在现场翻车：JWT access token 有效期 2 小时，
     * 中途续期失败或清缓存后重新登录 ⇒ <b>演示者刚展示的订单/票券/实名全部消失</b>，
     * 而代码一行没报错。
     *
     * <p>取值允许用环境变量覆盖（便于多位演示者用不同账号互不干扰）。
     * <b>非敏感</b>：它不是任何真实用户的标识，只是一个明显的假值。
     *
     * <h3>★ 为什么刻意不给代码默认值</h3>
     * <p>本字段<b>没有</b>默认取值，缺失即 null，由
     * {@link com.manzhan.domain.integration.wx.WxAuthProviderDemo} 启动时 fail-fast。
     * 理由与 {@code manzhan.crypto.demo-qr-sign-secret} 完全同源：
     * <b>一个「看起来能跑」的静默兜底，会让配置缺失这件事永远不被发现</b>。
     * 若默认成某个固定值，则「忘了配环境变量」这件事会一路无声地跑下去，
     * 演示者看到的现象是「不同演示场次的账号莫名串了」——比直接启动失败难查得多。
     */
    private String demoOpenid;

    // ==================== 档位常量 ====================

    /** 本地桩档位（缺省兜底，{@code matchIfMissing = true}） */
    public static final String PROVIDER_STUB = "stub";

    /** 演示档位（必须显式开启，见 {@code WxPayProviderDemo} 的 profile fail-fast） */
    public static final String PROVIDER_DEMO = "demo";

    /** 真实实现档位（资质到位后启用） */
    public static final String PROVIDER_REAL = "real";

    /** 允许在「生产类profile」下运行的档位白名单（见 {@code WxPayProviderStartupVerifier}）。 */
    public static final String PROD_SAFE_PROVIDERS = PROVIDER_REAL;

    // ==================== 判定方法 ====================

    /** 是否为演示档位。 */
    public boolean isDemoProvider() {
        return PROVIDER_DEMO.equalsIgnoreCase(provider);
    }

    /** 是否为桩档位（含缺省未配置的情形）。 */
    public boolean isStubProvider() {
        return provider == null || provider.isBlank() || PROVIDER_STUB.equalsIgnoreCase(provider);
    }

    /** 是否为真实实现档位。 */
    public boolean isRealProvider() {
        return PROVIDER_REAL.equalsIgnoreCase(provider);
    }

    // ==================== 脱敏 ====================

    /**
     * 脱敏后的配置快照（供启动日志打印）。
     *
     * <p><b>为什么必须覆写 {@code toString()}：</b>
     * {@code @ConfigurationProperties} Bean 是最容易被整体打印的对象之一
     * （debug 日志里的 Bean 列表、Actuator {@code /configprops} 端点、
     * 异常信息里顺带打出的 {@code properties} 引用）。
     * Lombok 的 {@code @Getter/@Setter} <b>不会</b>生成 {@code toString}
     * （否则本类原本会退化为 {@code Object@1a2b3c}，看不出问题），
     * 但一旦有人后来加了 {@code @Data} 或 {@code @ToString}，
     * {@code apiV3Key} 就会<b>原样进日志</b>。
     * 这里手写并强制脱敏，把「密钥泄漏」这一类事故在代码层面堵死。
     *
     * @return 各敏感字段以 {@code ***} 呈现的配置快照
     */
    @Override
    public String toString() {
        return "WxProperties{"
                + "provider='" + provider + '\''
                + ", appId='" + mask(appId) + '\''
                + ", appSecret=" + mask(appSecret)
                + ", mchId='" + mask(mchId) + '\''
                + ", apiV3Key=" + mask(apiV3Key)
                + ", privateKeyPath='" + mask(privateKeyPath) + '\''
                + ", apiV3SerialNo='" + mask(apiV3SerialNo) + '\''
                // demoOpenid 是**假值标识**而非机密，打印出来便于演示前确认「当前是哪个演示账号」
                + ", demoOpenid='" + (demoOpenid == null || demoOpenid.isBlank() ? "未配置" : demoOpenid) + '\''
                + '}';
    }

    /**
     * 脱敏单个值：{@code null}/空白返回「未配置」，否则返回 {@code ***}。
     *
     * <p>刻意<b>不保留首尾字符</b>（如 {@code ab***yz}）：
     * AppID / 商户号虽有公开性，但保留片段会诱使后来者「干脆打印明文」。
     *
     * @param value 待脱敏的配置值
     * @return 脱敏后的展示串
     */
    private static String mask(String value) {
        return value == null || value.isBlank() ? "未配置" : "***";
    }
}