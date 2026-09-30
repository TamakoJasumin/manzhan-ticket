package com.manzhan.api.admin.dto.event;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** 场次 新增（EVT-09）/ 编辑（EVT-10，另传 version）请求体。 */
@Schema(description = "场次保存请求")
public record EventSessionRequest(

        @Schema(description = "场次名称", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入场次名称")
        String sessionName,

        @Schema(description = "场次日期 yyyy-MM-dd", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请选择场次日期")
        String sessionDate,

        @Schema(description = "场次开始时间（可空）")
        String startTime,

        @Schema(description = "场次结束时间（可空）")
        String endTime,

        @Schema(description = "容量上限（可空 = 待配置）")
        Integer capacity,

        @Schema(description = "检票规则：DATE_MATCH / TIME_WINDOW / ANY_TIME，默认 DATE_MATCH")
        String checkinRule,

        @Schema(description = "检票开始时间（TIME_WINDOW 必填）")
        String checkinStartTime,

        @Schema(description = "检票截止时间（TIME_WINDOW 必填）")
        String checkinEndTime,

        @Schema(description = "默认入场次数上限，默认 1")
        Integer entryLimitDefault,

        @Schema(description = "状态：ENABLED / DISABLED")
        String status,

        @Schema(description = "排序")
        Integer sort,

        @Schema(description = "乐观锁版本号（编辑必传）")
        Long version) {
}
