package vn.dungdebilua.game;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;

import vn.dungdebilua.scenario.ScenarioValidator;

/** Điền chỗ trống {MA}, {MA.so}, {MA.chu}, {MA.ngan_hang} bằng giá trị trong một FactView. */
public final class TemplateFiller {

	/** Chữ thay cho dữ kiện không tồn tại trong ván này. */
	public static final String ABSENT_TEXT = "(không có)";

	private TemplateFiller() {
	}

	/**
	 * Dữ kiện bị giấu khỏi view thì ném lỗi thay vì điền bừa:
	 * thà hỏng sớm còn hơn để lọt sự thật cho kẻ lừa hoặc để sót chỗ trống ra màn hình.
	 */
	public static String fill(String text, FactView view) {
		Matcher m = ScenarioValidator.PLACEHOLDER.matcher(text);
		StringBuilder out = new StringBuilder();
		while (m.find()) {
			String code = m.group(1);
			String replacement;
			if (view.absent().contains(code)) {
				replacement = ABSENT_TEXT;
			}
			else {
				FactValue value = view.values().get(code);
				if (value == null) {
					throw new IllegalStateException("Chỗ trống " + m.group() + " nằm ngoài tầm nhìn");
				}
				replacement = m.group(2) == null ? value.display() : attribute(value, m.group(2), m.group());
			}
			m.appendReplacement(out, Matcher.quoteReplacement(replacement));
		}
		m.appendTail(out);
		return out.toString();
	}

	/** Mã các dữ kiện mà văn bản nhắc tới. */
	public static Set<String> references(String text) {
		Set<String> codes = new LinkedHashSet<>();
		Matcher m = ScenarioValidator.PLACEHOLDER.matcher(text);
		while (m.find()) {
			codes.add(m.group(1));
		}
		return codes;
	}

	private static String attribute(FactValue value, String name, String placeholder) {
		if (value instanceof FactValue.Account account) {
			switch (name) {
				case "so":
					return account.number();
				case "chu":
					return account.holder();
				case "ngan_hang":
					return account.bank();
				default:
			}
		}
		throw new IllegalStateException("Thuộc tính không hợp lệ trong chỗ trống " + placeholder);
	}
}
