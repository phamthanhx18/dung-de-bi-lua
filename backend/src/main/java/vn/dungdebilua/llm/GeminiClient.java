package vn.dungdebilua.llm;

import java.util.ArrayList;
import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Gọi generateContent của Gemini; khi có schema thì dùng responseMimeType JSON kèm responseSchema. */
public class GeminiClient implements LlmClient {

	private final LlmProperties.Provider config;
	private final RestClient http;

	public GeminiClient(LlmProperties.Provider config, int timeoutSeconds) {
		this.config = config;
		this.http = OpenAiClient.createHttp(config.baseUrl(), timeoutSeconds);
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
		ObjectNode body = JsonNodeFactory.instance.objectNode();
		body.putObject("systemInstruction").putArray("parts").addObject().put("text", request.system());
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
		try {
			JsonNode response = http.post().uri("/models/{model}:generateContent", config.model())
					.header("x-goog-api-key", config.apiKey()).contentType(MediaType.APPLICATION_JSON).body(body)
					.retrieve().body(JsonNode.class);
			JsonNode candidate = response == null ? JsonNodeFactory.instance.missingNode()
					: response.path("candidates").path(0);
			String text = candidate.path("content").path("parts").path(0).path("text").asText("");
			if (text.isBlank()) {
				throw new LlmException("Gemini trả về nội dung rỗng (finishReason="
						+ candidate.path("finishReason").asText("?") + ")");
			}
			return text;
		}
		catch (RestClientResponseException e) {
			throw new LlmException("Gemini trả lỗi " + e.getStatusCode().value() + ": "
					+ OpenAiClient.abbreviate(e.getResponseBodyAsString()), e);
		}
		catch (RestClientException e) {
			throw new LlmException("Không gọi được Gemini: " + e.getMessage(), e);
		}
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
