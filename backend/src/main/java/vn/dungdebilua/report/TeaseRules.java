package vn.dungdebilua.report;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Luật cho câu trêu dưới con dấu: tối đa game.tease.max-words từ, một dòng, không từ xúc phạm
 * (game.tease.banned-words, so nguyên từ, giữ dấu), không tên tổ chức có thật (game.tease.banned-names, so sau khi bỏ
 * dấu). Dùng cho cả câu AI viết lẫn câu dự phòng trong titles.json.
 */
@Component
public class TeaseRules {

	private final int maxWords;
	private final List<Pattern> bannedWords;
	private final List<String> bannedNames;

	public TeaseRules(@Value("${game.tease.max-words}") int maxWords,
			@Value("${game.tease.banned-words}") String bannedWords,
			@Value("${game.tease.banned-names}") String bannedNames) {
		this.maxWords = maxWords;
		this.bannedWords = split(bannedWords).stream()
				.map(w -> Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(w.toLowerCase(Locale.ROOT))
						+ "(?![\\p{L}\\p{N}])"))
				.toList();
		this.bannedNames = split(bannedNames).stream().map(TeaseRules::fold).toList();
	}

	/** Lý do câu này không dùng được; null nếu ổn. */
	public String problem(String line) {
		if (line == null || line.isBlank()) {
			return "rỗng";
		}
		if (line.contains("\n")) {
			return "nhiều dòng";
		}
		if (words(line) > maxWords) {
			return "dài quá " + maxWords + " từ";
		}
		String lower = line.toLowerCase(Locale.ROOT);
		if (bannedWords.stream().anyMatch(p -> p.matcher(lower).find())) {
			return "có từ xúc phạm";
		}
		String folded = " " + fold(line) + " ";
		if (bannedNames.stream().anyMatch(name -> folded.contains(" " + name + " "))) {
			return "nhắc tên tổ chức có thật";
		}
		return null;
	}

	public int maxWords() {
		return maxWords;
	}

	static int words(String line) {
		String trimmed = line.strip();
		return trimmed.isEmpty() ? 0 : trimmed.split("\\s+").length;
	}

	/** Chữ thường, bỏ dấu, chỉ giữ chữ và số cách nhau một dấu cách. */
	static String fold(String text) {
		String lower = text.toLowerCase(Locale.ROOT).replace('đ', 'd');
		return Normalizer.normalize(lower, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
				.replaceAll("[^a-z0-9]+", " ").strip();
	}

	private static List<String> split(String list) {
		return Arrays.stream(list.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
	}
}
