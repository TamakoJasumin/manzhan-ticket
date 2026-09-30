package com.manzhan.domain.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.admin.entity.AdminLoginLog;
import com.manzhan.domain.admin.entity.AdminOperationLog;
import com.manzhan.domain.admin.mapper.AdminLoginLogMapper;
import com.manzhan.domain.admin.mapper.AdminOperationLogMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 管理端日志查询服务（SYS-17 ~ SYS-19，ADM-A05/A06）。
 *
 * <p>日志<b>只读、不可删除、仅归档</b>（契约 SYS-17 说明），因此本服务只提供查询。
 * 时间范围为闭区间 [startTime, endTime]（yyyy-MM-dd HH:mm:ss）。
 */
@Service
public class AdminLogQueryService {

    private final AdminOperationLogMapper operationLogMapper;
    private final AdminLoginLogMapper loginLogMapper;

    public AdminLogQueryService(AdminOperationLogMapper operationLogMapper,
                                AdminLoginLogMapper loginLogMapper) {
        this.operationLogMapper = operationLogMapper;
        this.loginLogMapper = loginLogMapper;
    }

    /** SYS-17：操作日志分页。 */
    public Page<AdminOperationLog> pageOpLogs(String adminUsername, String module, String action,
                                              String result, String targetType, String targetId,
                                              LocalDateTime startTime, LocalDateTime endTime,
                                              PageQuery query) {
        LambdaQueryWrapper<AdminOperationLog> wrapper = new LambdaQueryWrapper<>();
        if (adminUsername != null && !adminUsername.isBlank()) {
            wrapper.like(AdminOperationLog::getAdminUsername, adminUsername);
        }
        if (module != null && !module.isBlank()) {
            wrapper.eq(AdminOperationLog::getModule, module);
        }
        if (action != null && !action.isBlank()) {
            wrapper.eq(AdminOperationLog::getAction, action);
        }
        if (result != null && !result.isBlank()) {
            wrapper.eq(AdminOperationLog::getResult, result);
        }
        if (targetType != null && !targetType.isBlank()) {
            wrapper.eq(AdminOperationLog::getTargetType, targetType);
        }
        if (targetId != null && !targetId.isBlank()) {
            wrapper.eq(AdminOperationLog::getTargetId, targetId);
        }
        if (startTime != null) {
            wrapper.ge(AdminOperationLog::getOperateTime, startTime);
        }
        if (endTime != null) {
            wrapper.le(AdminOperationLog::getOperateTime, endTime);
        }
        wrapper.orderByDesc(AdminOperationLog::getOperateTime).orderByDesc(AdminOperationLog::getId);
        return operationLogMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    /** SYS-18：操作日志详情。 */
    public AdminOperationLog requireOpLog(Long id) {
        AdminOperationLog log = operationLogMapper.selectById(id);
        if (log == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return log;
    }

    /** SYS-19：登录日志分页。 */
    public Page<AdminLoginLog> pageLoginLogs(String username, String loginType, String result,
                                             PageQuery query) {
        LambdaQueryWrapper<AdminLoginLog> wrapper = new LambdaQueryWrapper<>();
        if (username != null && !username.isBlank()) {
            wrapper.like(AdminLoginLog::getUsername, username);
        }
        if (loginType != null && !loginType.isBlank()) {
            wrapper.eq(AdminLoginLog::getLoginType, loginType);
        }
        if (result != null && !result.isBlank()) {
            wrapper.eq(AdminLoginLog::getResult, result);
        }
        wrapper.orderByDesc(AdminLoginLog::getLoginTime).orderByDesc(AdminLoginLog::getId);
        return loginLogMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }
}
