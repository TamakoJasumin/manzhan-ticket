package com.manzhan.domain.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.config.CommonProperties;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.entity.RefundApply;
import com.manzhan.domain.order.error.OrderErrorCode;
import com.manzhan.domain.order.mapper.OrderMapper;
import com.manzhan.domain.order.mapper.RefundApplyMapper;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 退款审批领域服务（REF-01 ~ REF-06，ADM-E04，★ 全链路人工审批）。
 *
 * <p>状态机（refund_apply.status 七值）：
 * APPLIED →（初审）FIRST_APPROVED →（复核）APPROVED →（微信退款执行，C 端支付模块）
 * REFUNDING → REFUNDED；审批环节可 REJECTED；FAILED 仅由微信退款失败产生（重试耗尽）。
 *
 * <p><b>并发</b>：审批对 {@code biz:lock:refund:review:{refundId}} 加 Redisson 锁防双批
 * （BR-REF-010）；叠加 version 乐观锁。
 *
 * <p><b>边界</b>：本服务负责推进到 APPROVED / REJECTED，并在<b>终审通过后</b>触发
 * {@link RefundExecuteService} 完成真实退款 —— 触发时机是事务提交之后（afterCommit），
 * 因为微信退款是一次外部 HTTP 调用，放进审批事务会长时间持有行锁与连接。
 * 即便 afterCommit 未能执行（进程崩溃等），也不会漏退：{@code RefundRetryJob}
 * 会兜底扫描 APPROVED 与 REFUNDING 两种状态。
 * REF-05 retry（重试）与 REF-06 fail-terminate（失败终止）分别由
 * {@code RefundRetryJob} 与 {@link #failTerminate} 承担。
 */
@Service
public class RefundReviewService {

    private static final Logger log = LoggerFactory.getLogger(RefundReviewService.class);

    /** 审批防双批锁前缀（BR-REF-010） */
    private static final String REVIEW_LOCK_KEY = "biz:lock:refund:review:";

    private final RefundApplyMapper refundApplyMapper;
    private final OrderMapper orderMapper;
    private final RedissonClient redissonClient;
    private final RefundExecuteService refundExecuteService;
    private final CommonProperties properties;

    public RefundReviewService(RefundApplyMapper refundApplyMapper,
                               OrderMapper orderMapper,
                               RedissonClient redissonClient,
                               RefundExecuteService refundExecuteService,
                               CommonProperties properties) {
        this.refundApplyMapper = refundApplyMapper;
        this.orderMapper = orderMapper;
        this.redissonClient = redissonClient;
        this.refundExecuteService = refundExecuteService;
        this.properties = properties;
    }

    /** REF-01：退款单分页（todoType 映射：FIRST_REVIEW→APPLIED 等）。 */
    public Page<RefundApply> pageRefunds(String statusCsv, String todoType, String orderNo,
                                         Long eventId, Long userId, PageQuery query) {
        LambdaQueryWrapper<RefundApply> wrapper = new LambdaQueryWrapper<>();
        if (todoType != null && !todoType.isBlank()) {
            switch (todoType) {
                case "FIRST_REVIEW" -> wrapper.eq(RefundApply::getStatus, RefundApply.STATUS_APPLIED);
                case "FINAL_REVIEW" -> wrapper.eq(RefundApply::getStatus, RefundApply.STATUS_FIRST_APPROVED);
                case "RETRY" -> wrapper.eq(RefundApply::getStatus, RefundApply.STATUS_REFUNDING);
                case "FAILED" -> wrapper.eq(RefundApply::getStatus, RefundApply.STATUS_FAILED);
                default -> throw new BizException(40002, "todoType 取值非法");
            }
        } else if (statusCsv != null && !statusCsv.isBlank()) {
            wrapper.in(RefundApply::getStatus, List.of(statusCsv.split(",")));
        }
        if (orderNo != null && !orderNo.isBlank()) {
            wrapper.eq(RefundApply::getOrderNo, orderNo);
        }
        if (eventId != null) {
            wrapper.eq(RefundApply::getEventId, eventId);
        }
        if (userId != null) {
            wrapper.eq(RefundApply::getUserId, userId);
        }
        wrapper.orderByAsc(RefundApply::getCreatedAt).orderByAsc(RefundApply::getId);
        return refundApplyMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    public RefundApply requireRefund(Long id) {
        RefundApply refund = refundApplyMapper.selectById(id);
        if (refund == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return refund;
    }

    /**
     * REF-03：客服/运营初审（APPLIED → FIRST_APPROVED / REJECTED）。
     *
     * @param approved true 通过 / false 驳回
     * @param opinion  审批意见（驳回时必填）
     */
    @Transactional
    public RefundApply firstReview(Long reviewerId, Long refundId, boolean approved, String opinion) {
        // 初审不定金额（actualAmountYuan = null），金额修正只在复核环节
        return doReview(reviewerId, refundId, approved, opinion, true, null);
    }

    /**
     * REF-04：财务复核（FIRST_APPROVED → APPROVED / REJECTED）。
     *
     * @param actualAmountYuan 实际退款金额（元）；null = 不修正，按申请金额全额退。
     *                         非空时校验 {@code 0 < 金额 ≤ 可退余额（实付 - 累计已退）}。
     *                         ★ 2026-10-15（审查修复 P1-8）：DTO 早声明该字段但服务层
     *                         从未读取，财务无法修正退款金额；此处接线。
     */
    @Transactional
    public RefundApply finalReview(Long reviewerId, Long refundId, boolean approved,
                                   String opinion, BigDecimal actualAmountYuan) {
        return doReview(reviewerId, refundId, approved, opinion, false, actualAmountYuan);
    }

    /** REF-06：退款失败人工终止（FAILED → REJECTED，降级处置，财务权限）。 */
    @Transactional
    public RefundApply failTerminate(Long reviewerId, Long refundId, String opinion) {
        return inLock(refundId, () -> {
            RefundApply refund = requireRefund(refundId);
            if (!RefundApply.STATUS_FAILED.equals(refund.getStatus())) {
                throw new BizException(OrderErrorCode.REFUND_STATUS_NOT_ALLOWED);
            }
            refund.setStatus(RefundApply.STATUS_REJECTED);
            refund.setFinalReviewerId(reviewerId);
            refund.setFinalReviewTime(LocalDateTime.now());
            refund.setFinalReviewOpinion("人工终止（退款失败降级）：" + (opinion == null ? "" : opinion));
            refund.setUpdatedBy(reviewerId);
            refundApplyMapper.updateById(refund);
            syncOrderStatus(refund);
            return refund;
        });
    }

    // ==================== 内部工具 ====================

    private RefundApply doReview(Long reviewerId, Long refundId, boolean approved,
                                 String opinion, boolean isFirst, BigDecimal actualAmountYuan) {
        if (!approved && (opinion == null || opinion.isBlank())) {
            throw new BizException(40002, "驳回时必须填写审批意见");
        }
        return inLock(refundId, () -> {
            RefundApply refund = requireRefund(refundId);
            String expect = isFirst ? RefundApply.STATUS_APPLIED : RefundApply.STATUS_FIRST_APPROVED;
            if (!expect.equals(refund.getStatus())) {
                throw new BizException(OrderErrorCode.REFUND_STATUS_NOT_ALLOWED);
            }
            LocalDateTime now = LocalDateTime.now();
            if (isFirst) {
                refund.setFirstReviewerId(reviewerId);
                refund.setFirstReviewTime(now);
                refund.setFirstReviewOpinion(opinion);
                refund.setStatus(approved ? RefundApply.STATUS_FIRST_APPROVED : RefundApply.STATUS_REJECTED);
            } else {
                // BR-REF-007b / BR-VAL-032：初审人与复核人不得为同一账号（默认强制分离）。
                // 驳回同样属于复核动作，故不区分 approved；历史单据缺 first_reviewer_id 时
                // 无从比较，保持兼容放行（新单据由 firstReview 落库，不会有空值）。
                if (!properties.getC().getRefund().isSameApproverAllowed()
                        && refund.getFirstReviewerId() != null
                        && refund.getFirstReviewerId().equals(reviewerId)) {
                    throw new BizException(OrderErrorCode.REFUND_SAME_APPROVER);
                }
                refund.setFinalReviewerId(reviewerId);
                refund.setFinalReviewTime(now);
                refund.setFinalReviewOpinion(opinion);
                refund.setStatus(approved ? RefundApply.STATUS_APPROVED : RefundApply.STATUS_REJECTED);
                if (approved) {
                    applyActualAmount(refund, actualAmountYuan);
                }
            }
            refund.setUpdatedBy(reviewerId);
            if (refundApplyMapper.updateById(refund) == 0) {
                throw new BizException(OrderErrorCode.REFUND_STATUS_NOT_ALLOWED);
            }
            // 同步订单状态：进入退款流程 / 驳回归位
            syncOrderStatus(refund);
            // 终审通过 → 提交后触发真实退款（初审通过只是进入待复核，不触发）
            if (!isFirst && approved) {
                triggerExecuteAfterCommit(refund.getId());
            }
            return refund;
        });
    }

    /**
     * 复核确定实际退款金额（REF-04，元 → 分）。
     *
     * <p>null = 不修正，按申请金额全额退（DTO 契约明示「空 = 按申请金额全额退」）。
     * 非空时校验 {@code 0 < 金额 ≤ 可退余额（实付 - 累计已退）}，
     * 防超额退款；四舍五入到分（HALF_UP）。
     *
     * <p>★ 2026-10-15（审查修复 P1-8）：DTO 早声明 {@code actualAmountYuan} 但服务层
     * 从未读取，导致「财务想改部分退金额传了也无效」；执行层
     * {@code RefundExecuteService#refundFeeOf} 的 actualAmount 分支随之成为死代码。
     */
    private void applyActualAmount(RefundApply refund, BigDecimal actualAmountYuan) {
        if (actualAmountYuan == null) {
            return;
        }
        if (actualAmountYuan.signum() <= 0) {
            throw new BizException(40002, "实际退款金额必须大于 0");
        }
        long cents = actualAmountYuan.movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP).longValueExact();
        Order order = orderMapper.selectById(refund.getOrderId());
        long paid = order == null || order.getPaidAmount() == null ? 0L : order.getPaidAmount();
        long refunded = order == null || order.getRefundedAmount() == null
                ? 0L : order.getRefundedAmount();
        if (cents > paid - refunded) {
            throw new BizException(40002, "实际退款金额超过可退余额（实付 - 累计已退）");
        }
        refund.setActualAmount(cents);
    }

    /**
     * 终审通过后，在<b>事务提交之后</b>触发退款执行。
     *
     * <p><b>为什么必须等到提交后</b>：微信退款是一次外部 HTTP 调用（可能数百毫秒乃至超时）。
     * 若在审批事务内同步调用，会在这段时间里一直持有 {@code refund_apply} 的行锁与数据库连接，
     * 高峰期足以拖垮连接池。改到 afterCommit 后，HTTP 调用发生在事务边界之外。
     *
     * <p><b>为什么不会漏</b>：即便 afterCommit 没跑到（进程崩溃、线程池拒绝等），
     * 退款单仍停在 {@code APPROVED}，{@code RefundRetryJob} 会扫到并补执行。
     * afterCommit 只是「快路径」，不是唯一路径。
     */
    private void triggerExecuteAfterCommit(Long refundId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            // 理论上不会走到（调用方 finalReview 标注了 @Transactional），
            // 但缺了这层兜底会在「注解被误删」时表现为「静默不退款」
            log.warn("退款审批不在事务上下文中，改为立即执行：refundId={}", refundId);
            refundExecuteService.execute(refundId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    refundExecuteService.execute(refundId);
                } catch (Exception ex) {
                    // 不向上抛：事务已提交，抛也回滚不了，只会污染调用栈掩盖真实业务结果。
                    // 失败会停留在 APPROVED/REFUNDING，由 refund-retry 任务兜底。
                    log.error("退款执行触发失败（将由 refund-retry 任务兜底）：refundId={}",
                            refundId, ex);
                }
            }
        });
    }

    /** 订单状态联动：审批中 → REFUND_APPLYING；驳回且无在途退款 → 回 PAID。 */
    private void syncOrderStatus(RefundApply refund) {
        Order order = orderMapper.selectById(refund.getOrderId());
        if (order == null) {
            return;
        }
        if (RefundApply.STATUS_REJECTED.equals(refund.getStatus())) {
            Long inFlight = refundApplyMapper.selectCount(
                    new LambdaQueryWrapper<RefundApply>()
                            .eq(RefundApply::getOrderId, order.getId())
                            .in(RefundApply::getStatus, List.of(
                                    RefundApply.STATUS_APPLIED,
                                    RefundApply.STATUS_FIRST_APPROVED,
                                    RefundApply.STATUS_APPROVED,
                                    RefundApply.STATUS_REFUNDING)));
            if (inFlight == null || inFlight == 0) {
                if (Order.STATUS_REFUND_APPLYING.equals(order.getStatus())) {
                    order.setStatus(Order.STATUS_PAID);
                    orderMapper.updateById(order);
                }
            }
        } else if (Order.STATUS_PAID.equals(order.getStatus())) {
            order.setStatus(Order.STATUS_REFUND_APPLYING);
            orderMapper.updateById(order);
        }
    }

    /** Redisson 锁包裹（BR-REF-010 防双批），等待 3s、不指定租约，由看门狗自动续期。 */
    private RefundApply inLock(Long refundId, java.util.function.Supplier<RefundApply> action) {
        RLock lock = redissonClient.getLock(REVIEW_LOCK_KEY + refundId);
        boolean locked = false;
        try {
            locked = lock.tryLock(3, TimeUnit.SECONDS);
            if (!locked) {
                throw new BizException(OrderErrorCode.REFUND_STATUS_NOT_ALLOWED);
            }
            return action.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BizException(OrderErrorCode.REFUND_STATUS_NOT_ALLOWED);
        } finally {
            if (locked) {
                lock.unlock();
            }
        }
    }
}
