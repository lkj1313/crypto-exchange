package com.lkj.crypto_exchange.trade.web;

import com.lkj.crypto_exchange.auth.security.AuthPrincipal;
import com.lkj.crypto_exchange.market.Market;
import com.lkj.crypto_exchange.trade.service.TradeService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class TradeController {

	private final TradeService tradeService;

	@GetMapping("/orders/{orderId}/trades")
	public TradePageResponse getTrades(
		@AuthenticationPrincipal AuthPrincipal principal,
		@PathVariable Long orderId,
		@RequestParam(required = false) Long cursor
	) {
		return TradePageResponse.from(tradeService.getTrades(principal.userId(), orderId, cursor));
	}

	@GetMapping("/markets/{market}/trades")
	public List<TradeResponse> getRecentTrades(@PathVariable Market market) {
		return tradeService.getRecentTrades(market).stream()
			.map(TradeResponse::from)
			.toList();
	}
}
