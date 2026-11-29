package vn.dungdebilua.roleplay;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class ConversationCloseTest {

	@Test
	void repeatIgnoresCaseAndPunctuation() {
		List<String> said = List.of("Ừ con, mẹ đi làm đây.");
		assertThat(TextSimilarity.repeats(List.of("ừ con mẹ đi làm đây!!"), said)).isTrue();
		assertThat(TextSimilarity.repeats(List.of("Ừ con, mẹ đi làm đây nha"), said)).isTrue();
		assertThat(TextSimilarity.repeats(List.of("Tối nay con nhớ ăn cơm đúng giờ"), said)).isFalse();
	}

	@Test
	void readsJsonReplyWithEndFlagAndHiddenNote() {
		RoleplayService.Reply reply = RoleplayService.parseOutput(
				"{\"reply\":[\"Ừ con\",\"Mẹ đi làm đây\"],\"end_conversation\":true,"
						+ "\"note\":\"# Ý đồ: chờ | Dấu hiệu: [GAP_GAP]\"}");
		assertThat(reply.bubbles()).containsExactly("Ừ con", "Mẹ đi làm đây");
		assertThat(reply.endConversation()).isTrue();
		assertThat(reply.intent()).isEqualTo("chờ");
		assertThat(reply.signs()).containsExactly("GAP_GAP");
	}

	@Test
	void plainTextReplyStillWorks() {
		RoleplayService.Reply reply = RoleplayService.parseOutput("Ừ con\n# Ý đồ: chờ | Dấu hiệu: KHONG");
		assertThat(reply.bubbles()).containsExactly("Ừ con");
		assertThat(reply.endConversation()).isFalse();
	}
}
