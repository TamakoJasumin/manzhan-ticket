package com.manzhan.api.miniapp.dto.my;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 我的转让记录列表项（API-C-112）。
 *
 * @param transferId   转让单 ID
 * @param transferNo   转让单号
 * @param ticketId     票券 ID
 * @param ticketNo     票号
 * @param eventId      活动 ID
 * @param status       状态（PENDING / CLAIMED / CANCELLED / EXPIRED）
 * @param statusText   状态中文名
 * @param direction    OUT 我发起的 / IN 我领取的
 * @param expireTime   转让码过期时间
 * @param initiateTime 发起时间
 * @param claimTime    领取时间
 */
public record MyTransferVo(
        @Schema(description = "转让单 ID") Long transferId,
        @Schema(description = "转让单号") String transferNo,
        @Schema(description = "票券 ID") Long ticketId,
        @Schema(description = "票号") String ticketNo,
        @Schema(description = "活动 ID") Long eventId,
        @Schema(description = "状态") String status,
        @Schema(description = "状态中文名") String statusText,
        @Schema(description = "方向：OUT 我发起 / IN 我领取") String direction,
        @Schema(description = "过期时间") LocalDateTime expireTime,
        @Schema(description = "发起时间") LocalDateTime initiateTime,
        @Schema(description = "领取时间，未领取为 null") LocalDateTime claimTime) {
}
