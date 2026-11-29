package vn.dungdebilua.llm;

import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Gọi generateContent của Gemini; khi có schema thì dùng responseMimeType JSON kèm responseSchema. Gemini chỉ có
 * một systemInstruction, nên phần đổi theo lượt nối vào cuối phần cố định (tiền tố vẫn giữ nguyên cho bộ đệm).
 */
public class GeminiClient implements LlmClient {

	private static final ObjectMapper JSON = new ObjectMapper();

	private final LlmProperties.Provider config;
	private final int timeoutSeconds;

	public GeminiClient(LlmProperties.Provider config, int timeoutSeconds) {
		this.config = config;
		this.timeoutSeconds = timeoutSeconds;
	}

	@Override
	public String name() {
		return "gemini";
	}

	@Override
	public boolean isConfigured() {
		return config.isConfigured();
	}

	@Override
	public String complete(LlmRequest request) {
		try {
			String raw = LlmHttp.post(url("generateContent", false), headers(), JSON.writeValueAsString(body(request)),
					timeoutSeconds);
			JsonNode candidate = JSON.readTree(raw).path("candidates").path(0);
			String text = candidate.path("content").path("parts").path(0).path("text").asText("");
			if (text.isBlank()) {
				throw new LlmException("Gemini trả về nội dung rỗng (finishReason="
						+ candidate.path("finishReason").asText("?") + ")");
			}
			return text;
		}
		catch (IOException | InterruptedException e) {
			throw failure(e);
		}
	}

	@Override
	public String stream(LlmRequest request, Consumer<String> onText) {
		StringBuilder text = new StringBuilder();
		try {
			LlmHttp.stream(url("streamGenerateContent", true), headers(), JSON.writeValueAsString(body(request)),
					timeoutSeconds, data -> {
						try {
							JsonNode parts = JSON.readTree(data).path("candidates").path(0).path("content").path("parts");
							parts.forEach(part -> text.append(part.path("text").asText("")));
							onText.accept(text.toString());
						}
						catch (IOException ignored) {
							// Đoạn không đọc được: bỏ qua, đoạn sau vẫn nối tiếp.
						}
					});
		}
		catch (IOException | InterruptedException e) {
			throw failure(e);
		}
		if (text.isEmpty()) {
			throw new LlmException("Gemini trả về nội dung rỗng");
		}
		return text.toString();
	}

	private LlmException failure(Exception e) {
		if (e instanceof InterruptedException) {
			Thread.currentThread().interrupt();
			return new LlmException("Lời gọi Gemini bị ngắt", e);
		}
		if (e instanceof LlmHttp.StatusException status) {
			return new LlmException("Gemini trả lỗi " + status.status + ": " + OpenAiClient.abbreviate(status.body), e);
		}
		if (e instanceof HttpTimeoutException) {
			return new LlmException("Gemini quá hạn " + timeoutSeconds + " giây", e);
		}
		return new LlmException("Không gọi được Gemini: " + e.getMessage(), e);
	}

	private String url(String method, boolean sse) {
		return config.baseUrl() + "/models/" + URLEncoder.encode(config.model(), StandardCharsets.UTF_8) + ":" + method
				+ (sse ? "?alt=sse" : "");
	}

	private Map<String, String> headers() {
		return Map.of("x-goog-api-key", config.apiKey());
	}

	private ObjectNode body(LlmRequest request) {
		ObjectNode body = JsonNodeFactory.instance.objectNode();
		body.putObject("systemInstruction").putArray("parts").addObject().put("text", request.fullSystem());
		var contents = body.putArray("contents");
		List<LlmRequest.Message> messages = new ArrayList<>(request.messages());
		if (messages.isEmpty() || !messages.get(0).fromUser()) {
			// Gemini đòi lượt đầu tiên là của người dùng.
			messages.add(0, new LlmRequest.Message(true, "(bắt đầu cuộc trò chuyện)"));
		}
		for (LlmRequest.Message m : messages) {
			contents.addObject().put("role", m.fromUser() ? "user" : "model").putArray("parts").addObject()
					.put("text", m.content());
		}
		ObjectNode generation = body.putObject("generationConfig");
		generation.put("temperature", request.temperature());
		generation.put("maxOutputTokens", request.maxTokens());
		if (request.schema() != null) {
			generation.put("responseMimeType", "application/json");
			generation.set("responseSchema", stripUnsupported(request.schema().deepCopy()));
		}
		return body;
	}

	/** responseSchema của Gemini là tập con của OpenAPI, không nhận additionalProperties. */
	private static JsonNode stripUnsupported(JsonNode node) {
		if (node instanceof ObjectNode object) {
			object.remove("additionalProperties");
		}
		node.forEach(GeminiClient::stripUnsupported);
		return node;
	}
}
