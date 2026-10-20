package com.manzhan.api.admin.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.dto.signup.SignupBatchAuditRequest;
import com.manzhan.api.admin.dto.signup.SignupCheckinItem;
import com.manzhan.api.admin.dto.signup.SignupCheckinRequest;
import com.manzhan.api.admin.dto.signup.SignupExportRequest;
import com.manzhan.api.admin.security.AdminPrincipal;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.api.admin.util.RequestUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.admin.entity.ExportTask;
import com.manzhan.domain.admin.service.ExportTaskService;
import com.manzhan.domain.event.error.EventErrorCode;
import com.manzhan.domain.signup.entity.SignupCheckin;
import com.manzhan.domain.signup.entity.SignupItem;
import com.manzhan.domain.signup.entity.SignupMaterial;
import com.manzhan.domain.signup.entity.SignupRecord;
import com.manzhan.domain.signup.model.MaterialDownloadView;
import com.manzhan.domain.signup.model.SignupBatchAuditResult;
import com.manzhan.domain.signup.model.SignupCheckinQueueItem;
import com.manzhan.domain.signup.model.SignupMaterialView;
import com.manzhan.domain.signup.service.SignupMaterialService;
import com.manzhan.domain.signup.service.SignupService;
import com.manzhan.domain.user.entity.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 报名管理（契约 §5.8 SIG-01 ~ SIG-13，ADM-H01 ~ H07）。
 *
 * <p><b>合并说明</b>：本类由原 {@code SignupController}（SIG-01~08）、
 * {@code SignupBatchController}（SIG-10 / SIG-11）、
 * {@code SignupCheckinController}（SIG-12 / SIG-13）合并而来，共 11 个端点。
 * 端点的方法 / 路径 / 权限标识 / 返回值<b>逐条照搬，未做任何修改</b>；
 * 底层三个服务类也已合并为单个 {@link SignupService}，故本类只注入它与
 * {@link ExportTaskService}。
 *
 * <p><b>材料访问（SIG-08 / SIG-09）</b>由 {@link SignupMaterialService} 承接：
 * 前者给签名 URL 供预览，后者给下载地址并<b>必留痕</b>（ADM-H04）。
 * 与 SIG-06 的裸 {@code file_url} 分工明确，详见两个端点的注释。
 */
@RestController
@RequestMapping("/api/admin/signup")
@Tag(name = "报名管理", description = "报名项目 CRUD、报名记录审核与批量审核、导出、资质材料、现场签到")
public class SignupController {

    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * 报名记录导出的任务类型。
     *
     * <p>{@code ExportTask.export_type} 的注释枚举为
     * {@code ORDER / SIGNUP / VERIFY / SALES / SESSION / REFUND / USER / REDEEM_CODE}，
     * 其中 {@code SIGNUP} 与报名记录完全对应，无需另造枚举值。
     */
    private static final String EXPORT_TYPE_SIGNUP = "SIGNUP";

    /** 并发导出超限（契约 §3.1 `40040`，HTTP 429）；用于把通道实现的 40002 纠正为契约码。 */
    private static final int CODE_EXPORT_CONCURRENT_LIMIT = 40040;

    private final SignupService signupService;
    private final SignupMaterialService signupMaterialService;
    private final ExportTaskService exportTaskService;

    public SignupController(SignupService signupService,
                            SignupMaterialService signupMaterialService,
                            ExportTaskService exportTaskService) {
        this.signupService = signupService;
        this.signupMaterialService = signupMaterialService;
        this.exportTaskService = exportTaskService;
    }

    /**
     * 项目保存请求体（SIG-02/03；V7 补 {@code category} / {@code grantPassType}）。
     *
     * <ul>
     *   <li>{@code category}：NORMAL 普通 / VOLUNTEER 志愿者招募；空 = 保持原值
     *       （新建走 DB 默认 NORMAL）。此前该字段**完全缺失**，导致管理端建不出
     *       志愿者招募项，只能手写 SQL 改库。</li>
     *   <li>{@code grantPassType}：联动发证类型（BR-PASS-012）。空 = 不发证；
     *       {@code COSER_FREE} / {@code OFFICIAL_PHOTOGRAPHER} 审核通过后发；
     *       {@code STAFF} 签到成功后发。**不接受 VOLUNTEER**（该类型只走档案页申证）。</li>
     * </ul>
     */
    public record ItemSaveRequest(
            @NotNull(message = "请选择所属活动") Long eventId,
            @NotBlank(message = "请输入项目名称") String name,
            String category,
            String grantPassType,
            String coverUrl,
            String description,
            String formSchema,
            Boolean requireRealname,
            Boolean requireMaterial,
            String materialDesc,
            Integer quota,
            String signupStartTime,
            String signupEndTime,
            Boolean checkinEnabled,
            String status,
            Integer sort,
            Long version) {
    }

    /** SIG-07 审核请求体。 */
    public record AuditRequest(
            @NotNull(message = "缺少审核动作") String action,
            String opinion) {
    }

    // ==================== 项目（SIG-01 ~ 04） ====================

    /** SIG-01 报名项目列表。 */
    @GetMapping("/items")
    @PreAuthorize("@admAuth.has('adm:signup:view')")
    @Operation(summary = "报名项目列表", description = "eventId/status 精确；name 模糊")
    public R<PageResult<SignupItem>> items(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            PageQuery query) {
        var page = signupService.pageItems(eventId, status, keyword, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** SIG-02 新增报名项目。 */
    @PostMapping("/items")
    @PreAuthorize("@admAuth.has('adm:signup:item')")
    @OperationLog(module = "报名管理", action = "新增报名项目", targetType = "signup_item")
    @Operation(summary = "新增报名项目", description = "formSchema JSON 由管理端配置、C 端渲染")
    public R<Map<String, Long>> createItem(@Valid @RequestBody ItemSaveRequest request) {
        SignupItem item = new SignupItem();
        copyItem(item, request);
        Long id = signupService.createItem(SecurityUtils.currentPrincipal().adminId(), item);
        return R.ok(Map.of("id", id));
    }

    /** SIG-03 编辑报名项目（乐观锁）。 */
    @PutMapping("/items/{id}")
    @PreAuthorize("@admAuth.has('adm:signup:item')")
    @OperationLog(module = "报名管理", action = "编辑报名项目", targetType = "signup_item")
    @Operation(summary = "编辑报名项目", description = "version 乐观锁")
    public R<Void> updateItem(@PathVariable Long id, @Valid @RequestBody ItemSaveRequest request) {
        SignupItem patch = new SignupItem();
        copyItem(patch, request);
        signupService.updateItem(SecurityUtils.currentPrincipal().adminId(), id, patch, request.version());
        return R.ok();
    }

    /** SIG-04 删除报名项目（有记录即拒绝）。 */
    @DeleteMapping("/items/{id}")
    @PreAuthorize("@admAuth.has('adm:signup:item')")
    @OperationLog(module = "报名管理", action = "删除报名项目", targetType = "signup_item")
    @Operation(summary = "删除报名项目", description = "已有报名记录不可删除")
    public R<Void> deleteItem(@PathVariable Long id) {
        signupService.deleteItem(id);
        return R.ok();
    }

    // ==================== 记录与审核（SIG-05 ~ 07） ====================

    /** SIG-05 报名记录列表。 */
    @GetMapping("/records")
    @PreAuthorize("@admAuth.has('adm:signup:view')")
    @Operation(summary = "报名记录列表", description = "itemId/eventId/status 过滤；按申请时间升序（先到先审）")
    public R<PageResult<SignupRecord>> records(
            @RequestParam(required = false) Long itemId,
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) String status,
            PageQuery query) {
        var page = signupService.pageRecords(itemId, eventId, status, null, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** SIG-06 报名记录详情（含表单值与材料列表）。 */
    @GetMapping("/records/{id}")
    @PreAuthorize("@admAuth.has('adm:signup:view')")
    @Operation(summary = "报名记录详情", description = "含 form_data JSON 与材料元数据（下载待签名 URL）")
    public R<Map<String, Object>> recordDetail(@PathVariable Long id) {
        SignupRecord record = signupService.requireRecord(id);
        List<SignupMaterial> materials = signupService.materialsOf(id);
        return R.ok(Map.of("record", record, "materials", materials));
    }

    /** SIG-07 单条审核（通过/退回/未通过 + 意见）。 */
    @PostMapping("/records/{id}/audit")
    @PreAuthorize("@admAuth.has('adm:signup:audit')")
    @OperationLog(module = "报名管理", action = "报名审核", targetType = "signup_record")
    @Operation(summary = "报名审核", description = "action：APPROVED/RETURNED/REJECTED；退回与未通过意见必填；通过校验名额")
    public R<SignupRecord> audit(@PathVariable Long id, @Valid @RequestBody AuditRequest request) {
        var principal = SecurityUtils.currentPrincipal();
        SignupRecord record = signupService.audit(principal.adminId(), principal.username(),
                id, request.action(), request.opinion());
        return R.ok(record);
    }

    // ==================== SIG-08 / SIG-09 资质材料 ====================

    /**
     * SIG-08：资质材料列表（<b>签名 URL</b>，有效期 ≤ 30 分钟）。
     *
     * <p><b>与 SIG-06 的区别</b>：SIG-06 详情返回的是<b>裸 {@code file_url}</b>
     * （objectKey），供前端知道「有哪些材料」；
     * SIG-08 返回<b>换签后的可访问 URL</b>，供前端直接预览 ——
     * ADM-H04 要求「禁止裸链公开」，故这两者不可互相替代。
     *
     * <p><b>响应体用分页结构</b>（{@code list/total/pageNum/pageSize}）贴合契约示例，
     * 虽不提供分页参数：单条报名记录的材料量级极小（通常 1~5 份），
     * 一次性返回避免前端为预览一个附件多发一次分页请求。
     */
    @GetMapping("/records/{id}/materials")
    @PreAuthorize("@admAuth.has('adm:signup:view')")
    @Operation(summary = "资质材料列表",
            description = "返回 OSS 签名 URL（有效期 ≤ 30 分钟），禁止裸链公开")
    public R<PageResult<SignupMaterialView>> recordMaterials(@PathVariable Long id,
                                                              PageQuery query) {
        List<SignupMaterialView> materials = signupMaterialService.materials(id);
        return R.ok(PageResult.of(materials, materials.size(),
                query.normalizedPageNum(), query.normalizedPageSize()));
    }

    /**
     * SIG-09：材料下载（签名 URL + <b>必留痕</b>）。
     *
     * <p><b>留痕双重保障</b>：
     * <ol>
     *   <li>{@code @OperationLog} 切面记录「谁在何时调了这个接口」（含 IP）；</li>
     *   <li>{@code SignupMaterialService} 内的 {@code MaterialAccessTracer}
     *       额外记录「下载的是<b>哪一份材料</b>」（materialId / 报名记录 id / 文件名 / 材料类型），
     *       落 {@code admin_operation_log} 的 {@code before_value}，
     *       {@code target_type = signup_material} 使其可被审计查询直接命中。</li>
     * </ol>
     * 只做第 1 条是不够的：切面只知道「调了下载接口」，无法区分下载的是
     * 身份证件还是 cos 作品集，审计时无法回答「谁看过哪份证件」。
     *
     * <p><b>{@code recordParams = false}</b>：不把签名 URL 的查询参数写进审计表 ——
     * 签名是短期凭证，落库等于延长其可用窗口。
     *
     * <p><b>返回签名 URL 而非 302</b>：契约允许二者之一；
     * 选 URL 是因为 302 会让地址栏跳转、前端拿不到 {@code expiresIn}，
     * 也无法在签名过期后统一地「重新获取再重试」。
     */
    @GetMapping("/materials/{materialId}/download")
    @PreAuthorize("@admAuth.has('adm:signup:material:download')")
    @OperationLog(module = "报名管理", action = "下载报名材料", targetType = "signup_material",
            recordParams = false)
    @Operation(summary = "材料下载",
            description = "返回签名下载地址（有效期 ≤ 30 分钟）；每次下载写 admin_operation_log 留痕")
    public R<MaterialDownloadView> downloadMaterial(@PathVariable Long materialId) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        return R.ok(signupMaterialService.downloadUrl(materialId, principal.adminId(),
                principal.username(), RequestUtils.clientIp(currentRequest())));
    }

    /** 取当前请求（留痕需要 IP；取不到时降级为 null，不让审计信息缺失阻断下载）。 */
    private HttpServletRequest currentRequest() {
        var attributes = RequestContextHolder.getRequestAttributes();
        return attributes instanceof ServletRequestAttributes servletAttributes
                ? servletAttributes.getRequest() : null;
    }

    // ==================== SIG-10 批量审核 ====================

    /**
     * SIG-10：统一意见批量审核（逐条独立提交，失败不回滚）。
     *
     * <p>全部成功返回 {@code code = 0}；只要有任意一条失败，返回业务码
     * {@code 41023}「批量操作部分失败，请查看明细」（HTTP 200），
     * 并把 {@code successList / failList} 明细随 {@code data} 一并回传。
     */
    @PostMapping("/records/batch-audit")
    @PreAuthorize("@admAuth.has('adm:signup:audit')")
    @OperationLog(module = "报名管理", action = "批量审核报名", targetType = "signup_record")
    @Operation(summary = "批量审核报名记录",
            description = "统一意见逐条执行，单条失败不影响其余；返回成功/失败明细")
    public R<SignupBatchAuditResult> batchAudit(@Valid @RequestBody SignupBatchAuditRequest request) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        SignupBatchAuditResult result = signupService.batchAudit(
                principal.adminId(), principal.username(),
                request.recordIds(), request.decision(), request.opinion());
        if (result.failCount() == 0) {
            return R.ok(result);
        }
        // 契约 §6.1：部分失败 → 41023。此处不用 R.fail —— 它会把 data 置空，
        // 而「请查看明细」要求前端能拿到 failList，故直接构造响应体保留 data。
        return new R<>(EventErrorCode.BATCH_PARTIAL_FAILED.code(),
                EventErrorCode.BATCH_PARTIAL_FAILED.message(), result);
    }

    // ==================== SIG-11 报名记录导出 ====================

    /**
     * SIG-11：报名记录导出（异步任务 + 操作人水印）。
     *
     * <p>同步返回 {@code taskId}；进度与下载地址走通用导出任务查询接口
     * {@code GET /report/export-tasks/{taskId}}。
     */
    @PostMapping("/records/export")
    @PreAuthorize("@admAuth.has('adm:signup:export')")
    @OperationLog(module = "报名管理", action = "导出报名记录", targetType = "signup_record")
    @Operation(summary = "报名记录导出", description = "异步任务，同步返回 taskId；CSV 带操作人水印")
    public R<Map<String, Object>> exportRecords(@Valid @RequestBody SignupExportRequest request) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        Long itemId = request.itemId();
        Long eventId = request.eventId();
        String status = request.status();
        LocalDateTime startTime = parseOpt(request.startTime());
        LocalDateTime endTime = parseOpt(request.endTime());

        ExportTask task = createExportTask(principal, EXPORT_TYPE_SIGNUP,
                paramsJson(itemId, eventId, status, request.startTime(), request.endTime()),
                request.fileName(),
                params -> signupRows(itemId, eventId, status, startTime, endTime));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("taskId", task.getTaskId());
        data.put("taskStatus", task.getStatus());
        // 创建时任务尚未执行，行数未知（契约 RPT-05：estimatedRows 可为 null）
        data.put("estimatedRows", null);
        data.put("async", true);
        return R.ok(data);
    }

    // ==================== SIG-12 签到记录列表 ====================

    /** SIG-12：签到流水列表（关联展示报名人与报名时间）。 */
    @GetMapping("/checkins")
    @PreAuthorize("@admAuth.has('adm:signup:view')")
    @Operation(summary = "现场签到记录列表",
            description = "eventId / itemId / sessionId / status 筛选；关联报名人与报名时间")
    public R<PageResult<SignupCheckinItem>> checkins(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) Long itemId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) String status,
            PageQuery query) {
        Page<SignupCheckin> page = signupService.pageCheckins(
                eventId, itemId, sessionId, status, query);
        List<SignupCheckin> checkins = page.getRecords();

        Map<Long, SignupRecord> records = signupService.recordsByIds(
                checkins.stream().map(SignupCheckin::getSignupRecordId).toList());
        Map<Long, User> users = signupService.usersByIds(
                records.values().stream().map(SignupRecord::getUserId).toList());
        Map<Long, SignupItem> items = signupService.itemsByIds(
                records.values().stream().map(SignupRecord::getSignupItemId).toList());

        List<SignupCheckinItem> list = new ArrayList<>(checkins.size());
        for (SignupCheckin checkin : checkins) {
            SignupRecord record = records.get(checkin.getSignupRecordId());
            User user = record == null ? null : users.get(record.getUserId());
            SignupItem item = record == null ? null : items.get(record.getSignupItemId());
            list.add(new SignupCheckinItem(
                    checkin.getId(),
                    checkin.getSignupRecordId(),
                    record == null ? null : record.getSignupNo(),
                    checkin.getSignupItemId(),
                    item == null ? null : item.getName(),
                    checkin.getEventId(),
                    checkin.getSessionId(),
                    checkin.getUserId(),
                    user == null ? null : user.getUserNo(),
                    user == null ? null : user.getNickname(),
                    user == null ? null : user.getPhoneMask(),
                    record == null ? null : record.getRealnameMask(),
                    record == null ? null : record.getCreatedAt(),
                    record == null ? null : record.getStatus(),
                    checkin.getCheckinType(),
                    checkin.getCheckinCode(),
                    checkin.getCheckinTime(),
                    checkin.getCheckinAdminId(),
                    checkin.getCheckinRemark(),
                    checkin.getStatus()));
        }
        return R.ok(PageResult.of(list, page.getTotal(), page.getCurrent(), page.getSize()));
    }

    // ==================== SIG-13 待签到队列（核销员 H5 专用） ====================

    /**
     * 待签到队列（2026-10-16 新增，核销员 H5 专用）。
     *
     * <p><b>解决什么</b>：签到动作 {@code /records/{id}/checkin} 需
     * {@code adm:signup:checkin}，而名单 {@code /records} 需 {@code adm:signup:view} ——
     * 核销员（VERIFIER）只持有前者，导致「能签到但看不到该签到谁」。
     * 本端点<b>只用签到权限</b>返回名单，权限与动作对齐。
     *
     * <p><b>过滤条件</b>：{@code status = APPROVED} 且未签到 —— 与
     * {@code SignupService#manualCheckin} 的校验链一致，
     * 保证队列里每一条点签到都能成功。
     */
    @GetMapping("/checkin-queue")
    @PreAuthorize("@admAuth.has('adm:signup:checkin')")
    @Operation(summary = "待签到队列",
            description = "仅已通过审核且未签到的报名记录；itemId/eventId 可选过滤；"
                    + "按报名时间升序（先到先签）。供核销员 H5 使用，无需 adm:signup:view")
    public R<PageResult<SignupCheckinQueueItem>> checkinQueue(
            @RequestParam(required = false) Long itemId,
            @RequestParam(required = false) Long eventId,
            PageQuery query) {
        Page<SignupCheckinQueueItem> page = signupService.pageCheckinQueue(itemId, eventId, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    // ==================== SIG-13 手工补签 ====================

    /** SIG-13：手工补签（{@code checkin_type = ADMIN}，必填原因留痕）。 */
    @PostMapping("/records/{id}/checkin")
    @PreAuthorize("@admAuth.has('adm:signup:checkin')")
    @OperationLog(module = "报名管理", action = "手工补签", targetType = "signup_record")
    @Operation(summary = "手工补签",
            description = "仅已通过审核且未签到的记录可补签；原因必填；拒绝重复签到")
    public R<Map<String, Object>> checkin(@PathVariable Long id,
                                          @Valid @RequestBody SignupCheckinRequest request) {
        SignupCheckin checkin = signupService.manualCheckin(
                SecurityUtils.currentPrincipal().adminId(), id, request.remark());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", checkin.getId());
        data.put("signupRecordId", checkin.getSignupRecordId());
        data.put("checkinType", checkin.getCheckinType());
        data.put("checkinTime", checkin.getCheckinTime());
        data.put("checkinAdminId", checkin.getCheckinAdminId());
        data.put("checkinRemark", checkin.getCheckinRemark());
        data.put("status", checkin.getStatus());
        return R.ok(data);
    }

    // ==================== 内部：导出数据源 ====================

    /** 导出行：首行为表头，其后每行一条报名记录（含审核与签到信息）。 */
    private List<List<String>> signupRows(Long itemId, Long eventId, String status,
                                          LocalDateTime startTime, LocalDateTime endTime) {
        List<SignupRecord> records = signupService.listRecordsForExport(
                itemId, eventId, status, startTime, endTime);
        Set<Long> itemIds = records.stream()
                .map(SignupRecord::getSignupItemId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> userIds = records.stream()
                .map(SignupRecord::getUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, String> itemNames = itemNames(itemIds);
        Map<Long, User> users = signupService.usersByIds(userIds);

        List<List<String>> rows = new ArrayList<>(records.size() + 1);
        rows.add(List.of("报名单号", "报名项目", "活动ID", "用户ID", "用户编号", "昵称",
                "姓名脱敏", "状态", "审核人", "审核时间", "审核意见", "退回次数",
                "是否已签到", "签到时间", "提交时间"));
        for (SignupRecord record : records) {
            User user = users.get(record.getUserId());
            rows.add(List.of(
                    nvl(record.getSignupNo()),
                    nvl(itemNames.get(record.getSignupItemId())),
                    record.getEventId() == null ? "" : String.valueOf(record.getEventId()),
                    record.getUserId() == null ? "" : String.valueOf(record.getUserId()),
                    user == null ? "" : nvl(user.getUserNo()),
                    user == null ? "" : nvl(user.getNickname()),
                    nvl(record.getRealnameMask()),
                    nvl(record.getStatus()),
                    nvl(record.getAuditorName()),
                    record.getAuditTime() == null ? "" : record.getAuditTime().format(DATETIME),
                    nvl(record.getAuditOpinion()),
                    String.valueOf(record.getReturnCount() == null ? 0 : record.getReturnCount()),
                    Boolean.TRUE.equals(record.getCheckedIn()) ? "是" : "否",
                    record.getCheckinTime() == null ? "" : record.getCheckinTime().format(DATETIME),
                    record.getCreatedAt() == null ? "" : record.getCreatedAt().format(DATETIME)));
        }
        return rows;
    }

    private Map<Long, String> itemNames(Set<Long> itemIds) {
        if (itemIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new LinkedHashMap<>();
        signupService.itemsByIds(itemIds).forEach((id, item) -> names.put(id, item.getName()));
        return names;
    }

    // ==================== 内部：通用工具 ====================

    /**
     * 创建导出任务，并把通道的并发限流错误码纠正为契约码。
     *
     * <p>{@code ExportTaskService#createTask} 当前对「同账号并发导出 > 1」抛出
     * {@code 40002}；契约 §3.1 规定该场景应返回 {@code 40040}（HTTP 429）。
     * 此处在调用侧做一次码值映射，使对外契约保持一致。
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

    /** 导出任务的筛选参数快照（同时作为 5 分钟幂等键的一部分）：只做 JSON 转义，不拼 SQL。 */
    private String paramsJson(Long itemId, Long eventId, String status,
                              String startTime, String endTime) {
        return "{\"itemId\":" + itemId
                + ",\"eventId\":" + eventId
                + ",\"status\":" + quote(status)
                + ",\"startTime\":" + quote(startTime)
                + ",\"endTime\":" + quote(endTime) + "}";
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

    private String nvl(String value) {
        return value == null ? "" : value;
    }

    /** 可选时间解析：空串 / null 视为不传。 */
    private LocalDateTime parseOpt(String value) {
        return value == null || value.isBlank() ? null : LocalDateTime.parse(value, DATETIME);
    }

    private void copyItem(SignupItem item, ItemSaveRequest request) {
        item.setEventId(request.eventId());
        item.setName(request.name());
        // 空值不覆盖：新建时留给 DB 默认值 NORMAL，编辑时 MyBatis-Plus 忽略 null 即保持原类别
        if (request.category() != null && !request.category().isBlank()) {
            item.setCategory(request.category().trim());
        }
        // 显式 null 表示「不发证」；SignupService.updateItem 会额外执行一条置空 SQL
        // （updateById 忽略 null，否则「取消发证」保存不进去）
        item.setGrantPassType(request.grantPassType() == null || request.grantPassType().isBlank()
                ? null : request.grantPassType().trim());
        item.setCoverUrl(request.coverUrl());
        item.setDescription(request.description());
        item.setFormSchema(request.formSchema());
        item.setRequireRealname(request.requireRealname());
        item.setRequireMaterial(request.requireMaterial());
        item.setMaterialDesc(request.materialDesc());
        item.setQuota(request.quota());
        item.setSignupStartTime(parse(request.signupStartTime()));
        item.setSignupEndTime(parse(request.signupEndTime()));
        item.setCheckinEnabled(request.checkinEnabled());
        item.setStatus(request.status());
        item.setSort(request.sort());
    }

    private java.time.LocalDateTime parse(String value) {
        return value == null || value.isBlank() ? null
                : java.time.LocalDateTime.parse(value, java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }
}
