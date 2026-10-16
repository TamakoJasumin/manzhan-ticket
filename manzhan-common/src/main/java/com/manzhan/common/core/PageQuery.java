package com.manzhan.common.core;

import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;

/**
 * 分页请求基类。
 *
 * <p>契约（docs/API-CONTRACTS.md（管理端篇） §2.5）：{@code pageNum} 默认 1、{@code pageSize} 默认 20、
 * 最大 100，超出按 100 处理。排序统一 {@code created_at DESC, id DESC}。
 *
 * <p>各模块的查询 DTO 继承本类，通过 {@link #normalizedPageNum()} / {@link #normalizedPageSize()}
 * 取得已归一化的值，避免把边界处理散落在各处。
 */
@Getter
@Setter
public class PageQuery implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final long DEFAULT_PAGE_NUM = 1L;
    public static final long DEFAULT_PAGE_SIZE = 20L;
    public static final long MAX_PAGE_SIZE = 100L;

    private Long pageNum;

    private Long pageSize;

    /** 页码归一化：缺失或小于 1 时取 1。 */
    public long normalizedPageNum() {
        return (pageNum == null || pageNum < DEFAULT_PAGE_NUM) ? DEFAULT_PAGE_NUM : pageNum;
    }

    /** 每页条数归一化：缺失取默认 20，越界上限取 100。 */
    public long normalizedPageSize() {
        if (pageSize == null || pageSize < 1L) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(pageSize, MAX_PAGE_SIZE);
    }
}
