package com.manzhan.domain.integration.wx;

/**
 * 微信支付真实实现<b>尚未接入</b>时抛出。
 *
 * <h3>为什么不用 {@link UnsupportedOperationException}</h3>
 * <p>三��语义差别，在资金链路上都是实质性的：
 * <ol>
 *   <li><b>调用方能区分</b>：本异常只由「真实实现未接入」抛出，
 *       而 {@code UnsupportedOperationException} 可能来自任何「未实现的接口方法」，
 *       混用会让排障时无法一眼看出是「缺 SDK」还是「别的没实现」；</li>
 *   <li><b>不会被误当成业务异常</b>：{@code PayNotifyController} 对
 *       {@code BizException} 有专门的「返回 FAIL 触发微信重推」分支，
 *       本异常<b>刻意不继承 {@code BizException}</b>，以免被那条分支
 *       误当成「可重试的业务失败」而无限重推；</li>
 *   <li><b>类型名自带告警</b>：日志里出现
 *       {@code WxPayNotImplementedException} 时，
 *       运维立刻知道这是「代码未接入」而非「运行出错」。</li>
 * </ol>
 *
 * <p>⚠️ <b>绝不可用它替代「真实实现」</b>：把方法改成「捕获本异常并返回假成功」
 * 会把一个<b>吵闹的安全缺陷</b>变成<b>静默的资金漏洞</b>。
 * 理由见 {@link WxPayProviderReal} 类注释的「两种写法」对比表。
 */
public class WxPayNotImplementedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * @param method   未实现的方法名（如 {@code verifyNotify}）
     * @param message 详细说明（须含「下一步该做什么」）
     */
    public WxPayNotImplementedException(String method, String message) {
        super("[" + method + "] " + message);
    }
}