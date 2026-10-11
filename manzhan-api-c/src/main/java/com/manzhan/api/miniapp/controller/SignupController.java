package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.PageVo;
import com.manzhan.api.miniapp.dto.signup.MaterialDto;
import com.manzhan.api.miniapp.dto.signup.SignupCheckinVo;
import com.manzhan.api.miniapp.dto.signup.SignupItemVo;
import com.manzhan.api.miniapp.dto.signup.SignupRecordVo;
import com.manzhan.api.miniapp.dto.signup.SignupResubmitRequest;
import com.manzhan.api.miniapp.dto.signup.SignupSubmitRequest;
import com.manzhan.api.miniapp.dto.signup.SignupSummaryVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.R;
import com.manzhan.domain.signup.model.SignupItemView;
import com.manzhan.domain.signup.model.SignupRecordView;
import com.manzhan.domain.signup.model.SignupSubmitCommand;
import com.manzhan.domain.signup.model.SignupSummaryView;
import com.manzhan.domain.signup.service.SignupSubmitService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 报名接口（契约 §5.6 API-C-023 ~ 027）。
 *
 * <p><b>023 免登录</b>（游客可浏览报名项目），<b>024 ~ 027 需登录但
 * <u>不强制实名</u></b>（契约明示：仅当项目 {@code requireRealname = true} 时才校验）。
 * 故本类<b>不调用</b> {@code requireRealnameVerified} —— 强制实名会挡住只想看展的人。
 */
@RestController
@RequestMapping("/api")
@Tag(name = "报名", description = "报名项目 / 提交报名 / 我的报名 / 统计 / 详情")
public class SignupController {

    private final SignupSubmitService signupSubmitService;

    public SignupController(SignupSubmitService signupSubmitService) {
        this.signupSubmitService = signupSubmitService;
    }

    /** API-C-023：某活动的报名项目列表（免登录）。 */
    @GetMapping("/events/{id}/signup-items")
    @Operation(summary = "报名项目列表",
            description = "免登录；含是否可报名 signing 与剩余名额；DRAFT 草稿不外露")
    public R<List<SignupItemVo>> items(@PathVariable Long id) {
        return R.ok(signupSubmitService.pageItems(id).stream()
                .map(SignupController::toItemVo).toList());
    }

    /** API-C-024：提交报名（不强制实名；项目要求实名时才校验）。 */
    @PostMapping("/signup-records")
    @Operation(summary = "提交报名",
            description = "需登录不强制实名；名额满 / 窗口外 / 重复报名分别返回 40707/40704/40713；"
                    + "退回后可重提（上限 3 次）")
    public R<SignupRecordVo> submit(@Valid @RequestBody SignupSubmitRequest request) {
        SignupRecordView view = signupSubmitService.submit(CSecurityUtils.currentUserId(),
                new SignupSubmitCommand(request.signupItemId(), request.realnameId(),
                        request.formData(),
                        request.materials() == null ? null
                                : request.materials().stream().map(SignupController::toCommand).toList()));
        return R.ok(toRecordVo(view));
    }

    /** API-C-025：我的报名记录。 */
    @GetMapping("/signup-records")
    @Operation(summary = "我的报名记录",
            description = "status / signupItemId 可选；退回后未超次数可重新提交")
    public R<PageVo<SignupRecordVo>> myRecords(@RequestParam(required = false) String status,
                                               @RequestParam(required = false) Long signupItemId,
                                               PageQuery query) {
        var page = signupSubmitService.pageRecords(CSecurityUtils.currentUserId(), status,
                signupItemId, query);
        return R.ok(PageVo.of(page.getRecords().stream()
                .map(SignupController::toRecordVo).toList(),
                page.getTotal(), page.getCurrent(), page.getSize()));
    }

    /** API-C-026：报名状态统计。 */
    @GetMapping("/signup-records/summary")
    @Operation(summary = "报名状态统计", description = "申请中 / 已通过 / 已退回 / 未通过 / 已签到")
    public R<SignupSummaryVo> summary() {
        SignupSummaryView v = signupSubmitService.summary(CSecurityUtils.currentUserId());
        return R.ok(new SignupSummaryVo(v.all(), v.pending(), v.approved(),
                v.returned(), v.rejected(), v.checkedIn()));
    }

    /** API-C-027：报名详情（含表单值与材料；越权按 40714）。 */
    @GetMapping("/signup-records/{id}")
    @Operation(summary = "报名详情",
            description = "含 form_data 与材料元信息；审核意见仅退回/未通过时返回")
    public R<SignupRecordVo> detail(@PathVariable Long id) {
        return R.ok(toRecordVo(
                signupSubmitService.detail(CSecurityUtils.currentUserId(), id)));
    }

    /**
     * API-C-103：退回后重新提交（契约 §6）。
     *
     * <p>只有 {@code RETURNED} 能重提，且受 {@code signup.max_resubmit} 次数限制，
     * 判定全在领域层（见 {@link SignupSubmitService#resubmit}），本类不做前置校验。
     */
    @PutMapping("/signup-records/{id}")
    @Operation(summary = "重新提交报名",
            description = "仅 RETURNED 可重提；超出次数上限返回 40703；非 RETURNED 返回 40702")
    public R<SignupRecordVo> resubmit(@PathVariable Long id,
                                      @Valid @RequestBody SignupResubmitRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        return R.ok(toRecordVo(signupSubmitService.resubmit(userId, id, request.formData())));
    }

    /**
     * API-C-104：现场自助签到（契约 §6）。
     *
     * <p>前置：{@code checked_in = 0} 且 {@code APPROVED}；重复签到返回 40701。
     */
    @PostMapping("/signup-records/{id}/checkin")
    @Operation(summary = "自助签到",
            description = "需登录；仅 APPROVED 可签到；重复签到返回 40701")
    public R<SignupCheckinVo> checkin(@PathVariable Long id) {
        Long userId = CSecurityUtils.currentUserId();
        com.manzhan.domain.signup.model.SignupCheckinView v =
                signupSubmitService.checkin(userId, id);
        return R.ok(new SignupCheckinVo(v.signupRecordId(), v.checkedIn(),
                v.checkinTime(), v.checkinType()));
    }

    // ==================== 转换 ====================

    private static SignupItemVo toItemVo(SignupItemView v) {
        return new SignupItemVo(v.signupItemId(), v.eventId(), v.name(), v.coverUrl(),
                v.description(), v.requireRealname(), v.requireMaterial(), v.materialDesc(),
                v.quota(), v.approvedCount(), v.remainingQuota(), v.signupStartTime(),
                v.signupEndTime(), v.status(), v.signing());
    }

    private static SignupSubmitCommand.MaterialCommand toCommand(MaterialDto dto) {
        return new SignupSubmitCommand.MaterialCommand(dto.materialType(), dto.materialName(),
                dto.fileUrl(), dto.fileName(), dto.fileSize(), dto.fileType(), dto.sort());
    }

    private static SignupRecordVo toRecordVo(SignupRecordView v) {
        return new SignupRecordVo(v.signupRecordId(), v.signupNo(), v.signupItemId(),
                v.itemName(), v.eventId(), v.eventTitle(), v.eventCoverUrl(), v.signupTime(),
                v.status(), v.statusText(), v.auditOpinion(), v.auditTime(), v.returnCount(),
                v.canResubmit(), v.checkedIn(), v.checkinTime(), v.realnameMask(),
                v.notifyStatus(), v.formData(),
                v.materials() == null ? null : v.materials().stream()
                        .map(m -> new SignupRecordVo.MaterialVo(m.materialId(),
                                m.materialType(), m.materialName(), m.fileName(),
                                m.fileSize(), m.fileType()))
                        .toList());
    }
}