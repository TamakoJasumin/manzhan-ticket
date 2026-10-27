package com.manzhan.api.admin.service;

import com.manzhan.api.admin.dto.dashboard.MobileBoardVo;
import com.manzhan.api.admin.security.AdminPermissionChecker;
import com.manzhan.api.admin.security.AdminPrincipal;
import com.manzhan.common.constant.GlobalConstants;
import com.manzhan.domain.admin.service.AdminTodoService;
import com.manzhan.domain.report.model.PatrolBoardVo;
import com.manzhan.domain.report.service.DashboardStatsService;
import com.manzhan.domain.report.service.ReportService;
import com.manzhan.domain.ticket.service.VerifyService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;

/**
 * DASH-07 移动端聚合首屏（MOBILE-APP-MVP §8.1）。
 *
 * <h3>为什么不复用三次请求</h3>
 * {@code overview} 需要两期并发（本期 + 环比），{@code patrol} 是独立权限点，
 * 场次进度又取 {@code workbench.sessions} —— 客户端自己编排会变成 4~5 个请求
 * 加 3 套降级逻辑，弱网 4G 首屏必然超 3 秒。
 *
 * <h3>★ 三条不可动摇的语义</h3>
 * <ol>
 *   <li><b>部分失败绝不整体 500</b>：每块独立 try/catch，失败 → 该块 {@code null} +
 *       {@code modules.x = "FAILED"}，其余照常返回。首屏白屏在现场等于「什么都看不了」；</li>
 *   <li><b>无权 → {@code null}，不是 0</b>：0 是「真的没有待办」，null 是「不该看」。
 *       两者混淆会让运营看着一个假的 0 以为没事；</li>
 *   <li><b>上期失败只降级环比</b>：{@code overviewPrev} 挂掉不该拖垮本期数据 ——
 *       现场要的是绝对数，环比只是锦上添花。</li>
 * </ol>
 *
 * <h3>场次进度为什么走 workbench</h3>
 * 运营<b>没有</b> {@code adm:report:session}，{@code /report/sessions} 会 403；
 * 而 {@code workbench} 只要 {@code adm:verify:view}，且其 {@code sessions[]}
 * 已含售票量 / 容量 / 核销率，正好是移动端「票根卡 + 双尺」需要的口径。
 * 同一个 {@code viewAll} 布尔继续往下传，核销员即便走到这里也拿不到售票量。
 *
 * <h3>不缓存</h3>
 * 现场数据必须实时（报表侧已是 SQL 聚合，单次成本可控），缓存会把
 * 「刚刚扫进去的 20 张」藏起来，这在门口是会吵架的。
 */
@Service
public class MobileDashboardService {

    private static final Logger log = LoggerFactory.getLogger(MobileDashboardService.class);

    // ==================== 权限点（与 MOBILE-APP-MVP §3 权限矩阵逐行对应） ====================

    private static final String PERM_DASHBOARD_VIEW = "adm:dashboard:view";
    private static final String PERM_DASHBOARD_PATROL = "adm:dashboard:patrol";
    private static final String PERM_VERIFY_VIEW = "adm:verify:view";
    private static final String PERM_VERIFY_VIEW_ALL = "adm:verify:view:all";
    private static final String PERM_REFUND_FIRST = "adm:refund:first-review";
    private static final String PERM_REFUND_FINAL = "adm:refund:final-review";
    private static final String PERM_SIGNUP_AUDIT = "adm:signup:audit";
    private static final String PERM_MESSAGE_AUDIT = "adm:message:audit";
    private static final String PERM_PASS_AUDIT = "adm:pass:audit";
    private static final String PERM_VERIFY_REVOKE = "adm:verify:revoke";
    private static final String PERM_FIELD_EVENT_LIST = "adm:field:event:list";

    /** 场次进度最多返回几条（MOBILE-APP-MVP §8.1：≤5，按核销率降序） */
    private static final int SESSION_LIST_LIMIT = 5;

    /** 单块取数容忍时间：超过就判该块失败，其余照常返回（绝不整体超时） */
    private static final long BLOCK_TIMEOUT_SECONDS = 5L;

    /** 允许的统计窗口（其他值一律按 1 天处理，不报错 —— 首屏不该因参数怪而白屏） */
    private static final int[] ALLOWED_RANGES = {1, 7, 30};

    private static final ZoneId ZONE = ZoneId.of(GlobalConstants.ZONE_ASIA_SHANGHAI);
    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ReportService reportService;
    private final DashboardStatsService dashboardStatsService;
    private final VerifyService verifyService;
    private final AdminTodoService adminTodoService;
    private final AdminPermissionChecker admAuth;
    private final Executor executor;

    public MobileDashboardService(ReportService reportService,
                                  DashboardStatsService dashboardStatsService,
                                  VerifyService verifyService,
                                  AdminTodoService adminTodoService,
                                  AdminPermissionChecker admAuth,
                                  @Qualifier("mobileBoardExecutor") Executor executor) {
        this.reportService = reportService;
        this.dashboardStatsService = dashboardStatsService;
        this.verifyService = verifyService;
        this.adminTodoService = adminTodoService;
        this.admAuth = admAuth;
        this.executor = executor;
    }

    /**
     * 组装移动端首屏。
     *
     * @param principal 当前登录管理员（权限裁剪与「我的」口径都取自它）
     * @param eventId   活动过滤（null = 全部）
     * @param range     1 / 7 / 30（缺省 1；非法值按 1）
     */
    public MobileBoardVo board(AdminPrincipal principal, Long eventId, Integer range) {
        int days = normalizeRange(range);
        LocalDate today = LocalDate.now(ZONE);
        LocalDateTime end = LocalDateTime.now(ZONE).withNano(0);
        // 窗口按自然日锚定：「今天」从 00:00 起算，而不是「此刻往前 24 小时」——
        // 运营嘴里的「今天」永远是前者。
        LocalDateTime start = days == 1
                ? today.atStartOfDay()
                : today.minusDays(days - 1L).atStartOfDay();
        Duration span = Duration.between(start, end);
        LocalDateTime prevEnd = start;
        LocalDateTime prevStart = start.minus(span);

        OverviewBlock overview = loadOverview(eventId, start, end, prevStart, prevEnd);
        Block<PatrolBoardVo> patrol = loadPatrol(eventId);
        Block<MobileBoardVo.Sessions> sessions = loadSessions(principal, eventId);
        Block<MobileBoardVo.Todo> todo = loadTodo();

        return new MobileBoardVo(
                new MobileBoardVo.Scope(eventId, days,
                        start.format(TIME_FORMAT), end.format(TIME_FORMAT)),
                LocalDateTime.now(ZONE).format(TIME_FORMAT),
                new MobileBoardVo.Modules(
                        overview.status(), patrol.status(),
                        sessions.status(), todo.status()),
                overview.current(), overview.previous(),
                patrol.value(), sessions.value(), todo.value());
    }

    // ==================== overview（两期并发） ====================

    /**
     * 本期 + 上期两期并发取数。
     *
     * <p>两期属于<b>同一块</b>：本期失败则整块 FAILED（只有上期没有意义）；
     * 上期失败则本期照常 OK，仅环比降级。
     */
    private OverviewBlock loadOverview(Long eventId, LocalDateTime start, LocalDateTime end,
                                       LocalDateTime prevStart, LocalDateTime prevEnd) {
        if (!admAuth.has(PERM_DASHBOARD_VIEW)) {
            return new OverviewBlock(null, null, MobileBoardVo.STATUS_DENIED);
        }
        CompletableFuture<Map<String, Object>> currentFuture = null;
        CompletableFuture<Map<String, Object>> previousFuture = null;
        try {
            currentFuture = CompletableFuture.supplyAsync(
                    () -> reportService.overview(eventId, null, start, end), executor);
            previousFuture = CompletableFuture.supplyAsync(
                    () -> reportService.overview(eventId, null, prevStart, prevEnd), executor);

            Map<String, Object> current = currentFuture.get(BLOCK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            Map<String, Object> previous = null;
            try {
                previous = previousFuture.get(BLOCK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (ExecutionException | TimeoutException ex) {
                // 上期失败只降级环比角标，本期数据必须照常下发
                log.warn("移动端看板：上期概览取数失败，仅降级环比 err={}", ex.toString());
                previousFuture.cancel(true);
            }
            return new OverviewBlock(current, previous, MobileBoardVo.STATUS_OK);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            cancel(currentFuture, previousFuture);
            return new OverviewBlock(null, null, MobileBoardVo.STATUS_FAILED);
        } catch (ExecutionException | TimeoutException ex) {
            log.warn("移动端看板：本期概览取数失败 eventId={} err={}", eventId, ex.toString());
            cancel(currentFuture, previousFuture);
            return new OverviewBlock(null, null, MobileBoardVo.STATUS_FAILED);
        }
    }

    private void cancel(CompletableFuture<?>... futures) {
        for (CompletableFuture<?> future : futures) {
            if (future != null) {
                future.cancel(true);
            }
        }
    }

    // ==================== patrol ====================

    private Block<PatrolBoardVo> loadPatrol(Long eventId) {
        if (!admAuth.has(PERM_DASHBOARD_PATROL)) {
            // 核销员没有巡场看板（V13 已收回），且他本就不调这个端点
            return Block.denied();
        }
        try {
            return Block.ok(dashboardStatsService.patrol(eventId));
        } catch (RuntimeException ex) {
            log.warn("移动端看板：巡场看板取数失败 eventId={} err={}", eventId, ex.toString());
            return Block.failed();
        }
    }

    // ==================== sessions（取 workbench，不走 /report/sessions） ====================

    private Block<MobileBoardVo.Sessions> loadSessions(AdminPrincipal principal, Long eventId) {
        if (!admAuth.has(PERM_VERIFY_VIEW)) {
            return Block.denied();
        }
        try {
            boolean viewAll = admAuth.has(PERM_VERIFY_VIEW_ALL);
            Map<String, Object> workbench = verifyService.workbench(
                    principal.adminId(), eventId, null, viewAll);
            List<Map<String, Object>> rows = asRows(workbench.get("sessions"));
            return Block.ok(new MobileBoardVo.Sessions(summarize(rows), topByProgress(rows)));
        } catch (RuntimeException ex) {
            log.warn("移动端看板：场次进度取数失败 eventId={} err={}", eventId, ex.toString());
            return Block.failed();
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> asRows(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                rows.add((Map<String, Object>) map);
            }
        }
        return rows;
    }

    /**
     * 场次合计。
     *
     * <p>字段缺失（无 {@code view:all} 时的个人口径）→ 对应项为 {@code null}，
     * 客户端整行不渲染，而不是显示 0 张票。任一场次缺该字段则整项为 null：
     * 把「不知道」当 0 求和，等于伪造一个更小的分母，核销率会被算高。
     */
    private MobileBoardVo.SessionSummary summarize(List<Map<String, Object>> rows) {
        Integer ticket = 0;
        Integer capacity = 0;
        Integer verifiedTickets = 0;
        Integer verifiedEntries = 0;
        for (Map<String, Object> row : rows) {
            ticket = sum(ticket, asInt(row.get("ticketCount")));
            capacity = sum(capacity, asInt(row.get("capacity")));
            verifiedTickets = sum(verifiedTickets, asInt(row.get("verifiedTicketCount")));
            verifiedEntries = sum(verifiedEntries, asInt(row.get("verifiedEntryCount")));
        }
        Integer progress = (ticket == null || ticket == 0 || verifiedTickets == null)
                ? null : (int) Math.round(verifiedTickets * 100.0 / ticket);
        return new MobileBoardVo.SessionSummary(rows.size(), ticket, capacity,
                verifiedTickets, verifiedEntries, progress);
    }

    /** 累加；已为 null（缺字段）或本次缺字段时保持 null。 */
    private Integer sum(Integer acc, Integer value) {
        if (acc == null || value == null) {
            return null;
        }
        return acc + value;
    }

    /** 按核销率降序取前 5；没有核销率（个人口径）时保持原顺序（日期 + 场次）。 */
    private List<Map<String, Object>> topByProgress(List<Map<String, Object>> rows) {
        List<Map<String, Object>> sorted = new ArrayList<>(rows);
        sorted.sort((a, b) -> {
            Long pa = asLong(a.get("progress"));
            Long pb = asLong(b.get("progress"));
            if (pa == null && pb == null) {
                return 0;
            }
            if (pa == null) {
                return 1;
            }
            if (pb == null) {
                return -1;
            }
            return Long.compare(pb, pa);
        });
        return sorted.size() <= SESSION_LIST_LIMIT
                ? List.copyOf(sorted)
                : List.copyOf(sorted.subList(0, SESSION_LIST_LIMIT));
    }

    // ==================== todo（逐项按权限裁剪） ====================

    /**
     * 六项待办，<b>逐项</b>判权限。
     *
     * <p>这是「项级」裁剪而不是「块级」：超管 6 项、运营 5 项（无 final-review）、
     * 核销员 0 项。所以 {@code todo} 块本身是否 DENIED 要按「一项都没资格」来判。
     */
    private Block<MobileBoardVo.Todo> loadTodo() {
        boolean firstReview = admAuth.has(PERM_REFUND_FIRST);
        boolean finalReview = admAuth.has(PERM_REFUND_FINAL);
        boolean signupAudit = admAuth.has(PERM_SIGNUP_AUDIT);
        boolean messageAudit = admAuth.has(PERM_MESSAGE_AUDIT);
        boolean passAudit = admAuth.has(PERM_PASS_AUDIT);
        boolean revokeAudit = admAuth.has(PERM_VERIFY_REVOKE);
        boolean fieldEvent = admAuth.has(PERM_FIELD_EVENT_LIST);

        if (!firstReview && !finalReview && !signupAudit && !messageAudit
                && !passAudit && !revokeAudit && !fieldEvent) {
            // 核销员：六项全部无权 —— 整块 null，客户端连标题都不渲染
            return Block.denied();
        }

        boolean[] failed = {false};
        MobileBoardVo.Todo todo = new MobileBoardVo.Todo(
                countOrNull(firstReview, adminTodoService::countRefundFirstReview, failed),
                countOrNull(finalReview, adminTodoService::countRefundFinalReview, failed),
                countOrNull(signupAudit, adminTodoService::countSignupPending, failed),
                countOrNull(messageAudit, adminTodoService::countMessagePending, failed),
                countOrNull(passAudit, adminTodoService::countPassApplyPending, failed),
                countOrNull(revokeAudit, adminTodoService::countRevokeApplyPending, failed),
                countOrNull(fieldEvent, adminTodoService::countFieldEventPending, failed));

        // 有权限但某一项查询挂了 → FAILED，同时仍把六项（含成功的那些）返回：
        // 部分失败的价值就在于此，别因为一项让整块消失
        return failed[0] ? Block.failedWith(todo) : Block.ok(todo);
    }

    /**
     * 有权限才查；查询异常 → {@code null} 并把整块标记为 FAILED。
     *
     * <p>异常时返回 null 而不是 -1：客户端对 null 的处理是「不渲染」，
     * 对负数的处理是「显示一个奇怪的数」，两者差别很大。
     */
    private Integer countOrNull(boolean permitted, LongSupplier supplier, boolean[] failed) {
        if (!permitted) {
            return null;
        }
        try {
            return (int) supplier.getAsLong();
        } catch (RuntimeException ex) {
            failed[0] = true;
            log.warn("移动端看板：待办计数失败 err={}", ex.toString());
            return null;
        }
    }

    // ==================== 工具 ====================

    private int normalizeRange(Integer range) {
        if (range == null) {
            return 1;
        }
        for (int allowed : ALLOWED_RANGES) {
            if (allowed == range) {
                return allowed;
            }
        }
        return 1;
    }

    /** {@code Number} → {@code Long}（排序用：核销率是同一条链路算出来的整数）。 */
    private Long asLong(Object value) {
        return value instanceof Number number ? number.longValue() : null;
    }

    /**
     * {@code Number} → {@code Integer}（对外计数字段用）。
     *
     * <p>刻意收成 {@code Integer}：本工程 {@code JacksonConfig} 把 {@code Long} 全局序列化成
     * 字符串（保护雪花 ID 精度），而待办 / 售票量这些计数客户端要拿去做数值比较。
     */
    private Integer asInt(Object value) {
        return value instanceof Number number ? number.intValue() : null;
    }

    /**
     * 单块结果。
     *
     * @param value  数据；无权 / 失败为 {@code null}
     * @param status {@code OK} / {@code DENIED} / {@code FAILED}
     */
    private record Block<T>(T value, String status) {

        static <T> Block<T> ok(T value) {
            return new Block<>(value, MobileBoardVo.STATUS_OK);
        }

        static <T> Block<T> denied() {
            return new Block<>(null, MobileBoardVo.STATUS_DENIED);
        }

        static <T> Block<T> failed() {
            return new Block<>(null, MobileBoardVo.STATUS_FAILED);
        }

        /** 有数据但该块内个别项失败（仍返回已有数据）。 */
        static <T> Block<T> failedWith(T value) {
            return new Block<>(value, MobileBoardVo.STATUS_FAILED);
        }
    }

    /**
     * 概览块：本期 + 上期（上期仅环比用）。
     *
     * @param current  本期；无权 / 失败为 {@code null}
     * @param previous 上期；单独失败时为 {@code null}（不影响 status）
     */
    private record OverviewBlock(Map<String, Object> current,
                                 Map<String, Object> previous,
                                 String status) {
    }
}
