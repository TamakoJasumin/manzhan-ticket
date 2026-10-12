package com.manzhan.domain.dict;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 字典快照的分组 / 排序工具（V3 字典实装）。
 *
 * <p>单独抽出来而不是塞进 {@link DictCacheSupport}，是为了让「快照长什么样」
 * 有一条可单测的纯函数路径——分组与排序规则不该只能靠跑起整个应用来验证。
 */
final class DictSnapshot {

    private DictSnapshot() {
    }

    /**
     * 把全量字典项按 {@code dictCode} 分组，组内按 {@code sort} 升序。
     *
     * <p>排序规则与全站口径一致（{@code sort} 升序、{@code sort} 相同时按 {@code id} 升序兜底，
     * 保证同一组内顺序稳定、可测）。本投影没有 {@code id}，故同 sort 时保持入参顺序
     * （{@code List.sort} 是稳定排序）——只要 loader 的 SQL 带 {@code ORDER BY}，结果即确定。
     *
     * @param all 全量字典项；null 视为空
     * @return dictCode → 组内列表；返回的 Map 与 List 均为不可变，调用方只读
     */
    static Map<String, List<DictEntry>> groupByCode(List<DictEntry> all) {
        if (all == null || all.isEmpty()) {
            return Map.of();
        }
        Map<String, List<DictEntry>> grouped = new LinkedHashMap<>();
        for (DictEntry entry : all) {
            if (entry == null || entry.dictCode() == null || entry.dictCode().isBlank()) {
                continue;
            }
            grouped.computeIfAbsent(entry.dictCode(), k -> new ArrayList<>()).add(entry);
        }
        Map<String, List<DictEntry>> result = new LinkedHashMap<>(grouped.size());
        grouped.forEach((code, entries) -> {
            entries.sort(Comparator.comparing(
                    e -> e.sort() == null ? Integer.MAX_VALUE : e.sort()));
            result.put(code, List.copyOf(entries));
        });
        return Map.copyOf(result);
    }
}