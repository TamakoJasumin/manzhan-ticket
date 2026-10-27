package com.manzhan.domain.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.domain.admin.model.AdminNoticeItem;
import com.manzhan.domain.admin.model.AdminTodoBadge;
import com.manzhan.domain.field.entity.FieldEvent;
import com.manzhan.domain.field.mapper.FieldEventMapper;
import com.manzhan.domain.message.entity.Message;
import com.manzhan.domain.message.entity.Notice;
import com.manzhan.domain.message.mapper.MessageMapper;
import com.manzhan.domain.message.mapper.NoticeMapper;
import com.manzhan.domain.order.entity.RefundApply;
import com.manzhan.domain.order.mapper.RefundApplyMapper;
import com.manzhan.domain.signup.entity.SignupRecord;
import com.manzhan.domain.signup.mapper.SignupRecordMapper;
import com.manzhan.domain.ticket.entity.PassApply;
import com.manzhan.domain.ticket.entity.VerifyRevokeApply;
import com.manzhan.domain.ticket.mapper.PassApplyMapper;
import com.manzhan.domain.ticket.mapper.VerifyRevokeApplyMapper;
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
    private final PassApplyMapper passApplyMapper;
    private final VerifyRevokeApplyMapper verifyRevokeApplyMapper;
    private final FieldEventMapper fieldEventMapper;

    public AdminTodoService(RefundApplyMapper refundApplyMapper,
                            SignupRecordMapper signupRecordMapper,
                            MessageMapper messageMapper,
                            NoticeMapper noticeMapper,
                            PassApplyMapper passApplyMapper,
                            VerifyRevokeApplyMapper verifyRevokeApplyMapper,
                            FieldEventMapper fieldEventMapper) {
        this.refundApplyMapper = refundApplyMapper;
        this.signupRecordMapper = signupRecordMapper;
        this.messageMapper = messageMapper;
        this.noticeMapper = noticeMapper;
        this.passApplyMapper = passApplyMapper;
        this.verifyRevokeApplyMapper = verifyRevokeApplyMapper;
        this.fieldEventMapper = fieldEventMapper;
    }

    /**
     * COM-02：待办计数 + 最近站内提示（纯只读，失败不影响任何业务）。
     *
     * <p><b>★ 本方法的四项计数是「全量」的，不按权限裁剪</b> —— PC 顶部栏只是红点，
     * 多显示几个红点没有副作用。但移动端待办 tab 是<b>主内容区</b>，
     * 必须服务端逐项裁剪（见 {@code MobileDashboardService}）。故这里把四个私有
     * count 提成 public，由聚合端点<b>按权限选择性调用</b>，而不是在领域层判断权限
     * （领域层不读安全上下文）。
     *
     * @return 角标数据
     */
    public AdminTodoBadge badge() {
        long refundFirstReview = countRefundFirstReview();
        long refundFinalReview = countRefundFinalReview();
        long signupPending = countSignupPending();
        long messagePending = countMessagePending();
        long fieldEventPending = countFieldEventPending();
        return new AdminTodoBadge(refundFirstReview, refundFinalReview, signupPending,
                messagePending, fieldEventPending,
                refundFirstReview + refundFinalReview + signupPending + messagePending
                        + fieldEventPending,
                recentNotices());
    }

    /** 退款待初审数（{@code refund_apply.status = APPLIED}）。 */
    public long countRefundFirstReview() {
        return countRefund(RefundApply.STATUS_APPLIED);
    }

    /** 退款待复核数（{@code refund_apply.status = FIRST_APPROVED}）。 */
    public long countRefundFinalReview() {
        return countRefund(RefundApply.STATUS_FIRST_APPROVED);
    }

    /** 报名待审数（{@code signup_record.status = PENDING}）。 */
    public long countSignupPending() {
        Long count = signupRecordMapper.selectCount(
                new LambdaQueryWrapper<SignupRecord>()
                        .eq(SignupRecord::getStatus, SignupRecord.STATUS_PENDING));
        return count == null ? 0L : count;
    }

    /** 留言待审数（{@code message.status = PENDING}）。 */
    public long countMessagePending() {
        Long count = messageMapper.selectCount(
                new LambdaQueryWrapper<Message>().eq(Message::getStatus, Message.STATUS_PENDING));
        return count == null ? 0L : count;
    }

    /**
     * 申证待审数（{@code pass_apply.audit_status = PENDING}，安卓值班台 P0 新增）。
     *
     * <p>口径与 {@code PassApplyAdminController} 的「待审核」筛选一致：
     * 只数 {@code PENDING}，<b>不含</b> {@code RETURNED}（那是「已退回等用户重提」，
     * 不在任何人手上，计入待办会让运营反复点开一个不能处理的行）。
     */
    public long countPassApplyPending() {
        Long count = passApplyMapper.selectCount(
                new LambdaQueryWrapper<PassApply>()
                        .eq(PassApply::getAuditStatus, PassApply.AUDIT_PENDING));
        return count == null ? 0L : count;
    }

    /** 撤销核销待审数（{@code verify_revoke_apply.audit_status = PENDING}，安卓值班台 P0 新增）。 */
    public long countRevokeApplyPending() {
        Long count = verifyRevokeApplyMapper.selectCount(
                new LambdaQueryWrapper<VerifyRevokeApply>()
                        .eq(VerifyRevokeApply::getAuditStatus, VerifyRevokeApply.AUDIT_PENDING));
        return count == null ? 0L : count;
    }

    /**
     * 现场事件未完结数（V2 · B1，{@code field_event.status} 非终态）。
     *
     * <p>口径 = PENDING + CLAIMED + HANDLING + PENDING_CONFIRM。
     * {@code RESOLVED / CLOSED} 不算 —— 「已解决但没确认」仍算未完结，
     * 因为它还挂在发起人手上（这正是「待确认」存在的意义）。
     *
     * <p>顶部栏红点**不按权限裁剪**（与既有四项同一条纪律：红点多了没有副作用），
     * 移动端主内容区的裁剪在 {@code MobileDashboardService} 做。
     */
    public long countFieldEventPending() {
        Long count = fieldEventMapper.selectCount(
                new LambdaQueryWrapper<FieldEvent>()
                        .notIn(FieldEvent::getStatus, FieldEvent.TERMINAL_STATUSES));
        return count == null ? 0L : count;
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
