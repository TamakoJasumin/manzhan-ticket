package com.manzhan.domain.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
 * <p><b>边界</b>：本服务只推进到 APPROVED / REJECTED；APPROVED 之后的微信退款调用
 * 在 wxpay 集成落地后由支付模块驱动（REFUNDING/REFUNDED/FAILED 由此产生）。
 * REF-05 retry 与 REF-06 fail-terminate 处理 FAILED 态：fail-terminate 本轮落地
 * （纯状态 + 留痕）；retry 需真实调微信退款，待 wxpay 集成后补。
 */
@Service
public class RefundReviewService {

    /** 审批防双批锁前缀（BR-REF-010） */
    private static final String REVIEW_LOCK_KEY = "biz:lock:refund:review:";

    private final RefundApplyMapper refundApplyMapper;
    private final OrderMapper orderMapper;
    private final RedissonClient redissonClient;

    public RefundReviewService(RefundApplyMapper refundApplyMapper,
                               OrderMapper orderMapper,
                               RedissonClient redissonClient) {
        this.refundApplyMapper = refundApplyMapper;
        this.orderMapper = orderMapper;
        this.redissonClient = redissonClient;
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
        return doReview(reviewerId, refundId, approved, opinion, true);
    }

    /** REF-04：财务复核（FIRST_APPROVED → APPROVED / REJECTED）。 */
    @Transactional
    public RefundApply finalReview(Long reviewerId, Long refundId, boolean approved, String opinion) {
        return doReview(reviewerId, refundId, approved, opinion, false);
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
                                 String opinion, boolean isFirst) {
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
                refund.setFinalReviewerId(reviewerId);
                refund.setFinalReviewTime(now);
                refund.setFinalReviewOpinion(opinion);
                refund.setStatus(approved ? RefundApply.STATUS_APPROVED : RefundApply.STATUS_REJECTED);
            }
            refund.setUpdatedBy(reviewerId);
            if (refundApplyMapper.updateById(refund) == 0) {
                throw new BizException(OrderErrorCode.REFUND_STATUS_NOT_ALLOWED);
            }
            // 同步订单状态：进入退款流程 / 驳回归位
            syncOrderStatus(refund);
            return refund;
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

    /** Redisson 锁包裹（BR-REF-010 防双批），等待 3s、不自动续期。 */
    private RefundApply inLock(Long refundId, java.util.function.Supplier<RefundApply> action) {
        RLock lock = redissonClient.getLock(REVIEW_LOCK_KEY + refundId);
        boolean locked = false;
        try {
            locked = lock.tryLock(3, 10, TimeUnit.SECONDS);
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
