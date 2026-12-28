package com.lkj.crypto_exchange.account.repository;

import java.math.BigDecimal;

public record LedgerSum(BigDecimal available, BigDecimal locked) {

	public LedgerSum {
		available = (available == null) ? BigDecimal.ZERO : available;
		locked = (locked == null) ? BigDecimal.ZERO : locked;
	}
}
