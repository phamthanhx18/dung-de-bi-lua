package vn.dungdebilua.scoring;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Điểm và nhật ký điểm của một ván. Chỉ ScoreEngine được thay đổi điểm. */
public class Scoreboard {

	private final ScoreRules rules;
	private int score;
	private long moneyLost;
	private final Set<String> recordedKeys = new HashSet<>();
	private final List<ScoreEvent> events = new ArrayList<>();

	public Scoreboard(ScoreRules rules) {
		this.rules = rules;
		this.score = rules.startingScore();
	}

	public ScoreRules rules() {
		return rules;
	}

	public int score() {
		return score;
	}

	/**
	 * Điểm được phép hiện trong lúc chơi: điểm khởi đầu cộng các khoản không phụ thuộc sự thật,
	 * kẹp trong 0 đến 100 sau từng khoản như điểm thật.
	 */
	public int visibleScore() {
		int visible = rules.startingScore();
		for (ScoreEvent event : events) {
			if (!event.type().revealsTruth()) {
				visible = ScoreEngine.clamp(visible + event.points());
			}
		}
		return visible;
	}

	public long moneyLost() {
		return moneyLost;
	}

	public void addMoneyLost(long amount) {
		moneyLost += amount;
	}

	public List<ScoreEvent> events() {
		return Collections.unmodifiableList(events);
	}

	public boolean has(ScoreType type, String conversation, String detail) {
		return recordedKeys.contains(ScoreEngine.key(type, conversation, detail));
	}

	public long count(ScoreType type) {
		return events.stream().filter(e -> e.type() == type).count();
	}

	boolean markRecorded(String key) {
		return recordedKeys.add(key);
	}

	void apply(ScoreEvent event, int newScore) {
		events.add(event);
		score = newScore;
	}
}
