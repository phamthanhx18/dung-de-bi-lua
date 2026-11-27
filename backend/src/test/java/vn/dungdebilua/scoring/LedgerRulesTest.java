package vn.dungdebilua.scoring;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LedgerRulesTest {

	private final LedgerRules rules = new LedgerRules(40, 40, 10, -5, -15, -30, 3, 5, 20, 30, 15, 5, 90);

	@Test
	void fastAndRightEarnsTheBonusButRushingNeverDoes() {
		assertThat(rules.speed(40, 45, true)).isEqualTo(20);
		// Nhanh mà thiếu bằng chứng hoặc sai: không được điểm tốc độ.
		assertThat(rules.speed(10, 45, false)).isZero();
	}

	@Test
	void slowerThanTheMarkLosesFivePerFullFifteenMinutesWhetherRightOrWrong() {
		assertThat(rules.speed(52, 45, true)).isZero();
		assertThat(rules.speed(60, 45, true)).isEqualTo(-5);
		assertThat(rules.speed(76, 45, false)).isEqualTo(-10);
	}

	@Test
	void defaultsAreValid() {
		assertThat(rules.validate()).isEmpty();
	}
}
