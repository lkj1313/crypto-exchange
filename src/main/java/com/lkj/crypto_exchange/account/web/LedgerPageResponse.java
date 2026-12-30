package com.lkj.crypto_exchange.account.web;

import com.lkj.crypto_exchange.account.service.AccountService.LedgerPageResult;
import java.util.List;

public record LedgerPageResponse(List<LedgerEntryResponse> entries, Long nextCursor) {

	public static LedgerPageResponse from(LedgerPageResult result) {
		return new LedgerPageResponse(
			result.entries().stream().map(LedgerEntryResponse::from).toList(),
			result.nextCursor()
		);
	}
}
