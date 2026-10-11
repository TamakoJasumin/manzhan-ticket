package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.message.MessageReportRequest;
import com.manzhan.api.miniapp.dto.message.MessageReportVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.core.R;
import com.manzhan.domain.message.model.MessageReportView;
import com.manzhan.domain.message.service.MessagePublishService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 留言举报（契约 §6 API-C-108）。
 *
 * <p><b>为什么单独一个控制器而不是挂进 {@code MessageController}</b>：
 * {@code MessageController} 的基路径是 {@code /api/events/{id}/messages}（按活动维度），
 * 而举报是 {@code /api/messages/{id}/report}（按留言维度）—— 两者前缀不同，
 * 硬塞进去要嘛改基路径（影响既有端点），要嘛用完整路径覆盖（破坏可读性）。
 *
 * <p><b>只登记、不自动处置</b>：写 {@code message_report} 待管理端人工审核。
 * 刻意不做「举报数达 N 自动隐藏」—— 批量小号举报即可让正常留言消失，
 * 而被利用者无从申诉。理由详见 {@link MessagePublishService#report}。
 */
@RestController
@RequestMapping("/api/messages")
@Tag(name = "留言举报", description = "举报留言（同一用户对同一留言仅一次）")
public class MessageReportController {

    private final MessagePublishService messagePublishService;

    public MessageReportController(MessagePublishService messagePublishService) {
        this.messagePublishService = messagePublishService;
    }

    /**
     * API-C-108：举报留言。
     *
     * <p>同一用户重复举报同一留言<b>不报错</b>（幂等），返回 {@code reported=true} ——
     * 举报是「我举报过」这一事实的表达，重复提交不该让前端弹错误。
     */
    @PostMapping("/{id}/report")
    @Operation(summary = "举报留言",
            description = "需登录；同一用户对同一留言仅登记一次，重复调用幂等返回 reported=true")
    public R<MessageReportVo> report(@PathVariable Long id,
                                     @Valid @RequestBody(required = false) MessageReportRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        MessageReportView view = messagePublishService.report(userId, id,
                request == null ? null : request.reason());
        return R.ok(new MessageReportVo(view.messageId(), view.reported()));
    }
}
