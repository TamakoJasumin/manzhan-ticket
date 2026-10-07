package com.manzhan.api.miniapp.dto;

import java.io.Serializable;
import java.util.List;

/**
 * C 端分页响应体。
 *
 * <p><b>与 {@code PageResult} 的唯一区别：多一个 {@code hasNext}</b>（Part B.3 标注「新增字段」）。
 * 小程序端是「上拉加载更多」交互，没有「总页数」概念，只需要知道**还有没有下一页** ——
 * 少一次 {@code count} 往返，移动端列表体验更直接。
 *
 * <p>{@code list} / {@code total} / {@code pageNum} / {@code pageSize} 与
 * {@code PageResult} 完全一致，故两端响应体可互换解析。
 *
 * @param <T> 列表元素类型（必须是<b>已按契约命名的 VO</b>，不是 domain 实体 ——
 *            domain 实体带密文列与内部字段，不能直接出网）
 */
public class PageVo<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    private List<T> list;

    /** 总条数（前端展示「第 N 条」与空态文案用） */
    private long total;

    private long pageNum;

    private long pageSize;

    /** 是否还有下一页（{@code pageNum * pageSize < total}） */
    private boolean hasNext;

    public PageVo() {
    }

    public PageVo(List<T> list, long total, long pageNum, long pageSize) {
        this.list = list;
        this.total = total;
        this.pageNum = pageNum;
        this.pageSize = pageSize;
        this.hasNext = pageNum * pageSize < total;
    }

    /** 由 MyBatis-Plus 分页对象构造：{@code records → list}，并按契约算 {@code hasNext}。 */
    public static <T> PageVo<T> of(List<T> list, long total, long pageNum, long pageSize) {
        return new PageVo<>(list, total, pageNum, pageSize);
    }

    /** 空页（服务在某些分支直接返回空结果时使用，避免各处重复 new）。 */
    public static <T> PageVo<T> empty(long pageNum, long pageSize) {
        return new PageVo<>(List.of(), 0L, pageNum, pageSize);
    }

    public List<T> getList() {
        return list;
    }

    public void setList(List<T> list) {
        this.list = list;
    }

    public long getTotal() {
        return total;
    }

    public void setTotal(long total) {
        this.total = total;
    }

    public long getPageNum() {
        return pageNum;
    }

    public void setPageNum(long pageNum) {
        this.pageNum = pageNum;
    }

    public long getPageSize() {
        return pageSize;
    }

    public void setPageSize(long pageSize) {
        this.pageSize = pageSize;
    }

    public boolean isHasNext() {
        return hasNext;
    }

    public void setHasNext(boolean hasNext) {
        this.hasNext = hasNext;
    }
}