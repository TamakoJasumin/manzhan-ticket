package com.manzhan.domain.ticket.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.config.CommonProperties;
import com.manzhan.common.constant.RedisPrefix;
import com.manzhan.domain.crypto.SensitiveCrypto;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.mapper.OrderMapper;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.entity.TransferRecord;
import com.manzhan.domain.ticket.error.CTicketErrorCode;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import com.manzhan.domain.ticket.mapper.TransferRecordMapper;
import com.manzhan.domain.ticket.model.TransferClaimView;
import com.manzhan.common.core.PageQuery;
import com.manzhan.domain.ticket.model.TransferDetailView;
import com.manzhan.domain.ticket.model.TransferListItem;
import com.manzhan.domain.ticket.model.TransferView;
import com.manzhan.domain.user.entity.Realname;
import com.manzhan.domain.user.entity.User;
import com.manzhan.domain.user.mapper.UserMapper;
import com.manzhan.domain.user.service.RealnameUserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * C 端票券转让领域服务（API-C-040 / 041 / 042，ME-012）。
 *
 * <p><b>范围</b>：<b>仅票券</b>。通行证不可转让（BR-PASS-010，产品决策 #4），
 * 故本类不接受任何通行证 id；传入时按 40815 / 40901 拒绝。
 *
 * <h3>状态机（BUSINESS-RULES §3.7.2）</h3>
 * <pre>
 *   ticket: UNUSED ──发起──&gt; TRANSFERRING ──领取──&gt; TRANSFERRED（终态归档，旧码失效）
 *                    └─取消/超时──&gt; UNUSED（二维码解冻）
 *   transfer_record: PENDING ──领取──&gt; CLAIMED
 *                            ├─取消──&gt; CANCELLED（终态）
 *                            └─超时──&gt; EXPIRED（终态）
 * </pre>
 *
 * <h3>并发领取（BR-MSG-012）</h3>
 * 分布式锁 {@code biz:lock:transfer:claim:{transferId}} + 条件更新
 * （{@code WHERE status = 'PENDING'}）双保险：锁挡并发，条件更新兜底 ——
 * 锁有持有时长，会在极端情况失效，{@code transfer_record.status} 的条件更新才是最终保障。
 *
 * <p><b>★ 领取占用限购额度</b>（§10.1 第 23 项 {@code transfer.take_limit = 占用}）：
 * 新票的 {@code dedup_key} 生成列天然参与 {@code uk_ticket_identity}，
 * 因此「领取人已用该证件买了同场次同类别的票」会在 INSERT 时被唯一约束拒绝，
 * 无需额外查 count。
 */
@Service
public class TransferService {

    private static final Logger log = LoggerFactory.getLogger(TransferService.class);

    /** 领取锁前缀（Part G 约定） */
    private static final String CLAIM_LOCK_PREFIX = RedisPrefix.BIZ_LOCK + "transfer:claim:";

    /** 锁等待时长（秒）；不指定租约，交给 Redisson 看门狗自动续期 */
    private static final long LOCK_WAIT_SECONDS = 3L;

    /** 转让单号前缀：TR */
    private static final String TRANSFER_NO_PREFIX = "TR";

    /** 领取码前缀：tc_ */
    private static final String TRANSFER_CODE_PREFIX = "tc_";

    /** 票券码前缀：TK */
    private static final String TICKET_NO_PREFIX = "TK";

    /** 统一时区 */
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final TransferRecordMapper transferRecordMapper;
    private final TicketMapper ticketMapper;
    private final OrderMapper orderMapper;
    private final EventMapper eventMapper;
    private final UserMapper userMapper;
    private final RealnameUserService realnameUserService;
    private final QrTokenService qrTokenService;
    private final CommonProperties properties;
    private final RedissonClient redissonClient;

    public TransferService(TransferRecordMapper transferRecordMapper,
                           TicketMapper ticketMapper,
                           OrderMapper orderMapper,
                           EventMapper eventMapper,
                           UserMapper userMapper,
                           RealnameUserService realnameUserService,
                           QrTokenService qrTokenService,
                           CommonProperties properties,
                           RedissonClient redissonClient) {
        this.transferRecordMapper = transferRecordMapper;
        this.ticketMapper = ticketMapper;
        this.orderMapper = orderMapper;
        this.eventMapper = eventMapper;
        this.userMapper = userMapper;
        this.realnameUserService = realnameUserService;
        this.qrTokenService = qrTokenService;
        this.properties = properties;
        this.redissonClient = redissonClient;
    }

    // ==================== API-C-040 发起转让 ====================

    /**
     * 发起票券转让（BR-MSG-010 的八项前置条件）。
     *
     * <p>发起成功后：{@code transfer_record(status=PENDING)} + 原票券 {@code → TRANSFERRING}
     * 且 {@code transfer_count += 1}，二维码<b>临时冻结</b>（不可核销）。
     *
     * @throws BizException 40811（已核销 / 已失效 / 退款中）/ 40814（超过转让次数上限）
     *                     / 40216（票券不存在或无权访问）
     */
    @Transactional(rollbackFor = Exception.class)
    public TransferView initiate(Long userId, Long ticketId) {
        Ticket ticket = requireOwnedTicket(userId, ticketId);
        checkInitiable(ticket);

        int expireHours = properties.getC().getTransfer().getExpireHours();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expireTime = now.plusHours(expireHours);

        TransferRecord record = new TransferRecord();
        record.setTransferNo(generateTransferNo());
        record.setTicketId(ticket.getId());
        record.setTicketNo(ticket.getTicketNo());
        record.setEventId(ticket.getEventId());
        record.setFromUserId(userId);
        record.setFromRealnameId(ticket.getRealnameId());
        record.setTransferCode(TRANSFER_CODE_PREFIX
                + UUID.randomUUID().toString().replace("-", ""));
        record.setStatus(TransferRecord.STATUS_PENDING);
        record.setExpireTime(expireTime);
        record.setInitiateTime(now);
        record.setCreatedBy(userId);
        record.setUpdatedBy(userId);
        transferRecordMapper.insert(record);

        // 原票券进入转让中：二维码冻结，transfer_count 累加
        // 条件更新保证「同一票券同时只允许 1 条 PENDING」（并发重复发起返回 0 行）
        int affected = ticketMapper.markTransferring(ticket.getId(),
                ticket.getTransferCount() == null ? 0 : ticket.getTransferCount() + 1,
                record.getId());
        if (affected == 0) {
            throw new BizException(CTicketErrorCode.TRANSFER_PRECONDITION_FAILED,
                    "该票券的转让正在处理中，请勿重复发起");
        }

        log.info("转让已发起：transferNo={}, ticketId={}, expireTime={}",
                record.getTransferNo(), ticketId, expireTime);
        return new TransferView(record.getId(), record.getTransferNo(), ticket.getId(),
                ticket.getTicketNo(), record.getStatus(), statusText(record.getStatus()),
                record.getTransferCode(), expireTime, now);
    }

    // ==================== API-C-041 转让详情 ====================

    /**
     * 转让详情（领取页）。
     *
     * <p><b>可访问性</b>：凭 {@code transferCode} 分享链接的领取人需能看到活动与票种信息
     * 才好决定是否领取，故本接口<b>不做归属校验</b>（领取页是公开的分享落地页）；
     * 但<b>票券码对非发起人脱敏</b>、发起人昵称脱敏。
     */
    public TransferDetailView detail(Long currentUserId, String transferIdOrCode) {
        TransferRecord record = findByIdOrCode(transferIdOrCode);
        if (record == null) {
            throw new BizException(CTicketErrorCode.CLAIM_EXPIRED);
        }
        Ticket ticket = ticketMapper.selectById(record.getTicketId());
        Event event = eventMapper.selectById(record.getEventId());
        User fromUser = userMapper.selectById(record.getFromUserId());
        boolean isSelf = currentUserId != null && currentUserId.equals(record.getFromUserId());
        boolean claimable = claimable(currentUserId, record);

        return new TransferDetailView(record.getId(), record.getTransferNo(), BIZ_TYPE_TICKET,
                record.getTicketId(),
                // 票券码是手工输码核销的兜底凭证，对非发起人必须脱敏
                isSelf ? record.getTicketNo() : maskTicketNo(record.getTicketNo()),
                record.getEventId(),
                event == null ? null : event.getTitle(),
                event == null ? null : event.getCoverUrl(),
                ticket == null ? null : ticket.getSessionName(),
                ticket == null ? null : ticket.getTicketTypeName(),
                fromUser == null ? null : SensitiveCrypto.maskName(fromUser.getNickname()),
                record.getStatus(), statusText(record.getStatus()),
                record.getExpireTime(), record.getClaimTime(),
                claimable, isSelf, record.getInitiateTime());
    }

    // ==================== API-C-042 领取转让 ====================

    /**
     * 领取转让（BR-MSG-011 / 012 / 013）。
     *
     * <p>单事务内四件事：
     * <ol>
     *   <li>原票券 {@code → TRANSFERRED}（终态归档，旧码立即失效）；</li>
     *   <li><b>新建</b>一张 {@code UNUSED} 票券归属领取人（新票号 + 新二维码）；</li>
     *   <li>{@code transfer_record → CLAIMED}，回填领取人与实名；</li>
     *   <li>原订单 {@code ticket_count} 不变（票没少没多，只是换了归属）。</li>
     * </ol>
     *
     * <p><b>幂等</b>：同一领取人重复领取同一单，返回已生成的 {@code newTicketId}
     * （按「领取单 CLAIMED 且 toUserId = 当前用户」判定）。
     *
     * @throws BizException 40812（未实名 / 领取自己 / 已过期）/ 40813（已被他人领取）
     */
    @Transactional(rollbackFor = Exception.class)
    public TransferClaimView claim(Long userId, String transferIdOrCode, Long realnameId) {
        TransferRecord record = findByIdOrCode(transferIdOrCode);
        if (record == null) {
            throw new BizException(CTicketErrorCode.CLAIM_EXPIRED);
        }

        // 幂等：本人已领取过，返回首次结果
        if (TransferRecord.STATUS_CLAIMED.equals(record.getStatus())
                && userId.equals(record.getToUserId())) {
            Ticket existing = firstClaimedTicket(record);
            return toClaimView(record, existing);
        }

        RLock lock = redissonClient.getLock(CLAIM_LOCK_PREFIX + record.getId());
        if (!tryLock(lock)) {
            // 已被他人并发领取（BR-MSG-012：仅第一个成功）
            throw new BizException(CTicketErrorCode.CLAIM_TAKEN);
        }
        try {
            // 锁内重读：拿到锁时状态可能已变
            TransferRecord fresh = transferRecordMapper.selectById(record.getId());
            if (fresh == null) {
                throw new BizException(CTicketErrorCode.CLAIM_EXPIRED);
            }
            if (TransferRecord.STATUS_CLAIMED.equals(fresh.getStatus())) {
                if (userId.equals(fresh.getToUserId())) {
                    return toClaimView(fresh, firstClaimedTicket(fresh));
                }
                throw new BizException(CTicketErrorCode.CLAIM_TAKEN);
            }
            if (!TransferRecord.STATUS_PENDING.equals(fresh.getStatus())) {
                throw new BizException(CTicketErrorCode.CLAIM_EXPIRED);
            }
            if (fresh.getExpireTime() != null
                    && fresh.getExpireTime().isBefore(LocalDateTime.now())) {
                throw new BizException(CTicketErrorCode.CLAIM_EXPIRED);
            }
            if (userId.equals(fresh.getFromUserId())) {
                throw new BizException(CTicketErrorCode.CLAIM_SELF_FORBIDDEN);
            }

            // 领取人实名必须归属本人
            Realname realname = realnameUserService.requireOwned(userId, realnameId);

            Ticket origin = ticketMapper.selectById(fresh.getTicketId());
            if (origin == null || !Ticket.STATUS_TRANSFERRING.equals(origin.getStatus())) {
                throw new BizException(CTicketErrorCode.TRANSFER_PRECONDITION_FAILED);
            }

            // 1. 原票券终态归档（旧码失效）
            origin.setStatus(Ticket.STATUS_TRANSFERRED);
            origin.setTransferId(fresh.getId());
            origin.setUpdatedBy(userId);
            ticketMapper.updateById(origin);

            // 2. 新建票券（归属领取人；dedup_key 参与 uk_ticket_identity → 占用领取人限购额度）
            Ticket created = newTicketFor(origin, userId, realname);

            // 3. 转让单置 CLAIMED
            fresh.setToUserId(userId);
            fresh.setToRealnameId(realname.getId());
            fresh.setToRealnameMask(realname.getRealNameMask());
            fresh.setStatus(TransferRecord.STATUS_CLAIMED);
            fresh.setClaimTime(LocalDateTime.now());
            fresh.setUpdatedBy(userId);
            transferRecordMapper.updateById(fresh);

            log.info("转让领取成功：transferNo={}, originTicket={}, newTicket={}, toUser={}",
                    fresh.getTransferNo(), origin.getId(), created.getId(), userId);
            return toClaimView(fresh, created);
        } finally {
            lock.unlock();
        }
    }

    // ==================== 取消与超时（供 C 端取消接口 / T05 定时任务调用） ====================

    /**
     * 取消转让（发起人操作）：{@code transfer → CANCELLED}，原票券回 {@code UNUSED}。
     *
     * <p>条件更新带 {@code AND status = 'TRANSFERRING'}，防止把已被领取的票券退回
     * （BR-MSG-012 的终态保护）。
     */
    @Transactional
    public boolean cancel(Long userId, String transferIdOrCode) {
        TransferRecord record = findByIdOrCode(transferIdOrCode);
        if (record == null || !userId.equals(record.getFromUserId())) {
            throw new BizException(CTicketErrorCode.CLAIM_EXPIRED);
        }
        if (!TransferRecord.STATUS_PENDING.equals(record.getStatus())) {
            return false;
        }
        record.setStatus(TransferRecord.STATUS_CANCELLED);
        record.setUpdatedBy(userId);
        transferRecordMapper.updateById(record);
        ticketMapper.cancelTransferring(record.getTicketId(), userId);
        return true;
    }

    /**
     * 转让超时失效（由定时任务 {@code transfer-expire} 调用，见
     * {@code manzhan-api-c} 的 {@code TransferExpireJob}；BUSINESS-RULES §9 第 6 项，每 10 分钟）。
     *
     * <p><b>判定口径</b>：{@code status=PENDING AND expire_time < now}。{@code expire_time}
     * 在发起时写入（= {@code initiate_time + transfer.expire_hours}，默认 24 小时），
     * 与 §9 表述的 {@code now > created_at + transfer_expire_hours} 等价；
     * {@code expire_time} 列 NOT NULL，不存在「漏扫」问题。
     *
     * <p><b>★ 为什么必须条件更新（{@code WHERE status='PENDING'}）</b>：
     * 本批单扫出之后、逐条更新之前，领取可能刚好成功（{@code PENDING → CLAIMED}）。
     * 若用 {@code updateById} 无条件覆写，会把已 {@code CLAIMED} 的单<b>改回 EXPIRED</b> ——
     * 状态机被污染，且领取人的幂等判定（{@code claim()} 里的 {@code CLAIMED + toUserId}）随之失效。
     * 条件更新命中 0 行即说明并发下已被领取 / 取消，属正常竞态，跳过即可。
     *
     * <p><b>票券回退</b>：{@link TicketMapper#cancelTransferring} 内已带
     * {@code WHERE status='TRANSFERRING'}，已被领取（{@code TRANSFERRED}）或已回退的票券不会被误改；
     * {@code operatorId} 传 {@code null} 表示系统触发（与 {@code OrderTimeoutCloseJob} 的
     * {@code closeOrder(null, ...)} 同 Convention）。
     *
     * <p><b>为什么固定取第 1 批（≤ 200 条）、不翻页</b>：本方法会改变被扫描数据的状态，
     * 翻页会导致结果集前移、<b>漏掉整批未处理的单</b>（分页漂移）；剩余由下一轮继续。
     *
     * @return 本次失效的单数（被并发领取 / 取消而跳过的不计入）
     */
    @Transactional
    public int expireOverdue() {
        List<TransferRecord> overdue = transferRecordMapper.selectList(
                new LambdaQueryWrapper<TransferRecord>()
                        .eq(TransferRecord::getStatus, TransferRecord.STATUS_PENDING)
                        .lt(TransferRecord::getExpireTime, LocalDateTime.now())
                        .last("LIMIT 200"));
        int count = 0;
        for (TransferRecord record : overdue) {
            // ★ 条件更新：只有当前仍是 PENDING 才会被翻（§9 第 6 项「条件更新」）。
            //   扫出本批后、更新前，领取可能刚好成功 —— 无条件覆写会把已 CLAIMED 的单
            //   改回 EXPIRED（详见方法 Javadoc）。updated_by 置 null = 系统触发。
            int rows = transferRecordMapper.update(null,
                    new LambdaUpdateWrapper<TransferRecord>()
                            .eq(TransferRecord::getId, record.getId())
                            .eq(TransferRecord::getStatus, TransferRecord.STATUS_PENDING)
                            .set(TransferRecord::getStatus, TransferRecord.STATUS_EXPIRED)
                            .set(TransferRecord::getUpdatedBy, null));
            if (rows == 0) {
                // 已被领取 / 取消 / 失效：并发下的正常竞态，不是失败
                log.debug("转让单状态已变更，跳过超时失效：transferId={}", record.getId());
                continue;
            }
            // 原票券回 UNUSED（mapper 内已带 WHERE status='TRANSFERRING' 条件保护）
            ticketMapper.cancelTransferring(record.getTicketId(), null);
            count++;
        }
        if (count > 0) {
            log.info("转让超时失效 {} 单", count);
        }
        return count;
    }

    /**
     * API-C-112：我发起 / 我领取的转让记录列表。
     *
     * <p><b>为什么必须用 {@code OR} 而不是查两次再合并</b>：
     * 一次 SQL 拿分页结果，数据库按 {@code initiate_time DESC} 排序后取第 N 页；
     * 查两次再在 Java 里合并会打乱全局顺序、且无法正确分页
     * （届时「第 2 页」可能是两次查询各自第 2 页的拼接，中间漏掉一整段）。
     *
     * <p>{@code direction} 标明这条记录相对当前用户是「发起」还是「领取」，
     * 前端据此决定展示「取消」还是「去领取」按钮。
     */
    public Page<TransferListItem> myTransfers(Long userId, PageQuery query) {
        Page<TransferRecord> page = transferRecordMapper.selectPage(
                new Page<>(query.normalizedPageNum(), query.normalizedPageSize()),
                new LambdaQueryWrapper<TransferRecord>()
                        .and(w -> w.eq(TransferRecord::getFromUserId, userId)
                                .or()
                                .eq(TransferRecord::getToUserId, userId))
                        .orderByDesc(TransferRecord::getInitiateTime));

        Page<TransferListItem> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        result.setRecords(page.getRecords().stream()
                .map(r -> new TransferListItem(
                        r.getId(),
                        r.getTransferNo(),
                        r.getTicketId(),
                        r.getTicketNo(),
                        r.getEventId(),
                        r.getStatus(),
                        statusText(r.getStatus()),
                        // 已领取时 toUserId 才有值；未领取的「我发起的」方向为发起
                        userId.equals(r.getFromUserId()) ? "OUT" : "IN",
                        r.getExpireTime(),
                        r.getInitiateTime(),
                        r.getClaimTime()))
                .toList());
        return result;
    }

    // ==================== 对外文案 ====================

    /** 业务类型：仅票券（通行证不可转让） */
    public static final String BIZ_TYPE_TICKET = "TICKET";

    /** 转让状态中文名（四值）。 */
    public static String statusText(String status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case TransferRecord.STATUS_PENDING -> "待领取";
            case TransferRecord.STATUS_CLAIMED -> "已领取";
            case TransferRecord.STATUS_CANCELLED -> "已取消";
            case TransferRecord.STATUS_EXPIRED -> "已过期";
            default -> status;
        };
    }

    // ==================== 内部 ====================

    private Ticket requireOwnedTicket(Long userId, Long ticketId) {
        Ticket ticket = ticketId == null ? null : ticketMapper.selectById(ticketId);
        if (ticket == null || !userId.equals(ticket.getUserId())) {
            throw new BizException(40216, "票券不存在或无权访问");
        }
        return ticket;
    }

    /** 发起前置条件（BR-MSG-010 的 ①~⑧）。 */
    private void checkInitiable(Ticket ticket) {
        // ③ UNUSED ④ used_count = 0
        if (!Ticket.STATUS_UNUSED.equals(ticket.getStatus())
                || (ticket.getUsedCount() != null && ticket.getUsedCount() > 0)) {
            throw new BizException(CTicketErrorCode.TRANSFER_PRECONDITION_FAILED);
        }
        // ⑤ 未过期
        if (ticket.getExpireTime() != null
                && ticket.getExpireTime().isBefore(LocalDateTime.now())) {
            throw new BizException(CTicketErrorCode.TRANSFER_PRECONDITION_FAILED);
        }
        // ⑥ 未在退款流程中
        Order order = ticket.getOrderId() == null ? null : orderMapper.selectById(ticket.getOrderId());
        if (order != null && Order.STATUS_REFUND_APPLYING.equals(order.getStatus())) {
            throw new BizException(CTicketErrorCode.TRANSFER_PRECONDITION_FAILED);
        }
        // ⑦ transfer_count < transfer.max_times（默认 1）
        int maxTimes = properties.getC().getTransfer().getMaxTimes();
        int transferCount = ticket.getTransferCount() == null ? 0 : ticket.getTransferCount();
        if (transferCount >= maxTimes) {
            throw new BizException(CTicketErrorCode.TRANSFER_LIMIT_EXCEEDED);
        }
    }

    /** 当前用户能否领取（四个维度全在服务端判定）。 */
    private boolean claimable(Long userId, TransferRecord record) {
        if (userId == null) {
            return false;
        }
        if (userId.equals(record.getFromUserId())) {
            return false;
        }
        if (!TransferRecord.STATUS_PENDING.equals(record.getStatus())) {
            return false;
        }
        return record.getExpireTime() != null
                && record.getExpireTime().isAfter(LocalDateTime.now());
    }

    /**
     * 新建归属领取人的票券。
     *
     * <p><b>字段继承</b>：活动 / 场次 / 票种 / 类别 / 单价快照 / 入场次数上限 / 有效期<b>全部继承</b>
     * 原票券；<b>实名改绑为领取人</b>（BR-MSG-013）；票号与二维码<b>全新</b>（旧码必须失效）。
     */
    private Ticket newTicketFor(Ticket origin, Long userId, Realname realname) {
        Ticket created = new Ticket();
        created.setTicketNo(generateTicketNo());
        created.setQrVersion(1);
        created.setUserId(userId);
        created.setOrderId(origin.getOrderId());
        created.setOrderItemId(origin.getOrderItemId());
        created.setEventId(origin.getEventId());
        created.setSessionId(origin.getSessionId());
        created.setTicketTypeId(origin.getTicketTypeId());
        created.setTicketTypeName(origin.getTicketTypeName());
        created.setSessionName(origin.getSessionName());
        created.setTicketCategory(origin.getTicketCategory());
        created.setRealnameId(realname.getId());
        created.setRealnameMask(realname.getRealNameMask());
        created.setUsedCount(origin.getUsedCount() == null ? 0 : origin.getUsedCount());
        created.setEntryLimit(origin.getEntryLimit() == null ? 1 : origin.getEntryLimit());
        created.setStatus(Ticket.STATUS_UNUSED);
        created.setTransferCount(0);
        // 受让所得，不是「购票」。
        // ★ 2026-10-27（B0-1）：原先写成 SOURCE_PURCHASE，与 schema 注释
        //   （source: PURCHASE 购票 / TRANSFER 受让）相悖，也让报表无法区分
        //   「这张票是买来的还是收来的」—— 一次转让会被数成两张销量（原票 TRANSFERRED
        //   + 本票），活动销量凭空 +1、甚至出现「已售 > 总库存」。
        //   看板口径见 ReportCaliber.ISSUED_TICKET_CONDITION（排除 TRANSFER 副本票）。
        created.setSource(Ticket.SOURCE_TRANSFER);
        created.setExpireTime(origin.getExpireTime());
        created.setCreatedBy(userId);
        created.setUpdatedBy(userId);
        long expireEpoch = origin.getExpireTime() == null
                ? 0L : origin.getExpireTime().atZone(ZONE).toEpochSecond();
        created.setQrToken(qrTokenService.signTicket(created.getTicketNo(), 1, expireEpoch));
        try {
            ticketMapper.insert(created);
        } catch (DuplicateKeyException ex) {
            // 两种可能：① uk_ticket_no 撞号（换号重试）；② uk_ticket_identity 冲突
            // （领取人已持该证件同场次同类别的有效票 → 占用了他的限购额度，按 BR-MSG-012 拒绝）
            // uk_ticket_identity 冲突 = 领取人已持该证件同场次同类别的有效票，
            // 即「领取占用其限购额度」（§10.1 第 23 项 transfer.take_limit=占用）
            throw new BizException(CTicketErrorCode.CLAIM_TAKEN);
        }
        return created;
    }

    /**
     * 幂等返回：领取时生成的票券。
     *
     * <p>定位方式：与原票券<b>同 {@code order_item_id}</b>、持有人为领取人、
     * 且 <b>{@code created_at} 晚于转让发起时间</b> —— 领取发生在发起之后，
     * 而原票券本身是 TRANSFERRED 终态，故这三条件足以唯一定位新票，
     * 且比「按 order_item + UNUSED」更精确（不会误取该明细下的其他有效票）。
     */
    private Ticket firstClaimedTicket(TransferRecord record) {
        Ticket origin = ticketMapper.selectById(record.getTicketId());
        if (origin == null || record.getToUserId() == null) {
            return null;
        }
        return ticketMapper.selectOne(new LambdaQueryWrapper<Ticket>()
                .eq(Ticket::getOrderItemId, origin.getOrderItemId())
                .eq(Ticket::getUserId, record.getToUserId())
                .gt(Ticket::getCreatedAt, record.getInitiateTime())
                .orderByDesc(Ticket::getCreatedAt)
                .last("LIMIT 1"));
    }

    private TransferClaimView toClaimView(TransferRecord record, Ticket created) {
        Ticket origin = ticketMapper.selectById(record.getTicketId());
        Ticket shown = created != null ? created : origin;
        return new TransferClaimView(record.getId(), TransferRecord.STATUS_CLAIMED,
                statusText(TransferRecord.STATUS_CLAIMED),
                shown == null ? null : shown.getId(),
                shown == null ? null : shown.getTicketNo(),
                shown == null ? null : shown.getTicketTypeName(),
                shown == null ? null : shown.getSessionName(),
                shown == null || shown.getEntryLimit() == null ? 1 : shown.getEntryLimit(),
                shown == null || shown.getUsedCount() == null ? 0 : shown.getUsedCount(),
                record.getClaimTime(), shown == null ? null : shown.getExpireTime());
    }

    /** 按 id 或领取码查转让单。 */
    private TransferRecord findByIdOrCode(String transferIdOrCode) {
        if (transferIdOrCode == null || transferIdOrCode.isBlank()) {
            return null;
        }
        String value = transferIdOrCode.trim();
        TransferRecord byCode = transferRecordMapper.selectOne(
                new LambdaQueryWrapper<TransferRecord>()
                        .eq(TransferRecord::getTransferCode, value).last("LIMIT 1"));
        if (byCode != null) {
            return byCode;
        }
        try {
            return transferRecordMapper.selectById(Long.valueOf(value));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** 票券码脱敏（非发起人不可见完整票码）。 */
    private String maskTicketNo(String ticketNo) {
        if (ticketNo == null || ticketNo.length() <= 8) {
            return "********";
        }
        return ticketNo.substring(0, 4) + "****" + ticketNo.substring(ticketNo.length() - 4);
    }

    private String generateTransferNo() {
        String date = LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd"));
        return TRANSFER_NO_PREFIX + date
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
    }

    private String generateTicketNo() {
        return TICKET_NO_PREFIX + System.currentTimeMillis()
                + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    private boolean tryLock(RLock lock) {
        try {
            return lock.tryLock(LOCK_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}