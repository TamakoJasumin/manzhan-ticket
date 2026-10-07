package com.manzhan.domain.admin.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzhan.domain.admin.entity.AdminOperationLog;
import com.manzhan.domain.signup.model.MaterialAccessTrace;
import com.manzhan.domain.signup.service.SignupMaterialService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 报名材料访问留痕的管理端实现（落 {@code admin_operation_log}，ADM-H04）。
 *
 * <p><b>为什么单独一个类而不是直接写在 {@link SignupMaterialService} 里</b>：
 * {@code SignupMaterialService} 位于 {@code domain.signup} 包，<b>会被 C 端组件扫描</b>，
 * 而 {@code admin_operation_log} 属于 C 端禁止访问的域。
 * 把「留痕」拆成接口（domain）+ 实现（admin 模块内），
 * 使「领域逻辑在 domain、平台相关实现在应用层」的分层保持干净。
 *
 * <p><b>只用已存在的能力</b>：本类复用 {@link AdminOperationLogService#record}，
 * 即管理端所有 {@code @OperationLog} 端点走的那条通路 ——
 * 不另造一张「材料下载日志表」，也不绕过既有的仅追加约束。
 *
 * <p><b>字段落位</b>：
 * <ul>
 *   <li>{@code module = "报名管理"}、{@code action = "下载报名材料"}（与 {@code @OperationLog} 同域）</li>
 *   <li>{@code targetType = "signup_material"}、{@code targetId = materialId}
 *       —— 便于「按材料筛审计」的查询直接命中；</li>
 *   <li>{@code beforeValue} 存 JSON（报名记录 id / 文件名 / 材料类型）；
 *       之所以不把文件名放 {@code requestParams}，是因为那里是请求参数的序列化结果，
 *       语义上不承载「被访问对象的信息」；</li>
 *   <li>{@code recordParams = false} 对应：<b>不把 URL 里的签名参数记进日志</b>
 *       —— 签名 URL 属短期凭证，写进审计表等于延长其可用窗口。</li>
 * </ul>
 */
@Component
public class AdminMaterialAccessTracer implements SignupMaterialService.MaterialAccessTracer {

    private static final Logger log = LoggerFactory.getLogger(AdminMaterialAccessTracer.class);

    /** 审计模块名（与 {@code @OperationLog(module = "报名管理")} 对齐） */
    public static final String MODULE = "报名管理";

    /** 审计动作名 */
    public static final String ACTION = "下载报名材料";

    /** 审计目标类型 */
    public static final String TARGET_TYPE = "signup_material";

    private final AdminOperationLogService operationLogService;
    private final ObjectMapper objectMapper;

    public AdminMaterialAccessTracer(AdminOperationLogService operationLogService,
                                     ObjectMapper objectMapper) {
        this.operationLogService = operationLogService;
        this.objectMapper = objectMapper;
    }

    @Override
    public void record(MaterialAccessTrace trace) {
        if (trace == null) {
            return;
        }
        AdminOperationLog entry = new AdminOperationLog();
        entry.setAdminUserId(trace.operatorId());
        entry.setAdminUsername(trace.operatorName());
        entry.setModule(MODULE);
        entry.setAction(ACTION);
        entry.setTargetType(TARGET_TYPE);
        entry.setTargetId(trace.materialId() == null ? null : String.valueOf(trace.materialId()));
        entry.setResult(AdminOperationLog.RESULT_SUCCESS);
        entry.setIp(trace.ip());
        entry.setRequestMethod("GET");
        entry.setRequestUrl("/api/admin/signup/materials/" + trace.materialId() + "/download");
        entry.setBeforeValue(toJson(trace));
        entry.setOperateTime(trace.operateTime());
        operationLogService.record(entry);
        log.info("材料访问已留痕：materialId={}, signupRecordId={}, operatorId={}",
                trace.materialId(), trace.signupRecordId(), trace.operatorId());
    }

    /** 结构化信息转 JSON；失败返回 null（不阻断留痕本身）。 */
    private String toJson(MaterialAccessTrace trace) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("materialId", trace.materialId());
        payload.put("signupRecordId", trace.signupRecordId());
        payload.put("materialType", trace.materialType());
        payload.put("fileName", trace.fileName());
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            log.warn("材料访问留痕序列化失败，已降级为纯文本：{}", ex.getMessage());
            return "materialId=" + trace.materialId()
                    + ", signupRecordId=" + trace.signupRecordId()
                    + ", materialType=" + trace.materialType()
                    + ", fileName=" + trace.fileName();
        }
    }
}