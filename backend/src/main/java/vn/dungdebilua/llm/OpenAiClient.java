package vn.dungdebilua.llm;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Gọi Chat Completions của OpenAI; khi có schema thì bật structured output (response_format json_schema, strict). */
public class OpenAiClient implements LlmClient {

	private static final Logger log = LoggerFactory.getLogger(OpenAiClient.class);

	private final LlmProperties.Provider config;
	private final RestClient http;
	/** Một số model suy luận không nhận temperature; gặp lỗi đó thì thôi gửi tham số này. */
	private final AtomicBoolean sendTemperature = new AtomicBoolean(true);

	public OpenAiClient(LlmProperties.Provider config, int timeoutSeconds) {
		this.config = config;
		this.http = createHttp(config.baseUrl(), timeoutSeconds);
	}

	static RestClient createHttp(String baseUrl, int timeoutSeconds) {
		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(Duration.ofSeconds(Math.min(10, timeoutSeconds)));
		factory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));
		return RestClient.builder().requestFactory(factory).baseUrl(baseUrl).build();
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
		try {
			return call(request);
		}
		catch (RestClientResponseException e) {
			String body = e.getResponseBodyAsString();
			if (e.getStatusCode().value() == 400 && body.contains("temperature")
					&& sendTemperature.compareAndSet(true, false)) {
				log.warn("Model {} không nhận temperature, từ giờ bỏ tham số này", config.model());
				return complete(request);
			}
			throw new LlmException("OpenAI trả lỗi " + e.getStatusCode().value() + ": " + abbreviate(body), e);
		}
		catch (RestClientException e) {
			throw new LlmException("Không gọi được OpenAI: " + e.getMessage(), e);
		}
	}

	private String call(LlmRequest request) {
		ObjectNode body = JsonNodeFactory.instance.objectNode();
		body.put("model", config.model());
		var messages = body.putArray("messages");
		messages.addObject().put("role", "system").put("content", request.system());
		for (LlmRequest.Message m : request.messages()) {
			messages.addObject().put("role", m.fromUser() ? "user" : "assistant").put("content", m.content());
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
		JsonNode response = http.post().uri("/chat/completions")
				.header("Authorization", "Bearer " + config.apiKey()).contentType(MediaType.APPLICATION_JSON)
				.body(body).retrieve().body(JsonNode.class);
		JsonNode choice = response == null ? JsonNodeFactory.instance.missingNode() : response.path("choices").path(0);
		String content = choice.path("message").path("content").asText("");
		if (content.isBlank()) {
			throw new LlmException(
					"OpenAI trả về nội dung rỗng (finish_reason=" + choice.path("finish_reason").asText("?") + ")");
		}
		return content;
	}

	static String abbreviate(String s) {
		return s == null ? "" : s.length() > 300 ? s.substring(0, 300) + "..." : s;
	}
}
