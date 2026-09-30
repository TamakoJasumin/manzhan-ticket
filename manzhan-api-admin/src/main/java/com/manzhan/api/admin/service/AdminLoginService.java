package com.manzhan.api.admin.service;

import com.manzhan.api.admin.dto.auth.AdminInfoDto;
import com.manzhan.api.admin.dto.auth.LoginRequest;
import com.manzhan.api.admin.dto.auth.LoginResponse;
import com.manzhan.api.admin.security.AdminTokenStore;
import com.manzhan.api.admin.security.JwtTokenProvider;
import com.manzhan.common.config.CommonProperties;
import com.manzhan.common.constant.RedisPrefix;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.admin.entity.AdminLoginLog;
import com.manzhan.domain.admin.entity.AdminUser;
import com.manzhan.domain.admin.error.AdminErrorCode;
import com.manzhan.domain.admin.model.AdminProfile;
import com.manzhan.domain.admin.service.AdminAuthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * 登录编排：验证码 → 锁定检查 → 账号状态 → 口令 → 签发令牌 → 写日志。
 *
 * <p><b>为什么这层放在 Web 模块而不是 domain</b>：本流程依赖 Redis（失败计数、令牌存储）
 * 与 JWT（签发），属于接入层技术细节；domain 只提供「口令校验 / 身份视图 / 日志落库」
 * 这类与框架无关的能力（{@link AdminAuthService}）。
 *
 * <p><b>关于账号锁定的实现口径</b>（契约 §3.1 的 {@code 40013} 与 ADM-A01）：
 * <ul>
 *   <li><b>连续失败锁定</b>：走 Redis {@code admin:login:fail:{account}} 自增
 *       （契约明确要求 Redis 计数），达阈值后由 TTL 自动解锁 ——
 *       因此<b>不回写 {@code admin_user.status = LOCKED}</b>。
 *       理由：写 DB 就需要一个「到期解锁」的定时任务，而 Redis TTL 天然自愈、
 *       不会出现「已过锁定期但账号仍是 LOCKED」的残留状态。</li>
 *   <li><b>{@code status = LOCKED}</b> 保留给「管理员人工锁定」这一独立语义，
 *       登录时同样拒绝。</li>
 * </ul>
 * 从使用者视角两者表现一致（都是「锁定中，请 N 分钟后重试」）。
 */
@Service
public class AdminLoginService {

    private static final Logger log = LoggerFactory.getLogger(AdminLoginService.class);

    private final CaptchaService captchaService;
    private final AdminAuthService adminAuthService;
    private final AdminTokenStore tokenStore;
    private final JwtTokenProvider tokenProvider;
    private final StringRedisTemplate redisTemplate;
    private final CommonProperties properties;

    public AdminLoginService(CaptchaService captchaService,
                             AdminAuthService adminAuthService,
                             AdminTokenStore tokenStore,
                             JwtTokenProvider tokenProvider,
                             StringRedisTemplate redisTemplate,
                             CommonProperties properties) {
        this.captchaService = captchaService;
        this.adminAuthService = adminAuthService;
        this.tokenStore = tokenStore;
        this.tokenProvider = tokenProvider;
        this.redisTemplate = redisTemplate;
        this.properties = properties;
    }

    /** 登录。成功后签发令牌并写入 Redis 会话。 */
    public LoginResponse login(LoginRequest request, String ip, String userAgent) {
        // ① 图形验证码（一次性，先消费再判，防止复用爆破）
        captchaService.verifyAndConsume(request.captchaUuid(), request.captchaCode());

        // ② 账号存在性。不存在时不区分「账号不存在」与「密码错误」的对外文案，避免账号枚举
        AdminUser user = adminAuthService.findByUsername(request.username());
        if (user == null) {
            adminAuthService.writeLoginLog(null, request.username(),
                    AdminLoginLog.TYPE_LOGIN, false, "账号不存在", ip, userAgent);
            throw new BizException(AdminErrorCode.BAD_CREDENTIALS);
        }

        // ③ 锁定检查（Redis 计数锁定 + 人工锁定）
        assertNotLocked(request.username(), user);

        // ④ 账号状态
        if (user.isDisabled()) {
            adminAuthService.writeLoginLog(user.getId(), request.username(),
                    AdminLoginLog.TYPE_LOGIN, false, "账号已停用", ip, userAgent);
            throw new BizException(AdminErrorCode.ACCOUNT_DISABLED);
        }

        // ⑤ 口令校验；失败累计计数，达阈值则锁定
        try {
            adminAuthService.verifyPassword(user, request.password());
        } catch (BizException ex) {
            long fails = increaseFailCount(request.username());
            int threshold = properties.getAdmin().getLoginFailLock();
            String reason = fails >= threshold
                    ? "密码错误达 " + threshold + " 次，账号已锁定"
                    : "密码错误（第 " + fails + " 次）";
            adminAuthService.writeLoginLog(user.getId(), request.username(),
                    AdminLoginLog.TYPE_LOGIN, false, reason, ip, userAgent);
            throw ex;
        }

        // ⑥ 成功：清失败计数 → 组装身份视图 → 签发令牌 → 落会话 → 回写登录信息与日志
        clearFailCount(request.username());
        AdminProfile profile = adminAuthService.buildProfile(user);
        String token = tokenProvider.create(profile);
        tokenStore.save(user.getId(), token, tokenProvider.ttl());
        adminAuthService.markLoginSuccess(user.getId(), ip);
        adminAuthService.writeLoginLog(user.getId(), request.username(),
                AdminLoginLog.TYPE_LOGIN, true, null, ip, userAgent);
        log.info("管理端登录成功 adminId={} username={} ip={}", user.getId(), user.getUsername(), ip);
        return toResponse(profile, token);
    }

    /**
     * 登出。幂等：重复登出直接成功（契约 API-AUTH-03）。
     */
    public void logout(Long adminId, String username, String ip, String userAgent) {
        tokenStore.remove(adminId);
        adminAuthService.writeLoginLog(adminId, username,
                AdminLoginLog.TYPE_LOGOUT, true, null, ip, userAgent);
    }

    // ==================== 失败计数与锁定 ====================

    private String failKey(String account) {
        return RedisPrefix.ADMIN_LOGIN_FAIL + account;
    }

    /** 失败计数自增；首次失败时设置锁定时长作为该计数器的生命周期。 */
    private long increaseFailCount(String account) {
        String key = failKey(account);
        Long count = redisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            redisTemplate.expire(key, Duration.ofMinutes(properties.getAdmin().getLoginFailLockMinutes()));
        }
        return count == null ? 1L : count;
    }

    private void clearFailCount(String account) {
        redisTemplate.delete(failKey(account));
    }

    /**
     * 锁定校验。
     *
     * <p>两把锁：Redis 连续失败计数（自动过期解锁）与 DB 的人工锁定状态。
     */
    private void assertNotLocked(String account, AdminUser user) {
        String key = failKey(account);
        String raw = redisTemplate.opsForValue().get(key);
        long threshold = properties.getAdmin().getLoginFailLock();
        if (raw != null) {
            try {
                if (Long.parseLong(raw) >= threshold) {
                    Long ttlSeconds = redisTemplate.getExpire(key, TimeUnit.SECONDS);
                    long minutes = ttlSeconds == null || ttlSeconds <= 0
                            ? properties.getAdmin().getLoginFailLockMinutes()
                            : Math.max(1, (ttlSeconds + 59) / 60);
                    throw new BizException(AdminErrorCode.ACCOUNT_LOCKED, minutes);
                }
            } catch (NumberFormatException ignored) {
                // 计数被外部写成非数字，视为未锁定，不影响登录
                redisTemplate.delete(key);
            }
        }
        if (AdminUser.STATUS_LOCKED.equals(user.getStatus())) {
            throw new BizException(AdminErrorCode.ACCOUNT_LOCKED,
                    properties.getAdmin().getLoginFailLockMinutes());
        }
    }

    // ==================== 响应组装 ====================

    private LoginResponse toResponse(AdminProfile profile, String token) {
        AdminInfoDto info = new AdminInfoDto(
                profile.getId(), profile.getUsername(), profile.getNickname(),
                profile.getRealName(), profile.getAvatarUrl(),
                profile.isSuper(), profile.isNeedChangePwd());
        return new LoginResponse(token, "Bearer", tokenProvider.ttl().getSeconds(),
                info, profile.getRoles(), profile.getPerms(), profile.getMenus());
    }
}
