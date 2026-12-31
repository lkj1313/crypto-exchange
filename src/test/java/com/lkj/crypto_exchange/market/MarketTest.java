package com.lkj.crypto_exchange.market;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lkj.crypto_exchange.account.entity.Account;
import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class MarketTest {

	@ParameterizedTest
	@EnumSource(Market.class)
	void everyMarket_priceTimesQuantityFitsInBalanceScale(Market market) {
		assertThat(market.getPriceScale() + market.getQuantityScale())
			.isLessThanOrEqualTo(Account.AMOUNT_SCALE);
		assertThat(market.getBaseAsset()).isNotEqualTo(market.getQuoteAsset());
	}

	@ParameterizedTest
	@ValueSource(strings = {"65000", "100.1", "100.12", "100.1200", "0.01"})
	void validatePrice_withinScale_passes(String price) {
		assertThatCode(() -> Market.BTC_USDT.validatePrice(new BigDecimal(price))).doesNotThrowAnyException();
	}

	@Test
	void validatePrice_overScale_isRejected() {
		assertThatThrownBy(() -> Market.BTC_USDT.validatePrice(new BigDecimal("100.123")))
			.isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT))
			.hasMessage("가격은 소수점 2자리까지 입력할 수 있습니다.");
	}

	@ParameterizedTest
	@ValueSource(strings = {"1", "0.5", "0.000001"})
	void validateQuantity_withinScale_passes(String quantity) {
		assertThatCode(() -> Market.BTC_USDT.validateQuantity(new BigDecimal(quantity))).doesNotThrowAnyException();
	}

	@Test
	void validateQuantity_overScale_isRejected() {
		assertThatThrownBy(() -> Market.BTC_USDT.validateQuantity(new BigDecimal("0.0000001")))
			.isInstanceOf(BusinessException.class)
			.hasMessage("수량은 소수점 6자리까지 입력할 수 있습니다.");
	}

	@Test
	void validate_zeroNegativeOrNull_isRejected() {
		for (BigDecimal value : new BigDecimal[] {BigDecimal.ZERO, new BigDecimal("-1"), null}) {
			assertThatThrownBy(() -> Market.BTC_USDT.validatePrice(value))
				.isInstanceOf(BusinessException.class)
				.hasMessage("가격은 0보다 커야 합니다.");
			assertThatThrownBy(() -> Market.BTC_USDT.validateQuantity(value))
				.isInstanceOf(BusinessException.class)
				.hasMessage("수량은 0보다 커야 합니다.");
		}
	}
}
