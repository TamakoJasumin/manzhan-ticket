package com.manzhan.api.admin.aspect;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzhan.api.admin.security.AdminPrincipal;
import com.manzhan.api.admin.util.RequestUtils;
import com.manzhan.domain.admin.entity.AdminOperationLog;
import com.manzhan.domain.admin.service.AdminOperationLogService;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 操作日志切面（ADM-A05）。
 *
 * <p>三条纪律：
 * <ol>
 *   <li><b>失败也要留痕</b>：异常路径同样落库，{@code result = FAIL} + {@code error_msg}。
 *       这不只是审计需要 —— 契约把「核销失败次数」等指标的**唯一数据源**定为
 *       {@code admin_operation_log}（因为 {@code verify_record} 只记成功核销）。</li>
 *   <li><b>审计失败不得影响业务</b>：落库异常只记 warn，绝不向外抛 ——
 *       否则写日志的故障会连带业务接口失败。</li>
 *   <li><b>敏感字段脱敏</b>：密码、证件号等字段在写入 {@code request_params} 前替换为 {@code ***}，
 *       避免明文密码进审计表（那是比不记日志更严重的问题）。</li>
 * </ol>
 */
@Aspect
@Component
public class OperationLogAspect {

    private static final Logger log = LoggerFactory.getLogger(OperationLogAspect.class);

    /** 命中即脱敏的字段名（小写匹配，同时覆盖 camelCase 与 snake_case） */
    private static final Set<String> SENSITIVE_FIELDS = Set.of(
            "password", "oldpassword", "newpassword", "confirmpassword",
            "captchacode", "idcard", "idcardno", "id_card_no", "id_card_cipher",
            "phone", "phonecipher", "secret", "token"
    );

    /** 请求参数 JSON 的长度上限（列类型为 TEXT，但仍限制单条大小，避免日志表被单条撑爆） */
    private static final int MAX_PARAM_LENGTH = 4000;

    private final AdminOperationLogService operationLogService;
    private final ObjectMapper objectMapper;

    public OperationLogAspect(AdminOperationLogService operationLogService, ObjectMapper objectMapper) {
        this.operationLogService = operationLogService;
        this.objectMapper = objectMapper;
    }

    @Around("@annotation(operationLog)")
    public Object around(ProceedingJoinPoint joinPoint, OperationLog operationLog) throws Throwable {
        long start = System.currentTimeMillis();
        Throwable error = null;
        try {
            return joinPoint.proceed();
        } catch (Throwable ex) {
            error = ex;
            throw ex;
        } finally {
            try {
                record(joinPoint, operationLog, start, error);
            } catch (Exception ex) {
                // 纪律 2：审计失败不得影响业务
                log.warn("写管理端操作日志失败，已忽略：{}", ex.getMessage());
            }
        }
    }

    private void record(ProceedingJoinPoint joinPoint, OperationLog annotation, long start, Throwable error) {
        AdminOperationLog entry = new AdminOperationLog();

        AdminPrincipal principal = currentPrincipalOrNull();
        if (principal != null) {
            entry.setAdminUserId(principal.adminId());
            entry.setAdminUsername(principal.username());
        }

        entry.setModule(annotation.module());
        entry.setAction(annotation.action());
        entry.setTargetType(emptyToNull(annotation.targetType()));
        entry.setResult(error == null ? AdminOperationLog.RESULT_SUCCESS : AdminOperationLog.RESULT_FAIL);
        entry.setErrorMsg(error == null ? null : truncate(error.toString(), 1000));
        entry.setDuration((int) Math.min(System.currentTimeMillis() - start, Integer.MAX_VALUE));
        entry.setOperateTime(LocalDateTime.now());

        HttpServletRequest request = currentRequest();
        if (request != null) {
            entry.setRequestMethod(request.getMethod());
            entry.setRequestUrl(truncate(request.getRequestURI(), 512));
            entry.setIp(RequestUtils.clientIp(request));
            entry.setUserAgent(RequestUtils.userAgent(request));
        }

        if (annotation.recordParams()) {
            entry.setRequestParams(truncate(toJson(joinPoint.getArgs()), MAX_PARAM_LENGTH));
        }

        operationLogService.record(entry);
    }

    /** 序列化请求参数，并对其中的敏感字段与不可序列化对象做处理。 */
    private String toJson(Object[] args) {
        if (args == null || args.length == 0) {
            return null;
        }
        try {
            Map<String, Object> safe = new LinkedHashMap<>();
            for (int i = 0; i < args.length; i++) {
                Object arg = args[i];
                // Servlet / 文件流这类对象序列化后毫无价值且可能很大，直接标记
                if (arg instanceof HttpServletRequest || arg instanceof MultipartFile) {
                    safe.put("arg" + i, "<" + arg.getClass().getSimpleName() + ">");
                } else {
                    safe.put("arg" + i, arg);
                }
            }
            return mask(objectMapper.writeValueAsString(safe));
        } catch (Exception ex) {
            return "<参数序列化失败: " + ex.getClass().getSimpleName() + ">";
        }
    }

    /**
     * 对 JSON 里形如 {@code "field":"value"} 的敏感字段做值替换。
     *
     * <p>用正则而非解析树：日志必须尽量简单可靠，解析失败也不能丢日志；
     * 且脱敏是「尽力而为」的防护，语义解析在这里收益不大。
     */
    private String mask(String json) {
        if (json == null) {
            return null;
        }
        String result = json;
        for (String field : SENSITIVE_FIELDS) {
            result = result.replaceAll(
                    "(?i)(\"" + field + "\"\\s*:\\s*)\"[^\"]*\"",
                    "$1\"***\"");
        }
        return result;
    }

    private AdminPrincipal currentPrincipalOrNull() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AdminPrincipal principal) {
            return principal;
        }
        return null;
    }

    private HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest();
        }
        return null;
    }

    private static String emptyToNull(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }

    private static String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }

    /** 仅用于本类内部的调试输出，避免 Arrays.toString 生成超长字符串。 */
    @SuppressWarnings("unused")
    private static String describeArgs(Object[] args) {
        return Arrays.toString(args);
    }
}
