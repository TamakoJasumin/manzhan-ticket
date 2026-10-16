package com.manzhan.api.miniapp.error;

import com.manzhan.common.core.ErrorCode;

/**
 * C 端通用错误码（docs/API-CONTRACTS.md（C 端篇） §3.1）。
 *
 * <p>号段说明：{@code 40001/40002/40003} 复用 common 的 {@code CommonErrorCode}
 * （两端语义一致，不重复定义）；本枚举只承载 C 端契约新增的通用码。
 * 业务域码在各 domain 的 {@code C*ErrorCode}（号段 401xx~410xx）。
 */
public enum CExtraErrorCode implements ErrorCode {

    /** 429：触发限流（登录 / 下单 / 留言等场景，Redis 固定窗口计数） */
    RATE_LIMITED(40004, "操作过于频繁，请稍后再试", 429),

    /** 幂等键命中且首次请求仍在处理中 */
    DUPLICATE_REQUEST(40005, "请求重复提交，请勿重复操作"),

    /** 文件上传失败（OSS/MinIO 或本地落盘异常；common 的 LocalFileStorage 抛同码） */
    FILE_UPLOAD_FAILED(40006, "文件上传失败，请重试"),

    /**
     * 对账文件解析失败（号段占位，见 API-CONTRACTS.md（管理端篇） §3.1：40071）。
     * 归属说明：对账服务（PayReconcileService）在共享 domain 层，桩阶段先由 C 端承载该码位，
     * 管理端接入后如需独立枚举再平移（码值不变，契约口径不变）。
     */
    RECONCILE_PARSE_FAILED(40071, "对账文件解析失败");

    private final int code;
    private final String message;
    private final int httpStatus;

    CExtraErrorCode(int code, String message) {
        this(code, message, 200);
    }

    CExtraErrorCode(int code, String message, int httpStatus) {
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
