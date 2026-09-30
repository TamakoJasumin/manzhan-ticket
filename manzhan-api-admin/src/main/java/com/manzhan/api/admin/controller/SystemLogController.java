package com.manzhan.api.admin.controller;

import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.domain.admin.entity.AdminLoginLog;
import com.manzhan.domain.admin.entity.AdminOperationLog;
import com.manzhan.domain.admin.service.AdminLogQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

/**
 * 系统管理 · 日志（契约 §5.2 SYS-17 ~ SYS-19，ADM-A05/A06）。
 *
 * <p>日志只读、不可删除。列表/详情直接返回实体（字段与契约一一对应，
 * 实体即契约形状，不再造一层 DTO）。
 */
@RestController
@RequestMapping("/api/admin/system")
@Tag(name = "系统管理 · 日志", description = "操作日志列表/详情（前后值对比）、登录日志")
public class SystemLogController {

    private final AdminLogQueryService logQueryService;

    public SystemLogController(AdminLogQueryService logQueryService) {
        this.logQueryService = logQueryService;
    }

    /** API-SYS-17 操作日志列表。 */
    @GetMapping("/op-logs")
    @PreAuthorize("@admAuth.has('adm:system:log:view')")
    @Operation(summary = "操作日志列表", description = "多条件筛选；时间范围闭区间")
    public R<PageResult<AdminOperationLog>> opLogs(
            @RequestParam(required = false) String adminUsername,
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String result,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime startTime,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime endTime,
            PageQuery query) {
        var page = logQueryService.pageOpLogs(adminUsername, module, action, result,
                targetType, targetId, startTime, endTime, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** API-SYS-18 操作日志详情（含 before/after 前后值对比）。 */
    @GetMapping("/op-logs/{id}")
    @PreAuthorize("@admAuth.has('adm:system:log:view')")
    @Operation(summary = "操作日志详情", description = "requestParams/beforeValue/afterValue 为 JSON 字符串")
    public R<AdminOperationLog> opLogDetail(@PathVariable Long id) {
        return R.ok(logQueryService.requireOpLog(id));
    }

    /** API-SYS-19 登录日志列表。 */
    @GetMapping("/login-logs")
    @PreAuthorize("@admAuth.has('adm:system:log:view')")
    @Operation(summary = "登录日志列表", description = "username 模糊；loginType=LOGIN/LOGOUT；result=SUCCESS/FAIL")
    public R<PageResult<AdminLoginLog>> loginLogs(
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String loginType,
            @RequestParam(required = false) String result,
            PageQuery query) {
        var page = logQueryService.pageLoginLogs(username, loginType, result, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }
}
