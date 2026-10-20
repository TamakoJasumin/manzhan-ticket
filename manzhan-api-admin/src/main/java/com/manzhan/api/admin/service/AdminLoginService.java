package com.manzhan.api.admin.service;

import com.manzhan.api.admin.dto.auth.AdminInfoDto;
import com.manzhan.api.admin.dto.auth.LoginRequest;
import com.manzhan.api.admin.dto.auth.LoginResponse;
import com.manzhan.api.admin.dto.auth.RefreshTokenResponse;
import com.manzhan.api.admin.config.AppReleaseProperties;
import com.manzhan.api.admin.security.AdminTokenStore;
import com.manzhan.api.admin.security.DeviceInfo;
import com.manzhan.api.admin.security.JwtTokenProvider;
import com.manzhan.common.config.CommonProperties;
import com.manzhan.common.constant.RedisPrefix;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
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
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 登录编排：验证码 → 锁定检查 → 账号状态 → 口令 → 签发令牌 → 写日志。
 *
 * <p><b>为什么这层放在 Web 模块而不是 domain</b>：本流程依赖 Redis（失败计数、令牌存储）
 * 与 JWT（签发），属于接入层技术细节；domain 只提供「口令校验 / 身份视图 / 日志落库」
 * 这类与框架无关的能力（{@link AdminAuthService}）。
 *
 * <p><b>多会话模型</b>（放宽单点登录改造）：每次登录生成一个随机 {@code sid}，
 * access token 与 refresh token 共用该 sid 绑定到同一会话；普通的新登录**不再顶掉**
 * 旧会话，多端 / 多标签页同时在线互不影响。旧 token 失效仅剩两种入口：
 * 显式登出（{@code logout}，只吊销当前会话）与改密 / 停用 / 重置密码
 * （{@code revokeAllSessions}，吊销该账号全部会话）。
 *
 * <p><b>refresh token</b>：JWT 形态（{@code typ=REFRESH}）+ Redis 吊销列表
 * （{@code admin:refresh:{adminId}:{sid}}）。{@code refresh()} 采用**轮换**：
 * 每次刷新都换新 sid、下发新 refreshToken，旧的 access + refresh 一并作废，
 * 降低泄露后的重放窗口。
 *
 * <p><b>关于账号锁定的实现口径</b>（契约 §3.1 的 {@code 40013} 与 ADM-A01）：
 * <ul>
 *   <li><b>连续失败锁定</b>：走 Redis {@code admin:login:fail:{account}} 自增
 *       （契约明确要求 Redis 计数），达阈值后由 TTL 自动解锁 ——
 *       因此<b>不回写 {@code admin_user.status = LOCKED}</b>。</li>
 *   <li><b>{@code status = LOCKED}</b> 保留给「管理员人工锁定」这一独立语义。</li>
 * </ul>
 */
@Service
public class AdminLoginService {

    private static final Logger log = LoggerFactory.getLogger(AdminLoginService.class);

    /** 刷新接口频控：单 IP 每分钟最多调用次数（契约：按 IP 限流防暴力刷新） */
    private static final int REFRESH_RATE_LIMIT_PER_MINUTE = 30;

    /** 会话元数据里的时间口径（与全站「今日」「场次日期」一致） */
    private static final java.time.ZoneId LOGIN_ZONE =
            java.time.ZoneId.of(com.manzhan.common.constant.GlobalConstants.ZONE_ASIA_SHANGHAI);

    private final CaptchaService captchaService;
    private final AdminAuthService adminAuthService;
    private final AdminTokenStore tokenStore;
    private final JwtTokenProvider tokenProvider;
    private final StringRedisTemplate redisTemplate;
    private final CommonProperties properties;
    private final AppReleaseProperties appReleaseProperties;

    public AdminLoginService(CaptchaService captchaService,
                             AdminAuthService adminAuthService,
                             AdminTokenStore tokenStore,
                             JwtTokenProvider tokenProvider,
                             StringRedisTemplate redisTemplate,
                             CommonProperties properties,
                             AppReleaseProperties appReleaseProperties) {
        this.captchaService = captchaService;
        this.adminAuthService = adminAuthService;
        this.tokenStore = tokenStore;
        this.tokenProvider = tokenProvider;
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.appReleaseProperties = appReleaseProperties;
    }

    /**
     * 登录。成功后签发双令牌并创建独立会话（不顶掉既有会话）。
     *
     * <p><b>★ 强制升级的服务端兜底（APP-01 / 40076）</b>：安卓客户端会在
     * {@code X-App-Version-Code} 里上报 versionCode。低于
     * {@code manzhan.app.android.min-supported-version-code} 时直接以
     * {@link AdminErrorCode#APP_VERSION_UNSUPPORTED} 拒绝，<b>且发生在消费验证码之前</b>
     * ——否则用户的验证码会被白白烧掉，升级完还得重新拉一次。
     *
     * <p><b>不影响 PC</b>：浏览器不带该头 → {@code appVersionCode} 为 {@code null}
     * → 整段跳过。这是刻意设计的「只在客户端声明了版本时才管」，
     * 避免把 Web 端也拖进版本门禁。
     *
     * @param device 终端信息（设备标识 / 名称 / 版本号，均可缺省）
     */
    public LoginResponse login(LoginRequest request, String ip, String userAgent, DeviceInfo device) {
        // ⓪ 客户端版本兜底（必须最先判：验证码是一次性的，不该被一个注定失败的请求消费掉）
        assertAppVersionSupported(device);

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

        // ⑥ 成功：清失败计数 → 组装身份视图 → 签发双令牌 → 建会话 → 回写登录信息与日志
        clearFailCount(request.username());
        AdminProfile profile = adminAuthService.buildProfile(user);
        String sid = UUID.randomUUID().toString();
        String token = tokenProvider.create(profile, sid);
        String refreshToken = tokenProvider.createRefresh(user.getId(), sid);
        // 会话元数据与访问令牌同时写入：设备列表 / 远程下线都靠它定位，
        // 缺了它「踢设备」只能看到一串裸 sid
        java.time.LocalDateTime now = java.time.LocalDateTime.now(LOGIN_ZONE);
        tokenStore.createSession(user.getId(), sid,
                tokenProvider.ttl(), tokenProvider.refreshTtl(),
                new AdminTokenStore.SessionMeta(device == null ? null : device.deviceId(),
                        device == null ? null : device.deviceName(),
                        ip, now, now));
        adminAuthService.markLoginSuccess(user.getId(), ip);
        adminAuthService.writeLoginLog(user.getId(), request.username(),
                AdminLoginLog.TYPE_LOGIN, true, null, ip, userAgent);
        log.info("管理端登录成功 adminId={} username={} ip={}", user.getId(), user.getUsername(), ip);
        return toResponse(profile, token, refreshToken);
    }

    /**
     * 登出。幂等：重复登出直接成功（契约 API-AUTH-03）。
     *
     * <p>只吊销**当前会话**（access + refresh 一并删除）；
     * 同账号其他端的会话不受影响。
     */
    public void logout(Long adminId, String sessionId, String username, String ip, String userAgent) {
        tokenStore.removeSession(adminId, sessionId);
        adminAuthService.writeLoginLog(adminId, username,
                AdminLoginLog.TYPE_LOGOUT, true, null, ip, userAgent);
    }

    /**
     * 刷新令牌（契约第四节）：用 refreshToken 换发新的 access token。
     *
     * <p>错误语义（对齐前端 {@code interceptor.ts}）：
     * <ul>
     *   <li>refreshToken 缺失 / 格式错误 / 非法签名 → {@code 401 + 40001}；</li>
     *   <li>已过期 / 已被吊销（登出、改密、轮换后旧值复用）→ {@code 40015}；</li>
     *   <li>单 IP 频控触发 → {@code 429}。</li>
     * </ul>
     *
     * <p>轮换：换新 sid 并**作废旧会话**（旧 access + 旧 refresh 一并删除），
     * 下发新的双令牌；不触碰该账号其他活跃会话。
     */
    public RefreshTokenResponse refresh(String refreshToken, String ip) {
        assertRefreshRateLimit(ip);

        JwtTokenProvider.RefreshTicket ticket = tokenProvider.parseRefresh(refreshToken);
        if (ticket == null) {
            // 缺失 / 格式错误 / 签名非法 / 用 access token 冒充
            throw new BizException(CommonErrorCode.UNAUTHORIZED);
        }
        Long adminId = ticket.adminId();
        String oldSid = ticket.sessionId();
        if (!tokenStore.hasRefresh(adminId, oldSid)) {
            // 过期 / 登出 / 改密 / 轮换后旧值复用（吊销列表不命中）
            throw new BizException(AdminErrorCode.SESSION_INVALID);
        }

        AdminUser user = adminAuthService.requireById(adminId);
        if (user.isDisabled()) {
            // 停用账号不允许续期，顺带清干净其全部会话
            tokenStore.revokeAll(adminId);
            throw new BizException(AdminErrorCode.SESSION_INVALID);
        }

        AdminProfile profile = adminAuthService.buildProfile(user);
        String newSid = UUID.randomUUID().toString();
        // ★ 先把会话元数据从旧 sid 迁到新 sid，再删旧会话（顺序不能反）：
        //   refresh 每次都会轮换 sid，不迁移的话「续期一次 = 设备列表清空一次」，
        //   而续期是静默的 —— 用户永远不知道为什么设备列表忽然什么都不剩。
        tokenStore.migrateMeta(adminId, oldSid, newSid, tokenProvider.refreshTtl());
        tokenStore.removeSession(adminId, oldSid);
        tokenStore.createSession(adminId, newSid,
                tokenProvider.ttl(), tokenProvider.refreshTtl(), null);
        String token = tokenProvider.create(profile, newSid);
        String newRefreshToken = tokenProvider.createRefresh(adminId, newSid);
        log.info("管理端令牌刷新成功 adminId={} ip={}", adminId, ip);
        return new RefreshTokenResponse(token, tokenProvider.ttl().getSeconds(),
                newRefreshToken, tokenProvider.refreshTtl().getSeconds());
    }

    /**
     * 吊销该账号全部会话（改密 / 管理端重置密码 / 停用账号后的强制下线）。
     * 全部旧 access 与 refresh token 失效，下次请求收到 {@code 40015}。
     */
    public void revokeAllSessions(Long adminId) {
        tokenStore.revokeAll(adminId);
    }

    // ==================== 版本兜底 ====================

    /**
     * 客户端版本兜底校验（APP-01）。
     *
     * <p>三条边界，缺一不可：
     * <ol>
     *   <li>{@code appVersionCode == null}（PC / 老客户端 / 上报非法）→ <b>放行</b>。
     *       把「没上报」当成「版本 0」会把所有 Web 端用户锁死；</li>
     *   <li>{@code minSupportedVersionCode <= 1} → 放行（默认不设门禁）；</li>
     *   <li>低于最低支持版本 → {@code 40076}。</li>
     * </ol>
     */
    private void assertAppVersionSupported(DeviceInfo device) {
        if (device == null || device.appVersionCode() == null) {
            return;
        }
        int min = appReleaseProperties.getMinSupportedVersionCode();
        if (min > 1 && device.appVersionCode() < min) {
            log.warn("拒绝低版本客户端登录 versionCode={} min={}", device.appVersionCode(), min);
            throw new BizException(AdminErrorCode.APP_VERSION_UNSUPPORTED);
        }
    }

    // ==================== 刷新频控 ====================

    /** 单 IP 固定窗口限流：超过阈值抛 {@code 429}。 */
    private void assertRefreshRateLimit(String ip) {
        String key = RedisPrefix.ADMIN_REFRESH_LIMIT + ip;
        Long count = redisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            redisTemplate.expire(key, Duration.ofMinutes(1));
        }
        if (count != null && count > REFRESH_RATE_LIMIT_PER_MINUTE) {
            throw new BizException(AdminErrorCode.TOO_MANY_REQUESTS);
        }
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

    private LoginResponse toResponse(AdminProfile profile, String token, String refreshToken) {
        AdminInfoDto info = new AdminInfoDto(
                profile.getId(), profile.getUsername(), profile.getNickname(),
                profile.getRealName(), profile.getAvatarUrl(),
                profile.isSuper(), profile.isNeedChangePwd());
        return new LoginResponse(token, "Bearer", tokenProvider.ttl().getSeconds(),
                refreshToken, tokenProvider.refreshTtl().getSeconds(),
                info, profile.getRoles(), profile.getPerms(), profile.getMenus());
    }
}
