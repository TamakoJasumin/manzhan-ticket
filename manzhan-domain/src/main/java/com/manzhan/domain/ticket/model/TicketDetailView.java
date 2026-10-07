package com.manzhan.domain.ticket.model;

import java.time.LocalDateTime;

/**
 * C 端票券详情（API-C-022）。
 *
 * <p>与 {@link TicketListItem} 的差别：<b>多 {@code qrToken} 与 {@code qrVersion}</b>。
 * 二者<b>不缓存</b>（契约明确）—— 管理端补发会让 {@code qr_version + 1}，
 * 缓存过的旧码会让用户扫码核销被拒。
 *
 * @param listItem        列表项全部字段
 * @param qrToken         二维码签名串（前端据此生成二维码图片）
 * @param qrVersion       二维码版本号
 * @param firstVerifyTime 首次核销时间
 * @param usedAt          最近一次入场时间
 * @param source          票券来源（PURCHASE / TRANSFER / COMPENSATE …）
 * @param transferCount   已发起转让次数（上限 transfer.max_times = 1）
 * @param transferId      进行中的转让单 id
 * @param orderId         来源订单 id
 * @param orderNo         来源订单号
 */
public record TicketDetailView(
        TicketListItem listItem,
        String qrToken,
        int qrVersion,
        LocalDateTime firstVerifyTime,
        LocalDateTime usedAt,
        String source,
        int transferCount,
        Long transferId,
        Long orderId,
        String orderNo) {

    /** 便捷访问：票券 id。 */
    public Long ticketId() {
        return listItem.ticketId();
    }

    /** 便捷访问：状态中文名。 */
    public String statusText() {
        return listItem.statusText();
    }
}