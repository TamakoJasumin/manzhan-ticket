package com.manzhan.domain.ticket.error;

import com.manzhan.common.core.ErrorCode;

/**
 * 票券 / 核销错误码（号段 {@code 405xx}，见契约 §3 与附录 B 核销失败原因码清单）。
 *
 * <p><b>号段空洞说明</b>：{@code 40520} 是历史空洞（V2 契约定义时跳过，
 * 被 {@link #REISSUE_NOT_ALLOWED} 的 40521 越过），<b>新码不得填 40520</b>，
 * 否则后续若契约回头补上 40520 的语义会产生一号两义。
 */
public enum TicketErrorCode implements ErrorCode {

    /** 200：该票券已核销（USED 且达上限） */
    ALREADY_USED(40501, "该票券已核销", 200),

    /** 200：票券已失效（EXPIRED 自然失效） */
    TICKET_EXPIRED(40502, "该票券已失效，无法核销", 200),

    /** 200：票券转让中 */
    TRANSFERRING(40503, "该票券正在转让中，暂不可核销", 200),

    /** 200：票券已退款作废 */
    VOIDED_BY_REFUND(40504, "该票券已退款作废，无法核销", 200),

    /** 200：票券已转让 */
    TRANSFERRED(40505, "该票券已转让，请核销受让人的新票券", 200),

    /** 200：无可撤销的核销次数 */
    NOTHING_TO_REVOKE(40506, "该票券无可撤销的核销记录", 200),

    /** 200：超过可撤销时间窗口（与角色无关，BR-VER-012） */
    REVOKE_WINDOW_EXCEEDED(40507, "已超过可撤销时间范围（12 小时），请改用作废 + 补发处理", 200),

    /** 200：票券已失效，无法撤销 */
    REVOKE_TICKET_EXPIRED(40508, "该票券已失效，无法撤销", 200),

    /** 200：票券已管理端作废 */
    VOIDED_BY_ADMIN(40509, "该票券已作废，无法核销", 200),

    /** 200：票券码无效 */
    CODE_INVALID(40510, "票券码无效，请确认后重试", 200),

    /** 200：票券不存在 */
    TICKET_NOT_FOUND(40511, "票券不存在，请确认票券码是否正确", 200),

    /** 200：退款处理中 */
    IN_REFUND_PROCESS(40512, "该票券退款处理中，暂不可核销", 200),

    /** 200：票券不属于本场次 */
    SESSION_MISMATCH(40513, "该票券不属于本场次，请核对日期", 200),

    /** 200：已过有效期 */
    PAST_EXPIRE_TIME(40514, "该票券已过期，无法核销", 200),

    /** 200：未到入场时间 */
    NOT_YET_OPEN(40515, "尚未到入场时间", 200),

    /** 200：无本场次核销权限（核销员绑定场次的权限模型落地前仅超管/运营放行） */
    NO_SESSION_PERMISSION(40516, "您无本场次核销权限", 200),

    /** 200：扫到的是**通行证**二维码，请走通行证扫码（只读查身份，不核销） */
    PASS_CODE_SCANNED(40522, "该二维码为通行证，请使用「通行证扫码」查询身份（通行证不参与核销）", 200),

    /** 200：核销并发锁获取失败 */
    VERIFY_LOCK_FAILED(40517, "该票券正在核销中，请稍后重试", 200),

    /** 400：撤销原因必填 */
    REVOKE_REASON_REQUIRED(40518, "请填写撤销原因", 400),

    /** 400：撤销原因/作废原因必填（作废场景） */
    VOID_REASON_REQUIRED(40519, "请填写作废原因", 400),

    /** 400：补发前置状态不满足（仅 UNUSED 可补发） */
    REISSUE_NOT_ALLOWED(40521, "仅待使用（UNUSED）状态的票券可补发", 400),

    /** 200：该核销记录已有待审的撤销申请，请等待审批（或联系超管直接处理） */
    REVOKE_APPLY_EXISTS(40523, "该核销记录已有待审的撤销申请，请等待审批", 200),

    /** 200：撤销申请不存在 */
    REVOKE_APPLY_NOT_FOUND(40524, "撤销申请不存在", 200),

    /** 200：撤销申请当前状态不允许审核（仅 PENDING 可批准/驳回） */
    REVOKE_APPLY_STATUS_NOT_ALLOWED(40525, "该撤销申请已被处理，无法重复审核", 200),

    /** 400：驳回撤销申请必须填写审核意见（核销员需要知道为什么被拒） */
    REVOKE_APPLY_OPINION_REQUIRED(40526, "驳回必须填写审核意见", 400);

    private final int code;
    private final String message;
    private final int httpStatus;

    TicketErrorCode(int code, String message, int httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    @Override
    public int code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }

    @Override
    public int httpStatus() {
        return httpStatus;
    }
}
