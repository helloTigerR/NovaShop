package com.novashop.order.controller;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.common.web.exception.GlobalExceptionHandler;
import com.novashop.order.api.dto.PaymentIntentView;
import com.novashop.order.application.exception.IdempotencyConflictException;
import com.novashop.order.application.handler.CreateOrderHandler;
import com.novashop.order.application.handler.GetOrderHandler;
import com.novashop.order.application.handler.PayOrderHandler;
import com.novashop.order.application.port.OrderAuthenticator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrderController.class)
@Import({OrderExceptionHandler.class, GlobalExceptionHandler.class})
class OrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private OrderAuthenticator authenticator;
    @MockBean
    private CreateOrderHandler createOrderHandler;
    @MockBean
    private GetOrderHandler getOrderHandler;
    @MockBean
    private PayOrderHandler payOrderHandler;

    @Test
    void idempotencyConflictUsesSpecificAdviceInsteadOfGlobal500() throws Exception {
        when(authenticator.authenticate("Bearer valid")).thenReturn("user-1");
        when(createOrderHandler.handle(any())).thenThrow(new IdempotencyConflictException());

        mockMvc.perform(post("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer valid")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"skuId\":\"sku-1\",\"quantity\":1}],\"addressId\":\"addr-1\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORD-5003"));
    }

    @Test
    void missingTokenIsUnauthorizedWithoutAnonymousFallback() throws Exception {
        when(authenticator.authenticate(null))
                .thenThrow(new BusinessException(ErrorCode.UNAUTHORIZED, "缺少 Bearer 访问令牌"));

        mockMvc.perform(post("/api/v1/orders")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"skuId\":\"sku-1\",\"quantity\":1}],\"addressId\":\"addr-1\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("IDN-2001"));
    }

    @Test
    void payReturns201WithPaymentIntent() throws Exception {
        when(authenticator.authenticate("Bearer valid")).thenReturn("user-1");
        when(payOrderHandler.handle(any())).thenReturn(PaymentIntentView.builder()
                .paymentId("pay-1").orderId("order-1").channel("MOCK")
                .amount(19900L).currency("CNY").status("PENDING")
                .expireAt(Instant.parse("2026-12-09T00:30:00Z")).build());

        mockMvc.perform(post("/api/v1/orders/order-1/pay")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer valid"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.paymentId").value("pay-1"))
                .andExpect(jsonPath("$.data.orderId").value("order-1"))
                .andExpect(jsonPath("$.data.status").value("PENDING"));
    }

    @Test
    void payOnInvalidStateReturns409Ord5001() throws Exception {
        when(authenticator.authenticate("Bearer valid")).thenReturn("user-1");
        when(payOrderHandler.handle(any())).thenThrow(
                new BusinessException(ErrorCode.ORDER_INVALID_STATE, "订单状态不允许支付"));

        mockMvc.perform(post("/api/v1/orders/order-1/pay")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer valid"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORD-5001"));
    }
}
