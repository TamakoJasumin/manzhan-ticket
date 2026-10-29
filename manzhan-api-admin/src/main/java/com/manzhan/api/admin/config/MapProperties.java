package com.manzhan.api.admin.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 腾讯位置服务（WebService API）配置（{@code manzhan.map.*}，ADM-MAP）。
 *
 * <p><b>为什么查询要走服务端、而不是浏览器直连腾讯</b>：逆地理 / POI 属于「WebServiceAPI」，
 * 按次计费、有日配额，且腾讯只能按 <b>IP 白名单</b> 收敛 —— 浏览器请求没有固定出口 IP，
 * 白名单对它形同虚设。收敛到服务端后，超时、降级、日志脱敏才有落点，前端拿到的永远只是
 * 「地址字符串」。
 *
 * <p><b>⚠️ 但本项目的现实是「一把 key 两用」</b>：与 syhzufang 共用的那把 key 同时开了
 * JS API 与 WebServiceAPI，前端 `VITE_TENCENT_MAP_KEY` 与这里的 `manzhan.map.key`
 * 是<b>同一个值</b>。也就是说它必然出现在前端产物里、随时可能被拷走 ——
 * 真正的边界只能是腾讯控制台的<b>域名白名单 + 配额监控</b>，不能靠保密。
 * 若日后改为分别申请，把两处换成不同 key 即可，本类与调用方都不用改。
 *
 * <p><b>默认值刻意「不拦任何人」</b>：{@link #key} 为空时 {@link #isConfigured()} 返回 false，
 * 整个地图查询链路降级为「查不到」，绝不抛异常 —— 没配 key 是常态（本地开发、
 * 演示环境、刚克隆仓库），不该让活动编辑页保存不了。
 *
 * <p><b>{@link #defaultRegion}</b> 只影响 POI 搜索的地域倾向。目前业务是漫展，
 * 默认「南宁」；为空则不限地域（腾讯会按全国召回，结果常常离谱）。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "manzhan.map")
public class MapProperties {

    /** 总开关：关掉后所有查询直接返回「未配置」，不再出网 */
    private boolean enabled = true;

    /**
     * 服务端 WebService key（腾讯 LBS 控制台「WebServiceAPI」类型）。
     *
     * <p>严禁入库：生产用环境变量 {@code TENCENT_MAP_KEY} 注入，
     * 本地写 {@code application-local.yml}（已 gitignore）。留空 = 未配置。
     */
    private String key = "";

    /** 腾讯 LBS WebService 基址（单测可指向本地桩，故做成配置） */
    private String baseUrl = "https://apis.map.qq.com";

    /** 建连超时（毫秒）：地图查询是「锦上添花」，不能拖住保存按钮 */
    private int connectTimeoutMs = 1500;

    /** 读超时（毫秒）：腾讯 P99 约 300ms，3s 已经很宽松 */
    private int readTimeoutMs = 3000;

    /** POI 搜索默认地域（城市名或 adcode），空 = 不限 */
    private String defaultRegion = "南宁";

    /** POI 搜索默认条数（上限见 Controller） */
    private int poiPageSize = 10;

    /**
     * 是否可用：总开关打开且 key 非空白。
     *
     * <p>刻意不写成 {@code key != null && !key.isBlank()} 散落在各处 ——
     * 「什么算配好了」只应有一个判定点。
     */
    public boolean isConfigured() {
        return enabled && key != null && !key.isBlank();
    }

    /**
     * 强制脱敏：本类含一把计费 key，一旦被 {@code @Data} 或日志原样打印就是事故。
     *
     * <p>口径照 {@code WxProperties#toString}：不保留首尾字符（保留片段会诱使
     * 后来者「干脆打印明文」），未配置时明示「未配置」而不是空串。
     */
    @Override
    public String toString() {
        return "MapProperties{"
                + "enabled=" + enabled
                + ", key=" + mask(key)
                + ", baseUrl='" + baseUrl + '\''
                + ", connectTimeoutMs=" + connectTimeoutMs
                + ", readTimeoutMs=" + readTimeoutMs
                + ", defaultRegion='" + defaultRegion + '\''
                + ", poiPageSize=" + poiPageSize
                + '}';
    }

    private static String mask(String value) {
        return value == null || value.isBlank() ? "未配置" : "***";
    }
}
