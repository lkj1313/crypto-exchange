package com.lkj.crypto_exchange.market;

import com.lkj.crypto_exchange.asset.Asset;
import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 거래할 수 있는 자산의 짝.
 * 가격 × 수량이 잔고의 소수 8자리를 넘지 않도록 priceScale + quantityScale은 8 이하여야 한다.
 */
@Getter
@RequiredArgsConstructor
public enum Market {

	BTC_USDT(Asset.BTC, Asset.USDT, 2, 6);

	private final Asset baseAsset;
	private final Asset quoteAsset;
	private final int priceScale;
	private final int quantityScale;

	public void validatePrice(BigDecimal price) {
		validate(price, priceScale, "가격");
	}

	public void validateQuantity(BigDecimal quantity) {
		validate(quantity, quantityScale, "수량");
	}

	private static void validate(BigDecimal value, int maxScale, String name) {
		if (value == null || value.signum() <= 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, name + "은 0보다 커야 합니다.");
		}
		if (value.stripTrailingZeros().scale() > maxScale) {
			throw new BusinessException(
				ErrorCode.INVALID_INPUT,
				name + "은 소수점 " + maxScale + "자리까지 입력할 수 있습니다."
			);
		}
	}
}
