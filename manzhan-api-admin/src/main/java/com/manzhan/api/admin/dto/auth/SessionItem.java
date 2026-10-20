package com.manzhan.api.admin.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 在线设备（会话）列表项（AUTH-10）。
 *
 * <p>字段口径（MOBILE-APP-MVP §8.2）：{@code deviceId} 来自客户端上报的
 * {@code X-Device-Id}；{@code sid} 不对外暴露成「可猜的凭证」—— 它能吊销会话，
 * 所以只在「已登录 + 只能操作自己」的上下文里出现。
 *
 * @param sid         会话 id（远程下线时作为路径参数回传）
 * @param deviceId    客户端生成的持久设备标识（旧会话 / Web 端可能为空）
 * @param deviceName  设备展示名（如 {@code Xiaomi 14 · Android 15}）
 * @param ip          登录 IP
 * @param loginAt     该会话首次登录时间（refresh 轮换不重置）
 * @param lastSeenAt  最近一次请求时间
 * @param current     是否是「当前正在发起请求的这个会话」
 */
@Schema(description = "在线设备（会话）")
public record SessionItem(

        @Schema(description = "会话 id")
        String sid,

        @Schema(description = "客户端持久设备标识（可能为空）")
        String deviceId,

        @Schema(description = "设备展示名")
        String deviceName,

        @Schema(description = "登录 IP")
        String ip,

        @Schema(description = "首次登录时间 yyyy-MM-dd HH:mm:ss")
        String loginAt,

        @Schema(description = "最近活跃时间 yyyy-MM-dd HH:mm:ss")
        String lastSeenAt,

        @Schema(description = "是否当前会话（当前会话不可在此下线，走退出登录）")
        boolean current) {
}
