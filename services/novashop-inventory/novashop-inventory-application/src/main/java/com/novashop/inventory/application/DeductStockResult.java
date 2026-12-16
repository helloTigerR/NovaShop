package com.novashop.inventory.application;

/** 扣减库存结果：deducted 表示是否存在可扣减的预占（幂等重复调用仍为 true）。 */
public record DeductStockResult(boolean deducted) {
}
