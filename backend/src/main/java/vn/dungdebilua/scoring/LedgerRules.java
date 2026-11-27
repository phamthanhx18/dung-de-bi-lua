package vn.dungdebilua.scoring;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Mức điểm của sổ hành động và điểm tốc độ (game.ledger.* trong application.properties).
 *
 * @param evidencePoints       Cần: có bằng chứng kết luận trước khi chốt
 * @param decisionPoints       Cần: quyết định nằm trong quyet_dinh_dung
 * @param completedPoints      Cần: làm xong việc đã nhận lời
 * @param extraPoints          Thừa: mỗi bước thừa (số âm)
 * @param missingPoints        Thiếu: mỗi bước thiếu (số âm)
 * @param wrongPoints          Sai: mỗi bước sai (số âm)
 * @param freeMessages         số tin đầu của một tình huống không bao giờ bị tính Thừa
 * @param transitMinutes       tới một nơi rồi đi tiếp trong chừng này phút thì coi là đi ngang qua, không thừa
 * @param speedBonus           chốt kịp mốc chuẩn, có bằng chứng và đúng
 * @param speedSlackMinutes    mốc chuẩn = đường tối ưu + chừng này phút
 * @param speedStepMinutes     mỗi chừng này phút trọn vẹn vượt mốc...
 * @param speedStepPoints      ...thì trừ chừng này điểm (số dương)
 * @param minDeadlineMinutes   hạn chờ của mọi cuộc ít nhất chừng này phút sau tin đầu
 */
@ConfigurationProperties("game.ledger")
public record LedgerRules(int evidencePoints, int decisionPoints, int completedPoints, int extraPoints,
		int missingPoints, int wrongPoints, int freeMessages, int transitMinutes, int speedBonus,
		int speedSlackMinutes, int speedStepMinutes, int speedStepPoints, int minDeadlineMinutes) {

	/** Điểm tốc độ khi chốt sau took phút, mốc chuẩn mark phút; good là có bằng chứng và quyết định đúng. */
	public int speed(int took, int mark, boolean good) {
		if (took <= mark) {
			return good ? speedBonus : 0;
		}
		return -((took - mark) / speedStepMinutes) * speedStepPoints;
	}

	public List<String> validate() {
		List<String> errors = new ArrayList<>();
		if (speedStepMinutes <= 0) {
			errors.add("game.ledger.speed-step-minutes phải lớn hơn 0");
		}
		if (extraPoints > 0 || missingPoints > 0 || wrongPoints > 0) {
			errors.add("game.ledger.extra/missing/wrong-points phải là số âm hoặc 0");
		}
		if (freeMessages < 0 || minDeadlineMinutes <= 0) {
			errors.add("game.ledger.free-messages, min-deadline-minutes không hợp lệ");
		}
		return errors;
	}
}
