package com.manzhan.api.admin.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.domain.volunteer.entity.VolunteerProfile;
import com.manzhan.domain.volunteer.model.VolunteerAttendanceItem;
import com.manzhan.domain.volunteer.model.VolunteerProfileView;
import com.manzhan.domain.volunteer.service.VolunteerAttendanceService;
import com.manzhan.domain.volunteer.service.VolunteerProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 志愿者档案管理（V2 新增，BR-VOL-001 ~ 006）。
 *
 * <p><b>拉黑边界（BR-VOL-006，代码评审重点）</b>：拉黑只写档案表，
 * 对 pass / order / ticket <b>零触达</b> —— 黑名单用户购票入场完全不受影响。
 * 解除拉黑后出勤累计保留、等级按累计值恢复。
 */
@RestController
@RequestMapping("/api/admin/volunteers")
@Tag(name = "志愿者档案管理", description = "志愿者档案分页详情、记违规、拉黑与解除拉黑")
public class VolunteerAdminController {

    private final VolunteerProfileService volunteerProfileService;
    private final VolunteerAttendanceService volunteerAttendanceService;

    public VolunteerAdminController(VolunteerProfileService volunteerProfileService,
                                    VolunteerAttendanceService volunteerAttendanceService) {
        this.volunteerProfileService = volunteerProfileService;
        this.volunteerAttendanceService = volunteerAttendanceService;
    }

    /** 原因请求体（记违规 / 拉黑共用）。 */
    public record ReasonRequest(@NotBlank(message = "请填写原因") String reason) {
    }

    /** 志愿者档案列表。 */
    @GetMapping
    @PreAuthorize("@admAuth.has('adm:volunteer:list')")
    @Operation(summary = "志愿者档案列表",
            description = "status/qualified 精确、姓名模糊；按累计出勤降序（老志愿者在前）")
    public R<PageResult<VolunteerProfileView>> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Boolean qualified,
            @RequestParam(required = false) String keyword,
            PageQuery query) {
        Page<VolunteerProfileView> page = volunteerProfileService.pageProfiles(
                status, qualified, keyword, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** 志愿者档案详情（含出勤流水分页）。 */
    @GetMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:volunteer:detail')")
    @Operation(summary = "志愿者档案详情",
            description = "档案行 + 出勤流水（attended_at 降序）；出勤来源区分自助/补签")
    public R<java.util.Map<String, Object>> detail(@PathVariable Long id, PageQuery query) {
        VolunteerProfile profile = volunteerProfileService.requireProfile(id);
        Page<VolunteerAttendanceItem> attendance = volunteerAttendanceService.pageByUser(
                profile.getUserId(), query);
        java.util.Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("profile", volunteerProfileService.getViewById(id));
        data.put("attendance", PageResult.of(attendance.getRecords(), attendance.getTotal(),
                attendance.getCurrent(), attendance.getSize()));
        return R.ok(data);
    }

    /** 记违规（原因必填；violation_count + 1，专属资格自动熄灭）。 */
    @PostMapping("/{id}/violation")
    @PreAuthorize("@admAuth.has('adm:volunteer:violate')")
    @OperationLog(module = "志愿者管理", action = "记违规", targetType = "volunteer_profile")
    @Operation(summary = "志愿者记违规",
            description = "原因必填；记违规后专属资格自动熄灭（重算恢复需违规清零——本期不做清零）")
    public R<VolunteerProfileView> violation(@PathVariable Long id,
                                             @Valid @RequestBody ReasonRequest request) {
        volunteerProfileService.recordViolation(
                SecurityUtils.currentPrincipal().adminId(), id, request.reason());
        return R.ok(volunteerProfileService.getViewById(id));
    }

    /** 拉黑（档案整体 BLACKLISTED；原因必填；不触达 pass/order/ticket）。 */
    @PostMapping("/{id}/blacklist")
    @PreAuthorize("@admAuth.has('adm:volunteer:blacklist')")
    @OperationLog(module = "志愿者管理", action = "拉黑志愿者", targetType = "volunteer_profile")
    @Operation(summary = "拉黑志愿者",
            description = "档案整体拉黑：禁报名志愿者、停出勤累计、资格失效；购票入场不受影响")
    public R<VolunteerProfileView> blacklist(@PathVariable Long id,
                                             @Valid @RequestBody ReasonRequest request) {
        volunteerProfileService.blacklist(
                SecurityUtils.currentPrincipal().adminId(), id, request.reason());
        return R.ok(volunteerProfileService.getViewById(id));
    }

    /** 解除拉黑（出勤累计保留，等级按累计值恢复）。 */
    @PostMapping("/{id}/unblacklist")
    @PreAuthorize("@admAuth.has('adm:volunteer:unblacklist')")
    @OperationLog(module = "志愿者管理", action = "解除拉黑", targetType = "volunteer_profile")
    @Operation(summary = "解除拉黑",
            description = "档案恢复在册；出勤累计保留、等级按累计值恢复、资格重算")
    public R<VolunteerProfileView> unblacklist(@PathVariable Long id) {
        volunteerProfileService.unblacklist(SecurityUtils.currentPrincipal().adminId(), id);
        return R.ok(volunteerProfileService.getViewById(id));
    }
}
