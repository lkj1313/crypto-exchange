package com.lkj.crypto_exchange.account.web;

import com.lkj.crypto_exchange.account.service.AccountService;
import com.lkj.crypto_exchange.auth.security.AuthPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
public class AccountController {

	private final AccountService accountService;

	@PostMapping("/deposits")
	public BalanceResponse deposit(
		@AuthenticationPrincipal AuthPrincipal principal,
		@Valid @RequestBody DepositRequest request
	) {
		return BalanceResponse.from(
			accountService.deposit(principal.userId(), request.asset(), request.amount())
		);
	}
}
