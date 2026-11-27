package vn.dungdebilua.leaderboard;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import vn.dungdebilua.api.ApiException;

/**
 * Kiểm tra biệt danh người chơi: độ dài, ký tự (chữ có dấu, số, dấu cách), và danh sách từ cấm trong
 * game.nickname.banned. Không cần tài khoản; biệt danh chỉ dùng cho biên bản và bảng xếp hạng.
 */
@Component
public class NicknamePolicy {

	/** Từ cấm ngắn dễ trùng một phần tên bình thường ("lon" trong "Long"), nên chỉ so nguyên từ. */
	private static final int SUBSTRING_MIN_LENGTH = 4;

	private final int minLength;
	private final int maxLength;
	private final List<String> banned;

	public NicknamePolicy(@Value("${game.nickname.min-length}") int minLength,
			@Value("${game.nickname.max-length}") int maxLength, @Value("${game.nickname.banned}") String banned) {
		this.minLength = minLength;
		this.maxLength = maxLength;
		this.banned = Arrays.stream(banned.split(",")).map(NicknamePolicy::fold).filter(w -> !w.isBlank()).toList();
	}

	/** Biệt danh đã chuẩn hóa (bỏ khoảng trắng thừa), hoặc ném lỗi 400 BAD_NICKNAME kèm lời giải thích. */
	public String validate(String raw) {
		String nickname = raw == null ? "" : raw.strip().replaceAll("\\s+", " ");
		nickname = Normalizer.normalize(nickname, Normalizer.Form.NFC);
		int length = nickname.codePointCount(0, nickname.length());
		if (length < minLength || length > maxLength) {
			throw bad("Biệt danh phải dài từ " + minLength + " đến " + maxLength + " ký tự.");
		}
		boolean allowed = nickname.codePoints().allMatch(c -> Character.isLetter(c) || Character.isDigit(c) || c == ' ');
		if (!allowed) {
			throw bad("Biệt danh chỉ được có chữ cái (có dấu hoặc không), chữ số và dấu cách.");
		}
		if (containsBanned(nickname)) {
			throw bad("Biệt danh này không phù hợp. Bạn chọn tên khác nhé.");
		}
		return nickname;
	}

	boolean containsBanned(String nickname) {
		String folded = fold(nickname);
		String spaced = " " + folded + " ";
		String compact = folded.replace(" ", "");
		for (String word : banned) {
			if (spaced.contains(" " + word + " ")) {
				return true;
			}
			if (word.replace(" ", "").length() >= SUBSTRING_MIN_LENGTH && compact.contains(word.replace(" ", ""))) {
				return true;
			}
		}
		return false;
	}

	/** Chữ thường, bỏ dấu, đ thành d: "Đỗ Mạnh" thành "do manh". */
	static String fold(String text) {
		String lower = text.strip().toLowerCase(Locale.ROOT).replace('đ', 'd');
		return Normalizer.normalize(lower, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("\\s+", " ");
	}

	private static ApiException bad(String message) {
		return new ApiException(HttpStatus.BAD_REQUEST, "BAD_NICKNAME", message);
	}
}
