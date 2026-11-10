package com.manzhan.domain.order.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.integration.wx.WxPayProvider;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.entity.RefundApply;
import com.manzhan.domain.order.mapper.OrderMapper;
import com.manzhan.domain.order.mapper.RefundApplyMapper;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 退款<b>执行</b>领域服务（REF-05，BR-REF 系列）。
 *
 * <h3>★ 2026-10-14 新建：补上退了「审批 → 执行」之间的断点</h3>
 * <p>此前链路止于 {@code APPROVED}：{@link RefundReviewService} 把退款单推到「已批准」后，
 * 没有任何代码调用过 {@code WxPayProvider#refund}（全项目零调用）。
 * 本服务补上这一段，形成完整闭环：
 *
 * <pre>
 *   APPROVED ──执行──▶ REFUNDING ──微信返回终态──▶ REFUNDED
 *                          │
 *                          └──失败（可重试）──▶ retry_count+1，保持 REFUNDING
 *                                                    │
 *                                         重试耗尽 ──▶ FAILED（由 RefundRetryJob 判定）
 * </pre>
 *
 * <h3>四个关键设计</h3>
 * <ol>
 *   <li><b>幂等</b>：以 {@code refund_apply.out_refund_no} 为业务幂等键
 *       （对应唯一索引 {@code uk_refund_no}）。执行前先 {@code queryRefund} 查一次，
 *       已成功则直接推进终态，不重复发起。</li>
 *   <li><b>锁与事务分离</b>：Redisson 锁在事务<b>外</b>（{@link #execute}），
 *       事务在锁<b>内</b>（{@link #executeInTransaction}）。
 *       反之会导致「锁已释放但事务未提交」，另一线程读到旧状态后重复退款。
 *       自注入（{@code ObjectProvider}）是为了让 {@code @Transactional} 真的生效
 *       —— 同类内部调用走不到代理，注解会静默失效（本项目 {@code SignupService} 同款做法）。</li>
 *   <li><b>不在审批事务里调外部支付</b>：终审 {@code @Transactional} 方法内只改状态，
 *       真正的 HTTP 调用挪到事务提交后（afterCommit）。理由：微信接口可能耗时数百毫秒甚至超时，
 *       把它放进审批事务会长时间持有 refund_apply 的行锁与数据库连接。</li>
 *   <li><b>库存不回滚</b>：沿用项目既有口径 {@code refund_rollback_stock=false}
 *       （展会类：票退了也不再放出来卖）。{@code stockRollback} 恒记 {@code false}。</li>
 * </ol>
 *
 * <h3>票券作废与 {@code dedup_key}</h3>
 * <p>退款成功后把该订单下 <b>UNUSED / USED</b> 状态的票券置为 {@code VOIDED}
 * （{@code void_reason=REFUND}）。{@code ticket.dedup_key} 是 <b>STORED 生成列</b>，
 * 其公式只在状态为 {@code UNUSED/USED/TRANSFERRING/TRANSFERRED} 时非 NULL，
 * <b>状态改为 VOIDED 后生成列自动变 NULL</b>，从而自动释放「一证一票」的限购额度 ——
 * 无需也不应手工更新该列（生成列不可直接写）。
 */
@Service
public class RefundExecuteService {

    private static final Logger log = LoggerFactory.getLogger(RefundExecuteService.class);

    /** 执行锁前缀：同一退款单同时只允许一个执行者。 */
    private static final String EXECUTE_LOCK_KEY = "biz:lock:refund:execute:";

    /** 微信退款成功态。 */
    public static final String WX_STATUS_SUCCESS = "SUCCESS";

    /** 微信退款受理中（异步处理，需要后续轮询）。 */
    public static final String WX_STATUS_PROCESSING = "PROCESSING";

    /** {@code fail_reason} 的写入长度上限（超出截断，避免 DB 报错吞掉真实原因）。 */
    private static final int FAIL_REASON_MAX_LEN = 500;

    private final RefundApplyMapper refundApplyMapper;
    private final OrderMapper orderMapper;
    private final TicketMapper ticketMapper;
    private final WxPayProvider wxPayProvider;
    private final RedissonClient redissonClient;
    /** 自注入：仅为让同类的 {@code @Transactional} 方法走代理生效（见类注释 2）。 */
    private final ObjectProvider<RefundExecuteService> selfProvider;

    public RefundExecuteService(RefundApplyMapper refundApplyMapper,
                                OrderMapper orderMapper,
                                TicketMapper ticketMapper,
                                WxPayProvider wxPayProvider,
                                RedissonClient redissonClient,
                                ObjectProvider<RefundExecuteService> selfProvider) {
        this.refundApplyMapper = refundApplyMapper;
        this.orderMapper = orderMapper;
        this.ticketMapper = ticketMapper;
        this.wxPayProvider = wxPayProvider;
        this.redissonClient = redissonClient;
        this.selfProvider = selfProvider;
    }

    /**
     * 执行退款（幂等，可安全重复调用）。
     *
     * <p>调用方有三处：终审通过后的 afterCommit、退款失败重试任务、以及管理端手动重试。
     * 三者可能并发命中同一退款单，故此处必须加锁；同时锁必须包住整个事务。
     *
     * @param refundId 退款单 ID；为 {@code null} 时静默返回
     */
    public void execute(Long refundId) {
        if (refundId == null) {
            return;
        }
        RLock lock = redissonClient.getLock(EXECUTE_LOCK_KEY + refundId);
        boolean locked = false;
        try {
            // 等待 3s、不指定租约：退款含外部 HTTP，由 Redisson 看门狗持续续期
            locked = lock.tryLock(3, TimeUnit.SECONDS);
            if (!locked) {
                log.info("退款执行未取得锁（另一执行者处理中），跳过本轮：refundId={}", refundId);
                return;
            }
            selfProvider.getObject().executeInTransaction(refundId);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("退款执行取锁被中断：refundId={}", refundId);
        } finally {
            if (locked) {
                lock.unlock();
            }
        }
    }

    /**
     * 事务内的退款执行主体。
     *
     * <p>状态守卫：只处理 {@code APPROVED}（待执行）与 {@code REFUNDING}（执行中/待重试）；
     * {@code REFUNDED} 直接幂等返回；其余状态视为越权调用，记录后返回。
     */
    @Transactional(rollbackFor = Exception.class)
    public void executeInTransaction(Long refundId) {
        RefundApply refund = refundApplyMapper.selectById(refundId);
        if (refund == null) {
            log.warn("退款单不存在，跳过执行：refundId={}", refundId);
            return;
        }
        String status = refund.getStatus();
        if (RefundApply.STATUS_REFUNDED.equals(status)) {
            // 幂等：已成功，直接返回（重试任务与 afterCommit 可能撞车）
            return;
        }
        if (!RefundApply.STATUS_APPROVED.equals(status) && !RefundApply.STATUS_REFUNDING.equals(status)) {
            log.warn("退款单状态不允许执行：refundId={}, status={}", refundId, status);
            return;
        }

        Order order = orderMapper.selectById(refund.getOrderId());
        if (order == null) {
            // 订单不存在属于数据异常：抛出让事务回滚，避免把状态推到 REFUNDED 却无处联动
            throw new BizException(CommonErrorCode.NOT_FOUND, "退款单关联订单不存在");
        }

        WxPayProvider.WxRefundResult result;
        try {
            result = invokeRefund(refund, order);
        } catch (Exception ex) {
            // 网络异常 / 微信报错：计数 + 留痕，保持 REFUNDING 等下次重试
            recordFailure(refund, ex);
            return;
        }

        if (result == null || result.status() == null) {
            recordFailure(refund, new IllegalStateException("微信退款返回空结果"));
            return;
        }

        switch (result.status()) {
            case WX_STATUS_SUCCESS -> markRefunded(refund, order, result);
            case WX_STATUS_PROCESSING -> {
                // ★ 2026-11-11 修复：受理中不再无条件等下一轮定时任务。
                // 发起后立即回查一次：微信侧已落终态就当场兑现（票券作废 + 订单联动 +
                // 退款单 REFUNDED），避免「复核通过却长时间停在 REFUNDING / REFUND_APPLYING」。
                // 查不到或查单异常都视为仍在受理，保持 REFUNDING 由 RefundRetryJob 兜底，
                // 不改「受理 → 完成」两阶段的语义，也不增加 retry_count。
                WxPayProvider.WxRefundResult confirmed = queryRefundQuietly(refund.getOutRefundNo());
                if (confirmed != null && WX_STATUS_SUCCESS.equals(confirmed.status())) {
                    markRefunded(refund, order, confirmed);
                } else {
                    markProcessing(refund, result);
                }
            }
            default -> recordFailure(refund,
                    new IllegalStateException("微信退款返回非成功状态：" + result.status()));
        }
    }

    // ==================== 内部 ====================

    /**
     * 调用微信退款：先查后发，保证幂等。
     *
     * <p>顺序很重要 —— 先 {@code queryRefund}：
     * 上一轮可能已经发起成功但业务侧因网络抖动没收到响应，
     * 此时直接重发虽然微信侧幂等（同一 {@code out_refund_no} 返回原结果），
     * 但查询的代价更低，且能直接拿到终态。
     */
    private WxPayProvider.WxRefundResult invokeRefund(RefundApply refund, Order order) {
        if (refund.getOutRefundNo() != null && !refund.getOutRefundNo().isBlank()) {
            WxPayProvider.WxRefundResult queried = wxPayProvider.queryRefund(refund.getOutRefundNo());
            if (queried != null && WX_STATUS_SUCCESS.equals(queried.status())) {
                return queried;
            }
        }
        // 首次执行：以 refund_no 作为商户退款单号（列 refund_no 已有唯一索引 uk_refund_no）
        if (refund.getOutRefundNo() == null || refund.getOutRefundNo().isBlank()) {
            refund.setOutRefundNo(refund.getRefundNo());
        }
        return wxPayProvider.refund(refund.getOrderNo(), refund.getOutRefundNo(),
                refundFeeOf(refund), totalFeeOf(order));
    }

    /**
     * 受理后立即回查一次退款终态。
     *
     * <p>查单失败（网络抖动 / 微信尚未落单）不是退款失败，不能计入 retry_count，
     * 返回 {@code null} 让调用方保持 REFUNDING、交给 {@code RefundRetryJob} 兜底。
     */
    private WxPayProvider.WxRefundResult queryRefundQuietly(String outRefundNo) {
        if (outRefundNo == null || outRefundNo.isBlank()) {
            return null;
        }
        try {
            return wxPayProvider.queryRefund(outRefundNo);
        } catch (Exception ex) {
            log.debug("退款受理后立即查单未成功，交重试任务兜底：outRefundNo={}", outRefundNo, ex);
            return null;
        }
    }

    /**
     * 退款成功：推进终态 + 作废票券 + 订单联动。
     *
     * <p>三处写库都在同一事务内，避免出现「退款单已 REFUNDED 但票还是有效票」的中间态 ——
     * 那种状态下用户既能入场、钱又退了。
     *
     * <p>★ 2026-10-15（审查修复 P0-2）：作废范围按 {@code refund_apply.ticket_ids}
     * （V8 迁移落库的申请选票范围），不再按订单全量；部分退款成功后订单回 PAID，
     * 剩余票券仍可核销 / 转让 / 再次申请退款。
     */
    private void markRefunded(RefundApply refund, Order order, WxPayProvider.WxRefundResult result) {
        LocalDateTime now = LocalDateTime.now();
        long refunded = refundFeeOf(refund);

        // 1) 退款单终态。用 LambdaUpdateWrapper 而非 updateById：
        //    fail_reason 需要被显式置 NULL 以清除历史失败原因，
        //    而 updateById 对 null 字段是「不更新」，清不掉。
        refundApplyMapper.update(null, new LambdaUpdateWrapper<RefundApply>()
                .eq(RefundApply::getId, refund.getId())
                .set(RefundApply::getStatus, RefundApply.STATUS_REFUNDED)
                .set(RefundApply::getOutRefundNo, refund.getOutRefundNo())
                .set(RefundApply::getWxRefundStatus, result.status())
                .set(RefundApply::getRefundTime, now)
                .set(RefundApply::getFailReason, null)
                // 库存不回滚（项目口径：展会类退款不释放库存）
                .set(RefundApply::getStockRollback, false)
                .set(RefundApply::getUpdatedAt, now));

        // 2) 票券作废（按申请范围；历史数据 ticket_ids 为空时按订单全量兜底）。
        //    dedup_key 是 STORED 生成列，随 status 变 VOIDED 自动变 NULL，
        //    从而释放「同一证件+同一场次+同一票种类别」的限购额度。
        //    ★ 2026-10-15（审查修复 P0-2）：此前只按 order_id 过滤，
        //    部分退款会把整单全部票券作废（退 1 张废 3 张）。
        List<Long> scope = parseTicketIds(refund.getTicketIds());
        LambdaUpdateWrapper<Ticket> voidWrapper = new LambdaUpdateWrapper<Ticket>()
                .eq(Ticket::getOrderId, order.getId())
                .in(Ticket::getStatus, List.of(Ticket.STATUS_UNUSED, Ticket.STATUS_USED));
        if (!scope.isEmpty()) {
            voidWrapper.in(Ticket::getId, scope);
        }
        int voided = ticketMapper.update(null, voidWrapper
                .set(Ticket::getStatus, Ticket.STATUS_VOIDED)
                .set(Ticket::getVoidReason, Ticket.VOID_REFUND)
                .set(Ticket::getVoidTime, now)
                .set(Ticket::getUpdatedAt, now));

        // 3) 订单联动：累计已退金额（原子条件更新）；全额退完置 REFUNDED，部分退款回 PAID
        //    ★ 2026-10-15（审查修复 P1-5 + B9，并与 P0-2 的状态还原合并）：
        //    旧实现「事务外旧读 order → 内存累加 → updateById 全量写回」有两个问题：
        //    ① 同一订单多笔退款并发执行时（不同 refundId 各持各的锁，互不排斥），
        //       后写覆盖先写 → refunded_amount 丢失更新 → 订单永远到不了 REFUNDED 或提前误判；
        //    ② 部分退款成功后订单停留在 REFUND_APPLYING，后续支付/取消/退款全被拒，只能改库。
        //    现形态全部下沉 SQL：
        //      - refunded_amount = refunded_amount + delta（原子累加，无丢失更新）；
        //      - WHERE refunded_amount + delta <= paid_amount（超额退款断言，并发安全）；
        //      - status：退清置 REFUNDED，否则回 PAID（剩余票仍有效，订单必须回到 PAID
        //        才能再次发起退款 / 核销 / 转让）。
        //    MySQL SET 从左到右求值：先累加再用新值判定是否退清。
        int orderAffected = orderMapper.update(null, new LambdaUpdateWrapper<Order>()
                .eq(Order::getId, order.getId())
                .setSql("refunded_amount = refunded_amount + " + refunded)
                .setSql("status = IF(refunded_amount + " + refunded + " >= paid_amount, '"
                        + Order.STATUS_REFUNDED + "', '" + Order.STATUS_PAID + "')")
                .apply("paid_amount > 0 AND refunded_amount + {0} <= paid_amount", refunded));
        if (orderAffected == 0) {
            // 累计退款超过实付（或订单数据异常）：整笔执行回滚，不出款、不作废票、不推进终态
            throw new BizException(CommonErrorCode.SYSTEM_ERROR,
                    "累计退款金额超过实付金额，已阻止出款");
        }

        log.info("退款执行成功：refundNo={}, orderNo={}, 退款 {} 分，作废票券 {} 张",
                refund.getRefundNo(), order.getOrderNo(), refunded, voided);
    }

    /**
     * 退款受理中：推进到 {@code REFUNDING} 并记录微信侧状态，等下一轮重试查询终态。
     *
     * <p>不增加 {@code retry_count} —— 受理中不是失败，计次会让正常的异步退款提前被判失败。
     */
    private void markProcessing(RefundApply refund, WxPayProvider.WxRefundResult result) {
        refundApplyMapper.update(null, new LambdaUpdateWrapper<RefundApply>()
                .eq(RefundApply::getId, refund.getId())
                .set(RefundApply::getStatus, RefundApply.STATUS_REFUNDING)
                .set(RefundApply::getOutRefundNo, refund.getOutRefundNo())
                .set(RefundApply::getWxRefundStatus, result.status())
                .set(RefundApply::getUpdatedAt, LocalDateTime.now()));
        log.info("退款受理中，等待下次轮询：refundNo={}, outRefundNo={}",
                refund.getRefundNo(), refund.getOutRefundNo());
    }

    /**
     * 记录一次执行失败：{@code retry_count += 1} + 写入原因，状态保持/推进到 {@code REFUNDING}。
     *
     * <p><b>不在这里置 FAILED</b>：是否「重试已耗尽」的判定归 {@code RefundRetryJob}
     * （它同时掌握 {@code refund.max_retry} 配置与调度节奏），
     * 本服务只管「这一次失败了」。
     */
    private void recordFailure(RefundApply refund, Exception ex) {
        int used = refund.getRetryCount() == null ? 0 : refund.getRetryCount();
        String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        if (message.length() > FAIL_REASON_MAX_LEN) {
            message = message.substring(0, FAIL_REASON_MAX_LEN);
        }
        refundApplyMapper.update(null, new LambdaUpdateWrapper<RefundApply>()
                .eq(RefundApply::getId, refund.getId())
                .set(RefundApply::getRetryCount, used + 1)
                .set(RefundApply::getFailReason, message)
                .set(RefundApply::getStatus, RefundApply.STATUS_REFUNDING)
                .set(RefundApply::getOutRefundNo, refund.getOutRefundNo())
                .set(RefundApply::getUpdatedAt, LocalDateTime.now()));
        log.error("退款执行失败（第 {} 次）：refundNo={}，原因={}",
                used + 1, refund.getRefundNo(), message);
    }

    /** 退款金额：复核确定的实际金额优先，未定则用申请金额。 */
    private static long refundFeeOf(RefundApply refund) {
        if (refund.getActualAmount() != null) {
            return refund.getActualAmount();
        }
        return refund.getApplyAmount() == null ? 0L : refund.getApplyAmount();
    }

    /**
     * 解析退票范围 {@code refund_apply.ticket_ids}（JSON 数字数组）。
     *
     * <p>空列表 = 无范围信息（历史数据或异常数据），调用方按「订单全量」兜底，
     * 与 V8 迁移前的行为一致。
     */
    private static List<Long> parseTicketIds(String json) {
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

    /** 原订单总额：用实付金额（微信要求 {@code amount.total} 与原支付单一致）。 */
    private static long totalFeeOf(Order order) {
        if (order.getPaidAmount() != null && order.getPaidAmount() > 0) {
            return order.getPaidAmount();
        }
        return order.getPayAmount() == null ? 0L : order.getPayAmount();
    }
}
