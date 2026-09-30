package com.manzhan.domain.user.model;

import com.manzhan.domain.user.entity.Realname;

import java.time.LocalDateTime;

/**
 * 实名信息的<b>脱敏投影</b>（ADM-J02/J03）。
 *
 * <p><b>存在的理由</b>：{@link Realname} 实体里同时躺着 {@code real_name_cipher} 与
 * {@code id_card_cipher} 两列密文。用户详情（USER-02）若直接返回实体，
 * 密文会随响应体一起出网 —— 虽然密文本身不可读，但把「唯一可还原来源」当普通字段透传
 * 属于典型的过度暴露（ADM-J03 要求：详情也只展示脱敏形态）。
 * 因此详情统一走这个只含 mask 字段的投影。
 *
 * @param id           实名记录 id
 * @param realNameMask 姓名脱敏（张* / *三）
 * @param idType       证件类型
 * @param idCardMask   证件号脱敏（110***********1234）
 * @param verifyStatus 校验状态：UNVERIFIED / VERIFIED / FAILED
 * @param verifyTime   校验通过时间
 * @param isDefault    是否该用户的默认实名
 */
public record RealnameMaskView(
        Long id,
        String realNameMask,
        String idType,
        String idCardMask,
        String verifyStatus,
        LocalDateTime verifyTime,
        Boolean isDefault) {

    /** 由实体构造；实体中的密文字段一律不进投影。 */
    public static RealnameMaskView of(Realname entity) {
        return new RealnameMaskView(
                entity.getId(),
                entity.getRealNameMask(),
                entity.getIdType(),
                entity.getIdCardMask(),
                entity.getVerifyStatus(),
                entity.getVerifyTime(),
                entity.getIsDefault());
    }
}
