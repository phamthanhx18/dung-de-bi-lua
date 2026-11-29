package vn.dungdebilua.roleplay;

import java.util.ArrayList;
import java.util.List;

/**
 * Đọc mảng "reply" trong một đoạn JSON có thể chưa viết xong ({"reply": ["câu 1", "câu 2 đang vi…). Dùng để hiện chữ
 * dần trong lúc AI stream, và để cứu lời đáp bị cắt giữa chừng vì chạm giới hạn token.
 *
 * @param complete các chuỗi đã đóng ngoặc kép
 * @param partial  chuỗi đang viết dở (null nếu không có)
 * @param found    có thấy khóa "reply" không
 */
record PartialReply(List<String> complete, String partial, boolean found) {

	static PartialReply of(String raw) {
		List<String> complete = new ArrayList<>();
		if (raw == null) {
			return new PartialReply(complete, null, false);
		}
		int key = raw.indexOf("\"reply\"");
		if (key < 0) {
			return new PartialReply(complete, null, false);
		}
		int i = raw.indexOf(':', key + 7);
		if (i < 0) {
			return new PartialReply(complete, null, true);
		}
		i++;
		while (i < raw.length() && Character.isWhitespace(raw.charAt(i))) {
			i++;
		}
		if (i >= raw.length()) {
			return new PartialReply(complete, null, true);
		}
		boolean array = raw.charAt(i) == '[';
		if (array) {
			i++;
		}
		while (i < raw.length()) {
			char c = raw.charAt(i);
			if (c == ']' || (!array && c != '"' && !Character.isWhitespace(c))) {
				break;
			}
			if (c != '"') {
				i++;
				continue;
			}
			StringBuilder text = new StringBuilder();
			int j = i + 1;
			boolean closed = false;
			while (j < raw.length()) {
				char d = raw.charAt(j);
				if (d == '"') {
					closed = true;
					break;
				}
				if (d == '\\') {
					if (j + 1 >= raw.length()) {
						break;
					}
					char e = raw.charAt(j + 1);
					if (e == 'u') {
						if (j + 6 > raw.length()) {
							break;
						}
						try {
							text.append((char) Integer.parseInt(raw.substring(j + 2, j + 6), 16));
						}
						catch (NumberFormatException ex) {
							// Mã \\u hỏng: bỏ qua.
						}
						j += 6;
						continue;
					}
					text.append(switch (e) {
						case 'n' -> '\n';
						case 't' -> ' ';
						case 'r' -> ' ';
						default -> e;
					});
					j += 2;
					continue;
				}
				text.append(d);
				j++;
			}
			if (!closed) {
				return new PartialReply(complete, text.toString(), true);
			}
			complete.add(text.toString());
			if (!array) {
				break;
			}
			i = j + 1;
		}
		return new PartialReply(complete, null, true);
	}

	/** Mọi bong bóng tính tới lúc này, kể cả bong bóng đang viết dở. */
	List<String> all() {
		List<String> all = new ArrayList<>(complete);
		if (partial != null && !partial.isBlank()) {
			all.add(partial);
		}
		return all;
	}
}
