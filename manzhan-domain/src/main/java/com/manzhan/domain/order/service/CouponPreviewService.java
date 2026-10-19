package com.manzhan.domain.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.event.entity.TicketType;
import com.manzhan.domain.event.service.EventBrowseService;
import com.manzhan.domain.marketing.entity.Coupon;
import com.manzhan.domain.marketing.entity.CouponGrant;
import com.manzhan.domain.marketing.mapper.CouponGrantMapper;
import com.manzhan.domain.marketing.mapper.CouponMapper;
import com.manzhan.domain.marketing.service.CouponDeductService;
import com.manzhan.domain.order.model.CouponUsableView;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 优惠券「本单可用性 + 抵扣试算」（API-C-118，选券面板的唯一数据源）。
 *
 * <h3>为什么放在 order 域而不是 marketing 域</h3>
 * <p>试算需要三样东西同时在场：<b>票种价格</b>（event 域）、<b>券规则</b>（marketing 域）、
 * <b>本单活动与明细</b>（order 语义）。放进 marketing 会让 marketing 反向依赖 event；
 * 放进 order 则天然成立 —— 下单链路本来就要同时碰这两边（见 {@code OrderCreateService}）。
 *
 * <h3>为什么必须复用 {@link CouponDeductService#preview} 而不是自己再算一遍</h3>
 * <p>抵扣口径（满减 / 折扣券封顶 / 适用范围 / 门槛 / 不低于 0）是**唯一真源**。
 * 若这里另写一份「预估价」，一旦规则调整（比如折扣券封顶逻辑），预估价与真实扣款
 * 就会分叉，而用户看到的正是预估价 —— 这种缺陷极难在测试里被发现。
 * 代价是逐张券一次 grant + coupon 查询（N+1）；券数量级是个位数到几十，
 * 且只在用户主动打开选券面板时触发，**用可接受的读放大换口径唯一，是划得来的**。
 *
 * <h3>不可用为什么用「逐张返回结论」而不是抛异常</h3>
 * <p>面板要同时渲染「可用 / 不可用（附原因）」两组。抛异常会让前端为了展示
 * 「这张为什么不能用」而去解析错误通道，且拿不到统一数据形状。见
 * {@link CouponUsableView} 的说明。
 */
@Service
public class CouponPreviewService {

    /** 试算上限：券再多也不该在选券面板里滚 200 屏，超出部分让用户去卡包看 */
    private static final int MAX_PREVIEW = 100;

    private final EventBrowseService eventBrowseService;
    private final CouponGrantMapper couponGrantMapper;
    private final CouponMapper couponMapper;
    private final CouponDeductService couponDeductService;

    public CouponPreviewService(EventBrowseService eventBrowseService,
                                CouponGrantMapper couponGrantMapper,
                                CouponMapper couponMapper,
                                CouponDeductService couponDeductService) {
        this.eventBrowseService = eventBrowseService;
        this.couponGrantMapper = couponGrantMapper;
        this.couponMapper = couponMapper;
        this.couponDeductService = couponDeductService;
    }

    /**
     * 试算当前用户在本单下每张券的可用性与抵扣额。
     *
     * @param userId     下单用户（券必须归属本人）
     * @param eventId    本单活动 ID
     * @param quantities 逐票种数量（ticketTypeId → quantity），用于算小计与适用范围
     * @param grantIds   指定要试算的券；为空 / null 时取该用户全部「未使用」券
     * @return 逐张结论，可用券排在前面、同组内按发放时间倒序
     */
    public List<CouponUsableView> check(Long userId, Long eventId,
                                        Map<Long, Integer> quantities, List<Long> grantIds) {
        List<CouponGrant> grants = loadGrants(userId, grantIds);
        if (grants.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> subtotals = subtotalsOf(eventId, quantities);
        Map<Long, Coupon> coupons = couponsOf(grants);

        List<CouponUsableView> usable = new ArrayList<>();
        List<CouponUsableView> unusable = new ArrayList<>();
        for (CouponGrant grant : grants) {
            CouponUsableView view = evaluate(userId, eventId, subtotals, grant, coupons.get(grant.getCouponId()));
            (view.usable() ? usable : unusable).add(view);
        }
        usable.addAll(unusable);
        return usable;
    }

    /**
     * 逐票种小计（分）。
     *
     * <p>跨活动 / 已下架 / 不存在的票种<b>静默跳过</b>而不报错：选券面板不是下单闸门，
     * 明细此刻失效（比如购物车里某票种刚被下架）时，让用户看到「券都不可用」
     * 比弹一个 41006 更接近真实处境，且真正的拦截仍在 {@code createOrder}。
     */
    private Map<Long, Long> subtotalsOf(Long eventId, Map<Long, Integer> quantities) {
        Map<Long, Long> subtotals = new LinkedHashMap<>();
        if (quantities == null || quantities.isEmpty()) {
            return subtotals;
        }
        for (Map.Entry<Long, Integer> entry : quantities.entrySet()) {
            Long ticketTypeId = entry.getKey();
            int quantity = entry.getValue() == null ? 0 : entry.getValue();
            if (ticketTypeId == null || quantity <= 0) {
                continue;
            }
            TicketType ticketType;
            try {
                ticketType = eventBrowseService.requireTicketType(ticketTypeId);
            } catch (BizException e) {
                continue;
            }
            if (ticketType == null || !Objects.equals(eventId, ticketType.getEventId())) {
                continue;
            }
            long price = ticketType.getPrice() == null ? 0L : ticketType.getPrice();
            subtotals.merge(ticketType.getId(), price * quantity, Long::sum);
        }
        return subtotals;
    }

    /** 取待试算的券：指定 ID 时校验归属，否则取全部未使用券（上限 {@value #MAX_PREVIEW}）。 */
    private List<CouponGrant> loadGrants(Long userId, List<Long> grantIds) {
        LambdaQueryWrapper<CouponGrant> wrapper = new LambdaQueryWrapper<CouponGrant>()
                .eq(CouponGrant::getUserId, userId);
        if (grantIds == null || grantIds.isEmpty()) {
            wrapper.eq(CouponGrant::getStatus, CouponGrant.STATUS_UNUSED);
        } else {
            wrapper.in(CouponGrant::getId, grantIds);
        }
        wrapper.orderByDesc(CouponGrant::getGrantTime)
                .orderByDesc(CouponGrant::getId)
                .last("LIMIT " + MAX_PREVIEW);
        return couponGrantMapper.selectList(wrapper);
    }

    /** 批量取券模板（一次 IN 查询，避免逐张 N+1 取模板）。 */
    private Map<Long, Coupon> couponsOf(List<CouponGrant> grants) {
        List<Long> couponIds = grants.stream()
                .map(CouponGrant::getCouponId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (couponIds.isEmpty()) {
            return Map.of();
        }
        return couponMapper.selectBatchIds(couponIds).stream()
                .collect(Collectors.toMap(Coupon::getId, c -> c, (a, b) -> a));
    }

    /**
     * 单张券的结论：调 {@link CouponDeductService#preview} 试算，业务异常折成「不可用 + 原因」。
     */
    private CouponUsableView evaluate(Long userId, Long eventId, Map<Long, Long> subtotals,
                                      CouponGrant grant, Coupon coupon) {
        Integer minAmount = coupon == null ? null : coupon.getMinAmount();
        var validEndTime = coupon == null ? null : coupon.getValidEndTime();
        try {
            CouponDeductService.Deduction deduction =
                    couponDeductService.preview(userId, grant.getId(), eventId, subtotals);
            long discount = deduction == null ? 0L : deduction.discountAmount();
            return new CouponUsableView(grant.getId(), nameOf(grant, coupon), grant.getGrantAmount(),
                    minAmount, validEndTime, true, discount, null, null);
        } catch (BizException e) {
            return new CouponUsableView(grant.getId(), nameOf(grant, coupon), grant.getGrantAmount(),
                    minAmount, validEndTime, false, 0L, e.getCode(), reasonText(e));
        }
    }

    /** 券名取发放快照，缺失时退回模板名。 */
    private static String nameOf(CouponGrant grant, Coupon coupon) {
        if (grant.getCouponName() != null && !grant.getCouponName().isBlank()) {
            return grant.getCouponName();
        }
        return coupon == null ? "优惠券" : coupon.getCouponName();
    }

    /**
     * 把 411xx 折成可直接展示的短文案。
     *
     * <p>刻意<b>不用</b> {@code CMarketingErrorCode.message()} 的原文：那些文案是给
     * 「下单失败 toast」用的完整句（如「优惠券不存在或不可用」），而选券面板的
     * 不可用行只有一行位置，需要的是「满 200 元可用」这种短语。
     * 门槛里的金额由异常 args 带来，避免这里重复实现分转元。
     */
    private static String reasonText(BizException e) {
        return switch (e.getCode()) {
            case 41101 -> "优惠券不可用";
            case 41102 -> "已使用";
            case 41103 -> "已过期";
            case 41104 -> {
                Object[] args = e.getArgs();
                String threshold = args != null && args.length > 0 && args[0] != null
                        ? String.valueOf(args[0]) : "";
                yield threshold.isBlank() ? "未达使用门槛" : "满 " + threshold + " 元可用";
            }
            case 41105 -> "不适用于本单票种";
            default -> "本单不可用";
        };
    }
}
