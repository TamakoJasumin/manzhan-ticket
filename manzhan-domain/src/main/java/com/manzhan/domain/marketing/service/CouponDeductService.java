package com.manzhan.domain.marketing.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.marketing.entity.Coupon;
import com.manzhan.domain.marketing.entity.CouponGrant;
import com.manzhan.domain.marketing.error.CMarketingErrorCode;
import com.manzhan.domain.marketing.mapper.CouponGrantMapper;
import com.manzhan.domain.marketing.mapper.CouponMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 优惠券抵扣与回滚（BUSINESS-RULES §4.11 BR-COUPON-001~007；API-C-013 内嵌链路）。
 *
 * <h3>为什么「试算」与「核销」分开（preview / claim）</h3>
 * <p>订单插入前需要知道 {@code discountAmount} 才能写 {@code pay_amount}，而核销
 * （写 {@code coupon_grant.order_id}）又必须等订单 ID 产生。两步都发生在
 * <b>建单同一数据库事务</b>内，任一环节失败（预扣 / 锁库）核销随事务一并回滚，
 * 不会出现「券用了但订单没建成」。
 *
 * <h3>并发口径（BR-COUPON-002）</h3>
 * <p>核销用<b>条件更新</b>{@code WHERE id = ? AND user_id = ? AND status = 'UNUSED'}
 * 抢占，命中行数 = 1 才继续 —— 同券并发下单只有一单成功，失败方拿到 {@code 41102}。
 * 不依赖分布式锁：券核销与订单建单同库同事务，条件更新本身就是幂等闸门。
 *
 * <h3>回滚口径（BR-COUPON-007）</h3>
 * <p>取消 / 超时关单（{@code PENDING_PAY → CLOSED}）按 {@code order_id} 反查核销记录：
 * <b>未过期回 {@code UNUSED}（可再用）、已过期置 {@code EXPIRED}</b>，
 * 清空核销字段并在 {@code remark} 追加回退留痕（审计可追），
 * {@code coupon.used_count − 1}（下限 0）。券已非 {@code USED} 时直接跳过（幂等）。
 *
 * <p>退款成功路径的券处理属 <b>D-17 待裁决</b>（BUSINESS-RULES §10.2），
 * 裁决前不接入退款链路。
 */
@Service
public class CouponDeductService {

    private static final Logger log = LoggerFactory.getLogger(CouponDeductService.class);

    /** {@code coupon_grant.remark} 列长（VARCHAR(255)） */
    private static final int REMARK_MAX_LENGTH = 255;

    private final CouponMapper couponMapper;
    private final CouponGrantMapper couponGrantMapper;

    public CouponDeductService(CouponMapper couponMapper,
                               CouponGrantMapper couponGrantMapper) {
        this.couponMapper = couponMapper;
        this.couponGrantMapper = couponGrantMapper;
    }

    /**
     * 券校验 + 抵扣试算（<b>不落库、不占用</b>）。
     *
     * @param userId               下单用户（券必须归属本人）
     * @param couponGrantId        券发放记录 ID；{@code null} 表示本单不用券，返回 {@code null}
     * @param eventId              本单活动 ID（{@code scope_type = EVENT} 时校验）
     * @param ticketTypeSubtotals  逐票种小计（分），key = ticketTypeId；用于适用范围与门槛口径
     * @return 抵扣方案；不用券时为 {@code null}
     * @throws BizException 41101（不可用）/ 41102（已使用）/ 41103（已过期）/
     *                      41104（未达门槛）/ 41105（范围不符）
     */
    public Deduction preview(Long userId, Long couponGrantId, Long eventId,
                             Map<Long, Long> ticketTypeSubtotals) {
        if (couponGrantId == null) {
            return null;
        }
        CouponGrant grant = couponGrantMapper.selectById(couponGrantId);
        if (grant == null || !Objects.equals(userId, grant.getUserId())
                || CouponGrant.STATUS_VOIDED.equals(grant.getStatus())) {
            throw new BizException(CMarketingErrorCode.COUPON_UNAVAILABLE);
        }
        if (CouponGrant.STATUS_USED.equals(grant.getStatus())) {
            throw new BizException(CMarketingErrorCode.COUPON_ALREADY_USED);
        }
        if (CouponGrant.STATUS_EXPIRED.equals(grant.getStatus())) {
            throw new BizException(CMarketingErrorCode.COUPON_EXPIRED);
        }
        if (!CouponGrant.STATUS_UNUSED.equals(grant.getStatus())) {
            throw new BizException(CMarketingErrorCode.COUPON_UNAVAILABLE);
        }

        Coupon coupon = grant.getCouponId() == null ? null : couponMapper.selectById(grant.getCouponId());
        if (coupon == null) {
            throw new BizException(CMarketingErrorCode.COUPON_UNAVAILABLE);
        }

        LocalDateTime now = LocalDateTime.now();
        if (coupon.getValidStartTime() != null && now.isBefore(coupon.getValidStartTime())) {
            throw new BizException(CMarketingErrorCode.COUPON_UNAVAILABLE);
        }
        if (coupon.getValidEndTime() != null && now.isAfter(coupon.getValidEndTime())) {
            throw new BizException(CMarketingErrorCode.COUPON_EXPIRED);
        }

        long base = eligibleBase(coupon, eventId, ticketTypeSubtotals);
        int minAmount = coupon.getMinAmount() == null ? 0 : coupon.getMinAmount();
        if (base < minAmount) {
            throw new BizException(CMarketingErrorCode.COUPON_THRESHOLD_NOT_MET, fen2yuanText(minAmount));
        }

        long discount = computeDiscount(coupon, base);
        if (discount <= 0) {
            // 券配置异常（满减额为 0 / 折扣率为 10 折封顶后无优惠）视同不可用，避免"用了券实付没变"
            throw new BizException(CMarketingErrorCode.COUPON_UNAVAILABLE);
        }
        return new Deduction(grant.getId(), coupon.getId(), discount);
    }

    /**
     * 核销券（BR-COUPON-002 条件更新抢占）。
     *
     * <p>必须与订单插入在同一事务内调用；{@code deduction == null} 时为空操作。
     *
     * @throws BizException 41102（并发抢占失败：券已被其他订单核销）
     */
    public void claim(Long userId, Deduction deduction, Long orderId) {
        if (deduction == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        int rows = couponGrantMapper.update(null, new LambdaUpdateWrapper<CouponGrant>()
                .eq(CouponGrant::getId, deduction.grantId())
                .eq(CouponGrant::getUserId, userId)
                .eq(CouponGrant::getStatus, CouponGrant.STATUS_UNUSED)
                .set(CouponGrant::getStatus, CouponGrant.STATUS_USED)
                .set(CouponGrant::getOrderId, orderId)
                .set(CouponGrant::getUsedAmount, Math.toIntExact(deduction.discountAmount()))
                .set(CouponGrant::getUsedTime, now));
        if (rows == 0) {
            throw new BizException(CMarketingErrorCode.COUPON_ALREADY_USED);
        }
        couponMapper.update(null, new LambdaUpdateWrapper<Coupon>()
                .eq(Coupon::getId, deduction.couponId())
                .setSql("used_count = IFNULL(used_count, 0) + 1"));
    }

    /**
     * 回滚券（订单取消 / 关单，BR-COUPON-007）；幂等，未找到核销记录时为空操作。
     *
     * @param orderId     订单 ID（核销时写入 {@code coupon_grant.order_id}）
     * @param reasonLabel 回退原因标签（写入券 remark 留痕，可为空）
     */
    public void rollbackByOrder(Long orderId, String reasonLabel) {
        if (orderId == null) {
            return;
        }
        CouponGrant grant = couponGrantMapper.selectOne(new LambdaQueryWrapper<CouponGrant>()
                .eq(CouponGrant::getOrderId, orderId)
                .eq(CouponGrant::getStatus, CouponGrant.STATUS_USED)
                .last("LIMIT 1"));
        if (grant == null) {
            return;
        }
        Coupon coupon = grant.getCouponId() == null ? null : couponMapper.selectById(grant.getCouponId());
        LocalDateTime now = LocalDateTime.now();
        boolean expired = coupon != null && coupon.getValidEndTime() != null
                && now.isAfter(coupon.getValidEndTime());
        String targetStatus = expired ? CouponGrant.STATUS_EXPIRED : CouponGrant.STATUS_UNUSED;
        String entry = "订单关闭回退（" + (reasonLabel == null || reasonLabel.isBlank()
                ? "未注明原因" : reasonLabel) + "）";
        int rows = couponGrantMapper.update(null, new LambdaUpdateWrapper<CouponGrant>()
                .eq(CouponGrant::getId, grant.getId())
                .eq(CouponGrant::getStatus, CouponGrant.STATUS_USED)
                .set(CouponGrant::getStatus, targetStatus)
                .set(CouponGrant::getOrderId, null)
                .set(CouponGrant::getUsedAmount, null)
                .set(CouponGrant::getUsedTime, null)
                .set(CouponGrant::getRemark, appendRemark(grant.getRemark(), entry)));
        if (rows > 0) {
            couponMapper.update(null, new LambdaUpdateWrapper<Coupon>()
                    .eq(Coupon::getId, grant.getCouponId())
                    .setSql("used_count = GREATEST(IFNULL(used_count, 0) - 1, 0)"));
            log.info("优惠券已回退：orderId={}, grantId={}, target={}", orderId, grant.getId(), targetStatus);
        }
    }

    // ==================== 内部：口径计算 ====================

    /**
     * 可用范围与抵扣基数（BR-COUPON-005）。
     *
     * <p>{@code ALL} / {@code EVENT} = 订单总额；{@code TICKET_TYPE} = 交集票种小计。
     */
    private long eligibleBase(Coupon coupon, Long eventId, Map<Long, Long> ticketTypeSubtotals) {
        long total = ticketTypeSubtotals.values().stream()
                .filter(Objects::nonNull)
                .mapToLong(Long::longValue)
                .sum();
        String scope = coupon.getScopeType() == null ? Coupon.SCOPE_ALL : coupon.getScopeType();
        switch (scope) {
            case Coupon.SCOPE_ALL:
                return total;
            case Coupon.SCOPE_EVENT:
                if (parseIds(coupon.getScopeIds()).contains(eventId)) {
                    return total;
                }
                throw new BizException(CMarketingErrorCode.COUPON_SCOPE_NOT_MATCH);
            case Coupon.SCOPE_TICKET_TYPE: {
                Set<Long> ids = parseIds(coupon.getScopeIds());
                long base = ticketTypeSubtotals.entrySet().stream()
                        .filter(e -> e.getKey() != null && ids.contains(e.getKey()))
                        .mapToLong(e -> e.getValue() == null ? 0L : e.getValue())
                        .sum();
                if (base <= 0) {
                    throw new BizException(CMarketingErrorCode.COUPON_SCOPE_NOT_MATCH);
                }
                return base;
            }
            default:
                throw new BizException(CMarketingErrorCode.COUPON_UNAVAILABLE);
        }
    }

    /**
     * 抵扣计算（BR-COUPON-006）：满减 / 现金券取面额；折扣券按 (100 − 折扣率)% 计、
     * {@code max_discount} 封顶；抵扣不超过基数（实付不为负）。
     */
    private long computeDiscount(Coupon coupon, long base) {
        String type = coupon.getCouponType();
        long discount;
        if (Coupon.TYPE_FULL_REDUCTION.equals(type) || Coupon.TYPE_CASH.equals(type)) {
            if (coupon.getDiscountAmount() == null) {
                throw new BizException(CMarketingErrorCode.COUPON_UNAVAILABLE);
            }
            discount = coupon.getDiscountAmount();
        } else if (Coupon.TYPE_DISCOUNT.equals(type)) {
            if (coupon.getDiscountRate() == null) {
                throw new BizException(CMarketingErrorCode.COUPON_UNAVAILABLE);
            }
            int rate = Math.max(0, Math.min(100, coupon.getDiscountRate()));
            discount = base * (100L - rate) / 100L;
            if (coupon.getMaxDiscount() != null && discount > coupon.getMaxDiscount()) {
                discount = coupon.getMaxDiscount();
            }
        } else {
            throw new BizException(CMarketingErrorCode.COUPON_UNAVAILABLE);
        }
        return Math.max(0L, Math.min(discount, base));
    }

    /** 逗号分隔 ID 解析（容忍空值 / 空白 / 非数字，静默跳过）。 */
    private static Set<Long> parseIds(String csv) {
        Set<Long> ids = new LinkedHashSet<>();
        if (csv == null || csv.isBlank()) {
            return ids;
        }
        Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .forEach(s -> {
                    try {
                        ids.add(Long.valueOf(s));
                    } catch (NumberFormatException ignored) {
                        // 配置脏数据静默跳过：范围不匹配会走 41105，不影响主流程
                    }
                });
        return ids;
    }

    /** 分 → 元 文案（整数元不带小数位；如 1000 分 → "10"，1250 分 → "12.5"）。 */
    private static String fen2yuanText(int fen) {
        if (fen % 100 == 0) {
            return String.valueOf(fen / 100);
        }
        return new BigDecimal(fen).movePointLeft(2).stripTrailingZeros().toPlainString();
    }

    /** 在既有 remark 后追加一行留痕，超列长时截断（不落库报错）。 */
    private static String appendRemark(String old, String entry) {
        String base = (old == null || old.isBlank()) ? "" : old + "；";
        String merged = base + entry;
        return merged.length() > REMARK_MAX_LENGTH ? merged.substring(0, REMARK_MAX_LENGTH) : merged;
    }

    /**
     * 抵扣方案（preview 产出、claim 消费）。
     *
     * @param grantId       券发放记录 ID
     * @param couponId      券模板 ID（用于 used_count 自增）
     * @param discountAmount 抵扣金额（分）
     */
    public record Deduction(Long grantId, Long couponId, long discountAmount) {
    }
}
