package com.novashop.cart.application.command;

import lombok.Builder;
import lombok.Data;

/** 加入购物车命令（应用层输入）。 */
@Data
@Builder
public class AddCartItemCommand {
    private String userId;
    private String skuId;
    private int quantity;
    private Boolean selected;
    private String idempotencyKey;
}
