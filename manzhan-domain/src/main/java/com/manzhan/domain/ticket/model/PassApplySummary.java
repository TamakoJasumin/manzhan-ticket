package com.manzhan.domain.ticket.model;

/**
 * 申证列表顶部统计（V7 新增，BR-VOL-006 配套）。
 *
 * <p><b>为什么需要</b>：老志愿者免票入场是「运营按本届情况放行」的判断，但
 * {@code pass_apply} 没有名额概念 —— 运营点「通过」时手里没有任何量化依据。
 * 本统计给出「本届已通过 N / 待审 M」，让判断有据可依，同时<b>不引入硬名额</b>
 * （2026-10-20 裁决：系统不替运营做放行决策）。
 *
 * <p><b>★ 四个计数刻意不受 {@code auditStatus} 过滤影响</b>：申证列表默认只查
 * {@code PENDING}，若统计跟着列表的审核状态过滤，「已通过」会永远是 0。
 * 调用方只传活动与类型（与列表的 eventId / passType 一致），状态维度由本类自己给。
 *
 * <p><b>类型必须是 {@code Integer} 而不是 {@code Long}</b>：管理端全局 Jackson 配置
 * 把 Long 序列化成字符串，前端拿到 "12" 再做加减会变成字符串拼接。
 *
 * @param eventId 统计范围的活动（null = 全站）
 * @param passType 统计范围的类型（null = 全部类型）
 * @param approved 已通过份数
 * @param pending 待审份数
 * @param returned 已退回份数（用户可重提，运营无需动作）
 * @param rejected 未通过份数
 */
public record PassApplySummary(
        Long eventId,
        String passType,
        Integer approved,
        Integer pending,
        Integer returned,
        Integer rejected) {
}
