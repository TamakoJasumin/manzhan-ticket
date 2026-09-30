package com.manzhan.api.admin.dto.cms;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * API-CMS-09 保存配置（客服 / 页面等）请求体。
 *
 * <p>按 {@code configKey} upsert：已存在则更新，不存在则新建。
 * <b>协议文案（AGREEMENT 分组）不在本接口维护</b> —— 它带版本管理，
 * 只能走 CMS-11 {@code PUT /cms/agreements/{configKey}}。
 */
@Schema(description = "保存配置请求")
public record CmsConfigSaveRequest(

        @Schema(description = "配置中文名")
        String configName,

        @Schema(description = "配置分组：CUSTOMER_SERVICE 客服配置 / PAGE 页面配置 / ANNOUNCEMENT 公告配置 / PAY 支付配置",
                example = "CUSTOMER_SERVICE")
        String configGroup,

        @Schema(description = "配置内容（富文本 / 纯文本 / JSON）")
        String content,

        @Schema(description = "内容类型：TEXT / RICH_TEXT / JSON")
        String contentType,

        @Schema(description = "状态：ENABLED 启用 / DISABLED 停用")
        String status,

        @Schema(description = "备注")
        String remark) {
}
