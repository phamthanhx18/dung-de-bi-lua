package vn.dungdebilua.api;

import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

import vn.dungdebilua.game.FactValue;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.DayScenario.VerificationPath;
import vn.dungdebilua.scenario.DayScenario.VerificationWay;

/**
 * Bằng chứng nhờ hỏi: những điều Khang tự biết (số phòng, ngày đóng trọ tháng trước, món đồ Tuấn đang giữ…) mà người
 * chơi có thể hỏi ngược trong khung chat. Câu trả lời nhắc đúng giá trị cần thấy thì ghi nhận.
 */
final class QuestionEvidence {

	/** Giá trị quá ngắn dễ trùng ngẫu nhiên trong câu, không dùng để so. */
	private static final int MIN_KEY_LENGTH = 2;

	private QuestionEvidence() {
	}

	/**
	 * Dữ kiện hỏi được trong khung chat: dữ kiện của các đường kiểm chứng qua kênh không dùng công cụ (hồ sơ của
	 * Khang, hỏi Mẹ), và các cách kiểm chứng HOI:.
	 */
	static Set<String> askableFacts(DayScenario scenario, Conversation conversation) {
		Set<String> facts = new LinkedHashSet<>();
		var scam = conversation.versions().scam();
		if (scam != null && scam.verificationPaths() != null) {
			for (VerificationPath path : scam.verificationPaths()) {
				boolean noTool = scenario.channels().stream()
						.anyMatch(c -> c.code().equals(path.channel()) && c.tool() == null);
				if (noTool && path.fact() != null) {
					facts.add(path.fact());
				}
			}
		}
		if (conversation.verificationWays() != null) {
			for (VerificationWay way : conversation.verificationWays()) {
				if (way.action().startsWith(VerificationWay.ASK_PREFIX)) {
					facts.add(way.action().substring(VerificationWay.ASK_PREFIX.length()));
				}
			}
		}
		return facts;
	}

	/** Câu đã gấp (fold) có nhắc tới giá trị này không: số tài khoản, hoặc chữ của dữ kiện. */
	static boolean mentions(String foldedText, FactValue value) {
		String key = switch (value) {
			case FactValue.Account account -> account.number();
			case FactValue.Text text -> text.value();
			case FactValue.Bool bool -> null;
		};
		if (key == null) {
			return false;
		}
		String folded = fold(key);
		return folded.length() >= MIN_KEY_LENGTH && foldedText.contains(folded);
	}

	/** Chữ thường, bỏ dấu, chỉ giữ chữ và số: "Phòng 12B" thành "phong12b". */
	static String fold(String text) {
		String lower = text.toLowerCase(Locale.ROOT).replace('đ', 'd');
		return Normalizer.normalize(lower, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]", "");
	}
}
