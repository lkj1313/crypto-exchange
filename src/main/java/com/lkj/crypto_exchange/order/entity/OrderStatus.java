package com.lkj.crypto_exchange.order.entity;

/**
 * 일부만 체결된 주문도 OPEN이다. 체결된 양은 quantity와 remainingQuantity의 차이로 알 수 있다.
 */
public enum OrderStatus {
	OPEN,
	FILLED,
	CANCELED
}
