package com.manzhan.domain.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.domain.admin.model.AdminNoticeItem;
import com.manzhan.domain.admin.model.AdminTodoBadge;
import com.manzhan.domain.message.entity.Message;
import com.manzhan.domain.message.entity.Notice;
import com.manzhan.domain.message.mapper.MessageMapper;
import com.manzhan.domain.message.mapper.NoticeMapper;
import com.manzhan.domain.order.entity.RefundApply;
import com.manzhan.domain.order.mapper.RefundApplyMapper;
import com.manzhan.domain.signup.entity.SignupRecord;
import com.manzhan.domain.signup.mapper.SignupRecordMapper;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 管理端顶部栏待办角标（COM-02）。
 *
 * <p><b>四条待办的口径</b>（与各待办列表页保持一致，避免「角标 3 条、列表 2 条」的对不上）：
 * <ul>
 *   <li>退款待初审 = {@code refund_apply.status = APPLIED}（与 REF-01 的 FIRST_REVIEW 一致）</li>
 *   <li>退款待复核 = {@code refund_apply.status = FIRST_APPROVED}（REF-01 的 FINAL_REVIEW）</li>
 *   <li>报名待审 = {@code signup_record.status = PENDING}</li>
 *   <li>留言待审 = {@code message.status = PENDING}</li>
 * </ul>
 *
 * <p>以上实体均继承 {@code BaseEntity} 带逻辑删除列，MyBatis-Plus 自动追加
 * {@code deleted = 0}，无需手写。
 */
@Service
public class AdminTodoService {

    /** 顶部栏拉取的站内提示条数 */
    private static final int NOTICE_LIMIT = 5;

    private final RefundApplyMapper refundApplyMapper;
    private final SignupRecordMapper signupRecordMapper;
    private final MessageMapper messageMapper;
    private final NoticeMapper noticeMapper;

    public AdminTodoService(RefundApplyMapper refundApplyMapper,
                            SignupRecordMapper signupRecordMapper,
                            MessageMapper messageMapper,
                            NoticeMapper noticeMapper) {
        this.refundApplyMapper = refundApplyMapper;
        this.signupRecordMapper = signupRecordMapper;
        this.messageMapper = messageMapper;
        this.noticeMapper = noticeMapper;
    }

    /**
     * COM-02：待办计数 + 最近站内提示（纯只读，失败不影响任何业务）。
     *
     * @return 角标数据
     */
    public AdminTodoBadge badge() {
        long refundFirstReview = countRefund(RefundApply.STATUS_APPLIED);
        long refundFinalReview = countRefund(RefundApply.STATUS_FIRST_APPROVED);
        long signupPending = signupRecordMapper.selectCount(
                new LambdaQueryWrapper<SignupRecord>()
                        .eq(SignupRecord::getStatus, SignupRecord.STATUS_PENDING));
        long messagePending = messageMapper.selectCount(
                new LambdaQueryWrapper<Message>().eq(Message::getStatus, Message.STATUS_PENDING));
        return new AdminTodoBadge(refundFirstReview, refundFinalReview, signupPending,
                messagePending,
                refundFirstReview + refundFinalReview + signupPending + messagePending,
                recentNotices());
    }

    /** 最近若干条已发布公告（置顶优先，其次发布时间倒序）。 */
    private List<AdminNoticeItem> recentNotices() {
        Page<Notice> page = noticeMapper.selectPage(Page.of(1, NOTICE_LIMIT),
                new LambdaQueryWrapper<Notice>()
                        .eq(Notice::getStatus, Notice.STATUS_PUBLISHED)
                        .orderByDesc(Notice::getIsTop)
                        .orderByDesc(Notice::getPublishTime)
                        .select(Notice::getId, Notice::getTitle, Notice::getNoticeType,
                                Notice::getIsTop, Notice::getPublishTime));
        return page.getRecords().stream()
                .map(notice -> new AdminNoticeItem(notice.getId(), notice.getTitle(),
                        notice.getNoticeType(), notice.getIsTop(), notice.getPublishTime()))
                .toList();
    }

    private long countRefund(String status) {
        Long count = refundApplyMapper.selectCount(
                new LambdaQueryWrapper<RefundApply>().eq(RefundApply::getStatus, status));
        return count == null ? 0L : count;
    }
}
