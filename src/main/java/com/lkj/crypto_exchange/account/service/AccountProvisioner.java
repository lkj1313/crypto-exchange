package com.lkj.crypto_exchange.account.service;

import com.lkj.crypto_exchange.account.repository.AccountRepository;
import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class AccountProvisioner {

	private final AccountRepository accountRepository;

	@Transactional
	public Long createIfAbsentAndGetId(Long userId, String normalizedAsset) {
		accountRepository.insertIgnoreIfAbsent(userId, normalizedAsset);
		return accountRepository.findIdByUserIdAndAsset(userId, normalizedAsset)
			.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
	}
}
