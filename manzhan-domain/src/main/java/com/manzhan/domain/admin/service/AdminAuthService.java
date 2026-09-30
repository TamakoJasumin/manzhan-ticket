package com.manzhan.domain.admin.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.admin.entity.AdminLoginLog;
import com.manzhan.domain.admin.entity.AdminUser;
import com.manzhan.domain.admin.error.AdminErrorCode;
import com.manzhan.domain.admin.mapper.AdminLoginLogMapper;
import com.manzhan.domain.admin.mapper.AdminUserMapper;
import com.manzhan.domain.admin.model.AdminProfile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 管理员账号的领域服务：口令校验、改密、身份视图组装、登录日志。
 *
 * <p><b>不负责</b>验证码、登录失败计数、令牌签发 —— 那些依赖 Redis 与 JWT，
 * 属于管理端 Web 层职责（见 {@code manzhan-api-admin} 的 AdminLoginService）。
 * 本类保持零 Web 依赖，符合 domain 模块的纪律。
 */
@Service
public class AdminAuthService {

    /** 与 V2 种子数据的 BCrypt strength 保持一致，避免出现两种强度的哈希 */
    private static final int BCRYPT_STRENGTH = 10;

    private static final BCryptPasswordEncoder PASSWORD_ENCODER = new BCryptPasswordEncoder(BCRYPT_STRENGTH);

    /** 新密码复杂度：至少 8 位，且同时含字母与数字（契约 API-AUTH-05） */
    private static final String PASSWORD_PATTERN = "^(?=.*[A-Za-z])(?=.*\\d).{8,}$";

    private final AdminUserMapper adminUserMapper;
    private final AdminLoginLogMapper adminLoginLogMapper;
    private final AdminRbacService adminRbacService;

    public AdminAuthService(AdminUserMapper adminUserMapper,
                            AdminLoginLogMapper adminLoginLogMapper,
                            AdminRbacService adminRbacService) {
        this.adminUserMapper = adminUserMapper;
        this.adminLoginLogMapper = adminLoginLogMapper;
        this.adminRbacService = adminRbacService;
    }

    /** 按账号查（不含已逻辑删除的）。不存在返回 null —— 由调用方决定文案，不在此处抛异常。 */
    public AdminUser findByUsername(String username) {
        return adminUserMapper.selectOne(
                Wrappers.<AdminUser>lambdaQuery().eq(AdminUser::getUsername, username));
    }

    /** 按主键查，不存在则抛 404（契约 {@code 40050}）。 */
    public AdminUser requireById(Long adminId) {
        AdminUser user = adminUserMapper.selectById(adminId);
        if (user == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return user;
    }

    /** 校验明文口令。不匹配抛 {@code 40012}（HTTP 400）。 */
    public void verifyPassword(AdminUser user, String rawPassword) {
        if (rawPassword == null || !PASSWORD_ENCODER.matches(rawPassword, user.getPassword())) {
            throw new BizException(AdminErrorCode.BAD_CREDENTIALS);
        }
    }

    /** 组装登录人完整视图（登录与 profile 共用同一份口径）。 */
    public AdminProfile buildProfile(AdminUser user) {
        boolean isSuper = user.isSuperAdmin();
        AdminProfile profile = new AdminProfile();
        profile.setId(user.getId());
        profile.setUsername(user.getUsername());
        profile.setNickname(user.getNickname());
        profile.setRealName(user.getRealName());
        profile.setAvatarUrl(user.getAvatarUrl());
        profile.setSuper(isSuper);
        profile.setNeedChangePwd(Boolean.TRUE.equals(user.getNeedChangePwd()));
        profile.setRoles(adminRbacService.rolesOf(user.getId()));
        profile.setPerms(adminRbacService.permsOf(user.getId(), isSuper));
        profile.setMenus(adminRbacService.menuTreeOf(user.getId(), isSuper));
        return profile;
    }

    /**
     * 修改本人密码。
     *
     * <p>契约 API-AUTH-05：旧密码须正确；新密码 ≥8 位且含字母与数字；
     * 成功后清空 {@code need_change_pwd}。
     * <p>「其他会话令牌失效」由 Web 层的令牌存储处理（本层只改库）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(Long adminId, String oldPassword, String newPassword) {
        AdminUser user = requireById(adminId);
        verifyPassword(user, oldPassword);
        if (newPassword == null || !newPassword.matches(PASSWORD_PATTERN)) {
            throw new BizException(AdminErrorCode.WEAK_PASSWORD);
        }
        if (PASSWORD_ENCODER.matches(newPassword, user.getPassword())) {
            throw new BizException(40002, "新密码不能与当前密码相同");
        }

        AdminUser update = new AdminUser();
        update.setId(adminId);
        update.setPassword(PASSWORD_ENCODER.encode(newPassword));
        update.setPwdUpdateTime(LocalDateTime.now());
        update.setNeedChangePwd(Boolean.FALSE);
        adminUserMapper.updateById(update);
    }

    /**
     * 修改本人昵称与头像（API-AUTH-07）。
     *
     * <p>只更新 {@code nickname} / {@code avatar_url} 两列，<b>不碰</b>
     * {@code username} / {@code status} / {@code is_super} 与角色关系 —— 本接口
     * 面向「操作自己」，不具备任何账号管理语义（账号管理走
     * {@code PUT /system/admins/{id}}，需 {@code adm:system:admin:update}）。
     *
     * <p>{@code avatarUrl} 为全量提交：传 {@code null} 即清空头像。
     * 注意此处刻意用 {@code LambdaUpdateWrapper} 而非 {@code updateById(entity)}——
     * MyBatis-Plus 对实体字段默认 {@code NOT_NULL} 策略，传 null 的属性会被**静默跳过**，
     * 「清空头像」将永不生效；wrapper 的 {@code set(...)} 是显式 UPDATE 列，null 会被写成 SQL NULL。
     * 代价是 {@code updatedAt} 自动填充失效，故在此手工赋值。
     */
    @Transactional(rollbackFor = Exception.class)
    public void updateOwnProfile(Long adminId, String nickname, String avatarUrl) {
        adminUserMapper.update(null, Wrappers.<AdminUser>lambdaUpdate()
                .eq(AdminUser::getId, adminId)
                .set(AdminUser::getNickname, nickname.trim())
                .set(AdminUser::getAvatarUrl, avatarUrl)
                .set(AdminUser::getUpdatedAt, LocalDateTime.now()));
    }

    /** 登录成功后回写最近登录时间与 IP。 */
    public void markLoginSuccess(Long adminId, String ip) {
        AdminUser update = new AdminUser();
        update.setId(adminId);
        update.setLastLoginTime(LocalDateTime.now());
        update.setLastLoginIp(ip);
        adminUserMapper.updateById(update);
    }

    /**
     * 写登录 / 登出日志（本表仅追加，无逻辑删除）。
     *
     * @param adminUserId 账号不存在时传 null
     */
    public void writeLoginLog(Long adminUserId, String username, String loginType,
                              boolean success, String failReason, String ip, String userAgent) {
        AdminLoginLog entry = new AdminLoginLog();
        entry.setAdminUserId(adminUserId);
        entry.setUsername(username);
        entry.setLoginType(loginType);
        entry.setResult(success ? AdminLoginLog.RESULT_SUCCESS : AdminLoginLog.RESULT_FAIL);
        entry.setFailReason(failReason);
        entry.setIp(ip);
        entry.setUserAgent(userAgent);
        entry.setLoginTime(LocalDateTime.now());
        adminLoginLogMapper.insert(entry);
    }

    /** 本人登录记录（API-AUTH-06，P1），按时间倒序取前 N 条。 */
    public List<AdminLoginLog> recentLoginLogs(Long adminId, int limit) {
        return adminLoginLogMapper.selectList(
                Wrappers.<AdminLoginLog>lambdaQuery()
                        .eq(AdminLoginLog::getAdminUserId, adminId)
                        .orderByDesc(AdminLoginLog::getLoginTime)
                        .last("LIMIT " + Math.min(Math.max(limit, 1), 100)));
    }
}
