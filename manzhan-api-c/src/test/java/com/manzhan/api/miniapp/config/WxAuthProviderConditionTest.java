package com.manzhan.api.miniapp.config;

import com.manzhan.domain.config.WxProperties;
import com.manzhan.domain.integration.wx.WxAuthProvider;
import com.manzhan.domain.integration.wx.WxAuthProviderDemo;
import com.manzhan.domain.integration.wx.WxAuthProviderReal;
import com.manzhan.domain.integration.wx.WxAuthProviderStub;
import com.manzhan.domain.integration.wx.WxSession;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code manzhan.wx.provider} × {@code WxAuthProvider} 实现类 的<b>条件装配矩阵</b>验证。
 *
 * <h3>★ 本类是为了锁死一个真实发生过的 P0 事故（2026-10-08）</h3>
 * <p>{@code application-demo.yml} 写入 {@code provider: demo} 后，
 * {@code AuthController} 构造器注入 {@link WxAuthProvider} 时
 * 容器里<b>没有任何实现 bean</b> ⇒ 启动即
 * {@code NoSuchBeanDefinitionException}，演示第 0 步（登录）就断了。
 *
 * <p><b>根因里最反直觉的一环</b>：{@code WxAuthProviderStub} 标了
 * {@code matchIfMissing = true}，直觉上「不配也会兜底」，但它
 * <b>只在属性「缺失」时生效</b>；属性<b>存在</b>（值为 {@code demo}）
 * 而不等于 {@code havingValue="stub"} 时<b>不匹配</b>。
 * 这个认知偏差不写测试就一定会复发。
 *
 * <h3>★ 为什么必须用 {@link Import} 而不能把三个类写成 {@code @Bean} 方法</h3>
 * <p>这是本类自身踩过的坑，务必保留：<b>{@code @Bean} 工厂方法注册 bean 时
 * 不评估被注册类上的 {@code @Conditional}</b>，于是三个实现类会
 * <b>无视 {@code provider} 取值全部注册</b>，测试退化成「三个 bean 都在」
 * 而<b>测不出任何东西</b>（表现为 {@code NoUniqueBeanDefinitionException}）。
 * {@code @Import} 走 {@code ConfigurationClassParser}，
 * 它<b>会</b>对被导入的类求值 {@code @Conditional}，与真实应用一致。
 *
 * <h3>为什么用 {@link ApplicationContextRunner} 而不是启动整个应用</h3>
 * <p>{@code @SpringBootTest} 会拉起数据源 / Redis / MyBatis，
 * 而断言「某个 provider 值下有没有注册 bean」根本不需要那些；
 * runner 只装配本测试声明的几个 bean，<b>秒级、纯内存、零外部依赖</b>。
 *
 * <h3>断言口径</h3>
 * <p>断言<b>实现类型</b>而非仅「bean 存在」，因为「存在但选错了档位」
 * （例如 demo 环境跑成 stub）与「不存在」同样是缺陷，且更隐蔽。
 */
class WxAuthProviderConditionTest {

    /**
     * 被测装配：{@code WxProperties} + 三个 provider（{@code @Import} ⇒ 条件真实生效）
     * + 启动守门。
     */
    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(WxProperties.class)
    @Import({WxAuthProviderStub.class, WxAuthProviderReal.class, WxAuthProviderDemo.class})
    static class Providers {

        /**
         * 启动守门：验证非法取值时的报错文案是否可读。
         *
         * <p>★ 必须声明为 {@code static}：非静态 {@code @Bean} 方法会迫使配置类被提前实例化，
         * 触发 Spring 的「not eligible for getting processed by all BeanPostProcessors」警告。
         */
        @Bean
        static WxAuthProviderBeanGuard wxAuthProviderBeanGuard() {
            return new WxAuthProviderBeanGuard();
        }
    }

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(Providers.class);

    /**
     * 「演示档位可正常启动」的最小属性集。
     *
     * <p>★ {@code demo-openid} 是<b>必填</b>（缺省即 fail-fast），
     * 所以每个演示档用例都必须显式带上它 —— 这本身就是「必填」被真正执行的证明。
     */
    private static final String[] DEMO_PROFILE_PROPS = {
            "manzhan.wx.provider=demo",
            "spring.profiles.active=demo",
            "manzhan.wx.demo-openid=test-demo-user"
    };

    // ==================== 装配矩阵：4 个组合 ====================

    @Test
    @DisplayName("档位矩阵：demo→演示实现 / 未配置→桩 / real→真实 / 乱值→失败")
    void 条件装配矩阵() {
        // ---- 1. demo profile + provider=demo ⇒ 必须是演示实现 ----
        runner.withPropertyValues(DEMO_PROFILE_PROPS)
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx).hasSingleBean(WxAuthProvider.class);
                    assertThat(ctx.getBean(WxAuthProvider.class))
                            .isInstanceOf(WxAuthProviderDemo.class);
                });

        // ---- 2. 不配 provider（local/dev 的常态）⇒ 必须落到桩 ----
        // ★ 这一条守住 matchIfMissing=true 的兜底行为：
        //   任何对 stub 条件注解的改动若破坏了它，本用例立刻变红。
        runner.withPropertyValues("spring.profiles.active=local")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx).hasSingleBean(WxAuthProvider.class);
                    assertThat(ctx.getBean(WxAuthProvider.class))
                            .isInstanceOf(WxAuthProviderStub.class);
                });

        // ---- 2b. 显式 provider=stub ⇒ 同样是桩 ----
        runner.withPropertyValues(
                        "manzhan.wx.provider=stub",
                        "spring.profiles.active=local")
                .run(ctx -> assertThat(ctx.getBean(WxAuthProvider.class))
                        .isInstanceOf(WxAuthProviderStub.class));

        // ---- 3. prod/remote + provider=real ⇒ 必须是真实实现 ----
        runner.withPropertyValues(
                        "manzhan.wx.provider=real",
                        "spring.profiles.active=prod")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx.getBean(WxAuthProvider.class))
                            .isInstanceOf(WxAuthProviderReal.class);
                });

        // ---- 4. 乱值 ⇒ 容器里没有实现，守卫必须 fail-fast ----
        // ★ 这一条证明「原缺陷不会静默复发」：
        //   即使将来又漏掉某个档位的实现类，也只是启动失败 + 明确提示，
        //   而不是拖到登录时才报、或更糟——静默跑成别的档位。
        runner.withPropertyValues(
                        "manzhan.wx.provider=mock",
                        "spring.profiles.active=local")
                .run(ctx -> {
                    assertThat(ctx).hasFailed();
                    // ⚠️ 【getStartupFailure() 本身可能已是根异常，也可能包着根异常】
                    //   （取决于 refresh 失败发生在哪一阶段），两种形状都要接受，
                    //   否则断言会因包装层数这种无关细节而变红。
                    Throwable failure = ctx.getStartupFailure();
                    String message = rootMessages(failure);
                    assertThat(message)
                            .contains("manzhan.wx.provider")
                            // 报错必须点名合法取值，否则运维无从下手
                            .contains("stub")
                            .contains("demo")
                            .contains("real");
                });
    }

    /**
     * 递归收集异常链上的全部消息（去重后拼接）。
     *
     * @param throwable 异常链根节点
     * @return 拼接后的消息文本
     */
    private static String rootMessages(Throwable throwable) {
        StringBuilder sb = new StringBuilder();
        for (Throwable t = throwable; t != null && sb.length() < 8000; t = t.getCause()) {
            if (t.getMessage() != null) {
                sb.append(t.getMessage()).append('\n');
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return sb.toString();
    }

    // ==================== 演示 openid 稳定性 ====================

    @Test
    @DisplayName("演示档：不同 code 必须得到同一 openid（否则每登录一次就是一个新用户）")
    void 演示档openid必须稳定() {
        runner.withPropertyValues(DEMO_PROFILE_PROPS)
                .run(ctx -> {
                    WxAuthProvider provider = ctx.getBean(WxAuthProvider.class);

                    // wx.login() 每次返回不同的 code，这是本用例的前提
                    WxSession first = provider.code2Session("code-from-first-login");
                    WxSession second = provider.code2Session("code-from-second-login");

                    assertThat(first.openid())
                            .as("演示档 openid 必须与 code 无关，否则中途重新登录会「丢失」订单与票券")
                            .isEqualTo(second.openid());
                    assertThat(first.unionid()).isEqualTo(second.unionid());
                    // 可识别前缀：排障时一眼认出这是演示账号
                    assertThat(first.openid()).startsWith("demo_openid_");
                });
    }

    @Test
    @DisplayName("演示档：code 为空仍须失败，不得伪装成登录成功")
    void 演示档空code必须失败() {
        runner.withPropertyValues(DEMO_PROFILE_PROPS)
                .run(ctx -> {
                    WxAuthProvider provider = ctx.getBean(WxAuthProvider.class);
                    // 演示档忽略 code「内容」，但绝不能忽略 code「缺失」：
                    // wx.login() 拿不到 code 说明宿主调用失败，
                    // 静默放行会把「登录失败」伪装成「登录成功」，排查时无从下手。
                    assertThat(Assertions.assertThrows(RuntimeException.class,
                            () -> provider.code2Session(""))).isNotNull();
                });
    }

    @Test
    @DisplayName("演示档：未配置 demo-openid 必须 fail-fast（不得静默兜底成固定账号）")
    void 演示档缺openid必须失败() {
        // 刻意不给默认值：若这里退化成「静默兜底」，
        // 「忘配环境变量」就会永远不被发现，现场表现为多场演示数据互相串。
        runner.withPropertyValues(
                        "manzhan.wx.provider=demo",
                        "spring.profiles.active=demo")
                .run(ctx -> {
                    assertThat(ctx).hasFailed();
                    assertThat(rootMessages(ctx.getStartupFailure()))
                            .contains("manzhan.wx.demo-openid");
                });
    }

    @Test
    @DisplayName("演示档：非 demo profile 启用即拒绝启动（防止固定 openid 外泄）")
    void 演示档profile断言() {
        runner.withPropertyValues(
                        "manzhan.wx.provider=demo",
                        "spring.profiles.active=prod",
                        "manzhan.wx.demo-openid=test-demo-user")
                .run(ctx -> {
                    assertThat(ctx).hasFailed();
                    // 非 demo profile 下启用演示档位必须被断言拦下
                    assertThat(rootMessages(ctx.getStartupFailure()))
                            .contains("spring.profiles.active");
                });
    }

    // ==================== 生产 / 本地路径零变化 ====================

    @Test
    @DisplayName("生产路径零变化：real 档行为不得被本轮改动影响")
    void real档行为不变() {
        runner.withPropertyValues(
                        "manzhan.wx.provider=real",
                        "spring.profiles.active=prod")
                .run(ctx -> {
                    WxAuthProvider provider = ctx.getBean(WxAuthProvider.class);
                    assertThat(provider).isInstanceOf(WxAuthProviderReal.class);
                    // 真实实现仍是「显式失败」（资质未接入），本轮未改动该语义
                    assertThat(Assertions.assertThrows(RuntimeException.class,
                            () -> provider.code2Session("any-code"))).isNotNull();
                });
    }

    @Test
    @DisplayName("桩档 openid 仍按 code 派生（本地联调口径未被改动）")
    void 桩档openid口径不变() {
        runner.withPropertyValues("spring.profiles.active=local")
                .run(ctx -> {
                    WxAuthProvider provider = ctx.getBean(WxAuthProvider.class);
                    String a = provider.code2Session("fixed-code").openid();
                    String b = provider.code2Session("fixed-code").openid();
                    String c = provider.code2Session("other-code").openid();
                    // 同 code ⇒ 同 openid（桩的既有语义，必须保持）
                    assertThat(a).isEqualTo(b).startsWith("stub_openid_");
                    // 不同 code ⇒ 不同 openid（桩**刻意**如此：本地联调靠固定 code 模拟同一用户）
                    assertThat(c).isNotEqualTo(a);
                });
    }
}