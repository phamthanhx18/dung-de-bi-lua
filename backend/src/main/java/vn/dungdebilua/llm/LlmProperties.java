package vn.dungdebilua.llm;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Cấu hình llm.* trong application.properties. Khóa API đến từ biến môi trường, không nằm trong git. */
@ConfigurationProperties("llm")
public record LlmProperties(String provider, Role roleplay, Role referee, int timeoutSeconds, Provider openai,
		Provider gemini) {

	public record Role(String provider, int maxTokens) {
	}

	public record Provider(String apiKey, String model, String baseUrl, String reasoningEffort) {

		public boolean isConfigured() {
			return apiKey != null && !apiKey.isBlank() && model != null && !model.isBlank();
		}
	}
}
