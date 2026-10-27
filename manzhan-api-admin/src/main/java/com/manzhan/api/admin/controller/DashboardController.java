package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.dto.dashboard.MobileBoardVo;
import com.manzhan.api.admin.security.AdminPrincipal;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.api.admin.service.MobileDashboardService;
import com.manzhan.common.core.R;
import com.manzhan.domain.report.model.PatrolBoardVo;
import com.manzhan.domain.report.model.SessionDistributionVo;
import com.manzhan.domain.report.model.SignupVerifyStatsVo;
import com.manzhan.domain.report.model.TicketTypeBoardVo;
import com.manzhan.domain.report.model.TopTicketTypeItem;
import com.manzhan.domain.report.service.DashboardStatsService;
import com.manzhan.domain.report.service.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 数据看板（契约 DASH-01 ~ DASH-06，ADM-B01 ~ B06）。
 *
 * <p>本控制器由原先的 {@code DashboardController}（P0 的 DASH-01/02）与
 * {@code DashboardStatsController}（P1 的 DASH-03 ~ 06）合并而成：
 * 拆开书写只是为了避开并行开发的互相覆盖，合并后端点数量、
 * {@code (HTTP 方法, 路径)}、权限标识与返回值全部保持不变。
 *
 * <p><b>全部只读</b>：聚合逻辑在 {@link ReportService} 与 {@link DashboardStatsService}
 * 内完成，均为 {@code LambdaQueryWrapper} 取数 + 内存分组，不写表、不拼 SQL。
 */
@RestController
@RequestMapping("/api/admin/dashboard")
@Tag(name = "数据看板", description = "实时销售概览、销售趋势、TOP 票种、场次分布、报名核销、巡场看板")
public class DashboardController {

    private final ReportService reportService;
    private final DashboardStatsService dashboardStatsService;
    private final MobileDashboardService mobileDashboardService;

    public DashboardController(ReportService reportService,
                               DashboardStatsService dashboardStatsService,
                               MobileDashboardService mobileDashboardService) {
        this.reportService = reportService;
        this.dashboardStatsService = dashboardStatsService;
        this.mobileDashboardService = mobileDashboardService;
    }

    // ==================== DASH-01 / DASH-02 ====================

    /** DASH-01 实时销售概览（卡片）。 */
    @GetMapping("/overview")
    @PreAuthorize("@admAuth.has('adm:dashboard:view')")
    @Operation(summary = "实时销售概览", description = "销售额/订单量/销量/核销率/报名数/签到数")
    public R<Map<String, Object>> overview(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime startTime,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime endTime) {
        return R.ok(reportService.overview(eventId, sessionId, startTime, endTime));
    }

    /** DASH-02 销售趋势（时/日粒度）。 */
    @GetMapping("/sales-trend")
    @PreAuthorize("@admAuth.has('adm:dashboard:view')")
    @Operation(summary = "销售趋势", description = "granularity：HOUR（默认）/ DAY；按支付成功时间归集")
    public R<Map<String, Object>> salesTrend(
            @RequestParam(required = false) Long eventId,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime startTime,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime endTime,
            @RequestParam(required = false, defaultValue = "HOUR") String granularity) {
        return R.ok(Map.of("list", reportService.salesTrend(eventId, startTime, endTime, granularity)));
    }

    // ==================== DASH-03 ~ DASH-06 ====================

    /** DASH-03 TOP 票种排行：按销量（默认）或销售额降序。 */
    @GetMapping("/top-ticket-types")
    @PreAuthorize("@admAuth.has('adm:dashboard:view')")
    @Operation(summary = "TOP 票种排行",
            description = "sortBy：QUANTITY（默认，按销量）/ AMOUNT（按销售额）；limit 默认 10")
    public R<Map<String, Object>> topTicketTypes(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) Integer limit,
            @RequestParam(required = false, defaultValue = "QUANTITY") String sortBy) {
        List<TopTicketTypeItem> list = dashboardStatsService.topTicketTypes(eventId, limit, sortBy);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("list", list);
        data.put("total", list.size());
        return R.ok(data);
    }

    /** DASH-04 票种销量与场次分布：返回每个场次的票种构成，供堆叠图直接消费。 */
    @GetMapping("/session-distribution")
    @PreAuthorize("@admAuth.has('adm:dashboard:view')")
    @Operation(summary = "票种销量与场次分布",
            description = "ticketTypes 为图例（按总销量降序），sessions 为每根柱子的切片")
    public R<SessionDistributionVo> sessionDistribution(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) Integer limit) {
        return R.ok(dashboardStatsService.sessionDistribution(eventId, limit));
    }

    /** DASH-05 报名与核销统计：报名四态计数 + 核销今日 / 累计 / 异常 / 核销率。 */
    @GetMapping("/signup-verify")
    @PreAuthorize("@admAuth.has('adm:dashboard:view')")
    @Operation(summary = "报名与核销统计",
            description = "报名总数/待审/已通过/已驳回/已退回；核销今日数/累计数/异常数/核销率")
    public R<SignupVerifyStatsVo> signupVerify(@RequestParam(required = false) Long eventId) {
        return R.ok(dashboardStatsService.signupVerifyStats(eventId));
    }

    /** DASH-06 移动端巡场看板：今日销售额 / 核销率 / 入场趋势 / 待办数（扁平结构）。 */
    @GetMapping("/patrol")
    @PreAuthorize("@admAuth.has('adm:dashboard:patrol')")
    @Operation(summary = "移动端巡场看板",
            description = "扁平结构：今日销售额/核销率/按小时入场趋势/待办数（移动端首屏直取）")
    public R<PatrolBoardVo> patrol(@RequestParam(required = false) Long eventId) {
        return R.ok(dashboardStatsService.patrol(eventId));
    }

    // ==================== DASH-08 票种表现表（B0） ====================

    /**
     * DASH-08 票种表现表：库存 / 累计售出 / 作废 / 有效核销 / 核销率，一次返回全表。
     *
     * <p><b>为什么不复用 {@code /ticket-type/{id}/stats}</b>：那是单票种接口，内部对
     * 活动内全部已支付订单做一次 {@code selectList} 再取明细 —— 表格 10 行就是 10 次
     * 全量扫，看板 60 秒轮询会直接打满数据库（见 {@code B0} 评审 §2.4）。
     *
     * <p><b>口径固定为「累计」</b>：表格一半是库存列，库存只有「此刻」没有历史，
     * 与时间窗口混在一行里无法解释。故本接口<b>刻意不接受</b> startTime/endTime。
     */
    @GetMapping("/ticket-type-board")
    @PreAuthorize("@admAuth.has('adm:dashboard:view')")
    @Operation(summary = "票种表现表",
            description = "累计口径：库存快照 + 累计售出/销售额 + 作废(含退款作废) + 有效核销票数/核销率；不含时间区间参数")
    public R<TicketTypeBoardVo> ticketTypeBoard(@RequestParam(required = false) Long eventId,
                                                @RequestParam(required = false) Integer limit) {
        return R.ok(reportService.ticketTypeBoard(eventId, limit));
    }

    // ==================== DASH-07 移动端聚合首屏（安卓值班台 P0） ====================

    /**
     * DASH-07 移动端聚合首屏：一次请求返回 overview / patrol / sessions / todo 四块。
     *
     * <p><b>权限：仅登录</b>，<b>没有</b> {@code @PreAuthorize} —— 这是本项目首个
     * 「一端点多权限点」形态：四个块各自判各自的权限（{@code @admAuth.has(...)}），
     * 无权的那块返回 {@code null} 且 {@code modules.x = "DENIED"}。
     *
     * <p>若在这里加一个 {@code @PreAuthorize('adm:dashboard:view')}，核销员整屏 403 ——
     * 可他本来就不该调这个端点，而运营缺 {@code patrol} 时也不该整屏拿不到数据。
     *
     * <p><b>部分失败绝不整体 500</b>：单块异常 → 该块 {@code null} + {@code FAILED}，
     * 其余照常返回（详见 {@link MobileDashboardService}）。
     */
    @GetMapping("/mobile")
    @Operation(summary = "移动端聚合首屏",
            description = "四块聚合：overview（含上期环比）/ patrol / sessions（取 workbench.sessions）/ todo；"
                    + "逐块按权限裁剪，无权为 null，单块失败不牵连整屏")
    public R<MobileBoardVo> mobile(@RequestParam(required = false) Long eventId,
                                   @RequestParam(required = false, defaultValue = "1") Integer range) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        return R.ok(mobileDashboardService.board(principal, eventId, range));
    }
}
