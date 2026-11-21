package com.novashop.bff.api.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/** 首页聚合视图（聚合 catalog 推荐 + banner，裁剪后返回前端）。 */
@Data
@Builder
public class HomeView {
    private List<Banner> banners;
    private List<ProductCard> recommended;

    @Data
    @Builder
    public static class Banner {
        private String imageUrl;
        private String link;
    }

    @Data
    @Builder
    public static class ProductCard {
        private String productId;
        private String title;
        private long priceAmount;
        private String coverUrl;
    }
}
