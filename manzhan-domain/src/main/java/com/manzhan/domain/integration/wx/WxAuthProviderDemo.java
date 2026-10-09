package com.manzhan.domain.integration.wx;

import com.manzhan.common.error.BizException;
import com.manzhan.domain.config.WxProperties;
import com.manzhan.domain.user.error.CUserErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 微信登录<b>演示档位</b>（{@code manzhan.wx.provider=demo} 时启用）。
 *
 * <h3>★ 本类是为了补上一个会让服务起不来的缺口（2026-10-08）</h3>
 * <p>{@code manzhan.wx.provider} 这一个配置项<b>同时</b>决定
 * {@link WxAuthProvider} 与 {@link WxPayProvider} 两个接口用哪个实现
 * （这是项目既有设计，见 {@link WxAuthProvider} 类注释）。
 * 引入 {@code demo} 档位时若只补支付侧（{@link WxPayProviderDemo}）而漏了登录侧，
 * 则 {@code provider=demo} 时：
 * <ul>
 *   <li>{@link WxAuthProviderStub} 的 {@code matchIfMissing = true} <b>不生效</b>
 *       —— 它只在配置项<b>缺失</b>时兜底，而 demo profile 明确写了
 *       {@code provider: demo}，属性<b>存在</b>、值≠stub ⇒ <b>不匹配</b>；</li>
 *   <li>{@link WxAuthProviderReal} 要求 {@code havingValue = "real"} ⇒ 不匹配；</li>
 *   <li>⇒ 容器里<b>一个 {@code WxAuthProvider} bean 都没有</b>，
 *       而 {@code AuthController} 构造器强制注入它
 *       ⇒ 启动即 {@code NoSuchBeanDefinitionException}。</li>
 * </ul>
 * <b>「{@code matchIfMissing} 只在属性缺失时生效」是最容易被直觉误判的一点</b>，
 * 本类注释在此显式登记，避免后人再次踩坑。
 *
 * <h3>★ 为什么演示档位的 openid 必须「固定」而不能像桩那样派生自 code</h3>
 * <p>{@link WxAuthProviderStub} 的 {@code openid = "stub_openid_" + md5(code)}
 * 只保证「<b>同一个</b> code ⇒ 同一个 openid」，而 {@code wx.login()}
 * <b>每次调用都返回新的 code</b>（一次性、5 分钟有效）。
 * ⇒ 真机上每登录一次就是一个<b>全新用户</b>。
 * <p>本地联调可以把 code 固定，所以一直没暴露；但演示是<b>真机真登录</b>，
 * 于是会现场翻车：JWT access token 有效期 2 小时，中途续期失败或清缓存后重新登录
 * ⇒ <b>演示者刚才展示的订单 / 票券 / 实名全部「消失」</b>，而代码一行没报错。
 * <p>本类因此返回<b>配置固定的 openid</b>（{@code manzhan.wx.demo-openid}），
 * 与传入的 code 内容无关 ⇒ 无论登录多少次都是同一个演示用户。
 *
 * <h3>安全边界</h3>
 * <p>返回固定 openid 意味着「知道这个演示 openid 就能登录成这个用户」——
 * 这在本档位下<b>是可接受的</b>，因为它只在 demo profile 生效，
 * 且该profile 下本来就不产生任何真实收款。
 * 为此本类与 {@link WxPayProviderDemo} 一样设了 profile fail-fast 断言：
 * <b>非 demo profile 下启用即拒绝启动</b>。
 */
@Component
@ConditionalOnProperty(prefix = "manzhan.wx", name = "provider", havingValue = "demo")
public class WxAuthProviderDemo implements WxAuthProvider {

    private static final Logger log = LoggerFactory.getLogger(WxAuthProviderDemo.class);

    /** 唯一允许启用本档位的 profile 名（与 {@link WxPayProviderDemo#REQUIRED_PROFILE} 同名同义） */
    public static final String REQUIRED_PROFILE = "demo";

    /** 未解析占位符的特征（见构造器「闸 3」注释） */
    private static final String UNRESOLVED_PLACEHOLDER_MARK = "${";

    /** 演示 openid 前缀，便于排障时一眼认出「这是演示账号」 */
    static final String OPENID_PREFIX = "demo_openid_";

    /** 演示 unionid 前缀 */
    static final String UNIONID_PREFIX = "demo_unionid_";

    private final String demoOpenid;
    private final String demoUnionid;

    /**
     * 构造时做两道 fail-fast 断言（profile + 演示身份配置）。
     *
     * @param properties     微信配置（取 {@code manzhan.wx.demo-openid}）
     * @param activeProfiles 当前激活的 profile 列表
     * @throws IllegalStateException profile 不含 {@code demo}、或 {@code demo-openid} 未配置时抛出，
     *                               **拒绝启动**
     */
    public WxAuthProviderDemo(WxProperties properties,
                              @Value("${spring.profiles.active:}") String activeProfiles) {
        boolean matched = activeProfiles != null
                && java.util.Arrays.stream(activeProfiles.split(","))
                .map(String::trim)
                .anyMatch(REQUIRED_PROFILE::equalsIgnoreCase);
        if (!matched) {
            throw new IllegalStateException(String.format(
                    "manzhan.wx.provider=demo 但当前 spring.profiles.active=[%s] 不包含 '%s'。"
                            + "演示档位返回固定 openid（任何人都能登录成同一个演示账号），"
                            + "禁止在任何非演示环境启用。请改用 provider=stub 或 provider=real。",
                    activeProfiles, REQUIRED_PROFILE));
        }

        // ---- 闸 2：演示身份必须显式配置 ----
        // ⚠️ 刻意【不留代码默认值】：静默兜底会让「忘了配环境变量」永远不被发现，
        //   现场表现为「不同演示场次的账号莫名串了」，比启动失败难查得多
        //   （与 manzhan.crypto.demo-qr-sign-secret 的取舍同源）。
        String configured = properties == null ? null : properties.getDemoOpenid();
        if (configured == null || configured.isBlank()) {
            throw new IllegalStateException(
                    "manzhan.wx.provider=demo 但未配置 manzhan.wx.demo-openid —— 拒绝启动。"
                            + "演示档位必须显式指定一个固定的演示 openid："
                            + "若沿用桩那样「按 code 派生」，wx.login() 每次返回新 code "
                            + "⇒ 每登录一次就是一个新用户 ⇒ 演示中途 token 过期或清缓存后重新登录，"
                            + "刚才展示的订单 / 票券 / 实名会全部「消失」且无任何报错。"
                            + "请通过环境变量注入，例如 MANZHAN_DEMO_OPENID=..."
                            + "（非敏感，可任意取值；多位演示者用不同值即可互不干扰）。");
        }
        String identity = configured.trim();
        // ⚠️ 闸 3：拒绝「未解析的占位符」形态。
        //   Spring 对无法解析的 ${VAR}（无默认值形式）在 @ConfigurationProperties
        //   绑定路径上**不一定抛异常**，实测会把**字面量原样传下去**
        //   ⇒ yml 写 `demo-openid: ${MANZHAN_DEMO_OPENID}` 而环境变量缺失时，
        //     上面的「非空」检查会通过，openid 变成
        //     `demo_openid_${MANZHAN_DEMO_OPENID}` —— 能跑，但：
        //       ① 排障时看到这串会误以为「已配置」，白查半天；
        //       ② 各机器各自不同 ⇒ 演示账号互不相认。
        //   故显式拒绝，把「静默降级成怪值」变成「启动即失败」。
        if (identity.contains(UNRESOLVED_PLACEHOLDER_MARK)) {
            throw new IllegalStateException(
                    "manzhan.wx.demo-openid 的取值是未解析的占位符：" + identity
                            + " —— 说明 yml 里的 ${...} 对应的环境变量没有注入，"
                            + "而 Spring 把它原样传了下来（未报错）。"
                            + "请注入 MANZHAN_DEMO_OPENID 环境变量后重启。");
        }
        this.demoOpenid = OPENID_PREFIX + identity;
        this.demoUnionid = UNIONID_PREFIX + identity;

        log.warn("⛔⛔ 微信登录【演示档位】已启用（profile=demo）：所有登录请求都会得到"
                        + "同一个固定 openid={}，即演示数据归属于同一账号。"
                        + "严禁在非演示环境启用。",
                this.demoOpenid);
    }

    /**
     * 换取会话：<b>忽略 code 内容</b>，返回配置的固定演示身份。
     *
     * <p>仍然校验 {@code code} 非空：{@code wx.login()} 拿不到 code 说明<b>宿主调用失败</b>，
     * 此时静默返回固定身份会把「登录失败」伪装成「登录成功」，
     * 排查时完全无从下手。失败语义与真实实现保持一致（抛 40011）。
     *
     * @param code {@code wx.login()} 的临时 code（<b>内容不被使用</b>，仅校验非空）
     * @return 固定的演示 openid / unionid
     * @throws BizException code 为空时抛 40011（与真实实现同语义）
     */
    @Override
    public WxSession code2Session(String code) {
        if (code == null || code.isBlank()) {
            throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
        }
        return new WxSession(demoOpenid, demoUnionid);
    }

    /** 演示 openid（供启动自检与排障日志读取）。 */
    public String demoOpenid() {
        return demoOpenid;
    }
}