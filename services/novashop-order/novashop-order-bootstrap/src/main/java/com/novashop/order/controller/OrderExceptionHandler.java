package com.novashop.order.controller;

import com.novashop.common.context.RequestContext;
import com.novashop.common.web.ErrorResponse;
import com.novashop.order.application.exception.IdempotencyConflictException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;

/** order 专用错误码，不扩张公共错误码枚举。 */
@RestControllerAdvice
public class OrderExceptionHandler {

    @ExceptionHandler(IdempotencyConflictException.class)
    public ResponseEntity<ErrorResponse> handleIdempotencyConflict(IdempotencyConflictException exception) {
        ErrorResponse body = ErrorResponse.builder()
                .code(IdempotencyConflictException.CODE)
                .message(exception.getMessage())
                .requestId(RequestContext.current().getRequestId())
                .timestamp(Instant.now())
                .build();
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }
}
