package com.lkj.crypto_exchange.auth.service;

import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;

public class RefreshTokenReuseException extends BusinessException {

	public RefreshTokenReuseException() {
		super(ErrorCode.UNAUTHORIZED, "폐기된 리프레시 토큰이 재사용되어 세션이 만료되었습니다.");
	}
}
