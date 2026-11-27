package vn.dungdebilua.scoring;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/** Toàn bộ luật tính điểm nằm ở đây, thuần Java, không phụ thuộc AI. */
public final class ScoreEngine {

	/** Các loại tính một lần cho từng dấu hiệu hoặc từng hành động; các loại còn lại tính một lần cho mỗi cuộc. */
	private static final Set<ScoreType> PER_DETAIL = EnumSet.of(ScoreType.SIGN_SPOTTED, ScoreType.UNSAFE_LINK,
			ScoreType.MONEY_LOST);

	private ScoreEngine() {
	}

	/**
	 * Ghi một sự kiện điểm. Trả về rỗng nếu sự kiện cùng phạm vi đã được ghi trước đó
	 * (ví dụ cùng một dấu hiệu trong cùng một cuộc). Điểm luôn nằm trong 0 đến 100.
	 */
	public static Optional<ScoreEvent> record(Scoreboard board, ScoreType type, String conversation, String detail,
			int minute) {
		if (!board.markRecorded(key(type, conversation, detail))) {
			return Optional.empty();
		}
		int points = board.rules().points(type);
		ScoreEvent event = new ScoreEvent(type, conversation, detail == null ? "" : detail, points, minute);
		board.apply(event, clamp(board.score() + points));
		return Optional.of(event);
	}

	static int clamp(int score) {
		return Math.max(ScoreRules.MIN_SCORE, Math.min(ScoreRules.MAX_SCORE, score));
	}

	static String key(ScoreType type, String conversation, String detail) {
		return type + "|" + conversation + "|" + (PER_DETAIL.contains(type) && detail != null ? detail : "");
	}
}
