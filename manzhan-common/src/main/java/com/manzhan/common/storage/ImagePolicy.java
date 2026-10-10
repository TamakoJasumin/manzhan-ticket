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
        try {
            return fileStorage.read(objectKey);
        } catch (RuntimeException ex) {
            throw new BizException(com.manzhan.common.error.CommonErrorCode.NOT_FOUND);
        }
    }
}