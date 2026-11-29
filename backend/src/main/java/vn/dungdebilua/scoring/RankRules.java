package vn.dungdebilua.scoring;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Điểm xếp hạng và bảng xếp hạng. Mọi con số ở game.rank.* trong application.properties. Điểm xếp hạng =
 * sàn(max(0, điểm cuối ngày) × hệ số độ khó của ngày); điểm cuối ngày ở DayGrade.
 *
 * @param difficulty      hệ số độ khó theo ngày chơi (khóa là số ngày)
 * @param leaderboardSize số dòng của bảng xếp hạng
 * @param zone            múi giờ tính "hôm nay"
 * @param statsMinPlayers số kết quả tối thiểu trong ngày để hiện thống kê cộng đồng
 */
@ConfigurationProperties("game.rank")
public record RankRules(Map<Integer, Double> difficulty, int leaderboardSize, String zone, int statsMinPlayers) {

	public RankRules {
		difficulty = difficulty == null ? Map.of() : Map.copyOf(difficulty);
	}

	public double difficulty(int day) {
		Double value = difficulty.get(day);
		if (value == null) {
			throw new IllegalStateException("Thiếu game.rank.difficulty[" + day + "]");
		}
		return value;
	}

	public ZoneId zoneId() {
		return ZoneId.of(zone);
	}

	/** Lỗi cấu hình, rỗng nếu hợp lệ. */
	public List<String> validate() {
		List<String> errors = new ArrayList<>();
		if (!difficulty.containsKey(1)) {
			errors.add("thiếu game.rank.difficulty[1]");
		}
		if (leaderboardSize <= 0) {
			errors.add("game.rank.leaderboard-size phải lớn hơn 0");
		}
		try {
			ZoneId.of(zone);
		}
		catch (RuntimeException e) {
			errors.add("game.rank.zone không phải múi giờ hợp lệ: " + zone);
		}
		return errors;
	}
}
