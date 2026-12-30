package com.lkj.crypto_exchange.account.service;

import com.lkj.crypto_exchange.account.entity.Account;
import com.lkj.crypto_exchange.account.entity.LedgerEntry;
import com.lkj.crypto_exchange.account.entity.LedgerEntryType;
import com.lkj.crypto_exchange.account.entity.LedgerRefType;
import com.lkj.crypto_exchange.account.repository.AccountRepository;
import com.lkj.crypto_exchange.account.repository.LedgerEntryRepository;
import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class AccountService {

	private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(Account.AMOUNT_SCALE, RoundingMode.UNNECESSARY);

	private final AccountRepository accountRepository;
	private final LedgerEntryRepository ledgerEntryRepository;
	private final AccountProvisioner accountProvisioner;
	private final TransactionTemplate transactionTemplate;

	public BalanceResult deposit(Long userId, String asset, BigDecimal amount) {
		if (userId == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "사용자 ID가 필요합니다.");
		}
		String normalizedAsset = normalizeAsset(asset);
		BigDecimal normalizedAmount = normalizePositiveAmount(amount);

		Long accountId = ensureAccountId(userId, normalizedAsset);

		return Objects.requireNonNull(transactionTemplate.execute(status -> {
			Account account = accountRepository.findByUserIdAndAssetForUpdate(userId, normalizedAsset)
				.orElseThrow(() -> new IllegalStateException("확보된 계좌를 찾을 수 없습니다. accountId=" + accountId));

			account.deposit(normalizedAmount);
			ledgerEntryRepository.save(LedgerEntry.of(
				account.getId(),
				normalizedAmount,
				ZERO,
				LedgerEntryType.DEPOSIT,
				LedgerRefType.FAUCET,
				null
			));
			return BalanceResult.from(account);
		}));
	}

	@Transactional
	public BalanceResult lock(Long userId, String asset, BigDecimal amount, Long orderId) {
		requireUserAndOrderId(userId, orderId);
		String normalizedAsset = normalizeAsset(asset);
		BigDecimal normalizedAmount = normalizePositiveAmount(amount);

		Account account = accountRepository.findByUserIdAndAssetForUpdate(userId, normalizedAsset)
			.orElseThrow(() -> new BusinessException(ErrorCode.INSUFFICIENT_BALANCE));

		account.lock(normalizedAmount);
		ledgerEntryRepository.save(LedgerEntry.of(
			account.getId(),
			normalizedAmount.negate(),
			normalizedAmount,
			LedgerEntryType.ORDER_LOCK,
			LedgerRefType.ORDER,
			orderId
		));
		return BalanceResult.from(account);
	}

	@Transactional
	public BalanceResult unlock(Long userId, String asset, BigDecimal amount, Long orderId) {
		requireUserAndOrderId(userId, orderId);
		String normalizedAsset = normalizeAsset(asset);
		BigDecimal normalizedAmount = normalizePositiveAmount(amount);

		Account account = accountRepository.findByUserIdAndAssetForUpdate(userId, normalizedAsset)
			.orElseThrow(() -> new IllegalStateException(
				"동결 해제할 계좌가 존재하지 않습니다. userId=" + userId + ", asset=" + normalizedAsset
			));

		account.unlock(normalizedAmount);
		ledgerEntryRepository.save(LedgerEntry.of(
			account.getId(),
			normalizedAmount,
			normalizedAmount.negate(),
			LedgerEntryType.ORDER_UNLOCK,
			LedgerRefType.ORDER,
			orderId
		));
		return BalanceResult.from(account);
	}

	public void settleTrade(TradeSettlementCommand command) {
		if (command == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "정산 요청 정보가 필요합니다.");
		}
		if (command.tradeId() == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "체결 ID가 필요합니다.");
		}
		if (command.buyerUserId() == null || command.sellerUserId() == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "매수자와 매도자 ID가 모두 필요합니다.");
		}
		if (command.buyerUserId().equals(command.sellerUserId())) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "매수자와 매도자는 동일할 수 없습니다.");
		}

		String baseAsset = normalizeAsset(command.baseAsset());
		String quoteAsset = normalizeAsset(command.quoteAsset());
		if (baseAsset.equals(quoteAsset)) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "기준 자산과 결제 자산은 서로 달라야 합니다.");
		}

		BigDecimal tradePrice = normalizePositiveAmount(command.tradePrice());
		BigDecimal buyerOrderPrice = normalizePositiveAmount(command.buyerOrderPrice());
		BigDecimal quantity = normalizePositiveAmount(command.quantity());
		if (buyerOrderPrice.compareTo(tradePrice) < 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "체결 가격은 매수 주문 단가를 초과할 수 없습니다.");
		}

		BigDecimal tradeQuoteAmount = normalizePositiveAmount(tradePrice.multiply(quantity));
		BigDecimal lockedQuoteAmount = normalizePositiveAmount(buyerOrderPrice.multiply(quantity));
		BigDecimal refundQuoteAmount = lockedQuoteAmount.subtract(tradeQuoteAmount);

		Long buyerQuoteId = accountRepository.findIdByUserIdAndAsset(command.buyerUserId(), quoteAsset)
			.orElseThrow(() -> new IllegalStateException(
				"매수자 결제 계좌가 존재하지 않습니다. userId=" + command.buyerUserId() + ", asset=" + quoteAsset
			));
		Long sellerBaseId = accountRepository.findIdByUserIdAndAsset(command.sellerUserId(), baseAsset)
			.orElseThrow(() -> new IllegalStateException(
				"매도자 기준 자산 계좌가 존재하지 않습니다. userId=" + command.sellerUserId() + ", asset=" + baseAsset
			));
		Long buyerBaseId = ensureAccountId(command.buyerUserId(), baseAsset);
		Long sellerQuoteId = ensureAccountId(command.sellerUserId(), quoteAsset);

		List<Long> targetIds = List.of(buyerQuoteId, sellerQuoteId, sellerBaseId, buyerBaseId);

		transactionTemplate.executeWithoutResult(status -> {
			List<Account> lockedAccounts = accountRepository.findAllByIdInForUpdateOrderByIdAsc(targetIds);
			if (lockedAccounts.size() != 4) {
				throw new IllegalStateException("정산 대상 4개 계좌를 모두 잠그지 못했습니다. targetIds=" + targetIds);
			}
			Map<Long, Account> accountById = lockedAccounts.stream()
				.collect(Collectors.toMap(Account::getId, Function.identity()));

			Account buyerQuote = accountById.get(buyerQuoteId);
			Account sellerQuote = accountById.get(sellerQuoteId);
			Account sellerBase = accountById.get(sellerBaseId);
			Account buyerBase = accountById.get(buyerBaseId);

			List<LedgerEntry> entries = new ArrayList<>(5);

			buyerQuote.deductLocked(tradeQuoteAmount);
			entries.add(LedgerEntry.of(
				buyerQuote.getId(),
				ZERO,
				tradeQuoteAmount.negate(),
				LedgerEntryType.TRADE_SETTLE,
				LedgerRefType.TRADE,
				command.tradeId()
			));

			if (refundQuoteAmount.compareTo(BigDecimal.ZERO) > 0) {
				buyerQuote.unlock(refundQuoteAmount);
				entries.add(LedgerEntry.of(
					buyerQuote.getId(),
					refundQuoteAmount,
					refundQuoteAmount.negate(),
					LedgerEntryType.PRICE_REFUND,
					LedgerRefType.TRADE,
					command.tradeId()
				));
			}

			sellerQuote.creditAvailable(tradeQuoteAmount);
			entries.add(LedgerEntry.of(
				sellerQuote.getId(),
				tradeQuoteAmount,
				ZERO,
				LedgerEntryType.TRADE_SETTLE,
				LedgerRefType.TRADE,
				command.tradeId()
			));

			sellerBase.deductLocked(quantity);
			entries.add(LedgerEntry.of(
				sellerBase.getId(),
				ZERO,
				quantity.negate(),
				LedgerEntryType.TRADE_SETTLE,
				LedgerRefType.TRADE,
				command.tradeId()
			));

			buyerBase.creditAvailable(quantity);
			entries.add(LedgerEntry.of(
				buyerBase.getId(),
				quantity,
				ZERO,
				LedgerEntryType.TRADE_SETTLE,
				LedgerRefType.TRADE,
				command.tradeId()
			));

			ledgerEntryRepository.saveAll(entries);
		});
	}

	private void requireUserAndOrderId(Long userId, Long orderId) {
		if (userId == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "사용자 ID가 필요합니다.");
		}
		if (orderId == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "주문 ID가 필요합니다.");
		}
	}

	private Long ensureAccountId(Long userId, String normalizedAsset) {
		return accountRepository.findIdByUserIdAndAsset(userId, normalizedAsset)
			.orElseGet(() -> accountProvisioner.createIfAbsentAndGetId(userId, normalizedAsset));
	}

	private String normalizeAsset(String asset) {
		if (asset == null || asset.isBlank()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "자산 코드는 비어 있을 수 없습니다.");
		}
		String normalized = asset.trim().toUpperCase(Locale.ROOT);
		if (normalized.length() > 16 || !normalized.matches("^[A-Z0-9]+$")) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "자산 코드는 1~16자의 영문 대문자 또는 숫자여야 합니다.");
		}
		return normalized;
	}

	private BigDecimal normalizePositiveAmount(BigDecimal amount) {
		if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "금액은 0보다 커야 합니다.");
		}
		BigDecimal stripped = amount.stripTrailingZeros();
		if (stripped.scale() > Account.AMOUNT_SCALE) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "소수점은 최대 8자리까지 허용됩니다.");
		}
		return stripped.setScale(Account.AMOUNT_SCALE, RoundingMode.UNNECESSARY);
	}

	public record BalanceResult(Long accountId, String asset, BigDecimal available, BigDecimal locked) {

		static BalanceResult from(Account account) {
			return new BalanceResult(
				account.getId(),
				account.getAsset(),
				account.getAvailable(),
				account.getLocked()
			);
		}
	}
}
