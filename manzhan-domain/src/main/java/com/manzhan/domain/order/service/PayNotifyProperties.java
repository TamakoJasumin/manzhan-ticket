package com.manzhan.domain.order.service;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 支付相关配置（{@code manzhan.pay.*}）。
 *
 * <p>之所以单独成类而不并入 {@link com.manzhan.domain.config.WxProperties}（同在 domain）：
 * {@code notifyUrl} 是<b>业务回调地址</b>，管理端也需要（退款结果回调同理），
 * 放 api-c 会让 domain 反向依赖应用层配置类，违反分层。
 *
 * <p>本类由 {@code @Component + @ConfigurationProperties} 注册，
 * 因此 C 端与管理端都会注入到 —— 两端共用同一份配置是刻意的（回调地址只有一个）。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "manzhan.pay")
public class PayNotifyProperties {

    /**
     * 微信支付结果回调地址（{@code out_trade_no} 对应 {@code order.order_no}）。
     *
     * <p>生产环境必须是<b>公网可达</b>的 HTTPS 地址；本地联调可指向内网穿透地址。
     */
    private String notifyUrl = "https://api.example.com/api/pay/notify";

    /**
     * 预支付参数缓存开关。
     *
     * <p>关闭后每次 {@code prepay} 都会重新调微信统一下单（功能正确，只浪费配额）。
     * 开启时由 api-c 注入 {@code PrepayCache} 实现，TTL 至订单 {@code expire_time}。
     */
    private boolean prepayCacheEnabled = true;
}