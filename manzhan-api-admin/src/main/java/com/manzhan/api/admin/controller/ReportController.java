package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.R;
import com.manzhan.domain.admin.entity.ExportTask;
import com.manzhan.domain.admin.service.ExportTaskService;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.report.model.RefundReportVo;
import com.manzhan.domain.report.model.SessionReportVo;
import com.manzhan.domain.report.service.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 报表与对账（契约 RPT-01/02/05/06、RPT-07/08，ADM-M01/M02/M03/M04/M06；
 * RPT-03/04 依赖 wxpay 对账单，后续）。
 *
 * <p>本控制器由原先的 {@code ReportController}（P0 的 RPT-01/02/05/06）与
 * {@code ReportStatsController}（P1 的 RPT-07/08）合并而成：
 * 拆开书写只是为了避开并行开发的互相覆盖，合并后端点数量、
 * {@code (HTTP 方法, 路径)}、权限标识与返回值全部保持不变。
 */
@RestController
@RequestMapping("/api/admin/report")
@Tag(name = "报表与对账", description = "销售日报、核销报表、场次报表、退款报表、通用导出")
public class ReportController {

    private final ReportService reportService;
    private final ExportTaskService exportTaskService;
    private final com.manzhan.domain.order.service.OrderService orderService;

    public ReportController(ReportService reportService,
                            ExportTaskService exportTaskService,
                            com.manzhan.domain.order.service.OrderService orderService) {
        this.reportService = reportService;
        this.exportTaskService = exportTaskService;
        this.orderService = orderService;
    }

    /** RPT-01 销售日报。 */
    @GetMapping("/sales")
    @PreAuthorize("@admAuth.has('adm:report:sales')")
    @Operation(summary = "销售日报", description = "按支付成功日归集；granularity：DAY/MONTH；退款按退款成功日")
    public R<Map<String, Object>> sales(
            @RequestParam String startDate,
            @RequestParam String endDate,
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false, defaultValue = "DAY") String granularity) {
        if (startDate.isBlank() || endDate.isBlank() || startDate.compareTo(endDate) > 0) {
            return R.fail(40002, "日期区间非法");
        }
        return R.ok(reportService.salesDaily(startDate, endDate, eventId, granularity));
    }

    /** RPT-02 核销报表。 */
    @GetMapping("/verify")
    @PreAuthorize("@admAuth.has('adm:report:verify')")
    @Operation(summary = "核销报表", description = "groupBy：SESSION（默认）/VERIFIER（工作量）/HOUR（时段）；abnormalOnly 仅撤销明细")
    public R<Map<String, Object>> verify(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime startTime,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime endTime,
            @RequestParam(required = false, defaultValue = "SESSION") String groupBy,
            @RequestParam(required = false, defaultValue = "false") boolean abnormalOnly) {
        return R.ok(reportService.verifyReport(eventId, sessionId, startTime, endTime,
                groupBy, abnormalOnly));
    }

    /** RPT-05 通用报表导出（异步任务；CSV + 操作人水印；同账号并发 ≤1）。 */
    @PostMapping("/export")
    @PreAuthorize("@admAuth.has('adm:report:export')")
    @OperationLog(module = "报表与对账", action = "创建导出任务", targetType = "export_task")
    @Operation(summary = "通用报表导出", description = "exportType：ORDER/SIGNUP/VERIFY/SALES；5 分钟内同参数幂等；同账号并发 ≤1")
    public R<Map<String, Object>> export(
            @RequestParam String exportType,
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) String fileName) {
        var principal = SecurityUtils.currentPrincipal();
        Map<String, Object> params = new HashMap<>();
        if (eventId != null) {
            params.put("eventId", eventId);
        }
        if (status != null) {
            params.put("status", status);
        }
        if (startDate != null) {
            params.put("startDate", startDate);
        }
        if (endDate != null) {
            params.put("endDate", endDate);
        }
        String paramsJson;
        try {
            paramsJson = params.isEmpty() ? null
                    : new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(params);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            paramsJson = null;
        }
        var principalName = principal.username();
        ExportTask task = exportTaskService.createTask(principal.adminId(), principalName,
                exportType, paramsJson, fileName, p -> buildRows(exportType, params));
        Map<String, Object> m = new HashMap<>();
        m.put("taskId", task.getTaskId());
        m.put("taskStatus", task.getStatus());
        m.put("async", true);
        return R.ok(m);
    }

    /** RPT-06 查询导出任务状态与下载地址。 */
    @GetMapping("/export-tasks/{taskId}")
    @PreAuthorize("@admAuth.has('adm:report:export')")
    @Operation(summary = "查询导出任务", description = "SUCCESS 时返回下载地址（管理端鉴权下载）")
    public R<Map<String, Object>> exportTask(@PathVariable String taskId) {
        ExportTask task = exportTaskService.requireByTaskId(taskId);
        Map<String, Object> m = new HashMap<>();
        m.put("taskId", task.getTaskId());
        m.put("taskStatus", task.getStatus());
        m.put("exportType", task.getExportType());
        m.put("rowCount", task.getTotalRows());
        m.put("downloadUrl", task.getFilePath() == null ? null
                : "/api/admin/common/download/" + task.getFilePath());
        m.put("expiresIn", 1800);
        m.put("failReason", task.getErrorMsg());
        m.put("createdAt", task.getCreatedAt());
        m.put("finishedAt", task.getFinishedAt());
        return R.ok(m);
    }

    // ==================== RPT-07 / RPT-08 ====================

    /**
     * RPT-07 场次报表：逐场次统计 售票量 / 入场量 / 核销率 / 上座率（另附销售额）。
     *
     * <p>核销率 = 已核销票券数 / 售票量；上座率 = 入场人次 / 座位容量
     * （容量未配置时退化为售票量，行内 {@code seatBase} 字段标明实际分母）。
     */
    @GetMapping("/sessions")
    @PreAuthorize("@admAuth.has('adm:report:session')")
    @Operation(summary = "场次报表",
            description = "售票量/入场量/核销率/上座率；支持 eventId 与时间范围")
    public R<SessionReportVo> sessions(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime startTime,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime endTime) {
        return R.ok(reportService.sessionReport(eventId, startTime, endTime));
    }

    /**
     * RPT-08 退款报表：按时间聚合 笔数 / 金额 / 原因分布 / 处理时效。
     *
     * <p>金额同时给出「分」（{@code refundAmount}）与「元」（{@code refundAmountYuan}）；
     * 处理时效为「申请 → 终审完成」的平均小时数，保留 1 位小数。
     */
    @GetMapping("/refunds")
    @PreAuthorize("@admAuth.has('adm:report:refund')")
    @Operation(summary = "退款报表",
            description = "按日/月聚合笔数与金额、原因分布、平均处理时效（小时）")
    public R<RefundReportVo> refunds(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime startTime,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime endTime,
            @RequestParam(required = false, defaultValue = "DAY") String granularity) {
        return R.ok(reportService.refundReport(eventId, startTime, endTime, granularity));
    }

    // ==================== 内部工具 ====================

    /** 导出数据源：按类型取列表行（CSV 列与各列表页一致）。 */
    private List<List<String>> buildRows(String exportType, Map<String, Object> params) {
        Long eventId = params.get("eventId") == null ? null
                : Long.valueOf(params.get("eventId").toString());
        String status = (String) params.get("status");
        return switch (exportType) {
            case "ORDER" -> {
                List<List<String>> rows = new java.util.ArrayList<>();
                rows.add(List.of("订单号", "状态", "应付(元)", "实付(元)", "已退(元)", "下单时间"));
                var page = orderPageForExport(eventId, status);
                for (Order o : page) {
                    rows.add(List.of(o.getOrderNo(), o.getStatus(),
                            yuan(o.getPayAmount()), yuan(o.getPaidAmount()),
                            yuan(o.getRefundedAmount()), str(o.getCreatedAt())));
                }
                yield rows;
            }
            case "VERIFY" -> {
                List<List<String>> rows = new java.util.ArrayList<>();
                rows.add(List.of("票券码", "核销人", "第N次", "时间"));
                var report = reportService.verifyReport(eventId, null, null, null, "VERIFIER", false);
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> list = (List<Map<String, Object>>) report.get("list");
                for (Map<String, Object> row : list) {
                    rows.add(List.of(str(row.get("groupKey")), str(row.get("groupName")),
                            str(row.get("verifyCount")), str(row.get("entryCount"))));
                }
                yield rows;
            }
            case "SALES" -> {
                List<List<String>> rows = new java.util.ArrayList<>();
                rows.add(List.of("日期", "销售额(元)", "订单量", "退款(元)", "净收入(元)"));
                String start = (String) params.getOrDefault("startDate",
                        java.time.LocalDate.now().minusDays(7).toString());
                String end = (String) params.getOrDefault("endDate",
                        java.time.LocalDate.now().toString());
                var report = reportService.salesDaily(start, end, eventId, "DAY");
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> list = (List<Map<String, Object>>) report.get("list");
                for (Map<String, Object> row : list) {
                    rows.add(List.of(str(row.get("date")), yuanObj(row.get("salesAmount")),
                            str(row.get("orderCount")), yuanObj(row.get("refundAmount")),
                            yuanObj(row.get("netIncome"))));
                }
                yield rows;
            }
            default -> List.of(List.of("暂不支持该导出类型：" + exportType));
        };
    }

    private List<Order> orderPageForExport(Long eventId, String status) {
        var q = new PageQuery();
        q.setPageSize(10000L); // 导出上限 10000 行（防内存）；更多走时间切片
        return orderService
                .pageOrders(null, null, eventId, status, null, null, null, null, null, q)
                .getRecords();
    }

    private String yuan(Long fen) {
        return fen == null ? "" : String.format("%.2f", fen / 100.0);
    }

    private String yuanObj(Object fen) {
        if (fen == null) {
            return "";
        }
        return String.format("%.2f", Long.parseLong(fen.toString()) / 100.0);
    }

    private String str(Object v) {
        return v == null ? "" : v.toString();
    }
}
