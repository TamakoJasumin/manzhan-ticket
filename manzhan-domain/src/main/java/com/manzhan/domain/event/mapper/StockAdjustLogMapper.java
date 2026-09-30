package com.manzhan.domain.event.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.event.entity.StockAdjustLog;

/**
 * StockAdjustLog Mapper（event 域只被 manzhan-api-admin 扫描，C 端按需自行声明扫描范围）。
 */
public interface StockAdjustLogMapper extends BaseMapper<StockAdjustLog> {
}
