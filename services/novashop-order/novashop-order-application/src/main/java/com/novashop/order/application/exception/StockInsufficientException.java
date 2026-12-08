package com.novashop.order.application.exception;

/** inventory 明确返回库存不足（RESOURCE_EXHAUSTED）。 */
public class StockInsufficientException extends RuntimeException {
    public StockInsufficientException() {
        super("库存不足");
    }
}
