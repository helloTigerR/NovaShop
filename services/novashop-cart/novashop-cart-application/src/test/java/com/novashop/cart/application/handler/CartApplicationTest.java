package com.novashop.cart.application.handler;

import com.novashop.cart.api.dto.CartView;
import com.novashop.cart.application.command.AddCartItemCommand;
import com.novashop.cart.application.port.CartIdempotencyStore;
import com.novashop.cart.domain.model.Cart;
import com.novashop.cart.domain.repository.CartRepository;
import com.novashop.common.web.ErrorCode;
import com.novashop.common.web.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CartApplicationTest {

    private FakeCartRepository repository;
    private FakeIdempotencyStore idempotencyStore;
    private AddCartItemHandler addHandler;
    private CartCommandHandler commandHandler;

    @BeforeEach
    void setUp() {
        repository = new FakeCartRepository();
        idempotencyStore = new FakeIdempotencyStore();
        addHandler = new AddCartItemHandler(repository, idempotencyStore);
        commandHandler = new CartCommandHandler(repository);
    }

    @Test
    void idempotentReplayReturnsFirstViewWithoutMergingAgain() {
        AddCartItemCommand command = addCommand("u1", "key-1", "sku-a", 2);
        CartView first = addHandler.handle(command);
        CartView replay = addHandler.handle(command);

        assertSame(first, replay);
        assertEquals(2, replay.getItems().getFirst().getQuantity());
        assertEquals(first.getItems().getFirst().getAddedAt(), replay.getItems().getFirst().getAddedAt());
        assertEquals(1, repository.saveCount);

        BusinessException conflict = assertThrows(BusinessException.class,
                () -> addHandler.handle(addCommand("u1", "key-1", "sku-a", 3)));
        assertEquals(ErrorCode.BAD_REQUEST, conflict.getErrorCode());
        assertEquals(2, repository.store.get("u1").getItems().getFirst().getQuantity());
        assertEquals(1, repository.saveCount);
    }

    @Test
    void missingIdempotencyKeyIsRejected() {
        AddCartItemCommand command = addCommand("u1", " ", "sku-a", 1);
        BusinessException ex = assertThrows(BusinessException.class, () -> addHandler.handle(command));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
        assertTrue(repository.store.isEmpty());
    }

    @Test
    void emptyPatchHasNoWriteSideEffectButStillRequiresItem() {
        Cart cart = new Cart("u1");
        cart.addItem("sku-a", 2, true, Instant.parse("2026-12-01T00:00:00Z"));
        repository.store.put("u1", cart);

        CartView view = commandHandler.update("u1", "sku-a", null, null);
        assertEquals(2, view.getTotalSelectedCount());
        assertEquals(0, repository.saveCount);

        BusinessException missing = assertThrows(BusinessException.class,
                () -> commandHandler.update("u1", "missing", null, null));
        assertEquals(ErrorCode.CART_ITEM_NOT_FOUND, missing.getErrorCode());
    }

    @Test
    void deleteAndClearAreIdempotent() {
        assertDoesNotThrow(() -> commandHandler.deleteItem("u1", "missing"));
        assertDoesNotThrow(() -> commandHandler.clear("u1"));

        Cart cart = new Cart("u1");
        cart.addItem("sku-a", 2, true, Instant.now());
        repository.store.put("u1", cart);
        commandHandler.deleteItem("u1", "sku-a");
        commandHandler.deleteItem("u1", "sku-a");
        assertTrue(repository.store.isEmpty());

        repository.store.put("u1", cart);
        commandHandler.clear("u1");
        commandHandler.clear("u1");
        assertTrue(repository.store.isEmpty());
    }

    private static AddCartItemCommand addCommand(String userId, String key, String skuId, int quantity) {
        return AddCartItemCommand.builder()
                .userId(userId).idempotencyKey(key).skuId(skuId).quantity(quantity).build();
    }

    private static final class FakeCartRepository implements CartRepository {
        private final Map<String, Cart> store = new HashMap<>();
        private int saveCount;

        @Override
        public Cart save(Cart cart) {
            saveCount++;
            if (cart.getItems().isEmpty()) {
                store.remove(cart.getUserId());
            } else {
                store.put(cart.getUserId(), cart);
            }
            return cart;
        }

        @Override
        public Optional<Cart> findByUserId(String userId) {
            return Optional.ofNullable(store.get(userId));
        }

        @Override
        public void deleteByUserId(String userId) {
            store.remove(userId);
        }

        @Override
        public <T> T withLock(String userId, Supplier<T> action) {
            return action.get();
        }
    }

    private static final class FakeIdempotencyStore implements CartIdempotencyStore {
        private final Map<String, IdempotencyRecord> store = new HashMap<>();

        @Override
        public Optional<IdempotencyRecord> find(String userId, String idempotencyKey) {
            return Optional.ofNullable(store.get(userId + ":" + idempotencyKey));
        }

        @Override
        public void save(String userId, String idempotencyKey, String fingerprint, CartView firstView) {
            store.put(userId + ":" + idempotencyKey, new IdempotencyRecord(fingerprint, firstView));
        }
    }
}
