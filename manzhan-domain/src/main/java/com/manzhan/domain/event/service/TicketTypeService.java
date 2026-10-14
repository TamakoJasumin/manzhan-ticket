package com.manzhan.domain.event.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.entity.EventSession;
import com.manzhan.domain.event.entity.StockAdjustLog;
import com.manzhan.domain.event.entity.TicketType;
import com.manzhan.domain.event.error.EventErrorCode;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.event.mapper.EventSessionMapper;
import com.manzhan.domain.event.mapper.StockAdjustLogMapper;
import com.manzhan.domain.event.mapper.TicketTypeMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 票种与库存领域服务（TT-01 ~ TT-10，ADM-D01 ~ D06）。
 *
 * <p>TT-09（排序调整）与 TT-10（批量开售/停售/改价/排序）的单条原子操作在本服务，
 * 批量编排（逐条执行、不整批回滚）在 {@code TicketTypeController} —— 与契约
 * 「逐条返回结果」口径一致：每条的失败以 {@code BizException} 形式冒泡到编排层。
 *
 * <p><b>库存纪律</b>（BR-STK-006/007/008）：total_stock 只能经
 * {@link #stockAdjust} 调整（必写流水）；编辑接口不允许改 total_stock；
 * 任何调整后必须满足 total ≥ sold 且 available = total - sold - locked ≥ 0。
 */
@Service
public class TicketTypeService {

    private static final Logger log = LoggerFactory.getLogger(TicketTypeService.class);

    private final TicketTypeMapper ticketTypeMapper;
    private final EventMapper eventMapper;
    private final EventSessionMapper eventSessionMapper;
    private final StockAdjustLogMapper stockAdjustLogMapper;
    private final EventBrowseService eventBrowseService;

    public TicketTypeService(TicketTypeMapper ticketTypeMapper,
                             EventMapper eventMapper,
                             EventSessionMapper eventSessionMapper,
                             StockAdjustLogMapper stockAdjustLogMapper,
                             EventBrowseService eventBrowseService) {
        this.ticketTypeMapper = ticketTypeMapper;
        this.eventMapper = eventMapper;
        this.eventSessionMapper = eventSessionMapper;
        this.stockAdjustLogMapper = stockAdjustLogMapper;
        this.eventBrowseService = eventBrowseService;
    }

    /**
     * 票种变更后清 C 端浏览缓存（★ 2026-10-14：接上此前全仓零调用的
     * {@code EventBrowseService#evictCaches}）。
     *
     * <p>失败只记日志不抛：业务数据已写成功，不能因为清缓存失败而回滚；
     * 5 分钟 TTL 是最终兜底。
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

    // ==================== 查询（TT-01/02/07） ====================

    /** TT-01：票种分页（eventId/sessionId/keyword/status/ticketCategory）。 */
    public Page<TicketType> pageTicketTypes(Long eventId, Long sessionId, String keyword,
                                            String status, String ticketCategory, PageQuery query) {
        LambdaQueryWrapper<TicketType> wrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            wrapper.eq(TicketType::getEventId, eventId);
        }
        if (sessionId != null) {
            wrapper.eq(TicketType::getSessionId, sessionId);
        }
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(TicketType::getName, keyword);
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(TicketType::getStatus, status);
        }
        if (ticketCategory != null && !ticketCategory.isBlank()) {
            wrapper.eq(TicketType::getTicketCategory, ticketCategory);
        }
        wrapper.orderByAsc(TicketType::getSort).orderByDesc(TicketType::getId);
        return ticketTypeMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    public TicketType requireTicketType(Long id) {
        TicketType tt = ticketTypeMapper.selectById(id);
        if (tt == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return tt;
    }

    /** TT-07：库存调整流水分页（仅追加、不可删除）。 */
    public Page<StockAdjustLog> pageStockLogs(Long ticketTypeId, Long eventId, String adjustType,
                                              String source, Long operatorId,
                                              LocalDateTime startTime, LocalDateTime endTime,
                                              PageQuery query) {
        LambdaQueryWrapper<StockAdjustLog> wrapper = new LambdaQueryWrapper<>();
        if (ticketTypeId != null) {
            wrapper.eq(StockAdjustLog::getTicketTypeId, ticketTypeId);
        }
        if (eventId != null) {
            wrapper.eq(StockAdjustLog::getEventId, eventId);
        }
        if (adjustType != null && !adjustType.isBlank()) {
            wrapper.eq(StockAdjustLog::getAdjustType, adjustType);
        }
        if (source != null && !source.isBlank()) {
            wrapper.eq(StockAdjustLog::getSource, source);
        }
        if (operatorId != null) {
            wrapper.eq(StockAdjustLog::getOperatorId, operatorId);
        }
        if (startTime != null) {
            wrapper.ge(StockAdjustLog::getOperateTime, startTime);
        }
        if (endTime != null) {
            wrapper.le(StockAdjustLog::getOperateTime, endTime);
        }
        wrapper.orderByDesc(StockAdjustLog::getOperateTime).orderByDesc(StockAdjustLog::getId);
        return stockAdjustLogMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    // ==================== 票种 CRUD（TT-03/04/05/08） ====================

    /**
     * TT-03：新增票种（DRAFT）。
     * 校验：活动存在；SINGLE_SESSION 必须绑场次且场次属同活动；
     * 名称 (event_id, session_id, name) 唯一；sale_start < sale_end；price ≥ 0。
     */
    @Transactional
    public Long createTicketType(Long operatorId, TicketType tt) {
        requireEventExists(tt.getEventId());
        validateAndNormalize(tt, null);
        tt.setStatus(TicketType.STATUS_DRAFT);
        tt.setSoldStock(0);
        tt.setLockedStock(0);
        tt.setAvailableStock(tt.getTotalStock() == null ? 0 : tt.getTotalStock());
        if (tt.getLimitPerOrder() == null) {
            tt.setLimitPerOrder(6);
        }
        if (tt.getLimitPerIdcard() == null) {
            tt.setLimitPerIdcard(1);
        }
        if (tt.getLimitScope() == null || tt.getLimitScope().isBlank()) {
            tt.setLimitScope(TicketType.SCOPE_PER_TICKET_TYPE);
        }
        if (tt.getRefundRollbackStock() == null) {
            tt.setRefundRollbackStock(true);
        }
        if (tt.getSort() == null) {
            tt.setSort(0);
        }
        tt.setCreatedBy(operatorId);
        tt.setUpdatedBy(operatorId);
        ticketTypeMapper.insert(tt);
        return tt.getId();
    }

    /** TT-04：编辑票种。total_stock 不允许经此接口修改（必须走库存调整留痕）。 */
    @Transactional
    public void updateTicketType(Long operatorId, Long id, TicketType patch, Long version) {
        TicketType tt = requireTicketType(id);
        if (patch.getTotalStock() != null && !patch.getTotalStock().equals(tt.getTotalStock())) {
            // 显式拒绝走后门改库存（契约 TT-04：必须走 API-TT-06 以留痕）
            throw new BizException(40002, "总库存不允许通过编辑修改，请使用库存调整");
        }
        patch.setId(id);
        patch.setEventId(tt.getEventId()); // eventId 不可改
        validateAndNormalize(patch, id);
        patch.setVersion(version);
        patch.setUpdatedBy(operatorId);
        if (ticketTypeMapper.updateById(patch) == 0) {
            throw new BizException(CommonErrorCode.CONCURRENT_CONFLICT);
        }
        evictBrowseCache(tt.getEventId());
    }

    /** TT-05：状态变更（开售/停售/回草稿）。开售需活动已上架；幂等。 */
    @Transactional
    public TicketType changeStatus(Long id, String status, String reason) {
        TicketType tt = requireTicketType(id);
        if (status.equals(tt.getStatus())) {
            return tt; // 幂等
        }
        if (TicketType.STATUS_ON_SALE.equals(status)) {
            Event event = eventMapper.selectById(tt.getEventId());
            if (event == null || !Event.STATUS_ON_SALE.equals(event.getStatus())) {
                // 上架需活动已上架（契约 TT-05 前置条件）
                throw new BizException(EventErrorCode.STATUS_NOT_ALLOWED);
            }
        }
        tt.setStatus(status);
        if (reason != null && !reason.isBlank()) {
            String entry = "【" + status + "】" + reason;
            tt.setDescription(tt.getDescription() == null || tt.getDescription().isBlank()
                    ? entry : tt.getDescription() + "\n" + entry);
        }
        ticketTypeMapper.updateById(tt);
        // 开售/停售直接影响 C 端可售票种，必须立即失效
        evictBrowseCache(tt.getEventId());
        return tt;
    }

    /**
     * TT-09：排序调整（C 端票种标签展示顺序，值大者靠前）。
     *
     * <p>排序是纯展示属性、不改库存也不影响已生成订单，故不需要乐观锁，
     * 以「最后写入生效」为准；记录不存在由 {@link #requireTicketType} 抛 40050。
     */
    @Transactional
    public TicketType changeSort(Long operatorId, Long id, Integer sort) {
        if (sort == null) {
            throw new BizException(40002, "排序值必填");
        }
        TicketType tt = requireTicketType(id);
        tt.setSort(sort);
        tt.setUpdatedBy(operatorId);
        ticketTypeMapper.updateById(tt);
        // 排序即 C 端票种标签展示顺序，必须失效
        evictBrowseCache(tt.getEventId());
        return tt;
    }

    /**
     * TT-10（改价单条原子）：修改票种单价（单位「分」）。
     *
     * <p>规则：价格必传且 ≥ 0（41013）；划线价 {@code original_price} 不随之联动，
     * 避免出现「原价 < 现价」的倒挂由调用方自行决定是否同步调整；
     * 已生成订单的金额快照不受影响（order_item.unit_price 是快照）。
     */
    @Transactional
    public TicketType changePrice(Long operatorId, Long id, Long price, String reason) {
        if (price == null || price < 0) {
            throw new BizException(EventErrorCode.PRICE_INVALID);
        }
        TicketType tt = requireTicketType(id);
        tt.setPrice(price);
        if (reason != null && !reason.isBlank()) {
            String entry = "【改价】" + price / 100.0 + "元：" + reason;
            tt.setDescription(tt.getDescription() == null || tt.getDescription().isBlank()
                    ? entry : tt.getDescription() + "\n" + entry);
        }
        tt.setUpdatedBy(operatorId);
        ticketTypeMapper.updateById(tt);
        // 改价是高影响操作：C 端缓存里的旧价必须立刻失效
        evictBrowseCache(tt.getEventId());
        return tt;
    }

    /** TT-08：场次绑定。SINGLE_SESSION 必填 sessionId 且属同活动；EVENT_WIDE 置空。 */
    @Transactional
    public void bindSession(Long operatorId, Long id, String sessionBindType, Long sessionId,
                            Long version) {
        TicketType tt = requireTicketType(id);
        if (TicketType.BIND_SINGLE_SESSION.equals(sessionBindType)) {
            if (sessionId == null) {
                throw new BizException(EventErrorCode.SESSION_INVALID);
            }
            EventSession session = eventSessionMapper.selectById(sessionId);
            if (session == null || !session.getEventId().equals(tt.getEventId())) {
                throw new BizException(EventErrorCode.SESSION_INVALID);
            }
            tt.setSessionId(sessionId);
        } else if (TicketType.BIND_EVENT_WIDE.equals(sessionBindType)) {
            tt.setSessionId(null);
        } else {
            throw new BizException(EventErrorCode.SESSION_INVALID);
        }
        tt.setSessionBindType(sessionBindType);
        tt.setVersion(version);
        tt.setUpdatedBy(operatorId);
        if (ticketTypeMapper.updateById(tt) == 0) {
            throw new BizException(CommonErrorCode.CONCURRENT_CONFLICT);
        }
        // 场次绑定关系变化会影响详情页与场次列表的票种聚合，必须失效
        evictBrowseCache(tt.getEventId());
    }

    // ==================== 库存调整（TT-06，★ 必写流水） ====================

    /**
     * TT-06：库存调整（INCREASE / DECREASE / SET），MANUAL 来源，必写流水。
     * 约束：reason 必填；调整后 total ≥ sold 且 available ≥ 0；乐观锁。
     */
    @Transactional
    public StockAdjustLog stockAdjust(Long operatorId, String operatorName, Long id,
                                      String adjustType, Integer changeValue, String reason,
                                      Long version) {
        if (reason == null || reason.isBlank()) {
            throw new BizException(EventErrorCode.STOCK_REASON_REQUIRED);
        }
        TicketType tt = requireTicketType(id);
        if (version != null && !version.equals(tt.getVersion())) {
            throw new BizException(EventErrorCode.STOCK_CONCURRENT_CONFLICT);
        }
        int beforeTotal = tt.getTotalStock();
        int beforeAvailable = tt.getAvailableStock();
        int afterTotal;
        switch (adjustType) {
            case StockAdjustLog.TYPE_INCREASE -> {
                if (changeValue == null || changeValue <= 0) {
                    throw new BizException(EventErrorCode.AVAILABLE_STOCK_NEGATIVE);
                }
                afterTotal = beforeTotal + changeValue;
            }
            case StockAdjustLog.TYPE_DECREASE -> {
                if (changeValue == null || changeValue <= 0) {
                    throw new BizException(EventErrorCode.AVAILABLE_STOCK_NEGATIVE);
                }
                afterTotal = beforeTotal - changeValue;
            }
            case StockAdjustLog.TYPE_SET -> {
                if (changeValue == null || changeValue < 0) {
                    throw new BizException(EventErrorCode.AVAILABLE_STOCK_NEGATIVE);
                }
                afterTotal = changeValue;
            }
            default -> throw new BizException(EventErrorCode.STOCK_BELOW_SOLD);
        }
        if (afterTotal < tt.getSoldStock()) {
            throw new BizException(EventErrorCode.STOCK_BELOW_SOLD);
        }
        int afterAvailable = beforeAvailable + (afterTotal - beforeTotal);
        if (afterAvailable < 0) {
            throw new BizException(EventErrorCode.AVAILABLE_STOCK_NEGATIVE);
        }

        // 乐观锁扣减（@Version 生效条件：实体带 version 更新）
        tt.setTotalStock(afterTotal);
        tt.setAvailableStock(afterAvailable);
        tt.setVersion(version != null ? version : tt.getVersion());
        tt.setUpdatedBy(operatorId);
        if (ticketTypeMapper.updateById(tt) == 0) {
            throw new BizException(EventErrorCode.STOCK_CONCURRENT_CONFLICT);
        }

        // ★ 必写流水（仅追加）
        StockAdjustLog log = new StockAdjustLog();
        log.setTicketTypeId(tt.getId());
        log.setTicketTypeName(tt.getName());
        log.setEventId(tt.getEventId());
        log.setSessionId(tt.getSessionId());
        log.setAdjustType(adjustType);
        log.setSource(StockAdjustLog.SOURCE_MANUAL);
        log.setBeforeTotalStock(beforeTotal);
        log.setAfterTotalStock(afterTotal);
        log.setBeforeLockedStock(tt.getLockedStock());
        log.setAfterLockedStock(tt.getLockedStock());
        log.setBeforeAvailableStock(beforeAvailable);
        log.setAfterAvailableStock(afterAvailable);
        log.setChangeValue(afterTotal - beforeTotal);
        log.setReason(reason);
        log.setOperatorId(operatorId);
        log.setOperatorName(operatorName);
        log.setOperateTime(LocalDateTime.now());
        stockAdjustLogMapper.insert(log);
        // 运营手动调库存后，C 端「可售 / 售罄」的展示必须立刻刷新
        // （注意：此处不能写 log.warn —— 本方法内的 log 是上面那个 StockAdjustLog 局部变量）
        evictBrowseCache(tt.getEventId());
        return log;
    }

    // ==================== 内部工具 ====================

    private void requireEventExists(Long eventId) {
        if (eventId == null || eventMapper.selectById(eventId) == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
    }

    /** TT-03/04 公共校验与语义归一（sessionBindType 与 sessionId 一致性等）。 */
    private void validateAndNormalize(TicketType tt, Long excludeId) {
        if (tt.getName() == null || tt.getName().isBlank()) {
            throw new BizException(EventErrorCode.TICKET_TYPE_NAME_DUP);
        }
        // 场次绑定语义一致性
        if (TicketType.BIND_SINGLE_SESSION.equals(tt.getSessionBindType())) {
            if (tt.getSessionId() == null) {
                throw new BizException(EventErrorCode.SESSION_INVALID);
            }
            EventSession session = eventSessionMapper.selectById(tt.getSessionId());
            if (session == null || !session.getEventId().equals(tt.getEventId())) {
                throw new BizException(EventErrorCode.SESSION_INVALID);
            }
        } else if (TicketType.BIND_EVENT_WIDE.equals(tt.getSessionBindType())) {
            tt.setSessionId(null);
        } else {
            throw new BizException(EventErrorCode.SESSION_INVALID);
        }
        // 名称唯一：(event_id, session_id, name)，session_id NULL 视为一致（代码层比对）
        Long dup = ticketTypeMapper.selectCount(
                new LambdaQueryWrapper<TicketType>()
                        .eq(TicketType::getEventId, tt.getEventId())
                        .eq(tt.getSessionId() != null, TicketType::getSessionId, tt.getSessionId())
                        .isNull(tt.getSessionId() == null, TicketType::getSessionId)
                        .eq(TicketType::getName, tt.getName())
                        .ne(excludeId != null, TicketType::getId, excludeId));
        if (dup != null && dup > 0) {
            throw new BizException(EventErrorCode.TICKET_TYPE_NAME_DUP);
        }
        // 价格与时间（BR-VAL-047）
        if (tt.getPrice() == null || tt.getPrice() < 0) {
            throw new BizException(EventErrorCode.PRICE_INVALID);
        }
        if (tt.getSaleStartTime() != null && tt.getSaleEndTime() != null
                && !tt.getSaleEndTime().isAfter(tt.getSaleStartTime())) {
            throw new BizException(EventErrorCode.SALE_TIME_INVALID);
        }
        // 限购口径三值（已裁决 PER_TICKET_TYPE 为默认）
        if (tt.getLimitScope() != null && !TicketType.SCOPE_PER_EVENT.equals(tt.getLimitScope())
                && !TicketType.SCOPE_PER_SESSION.equals(tt.getLimitScope())
                && !TicketType.SCOPE_PER_TICKET_TYPE.equals(tt.getLimitScope())) {
            throw new BizException(40002, "limitScope 取值非法");
        }
        // 类别二值（NORMAL / VIP，媒体/嘉宾走 pass 通道）
        if (tt.getTicketCategory() != null && !TicketType.CATEGORY_NORMAL.equals(tt.getTicketCategory())
                && !TicketType.CATEGORY_VIP.equals(tt.getTicketCategory())) {
            throw new BizException(40002, "ticketCategory 仅支持 NORMAL / VIP");
        }
    }
}
