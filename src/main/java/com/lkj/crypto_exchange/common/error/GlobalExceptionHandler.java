package com.lkj.crypto_exchange.common.error;

import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

	@ExceptionHandler(BusinessException.class)
	public ResponseEntity<ErrorResponse> handleBusinessException(BusinessException e) {
		ErrorCode errorCode = e.getErrorCode();
		log.warn("Business exception: code={}, message={}", errorCode.name(), e.getMessage());
		return ResponseEntity
			.status(errorCode.getStatus())
			.body(ErrorResponse.of(errorCode, e.getMessage()));
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ErrorResponse> handleValidationException(MethodArgumentNotValidException e) {
		List<ErrorResponse.FieldErrorDetail> fieldErrors = e.getBindingResult()
			.getFieldErrors()
			.stream()
			.map(err -> new ErrorResponse.FieldErrorDetail(err.getField(), err.getDefaultMessage()))
			.toList();
		return ResponseEntity
			.status(ErrorCode.INVALID_INPUT.getStatus())
			.body(ErrorResponse.of(ErrorCode.INVALID_INPUT, fieldErrors));
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ResponseEntity<ErrorResponse> handleTypeMismatchException(MethodArgumentTypeMismatchException e) {
		return ResponseEntity
			.status(ErrorCode.INVALID_INPUT.getStatus())
			.body(ErrorResponse.of(
				ErrorCode.INVALID_INPUT,
				List.of(new ErrorResponse.FieldErrorDetail(e.getName(), "지원하지 않는 값입니다."))
			));
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ErrorResponse> handleUnreadableException(HttpMessageNotReadableException e) {
		log.warn("Malformed request body: {}", e.getMessage());
		return ResponseEntity
			.status(ErrorCode.INVALID_JSON.getStatus())
			.body(ErrorResponse.of(ErrorCode.INVALID_JSON));
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ErrorResponse> handleUnexpectedException(Exception e) {
		log.error("Unhandled exception", e);
		return ResponseEntity
			.status(ErrorCode.INTERNAL_ERROR.getStatus())
			.body(ErrorResponse.of(ErrorCode.INTERNAL_ERROR));
	}
}
