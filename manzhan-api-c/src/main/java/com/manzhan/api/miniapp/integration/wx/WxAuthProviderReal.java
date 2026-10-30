package com.manzhan.api.miniapp.integration.wx;

import com.manzhan.common.error.BizException;
import com.manzhan.domain.config.WxProperties;
import com.manzhan.domain.integration.wx.WxAuthProvider;
import com.manzhan.domain.integration.wx.WxSession;
import com.manzhan.domain.user.error.CUserErrorCode;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.net.URI;
import java.net.URLEncoder;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 微信登录<b>唯一实现</b>：调微信官方 {@code jscode2session}，返回真实 {@code openid} / {@code unionid}。
 *
 * <h3>为什么本类在 api-c 而不是 domain（2026-10-10）</h3>
 * <p>登录侧的<b>唯一注入方</b>是 C 端 {@code AuthController}；管理端从不登录微信。
 * 若本类留在 domain（domain 会被两端组件扫描），管理端容器也会实例化它，
 * 其启动自检会逼着管理端配置<b>用不上的</b> {@code WX_APP_ID / WX_APP_SECRET}。
 * 故迁至 api-c：C 端扫得到，管理端完全不感知。
 * （支付侧 {@code WxPayProvider*} 仍留在 domain —— 管理端退款等场景共享支付能力。）
 *
 * <h3>为什么不再有 stub / demo 假登录（2026-10-10 裁决）</h3>
 * <ul>
 *   <li>原桩 {@code openid = "stub_openid_" + md5(code)}：{@code wx.login()} 每次返回新 code
 *       ⇒ 真机每登录一次就是新用户 ⇒ 同一微信被注册成多个账号（已实际踩坑）；</li>
 *   <li>原演示档返回固定假 openid：稳定但非真实，登录的测试行为与生产脱节；</li>
 *   <li>现登录侧<b>无档位</b>、恒走真实调用；{@code manzhan.wx.provider} 只决定支付侧实现，
 *       原条件装配矩阵（matchIfMissing 陷阱）与登录 bean 守门一并删除。</li>
 * </ul>
 *
 * <h3>硬性前提（缺一就取不到真实 openid）</h3>
 * <ol>
 *   <li>必须配置真实小程序的 {@code manzhan.wx.app-id} / {@code manzhan.wx.app-secret}；</li>
 *   <li>前端必须发送<b>真实</b> {@code wx.login()} 临时 code
 *       （来自绑定该 appId 的真机小程序）。模拟 / 写死的 code 微信会直接拒（errcode 非 0）。</li>
 * </ol>
 *
 * <h3>启动自检</h3>
 * 漏配 appId / appSecret ⇒ 启动期即失败（{@link #verifyConfig}），
 * 避免「第一次登录才报错、报错明细被吞」导致排障无门。
 *
 * <h3>依赖纪律</h3>
 * <p>只用 JDK 内置 {@code java.net.http.HttpClient} + 手写轻量 JSON 取值，
 * 不引入任何新依赖（保持项目「微信集成零新增依赖」的既有纪律）。
 */
@Component
public class WxAuthProviderReal implements WxAuthProvider {

    private static final Logger log = LoggerFactory.getLogger(WxAuthProviderReal.class);

    /** 微信 code2Session 接口。 */
    private static final String JSCODE2SESSION_URL =
            "https://api.weixin.qq.com/sns/jscode2session";

    /** 稳定版 access_token（小程序全局凭证，2 小时有效）。 */
    private static final String ACCESS_TOKEN_URL =
            "https://api.weixin.qq.com/cgi-bin/token";

    /** 手机号快速验证（需「非个人」主体小程序，个人主体调用会被拒）。 */
    private static final String GET_PHONE_URL =
            "https://api.weixin.qq.com/wxa/business/getuserphonenumber";

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    private final WxProperties properties;
    private final HttpClient httpClient;

    public WxAuthProviderReal(WxProperties properties) {
        this.properties = properties;
        HttpClient.Builder builder = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT);
        if (properties.isTlsInsecure()) {
            log.warn("⛔ 微信 API 的 TLS 证书校验已关闭（manzhan.wx.tls-insecure=true）："
                    + "说明本容器的出网链路存在 TLS 中间代理，系统 CA 无法校验 api.weixin.qq.com。"
                    + "该开关仅限演示环境，正式环境必须关闭 —— 开启期间无法防御中间人伪造 openid。");
            builder.sslContext(insecureSslContext());
        }
        this.httpClient = builder.build();
    }

    /**
     * 「不校验任何证书」的 SSLContext，仅供 {@code manzhan.wx.tls-insecure=true} 时使用。
     *
     * <p>集中在这一个私有方法里，是为了让「放弃校验」的能力<b>不外溢</b>到其它 HTTP 调用：
     * 整个工程只有微信登录这条链路可能在受控条件下使用它。
     */
    private static SSLContext insecureSslContext() {
        TrustManager[] trustAll = new TrustManager[]{new X509TrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType) {
                // 演示环境专用：不校验客户端证书
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType) {
                // 演示环境专用：不校验服务端证书链
            }

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }
        }};
        try {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, trustAll, new SecureRandom());
            return context;
        } catch (Exception ex) {
            throw new IllegalStateException("初始化微信调用 TLS 上下文失败", ex);
        }
    }

    /** 启动期校验凭据齐全，缺项直接拒绝启动（见类注释「启动自检」）。 */
    @PostConstruct
    public void verifyConfig() {
        if (isBlank(properties.getAppId())) {
            throw missing("manzhan.wx.app-id");
        }
        if (isBlank(properties.getAppSecret())) {
            throw missing("manzhan.wx.app-secret");
        }
    }

    private static IllegalStateException missing(String key) {
        return new IllegalStateException(
                "缺少配置项 " + key + " —— 拒绝启动。"
                        + "微信登录为真实 jscode2session（已无假实现），必须注入小程序凭据；"
                        + "建议走环境变量 WX_APP_ID / WX_APP_SECRET。");
    }

    /**
     * code2session 真实调用：GET {@code jscode2session}，解析出 openid / unionid。
     *
     * <p>微信成功响应示例：
     * {@code {"openid":"...","session_key":"...","unionid":"...","errcode":0,"errmsg":"ok"}}；
     * 失败示例：{@code {"errcode":40029,"errmsg":"invalid code"}}。
     *
     * <p>errmsg / 异常明细只进日志、不回前端，避免泄露 AppID 侧配置问题。
     */
    @Override
    public WxSession code2Session(String code) {
        if (code == null || code.isBlank()) {
            throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
        }
        String url = JSCODE2SESSION_URL
                + "?appid=" + enc(properties.getAppId())
                + "&secret=" + enc(properties.getAppSecret())
                + "&js_code=" + enc(code.trim())
                + "&grant_type=authorization_code";
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(READ_TIMEOUT)
                    .GET()
                    .build();
            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.error("微信 jscode2session HTTP 失败：status={}", response.statusCode());
                throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
        }
            String body = response.body();
            Integer errcode = extractInt(body, "errcode");
            if (errcode != null && errcode != 0) {
                log.error("微信 jscode2session 业务失败：errcode={}, errmsg={}",
                        errcode, extractString(body, "errmsg"));
                throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
            }
            String openid = extractString(body, "openid");
            if (openid == null || openid.isBlank()) {
                log.error("微信 jscode2session 返回的 openid 为空（body={}）", body);
                throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
            }
            String unionid = extractString(body, "unionid");
            return new WxSession(openid, unionid);
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("微信 jscode2session 调用异常", ex);
            throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
        }
    }

    // ==================== 零依赖 JSON 取值（响应结构固定） ====================

    /** URL 编码（code / appId / secret 都走一遍，避免特殊字符破坏查询串）。 */

    /**
     * 手机号快捷验证真实调用（API-C-117）。
     *
     * <p>两步：<b>①</b> 用 appid/secret 换 {@code access_token}；
     * <b>②</b> 带 token POST {@code getuserphonenumber} 取 {@code phone_info.purePhoneNumber}。
     *
     * <p><b>为什么不做 token 缓存</b>：绑定手机号是<b>低频</b>操作（用户一生可能就用一两次），
     * 为它引入一个带过期时间的缓存组件（还要考虑多实例一致性）得不偿失。
     * 多一次 HTTP 的代价远低于缓存带来的失效与并发复杂度。
     * 若将来出现「批量导入需高频换号」的场景，再按 Redis 缓存 token 的方式补。
     *
     * <p><b>主体限制</b>：该接口只对<b>非个人主体</b>小程序开放。本项目是个人主体
     * （见资质清单），真机调用会返回 errcode 非 0 —— 该失败会被转成业务异常上报，
     * <b>不会</b>静默写入一个假手机号。
     */
    @Override
    public String getPhoneNumber(String code) {
        if (code == null || code.isBlank()) {
            throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
        }
        String token = fetchAccessToken();
        String body = postJson(GET_PHONE_URL + "?access_token=" + enc(token),
                "{\"code\":\"" + code.trim().replace("\\", "").replace("\"", "") + "\"}");
        Integer errcode = extractInt(body, "errcode");
        if (errcode != null && errcode != 0) {
            log.error("微信 getuserphonenumber 业务失败：errcode={}, errmsg={}",
                    errcode, extractString(body, "errmsg"));
            throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
        }
        // phone_info 是嵌套对象：{ "phone_info": { "purePhoneNumber": "138..." } }
        String phone = extractString(body, "purePhoneNumber");
        if (phone == null || phone.isBlank()) {
            log.error("微信 getuserphonenumber 未返回手机号：{}", body);
            throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
        }
        return phone.trim();
    }

    /** 换取小程序全局 access_token（client_credential）。 */
    private String fetchAccessToken() {
        String url = ACCESS_TOKEN_URL
                + "?grant_type=client_credential"
                + "&appid=" + enc(properties.getAppId())
                + "&secret=" + enc(properties.getAppSecret());
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(READ_TIMEOUT)
                    .GET()
                    .build();
            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.error("微信 access_token HTTP 失败：status={}", response.statusCode());
                throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
            }
            String body = response.body();
            Integer errcode = extractInt(body, "errcode");
            if (errcode != null && errcode != 0) {
                log.error("微信 access_token 业务失败：errcode={}, errmsg={}",
                        errcode, extractString(body, "errmsg"));
                throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
            }
            String token = extractString(body, "access_token");
            if (isBlank(token)) {
                log.error("微信 access_token 响应缺 access_token");
                throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
            }
            return token;
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("微信 access_token 调用异常", ex);
            throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
        }
    }

    /** POST JSON 并返回响应体。 */
    private String postJson(String url, String jsonBody) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(READ_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();
            HttpResponse<String> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.error("微信 POST 失败：url={}, status={}", url, response.statusCode());
                throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
            }
            return response.body();
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("微信 POST 调用异常", ex);
            throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
        }
    }

    private static String enc(String v) {
        return URLEncoder.encode(v == null ? "" : v, StandardCharsets.UTF_8);
    }

    /** 从 {@code "key":"value"} 中抽取字符串值；键不存在返回 null。 */
    private static String extractString(String json, String key) {
        String token = "\"" + key + "\"";
        int idx = json.indexOf(token);
        if (idx < 0) {
            return null;
        }
        int colon = json.indexOf(':', idx + token.length());
        if (colon < 0) {
            return null;
        }
        int start = json.indexOf('"', colon);
        if (start < 0) {
            return null;
        }
        int end = json.indexOf('"', start + 1);
        if (end < 0) {
            return null;
        }
        return json.substring(start + 1, end);
    }

    /** 从 {@code "key":123} 中抽取整型值；键不存在 / 非数字返回 null。 */
    private static Integer extractInt(String json, String key) {
        String token = "\"" + key + "\"";
        int idx = json.indexOf(token);
        if (idx < 0) {
            return null;
        }
        int colon = json.indexOf(':', idx + token.length());
        if (colon < 0) {
            return null;
        }
        int i = colon + 1;
        int len = json.length();
        while (i < len && Character.isWhitespace(json.charAt(i))) {
            i++;
        }
        int start = i;
        while (i < len && json.charAt(i) != ',' && json.charAt(i) != '}'
                && !Character.isWhitespace(json.charAt(i))) {
            i++;
        }
        String num = json.substring(start, i).trim();
        if (num.isEmpty()) {
            return null;
        }
        try {
            return Integer.parseInt(num);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
