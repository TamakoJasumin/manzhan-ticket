package com.manzhan.api.admin.dto.cms;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * API-CMS-02 / CMS-03 新增 / 编辑 Banner 请求体。
 *
 * <p>新增与编辑共用同一结构（编辑额外需要 {@code version} 做乐观锁），
 * 避免两个接口各写一份导致字段漂移。
 */
@Schema(description = "新增/编辑 Banner 请求")
public record BannerSaveRequest(

        @Schema(description = "标题（后台标识 + 无障碍文案）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入 Banner 标题")
        String title,

        @Schema(description = "图片地址", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请上传 Banner 图片")
        String imageUrl,

        @Schema(description = "展示位置：HOME_TOP 首页顶部 / EVENT_DETAIL 活动详情 / SIGNUP_TOP 报名页顶部")
        String position,

        @Schema(description = "跳转类型：EVENT 活动 / URL 外链 / PAGE 小程序页 / NONE 不跳转")
        String jumpType,

        @Schema(description = "跳转目标（活动 ID / 外链 URL / 页面路径）")
        String jumpValue,

        @Schema(description = "关联活动 ID（jumpType = EVENT 时必填）")
        Long eventId,

        @Schema(description = "生效开始时间（yyyy-MM-dd HH:mm:ss）")
        String startTime,

        @Schema(description = "生效结束时间（yyyy-MM-dd HH:mm:ss）")
        String endTime,

        @Schema(description = "轮播顺序，默认 0")
        Integer sort,

        @Schema(description = "乐观锁版本号；编辑（CMS-03）必传，新增（CMS-02）不传")
        Long version) {
}
