package com.manzhan.api.admin.job;

import com.manzhan.common.redis.JobLockGuard;
import com.manzhan.common.redis.JobStats;
import com.manzhan.common.storage.FileStorage;
import com.manzhan.common.storage.StorageProperties;
import com.manzhan.domain.admin.service.FileReferenceChecker;
import com.manzhan.domain.storage.entity.FileObject;
import com.manzhan.domain.storage.service.FileObjectService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * 定时任务 {@code file-object-gc}（每日 03:30）：回收无引用、无近期访问的过期文件。
 *
 * <h3>为什么必须有这个任务</h3>
 * <p>{@code FileStorage#delete()} 定义了却全项目零调用 ——
 * 不是不想删，而是删之前必须回答「还有没有人用这个文件」，
 * 而这个问题在本次整改前无处可答：
 * 文件地址散落在 20 多个列中、形态还不统一（裸 objectKey / 站内路径 / JSON 数组 / 富文本），
 * 没有一处维护着完整引用清单。于是磁盘只增不减，
 * 用户传错的证件照、重复上传的同一张图永久留存。
 *
 * <h3>删除判据：四个条件与</h3>
 * <ol>
 *   <li>创建时间已超 {@code gcRetentionDays}（默认 90 天）；</li>
 *   <li>最近访问时间也超同一天数（或从未被访问）；</li>
 *   <li>{@code ref_count = 0}（仅作便宜过滤器，不是正确性保证）；</li>
 *   <li>删除前的实时引用扫描无命中（权威判据，见 {@code FileReferenceChecker}）。</li>
 * </ol>
 *
 * <h3>为什么「实时扫描」而不是「信任计数」</h3>
 * <p>计数一旦漂移就会误删证件影像，而误删不可逆、且没有报错。
 * 宁可每次做一次全表扫（运营级数据量下每天一次完全可接受），
 * 也不把正确性押在一个必然漂移的字段上。
 *
 * <h3>为什么「先删文件、成功后才软删台账」</h3>
 * <p>反序（先删记录再删文件）在删文件失败时会留下
 * 「记录指向不存在的文件」—— 读时 404，且永不再被本任务扫到，问题就此沉淀；
 * 正序失败只是留一个下轮还会再试的孤儿文件，可自愈。顺序不可反。
 *
 * <h3>失败处理与日志纪律</h3>
 * <p>单条删除失败只计 {@code failed} 并 warn，不中断整轮；
 * 但引用扫描整体失败会抛出并让本轮失败（{@code JobLockGuard} 记 error），
 * 因为那意味着「无法判断」，此时继续删是危险的。
 * 日志只打 objectKey 与计数，不打文件内容、不打密钥。
 */
@Component
public class FileObjectGcJob {
    private static final Logger log = LoggerFactory.getLogger(FileObjectGcJob.class);

    /** 任务名；锁 key = {@code biz:lock:job:file-object-gc}。 */
    public static final String JOB_NAME = "file-object-gc";

    /**
     * 锁租约（秒）。必须大于单轮预期耗时 —— 引用扫描是多表全表扫，
     * 给 300s 留足余量；租约过短会让任务没跑完锁就过期、其他实例并发进来重复删。
     */
    private static final long LEASE_SECONDS = 300L;

    /** 单轮最多处理的候选数：给单轮耗时封顶，剩下的留给第二天。 */
    private static final int BATCH_LIMIT = 200;

    private final JobLockGuard jobLockGuard;
    private final FileObjectService fileObjectService;
    private final FileReferenceChecker fileReferenceChecker;
    private final FileStorage fileStorage;
    private final StorageProperties storageProperties;

    public FileObjectGcJob(JobLockGuard jobLockGuard,
                           FileObjectService fileObjectService,
                           FileReferenceChecker fileReferenceChecker,
                           FileStorage fileStorage,
                           StorageProperties storageProperties) {
        this.jobLockGuard = jobLockGuard;
        this.fileObjectService = fileObjectService;
        this.fileReferenceChecker = fileReferenceChecker;
        this.fileStorage = fileStorage;
        this.storageProperties = storageProperties;
    }

    /**
     * 每日 03:30 执行。
     *
     * <p>选 03:30 的理由：避开 04:00 的 {@code report-precompute}（报表预计算），
     * 且处于业务低峰——引用扫描是多表全表扫，白天跑会和真实请求抢 IO。
     * 可用 {@code manzhan.job.cron.file-object-gc} 覆盖（测试期拉到秒级用）。
     */
    @Scheduled(cron = "${manzhan.job.cron.file-object-gc:0 30 3 * * ?}")
    public void run() {
        jobLockGuard.run(JOB_NAME, LEASE_SECONDS, this::gc);
    }
    private JobStats gc() {
        int retentionDays = Math.max(storageProperties.getGcRetentionDays(), 1);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime createdBefore = now.minusDays(retentionDays);
        LocalDateTime accessBefore = now.minusDays(retentionDays);

        List<FileObject> candidates = fileObjectService.collectGcCandidates(
                createdBefore, accessBefore, BATCH_LIMIT);
        if (candidates.isEmpty()) {
            return JobStats.empty();
        }

        List<String> candidateKeys = candidates.stream()
                .map(FileObject::getObjectKey)
                .filter(k -> k != null && !k.isBlank())
                .distinct()
                .toList();
        if (candidateKeys.isEmpty()) {
            return JobStats.empty();
        }

        // 引用扫描失败会向上抛 ⇒ 本轮整体失败、一个都不删（宁可留，不可误删）
        Set<String> referenced = fileReferenceChecker.referencedKeys(candidateKeys);

        int processed = 0;
        int failed = 0;
        for (FileObject candidate : candidates) {
            String key = candidate.getObjectKey();
            if (key == null || key.isBlank() || referenced.contains(key)) {
                // 仍被引用 → 保留。这是绝大多数行会走的分支，不是异常
                continue;
            }
            try {
                // 先删物理文件；LocalFileStorage#delete 对不存在的文件幂等（deleteIfExists）
                fileStorage.delete(key);
                // 删成功后才软删台账行（顺序理由见类注释）
                fileObjectService.softDeleteByKey(key);
                processed++;
            } catch (RuntimeException ex) {
                // 单条失败不中断整轮：一张删不掉的文件不该拖住其余上百张
                failed++;
                log.warn("孤儿文件回收失败，保留到下一轮: objectKey={}", key, ex);
            }
        }

        log.info("file-object-gc 完成：候选={}，仍被引用={}，已删除={}，失败={}（保留期 {} 天）",
                candidates.size(), referenced.size(), processed, failed, retentionDays);
        return JobStats.of(processed, failed);
    }
}