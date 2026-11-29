package vn.dungdebilua.roleplay;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import vn.dungdebilua.game.GameGenerator;
import vn.dungdebilua.game.GameSetup;
import vn.dungdebilua.llm.LlmClient;
import vn.dungdebilua.llm.LlmException;
import vn.dungdebilua.llm.LlmProperties;
import vn.dungdebilua.llm.LlmRequest;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.ScenarioLoader;
import vn.dungdebilua.scenario.Scenarios;
import vn.dungdebilua.session.GameSession;
import vn.dungdebilua.session.GameSession.Author;

/** Giảm độ trễ: đọc lời đáp đang stream, cứu lời đáp bị cắt, câu dự phòng khi AI lỗi, tóm tắt lịch sử dài. */
class FastReplyTest {

	private final DayScenario scenario = ScenarioLoader.load("khang");
	private final GameSetup game = GameGenerator.generate(scenario, 7);

	@Test
	void readsBubblesWhileTheReplyIsStillBeingWritten() {
		PartialReply partial = PartialReply.of("{\"reply\": [\"Chào con\", \"Mai mẹ gửi đồ nh");
		assertThat(partial.complete()).containsExactly("Chào con");
		assertThat(partial.partial()).isEqualTo("Mai mẹ gửi đồ nh");
		assertThat(partial.all()).containsExactly("Chào con", "Mai mẹ gửi đồ nh");

		assertThat(PartialReply.of("{\"reply\":[\"a \\\"b\\\" c\\u0041\"]").complete()).containsExactly("a \"b\" cA");
		assertThat(PartialReply.of("{\"rep").found()).isFalse();
		// Dấu thoát còn dở ở cuối: chưa đưa ra.
		assertThat(PartialReply.of("{\"reply\":[\"xin chào\\").partial()).isEqualTo("xin chào");
	}

	@Test
	void keepsFinishedBubblesWhenTheTokenLimitCutsTheReply() {
		RoleplayService.Reply reply = RoleplayService.parseOutput("{\"reply\":[\"Một câu.\",\"Hai câu dang d");
		assertThat(reply.bubbles()).containsExactly("Một câu.");
	}

	@Test
	void usesAScriptLineWhenEveryProviderFails() {
		LlmClient broken = new LlmClient() {

			@Override
			public String name() {
				return "hỏng";
			}

			@Override
			public boolean isConfigured() {
				return true;
			}

			@Override
			public String complete(LlmRequest request) {
				throw new LlmException("quá hạn 8 giây");
			}
		};
		RoleplayService.Reply reply = service(broken).reply(game, game.definition("ME"), List.of(), "Dạ con dậy rồi",
				1, List.of());
		assertThat(reply.bubbles()).hasSize(1);
		assertThat(reply.bubbles().get(0)).isNotBlank();
	}

	@Test
	void streamsAFilteredPreviewAndPutsTheChangingPartAfterTheHistory() {
		AtomicInteger calls = new AtomicInteger();
		List<LlmRequest> seen = new ArrayList<>();
		LlmClient streaming = new LlmClient() {

			@Override
			public String name() {
				return "stream";
			}

			@Override
			public boolean isConfigured() {
				return true;
			}

			@Override
			public String complete(LlmRequest request) {
				return stream(request, text -> {
				});
			}

			@Override
			public String stream(LlmRequest request, java.util.function.Consumer<String> onText) {
				calls.incrementAndGet();
				seen.add(request);
				String full = "{\"reply\":[\"Con ăn sáng chưa\",\"Nhớ mặc ấm nha\"],\"end_conversation\":false,\"note\":\"\"}";
				for (int end = 3; end < full.length(); end += 3) {
					onText.accept(full.substring(0, end));
				}
				onText.accept(full);
				return full;
			}
		};
		List<List<String>> previews = new ArrayList<>();
		ReplySink sink = new ReplySink() {

			@Override
			public void preview(List<String> bubbles) {
				previews.add(bubbles);
			}

			@Override
			public void reset() {
				previews.clear();
			}
		};
		RoleplayService.Reply reply = service(streaming).reply(game, game.definition("ME"), List.of(), "Dạ con dậy rồi",
				1, List.of("Ghi chú lượt này"), PromptDay.plain(scenario.context().weekday()), sink);
		assertThat(reply.bubbles()).containsExactly("Con ăn sáng chưa", "Nhớ mặc ấm nha");
		assertThat(previews).isNotEmpty();
		assertThat(previews.get(previews.size() - 1)).containsExactly("Con ăn sáng chưa", "Nhớ mặc ấm nha");
		// Chữ hiện dần: có lúc chỉ mới một phần câu đầu.
		assertThat(previews.get(0)).hasSize(1);
		// Phần cố định không chứa ghi chú của lượt; ghi chú nằm ở phần đổi theo lượt.
		LlmRequest request = seen.get(0);
		assertThat(request.system()).doesNotContain("Ghi chú lượt này").contains("QUY TẮC TRẢ LỜI");
		assertThat(request.context()).contains("Ghi chú lượt này").contains("Bạn đang ở bước");
		assertThat(request.maxTokens()).isEqualTo(150);
	}

	@Test
	void previewNeverShowsOutOfCharacterText() {
		LlmClient refusing = new LlmClient() {

			@Override
			public String name() {
				return "từ chối";
			}

			@Override
			public boolean isConfigured() {
				return true;
			}

			@Override
			public String complete(LlmRequest request) {
				return stream(request, text -> {
				});
			}

			@Override
			public String stream(LlmRequest request, java.util.function.Consumer<String> onText) {
				String full = "{\"reply\":[\"Xin lỗi, đây là trò chơi nên mình\"],\"end_conversation\":false,\"note\":\"\"}";
				for (int end = 1; end <= full.length(); end++) {
					onText.accept(full.substring(0, end));
				}
				return full;
			}
		};
		List<String> shown = new ArrayList<>();
		ReplySink sink = new ReplySink() {

			@Override
			public void preview(List<String> bubbles) {
				shown.add(String.join("|", bubbles));
			}

			@Override
			public void reset() {
				shown.add("RESET");
			}
		};
		service(refusing).reply(game, game.definition("ME"), List.of(), "Mẹ ơi", 1, List.of(),
				PromptDay.plain(scenario.context().weekday()), sink);
		assertThat(shown).noneMatch(text -> text.toLowerCase().contains("trò chơi"));
		assertThat(shown).contains("RESET");
	}

	@Test
	void summarisesTurnsOlderThanTheLastTwelve() {
		List<GameSession.Message> history = new ArrayList<>();
		for (int i = 1; i <= 15; i++) {
			history.add(new GameSession.Message(Author.PLAYER, "hỏi " + i, i, null));
			history.add(new GameSession.Message(Author.SENDER, "đáp " + i, i, null));
		}
		RoleplayService.History prepared = RoleplayService.toLlmHistory(history, "hỏi 16");
		assertThat(prepared.summary()).contains("hỏi 1\n").contains("đáp 4").doesNotContain("hỏi 5\n");
		long playerTurns = prepared.messages().stream().filter(LlmRequest.Message::fromUser).count();
		assertThat(playerTurns).isEqualTo(RoleplayService.RECENT_TURNS);
		assertThat(prepared.messages().get(prepared.messages().size() - 1).content()).isEqualTo("hỏi 16");

		assertThat(RoleplayService.toLlmHistory(history.subList(0, 8), "x").summary()).isNull();
	}

	private RoleplayService service(LlmClient llm) {
		LlmProperties.Role role = new LlmProperties.Role("", 150);
		LlmProperties.Provider provider = new LlmProperties.Provider("", "", "http://localhost", "");
		return new RoleplayService(llm, new LlmProperties("fake", role, role, 8, provider, provider),
				new Scenarios(scenario));
	}
}
