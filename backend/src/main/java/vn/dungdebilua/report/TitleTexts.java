package vn.dungdebilua.report;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import vn.dungdebilua.scoring.Title;

/**
 * Lời cố định cho từng nhãn, đọc từ titles.json: giọng AI phải dùng, ba câu nhận xét dự phòng (khi AI lỗi hoặc
 * viết hai lần đều sai luật, mâu thuẫn) và một dòng nghiêm túc hiện dưới lời nhận xét. Thiếu nhãn nào hoặc sai số câu
 * thì ứng dụng không khởi động.
 */
@Component
public class TitleTexts {

	static final String RESOURCE = "titles.json";
	public static final int FALLBACK_COUNT = 3;

	/** Chỗ điền trong câu dự phòng: các việc bắt buộc đã bỏ lỡ, số tiền đã mất. */
	public static final String MISSED_TASKS = "[[VIEC_BO_LO]]";
	public static final String MONEY_LOST = "[[TIEN_MAT]]";

	record Entry(@JsonProperty("giong") String tone, @JsonProperty("cau_du_phong") List<String> fallbacks,
			@JsonProperty("loi_nghiem_tuc") String seriousLine) {
	}

	record File(@JsonProperty("_ghi_chu") String note, @JsonProperty("danh_hieu") Map<Title, Entry> titles) {
	}

	private final Map<Title, Entry> entries;

	public TitleTexts(TeaseRules rules) throws IOException {
		ObjectMapper mapper = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
		try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
			File file = mapper.readValue(in, File.class);
			this.entries = new EnumMap<>(file.titles());
		}
		List<String> errors = validate(rules);
		if (!errors.isEmpty()) {
			throw new IllegalStateException(RESOURCE + " không hợp lệ:\n- " + String.join("\n- ", errors));
		}
	}

	List<String> validate(TeaseRules rules) {
		List<String> errors = new ArrayList<>();
		for (Title title : Title.values()) {
			Entry entry = entries.get(title);
			if (entry == null) {
				errors.add(title + ": thiếu");
				continue;
			}
			if (entry.tone() == null || entry.tone().isBlank()) {
				errors.add(title + ": thiếu giọng");
			}
			if (entry.fallbacks() == null || entry.fallbacks().size() != FALLBACK_COUNT) {
				errors.add(title + ": cần đúng " + FALLBACK_COUNT + " câu dự phòng");
			}
			else {
				entry.fallbacks().stream().map(TitleTexts::sample).filter(line -> rules.problem(line) != null)
						.forEach(line -> errors.add(title + ": câu \"" + line + "\" " + rules.problem(line)));
			}
			if (entry.seriousLine() == null || entry.seriousLine().isBlank()) {
				errors.add(title + ": thiếu dòng nghiêm túc");
			}
		}
		return errors;
	}

	public List<String> fallbacks(Title title) {
		return entries.get(title).fallbacks();
	}

	public String tone(Title title) {
		return entries.get(title).tone();
	}

	public String seriousLine(Title title) {
		return entries.get(title).seriousLine();
	}

	/** Câu dự phòng đã điền chỗ trống. */
	public static String fill(String line, String missedTasks, String moneyLost) {
		return line.replace(MISSED_TASKS, missedTasks).replace(MONEY_LOST, moneyLost);
	}

	/** Điền một mẫu dài có thể gặp, để kiểm luật độ dài lúc khởi động. */
	private static String sample(String line) {
		return fill(line, "việc “Đóng tiền trọ cho cô Sáu”", "1.200.000 đ");
	}
}
