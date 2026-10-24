package com.manzhan.domain.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.manzhan.common.constant.RedisPrefix;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.crypto.SensitiveCrypto;
import com.manzhan.domain.user.entity.Realname;
import com.manzhan.domain.user.entity.User;
import com.manzhan.domain.user.error.CUserErrorCode;
import com.manzhan.domain.user.mapper.RealnameMapper;
import com.manzhan.domain.user.mapper.UserMapper;
import com.manzhan.domain.user.model.LoginResult;
import com.manzhan.domain.user.model.UserProfileView;
import com.manzhan.domain.user.model.UserViewMapper;
import com.manzhan.domain.user.model.WxLoginCommand;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * C 端用户账号领域服务（API-C-001 登录 / 003 资料 / 004 更新资料，ME-007）。
 *
 * <p><b>与 {@code UserAdminService} 的边界（ARCHITECTURE-C-EXPANSION §A.3 硬裁决）</b>：
 * 管理端那套是「后台管用户」（封禁、实名稽核、按 openid 查人），本类是
 * 「C 端用户自己用」（登录 upsert、看自己的资料、改自己的昵称头像）。
 * 两者<b>语义相反</b>，因此一个方法签名都不复用、互相不调用。
 *
 * <p><b>不读 SecurityContextHolder</b>：{@code userId} 一律由 Controller 解析后传入
 * （ARCHITECTURE-C-EXPANSION Part G「鉴权」第 4 条）。
 *
 * <p><b>登录幂等口径</b>：{@code uk_user_openid} 保证一个 openid 一行；
 * 重复登录只更新 {@code last_login_at}，<b>不重复注册</b>（这是「反复联调同一账号」的前提）。
 */
@Service
public class UserAccountService {

    /** 用户展示 ID 前缀（契约示例 {@code 27435518445}） */
    private static final String USER_NO_PREFIX = "27";

    /** 用户展示 ID 长度（{@code user_no VARCHAR(20)}，留足余量） */
    private static final int USER_NO_LENGTH = 11;

    /**
     * 手机号摘要的域标识（同一明文在不同业务域下摘要不同，避免跨库碰撞比对）。
     *
     * <p>2026-10-24 起指向 {@link SensitiveCrypto#HASH_DOMAIN_PHONE}（值为 {@code "phone"}）：
     * 本类的 {@code bindPhone} 是 {@code user.phone_hash} 的<b>唯一写入点</b>，
     * 常量散落在两处时任何人都可能只改一处，导致手机号检索静默失效。
     */
    private static final String PHONE_HASH_DOMAIN = SensitiveCrypto.HASH_DOMAIN_PHONE;

    /** 报名提醒设置的 Redis TTL（与「订阅授权一次性」语义匹配，不设永久） */
    private static final java.time.Duration REMIND_TTL = java.time.Duration.ofDays(180);

    private final UserMapper userMapper;
    private final RealnameMapper realnameMapper;
    private final SensitiveCrypto sensitiveCrypto;
    private final StringRedisTemplate redisTemplate;

    public UserAccountService(UserMapper userMapper,
                              RealnameMapper realnameMapper,
                              SensitiveCrypto sensitiveCrypto,
                              StringRedisTemplate redisTemplate) {
        this.userMapper = userMapper;
        this.realnameMapper = realnameMapper;
        this.sensitiveCrypto = sensitiveCrypto;
        this.redisTemplate = redisTemplate;
    }

    // ==================== 登录（依赖微信，桩可跑通） ====================

    /**
     * API-C-001：微信登录（按 openid upsert）。
     *
     * <p><b>注意</b>：本方法只负责「拿到 openid 之后的账号 upsert」，
     * {@code code2Session} 由 Controller 调 {@code WxAuthProvider} 完成后再传 openid 进来
     * —— 这样本类不依赖微信接口类型，换真实实现零改动。
     *
     * <p>新用户初始值：{@code status = NORMAL}、{@code realname_verified = 0}、
     * {@code register_source = MINIAPP}。
     *
     * @param openid  微信 openid（非空，由 Controller 保证）
     * @param unionid 微信 unionid（可空）
     * @return 登录结果（含是否新用户）
     * @throws BizException 账号已封禁（40012）/ 已注销（40013）
     */
    @Transactional
    public LoginResult loginByOpenid(String openid, String unionid) {
        if (openid == null || openid.isBlank()) {
            throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
        }
        User existing = findByOpenid(openid);
        LocalDateTime now = LocalDateTime.now();

        if (existing == null) {
            User created = new User();
            created.setOpenid(openid);
            created.setUnionid(unionid);
            created.setUserNo(generateUserNo());
            created.setStatus(User.STATUS_NORMAL);
            created.setRealnameVerified(false);
            created.setRegisterSource(RegisterSource.MINIAPP);
            created.setLastLoginAt(now);
            created.setCreatedBy(null);
            userMapper.insert(created);
            return new LoginResult(created.getId(), created.getUserNo(), openid, true,
                    false, UserViewMapper.toProfileView(created, 0L));
        }

        // 已注册：只刷新登录时间与 unionid（unionid 可能后补），其余字段不动
        existing.setLastLoginAt(now);
        if (unionid != null && !unionid.isBlank() && !unionid.equals(existing.getUnionid())) {
            existing.setUnionid(unionid);
        }
        userMapper.updateById(existing);
        requireUsable(existing);

        long realnameCount = countRealnames(existing.getId());
        return new LoginResult(existing.getId(), existing.getUserNo(), openid, false,
                UserViewMapper.realnameVerified(existing),
                UserViewMapper.toProfileView(existing, realnameCount));
    }

    /**
     * API-C-001 的 provider 无关入口：只做参数校验，实际登录请调 {@link #loginByOpenid}。
     *
     * <p>存在的意义是把「登录前置校验」显式化，避免 Controller 里散落 openid 的空判断。
     *
     * @param command 登录命令（openid + unionid）
     */
    public LoginResult login(WxLoginCommand command) {
        if (command == null || command.openid() == null || command.openid().isBlank()) {
            throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
        }
        return loginByOpenid(command.openid(), command.unionid());
    }

    // ==================== 资料（API-C-003 / 004） ====================

    /** API-C-003：当前用户资料。 */
    public UserProfileView profile(Long userId) {
        User user = requireUser(userId);
        return UserViewMapper.toProfileView(user, countRealnames(userId));
    }

    /**
     * API-C-004：更新资料（仅昵称与头像可改）。
     *
     * <p><b>刻意不允许改的字段</b>：{@code userNo}（展示 ID）、{@code openid}、
     * {@code status}、{@code realnameVerified} —— 前两者是身份，后两者是审核结论，
     * 任何一项可由 C 端改写都会让「一证一票」「封禁生效」失效。
     *
     * @param nickname  新昵称（null 表示不改）；长度 ≤ 64
     * @param avatarUrl 新头像（null 表示不改）；长度 ≤ 512
     * @return 更新后的资料视图
     * @throws BizException 40015（昵称或头像不合法）
     */
    @Transactional
    public UserProfileView updateProfile(Long userId, String nickname, String avatarUrl) {
        User user = requireUser(userId);
        boolean changed = false;
        if (nickname != null) {
            String trimmed = nickname.trim();
            if (trimmed.isEmpty() || trimmed.length() > 64) {
                throw new BizException(CUserErrorCode.PROFILE_INVALID);
            }
            user.setNickname(trimmed);
            changed = true;
        }
        if (avatarUrl != null) {
            String trimmed = avatarUrl.trim();
            if (trimmed.isEmpty() || trimmed.length() > 512) {
                throw new BizException(CUserErrorCode.PROFILE_INVALID);
            }
            user.setAvatarUrl(trimmed);
            changed = true;
        }
        if (changed) {
            user.setUpdatedBy(userId);
            userMapper.updateById(user);
        }
        return UserViewMapper.toProfileView(user, countRealnames(userId));
    }

    // ==================== 实名前置（供下单 / 支付 / 报名 / 通行证 / 转让复用） ====================

    /**
     * 购票类操作的前置校验：必须已完成实名（BR-BUY-001）。
     *
     * <p>{@code user.realname_verified} 是冗余字段，本方法同时<b>兜底核对实名条数</b>：
     * 若冗余位为 1 但实际一条实名都没有（数据不一致），以实际条数为准并按未实名拦截 ——
     * 否则会带着空实名进入下单，出票时才炸。
     *
     * @throws BizException 40110（未完成实名）
     */
    public void requireRealnameVerified(Long userId) {
        User user = requireUser(userId);
        if (countRealnames(userId) > 0) {
            return;
        }
        if (Boolean.TRUE.equals(user.getRealnameVerified())) {
            // 冗余位与实际不一致：以实际为准，并顺手修正冗余位，避免长期误导前端
            user.setRealnameVerified(false);
            user.setUpdatedBy(userId);
            userMapper.updateById(user);
        }
        throw new BizException(CUserErrorCode.REALNAME_REQUIRED);
    }

    /** 账号是否可交易（NORMAL 才可，BR-BUY-015）。 */
    public void requireTradeAllowed(Long userId) {
        User user = requireUser(userId);
        requireUsable(user);
    }

    /** 用户是否存在；不存在抛 40001（对外不暴露「用户不存在」，避免账号枚举）。 */
    /**
     * API-C-117：绑定手机号（密文存储）。
     *
     * <p><b>为什么存三份</b>：
     * <ul>
     *   <li>{@code phoneCipher} —— AES 密文，唯一可还原的来源（客服联系用户时用）；</li>
     *   <li>{@code phoneHash} —— 加盐摘要，用于「查这个号是否已注册」而不必解密；</li>
     *   <li>{@code phoneMask} —— 脱敏串，页面上直接展示。</li>
     * </ul>
     * 只存明文是合规事故，只存哈希则客服联系不上用户 —— 三者缺一不可。
     *
     * <p><b>本方法不调用微信</b>：明文手机号由调用方（api-c 侧）经
     * {@code WxAuthProvider#getPhoneNumber} 取得后传入 ——
     * 微信能力只在 C 端有实现，共享层注入会让 api-admin 启动失败。
     *
     * @param plainPhone 明文手机号
     * @return 脱敏后的手机号
     */
    @Transactional(rollbackFor = Exception.class)
    public String bindPhone(Long userId, String plainPhone) {
        if (plainPhone == null || plainPhone.isBlank()) {
            throw new BizException(CUserErrorCode.PROFILE_INVALID);
        }
        String phone = plainPhone.trim();
        User user = requireUser(userId);
        user.setPhoneCipher(sensitiveCrypto.encrypt(phone));
        user.setPhoneHash(sensitiveCrypto.hash(phone, PHONE_HASH_DOMAIN));
        user.setPhoneMask(maskPhone(phone));
        userMapper.updateById(user);
        return user.getPhoneMask();
    }

    /**
     * API-C-118：账号注销（合规预留）。
     *
     * <p><b>只置 {@code CANCELLED}、不删数据</b>：订单、票券、退款记录承载财务与举证义务，
     * 物理删除会让「已退款却查不到单」这类争议无从追溯。注销的语义是
     * 「停止使用该账号」，不是「让这个人的历史凭空消失」。
     *
     * <p>幂等：已注销时直接返回，不报错（前端可能重复提交）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void cancelAccount(Long userId) {
        User user = requireUser(userId);
        if (User.STATUS_CANCELLED.equals(user.getStatus())) {
            return;
        }
        user.setStatus(User.STATUS_CANCELLED);
        userMapper.updateById(user);
    }

    /**
     * API-C-105：报名进度提醒设置（订阅消息授权状态记录）。
     *
     * <p><b>为什么存 Redis 而不是给 user 表加列</b>：这是「订阅消息授权状态」，
     * 而微信的订阅授权本身是<b>一次性、易失</b>的（一次授权只覆盖一次推送）。
     * 固化为表的一列会让人误以为「设置一次永久有效」，与微信真实语义不符。
     * 用 Redis 并带 TTL，语义诚实，也免去一次数据库迁移。
     *
     * <p>Redis 不可用时<b>抛错而非静默成功</b>：设置类操作静默失败会让用户
     * 「以为开了提醒、其实没开」，比明确报错更糟。
     */
    public boolean setSignupRemind(Long userId, boolean enabled) {
        redisTemplate.opsForValue().set(signupRemindKey(userId), enabled ? "1" : "0", REMIND_TTL);
        return enabled;
    }

    /** 报名进度提醒是否已开启（未设置过视为未开启）。 */
    public boolean signupRemind(Long userId) {
        return "1".equals(redisTemplate.opsForValue().get(signupRemindKey(userId)));
    }

    private String signupRemindKey(Long userId) {
        return RedisPrefix.c("user:" + userId + ":signup-remind");
    }

    /** 手机号脱敏：138****8000（长度不足时整体打码）。 */
    private static String maskPhone(String phone) {
        if (phone.length() < 7) {
            return "***";
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    public User requireUser(Long userId) {
        User user = userId == null ? null : userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(CUserErrorCode.WX_LOGIN_FAILED);
        }
        return user;
    }

    /** 用户实名条数（供资料视图与下单前置共用）。 */
    public long countRealnames(Long userId) {
        return realnameMapper.selectCount(
                new LambdaQueryWrapper<Realname>().eq(Realname::getUserId, userId));
    }

    /** 按 openid 查用户（可为 null）。 */
    public User findByOpenid(String openid) {
        return userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getOpenid, openid));
    }

    /** 按 openid 批量查（管理端联调用；C 端不调用）。 */
    public List<User> listByOpenids(List<String> openids) {
        if (openids == null || openids.isEmpty()) {
            return List.of();
        }
        return userMapper.selectList(new LambdaQueryWrapper<User>().in(User::getOpenid, openids));
    }

    // ==================== 内部工具 ====================

    /** 账号可用性：BANNED → 40012，CANCELLED → 40013。 */
    private void requireUsable(User user) {
        if (User.STATUS_BANNED.equals(user.getStatus())) {
            throw new BizException(CUserErrorCode.ACCOUNT_BANNED);
        }
        if (User.STATUS_CANCELLED.equals(user.getStatus())) {
            throw new BizException(CUserErrorCode.ACCOUNT_CANCELLED);
        }
    }

    /**
     * 生成用户展示 ID：11 位数字串（前缀 {@code 27} + 时间戳 + 随机位）。
     *
     * <p>{@code uk_user_no} 是唯一索引，碰撞时由本方法重试最多 3 次；
     * 仍失败则抛错让用户重试 —— 概率极低（10^8 量级空间 + 时间戳前缀）。
     */
    private String generateUserNo() {
        for (int attempt = 0; attempt < 3; attempt++) {
            String candidate = USER_NO_PREFIX
                    + String.format("%09d", System.currentTimeMillis() % 1_000_000_000L)
                    + (int) (Math.random() * 10);
            String normalized = candidate.substring(0, Math.min(candidate.length(), USER_NO_LENGTH));
            if (userMapper.selectCount(
                    new LambdaQueryWrapper<User>().eq(User::getUserNo, normalized)) == 0L) {
                return normalized;
            }
        }
        throw new BizException(50000, "用户注册失败，请重试");
    }

    /** 注册来源常量（避免裸字符串散落）。 */
    public static final class RegisterSource {
        /** 微信小程序 */
        public static final String MINIAPP = "MINIAPP";

        private RegisterSource() {
        }
    }
}