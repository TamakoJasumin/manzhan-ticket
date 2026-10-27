package com.manzhan.api.admin.dto.dashboard;

import com.manzhan.domain.report.model.PatrolBoardVo;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.Map;

/**
 * DASH-07 移动端聚合首屏（MOBILE-APP-MVP §8.1）。
 *
 * <p><b>为什么一个端点背四个权限点</b>：首屏若按权限拆成 3~5 个请求，弱网 4G 下
 * 首屏会回到 3~5 秒；而且各块必须<b>互不牵连</b>地降级 —— 一个块挂了不能让整屏白屏。
 * 这是本项目第一个「一端点多权限点」形态，与 {@code COM-02} 同口径。
 *
 * <p><b>两条硬语义</b>：
 * <ol>
 *   <li>{@code modules.x} 说清每块发生了什么：{@code OK} / {@code DENIED}（无权）/
 *       {@code FAILED}（有权限但取数失败）；</li>
 *   <li>无权一律 {@code null}，<b>不是 0</b>。0 表示「真的没有待办」，
 *       null 表示「你没资格看」—— 客户端据此整行不渲染，而不是显示一个假的 0。</li>
 * </ol>
 *
 * @param scope        本次统计口径（客户端顶部的「今天 / 近 7 天」据此回显）
 * @param updatedAt    数据生成时间（移动端做「HH:mm 更新」提示）
 * @param modules      各块的取数状态
 * @param overview     本期经营概览（DASH-01 原样字段）；无权 / 失败为 null
 * @param overviewPrev 上一同长区间，<b>仅供环比</b>；失败只降级角标，不影响本期
 * @param patrol       巡场看板；无权 / 失败为 null
 * @param sessions     场次进度（取 {@code workbench.sessions}，运营没有 adm:report:session）
 * @param todo         待办计数（逐项按权限裁剪）
 */
@Schema(description = "移动端聚合首屏")
public record MobileBoardVo(

        @Schema(description = "统计口径")
        Scope scope,

        @Schema(description = "数据生成时间 yyyy-MM-dd HH:mm:ss")
        String updatedAt,

        @Schema(description = "各块取数状态：OK / DENIED / FAILED")
        Modules modules,

        @Schema(description = "本期经营概览（DASH-01 原样字段）")
        Map<String, Object> overview,

        @Schema(description = "上一同长区间概览（仅环比用）")
        Map<String, Object> overviewPrev,

        @Schema(description = "巡场看板")
        PatrolBoardVo patrol,

        @Schema(description = "场次进度")
        Sessions sessions,

        @Schema(description = "待办计数（null = 无权）")
        Todo todo) {

    /** 各块的取数状态字面量（客户端按字符串分支，不引入枚举反序列化耦合）。 */
    public static final String STATUS_OK = "OK";
    public static final String STATUS_DENIED = "DENIED";
    public static final String STATUS_FAILED = "FAILED";

    /**
     * 统计口径。
     *
     * @param eventId   活动过滤（null = 全部）
     * @param rangeDays 1 / 7 / 30
     * @param startTime 本期起点
     * @param endTime   本期终点
     */
    @Schema(description = "统计口径")
    public record Scope(Long eventId, int rangeDays, String startTime, String endTime) {
    }

    /**
     * 各块状态。
     *
     * <p>刻意用四个固定字段而不是 Map：客户端要按名字取，Map 会让「拼错 key」
     * 变成静默的 null，而 record 字段拼错直接编译不过。
     */
    @Schema(description = "各块状态")
    public record Modules(String overview, String patrol, String sessions, String todo) {
    }

    /**
     * 场次进度块。
     *
     * @param summary 范围内场次的合计（无 {@code adm:verify:view:all} 时各计数为 null）
     * @param list    最多 5 条，按核销率降序
     */
    @Schema(description = "场次进度")
    public record Sessions(SessionSummary summary, List<Map<String, Object>> list) {
    }

    /**
     * 场次合计。
     *
     * <p>{@code progress} 是整数百分比（0~100，与 {@code workbench.sessions[].progress} 同口径）。
     *
     * <p><b>为什么计数字段用 {@code Integer} 而不是 {@code Long}</b>：本工程
     * {@code JacksonConfig} 为防雪花 ID 精度丢失，把 {@code Long} 全局序列化成
     * <b>字符串</b>（{@code "1240"}）。计数不是 ID，客户端要拿它做数值比较，
     * 用 {@code Integer} 才能如实输出 JSON 数字。票券量级到不了 int 上限。
     */
    @Schema(description = "场次合计")
    public record SessionSummary(int sessionCount,
                                 Integer ticketCount,
                                 Integer capacity,
                                 Integer verifiedTicketCount,
                                 Integer verifiedEntryCount,
                                 Integer progress) {
    }

    /**
     * 待办计数（六项，null = 无权查看该项）。
     *
     * <p>六个计数用 {@code Integer} 而非 {@code Long}，理由同 {@link SessionSummary}：
     * 全局 {@code Long → 字符串} 是为了保护雪花 ID，不该波及待办数量。
     *
     * @param refundFirstReviewCount   退款待初审（adm:refund:first-review）
     * @param refundFinalReviewCount   退款待复核（adm:refund:final-review，运营无 → null）
     * @param signupPendingCount       报名待审（adm:signup:audit）
     * @param messagePendingCount      留言待审（adm:message:audit）
     * @param passApplyPendingCount    申证待审（adm:pass:audit，V5 起运营也有）
     * @param revokeApplyPendingCount  撤销核销待审（adm:verify:revoke）
     */
    @Schema(description = "待办计数（null = 无权）")
    public record Todo(Integer refundFirstReviewCount,
                       Integer refundFinalReviewCount,
                       Integer signupPendingCount,
                       Integer messagePendingCount,
                       Integer passApplyPendingCount,
                       Integer revokeApplyPendingCount,
                       /** 现场事件未完结数（V2·B1；无 adm:field:event:list 时为 null） */
                       Integer fieldEventPendingCount) {
    }
}
