package com.lkj.crypto_exchange.account.service;

import java.math.BigDecimal;

public record TradeSettlementCommand(
	Long tradeId,
	Long buyerUserId,
	Long sellerUserId,
	String baseAsset,
	String quoteAsset,
	BigDecimal tradePrice,
	BigDecimal buyerOrderPrice,
	BigDecimal quantity
) {
}
