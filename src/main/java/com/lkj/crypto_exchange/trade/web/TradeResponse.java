package com.lkj.crypto_exchange.trade.web;

import com.lkj.crypto_exchange.trade.service.TradeService.TradeResult;
import java.time.Instant;

public record TradeResponse(Long tradeId, String price, String quantity, Instant createdAt) {

	public static TradeResponse from(TradeResult result) {
		return new TradeResponse(
			result.tradeId(),
			result.price().toPlainString(),
			result.quantity().toPlainString(),
			result.createdAt()
		);
	}
}
