package com.manzhan.domain.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.admin.entity.AdminOperationLog;
import com.manzhan.domain.admin.mapper.AdminOperationLogMapper;
import com.manzhan.domain.admin.model.RealnameAuditItem;
import com.manzhan.domain.crypto.SensitiveCrypto;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.mapper.OrderMapper;
import com.manzhan.domain.signup.entity.SignupRecord;
import com.manzhan.domain.signup.mapper.SignupRecordMapper;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import com.manzhan.domain.user.entity.Realname;
import com.manzhan.domain.user.entity.User;
import com.manzhan.domain.user.mapper.RealnameMapper;
import com.manzhan.domain.user.mapper.UserMapper;
import com.manzhan.domain.user.model.RealnameMaskView;
import com.manzhan.domain.user.model.RealnameRevealView;
import com.manzhan.domain.user.model.UserProfileDetail;
import com.manzhan.domain.user.model.UserStatsView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * C 端用户管理领域服务（USER-01 ~ USER-04 / USER-06 / USER-07，ADM-J01 ~ J04 / J06）。
 *
 * <p><b>实名明文查看（USER-03）</b>：设计为「二次授权 + 强审计」接口；
 * 明文解密由 {@link SensitiveCrypto}（AES-256-GCM，密钥 {@code manzhan.crypto.aes-key}）
 * 完成，解密失败（密钥缺失 / 密文损坏）一律 fail-fast。
 *
 * <p><b>封禁（USER-04）</b>：NORMAL ↔ BANNED；封禁即时生效（C 端 JWT 短有效期，
 * 长期拦截依赖登录时 status 校验，见 C 端鉴权）。
 *
 * <p><b>用户详情（USER-02）的三个刻意设计</b>：
 * <ol>
 *   <li><b>用户只查必要列</b>：{@link User} 里带着 openid / 手机号密文等字段，
 *       用 {@code LambdaQueryWrapper#select} 显式限定列，
 *       既避免密文随详情出网，也顺带规避实体字段与实际列名的映射差异。</li>
 *   <li><b>实名走脱敏投影</b>：查出来的 {@link Realname} 在服务内转换成
 *       {@link RealnameMaskView}，密文不越过服务边界。</li>
 *   <li><b>统计用 count 聚合</b>：只读不加锁，且自动排除逻辑删除记录。</li>
 * </ol>
 *
 * <p><b>实名访问审计（USER-06）</b>：数据来源 {@code admin_operation_log}
 * （仅追加、不可删除，符合契约「审计记录不可篡改」）。实名明文查看动作由
 * {@code UserAdminController#reveal} 上的
 * {@code @OperationLog(module = "用户管理", action = "实名明文查看", targetType = "realname")}
 * 自动留痕，因此只需筛选同一组取值。
 * （本组方法原位于 {@code UserProfileService} 与 {@code RealnameAuditService}，
 * 为收口合并而移入本类，逻辑未变。）
 */
@Service
public class UserAdminService {

    /**
     * 审计目标类型 —— 必须与 {@code UserAdminController#reveal} 的
     * {@code @OperationLog(targetType = ...)} 取值完全一致，否则查不到任何记录。
     */
    public static final String AUDIT_TARGET_TYPE = "realname";

    /** 被审计的动作名 —— 同上，与 controller 里的中文动作名对齐。 */
    public static final String AUDIT_ACTION = "实名明文查看";

    /** USER-05 单次导出行数上限（与 ORD-04 一致：超出引导缩小筛选范围） */
    private static final long MAX_EXPORT_ROWS = 20000L;

    /** USER-05 导出行时间格式 */
    private static final DateTimeFormatter EXPORT_DATETIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final UserMapper userMapper;
    private final RealnameMapper realnameMapper;
    private final OrderMapper orderMapper;
    private final TicketMapper ticketMapper;
    private final SignupRecordMapper signupRecordMapper;
    private final AdminOperationLogMapper operationLogMapper;
    private final SensitiveCrypto sensitiveCrypto;

    public UserAdminService(UserMapper userMapper, RealnameMapper realnameMapper,
                            OrderMapper orderMapper, TicketMapper ticketMapper,
                            SignupRecordMapper signupRecordMapper,
                            AdminOperationLogMapper operationLogMapper,
                            SensitiveCrypto sensitiveCrypto) {
        this.userMapper = userMapper;
        this.realnameMapper = realnameMapper;
        this.orderMapper = orderMapper;
        this.ticketMapper = ticketMapper;
        this.signupRecordMapper = signupRecordMapper;
        this.operationLogMapper = operationLogMapper;
        this.sensitiveCrypto = sensitiveCrypto;
    }

    /**
     * USER-01：用户分页（keyword 匹配 userNo/nickname；status 精确）。
     *
     * <p><b>2026-10-24 起列白名单</b>：此前直接 {@code selectPage(wrapper)} 全列查询，
     * 出参是 {@link User} 实体 —— {@code openid / unionid / phone_cipher / phone_hash}
     * 会随响应体明文下发（管理端 web 与安卓值班台都吃这个接口）。
     * 现与 {@link #listForExport} 口径一致：只取展示需要的列，
     * 从<b>取数源头</b>杜绝密文进报文，而不是靠前端不显示。
     *
     * <p>列白名单与 {@code profile(int)} 的详情口径保持一致，避免「列表比详情多出几个字段」
     * 这种更难发现的不一致。
     */
    public Page<User> pageUsers(String keyword, String status, PageQuery query) {
        LambdaQueryWrapper<User> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            wrapper.and(w -> w.like(User::getUserNo, keyword)
                    .or().like(User::getNickname, keyword));
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(User::getStatus, status);
        }
        wrapper.select(User::getId, User::getUserNo, User::getNickname, User::getAvatarUrl,
                User::getPhoneMask, User::getStatus, User::getRealnameVerified,
                User::getRegisterSource, User::getBanReason, User::getBanUntil,
                User::getLastLoginAt, User::getCreatedAt);
        wrapper.orderByDesc(User::getCreatedAt).orderByDesc(User::getId);
        return userMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    public User requireUser(Long id) {
        User user = userMapper.selectById(id);
        if (user == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return user;
    }

    // ==================== USER-05 用户导出（ADM-J05） ====================

    /**
     * USER-05：按列表筛选条件取全部用户（<b>不分页</b>），用于异步导出。
     *
     * <p>筛选与 {@link #pageUsers} 逐一等价（keyword = userNo/nickname 模糊；status 精确），
     * 保证「列表页看到的 = 导出的」。
     *
     * <p><b>字段最小化</b>：显式 {@code select} 白名单列，<b>不取</b> {@code openid / unionid /
     * phone_cipher / phone_hash / ban_reason}，也<b>不 join {@code realname} 表</b>——
     * 从取数源头就杜绝实名明文与密文进入导出链路。
     *
     * @throws BizException 超过 {@code 20000} 行时抛 {@code 40002}（提示缩小范围）
     */
    public List<User> listForExport(String keyword, String status) {
        LambdaQueryWrapper<User> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            wrapper.and(w -> w.like(User::getUserNo, keyword)
                    .or().like(User::getNickname, keyword));
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(User::getStatus, status);
        }
        wrapper.orderByDesc(User::getCreatedAt).orderByDesc(User::getId);
        Long count = userMapper.selectCount(wrapper);
        if (count != null && count > MAX_EXPORT_ROWS) {
            throw new BizException(40002,
                    "导出行数超过上限（" + MAX_EXPORT_ROWS + " 条），请缩小筛选范围后重试");
        }
        wrapper.select(User::getId, User::getUserNo, User::getNickname, User::getPhoneMask,
                User::getStatus, User::getRealnameVerified, User::getRegisterSource,
                User::getLastLoginAt, User::getCreatedAt);
        return userMapper.selectList(wrapper);
    }

    /**
     * USER-05：把用户列表拼成 CSV 行（首行表头 + 每行 9 列白名单）。
     *
     * <p>列：用户ID / 展示ID / 昵称 / 手机号（脱敏）/ 状态 / 是否实名 / 注册来源 / 最近登录 / 注册时间。
     * 手机号取 {@code phone_mask}（脱敏串，非明文）；<b>无任何实名明文、无 openid/unionid/密文</b>。
     * 水印由 {@code ExportTaskService} 统一写入首行。
     */
    public List<List<String>> userExportRows(List<User> users) {
        List<List<String>> rows = new ArrayList<>(users.size() + 1);
        rows.add(List.of("用户ID", "展示ID", "昵称", "手机号", "状态", "是否实名",
                "注册来源", "最近登录", "注册时间"));
        for (User user : users) {
            rows.add(List.of(
                    user.getId() == null ? "" : String.valueOf(user.getId()),
                    nvl(user.getUserNo()),
                    nvl(user.getNickname()),
                    nvl(user.getPhoneMask()),
                    nvl(user.getStatus()),
                    Boolean.TRUE.equals(user.getRealnameVerified()) ? "是" : "否",
                    nvl(user.getRegisterSource()),
                    user.getLastLoginAt() == null ? "" : user.getLastLoginAt().format(EXPORT_DATETIME),
                    user.getCreatedAt() == null ? "" : user.getCreatedAt().format(EXPORT_DATETIME)));
        }
        return rows;
    }

    private String nvl(String value) {
        return value == null ? "" : value;
    }

    /**
     * USER-07：某用户的实名列表（脱敏）。
     *
     * <p><b>2026-10-24 起返回投影而非实体</b>：此前返回 {@code List<Realname>}，
     * 带 {@code real_name_cipher / id_card_cipher / id_card_hash} 三列密文；
     * 管理端 web 与安卓端都只读 mask 字段，改投影是纯收敛、无行为变化。
     * 与 USER-02 详情里的 {@code realnames} 用<b>同一个</b> {@link RealnameMaskView}，
     * 避免两个接口的实名形态不一样。
     */
    public List<RealnameMaskView> realnamesOf(Long userId) {
        requireUser(userId);
        return realnameMapper.selectList(
                        new LambdaQueryWrapper<Realname>()
                                .eq(Realname::getUserId, userId)
                                .orderByDesc(Realname::getIsDefault)
                                .orderByDesc(Realname::getCreatedAt))
                .stream()
                .map(RealnameMaskView::of)
                .toList();
    }

    /** USER-04：封禁 / 解封（NORMAL ↔ BANNED；幂等）。 */
    @Transactional
    public User ban(Long operatorId, Long id, boolean ban, String reason) {
        User user = requireUser(id);
        if (ban) {
            if (user.getStatus() != null && User.STATUS_BANNED.equals(user.getStatus())) {
                return user; // 幂等
            }
            user.setStatus(User.STATUS_BANNED);
            user.setBanReason(reason);
            user.setBanUntil(null); // 永久（限期内解封待运营参数，本期不做时限）
        } else {
            if (!User.STATUS_BANNED.equals(user.getStatus())) {
                return user; // 幂等
            }
            user.setStatus(User.STATUS_NORMAL);
            user.setBanReason(null);
            user.setBanUntil(null);
        }
        user.setUpdatedBy(operatorId);
        userMapper.updateById(user);
        return user;
    }

    /** USER-03 明文可见时长（契约默认 60 秒，前端到时自动遮蔽）。 */
    private static final int REVEAL_EXPIRE_SECONDS = 60;

    /**
     * USER-03：实名明文查看（二次授权 + 审计由 @OperationLog 记录）。
     * 用 {@link SensitiveCrypto#decrypt} 还原姓名 / 证件号密文；
     * 密钥缺失或密文损坏时解密内部 fail-fast（40002），绝不静默返回部分明文。
     */
    public RealnameRevealView revealRealname(Long operatorId, Long userId, Long realnameId) {
        requireUser(userId);
        Realname realname = realnameMapper.selectById(realnameId);
        if (realname == null || !realname.getUserId().equals(userId)) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        // 审计留痕：@OperationLog 已记录（recordParams=false，不含明文）。
        return new RealnameRevealView(
                realname.getId(),
                sensitiveCrypto.decrypt(realname.getRealNameCipher()),
                realname.getIdType(),
                sensitiveCrypto.decrypt(realname.getIdCardCipher()),
                realname.getVerifyStatus(),
                REVEAL_EXPIRE_SECONDS);
    }

    /**
     * USER-02：用户详情概览（基本信息 + 脱敏实名 + 三类统计）。
     *
     * @param userId user.id
     * @throws BizException 记录不存在时抛 {@code 40050}
     */
    public UserProfileDetail profile(Long userId) {
        User user = userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getId, userId)
                .select(User::getId, User::getUserNo, User::getNickname, User::getAvatarUrl,
                        User::getPhoneMask, User::getStatus, User::getBanReason,
                        User::getBanUntil, User::getCreatedAt));
        if (user == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        List<RealnameMaskView> realnames = realnameMapper.selectList(
                        new LambdaQueryWrapper<Realname>()
                                .eq(Realname::getUserId, userId)
                                .orderByDesc(Realname::getIsDefault)
                                .orderByDesc(Realname::getCreatedAt))
                .stream()
                .map(RealnameMaskView::of)
                .toList();
        return new UserProfileDetail(
                user.getId(), user.getUserNo(), user.getNickname(), user.getAvatarUrl(),
                user.getPhoneMask(), user.getStatus(), user.getBanReason(), user.getBanUntil(),
                user.getCreatedAt(), realnames, statsOf(userId));
    }

    /**
     * 订单 / 票券 / 报名三类计数。
     *
     * <p>「有效票」口径：状态为 UNUSED（已付你可入门），既不含已核销 / 已过期，也不含作废票。
     */
    public UserStatsView statsOf(Long userId) {
        long orderCount = orderMapper.selectCount(
                new LambdaQueryWrapper<Order>().eq(Order::getUserId, userId));
        long paidOrderCount = orderMapper.selectCount(
                new LambdaQueryWrapper<Order>()
                        .eq(Order::getUserId, userId)
                        .in(Order::getStatus, Order.STATUS_PAID, Order.STATUS_REFUND_APPLYING,
                                Order.STATUS_REFUNDED, Order.STATUS_COMPLETED));
        long ticketCount = ticketMapper.selectCount(
                new LambdaQueryWrapper<Ticket>().eq(Ticket::getUserId, userId));
        long validTicketCount = ticketMapper.selectCount(
                new LambdaQueryWrapper<Ticket>()
                        .eq(Ticket::getUserId, userId)
                        .eq(Ticket::getStatus, Ticket.STATUS_UNUSED));
        long signupCount = signupRecordMapper.selectCount(
                new LambdaQueryWrapper<SignupRecord>().eq(SignupRecord::getUserId, userId));
        long approvedSignupCount = signupRecordMapper.selectCount(
                new LambdaQueryWrapper<SignupRecord>()
                        .eq(SignupRecord::getUserId, userId)
                        .eq(SignupRecord::getStatus, SignupRecord.STATUS_APPROVED));
        return new UserStatsView(orderCount, paidOrderCount, ticketCount, validTicketCount,
                signupCount, approvedSignupCount);
    }

    /**
     * USER-06：实名访问审计分页。
     *
     * @param adminUsername 操作人账号（模糊）
     * @param operatorId    操作人 admin_user.id（精确）
     * @param targetId      被查看对象主键（切面回填 target_id 后可用，现阶段多为空）
     * @param result        结果：SUCCESS / FAIL
     * @param startTime     操作时间下界（闭区间）
     * @param endTime       操作时间上界（闭区间）
     */
    public Page<AdminOperationLog> pageAudits(String adminUsername, Long operatorId,
                                              String targetId, String result,
                                              LocalDateTime startTime, LocalDateTime endTime,
                                              PageQuery query) {
        LambdaQueryWrapper<AdminOperationLog> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(AdminOperationLog::getTargetType, AUDIT_TARGET_TYPE)
                .eq(AdminOperationLog::getAction, AUDIT_ACTION);
        if (adminUsername != null && !adminUsername.isBlank()) {
            wrapper.like(AdminOperationLog::getAdminUsername, adminUsername.trim());
        }
        if (operatorId != null) {
            wrapper.eq(AdminOperationLog::getAdminUserId, operatorId);
        }
        if (targetId != null && !targetId.isBlank()) {
            wrapper.eq(AdminOperationLog::getTargetId, targetId.trim());
        }
        if (result != null && !result.isBlank()) {
            wrapper.eq(AdminOperationLog::getResult, result.trim());
        }
        if (startTime != null) {
            wrapper.ge(AdminOperationLog::getOperateTime, startTime);
        }
        if (endTime != null) {
            wrapper.le(AdminOperationLog::getOperateTime, endTime);
        }
        wrapper.orderByDesc(AdminOperationLog::getOperateTime)
                .orderByDesc(AdminOperationLog::getId);
        return operationLogMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    /** 换成安全投影：丢掉 request_params 等可能含敏感值的 TEXT 列。 */
    public List<RealnameAuditItem> toItems(List<AdminOperationLog> records) {
        if (records == null || records.isEmpty()) {
            return List.of();
        }
        return records.stream().map(RealnameAuditItem::of).toList();
    }
}
