package com.lkj.crypto_exchange.account.service;

import com.lkj.crypto_exchange.account.entity.Account;
import com.lkj.crypto_exchange.account.entity.LedgerEntry;
import com.lkj.crypto_exchange.account.entity.LedgerEntryType;
import com.lkj.crypto_exchange.account.entity.LedgerRefType;
import com.lkj.crypto_exchange.account.repository.AccountRepository;
import com.lkj.crypto_exchange.account.repository.LedgerEntryRepository;
import com.lkj.crypto_exchange.asset.Asset;
import com.lkj.crypto_exchange.common.error.BusinessException;
import com.lkj.crypto_exchange.common.error.ErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class AccountService {

	private static final int LEDGER_PAGE_SIZE = 20;
	private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(Account.AMOUNT_SCALE, RoundingMode.UNNECESSARY);

	private final AccountRepository accountRepository;
	private final LedgerEntryRepository ledgerEntryRepository;
	private final AccountProvisioner accountProvisioner;
	private final TransactionTemplate transactionTemplate;

	@Transactional(readOnly = true)
	public List<BalanceResult> getBalances(Long userId) {
		Map<Asset, Account> accounts = accountRepository.findAllByUserId(userId).stream()
			.collect(Collectors.toMap(Account::getAsset, Function.identity()));

		return Arrays.stream(Asset.values())
			.map(asset -> accounts.containsKey(asset)
				? BalanceResult.from(accounts.get(asset))
				: BalanceResult.empty(asset))
			.toList();
	}

	/** cursor보다 오래된 내역을 최근 순으로 조회한다. 첫 조회는 cursor에 null을 넘긴다. */
	@Transactional(readOnly = true)
	public LedgerPageResult getLedgerEntries(Long userId, Asset asset, Long cursor) {
		requireAsset(asset);
		Optional<Long> accountId = accountRepository.findIdByUserIdAndAsset(userId, asset);
		if (accountId.isEmpty()) {
			return new LedgerPageResult(List.of(), null);
		}

		long before = cursor == null ? Long.MAX_VALUE : cursor;
		// 다음 페이지가 있는지 알기 위해 하나 더 가져온다.
		List<LedgerEntry> found = ledgerEntryRepository.findByAccountIdAndIdLessThanOrderByIdDesc(
			accountId.get(), before, Limit.of(LEDGER_PAGE_SIZE + 1));

		boolean hasNext = found.size() > LEDGER_PAGE_SIZE;
		List<LedgerEntry> entries = hasNext ? found.subList(0, LEDGER_PAGE_SIZE) : found;
		Long nextCursor = hasNext ? entries.getLast().getId() : null;
		return new LedgerPageResult(entries.stream().map(LedgerEntryResult::from).toList(), nextCursor);
	}

	public BalanceResult deposit(Long userId, Asset asset, BigDecimal amount) {
		if (userId == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "사용자 ID가 필요합니다.");
		}
		requireAsset(asset);
		BigDecimal normalizedAmount = normalizePositiveAmount(amount);

		Long accountId = ensureAccountId(userId, asset);

		return Objects.requireNonNull(transactionTemplate.execute(status -> {
			Account account = accountRepository.findByUserIdAndAssetForUpdate(userId, asset)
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
	public BalanceResult lock(Long userId, Asset asset, BigDecimal amount, Long orderId) {
		requireUserAndOrderId(userId, orderId);
		requireAsset(asset);
		BigDecimal normalizedAmount = normalizePositiveAmount(amount);

		Account account = accountRepository.findByUserIdAndAssetForUpdate(userId, asset)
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
	public BalanceResult unlock(Long userId, Asset asset, BigDecimal amount, Long orderId) {
		requireUserAndOrderId(userId, orderId);
		requireAsset(asset);
		BigDecimal normalizedAmount = normalizePositiveAmount(amount);

		Account account = accountRepository.findByUserIdAndAssetForUpdate(userId, asset)
			.orElseThrow(() -> new IllegalStateException(
				"동결 해제할 계좌가 존재하지 않습니다. userId=" + userId + ", asset=" + asset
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

		Asset baseAsset = command.baseAsset();
		Asset quoteAsset = command.quoteAsset();
		requireAsset(baseAsset);
		requireAsset(quoteAsset);
		if (baseAsset == quoteAsset) {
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

	private Long ensureAccountId(Long userId, Asset asset) {
		return accountRepository.findIdByUserIdAndAsset(userId, asset)
			.orElseGet(() -> accountProvisioner.createIfAbsentAndGetId(userId, asset));
	}

	private void requireAsset(Asset asset) {
		if (asset == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "자산이 필요합니다.");
		}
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

	public record BalanceResult(Long accountId, Asset asset, BigDecimal available, BigDecimal locked) {

		static BalanceResult from(Account account) {
			return new BalanceResult(
				account.getId(),
				account.getAsset(),
				account.getAvailable(),
				account.getLocked()
			);
		}

		// 아직 계좌가 없는 자산의 잔고. 계좌가 없으므로 accountId는 null이다.
		static BalanceResult empty(Asset asset) {
			return new BalanceResult(null, asset, ZERO, ZERO);
		}
	}

	/** nextCursor가 null이면 더 볼 내역이 없다는 뜻이다. */
	public record LedgerPageResult(List<LedgerEntryResult> entries, Long nextCursor) {
	}

	public record LedgerEntryResult(
		Long id,
		LedgerEntryType type,
		BigDecimal deltaAvailable,
		BigDecimal deltaLocked,
		Instant createdAt
	) {

		static LedgerEntryResult from(LedgerEntry entry) {
			return new LedgerEntryResult(
				entry.getId(),
				entry.getEntryType(),
				entry.getDeltaAvailable(),
				entry.getDeltaLocked(),
				entry.getCreatedAt()
			);
		}
	}
}
