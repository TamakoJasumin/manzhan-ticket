package com.manzhan.domain.cms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.cms.entity.PublicDictData;

/**
 * C 端字典数据只读 Mapper（表 {@code dict_data}）。
 *
 * <p><b>★ 必须在 {@code MiniAppApplication#@MapperScan} 白名单里</b>：
 * 该白名单是显式列举式，本包 {@code com.manzhan.domain.cms.mapper}
 * 已于 2026-10-09 解除 B2 时加入，故本接口无需再改启动类。
 * （忘记加白名单的表现是「编译过、起不来」—— 启动期依赖注入失败，不报错在编译期。）
 *
 * <p>只暴露 {@link BaseMapper} 的通用只读能力，不声明自定义 SQL：
 * 「按字典编码 + 启用状态 + 排序号」用 {@code LambdaQueryWrapper} 即可表达。
 */
public interface PublicDictDataMapper extends BaseMapper<PublicDictData> {
}
