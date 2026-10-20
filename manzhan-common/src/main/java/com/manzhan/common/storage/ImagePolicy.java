package com.manzhan.common.storage;

import com.manzhan.common.error.BizException;
import org.springframework.http.MediaType;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 图片业务类型的判定口径（供 {@link ImageUrlResolver} 与 {@link PublicFileController} 共用）。
 *
 * <p><b>为什么单独成一个类而不是塞进 {@code ImageUrlResolver}</b>：
 * 「生成地址」与「放行地址」是两处必须始终一致的判定。一旦各写一份，
 * 就会出现「{@code ImageUrlResolver} 认为 banner 可公开、下载端点却按未知类型拒绝」
 * 这类只在特定 bizType 上暴露、且失败发生在浏览器里的偏差。
 * 抽到一处后，两边引用同一个方法，编译期就能保证不会漂移。
 */
public final class ImagePolicy {

    /**
     * 可匿名访问的图片业务类型。
     *
     * <p><b>刻意只放三类</b>：头像、活动封面、Banner —— 它们本就展示在公开列表页上。
     *
     * <p><b>刻意排除 {@code common}</b>：{@code FileController#normalizeBizType} 会把
     * 非法 bizType 一律收敛到 {@code common}，所以该目录里<b>可能混着用户上传的证件照</b>。
     * 把它当公开目录等于开了个「知道路径就能匿名读别人身份证」的洞。
     *
     * <p>敏感类型（signup 身份证件、pass_apply 通行证材料）的正确访问路径是
     * {@code LocalFileController} 下发的短时效签名 URL，<b>不是</b>把地址写进图片列。
     */
    public static final java.util.Set<String> PUBLIC_BIZ_TYPES = java.util.Set.of("avatar", "cover", "banner");

    /** 公开图片的扩展名白名单（与 SecurityConfig 的匿名白名单同口径）。 */
    public static final java.util.Set<String> PUBLIC_IMAGE_EXTENSIONS =
            java.util.Set.of("jpg", "jpeg", "png", "gif", "webp");

    /** objectKey 形状：{@code bizType/yyyyMM/文件名}，恰好三段。 */
    private static final Pattern OBJECT_KEY_PATTERN =
            Pattern.compile("[a-z0-9_-]{1,32}/\\d{6}/[A-Za-z0-9._-]{1,128}");

    /**
     * 管理端自上传产物的形状：{@code yyyyMM/文件名}，恰好两段。
     *
     * <p>{@code CommonController#upload} 直接落 {@code uploads/{yyyyMM}/}，
     * 不经 {@link FileStorage}，故没有 bizType 段。
     */
    private static final Pattern ADMIN_OBJECT_KEY_PATTERN =
            Pattern.compile("\\d{6}/[A-Za-z0-9._-]{1,128}");

    /** 年月段（第二段）必须形如 202610。 */
    private static final Pattern MONTH_PATTERN = Pattern.compile("\\d{6}");

    /**
     * 安装包形状：{@code app/文件名.apk}，**恰好两段且固定落在 app/ 下**。
     *
     * <p><b>为什么安装包也要走公开端点</b>：安卓值班台不上架、侧载分发，
     * 客户端要能在**登录之前**拿到升级包 —— 而 {@code downloadUrl} 必须与端口无关
     * （{@code /api/admin/common/download/**} 只有 api-admin 有，小程序/换域名即 404），
     * 所以只能在 {@code /api/public/file/**} 多开这一种形状。
     *
     * <p><b>为什么必须收得这么死</b>：本端点免鉴权。若允许 {@code **}{@code /*.apk}，
     * 任何目录（含 {@code signup/}、{@code pass_apply/}）下的文件都能被改名下载；
     * 而 apk 本身是公开分发的产物，把范围钉死在 {@code app/} 且强制 {@code .apk} 后缀，
     * 等于「除了我们自己放进 app/ 的安装包，什么都出不去」。
     * 文件名限制 80 字符、不含路径分隔符（正则里没有 {@code /}），天然堵住目录穿越。
     */
    private static final Pattern APP_PACKAGE_PATTERN =
            Pattern.compile("app/[A-Za-z0-9][A-Za-z0-9._-]{0,79}\\.apk");

    private ImagePolicy() {
    }

    /**
     * 某业务目录是否允许匿名读取。
     *
     * @param bizType 业务目录名
     * @return 在公开白名单内返回 true
     */
    public static boolean isPublicBizType(String bizType) {
        return bizType != null && PUBLIC_BIZ_TYPES.contains(bizType);
    }

    /**
     * objectKey 整体形状是否合法（三段 + 6 位年月 + 合法文件名）。
     *
     * @param objectKey 相对键
     * @return 形状合法返回 true
     */
    public static boolean isWellFormedObjectKey(String objectKey) {
        if (objectKey == null || !OBJECT_KEY_PATTERN.matcher(objectKey).matches()) {
            return false;
        }
        String[] parts = objectKey.split("/");
        return MONTH_PATTERN.matcher(parts[1]).matches();
    }

    /**
     * 是否为「公开图片」的相对键（两种上传形状之一）。
     *
     * <p><b>两种形状都需要支持</b>，否则库里的图片列仍会出现「一端能看、一端裂图」：
     * <ul>
     *   <li><b>三段</b> {@code bizType/yyyyMM/name} —— C 端 {@code FileStorage} 产物，
     *       bizType 必须在公开白名单内；</li>
     *   <li><b>两段</b> {@code yyyyMM/name} —— 管理端 {@code CommonController#upload} 产物，
     *       无 bizType；这批文件<b>本来就是匿名可读的</b>
     *       （{@code /api/admin/common/download/*.jpg} 早已在 SecurityConfig 白名单里），
     *       故此处放行<b>不扩大</b>匿名可读的文件集合，只是让它多一个与端口无关的入口。</li>
     * </ul>
     *
     * @param objectKey 相对键
     * @return 允许匿名读取返回 true
     */
    public static boolean isPublicImage(String objectKey) {
        return isAdminUploadImage(objectKey) || isFileStorageImage(objectKey);
    }

    /**
     * C 端 {@code FileStorage} 产物（三段）且 bizType 公开、扩展名是图片。
     *
     * @param objectKey 相对键
     * @return 允许匿名读取返回 true
     */
    public static boolean isFileStorageImage(String objectKey) {
        if (!isWellFormedObjectKey(objectKey)) {
            return false;
        }
        String bizType = objectKey.substring(0, objectKey.indexOf('/'));
        return isPublicBizType(bizType) && hasImageExtension(objectKey);
    }

    /**
     * 管理端 {@code CommonController#upload} 产物（两段）且扩展名是图片。
     *
     * @param objectKey 相对键
     * @return 允许匿名读取返回 true
     */
    public static boolean isAdminUploadImage(String objectKey) {
        if (objectKey == null || !ADMIN_OBJECT_KEY_PATTERN.matcher(objectKey).matches()) {
            return false;
        }
        return hasImageExtension(objectKey);
    }

    /**
     * {@code /api/public/file/**} 允许匿名读取的资源（公开图片 <b>或</b> 安卓安装包）。
     *
     * <p>两者都是「本就该被匿名下载」的东西：图片展示在公开列表页，
     * 安装包是侧载分发的产物。敏感材料（身份证件 / 通行证材料）永远不在此列，
     * 只能经 {@code LocalFileController} 的短时效签名 URL 读取。
     *
     * @param objectKey 相对键
     * @return 允许匿名读取返回 true
     */
    public static boolean isPublicAsset(String objectKey) {
        return isPublicImage(objectKey) || isAppPackage(objectKey);
    }

    /**
     * 是否为安卓安装包（{@code app/文件名.apk}）。
     *
     * @param objectKey 相对键
     * @return 形状匹配返回 true
     */
    public static boolean isAppPackage(String objectKey) {
        return objectKey != null && APP_PACKAGE_PATTERN.matcher(objectKey).matches();
    }

    /**
     * 读取公开资源（图片或安装包）内容；任何不满足准入条件的情形都按「不存在」处理。
     *
     * <p>与 {@link #readPublicImage} 的区别只有准入判定：两者都交给同一个
     * {@link FileStorage#read} 读盘，不存在第二条读取路径。
     *
     * @param fileStorage 存储实现
     * @param objectKey   相对键
     * @return 文件字节
     * @throws BizException 不满足准入条件 / 文件不存在 / 读失败时抛 NOT_FOUND
     */
    public static byte[] readPublicAsset(FileStorage fileStorage, String objectKey) {
        if (!isPublicAsset(objectKey)) {
            throw new BizException(com.manzhan.common.error.CommonErrorCode.NOT_FOUND);
        }
        return readOrNotFound(fileStorage, objectKey);
    }

    /** 扩展名是否在图片白名单内。 */
    private static boolean hasImageExtension(String objectKey) {
        int lastDot = objectKey.lastIndexOf('.');
        if (lastDot < 0) {
            return false;
        }
        String ext = objectKey.substring(lastDot + 1).toLowerCase(Locale.ROOT);
        return PUBLIC_IMAGE_EXTENSIONS.contains(ext);
    }

    /**
     * 按扩展名推断 Content-Type；未知类型一律 {@code application/octet-stream}（不猜、不执行）。
     *
     * @param objectKey 文件名或相对键
     * @return 对应的 MediaType
     */
    public static MediaType mediaTypeOf(String objectKey) {
        String name = objectKey == null ? "" : objectKey.toLowerCase(Locale.ROOT);
        if (name.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) {
            return MediaType.IMAGE_JPEG;
        }
        if (name.endsWith(".gif")) {
            return MediaType.IMAGE_GIF;
        }
        if (name.endsWith(".webp")) {
            return MediaType.parseMediaType("image/webp");
        }
        if (name.endsWith(".apk")) {
            // 安卓安装包（app/ 目录下的侧载分发产物，见 APP_PACKAGE_PATTERN）。
            // 用官方 media type 而不是 octet-stream：部分浏览器/下载器据此决定「安装」还是「存文件」
            return MediaType.parseMediaType("application/vnd.android.package-archive");
        }
        if (name.endsWith(".pdf")) {
            return MediaType.APPLICATION_PDF;
        }
        if (name.endsWith(".txt")) {
            return MediaType.TEXT_PLAIN;
        }
        if (name.endsWith(".csv")) {
            return MediaType.parseMediaType("text/csv");
        }
        return MediaType.APPLICATION_OCTET_STREAM;
    }

    /**
     * 读取公开图片内容；任何不满足准入条件的情形都按「不存在」处理。
     *
     * @param fileStorage 存储实现
     * @param objectKey   相对键
     * @return 文件字节
     * @throws BizException 不满足准入条件 / 文件不存在 / 读失败时抛 NOT_FOUND
     */
    public static byte[] readPublicImage(FileStorage fileStorage, String objectKey) {
        if (!isPublicImage(objectKey)) {
            throw new BizException(com.manzhan.common.error.CommonErrorCode.NOT_FOUND);
        }
        return readOrNotFound(fileStorage, objectKey);
    }

    /** 唯一的读盘出口：准入判定各自负责，读取与「读不到一律 404」只写一遍。 */
    private static byte[] readOrNotFound(FileStorage fileStorage, String objectKey) {
        try {
            return fileStorage.read(objectKey);
        } catch (RuntimeException ex) {
            throw new BizException(com.manzhan.common.error.CommonErrorCode.NOT_FOUND);
        }
    }
}