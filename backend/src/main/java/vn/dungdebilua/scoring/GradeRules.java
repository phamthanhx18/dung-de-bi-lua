package vn.dungdebilua.scoring;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Điểm cuối ngày và nhãn xếp loại. Mọi con số ở game.grade.* trong application.properties.
 *
 * <p>Mỗi tình huống đã tới (trừ người luôn thật) tối đa decisionPoints + evidencePoints; mỗi việc bắt buộc đã tới tối
 * đa taskDonePoints. maxScore chỉ cộng những gì đã thực sự xảy ra trong ván.
 *
 * @param decisionPoints   quyết định đúng (kẻ lừa: từ chối hoặc chặn; người thật: làm đúng việc) mà không mất tiền
 * @param evidencePoints   cộng thêm khi có bằng chứng kết luận trước lúc chốt quyết định đúng
 * @param trappedPoints    kẻ lừa lấy được tiền, hàng hay mã của người chơi
 * @param ignoredRealPoints người thật bị bỏ lửng hoặc tới hết ngày chưa được trả lời
 * @param wrongedRealPoints người thật bị từ chối, chặn hay buộc tội oan
 * @param taskDonePoints   việc bắt buộc xong trước hạn
 * @param taskLatePoints   việc bắt buộc xong nhưng quá hạn
 * @param taskMissedPoints việc bắt buộc bị bỏ lỡ
 * @param hermitMaxActions tổng số việc (tin nhắn, kiểm chứng, đi lại, quyết định) không quá chừng này là "ít tương tác"
 * @param hermitMissedShare ít tương tác và bỏ lỡ từ chừng này phần việc bắt buộc trở lên thì là "Ở ẩn cả ngày"
 * @param detective        tỉ lệ điểm tối thiểu cho "Thám tử chống lừa"
 * @param clearHeaded      ... "Tỉnh táo"
 * @param alertEnough      ... "Cảnh giác vừa đủ"
 * @param closeCall        ... "Suýt dính"; thấp hơn là "Con mồi tiềm năng"
 */
@ConfigurationProperties("game.grade")
public record GradeRules(int decisionPoints, int evidencePoints, int trappedPoints, int ignoredRealPoints,
		int wrongedRealPoints, int taskDonePoints, int taskLatePoints, int taskMissedPoints, int hermitMaxActions,
		double hermitMissedShare, double detective, double clearHeaded, double alertEnough, double closeCall) {

	/** Điểm tối đa của một tình huống. */
	public int situationMax() {
		return decisionPoints + evidencePoints;
	}

	/** Nhãn theo tỉ lệ điểm, chưa tính các trần. */
	public Title byRatio(double ratio) {
		if (ratio >= detective) {
			return Title.DETECTIVE;
		}
		if (ratio >= clearHeaded) {
			return Title.CLEAR_HEADED;
		}
		if (ratio >= alertEnough) {
			return Title.ALERT_ENOUGH;
		}
		return ratio >= closeCall ? Title.CLOSE_CALL : Title.EASY_PREY;
	}

	/** Lỗi cấu hình, rỗng nếu hợp lệ. */
	public List<String> validate() {
		List<String> errors = new ArrayList<>();
		if (situationMax() <= 0 || taskDonePoints <= 0) {
			errors.add("game.grade: điểm tối đa của tình huống và việc bắt buộc phải lớn hơn 0");
		}
		if (!(detective > clearHeaded && clearHeaded > alertEnough && alertEnough > closeCall && closeCall > 0
				&& detective <= 1)) {
			errors.add("game.grade: mốc nhãn phải giảm dần trong (0, 1]: detective > clear-headed > alert-enough > close-call");
		}
		if (hermitMissedShare <= 0 || hermitMissedShare > 1) {
			errors.add("game.grade.hermit-missed-share phải trong (0, 1]");
		}
		return errors;
	}
}
