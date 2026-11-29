package vn.dungdebilua.scoring;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Mọi mức điểm, đặt ở game.score.* trong application.properties.
 *
 * Các khoản điểm lẻ (points) giờ chỉ là thông báo trong ván và nhật ký ở biên bản; điểm xếp hạng và Độ cảnh giác
 * tính theo tình huống (DayGrade, GradeRules).
 *
 * @param startingScore    Độ cảnh giác khi chưa chốt tình huống nào (trung tính)
 * @param points           điểm của từng loại sự kiện, khóa là tên ScoreType
 */
@ConfigurationProperties("game.score")
public record ScoreRules(int startingScore, Map<String, Integer> points) {

	public static final int MIN_SCORE = 0;
	public static final int MAX_SCORE = 100;

	public ScoreRules {
		points = points == null ? Map.of() : Map.copyOf(points);
	}

	public int points(ScoreType type) {
		Integer value = points.get(type.name());
		if (value == null) {
			throw new IllegalStateException("Thiếu game.score.points[" + type.name() + "]");
		}
		return value;
	}

	/** Lỗi cấu hình, rỗng nếu hợp lệ. */
	public List<String> validate() {
		List<String> errors = new ArrayList<>();
		for (ScoreType type : ScoreType.values()) {
			if (!points.containsKey(type.name())) {
				errors.add("thiếu game.score.points[" + type.name() + "]");
			}
		}
		points.keySet().stream().filter(k -> java.util.Arrays.stream(ScoreType.values()).noneMatch(t -> t.name().equals(k)))
				.forEach(k -> errors.add("game.score.points[" + k + "] không phải loại điểm nào"));
		if (startingScore < MIN_SCORE || startingScore > MAX_SCORE) {
			errors.add("game.score.starting-score phải nằm trong 0 đến 100");
		}
		return errors;
	}
}
