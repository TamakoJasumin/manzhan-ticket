package com.manzhan.api.admin.dto.cms;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Map;

/**
 * CMS-12 内容审核规则请求体（整包规则，去掉 GET 的 3 个只读字段）。
 *
 * <p>取值校验（{@code defaultAction} 与 {@code levelAction.*} ∈
 * {@code {NONE,REJECT,REVIEW,REPLACE}}）由领域层 {@code CmsService#saveAuditRules} 完成，
 * 非法时返回 {@code 40002}。
 *
 * @param enabled       规则总开关（省略默认 true）
 * @param defaultAction 兜底处置动作（省略默认 REJECT）
 * @param replacement   REPLACE 默认替换符（省略默认 ***）
 * @param levelAction   敏感词 level → 处置动作映射（省略默认内置映射）
 * @param remark        备注
 */
@Schema(description = "内容审核规则请求")
public record AuditRulesRequest(

        @Schema(description = "规则总开关（省略默认 true）")
        Boolean enabled,

        @Schema(description = "兜底动作：NONE/REJECT/REVIEW/REPLACE（省略默认 REJECT）")
        String defaultAction,

        @Schema(description = "REPLACE 替换符（省略默认 ***）")
        String replacement,

        @Schema(description = "level → 动作映射")
        Map<String, String> levelAction,

        @Schema(description = "备注")
        String remark) {
}
