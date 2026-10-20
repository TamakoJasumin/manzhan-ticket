package com.manzhan.domain.ticket.model;

/**
 * 通行证申请命令（原 API-C-038；2026-10-20 起仅 {@code VolunteerController} 使用）。
 *
 * <p><b>★ 类型只有一种</b>：{@code VOLUNTEER}。COSER / 摄影师的资质审核已前移到
 * 报名项（审核通过即发证，BR-PASS-012），执勤志愿者签到发 STAFF，都不再走申证。
 * 校验由 {@code PassService#submitApply} 强制，非法值抛 40901。
 *
 * <p><b>2026-10-20 删除 {@code materials}</b>：唯一调用方（志愿者申证）固定传
 * {@code null}，材料校验与落库都是死路径。历史 COSER 申请单的材料仍在
 * {@code signup_material} 里，管理端详情照旧可读。
 *
 * @param eventId      活动 id
 * @param passType     申请类型（当前仅 {@code VOLUNTEER}）
 * @param realnameId   申请人实名 id（归属当前用户且已实名）
 * @param orgName      所属机构 / 社团
 * @param contactPhone 联系电话（明文入参，服务端脱敏存储）
 * @param formData     表单值（JSON 文本；志愿者申证暂无字段要求）
 */
public record PassApplyCommand(
        Long eventId,
        String passType,
        Long realnameId,
        String orgName,
        String contactPhone,
        String formData) {
}
