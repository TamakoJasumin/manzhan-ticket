package com.manzhan.api.miniapp.config;

import com.manzhan.domain.config.WxProperties;
import com.manzhan.domain.integration.wx.WxAuthProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;

/**
 * 启动守门：确保容器里<b>恰好存在一个 {@link WxAuthProvider} bean</b>。
 *
 * <h3>★ 为什么这道闸是必需的（背景）</h3>
 * <p>{@code manzhan.wx.provider} 这<b>一个</b>配置项同时决定
 * {@link WxAuthProvider}（登录）与 {@link WxPayProvider}（支付）两个接口用哪个实现，
 * 而两侧的实现类各自带 {@code @ConditionalOnProperty}：
 * <ul>
 *   <li>{@code WxAuthProviderStub}：{@code havingValue = "stub", matchIfMissing = true}；</li>
 *   <li>{@code WxAuthProviderDemo}：{@code havingValue = "demo"}；</li>
 *   <li>{@code WxAuthProviderReal}：{@code havingValue = "real"}。</li>
 * </ul>
 * <p><b>⚠️ 最容易被直觉误判的一点</b>：{@code matchIfMissing = true}
 * <b>只在属性「缺失」时生效</b>；属性<b>存在</b>但值不等于 {@code havingValue} 时
 * <b>不匹配</b>。因此 {@code provider} 被写成任何第三种值（拼错、遗留的 {@code mock} 等）时，
 * <b>三个实现类一个都不注册</b>。
 *
 * <p>而 {@code AuthController} 构造器强制注入 {@link WxAuthProvider}
 * ⇒ 容器在装配该 Controller 时抛
 * {@code NoSuchBeanDefinitionException: No qualifying bean of type 'WxAuthProvider'}。
 * 该报错对「我只是想启动演示环境」的运维人员<b>几乎不可读</b>：
 * 它不告诉你是哪个配置项错了、也不知道有哪些合法取值。
 *
 * <h3>★ 为什么必须是 {@link BeanFactoryPostProcessor} 而不是 ApplicationRunner</h3>
 * <p>这是本类选型的关键，也是<b>不能</b>顺手加进
 * {@link WxPayProviderStartupGuard} 的原因：
 * {@link org.springframework.boot.ApplicationRunner} 在
 * {@code ApplicationContext.refresh()} <b>完成之后</b>才回调，而
 * Controller 的依赖注入发生在 refresh <b>期间</b>
 * ⇒ <b>缺 bean 时 refresh 先失败，ApplicationRunner 根本轮不到执行</b>。
 * 换言之：把校验写进 ApplicationRunner，对本缺陷<b>完全无效</b>（永远跑不到）。
 * <p>{@link BeanFactoryPostProcessor} 在「bean 定义已全部注册、但尚未实例化」时执行，
 * 是这个检查唯一能真正生效的时机。
 *
 * <h3>为什么不能用 {@code @PostConstruct} 或构造器断言</h3>
 * <p>两者都要求目标 bean <b>先被实例化</b>；而缺 bean 的情况下容器在装配
 * {@code AuthController} 时就抛错了，根本走不到本类的任何生命周期回调。
 *
 * <h3>⚠️ 关于「本类不是 {@code @Component}」</h3>
 * <p>刻意<b>不</b>标 {@code @Component}：以 {@code @Component} 声明的
 * {@code BeanFactoryPostProcessor} 会在 BeanPostProcessor 尚未注册时就被实例化，
 * Spring 会打出
 * {@code Bean 'xxx' of type [...] is not eligible for getting processed by all BeanPostProcessors}
 * 的警告。本类由 {@code MiniAppApplication} 用
 * {@code @Bean static} 方式注册（静态工厂方法 ⇒ 不触发配置类提前实例化），
 * 这是 Spring 官方推荐的写法。
 *
 * <h3>与 {@link WxPayProviderStartupGuard} 的分工</h3>
 * <p>支付侧不需要本类：{@code provider} 取值非法时
 * {@link WxPayProviderStartupGuard} 之前，Spring 同样会先因
 * {@code PayService} 注入失败而中止。本类只守<b>登录侧 bean 存在性</b>
 * ——这是本轮 P0 的直接故障点；支付侧的取值组合校验仍由原守门负责，
 * 两者互补而非重复。
 */
public class WxAuthProviderBeanGuard implements BeanFactoryPostProcessor, Ordered, EnvironmentAware {

    private static final Logger log = LoggerFactory.getLogger(WxAuthProviderBeanGuard.class);

    /** {@code manzhan.wx.provider} 的完整配置键（报错信息里要用全键，不能只写段名） */
    private static final String PROVIDER_KEY = "manzhan.wx.provider";

    /**
     * Spring 注入的环境（由 {@link EnvironmentAware} 回调）。
     *
     * <p><b>为什么必须靠注入而不是从参数里取</b>：
     * {@link ConfigurableListableBeanFactory} <b>没有</b> {@code getEnvironment()}
     * （那是 {@code ApplicationContext} 的方法），而
     * {@link WxProperties} bean 此刻<b>尚未实例化</b>、不能注入。
     * {@code EnvironmentAware} 由 {@code ApplicationContextAwareProcessor} 处理，
     * 而该 processor 在 {@code invokeBeanFactoryPostProcessors()} <b>之前</b>就已注册，
     * 故对本类<b>一定可用</b>。
     */
    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory)
            throws BeansException {
        // allowEagerInit = false：本阶段不允许触发 bean 提前初始化
        String[] beanNames =
                beanFactory.getBeanNamesForType(WxAuthProvider.class, true, false);
        if (beanNames.length > 0) {
            log.debug("微信登录档位自检通过：WxAuthProvider 实现 = {}", String.join(", ", beanNames));
            return;
        }

        // 走到这里说明 provider 取值非法（拼错 / 遗留值 / 未覆盖的实现档位）。
        String provider = environment == null ? null : environment.getProperty(PROVIDER_KEY);

        throw new IllegalStateException(String.format(
                "🔴 启动中止：容器里没有任何 WxAuthProvider 实现（当前 %s=[%s]）。%n"
                        + "  原因：manzhan.wx.provider 用【同一个值】决定登录与支付两侧的实现，"
                        + "而三个实现类的 @ConditionalOnProperty 分别只认 stub / demo / real。"
                        + "注意 matchIfMissing=true 只在属性【缺失】时生效；"
                        + "属性【存在】但值不等于 havingValue 时【不匹配】。%n"
                        + "  合法取值：%s / %s / %s。%n"
                        + "  本 profile 的正确做法：%s",
                PROVIDER_KEY,
                provider == null ? "<未配置>" : provider,
                WxProperties.PROVIDER_STUB,
                WxProperties.PROVIDER_DEMO,
                WxProperties.PROVIDER_REAL,
                "演示环境用 demo（application-demo.yml 已预置）；"
                        + "本地联调用 stub；生产用 real"));
    }

    /**
     * 以最低优先级执行，确保所有 BeanDefinition（含
     * {@code @ConditionalOnProperty} 求值结果）都已就位。
     *
     * @return {@link Ordered#LOWEST_PRECEDENCE}
     */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}