package com.manzhan.common.core;

/**
 * 错误码契约。
 *
 * <p>业务侧（manzhan-domain）抛异常时只依赖本接口，因此本接口必须保持零 Web 依赖
 * —— 故 {@link #httpStatus()} 返回的是 {@code int} 而非 {@code HttpStatus}。
 *
 * <p>号段划分（见 docs/API-CONTRACTS.md（管理端篇） §3）：
 * <ul>
 *   <li>{@code 400xx / 401xx} 通用、鉴权与权限</li>
 *   <li>{@code 410xx} 活动 / 场次 / 票种</li>
 *   <li>{@code 403xx} 库存</li>
 *   <li>{@code 402xx / 406xx} 订单 / 退款</li>
 *   <li>{@code 405xx} 核销</li>
 *   <li>{@code 407xx} 报名 / 签到</li>
 *   <li>{@code 408xx} 留言 / 举报</li>
 *   <li>{@code 500xx} 系统级</li>
 * </ul>
 *
 * <p>约定：{@code code = 0} 表示成功；消息中的占位符统一使用 {@code {0}}、{@code {1}} 形式，
 * 由全局异常处理器按传入的参数顺序替换。
 */
public interface ErrorCode {

    /** 业务错误码，0 表示成功。 */
    int code();

    /** 面向用户的提示文案，成功时为 {@code "success"}。 */
    String message();

    /**
     * 该业务错误码对应的 HTTP 状态码。
     *
     * <p>契约（API-CONTRACTS.md（管理端篇） §2.2）规定：
     * <b>「参数/格式错误 400、未登录 401、越权 403、服务端异常 500，
     * 其余业务失败统一 HTTP 200 + 非 0 业务码」</b>。
     * 因此本方法默认返回 {@code 200}，只有需要体现非 200 语义的错误码才覆盖它。
     *
     * <p>注意这是**契约要求**而非可选优化：例如 {@code 40013}（账号锁定）必须返回
     * HTTP 423、{@code 40050}（数据不存在）必须返回 HTTP 404，
     * 否则前端基于 HTTP 状态码的分支（如登录页的锁定倒计时）会走错。
     */
    default int httpStatus() {
        return 200;
    }
}
