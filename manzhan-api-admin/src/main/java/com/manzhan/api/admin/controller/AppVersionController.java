package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.config.AppReleaseProperties;
import com.manzhan.api.admin.dto.app.AppVersionVo;
import com.manzhan.common.core.R;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 安卓值班台分发（APP-01，API 契约见 docs/MOBILE-APP-MVP.md §8.3）。
 *
 * <p><b>★ 本端点必须在 Security 白名单里</b>（{@code /api/admin/app/version}）：
 * 强制升级要在<b>登录之前</b>生效。若它需要登录态，旧版本客户端会先撞一个
 * 跑不通的登录页 —— 用户看到的不是「请升级」，而是「账号或密码错误」，
 * 现场只会当成密码问题反复重试。
 *
 * <p><b>权限：放行（匿名可读）</b>。返回内容只有版本号与下载地址，
 * 不含任何业务数据；这种「公开版本元数据」是应用商店的标准做法。
 *
 * <p><b>为什么平台参数照收但只服务安卓</b>：iOS 不上架、H5 走浏览器刷新，
 * 服务端只需回答安卓。收 {@code platform} 是为了将来扩展时不改路径形状，
 * 非法值按安卓处理（缺省即安卓），不做校验拦截 —— 版本检查接口拒答
 * 只会让客户端卡在启动页。
 */
@RestController
@RequestMapping("/api/admin/app")
@Tag(name = "安卓值班台", description = "版本检查（放行）；安装包侧载分发")
public class AppVersionController {

    /** 唯一支持的平台（另两个端不需要这条链路） */
    private static final String PLATFORM_ANDROID = "ANDROID";

    private final AppReleaseProperties properties;

    public AppVersionController(AppReleaseProperties properties) {
        this.properties = properties;
    }

    /**
     * APP-01 版本检查（放行）。
     *
     * <p>{@code forceUpdate} 由服务端算好返回，不由客户端二次判断 ——
     * 两处各算一遍必然出现「服务端说必须升、客户端算出不用升」的偏差。
     *
     * @param platform    客户端平台（缺省 ANDROID；目前只有安卓会调）
     * @param versionCode 客户端当前 versionCode；缺省视为「未知」，此时 forceUpdate=false，
     *                    客户端自行与 {@code minSupportedVersionCode} 比对
     */
    @GetMapping("/version")
    @Operation(summary = "APP 版本检查",
            description = "放行接口，登录前调用；forceUpdate 由服务端按上报版本判定")
    public R<AppVersionVo> version(
            @RequestParam(required = false, defaultValue = PLATFORM_ANDROID) String platform,
            @RequestParam(required = false) Integer versionCode) {
        int min = properties.getMinSupportedVersionCode();
        boolean forceUpdate = versionCode != null && versionCode < min;
        return R.ok(new AppVersionVo(
                properties.getLatestVersionCode(),
                properties.getLatestVersionName(),
                min,
                properties.getDownloadUrl(),
                properties.getReleaseNotes(),
                forceUpdate));
    }
}
