package com.manzhan.domain.order.model;

import com.manzhan.domain.order.entity.Order;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 订单 Tab 字典：<b>Tab → DB 状态组</b>（唯一事实源，{@code list} 与 {@code summary} 共用）。
 *
 * <p><b>为什么必须收拢到一处</b>：契约里「已完成」「售后」两个 Tab 都是<b>多状态合并</b>的组
 * （见 {@link OrderSummary}）。历史上分组规则只写在 {@code summary} 里，{@code list}
 * 不知道，于是由前端各自拼 {@code statuses=CLOSED,COMPLETED}：
 * 一旦前端只传单个状态，就出现「角标 4、列表空」——两边口径能漂移。
 * 字典化后这种漂移从根上消失。
 *
 * <p><b>为什么是枚举而不是 DB 字典表（{@code dict_data}）</b>：
 * <ol>
 *   <li><b>粒度错配</b>：{@code dict_data} 是 {@code (dict_code, value)} 平面两列表，
 *       一行只表达「一个值」，表达不了「一组值 → 一个 Tab」；加 {@code parent_code}
 *       列等于为一张订单列表动全局字典设施。</li>
 *   <li><b>可变性错配</b>：字典是<b>运行时可变展示数据</b>（运营可改 label、可停用项），
 *       而本枚举的 {@code statuses} 会进 SQL {@code WHERE ... IN}，是<b>编译期筛选谓词</b>。
 *       若运营在字典页停用某个 {@code order_status} 项，不能让「售后」Tab 的取数逻辑静默变化
 *       —— 展示元数据可改 ≠ 业务筛选项可改。</li>
 * </ol>
 * 因此：{@code order_status} 的 label / 色仍归字典表（{@code dict_data}），
 * <b>分组规则归本枚举</b>，两者职责正交、互不侵入。
 */
public enum OrderTab {

    /** 全部：不加状态条件（{@code statuses} 为空即「不过滤」）。 */
    ALL("全部", List.of()),

    /** 待支付：{@code PENDING_PAY}。 */
    PENDING_PAY("待支付", List.of(Order.STATUS_PENDING_PAY)),

    /** 处理中：{@code PAID}（已支付待使用）。 */
    PROCESSING("处理中", List.of(Order.STATUS_PAID)),

    /**
     * 已完成：{@code CLOSED + COMPLETED}。
     *
     * <p>用户视角下「已关闭（超时未付 / 运营关单）」与「已完成」都是「不用再管了」，
     * 故归入同一 Tab（PRD ME-006）。
     */
    COMPLETED("已完成", List.of(Order.STATUS_CLOSED, Order.STATUS_COMPLETED)),

    /** 售后：{@code REFUND_APPLYING + REFUNDED}。 */
    AFTER_SALE("售后", List.of(Order.STATUS_REFUND_APPLYING, Order.STATUS_REFUNDED));

    private final String label;
    private final List<String> statuses;

    OrderTab(String label, List<String> statuses) {
        this.label = label;
        this.statuses = statuses;
    }

    /** Tab 中文名（供角标 / Tab 栏文案；当前由前端本地枚举渲染，此处留作服务端兜底）。 */
    public String label() {
        return label;
    }

    /** 该 Tab 覆盖的 DB 状态组；<b>空列表表示「不加状态条件」</b>（仅 {@link #ALL}）。 */
    public List<String> statuses() {
        return statuses;
    }

    /** 是否「全部」Tab（即不做状态过滤）。 */
    public boolean isAll() {
        return statuses.isEmpty();
    }

    /**
     * 解析请求参数为 Tab。
     *
     * <p>null / 空白 → {@link #ALL}（配合 {@code @RequestParam(defaultValue = "ALL")} 用）；
     * 大小写不敏感；<b>非法值抛 {@link IllegalArgumentException}</b>，由 api 层转成 {@code 40002}
     * —— 领域层不持有 HTTP 参数码语义，避免 domain 反向依赖 web 错误码。
     *
     * @param code 请求参数 {@code tab} 的原始值
     * @return 匹配的 Tab；空值返回 {@link #ALL}
     * @throws IllegalArgumentException code 不是任何 Tab 的枚举名
     */
    public static OrderTab parse(String code) {
        if (code == null || code.isBlank()) {
            return ALL;
        }
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        for (OrderTab tab : values()) {
            if (tab.name().equals(normalized)) {
                return tab;
            }
        }
        throw new IllegalArgumentException("非法订单 Tab：" + code);
    }

    /**
     * 所有非 ALL Tab 覆盖的状态<b>并集</b>。
     *
     * <p>用于「分组是否完备」的自检：应当恰好等于 {@code order.status} 的全部合法取值
     * （新增状态却漏入任何 Tab 时，该订单会在所有 Tab 里都看不到）。
     */
    public static Set<String> coveredStatuses() {
        Set<String> union = new LinkedHashSet<>();
        for (OrderTab tab : values()) {
            union.addAll(tab.statuses);
        }
        return union;
    }
}
