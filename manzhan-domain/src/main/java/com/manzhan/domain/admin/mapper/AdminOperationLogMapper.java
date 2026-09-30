package com.manzhan.domain.admin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.admin.entity.AdminOperationLog;

/** 管理端操作日志 Mapper（仅追加，不允许删除，仅归档）。 */
public interface AdminOperationLogMapper extends BaseMapper<AdminOperationLog> {
}
