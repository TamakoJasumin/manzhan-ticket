package com.manzhan.api.admin.dto.message;

import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * MSG-05 新增 / 批量导入敏感词的请求体（ADM-I03）。
 *
 * <p>两种填法（前端二选一，后端在控制器里合并）：
 * <ul>
 *   <li>单个词：{@code {"word": "票贩子", "level": "INTERCEPT"}}</li>
 *   <li>批量： {@code {"words": ["票贩子", "加价"], "level": "REPLACE", "replacement": "***"}}</li>
 * </ul>
 *
 * @param words       敏感词数组（批量导入）
 * @param word        单个敏感词（与 words 互斥/互补）
 * @param level       命中动作：WARN / REPLACE / INTERCEPT / REJECT，缺省 WARN
 * @param replacement REPLACE 时的替换字符，缺省 {@code ***}
 * @param remark      备注
 */
public record SensitiveWordImportRequest(
        @Size(max = 1000, message = "单次最多导入 1000 个敏感词") List<String> words,
        String word,
        String level,
        String replacement,
        String remark) {
}
