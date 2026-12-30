package com.lkj.crypto_exchange.account.web;

import com.lkj.crypto_exchange.account.entity.LedgerEntryType;
import com.lkj.crypto_exchange.account.service.AccountService.LedgerEntryResult;
import java.time.Instant;

public record LedgerEntryResponse(
	Long id,
	LedgerEntryType type,
	String deltaAvailable,
	String deltaLocked,
	Instant createdAt
) {

	public static LedgerEntryResponse from(LedgerEntryResult result) {
		return new LedgerEntryResponse(
			result.id(),
			result.type(),
			result.deltaAvailable().toPlainString(),
			result.deltaLocked().toPlainString(),
			result.createdAt()
		);
	}
}
