package com.manzhan.domain.signup.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.config.CommonProperties;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.signup.entity.SignupCheckin;
import com.manzhan.domain.signup.entity.SignupItem;
import com.manzhan.domain.signup.entity.SignupMaterial;
import com.manzhan.domain.signup.entity.SignupRecord;
import com.manzhan.domain.signup.error.CSignupErrorCode;
import com.manzhan.domain.signup.mapper.SignupCheckinMapper;
import com.manzhan.domain.signup.mapper.SignupItemMapper;
import com.manzhan.domain.signup.mapper.SignupMaterialMapper;
import com.manzhan.domain.signup.mapper.SignupRecordMapper;
import com.manzhan.domain.signup.model.SignupCheckinView;
import com.manzhan.domain.signup.model.SignupItemView;
import com.manzhan.domain.signup.model.SignupRecordView;
import com.manzhan.domain.signup.model.SignupSubmitCommand;
import com.manzhan.domain.signup.model.SignupSummaryView;
import com.manzhan.domain.ticket.service.PassIssueService;
import com.manzhan.domain.user.entity.Realname;
import com.manzhan.domain.user.service.RealnameUserService;
import com.manzhan.domain.volunteer.entity.VolunteerAttendance;
import com.manzhan.domain.volunteer.entity.VolunteerProfile;
import com.manzhan.domain.volunteer.error.VolunteerErrorCode;
import com.manzhan.domain.volunteer.service.VolunteerAttendanceService;
import com.manzhan.domain.volunteer.service.VolunteerProfileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * C 端报名领域服务（API-C-023 ~ 027，SIG-002 / SIG-004 ~ SIG-007）。
 *
 * <p><b>与 {@code SignupService} 的边界（§A.3 硬裁决）</b>：管理端那套是
 * 「项目配置 / 审核 / 导出 / 后台签到」，本类是「观众报名」。
 * 两者<b>不共用方法</b>；审核状态流转完全由管理端负责，本类只写初始 {@code PENDING} 行。
 *
 * <p><b>★ 报名不强制实名</b>（契约 API-C-024 明示）：仅当项目
 * {@code requireRealname = true} 时才要求 {@code realnameId}。
 * 这与下单（必须实名）不同 —— 报名是低门槛行为，强制实名会挡住只想看展的人。
 *
 * <p><b>名额判定</b>（BR-SIG-003）：{@code approved_count < quota}；
 * {@code quota = null} 视为不限。{@code signup.allow_over_quota = false}（§10.1 第 20 项）
 * 意味着名额满后直接拒绝，不接受超额报名。
 */
@Service
public class SignupSubmitService {

    private static final Logger log = LoggerFactory.getLogger(SignupSubmitService.class);

    /** 报名单号前缀：SG */
    private static final String SIGNUP_NO_PREFIX = "SG";

    private final SignupItemMapper signupItemMapper;
    private final SignupRecordMapper signupRecordMapper;
    private final SignupMaterialMapper signupMaterialMapper;
    private final SignupCheckinMapper signupCheckinMapper;
    private final EventMapper eventMapper;
    private final RealnameUserService realnameUserService;
    private final CommonProperties properties;
    private final VolunteerAttendanceService volunteerAttendanceService;
    private final VolunteerProfileService volunteerProfileService;
    private final PassIssueService passIssueService;

    public SignupSubmitService(SignupItemMapper signupItemMapper,
                               SignupRecordMapper signupRecordMapper,
                               SignupMaterialMapper signupMaterialMapper,
                               SignupCheckinMapper signupCheckinMapper,
                               EventMapper eventMapper,
                               RealnameUserService realnameUserService,
                               CommonProperties properties,
                               VolunteerAttendanceService volunteerAttendanceService,
                               VolunteerProfileService volunteerProfileService,
                               PassIssueService passIssueService) {
        this.signupItemMapper = signupItemMapper;
        this.signupRecordMapper = signupRecordMapper;
        this.signupMaterialMapper = signupMaterialMapper;
        this.signupCheckinMapper = signupCheckinMapper;
        this.eventMapper = eventMapper;
        this.realnameUserService = realnameUserService;
        this.properties = properties;
        this.volunteerAttendanceService = volunteerAttendanceService;
        this.volunteerProfileService = volunteerProfileService;
        this.passIssueService = passIssueService;
    }

    // ==================== API-C-023 报名项目列表 ====================

    /**
     * 报名项目列表（免登录）。
     *
     * <p>只返回 {@code SIGNING} 与 {@code CLOSED}（不含 {@code DRAFT}）；
     * {@code DRAFT} 是管理端草稿，对外无意义。
     */
    public List<SignupItemView> pageItems(Long eventId) {
        Event event = eventMapper.selectById(eventId);
        if (event == null) {
            return List.of();
        }
        LocalDateTime now = LocalDateTime.now();
        return signupItemMapper.selectList(new LambdaQueryWrapper<SignupItem>()
                        .eq(SignupItem::getEventId, eventId)
                        .ne(SignupItem::getStatus, SignupItem.STATUS_DRAFT)
                        .orderByAsc(SignupItem::getSort)
                        .orderByAsc(SignupItem::getId))
                .stream()
                .map(item -> toItemView(item, now))
                .toList();
    }

    // ==================== API-C-024 提交报名 ====================

    /**
     * 提交报名。
     *
     * <p>六道校验（契约 API-C-024 业务规则）：窗口（40704）/ 项目状态（40706）/
     * 名额（40707）/ 必填（40711）/ 附件规格（40712）/ 重复报名（40713）。
     *
     * @throws BizException 40704/40706/40707/40711/40712/40713/40714
     */
    @Transactional(rollbackFor = Exception.class)
    public SignupRecordView submit(Long userId, SignupSubmitCommand command) {
        if (command == null || command.signupItemId() == null) {
            throw new BizException(40002, "缺少报名项目");
        }
        SignupItem item = requireItem(command.signupItemId());
        LocalDateTime now = LocalDateTime.now();

        // 1. 报名窗口（BR-SIG-001）
        if (item.getSignupStartTime() != null && item.getSignupStartTime().isAfter(now)) {
            throw new BizException(CSignupErrorCode.SIGNUP_NOT_STARTED);
        }
        if (item.getSignupEndTime() != null && item.getSignupEndTime().isBefore(now)) {
            throw new BizException(CSignupErrorCode.SIGNUP_WINDOW_CLOSED);
        }
        // 2. 项目状态（BR-SIG-002）
        if (!SignupItem.STATUS_SIGNING.equals(item.getStatus())) {
            throw new BizException(CSignupErrorCode.SIGNUP_ITEM_ENDED);
        }
        // 3. 名额（BR-SIG-003）
        if (item.getQuota() != null && item.getQuota() > 0) {
            int approved = item.getApprovedCount() == null ? 0 : item.getApprovedCount();
            if (approved >= item.getQuota()) {
                throw new BizException(CSignupErrorCode.QUOTA_FULL);
            }
        }
        // 4. 必填（BR-SIG-004）：表单值必填；项目要求实名时 realnameId 必填
        if (command.formData() == null || command.formData().isBlank()) {
            throw new BizException(CSignupErrorCode.FORM_INCOMPLETE);
        }
        boolean requireRealname = Boolean.TRUE.equals(item.getRequireRealname());
        Realname realname = null;
        if (requireRealname) {
            if (command.realnameId() == null) {
                throw new BizException(CSignupErrorCode.FORM_INCOMPLETE);
            }
            realname = realnameUserService.requireOwned(userId, command.realnameId());
        }
        // 5. 附件规格（BR-SIG-005）
        validateMaterials(item, command);

        // 5.5 志愿者招募项：已拉黑档案禁止报名（BR-VOL-006；无档案的正常放行）
        if (SignupItem.isVolunteerCategory(item)) {
            VolunteerProfile volunteerProfile = volunteerProfileService.findByUserId(userId);
            if (volunteerProfile != null
                    && VolunteerProfile.STATUS_BLACKLISTED.equals(volunteerProfile.getStatus())) {
                throw new BizException(VolunteerErrorCode.PROFILE_BLACKLISTED);
            }
        }

        // 6. 重复报名（BR-SIG-006）：同项目存在非终态记录时，
        //    RETURNED 记录允许「重新提交」而非直接拒绝
        SignupRecord existing = findActiveRecord(userId, item.getId());
        if (existing != null && !SignupRecord.STATUS_RETURNED.equals(existing.getStatus())) {
            throw new BizException(CSignupErrorCode.ALREADY_APPLIED);
        }

        SignupRecord record;
        boolean resubmit = existing != null;
        if (resubmit) {
            int returnCount = existing.getReturnCount() == null ? 0 : existing.getReturnCount();
            if (returnCount >= maxResubmit()) {
                throw new BizException(CSignupErrorCode.RESUBMIT_LIMIT_EXCEEDED, maxResubmit());
            }
            // 重提：复用原记录行（单号不变，便于用户与运营对账）
            record = existing;
            record.setFormData(command.formData());
            record.setReturnCount(returnCount + 1);
            record.setStatus(SignupRecord.STATUS_PENDING);
            record.setAuditorId(null);
            record.setAuditorName(null);
            record.setAuditTime(null);
            record.setAuditOpinion(null);
            record.setNotifyStatus(SignupRecord.NOTIFY_NOT_SENT);
            if (realname != null) {
                record.setRealnameId(realname.getId());
                record.setRealnameMask(realname.getRealNameMask());
            }
            record.setUpdatedBy(userId);
            signupRecordMapper.updateById(record);
            // 重提时清空旧材料，避免「旧材料 + 新材料」混在一单里让审核员误判
            deleteMaterials(record.getId());
        } else {
            record = new SignupRecord();
            record.setSignupNo(generateSignupNo());
            record.setSignupItemId(item.getId());
            record.setEventId(item.getEventId());
            record.setUserId(userId);
            record.setStatus(SignupRecord.STATUS_PENDING);
            record.setReturnCount(0);
            record.setCheckedIn(false);
            record.setNotifyStatus(SignupRecord.NOTIFY_NOT_SENT);
            record.setCreatedBy(userId);
            record.setUpdatedBy(userId);
            if (realname != null) {
                record.setRealnameId(realname.getId());
                record.setRealnameMask(realname.getRealNameMask());
            }
            signupRecordMapper.insert(record);
        }

        saveMaterials(userId, record.getId(), command.materials());
        log.info("报名已提交：signupNo={}, itemId={}, userId={}, resubmit={}",
                record.getSignupNo(), item.getId(), userId, resubmit);
        return toRecordView(record, true);
    }

    // ==================== API-C-025 我的报名记录 ====================

    /** 我的报名记录（{@code created_at DESC, id DESC}）。 */
    public Page<SignupRecordView> pageRecords(Long userId, String status, Long signupItemId,
                                              PageQuery query) {
        LambdaQueryWrapper<SignupRecord> wrapper = new LambdaQueryWrapper<SignupRecord>()
                .eq(SignupRecord::getUserId, userId)
                .orderByDesc(SignupRecord::getCreatedAt)
                .orderByDesc(SignupRecord::getId);
        if (status != null && !status.isBlank()) {
            wrapper.eq(SignupRecord::getStatus, status.trim());
        }
        if (signupItemId != null) {
            wrapper.eq(SignupRecord::getSignupItemId, signupItemId);
        }
        Page<SignupRecord> page = signupRecordMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
        Page<SignupRecordView> result = new Page<>(page.getCurrent(), page.getSize(),
                page.getTotal());
        result.setRecords(page.getRecords().stream()
                .map(record -> toRecordView(record, false)).toList());
        return result;
    }

    // ==================== API-C-026 报名状态统计 ====================

    /** 报名状态统计（四值 + 签到数）。 */
    public SignupSummaryView summary(Long userId) {
        return new SignupSummaryView(
                count(userId, null),
                count(userId, SignupRecord.STATUS_PENDING),
                count(userId, SignupRecord.STATUS_APPROVED),
                count(userId, SignupRecord.STATUS_RETURNED),
                count(userId, SignupRecord.STATUS_REJECTED),
                countCheckedIn(userId));
    }

    // ==================== API-C-027 报名详情 ====================

    /** 报名详情（含表单值与材料，越权按 40714 处理）。 */
    public SignupRecordView detail(Long userId, Long signupRecordId) {
        SignupRecord record = signupRecordMapper.selectById(signupRecordId);
        if (record == null || !userId.equals(record.getUserId())) {
            throw new BizException(CSignupErrorCode.RECORD_NOT_FOUND);
        }
        return toRecordView(record, true);
    }

    /**
     * API-C-103：退回后重新提交（{@code RETURNED → PENDING}）。
     *
     * <p>为什么只允许 {@code RETURNED} 重提、{@code REJECTED} 不行：
     * 「退回」是<b>材料有问题请修改</b>，「未通过」是<b>本次申请被否决</b> ——
     * 后者再提交等于让被拒的人无限次刷申请，审核队列会被同一批人占满。
     *
     * @param formData 更新后的表单值（JSON 字符串）
     */
    @Transactional
    public SignupRecordView resubmit(Long userId, Long signupRecordId, String formData) {
        SignupRecord record = signupRecordMapper.selectById(signupRecordId);
        if (record == null || !userId.equals(record.getUserId())) {
            throw new BizException(CSignupErrorCode.RECORD_NOT_FOUND);
        }
        if (!SignupRecord.STATUS_RETURNED.equals(record.getStatus())) {
            throw new BizException(CSignupErrorCode.RESUBMIT_AFTER_REJECTED);
        }
        int max = maxResubmit();
        int used = record.getReturnCount() == null ? 0 : record.getReturnCount();
        if (used >= max) {
            throw new BizException(CSignupErrorCode.RESUBMIT_LIMIT_EXCEEDED, max);
        }
        if (formData == null || formData.isBlank()) {
            throw new BizException(CSignupErrorCode.FORM_INCOMPLETE);
        }

        record.setFormData(formData);
        record.setStatus(SignupRecord.STATUS_PENDING);
        record.setReturnCount(used + 1);
        // 重提后回到「待审核」：清掉上一次的审核结论，避免前端同时展示
        // 「已退回：照片不清晰」和「审核中」两种互相矛盾的状态
        record.setAuditOpinion(null);
        record.setAuditTime(null);
        signupRecordMapper.updateById(record);
        return toRecordView(record, true);
    }

    /**
     * API-C-104：现场自助签到。
     *
     * <p>前置条件（契约）：{@code checked_in = 0} 且 {@code status = APPROVED}。
     * 只更新报名记录上的签到字段，并<b>额外写一条 {@code signup_checkin} 流水</b> ——
     * 流水是现场对账与「谁在何时以何种方式入场」的依据，
     * 只改主表字段会让签到记录无从追溯。
     *
     * <p>{@code checkinType = SELF} 与管理端代签到（{@code ADMIN}）区分，
     * 便于事后统计「自助入场占比」。
     */
    @Transactional
    public SignupCheckinView checkin(Long userId, Long signupRecordId) {
        SignupRecord record = signupRecordMapper.selectById(signupRecordId);
        if (record == null || !userId.equals(record.getUserId())) {
            throw new BizException(CSignupErrorCode.RECORD_NOT_FOUND);
        }
        if (Boolean.TRUE.equals(record.getCheckedIn())) {
            throw new BizException(CSignupErrorCode.CHECKIN_DUPLICATED);
        }
        if (!SignupRecord.STATUS_APPROVED.equals(record.getStatus())) {
            // 非通过状态不可签到：未审核 / 已退回 / 未通过的人没有入场资格
            throw new BizException(CSignupErrorCode.RECORD_NOT_FOUND);
        }

        LocalDateTime now = LocalDateTime.now();
        record.setCheckedIn(true);
        record.setCheckinTime(now);
        record.setCheckinType(SignupCheckin.TYPE_SELF);
        signupRecordMapper.updateById(record);

        SignupCheckin checkin = new SignupCheckin();
        checkin.setSignupRecordId(record.getId());
        checkin.setSignupItemId(record.getSignupItemId());
        checkin.setEventId(record.getEventId());
        checkin.setSessionId(null);
        checkin.setUserId(userId);
        checkin.setCheckinType(SignupCheckin.TYPE_SELF);
        checkin.setCheckinTime(now);
        checkin.setCheckinAdminId(null);
        checkin.setStatus(SignupCheckin.STATUS_CHECKED_IN);
        signupCheckinMapper.insert(checkin);

        // 志愿者招募项：记一次有效出勤（BR-VOL-003；同事务，幂等由 uk(signup_record_id) 兜底）
        SignupItem checkinItem = requireItem(record.getSignupItemId());
        if (SignupItem.isVolunteerCategory(checkinItem)) {
            volunteerAttendanceService.recordAttendance(record,
                    VolunteerAttendance.SOURCE_CHECKIN_SELF, userId);
        }
        // ★ 执勤志愿者发证（BR-PASS-012，V7）：与管理端补签同一条规则，两条签到链
        // 必须都挂 —— 只挂一条会出现「管理端补签有证、自助签到没证」。
        if (checkinItem.grantsOnCheckin()) {
            passIssueService.issueForSignup(record, checkinItem, userId);
        }

        return new SignupCheckinView(record.getId(), true, now, SignupCheckin.TYPE_SELF);
    }

    // ==================== 对外文案 ====================

    /** 报名状态中文名（四值）。 */
    public static String statusText(String status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case SignupRecord.STATUS_PENDING -> "申请中";
            case SignupRecord.STATUS_APPROVED -> "已通过";
            case SignupRecord.STATUS_RETURNED -> "已退回";
            case SignupRecord.STATUS_REJECTED -> "未通过";
            default -> status;
        };
    }

    /**
     * 退权重提上限（§10.1 第 19 项 {@code signup.max_resubmit}，冻结值 3）。
     *
     * <p>读配置而非写死：运营可调而不必改代码。
     */
    public int maxResubmit() {
        return properties.getC().getSignup().getMaxResubmit();
    }

    // ==================== 内部 ====================

    private SignupItem requireItem(Long signupItemId) {
        SignupItem item = signupItemMapper.selectById(signupItemId);
        if (item == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return item;
    }

    /** 非终态记录（PENDING / RETURNED）。 */
    private SignupRecord findActiveRecord(Long userId, Long signupItemId) {
        return signupRecordMapper.selectOne(new LambdaQueryWrapper<SignupRecord>()
                .eq(SignupRecord::getUserId, userId)
                .eq(SignupRecord::getSignupItemId, signupItemId)
                .in(SignupRecord::getStatus, SignupRecord.STATUS_PENDING,
                        SignupRecord.STATUS_RETURNED)
                .orderByDesc(SignupRecord::getCreatedAt)
                .last("LIMIT 1"));
    }

    /** 材料规格校验（BR-SIG-005）。 */
    private void validateMaterials(SignupItem item, SignupSubmitCommand command) {
        List<SignupSubmitCommand.MaterialCommand> materials = command.materials();
        boolean required = Boolean.TRUE.equals(item.getRequireMaterial());
        if (required && (materials == null || materials.isEmpty())) {
            throw new BizException(CSignupErrorCode.FORM_INCOMPLETE);
        }
        if (materials == null || materials.isEmpty()) {
            return;
        }
        if (materials.size() > SignupSubmitCommand.MAX_MATERIALS) {
            throw new BizException(40002, "单次上传文件数不得超过 "
                    + SignupSubmitCommand.MAX_MATERIALS + " 个");
        }
        long maxBytes = SignupSubmitCommand.MAX_SIZE_MB * 1024L * 1024L;
        // ★ 2026-10-12：同一次提交内 fileUrl 必须互不相同。
        //   动机：材料数量上限是 5，而用户只要把**同一个**上传结果反复放进数组
        //   （换 materialName / 换 sort 即可）就能刷满 5 份，审核方看到的是
        //   「5 份一模一样的材料」，而 DB 里 file_url 全同 —— 审核工作量白增、
        //   存储白占，且没有任何异常。
        //   为什么校验 fileUrl 而不是 sha256：前端提交体里**没有** sha256
        //   （UploadResultVo.sha256 只回给前端做去重参考，不落在这里），
        //   按内容去重就得服务端回查台账，代价大得多；而「同一个地址出现两次」
        //   本身就是无意义输入，直接拒是最省事也最准确的判定。
        Set<String> seenFileUrls = new HashSet<>();
        for (SignupSubmitCommand.MaterialCommand material : materials) {
            if (material == null || material.fileUrl() == null || material.fileUrl().isBlank()) {
                throw new BizException(CSignupErrorCode.FORM_INCOMPLETE);
            }
            if (!seenFileUrls.add(material.fileUrl())) {
                throw new BizException(40002, "同一次提交中的材料文件不能重复，请勿重复提交同一文件");
            }
            if (material.fileSize() != null && material.fileSize() > maxBytes) {
                throw new BizException(CSignupErrorCode.FILE_TOO_LARGE,
                        SignupSubmitCommand.MAX_SIZE_MB);
            }
            String fileName = material.fileName();
            if (fileName == null || !hasAllowedExtension(fileName)) {
                throw new BizException(CSignupErrorCode.FILE_FORMAT_INVALID);
            }
        }
    }

    private boolean hasAllowedExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return false;
        }
        String ext = fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
        return SignupSubmitCommand.ALLOWED_EXTENSIONS.contains(ext);
    }

    private void saveMaterials(Long userId, Long signupRecordId,
                               List<SignupSubmitCommand.MaterialCommand> materials) {
        if (materials == null) {
            return;
        }
        int sort = 0;
        for (SignupSubmitCommand.MaterialCommand command : materials) {
            SignupMaterial material = new SignupMaterial();
            material.setSignupRecordId(signupRecordId);
            material.setUserId(userId);
            material.setMaterialType(command.materialType());
            material.setMaterialName(command.materialName() == null
                    ? "附件" : command.materialName());
            material.setFileUrl(command.fileUrl());
            material.setFileName(command.fileName());
            material.setFileSize(command.fileSize());
            material.setFileType(command.fileType());
            material.setSort(command.sort() == null ? sort : command.sort());
            material.setCreatedBy(userId);
            material.setUpdatedBy(userId);
            signupMaterialMapper.insert(material);
            sort++;
        }
    }

    /** 删除材料（重提前清空）。 */
    private void deleteMaterials(Long signupRecordId) {
        List<SignupMaterial> existing = signupMaterialMapper.selectList(
                new LambdaQueryWrapper<SignupMaterial>()
                        .eq(SignupMaterial::getSignupRecordId, signupRecordId));
        for (SignupMaterial material : existing) {
            signupMaterialMapper.deleteById(material.getId());
        }
    }

    private SignupItemView toItemView(SignupItem item, LocalDateTime now) {
        Integer quota = item.getQuota();
        Integer approved = item.getApprovedCount() == null ? 0 : item.getApprovedCount();
        Integer remaining = quota == null || quota <= 0 ? null : Math.max(0, quota - approved);
        boolean signing = SignupItem.STATUS_SIGNING.equals(item.getStatus())
                && (item.getSignupStartTime() == null || !item.getSignupStartTime().isAfter(now))
                && (item.getSignupEndTime() == null || !item.getSignupEndTime().isBefore(now))
                && (remaining == null || remaining > 0);
        return new SignupItemView(item.getId(), item.getEventId(), item.getName(),
                item.getCoverUrl(), item.getDescription(),
                Boolean.TRUE.equals(item.getRequireRealname()),
                Boolean.TRUE.equals(item.getRequireMaterial()), item.getMaterialDesc(),
                quota, approved, remaining, item.getSignupStartTime(), item.getSignupEndTime(),
                item.getStatus(), signing, item.getSort(), item.getFormSchema());
    }

    private SignupRecordView toRecordView(SignupRecord record, boolean withDetail) {
        SignupItem item = record.getSignupItemId() == null
                ? null : signupItemMapper.selectById(record.getSignupItemId());
        Event event = record.getEventId() == null ? null : eventMapper.selectById(record.getEventId());
        int returnCount = record.getReturnCount() == null ? 0 : record.getReturnCount();
        boolean canResubmit = SignupRecord.STATUS_RETURNED.equals(record.getStatus())
                && returnCount < maxResubmit();
        List<SignupRecordView.MaterialView> materials = withDetail
                ? listMaterials(record.getId()) : List.of();
        return new SignupRecordView(record.getId(), record.getSignupNo(),
                record.getSignupItemId(), item == null ? null : item.getName(),
                record.getEventId(), event == null ? null : event.getTitle(),
                event == null ? null : event.getCoverUrl(), record.getCreatedAt(),
                record.getStatus(), statusText(record.getStatus()),
                // 审核意见只在退回 / 未通过时展示（BR-SIG-007）
                (SignupRecord.STATUS_RETURNED.equals(record.getStatus())
                        || SignupRecord.STATUS_REJECTED.equals(record.getStatus()))
                        ? record.getAuditOpinion() : null,
                record.getAuditTime(), returnCount, canResubmit,
                Boolean.TRUE.equals(record.getCheckedIn()), record.getCheckinTime(),
                record.getRealnameMask(), record.getNotifyStatus(),
                withDetail ? record.getFormData() : null,
                withDetail && item != null ? item.getFormSchema() : null,
                materials);
    }

    private List<SignupRecordView.MaterialView> listMaterials(Long signupRecordId) {
        return signupMaterialMapper.selectList(new LambdaQueryWrapper<SignupMaterial>()
                        .eq(SignupMaterial::getSignupRecordId, signupRecordId)
                        .orderByAsc(SignupMaterial::getSort)
                        .orderByAsc(SignupMaterial::getId))
                .stream()
                .map(m -> new SignupRecordView.MaterialView(m.getId(), m.getMaterialType(),
                        m.getMaterialName(), m.getFileName(), m.getFileSize(), m.getFileType()))
                .toList();
    }

    private long count(Long userId, String status) {
        LambdaQueryWrapper<SignupRecord> wrapper = new LambdaQueryWrapper<SignupRecord>()
                .eq(SignupRecord::getUserId, userId);
        if (status != null) {
            wrapper.eq(SignupRecord::getStatus, status);
        }
        Long count = signupRecordMapper.selectCount(wrapper);
        return count == null ? 0L : count;
    }

    private long countCheckedIn(Long userId) {
        Long count = signupRecordMapper.selectCount(new LambdaQueryWrapper<SignupRecord>()
                .eq(SignupRecord::getUserId, userId)
                .eq(SignupRecord::getCheckedIn, true));
        return count == null ? 0L : count;
    }

    private String generateSignupNo() {
        String date = LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd"));
        return SIGNUP_NO_PREFIX + date
                + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
    }
}