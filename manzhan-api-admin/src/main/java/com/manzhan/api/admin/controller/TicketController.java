package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.entity.TransferRecord;
import com.manzhan.domain.ticket.entity.VerifyRecord;
import com.manzhan.domain.ticket.service.TicketService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 票券管理（契约 §9.1 API-TKT-01 ~ 05，ADM-F01 ~ F05）。
 *
 * <p>TKT-05 只查票券转让（{@code transfer_record}）；通行证 `pass` 不可转让，
 * 契约未为其设计转让接口。
 */
@RestController
@RequestMapping("/api/admin/ticket")
@Tag(name = "票券管理", description = "票券列表、详情（核销/转让记录）、补发、作废")
public class TicketController {

    private final TicketService ticketService;

    public TicketController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    /** TKT-01 票券列表。 */
    @GetMapping("/list")
    @PreAuthorize("@admAuth.has('adm:ticket:view')")
    @Operation(summary = "票券列表",
            description = "票券码/用户/活动/场次/票种/状态（含 EXPIRED、VOIDED 独立筛选）；票种用于看板下钻")
    public R<PageResult<Ticket>> list(
            @RequestParam(required = false) String ticketNo,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) Long ticketTypeId,
            @RequestParam(required = false) String status,
            PageQuery query) {
        var page = ticketService.pageTickets(ticketNo, userId, eventId, sessionId,
                ticketTypeId, status, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** TKT-02 票券详情（含核销记录与作废信息）。 */
    @GetMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:ticket:view')")
    @Operation(summary = "票券详情", description = "含核销记录列表；二维码预览待签名组件")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        Ticket ticket = ticketService.requireTicket(id);
        List<VerifyRecord> verifies = ticketService.verifyRecordsOf(id);
        Map<String, Object> m = new HashMap<>();
        m.put("ticket", ticket);
        m.put("verifyRecords", verifies);
        return R.ok(m);
    }

    /** TKT-03 补发（两步原子：原票作废 → 新建补发票，返回新票 ID）。 */
    @PostMapping("/{id}/reissue")
    @PreAuthorize("@admAuth.has('adm:ticket:reissue')")
    @OperationLog(module = "票券管理", action = "票券补发", targetType = "ticket")
    @Operation(summary = "票券补发", description = "仅 UNUSED；原票作废（ADMIN_VOID）+ 新建 COMPENSATE 票（qr_version+1）")
    public R<Map<String, Long>> reissue(@PathVariable Long id,
                                        @RequestParam String reason) {
        Long newId = ticketService.reissue(SecurityUtils.currentPrincipal().adminId(), id, reason);
        return R.ok(Map.of("newTicketId", newId));
    }

    /** TKT-04 作废（幂等；作废后一证一票额度自动释放）。 */
    @PostMapping("/{id}/void")
    @PreAuthorize("@admAuth.has('adm:ticket:void')")
    @OperationLog(module = "票券管理", action = "票券作废", targetType = "ticket")
    @Operation(summary = "票券作废", description = "status=VOIDED + void_reason=ADMIN_VOID；作废后额度释放可重新购买")
    public R<Map<String, Object>> voidTicket(@PathVariable Long id,
                                             @RequestParam String reason) {
        Ticket ticket = ticketService.voidTicket(SecurityUtils.currentPrincipal().adminId(), id, reason);
        return R.ok(Map.of("id", ticket.getId(), "status", ticket.getStatus()));
    }

    /** TKT-05 票券转让记录（仅票券转让；通行证不可转让，无对应入口）。 */
    @GetMapping("/{id}/transfers")
    @PreAuthorize("@admAuth.has('adm:ticket:view')")
    @Operation(summary = "票券转让记录", description = "按发起时间倒序；跨受让双方全量返回；票券不存在返回 40050")
    public R<PageResult<TransferRecord>> transfers(@PathVariable Long id, PageQuery query) {
        var page = ticketService.transferRecordsOf(id, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }
}
