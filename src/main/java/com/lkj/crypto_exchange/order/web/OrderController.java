package com.lkj.crypto_exchange.order.web;

import com.lkj.crypto_exchange.auth.security.AuthPrincipal;
import com.lkj.crypto_exchange.order.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class OrderController {

	private final OrderService orderService;

	@GetMapping
	public OrderPageResponse getOrders(
		@AuthenticationPrincipal AuthPrincipal principal,
		@RequestParam(required = false) Long cursor
	) {
		return OrderPageResponse.from(orderService.getOrders(principal.userId(), cursor));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public OrderResponse place(
		@AuthenticationPrincipal AuthPrincipal principal,
		@Valid @RequestBody PlaceOrderRequest request
	) {
		return OrderResponse.from(orderService.place(
			principal.userId(), request.market(), request.side(), request.price(), request.quantity()));
	}

	@PostMapping("/{orderId}/cancel")
	public OrderResponse cancel(
		@AuthenticationPrincipal AuthPrincipal principal,
		@PathVariable Long orderId
	) {
		return OrderResponse.from(orderService.cancel(principal.userId(), orderId));
	}
}
