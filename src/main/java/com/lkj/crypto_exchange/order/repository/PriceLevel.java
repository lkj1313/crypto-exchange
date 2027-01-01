package com.lkj.crypto_exchange.order.repository;

import java.math.BigDecimal;

/** 같은 가격에 기다리는 주문들의 남은 수량을 더한 것. */
public record PriceLevel(BigDecimal price, BigDecimal quantity) {
}
