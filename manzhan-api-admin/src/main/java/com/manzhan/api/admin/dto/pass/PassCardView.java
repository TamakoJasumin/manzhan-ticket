package com.manzhan.api.admin.dto.pass;

import java.time.LocalDateTime;

/**
 * 实体通行证打印物料（2026-10-20 新增）。
 *
 * <p>「系统打印二维码」链路的载体：运营选中若干张证 → 服务端按证生成这张卡 →
 * 前端排 A4 后打印 → 现场领证时交给持证人。
 *
 * <p><b>为什么卡面只放脱敏姓名</b>：实体证是线下流转物，卡面信息越少越安全；
 * 需要人证比对时由工作人员扫二维码，系统再返回实名明文（走 BR-RN-011 二次授权）。
 * 卡面印明文姓名等于把实名信息泄露给任何捡到卡的人。
 *
 * <p><b>{@code qrPngBase64} 是唯一含 token 的字段</b>：它由服务端渲染，
 * 前端不接触 {@code qr_token} 明文，也就无法自行生成可核验的码。
 *
 * @param passId        通行证 ID
 * @param passNo        通行证编号（卡面大字，人证比对可手输）
 * @param typeText      类型文案（COSER 自由行 / 工作人员 …）
 * @param eventTitle    所属活动
 * @param realnameMask  持证人姓名（脱敏）
 * @param orgName       机构 / 社团（可空）
 * @param validStart    有效期开始
 * @param validEnd      有效期结束
 * @param status        状态（三值）
 * @param statusText    状态文案
 * @param qrPngBase64   二维码 PNG 的 Base64（不含 data 前缀）
 */
public record PassCardView(
        Long passId,
        String passNo,
        String typeText,
        String eventTitle,
        String realnameMask,
        String orgName,
        LocalDateTime validStart,
        LocalDateTime validEnd,
        String status,
        String statusText,
        String qrPngBase64) {
}
