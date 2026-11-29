package vn.dungdebilua.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import vn.dungdebilua.llm.LlmClient;
import vn.dungdebilua.llm.LlmRequest;
import vn.dungdebilua.scoring.Title;

/** Lời nhận xét chính: mâu thuẫn với sự kiện thì viết lại một lần, lần hai vẫn sai thì dùng câu dự phòng. */
class TeaseWriterTest {

	/** AI giả: viết theo danh sách lines, đối chiếu theo danh sách verdicts (true là mâu thuẫn). */
	private static final class ScriptedLlm implements LlmClient {
		final List<String> lines;
		final List<Boolean> verdicts;
		final List<LlmRequest> calls = new ArrayList<>();
		int written;
		int checked;

		ScriptedLlm(List<String> lines, List<Boolean> verdicts) {
			this.lines = lines;
			this.verdicts = verdicts;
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
			calls.add(request);
			if (TeaseWriter.CHECK_SCHEMA.equals(request.schemaName())) {
				return "{\"mau_thuan\": " + verdicts.get(checked++) + ", \"ly_do\": \"thử\"}";
			}
			return lines.get(written++);
		}
	}

	private static TeaseWriter writer(ScriptedLlm llm) throws Exception {
		TeaseRules rules = new TeaseRules(40, "ngu,đần", "vietcombank,momo");
		return new TeaseWriter(llm, rules, new TitleTexts(rules));
	}

	private static final TeaseWriter.Input HERMIT = new TeaseWriter.Input(Title.HERMIT,
			List.of("Việc bắt buộc “Trả lời Mẹ”: bỏ lỡ", "Việc bắt buộc “Đóng tiền trọ cho cô Sáu”: bỏ lỡ"), 1,
			List.of("Trả lời Mẹ", "Đóng tiền trọ cho cô Sáu"), null);

	@Test
	void keepsALineThatMatchesTheEvents() throws Exception {
		ScriptedLlm llm = new ScriptedLlm(List.of("Cả ngày bạn bỏ lỡ việc trả lời Mẹ và tiền trọ."), List.of(false));
		assertThat(writer(llm).write(HERMIT, new Random(1))).isEqualTo("Cả ngày bạn bỏ lỡ việc trả lời Mẹ và tiền trọ.");
		// Lời nhắc có giọng của nhãn và sự kiện thật.
		assertThat(llm.calls.get(0).system()).contains("Ở ẩn cả ngày").contains("Giọng:");
		assertThat(llm.calls.get(0).messages().get(0).content()).contains("Đóng tiền trọ cho cô Sáu");
	}

	@Test
	void rewritesOnceThenFallsBackWhenTheRemarkContradictsTheEvents() throws Exception {
		ScriptedLlm llm = new ScriptedLlm(List.of("Bạn kiểm chứng rất kỹ.", "Bạn chặn kẻ lừa thật nhanh."),
				List.of(true, true));
		String line = writer(llm).write(HERMIT, new Random(1));
		assertThat(llm.written).isEqualTo(2);
		assertThat(llm.checked).isEqualTo(2);
		// Câu dự phòng của Ở ẩn cả ngày, đã điền đúng việc bỏ lỡ.
		assertThat(line).contains("“Trả lời Mẹ”").contains("“Đóng tiền trọ cho cô Sáu”")
				.doesNotContain(TitleTexts.MISSED_TASKS);
	}

	@Test
	void secondTryCanPass() throws Exception {
		ScriptedLlm llm = new ScriptedLlm(List.of("Bạn kiểm chứng rất kỹ.", "Bạn để lỡ cả việc trả lời Mẹ lẫn tiền trọ."),
				List.of(true, false));
		assertThat(writer(llm).write(HERMIT, new Random(1))).isEqualTo("Bạn để lỡ cả việc trả lời Mẹ lẫn tiền trọ.");
	}
}
