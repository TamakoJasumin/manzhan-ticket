package com.manzhan.common.storage;

import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.qcloud.cos.COSClient;
import com.qcloud.cos.ClientConfig;
import com.qcloud.cos.auth.BasicCOSCredentials;
import com.qcloud.cos.auth.BasicSessionCredentials;
import com.qcloud.cos.auth.COSCredentials;
import com.qcloud.cos.http.HttpMethodName;
import com.qcloud.cos.model.COSObject;
import com.qcloud.cos.model.GeneratePresignedUrlRequest;
import com.qcloud.cos.model.ObjectMetadata;
import com.qcloud.cos.model.PutObjectRequest;
import com.qcloud.cos.region.Region;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 腾讯云 COS 存储实现（{@code manzhan.storage.type=cos}）。
 *
 * <p>对象布局与本地实现一致：{@code {bizType}/{yyyyMM}/{uuid}.{ext}}，
 * 库里仍然只存 objectKey，读取统一走 {@code /api/public/file/**} 或 COS 预签名 URL。
 */
public class CosFileStorage implements FileStorage {

    private static final Pattern BIZ_TYPE_PATTERN = Pattern.compile("[a-z0-9_-]{1,32}");
    private static final Pattern UNSAFE_EXT_PATTERN = Pattern.compile("[^A-Za-z0-9]");
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyyMM");

    private final StorageProperties properties;
    private final COSClient client;

    public CosFileStorage(StorageProperties properties) {
        this.properties = properties;
        StorageProperties.Cos cos = properties.getCos();
        if (cos == null || isBlank(cos.getBucket()) || isBlank(cos.getSecretId()) || isBlank(cos.getSecretKey())) {
            throw new IllegalStateException("storage.type=cos 但缺少 COS bucket/secretId/secretKey 配置");
        }
        COSCredentials credentials = isBlank(cos.getSessionToken())
                ? new BasicCOSCredentials(cos.getSecretId(), cos.getSecretKey())
                : new BasicSessionCredentials(cos.getSecretId(), cos.getSecretKey(), cos.getSessionToken());
        this.client = new COSClient(credentials, new ClientConfig(new Region(cos.getRegion())));
    }

    @Override
    public String store(InputStream in, String bizType, String originalFilename, String contentType) {
        if (bizType == null || !BIZ_TYPE_PATTERN.matcher(bizType).matches()) {
            throw new BizException(CommonErrorCode.PARAM_ERROR, "非法的业务类型：" + bizType);
        }
        String ext = resolveExtension(originalFilename);
        String key = bizType + "/" + LocalDate.now().format(MONTH) + "/"
                + UUID.randomUUID().toString().replace("-", "") + ext;
        try {
            ObjectMetadata meta = new ObjectMetadata();
            if (contentType != null && !contentType.isBlank()) {
                meta.setContentType(contentType);
            }
            client.putObject(new PutObjectRequest(properties.getCos().getBucket(), key, in, meta));
            return key;
        } catch (Exception ex) {
            throw new BizException(40006, "文件上传失败，请重试");
        }
    }

    @Override
    public String storeAt(String objectKey, InputStream in, long length, String contentType) {
        if (objectKey == null || objectKey.isBlank() || objectKey.startsWith("/") || objectKey.contains("..")) {
            throw new BizException(CommonErrorCode.PARAM_ERROR, "非法的文件键");
        }
        try {
            ObjectMetadata meta = new ObjectMetadata();
            // COS 的 PUT 必须带 Content-Length，长度由上传入口（MultipartFile#getSize）给出
            meta.setContentLength(length);
            if (contentType != null && !contentType.isBlank()) {
                meta.setContentType(contentType);
            }
            client.putObject(new PutObjectRequest(properties.getCos().getBucket(), objectKey, in, meta));
            return objectKey;
        } catch (Exception ex) {
            throw new BizException(40006, "文件上传失败，请重试");
        }
    }

    @Override
    public String presignedUrl(String objectKey, long ttlSeconds) {
        GeneratePresignedUrlRequest request = new GeneratePresignedUrlRequest(
                properties.getCos().getBucket(), objectKey, HttpMethodName.GET);
        request.setExpiration(new Date(System.currentTimeMillis() + Math.max(ttlSeconds, 1) * 1000));
        return client.generatePresignedUrl(request).toString();
    }

    @Override
    public void delete(String objectKey) {
        try {
            client.deleteObject(properties.getCos().getBucket(), objectKey);
        } catch (Exception ex) {
            throw new BizException(40006, "文件删除失败，请重试");
        }
    }

    @Override
    public byte[] read(String objectKey) {
        try (COSObject object = client.getObject(properties.getCos().getBucket(), objectKey);
             InputStream in = object.getObjectContent()) {
            return in.readAllBytes();
        } catch (Exception ex) {
            throw new BizException(40006, "文件读取失败，请重试");
        }
    }

    private static String resolveExtension(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        String ext = filename.substring(dot + 1);
        if (ext.length() > 8 || UNSAFE_EXT_PATTERN.matcher(ext).find()) {
            return "";
        }
        return "." + ext.toLowerCase();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
