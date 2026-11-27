package vn.dungdebilua.scenario;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


/** Mỗi nhân vật chơi được: ghép với chung.json, đọc được và qua mọi kiểm tra kịch bản. */
class CharacterScenariosTest {

	@ParameterizedTest
	@ValueSource(strings = { "khang", "vy", "han" })
	void everyCharacterLoadsAndPassesTheValidator(String code) throws Exception {
		DayScenario scenario = ScenarioLoader.fromTree(ScenarioLoader.composed(code));
		List<String> errors = new ArrayList<>(ScenarioValidator.validate(scenario));
		assertThat(errors).as(code + " có " + errors.size() + " lỗi:\n- " + String.join("\n- ", errors)).isEmpty();
		assertThat(scenario.character().params()).containsKey("TEN");
	}
}
