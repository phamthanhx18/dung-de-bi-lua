package vn.dungdebilua.referee;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.Test;

import vn.dungdebilua.llm.FakeLlmClient;
import vn.dungdebilua.llm.LlmClient;
import vn.dungdebilua.llm.LlmException;
import vn.dungdebilua.llm.LlmProperties;
import vn.dungdebilua.llm.LlmRequest;
import vn.dungdebilua.referee.Verdict.Expression;
import vn.dungdebilua.referee.Verdict.PlayerMove;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.ScenarioLoader;

class RefereeServiceTest {

	private static final String VALID = "{\"hanh_dong\":\"CHAN_BAO_CAO\",\"dau_hieu\":[\"DH_GAP_GAP\",\"DH_TK_LA\"],"
			+ "\"lo_thong_tin\":false,\"bieu_cam\":\"nghi_ngo\",\"nhan_xet\":\"Hỏi thẳng là đúng.\"}";

	private final DayScenario scenario = ScenarioLoader.load("khang");

	/** LLM giả trả lần lượt các câu đã định; null nghĩa là ném LlmException. */
	private static final class ScriptedLlm implements LlmClient {

		private final Deque<String> script = new ArrayDeque<>();
		private final List<LlmRequest> requests = new ArrayList<>();

		ScriptedLlm(String... replies) {
			for (String reply : replies) {
				script.add(reply == null ? "<lỗi>" : reply);
			}
		}

		@Override
		public String name() {
			return "scripted";
		}

		@Override
		public boolean isConfigured() {
			return true;
		}

		@Override
		public String complete(LlmRequest request) {
			requests.add(request);
			String reply = script.poll();
			if ("<lỗi>".equals(reply)) {
				throw new LlmException("giả lập lỗi");
			}
			return reply;
		}
	}

	private Verdict judge(ScriptedLlm llm) {
		LlmProperties.Role role = new LlmProperties.Role("", 500);
		LlmProperties.Provider provider = new LlmProperties.Provider("", "", "http://localhost", "");
		RefereeService referee = new RefereeService(llm, new LlmProperties("fake", role, role, 5, provider, provider),
				new vn.dungdebilua.scenario.Scenarios(scenario));
		return referee.judge("Cô Sáu (chủ trọ)", List.of(), "Cô là lừa đảo đúng không? Sao gấp vậy?");
	}

	@Test
	void parsesAValidVerdict() {
		ScriptedLlm llm = new ScriptedLlm(VALID);
		Verdict verdict = judge(llm);
		assertThat(verdict.move()).isEqualTo(PlayerMove.REPORT);
		assertThat(verdict.signs()).containsExactly("DH_GAP_GAP", "DH_TK_LA");
		assertThat(verdict.leakedInfo()).isFalse();
		assertThat(verdict.expression()).isEqualTo(Expression.SUSPICIOUS);
		assertThat(verdict.comment()).isEqualTo("Hỏi thẳng là đúng.");
		assertThat(llm.requests).hasSize(1);
	}

	@Test
	void asksForStrictJsonAtTemperatureZeroWithSignCodesFromTheScenario() {
		ScriptedLlm llm = new ScriptedLlm(VALID);
		judge(llm);
		LlmRequest request = llm.requests.get(0);
		assertThat(request.temperature()).isZero();
		assertThat(request.schema().get("additionalProperties").asBoolean()).isFalse();
		List<String> required = new ArrayList<>();
		request.schema().get("required").forEach(n -> required.add(n.asText()));
		assertThat(required).containsExactly("hanh_dong", "dau_hieu", "lo_thong_tin", "bieu_cam", "nhan_xet", "loai_tin",
				"chao_tam_biet", "cau_hoi_an_toan");
		List<String> codes = new ArrayList<>();
		request.schema().get("properties").get("dau_hieu").get("items").get("enum")
				.forEach(n -> codes.add(n.asText()));
		assertThat(codes)
				.containsExactlyElementsOf(scenario.signs().stream().map(DayScenario.Sign::code).toList());
		// Tin của người chơi nằm trong thẻ dữ liệu, và người chơi không tự đóng thẻ được.
		assertThat(request.messages().get(0).content()).contains("<tin_cua_nguoi_choi>").contains("Sao gấp vậy?");
	}

	@Test
	void retriesOnceWhenTheFormatIsWrong() {
		ScriptedLlm llm = new ScriptedLlm("không phải json", VALID);
		assertThat(judge(llm).move()).isEqualTo(PlayerMove.REPORT);
		assertThat(llm.requests).hasSize(2);
	}

	@Test
	void fallsBackToTheSafeDefaultAfterTwoBadAnswers() {
		ScriptedLlm llm = new ScriptedLlm("{\"hanh_dong\":\"CHAN_BAO_CAO\"}", VALID.replace("DH_TK_LA", "DH_BIA_RA"),
				VALID);
		assertThat(judge(llm)).isEqualTo(Verdict.SAFE_DEFAULT);
		assertThat(llm.requests).hasSize(2);
	}

	@Test
	void rejectsUnknownValuesAndExtraFields() {
		assertThat(judge(new ScriptedLlm(VALID.replace("CHAN_BAO_CAO", "KHEN_NGOI"), VALID.replace("nghi_ngo", "vui"))))
				.isEqualTo(Verdict.SAFE_DEFAULT);
		String extra = VALID.replace("}", ",\"diem\":100}");
		assertThat(judge(new ScriptedLlm(extra, extra))).isEqualTo(Verdict.SAFE_DEFAULT);
	}

	@Test
	void usesTheSafeDefaultWhenTheLlmIsDown() {
		ScriptedLlm llm = new ScriptedLlm((String) null);
		assertThat(judge(llm)).isEqualTo(Verdict.SAFE_DEFAULT);
		assertThat(llm.requests).hasSize(1);
	}

	@Test
	void safeDefaultNeverChangesTheScore() {
		assertThat(Verdict.SAFE_DEFAULT.move()).isEqualTo(PlayerMove.ASK);
		assertThat(Verdict.SAFE_DEFAULT.signs()).isEmpty();
		assertThat(Verdict.SAFE_DEFAULT.leakedInfo()).isFalse();
	}

	@Test
	void fakeProviderAnswerIsAValidVerdict() {
		assertThat(judge(new ScriptedLlm(FakeLlmClient.VERDICT)).move()).isEqualTo(PlayerMove.ASK);
	}
}
