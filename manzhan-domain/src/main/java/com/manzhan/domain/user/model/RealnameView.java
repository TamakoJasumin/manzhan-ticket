package com.manzhan.domain.user.model;

import com.manzhan.domain.user.entity.Realname;

import java.time.LocalDateTime;

/**
 * C 端实名视图（API-C-028/029/030 的 {@code list[]} 元素）。
 *
 * <p><b>只含 mask 字段</b>：{@code real_name_cipher} / {@code id_card_cipher} /
 * {@code id_card_hash} 三列<b>绝不越过服务边界</b>（BR-RN-009、契约附录 8.3 硬性规定 1）。
 *
 * @param realnameId   实名 id
 * @param realNameMask 姓名脱敏（张*）
 * @param idType       证件类型（本期仅 ID_CARD）
 * @param idTypeName   证件类型中文名（契约 API-C-028 要求）
 * @param idCardMask   证件号脱敏（110***********1234）
 * @param verifyStatus 校验状态：UNVERIFIED / VERIFIED / FAILED
 * @param verifyStatusText 校验状态中文名（契约 API-C-028 要求）
 * @param isDefault    是否默认实名
 * @param lastUsedAt   最近用于购票或核销的时间（可为 null）
 * @param deletable    是否可删除（未被订单 / 票券引用）
 * @param createdAt    添加时间
 */
public record RealnameView(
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

    /** 由实体 + 可删除标记构造；实体中的密文字段一律不进视图。 */
    public static RealnameView of(Realname entity, boolean deletable) {
        return new RealnameView(
                entity.getId(),
                entity.getRealNameMask(),
                entity.getIdType(),
                idTypeName(entity.getIdType()),
                entity.getIdCardMask(),
                entity.getVerifyStatus(),
                verifyStatusText(entity.getVerifyStatus()),
                entity.getIsDefault(),
                entity.getLastUsedAt(),
                deletable,
                entity.getCreatedAt());
    }

    /** 证件类型中文名（本期仅开放居民身份证，其余类型仍给出名称供前端展示「暂不支持」）。 */
    public static String idTypeName(String idType) {
        if (idType == null) {
            return null;
        }
        return switch (idType) {
            case "ID_CARD" -> "中华人民共和国居民身份证";
            case "PASSPORT" -> "护照";
            case "HK_MACAO_PASS" -> "港澳居民来往内地通行证";
            case "TAIWAN_PASS" -> "台湾居民来往大陆通行证";
            case "FOREIGNER_PERM" -> "外国人永久居留证";
            case "OTHER" -> "其他";
            default -> idType;
        };
    }

    /** 校验状态中文名。 */
    public static String verifyStatusText(String status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case "UNVERIFIED" -> "未校验";
            case "VERIFIED" -> "校验通过";
            case "FAILED" -> "校验失败";
            default -> status;
        };
    }
}