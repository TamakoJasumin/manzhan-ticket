package com.manzhan.domain.field.model;

import com.manzhan.domain.field.entity.FieldEvent;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 现场事件视图（列表行 + 详情共用）。
 *
 * <p><b>为什么不直接返回实体</b>：实体带 {@code clientRequestId}（客户端幂等键）、
 * {@code deleted}、{@code version} —— 这些对前端没有意义，且幂等键属于「客户端私有标识」，
 * 暴露出去只会让人误以为可以拿它去猜别人的请求。
 *
 * <p><b>{@code photoUrls} 是 JSON 数组文本</b>（与 {@code refund_apply.evidence_urls}
 * 同款：库里存 JSON，领域层不加 Jackson 依赖）。客户端自行解析，解析失败按空处理。
 *
 * <h3>时效字段</h3>
 * {@code ageMinutes} 已发生的时长（终态则固定为「创建→终结」），
 * {@code slaMinutes} 为**已配置**的响应时限（未配置时为 {@code null}），
 * {@code overdue} 仅在配置了时限且已超时才为 {@code true}。
 * 三者一起才说得清「这单拖了多久」—— 只给一个数字，没人知道 40 分钟算不算久。
 */
public record FieldEventItem(Long id,
                             String eventNo,
                             Long eventId,
                             Long sessionId,
                             Long areaId,
                             String areaName,
                             String type,
                             String severity,
                             String title,
                             String content,
                             String photoUrls,
                             String status,
                             Long reporterAdminId,
                             String reporterName,
                             String source,
                             String deviceId,
                             Long assigneeAdminId,
                             String assigneeName,
                             LocalDateTime assignTime,
                             Boolean escalated,
                             LocalDateTime escalateTime,
                             LocalDateTime resolveTime,
                             String closeReason,
                             LocalDateTime createdAt,
                             LocalDateTime updatedAt,
                             long ageMinutes,
                             Integer slaMinutes,
                             boolean overdue,
                             List<LogItem> logs) {

    /**
     * 由实体构建视图。
     *
     * @param logs 仅详情接口传入；列表接口传 {@code null}（不查轨迹，省一次查询）
     * @param sla  P1/P2/P3 的响应时限分钟数，未配置传 {@code null}
     */
    public static FieldEventItem of(FieldEvent e, List<LogItem> logs, Integer sla) {
        LocalDateTime from = e.getCreatedAt();
        LocalDateTime to = e.getResolveTime() != null ? e.getResolveTime() : LocalDateTime.now();
        long age = (from == null) ? 0L : Math.max(0L, Duration.between(from, to).toMinutes());
        boolean overdue = sla != null && age > sla
                && !FieldEvent.STATUS_RESOLVED.equals(e.getStatus())
                && !FieldEvent.STATUS_CLOSED.equals(e.getStatus());
        return new FieldEventItem(
                e.getId(), e.getEventNo(), e.getEventId(), e.getSessionId(),
                e.getAreaId(), e.getAreaName(),
                e.getType(), e.getSeverity(), e.getTitle(), e.getContent(), e.getPhotoUrls(),
                e.getStatus(),
                e.getReporterAdminId(), e.getReporterName(), e.getSource(), e.getDeviceId(),
                e.getAssigneeAdminId(), e.getAssigneeName(), e.getAssignTime(),
                Boolean.TRUE.equals(e.getEscalated()), e.getEscalateTime(),
                e.getResolveTime(), e.getCloseReason(),
                e.getCreatedAt(), e.getUpdatedAt(),
                age, sla, overdue, logs);
    }

    /**
     * 处理轨迹条目。
     *
     * <p>转派 / 指派的「给谁」不在这里做名字回查（{@code admin_user} 属另一个域），
     * 写入时已把可读文案拼进 {@code content}（如「转派给 张三」），
     * 保证轨迹在任何端都能直接读。
     */
    public record LogItem(Long id,
                          String action,
                          String fromStatus,
                          String toStatus,
                          Long fromAssigneeId,
                          Long toAssigneeId,
                          String content,
                          Long operatorAdminId,
                          String operatorName,
                          LocalDateTime createdAt) {
    }
}
