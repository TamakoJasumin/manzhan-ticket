package com.manzhan.api.admin.dto.event;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/**
 * EVT-12 提交活动审核请求体（ADM-C07）。
 *
 * <p><b>为什么不与 EVT-13 共用 {@code EventReviewRequest}</b>：审核结论
 * （{@code EventReviewRequest.approved}）是「审批动作」的输入，而「提交送审」
 * 这一步<b>根本还没有结论</b>。若复用同一个 DTO，送审就被 {@code @NotNull}
 * 拦成 40002「请选择审核结果」，语义不通。两个接口因此各用各的请求体。
 *
 * <p>提交请求体只有一个可空的 {@code opinion}：运营发起送审时通常只是把稿子推上去，
 * 是否有说明看现场习惯；领域侧的驳回意见必填校验（41025）只作用于 EVT-13，
 * 与本字段无关。
 *
 * @param opinion 送审说明（可空，记录到 {@code event.remark}）
 */
@Schema(description = "提交活动审核请求")
public record EventSubmitReviewRequest(

        @Schema(description = "送审说明（可空，≤500 字）")
        @Size(max = 500, message = "送审说明不超过 500 字")
        String opinion) {
}
