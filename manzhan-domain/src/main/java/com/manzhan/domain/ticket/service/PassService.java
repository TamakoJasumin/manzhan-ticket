package com.manzhan.domain.ticket.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.config.CommonProperties;
import com.manzhan.common.core.PageQuery;
import com.manzhan.domain.crypto.SensitiveCrypto;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.mapper.EventMapper;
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
 * <p><b>★ 三条最易写错的口径</b>：
 * <ol>
 *   <li><b>{@code pass.type} 八值</b>，八类持证人<b>一律免门票</b>（BR-PASS-009）；
 *       2026-10-20 起类型语义 = <b>现场通道</b>（STAFF 含执勤志愿者，VOLUNTEER 专指老志愿者观众入场）；</li>
 *   <li><b>{@code pass_apply.pass_type} 只受理 1 值</b>（{@code VOLUNTEER}）——
 *       COSER / 摄影师改由报名审核直发、执勤志愿者签到发 STAFF，都不再产生申请单
 *       （BR-PASS-012）。校验用 {@link PassApply#applyableType(String)}，
 *       它与 {@link Pass#ALL_TYPES} 是<b>不同集合</b>；</li>
 *   <li><b>{@code pass.status} 独立三值</b>（UNUSED / EXPIRED / VOIDED），
 *       <b>不复用</b> {@code ticket.status} 六值，<b>无 USED</b>（核验只认身份不改状态）、
 *       <b>无 TRANSFERRING/TRANSFERRED</b>（通行证不可转让，BR-PASS-010）。</li>
 * </ol>
 *
 * <p><b>写入边界</b>：本类<b>不 INSERT {@code pass}</b> —— 凭证由
 * {@code PassIssueService}（报名/签到联动）与 {@code PassApplyAdminService}（申证审核）发放；
 * 本类只写 {@code pass_apply}（{@code audit_status = PENDING}）。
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

    private final PassMapper passMapper;
    private final PassApplyMapper passApplyMapper;
    private final EventMapper eventMapper;
    private final RealnameUserService realnameUserService;
    private final QrTokenService qrTokenService;
    private final CommonProperties properties;
    private final VolunteerProfileService volunteerProfileService;

    public PassService(PassMapper passMapper,
                       PassApplyMapper passApplyMapper,
                       EventMapper eventMapper,
                       RealnameUserService realnameUserService,
                       QrTokenService qrTokenService,
                       CommonProperties properties,
                       VolunteerProfileService volunteerProfileService) {
        this.passMapper = passMapper;
        this.passApplyMapper = passApplyMapper;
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
        // 1. 类型守卫（2026-10-20 起 C 端只能申请 VOLUNTEER）
        //
        //    历史：这里曾是三值白名单（COSER_FREE / OFFICIAL_PHOTOGRAPHER / VOLUNTEER），
        //    并配了「STAFF 需主办方发放」的 40905 分支。COSER 与摄影师的资质审核
        //    已前移到「报名项审核」，通过即发证（BR-PASS-012）；再留着这两个申请入口
        //    等于给「绕过报名直接拿证」留后门，故收窄为单值。
        //
        //    调用方只剩 VolunteerController（固定传 VOLUNTEER）。C 端自助申请端点
        //    已随 PassController 的写接口一并删除。
        String passType = command.passType();
        if (!PassApply.applyableType(passType)) {
            throw new BizException(CTicketErrorCode.PASS_TYPE_INVALID);
        }
        // 1.5 志愿者申证守卫（BR-VOL-006，2026-10-20 重写）
        //
        //     VOLUNTEER 证的新语义：只发给「够资深（SENIOR）+ 本届不执勤」、
        //     想以**观众身份**入场的志愿者。志愿者招募报名本身不再产生证
        //     （执勤者签到成功后走 STAFF 通道，见 PassIssueService），
        //     所以「有档案」不再是唯一门槛，下面三条缺一不可。
        if (PassApply.PASS_TYPE_VOLUNTEER.equals(passType)) {
            VolunteerProfile volunteerProfile = volunteerProfileService.findByUserId(userId);
            // 守卫 ①：须有在册档案（C 端不自动建档，无档案说明从未服务过）
            if (volunteerProfile == null) {
                throw new BizException(VolunteerErrorCode.APPLY_NEED_PROFILE);
            }
            if (!VolunteerProfile.isActive(volunteerProfile)) {
                throw new BizException(VolunteerErrorCode.PROFILE_BLACKLISTED);
            }
            // 守卫 ②：等级须为 SENIOR（累计有效出勤 ≥ volunteer.elite_threshold）
            if (!VolunteerProfile.LEVEL_SENIOR.equals(
                    volunteerProfileService.level(volunteerProfile))) {
                throw new BizException(VolunteerErrorCode.NOT_SENIOR);
            }
            // 守卫 ③：本届已在执勤名单 → 应凭签到发放的 STAFF 证走 staff 通道，
            //          不能再领一张观众证（否则同一届会出现两种身份）
            if (volunteerProfileService.isOnDutyInEvent(userId, command.eventId())) {
                throw new BizException(VolunteerErrorCode.ON_DUTY_THIS_EVENT);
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
        //
        //    ★ 2026-10-20：C 端独立的重提端点（API-C-110）已删除，所以这里必须
        //    把「退回后重提」合并进来，否则运营退回一次，用户就再也申不了
        //    （RETURNED 属非终态会阻断新申请，而前端又没有第二个入口）。
        //
        //    现在的语义：档案页点「申证」= 新建（无记录）或**复用退回单重提**。
        //    复用而不是新建，是为了让管理端的申证列表不出现同一届多条废单。
        PassApply last = passApplyMapper.selectOne(new LambdaQueryWrapper<PassApply>()
                .eq(PassApply::getUserId, userId)
                .eq(PassApply::getEventId, command.eventId())
                .eq(PassApply::getPassType, passType)
                .in(PassApply::getAuditStatus, PassApply.NON_FINAL_AUDIT_STATUSES)
                .orderByDesc(PassApply::getCreatedAt)
                .orderByDesc(PassApply::getId)
                .last("LIMIT 1"));
        if (last != null) {
            if (!PassApply.AUDIT_RETURNED.equals(last.getAuditStatus())) {
                // PENDING：重复点击 / 弱网重试，直接拒绝（已有幂等键在网关层兜底）
                throw new BizException(CTicketErrorCode.PASS_DUPLICATE_APPLY);
            }
            int used = last.getReturnCount() == null ? 0 : last.getReturnCount();
            int max = maxResubmit();
            if (used >= max) {
                throw new BizException(CTicketErrorCode.PASS_RESUBMIT_LIMIT_EXCEEDED, max);
            }
            last.setAuditStatus(PassApply.AUDIT_PENDING);
            last.setReturnCount(used + 1);
            // 清空上一轮的结论，避免前端同时显示「已退回：xxx」与「审核中」
            last.setAuditOpinion(null);
            last.setAuditTime(null);
            last.setAuditorId(null);
            last.setAuditorName(null);
            if (command.formData() != null) {
                last.setFormData(command.formData());
            }
            last.setUpdatedBy(userId);
            passApplyMapper.updateById(last);
            return toApplyListItem(last);
        }

        // 6. 落库（PENDING）
        //
        //    ⚠️ 2026-10-20：原来这里有一条「材料校验（按类型）」——COSER 需 PHOTO、
        //    摄影师需 PORTFOLIO。收窄为仅 VOLUNTEER 后该分支不可达（志愿者无材料要求），
        //    已随 validateMaterials / hasMaterial 一并删除。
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
     *
     * <p>⚠️ <b>UNUSED 的文案是「有效」不是「待使用」</b>（2026-10-20 口径修正）：
     * 通行证是<b>资格凭证</b>而非可消耗票据 —— 不存在票券那种「用一次即消耗」的动作，
     * UNUSED 永远不会变成「已使用」。「待使用」是 ticket 六值里的词，
     * 搬到通行证上会让用户以为「有个使用次数在等着被扣」。
     */
    public static String statusText(String status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case Pass.STATUS_UNUSED -> "有效";
            case Pass.STATUS_EXPIRED -> "已失效";
            case Pass.STATUS_VOIDED -> "已作废";
            default -> status;
        };
    }

    /**
     * 通行证来源中文名（V7 新增，三值）。
     *
     * <p>颜色不是业务语义，所以文案刻意用「谁发的」而不是「什么状态」：
     * 运营在发放记录页看到「报名发放」就知道这张证没经过申证审核。
     */
    public static String sourceText(String source) {
        if (source == null) {
            return null;
        }
        return switch (source) {
            case Pass.SOURCE_APPLY -> "用户申证";
            case Pass.SOURCE_SIGNUP -> "报名发放";
            case Pass.SOURCE_ADMIN -> "主办方直发";
            default -> source;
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
                // 2026-10-20：志愿者申证无材料要求，列表恒为空。
                // 历史 COSER 申请单的材料仍在 signup_material，管理端详情接口照旧可读。
                List.of());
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

    /** 供核销端复用：生成通行证二维码（管理端发放 / 报名发证 / 打印实体证时调用）。 */
    public String signPassQrToken(String passNo, int qrVersion, LocalDateTime validEnd) {
        long expireEpoch = validEnd == null ? 0L : validEnd.atZone(ZONE).toEpochSecond();
        return qrTokenService.signPass(passNo, qrVersion, expireEpoch);
    }
}