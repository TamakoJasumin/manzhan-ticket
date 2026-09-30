package com.manzhan.api.admin.config;

import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigInteger;

/**
 * Jackson 序列化定制（管理端）。
 *
 * <p>与 C 端同策略：<b>包装类型 {@code Long}（ID 语义）序列化为字符串，基本类型 {@code long} 保持数字。</b>
 * 原因：雪花 ID 为 19 位，超过 JS 安全整数上限（2^53-1），直接输出数字会让前端静默丢精度；
 * 而分页总数、统计计数是基本类型 long，转字符串反而给前端添麻烦。
 *
 * <p>管理端 Vue3 同样运行在 JS 引擎里，面临完全相同的精度问题，因此两端必须保持一致口径。
 */
@Configuration
public class JacksonConfig {

    @Bean
    public SimpleModule longIdToStringModule() {
        SimpleModule module = new SimpleModule("longIdToStringModule");
        module.addSerializer(Long.class, ToStringSerializer.instance);
        module.addSerializer(BigInteger.class, ToStringSerializer.instance);
        return module;
    }
}
