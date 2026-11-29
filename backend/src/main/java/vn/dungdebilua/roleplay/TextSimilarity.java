package vn.dungdebilua.roleplay;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** So hai câu nói gần giống nhau tới đâu, để người gửi không nhắc lại y một câu đã nói. */
public final class TextSimilarity {

	/** Giống nhau hơn mức này (theo khoảng cách sửa chữ, sau khi chuẩn hóa) thì coi như lặp lại. */
	public static final double REPEAT_THRESHOLD = 0.8;

	private static final Pattern PUNCTUATION = Pattern.compile("[\\p{P}\\p{S}]+");
	private static final Pattern SPACES = Pattern.compile("\\s+");

	private TextSimilarity() {
	}

	/** Chữ thường, bỏ dấu câu và ký hiệu, gộp khoảng trắng. Giữ dấu tiếng Việt. */
	public static String normalize(String text) {
		String lower = text.toLowerCase(Locale.ROOT);
		return SPACES.matcher(PUNCTUATION.matcher(lower).replaceAll(" ")).replaceAll(" ").strip();
	}

	/** 1 là giống hệt, 0 là khác hẳn: 1 − khoảng cách Levenshtein / độ dài câu dài hơn. */
	public static double ratio(String a, String b) {
		String x = normalize(a);
		String y = normalize(b);
		int longest = Math.max(x.length(), y.length());
		if (longest == 0) {
			return 1;
		}
		return 1 - (double) distance(x, y) / longest;
	}

	/** Có câu nào trong replies lặp lại một câu đã nói trong said. */
	public static boolean repeats(List<String> replies, List<String> said) {
		for (String reply : replies) {
			for (String old : said) {
				if (ratio(reply, old) > REPEAT_THRESHOLD) {
					return true;
				}
			}
		}
		return false;
	}

	private static int distance(String a, String b) {
		int[] previous = new int[b.length() + 1];
		int[] current = new int[b.length() + 1];
		for (int j = 0; j <= b.length(); j++) {
			previous[j] = j;
		}
		for (int i = 1; i <= a.length(); i++) {
			current[0] = i;
			for (int j = 1; j <= b.length(); j++) {
				int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
				current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
			}
			int[] swap = previous;
			previous = current;
			current = swap;
		}
		return previous[b.length()];
	}
}
