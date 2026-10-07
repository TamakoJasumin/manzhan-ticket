package com.manzhan.domain.user.model;

/**
 * 新增实名命令（API-C-029）。
 *
 * <p><b>明文入参</b>：{@code realName} / {@code idCardNo} 在请求体中是明文（HTTPS 保护），
 * 服务端<b>落库前即加密</b>，不落明文、不写日志（BR-RN-010、契约附录 8.3 硬性规定 2）。
 * 因此本类型<b>不允许被序列化进操作日志</b>，调用方需在日志切面侧排除。
 *
 * @param realName  真实姓名（2–30 字符，中文 / 字母 / 间隔号）
 * @param idType    证件类型（本期仅 ID_CARD）
 * @param idCardNo  证件号（18 位，含校验位）
 * @param isDefault 是否设为默认实名（null 视为否）
 */
public record RealnameAddCommand(String realName, String idType, String idCardNo, Boolean isDefault) {

    /** 本期唯一支持的证件类型（BR-RN-001）。 */
    public static final String ID_TYPE_ID_CARD = "ID_CARD";

    /** 常用证件类型枚举（表列取值全集，本期仅开放 ID_CARD）。 */
    public static final class IdType {

        /** 居民身份证 */
        public static final String ID_CARD = "ID_CARD";

        /** 护照 */
        public static final String PASSPORT = "PASSPORT";

        /** 港澳居民来往内地通行证 */
        public static final String HK_MACAO_PASS = "HK_MACAO_PASS";

        /** 台湾居民来往大陆通行证 */
        public static final String TAIWAN_PASS = "TAIWAN_PASS";

        /** 外国人永久居留证 */
        public static final String FOREIGNER_PERM = "FOREIGNER_PERM";

        /** 其他 */
        public static final String OTHER = "OTHER";

        private IdType() {
        }
    }
}