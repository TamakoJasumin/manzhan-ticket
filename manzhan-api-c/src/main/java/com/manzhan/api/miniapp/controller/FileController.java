package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.file.UploadResultVo;
import com.manzhan.common.core.R;
import com.manzhan.common.error.BizException;
import com.manzhan.common.storage.FileStorage;
import com.manzhan.common.storage.ImageUrlResolver;
import com.manzhan.common.storage.StorageProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 文件上传接口（契约 §5.12 API-C-043，需登录）。
 *
 * <p><b>规格校验在入口做（BR-SIG-005）</b>：单文件 ≤ {@code upload.max_size_mb}（默认 10MB）、
 * 扩展名白名单 {@code jpg/jpeg/png/pdf}、单次数量上限由前端控制。
 * <b>之所以不依赖 {@code FileStorage} 的实现</b>：存储实现只管「存哪」，
 * 不该管「能存什么」——那是接口层的准入责任。
 *
 * <p><b>扩展名 + 大小双校验的原因</b>：只看扩展名可被改后缀绕过（如把 exe 改成 jpg）；
 * 真实类型校验需要读魔数，而本类<b>把原始字节流交给 {@link FileStorage} 后就没了</b>，
 * 故此处<b>在落盘前</b>用流首字节做一次魔数嗅探（PNG/JPEG/PDF 三个特征明确）。
 *
 * <p><b>sha256 作为幂等去重键</b>：用户换文件名重传同一张图可被识别，
 * 避免「材料数量上限 5」被同一份文件刷满。
 */
@RestController
@RequestMapping("/api/files")
@Tag(name = "文件", description = "报名 / 通行证材料、头像、留言图片上传")
public class FileController {

    /** 扩展名白名单（与 {@code upload} 规格一致）。 */
    private static final Set<String> ALLOWED_EXT = Set.of("jpg", "jpeg", "png", "pdf");

    /** PNG 魔数（8 字节签名）。 */
    private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    /** PDF 魔数（{@code %PDF-}）。 */
    private static final byte[] PDF_MAGIC = {'%', 'P', 'D', 'F', '-'};

    /** JPEG 魔数（前 3 字节 {@code FF D8 FF}）。 */
    private static final byte[] JPEG_MAGIC = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

    private final FileStorage fileStorage;
    private final StorageProperties storageProperties;
    private final ImageUrlResolver imageUrlResolver;

    public FileController(FileStorage fileStorage,
                          StorageProperties storageProperties,
                          ImageUrlResolver imageUrlResolver) {
        this.fileStorage = fileStorage;
        this.storageProperties = storageProperties;
        this.imageUrlResolver = imageUrlResolver;
    }

    /**
     * API-C-043：上传文件（multipart/form-data）。
     *
     * @param file         文件二进制（必填）
     * @param bizType      业务类型（SIGNUP / PASS_APPLY / AVATAR / MESSAGE）
     * @param materialType 材料类型（bizType = SIGNUP 时）
     * @return 落库用地址 + 文件元信息（含 sha256 幂等键）
     */
    @PostMapping("/upload")
    @Operation(summary = "文件上传",
            description = "jpg/jpeg/png/pdf；≤10MB；返回 fileUrl（objectKey，落库用）与 sha256；"
                    + "材料预览请走管理端签名 URL 接口")
    public R<UploadResultVo> upload(@RequestParam("file") MultipartFile file,
                                    @RequestParam(required = false) String bizType,
                                    @RequestParam(required = false) String materialType)
            throws Exception {
        if (file == null || file.isEmpty()) {
            throw new BizException(40002, "请选择文件");
        }
        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String ext = extensionOf(original);
        if (!ALLOWED_EXT.contains(ext)) {
            throw new BizException(40712, "仅支持 jpg/jpeg/png/pdf 格式");
        }
        long maxBytes = (long) storageProperties.getMaxSizeMb() * 1024 * 1024;
        if (file.getSize() > maxBytes) {
            throw new BizException(40712, "文件大小不得超过 " + storageProperties.getMaxSizeMb() + "MB");
        }

        byte[] content = file.getBytes();
        if (!magicMatches(ext, content)) {
            // 扩展名与真实类型不符：典型是「改后缀绕过」
            throw new BizException(40712, "文件内容与扩展名不符，仅支持 jpg/jpeg/png/pdf");
        }

        String dir = normalizeBizType(bizType);
        String fileUrl;
        try (InputStream in = new java.io.ByteArrayInputStream(content)) {
            fileUrl = fileStorage.store(in, dir, original, file.getContentType());
        }

        // ★ 2026-10-10：这里返回的就是前端**落库**的值（UploadResultVo.fileUrl 语义），
        //   故必须在出口就转成可加载地址，不能把裸 objectKey 丢给前端。
        //   否则头像等公开图会以 'avatar/202610/u.jpg' 落进 user.avatar_url，
        //   而管理端与小程序的任何渲染端点都不认识这种形状 —— 表现为
        //   「上传成功、有文件、就是裂图」，且服务端日志全程无异常。
        //   非公开 bizType（signup/pass_apply）由 ImageUrlResolver 原样返回 objectKey：
        //   它们经签名 URL 端点下载，不靠图片列，这是刻意保留的（见该类 javadoc）。
        return R.ok(new UploadResultVo(imageUrlResolver.resolve(fileUrl), original, file.getSize(),
                fileTypeOf(ext), file.getContentType(), sha256Hex(content)));
    }

    // ==================== 内部 ====================

    /** 取小写扩展名（无扩展名返回空串）。 */
    private static String extensionOf(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        // 只取最后一段，防止 "a.jpg.exe" 这类双扩展名取错
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * 业务类型归一化。
     *
     * <p>缺省用 {@code common}：{@code FileStorage} 对 {@code bizType} 有
     * {@code [a-z0-9_-]} 白名单校验，<b>直接透传用户输入会因非法字符抛异常</b>；
     * 这里做白名单收敛，非法值一律落到 {@code common} 而不是报错 ——
     * 目录名分类错误不该让用户传不上去。
     */
    private String normalizeBizType(String bizType) {
        if (bizType == null || bizType.isBlank()) {
            return "common";
        }
        String value = bizType.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        return switch (value) {
            case "signup", "pass_apply", "avatar", "message" -> value;
            default -> "common";
        };
    }

    /** 魔数嗅探：扩展名与真实字节是否一致。 */
    private static boolean magicMatches(String ext, byte[] content) {
        if (content == null || content.length < 4) {
            return false;
        }
        return switch (ext) {
            case "png" -> startsWith(content, PNG_MAGIC);
            case "pdf" -> startsWith(content, PDF_MAGIC);
            case "jpg", "jpeg" -> startsWith(content, JPEG_MAGIC);
            default -> false;
        };
    }

    private static boolean startsWith(byte[] content, byte[] magic) {
        if (content.length < magic.length) {
            return false;
        }
        for (int i = 0; i < magic.length; i++) {
            if (content[i] != magic[i]) {
                return false;
            }
        }
        return true;
    }

    /** 文件类型分类（契约 {@code fileType}）。 */
    private static String fileTypeOf(String ext) {
        return switch (ext) {
            case "jpg", "jpeg", "png" -> "IMAGE";
            case "pdf" -> "PDF";
            default -> "OTHER";
        };
    }

    /** 内容 SHA-256（小写 hex）—— 幂等去重键。 */
    private static String sha256Hex(byte[] content) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(content));
        } catch (Exception ex) {
            throw new BizException(40006, "文件校验失败，请重试");
        }
    }

    /** 允许的业务类型（供前端下拉与文档展示；实际校验见 {@link #normalizeBizType}）。 */
    public static List<String> supportedBizTypes() {
        return List.of("signup", "pass_apply", "avatar", "message");
    }
}
