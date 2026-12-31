package com.lkj.crypto_exchange.trade;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.trade.entity.Trade;
import java.math.BigDecimal;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TradeTest {

	@ParameterizedTest
	@CsvSource({"0, 1", "100.123, 1", "100, 0", "100, 0.0000001"})
	void of_invalidPriceOrQuantity_isRejected(BigDecimal price, BigDecimal quantity) {
		assertThatThrownBy(() -> Trade.of(Market.BTC_USDT, 1L, 2L, price, quantity))
			.isInstanceOf(BusinessException.class);
	}
}
