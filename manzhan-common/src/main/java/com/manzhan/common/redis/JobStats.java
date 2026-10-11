package com.manzhan.common.redis;

/**
 * 定时任务的一轮执行结果（供 {@link JobLockGuard} 统一记录执行日志）。
 *
 * <p>只承载「可观测」需要的三个维度（BUSINESS-RULES §9「执行日志」）：
 * 处理条数、失败条数、以及本轮是否因拿不到锁而整体跳过。
 *
 * @param processed 本轮实际处理的条数
 * @param failed    处理失败的条数（单条失败不影响其余，故单独计）
 * @param skipped   本轮是否被跳过（未拿到锁 / Redis 不可用）—— 与「处理了 0 条」是两回事，
 *                  排查「任务到底跑没跑」时必须能区分
 */
public record JobStats(int processed, int failed, boolean skipped) {

    /**
     * 本轮被跳过（未执行任何业务）。
     *
     * <p>方法名不能叫 {@code skipped()} —— record 会自动生成同名无参访问器
     * {@code skipped()}，两者签名冲突、编译不过。
     */
    public static JobStats skip() {
        return new JobStats(0, 0, true);
    }

    /** 本轮跑了但什么都没处理到（静默返回，不算失败）。 */
    public static JobStats empty() {
        return new JobStats(0, 0, false);
    }

    /** 本轮处理了 {@code processed} 条、失败 {@code failed} 条。 */
    public static JobStats of(int processed, int failed) {
        return new JobStats(processed, failed, false);
    }
}
