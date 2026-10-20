package com.manzhan.api.miniapp.dto.pass;

import java.time.LocalDateTime;

/**
 * API-C-037 通行证详情（含核验二维码）。
 *
 * <p><b>免票与入场语义（§10.2 D-04）</b>：入场凭证是<b>实体通行证</b>，
 * 电子通行证只承担「人证一致性核验」。故本视图给出 {@code entryCredentialNote}
 * 明确提示用户「凭实体证入场」，避免用户以为扫这个码就能进场。
 *
 * @param passId           通行证 ID
 * @param passNo           通行证编号
 * @param qrToken          二维码签名串
 * @param qrVersion        二维码版本号
 * @param type             类型（七值）
 * @param typeName         类型中文名
 * @param eventId          活动 ID
 * @param eventTitle       活动标题
 * @param eventStartTime   活动开始时间
 * @param eventEndTime     活动结束时间
 * @param venue            场馆
 * @param orgName          所属机构 / 社团
 * @param realnameMask     持证人姓名脱敏
 * @param validStart       有效期开始
 * @param validEnd         有效期结束
 * @param status           状态（独立三值）
 * @param statusText       状态中文名
 * @param verifyCount      累计核验次数
 * @param firstVerifyTime  首次核验时间
 * @param lastVerifyTime   最近核验时间
 * @param revokeReason     吊销原因
 * @param qrAvailable      当前是否可出示核验
 * @param verifiedToday    今日是否已核验过（C 端「今日已核验」徽标）
 * @param physicalPassNo   实体通行证编号（仅实体证持有人有值，null = 待现场领取）
 * @param entryCredentialNote 核验 / 入场提示文案
 */
public record PassDetailVo(
        Long passId,
        String passNo,
        String qrToken,
        int qrVersion,
        String type,
        String typeName,
        Long eventId,
        String eventTitle,
        LocalDateTime eventStartTime,
        LocalDateTime eventEndTime,
        String venue,
        String orgName,
        String realnameMask,
        LocalDateTime validStart,
        LocalDateTime validEnd,
        String status,
        String statusText,
        int verifyCount,
        LocalDateTime firstVerifyTime,
        LocalDateTime lastVerifyTime,
        String revokeReason,
        boolean qrAvailable,
        boolean verifiedToday,
        String physicalPassNo,
        String entryCredentialNote) {
}
