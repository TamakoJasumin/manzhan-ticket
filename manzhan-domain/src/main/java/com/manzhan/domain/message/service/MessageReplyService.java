package com.manzhan.domain.message.service;

import com.manzhan.common.error.BizException;
import com.manzhan.domain.message.entity.Message;
import com.manzhan.domain.message.error.MessageErrorCode;
import com.manzhan.domain.message.mapper.MessageMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 管理端留言回复与置顶领域服务（API-MSG-09 官方回复 / API-MSG-10 置顶，ADM-I05，P2）。
 *
 * <p><b>★ id 语义（本类最容易搞混的地方）</b>：
 * 本类所有方法的 {@code messageId} 都是 <b>{@code message.id}（留言主键）</b>，
 * <b>不是</b> {@code message_report.id}。与之对照：
 * <ul>
 *   <li><b>API-MSG-07</b> 举报列表<b>按留言分组</b>，每行带 {@code latestReportId}
 *       （{@code message_report.id}，用于「精确定位最近一条举报」）；</li>
 *   <li><b>API-MSG-08</b> 举报处置的 {@code {id}} 是 <b>{@code message_report.id}</b>
 *       （处置的是单条举报）；</li>
 *   <li><b>API-MSG-09 / 10</b> 的 {@code {id}} 是 <b>{@code message.id}</b>
 *       （回复与置顶作用在留言本身）。</li>
 * </ul>
 * 前端若把 MSG-07 行里的 {@code latestReportId} 直接喂给 MSG-09，会静默作用到
 * 一条不存在的留言（或更糟：命中别的留言），因此本类在 Javadoc 与方法签名上均显式强调。
 *
 * <p><b>与 {@code MessageService} 的边界</b>：{@code MessageService} 管审核
 * （通过 / 隐藏 / 删除），本类管<b>互动</b>（官方回复 / 置顶），
 * 两者动作互不重叠，故不合并（也避免改动既有类的既有方法签名）。
 *
 * <p><b>置顶唯一性</b>（{@code uk_message_top} 生成列 {@code is_top_flag}）：
 * 「同一活动内最多一条置顶」（ADM-I05）。实现上<b>不</b>先查后写，
 * 而是靠唯一索引在并发下兜底 —— 两个运营同时点置顶，只有一个成功，
 * 另一个收到 40816「同一活动内已存在置顶留言」。
 */
@Service
public class MessageReplyService {

    private static final Logger log = LoggerFactory.getLogger(MessageReplyService.class);

    /** 回复内容长度上限（{@code message.reply_content VARCHAR(1000)}） */
    private static final int REPLY_MAX_LENGTH = 1000;

    private final MessageMapper messageMapper;

    public MessageReplyService(MessageMapper messageMapper) {
        this.messageMapper = messageMapper;
    }

    // ==================== API-MSG-09 官方回复 ====================

    /**
     * 官方回复留言。
     *
     * <p><b>覆盖语义</b>：再次回复同一留言会<b>覆盖</b>旧的 {@code reply_content}，
     * 同时刷新 {@code reply_admin_id / reply_time}。
     * 理由：官方回复是「当前有效答复」，保留历史答复既无查询入口也无展示位，
     * 而真正的发言历史应由留言本身承载。
     *
     * <p><b>不校验留言状态</b>：对 {@code HIDDEN} / {@code DELETED} 的留言也允许回复 ——
     * 运营可能需要就「已隐藏的留言」公开说明，回复会随留言一起不在 C 端展示，
     * 但记录完整，便于事后追溯。
     *
     * @param messageId <b>留言 id</b>（{@code message.id}，不是举报 id）
     * @param content   回复内容（1-1000 字）
     * @return 更新后的留言
     * @throws BizException 40050（留言不存在）/ 40002（内容非法）
     */
    @Transactional
    public Message reply(Long adminId, Long messageId, String content) {
        if (content == null || content.isBlank()) {
            throw new BizException(40002, "回复内容不能为空");
        }
        String trimmed = content.trim();
        if (trimmed.length() > REPLY_MAX_LENGTH) {
            throw new BizException(40002, "回复内容不得超过 " + REPLY_MAX_LENGTH + " 字");
        }
        Message message = requireMessage(messageId);
        message.setReplyContent(trimmed);
        message.setReplyAdminId(adminId);
        message.setReplyTime(LocalDateTime.now());
        message.setUpdatedBy(adminId);
        messageMapper.updateById(message);
        log.info("留言已回复：messageId={}, adminId={}", messageId, adminId);
        return message;
    }

    // ==================== API-MSG-10 置顶 / 取消置顶 ====================

    /**
     * 置顶 / 取消置顶（<b>同一活动内最多一条置顶</b>，ADM-I05）。
     *
     * <p><b>幂等</b>：已是目标状态时直接返回当前留言，不重复写库、不重复报错。
     *
     * <p><b>并发</b>：两个运营同时对不同留言点置顶时，
     * {@code uk_message_top(is_top_flag)} 会让其中一个 INSERT/UPDATE 触发唯一键冲突 ——
     * 由 {@code isTopConflict(ex)} 统一翻译成 40816 业务码，
     * 而不是把 {@code DuplicateKeyException} 抛到 Web 层变成 500。
     *
     * @param messageId <b>留言 id</b>（{@code message.id}）
     * @param top       true 置顶 / false 取消置顶
     * @return 更新后的留言
     * @throws BizException 40050（留言不存在）/ 40816（同活动已有其他置顶留言）
     */
    @Transactional
    public Message top(Long adminId, Long messageId, boolean top) {
        Message message = requireMessage(messageId);
        if (Boolean.valueOf(top).equals(message.getIsTop())) {
            return message; // 幂等
        }
        message.setIsTop(top);
        message.setUpdatedBy(adminId);
        try {
            messageMapper.updateById(message);
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            // uk_message_top 冲突 = 该活动已有另一条置顶留言
            if (top) {
                log.info("置顶冲突（该活动已有置顶留言）：messageId={}, adminId={}", messageId, adminId);
                throw new BizException(MessageErrorCode.MESSAGE_TOP_CONFLICT);
            }
            // 取消置顶不该触发唯一键冲突（把 is_top 置 0 会释放 is_top_flag）
            throw ex;
        }
        log.info("留言置顶状态变更：messageId={}, isTop={}, adminId={}", messageId, top, adminId);
        return message;
    }

    // ==================== 内部 ====================

    /**
     * 取留言（不存在抛 40050）。
     *
     * <p>错误文案用「留言不存在或已被删除」，<b>不区分</b>「不存在」与「已删除」——
     * 与既有 {@code MessageService#requireMessage} 保持一致。
     */
    public Message requireMessage(Long messageId) {
        Message message = messageId == null ? null : messageMapper.selectById(messageId);
        if (message == null) {
            throw new BizException(40050, "留言不存在或已被删除");
        }
        return message;
    }

    /** 当前是否为置顶态（供 Controller 组装 {@code isTop} 回显）。 */
    public static boolean isTop(Message message) {
        return message != null && Boolean.TRUE.equals(message.getIsTop());
    }
}