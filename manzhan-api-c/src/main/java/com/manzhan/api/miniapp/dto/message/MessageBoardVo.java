package com.manzhan.api.miniapp.dto.message;

import java.util.List;

/**
 * API-C-031 留言列表响应（<b>留言板级</b>字段 + 分页体，扁平结构）。
 *
 * <p><b>为什么不能只回 {@code PageVo}</b>：契约 §5.8 的 {@code data} 里除了
 * {@code list/total/pageNum/pageSize/hasNext}，还有两个<b>板级</b>字段 ——
 * {@code notice}（BR-MSG-005 公告条）与 {@code canPublish}（当前能否发布）。
 * 早期实现直接回了裸 {@code PageVo}，导致前端读到的 {@code notice} 恒为空，
 * 而详情页的留言板区块门条件是「有留言 <b>或</b> 有公告」——
 * 于是<b>零留言的活动整块留言板（含「我要留言」入口与空态）都不渲染</b>。
 *
 * <p>分页字段刻意沿用 {@code long}（与 {@link com.manzhan.api.miniapp.dto.PageVo}
 * 完全同类型），保持「两端响应体可互换解析」的既有约定。
 *
 * @param notice      留言板公告文案（BR-MSG-005，来源 {@code manzhan.c.message.notice}）
 * @param canPublish  当前是否可发布：<b>已登录 且 活动未 {@code FINISHED}</b>（游客恒 {@code false}）
 * @param list        留言列表（仅 {@code VISIBLE}，置顶优先，时间倒序）
 * @param total       总条数
 * @param pageNum     当前页码
 * @param pageSize    每页条数
 * @param hasNext     是否还有下一页
 */
public record MessageBoardVo(
        String notice,
        boolean canPublish,
        List<MessageListVo> list,
        long total,
        long pageNum,
        long pageSize,
        boolean hasNext) {
}
