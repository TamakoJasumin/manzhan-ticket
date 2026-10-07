package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.PageVo;
import com.manzhan.api.miniapp.dto.ticket.TicketDetailVo;
import com.manzhan.api.miniapp.dto.ticket.TicketSummaryVo;
import com.manzhan.api.miniapp.dto.ticket.TicketVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.R;
import com.manzhan.domain.ticket.model.TicketDetailView;
import com.manzhan.domain.ticket.model.TicketListItem;
import com.manzhan.domain.ticket.model.TicketSummaryView;
import com.manzhan.domain.ticket.service.TicketQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 票券接口（契约 §5.5 API-C-020 ~ 022，需登录）。
 *
 * <p><b>越权口径</b>：所有方法以 {@code CSecurityUtils.currentUserId()} 过滤，
 * 违规一律 40216「票券不存在或无权访问」—— 不区分「不存在」与「不是你的」，
 * 避免票码存在性探测。
 *
 * <p><b>{@code qrToken} 不缓存</b>（契约明示）：补发后 {@code qr_version + 1} 立即生效。
 */
@RestController
@RequestMapping("/api/tickets")
@Tag(name = "票券", description = "我的票券列表 / 状态统计 / 详情（含核销二维码）")
public class TicketController {

    private final TicketQueryService ticketQueryService;

    public TicketController(TicketQueryService ticketQueryService) {
        this.ticketQueryService = ticketQueryService;
    }

    /** API-C-020：我的票券列表。 */
    @GetMapping
    @Operation(summary = "票券列表",
            description = "status/eventId 可选；返回 qrAvailable（转让中/退款中的票为 false）")
    public R<PageVo<TicketVo>> list(@RequestParam(required = false) String status,
                                    @RequestParam(required = false) Long eventId,
                                    PageQuery query) {
        Long userId = CSecurityUtils.currentUserId();
        var page = ticketQueryService.pageTickets(userId, status, eventId, query);
        return R.ok(PageVo.of(page.getRecords().stream()
                .map(TicketController::toVo).toList(),
                page.getTotal(), page.getCurrent(), page.getSize()));
    }

    /** API-C-021：票券状态统计（六个状态 + 可出示核销数）。 */
    @GetMapping("/summary")
    @Operation(summary = "票券状态统计",
            description = "usable = unused - transferring（转让中的票二维码被冻结，不可核销）")
    public R<TicketSummaryVo> summary() {
        TicketSummaryView view = ticketQueryService.summary(CSecurityUtils.currentUserId());
        return R.ok(new TicketSummaryVo(view.all(), view.unused(), view.used(),
                view.expired(), view.transferring(), view.transferred(),
                view.voided(), view.usable()));
    }

    /** API-C-022：票券详情（含核销二维码签名串）。 */
    @GetMapping("/{id}")
    @Operation(summary = "票券详情",
            description = "含 qrToken 签名串；越权按 40216 处理；二维码不缓存（补发后立即生效）")
    public R<TicketDetailVo> detail(@PathVariable Long id) {
        TicketDetailView view = ticketQueryService.detail(CSecurityUtils.currentUserId(), id);
        TicketListItem t = view.listItem();
        return R.ok(new TicketDetailVo(
                t.ticketId(), t.ticketNo(), view.qrToken(), view.qrVersion(),
                t.eventId(), t.eventTitle(), t.eventStartTime(), t.eventEndTime(), t.venue(),
                t.sessionId(), t.sessionName(), t.ticketTypeName(), t.ticketCategory(),
                t.realnameMask(), t.status(), t.statusText(),
                t.entryLimit(), t.usedCount(), t.entryText(), t.qrAvailable(),
                view.firstVerifyTime(), view.usedAt(), t.expireTime(), t.voidReason(),
                view.source(), view.transferCount(), view.transferId(),
                view.orderId(), view.orderNo(), t.createdAt()));
    }

    // ==================== 转换 ====================

    private static TicketVo toVo(TicketListItem t) {
        return new TicketVo(t.ticketId(), t.ticketNo(), t.eventId(), t.eventTitle(),
                t.eventCoverUrl(), t.sessionId(), t.sessionName(), t.ticketTypeName(),
                t.realnameMask(), t.status(), t.statusText(), t.entryLimit(), t.usedCount(),
                t.entryText(), t.qrAvailable(), t.expireTime(), t.payAmount(), t.createdAt());
    }
}