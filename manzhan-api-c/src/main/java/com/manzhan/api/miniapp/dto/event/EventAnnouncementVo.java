package com.manzhan.api.miniapp.dto.event;

/**
 * 活动级公告（API-C-102）。
 *
 * <p>只承载「活动 ID + 公告正文」。带 {@code eventId} 是为了让前端在列表/多活动场景
 * 下能区分公告归属，不用靠调用顺序去猜。
 *
 * <p>ID 一律用 {@code Long}：全局 Jackson 已统一把 Long 序列化为字符串
 * （雪花 ID 19 位超出 JS 安全整数），与 {@code EventDetailVo} 等既有 VO 保持同一口径。
 *
 * @param eventId      活动 ID
 * @param announcement 公告正文（富文本由运营在管理端录入，C 端不转义、直接透传）
 */
public record EventAnnouncementVo(
        Long eventId,
        String announcement) {
}
