package com.manzhan.api.miniapp.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.api.miniapp.dto.PageVo;
import com.manzhan.api.miniapp.dto.marketing.CouponGrantVo;
import com.manzhan.api.miniapp.dto.marketing.CouponUsableRequest;
import com.manzhan.api.miniapp.dto.marketing.CouponUsableVo;
import com.manzhan.api.miniapp.dto.marketing.RedeemRequest;
import com.manzhan.api.miniapp.dto.marketing.RedeemResultVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.R;
import com.manzhan.domain.marketing.model.CouponGrantView;
import com.manzhan.domain.marketing.model.RedeemResultView;
import com.manzhan.domain.marketing.service.PublicCouponService;
import com.manzhan.domain.order.model.CouponUsableView;
import com.manzhan.domain.order.service.CouponPreviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 优惠券与兑换码（契约 §6 API-C-106 / C-107 / C-118）。
 *
 * <p>三条路径前缀不同（{@code /api/coupons}、{@code /api/coupons/usable} 与
 * {@code /api/redeem}），故同放本类并用<b>完整路径</b>声明 —— 比拆多个单端点类更省，
 * 且三者同属「我的权益」这一语义，放一起反而更好找。
 *
 * <p><b>全部需登录且只作用于当前用户</b>：userId 由 {@link CSecurityUtils} 解析，
 * 不接受任何客户端传入的用户标识。
 */
@RestController
@RequestMapping("/api")
@Tag(name = "我的权益", description = "我的优惠券 / 选券试算 / 兑换码兑换")
public class CouponController {

    private final PublicCouponService publicCouponService;
    private final CouponPreviewService couponPreviewService;

    public CouponController(PublicCouponService publicCouponService,
                            CouponPreviewService couponPreviewService) {
        this.publicCouponService = publicCouponService;
        this.couponPreviewService = couponPreviewService;
    }

    /**
     * API-C-106：我的优惠券列表。
     *
     * @param status {@code UNUSED} 可用 / {@code USED} 已用 / {@code EXPIRED} 过期；不传返回全部
     */
    @GetMapping("/coupons")
    @Operation(summary = "我的优惠券",
            description = "需登录；status 可选（UNUSED/USED/EXPIRED），不传返回全部；"
                    + "金额单位为分")
    public R<PageVo<CouponGrantVo>> coupons(@RequestParam(required = false) String status,
                                            PageQuery query) {
        Long userId = CSecurityUtils.currentUserId();
        Page<CouponGrantView> page = publicCouponService.myCoupons(userId, status, query);
        return R.ok(PageVo.of(page.getRecords().stream().map(CouponController::toVo).toList(),
                page.getTotal(), query.normalizedPageNum(), query.normalizedPageSize()));
    }

    /**
     * API-C-118：本单优惠券可用性与抵扣试算（选券面板的唯一数据源）。
     *
     * <p><b>只读，不占用</b>：不写 {@code coupon_grant}、不扣 {@code coupon.used_count}，
     * 真正的核销发生在 {@code POST /api/orders} 的同一事务内（BR-COUPON-002）。
     * 因此前端可以随意反复调用（切换票种、改数量），不必担心「算一次占一张」。
     *
     * <p>不可用的券<b>不报错</b>，而是带 {@code reasonCode / reasonText} 返回，
     * 供面板置灰并说明原因。
     */
    @PostMapping("/coupons/usable")
    @Operation(summary = "本单券可用性试算",
            description = "需登录；只读不占用。传明细（票种+数量），价格由服务端查库；"
                    + "grantIds 为空则试算该用户全部未使用券；金额单位为分")
    public R<List<CouponUsableVo>> usable(@Valid @RequestBody CouponUsableRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        List<CouponUsableView> views = couponPreviewService.check(
                userId, request.eventId(), request.quantities(), request.grantIds());
        return R.ok(views.stream().map(CouponController::toVo).toList());
    }

    /**
     * API-C-107：兑换码兑换（幂等）。
     *
     * <p>重复兑换<b>不报错</b>：返回 {@code duplicated=true} 与上次发放的券，
     * 前端据此提示「你已兑换过」并引导去卡包，而不是让用户以为失败再输一次。
     */
    @PostMapping("/redeem")
    @Operation(summary = "兑换码兑换",
            description = "需登录；幂等 —— 同一用户重复兑换返回原结果（duplicated=true）；"
                    + "码不存在/已作废/已过期/被他人使用返回失败")
    public R<RedeemResultVo> redeem(@Valid @RequestBody RedeemRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        RedeemResultView v = publicCouponService.redeem(userId, request.redeemCode());
        return R.ok(new RedeemResultVo(v.grantId(), v.couponName(), v.grantAmount(), v.duplicated()));
    }

    private static CouponGrantVo toVo(CouponGrantView v) {
        return new CouponGrantVo(v.grantId(), v.couponId(), v.couponName(), v.grantAmount(),
                v.status(), v.statusText(), v.grantTime(), v.usedTime(), v.usable(),
                v.minAmount(), v.validEndTime());
    }

    private static CouponUsableVo toVo(CouponUsableView v) {
        return new CouponUsableVo(v.grantId(), v.couponName(), v.grantAmount(), v.minAmount(),
                v.validEndTime(), v.usable(), v.discountAmount(), v.reasonCode(), v.reasonText());
    }
}
