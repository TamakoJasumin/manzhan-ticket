package com.manzhan.domain.ticket.error;

import com.manzhan.common.core.ErrorCode;

/**
 * C 端转让与通行证错误码（号段 {@code 40811~40815}、{@code 40901~40911}）。
 *
 * <p>与 docs/API-CONTRACTS.md（C 端篇） §3.8 / §3.9 逐条对齐。
 * {@code 40812} 在契约中承载三种触发条件（未实名 / 自领 / 已过期），对应三个枚举项。
 *
 * <p><b>40908~40911 是管理端通行证扫码链路的补充</b>（非契约原有）：原 40901~40907
 * 全是「申请 / 审核」语义，扫到 {@code EXPIRED} / {@code VOIDED} 的通行证时无码可用，
 * 而核销台必须明确区分「已失效」与「已作废」——两者的现场处置完全不同。
 *
 * <p><b>★ 2026-10-20 起以下枚举已不可达（保留，不回收）</b>：
 * {@code 40903} / {@code 40904}（COSER、摄影师材料校验）、{@code 40905}（STAFF 需主办方发放）、
 * {@code 40912}（非退回状态重提）。原因是 C 端自助申证端点已删除，
 * {@code pass_apply} 只剩 {@code VOLUNTEER} 一种来源，而「退回后重提」已合并进
 * {@code PassService#submitApply}（复用退回单），不再有独立的重提动作。
 * <b>{@code 40913}（重提超次数）仍在使用</b>，由上述合并逻辑抛出。
 * <b>刻意不删</b>：错误码是客户端码表与运维日志共同引用的对外标识，
 * 回收后若历史日志 / 老版本小程序里出现该码，会失去可读文案。
 *
 * <p><b>本枚举无 {@code httpStatus} 字段</b>：{@link ErrorCode} 接口给了 default = HTTP 200，
 * 符合契约「其余业务失败统一 HTTP 200」。
 */
public enum CTicketErrorCode implements ErrorCode {

    // ==================== 转让（408xx） ====================

    /** 已核销/已失效/退款中的票券不支持转让（BR-MSG-010） */
    TRANSFER_PRECONDITION_FAILED(40811, "已核销/已失效/退款中的票券不支持转让"),

    /** 领取人未实名（BR-MSG-011） */
    CLAIM_NEED_REALNAME(40812, "请先完成实名认证后再领取"),

    /** 不能领取自己发起的转让（BR-MSG-011） */
    CLAIM_SELF_FORBIDDEN(40812, "不能领取自己发起的转让"),

    /** 转让单已过期 / 已取消（BR-MSG-011） */
    CLAIM_EXPIRED(40812, "该转让已过期"),

    /** 并发领取失败：已被他人领取（BR-MSG-012） */
    CLAIM_TAKEN(40813, "该票券已被他人领取"),

    /** 超过 transfer.max_times（BR-MSG-010） */
    TRANSFER_LIMIT_EXCEEDED(40814, "该票券已转让过，不可再次转让"),

    /** 通行证不支持转让（产品决策 #4：本期全部禁止） */
    PASS_TRANSFER_NOT_SUPPORTED(40815, "该类型通行证不支持转让"),

    // ==================== 通行证（409xx） ====================

    /** pass.type 不在七值枚举内（BR-PASS-001） */
    PASS_TYPE_INVALID(40901, "通行证类型不合法"),

    /** 同活动同类型存在有效通行证 / 非终态申请（BR-PASS-002） */
    PASS_DUPLICATE_APPLY(40902, "您已持有该活动的通行证，请勿重复申请"),

    /** COSER_FREE 材料缺失（BR-PASS-003） */
    PASS_COSER_MATERIAL_MISSING(40903, "请完整填写 coser 信息并上传 cos 作品"),

    /** OFFICIAL_PHOTOGRAPHER 材料缺失（BR-PASS-004） */
    PASS_PHOTOGRAPHER_MATERIAL_MISSING(40904, "请上传摄影作品集以证明摄影资质"),

    /** 自助申请 STAFF 被拒（BR-PASS-005） */
    PASS_STAFF_BY_ORGANIZER_ONLY(40905, "工作人员通行证需由主办方发放"),

    /** 越权访问通行证（BR-VAL-003） */
    PASS_NOT_FOUND(40906, "通行证不存在或无权访问"),

    /** 活动未开放对应类型申请 */
    PASS_APPLY_CLOSED(40907, "该活动暂不开放通行证申请"),

    // ==================== 通行证扫码核验（409xx 续，VER-P01 ~ VER-P04）====================

    /**
     * 扫到的不是通行证二维码（{@code payload.kind() != PASS}）。
     *
     * <p><b>为什么要单独一码而不是复用 {@code PASS_NOT_FOUND}</b>：本条的成因是
     * 「凭证类型不对」（扫到的是票），与「通行证不存在」是两回事 ——
     * 现场误扫票券时给出「这是票，不是通行证」比「通行证不存在」可诊断得多。
     */
    PASS_CODE_KIND_MISMATCH(40908, "该二维码不是通行证，请确认后重试"),

    /** 通行证已失效（{@code status = EXPIRED}，有效期自然届满，BR-PASS-008） */
    PASS_STATUS_EXPIRED(40909, "该通行证已失效"),

    /** 通行证已作废（{@code status = VOIDED}，管理端吊销 / 发现转借冒用） */
    PASS_STATUS_VOIDED(40910, "该通行证已作废，请联系主办方"),

    /** 通行证不在有效期内（{@code valid_start} / {@code valid_end} 之外） */
    PASS_VALIDITY_OUT_OF_RANGE(40911, "该通行证不在有效期内"),

    // ==================== 通行证申请重新提交（API-C-110）====================

    /**
     * 申请未处于「退回」状态（API-C-110 仅 {@code RETURNED} 可重提）。
     *
     * <p>与报名共用同一条语义：{@code REJECTED} 是「本次申请被否决」，
     * 允许重提等于让被拒的人无限次刷申请，审核队列会被同一批人占满。
     */
    PASS_RESUBMIT_NOT_ALLOWED(40912, "该申请未处于退回状态，无法重新提交"),

    /** 重提次数已达 {@code pass.max_resubmit} 上限。 */
    PASS_RESUBMIT_LIMIT_EXCEEDED(40913, "已超过重新提交次数上限（{0} 次），请联系主办方"),

    // ==================== 管理端申证审核发证（API-PASS-02 ~ 03，V2）====================

    /** 通行证申请不存在 */
    PASS_APPLY_NOT_FOUND(40914, "通行证申请不存在"),

    /** 申请不处于「审核中」状态（重复审核 / 已终态） */
    PASS_APPLY_STATUS_NOT_ALLOWED(40915, "该申请当前状态不允许审核"),

    /** 退回 / 未通过时审核意见必填 */
    PASS_APPLY_OPINION_REQUIRED(40916, "退回或未通过必须填写审核意见"),

    /** 实体通行证编号在同活动内重复（uk_pass_physical） */
    PASS_PHYSICAL_NO_DUPLICATE(40917, "实体通行证编号在该活动中已存在");

    private final int code;
    private final String message;

    CTicketErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public int code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
