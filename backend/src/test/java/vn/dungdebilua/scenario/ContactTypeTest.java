package vn.dungdebilua.scenario;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import vn.dungdebilua.scenario.DayScenario.ContactType;
import vn.dungdebilua.scenario.DayScenario.Conversation;

/** Trạng thái đầu khung chat theo loại liên lạc, không theo thật hay lừa. */
class ContactTypeTest {

	private final DayScenario khang = ScenarioLoader.load("khang");

	@Test
	void contactTypeFollowsHowTheSenderReachesYou() {
		assertThat(type(khang, "ME")).isEqualTo(ContactType.SAVED);
		assertThat(type(khang, "TUYEN_DUNG")).isEqualTo(ContactType.UNKNOWN);
		assertThat(type(khang, "HOAN_TIEN")).isEqualTo(ContactType.BUSINESS);
		assertThat(type(khang, "SHIPPER")).isEqualTo(ContactType.CALL);
		assertThat(type(ScenarioLoader.load("vy"), "HOAN_PHI")).isEqualTo(ContactType.BUSINESS);
		assertThat(type(ScenarioLoader.load("han"), "NHA_MANG")).isEqualTo(ContactType.BUSINESS);
	}

	@Test
	void realAndScamVersionsOfOneStoryShareTheContactType() {
		for (Conversation story : find(khang, "LOP_TRUONG").stories()) {
			ContactType expected = story.source() == DayScenario.Source.DANH_BA ? ContactType.SAVED : ContactType.UNKNOWN;
			assertThat(story.contactType()).as(story.storyCode()).isEqualTo(expected);
		}
	}

	private static ContactType type(DayScenario scenario, String code) {
		return find(scenario, code).stories().get(0).contactType();
	}

	private static Conversation find(DayScenario scenario, String code) {
		return scenario.conversations().stream().filter(c -> c.code().equals(code)).findFirst().orElseThrow();
	}
}
