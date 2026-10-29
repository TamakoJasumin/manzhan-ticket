package com.manzhan.api.admin.util;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 契约 §5.0 的入参时间约定（{@code yyyy-MM-dd HH:mm:ss}）。
 *
 * <h3>为什么单独一个类，而不是塞进 ExportSupport</h3>
 *
 * <p>这套格式不止导出在用：实名审计区间、报名项目保存、报表区间、现场工单筛选都吃它。
 * 收口前每个 Controller 各有一个私有的 {@code DATETIME} 常量 + 一份 {@code parseOpt}，
 * 而且行为已经漂移出三个版本：
 * <ul>
 *   <li>{@code UserAdminController}：{@code value.trim()} 后再解析；</li>
 *   <li>{@code OrderController} / {@code SignupController} / {@code MarketingController}：不 trim，
 *       「多了个空格」直接抛 {@code DateTimeParseException}；</li>
 *   <li>{@code SignupController} 里还额外有一份 {@code parse()}：语义与 {@code parseOpt} 完全相同，
 *       但每次调用都 {@code ofPattern} 新建一个格式化器。</li>
 * </ul>
 *
 * <p>现在统一为「trim 后解析，空/空白视为不传」，三个版本的行为差异就此收敛。
 */
public final class ParamTime {

    /** 契约 §5.0 入参时间格式，同时用于导出 CSV 的时间列。 */
    public static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private ParamTime() {
    }

    /** 可选时间解析：{@code null} / 空串 / 全空白都视为「不传」，返回 {@code null}。 */
    public static LocalDateTime parseOpt(String value) {
        return value == null || value.isBlank() ? null : LocalDateTime.parse(value.trim(), DATETIME);
    }
}
