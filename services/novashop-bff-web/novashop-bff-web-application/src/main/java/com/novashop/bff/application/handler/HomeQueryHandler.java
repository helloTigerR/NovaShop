package com.novashop.bff.application.handler;

import com.novashop.bff.api.dto.HomeView;
import com.novashop.bff.application.query.HomeQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 首页查询处理器（聚合 catalog/banner 下游并裁剪）。
 * 骨架返回 mock 数据；完整实现调用下游 REST/gRPC 客户端并做字段裁剪（docs/02 §5）。
 */
@Component
@RequiredArgsConstructor
public class HomeQueryHandler {

    public HomeView handle(HomeQuery query) {
        return HomeView.builder()
                .banners(List.of(HomeView.Banner.builder()
                        .imageUrl("https://cdn.novashop.example.com/banner/1.jpg")
                        .link("/products/10001").build()))
                .recommended(List.of(HomeView.ProductCard.builder()
                        .productId("10001").title("无线降噪耳机").priceAmount(9950L)
                        .coverUrl("https://cdn.novashop.example.com/p/10001.jpg").build()))
                .build();
    }
}
