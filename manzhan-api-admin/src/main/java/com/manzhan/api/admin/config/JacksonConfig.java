package com.manzhan.api.admin.config;

import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigInteger;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;

/**
 * Jackson 序列化定制（管理端）。
 *
 * <p>本类是「必须挂在应用级 ObjectMapper 上」的两条全局口径的唯一落地点：
 *
 * <h3>一、包装类型 {@code Long}（ID 语义）序列化为字符串，基本类型 {@code long} 保持数字</h3>
 * <p>原因：雪花 ID 为 19 位，超过 JS 安全整数上限（2^53-1），直接输出数字会让前端静默丢精度；
 * 而分页总数、统计计数是基本类型 long，转字符串反而给前端添麻烦。
 * <p>管理端 Vue3 同样运行在 JS 引擎里，面临完全相同的精度问题，因此两端必须保持一致口径。
 *
 * <h3>二、{@code LocalDateTime} 统一输出 {@code yyyy-MM-dd HH:mm:ss}（不带 {@code T}）</h3>
 * <p><b>为什么这件事不能靠 yml？</b>{@code application-shared.yml} 里的
 * {@code spring.jackson.date-format} 只对 {@code java.util.Date} 生效，对 {@code java.time.*}
 * <b>完全无效</b>：{@code LocalDateTime} 走 {@code JavaTimeModule} 的默认形态，输出成
 * {@code 2026-12-20T09:00:00}，与契约（docs/API-CONTRACTS.md（管理端篇）「时间格式」一行）要求的
 * {@code yyyy-MM-dd HH:mm:ss} 不符。yml 也没有「java.time 专用 date-format」这样的属性可用，
 * 因此唯一履约位置就是这里——把配置挪回 yml 是无效动作，别再试。
 * <p><b>为什么不改前端兜底？</b>前端 25+ 个视图的时间列都是
 * {@code <a-table-column data-index="createdAt" />} 原样渲染，前端兜底要改 40+ 处且新页面仍会漏；
 * 后端一处注册即全量履约，且管理端与 C 端口径一致。
 * <p><b>不做时区换算</b>：DB 会话 {@code +08:00} 与 {@code serverTimezone=Asia/Shanghai} 已保证
 * 取出来的就是东八区墙上时间（BR 7.6），这里只改「序列化形态」，数值原地不动。
 * <p>{@code LocalDate}（如 {@code sessionDate}、报表 {@code date}）Jackson 默认就是 ISO
 * {@code yyyy-MM-dd}，本就符合契约，故<b>故意不注册</b>，避免被误加上时分秒。
 */
@Configuration
public class JacksonConfig {

    /**
     * 出站形态：{@code yyyy-MM-dd HH:mm:ss}。
     *
     * <p>顺带抹掉纳秒小数（DB 是秒级 DATETIME，纳秒无意义）。
     * {@code DateTimeFormatter} 线程安全且不可变，故提为 {@code static final} 常量复用。
     */
    private static final DateTimeFormatter DATETIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * 入站形态：<b>同时接受 {@code T} 与空格两种分隔符</b>。
     *
     * <p>为何不直接复用 {@link #DATETIME_FORMAT}：Redis 里可能残留旧格式值。
     * {@code CacheConfig} 复用同一个应用级 {@code ObjectMapper} 做
     * {@code GenericJackson2JsonRedisSerializer}，若把反序列化收成「只认空格」的严格单一格式，
     * 旧缓存（历史 ISO 串）会在读取时直接抛异常。
     * <p>故用组合 formatter：日期 + 可选 {@code T} + 可选空格 + 时间，双向兼容。
     * 这是本方案唯一的回归风险点，务必保持「两种都收」。
     */
    private static final DateTimeFormatter DATETIME_PARSER =
            new DateTimeFormatterBuilder()
                    .append(DateTimeFormatter.ISO_LOCAL_DATE)
                    .optionalStart().appendLiteral('T').optionalEnd()
                    .optionalStart().appendLiteral(' ').optionalEnd()
                    .append(DateTimeFormatter.ISO_LOCAL_TIME)
                    .toFormatter();

    /**
     * ID 精度保护：包装类型 {@code Long} / {@code BigInteger} → 字符串。
     * 基本类型 {@code long} 不受影响（分页总数等仍为数字）。
     */
    @Bean
    public SimpleModule longIdToStringModule() {
        SimpleModule module = new SimpleModule("longIdToStringModule");
        module.addSerializer(Long.class, ToStringSerializer.instance);
        module.addSerializer(BigInteger.class, ToStringSerializer.instance);
        return module;
    }

    /**
     * 时间形态：{@code LocalDateTime} 出站空格格式、入站双格式兼容。
     *
     * <p>可行性说明：Spring Boot 把容器里的 {@code Module} bean 用
     * {@code modulesToInstall(...)} 收集，官方语义是「在 Spring 对 JSR-310 的自动检测<b>之后</b>注册」，
     * 因此本模块的 {@code LocalDateTime} 序列化器可以覆盖 {@code JavaTimeModule} 的 ISO 默认值
     * （前端拿到的 {@code id} 是字符串，已验证这两个 {@code SimpleModule} bean 确实被自动收集）。
     */
    @Bean
    public SimpleModule javaTimeFormatModule() {
        SimpleModule module = new SimpleModule("javaTimeFormatModule");
        module.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer(DATETIME_FORMAT));
        module.addDeserializer(LocalDateTime.class, new LocalDateTimeDeserializer(DATETIME_PARSER));
        return module;
    }
}
