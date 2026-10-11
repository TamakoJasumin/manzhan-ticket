package com.manzhan.domain.ticket.model;

import java.time.LocalDateTime;

/**
 * 我的转让记录列表项（API-C-112）。
 *
 * <p>与 {@link TransferDetailView} 的区别：列表项不含活动标题 / 场次 / 票种名
 * 这些需要联表才能拿到的展示字段 —— 列表页一屏十几条，联表成本不划算，
 * 需要详情时再走 API-C-041。
 *
 * @param transferId    转让单 ID
 * @param transferNo    转让单号
 * @param ticketId      票券 ID
 * @param ticketNo      票号
 * @param eventId       活动 ID
 * @param status        状态（PENDING / CLAIMED / CANCELLED / EXPIRED）
 * @param statusText    状态中文名
 * @param direction     {@code OUT} 我发起的 / {@code IN} 我领取的
 * @param expireTime    转让码过期时间
 * @param initiateTime  发起时间
 * @param claimTime     领取时间（未领取为 null）
 */
public record TransferListItem(
        Long transferId,
        String transferNo,
        Long ticketId,
        String ticketNo,
        Long eventId,
        String status,
        String statusText,
        String direction,
        LocalDateTime expireTime,
        LocalDateTime initiateTime,
        LocalDateTime claimTime) {

    /** 方向：我发起的。 */
    public static final String DIRECTION_OUT = "OUT";

    /** 方向：我领取的。 */
    public static final String DIRECTION_IN = "IN";
}
