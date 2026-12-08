package com.novashop.cart.application.handler;

import com.novashop.cart.api.dto.CartView;
import com.novashop.cart.application.command.AddCartItemCommand;
import com.novashop.cart.application.port.CartIdempotencyStore;
import com.novashop.cart.application.service.CartViewMapper;
import com.novashop.cart.domain.model.Cart;
import com.novashop.cart.domain.repository.CartRepository;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

/** 加入购物车：同用户锁内完成幂等判断、数量合并和首次结果保存。 */
@Component
@RequiredArgsConstructor
public class AddCartItemHandler {

    private final CartRepository cartRepository;
    private final CartIdempotencyStore idempotencyStore;

    public CartView handle(AddCartItemCommand cmd) {
        if (cmd.getIdempotencyKey() == null || cmd.getIdempotencyKey().isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "Idempotency-Key 不能为空");
        }
        String fingerprint = fingerprint(cmd);
        return cartRepository.withLock(cmd.getUserId(), () -> {
            Optional<CartIdempotencyStore.IdempotencyRecord> replay =
                    idempotencyStore.find(cmd.getUserId(), cmd.getIdempotencyKey());
            if (replay.isPresent()) {
                if (!replay.get().fingerprint().equals(fingerprint)) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "Idempotency-Key 已用于不同请求");
                }
                return replay.get().view();
            }

            Cart cart = cartRepository.findByUserId(cmd.getUserId())
                    .orElse(new Cart(cmd.getUserId()));
            cart.addItem(cmd.getSkuId(), cmd.getQuantity(), cmd.getSelected(), Instant.now());
            cartRepository.save(cart);
            CartView view = CartViewMapper.toView(cart);
            idempotencyStore.save(cmd.getUserId(), cmd.getIdempotencyKey(), fingerprint, view);
            return view;
        });
    }

    private static String fingerprint(AddCartItemCommand cmd) {
        String canonical = cmd.getSkuId().length() + ":" + cmd.getSkuId()
                + ":" + cmd.getQuantity() + ":" + cmd.getSelected();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
