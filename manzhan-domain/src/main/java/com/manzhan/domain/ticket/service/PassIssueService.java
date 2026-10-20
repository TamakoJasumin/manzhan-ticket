package com.manzhan.domain.ticket.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.signup.entity.SignupItem;
import com.manzhan.domain.signup.entity.SignupRecord;
import com.manzhan.domain.ticket.entity.Pass;
import com.manzhan.domain.ticket.error.CTicketErrorCode;
import com.manzhan.domain.ticket.mapper.PassMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * 报名联动发证（BR-PASS-012，V7 新增）。
 *
 * <p><b>职责单一</b>：把「报名项配置的发证类型」变成一张 {@code pass} 行。
 * 它不判断业务资格（那是 {@code SignupService#audit} / 签到服务的职责），也不审核 ——
 * 调用方已经确认过「该发了」，本类只负责**幂等、合规、落库**。
 *
 * <p><b>★ 为什么不像 {@code PassApplyAdminService} 那样建 pass_apply</b>
 * 报名审核本身就是资质审核（材料在 {@code signup_material}、意见在 {@code signup_record}），
 * 再生成一条 APPROVED 的申证单只是把同一份结论抄一遍。本轮的目的正是砍掉这次抄写。
 * 审计链仍然完整：谁审的、什么时候、什么意见在报名记录里；证从哪来由
 * {@code pass.source} + {@code pass.source_signup_record_id} 回答。
 *
 * <p><b>★ 事务</b>：默认 {@code REQUIRED}，随调用方事务提交/回滚 ——
 * 「审核通过必有证、发证失败则审核也失败」是一条原子约束，不引入补偿任务。
 *
 * <p><b>★ 幂等三层</b>（与 {@code PassApplyAdminService#issuePass} 同构）：
 * <ol>
 *   <li>先按 {@code source_signup_record_id} 查既有证；</li>
 *   <li>再查「同活动 + 同类型 + 非 VOIDED」的既有证（BR-PASS-002 一活动一类型一份）；</li>
 *   <li>并发兜底：{@code uk_pass_source_signup} 冲突后回查，返回既有证而不是报错。</li>
 * </ol>
 */
@Service
public class PassIssueService {

    private static final Logger log = LoggerFactory.getLogger(PassIssueService.class);

    /** 通行证编号前缀（与 PassApplyAdminService 保持一致，便于运营一眼识别） */
    private static final String PASS_NO_PREFIX = "P";

    /** 通行证编号日期格式 */
    private static final DateTimeFormatter PASS_NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final PassMapper passMapper;
    private final EventMapper eventMapper;
    private final PassService passService;

    public PassIssueService(PassMapper passMapper,
                            EventMapper eventMapper,
                            PassService passService) {
        this.passMapper = passMapper;
        this.eventMapper = eventMapper;
        this.passService = passService;
    }

    /**
     * 报名联动发证：按报名项配置的类型发放一张证。
     *
     * @param record   报名记录（须已是 APPROVED，或签到场景下已 APPROVED + 已签到）
     * @param item     报名项（读取 {@code grant_pass_type}）
     * @param operatorId 操作人 admin_user.id（报名审核人，或签到时的人工操作人；
     *                   C 端自助签到时传 user.id —— 该列在本表仅作留痕，不参与鉴权）
     * @return 新建或已存在的通行证；**未配置发证时返回 {@code null}**（不是错误）
     */
    @Transactional(rollbackFor = Exception.class)
    public Pass issueForSignup(SignupRecord record, SignupItem item, Long operatorId) {
        if (record == null || item == null || item.getGrantPassType() == null) {
            return null;
        }
        String passType = item.getGrantPassType();
        // 配置了但不属于可发集合（含误配 VOLUNTEER）→ 静默不发。
        // 这里不抛异常：管理端保存时已校验（BR-VAL-058b），运行期脏配置不应阻断报名审核本身。
        if (!SignupItem.GRANT_ALL.contains(passType)) {
            log.warn("报名项发证类型非法，跳过发证：itemId={}, grantPassType={}", item.getId(), passType);
            return null;
        }

        // 幂等第一层：同一条报名记录只发一张
        Pass existed = findBySourceSignupRecord(record.getId());
        if (existed != null) {
            return existed;
        }

        // BR-PASS-002：同活动同类型仅一份（用户可能先自助申过证，再报名通过）
        Pass held = findHeld(record.getUserId(), record.getEventId(), passType);
        if (held != null) {
            log.info("已持同活动同类型通行证，跳过发证：userId={}, eventId={}, type={}, passId={}",
                    record.getUserId(), record.getEventId(), passType, held.getId());
            return held;
        }

        // 实名前置：pass.realname_id 为 NOT NULL，缺实名物理上发不出来。
        // 配置了发证的报名项在管理端已强制 requireRealname=true，这里是最后一道兜底。
        if (record.getRealnameId() == null) {
            throw new BizException(40002, "报名缺少实名，无法发证");
        }

        Event event = eventMapper.selectById(record.getEventId());
        if (event == null || event.getEndTime() == null) {
            throw new BizException(CTicketErrorCode.PASS_APPLY_CLOSED);
        }

        Pass pass = new Pass();
        pass.setPassNo(generatePassNo());
        pass.setUserId(record.getUserId());
        pass.setType(passType);
        pass.setEventId(record.getEventId());
        // 报名来源：不产生 pass_apply 行
        pass.setPassApplyId(null);
        pass.setSource(Pass.SOURCE_SIGNUP);
        pass.setSourceSignupRecordId(record.getId());
        pass.setRealnameId(record.getRealnameId());
        pass.setRealnameMask(record.getRealnameMask());
        // org_name 报名记录没有该字段，留空；需要时由运营在发放记录页补
        pass.setOrgName(null);
        // 有效期恒取所属活动（BR-PASS-007，不因发证时机而变）
        pass.setValidStart(event.getStartTime());
        pass.setValidEnd(event.getEndTime());
        pass.setVerifyCount(0);
        pass.setQrToken(passService.signPassQrToken(pass.getPassNo(), 1, event.getEndTime()));
        pass.setQrVersion(1);
        pass.setStatus(Pass.STATUS_UNUSED);
        pass.setCreatedBy(operatorId);
        pass.setUpdatedBy(operatorId);
        try {
            passMapper.insert(pass);
        } catch (DuplicateKeyException e) {
            // 幂等第三层：并发下另一线程已插成功（uk_pass_source_signup）
            Pass concurrent = findBySourceSignupRecord(record.getId());
            if (concurrent != null) {
                log.info("发证幂等命中（并发）：signupRecordId={}, passId={}",
                        record.getId(), concurrent.getId());
                return concurrent;
            }
            throw e;
        }
        log.info("报名联动发证成功：signupRecordId={}, passNo={}, type={}, eventId={}",
                record.getId(), pass.getPassNo(), passType, record.getEventId());
        return pass;
    }

    // ==================== 内部 ====================

    private Pass findBySourceSignupRecord(Long signupRecordId) {
        return passMapper.selectOne(new LambdaQueryWrapper<Pass>()
                .eq(Pass::getSourceSignupRecordId, signupRecordId)
                .last("LIMIT 1"));
    }

    /** 同活动同类型的有效证（VOIDED 不算，吊销后可重新发放）。 */
    private Pass findHeld(Long userId, Long eventId, String passType) {
        return passMapper.selectOne(new LambdaQueryWrapper<Pass>()
                .eq(Pass::getUserId, userId)
                .eq(Pass::getEventId, eventId)
                .eq(Pass::getType, passType)
                .ne(Pass::getStatus, Pass.STATUS_VOIDED)
                .last("LIMIT 1"));
    }

    /** 通行证编号：P + yyyyMMdd + 10 位随机大写十六进制（与申证发证同风格，uk 兜底）。 */
    private String generatePassNo() {
        return PASS_NO_PREFIX + LocalDateTime.now().format(PASS_NO_DATE)
                + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
    }
}
