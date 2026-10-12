package com.manzhan.api.miniapp.config;

import com.manzhan.domain.config.WxProperties;
import com.manzhan.domain.integration.wx.WxPayProviderDemo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/**
 * 启动守门：把「演示 / 桩档位绝不能上生产」从<b>约定</b>变成<b>启动期硬失败</b>
 * （DEMO-LOOP-DESIGN §4.3 闸 2 与 §6.1 移交清单第 7 项）。
 *
 * <h3>为什么必须有这道闸（背景）</h3>
 * <p>{@code WxPayProviderStub} 的
 * {@code @ConditionalOnProperty(matchIfMissing = true)} 意味着：
 * <b>忘配 {@code manzhan.wx.provider} 时会静默退化为桩</b>，而不是启动失败。
 * 在本地这很方便（DEMO-LOOP-DESIGN §1.2 F3 已确认），但在生产这是
 * <b>危险方向的默认值</b>—— 桩的 {@code verifyNotify} 恒 true，
 * 一旦生产跑成桩，<b>任何人都能伪造支付成功回调 → 订单置 PAID → 免费出票</b>。
 *
 * <p>2026-10-12（P0-2 落地）后，{@code application.yml} 已去掉
 * {@code ${MANZHAN_WX_PROVIDER:stub}} 的隐式默认，改为<b>不配置即失败</b>；
 * 本类是它的清晰报错层与生产闸门。
 *
 * <h3>为什么必须是 {@link BeanFactoryPostProcessor}（2026-10-12 教训）</h3>
 * <p>第一版用 {@code ApplicationRunner}，它在上下文刷新<b>之后</b>才跑 ——
 * 而 {@code PayService} 的构造器注入 {@code WxPayProvider} 发生在刷新期间：
 * provider 为空时三个实现 Bean 都不会创建，
 * 启动日志里只会看到一句笼统的
 * {@code No qualifying bean of type 'WxPayProvider'}，守门的清晰提示根本没机会出现。
 * BFPP 在 refresh 的<b>第一个阶段</b>（任何业务 Bean 实例化之前）执行，
 * 能把「为什么失败」讲清楚，而不是让人对着依赖注入报错猜。
 *
 * <h3>闸门一览（provider × profile 的启动行为）</h3>
 * <table border="1">
 *   <caption>provider 档位 × profile 的启动行为</caption>
 *   <tr><th>provider</th><th>激活 profile</th><th>行为</th></tr>
 *   <tr><td><b>未配置 / 空白</b></td><td>任意</td>
 *       <td>🔴 <b>拒绝启动（闸 0）</b>—— 档位必须显式三选一</td></tr>
 *   <tr><td><b>非法取值</b>（非 stub/demo/real）</td><td>任意</td>
 *       <td>🔴 <b>拒绝启动（闸 0.5）</b>—— 拼写错误不该等到 NoSuchBean 才暴露</td></tr>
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
 * <h3>⚠️ 残余风险（诚实说明）</h3>
 * <p>本闸门能防「配置层误开」，<b>防不住</b>「有人主动用
 * {@code SPRING_PROFILES_ACTIVE=local} 部署一个对外服务」——
 * 因为 local 在上表中被视为合法的开发档位。要堵住这个口子需要部署层隔离
 * （Nginx 按域名路由到不同实例 / 内网白名单），属部署范畴，不在本类职责内。
 * 已登记为 DEMO-LOOP-DESIGN §9 U4，待用户拍板是否需要。
 */
@Component
public class WxPayProviderStartupGuard implements BeanFactoryPostProcessor, EnvironmentAware {

    private static final Logger log = LoggerFactory.getLogger(WxPayProviderStartupGuard.class);

    /**
     * 生产类 profile 名单：这些 profile 下跑桩 / 演示档位一律拒绝启动。
     *
     * <p>⚠️ <b>刻意包含 {@code remote}</b>（远程测试环境）：它的数据与配置
     * 通常与生产同源，一旦在其上跑桩，测试通过而上线炸掉的概率远高于收益。
     * {@code dev} 不在此列（它是独立的开发验证环境）。
     */
    private static final String[] PROD_LIKE_PROFILES = {"prod", "remote"};

    /** 合法档位全集（大小写不敏感）。 */
    private static final String[] VALID_PROVIDERS = {
            WxProperties.PROVIDER_STUB, WxProperties.PROVIDER_DEMO, WxProperties.PROVIDER_REAL};

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        String activeProfiles = String.join(",", environment.getActiveProfiles());
        String raw = environment.getProperty("manzhan.wx.provider");
        String provider = raw == null ? null : raw.trim();

        // ---- 闸 0：未显式声明 provider 一律拒绝启动（2026-10-12 P0-2 落地）----
        // application.yml 已去掉 ${MANZHAN_WX_PROVIDER:stub} 隐式默认；此处兜底拦截
        // 「环境里仍是空白」的任何路径（漏配 profile、手滑清空等）。
        if (provider == null || provider.isBlank()) {
            throw new IllegalStateException(String.format(
                    "🔴 manzhan.wx.provider 未配置（当前 profile=[%s]）—— 拒绝启动。"
                            + "provider 不允许隐式默认：stub 的 verifyNotify 恒返回 true（不验签），"
                            + "静默退化等于任何人都能伪造支付成功回调 → 订单置 PAID → 免费出票。"
                            + "请在当前 profile 配置中显式声明 provider: stub|demo|real"
                            + "（local 用本地桩 stub；prod、remote 必须 real 并注入真实凭据），"
                            + "或通过环境变量 MANZHAN_WX_PROVIDER 注入。",
                    activeProfiles));
        }

        // ---- 闸 0.5：非法取值（拼写错误）提前暴露，不等 NoSuchBeanDefinition ----
        boolean valid = Arrays.stream(VALID_PROVIDERS).anyMatch(provider::equalsIgnoreCase);
        if (!valid) {
            throw new IllegalStateException(String.format(
                    "🔴 manzhan.wx.provider=%s 非法（当前 profile=[%s]）—— 拒绝启动。"
                            + "合法取值：stub（本地桩）/ demo（演示）/ real（真实实现）。",
                    provider, activeProfiles));
        }

        boolean prodLike = isProdLike(activeProfiles);

        // ---- 闸 1：生产类 profile 下不允许桩 ----
        if (WxProperties.PROVIDER_STUB.equalsIgnoreCase(provider) && prodLike) {
            throw new IllegalStateException(String.format(
                    "🔴 生产类环境（spring.profiles.active=[%s]）下检测到 "
                            + "manzhan.wx.provider=stub —— 拒绝启动。"
                            + "桩实现的 verifyNotify 恒返回 true（不验签），"
                            + "在生产等于「任何人都能伪造支付成功回调 → 订单置 PAID → 免费出票」。"
                            + "请改为 provider: real 并通过环境变量注入真实凭据"
                            + "（mch-id / app-id / api-v3-key / private-key-path / api-v3-serial-no）。",
                    activeProfiles));
        }

        // ---- 闸 2：演示档位的 profile 复核（构造器已拦一道，这里复核防止漏配）----
        if (WxProperties.PROVIDER_DEMO.equalsIgnoreCase(provider)) {
            if (!isProfileActive(activeProfiles, WxPayProviderDemo.REQUIRED_PROFILE)) {
                throw new IllegalStateException(String.format(
                        "🔴 manzhan.wx.provider=demo 但 spring.profiles.active=[%s] "
                                + "不包含 '%s' —— 拒绝启动。演示档位跳过支付回调验签，"
                                + "禁止在非演示环境启用。",
                        activeProfiles, WxPayProviderDemo.REQUIRED_PROFILE));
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
        // 说明：此处不再直接注入 WxProperties（BFPP 阶段过早，会引发提前初始化），
        // 脱敏快照由 WxPayProviderReal 启动日志兜底输出。
        log.info("微信支付档位：provider={}，当前 profile=[{}]（真实实现，凭据快照见 WxPayProviderReal 启动日志）",
                provider, activeProfiles);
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
