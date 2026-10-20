package com.manzhan.api.admin.dto.app;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * APP-01 版本检查响应（放行接口，登录前调用）。
 *
 * <p>响应体<b>不含任何身份信息</b>，因此可以在登录前安全返回 ——
 * 这正是「强制升级必须先于登录生效」的前提：旧版本客户端连登录页都还没看到，
 * 就不能让它先撞一个跑不通的登录流程。
 *
 * @param latestVersionCode       最新版本号（Android versionCode）
 * @param latestVersionName       最新版本名
 * @param minSupportedVersionCode 最低支持版本号；客户端 {@code versionCode < 该值} 时必须拦截
 * @param downloadUrl             安装包下载地址
 * @param releaseNotes            更新说明
 * @param forceUpdate             本次是否强制升级（由服务端按上报版本判定后直接给结论，
 *                                客户端不必自己再比一次）
 */
@Schema(description = "APP 版本检查响应")
public record AppVersionVo(

        @Schema(description = "最新版本号（Android versionCode）")
        int latestVersionCode,

        @Schema(description = "最新版本名，如 1.3.0")
        String latestVersionName,

        @Schema(description = "最低支持版本号；低于此值必须强制升级")
        int minSupportedVersionCode,

        @Schema(description = "APK 下载地址（绝对 URL 或站内路径）")
        String downloadUrl,

        @Schema(description = "更新说明")
        String releaseNotes,

        @Schema(description = "是否强制升级（versionCode < minSupportedVersionCode）")
        boolean forceUpdate) {
}
