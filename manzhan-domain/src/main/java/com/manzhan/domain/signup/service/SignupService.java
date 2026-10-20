package com.manzhan.domain.signup.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.signup.entity.SignupCheckin;
import com.manzhan.domain.signup.entity.SignupItem;
import com.manzhan.domain.signup.entity.SignupMaterial;
import com.manzhan.domain.signup.entity.SignupRecord;
import com.manzhan.domain.signup.error.SignupErrorCode;
import com.manzhan.domain.signup.error.SignupOperationErrorCode;
import com.manzhan.domain.signup.mapper.SignupCheckinMapper;
import com.manzhan.domain.signup.mapper.SignupItemMapper;
import com.manzhan.domain.signup.mapper.SignupMaterialMapper;
import com.manzhan.domain.signup.mapper.SignupRecordMapper;
import com.manzhan.domain.signup.model.SignupBatchAuditResult;
import com.manzhan.domain.signup.model.SignupCheckinQueueItem;
import com.manzhan.domain.ticket.service.PassIssueService;
import com.manzhan.domain.user.entity.User;
import com.manzhan.domain.user.mapper.UserMapper;
import com.manzhan.domain.volunteer.entity.VolunteerAttendance;
import com.manzhan.domain.volunteer.service.VolunteerAttendanceService;
import com.manzhan.domain.volunteer.service.VolunteerProfileService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 报名管理领域服务（SIG-01 ~ SIG-13，ADM-H01 ~ H07）。
 *
 * <p><b>合并说明</b>：本类由原 {@code SignupService}（P0，SIG-01~08）、
 * {@code SignupBatchService}（SIG-10/11）、{@code SignupCheckinService}（SIG-12/13）
 * 三个类合并而来，合并目的是消除「同一业务域的影子服务」，
 * <b>方法体逐行照搬，未改任何业务逻辑 / 参数 / 错误码</b>。
 *
 * <p><b>★ 一处必须保留的结构：{@link #selfProvider}（自注入代理）</b>
 * 原 {@code SignupBatchService#batchAudit} 是注入 {@code SignupService} 后
 * 调用 {@code signupService.audit(...)} 的。合并进同一个类后如果改成
 * {@code this.audit(...)}，调用会<b>绕过 Spring AOP 代理</b>，
 * {@code @Transactional} 失效 —— 「逐条独立事务、单条失败不整批回滚」的设计
 * （见 {@link #batchAudit}）会被静默破坏。因此这里用
 * {@code ObjectProvider<SignupService>} 做<b>安全的自注入</b>取得代理再调用，
 * 保证合并前后事务语义完全一致。
 * （{@code ObjectProvider} 是 Spring 官方推荐的破环方式，构造期不解析目标 bean，
 * 不会触发循环依赖。）
 *
 * <p><b>审核三态</b>：通过（APPROVED，校验名额并累加 approved_count）/ 退回（RETURNED，
 * 可重提，return_count+1）/ 未通过（REJECTED）；退回与未通过意见必填。
 * 材料下载（SIG-09）待 MinIO 签名 URL 集成，本轮只提供元数据列表。
 */
@Service
public class SignupService {

    /** 单次批量审核条数上限（防刷与防超长事务） */
    private static final int MAX_BATCH_SIZE = 200;

    /** 单次导出行数上限（与通用导出任务通道的体量约束一致） */
    private static final long MAX_EXPORT_ROWS = 20000L;

    private final SignupItemMapper itemMapper;
    private final SignupRecordMapper recordMapper;
    private final SignupMaterialMapper materialMapper;
    private final SignupCheckinMapper checkinMapper;
    private final UserMapper userMapper;
    private final ObjectProvider<SignupService> selfProvider;
    private final VolunteerProfileService volunteerProfileService;
    private final VolunteerAttendanceService volunteerAttendanceService;
    private final PassIssueService passIssueService;

    public SignupService(SignupItemMapper itemMapper,
                         SignupRecordMapper recordMapper,
                         SignupMaterialMapper materialMapper,
                         SignupCheckinMapper checkinMapper,
                         UserMapper userMapper,
                         ObjectProvider<SignupService> selfProvider,
                         VolunteerProfileService volunteerProfileService,
                         VolunteerAttendanceService volunteerAttendanceService,
                         PassIssueService passIssueService) {
        this.itemMapper = itemMapper;
        this.recordMapper = recordMapper;
        this.materialMapper = materialMapper;
        this.checkinMapper = checkinMapper;
        this.userMapper = userMapper;
        this.selfProvider = selfProvider;
        this.volunteerProfileService = volunteerProfileService;
        this.volunteerAttendanceService = volunteerAttendanceService;
        this.passIssueService = passIssueService;
    }

    // ==================== 项目（SIG-01 ~ 04） ====================

    public Page<SignupItem> pageItems(Long eventId, String status, String keyword, PageQuery query) {
        LambdaQueryWrapper<SignupItem> wrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            wrapper.eq(SignupItem::getEventId, eventId);
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(SignupItem::getStatus, status);
        }
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(SignupItem::getName, keyword);
        }
        wrapper.orderByAsc(SignupItem::getSort).orderByDesc(SignupItem::getId);
        return itemMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    public SignupItem requireItem(Long id) {
        SignupItem item = itemMapper.selectById(id);
        if (item == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return item;
    }

    @Transactional
    public Long createItem(Long operatorId, SignupItem item) {
        validateTime(item);
        normalizeCategory(item);
        validateGrantConfig(item, null);
        if (item.getStatus() == null || item.getStatus().isBlank()) {
            item.setStatus(SignupItem.STATUS_DRAFT);
        }
        item.setApprovedCount(0);
        item.setCreatedBy(operatorId);
        item.setUpdatedBy(operatorId);
        itemMapper.insert(item);
        return item.getId();
    }

    @Transactional
    public void updateItem(Long operatorId, Long id, SignupItem patch, Long version) {
        SignupItem item = requireItem(id);
        if (patch.getSignupStartTime() != null || patch.getSignupEndTime() != null) {
            validateTime(patch);
        }
        normalizeCategory(patch);
        validateGrantConfig(patch, item);
        patch.setId(id);
        patch.setVersion(version);
        patch.setUpdatedBy(operatorId);
        if (itemMapper.updateById(patch) == 0) {
            throw new BizException(CommonErrorCode.CONCURRENT_CONFLICT);
        }
        // 「取消发证」需要显式置空：updateById 会忽略 null，见 mapper 方法注释
        if (patch.getGrantPassType() == null) {
            itemMapper.clearGrantPassType(id);
        }
    }

    /**
     * 报名类别校验（V7：管理端终于能给 category 赋值了）。
     *
     * <p>空值不处理 —— 新建走 DB 默认 {@code NORMAL}，编辑时 MyBatis-Plus 忽略 null
     * 即保持原值。这里只拦非法值。
     */
    private void normalizeCategory(SignupItem item) {
        String category = item.getCategory();
        if (category == null || category.isBlank()) {
            return;
        }
        if (!SignupItem.CATEGORY_NORMAL.equals(category)
                && !SignupItem.CATEGORY_VOLUNTEER.equals(category)) {
            throw new BizException(40002, "报名类别不合法：仅支持 NORMAL / VOLUNTEER");
        }
    }

    /**
     * 发证配置校验（BR-PASS-012 / BR-VAL-058b）。
     *
     * <p>三条规则，每条都对应一个「不拦会在更晚、更贵的地方炸」的场景：
     * <ol>
     *   <li><b>类型必须在白名单</b>：白名单不含 VOLUNTEER（该类型只走申证审核），
     *       运营若误配，运行期 {@code PassIssueService} 会静默跳过 —— 表现为
     *       「审核通过了但没有证」，排查成本远高于保存时报错。</li>
     *   <li><b>必须要求实名</b>：{@code pass.realname_id} 是 NOT NULL，
     *       报名未收实名时发证必然失败，而失败点在审核员点「通过」的那一刻。</li>
     *   <li><b>STAFF 必须挂在志愿者招募项下</b>：STAFF 证代表执勤，
     *       挂到普通报名项上会让观众拿到 staff 通道凭证。</li>
     * </ol>
     *
     * @param patch    本次提交的字段（可能只带部分字段）
     * @param existing 数据库原值（新建时传 null），用于补全 patch 未带的字段
     */
    private void validateGrantConfig(SignupItem patch, SignupItem existing) {
        String grant = patch.getGrantPassType();
        if (grant == null || grant.isBlank()) {
            patch.setGrantPassType(null);
            return;
        }
        grant = grant.trim();
        patch.setGrantPassType(grant);
        if (!SignupItem.GRANT_ALL.contains(grant)) {
            throw new BizException(40002,
                    "发证类型不合法：仅支持 COSER_FREE / OFFICIAL_PHOTOGRAPHER / STAFF");
        }
        Boolean requireRealname = patch.getRequireRealname() != null
                ? patch.getRequireRealname()
                : (existing == null ? null : existing.getRequireRealname());
        if (!Boolean.TRUE.equals(requireRealname)) {
            throw new BizException(40002, "配置发证的报名项必须要求实名（通行证需绑定实名信息）");
        }
        String category = patch.getCategory() != null
                ? patch.getCategory()
                : (existing == null ? null : existing.getCategory());
        if (SignupItem.GRANT_STAFF.equals(grant)
                && !SignupItem.CATEGORY_VOLUNTEER.equals(category)) {
            throw new BizException(40002, "工作人员证仅适用于志愿者招募项");
        }
    }

    /** SIG-04：删除项目。已有报名记录即拒绝（逻辑删除）。 */
    @Transactional
    public void deleteItem(Long id) {
        requireItem(id);
        Long count = recordMapper.selectCount(
                new LambdaQueryWrapper<SignupRecord>().eq(SignupRecord::getSignupItemId, id));
        if (count != null && count > 0) {
            throw new BizException(SignupErrorCode.ITEM_IN_USE);
        }
        itemMapper.deleteById(id);
    }

    // ==================== 记录与审核（SIG-05 ~ 08） ====================

    public Page<SignupRecord> pageRecords(Long itemId, Long eventId, String status,
                                          String keyword, PageQuery query) {
        LambdaQueryWrapper<SignupRecord> wrapper = new LambdaQueryWrapper<>();
        if (itemId != null) {
            wrapper.eq(SignupRecord::getSignupItemId, itemId);
        }
        if (eventId != null) {
            wrapper.eq(SignupRecord::getEventId, eventId);
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(SignupRecord::getStatus, status);
        }
        wrapper.orderByAsc(SignupRecord::getCreatedAt).orderByAsc(SignupRecord::getId);
        return recordMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    public SignupRecord requireRecord(Long id) {
        SignupRecord record = recordMapper.selectById(id);
        if (record == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return record;
    }

    /**
     * 待签到队列（SIG-13 的手签到名单，供核销员 H5 使用）。
     *
     * <p><b>过滤条件与 {@link #manualCheckin} 的校验链严格一致</b>：
     * {@code status = APPROVED}（BR-SIG-010，40723）且 {@code checkedIn != true}
     * （40701）。二者缺一不可 —— 少任何一个都会让队列里出现「点了签到却报错」的行。
     *
     * <p><b>为什么 {@code checkedIn} 用 {@code ne(true)} 而非 {@code eq(false)}</b>：
     * 历史数据可能为 {@code NULL}（{@code checked_in} 无 NOT NULL 约束），
     * {@code eq(false)} 会把它们漏掉，而那些记录恰恰是<b>能签到</b>的。
     *
     * <p><b>不按 {@code signup_item.checkin_enabled} 过滤</b>：该开关尚未接入
     * {@link #manualCheckin}（只在项目增改时写入）。若队列按它过滤，
     * 会出现「队列没有、但直接调签到仍成功」的行为不一致。详见
     * {@link SignupCheckinQueueItem} 类注释。
     *
     * <p>项目名称与 {@code checkinEnabled} 由 {@link #itemsByIds} 批量回填，
     * 不做 N+1 查询。
     */
    public Page<SignupCheckinQueueItem> pageCheckinQueue(Long itemId, Long eventId,
                                                         PageQuery query) {
        LambdaQueryWrapper<SignupRecord> wrapper = new LambdaQueryWrapper<>();
        if (itemId != null) {
            wrapper.eq(SignupRecord::getSignupItemId, itemId);
        }
        if (eventId != null) {
            wrapper.eq(SignupRecord::getEventId, eventId);
        }
        wrapper.eq(SignupRecord::getStatus, SignupRecord.STATUS_APPROVED);
        // 未签到：false 或 NULL 都算（历史数据无 NOT NULL 约束）
        wrapper.ne(SignupRecord::getCheckedIn, true);
        wrapper.orderByAsc(SignupRecord::getCreatedAt).orderByAsc(SignupRecord::getId);
        Page<SignupRecord> page = recordMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);

        Map<Long, SignupItem> items = itemsByIds(
                page.getRecords().stream().map(SignupRecord::getSignupItemId).toList());
        Page<SignupCheckinQueueItem> result = new Page<>(page.getCurrent(), page.getSize(),
                page.getTotal());
        result.setRecords(page.getRecords().stream().map(record -> {
            SignupItem item = items.get(record.getSignupItemId());
            return new SignupCheckinQueueItem(
                    record.getId(),
                    record.getSignupNo(),
                    record.getSignupItemId(),
                    item == null ? null : item.getName(),
                    record.getEventId(),
                    record.getRealnameMask(),
                    Boolean.TRUE.equals(record.getCheckedIn()),
                    record.getCheckinTime(),
                    record.getCheckinType(),
                    item != null && Boolean.TRUE.equals(item.getCheckinEnabled()),
                    record.getCreatedAt());
        }).toList());
        return result;
    }

    public List<SignupMaterial> materialsOf(Long recordId) {
        return materialMapper.selectList(
                new LambdaQueryWrapper<SignupMaterial>()
                        .eq(SignupMaterial::getSignupRecordId, recordId)
                        .orderByAsc(SignupMaterial::getSort));
    }

    /**
     * SIG-07：单条审核（action：APPROVED / RETURNED / REJECTED）。
     * 退回与未通过意见必填；通过校验名额并累加 approved_count。
     */
    @Transactional
    public SignupRecord audit(Long auditorId, String auditorName, Long recordId,
                              String action, String opinion) {
        if (!SignupRecord.STATUS_APPROVED.equals(action)
                && !SignupRecord.STATUS_RETURNED.equals(action)
                && !SignupRecord.STATUS_REJECTED.equals(action)) {
            throw new BizException(SignupErrorCode.STATUS_NOT_ALLOWED);
        }
        if (!SignupRecord.STATUS_APPROVED.equals(action)
                && (opinion == null || opinion.isBlank())) {
            throw new BizException(SignupErrorCode.OPINION_REQUIRED);
        }
        SignupRecord record = requireRecord(recordId);
        if (!SignupRecord.STATUS_PENDING.equals(record.getStatus())) {
            throw new BizException(SignupErrorCode.STATUS_NOT_ALLOWED);
        }
        // 提到 if 外：审核通过后要按 item 的发证配置决定是否发证（见方法尾）
        SignupItem item = null;
        if (SignupRecord.STATUS_APPROVED.equals(action)) {
            item = requireItem(record.getSignupItemId());
            // ★ 2026-10-15（审查修复 P1-2）：名额判定与自增下沉为一条条件 UPDATE。
            // 旧实现「先查 quota → 内存 +1 → updateById」且不检查返回值：并发双审时
            // 两边都读到「还剩 1 个名额」、都写回 quota，实际通过数超配额（并发写丢失）。
            // 同文件的 updateItem 与 PassApplyAdminService#audit 都已检查 updateById == 0，
            // 此处是遗漏；现在由 DB 的 WHERE 保证不超发，影响行数即判定依据。
            if (itemMapper.increaseApprovedCount(item.getId()) == 0) {
                throw new BizException(SignupErrorCode.QUOTA_FULL);
            }
            // 志愿者招募项审核通过：懒建档（BR-VOL-001，uk 兜底并发；缺实名则告警跳过）
            if (SignupItem.isVolunteerCategory(item)) {
                volunteerProfileService.ensureProfile(record.getUserId(), record.getRealnameId(),
                        record.getRealnameMask(), auditorId);
            }
        }
        record.setStatus(action);
        record.setAuditorId(auditorId);
        record.setAuditorName(auditorName);
        record.setAuditTime(LocalDateTime.now());
        record.setAuditOpinion(opinion);
        if (SignupRecord.STATUS_RETURNED.equals(action)) {
            record.setReturnCount((record.getReturnCount() == null ? 0 : record.getReturnCount()) + 1);
        }
        record.setUpdatedBy(auditorId);
        recordMapper.updateById(record);

        // ★ 报名联动发证（BR-PASS-012，V7）：配置了「审核通过即发证」的报名项，
        // 在本事务内直接发 pass。放在 updateById 之后是刻意的 —— 发证服务会按
        // source_signup_record_id 做幂等查询，若放在状态回写之前，并发场景下
        // 另一个线程看到的状态仍是 PENDING，会误判成「未审核」。
        // 发证失败不吞异常：让整个审核回滚，保证「审核通过必有证」。
        if (item != null && item.grantsOnAudit()) {
            passIssueService.issueForSignup(record, item, auditorId);
        }
        return record;
    }

    private void validateTime(SignupItem item) {
        if (item.getSignupStartTime() != null && item.getSignupEndTime() != null
                && !item.getSignupEndTime().isAfter(item.getSignupStartTime())) {
            throw new BizException(40002, "报名截止时间必须晚于开始时间");
        }
    }

    // ==================== SIG-10 批量审核 ====================

    /**
     * SIG-10：统一意见批量审核（逐条返回明细，不整批回滚）。
     *
     * <p><b>状态机一律复用 {@link #audit}</b>：本方法不另写一套语义相反的审核逻辑，
     * 只在批量外壳上做「统一意见校验 + 逐条独立提交 + 失败明细收集」，
     * 保证单条（SIG-07）与批量（SIG-10）的口径完全一致（退回/未通过意见必填、
     * 通过时校验名额并累加 {@code approved_count}）。
     *
     * <p><b>事务边界</b>：{@link #audit} 自带 {@code @Transactional}，通过代理逐条调用
     * 即「每条一个独立事务」，天然满足「不整批回滚」的要求；因此本方法<b>不</b>加
     * {@code @Transactional}（加了反而会把整批绑成一个事务）。
     * <b>正因如此，逐条调用必须经 {@link #selfProvider} 取代理，不能写 {@code this.audit(...)}。</b>
     *
     * @param auditorId   审核人 admin_user.id
     * @param auditorName 审核人账号（写入 {@code auditor_name} 留痕）
     * @param recordIds   报名记录 ID 列表
     * @param decision    {@code APPROVED} / {@code RETURNED} / {@code REJECTED}
     * @param opinion     统一审核意见（退回 / 未通过必填）
     */
    public SignupBatchAuditResult batchAudit(Long auditorId, String auditorName,
                                             List<Long> recordIds, String decision,
                                             String opinion) {
        if (recordIds == null || recordIds.isEmpty()) {
            throw new BizException(40002, "请至少选择 1 条报名记录");
        }
        if (recordIds.size() > MAX_BATCH_SIZE) {
            throw new BizException(40002,
                    "单次批量审核最多 " + MAX_BATCH_SIZE + " 条，请分批提交");
        }
        String action = decision == null ? "" : decision.trim().toUpperCase(Locale.ROOT);
        if (!SignupRecord.STATUS_APPROVED.equals(action)
                && !SignupRecord.STATUS_RETURNED.equals(action)
                && !SignupRecord.STATUS_REJECTED.equals(action)) {
            throw new BizException(SignupErrorCode.STATUS_NOT_ALLOWED);
        }
        // 退回 / 未通过：意见必填（与 SIG-07 单条审核同一校验，BR-SIG-007）
        if (!SignupRecord.STATUS_APPROVED.equals(action) && (opinion == null || opinion.isBlank())) {
            throw new BizException(SignupOperationErrorCode.AUDIT_OPINION_REQUIRED);
        }

        Map<Long, SignupRecord> snapshot = recordsByIds(recordIds);
        List<SignupBatchAuditResult.Item> successList = new ArrayList<>(recordIds.size());
        List<SignupBatchAuditResult.Item> failList = new ArrayList<>();
        // 经代理调用：保证每条 audit 各自开启独立事务（见类注释「★ 一处必须保留的结构」）
        SignupService self = selfProvider.getObject();
        for (Long recordId : recordIds) {
            if (recordId == null) {
                failList.add(SignupBatchAuditResult.Item.fail(null, null, 40002, "报名记录 ID 不能为空"));
                continue;
            }
            SignupRecord before = snapshot.get(recordId);
            String signupNo = before == null ? null : before.getSignupNo();
            try {
                SignupRecord after = self.audit(auditorId, auditorName, recordId, action, opinion);
                successList.add(SignupBatchAuditResult.Item.ok(
                        after.getId(), after.getSignupNo(), after.getStatus()));
            } catch (BizException e) {
                // 单条失败不中断整批：收集明细，业务码落到 failList
                failList.add(SignupBatchAuditResult.Item.fail(recordId, signupNo, e.getCode(), e.getMessage()));
            }
        }
        return SignupBatchAuditResult.of(successList, failList);
    }

    // ==================== SIG-11 导出数据源 ====================

    /**
     * SIG-11：按筛选条件取全部报名记录（不分页），供 {@code export_task} 后台任务落 CSV。
     *
     * <p>筛选语义与 SIG-05 列表页一致（{@code itemId / eventId / status / 提交时间范围}），
     * 保证「列表页看到的 = 导出的」。
     */
    public List<SignupRecord> listRecordsForExport(Long itemId, Long eventId, String status,
                                                   LocalDateTime startTime, LocalDateTime endTime) {
        LambdaQueryWrapper<SignupRecord> wrapper = exportWrapper(itemId, eventId, status, startTime, endTime);
        Long count = recordMapper.selectCount(wrapper);
        if (count != null && count > MAX_EXPORT_ROWS) {
            throw new BizException(40002,
                    "导出行数超过上限（" + MAX_EXPORT_ROWS + " 条），请缩小筛选范围后重试");
        }
        return recordMapper.selectList(wrapper);
    }

    // ==================== SIG-12 签到记录列表 ====================

    /**
     * SIG-12：签到流水分页（关联展示报名人与报名时间在 Web 层完成）。
     *
     * @param eventId   活动 ID（可空）
     * @param itemId    报名项目 ID（可空）
     * @param sessionId 场次 ID（可空）
     * @param status    {@code CHECKED_IN} / {@code CANCELLED}（可空 = 全部）
     */
    public Page<SignupCheckin> pageCheckins(Long eventId, Long itemId, Long sessionId,
                                            String status, PageQuery query) {
        LambdaQueryWrapper<SignupCheckin> wrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            wrapper.eq(SignupCheckin::getEventId, eventId);
        }
        if (itemId != null) {
            wrapper.eq(SignupCheckin::getSignupItemId, itemId);
        }
        if (sessionId != null) {
            wrapper.eq(SignupCheckin::getSessionId, sessionId);
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(SignupCheckin::getStatus, status);
        }
        wrapper.orderByDesc(SignupCheckin::getCheckinTime).orderByDesc(SignupCheckin::getId);
        return checkinMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    // ==================== SIG-13 手工补签 ====================

    /**
     * SIG-13：管理端手工补签（必填原因留痕）。
     *
     * <p><b>双写口径</b>：{@code signup_record} 上的 {@code checked_in / checkin_time /
     * checkin_admin_id / checkin_type} 是「当前状态」，服务高频查询；
     * {@code signup_checkin} 是「签到流水」，服务审计追溯。手工补签<b>两者都要写</b>，
     * 先插流水再回写状态，任一步失败整事务回滚。
     *
     * <p><b>重复签到判定</b>：以状态字段为准（{@code checked_in = 1}），
     * 并额外校验流水表中是否已有 {@code CHECKED_IN} 记录（历史数据可能状态字段未回写），
     * 二者命中其一即拒绝，错误码 {@code 40701}。
     *
     * @param adminId  操作人 admin_user.id
     * @param recordId 报名记录 ID
     * @param remark   补签原因（必填）
     * @return 新建的签到流水
     */
    @Transactional
    public SignupCheckin manualCheckin(Long adminId, Long recordId, String remark) {
        // 1) 原因必填（BR-SIG-011，契约 40724）
        if (remark == null || remark.isBlank()) {
            throw new BizException(SignupOperationErrorCode.CHECKIN_REMARK_REQUIRED);
        }
        SignupRecord record = recordMapper.selectById(recordId);
        if (record == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        // 2) 仅「已通过」可签到（BR-SIG-010，契约 40723）
        if (!SignupRecord.STATUS_APPROVED.equals(record.getStatus())) {
            throw new BizException(SignupOperationErrorCode.SIGNUP_NOT_APPROVED);
        }
        // 3) 不允许重复签到（契约 40701）
        if (Boolean.TRUE.equals(record.getCheckedIn())) {
            throw new BizException(SignupOperationErrorCode.CHECKIN_DUPLICATE);
        }
        Long existed = checkinMapper.selectCount(new LambdaQueryWrapper<SignupCheckin>()
                .eq(SignupCheckin::getSignupRecordId, recordId)
                .eq(SignupCheckin::getStatus, SignupCheckin.STATUS_CHECKED_IN));
        if (existed != null && existed > 0) {
            throw new BizException(SignupOperationErrorCode.CHECKIN_DUPLICATE);
        }

        LocalDateTime now = LocalDateTime.now();
        SignupCheckin checkin = new SignupCheckin();
        checkin.setSignupRecordId(record.getId());
        checkin.setSignupItemId(record.getSignupItemId());
        checkin.setEventId(record.getEventId());
        // signup_record 无场次维度，报名签到只归属到「项目 + 活动」
        checkin.setSessionId(null);
        checkin.setUserId(record.getUserId());
        checkin.setCheckinType(SignupCheckin.TYPE_ADMIN);
        // 签到码取报名单号：手工补签场景无扫码动作，留单号便于现场核对
        checkin.setCheckinCode(record.getSignupNo());
        checkin.setCheckinTime(now);
        checkin.setCheckinAdminId(adminId);
        checkin.setCheckinRemark(remark);
        checkin.setStatus(SignupCheckin.STATUS_CHECKED_IN);
        checkin.setCreatedBy(adminId);
        checkin.setUpdatedBy(adminId);
        checkinMapper.insert(checkin);

        record.setCheckedIn(Boolean.TRUE);
        record.setCheckinTime(now);
        record.setCheckinAdminId(adminId);
        record.setCheckinType(SignupCheckin.TYPE_ADMIN);
        record.setUpdatedBy(adminId);
        recordMapper.updateById(record);

        // 志愿者招募项：记一次有效出勤（BR-VOL-003；同事务，幂等由 uk(signup_record_id) 兜底）
        SignupItem checkinItem = itemMapper.selectById(record.getSignupItemId());
        if (SignupItem.isVolunteerCategory(checkinItem)) {
            volunteerAttendanceService.recordAttendance(record,
                    VolunteerAttendance.SOURCE_CHECKIN_MANUAL, adminId);
        }
        // ★ 执勤志愿者发证（BR-PASS-012，V7）：STAFF 类型的资格确认点是「到岗」而非「录取」，
        // 所以挂签到而不是审核。同事务：签到成功但发证失败时整体回滚，签到人会看到错误再重试。
        if (checkinItem != null && checkinItem.grantsOnCheckin()) {
            passIssueService.issueForSignup(record, checkinItem, adminId);
        }
        return checkin;
    }

    // ==================== 关联数据批量回填 ====================

    /** 报名记录快照（批量审核前取一次，用于失败明细回显报名单号）。 */
    public Map<Long, SignupRecord> recordsByIds(Collection<Long> ids) {
        return batchGet(ids, recordMapper::selectBatchIds, SignupRecord::getId);
    }

    /** 报名项目（导出 / 列表关联展示项目名称）。 */
    public Map<Long, SignupItem> itemsByIds(Collection<Long> ids) {
        return batchGet(ids, itemMapper::selectBatchIds, SignupItem::getId);
    }

    /** C 端用户（导出 / 列表关联展示用户编号、昵称、脱敏手机号）。 */
    public Map<Long, User> usersByIds(Collection<Long> ids) {
        return batchGet(ids, userMapper::selectBatchIds, User::getId);
    }

    // ==================== 内部工具 ====================

    private LambdaQueryWrapper<SignupRecord> exportWrapper(Long itemId, Long eventId, String status,
                                                           LocalDateTime startTime, LocalDateTime endTime) {
        LambdaQueryWrapper<SignupRecord> wrapper = new LambdaQueryWrapper<>();
        if (itemId != null) {
            wrapper.eq(SignupRecord::getSignupItemId, itemId);
        }
        if (eventId != null) {
            wrapper.eq(SignupRecord::getEventId, eventId);
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(SignupRecord::getStatus, status);
        }
        if (startTime != null) {
            wrapper.ge(SignupRecord::getCreatedAt, startTime);
        }
        if (endTime != null) {
            wrapper.le(SignupRecord::getCreatedAt, endTime);
        }
        wrapper.orderByAsc(SignupRecord::getCreatedAt).orderByAsc(SignupRecord::getId);
        return wrapper;
    }

    /** 统一去重 + 批量查询 + 转 Map，避免各调用点重复写样板代码。 */
    private <T> Map<Long, T> batchGet(Collection<Long> ids,
                                      Function<List<Long>, List<T>> loader,
                                      Function<T, Long> keyExtractor) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        List<Long> distinct = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            return Map.of();
        }
        return loader.apply(distinct).stream()
                .collect(Collectors.toMap(keyExtractor, Function.identity(), (a, b) -> a));
    }

    /** 未被调用时的兜底：导出行数上限常量对外只读。 */
    public long maxExportRows() {
        return MAX_EXPORT_ROWS;
    }
}
