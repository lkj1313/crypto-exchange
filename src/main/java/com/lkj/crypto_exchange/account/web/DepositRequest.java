package com.lkj.crypto_exchange.account.web;

import com.lkj.crypto_exchange.asset.Asset;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

public record DepositRequest(
	@NotNull(message = "자산은 필수입니다.")
	Asset asset,

	@NotNull(message = "금액은 필수입니다.")
	@Positive(message = "금액은 0보다 커야 합니다.")
	@DecimalMax(value = "1000000", message = "한 번에 최대 1,000,000까지 입금할 수 있습니다.")
	BigDecimal amount
) {
}
