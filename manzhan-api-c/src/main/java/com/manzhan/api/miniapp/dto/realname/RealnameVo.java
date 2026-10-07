package com.manzhan.api.miniapp.dto.realname;

import java.time.LocalDateTime;

/**
 * API-C-028/029/030 实名视图（<b>全部脱敏</b>，BR-RN-009）。
 *
 * <p><b>不含 {@code realNameCipher} / {@code idCardCipher} / {@code idCardHash}</b>：
 * 契约附录 8.3 硬性规定 1「C 端接口任何情况下不返回 *_cipher、*_hash、
 * 明文姓名与证件号」。VO 里<b>根本没有这三个字段</b>，
 * 比「有字段但不赋值」更安全 —— 后者一次疏忽的 setter 就会泄露。
 *
 * @param realnameId   实名 ID
 * @param realNameMask 姓名脱敏（张*）
 * @param idType       证件类型（本期仅 ID_CARD）
 * @param idTypeName   证件类型中文名
 * @param idCardMask   证件号脱敏（110***********1234）
 * @param verifyStatus 校验状态（UNVERIFIED / VERIFIED / FAILED）
 * @param verifyStatusText 校验状态中文名
 * @param isDefault    是否默认实名
 * @param lastUsedAt   最近用于购票或核销的时间
 * @param deletable    是否可删除（未被订单 / 票券引用）
 * @param createdAt    添加时间
 */
public record RealnameVo(
        Long realnameId,
        String realNameMask,
        String idType,
        String idTypeName,
        String idCardMask,
        String verifyStatus,
        String verifyStatusText,
        Boolean isDefault,
        LocalDateTime lastUsedAt,
        boolean deletable,
        LocalDateTime createdAt) {
}
