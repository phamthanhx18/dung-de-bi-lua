package vn.dungdebilua.llm;

import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * @param schema JSON Schema của câu trả lời; null nghĩa là trả văn bản thường.
 *               Viết theo dạng strict của OpenAI (additionalProperties=false, mọi trường đều required).
 */
public record LlmRequest(String system, List<Message> messages, double temperature, int maxTokens,
		String schemaName, JsonNode schema) {

	public record Message(boolean fromUser, String content) {
	}
}
