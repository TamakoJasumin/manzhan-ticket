package com.manzhan.domain.volunteer.model;

import java.time.LocalDateTime;

/**
 * C 端「可申证活动」行（志愿者档案页按届申证列表，V2 新增）。
 *
 * <p>口径：
 * <ul>
 *   <li>数据源 = {@code signup_item.category = VOLUNTEER} 的报名项目（不含 DRAFT）⊕ 所属活动；</li>
 *   <li>{@code mySignupStatus} = 本人在该项目的报名状态（无报名为 null）；</li>
 *   <li>{@code myApplyStatus} = 本人 VOLUNTEER 申证的审核状态（未申为 null）；
 *       {@code RETURNED} 属非终态（可重提），此时 {@code canApply = false}；</li>
 *   <li>{@code canApply}：活动未结束 且 无非终态申证（PENDING/RETURNED）且 未持有效志愿者证。
 *       <b>不要求志愿者报名已通过</b> —— 能否上岗由运营在申证审核时把关（2026-10-12 裁决）。</li>
 * </ul>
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
        Boolean canApply) {
}
