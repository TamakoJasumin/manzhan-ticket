package com.manzhan.domain.volunteer.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.signup.entity.SignupItem;
import com.manzhan.domain.signup.entity.SignupRecord;
import com.manzhan.domain.signup.mapper.SignupItemMapper;
import com.manzhan.domain.volunteer.entity.VolunteerAttendance;
import com.manzhan.domain.volunteer.mapper.VolunteerAttendanceMapper;
import com.manzhan.domain.volunteer.model.VolunteerAttendanceItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 志愿者有效出勤流水领域服务（BR-VOL-003）。
 *
 * <p><b>写入挂点（仅两处，均在签到事务尾部）</b>：
 * C 端自助签到 {@code SignupSubmitService#checkin}（CHECKIN_SELF）与
 * 管理端手工补签 {@code SignupService#manualCheckin}（CHECKIN_MANUAL）。
 * 前置条件由签到方法保证：{@code status = APPROVED} 且 {@code checked_in = 0}。
 *
 * <p><b>幂等双保险</b>：先按 {@code signup_record_id} 查重，再靠
 * {@code uk_volunteer_attendance_record} 的 DuplicateKeyException 兜底 ——
 * 即使签到逻辑将来出现并发重放，同一报名也至多记一次出勤。
 *
 * <p><b>本类不自己开事务</b>：跟随调用方的签到事务（同提交同回滚）。
 */
@Service
public class VolunteerAttendanceService {

    private static final Logger log = LoggerFactory.getLogger(VolunteerAttendanceService.class);

    private final VolunteerAttendanceMapper attendanceMapper;
    private final VolunteerProfileService profileService;
    private final EventMapper eventMapper;
    private final SignupItemMapper signupItemMapper;

    public VolunteerAttendanceService(VolunteerAttendanceMapper attendanceMapper,
                                      VolunteerProfileService profileService,
                                      EventMapper eventMapper,
                                      SignupItemMapper signupItemMapper) {
        this.attendanceMapper = attendanceMapper;
        this.profileService = profileService;
        this.eventMapper = eventMapper;
        this.signupItemMapper = signupItemMapper;
    }

    /**
     * 记录一次有效出勤（签到成功后调用；只在 {@code signup_item.category = VOLUNTEER} 时）。
     *
     * <p>幂等：已存在同 signup_record 的流水直接跳过（不抛错，签到本身是成功语义）。
     * 落库后同步档案计数并重算专属资格。
     *
     * @param record     已签到成功的报名记录（APPROVED + checked_in）
     * @param source     {@link VolunteerAttendance#SOURCE_CHECKIN_SELF} / {@link VolunteerAttendance#SOURCE_CHECKIN_MANUAL}
     * @param operatorId 自助签到 = 本人 user.id；补签 = admin_user.id
     */
    public void recordAttendance(SignupRecord record, String source, Long operatorId) {
        if (record == null || record.getId() == null || record.getUserId() == null) {
            return;
        }
        Long existed = attendanceMapper.selectCount(new LambdaQueryWrapper<VolunteerAttendance>()
                .eq(VolunteerAttendance::getSignupRecordId, record.getId()));
        if (existed != null && existed > 0) {
            return;
        }
        VolunteerAttendance attendance = new VolunteerAttendance();
        attendance.setSignupRecordId(record.getId());
        attendance.setUserId(record.getUserId());
        attendance.setEventId(record.getEventId());
        attendance.setSignupItemId(record.getSignupItemId());
        attendance.setAttendedAt(record.getCheckinTime());
        attendance.setSource(source);
        attendance.setCreatedBy(operatorId);
        try {
            attendanceMapper.insert(attendance);
        } catch (DuplicateKeyException e) {
            log.info("出勤流水幂等跳过：signupRecordId={}", record.getId());
            return;
        }
        profileService.incrementAttendance(record.getUserId(), record.getCheckinTime());
        log.info("志愿者出勤已记录：userId={}, signupRecordId={}, source={}",
                record.getUserId(), record.getId(), source);
    }

    /** 某用户的出勤流水分页（管理端档案详情 / C 端档案页共用）。 */
    public Page<VolunteerAttendanceItem> pageByUser(Long userId, PageQuery query) {
        LambdaQueryWrapper<VolunteerAttendance> wrapper = new LambdaQueryWrapper<VolunteerAttendance>()
                .eq(VolunteerAttendance::getUserId, userId)
                .orderByDesc(VolunteerAttendance::getAttendedAt)
                .orderByDesc(VolunteerAttendance::getId);
        Page<VolunteerAttendance> page = attendanceMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
        return toItemPage(page);
    }

    // ==================== 内部 ====================

    private Page<VolunteerAttendanceItem> toItemPage(Page<VolunteerAttendance> page) {
        List<Long> eventIds = page.getRecords().stream()
                .map(VolunteerAttendance::getEventId).distinct().toList();
        List<Long> itemIds = page.getRecords().stream()
                .map(VolunteerAttendance::getSignupItemId).distinct().toList();
        Map<Long, String> eventTitles = eventIds.isEmpty() ? Map.of()
                : eventMapper.selectBatchIds(eventIds).stream()
                        .collect(Collectors.toMap(Event::getId, Event::getTitle));
        Map<Long, String> itemNames = itemIds.isEmpty() ? Map.of()
                : signupItemMapper.selectBatchIds(itemIds).stream()
                        .collect(Collectors.toMap(SignupItem::getId, SignupItem::getName));
        Page<VolunteerAttendanceItem> result = new Page<>(page.getCurrent(), page.getSize(),
                page.getTotal());
        result.setRecords(page.getRecords().stream().map(a -> new VolunteerAttendanceItem(
                        a.getId(), a.getSignupRecordId(), a.getEventId(),
                        eventTitles.get(a.getEventId()), a.getSignupItemId(),
                        itemNames.get(a.getSignupItemId()), a.getAttendedAt(),
                        a.getSource(), sourceText(a.getSource())))
                .toList());
        return result;
    }

    public static String sourceText(String source) {
        if (source == null) {
            return null;
        }
        return switch (source) {
            case VolunteerAttendance.SOURCE_CHECKIN_SELF -> "自助签到";
            case VolunteerAttendance.SOURCE_CHECKIN_MANUAL -> "手工补签";
            default -> source;
        };
    }
}
