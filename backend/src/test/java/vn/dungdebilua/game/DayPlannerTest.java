package vn.dungdebilua.game;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import vn.dungdebilua.roleplay.PromptDay;
import vn.dungdebilua.roleplay.RoleplayPrompt;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.DayScenario.DayPlan;
import vn.dungdebilua.scenario.ScenarioLoader;

/** Ngày 2, 3 (Phần G): rút tình huống từ kho, xếp giờ, đủ nguồn tiền thật, trường hợp lai, trùm cuối. */
class DayPlannerTest {

	private static final int SEED_COUNT = 150;

	private final DayScenario scenario = ScenarioLoader.load("khang");
	private final TimeRules rules = rulesWithPatience();

	@Test
	void dayPlansAreValid() {
		assertThat(DayPlanner.validate(scenario, rules)).isEmpty();
		assertThat(scenario.lastDay()).isEqualTo(3);
		assertThat(scenario.day(1).schedule()).isNull();
		assertThat(scenario.day(2).startBalance()).isEqualTo(900_000);
		assertThat(scenario.context().rent()).isEqualTo(1_200_000);
	}

	@Test
	void dayTwoDrawsSixFromThePoolInsideTheirWindowsWithEnoughRealIncome() {
		DayPlan plan = scenario.day(2);
		Set<List<String>> orders = new HashSet<>();
		Set<String> seen = new HashSet<>();
		for (long seed = 0; seed < SEED_COUNT; seed++) {
			DayPlanner.Day day = DayPlanner.draw(scenario, rules, plan, seed);
			Schedule schedule = day.schedule();
			List<String> codes = new ArrayList<>(schedule.arrivals().keySet());
			assertThat(codes).as("seed " + seed).hasSize(7).startsWith("ME").contains("CO_SAU")
					.doesNotContain("CO_SAU_GIA", "CAN_BO");
			assertThat(plan.pool()).containsAll(codes.subList(1, codes.size()));
			orders.add(codes);
			seen.addAll(codes);
			// Các nguồn tiền THẬT hôm nay đủ bù phần tiền trọ còn thiếu.
			assertThat(DayPlanner.realIncome(day.setup(), schedule.arrivals().keySet()))
					.as("seed " + seed).isGreaterThanOrEqualTo(300_000);
			int coSau = schedule.arrival("CO_SAU");
			assertThat(coSau).isBetween(GameClock.toMinutes("08:00"), GameClock.toMinutes("14:30"));
			if (schedule.includes("SHIPPER")) {
				assertThat(schedule.arrival("SHIPPER")).isLessThanOrEqualTo(GameClock.toMinutes("16:30"));
				assertThat(day.delays().get("SHIPPER")).isBetween(0, 40);
			}
			assertThat(day.setup().scamCount()).isBetween(1L, 3L);
			assertThat(schedule.deadline("CO_SAU")).isEqualTo(GameClock.toMinutes("21:00"));
		}
		assertThat(seen).containsAll(plan.pool());
		assertThat(orders.size()).as("thứ tự xáo").isGreaterThan(20);
		// Cùng seed thì cùng ngày.
		assertThat(DayPlanner.draw(scenario, rules, plan, 7).schedule().arrivals())
				.isEqualTo(DayPlanner.draw(scenario, rules, plan, 7).schedule().arrivals());
	}

	@Test
	void dayThreeAddsTheHybridTheBossAContradictionAndTheHijackedChat() {
		DayPlan plan = scenario.day(3);
		boolean overlap = false;
		boolean hijack = false;
		int contradicted = 0;
		Map<String, Integer> picked = new HashMap<>();
		for (long seed = 0; seed < SEED_COUNT; seed++) {
			DayPlanner.Day day = DayPlanner.draw(scenario, rules, plan, seed);
			Schedule schedule = day.schedule();
			GameSetup setup = day.setup();
			assertThat(schedule.conversations()).contains("CO_SAU", "CO_SAU_GIA", "CAN_BO").hasSize(9);
			// Trường hợp lai: cô Sáu thật, kẻ giả mạo nhắn sau đó vài phút.
			assertThat(setup.conversation("CO_SAU").scam()).isFalse();
			assertThat(setup.conversation("CO_SAU_GIA").scam()).isTrue();
			assertThat(schedule.arrival("CO_SAU_GIA") - schedule.arrival("CO_SAU")).isEqualTo(6);
			assertThat(setup.conversation("CAN_BO").scam()).isTrue();
			assertThat(schedule.arrival("CAN_BO")).isEqualTo(GameClock.toMinutes("19:30"));
			Map<Integer, Integer> perMinute = new HashMap<>();
			schedule.arrivals().values().forEach(m -> perMinute.merge(m, 1, Integer::sum));
			overlap |= perMinute.values().stream().anyMatch(n -> n > 1);
			for (String code : schedule.conversations()) {
				var c = setup.conversation(code);
				if (c.misleadingWay() != null) {
					contradicted++;
					picked.merge(code, 1, Integer::sum);
					assertThat(c.openWays()).doesNotContain(c.misleadingWay());
				}
				hijack |= c.scam() && "BI_CHIEM".equals(c.story());
			}
		}
		assertThat(overlap).as("hai việc chồng giờ").isTrue();
		assertThat(hijack).as("khung chat của Tuấn bị chiếm giữa chừng").isTrue();
		assertThat(contradicted).as("bằng chứng mâu thuẫn").isGreaterThan(SEED_COUNT);
		// Không tình huống nào lúc nào cũng bị chọn (từng có lỗi: cô Sáu bị chọn ở mọi seed).
		assertThat(picked.keySet()).contains("CO_SAU", "TUAN", "GIA_SU", "HOAN_TIEN");
		assertThat(picked.get("CO_SAU")).isLessThan(SEED_COUNT * 9 / 10);
		// Ngày 2 không có bằng chứng mâu thuẫn, không có kịch bản bị chiếm.
		for (long seed = 0; seed < 40; seed++) {
			GameSetup setup = DayPlanner.draw(scenario, rules, scenario.day(2), seed).setup();
			setup.conversations().values().forEach(c -> {
				assertThat(c.misleadingWay()).isNull();
				assertThat(c.story()).isNotEqualTo("BI_CHIEM");
			});
		}
	}

	@Test
	void dayRulesReachTheRoleplayPromptOnlyForTheRightSide() {
		DayPlanner.Day day = null;
		for (long seed = 0; day == null; seed++) {
			DayPlanner.Day d = DayPlanner.draw(scenario, rules, scenario.day(3), seed);
			if (d.schedule().includes("TUAN") && d.setup().conversation("TUAN").scam()
					&& "BI_CHIEM".equals(d.setup().conversation("TUAN").story())) {
				day = d;
			}
		}
		GameSetup setup = day.setup();
		PromptDay later = new PromptDay("Thứ Bảy", true, true, false, List.of("Ngày 1 (Thứ Năm): Khang hay gọi điện."),
				List.of("Lúc 09:00, nhắn cho Mẹ: \"mật khẩu wifi là chuoithu99\""), 0);
		String scam = RoleplayPrompt.build(scenario, setup, setup.definition("CAN_BO"), 1, List.of(), later);
		assertThat(scam).contains("Thứ Bảy", "NHỊP HÔM NAY", "Khang hay gọi điện", "chuoithu99")
				.doesNotContain("NHƯ NGOÀI ĐỜI");
		String real = RoleplayPrompt.build(scenario, setup, setup.definition("CO_SAU"), 1, List.of(), later);
		assertThat(real).contains("NHƯ NGOÀI ĐỜI").doesNotContain("NHỊP HÔM NAY", "Khang hay gọi điện", "chuoithu99");
		// Khung chat của Tuấn: hai lượt đầu vẫn là Tuấn thật cầm máy (đóng bản thật, không có thủ đoạn).
		PromptDay hijacked = new PromptDay("Thứ Bảy", true, true, true, List.of("x"), List.of(), 0);
		String early = RoleplayPrompt.build(scenario, setup, setup.definition("TUAN"), 1, List.of(), hijacked);
		assertThat(early).contains("NHƯ NGOÀI ĐỜI").doesNotContain("THỦ ĐOẠN", "NHỊP HÔM NAY");
		assertThat(setup.definition("TUAN").versions().scam().realUntilTurn()).isEqualTo(2);
	}

	/** Chỉ hạn chờ là cần cho bộ rút lịch; đọc thẳng từ application.properties. */
	private static TimeRules rulesWithPatience() {
		Properties p = new Properties();
		try (InputStream in = DayPlannerTest.class.getResourceAsStream("/application.properties")) {
			p.load(in);
		}
		catch (Exception e) {
			throw new IllegalStateException(e);
		}
		Map<String, Integer> patience = new HashMap<>();
		Pattern key = Pattern.compile("game\\.time\\.patience\\[(\\w+)]");
		for (String name : p.stringPropertyNames()) {
			Matcher m = key.matcher(name);
			if (m.matches()) {
				patience.put(m.group(1), Integer.parseInt(p.getProperty(name).trim()));
			}
		}
		return new TimeRules(1.5, 60, 30, 0, 5, 0, 15, 3, 10, Map.of(), Map.of(), patience, Map.of());
	}
}
