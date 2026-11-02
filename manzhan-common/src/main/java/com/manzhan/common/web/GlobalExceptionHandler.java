package com.manzhan.common.web;

import com.manzhan.common.core.ErrorCode;
import com.manzhan.common.core.R;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.common.util.TraceIdUtils;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.redisson.client.RedisException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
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
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常处理器。
 *
 * <p>放在 manzhan-common 而不违反领域层纯净性：连接器（manzhan-domain）的 classpath 上
 * 根本不存在 spring-web（web 依赖在 common 中被声明为 optional），且本类通过
 * {@code AutoConfiguration.imports} 自注册而非被组件扫描，因此领域层不可能加载到它。
 *
 * <p>HTTP 语义（见 docs/API-CONTRACTS.md（管理端篇） §2.2、§3）：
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

    /**
     * 上传文件超过框架层体积上限。
     *
     * <p><b>为什么必须单独一条分支</b>：该异常在请求进入 Controller <b>之前</b>由容器抛出，
     * 因此控制器里那套「≤10MB 就返回 40712」的校验<b>根本走不到</b>。没有本分支时它会落进
     * 兜底 {@link Exception} 分支，返回 <b>HTTP 500「系统错误」</b> ——
     * 用户传了张 1.5MB 的图却被告知「系统错误」，很容易被当成后端故障上报，
     * 而日志里只有一行 stacktrace，看不出「其实是文件太大」。
     *
     * <p><b>为什么归到 HTTP 400 + 40002 而不是 40712</b>：
     * {@code 40712} 是 C 端专属的「材料格式不合规」码（{@code CExtraErrorCode}），
     * 而本分支位于 manzhan-common（两个应用共用，common 不依赖 api-c 的错误码常量）。
     * 故用中性的 {@code 40002}（参数错误）—— 文案已足够具体，不存在歧义。
     *
     * <p><b>为什么不回显具体上限值</b>：真实上限取决于各profile 的 yml，
     * 异常里也拿不到「被超的那个键」。回显一个可能与实际不符的数值，
     * 比只说「过大，请压缩后再试」更容易误导用户。
     *
     * <p>单条失败属预期分支（用户自己传大了），记 warn 且不打堆栈。
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<R<Void>> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        log.warn("上传文件超过体积上限（framework multipart 限额）: {}", ex.getMessage());
        return badRequest("上传文件过大，请压缩后重试（单文件上限见接口文档）");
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

    // ==================== 依赖不可用（HTTP 503） ====================

    /**
     * Redis 不可用：连接半开 / 被对端回收 / 命令超时。
     *
     * <p>与「未知异常」分开的理由：
     * <ul>
     *   <li><b>语义</b>：这是依赖故障，重试或等依赖恢复即可，不是代码缺陷；</li>
     *   <li><b>可观测</b>：503 让监控/告警能与真正的 NPE、状态机错误区分开；</li>
     *   <li><b>快速失败</b>：配合 {@code RedissonTuningConfig} 把单次失败压到 5 秒内，
     *       不再出现「请求挂 20 秒后被网关掐断」的假超时。</li>
     * </ul>
     *
     * <p>业务码沿用 {@code 50000}（SYSTEM_ERROR），不新增契约码 —— 前端已有的兜底
     * 分支可直接复用；HTTP 状态码从 500 改为 503 是本次唯一的对外语义变化。
     *
     * <p>2026-11-03 事故现场：{@code api-admin-012} 的
     * {@code SET admin:captcha:{uuid} ... PX 300000} 在 4 次重试后仍失败，
     * 验证码接口 500 → 管理端登录不可用。该异常此前落到下面的 500 兜底分支。
     */
    @ExceptionHandler({
            RedisConnectionFailureException.class,
            RedisSystemException.class,
            RedisException.class
    })
    public ResponseEntity<R<Void>> handleRedisUnavailable(Exception ex) {
        // 依赖故障只记一行摘要：每次重试都会抛，堆栈会把日志淹没
        log.error("Redis 依赖不可用（降级为 503）：{}", ex.toString());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(withTraceId(R.fail(CommonErrorCode.SYSTEM_ERROR)));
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
