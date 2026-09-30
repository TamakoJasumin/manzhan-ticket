package com.manzhan.domain.message.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.message.entity.Message;
import com.manzhan.domain.message.mapper.MessageMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 留言管理领域服务（MSG-01 ~ MSG-03，ADM-I01/I02）。
 *
 * <p>审核动作：VISIBLE（通过展示）/ HIDDEN（隐藏）/ DELETED（删除）；
 * 批量审核复用单条。敏感词库 / 举报 / 回复 / 置顶（P1/P2）待独立表与批次落地。
 */
@Service
public class MessageService {

    private final MessageMapper messageMapper;

    public MessageService(MessageMapper messageMapper) {
        this.messageMapper = messageMapper;
    }

    /** MSG-01：留言分页（eventId/status/keyword）。 */
    public Page<Message> pageMessages(Long eventId, String status, String keyword, PageQuery query) {
        LambdaQueryWrapper<Message> wrapper = new LambdaQueryWrapper<>();
        if (eventId != null) {
            wrapper.eq(Message::getEventId, eventId);
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(Message::getStatus, status);
        }
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(Message::getContent, keyword);
        }
        wrapper.orderByDesc(Message::getIsTop).orderByDesc(Message::getCreatedAt)
                .orderByDesc(Message::getId);
        return messageMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    public Message requireMessage(Long id) {
        Message message = messageMapper.selectById(id);
        if (message == null) {
            throw new BizException(40002, "留言不存在或已被删除");
        }
        return message;
    }

    /** MSG-02：单条审核（action：VISIBLE / HIDDEN / DELETED；幂等）。 */
    @Transactional
    public Message audit(Long auditorId, Long id, String action, String opinion) {
        if (!Message.STATUS_VISIBLE.equals(action)
                && !Message.STATUS_HIDDEN.equals(action)
                && !Message.STATUS_DELETED.equals(action)) {
            throw new BizException(40002, "审核动作仅支持 VISIBLE / HIDDEN / DELETED");
        }
        Message message = requireMessage(id);
        if (action.equals(message.getStatus())) {
            return message; // 幂等
        }
        message.setStatus(action);
        message.setAuditorId(auditorId);
        message.setAuditTime(LocalDateTime.now());
        message.setAuditOpinion(opinion);
        message.setUpdatedBy(auditorId);
        messageMapper.updateById(message);
        return message;
    }

    /** MSG-03：批量审核。 */
    @Transactional
    public int batchAudit(Long auditorId, List<Long> ids, String action, String opinion) {
        int count = 0;
        for (Long id : ids) {
            try {
                audit(auditorId, id, action, opinion);
                count++;
            } catch (BizException ignored) {
                // 单条失败（已删/状态相同）跳过，不影响批次
            }
        }
        return count;
    }
}
