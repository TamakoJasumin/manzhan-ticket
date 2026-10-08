package com.manzhan.api.miniapp.config;

import com.manzhan.domain.config.WxProperties;
import com.manzhan.domain.integration.wx.WxPayProviderDemo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/**
 * 启动守门：把「演示 / 桩档位绝不能上生产」从<b>约定</b>变成<b>启动期硬失败</b>
 * （DEMO-LOOP-DESIGN §4.3 闸 2 与 §6.1移交清单第 7 项）。
 *
 * <h3>为什么必须有这道闸（背景）</h3>
 * <p>{@code WxPayProviderStub} 的
 * {@code @ConditionalOnProperty(matchIfMissing = true)} 意味着：
 * <b>忘配 {@code manzhan.wx.provider} 时会静默退化为桩</b>，而不是启动失败。
 * 在本地这很方便（DEMO-LOOP-DESIGN §1.2 F3 已确认），但在生产这是
 * <b>危险方向的默认值</b>—— 桩的 {@code verifyNotify} 恒 true，
 * 一旦生产跑成桩，<b>任何人都能伪造支付成功回调 → 订单置 PAID → 免费出票</b>。
 *
 * <p>{@code application-prod.yml} 已预设 {@code provider: real} 作为补偿，
 * 但那只是「当前如此」；若将来有人复制粘贴 profile 配置、或误用
 * {@code local} profile 部��，就可能踩中。本类把这条安全底线<b>代码化</b>。
 *
 * <h3>三档处理策略</h3>
 * <table border="1">
 *   <caption>provider 档位 × profile 的启动行为</caption>
 *   <tr><th>provider</th><th>激活 profile</th><th>行为</th></tr>
 *   <tr><td>{@code real}</td><td>任意（含 prod）</td>
 *       <td>✅ 正常放行；凭据完整性由 {@code WxPayProviderReal} 构造器自检负责</td></tr>
 *   <tr><td>{@code stub}</td><td><b>生产类</b>（prod / remote）</td>
 *       <td>🔴 <b>拒绝启动</b>（fail-fast）</td></tr>
 *   <tr><td>{@code stub}</td><td>非生产（local / dev / demo）</td>
 *       <td>🟡 打印醒目告警后放行</td></tr>
 *   <tr><td>{@code demo}</td><td>非 {@code demo}</td>
 *       <td>🔴 拒绝启动（由 {@link WxPayProviderDemo} 构造器负责，本类只复核）</td></tr>
 *   <tr><td>{@code demo}</td><td>{@code demo}</td>
 *       <td>🟡 打印醒目告警后放行</td></tr>
 * </table>
 *
 * <h3>为什么用 {@link ApplicationRunner} 而不是 Bean 构造器</h3>
 * <p>本类要在<b>所有 profile 配置合并完成之后</b>才拿得到最终的
 * {@code spring.profiles.active}。放在构造器里虽然也能注入该值，
 * 但 ApplicationRunner 保证「配置层已完全就绪」，且不会与
 * {@code @PostConstruct} 阶段的属性绑定顺序耦合。
 *
 * <h3>⚠️ 残余风险（诚实说明）</h3>
 * <p>本闸门能防「配置层误开」，<b>防不住</b>「有人主动用
 * {@code SPRING_PROFILES_ACTIVE=local} 部署一个对外服务」——
 * 因为 local 在上表中被视为合法的开发档位。要堵住这个口子需要部署层隔离
 * （Nginx 按域名路由到不同实例 / 内网白名单），属部署范畴，不在本类职责内。
 * 已登记为 DEMO-LOOP-DESIGN §9 U4，待用户拍板是否需要。
 */
@Component
public class WxPayProviderStartupGuard implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(WxPayProviderStartupGuard.class);

    /**
     * 生产类 profile 名单：这些 profile 下跑桩 / 演示档位一律拒绝启动。
     *
     * <p>⚠️ <b>刻意包含 {@code remote}</b>（远程测试环境）：它的数据与配置
     * 通常与生产同源，一旦在其上跑桩，测试通过而上线炸掉的概率远高于收益。
     * {@code dev} 不在此列（它是独立的开发验证环境）。
     */
    private static final String[] PROD_LIKE_PROFILES = {"prod", "remote"};

    private final WxProperties properties;
    private final String activeProfiles;

    public WxPayProviderStartupGuard(WxProperties properties,
                                     @Value("${spring.profiles.active:}") String activeProfiles) {
        this.properties = properties;
        this.activeProfiles = activeProfiles == null ? "" : activeProfiles;
    }

    @Override
    public void run(ApplicationArguments args) {
        String provider = properties == null || properties.getProvider() == null
                ? WxProperties.PROVIDER_STUB
                : properties.getProvider().trim();

        boolean prodLike = isProdLike(this.activeProfiles);

        // ---- 闸 1：生产类 profile 下不允许桩 ----
        if (WxProperties.PROVIDER_STUB.equalsIgnoreCase(provider) && prodLike) {
            throw new IllegalStateException(String.format(
                    "🔴 生产类环境（spring.profiles.active=[%s]）下检测到 "
                            + "manzhan.wx.provider=stub —— 拒绝启动。"
                            + "桩实现的 verifyNotify 恒返回 true（不验签），"
                            + "在生产等于「任何人都能伪造支付成功回调 → 订单置 PAID → 免费出票」。"
                            + "请改为 provider: real 并通过环境变量注入真实凭据"
                            + "（mch-id / app-id / api-v3-key / private-key-path / api-v3-serial-no）。",
                    this.activeProfiles));
        }

        // ---- 闸 2：演示档位的 profile 复核（构造器已拦一道，这里复核防止漏配）----
        if (WxProperties.PROVIDER_DEMO.equalsIgnoreCase(provider)) {
            if (!isProfileActive(this.activeProfiles, WxPayProviderDemo.REQUIRED_PROFILE)) {
                throw new IllegalStateException(String.format(
                        "🔴 manzhan.wx.provider=demo 但 spring.profiles.active=[%s] "
                                + "不包含 '%s' —— 拒绝启动。演示档位跳过支付回调验签，"
                                + "禁止在非演示环境启用。",
                        this.activeProfiles, WxPayProviderDemo.REQUIRED_PROFILE));
            }
            log.warn(banner("微信支付【演示档位】已启用",
                    "支付网关一步为模拟，回调【不验签】，出票与状态机为真实代码。",
                    "演示出的票券具备真实二维码，请勿流入真实核销环节。"));
            return;
        }

        // ---- 闸 3：桩档位（非生产）醒目告警 ----
        if (WxProperties.PROVIDER_STUB.equalsIgnoreCase(provider)) {
            log.warn(banner("微信支付【本地桩】已启用（provider=stub）",
                    "不会真实收款；支付回调【不验签】；退票不会真实退到微信。",
                    "适合本地联调，严禁部署到任何对外环境。"));
            return;
        }

        // ---- 真实实现：把脱敏后的配置快照打出来，便于运维核对占位符是否注入 ----
        log.info("微信支付档位：provider={}，当前 profile=[{}]，配置快照：{}",
                provider, this.activeProfiles, properties);
    }

    // ==================== 内部 ====================

    /**
     * 当前 profile 列表是否含任一生产类 profile。
     *
     * @param profiles 逗号分隔的 profile 串
     * @return true 表示命中生产类 profile
     */
    private static boolean isProdLike(String profiles) {
        for (String prod : PROD_LIKE_PROFILES) {
            if (isProfileActive(profiles, prod)) {
                return true;
            }
        }
        return false;
    }

    /**
     * profile 串是否含指定项（大小写不敏感、容忍空白）。
     *
     * @param profiles 逗号分隔的 profile 串
     * @param target   目标 profile 名
     * @return true 表示命中
     */
    private static boolean isProfileActive(String profiles, String target) {
        return Arrays.stream(profiles.split(","))
                .map(String::trim)
                .anyMatch(target::equalsIgnoreCase);
    }

    /**
     * 拼装醒目告警横幅。
     *
     * <p>用多行 + 分隔线而不是单行 log：启动日志常被快速滚动，
     * 单行 WARN 极易被漏看，而这道告警的关系是「你可能正在拿演示环境当生产用」。
     *
     * @param title  标题
     * @param lines  说明行
     * @return 多行横幅串
     */
    private static String banner(String title, String... lines) {
        StringBuilder sb = new StringBuilder();
        sb.append(System.lineSeparator());
        sb.append("================================================================")
                .append(System.lineSeparator());
        sb.append("  ").append(title).append(System.lineSeparator());
        for (String line : lines) {
            sb.append("  · ").append(line).append(System.lineSeparator());
        }
        sb.append("================================================================");
        return sb.toString();
    }
}