package com.manzhan.domain.field.model;

import com.manzhan.domain.field.entity.FieldControlAck;
import com.manzhan.domain.field.entity.FieldControlOrder;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 限流指令视图（列表 / 详情共用）。
 *
 * <h3>{@code stateText} 为什么由服务端算</h3>
 * 状态文案是**唯一的合规边界**：需求明令「未获 ACK 不显示已生效」。
 * 若让两个客户端各自写一套 if-else，迟早有一端写成「已生效」——
 * 而这类文案错误在现场会直接导致放人或堵人。故文案由服务端给出，
 * 客户端**只允许渲染这个字段**，不再做二次判断。
 *
 * @param acks    回执明细（时间正序）
 * @param stateText 状态的中文表述（服务端唯一口径）
 */
public record FieldControlItem(Long id,
                               String controlNo,
                               Long eventId,
                               Long sessionId,
                               String scope,
                               String areaIds,
                               String areaNames,
                               String level,
                               String reasonCode,
                               String reason,
                               String instruction,
                               LocalDateTime planStartTime,
                               LocalDateTime planEndTime,
                               String status,
                               String stateText,
                               boolean requireConfirmer,
                               Long initiatorAdminId,
                               String initiatorName,
                               Long confirmerAdminId,
                               String confirmerName,
                               LocalDateTime confirmTime,
                               String executeResult,
                               LocalDateTime executeTime,
                               Long releaseAdminId,
                               String releaseName,
                               LocalDateTime releaseTime,
                               String releaseReason,
                               LocalDateTime createdAt,
                               /** 已收到回执人数（不含执行结果） */
                               int receivedCount,
                               List<AckItem> acks) {

    /** 回执条目。 */
    public record AckItem(Long id,
                          Long targetAdminId,
                          String targetName,
                          String ackType,
                          String remark,
                          LocalDateTime ackTime) {
    }

    /**
     * 由实体构建。
     *
     * @param areaNames 入口名称（按 areaIds 解析后拼好，避免前端再查一次）
     */
    public static FieldControlItem of(FieldControlOrder o, String areaNames,
                                      List<FieldControlAck> acks) {
        List<AckItem> items = acks == null ? List.of() : acks.stream()
                .map(a -> new AckItem(a.getId(), a.getTargetAdminId(), a.getTargetName(),
                        a.getAckType(), a.getRemark(), a.getAckTime()))
                .toList();
        int received = (int) items.stream()
                .filter(a -> FieldControlAck.ACK_RECEIVED.equals(a.ackType()))
                .count();
        return new FieldControlItem(
                o.getId(), o.getControlNo(), o.getEventId(), o.getSessionId(),
                o.getScope(), o.getAreaIds(), areaNames,
                o.getLevel(), o.getReasonCode(), o.getReason(), o.getInstruction(),
                o.getPlanStartTime(), o.getPlanEndTime(),
                o.getStatus(), stateText(o), o.needsConfirmer(),
                o.getInitiatorAdminId(), o.getInitiatorName(),
                o.getConfirmerAdminId(), o.getConfirmerName(), o.getConfirmTime(),
                o.getExecuteResult(), o.getExecuteTime(),
                o.getReleaseAdminId(), o.getReleaseName(), o.getReleaseTime(), o.getReleaseReason(),
                o.getCreatedAt(), received, items);
    }

    /**
     * 状态中文表述 —— **全站唯一口径**。
     *
     * <p>注意 {@code ISSUED} 的文案是「已发起，待确认」，不是「已下发」也不是「已生效」；
     * {@code CONFIRMED} 是「已确认，待现场回报」，仍不是「已生效」。
     * 真正可以说「现场已按指令执行」的只有 {@code EXECUTED}，且必须带回报人。
     */
    public static String stateText(FieldControlOrder o) {
        return switch (o.getStatus() == null ? "" : o.getStatus()) {
            case FieldControlOrder.STATUS_ISSUED ->
                    o.needsConfirmer() ? "已发起 · 待第二人确认" : "已发起 · 待现场回报";
            case FieldControlOrder.STATUS_CONFIRMED -> "已确认 · 待现场回报";
            case FieldControlOrder.STATUS_EXECUTED -> "现场已回报执行";
            case FieldControlOrder.STATUS_PARTIAL -> "现场回报：部分执行";
            case FieldControlOrder.STATUS_FAILED -> "现场回报：无法执行";
            case FieldControlOrder.STATUS_RELEASED -> "已解除";
            case FieldControlOrder.STATUS_EXPIRED -> "已到期（未解除，需复核）";
            default -> o.getStatus();
        };
    }
}
