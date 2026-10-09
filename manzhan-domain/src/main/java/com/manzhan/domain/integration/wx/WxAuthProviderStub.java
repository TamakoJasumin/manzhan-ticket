package com.manzhan.domain.integration.wx;

import com.manzhan.common.error.BizException;
import com.manzhan.domain.user.error.CUserErrorCode;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * 微信登录<b>本地桩</b>（默认启用：{@code manzhan.wx.provider=stub} 或缺省）。
 *
 * <p><b>存在的目的</b>：微信小程序资质未到位，但「登录 → 下单 → 支付 → 回调 → 出票」
 * 整条链路必须能在本地跑通，否则每次联调都要么等资质要么手改代码。
 * 桩让业务代码只依赖 {@link WxAuthProvider} 接口，
 * 资质到位后把 {@code manzhan.wx.provider} 改成 {@code real} 即可，<b>业务代码零改动</b>。
 *
 * <h3>openid 派生口径（⚠️ 极易误读，务必看清）</h3>
 * <b>{@code openid = "stub_openid_" + md5(code)}</b>。
 *
 * <p><b>它保证的是「同一个 code ⇒ 同一个 openid」，而不是「同一个用户 ⇒ 同一个 openid」。</b>
 * 这两句话看起来只差几个字，含义完全不同：
 * <ul>
 *   <li><b>桩保证的</b>：你把<b>入参 code 固定</b>，反复调 code2Session 会拿到同一个 openid。
 *       本地联调把 code 写死即可模拟「同一用户重复登录」，从而可回归
 *       「购物车复用」「幂等下单」等真正需要多会话的行为；</li>
 *   <li><b>桩不保证的</b>：<b>不同 code ⇒ 不同 openid ⇒ 不同用户</b>。
 *       而 {@code wx.login()} <b>每次调用都返回新的 code</b>（一次性、5 分钟有效），
 *       所以在真机上<b>每登录一次就是一个全新用户</b>。</li>
 * </ul>
 *
 * <p><b>为什么本类的这个性质在演示场景下不可接受</b>：
 * JWT access token 有效期 2 小时，演示中途一旦重新登录或清缓存，
 * <b>刚才展示的订单 / 票券 / 实名就全部「消失」</b>，且代码一行不报错。
 * 因此演示档位<b>不使用本类</b>，改用 {@link WxAuthProviderDemo}：
 * 它返回<b>与 code 无关的配置固定 openid</b>。
 *
 * <p>换言之：<b>桩的 openid「稳定」的对象是 code，演示档 openid「稳定」的对象是用户</b>——
 * 这是两个不同档位分开的根本原因，也是不建议把本类直接改成兼容 demo 档的原因。
 *
 * <p><b>不是</b>生产可用的实现：md5 无盐、结果可预测，
 * 一旦误配到生产会导致所有用户可被伪造登录。故本类带 {@code @ConditionalOnProperty}，
 * 生产 profile（{@code application-prod.yml}）预置 {@code provider: real}。
 */
@Component
@ConditionalOnProperty(prefix = "manzhan.wx", name = "provider", havingValue = "stub",
        matchIfMissing = true)
public class WxAuthProviderStub implements WxAuthProvider {

    /** 桩 openid 前缀，便于排障时一眼认出「这是桩产生的账号」 */
    static final String OPENID_PREFIX = "stub_openid_";

    /** 桩 unionid 前缀 */
    static final String UNIONID_PREFIX = "stub_unionid_";

    /** 哈希算法（此处只求稳定与简短，不需抗碰撞：code 本身已是高熵值） */
    private static final String HASH_ALGORITHM = "MD5";

    @Override
    public WxSession code2Session(String code) {
        if (code == null || code.isBlank()) {
            // 与真实实现同样的失败语义：Controller 收 FAIL 统一响应体
            throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
        }
        String digest = md5Hex(code.trim());
        return new WxSession(OPENID_PREFIX + digest, UNIONID_PREFIX + digest);
    }

    /** code → 32 位十六进制摘要。 */
    private String md5Hex(String code) {
        try {
            MessageDigest md = MessageDigest.getInstance(HASH_ALGORITHM);
            return HexFormat.of().formatHex(md.digest(code.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            // 摘要算法在标准 JDK 中必然可用；真出现说明运行环境异常，
            // 此时抛业务异常让上层返回统一错误体，而不是让原始异常穿透到 Web 层
            throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
        }
    }
}