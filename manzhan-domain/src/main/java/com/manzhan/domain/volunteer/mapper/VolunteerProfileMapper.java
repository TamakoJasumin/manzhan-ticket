package com.manzhan.domain.volunteer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.volunteer.entity.VolunteerProfile;

/**
 * 志愿者档案 Mapper。
 *
 * <p><b>★ 双端白名单</b>：本包须同时加进 {@code MiniAppApplication} 与
 * {@code AdminApplication} 的 {@code @MapperScan}（志愿者档案两端都要读写）。
 */
public interface VolunteerProfileMapper extends BaseMapper<VolunteerProfile> {
}
