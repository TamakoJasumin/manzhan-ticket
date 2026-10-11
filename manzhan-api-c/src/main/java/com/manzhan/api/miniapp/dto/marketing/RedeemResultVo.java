package com.manzhan.api.miniapp.dto.marketing;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 兑换结果（API-C-107）。
 *
 * @param grantId     所得券的发放记录 ID
 * @param couponName  券名
 * @param grantAmount 面额（分）
 * @param duplicated  true 表示「你之前已兑换过，这是原结果」，未重复发券
 */
public record RedeemResultVo(
        @Schema(description = "所得券 ID") Long grantId,
        @Schema(description = "券名") String couponName,
        @Schema(description = "面额，单位分") Integer grantAmount,
        @Schema(description = "是否为重复兑换（幂等返回上次结果）") boolean duplicated) {
}
