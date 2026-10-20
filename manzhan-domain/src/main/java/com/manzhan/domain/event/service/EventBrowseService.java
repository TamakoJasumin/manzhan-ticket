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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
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

    private static final Logger log = LoggerFactory.getLogger(EventBrowseService.class);

    /** 活动列表缓存 TTL（分钟）：读多写少、允许短暂不一致 */
    private static final int LIST_CACHE_MINUTES = 5;

    /** 活动详情缓存 TTL（分钟） */
    private static final int DETAIL_CACHE_MINUTES = 5;

    private final EventMapper eventMapper;
    private final EventSessionMapper eventSessionMapper;
    private final TicketTypeMapper ticketTypeMapper;
    private final SignupItemMapper signupItemMapper;
    private final StringRedisTemplate redisTemplate;
    /** 详情图集（只读；写侧在 EventImageService，那边不反向依赖本类，无环） */
    private final EventImageService eventImageService;

    public EventBrowseService(EventMapper eventMapper,
                              EventSessionMapper eventSessionMapper,
                              TicketTypeMapper ticketTypeMapper,
                              SignupItemMapper signupItemMapper,
                              StringRedisTemplate redisTemplate,
                              EventImageService eventImageService) {
        this.eventMapper = eventMapper;
        this.eventSessionMapper = eventSessionMapper;
        this.ticketTypeMapper = ticketTypeMapper;
        this.signupItemMapper = signupItemMapper;
        this.redisTemplate = redisTemplate;
        this.eventImageService = eventImageService;
    }

    /**
     * 活动浏览缓存抽象。
     *
     * <p><b>为什么是接口而不是直接用 Redis</b>：domain 层不持有 JSON 库
     * （对象 ⇄ 字符串的序列化属于 Web 层职责）。把转换交给实现方
     * （api-c 的 {@code RedisEventViewCache}），domain 只表达
     * 「我要按 key 存取这些视图对象」这一意图。
     * 这与 {@code PayService.PrepayCache} 的既有做法一致。
     */
    public interface ViewCache {

        /** 读缓存并反序列化；未命中、缓存损坏或 Redis 异常时一律返回 {@code null}（降级为直查 DB）。 */
        <T> T get(String key, Class<T> type);

        /** 读缓存并反序列化为列表；语义同 {@link #get}。 */
        <T> List<T> getList(String key, Class<T> elementType);

        /** 序列化并写入缓存。 */
        void put(String key, Object value, Duration ttl);

        /** 删除若干 key。 */
        void delete(String... keys);
    }

    /** 活动浏览缓存（可选组件；由 Web 层注入，未注入时全部直查 DB）。 */
    private ViewCache viewCache;

    /**
     * 注入活动浏览缓存（<b>可选</b>）。
     *
     * <p>{@code required = false}：管理端与测试环境没有该 Bean，必须仍能启动。
     * 未注入时退化为「每次直查 DB」—— 功能正确，只是少了读加速。
     */
    @Autowired(required = false)
    public void setViewCache(ViewCache viewCache) {
        this.viewCache = viewCache;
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
        List<Event> records = page.getRecords();
        // ★ 2026-10-15（审查修复 P0-3）：活动列表此前完全无缓存，且每条记录要再查
        //   票种列表 + 场次数（N+1×2，20 条/页 = 41 次查询），而这是 C 端首页最高频入口。
        //   改为「分页主查询照旧（筛选/分页永远实时）+ 每条记录的聚合数据走缓存」。
        //   缓存粒度取【单个活动的列表行】而非整页：整页 key 会被筛选条件与页码污染、
        //   无法被 evictCaches 精确删除；单活动 key 与既有失效链路天然对齐
        //   （管理端改票种/场次/活动 → evictCaches(eventId) 精确删掉该行）。
        List<EventListItem> items = new ArrayList<>(records.size());
        for (Event event : records) {
            items.add(listItemOf(event));
        }
        Page<EventListItem> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        result.setRecords(items);
        return result;
    }

    /** 列表行（价格区间 / 票种数 / 场次数）优先取缓存，miss 时组装并回写。 */
    private EventListItem listItemOf(Event event) {
        String key = listItemCacheKey(event.getId());
        EventListItem cached = cacheGet(key, EventListItem.class);
        if (cached != null) {
            return cached;
        }
        EventListItem item = toListItem(event);
        cachePut(key, item, listCacheTtl());
        return item;
    }

    // ==================== API-C-006 活动详情 ====================

    /**
     * 活动详情。
     *
     * <p><b>不按 status 过滤</b>：{@code OFF_SHELF} / {@code FINISHED} 活动对已购票用户
     * 仍可见（契约 3.5.3「下架不阻断核销」）；完全不存在才抛 41005。
     */
    public EventDetailView detail(Long eventId) {
        // ★ 2026-10-14：补上缓存读写。此前本类只定义了 cache key 与 evict 方法，
        //   从未真正 set/get 过（且 evictCaches 全仓零调用）—— 活动详情是 C 端最高频的
        //   读入口，秒杀期间所有用户都在刷它，却一直在直查 DB。
        EventDetailView cached = cacheGet(detailCacheKey(eventId), EventDetailView.class);
        if (cached != null) {
            return cached;
        }
        EventDetailView view = buildDetail(eventId);
        cachePut(detailCacheKey(eventId), view, detailCacheTtl());
        return view;
    }

    /**
     * 详情组装（不带缓存，由 {@link #detail} 包一层）。
     *
     * <p>拆开是为了让「缓存读写」与「业务组装」互不干扰：
     * 组装过程还会调用 {@link #listSessions} / {@link #listTicketTypes}，
     * 二者各自也带缓存 —— 命中时几乎零成本。
     */
    private EventDetailView buildDetail(Long eventId) {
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

        // 详情横图：与封面分工不同（见 EventDetailView#images），无图返回空列表
        List<String> images = eventImageService.listUrls(eventId);

        return new EventDetailView(base, event.getAddress(), event.getArea(),
                event.getDetailRich(), event.getRuleTips(), event.getAnnouncement(),
                soldOut, byDay, signupItemCount, enabledSessions, images);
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
        List<EventSessionView> cached = cacheGetList(sessionsCacheKey(eventId), EventSessionView.class);
        if (cached != null) {
            return cached;
        }
        List<EventSessionView> views = buildSessions(eventId);
        // 空列表不写缓存：空结果是少数场景，而缓存空值还需一套额外的「空值短 TTL」策略
        if (!views.isEmpty()) {
            cachePut(sessionsCacheKey(eventId), views, detailCacheTtl());
        }
        return views;
    }

    /** 场次组装（不带缓存，由 {@link #listSessions} 包一层）。 */
    private List<EventSessionView> buildSessions(Long eventId) {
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
        // 只缓存「全量票种」这一种形态（sessionId == null）：
        // 带 sessionId 的查询组合多、返回行数少，直查 DB 成本很低；
        // 缓存它反而要按前缀失效，得不偿失。
        if (sessionId != null) {
            return buildTicketTypes(eventId, sessionId);
        }
        String key = ticketTypesCacheKey(eventId);
        List<TicketTypeView> cached = cacheGetList(key, TicketTypeView.class);
        if (cached != null) {
            return cached;
        }
        List<TicketTypeView> views = buildTicketTypes(eventId, null);
        if (!views.isEmpty()) {
            cachePut(key, views, detailCacheTtl());
        }
        return views;
    }

    /** 票种组装（不带缓存，由 {@link #listTicketTypes} 包一层）。 */
    private List<TicketTypeView> buildTicketTypes(Long eventId, Long sessionId) {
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

    /**
     * 活动<b>列表行</b>缓存 key（每个活动一条，承载价格区间 / 票种数 / 场次数）。
     *
     * <p>★ 2026-10-15（P0-3）替换原 {@code listCacheKey()}：原 key 不带任何维度、
     * 且查询条件里 {@code status = ON_SALE} 恒真，导致它既无法按筛选条件复用、
     * 也无法被 {@link #evictCaches} 精确失效（列表查询根本不读它）。
     * 现按活动 id 分键，与失效链路（管理端写操作 → {@code evictCaches(eventId)}）对齐。
     */
    public static String listItemCacheKey(Long eventId) {
        return RedisPrefix.BIZ + "cache:event:list-item:" + eventId;
    }

    /** 活动详情缓存 key。 */
    public static String detailCacheKey(Long eventId) {
        return RedisPrefix.BIZ + "cache:event:detail:" + eventId;
    }

    /** 场次列表缓存 key。 */
    public static String sessionsCacheKey(Long eventId) {
        return RedisPrefix.BIZ + "cache:event:sessions:" + eventId;
    }

    /** 全量票种列表缓存 key（仅 {@code sessionId == null} 的形态使用）。 */
    public static String ticketTypesCacheKey(Long eventId) {
        return RedisPrefix.BIZ + "cache:event:ticket-types:" + eventId;
    }

    /** 列表缓存 TTL。 */
    public static Duration listCacheTtl() {
        return Duration.ofMinutes(LIST_CACHE_MINUTES);
    }

    /** 详情缓存 TTL。 */
    public static Duration detailCacheTtl() {
        return Duration.ofMinutes(DETAIL_CACHE_MINUTES);
    }

    /**
     * 清空活动相关缓存（管理端改动活动 / 场次 / 票种后调用）。
     *
     * <p>★ 2026-10-14：本方法此前<b>全仓零调用</b>（定义了但没人接）——
     * 也就是说缓存失效链路是断的。现已由 {@code EventService} 与
     * {@code TicketTypeService} 的写操作接入。
     */
    public void evictCaches(Long eventId) {
        if (eventId == null) {
            return;
        }
        cacheDelete(detailCacheKey(eventId), sessionsCacheKey(eventId),
                ticketTypesCacheKey(eventId), listItemCacheKey(eventId));
    }

    // ==================== 缓存读写（全部容错；任何异常都降级为直查 DB） ====================

    private <T> T cacheGet(String key, Class<T> type) {
        if (viewCache == null) {
            return null;
        }
        try {
            return viewCache.get(key, type);
        } catch (Exception ex) {
            log.warn("读活动缓存失败，降级直查 DB：key={}", key, ex);
            return null;
        }
    }

    private <T> List<T> cacheGetList(String key, Class<T> elementType) {
        if (viewCache == null) {
            return null;
        }
        try {
            return viewCache.getList(key, elementType);
        } catch (Exception ex) {
            log.warn("读活动列表缓存失败，降级直查 DB：key={}", key, ex);
            return null;
        }
    }

    private void cachePut(String key, Object value, Duration ttl) {
        if (viewCache == null) {
            return;
        }
        try {
            viewCache.put(key, value, ttl);
        } catch (Exception ex) {
            log.warn("写活动缓存失败（不影响本次返回）：key={}", key, ex);
        }
    }

    private void cacheDelete(String... keys) {
        try {
            redisTemplate.delete(java.util.Arrays.asList(keys));
        } catch (Exception ex) {
            log.warn("清活动缓存失败：keys={}", java.util.Arrays.toString(keys), ex);
        }
    }
}