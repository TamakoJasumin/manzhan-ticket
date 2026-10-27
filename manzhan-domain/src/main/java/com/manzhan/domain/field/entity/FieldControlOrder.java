package com.manzhan.domain.field.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * 现场限流指令（表 {@code field_control_order}）。
 *
 * <h3>这是「协同人工」而不是「控制设备」</h3>
 * 需求 §5.4：首期目标是「发起并协同执行限流」，<b>不接管闸机</b>。
 * 因此状态里没有「已生效」这种说法 —— 只有
 * {@link #STATUS_ISSUED 已发起} → {@link #STATUS_CONFIRMED 已确认}
 * → {@link #STATUS_EXECUTED 已回报执行}。
 * 界面文案必须与状态一一对应，不得把「已下发」渲染成「已生效」：
 * 没拿到现场人员回报就宣称限流已生效，是这类功能最容易造成的真实事故。
 *
 * <h3>双人确认的判据</h3>
 * {@link #requireConfirmer} 在发起时按
 * 「{@code scope = ALL} 且 {@code level >= L2}」计算并**落库快照** ——
 * 判据以后调整时，历史指令的「当时是否需要确认」不应被改写。
 */
@Getter
@Setter
@TableName("field_control_order")
public class FieldControlOrder extends BaseEntity {

    private static final long serialVersionUID = 1L;

    // ==================== 状态 ====================

    /** 已发起（高风险时还没确认，尚不可执行） */
    public static final String STATUS_ISSUED = "ISSUED";
    /** 已双人确认 */
    public static final String STATUS_CONFIRMED = "CONFIRMED";
    /** 现场回报：已执行 */
    public static final String STATUS_EXECUTED = "EXECUTED";
    /** 现场回报：部分执行 */
    public static final String STATUS_PARTIAL = "PARTIAL";
    /** 现场回报：无法执行（必须写原因） */
    public static final String STATUS_FAILED = "FAILED";
    /** 已解除 */
    public static final String STATUS_RELEASED = "RELEASED";
    /** 已到期未解除（定时任务置位，不静默延长） */
    public static final String STATUS_EXPIRED = "EXPIRED";

    /** 终态：不再接受确认/回报 */
    public static final Set<String> TERMINAL_STATUSES = Set.of(STATUS_RELEASED, STATUS_EXPIRED);

    /** 已下达但未结束（含已回报结果）—— 用于「当前生效中的限流」展示 */
    public static final Set<String> OPEN_STATUSES =
            Set.of(STATUS_ISSUED, STATUS_CONFIRMED, STATUS_EXECUTED, STATUS_PARTIAL, STATUS_FAILED);

    // ==================== 范围与级别 ====================

    public static final String SCOPE_ALL = "ALL";
    public static final String SCOPE_AREA = "AREA";
    public static final Set<String> ALLOWED_SCOPES = Set.of(SCOPE_ALL, SCOPE_AREA);

    public static final String LEVEL_L1 = "L1";
    public static final String LEVEL_L2 = "L2";
    public static final String LEVEL_L3 = "L3";
    public static final Set<String> ALLOWED_LEVELS = Set.of(LEVEL_L1, LEVEL_L2, LEVEL_L3);

    public static final String REASON_CAPACITY = "CAPACITY";
    public static final String REASON_SAFETY = "SAFETY";
    public static final String REASON_EQUIPMENT = "EQUIPMENT";
    public static final String REASON_OTHER = "OTHER";
    public static final Set<String> ALLOWED_REASONS =
            Set.of(REASON_CAPACITY, REASON_SAFETY, REASON_EQUIPMENT, REASON_OTHER);

    // ==================== 字段 ====================

    private String controlNo;

    private Long eventId;

    private Long sessionId;

    private String scope;

    /** JSON 数组文本（入口 id），scope=AREA 时必填 */
    private String areaIds;

    private String level;

    private String reasonCode;

    private String reason;

    private String instruction;

    private LocalDateTime planStartTime;

    private LocalDateTime planEndTime;

    private String status;

    private Boolean requireConfirmer;

    private Long initiatorAdminId;

    private String initiatorName;

    private Long confirmerAdminId;

    private String confirmerName;

    private LocalDateTime confirmTime;

    private String executeResult;

    private LocalDateTime executeTime;

    private Long releaseAdminId;

    private String releaseName;

    private LocalDateTime releaseTime;

    private String releaseReason;

    private String clientRequestId;

    /** 是否需要第二人确认（发起时快照）。 */
    public boolean needsConfirmer() {
        return Boolean.TRUE.equals(requireConfirmer);
    }

    /** 是否已具备执行条件：低风险直接可执行，高风险必须已确认。 */
    public boolean executable() {
        return !needsConfirmer() || STATUS_CONFIRMED.equals(status)
                || STATUS_EXECUTED.equals(status) || STATUS_PARTIAL.equals(status)
                || STATUS_FAILED.equals(status);
    }
}
