package com.manzhan.api.miniapp.dto.user;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * API-C-004 更新用户资料请求体。
 *
 * <p><b>两个字段都可选，但至少要传一个</b>（契约明确）—— 都不传时是空操作，
 * 会让前端「保存」按钮表现为「点了没反应」，故在 Service 侧显式拒绝（40015）。
 *
 * <p><b>{@code nickname} 不做字符白名单</b>：契约要求「支持 emoji」，
 * 用 {@code @Pattern} 限定中文/字母反而会把合法昵称挡掉；长度与空白由 Service 校验。
 * emoji 会占 2 个 char（代理对），故长度上限给到 64（契约 1–64 字符）。
 *
 * <p><b>{@code avatarUrl} 用 {@code @Pattern} 限定 http(s)}</b>：
 * 这是真实的注入面 —— 若允许 {@code javascript:} 或 {@code data:}，
 * 前端把头像渲染进 {@code <img src>} 时可能被用于 XSS。
 *
 * @param nickname  新昵称（null = 不改）
 * @param avatarUrl 新头像（null = 不改）
 */
public record UpdateProfileRequest(
        @Size(min = 1, max = 64, message = "昵称长度需在 1-64 字符之间")
        String nickname,

        @Size(max = 512, message = "头像地址长度不得超过 512")
        @Pattern(regexp = "^$|^https?://.+", message = "头像地址必须以 http:// 或 https:// 开头")
        String avatarUrl) {

    /** 两个字段都为 null 时（空提交）返回 true。 */
    public boolean isEmpty() {
        return (nickname == null || nickname.isBlank())
                && (avatarUrl == null || avatarUrl.isBlank());
    }
}