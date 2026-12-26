package com.lkj.crypto_exchange.common.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

public record ErrorResponse(
	String code,
	String message,
	@JsonInclude(JsonInclude.Include.NON_EMPTY)
	List<FieldErrorDetail> fieldErrors,
	Instant timestamp
) {

	public record FieldErrorDetail(String field, String reason) {
	}

	public static ErrorResponse of(ErrorCode errorCode) {
		return new ErrorResponse(errorCode.name(), errorCode.getMessage(), null, Instant.now());
	}

	public static ErrorResponse of(ErrorCode errorCode, String message) {
		return new ErrorResponse(errorCode.name(), message, null, Instant.now());
	}

	public static ErrorResponse of(ErrorCode errorCode, List<FieldErrorDetail> fieldErrors) {
		return new ErrorResponse(errorCode.name(), errorCode.getMessage(), fieldErrors, Instant.now());
	}
}
