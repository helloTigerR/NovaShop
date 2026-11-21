package com.novashop.cart.application.handler;

import com.novashop.cart.api.dto.CartView;
import com.novashop.cart.application.command.AddCartItemCommand;
import com.novashop.cart.domain.model.Cart;
import com.novashop.cart.domain.repository.CartRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.stream.Collectors;

/** 加入购物车命令处理器。 */
@Component
@RequiredArgsConstructor
public class AddCartItemHandler {

    private final CartRepository cartRepository;

    public CartView handle(AddCartItemCommand cmd) {
        Cart cart = cartRepository.findByUserId(cmd.getUserId()).orElse(new Cart(cmd.getUserId()));
        cart.addItem(cmd.getSkuId(), cmd.getQuantity());
        cartRepository.save(cart);
        return CartView.builder()
                .items(cart.getItems().stream()
                        .map(i -> CartView.Item.builder()
                                .skuId(i.getSkuId()).quantity(i.getQuantity()).selected(i.isSelected()).build())
                        .collect(Collectors.toList()))
                .totalCount(cart.totalCount())
                .build();
    }
}
