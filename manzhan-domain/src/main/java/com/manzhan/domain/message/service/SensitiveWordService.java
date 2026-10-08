package com.manzhan.domain.message.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.message.entity.SensitiveWord;
import com.manzhan.domain.message.error.MessageErrorCode;
import com.manzhan.domain.message.mapper.SensitiveWordMapper;
import com.manzhan.domain.message.model.SensitiveWordImportResult;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 留言敏感词领域服务（MSG-04/05/06，ADM-I03）。
 *
 * <p><b>唯一约束</b>：{@code sensitive_word.word} 唯一。因此「批量导入」的语义是
 * <b>先按 word 去重（批次内 + 库内），只插入不存在的词</b>，并把被跳过的词原样回给前端；
 * 全部被跳过（一个都没写进去）时抛 {@code 40813}（契约 MSG-05 的错误码）。
 *
 * <p><b>关于「立即刷新缓存」</b>：契约 MSG-05 的措辞「新增/批量导入敏感词（立即刷新缓存）」
 * 假定存在一个敏感词缓存组件。当前项目<b>没有</b> C 端敏感词过滤缓存实现，
 * 故这里不凭空造一个 Redis key，而是留出语义明确的空实现
 * {@link #refreshSensitiveWordCache()}；待 C 端接入敏感词过滤并引入缓存后在此落地，
 * 调用点位保持不变（见该方法注释）。
 */
@Service
public class SensitiveWordService {

    /** 单次导入的词数上限（保护数据库与请求体，超限提示分批） */
    private static final int MAX_IMPORT_SIZE = 1000;

    /** 单个敏感词的最大长度 */
    private static final int MAX_WORD_LENGTH = 50;

    /** REPLACE 策略未指定替换字符时的兜底值 */
    private static final String DEFAULT_REPLACEMENT = "***";

    private final SensitiveWordMapper sensitiveWordMapper;

    public SensitiveWordService(SensitiveWordMapper sensitiveWordMapper) {
        this.sensitiveWordMapper = sensitiveWordMapper;
    }

    /**
     * MSG-04：敏感词列表。
     *
     * @param keyword 匹配敏感词（模糊）
     * @param status  精确状态：ENABLED / DISABLED
     * @return 按 created_at 倒序的分页结果
     */
    public Page<SensitiveWord> pageWords(String keyword, String status, PageQuery query) {
        LambdaQueryWrapper<SensitiveWord> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(SensitiveWord::getWord, keyword.trim());
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(SensitiveWord::getStatus, status.trim());
        }
        wrapper.orderByDesc(SensitiveWord::getCreatedAt).orderByDesc(SensitiveWord::getId);
        return sensitiveWordMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    /**
     * MSG-05：新增 / 批量导入敏感词。
     *
     * <p>流程：入参清洗（去空白、丢空串）→ 批次内去重 → 查库取出已存在集合 →
     * 逐条插入不存在的词 → 刷新缓存 → 返回明细。
     *
     * @param words       待导入的词（已由控制器合并单个词 / 词数组）
     * @param level       命中动作：WARN / REPLACE / INTERCEPT / REJECT，空则 WARN
     * @param replacement 替换字符，level = REPLACE 为空时用 {@code ***}
     * @return 成功 / 跳过明细
     */
    public SensitiveWordImportResult importWords(Long operatorId, List<String> words,
                                                 String level, String replacement, String remark) {
        if (words == null || words.isEmpty()) {
            throw new BizException(40002, "请提供至少一个敏感词");
        }
        String finalLevel = normalizeLevel(level);
        String finalReplacement = normalizeReplacement(finalLevel, replacement);

        // 批次内去重（保持原始顺序，便于展示「跳过明细」）
        Set<String> distinct = new LinkedHashSet<>();
        for (String raw : words) {
            String word = raw == null ? "" : raw.trim();
            if (word.isEmpty()) {
                continue;
            }
            if (word.length() > MAX_WORD_LENGTH) {
                throw new BizException(40002, "单个敏感词长度不能超过 " + MAX_WORD_LENGTH + " 个字符：" + word);
            }
            distinct.add(word);
        }
        if (distinct.isEmpty()) {
            throw new BizException(40002, "请提供至少一个非空敏感词");
        }
        if (distinct.size() > MAX_IMPORT_SIZE) {
            throw new BizException(40002, "单次最多导入 " + MAX_IMPORT_SIZE + " 个敏感词，请分批提交");
        }

        // 库内已存在的词（一次查回，避免逐词 count）
        Set<String> existing = new LinkedHashSet<>();
        for (SensitiveWord hit : sensitiveWordMapper.selectList(
                new LambdaQueryWrapper<SensitiveWord>().in(SensitiveWord::getWord, distinct))) {
            existing.add(hit.getWord());
        }

        List<String> duplicatedWords = new ArrayList<>();
        List<Long> createdIds = new ArrayList<>();
        for (String word : distinct) {
            if (existing.contains(word)) {
                duplicatedWords.add(word);
                continue;
            }
            SensitiveWord entity = new SensitiveWord();
            entity.setWord(word);
            entity.setLevel(finalLevel);
            entity.setReplacement(finalReplacement);
            entity.setHitCount(0);
            entity.setStatus(SensitiveWord.STATUS_ENABLED);
            entity.setRemark(remark);
            entity.setCreatedBy(operatorId);
            entity.setUpdatedBy(operatorId);
            sensitiveWordMapper.insert(entity);
            createdIds.add(entity.getId());
        }

        if (createdIds.isEmpty()) {
            // 契约 MSG-05：重复新增 → 40813
            throw new BizException(MessageErrorCode.SENSITIVE_WORD_EXISTS);
        }
        refreshSensitiveWordCache();
        return new SensitiveWordImportResult(
                distinct.size(), createdIds.size(), duplicatedWords.size(),
                List.copyOf(duplicatedWords), List.copyOf(createdIds));
    }

    /**
     * MSG-06：启用 / 停用敏感词（幂等）。
     *
     * @param status 目标状态：ENABLED / DISABLED
     */
    public SensitiveWord updateStatus(Long operatorId, Long id, String status) {
        if (!SensitiveWord.STATUS_ENABLED.equals(status) && !SensitiveWord.STATUS_DISABLED.equals(status)) {
            throw new BizException(40002, "状态仅支持 ENABLED / DISABLED");
        }
        SensitiveWord word = requireWord(id); // 不存在 → 40050
        if (status.equals(word.getStatus())) {
            return word; // 幂等：重复提交不改变数据
        }
        word.setStatus(status);
        word.setUpdatedBy(operatorId);
        sensitiveWordMapper.updateById(word);
        refreshSensitiveWordCache();
        return word;
    }

    /** 按 id 取敏感词，不存在抛 {@code 40050}（契约 MSG-06）。 */
    public SensitiveWord requireWord(Long id) {
        SensitiveWord word = sensitiveWordMapper.selectById(id);
        if (word == null) {
            throw new BizException(com.manzhan.common.error.CommonErrorCode.NOT_FOUND);
        }
        return word;
    }

    /**
     * CMS-12 只读衍生统计：启用中敏感词条数（随 {@code GET /cms/audit-rules} 返回，让运营
     * 知道审核规则作用在多大的词库上）。词表本身不由审核规则维护。
     */
    public long enabledWordCount() {
        Long count = sensitiveWordMapper.selectCount(
                new LambdaQueryWrapper<SensitiveWord>()
                        .eq(SensitiveWord::getStatus, SensitiveWord.STATUS_ENABLED));
        return count == null ? 0L : count;
    }

    /**
     * 【已知未完成点】刷新敏感词缓存。
     *
     * <p>契约 MSG-05/06 要求词库变更后「立即刷新缓存」。当前项目既没有 C 端敏感词过滤组件，
     * 也没有对应的缓存 key 约定，这里<b>刻意不实现</b>（不造一个没人读的 Redis key 冒充完成），
     * 只保留调用点位与中文说明：
     *
     * <pre>
     *   待 C 端接入敏感词过滤（如在 manzhan-api-c 引入基于 Aho-Corasick 的过滤器，
     *   以 biz:sensitive:words 之类的 key 缓存词表）后，本方法应改为：
     *     1) 删除/重建该缓存；或 2) 发布词表变更事件由 C 端各实例自行 reload。
     * </pre>
     *
     * <p>在此之前词库变更对新留言的下一次生效（无缓存即实时读表）。
     */
    private void refreshSensitiveWordCache() {
        // no-op：等待 C 端敏感词过滤 + 词表缓存组件接入后实现，见方法注释。
    }

    private String normalizeLevel(String level) {
        if (level == null || level.isBlank()) {
            return SensitiveWord.LEVEL_WARN;
        }
        String trimmed = level.trim();
        if (SensitiveWord.LEVEL_WARN.equals(trimmed)
                || SensitiveWord.LEVEL_REPLACE.equals(trimmed)
                || SensitiveWord.LEVEL_INTERCEPT.equals(trimmed)
                || SensitiveWord.LEVEL_REJECT.equals(trimmed)) {
            return trimmed;
        }
        throw new BizException(40002, "命中动作仅支持 WARN / REPLACE / INTERCEPT / REJECT");
    }

    private String normalizeReplacement(String level, String replacement) {
        String trimmed = replacement == null ? "" : replacement.trim();
        if (SensitiveWord.LEVEL_REPLACE.equals(level) && trimmed.isEmpty()) {
            return DEFAULT_REPLACEMENT;
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    // ==================== C 端发布留言的匹配能力（追加，不改既有方法签名） ====================

    /**
     * 扫描内容命中的启用中敏感词。
     *
     * <p><b>为什么放在这里而不是 C 端的 {@code MessagePublishService}</b>：
     * 敏感词<b>词库</b>与<b>命中动作</b>是同一件事的两面，且必须两端一致 ——
     * 若 C 端自己查一次词库自己判动作，而管理端又有一套，两边的
     * 「启用状态过滤 / 忽略大小写 / 命中后动作优先级」迟早漂移。
     * 故<b>匹配能力收敛在本类</b>（词库唯一入口），
     * C 端 {@code MessagePublishService} 只负责「拿到命中结果后怎么落库」。
     *
     * <p><b>匹配口径</b>：
     * <ul>
     *   <li>只取 {@code status = ENABLED} 的词（停用词不生效）；</li>
     *   <li>不区分大小写（英文词表需要），故统一小写后比对；</li>
     *   <li>子串包含即命中（无需分词边界）—— 宁可多拦，
     *       因为漏放违规内容的后果（合规风险）远大于误拦（用户改一下措辞）。</li>
     * </ul>
     *
     * <p><b>性能</b>：朴素子串匹配是 {@code O(词数 × 内容长度)}。
     * 词库是千级、留言 1000 字，最坏约 10^6 次字符比较，单次请求可接受；
     * 词库上万后应改为 Aho-Corasick 自动机（升级时只需替换本方法实现，
     * 调用方不受影响 —— 这也是把方法收敛在此处的收益）。
     *
     * @param content 待检内容（可空）
     * @return 命中的词（按词库 id 升序，保证结果稳定可测）；未命中返回空列表
     */
    public List<SensitiveWord> scan(String content) {
        if (content == null || content.isBlank()) {
            return List.of();
        }
        String lowerContent = content.toLowerCase();
        List<SensitiveWord> enabled = sensitiveWordMapper.selectList(
                new LambdaQueryWrapper<SensitiveWord>()
                        .eq(SensitiveWord::getStatus, SensitiveWord.STATUS_ENABLED)
                        .orderByAsc(SensitiveWord::getId));
        List<SensitiveWord> hits = new ArrayList<>();
        for (SensitiveWord word : enabled) {
            String target = word.getWord();
            if (target == null || target.isBlank()) {
                continue;
            }
            if (lowerContent.contains(target.toLowerCase())) {
                hits.add(word);
            }
        }
        return hits;
    }

    /**
     * 把命中的词按「动作优先级」归并为单一处置动作。
     *
     * <p><b>优先级（严 → 宽）</b>：{@code REJECT > INTERCEPT > REPLACE > WARN}。
     * 取最严动作的原因：用户已经违规发布时，温和提示（WARN）等于没拦；
     * 而 REJECT 与 INTERCEPT 同时命中时按 REJECT 处理，保证「拦截不展示」的口径确定。
     *
     * <p>动作名与 {@code message.intercept_type} 列取值<b>同名</b>
     * （{@code REJECT / REVIEW / REPLACE / NONE}，§10.1 第 24 项已裁决统一），
     * 故这里做一次显式映射而非直接落 level，避免把 {@code INTERCEPT} 写进列里。
     *
     * @return 动作：无命中 → {@link #INTERCEPT_NONE}
     */
    public String resolveInterceptType(List<SensitiveWord> hits) {
        // TODO(CMS-12，本批不实现)：可选增强 —— 读取 cms_config(config_key='audit.rules') 的
        //  levelAction 映射，用「配置的动作策略」覆盖下面的 level→动作 硬编码映射。
        //  本批只提供审核规则的读写接口并把默认包写入配置；此消费改造会波及 C 端留言链路
        //  （小程序），故留待后续批次，方法签名与调用点位保持不变。
        if (hits == null || hits.isEmpty()) {
            return INTERCEPT_NONE;
        }
        boolean reject = false;
        boolean intercept = false;
        boolean replace = false;
        for (SensitiveWord word : hits) {
            String level = word.getLevel();
            if (SensitiveWord.LEVEL_REJECT.equals(level)) {
                reject = true;
            } else if (SensitiveWord.LEVEL_INTERCEPT.equals(level)) {
                intercept = true;
            } else if (SensitiveWord.LEVEL_REPLACE.equals(level)) {
                replace = true;
            }
        }
        if (reject) {
            return INTERCEPT_REJECT;
        }
        if (intercept) {
            return INTERCEPT_REVIEW;
        }
        if (replace) {
            return INTERCEPT_REPLACE;
        }
        // 仅命中 WARN：放行并留痕，交由管理端巡检
        return INTERCEPT_NONE;
    }

    /**
     * 按命中词执行替换（{@code REPLACE} 策略）。
     *
     * <p>未指定替换符时用 {@code ***}（{@link #DEFAULT_REPLACEMENT}）。
     *
     * @return 替换后的内容；无替换类命中时原样返回
     */
    public String applyReplace(String content, List<SensitiveWord> hits) {
        if (content == null || hits == null || hits.isEmpty()) {
            return content;
        }
        String result = content;
        for (SensitiveWord word : hits) {
            if (!SensitiveWord.LEVEL_REPLACE.equals(word.getLevel())
                    || word.getWord() == null || word.getWord().isBlank()) {
                continue;
            }
            String replacement = word.getReplacement() == null || word.getReplacement().isBlank()
                    ? DEFAULT_REPLACEMENT : word.getReplacement();
            result = result.replaceAll(java.util.regex.Pattern.quote(word.getWord()),
                    java.util.regex.Matcher.quoteReplacement(replacement));
        }
        return result;
    }

    /** 累加命中次数（管理端巡检「哪些词最常被触犯」用）。 */
    public void increaseHitCount(List<SensitiveWord> hits) {
        if (hits == null) {
            return;
        }
        for (SensitiveWord word : hits) {
            sensitiveWordMapper.update(null,
                    new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<SensitiveWord>()
                            .eq(SensitiveWord::getId, word.getId())
                            .setSql("hit_count = IFNULL(hit_count, 0) + 1"));
        }
    }

    // ==================== 拦截动作常量（与 message.intercept_type 列同名） ====================

    /** 未命中放行 */
    public static final String INTERCEPT_NONE = "NONE";

    /** 命中后拦截不展示（仍落库留痕） */
    public static final String INTERCEPT_REJECT = "REJECT";

    /** 命中后转人工待审 */
    public static final String INTERCEPT_REVIEW = "REVIEW";

    /** 命中后替换放行 */
    public static final String INTERCEPT_REPLACE = "REPLACE";
}
