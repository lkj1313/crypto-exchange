package com.lkj.crypto_exchange.common.error;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = GlobalExceptionHandlerTest.TestErrorController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandlerTest.TestErrorController.class, GlobalExceptionHandler.class})
class GlobalExceptionHandlerTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void businessException_returnsConfiguredStatusAndErrorResponse() throws Exception {
		mockMvc.perform(get("/test/business-error"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
			.andExpect(jsonPath("$.message").value("토큰이 만료되었습니다."))
			.andExpect(jsonPath("$.fieldErrors").doesNotExist())
			.andExpect(jsonPath("$.timestamp").exists());
	}

	@Test
	void validationFailure_returns400WithFieldErrors() throws Exception {
		mockMvc.perform(post("/test/validation")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
			.andExpect(jsonPath("$.fieldErrors[0].field").value("name"))
			.andExpect(jsonPath("$.fieldErrors[0].reason").isNotEmpty())
			.andExpect(jsonPath("$.timestamp").exists());
	}

	@Test
	void malformedJson_returns400InvalidJson() throws Exception {
		mockMvc.perform(post("/test/validation")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{broken-json"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_JSON"))
			.andExpect(jsonPath("$.fieldErrors").doesNotExist())
			.andExpect(jsonPath("$.timestamp").exists());
	}

	@Test
	void unexpectedException_returns500WithoutLeakingInternalMessage() throws Exception {
		mockMvc.perform(get("/test/unexpected-error"))
			.andExpect(status().isInternalServerError())
			.andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
			.andExpect(jsonPath("$.message").value(ErrorCode.INTERNAL_ERROR.getMessage()))
			.andExpect(content().string(not(containsString("secret-db-detail"))))
			.andExpect(jsonPath("$.timestamp").exists());
	}

	@RestController
	static class TestErrorController {

		@GetMapping("/test/business-error")
		void throwBusinessError() {
			throw new BusinessException(ErrorCode.UNAUTHORIZED, "토큰이 만료되었습니다.");
		}

		@PostMapping("/test/validation")
		void validate(@Valid @RequestBody SampleRequest request) {
		}

		@GetMapping("/test/unexpected-error")
		void throwUnexpectedError() {
			throw new IllegalStateException("secret-db-detail");
		}
	}

	record SampleRequest(@NotBlank(message = "이름은 필수입니다.") String name) {
	}
}
