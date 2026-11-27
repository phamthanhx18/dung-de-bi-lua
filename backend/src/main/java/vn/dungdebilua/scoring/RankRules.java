package vn.dungdebilua.scoring;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Chấm tình huống và điểm xếp hạng (Phần D). Mọi con số ở game.rank.* trong application.properties.
 *
 * @param evidencePoints         phần Bằng chứng của một tình huống
 * @param decisionPoints         phần Quyết định
 * @param efficiencyPoints       phần Hiệu quả tối đa
 * @param efficiencyStepMinutes  mỗi chừng này phút vượt đường tối ưu...
 * @param efficiencyStepPoints   ...thì trừ chừng này điểm Hiệu quả
 * @param abandonPenalty         tình huống bị bỏ lửng bị trừ chừng này
 * @param missedRealPenalty      người bị bỏ lửng là người thật thì trừ thêm
 * @param spareMinutesPerPoint   đi ngủ sớm (đã đóng trọ, mọi tình huống đã chốt): mỗi chừng này phút còn lại được 1 điểm
 * @param maxTimeBonus           thưởng giờ dư tối đa
 * @param bonusPerThousandEarned thưởng mỗi 1.000 đ kiếm thêm
 * @param questionBonus          thưởng mỗi tình huống có bằng chứng chỉ nhờ hỏi, không tốn phút nào
 * @param relationshipBonus      thưởng mỗi người thật được trả lời kịp hạn và không bị nghi oan
 * @param perfectMultiplier      hệ số khi cả ngày không mắc lỗi nào
 * @param difficulty             hệ số độ khó theo ngày chơi (khóa là số ngày)
 * @param leaderboardSize        số dòng của bảng xếp hạng
 * @param zone                   múi giờ tính "hôm nay"
 * @param statsMinPlayers        số kết quả tối thiểu trong ngày để hiện thống kê cộng đồng
 */
@ConfigurationProperties("game.rank")
public record RankRules(int evidencePoints, int decisionPoints, int efficiencyPoints, int efficiencyStepMinutes,
		int efficiencyStepPoints, int abandonPenalty, int missedRealPenalty, int spareMinutesPerPoint, int maxTimeBonus,
		int bonusPerThousandEarned, int questionBonus, int relationshipBonus, double perfectMultiplier,
		Map<Integer, Double> difficulty, int leaderboardSize, String zone, int statsMinPlayers) {

	public RankRules {
		difficulty = difficulty == null ? Map.of() : Map.copyOf(difficulty);
	}

	/** Tổng ba phần Bằng chứng và Hiệu quả: mẫu số của Độ cảnh giác. */
	public int alertnessPoints() {
		return evidencePoints + efficiencyPoints;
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

	/** Thưởng khi đi ngủ sớm với spare phút còn lại. */
	public int timeBonus(int spare) {
		return Math.min(maxTimeBonus, spare / spareMinutesPerPoint);
	}

	/** Điểm Hiệu quả khi đã tốn spent phút, đường tối ưu là optimal phút. */
	public int efficiency(int spent, int optimal) {
		int over = Math.max(0, spent - optimal);
		return Math.max(0, efficiencyPoints - over / efficiencyStepMinutes * efficiencyStepPoints);
	}

	/** Lỗi cấu hình, rỗng nếu hợp lệ. */
	public List<String> validate() {
		List<String> errors = new ArrayList<>();
		if (efficiencyStepMinutes <= 0) {
			errors.add("game.rank.efficiency-step-minutes phải lớn hơn 0");
		}
		if (spareMinutesPerPoint <= 0) {
			errors.add("game.rank.spare-minutes-per-point phải lớn hơn 0");
		}
		if (alertnessPoints() <= 0) {
			errors.add("game.rank.evidence-points + efficiency-points phải lớn hơn 0");
		}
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
