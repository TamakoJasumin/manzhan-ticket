package com.manzhan.domain.volunteer.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.config.CommonProperties;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.signup.entity.SignupItem;
import com.manzhan.domain.signup.entity.SignupRecord;
import com.manzhan.domain.signup.mapper.SignupItemMapper;
import com.manzhan.domain.signup.mapper.SignupRecordMapper;
import com.manzhan.domain.user.entity.User;
import com.manzhan.domain.user.mapper.UserMapper;
import com.manzhan.domain.volunteer.entity.VolunteerProfile;
import com.manzhan.domain.volunteer.error.VolunteerErrorCode;
import com.manzhan.domain.volunteer.mapper.VolunteerProfileMapper;
import com.manzhan.domain.volunteer.model.VolunteerMyProfile;
import com.manzhan.domain.volunteer.model.VolunteerProfileView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 志愿者档案领域服务（BR-VOL-001 ~ 006，2026-10-13 用户裁决）。
 *
 * <p><b>职责边界</b>：档案生命周期（建档 / 违规 / 拉黑 / 解除）与专属资格的
 * 自动点亮重算。出勤流水的写入在 {@link VolunteerAttendanceService}（挂在签到事务尾部）。
 *
 * <p><b>建档挂点（唯一）</b>：志愿者报名项（{@code signup_item.category = VOLUNTEER}）
 * 审核通过（APPROVED）时懒建档 —— {@code SignupService#audit} 调 {@link #ensureProfile}。
 * C 端申证<b>不自动建档</b>：无档案直接业务异常（41303），避免「没服务过一次就有档案」的脏数据。
 *
 * <p><b>拉黑边界（BR-VOL-006）</b>：只写档案表；对 pass / order / ticket
 * <b>零触达</b> —— 黑名单用户购票入场完全不受影响，代码评审时重点确认这一点。
 *
 * <p>不读 SecurityContextHolder：operatorId 由调用方传入。
 */
@Service
public class VolunteerProfileService {

    private static final Logger log = LoggerFactory.getLogger(VolunteerProfileService.class);

    private final VolunteerProfileMapper profileMapper;
    private final UserMapper userMapper;
    private final CommonProperties properties;
    private final SignupRecordMapper signupRecordMapper;
    private final SignupItemMapper signupItemMapper;

    public VolunteerProfileService(VolunteerProfileMapper profileMapper,
                                   UserMapper userMapper,
                                   CommonProperties properties,
                                   SignupRecordMapper signupRecordMapper,
                                   SignupItemMapper signupItemMapper) {
        this.profileMapper = profileMapper;
        this.userMapper = userMapper;
        this.properties = properties;
        this.signupRecordMapper = signupRecordMapper;
        this.signupItemMapper = signupItemMapper;
    }

    // ==================== 执勤判定（BR-VOL-006 守卫 ③，V7） ====================

    /**
     * 该用户在该活动下是否处于「执勤」状态。
     *
     * <p><b>为什么放在志愿者域而不是让 {@code PassService} 直接查报名表</b>：
     * 「执勤」是志愿者域的语义（它由 {@code signup_item.category = VOLUNTEER} 定义），
     * 让通行证域去理解报名表结构会造成 ticket → signup 的双向依赖。
     * 放在这里，{@code PassService} 只需依赖已经注入的 {@link VolunteerProfileService}。
     *
     * <p><b>判定口径</b>：存在 {@code category = VOLUNTEER} 的报名项，且该用户在此项目下
     * 有 {@code status = APPROVED} 的记录。<b>不看签到</b> —— 申证通常发生在展前，
     * 那天还没到，{@code checked_in} 恒为 false。所以「录取即视为执勤意向」；
     * 录取后临时不来的人由运营线下处理，不由系统猜。
     *
     * @param userId  用户 ID
     * @param eventId 活动 ID
     * @return true = 本届在执勤名单
     */
    public boolean isOnDutyInEvent(Long userId, Long eventId) {
        if (userId == null || eventId == null) {
            return false;
        }
        List<SignupItem> volunteerItems = signupItemMapper.selectList(
                new LambdaQueryWrapper<SignupItem>()
                        .eq(SignupItem::getEventId, eventId)
                        .eq(SignupItem::getCategory, SignupItem.CATEGORY_VOLUNTEER));
        if (volunteerItems.isEmpty()) {
            return false;
        }
        Long count = signupRecordMapper.selectCount(new LambdaQueryWrapper<SignupRecord>()
                .eq(SignupRecord::getUserId, userId)
                .eq(SignupRecord::getStatus, SignupRecord.STATUS_APPROVED)
                .in(SignupRecord::getSignupItemId,
                        volunteerItems.stream().map(SignupItem::getId).toList()));
        return count != null && count > 0;
    }

    // ==================== 建档 ====================

    /**
     * 懒建档（志愿者报名项审核通过时调用）。
     *
     * <p>并发兜底：{@code uk_volunteer_profile_user} 冲突时回查已有档案返回。
     * {@code realnameId} 为空（志愿者项目未强制实名）时跳过建档并告警 ——
     * 档案与实名强关联（列 NOT NULL），静默造一份无实名的档案会破坏人证核验前提。
     *
     * @return 档案（已存在则返回既有行；跳过建档返回 null）
     */
    @Transactional
    public VolunteerProfile ensureProfile(Long userId, Long realnameId, String realnameMask,
                                          Long operatorId) {
        VolunteerProfile existing = findByUserId(userId);
        if (existing != null) {
            return existing;
        }
        if (realnameId == null) {
            log.warn("志愿者报名通过但缺少实名，跳过建档：userId={}", userId);
            return null;
        }
        VolunteerProfile profile = new VolunteerProfile();
        profile.setUserId(userId);
        profile.setRealnameId(realnameId);
        profile.setRealnameMask(realnameMask == null ? "" : realnameMask);
        profile.setAttendanceCount(0);
        profile.setViolationCount(0);
        profile.setExclusiveQualified(false);
        profile.setStatus(VolunteerProfile.STATUS_ACTIVE);
        profile.setCreatedBy(operatorId);
        profile.setUpdatedBy(operatorId);
        try {
            profileMapper.insert(profile);
        } catch (DuplicateKeyException e) {
            // 并发审核同一用户：唯一键兜底，回查既有档案
            return findByUserId(userId);
        }
        log.info("志愿者档案已建档：userId={}, profileId={}", userId, profile.getId());
        return profile;
    }

    // ==================== 查询 ====================

    public VolunteerProfile findByUserId(Long userId) {
        return profileMapper.selectOne(new LambdaQueryWrapper<VolunteerProfile>()
                .eq(VolunteerProfile::getUserId, userId));
    }

    public VolunteerProfile requireProfile(Long profileId) {
        VolunteerProfile profile = profileMapper.selectById(profileId);
        if (profile == null) {
            throw new BizException(VolunteerErrorCode.PROFILE_NOT_FOUND);
        }
        return profile;
    }

    /** 单个档案的完整视图（管理端详情 / 写操作返回体；关联用户编号与昵称）。 */
    public VolunteerProfileView getViewById(Long profileId) {
        VolunteerProfile profile = requireProfile(profileId);
        User user = userMapper.selectById(profile.getUserId());
        return toView(profile, user);
    }

    /** 档案分页（管理端列表；keyword 模糊匹配姓名脱敏快照）。 */
    public Page<VolunteerProfileView> pageProfiles(String status, Boolean qualified,
                                                   String keyword, PageQuery query) {
        LambdaQueryWrapper<VolunteerProfile> wrapper = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) {
            wrapper.eq(VolunteerProfile::getStatus, status.trim());
        }
        if (qualified != null) {
            wrapper.eq(VolunteerProfile::getExclusiveQualified, qualified);
        }
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(VolunteerProfile::getRealnameMask, keyword.trim());
        }
        wrapper.orderByDesc(VolunteerProfile::getAttendanceCount)
                .orderByDesc(VolunteerProfile::getId);
        Page<VolunteerProfile> page = profileMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
        List<VolunteerProfile> records = page.getRecords();
        // 空结果集时不能调 selectBatchIds：MyBatis-Plus 会生成 `WHERE id IN ()` 非法 SQL
        // （MariaDB 报 1064 语法错 → 500）。空页直接给空 Map，不查用户表。
        Map<Long, User> users = (records == null || records.isEmpty()) ? Map.of()
                : userMapper.selectBatchIds(
                                records.stream().map(VolunteerProfile::getUserId).distinct().toList())
                        .stream().collect(Collectors.toMap(User::getId, u -> u));
        Page<VolunteerProfileView> result = new Page<>(page.getCurrent(), page.getSize(),
                page.getTotal());
        result.setRecords(records.stream()
                .map(p -> toView(p, users.get(p.getUserId()))).toList());
        return result;
    }

    /** C 端「我的档案」；无档案返回 exists=false 的空态（不自动建档）。 */
    public VolunteerMyProfile myProfile(Long userId) {
        VolunteerProfile profile = findByUserId(userId);
        if (profile == null) {
            return new VolunteerMyProfile(false, null, null, null, null, null, null, null, null);
        }
        return new VolunteerMyProfile(true, profile.getId(), profile.getRealnameMask(),
                profile.getAttendanceCount(), level(profile), levelText(profile),
                Boolean.TRUE.equals(profile.getExclusiveQualified()),
                profile.getStatus(), statusText(profile.getStatus()));
    }

    // ==================== 违规 / 拉黑 ====================

    /** 记违规：violation_count + 1，并重算专属资格（有违规即熄灭）。 */
    @Transactional
    public VolunteerProfile recordViolation(Long operatorId, Long profileId, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BizException(VolunteerErrorCode.REASON_REQUIRED);
        }
        VolunteerProfile profile = requireProfile(profileId);
        profile.setViolationCount((profile.getViolationCount() == null ? 0 : profile.getViolationCount()) + 1);
        recalcExclusive(profile);
        profile.setUpdatedBy(operatorId);
        profileMapper.updateById(profile);
        log.info("志愿者记违规：profileId={}, operatorId={}, violationCount={}",
                profileId, operatorId, profile.getViolationCount());
        return profile;
    }

    /** 拉黑（原因必填；不触达 pass / order / ticket）。 */
    @Transactional
    public VolunteerProfile blacklist(Long operatorId, Long profileId, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BizException(VolunteerErrorCode.REASON_REQUIRED);
        }
        VolunteerProfile profile = requireProfile(profileId);
        if (VolunteerProfile.STATUS_BLACKLISTED.equals(profile.getStatus())) {
            throw new BizException(VolunteerErrorCode.STATUS_NOT_ALLOWED);
        }
        profile.setStatus(VolunteerProfile.STATUS_BLACKLISTED);
        profile.setBlacklistReason(reason);
        profile.setBlacklistedAt(LocalDateTime.now());
        recalcExclusive(profile);
        profile.setUpdatedBy(operatorId);
        profileMapper.updateById(profile);
        log.info("志愿者已拉黑：profileId={}, operatorId={}", profileId, operatorId);
        return profile;
    }

    /** 解除拉黑（出勤累计保留，等级按累计值恢复；资格重算恢复）。 */
    @Transactional
    public VolunteerProfile unblacklist(Long operatorId, Long profileId) {
        VolunteerProfile profile = requireProfile(profileId);
        if (!VolunteerProfile.STATUS_BLACKLISTED.equals(profile.getStatus())) {
            throw new BizException(VolunteerErrorCode.STATUS_NOT_ALLOWED);
        }
        profile.setStatus(VolunteerProfile.STATUS_ACTIVE);
        // 保留 blacklist_reason / blacklisted_at 作历史留痕，不回写 null
        recalcExclusive(profile);
        profile.setUpdatedBy(operatorId);
        profileMapper.updateById(profile);
        log.info("志愿者解除拉黑：profileId={}, operatorId={}", profileId, operatorId);
        return profile;
    }

    // ==================== 专属资格重算与等级派生 ====================

    /**
     * 重算专属资格（BR-VOL-004 / 005）：
     * {@code attendance_count >= 阈值 && violation_count == 0 && status = ACTIVE}。
     *
     * <p>只改内存字段，落库由调用方 {@code updateById} 完成（与其它字段同事务）。
     */
    public void recalcExclusive(VolunteerProfile profile) {
        int threshold = properties.getBiz().getVolunteer().getEliteThreshold();
        boolean qualified = VolunteerProfile.STATUS_ACTIVE.equals(profile.getStatus())
                && profile.getViolationCount() != null && profile.getViolationCount() == 0
                && profile.getAttendanceCount() != null && profile.getAttendanceCount() >= threshold;
        profile.setExclusiveQualified(qualified);
    }

    /** 等级派生：≥ 阈值 = SENIOR，否则 NEW（不落库）。 */
    public String level(VolunteerProfile profile) {
        int threshold = properties.getBiz().getVolunteer().getEliteThreshold();
        int count = profile.getAttendanceCount() == null ? 0 : profile.getAttendanceCount();
        return count >= threshold ? VolunteerProfile.LEVEL_SENIOR : VolunteerProfile.LEVEL_NEW;
    }

    public String levelText(VolunteerProfile profile) {
        return VolunteerProfile.LEVEL_SENIOR.equals(level(profile)) ? "老志愿者" : "新志愿者";
    }

    public static String statusText(String status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case VolunteerProfile.STATUS_ACTIVE -> "在册";
            case VolunteerProfile.STATUS_BLACKLISTED -> "已拉黑";
            default -> status;
        };
    }

    /**
     * 出勤累计 +1（由 {@link VolunteerAttendanceService} 在签到事务内调用）。
     *
     * <p>乐观锁兜底并发：同一用户并发出勤（极端场景）时后提交方触发
     * version 冲突 → 签到事务回滚重试，不会丢计数。
     * 档案缺失（历史数据未建档）时记 warn 跳过 —— 流水已落，计数由补偿对账。
     */
    @Transactional
    public void incrementAttendance(Long userId, LocalDateTime attendedAt) {
        VolunteerProfile profile = findByUserId(userId);
        if (profile == null) {
            log.warn("出勤流水落库但档案缺失，跳过计数：userId={}（请检查建档挂点）", userId);
            return;
        }
        LocalDateTime time = attendedAt == null ? LocalDateTime.now() : attendedAt;
        profile.setAttendanceCount((profile.getAttendanceCount() == null ? 0 : profile.getAttendanceCount()) + 1);
        if (profile.getFirstAttendanceTime() == null) {
            profile.setFirstAttendanceTime(time);
        }
        profile.setLastAttendanceTime(time);
        recalcExclusive(profile);
        profileMapper.updateById(profile);
    }

    // ==================== 内部 ====================

    private VolunteerProfileView toView(VolunteerProfile profile, User user) {
        return new VolunteerProfileView(profile.getId(), profile.getUserId(),
                user == null ? null : user.getUserNo(),
                user == null ? null : user.getNickname(),
                profile.getRealnameMask(), profile.getAttendanceCount(),
                profile.getViolationCount(),
                Boolean.TRUE.equals(profile.getExclusiveQualified()),
                level(profile), levelText(profile),
                profile.getStatus(), statusText(profile.getStatus()),
                profile.getBlacklistReason(), profile.getBlacklistedAt(),
                profile.getFirstAttendanceTime(), profile.getLastAttendanceTime(),
                profile.getRemark(), profile.getCreatedAt());
    }

    /** 供管理端列表批量取档案（按 id 集合）。 */
    public List<VolunteerProfile> listByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return profileMapper.selectBatchIds(ids);
    }

    /**
     * 按用户批量取档案（申证审核列表算 quickLane 用）。
     *
     * @return userId → 档案（无档案的用户不在 Map 中）
     */
    public Map<Long, VolunteerProfile> mapByUserIds(java.util.Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<Long> distinct = userIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            return Map.of();
        }
        return profileMapper.selectList(new LambdaQueryWrapper<VolunteerProfile>()
                        .in(VolunteerProfile::getUserId, distinct))
                .stream()
                .collect(Collectors.toMap(VolunteerProfile::getUserId, p -> p, (a, b) -> a));
    }
}
