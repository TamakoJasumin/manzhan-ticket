package com.manzhan.domain.ticket.model;

import java.time.LocalDateTime;

/**
 * C 端通行证详情（API-C-037）。
 *
 * <p><b>免票与核验语义（§10.2 D-04）</b>：入场凭证是<b>实体通行证</b>，
 * 电子通行证只承担「人证一致性核验」，因此本视图给前端的是
 * 「可展示给他人核验」的二维码 + 「不可用于入场放行」的明确提示（{@code entryCredentialNote}）。
 *
 * @param listItem              列表项全部字段
 * @param qrToken               二维码签名串
 * @param qrVersion             二维码版本号
 * @param physicalPassNo        实体通行证编号（线下发放的实物证件编号；无实体证为 null）
 * @param firstVerifyTime       首次核验时间
 * @param lastVerifyTime        最近核验时间
 * @param revokeReason          吊销原因（status = VOIDED 时非空）
 * @param entryCredentialNote   核验提示文案（提醒用户「电子证仅供核验，凭实体证入场」）
 * @param verifiedToday         今日是否已核验过（按天多次核验场景，前端展示「今日已核验」）
 */
public record PassDetailView(
        PassListItem listItem,
        String qrToken,
        int qrVersion,
        String physicalPassNo,
        LocalDateTime firstVerifyTime,
        LocalDateTime lastVerifyTime,
        String revokeReason,
        String entryCredentialNote,
        boolean verifiedToday) {

    /** 核验提示固定文案。 */
    public static final String ENTRY_CREDENTIAL_NOTE =
            "电子通行证仅用于现场人证一致性核验，入场请凭实体通行证";
}