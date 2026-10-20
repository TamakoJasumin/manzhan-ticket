package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.PageVo;
import com.manzhan.api.miniapp.dto.message.MessageBoardVo;
import com.manzhan.api.miniapp.dto.message.MessageListVo;
import com.manzhan.api.miniapp.dto.message.MessagePublishRequest;
import com.manzhan.api.miniapp.dto.message.MessagePublishVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.constant.GlobalConstants;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.R;
import com.manzhan.domain.message.model.MessageListItem;
import com.manzhan.domain.message.model.MessagePublishCommand;
import com.manzhan.domain.message.model.MessagePublishView;
import com.manzhan.domain.message.service.MessagePublishService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 留言板接口（契约 §5.8 API-C-031 / 032）。
 *
 * <p><b>031 免登录</b>（游客可浏览留言，营造社区氛围）；
 * <b>032 需登录但不强制实名</b>。
 *
 * <p><b>发布走敏感词拦截</b>（BR-MSG-001 ~ 004）：命中策略由
 * {@code SensitiveWordService}（<b>词库唯一来源</b>，与管理端共用）决定，
 * 本类只把命中结果落库并回显提示。
 */
@RestController
@RequestMapping("/api/events/{id}/messages")
@Tag(name = "留言板", description = "留言列表（免登录）/ 发布留言")
public class MessageController {

    private final MessagePublishService messagePublishService;

    public MessageController(MessagePublishService messagePublishService) {
        this.messagePublishService = messagePublishService;
    }

    /** API-C-031：留言列表（<b>只返回 VISIBLE</b>，BR-MSG-006；置顶优先）。 */
    @GetMapping
    @Operation(summary = "留言列表",
            description = "免登录；仅返回 VISIBLE；置顶优先；含官方回复标识 isOfficial；"
                    + "含板级字段 notice（BR-MSG-005）与 canPublish（登录 且 活动未结束）")
    public R<MessageBoardVo> list(@PathVariable Long id, PageQuery query) {
        var page = messagePublishService.pageMessages(id, query);
        // canPublish = 已登录 且 活动未 FINISHED（契约 §5.8）。
        // ★ 登录态只在 Web 层解析，领域层只回答「活动还开不开」（boardOpen）。
        // ★ 游客恒 false 是契约明写的语义，前端不可拿它判断「活动已结束」——
        //   否则未登录用户会看到所有活动都显示只读态。只读判定应走 detail.status。
        boolean canPublish = CSecurityUtils.currentUserIdOrNull() != null
                && messagePublishService.boardOpen(id);
        List<MessageListVo> list = page.getRecords().stream()
                .map(MessageController::toVo).toList();
        PageVo<MessageListVo> paged = PageVo.of(list, page.getTotal(),
                page.getCurrent(), page.getSize());
        return R.ok(new MessageBoardVo(messagePublishService.boardNotice(), canPublish,
                paged.getList(), paged.getTotal(), paged.getPageNum(), paged.getPageSize(),
                paged.isHasNext()));
    }

    /**
     * API-C-032：发布留言。
     *
     * <p><b>幂等</b>：{@code X-Idempotency-Key}（{@code c:idem:msg:*}，TTL 1 小时）。
     * 发布是「高频 + 用户爱连点」的场景，重复提交会刷屏并挤掉正常留言。
     *
     * <p><b>命中敏感词</b>：按策略落库（REJECT → HIDDEN 但仍留痕），
     * 不抛异常 —— 用户确实提交成功了，只是内容被隐藏，回显提示即可。
     */
    @PostMapping
    @Operation(summary = "发布留言",
            description = "需登录不强制实名；命中敏感词按策略拦截/转审/替换并回显提示；"
                    + "X-Idempotency-Key 幂等 1 小时")
    public R<MessagePublishVo> publish(
            @PathVariable Long id,
            @RequestHeader(value = GlobalConstants.IDEMPOTENCY_KEY_HEADER, required = false)
            String idempotencyKey,
            @Valid @RequestBody MessagePublishRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        MessagePublishView view = messagePublishService.publish(userId, id,
                new MessagePublishCommand(request.content(), request.images(), null),
                idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey.trim());
        return R.ok(new MessagePublishVo(view.messageId(), view.status(), view.statusText(),
                view.interceptType(), view.hitSensitive(), view.hitWords(),
                view.publishTime(), view.noticeTip()));
    }

    private static MessageListVo toVo(MessageListItem m) {
        return new MessageListVo(m.messageId(), m.eventId(), m.userId(), m.userNo(),
                m.nickname(), m.avatarUrl(), m.content(), m.images(), m.isTop(),
                m.isOfficial(), m.replyContent(), m.replyTime(), m.likeCount(),
                m.createdAt());
    }
}