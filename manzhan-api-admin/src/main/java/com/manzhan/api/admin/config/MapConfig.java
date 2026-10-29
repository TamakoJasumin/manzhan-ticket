package com.manzhan.api.admin.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * 地图代理的配置绑定与出站客户端（{@link MapProperties}）。
 *
 * <p>刻意单独一个 {@code @Configuration}（同 {@code AppReleaseConfig} 的理据）：
 * 地图是<b>外部服务依赖</b>，与安全过滤链、定时任务无关，混进去会让
 * 「换地图服务商」变成改安全配置的动作。
 *
 * <p><b>为什么用 {@link RestClient} 而不是 WebClient / OkHttp</b>：
 * <ul>
 *   <li>Spring Boot 3.5 已自带（{@code spring-web} 已在 classpath），<b>零新增依赖</b>；</li>
 *   <li>本场景是「一次 GET + 取 JSON」，同步阻塞即可 —— 引 WebClient 会拖进 Reactor；</li>
 *   <li>全仓此前<b>没有任何出站 HTTP</b>（微信支付走官方 SDK），这是第一处，
 *       选最少依赖的那个能给后来者留个轻量先例。</li>
 * </ul>
 *
 * <p><b>超时必须显式设置</b>：默认无超时，腾讯侧抖动会把管理端的保存请求一起拖死。
 */
@Configuration
@EnableConfigurationProperties(MapProperties.class)
public class MapConfig {

    /**
     * 专供腾讯 LBS 的客户端：基址与超时都来自配置，单例复用连接。
     *
     * <p>注意：<b>key 不在这里拼进 query</b>，由 {@code TencentMapClient} 每次显式带上 ——
     * 若把带 key 的完整 URL 作为 baseUrl 记进日志/异常栈，key 就跟着泄漏了。
     */
    @Bean
    public RestClient mapRestClient(MapProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.getConnectTimeoutMs());
        factory.setReadTimeout(properties.getReadTimeoutMs());
        return RestClient.builder()
                .baseUrl(properties.getBaseUrl())
                .requestFactory(factory)
                .build();
    }
}
