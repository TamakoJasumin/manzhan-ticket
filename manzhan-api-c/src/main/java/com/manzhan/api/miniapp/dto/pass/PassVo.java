package com.manzhan.api.miniapp.dto.pass;

import java.time.LocalDateTime;
import java.util.List;

/**
 * API-C-036 通行证列表项。
 *
 * <p><b>{@code type} 七值</b>（BR-PASS-001）：{@code COSER_FREE} /
 * {@code OFFICIAL_PHOTOGRAPHER} / {@code STAFF} / {@code EXHIBITOR} /
 * {@code PARTNER} / {@code GUEST} / {@code PRESS}。
 * 与 {@code pass_apply.pass_type}（<b>只有两值</b>）不是同一个集合，
 * 报名申请入口的六类型由主办方直接发放。
 *
 * @param passId         通行证 ID
 * @param passNo         通行证编号
 * @param type           类型（七值）
 * @param typeName       类型中文名
 * @param eventId        活动 ID
 * @param eventTitle     活动标题
 * @param coverUrl       活动封面
 * @param orgName        所属机构 / 社团
 * @param realnameMask   持证人姓名脱敏
 * @param validStart     有效期开始
 * @param validEnd       有效期结束
 * @param status         状态（独立三值 UNUSED / EXPIRED / VOIDED）
 * @param statusText     状态中文名
 * @param actions        可用操作（当前仅 VIEW_QR）
 */
public record PassVo(
        Long passId,
        String passNo,
        String type,
        String typeName,
        Long eventId,
        String eventTitle,
        String coverUrl,
        String orgName,
        String realnameMask,
        LocalDateTime validStart,
        LocalDateTime validEnd,
        String status,
        String statusText,
        List<String> actions) {
}
