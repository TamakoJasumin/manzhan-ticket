package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.dto.user.UserExportRequest;
import com.manzhan.api.admin.security.AdminPrincipal;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.admin.entity.ExportTask;
import com.manzhan.domain.admin.model.RealnameAuditItem;
import com.manzhan.domain.user.model.RealnameRevealView;
import com.manzhan.domain.admin.service.ExportTaskService;
import com.manzhan.domain.user.entity.User;
import com.manzhan.domain.user.model.RealnameMaskView;
import com.manzhan.domain.user.model.UserProfileDetail;
import com.manzhan.domain.user.service.UserAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * C 端用户管理（契约 §5.10 USER-01 ~ USER-04 / USER-06 / USER-07，ADM-J01 ~ J04 / J06）。
 *
 * <p>所有出参均为脱敏形态（phone_mask / real_name_mask / id_card_mask）；
 * 明文查看（USER-03）为「二次授权 + 强审计」接口，解密由 domain 层 SensitiveCrypto 完成。
 * 用户导出（USER-05，P2）后续批次。
 *
 * <p><b>端点共 6 个</b>：USER-01 列表、USER-02 详情概览、USER-03 实名明文查看、
 * USER-04 封禁/解封、USER-06 实名访问审计报表、USER-07 用户实名列表。
 * （USER-02 / USER-06 原位于 {@code UserDetailController}，为收口合并而移入本类，
 * 路径与逻辑未变。）
 */
@RestController
@RequestMapping("/api/admin/user")
@Tag(name = "用户管理", description = "C 端用户列表（脱敏）、详情概览、实名列表、明文查看留痕、封禁/解封、实名访问审计")
public class UserAdminController {

    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** USER-05 导出的任务类型：{@code ExportTask.export_type} 已含 {@code USER}。 */
    private static final String EXPORT_TYPE_USER = "USER";

    /** 并发导出超限（契约 §3.1 `40040`，HTTP 429）；把通道实现的 40002 纠正为契约码。 */
    private static final int CODE_EXPORT_CONCURRENT_LIMIT = 40040;

    private final UserAdminService userAdminService;
    private final ExportTaskService exportTaskService;

    public UserAdminController(UserAdminService userAdminService,
                               ExportTaskService exportTaskService) {
        this.userAdminService = userAdminService;
        this.exportTaskService = exportTaskService;
    }

    /** USER-01 用户列表（全脱敏）。 */
    @GetMapping("/list")
    @PreAuthorize("@admAuth.has('adm:user:view')")
    @Operation(summary = "用户列表", description = "keyword 匹配展示 ID/昵称；status：NORMAL/BANNED/CANCELLED")
    public R<PageResult<User>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            PageQuery query) {
        var page = userAdminService.pageUsers(keyword, status, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** USER-07 某用户实名列表（脱敏投影，无任何密文）。 */
    @GetMapping("/{id}/realnames")
    @PreAuthorize("@admAuth.has('adm:user:realname:view')")
    @Operation(summary = "用户实名列表", description = "仅脱敏形态；明文查看走 /realname/reveal 并留审计")
    public R<List<RealnameMaskView>> realnames(@PathVariable Long id) {
        return R.ok(userAdminService.realnamesOf(id));
    }

    /** USER-03 实名明文查看（二次授权 + 强审计，解密走 SensitiveCrypto）。 */
    @PostMapping("/{id}/realname/reveal")
    @PreAuthorize("@admAuth.has('adm:user:realname:reveal')")
    @OperationLog(module = "用户管理", action = "实名明文查看", targetType = "realname",
            recordParams = false)
    @Operation(summary = "实名明文查看",
            description = "二次授权 + 审计留痕；返回明文姓名/证件号，前端按 revealExpireSeconds 自动遮蔽")
    public R<RealnameRevealView> reveal(@PathVariable Long id,
                                        @RequestParam Long realnameId) {
        return R.ok(userAdminService.revealRealname(
                SecurityUtils.currentPrincipal().adminId(), id, realnameId));
    }

    /** USER-04 封禁 / 解封（幂等）。 */
    @PostMapping("/{id}/ban")
    @PreAuthorize("@admAuth.has('adm:user:ban')")
    @OperationLog(module = "用户管理", action = "封禁/解封用户", targetType = "user")
    @Operation(summary = "封禁/解封用户", description = "NORMAL ↔ BANNED；ban=true 必填原因")
    public R<Map<String, Object>> ban(@PathVariable Long id,
                                      @RequestParam boolean ban,
                                      @RequestParam(required = false) String reason) {
        if (ban && (reason == null || reason.isBlank())) {
            return R.fail(40002, "封禁时必须填写原因");
        }
        User user = userAdminService.ban(SecurityUtils.currentPrincipal().adminId(), id, ban, reason);
        return R.ok(Map.of("id", user.getId(), "status", user.getStatus()));
    }

    /**
     * USER-02 用户详情概览：基本信息 + 脱敏实名 + 订单 / 票券 / 报名统计（不存在返回 40050）。
     */
    @GetMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:user:view')")
    @Operation(summary = "用户详情概览",
            description = "含脱敏手机号与脱敏实名（无密文），以及订单数/票券数/报名数统计")
    public R<UserProfileDetail> detail(@PathVariable Long id) {
        // 只读接口仍需身份上下文：越权由 @PreAuthorize 拦截，此处显式取值以暴露「未登录即调用」的异常
        SecurityUtils.currentPrincipal();
        return R.ok(userAdminService.profile(id));
    }

    /**
     * USER-06 实名访问审计报表：谁在何时对哪个用户做过明文查看（仅 metadata，不含明文）。
     *
     * <p>数据来源 {@code admin_operation_log}：筛 {@code target_type = realname} 且
     * {@code action = 实名明文查看}，与 USER-03 的 {@code @OperationLog} 取值一一对应。
     */
    @GetMapping("/realname-audit")
    @PreAuthorize("@admAuth.has('adm:user:realname:audit')")
    @Operation(summary = "实名访问审计报表",
            description = "支持时间范围与操作人筛选；只返回审计元数据，不返回实名明文")
    public R<PageResult<RealnameAuditItem>> realnameAudit(
            @RequestParam(required = false) String adminUsername,
            @RequestParam(required = false) Long operatorId,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false) String result,
            @RequestParam(required = false) String startTime,
            @RequestParam(required = false) String endTime,
            PageQuery query) {
        var page = userAdminService.pageAudits(adminUsername, operatorId, targetId, result,
                parseOpt(startTime), parseOpt(endTime), query);
        List<RealnameAuditItem> items = userAdminService.toItems(page.getRecords());
        return R.ok(PageResult.of(items, page.getTotal(), page.getCurrent(), page.getSize()));
    }

    /**
     * USER-05 导出用户（ADM-J05，异步任务）。
     *
     * <p>筛选与 USER-01 列表一致；导出列仅 user 表脱敏/非敏感列（9 列白名单），
     * <b>绝不 join 实名表、绝不导出 openid/unionid/手机号密文</b>。
     * 复用 {@link ExportTaskService}（{@code export_type=USER}）做「异步 + 水印 + 同账号并发 ≤1
     * + 5 分钟幂等」；并发超限的 40002 在调用侧映射为契约码 40040。
     * 同步返回 {@code taskId}，进度与下载走 {@code GET /report/export-tasks/{taskId}}。
     */
    @PostMapping("/export")
    @PreAuthorize("@admAuth.has('adm:user:export')")
    @OperationLog(module = "用户管理", action = "导出用户", targetType = "user")
    @Operation(summary = "导出用户", description = "异步任务，同步返回 taskId；CSV 9 列白名单（脱敏手机号，无实名/无密文），带操作人水印")
    public R<Map<String, Object>> export(@Valid @RequestBody UserExportRequest request) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        // 先取数再建任务：行数越界时直接拒绝，不留一条注定失败的 QUEUED 任务
        List<User> users = userAdminService.listForExport(request.keyword(), request.status());
        ExportTask task = createExportTask(principal, EXPORT_TYPE_USER,
                paramsJson(request), request.fileName(), params -> userAdminService.userExportRows(users));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("taskId", task.getTaskId());
        data.put("taskStatus", task.getStatus());
        data.put("estimatedRows", users.size());
        data.put("async", true);
        return R.ok(data);
    }

    /**
     * 创建导出任务，并把通道的并发限流错误码纠正为契约码。
     *
     * <p>{@code ExportTaskService#createTask} 对「同账号并发导出 &gt; 1」抛 {@code 40002}；
     * 契约 §3.1 规定该场景应返回 {@code 40040}（HTTP 429），故在调用侧做一次码值映射。
     */
    private ExportTask createExportTask(AdminPrincipal principal, String exportType,
                                        String paramsJson, String fileName,
                                        Function<String, List<List<String>>> rowsProvider) {
        try {
            return exportTaskService.createTask(principal.adminId(), principal.username(),
                    exportType, paramsJson, fileName, rowsProvider);
        } catch (BizException e) {
            if (e.getCode() == 40002) {
                throw new BizException(CODE_EXPORT_CONCURRENT_LIMIT, 429, e.getMessage());
            }
            throw e;
        }
    }

    /** 导出任务的筛选参数快照（同时作为 5 分钟幂等键的一部分）。 */
    private String paramsJson(UserExportRequest request) {
        return "{\"keyword\":" + quote(request.keyword())
                + ",\"status\":" + quote(request.status()) + "}";
    }

    private String quote(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder(value.length() + 2);
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c);
            }
        }
        return sb.append('"').toString();
    }

    /** 可选时间解析（契约 §5.0 入参格式）：空串 / null 视为不传。 */
    private LocalDateTime parseOpt(String value) {
        return value == null || value.isBlank() ? null : LocalDateTime.parse(value.trim(), DATETIME);
    }
}
