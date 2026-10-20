package com.manzhan.api.admin.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.dto.event.EventCopyRequest;
import com.manzhan.api.admin.dto.event.EventImagesRequest;
import com.manzhan.api.admin.dto.event.EventReviewRequest;
import com.manzhan.api.admin.dto.event.EventSaveRequest;
import com.manzhan.api.admin.dto.event.EventSessionRequest;
import com.manzhan.api.admin.dto.event.EventSubmitReviewRequest;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.common.storage.ImageUrlResolver;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.entity.EventSession;
import com.manzhan.domain.event.entity.TicketType;
import com.manzhan.domain.event.mapper.EventSessionMapper;
import com.manzhan.domain.event.mapper.TicketTypeMapper;
import com.manzhan.domain.event.model.EventCopyResult;
import com.manzhan.domain.event.service.EventBrowseService;
import com.manzhan.domain.event.service.EventImageService;
import com.manzhan.domain.event.service.EventService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 活动与场次管理（契约 §5.3 EVT-01 ~ EVT-13，ADM-C01 ~ C04 / C07）。
 *
 * <p>EVT-14（活动复制，P2）随后续批次落地；当前的上架校验见 {@link EventService} 类注释。
 * EVT-12/13 为内部审核链路：`submit-review`（运营发起）→ `review`（超级管理员审批，
 * `adm:event:review` 仅超管持有，见 {@code V1__baseline.sql} 的「6.2 OPERATOR」授权注释
 * （原 V3 裁决；V1–V14 逐版本迁移已于 2026-10-09 压缩为 {@code V1__baseline.sql}）。
 */
@RestController
@RequestMapping("/api/admin/event")
@Tag(name = "活动管理", description = "活动 CRUD、上下架、场次管理")
public class EventController {

    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 历史遗留的图片地址前缀（管理端下载口）—— 该路由只存在于 api-admin */
    private static final String ADMIN_DOWNLOAD_PREFIX = "/api/admin/common/download/";
    /** 两端都注册的公开读前缀（见 ImageUrlResolver 类注释） */
    private static final String PUBLIC_FILE_PREFIX = "/api/public/file/";

    private final EventService eventService;
    private final EventSessionMapper eventSessionMapper;
    private final TicketTypeMapper ticketTypeMapper;
    private final ImageUrlResolver imageUrlResolver;
    private final EventImageService eventImageService;
    private final EventBrowseService eventBrowseService;

    public EventController(EventService eventService,
                           EventSessionMapper eventSessionMapper,
                           TicketTypeMapper ticketTypeMapper,
                           ImageUrlResolver imageUrlResolver,
                           EventImageService eventImageService,
                           EventBrowseService eventBrowseService) {
        this.eventService = eventService;
        this.eventSessionMapper = eventSessionMapper;
        this.ticketTypeMapper = ticketTypeMapper;
        this.imageUrlResolver = imageUrlResolver;
        this.eventImageService = eventImageService;
        this.eventBrowseService = eventBrowseService;
    }

    /** EVT-01 活动列表（含场次/票种数量聚合）。 */
    @GetMapping("/list")
    @PreAuthorize("@admAuth.has('adm:event:view')")
    @Operation(summary = "活动列表", description = "keyword 模糊标题；status/eventType/city 精确")
    public R<PageResult<Map<String, Object>>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String city,
            PageQuery query) {
        var page = eventService.pageEvents(keyword, status, eventType, city, query);
        List<Event> records = page.getRecords();
        List<Long> eventIds = records.stream().map(Event::getId).toList();
        Map<Long, Long> sessionCounts = countGroupBy(eventIds, true);
        Map<Long, Long> ttCounts = countGroupBy(eventIds, false);
        List<Map<String, Object>> list = records.stream().map(e -> {
            Map<String, Object> m = new java.util.HashMap<>();
            m.put("id", e.getId());
            m.put("title", e.getTitle());
            m.put("subtitle", e.getSubtitle());
            // ★ 出口统一转换（ImageUrlResolver）：库里 cover_url 形态多样
            //   （裸 objectKey / 历史遗留形状），直接丢给 <img src> 都是
            //   浏览器侧的加载失败，服务端不留任何日志。
            //   转换幂等，已是 '/xxx' 的值原样透传，故新写入的数据不受影响。
            m.put("coverUrl", imageUrlResolver.resolve(e.getCoverUrl()));
            m.put("eventType", e.getEventType());
            m.put("startTime", e.getStartTime());
            m.put("endTime", e.getEndTime());
            m.put("city", e.getCity());
            m.put("venue", e.getVenue());
            m.put("status", e.getStatus());
            m.put("publishTime", e.getPublishTime());
            m.put("offShelfTime", e.getOffShelfTime());
            m.put("sort", e.getSort());
            m.put("sessionCount", sessionCounts.getOrDefault(e.getId(), 0L));
            m.put("ticketTypeCount", ttCounts.getOrDefault(e.getId(), 0L));
            m.put("viewCount", e.getViewCount());
            m.put("createdAt", e.getCreatedAt());
            return m;
        }).collect(Collectors.toList());
        return R.ok(PageResult.of(list, page.getTotal(), page.getCurrent(), page.getSize()));
    }

    /** EVT-02 活动详情（含场次与票种摘要）。 */
    @GetMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:event:view')")
    @Operation(summary = "活动详情", description = "含场次列表与票种摘要；version 用于编辑回传")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        Event e = eventService.requireEvent(id);
        List<EventSession> sessions = eventService.listSessions(id);
        List<TicketType> tts = ticketTypeMapper.selectList(
                new LambdaQueryWrapper<TicketType>()
                        .eq(TicketType::getEventId, id)
                        .orderByAsc(TicketType::getSort));
        Map<String, Object> d = new java.util.HashMap<>();
        d.put("id", e.getId());
        d.put("title", e.getTitle());
        d.put("subtitle", e.getSubtitle());
        d.put("coverUrl", imageUrlResolver.resolve(e.getCoverUrl()));
        d.put("eventType", e.getEventType());
        d.put("startTime", e.getStartTime());
        d.put("endTime", e.getEndTime());
        d.put("city", e.getCity());
        d.put("venue", e.getVenue());
        d.put("address", e.getAddress());
        d.put("longitude", e.getLongitude());
        d.put("latitude", e.getLatitude());
        d.put("area", e.getArea());
        d.put("detailRich", e.getDetailRich());
        d.put("ruleTips", e.getRuleTips());
        d.put("announcement", e.getAnnouncement());
        d.put("status", e.getStatus());
        d.put("publishTime", e.getPublishTime());
        d.put("offShelfTime", e.getOffShelfTime());
        d.put("sort", e.getSort());
        d.put("remark", e.getRemark());
        // 详情图集：返回**库里原值**（相对路径或外链），由前端 resolveImageUrl 负责显示。
        // 不能在这里 resolve 成绝对地址 —— 那样编辑保存时会把 "http://host:8081/..." 写回库里，
        // 换域名 / 换环境后整组图全废。
        d.put("images", eventImageService.listUrls(id));
        d.put("sessions", sessions);
        d.put("ticketTypes", tts);
        d.put("createdAt", e.getCreatedAt());
        d.put("updatedAt", e.getUpdatedAt());
        d.put("version", e.getVersion());
        return R.ok(d);
    }

    /**
     * EVT-15 保存详情图集（横屏多图，整组替换）。
     *
     * <p>顺序即数组顺序；空数组 = 清空。保存后立刻失效 C 端详情缓存，
     * 否则用户端最多要等 5 分钟才看到新图（{@code DETAIL_CACHE_MINUTES}）。
     */
    @PutMapping("/{id}/images")
    @PreAuthorize("@admAuth.has('adm:event:update')")
    @Operation(summary = "保存详情图集",
            description = "整组替换：顺序即展示顺序，最多 9 张，空数组表示清空；保存后失效详情缓存")
    public R<List<String>> saveImages(@PathVariable Long id,
                                      @Valid @RequestBody EventImagesRequest request) {
        eventService.requireEvent(id);
        List<String> saved = eventImageService.replace(id, toStoredUrls(request.images()));
        eventBrowseService.evictCaches(id);
        return R.ok(saved);
    }

    /**
     * 落库前归一图片地址。
     *
     * <p>把 {@code /api/admin/common/download/**} 换成 {@code /api/public/file/**}：
     * 前者只注册在 api-admin，小程序连的是 api-c，拼出来的地址 404。
     * 正常上传（COM-01）返回的已经是公开前缀，这里兜的是「运营粘贴了旧地址」。
     *
     * @param urls 请求里的地址数组
     * @return 归一后的地址数组（去空）
     */
    private static List<String> toStoredUrls(List<String> urls) {
        List<String> out = new ArrayList<>(urls.size());
        for (String url : urls) {
            String value = url == null ? "" : url.trim();
            if (value.startsWith(ADMIN_DOWNLOAD_PREFIX)) {
                value = PUBLIC_FILE_PREFIX + value.substring(ADMIN_DOWNLOAD_PREFIX.length());
            }
            if (!value.isEmpty()) {
                out.add(value);
            }
        }
        return out;
    }

    /** EVT-03 新增活动（DRAFT）。 */
    @PostMapping
    @PreAuthorize("@admAuth.has('adm:event:create')")
    @OperationLog(module = "活动管理", action = "新增活动", targetType = "event")
    @Operation(summary = "新增活动", description = "新建为 DRAFT；end_time 必须 > start_time")
    public R<Map<String, Long>> create(@Valid @RequestBody EventSaveRequest request) {
        Event event = new Event();
        copySaveRequest(event, request);
        Long id = eventService.createEvent(SecurityUtils.currentPrincipal().adminId(), event);
        return R.ok(Map.of("id", id));
    }

    /** EVT-04 编辑活动（乐观锁；FINISHED 不可编辑）。 */
    @PutMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:event:update')")
    @OperationLog(module = "活动管理", action = "编辑活动", targetType = "event")
    @Operation(summary = "编辑活动", description = "FINISHED 不可编辑；version 乐观锁")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody EventSaveRequest request) {
        Event patch = new Event();
        copySaveRequest(patch, request);
        eventService.updateEvent(SecurityUtils.currentPrincipal().adminId(), id, patch, request.version());
        return R.ok();
    }

    /** EVT-05 删除活动（有票种即拒绝；幂等）。 */
    @DeleteMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:event:delete')")
    @OperationLog(module = "活动管理", action = "删除活动", targetType = "event")
    @Operation(summary = "删除活动", description = "已产生票种/订单的活动仅允许下架；逻辑删除；幂等")
    public R<Void> delete(@PathVariable Long id) {
        eventService.deleteEvent(id);
        return R.ok();
    }

    /**
     * EVT-14 复制活动（ADM-C08）。
     *
     * <p>结构复制 + 库存归零 + 开售时间清空 + 新活动 DRAFT；标题省略时默认「原标题-副本」。
     * 请求体可省略。
     */
    @PostMapping("/{id}/copy")
    @PreAuthorize("@admAuth.has('adm:event:copy')")
    @OperationLog(module = "活动管理", action = "复制活动", targetType = "event")
    @Operation(summary = "复制活动", description = "结构复制场次与票种；库存/开售时间重置；新活动为草稿；返回新活动 id 与统计")
    public R<EventCopyResult> copy(@PathVariable Long id,
                                   @RequestBody(required = false) EventCopyRequest request) {
        String title = request == null ? null : request.title();
        return R.ok(eventService.copyEvent(SecurityUtils.currentPrincipal().adminId(), id, title));
    }

    /** EVT-06 上架（至少 1 场次 + 1 票种；幂等）。 */
    @PostMapping("/{id}/publish")
    @PreAuthorize("@admAuth.has('adm:event:publish')")
    @OperationLog(module = "活动管理", action = "活动上架", targetType = "event")
    @Operation(summary = "活动上架", description = "至少 1 个启用场次 + 1 个票种；DRAFT/OFF_SHELF/PENDING_REVIEW 可上架")
    public R<Map<String, Object>> publish(@PathVariable Long id,
                                          @RequestParam(required = false) String reason) {
        Event event = eventService.publish(id);
        return R.ok(Map.of("id", event.getId(), "status", event.getStatus(),
                "publishTime", event.getPublishTime()));
    }

    /** EVT-07 下架（reason 必填留痕；幂等）。 */
    @PostMapping("/{id}/off-shelf")
    @PreAuthorize("@admAuth.has('adm:event:publish')")
    @OperationLog(module = "活动管理", action = "活动下架", targetType = "event")
    @Operation(summary = "活动下架", description = "仅 ON_SALE 可下架；reason 必填；已有票券仍可核销")
    public R<Map<String, Object>> offShelf(@PathVariable Long id,
                                           @RequestParam String reason) {
        Event event = eventService.offShelf(id, reason);
        return R.ok(Map.of("id", event.getId(), "status", event.getStatus()));
    }

    // ==================== 活动审核（EVT-12 / EVT-13） ====================

    /**
     * EVT-12 提交内部审核（仅 DRAFT → PENDING_REVIEW）。
     *
     * <p>请求体刻意不同于 EVT-13 的 {@link EventReviewRequest}：送审时尚无审核结论，
     * 因此这里只收可空的 {@code opinion}，不带 {@code approved} 字段。
     */
    @PostMapping("/{id}/submit-review")
    @PreAuthorize("@admAuth.has('adm:event:publish')")
    @OperationLog(module = "活动管理", action = "提交活动审核", targetType = "event")
    @Operation(summary = "提交活动审核", description = "仅 DRAFT 可提交（41024）；需至少 1 个启用场次 + 1 个票种（41011）；幂等")
    public R<Map<String, Object>> submitReview(@PathVariable Long id,
                                               @Valid @RequestBody EventSubmitReviewRequest request) {
        Event event = eventService.submitReview(SecurityUtils.currentPrincipal().adminId(),
                id, request.opinion());
        return R.ok(Map.of("id", event.getId(), "status", event.getStatus()));
    }

    /** EVT-13 活动审核（仅超管：通过 → 上架 / 驳回 → 退回草稿）。 */
    @PostMapping("/{id}/review")
    @PreAuthorize("@admAuth.has('adm:event:review')")
    @OperationLog(module = "活动管理", action = "活动审核", targetType = "event")
    @Operation(summary = "活动审核", description = "仅 PENDING_REVIEW 可审核（41020）；驳回意见必填（41025）；通过后直接上架")
    public R<Map<String, Object>> review(@PathVariable Long id,
                                         @Valid @RequestBody EventReviewRequest request) {
        Event event = eventService.review(SecurityUtils.currentPrincipal().adminId(), id,
                Boolean.TRUE.equals(request.approved()), request.opinion());
        Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("id", event.getId());
        data.put("status", event.getStatus());
        data.put("publishTime", event.getPublishTime());
        return R.ok(data);
    }

    // ==================== 场次（EVT-08 ~ EVT-11） ====================

    /** EVT-08 场次列表（含 soldCount 聚合）。 */
    @GetMapping("/{id}/sessions")
    @PreAuthorize("@admAuth.has('adm:event:view')")
    @Operation(summary = "场次列表", description = "sort 升序；soldCount 为该场次绑定票种的已售合计")
    public R<PageResult<Map<String, Object>>> sessions(@PathVariable Long id) {
        List<EventSession> sessions = eventService.listSessions(id);
        Map<Long, Long> soldBySession = ticketTypeMapper.selectList(
                        new LambdaQueryWrapper<TicketType>().eq(TicketType::getEventId, id))
                .stream()
                .filter(tt -> tt.getSessionId() != null)
                .collect(Collectors.groupingBy(TicketType::getSessionId,
                        Collectors.summingLong(TicketType::getSoldStock)));
        List<Map<String, Object>> list = sessions.stream().map(s -> {
            Map<String, Object> m = new java.util.HashMap<>();
            m.put("id", s.getId());
            m.put("eventId", s.getEventId());
            m.put("sessionName", s.getSessionName());
            m.put("sessionDate", s.getSessionDate());
            m.put("startTime", s.getStartTime());
            m.put("endTime", s.getEndTime());
            m.put("capacity", s.getCapacity());
            m.put("checkinRule", s.getCheckinRule());
            m.put("checkinStartTime", s.getCheckinStartTime());
            m.put("checkinEndTime", s.getCheckinEndTime());
            m.put("entryLimitDefault", s.getEntryLimitDefault());
            m.put("status", s.getStatus());
            m.put("sort", s.getSort());
            m.put("soldCount", soldBySession.getOrDefault(s.getId(), 0L));
            return m;
        }).collect(Collectors.toList());
        return R.ok(PageResult.of(list, list.size(), 1, list.size()));
    }

    /** EVT-09 新增场次。 */
    @PostMapping("/{id}/sessions")
    @PreAuthorize("@admAuth.has('adm:event:session')")
    @OperationLog(module = "活动管理", action = "新增场次", targetType = "event_session")
    @Operation(summary = "新增场次", description = "(活动, 日期, 名称) 唯一；TIME_WINDOW 需检票时间窗")
    public R<Map<String, Long>> createSession(@PathVariable Long id,
                                              @Valid @RequestBody EventSessionRequest request) {
        Long sessionId = eventService.createSession(SecurityUtils.currentPrincipal().adminId(),
                id, toSession(request));
        return R.ok(Map.of("id", sessionId));
    }

    /** EVT-10 编辑场次（乐观锁）。 */
    @PutMapping("/sessions/{sessionId}")
    @PreAuthorize("@admAuth.has('adm:event:session')")
    @OperationLog(module = "活动管理", action = "编辑场次", targetType = "event_session")
    @Operation(summary = "编辑场次", description = "唯一性与时间窗校验；version 乐观锁")
    public R<Void> updateSession(@PathVariable Long sessionId,
                                 @Valid @RequestBody EventSessionRequest request) {
        eventService.updateSession(SecurityUtils.currentPrincipal().adminId(), sessionId,
                toSession(request), request.version());
        return R.ok();
    }

    /** EVT-11 删除场次（有票种绑定即拒绝）。 */
    @DeleteMapping("/sessions/{sessionId}")
    @PreAuthorize("@admAuth.has('adm:event:session')")
    @OperationLog(module = "活动管理", action = "删除场次", targetType = "event_session")
    @Operation(summary = "删除场次", description = "有票种绑定的场次不可删除（可先解绑票种）")
    public R<Void> deleteSession(@PathVariable Long sessionId) {
        eventService.deleteSession(sessionId);
        return R.ok();
    }

    // ==================== 内部工具 ====================

    private void copySaveRequest(Event event, EventSaveRequest request) {
        event.setTitle(request.title());
        event.setSubtitle(request.subtitle());
        event.setCoverUrl(request.coverUrl());
        event.setEventType(request.eventType());
        event.setStartTime(LocalDateTime.parse(request.startTime(), DATETIME));
        event.setEndTime(LocalDateTime.parse(request.endTime(), DATETIME));
        event.setCity(request.city());
        event.setVenue(request.venue());
        event.setAddress(request.address());
        event.setLongitude(request.longitude());
        event.setLatitude(request.latitude());
        event.setArea(request.area());
        event.setDetailRich(request.detailRich());
        event.setRuleTips(request.ruleTips());
        event.setAnnouncement(request.announcement());
        event.setSort(request.sort());
        event.setRemark(request.remark());
    }

    private EventSession toSession(EventSessionRequest request) {
        EventSession s = new EventSession();
        s.setSessionName(request.sessionName());
        s.setSessionDate(LocalDate.parse(request.sessionDate()));
        s.setStartTime(parseOpt(request.startTime()));
        s.setEndTime(parseOpt(request.endTime()));
        s.setCapacity(request.capacity());
        s.setCheckinRule(request.checkinRule());
        s.setCheckinStartTime(parseOpt(request.checkinStartTime()));
        s.setCheckinEndTime(parseOpt(request.checkinEndTime()));
        s.setEntryLimitDefault(request.entryLimitDefault());
        s.setStatus(request.status());
        s.setSort(request.sort());
        return s;
    }

    private LocalDateTime parseOpt(String value) {
        return value == null || value.isBlank() ? null : LocalDateTime.parse(value, DATETIME);
    }

    /** 按活动批量统计：sessionCounts=true 统计场次，否则统计票种。 */
    private Map<Long, Long> countGroupBy(List<Long> eventIds, boolean sessionCounts) {
        if (eventIds.isEmpty()) {
            return Map.of();
        }
        if (sessionCounts) {
            var rows = eventSessionMapper.selectMaps(new QueryWrapper<EventSession>()
                    .select("event_id", "COUNT(*) AS cnt")
                    .in("event_id", eventIds)
                    .groupBy("event_id"));
            return rows.stream().collect(Collectors.toMap(
                    r -> ((Number) r.get("event_id")).longValue(),
                    r -> ((Number) r.get("cnt")).longValue()));
        }
        var rows = ticketTypeMapper.selectMaps(new QueryWrapper<TicketType>()
                .select("event_id", "COUNT(*) AS cnt")
                .in("event_id", eventIds)
                .groupBy("event_id"));
        return rows.stream().collect(Collectors.toMap(
                r -> ((Number) r.get("event_id")).longValue(),
                r -> ((Number) r.get("cnt")).longValue()));
    }
}
