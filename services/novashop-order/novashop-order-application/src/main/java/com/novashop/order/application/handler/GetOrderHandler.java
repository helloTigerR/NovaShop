package com.novashop.order.application.handler;

import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import com.novashop.order.api.dto.OrderDetailResponse;
import com.novashop.order.application.service.OrderViewMapper;
import com.novashop.order.domain.model.Order;
import com.novashop.order.domain.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 订单详情查询，服务端二次校验归属。 */
@Component
@RequiredArgsConstructor
public class GetOrderHandler {

    private final OrderRepository orderRepository;

    public OrderDetailResponse handle(String userId, String orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_NOT_FOUND));
        if (!order.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问该订单");
        }
        return OrderViewMapper.toDetail(order);
    }
}
