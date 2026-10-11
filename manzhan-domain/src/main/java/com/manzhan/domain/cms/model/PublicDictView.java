package com.manzhan.domain.cms.model;

import java.util.List;

/**
 * 字典视图（API-C-116）。
 *
 * @param dictCode 字典编码
 * @param items    字典项（按 sort 升序）；无数据时为空列表，永不为 null
 */
public record PublicDictView(
        String dictCode,
        List<DictItem> items) {

    /**
     * 字典项。
     *
     * @param value 实际取值（提交给后端用）
     * @param label 展示文案（给用户看）
     */
    public record DictItem(String value, String label) {
    }
}
