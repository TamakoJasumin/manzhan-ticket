package com.manzhan.domain.ticket.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.constant.GlobalConstants;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.event.entity.EventSession;
import com.manzhan.domain.event.entity.TicketType;
import com.manzhan.domain.event.mapper.EventSessionMapper;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.entity.VerifyRecord;
import com.manzhan.domain.ticket.error.TicketErrorCode;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import com.manzhan.domain.ticket.mapper.VerifyRecordMapper;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 核销领域服务（VER-01 ~ VER-05，ADM-G01 ~ G06）。
 *
 * <p>校验清单（契约附录 B，顺序执行）：
 * 码有效 → 票存在 → 状态（40501~40505/40509）→ 退款流程中（40512）→
 * 场次匹配（40513，通用票放行）→ 有效期（40514）→ 入场时间（40515，按检票规则）→
 * 核销员场次权限（40516，权限模型落地前超管/运营全放行）。
 *
 * <p><b>并发</b>：Redisson 锁 {@code biz:lock:ticket:verify:{ticketId}}（等待 2s）+
 * ticket.version 乐观锁。失败尝试不落 verify_record（由操作日志切面记 FAIL）。
 *
 * <p><b>撤销窗口</b>：{@code verify.revoke_window_minutes=720}（BR-VER-012，与角色无关）；
 * 业务参数配置层落地后改读配置，当前为常量（0 = 不限，暂未启用）。
 *
 * <p><b>★ 码解析的两条路径（安全关键，勿改）</b>：
 * <ol>
 *   <li><b>明文票号</b>：{@code code} 直接等于 {@code ticket.ticket_no}
 *       （现场手工输码走这条）；</li>
 *   <li><b>二维码签名串</b>：{@code code} 是 {@code Base64Url(payload).signature}，
 *       必须经 {@link QrTokenService#verify} <b>验签</b>后取 {@code payload.code}。</li>
 *   </ol>
 * <p><b>⛔ 绝不可降级为 {@code WHERE qr_token = ?} 精确匹配</b>（改动前的实现）：
 * 那等价于把整个签名串当明文凭证 —— 任何人转发/截图一枚二维码即可核销票券，
 * 签名（HMAC）形同虚设。验签失败一律按 {@link TicketErrorCode#CODE_INVALID}（40510）拒绝；二维码过期则按 {@link TicketErrorCode#PAST_EXPIRE_TIME}（40514），二者已拆分便于现场区分。
 * demo profile 用独立盐签发的演示票，其签名在生产核销端<b>必然验签失败</b>
 * （DEMO-LOOP-DESIGN §7.4 D-4「假票核销」防护）—— 该防护正是在本类接入
 * {@link QrTokenService#verify} 之后才真正生效。
 *
 * <p><b>★ 入场序号与有效次数是两个概念，不可混用</b>：
 * <ul>
 *   <li>{@code verify_record.entry_seq} —— 入场<b>尝试</b>的流水身份，
 *       <b>撤销不回收</b>（{@code uk_verify_ticket_seq} 硬唯一键 + 撤销只打标记不删行）；
 *   <li>{@code ticket.used_count} —— 当前<b>有效</b>入场次数，<b>撤销会减 1</b>。
 * </ul>
 * 二者若混为一谈（早期实现即以 {@code used_count + 1} 当序号），
 * 撤销后重新核销会重算出已占用的序号 ⇒ 撞唯一键 ⇒ 500 且该票永久卡死。
 * 正确算法见 {@link #nextEntrySeq}。
 *
 * <p><b>不读 SecurityContextHolder</b>：{@code adminId} / {@code adminName} 由 Controller 传入。
 */
@Service
public class VerifyService {

    /** 核销锁前缀（BR-VER-008） */
    private static final String VERIFY_LOCK_KEY = "biz:lock:ticket:verify:";

    /** 可撤销窗口（分钟，BR-VER-012；契约冻结值 720，0 = 不限） */
    private static final long REVOKE_WINDOW_MINUTES = 720L;

    /** 统一时区（「今日」与场次日期一律按此口径） */
    private static final ZoneId ZONE = ZoneId.of(GlobalConstants.ZONE_ASIA_SHANGHAI);

    /** {@code qr_version} 缺省值：V1 建表时 {@code ticket.qr_version} 默认 1，历史行为按 1 兜底。 */
    private static final int DEFAULT_QR_VERSION = 1;

    private final TicketMapper ticketMapper;
    private final VerifyRecordMapper verifyRecordMapper;
    private final EventSessionMapper eventSessionMapper;
    private final TicketService ticketService;
    private final QrTokenService qrTokenService;
    private final RedissonClient redissonClient;

    public VerifyService(TicketMapper ticketMapper,
                         VerifyRecordMapper verifyRecordMapper,
                         EventSessionMapper eventSessionMapper,
                         TicketService ticketService,
                         QrTokenService qrTokenService,
                         RedissonClient redissonClient) {
        this.ticketMapper = ticketMapper;
        this.verifyRecordMapper = verifyRecordMapper;
        this.eventSessionMapper = eventSessionMapper;
        this.ticketService = ticketService;
        this.qrTokenService = qrTokenService;
        this.redissonClient = redissonClient;
    }

    /** VER-01/02：核销（scan 与 manual 共用；verifyMethod 区分 CAMERA/SCANNER/MANUAL）。 */
    @Transactional
    public VerifyRecord verify(Long adminId, String adminName, String code, Long sessionId,
                               String verifyMethod, String verifyChannel, String deviceInfo,
                               String verifyIp) {
        // 入参归一：后端自负其责做 trim。前端 scan/index.vue 虽已 trim，
        // 但扫码枪 / 第三方直连 API 可能带首尾空白（尤其 \r\n），否则会误报 40510
        if (code != null) {
            code = code.trim();
        }
        // 1-2. 码 → 票（两条路径：明文票号直查 → 签名串验签，见类注释「码解析的两条路径」）
        if (code == null || code.isBlank()) {
            throw new BizException(TicketErrorCode.CODE_INVALID);
        }
        Ticket ticket = resolveTicket(code);
        // 分布式锁（BR-VER-008）：不指定租约，由 Redisson 看门狗自动续期
        RLock lock = redissonClient.getLock(VERIFY_LOCK_KEY + ticket.getId());
        boolean locked = false;
        try {
            locked = lock.tryLock(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!locked) {
            throw new BizException(TicketErrorCode.VERIFY_LOCK_FAILED);
        }
        try {
            // 3. 状态校验（40501~40505/40509）
            checkTicketStatus(ticket);
            // 4. 退款流程中（40512）
            if (ticketService.inRefundProcess(ticket)) {
                throw new BizException(TicketErrorCode.IN_REFUND_PROCESS);
            }
            // 5. 场次匹配（40513；通用票放行）
            EventSession targetSession = requireSession(sessionId);
            if (ticket.getSessionId() != null && !ticket.getSessionId().equals(sessionId)) {
                throw new BizException(TicketErrorCode.SESSION_MISMATCH);
            }
            // 6. 有效期（40514）
            if (ticket.getExpireTime() != null && ticket.getExpireTime().isBefore(LocalDateTime.now())) {
                throw new BizException(TicketErrorCode.PAST_EXPIRE_TIME);
            }
            // 7. 入场时间（40515，按检票规则；只约束「提前入场」，迟到不限）
            checkCheckinWindow(ticket, targetSession);
            // 8. 核销员场次权限（40516）：权限模型落地前由 @admAuth 保证登录，
            //    具体场次绑定关系落地后在此校验（TODO）

            // 事务内更新票券
            int entryLimit = ticket.getEntryLimit() == null ? 1 : ticket.getEntryLimit();
            int usedCount = ticket.getUsedCount() == null ? 0 : ticket.getUsedCount();

            // ★ 入场序号（流水身份，永不复用）= 该票已占用的最大序号 + 1
            //   刻意【不含】used_count + 1 —— 详见 nextEntrySeq 的注释
            int entrySeq = nextEntrySeq(ticket.getId());
            int afterUsed = usedCount + 1;
            ticket.setUsedCount(afterUsed);
            ticket.setUsedAt(LocalDateTime.now());
            if (ticket.getFirstVerifyTime() == null) {
                ticket.setFirstVerifyTime(LocalDateTime.now());
            }
            if (afterUsed >= entryLimit) {
                ticket.setStatus(Ticket.STATUS_USED);
            }
            ticketMapper.updateById(ticket);

            // 写核销记录（仅成功）
            VerifyRecord record = new VerifyRecord();
            record.setTicketId(ticket.getId());
            record.setTicketNo(ticket.getTicketNo());
            record.setUserId(ticket.getUserId());
            record.setEventId(ticket.getEventId());
            record.setSessionId(ticket.getSessionId());
            record.setEntrySeq(entrySeq);
            record.setVerifyMethod(verifyMethod);
            record.setVerifyChannel(verifyChannel);
            record.setVerifyAdminId(adminId);
            record.setVerifyAdminName(adminName);
            record.setVerifyTime(LocalDateTime.now());
            record.setVerifyIp(verifyIp);
            record.setDeviceInfo(deviceInfo);
            record.setIsRevoked(false);
            verifyRecordMapper.insert(record);
            return record;
        } finally {
            lock.unlock();
        }
    }

    // ==================== 码解析（安全关键） ====================

    /**
     * 码 → 票券（{@code VER-01/02} 的第 1-2 步）。
     *
     * <p><b>为什么先明文后签名</b>：现场手工输码传的是 {@code ticket_no}（如
     * {@code T20261001000001}），不是签名串 —— 若把顺序反过来，所有手工输码都会
     * 先走一次无意义的验签并因「不是签名串格式」被拒。反过来，先直查既保住手工输码，
     * 又让签名串路径只承接真正的二维码。
     *
     * <p><b>kind 分流</b>：签名串里的 {@code k} 字段区分票券与通行证（附录 8.2）。
     * 扫到 {@code PASS} 时<b>不能</b>按票券继续核销（通行证不参与核销、
     * 无 {@code USED} 态），而是明确引导到通行证扫码（只读查身份）。
     *
     * <p><b>版本校验</b>：{@code payload.version()} 必须等于 {@code ticket.qr_version}。
     * 补发时 {@code qr_version + 1} 使旧码立即失效（{@link QrTokenService} 类注释
     * 刻意不在 {@code verify()} 内做版本比对，因为 {@code version} 只有验签通过后才可信）。
     *
     * @throws BizException 40510（码无效/验签失败/版本不符）、40511（票不存在）、
     *                      40514（二维码已过期）、40522（扫到的是通行证）
     * <p><b>错误码细分</b>：明文票号直查 miss 且无 "." → 40511（区分「输错号」）；
     * 二维码 {@code e} 过期 → 40514（区分「票过期」）；其余验签失败 → 40510。
     */
    private Ticket resolveTicket(String code) {
        // 路径一：明文票号（手工输码 / 极少数直接展示票号的场景）
        Ticket ticket = ticketMapper.selectOne(
                new LambdaQueryWrapper<Ticket>().eq(Ticket::getTicketNo, code));
        if (ticket != null) {
            return ticket;
        }
        // 路径二：二维码签名串 —— 含 "." 的两段结构（base64url.payload.base64url.signature）。
        // 不含 "." 视为「明文票号但不存在」→ 40511（与二维码失败 40510 区分），
        // 否则现场会把「输错号」和「码无效」混为一谈。
        if (code.indexOf('.') < 0) {
            throw new BizException(TicketErrorCode.TICKET_NOT_FOUND);
        }
        // 验签并区分「已过期」与「无效签名」
        QrTokenService.VerifyOutcome outcome = qrTokenService.verifyOutcome(code);
        if (outcome instanceof QrTokenService.VerifyOutcome.Expired) {
            throw new BizException(TicketErrorCode.PAST_EXPIRE_TIME); // 40514 票已过期
        }
        if (outcome instanceof QrTokenService.VerifyOutcome.Valid v) {
            QrTokenService.QrPayload payload = v.payload();
            // kind 分流：通行证不参与核销
            if (!QrTokenService.KIND_TICKET.equals(payload.kind())) {
                throw new BizException(TicketErrorCode.PASS_CODE_SCANNED);
            }
            Ticket verified = ticketMapper.selectOne(
                    new LambdaQueryWrapper<Ticket>().eq(Ticket::getTicketNo, payload.code()));
            if (verified == null) {
                throw new BizException(TicketErrorCode.TICKET_NOT_FOUND);
            }
            // 版本比对：补发后旧码立即失效
            int currentVersion = verified.getQrVersion() == null
                    ? DEFAULT_QR_VERSION : verified.getQrVersion();
            if (payload.version() != currentVersion) {
                throw new BizException(TicketErrorCode.CODE_INVALID);
            }
            return verified;
        }
        // 其余（Invalid：格式错 / 验签失败）→ 40510 码无效
        throw new BizException(TicketErrorCode.CODE_INVALID);
    }

    /** VER-03：核销记录分页（仅成功核销，含已撤销筛选）。 */
    public Page<VerifyRecord> pageRecords(String ticketNo, Long eventId, Long sessionId,
                                          Long verifyAdminId, String verifyMethod, Boolean isRevoked,
                                          LocalDateTime startTime, LocalDateTime endTime,
                                          PageQuery query) {
        LambdaQueryWrapper<VerifyRecord> wrapper = new LambdaQueryWrapper<>();
        if (ticketNo != null && !ticketNo.isBlank()) {
            wrapper.eq(VerifyRecord::getTicketNo, ticketNo);
        }
        if (eventId != null) {
            wrapper.eq(VerifyRecord::getEventId, eventId);
        }
        if (sessionId != null) {
            wrapper.eq(VerifyRecord::getSessionId, sessionId);
        }
        if (verifyAdminId != null) {
            wrapper.eq(VerifyRecord::getVerifyAdminId, verifyAdminId);
        }
        if (verifyMethod != null && !verifyMethod.isBlank()) {
            wrapper.eq(VerifyRecord::getVerifyMethod, verifyMethod);
        }
        if (isRevoked != null) {
            wrapper.eq(VerifyRecord::getIsRevoked, isRevoked);
        }
        if (startTime != null) {
            wrapper.ge(VerifyRecord::getVerifyTime, startTime);
        }
        if (endTime != null) {
            wrapper.le(VerifyRecord::getVerifyTime, endTime);
        }
        wrapper.orderByDesc(VerifyRecord::getVerifyTime).orderByDesc(VerifyRecord::getId);
        return verifyRecordMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    /**
     * 按 id 取核销记录（不存在抛 40510）。
     *
     * <p>为撤销申请链路（{@link VerifyRevokeApplyService}）新增：发起申请时需要
     * 从记录上快照 ticketNo / ticketId / eventId / sessionId。此处只做「存在性」
     * 校验，<b>不</b>校验是否已撤销 —— 已撤销的记录照样允许发起申请（让审批人看到
     * 「重复申请」而不是静默通过），窗口与状态校验由 {@link #revoke} 负责。
     */
    public VerifyRecord requireRecord(Long recordId) {
        VerifyRecord record = recordId == null ? null : verifyRecordMapper.selectById(recordId);
        if (record == null) {
            throw new BizException(TicketErrorCode.CODE_INVALID);
        }
        return record;
    }

    /**
     * VER-04：撤销核销（追加标记，不删原记录）。
     * 校验：记录存在且未撤销（40506）、窗口内（40507）、票券未 EXPIRED/VOIDED（40508）、未转让。
     */
    @Transactional
    public VerifyRecord revoke(Long adminId, String adminName, Long recordId, String reason,
                               String revokeIp) {
        if (reason == null || reason.isBlank()) {
            throw new BizException(TicketErrorCode.REVOKE_REASON_REQUIRED);
        }
        VerifyRecord record = verifyRecordMapper.selectById(recordId);
        if (record == null) {
            throw new BizException(TicketErrorCode.CODE_INVALID);
        }
        RLock lock = redissonClient.getLock(VERIFY_LOCK_KEY + record.getTicketId());
        boolean locked = false;
        try {
            locked = lock.tryLock(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!locked) {
            throw new BizException(TicketErrorCode.VERIFY_LOCK_FAILED);
        }
        try {
            if (Boolean.TRUE.equals(record.getIsRevoked())) {
                throw new BizException(TicketErrorCode.NOTHING_TO_REVOKE);
            }
            Ticket ticket = ticketMapper.selectById(record.getTicketId());
            if (ticket == null) {
                throw new BizException(TicketErrorCode.TICKET_NOT_FOUND);
            }
            if (Ticket.STATUS_EXPIRED.equals(ticket.getStatus())
                    || Ticket.STATUS_VOIDED.equals(ticket.getStatus())) {
                throw new BizException(TicketErrorCode.REVOKE_TICKET_EXPIRED);
            }
            if (Ticket.STATUS_TRANSFERRING.equals(ticket.getStatus())
                    || Ticket.STATUS_TRANSFERRED.equals(ticket.getStatus())) {
                throw new BizException(TicketErrorCode.TRANSFERRED);
            }
            int usedCount = ticket.getUsedCount() == null ? 0 : ticket.getUsedCount();
            if (usedCount <= 0) {
                throw new BizException(TicketErrorCode.NOTHING_TO_REVOKE);
            }
            // 可撤销窗口（BR-VER-012，与角色无关）
            if (REVOKE_WINDOW_MINUTES > 0 && record.getVerifyTime() != null
                    && record.getVerifyTime().plusMinutes(REVOKE_WINDOW_MINUTES)
                    .isBefore(LocalDateTime.now())) {
                throw new BizException(TicketErrorCode.REVOKE_WINDOW_EXCEEDED);
            }
            // 回退票券：只退「有效入场次数」
            // 刻意不动 record.entry_seq —— 入场序号一经分配即永久退役，
            // 下次核销由 nextEntrySeq() 取 MAX+1，不会复用旧槽位
            int after = usedCount - 1;
            ticket.setUsedCount(after);
            if (Ticket.STATUS_USED.equals(ticket.getStatus()) && after < ticket.getEntryLimit()) {
                ticket.setStatus(Ticket.STATUS_UNUSED);
            }
            // used_at 保持不变：其语义是「最近一次【有效】核销时间」，用于追溯而非判定
            // 是否已核销（后者看 status / used_count）
            ticketMapper.updateById(ticket);
            // 追加撤销标记（不删原记录 —— BR-VER-012 审计留痕）
            record.setIsRevoked(true);
            record.setRevokeAdminId(adminId);
            record.setRevokeAdminName(adminName);
            record.setRevokeTime(LocalDateTime.now());
            record.setRevokeReason(reason);
            record.setRevokeIp(revokeIp);
            verifyRecordMapper.updateById(record);
            return record;
        } finally {
            lock.unlock();
        }
    }

    // ==================== 工作台（VER-05，ADM-G / 移动端） ====================

    /**
     * VER-05：核销员工作台（今日核销概览 + 当前场次进度），<b>只读聚合</b>。
     *
     * <p>「今日」按 {@code Asia/Shanghai} 自然日 {@code [00:00, 次日 00:00)} 计算；
     * 场次范围按下述优先级取：
     * <ul>
     *   <li>传了 {@code sessionId} → 只统计该场次；</li>
     *   <li>传了 {@code eventId} → 统计该活动的全部场次；</li>
     *   <li>都没传 → 统计<b>当天</b>的全部场次（移动端默认视图）。</li>
     * </ul>
     *
     * <p>口径说明：{@code verifiedTicketCount} 按<b>去重的票券数</b>统计（VIP 多次入场只算一人次），
     * {@code verifiedEntryCount} 按核销记录条数统计（含多次入场）；
     * 票券分母排除已作废（{@code VOIDED}）票；全场通用票（{@code session_id} 为空）
     * 只计入今日概览，不计入场次进度。
     *
     * <p><b>★ 同一个端点、两套返回（B1，2026-10-20 安卓值班台 P0）</b>：
     * <ul>
     *   <li>{@code viewAll = true}（超管 / 运营，持 {@code adm:verify:view:all}）：
     *       原结构不变 —— 全馆 {@code verifiedCount} + 每场
     *       {@code ticketCount / capacity / progress} 等经营数据；</li>
     *   <li>{@code viewAll = false}（核销员）：<b>纯个人</b>口径。原因：
     *       {@code ticketCount / capacity} 是「本场卖了 1,240 张 / 容量 1,500」这类
     *       <b>经营数据</b>，不属于现场核销员；UI 拦不住，必须后端裁剪。</li>
     * </ul>
     * <p><b>为什么权限判断不在这里做</b>：领域层不读 {@code SecurityContextHolder}
     * （本类类注释已立此规），权限点判定在 {@code VerifyController} 里经
     * {@code @admAuth.has('adm:verify:view:all')} 完成后以布尔参数下传 ——
     * 与 {@code records} 覆写 {@code verifyAdminId} 是同一手法。
     *
     * @param adminId  当前核销员（用于 {@code myVerifiedCount} / {@code myHourly} 等个人口径）
     * @param eventId  可选的活动过滤
     * @param sessionId 可选的场次过滤
     * @param viewAll  是否持有 {@code adm:verify:view:all}（true = 全馆视角，false = 纯个人视角）
     */
    public Map<String, Object> workbench(Long adminId, Long eventId, Long sessionId, boolean viewAll) {
        LocalDate today = LocalDate.now(ZONE);
        LocalDateTime dayStart = today.atStartOfDay();
        LocalDateTime dayEnd = dayStart.plusDays(1);

        if (!viewAll) {
            return personalWorkbench(adminId, eventId, sessionId, today, dayStart, dayEnd);
        }

        Map<String, Object> todaySummary = new LinkedHashMap<>();
        todaySummary.put("date", today.toString());
        todaySummary.put("verifiedCount",
                countRecords(todayScope(eventId, sessionId, dayStart, dayEnd, false)));
        todaySummary.put("verifiedTicketCount",
                countDistinctTicketsToday(eventId, sessionId, dayStart, dayEnd));
        todaySummary.put("revokedCount",
                countRecords(todayScope(eventId, sessionId, dayStart, dayEnd, true)));
        todaySummary.put("manualCount", countRecords(
                todayScope(eventId, sessionId, dayStart, dayEnd, false)
                        .eq(VerifyRecord::getVerifyMethod, VerifyRecord.METHOD_MANUAL)));
        todaySummary.put("myVerifiedCount", countRecords(
                todayScope(eventId, sessionId, dayStart, dayEnd, false)
                        .eq(adminId != null, VerifyRecord::getVerifyAdminId, adminId)));

        List<EventSession> sessions = scopeSessions(eventId, sessionId, today);
        List<Long> sessionIds = sessions.stream().map(EventSession::getId).toList();
        Map<Long, Long> ticketCountBySession = countTicketsBySession(sessionIds);
        // 通用票（session_id 为空）不归属具体场次，故不计入场次进度，只计入今日概览
        List<Map<String, Object>> verifyRows = sessionIds.isEmpty() ? List.of()
                : verifyRecordMapper.selectMaps(new QueryWrapper<VerifyRecord>()
                        .select("session_id",
                                "COUNT(DISTINCT ticket_id) AS ticket_cnt",
                                "COUNT(*) AS entry_cnt")
                        .ge("verify_time", dayStart)
                        .lt("verify_time", dayEnd)
                        .eq("is_revoked", false)
                        .in("session_id", sessionIds)
                        .groupBy("session_id"));
        Map<Long, Long> verifiedTickets = toCountMap(verifyRows, "session_id", "ticket_cnt");
        Map<Long, Long> verifiedEntries = toCountMap(verifyRows, "session_id", "entry_cnt");
        List<Map<String, Object>> sessionList = sessions.stream().map(session -> {
            long total = ticketCountBySession.getOrDefault(session.getId(), 0L);
            long verified = verifiedTickets.getOrDefault(session.getId(), 0L);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("sessionId", session.getId());
            row.put("eventId", session.getEventId());
            row.put("sessionName", session.getSessionName());
            row.put("sessionDate", session.getSessionDate());
            row.put("startTime", session.getStartTime());
            row.put("endTime", session.getEndTime());
            row.put("status", session.getStatus());
            row.put("capacity", session.getCapacity());
            row.put("ticketCount", total);
            row.put("verifiedTicketCount", verified);
            row.put("verifiedEntryCount", verifiedEntries.getOrDefault(session.getId(), 0L));
            row.put("progress", total == 0L ? 0 : Math.round(verified * 100.0 / total));
            return row;
        }).toList();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("today", todaySummary);
        data.put("sessions", sessionList);
        return data;
    }

    /**
     * 核销员视角的工作台（{@code viewAll = false}，B1 裁剪版）。
     *
     * <p>字段集与超管/运营版<b>刻意不同</b>（不是靠前端隐藏）：
     * <ul>
     *   <li>{@code today} 只有「我」的四个数 + {@code myHourly} 时段分布；</li>
     *   <li>{@code sessions[]} 只有 {@code sessionId / sessionName / sessionDate /
     *       startTime / endTime / status} —— 保留 sessionId 是因为核销必须带场次，
     *       去掉名称就没法切场次；</li>
     *   <li><b>不返回</b>：全馆 {@code verifiedCount}、{@code capacity}、
     *       {@code ticketCount}、{@code verifiedTicketCount}、
     *       {@code verifiedEntryCount}、{@code progress}。</li>
     * </ul>
     *
     * <p><b>三个「我的」计数同源同口径</b>（都以 {@code verify_admin_id = 我} 为锚）：
     * {@code myVerifiedCount} = 今日我核销且未撤销；{@code myRevokedCount} = 今日我核销
     * 但已被撤销（现场「我扫的被撤了」需要知道）；{@code myManualCount} = 其中手工输码的。
     *
     * <p><b>边界</b>：{@code adminId} 为空时一律返回 0 / 空数组，<b>绝不</b>退化成
     * 「不带 {@code verify_admin_id} 条件」—— 那会把全馆数据当个人数据返回。
     */
    private Map<String, Object> personalWorkbench(Long adminId, Long eventId, Long sessionId,
                                                  LocalDate today, LocalDateTime dayStart,
                                                  LocalDateTime dayEnd) {
        Map<String, Object> todaySummary = new LinkedHashMap<>();
        todaySummary.put("date", today.toString());
        if (adminId == null) {
            todaySummary.put("myVerifiedCount", 0L);
            todaySummary.put("myRevokedCount", 0L);
            todaySummary.put("myManualCount", 0L);
            todaySummary.put("myHourly", List.of());
        } else {
            todaySummary.put("myVerifiedCount", countRecords(
                    todayScope(eventId, sessionId, dayStart, dayEnd, false)
                            .eq(VerifyRecord::getVerifyAdminId, adminId)));
            todaySummary.put("myRevokedCount", countRecords(
                    todayScope(eventId, sessionId, dayStart, dayEnd, true)
                            .eq(VerifyRecord::getVerifyAdminId, adminId)));
            todaySummary.put("myManualCount", countRecords(
                    todayScope(eventId, sessionId, dayStart, dayEnd, false)
                            .eq(VerifyRecord::getVerifyAdminId, adminId)
                            .eq(VerifyRecord::getVerifyMethod, VerifyRecord.METHOD_MANUAL)));
            todaySummary.put("myHourly",
                    myHourly(adminId, eventId, sessionId, dayStart, dayEnd));
        }

        List<Map<String, Object>> sessionList = scopeSessions(eventId, sessionId, today)
                .stream().map(session -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("sessionId", session.getId());
                    row.put("sessionName", session.getSessionName());
                    row.put("sessionDate", session.getSessionDate());
                    row.put("startTime", session.getStartTime());
                    row.put("endTime", session.getEndTime());
                    row.put("status", session.getStatus());
                    return row;
                }).toList();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("today", todaySummary);
        data.put("sessions", sessionList);
        return data;
    }

    /**
     * 「我」的今日时段分布（按小时聚合，{@code [{hour:"09", count:18}]}）。
     *
     * <p>只返回<b>有数据</b>的整点（缺的整点由前端补零）：24 个空点对弱网首屏是纯浪费，
     * 与 {@code DashboardStatsService#patrol} 的 {@code entryTrend} 同口径。
     *
     * <p>口径与 {@code myVerifiedCount} 一致（未撤销 + 只看本人），否则会出现
     * 「柱状图加起来 130、总数写 128」这种现场解释不清的偏差。
     */
    private List<Map<String, Object>> myHourly(Long adminId, Long eventId, Long sessionId,
                                               LocalDateTime dayStart, LocalDateTime dayEnd) {
        QueryWrapper<VerifyRecord> wrapper = new QueryWrapper<VerifyRecord>()
                .select("DATE_FORMAT(verify_time, '%H') AS hourKey", "COUNT(*) AS cnt")
                .ge("verify_time", dayStart)
                .lt("verify_time", dayEnd)
                .eq("is_revoked", false)
                .eq("verify_admin_id", adminId)
                .groupBy("DATE_FORMAT(verify_time, '%H')")
                .orderByAsc("hourKey");
        if (eventId != null) {
            wrapper.eq("event_id", eventId);
        }
        if (sessionId != null) {
            wrapper.eq("session_id", sessionId);
        }
        List<Map<String, Object>> hourly = new java.util.ArrayList<>();
        for (Map<String, Object> row : verifyRecordMapper.selectMaps(wrapper)) {
            Object hourKey = row.get("hourKey");
            if (hourKey == null) {
                continue;
            }
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("hour", hourKey.toString());
            point.put("count", toLong(row.get("cnt")));
            hourly.add(point);
        }
        return hourly;
    }

    /** 今日区间内的核销记录条件（revoked 为 null 时不过滤撤销标记）。 */
    private LambdaQueryWrapper<VerifyRecord> todayScope(Long eventId, Long sessionId,
                                                        LocalDateTime dayStart, LocalDateTime dayEnd,
                                                        Boolean revoked) {
        return new LambdaQueryWrapper<VerifyRecord>()
                .ge(VerifyRecord::getVerifyTime, dayStart)
                .lt(VerifyRecord::getVerifyTime, dayEnd)
                .eq(eventId != null, VerifyRecord::getEventId, eventId)
                .eq(sessionId != null, VerifyRecord::getSessionId, sessionId)
                .eq(revoked != null, VerifyRecord::getIsRevoked, revoked);
    }

    private long countRecords(LambdaQueryWrapper<VerifyRecord> wrapper) {
        Long count = verifyRecordMapper.selectCount(wrapper);
        return count == null ? 0L : count;
    }

    /** 今日已核销票券数（去重）。 */
    private long countDistinctTicketsToday(Long eventId, Long sessionId,
                                           LocalDateTime dayStart, LocalDateTime dayEnd) {
        QueryWrapper<VerifyRecord> wrapper = new QueryWrapper<VerifyRecord>()
                .select("COUNT(DISTINCT ticket_id) AS cnt")
                .ge("verify_time", dayStart)
                .lt("verify_time", dayEnd)
                .eq("is_revoked", false);
        if (eventId != null) {
            wrapper.eq("event_id", eventId);
        }
        if (sessionId != null) {
            wrapper.eq("session_id", sessionId);
        }
        List<Map<String, Object>> rows = verifyRecordMapper.selectMaps(wrapper);
        return rows.isEmpty() ? 0L : toLong(rows.get(0).get("cnt"));
    }

    /** 工作台场次范围（见 {@link #workbench} 的优先级说明）。 */
    private List<EventSession> scopeSessions(Long eventId, Long sessionId, LocalDate today) {
        LambdaQueryWrapper<EventSession> wrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            wrapper.eq(EventSession::getEventId, eventId);
        }
        if (sessionId != null) {
            wrapper.eq(EventSession::getId, sessionId);
        } else if (eventId == null) {
            wrapper.eq(EventSession::getSessionDate, today);
        }
        return eventSessionMapper.selectList(wrapper
                .orderByAsc(EventSession::getSessionDate)
                .orderByAsc(EventSession::getSort)
                .orderByAsc(EventSession::getId));
    }

    /** 场次 → 有效票券数（排除已作废票）。 */
    private Map<Long, Long> countTicketsBySession(List<Long> sessionIds) {
        if (sessionIds.isEmpty()) {
            return Map.of();
        }
        List<Map<String, Object>> rows = ticketMapper.selectMaps(new QueryWrapper<Ticket>()
                .select("session_id", "COUNT(*) AS cnt")
                .in("session_id", sessionIds)
                .ne("status", Ticket.STATUS_VOIDED)
                .groupBy("session_id"));
        return toCountMap(rows, "session_id", "cnt");
    }

    /** 把聚合结果转成 {分组键 → 计数值}。 */
    private Map<Long, Long> toCountMap(List<Map<String, Object>> rows, String keyColumn,
                                       String countColumn) {
        Map<Long, Long> map = new HashMap<>();
        for (Map<String, Object> row : rows) {
            Object key = row.get(keyColumn);
            if (key == null) {
                continue;
            }
            map.put(((Number) key).longValue(), toLong(row.get(countColumn)));
        }
        return map;
    }

    private long toLong(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    // ==================== 入场序号（与有效次数严格解耦） ====================

    /**
     * 该票本次核销应占用的入场序号 = {@code MAX(entry_seq) + 1}（<b>含已撤销行</b>）。
     *
     * <p><b>两个概念，边界不可混</b>：
     * <table border="1">
     *   <caption>入场序号 vs 有效入场次数</caption>
     *   <tr><th></th><th>{@code verify_record.entry_seq}</th><th>{@code ticket.used_count}</th></tr>
     *   <tr><td>含义</td><td>第 N 次入场<b>尝试</b>的流水身份</td><td>当前<b>有效</b>入场次数</td></tr>
     *   <tr><td>撤销后</td><td><b>不回收</b>（行仍在，只标记 is_revoked）</td><td><b>减 1</b></td></tr>
     *   <tr><td>用途</td><td>流水追溯 + {@code uk_verify_ticket_seq} 去重</td>
     *       <td>40501 判定 + {@code remainingEntries} 展示</td></tr>
     * </table>
     *
     * <p><b>为什么必须 MAX 而不是 {@code used_count + 1}</b>：
     * 撤销只打标记不删行（{@link #revoke}，BR-VER-012 审计留痕），
     * 旧行仍占着 {@code (ticket_id, entry_seq)} 这个槽位；
     * 而 {@code used_count} 会被撤销减回去。
     * 两者混用时，撤销后重新核销会重算出<b>已被占用</b>的序号，
     * 撞 {@code uk_verify_ticket_seq} ⇒ {@code DuplicateKeyException} ⇒ 接口 500，
     * 且事务回滚后票面看不出任何异常 ⇒ <b>该票从此永久无法核销</b>。
     *
     * <p><b>并发</b>：本方法必须在 {@code biz:lock:ticket:verify:{id}} 锁内调用。
     * {@code verify} 与 {@code revoke} 用的是<b>同一把</b>锁，故同票串行，
     * MAX+1 不会并发撞号。
     *
     * @param ticketId 票券 ID
     * @return 下一个可用的入场序号；该票从未核销过时为 {@code 1}
     */
    private int nextEntrySeq(Long ticketId) {
        Integer max = verifyRecordMapper.selectMaxEntrySeq(ticketId);
        return (max == null ? 0 : max) + 1;
    }

    // ==================== 校验工具 ====================

    private void checkTicketStatus(Ticket ticket) {
        int used = ticket.getUsedCount() == null ? 0 : ticket.getUsedCount();
        int limit = ticket.getEntryLimit() == null ? 1 : ticket.getEntryLimit();
        switch (ticket.getStatus()) {
            case Ticket.STATUS_USED -> throw new BizException(TicketErrorCode.ALREADY_USED);
            case Ticket.STATUS_EXPIRED -> throw new BizException(TicketErrorCode.TICKET_EXPIRED);
            case Ticket.STATUS_TRANSFERRING -> throw new BizException(TicketErrorCode.TRANSFERRING);
            case Ticket.STATUS_TRANSFERRED -> throw new BizException(TicketErrorCode.TRANSFERRED);
            case Ticket.STATUS_VOIDED -> {
                if (Ticket.VOID_REFUND.equals(ticket.getVoidReason())) {
                    throw new BizException(TicketErrorCode.VOIDED_BY_REFUND);
                }
                throw new BizException(TicketErrorCode.VOIDED_BY_ADMIN);
            }
            case Ticket.STATUS_UNUSED -> {
                if (used >= limit) {
                    // UNUSED 但次数已满（防御态）
                    throw new BizException(TicketErrorCode.ALREADY_USED);
                }
            }
            default -> throw new BizException(TicketErrorCode.CODE_INVALID);
        }
    }

    private EventSession requireSession(Long sessionId) {
        EventSession session = eventSessionMapper.selectById(sessionId);
        if (session == null) {
            throw new BizException(TicketErrorCode.SESSION_MISMATCH);
        }
        return session;
    }

    /** 只拦「提前入场」：DATE_MATCH 看日期未到；TIME_WINDOW 看 checkin_start 未到；迟到与 ANY_TIME 放行。 */
    private void checkCheckinWindow(Ticket ticket, EventSession session) {
        LocalDateTime now = LocalDateTime.now();
        if (EventSession.RULE_DATE_MATCH.equals(session.getCheckinRule())) {
            if (session.getSessionDate() != null
                    && session.getSessionDate().atStartOfDay().isAfter(now)) {
                throw new BizException(TicketErrorCode.NOT_YET_OPEN);
            }
        } else if (EventSession.RULE_TIME_WINDOW.equals(session.getCheckinRule())
                && session.getCheckinStartTime() != null
                && session.getCheckinStartTime().isAfter(now)) {
            throw new BizException(TicketErrorCode.NOT_YET_OPEN);
        }
    }
}
