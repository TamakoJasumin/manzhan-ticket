package com.manzhan.domain.integration.wx;

/**
 * 微信登录抽象（code2session）。
 *
 * <p>纯接口、零外部依赖（ARCHITECTURE-C-EXPANSION §A.4）：业务代码只依赖本接口。
 *
 * <h3>实现类的归属（2026-10-10 更新）</h3>
 * <ul>
 *   <li><b>登录侧唯一实现 {@code WxAuthProviderReal} 在 api-c</b>
 *       （{@code com.manzhan.api.miniapp.integration.wx}）：
 *       登录的唯一注入方是 C 端 {@code AuthController}，管理端从不登录微信。
 *       若放在 domain（两端组件扫描都可见），管理端容器也会实例化它，
 *       其启动自检会逼着管理端配置<b>用不上的</b> {@code WX_APP_ID / WX_APP_SECRET}。</li>
 *   <li><b>支付侧 {@link WxPayProvider} 实现类仍在 domain</b>：
 *       管理端（退款审核等）共享支付能力，两端扫描都需可见 ——
 *       「接口在共享层、实现独占层」的分法只对单端成立，
 *       一旦出现第二个消费端就立刻破（2026-10-06 教训，对支付侧依然适用）。</li>
 * </ul>
 *
 * <h3>登录不再有 stub / demo 假实现（2026-10-10 裁决）</h3>
 * <p>原桩按 {@code md5(code)} 派生 openid ⇒ 真机每登录一次就是新用户；
 * 原演示档返回固定假 openid ⇒ 测试行为与生产脱节。两者均已删除，
 * 登录恒走真实 {@code jscode2session}。{@code manzhan.wx.provider}
 * 现在只决定支付侧实现，登录侧无档位。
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
