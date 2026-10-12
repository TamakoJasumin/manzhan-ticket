package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.file.UploadResultVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.core.R;
import com.manzhan.common.error.BizException;
import com.manzhan.common.storage.FileGuard;
import com.manzhan.common.storage.FileStorage;
import com.manzhan.common.storage.ImageUrlResolver;
import com.manzhan.common.storage.StorageProperties;
import com.manzhan.domain.storage.service.FileObjectService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.io.PushbackInputStream;
import java.security.DigestInputStream;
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
 * <p><b>扩展名 + 大小 + 魔数三校验的原因</b>：只看扩展名可被改后缀绕过（如把 exe 改成 jpg）。
 * 魔数嗅探与流式指纹已下沉到 {@link FileGuard}，与管理端共用同一实现
 * （此前本类私有一份魔数常量、管理端一份都没有，能力已经漂移）。
 *
 * <p><b>★ 为什么改成「读头 + 回推 + 流式落盘」（2026-10-12）</b>
 * 原实现是 {@code byte[] content = file.getBytes()} —— 整个文件进堆内存，
 * 再用 {@code ByteArrayInputStream} 交给存储层。上传是本项目<b>唯一</b>由外部用户
 * 触发、且可由外部控制体积的重 IO 路径，10MB × 并发直接体现在堆上。
 * 现在改为「读 16 字节头判魔数 → 回推 → 包 DigestInputStream → 流式落盘」，
 * 堆占用恒为 16 字节，与文件大小无关。
 *
 * <p><b>sha256 作为内容指纹</b>：随响应返回、并登记进文件台账（表 {@code file_object}），
 * 使「同一份内容换名重传」可被识别。指纹与落盘共用<b>同一次读取</b>，
 * 不为算指纹再读一遍文件。
 *
 * <p><b>★ 关于「材料数量上限 5 被同一份文件刷满」</b>：本接口<b>不</b>做指纹去重、
 * 也不复用已有实体——跨用户复用会让 {@code signup_material.file_url} 指向他人
 * 首次上传的证件影像，与「谁提交了这份材料」的审计语义冲突。
 * 该问题改在业务层正面解决：{@code SignupSubmitService#validateMaterials}
 * 要求<b>同一次提交内的 fileUrl 互不相同</b>。
 */
@RestController
@RequestMapping("/api/files")
@Tag(name = "文件", description = "报名 / 通行证材料、头像、留言图片上传")
public class FileController {

    /** 扩展名白名单（与 {@code upload} 规格一致）。 */
    private static final Set<String> ALLOWED_EXT = FileGuard.IMAGE_AND_PDF_EXTENSIONS;

    private final FileStorage fileStorage;
    private final StorageProperties storageProperties;
    private final ImageUrlResolver imageUrlResolver;
    private final FileObjectService fileObjectService;

    public FileController(FileStorage fileStorage,
                          StorageProperties storageProperties,
                          ImageUrlResolver imageUrlResolver,
                          FileObjectService fileObjectService) {
        this.fileStorage = fileStorage;
        this.storageProperties = storageProperties;
        this.imageUrlResolver = imageUrlResolver;
        this.fileObjectService = fileObjectService;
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
        String ext = FileGuard.extensionOf(original);
        if (!ALLOWED_EXT.contains(ext)) {
            throw new BizException(40712, "仅支持 jpg/jpeg/png/pdf 格式");
        }
        long maxBytes = (long) storageProperties.getMaxSizeMb() * 1024 * 1024;
        if (file.getSize() > maxBytes) {
            throw new BizException(40712, "文件大小不得超过 " + storageProperties.getMaxSizeMb() + "MB");
        }

        // === 读头 → 判魔数 → 回推 → 边落盘边算指纹（全流程流式）===
        String dir = normalizeBizType(bizType);
        String fileUrl;
        String sha256;
        // 读头缓冲复用：一次请求只 new 一次 16 字节数组，不随文件大小增长。
        byte[] head = new byte[FileGuard.HEAD_BYTES];
        try (InputStream raw = file.getInputStream();
             PushbackInputStream in = FileGuard.pushback(raw)) {

            int read = FileGuard.readHead(in, head);
            if (!FileGuard.magicMatches(ext, head, read)) {
                // 扩展名与真实类型不符：典型是「改后缀绕过」
                throw new BizException(40712, "文件内容与扩展名不符，仅支持 jpg/jpeg/png/pdf");
            }
            // 回推：保证落盘内容与上传内容逐字节相同（漏了这步会丢掉文件开头）
            FileGuard.unreadHead(in, head, read);

            DigestInputStream digesting = FileGuard.digesting(in);
            fileUrl = fileStorage.store(digesting, dir, original, file.getContentType());
            // ★ 不变量：LocalFileStorage#store 走 Files.copy(InputStream, Path)，
            //   内部循环 read 直到 -1，因此 store 返回时摘要已覆盖全部字节。
            //   若将来落盘改成「只读一部分就返回」的路径，这里会静默只算到前缀，
            //   去重会误判不同文件为同一份 —— 改 store 时必须同步检查本行。
            sha256 = FileGuard.hexDigest(digesting.getMessageDigest());
        }

        // ★ 2026-10-10：这里返回的就是前端**落库**的值（UploadResultVo.fileUrl 语义），
        //   故必须在出口就转成可加载地址，不能把裸 objectKey 丢给前端。
        //   否则头像等公开图会以 'avatar/202610/u.jpg' 落进 user.avatar_url，
        //   而管理端与小程序的任何渲染端点都不认识这种形状 —— 表现为
        //   「上传成功、有文件、就是裂图」，且服务端日志全程无异常。
        //   非公开 bizType（signup/pass_apply）由 ImageUrlResolver 原样返回 objectKey：
        //   它们经签名 URL 端点下载，不靠图片列，这是刻意保留的（见该类 javadoc）。
        String objectUrl = imageUrlResolver.resolve(fileUrl);

        // 登记文件台账（V3 新增）。失败只记日志、不影响上传结果 —— 见 FileObjectService#register。
        // 上传人取当前登录用户：身份解析只在 Web 层做，领域层不读安全上下文（ARCHITECTURE §4）。
        fileObjectService.register(new FileObjectService.RegisterCommand(
                fileUrl, sha256, objectUrl, dir, original, file.getSize(), file.getContentType(),
                CSecurityUtils.currentUserId()));

        return R.ok(new UploadResultVo(objectUrl, original, file.getSize(),
                FileGuard.fileTypeOf(ext), file.getContentType(), sha256));
    }

    // ==================== 内部 ====================

    /**
     * 业务类型归一化。
     *
     * <p>缺省用 {@code common}：{@code FileStorage} 对 {@code bizType} 有
     * {@code [a-z0-9_-]} 白名单校验，<b>直接透传用户输入会因非法字符抛异常</b>；
     * 这里做白名单收敛，非法值一律落到 {@code common} 而不是报错 ——
     * 目录名分类错误不该让用户传不上去。
     *
     * <p>【⚠️ 安全注记】{@code common} 是<b>兜底目录</b>，而用户上传的证件照
     * 在 bizType 非法时也会落到这里；{@code ImagePolicy} 因此把 {@code common}
     * 明确排除出公开白名单（只有 avatar / cover / banner 可匿名读）。
     * 归一化逻辑与公开白名单是<b>成对</b>的，改一处必须同时改另一处。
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

    /** 允许的业务类型（供前端下拉与文档展示；实际校验见 {@link #normalizeBizType}）。 */
    public static List<String> supportedBizTypes() {
        return List.of("signup", "pass_apply", "avatar", "message");
    }
}
