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
 * <h3>openid 稳定派生</h3>
 * <b>{@code openid = "stub_openid_" + md5(code)}</b>，即「同一个 code 永远得到同一个 openid」。
 * 这一点是刻意设计的：小程序 {@code wx.login()} 每次调用都返回<b>新</b> code，
 * 若桩每次随机造 openid，则每次联调都是「新用户」，
 * 无法验证「同一账号重复登录」「购物车复用」「幂等下单」这些真正需要回归的行为。
 * 联调时把 code 固定即可模拟同一用户。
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