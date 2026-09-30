package com.manzhan.api.admin.dto.marketing;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * API-MKT-08 兑换码导出请求体（异步任务，同步返回 taskId）。
 *
 * <p>导出走统一的 {@code export_task} 通道（export_type = REDEEM_CODE）：
 * 带操作人水印、同账号并发限流 1、5 分钟内同参数幂等。
 */
@Schema(description = "兑换码导出请求")
public record RedeemCodeExportRequest(

        @Schema(description = "批次号；为空表示导出全部批次")
        String batchNo,

        @Schema(description = "码状态：UNUSED / USED / VOIDED；为空表示全部")
        String status,

        @Schema(description = "自定义文件名（不含扩展名）")
        String fileName) {
}
