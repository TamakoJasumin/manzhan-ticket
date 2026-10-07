package com.manzhan.api.miniapp.dto.order;

/**
 * API-C-018 发起支付请求体。
 *
 * <p><b>{@code openid} 可空</b>：默认取 JWT claims 里的 openid（由
 * {@code CUserPrincipal} 提供）。留出这个字段是为了「同一个小程序内
 * 帮别人代付」这类场景；<b>服务端不校验它与订单归属一致</b> ——
 * 支付人是代付者、票仍属下单人，是正常业务场景。
 *
 * @param openid 支付人 openid（可空）
 */
public record PayRequest(String openid) {
}
