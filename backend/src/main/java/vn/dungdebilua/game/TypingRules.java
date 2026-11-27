package vn.dungdebilua.game;

import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Nhịp hiện tin nhắn của người gửi, đặt ở game.typing.* trong application.properties.
 * Mỗi bong bóng chờ (baseMs + perCharMs × số ký tự) × hệ số nhịp gõ, kẹp trong [minMs, maxMs], có dấu "đang nhập".
 * Giao diện dùng đúng các con số này để diễn; backend dùng chúng để giữ đồng hồ đứng trong lúc diễn.
 *
 * @param pace         hệ số theo nhịp gõ của người gửi (CHAM, VUA, NHANH)
 * @param reducedGapMs khoảng cách giữa các bong bóng khi người chơi bật giảm chuyển động (không có "đang nhập")
 */
@ConfigurationProperties("game.typing")
public record TypingRules(int baseMs, int perCharMs, int minMs, int maxMs, int reducedGapMs,
		Map<String, Double> pace) {

	public static final String DEFAULT_PACE = "VUA";
	/** Thẻ thông tin chuyển khoản "gõ" lâu bằng một tin chừng này ký tự. */
	public static final int CARD_CHARACTERS = 40;

	public TypingRules {
		pace = pace == null ? Map.of() : Map.copyOf(pace);
	}

	public double paceOf(String code) {
		return pace.getOrDefault(code == null ? DEFAULT_PACE : code, 1.0);
	}

	/** Thời gian "đang nhập" trước một bong bóng có chừng này ký tự. */
	public long delayMs(int characters, double paceFactor) {
		double raw = (baseMs + (double) perCharMs * characters) * paceFactor;
		return Math.round(Math.max(minMs, Math.min(maxMs, raw)));
	}

	/** Tổng thời gian diễn một loạt bong bóng. */
	public long totalMs(List<Integer> lengths, double paceFactor) {
		return lengths.stream().mapToLong(n -> delayMs(n, paceFactor)).sum();
	}
}
