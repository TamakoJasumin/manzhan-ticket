package com.manzhan.api.miniapp.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.api.miniapp.dto.PageVo;
import com.manzhan.api.miniapp.dto.pass.PassApplyVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.api.miniapp.security.IdempotencySupport;
import com.manzhan.api.miniapp.error.CExtraErrorCode;
import com.manzhan.common.constant.GlobalConstants;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.R;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.ticket.entity.PassApply;
import com.manzhan.domain.ticket.model.PassApplyCommand;
import com.manzhan.domain.ticket.model.PassApplyListItem;
import com.manzhan.domain.ticket.service.PassService;
import com.manzhan.domain.user.service.UserAccountService;
import com.manzhan.domain.volunteer.model.VolunteerAttendanceItem;
import com.manzhan.domain.volunteer.model.VolunteerMyProfile;
import com.manzhan.domain.volunteer.model.VolunteerPassEvent;
import com.manzhan.domain.volunteer.service.VolunteerAttendanceService;
import com.manzhan.domain.volunteer.service.VolunteerConsoleService;
import com.manzhan.domain.volunteer.service.VolunteerProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

import java.util.List;

/**
 * 志愿者档案接口（V2 新增，对标黑卡页形态；BR-VOL-001 ~ 007）。
 *
 * <p><b>五个端点</b>：我的档案（空态 {@code exists=false}）、可申证活动（按届）、
 * 提交申证（固定 VOLUNTEER，走 {@code PassService#submitApply} 同一守卫链）、
 * 我的申证进度（等价 API-C-039 的 VOLUNTEER 过滤视图）、
 * 我的出勤档案（有效出勤流水分页，与荣誉卡「有效出勤」计数同一数据源）。
 *
 * <p><b>黑名单边界</b>：拉黑用户仍可正常购票入场 —— 本控制器与票务域无任何拦截关系；
 * 申证会被领域层 41302 拒绝，仅此而已。
 */
@RestController
@RequestMapping("/api/volunteer")
@Tag(name = "志愿者档案", description = "我的志愿者档案 / 可申证活动 / 提交申证 / 申证进度 / 出勤档案")
public class VolunteerController {

    /** 志愿者申证幂等场景名（键 {@code c:idem:volunteer-apply:{userId}:{key}}）。 */
    private static final String IDEM_SCENE_VOLUNTEER_APPLY = "volunteer-apply";

    /** 志愿者申证幂等窗口（审核周期可能跨天，取 24h）。 */
    private static final Duration IDEM_APPLY_TTL = Duration.ofHours(24);

    private final VolunteerProfileService volunteerProfileService;
    private final VolunteerConsoleService volunteerConsoleService;
    private final VolunteerAttendanceService volunteerAttendanceService;
    private final PassService passService;
    private final IdempotencySupport idempotencySupport;
    private final UserAccountService userAccountService;

    public VolunteerController(VolunteerProfileService volunteerProfileService,
                               VolunteerConsoleService volunteerConsoleService,
                               VolunteerAttendanceService volunteerAttendanceService,
                               PassService passService,
                               UserAccountService userAccountService,
                               IdempotencySupport idempotencySupport) {
        this.volunteerProfileService = volunteerProfileService;
        this.volunteerConsoleService = volunteerConsoleService;
        this.volunteerAttendanceService = volunteerAttendanceService;
        this.passService = passService;
        this.userAccountService = userAccountService;
        this.idempotencySupport = idempotencySupport;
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
    /**
     * 提交志愿者通行证申证（passType 固定 VOLUNTEER）。
     *
     * <p>★ 2026-10-15（审查修复 P1-7 落地为「补缺口」）：与通行证申请同款，
     * 补上 {@code X-Idempotency-Key} 幂等保护 —— 此前本端点无任何幂等，
     * 双击 / 弱网重试会各插一条 APPLIED 申请单（{@code pass_apply} 无同用户同活动同类型唯一键），
     * 运营多一条待办。幂等键缺失不阻断（{@code required = false}），保持既有客户端可用。
     */
    @PostMapping("/pass-apply")
    @Operation(summary = "提交志愿者通行证申证",
            description = "passType 固定 VOLUNTEER；须有志愿者档案（41303）且未拉黑（41302）；"
                    + "审核由管理端处理，能否到岗由运营确认（BR-VOL-007）；"
                    + "建议带 X-Idempotency-Key（防重复提交）")
    public R<PassApplyVo> apply(
            @RequestHeader(value = GlobalConstants.IDEMPOTENCY_KEY_HEADER, required = false)
            String idempotencyKey,
            @Valid @RequestBody VolunteerApplyRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        userAccountService.requireRealnameVerified(userId);
        String idemKey = normalizeIdemKey(idempotencyKey);
        if (idemKey != null && !idempotencySupport.tryAcquire(
                IDEM_SCENE_VOLUNTEER_APPLY, userId, idemKey, IDEM_APPLY_TTL)) {
            throw new BizException(CExtraErrorCode.DUPLICATE_REQUEST);
        }
        try {
            PassApplyListItem view = passService.submitApply(userId, new PassApplyCommand(
                    request.eventId(), PassApply.PASS_TYPE_VOLUNTEER, request.realnameId(),
                    request.orgName(), request.contactPhone(), request.formData()));
            if (idemKey != null) {
                idempotencySupport.storeResult(IDEM_SCENE_VOLUNTEER_APPLY, userId, idemKey,
                        String.valueOf(view.passApplyId()), IDEM_APPLY_TTL);
            }
            return R.ok(toApplyVo(view));
        } catch (RuntimeException ex) {
            if (idemKey != null) {
                idempotencySupport.release(IDEM_SCENE_VOLUNTEER_APPLY, userId, idemKey);
            }
            throw ex;
        }
    }

    /** 幂等键归一：空白视为未传（与下单口径一致）。 */
    private static String normalizeIdemKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.length() > 64 ? trimmed.substring(0, 64) : trimmed;
    }

    /**
     * 我的志愿者申证进度（API-C-039 的 VOLUNTEER 过滤视图）。
     *
     * <p>2026-10-21 起这是 C 端<b>唯一</b>的申证记录出口：原 {@code pages/pass/applies}
     * 撤页，进度并入 {@code pages/volunteer/profile}。通用的 {@code GET /api/pass-applies}
     * 仍存在但已无前端调用（历史数据 / 客服查询用）。
     */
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

    /**
     * 我的出勤档案（有效出勤流水分页，按 {@code attended_at} 倒序）。
     *
     * <p>与管理端档案详情（{@code API-VOL-A-02}）共用同一领域服务
     * {@link VolunteerAttendanceService#pageByUser} —— 荣誉卡上的「有效出勤」计数
     * 即这些流水的条数（BR-VOL-003：报名 APPROVED + 现场签到，一次报名至多一条）。
     * 未建档 / 无出勤时返回空分页，不报错。
     */
    @GetMapping("/attendance")
    @Operation(summary = "我的出勤档案",
            description = "出勤流水分页（attended_at 降序）；source 区分自助签到 / 手工补签；"
                    + "未建档返回空列表")
    public R<PageVo<VolunteerAttendanceItem>> attendance(PageQuery query) {
        Page<VolunteerAttendanceItem> page = volunteerAttendanceService.pageByUser(
                CSecurityUtils.currentUserId(), query);
        return R.ok(PageVo.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    // ==================== 转换 ====================

    private static PassApplyVo toApplyVo(PassApplyListItem a) {
        return new PassApplyVo(a.passApplyId(), a.applyNo(), a.passType(), a.passTypeName(),
                a.eventId(), a.eventTitle(), a.auditStatus(), a.auditStatusText(),
                a.auditOpinion(), a.returnCount(), a.canResubmit(), a.passId(),
                a.auditTime(), a.submitTime());
    }
}
