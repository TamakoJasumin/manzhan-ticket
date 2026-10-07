package com.manzhan.domain.user.error;

import com.manzhan.common.core.ErrorCode;

/**
 * C 端鉴权与用户错误码（号段 {@code 40011~40015}、{@code 401xx}）。
 *
 * <p>与 docs/API-CONTRACT-MINIAPP.md §3.2 / §3.7 逐条对齐；
 * {@code 400xx} 管理端语义的码位（如 {@code 40015} 会话失效）与 C 端重号，
 * 语义以各自契约为准（ARCHITECTURE-C-EXPANSION Part G）。
 */
public enum CUserErrorCode implements ErrorCode {

    /** 微信登录失败：code2session 调用失败 / code 无效（SYS-001） */
    WX_LOGIN_FAILED(40011, "微信登录失败，请重试"),

    /** 账号已被限制：user.status = BANNED（BR-BUY-015） */
    ACCOUNT_BANNED(40012, "账号已被限制，请联系客服"),

    /** 账号已注销：user.status = CANCELLED */
    ACCOUNT_CANCELLED(40013, "账号已注销"),

    /** 刷新令牌无效 / 过期 / 已使用（HTTP 401） */
    REFRESH_INVALID(40014, "登录状态已失效，请重新登录", 401),

    /** 资料更新字段校验失败（SYS-002） */
    PROFILE_INVALID(40015, "昵称或头像不合法"),

    // ==================== 实名（401xx） ====================

    /** 身份证号格式 / 校验位不符（BR-RN-002） */
    ID_CARD_FORMAT_INVALID(40101, "身份证号格式不正确，请检查后重新输入"),

    /** 证件号全局唯一冲突（BR-RN-004） */
    ID_CARD_ALREADY_BOUND(40102, "该证件号已被其他账号绑定，请勿重复实名"),

    /** 实名数量超上限（BR-RN-005），文案：实名信息最多添加 {0} 条 */
    REALNAME_COUNT_EXCEEDED(40103, "实名信息最多添加 {0} 条"),

    /** 实名已被订单引用不可删除（BR-RN-012） */
    REALNAME_IN_USE(40104, "该实名已用于购票，不可删除"),

    /** 姓名格式不符（BR-RN-003） */
    REALNAME_NAME_INVALID(40105, "请输入真实的姓名"),

    /** 证件类型非 ID_CARD（BR-RN-001） */
    ID_TYPE_UNSUPPORTED(40106, "暂仅支持中华人民共和国居民身份证"),

    /** 购票/支付/退款前置：未完成实名（BR-BUY-001） */
    REALNAME_REQUIRED(40110, "购票需完成实名认证，请先完成实名登记"),

    /** 越权访问实名记录 / 不存在 */
    REALNAME_NOT_FOUND(40111, "实名信息不存在或无权访问");

    private final int code;
    private final String message;
    private final int httpStatus;

    CUserErrorCode(int code, String message) {
        this(code, message, 200);
    }

    CUserErrorCode(int code, String message, int httpStatus) {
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
