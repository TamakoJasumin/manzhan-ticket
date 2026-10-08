package com.manzhan.api.admin.dto.order;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * ORD-06 追加客服内部备注请求体（ADM-E08）。
 *
 * <p>单条备注正文上限 200 字；追加后整段（含历史）超过 {@code admin_remark VARCHAR(500)} 时
 * 由领域层拒绝（返回 40002，不静默截断）。
 *
 * @param remark 备注正文（非空，≤200 字）
 */
@Schema(description = "追加客服备注请求")
public record OrderRemarkRequest(

        @Schema(description = "备注正文（非空，最多 200 字）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入备注内容")
        @Size(max = 200, message = "单条备注最多 200 字")
        String remark) {
}
