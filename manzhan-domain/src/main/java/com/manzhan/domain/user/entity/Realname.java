package com.manzhan.domain.user.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 用户实名（表 {@code realname}，写入方：C 端；管理端只读 + 明文查看留痕）。
 *
 * <p>明文仅存密文（AES-GCM），解密密钥独立管理；管理端明文查看必须留审计
 * （ADM-J03/J06，解密走 {@code SensitiveCrypto}，密钥缺失时 fail-fast）。
 */
@Getter
@Setter
@TableName("realname")
public class Realname extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 所属用户 user.id */
    private Long userId;

    /** 姓名密文（AES-GCM） */
    private String realNameCipher;

    /** 姓名脱敏（张* / *三） */
    private String realNameMask;

    /** 证件类型：ID_CARD / PASSPORT / HK_MACAO_PASS / TAIWAN_PASS / FOREIGNER_PERM / OTHER */
    private String idType;

    /** 证件号密文（AES-GCM） */
    private String idCardCipher;

    /** 证件号 HMAC-SHA256（唯一约束 / 限购累计 / 检索） */
    private String idCardHash;

    /** 证件号脱敏（110***********1234） */
    private String idCardMask;

    /** 校验状态：UNVERIFIED / VERIFIED / FAILED */
    private String verifyStatus;

    private String verifyChannel;
    private LocalDateTime verifyTime;

    /** 是否默认实名 */
    private Boolean isDefault;

    private LocalDateTime lastUsedAt;
}
