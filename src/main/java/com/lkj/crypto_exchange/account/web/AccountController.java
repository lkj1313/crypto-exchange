package com.lkj.crypto_exchange.account.web;

import com.lkj.crypto_exchange.account.service.AccountService;
import com.lkj.crypto_exchange.asset.Asset;
import com.lkj.crypto_exchange.auth.security.AuthPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
public class AccountController {

	private final AccountService accountService;

	@GetMapping
	public List<BalanceResponse> getBalances(@AuthenticationPrincipal AuthPrincipal principal) {
		return accountService.getBalances(principal.userId()).stream()
			.map(BalanceResponse::from)
			.toList();
	}

	@GetMapping("/{asset}/ledger-entries")
	public LedgerPageResponse getLedgerEntries(
		@AuthenticationPrincipal AuthPrincipal principal,
		@PathVariable Asset asset,
		@RequestParam(required = false) Long cursor
	) {
		return LedgerPageResponse.from(accountService.getLedgerEntries(principal.userId(), asset, cursor));
	}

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
