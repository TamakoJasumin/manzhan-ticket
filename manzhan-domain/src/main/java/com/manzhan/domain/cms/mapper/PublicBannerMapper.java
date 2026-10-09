package com.manzhan.domain.cms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.cms.entity.PublicBanner;

/**
 * C 端推广位只读 Mapper（表 {@code banner}）。
 *
 * <p><b>★ 已在 {@code MiniAppApplication#@MapperScan} 白名单里</b>：
 * 2026-10-09 解除 B2 时白名单加入了整个 {@code com.manzhan.domain.cms.mapper} 包，
 * 故本接口<b>无需再改启动类</b>（与 {@code PublicCmsConfigMapper} 同一批）。
 *
 * <p>与 {@code PublicCmsConfigMapper} 同一范式：本接口<b>只暴露
 * {@link BaseMapper} 的通用只读能力</b>，刻意不声明任何自定义 SQL ——
 * C 端对 {@code banner} 的读需求（状态 + 展示位过滤、sort 升序）
 * 用 {@code LambdaQueryWrapper} 即可表达，无需 XML。
 */
public interface PublicBannerMapper extends BaseMapper<PublicBanner> {
}
