package com.manzhan.domain.volunteer.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.signup.entity.SignupItem;
import com.manzhan.domain.signup.entity.SignupRecord;
import com.manzhan.domain.signup.mapper.SignupItemMapper;
import com.manzhan.domain.signup.mapper.SignupRecordMapper;
import com.manzhan.domain.ticket.entity.Pass;
import com.manzhan.domain.ticket.entity.PassApply;
import com.manzhan.domain.ticket.mapper.PassApplyMapper;
import com.manzhan.domain.ticket.mapper.PassMapper;
import com.manzhan.domain.ticket.service.PassService;
import com.manzhan.domain.volunteer.entity.VolunteerProfile;
import com.manzhan.domain.volunteer.model.VolunteerPassEvent;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * C 端志愿者档案页装配服务（V2 新增）。
 *
 * <p>「可申证活动」= {@code signup_item.category = VOLUNTEER} 的报名项目 ⊕ 所属活动
 * ⊕ 本人报名状态 ⊕ 本人 VOLUNTEER 申证状态（BR-VOL-006 逐届申证）。
 * 申证提交本身复用 {@link PassService#submitApply}（守卫在领域层），本类不重复校验。
 */
@Service
public class VolunteerConsoleService {

    private final SignupItemMapper signupItemMapper;
    private final SignupRecordMapper signupRecordMapper;
    private final EventMapper eventMapper;
    private final PassApplyMapper passApplyMapper;
    private final PassMapper passMapper;
    private final VolunteerProfileService volunteerProfileService;

    public VolunteerConsoleService(SignupItemMapper signupItemMapper,
                                   SignupRecordMapper signupRecordMapper,
                                   EventMapper eventMapper,
                                   PassApplyMapper passApplyMapper,
                                   PassMapper passMapper,
                                   VolunteerProfileService volunteerProfileService) {
        this.signupItemMapper = signupItemMapper;
        this.signupRecordMapper = signupRecordMapper;
        this.eventMapper = eventMapper;
        this.passApplyMapper = passApplyMapper;
        this.passMapper = passMapper;
        this.volunteerProfileService = volunteerProfileService;
    }

    /**
     * 可申证活动列表（活动开始时间倒序）。
     *
     * @param userId 当前用户（档案不存在时照常返回列表，canApply 按 41303 语义为 false）
     */
    public List<VolunteerPassEvent> passEvents(Long userId) {
        List<SignupItem> items = signupItemMapper.selectList(
                new LambdaQueryWrapper<SignupItem>()
                        .eq(SignupItem::getCategory, SignupItem.CATEGORY_VOLUNTEER)
                        .ne(SignupItem::getStatus, SignupItem.STATUS_DRAFT)
                        .orderByAsc(SignupItem::getSort));
        if (items.isEmpty()) {
            return List.of();
        }
        Map<Long, Event> events = eventMapper.selectBatchIds(
                        items.stream().map(SignupItem::getEventId).distinct().toList())
                .stream().collect(Collectors.toMap(Event::getId, e -> e));

        // 本人报名状态（按项目取最近一条）
        List<Long> itemIds = items.stream().map(SignupItem::getId).toList();
        List<SignupRecord> mySignupList = signupRecordMapper.selectList(
                new LambdaQueryWrapper<SignupRecord>()
                        .eq(SignupRecord::getUserId, userId)
                        .in(SignupRecord::getSignupItemId, itemIds));
        Map<Long, SignupRecord> mySignups = mySignupList.stream()
                .collect(Collectors.toMap(SignupRecord::getSignupItemId, r -> r, (a, b) -> a));

        // 执勤判定（BR-VOL-006 守卫 ③）：本人已通过审核的志愿者报名项 → 其所属活动视为「本届执勤」。
        // 一次性从 mySignupList 算出，避免逐项调用 isOnDutyInEvent 造成 N+1。
        Map<Long, Long> itemToEvent = items.stream()
                .collect(Collectors.toMap(SignupItem::getId, SignupItem::getEventId, (a, b) -> a));
        Set<Long> onDutyEventIds = mySignupList.stream()
                .filter(r -> SignupRecord.STATUS_APPROVED.equals(r.getStatus()))
                .map(r -> itemToEvent.get(r.getSignupItemId()))
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        // 本人 VOLUNTEER 申证（按活动取最近一条；RETURNED 属非终态，阻断重复申证）
        List<PassApply> myApplies = passApplyMapper.selectList(
                new LambdaQueryWrapper<PassApply>()
                        .eq(PassApply::getUserId, userId)
                        .eq(PassApply::getPassType, PassApply.PASS_TYPE_VOLUNTEER)
                        .orderByDesc(PassApply::getCreatedAt));
        Map<Long, PassApply> latestApplyByEvent = myApplies.stream()
                .collect(Collectors.toMap(PassApply::getEventId, a -> a, (a, b) -> a));

        // 已持有的有效 VOLUNTEER 证（BR-PASS-002：持有即禁重复申证）
        Map<Long, Pass> heldPasses = passMapper.selectList(
                        new LambdaQueryWrapper<Pass>()
                                .eq(Pass::getUserId, userId)
                                .eq(Pass::getType, Pass.TYPE_VOLUNTEER)
                                .ne(Pass::getStatus, Pass.STATUS_VOIDED))
                .stream()
                .collect(Collectors.toMap(Pass::getEventId, p -> p, (a, b) -> a));

        VolunteerProfile profile = volunteerProfileService.findByUserId(userId);
        boolean profileOk = VolunteerProfile.isActive(profile);
        // 等级判定（BR-VOL-006 守卫 ②）：SENIOR 才可申领观众身份通行证
        boolean senior = profileOk
                && VolunteerProfile.LEVEL_SENIOR.equals(volunteerProfileService.level(profile));
        LocalDateTime now = LocalDateTime.now();

        return items.stream()
                .map(item -> {
                    Event event = events.get(item.getEventId());
                    if (event == null) {
                        return null;
                    }
                    SignupRecord mySignup = mySignups.get(item.getId());
                    PassApply myApply = latestApplyByEvent.get(item.getEventId());
                    boolean eventEnded = event.getEndTime() != null
                            && event.getEndTime().isBefore(now);
                    // 2026-10-20：只有 PENDING 阻断（审核中别再点）；
                    // RETURNED 不再阻断 —— C 端独立重提端点已删除，
                    // 「退回后再点申证」就是重提（后端复用退回单），若这里仍按非终态拦，
                    // 用户被退回一次就永远申不了。
                    boolean applying = myApply != null
                            && PassApply.AUDIT_PENDING.equals(myApply.getAuditStatus());
                    boolean held = heldPasses.containsKey(item.getEventId());
                    boolean onDuty = onDutyEventIds.contains(item.getEventId());
                    boolean canApply = profileOk && senior && !onDuty
                            && !eventEnded && !applying && !held;
                    // 不可申原因：按「用户下一步该做什么」排序，而不是按代码分支顺序。
                    // 前端直接展示 reasonText，避免按钮灰了却没人知道为什么。
                    String reason = null;
                    String reasonText = null;
                    if (!profileOk) {
                        reason = "NO_PROFILE";
                        reasonText = "请先报名志愿者招募项目";
                    } else if (!senior) {
                        reason = "NOT_SENIOR";
                        reasonText = "仅老志愿者可申领";
                    } else if (onDuty) {
                        reason = "ON_DUTY";
                        reasonText = "本届执勤中，凭执勤证走 staff 通道";
                    } else if (held) {
                        reason = "HELD";
                        reasonText = "已持有本届通行证";
                    } else if (applying) {
                        reason = "APPLYING";
                        reasonText = "申证审核中";
                    } else if (eventEnded) {
                        reason = "EVENT_ENDED";
                        reasonText = "活动已结束";
                    }
                    return new VolunteerPassEvent(
                            event.getId(), event.getTitle(), event.getCoverUrl(),
                            event.getStartTime(), event.getEndTime(), event.getVenue(),
                            item.getId(), item.getName(), item.getStatus(),
                            SignupItem.STATUS_SIGNING.equals(item.getStatus()),
                            mySignup == null ? null : mySignup.getStatus(),
                            myApply == null ? null : myApply.getId(),
                            myApply == null ? null : myApply.getAuditStatus(),
                            myApply == null ? null
                                    : PassService.auditStatusText(myApply.getAuditStatus()),
                            myApply == null ? null : myApply.getPassId(),
                            canApply, reason, reasonText);
                })
                .filter(vo -> vo != null)
                .sorted(Comparator.comparing(VolunteerPassEvent::eventStartTime,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }
}
