package com.manzhan.domain.field.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 现场事件工单（表 {@code field_event}）。
 *
 * <h3>六个状态，没有「已升级」</h3>
 * {@link #STATUS_PENDING} → {@link #STATUS_CLAIMED} → {@link #STATUS_HANDLING}
 * → {@link #STATUS_PENDING_CONFIRM} → {@link #STATUS_RESOLVED}，任意非终态可
 * {@link #STATUS_CLOSED}。
 *
 * <p>需求文档 §5.2 把「已升级」列成状态之一，这里刻意**改成标记**
 * （{@link #escalated}）：升级后工单仍在「处理中」，若建模成状态，
 * 「升级之后还能不能追加处理记录」「升级算不算终态」都会变成没有答案的问题，
 * 状态机却从 6 条边膨胀到 10 条。详见 FEASIBILITY §5.1。
 *
 * <h3>为什么 `reporter_admin_id` 是 NOT NULL 而 `assignee_admin_id` 可空</h3>
 * 现场事件必须有发起人（否则无法回问「到底发生了什么」）；负责人可以暂时没有 ——
 * 「待分派」就是这个意思。
 */
@Getter
@Setter
@TableName("field_event")
public class FieldEvent extends BaseEntity {

    private static final long serialVersionUID = 1L;

    // ==================== 状态 ====================

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_CLAIMED = "CLAIMED";
    public static final String STATUS_HANDLING = "HANDLING";
    public static final String STATUS_PENDING_CONFIRM = "PENDING_CONFIRM";
    public static final String STATUS_RESOLVED = "RESOLVED";
    public static final String STATUS_CLOSED = "CLOSED";

    /** 终态：不再接受任何流转（只有 CLOSED 与 RESOLVED） */
    public static final java.util.Set<String> TERMINAL_STATUSES =
            java.util.Set.of(STATUS_RESOLVED, STATUS_CLOSED);

    // ==================== 类型（SAFETY 刻意不开放，见 FEASIBILITY §6 第 1 条） ====================

    public static final String TYPE_VERIFY = "VERIFY";
    public static final String TYPE_DEVICE = "DEVICE";
    public static final String TYPE_QUEUE = "QUEUE";
    public static final String TYPE_DISPUTE = "DISPUTE";
    public static final String TYPE_OTHER = "OTHER";

    public static final java.util.Set<String> ALLOWED_TYPES =
            java.util.Set.of(TYPE_VERIFY, TYPE_DEVICE, TYPE_QUEUE, TYPE_DISPUTE, TYPE_OTHER);

    // ==================== 严重级别 ====================

    public static final String SEVERITY_P1 = "P1";
    public static final String SEVERITY_P2 = "P2";
    public static final String SEVERITY_P3 = "P3";

    public static final java.util.Set<String> ALLOWED_SEVERITIES =
            java.util.Set.of(SEVERITY_P1, SEVERITY_P2, SEVERITY_P3);

    // ==================== 来源 ====================

    public static final String SOURCE_PHONE = "PHONE";
    public static final String SOURCE_PC = "PC";

    // ==================== 字段 ====================

    /** 人可读工单号：FE + yyyyMMdd + 6 位大写十六进制，全局唯一 */
    private String eventNo;

    private Long eventId;

    private Long sessionId;

    private Long areaId;

    /** 区域名快照（区域改名不影响历史单的表述） */
    private String areaName;

    private String type;

    private String severity;

    private String title;

    private String content;

    /** JSON 数组字符串（与 refund_apply.evidence_urls 同款：库里存 String，不挂 TypeHandler） */
    private String photoUrls;

    private String status;

    private Long reporterAdminId;

    private String reporterName;

    private String source;

    private String deviceId;

    private String clientRequestId;

    private Long assigneeAdminId;

    private String assigneeName;

    private LocalDateTime assignTime;

    /** 升级标记（不是状态）：只影响提醒优先级，工单仍在原状态继续流转 */
    private Boolean escalated;

    private LocalDateTime escalateTime;

    private LocalDateTime resolveTime;

    private String closeReason;
}
