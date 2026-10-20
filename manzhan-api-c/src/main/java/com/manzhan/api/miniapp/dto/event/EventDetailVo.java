package com.manzhan.api.miniapp.dto.event;

import java.time.LocalDateTime;
import java.util.List;

/**
 * API-C-006 活动详情。
 *
 * <p><b>{@code byDay}</b> 由服务层按「任一票种绑定单场次」算出 ——
 * 它决定前端是「直接买票」还是「必须先选场次」，算错会直接导致下单接口报 40213。
 *
 * @param eventId         活动 ID
 * @param title           标题
 * @param subtitle        副标题
 * @param coverUrl        封面
 * @param eventType       TICKET / SIGNUP / MIXED
 * @param startTime       开始时间
 * @param endTime         结束时间
 * @param city            城市
 * @param venue           场馆
 * @param address         详细地址
 * @param area            展馆面积
 * @param detailRich      详情富文本 HTML
 * @param ruleTips        规则提示条
 * @param announcement    活动级公告
 * @param status          event.status
 * @param minPrice        最低票价（分）
 * @param maxPrice        最高票价（分）
 * @param ticketTypeCount 票种数量
 * @param byDay           是否按天购票
 * @param signupItemCount 报名项目数量
 * @param sessions        场次概要（仅启用中的）
 * @param images          详情横图（16:9，按运营顺序；可能为空）。
 *                        与 {@code coverUrl} 分工不同：封面供列表中 3:4 竖排，
 *                        images 只给详情页图头横滑。为空时前端自行决定是否回退封面
 */
public record EventDetailVo(
        Long eventId,
        String title,
        String subtitle,
        String coverUrl,
        String eventType,
        LocalDateTime startTime,
        LocalDateTime endTime,
        String city,
        String venue,
        String address,
        String area,
        String detailRich,
        String ruleTips,
        String announcement,
        String status,
        Long minPrice,
        Long maxPrice,
        long ticketTypeCount,
        boolean byDay,
        long signupItemCount,
        List<SessionVo> sessions,
        List<String> images) {
}