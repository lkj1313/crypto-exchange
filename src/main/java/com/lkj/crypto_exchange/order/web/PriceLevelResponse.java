package com.lkj.crypto_exchange.order.web;

import com.lkj.crypto_exchange.order.repository.PriceLevel;

public record PriceLevelResponse(String price, String quantity) {

	public static PriceLevelResponse from(PriceLevel level) {
		return new PriceLevelResponse(level.price().toPlainString(), level.quantity().toPlainString());
	}
}
