package vn.dungdebilua.game;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import vn.dungdebilua.game.GameSetup.ConversationSetup;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.ScenarioLoader;

/** Phần C: kịch bản đổi theo ván, nhãn hiển thị không phải mẹo đoán, đường tối ưu tính được cho từng ván. */
class StoryVarietyTest {

	private static final int SEED_COUNT = 600;

	private final DayScenario scenario = ScenarioLoader.load("khang");
	private final List<GameSetup> games = LongStream.range(0, SEED_COUNT)
			.mapToObj(seed -> GameGenerator.generate(scenario, seed)).toList();

	@Test
	void everySenderHasTwoRealAndTwoToThreeScamStories() {
		for (Conversation base : scenario.conversations()) {
			// Ngày 2, 3 rút từ kho riêng (DayPlanner); ở đây chỉ xét các cuộc của Ngày 1.
			if (!base.scored() || !base.onDay(1)) {
				continue;
			}
			Set<String> real = new HashSet<>();
			Set<String> scam = new HashSet<>();
			for (GameSetup game : games) {
				ConversationSetup setup = game.conversation(base.code());
				(setup.scam() ? scam : real).add(setup.story());
			}
			assertThat(real).as(base.code() + " bản thật").hasSize(2);
			assertThat(scam).as(base.code() + " bản lừa").hasSizeBetween(2, 3);
		}
	}

	/**
	 * Nhãn "số lạ" hay "trong danh bạ" không được nói trước bản nào: ở mỗi nhãn, tỉ lệ lừa phải ở khoảng giữa, và hai
	 * nhãn chênh nhau không nhiều. Người gửi có cả hai nhãn thì nhãn nào cũng phải có lúc là thật, có lúc là lừa.
	 */
	@Test
	void sourceLabelIsNotATell() {
		Map<String, int[]> bySource = new HashMap<>();
		Map<String, Set<String>> perSender = new HashMap<>();
		for (GameSetup game : games) {
			for (ConversationSetup setup : game.conversations().values()) {
				Conversation c = setup.definition();
				if (!c.scored() || !c.onDay(1)) {
					continue;
				}
				String source = c.source().name();
				int[] count = bySource.computeIfAbsent(source, k -> new int[2]);
				count[setup.scam() ? 1 : 0]++;
				perSender.computeIfAbsent(c.code(), k -> new HashSet<>()).add(source + (setup.scam() ? "/LUA" : "/THAT"));
			}
		}
		assertThat(bySource).containsOnlyKeys("DANH_BA", "SO_LA");
		double contact = scamRate(bySource.get("DANH_BA"));
		double stranger = scamRate(bySource.get("SO_LA"));
		assertThat(contact).as("tỉ lệ lừa ở nhãn danh bạ").isBetween(0.25, 0.75);
		assertThat(stranger).as("tỉ lệ lừa ở nhãn số lạ").isBetween(0.25, 0.75);
		assertThat(Math.abs(contact - stranger)).as("chênh lệch giữa hai nhãn").isLessThan(0.2);
		for (var entry : perSender.entrySet()) {
			Set<String> seen = entry.getValue();
			for (String source : List.of("DANH_BA", "SO_LA")) {
				if (seen.contains(source + "/THAT") || seen.contains(source + "/LUA")) {
					assertThat(seen).as(entry.getKey() + " " + source).contains(source + "/THAT", source + "/LUA");
				}
			}
		}
	}

	@Test
	void optimalPathExistsForEveryScoredConversation() throws Exception {
		TimeRules rules = timeRules();
		String home = scenario.places().get(0).code();
		for (GameSetup game : games.subList(0, 100)) {
			for (ConversationSetup setup : game.conversations().values()) {
				OptimalPath.Result result = OptimalPath.compute(scenario, setup, rules, home);
				String label = "seed " + game.seed() + " " + setup.code() + "/" + setup.story();
				if (!setup.definition().scored()) {
					assertThat(result).as(label).isNull();
					continue;
				}
				assertThat(result.verification()).as(label).isNotBlank();
				assertThat(result.minutes()).as(label).isBetween(0, 60);
				assertThat(result.decision()).as(label).isNotBlank();
			}
		}
	}

	private static double scamRate(int[] count) {
		return count[1] / (double) (count[0] + count[1]);
	}

	private static TimeRules timeRules() throws Exception {
		Properties properties = new Properties();
		try (InputStream in = StoryVarietyTest.class.getResourceAsStream("/application.properties")) {
			properties.load(in);
		}
		return new Binder(new MapConfigurationPropertySource(properties)).bind("game.time", TimeRules.class).get();
	}
}
