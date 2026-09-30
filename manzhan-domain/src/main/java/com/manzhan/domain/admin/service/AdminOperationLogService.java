package com.manzhan.domain.admin.service;

import com.manzhan.domain.admin.entity.AdminOperationLog;
import com.manzhan.domain.admin.mapper.AdminOperationLogMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 管理端操作日志服务（ADM-A05）。
 *
 * <p>本表**仅追加**：不允许更新、不允许删除（仅按「每月 1 日」归档，见 ARCHITECTURE §8）。
 * 因此这里只暴露 {@link #record}，不提供 update/delete。
 *
 * <p>调用方：管理端的 {@code OperationLogAspect}（切面自动落库）。
 * 切面捕获异常时也要落一条 {@code result = FAIL} 的记录 ——
 * 这是契约对「核销失败次数」等指标的**唯一数据源**
 * （{@code verify_record} 只记成功核销，失败尝试只能从这里聚合）。
 */
@Service
public class AdminOperationLogService {

    private final AdminOperationLogMapper adminOperationLogMapper;

    public AdminOperationLogService(AdminOperationLogMapper adminOperationLogMapper) {
        this.adminOperationLogMapper = adminOperationLogMapper;
    }

    /**
     * 落一条操作日志。
     *
     * <p>注意：本方法**不得因自身异常影响主流程** —— 审计失败不应让业务失败。
     * 故调用方（切面）需自行 try-catch 包裹。
     */
    public void record(AdminOperationLog entry) {
        if (entry.getOperateTime() == null) {
            entry.setOperateTime(LocalDateTime.now());
        }
        if (entry.getResult() == null) {
            entry.setResult(AdminOperationLog.RESULT_SUCCESS);
        }
        adminOperationLogMapper.insert(entry);
    }
}
