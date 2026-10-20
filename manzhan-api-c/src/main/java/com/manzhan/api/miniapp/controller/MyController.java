package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.PageVo;
import com.manzhan.api.miniapp.dto.message.MessageListVo;
import com.manzhan.api.miniapp.dto.my.MyTransferVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.R;
import com.manzhan.domain.message.model.MessageListItem;
import com.manzhan.domain.message.service.MessagePublishService;
import com.manzhan.domain.ticket.model.TransferListItem;
import com.manzhan.domain.ticket.service.TransferService;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 「我的」聚合接口（契约 §6 API-C-109 / C-112）。
 *
 * <p>两条接口的路径前缀都是 {@code /api/my/**}，本类按该前缀聚合，
 * 而不是把 {@code /my/messages} 塞进 {@code MessageController}
 * （基路径 {@code /api/events/{id}/messages}）、把 {@code /my/transfers}
 * 塞进 {@code TransferController}（基路径 {@code /api/transfers}）
 * —— 塞进去只能靠写完整路径覆盖基路径，既破坏一致性也容易被后来者误读。
 *
 * <p>本类全部需登录，且<b>userId 一律由 {@link CSecurityUtils} 解析</b>，
 * 不接受任何客户端传入的用户标识（否则就是越权读他人数据）。
 */
@RestController
@RequestMapping("/api/my")
@Tag(name = "我的", description = "我的留言 / 我的转让记录")
public class MyController {

    private final MessagePublishService messagePublishService;
    private final TransferService transferService;

    public MyController(MessagePublishService messagePublishService,
                        TransferService transferService) {
        this.messagePublishService = messagePublishService;
        this.transferService = transferService;
    }

    /**
     * API-C-109：我的留言列表。
     *
     * <p><b>含被隐藏与待审的留言</b>（不像公开列表那样只给 VISIBLE）——
     * 「我的留言」是给发布者自己看的，看不到自己发的东西只会让人重复提交。
     */
    @GetMapping("/messages")
    @Operation(summary = "我的留言列表",
            description = "需登录；按发布时间倒序；含 HIDDEN / PENDING（自己可见），排除 DELETED")
    public R<PageVo<MessageListVo>> messages(PageQuery query) {
        Long userId = CSecurityUtils.currentUserId();
        Page<MessageListItem> page = messagePublishService.pageMyMessages(userId, query);
        return R.ok(PageVo.of(page.getRecords().stream().map(MyController::toMessageVo).toList(),
                page.getTotal(), query.normalizedPageNum(), query.normalizedPageSize()));
    }

    /**
     * API-C-112：我发起 / 我领取的转让记录。
     *
     * <p>{@code direction} 区分方向：{@code OUT} 我发起的、{@code IN} 我领取的，
     * 前端据此决定展示「取消」还是「查看票券」。
     */
    @GetMapping("/transfers")
    @Operation(summary = "我的转让记录",
            description = "需登录；含我发起(OUT)与我领取(IN)两类，按发起时间倒序")
    public R<PageVo<MyTransferVo>> transfers(PageQuery query) {
        Long userId = CSecurityUtils.currentUserId();
        Page<TransferListItem> page = transferService.myTransfers(userId, query);
        return R.ok(PageVo.of(page.getRecords().stream().map(MyController::toTransferVo).toList(),
                page.getTotal(), query.normalizedPageNum(), query.normalizedPageSize()));
    }

    private static MessageListVo toMessageVo(MessageListItem m) {
        return new MessageListVo(m.messageId(), m.eventId(), m.userId(), m.userNo(),
                m.nickname(), m.avatarUrl(), m.content(), m.images(), m.isTop(),
                m.isOfficial(), m.replyContent(), m.replyTime(), m.likeCount(),
                m.createdAt());
    }

    private static MyTransferVo toTransferVo(TransferListItem t) {
        return new MyTransferVo(t.transferId(), t.transferNo(), t.ticketId(), t.ticketNo(),
                t.eventId(), t.status(), t.statusText(), t.direction(),
                t.expireTime(), t.initiateTime(), t.claimTime());
    }
}
