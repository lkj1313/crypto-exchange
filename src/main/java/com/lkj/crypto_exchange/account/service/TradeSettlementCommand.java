package com.lkj.crypto_exchange.account.service;

import com.lkj.crypto_exchange.asset.Asset;
import java.math.BigDecimal;

public record TradeSettlementCommand(
	Long tradeId,
	Long buyerUserId,
	Long sellerUserId,
	Asset baseAsset,
	Asset quoteAsset,
	BigDecimal tradePrice,
	BigDecimal buyerOrderPrice,
	BigDecimal quantity
) {
}
