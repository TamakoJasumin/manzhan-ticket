package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.PageVo;
import com.manzhan.api.miniapp.dto.order.OrderCancelVo;
import com.manzhan.api.miniapp.dto.order.OrderCreateRequest;
import com.manzhan.api.miniapp.dto.order.OrderDetailVo;
import com.manzhan.api.miniapp.dto.order.OrderItemSummaryVo;
import com.manzhan.api.miniapp.dto.order.OrderItemVo;
import com.manzhan.api.miniapp.dto.order.OrderListVo;
import com.manzhan.api.miniapp.dto.order.OrderSummaryVo;
import com.manzhan.api.miniapp.dto.order.OrderTicketVo;
import com.manzhan.api.miniapp.dto.order.OrderVo;
import com.manzhan.api.miniapp.dto.order.PayRequest;
import com.manzhan.api.miniapp.dto.order.PayStatusVo;
import com.manzhan.api.miniapp.dto.order.PayVo;
import com.manzhan.api.miniapp.dto.order.RefundApplyVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.api.miniapp.security.CUserPrincipal;
import com.manzhan.api.miniapp.security.IdempotencySupport;
import com.manzhan.api.miniapp.security.RateLimitSupport;
import com.manzhan.common.constant.GlobalConstants;
import com.manzhan.common.core.PageQuery;
import com.manzhan.api.miniapp.error.CExtraErrorCode;
import com.manzhan.common.core.R;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.error.COrderErrorCode;
import com.manzhan.domain.order.model.OrderCancelView;
import com.manzhan.domain.order.model.OrderCreateCommand;
import com.manzhan.domain.order.model.OrderCreateItem;
import com.manzhan.domain.order.model.OrderCreateView;
import com.manzhan.domain.order.model.OrderDetailView;
import com.manzhan.domain.order.model.OrderItemView;
import com.manzhan.domain.order.model.OrderListItem;
import com.manzhan.domain.order.model.OrderSummary;
import com.manzhan.domain.order.model.OrderTab;
import com.manzhan.domain.order.model.OrderTicketSummary;
import com.manzhan.domain.order.model.PayStatusView;
import com.manzhan.domain.order.model.PrepayView;
import com.manzhan.domain.order.model.RefundApplySummary;
import com.manzhan.domain.order.service.OrderCreateService;
import com.manzhan.domain.order.service.OrderQueryService;
import com.manzhan.domain.order.service.PayService;
import com.manzhan.domain.user.service.UserAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
/**
 * 订单接口（契约 §5.4 API-C-013 ~ 018）。
 *
 * <p><b>⚠️ 与 C 端其余接口的两处关键差异</b>：
 * <ol>
 *   <li><b>013 / 017 / 018 需要实名</b>（契约「需登录 + 需实名」）。
 *       故本类在这三个方法开头显式调 {@code UserAccountService#requireRealnameVerified}，
 *       抛 40110 让前端引导去实名 —— 不在领域服务里隐式做，否则
 *       「为什么购物车能加、下单说没实名」这类问题很难定位。</li>
 *   <li><b>013 必须带 {@code X-Idempotency-Key}</b>。重复提交返回<b>首次订单</b>，
 *       <b>不重复锁库存</b> —— 这是防「用户网络卡顿连点两次下单」的唯一手段，
 *       否则会真的扣两笔库存。</li>
 * </ol>
 */
@RestController
@RequestMapping("/api/orders")
@Tag(name = "订单", description = "创建 / 列表 / 统计 / 详情 / 取消 / 发起支付")
public class OrderController {

    /** 下单限流：10 次/分钟/用户（契约 API-C-013）。 */
    private static final int ORDER_LIMIT = 10;

    private static final Duration ORDER_WINDOW = Duration.ofMinutes(1);

    /** 下单幂等窗口：24 小时（Part G / 契约 API-C-013）。 */
    private static final Duration ORDER_IDEM_TTL = Duration.ofHours(24);

    /** 幂等场景名（键 {@code c:idem:order:{userId}:{key}}）。 */
    private static final String IDEM_SCENE_ORDER = "order";

    private final OrderCreateService orderCreateService;
    private final OrderQueryService orderQueryService;
    private final PayService payService;
    private final UserAccountService userAccountService;
    private final IdempotencySupport idempotencySupport;
    private final RateLimitSupport rateLimitSupport;

    public OrderController(OrderCreateService orderCreateService,
                           OrderQueryService orderQueryService,
                           PayService payService,
                           UserAccountService userAccountService,
                           IdempotencySupport idempotencySupport,
                           RateLimitSupport rateLimitSupport) {
        this.orderCreateService = orderCreateService;
        this.orderQueryService = orderQueryService;
        this.payService = payService;
        this.userAccountService = userAccountService;
        this.idempotencySupport = idempotencySupport;
        this.rateLimitSupport = rateLimitSupport;
    }

    /**
     * API-C-013：创建订单（<b>需实名</b>）。
     *
     * <p><b>幂等时序</b>：① 占位失败 → 说明是重复请求，取回首次订单号原样返回；
     * ② 正常下单；③ <b>无论成败都把占位还回去</b> —— 失败必须让用户能用<b>原键重试</b>
     * （库存不足是瞬时状态，换个键重试反而会绕过幂等保护）。
     */
    @PostMapping
    @Operation(summary = "创建订单",
            description = "需实名；X-Idempotency-Key 必填（24h 幂等，重复提交返回首次订单）；10 次/分钟")
    public R<OrderVo> create(@RequestHeader(value = GlobalConstants.IDEMPOTENCY_KEY_HEADER,
            required = false) String idempotencyKey,
            @Valid @RequestBody OrderCreateRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        // 实名前置（BR-BUY-001）：购物车能加不代表能下单
        userAccountService.requireRealnameVerified(userId);
        rateLimitSupport.check(IDEM_SCENE_ORDER, String.valueOf(userId), ORDER_LIMIT, ORDER_WINDOW);

        String idemKey = normalizeKey(idempotencyKey);
        if (idemKey != null) {
            if (!idempotencySupport.tryAcquire(IDEM_SCENE_ORDER, userId, idemKey, ORDER_IDEM_TTL)) {
                // 重复提交：返回首次订单，不重复锁库存
                String firstOrderNo = idempotencySupport.getResult(
                        IDEM_SCENE_ORDER, userId, idemKey);
                OrderCreateView first = orderCreateService.findIdempotentOrder(userId, firstOrderNo);
                if (first != null) {
                    return R.ok(toVo(first));
                }
                // 拿不到首次结果（首次仍在处理中）→ 提示重试，不重复下单
                throw new BizException(CExtraErrorCode.DUPLICATE_REQUEST);
            }
        }
        try {
            OrderCreateView view = orderCreateService.create(userId, new OrderCreateCommand(
                    request.source(), request.eventId(),
                    request.items().stream().map(OrderController::toCommandItem).toList(),
                    request.contactName(), request.contactPhone(), request.userRemark(),
                    request.couponGrantId()));
            if (idemKey != null) {
                idempotencySupport.storeResult(IDEM_SCENE_ORDER, userId, idemKey,
                        view.orderNo(), ORDER_IDEM_TTL);
            }
            return R.ok(toVo(view));
        } catch (RuntimeException ex) {
            // 失败归还占位：允许用原键重试（换个键重试会绕过幂等保护）
            if (idemKey != null) {
                idempotencySupport.release(IDEM_SCENE_ORDER, userId, idemKey);
            }
            throw ex;
        }
    }

    /**
     * API-C-014：我的订单列表（按 Tab 筛选）。
     *
     * <p><b>只保留 {@code tab} 一种写法</b>：历史上同时支持 {@code status} 单值、
     * {@code status} 逗号分隔、{@code statuses} 数组三种写法，等于把一个业务概念
     * 拆成三个入口，前端爱用哪个用哪个。而「已完成」Tab 是 {@code CLOSED + COMPLETED}
     * 的合并组，用单值写法永远取不全 —— 这就是「角标 4、列表空」的成因。
     * 现在分组规则收进 {@link OrderTab}，前端只需知道 {@code tab} 一个参数。
     */
    @GetMapping
    @Operation(summary = "订单列表",
            description = "tab 为唯一筛选参数：ALL（默认，不传即此值）/ PENDING_PAY / "
                    + "PROCESSING / COMPLETED / AFTER_SALE；非法值返回 40002。"
                    + "返回明细摘要与可用操作 actions；分页含 hasNext")
    public R<PageVo<OrderListVo>> list(@RequestParam(defaultValue = "ALL") String tab,
                                       PageQuery query) {
        Long userId = CSecurityUtils.currentUserId();
        var page = orderQueryService.pageOrders(userId, parseTab(tab), query);
        return R.ok(PageVo.of(page.getRecords().stream()
                .map(OrderController::toListVo).toList(),
                page.getTotal(), page.getCurrent(), page.getSize()));
    }

    /**
     * 解析 {@code tab} 参数为 {@link OrderTab}。
     *
     * <p>非法值抛 {@code 40002}（{@link CommonErrorCode#PARAM_ERROR}），
     * <b>而非静默返回空列表</b> —— 静默返空是旧写法的另一个坑：前端传错值只会看到
     * 一个空列表，既没有报错也没有线索，只能靠人肉比对。
     */
    private static OrderTab parseTab(String tab) {
        try {
            return OrderTab.parse(tab);
        } catch (IllegalArgumentException ex) {
            throw new BizException(CommonErrorCode.PARAM_ERROR, "订单 Tab 取值非法：" + tab);
        }
    }

    /**
     * API-C-015：订单状态统计（四个 Tab 计数）。
     *
     * <p>路径必须在 {@code /{id}} 之前声明能被 Spring 正确区分 ——
     * {@code /summary} 与 {@code /{id}} 的字面量优先级由 Spring 的
     * {@code PathPattern} 比较器处理（精确路径优先于变量段），无需额外配置。
     */
    @GetMapping("/summary")
    @Operation(summary = "订单状态统计",
            description = "四个 Tab 计数：待支付 / 处理中 / 已完成 / 售后；四者之和等于 allCount。"
                    + "分组口径与订单列表共用 OrderTab（同一份字典），故角标数与对应 tab "
                    + "的列表条数必然一致")
    public R<OrderSummaryVo> summary() {
        OrderSummary summary = orderQueryService.summary(CSecurityUtils.currentUserId());
        return R.ok(new OrderSummaryVo(summary.allCount(), summary.pendingPayCount(),
                summary.processingCount(), summary.completedCount(), summary.afterSaleCount()));
    }

    /** API-C-016：订单详情（含票券与退款摘要；<b>不含二维码</b>）。 */
    @GetMapping("/{id}")
    @Operation(summary = "订单详情",
            description = "越权按 40216 处理；含票券摘要（无二维码）与退款申请摘要")
    public R<OrderDetailVo> detail(@PathVariable Long id) {
        OrderDetailView view = orderQueryService.detail(CSecurityUtils.currentUserId(), id);
        OrderListItem o = view.order();
        return R.ok(new OrderDetailVo(
                o.orderId(), o.orderNo(),
                o.status(), o.statusText(), o.eventId(), o.eventTitle(),
                view.eventStartTime(), view.eventEndTime(), view.venue(),
                value(o.totalAmount()), value(o.discountAmount()),
                value(o.payAmount()), value(o.paidAmount()),
                value(o.refundedAmount()), o.itemCount(), o.ticketCount(),
                o.createdAt(), o.payTime(), o.expireTime(), view.closeTime(), view.closeReason(),
                view.contactName(), view.contactPhoneMask(), view.userRemark(), view.payType(),
                view.items().stream().map(OrderController::toItemVo).toList(),
                view.tickets().stream().map(OrderController::toTicketVo).toList(),
                view.refundApplies().stream().map(OrderController::toRefundVo).toList(),
                view.actions().stream().map(Enum::name).toList()));
    }

    /** API-C-017：取消订单（<b>需实名</b>；释放锁定库存，幂等）。 */
    @PostMapping("/{id}/cancel")
    @Operation(summary = "取消订单",
            description = "需实名；仅 PENDING_PAY 可取消；释放锁定库存；重复取消幂等")
    public R<OrderCancelVo> cancel(@PathVariable Long id,
                                    @RequestBody(required = false) CancelRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        userAccountService.requireRealnameVerified(userId);
        OrderCancelView view = orderQueryService.cancel(userId, id,
                request == null ? null : request.reason());
        return R.ok(new OrderCancelVo(view.orderId(), view.status(),
                view.closeTime(), view.closeReason()));
    }

    /**
     * API-C-018：发起支付（<b>需实名</b>）。
     *
     * <p>{@code openid} 缺省时取 JWT 里的 openid（代付场景可显式传入）。
     */
    @PostMapping("/{id}/pay")
    @Operation(summary = "发起支付",
            description = "需实名；返回 wx.requestPayment 所需参数；timeStamp 为字符串；重复调用返回缓存参数")
    public R<PayVo> pay(@PathVariable Long id, @RequestBody(required = false) PayRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        userAccountService.requireRealnameVerified(userId);
        CUserPrincipal principal = CSecurityUtils.currentPrincipal();
        String openid = request == null || request.openid() == null || request.openid().isBlank()
                ? principal.openid() : request.openid().trim();
        PrepayView view = payService.prepay(userId, id, openid);
        return R.ok(new PayVo(view.orderNo(), view.timeStamp(), view.nonceStr(),
                view.packageValue(), view.signType(), view.paySign(), view.payAmount()));
    }

    /**
     * API-C-113：支付结果主动查询（<b>回调丢失兜底</b>，P1）。
     *
     * <p><b>为什么必须有它</b>：支付结果通知（API-C-019）是<b>微信服务端推给后端</b>的，
     * 用户在 {@code wx.requestPayment} 点「取消/返回」与「后端是否已收到通知」
     * <b>没有任何因果关系</b>。前端若靠猜：猜「成功」会让用户在票还没出时看到成功，
     * 猜「失败」会让已付款用户看到失败并引导重复下单。
     *
     * <p><b>只读本地，不调微信</b>：本方法<b>不</b>走
     * {@link PayService#queryAndSync}，只调 {@code statusOf}。
     * 理由是「主动查单补出票」是 {@code order-pay-query} <b>定时任务</b>的职责
     * （该任务本轮未实现，见 DEMO-LOOP-DESIGN §2.3 D3）；
     * 若让页面顺带触发补票，一次页面刷新就会产生写操作与Redis 锁竞争，
     * 且用户连点会反复触发 —— 这类副作用不该由一个「查询」接口承担。
     *
     * <p><b>幂等</b>：纯读，无副作用。
     * <b>越权</b>：经 {@code requireOwned} 校验，违规按40216 处理。
     */
    @GetMapping("/{id}/pay-status")
    @Operation(summary = "支付结果主动查询",
            description = "回调丢失兜底：页面在 wx.requestPayment 返回后轮询本接口确认终态；"
                    + "只读本地状态，不触发补票；越权按 40216 处理")
    public R<PayStatusVo> payStatus(@PathVariable Long id) {
        Long userId = CSecurityUtils.currentUserId();
        // requireOwned：越权与不存在统一按 40216，避免订单号存在性探测
        Order order = orderQueryService.requireOwned(userId, id);
        PayStatusView view = payService.statusOf(order);
        if (view == null) {
            // requireOwned 已保证订单存在，statusOf 仅在入参为 null 时返回 null
            throw new BizException(COrderErrorCode.ORDER_NOT_FOUND);
        }
        return R.ok(new PayStatusVo(view.orderId(), view.orderNo(), view.status(),
                view.statusText(), view.payStatus(), view.paid(), view.paidAmount(),
                view.payTime(), view.ticketCount(), view.expireTime(),
                view.closeReason(), view.lastQueryTime()));
    }

    // ==================== 内部 ====================

    /** 取消原因（契约允许为空，故单独一个可空请求体）。 */
    public record CancelRequest(String reason) {
    }

    /**
     * API 层 DTO → 领域命令对象。
     *
     * <p>刻意<b>不复用同一个类型</b>：入参是「前端传了什么」（可含前端特有约束），
     * 命令是「业务要执行什么」。两者字段名恰好一致时才用映射分开 ——
     * 混用会让 DTO 上的校验注解跟着进入领域层。
     */
    private static OrderCreateItem toCommandItem(
            com.manzhan.api.miniapp.dto.order.OrderCreateItem item) {
        return new OrderCreateItem(item.ticketTypeId(), item.sessionId(),
                item.quantity(), item.realnameIds());
    }

    /** 幂等键：缺失时返回 {@code null}（跳过幂等，靠业务唯一性兜底）。 */
    private static String normalizeKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return null;
        }
        return idempotencyKey.trim();
    }

    private static long value(Long amount) {
        return amount == null ? 0L : amount;
    }

    private static OrderVo toVo(OrderCreateView v) {
        return new OrderVo(v.orderId(), v.orderNo(), v.status(), v.totalAmount(),
                v.discountAmount(), v.payAmount(), v.itemCount(), v.expireTime(),
                v.items().stream().map(OrderController::toItemVo).toList());
    }

    private static OrderItemVo toItemVo(OrderItemView v) {
        return new OrderItemVo(v.orderItemId(), v.ticketTypeId(), v.ticketTypeName(),
                v.sessionId(), v.sessionName(), v.ticketCategory(), v.unitPrice(),
                v.quantity(), v.totalAmount(), v.ticketCount(), v.refundQuantity(),
                v.entryLimitSnapshot());
    }

    private static OrderListVo toListVo(OrderListItem v) {
        return new OrderListVo(v.orderId(), v.orderNo(), v.eventId(), v.eventTitle(),
                v.eventCoverUrl(), v.status(), v.statusText(), v.itemCount(), v.payAmount(),
                v.paidAmount(), v.refundedAmount(), v.createdAt(), v.payTime(),
                v.expireTime(),
                v.itemSummary().stream()
                        .map(s -> new OrderItemSummaryVo(s.ticketTypeName(), s.sessionName(),
                                s.quantity()))
                        .toList(),
                v.actions().stream().map(Enum::name).toList());
    }

    private static OrderTicketVo toTicketVo(OrderTicketSummary v) {
        return new OrderTicketVo(v.ticketId(), v.ticketNo(), v.status(), v.statusText(),
                v.realnameMask(), v.entryLimit(), v.usedCount());
    }

    private static RefundApplyVo toRefundVo(RefundApplySummary v) {
        return new RefundApplyVo(v.refundNo(), v.status(), v.statusText(),
                v.applyAmount(), v.submitTime());
    }
}