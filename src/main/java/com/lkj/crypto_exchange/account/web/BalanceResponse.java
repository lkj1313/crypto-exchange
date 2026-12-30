package com.lkj.crypto_exchange.account.web;

import com.lkj.crypto_exchange.account.service.AccountService.BalanceResult;
import com.lkj.crypto_exchange.asset.Asset;

public record BalanceResponse(Asset asset, String available, String locked) {

	public static BalanceResponse from(BalanceResult result) {
		return new BalanceResponse(
			result.asset(),
			result.available().toPlainString(),
			result.locked().toPlainString()
		);
	}
}
