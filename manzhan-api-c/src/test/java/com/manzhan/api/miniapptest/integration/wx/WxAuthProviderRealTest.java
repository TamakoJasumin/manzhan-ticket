package com.manzhan.api.miniapptest.integration.wx;

import com.manzhan.api.miniapp.integration.wx.WxAuthProviderReal;
import com.manzhan.domain.config.WxProperties;
import com.manzhan.domain.integration.wx.WxAuthProvider;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link WxAuthProviderReal} 装配与 fail-fast 验证。
 *
 * <p>登录侧已删除 stub / demo 假实现（2026-10-10 裁决），唯一实现恒为真实 jscode2session。
 * 原「provider × 实现类」条件装配矩阵随之消失，本测试锁定新的三条不变式：
 * <ol>
 *   <li><b>登录实现恒为 real</b>：无论 {@code manzhan.wx.provider} 取什么值
 *       （该配置现在只决定支付侧实现）；</li>
 *   <li><b>凭据缺失必须启动即失败</b>（app-id / app-secret 任一缺失，不得拖到首次登录）；</li>
 *   <li><b>code 缺失必须登录失败</b>，不得伪装成功。</li>
 * </ol>
 *
 * <p>用 {@link ApplicationContextRunner} 而非 {@code @SpringBootTest}：
 * 断言 bean 装配与启动失败不需要数据源 / Redis，runner 纯内存、秒级。
 *
 * <p>⚠️ <b>为什么本类住在 {@code miniapptest} 而不是 {@code miniapp} 包</b>（2026-10-23）：
 * 本类携带 {@link Providers} 这个 {@code @Configuration}（内含
 * {@code @EnableConfigurationProperties(WxProperties.class)}）。而
 * {@code MiniAppApplication} 的 {@code @ComponentScan} 基包是
 * {@code com.manzhan.api.miniapp} —— 测试类目录同样在测试 classpath 上，
 * 一旦本类住在被扫描的包树下，{@code Providers} 会被当成正式配置类扫进
 * <b>任何一个</b> {@code @SpringBootTest} 的上下文，与 {@code WxProperties}
 * 自带的 {@code @Component} 注册撞车（{@code No qualifying bean ... found 2}），
 * 让全上下文集成测试全部起不来。测试夹具类必须住在扫描基包之外，
 * 这是 api-c 加第一条全上下文集成测试时踩出来的坑。
 */
class WxAuthProviderRealTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(WxProperties.class)
    @Import(WxAuthProviderReal.class)
    static class Providers {
    }

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(Providers.class);

    /** 凭据齐全的最小属性集（真实实现的 @PostConstruct 自检必需）。 */
    private static final String[] CREDS = {
            "manzhan.wx.app-id=wx-test-appid",
            "manzhan.wx.app-secret=test-secret"
    };

    // ==================== 1. 登录实现恒为 real ====================

    @Test
    @DisplayName("provider 缺省 / stub / demo / 乱值，登录实现都是 WxAuthProviderReal")
    void 登录实现恒为real() {
        // 缺省（不配 provider）
        runner.withPropertyValues(CREDS).run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).hasSingleBean(WxAuthProvider.class);
            assertThat(ctx.getBean(WxAuthProvider.class)).isInstanceOf(WxAuthProviderReal.class);
        });
        // provider=stub（支付侧本地桩，登录不受影响）
        runner.withPropertyValues(concat(CREDS, "manzhan.wx.provider=stub")).run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx.getBean(WxAuthProvider.class)).isInstanceOf(WxAuthProviderReal.class);
        });
        // provider=demo（支付侧演示档，登录不受影响）
        runner.withPropertyValues(concat(CREDS, "manzhan.wx.provider=demo")).run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx.getBean(WxAuthProvider.class)).isInstanceOf(WxAuthProviderReal.class);
        });
        // 乱值（历史上会因条件装配导致登录 bean 缺失 ⇒ P0；现登录无档位，必须不受影响）
        runner.withPropertyValues(concat(CREDS, "manzhan.wx.provider=mock")).run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx.getBean(WxAuthProvider.class)).isInstanceOf(WxAuthProviderReal.class);
        });
    }

    // ==================== 2. 凭据缺失必须 fail-fast ====================

    @Test
    @DisplayName("缺 app-id ⇒ 启动即失败（不得拖到首次登录才暴露）")
    void 缺appid必须失败() {
        runner.withPropertyValues("manzhan.wx.app-secret=test-secret").run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(rootMessages(ctx.getStartupFailure()))
                    .contains("manzhan.wx.app-id");
        });
    }

    @Test
    @DisplayName("缺 app-secret ⇒ 启动即失败")
    void 缺secret必须失败() {
        runner.withPropertyValues("manzhan.wx.app-id=wx-test-appid").run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(rootMessages(ctx.getStartupFailure()))
                    .contains("manzhan.wx.app-secret");
        });
    }

    // ==================== 3. code 缺失必须登录失败 ====================

    @Test
    @DisplayName("code 为空 ⇒ 抛登录失败，不得伪装成登录成功")
    void 空code必须失败() {
        runner.withPropertyValues(CREDS).run(ctx -> {
            assertThat(ctx).hasNotFailed();
            WxAuthProvider provider = ctx.getBean(WxAuthProvider.class);
            assertThat(Assertions.assertThrows(RuntimeException.class,
                    () -> provider.code2Session(""))).isNotNull();
        });
    }

    // ==================== 工具 ====================

    private static String[] concat(String[] base, String... extra) {
        String[] all = new String[base.length + extra.length];
        System.arraycopy(base, 0, all, 0, base.length);
        System.arraycopy(extra, 0, all, base.length, extra.length);
        return all;
    }

    /**
     * 递归收集异常链上的全部消息（去重前简单拼接，截断到 8000 字符）。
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
}
