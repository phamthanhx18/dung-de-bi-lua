package vn.dungdebilua.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import vn.dungdebilua.roleplay.RoleplayService;
import vn.dungdebilua.scoring.Title;

class TeaseRulesTest {

	private final TeaseRules rules = new TeaseRules(25, "ngu,đần,béo", "vietcombank,momo,mb bank");

	@Test
	void acceptsShortFriendlyLine() {
		assertThat(rules.problem("Bạn bấm Chờ nhiều tới mức đồng hồ cũng muốn xin nghỉ phép.")).isNull();
	}

	@Test
	void rejectsLongInsultingOrBrandedLines() {
		assertThat(rules.problem("một ".repeat(26))).contains("25");
		assertThat(rules.problem("Bạn ngu quá")).contains("xúc phạm");
		// So nguyên từ: "nguồn" không phải "ngu".
		assertThat(rules.problem("Bạn kiểm tra đúng nguồn")).isNull();
		assertThat(rules.problem("Chuyển qua Vietcombank nhanh thế")).contains("tổ chức");
		assertThat(rules.problem("Ví MoMo cũng phải nể")).contains("tổ chức");
		assertThat(rules.problem("Mở app MB-Bank liền")).contains("tổ chức");
		assertThat(rules.problem("hai\ndòng")).isNotNull();
	}

	@Test
	void everyTitleHasThreeValidFallbacksAToneAndASeriousLine() throws Exception {
		TeaseRules real = new TeaseRules(40, "ngu,đần", "vietcombank,momo");
		TitleTexts texts = new TitleTexts(real);
		for (Title title : Title.values()) {
			assertThat(texts.fallbacks(title)).hasSize(TitleTexts.FALLBACK_COUNT);
			assertThat(texts.seriousLine(title)).isNotBlank();
			assertThat(texts.tone(title)).isNotBlank();
		}
		// Ở ẩn cả ngày: câu dự phòng nào cũng nêu việc đã bỏ lỡ.
		assertThat(texts.fallbacks(Title.HERMIT)).allSatisfy(line -> assertThat(line).contains(TitleTexts.MISSED_TASKS));
		// Nạn nhân và Suýt dính: không phải lỗi của bạn, gọi ngân hàng khóa giao dịch, trình báo.
		for (Title title : List.of(Title.SCAMMED, Title.CLOSE_CALL)) {
			assertThat(texts.seriousLine(title)).contains("không phải lỗi của bạn").contains("khóa giao dịch")
					.contains("trình báo");
		}
	}

	@Test
	void readsHiddenIntentLineAndKeepsItOutOfBubbles() {
		String raw = "Ừ quỹ lớp đó bạn\nChuyển giúp mình nha\n# Ý đồ: Khang hỏi lại, tỏ ra vội để ép | Dấu hiệu: [DH_GAP], DH_LA";
		RoleplayService.Reply reply = RoleplayService.parseMeta(raw, List.of("Ừ quỹ lớp đó bạn", "Chuyển giúp mình nha"));
		assertThat(reply.intent()).isEqualTo("Khang hỏi lại, tỏ ra vội để ép");
		assertThat(reply.signs()).isEqualTo(Set.of("DH_GAP", "DH_LA"));
		assertThat(RoleplayService.splitBubbles(raw)).containsExactly("Ừ quỹ lớp đó bạn", "Chuyển giúp mình nha");
		assertThat(RoleplayService.parseMeta("Ừ\n# Ý đồ: chờ | Dấu hiệu: KHONG", List.of("Ừ")).signs()).isEmpty();
	}
}
