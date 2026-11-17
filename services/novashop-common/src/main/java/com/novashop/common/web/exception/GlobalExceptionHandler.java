package com.novashop.common.web.exception;

import com.novashop.common.context.RequestContext;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.ErrorResponse;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 全局异常处理器。将各类异常转换为统一 {@link ErrorResponse}，
 * 日志中记录 requestId 与异常栈，响应体不含堆栈。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusiness(BusinessException ex) {
        ErrorCode ec = ex.getErrorCode();
        List<ErrorResponse.FieldError> details = null;
        if (ex.getDetails() != null) {
            details = ex.getDetails().stream()
                    .map(d -> ErrorResponse.FieldError.builder()
                            .field(d.getField()).reason(d.getReason()).build())
                    .collect(Collectors.toList());
        }
        ErrorResponse body = ErrorResponse.builder()
                .code(ec.getCode())
                .message(ex.getMessage())
                .details(details)
                .requestId(RequestContext.current().getRequestId())
                .timestamp(Instant.now())
                .build();
        log.warn("[{}] business error: {} {}", body.getRequestId(), ec.getCode(), ex.getMessage());
        return ResponseEntity.status(ec.getHttpStatus()).body(body);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        List<ErrorResponse.FieldError> details = ex.getBindingResult().getFieldErrors().stream()
                .map(this::toFieldError)
                .collect(Collectors.toList());
        ErrorResponse body = ErrorResponse.builder()
                .code(ErrorCode.BAD_REQUEST.getCode())
                .message(ErrorCode.BAD_REQUEST.getMessage())
                .details(details)
                .requestId(RequestContext.current().getRequestId())
                .timestamp(Instant.now())
                .build();
        return ResponseEntity.badRequest().body(body);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraint(ConstraintViolationException ex) {
        List<ErrorResponse.FieldError> details = ex.getConstraintViolations().stream()
                .map(v -> ErrorResponse.FieldError.builder()
                        .field(v.getPropertyPath().toString())
                        .reason(v.getMessage())
                        .build())
                .collect(Collectors.toList());
        ErrorResponse body = ErrorResponse.builder()
                .code(ErrorCode.BAD_REQUEST.getCode())
                .message(ErrorCode.BAD_REQUEST.getMessage())
                .details(details)
                .requestId(RequestContext.current().getRequestId())
                .timestamp(Instant.now())
                .build();
        return ResponseEntity.badRequest().body(body);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnknown(Exception ex) {
        log.error("[{}] unhandled exception", RequestContext.current().getRequestId(), ex);
        ErrorResponse body = ErrorResponse.builder()
                .code(ErrorCode.INTERNAL_ERROR.getCode())
                .message(ErrorCode.INTERNAL_ERROR.getMessage())
                .requestId(RequestContext.current().getRequestId())
                .timestamp(Instant.now())
                .build();
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }

    private ErrorResponse.FieldError toFieldError(FieldError fe) {
        return ErrorResponse.FieldError.builder()
                .field(fe.getField())
                .reason(fe.getDefaultMessage())
                .build();
    }
}
