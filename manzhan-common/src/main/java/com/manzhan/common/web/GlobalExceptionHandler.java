package com.manzhan.common.web;

import com.manzhan.common.core.ErrorCode;
import com.manzhan.common.core.R;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.common.util.TraceIdUtils;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常处理器。
 *
 * <p>放在 manzhan-common 而不违反领域层纯净性：连接器（manzhan-domain）的 classpath 上
 * 根本不存在 spring-web（web 依赖在 common 中被声明为 optional），且本类通过
 * {@code AutoConfiguration.imports} 自注册而非被组件扫描，因此领域层不可能加载到它。
 *
 * <p>HTTP 语义（见 docs/API-CONTRACT-ADMIN.md §2.2、§3）：
 * <ul>
 *   <li>业务异常 → <b>HTTP 200 + 非 0 业务码</b></li>
 *   <li>参数/格式错误 → HTTP 400</li>
 *   <li>未登录 401 / 越权 403（由各端 Spring Security 过滤链负责，不在本类）</li>
 *   <li>未知异常 → HTTP 500，且<b>不向外泄露堆栈</b></li>
 * </ul>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // ==================== 业务异常 ====================

    /**
     * 业务异常。
     *
     * <p>HTTP 状态**取自错误码自身**（{@link com.manzhan.common.core.ErrorCode#httpStatus()}），
     * 而不是一律 200 —— 契约 §2.2 的「其余业务失败统一 200」只是默认值，
     * 像 {@code 40013}（账号锁定 → 423）、{@code 40050}（数据不存在 → 404）这类
     * 必须体现真实状态码，否则前端的状态码分支会走错。
     */
    @ExceptionHandler(BizException.class)
    public ResponseEntity<R<Void>> handleBizException(BizException ex) {
        String message = format(ex.getMessage(), ex.getArgs());
        // 业务异常属预期分支，记 warn 且不打堆栈
        log.warn("业务异常 code={} http={} message={}", ex.getCode(), ex.getHttpStatus(), message);
        return ResponseEntity.status(ex.getHttpStatus())
                .body(withTraceId(R.fail(ex.getCode(), message)));
    }

    // ==================== 参数校验类（HTTP 400） ====================

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<R<Void>> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        FieldError fieldError = ex.getBindingResult().getFieldError();
        String message = fieldError == null ? null : fieldError.getDefaultMessage();
        return badRequest(message);
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<R<Void>> handleBindException(BindException ex) {
        FieldError fieldError = ex.getBindingResult().getFieldError();
        String message = fieldError == null ? null : fieldError.getDefaultMessage();
        return badRequest(message);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<R<Void>> handleConstraintViolation(ConstraintViolationException ex) {
        String message = ex.getConstraintViolations().stream()
                .findFirst()
                .map(ConstraintViolation::getMessage)
                .orElse(null);
        return badRequest(message);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<R<Void>> handleMissingParam(MissingServletRequestParameterException ex) {
        return badRequest("缺少必填参数：" + ex.getParameterName());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<R<Void>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return badRequest("参数类型不正确：" + ex.getName());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<R<Void>> handleNotReadable(HttpMessageNotReadableException ex) {
        log.warn("请求体解析失败: {}", ex.getMessage());
        return badRequest("请求体格式错误");
    }

    // ==================== 路由与协议类 ====================

    /**
     * 未匹配到任何处理器 / 静态资源。
     *
     * <p>注：契约中 404 对应的业务码为 {@code 40050}（语义为「数据不存在或已被删除」），
     * 此处复用该码并以「资源不存在」文案区分，待契约补充「路由不存在」专用码后再替换。
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<R<Void>> handleNoResourceFound(NoResourceFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(withTraceId(R.fail(CommonErrorCode.NOT_FOUND.code(), "资源不存在")));
    }

    /**
     * HTTP 方法不支持。
     *
     * <p>注：契约未定义 405 专用业务码，此处暂用参数错误码 + 精确文案，
     * 待契约补充后再替换。
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<R<Void>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(withTraceId(R.fail(CommonErrorCode.PARAM_ERROR.code(), "请求方法不支持：" + ex.getMethod())));
    }

    // ==================== 兜底（HTTP 500） ====================

    @ExceptionHandler(Exception.class)
    public ResponseEntity<R<Void>> handleUnexpected(Exception ex) {
        // 只有未知异常才记堆栈；响应体不包含任何堆栈信息
        log.error("系统异常", ex);
        ErrorCode errorCode = CommonErrorCode.SYSTEM_ERROR;
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(withTraceId(R.fail(errorCode)));
    }

    // ==================== 内部工具 ====================

    private static ResponseEntity<R<Void>> badRequest(String message) {
        String text = (message == null || message.isBlank()) ? CommonErrorCode.PARAM_ERROR.message() : message;
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(withTraceId(R.fail(CommonErrorCode.PARAM_ERROR.code(), text)));
    }

    /** 显式回填 traceId：ResponseEntity 包装后的返回类型无法被 TraceIdResponseAdvice 识别。 */
    private static <T> R<T> withTraceId(R<T> body) {
        body.setTraceId(TraceIdUtils.getFromMdc());
        return body;
    }

    /** 极简占位符替换：把 {0}、{1}… 按参数顺序替换，避免 MessageFormat 对单引号的特殊处理。 */
    private static String format(String template, Object[] args) {
        if (template == null || args == null || args.length == 0) {
            return template;
        }
        String result = template;
        for (int i = 0; i < args.length; i++) {
            if (args[i] != null) {
                result = result.replace("{" + i + "}", String.valueOf(args[i]));
            }
        }
        return result;
    }
}
