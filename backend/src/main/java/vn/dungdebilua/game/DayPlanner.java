package vn.dungdebilua.game;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import vn.dungdebilua.game.GameSetup.ConversationSetup;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.DayScenario.DayPlan;
import vn.dungdebilua.scenario.DayScenario.DaySchedule;
import vn.dungdebilua.scenario.DayScenario.Hybrid;
import vn.dungdebilua.scenario.DayScenario.Window;

/**
 * Rút lịch cho một ngày tự rút (Ngày 2, 3): chọn tình huống từ kho, xếp vào các khung giờ trong giới hạn của từng
 * cuộc, thêm kẻ giả mạo của trường hợp lai và trùm cuối, rồi sinh ván. Ván chỉ được nhận khi các nguồn tiền THẬT
 * trong ngày đủ bù phần tiền trọ còn thiếu. Cùng kịch bản, cùng seed thì luôn ra cùng một ngày.
 */
public final class DayPlanner {

	private static final int MAX_ATTEMPTS = 300;
	private static final int MAX_ORDERINGS = 200;

	private DayPlanner() {
	}

	/**
	 * @param delays mã cuộc → số phút người ngoài đời liên quan (shipper thật) tới trễ hôm nay
	 */
	public record Day(Schedule schedule, GameSetup setup, Map<String, Integer> delays) {
	}

	public static Day draw(DayScenario scenario, TimeRules rules, DayPlan plan, long seed) {
		DaySchedule lich = plan.schedule();
		long shortfall = Math.max(0, scenario.context().rent() - plan.startBalance());
		for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
			Random random = new Random(new java.util.SplittableRandom(seed * 1_000_003L + attempt).nextLong());
			Map<String, Integer> arrivals = arrivals(plan, random);
			if (arrivals == null) {
				continue;
			}
			Set<String> forceReal = plan.hybrids() == null ? Set.of()
					: plan.hybrids().stream().map(Hybrid::real).filter(arrivals::containsKey).collect(Collectors.toSet());
			GameGenerator.Options options = new GameGenerator.Options(plan.number(), forceReal, 1,
					plan.maxScams() == null ? GameGenerator.MAX_SCAMS : plan.maxScams(), plan.contradictions());
			GameSetup setup = GameGenerator.generate(scenario, random.nextLong(), arrivals.keySet(), options);
			if (realIncome(setup, arrivals.keySet()) < shortfall) {
				continue;
			}
			int start = GameClock.toMinutes(lich.start());
			int end = GameClock.toMinutes(lich.end());
			Map<String, Integer> deadlines = new LinkedHashMap<>();
			for (var entry : arrivals.entrySet()) {
				String code = entry.getKey();
				if (lich.deadlines() != null && lich.deadlines().containsKey(code)) {
					deadlines.put(code, GameClock.toMinutes(lich.deadlines().get(code)));
				}
				else if (rules.patience().containsKey(scenario.slotOf(code))) {
					deadlines.put(code, Math.min(end, entry.getValue() + rules.patience().get(scenario.slotOf(code))));
				}
			}
			Map<String, Integer> delays = new LinkedHashMap<>();
			if (plan.maxDelay() != null) {
				plan.maxDelay().forEach((code, max) -> delays.put(code, random.nextInt(max + 1)));
			}
			Schedule schedule = new Schedule(GameModes.FULL, plan.boss() != null, start, end,
					GameClock.toMinutes(lich.rentDeadline()), arrivals, deadlines);
			return new Day(schedule, setup, delays);
		}
		throw new IllegalStateException("Không rút được lịch hợp lệ cho ngày " + plan.number() + " từ seed " + seed);
	}

	/** Tiền vào từ các nguồn THẬT trong ngày (bản thật của tình huống nhận tiền). */
	public static long realIncome(GameSetup setup, Set<String> included) {
		long total = 0;
		for (String code : included) {
			ConversationSetup c = setup.conversation(code);
			if (!c.scam() && c.profile().income() != null) {
				total += c.profile().income().amount();
			}
		}
		return total;
	}

	/** Giờ tới của mọi cuộc trong ngày, theo thứ tự giờ; null nếu không xếp được vào khung giờ. */
	private static Map<String, Integer> arrivals(DayPlan plan, Random random) {
		DaySchedule lich = plan.schedule();
		List<String> required = plan.required() == null ? List.of() : plan.required();
		List<String> rest = new ArrayList<>(plan.pool());
		rest.removeAll(required);
		Collections.shuffle(rest, random);
		List<String> picked = new ArrayList<>(required);
		for (String code : rest) {
			if (picked.size() >= plan.situationCount()) {
				break;
			}
			picked.add(code);
		}
		List<Integer> slots = lich.slots().stream().map(GameClock::toMinutes).sorted().toList();
		Map<String, Integer> placed = null;
		for (int i = 0; i < MAX_ORDERINGS && placed == null; i++) {
			Collections.shuffle(picked, random);
			placed = fit(picked, slots, lich.windows());
		}
		if (placed == null) {
			return null;
		}
		Map<String, Integer> all = new LinkedHashMap<>();
		if (lich.fixed() != null) {
			lich.fixed().forEach((code, time) -> all.put(code, GameClock.toMinutes(time)));
		}
		all.putAll(placed);
		if (plan.hybrids() != null) {
			for (Hybrid hybrid : plan.hybrids()) {
				if (all.containsKey(hybrid.real())) {
					all.put(hybrid.fake(), all.get(hybrid.real()) + hybrid.minutesAfter());
				}
			}
		}
		if (plan.boss() != null) {
			all.put(plan.boss().code(), GameClock.toMinutes(plan.boss().time()));
		}
		return all.entrySet().stream().sorted(Map.Entry.comparingByValue())
				.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, LinkedHashMap::new));
	}

	/** Cuộc thứ i vào khung giờ thứ i; mọi cuộc phải nằm trong giới hạn giờ của mình. */
	private static Map<String, Integer> fit(List<String> order, List<Integer> slots, Map<String, Window> windows) {
		Map<String, Integer> placed = new LinkedHashMap<>();
		Set<Integer> used = new HashSet<>();
		for (int i = 0; i < order.size(); i++) {
			String code = order.get(i);
			int minute = slots.get(i);
			Window window = windows == null ? null : windows.get(code);
			if (window != null && ((window.from() != null && minute < GameClock.toMinutes(window.from()))
					|| (window.to() != null && minute > GameClock.toMinutes(window.to())))) {
				return null;
			}
			used.add(i);
			placed.put(code, minute);
		}
		return placed;
	}

	/** Lỗi cấu hình của các ngày tự rút (gọi lúc khởi động). */
	public static List<String> validate(DayScenario scenario, TimeRules rules) {
		List<String> errors = new ArrayList<>();
		if (scenario.days() == null || scenario.day(1) == null) {
			errors.add("thiếu ngay[so=1]");
			return errors;
		}
		Set<String> codes = scenario.conversations().stream().map(DayScenario.Conversation::code)
				.collect(Collectors.toSet());
		for (DayPlan plan : scenario.days()) {
			String label = "ngay[" + plan.number() + "]";
			if (plan.startBalance() <= 0) {
				errors.add(label + ": so_du_dau phải dương");
			}
			if (plan.schedule() == null) {
				if (plan.number() != 1) {
					errors.add(label + ": chỉ Ngày 1 được dùng lịch của chế độ chơi");
				}
				continue;
			}
			DaySchedule lich = plan.schedule();
			try {
				int start = GameClock.toMinutes(lich.start());
				int end = GameClock.toMinutes(lich.end());
				if (lich.fixed() == null || !lich.fixed().containsValue(lich.start())) {
					errors.add(label + ": phải có một cuộc cố định tới đúng giờ bắt đầu ngày");
				}
				for (String slot : lich.slots()) {
					int m = GameClock.toMinutes(slot);
					if (m <= start || m >= end) {
						errors.add(label + ": khung giờ " + slot + " nằm ngoài ngày");
					}
				}
			}
			catch (RuntimeException e) {
				errors.add(label + ": giờ không hợp lệ (" + e.getMessage() + ")");
				continue;
			}
			if (plan.pool() == null || plan.pool().isEmpty()) {
				errors.add(label + ": thiếu kho");
				continue;
			}
			if (lich.slots().size() != plan.situationCount() || plan.pool().size() < plan.situationCount()) {
				errors.add(label + ": số khung giờ phải bằng so_tinh_huong và kho phải đủ lớn");
			}
			List<String> mentioned = new ArrayList<>(plan.pool());
			if (lich.fixed() != null) {
				mentioned.addAll(lich.fixed().keySet());
			}
			if (plan.required() != null) {
				plan.required().stream().filter(c -> !plan.pool().contains(c))
						.forEach(c -> errors.add(label + ": bat_buoc " + c + " không nằm trong kho"));
			}
			if (plan.hybrids() != null) {
				for (Hybrid h : plan.hybrids()) {
					mentioned.add(h.fake());
					if (scenario.conversations().stream().noneMatch(c -> c.code().equals(h.fake()) && c.alwaysScam())) {
						errors.add(label + ": cuộc giả mạo " + h.fake() + " phải là luon_lua");
					}
				}
			}
			if (plan.boss() != null) {
				mentioned.add(plan.boss().code());
				if (scenario.conversations().stream()
						.noneMatch(c -> c.code().equals(plan.boss().code()) && c.alwaysScam())) {
					errors.add(label + ": trùm cuối " + plan.boss().code() + " phải là luon_lua");
				}
			}
			for (String code : mentioned) {
				if (!codes.contains(code)) {
					errors.add(label + ": cuộc " + code + " không có trong kịch bản");
				}
				else if (!rules.patience().containsKey(scenario.slotOf(code))
						&& (lich.deadlines() == null || !lich.deadlines().containsKey(code))) {
					errors.add(label + ": thiếu patience[" + code + "] hoặc han_rieng");
				}
			}
			scenario.conversations().stream().filter(DayScenario.Conversation::alwaysReal)
					.filter(c -> lich.fixed() == null || !lich.fixed().containsKey(c.code()))
					.forEach(c -> errors.add(label + ": thiếu cuộc luôn thật " + c.code()));
		}
		return errors;
	}
}
