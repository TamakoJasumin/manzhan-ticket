package com.manzhan.api.admin.dto.event;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;

/** 活动 新增（EVT-03）/ 编辑（EVT-04，另传 version）请求体。 */
@Schema(description = "活动保存请求")
public record EventSaveRequest(

        @Schema(description = "活动标题（≤128）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入活动标题")
        String title,

        @Schema(description = "副标题")
        String subtitle,

        @Schema(description = "封面图 URL", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请上传封面图")
        String coverUrl,

        @Schema(description = "活动类型：TICKET / SIGNUP / MIXED", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请选择活动类型")
        String eventType,

        @Schema(description = "活动开始时间 yyyy-MM-dd HH:mm:ss", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入活动开始时间")
        String startTime,

        @Schema(description = "活动结束时间", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入活动结束时间")
        String endTime,

        @Schema(description = "城市")
        String city,

        @Schema(description = "场馆名称")
        String venue,

        @Schema(description = "详细地址")
        String address,

        @Schema(description = "经度")
        BigDecimal longitude,

        @Schema(description = "纬度")
        BigDecimal latitude,

        @Schema(description = "展馆面积")
        String area,

        @Schema(description = "详情富文本 HTML")
        String detailRich,

        @Schema(description = "规则提示条文案")
        String ruleTips,

        @Schema(description = "活动级公告")
        String announcement,

        @Schema(description = "排序，值大者靠前")
        Integer sort,

        @Schema(description = "内部备注")
        String remark,

        @Schema(description = "乐观锁版本号（编辑必传）")
        Long version) {
}
