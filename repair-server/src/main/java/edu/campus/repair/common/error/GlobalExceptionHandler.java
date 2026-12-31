package edu.campus.repair.common.error;

import edu.campus.repair.common.dto.DiagnosticsModels.ServerError;
import edu.campus.repair.common.response.ApiResponse;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.util.TraceIdUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理器，把业务异常与参数校验异常映射为统一响应。
 */
@RestControllerAdvice
@RequiredArgsConstructor
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private final ApplicationEventPublisher events;

    /**
     * 处理业务异常。
     *
     * @param ex 业务异常
     * @return 统一错误响应
     */
    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiResponse<Void>> handleBiz(BizException ex) {
        if (ex.code() == BizCode.INTERNAL) {
            recordTrace(TraceIdUtil.current());
        }
        return ResponseEntity.status(ex.code().status())
                .body(ApiResponse.error(ex.code(), ex.reason() + ": " + ex.getMessage(), TraceIdUtil.current()));
    }

    /**
     * 处理参数校验异常。
     *
     * @param ex 校验异常
     * @return 40001 响应
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidation(MethodArgumentNotValidException ex) {
        FieldError error = ex.getBindingResult().getFieldErrors().stream().findFirst().orElse(null);
        String message = error == null ? "参数不合法" : error.getField() + " " + error.getDefaultMessage();
        return ResponseEntity.status(BizCode.VALIDATION.status())
                .body(ApiResponse.error(BizCode.VALIDATION, "VALIDATION: " + message, TraceIdUtil.current()));
    }

    /**
     * 将类型绑定、缺失字段和 JSON 读取失败统一为参数错误。
     * @param ex 绑定异常
     * @return 参数错误响应
     */
    @ExceptionHandler({
            org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class,
            org.springframework.web.multipart.support.MissingServletRequestPartException.class
    })
    public ResponseEntity<ApiResponse<Void>> handleBinding(Exception ex) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.error(BizCode.VALIDATION, "VALIDATION: 参数格式不合法", TraceIdUtil.current()));
    }

    /**
     * 处理未预期异常。
     *
     * @param ex 异常
     * @return 50001 响应
     */
    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleUploadSize(Exception ex) {
        return ResponseEntity.badRequest().body(ApiResponse.error(BizCode.VALIDATION,
                "FILE_TOO_LARGE: 附件不能超过 5 MiB，CSV 文件不能超过 2 MiB", TraceIdUtil.current()));
    }

    /** 仅报告固定异常类型和追踪编号，不暴露异常原文。 */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception ex) {
        String trace = TraceIdUtil.current();
        log.error("unexpected error traceId={} exceptionType={}", trace, ex.getClass().getSimpleName());
        recordTrace(trace);
        return ResponseEntity.status(BizCode.INTERNAL.status())
                .body(ApiResponse.error(BizCode.INTERNAL, "INTERNAL_ERROR", trace));
    }

    /** 诊断失败不能影响原始异常响应。 */
    private void recordTrace(String trace) {
        try {
            events.publishEvent(new ServerError(trace));
        } catch (RuntimeException ex) {
            log.warn("diagnostics unavailable traceId={}", trace);
        }
    }
}