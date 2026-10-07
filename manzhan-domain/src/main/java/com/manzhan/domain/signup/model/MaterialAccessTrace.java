package com.manzhan.domain.signup.model;

/**
 * 报名材料访问留痕（落 {@code admin_operation_log} 的 {@code before_value} 槽位）。
 *
 * <p><b>为什么用 {@code admin_operation_log} 而不是新建「材料访问日志」表</b>：
 * ADM-A05 已规定「管理端每个写接口必留痕」且该表<b>仅追加不可删</b>，
 * 新表会与之重复且无法被既有审计报表（USER-06 同源查询）覆盖。
 * 复用还有一个好处：{@code OperationLogAspect} 已经在每个写接口上工作，
 * 材料下载只需额外把「访问了哪份材料」写进 {@code before_value}，
 * 就能被「按 targetType = signup_material 筛审计」的查询直接命中。
 *
 * <p><b>字段设计</b>：{@code before_value} 是 TEXT，用 JSON 承载结构化信息，
 * 便于后续按 {@code operatorId / targetId / operateTime} 组合查询。
 *
 * @param materialId    材料 id
 * @param signupRecordId 所属报名记录 id
 * @param operatorId    操作人 admin_user.id
 * @param operatorName  操作人姓名
 * @param ip            操作 IP
 * @param fileName      文件名（便于事后判断「谁看过哪份证件」）
 * @param materialType  材料类型
 * @param operateTime   操作时间
 */
public record MaterialAccessTrace(
        Long materialId,
        Long signupRecordId,
        Long operatorId,
        String operatorName,
        String ip,
        String fileName,
        String materialType,
        java.time.LocalDateTime operateTime) {
}