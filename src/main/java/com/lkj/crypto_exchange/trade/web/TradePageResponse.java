package com.lkj.crypto_exchange.trade.web;

import com.lkj.crypto_exchange.trade.service.TradeService.TradePageResult;
import java.util.List;

public record TradePageResponse(List<TradeResponse> trades, Long nextCursor) {

	public static TradePageResponse from(TradePageResult result) {
		return new TradePageResponse(
			result.trades().stream().map(TradeResponse::from).toList(),
			result.nextCursor()
		);
	}
}
