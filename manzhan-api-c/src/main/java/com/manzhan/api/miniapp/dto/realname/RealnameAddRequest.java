package com.manzhan.api.miniapp.dto.realname;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * API-C-029 新增实名请求体（<b>明文入参</b>）。
 *
 * <p><b>★ 合规</b>：{@code realName} / {@code idCardNo} 在请求体中是明文（HTTPS 保护），
 * 服务端<b>落库前即 AES-GCM 加密</b>，不落明文、不写日志（BR-RN-010、
 * 契约附录 8.3 硬性规定 2）。因此本类型<b>不允许被序列化进操作日志</b>。
 *
 * <p><b>格式校验分两层</b>：这里只做「长度 / 非空 / 字符集」这类<b>纯格式</b>检查；
 * <b>身份证校验位与出生日期合法性</b>由领域层判定 ——
 * 它依赖 {@code id_card_hash} 的规范化口径（大小写 / 空白），
 * 在 DTO 层判会出现「同一证件两种写法判定结果不同」。
 *
 * @param realName  真实姓名（2–30 字符，中文 / 字母 / 间隔号 ·）
 * @param idType    证件类型（本期仅 ID_CARD）
 * @param idCardNo  证件号（18 位；大小写与空白由服务端规范化）
 * @param isDefault 是否设为默认实名
 */
public record RealnameAddRequest(
        @NotBlank(message = "请输入真实的姓名")
        @Size(min = 2, max = 30, message = "姓名长度需在 2-30 字符之间")
        String realName,

        @NotBlank(message = "请选择证件类型") String idType,

        @NotBlank(message = "请输入证件号")
        @Size(min = 15, max = 20, message = "证件号长度不正确")
        String idCardNo,

        Boolean isDefault) {

    /** 本期唯一支持的证件类型（BR-RN-001）。 */
    public static final String ID_CARD = "ID_CARD";
}
