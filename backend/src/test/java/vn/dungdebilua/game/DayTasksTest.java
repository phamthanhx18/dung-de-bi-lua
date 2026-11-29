package vn.dungdebilua.game;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.ScenarioLoader;

/** Việc bắt buộc trong ngày: 2–4 việc mỗi nhân vật, và kẻ lừa luôn trà trộn vào ít nhất một việc. */
class DayTasksTest {

	@ParameterizedTest
	@ValueSource(strings = { "khang", "vy", "han" })
	void aScammerHidesInAtLeastOneDailyTask(String character) throws Exception {
		DayScenario scenario = ScenarioLoader.fromTree(ScenarioLoader.composed(character));
		List<String> tasks = scenario.conversations().stream().filter(c -> c.task() != null && c.onDay(1))
				.map(Conversation::code).toList();
		assertThat(tasks).hasSizeBetween(2, 4);
		String main = scenario.context().obligation() == null ? "CO_SAU" : scenario.context().obligation().conversation();
		assertThat(tasks).contains(main);
		for (long seed = 0; seed < 200; seed++) {
			GameSetup setup = GameGenerator.generate(scenario, seed);
			assertThat(tasks.stream().anyMatch(code -> setup.conversation(code).scam()))
					.as(character + " seed " + seed).isTrue();
		}
	}
}
