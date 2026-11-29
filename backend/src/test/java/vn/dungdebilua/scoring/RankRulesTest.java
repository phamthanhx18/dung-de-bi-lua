package vn.dungdebilua.scoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.Test;

import vn.dungdebilua.api.ApiException;
import vn.dungdebilua.leaderboard.NicknamePolicy;

class RankRulesTest {

	private static final RankRules RULES = new RankRules(Map.of(1, 1.0, 2, 1.3, 3, 1.6), 20, "Asia/Ho_Chi_Minh", 3);
	private static final GradeRules GRADE = new GradeRules(60, 40, -50, -30, -50, 20, 0, -20, 3, 0.5, 0.85, 0.65, 0.45,
			0.25);

	@Test
	void labelsFollowTheRatioThresholds() {
		assertThat(RULES.validate()).isEmpty();
		assertThat(RULES.difficulty(3)).isEqualTo(1.6);
		assertThat(GRADE.validate()).isEmpty();
		assertThat(GRADE.situationMax()).isEqualTo(100);
		assertThat(GRADE.byRatio(1.0)).isEqualTo(Title.DETECTIVE);
		assertThat(GRADE.byRatio(0.85)).isEqualTo(Title.DETECTIVE);
		assertThat(GRADE.byRatio(0.84)).isEqualTo(Title.CLEAR_HEADED);
		assertThat(GRADE.byRatio(0.65)).isEqualTo(Title.CLEAR_HEADED);
		assertThat(GRADE.byRatio(0.5)).isEqualTo(Title.ALERT_ENOUGH);
		assertThat(GRADE.byRatio(0.3)).isEqualTo(Title.CLOSE_CALL);
		assertThat(GRADE.byRatio(0.1)).isEqualTo(Title.EASY_PREY);
		// Mốc không giảm dần là cấu hình sai.
		assertThat(new GradeRules(60, 40, -50, -30, -50, 20, 0, -20, 3, 0.5, 0.6, 0.65, 0.45, 0.25).validate()).isNotEmpty();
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
