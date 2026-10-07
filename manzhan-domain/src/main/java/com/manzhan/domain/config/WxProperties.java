package com.manzhan.domain.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 微信接入配置（{@code manzhan.wx.*}）。
 *
 * <p>资质未到位期间 {@code provider=stub}（默认）：桩以 code 稳定派生 openid、
 * 返回可预测的 prepay_id，本地即可把「下单 → 支付 → 回调 → 出票」整链跑通。
 * 资质到位后改 {@code provider=real}，业务代码零改动（ARCHITECTURE-C-EXPANSION §A.4）。
 *
 * <p>真实实现的凭据（AppSecret / 商户私钥 / APIv3Key）后续经环境变量注入，
 * 本类只保留占位字段，当前不参与校验。
 *
 * <h3>为什么在 domain 而不是 api-c（2026-10-06 修正）</h3>
 * 本类原先位于 {@code com.manzhan.api.miniapp.config}，但
 * {@link com.manzhan.domain.integration.wx.WxPayProvider} 的<b>两个实现类
 * （stub 与 real）都在 domain</b>，且它们在构造器里注入本类。
 * 由于 {@code AdminApplication} 的 {@code @ComponentScan} 只扫
 * {@code com.manzhan.api.admin} 与 {@code com.manzhan.domain}，
 * 把本类留在 api-c 会导致<b>管理端找不到该 Bean</b> ——
 * 报 {@code No qualifying bean of type 'WxProperties'}，管理端直接起不来。
 * 随实现类一同下沉到 domain 后，两端都扫描得到，配置与消费方同域。
 *
 * <h3>★ 为什么必须有 {@code @Component}</h3>
 * {@link ConfigurationProperties} <b>本身不注册 Bean</b>，只有两种方式能让本类生效：
 * <ol>
 *   <li>类上标 {@code @Component}（本类采用，与同包的 {@link CryptoProperties} 同一惯例）；</li>
 *   <li>在某个 {@code @Configuration} 上写
 *       {@code @EnableConfigurationProperties(WxProperties.class)}。</li>
 * </ol>
 * 漏掉两者时，本类不会报错、也不会有任何提示，
 * <b>只在第一个 Bean 真的来注入它时才炸</b>（即 T03 建 Controller 的那一刻），
 * 属于典型的「配置类沉默失效」缺陷。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "manzhan.wx")
public class WxProperties {

    /** 实现切换：stub 本地桩（默认）/ real 微信真实实现（资质到位后启用） */
    private String provider = "stub";

    /** 小程序 AppID（真实实现启用后使用） */
    private String appId;

    /** 小程序 AppSecret（真实实现启用后经环境变量注入） */
    private String appSecret;

    /** 商户号 mchId（真实实现启用后使用） */
    private String mchId;
}
