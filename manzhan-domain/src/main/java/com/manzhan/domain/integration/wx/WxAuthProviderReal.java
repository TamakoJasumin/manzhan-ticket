package com.manzhan.domain.integration.wx;

import com.manzhan.common.error.BizException;
import com.manzhan.domain.user.error.CUserErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 微信登录<b>真实实现占位</b>（{@code manzhan.wx.provider=real} 时启用）。
 *
 * <p><b>本类当前是「显式失败」而非「静默成功」</b>：每个方法都抛
 * {@link UnsupportedOperationException}，并在异常信息里说清「缺什么、怎么开」。
 *
 * <p><b>为什么必须 fail-fast 而不是返回 null / 假数据</b>：
 * 若真实实现返回空 openid，上层会走「新用户」分支注册出一个 openid 为空的账号，
 * 随后所有订单都挂在这个无法登录的账号上 —— 故障表现为「用户莫名其妙多了一个账号」，
 * 排查成本远高于启动即失败。
 *
 * <h3>资质到位后的实现清单（照此填写即可，无需改动任何业务代码）</h3>
 * <ol>
 *   <li>引入依赖 {@code com.github.wechatpay-apiv3:wechatpay-java}（§F.2，本批刻意未引，
 *       避免在无资质阶段背一份用不到的 SDK 依赖；注意该 SDK 会带入 web 依赖，
 *       <b>届时本类需从 domain 迁出到 api-c</b>，否则触 enforcer 的 web 依赖闸门）；</li>
 *   <li>读 {@code WxProperties#appId / #appSecret}，调微信
 *       {@code GET https://api.weixin.qq.com/sns/jscode2session}
 *       （{@code appid} + {@code secret} + {@code js_code} + {@code grant_type=authorization_code}）；</li>
 *   <li>校验返回的 {@code errcode}：非 0 时抛 {@link BizException}
 *       （{@link CUserErrorCode#WX_LOGIN_FAILED}），并把 {@code errmsg} 记入日志（不返回给前端，
 *       以免泄露 AppID 侧配置问题）；</li>
 *   <li>返回 {@code new WxSession(openid, unionid)}，{@code unionid} 可能为 null。</li>
 * </ol>
 *
 * <p>凭据注入方式待定（ARCHITECTURE-C-EXPANSION §H-4 已列为待明确事项），
 * 当前 {@link WxProperties} 已有 {@code appId / appSecret} 占位字段。
 */
@Component
@ConditionalOnProperty(prefix = "manzhan.wx", name = "provider", havingValue = "real")
public class WxAuthProviderReal implements WxAuthProvider {

    private static final Logger log = LoggerFactory.getLogger(WxAuthProviderReal.class);

    private static final String NOT_IMPLEMENTED =
            "微信登录真实实现尚未接入：请配置 manzhan.wx.app-id / manzhan.wx.app-secret "
                    + "并实现 jscode2session 调用（见本类 Javadoc 的实现清单）";

    /**
     * code2session 真实调用。
     *
     * <p><b>当前必然抛异常</b>（资质未到位）。此处的 {@code constants} 仅为让签名完整可编译，
     * 实现落地时会被真实 HTTP 调用替换。
     */
    @Override
    public WxSession code2Session(String code) {
        if (code == null || code.isBlank()) {
            throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
        }
        log.error("微信登录真实实现未接入，收到 code2session 请求（provider=real）");
        throw new UnsupportedOperationException(NOT_IMPLEMENTED);
    }

    /**
     * 凭据配置完整性自检（供启动时快速失败）。
     *
     * <p>当前不作为 Spring 生命周期回调使用；实现落地后可挂 {@code @PostConstruct}，
     * 让「配了 real 却忘了填 AppSecret」在<b>启动期</b>暴露，而不是第一次登录时。
     *
     * @return 缺失的配置项名；全部就绪返回 {@code null}
     */
    public String missingConfig(java.util.function.Supplier<String> appId,
                                java.util.function.Supplier<String> appSecret) {
        Map<String, String> checked = new HashMap<>();
        checked.put("manzhan.wx.app-id", appId == null ? null : appId.get());
        checked.put("manzhan.wx.app-secret", appSecret == null ? null : appSecret.get());
        return checked.entrySet().stream()
                .filter(entry -> entry.getValue() == null || entry.getValue().isBlank())
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(null);
    }
}