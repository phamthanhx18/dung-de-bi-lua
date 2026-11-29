package vn.dungdebilua.report;

import java.util.List;
import java.util.Random;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import vn.dungdebilua.llm.LlmClient;
import vn.dungdebilua.llm.LlmException;
import vn.dungdebilua.llm.LlmRequest;
import vn.dungdebilua.scoring.Title;

/**
 * Lời nhận xét chính dưới con dấu: AI viết riêng cho ván theo nhãn và các sự kiện đã thật sự xảy ra, giọng càng
 * nghiêm khi nhãn càng thấp (titles.json). Mỗi lần viết qua hai lớp kiểm: luật chữ (TeaseRules: độ dài, từ xúc phạm,
 * tên tổ chức có thật) rồi AI trọng tài đối chiếu với danh sách sự kiện. Sai thì viết lại một lần; lần hai vẫn sai
 * (hoặc AI lỗi) thì lấy một trong ba câu dự phòng của nhãn.
 */
@Component
public class TeaseWriter {

	private static final Logger log = LoggerFactory.getLogger(TeaseWriter.class);
	private static final double TEMPERATURE = 0.8;
	private static final double CHECK_TEMPERATURE = 0.0;
	private static final int ATTEMPTS = 2;
	/** Tên lời đáp của bước đối chiếu; FakeLlmClient nhận ra tên này. */
	public static final String CHECK_SCHEMA = "kiem_tra_nhan_xet";
	/** Cụm có trong lời nhắc viết; FakeLlmClient nhận ra cụm này. */
	public static final String WRITE_MARKER = "lời nhận xét chính";

	/**
	 * @param events      những việc người chơi đã làm hôm nay (đã biết ai thật ai lừa), kèm việc bắt buộc và hậu quả
	 * @param scams       số kẻ lừa người chơi đã gặp; 0 thì lời nhận xét không được nhắc tới vụ lừa nào
	 * @param missedTasks các việc bắt buộc đã bỏ lỡ (để điền câu dự phòng)
	 * @param moneyLost   số tiền đã mất, đã định dạng; null nếu không mất
	 */
	public record Input(Title title, List<String> events, int scams, List<String> missedTasks, String moneyLost) {
	}

	/** Câu nhắc tới một vụ lừa; dùng để chặn câu bịa chuyện khi hôm nay không có ai lừa. */
	static final java.util.regex.Pattern MENTIONS_SCAM = java.util.regex.Pattern
			.compile("kẻ lừa|cú lừa|bị lừa|vụ lừa|lừa đảo|kẻ gian|kịch bản lừa|bẫy", java.util.regex.Pattern.CASE_INSENSITIVE);

	private static final ObjectMapper JSON = new ObjectMapper();

	private final LlmClient llm;
	private final TeaseRules rules;
	private final TitleTexts texts;
	private final int maxTokens;

	public TeaseWriter(LlmClient llm, TeaseRules rules, TitleTexts texts) {
		this(llm, rules, texts, 200);
	}

	/** @param maxTokens llm.tease.max-tokens */
	@org.springframework.beans.factory.annotation.Autowired
	public TeaseWriter(@Qualifier("refereeLlm") LlmClient llm, TeaseRules rules, TitleTexts texts,
			@org.springframework.beans.factory.annotation.Value("${llm.tease.max-tokens:200}") int maxTokens) {
		this.maxTokens = maxTokens;
		this.llm = llm;
		this.rules = rules;
		this.texts = texts;
	}

	public String write(Input input, Random random) {
		String facts = "Những gì đã xảy ra hôm nay:\n- " + String.join("\n- ", input.events());
		LlmRequest request = new LlmRequest(system(input), List.of(new LlmRequest.Message(true, facts)), TEMPERATURE,
				maxTokens, null, null);
		for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
			try {
				String line = clean(llm.complete(request));
				String problem = rules.problem(line);
				if (problem == null && input.scams() == 0 && MENTIONS_SCAM.matcher(line).find()) {
					problem = "nhắc tới vụ lừa trong khi hôm nay không có ai lừa";
				}
				if (problem == null) {
					problem = contradiction(facts, line);
				}
				if (problem == null) {
					return line;
				}
				log.warn("Lời nhận xét AI viết bị loại ({}): {}", problem, line);
			}
			catch (LlmException e) {
				log.warn("Không viết được lời nhận xét, dùng câu dự phòng: {}", e.getMessage());
				break;
			}
		}
		return fallback(input, random);
	}

	/** null nếu lời nhận xét khớp sự kiện; không thì lý do. AI đối chiếu lỗi thì coi là chưa kiểm được. */
	private String contradiction(String facts, String line) throws LlmException {
		String system = "Bạn là người đối chiếu. Cho một danh sách sự kiện có thật và một lời nhận xét. Lời nhận xét "
				+ "MÂU THUẪN nếu nó nói một việc không có trong danh sách hoặc ngược với danh sách (ví dụ khen kiểm "
				+ "chứng khi không có kiểm chứng nào, nói mất tiền khi không mất, nói đã chặn khi không chặn), hoặc chê "
				+ "bai con người thay vì hành động. Lời khuyên cho lần sau không tính là mâu thuẫn. Trả về JSON "
				+ "{\"mau_thuan\": true|false, \"ly_do\": \"...\"}.";
		LlmRequest request = new LlmRequest(system,
				List.of(new LlmRequest.Message(true, facts + "\n\nLời nhận xét: " + line)), CHECK_TEMPERATURE, 200,
				CHECK_SCHEMA, checkSchema());
		try {
			JsonNode node = JSON.readTree(llm.complete(request));
			if (!node.path("mau_thuan").isBoolean()) {
				return "đối chiếu trả sai định dạng";
			}
			return node.get("mau_thuan").asBoolean() ? "mâu thuẫn với sự kiện: " + node.path("ly_do").asText("") : null;
		}
		catch (com.fasterxml.jackson.core.JsonProcessingException e) {
			return "đối chiếu trả sai định dạng";
		}
	}

	private static JsonNode checkSchema() {
		ObjectNode schema = JSON.createObjectNode();
		schema.put("type", "object");
		ObjectNode properties = schema.putObject("properties");
		properties.putObject("mau_thuan").put("type", "boolean");
		properties.putObject("ly_do").put("type", "string");
		schema.putArray("required").add("mau_thuan").add("ly_do");
		schema.put("additionalProperties", false);
		return schema;
	}

	private String fallback(Input input, Random random) {
		List<String> fallbacks = texts.fallbacks(input.title());
		if (input.scams() == 0) {
			List<String> honest = fallbacks.stream().filter(f -> !MENTIONS_SCAM.matcher(f).find()).toList();
			fallbacks = honest.isEmpty() ? fallbacks : honest;
		}
		String missed = input.missedTasks().isEmpty() ? "việc trong ngày"
				: "việc " + String.join(", ", input.missedTasks().stream().map(t -> "“" + t + "”").toList());
		String lost = input.moneyLost() == null ? "thông tin của bạn" : input.moneyLost();
		return TitleTexts.fill(fallbacks.get(random.nextInt(fallbacks.size())), missed, lost);
	}

	private String system(Input input) {
		Title title = input.title();
		return "Bạn viết " + WRITE_MARKER + " (MỘT câu, tiếng Việt) cho người chơi vừa kết thúc một ngày trong trò chơi "
				+ "luyện nhận biết lừa đảo. Nhãn của họ hôm nay: " + title.label() + ".\n"
				+ "Giọng: " + texts.tone(title) + "\n"
				+ (input.scams() == 0
						? "Hôm nay KHÔNG có kẻ lừa nào: mọi người nhắn tin đều là người thật. Tuyệt đối không nhắc tới kẻ lừa, "
								+ "cú lừa hay vụ lừa nào.\n"
						: "Hôm nay người chơi gặp " + input.scams()
								+ " kẻ lừa; chỉ những người ghi (kẻ lừa) trong danh sách mới là kẻ lừa.\n")
				+ "LUẬT:\n"
				+ "- Tối đa " + rules.maxWords() + " từ, một câu, một dòng, không ngoặc kép, không emoji.\n"
				+ "- Chỉ nói điều có trong danh sách sự kiện người dùng gửi. Không bịa, không nói ngược danh sách.\n"
				+ "- Phê bình HÀNH ĐỘNG, không chê bai con người. Không dùng từ xúc phạm, không chửi thề.\n"
				+ "- Không nhắc ngoại hình, giới tính, vùng miền, hoàn cảnh gia đình hay tiền bạc riêng của người chơi.\n"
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
