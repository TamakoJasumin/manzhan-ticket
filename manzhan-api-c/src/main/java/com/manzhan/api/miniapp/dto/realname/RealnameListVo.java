package com.manzhan.api.miniapp.dto.realname;

import java.util.List;

/**
 * API-C-028 实名列表响应（<b>非分页</b>：单用户实名上限 5 条）。
 *
 * <p><b>{@code maxCount} 由服务端下发</b>（§10.1 第 27 项冻结值 5），
 * 前端据此禁用「新增」按钮 —— 若前端把上限写死成 5，运营调了配置就会出现
 * 「前端还能点、后端报 40103」。
 *
 * @param idTypeOptions 证件类型下拉（本期仅 ID_CARD）
 * @param maxCount       单用户可绑定实名数量上限
 * @param total          已绑定条数
 * @param list           实名列表（全部脱敏）
 */
public record RealnameListVo(
        List<IdTypeOption> idTypeOptions,
        int maxCount,
        long total,
        List<RealnameVo> list) {

    /**
     * 证件类型下拉项。
     *
     * @param idType  证件类型
     * @param idTypeName 中文名
     * @param enabled 是否可选（本期其余类型均为 false）
     */
    public record IdTypeOption(String idType, String idTypeName, boolean enabled) {
    }

    /** 本期唯一开放项（BR-RN-001：暂仅支持居民身份证）。 */
    public static IdTypeOption idCardOption() {
        return new IdTypeOption("ID_CARD", "中华人民共和国居民身份证", true);
    }
}
