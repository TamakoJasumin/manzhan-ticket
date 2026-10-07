package com.manzhan.api.admin.dto.message;

import jakarta.validation.constraints.NotNull;

/**
 * MSG-10 置顶 / 取消置顶请求体（ADM-I05）。
 *
 * <p>用包装类型 {@link Boolean} 而非基本类型 {@code boolean}：
 * 前者缺失时 {@code @NotNull} 能拦住并给出明确提示，
 * 后者缺失会被自动补成 {@code false}，导致「忘传参数」被静默解读为「取消置顶」——
 * 这是一个会造成真实数据错误的歧义。
 *
 * @param top true 置顶 / false 取消置顶（必填）
 */
public record MessageTopRequest(
        @NotNull(message = "缺少置顶状态")
        Boolean top) {
}