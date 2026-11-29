package vn.dungdebilua.game;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.Scenarios;
import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.DayScenario.Place;
import vn.dungdebilua.scoring.RankRules;
import vn.dungdebilua.scoring.ScoreRules;

/**
 * Các chế độ chơi khai báo trong game.time.mode.* và lịch của từng chế độ.
 * Cấu hình sai (mã không có trong kịch bản, giờ ngoài ngày, thiếu giá đi lại) thì dừng ngay lúc khởi động.
 */
@Configuration
@EnableConfigurationProperties({ TimeRules.class, ScoreRules.class, TypingRules.class, RankRules.class,
		vn.dungdebilua.scoring.LedgerRules.class, vn.dungdebilua.scoring.GradeRules.class })
public class GameModes {

	public static final String FULL = "full";

	private final TimeRules rules;
	private final Scenarios scenarios;

	/** Kịch bản của nhân vật trong ván đang xử lý. */
	private DayScenario scenario() {
		return scenarios.current();
	}

	public GameModes(TimeRules rules, ScoreRules scoreRules, TypingRules typing, RankRules rankRules,
			vn.dungdebilua.scoring.LedgerRules ledger, vn.dungdebilua.scoring.GradeRules grade,
			Scenarios scenarios) {
		this.rules = rules;
		this.scenarios = scenarios;
		List<String> errors = new ArrayList<>();
		// Mỗi nhân vật kiểm tra riêng; lịch trong application.properties khai theo vị trí cuộc (mã cuộc của Khang).
		for (DayScenario each : scenarios.all()) {
			scenarios.use(each.code());
			validate().forEach(e -> errors.add(each.code() + ": " + e));
			DayPlanner.validate(each, rules).forEach(e -> errors.add(each.code() + ": " + e));
			if (errors.isEmpty()) {
				deadlineErrors(ledger.minDeadlineMinutes()).forEach(e -> errors.add(each.code() + ": " + e));
			}
			each.conversations().stream()
					.filter(c -> !typing.pace().containsKey(c.typingPace() == null ? TypingRules.DEFAULT_PACE : c.typingPace()))
					.forEach(c -> errors.add("game.typing.pace thiếu nhịp " + c.typingPace() + " của cuộc " + c.code()));
		}
		scenarios.use(null);
		errors.addAll(scoreRules.validate());
		errors.addAll(rankRules.validate());
		errors.addAll(ledger.validate());
		errors.addAll(grade.validate());
		if (typing.minMs() > typing.maxMs() || typing.minMs() < 0) {
			errors.add("game.typing.min-ms phải từ 0 tới max-ms");
		}
		if (!errors.isEmpty()) {
			throw new IllegalStateException("Cấu hình game.time / game.score / game.typing sai:\n- " + String.join("\n- ", errors));
		}
	}

	/** Nguồn giờ thật của mọi ván; test thay bằng đồng hồ điều khiển được. */
	@Bean
	public Clock clock() {
		return Clock.systemUTC();
	}

	public TimeRules rules() {
		return rules;
	}

	public Map<String, TimeRules.Mode> modes() {
		return rules.mode();
	}

	public boolean exists(String mode) {
		return rules.mode().containsKey(mode);
	}

	/** Lịch của một ván. boss chỉ có tác dụng ở chế độ có khai báo trùm cuối. */
	public Schedule schedule(String modeCode, boolean boss) {
		TimeRules.Mode mode = rules.mode().get(modeCode);
		if (mode == null) {
			throw new IllegalArgumentException("Không có chế độ " + modeCode);
		}
		boolean withBoss = boss && !mode.boss().isEmpty();
		Map<String, Integer> arrivals = new LinkedHashMap<>();
		// Khóa trong application.properties là vị trí; đổi sang mã cuộc của nhân vật đang chơi.
		DayScenario scenario = scenario();
		mode.arrival().forEach((slot, time) -> arrivals.put(codeAt(scenario, slot), GameClock.toMinutes(time)));
		if (withBoss) {
			mode.boss().forEach((slot, time) -> arrivals.put(codeAt(scenario, slot), GameClock.toMinutes(time)));
		}
		Map<String, Integer> sorted = arrivals.entrySet().stream().sorted(Map.Entry.comparingByValue())
				.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, LinkedHashMap::new));
		int end = GameClock.toMinutes(mode.end());
		Map<String, Integer> deadlines = new LinkedHashMap<>();
		for (var entry : sorted.entrySet()) {
			String code = entry.getKey();
			String slot = scenario.slotOf(code);
			if (mode.deadline().containsKey(slot)) {
				deadlines.put(code, GameClock.toMinutes(mode.deadline().get(slot)));
			}
			else if (rules.patience().containsKey(slot)) {
				deadlines.put(code, Math.min(end, entry.getValue() + rules.patience().get(slot)));
			}
		}
		int rent = GameClock.toMinutes(mode.rentDeadline());
		var obligation = scenario.context().obligation();
		if (obligation != null && obligation.deadline() != null) {
			rent = Math.min(rent, GameClock.toMinutes(obligation.deadline()));
		}
		return new Schedule(modeCode, withBoss, GameClock.toMinutes(mode.start()), end, rent, sorted, deadlines);
	}

	private static String codeAt(DayScenario scenario, String slot) {
		String code = scenario.codeAt(slot);
		return code == null ? slot : code;
	}

	/** Mọi hạn chờ phải cách tin đầu ít nhất min phút (để người chơi kịp kiểm chứng). */
	private List<String> deadlineErrors(int min) {
		List<String> errors = new ArrayList<>();
		rules.patience().forEach((code, minutes) -> {
			if (minutes < min) {
				errors.add("patience[" + code + "] = " + minutes + " phút, cần ít nhất " + min);
			}
		});
		for (String mode : rules.mode().keySet()) {
			Schedule schedule = schedule(mode, false);
			for (String code : schedule.conversations()) {
				Integer deadline = schedule.deadline(code);
				if (deadline != null && deadline - schedule.arrival(code) < min) {
					errors.add("mode." + mode + ": hạn của " + code + " chỉ cách giờ tới " + (deadline - schedule.arrival(code))
							+ " phút, cần ít nhất " + min);
				}
			}
		}
		return errors;
	}

	private List<String> validate() {
		List<String> errors = new ArrayList<>();
		if (rules.gameMinutesPerSecond() <= 0) {
			errors.add("game-minutes-per-second phải lớn hơn 0");
		}
		if (rules.mode() == null || !rules.mode().containsKey(FULL)) {
			errors.add("thiếu chế độ " + FULL);
			return errors;
		}
		Set<String> conversations = scenario().conversations().stream().map(Conversation::slotCode)
				.collect(Collectors.toSet());
		rules.tool().keySet().stream().filter(code -> scenario().tools().stream().noneMatch(t -> t.code().equals(code)))
				.forEach(code -> errors.add("tool[" + code + "] không có trong kịch bản"));
		scenario().tools().stream().filter(t -> !rules.tool().containsKey(t.code()))
				.forEach(t -> errors.add("thiếu tool[" + t.code() + "]"));
		rules.patience().keySet().stream().filter(code -> !conversations.contains(code))
				.forEach(code -> errors.add("patience[" + code + "] không có trong kịch bản"));
		List<Place> places = scenario().places() == null ? List.of() : scenario().places();
		for (int i = 0; i < places.size(); i++) {
			for (int j = i + 1; j < places.size(); j++) {
				String a = places.get(i).code();
				String b = places.get(j).code();
				if (!rules.travel().containsKey(a + "-" + b) && !rules.travel().containsKey(b + "-" + a)) {
					errors.add("thiếu travel[" + a + "-" + b + "]");
				}
			}
		}
		for (var entry : rules.mode().entrySet()) {
			String label = "mode." + entry.getKey();
			TimeRules.Mode mode = entry.getValue();
			int start = GameClock.toMinutes(mode.start());
			int end = GameClock.toMinutes(mode.end());
			int rent = GameClock.toMinutes(mode.rentDeadline());
			if (start >= end || rent > end || rent <= start) {
				errors.add(label + ": giờ bắt đầu, hết ngày, hạn tiền trọ không hợp lệ");
			}
			Map<String, String> all = new LinkedHashMap<>(mode.arrival());
			all.putAll(mode.boss());
			all.forEach((code, time) -> {
				if (!conversations.contains(code)) {
					errors.add(label + ": cuộc " + code + " không có trong kịch bản");
				}
				int minute = GameClock.toMinutes(time);
				if (minute < start || minute >= end) {
					errors.add(label + ": cuộc " + code + " tới lúc " + time + ", ngoài giờ trong ngày");
				}
			});
			mode.deadline().forEach((code, time) -> {
				if (!all.containsKey(code)) {
					errors.add(label + ".deadline[" + code + "]: cuộc này không có trong chế độ");
				}
				else if (GameClock.toMinutes(time) <= GameClock.toMinutes(all.get(code))) {
					errors.add(label + ".deadline[" + code + "]: hạn phải sau giờ tới");
				}
			});
			all.entrySet().stream().min(Comparator.comparing(e -> GameClock.toMinutes(e.getValue())))
					.filter(first -> GameClock.toMinutes(first.getValue()) != start)
					.ifPresent(first -> errors.add(label + ": tin đầu tiên phải tới đúng giờ bắt đầu ngày"));
			// Cuộc luôn thật (Mẹ) phải có mặt: nó dạy rằng không phải tin nào cũng là lừa.
			scenario().conversations().stream().filter(Conversation::alwaysReal)
					.filter(c -> !mode.arrival().containsKey(c.slotCode()))
					.forEach(c -> errors.add(label + ": thiếu cuộc luôn thật " + c.code()));
		}
		return errors;
	}
}
