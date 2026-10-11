package com.manzhan.api.miniapp.dto.marketing;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 兑换码兑换请求（API-C-107）。
 *
 * @param redeemCode 兑换码（大小写不敏感，由领域层 trim 后精确匹配）
 */
public record RedeemRequest(
        @NotBlank(message = "兑换码不能为空")
        @Size(max = 64, message = "兑换码长度不合法")
        @Schema(description = "兑换码", requiredMode = Schema.RequiredMode.REQUIRED, example = "MZ2026-XXXX-XXXX")
        String redeemCode) {
}
