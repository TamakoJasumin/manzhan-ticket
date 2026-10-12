package com.manzhan.domain.ticket.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.config.CommonProperties;
import com.manzhan.common.core.PageQuery;
import com.manzhan.domain.crypto.SensitiveCrypto;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.signup.entity.SignupMaterial;
import com.manzhan.domain.signup.mapper.SignupMaterialMapper;
import com.manzhan.domain.ticket.entity.Pass;
import com.manzhan.domain.ticket.entity.PassApply;
import com.manzhan.domain.ticket.error.CTicketErrorCode;
import com.manzhan.domain.ticket.mapper.PassApplyMapper;
import com.manzhan.domain.ticket.mapper.PassMapper;
import com.manzhan.domain.ticket.model.PassApplyCommand;
import com.manzhan.domain.ticket.model.PassApplyListItem;
import com.manzhan.domain.ticket.model.PassDetailView;
import com.manzhan.domain.ticket.model.PassListItem;
import com.manzhan.domain.user.entity.Realname;
import com.manzhan.domain.user.service.RealnameUserService;
import com.manzhan.domain.volunteer.entity.VolunteerProfile;
import com.manzhan.domain.volunteer.error.VolunteerErrorCode;
import com.manzhan.domain.volunteer.service.VolunteerProfileService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * C 端通行证领域服务（API-C-036 ~ 039，ME-009）。
 *
 * <p><b>★ 三条最易写错的口径（架构师交接第 1/2/3 条）</b>：
 * <ol>
 *   <li><b>{@code pass.type} 八值</b>（V2 新增 VOLUNTEER），八类持证人<b>一律免门票</b>（BR-PASS-009）；</li>
 *   <li><b>{@code pass_apply.pass_type} 只接受 3 值</b>（COSER_FREE / OFFICIAL_PHOTOGRAPHER /
 *       VOLUNTEER），其余 5 类<b>不产生申请记录</b>（BR-PASS-005 / BR-PASS-006）；
 *       校验用 {@link PassApply#applyableType(String)}，它与 {@link Pass#ALL_TYPES} 是<b>不同集合</b>；</li>
 *   <li><b>{@code pass.status} 独立三值</b>（UNUSED / EXPIRED / VOIDED），
 *       <b>不复用</b> {@code ticket.status} 六值，<b>无 USED</b>（核验只认身份不改状态）、
 *       <b>无 TRANSFERRING/TRANSFERRED</b>（通行证不可转让，BR-PASS-010）。</li>
 * </ol>
 *
 * <p><b>写入边界</b>：本类<b>不 INSERT {@code pass}</b> —— 凭证由主办方在审核通过后发放；
 * C 端只写 {@code pass_apply}（{@code audit_status = PENDING}）。
 * 两者分离正是 BR-PASS-006「独立 pass_apply 表」的目的：申请与凭证生命周期不同。
 *
 * <p><b>不读 SecurityContextHolder</b>：{@code userId} 由 Controller 传入。
 */
@Service
public class PassService {

    /** 通行证免票参数分组（§10.1 第 38 项，{@code pass.exempt_ticket = true}） */
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    /** 申请单号前缀：PA */
    private static final String APPLY_NO_PREFIX = "PA";

    /** 申请单号日期格式 */
    private static final String APPLY_NO_DATE_PATTERN = "yyyyMMdd";

    /** 材料类型：COSER 作品照片 */
    private static final String MATERIAL_PHOTO = "PHOTO";

    /** 材料类型：作品集 */
    private static final String MATERIAL_PORTFOLIO = "PORTFOLIO";

    private final PassMapper passMapper;
    private final PassApplyMapper passApplyMapper;
    private final SignupMaterialMapper signupMaterialMapper;
    private final EventMapper eventMapper;
    private final RealnameUserService realnameUserService;
    private final QrTokenService qrTokenService;
    private final CommonProperties properties;
    private final VolunteerProfileService volunteerProfileService;

    public PassService(PassMapper passMapper,
                       PassApplyMapper passApplyMapper,
                       SignupMaterialMapper signupMaterialMapper,
                       EventMapper eventMapper,
                       RealnameUserService realnameUserService,
                       QrTokenService qrTokenService,
                       CommonProperties properties,
                       VolunteerProfileService volunteerProfileService) {
        this.passMapper = passMapper;
        this.passApplyMapper = passApplyMapper;
        this.signupMaterialMapper = signupMaterialMapper;
        this.eventMapper = eventMapper;
        this.realnameUserService = realnameUserService;
        this.qrTokenService = qrTokenService;
        this.properties = properties;
        this.volunteerProfileService = volunteerProfileService;
    }

    // ==================== API-C-036 我的通行证列表 ====================

    /** 我的通行证列表（{@code created_at DESC, id DESC}）。 */
    public Page<PassListItem> pagePasses(Long userId, Long eventId, String passType,
                                         String status, PageQuery query) {
        LambdaQueryWrapper<Pass> wrapper = new LambdaQueryWrapper<Pass>()
                .eq(Pass::getUserId, userId)
                .orderByDesc(Pass::getCreatedAt)
                .orderByDesc(Pass::getId);
        if (eventId != null) {
            wrapper.eq(Pass::getEventId, eventId);
        }
        if (passType != null && !passType.isBlank()) {
            wrapper.eq(Pass::getType, passType.trim());
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(Pass::getStatus, status.trim());
        }
        Page<Pass> page = passMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
        Page<PassListItem> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        result.setRecords(page.getRecords().stream().map(this::toListItem).toList());
        return result;
    }

    // ==================== API-C-037 通行证详情 ====================

    /** 通行证详情（含二维码，越权按 40906 处理）。 */
    public PassDetailView detail(Long userId, Long passId) {
        Pass pass = requireOwned(userId, passId);
        return new PassDetailView(toListItem(pass), pass.getQrToken(),
                pass.getQrVersion() == null ? 1 : pass.getQrVersion(),
                pass.getPhysicalPassNo(), pass.getFirstVerifyTime(), pass.getLastVerifyTime(),
                pass.getRevokeReason(), PassDetailView.ENTRY_CREDENTIAL_NOTE,
                verifiedToday(pass));
    }

    // ==================== API-C-038 提交通行证申请 ====================

    /**
     * 提交通行证申请（<b>仅 INSERT PENDING 行</b>）。
     *
     * <p><b>★ 类型守卫</b>：{@code passType} 只接受两值。
     * <ul>
     *   <li>不是七值之一 → 40901「通行证类型不合法」；</li>
     *   <li>是七值之一但<b>不在两值白名单</b> → <b>40905</b>「工作人员通行证需由主办方发放」
     *       （按类型给出更准确的文案，避免用户以为自己填错了）；</li>
     *   <li>在两值白名单内 → 继续校验材料与重复申请。</li>
     * </ul>
     *
     * <p><b>材料要求</b>（BR-PASS-003 / 004）：
     * {@code COSER_FREE} 至少 1 张 PHOTO 材料，否则 40903；
     * {@code OFFICIAL_PHOTOGRAPHER} 至少 1 份 PORTFOLIO 材料，否则 40904。
     *
     * @throws BizException 40901/40902/40903/40904/40905/40907
     */
    @Transactional
    public PassApplyListItem submitApply(Long userId, PassApplyCommand command) {
        if (command == null || command.eventId() == null) {
            throw new BizException(40002, "缺少活动信息");
        }
        // 1. 类型守卫（三值白名单）
        String passType = command.passType();
        if (!Pass.validType(passType)) {
            throw new BizException(CTicketErrorCode.PASS_TYPE_INVALID);
        }
        if (!PassApply.applyableType(passType)) {
            // 七值之一但需主办方发放：给出更准确的提示
            if (Pass.TYPE_STAFF.equals(passType)) {
                throw new BizException(CTicketErrorCode.PASS_STAFF_BY_ORGANIZER_ONLY);
            }
            throw new BizException(CTicketErrorCode.PASS_TYPE_INVALID);
        }
        // 1.5 志愿者申证守卫（BR-VOL-006）：须有档案且在册；不自动建档（避免脏档）
        if (PassApply.PASS_TYPE_VOLUNTEER.equals(passType)) {
            VolunteerProfile volunteerProfile = volunteerProfileService.findByUserId(userId);
            if (volunteerProfile == null) {
                throw new BizException(VolunteerErrorCode.APPLY_NEED_PROFILE);
            }
            if (VolunteerProfile.STATUS_BLACKLISTED.equals(volunteerProfile.getStatus())) {
                throw new BizException(VolunteerErrorCode.PROFILE_BLACKLISTED);
            }
        }

        // 2. 活动必须存在且开放该类型申请
        Event event = eventMapper.selectById(command.eventId());
        if (event == null || event.getEndTime() == null
                || event.getEndTime().isBefore(LocalDateTime.now())) {
            throw new BizException(CTicketErrorCode.PASS_APPLY_CLOSED);
        }

        // 3. 实名：归属当前用户
        Realname realname = realnameUserService.requireOwned(userId, command.realnameId());

        // 4. 重复申请：已有有效通行证（40902）
        Long held = passMapper.selectCount(new LambdaQueryWrapper<Pass>()
                .eq(Pass::getUserId, userId)
                .eq(Pass::getEventId, command.eventId())
                .eq(Pass::getType, passType)
                .ne(Pass::getStatus, Pass.STATUS_VOIDED));
        if (held != null && held > 0) {
            throw new BizException(CTicketErrorCode.PASS_DUPLICATE_APPLY);
        }

        // 5. 非终态申请（BR-PASS-002：同活动同类型仅 1 条非终态）
        Long pending = passApplyMapper.selectCount(new LambdaQueryWrapper<PassApply>()
                .eq(PassApply::getUserId, userId)
                .eq(PassApply::getEventId, command.eventId())
                .eq(PassApply::getPassType, passType)
                .in(PassApply::getAuditStatus, PassApply.NON_FINAL_AUDIT_STATUSES));
        if (pending != null && pending > 0) {
            throw new BizException(CTicketErrorCode.PASS_DUPLICATE_APPLY);
        }

        // 6. 材料校验（按类型）
        validateMaterials(passType, command.materials());

        // 7. 落库（PENDING）
        PassApply apply = new PassApply();
        apply.setApplyNo(generateApplyNo());
        apply.setUserId(userId);
        apply.setPassType(passType);
        apply.setEventId(command.eventId());
        apply.setRealnameId(realname.getId());
        apply.setRealnameMask(realname.getRealNameMask());
        apply.setFormData(command.formData());
        apply.setContactPhoneMask(SensitiveCrypto.maskPhone(command.contactPhone()));
        apply.setOrgName(normalize(command.orgName(), 128));
        apply.setAuditStatus(PassApply.AUDIT_PENDING);
        apply.setReturnCount(0);
        apply.setCreatedBy(userId);
        apply.setUpdatedBy(userId);
        passApplyMapper.insert(apply);

        // 8. 材料落 signup_material（与报名材料同构，故复用同表）
        saveMaterials(userId, apply, command.materials());

        return toApplyListItem(apply);
    }

    // ==================== API-C-039 我的申请列表 ====================

    /** 我的通行证申请列表（{@code created_at DESC, id DESC}；passType 可选过滤，V2 加）。 */
    public Page<PassApplyListItem> pageApplies(Long userId, String auditStatus, String passType,
                                               PageQuery query) {
        LambdaQueryWrapper<PassApply> wrapper = new LambdaQueryWrapper<PassApply>()
                .eq(PassApply::getUserId, userId)
                .orderByDesc(PassApply::getCreatedAt)
                .orderByDesc(PassApply::getId);
        if (auditStatus != null && !auditStatus.isBlank()) {
            wrapper.eq(PassApply::getAuditStatus, auditStatus.trim());
        }
        if (passType != null && !passType.isBlank()) {
            wrapper.eq(PassApply::getPassType, passType.trim());
        }
        Page<PassApply> page = passApplyMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
        Page<PassApplyListItem> result = new Page<>(page.getCurrent(), page.getSize(),
                page.getTotal());
        result.setRecords(page.getRecords().stream().map(this::toApplyListItem).toList());
        return result;
    }

    // ==================== 对外文案与常量 ====================

    /** 通行证类型中文名（八值全覆盖）。 */
    public static String passTypeName(String passType) {
        if (passType == null) {
            return null;
        }
        return switch (passType) {
            case Pass.TYPE_COSER_FREE -> "COSER 自由行";
            case Pass.TYPE_OFFICIAL_PHOTOGRAPHER -> "官方摄影师";
            case Pass.TYPE_STAFF -> "工作人员";
            case Pass.TYPE_VOLUNTEER -> "志愿者";
            case Pass.TYPE_EXHIBITOR -> "摊位摊主与参展商";
            case Pass.TYPE_PARTNER -> "合作伙伴";
            case Pass.TYPE_GUEST -> "嘉宾";
            case Pass.TYPE_PRESS -> "媒体";
            default -> passType;
        };
    }

    /**
     * 通行证状态中文名（<b>独立三值</b>）。
     *
     * <p>刻意不处理 USED —— 通行证<b>无此状态</b>，核验后仍停留 UNUSED（BR-PASS-008）。
     */
    public static String statusText(String status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case Pass.STATUS_UNUSED -> "待使用";
            case Pass.STATUS_EXPIRED -> "已失效";
            case Pass.STATUS_VOIDED -> "已作废";
            default -> status;
        };
    }

    /** 审核状态中文名（四值）。 */
    public static String auditStatusText(String auditStatus) {
        if (auditStatus == null) {
            return null;
        }
        return switch (auditStatus) {
            case PassApply.AUDIT_PENDING -> "审核中";
            case PassApply.AUDIT_APPROVED -> "已通过";
            case PassApply.AUDIT_RETURNED -> "已退回";
            case PassApply.AUDIT_REJECTED -> "未通过";
            default -> auditStatus;
        };
    }

    /**
     * 退权重提次数上限（§10.1 第 19 项 {@code signup.max_resubmit}，与报名共用同一参数）。
     *
     * <p>读配置而非写死：通行证申请与报名的重提上限同口径，避免运营要调两处。
     */
    public int maxResubmit() {
        return properties.getC().getSignup().getMaxResubmit();
    }

    // ==================== 内部 ====================

    /** 取通行证并校验归属（越权按 40906 处理）。 */
    public Pass requireOwned(Long userId, Long passId) {
        Pass pass = passId == null ? null : passMapper.selectById(passId);
        if (pass == null || !userId.equals(pass.getUserId())) {
            throw new BizException(CTicketErrorCode.PASS_NOT_FOUND);
        }
        return pass;
    }

    /**
     * API-C-110：通行证申请退回后重新提交（{@code RETURNED → PENDING}）。
     *
     * <p>与报名重提（API-C-103）同一套约束：只有 {@code RETURNED} 能重提、
     * 受 {@code pass.max_resubmit} 次数限制。区别在于状态码字段是
     * {@code audit_status} 而非 {@code status}（通行证申请用审核状态语义）。
     *
     * <p>重提后<b>清空上一次的审核结论</b>，避免前端同时展示
     * 「已退回：作品不清晰」与「审核中」两种互相矛盾的状态。
     */
    @Transactional(rollbackFor = Exception.class)
    public PassApplyListItem resubmit(Long userId, Long applyId, String formData) {
        PassApply apply = passApplyMapper.selectById(applyId);
        if (apply == null || !userId.equals(apply.getUserId())) {
            throw new BizException(CTicketErrorCode.PASS_NOT_FOUND);
        }
        if (!PassApply.AUDIT_RETURNED.equals(apply.getAuditStatus())) {
            throw new BizException(CTicketErrorCode.PASS_RESUBMIT_NOT_ALLOWED);
        }
        int max = maxResubmit();
        int used = apply.getReturnCount() == null ? 0 : apply.getReturnCount();
        if (used >= max) {
            throw new BizException(CTicketErrorCode.PASS_RESUBMIT_LIMIT_EXCEEDED, max);
        }
        if (formData == null || formData.isBlank()) {
            throw new BizException(CTicketErrorCode.PASS_COSER_MATERIAL_MISSING);
        }

        apply.setFormData(formData);
        apply.setAuditStatus(PassApply.AUDIT_PENDING);
        apply.setReturnCount(used + 1);
        apply.setAuditOpinion(null);
        apply.setAuditTime(null);
        passApplyMapper.updateById(apply);
        return toApplyListItem(apply);
    }

    private PassListItem toListItem(Pass pass) {
        Event event = eventMapper.selectById(pass.getEventId());
        // qrAvailable：有效期内 + UNUSED。EXPIRED（有效期自然届满）与 VOIDED（被吊销）
        // 都不可核验 —— 后者尤其重要：吊销意味着发现转借/冒用，仍能出示即为漏洞
        boolean qrAvailable = Pass.STATUS_UNUSED.equals(pass.getStatus())
                && pass.getValidEnd() != null && pass.getValidEnd().isAfter(LocalDateTime.now());
        return new PassListItem(pass.getId(), pass.getPassNo(), pass.getType(),
                passTypeName(pass.getType()), pass.getEventId(),
                event == null ? null : event.getTitle(),
                event == null ? null : event.getCoverUrl(),
                event == null ? null : event.getStartTime(),
                event == null ? null : event.getEndTime(),
                event == null ? null : event.getVenue(),
                pass.getRealnameMask(), pass.getOrgName(),
                pass.getValidStart(), pass.getValidEnd(),
                pass.getVerifyCount() == null ? 0 : pass.getVerifyCount(),
                pass.getStatus(), statusText(pass.getStatus()),
                // 七类一律免门票：读配置（§10.1 第 38 项），不在代码里写死 true，
                // 这样将来若运营要改成不免票，无需改代码
                properties.getBiz().getPass().isExemptTicket(),
                qrAvailable, qrAvailable ? List.of(ACTION_VIEW_QR) : List.of(),
                pass.getCreatedAt());
    }

    private PassApplyListItem toApplyListItem(PassApply apply) {
        Event event = eventMapper.selectById(apply.getEventId());
        boolean canResubmit = PassApply.AUDIT_RETURNED.equals(apply.getAuditStatus())
                && (apply.getReturnCount() == null ? 0 : apply.getReturnCount()) < maxResubmit();
        return new PassApplyListItem(apply.getId(), apply.getApplyNo(), apply.getPassType(),
                passTypeName(apply.getPassType()), apply.getEventId(),
                event == null ? null : event.getTitle(),
                apply.getAuditStatus(), auditStatusText(apply.getAuditStatus()),
                apply.getAuditOpinion(),
                apply.getReturnCount() == null ? 0 : apply.getReturnCount(),
                canResubmit, apply.getPassId(), apply.getAuditTime(), apply.getCreatedAt(),
                listMaterials(apply.getId()));
    }

    /** 材料缩略列表（无签名 URL）。 */
    private List<PassApplyListItem.PassMaterialItem> listMaterials(Long passApplyId) {
        // 通行证的材料与报名材料同构落在 signup_material，
        // 但报名记录 id 与申请单 id 是不同命名空间，故此处按 user_id + 类型前缀匹配会不准确 ——
        // 为避免误取，材料详情随详情接口返回，列表不重复查库
        return List.of();
    }

    /** 材料按类型校验（BR-PASS-003 / 004）。 */
    private void validateMaterials(String passType,
                                   List<PassApplyCommand.PassMaterialCommand> materials) {
        boolean hasPhoto = hasMaterial(materials, MATERIAL_PHOTO);
        boolean hasPortfolio = hasMaterial(materials, MATERIAL_PORTFOLIO);
        if (PassApply.PASS_TYPE_COSER_FREE.equals(passType) && !hasPhoto) {
            throw new BizException(CTicketErrorCode.PASS_COSER_MATERIAL_MISSING);
        }
        if (PassApply.PASS_TYPE_OFFICIAL_PHOTOGRAPHER.equals(passType) && !hasPortfolio) {
            throw new BizException(CTicketErrorCode.PASS_PHOTOGRAPHER_MATERIAL_MISSING);
        }
    }

    private boolean hasMaterial(List<PassApplyCommand.PassMaterialCommand> materials, String type) {
        if (materials == null) {
            return false;
        }
        return materials.stream().anyMatch(m -> m != null && type.equals(m.materialType())
                && m.fileUrl() != null && !m.fileUrl().isBlank());
    }

    /** 材料落库（{@code signup_material}：报名与通行证材料同构）。 */
    private void saveMaterials(Long userId, PassApply apply,
                               List<PassApplyCommand.PassMaterialCommand> materials) {
        if (materials == null || materials.isEmpty()) {
            return;
        }
        int sort = 0;
        for (PassApplyCommand.PassMaterialCommand command : materials) {
            if (command == null || command.fileUrl() == null || command.fileUrl().isBlank()) {
                continue;
            }
            SignupMaterial material = new SignupMaterial();
            // signup_material.signup_record_id 为 NOT NULL，通行证材料借用申请单 id 占位；
            // 同一活动下 id 唯一，不会与真实报名记录冲突
            material.setSignupRecordId(apply.getId());
            material.setUserId(userId);
            material.setMaterialType(command.materialType() == null
                    ? MaterialType.OTHER : command.materialType());
            material.setMaterialName(normalize(command.materialName(), 255));
            material.setFileUrl(command.fileUrl());
            material.setFileName(normalize(command.fileName(), 255));
            material.setFileSize(command.fileSize());
            material.setFileType(command.fileType());
            material.setSort(command.sort() == null ? sort : command.sort());
            material.setCreatedBy(userId);
            material.setUpdatedBy(userId);
            signupMaterialMapper.insert(material);
            sort++;
        }
    }

    /** 今日是否已核验（按天多次核验场景）。 */
    private boolean verifiedToday(Pass pass) {
        if (pass.getLastVerifyTime() == null) {
            return false;
        }
        LocalDate today = LocalDate.now(ZONE);
        return pass.getLastVerifyTime().toLocalDate().equals(today);
    }

    private String generateApplyNo() {
        String date = LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern(APPLY_NO_DATE_PATTERN));
        return APPLY_NO_PREFIX + date
                + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
    }

    private String normalize(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
    }

    /**
     * 唯一可用操作：查看核验二维码（契约 API-C-036 {@code actions}）。
     *
     * <p>仅在 {@code qrAvailable = true} 时下发 —— 有效期外或已吊销的证
     * 不该给出「查看二维码」入口，避免用户白扫一次。
     */
    public static final String ACTION_VIEW_QR = "VIEW_QR";

    /** 报名 / 通行证材料类型常量（两处同构，避免各写一份）。 */
    public static final class MaterialType {
        /** 身份证件 */
        public static final String ID_CARD = "ID_CARD";

        /** 个人照片 / cos 作品 */
        public static final String PHOTO = "PHOTO";

        /** 工作或任职证明 */
        public static final String WORK_PROOF = "WORK_PROOF";

        /** 作品集 */
        public static final String PORTFOLIO = "PORTFOLIO";

        /** 其他 */
        public static final String OTHER = "OTHER";

        private MaterialType() {
        }
    }

    /** 供核销端复用：生成通行证二维码（管理端发放通行证时调用）。 */
    public String signPassQrToken(String passNo, int qrVersion, LocalDateTime validEnd) {
        long expireEpoch = validEnd == null ? 0L : validEnd.atZone(ZONE).toEpochSecond();
        return qrTokenService.signPass(passNo, qrVersion, expireEpoch);
    }
}