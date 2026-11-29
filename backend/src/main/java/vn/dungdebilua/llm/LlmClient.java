package vn.dungdebilua.llm;

import java.util.function.Consumer;

/** Một nhà cung cấp LLM. Cài đặt: OpenAI, Gemini, bản giả để phát triển, và bản tự chuyển dự phòng. */
public interface LlmClient {

	String name();

	/** Đã có đủ khóa API và tên model để gọi hay chưa. */
	boolean isConfigured();

	/** Trả về văn bản model sinh ra. Lỗi mạng, lỗi hạn mức, quá hạn, phản hồi rỗng đều ném LlmException. */
	String complete(LlmRequest request);

	/**
	 * Như complete nhưng đưa dần văn bản đã sinh được (cả chuỗi tính tới lúc đó) cho onText. Chuyển sang nhà cung
	 * cấp dự phòng giữa chừng thì chuỗi bắt đầu lại từ đầu. Mặc định: gọi complete rồi đưa một lần.
	 */
	default String stream(LlmRequest request, Consumer<String> onText) {
		String text = complete(request);
		onText.accept(text);
		return text;
	}
}
