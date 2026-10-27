package com.manzhan.domain.field.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.field.entity.FieldEventLog;

/**
 * FieldEventLog Mapper。
 *
 * <p><b>仅管理端可见</b>：{@code AdminApplication} 的 {@code @MapperScan} 白名单包含
 * {@code com.manzhan.domain.field.mapper}，而 {@code MiniAppApplication} 既不含该包，
 * 也在 {@code @ComponentScan} 里排除了 {@code com.manzhan.domain.field..*} ——
 * 与 {@code domain.admin} 同款双保险（C 端禁止访问现场工单）。
 */
public interface FieldEventLogMapper extends BaseMapper<FieldEventLog> {
}
