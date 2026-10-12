package com.manzhan.api.admin.job;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.manzhan.common.redis.JobLockGuard;
import com.manzhan.common.redis.JobStats;
import com.manzhan.domain.signup.entity.SignupItem;
import com.manzhan.domain.signup.mapper.SignupItemMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 定时任务 {@code signup-item-close}（BUSINESS-RULES §9，每小时）：
 * 报名截止后把过期报名项置为 {@code CLOSED}。
 *
 * <h3>为什么必须由定时任务做</h3>
 * <p>{@code signup_item.signup_end_time} 已过而状态仍为 {@code SIGNING} 时，
 * C 端报名入口与服务端校验存在窗口差 —— 依赖「读时判断」会让
 * 「报名截止但状态未关」的项在管理端一直显示可审。由任务统一翻转状态，
 * 让「截止」成为一个有审计痕迹的确定事件。
 *
 * <h3>实现要点</h3>
 * <ul>
 *   <li><b>条件更新下推 SQL</b>：{@code SET status='CLOSED' WHERE status IN ('DRAFT','SIGNING')
 *       AND signup_end_time < now()}，不带条件读回再逐条写 —— 并发下天然幂等，
 *       重复调度只会让第二次更新命中 0 行；</li>
 *   <li>本表继承 {@code BaseEntity}（有 updated_at），用 UpdateWrapper 显式 set，
 *       不走 entity 让 MetaObjectHandler 介入（见项目纪律：填充列用 Wrapper）；</li>
 *   <li>锁 {@code biz:lock:job:signup-item-close}，多实例部署时只有一票有效。</li>
 * </ul>
 */
@Component
public class SignupItemCloseJob {

    private static final Logger log = LoggerFactory.getLogger(SignupItemCloseJob.class);

    /** 任务名，与 BUSINESS-RULES §9 一致；锁 key = {@code biz:lock:job:signup-item-close}。 */
    private static final String JOB_NAME = "signup-item-close";

    private static final long LEASE_SECONDS = 120L;

    private final JobLockGuard jobLockGuard;
    private final SignupItemMapper signupItemMapper;

    public SignupItemCloseJob(JobLockGuard jobLockGuard, SignupItemMapper signupItemMapper) {
        this.jobLockGuard = jobLockGuard;
        this.signupItemMapper = signupItemMapper;
    }

    /**
     * 每小时第 5 分钟执行（避开整点任务峰）。
     * <p>cron 可用 {@code manzhan.job.cron.signup-item-close} 覆盖（测试期拉到秒级用）。
     */
    @Scheduled(cron = "${manzhan.job.cron.signup-item-close:0 5 * * * ?}")
    public void run() {
        jobLockGuard.run(JOB_NAME, LEASE_SECONDS, this::scan);
    }

    private JobStats scan() {
        LocalDateTime now = LocalDateTime.now();

        // ★ 条件更新下推 SQL：只翻「未关闭且已截止」的行，天然幂等
        int closed = signupItemMapper.update(null,
                new LambdaUpdateWrapper<SignupItem>()
                        .set(SignupItem::getStatus, SignupItem.STATUS_CLOSED)
                        .set(SignupItem::getUpdatedAt, now)
                        .in(SignupItem::getStatus, SignupItem.STATUS_DRAFT, SignupItem.STATUS_SIGNING)
                        .lt(SignupItem::getSignupEndTime, now));

        if (closed == 0) {
            return JobStats.empty();
        }
        log.info("signup-item-close：{} 条过期报名项已置 CLOSED（signup_end_time < {}）", closed, now);
        return JobStats.of(closed, 0);
    }
}
