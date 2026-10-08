package com.manzhan.api.admin.dto.user;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * USER-05 用户导出请求体（ADM-J05）。
 *
 * <p>筛选条件与 USER-01 列表一致（{@code keyword} = userNo/nickname 模糊；{@code status} 精确），
 * 前端把当前列表页的查询条件回传即可实现「导出当前筛选结果」。
 * 导出列仅取 user 表脱敏/非敏感列，绝不 join 实名表。
 *
 * @param keyword  用户展示 ID / 昵称（模糊）
 * @param status   状态：NORMAL / BANNED / CANCELLED
 * @param fileName 自定义文件名（可空 = 服务端按任务号生成）
 */
@Schema(description = "导出用户请求")
public record UserExportRequest(

        @Schema(description = "展示 ID / 昵称（模糊）")
        String keyword,

        @Schema(description = "状态：NORMAL / BANNED / CANCELLED")
        String status,

        @Schema(description = "自定义文件名（可空）")
        String fileName) {
}
