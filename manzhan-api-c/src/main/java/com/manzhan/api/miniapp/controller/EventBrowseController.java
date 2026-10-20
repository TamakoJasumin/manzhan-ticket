package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.PageVo;
import com.manzhan.api.miniapp.dto.event.EventAnnouncementVo;
import com.manzhan.api.miniapp.dto.event.EventDetailVo;
import com.manzhan.api.miniapp.dto.event.EventListItem;
import com.manzhan.api.miniapp.dto.event.SessionVo;
import com.manzhan.api.miniapp.dto.event.TicketTypeListVo;
import com.manzhan.api.miniapp.dto.event.EventVenueMapVo;
import com.manzhan.api.miniapp.dto.event.TicketTypeVo;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.R;
import com.manzhan.domain.event.model.EventDetailView;
import com.manzhan.domain.event.model.EventSessionView;
import com.manzhan.domain.event.model.TicketTypeView;
import com.manzhan.domain.event.service.EventBrowseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 活动浏览接口（契约 §5.2 API-C-005 ~ 008，<b>免登录白名单</b>）。
 *
 * <p><b>为什么整类免登录</b>：契约「鉴权」列四个接口均为「免登录（白名单）」，
 * 前端实施计划亦已确认「未登录可浏览」是硬需求（游客先逛展再决定登录）。
 * 放行清单见 {@code SecurityConfig#WHITELIST}。
 *
 * <p>本类<b>不做业务判断</b>（是否 ON_SALE、票价区间、售罄判定全在
 * {@link EventBrowseService}），只负责「Query 参数 → service 调用 → 契约 VO」。
 */
@RestController
@RequestMapping("/api/events")
@Tag(name = "活动浏览", description = "活动列表 / 详情 / 场次 / 票种（免登录）")
public class EventBrowseController {

    private final EventBrowseService eventBrowseService;

    public EventBrowseController(EventBrowseService eventBrowseService) {
        this.eventBrowseService = eventBrowseService;
    }

    /**
     * API-C-005：活动列表（<b>仅 ON_SALE</b>）。
     *
     * @param eventType TICKET / SIGNUP / MIXED（可为 null）；传 SIGNUP 时含 MIXED
     */
    @GetMapping
    @Operation(summary = "活动列表",
            description = "仅返回 ON_SALE；eventType 传 SIGNUP 时含 MIXED；分页含 hasNext")
    public R<PageVo<EventListItem>> list(
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String keyword,
            PageQuery query) {
        var page = eventBrowseService.pageOnSale(city, keyword, eventType, query);
        return R.ok(PageVo.of(page.getRecords().stream().map(EventBrowseController::toListItem).toList(),
                page.getTotal(), page.getCurrent(), page.getSize()));
    }

    /** API-C-006：活动详情（下架 / 已结束仍可访问，已购票用户需查看核销信息）。 */
    @GetMapping("/{id}")
    @Operation(summary = "活动详情",
            description = "含富文本、规则提示、票价区间、byDay（是否按天购票）与启用中的场次")
    public R<EventDetailVo> detail(@PathVariable Long id) {
        EventDetailView view = eventBrowseService.detail(id);
        var e = view.event();
        return R.ok(new EventDetailVo(
                e.eventId(), e.title(), e.subtitle(), e.coverUrl(), e.eventType(),
                e.startTime(), e.endTime(), e.city(), e.venue(),
                view.address(), view.area(), view.detailRich(), view.ruleTips(),
                view.announcement(), e.status(), e.minPrice(), e.maxPrice(),
                view.ticketTypeCount(), view.byDay(), view.signupItemCount(),
                view.sessions().stream().map(EventBrowseController::toSession).toList(),
                view.imagesOrEmpty()));
    }

    /** API-C-007：场次列表（含停用场次，由 status 字段区分）。 */
    @GetMapping("/{id}/sessions")
    @Operation(summary = "场次列表",
            description = "返回活动全部场次；status 区分 ENABLED / DISABLED；soldOut 由容量计算")
    public R<List<SessionVo>> sessions(@PathVariable Long id) {
        return R.ok(eventBrowseService.listSessions(id).stream()
                .map(EventBrowseController::toSession).toList());
    }

    /** API-C-008：票种列表（非分页；含「共 N 种」与价格区间展示串）。 */
    @GetMapping("/{id}/ticket-types")
    @Operation(summary = "票种列表",
            description = "sessionId 可选（按天购票场景传）；priceRange 仅统计可售票种")
    public R<TicketTypeListVo> ticketTypes(@PathVariable Long id,
                                           @RequestParam(required = false) Long sessionId) {
        List<TicketTypeVo> list = eventBrowseService.listTicketTypes(id, sessionId).stream()
                .map(EventBrowseController::toTicketType)
                .toList();
        return R.ok(TicketTypeListVo.of(list));
    }

    /**
     * API-C-102：活动级公告（契约 §6，免登录）。
     *
     * <p>返回 {@code null} 表示<b>该活动没有公告</b>，前端据此不渲染公告栏 ——
     * 与「公告是空字符串」区分开，避免页面上出现一条空的公告栏。
     */
    @GetMapping("/{id}/announcement")
    @Operation(summary = "活动公告",
            description = "免登录；高频变更内容，独立接口以免受详情缓存 TTL 影响；无公告时 data 为 null")
    public R<EventAnnouncementVo> announcement(@PathVariable Long id) {
        String text = eventBrowseService.announcement(id);
        if (text == null || text.isBlank()) {
            return R.ok(null);
        }
        return R.ok(new EventAnnouncementVo(id, text));
    }

    /**
     * API-C-120：场馆地图 / 导航（契约 §6 P2，免登录）。
     *
     * <p>{@code located=false} 表示经纬度缺失（运营只填了文字地址），
     * 前端应只展示地址文本、不渲染地图。
     */
    @GetMapping("/{id}/venue-map")
    @Operation(summary = "场馆地图",
            description = "免登录；located=false 时经纬度为 null，前端只展示文字地址")
    public R<EventVenueMapVo> venueMap(@PathVariable Long id) {
        com.manzhan.domain.event.model.EventVenueMapView v = eventBrowseService.venueMap(id);
        return R.ok(new EventVenueMapVo(v.venue(), v.address(), v.longitude(), v.latitude(), v.located()));
    }

    // ==================== 转换 ====================

    private static EventListItem toListItem(com.manzhan.domain.event.model.EventListItem v) {
        return new EventListItem(v.eventId(), v.title(), v.subtitle(), v.coverUrl(),
                v.eventType(), v.startTime(), v.endTime(), v.city(), v.venue(),
                v.status(), v.minPrice(), v.maxPrice(), v.ticketTypeCount());
    }

    private static SessionVo toSession(EventSessionView v) {
        return new SessionVo(v.sessionId(), v.sessionName(), v.sessionDate(),
                v.startTime(), v.endTime(), v.checkinRule(), v.entryLimitDefault(),
                v.capacity(), v.status(), v.soldOut());
    }

    private static TicketTypeVo toTicketType(TicketTypeView v) {
        return new TicketTypeVo(v.ticketTypeId(), v.name(), v.sessionId(), v.sessionBindType(),
                v.ticketCategory(), v.price(), v.originalPrice(), v.priceDesc(),
                v.availableStock(), v.totalStock(), v.entryLimit(), v.limitPerOrder(),
                v.limitPerIdcard(), v.limitScope(), v.saleStartTime(), v.saleEndTime(),
                v.status(), v.onSale(), v.soldOut(), v.description(), v.purchaseNotice());
    }
}