package vn.dungdebilua.llm;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Thân lỗi của nhà cung cấp đi vào log, nên mọi chuỗi trông như khóa API đều bị che. */
class LlmSecretsTest {

	@Test
	void errorBodiesNeverCarryApiKeys() {
		String body = "{\"error\":{\"message\":\"Incorrect API key provided: sk-proj-abc123****wxyz. You can find...\"}}";
		assertThat(OpenAiClient.abbreviate(body)).doesNotContain("abc123").contains("sk-***");
		assertThat(OpenAiClient.abbreviate("key AIzaSyA1234567890abcdefXYZ invalid")).doesNotContain("1234567890")
				.contains("AIza***");
	}

	@Test
	void fallsBackToTheOtherProviderWhenTheFirstTimesOut() {
		LlmClient slow = new Scripted("openai", true);
		LlmClient backup = new Scripted("gemini", false);
		assertThat(new FallbackLlmClient(slow, backup).stream(new LlmRequest("s", java.util.List.of(), 0, 10, null, null),
				text -> {
				})).isEqualTo("gemini");
	}

	private record Scripted(String name, boolean fails) implements LlmClient {

		@Override
		public boolean isConfigured() {
			return true;
		}

		@Override
		public String complete(LlmRequest request) {
			if (fails) {
				throw new LlmException("OpenAI quá hạn 8 giây");
			}
			return name;
		}
	}
}
