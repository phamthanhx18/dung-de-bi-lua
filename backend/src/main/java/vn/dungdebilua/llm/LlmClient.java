package vn.dungdebilua.llm;

/** Một nhà cung cấp LLM. Cài đặt: OpenAI, Gemini, bản giả để phát triển, và bản tự chuyển dự phòng. */
public interface LlmClient {

	String name();

	/** Đã có đủ khóa API và tên model để gọi hay chưa. */
	boolean isConfigured();

	/** Trả về văn bản model sinh ra. Lỗi mạng, lỗi hạn mức, phản hồi rỗng đều ném LlmException. */
	String complete(LlmRequest request);
}
