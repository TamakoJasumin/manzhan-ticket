package com.manzhan.api.miniapp.config;

import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigInteger;

/**
 * Jackson 序列化定制。
 *
 * <p><b>核心决策：只把「包装类型 Long」序列化为字符串，基本类型 long 保持数字。</b>
 * 理由是这两类字段语义完全不同：
 * <ul>
 *   <li>{@code Long id}（包装类型）—— 雪花 ID 是 19 位，超过 JS 的
 *       {@code Number.MAX_SAFE_INTEGER}（2^53-1），直接给数字前端会静默丢精度。
 *       本项目约定<b>所有 ID 字段一律用包装类型 Long</b>（见 BaseEntity），因此全部转字符串。</li>
 *   <li>{@code long total}（基本类型）—— 分页总数、统计计数等。
 *       转成字符串会让前端拿到 "137" 而不是 137，反而制造麻烦。因此<b>不动</b>。</li>
 * </ul>
 *
 * <p>时区与时间格式不在这里设置，统一由 {@code application-shared.yml} 的
 * {@code spring.jackson.*} 管理，避免同一件事两处配置。
 */
@Configuration
public class JacksonConfig {

    @Bean
    public SimpleModule longIdToStringModule() {
        SimpleModule module = new SimpleModule("longIdToStringModule");
        // 仅包装类型 Long（ID 语义）
        module.addSerializer(Long.class, ToStringSerializer.instance);
        // 超大整数（如需要保留精度的运算结果）
        module.addSerializer(BigInteger.class, ToStringSerializer.instance);
        return module;
    }
}
