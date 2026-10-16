package com.manzhan.domain.ticket.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.ticket.entity.VerifyRecord;
import com.manzhan.domain.ticket.entity.VerifyRevokeApply;
import com.manzhan.domain.ticket.error.TicketErrorCode;
import com.manzhan.domain.ticket.mapper.VerifyRevokeApplyMapper;
import com.manzhan.domain.ticket.model.VerifyRevokeApplyItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 核销撤销申请领域服务（核销员发起，超管/运营审批）。
 *
 * <p><b>解决什么问题</b>：BR-VER-011 规定核销员（VERIFIER）<b>不持有</b>
 * {@code adm:verify:revoke}（撤销仅 SUPER_ADMIN / OPERATOR）。但现场误扫
 * （扫错码、重复扫）必须当场可处理，否则核销员只能干等。本服务提供
 * 「A + 轻量申请通道」：核销员发起 → 超管/运营审批 → 复用
 * {@link VerifyService#revoke} 执行撤销。
 *
 * <p><b>★ approve 复用而非重写</b>：审批通过时在同一事务内调用
 * {@link VerifyService#revoke}。该校验链（40506 记录已撤销 / 40507 窗口 720 分钟 /
 * 40508 票已失效作废 / 转让中）、Redisson 同票锁、{@code used_count} 回退、
 * USED→UNUSED 回滚<b>全部原样生效</b>，零重复实现。
 *
 * <p><b>★ 事务边界</b>：{@link #approve} 标 {@code @Transactional}，
 * 因此 {@link VerifyService#revoke} 的 {@code @Transactional}（默认
 * REQUIRED）会<b>加入本事务</b>而非新起一个 —— 撤销与申请状态更新要么
 * 全成要么全败。这正是「审批通过但撤销没执行」这种半成状态被杜绝的原因。
 *
 * <p><b>★ 三态而非四态</b>：{@link VerifyRevokeApply#AUDIT_PENDING} /
 * {@link VerifyRevokeApply#AUDIT_APPROVED} / {@link VerifyRevokeApply#AUDIT_REJECTED}。
 * 刻意无 {@code RETURNED} —— 撤销申请无「退回重提」语义，驳回后重新发起即可。
 *
 * <p><b>★ 无数据库唯一索引</b>：表只有 {@code uk_vra_apply_no}（单号）。
 * 「同一核销记录仅一条 PENDING」由 {@link #requireNoPendingApply} 在事务内查重保证 ——
 * 若照抄 {@code pass_apply} 的 {@code uk_pass_apply}，反复申请会撞唯一键。
 *
 * <p>不读 SecurityContextHolder：applicantId / auditorId 由 Controller 传入。
 */
@Service
public class VerifyRevokeApplyService {

    private static final Logger log = LoggerFactory.getLogger(VerifyRevokeApplyService.class);

    /** 申请单号前缀：VR（Verify Revoke） */
    private static final String APPLY_NO_PREFIX = "VR";

    /** 申请单号日期格式 */
    private static final DateTimeFormatter APPLY_NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    /** 统一时区（与 VerifyService 一致） */
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final VerifyRevokeApplyMapper applyMapper;
    private final VerifyService verifyService;

    public VerifyRevokeApplyService(VerifyRevokeApplyMapper applyMapper,
                                     VerifyService verifyService) {
        this.applyMapper = applyMapper;
        this.verifyService = verifyService;
    }

    // ==================== 发起 ====================

    /**
     * 核销员发起撤销申请。
     *
     * <p>前置校验：核销记录存在 → <b>该记录无 PENDING 申请</b>（事务内查重）。
     * 不在此处校验撤销窗口 —— 那由审批通过时 {@link VerifyService#revoke} 负责；
     * 若此时已超窗口，申请照样能提，审批时才会被 40507 拒。
     *
     * @param applicantId   核销员 admin_user.id
     * @param applicantName 核销员姓名（快照）
     * @param recordId      目标核销记录 verify_record.id
     * @param reason        申请原因（必填）
     * @param applyIp       发起 IP
     * @return 新建的申请（PENDING）
     */
    @Transactional(rollbackFor = Exception.class)
    public VerifyRevokeApplyItem apply(Long applicantId, String applicantName, Long recordId,
                                   String reason, String applyIp) {
        if (reason == null || reason.isBlank()) {
            throw new BizException(TicketErrorCode.REVOKE_REASON_REQUIRED);
        }
        if (recordId == null) {
            throw new BizException(TicketErrorCode.CODE_INVALID);
        }
        VerifyRecord record = verifyService.requireRecord(recordId);
        requireNoPendingApply(recordId);

        VerifyRevokeApply apply = new VerifyRevokeApply();
        apply.setApplyNo(generateApplyNo());
        apply.setVerifyRecordId(record.getId());
        apply.setTicketNo(record.getTicketNo());
        apply.setTicketId(record.getTicketId());
        apply.setEventId(record.getEventId());
        apply.setSessionId(record.getSessionId());
        apply.setApplicantId(applicantId);
        apply.setApplicantName(applicantName);
        apply.setReason(reason.trim());
        apply.setApplyIp(applyIp);
        apply.setAuditStatus(VerifyRevokeApply.AUDIT_PENDING);
        apply.setCreatedBy(applicantId);
        applyMapper.insert(apply);
        log.info("核销撤销申请已发起：applyNo={}, recordId={}, ticketNo={}, applicantId={}",
                apply.getApplyNo(), recordId, record.getTicketNo(), applicantId);
        return VerifyRevokeApplyItem.from(apply);
    }

    // ==================== 审批 ====================

    /**
     * 批准撤销申请 —— <b>同事务内复用 {@link VerifyService#revoke} 执行撤销</b>。
     *
     * <p>{@code VerifyService.revoke} 可能抛出的业务异常（40506 / 40507 / 40508 /
     * 40505）会直接冒泡给前端 —— 这是有意的：审批人应当立刻知道「为什么批不了」，
     * 而不是申请变成 APPROVED 而票实际没撤。
     *
     * @param auditorId   审批人 admin_user.id（须持 adm:verify:revoke）
     * @param auditorName 审批人姓名（快照）
     * @param applyId     申请 id
     * @param opinion     审核意见（可空）
     * @param auditIp     审批 IP
     * @return 更新后的申请（APPROVED，revokeTime 已回填）
     */
    @Transactional(rollbackFor = Exception.class)
    public VerifyRevokeApplyItem approve(Long auditorId, String auditorName, Long applyId,
                                     String opinion, String auditIp) {
        VerifyRevokeApply apply = requireApply(applyId);
        requirePending(apply);

        // 撤销执行：校验链 + Redisson 锁 + used_count 回退 + 状态回滚全部复用
        VerifyRecord record = verifyService.revoke(
                auditorId, auditorName, apply.getVerifyRecordId(),
                "撤销申请[" + apply.getApplyNo() + "]：" + apply.getReason(),
                auditIp);

        apply.setAuditStatus(VerifyRevokeApply.AUDIT_APPROVED);
        apply.setAuditorId(auditorId);
        apply.setAuditorName(auditorName);
        apply.setAuditTime(LocalDateTime.now());
        apply.setAuditOpinion(opinion == null || opinion.isBlank() ? null : opinion.trim());
        apply.setRevokeTime(LocalDateTime.now());
        apply.setUpdatedBy(auditorId);
        if (applyMapper.updateById(apply) == 0) {
            throw new BizException(com.manzhan.common.error.CommonErrorCode.CONCURRENT_CONFLICT);
        }
        log.info("核销撤销申请已批准并执行撤销：applyNo={}, recordId={}, ticketNo={}, auditorId={}",
                apply.getApplyNo(), apply.getVerifyRecordId(), record.getTicketNo(), auditorId);
        return VerifyRevokeApplyItem.from(apply);
    }

    /**
     * 驳回撤销申请（{@code opinion} 必填 —— 核销员需要知道为什么被拒）。
     */
    @Transactional(rollbackFor = Exception.class)
    public VerifyRevokeApplyItem reject(Long auditorId, String auditorName, Long applyId,
                                    String opinion, String auditIp) {
        if (opinion == null || opinion.isBlank()) {
            throw new BizException(TicketErrorCode.REVOKE_APPLY_OPINION_REQUIRED);
        }
        VerifyRevokeApply apply = requireApply(applyId);
        requirePending(apply);

        apply.setAuditStatus(VerifyRevokeApply.AUDIT_REJECTED);
        apply.setAuditorId(auditorId);
        apply.setAuditorName(auditorName);
        apply.setAuditTime(LocalDateTime.now());
        apply.setAuditOpinion(opinion.trim());
        apply.setUpdatedBy(auditorId);
        if (applyMapper.updateById(apply) == 0) {
            throw new BizException(com.manzhan.common.error.CommonErrorCode.CONCURRENT_CONFLICT);
        }
        log.info("核销撤销申请已驳回：applyNo={}, recordId={}, auditorId={}",
                apply.getApplyNo(), apply.getVerifyRecordId(), auditorId);
        return VerifyRevokeApplyItem.from(apply);
    }

    // ==================== 查询 ====================

    /**
     * 撤销申请分页。
     *
     * <p><b>数据可见性</b>：{@code viewAll} 为 {@code false} 时<b>强制</b>
     * {@code applicantId = 当前登录人}，忽略入参 {@code applicantId}。
     * 与 VER-03 的 {@code verifyAdminId} 同构 —— 前端过滤挡不住直调接口，
     * 必须后端收敛。
     *
     * @param viewAll 调用方是否持有 {@code adm:verify:view:all}
     */
    public Page<VerifyRevokeApplyItem> pageApplies(Long eventId, String auditStatus,
                                               Long applicantId, boolean viewAll, PageQuery query) {
        LambdaQueryWrapper<VerifyRevokeApply> wrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            wrapper.eq(VerifyRevokeApply::getEventId, eventId);
        }
        if (auditStatus != null && !auditStatus.isBlank()) {
            wrapper.eq(VerifyRevokeApply::getAuditStatus, auditStatus.trim());
        }
        // 无 view:all ⇒ 只能看自己发起的
        if (!viewAll) {
            wrapper.eq(VerifyRevokeApply::getApplicantId, applicantId);
        } else if (applicantId != null) {
            wrapper.eq(VerifyRevokeApply::getApplicantId, applicantId);
        }
        wrapper.orderByDesc(VerifyRevokeApply::getCreatedAt).orderByDesc(VerifyRevokeApply::getId);
        Page<VerifyRevokeApply> page = applyMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
        Page<VerifyRevokeApplyItem> result = new Page<>(page.getCurrent(), page.getSize(),
                page.getTotal());
        result.setRecords(page.getRecords().stream()
                .map(VerifyRevokeApplyItem::from).toList());
        return result;
    }

    /** 撤销申请详情。 */
    public VerifyRevokeApplyItem detail(Long applyId) {
        return VerifyRevokeApplyItem.from(requireApply(applyId));
    }

    // ==================== 内部 ====================

    /**
     * 同一核销记录不得已有 PENDING 申请（事务内查重，替代唯一索引）。
     *
     * <p>为什么不用数据库唯一键：见类注释。此处依赖
     * {@code @Transactional} 的读已提交隔离 —— 两个并发的 apply 事务中，
     * 后提交者能看到先提交者的 PENDING 行从而被拒。
     */
    private void requireNoPendingApply(Long recordId) {
        Long pending = applyMapper.selectCount(new LambdaQueryWrapper<VerifyRevokeApply>()
                .eq(VerifyRevokeApply::getVerifyRecordId, recordId)
                .eq(VerifyRevokeApply::getAuditStatus, VerifyRevokeApply.AUDIT_PENDING));
        if (pending != null && pending > 0) {
            throw new BizException(TicketErrorCode.REVOKE_APPLY_EXISTS);
        }
    }

    private VerifyRevokeApply requireApply(Long applyId) {
        VerifyRevokeApply apply = applyId == null ? null : applyMapper.selectById(applyId);
        if (apply == null) {
            throw new BizException(TicketErrorCode.REVOKE_APPLY_NOT_FOUND);
        }
        return apply;
    }

    private void requirePending(VerifyRevokeApply apply) {
        if (!VerifyRevokeApply.AUDIT_PENDING.equals(apply.getAuditStatus())) {
            throw new BizException(TicketErrorCode.REVOKE_APPLY_STATUS_NOT_ALLOWED);
        }
    }

    /** 申请单号：VR + yyyyMMdd + 10 位随机大写十六进制（与 SG/P 同风格，uk 兜底）。 */
    private String generateApplyNo() {
        return APPLY_NO_PREFIX + LocalDateTime.now(ZONE).format(APPLY_NO_DATE)
                + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
    }

    /** 供 Controller 装配 VO 用：今日已发起/已批准计数（本申请人的）。 */
    public Map<String, Object> mySummary(Long applicantId) {
        LocalDate today = LocalDate.now(ZONE);
        LocalDateTime dayStart = today.atStartOfDay();
        LocalDateTime dayEnd = dayStart.plusDays(1);
        Long submitted = applyMapper.selectCount(new LambdaQueryWrapper<VerifyRevokeApply>()
                .eq(VerifyRevokeApply::getApplicantId, applicantId)
                .ge(VerifyRevokeApply::getCreatedAt, dayStart)
                .lt(VerifyRevokeApply::getCreatedAt, dayEnd));
        Long pending = applyMapper.selectCount(new LambdaQueryWrapper<VerifyRevokeApply>()
                .eq(VerifyRevokeApply::getApplicantId, applicantId)
                .eq(VerifyRevokeApply::getAuditStatus, VerifyRevokeApply.AUDIT_PENDING));
        return Map.of("todayApplied", submitted == null ? 0L : submitted,
                "pendingCount", pending == null ? 0L : pending);
    }
}
