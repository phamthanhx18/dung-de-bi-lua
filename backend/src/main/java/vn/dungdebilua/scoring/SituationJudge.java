package vn.dungdebilua.scoring;

import vn.dungdebilua.scenario.DayScenario.CorrectDecision;
import vn.dungdebilua.scenario.DayScenario.RoleProfile;
import vn.dungdebilua.session.GameSession.DecisionRecord;

/**
 * Xét một quyết định có nằm trong quyet_dinh_dung của bản đang chơi không. Chỉ dùng khi lập biên bản, vì kết quả phụ
 * thuộc người gửi thật hay lừa.
 */
public final class SituationJudge {

	private SituationJudge() {
	}

	/**
	 * Khớp khi cùng nhóm; nếu quyết định đúng ghi mã nút thì phải đúng nút đó; nếu có điều kiện "còn đủ tiền trọ" thì
	 * lúc quyết định số dư phải còn đủ. Chưa quyết định thì sai.
	 */
	public static boolean isCorrect(RoleProfile profile, DecisionRecord decision) {
		if (decision == null || profile.correctDecisions() == null) {
			return false;
		}
		for (CorrectDecision correct : profile.correctDecisions()) {
			if (correct.group() != decision.group()) {
				continue;
			}
			if (correct.action() != null && !correct.action().equals(decision.action())) {
				continue;
			}
			if (CorrectDecision.RENT_SAFE.equals(correct.condition()) && !decision.rentSafe()) {
				continue;
			}
			return true;
		}
		return false;
	}
}
