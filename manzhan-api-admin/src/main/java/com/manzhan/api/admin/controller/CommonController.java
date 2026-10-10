package com.manzhan.api.admin.controller;

import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.common.storage.ImagePolicy;
import com.manzhan.common.storage.StorageProperties;
import com.manzhan.domain.admin.entity.ExportTask;
import com.manzhan.domain.admin.model.AdminTodoBadge;
import com.manzhan.domain.admin.service.AdminTodoService;
import com.manzhan.domain.admin.service.ExportTaskService;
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

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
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
 * <b>下载</b>：/common/download/** 默认需登录鉴权；<b>图片扩展名</b>（jpg/jpeg/png/gif/webp）
 * 在 Security 白名单内可匿名访问 —— 浏览器的 {@code <img>} 不会携带 Authorization 头，
 * 头像/封面若要求鉴权则必然 401 显示为破图。pdf 与导出文件仍要求登录。
 */
@RestController
@RequestMapping("/api/admin/common")
@Tag(name = "通用支撑", description = "文件上传、文件下载（鉴权）、站内待办角标、导出任务中心")
public class CommonController {

    private static final Set<String> ALLOWED_EXT =
            Set.of("jpg", "jpeg", "png", "pdf", "gif", "webp");

    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * 存储根目录：<b>与 C 端 {@code FileStorage} 共用同一份配置</b>。
     *
     * <p>刻意不再声明 {@code manzhan.biz.upload.dir}：双键同名同值却各自相对本进程工作目录解析，
     * 是「C 端传图、管理端裂图」最隐蔽的一种成因（目录分叉，且只在跨进程时才暴露）。
     * 单键单来源后这类分叉不再可能发生。
     */
    private final StorageProperties storageProperties;

    private final AdminTodoService adminTodoService;
    private final ExportTaskService exportTaskService;

    public CommonController(StorageProperties storageProperties,
                            AdminTodoService adminTodoService,
                            ExportTaskService exportTaskService) {
        this.storageProperties = storageProperties;
        this.adminTodoService = adminTodoService;
        this.exportTaskService = exportTaskService;
    }

    /** COM-01 通用文件上传。 */
    @PostMapping("/upload")
    @Operation(summary = "通用文件上传",
            description = "白名单 jpg/jpeg/png/pdf/gif/webp；≤10MB；返回 /api/public/file/{yyyyMM}/{name}"
                    + "（该前缀在 C 端与管理端都可用，故小程序也能直接显示管理端上传的图片）")
    public R<Map<String, Object>> upload(@RequestParam("file") MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            return R.fail(40002, "请选择文件");
        }
        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String ext = original.contains(".")
                ? original.substring(original.lastIndexOf('.') + 1).toLowerCase() : "";
        if (!ALLOWED_EXT.contains(ext)) {
            return R.fail(40002, "不支持的文件格式，仅允许 jpg/jpeg/png/pdf/gif/webp");
        }
        if (file.getSize() > 10L * 1024 * 1024) {
            return R.fail(40002, "文件大小不能超过 10MB");
        }
        String month = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMM"));
        String stored = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        Path root = storageRoot();
        Path dir = root.resolve(month);
        Files.createDirectories(dir);
        Path target = dir.resolve(stored);
        file.transferTo(target);
        // 返回值用 /api/public/file/**（两个应用都有）而不是本类的
        // /api/admin/common/download/**：小程序连 C 端 :8080，那里没有 /api/admin/** 路由。
        // 管理端自己上传的封面/Banner 在小程序首页也要能显示，路径若绑死在本应用的端口上就必然裂图。
        String url = "/api/public/file/" + month + "/" + stored;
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
    public ResponseEntity<FileSystemResource> download(@PathVariable String month,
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
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(ImagePolicy.mediaTypeOf(name))
                .body(new FileSystemResource(path));
    }

    /**
     * 存储根目录（绝对 + 规范化），upload 与 download 共用同一基准。
     *
     * <p>必须绝对化：{@code MultipartFile#transferTo} 会把相对 File 解析到 Tomcat 的临时
     * work 目录下（{@code {java.io.tmpdir}/tomcat.NNN/work/...}），该目录并不存在 →
     * {@code FileNotFoundException}；且下载的防穿越 {@code startsWith} 也只有在两边都是绝对路径时才成立。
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
