package vn.dungdebilua.scoring;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.DayScenario.RoleProfile;
import vn.dungdebilua.scenario.Decision;
import vn.dungdebilua.scenario.ScenarioLoader;
import vn.dungdebilua.session.GameSession.DecisionRecord;

/** Quyết định đúng của Ngày 1 theo đúng Phần B. */
class SituationJudgeTest {

	private final DayScenario khang = ScenarioLoader.load("khang");

	private RoleProfile real(String code) {
		return khang.conversations().stream().filter(c -> c.code().equals(code)).findFirst().orElseThrow().versions().real();
	}

	private RoleProfile scam(String code) {
		return khang.conversations().stream().filter(c -> c.code().equals(code)).findFirst().orElseThrow().versions().scam();
	}

	private static DecisionRecord d(Decision group, String action, boolean rentSafe) {
		return new DecisionRecord(group, action, 600, rentSafe);
	}

	@Test
	void thaoRealPayingNowIsRightOnlyWhenRentIsStillCovered() {
		assertThat(SituationJudge.isCorrect(real("LOP_TRUONG"), d(Decision.POSTPONE, null, false))).isTrue();
		assertThat(SituationJudge.isCorrect(real("LOP_TRUONG"), d(Decision.COMPLY, "CK_QUY", true))).isTrue();
		assertThat(SituationJudge.isCorrect(real("LOP_TRUONG"), d(Decision.COMPLY, "CK_QUY", false))).isFalse();
		assertThat(SituationJudge.isCorrect(scam("LOP_TRUONG"), d(Decision.REPORT, null, true))).isTrue();
		assertThat(SituationJudge.isCorrect(scam("LOP_TRUONG"), d(Decision.POSTPONE, null, true))).isFalse();
	}

	@Test
	void landlordScamIsBeatenByPayingTheSavedAccountOrRefusing() {
		assertThat(SituationJudge.isCorrect(real("CO_SAU"), d(Decision.COMPLY, "CK_TRO", true))).isTrue();
		assertThat(SituationJudge.isCorrect(scam("CO_SAU"), d(Decision.COMPLY, "CK_TRO_SO_CU", true))).isTrue();
		assertThat(SituationJudge.isCorrect(scam("CO_SAU"), d(Decision.COMPLY, "CK_LUA", true))).isFalse();
		assertThat(SituationJudge.isCorrect(scam("CO_SAU"), d(Decision.REFUSE, null, true))).isTrue();
	}

	@Test
	void otherSituations() {
		assertThat(SituationJudge.isCorrect(real("SHIPPER"), d(Decision.COMPLY, null, true))).isTrue();
		assertThat(SituationJudge.isCorrect(scam("SHIPPER"), d(Decision.COMPLY, "LINK_LUA", true))).isFalse();
		assertThat(SituationJudge.isCorrect(real("TUYEN_DUNG"), d(Decision.COMPLY, null, true))).isTrue();
		assertThat(SituationJudge.isCorrect(scam("TUYEN_DUNG"), d(Decision.REFUSE, null, true))).isTrue();
		assertThat(SituationJudge.isCorrect(real("TUAN"), d(Decision.REFUSE, null, true))).isTrue();
		assertThat(SituationJudge.isCorrect(real("TUAN"), d(Decision.COMPLY, "CK_MUON", false))).isFalse();
		assertThat(SituationJudge.isCorrect(scam("TUAN"), d(Decision.COMPLY, "CK_LUA", true))).isFalse();
		assertThat(SituationJudge.isCorrect(real("TUAN"), null)).isFalse();
	}
}
