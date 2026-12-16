package com.novashop.order.application.port;

/** inventory 扣减端口，以 orderId 幂等（已扣减返回 true，无预占返回 false）。 */
public interface StockDeductionPort {

    boolean deduct(String orderId);
}
