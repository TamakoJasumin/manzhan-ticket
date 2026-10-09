package com.manzhan.domain.cms.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.cms.entity.PublicCmsConfig;

/**
 * C 端内容配置只读 Mapper（表 {@code cms_config}）。
 *
 * <p><b>★ 必须在 {@code MiniAppApplication#@MapperScan} 白名单里</b>：
 * {@code @MapperScan} 是显式列举式（不含 {@code domain.admin.mapper}），
 * 新增本包后若忘记加入白名单，不会编译报错，而是<b>启动期</b>
 * {@code CmsController} 依赖注入失败 —— 属「编译过、起不来」的坑。
 * 2026-10-09 解除 B2 时已一并加入。
 *
 * <p>本接口<b>只暴露 {@link BaseMapper} 的通用只读能力</b>，
 * 刻意不声明任何自定义 SQL：C 端对 {@code cms_config} 的读需求
 * （按分组 + 状态 + 生效时间过滤）用 {@code LambdaQueryWrapper} 即可表达，
 * 无需 XML。这也是「让表访问面尽量小」的体现。
 */
public interface PublicCmsConfigMapper extends BaseMapper<PublicCmsConfig> {
}
