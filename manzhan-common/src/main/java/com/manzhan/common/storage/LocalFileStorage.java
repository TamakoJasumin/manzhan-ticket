package com.manzhan.common.storage;

import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.common.util.TraceIdUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 本地磁盘存储实现（默认，{@code manzhan.storage.type=local} 或缺省时生效）。
 *
 * <p>目录布局：{@code {dir}/{bizType}/{yyyyMM}/{uuid}.{ext}}，
 * objectKey = {@code bizType/yyyyMM/uuid.ext}（相对键，跨环境可迁移）。
 *
 * <p>「签名 URL」：本地实现以 HMAC-SHA256(signKey, objectKey:expires) 近似对象存储的
 * 签名 URL 语义 —— 下载方在 URL 上携带 {@code expires + sign}，服务端重算比对即可验真，
 * 不依赖 Redis / 网络往返。常量时间比较防时序攻击。
 *
 * <p>注意：本类不校验文件大小（流式读取无法预知长度），大小 / 数量 / 扩展名白名单
 * 属于控制器层职责（上传入口统一校验后再调 {@link #store}）。
 */
public class LocalFileStorage implements FileStorage {

    /** bizType 白名单：小写字母 / 数字 / 下划线 / 连字符，防路径注入 */
    private static final Pattern BIZ_TYPE_PATTERN = Pattern.compile("[a-z0-9_-]{1,32}");

    /** 扩展名黑名单（其余扩展名交由各上传入口的白名单约束） */
    private static final Pattern UNSAFE_EXT_PATTERN = Pattern.compile("[^A-Za-z0-9]");

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyyMM");

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final StorageProperties properties;

    public LocalFileStorage(StorageProperties properties) {
        this.properties = properties;
    }

    @Override
    public String store(InputStream in, String bizType, String originalFilename, String contentType) {
        if (bizType == null || !BIZ_TYPE_PATTERN.matcher(bizType).matches()) {
            throw new BizException(CommonErrorCode.PARAM_ERROR, "非法的业务类型：" + bizType);
        }
        String ext = resolveExtension(originalFilename);
        try {
            Path root = root();
            Path dir = root.resolve(bizType).resolve(LocalDate.now().format(MONTH));
            Files.createDirectories(dir);
            String stored = UUID.randomUUID().toString().replace("-", "") + ext;
            Path target = dir.resolve(stored);
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            return root.relativize(target).toString().replace('\\', '/');
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            // 落盘失败统一 40006（契约 §3.1：文件上传失败，请重试）。
            // common 无法依赖 api-c 的 CExtraErrorCode，这里用等价的 int 构造（HTTP 200），
            // api-c 的 CExtraErrorCode.FILE_UPLOAD_FAILED 与之同码同文案。
            throw new BizException(40006, "文件上传失败，请重试");
        }
    }

    @Override
    public String storeAt(String objectKey, InputStream in, long length, String contentType) {
        if (objectKey == null || objectKey.isBlank()) {
            throw new BizException(CommonErrorCode.PARAM_ERROR, "非法的文件键");
        }
        try {
            Path target = resolveWithinRoot(objectKey);
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            return objectKey;
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BizException(40006, "文件上传失败，请重试");
        }
    }

    @Override
    public String presignedUrl(String objectKey, long ttlSeconds) {
        long expires = System.currentTimeMillis() / 1000 + Math.max(ttlSeconds, 1);
        String sign = sign(objectKey, expires);
        return properties.getUrlPrefix() + "/" + objectKey
                + "?expires=" + expires + "&sign=" + sign;
    }

    @Override
    public void delete(String objectKey) {
        try {
            Path path = resolveWithinRoot(objectKey);
            Files.deleteIfExists(path);
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BizException(40006, "文件删除失败，请重试");
        }
    }

    /**
     * 校验本地签名 URL 的令牌（下载入口调用）。
     *
     * @param objectKey 键
     * @param expires   URL 上的过期时间（epoch 秒）
     * @param sign      URL 上的签名
     * @return 签名有效且未过期返回 true
     */
    public boolean verifySignature(String objectKey, long expires, String sign) {
        if (sign == null || expires < System.currentTimeMillis() / 1000) {
            return false;
        }
        String expected = sign(objectKey, expires);
        return constantTimeEquals(expected, sign);
    }

    /**
     * 按 objectKey 读取文件内容。
     *
     * <p><b>复用 {@link #resolveWithinRoot} 的防穿越校验</b>：这是本类里唯一的
     * 「objectKey → 真实路径」入口，下载端点也走它，
     * 因此不存在「Web 层另写一份路径拼接」导致校验口径漂移的可能。
     *
     * @throws BizException 文件不存在或读失败（40006）
     */
    @Override
    public byte[] read(String objectKey) {
        Path path = resolveWithinRoot(objectKey);
        if (!Files.exists(path) || Files.isDirectory(path)) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        try {
            return Files.readAllBytes(path);
        } catch (Exception ex) {
            // 落盘权限 / IO 异常一律按 40006 报，不把底层异常细节泄给调用方
            throw new BizException(40006, "文件读取失败，请重试");
        }
    }

    // ==================== 内部工具 ====================

    /** 存储根目录（绝对 + 规范化，防目录穿越的统一基准）。 */
    private Path root() {
        try {
            Path root = Paths.get(properties.getDir()).toAbsolutePath().normalize();
            Files.createDirectories(root);
            return root;
        } catch (Exception ex) {
            throw new BizException(40006, "文件上传失败，请重试");
        }
    }

    /** 把 objectKey 解析到根目录内；越界（目录穿越）直接拒绝。 */
    private Path resolveWithinRoot(String objectKey) {
        Path root = root();
        Path path = root.resolve(objectKey).normalize();
        if (!path.startsWith(root)) {
            throw new BizException(CommonErrorCode.PARAM_ERROR);
        }
        return path;
    }

    /** 提取安全的扩展名（含点）；无扩展名或含非常规字符返回空串。 */
    private String resolveExtension(String originalFilename) {
        if (originalFilename == null || !originalFilename.contains(".")) {
            return "";
        }
        String ext = originalFilename.substring(originalFilename.lastIndexOf('.'));
        if (UNSAFE_EXT_PATTERN.matcher(ext.substring(1)).find()) {
            return "";
        }
        return ext.toLowerCase();
    }

    /** HMAC-SHA256(signKey, objectKey:expires) 的十六进制小写。 */
    private String sign(String objectKey, long expires) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(
                    properties.getSignKey().getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            byte[] digest = mac.doFinal((objectKey + ":" + expires).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new BizException(40006, "文件签名失败，请重试");
        }
    }

    /** 常量时间字符串比较，防时序攻击。 */
    private boolean constantTimeEquals(String a, String b) {
        return java.security.MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
