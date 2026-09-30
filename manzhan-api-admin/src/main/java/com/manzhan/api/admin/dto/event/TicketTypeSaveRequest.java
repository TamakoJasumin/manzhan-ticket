package com.manzhan.api.admin.dto.event;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 票种 新增（TT-03）/ 编辑（TT-04，另传 version；totalStock 不允许修改）请求体。 */
@Schema(description = "票种保存请求")
public record TicketTypeSaveRequest(

        @Schema(description = "所属活动（新增必填，编辑不可改）")
        Long eventId,

        @Schema(description = "绑定场次（SINGLE_SESSION 必填）")
        Long sessionId,

        @Schema(description = "场次绑定类型：EVENT_WIDE / SINGLE_SESSION", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请选择场次绑定类型")
        String sessionBindType,

        @Schema(description = "票种名（≤64，活动+场次内唯一）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入票种名")
        String name,

        @Schema(description = "票种类别：NORMAL / VIP", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请选择票种类别")
        String ticketCategory,

        @Schema(description = "单价（分）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "请输入单价")
        Long price,

        @Schema(description = "划线原价（分）")
        Long originalPrice,

        @Schema(description = "价格说明")
        String priceDesc,

        @Schema(description = "总库存（仅新增；编辑走库存调整）")
        Integer totalStock,

        @Schema(description = "入场次数上限（普通 1 / VIP N）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "请输入入场次数上限")
        Integer entryLimit,

        @Schema(description = "开售时间（空 = 立即开售）")
        String saleStartTime,

        @Schema(description = "停售时间（空 = 不限）")
        String saleEndTime,

        @Schema(description = "每单上限（默认 6）")
        Integer limitPerOrder,

        @Schema(description = "每身份证累计上限（默认 1）")
        Integer limitPerIdcard,

        @Schema(description = "每账号上限（空 = 不限）")
        Integer limitPerUser,

        @Schema(description = "限购口径：PER_EVENT / PER_SESSION / PER_TICKET_TYPE（默认 PER_TICKET_TYPE）")
        String limitScope,

        @Schema(description = "退款是否回滚库存，默认 true")
        Boolean refundRollbackStock,

        @Schema(description = "票种说明")
        String description,

        @Schema(description = "购票须知")
        String purchaseNotice,

        @Schema(description = "排序")
        Integer sort,

        @Schema(description = "乐观锁版本号（编辑必传）")
        Long version) {
}
