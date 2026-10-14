package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.order.PayStatusVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.core.R;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.config.WxProperties;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.error.COrderErrorCode;
import com.manzhan.domain.order.model.PayNotifyPayload;
import com.manzhan.domain.order.model.PayStatusView;
import com.manzhan.domain.order.service.OrderQueryService;
import com.manzhan.domain.order.service.PayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Map;

/**
 * <b>模拟支付确认</b>（契约新增条目 <b>API-C-019D</b>，{@code POST /api/pay/demo-confirm}）。
 *
 * <h3>⛔⛔ 本端点只用于演示 / 本地联调，绝不允许在生产存在</h3>
 * <p>两道门禁：
 * <ol>
 *   <li><b>{@link Profile}({"demo","local"})</b>：类上的 {@code @Profile} 使整个 Controller
 *       <b>只在 demo / local 两个档位下注册</b>。prod / remote 及任何未列出的 profile 下该路径
 *       <b>直接 404</b>（{@code throw-exception-if-no-handler-found=true}），
 *       <b>不依赖「前端不调用」这种约定</b>；</li>
 *   <li><b>provider 门禁</b>：仍显式检查 {@code manzhan.wx.provider} 必须为
 *       {@code demo} 或 {@code stub} —— 双保险，
 *       防止「profile 是 local、provider 却配成 real」时本端点仍能造假支付。</li>
 * </ol>
 *
 * <h3>为什么 local 档也注册（2026-10-13）</h3>
 * <p>本项目当天收敛为<b>单一数据库</b>（{@code manzhan_ticket}，演示种子并入
 * {@code V1__baseline.sql}）并统一以 <b>local profile</b> 起 C 端（{@code provider: stub}）
 * ⇒ 原先只在 demo 档注册的本端点<b>不再存在</b>，而小程序在开发者工具下的支付路径是
 * <b>恒定</b>走这里的（{@code config/env.js#simulatePay = !useMock && isDevelop}，
 * 见 {@code pages/pay/result.js#onPay}）⇒「模拟支付」必然 404、演示闭环断在付款一步。
 * <p>放开到 local 档<b>不新增任何风险</b>：{@code stub} 的 {@code verifyNotify}
 * 与 {@code demo} 一样是<b>恒 true（不验签）</b> —— 「本地不验签」在 local 档本来就已成立；
 * 而 real 档仍被上面的门禁 2 拒绝。
 *
 * <h3>鉴权：<b>要求 JWT</b>（与 {@code /api/pay/notify} 相反）</h3>
 * <p>微信支付回调之所以能免鉴权，是因为其真实性由 <b>APIv3 平台证书验签</b>担保。
 * 本端点<b>没有任何真实性凭据</b>（没有签名、没有证书）⇒ 它的可信度<b>完全来自登录态</b>。
 * 因此除 JWT 外还必须做<b>订单归属校验</b>（{@code requireOwned}），
 * 否则任何登录用户都能把<b>别人的</b>订单置为已支付并出票。
 *
 * <h3>三条铁律（违反任一即为资金漏洞）</h3>
 * <ol>
 *   <li><b>⛔ 金额必须从DB 读</b>：{@code totalAmount} 取 {@code order.payAmount}，
 *       <b>严禁</b>接受前端传入的金额。否则 {@code PayService} 五道防线里的
 *       「防线 4 金额校验」就被本端点自己拆掉了 ——
 *       那正是防「1 元钱买十张票」的最后一道闸；</li>
 *   <li><b>⛔ transactionId 必须稳定派生</b>：{@code "demo_txn_" + md5(orderNo)}。
 *       稳定 ⇒ 重复点击「模拟支付」会命中
 *       {@code uk_payment_transaction_id} 幂等，<b>不会重复出票</b>
 *       ——这正是要向用户演示的「幂等双保险」（Redis 锁 + 唯一索引）；
 *       若改成随机号，每次点击都会新插一条流水并重复出票；</li>
 *   <li><b>⛔ 不复制出票逻辑</b>：本类只<b>构造</b> {@link PayNotifyPayload}
 *       然后调 {@link PayService#handleNotify}，
 *       让<b>回调五道防线 + 出票</b>走生产同一条代码路径。
 *       一旦在这里自己写一份「置 PAID + 插流水 + 出票」，
 *       演示通过就<b>不再代表生产链路通过</b>（这正是用户明确拒绝的「假 mock 按钮」）。</li>
 * </ol>
 *
 * <h3>为什么 tradeState 恒为 SUCCESS 而不查微信</h3>
 * <p>本端点存在的意义就是「跳过向微信支付网关下单+扣款这一步」。
 * 若还要去查微信，就等于又依赖了那个不存在的商户号。
 * 因此 {@code tradeState} 直接置 {@link PayNotifyPayload#TRADE_STATE_SUCCESS}，
 * {@code transactionId} 用稳定派生值代替微信交易号。
 *
 * <h3>headers / body 传空的理由</h3>
 * <p>本档位下 {@code WxPayProviderDemo#verifyNotify} / {@code WxPayProviderStub#verifyNotify}
 * 都<b>不验签</b>，传真实微信头与密文毫无意义（也根本拿不到）。{@code body = null} 还有个附带好处：
 * {@code PayService#writePaymentRecord} 会<b>跳过</b> {@code callback_content} 写入，
 * 从数据上就 distinguishable「这不是真实回调」，避免排障时误判。
 *
 * <p><b>演示口径</b>：本端点让「出票 / 订单状态机 / 幂等 / 金额校验」全部走生产同一条代码，
 * 唯一为模拟的是「向微信支付网关下单 + 扣款」这一步。
 */
@RestController
@RequestMapping("/api/pay")
@Profile({"demo", "local"})
@Tag(name = "模拟支付（演示 / 本地档专用）",
        description = "⚠️ 仅 demo / local 档存在（provider 必须为 demo 或 stub），其他环境 404。"
                + "用于无商户号时演示出票闭环")
public class DemoPayConfirmController {

    /**
     * 演示交易号前缀。
     *
     * <p>与 {@code WxPayProviderDemo.TRANSACTION_ID_PREFIX} 保持同前缀，
     * 使 {@code SELECT * FROM payment_record WHERE transaction_id LIKE 'demo_txn_%'}
     * 能一把筛出<b>全部</b>演示流水（无论来自本端点还是演示档位的查单补票）。
     */
    private static final String DEMO_TXN_PREFIX = "demo_txn_";

    private final PayService payService;
    private final OrderQueryService orderQueryService;
    private final WxProperties wxProperties;

    public DemoPayConfirmController(PayService payService,
                                    OrderQueryService orderQueryService,
                                    WxProperties wxProperties) {
        this.payService = payService;
        this.orderQueryService = orderQueryService;
        this.wxProperties = wxProperties;
    }

    /**
     * 模拟支付确认：把「微信支付网关那一步」替换为一次本地确认，
     * 之后<b>完整走</b>回调处理链路（验签 → 锁 → 幂等 → 金额校验 → 单事务出票）。
     *
     * <p><b>为什么路径不带 orderId</b>：契约把本端点定义为
     * {@code POST /api/pay/demo-confirm}（DEMO-LOOP-DESIGN §3.4 改动 2），
     * orderId 走请求体。本项目其余按订单操作的端点（{@code /orders/{id}/pay}
     * 等）用路径变量，那是契约既有口径；本端点是<b>契约新增条目</b>，
     * 按设计的路径实现，避免与文档两处不一致。
     *
     * @param request 请求体（仅 orderId；<b>刻意不接受金额字段</b>，见铁律一）
     * @return 支付状态视图（前端据此刷新票券）
     */
    @PostMapping("/demo-confirm")
    @Operation(summary = "模拟支付确认（演示 / 本地档专用）",
            description = "⚠️ 仅 demo / local 档存在（provider 须为 demo 或 stub），其他环境 404。"
                    + "需登录 + 订单归属校验；"
                    + "金额从 DB 读不接受前端传参；transactionId 稳定派生故重复调用幂等；"
                    + "内部走 PayService.handleNotify 全链路（真实出票）")
    public R<PayStatusVo> demoConfirm(@RequestBody DemoConfirmRequest request) {
        // ---- 门禁 2：provider 必须为 demo / stub（双保险，防止 profile 被改后仍能造假支付）----
        // demo = 演示档；stub = 本地桩（verifyNotify 与 demo 同为「恒 true 不验签」，风险等价）。
        // real 一律拒绝：那时真实支付已开启，本端点若继续工作就等于提供造假支付入口。
        String provider = wxProperties == null ? null : wxProperties.getProvider();
        boolean simulatedProvider = WxProperties.PROVIDER_DEMO.equalsIgnoreCase(provider)
                || WxProperties.PROVIDER_STUB.equalsIgnoreCase(provider);
        if (!simulatedProvider) {
            throw new IllegalStateException(
                    "模拟支付端点已注册但 manzhan.wx.provider 既不是 demo 也不是 stub（当前："
                            + (provider == null ? "null" : provider)
                            + "）。拒绝执行：真实支付档位下不得提供模拟支付入口。");
        }

        Long orderId = request == null ? null : request.orderId();
        if (orderId == null) {
            throw new BizException(CommonErrorCode.PARAM_ERROR, "缺少订单 ID");
        }
        Long userId = CSecurityUtils.currentUserId();

        // ---- 鉴权：订单归属校验（requireOwned 越权/不存在统一 40216）----
        Order order = orderQueryService.requireOwned(userId, orderId);

        // ---- 前置校验：状态 + 超时。放在这里是为了给出比handleNotify 更precise 的错误 ----
        // （handleNotify 内部也有校验，但它的错误码是按「回调」语义设计的）
        if (!Order.STATUS_PENDING_PAY.equals(order.getStatus())) {
            // 已支付：幂等返回当前状态而不是报错 —— 用户重复点「模拟支付」应看到成功。
            // （order 表本身没有「重复提交」的唯一约束兜底，这里靠 status 判定幂等，
            //   真正的兜底是 uk_payment_transaction_id，见 stableTransactionId 的注释。）
            if (Order.STATUS_PAID.equals(order.getStatus())
                    || Order.STATUS_COMPLETED.equals(order.getStatus())) {
                return R.ok(toVo(payService.statusOf(order)));
            }
            throw new BizException(COrderErrorCode.ORDER_STATUS_NOT_ALLOWED);
        }
        if (order.getExpireTime() != null && order.getExpireTime().isBefore(LocalDateTime.now())) {
            throw new BizException(COrderErrorCode.ORDER_EXPIRED);
        }
        long payAmount = order.getPayAmount() == null ? 0L : order.getPayAmount();
        if (payAmount <= 0) {
            throw new BizException(COrderErrorCode.PAY_PRECHECK_FAILED);
        }

        // ---- 构造回调载荷（铁律一：金额取 DB；铁律二：transactionId 稳定派生）----
        PayNotifyPayload payload = new PayNotifyPayload(
                order.getOrderNo(),
                stableTransactionId(order.getOrderNo()),
                PayNotifyPayload.TRADE_STATE_SUCCESS,
                payAmount,
                CSecurityUtils.currentOpenid());

        // ---- 交给生产同一条链路（铁律三：不复制出票逻辑）----
        // headers = {} / body = null：本档位不验签，且 body=null 会让 writePaymentRecord
        // 跳过 callback_content（数据上可辨识「这不是真实回调」）
        payService.handleNotify(Map.of(), null, payload);

        // ---- 返回最新支付状态（重查一次，确保展示的是出票后的终态）----
        Order latest = orderQueryService.findById(orderId);
        return R.ok(toVo(payService.statusOf(latest == null ? order : latest)));
    }

    // ==================== 内部 ====================

    /**
     * 请求体。
     *
     * <p><b>⚠️ 只有 orderId 一个字段，这是刻意设计的</b>：
     * 若这里加上 {@code amount} / {@code payAmount} 字段，
     * 就为「前端传金额」留下了入口 —— 而
     * {@code PayService} 五道防线里的「防线 4 金额校验」
     * 正是防「1 元钱买十张票」的最后一道闸。
     * 本端点绕过微信回调，就必须<b>自己</b>守住这道闸：
     * 金额只从 {@code order.payAmount} 读，前端<b>连传的机会都没有</b>。
     *
     * @param orderId 订单 ID
     */
    public record DemoConfirmRequest(Long orderId) {
    }

    /**
     * 由订单号稳定派生演示交易号（铁律二）。
     *
     * <p><b>为什么必须稳定</b>：{@code payment_record.transaction_id} 上有唯一索引
     * {@code uk_payment_transaction_id}，它是 {@code PayService} 五道防线里
     * 「防线 3 幂等」的物理保障。若每次点击都生成新交易号，
     * 重复点击会插入多条流水并<b>重复出票</b>（票数虚增、库存重复扣减）。
     *
     * @param orderNo 商户订单号
     * @return {@code demo_txn_ + md5(orderNo)}
     */
    private String stableTransactionId(String orderNo) {
        return DEMO_TXN_PREFIX + md5Hex(orderNo);
    }

    /**
     * MD5 十六进制摘要（与桩同算法，便于日志对照）。
     *
     * <p>此处用 MD5 <b>只是作为订单号的确定性派生函数</b>（需要「同订单恒定、
     * 不同订单几乎不碰撞」），<b>不用于任何安全性判断</b>。
     *
     * @param content 待摘要内容
     * @return 十六进制小写摘要
     */
    private static String md5Hex(String content) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            return HexFormat.of().formatHex(md.digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            // 同 WxPayProviderStub：摘要不可用说明运行环境异常。
            // 此处退化为 hashCode 仍能保证「同订单恒定」，幂等性不受影响。
            return Integer.toHexString(Math.abs(content.hashCode()));
        }
    }

    private static PayStatusVo toVo(PayStatusView v) {
        if (v == null) {
            return null;
        }
        return new PayStatusVo(v.orderId(), v.orderNo(), v.status(), v.statusText(),
                v.payStatus(), v.paid(), v.paidAmount(), v.payTime(), v.ticketCount(),
                v.expireTime(), v.closeReason(), v.lastQueryTime());
    }
}