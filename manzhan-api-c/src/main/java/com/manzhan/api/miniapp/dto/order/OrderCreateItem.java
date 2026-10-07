package com.manzhan.api.miniapp.dto.order;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * API-C-013 下单明细项。
 *
 * <p><b>★ {@code realnameIds} 的长度校验不在这里做</b>：契约要求
 * 「长度必须等于 {@code quantity}」，但两者的比较依赖领域层对数量的归一化
 * （非法数量会先被 BR-BUY-004 拦下）。若在 DTO 层用自定义断言先拦，
 * 会与领域层的错误码（40214）不一致，故只做「非空 + 元素非空」，长度交由领域层判。
 *
 * @param ticketTypeId 票种 ID
 * @param sessionId    场次 ID（按天购票必填）
 * @param quantity     数量（≥ 1；上界依赖票种 {@code limit_per_order}）
 * @param realnameIds  入场人实名 ID 列表（长度须等于 quantity，一人一票一证）
 */
public record OrderCreateItem(
        @NotNull(message = "缺少票种") Long ticketTypeId,
        Long sessionId,
        @NotNull(message = "缺少数量") @Min(value = 1, message = "数量必须大于 0") Integer quantity,
        @NotEmpty(message = "请为每张门票选择入场人实名信息") List<@NotNull Long> realnameIds) {
}
