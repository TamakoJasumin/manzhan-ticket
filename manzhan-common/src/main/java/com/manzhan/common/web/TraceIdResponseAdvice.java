package com.manzhan.common.web;

import com.manzhan.common.core.R;
import com.manzhan.common.util.TraceIdUtils;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * 统一响应体 traceId 回填。
 *
 * <p>目的：让<b>成功路径</b>的响应也带上 traceId，而不是每个 Controller 手动设置。
 * 失败路径由 {@link GlobalExceptionHandler} 显式回填（因为其返回类型是 {@code ResponseEntity}，
 * 无法被本 Advice 的 {@code supports} 命中）。
 */
@RestControllerAdvice
public class TraceIdResponseAdvice implements ResponseBodyAdvice<Object> {

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return R.class.isAssignableFrom(returnType.getParameterType());
    }

    @Override
    public Object beforeBodyWrite(Object body,
                                  MethodParameter returnType,
                                  MediaType selectedContentType,
                                  Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                  ServerHttpRequest request,
                                  ServerHttpResponse response) {
        if (body instanceof R<?> result && result.getTraceId() == null) {
            result.setTraceId(TraceIdUtils.getFromMdc());
        }
        return body;
    }
}
