package com.manzhan.domain.field.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.constant.GlobalConstants;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.field.entity.FieldEvent;
import com.manzhan.domain.field.entity.FieldEventLog;
import com.manzhan.domain.field.error.FieldEventErrorCode;
import com.manzhan.domain.field.mapper.FieldEventLogMapper;
import com.manzhan.domain.field.mapper.FieldEventMapper;
import com.manzhan.domain.admin.entity.AdminUser;
import com.manzhan.domain.admin.mapper.AdminUserMapper;
import com.manzhan.domain.field.model.FieldEventItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 现场事件工单（V2 · B1）。
 *
 * <h3>三条不变量</h3>
 * <ol>
 *   <li><b>状态只能沿 {@link #TRANSITIONS} 走</b>，非法流转一律 41402；
 *       并发用 {@code version} 乐观锁兜底（两个人同时认领，后者拿到 0 行更新 → 41402）。</li>
 *   <li><b>每一次状态变化都落一条 {@code field_event_log}</b>，且日志与主表同事务 ——
 *       轨迹缺失的工单在现场等于「没法复盘」，比不出这个功能更糟。</li>
 *   <li><b>弱网重复提交不产生第二张单</b>：创建按 {@code uk_field_event_idem
 *       (reporter_admin_id, client_request_id)} 去重，**冲突时返回已存在的那条**，
 *       不抛 409 —— 客户端要的是「我的单在哪」，不是「你刚才重试了」。</li>
 * </ol>
 *
 * <h3>为什么核销员的可见范围在 Service 里强制</h3>
 * 需求 §2 明确核销员「不可查看全馆经营数据、只能看被指派的任务」。前端隐藏只是体验，
 * 真正的边界必须在查询条件上 —— 所以 {@link #page} / {@link #detail} 都要求调用方
 * 显式传 {@code canSeeAll}，签名里不给「忘了传」的机会。
 */
@Service
public class FieldEventService {

    private static final Logger log = LoggerFactory.getLogger(FieldEventService.class);

    private static final ZoneId ZONE = ZoneId.of(GlobalConstants.ZONE_ASIA_SHANGHAI);
    private static final DateTimeFormatter NO_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");
    /** 工单号完整长度上限（表里是 VARCHAR(32)） */
    private static final int EVENT_NO_RETRY = 3;

    /**
     * 合法流转表：{@code 目标状态 → 允许的来源状态}。
     *
     * <p>写成「目标 → 来源」而不是「来源 → 目标」，是为了让每个动作的实现只查一处：
     * 「我要把它变成 CLAIMED，现在允许从哪些状态来」。
     */
    private static final Map<String, List<String>> TRANSITIONS = Map.of(
            FieldEvent.STATUS_CLAIMED, List.of(FieldEvent.STATUS_PENDING),
            FieldEvent.STATUS_HANDLING, List.of(FieldEvent.STATUS_CLAIMED, FieldEvent.STATUS_HANDLING),
            FieldEvent.STATUS_PENDING_CONFIRM, List.of(FieldEvent.STATUS_CLAIMED, FieldEvent.STATUS_HANDLING),
            FieldEvent.STATUS_RESOLVED, List.of(FieldEvent.STATUS_PENDING_CONFIRM));

    private final FieldEventMapper eventMapper;
    private final FieldEventLogMapper logMapper;
    /**
     * 只读投影：指派下拉要列「在场的人」。
     *
     * <p>为什么不复用 {@code /system/admins}：那个接口要 {@code adm:system:admin:list}
     * （只有超管有），而现场负责人（OPERATOR）必须能指派。为一个下拉框去放开账号管理
     * 权限是最糟的解法，所以这里只读 {@code username/nickname/realName} 三个字段，
     * 不碰密码与状态机（查询条件已限制 {@code status = ENABLED}）。
     */
    private final AdminUserMapper adminUserMapper;

    /** P1 响应时限（分钟）。默认 5；设 0 或负数表示「未配置」，此时不判超时。 */
    private final int p1TimeoutMinutes;
    /** P2 / P3 默认不配置 —— 未配置就只显示创建时长，不承诺 SLA（FEASIBILITY §6 第 6 条）。 */
    private final Integer p2TimeoutMinutes;
    private final Integer p3TimeoutMinutes;

    public FieldEventService(FieldEventMapper eventMapper,
                             FieldEventLogMapper logMapper,
                             AdminUserMapper adminUserMapper,
                             @Value("${manzhan.field.p1-timeout-minutes:5}") int p1TimeoutMinutes,
                             @Value("${manzhan.field.p2-timeout-minutes:0}") int p2TimeoutMinutes,
                             @Value("${manzhan.field.p3-timeout-minutes:0}") int p3TimeoutMinutes) {
        this.eventMapper = eventMapper;
        this.logMapper = logMapper;
        this.adminUserMapper = adminUserMapper;
        this.p1TimeoutMinutes = p1TimeoutMinutes;
        this.p2TimeoutMinutes = p2TimeoutMinutes > 0 ? p2TimeoutMinutes : null;
        this.p3TimeoutMinutes = p3TimeoutMinutes > 0 ? p3TimeoutMinutes : null;
    }

    // ==================== 查询 ====================

    /**
     * 分页查询。
     *
     * @param canSeeAll 是否持有 {@code adm:field:event:assign}（能看到全部事件）。
     *                  为 {@code false} 时**强制**只返回「我发起的」或「指派给我的」，
     *                  {@code reporterId}/{@code assigneeId} 传什么都不生效
     */
    public Page<FieldEventItem> page(Long eventId, String status, String severity, String type,
                                     Boolean mineOnly, Boolean overdueOnly,
                                     Long selfAdminId, boolean canSeeAll,
                                     PageQuery query) {
        com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FieldEvent> w =
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<>();
        if (eventId != null) {
            w.eq(FieldEvent::getEventId, eventId);
        }
        if (status != null && !status.isBlank()) {
            // 支持逗号分隔的多状态（「处理中」页签 = CLAIMED,HANDLING），
            // 用 in 而不是让前端发两次请求 —— 分页 + 两次请求拼不出正确的总数
            String[] parts = status.split(",");
            if (parts.length == 1) {
                w.eq(FieldEvent::getStatus, parts[0].trim());
            } else {
                List<String> list = new ArrayList<>(parts.length);
                for (String part : parts) {
                    if (!part.isBlank()) {
                        list.add(part.trim());
                    }
                }
                w.in(FieldEvent::getStatus, list);
            }
        }
        if (Boolean.TRUE.equals(overdueOnly)) {
            // 只有配置了时限的级别才可能「超时」；当前只有 P1 配了（application.yml）
            if (p1TimeoutMinutes <= 0) {
                // 未配置时限：返回空页而不是全量 —— 「超时」页签在没有任何时限时应当是空的
                return Page.of(query.normalizedPageNum(), query.normalizedPageSize(), 0L);
            }
            w.eq(FieldEvent::getSeverity, FieldEvent.SEVERITY_P1)
                    .notIn(FieldEvent::getStatus, FieldEvent.TERMINAL_STATUSES)
                    .le(FieldEvent::getCreatedAt,
                            LocalDateTime.now(ZONE).minusMinutes(p1TimeoutMinutes));
        }
        if (severity != null && !severity.isBlank()) {
            w.eq(FieldEvent::getSeverity, severity);
        }
        if (type != null && !type.isBlank()) {
            w.eq(FieldEvent::getType, type);
        }
        if (!canSeeAll) {
            // 核销员：只能看与自己相关的（发起或负责）
            w.and(x -> x.eq(FieldEvent::getReporterAdminId, selfAdminId)
                    .or().eq(FieldEvent::getAssigneeAdminId, selfAdminId));
        } else if (Boolean.TRUE.equals(mineOnly)) {
            w.and(x -> x.eq(FieldEvent::getReporterAdminId, selfAdminId)
                    .or().eq(FieldEvent::getAssigneeAdminId, selfAdminId));
        }
        // 未解决优先 + P1 优先 + 新的在前：现场最需要的是「还有什么没处理」，
        // 已完成的历史单排在后面（纯按时间倒序会让一屏全是刚才关掉的咨询单）
        w.last("ORDER BY FIELD(status, 'PENDING','CLAIMED','HANDLING','PENDING_CONFIRM','RESOLVED','CLOSED'),"
                + " FIELD(severity, 'P1','P2','P3'), created_at DESC, id DESC");

        Page<FieldEvent> page = eventMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), w);
        List<FieldEventItem> items = new ArrayList<>(page.getRecords().size());
        for (FieldEvent e : page.getRecords()) {
            items.add(FieldEventItem.of(e, null, slaOf(e.getSeverity())));
        }
        Page<FieldEventItem> result = Page.of(page.getCurrent(), page.getSize(), page.getTotal());
        result.setRecords(items);
        return result;
    }

    /**
     * 详情（含轨迹）。
     *
     * @throws BizException 41406 当无全量权限且与当前人无关 —— 不返回「存在但无权」
     */
    public FieldEventItem detail(Long id, Long selfAdminId, boolean canSeeAll) {
        FieldEvent e = require(id);
        if (!canSeeAll && !relatedTo(e, selfAdminId)) {
            throw new BizException(FieldEventErrorCode.NO_ACCESS);
        }
        return FieldEventItem.of(e, logsOf(id), slaOf(e.getSeverity()));
    }

    /**
     * 首屏 / 待办用的计数。
     *
     * <p>返回 {@code null} 语义：**无权时调用方整块不渲染**（与 DASH-07 的
     * 「无权 → null 不是 0」同一条纪律）。本方法只服务有权限的调用方，
     * 权限裁剪在 Controller / MobileDashboardService 侧完成。
     */
    public Map<String, Object> summary(Long eventId, Long selfAdminId, boolean canSeeAll) {
        LocalDateTime now = LocalDateTime.now(ZONE);
        Map<String, Object> m = new HashMap<>();
        long pending = count(eventId, FieldEvent.STATUS_PENDING, selfAdminId, canSeeAll);
        long claimed = count(eventId, FieldEvent.STATUS_CLAIMED, selfAdminId, canSeeAll);
        long handling = count(eventId, FieldEvent.STATUS_HANDLING, selfAdminId, canSeeAll);
        long pendingConfirm = count(eventId, FieldEvent.STATUS_PENDING_CONFIRM, selfAdminId, canSeeAll);
        long open = pending + claimed + handling + pendingConfirm;
        m.put("openCount", open);
        m.put("unassignedCount", pending);
        m.put("handlingCount", claimed + handling);
        m.put("pendingConfirmCount", pendingConfirm);
        m.put("p1OpenCount", countOpenBySeverity(eventId, FieldEvent.SEVERITY_P1, selfAdminId, canSeeAll));
        m.put("overdueCount", p1TimeoutMinutes > 0
                ? countOverdueP1(eventId, now.minusMinutes(p1TimeoutMinutes), selfAdminId, canSeeAll)
                : null);
        return m;
    }

    /**
     * 可指派的管理员（启用状态）。
     *
     * <p>只返回展示所需的三列；**不返回手机号/邮箱**——现场指派不需要，多带一列就多一处泄露面。
     * 按昵称/姓名/账号排序，方便在手机上找。
     */
    public List<Map<String, Object>> listAssignees() {
        List<AdminUser> users = adminUserMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<AdminUser>()
                        .eq(AdminUser::getStatus, "ENABLED")
                        .select(AdminUser::getId, AdminUser::getUsername,
                                AdminUser::getNickname, AdminUser::getRealName)
                        .orderByAsc(AdminUser::getUsername));
        List<Map<String, Object>> list = new ArrayList<>(users.size());
        for (AdminUser u : users) {
            String display = u.getRealName() != null && !u.getRealName().isBlank()
                    ? u.getRealName()
                    : (u.getNickname() != null && !u.getNickname().isBlank()
                            ? u.getNickname() : u.getUsername());
            Map<String, Object> m = new HashMap<>();
            m.put("adminId", u.getId());
            m.put("username", u.getUsername());
            m.put("displayName", display);
            list.add(m);
        }
        return list;
    }

    // ==================== 写（状态机） ====================

    /** 创建工单的入参。 */
    public record CreateCommand(Long eventId, Long sessionId, Long areaId, String areaName,
                                String type, String severity, String title, String content,
                                String photoUrls, String source, String deviceId,
                                String clientRequestId) {
    }

    /**
     * 创建工单。
     *
     * <p>幂等：同一发起人 + 同一 {@code clientRequestId} → 返回已存在的那条（HTTP 200），
     * 不抛冲突。弱网下客户端连点 5 次只应看到 1 张单。
     */
    @Transactional(rollbackFor = Exception.class)
    public FieldEventItem create(Long operatorId, String operatorName, CreateCommand cmd) {
        if (cmd.type() == null || !FieldEvent.ALLOWED_TYPES.contains(cmd.type())) {
            throw new BizException(FieldEventErrorCode.TYPE_NOT_ALLOWED);
        }
        if (cmd.severity() != null && !FieldEvent.ALLOWED_SEVERITIES.contains(cmd.severity())) {
            throw new BizException(FieldEventErrorCode.SEVERITY_INVALID);
        }
        String severity = cmd.severity() == null ? FieldEvent.SEVERITY_P3 : cmd.severity();
        if (cmd.eventId() == null) {
            throw new BizException(com.manzhan.common.error.CommonErrorCode.PARAM_ERROR);
        }

        FieldEvent existing = findByIdem(operatorId, cmd.clientRequestId());
        if (existing != null) {
            log.info("现场事件重复提交，返回已存在工单：no={}", existing.getEventNo());
            return FieldEventItem.of(existing, logsOf(existing.getId()), slaOf(existing.getSeverity()));
        }

        FieldEvent e = new FieldEvent();
        e.setEventNo(nextEventNo());
        e.setEventId(cmd.eventId());
        e.setSessionId(cmd.sessionId());
        e.setAreaId(cmd.areaId());
        e.setAreaName(cmd.areaName());
        e.setType(cmd.type());
        e.setSeverity(severity);
        e.setTitle(cmd.title());
        e.setContent(cmd.content());
        e.setPhotoUrls(cmd.photoUrls());
        e.setStatus(FieldEvent.STATUS_PENDING);
        e.setReporterAdminId(operatorId);
        e.setReporterName(operatorName);
        e.setSource(cmd.source() == null ? FieldEvent.SOURCE_PHONE : cmd.source());
        e.setDeviceId(cmd.deviceId());
        e.setClientRequestId(cmd.clientRequestId());
        e.setEscalated(Boolean.FALSE);
        e.setCreatedBy(operatorId);
        e.setUpdatedBy(operatorId);
        try {
            eventMapper.insert(e);
        } catch (DuplicateKeyException ex) {
            // 并发重试撞幂等键：把已经落库的那条还给客户端
            FieldEvent dup = findByIdem(operatorId, cmd.clientRequestId());
            if (dup != null) {
                return FieldEventItem.of(dup, logsOf(dup.getId()), slaOf(dup.getSeverity()));
            }
            throw ex;
        }
        writeLog(e, FieldEventLog.ACTION_CREATE, null, FieldEvent.STATUS_PENDING,
                null, null, cmd.title(), operatorId, operatorName, cmd.clientRequestId());
        return FieldEventItem.of(e, logsOf(e.getId()), slaOf(e.getSeverity()));
    }

    /**
     * 认领（自己做负责人）：PENDING → CLAIMED。
     *
     * <p>已指派给别人但还没人处理时也允许「抢单」吗？<b>不允许</b>：
     * 那会让「指派」失去意义，现场两个人互相覆盖更糟。要换人请走转派。
     */
    @Transactional(rollbackFor = Exception.class)
    public FieldEventItem claim(Long id, Long operatorId, String operatorName, String clientRequestId) {
        FieldEvent e = require(id);
        if (operatorId.equals(e.getAssigneeAdminId())) {
            throw new BizException(FieldEventErrorCode.ALREADY_OWNER);
        }
        if (e.getAssigneeAdminId() != null) {
            throw new BizException(FieldEventErrorCode.STATUS_NOT_ALLOWED);
        }
        requireTransition(e, FieldEvent.STATUS_CLAIMED);
        String from = e.getStatus();

        e.setStatus(FieldEvent.STATUS_CLAIMED);
        e.setAssigneeAdminId(operatorId);
        e.setAssigneeName(operatorName);
        e.setAssignTime(LocalDateTime.now(ZONE));
        e.setUpdatedBy(operatorId);
        persist(e);

        writeLog(e, FieldEventLog.ACTION_CLAIM, from, FieldEvent.STATUS_CLAIMED,
                null, operatorId, "认领", operatorId, operatorName, clientRequestId);
        return FieldEventItem.of(e, logsOf(id), slaOf(e.getSeverity()));
    }

    /**
     * 指派 / 转派：把负责人换成别人。
     *
     * <p>目标状态统一是 CLAIMED —— 被指派的人<b>还没开始处理</b>，
     * 记成 HANDLING 会让「处理中」这个数虚高（管理者据此判断人力够不够，
     * 虚高会直接导致排班判断错误）。
     */
    @Transactional(rollbackFor = Exception.class)
    public FieldEventItem assign(Long id, Long operatorId, String operatorName,
                                 Long targetAdminId, String targetName, String reason,
                                 String clientRequestId) {
        FieldEvent e = require(id);
        assertNotTerminal(e);
        if (targetAdminId == null) {
            throw new BizException(com.manzhan.common.error.CommonErrorCode.PARAM_ERROR);
        }
        if (targetAdminId.equals(operatorId)) {
            throw new BizException(FieldEventErrorCode.ASSIGN_TO_SELF);
        }
        String action = e.getAssigneeAdminId() == null
                ? FieldEventLog.ACTION_ASSIGN : FieldEventLog.ACTION_TRANSFER;
        Long fromAssignee = e.getAssigneeAdminId();
        String fromName = e.getAssigneeName();
        String from = e.getStatus();

        e.setStatus(FieldEvent.STATUS_CLAIMED);
        e.setAssigneeAdminId(targetAdminId);
        e.setAssigneeName(targetName);
        e.setAssignTime(LocalDateTime.now(ZONE));
        e.setUpdatedBy(operatorId);
        persist(e);

        String text = (FieldEventLog.ACTION_TRANSFER.equals(action) ? "转派给 " : "指派给 ")
                + (targetName == null ? targetAdminId : targetName)
                + (fromName == null ? "" : "（原负责人 " + fromName + "）")
                + (reason == null || reason.isBlank() ? "" : "：" + reason);
        writeLog(e, action, from, FieldEvent.STATUS_CLAIMED,
                fromAssignee, targetAdminId, text, operatorId, operatorName, clientRequestId);
        return FieldEventItem.of(e, logsOf(id), slaOf(e.getSeverity()));
    }

    /**
     * 追加处理记录。CLAIMED → HANDLING（第一条记录即视为开始处理）。
     *
     * <p>非负责人也能记录（管理者巡场时补记），但会带「代记录」语义 ——
     * 由 Controller 决定是否放行（{@code adm:field:event:assign}）。
     */
    @Transactional(rollbackFor = Exception.class)
    public FieldEventItem handle(Long id, Long operatorId, String operatorName,
                                 String content, String clientRequestId) {
        FieldEvent e = require(id);
        assertNotTerminal(e);
        String from = e.getStatus();
        if (!FieldEvent.STATUS_HANDLING.equals(from)) {
            requireTransition(e, FieldEvent.STATUS_HANDLING);
            e.setStatus(FieldEvent.STATUS_HANDLING);
            e.setUpdatedBy(operatorId);
            persist(e);
        }
        writeLog(e, FieldEventLog.ACTION_HANDLE, from, e.getStatus(),
                e.getAssigneeAdminId(), e.getAssigneeAdminId(),
                content, operatorId, operatorName, clientRequestId);
        return FieldEventItem.of(e, logsOf(id), slaOf(e.getSeverity()));
    }

    /** 升级：只打标记，不跳状态。 */
    @Transactional(rollbackFor = Exception.class)
    public FieldEventItem escalate(Long id, Long operatorId, String operatorName, String reason) {
        FieldEvent e = require(id);
        assertNotTerminal(e);
        e.setEscalated(Boolean.TRUE);
        e.setEscalateTime(LocalDateTime.now(ZONE));
        e.setUpdatedBy(operatorId);
        persist(e);
        writeLog(e, FieldEventLog.ACTION_ESCALATE, e.getStatus(), e.getStatus(),
                e.getAssigneeAdminId(), e.getAssigneeAdminId(),
                reason, operatorId, operatorName, null);
        return FieldEventItem.of(e, logsOf(id), slaOf(e.getSeverity()));
    }

    /**
     * 标记解决：CLAIMED/HANDLING → PENDING_CONFIRM。
     *
     * <p>必须已有一条处理记录（41408）：一个「点一下就说解决了」的工单，
     * 事后既无法复盘也无法向主办方证明现场真的处理过。
     */
    @Transactional(rollbackFor = Exception.class)
    public FieldEventItem resolve(Long id, Long operatorId, String operatorName, String summary) {
        FieldEvent e = require(id);
        requireTransition(e, FieldEvent.STATUS_PENDING_CONFIRM);
        if (!hasHandleLog(id)) {
            throw new BizException(FieldEventErrorCode.HANDLE_REQUIRED);
        }
        String from = e.getStatus();
        e.setStatus(FieldEvent.STATUS_PENDING_CONFIRM);
        e.setResolveTime(LocalDateTime.now(ZONE));
        e.setUpdatedBy(operatorId);
        persist(e);
        writeLog(e, FieldEventLog.ACTION_RESOLVE, from, FieldEvent.STATUS_PENDING_CONFIRM,
                e.getAssigneeAdminId(), e.getAssigneeAdminId(),
                summary, operatorId, operatorName, null);
        return FieldEventItem.of(e, logsOf(id), slaOf(e.getSeverity()));
    }

    /** 发起人确认解决：PENDING_CONFIRM → RESOLVED。 */
    @Transactional(rollbackFor = Exception.class)
    public FieldEventItem confirm(Long id, Long operatorId, String operatorName) {
        FieldEvent e = require(id);
        requireTransition(e, FieldEvent.STATUS_RESOLVED);
        e.setStatus(FieldEvent.STATUS_RESOLVED);
        if (e.getResolveTime() == null) {
            e.setResolveTime(LocalDateTime.now(ZONE));
        }
        e.setUpdatedBy(operatorId);
        persist(e);
        writeLog(e, FieldEventLog.ACTION_CONFIRM, FieldEvent.STATUS_PENDING_CONFIRM,
                FieldEvent.STATUS_RESOLVED, e.getAssigneeAdminId(), e.getAssigneeAdminId(),
                null, operatorId, operatorName, null);
        return FieldEventItem.of(e, logsOf(id), slaOf(e.getSeverity()));
    }

    /** 关闭（非解决）：必须写原因。 */
    @Transactional(rollbackFor = Exception.class)
    public FieldEventItem close(Long id, Long operatorId, String operatorName, String reason) {
        FieldEvent e = require(id);
        assertNotTerminal(e);
        if (reason == null || reason.isBlank()) {
            throw new BizException(FieldEventErrorCode.CLOSE_REASON_REQUIRED);
        }
        String from = e.getStatus();
        e.setStatus(FieldEvent.STATUS_CLOSED);
        e.setCloseReason(reason);
        e.setResolveTime(LocalDateTime.now(ZONE));
        e.setUpdatedBy(operatorId);
        persist(e);
        writeLog(e, FieldEventLog.ACTION_CLOSE, from, FieldEvent.STATUS_CLOSED,
                e.getAssigneeAdminId(), e.getAssigneeAdminId(),
                reason, operatorId, operatorName, null);
        return FieldEventItem.of(e, logsOf(id), slaOf(e.getSeverity()));
    }

    // ==================== 内部 ====================

    /** 可对外暴露的 SLA 查询：未配置返回 {@code null}（前端显示「—」而不是 0）。 */
    public Integer slaOf(String severity) {
        Integer sla = switch (severity == null ? "" : severity) {
            case FieldEvent.SEVERITY_P1 -> p1TimeoutMinutes > 0 ? p1TimeoutMinutes : null;
            case FieldEvent.SEVERITY_P2 -> p2TimeoutMinutes;
            case FieldEvent.SEVERITY_P3 -> p3TimeoutMinutes;
            default -> null;
        };
        return sla;
    }

    private FieldEvent require(Long id) {
        FieldEvent e = eventMapper.selectById(id);
        if (e == null) {
            throw new BizException(FieldEventErrorCode.EVENT_NOT_FOUND);
        }
        return e;
    }

    private boolean relatedTo(FieldEvent e, Long adminId) {
        return adminId != null
                && (adminId.equals(e.getReporterAdminId()) || adminId.equals(e.getAssigneeAdminId()));
    }

    private void assertNotTerminal(FieldEvent e) {
        if (FieldEvent.TERMINAL_STATUSES.contains(e.getStatus())) {
            throw new BizException(FieldEventErrorCode.STATUS_NOT_ALLOWED);
        }
    }

    private void requireTransition(FieldEvent e, String target) {
        List<String> allowed = TRANSITIONS.getOrDefault(target, List.of());
        if (!allowed.contains(e.getStatus())) {
            throw new BizException(FieldEventErrorCode.STATUS_NOT_ALLOWED);
        }
    }

    /** 乐观锁更新；0 行 = 被别人抢先改了（两人同时认领）。 */
    private void persist(FieldEvent e) {
        int rows = eventMapper.updateById(e);
        if (rows == 0) {
            throw new BizException(FieldEventErrorCode.STATUS_NOT_ALLOWED);
        }
    }

    private void writeLog(FieldEvent e, String action, String from, String to,
                          Long fromAssignee, Long toAssignee, String content,
                          Long operatorId, String operatorName, String clientRequestId) {
        FieldEventLog item = new FieldEventLog();
        item.setFieldEventId(e.getId());
        item.setAction(action);
        item.setFromStatus(from);
        item.setToStatus(to);
        item.setFromAssigneeId(fromAssignee);
        item.setToAssigneeId(toAssignee);
        item.setContent(content);
        item.setOperatorAdminId(operatorId);
        item.setOperatorName(operatorName);
        item.setClientRequestId(clientRequestId);
        item.setCreatedAt(LocalDateTime.now(ZONE));
        try {
            logMapper.insert(item);
        } catch (DuplicateKeyException ex) {
            // 同一操作人同一幂等键重复回放：轨迹不重复记，主表状态已由上层写入
            log.debug("现场事件轨迹重复提交已忽略：eventId={} action={}", e.getId(), action);
        }
    }

    /** 轨迹（时间正序，现场回看按发生顺序读）。 */
    private List<FieldEventItem.LogItem> logsOf(Long eventId) {
        List<FieldEventLog> rows = logMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FieldEventLog>()
                        .eq(FieldEventLog::getFieldEventId, eventId)
                        .orderByAsc(FieldEventLog::getCreatedAt)
                        .orderByAsc(FieldEventLog::getId));
        List<FieldEventItem.LogItem> items = new ArrayList<>(rows.size());
        for (FieldEventLog r : rows) {
            items.add(new FieldEventItem.LogItem(r.getId(), r.getAction(), r.getFromStatus(),
                    r.getToStatus(), r.getFromAssigneeId(), r.getToAssigneeId(), r.getContent(),
                    r.getOperatorAdminId(), r.getOperatorName(), r.getCreatedAt()));
        }
        return items;
    }

    private boolean hasHandleLog(Long eventId) {
        Long count = logMapper.selectCount(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FieldEventLog>()
                        .eq(FieldEventLog::getFieldEventId, eventId)
                        .eq(FieldEventLog::getAction, FieldEventLog.ACTION_HANDLE));
        return count != null && count > 0;
    }

    private FieldEvent findByIdem(Long reporterId, String clientRequestId) {
        if (clientRequestId == null || clientRequestId.isBlank()) {
            return null;
        }
        return eventMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FieldEvent>()
                        .eq(FieldEvent::getReporterAdminId, reporterId)
                        .eq(FieldEvent::getClientRequestId, clientRequestId)
                        .last("LIMIT 1"));
    }

    private long count(Long eventId, String status, Long selfAdminId, boolean canSeeAll) {
        com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FieldEvent> w =
                scopeFor(eventId, selfAdminId, canSeeAll);
        w.eq(FieldEvent::getStatus, status);
        Long c = eventMapper.selectCount(w);
        return c == null ? 0L : c;
    }

    private long countOpenBySeverity(Long eventId, String severity, Long selfAdminId, boolean canSeeAll) {
        com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FieldEvent> w =
                scopeFor(eventId, selfAdminId, canSeeAll);
        w.eq(FieldEvent::getSeverity, severity)
                .notIn(FieldEvent::getStatus, FieldEvent.TERMINAL_STATUSES);
        Long c = eventMapper.selectCount(w);
        return c == null ? 0L : c;
    }

    private long countOverdueP1(Long eventId, LocalDateTime threshold,
                                Long selfAdminId, boolean canSeeAll) {
        com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FieldEvent> w =
                scopeFor(eventId, selfAdminId, canSeeAll);
        w.eq(FieldEvent::getSeverity, FieldEvent.SEVERITY_P1)
                .notIn(FieldEvent::getStatus, FieldEvent.TERMINAL_STATUSES)
                .le(FieldEvent::getCreatedAt, threshold);
        Long c = eventMapper.selectCount(w);
        return c == null ? 0L : c;
    }

    private com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FieldEvent> scopeFor(
            Long eventId, Long selfAdminId, boolean canSeeAll) {
        com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FieldEvent> w =
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<>();
        if (eventId != null) {
            w.eq(FieldEvent::getEventId, eventId);
        }
        if (!canSeeAll) {
            w.and(x -> x.eq(FieldEvent::getReporterAdminId, selfAdminId)
                    .or().eq(FieldEvent::getAssigneeAdminId, selfAdminId));
        }
        return w;
    }

    /** 工单号：FE + yyyyMMdd + 6 位大写十六进制（与 VR 单号同风格，人可口头报）。 */
    private String nextEventNo() {
        String date = LocalDate.now(ZONE).format(NO_DATE_FMT);
        for (int i = 0; i < EVENT_NO_RETRY; i++) {
            String candidate = "FE" + date + String.format("%06X",
                    ThreadLocalRandom.current().nextInt(0x1000000));
            Long exists = eventMapper.selectCount(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FieldEvent>()
                            .eq(FieldEvent::getEventNo, candidate));
            if (exists == null || exists == 0L) {
                return candidate;
            }
        }
        throw new BizException(com.manzhan.common.error.CommonErrorCode.SYSTEM_ERROR);
    }
}
