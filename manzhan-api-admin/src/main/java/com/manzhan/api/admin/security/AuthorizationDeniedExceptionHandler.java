package com.manzhan.api.admin.security;

import com.manzhan.common.core.R;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.common.util.TraceIdUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 管理端方法级安全异常处理器（{@code @PreAuthorize} 拒绝的统一出口）。
 *
 * <p><b>为什么必须独立于 common 的 {@code GlobalExceptionHandler}</b>：
 * common 模块<b>无 spring-security 依赖</b>（模块纪律：domain/common 不感知安全框架），
 * 因此 {@code AuthorizationDeniedException} 在那里只能落到 {@code Exception} 兜底
 * → HTTP 500 + {@code 50000}，把「权限不足」伪装成了「系统故障」（评估 §2.2 第 2 项）。
 * 本类只能放在 {@code manzhan-api-admin}（有 security 依赖），C 端当前无方法级权限点，
 * 不需要同类处理器。
 *
 * <p><b>为什么必须 {@code @Order(HIGHEST_PRECEDENCE)}</b>：
 * {@code ExceptionHandlerExceptionResolver} 按 advice 顺序找**第一个**能处理该异常的 advice，
 * 并非「跨 advice 取最精确匹配」。common 的 {@code GlobalExceptionHandler} 里有
 * {@code Exception} 兜底，若本类排在它之后，永远轮不到 —— 排到最前才能命中。
 *
 * <p>HTTP 语义：403 + {@code 40021}（契约 §3.1：@PreAuthorize 权限不足），
 * 与 {@code SecurityConfig} 过滤链层 accessDeniedHandler 的响应结构完全一致。
 *
 * <p>包路径备注：Spring Security 6.3+ 该异常位于
 * {@code org.springframework.security.authorization}（spring-security-core），
 * 不在 {@code org.springframework.security.access}（旧文档口径，编译期已验证纠正）。
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
public class AuthorizationDeniedExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(AuthorizationDeniedExceptionHandler.class);

    @ExceptionHandler(AuthorizationDeniedException.class)
    public ResponseEntity<R<Void>> handleAuthorizationDenied(AuthorizationDeniedException ex) {
        // 权限拒绝是预期分支：记 warn（带权限点信息便于运营自助排查），不打堆栈
        log.warn("方法级权限拒绝: {}", ex.getMessage());
        return ResponseEntity.status(CommonErrorCode.FORBIDDEN.httpStatus())
                .body(withTraceId(R.fail(CommonErrorCode.FORBIDDEN)));
    }

    /** 显式回填 traceId：ResponseEntity 包装后的返回类型无法被 TraceIdResponseAdvice 识别。 */
    private static R<Void> withTraceId(R<Void> body) {
        body.setTraceId(TraceIdUtils.getFromMdc());
        return body;
    }
}
