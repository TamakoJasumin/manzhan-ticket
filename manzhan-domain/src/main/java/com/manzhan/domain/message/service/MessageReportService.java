package com.manzhan.domain.message.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.message.entity.Message;
import com.manzhan.domain.message.entity.MessageReport;
import com.manzhan.domain.message.error.MessageErrorCode;
import com.manzhan.domain.message.mapper.MessageMapper;
import com.manzhan.domain.message.mapper.MessageReportMapper;
import com.manzhan.domain.message.model.MessageReportGroup;
import com.manzhan.domain.user.service.UserAdminService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 留言举报领域服务（MSG-07/08，ADM-I04）。
 *
 * <p><b>MSG-07 聚合口径（重要）</b>：列表主体是<b>被举报的留言</b>，不是单条举报记录。
 * 采用「先聚合、再分页」的两段式：
 * <ol>
 *   <li>用 {@code QueryWrapper#select} + {@code GROUP BY message_id} 一次性算出
 *       每个留言的举报条数（count）与首末举报时间；</li>
 *   <li>在 Java 侧按 count 降序排序后做内存分页，再按当前页的 message_id 集合
 *       回查「留言内容」与「该留言最近一条举报记录」。</li>
 * </ol>
 * 之所以不用 MP 的分页插件做 GROUP BY 分页（分页插件对 groupBy 的 count 语义不可靠），
 * 是因为单场漫展的举报量级在千级以内，两次查询足够可靠且可读；
 * 若后续举报量增长到十万级，应改为自定义 XML 的 {@code GROUP BY ... LIMIT} 下推。
 *
 * <p><b>MSG-08 处置口径</b>：IGNORE 只标记忽略；HIDE 隐藏被举报留言；
 * BAN 封禁留言作者并<b>连带隐藏该违规留言</b>（作者被封禁后仍展示其违规内容不合理，
 * 见 {@link #handle} 注释）。三种动作都写处置人、处置时间与处置意见（必填）。
 */
@Service
public class MessageReportService {

    /** 列表内容预览的最大长度 */
    private static final int CONTENT_PREVIEW_LENGTH = 100;

    private final MessageReportMapper messageReportMapper;
    private final MessageMapper messageMapper;
    private final UserAdminService userAdminService;

    public MessageReportService(MessageReportMapper messageReportMapper,
                                MessageMapper messageMapper,
                                UserAdminService userAdminService) {
        this.messageReportMapper = messageReportMapper;
        this.messageMapper = messageMapper;
        this.userAdminService = userAdminService;
    }

    /**
     * MSG-07：举报列表（按举报量降序）。
     *
     * @param handled true = 只看已处置；false = 只看待处置；null = 全部
     * @param keyword 匹配举报补充说明（reason 模糊）
     */
    public PageResult<MessageReportGroup> pageReportGroups(Boolean handled, String keyword,
                                                           PageQuery query) {
        // ---- 第一次查询：按 message_id 聚合举报量（列名为本类常量，无外部拼接） ----
        QueryWrapper<MessageReport> agg = new QueryWrapper<>();
        agg.select("message_id",
                        "count(1) AS report_count",
                        "min(created_at) AS first_report_time",
                        "max(created_at) AS last_report_time")
                .groupBy("message_id");
        applyHandledFilter(agg, handled);
        if (keyword != null && !keyword.isBlank()) {
            agg.like("reason", keyword.trim());
        }

        List<ReportAgg> aggs = new ArrayList<>();
        for (Map<String, Object> row : messageReportMapper.selectMaps(agg)) {
            Long messageId = pickLong(row, "message_id");
            if (messageId == null) {
                continue;
            }
            aggs.add(new ReportAgg(messageId, pickLong(row, "report_count"),
                    pickDateTime(row, "first_report_time"),
                    pickDateTime(row, "last_report_time")));
        }
        // 举报量降序 → 最近举报时间降序（同量按新举报优先）
        aggs.sort(Comparator.comparingLong(ReportAgg::reportCount).reversed()
                .thenComparing(ReportAgg::lastReportTime,
                        Comparator.<LocalDateTime>nullsLast(Comparator.reverseOrder())));

        // ---- 内存分页（举报按留言聚合后的行数远小于分页上限场景） ----
        long pageNum = query.normalizedPageNum();
        long pageSize = query.normalizedPageSize();
        int from = (int) Math.min((pageNum - 1) * pageSize, aggs.size());
        int to = (int) Math.min(from + pageSize, aggs.size());
        List<ReportAgg> slice = aggs.subList(from, to);
        if (slice.isEmpty()) {
            return PageResult.of(List.of(), aggs.size(), pageNum, pageSize);
        }

        // ---- 第二次查询：本页涉及的留言 + 最近一条举报 + 待处置数 ----
        Set<Long> messageIds = new LinkedHashSet<>();
        for (ReportAgg item : slice) {
            messageIds.add(item.messageId());
        }
        Map<Long, Message> messages = new HashMap<>();
        for (Message message : messageMapper.selectList(
                new LambdaQueryWrapper<Message>().in(Message::getId, messageIds))) {
            messages.put(message.getId(), message);
        }
        Map<Long, MessageReport> latestReports = new HashMap<>();
        for (MessageReport report : messageReportMapper.selectList(
                new LambdaQueryWrapper<MessageReport>()
                        .in(MessageReport::getMessageId, messageIds)
                        .orderByDesc(MessageReport::getCreatedAt))) {
            latestReports.putIfAbsent(report.getMessageId(), report); // 已按时间倒序，首条即最近
        }
        Map<Long, Long> pendingCounts = pendingCounts(messageIds);

        List<MessageReportGroup> groups = new ArrayList<>(slice.size());
        for (ReportAgg item : slice) {
            Message message = messages.get(item.messageId());
            MessageReport latest = latestReports.get(item.messageId());
            groups.add(new MessageReportGroup(
                    item.messageId(),
                    message == null ? null : truncate(message.getContent()),
                    message == null ? null : message.getStatus(),
                    message == null ? null : message.getEventId(),
                    (int) item.reportCount(),
                    pendingCounts.getOrDefault(item.messageId(), 0L).intValue(),
                    item.firstReportTime(),
                    item.lastReportTime(),
                    latest == null ? null : latest.getId(),
                    latest == null ? null : latest.getStatus(),
                    latest == null ? null : latest.getReasonType(),
                    latest == null ? null : latest.getReason()));
        }
        return PageResult.of(groups, aggs.size(), pageNum, pageSize);
    }

    /**
     * MSG-08：举报处置（IGNORE / HIDE / BAN，三选一；幂等校验由终态判定）。
     *
     * @param action  IGNORE 忽略 / HIDE 隐藏留言 / BAN 封禁用户
     * @param opinion 处置意见，必填（审计要求）
     */
    @Transactional
    public MessageReport handle(Long operatorId, String operatorName, Long id,
                                String action, String opinion) {
        MessageReport report = requireReport(id); // 不存在 → 40050
        if (!report.isPending()) {
            // 契约 MSG-08：举报单已终态 → 40815
            throw new BizException(MessageErrorCode.REPORT_ALREADY_HANDLED);
        }
        String finalAction = normalizeAction(action);
        if (opinion == null || opinion.isBlank()) {
            throw new BizException(40002, "请填写处置意见");
        }
        Message message = messageMapper.selectById(report.getMessageId());
        if (message == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }

        LocalDateTime now = LocalDateTime.now();
        switch (finalAction) {
            case MessageReport.ACTION_IGNORE -> report.setStatus(MessageReport.STATUS_IGNORED);
            case MessageReport.ACTION_HIDE -> {
                report.setStatus(MessageReport.STATUS_ACCEPTED);
                hideMessage(message, operatorId, opinion, now);
            }
            case MessageReport.ACTION_BAN -> {
                report.setStatus(MessageReport.STATUS_ACCEPTED);
                // 封禁留言作者：与该留言一体的违规内容必须一并下架，避免「人被封了内容还在」
                hideMessage(message, operatorId, opinion, now);
                // 复用用户域的封禁能力（USER-04 的同一套 NORMAL → BANNED 逻辑），
                // 处置意见作为封禁原因入 user.ban_reason，保证前后台账一致。
                userAdminService.ban(operatorId, message.getUserId(), true, opinion.trim());
            }
            default -> throw new BizException(40002, "处置动作仅支持 IGNORE / HIDE / BAN");
        }

        report.setHandlerId(operatorId);
        report.setHandlerName(operatorName);
        report.setHandleTime(now);
        report.setHandleOpinion(opinion.trim());
        report.setUpdatedBy(operatorId);
        messageReportMapper.updateById(report);
        return report;
    }

    /** 按 id 取举报记录，不存在抛 {@code 40050}。 */
    public MessageReport requireReport(Long id) {
        MessageReport report = messageReportMapper.selectById(id);
        if (report == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return report;
    }

    // ==================== 内部工具 ====================

    /** 隐藏留言（幂等：已隐藏 / 已删除时跳过，避免覆盖原审核结论）。 */
    private void hideMessage(Message message, Long operatorId, String opinion, LocalDateTime now) {
        if (Message.STATUS_HIDDEN.equals(message.getStatus())
                || Message.STATUS_DELETED.equals(message.getStatus())) {
            return;
        }
        message.setStatus(Message.STATUS_HIDDEN);
        message.setAuditorId(operatorId);
        message.setAuditTime(now);
        message.setAuditOpinion(opinion.trim());
        message.setUpdatedBy(operatorId);
        messageMapper.updateById(message);
    }

    /** 统计这些留言各自「仍未处置」的举报条数（用于前端红点）。 */
    private Map<Long, Long> pendingCounts(Set<Long> messageIds) {
        Map<Long, Long> result = new HashMap<>();
        if (messageIds == null || messageIds.isEmpty()) {
            return result;
        }
        QueryWrapper<MessageReport> pending = new QueryWrapper<>();
        pending.select("message_id", "count(1) AS pending_count")
                .eq("status", MessageReport.STATUS_PENDING)
                .in("message_id", messageIds)
                .groupBy("message_id");
        for (Map<String, Object> row : messageReportMapper.selectMaps(pending)) {
            Long messageId = pickLong(row, "message_id");
            Long count = pickLong(row, "pending_count");
            if (messageId != null) {
                result.put(messageId, count == null ? 0L : count);
            }
        }
        return result;
    }

    private void applyHandledFilter(QueryWrapper<MessageReport> wrapper, Boolean handled) {
        if (handled == null) {
            return;
        }
        if (handled) {
            // 已处置：非待处理（ACCEPTED / IGNORED）
            wrapper.ne("status", MessageReport.STATUS_PENDING);
        } else {
            wrapper.eq("status", MessageReport.STATUS_PENDING);
        }
    }

    private String normalizeAction(String action) {
        if (action == null) {
            throw new BizException(40002, "缺少处置动作");
        }
        String trimmed = action.trim();
        if (MessageReport.ACTION_IGNORE.equals(trimmed)
                || MessageReport.ACTION_HIDE.equals(trimmed)
                || MessageReport.ACTION_BAN.equals(trimmed)) {
            return trimmed;
        }
        throw new BizException(40002, "处置动作仅支持 IGNORE / HIDE / BAN");
    }

    /**
     * 取聚合结果列。
     *
     * <p>不同 JDBC 驱动对别名的大小写处理不一致（MySQL 返回原始别名、部分驱动返回大写），
     * 故这里按 key / 大写 key 依次尝试，避免驱动差异导致 NPE。
     */
    private Object pick(Map<String, Object> row, String key) {
        Object value = row.get(key);
        if (value == null) {
            value = row.get(key.toUpperCase(Locale.ROOT));
        }
        return value;
    }

    private Long pickLong(Map<String, Object> row, String key) {
        Object value = pick(row, key);
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value == null) {
            return null;
        }
        return Long.parseLong(value.toString());
    }

    private LocalDateTime pickDateTime(Map<String, Object> row, String key) {
        Object value = pick(row, key);
        if (value instanceof LocalDateTime dateTime) {
            return dateTime;
        }
        if (value == null) {
            return null;
        }
        return LocalDateTime.parse(value.toString().replace(' ', 'T'));
    }

    private String truncate(String content) {
        if (content == null) {
            return null;
        }
        return content.length() <= CONTENT_PREVIEW_LENGTH
                ? content : content.substring(0, CONTENT_PREVIEW_LENGTH) + "…";
    }

    /** 按 message_id 聚合的中间结果（一级有点多余，但让排序逻辑可读）。 */
    private record ReportAgg(Long messageId, long reportCount,
                             LocalDateTime firstReportTime, LocalDateTime lastReportTime) {
    }
}
