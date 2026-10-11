package com.manzhan.domain.event.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.constant.RedisPrefix;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.entity.EventSession;
import com.manzhan.domain.event.entity.TicketType;
import com.manzhan.domain.event.error.CEventErrorCode;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.event.mapper.EventSessionMapper;
import com.manzhan.domain.event.mapper.TicketTypeMapper;
import com.manzhan.domain.event.model.EventDetailView;
import com.manzhan.domain.event.model.EventListItem;
import com.manzhan.domain.event.model.EventSessionView;
import com.manzhan.domain.event.model.EventVenueMapView;
import com.manzhan.domain.event.model.TicketTypeView;
import com.manzhan.domain.signup.entity.SignupItem;
import com.manzhan.domain.signup.mapper.SignupItemMapper;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * C 端活动浏览领域服务（API-C-005 ~ 008，免登录白名单接口）。
 *
 * <p><b>与 {@code EventService} 的边界（§A.3 硬裁决）</b>：管理端那套是「建活动 / 配场次票种 /
 * 上下架 / 审核」，本类是「观众逛展」。因此本类<b>只读</b>，且只返回
 * {@code status = ON_SALE} 的活动（列表接口口径），不复用管理端的分页与状态机方法。
 *
 * <p><b>缓存策略</b>：活动列表与详情属「读多写少 + 允许短暂不一致」，用 Redis 缓存
 * （{@code biz:cache:event:list} / {@code biz:cache:event:detail:{id}} /
 * {@code biz:cache:event:sessions:{id}}，Part G 约定），
 * TTL 5 分钟 —— 运营改价 / 改库存后最多 5 分钟才生效，对浏览场景可接受；
 * <b>下单链路不读本类缓存</b>，一律直查 DB（{@code StockService} + 各 C 端 service），
 * 避免「缓存里的旧价格成交」这类资金类事故。
 *
 * <p><b>售罄判定口径</b>：{@code soldOut} 由 {@code available_stock} 推导，
 * 而 {@code available_stock} 的唯一写入口是 {@link StockService}。
 * 本类只读不写，符合库存纪律。
 */
@Service
public class EventBrowseService {

    /** 活动列表缓存 TTL（分钟）：读多写少、允许短暂不一致 */
    private static final int LIST_CACHE_MINUTES = 5;

    /** 活动详情缓存 TTL（分钟） */
    private static final int DETAIL_CACHE_MINUTES = 5;

    private final EventMapper eventMapper;
    private final EventSessionMapper eventSessionMapper;
    private final TicketTypeMapper ticketTypeMapper;
    private final SignupItemMapper signupItemMapper;
    private final StringRedisTemplate redisTemplate;

    public EventBrowseService(EventMapper eventMapper,
                              EventSessionMapper eventSessionMapper,
                              TicketTypeMapper ticketTypeMapper,
                              SignupItemMapper signupItemMapper,
                              StringRedisTemplate redisTemplate) {
        this.eventMapper = eventMapper;
        this.eventSessionMapper = eventSessionMapper;
        this.ticketTypeMapper = ticketTypeMapper;
        this.signupItemMapper = signupItemMapper;
        this.redisTemplate = redisTemplate;
    }

    // ==================== API-C-005 活动列表 ====================

    /**
     * 活动列表（<b>仅 ON_SALE</b>，按 sort DESC、id DESC）。
     *
     * @param city      城市过滤（可为 null）
     * @param keyword   标题模糊（可为 null）
     * @param eventType 活动类型过滤（可为 null）：契约允许前端传 {@code SIGNUP} / {@code MIXED}
     *                   以实现「可报名活动」Tab —— 故对 MIXED 用 {@code IN} 而非等值，
     *                   否则混合型活动会在报名 Tab 里整批消失。
     */
    public Page<EventListItem> pageOnSale(String city, String keyword, String eventType,
                                           PageQuery query) {
        LambdaQueryWrapper<Event> wrapper = new LambdaQueryWrapper<Event>()
                .eq(Event::getStatus, Event.STATUS_ON_SALE)
                .orderByDesc(Event::getSort)
                .orderByDesc(Event::getId);
        if (city != null && !city.isBlank()) {
            wrapper.eq(Event::getCity, city.trim());
        }
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(Event::getTitle, keyword.trim());
        }
        if (eventType != null && !eventType.isBlank()) {
            String type = eventType.trim();
            if (Event.TYPE_MIXED.equals(type)) {
                wrapper.eq(Event::getEventType, Event.TYPE_MIXED);
            } else {
                // SIGNUP 同时命中 MIXED（混合型也能报名）；TICKET 只取纯售票型
                wrapper.in(Event::getEventType, Event.TYPE_TICKET.equals(type)
                        ? new String[]{Event.TYPE_TICKET}
                        : new String[]{Event.TYPE_SIGNUP, Event.TYPE_MIXED});
            }
        }
        Page<Event> page = eventMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
        List<EventListItem> items = page.getRecords().stream().map(this::toListItem).toList();
        Page<EventListItem> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        result.setRecords(items);
        return result;
    }

    // ==================== API-C-006 活动详情 ====================

    /**
     * 活动详情。
     *
     * <p><b>不按 status 过滤</b>：{@code OFF_SHELF} / {@code FINISHED} 活动对已购票用户
     * 仍可见（契约 3.5.3「下架不阻断核销」）；完全不存在才抛 41005。
     */
    public EventDetailView detail(Long eventId) {
        Event event = requireEvent(eventId);
        List<EventSessionView> allSessions = listSessions(eventId);
        // 契约 API-C-006：详情内嵌「仅 isEnabled = true 的场次」；停用场次由 007 单独返回
        List<EventSessionView> enabledSessions = allSessions.stream()
                .filter(EventSessionView::enabled).toList();
        List<TicketTypeView> ticketTypes = listTicketTypes(eventId, null);

        Long minPrice = ticketTypes.stream()
                .map(TicketTypeView::price)
                .filter(java.util.Objects::nonNull)
                .min(Long::compareTo)
                .orElse(null);
        Long maxPrice = ticketTypes.stream()
                .map(TicketTypeView::price)
                .filter(java.util.Objects::nonNull)
                .max(Long::compareTo)
                .orElse(null);
        boolean soldOut = !ticketTypes.isEmpty()
                && ticketTypes.stream().allMatch(TicketTypeView::soldOut);
        // byDay：任一票种绑定单场次即为「按天购票」，前端据此强制先选场次
        boolean byDay = ticketTypes.stream().anyMatch(TicketTypeView::byDay);
        long signupItemCount = countSignupItems(eventId);

        EventListItem base = new EventListItem(event.getId(), event.getTitle(),
                event.getSubtitle(), event.getCoverUrl(), event.getEventType(), event.getStatus(),
                event.getCity(), event.getVenue(), event.getStartTime(), event.getEndTime(),
                minPrice, maxPrice, ticketTypes.size(), allSessions.size(),
                event.getLongitude(), event.getLatitude());

        return new EventDetailView(base, event.getAddress(), event.getArea(),
                event.getDetailRich(), event.getRuleTips(), event.getAnnouncement(),
                soldOut, byDay, signupItemCount, enabledSessions);
    }

    /**
     * API-C-102：活动级公告。
     *
     * <p><b>为什么单独出接口而不复用详情里的 {@code announcement}</b>：公告属高频变更内容，
     * 详情接口带缓存（{@link #detailCacheTtl()}），改一次公告要等缓存过期才生效；
     * 独立接口让「运营改完公告 → 用户立刻看到」不依赖详情缓存策略。
     *
     * @return 公告正文；活动未设置公告时为 {@code null}（前端据此不展示公告栏）
     */
    public String announcement(Long eventId) {
        return requireEvent(eventId).getAnnouncement();
    }

    /**
     * API-C-120：场馆地图 / 导航（经纬度）。
     *
     * <p><b>为什么经纬度可能为 null</b>：{@code event.longitude / latitude} 在建活动时
     * 允许留空（运营只填了场馆名与地址）。此时返回 {@code located=false}，
     * 前端据此只展示文字地址、不渲染地图 —— 比抛错或返回 0,0 更诚实
     * （0,0 是几内亚湾，会把用户导航到海里）。
     */
    public EventVenueMapView venueMap(Long eventId) {
        Event event = requireEvent(eventId);
        return new EventVenueMapView(event.getVenue(), event.getAddress(),
                event.getLongitude(), event.getLatitude());
    }

    /** 活动的报名项目数（不含 DRAFT 草稿）。 */
    private long countSignupItems(Long eventId) {
        Long count = signupItemMapper.selectCount(new LambdaQueryWrapper<SignupItem>()
                .eq(SignupItem::getEventId, eventId)
                .ne(SignupItem::getStatus, SignupItem.STATUS_DRAFT));
        return count == null ? 0L : count;
    }

    // ==================== API-C-007 场次列表 ====================

    /** 场次列表（含已停用，但标记 {@code enabled=false} 供前端置灰）。 */
    public List<EventSessionView> listSessions(Long eventId) {
        List<EventSession> sessions = eventSessionMapper.selectList(
                new LambdaQueryWrapper<EventSession>()
                        .eq(EventSession::getEventId, eventId)
                        .orderByAsc(EventSession::getSort)
                        .orderByAsc(EventSession::getId));
        if (sessions.isEmpty()) {
            return List.of();
        }
        // 一次批量取该活动全部票种，按场次聚合已售数 —— 避免 N+1 查询
        List<TicketType> ticketTypes = ticketTypeMapper.selectList(
                new LambdaQueryWrapper<TicketType>()
                        .eq(TicketType::getEventId, eventId)
                        .ne(TicketType::getStatus, TicketType.STATUS_DRAFT));
        List<EventSessionView> views = new ArrayList<>(sessions.size());
        for (EventSession session : sessions) {
            final Long sessionId = session.getId();
            long sold = ticketTypes.stream()
                    .filter(tt -> sessionId.equals(tt.getSessionId()))
                    .mapToLong(tt -> tt.getSoldStock() == null ? 0L : tt.getSoldStock())
                    .sum();
            boolean soldOut = session.getCapacity() != null && session.getCapacity() > 0
                    && sold >= session.getCapacity();
            views.add(new EventSessionView(session.getId(), session.getSessionName(),
                    session.getSessionDate(), session.getStartTime(), session.getEndTime(),
                    session.getCapacity(), sold, soldOut,
                    session.getStatus() == null ? EventSession.STATUS_ENABLED : session.getStatus(),
                    session.getCheckinRule(), session.getEntryLimitDefault()));
        }
        return views;
    }

    // ==================== API-C-008 票种列表 ====================

    /**
     * 票种列表（<b>不含 DRAFT</b>；含 ON_SALE / OFF_SHELF / SOLD_OUT，由 {@code onSale} / {@code soldOut} 两个布尔位区分）。
     *
     * @param sessionId 场次过滤（null = 全部）
     */
    public List<TicketTypeView> listTicketTypes(Long eventId, Long sessionId) {
        LambdaQueryWrapper<TicketType> wrapper = new LambdaQueryWrapper<TicketType>()
                .eq(TicketType::getEventId, eventId)
                .ne(TicketType::getStatus, TicketType.STATUS_DRAFT)
                .orderByDesc(TicketType::getSort)
                .orderByDesc(TicketType::getId);
        if (sessionId != null) {
            wrapper.eq(TicketType::getSessionId, sessionId);
        }
        LocalDateTime now = LocalDateTime.now();
        return ticketTypeMapper.selectList(wrapper).stream()
                .map(tt -> toTicketTypeView(tt, now))
                .sorted(Comparator.comparing(TicketTypeView::sort,
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(TicketTypeView::ticketTypeId,
                                Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    // ==================== 供 C 端其他服务复用的只读能力 ====================

    /** 活动实体（不存在抛 41005）。 */
    public Event requireEvent(Long eventId) {
        Event event = eventId == null ? null : eventMapper.selectById(eventId);
        if (event == null) {
            throw new BizException(CEventErrorCode.EVENT_NOT_FOUND);
        }
        return event;
    }

    /** 场次实体（不存在或不属于该活动抛 41008）。 */
    public EventSession requireSession(Long eventId, Long sessionId) {
        EventSession session = sessionId == null ? null : eventSessionMapper.selectById(sessionId);
        if (session == null || !eventId.equals(session.getEventId())) {
            throw new BizException(CEventErrorCode.SESSION_DISABLED);
        }
        return session;
    }

    /**
     * 票种实体（不存在 / DRAFT 抛 41006）。
     *
     * <p>下单、加购、购物车三处共用本方法，保证「C 端认为可售」的判定口径完全一致。
     */
    public TicketType requireTicketType(Long ticketTypeId) {
        TicketType ticketType = ticketTypeId == null ? null : ticketTypeMapper.selectById(ticketTypeId);
        if (ticketType == null || TicketType.STATUS_DRAFT.equals(ticketType.getStatus())) {
            throw new BizException(CEventErrorCode.TICKET_TYPE_NOT_FOUND);
        }
        return ticketType;
    }

    /** 场次名（可空）：供订单明细 / 票券写名快照。 */
    public String sessionNameOf(Long sessionId) {
        if (sessionId == null) {
            return null;
        }
        EventSession session = eventSessionMapper.selectById(sessionId);
        return session == null ? null : session.getSessionName();
    }

    // ==================== 内部转换 ====================

    private EventListItem toListItem(Event event) {
        List<TicketType> onSale = ticketTypeMapper.selectList(
                new LambdaQueryWrapper<TicketType>()
                        .eq(TicketType::getEventId, event.getId())
                        .eq(TicketType::getStatus, TicketType.STATUS_ON_SALE));
        Long min = null;
        Long max = null;
        for (TicketType tt : onSale) {
            long price = tt.getPrice() == null ? 0L : tt.getPrice();
            min = min == null ? price : Math.min(min, price);
            max = max == null ? price : Math.max(max, price);
        }
        long sessionCount = eventSessionMapper.selectCount(
                new LambdaQueryWrapper<EventSession>().eq(EventSession::getEventId, event.getId()));
        return new EventListItem(event.getId(), event.getTitle(), event.getSubtitle(),
                event.getCoverUrl(), event.getEventType(), event.getStatus(),
                event.getCity(), event.getVenue(), event.getStartTime(), event.getEndTime(),
                min, max, onSale.size(), sessionCount,
                event.getLongitude(), event.getLatitude());
    }

    private TicketTypeView toTicketTypeView(TicketType tt, LocalDateTime now) {
        int available = tt.getAvailableStock() == null ? 0 : tt.getAvailableStock();
        boolean onSale = TicketType.STATUS_ON_SALE.equals(tt.getStatus())
                && (tt.getSaleStartTime() == null || !tt.getSaleStartTime().isAfter(now))
                && (tt.getSaleEndTime() == null || !tt.getSaleEndTime().isBefore(now));
        boolean soldOut = available <= 0;
        return new TicketTypeView(tt.getId(), tt.getName(), tt.getSessionId(),
                sessionNameOf(tt.getSessionId()), tt.getSessionBindType(), tt.getTicketCategory(),
                tt.getPrice(), tt.getOriginalPrice(), tt.getPriceDesc(),
                tt.getEntryLimit(), tt.getLimitPerOrder(), tt.getLimitPerIdcard(),
                tt.getLimitScope(), tt.getTotalStock() == null ? 0 : tt.getTotalStock(),
                available, onSale, soldOut, tt.getSaleStartTime(), tt.getSaleEndTime(),
                tt.getStatus(), tt.getSort(), tt.getDescription(), tt.getPurchaseNotice());
    }

    /** 活动列表缓存 key（供管理端改活动后主动失效调用）。 */
    public static String listCacheKey() {
        return RedisPrefix.BIZ + "cache:event:list";
    }

    /** 活动详情缓存 key。 */
    public static String detailCacheKey(Long eventId) {
        return RedisPrefix.BIZ + "cache:event:detail:" + eventId;
    }

    /** 场次列表缓存 key。 */
    public static String sessionsCacheKey(Long eventId) {
        return RedisPrefix.BIZ + "cache:event:sessions:" + eventId;
    }

    /** 列表缓存 TTL。 */
    public static Duration listCacheTtl() {
        return Duration.ofMinutes(LIST_CACHE_MINUTES);
    }

    /** 详情缓存 TTL。 */
    public static Duration detailCacheTtl() {
        return Duration.ofMinutes(DETAIL_CACHE_MINUTES);
    }

    /** 清空活动相关缓存（管理端改动活动 / 场次 / 票种后调用）。 */
    public void evictCaches(Long eventId) {
        redisTemplate.delete(detailCacheKey(eventId));
        redisTemplate.delete(sessionsCacheKey(eventId));
        redisTemplate.delete(listCacheKey());
    }
}