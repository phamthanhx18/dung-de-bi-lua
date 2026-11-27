package vn.dungdebilua.scoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.Test;

import vn.dungdebilua.api.ApiException;
import vn.dungdebilua.leaderboard.NicknamePolicy;

class RankRulesTest {

	private static final RankRules RULES = new RankRules(40, 40, 20, 10, 5, 5, 10, 10, 30, 1, 50, 30, 1.2,
			Map.of(1, 1.0, 2, 1.3, 3, 1.6), 20, "Asia/Ho_Chi_Minh", 3);

	@Test
	void efficiencyLosesFivePerTenMinutesOverTheOptimalPathAndNeverGoesNegative() {
		assertThat(RULES.efficiency(5, 10)).isEqualTo(20);
		assertThat(RULES.efficiency(10, 10)).isEqualTo(20);
		assertThat(RULES.efficiency(19, 10)).isEqualTo(20);
		assertThat(RULES.efficiency(20, 10)).isEqualTo(15);
		assertThat(RULES.efficiency(45, 10)).isEqualTo(5);
		assertThat(RULES.efficiency(200, 10)).isZero();
		assertThat(RULES.validate()).isEmpty();
		assertThat(RULES.difficulty(3)).isEqualTo(1.6);
	}

	@Test
	void nicknamePolicyFoldsDiacriticsBeforeCheckingBannedWords() {
		var policy = new NicknamePolicy(2, 16, "lon,du ma,admin");
		assertThat(policy.validate("  Minh   Khang ")).isEqualTo("Minh Khang");
		assertThat(policy.validate("Long 99")).isEqualTo("Long 99");
		assertThatThrownBy(() -> policy.validate("Đụ Má")).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> policy.validate("Mr ADMIN")).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> policy.validate("SuperAdmin")).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> policy.validate("Khang@1")).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> policy.validate("K")).isInstanceOf(ApiException.class);
	}
}
