package com.manzhan.domain.volunteer.model;

import java.time.LocalDateTime;

/**
 * C 端「可申证活动」行（志愿者档案页按届申证列表，V2 新增；V7 补不可申原因）。
 *
 * <p>口径（<b>2026-10-20 修订</b>，BR-VOL-006）：
 * <ul>
 *   <li>数据源 = {@code signup_item.category = VOLUNTEER} 的报名项目（不含 DRAFT）⊕ 所属活动；</li>
 *   <li>{@code mySignupStatus} = 本人在该项目的报名状态（无报名为 null）；</li>
 *   <li>{@code myApplyStatus} = 本人 VOLUNTEER 申证的审核状态（未申为 null）；</li>
 *   <li>{@code canApply} = 档案在册 且 <b>等级为 SENIOR</b> 且 <b>本届不执勤</b>
 *       且 活动未结束 且 无非终态申证 且 未持有效证。</li>
 *   <li>{@code ineligibleReason} / {@code ineligibleReasonText}：不可申时给出原因，
 *       避免前端只把按钮置灰而用户不知道为什么（V7 新增）。可申时为 null。</li>
 * </ul>
 *
 * <p><b>为什么要求「本届不执勤」</b>：执勤志愿者签到后拿到的是 {@code STAFF} 证，
 * 走 staff 通道；同一届再发一张 {@code VOLUNTEER} 观众证会让一个人有两条身份路径。
 */
public record VolunteerPassEvent(
        Long eventId,
        String eventTitle,
        String eventCoverUrl,
        LocalDateTime eventStartTime,
        LocalDateTime eventEndTime,
        String venue,
        Long signupItemId,
        String itemName,
        String itemStatus,
        Boolean signing,
        String mySignupStatus,
        Long myApplyId,
        String myApplyStatus,
        String myApplyStatusText,
        Long myPassId,
        Boolean canApply,
        String ineligibleReason,
        String ineligibleReasonText) {
}
