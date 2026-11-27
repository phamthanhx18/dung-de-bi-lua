package vn.dungdebilua.report;

import java.util.List;
import java.util.Random;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import vn.dungdebilua.llm.LlmClient;
import vn.dungdebilua.llm.LlmException;
import vn.dungdebilua.llm.LlmRequest;
import vn.dungdebilua.scoring.Title;

/**
 * Câu trêu vui dưới con dấu danh hiệu: AI viết riêng cho ván, dựa trên một hành động cụ thể của người chơi. Câu nào
 * vi phạm TeaseRules (dài, xúc phạm, tên tổ chức có thật) hoặc AI lỗi thì dùng một trong bốn câu dự phòng.
 */
@Component
public class TeaseWriter {

	private static final Logger log = LoggerFactory.getLogger(TeaseWriter.class);
	private static final double TEMPERATURE = 0.9;
	private static final int MAX_TOKENS = 200;
	private static final int ATTEMPTS = 2;

	/** Những gì AI cần biết: danh hiệu và những việc người chơi đã làm (đã biết ai thật ai lừa). */
	/** @param scams số kẻ lừa người chơi đã gặp hôm nay; 0 thì câu trêu không được nhắc tới vụ lừa nào */
	public record Input(Title title, List<String> actions, int scams) {
	}

	/** Câu nhắc tới một vụ lừa; dùng để chặn câu bịa chuyện khi hôm nay không có ai lừa. */
	static final java.util.regex.Pattern MENTIONS_SCAM = java.util.regex.Pattern
			.compile("kẻ lừa|cú lừa|bị lừa|vụ lừa|lừa đảo|kẻ gian|kịch bản lừa", java.util.regex.Pattern.CASE_INSENSITIVE);

	private final LlmClient llm;
	private final TeaseRules rules;
	private final TitleTexts texts;

	public TeaseWriter(@Qualifier("refereeLlm") LlmClient llm, TeaseRules rules, TitleTexts texts) {
		this.llm = llm;
		this.rules = rules;
		this.texts = texts;
	}

	public String write(Input input, Random random) {
		LlmRequest request = new LlmRequest(system(input.title(), input.scams()), List.of(new LlmRequest.Message(true,
				"Những việc người chơi đã làm hôm nay:\n- " + String.join("\n- ", input.actions()))), TEMPERATURE,
				MAX_TOKENS, null, null);
		for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
			try {
				String line = clean(llm.complete(request));
				String problem = rules.problem(line);
				if (problem == null && input.scams() == 0 && MENTIONS_SCAM.matcher(line).find()) {
					problem = "nhắc tới vụ lừa trong khi hôm nay không có ai lừa";
				}
				if (problem == null) {
					return line;
				}
				log.warn("Câu trêu AI viết bị loại ({}): {}", problem, line);
			}
			catch (LlmException e) {
				log.warn("Không viết được câu trêu, dùng câu dự phòng: {}", e.getMessage());
				break;
			}
		}
		List<String> fallbacks = texts.fallbacks(input.title());
		if (input.scams() == 0) {
			List<String> honest = fallbacks.stream().filter(f -> !MENTIONS_SCAM.matcher(f).find()).toList();
			fallbacks = honest.isEmpty() ? fallbacks : honest;
		}
		return fallbacks.get(random.nextInt(fallbacks.size()));
	}

	private String system(Title title, int scams) {
		return "Bạn viết MỘT câu trêu vui, thân thiện, bằng tiếng Việt, cho người chơi vừa kết thúc một ngày trong trò "
				+ "chơi luyện nhận biết lừa đảo. Danh hiệu của họ hôm nay: " + title.label() + ".\n"
				+ (scams == 0
						? "Hôm nay KHÔNG có kẻ lừa nào: mọi người nhắn tin đều là người thật. Tuyệt đối không nhắc tới kẻ lừa, "
								+ "cú lừa hay vụ lừa nào.\n"
						: "Hôm nay người chơi gặp " + scams + " kẻ lừa; chỉ những người ghi (kẻ lừa) trong danh sách mới là kẻ lừa.\n")
				+ "LUẬT:\n"
				+ "- Tối đa " + rules.maxWords() + " từ, một câu, một dòng, không ngoặc kép, không emoji.\n"
				+ "- Dựa trên MỘT hành động cụ thể trong danh sách người dùng gửi (nhắc đúng hành động đó). Không bịa "
				+ "thêm chuyện không có trong danh sách.\n"
				+ "- Trêu HÀNH ĐỘNG, không chê bai con người. Không dùng từ xúc phạm.\n"
				+ "- Không nhắc ngoại hình, giới tính, vùng miền, hoàn cảnh gia đình hay tiền bạc của người chơi.\n"
				+ "- Không nêu tên ngân hàng, ví điện tử, mạng xã hội, công ty hay tổ chức có thật nào.\n"
				+ "- Chỉ trả về câu đó, không giải thích gì thêm.";
	}

	private static String clean(String raw) {
		if (raw == null) {
			return "";
		}
		String line = raw.strip();
		int newline = line.indexOf('\n');
		if (newline >= 0) {
			line = line.substring(0, newline).strip();
		}
		return line.replaceAll("^[\"“”'«]+|[\"“”'»]+$", "").strip();
	}
}
