package com.manzhan.domain.marketing.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.marketing.entity.Coupon;
import com.manzhan.domain.marketing.entity.CouponGrant;
import com.manzhan.domain.marketing.entity.RedeemCode;
import com.manzhan.domain.marketing.mapper.CouponGrantMapper;
import com.manzhan.domain.marketing.mapper.CouponMapper;
import com.manzhan.domain.marketing.mapper.RedeemCodeMapper;
import com.manzhan.domain.marketing.model.CouponGrantView;
import com.manzhan.domain.marketing.model.RedeemResultView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * C 端优惠券与兑换码（API-C-106 / C-107）。
 *
 * <p><b>为什么另建本类而不是直接用 {@code MarketingService}</b>：后者的方法全是
 * 管理端语义（建券 / 发券 / 生成兑换码 / 导出），把「用户领券、用户兑换」
 * 混进去会让一个类的职责同时横跨两端，且难以判断某个方法到底归谁调用。
 * 与 {@code domain.cms} 的 {@code Public*} 范式一致：<b>共享表、分侧出口</b>。
 *
 * <p><b>只读/只写自己的券</b>：所有查询都带 {@code user_id} 条件，
 * 不接受调用方传入用户标识做筛选（否则就是越权读他人券）。
 */
@Service
public class PublicCouponService {

    private final CouponMapper couponMapper;
    private final CouponGrantMapper couponGrantMapper;
    private final RedeemCodeMapper redeemCodeMapper;

    public PublicCouponService(CouponMapper couponMapper,
                               CouponGrantMapper couponGrantMapper,
                               RedeemCodeMapper redeemCodeMapper) {
        this.couponMapper = couponMapper;
        this.couponGrantMapper = couponGrantMapper;
        this.redeemCodeMapper = redeemCodeMapper;
    }

    /**
     * API-C-106：我的优惠券列表。
     *
     * <p><b>「可用 / 过期」的判定下推到 SQL</b>，不在 Java 里捞全表再过滤：
     * 券会随运营发放不断累积，全表捞出的做法在用户券多时既慢又占内存。
     *
     * @param status {@code UNUSED} 可用 / {@code USED} 已用 / {@code EXPIRED} 过期；
     *               为空时返回全部
     */
    public Page<CouponGrantView> myCoupons(Long userId, String status, PageQuery query) {
        Page<CouponGrant> page = couponGrantMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()),
                new LambdaQueryWrapper<CouponGrant>()
                        .eq(CouponGrant::getUserId, userId)
                        .eq(status != null && !status.isBlank(), CouponGrant::getStatus, status)
                        .orderByDesc(CouponGrant::getGrantTime)
                        .orderByDesc(CouponGrant::getId));

        List<CouponGrant> grants = page.getRecords();
        Map<Long, Coupon> couponById = couponsOf(grants);
        Page<CouponGrantView> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        result.setRecords(grants.stream()
                .map(g -> toView(g, couponById.get(g.getCouponId())))
                .toList());
        return result;
    }

    /** 批量取券模板（一次 IN 查询，避免列表逐条 N+1；模板缺失时返回 null 字段）。 */
    private Map<Long, Coupon> couponsOf(List<CouponGrant> grants) {
        List<Long> couponIds = grants.stream()
                .map(CouponGrant::getCouponId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (couponIds.isEmpty()) {
            return Map.of();
        }
        return couponMapper.selectBatchIds(couponIds).stream()
                .collect(java.util.stream.Collectors.toMap(Coupon::getId, c -> c));
    }

    /**
     * API-C-107：兑换码兑换（<b>幂等</b>）。
     *
     * <h3>幂等的三种情形</h3>
     * <ol>
     *   <li><b>同一用户重复提交同一码</b>：直接返回上次发放结果，不重复发券；</li>
     *   <li><b>码已被他人使用</b>：返回 {@code REDEEM_CODE_USED}，不发放；</li>
     *   <li><b>并发同时兑换同一码</b>：用条件更新
     *       {@code WHERE code = ? AND status = 'UNUSED'} 兜底 ——
     *       只有把状态从 UNUSED 改成 USED 成功的那个请求才继续发券，
     *       其余行数为 0 即视为已被抢走。不依赖分布式锁：兑换是低频操作，
     *       条件更新的代价远低于引入锁。</li>
     * </ol>
     *
     * @param code 兑换码
     */
    @Transactional(rollbackFor = Exception.class)
    public RedeemResultView redeem(Long userId, String code) {
        if (code == null || code.isBlank()) {
            throw new BizException(CommonErrorCode.PARAM_ERROR);
        }
        String trimmed = code.trim();

        RedeemCode redeem = redeemCodeMapper.selectOne(new LambdaQueryWrapper<RedeemCode>()
                .eq(RedeemCode::getCode, trimmed));
        if (redeem == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        if (RedeemCode.STATUS_VOIDED.equals(redeem.getStatus())) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        if (RedeemCode.STATUS_USED.equals(redeem.getStatus())) {
            // 幂等情形 1：同一用户自己的重复使用 → 返回已发放的券，不报错
            if (userId.equals(redeem.getUsedUserId())) {
                CouponGrant existed = couponGrantMapper.selectOne(new LambdaQueryWrapper<CouponGrant>()
                        .eq(CouponGrant::getUserId, userId)
                        .eq(CouponGrant::getBatchNo, redeem.getBatchNo())
                        .last("LIMIT 1"));
                if (existed != null) {
                    return new RedeemResultView(existed.getId(), redeem.getCouponName(),
                            existed.getGrantAmount(), true);
                }
            }
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }

        LocalDateTime now = LocalDateTime.now();
        if (redeem.getValidStartTime() != null && now.isBefore(redeem.getValidStartTime())) {
            throw new BizException(CommonErrorCode.PARAM_ERROR);
        }
        if (redeem.getValidEndTime() != null && now.isAfter(redeem.getValidEndTime())) {
            throw new BizException(CommonErrorCode.PARAM_ERROR);
        }

        // 幂等情形 3：条件更新抢占（并发下只有一方 rows = 1）
        redeem.setStatus(RedeemCode.STATUS_USED);
        redeem.setUsedUserId(userId);
        redeem.setUsedTime(now);
        int rows = redeemCodeMapper.update(redeem, new LambdaQueryWrapper<RedeemCode>()
                .eq(RedeemCode::getId, redeem.getId())
                .eq(RedeemCode::getStatus, RedeemCode.STATUS_UNUSED));
        if (rows == 0) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }

        Coupon coupon = redeem.getCouponId() == null ? null : couponMapper.selectById(redeem.getCouponId());
        if (coupon == null || !Coupon.STATUS_ENABLED.equals(coupon.getStatus())) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }

        CouponGrant grant = new CouponGrant();
        grant.setCouponId(coupon.getId());
        grant.setCouponName(coupon.getCouponName());
        grant.setUserId(userId);
        grant.setBatchNo(redeem.getBatchNo());
        grant.setGrantType(CouponGrant.GRANT_REDEEM);
        grant.setGrantAmount(coupon.getDiscountAmount());
        grant.setStatus(CouponGrant.STATUS_UNUSED);
        grant.setGrantTime(now);
        couponGrantMapper.insert(grant);

        return new RedeemResultView(grant.getId(), coupon.getCouponName(),
                grant.getGrantAmount(), false);
    }

    private CouponGrantView toView(CouponGrant g, Coupon coupon) {
        return new CouponGrantView(g.getId(), g.getCouponId(), g.getCouponName(),
                g.getGrantAmount(), g.getStatus(), statusText(g.getStatus()),
                g.getGrantTime(), g.getUsedTime(),
                coupon == null ? null : coupon.getMinAmount(),
                coupon == null ? null : coupon.getValidEndTime());
    }

    /** 券状态中文名（四值）。 */
    public static String statusText(String status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case CouponGrant.STATUS_UNUSED -> "未使用";
            case CouponGrant.STATUS_USED -> "已使用";
            case CouponGrant.STATUS_VOIDED -> "已作废";
            case CouponGrant.STATUS_EXPIRED -> "已过期";
            default -> status;
        };
    }
}
