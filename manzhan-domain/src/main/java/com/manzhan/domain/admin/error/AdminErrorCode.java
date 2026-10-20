package com.manzhan.domain.admin.error;

import com.manzhan.common.core.ErrorCode;

/**
 * 管理端鉴权错误码（号段 {@code 400xx}，见 docs/API-CONTRACTS.md（管理端篇） §3.1）。
 *
 * <p>HTTP 状态严格对齐契约：
 * <ul>
 *   <li>{@code 40011} / {@code 40012} / {@code 40015} → 400</li>
 *   <li>{@code 40013} 账号锁定 → <b>423</b>（Locked）</li>
 *   <li>{@code 40014} 账号停用 → <b>403</b></li>
 * </ul>
 */
public enum AdminErrorCode implements ErrorCode {

    /** 400：图形验证码不匹配或超时（BR-VAL-051） */
    CAPTCHA_INVALID(40011, "验证码错误或已过期", 400),

    /** 400：账号不存在或 BCrypt 校验失败（BR-VAL-051） */
    BAD_CREDENTIALS(40012, "账号或密码错误", 400),

    /** 423：连续登录失败达阈值锁定（BR-VAL-052） */
    ACCOUNT_LOCKED(40013, "账号已锁定，请 {0} 分钟后重试", 423),

    /** 403：账号已停用 */
    ACCOUNT_DISABLED(40014, "账号已停用，请联系管理员", 403),

    /** 400：令牌与 Redis 中的会话不一致（已登出 / 改密后被吊销的旧令牌仍在使用） */
    SESSION_INVALID(40015, "会话已失效，请重新登录", 400),

    /** 429：刷新令牌触发频控（按 IP 固定窗口限流，契约 §7） */
    TOO_MANY_REQUESTS(429, "操作过于频繁，请稍后重试", 429),

    /** 400：新密码复杂度不足（≥8 位且含字母与数字） */
    WEAK_PASSWORD(40002, "新密码至少 8 位，且需同时包含字母与数字", 400),

    /** 400：登录账号已存在（SYS-02，uk_admin_user.username 冲突） */
    USERNAME_EXISTS(40063, "登录账号已存在", 400),

    /** 400：不允许对超级管理员 / 当前登录者本人执行该操作（SYS-04/05/06） */
    SUPER_ADMIN_PROTECTED(40064, "不允许对超级管理员或当前登录账号执行该操作", 400),

    /** 400：角色编码或角色名称已存在（SYS-08/09） */
    ROLE_DUPLICATED(40060, "角色编码或角色名称已存在", 400),

    /** 400：角色已被账号引用，无法删除（SYS-10） */
    ROLE_IN_USE(40061, "角色已被账号引用，无法删除", 400),

    /** 400：系统内置角色不可删除 / 不可改权限（SYS-10/12） */
    ROLE_SYSTEM_PROTECTED(40062, "系统内置角色不可删除或修改权限", 400),

    /** 400：权限标识已存在（SYS-14/15，uk_admin_menu_perm） */
    PERM_CODE_EXISTS(40065, "权限标识已存在", 400),

    /** 400：存在子节点，无法删除（SYS-16） */
    MENU_HAS_CHILDREN(40066, "存在子节点，请先删除子节点", 400),

    /** 400：菜单被角色引用，无法删除（SYS-16） */
    MENU_IN_USE(40067, "菜单已被角色引用，请先解除绑定", 400),

    /** 400：系统内置字典禁止删除/停用（ADM-A07） */
    DICT_SYSTEM_PROTECTED(40068, "系统内置字典不可删除或停用", 400),

    /** 400：字典编码或字典项取值已存在（uk_dict_type_code / uk_dict_data_code_value） */
    DICT_DUPLICATED(40069, "字典编码或字典项取值已存在", 400),

    /** 400：字典类型下存在字典项，无法删除 */
    DICT_IN_USE(40070, "字典类型下存在字典项，请先删除字典项", 400),

    /**
     * 400：系统内置字典项的 {@code value} 不可修改。
     *
     * <p>为什么单独一个码而不复用 {@link #DICT_SYSTEM_PROTECTED}：两者防线不同。
     * 40068 防的是「删掉 / 停用整个内置字典」，而本码防的是**改掉一个已有业务数据的
     * 取值名**——那是静默的数据损坏：业务表里存的是 {@code PENDING_PAY}，
     * 字典改成 {@code WAIT_PAY} 后该状态在下拉里消失、列表标签退化成原始值，
     * 且没有任何报错。故必须给出可区分的提示，让运营知道该改的是文案（label）不是取值。
     */
    DICT_VALUE_IMMUTABLE(40073, "系统内置字典项的取值不可修改，如需调整请改展示名", 400),

    /**
     * 400：{@code css_class} 不在 Arco a-tag 合法色相名白名单内。
     *
     * <p>Arco 把 {@code <a-tag color="x">} 的 color 当**类名片段**拼接
     * （{@code class="arco-tag arco-tag-x"}），而 TAG_COLORS 只有 13 个色相名，
     * 不含 success / warning / danger 这类语义名。传语义名会**静默**渲染成
     * 无背景的空白块——TS 不报错、构建不报错、页面也不报错。
     * 故在写入口按白名单拦截，宁可报错也不要留一个看不见的问题。
     */
    DICT_CSS_CLASS_INVALID(40074, "标签样式须为 Arco 合法色相名（red/orange/green/gray/arcoblue 等）", 400),

    // ==================== 安卓值班台（MOBILE-APP-MVP §8.5，续延 40074 之后） ====================

    /**
     * 400：会话不存在或已失效（AUTH-10/11 设备会话管理）。
     *
     * <p><b>与 {@link #SESSION_INVALID}（40015）的分工不可混用</b>：
     * 40015 是「请求所携带的令牌指向的会话已被吊销」——发生在<b>鉴权过滤链</b>里，
     * 客户端唯一正确反应是回登录页；40075 只出现在<b>会话管理接口的目标参数</b>上
     * （要踢的那个 sid 查不到），此时调用者自己的登录态是好的，
     * 若复用 40015 会让客户端把管理员自己也踢下线。
     *
     * <p>注：「踢一个已经失效的 sid」按契约走幂等 200，<b>不</b>抛本码；
     * 本码只用于「目标 sid 不属于当前账号 / 格式非法」这类真正的不可处理情形。
     */
    SESSION_NOT_FOUND(40075, "会话不存在或已失效", 400),

    /**
     * 400：客户端版本过低（APP-01 服务端兜底）。
     *
     * <p>强制升级的主战场在客户端（{@code GET /app/version} 的 {@code minSupportedVersionCode}），
     * 本码是服务端<b>兜底</b>：客户端若绕过升级检查直接登录并带上
     * {@code X-App-Version-Code}，低于服务端最低支持版本时在此拦下，
     * 客户端据业务码跳升级页（下载地址通过 {@code GET /app/version} 现取）。
     *
     * <p>为什么值得单开一个码而不是复用 40002：前端要区分「参数填错」与
     * 「你该升级了」，两者的交互完全不同（前者留在登录页改输入，后者跳升级页）。
     */
    APP_VERSION_UNSUPPORTED(40076, "当前客户端版本过低，请升级后使用", 400);

    private final int code;
    private final String message;
    private final int httpStatus;

    AdminErrorCode(int code, String message, int httpStatus) {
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
