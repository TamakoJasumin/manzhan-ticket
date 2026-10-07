package com.manzhan.api.admin.controller;

import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.domain.admin.entity.ExportTask;
import com.manzhan.domain.admin.model.AdminTodoBadge;
import com.manzhan.domain.admin.service.AdminTodoService;
import com.manzhan.domain.admin.service.ExportTaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.MediaType;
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
 * <p><b>存储</b>：本地磁盘（manzhan.biz.upload.dir，默认 {workdir}/uploads），
 * OSS/MinIO 集成后替换为对象存储实现（URL 语义不变）。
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

    /** 上传根目录（可用 -Dmanzhan.biz.upload.dir 覆盖） */
    @Value("${manzhan.biz.upload.dir:uploads}")
    private String uploadDir;

    private final AdminTodoService adminTodoService;
    private final ExportTaskService exportTaskService;

    public CommonController(AdminTodoService adminTodoService,
                            ExportTaskService exportTaskService) {
        this.adminTodoService = adminTodoService;
        this.exportTaskService = exportTaskService;
    }

    /** COM-01 通用文件上传。 */
    @PostMapping("/upload")
    @Operation(summary = "通用文件上传", description = "白名单 jpg/jpeg/png/pdf/gif/webp；≤10MB；返回可访问 URL")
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
        // 必须先解析成**绝对**路径：MultipartFile#transferTo 会把相对 File 解析到
        // Tomcat 的临时 work 目录下（{java.io.tmpdir}/tomcat.NNN/work/.../uploads/...），
        // 该目录并不存在 → FileNotFoundException，uploadDir 用默认相对值时上传恒 500。
        // 同一 root 也是 download 的校验基准，两处口径必须一致。
        Path root = Paths.get(uploadDir).toAbsolutePath().normalize();
        Path dir = root.resolve(month);
        Files.createDirectories(dir);
        Path target = dir.resolve(stored);
        file.transferTo(target);
        String url = "/api/admin/common/download/" + month + "/" + stored;
        return R.ok(Map.of(
                "url", url,
                "fileName", original,
                "size", file.getSize()
        ));
    }

    /** 上传文件的下载（封面/头像/材料/导出文件共用）。 */
    @GetMapping("/download/{month}/{name}")
    @Operation(summary = "文件下载", description = "图片（jpg/jpeg/png/gif/webp）可匿名访问，其余需登录；路径限定于上传目录，防目录穿越")
    public ResponseEntity<FileSystemResource> download(@PathVariable String month,
                                                       @PathVariable String name) throws Exception {
        // 【2026-10-01 Bug 修复】导出文件 URL 拼为 /common/download/exports/xxx.csv，
        // 原先 {month} 要求 \d{6}，exports 目录恒被拒 → 导出中心拿不到文件（评估 §3.2）。
        // 现放宽为「6 位年月 或 exports 目录」；防穿越校验不受影响（下方仍是绝对路径 startsWith）。
        if (!month.matches("exports|\\d{6}") || !name.matches("[A-Za-z0-9._-]+")) {
            return ResponseEntity.badRequest().build();
        }
        // 防目录穿越：先把根目录解析为绝对路径，再以它为基准拼子路径
        // （uploadDir 默认是相对路径 "uploads"，若直接拿相对的 path 去 startsWith 绝对根目录，
        //  首段元素对不上会恒为 false → 所有下载恒 404）
        Path root = Paths.get(uploadDir).toAbsolutePath().normalize();
        Path path = root.resolve(month).resolve(name).normalize();
        if (!path.startsWith(root) || !Files.exists(path)) {
            return ResponseEntity.notFound().build();
        }
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : "";
        MediaType mediaType = switch (ext) {
            case "png" -> MediaType.IMAGE_PNG;
            case "jpg", "jpeg" -> MediaType.IMAGE_JPEG;
            case "gif" -> MediaType.IMAGE_GIF;
            case "webp" -> MediaType.parseMediaType("image/webp");
            case "pdf" -> MediaType.APPLICATION_PDF;
            case "csv" -> MediaType.parseMediaType("text/csv");
            default -> MediaType.APPLICATION_OCTET_STREAM;
        };
        return ResponseEntity.ok()
                .contentType(mediaType)
                .body(new FileSystemResource(path));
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
