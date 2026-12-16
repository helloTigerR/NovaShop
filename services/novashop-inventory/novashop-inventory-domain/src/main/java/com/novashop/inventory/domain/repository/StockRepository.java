package com.novashop.inventory.domain.repository;

import com.novashop.inventory.domain.model.Stock;
import com.novashop.inventory.domain.model.StockReservation;

import java.util.Optional;

/** 库存仓储接口（领域层定义，基础设施层实现）。 */
public interface StockRepository {

    Stock save(Stock stock);

    Optional<Stock> findBySkuId(String skuId);

    /** 原子预占全部明细；同订单同请求幂等返回，异请求抛出冲突。 */
    StockReservation reserve(StockReservation reservation);

    Optional<StockReservation> findReservationByOrderId(String orderId);

    /**
     * 按订单扣减已预占库存（reserved → 0，available 不变），并将预占状态置为 DEDUCTED。
     * 严格幂等：无预占返回 false；已为 DEDUCTED 返回 true 且不改库存。
     */
    boolean deductByOrderId(String orderId);
}
