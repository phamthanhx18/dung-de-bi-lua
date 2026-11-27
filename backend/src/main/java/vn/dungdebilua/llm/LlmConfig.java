package vn.dungdebilua.llm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(LlmProperties.class)
public class LlmConfig {

	private static final Logger log = LoggerFactory.getLogger(LlmConfig.class);

	/** AI đóng vai người gửi. */
	@Bean
	LlmClient roleplayLlm(LlmProperties properties) {
		return create("roleplay", properties.roleplay().provider(), properties);
	}

	/** AI trọng tài. */
	@Bean
	LlmClient refereeLlm(LlmProperties properties) {
		return create("referee", properties.referee().provider(), properties);
	}

	private static LlmClient create(String role, String roleProvider, LlmProperties properties) {
		String provider = (roleProvider == null || roleProvider.isBlank() ? properties.provider() : roleProvider)
				.trim().toLowerCase();
		LlmClient openai = new OpenAiClient(properties.openai(), properties.timeoutSeconds());
		LlmClient gemini = new GeminiClient(properties.gemini(), properties.timeoutSeconds());
		LlmClient client = switch (provider) {
			case "fake" -> new FakeLlmClient();
			case "openai" -> new FallbackLlmClient(openai, gemini);
			case "gemini" -> new FallbackLlmClient(gemini, openai);
			default -> throw new IllegalStateException("Nhà cung cấp LLM không hợp lệ cho vai " + role + ": "
					+ provider + " (openai | gemini | fake)");
		};
		if (client.isConfigured()) {
			log.info("LLM cho vai {}: {}", role, client.name());
		}
		else {
			log.warn("LLM cho vai {} ({}) chưa có khóa API hoặc model; mọi lượt nhắn tin sẽ lỗi cho tới khi cấu hình",
					role, client.name());
		}
		return client;
	}
}
