package vn.dungdebilua.llm;

import java.io.IOException;
import java.net.http.HttpTimeoutException;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Gọi Chat Completions của OpenAI; khi có schema thì bật structured output (response_format json_schema, strict).
 * Thứ tự lời nhắc: phần cố định (system) trước, lịch sử, rồi phần đổi theo lượt (một tin system cuối), để OpenAI tự
 * lưu đệm tiền tố dài nhất có thể.
 */
public class OpenAiClient implements LlmClient {

	private static final Logger log = LoggerFactory.getLogger(OpenAiClient.class);
	private static final ObjectMapper JSON = new ObjectMapper();

	private final LlmProperties.Provider config;
	private final int timeoutSeconds;
	/** Một số model suy luận không nhận temperature; gặp lỗi đó thì thôi gửi tham số này. */
	private final AtomicBoolean sendTemperature = new AtomicBoolean(true);

	public OpenAiClient(LlmProperties.Provider config, int timeoutSeconds) {
		this.config = config;
		this.timeoutSeconds = timeoutSeconds;
	}

	@Override
	public String name() {
		return "openai";
	}

	@Override
	public boolean isConfigured() {
		return config.isConfigured();
	}

	@Override
	public String complete(LlmRequest request) {
		return withErrors(() -> {
			String raw = LlmHttp.post(url(), headers(), JSON.writeValueAsString(body(request, false)), timeoutSeconds);
			JsonNode choice = JSON.readTree(raw).path("choices").path(0);
			String content = choice.path("message").path("content").asText("");
			if (content.isBlank()) {
				throw empty(choice.path("finish_reason").asText("?"));
			}
			return content;
		}, request, null);
	}

	@Override
	public String stream(LlmRequest request, Consumer<String> onText) {
		return withErrors(() -> {
			StringBuilder text = new StringBuilder();
			String[] finish = { "?" };
			LlmHttp.stream(url(), headers(), JSON.writeValueAsString(body(request, true)), timeoutSeconds, data -> {
				try {
					JsonNode choice = JSON.readTree(data).path("choices").path(0);
					String delta = choice.path("delta").path("content").asText("");
					if (choice.hasNonNull("finish_reason")) {
						finish[0] = choice.path("finish_reason").asText();
					}
					if (!delta.isEmpty()) {
						text.append(delta);
						onText.accept(text.toString());
					}
				}
				catch (IOException e) {
					log.debug("Bỏ qua một đoạn stream không đọc được");
				}
			});
			if (text.isEmpty()) {
				throw empty(finish[0]);
			}
			return text.toString();
		}, request, onText);
	}

	/** Hạn mức token cho lần gọi lại khi lời đáp rỗng vì chạm giới hạn. */
	static final int RETRY_TOKENS = 1200;

	/** Lời đáp rỗng: chạm hạn mức token (gọi lại được) hoặc lý do khác. */
	private static LlmException empty(String finishReason) {
		String message = "OpenAI trả về nội dung rỗng (finish_reason=" + finishReason + ")";
		return "length".equals(finishReason) ? new OutOfTokens(message) : new LlmException(message);
	}

	static final class OutOfTokens extends LlmException {
		OutOfTokens(String message) {
			super(message);
		}
	}

	private interface Call {
		String run() throws IOException, InterruptedException;
	}

	private String withErrors(Call call, LlmRequest request, Consumer<String> onText) {
		try {
			return call.run();
		}
		catch (OutOfTokens e) {
			// Model suy luận tiêu hết hạn mức trước khi kịp viết: gọi lại một lần với hạn mức rộng hơn.
			if (request.maxTokens() >= RETRY_TOKENS) {
				throw e;
			}
			log.warn("OpenAI hết {} token trước khi viết xong, gọi lại với {} token", request.maxTokens(), RETRY_TOKENS);
			LlmRequest wider = new LlmRequest(request.system(), request.messages(), request.temperature(), RETRY_TOKENS,
					request.schemaName(), request.schema(), request.context());
			return onText == null ? complete(wider) : stream(wider, onText);
		}
		catch (LlmHttp.StatusException e) {
			if (e.status == 400 && e.body.contains("temperature") && sendTemperature.compareAndSet(true, false)) {
				log.warn("Model {} không nhận temperature, từ giờ bỏ tham số này", config.model());
				return onText == null ? complete(request) : stream(request, onText);
			}
			throw new LlmException("OpenAI trả lỗi " + e.status + ": " + abbreviate(e.body), e);
		}
		catch (HttpTimeoutException e) {
			throw new LlmException("OpenAI quá hạn " + timeoutSeconds + " giây", e);
		}
		catch (IOException e) {
			throw new LlmException("Không gọi được OpenAI: " + e.getMessage(), e);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new LlmException("Lời gọi OpenAI bị ngắt", e);
		}
	}

	private String url() {
		return config.baseUrl() + "/chat/completions";
	}

	private Map<String, String> headers() {
		return Map.of("Authorization", "Bearer " + config.apiKey());
	}

	private ObjectNode body(LlmRequest request, boolean stream) {
		ObjectNode body = JsonNodeFactory.instance.objectNode();
		body.put("model", config.model());
		var messages = body.putArray("messages");
		messages.addObject().put("role", "system").put("content", request.system());
		for (LlmRequest.Message m : request.messages()) {
			messages.addObject().put("role", m.fromUser() ? "user" : "assistant").put("content", m.content());
		}
		if (request.context() != null && !request.context().isBlank()) {
			messages.addObject().put("role", "system").put("content", request.context());
		}
		body.put("max_completion_tokens", request.maxTokens());
		if (sendTemperature.get()) {
			body.put("temperature", request.temperature());
		}
		if (config.reasoningEffort() != null && !config.reasoningEffort().isBlank()) {
			body.put("reasoning_effort", config.reasoningEffort());
		}
		if (request.schema() != null) {
			ObjectNode format = body.putObject("response_format");
			format.put("type", "json_schema");
			ObjectNode jsonSchema = format.putObject("json_schema");
			jsonSchema.put("name", request.schemaName());
			jsonSchema.put("strict", true);
			jsonSchema.set("schema", request.schema());
		}
		if (stream) {
			body.put("stream", true);
		}
		return body;
	}

	/** Rút gọn thân lỗi để ghi log; che mọi chuỗi trông như khóa API (lỗi 401 hay chép lại một phần khóa). */
	static String abbreviate(String s) {
		if (s == null) {
			return "";
		}
		String safe = s.replaceAll("sk-[A-Za-z0-9_*-]{4,}", "sk-***").replaceAll("AIza[A-Za-z0-9_-]{10,}", "AIza***");
		return safe.length() > 300 ? safe.substring(0, 300) + "..." : safe;
	}
}
