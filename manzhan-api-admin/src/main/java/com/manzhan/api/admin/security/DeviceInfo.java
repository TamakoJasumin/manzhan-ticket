package com.manzhan.api.admin.security;

import com.manzhan.api.admin.util.RequestUtils;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 发起请求的终端信息（登录时写进会话元数据，供「我的 · 设备会话」展示 / 远程下线定位）。
 *
 * <p><b>为什么 {@code deviceId} 由客户端生成</b>（MOBILE-APP-MVP §8.2）：
 * 服务端能从 UA 猜出的信息全都可以被随意伪造，而「踢设备」这类操作的依据必须是
 * 一个<b>跨请求稳定</b>的标识。安卓端用 EncryptedSharedPreferences 持久化一个 UUID，
 * 随每次请求以 {@code X-Device-Id} 上报；Web 端不强制上报（为空时设备列表显示「未知设备」）。
 *
 * <p>{@code appVersionCode} 只在安卓端上报（{@code X-App-Version-Code}），
 * 用于登录时的强制升级兜底（{@link com.manzhan.domain.admin.error.AdminErrorCode#APP_VERSION_UNSUPPORTED}）。
 * Web 端不带此头 → 不做任何版本判断，PC 登录行为完全不变。
 *
 * @param deviceId       客户端持久化的设备标识（可空）
 * @param deviceName     设备展示名（如 {@code Xiaomi 14 · Android 15}，可空）
 * @param appVersionCode 客户端版本号（仅安卓上报，可空）
 */
public record DeviceInfo(String deviceId, String deviceName, Integer appVersionCode) {

    /** 设备标识 / 名称的入库长度上限（Redis Hash，仅作防脏数据用） */
    public static final int MAX_LEN = 64;

    /** 无任何终端信息（Web 端 / 老客户端） */
    public static final DeviceInfo EMPTY = new DeviceInfo(null, null, null);

    /** 从请求头组装；缺失的字段为 {@code null}。 */
    public static DeviceInfo of(HttpServletRequest request) {
        return new DeviceInfo(
                RequestUtils.deviceId(request),
                RequestUtils.deviceName(request),
                RequestUtils.appVersionCode(request));
    }
}
