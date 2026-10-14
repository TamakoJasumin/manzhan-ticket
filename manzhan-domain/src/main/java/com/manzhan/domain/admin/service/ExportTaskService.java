package com.manzhan.domain.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.storage.StorageProperties;
import com.manzhan.domain.admin.entity.ExportTask;
import com.manzhan.domain.admin.mapper.ExportTaskMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import jakarta.annotation.PostConstruct;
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
     * 启动时恢复「被进程重启打断的导出任务」（★ 2026-10-14 新增，RPT-05 可靠性）。
     *
     * <p><b>修复的问题</b>：原实现对进程重启零处理。重启前处于
     * {@code QUEUED} / {@code RUNNING} 的任务会永远停在那儿 —— 用户看到的是一个
     * 永不完成的任务；更糟的是 {@link #MAX_CONCURRENT_PER_USER} 限流
     * 按「存在 QUEUED/RUNNING 即拒绝」判定，<b>那条僵尸记录会把该账号彻底锁死</b>，
     * 之后再也建不了任何导出任务。
     *
     * <p><b>为什么标 FAILED 而不是重新入队</b>：任务的数据源是
     * {@code Function<String, List<List<String>>>} —— 由管理端 Controller
     * <b>每次调用时传入的 lambda</b>，它无法跨进程重启被重建（重启后没有那个对象）。
     * 所以「重新入队」在技术上不成立；标 {@code FAILED} 并写明原因，
     * 让用户看到「请重试」、同时释放限流名额，是唯一诚实且可用的处理。
     */
    @PostConstruct
    void recoverInterruptedTasks() {
        try {
            int reset = exportTaskMapper.update(null, new LambdaUpdateWrapper<ExportTask>()
                    .in(ExportTask::getStatus, List.of(ExportTask.STATUS_QUEUED, ExportTask.STATUS_RUNNING))
                    .set(ExportTask::getStatus, ExportTask.STATUS_FAILED)
                    .set(ExportTask::getErrorMsg, "服务重启导致任务中断，请重新发起导出")
                    .set(ExportTask::getFinishedAt, LocalDateTime.now()));
            if (reset > 0) {
                log.warn("启动恢复：已把 {} 个因进程重启中断的导出任务置为 FAILED", reset);
            }
        } catch (Exception ex) {
            // 恢复失败不能阻断应用启动（导出是旁路功能）
            log.warn("启动恢复导出任务失败（不影响启动）", ex);
        }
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
                            .map(ExportTaskService::csvCell)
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

    /**
     * CSV 单元格标准转义（RFC 4180）。
     *
     * <p><b>★ 2026-10-12 修正：原实现是 {@code v.replace(",", "，")}</b>。
     * 把逗号换成中文逗号确实能防止错列，但它只处理了<b>分隔符</b>一种危险字符，
     * 漏掉了更隐蔽的两种：
     * <ul>
     *   <li><b>半角双引号</b>：备注、审核意见里出现英文引号很常见。
     *       RFC 4180 规定字段内的引号必须成对写两次并整体用引号包裹；
     *       不做这步，Excel 会把后面的列吞进当前单元格，表现为「列错位且少了几列」，
     *       而服务端日志完全正常 —— 又是一类只在用户侧暴露的静默缺陷。</li>
     *   <li><b>换行</b>：原实现把换行符换成空格，但只处理了一种，
     *       Windows 风格的另一段（CR）会残留，某些解析器会据此提前断行。</li>
     * </ul>
     *
     * <p><b>规则</b>：① 所有 CR / LF 统一压成单个空格（换行不是数据，保留只会破坏行结构）；
     * ② 含逗号、引号、空格或制表符的值整体用引号包裹，内部引号成对转义；
     * ③ 其余值原样输出（不加多余引号，避免管理端表格里看到满屏引号）。
     *
     * <p><b>注意水印行不走这里</b>：首行以井号开头且整行是一个字段，
     * 它不是 CSV 数据列，也不该被引号包裹。
     *
     * @param value 原始值（可为 null）
     * @return 可安全拼进 CSV 的单元格文本
     */
    private static String csvCell(String value) {
        if (value == null) {
            return "";
        }
        String cell = value.replaceAll("\\R", " ");
        boolean needQuote = cell.indexOf(',') >= 0
                || cell.indexOf('"') >= 0
                || cell.indexOf(' ') >= 0
                || cell.indexOf('\t') >= 0;
        if (!needQuote) {
            return cell;
        }
        return '"' + cell.replace("\"", "\"\"") + '"';
    }
}
