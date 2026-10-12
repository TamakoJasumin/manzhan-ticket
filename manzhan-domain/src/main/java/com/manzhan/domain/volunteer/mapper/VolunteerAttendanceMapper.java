package com.manzhan.domain.volunteer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.volunteer.entity.VolunteerAttendance;

/**
 * 志愿者有效出勤流水 Mapper。
 *
 * <p><b>★ 双端白名单</b>：本包须同时加进 {@code MiniAppApplication} 与
 * {@code AdminApplication} 的 {@code @MapperScan}（C 端签到写、管理端补签写 + 详情读）。
 */
public interface VolunteerAttendanceMapper extends BaseMapper<VolunteerAttendance> {
}
