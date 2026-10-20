package com.manzhan.api.admin.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 移动端看板并发取数的线程池（DASH-07 的「本期 / 上期两期并发」）。
 *
 * <p><b>为什么不直接用 {@code ForkJoinPool.commonPool()}</b>：公共池由 JVM 全局共享，
 * 一次慢 SQL 会把别的并行流一起拖住；且它的线程数随 CPU 变化，
 * 在 2 核容器里会退化成单线程 —— 两期并发形同虚设。
 *
 * <p><b>为什么拒绝策略是 CallerRuns</b>：队列满时退回调用线程同步执行，
 * 结果只是「慢一点」，不会抛 {@code RejectedExecutionException} 让首屏缺块。
 * 首屏宁可慢，不可空。
 *
 * <p>线程数 4：一台手机首屏最多 2 个并发块（本期 + 上期），4 个线程足够吸收
 * 一两个管理员同时刷新的抖动；再大只是让数据库连接池先被打满。
 */
@Configuration
public class MobileBoardConfig {

    private static final Logger log = LoggerFactory.getLogger(MobileBoardConfig.class);

    /** 队列容量：故意留小 —— 排队说明数据库已经慢了，此时更要快点回落同步执行 */
    private static final int QUEUE_CAPACITY = 64;

    /** 空闲线程回收时间（值班台是「早上刷一阵、平时偶发」，不需要常驻） */
    private static final long KEEP_ALIVE_SECONDS = 60L;

    @Bean(name = "mobileBoardExecutor", destroyMethod = "shutdown")
    public ThreadPoolExecutor mobileBoardExecutor() {
        AtomicInteger seq = new AtomicInteger();
        ThreadPoolExecutor pool = new ThreadPoolExecutor(
                4, 4, KEEP_ALIVE_SECONDS, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(QUEUE_CAPACITY),
                runnable -> {
                    Thread thread = new Thread(runnable, "mobile-board-" + seq.incrementAndGet());
                    // 守护线程：不阻止 JVM 退出（Spring 关闭时也会显式 shutdown）
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.CallerRunsPolicy());
        log.info("移动端看板线程池已就绪 core=4 queue={}", QUEUE_CAPACITY);
        return pool;
    }
}
