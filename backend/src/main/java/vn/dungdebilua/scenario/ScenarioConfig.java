package vn.dungdebilua.scenario;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ScenarioConfig {

	/** game.characters: mã các nhân vật chơi được, theo thứ tự hiện ở màn chọn; nhân vật đầu là mặc định. */
	@Bean
	Scenarios scenarios(@Value("${game.characters:khang,vy,han}") List<String> codes) {
		return new Scenarios(codes);
	}

	/** Kịch bản của nhân vật mặc định; chỉ để test và công cụ đọc. Dịch vụ trong ván dùng Scenarios.current(). */
	@Bean
	DayScenario defaultScenario(Scenarios scenarios) {
		return scenarios.get(scenarios.fallback());
	}
}
