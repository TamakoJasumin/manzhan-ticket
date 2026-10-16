package com.manzhan.domain.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.manzhan.common.config.CommonProperties;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.crypto.SensitiveCrypto;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import com.manzhan.domain.user.entity.Realname;
import com.manzhan.domain.user.entity.User;
import com.manzhan.domain.user.error.CUserErrorCode;
import com.manzhan.domain.user.mapper.RealnameMapper;
import com.manzhan.domain.user.mapper.UserMapper;
import com.manzhan.domain.user.model.RealnameAddCommand;
import com.manzhan.domain.user.model.RealnameView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;

/**
 * C 端实名领域服务（API-C-028 / 029 / 030，ME-008）。
 *
 * <p><b>与 {@code UserAdminService#revealRealname} 的边界（§A.3 硬裁决）</b>：
 * 管理端那套是「后台查明文 + 留审计」，本类是「本人查看自己的脱敏列表 / 新增 / 删除」。
 * 两者语义<b>相反</b>（一个要明文、一个禁止出明文），故不复用、不互相调用。
 * 密文的编解码统一走 {@link SensitiveCrypto}，保证两端对同一列的解读完全一致。
 *
 * <p><b>三条业务规则的落点</b>：
 * <ul>
 *   <li>BR-RN-001：证件类型本期仅 {@code ID_CARD}；</li>
 *   <li>BR-RN-002：18 位正则 + <b>GB 11643-1999 加权模 11 校验位</b> + 出生日期合法性；</li>
 *   <li>BR-RN-004：证件号<b>全局唯一</b>（跨用户），冲突返回 40102。</li>
 * </ul>
 *
 * <p><b>数量上限</b>：{@code realname.max_count = 5}（§10.1 第 27 项，冻结值），
 * 读 {@link CommonProperties#getC()} 而非写死常量。
 */
@Service
public class RealnameUserService {

    /** 身份证号格式（BR-RN-002 契约给定正则，18 位含校验位） */
    private static final Pattern ID_CARD_PATTERN = Pattern.compile(
            "^[1-9]\\d{5}(18|19|20)\\d{2}(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])\\d{3}[\\dXx]$");

    /** 姓名格式：2–30 字符，中文 / 字母 / 间隔号 ·（BR-RN-003） */
    private static final Pattern NAME_PATTERN = Pattern.compile("^[\\u4e00-\\u9fa5A-Za-z·]{2,30}$");

    /**
     * GB 11643-1999 加权因子（前 17 位）。
     *
     * <p>与 {@code mod 11} 校验位配合：{@code Σ(digit[i] * WEIGHT[i]) % 11} 的结果
     * 映射到校验码字符表 {@code "10X98765432"} 的对应下标。
     */
    private static final int[] ID_CARD_WEIGHTS = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};

    /** GB 11643-1999 校验码字符表（余数 0→'1', 1→'0', 2→'X' …） */
    private static final char[] ID_CARD_CHECK_CHARS = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};

    private final RealnameMapper realnameMapper;
    private final UserMapper userMapper;
    private final TicketMapper ticketMapper;
    private final SensitiveCrypto crypto;
    private final CommonProperties properties;

    public RealnameUserService(RealnameMapper realnameMapper,
                               UserMapper userMapper,
                               TicketMapper ticketMapper,
                               SensitiveCrypto crypto,
                               CommonProperties properties) {
        this.realnameMapper = realnameMapper;
        this.userMapper = userMapper;
        this.ticketMapper = ticketMapper;
        this.crypto = crypto;
        this.properties = properties;
    }

    // ==================== 查询（API-C-028，全部脱敏） ====================

    /**
     * API-C-028：我的实名列表（<b>只返回 mask 字段</b>）。
     *
     * @param userId  当前用户
     * @param idType  证件类型筛选（null / 空白视为全部）
     * @return 实名列表，按「默认优先、创建时间倒序」
     */
    public List<RealnameView> list(Long userId, String idType) {
        LambdaQueryWrapper<Realname> wrapper = new LambdaQueryWrapper<Realname>()
                .eq(Realname::getUserId, userId)
                .orderByDesc(Realname::getIsDefault)
                .orderByDesc(Realname::getCreatedAt)
                .orderByDesc(Realname::getId);
        if (idType != null && !idType.isBlank()) {
            wrapper.eq(Realname::getIdType, idType.trim());
        }
        return realnameMapper.selectList(wrapper).stream()
                .map(entity -> RealnameView.of(entity, isDeletable(entity)))
                .toList();
    }

    /** 单条实名（归属校验失败按「不存在」处理，避免越权探测）。 */
    public RealnameView detail(Long userId, Long realnameId) {
        Realname entity = requireOwned(userId, realnameId);
        return RealnameView.of(entity, isDeletable(entity));
    }

    // ==================== 新增（API-C-029） ====================

    /**
     * API-C-029：新增实名（<b>加密 + 校验位 + 唯一性去重</b>）。
     *
     * <p>落库三列：{@code *_cipher}（AES-GCM，唯一可还原来源）/
     * {@code id_card_hash}（HMAC-SHA256，唯一约束与限购累计）/{@code *_mask}（展示）。
     * 明文仅在方法内存活，<b>不落库、不写日志</b>。
     *
     * <p><b>全局唯一</b>（BR-RN-004）：按 {@code id_card_hash} 跨用户查，
     * 命中即 40102；同用户重复添加同一证件号同样拦截（{@code uk_realname_user_id_card} 兜底）。
     *
     * @return 新增后的脱敏视图
     * @throws BizException 40101（格式/校验位）/ 40102（已绑定）/ 40103（超上限）/ 40105（姓名）/ 40106（证件类型）
     */
    @Transactional
    public RealnameView add(Long userId, RealnameAddCommand command) {
        if (command == null) {
            throw new BizException(CUserErrorCode.REALNAME_NAME_INVALID);
        }
        // 1. 证件类型（BR-RN-001）
        String idType = command.idType() == null || command.idType().isBlank()
                ? RealnameAddCommand.ID_TYPE_ID_CARD : command.idType().trim();
        if (!RealnameAddCommand.ID_TYPE_ID_CARD.equals(idType)) {
            throw new BizException(CUserErrorCode.ID_TYPE_UNSUPPORTED);
        }

        // 2. 数量上限（§10.1 第 27 项 realname.max_count = 5）
        long existingCount = realnameMapper.selectCount(
                new LambdaQueryWrapper<Realname>().eq(Realname::getUserId, userId));
        if (existingCount >= properties.getC().getRealname().getMaxCount()) {
            throw new BizException(CUserErrorCode.REALNAME_COUNT_EXCEEDED,
                    properties.getC().getRealname().getMaxCount());
        }

        // 3. 姓名格式（BR-RN-003）
        String realName = command.realName() == null ? "" : command.realName().trim();
        if (!NAME_PATTERN.matcher(realName).matches()) {
            throw new BizException(CUserErrorCode.REALNAME_NAME_INVALID);
        }

        // 4. 证件号格式 + 校验位 + 出生日期（BR-RN-002）
        String normalizedIdCard = SensitiveCrypto.normalizeIdCard(command.idCardNo());
        if (normalizedIdCard == null || !ID_CARD_PATTERN.matcher(normalizedIdCard).matches()
                || !validIdCardCheckDigit(normalizedIdCard)) {
            throw new BizException(CUserErrorCode.ID_CARD_FORMAT_INVALID);
        }
        if (!validBirthDate(normalizedIdCard)) {
            throw new BizException(CUserErrorCode.ID_CARD_FORMAT_INVALID);
        }

        // 5. 全局唯一（BR-RN-004）：按 hash 跨用户查，命中即冲突
        String idCardHash = crypto.hash(normalizedIdCard, SensitiveCrypto.HASH_DOMAIN_ID_CARD);
        Long duplicated = realnameMapper.selectCount(
                new LambdaQueryWrapper<Realname>().eq(Realname::getIdCardHash, idCardHash));
        if (duplicated != null && duplicated > 0) {
            throw new BizException(CUserErrorCode.ID_CARD_ALREADY_BOUND);
        }

        // 6. 落库（明文在此刻才被加密，之后不再持有明文引用）
        Realname entity = new Realname();
        entity.setUserId(userId);
        entity.setRealNameCipher(crypto.encrypt(realName));
        entity.setRealNameMask(SensitiveCrypto.maskName(realName));
        entity.setIdType(idType);
        entity.setIdCardCipher(crypto.encrypt(normalizedIdCard));
        entity.setIdCardHash(idCardHash);
        entity.setIdCardMask(SensitiveCrypto.maskIdCard(normalizedIdCard));
        entity.setVerifyStatus(VerifyStatus.UNVERIFIED);
        entity.setCreatedBy(userId);
        entity.setUpdatedBy(userId);
        boolean isDefault = Boolean.TRUE.equals(command.isDefault());
        entity.setIsDefault(isDefault);

        realnameMapper.insert(entity);

        // 7. 首条自动成为默认实名（否则下单时前端无从预选）
        if (isDefault || existingCount == 0) {
            markDefault(userId, entity.getId());
        }
        // 8. 同步 user.realname_verified（新增即视为已完成实名登记，
        //    「核验通过」是三方核验维度的事，本期 UNVERIFIED 也允许购票）
        syncRealnameVerified(userId);

        return RealnameView.of(entity, isDeletable(entity));
    }

    // ==================== 删除（API-C-030） ====================

    /**
     * API-C-030：删除实名（逻辑删除）。
     *
     * <p><b>引用校验（BR-RN-012）</b>：存在票券引用即不可删。
     * 判定口径 = {@code count(ticket where realname_id = ?)}；
     * 订单表不绑实名（实名只落票级，见 ARCHITECTURE.md（数据模型篇） 8.3 C3），故不查 {@code order}。
     *
     * @return 删除后剩余条数
     * @throws BizException 40104（已用于购票）/ 40111（不存在或无权访问）
     */
    @Transactional
    public long delete(Long userId, Long realnameId) {
        Realname entity = requireOwned(userId, realnameId);
        if (!isDeletable(entity)) {
            throw new BizException(CUserErrorCode.REALNAME_IN_USE);
        }
        realnameMapper.deleteById(entity.getId());
        long remain = realnameMapper.selectCount(
                new LambdaQueryWrapper<Realname>().eq(Realname::getUserId, userId));
        // 默认实名被删后，把剩余最老的一条提为默认，避免前端无默认值可选
        if (Boolean.TRUE.equals(entity.getIsDefault()) && remain > 0) {
            Realname next = realnameMapper.selectOne(new LambdaQueryWrapper<Realname>()
                    .eq(Realname::getUserId, userId)
                    .orderByAsc(Realname::getCreatedAt)
                    .orderByAsc(Realname::getId)
                    .last("LIMIT 1"));
            if (next != null) {
                markDefault(userId, next.getId());
            }
        }
        syncRealnameVerified(userId);
        return remain;
    }

    // ==================== 供其他 C 端服务复用的读取能力 ====================

    /**
     * 取归属当前用户的实名实体（含密文，供下单时写票级快照使用）。
     *
     * @throws BizException 40111（不存在 / 无权访问）—— 一律同码，避免通过错误码探测他人实名是否存在
     */
    public Realname requireOwned(Long userId, Long realnameId) {
        Realname entity = realnameId == null ? null : realnameMapper.selectById(realnameId);
        if (entity == null || !userId.equals(entity.getUserId())) {
            throw new BizException(CUserErrorCode.REALNAME_NOT_FOUND);
        }
        return entity;
    }

    /** 实名是否已被票券引用（决定可否删除）。 */
    public boolean isDeletable(Realname entity) {
        if (entity == null || entity.getId() == null) {
            return false;
        }
        Long used = ticketMapper.selectCount(
                new LambdaQueryWrapper<Ticket>().eq(Ticket::getRealnameId, entity.getId()));
        return used == null || used == 0L;
    }

    /**
     * 实名是否已被<b>该用户</b>的票券使用（转让领取 / 下单绑定时的辅助判断）。
     *
     * @param userId     票券持有人
     * @param realnameId 实名 id
     */
    public boolean anyUsedByTicket(Long userId, Long realnameId) {
        if (realnameId == null) {
            return false;
        }
        Long count = ticketMapper.selectCount(new LambdaQueryWrapper<Ticket>()
                .eq(Ticket::getUserId, userId)
                .eq(Ticket::getRealnameId, realnameId));
        return count != null && count > 0;
    }

    /** 标记最近一次使用时间（出票时调用，便于用户判断哪条实名常用）。 */
    public void touchLastUsed(Long realnameId) {
        if (realnameId == null) {
            return;
        }
        realnameMapper.update(null, new LambdaUpdateWrapper<Realname>()
                .eq(Realname::getId, realnameId)
                .set(Realname::getLastUsedAt, LocalDateTime.now()));
    }

    /** 查用户全部实名实体（含密文；仅供内部出票链路使用，<b>不得直接出网</b>）。 */
    public List<Realname> listEntities(Long userId) {
        return realnameMapper.selectList(
                new LambdaQueryWrapper<Realname>().eq(Realname::getUserId, userId));
    }

    // ==================== 内部工具 ====================

    /** 把指定实名置为默认（同用户其余全部取消）。 */
    private void markDefault(Long userId, Long realnameId) {
        realnameMapper.update(null, new LambdaUpdateWrapper<Realname>()
                .eq(Realname::getUserId, userId)
                .set(Realname::getIsDefault, false));
        realnameMapper.update(null, new LambdaUpdateWrapper<Realname>()
                .eq(Realname::getId, realnameId)
                .eq(Realname::getUserId, userId)
                .set(Realname::getIsDefault, true));
    }

    /**
     * 同步 {@code user.realname_verified} 冗余位。
     *
     * <p>口径：名下至少有一条未逻辑删除的实名即为「已完成实名」（BR-BUY-001 只要求「已实名登记」，
     * 不要求三方核验通过）。
     */
    private void syncRealnameVerified(Long userId) {
        long count = realnameMapper.selectCount(
                new LambdaQueryWrapper<Realname>().eq(Realname::getUserId, userId));
        User user = userMapper.selectById(userId);
        if (user == null) {
            return;
        }
        boolean verified = count > 0;
        if (verified != Boolean.TRUE.equals(user.getRealnameVerified())) {
            user.setRealnameVerified(verified);
            user.setUpdatedBy(userId);
            userMapper.updateById(user);
        }
    }

    /**
     * GB 11643-1999 加权模 11 校验位验证。
     *
     * @param idCardNo 已规范化为大写的 18 位证件号
     * @return 校验位是否正确
     */
    private boolean validIdCardCheckDigit(String idCardNo) {
        int sum = 0;
        for (int i = 0; i < ID_CARD_WEIGHTS.length; i++) {
            sum += (idCardNo.charAt(i) - '0') * ID_CARD_WEIGHTS[i];
        }
        char expected = ID_CARD_CHECK_CHARS[sum % 11];
        return idCardNo.charAt(17) == expected;
    }

    /**
     * 出生日期合法性（第 7–14 位 {@code yyyyMMdd}）。
     *
     * <p>正则只保证「形状」合法（月份 01–12、日 01–31），2 月 31 日这类仍需真实日历校验，
     * 否则 {@code LocalDate.of} 会抛异常而不是给出业务错误码。
     */
    private boolean validBirthDate(String idCardNo) {
        try {
            int year = Integer.parseInt(idCardNo.substring(6, 10));
            int month = Integer.parseInt(idCardNo.substring(10, 12));
            int day = Integer.parseInt(idCardNo.substring(12, 14));
            java.time.LocalDate.of(year, month, day);
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /**
     * 实名校验状态常量（{@code realname.verify_status}）。
     *
     * <p>本期不做三方核验，故新增后恒为 {@link #UNVERIFIED}；
     * 保留三值以对齐表列取值全集，后续接入核验渠道时直接使用。
     */
    public static final class VerifyStatus {
        /** 未校验（本期默认值） */
        public static final String UNVERIFIED = "UNVERIFIED";

        /** 校验通过 */
        public static final String VERIFIED = "VERIFIED";

        /** 校验失败 */
        public static final String FAILED = "FAILED";

        private VerifyStatus() {
        }
    }
}