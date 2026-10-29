package com.manzhan.domain.event.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.entity.EventSession;
import com.manzhan.domain.event.entity.TicketType;
import com.manzhan.domain.event.error.EventErrorCode;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.event.mapper.EventSessionMapper;
import com.manzhan.domain.event.mapper.TicketTypeMapper;
import com.manzhan.domain.event.model.EventCopyResult;
import java.util.ArrayDeque;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 活动与场次领域服务（EVT-01 ~ EVT-11，ADM-C01 ~ C04）。
 *
 * <p><b>审核链路</b>：EVT-12（送审）/ EVT-13（审核）已落地于本服务的
 * {@link #submitReview} / {@link #review}（ADM-C07）。业务参数 {@code event.audit_required=true}
 * 且 `adm:event:review` 仅超管持有（见 V3 迁移），故「运营送审 → 超管审批」成立。
 *
 * <p><b>待办（非本批次）</b>：直连 {@link #publish} 的 EVT-06 尚未强制
 * 「PENDING_REVIEW 已审核通过」前置校验，运营理论上仍可绕过审核直达 ON_SALE；
 * 该收口属于 EVT-06（P0）的改动，落地面见 {@link #publish} 上方注释。
 *
 * <p>订单引用校验：订单模块（EVT-05 的「无关联订单」）尚未落地，当前仅校验票种；
 * order 模块落地后须补齐。
 */
@Service
public class EventService {

    private static final Logger log = LoggerFactory.getLogger(EventService.class);

    private final EventMapper eventMapper;
    private final EventSessionMapper eventSessionMapper;
    private final TicketTypeMapper ticketTypeMapper;
    private final EventBrowseService eventBrowseService;

    public EventService(EventMapper eventMapper,
                        EventSessionMapper eventSessionMapper,
                        TicketTypeMapper ticketTypeMapper,
                        EventBrowseService eventBrowseService) {
        this.eventMapper = eventMapper;
        this.eventSessionMapper = eventSessionMapper;
        this.ticketTypeMapper = ticketTypeMapper;
        this.eventBrowseService = eventBrowseService;
    }

    /**
     * 活动变更后清 C 端浏览缓存。
     *
     * <p>★ 2026-10-14：{@code EventBrowseService#evictCaches} 此前<b>全仓零调用</b>，
     * 缓存失效链路是断的。现在由本服务的写操作接上。
     *
     * <p><b>为什么失败只记日志不抛</b>：业务数据已经写成功了，
     * 此时因为「清缓存失败」而回滚整个事务是得不偿失的 ——
     * 缓存有 5 分钟 TTL 兜底，最多脏 5 分钟，不会永久脏读。
     *
     * <p><b>为什么下单/支付不走这里</b>：库存高频变化（每次下单都变），
     * 若每次都清缓存会让缓存彻底失效；且订单链路<b>刻意直查 DB</b>以保证成交价准确
     * （见 {@code EventBrowseService} 类注释）。那部分交给 TTL 自然过期。
     */
    private void evictBrowseCache(Long eventId) {
        if (eventId == null) {
            return;
        }
        try {
            eventBrowseService.evictCaches(eventId);
        } catch (Exception ex) {
            log.warn("清活动浏览缓存失败（业务写入已成功，等 TTL 过期即可）：eventId={}", eventId, ex);
        }
    }

    // ==================== 活动（EVT-01 ~ EVT-07） ====================

    /** EVT-01：活动分页（keyword 模糊标题；status/eventType/city 精确）。 */
    public Page<Event> pageEvents(String keyword, String status, String eventType,
                                  String city, PageQuery query) {
        LambdaQueryWrapper<Event> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(Event::getTitle, keyword);
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(Event::getStatus, status);
        }
        if (eventType != null && !eventType.isBlank()) {
            wrapper.eq(Event::getEventType, eventType);
        }
        if (city != null && !city.isBlank()) {
            wrapper.eq(Event::getCity, city);
        }
        wrapper.orderByDesc(Event::getSort).orderByDesc(Event::getId);
        return eventMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    public Event requireEvent(Long id) {
        Event event = eventMapper.selectById(id);
        if (event == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return event;
    }

    /** EVT-03：新增活动（DRAFT）。end_time 必须 > start_time。 */
    @Transactional
    public Long createEvent(Long operatorId, Event event) {
        validateTimeRange(event.getStartTime(), event.getEndTime());
        event.setStatus(Event.STATUS_DRAFT);
        event.setViewCount(0);
        if (event.getSort() == null) {
            event.setSort(0);
        }
        event.setCreatedBy(operatorId);
        event.setUpdatedBy(operatorId);
        eventMapper.insert(event);
        return event.getId();
    }

    /**
     * EVT-04：编辑活动。FINISHED 不可编辑（终态）；乐观锁。
     *
     * <p><b>★ 整表单全量提交，坐标为 {@code null} 即「清除」</b>：本接口的入参是
     * {@code EventSaveRequest}（title/coverUrl/时间都是必填的整表单），不存在
     * 「只改一个字段」的局部 PUT，故 {@code longitude}/{@code latitude} 为 null
     * 只可能来自「运营点了清除」或「从没选过点」两种意图一致的情况 ——
     * 把两者都当清除是安全的。<b>将来若新增局部更新端点，必须绕开本方法</b>，
     * 否则一个「只改标题」的请求会把坐标一起抹掉。
     *
     * <p><b>为什么要额外补一刀 UPDATE</b>：MyBatis-Plus 对实体字段默认
     * {@code NOT_NULL} 策略，{@code updateById(patch)} 会<b>静默跳过</b>值为 null
     * 的属性 —— 「清除坐标」因此永远不生效（与 {@code AdminAuthService#updateOwnProfile}
     * 清空头像同一类坑，那里也是改用 {@code LambdaUpdateWrapper} 显式 set）。
     * <b>顺序不能反</b>：必须 {@code updateById} 先成功（乐观锁已校验、行锁已持有），
     * 再补这条无版本条件的 UPDATE；反过来会因 version 已被 +1 而必冲突 50001。
     */
    @Transactional
    public void updateEvent(Long operatorId, Long id, Event patch, Long version) {
        Event event = requireEvent(id);
        if (Event.STATUS_FINISHED.equals(event.getStatus())) {
            throw new BizException(EventErrorCode.STATUS_NOT_ALLOWED);
        }
        LocalDateTime start = patch.getStartTime() != null ? patch.getStartTime() : event.getStartTime();
        LocalDateTime end = patch.getEndTime() != null ? patch.getEndTime() : event.getEndTime();
        validateTimeRange(start, end);
        patch.setId(id);
        patch.setStatus(null); // 状态只能走 publish / off-shelf
        patch.setVersion(version);
        patch.setUpdatedBy(operatorId);
        if (eventMapper.updateById(patch) == 0) {
            throw new BizException(CommonErrorCode.CONCURRENT_CONFLICT);
        }
        // 清除坐标：updateById 跳过了 null，这里显式 SET NULL。
        // 仅当「本次传了 null 且库里原本有值」才多花一条 UPDATE，避免无谓写放大。
        if (patch.getLongitude() == null && patch.getLatitude() == null
                && (event.getLongitude() != null || event.getLatitude() != null)) {
            eventMapper.update(null, Wrappers.<Event>lambdaUpdate()
                    .eq(Event::getId, id)
                    .set(Event::getLongitude, null)
                    .set(Event::getLatitude, null)
                    // wrapper 更新绕过 MetaObjectHandler，updatedAt 必须手工补
                    .set(Event::getUpdatedAt, LocalDateTime.now()));
        }
        // 标题/封面/时间/地址等都可能变了，C 端详情与列表需要立刻看到
        evictBrowseCache(id);
    }

    /** EVT-05：删除活动。有票种即拒绝（订单校验待 order 模块落地后补齐）；幂等。 */
    @Transactional
    public void deleteEvent(Long id) {
        Event event = eventMapper.selectById(id);
        if (event == null) {
            return; // 幂等：重复删除直接成功
        }
        Long ttCount = ticketTypeMapper.selectCount(
                new LambdaQueryWrapper<TicketType>().eq(TicketType::getEventId, id));
        if (ttCount != null && ttCount > 0) {
            throw new BizException(EventErrorCode.EVENT_IN_USE);
        }
        // TODO order 模块落地后：存在关联订单同样拒绝（41016）
        eventMapper.deleteById(id); // 逻辑删除；场次随活动仅逻辑保留（无物理级联）
        evictBrowseCache(id);
    }

    // 说明：createEvent / copyEvent 产出的是 DRAFT 活动，不进入 C 端 ON_SALE 列表、
    // 详情也不可见，因此**不需要**清缓存（清了也没有对应 key 可清）。

    // ==================== 活动复制（EVT-14，ADM-C08） ====================

    /**
     * EVT-14：复制活动（结构复制 + 库存归零 + 开售时间清空 + 新活动 DRAFT）。
     *
     * <p><b>字段级策略</b>（用户已冻结，逐字段照表执行）：
     * <ul>
     *   <li>活动主信息（标题/副标题/封面/类型/起止/城市/场馆/地址/经纬度/面积/详情/提示/公告/排序/备注）
     *       <b>整体照搬</b>；{@code title} 可被入参覆盖，省略时取 {@code 原标题 + "-副本"}；</li>
     *   <li>{@code status} 重置 {@code DRAFT}，{@code publishTime / offShelfTime} 置空，{@code viewCount} 归零；</li>
     *   <li>场次结构照搬，{@code eventId} 指向新活动；</li>
     *   <li>票种结构照搬，{@code sessionId} 重映射到新场次；{@code totalStock / soldStock / lockedStock /
     *       availableStock} 归零，{@code saleStartTime / saleEndTime} 置空，{@code status} 重置 {@code DRAFT}；</li>
     *   <li>{@code createdBy / updatedBy} 一律记为操作人。</li>
     * </ul>
     *
     * <p>新活动不继承源活动的上下架状态与浏览量（未上架）；由人工确认后另行开售。
     *
     * @param operatorId    操作人（admin_user.id）
     * @param sourceEventId 源活动 ID（不存在抛 40050）
     * @param newTitle      新活动标题（可空 = 原标题 + "-副本"）
     * @return 复制结果（新活动 id / title / status / 场次数 / 票种数）
     */
    @Transactional
    public EventCopyResult copyEvent(Long operatorId, Long sourceEventId, String newTitle) {
        Event source = requireEvent(sourceEventId);

        Event copy = new Event();
        copy.setTitle(newTitle == null || newTitle.isBlank()
                ? source.getTitle() + "-副本" : newTitle.trim());
        copy.setSubtitle(source.getSubtitle());
        copy.setCoverUrl(source.getCoverUrl());
        copy.setEventType(source.getEventType());
        copy.setStartTime(source.getStartTime());
        copy.setEndTime(source.getEndTime());
        copy.setCity(source.getCity());
        copy.setVenue(source.getVenue());
        copy.setAddress(source.getAddress());
        copy.setLongitude(source.getLongitude());
        copy.setLatitude(source.getLatitude());
        copy.setArea(source.getArea());
        copy.setDetailRich(source.getDetailRich());
        copy.setRuleTips(source.getRuleTips());
        copy.setAnnouncement(source.getAnnouncement());
        copy.setSort(source.getSort());
        copy.setRemark(source.getRemark());
        // 重置：未上架、无发布/下架时间、浏览量归零
        copy.setStatus(Event.STATUS_DRAFT);
        copy.setPublishTime(null);
        copy.setOffShelfTime(null);
        copy.setViewCount(0);
        copy.setCreatedBy(operatorId);
        copy.setUpdatedBy(operatorId);
        eventMapper.insert(copy);
        Long newEventId = copy.getId();

        // 场次：结构照搬，记录旧 id → 新 id 映射
        List<EventSession> sourceSessions = eventSessionMapper.selectList(
                new LambdaQueryWrapper<EventSession>()
                        .eq(EventSession::getEventId, sourceEventId)
                        .orderByAsc(EventSession::getSort)
                        .orderByAsc(EventSession::getId));
        Map<Long, Long> sessionIdMap = new HashMap<>();
        for (EventSession src : sourceSessions) {
            EventSession session = new EventSession();
            session.setEventId(newEventId);
            session.setSessionName(src.getSessionName());
            session.setSessionDate(src.getSessionDate());
            session.setStartTime(src.getStartTime());
            session.setEndTime(src.getEndTime());
            session.setCapacity(src.getCapacity());
            session.setCheckinRule(src.getCheckinRule());
            session.setCheckinStartTime(src.getCheckinStartTime());
            session.setCheckinEndTime(src.getCheckinEndTime());
            session.setEntryLimitDefault(src.getEntryLimitDefault());
            session.setStatus(src.getStatus());
            session.setSort(src.getSort());
            session.setCreatedBy(operatorId);
            session.setUpdatedBy(operatorId);
            eventSessionMapper.insert(session);
            if (src.getId() != null) {
                sessionIdMap.put(src.getId(), session.getId());
            }
        }

        // 票种：结构照搬，sessionId 重映射；库存归零、开售时间清空、状态 DRAFT
        List<TicketType> sourceTicketTypes = ticketTypeMapper.selectList(
                new LambdaQueryWrapper<TicketType>()
                        .eq(TicketType::getEventId, sourceEventId)
                        .orderByAsc(TicketType::getSort)
                        .orderByAsc(TicketType::getId));
        for (TicketType src : sourceTicketTypes) {
            TicketType ticketType = new TicketType();
            ticketType.setEventId(newEventId);
            ticketType.setSessionId(src.getSessionId() == null ? null : sessionIdMap.get(src.getSessionId()));
            ticketType.setSessionBindType(src.getSessionBindType());
            ticketType.setName(src.getName());
            ticketType.setTicketCategory(src.getTicketCategory());
            ticketType.setPrice(src.getPrice());
            ticketType.setOriginalPrice(src.getOriginalPrice());
            ticketType.setPriceDesc(src.getPriceDesc());
            ticketType.setEntryLimit(src.getEntryLimit());
            ticketType.setLimitPerOrder(src.getLimitPerOrder());
            ticketType.setLimitPerIdcard(src.getLimitPerIdcard());
            ticketType.setLimitPerUser(src.getLimitPerUser());
            ticketType.setLimitScope(src.getLimitScope());
            ticketType.setRefundRollbackStock(src.getRefundRollbackStock());
            ticketType.setDescription(src.getDescription());
            ticketType.setPurchaseNotice(src.getPurchaseNotice());
            ticketType.setSort(src.getSort());
            // 重置：库存归零、开售时间清空、状态 DRAFT
            ticketType.setTotalStock(0);
            ticketType.setSoldStock(0);
            ticketType.setLockedStock(0);
            ticketType.setAvailableStock(0);
            ticketType.setSaleStartTime(null);
            ticketType.setSaleEndTime(null);
            ticketType.setStatus(TicketType.STATUS_DRAFT);
            ticketType.setCreatedBy(operatorId);
            ticketType.setUpdatedBy(operatorId);
            ticketTypeMapper.insert(ticketType);
        }

        return new EventCopyResult(newEventId, copy.getTitle(), Event.STATUS_DRAFT,
                sourceSessions.size(), sourceTicketTypes.size());
    }

    /** EVT-06：上架。至少 1 场次 + 1 票种；幂等；审核门槛见类注释。 */
    @Transactional
    public Event publish(Long id) {
        Event event = requireEvent(id);
        if (Event.STATUS_ON_SALE.equals(event.getStatus())) {
            return event; // 幂等
        }
        if (!Event.STATUS_DRAFT.equals(event.getStatus())
                && !Event.STATUS_OFF_SHELF.equals(event.getStatus())
                && !Event.STATUS_PENDING_REVIEW.equals(event.getStatus())) {
            throw new BizException(EventErrorCode.STATUS_NOT_ALLOWED);
        }
        if (Event.STATUS_OFF_SHELF.equals(event.getStatus())
                && event.getEndTime() != null
                && event.getEndTime().isBefore(LocalDateTime.now())) {
            throw new BizException(EventErrorCode.STATUS_NOT_ALLOWED);
        }
        requirePublishableParts(id); // 41011：至少 1 个启用场次 + 1 个未停售票种
        event.setStatus(Event.STATUS_ON_SALE);
        event.setPublishTime(LocalDateTime.now());
        event.setOffShelfTime(null);
        eventMapper.updateById(event);
        // 上架后活动立即进入 C 端 ON_SALE 列表，必须让列表缓存失效
        evictBrowseCache(id);
        return event;
    }

    /** EVT-07：下架。仅 ON_SALE 可下架；reason 必填留痕。 */
    @Transactional
    public Event offShelf(Long id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BizException(40002, "下架原因必填");
        }
        Event event = requireEvent(id);
        if (!Event.STATUS_ON_SALE.equals(event.getStatus())) {
            throw new BizException(EventErrorCode.STATUS_NOT_ALLOWED);
        }
        event.setStatus(Event.STATUS_OFF_SHELF);
        event.setOffShelfTime(LocalDateTime.now());
        event.setRemark(appendReason(event.getRemark(), "【下架】" + reason));
        eventMapper.updateById(event);
        // 下架后应立即从 C 端列表消失（但详情仍可见，用于已购票用户查看）
        evictBrowseCache(id);
        return event;
    }

    // ==================== 场次（EVT-08 ~ EVT-11） ====================

    /** EVT-08：场次列表（sort 升序）。 */
    public List<EventSession> listSessions(Long eventId) {
        requireEvent(eventId);
        return eventSessionMapper.selectList(
                new LambdaQueryWrapper<EventSession>()
                        .eq(EventSession::getEventId, eventId)
                        .orderByAsc(EventSession::getSort)
                        .orderByAsc(EventSession::getId));
    }

    /** EVT-09：新增场次。(event_id, session_date, session_name) 唯一。 */
    @Transactional
    public Long createSession(Long operatorId, Long eventId, EventSession session) {
        requireEvent(eventId);
        session.setEventId(eventId);
        validateSession(session, null);
        if (session.getStatus() == null || session.getStatus().isBlank()) {
            session.setStatus(EventSession.STATUS_ENABLED);
        }
        if (session.getSort() == null) {
            session.setSort(0);
        }
        if (session.getEntryLimitDefault() == null) {
            session.setEntryLimitDefault(1);
        }
        session.setCreatedBy(operatorId);
        session.setUpdatedBy(operatorId);
        eventSessionMapper.insert(session);
        // 场次列表/详情都内嵌场次，新增后必须失效
        evictBrowseCache(eventId);
        return session.getId();
    }

    /** EVT-10：编辑场次（乐观锁）。 */
    @Transactional
    public void updateSession(Long operatorId, Long sessionId, EventSession patch, Long version) {
        EventSession session = requireSession(sessionId);
        patch.setId(sessionId);
        patch.setEventId(session.getEventId());
        validateSession(patch, sessionId);
        patch.setVersion(version);
        patch.setUpdatedBy(operatorId);
        if (eventSessionMapper.updateById(patch) == 0) {
            throw new BizException(CommonErrorCode.CONCURRENT_CONFLICT);
        }
        // 场次时间/容量变更会影响详情页与票种 soldOut 推导，必须失效
        evictBrowseCache(session.getEventId());
    }

    /** EVT-11：删除场次。有票种绑定即拒绝；无引用物理语义的逻辑删除。 */
    @Transactional
    public void deleteSession(Long sessionId) {
        EventSession session = requireSession(sessionId);
        Long bound = ticketTypeMapper.selectCount(
                new LambdaQueryWrapper<TicketType>().eq(TicketType::getSessionId, sessionId));
        if (bound != null && bound > 0) {
            throw new BizException(EventErrorCode.EVENT_IN_USE);
        }
        eventSessionMapper.deleteById(sessionId); // 逻辑删除
        evictBrowseCache(session.getEventId());
    }

    // ==================== 活动审核（EVT-12 / EVT-13，ADM-C07） ====================

    /**
     * EVT-12：提交内部审核。仅 {@code DRAFT} 可提交（非 DRAFT → 41024）；
     * 且必须已具备上架的最小配置（≥1 启用场次 + ≥1 未停售票种，否则 41011），
     * 避免把残缺稿推给审核人。提交后进入 {@code PENDING_REVIEW}。
     *
     * <p><b>幂等</b>：已处于 {@code PENDING_REVIEW} 的活动直接返回当前对象。
     *
     * <p><b>留痕取舍</b>：{@code event} 表没有审核专用列（不擅自改 DDL），
     * 因此审核过程写入 {@code event.remark} 追加行，完整链路以
     * {@code admin_operation_log}（写接口强制挂 @OperationLog）为准。
     */
    @Transactional
    public Event submitReview(Long operatorId, Long id, String remark) {
        Event event = requireEvent(id);
        if (Event.STATUS_PENDING_REVIEW.equals(event.getStatus())) {
            return event; // 幂等
        }
        if (!Event.STATUS_DRAFT.equals(event.getStatus())) {
            throw new BizException(EventErrorCode.REVIEW_STATUS_NOT_ALLOWED);
        }
        requirePublishableParts(id);
        event.setStatus(Event.STATUS_PENDING_REVIEW);
        event.setRemark(appendReason(event.getRemark(), reviewRemark("提交审核", operatorId, remark)));
        event.setUpdatedBy(operatorId);
        eventMapper.updateById(event);
        return event;
    }

    /**
     * EVT-13：活动审核（仅超管，权限见 V3 迁移说明）。
     *
     * <p>通过 → {@code ON_SALE}（走与 EVT-06 相同的配置校验，41011）并记录上架时间；
     * 驳回 → 退回 {@code DRAFT}，且 {@code opinion} 必填（41025）。
     * 非 {@code PENDING_REVIEW} 状态不可审核（41020）。
     */
    @Transactional
    public Event review(Long operatorId, Long id, boolean approved, String opinion) {
        Event event = requireEvent(id);
        if (!Event.STATUS_PENDING_REVIEW.equals(event.getStatus())) {
            throw new BizException(EventErrorCode.STATUS_NOT_ALLOWED);
        }
        if (approved) {
            requirePublishableParts(id);
            event.setStatus(Event.STATUS_ON_SALE);
            event.setPublishTime(LocalDateTime.now());
            event.setOffShelfTime(null);
            event.setRemark(appendReason(event.getRemark(), reviewRemark("审核通过", operatorId, opinion)));
        } else {
            if (opinion == null || opinion.isBlank()) {
                throw new BizException(EventErrorCode.REVIEW_REJECT_REASON_REQUIRED);
            }
            event.setStatus(Event.STATUS_DRAFT);
            event.setRemark(appendReason(event.getRemark(), reviewRemark("审核驳回", operatorId, opinion)));
        }
        event.setUpdatedBy(operatorId);
        eventMapper.updateById(event);
        // 审核通过会直接置 ON_SALE（进入 C 端列表），驳回退回 DRAFT —— 两种都要失效
        evictBrowseCache(id);
        return event;
    }

    // ==================== 内部工具 ====================

    /** 上架前置：至少 1 个启用场次 + 1 个未停售票种（41011）。 */
    private void requirePublishableParts(Long eventId) {
        Long sessionCount = eventSessionMapper.selectCount(
                new LambdaQueryWrapper<EventSession>()
                        .eq(EventSession::getEventId, eventId)
                        .eq(EventSession::getStatus, EventSession.STATUS_ENABLED));
        Long ttCount = ticketTypeMapper.selectCount(
                new LambdaQueryWrapper<TicketType>()
                        .eq(TicketType::getEventId, eventId)
                        .ne(TicketType::getStatus, TicketType.STATUS_OFF_SHELF));
        if (sessionCount == null || sessionCount < 1 || ttCount == null || ttCount < 1) {
            throw new BizException(EventErrorCode.PUBLISH_MISSING_PARTS);
        }
    }

    private void validateTimeRange(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null || !end.isAfter(start)) {
            throw new BizException(EventErrorCode.SESSION_INVALID);
        }
    }

    private EventSession requireSession(Long sessionId) {
        EventSession session = eventSessionMapper.selectById(sessionId);
        if (session == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return session;
    }

    private void validateSession(EventSession session, Long excludeId) {
        if (session.getSessionName() == null || session.getSessionName().isBlank()
                || session.getSessionDate() == null) {
            throw new BizException(EventErrorCode.SESSION_INVALID);
        }
        // (event_id, session_date, session_name) 唯一
        Long dup = eventSessionMapper.selectCount(
                new LambdaQueryWrapper<EventSession>()
                        .eq(EventSession::getEventId, session.getEventId())
                        .eq(EventSession::getSessionDate, session.getSessionDate())
                        .eq(EventSession::getSessionName, session.getSessionName())
                        .ne(excludeId != null, EventSession::getId, excludeId));
        if (dup != null && dup > 0) {
            throw new BizException(EventErrorCode.SESSION_INVALID);
        }
        // 起止时间（可空；填了就必须 end > start）
        if (session.getStartTime() != null && session.getEndTime() != null
                && !session.getEndTime().isAfter(session.getStartTime())) {
            throw new BizException(EventErrorCode.SESSION_INVALID);
        }
        // TIME_WINDOW 必须配检票时间窗
        if (EventSession.RULE_TIME_WINDOW.equals(session.getCheckinRule())
                && (session.getCheckinStartTime() == null || session.getCheckinEndTime() == null)) {
            throw new BizException(EventErrorCode.SESSION_INVALID);
        }
    }

    /**
     * event.remark 列长上限（V1__baseline.sql：{@code VARCHAR(255)}，基线不可改）。
     * 留痕追加必须遵守，否则第三笔起必然 1406 Data too long。
     */
    private static final int REMARK_MAX_LEN = 255;

    /**
     * 追加留痕（下架原因 / 审核流转）到 {@code event.remark}。
     *
     * <p><b>为什么要截断</b>：remark 是 VARCHAR(255)，而「提交审核 → 驳回 →
     * 再提交 → 通过」一轮就会写 4 笔，每笔含时间戳 + 19 位雪花 operatorId，
     * 三笔起必然溢出（实测 1406 Data too long，审核通过路径直接 500）。
     * 完整审计链在 {@code admin_operation_log}（含 request_params），
     * remark 只是人读便利，故超长时<b>从最旧条目起丢弃、保留最新</b>。
     */
    private String appendReason(String remark, String entry) {
        if (entry == null || entry.isBlank()) {
            return remark;
        }
        if (entry.length() > REMARK_MAX_LEN) {
            return entry.substring(0, REMARK_MAX_LEN);
        }
        if (remark == null || remark.isBlank()) {
            return entry;
        }
        String merged = remark + "\n" + entry;
        if (merged.length() <= REMARK_MAX_LEN) {
            return merged;
        }
        // 从最旧条目开始丢，直到放得下；保证最新一条始终完整
        String[] lines = merged.split("\n", -1);
        ArrayDeque<String> kept = new ArrayDeque<>();
        int total = 0;
        for (int i = lines.length - 1; i >= 0; i--) {
            int cost = lines[i].length() + (kept.isEmpty() ? 0 : 1);
            if (total + cost > REMARK_MAX_LEN) {
                break;
            }
            kept.addFirst(lines[i]);
            total += cost;
        }
        return String.join("\n", kept);
    }

    /**
     * 审核留痕文案（{@code event} 无审核专用列，故落到 remark）。
     * 形如：{@code 【提交审核】2026-09-29 10:11:12 by 1001：意见}。
     */
    private String reviewRemark(String stage, Long operatorId, String opinion) {
        String head = "【" + stage + "】" + LocalDateTime.now() + " by " + operatorId;
        return opinion == null || opinion.isBlank() ? head : head + "：" + opinion;
    }

    /** 供 TicketTypeService 使用的日期归属查询（场次日期列表）。 */
    public List<LocalDate> sessionDatesOf(Long eventId) {
        return eventSessionMapper.selectList(
                        new LambdaQueryWrapper<EventSession>().eq(EventSession::getEventId, eventId))
                .stream().map(EventSession::getSessionDate).toList();
    }
}
