package com.manzhan.domain.admin.model;

import com.manzhan.domain.admin.entity.AdminOperationLog;

import java.time.LocalDateTime;

/**
 * USER-06 实名访问审计报表的一行（ADM-J06）。
 *
 * <p><b>只返回 metadata、不返回明文</b>：本结构是 {@link AdminOperationLog} 的
 * 安全投影，刻意<b>不含 {@code request_params} / {@code before_value} / {@code after_value}</b>
 * —— 那三列 TEXT 可能被其它写接口塞进敏感值，审计报表只需回答
 * 「谁、在何时、从哪个 IP、对什么对象做了什么动作、成功还是失败」。
 *
 * <p><b>已知缺口</b>：当前 {@code OperationLogAspect} 不回填 {@code target_id}，
 * 而明文查看接口又开了 {@code recordParams = false}，因此「被查看的是哪个用户」
 * 在现有留痕里无法还原 —— 报表提供 {@code targetId} 字段（随切面补上 target_id 后即有值），
 * 现阶段该列恒为 null。
 *
 * @param id            操作日志 id（审计流水主键，Long 原样返回）
 * @param adminUserId   操作人 admin_user.id
 * @param adminUsername 操作人账号快照
 * @param module        模块（如「用户管理」）
 * @param action        动作（如「实名明文查看」）
 * @param targetType    操作对象类型
 * @param targetId      操作对象主键（现阶段切面未回填，恒为 null）
 * @param result        SUCCESS / FAIL
 * @param requestMethod HTTP 方法
 * @param requestUrl    请求地址
 * @param ip            操作端 IP
 * @param operateTime   操作时间
 */
public record RealnameAuditItem(
        Long id,
        Long adminUserId,
        String adminUsername,
        String module,
        String action,
        String targetType,
        String targetId,
        String result,
        String requestMethod,
        String requestUrl,
        String ip,
        LocalDateTime operateTime) {

    /** 由日志实体构造安全投影。 */
    public static RealnameAuditItem of(AdminOperationLog log) {
        return new RealnameAuditItem(
                log.getId(), log.getAdminUserId(), log.getAdminUsername(),
                log.getModule(), log.getAction(), log.getTargetType(), log.getTargetId(),
                log.getResult(), log.getRequestMethod(), log.getRequestUrl(),
                log.getIp(), log.getOperateTime());
    }
}
