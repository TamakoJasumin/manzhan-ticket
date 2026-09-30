package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.dto.marketing.CouponGrantRequest;
import com.manzhan.api.admin.dto.marketing.CouponSaveRequest;
import com.manzhan.api.admin.dto.marketing.RedeemCodeExportRequest;
import com.manzhan.api.admin.dto.marketing.RedeemCodeGenerateRequest;
import com.manzhan.api.admin.security.AdminPrincipal;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.domain.admin.entity.ExportTask;
import com.manzhan.domain.admin.service.ExportTaskService;
import com.manzhan.domain.marketing.entity.Coupon;
import com.manzhan.domain.marketing.entity.CouponGrant;
import com.manzhan.domain.marketing.entity.RedeemCode;
import com.manzhan.domain.marketing.model.CouponGrantResult;
import com.manzhan.domain.marketing.model.RedeemCodeBatch;
import com.manzhan.domain.marketing.model.RedeemCodeGenerateResult;
import com.manzhan.domain.marketing.service.MarketingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 营销资产（契约 §4.11 MKT-01 ~ MKT-09，ADM-K01 ~ K04）。
 *
 * <p><b>本控制器只实现 P1 的 9 个接口</b>；ADM-K05「积分规则配置」本期不实现
 * （产品决策 #6：本期不做积分），契约中也不提供积分接口。
 *
 * <p><b>导出</b>：MKT-08 不在此处落盘，而是把数据源交给
 * {@link ExportTaskService}（export_type = REDEEM_CODE），统一走
 * 「异步任务 + 操作人水印 + 同账号并发限流 1」的通道（契约 §2.7）。
 *
 * <p><b>时间入参</b>：按契约 §5.0 传 {@code yyyy-MM-dd HH:mm:ss} 字符串，
 * 由本控制器统一解析（与 {@link EventController} 的口径一致）。
 */
@RestController
@RequestMapping("/api/admin/marketing")
@Tag(name = "营销管理", description = "优惠券模板、发放记录、兑换码批次管理")
public class MarketingController {

    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 兑换码导出的任务类型（与 ExportTask.export_type 枚举一致） */
    private static final String EXPORT_TYPE_REDEEM_CODE = "REDEEM_CODE";

    private final MarketingService marketingService;
    private final ExportTaskService exportTaskService;

    public MarketingController(MarketingService marketingService,
                               ExportTaskService exportTaskService) {
        this.marketingService = marketingService;
        this.exportTaskService = exportTaskService;
    }

    // ==================== 优惠券模板 ====================

    /** MKT-01 优惠券模板列表。 */
    @GetMapping("/coupons")
    @PreAuthorize("@admAuth.has('adm:marketing:coupon:view')")
    @Operation(summary = "优惠券模板列表", description = "keyword 匹配券名；status / couponType 精确筛选")
    public R<PageResult<Coupon>> coupons(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String couponType,
            PageQuery query) {
        var page = marketingService.pageCoupons(keyword, status, couponType, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** MKT-02 新增 / 编辑优惠券模板（body 带 id 即编辑）。 */
    @PostMapping("/coupons")
    @PreAuthorize("@admAuth.has('adm:marketing:coupon:edit')")
    @OperationLog(module = "营销管理", action = "保存优惠券模板", targetType = "coupon")
    @Operation(summary = "新增/编辑优惠券模板", description = "新增默认停用，启用须走 MKT-03；金额单位「分」")
    public R<Map<String, Long>> saveCoupon(@Valid @RequestBody CouponSaveRequest request) {
        Long operatorId = SecurityUtils.currentPrincipal().adminId();
        Long id = marketingService.saveCoupon(
                operatorId, request.id(), request.couponName(), request.couponType(),
                request.discountAmount(), request.discountRate(), request.minAmount(),
                request.maxDiscount(), request.totalCount(), request.perLimit(),
                request.scopeType(), request.scopeIds(),
                parseOpt(request.validStartTime()), parseOpt(request.validEndTime()),
                request.remark(), request.version());
        return R.ok(Map.of("id", id));
    }

    /** MKT-03 启用 / 停用优惠券模板。 */
    @PutMapping("/coupons/{id}/status")
    @PreAuthorize("@admAuth.has('adm:marketing:coupon:edit')")
    @OperationLog(module = "营销管理", action = "变更优惠券状态", targetType = "coupon")
    @Operation(summary = "启用/停用优惠券模板", description = "status：ENABLED / DISABLED")
    public R<Void> updateCouponStatus(@PathVariable Long id,
                                      @RequestParam String status) {
        marketingService.updateCouponStatus(SecurityUtils.currentPrincipal().adminId(), id, status);
        return R.ok();
    }

    // ==================== 优惠券发放 ====================

    /** MKT-04 定向 / 批量发放（幂等）。 */
    @PostMapping("/coupons/grant")
    @PreAuthorize("@admAuth.has('adm:marketing:coupon:grant')")
    @OperationLog(module = "营销管理", action = "发放优惠券", targetType = "coupon_grant")
    @Operation(summary = "定向/批量发放优惠券", description = "单人为定向、多人为批量；幂等，重复提交只跳过不重发")
    public R<Map<String, Object>> grantCoupon(@Valid @RequestBody CouponGrantRequest request) {
        CouponGrantResult result = marketingService.grantCoupons(
                SecurityUtils.currentPrincipal().adminId(),
                request.couponId(), request.userIds(), request.batchNo(), request.remark());
        return R.ok(Map.of(
                "batchNo", result.batchNo(),
                "grantedCount", result.grantedCount(),
                "skippedCount", result.skippedCount()));
    }

    /** MKT-05 发放记录列表。 */
    @GetMapping("/coupons/grants")
    @PreAuthorize("@admAuth.has('adm:marketing:coupon:view')")
    @Operation(summary = "优惠券发放记录", description = "可按券、用户、状态、批次号筛选")
    public R<PageResult<CouponGrant>> couponGrants(
            @RequestParam(required = false) Long couponId,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String batchNo,
            PageQuery query) {
        var page = marketingService.pageGrants(couponId, userId, status, batchNo, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    // ==================== 兑换码 ====================

    /** MKT-06 兑换码批次列表（由 redeem_code 按 batch_no 聚合）。 */
    @GetMapping("/redeem-codes")
    @PreAuthorize("@admAuth.has('adm:marketing:redeem:view')")
    @Operation(summary = "兑换码批次列表", description = "按 batch_no 聚合：总量 / 已用 / 未用 / 已作废")
    public R<PageResult<RedeemCodeBatch>> redeemBatches(
            @RequestParam(required = false) String batchNo,
            @RequestParam(required = false) String status,
            PageQuery query) {
        var page = marketingService.pageRedeemBatches(batchNo, status, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** MKT-07 批量生成兑换码（码值唯一不可猜）。 */
    @PostMapping("/redeem-codes/generate")
    @PreAuthorize("@admAuth.has('adm:marketing:redeem:generate')")
    @OperationLog(module = "营销管理", action = "生成兑换码", targetType = "redeem_code")
    @Operation(summary = "批量生成兑换码", description = "单次最多 10000 个；码值由安全随机生成")
    public R<Map<String, Object>> generateRedeemCodes(@Valid @RequestBody RedeemCodeGenerateRequest request) {
        RedeemCodeGenerateResult result = marketingService.generateRedeemCodes(
                SecurityUtils.currentPrincipal().adminId(),
                request.batchName(), request.couponId(), request.count(),
                parseOpt(request.validStartTime()), parseOpt(request.validEndTime()),
                request.remark());
        return R.ok(Map.of("batchNo", result.batchNo(), "count", result.count()));
    }

    /**
     * MKT-08 兑换码导出（异步任务 + 水印）。
     *
     * <p>同步返回 {@code taskId}；进度与下载地址走通用的导出任务查询接口
     * （{@code GET /report/export-tasks/{taskId}}）。
     */
    @PostMapping("/redeem-codes/export")
    @PreAuthorize("@admAuth.has('adm:marketing:redeem:export')")
    @OperationLog(module = "营销管理", action = "导出兑换码", targetType = "redeem_code")
    @Operation(summary = "兑换码导出", description = "异步任务，同步返回 taskId；CSV 带操作人水印")
    public R<Map<String, Object>> exportRedeemCodes(@Valid @RequestBody RedeemCodeExportRequest request) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        String batchNo = request.batchNo();
        String status = request.status();
        ExportTask task = exportTaskService.createTask(
                principal.adminId(), principal.username(), EXPORT_TYPE_REDEEM_CODE,
                paramsJson(batchNo, status), request.fileName(),
                params -> redeemCodeRows(batchNo, status));
        return R.ok(Map.of("taskId", task.getTaskId(), "status", task.getStatus()));
    }

    /** MKT-09 作废未使用的兑换码。 */
    @PutMapping("/redeem-codes/{id}/invalid")
    @PreAuthorize("@admAuth.has('adm:marketing:redeem:generate')")
    @OperationLog(module = "营销管理", action = "作废兑换码", targetType = "redeem_code")
    @Operation(summary = "作废兑换码", description = "仅 UNUSED 状态可作废；USED / VOIDED 直接拒绝")
    public R<Void> invalidRedeemCode(@PathVariable Long id) {
        marketingService.voidRedeemCode(SecurityUtils.currentPrincipal().adminId(), id);
        return R.ok();
    }

    // ==================== 内部工具 ====================

    /** 导出数据源：首行为表头，其后每行一个码。 */
    private List<List<String>> redeemCodeRows(String batchNo, String status) {
        List<RedeemCode> codes = marketingService.listRedeemCodesForExport(batchNo, status);
        List<List<String>> rows = new ArrayList<>(codes.size() + 1);
        rows.add(List.of("兑换码", "批次号", "批次名称", "关联券 ID", "关联券名称",
                "状态", "使用人 ID", "使用时间", "有效期开始", "有效期结束"));
        for (RedeemCode code : codes) {
            rows.add(List.of(
                    nvl(code.getCode()),
                    nvl(code.getBatchNo()),
                    nvl(code.getBatchName()),
                    code.getCouponId() == null ? "" : String.valueOf(code.getCouponId()),
                    nvl(code.getCouponName()),
                    nvl(code.getStatus()),
                    code.getUsedUserId() == null ? "" : String.valueOf(code.getUsedUserId()),
                    code.getUsedTime() == null ? "" : code.getUsedTime().format(DATETIME),
                    code.getValidStartTime() == null ? "" : code.getValidStartTime().format(DATETIME),
                    code.getValidEndTime() == null ? "" : code.getValidEndTime().format(DATETIME)));
        }
        return rows;
    }

    /**
     * 导出任务的筛选参数快照（同时作为 5 分钟幂等键的一部分）。
     *
     * <p>字段固定为常量名，取值来自已校验的入参；这里只做 JSON 转义，
     * 不做 SQL 拼接，无注入面。
     */
    private String paramsJson(String batchNo, String status) {
        return "{\"batchNo\":" + quote(batchNo) + ",\"status\":" + quote(status) + "}";
    }

    private String quote(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder(value.length() + 2);
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c);
            }
        }
        return sb.append('"').toString();
    }

    private String nvl(String value) {
        return value == null ? "" : value;
    }

    /** 可选时间解析：空串 / null 视为不传。 */
    private LocalDateTime parseOpt(String value) {
        return value == null || value.isBlank() ? null : LocalDateTime.parse(value, DATETIME);
    }
}
