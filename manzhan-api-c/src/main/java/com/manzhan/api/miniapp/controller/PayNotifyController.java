package com.manzhan.api.miniapp.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.order.model.PayNotifyPayload;
import com.manzhan.domain.order.service.PayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 微信支付回调（契约 §5.4 API-C-019，<b>免 JWT</b>，免鉴权白名单）。
 *
 * <h3>★ 本类是唯一「响应体不是统一 R 包装」的接口</h3>
 * 微信支付服务器只认 <b>{@code {"code":"SUCCESS"|"FAIL","message":...}}</b>，
 * 收到统一响应体（{@code {code:0,message:"success",data:...}}）会被判定为
 * <b>处理失败并持续重推</b>（默认 15s/次 × 24h），
 * 最终同一笔支付被推送上百次。故这里<b>刻意绕开 {@code R}</b>。
 *
 * <h3>失败必须返回 FAIL（而不是抛异常）</h3>
 * 任何业务失败（验签不过 40402 / 金额不符 40403 / 实名绑定缺失 40214 / 出票失败）
 * 都必须以 {@code FAIL} 响应，让微信重推。这是「支付成功但出票失败」唯一的兜底 ——
 * 用户已付款，系统必须最终把票出出来。
 *
 * <p><b>★ 不 catch 实名缺失异常</b>：{@code PayService} 在实名绑定缺失时抛
 * {@code 40214} 并<b>整体回滚</b>（R1 降级路径）。这里只把它转成 FAIL 响应，
 * <b>不做任何补偿性「无实名出票」</b> —— 那样等于绕过「一票一证」约束出票，
 * 会导致核销时人证无法比对。
 *
 * <h3>报文解析</h3>
 * 真实实现下 {@code WxPayProvider#verifyNotify} 内部会完成
 * 「验签 + AES-256-GCM 解密」并交出明文；桩模式下 {@code WxPayProviderStub}
 * 只记录原文，故此处对<b>两种形态都兼容</b>：解密后的明文 JSON，
 * 或微信的 {@code {"resource":{"ciphertext":...}}} 密文信封（桩/联调用明文即可）。
 */
@RestController
@RequestMapping("/api/pay")
@Tag(name = "支付回调", description = "微信支付结果通知（免 JWT；响应体为微信约定格式，非统一响应体）")
public class PayNotifyController {

    private static final Logger log = LoggerFactory.getLogger(PayNotifyController.class);

    /** 微信成功响应码。 */
    private static final String WX_SUCCESS = "SUCCESS";

    /** 微信失败响应码（触发重推）。 */
    private static final String WX_FAIL = "FAIL";

    private final PayService payService;
    private final ObjectMapper objectMapper;

    public PayNotifyController(PayService payService, ObjectMapper objectMapper) {
        this.payService = payService;
        this.objectMapper = objectMapper;
    }

    /**
     * 接收微信支付结果通知 → 验签 → 金额校验 → 出票。
     *
     * <p><b>幂等</b>由 {@code PayService} 按 {@code transaction_id} 保证
     * （Redis 锁 + {@code uk_payment_transaction_id} 唯一索引双保险）。
     */
    @PostMapping("/notify")
    @Operation(summary = "微信支付回调",
            description = "免 JWT；按 transaction_id 幂等；成功返回 {\"code\":\"SUCCESS\"}，"
                    + "失败返回 FAIL 触发微信重推")
    public ResponseEntity<Map<String, String>> notify(HttpServletRequest request,
                                                      @RequestBody(required = false) String body) {
        String raw = body == null ? readBody(request) : body;
        Map<String, String> headers = collectWechatHeaders(request);
        try {
            PayNotifyPayload payload = parsePayload(raw);
            payService.handleNotify(headers, raw, payload);
            return wxResult(WX_SUCCESS, "成功");
        } catch (BizException ex) {
            // 业务失败：记录并返回 FAIL，让微信重推（用户已付款，必须最终出票）
            log.warn("支付回调处理失败，返回 FAIL 触发重推：code={}, message={}",
                    ex.getCode(), ex.getMessage());
            return wxResult(WX_FAIL, ex.getMessage());
        } catch (Exception ex) {
            log.error("支付回调处理异常，返回 FAIL 触发重推", ex);
            return wxResult(WX_FAIL, "处理失败，请重试");
        }
    }

    // ==================== 内部 ====================

    /**
     * 构造微信约定的响应体。
     *
     * <p><b>固定 HTTP 200</b>：微信只看 body 里的 {@code code} 字段；
     * 若返回 4xx/5xx，微信的行为在不同版本下不一致（有的直接停止重推），
     * 用 200 + {@code FAIL} 是官方文档明确的「请重试」信号。
     */
    private ResponseEntity<Map<String, String>> wxResult(String code, String message) {
        Map<String, String> body = new LinkedHashMap<>(2);
        body.put("code", code);
        body.put("message", message == null ? "" : message);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(body);
    }

    /** 取微信验签相关请求头（大小写不敏感，故逐个尝试）。 */
    private Map<String, String> collectWechatHeaders(HttpServletRequest request) {
        Map<String, String> headers = new LinkedHashMap<>(8);
        for (String name : new String[]{"Wechatpay-Signature", "Wechatpay-Timestamp",
                "Wechatpay-Nonce", "Wechatpay-Serial"}) {
            String value = request.getHeader(name);
            if (value != null && !value.isBlank()) {
                headers.put(name, value);
            }
        }
        return headers;
    }

    /** body 为空时从 InputStream 读一遍（{@code @RequestBody} 在无 content-type 时可能不绑定）。 */
    private String readBody(HttpServletRequest request) {
        try {
            return new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            return "";
        }
    }

    /**
     * 从回调报文提取 {@link PayNotifyPayload}。
     *
     * <p><b>容错设计</b>：字段缺失不抛异常而是交给 {@code PayService} 判定 ——
     * 缺 {@code out_trade_no} 时它抛 40402（验签失败），语义上比
     * 「解析时抛 NPE」更贴近「这是一次无效回调」。
     *
     * <p>{@code amount.total} 在微信报文里是<b>嵌套对象</b>（{@code {"amount":{"total":11200}}}），
     * 这里按嵌套取值；缺失时返回 {@code null}，由金额校验拦截。
     */
    private PayNotifyPayload parsePayload(String raw) throws Exception {
        if (raw == null || raw.isBlank()) {
            return new PayNotifyPayload(null, null, null, null, null);
        }
        JsonNode root = objectMapper.readTree(raw);
        // 密文信封形态：{"resource":{"ciphertext":...,"nonce":...}}
        // 真实实现会在 verifyNotify 内解密并把明文放回 body；此处仅做结构兼容，
        // 取不到关键字段时返回空对象，由后续校验拒绝。
        JsonNode node = root.has("resource") && root.get("resource").has("out_trade_no")
                ? root.get("resource") : root;
        return new PayNotifyPayload(
                text(node, "out_trade_no"),
                text(node, "transaction_id"),
                text(node, "trade_state"),
                amount(node),
                node.has("payer") ? text(node.get("payer"), "openid") : null);
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    /** 取 {@code amount.total}（分）；兼容 {@code amount} 为数字的简化形态。 */
    private Long amount(JsonNode node) {
        JsonNode amountNode = node == null ? null : node.get("amount");
        if (amountNode == null || amountNode.isNull()) {
            return null;
        }
        if (amountNode.isNumber()) {
            return amountNode.asLong();
        }
        JsonNode total = amountNode.get("total");
        return total == null || total.isNull() ? null : total.asLong();
    }
}