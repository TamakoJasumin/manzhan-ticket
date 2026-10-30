package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.common.storage.FileGuard;
import com.manzhan.common.storage.FileStorage;
import com.manzhan.common.storage.ImagePolicy;
import com.manzhan.common.storage.StorageProperties;
import com.manzhan.domain.admin.entity.ExportTask;
import com.manzhan.domain.admin.model.AdminTodoBadge;
import com.manzhan.domain.admin.service.AdminTodoService;
import com.manzhan.domain.admin.service.ExportTaskService;
import com.manzhan.domain.storage.service.FileObjectService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.io.PushbackInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.DigestInputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 通用支撑接口（契约 §4.15 COM-01 ~ COM-03）。
 *
 * <p>共 4 个端点：COM-01 {@code POST /upload}、文件下载 {@code GET /download/{month}/{name}}、
 * COM-02 {@code GET /messages}、COM-03 {@code GET /export-tasks}。
 *
 * <p><b>鉴权</b>：契约对 COM-02/03 的约定是「仅需登录」（管理端顶部栏人人可见、人人可用），
 * 因此这两个接口<b>不挂</b> {@code @PreAuthorize} 的细粒度权限点 ——
 * 是否需要登录由全局安全配置统一保证（白名单只有 captcha 与 login）。
 *
 * <p><b>存储</b>：统一走 {@code manzhan.storage.dir}（默认 {workdir}/uploads）。
 * <b>2026-10-10 修正</b>：此前本类用自己的 {@code manzhan.biz.upload.dir}，
 * C 端 {@code FileStorage} 用的是 {@code manzhan.storage.dir} —— 两个键默认同名同值，
 * 但各自相对<b>各自进程的工作目录</b>解析。IDE 分别启动两个模块时工作目录不同，
 * 于是 C 端写进去的文件管理端根本读不到，表现为「C 端传图成功、管理端永远裂图」。
 * 现统一到 {@code StorageProperties#getDir()} 这一个旋钮，物理上不再可能分叉。
 * <b>白名单</b>：jpg/jpeg/png/pdf；富文本图片额外 gif/webp。<b>大小</b> ≤ 10MB。
 * <b>2026-10-12 补齐魔数校验</b>：白名单此前只按扩展名判，「把 exe 改名成 .png 即可上传」，
 * 而产物经 {@code /api/public/file/**} 是匿名可读的。现与 C 端共用
 * {@link FileGuard} 的魔数表（gif/webp 的魔数一并补上）。
 * <b>下载</b>：/common/download/** 默认需登录鉴权；<b>图片扩展名</b>（jpg/jpeg/png/gif/webp）
 * 在 Security 白名单内可匿名访问 —— 浏览器的 {@code <img>} 不会携带 Authorization 头，
 * 头像/封面若要求鉴权则必然 401 显示为破图。pdf 与导出文件仍要求登录。
 */
@RestController
@RequestMapping("/api/admin/common")
@Tag(name = "通用支撑", description = "文件上传、文件下载（鉴权）、站内待办角标、导出任务中心")
public class CommonController {

    private static final Set<String> ALLOWED_EXT = FileGuard.ADMIN_IMAGE_EXTENSIONS;

    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * 存储根目录：<b>与 C 端 {@code FileStorage} 共用同一份配置</b>。
     *
     * <p>刻意不再声明 {@code manzhan.biz.upload.dir}：双键同名同值却各自相对本进程工作目录解析，
     * 是「C 端传图、管理端裂图」最隐蔽的一种成因（目录分叉，且只在跨进程时才暴露）。
     * 单键单来源后这类分叉不再可能发生。
     */
    private final StorageProperties storageProperties;

    /**
     * 上传落盘统一走存储抽象（local 写磁盘 / cos 写对象存储）。
     *
     * <p>此前本类直接 {@code Files.copy} 到 {@code manzhan.storage.dir}：本地部署没问题，
     * 但云托管这类无持久盘环境切 COS 后，文件会写进容器临时盘，而读取端点从 COS 取 ——
     * 表现为「上传成功、图片 404」，且容器重建后必然复现。
     */
    private final FileStorage fileStorage;

    private final AdminTodoService adminTodoService;
    private final ExportTaskService exportTaskService;

    /** 文件台账（V3）。管理端上传也要登记，否则管理端产出的文件不进 GC 候选。 */
    private final FileObjectService fileObjectService;

    public CommonController(StorageProperties storageProperties,
                            FileStorage fileStorage,
                            AdminTodoService adminTodoService,
                            ExportTaskService exportTaskService,
                            FileObjectService fileObjectService) {
        this.storageProperties = storageProperties;
        this.fileStorage = fileStorage;
        this.adminTodoService = adminTodoService;
        this.exportTaskService = exportTaskService;
        this.fileObjectService = fileObjectService;
    }

    /** COM-01 通用文件上传。 */
    @PostMapping("/upload")
    @Operation(summary = "通用文件上传",
            description = "按内容魔数判定类型（jpg/jpeg/png/pdf/gif/webp），不看文件名后缀；≤10MB；"
                    + "返回 /api/public/file/{yyyyMM}/{name}"
                    + "（该前缀在 C 端与管理端都可用，故小程序也能直接显示管理端上传的图片）")
    public R<Map<String, Object>> upload(@RequestParam("file") MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            return R.fail(40002, "请选择文件");
        }
        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        if (file.getSize() > 10L * 1024 * 1024) {
            return R.fail(40002, "文件大小不能超过 10MB");
        }

        String month = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMM"));
        String stored;

        // === 读头 → 按内容定类型 → 回推 → 边落盘边算指纹（全流程流式）===
        // 【2026-10-30 与 C 端统一口径】原先「文件名后缀必须在白名单内 + 魔数要与后缀一致」，
        //   但文件名是客户端可任意伪造、且常常不规范的输入（Windows 另存的 JPEG 叫 .jfif、
        //   浏览器/系统临时文件名可能根本没有后缀）。用户选的确实是 jpg，却在第一道关卡被拒，
        //   而且怎么重试都没用 —— 因为问题不在他的文件上。
        //   安全性并不依赖后缀：把 exe 改名成 .png 依旧过不了 #detectExtension。
        //   故准入判定改为「内容为准」，后缀只用于决定落盘后的文件名。
        byte[] head = new byte[FileGuard.HEAD_BYTES];
        String sha256;
        try (InputStream raw = file.getInputStream();
             PushbackInputStream in = FileGuard.pushback(raw)) {
            int read = FileGuard.readHead(in, head);
            String detected = FileGuard.detectExtension(head, read);
            if (!ALLOWED_EXT.contains(detected)) {
                return R.fail(40002, "不支持的文件格式，仅允许 jpg/jpeg/png/pdf/gif/webp");
            }
            stored = UUID.randomUUID().toString().replace("-", "") + "." + detected;
            FileGuard.unreadHead(in, head, read);
            // ★ 落盘形状刻意保持 {yyyyMM}/{name} **两段**：管理端产物不走 FileStorage，
            //   因为 FileStorage 会加 bizType 段产出三段键，而 ImagePolicy 的
            //   ADMIN_OBJECT_KEY_PATTERN（两段）会把它判为不合法 → 公开图 404。
            DigestInputStream digesting = FileGuard.digesting(in);
            // 落盘交给存储实现：local 写磁盘，cos 写对象存储。
            // 不变量：实现方会读到 -1 才返回，返回时摘要已覆盖全部字节。
            // Content-Type 用「落盘后的真实类型」而不是客户端声明的：.jfif 的真 PNG 若按
            // 客户端给的 image/jpeg 写进对象存储元数据，后续直连 COS 的消费方会拿到错类型。
            fileStorage.storeAt(month + "/" + stored, digesting, file.getSize(),
                    ImagePolicy.mediaTypeOf(stored).toString());
            sha256 = FileGuard.hexDigest(digesting.getMessageDigest());
        }
        // 返回值用 /api/public/file/**（两个应用都有）而不是本类的
        // /api/admin/common/download/**：小程序连 C 端 :8080，那里没有 /api/admin/** 路由。
        // 管理端自己上传的封面/Banner 在小程序首页也要能显示，路径若绑死在本应用的端口上就必然裂图。
        String url = "/api/public/file/" + month + "/" + stored;

        // 登记文件台账（V3 新增，失败只记日志、不影响上传结果）。
        // objectKey 是**两段**形状「{yyyyMM}/{name}」—— 与 C 端三段不同，
        // 但 FileReferenceChecker 的 contains 判定对两种形状一视同仁，不需要额外分支。
        // ⚠️ 响应体刻意**不新增字段**（COM-01 契约不变）：指纹只写台账，不外发。
        fileObjectService.register(new FileObjectService.RegisterCommand(
                month + "/" + stored, sha256, url, FileObjectService.BIZ_ADMIN_UPLOAD,
                original, file.getSize(), file.getContentType(), SecurityUtils.currentAdminId()));

        return R.ok(Map.of(
                "url", url,
                "fileName", original,
                "size", file.getSize()
        ));
    }

    /**
     * 上传文件的下载（<b>管理端自己上传的产物</b>：{yyyyMM|exports}/{name}）。
     *
     * <h3>★ 2026-10-10：<b>不</b>再接受 C 端的三段 objectKey</h3>
     * 最初把本端点放宽成 {@code /download/{*objectKey}} 以支持 C 端的
     * {@code avatar/202610/u.jpg}，但那样会留下两个都能读公开图片的端点，
     * 准入口径必须靠人工保持同步 —— 正是本次故障的成因类别。
     * 现改为：公开图片统一走 {@code PublicFileController}
     * （{@code /api/public/file/**}，注册在<b>两个</b>应用里），本端点只管
     * 管理端自上传的两段形状。两处职责不再重叠，也就不存在漂移。
     *
     * <p>C 端 objectKey 走公开端点时按 {@code ImagePolicy} 判定 bizType：
     * {@code avatar}/{@code cover}/{@code banner} 放行，
     * {@code signup}（身份证件）/ {@code pass_apply}（通行证材料）/ {@code common} 一律 404。
     */
    @GetMapping("/download/{month}/{name}")
    @Operation(summary = "文件下载（管理端上传产物）",
            description = "{yyyyMM|exports}/{name}；图片可匿名访问，pdf/csv 需登录；"
                    + "C 端上传的公开图片走 /api/public/file/{bizType}/{yyyyMM}/{name}")
    public ResponseEntity<?> download(@PathVariable String month,
                                      @PathVariable String name) {
        // 【2026-09-30 Bug 修复】导出文件 URL 拼为 /common/download/exports/xxx.csv，
        // 原先 {month} 要求 \d{6}，exports 目录恒被拒 → 导出中心拿不到文件（评估 §3.2）。
        // 现放宽为「6 位年月 或 exports 目录」；防穿越校验不受影响（下方仍是绝对路径 startsWith）。
        if (!month.matches("exports|\\d{6}") || !name.matches("[A-Za-z0-9._-]+")) {
            return ResponseEntity.badRequest().build();
        }
        // 防目录穿越：根目录先绝对化，再以它为基准拼子路径后 startsWith 校验
        Path root = storageRoot();
        Path path = root.resolve(month).resolve(name).normalize();
        if (!path.startsWith(root) || !Files.exists(path) || Files.isDirectory(path)) {
            // 对象存储实现（COS）：本地盘上没有这个键，回落到存储抽象读取。
            try {
                byte[] content = fileStorage.read(month + "/" + name);
                return ResponseEntity.ok()
                        .contentType(ImagePolicy.mediaTypeOf(name))
                        .body(content);
            } catch (RuntimeException ex) {
                return ResponseEntity.notFound().build();
            }
        }
        return ResponseEntity.ok()
                .contentType(ImagePolicy.mediaTypeOf(name))
                .body(new FileSystemResource(path));
    }

    /**
     * 存储根目录（绝对 + 规范化），upload 与 download 共用同一基准。
     *
     * <p>必须绝对化，两个原因（缺一不可）：
     * <ol>
     *   <li><b>下载侧</b>：防穿越的 {@code startsWith} 只有在两边都是绝对路径时才成立 ——
     *       相对基准与相对子路径的 {@code startsWith} 结果没有意义；</li>
     *   <li><b>上传侧</b>：{@code MultipartFile#transferTo}（2026-10-12 已改为
     *       {@code Files.copy(InputStream, Path)}，但两者同属「相对路径由各自解析」的坑）
     *       会把相对目标解析到 Tomcat 临时 work 目录下，该目录并不存在 →
     *       {@code FileNotFoundException}。</li>
     * </ol>
     * 另注：本方法<b>只做绝对化，不 mkdirs</b>。目录创建由上传分支在
     * {@code Files.createDirectories} 处显式完成 —— 让「谁负责建目录」只有一个答案。
     */
    private Path storageRoot() {
        return Paths.get(storageProperties.getDir()).toAbsolutePath().normalize();
    }

    // ==================== 只读补充接口（COM-02 / COM-03，P1） ====================

    /**
     * COM-02 站内消息 / 待办角标：四类待办计数（全部走 count 聚合，只读）+ 最近站内提示。
     */
    @GetMapping("/messages")
    @Operation(summary = "站内消息/待办角标",
            description = "退款待初审/待复核、报名待审、留言待审计数，及最近 5 条已发布公告")
    public R<AdminTodoBadge> messages() {
        return R.ok(adminTodoService.badge());
    }

    /**
     * COM-03 导出任务中心列表：读 {@code export_task} 表，支持类型 / 状态 / 创建人 / 时间范围筛选。
     */
    @GetMapping("/export-tasks")
    @Operation(summary = "导出任务中心列表",
            description = "taskType：ORDER/SIGNUP/VERIFY/SALES/SESSION/REFUND/USER/REDEEM_CODE；status：QUEUED/RUNNING/SUCCESS/FAILED")
    public R<PageResult<ExportTask>> exportTasks(
            @RequestParam(required = false) String taskType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String operatorName,
            @RequestParam(required = false) Long operatorId,
            @RequestParam(required = false) String startTime,
            @RequestParam(required = false) String endTime,
            PageQuery query) {
        var page = exportTaskService.pageTasks(taskType, status, operatorName, operatorId,
                parseOpt(startTime), parseOpt(endTime), query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** 可选时间解析：空串 / null 视为不传。 */
    private LocalDateTime parseOpt(String value) {
        return value == null || value.isBlank() ? null : LocalDateTime.parse(value.trim(), DATETIME);
    }
}
