package com.manzhan.domain.event.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.event.entity.Event;

/**
 * Event Mapper（event 域只被 manzhan-api-admin 扫描，C 端按需自行声明扫描范围）。
 */
public interface EventMapper extends BaseMapper<Event> {
}
