package com.manzhan.domain.ticket.model;

import com.manzhan.domain.ticket.entity.Pass;

import java.time.LocalDateTime;

/**
 * 管理端通行证扫码结果（VER-P01，{@code POST /api/admin/pass/scan} 的出参）。
 *
 * <p><b>只读语义</b>：本视图是「查身份」，核验动作只累加
 * {@code verify_count} 与刷新三个核验时间/操作人字段，<b>不改 {@code pass.status}</b>
 * （BR-PASS-008：通行证无 {@code USED} 态，核验只认身份不改状态）。
 *
 * <p><b>实名字段策略（关键）</b>：
 * <ul>
 *   <li>{@link #realnameMask()} / {@link #idCardMask()} 是<b>始终返回</b>的脱敏值
 *       （{@code pass.realname_mask} 快照 + {@code realname.id_card_mask} 证件尾号脱敏），
 *       它们不需要解密，不因密钥缺失而不可用；</li>
 *   <li>{@link #realnamePlain()} / {@link #idCardPlain()} 是<b>可选明文</b>，
 *       仅当调用方持有 {@code adm:pass:identity} 且 AES 密钥可用时才有值；</li>
 *   <li>密钥未配置时<b>优雅降级</b>：{@link #plaintextAvailable()} = {@code false}
 *       + {@link #plaintextNotice()} 给出明确说明，<b>整个扫码流程照常返回</b>，
 *       而不是抛异常把工作人员挡在核销台外。</li>
 * </ul>
 *
 * @param passId        通行证 id
 * @param passNo        通行证编号
 * @param passType      类型（<b>七值</b>，见 {@link Pass}）
 * @param passTypeName  类型中文名
 * @param eventId       绑定活动 id
 * @param eventTitle    活动标题
 * @param sessionId     核销台当前场次 id（请求入参回显，便于前端展示「本场次核验」）
 * @param sessionName   场次名
 * @param orgName       所属机构 / 社团
 * @param physicalPassNo 实体通行证编号（线下实物证件号）
 * @param realnameMask  持证人姓名脱敏（<b>始终有值</b>）
 * @param idCardMask    证件号脱敏（<b>始终有值</b>，无实名快照时为 null）
 * @param realnamePlain 姓名明文（可为 null，见类注释）
 * @param idCardPlain   证件号明文（可为 null，见类注释）
 * @param plaintextAvailable 明文是否可用（false = 无权限或密钥未配置）
 * @param plaintextNotice   明文不可用时的说明（可用时为 null）
 * @param validStart    有效期开始
 * @param validEnd      有效期结束
 * @param status        状态（<b>独立三值</b> UNUSED / EXPIRED / VOIDED；核验不改此值）
 * @param statusText    状态中文名
 * @param verifyCount   累计核验次数（本次扫码已 +1）
 * @param firstVerifyTime 首次核验时间（本次为首次时为当前时间）
 * @param lastVerifyTime  最近核验时间（= 本次扫码时刻）
 * @param verifiedToday 今日是否已核验（按 Asia/Shanghai 自然日）
 */
public record PassScanView(
        Long passId,
        String passNo,
        String passType,
        String passTypeName,
        Long eventId,
        String eventTitle,
        Long sessionId,
        String sessionName,
        String orgName,
        String physicalPassNo,
        String realnameMask,
        String idCardMask,
        String realnamePlain,
        String idCardPlain,
        boolean plaintextAvailable,
        String plaintextNotice,
        LocalDateTime validStart,
        LocalDateTime validEnd,
        String status,
        String statusText,
        int verifyCount,
        LocalDateTime firstVerifyTime,
        LocalDateTime lastVerifyTime,
        boolean verifiedToday) {
}