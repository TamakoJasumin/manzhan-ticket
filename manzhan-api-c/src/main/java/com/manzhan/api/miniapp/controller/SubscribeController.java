package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.subscribe.SubscribeTemplateRequest;
import com.manzhan.api.miniapp.dto.subscribe.SubscribeTemplateVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.api.miniapp.service.SubscribeService;
import com.manzhan.common.core.R;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 订阅消息（契约 §6 API-C-119，P2）。
 *
 * <p><b>为什么单独一个控制器</b>：契约路径是 {@code /api/subscribe/template}，
 * 与既有任何控制器的基路径都不匹配，单独成类最省事也最好找。
 *
 * <p><b>当前无前端调用</b>：小程序 {@code services/} 下没有该接口的封装
 * （报名提醒走的是 API-C-105）。本端点按契约先行提供，
 * 待前端需要「用户主动订阅某场景」时直接对接即可。
 */
@RestController
@RequestMapping("/api/subscribe")
@Tag(name = "订阅消息", description = "订阅消息模板下发与授权记录")
public class SubscribeController {

    private final SubscribeService subscribeService;

    public SubscribeController(SubscribeService subscribeService) {
        this.subscribeService = subscribeService;
    }

    /**
     * API-C-119：取订阅消息模板 ID 并记录授权。
     *
     * <p>模板未配置时返回空数组（不报错），前端据此不弹授权窗。
     */
    @PostMapping("/template")
    @Operation(summary = "订阅消息模板",
            description = "需登录；返回该场景的模板 ID 并记录本次授权；"
                    + "模板未配置时 templateIds 为空数组")
    public R<SubscribeTemplateVo> template(@Valid @RequestBody SubscribeTemplateRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        return R.ok(new SubscribeTemplateVo(request.scene(),
                subscribeService.templates(userId, request.scene())));
    }
}
