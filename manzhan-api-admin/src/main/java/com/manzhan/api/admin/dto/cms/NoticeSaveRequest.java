package com.manzhan.api.admin.dto.cms;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * API-CMS-07 新增 / 编辑公告请求体（带 {@code id} 即编辑）。
 *
 * <p>含生效时段（startTime / endTime）与置顶（isTop）；
 * status 传 PUBLISHED 即发布，为空时新增默认为草稿、编辑保持原状态。
 */
@Schema(description = "新增/编辑公告请求")
public record NoticeSaveRequest(

        @Schema(description = "公告 ID；为空表示新增，非空表示编辑")
        Long id,

        @Schema(description = "公告标题", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入公告标题")
        String title,

        @Schema(description = "公告类型：SITE 全站公告 / HOME 首页弹窗 / EVENT 活动公告")
        String noticeType,

        @Schema(description = "公告正文（富文本 HTML）")
        String content,

        @Schema(description = "关联活动 ID（noticeType = EVENT 时必填）")
        Long eventId,

        @Schema(description = "生效开始时间（yyyy-MM-dd HH:mm:ss）")
        String startTime,

        @Schema(description = "生效结束时间（yyyy-MM-dd HH:mm:ss）")
        String endTime,

        @Schema(description = "是否置顶：true / false")
        Boolean isTop,

        @Schema(description = "排序，默认 0")
        Integer sort,

        @Schema(description = "状态：DRAFT 草稿 / PUBLISHED 已发布 / OFFLINE 已下线")
        String status,

        @Schema(description = "备注")
        String remark,

        @Schema(description = "乐观锁版本号（编辑时必传）")
        Long version) {
}
