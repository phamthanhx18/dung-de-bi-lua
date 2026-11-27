package vn.dungdebilua.api;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import vn.dungdebilua.llm.LlmException;

@RestControllerAdvice
public class ApiExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	@ExceptionHandler(ApiException.class)
	ResponseEntity<Dto.ErrorResponse> handleApi(ApiException e) {
		return ResponseEntity.status(e.status()).body(new Dto.ErrorResponse(e.code(), e.getMessage()));
	}

	@ExceptionHandler(LlmException.class)
	ResponseEntity<Dto.ErrorResponse> handleLlm(LlmException e) {
		log.error("Mọi nhà cung cấp LLM đều lỗi: {}", e.getMessage());
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new Dto.ErrorResponse("LLM_UNAVAILABLE",
				"Người bên kia chưa trả lời được, bạn gửi lại sau ít phút nhé."));
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	ResponseEntity<Dto.ErrorResponse> handleUnreadable(HttpMessageNotReadableException e) {
		return ResponseEntity.badRequest()
				.body(new Dto.ErrorResponse("BAD_REQUEST", "Yêu cầu không đúng định dạng JSON."));
	}
}
