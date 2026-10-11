package com.manzhan.api.miniapp.dto.cms;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 字典（API-C-116）。
 *
 * @param dictCode 字典编码
 * @param items    字典项；无数据时为空数组
 */
public record DictVo(
        @Schema(description = "字典编码") String dictCode,
        @Schema(description = "字典项（按 sort 升序）") List<DictItemVo> items) {

    /**
     * 字典项。
     *
     * @param value 实际取值（提交后端用）
     * @param label 展示文案（给用户看）
     */
    public record DictItemVo(
            @Schema(description = "取值") String value,
            @Schema(description = "展示文案") String label) {
    }
}
