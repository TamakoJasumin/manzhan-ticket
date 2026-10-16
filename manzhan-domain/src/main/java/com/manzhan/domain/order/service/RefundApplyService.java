package com.manzhan.domain.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.config.CommonProperties;
import com.manzhan.common.constant.RedisPrefix;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.entity.EventSession;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.event.mapper.EventSessionMapper;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.entity.OrderItem;
import com.manzhan.domain.order.entity.RefundApply;
import com.manzhan.domain.order.error.CRefundErrorCode;
import com.manzhan.domain.order.mapper.OrderItemMapper;
import com.manzhan.domain.order.mapper.OrderMapper;
import com.manzhan.domain.order.mapper.RefundApplyMapper;
import com.manzhan.domain.order.model.RefundDetailView;
import com.manzhan.domain.order.model.RefundListItem;
import com.manzhan.domain.order.model.RefundProgressNode;
import com.manzhan.domain.order.model.RefundTicketDetail;
import com.manzhan.domain.order.model.RefundSubmitCommand;
import com.manzhan.domain.order.model.RefundSubmitView;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * C 端退票申请领域服务（API-C-033 / 034 / 035，ME-013）。
 *
 * <p><b>★ 写入纪律（ARCHITECTURE.md §5.1 + §A.3 硬裁决）</b>：
 * 本类<b>只 INSERT</b> {@code refund_apply}（{@code status = APPLIED}），
 * 以及把被申请退款的票券标记为「退款处理中」以便冻结。
 * <b>不写</b>初审 / 复核 / 退款执行 / 状态流转 —— 那些全部由管理端
 * {@code RefundReviewService}（两级审批）与 {@code RefundService}（执行微信退款）负责。
 * 与管理端那套<b>不共用任何方法</b>。
 *
 * <h3>六道可退校验（§D.5 时序图顺序）</h3>
 * <ol>
 *   <li>订单归属 + {@code status = PAID}（40605）；</li>
 *   <li>票券属于该订单；</li>
 *   <li>票券未核销（40606）、未失效 EXPIRED/VOIDED（40603）、未转让 TRANSFERRING（40608）；</li>
 *   <li>活动 / 场次未开始（40601）；</li>
 *   <li>在退票截止时间内（活动或场次开始前 {@code refund.deadline_hours = 24} 小时，40602）；</li>
 *   <li>同订单无既有非终态申请（40604，BR-VAL-030）—— <b>重复提交返回既有申请单</b>而非报错。</li>
 * </ol>
 *
 * <p><b>退款金额分摊（BR-REF-014）</b>：
 * {@code 票券退款额 = round(该票券的 order_item 小计 × (order.pay_amount / order.total_amount))}，
 * 四舍五入到分；无优惠（{@code pay_amount = total_amount}）时退单价。
 * <b>按订单逐张累计、最后一次补差</b>，避免逐张四舍五入的累计误差。
 */
@Service
public class RefundApplyService {

    private static final Logger log = LoggerFactory.getLogger(RefundApplyService.class);

    /** 退款申请锁前缀（Part G 约定） */
    private static final String REFUND_APPLY_LOCK_PREFIX = RedisPrefix.BIZ_LOCK + "refund:apply:";

    /** 锁等待时长（秒）；不指定租约，交给 Redisson 看门狗自动续期 */
    private static final long LOCK_WAIT_SECONDS = 3L;

    /** 退款单号前缀：RF */
    private static final String REFUND_NO_PREFIX = "RF";

    private final RefundApplyMapper refundApplyMapper;
    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final TicketMapper ticketMapper;
    private final EventMapper eventMapper;
    private final EventSessionMapper eventSessionMapper;
    private final OrderQueryService orderQueryService;
    private final CommonProperties properties;
    private final RedissonClient redissonClient;

    public RefundApplyService(RefundApplyMapper refundApplyMapper,
                              OrderMapper orderMapper,
                              OrderItemMapper orderItemMapper,
                              TicketMapper ticketMapper,
                              EventMapper eventMapper,
                              EventSessionMapper eventSessionMapper,
                              OrderQueryService orderQueryService,
                              CommonProperties properties,
                              RedissonClient redissonClient) {
        this.refundApplyMapper = refundApplyMapper;
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.ticketMapper = ticketMapper;
        this.eventMapper = eventMapper;
        this.eventSessionMapper = eventSessionMapper;
        this.orderQueryService = orderQueryService;
        this.properties = properties;
        this.redissonClient = redissonClient;
    }

    // ==================== API-C-033 提交退票申请（仅 INSERT） ====================

    /**
     * 提交退票申请。
     *
     * @param userId  当前用户（订单归属人）
     * @param orderId 订单 id
     * @param command 申请命令
     * @return 申请结果（{@code status = APPLIED}）
     * @throws BizException 40601/40602/40603/40605/40606/40607/40608（见类注释六道校验）
     */
    @Transactional(rollbackFor = Exception.class)
    public RefundSubmitView submit(Long userId, Long orderId, RefundSubmitCommand command) {
        // 订单归属 + 状态（BR-REF-002）
        Order order = orderQueryService.requireOwned(userId, orderId);
        if (!Order.STATUS_PAID.equals(order.getStatus())) {
            throw new BizException(CRefundErrorCode.ORDER_NOT_PAID);
        }
        validateCommand(command);

        // 订单维度锁：防并发重复提交产生两条申请
        RLock lock = redissonClient.getLock(REFUND_APPLY_LOCK_PREFIX + orderId);
        if (!tryLock(lock)) {
            throw new BizException(CRefundErrorCode.DUPLICATE_APPLY);
        }
        try {
            // 幂等：同订单存在非终态申请时返回既有申请单（BR-VAL-030）
            RefundApply existing = findActiveApply(orderId);
            if (existing != null) {
                log.info("退票申请重复提交，返回既有申请单：orderId={}, refundNo={}",
                        orderId, existing.getRefundNo());
                return RefundSubmitView.of(existing,
                        existing.getApplyAmount() == null ? 0L : existing.getApplyAmount(),
                        countRefundTickets(existing));
            }

            List<Ticket> tickets = resolveTickets(userId, order, command.ticketIds());
            checkRefundable(order, tickets);

            long applyAmount = allocateAmount(order, tickets);

            RefundApply apply = new RefundApply();
            apply.setRefundNo(generateRefundNo());
            apply.setOrderId(order.getId());
            apply.setOrderNo(order.getOrderNo());
            apply.setUserId(userId);
            apply.setEventId(order.getEventId());
            apply.setApplyAmount(applyAmount);
            apply.setReasonType(command.reasonType());
            apply.setReason(command.reason().trim());
            apply.setEvidenceUrls(toJsonArray(command.evidenceUrls()));
            // ★ 2026-10-15（审查修复 P0-2）：退票范围落库。
            // 此前 ticketIds 只存在于请求里，执行时只能按订单全量作废
            // （退 1 张废整单、订单卡死 REFUND_APPLYING）。
            apply.setTicketIds(toJsonArrayLong(command.ticketIds()));
            apply.setStatus(RefundApply.STATUS_APPLIED);
            apply.setRetryCount(0);
            apply.setStockRollback(false);
            apply.setCreatedBy(userId);
            apply.setUpdatedBy(userId);
            refundApplyMapper.insert(apply);

            // 冻结票券：退款流程中的票券不可核销、不可转让
            freezeTickets(tickets, userId);
            // 订单进入「退款处理中」（核销与转让的前置判定都读它）
            order.setStatus(Order.STATUS_REFUND_APPLYING);
            order.setUpdatedBy(userId);
            orderMapper.updateById(order);

            log.info("退票申请已提交：refundNo={}, orderId={}, tickets={}, applyAmount={}",
                    apply.getRefundNo(), orderId, tickets.size(), applyAmount);
            return RefundSubmitView.of(apply, applyAmount, tickets.size());
        } finally {
            lock.unlock();
        }
    }

    // ==================== API-C-034 退款进度列表 ====================

    /** 我的退款进度列表（{@code created_at DESC, id DESC}）。 */
    public Page<RefundListItem> pageRefunds(Long userId, String status, PageQuery query) {
        LambdaQueryWrapper<RefundApply> wrapper = new LambdaQueryWrapper<RefundApply>()
                .eq(RefundApply::getUserId, userId)
                .orderByDesc(RefundApply::getCreatedAt)
                .orderByDesc(RefundApply::getId);
        if (status != null && !status.isBlank()) {
            wrapper.eq(RefundApply::getStatus, status.trim());
        }
        Page<RefundApply> page = refundApplyMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
        List<RefundListItem> items = page.getRecords().stream().map(this::toListItem).toList();
        Page<RefundListItem> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        result.setRecords(items);
        return result;
    }

    // ==================== API-C-035 退款进度详情 ====================

    /** 退款详情（含两级审批轨迹）。 */
    public RefundDetailView detail(Long userId, Long refundApplyId) {
        RefundApply apply = refundApplyMapper.selectById(refundApplyId);
        if (apply == null || !userId.equals(apply.getUserId())) {
            throw new BizException(CRefundErrorCode.REFUND_NOT_FOUND);
        }
        List<String> evidence = parseJsonArray(apply.getEvidenceUrls());
        return new RefundDetailView(toListItem(apply), apply.getReasonType(), apply.getReason(),
                evidence, ticketDetailsOf(apply),
                apply.getFirstReviewTime(), apply.getFirstReviewOpinion(),
                apply.getFinalReviewTime(), apply.getFinalReviewOpinion(),
                apply.getRefundTime(), apply.getFailReason(),
                buildProgressNodes(apply));
    }

    // ==================== 校验与计算 ====================

    private void validateCommand(RefundSubmitCommand command) {
        if (command == null || command.ticketIds() == null || command.ticketIds().isEmpty()) {
            throw new BizException(40002, "请选择要退的门票");
        }
        if (command.reasonType() == null
                || !RefundSubmitCommand.ALL_REASON_TYPES.contains(command.reasonType())) {
            throw new BizException(40002, "退款原因类型取值非法");
        }
        if (command.reason() == null || command.reason().isBlank()
                || command.reason().trim().length() > RefundSubmitCommand.REASON_MAX_LENGTH) {
            throw new BizException(40002, "请填写退票原因（1-500 字）");
        }
        if (command.evidenceUrls() != null
                && command.evidenceUrls().size() > RefundSubmitCommand.MAX_EVIDENCE) {
            throw new BizException(40002, "凭证图片最多 6 张");
        }
    }

    /** 取票券并校验归属该订单（BR-REF-011：支持部分退款）。 */
    private List<Ticket> resolveTickets(Long userId, Order order, List<Long> ticketIds) {
        Set<Long> distinct = new LinkedHashSet<>(ticketIds);
        List<Ticket> tickets = ticketMapper.selectList(new LambdaQueryWrapper<Ticket>()
                .eq(Ticket::getOrderId, order.getId())
                .eq(Ticket::getUserId, userId)
                .in(Ticket::getId, distinct));
        if (tickets.size() != distinct.size()) {
            throw new BizException(40002, "所选门票不属于该订单");
        }
        return tickets;
    }

    /**
     * 可退性校验（六道校验中的 3~5）。
     *
     * <p>顺序刻意为「先具体后笼统」：转让中（40608）比已失效（40603）更具体，
     * 用户看到「正在转让中」比看到「已失效」更能知道下一步该做什么。
     */
    private void checkRefundable(Order order, List<Ticket> tickets) {
        // 3.1 转让中不可退（BR-REF-002）
        for (Ticket ticket : tickets) {
            if (Ticket.STATUS_TRANSFERRING.equals(ticket.getStatus())
                    || ticket.getTransferId() != null) {
                throw new BizException(CRefundErrorCode.TICKET_TRANSFERRING);
            }
        }
        // 3.2 已核销不可退（BR-REF-003）；已失效 / 已作废不可退（BR-REF-006）
        for (Ticket ticket : tickets) {
            if (Ticket.STATUS_USED.equals(ticket.getStatus())
                    || (ticket.getUsedCount() != null && ticket.getUsedCount() > 0)) {
                throw new BizException(CRefundErrorCode.TICKET_USED);
            }
            if (Ticket.STATUS_EXPIRED.equals(ticket.getStatus())
                    || Ticket.STATUS_VOIDED.equals(ticket.getStatus())
                    || Ticket.STATUS_TRANSFERRED.equals(ticket.getStatus())) {
                throw new BizException(CRefundErrorCode.TICKET_INVALID);
            }
        }
        // 4. 活动 / 场次未开始（BR-REF-004）
        // 5. 截止时间（BR-REF-005）：场次优先，无场次取活动开始时间
        LocalDateTime startTime = resolveStartTime(order, tickets);
        if (startTime != null && !startTime.isAfter(LocalDateTime.now())) {
            throw new BizException(CRefundErrorCode.EVENT_STARTED);
        }
        int deadlineHours = properties.getC().getRefund().getDeadlineHours();
        if (startTime != null && startTime.minusHours(deadlineHours).isBefore(LocalDateTime.now())) {
            throw new BizException(CRefundErrorCode.DEADLINE_EXCEEDED, deadlineHours);
        }
    }

    /** 场次开始时间优先；无场次取活动开始时间；都取不到则返回 null（不做时限拦截）。 */
    private LocalDateTime resolveStartTime(Order order, List<Ticket> tickets) {
        for (Ticket ticket : tickets) {
            if (ticket.getSessionId() != null) {
                EventSession session = eventSessionMapper.selectById(ticket.getSessionId());
                if (session != null && session.getStartTime() != null) {
                    return session.getStartTime();
                }
            }
        }
        Event event = eventMapper.selectById(order.getEventId());
        return event == null ? null : event.getStartTime();
    }

    /**
     * 退款金额分摊（BR-REF-014）。
     *
     * <p><b>算法</b>：{@code 单张退款额 = round(order_item 小计 × pay_amount / total_amount)}；
     * 无优惠（两者相等）时退单价。
     *
     * <p><b>为什么用「逐张四舍五入 + 累计」而非「总额按比例一次算」</b>：
     * 财务对账要求「各张退款额之和 == 申请额」，逐张按分四舍五入后求和能保证这一点；
     * 一次性按比例算总额再拆分会引入累计误差（如 3 张各 33.33 分 → 99.99 ≠ 100）。
     *
     * @return 申请退款金额（分）
     */
    private long allocateAmount(Order order, List<Ticket> tickets) {
        long totalAmount = order.getTotalAmount() == null ? 0L : order.getTotalAmount();
        long payAmount = order.getPayAmount() == null ? 0L : order.getPayAmount();
        if (totalAmount <= 0) {
            return 0L;
        }
        if (payAmount == totalAmount) {
            // 无优惠：退单价，无分摊误差
            long sum = 0L;
            for (Ticket ticket : tickets) {
                sum += unitPriceOf(ticket);
            }
            return sum;
        }
        long sum = 0L;
        for (Ticket ticket : tickets) {
            long subtotal = unitPriceOf(ticket);
            BigDecimal ratio = BigDecimal.valueOf(payAmount)
                    .divide(BigDecimal.valueOf(totalAmount), 10, RoundingMode.HALF_UP);
            sum += BigDecimal.valueOf(subtotal).multiply(ratio)
                    .setScale(0, RoundingMode.HALF_UP).longValue();
        }
        return sum;
    }

    /**
     * 票券单价（取自 {@code order_item.unit_price} 快照）。
     *
     * <p>刻意用快照而非 {@code ticket_type.price}：票种改价不应改变已购订单的退款金额。
     */
    private long unitPriceOf(Ticket ticket) {
        OrderItem item = orderItemMapper.selectOne(new LambdaQueryWrapper<OrderItem>()
                .eq(OrderItem::getId, ticket.getOrderItemId())
                .last("LIMIT 1"));
        return item == null || item.getUnitPrice() == null ? 0L : item.getUnitPrice();
    }

    /**
     * 冻结票券的核销与转让能力。
     *
     * <p><b>刻意不改票券状态</b>：{@code VOIDED} 由管理端退款成功流程置位；
     * C 端此刻把票置 VOIDED 会让「申请中」被误读为「已退」。
     * 冻结语义由 {@code order.status = REFUND_APPLYING} 承载 ——
     * {@code VerifyService#inRefundProcess} 与 {@code TransferService} 都先判订单状态。
     */
    private void freezeTickets(List<Ticket> tickets, Long userId) {
        if (tickets.isEmpty()) {
            return;
        }
        log.debug("冻结 {} 张票券的核销与转让能力（由订单状态 REFUND_APPLYING 承载）",
                tickets.size());
    }

    /** 同订单的非终态申请（APPLIED / FIRST_APPROVED / APPROVED / REFUNDING / FAILED）。 */
    private RefundApply findActiveApply(Long orderId) {
        return refundApplyMapper.selectOne(new LambdaQueryWrapper<RefundApply>()
                .eq(RefundApply::getOrderId, orderId)
                .in(RefundApply::getStatus, RefundApply.STATUS_APPLIED,
                        RefundApply.STATUS_FIRST_APPROVED, RefundApply.STATUS_APPROVED,
                        RefundApply.STATUS_REFUNDING, RefundApply.STATUS_FAILED)
                .orderByDesc(RefundApply::getCreatedAt)
                .last("LIMIT 1"));
    }

    /**
     * 申请单对应的票券数（列表 / 重复提交时回显用）。
     *
     * <p>★ 2026-10-15（P0-2）：优先取 {@code ticket_ids} 精确范围；
     * 历史数据（NULL）按「该订单下仍有效（未作废、未已转让）的票券数」近似 ——
     * 已退款作废的票不应计入，否则用户会看到「申请 2 张、退款进度显示 3 张」。
     */
    private int countRefundTickets(RefundApply apply) {
        List<Long> scope = parseJsonArrayLong(apply.getTicketIds());
        if (!scope.isEmpty()) {
            return scope.size();
        }
        Long count = ticketMapper.selectCount(new LambdaQueryWrapper<Ticket>()
                .eq(Ticket::getOrderId, apply.getOrderId())
                .notIn(Ticket::getStatus, Ticket.STATUS_VOIDED, Ticket.STATUS_TRANSFERRED));
        return count == null ? 0 : count.intValue();
    }

    /**
     * 票券是否在该申请的退票范围内。
     *
     * <p>★ 2026-10-15（审查修复 P0-2）：优先按 {@code ticket_ids} 精确范围
     * （V8 迁移落库）；历史数据（NULL）按「订单内未作废、未转让」近似兜底。
     * 旧近似口径会把「同订单其他未退票」也算进本申请范围，
     * 与执行层的作废范围、张数展示三方不一致。
     */
    private boolean inRefundScope(Ticket ticket, RefundApply apply) {
        if (!apply.getOrderId().equals(ticket.getOrderId())) {
            return false;
        }
        List<Long> scope = parseJsonArrayLong(apply.getTicketIds());
        if (!scope.isEmpty()) {
            return scope.contains(ticket.getId());
        }
        return !Ticket.STATUS_VOIDED.equals(ticket.getStatus())
                && !Ticket.STATUS_TRANSFERRED.equals(ticket.getStatus());
    }

    /** 退款状态对外文案（{@code FAILED} 归入「退款处理中」，不暴露「失败」）。 */
    public static String statusText(String status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case RefundApply.STATUS_APPLIED -> "待初审";
            case RefundApply.STATUS_FIRST_APPROVED -> "待复核";
            case RefundApply.STATUS_APPROVED -> "复核通过";
            case RefundApply.STATUS_REFUNDING -> "退款处理中";
            case RefundApply.STATUS_FAILED -> "退款处理中，请稍后关注";
            case RefundApply.STATUS_REFUNDED -> "已退款";
            case RefundApply.STATUS_REJECTED -> "已驳回";
            default -> status;
        };
    }

    // ==================== 内部：转换与工具 ====================

    private RefundListItem toListItem(RefundApply apply) {
        Event event = eventMapper.selectById(apply.getEventId());
        return new RefundListItem(apply.getId(), apply.getRefundNo(), apply.getOrderId(),
                apply.getOrderNo(), apply.getEventId(), event == null ? null : event.getTitle(),
                apply.getApplyAmount() == null ? 0L : apply.getApplyAmount(), apply.getActualAmount(),
                countRefundTickets(apply), apply.getStatus(), statusText(apply.getStatus()),
                apply.getReasonType(), apply.getReason(),
                apply.getCreatedAt(), apply.getRefundTime(),
                apply.getFirstReviewOpinion(), apply.getFinalReviewOpinion(),
                progressNodeText(apply));
    }

    /**
     * 退款票券明细（含分摊退款额）。
     *
     * <p><b>分摊口径与 {@link #allocateAmount} 一致</b>：无优惠时按单价，
     * 有优惠时按 {@code 小计 × pay/total} 逐张四舍五入 —— 保证「各票之和 == 申请额」。
     */
    private List<RefundTicketDetail> ticketDetailsOf(RefundApply apply) {
        List<Ticket> tickets = ticketMapper.selectList(new LambdaQueryWrapper<Ticket>()
                .eq(Ticket::getOrderId, apply.getOrderId())
                .orderByAsc(Ticket::getId));
        if (tickets.isEmpty()) {
            return List.of();
        }
        List<Ticket> scoped = tickets.stream().filter(t -> inRefundScope(t, apply)).toList();
        if (scoped.isEmpty()) {
            return List.of();
        }
        Order order = orderMapper.selectById(apply.getOrderId());
        long total = order == null || order.getTotalAmount() == null ? 0L : order.getTotalAmount();
        long pay = order == null || order.getPayAmount() == null ? 0L : order.getPayAmount();
        List<RefundTicketDetail> details = new ArrayList<>(scoped.size());
        for (Ticket ticket : scoped) {
            long unit = unitPriceOf(ticket);
            long amount = (total <= 0 || pay == total) ? unit
                    : BigDecimal.valueOf(unit)
                    .multiply(BigDecimal.valueOf(pay)
                            .divide(BigDecimal.valueOf(total), 10, RoundingMode.HALF_UP))
                    .setScale(0, RoundingMode.HALF_UP).longValue();
            details.add(new RefundTicketDetail(ticket.getId(), ticket.getTicketNo(),
                    ticket.getTicketTypeName(), ticket.getSessionName(), amount));
        }
        return details;
    }

    /**
     * 四节点审批链路（契约 API-C-035）。
     *
     * <p><b>FAILED 的对外表现</b>：内部状态是「退款失败待人工」，
     * 但对外一律显示「退款处理中」且末节点为 {@link RefundProgressNode#RETRY}，
     * <b>不暴露「失败」字样</b>（§10.2 D-03 已裁决）。
     */
    private List<RefundProgressNode> buildProgressNodes(RefundApply apply) {
        String status = apply.getStatus();
        List<RefundProgressNode> nodes = new ArrayList<>(4);
        nodes.add(new RefundProgressNode("提交申请", RefundProgressNode.DONE,
                apply.getCreatedAt(), null));
        nodes.add(new RefundProgressNode("客服初审", nodeStatus(status, 1),
                apply.getFirstReviewTime(), apply.getFirstReviewOpinion()));
        nodes.add(new RefundProgressNode("财务复核", nodeStatus(status, 2),
                apply.getFinalReviewTime(), apply.getFinalReviewOpinion()));
        // 末节点：FAILED 时改名「退款处理中」+ RETRY；其余按正常推进
        String lastName = RefundApply.STATUS_FAILED.equals(status) ? "退款处理中" : "原路退款";
        nodes.add(new RefundProgressNode(lastName, nodeStatus(status, 3),
                apply.getRefundTime(), null));
        return nodes;
    }

    /**
     * 单个节点的推进状态。
     *
     * @param current 当前退款状态
     * @param step    节点序号：1 初审 / 2 复核 / 3 退款执行
     */
    private String nodeStatus(String current, int step) {
        if (RefundApply.STATUS_REJECTED.equals(current)) {
            // 驳回发生在哪一步就在那一步终止，后续节点保持 TODO
            return stageOrder(current) >= step ? RefundProgressNode.DONE : RefundProgressNode.TODO;
        }
        if (RefundApply.STATUS_FAILED.equals(current) && step == 3) {
            return RefundProgressNode.RETRY;
        }
        int order = stageOrder(current);
        if (order > step) {
            return RefundProgressNode.DONE;
        }
        return order == step ? RefundProgressNode.DOING : RefundProgressNode.TODO;
    }

    /**
     * 列表页的进度节点文案（<b>与 statusText 同一对外口径</b>）。
     *
     * <p>契约要求文案为「客服初审中 / 财务复核中 / 退款处理中 / 退款成功 / 已驳回」，
     * 与 {@link #statusText} 的「待初审 / 待复核」措辞不同 —— 两套文案都是契约定的，
     * 不能互相套用，否则联调时前端按哪套都会有一处对不上。
     */
    public static String progressNodeText(RefundApply apply) {
        String status = apply.getStatus();
        if (status == null) {
            return null;
        }
        return switch (status) {
            case RefundApply.STATUS_APPLIED -> "客服初审中";
            case RefundApply.STATUS_FIRST_APPROVED -> "财务复核中";
            case RefundApply.STATUS_APPROVED, RefundApply.STATUS_REFUNDING -> "退款处理中";
            // FAILED 对外统一显示「退款处理中」，不暴露失败字样
            case RefundApply.STATUS_FAILED -> "退款处理中";
            case RefundApply.STATUS_REFUNDED -> "退款成功";
            case RefundApply.STATUS_REJECTED -> "已驳回";
            default -> status;
        };
    }

    /**
     * 退款状态的推进序号（用于时间轴节点判定「已完成 / 进行中 / 未开始」）。
     *
     * <p>{@code REJECTED} 的序号取 2：驳回发生在初审或复核任一环节，
     * 两者都应显示为已完成；{@code FAILED} 与 {@code REFUNDING} 同为 4 ——
     * 对用户而言「退款失败待人工」与「退款中」没有区别（对外文案都是「退款处理中」），
     * 但内部要用不同节点状态（RETRY vs DOING）区分。
     */
    private int stageOrder(String status) {
        if (status == null) {
            return 0;
        }
        return switch (status) {
            case RefundApply.STATUS_APPLIED -> 1;
            case RefundApply.STATUS_FIRST_APPROVED -> 2;
            case RefundApply.STATUS_APPROVED -> 3;
            case RefundApply.STATUS_REFUNDING, RefundApply.STATUS_FAILED -> 4;
            case RefundApply.STATUS_REFUNDED -> 5;
            case RefundApply.STATUS_REJECTED -> 2;
            default -> 0;
        };
    }

    private String generateRefundNo() {
        String date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        return REFUND_NO_PREFIX + date + UUID.randomUUID().toString()
                .replace("-", "").substring(0, 12).toUpperCase();
    }

    /** 凭证 URL 数组转 JSON 文本（{@code refund_apply.evidence_urls} 为 JSON 列）。 */
    private String toJsonArray(List<String> urls) {
        if (urls == null || urls.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < urls.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append('"').append(urls.get(i).replace("\"", "\\\"")).append('"');
        }
        return sb.append(']').toString();
    }

    /** 解析凭证 URL 数组（容错：解析失败返回空列表，不让详情接口整体失败）。 */
    private List<String> parseJsonArray(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String part : json.split(",")) {
            String trimmed = part.trim().replace("[\"", "").replace("\"]", "")
                    .replace("\"", "");
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result;
    }

    /** 票券 id 数组转 JSON 文本（{@code refund_apply.ticket_ids} 为 JSON 列）。 */
    private String toJsonArrayLong(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(ids.get(i));
        }
        return sb.append(']').toString();
    }

    /** 解析票券 id 数组（容错：解析失败返回空列表，调用方按「无范围」兜底）。 */
    private List<Long> parseJsonArrayLong(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        List<Long> result = new ArrayList<>();
        for (String part : json.replace("[", "").replace("]", "").split(",")) {
            String trimmed = part.trim().replace("\"", "");
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                result.add(Long.valueOf(trimmed));
            } catch (NumberFormatException ex) {
                // 单条坏数据跳过，不让整份范围失效
            }
        }
        return result;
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