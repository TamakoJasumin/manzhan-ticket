package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.dto.message.MessageReplyRequest;
import com.manzhan.api.admin.dto.message.MessageTopRequest;
import com.manzhan.api.admin.dto.message.ReportHandleRequest;
import com.manzhan.api.admin.dto.message.SensitiveWordImportRequest;
import com.manzhan.api.admin.security.AdminPrincipal;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.domain.message.entity.Message;
import com.manzhan.domain.message.entity.MessageReport;
import com.manzhan.domain.message.entity.SensitiveWord;
import com.manzhan.domain.message.model.MessageReportGroup;
import com.manzhan.domain.message.model.SensitiveWordImportResult;
import com.manzhan.domain.message.service.MessageReplyService;
import com.manzhan.domain.message.service.MessageReportService;
import com.manzhan.domain.message.service.MessageService;
import com.manzhan.domain.message.service.SensitiveWordService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 留言管理（契约 §5.9 MSG-01 ~ MSG-08，ADM-I01 ~ I04）。
 *
 * <p>留言板纯社区展示、禁交易内容；命中拦截词的进入人工审核（intercept_type=PENDING）。
 * 回复 / 置顶（MSG-09/10，P2）待后续批次。
 *
 * <p><b>端点共 10 个</b>：MSG-01 列表、MSG-02 单条审核、MSG-03 批量审核、
 * MSG-04 敏感词列表、MSG-05 敏感词新增/批量导入、MSG-06 敏感词启停、
 * MSG-07 举报列表、MSG-08 举报处置、MSG-09 官方回复、MSG-10 置顶/取消置顶。
 * （敏感词与举报两组的端点原分别位于 {@code SensitiveWordController} 与
 * {@code MessageReportController}，为收口合并而移入本类，路径与逻辑未变。）
 *
 * <p><b>「立即刷新缓存」</b>：由 SensitiveWordService 落地（本地缓存 + RTopic 广播失效
 * + TTL 兜底，见 SensitiveWordCacheSupport），词库变更实时对 C 端扫描生效。
 */
@RestController
@RequestMapping("/api/admin/message")
@Tag(name = "留言管理", description = "留言列表与审核、敏感词库、举报列表与处置")
public class MessageController {

    private final MessageService messageService;
    private final SensitiveWordService sensitiveWordService;
    private final MessageReportService messageReportService;
    private final MessageReplyService messageReplyService;

    public MessageController(MessageService messageService,
                             SensitiveWordService sensitiveWordService,
                             MessageReportService messageReportService,
                             MessageReplyService messageReplyService) {
        this.messageService = messageService;
        this.sensitiveWordService = sensitiveWordService;
        this.messageReportService = messageReportService;
        this.messageReplyService = messageReplyService;
    }

    /** 审核请求体（MSG-02/03）。 */
    public record MessageAuditRequest(
            @NotBlank(message = "缺少审核动作")
            @jakarta.validation.constraints.Pattern(
                    regexp = "^(VISIBLE|HIDDEN|DELETED)$",
                    message = "审核动作仅支持 VISIBLE / HIDDEN / DELETED")
            String action,
            String opinion) {
    }

    /** MSG-01 留言列表。 */
    @GetMapping("/list")
    @PreAuthorize("@admAuth.has('adm:message:view')")
    @Operation(summary = "留言列表", description = "eventId/status 精确；content 模糊；置顶优先")
    public R<PageResult<Message>> list(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            PageQuery query) {
        var page = messageService.pageMessages(eventId, status, keyword, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** MSG-02 留言审核（通过/隐藏/删除；幂等）。 */
    @PostMapping("/{id}/audit")
    @PreAuthorize("@admAuth.has('adm:message:audit')")
    @OperationLog(module = "留言管理", action = "留言审核", targetType = "message")
    @Operation(summary = "留言审核", description = "action：VISIBLE/HIDDEN/DELETED")
    public R<Message> audit(@PathVariable Long id, @Valid @RequestBody MessageAuditRequest request) {
        return R.ok(messageService.audit(SecurityUtils.currentPrincipal().adminId(), id,
                request.action(), request.opinion()));
    }

    /** MSG-03 批量审核。 */
    @PostMapping("/batch-audit")
    @PreAuthorize("@admAuth.has('adm:message:audit')")
    @OperationLog(module = "留言管理", action = "留言批量审核", targetType = "message")
    @Operation(summary = "留言批量审核", description = "逐条幂等处理，返回成功条数")
    public R<Map<String, Integer>> batchAudit(@Valid @RequestBody BatchAuditRequest request) {
        int count = messageService.batchAudit(SecurityUtils.currentPrincipal().adminId(),
                request.ids(), request.action(), request.opinion());
        return R.ok(Map.of("successCount", count));
    }

    /** 批量审核请求体。 */
    public record BatchAuditRequest(
            @NotEmpty(message = "请选择留言") List<Long> ids,
            @NotBlank(message = "缺少审核动作") String action,
            String opinion) {
    }

    /** MSG-04 敏感词列表（keyword 匹配词、status 精确筛选，按 created_at 倒序）。 */
    @GetMapping("/sensitive-words")
    @PreAuthorize("@admAuth.has('adm:message:view')")
    @Operation(summary = "敏感词列表", description = "keyword 模糊匹配；status：ENABLED / DISABLED")
    public R<PageResult<SensitiveWord>> sensitiveWords(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            PageQuery query) {
        var page = sensitiveWordService.pageWords(keyword, status, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** MSG-05 新增 / 批量导入敏感词（按 word 去重，返回成功与跳过明细）。 */
    @PostMapping("/sensitive-words")
    @PreAuthorize("@admAuth.has('adm:message:sensitive')")
    @OperationLog(module = "留言管理", action = "导入敏感词", targetType = "sensitive_word")
    @Operation(summary = "新增/批量导入敏感词",
            description = "单个词用 word，批量用 words；已存在的词跳过并回明细，全部重复时返回 40813")
    public R<SensitiveWordImportResult> create(
            @Valid @RequestBody SensitiveWordImportRequest request) {
        List<String> words = new ArrayList<>();
        if (request.word() != null && !request.word().isBlank()) {
            words.add(request.word());
        }
        if (request.words() != null) {
            words.addAll(request.words());
        }
        return R.ok(sensitiveWordService.importWords(
                SecurityUtils.currentPrincipal().adminId(), words,
                request.level(), request.replacement(), request.remark()));
    }

    /** MSG-06 启用 / 停用敏感词（幂等；不存在返回 40050）。 */
    @PutMapping("/sensitive-words/{id}/status")
    @PreAuthorize("@admAuth.has('adm:message:sensitive')")
    @OperationLog(module = "留言管理", action = "变更敏感词状态", targetType = "sensitive_word")
    @Operation(summary = "启用/停用敏感词", description = "status：ENABLED / DISABLED；重复提交同状态为幂等")
    public R<Void> updateStatus(@PathVariable Long id,
                                @RequestParam String status) {
        sensitiveWordService.updateStatus(SecurityUtils.currentPrincipal().adminId(), id, status);
        return R.ok();
    }

    /** MSG-07 举报列表（按举报量降序，可按是否已处置筛选）。 */
    @GetMapping("/reports")
    @PreAuthorize("@admAuth.has('adm:message:view')")
    @Operation(summary = "举报列表",
            description = "按留言聚合，举报量降序；handled=true 已处置 / false 待处置；keyword 匹配补充说明")
    public R<PageResult<MessageReportGroup>> reports(
            @RequestParam(required = false) Boolean handled,
            @RequestParam(required = false) String keyword,
            PageQuery query) {
        return R.ok(messageReportService.pageReportGroups(handled, keyword, query));
    }

    /** MSG-08 举报处置（忽略 / 隐藏留言 / 封禁用户，三选一；处置意见必填）。 */
    @PostMapping("/reports/{id}/handle")
    @PreAuthorize("@admAuth.has('adm:message:report')")
    @OperationLog(module = "留言管理", action = "处置留言举报", targetType = "message_report")
    @Operation(summary = "举报处置",
            description = "action：IGNORE 忽略 / HIDE 隐藏留言 / BAN 封禁用户（并连带隐藏该留言）；已处置返回 40815")
    public R<Map<String, Object>> handle(@PathVariable Long id,
                                         @Valid @RequestBody ReportHandleRequest request) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        MessageReport report = messageReportService.handle(
                principal.adminId(), principal.username(), id,
                request.action(), request.opinion());
        return R.ok(Map.of(
                "id", report.getId(),
                "status", report.getStatus(),
                "action", request.action()));
    }

    // ==================== MSG-09 / MSG-10 官方回复与置顶 ====================

    /**
     * MSG-09：官方回复留言。
     *
     * <p><b>★ id 语义</b>：路径中的 {@code {id}} 是 <b>{@code message.id}（留言主键）</b>，
     * <b>不是</b> {@code message_report.id}。与之对照：
     * <ul>
     *   <li>MSG-07 举报列表按留言分组，行内 {@code latestReportId} 才是举报 id；</li>
     *   <li>MSG-08 {@code /reports/{id}/handle} 的 id 是<b>举报 id</b>。</li>
     * </ul>
     * 前端若把 MSG-07 行的 {@code latestReportId} 直接传进来，会作用到一条不存在的留言。
     *
     * <p><b>覆盖语义</b>：再次回复覆盖旧的 {@code reply_content} 并刷新回复人与时间。
     */
    @PostMapping("/{id}/reply")
    @PreAuthorize("@admAuth.has('adm:message:reply')")
    @OperationLog(module = "留言管理", action = "官方回复留言", targetType = "message")
    @Operation(summary = "官方回复",
            description = "覆盖式回复；C 端展示官方标识与回复内容；id 为留言 ID（非举报 ID）")
    public R<Map<String, Object>> reply(@PathVariable Long id,
                                        @Valid @RequestBody MessageReplyRequest request) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        Message message = messageReplyService.reply(principal.adminId(), id, request.content());
        return R.ok(Map.of(
                "id", message.getId(),
                "replyContent", message.getReplyContent(),
                "replyAdminId", message.getReplyAdminId(),
                "replyTime", message.getReplyTime()));
    }

    /**
     * MSG-10：置顶 / 取消置顶（<b>同一活动内最多一条置顶</b>，ADM-I05）。
     *
     * <p><b>★ id 语义</b>：同 MSG-09，是 <b>{@code message.id}</b>。
     *
     * <p><b>并发</b>：靠 {@code uk_message_top(is_top_flag)} 唯一索引兜底 ——
     * 两个运营同时置顶不同留言时，其中一个收到 40816「同一活动内已存在置顶留言」，
     * 而非 500。幂等：已是目标状态直接返回当前留言。
     */
    @PostMapping("/{id}/top")
    @PreAuthorize("@admAuth.has('adm:message:audit')")
    @OperationLog(module = "留言管理", action = "留言置顶/取消置顶", targetType = "message")
    @Operation(summary = "置顶/取消置顶",
            description = "top=true 置顶 / false 取消置顶；同一活动内唯一；id 为留言 ID（非举报 ID）")
    public R<Map<String, Object>> top(@PathVariable Long id,
                                      @Valid @RequestBody MessageTopRequest request) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        Message message = messageReplyService.top(principal.adminId(), id, request.top());
        return R.ok(Map.of(
                "id", message.getId(),
                "eventId", message.getEventId(),
                "isTop", Boolean.TRUE.equals(message.getIsTop())));
    }
}
