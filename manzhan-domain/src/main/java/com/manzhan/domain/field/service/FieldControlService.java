package com.manzhan.domain.field.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.constant.GlobalConstants;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.field.entity.FieldArea;
import com.manzhan.domain.field.entity.FieldControlAck;
import com.manzhan.domain.field.entity.FieldControlOrder;
import com.manzhan.domain.field.error.FieldControlErrorCode;
import com.manzhan.domain.field.mapper.FieldAreaMapper;
import com.manzhan.domain.field.mapper.FieldControlAckMapper;
import com.manzhan.domain.field.mapper.FieldControlOrderMapper;
import com.manzhan.domain.field.model.FieldControlItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 现场限流协同（V2 · B2）。
 *
 * <h3>这个功能最重要的一条纪律</h3>
 * <b>系统不控制设备</b>。指令只有「已发起 / 已确认 / 现场回报了执行结果」三种事实，
 * 没有「已生效」。所有对外文案由 {@link FieldControlItem#stateText} 统一给出，
 * 客户端不得自行拼装 —— 一条写着「已生效」但实际闸机没动的指令，
 * 会让现场按错误的容量判断放人，这是这类功能最坏的结果。
 *
 * <h3>双人确认</h3>
 * 判据：{@code scope = ALL} 且 {@code level >= L2}。
 * 即「全场范围」且「限流及以上级别」才要第二人；单入口 L1 提示不必惊动两个人
 * （否则现场会为了走流程而随手找人点确认，确认反而失去意义）。
 * 判据在**发起时快照**到 {@code require_confirmer}，事后改规则不影响历史指令。
 *
 * <h3>到期不静默延长</h3>
 * 有 {@code plan_end_time} 的指令到点由定时任务置 {@code EXPIRED}，
 * 状态文案是「已到期（未解除，需复核）」—— 提醒负责人来确认现场是否真的解除了，
 * 而不是假装它还在生效。
 */
@Service
public class FieldControlService {

    private static final Logger log = LoggerFactory.getLogger(FieldControlService.class);
    private static final ZoneId ZONE = ZoneId.of(GlobalConstants.ZONE_ASIA_SHANGHAI);
    private static final DateTimeFormatter NO_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final FieldControlOrderMapper orderMapper;
    private final FieldControlAckMapper ackMapper;
    private final FieldAreaMapper areaMapper;

    public FieldControlService(FieldControlOrderMapper orderMapper,
                               FieldControlAckMapper ackMapper,
                               FieldAreaMapper areaMapper) {
        this.orderMapper = orderMapper;
        this.ackMapper = ackMapper;
        this.areaMapper = areaMapper;
    }

    /** 创建入参。 */
    public record CreateCommand(Long eventId, Long sessionId, String scope, List<Long> areaIds,
                                String level, String reasonCode, String reason,
                                String instruction, LocalDateTime planStartTime,
                                LocalDateTime planEndTime, String clientRequestId) {
    }

    // ==================== 查询 ====================

    public Page<FieldControlItem> page(Long eventId, String status, Boolean openOnly, PageQuery query) {
        LambdaQueryWrapper<FieldControlOrder> w = new LambdaQueryWrapper<>();
        if (eventId != null) {
            w.eq(FieldControlOrder::getEventId, eventId);
        }
        if (status != null && !status.isBlank()) {
            w.eq(FieldControlOrder::getStatus, status);
        }
        if (Boolean.TRUE.equals(openOnly)) {
            w.in(FieldControlOrder::getStatus, FieldControlOrder.OPEN_STATUSES);
        }
        w.orderByDesc(FieldControlOrder::getPlanStartTime).orderByDesc(FieldControlOrder::getId);
        Page<FieldControlOrder> page = orderMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), w);

        Map<Long, String> areaNames = areaNameMap();
        List<FieldControlItem> items = new ArrayList<>(page.getRecords().size());
        for (FieldControlOrder o : page.getRecords()) {
            // 列表不拉回执明细（一次 20 行 × N 条回执 = 无谓的笛卡尔），
            // 只给收到的条数由详情页补；这里先传 null 由 of() 处理成空列表
            items.add(FieldControlItem.of(o, resolveAreaNames(o.getAreaIds(), areaNames), null));
        }
        Page<FieldControlItem> result = Page.of(page.getCurrent(), page.getSize(), page.getTotal());
        result.setRecords(items);
        return result;
    }

    public FieldControlItem detail(Long id) {
        FieldControlOrder o = require(id);
        return FieldControlItem.of(o, resolveAreaNames(o.getAreaIds(), areaNameMap()), acksOf(id));
    }

    /** 当前未结束的指令（首屏「限流状态」卡片）。 */
    public List<FieldControlItem> active(Long eventId) {
        LambdaQueryWrapper<FieldControlOrder> w = new LambdaQueryWrapper<>();
        if (eventId != null) {
            w.eq(FieldControlOrder::getEventId, eventId);
        }
        w.in(FieldControlOrder::getStatus, FieldControlOrder.OPEN_STATUSES)
                .orderByDesc(FieldControlOrder::getPlanStartTime);
        Map<Long, String> areaNames = areaNameMap();
        List<FieldControlItem> items = new ArrayList<>();
        for (FieldControlOrder o : orderMapper.selectList(w)) {
            items.add(FieldControlItem.of(o, resolveAreaNames(o.getAreaIds(), areaNames), acksOf(o.getId())));
        }
        return items;
    }

    /** 计数（待办/首屏用）。{@code pendingConfirm} 只数「需要确认但还没确认」的。 */
    public Map<String, Object> summary(Long eventId) {
        LambdaQueryWrapper<FieldControlOrder> base = new LambdaQueryWrapper<>();
        if (eventId != null) {
            base.eq(FieldControlOrder::getEventId, eventId);
        }
        base.in(FieldControlOrder::getStatus, FieldControlOrder.OPEN_STATUSES);
        long open = countOf(base);

        LambdaQueryWrapper<FieldControlOrder> pending = new LambdaQueryWrapper<>();
        if (eventId != null) {
            pending.eq(FieldControlOrder::getEventId, eventId);
        }
        pending.eq(FieldControlOrder::getStatus, FieldControlOrder.STATUS_ISSUED)
                .eq(FieldControlOrder::getRequireConfirmer, true);
        long pendingConfirm = countOf(pending);

        Map<String, Object> m = new HashMap<>();
        m.put("openCount", open);
        m.put("pendingConfirmCount", pendingConfirm);
        return m;
    }

    // ==================== 写 ====================

    /**
     * 发起限流指令。
     *
     * <p>幂等：同一发起人 + 同一 {@code clientRequestId} → 返回已存在的那条，不报冲突。
     */
    @Transactional(rollbackFor = Exception.class)
    public FieldControlItem create(Long operatorId, String operatorName, CreateCommand cmd) {
        if (cmd == null || cmd.eventId() == null) {
            throw new BizException(CommonErrorCode.PARAM_ERROR);
        }
        String scope = cmd.scope() == null ? FieldControlOrder.SCOPE_ALL : cmd.scope();
        if (!FieldControlOrder.ALLOWED_SCOPES.contains(scope)) {
            throw new BizException(FieldControlErrorCode.SCOPE_INVALID);
        }
        String level = cmd.level() == null ? FieldControlOrder.LEVEL_L1 : cmd.level();
        if (!FieldControlOrder.ALLOWED_LEVELS.contains(level)) {
            throw new BizException(FieldControlErrorCode.LEVEL_INVALID);
        }
        if (FieldControlOrder.SCOPE_AREA.equals(scope)
                && (cmd.areaIds() == null || cmd.areaIds().isEmpty())) {
            throw new BizException(FieldControlErrorCode.AREA_REQUIRED);
        }
        if (cmd.reason() == null || cmd.reason().isBlank()) {
            throw new BizException(CommonErrorCode.PARAM_ERROR);
        }

        FieldControlOrder existing = findByIdem(operatorId, cmd.clientRequestId());
        if (existing != null) {
            log.info("限流指令重复提交，返回已存在：no={}", existing.getControlNo());
            return FieldControlItem.of(existing, resolveAreaNames(existing.getAreaIds(), areaNameMap()),
                    acksOf(existing.getId()));
        }

        boolean requireConfirmer = FieldControlOrder.SCOPE_ALL.equals(scope)
                && (FieldControlOrder.LEVEL_L2.equals(level) || FieldControlOrder.LEVEL_L3.equals(level));

        FieldControlOrder o = new FieldControlOrder();
        o.setControlNo(nextControlNo());
        o.setEventId(cmd.eventId());
        o.setSessionId(cmd.sessionId());
        o.setScope(scope);
        o.setAreaIds(joinAreaIds(cmd.areaIds()));
        o.setLevel(level);
        o.setReasonCode(cmd.reasonCode() == null ? FieldControlOrder.REASON_OTHER : cmd.reasonCode());
        o.setReason(cmd.reason());
        o.setInstruction(cmd.instruction());
        o.setPlanStartTime(cmd.planStartTime() == null ? LocalDateTime.now(ZONE) : cmd.planStartTime());
        o.setPlanEndTime(cmd.planEndTime());
        o.setStatus(FieldControlOrder.STATUS_ISSUED);
        // 判据快照：规则以后调整不影响这条历史指令
        o.setRequireConfirmer(requireConfirmer);
        o.setInitiatorAdminId(operatorId);
        o.setInitiatorName(operatorName);
        o.setClientRequestId(cmd.clientRequestId());
        o.setCreatedBy(operatorId);
        o.setUpdatedBy(operatorId);
        orderMapper.insert(o);

        return FieldControlItem.of(o, resolveAreaNames(o.getAreaIds(), areaNameMap()),
                acksOf(o.getId()));
    }

    /**
     * 第二人确认。
     *
     * <p>三段校验，每一段都对应一个真实事故：
     * <ol>
     *   <li>需要确认的指令才走这里（低风险指令没有确认环节）；</li>
     *   <li><b>确认人不能是发起人</b> —— 否则「双人确认」就是一个按钮点两下；</li>
     *   <li>不能重复确认（状态已不是 ISSUED）。</li>
     * </ol>
     */
    @Transactional(rollbackFor = Exception.class)
    public FieldControlItem confirm(Long id, Long operatorId, String operatorName) {
        FieldControlOrder o = require(id);
        assertNotTerminal(o);
        if (!o.needsConfirmer()) {
            throw new BizException(FieldControlErrorCode.STATUS_NOT_ALLOWED);
        }
        if (!FieldControlOrder.STATUS_ISSUED.equals(o.getStatus())) {
            throw new BizException(FieldControlErrorCode.ALREADY_CONFIRMED);
        }
        if (operatorId.equals(o.getInitiatorAdminId())) {
            throw new BizException(FieldControlErrorCode.CONFIRM_SELF);
        }

        o.setStatus(FieldControlOrder.STATUS_CONFIRMED);
        o.setConfirmerAdminId(operatorId);
        o.setConfirmerName(operatorName);
        o.setConfirmTime(LocalDateTime.now(ZONE));
        o.setUpdatedBy(operatorId);
        persist(o);
        return detail(id);
    }

    /**
     * 现场回报：已收到 / 已执行 / 部分执行 / 无法执行。
     *
     * <p>幂等由 {@code uk_field_control_ack(control_id, target_admin_id, ack_type)} 保证：
     * 同一个人同一种回执只落一条，重复点击返回当前状态而不是报错。
     */
    @Transactional(rollbackFor = Exception.class)
    public FieldControlItem ack(Long id, Long operatorId, String operatorName,
                                String ackType, String remark) {
        FieldControlOrder o = require(id);
        if (ackType == null || !FieldControlAck.ALL_ACKS.contains(ackType)) {
            throw new BizException(FieldControlErrorCode.ACK_TYPE_INVALID);
        }
        if (FieldControlOrder.TERMINAL_STATUSES.contains(o.getStatus())) {
            throw new BizException(FieldControlErrorCode.ALREADY_CLOSED);
        }
        // 还没确认就回报「已执行」= 绕过双人确认，必须拦住
        if (FieldControlAck.RESULT_ACKS.contains(ackType) && !o.executable()) {
            throw new BizException(FieldControlErrorCode.CONFIRM_REQUIRED);
        }
        if (FieldControlAck.ACK_FAILED.equals(ackType)
                && (remark == null || remark.isBlank())) {
            throw new BizException(FieldControlErrorCode.FAIL_REASON_REQUIRED);
        }

        FieldControlAck existing = ackMapper.selectOne(
                new LambdaQueryWrapper<FieldControlAck>()
                        .eq(FieldControlAck::getControlId, id)
                        .eq(FieldControlAck::getTargetAdminId, operatorId)
                        .eq(FieldControlAck::getAckType, ackType)
                        .last("LIMIT 1"));
        if (existing != null) {
            // 幂等：重复点击不报错，直接把当前状态还回去
            return detail(id);
        }

        FieldControlAck ack = new FieldControlAck();
        ack.setControlId(id);
        ack.setTargetAdminId(operatorId);
        ack.setTargetName(operatorName);
        ack.setAckType(ackType);
        ack.setRemark(remark);
        ack.setAckTime(LocalDateTime.now(ZONE));
        ack.setCreatedAt(LocalDateTime.now(ZONE));
        ackMapper.insert(ack);

        // 执行结果以**最早一条**结果回执为准落到主表（负责人先报的算数），
        // 同一条回执重复提交不会改写它
        if (FieldControlAck.RESULT_ACKS.contains(ackType)
                && o.getExecuteResult() == null
                && (FieldControlOrder.STATUS_CONFIRMED.equals(o.getStatus())
                    || FieldControlOrder.STATUS_ISSUED.equals(o.getStatus()))) {
            o.setStatus(ackType);
            o.setExecuteResult(ackType);
            o.setExecuteTime(ack.getAckTime());
            o.setUpdatedBy(operatorId);
            persist(o);
        }
        return detail(id);
    }

    /** 解除：必须写原因。 */
    @Transactional(rollbackFor = Exception.class)
    public FieldControlItem release(Long id, Long operatorId, String operatorName, String reason) {
        FieldControlOrder o = require(id);
        if (FieldControlOrder.TERMINAL_STATUSES.contains(o.getStatus())) {
            throw new BizException(FieldControlErrorCode.STATUS_NOT_ALLOWED);
        }
        if (reason == null || reason.isBlank()) {
            throw new BizException(CommonErrorCode.PARAM_ERROR);
        }
        o.setStatus(FieldControlOrder.STATUS_RELEASED);
        o.setReleaseAdminId(operatorId);
        o.setReleaseName(operatorName);
        o.setReleaseTime(LocalDateTime.now(ZONE));
        o.setReleaseReason(reason);
        o.setUpdatedBy(operatorId);
        persist(o);
        return detail(id);
    }

    /**
     * 把到期未解除的指令置为 {@code EXPIRED}（供定时任务调用）。
     *
     * <p>用条件更新（{@code WHERE status IN (...)}）而不是「先查后改」：
     * 与 {@code EventFinishService} 同款，避免把用户刚解除的指令覆写成「已到期」。
     *
     * @return 置位的条数
     */
    @Transactional(rollbackFor = Exception.class)
    public int expireOverdue() {
        LocalDateTime now = LocalDateTime.now(ZONE);
        LambdaUpdateWrapper<FieldControlOrder> w = new LambdaUpdateWrapper<>();
        w.set(FieldControlOrder::getStatus, FieldControlOrder.STATUS_EXPIRED)
                .set(FieldControlOrder::getUpdatedAt, now)
                .in(FieldControlOrder::getStatus, FieldControlOrder.OPEN_STATUSES)
                .isNotNull(FieldControlOrder::getPlanEndTime)
                .lt(FieldControlOrder::getPlanEndTime, now);
        int rows = orderMapper.update(null, w);
        if (rows > 0) {
            log.info("限流指令到期置位：{} 条", rows);
        }
        return rows;
    }

    // ==================== 内部 ====================

    private FieldControlOrder require(Long id) {
        FieldControlOrder o = id == null ? null : orderMapper.selectById(id);
        if (o == null) {
            throw new BizException(FieldControlErrorCode.CONTROL_NOT_FOUND);
        }
        return o;
    }

    private void assertNotTerminal(FieldControlOrder o) {
        if (FieldControlOrder.TERMINAL_STATUSES.contains(o.getStatus())) {
            throw new BizException(FieldControlErrorCode.STATUS_NOT_ALLOWED);
        }
    }

    private void persist(FieldControlOrder o) {
        if (orderMapper.updateById(o) == 0) {
            throw new BizException(FieldControlErrorCode.STATUS_NOT_ALLOWED);
        }
    }

    private long countOf(LambdaQueryWrapper<FieldControlOrder> w) {
        Long c = orderMapper.selectCount(w);
        return c == null ? 0L : c;
    }

    private FieldControlOrder findByIdem(Long initiatorId, String clientRequestId) {
        if (clientRequestId == null || clientRequestId.isBlank()) {
            return null;
        }
        return orderMapper.selectOne(new LambdaQueryWrapper<FieldControlOrder>()
                .eq(FieldControlOrder::getInitiatorAdminId, initiatorId)
                .eq(FieldControlOrder::getClientRequestId, clientRequestId)
                .last("LIMIT 1"));
    }

    private List<FieldControlAck> acksOf(Long controlId) {
        return ackMapper.selectList(new LambdaQueryWrapper<FieldControlAck>()
                .eq(FieldControlAck::getControlId, controlId)
                .orderByAsc(FieldControlAck::getAckTime));
    }

    /** 入口 id → 名称（一次取全表，再按需查表；区域量级是个位数，不必逐条查）。 */
    private Map<Long, String> areaNameMap() {
        Map<Long, String> map = new HashMap<>();
        for (FieldArea a : areaMapper.selectList(null)) {
            map.put(a.getId(), a.getName());
        }
        return map;
    }

    /**
     * 解析 {@code area_ids} 并拼名称。
     *
     * <p>存的是 JSON 数组文本（如 {@code [123,456]}），这里用最朴素的方式解析：
     * 领域层不引 Jackson（见 {@code TicketTypeBoardVo} 的同类说明），
     * 而数组元素只有雪花数字 —— 去掉方括号与空白后按逗号切即可，不存在转义问题。
     * 解析失败的 id 直接跳过，不因为一条脏数据让整个详情页 500。
     */
    private String resolveAreaNames(String areaIds, Map<Long, String> names) {
        if (areaIds == null || areaIds.isBlank()) {
            return null;
        }
        List<String> result = new ArrayList<>();
        for (String part : areaIds.replaceAll("[\\[\\]\\s]", "").split(",")) {
            if (part.isBlank()) {
                continue;
            }
            try {
                String name = names.get(Long.parseLong(part));
                result.add(name == null ? part : name);
            } catch (NumberFormatException ignore) {
                // 脏数据：跳过，不阻断整页
            }
        }
        return result.isEmpty() ? null : String.join("、", result);
    }

    private String joinAreaIds(List<Long> areaIds) {
        if (areaIds == null || areaIds.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < areaIds.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(areaIds.get(i));
        }
        return sb.append(']').toString();
    }

    private String nextControlNo() {
        String date = LocalDate.now(ZONE).format(NO_DATE_FMT);
        for (int i = 0; i < 3; i++) {
            String candidate = "FC" + date + String.format("%06X",
                    ThreadLocalRandom.current().nextInt(0x1000000));
            Long exists = orderMapper.selectCount(new LambdaQueryWrapper<FieldControlOrder>()
                    .eq(FieldControlOrder::getControlNo, candidate));
            if (exists == null || exists == 0L) {
                return candidate;
            }
        }
        throw new BizException(CommonErrorCode.SYSTEM_ERROR);
    }
}
