package com.manzhan.domain.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.manzhan.common.constant.RedisPrefix;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.entity.EventSession;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.event.mapper.EventSessionMapper;
import com.manzhan.domain.event.service.StockService;
import com.manzhan.domain.integration.wx.WxPayProvider;
import com.manzhan.domain.integration.wx.WxPrepay;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.entity.OrderItem;
import com.manzhan.domain.order.entity.PaymentRecord;
import com.manzhan.domain.order.error.COrderErrorCode;
import com.manzhan.domain.order.mapper.OrderItemMapper;
import com.manzhan.domain.order.mapper.OrderMapper;
import com.manzhan.domain.order.mapper.PaymentRecordMapper;
import com.manzhan.domain.order.model.PayNotifyPayload;
import com.manzhan.domain.order.model.PayStatusView;
import com.manzhan.domain.order.model.PrepayView;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import com.manzhan.domain.ticket.service.QrTokenService;
import com.manzhan.domain.user.entity.Realname;
import com.manzhan.domain.user.mapper.RealnameMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * C 端支付领域服务（API-C-018 发起支付 / 019 支付回调，TIC-010 / TIC-011）。
 *
 * <p><b>【依赖微信】</b>：{@link #prepay} 与 {@link #handleNotify} 经
 * {@link WxPayProvider} 接口调用微信能力。业务代码只依赖接口，
 * 桩（{@code manzhan.wx.provider=stub}）与真实实现按配置切换，<b>换真实实现零改业务代码</b>。
 *
 * <h3>回调处理的五道防线（§D.3 时序图）</h3>
 * <ol>
 *   <li><b>验签 + 交易状态</b>（{@link WxPayProvider#verifyAndDecrypt} 与
 *       {@code payload.tradeState()}）：验签失败 → 40402，Controller 返回
 *       {@code {"code":"FAIL"}} 触发微信重推；{@code trade_state} 非
 *       {@link PayNotifyPayload#TRADE_STATE_SUCCESS} 时<b>静默返回</b>
 *       —— 不出票、也不触发重推（2026-10-13 补：这不是「我们处理失败」，
 *       而是「这笔支付本就不该出票」，重推同一状态毫无价值）；</li>
 *   <li><b>分布式锁</b> {@code biz:lock:order:pay-notify:{transactionId}}：
 *       按微信交易号加锁，挡掉同一笔支付的并发重推；</li>
 *   <li><b>幂等</b>：按 {@code uk_payment_transaction_id} 查 {@code payment_record}，
 *       已 SUCCESS → 直接返回成功（BR-PAY-003）。这让微信的「至少一次」投递语义安全；</li>
 *   <li><b>金额校验</b>：{@code amount.total == order.pay_amount}，
 *       不符 → 40403，<b>不出票、不改状态</b>（BR-PAY-002）—— 防「一元钱买十张票」的最后一道闸；</li>
 *   <li><b>单事务</b>：order → PAID + INSERT payment_record + 逐张出票 + 锁定转已售，
 *       任一张失败整体回滚并返回 FAIL（BR-PAY-008）。</li>
 * </ol>
 *
 * <p><b>锁与唯一索引为何都要</b>：锁有持有时长（10s），极端情况会在回调处理中失效；
 * 唯一索引才是「绝不重复出票」的最终保障。两者是「性能优化」与「正确性兜底」的关系，不可互相替代。
 *
 * <p><b>关单后补支付</b>（BR-PAY-005）：订单已 CLOSED 但收到成功回调时<b>以支付为准</b> ——
 * 置 PAID、锁定库存转已售、出票，并在关闭原因里留「关单后补支付」标记。
 * 用户确实付了钱就不该损失票，这是「支付语义优先于状态机一致性」的典型取舍。
 */
@Service
public class PayService {

    private static final Logger log = LoggerFactory.getLogger(PayService.class);

    /** 支付回调锁前缀（Part G 约定） */
    private static final String PAY_NOTIFY_LOCK_PREFIX = RedisPrefix.BIZ_LOCK + "order:pay-notify:";

    /** 下单支付锁前缀（防并发重复下单） */
    private static final String PAY_LOCK_PREFIX = RedisPrefix.BIZ_LOCK + "order:pay:";

    /** 分布式锁等待时长（秒）；不指定租约，交给 Redisson 看门狗自动续期 */
    private static final long LOCK_WAIT_SECONDS = 3L;

    /** 统一时区（与 GlobalConstants 一致） */
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    /** 票券码前缀 */
    private static final String TICKET_NO_PREFIX = "TK";

    /** 关单后补支付无法履约时的原路退款单号前缀（幂等键） */
    private static final String CLOSED_PAY_REFUND_PREFIX = "RF";

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final PaymentRecordMapper paymentRecordMapper;
    private final TicketMapper ticketMapper;
    private final RealnameMapper realnameMapper;
    private final EventMapper eventMapper;
    private final EventSessionMapper eventSessionMapper;
    private final StockService stockService;
    private final QrTokenService qrTokenService;
    private final OrderQueryService orderQueryService;
    private final OrderRealnameBindingStore realnameBindingStore;
    private final WxPayProvider wxPayProvider;
    private final PayNotifyProperties payNotifyProperties;
    private final RedissonClient redissonClient;

    public PayService(OrderMapper orderMapper,
                      OrderItemMapper orderItemMapper,
                      PaymentRecordMapper paymentRecordMapper,
                      TicketMapper ticketMapper,
                      RealnameMapper realnameMapper,
                      EventMapper eventMapper,
                      EventSessionMapper eventSessionMapper,
                      StockService stockService,
                      QrTokenService qrTokenService,
                      OrderQueryService orderQueryService,
                      OrderRealnameBindingStore realnameBindingStore,
                      WxPayProvider wxPayProvider,
                      PayNotifyProperties payNotifyProperties,
                      RedissonClient redissonClient) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.paymentRecordMapper = paymentRecordMapper;
        this.ticketMapper = ticketMapper;
        this.realnameMapper = realnameMapper;
        this.eventMapper = eventMapper;
        this.eventSessionMapper = eventSessionMapper;
        this.stockService = stockService;
        this.qrTokenService = qrTokenService;
        this.orderQueryService = orderQueryService;
        this.realnameBindingStore = realnameBindingStore;
        this.wxPayProvider = wxPayProvider;
        this.payNotifyProperties = payNotifyProperties;
        this.redissonClient = redissonClient;
    }

    // ==================== API-C-018 发起支付 ====================

    /**
     * 发起支付（微信 JSAPI 统一下单）。
     *
     * <p><b>幂等</b>：同一订单重复调用返回缓存的支付参数（{@code c:pay:prepay:{orderId}}），
     * 不重复调统一下单 —— 统一下单有配额成本且会产生无效预支付单。
     * <b>并发</b>：订单维度加锁 {@code biz:lock:order:pay:{orderId}}。
     *
     * @param userId  当前用户（必须为订单归属人，BR-PAY-011）
     * @param openid  支付人 openid（可空，为空时由 Controller 从 JWT claims 取）
     * @throws BizException 40216（不存在 / 越权）/ 40201（已关闭）/ 40217（已超时）/
     *                      40202（已支付）/ 40204（已退款）/ 40404（微信下单失败）
     */
    public PrepayView prepay(Long userId, Long orderId, String openid) {
        Order order = orderQueryService.requireOwned(userId, orderId);

        if (Order.STATUS_PAID.equals(order.getStatus())
                || Order.STATUS_COMPLETED.equals(order.getStatus())) {
            throw new BizException(COrderErrorCode.ORDER_ALREADY_PAID);
        }
        if (Order.STATUS_REFUNDED.equals(order.getStatus())) {
            throw new BizException(COrderErrorCode.ORDER_ALREADY_REFUNDED);
        }
        if (!Order.STATUS_PENDING_PAY.equals(order.getStatus())) {
            throw new BizException(COrderErrorCode.ORDER_CLOSED);
        }
        if (order.getExpireTime() != null && order.getExpireTime().isBefore(LocalDateTime.now())) {
            throw new BizException(COrderErrorCode.ORDER_EXPIRED);
        }
        long payAmount = order.getPayAmount() == null ? 0L : order.getPayAmount();
        if (payAmount <= 0) {
            throw new BizException(COrderErrorCode.PAY_PRECHECK_FAILED);
        }

        // 缓存命中直接返回，避免重复统一下单
        PrepayView cached = readPrepayCache(order);
        if (cached != null) {
            return cached;
        }

        RLock lock = redissonClient.getLock(PAY_LOCK_PREFIX + orderId);
        if (!tryLock(lock)) {
            // 锁竞争失败：极可能是同一订单正在统一下单，读缓存（可能已有结果）
            PrepayView retried = readPrepayCache(order);
            if (retried != null) {
                return retried;
            }
            throw new BizException(COrderErrorCode.PAY_QUERY_PENDING);
        }
        try {
            // 双检：拿到锁后再看一次缓存（可能在前面的等待期间已被写入）
            PrepayView retried = readPrepayCache(order);
            if (retried != null) {
                return retried;
            }
            Event event = eventMapper.selectById(order.getEventId());
            String description = (event == null ? "漫展门票" : event.getTitle()) + " 门票";
            WxPrepay prepay = wxPayProvider.jsapiPrepay(order.getOrderNo(), payAmount, openid,
                    description, payNotifyProperties.getNotifyUrl());
            if (prepay == null || prepay.prepayId() == null || prepay.prepayId().isBlank()) {
                throw new BizException(COrderErrorCode.WX_PREPAY_FAILED);
            }
            PrepayView view = new PrepayView(order.getOrderNo(), prepay.timeStamp(),
                    prepay.nonceStr(), prepay.packageValue(), prepay.signType(), prepay.paySign(),
                    payAmount);
            writePrepayCache(order, view);
            return view;
        } finally {
            lock.unlock();
        }
    }

    // ==================== API-C-019 支付回调 ====================

    /**
     * 支付回调处理（含出票）。
     *
     * <p><b>2026-10-13 补防线 1.5</b>：验签通过后还必须 {@code trade_state == SUCCESS}
     * 才继续（非 SUCCESS 静默返回、不出票），与查单路径 {@link #queryAndSync} 的口径对齐。
     *
     * @param headers 微信验签相关请求头
     * @param body    回调报文原文（写入 {@code payment_record.callback_content} 供排障）
     * @param payload 已解析的关键字段
     * @throws BizException 40402（验签失败 / 报文缺商户订单号）/
     *                      40403（金额不符）/ 40050（订单不存在）
     */
    @Transactional(rollbackFor = Exception.class)
    public void handleNotify(Map<String, String> headers, String body, PayNotifyPayload payload) {
        // ---- 防线 1：验签 + 解密 ----
        // 2026-10-14：由 verifyNotify(返回 boolean) 改为 verifyAndDecrypt(返回 WxNotifyResult)。
        // 真实实现下回调 body 是 {"resource":{"ciphertext":...}} 的密文信封，
        // 「验签」与「AES-256-GCM 解密」必须成对发生，布尔返回值无法承载解密后的明文。
        //
        // 本方法是资金安全的**最终关口**，因此即便 PayNotifyController 已在 HTTP 层
        // 做过一次验签解密（那次是为了拿到明文去解析 payload），这里仍独立再验一次：
        // 不能假设所有调用方都已验签（DemoPayConfirmController 就直接调用本方法）。
        // 重复的代价是一次 RSA 验签 + AES 解密（微秒级），换来「防线不依赖调用方」。
        WxPayProvider.WxNotifyResult notifyResult = wxPayProvider.verifyAndDecrypt(headers, body);
        if (notifyResult == null || !notifyResult.verified()) {
            log.error("支付回调验签失败：outTradeNo={}",
                    payload == null ? null : payload.outTradeNo());
            throw new BizException(COrderErrorCode.NOTIFY_VERIFY_FAILED);
        }
        if (payload == null || payload.outTradeNo() == null || payload.outTradeNo().isBlank()) {
            throw new BizException(COrderErrorCode.NOTIFY_VERIFY_FAILED);
        }

        // ---- 防线 1.5：交易状态必须是 SUCCESS（2026-10-13 补）----
        // 此前只验签、只校金额，未校 trade_state ⇒ 任何状态（NOTPAY / CLOSED / REFUND，
        // 或报文字段缺失解析成 null）都会被当作支付成功：订单置 PAID + 出票。
        // 查单路径 {@link #queryAndSync} 一直有这道校验（TRADE_STATE_SUCCESS.equals(...)），
        // 回调路径漏了 —— 属实现遗漏，而非有意的宽松。
        // 取舍：非 SUCCESS 时**静默返回**（不抛异常），语义是「这笔支付本就不该出票」，
        //   而不是「我们处理失败」；让微信重推同一状态毫无价值，只会造成 24h 无意义重试。
        //   但仍打 WARN 留痕。字段缺失（null）同样拒绝：宁可不确认，不可误出票。
        if (!PayNotifyPayload.TRADE_STATE_SUCCESS.equals(payload.tradeState())) {
            log.warn("支付回调 trade_state 非 SUCCESS，不出票：outTradeNo={}, tradeState={}",
                    payload.outTradeNo(), payload.tradeState());
            return;
        }

        // ---- 防线 2：分布式锁（按微信交易号，挡并发重推） ----
        RLock lock = redissonClient.getLock(PAY_NOTIFY_LOCK_PREFIX + payload.transactionId());
        if (!tryLock(lock)) {
            // 拿不到锁说明同一笔支付正在处理：按幂等成功返回，避免微信无谓重推
            log.info("支付回调并发命中锁，按幂等返回：transactionId={}", payload.transactionId());
            return;
        }
        try {
            handleNotifyLocked(payload, body);
        } finally {
            lock.unlock();
        }
    }

    /**
     * 锁内的回调处理（防线 3~5）。
     *
     * <p>抽成独立方法是为了让 {@link #handleNotify} 的锁边界一目了然；
     * <b>必须在已持有锁的前提下调用</b>，本方法自己不加锁。
     */
    private void handleNotifyLocked(PayNotifyPayload payload, String body) {
        // ---- 防线 3：幂等（uk_payment_transaction_id） ----
        PaymentRecord existing = findByTransactionId(payload.transactionId());
        if (existing != null && PaymentRecord.STATUS_SUCCESS.equals(existing.getStatus())) {
            log.info("支付回调已处理过，按幂等返回：transactionId={}", payload.transactionId());
            return;
        }

        Order order = orderQueryService.findByOrderNo(payload.outTradeNo());
        if (order == null) {
            // 订单不存在：回 FAIL 让微信重推，同时告警 —— 可能是我方数据缺失
            log.error("支付回调订单不存在：outTradeNo={}", payload.outTradeNo());
            throw new BizException(40050, "订单不存在");
        }

        // ---- 防线 4：金额校验（不符则不出票、不改状态） ----
        long payAmount = order.getPayAmount() == null ? 0L : order.getPayAmount();
        if (payload.totalAmount() == null || payload.totalAmount() != payAmount) {
            log.error("支付回调金额不符，拒绝出票：orderNo={}, notify={}, order={}",
                    payload.outTradeNo(), payload.totalAmount(), payAmount);
            throw new BizException(COrderErrorCode.PAY_AMOUNT_MISMATCH);
        }

        // 订单已支付但流水缺失（如流水曾写失败被人工修过）：补写流水后返回
        if (Order.STATUS_PAID.equals(order.getStatus())
                || Order.STATUS_COMPLETED.equals(order.getStatus())) {
            writePaymentRecord(order, payload, body, PaymentRecord.STATUS_SUCCESS);
            return;
        }

        boolean afterClosed = Order.STATUS_CLOSED.equals(order.getStatus());
        if (!afterClosed && !Order.STATUS_PENDING_PAY.equals(order.getStatus())) {
            throw new BizException(COrderErrorCode.ORDER_STATUS_NOT_ALLOWED);
        }

        List<OrderItem> items = orderItemsOf(order.getId());

        if (afterClosed) {
            // ★ 2026-10-15（审查修复 P0-1）：BR-PAY-005「关单后补支付以支付为准」的库存断链。
            // 关单/取消时库存已释放（StockService.release），此时直接 sell 会撞
            // sellStock 的 WHERE locked_stock >= qty：
            //   a) 无其他在锁订单 → affected=0 抛错 → 整单回滚 → 微信持续重推 FAIL
            //      → 用户已扣款却不出票，最终只能人工退款；
            //   b) 有其他在锁订单 → sell「偷」走别人的锁定量 → 库存三列失衡 → 超卖窗口。
            // 正确做法：先重新锁库（available 允许时锁入），再走正常 sell。
            for (OrderItem item : items) {
                int quantity = item.getQuantity() == null ? 0 : item.getQuantity();
                if (quantity > 0 && !stockService.lockDb(item.getTicketTypeId(), quantity)) {
                    // 库存真被后续订单抢完：无法履约 → 原路自动退款，订单保持 CLOSED，告警人工
                    autoRefundAndClose(order, payload, body,
                            "关单后补支付-库存不足，已原路退款（若退款失败见告警人工跟进）");
                    return;
                }
            }
        }

        // ---- 防线 5：单事务落库 ----
        LocalDateTime now = LocalDateTime.now();
        order.setStatus(Order.STATUS_PAID);
        order.setPayType(PayType.WXPAY);
        order.setPayTime(now);
        order.setPaidAmount(payload.totalAmount());
        if (afterClosed) {
            order.setCloseReason("关单后补支付（以支付为准）");
        }
        orderMapper.updateById(order);

        writePaymentRecord(order, payload, body, PaymentRecord.STATUS_SUCCESS);

        List<Ticket> issued;
        try {
            issued = issueTickets(order, items);
        } catch (DuplicateKeyException ex) {
            // ★ 2026-10-15（审查修复 P1-1）：撞 uk_ticket_identity（realname_id + session_id
            //   + ticket_category）—— 两个并发订单用同一证件买同一「票种 × 场次 × 类别」，
            //   下单时的限购 COUNT 两单都放行、支付回调出票时唯一约束只允许一个成功。
            //   旧行为：DuplicateKeyException 冒泡 → 整单回滚 → 回调返回 FAIL
            //   → 微信 24h 无限重推，而重推必然同样失败 → 用户已付款却永远无票。
            //   现行为：MySQL 重复键只中止当前语句、不中止事务，故可在此继续处理 ——
            //   作废本单已出的票、归还锁库存、原路退款、订单关闭、告警人工。
            //   不抛错是刻意的：抛了就是让微信无限重推。
            log.error("出票撞一证一票唯一约束，已原路退款并关闭订单：orderNo={}",
                    order.getOrderNo(), ex);
            voidIssuedTickets(order.getId());
            releaseLockedStock(order, items, "出票冲突关闭释放锁定库存");
            order.setStatus(Order.STATUS_CLOSED);
            autoRefundAndClose(order, payload, body,
                    "出票冲突（一证一票重复），已原路退款（若退款失败见告警人工跟进）");
            return;
        }

        // 锁定库存 → 已售（按票种聚合，一次调用）
        for (OrderItem item : items) {
            int quantity = item.getQuantity() == null ? 0 : item.getQuantity();
            if (quantity > 0) {
                stockService.sell(item.getTicketTypeId(), quantity, order.getId());
            }
        }

        order.setTicketCount(issued.size());
        orderMapper.updateById(order);

        log.info("支付成功出票：orderNo={}, transactionId={}, tickets={}{}",
                order.getOrderNo(), payload.transactionId(), issued.size(),
                afterClosed ? "（关单后补支付）" : "");
    }

    /** 作废本单已插入的票券（出票冲突补偿：已出的票不能留着让用户进场）。 */
    private void voidIssuedTickets(Long orderId) {
        ticketMapper.update(null, new LambdaUpdateWrapper<Ticket>()
                .eq(Ticket::getOrderId, orderId)
                .set(Ticket::getStatus, Ticket.STATUS_VOIDED)
                .set(Ticket::getVoidReason, Ticket.VOID_REFUND)
                .set(Ticket::getVoidTime, LocalDateTime.now()));
    }

    /** 归还本单锁定的库存（无法履约的订单必须把票放回售罄池，否则永久少卖）。 */
    private void releaseLockedStock(Order order, List<OrderItem> items, String reason) {
        for (OrderItem item : items) {
            int quantity = item.getQuantity() == null ? 0 : item.getQuantity();
            if (quantity > 0) {
                stockService.release(item.getTicketTypeId(), quantity, order.getId(), reason);
            }
        }
    }

    /**
     * 已收款但<b>无法履约</b>的统一处置：原路自动退款 + 订单关闭 + 告警。
     *
     * <p>两个触发场景共用本方法：
     * <ol>
     *   <li>关单后补支付但库存已被抢完（{@code afterClosed} 分支）；</li>
     *   <li>出票撞一证一票唯一约束（已出的票先作废、锁定库存先归还）。</li>
     * </ol>
     *
     * <p><b>为什么订单关闭而不置 PAID</b>：「以支付为准」的前提是能履约；
     * 没有票可出，钱原路退回，用户无损失；订单留在 CLOSED 并在 close_reason 留痕，
     * 运营从告警日志跟进。不改状态机、不新增迁移。
     *
     * <p><b>为什么微信退款 HTTP 放在本事务内</b>（刻意的例外）：这是低频异常路径，
     * 拆到事务外会让「钱已收但退不出去」的窗口跨事务；
     * 退款接口按 out_refund_no 幂等，微信重推通知重复进入也只会重复发起同一笔退款。
     *
     * <p>退款发起失败时不抛错：抛出只会让微信继续重推同一通知，下次进入会重试退款；
     * 订单停留 CLOSED + 未退款，由告警人工处理。
     *
     * @param closeReason 关闭原因（写入 order.close_reason，须说明退款已发起）
     */
    private void autoRefundAndClose(Order order, PayNotifyPayload payload, String body,
                                     String closeReason) {
        long amount = payload.totalAmount() == null ? 0L : payload.totalAmount();
        String outRefundNo = CLOSED_PAY_REFUND_PREFIX + order.getOrderNo();
        try {
            wxPayProvider.refund(order.getOrderNo(), outRefundNo, amount, amount);
        } catch (Exception ex) {
            log.error("自动退款发起失败，需人工处理：orderNo={}, amount={}, reason={}",
                    order.getOrderNo(), amount, closeReason, ex);
        }
        // 支付流水照实落账（钱确实收到过），供财务对账定位
        writePaymentRecord(order, payload, body, PaymentRecord.STATUS_SUCCESS);
        order.setStatus(Order.STATUS_CLOSED);
        order.setCloseTime(LocalDateTime.now());
        order.setCloseReason(closeReason);
        order.setUpdatedBy(order.getUserId());
        orderMapper.updateById(order);
        log.error("已收款但无法履约，已原路退款并关闭订单：orderNo={}, amount={}, transactionId={}, reason={}",
                order.getOrderNo(), amount, payload.transactionId(), closeReason);
    }

    // ==================== 出票 ====================

    /**
     * 逐张出票（{@code status = UNUSED}、唯一 {@code ticket_no}、带 HMAC 二维码）。
     *
     * <p><b>实名来源</b>：{@code order_item} 不存实名（实名只落票级），
     * 故按「票种 → 出票顺序」从 {@link OrderRealnameBindingStore} 取回下单时绑定的实名序列。
     * <b>取不到就整单回滚</b>（抛 40214）：宁可支付回调返回 FAIL 走人工，
     也不能用空实名出票 —— 核销要做人证一致性比对，没有实名等于核销失效。
     */
    private List<Ticket> issueTickets(Order order, List<OrderItem> items) {
        List<Ticket> issued = new ArrayList<>();
        LocalDateTime expireTime = resolveExpireTime(order);
        long expireEpoch = expireTime == null ? 0L : expireTime.atZone(ZONE).toEpochSecond();

        for (OrderItem item : items) {
            int quantity = item.getQuantity() == null ? 0 : item.getQuantity();
            List<Long> realnameIds = realnameBindingStore.realnamesOf(order.getId(),
                    item.getTicketTypeId());
            if (realnameIds.size() < quantity) {
                log.error("订单实名绑定数量不足，无法出票：orderId={}, ticketTypeId={}, need={}, has={}",
                        order.getId(), item.getTicketTypeId(), quantity, realnameIds.size());
                throw new BizException(COrderErrorCode.REALNAME_MISSING);
            }
            for (int i = 0; i < quantity; i++) {
                issued.add(insertTicket(order, item, realnameIds.get(i), expireTime, expireEpoch));
            }
            item.setTicketCount(quantity);
            orderItemMapper.updateById(item);
        }
        return issued;
    }

    /** 插入单张票券（票号撞号时重试一次）。 */
    private Ticket insertTicket(Order order, OrderItem item, Long realnameId,
                                LocalDateTime expireTime, long expireEpoch) {
        Realname realname = realnameMapper.selectById(realnameId);
        if (realname == null) {
            throw new BizException(COrderErrorCode.REALNAME_MISSING);
        }
        Ticket ticket = new Ticket();
        ticket.setTicketNo(generateTicketNo());
        ticket.setQrVersion(1);
        ticket.setUserId(order.getUserId());
        ticket.setOrderId(order.getId());
        ticket.setOrderItemId(item.getId());
        ticket.setEventId(item.getEventId());
        ticket.setSessionId(item.getSessionId());
        ticket.setTicketTypeId(item.getTicketTypeId());
        ticket.setTicketTypeName(item.getTicketTypeName());
        ticket.setSessionName(item.getSessionName());
        ticket.setTicketCategory(item.getTicketCategory());
        ticket.setRealnameId(realname.getId());
        ticket.setRealnameMask(realname.getRealNameMask());
        ticket.setUsedCount(0);
        ticket.setEntryLimit(item.getEntryLimitSnapshot() == null ? 1 : item.getEntryLimitSnapshot());
        ticket.setStatus(Ticket.STATUS_UNUSED);
        ticket.setTransferCount(0);
        ticket.setSource(Ticket.SOURCE_PURCHASE);
        ticket.setExpireTime(expireTime);
        ticket.setCreatedBy(order.getUserId());
        ticket.setUpdatedBy(order.getUserId());
        ticket.setQrToken(qrTokenService.signTicket(ticket.getTicketNo(), 1, expireEpoch));
        try {
            ticketMapper.insert(ticket);
        } catch (DuplicateKeyException ex) {
            // 撞号重试一次（uk_ticket_no = 时间戳 + 6 位随机，概率极低）。
            // ★ 2026-10-15（P1-1）：此处只处理「票号」这一类唯一键；若是
            //   uk_ticket_identity（一证一票）冲突，换号重插必然再次失败，异常继续冒泡，
            //   由 handleNotifyLocked 捕获后走「作废 + 退库存 + 原路退款 + 关闭订单」。
            ticket.setTicketNo(generateTicketNo());
            ticket.setQrToken(qrTokenService.signTicket(ticket.getTicketNo(), 1, expireEpoch));
            ticketMapper.insert(ticket);
        }
        return ticket;
    }

    /**
     * 票券失效时间：场次结束时间优先，无场次则取活动结束时间。
     *
     * <p>与 {@code pass.valid_end} 恒取 {@code event.end_time} 的口径一致；
     * 票券有场次概念，故场次优先（按天购票的票不能活到展期结束）。
     */
    private LocalDateTime resolveExpireTime(Order order) {
        for (OrderItem item : orderItemsOf(order.getId())) {
            if (item.getSessionId() != null) {
                EventSession session = eventSessionMapper.selectById(item.getSessionId());
                if (session != null && session.getEndTime() != null) {
                    return session.getEndTime();
                }
            }
        }
        Event event = eventMapper.selectById(order.getEventId());
        return event == null ? null : event.getEndTime();
    }

    // ==================== 主动查单（BR-PAY-006） ====================

    /**
     * 主动查单并按需补出票（兜底回调丢失）。
     *
     * <p>由定时任务 {@code order-pay-query} 对接近超时的 {@code PENDING_PAY} 订单调用。
     * 微信侧已 SUCCESS 时复用 {@link #handleNotifyLocked} 的出票逻辑（同样加锁 + 幂等）。
     *
     * @return 本地支付状态视图
     */
    @Transactional(rollbackFor = Exception.class)
    public PayStatusView queryAndSync(Order order) {
        if (order == null) {
            return null;
        }
        boolean alreadyPaid = Order.STATUS_PAID.equals(order.getStatus())
                || Order.STATUS_COMPLETED.equals(order.getStatus());
        if (!alreadyPaid) {
            WxPayProvider.WxOrder wxOrder = wxPayProvider.queryOrder(order.getOrderNo());
            if (wxOrder != null && PayNotifyPayload.TRADE_STATE_SUCCESS.equals(wxOrder.tradeState())) {
                PayNotifyPayload payload = new PayNotifyPayload(order.getOrderNo(),
                        wxOrder.transactionId(), wxOrder.tradeState(), order.getPayAmount(), null);
                RLock lock = redissonClient.getLock(PAY_NOTIFY_LOCK_PREFIX
                        + String.valueOf(wxOrder.transactionId()));
                if (tryLock(lock)) {
                    try {
                        handleNotifyLocked(payload, null);
                    } finally {
                        lock.unlock();
                    }
                }
            }
        }
        Order latest = orderQueryService.findById(order.getId());
        return statusOf(latest == null ? order : latest);
    }

    /** 支付状态视图（不调微信，仅读本地）。 */
    public PayStatusView statusOf(Order order) {
        if (order == null) {
            return null;
        }
        PaymentRecord record = findByOutTradeNo(order.getOrderNo());
        boolean paid = Order.STATUS_PAID.equals(order.getStatus())
                || Order.STATUS_COMPLETED.equals(order.getStatus());
        return new PayStatusView(order.getId(), order.getOrderNo(), order.getStatus(),
                OrderQueryService.statusText(order.getStatus()),
                record == null ? null : record.getStatus(), paid,
                order.getPaidAmount() == null ? 0L : order.getPaidAmount(),
                order.getPayTime(), order.getTicketCount() == null ? 0 : order.getTicketCount(),
                order.getExpireTime(), order.getCloseReason(), LocalDateTime.now());
    }

    // ==================== 供 TicketQueryService 等复用的只读能力 ====================

    /** 支付流水（按商户订单号）。 */
    public PaymentRecord findByOutTradeNo(String outTradeNo) {
        if (outTradeNo == null || outTradeNo.isBlank()) {
            return null;
        }
        return paymentRecordMapper.selectOne(new LambdaQueryWrapper<PaymentRecord>()
                .eq(PaymentRecord::getOutTradeNo, outTradeNo).last("LIMIT 1"));
    }

    /** 支付流水（按微信交易号）。 */
    public PaymentRecord findByTransactionId(String transactionId) {
        if (transactionId == null || transactionId.isBlank()) {
            return null;
        }
        return paymentRecordMapper.selectOne(new LambdaQueryWrapper<PaymentRecord>()
                .eq(PaymentRecord::getTransactionId, transactionId).last("LIMIT 1"));
    }

    // ==================== 内部工具 ====================

    private List<OrderItem> orderItemsOf(Long orderId) {
        return orderItemMapper.selectList(new LambdaQueryWrapper<OrderItem>()
                .eq(OrderItem::getOrderId, orderId).orderByAsc(OrderItem::getId));
    }

    private void writePaymentRecord(Order order, PayNotifyPayload payload, String body, String status) {
        PaymentRecord record = findByTransactionId(payload.transactionId());
        if (record == null) {
            // 兜底：按商户订单号再找一次。{@code payment_record} 上有【两个】唯一键
            // （uk_payment_transaction_id / uk_payment_out_trade_no），只按交易号找会漏掉
            // 「已有同 out_trade_no、但 transaction_id 尚为 NULL」的流水。该形态有两处来源：
            //   ① 预支付 / 查单阶段预先落一条 PENDING 流水；
            //   ② 首次回调报文的 transaction_id 缺失，被 findByTransactionId 的判空挡下后
            //      以 NULL 插入。
            // 漏掉的后果不是「多插一条」，而是走 insert 撞 uk_payment_out_trade_no →
            // 被下方 catch 当成「并发幂等」静默吞掉 ⇒ 订单已 PAID、票已出，
            // 流水却永远停在 PENDING 且 transaction_id 为 NULL
            // （财务对账漏记这笔收款；退款/查单按交易号找不到流水）。
            record = findByOutTradeNo(order.getOrderNo());
        }
        if (record == null) {
            record = new PaymentRecord();
            record.setOrderId(order.getId());
            record.setOrderNo(order.getOrderNo());
            record.setUserId(order.getUserId());
            record.setOutTradeNo(order.getOrderNo());
            record.setAmount(payload.totalAmount() == null
                    ? (order.getPayAmount() == null ? 0L : order.getPayAmount()) : payload.totalAmount());
            record.setPayType(PayType.WXPAY);
            record.setCreatedBy(order.getUserId());
            record.setUpdatedBy(order.getUserId());
        }
        // ★ 交易号必须在【两条分支之外】补齐：复用旧流水时它的 transaction_id 还是 NULL，
        //   不补则「防线 3 按交易号幂等」对这条流水永远失效，微信重推会被重复处理。
        //   仅在非空时覆盖，避免把已存在的交易号抹成 null。
        if (payload.transactionId() != null && !payload.transactionId().isBlank()) {
            record.setTransactionId(payload.transactionId());
        }
        record.setStatus(status);
        record.setTradeState(payload.tradeState());
        if (payload.payerOpenid() != null) {
            record.setOpenid(payload.payerOpenid());
        }
        if (body != null) {
            record.setCallbackContent(body);
        }
        record.setCallbackTime(LocalDateTime.now());
        try {
            if (record.getId() == null) {
                paymentRecordMapper.insert(record);
            } else {
                paymentRecordMapper.updateById(record);
            }
        } catch (DuplicateKeyException ex) {
            // 唯一键撞号 = 并发重复回调已插入：按幂等吞掉。
            // 两个唯一键都可能命中（uk_payment_transaction_id / uk_payment_out_trade_no）；
            // out_trade_no 这一维度已在上面用 findByOutTradeNo 兜底消化掉，
            // 能走到这里应当只剩真正的并发场景。
            log.info("支付流水并发插入，按幂等忽略：orderNo={}, transactionId={}",
                    order.getOrderNo(), payload.transactionId());
        }
    }

    private boolean tryLock(RLock lock) {
        try {
            return lock.tryLock(LOCK_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** 票券码：{@code TK} + 时间戳 + 6 位随机（与 {@code TicketService#genTicketNo} 同格式）。 */
    private String generateTicketNo() {
        return TICKET_NO_PREFIX + System.currentTimeMillis()
                + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    /**
     * 读预支付参数缓存。
     *
     * <p>缓存属 api-c 的 {@code c:pay:prepay:{orderId}}（Part G 约定），
     * <b>领域层不直接读写 C 端命名空间</b>（两端各写一份序列化格式必然漂移），
     * 故本方法委托 {@link PayNotifyProperties} 之外的缓存组件在 T03 注入后生效；
     * 当前返回 {@code null} 表示「无缓存」，即每次都调统一下单 ——
     * 功能正确（多一次微信调用），仅浪费一次配额。
     *
     * <p>T03 落地时把 {@code IdempotencySupport} 风格的缓存组件注入本类即可启用。
     */
    private PrepayView readPrepayCache(Order order) {
        return prepayCache == null ? null : prepayCache.get(order);
    }

    /** 写预支付参数缓存（未配置缓存组件时为空实现）。 */
    private void writePrepayCache(Order order, PrepayView view) {
        if (prepayCache != null) {
            prepayCache.put(order, view);
        }
    }

    /** 预支付参数缓存（可选组件；由 T03 注入）。 */
    private PrepayCache prepayCache;

    /**
     * 预支付参数缓存抽象。
     *
     * <p>抽成接口而非直接用 Redis，是为了让「缓存放哪」由 Web 层决定
     * （api-c 用 {@code c:pay:prepay:{orderId}}），领域层只表达「需要缓存」这一意图。
     */
    public interface PrepayCache {

        /** 读缓存；无则 {@code null}。 */
        PrepayView get(Order order);

        /** 写缓存，TTL 至订单 {@code expire_time}。 */
        void put(Order order, PrepayView view);
    }

    /**
     * 注入预支付缓存（<b>可选</b>；不注入时每次统一下单，功能正确、只是多消耗一次微信配额）。
     *
     * <p>{@code required = false} 是刻意的：domain 层不持有 Redis，
     * 缓存实现由 Web 层提供（api-c 的 {@code RedisPrepayCache}）。
     * 管理端与测试环境没有该 Bean，必须仍能正常启动。
     */
    @Autowired(required = false)
    public void setPrepayCache(PrepayCache prepayCache) {
        this.prepayCache = prepayCache;
    }

    /** 支付方式常量。 */
    public static final class PayType {
        /** 微信支付 */
        public static final String WXPAY = "WXPAY";

        private PayType() {
        }
    }
}