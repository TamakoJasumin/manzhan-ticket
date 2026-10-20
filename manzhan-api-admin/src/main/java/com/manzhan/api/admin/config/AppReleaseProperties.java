package com.manzhan.api.admin.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 安卓值班台分发配置（{@code manzhan.app.android.*}，APP-01）。
 *
 * <p><b>为什么放配置而不是库表</b>：本批红线是「零建表、不改表结构」，
 * 而版本号是<b>发布动作的一部分</b>（每次发版才会变），不是业务数据 ——
 * 放配置与「发版 = 出包 + 改配置」的节奏一致，也避免为三个整数和一段文案建表。
 * 若日后要做运营可自助改版本文案，可整体迁到 {@code cms_config}（JSON）而不改端点契约。
 *
 * <p><b>默认值刻意「不拦任何人」</b>：{@code minSupportedVersionCode = 1} 意味着
 * 只要客户端上报了任何版本号都不会被挡；只有运维显式调高才会生效。
 * 排查线上问题时若把默认值写成一个大数，等于一发版就把所有人锁在门外。
 *
 * <p><b>安装包放哪</b>（2026-10-20 起两种都行）：
 * <ol>
 *   <li><b>站内</b> {@code /api/public/file/app/{文件名}.apk} —— 两个应用都注册了这个端点
 *       （换域名 / 换端口都不会 404），文件放到 {@code manzhan.storage.dir} 的 {@code app/} 子目录。
 *       放行范围被 {@code ImagePolicy.APP_PACKAGE_PATTERN} 钉死在「app/ 下一层 + .apk」；</li>
 *   <li><b>站外</b>任意绝对 URL（对象存储 / CDN / Nginx 静态目录）—— 大文件与多环境分发更省事。</li>
 * </ol>
 * 上线前必须指向<b>真实可下载</b>地址；默认值只是占位。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "manzhan.app.android")
public class AppReleaseProperties {

    /** 最新版本号（Android versionCode，整数自增） */
    private int latestVersionCode = 1;

    /** 最新版本名（给人看的，如 1.0.0） */
    private String latestVersionName = "1.0.0";

    /** 服务端最低支持版本号：低于它的客户端必须升级（0 或 1 = 不限制） */
    private int minSupportedVersionCode = 1;

    /** 安装包下载地址（建议绝对 URL；走 /api/public/file/** 需先解决 apk 准入问题） */
    private String downloadUrl = "/api/public/file/app/manzhan-ops-1.0.0.apk";

    /** 更新说明（纯文本，客户端原样展示，建议 ≤200 字） */
    private String releaseNotes = "";
}
