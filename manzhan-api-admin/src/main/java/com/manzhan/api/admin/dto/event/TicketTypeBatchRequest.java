package com.manzhan.api.admin.dto.event;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * TT-10 票种批量操作请求体（开售 / 停售 / 改价 / 排序，ADM-D06）。
 *
 * <p><b>逐条执行、不整批回滚</b>：每一行独立提交，失败原因记录在响应明细里
 * （成功/失败/失败原因），整体仍返回 {@code code = 0}（契约 §5.4 API-TT-10）。
 *
 * <p>单次上限 100 条，与「批量 + 逐条幂等」的口径一致。
 */
@Schema(description = "票种批量操作请求")
public record TicketTypeBatchRequest(

        @Schema(description = "批量明细项，单次 ≤ 100 条", requiredMode = Schema.RequiredMode.REQUIRED)
        @Valid
        @NotEmpty(message = "请至少选择 1 个票种")
        @Size(max = 100, message = "单次批量操作最多 100 条")
        List<BatchItem> items) {

    /** 单条明细：action 决定用哪个字段。 */
    @Schema(description = "批量操作明细项")
    public record BatchItem(

            @Schema(description = "票种 ID", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull(message = "票种 ID 必填")
            Long id,

            @Schema(description = "操作类型：ON_SALE 开售 / OFF_SALE 停售 / CHANGE_PRICE 改价 / CHANGE_SORT 排序",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank(message = "请选择操作类型")
            String action,

            @Schema(description = "目标价格（CHANGE_PRICE 必填，单位「分」，≥ 0）")
            Long price,

            @Schema(description = "目标排序值（CHANGE_SORT 必填）")
            Integer sort,

            @Schema(description = "操作原因（开售/停售/改价记入票种说明，≤500 字）")
            @Size(max = 500, message = "操作原因不超过 500 字")
            String reason) {
    }

    // ==================== 操作类型常量 ====================

    /** 开售 */
    public static final String ACTION_ON_SALE = "ON_SALE";

    /** 停售 */
    public static final String ACTION_OFF_SALE = "OFF_SALE";

    /** 改价 */
    public static final String ACTION_CHANGE_PRICE = "CHANGE_PRICE";

    /** 排序调整 */
    public static final String ACTION_CHANGE_SORT = "CHANGE_SORT";
}
