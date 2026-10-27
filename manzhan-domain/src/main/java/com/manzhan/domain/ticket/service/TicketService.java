package com.manzhan.domain.ticket.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.entity.EventSession;
import com.manzhan.domain.event.entity.TicketType;
import com.manzhan.domain.event.mapper.EventSessionMapper;
import com.manzhan.domain.event.mapper.TicketTypeMapper;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.mapper.OrderMapper;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.entity.TransferRecord;
import com.manzhan.domain.ticket.entity.VerifyRecord;
import com.manzhan.domain.ticket.error.TicketErrorCode;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import com.manzhan.domain.ticket.mapper.TransferRecordMapper;
import com.manzhan.domain.ticket.mapper.VerifyRecordMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.manzhan.common.constant.GlobalConstants;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * 票券管理领域服务（TKT-01 ~ TKT-05，ADM-F01 ~ F05）。
 *
 * <p>TKT-05 只读 {@code transfer_record}：票券转让链路在该表，通行证不可转让。
 *
 * <p><b>补发两步原子</b>（契约 §9.1 API-TKT-03）：① 原票置 VOIDED（ADMIN_VOID）
 * → ② 新建补发票（source=COMPENSATE，qr_version+1，继承实名/场次/票种）。
 * 作废后生成列 dedup_key 转 NULL 自动释放一证一票额度，故第②步不会撞
 * uk_ticket_identity——「先作废后补发」是设计自然推论。仅 UNUSED 可补发（40521）。
 */
@Service
public class TicketService {

    private final TicketMapper ticketMapper;
    private final VerifyRecordMapper verifyRecordMapper;
    private final TransferRecordMapper transferRecordMapper;
    private final TicketTypeMapper ticketTypeMapper;
    private final EventSessionMapper eventSessionMapper;
    private final OrderMapper orderMapper;
    private final QrTokenService qrTokenService;

    public TicketService(TicketMapper ticketMapper,
                         VerifyRecordMapper verifyRecordMapper,
                         TransferRecordMapper transferRecordMapper,
                         TicketTypeMapper ticketTypeMapper,
                         EventSessionMapper eventSessionMapper,
                         OrderMapper orderMapper,
                         QrTokenService qrTokenService) {
        this.ticketMapper = ticketMapper;
        this.verifyRecordMapper = verifyRecordMapper;
        this.transferRecordMapper = transferRecordMapper;
        this.ticketTypeMapper = ticketTypeMapper;
        this.eventSessionMapper = eventSessionMapper;
        this.orderMapper = orderMapper;
        this.qrTokenService = qrTokenService;
    }

    /** TKT-01：票券分页（多条件；状态筛选含 EXPIRED/VOIDED 独立项）。 */
    public Page<Ticket> pageTickets(String ticketNo, Long userId, Long eventId, Long sessionId,
                                    String status, PageQuery query) {
        return pageTickets(ticketNo, userId, eventId, sessionId, null, status, query);
    }

    /**
     * 票券分页（TKT-01）。
     *
     * <p>★ 2026-10-27（B1-a）：新增 {@code ticketTypeId} 过滤 —— 看板「票种表现表」的
     * 下钻入口需要它。演示 6 个参数的重载而不是改原签名，是为了不动既有调用方
     * （核销/补发链路也在用）。
     */
    public Page<Ticket> pageTickets(String ticketNo, Long userId, Long eventId, Long sessionId,
                                    Long ticketTypeId, String status, PageQuery query) {
        LambdaQueryWrapper<Ticket> wrapper = new LambdaQueryWrapper<>();
        if (ticketNo != null && !ticketNo.isBlank()) {
            wrapper.eq(Ticket::getTicketNo, ticketNo);
        }
        if (userId != null) {
            wrapper.eq(Ticket::getUserId, userId);
        }
        if (eventId != null) {
            wrapper.eq(Ticket::getEventId, eventId);
        }
        if (sessionId != null) {
            wrapper.eq(Ticket::getSessionId, sessionId);
        }
        if (ticketTypeId != null) {
            wrapper.eq(Ticket::getTicketTypeId, ticketTypeId);
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(Ticket::getStatus, status);
        }
        wrapper.orderByDesc(Ticket::getCreatedAt).orderByDesc(Ticket::getId);
        return ticketMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    public Ticket requireTicket(Long id) {
        Ticket ticket = ticketMapper.selectById(id);
        if (ticket == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return ticket;
    }

    /** 票券的核销记录（时间倒序）。 */
    public List<VerifyRecord> verifyRecordsOf(Long ticketId) {
        return verifyRecordMapper.selectList(
                new LambdaQueryWrapper<VerifyRecord>()
                        .eq(VerifyRecord::getTicketId, ticketId)
                        .orderByDesc(VerifyRecord::getVerifyTime));
    }

    /**
     * TKT-05：票券的官方转让记录（发起时间倒序）。
     *
     * <p>本表只承载<b>票券</b>转让；通行证（`pass`）不可转让，无对应入口
     * （契约 §9.1 API-TKT-05）。转让记录跨受让双方，故按 `ticket_id` 全量返回，
     * 不按当前持有人过滤 —— 管理端需要看到完整转让链路。
     */
    public Page<TransferRecord> transferRecordsOf(Long ticketId, PageQuery query) {
        requireTicket(ticketId); // 票券不存在 → 40050
        return transferRecordMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()),
                new LambdaQueryWrapper<TransferRecord>()
                        .eq(TransferRecord::getTicketId, ticketId)
                        .orderByDesc(TransferRecord::getInitiateTime)
                        .orderByDesc(TransferRecord::getId));
    }

    /**
     * TKT-03：补发（事务内两步原子）。仅 UNUSED；返回新票 ID。
     */
    @Transactional
    public Long reissue(Long operatorId, Long id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BizException(40002, "请填写补发原因（将记入原票作废留痕）");
        }
        Ticket old = requireTicket(id);
        if (!Ticket.STATUS_UNUSED.equals(old.getStatus())) {
            throw new BizException(TicketErrorCode.REISSUE_NOT_ALLOWED);
        }
        // ① 原票作废（dedup_key 生成列随之转 NULL，额度自动释放）
        old.setStatus(Ticket.STATUS_VOIDED);
        old.setVoidReason("ADMIN_VOID");
        old.setVoidAdminId(operatorId);
        old.setVoidTime(LocalDateTime.now());
        old.setRemark("【补发作废】" + reason);
        old.setUpdatedBy(operatorId);
        ticketMapper.updateById(old);
        // ② 新建补发票
        Ticket fresh = new Ticket();
        fresh.setTicketNo(genTicketNo());
        int newQrVersion = (old.getQrVersion() == null ? 1 : old.getQrVersion()) + 1;
        fresh.setQrVersion(newQrVersion);
        // 补发票必须发「可验签」的二维码（与 PayService / TransferService 一致），
        // 否则补发票二维码永远过不了 QrTokenService.verify()（无 "." 两段结构）→ 扫码 40510，
        // 只能手工输码。qr_version 已 +1，旧票二维码自然失效。
        long reissueExpireEpoch = old.getExpireTime() == null ? 0
                : old.getExpireTime().atZone(ZoneId.of(GlobalConstants.ZONE_ASIA_SHANGHAI))
                    .toEpochSecond();
        fresh.setQrToken(qrTokenService.signTicket(fresh.getTicketNo(), newQrVersion, reissueExpireEpoch));
        fresh.setUserId(old.getUserId());
        fresh.setOrderId(old.getOrderId());
        fresh.setOrderItemId(old.getOrderItemId());
        fresh.setEventId(old.getEventId());
        fresh.setSessionId(old.getSessionId());
        fresh.setTicketTypeId(old.getTicketTypeId());
        fresh.setTicketTypeName(old.getTicketTypeName());
        fresh.setSessionName(old.getSessionName());
        fresh.setTicketCategory(old.getTicketCategory());
        fresh.setRealnameId(old.getRealnameId());
        fresh.setRealnameMask(old.getRealnameMask());
        fresh.setUsedCount(0);
        fresh.setEntryLimit(old.getEntryLimit());
        fresh.setStatus(Ticket.STATUS_UNUSED);
        fresh.setExpireTime(old.getExpireTime());
        fresh.setTransferCount(0);
        fresh.setSource(Ticket.SOURCE_COMPENSATE);
        fresh.setRemark("补发自原票 " + old.getTicketNo() + "：" + reason);
        fresh.setCreatedBy(operatorId);
        fresh.setUpdatedBy(operatorId);
        ticketMapper.insert(fresh);
        return fresh.getId();
    }

    /** TKT-04：作废（VOIDED / ADMIN_VOID；幂等）。作废后额度自动释放（生成列机制）。 */
    @Transactional
    public Ticket voidTicket(Long operatorId, Long id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BizException(TicketErrorCode.VOID_REASON_REQUIRED);
        }
        Ticket ticket = requireTicket(id);
        if (Ticket.STATUS_VOIDED.equals(ticket.getStatus())) {
            return ticket; // 幂等
        }
        ticket.setStatus(Ticket.STATUS_VOIDED);
        ticket.setVoidReason("ADMIN_VOID");
        ticket.setVoidAdminId(operatorId);
        ticket.setVoidTime(LocalDateTime.now());
        ticket.setRemark("【管理端作废】" + reason);
        ticket.setUpdatedBy(operatorId);
        ticketMapper.updateById(ticket);
        return ticket;
    }

    // ==================== 内部工具 ====================

    /** 生成人可读票券码：T + 时间戳 + 6 位随机（全链路唯一性由 uk 兜底）。 */
    public static String genTicketNo() {
        return "T" + System.currentTimeMillis()
                + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    /** 票券是否处于退款流程（40512 判定用）。 */
    public boolean inRefundProcess(Ticket ticket) {
        Order order = orderMapper.selectById(ticket.getOrderId());
        return order != null && Order.STATUS_REFUND_APPLYING.equals(order.getStatus());
    }

    /** 场次的检票规则与时间窗（核销校验用）。 */
    public EventSession sessionOf(Ticket ticket) {
        return ticket.getSessionId() == null ? null
                : eventSessionMapper.selectById(ticket.getSessionId());
    }

    /** 票种（VIP 多次入场判定用）。 */
    public TicketType ticketTypeOf(Ticket ticket) {
        return ticketTypeMapper.selectById(ticket.getTicketTypeId());
    }
}
