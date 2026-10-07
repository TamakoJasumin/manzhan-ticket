package com.manzhan.api.miniapp.dto.refund;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * API-C-033 提交退票申请请求体（<b>需实名</b>）。
 *
 * <p><b>支持部分退票</b>（BR-REF-011）：只传要退的那几张票。
 * 「这批票能不能退」的判定全在领域层（未核销 / 未失效 / 未转让 / 未过截止时间）。
 *
 * @param ticketIds    申请退款的票券 ID 列表（非空；必须属于该订单）
 * @param reasonType   退款原因类型
 * @param reason       申请原因（用户填写，≤ 500）
 * @param evidenceUrls 凭证图片 URL 数组（最多 6 张）
 */
public record RefundSubmitRequest(
        @NotEmpty(message = "请选择要退的门票")
        List<Long> ticketIds,
        @NotBlank(message = "请选择退款原因") String reasonType,
        @NotBlank(message = "请填写退票原因")
        @Size(max = 500, message = "退票原因不得超过 500 字")
        String reason,
        @Size(max = 6, message = "凭证图片最多 6 张") List<String> evidenceUrls) {
}
