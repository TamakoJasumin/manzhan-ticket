package com.manzhan.domain.message.error;

import com.manzhan.common.core.ErrorCode;

/**
 * 留言 / 举报域错误码（号段 {@code 408xx}，见 docs/API-CONTRACTS.md（管理端篇） §3.7）。
 *
 * <p>取值与文案<b>逐字照抄契约</b>，不自行发明；HTTP 状态同样对齐契约第 2 列
 * （只有 {@code 40812} 是 400，其余均为 200 —— 契约「其余业务失败统一 200」）。
 *
 * <p>本期只实现 P1 的 MSG-04/05/06/07/08，因此实际被引用的是
 * {@link #SENSITIVE_WORD_EXISTS}（MSG-05 重复新增）与
 * {@link #REPORT_ALREADY_HANDLED}（MSG-08 重复处置）；
 * 其余条目一并落地是为了让号段完整、避免后续批次各自造轮子撞号。
 */
public enum MessageErrorCode implements ErrorCode {

    /** 命中敏感词拦截策略（C 端发布留言，BR-VAL-040） */
    MESSAGE_SENSITIVE_HIT(40801, "留言包含违规内容（涉及票务交易），请修改后再发布", 200),

    /** 发布频率限制 / 内容去重（C 端，BR-VAL-041） */
    MESSAGE_TOO_FREQUENT(40802, "留言过于频繁，请稍后再试 / 请勿重复发布相同内容", 200),

    /** 重复审核同一留言（P0 MSG-02，BR-VAL-042） */
    MESSAGE_ALREADY_AUDITED(40811, "该留言已隐藏/已删除，不可重复操作", 200),

    /** 留言隐藏 / 删除未填审核意见（ADM-I02） */
    MESSAGE_AUDIT_OPINION_REQUIRED(40812, "请填写审核意见", 400),

    /** MSG-05 敏感词重复新增（ADM-I03） */
    SENSITIVE_WORD_EXISTS(40813, "敏感词已存在", 200),

    /** 内置词条不可删除（本期未提供删除接口，预留给后续批次） */
    SENSITIVE_WORD_BUILTIN(40814, "系统内置敏感词不可删除", 200),

    /** MSG-08 举报单已终态，不可重复处置（ADM-I04） */
    REPORT_ALREADY_HANDLED(40815, "该举报已处理，不可重复处置", 200),

    /** 同一活动内已存在置顶留言（P2 MSG-10，ADM-I05） */
    MESSAGE_TOP_CONFLICT(40816, "同一活动内已存在置顶留言", 200);

    private final int code;
    private final String message;
    private final int httpStatus;

    MessageErrorCode(int code, String message, int httpStatus) {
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
