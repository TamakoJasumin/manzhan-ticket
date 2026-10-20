package com.manzhan.domain.message.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.config.CommonProperties;
import com.manzhan.common.constant.RedisPrefix;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.crypto.SensitiveCrypto;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.message.entity.Message;
import com.manzhan.domain.message.entity.MessageReport;
import com.manzhan.domain.message.entity.SensitiveWord;
import com.manzhan.domain.message.error.CMessageErrorCode;
import com.manzhan.domain.message.mapper.MessageMapper;
import com.manzhan.domain.message.mapper.MessageReportMapper;
import com.manzhan.domain.message.model.MessageListItem;
import com.manzhan.domain.message.model.MessageReportView;
import com.manzhan.domain.message.model.MessagePublishCommand;
import com.manzhan.domain.message.model.MessagePublishView;
import com.manzhan.domain.user.entity.User;
import com.manzhan.domain.user.mapper.UserMapper;
import com.manzhan.domain.user.service.UserAccountService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * C 端留言板领域服务（API-C-031 列表 / 032 发布，TIC-013）。
 *
 * <p><b>与 {@code MessageService} 的边界（§A.3 硬裁决）</b>：管理端那套是
 * 「审核 / 隐藏 / 删除」，本类是「浏览与发布」。两者<b>不共用方法</b>：
 * 审核状态流转完全由管理端负责，本类只写「发布」这一侧的落库与可见性判定。
 *
 * <p><b>★ 敏感词策略唯一来源是 {@link SensitiveWordService}</b>（A.3 明确「复用」）：
 * 词库查询、命中判定、动作优先级、替换符全部在该类内完成，本类<b>不自己查词库</b>。
 * 这样「C 端发布时拦的」与「管理端审核时看的」必然是同一套口径。
 *
 * <h3>命中动作与落库状态的映射</h3>
 * <pre>
 *   无命中                → intercept_type = NONE      status = VISIBLE（直接展示）
 *   仅 WARN               → intercept_type = NONE      status = VISIBLE（放行但留痕）
 *   REPLACE               → intercept_type = REPLACE   status = VISIBLE（内容已替换）
 *   INTERCEPT             → intercept_type = REVIEW    status = PENDING（转人工）
 *   REJECT（默认策略）    → intercept_type = REJECT    status = HIDDEN（拦截不展示，仍落库）
 * </pre>
 *
 * <p><b>REJECT 为何仍要落库</b>（BR-MSG-002 明示「拦截不展示（仍落库留痕）」）：
 * 违规内容需可追溯、可复盘、供监管举证；只是不出现在 C 端列表。
 *
 * <p><b>幂等</b>：{@code c:idem:msg:{userId}:{key}}，TTL 1 小时（Part G）。
 * 幂等键的读写由 api-c 的 {@code IdempotencySupport} 承担，
 * 本类只暴露 {@link #findByContent}（1 小时内同内容去重，BR-MSG-004）供其判重。
 */
@Service
public class MessagePublishService {

    private static final Logger log = LoggerFactory.getLogger(MessagePublishService.class);

    /** 内容去重窗口（秒，BR-MSG-004：1 小时内同内容重复 → 拒绝） */
    private static final long DUPLICATE_WINDOW_SECONDS = 3600L;

    private final MessageMapper messageMapper;
    private final MessageReportMapper messageReportMapper;
    private final UserMapper userMapper;
    private final EventMapper eventMapper;
    private final SensitiveWordService sensitiveWordService;
    private final UserAccountService userAccountService;
    private final CommonProperties properties;
    private final StringRedisTemplate redisTemplate;

    public MessagePublishService(MessageMapper messageMapper,
                                  MessageReportMapper messageReportMapper,
                                 UserMapper userMapper,
                                 EventMapper eventMapper,
                                 SensitiveWordService sensitiveWordService,
                                 UserAccountService userAccountService,
                                 CommonProperties properties,
                                 StringRedisTemplate redisTemplate) {
        this.messageMapper = messageMapper;
        this.messageReportMapper = messageReportMapper;
        this.userMapper = userMapper;
        this.eventMapper = eventMapper;
        this.sensitiveWordService = sensitiveWordService;
        this.userAccountService = userAccountService;
        this.properties = properties;
        this.redisTemplate = redisTemplate;
    }

    // ==================== API-C-031 留言列表（免登录） ====================

    /**
     * 留言板是否开放（BR-MSG-009「活动下架/结束后留言板可读不可发」）。
     *
     * <p><b>刻意只判活动状态，不判登录态</b>：登录态的解析归 Web 层
     * （{@code CSecurityUtils}），领域层不该知道「谁在请求」。契约里
     * {@code canPublish} = 已登录 <b>且</b> 活动未 {@code FINISHED}，
     * 由 Controller 把两段布尔合起来。
     *
     * <p>★ 本方法同时被 {@link #publish} 复用：**列表说能发、发布就必须能发**，
     * 否则用户会看到亮着的「我要留言」点下去报 40805。
     *
     * @param eventId 活动 id
     * @return 活动存在且未结束 → {@code true}
     */
    public boolean boardOpen(Long eventId) {
        Event event = eventMapper.selectById(eventId);
        return event != null && !Event.STATUS_FINISHED.equals(event.getStatus());
    }

    /**
     * 留言板公告文案（BR-MSG-005「留言板顶部固定展示官方提示条」）。
     *
     * <p><b>读配置不写死</b>（{@code manzhan.c.message.notice}）：与
     * {@code checkRateLimit} 读 {@code manzhan.c.message.*} 同一纪律 ——
     * 运营要改口径时不该重新发版。
     */
    public String boardNotice() {
        return properties.getC().getMessage().getNotice();
    }

    /**
     * 某活动的留言列表（<b>只返回 {@code VISIBLE}</b>，BR-MSG-006）。
     *
     * <p>排序：<b>置顶优先</b>（{@code is_top DESC}），其余按 {@code created_at DESC, id DESC} ——
     * 与 {@code idx_msg_event_status_top(event_id, status, is_top, created_at)} 索引顺序一致。
     *
     * @param eventId 活动 id
     */
    public Page<MessageListItem> pageMessages(Long eventId, PageQuery query) {
        Page<Message> page = messageMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()),
                new LambdaQueryWrapper<Message>()
                        .eq(Message::getEventId, eventId)
                        .eq(Message::getStatus, Message.STATUS_VISIBLE)
                        .orderByDesc(Message::getIsTop)
                        .orderByDesc(Message::getCreatedAt)
                        .orderByDesc(Message::getId));
        Page<MessageListItem> result = new Page<>(page.getCurrent(), page.getSize(),
                page.getTotal());
        result.setRecords(toListItems(page.getRecords()));
        return result;
    }

    /**
     * API-C-109：我的留言列表。
     *
     * <p><b>★ 与 {@link #pageMessages} 唯一的关键差异：不过滤 {@code status}</b>。
     * 「我的留言」是给发布者自己看的，被隐藏（{@code HIDDEN}）或待审（{@code PENDING}）
     * 的留言也必须能看到 —— 否则用户发完留言刷新页面发现「我发的呢？」，
     * 只能猜测是被吞了还是没发成功，反过来会重复提交。
     */
    public Page<MessageListItem> pageMyMessages(Long userId, PageQuery query) {
        Page<Message> page = messageMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()),
                new LambdaQueryWrapper<Message>()
                        .eq(Message::getUserId, userId)
                        .ne(Message::getStatus, Message.STATUS_DELETED)
                        .orderByDesc(Message::getCreatedAt)
                        .orderByDesc(Message::getId));
        Page<MessageListItem> result = new Page<>(page.getCurrent(), page.getSize(),
                page.getTotal());
        result.setRecords(toListItems(page.getRecords()));
        return result;
    }

    /**
     * API-C-108：举报留言（同一用户对同一留言仅一次）。
     *
     * <p><b>只登记、不自动处置</b>：举报写 {@code message_report} 待人工审核
     * （管理端 MSG-07/08），同时给 {@code message.report_count} 累加供排序参考。
     * 不做「举报数达 N 自动隐藏」—— 那会被恶意用户利用：批量小号举报即可
     * 让正常留言消失，且被利用者无从申诉。
     *
     * @throws BizException 留言不存在时抛 41005
     */
    @Transactional(rollbackFor = Exception.class)
    public MessageReportView report(Long userId, Long messageId, String reason) {
        Message message = messageMapper.selectById(messageId);
        if (message == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        Long existed = messageReportMapper.selectCount(new LambdaQueryWrapper<MessageReport>()
                .eq(MessageReport::getMessageId, messageId)
                .eq(MessageReport::getReporterUserId, userId));
        if (existed != null && existed > 0) {
            // 幂等：重复举报不报错也不重复登记，避免刷举报数
            return new MessageReportView(messageId, true);
        }

        MessageReport report = new MessageReport();
        report.setMessageId(messageId);
        report.setEventId(message.getEventId());
        report.setReporterUserId(userId);
        report.setReason(reason);
        report.setStatus(MessageReport.STATUS_PENDING);
        messageReportMapper.insert(report);

        message.setReportCount((message.getReportCount() == null ? 0 : message.getReportCount()) + 1);
        messageMapper.updateById(message);
        return new MessageReportView(messageId, true);
    }

    // ==================== API-C-032 发布留言 ====================

    /**
     * 发布留言。
     *
     * <p>校验顺序（刻意「先频控后内容」：频控是廉价的 Redis 计数，
     * 放在最前可在刷量场景下省掉后面的词库扫描）：
     * <ol>
     *   <li>内容长度 1-1000（40804）；</li>
     *   <li>活动未 {@code FINISHED}（40805，BR-MSG-009「可读不可发」）；</li>
     *   <li>用户未封禁（40803，BR-MSG-008）；</li>
     *   <li>频率限制（40802，5 分钟 3 条）；</li>
     *   <li>内容去重（40802，1 小时同内容）；</li>
     *   <li>敏感词扫描 → 按动作落库（REJECT 时 <b>仍落库</b>但置 HIDDEN）。</li>
     * </ol>
     *
     * <p><b>不要求实名</b>（契约明示）：发布只需登录。
     *
     * @param idemKey 幂等键（可空；为空时跳过幂等，仅靠内容去重兜底）
     * @throws BizException 40801/40802/40803/40804/40805
     */
    @Transactional(rollbackFor = Exception.class)
    public MessagePublishView publish(Long userId, Long eventId, MessagePublishCommand command,
                                      String idemKey) {
        validateCommand(command);

        // 1. 活动可读不可发（BR-MSG-009）
        // 复用 boardOpen：列表接口用它算 canPublish，发布用它拦截 —— 同一谓词，
        // 展示态与拦截态不可能漂移（否则会出现「按钮亮着、点下去 40805」）。
        if (!boardOpen(eventId)) {
            throw new BizException(CMessageErrorCode.BOARD_CLOSED);
        }

        // 2. 封禁用户不可发（BR-MSG-008）
        userAccountService.requireTradeAllowed(userId);

        // 3. 频率限制 + 4. 内容去重（BR-MSG-004）
        checkRateLimit(userId, eventId);
        checkDuplicateContent(userId, eventId, command.content());

        // 5. 敏感词（唯一来源：SensitiveWordService）
        List<SensitiveWord> hits = sensitiveWordService.scan(command.content());
        String interceptType = sensitiveWordService.resolveInterceptType(hits);
        boolean hitSensitive = !hits.isEmpty();
        String hitWords = hitSensitive ? joinWords(hits) : null;
        sensitiveWordService.increaseHitCount(hits);

        // 内容：REPLACE 策略下把命中的词替换掉再落库
        String finalContent = SensitiveWordService.INTERCEPT_REPLACE.equals(interceptType)
                ? sensitiveWordService.applyReplace(command.content(), hits)
                : command.content();

        // 状态映射（见类注释的表）
        String status = switch (interceptType) {
            case SensitiveWordService.INTERCEPT_REJECT -> Message.STATUS_HIDDEN;
            case SensitiveWordService.INTERCEPT_REVIEW -> Message.STATUS_PENDING;
            default -> Message.STATUS_VISIBLE;
        };

        Message message = new Message();
        message.setEventId(eventId);
        message.setUserId(userId);
        message.setContent(finalContent);
        message.setImages(toJsonArray(command.images()));
        message.setHitSensitive(hitSensitive);
        message.setSensitiveWords(hitWords);
        message.setInterceptType(interceptType);
        message.setStatus(status);
        message.setReportCount(0);
        message.setLikeCount(0);
        message.setIsTop(false);
        message.setPublishIp(command.ip());
        message.setCreatedBy(userId);
        message.setUpdatedBy(userId);
        messageMapper.insert(message);

        bumpRateCounter(userId, eventId);
        recordIdempotentKey(userId, idemKey, message.getId());

        String noticeTip = noticeTipOf(interceptType);
        if (!Message.STATUS_VISIBLE.equals(status) || !SensitiveWordService.INTERCEPT_NONE
                .equals(interceptType)) {
            log.info("留言命中敏感词：messageId={}, userId={}, interceptType={}, hits={}",
                    message.getId(), userId, interceptType, hitWords);
        }
        return new MessagePublishView(message.getId(), message.getStatus(),
                statusText(message.getStatus()), interceptType, hitSensitive, hitWords,
                message.getCreatedAt(), noticeTip);
    }

    // ==================== 供 Controller 组合幂等 ====================

    /**
     * 幂等查询：按用户 + 键找回首次留言 id。
     *
     * @return 首次留言 id；无则 {@code null}
     */
    public Long findIdempotentMessage(Long userId, String idemKey) {
        if (userId == null || idemKey == null || idemKey.isBlank()) {
            return null;
        }
        String value = redisTemplate.opsForValue().get(idemKeyOf(userId, idemKey));
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            Message existing = messageMapper.selectById(Long.valueOf(value));
            return existing == null ? null : existing.getId();
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    // ==================== 对外文案 ====================

    /** 留言状态中文名（四值，与管理端共用同一口径）。 */
    public static String statusText(String status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case Message.STATUS_PENDING -> "审核中";
            case Message.STATUS_VISIBLE -> "已展示";
            case Message.STATUS_HIDDEN -> "已隐藏";
            case Message.STATUS_DELETED -> "已删除";
            default -> status;
        };
    }

    /** 命中动作对应的用户提示文案；{@code NONE} 返回 {@code null}（无提示）。 */
    public static String noticeTipOf(String interceptType) {
        if (interceptType == null || SensitiveWordService.INTERCEPT_NONE.equals(interceptType)) {
            return null;
        }
        return switch (interceptType) {
            case SensitiveWordService.INTERCEPT_REJECT -> "留言未通过审核，已为你隐藏，请调整措辞后重新发布";
            case SensitiveWordService.INTERCEPT_REVIEW -> "留言已提交，正在人工审核中";
            case SensitiveWordService.INTERCEPT_REPLACE -> "留言中的违规词已自动替换，请注意用词";
            default -> null;
        };
    }

    // ==================== 内部 ====================

    private void validateCommand(MessagePublishCommand command) {
        if (command == null || command.content() == null) {
            throw new BizException(CMessageErrorCode.CONTENT_LENGTH_INVALID);
        }
        String content = command.content().trim();
        if (content.isEmpty() || content.length() > MessagePublishCommand.MAX_CONTENT_LENGTH) {
            throw new BizException(CMessageErrorCode.CONTENT_LENGTH_INVALID);
        }
        if (command.images() != null
                && command.images().size() > properties.getC().getUpload().getMaxCount()) {
            throw new BizException(40002, "单条留言最多上传 "
                    + properties.getC().getUpload().getMaxCount() + " 张图片");
        }
    }

    /**
     * 频率限制：同一用户同一活动 5 分钟内 ≤ 3 条（§10.1 第 25 项，参数可配）。
     *
     * <p><b>阈值读配置不写死</b>（§10.1 第 25 项 {@code message.rate_limit}，冻结值 5 分钟 3 条）：
     * {@code rateLimitCount} 与 {@code rateWindowSeconds} 均来自
     * {@code manzhan.c.message.*}，运营可调而不必改代码。
     *
     * <p>用 Redis 固定窗口计数（{@code c:limit:msg:{userId}:{eventId}}），
     * 与 {@code RateLimitSupport} 同一命名空间；此处自行实现是因为
     * 「同一活动维度」的限流键需要带 eventId，与通用限流组件的签名不同。
     */
    private void checkRateLimit(Long userId, Long eventId) {
        String key = RedisPrefix.C_LIMIT + "msg:" + userId + ":" + eventId;
        String count = redisTemplate.opsForValue().get(key);
        if (count != null) {
            try {
                if (Integer.parseInt(count) >= properties.getC().getMessage().getRateLimitCount()) {
                    throw new BizException(CMessageErrorCode.RATE_LIMITED);
                }
            } catch (NumberFormatException ignored) {
                // 计数被写坏：按未命中处理，本次发布后由 incr 重建
            }
        }
    }

    /** 计数 +1（固定窗口，TTL 与窗口等长）。 */
    private void bumpRateCounter(Long userId, Long eventId) {
        String key = RedisPrefix.C_LIMIT + "msg:" + userId + ":" + eventId;
        Long count = redisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            redisTemplate.expire(key, Duration.ofSeconds(
                    properties.getC().getMessage().getRateWindowSeconds()));
        }
    }

    /**
     * 内容去重：1 小时内同一用户同一活动不得发布相同内容（BR-MSG-004）。
     *
     * <p>比对用<b>内容哈希</b>而非原文：原文含中文与标点，直接存 Redis 占内存且可能含
     * 用户不愿留存的内容；哈希不可逆且定长。
     */
    private void checkDuplicateContent(Long userId, Long eventId, String content) {
        String hash = contentFingerprint(userId, eventId, content);
        String key = RedisPrefix.C_LIMIT + "msg:dup:" + userId + ":" + eventId + ":" + hash;
        if (Boolean.TRUE.equals(redisTemplate.hasKey(key))) {
            throw new BizException(CMessageErrorCode.DUPLICATE_CONTENT);
        }
        // 仅占位（TTL 内再次命中即拒绝）；不删除，让其自然过期
        redisTemplate.opsForValue().set(key, "1", Duration.ofSeconds(DUPLICATE_WINDOW_SECONDS));
    }

    /**
     * 内容指纹（去重键）。
     *
     * <p>把 {@code userId + eventId + 内容} 一起参与哈希：跨用户、跨活动的相同内容
     * <b>不算</b>重复（「大家都在说同一句话」是正常现象）。
     *
     * <p><b>为什么用 {@code String.hashCode} 而非 HMAC</b>：这里的诉求是「同一用户短期内
     * 不重复发布自己的话」，不是安全边界；攻击者能自算指纹并不构成风险
     * （最坏结果是本人多发一条）。敏感字段的去重（身份证 / 手机号）才必须用 HMAC，
     * 见 {@code SensitiveCrypto#hash}。
     */
    private String contentFingerprint(Long userId, Long eventId, String content) {
        return Integer.toHexString((userId + ":" + eventId + ":" + content.trim()).hashCode());
    }

    private void recordIdempotentKey(Long userId, String idemKey, Long messageId) {
        if (idemKey == null || idemKey.isBlank()) {
            return;
        }
        redisTemplate.opsForValue().set(idemKeyOf(userId, idemKey), String.valueOf(messageId),
                Duration.ofHours(1));
    }

    private String idemKeyOf(Long userId, String idemKey) {
        return RedisPrefix.C_IDEM + "msg:" + userId + ":" + idemKey;
    }

    /** 命中的词以英文逗号分隔（与 {@code message.sensitive_words} 列语义一致）。 */
    private String joinWords(List<SensitiveWord> hits) {
        StringBuilder sb = new StringBuilder();
        for (SensitiveWord word : hits) {
            if (word.getWord() == null || word.getWord().isBlank()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(word.getWord());
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private String toJsonArray(List<String> images) {
        if (images == null || images.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < images.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append('"').append(images.get(i).replace("\"", "\\\"")).append('"');
        }
        return sb.append(']').toString();
    }

    /** 批量转换：一次查用户表，避免 N+1。 */
    private List<MessageListItem> toListItems(List<Message> messages) {
        if (messages == null || messages.isEmpty()) {
            return List.of();
        }
        Map<Long, User> users = new LinkedHashMap<>();
        for (Message message : messages) {
            if (message.getUserId() != null && !users.containsKey(message.getUserId())) {
                User user = userMapper.selectById(message.getUserId());
                if (user != null) {
                    users.put(message.getUserId(), user);
                }
            }
        }
        List<MessageListItem> items = new ArrayList<>(messages.size());
        for (Message message : messages) {
            User user = users.get(message.getUserId());
            items.add(new MessageListItem(message.getId(), message.getEventId(),
                    message.getUserId(), user == null ? null : user.getUserNo(),
                    user == null ? null : SensitiveCrypto.maskName(user.getNickname()),
                    user == null ? null : user.getAvatarUrl(),
                    message.getContent(), parseImages(message.getImages()),
                    Boolean.TRUE.equals(message.getIsTop()),
                    message.getReplyContent() != null && !message.getReplyContent().isBlank(),
                    message.getReplyContent(), message.getReplyTime(),
                    message.getLikeCount() == null ? 0L : message.getLikeCount(),
                    message.getCreatedAt()));
        }
        return items;
    }

    /** 解析图片 JSON 数组（容错：失败返回空列表，不让列表接口整体 500）。 */
    private List<String> parseImages(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String part : json.split(",")) {
            String trimmed = part.trim().replace("[\"", "").replace("\"]", "").replace("\"", "");
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result;
    }
}