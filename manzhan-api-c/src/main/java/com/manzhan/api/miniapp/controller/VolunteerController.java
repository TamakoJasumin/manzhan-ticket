package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.PageVo;
import com.manzhan.api.miniapp.dto.pass.PassApplyVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.R;
import com.manzhan.domain.ticket.entity.PassApply;
import com.manzhan.domain.ticket.model.PassApplyCommand;
import com.manzhan.domain.ticket.model.PassApplyListItem;
import com.manzhan.domain.ticket.service.PassService;
import com.manzhan.domain.user.service.UserAccountService;
import com.manzhan.domain.volunteer.model.VolunteerMyProfile;
import com.manzhan.domain.volunteer.model.VolunteerPassEvent;
import com.manzhan.domain.volunteer.service.VolunteerConsoleService;
import com.manzhan.domain.volunteer.service.VolunteerProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 志愿者档案接口（V2 新增，对标黑卡页形态；BR-VOL-001 ~ 007）。
 *
 * <p><b>四个端点</b>：我的档案（空态 {@code exists=false}）、可申证活动（按届）、
 * 提交申证（固定 VOLUNTEER，走 {@code PassService#submitApply} 同一守卫链）、
 * 我的申证进度（等价 API-C-039 的 VOLUNTEER 过滤视图）。
 *
 * <p><b>黑名单边界</b>：拉黑用户仍可正常购票入场 —— 本控制器与票务域无任何拦截关系；
 * 申证会被领域层 41302 拒绝，仅此而已。
 */
@RestController
@RequestMapping("/api/volunteer")
@Tag(name = "志愿者档案", description = "我的志愿者档案 / 可申证活动 / 提交申证 / 申证进度")
public class VolunteerController {

    private final VolunteerProfileService volunteerProfileService;
    private final VolunteerConsoleService volunteerConsoleService;
    private final PassService passService;
    private final UserAccountService userAccountService;

    public VolunteerController(VolunteerProfileService volunteerProfileService,
                               VolunteerConsoleService volunteerConsoleService,
                               PassService passService,
                               UserAccountService userAccountService) {
        this.volunteerProfileService = volunteerProfileService;
        this.volunteerConsoleService = volunteerConsoleService;
        this.passService = passService;
        this.userAccountService = userAccountService;
    }

    /** 申证请求体（志愿者申证无材料要求；formData 可空）。 */
    public record VolunteerApplyRequest(
            @NotNull(message = "缺少活动") Long eventId,
            @NotNull(message = "缺少实名信息") Long realnameId,
            String orgName,
            String contactPhone,
            String formData) {
    }

    /** 我的志愿者档案（无档案返回 exists=false 空态，不自动建档）。 */
    @GetMapping("/profile")
    @Operation(summary = "我的志愿者档案",
            description = "level 派生（NEW 新志愿者 / SENIOR 老志愿者，阈值 3）；"
                    + "exclusiveQualified 满 3 次且无违规自动点亮；无档案时 exists=false")
    public R<VolunteerMyProfile> myProfile() {
        return R.ok(volunteerProfileService.myProfile(CSecurityUtils.currentUserId()));
    }

    /** 可申证活动列表（按届申证；canApply 由服务端判定）。 */
    @GetMapping("/pass-events")
    @Operation(summary = "可申证活动列表",
            description = "signup_item.category=VOLUNTEER 的项目 ⊕ 活动与本人申证状态；"
                    + "canApply=false 的原因见 myApplyStatus / mySignupStatus")
    public R<List<VolunteerPassEvent>> passEvents() {
        return R.ok(volunteerConsoleService.passEvents(CSecurityUtils.currentUserId()));
    }

    /** 提交志愿者通行证申证（固定 VOLUNTEER；须已有 ACTIVE 档案）。 */
    @PostMapping("/pass-apply")
    @Operation(summary = "提交志愿者通行证申证",
            description = "passType 固定 VOLUNTEER；须有志愿者档案（41303）且未拉黑（41302）；"
                    + "审核由管理端处理，能否到岗由运营确认（BR-VOL-007）")
    public R<PassApplyVo> apply(@Valid @RequestBody VolunteerApplyRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        userAccountService.requireRealnameVerified(userId);
        PassApplyListItem view = passService.submitApply(userId, new PassApplyCommand(
                request.eventId(), PassApply.PASS_TYPE_VOLUNTEER, request.realnameId(),
                request.orgName(), request.contactPhone(), request.formData(), null));
        return R.ok(toApplyVo(view));
    }

    /** 我的志愿者申证进度（API-C-039 的 VOLUNTEER 过滤视图）。 */
    @GetMapping("/pass-applies")
    @Operation(summary = "我的志愿者申证进度",
            description = "等价 GET /pass-applies?passType=VOLUNTEER；auditStatus 可选")
    public R<PageVo<PassApplyVo>> myApplies(@RequestParam(required = false) String auditStatus,
                                            PageQuery query) {
        var page = passService.pageApplies(CSecurityUtils.currentUserId(), auditStatus,
                "VOLUNTEER", query);
        return R.ok(PageVo.of(page.getRecords().stream().map(VolunteerController::toApplyVo)
                .toList(), page.getTotal(), page.getCurrent(), page.getSize()));
    }

    // ==================== 转换 ====================

    private static PassApplyVo toApplyVo(PassApplyListItem a) {
        return new PassApplyVo(a.passApplyId(), a.applyNo(), a.passType(), a.passTypeName(),
                a.eventId(), a.eventTitle(), a.auditStatus(), a.auditStatusText(),
                a.auditOpinion(), a.returnCount(), a.canResubmit(), a.passId(),
                a.auditTime(), a.submitTime());
    }
}
