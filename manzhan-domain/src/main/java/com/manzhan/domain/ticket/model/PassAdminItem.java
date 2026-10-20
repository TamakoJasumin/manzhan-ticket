package com.manzhan.domain.ticket.model;

import java.time.LocalDateTime;

/**
 * 管理端「通行证发放记录」行（V7 新增）。
 *
 * <p><b>为什么需要这个列表</b>：本轮之后 {@code COSER_FREE} / {@code OFFICIAL_PHOTOGRAPHER} /
 * {@code STAFF} 三类证都不再经过 {@code pass_apply}（报名审核或签到直接发），
 * 申证列表里永远看不到它们。若不给运营一个「全部证」的入口，发证就是黑盒 ——
 * 只能连库核对，线下对账也无法回答「这个人到底有没有证」。
 *
 * <p>字段口径：
 * <ul>
 *   <li>{@code source} / {@code sourceText}：APPLY 申证 / SIGNUP 报名 / ADMIN 直发，
 *       让运营一眼看出这张证是「用户申请的」「报名给的」还是「我们发的」；</li>
 *   <li>{@code physicalPassNo}：实体证号，线下领证后由运营补录（本轮只读展示）；</li>
 *   <li>{@code verifyCount}：累计核验次数 —— 注意它不是「使用次数」，
 *       通行证核验不改状态（BR-PASS-008），该值只用于观察现场流量。</li>
 * </ul>
 *
 * <p>计数类字段（{@code verifyCount}）用 {@code Integer}：管理端全局 Jackson 把 Long
 * 序列化成字符串，前端做数值运算会变成字符串拼接。
 */
public record PassAdminItem(
        Long id,
        String passNo,
        String type,
        String typeText,
        Long eventId,
        String eventTitle,
        Long userId,
        String userNo,
        String nickname,
        String realnameMask,
        String physicalPassNo,
        LocalDateTime validStart,
        LocalDateTime validEnd,
        String status,
        String statusText,
        Integer verifyCount,
        String source,
        String sourceText,
        LocalDateTime createdAt) {
}
