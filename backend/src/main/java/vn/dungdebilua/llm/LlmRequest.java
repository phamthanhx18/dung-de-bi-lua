package vn.dungdebilua.llm;

import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * @param system  phần cố định của lời nhắc (luật, vai, kịch bản): đặt đầu tiên để nhà cung cấp lưu đệm tiền tố
 * @param schema  JSON Schema của câu trả lời; null nghĩa là trả văn bản thường.
 *                Viết theo dạng strict của OpenAI (additionalProperties=false, mọi trường đều required).
 * @param context phần đổi theo lượt (bước hiện tại, tình huống lượt này, tóm tắt lượt cũ); null nếu không có.
 *                Đặt sau lịch sử trò chuyện để phần cố định và lịch sử cùng dùng lại được bộ đệm.
 */
public record LlmRequest(String system, List<Message> messages, double temperature, int maxTokens,
		String schemaName, JsonNode schema, String context) {

	public LlmRequest(String system, List<Message> messages, double temperature, int maxTokens, String schemaName,
			JsonNode schema) {
		this(system, messages, temperature, maxTokens, schemaName, schema, null);
	}

	/** Lời nhắc đầy đủ (phần cố định rồi phần đổi theo lượt), cho nhà cung cấp không đặt được phần sau lịch sử. */
	public String fullSystem() {
		return context == null || context.isBlank() ? system : system + "\n" + context;
	}

	public record Message(boolean fromUser, String content) {
	}
}
