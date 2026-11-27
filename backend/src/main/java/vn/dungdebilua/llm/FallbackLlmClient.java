package vn.dungdebilua.llm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Gọi nhà cung cấp chính; nếu lỗi hoặc quá hạn mức thì chuyển sang nhà cung cấp dự phòng và ghi log. */
public class FallbackLlmClient implements LlmClient {

	private static final Logger log = LoggerFactory.getLogger(FallbackLlmClient.class);

	private final LlmClient primary;
	private final LlmClient secondary;

	public FallbackLlmClient(LlmClient primary, LlmClient secondary) {
		this.primary = primary;
		this.secondary = secondary;
	}

	@Override
	public String name() {
		return primary.name() + " (dự phòng: " + secondary.name() + ")";
	}

	@Override
	public boolean isConfigured() {
		return primary.isConfigured() || secondary.isConfigured();
	}

	@Override
	public String complete(LlmRequest request) {
		if (primary.isConfigured()) {
			try {
				return primary.complete(request);
			}
			catch (LlmException e) {
				if (!secondary.isConfigured()) {
					log.warn("LLM {} lỗi và không có nhà cung cấp dự phòng: {}", primary.name(), e.getMessage());
					throw e;
				}
				log.warn("LLM {} lỗi, chuyển sang {}: {}", primary.name(), secondary.name(), e.getMessage());
			}
		}
		else if (!secondary.isConfigured()) {
			throw new LlmException(
					"Chưa cấu hình khóa API hoặc model cho " + primary.name() + " lẫn " + secondary.name());
		}
		else {
			log.warn("LLM {} chưa cấu hình, dùng {}", primary.name(), secondary.name());
		}
		return secondary.complete(request);
	}
}
