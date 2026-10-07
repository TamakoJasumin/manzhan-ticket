package com.manzhan.api.miniapp.dto.transfer;

import jakarta.validation.constraints.NotNull;

/**
 * API-C-042 领取转让请求体（<b>需实名</b>）。
 *
 * @param realnameId 领取人实名 ID（归属当前用户；领取后票券实名转移给该人）
 */
public record TransferClaimRequest(
        @NotNull(message = "请选择实名信息") Long realnameId) {
}
