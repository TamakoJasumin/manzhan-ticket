package com.manzhan.api.admin.dto.signup;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * SIG-10 批量审核请求体（ADM-H05）。
 *
 * <p>与单条审核（SIG-07）的差异：<b>整批共用一条意见</b>（{@code opinion}），
 * 逐条执行、失败不回滚，详见 {@code SignupBatchAuditResult}。
 *
 * @param recordIds 报名记录 ID 列表（1 ~ 200 条）
 * @param decision 审核结论：{@code APPROVED} 通过 / {@code RETURNED} 退回 / {@code REJECTED} 未通过
 * @param opinion  统一审核意见；{@code RETURNED} / {@code REJECTED} 时必填（BR-SIG-007）
 */
public record SignupBatchAuditRequest(
        @NotEmpty(message = "请至少选择 1 条报名记录")
        List<@NotNull(message = "报名记录 ID 不能为空") Long> recordIds,

        @NotBlank(message = "缺少审核动作") String decision,

        String opinion) {
}
