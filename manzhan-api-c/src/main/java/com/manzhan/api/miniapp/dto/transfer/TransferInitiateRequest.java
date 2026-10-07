package com.manzhan.api.miniapp.dto.transfer;

import jakarta.validation.constraints.NotNull;

/**
 * API-C-040 发起票券转让请求体（<b>需实名</b>）。
 *
 * @param ticketId 票券 ID（归属当前用户且满足发起条件）
 */
public record TransferInitiateRequest(
        @NotNull(message = "缺少票券") Long ticketId) {
}
