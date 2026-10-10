package com.manzhan.domain.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.storage.StorageProperties;
import com.manzhan.domain.admin.entity.ExportTask;
import com.manzhan.domain.admin.mapper.ExportTaskMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;

/**
 * 通用报表导出服务（RPT-05/06，ADM-M06）。
 *
 * <p><b>限流</b>：同账号并发导出 ≤ 1（存在 QUEUED/RUNNING 任务即拒绝）。
 * <b>幂等</b>：同操作人 5 分钟内相同类型 + 参数返回同一 taskId。
 * <b>水印</b>：CSV 表头前插入水印行（操作人 + 导出时间），文件名含任务 ID。
 *
 * <p><b>存储</b>：本地磁盘 {workdir}/exports/（下载走管理端鉴权接口，OSS 签名 URL
 * 待对象存储集成后替换 file_path → file_url）。
 * <b>执行</b>：单线程池串行执行（管理端导出频率低，够用）；数据源由控制器注入
 * Function&lt;params, rows&gt;，本服务只管任务生命周期与 CSV 落盘。
 *
 * <p>COM-03（导出任务中心列表，{@link #pageTasks}）是同一张表的<b>只读查询</b>，
 * 原先为避开跨批次写冲突单独开过影子服务，现已合并进本类（行为不变）。
 */
@Service
public class ExportTaskService {

    private static final Logger log = LoggerFactory.getLogger(ExportTaskService.class);

    /** 同账号并发导出上限（契约 RPT-05） */
    private static final int MAX_CONCURRENT_PER_USER = 1;

    /** 幂等窗口（分钟） */
    private static final long IDEMPOTENT_WINDOW_MINUTES = 5;

    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ExportTaskMapper exportTaskMapper;
    private final StorageProperties storageProperties;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "export-task-worker");
        t.setDaemon(true);
        return t;
    });

    public ExportTaskService(ExportTaskMapper exportTaskMapper, StorageProperties storageProperties) {
        this.exportTaskMapper = exportTaskMapper;
        this.storageProperties = storageProperties;
    }

    /**
     * RPT-05：创建导出任务（限流 + 幂等）。
     *
     * @param rowsProvider 数据源：params JSON → 行数据（每行 = 一列数组），在后台线程执行
     * @return 已有（幂等命中）或新建的任务
     */
    public ExportTask createTask(Long operatorId, String operatorName, String exportType,
                                 String paramsJson, String fileName,
                                 Function<String, List<List<String>>> rowsProvider) {
        // 限流：同账号并发 ≤ 1
        Long running = exportTaskMapper.selectCount(
                new QueryWrapper<ExportTask>()
                        .eq("operator_id", operatorId)
                        .in("status", List.of(ExportTask.STATUS_QUEUED, ExportTask.STATUS_RUNNING)));
        if (running != null && running >= MAX_CONCURRENT_PER_USER) {
            throw new BizException(40002, "您有导出任务进行中，请稍后再试");
        }
        // 幂等：5 分钟内同类型 + 同参数 + 同操作人
        LocalDateTime windowStart = LocalDateTime.now().minusMinutes(IDEMPOTENT_WINDOW_MINUTES);
        List<ExportTask> recent = exportTaskMapper.selectList(
                new QueryWrapper<ExportTask>()
                        .eq("operator_id", operatorId)
                        .eq("export_type", exportType)
                        .eq(paramsJson == null ? "params IS NULL" : "params", paramsJson)
                        .ge("created_at", windowStart)
                        .orderByDesc("created_at")
                        .last("LIMIT 1"));
        if (!recent.isEmpty()) {
            return recent.get(0);
        }
        ExportTask task = new ExportTask();
        task.setTaskId("EXP" + System.currentTimeMillis()
                + UUID.randomUUID().toString().substring(0, 4).toUpperCase());
        task.setExportType(exportType);
        task.setParams(paramsJson);
        task.setFileName(fileName == null || fileName.isBlank()
                ? exportType + "-" + task.getTaskId() : fileName);
        task.setStatus(ExportTask.STATUS_QUEUED);
        task.setOperatorId(operatorId);
        task.setOperatorName(operatorName);
        task.setCreatedAt(LocalDateTime.now());
        exportTaskMapper.insert(task);
        // 异步执行
        executor.submit(() -> execute(task.getId(), rowsProvider));
        return task;
    }

    /**
     * COM-03：导出任务中心列表分页（只读）。
     *
     * <p>⚠️ {@link ExportTask} 不继承 {@code BaseEntity}（无 version / deleted），
     * 因此这里不会出现逻辑删除过滤。
     *
     * @param taskType     导出类型（ExportTask.export_type）：ORDER / SIGNUP / VERIFY / SALES / SESSION / REFUND / USER / REDEEM_CODE
     * @param status       任务状态：QUEUED / RUNNING / SUCCESS / FAILED
     * @param operatorName 创建人姓名（模糊）
     * @param operatorId   创建人 admin_user.id（精确）
     * @param startTime    创建时间下界（闭区间）
     * @param endTime      创建时间上界（闭区间）
     */
    public Page<ExportTask> pageTasks(String taskType, String status, String operatorName,
                                      Long operatorId, LocalDateTime startTime,
                                      LocalDateTime endTime, PageQuery query) {
        LambdaQueryWrapper<ExportTask> wrapper = new LambdaQueryWrapper<>();
        if (taskType != null && !taskType.isBlank()) {
            wrapper.eq(ExportTask::getExportType, taskType.trim());
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(ExportTask::getStatus, status.trim());
        }
        if (operatorName != null && !operatorName.isBlank()) {
            wrapper.like(ExportTask::getOperatorName, operatorName.trim());
        }
        if (operatorId != null) {
            wrapper.eq(ExportTask::getOperatorId, operatorId);
        }
        if (startTime != null) {
            wrapper.ge(ExportTask::getCreatedAt, startTime);
        }
        if (endTime != null) {
            wrapper.le(ExportTask::getCreatedAt, endTime);
        }
        wrapper.orderByDesc(ExportTask::getCreatedAt).orderByDesc(ExportTask::getId);
        return exportTaskMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    /** RPT-06：按 taskId 查询任务（含状态与下载地址）。 */
    public ExportTask requireByTaskId(String taskId) {
        ExportTask task = exportTaskMapper.selectOne(
                new QueryWrapper<ExportTask>().eq("task_id", taskId));
        if (task == null) {
            throw new BizException(40002, "导出任务不存在或已过期");
        }
        return task;
    }

    /** 后台执行：QUEUED → RUNNING → SUCCESS/FAILED；CSV 落盘（水印行 + BOM）。 */
    private void execute(Long taskId, Function<String, List<List<String>>> rowsProvider) {
        ExportTask task = exportTaskMapper.selectById(taskId);
        if (task == null) {
            return;
        }
        task.setStatus(ExportTask.STATUS_RUNNING);
        exportTaskMapper.updateById(task);
        try {
            List<List<String>> rows = rowsProvider.apply(task.getParams());
            String relative = "exports/" + task.getTaskId() + ".csv";
            // ★ 2026-10-10：原先写死 Paths.get("uploads", …) —— **相对本进程工作目录**解析，
            //   完全绕过了 manzhan.storage.dir。两个应用的工作目录不同，
            //   于是「落盘」与「CommonController#download 下载」可能落在两个目录：
            //   任务状态显示 SUCCESS、filePath 也有值，导出中心点下载却 404。
            //   现统一走 StorageProperties，与上传/下载/公开图片端点同一根目录，
            //   「写的」和「读的」不可能再分叉。
            Path path = Paths.get(storageProperties.getDir())
                    .toAbsolutePath().normalize()
                    .resolve(relative);
            Files.createDirectories(path.getParent());
            try (BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                // BOM：Excel 打开 UTF-8 CSV 不乱码
                writer.write('\ufeff');
                writer.write("# 导出水印：操作人=" + task.getOperatorName()
                        + "（" + task.getOperatorId() + "）｜导出时间="
                        + LocalDateTime.now().format(DATETIME) + "｜任务=" + task.getTaskId());
                writer.newLine();
                for (List<String> row : rows) {
                    writer.write(String.join(",", row.stream()
                            .map(v -> v == null ? "" : v.replace(",", "，").replace("\n", " "))
                            .toList()));
                    writer.newLine();
                }
            }
            task.setStatus(ExportTask.STATUS_SUCCESS);
            task.setTotalRows(Math.max(0, rows.size() - 1)); // 首行为表头
            task.setFilePath(relative);
            task.setFinishedAt(LocalDateTime.now());
            exportTaskMapper.updateById(task);
            log.info("导出任务完成 taskId={} rows={}", task.getTaskId(), task.getTotalRows());
        } catch (Exception e) {
            log.error("导出任务失败 taskId={}", task.getTaskId(), e);
            task.setStatus(ExportTask.STATUS_FAILED);
            task.setErrorMsg(e.getMessage() == null ? "未知异常" : e.getMessage());
            task.setFinishedAt(LocalDateTime.now());
            exportTaskMapper.updateById(task);
        }
    }
}
