package com.novashop.order.controller;

import com.novashop.common.web.ErrorResponse;
import com.novashop.order.application.exception.IdempotencyConflictException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OrderExceptionHandlerTest {

    @Test
    void idempotencyConflictIsOrd5003AndHttp409() {
        ResponseEntity<ErrorResponse> response = new OrderExceptionHandler()
                .handleIdempotencyConflict(new IdempotencyConflictException());

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("ORD-5003", response.getBody().getCode());
    }
}
