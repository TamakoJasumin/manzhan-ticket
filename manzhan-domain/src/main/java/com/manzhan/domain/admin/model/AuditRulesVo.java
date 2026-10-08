package com.manzhan.domain.admin.model;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * CMS-12 内容审核规则（整包规则 JSON 的读 / 写模型）。
 *
 * <p>落库于 {@code cms_config} 单行（{@code config_key='audit.rules'}，
 * {@code config_group='AUDIT'}，{@code content_type='JSON'}）。
 * 规则<b>不复制词表</b>，只定义「命中动作策略」；词表仍由
 * {@code sensitive_word}（MSG-04/05/06）维护，故 GET 响应附带只读衍生统计
 * {@link #enabledWordCount}（启用中敏感词数）。
 *
 * <p>默认命中动作 {@code REJECT}，与 {@code message.intercept_type} 取值范围
 * （{@code NONE/REJECT/REVIEW/REPLACE}）对齐。
 *
 * @param enabled          规则总开关
 * @param defaultAction    兜底处置动作：NONE / REJECT / REVIEW / REPLACE
 * @param replacement      REPLACE 动作的默认替换符
 * @param levelAction      敏感词 level（WARN/REPLACE/INTERCEPT/REJECT）→ 处置动作的映射
 * @param remark           备注
 * @param enabledWordCount 只读衍生：启用中敏感词数
 * @param updatedAt        最后保存时间（未落库时为 null）
 * @param updatedBy        最后保存人（未落库时为 null）
 */
public record AuditRulesVo(
        boolean enabled,
        String defaultAction,
        String replacement,
        Map<String, String> levelAction,
        String remark,
        long enabledWordCount,
        LocalDateTime updatedAt,
        Long updatedBy) {
}
