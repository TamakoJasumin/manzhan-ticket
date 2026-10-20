package com.manzhan.domain.event.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * C 端活动详情（API-C-006）。
 *
 * <p><b>下架不阻断详情</b>（契约 3.5.3）：已购票用户仍需查看详情以完成核销准备，
 * 故本视图<b>不按 status 过滤</b>，而是把 status 原样带出（{@code ON_SALE} /
 * {@code OFF_SHELF} / {@code FINISHED}），由前端决定是否显示「活动已结束」遮罩。
 *
 * <p>{@code sessions} 只含 {@code status = ENABLED} 的场次（契约 API-C-006：
 * 「仅 isEnabled = true 的场次」）—— 停用场次对购票者无意义，单独接口
 * {@code API-C-007} 仍返回全部场次（含停用）供运营/前端对照。
 *
 * @param event          活动基础信息（含标题 / 封面 / 时间 / 票价区间 / 经纬度）
 * @param address        详细地址
 * @param area           展馆面积（如 {@code 20000㎡}）
 * @param detailRich     详情富文本 HTML（前端按富文本渲染）
 * @param ruleTips       规则提示条（购物车规则、按天购票提示）
 * @param announcement   活动级公告（可空）
 * @param soldOut        是否已售罄（全部在售票种 {@code available_stock = 0}）
 * @param byDay          是否按天购票（任一票种绑定单场次即为 true）
 * @param signupItemCount 报名项目数量（{@code eventType} 含 SIGNUP 时 &gt; 0）
 * @param sessions       启用中的场次
 * @param images         详情横图（16:9，按 sort 升序；无图时为空列表）。
 *                       与 {@code event.coverUrl} 分工不同：封面是列表用 3:4 竖图，
 *                       这里只服务详情页图头横滑。为空时由前端决定是否回退封面
 */
public record EventDetailView(
        EventListItem event,
        String address,
        String area,
        String detailRich,
        String ruleTips,
        String announcement,
        boolean soldOut,
        boolean byDay,
        long signupItemCount,
        List<EventSessionView> sessions,
        List<String> images) {

    /** 活动结束时间（前端倒计时用，避免再引一次实体）。 */
    public LocalDateTime endTime() {
        return event.endTime();
    }

    /** 票种数量（契约 {@code ticketTypeCount}）。 */
    public long ticketTypeCount() {
        return event.ticketTypeCount();
    }

    /**
     * 详情横图（非 null 版）。
     *
     * <p>详情走 Redis 缓存，上线前的旧缓存里没有 {@code images} 字段，
     * 反序列化后会是 {@code null}。调用方一律用本方法取，避免 NPE。
     *
     * @return 图片地址列表，至少为空列表
     */
    public List<String> imagesOrEmpty() {
        return images == null ? List.of() : images;
    }
}