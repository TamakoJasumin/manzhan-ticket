package com.manzhan.api.admin.dto.event;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** TT-09 票种排序调整请求体（值大者靠前）。 */
@Schema(description = "票种排序调整请求")
public record TicketTypeSortRequest(

        @Schema(description = "排序值，越大越靠前", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "请填写排序值")
        Integer sort) {
}
