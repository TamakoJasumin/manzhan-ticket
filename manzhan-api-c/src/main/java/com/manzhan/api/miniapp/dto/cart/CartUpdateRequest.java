package com.manzhan.api.miniapp.dto.cart;

import jakarta.validation.constraints.Min;

/**
 * API-C-011 修改购物车项请求体（数量 / 勾选，<b>PUT 覆盖语义</b>）。
 *
 * <p>两字段均可空，但<b>至少要传一个</b>（契约明确）。刻意<b>不用类级
 * {@code @AssertTrue} 做这个校验</b>：那类约束的错误信息会以「类名」为前缀出现在
 * 校验报告里，前端拿到的 message 会变得难以理解；故由 Controller 显式判空并
 * 返回 40002，语义更清楚。
 *
 * <p>{@code quantity} 上界（{@code limit_per_order} / 可售库存）由领域层校验。
 *
 * @param quantity 新数量（null = 不改）
 * @param selected 是否勾选（null = 不改）
 */
public record CartUpdateRequest(
        @Min(value = 1, message = "数量必须大于 0") Integer quantity,
        Boolean selected) {

    /** 两字段都为 null（空提交）返回 true。 */
    public boolean isEmpty() {
        return quantity == null && selected == null;
    }
}