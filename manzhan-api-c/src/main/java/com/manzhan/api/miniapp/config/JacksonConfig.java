package com.manzhan.api.miniapp.config;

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
 * Jackson 序列化定制。
 *
 * <p><b>核心决策一：只把「包装类型 Long」序列化为字符串，基本类型 long 保持数字。</b>
 * 理由是这两类字段语义完全不同：
 * <ul>
 *   <li>{@code Long id}（包装类型）—— 雪花 ID 是 19 位，超过 JS 的
 *       {@code Number.MAX_SAFE_INTEGER}（2^53-1），直接给数字前端会静默丢精度。
 *       本项目约定<b>所有 ID 字段一律用包装类型 Long</b>（见 BaseEntity），因此全部转字符串。</li>
 *   <li>{@code long total}（基本类型）—— 分页总数、统计计数等。
 *       转成字符串会让前端拿到 "137" 而不是 137，反而制造麻烦。因此<b>不动</b>。</li>
 * </ul>
 *
 * <p><b>核心决策二：{@code LocalDateTime} 的格式在此显式注册，不能交给 yml。</b>
 * 原先本类的注释写的是「时区与时间格式不在这里设置，统一由 {@code spring.jackson.*} 管理」，
 * 该前提<b>已被实测证伪</b>：{@code application-shared.yml} 的
 * {@code spring.jackson.date-format} 只对 {@code java.util.Date} 生效，对 {@code java.time.*}
 * 完全无效，{@code LocalDateTime} 会按 {@code JavaTimeModule} 的默认 ISO 形态输出成
 * {@code 2026-12-20T09:00:00}（带 {@code T}），而契约
 * （docs/API-CONTRACT-MINIAPP.md「时间格式」一行）要求 {@code yyyy-MM-dd HH:mm:ss}。
 * <p>yml 里并不存在「java.time 专用的 date-format」属性，所以履约的唯一位置就是这里——
 * <b>不要再把这段配置挪回 yml</b>，那样只会静默失效。
 *
 * <p>时区本身仍由 {@code spring.jackson.time-zone} / DB 的 {@code serverTimezone=Asia/Shanghai}
 * 兜住（BR 7.6）：这里只改「序列化形态」，数值不做任何换算。
 */
@Configuration
public class JacksonConfig {

    /**
     * 出站形态：{@code yyyy-MM-dd HH:mm:ss}（顺带抹掉纳秒小数，DB 是秒级 DATETIME）。
     * {@code DateTimeFormatter} 线程安全且不可变，故提为 {@code static final} 常量。
     */
    private static final DateTimeFormatter DATETIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * 入站形态：<b>同时接受 {@code T} 与空格两种分隔符</b>。
     *
     * <p>不能收成「只认空格」的严格单一格式：应用级 {@code ObjectMapper} 会被复用于 Redis
     * 缓存的 JSON 读写，历史缓存值可能是带 {@code T} 的 ISO 串，严格模式会让旧缓存直接反序列化失败。
     */
    private static final DateTimeFormatter DATETIME_PARSER =
            new DateTimeFormatterBuilder()
                    .append(DateTimeFormatter.ISO_LOCAL_DATE)
                    .optionalStart().appendLiteral('T').optionalEnd()
                    .optionalStart().appendLiteral(' ').optionalEnd()
                    .append(DateTimeFormatter.ISO_LOCAL_TIME)
                    .toFormatter();

    @Bean
    public SimpleModule longIdToStringModule() {
        SimpleModule module = new SimpleModule("longIdToStringModule");
        // 仅包装类型 Long（ID 语义）
        module.addSerializer(Long.class, ToStringSerializer.instance);
        // 超大整数（如需要保留精度的运算结果）
        module.addSerializer(BigInteger.class, ToStringSerializer.instance);
        return module;
    }

    /**
     * 时间形态：{@code LocalDateTime} 出站空格格式、入站双格式兼容。
     *
     * <p>注册顺序有保障：Spring Boot 用 {@code modulesToInstall(...)} 收集容器里的 {@code Module}
     * bean，官方语义是「在 Spring 对 JSR-310 的自动检测<b>之后</b>注册」，
     * 因此能覆盖 {@code JavaTimeModule} 的 ISO 默认行为。
     * <p>{@code LocalDate}（如 {@code sessionDate}）默认 ISO 即 {@code yyyy-MM-dd}，符合契约，故意不动。
     */
    @Bean
    public SimpleModule javaTimeFormatModule() {
        SimpleModule module = new SimpleModule("javaTimeFormatModule");
        module.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer(DATETIME_FORMAT));
        module.addDeserializer(LocalDateTime.class, new LocalDateTimeDeserializer(DATETIME_PARSER));
        return module;
    }
}
