package com.manzhan.api.miniapp.service;

import com.manzhan.domain.integration.wx.WxAuthProvider;
import com.manzhan.domain.user.service.UserAccountService;
import org.springframework.stereotype.Service;

/**
 * C 端绑定手机号（API-C-117）。
 *
 * <h3>为什么单独一个服务，而不是把微信调用写进 {@code UserController}</h3>
 * <p>Controller 只做「参数 → 领域调用 → VO」，不承载第三方接口编排。
 * 更重要的是：<b>本类是 api-c 专属</b> —— {@link WxAuthProvider} 的唯一实现
 * 在 {@code manzhan-api-c}，管理端没有实现类。若把微信调用下沉到共享的
 * {@code domain} 服务里，api-admin 启动时会因缺少该 Bean 而失败
 * （组件扫描排除 {@code domain.admin..*}，但注入缺失与排除无关）。
 * 因此「微信专属能力」必须留在 C 端这一侧。
 */
@Service
public class UserPhoneService {

    private final WxAuthProvider wxAuthProvider;
    private final UserAccountService userAccountService;

    public UserPhoneService(WxAuthProvider wxAuthProvider,
                            UserAccountService userAccountService) {
        this.wxAuthProvider = wxAuthProvider;
        this.userAccountService = userAccountService;
    }

    /**
     * 用微信手机号一次性 code 换取明文手机号并绑定。
     *
     * <p>明文手机号<b>不落日志、不回前端</b>：只把脱敏串返回给页面。
     * 存储侧由 {@link UserAccountService#bindPhone} 负责加密与摘要。
     *
     * @param code 前端 {@code <button open-type="getPhoneNumber">} 拿到的一次性 code
     * @return 脱敏手机号（如 {@code 138****8000}）
     */
    public String bindPhone(Long userId, String code) {
        String plain = wxAuthProvider.getPhoneNumber(code);
        return userAccountService.bindPhone(userId, plain);
    }
}
