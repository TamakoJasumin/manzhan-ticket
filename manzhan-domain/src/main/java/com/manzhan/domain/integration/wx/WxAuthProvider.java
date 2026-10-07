package com.manzhan.domain.integration.wx;

/**
 * 微信登录抽象（code2session）。
 *
 * <p>纯接口、零外部依赖（ARCHITECTURE-C-EXPANSION §A.4）：业务代码只依赖本接口，
 * 桩（{@code manzhan.wx.provider=stub}，默认）与真实实现（{@code real}）按配置切换，
 * <b>换真实实现零改业务代码</b>。
 *
 * <h3>★ 为什么实现类也在 domain（2026-10-06 修正）</h3>
 * 本接口与 {@link WxPayProvider} 原先定义为「domain 接口 + api-c 实现」。
 * 但 {@code PayService} / {@code UserAccountService} 也在 domain，
 * 而 {@code AdminApplication} 的 {@code @ComponentScan} <b>不扫 api-c</b>，
 * 导致管理端启动时找不到实现 → {@code No qualifying bean of type 'WxAuthProvider'}。
 * 即「接口在共享层、实现独占层」的分法<b>只对单端成立</b>，
 * 一旦出现第二个消费端（管理端也依赖支付能力）就立刻破。
 *
 * <p>因此实现类下沉到<b>与本接口同包</b>（{@code com.manzhan.domain.integration.wx}），
 * 两端 {@code @ComponentScan} 都含 {@code com.manzhan.domain}，自动生效。
 *
 * <p><b>可行性前提</b>：桩不真发 HTTP、real 是占位抛异常，
 * 故这 4 个类<b>零 {@code org.springframework.web.*} 依赖</b>，
 * 不会触 domain 的 enforcer 闸门（{@code forbid-web-dependencies-in-domain}）。
 * 引入真实微信 SDK（{@code wechatpay-java}，会带入 web 栈）时，
 * 两个 {@code *ProviderReal} 需迁回 api-c —— 届时本接口仍留在 domain，契约不变。
 */
public interface WxAuthProvider {

    /**
     * 以小程序临时登录凭证换取用户身份。
     *
     * @param code 前端 {@code wx.login()} 获取的临时 code（一次性，5 分钟有效）
     * @return openid / unionid；调用失败由实现方抛 {@code BizException(40011)}（微信登录失败）
     */
    WxSession code2Session(String code);
}
