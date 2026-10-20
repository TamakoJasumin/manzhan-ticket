package com.manzhan.domain.ticket.service;

import com.manzhan.common.constant.GlobalConstants;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.crypto.SensitiveCrypto;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.entity.EventSession;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.event.mapper.EventSessionMapper;
import com.manzhan.domain.ticket.entity.Pass;
import com.manzhan.domain.ticket.error.CTicketErrorCode;
import com.manzhan.domain.ticket.error.TicketErrorCode;
import com.manzhan.domain.ticket.mapper.PassMapper;
import com.manzhan.domain.ticket.model.PassScanView;
import com.manzhan.domain.user.entity.Realname;
import com.manzhan.domain.user.mapper.RealnameMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 管理端通行证扫码领域服务（VER-P01 ~ VER-P04）。
 *
 * <p><b>业务定位：只读查身份，不核销。</b>用户需求原文是「通行证不用核销，
 * 但现场工作人员需要扫描通行证二维码获取访客身份和实名信息」——
 * 因此本服务<b>不产生核销记录</b>（{@code verify_record} 是票券的流水，通行证不参与），
 * 只把「这个人是谁、证是否有效」告诉现场人员。
 *
 * <p><b>★ 铁律一：核验不改状态（BR-PASS-008）</b>
 * 本类<b>只</b>写四个字段：{@code verify_count}（+1）、
 * {@code first_verify_time}（首次才写）、{@code last_verify_time}、
 * {@code last_verify_admin_id}。
 * <b>绝不碰 {@code pass.status}</b> —— 通行证的 {@code status} 是<b>独立三值</b>
 * （UNUSED / EXPIRED / VOIDED，{@link Pass} 类注释第 2 条），<b>无 USED 态</b>；
 * 若在此置 USED 会同时违反实体约束与 V5 迁移，且会让「按天多次核验」场景第二天就查无此人。
 *
 * <p><b>★ 铁律二：实名字段默认只给脱敏</b>
 * {@code pass} 表只存 {@code realname_mask} 脱敏快照（V12 纪律三：实名/证件类数据一律不入库）。
 * 明文需回查 {@code realname} 表并经 {@link SensitiveCrypto#decrypt} 解密，
 * 而解密依赖 AES 密钥。因此：
 * <ul>
 *   <li>默认路径：只回 {@code realname_mask} + {@code realname.id_card_mask}，<b>不解密</b>；</li>
 *   <li>持 {@code adm:pass:identity} 时才尝试解密，且<b>必须优雅降级</b>：
 *       密钥未配置 / 密文损坏都<b>不抛异常阻断扫码</b>，而是降级为「仅脱敏」
 *       并在 {@link PassScanView#plaintextNotice()} 里说明原因。
 *       理由：核销台是现场作业入口，因密钥未配置而让工作人员<b>查不到人</b>，
 *       是把一个安全加固问题变成一个可用性事故 —— 脱敏信息已足够完成人证一致性核验。</li>
 * </ul>
 *
 * <p><b>不读 SecurityContextHolder</b>：{@code adminId}（用于 {@code last_verify_admin_id}）
 * 与 {@code allowPlaintext}（是否尝试解密）均由 Controller 以普通参数传入 ——
 * 见 {@code com.manzhan.api.admin.security.SecurityUtils} 类注释的架构铁律。
 */
@Service
public class PassVerifyService {

    private static final Logger log = LoggerFactory.getLogger(PassVerifyService.class);

    /** 统一时区（今日口径与工作台一致） */
    private static final ZoneId ZONE = ZoneId.of(GlobalConstants.ZONE_ASIA_SHANGHAI);

    /** {@code qr_version} 缺省值（与 V1 建表默认 1 对齐） */
    private static final int DEFAULT_QR_VERSION = 1;

    /** 明文不可用时的统一说明（前端可据此提示，但<b>不阻断</b>作业） */
    private static final String NOTICE_NO_PERM_OR_KEY =
            "实名明文不可用（未配置解密密钥或无明文查看权限），当前仅返回脱敏信息";

    private final PassMapper passMapper;
    private final RealnameMapper realnameMapper;
    private final EventMapper eventMapper;
    private final EventSessionMapper eventSessionMapper;
    private final QrTokenService qrTokenService;
    private final SensitiveCrypto sensitiveCrypto;

    public PassVerifyService(PassMapper passMapper,
                             RealnameMapper realnameMapper,
                             EventMapper eventMapper,
                             EventSessionMapper eventSessionMapper,
                             QrTokenService qrTokenService,
                             SensitiveCrypto sensitiveCrypto) {
        this.passMapper = passMapper;
        this.realnameMapper = realnameMapper;
        this.eventMapper = eventMapper;
        this.eventSessionMapper = eventSessionMapper;
        this.qrTokenService = qrTokenService;
        this.sensitiveCrypto = sensitiveCrypto;
    }

    // ==================== VER-P01 通行证扫码（只读查身份） ====================

    /**
     * 扫码查身份：验签 → kind 守卫 → 查pass → 校验状态与有效期 → 累加核验计数 → 返回身份。
     *
     * <p><b>顺序不可调换</b>：验签在最前（未验签的 {@code code} 绝不入库查询，
     * 否则等于按明文凭证枚举通行证）；状态与有效期在累加计数<b>之前</b>
     * （扫到作废证不该把 {@code verify_count} 加上去 —— 那会让作废证看起来「被正常核验过」）。
     *
     * @param adminId         核验人（写入 {@code last_verify_admin_id}）
     * @param code            扫到的码：二维码签名串或明文通行证编号
     * @param sessionId       核销台当前场次（回显 + 活动归属校验）
     * @param allowPlaintext  是否尝试解密实名（= 是否持 {@code adm:pass:identity}）
     * @throws BizException 40510（码无效/验签失败/版本不符）、40906（通行证不存在）、
     *                      40908（非通行证码）、40909（已失效）、40910（已作废）、
     *                      40911（不在有效期）
     */
    @Transactional
    public PassScanView scan(Long adminId, String code, Long sessionId, boolean allowPlaintext) {
        // 后端自负其责做 trim（与票券核销一致；扫码枪 / 第三方直连 API 可能带首尾空白）
        if (code != null) {
            code = code.trim();
        }
        // 1. 验签（失败/过期返回 null，不抛异常）
        if (code == null || code.isBlank()) {
            throw new BizException(CTicketErrorCode.PASS_NOT_FOUND);
        }
        Pass pass = resolvePass(code);

        // 2. 状态守卫：三值白名单 + 有效态
        checkPassStatus(pass);

        // 3. 有效期守卫（valid_start / valid_end）
        checkValidity(pass);

        // 4. 场次归属校验：通行证绑定的是活动，场次必须属于同一活动
        EventSession session = requireSessionOfEvent(sessionId, pass.getEventId());

        // 5. 只累加计数，**不改 status**（BR-PASS-008，见类注释铁律一）
        recordVerification(pass, adminId);

        return toScanView(pass, session, allowPlaintext);
    }

    // ==================== 内部 ====================

    /**
     * 码 → 通行证行。
     *
     * <p>两条路径与 {@link VerifyService#resolveTicket} 同构：先明文编号（便于人工兜底输入
     * 与排障），再签名串（<b>必须验签</b>）。
     * 签出来的 {@code v}（版本号）同样要与 {@code pass.qr_version} 比对 ——
     * 否则补发后作废的旧通行证二维码仍能扫出身份。
     */
    private Pass resolvePass(String code) {
        Pass byNo = passMapper.selectByPassNo(code);
        if (byNo != null) {
            return byNo;
        }
        QrTokenService.QrPayload payload = qrTokenService.verify(code);
        if (payload == null) {
            // 验签失败 / 过期 / 格式不可解析：一律「不存在」，不泄露「码是否合法」
            throw new BizException(CTicketErrorCode.PASS_NOT_FOUND);
        }
        // kind 守卫：票券二维码不该走进证件查询接口
        if (!QrTokenService.KIND_PASS.equals(payload.kind())) {
            throw new BizException(CTicketErrorCode.PASS_CODE_KIND_MISMATCH);
        }
        Pass pass = passMapper.selectByPassNo(payload.code());
        if (pass == null) {
            throw new BizException(CTicketErrorCode.PASS_NOT_FOUND);
        }
        int currentVersion = pass.getQrVersion() == null ? DEFAULT_QR_VERSION : pass.getQrVersion();
        if (payload.version() != currentVersion) {
            throw new BizException(CTicketErrorCode.PASS_NOT_FOUND);
        }
        return pass;
    }

    /** 状态校验：仅 {@link Pass#STATUS_UNUSED} 可核验。 */
    private void checkPassStatus(Pass pass) {
        String status = pass.getStatus();
        // 白名单守卫：三值之外的脏数据按「已失效」处理（保守方向：宁可少放行）
        if (!Pass.validStatus(status)) {
            throw new BizException(CTicketErrorCode.PASS_STATUS_EXPIRED);
        }
        if (Pass.STATUS_VOIDED.equals(status)) {
            throw new BizException(CTicketErrorCode.PASS_STATUS_VOIDED);
        }
        if (Pass.STATUS_EXPIRED.equals(status)) {
            throw new BizException(CTicketErrorCode.PASS_STATUS_EXPIRED);
        }
    }

    /**
     * 有效期校验。
     *
     * <p>{@code valid_end} 恒等于所属活动结束时间（{@link Pass} 类注释第 3 条），
     * 故这里只做边界判断，不推导。
     */
    private void checkValidity(Pass pass) {
        LocalDateTime now = LocalDateTime.now();
        if (pass.getValidStart() != null && pass.getValidStart().isAfter(now)) {
            throw new BizException(CTicketErrorCode.PASS_VALIDITY_OUT_OF_RANGE);
        }
        if (pass.getValidEnd() != null && pass.getValidEnd().isBefore(now)) {
            throw new BizException(CTicketErrorCode.PASS_VALIDITY_OUT_OF_RANGE);
        }
    }

    /** 场次必须存在且属于该通行证绑定的活动。 */
    private EventSession requireSessionOfEvent(Long sessionId, Long eventId) {
        if (sessionId == null) {
            return null;
        }
        EventSession session = eventSessionMapper.selectById(sessionId);
        if (session == null || eventId == null || !eventId.equals(session.getEventId())) {
            throw new BizException(TicketErrorCode.SESSION_MISMATCH);
        }
        return session;
    }

    /**
     * 累加核验计数（<b>唯一的写操作</b>）。
     *
     * <p>刻意<b>不加</b>分布式锁：与票券核销不同，本操作不涉及状态机迁移与名额扣减，
     * 「计数 +1」是幂等可累加的（{@code verify_count} 允许少记一次，
     * 而错误地改 {@code status} 会造成不可逆的误伤）。宁可计数偏差，不可状态错误。
     */
    private void recordVerification(Pass pass, Long adminId) {
        LocalDateTime now = LocalDateTime.now();
        int count = pass.getVerifyCount() == null ? 0 : pass.getVerifyCount();
        pass.setVerifyCount(count + 1);
        if (pass.getFirstVerifyTime() == null) {
            pass.setFirstVerifyTime(now);
        }
        pass.setLastVerifyTime(now);
        pass.setLastVerifyAdminId(adminId);
        passMapper.updateById(pass);
    }

    /** 组装出参（含实名的优雅降级）。 */
    private PassScanView toScanView(Pass pass, EventSession session, boolean allowPlaintext) {
        Event event = pass.getEventId() == null ? null : eventMapper.selectById(pass.getEventId());
        Realname realname = pass.getRealnameId() == null
                ? null : realnameMapper.selectById(pass.getRealnameId());

        // 脱敏值：始终尽力返回（不依赖解密）
        String realnameMask = pass.getRealnameMask() != null
                ? pass.getRealnameMask()
                : (realname == null ? null : realname.getRealNameMask());
        String idCardMask = realname == null ? null : realname.getIdCardMask();

        // 明文：仅在有权限时才尝试解密，且失败一律降级而不抛异常
        String realnamePlain = null;
        String idCardPlain = null;
        boolean plaintextAvailable = false;
        if (allowPlaintext && realname != null) {
            try {
                realnamePlain = sensitiveCrypto.decrypt(realname.getRealNameCipher());
                idCardPlain = sensitiveCrypto.decrypt(realname.getIdCardCipher());
                plaintextAvailable = realnamePlain != null || idCardPlain != null;
            } catch (BizException ex) {
                // 密钥未配置 / 密文损坏：不阻断扫码，仅降级并留一条 warn
                log.warn("通行证 {} 实名解密不可用，已降级为仅返回脱敏信息：{}",
                        pass.getPassNo(), ex.getMessage());
            }
        }
        String notice = plaintextAvailable ? null : NOTICE_NO_PERM_OR_KEY;

        return new PassScanView(
                pass.getId(),
                pass.getPassNo(),
                pass.getType(),
                PassService.passTypeName(pass.getType()),
                pass.getEventId(),
                event == null ? null : event.getTitle(),
                session == null ? null : session.getId(),
                session == null ? null : session.getSessionName(),
                pass.getOrgName(),
                pass.getPhysicalPassNo(),
                realnameMask,
                idCardMask,
                realnamePlain,
                idCardPlain,
                plaintextAvailable,
                notice,
                pass.getValidStart(),
                pass.getValidEnd(),
                pass.getStatus(),
                PassService.statusText(pass.getStatus()),
                pass.getVerifyCount() == null ? 0 : pass.getVerifyCount(),
                pass.getFirstVerifyTime(),
                pass.getLastVerifyTime(),
                verifiedToday(pass));
    }

    /**
     * 今日是否已核验（按 Asia/Shanghai 自然日）。
     *
     * <p><b>仅服务管理端核销台</b>：工作人员需要知道「这个人今天扫过了没有」。
     * C 端**刻意不展示**核验痕迹 —— 通行证是资格，没有「用几次」的概念，
     * 向持证人展示 verify_count / 今日已核验会引发「是不是按次扣」的误解
     * （2026-10-20 用户口径，C 端 detail 已 removing 核验记录分区）。
     */
    private boolean verifiedToday(Pass pass) {
        if (pass.getLastVerifyTime() == null) {
            return false;
        }
        return pass.getLastVerifyTime().toLocalDate().equals(LocalDate.now(ZONE));
    }
}