package com.manzhan.domain.message.model;

import java.util.List;

/**
 * MSG-05 敏感词「新增 / 批量导入」的结果明细（ADM-I03）。
 *
 * <p>契约只标了「成功 / 跳过明细」，这里给出四组数字 + 两个明细列表，便于前端直接
 * 展示「导入 120 个，成功 118 个，跳过 2 个：xxx / yyy」。
 *
 * @param receivedCount  去重后参与处理的词数（同一批次内的重复词也在此被合并）
 * @param createdCount   实际入库词数
 * @param skippedCount   因库内已存在而被跳过的词数
 * @param duplicatedWords 被跳过的词明细
 * @param createdIds     新增成功的主键（Long 原样返回，JacksonConfig 统一转字符串）
 */
public record SensitiveWordImportResult(
        int receivedCount,
        int createdCount,
        int skippedCount,
        List<String> duplicatedWords,
        List<Long> createdIds) {
}
