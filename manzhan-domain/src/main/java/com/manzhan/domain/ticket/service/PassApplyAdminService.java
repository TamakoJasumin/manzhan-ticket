package com.manzhan.domain.ticket.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.signup.entity.SignupMaterial;
import com.manzhan.domain.signup.mapper.SignupMaterialMapper;
import com.manzhan.domain.ticket.entity.Pass;
import com.manzhan.domain.ticket.entity.PassApply;
import com.manzhan.domain.ticket.error.CTicketErrorCode;
import com.manzhan.domain.ticket.mapper.PassApplyMapper;
import com.manzhan.domain.ticket.mapper.PassMapper;
import com.manzhan.domain.ticket.model.PassApplyAdminDetail;
import com.manzhan.domain.ticket.model.PassApplyAdminItem;
import com.manzhan.domain.ticket.model.PassApplySummary;
import com.manzhan.domain.user.entity.User;
import com.manzhan.domain.user.mapper.UserMapper;
import com.manzhan.domain.volunteer.entity.VolunteerProfile;
import com.manzhan.domain.volunteer.model.VolunteerMyProfile;
import com.manzhan.domain.volunteer.service.VolunteerAttendanceService;
import com.manzhan.domain.volunteer.service.VolunteerProfileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 管理端通行证申证审核与发证领域服务（V2 新增，补齐 pass_apply 审核闭环）。
 *
 * <p><b>背景</b>：{@link PassService} 只负责 C 端提交（PENDING 行），审核态此前
 * 无任何写入方（api-admin 零端点）—— 志愿者证「审核通过后发放」必须先有这条链路。
 * 本服务<b>通用化</b>：COSER 自由行 / 官方摄影师 / 志愿者三类申请共用同一审核入口。
 *
 * <p><b>★ approve = 审核落库 + 发证，同一事务</b>：
 * <ol>
 *   <li>乐观锁读 pass_apply，校验 {@code PENDING}；</li>
 *   <li>UPDATE audit_status = APPROVED + 审核人快照；</li>
 *   <li>INSERT pass：{@code valid_end = event.end_time}（BR-PASS-007，不突破）、
 *       {@code pass_apply_id} 回填、status = UNUSED、qr_token 签名
 *       （复用 {@link PassService#signPassQrToken}）；</li>
 *   <li>{@code uk_pass_apply(pass_apply_id)} 兜底幂等：重复点审核返回既有证，不重复发。</li>
 * </ol>
 *
 * <p><b>quickLane 不落库</b>：VOLUNTEER 申请行的「老志愿者快速通道」标记按
 * 申请人档案实时计算（档案等级随出勤变化，快照必然过期）。
 *
 * <p>不读 SecurityContextHolder：operatorId / operatorName 由 Controller 传入。
 */
@Service
public class PassApplyAdminService {

    private static final Logger log = LoggerFactory.getLogger(PassApplyAdminService.class);

    /** 通行证编号前缀：P */
    private static final String PASS_NO_PREFIX = "P";

    /** 通行证编号日期格式 */
    private static final DateTimeFormatter PASS_NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final PassApplyMapper passApplyMapper;
    private final PassMapper passMapper;
    private final SignupMaterialMapper signupMaterialMapper;
    private final EventMapper eventMapper;
    private final UserMapper userMapper;
    private final PassService passService;
    private final VolunteerProfileService volunteerProfileService;
    private final VolunteerAttendanceService volunteerAttendanceService;

    public PassApplyAdminService(PassApplyMapper passApplyMapper,
                                 PassMapper passMapper,
                                 SignupMaterialMapper signupMaterialMapper,
                                 EventMapper eventMapper,
                                 UserMapper userMapper,
                                 PassService passService,
                                 VolunteerProfileService volunteerProfileService,
                                 VolunteerAttendanceService volunteerAttendanceService) {
        this.passApplyMapper = passApplyMapper;
        this.passMapper = passMapper;
        this.signupMaterialMapper = signupMaterialMapper;
        this.eventMapper = eventMapper;
        this.userMapper = userMapper;
        this.passService = passService;
        this.volunteerProfileService = volunteerProfileService;
        this.volunteerAttendanceService = volunteerAttendanceService;
    }

    // ==================== API-PASS-02 申证列表 ====================

    /** 申证分页（eventId / passType / auditStatus 精确，姓名模糊）；VOLUNTEER 行带 quickLane。 */
    public Page<PassApplyAdminItem> pageApplies(Long eventId, String passType, String auditStatus,
                                                String keyword, PageQuery query) {
        LambdaQueryWrapper<PassApply> wrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            wrapper.eq(PassApply::getEventId, eventId);
        }
        if (passType != null && !passType.isBlank()) {
            wrapper.eq(PassApply::getPassType, passType.trim());
        }
        if (auditStatus != null && !auditStatus.isBlank()) {
            wrapper.eq(PassApply::getAuditStatus, auditStatus.trim());
        }
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(PassApply::getRealnameMask, keyword.trim());
        }
        wrapper.orderByAsc(PassApply::getCreatedAt).orderByAsc(PassApply::getId);
        Page<PassApply> page = passApplyMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
        return toAdminPage(page);
    }

    /** 申证详情（含材料元数据；VOLUNTEER 额外内嵌志愿者档案与最近出勤）。 */
    public PassApplyAdminDetail detail(Long applyId) {
        PassApply apply = requireApply(applyId);
        List<PassApplyAdminDetail.MaterialItem> materials = signupMaterialMapper.selectList(
                        new LambdaQueryWrapper<SignupMaterial>()
                                .eq(SignupMaterial::getSignupRecordId, applyId)
                                .orderByAsc(SignupMaterial::getSort)
                                .orderByAsc(SignupMaterial::getId))
                .stream()
                .map(m -> new PassApplyAdminDetail.MaterialItem(m.getId(), m.getMaterialType(),
                        m.getMaterialName(), m.getFileName(), m.getFileSize(), m.getFileType()))
                .toList();
        return new PassApplyAdminDetail(toItem(apply, quickLaneOf(apply)), materials,
                volunteerBriefOf(apply), recentAttendanceOf(apply));
    }

    /**
     * 申请人档案摘要（仅 VOLUNTEER）。
     *
     * <p>无档案时返回 null —— 正常路径下 VOLUNTEER 申证必须先有档案（41303），
     * 但历史数据可能早于该守卫，前端要能容忍 null。
     */
    private PassApplyAdminDetail.VolunteerBrief volunteerBriefOf(PassApply apply) {
        if (!PassApply.PASS_TYPE_VOLUNTEER.equals(apply.getPassType())) {
            return null;
        }
        VolunteerMyProfile profile = volunteerProfileService.myProfile(apply.getUserId());
        if (profile == null || !Boolean.TRUE.equals(profile.exists())) {
            return null;
        }
        return new PassApplyAdminDetail.VolunteerBrief(
                profile.profileId(), profile.attendanceCount(), profile.level(), profile.levelText(),
                profile.exclusiveQualified(), profile.status(), profile.statusText());
    }

    /** 最近 10 条有效出勤（仅 VOLUNTEER；判资历看累计值，明细只用于确认真实性）。 */
    private List<PassApplyAdminDetail.AttendanceItem> recentAttendanceOf(PassApply apply) {
        if (!PassApply.PASS_TYPE_VOLUNTEER.equals(apply.getPassType())) {
            return List.of();
        }
        PageQuery query = new PageQuery();
        query.setPageNum(1L);
        query.setPageSize(10L);
        return volunteerAttendanceService.pageByUser(apply.getUserId(), query)
                .getRecords().stream()
                .map(a -> new PassApplyAdminDetail.AttendanceItem(
                        a.id(), a.eventId(), a.eventTitle(), a.itemName(),
                        a.attendedAt(), a.source(), a.sourceText()))
                .toList();
    }

    // ==================== 列表统计（V7 新增） ====================

    /**
     * 申证列表顶部统计「本届已通过 N / 待审 M」。
     *
     * <p>⚠️ <b>不接收 {@code auditStatus}</b>：列表默认只查 PENDING，若统计复用该参数，
     * 「已通过」会永远是 0。状态维度由本方法自己遍历四个值。
     *
     * @param eventId  活动 ID（null = 全站）
     * @param passType 类型（null = 全部）
     */
    public PassApplySummary summary(Long eventId, String passType) {
        String type = (passType == null || passType.isBlank()) ? null : passType.trim();
        return new PassApplySummary(eventId, type,
                countByStatus(eventId, type, PassApply.AUDIT_APPROVED),
                countByStatus(eventId, type, PassApply.AUDIT_PENDING),
                countByStatus(eventId, type, PassApply.AUDIT_RETURNED),
                countByStatus(eventId, type, PassApply.AUDIT_REJECTED));
    }

    /** 单状态计数；返回值转 {@code Integer}（管理端 Long 会被序列化成字符串）。 */
    private Integer countByStatus(Long eventId, String passType, String auditStatus) {
        Long count = passApplyMapper.selectCount(new LambdaQueryWrapper<PassApply>()
                .eq(eventId != null, PassApply::getEventId, eventId)
                .eq(passType != null, PassApply::getPassType, passType)
                .eq(PassApply::getAuditStatus, auditStatus));
        return count == null ? 0 : count.intValue();
    }

    // ==================== API-PASS-03 审核（APPROVED 发证 / RETURNED / REJECTED） ====================

    /**
     * 审核动作（三态合一，与报名 SIG-07 同构）。
     *
     * <p>{@code physicalPassNo} 仅 APPROVED 且运营需要现场人证比对时传入（可空）；
     * {@code uk_pass_physical(event_id, physical_pass_no)} 重复时 40917。
     *
     * @return 审核后的申请行（APPROVED 时 passId 已回填）
     */
    @Transactional(rollbackFor = Exception.class)
    public PassApplyAdminItem audit(Long adminId, String adminName, Long applyId,
                                    String action, String opinion, String physicalPassNo) {
        if (!PassApply.AUDIT_APPROVED.equals(action)
                && !PassApply.AUDIT_RETURNED.equals(action)
                && !PassApply.AUDIT_REJECTED.equals(action)) {
            throw new BizException(CTicketErrorCode.PASS_APPLY_STATUS_NOT_ALLOWED);
        }
        if (!PassApply.AUDIT_APPROVED.equals(action)
                && (opinion == null || opinion.isBlank())) {
            throw new BizException(CTicketErrorCode.PASS_APPLY_OPINION_REQUIRED);
        }
        PassApply apply = requireApply(applyId);
        if (!PassApply.AUDIT_PENDING.equals(apply.getAuditStatus())) {
            throw new BizException(CTicketErrorCode.PASS_APPLY_STATUS_NOT_ALLOWED);
        }

        apply.setAuditStatus(action);
        apply.setAuditorId(adminId);
        apply.setAuditorName(adminName);
        apply.setAuditTime(LocalDateTime.now());
        apply.setAuditOpinion(opinion);
        if (PassApply.AUDIT_RETURNED.equals(action)) {
            apply.setReturnCount((apply.getReturnCount() == null ? 0 : apply.getReturnCount()) + 1);
        }

        Long passId = null;
        if (PassApply.AUDIT_APPROVED.equals(action)) {
            passId = issuePass(apply, adminId, physicalPassNo);
            apply.setPassId(passId);
        }
        apply.setUpdatedBy(adminId);
        if (passApplyMapper.updateById(apply) == 0) {
            // 乐观锁冲突：他人已 concurrently 审核
            throw new BizException(CommonErrorCode.CONCURRENT_CONFLICT);
        }
        log.info("通行证申请已审核：applyNo={}, action={}, adminId={}, passId={}",
                apply.getApplyNo(), action, adminId, passId);
        return toItem(apply, quickLaneOf(apply));
    }

    // ==================== 内部：发证 ====================

    /**
     * 发证（同一事务内 INSERT pass 并返回 pass.id）。
     *
     * <p>幂等：{@code uk_pass_apply(pass_apply_id)} 冲突时回查既有证直接复用 ——
     * 「重复点审核」返回成功而非报错，与报名批量审核的宽容语义一致。
     */
    private Long issuePass(PassApply apply, Long adminId, String physicalPassNo) {
        // 幂等第一层：本事务内申请可能已带 passId（乐观锁重试场景）
        if (apply.getPassId() != null) {
            return apply.getPassId();
        }
        Event event = eventMapper.selectById(apply.getEventId());
        if (event == null || event.getEndTime() == null) {
            throw new BizException(CTicketErrorCode.PASS_APPLY_CLOSED);
        }
        if (physicalPassNo != null && !physicalPassNo.isBlank()) {
            Long dup = passMapper.selectCount(new LambdaQueryWrapper<Pass>()
                    .eq(Pass::getEventId, apply.getEventId())
                    .eq(Pass::getPhysicalPassNo, physicalPassNo.trim()));
            if (dup != null && dup > 0) {
                throw new BizException(CTicketErrorCode.PASS_PHYSICAL_NO_DUPLICATE);
            }
        }
        Pass pass = new Pass();
        pass.setPassNo(generatePassNo());
        pass.setUserId(apply.getUserId());
        pass.setType(apply.getPassType());
        pass.setEventId(apply.getEventId());
        pass.setPassApplyId(apply.getId());
        pass.setRealnameId(apply.getRealnameId());
        pass.setRealnameMask(apply.getRealnameMask());
        pass.setOrgName(apply.getOrgName());
        pass.setPhysicalPassNo(physicalPassNo == null || physicalPassNo.isBlank()
                ? null : physicalPassNo.trim());
        // 有效期恒取所属活动（BR-PASS-007；V2 志愿者逐届申证不突破该裁决）
        pass.setValidStart(event.getStartTime());
        pass.setValidEnd(event.getEndTime());
        pass.setVerifyCount(0);
        pass.setQrToken(passService.signPassQrToken(pass.getPassNo(), 1, event.getEndTime()));
        pass.setQrVersion(1);
        pass.setStatus(Pass.STATUS_UNUSED);
        pass.setCreatedBy(adminId);
        pass.setUpdatedBy(adminId);
        try {
            passMapper.insert(pass);
        } catch (DuplicateKeyException e) {
            // 幂等第二层：uk_pass_apply 冲突 → 回查既有证；否则按实体证重号处理
            Pass existing = passMapper.selectOne(new LambdaQueryWrapper<Pass>()
                    .eq(Pass::getPassApplyId, apply.getId()));
            if (existing != null) {
                log.info("发证幂等命中：applyId={}, passId={}", apply.getId(), existing.getId());
                return existing.getId();
            }
            throw new BizException(CTicketErrorCode.PASS_PHYSICAL_NO_DUPLICATE);
        }
        return pass.getId();
    }

    /** 通行证编号：P + yyyyMMdd + 10 位随机大写十六进制（与 applyNo/SG 同风格，uk 兜底）。 */
    private String generatePassNo() {
        return PASS_NO_PREFIX + LocalDateTime.now().format(PASS_NO_DATE)
                + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
    }

    // ==================== 内部：装配 ====================

    private PassApply requireApply(Long applyId) {
        PassApply apply = applyId == null ? null : passApplyMapper.selectById(applyId);
        if (apply == null) {
            throw new BizException(CTicketErrorCode.PASS_APPLY_NOT_FOUND);
        }
        return apply;
    }

    /** quickLane：仅 VOLUNTEER 且档案有效出勤 ≥ 阈值（实时计算，不落库）。 */
    private boolean quickLaneOf(PassApply apply) {
        if (!PassApply.PASS_TYPE_VOLUNTEER.equals(apply.getPassType())) {
            return false;
        }
        VolunteerProfile profile = volunteerProfileService.findByUserId(apply.getUserId());
        return profile != null
                && VolunteerProfile.LEVEL_SENIOR.equals(volunteerProfileService.level(profile))
                && VolunteerProfile.isActive(profile);
    }

    private Page<PassApplyAdminItem> toAdminPage(Page<PassApply> page) {
        List<PassApply> records = page.getRecords();
        Map<Long, User> users = records.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(records.stream()
                        .map(PassApply::getUserId).distinct().toList()).stream()
                        .collect(Collectors.toMap(User::getId, u -> u));
        Map<Long, VolunteerProfile> profiles = volunteerProfileService.mapByUserIds(
                records.stream().map(PassApply::getUserId).toList());
        Page<PassApplyAdminItem> result = new Page<>(page.getCurrent(), page.getSize(),
                page.getTotal());
        result.setRecords(records.stream().map(apply -> {
            VolunteerProfile profile = profiles.get(apply.getUserId());
            boolean quickLane = PassApply.PASS_TYPE_VOLUNTEER.equals(apply.getPassType())
                    && profile != null
                    && VolunteerProfile.LEVEL_SENIOR.equals(volunteerProfileService.level(profile))
                    && VolunteerProfile.isActive(profile);
            return toItem(apply, quickLane, users.get(apply.getUserId()));
        }).toList());
        return result;
    }

    private PassApplyAdminItem toItem(PassApply apply, boolean quickLane) {
        return toItem(apply, quickLane, null);
    }

    private PassApplyAdminItem toItem(PassApply apply, boolean quickLane, User user) {
        Event event = eventMapper.selectById(apply.getEventId());
        return new PassApplyAdminItem(apply.getId(), apply.getApplyNo(), apply.getUserId(),
                user == null ? null : user.getUserNo(),
                user == null ? null : user.getNickname(),
                apply.getPassType(), PassService.passTypeName(apply.getPassType()),
                apply.getEventId(), event == null ? null : event.getTitle(),
                apply.getRealnameMask(), apply.getContactPhoneMask(), apply.getOrgName(),
                apply.getAuditStatus(), PassService.auditStatusText(apply.getAuditStatus()),
                apply.getAuditOpinion(), apply.getAuditorName(), apply.getAuditTime(),
                apply.getReturnCount(), apply.getPassId(), quickLane, apply.getCreatedAt());
    }
}
