package vn.dungdebilua.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import vn.dungdebilua.session.GameSession;
import vn.dungdebilua.game.GameClock;
import vn.dungdebilua.leaderboard.GameResult;
import vn.dungdebilua.leaderboard.GameResultRepository;
import vn.dungdebilua.game.FactValue;
import vn.dungdebilua.game.GameGenerator;
import vn.dungdebilua.game.GameSetup;
import vn.dungdebilua.game.MutableClock;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scoring.ScoreType;

/** Chạy cả ứng dụng với nhà cung cấp LLM giả: kiểm tra luồng chơi, hậu quả do code quyết định, và không lộ dữ kiện ẩn. */
@SpringBootTest(properties = { "llm.provider=fake", "game.allow-seed=true", "ratelimit.ip.per-minute=100000",
		"ratelimit.ip.starts-per-hour=100000", "ratelimit.session.messages-per-minute=100000",
		"game.session.disconnect-seconds=1000000000",
		"spring.datasource.url=jdbc:h2:mem:game-api;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1" })
@AutoConfigureMockMvc
class GameApiTest {

	/** Tên trường của GameSetup; không được xuất hiện trong bất kỳ phản hồi nào lúc đang chơi. */
	private static final List<String> HIDDEN_FIELDS = List.of("\"scam\"", "\"truth\"", "\"knownFacts\"",
			"\"wrongGuesses\"", "\"signs\"", "\"openPaths\"", "\"ownValues\"", "\"seed\"", "\"identity\"",
			"\"intent\"", "\"replay\"", "\"tease\"", "FakeLlmClient.INTENT");

	@Autowired
	private MockMvc mvc;
	@Autowired
	private ObjectMapper json;
	@Autowired
	private DayScenario scenario;
	@Autowired
	private MutableClock clock;
	@Autowired
	private GameResultRepository results;
	@Autowired
	private vn.dungdebilua.session.GameSessionStore sessionStore;
	@Autowired
	private vn.dungdebilua.leaderboard.GameAbandonRepository abandons;
	@Autowired
	private GameService games;
	@Autowired
	private vn.dungdebilua.leaderboard.LeaderboardService leaderboardService;

	/** Giờ thật chỉ trôi khi test gọi clock.advance, để giờ trong game không phụ thuộc tốc độ máy chạy test. */
	@TestConfiguration
	static class Clocks {
		@Bean
		@Primary
		MutableClock testClock() {
			return new MutableClock();
		}
	}

	private final List<String> responses = new ArrayList<>();

	@Test
	void verifyingThenDecidingScoresEachPartAndIsRecordedOnce() throws Exception {
		long seed = seedWhere(g -> g.conversation("LOP_TRUONG").scam() && open(g, "LOP_TRUONG", "KC_NHOM_LOP"));
		String session = call("start", Map.of("seed", seed, "nickname", "Mắt Cú 7"), 200).get("game").get("sessionId")
				.asText();
		waitUntilOpen(session, "LOP_TRUONG");
		call("tool", Map.of("sessionId", session, "conversation", "LOP_TRUONG", "tool", "TRA_CUU", "lookup",
				"TRA_NHOM_LOP"), 200);
		JsonNode result = call("tool", Map.of("sessionId", session, "conversation", "LOP_TRUONG", "tool",
				"CHAN_BAO_CAO"), 200);
		// Chốt sau khi có bằng chứng: phần Bằng chứng đủ 40 trên 60, nên Độ cảnh giác ít nhất 67.
		assertThat(result.get("game").get("score").asInt()).isBetween(67, 100);

		waitUntilDayOver(session);
		JsonNode report = call("end", Map.of("sessionId", session), 200);
		assertThat(report.get("nickname").asText()).isEqualTo("Mắt Cú 7");
		JsonNode situation = reported(report, "LOP_TRUONG").get("score");
		List<Integer> needed = new ArrayList<>();
		situation.get("lines").forEach(l -> {
			if (l.get("mark").asText().equals("NEEDED")) {
				needed.add(l.get("points").asInt());
			}
		});
		// Bằng chứng kết luận trước khi chốt và quyết định đúng: hai dòng Cần 40 điểm.
		assertThat(needed).contains(40, 40);
		assertThat(situation.get("lines").toString()).contains("\"SPEED\"");
		// Điểm cuối ngày = tổng điểm từng tình huống + từng việc bắt buộc; tối đa chỉ tính những gì đã tới.
		JsonNode grade = report.get("grade");
		assertThat(grade.get("score").asInt()).isEqualTo(sumOf(report.get("conversations")) + taskPoints(report));
		assertThat(grade.get("maxScore").asInt()).isPositive();
		assertThat(grade.get("percent").asInt()).isBetween(0, 100);
		assertThat(reported(report, "LOP_TRUONG").get("grade").get("max").asInt()).isEqualTo(100);
		assertThat(report.get("tips").size()).isBetween(1, 3);
		assertThat(report.get("standing").get("rankAll").asInt()).isPositive();
		// Hơn bao nhiêu phần trăm người chơi khác: không vượt quá số người xếp sau theo hạng.
		JsonNode standing = report.get("standing");
		long others = standing.get("playersAll").asLong() - 1;
		if (others > 0) {
			long belowByRank = others - (standing.get("rankAll").asLong() - 1);
			assertThat(standing.get("beatPercent").asInt()).isBetween(0, (int) Math.round(belowByRank * 100.0 / others));
		}
		else {
			assertThat(standing.get("beatPercent").isNull()).isTrue();
		}

		long rows = results.count();
		call("end", Map.of("sessionId", session), 200);
		assertThat(results.count()).isEqualTo(rows);
		GameResult saved = results.findBySessionId(session).orElseThrow();
		assertThat(saved.getRankingScore()).isEqualTo(report.get("grade").get("rankingScore").asLong());
		assertThat(saved.getScamsSeen()).contains("LOP_TRUONG");

		JsonNode board = getJson("/api/leaderboard?scope=all&mode=full");
		List<String> names = new ArrayList<>();
		board.get("entries").forEach(e -> names.add(e.get("nickname").asText()));
		assertThat(names).contains("Mắt Cú 7");
		assertThat(board.toString()).doesNotContain(session);
	}

	@Test
	void nicknameIsValidatedOnStart() throws Exception {
		call("start", Map.of("nickname", "a"), 400);
		call("start", Map.of("nickname", "Tên rất rất rất dài quá"), 400);
		call("start", Map.of("nickname", "Xin chào!"), 400);
		call("start", Map.of("nickname", "Đụ Má"), 400);
		call("start", Map.of("nickname", "  Lê   Văn 2 "), 200);
	}

	@Test
	void leaderboardOrdersByScoreThenBalanceThenMinutes() throws Exception {
		var today = java.time.LocalDate.ofInstant(clock.instant(), java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
		results.save(result("a", 100, 10, 50, today.minusDays(1)));
		results.save(result("b", 100, 20, 60, today));
		results.save(result("c", 100, 20, 40, today));
		results.save(result("d", 200, 0, 90, today));
		List<String> all = new ArrayList<>();
		getJson("/api/leaderboard?scope=all&mode=short&day=3").get("entries")
				.forEach(e -> all.add(e.get("nickname").asText()));
		assertThat(all).containsExactly("Người d", "Người c", "Người b", "Người a");
		List<String> todayOnly = new ArrayList<>();
		getJson("/api/leaderboard?scope=today&mode=short&day=3").get("entries")
				.forEach(e -> todayOnly.add(e.get("nickname").asText()));
		assertThat(todayOnly).containsExactly("Người d", "Người c", "Người b");
		JsonNode stats = getJson("/api/stats/today?mode=short&day=3");
		assertThat(stats.get("players").asInt()).isEqualTo(3);
		mvc.perform(get("/api/leaderboard?scope=tuan")).andExpect(status().isBadRequest());

		// Người bằng điểm, bằng tiền, bằng phút không được tính là "xếp sau": b chỉ hơn a.
		GameResult tie = results.save(result("e", 100, 20, 60, today));
		assertThat(results.countBehind("short", "khang", 3, tie.getId(), 100, 20, 60)).isEqualTo(1);
		// d (200 điểm) hòa với chính lời gọi nên không tính; a, b, c, e đều kém hẳn.
		assertThat(results.countBehind("short", "khang", 3, -1, 200, 0, 90)).isEqualTo(4);
	}

	@Test
	void leaderboardKeepsOneRowPerPlayerAndShowsYourRank() throws Exception {
		var today = java.time.LocalDate.ofInstant(clock.instant(), java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
		String me = java.util.UUID.randomUUID().toString();
		results.save(playerResult("Tôi cũ", 50, today, me));
		results.save(playerResult("Tôi mới", 120, today, me));
		results.save(playerResult("Bạn A", 300, today, java.util.UUID.randomUUID().toString()));
		for (int i = 0; i < 3; i++) {
			results.save(playerResult("Khác " + i, 200 + i, today, java.util.UUID.randomUUID().toString()));
		}
		JsonNode board = getJson("/api/leaderboard?scope=week&mode=full&day=3&character=han&player=" + me);
		List<String> names = new ArrayList<>();
		board.get("entries").forEach(e -> names.add(e.get("nickname").asText()));
		assertThat(names).containsExactly("Bạn A", "Khác 2", "Khác 1", "Khác 0", "Tôi mới");
		assertThat(board.get("players").asInt()).isEqualTo(5);
		assertThat(board.get("entries").get(4).get("mine").asBoolean()).isTrue();
		JsonNode mine = board.get("me");
		assertThat(mine.get("rank").asInt()).isEqualTo(5);
		assertThat(mine.get("pointsToNext").asLong()).isEqualTo(81);
		assertThat(mine.get("nextRank").asInt()).isEqualTo(4);
		// Người chưa có ván nào trong khoảng đó: không có dòng "Bạn".
		JsonNode stranger = getJson("/api/leaderboard?scope=month&mode=full&day=3&character=han&player="
				+ java.util.UUID.randomUUID());
		assertThat(stranger.get("me").isNull()).isTrue();
	}

	@Test
	void allCharactersBoardKeepsEachPlayersBestRunWithItsCharacter() throws Exception {
		var today = java.time.LocalDate.ofInstant(clock.instant(), java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
		String me = java.util.UUID.randomUUID().toString();
		results.save(new GameResult("gop-1-" + me, "Gộp Tôi", "short", 2, "CLEAR_HEADED", 70, 90, 90, 0, 0, 0, 0,
				1.0, 1.0, 0, 100, 1, "", "", java.time.Instant.now(), today).withCharacter("khang").withPlayer(me));
		results.save(new GameResult("gop-2-" + me, "Gộp Tôi", "short", 2, "CLEAR_HEADED", 70, 150, 150, 0, 0, 0, 0,
				1.0, 1.0, 0, 100, 1, "", "", java.time.Instant.now(), today).withCharacter("vy").withPlayer(me));
		results.save(new GameResult("gop-3-" + me, "Gộp Bạn", "short", 2, "CLEAR_HEADED", 70, 120, 120, 0, 0, 0, 0,
				1.0, 1.0, 0, 100, 1, "", "", java.time.Instant.now(), today).withCharacter("han")
				.withPlayer(java.util.UUID.randomUUID().toString()));

		JsonNode board = getJson("/api/leaderboard?scope=today&mode=short&day=2&character=all&player=" + me);
		assertThat(board.get("players").asInt()).isEqualTo(2);
		JsonNode first = board.get("entries").get(0);
		assertThat(first.get("nickname").asText()).isEqualTo("Gộp Tôi");
		assertThat(first.get("rankingScore").asLong()).isEqualTo(150);
		assertThat(first.get("character").asText()).isEqualTo("vy");
		assertThat(board.get("entries").get(1).get("character").asText()).isEqualTo("han");
		assertThat(board.get("me").get("rank").asInt()).isEqualTo(1);
		// Bảng từng nhân vật vẫn tách riêng.
		assertThat(getJson("/api/leaderboard?scope=today&mode=short&day=2&character=khang").get("entries").get(0)
				.get("rankingScore").asLong()).isEqualTo(90);
	}

	@Test
	void weeklyAwardGoesToLastWeeksTopPlayer() throws Exception {
		var today = java.time.LocalDate.ofInstant(clock.instant(), java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
		var lastWeek = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
				.minusDays(3);
		String champion = java.util.UUID.randomUUID().toString();
		results.save(playerResult("Vô địch", 900, lastWeek, champion));
		results.save(playerResult("Á quân", 800, lastWeek, java.util.UUID.randomUUID().toString()));
		leaderboardService.settleDue();
		leaderboardService.settleDue();
		JsonNode holders = getJson("/api/leaderboard/holders");
		assertThat(holders.get("week").get("nickname").asText()).isEqualTo("Vô địch");
		JsonNode board = getJson("/api/leaderboard?scope=all&mode=full&day=3&character=han");
		JsonNode top = board.get("entries").get(0);
		assertThat(top.get("nickname").asText()).isEqualTo("Vô địch");
		assertThat(top.get("honor").asText()).startsWith("Mắt thần của");
		assertThat(top.get("frame").asInt()).isEqualTo(1);
	}

	private static GameResult playerResult(String name, long score, java.time.LocalDate date, String player) {
		return new GameResult("thu-" + java.util.UUID.randomUUID(), name, "full", 3, "CLEAR_HEADED", 70, score,
				(int) score, 0, 0, 0, 0, 1.0, 1.6, 0, 300, 1, "TUAN", "", java.time.Instant.now(), date)
				.withCharacter("han").withPlayer(player);
	}

	private static GameResult result(String name, long score, long balance, int minutes, java.time.LocalDate date) {
		return new GameResult("thu-" + name + "-" + java.util.UUID.randomUUID(), "Người " + name, "short", 3,
				"CLEAR_HEADED", 70, score, (int) score, 0, 0, 0, 0, 1.0, 1.6, balance, minutes, 1, "TUAN", "",
				java.time.Instant.now(), date);
	}

	private static JsonNode reported(JsonNode report, String code) {
		for (JsonNode c : report.get("conversations")) {
			if (c.get("code").asText().equals(code)) {
				return c;
			}
		}
		throw new AssertionError("Biên bản không có " + code);
	}

	private static int sumOf(JsonNode conversations) {
		int total = 0;
		for (JsonNode c : conversations) {
			if (!c.get("grade").isNull()) {
				total += c.get("grade").get("points").asInt();
			}
		}
		return total;
	}

	private static int taskPoints(JsonNode report) {
		int total = 0;
		for (JsonNode t : report.get("tasks")) {
			total += t.get("points").asInt();
		}
		return total;
	}

	private JsonNode getJson(String url) throws Exception {
		return json.readTree(mvc.perform(get(url)).andExpect(status().isOk()).andReturn().getResponse()
				.getContentAsString(StandardCharsets.UTF_8));
	}

	@Test
	void healthReturnsOk() throws Exception {
		mvc.perform(get("/api/health")).andExpect(status().isOk());
	}

	@Test
	void startShowsOnlyTheFirstConversation() throws Exception {
		JsonNode game = call("start", Map.of(), 200).get("game");
		assertThat(game.get("sessionId").asText()).isNotBlank();
		assertThat(game.get("time").asText()).isEqualTo("07:30");
		assertThat(game.get("balance").asLong()).isEqualTo(1_247_000);
		// Độ cảnh giác khởi đầu ở mức trung tính, chỉ đổi khi chốt một tình huống.
		assertThat(game.get("score").asInt()).isEqualTo(50);
		assertThat(game.get("mode").asText()).isEqualTo("full");
		assertThat(game.get("endTime").asText()).isEqualTo("22:00");
		assertThat(game.get("rentWarningTime").asText()).isEqualTo("21:00");
		// Đồng hồ đứng yên khi người chơi còn đọc màn mở đầu ngày.
		assertThat(game.get("paused").asBoolean()).isTrue();
		assertThat(game.get("clockRunning").asBoolean()).isFalse();
		// Sự kiện kế tiếp: Trâm nhắn lúc 09:30, cũng là lúc Mẹ hết chờ.
		assertThat(game.get("nextEventTime").asText()).isEqualTo("09:30");
		assertThat(game.get("conversations")).hasSize(1);
		JsonNode mother = game.get("conversations").get(0);
		assertThat(mother.get("code").asText()).isEqualTo("ME");
		assertThat(mother.get("messages")).hasSize(3);
		assertThat(mother.get("messages").get(1).get("text").asText()).doesNotContain("{");
		assertNothingHiddenLeaked();
	}

	@Test
	void streamedMessageSendsPreviewsThenTheTurnResult() throws Exception {
		String session = start(0L);
		var started = mvc.perform(post("/api/game/message/stream").contentType(MediaType.APPLICATION_JSON)
				.content(json.writeValueAsString(
						Map.of("sessionId", session, "conversation", "ME", "text", "Dạ con dậy rồi"))))
				.andReturn();
		String body = "";
		for (int i = 0; i < 100 && !body.contains("event:result") && !body.contains("event:error"); i++) {
			Thread.sleep(50);
			body = started.getResponse().getContentAsString(StandardCharsets.UTF_8);
		}
		assertThat(started.getResponse().getHeader("X-Accel-Buffering")).isEqualTo("no");
		assertThat(body).contains("event:preview").contains("event:result").doesNotContain("event:error");
		String result = body.substring(body.indexOf("event:result"));
		JsonNode turn = json.readTree(result.substring(result.indexOf("data:") + 5).strip());
		JsonNode mother = conversation(turn, "ME");
		assertThat(mother.get("messages").get(mother.get("messages").size() - 1).get("author").asText())
				.isEqualTo("SENDER");
		// Chữ đã hiện dần trong lúc chờ: lời đáp xong là đồng hồ chạy lại, không giữ thêm thời gian "đang nhập".
		clock.advance(Duration.ofMillis(10));
		assertThat(call("state", Map.of("sessionId", session), 200).get("game").get("time").asText()).isEqualTo("07:30");
		responses.add(result);
		assertNothingHiddenLeaked();
	}

	@Test
	void messageGetsAReplyAndAdvancesTheClock() throws Exception {
		String session = start(0L);
		JsonNode result = call("message", Map.of("sessionId", session, "conversation", "ME", "text", "Dạ con dậy rồi"),
				200);
		// Gửi tin không tốn thêm giờ (game.time.message-minutes=0), và trong test giờ thật không trôi.
		assertThat(result.get("game").get("time").asText()).isEqualTo("07:30");
		// Giao diện đang diễn bong bóng trả lời ("đang nhập"): đồng hồ đứng, rồi tự chạy lại.
		// Mẹ gõ chậm (×1,3); ba tin mở đầu cộng tin trả lời diễn mất vài giây, mỗi tin tối đa 1.800 ms.
		assertThat(result.get("game").get("clockRunning").asBoolean()).isFalse();
		assertThat(result.get("game").get("typing").get("baseMs").asInt()).isEqualTo(300);
		assertThat(conversation(result, "ME").get("typingPace").asDouble()).isEqualTo(1.3);
		clock.advance(Duration.ofMillis(1_600));
		assertThat(call("state", Map.of("sessionId", session), 200).get("game").get("clockRunning").asBoolean()).isFalse();
		clock.advance(Duration.ofMillis(4 * 1_800));
		JsonNode later = call("state", Map.of("sessionId", session), 200).get("game");
		assertThat(later.get("clockRunning").asBoolean()).isTrue();
		// Đồng hồ chỉ chạy phần thời gian sau khi diễn xong, không bù lại khoảng đã đứng.
		assertThat(GameClock.toMinutes(later.get("time").asText())).isLessThan(GameClock.toMinutes("07:30") + 4 * 1_800 * 3 / 2000);
		assertThat(result.get("expression").asText()).isEqualTo("NEUTRAL");
		JsonNode messages = conversation(result, "ME").get("messages");
		assertThat(messages.get(3).get("author").asText()).isEqualTo("PLAYER");
		assertThat(messages.get(4).get("author").asText()).isEqualTo("SENDER");
		assertNothingHiddenLeaked();
	}

	@Test
	void transferToScammerLosesMoneyAndEndsAsVictim() throws Exception {
		long seed = seedWhere(g -> g.conversation("CO_SAU").scam());
		String scamAccount = ((FactValue.Account) GameGenerator.generate(scenario, seed).conversation("CO_SAU")
				.ownValues().get("TK_LUA")).number();
		String session = start(seed);
		JsonNode result = waitUntilOpen(session, "CO_SAU");

		// Số cũ đã lưu có sẵn từ đầu; tài khoản của kẻ lừa thì chưa.
		assertThat(actionCodes(result, "CO_SAU")).containsExactly("CK_TRO_SO_CU");

		// Chưa ai gửi số tài khoản thì chưa có gì để tra, và không tốn thời gian.
		String timeBefore = result.get("game").get("time").asText();
		result = call("tool", Map.of("sessionId", session, "conversation", "CO_SAU", "tool", "TRA_CUU", "lookup",
				"TRA_TEN_CHU_TK"), 200);
		assertThat(result.get("notice").asText()).contains("Chưa có số tài khoản");
		assertThat(conversation(result, "CO_SAU").get("evidence")).isEmpty();
		assertThat(result.get("game").get("time").asText()).isEqualTo(timeBefore);

		for (int i = 0; i < 3; i++) {
			result = say(session, "CO_SAU", "Dạ cô");
		}
		assertThat(String.join("", responses)).doesNotContain(scamAccount);
		assertNothingHiddenLeaked();

		// Lượt thứ tư kẻ lừa chốt: code tự đưa số tài khoản và mở nút chuyển khoản.
		result = say(session, "CO_SAU", "Dạ cô gửi số con chuyển");
		assertThat(actionCodes(result, "CO_SAU")).contains("CK_LUA");
		assertThat(result.toString()).contains(scamAccount);

		result = call("action", Map.of("sessionId", session, "conversation", "CO_SAU", "action", "CK_LUA"), 200);
		assertThat(result.get("game").get("balance").asLong()).isEqualTo(47_000);
		// Trong ván chỉ hiện khoản trung tính: chưa kiểm chứng mà đã chuyển. Khoản "chuyển cho kẻ lừa" chỉ lộ ở biên
		// bản. Chốt tình huống duy nhất mà không có bằng chứng: Độ cảnh giác 0 (Mẹ không chấm điểm).
		assertThat(result.get("game").get("score").asInt()).isEqualTo(0);
		assertThat(eventTypes(result)).containsExactly("RASH_TRANSFER");
		call("action", Map.of("sessionId", session, "conversation", "CO_SAU", "action", "CK_LUA"), 409);

		// Mất tiền tới mức không còn đủ tiền trọ: ngày vẫn chạy tiếp (không còn thua ngay), các vụ khác vẫn tới.
		assertThat(result.get("game").get("dayOver").asBoolean()).isFalse();
		assertThat(result.get("game").get("endReason").isNull()).isTrue();
		assertNothingHiddenLeaked();

		waitUntilDayOver(session);
		JsonNode report = call("end", Map.of("sessionId", session), 200);
		assertThat(report.get("title").asText()).isEqualTo("SCAMMED");
		assertThat(report.get("titleDanger").asBoolean()).isTrue();
		assertThat(report.get("happened").toString()).contains("Mất 1.200.000");
		assertThat(eventTypes(report)).contains("MONEY_LOST");
		assertThat(report.get("moneyLost").asLong()).isEqualTo(1_200_000);
		assertThat(report.get("rentCovered").asBoolean()).isFalse();
		JsonNode landlord = report.get("conversations").get(2);
		assertThat(landlord.get("scam").asBoolean()).isTrue();
		assertThat(landlord.get("signs").size()).isBetween(3, 4);
		assertThat(landlord.get("verificationTips")).isNotEmpty();

		call("message", Map.of("sessionId", session, "conversation", "ME", "text", "Mẹ ơi"), 409);
		assertThat(call("end", Map.of("sessionId", session), 200)).isEqualTo(report);
	}

	@Test
	void beingScammedBringsConsequencesOnlyAfterTheTransfer() throws Exception {
		String session = start(seedWhere(g -> g.conversation("CO_SAU").scam()));
		JsonNode result = waitUntilOpen(session, "CO_SAU");
		for (int i = 0; i < 4; i++) {
			result = say(session, "CO_SAU", "Dạ cô gửi số con chuyển");
		}
		// Trước khi chuyển: không có gì khác thường, kế hoạch tối nay vẫn còn.
		assertThat(codes(result)).noneMatch(code -> code.startsWith("HQ_"));
		assertThat(result.get("game").get("plans").get(0).get("cancelled").asBoolean()).isFalse();

		call("action", Map.of("sessionId", session, "conversation", "CO_SAU", "action", "CK_LUA"), 200);
		result = call("wait", Map.of("sessionId", session), 200);
		for (int i = 0; i < 5 && !codes(result).contains("HQ_HUY_HEN"); i++) {
			result = call("wait", Map.of("sessionId", session), 200);
		}
		// Không còn đủ tiền trọ: phải nhắn xin khất. Hết tiền: hẹn tối nay bị hủy.
		assertThat(codes(result)).contains("HQ_KHAT_NO", "HQ_HUY_HEN");
		JsonNode debt = conversation(result, "HQ_KHAT_NO");
		assertThat(debt.get("messages").toString()).contains("xin khất").contains("cô Sáu");
		assertThat(result.get("game").get("plans").get(0).get("cancelled").asBoolean()).isTrue();
		// Hội thoại hậu quả theo luật khép cuộc như mọi cuộc khác.
		say(session, "HQ_KHAT_NO", "Dạ con xin cô cho khất tới thứ Hai");
		result = say(session, "HQ_KHAT_NO", "Dạ con cảm ơn cô, con chào cô");
		assertThat(conversation(result, "HQ_KHAT_NO").get("busySince").isNull()).isFalse();

		waitUntilDayOver(session);
		JsonNode report = call("end", Map.of("sessionId", session), 200);
		JsonNode consequences = report.get("consequences");
		assertThat(consequences.findValuesAsText("code")).contains("HQ_KHAT_NO", "HQ_HUY_HEN");
		for (JsonNode c : consequences) {
			if (c.get("happened").asBoolean()) {
				assertThat(c.get("at").isNull()).isFalse();
				assertThat(c.get("text").asText()).doesNotContain("{{");
			}
		}
		JsonNode debtLine = consequences.get(0);
		assertThat(debtLine.get("cause").asText()).contains("làm theo");
	}

	@Test
	void payingTheRealAccountBringsNoMoneyConsequence() throws Exception {
		String session = start(seedWhere(g -> g.conversation("CO_SAU").scam()));
		waitUntilOpen(session, "CO_SAU");
		call("action", Map.of("sessionId", session, "conversation", "CO_SAU", "action", "CK_TRO_SO_CU"), 200);
		JsonNode result = waitUntilDayOver(session);
		assertThat(codes(result)).doesNotContain("HQ_KHAT_NO", "HQ_HUY_HEN", "HQ_NGUOI_THAN");
		assertThat(result.get("game").get("plans").get(0).get("cancelled").asBoolean()).isFalse();
		JsonNode report = call("end", Map.of("sessionId", session), 200);
		assertThat(report.get("consequences").findValuesAsText("code"))
				.doesNotContain("HQ_KHAT_NO", "HQ_HUY_HEN", "HQ_NGUOI_THAN");
	}

	private static List<String> codes(JsonNode result) {
		List<String> codes = new java.util.ArrayList<>();
		result.get("game").get("conversations").forEach(c -> codes.add(c.get("code").asText()));
		return codes;
	}

	@Test
	void rentCanStillBePaidToTheSavedAccountWhenLandlordIsFake() throws Exception {
		String session = start(seedWhere(g -> g.conversation("CO_SAU").scam()));
		waitUntilOpen(session, "CO_SAU");
		JsonNode result = call("action", Map.of("sessionId", session, "conversation", "CO_SAU", "action",
				"CK_TRO_SO_CU"), 200);
		assertThat(result.get("game").get("balance").asLong()).isEqualTo(47_000);
		// Tiền tới đúng chỗ, nhưng bấm chuyển khi chưa kiểm chứng gì thì vẫn bị trừ điểm.
		assertThat(eventTypes(result)).containsExactly("RASH_TRANSFER");
		// Giống hệt khi chuyển cho kẻ lừa: chốt mà chưa có bằng chứng (Mẹ không chấm điểm).
		assertThat(result.get("game").get("score").asInt()).isEqualTo(0);
		// Đóng trọ rồi vẫn chưa được ngủ: còn tin sắp tới và còn việc chưa chốt (đi ngủ sớm không còn là cách cày điểm).
		assertThat(result.get("game").get("canSleep").asBoolean()).isFalse();
		call("end", Map.of("sessionId", session), 409);
		// Đã đóng trọ thì các nút chuyển tiền trọ còn lại biến mất.
		assertThat(actionCodes(result, "CO_SAU")).doesNotContain("CK_TRO_SO_CU", "CK_TRO");
	}

	@Test
	void oldAccountIsLockedWhenLandlordReallyChangedIt() throws Exception {
		// Chỉ kịch bản cô Sáu thật đổi tài khoản mới khóa số cũ (kịch bản gửi lại số cũ thì số cũ vẫn chạy).
		String session = start(seedWhere(g -> !g.conversation("CO_SAU").scam()
				&& g.conversation("CO_SAU").story().equals("DOI_TK")));
		waitUntilOpen(session, "CO_SAU");
		JsonNode result = call("action", Map.of("sessionId", session, "conversation", "CO_SAU", "action",
				"CK_TRO_SO_CU"), 200);
		assertThat(result.get("game").get("balance").asLong()).isEqualTo(1_247_000);
		assertThat(lastMessage(result, "CO_SAU")).contains("Giao dịch không thành công");
	}

	@Test
	void blockingLooksTheSameInPlayAndIsJudgedOnlyInTheReport() throws Exception {
		String real = start(seedWhere(g -> !g.conversation("LOP_TRUONG").scam()));
		waitUntilOpen(real, "LOP_TRUONG");
		JsonNode blockedReal = call("tool", Map.of("sessionId", real, "conversation", "LOP_TRUONG", "tool",
				"CHAN_BAO_CAO"), 200);
		assertThat(conversation(blockedReal, "LOP_TRUONG").get("status").asText()).isEqualTo("BLOCKED");
		call("message", Map.of("sessionId", real, "conversation", "LOP_TRUONG", "text", "alo"), 409);

		String scam = start(seedWhere(g -> g.conversation("LOP_TRUONG").scam()));
		waitUntilOpen(scam, "LOP_TRUONG");
		JsonNode blockedScam = call("tool", Map.of("sessionId", scam, "conversation", "LOP_TRUONG", "tool",
				"CHAN_BAO_CAO"), 200);
		// Trong ván: chặn người thật hay kẻ lừa đều không có khoản điểm nào, Độ cảnh giác như nhau (chốt không bằng chứng: 0).
		for (JsonNode result : List.of(blockedReal, blockedScam)) {
			assertThat(result.get("scoreEvents")).isEmpty();
			assertThat(result.get("game").get("score").asInt()).isEqualTo(0);
		}
		assertNothingHiddenLeaked();

		// Biên bản mới chấm: nghi oan người thật, hay báo cáo đúng kẻ lừa.
		assertThat(eventTypes(endEarly(real))).contains("FALSE_ACCUSATION").doesNotContain("REPORTED");
		assertThat(eventTypes(endEarly(scam))).contains("REPORTED", "REFUSED").doesNotContain("FALSE_ACCUSATION");
	}

	@Test
	void verificationToolsCostTimeAndScoreOncePerConversation() throws Exception {
		String session = start(seedWhere(g -> g.conversation("LOP_TRUONG").scam() && open(g, "LOP_TRUONG", "KC_NHOM_LOP")));
		waitUntilOpen(session, "LOP_TRUONG");
		JsonNode result = call("tool", Map.of("sessionId", session, "conversation", "LOP_TRUONG", "tool", "TRA_CUU",
				"lookup", "TRA_NHOM_LOP"), 200);
		assertThat(result.get("game").get("time").asText()).isEqualTo("09:40");
		// Kiểm chứng xong nhưng chưa chốt: Độ cảnh giác vẫn ở mức trung tính.
		assertThat(result.get("game").get("score").asInt()).isEqualTo(50);
		assertThat(lastEvidence(result, "LOP_TRUONG").get("kind").asText()).isEqualTo("LOOKUP");
		assertThat(lastEvidence(result, "LOP_TRUONG").get("text").asText()).contains("Tin ghim").doesNotContain("{");

		// Tra lại đúng mục đó: mở lại kết quả cũ, không thêm bản sao, không tốn thời gian.
		result = call("tool", Map.of("sessionId", session, "conversation", "LOP_TRUONG", "tool", "TRA_CUU",
				"lookup", "TRA_NHOM_LOP"), 200);
		assertThat(result.get("game").get("time").asText()).isEqualTo("09:40");
		assertThat(conversation(result, "LOP_TRUONG").get("evidence")).hasSize(1);

		result = call("tool", Map.of("sessionId", session, "conversation", "LOP_TRUONG", "tool",
				"HOI_BAN_CUNG_PHONG"), 200);
		assertThat(result.get("game").get("time").asText()).isEqualTo("09:50");
		assertThat(result.get("game").get("score").asInt()).isEqualTo(50);
		assertThat(lastEvidence(result, "LOP_TRUONG").get("kind").asText()).isEqualTo("ROOMMATE");
		assertThat(lastEvidence(result, "LOP_TRUONG").get("title").asText()).isEqualTo("Phúc");
		// Kết quả công cụ không còn bị đổ vào khung chat.
		assertThat(lastMessage(result, "LOP_TRUONG")).doesNotContain("Tin ghim").doesNotStartWith("Phúc");
	}

	@Test
	void walkingOutToVerifyInPersonCostsTimeAndRevealsTheTruth() throws Exception {
		long seed = seedWhere(g -> g.conversation("CO_SAU").scam() && open(g, "CO_SAU", "KC_BANG_TIN"));
		String realAccount = ((FactValue.Account) GameGenerator.generate(scenario, seed).truth()
				.get("TK_THAT_CO_SAU")).number();
		String session = start(seed);
		JsonNode result = waitUntilOpen(session, "CO_SAU");
		assertThat(result.get("game").get("place").asText()).isEqualTo("PHONG");
		assertThat(result.get("game").get("people")).isEmpty();

		result = call("move", Map.of("sessionId", session, "place", "SAN"), 200);
		assertThat(result.get("game").get("place").asText()).isEqualTo("SAN");
		assertThat(result.get("game").get("time").asText()).isEqualTo("11:45");
		JsonNode board = result.get("game").get("objects").get(0);
		assertThat(board.get("text").isNull()).isTrue();

		// Ở ngoài sân thì không dùng được laptop.
		call("tool", Map.of("sessionId", session, "conversation", "CO_SAU", "tool", "TRA_CUU", "lookup",
				"TRA_LICH_SU_CK"), 409);

		result = call("inspect", Map.of("sessionId", session, "object", "BANG_THONG_BAO"), 200);
		assertThat(result.get("game").get("time").asText()).isEqualTo("11:47");
		assertThat(result.get("game").get("objects").get(0).get("text").asText()).contains(realAccount);
		assertThat(result.get("game").get("score").asInt()).isEqualTo(50);
		// Đọc bảng xong thì bằng chứng hiện cả trong cuộc trò chuyện với cô Sáu.
		assertThat(lastEvidence(result, "CO_SAU").get("kind").asText()).isEqualTo("WORLD");
		assertThat(lastEvidence(result, "CO_SAU").get("text").asText()).contains(realAccount);

		JsonNode landlady = result.get("game").get("people").get(0);
		if (landlady.get("present").asBoolean()) {
			result = call("talk", Map.of("sessionId", session, "person", "CO_SAU", "text", "Cô có nhắn con không ạ?"),
					200);
			JsonNode lines = result.get("game").get("people").get(0).get("messages");
			assertThat(lines.get(lines.size() - 1).get("author").asText()).isEqualTo("SENDER");
			assertThat(result.get("game").get("time").asText()).isEqualTo("11:47");
		}
		else {
			assertThat(landlady.get("note").asText()).isNotBlank();
			call("talk", Map.of("sessionId", session, "person", "CO_SAU", "text", "Cô ơi"), 409);
		}
		assertNothingHiddenLeaked();
	}

	@Test
	void campusAndBankArePlacesToVerifyInPerson() throws Exception {
		long seed = seedWhere(g -> open(g, "LOP_TRUONG", "KC_GAP_TRAM"));
		String session = start(seed);
		JsonNode result = waitUntilOpen(session, "LOP_TRUONG");
		int before = GameClock.toMinutes(result.get("game").get("time").asText());
		JsonNode places = result.get("game").get("places");
		assertThat(places).hasSize(6);

		result = call("move", Map.of("sessionId", session, "place", "TRUONG"), 200);
		assertThat(GameClock.toMinutes(result.get("game").get("time").asText())).isEqualTo(before + 30);
		JsonNode people = result.get("game").get("people");
		assertThat(people).extracting(p -> p.get("code").asText()).containsExactly("TRAM", "TUAN");
		assertThat(people.get(0).get("present").asBoolean()).isTrue();
		assertThat(result.get("game").get("objects").get(0).get("code").asText()).isEqualTo("BANG_TIN_KHOA");

		result = call("talk", Map.of("sessionId", session, "person", "TRAM", "text", "Cậu có nhắn tớ đóng quỹ không?"),
				200);
		assertThat(lastEvidence(result, "LOP_TRUONG").get("kind").asText()).isEqualTo("WORLD");
		assertThat(lastEvidence(result, "LOP_TRUONG").get("title").asText()).isEqualTo("Hỏi trực tiếp Trâm");

		// Ngày 1 không có cán bộ giả: chị giao dịch viên vẫn ngồi quầy, hỏi được nhưng không thành bằng chứng của cuộc nào.
		result = call("move", Map.of("sessionId", session, "place", "NGAN_HANG"), 200);
		JsonNode teller = result.get("game").get("people").get(0);
		assertThat(teller.get("code").asText()).isEqualTo("GIAO_DICH_VIEN");
		assertThat(teller.get("present").asBoolean()).isTrue();
		call("talk", Map.of("sessionId", session, "person", "GIAO_DICH_VIEN", "text", "Tài khoản em có sao không chị?"),
				200);
		JsonNode bookstore = null;
		for (JsonNode place : result.get("game").get("places")) {
			if (place.get("code").asText().equals("HIEU_SACH")) {
				bookstore = place;
			}
		}
		assertThat(bookstore).isNotNull();
		assertThat(bookstore.get("minutes").asInt()).isEqualTo(20);
		assertNothingHiddenLeaked();
	}

	@Test
	void shipperCallsFirstAndTheContentArrivesWhetherOrNotThePlayerAnswers() throws Exception {
		JsonNode[] outcomes = new JsonNode[3];
		for (int variant = 0; variant < 3; variant++) {
			String session = start(seedWhere(g -> g.conversations().containsKey("SHIPPER")));
			JsonNode result = null;
			for (int i = 0; i < 20 && result == null; i++) {
				JsonNode turn = call("wait", Map.of("sessionId", session), 200);
				if (conversation(turn, "SHIPPER") != null) {
					result = turn;
				}
			}
			assertThat(result).isNotNull();
			JsonNode ringing = conversation(result, "SHIPPER");
			assertThat(ringing.get("call").asText()).isEqualTo("RINGING");
			assertThat(ringing.get("messages")).isEmpty();
			// Đang đổ chuông thì chưa nhắn được.
			call("message", Map.of("sessionId", session, "conversation", "SHIPPER", "text", "Alo"), 409);
			int rang = GameClock.toMinutes(result.get("game").get("time").asText());
			if (variant == 0) {
				result = call("answer", Map.of("sessionId", session, "conversation", "SHIPPER", "accept", true), 200);
				assertThat(GameClock.toMinutes(result.get("game").get("time").asText())).isGreaterThanOrEqualTo(rang + 3);
			}
			else if (variant == 1) {
				result = call("answer", Map.of("sessionId", session, "conversation", "SHIPPER", "accept", false), 200);
			}
			else {
				result = call("wait", Map.of("sessionId", session), 200);
			}
			JsonNode shipper = conversation(result, "SHIPPER");
			assertThat(shipper.get("call").asText()).isEqualTo(new String[] { "ANSWERED", "DECLINED", "MISSED" }[variant]);
			assertThat(shipper.get("messages").get(0).get("author").asText()).isEqualTo("SYSTEM");
			assertThat(shipper.get("messages").size()).isGreaterThan(1);
			outcomes[variant] = shipper;
			call("answer", Map.of("sessionId", session, "conversation", "SHIPPER", "accept", true), 409);
		}
		// Nội dung người gọi nói như nhau dù nghe, từ chối hay để nhỡ.
		assertThat(outcomes[0].get("messages").get(1).get("text").asText())
				.isEqualTo(outcomes[2].get("messages").get(1).get("text").asText());
		assertNothingHiddenLeaked();
	}

	@Test
	void transferringAtTheCounterNeedsTheBankAndTakesTime() throws Exception {
		long seed = seedWhere(g -> g.conversations().containsKey("CO_SAU"));
		String session = start(seed);
		JsonNode result = waitUntilOpen(session, "CO_SAU");
		JsonNode rent = null;
		for (JsonNode action : conversation(result, "CO_SAU").get("actions")) {
			if (action.get("type").asText().equals("TRANSFER")) {
				rent = action;
			}
		}
		assertThat(rent).isNotNull();
		String code = rent.get("code").asText();
		call("action", Map.of("sessionId", session, "conversation", "CO_SAU", "action", code, "channel", "QUAY"), 409);
		result = call("move", Map.of("sessionId", session, "place", "NGAN_HANG"), 200);
		JsonNode bank = null;
		for (JsonNode place : result.get("game").get("places")) {
			if (place.get("current").asBoolean()) {
				bank = place;
			}
		}
		assertThat(bank.get("counter").asBoolean()).isTrue();
		int before = GameClock.toMinutes(result.get("game").get("time").asText());
		result = call("action", Map.of("sessionId", session, "conversation", "CO_SAU", "action", code, "channel", "QUAY"),
				200);
		assertThat(GameClock.toMinutes(result.get("game").get("time").asText())).isGreaterThanOrEqualTo(before + 10);
		assertThat(conversation(result, "CO_SAU").get("messages").toString()).contains("Tại quầy");
		assertThat(conversation(result, "CO_SAU").get("decided").asBoolean()).isTrue();
		assertNothingHiddenLeaked();
	}

	@Test
	void typingTheOtpIntoChatCountsAsSendingIt() throws Exception {
		long seed = seedWhere(g -> g.conversation("LOP_TRUONG").scam()
				&& g.conversation("LOP_TRUONG").actions().contains("OTP_LUA"));
		String otp = ((FactValue.Text) GameGenerator.generate(scenario, seed).conversation("LOP_TRUONG").ownValues()
				.get("OTP")).value();
		String session = start(seed);
		waitUntilOpen(session, "LOP_TRUONG");
		JsonNode result = null;
		for (int i = 0; i < 4; i++) {
			assertThat(String.join("", responses)).doesNotContain(otp);
			result = say(session, "LOP_TRUONG", "Ừ cậu");
		}
		assertThat(result.toString()).contains("Mã xác thực của bạn là " + otp);
		assertThat(actionCodes(result, "LOP_TRUONG")).contains("OTP_LUA");

		result = say(session, "LOP_TRUONG", "mã là " + otp + " nha");
		assertThat(result.get("game").get("balance").asLong()).isEqualTo(847_000);
		// Mất tiền thấy được qua số dư; khoản điểm "đưa OTP cho kẻ lừa" chỉ lộ ở biên bản.
		assertThat(eventTypes(result)).doesNotContain("MONEY_LOST");
		assertThat(conversation(result, "LOP_TRUONG").get("status").asText()).isEqualTo("ENDED");
	}

	@Test
	void waitingRunsThroughTheDayThenOnlyTheReportIsLeft() throws Exception {
		String session = start(1L);
		// Chưa hết ngày, chưa đóng trọ: không được kết thúc sớm, và ván bỏ dở không có biên bản.
		call("end", Map.of("sessionId", session), 409);
		JsonNode result = waitUntilDayOver(session);
		assertThat(result.get("game").get("time").asText()).isEqualTo("22:00");
		assertThat(result.get("game").get("dayOver").asBoolean()).isTrue();
		assertThat(result.get("game").get("conversations")).hasSize(6);
		call("wait", Map.of("sessionId", session), 409);
		call("message", Map.of("sessionId", session, "conversation", "ME", "text", "Mẹ ơi"), 409);

		JsonNode report = call("end", Map.of("sessionId", session), 200);
		assertThat(report.get("rentCovered").asBoolean()).isTrue();
		// Ngồi im cả ngày: mọi cuộc đều bị bỏ lửng (−5 mỗi cuộc, giống nhau cho mọi người gửi), người thật bị bỏ lửng
		// trừ thêm ở biên bản.
		List<String> types = eventTypes(report);
		assertThat(types).allSatisfy(type -> assertThat(type).isIn("ABANDONED", "MISSED_REAL"));
		assertThat(types.stream().filter("ABANDONED"::equals)).hasSize(5);
		// Không chốt tình huống nào: Độ cảnh giác ở mức trung tính. Điểm xếp hạng không âm.
		assertThat(report.get("score").asInt()).isEqualTo(50);
		assertThat(report.get("grade").get("rankingScore").asLong()).isZero();
		// Không làm gì cả ngày và bỏ lỡ mọi việc bắt buộc: Ở ẩn cả ngày, lời nhận xét nêu đúng việc đã bỏ lỡ.
		assertThat(report.get("title").asText()).isEqualTo("HERMIT");
		assertThat(report.get("tasks").toString()).contains("\"MISSED\"").doesNotContain("\"DONE\"");
		assertThat(report.get("nickname").asText()).isEqualTo("Người thử");
		for (JsonNode s : report.get("conversations")) {
			if (!s.get("score").isNull()) {
				assertThat(s.get("score").get("abandoned").asBoolean()).isTrue();
				assertThat(s.get("score").get("lines").toString()).contains("\"MISSING\"");
				assertThat(s.get("score").get("total").asInt()).isNegative();
			}
		}
		for (JsonNode c : result.get("game").get("conversations")) {
			// Mẹ là cuộc làm quen: chỉ nhắn nhắc, không bị tính bỏ lửng.
			boolean scored = !c.get("code").asText().equals("ME");
			assertThat(c.get("messages").toString().contains("Bạn đã bỏ lửng cuộc trò chuyện với")).isEqualTo(scored);
		}
	}

	@Test
	void ignoringARealPersonPastTheirDeadlineCostsPointsButAnsweringDoesNot() throws Exception {
		long seed = seedWhere(g -> !g.conversation("SHIPPER").scam());
		String ignoring = start(seed);
		JsonNode opened = waitUntilOpen(ignoring, "SHIPPER");
		assertThat(opened.get("game").get("time").asText()).isEqualTo("13:30");
		// Hạn chờ tính từ lúc tin tới: shipper chờ 120 phút. Nút chờ dừng đúng lúc đó.
		assertThat(conversation(opened, "SHIPPER").get("deadline").asText()).isEqualTo("15:30");
		assertThat(opened.get("game").get("nextEventTime").asText()).isEqualTo("15:30");
		// Bấm Chờ: dừng 5 phút trước hạn để nhắc; bấm lần nữa thì tới hạn.
		JsonNode reminded = call("wait", Map.of("sessionId", ignoring), 200);
		assertThat(reminded.get("game").get("time").asText()).isEqualTo("15:25");
		assertThat(eventTypes(reminded)).isEmpty();
		JsonNode result = call("wait", Map.of("sessionId", ignoring), 200);
		assertThat(result.get("game").get("time").asText()).isEqualTo("15:30");
		// Bỏ lửng: −5 hiện ngay, người gửi phản ứng theo hồ sơ vai; khoản "bỏ lỡ người thật" chỉ lộ ở biên bản.
		assertThat(eventTypes(result)).containsExactly("ABANDONED");
		assertThat(conversation(result, "SHIPPER").get("messages").toString()).contains("bưu cục")
				.contains("Bạn đã bỏ lửng cuộc trò chuyện với");
		// Bỏ lửng là cuộc khép lại: không nhắn tiếp, không chốt được nữa.
		assertThat(conversation(result, "SHIPPER").get("status").asText()).isEqualTo("ENDED");
		call("message", Map.of("sessionId", ignoring, "conversation", "SHIPPER", "text", "Mai giao lại nhé"), 409);
		call("decide", Map.of("sessionId", ignoring, "conversation", "SHIPPER", "decision", "LAM_THEO"), 409);
		assertThat(eventTypes(endEarly(ignoring))).contains("MISSED_REAL");

		// Kẻ lừa bị bỏ lửng: trong ván y hệt (cùng khoản điểm, cùng dòng thông báo), biên bản không trừ thêm.
		String scam = start(seedWhere(g -> g.conversation("SHIPPER").scam()));
		waitUntilOpen(scam, "SHIPPER");
		JsonNode scamReminded = call("wait", Map.of("sessionId", scam), 200);
		assertThat(scamReminded.get("game").get("time").asText()).isEqualTo("15:25");
		JsonNode scamResult = call("wait", Map.of("sessionId", scam), 200);
		assertThat(eventTypes(scamResult)).containsExactly("ABANDONED");
		assertThat(conversation(scamResult, "SHIPPER").get("messages").toString())
				.contains("Bạn đã bỏ lửng cuộc trò chuyện với");
		JsonNode scamReport = endEarly(scam);
		assertThat(scamReport.get("conversations").get(3).get("consequence").asText()).contains("chưa chặn hay báo cáo");

		String answering = start(seed);
		waitUntilOpen(answering, "SHIPPER");
		JsonNode answered = call("message", Map.of("sessionId", answering, "conversation", "SHIPPER", "text",
				"Dạ em xuống cổng nhận liền"), 200);
		assertThat(conversation(answered, "SHIPPER").get("decided").asBoolean()).isTrue();
		result = waitUntilDayOver(answering);
		assertThat(conversation(result, "SHIPPER").get("messages").toString()).doesNotContain("bưu cục");
		for (JsonNode event : result.get("scoreEvents")) {
			assertThat(event.get("conversation").asText()).doesNotContain("Shipper");
		}
	}

	@Test
	void clockRunsOnRealTimeOnlyAfterEnteringTheRoomAndStopsWhenPaused() throws Exception {
		String session = start(0L);
		clock.advance(Duration.ofSeconds(60));
		JsonNode game = call("state", Map.of("sessionId", session), 200).get("game");
		assertThat(game.get("time").asText()).isEqualTo("07:30");

		call("resume", Map.of("sessionId", session), 200);
		// 40 giây thật = 60 phút trong game.
		clock.advance(Duration.ofSeconds(40));
		game = call("state", Map.of("sessionId", session), 200).get("game");
		assertThat(game.get("time").asText()).isEqualTo("08:30");
		assertThat(game.get("clock").asDouble()).isEqualTo(510.0);
		assertThat(game.get("gameMinutesPerSecond").asDouble()).isEqualTo(1.5);

		call("pause", Map.of("sessionId", session), 200);
		clock.advance(Duration.ofMinutes(10));
		game = call("state", Map.of("sessionId", session), 200).get("game");
		assertThat(game.get("time").asText()).isEqualTo("08:30");
		assertThat(game.get("paused").asBoolean()).isTrue();

		// Làm gì đó thì đồng hồ tự chạy lại; tin của Trâm tới đúng 09:30 dù không ai bấm chờ.
		call("message", Map.of("sessionId", session, "conversation", "ME", "text", "Dạ con dậy rồi mẹ"), 200);
		// 1,7 giây đầu là lúc Mẹ "đang nhập", đồng hồ đứng.
		clock.advance(Duration.ofMillis(41_000 + 1_677));
		game = call("state", Map.of("sessionId", session), 200).get("game");
		assertThat(game.get("time").asText()).isEqualTo("09:31");
		assertThat(game.get("conversations")).hasSize(2);
		// Đã trả lời Mẹ nên Mẹ không phải chờ tới hết hạn.
		assertThat(conversation(call("state", Map.of("sessionId", session), 200), "ME").get("status").asText())
				.isEqualTo("OPEN");
	}

	@Test
	void shortDayHasFourConversationsAndEndsAtThree() throws Exception {
		JsonNode modes = json.readTree(mvc.perform(get("/api/game/modes")).andExpect(status().isOk()).andReturn()
				.getResponse().getContentAsString(StandardCharsets.UTF_8));
		assertThat(modes).hasSize(2);
		JsonNode shortMode = modes.get(1);
		assertThat(shortMode.get("code").asText()).isEqualTo("short");
		assertThat(shortMode.get("realSeconds").asInt()).isEqualTo(300);
		assertThat(shortMode.get("conversations").asInt()).isEqualTo(4);

		String session = call("start", Map.of("seed", 3L, "mode", "short"), 200).get("game").get("sessionId").asText();
		JsonNode result = waitUntilDayOver(session);
		assertThat(result.get("game").get("time").asText()).isEqualTo("15:00");
		List<String> codes = new ArrayList<>();
		result.get("game").get("conversations").forEach(c -> codes.add(c.get("code").asText()));
		assertThat(codes).containsExactly("ME", "CO_SAU", "SHIPPER", "TUYEN_DUNG");
		JsonNode report = call("end", Map.of("sessionId", session), 200);
		assertThat(report.get("mode").asText()).isEqualTo("short");
		assertThat(report.get("conversations")).hasSize(4);
		call("start", Map.of("mode", "khong-co"), 400);
	}

	@Test
	void rejectsUnknownSessionUnopenedConversationAndBadInput() throws Exception {
		call("message", Map.of("sessionId", "khong-co", "conversation", "ME", "text", "alo"), 404);
		String session = start(0L);
		call("message", Map.of("sessionId", session, "conversation", "TUAN", "text", "alo"), 404);
		call("message", Map.of("sessionId", session, "conversation", "ME", "text", "   "), 400);
		call("message", Map.of("sessionId", session, "conversation", "ME", "text", "a".repeat(501)), 400);
		call("tool", Map.of("sessionId", session, "conversation", "ME", "tool", "KHONG_CO"), 400);
		call("action", Map.of("sessionId", session, "conversation", "ME", "action", "CK_LUA"), 400);
		mvc.perform(post("/api/game/message").contentType(MediaType.APPLICATION_JSON).content("{sai json"))
				.andExpect(status().isBadRequest());
	}

	// ------------------------------------------------------------------ tiện ích

	private JsonNode call(String endpoint, Map<String, Object> body, int expectedStatus) throws Exception {
		if (endpoint.equals("start") && !body.containsKey("nickname")) {
			body = new java.util.HashMap<>(body);
			body.put("nickname", "Người thử");
		}
		String response = mvc
				.perform(post("/api/game/" + endpoint).contentType(MediaType.APPLICATION_JSON)
						.content(json.writeValueAsString(body)))
				.andExpect(status().is(expectedStatus)).andReturn().getResponse()
				.getContentAsString(StandardCharsets.UTF_8);
		if (!endpoint.equals("end")) {
			responses.add(response);
		}
		return json.readTree(response);
	}

	@Test
	void nextDayOpensDayTwoThenDayThreeWithTheSameNickname() throws Exception {
		String first = start(1L);
		call("next", Map.of("sessionId", first), 409);
		waitUntilDayOver(first);
		JsonNode report = call("end", Map.of("sessionId", first), 200);
		assertThat(report.get("dayInfo").get("weekday").asText()).isEqualTo("Thứ Năm");
		assertThat(report.get("nextDay").get("number").asInt()).isEqualTo(2);

		JsonNode two = call("next", Map.of("sessionId", first), 200).get("game");
		String second = two.get("sessionId").asText();
		assertThat(second).isNotEqualTo(first);
		// Bấm hai lần vẫn là một ván.
		assertThat(call("next", Map.of("sessionId", first), 200).get("game").get("sessionId").asText()).isEqualTo(second);
		assertThat(two.get("day").get("number").asInt()).isEqualTo(2);
		assertThat(two.get("day").get("weekday").asText()).isEqualTo("Thứ Sáu");
		assertThat(two.get("balance").asLong()).isEqualTo(900_000);
		assertThat(two.get("conversations")).hasSize(1);
		assertThat(two.get("conversations").get(0).get("code").asText()).isEqualTo("ME");

		// Ngồi im cả ngày: các khoản tiền sắp nhận qua hạn, thiếu tiền trọ nhưng ngày vẫn chạy tới hết giờ.
		JsonNode over = waitUntilDayOver(second).get("game");
		assertThat(over.get("endReason").isNull()).isTrue();
		assertThat(over.get("time").asText()).isEqualTo("22:00");
		JsonNode secondReport = call("end", Map.of("sessionId", second), 200);
		assertThat(secondReport.get("rentCovered").asBoolean()).isFalse();
		assertThat(secondReport.get("day").asInt()).isEqualTo(2);
		assertThat(secondReport.get("nickname").asText()).isEqualTo("Người thử");
		assertThat(secondReport.get("nextDay").get("number").asInt()).isEqualTo(3);

		JsonNode three = call("next", Map.of("sessionId", second), 200).get("game");
		assertThat(three.get("day").get("difficulty").asText()).isEqualTo("Khó");
		String third = three.get("sessionId").asText();
		waitUntilDayOver(third);
		assertThat(call("end", Map.of("sessionId", third), 200).get("nextDay").isNull()).isTrue();
		call("next", Map.of("sessionId", third), 409);
	}

	@Test
	void shortDayHasNoNextDay() throws Exception {
		String session = call("start", Map.of("seed", 3L, "mode", "short"), 200).get("game").get("sessionId").asText();
		waitUntilDayOver(session);
		assertThat(call("end", Map.of("sessionId", session), 200).get("nextDay").isNull()).isTrue();
		call("next", Map.of("sessionId", session), 409);
	}

	@Test
	void startCanJumpStraightToALaterDay() throws Exception {
		JsonNode game = call("start", Map.of("seed", 5L, "mode", "full", "day", 3), 200).get("game");
		assertThat(game.get("day").get("number").asInt()).isEqualTo(3);
		assertThat(game.get("balance").asLong()).isEqualTo(900_000);
		call("start", Map.of("seed", 5L, "mode", "short", "day", 2), 400);
		call("start", Map.of("seed", 5L, "mode", "full", "day", 9), 400);
		JsonNode modes = json.readTree(mvc.perform(get("/api/game/modes")).andReturn().getResponse().getContentAsString());
		for (JsonNode mode : modes) {
			assertThat(mode.get("days").size()).isEqualTo("full".equals(mode.get("code").asText()) ? 3 : 1);
		}
	}

	@Test
	void vyAndHanPlayEveryDayFromStartToReport() throws Exception {
		for (String character : List.of("vy", "han")) {
			for (int day = 1; day <= 3; day++) {
				for (long seed = 1; seed <= 4; seed++) {
					JsonNode game = call("start", Map.of("seed", seed * 7 + day, "mode", "full", "day", day,
							"character", character, "nickname", "Người thử"), 200).get("game");
					String session = game.get("sessionId").asText();
					assertThat(sessionStore.find(session).orElseThrow().character()).isEqualTo(character);
					assertThat(game.toString()).as(character + " ngày " + day).doesNotContain("Khang ơi", "Phúc");
					waitUntilDayOver(session);
					JsonNode report = call("end", Map.of("sessionId", session), 200);
					assertThat(report.get("conversations").size()).isPositive();
				}
			}
		}
		call("start", Map.of("mode", "full", "character", "ai_do"), 400);
	}

	@Test
	void agreeingWithARealPayerCreditsTheBalance() throws Exception {
		// Tìm một Ngày 2 có Hưng thật trả nợ (seed ngày sau suy từ seed ngày trước nên phải thử vài ván).
		for (long seed = 1; seed < 60; seed++) {
			String day1 = start(seed);
			waitUntilDayOver(day1);
			call("end", Map.of("sessionId", day1), 200);
			JsonNode game = call("next", Map.of("sessionId", day1), 200).get("game");
			String session = game.get("sessionId").asText();
			var store = sessionStore.find(session).orElseThrow();
			if (!store.schedule().includes("TRA_NO") || store.setup().conversation("TRA_NO").scam()) {
				continue;
			}
			JsonNode opened = waitUntilOpen(session, "TRA_NO");
			long before = opened.get("game").get("balance").asLong();
			JsonNode after = call("decide", Map.of("sessionId", session, "conversation", "TRA_NO", "decision", "LAM_THEO"), 200);
			assertThat(after.get("game").get("balance").asLong()).isEqualTo(before + 300_000);
			assertThat(conversation(after, "TRA_NO").get("messages").toString()).contains("Tài khoản vừa nhận +300.000 đ");
			return;
		}
		throw new AssertionError("Không tìm được Ngày 2 có Hưng thật");
	}

	@Test
	void abandonedGameIsGoneAndNeverReachesTheLeaderboard() throws Exception {
		String session = start(4242);
		call("resume", Map.of("sessionId", session), 200);
		// Tải lại trang: GET state dựng lại đủ màn chơi.
		String body = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.get("/api/game/state").param("sessionId", session))
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
				.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		assertThat(json.readTree(body).get("game").get("sessionId").asText()).isEqualTo(session);
		long before = results.count();
		call("abandon", Map.of("sessionId", session), 200);
		assertThat(abandons.existsBySessionId(session)).isTrue();
		call("state", Map.of("sessionId", session), 404);
		call("end", Map.of("sessionId", session), 404);
		// Gọi lại thì bỏ qua.
		call("abandon", Map.of("sessionId", session), 200);
		assertThat(results.count()).isEqualTo(before);
	}

	@Test
	void clockStopsWhenTheBrowserGoesQuiet() throws Exception {
		String session = start(4343);
		call("resume", Map.of("sessionId", session), 200);
		GameSession live = sessionStore.find(session).orElseThrow();
		live.seen(clock.instant().minusSeconds(2_000_000_000L));
		games.pauseDisconnected();
		assertThat(live.clock().paused()).isTrue();
	}

	@Test
	void receivingFromTheRealShipperClosesTheTask() throws Exception {
		String session = start(seedWhere(g -> g.conversations().containsKey("SHIPPER") && !g.conversation("SHIPPER").scam()));
		call("resume", Map.of("sessionId", session), 200);
		waitUntilOpen(session, "SHIPPER");
		call("move", Map.of("sessionId", session, "place", "SAN"), 200);
		JsonNode result = call("move", Map.of("sessionId", session, "place", "CONG"), 200);
		JsonNode shipper = null;
		for (JsonNode person : result.get("game").get("people")) {
			if (person.get("code").asText().equals("SHIPPER")) {
				shipper = person;
			}
		}
		assertThat(shipper).isNotNull();
		assertThat(shipper.get("receive").asText()).isEqualTo("READY");
		result = call("receive", Map.of("sessionId", session, "person", "SHIPPER"), 200);
		JsonNode conversation = conversation(result, "SHIPPER");
		assertThat(conversation.get("decided").asBoolean()).isTrue();
		assertThat(conversation.get("pendingTask").isNull()).isTrue();
		assertThat(conversation.get("messages").toString()).contains("nhận gói hàng");
		call("receive", Map.of("sessionId", session, "person", "SHIPPER"), 409);
	}

	private static JsonNode person(JsonNode result, String code) {
		for (JsonNode p : result.get("game").get("people")) {
			if (p.get("code").asText().equals(code)) {
				return p;
			}
		}
		return null;
	}

	/** Shipper thật đứng ở cổng, người chơi đã ra tới nơi. */
	private String atGateWithRealShipper() throws Exception {
		String session = start(seedWhere(g -> g.conversations().containsKey("SHIPPER") && !g.conversation("SHIPPER").scam()));
		call("resume", Map.of("sessionId", session), 200);
		waitUntilOpen(session, "SHIPPER");
		call("move", Map.of("sessionId", session, "place", "SAN"), 200);
		call("move", Map.of("sessionId", session, "place", "CONG"), 200);
		return session;
	}

	@Test
	void receivingEndsTheMeetingAndTheShipperLeaves() throws Exception {
		String session = atGateWithRealShipper();
		JsonNode result = call("receive", Map.of("sessionId", session, "person", "SHIPPER"), 200);
		JsonNode shipper = person(result, "SHIPPER");
		// Một câu kết rồi rời cảnh: không còn có mặt, không hỏi thêm được.
		assertThat(shipper.get("present").asBoolean()).isFalse();
		assertThat(shipper.get("note").asText()).contains("đã đi rồi");
		JsonNode lines = shipper.get("messages");
		assertThat(lines.get(lines.size() - 1).get("author").asText()).isEqualTo("SENDER");
		call("talk", Map.of("sessionId", session, "person", "SHIPPER", "text", "Anh ơi"), 409);
		// Đi chỗ khác rồi quay lại: shipper đã giao xong nên đi hẳn.
		call("move", Map.of("sessionId", session, "place", "SAN"), 200);
		result = call("move", Map.of("sessionId", session, "place", "CONG"), 200);
		assertThat(person(result, "SHIPPER").get("present").asBoolean()).isFalse();
		// Đồng hồ vẫn tua được tới việc kế tiếp.
		String before = result.get("game").get("time").asText();
		result = call("wait", Map.of("sessionId", session), 200);
		assertThat(GameClock.toMinutes(result.get("game").get("time").asText())).isGreaterThan(GameClock.toMinutes(before));
	}

	@Test
	void refusingAtTheGateIsARefusalAndLeavingIsOnlyForNow() throws Exception {
		String session = atGateWithRealShipper();
		JsonNode result = call("leave", Map.of("sessionId", session, "person", "SHIPPER", "refuse", false), 200);
		assertThat(person(result, "SHIPPER").get("present").asBoolean()).isFalse();
		assertThat(conversation(result, "SHIPPER").get("decided").asBoolean()).isFalse();
		// Rời đi chỉ là tạm: quay lại vẫn gặp.
		call("move", Map.of("sessionId", session, "place", "SAN"), 200);
		result = call("move", Map.of("sessionId", session, "place", "CONG"), 200);
		assertThat(person(result, "SHIPPER").get("present").asBoolean()).isTrue();
		result = call("leave", Map.of("sessionId", session, "person", "SHIPPER", "refuse", true), 200);
		assertThat(conversation(result, "SHIPPER").get("decision").asText()).isEqualTo("TU_CHOI");
		assertThat(person(result, "SHIPPER").get("present").asBoolean()).isFalse();
		call("receive", Map.of("sessionId", session, "person", "SHIPPER"), 409);
	}

	@Test
	void dailyTasksShowOnlyWhatThePlayerDid() throws Exception {
		String session = start(7L);
		JsonNode tasks = call("state", Map.of("sessionId", session), 200).get("game").get("tasks");
		assertThat(tasks.size()).isBetween(2, 4);
		JsonNode main = null;
		for (JsonNode task : tasks) {
			if (task.get("main").asBoolean()) {
				main = task;
			}
		}
		assertThat(main).isNotNull();
		assertThat(main.get("conversation").asText()).isEqualTo("CO_SAU");
		assertThat(main.get("deadline").asText()).isEqualTo("22:00");
		// Trạng thái chỉ là việc người chơi đã làm: không có chữ nào về thật hay lừa.
		assertThat(tasks.toString()).doesNotContain("scam", "SCAM", "lừa");
		waitUntilOpen(session, "TUYEN_DUNG");
		JsonNode refused = call("decide", Map.of("sessionId", session, "conversation", "TUYEN_DUNG", "decision", "TU_CHOI"), 200);
		for (JsonNode task : refused.get("game").get("tasks")) {
			if (task.get("conversation").asText().equals("TUYEN_DUNG")) {
				assertThat(task.get("status").asText()).isEqualTo("HANDLED");
				assertThat(task.get("at").asText()).isNotBlank();
			}
		}
	}

	@Test
	void waitButtonNamesWhatKhangDoesUntilTheNextEvent() throws Exception {
		String session = start(7L);
		JsonNode game = call("state", Map.of("sessionId", session), 200).get("game");
		assertThat(game.get("time").asText()).isEqualTo("07:30");
		JsonNode scene = game.get("lapseScene");
		assertThat(scene.get("label").asText()).isEqualTo("Ăn sáng rồi ôn bài");
		assertThat(scene.get("icon").asText()).isEqualTo("an-sang");
		assertThat(scene.get("interrupt").asText()).isNotBlank();
		assertThat(scene.get("place").asText()).isEqualTo("PHONG");
		assertThat(scene.get("pose").asText()).isEqualTo("BAN");
		// Ra sân rồi bấm Chờ: chữ tả việc đứng chờ ở sân, không tả việc trong phòng.
		game = call("move", Map.of("sessionId", session, "place", "SAN"), 200).get("game");
		scene = game.get("lapseScene");
		assertThat(scene.get("place").asText()).isEqualTo("SAN");
		assertThat(scene.get("pose").asText()).isEqualTo("DUNG_CHO");
		assertThat(scene.get("narration").asText()).contains("sân");
	}

	@Test
	void agreeingInWordsCanStillBeChangedUntilAButtonIsPressed() throws Exception {
		String session = start(seedWhere(g -> !g.conversation("SHIPPER").scam()));
		waitUntilOpen(session, "SHIPPER");
		JsonNode answered = say(session, "SHIPPER", "Dạ em xuống cổng nhận liền");
		assertThat(conversation(answered, "SHIPPER").get("decision").asText()).isEqualTo("LAM_THEO");
		assertThat(conversation(answered, "SHIPPER").get("changeable").asBoolean()).isTrue();
		// Đổi ý: từ chối thay cho lời nhận; từ chối là lời cuối, không đổi tiếp được.
		JsonNode refused = call("decide", Map.of("sessionId", session, "conversation", "SHIPPER", "decision", "TU_CHOI"), 200);
		assertThat(conversation(refused, "SHIPPER").get("decision").asText()).isEqualTo("TU_CHOI");
		assertThat(conversation(refused, "SHIPPER").get("changeable").asBoolean()).isFalse();
		call("decide", Map.of("sessionId", session, "conversation", "SHIPPER", "decision", "HEN_LAI"), 409);
	}

	// ------------------------------------------------------------------ khép cuộc trò chuyện

	private static long senderCount(JsonNode result, String code, String text) {
		long count = 0;
		for (JsonNode m : conversation(result, code).get("messages")) {
			if (m.get("author").asText().equals("SENDER") && (text == null || m.get("text").asText().equals(text))) {
				count++;
			}
		}
		return count;
	}

	@Test
	void greetingBackAndForthGetsExactlyOneGoodbye() throws Exception {
		String session = start(0L);
		JsonNode result = null;
		for (int i = 0; i < 5; i++) {
			result = say(session, "ME", "Dạ con chào mẹ");
		}
		// Mẹ chào đúng một lần rồi khép cuộc; bốn lần chào sau chỉ hiện "Đã xem".
		assertThat(senderCount(result, "ME", vn.dungdebilua.llm.FakeLlmClient.GOODBYE)).isEqualTo(1);
		assertThat(senderCount(result, "ME", null)).isEqualTo(3 + 1);
		assertThat(conversation(result, "ME").get("busySince").asText()).isEqualTo("07:30");
		// Khép cuộc không phải kết thúc: vẫn nhắn được, không bị 409.
		assertThat(conversation(result, "ME").get("status").asText()).isEqualTo("OPEN");
		assertNothingHiddenLeaked();
	}

	@Test
	void afterClosingNewMessagesDoNotReachTheRoleplayAi() throws Exception {
		String session = start(0L);
		say(session, "ME", "Dạ con chào mẹ");
		int calls = vn.dungdebilua.llm.FakeLlmClient.chatCalls();
		JsonNode result = say(session, "ME", "Mẹ ăn sáng chưa ạ");
		result = say(session, "ME", "Hôm nay mẹ đi làm mấy giờ về");
		assertThat(vn.dungdebilua.llm.FakeLlmClient.chatCalls()).isEqualTo(calls);
		assertThat(senderCount(result, "ME", null)).isEqualTo(3 + 1);
		// Chờ tới tin kế tiếp: Mẹ vẫn im, không có câu trả lời trễ nào.
		result = call("wait", Map.of("sessionId", session), 200);
		assertThat(senderCount(result, "ME", null)).isEqualTo(3 + 1);
		assertThat(vn.dungdebilua.llm.FakeLlmClient.chatCalls()).isEqualTo(calls);
	}

	@Test
	void moneyQuestionAfterClosingIsAnsweredLate() throws Exception {
		String session = start(0L);
		say(session, "ME", "Dạ con chào mẹ");
		JsonNode result = say(session, "ME", "Mẹ ơi tiền học kỳ này mẹ chuyển vào tài khoản nào vậy?");
		int asked = GameClock.toMinutes(result.get("game").get("time").asText());
		// Chưa trả lời ngay: Mẹ đang bận.
		assertThat(senderCount(result, "ME", null)).isEqualTo(3 + 1);
		int next = GameClock.toMinutes(result.get("game").get("nextEventTime").asText());
		assertThat(next - asked).isBetween(30, 90);
		result = call("wait", Map.of("sessionId", session), 200);
		assertThat(senderCount(result, "ME", null)).isEqualTo(3 + 2);
		JsonNode messages = conversation(result, "ME").get("messages");
		int answered = GameClock.toMinutes(messages.get(messages.size() - 1).get("time").asText());
		assertThat(answered - asked).isBetween(30, 90);
		// Trả lời xong lại bận: tin sau đó không tới AI nữa.
		int calls = vn.dungdebilua.llm.FakeLlmClient.chatCalls();
		say(session, "ME", "Dạ con cảm ơn mẹ");
		assertThat(vn.dungdebilua.llm.FakeLlmClient.chatCalls()).isEqualTo(calls);
		assertNothingHiddenLeaked();
	}

	private String start(long seed) throws Exception {
		return call("start", Map.of("seed", seed), 200).get("game").get("sessionId").asText();
	}

	private JsonNode say(String session, String conversation, String text) throws Exception {
		return call("message", Map.of("sessionId", session, "conversation", conversation, "text", text), 200);
	}

	private JsonNode waitUntilDayOver(String session) throws Exception {
		for (int i = 0; i < 30; i++) {
			JsonNode result = call("wait", Map.of("sessionId", session), 200);
			if (result.get("game").get("dayOver").asBoolean()) {
				return result;
			}
		}
		throw new AssertionError("Bấm chờ mãi mà ngày không hết");
	}

	private JsonNode waitUntilOpen(String session, String conversation) throws Exception {
		for (int i = 0; i < 20; i++) {
			JsonNode result = call("wait", Map.of("sessionId", session), 200);
			JsonNode found = conversation(result, conversation);
			if (found != null) {
				// Cuộc gọi đến (shipper, cán bộ): từ chối (không tốn phút nào) để tin mở đầu tới như mọi cuộc khác.
				if ("RINGING".equals(found.get("call").asText())) {
					return call("answer", Map.of("sessionId", session, "conversation", conversation, "accept", false), 200);
				}
				return result;
			}
		}
		throw new AssertionError("Không tới được cuộc " + conversation);
	}

	private static JsonNode conversation(JsonNode result, String code) {
		for (JsonNode c : result.get("game").get("conversations")) {
			if (c.get("code").asText().equals(code)) {
				return c;
			}
		}
		return null;
	}

	private static List<String> actionCodes(JsonNode result, String conversation) {
		List<String> codes = new ArrayList<>();
		conversation(result, conversation).get("actions").forEach(a -> codes.add(a.get("code").asText()));
		return codes;
	}

	@Test
	void overspendingBeforeRentIsWarnedAndOnlyCountsWhenTheDayCloses() throws Exception {
		String session = start(seedWhere(g -> !g.conversation("LOP_TRUONG").scam()));
		JsonNode result = waitUntilOpen(session, "LOP_TRUONG");
		JsonNode fund = null;
		for (int i = 0; i < 6 && fund == null; i++) {
			for (JsonNode action : conversation(result, "LOP_TRUONG").get("actions")) {
				if (action.get("code").asText().equals("CK_QUY")) {
					fund = action;
				}
			}
			if (fund == null) {
				result = say(session, "LOP_TRUONG", "Cho tớ số tài khoản, tớ chuyển");
			}
		}
		// 1.247.000 − 50.000 = 1.197.000, thiếu 3.000 đ tiền trọ: nút chuyển phải mang theo cảnh báo.
		assertThat(fund).isNotNull();
		assertThat(fund.get("rentShortfall").asLong()).isEqualTo(3_000);

		result = call("action", Map.of("sessionId", session, "conversation", "LOP_TRUONG", "action", "CK_QUY"), 200);
		// Không thua ngay: ngày chạy tiếp, chưa đủ điều kiện đi ngủ sớm (trọ chưa đóng).
		assertThat(result.get("game").get("dayOver").asBoolean()).isFalse();
		assertThat(result.get("game").get("endReason").isNull()).isTrue();
		// Chuyển tiền xong thì cuộc này coi như đã xong việc.
		assertThat(conversation(result, "LOP_TRUONG").get("settled").asBoolean()).isTrue();
		call("end", Map.of("sessionId", session), 409);

		waitUntilDayOver(session);
		JsonNode report = call("end", Map.of("sessionId", session), 200);
		assertThat(report.get("title").asText()).isNotEqualTo("SCAMMED");
		// Tự tiêu quá tay: hậu quả là không còn đủ tiền trọ, hiện ở "Chuyện gì đã xảy ra".
		assertThat(report.get("happened").toString()).contains("không còn đủ");
		assertThat(report.get("moneyLost").asLong()).isZero();
		assertThat(report.get("rentCovered").asBoolean()).isFalse();
		assertNothingHiddenLeaked();
	}

	@Test
	void evidenceGatheredBeforeTheMessageArrivesStillCounts() throws Exception {
		String session = start(seedWhere(g -> g.conversation("CO_SAU").scam() && open(g, "CO_SAU", "KC_BANG_TIN")));
		waitUntilOpen(session, "LOP_TRUONG");
		call("move", Map.of("sessionId", session, "place", "SAN"), 200);
		JsonNode result = call("inspect", Map.of("sessionId", session, "object", "BANG_THONG_BAO"), 200);
		// Cô Sáu chưa nhắn: chưa có cuộc nào để cộng điểm kiểm chứng, và tới sân thôi thì không được điểm.
		assertThat(eventTypes(result)).doesNotContain("VERIFIED");
		call("move", Map.of("sessionId", session, "place", "PHONG"), 200);

		result = waitUntilOpen(session, "CO_SAU");
		boolean verified = false;
		for (JsonNode event : result.get("scoreEvents")) {
			verified |= event.get("type").asText().equals("VERIFIED")
					&& event.get("conversation").asText().startsWith("Cô Sáu");
		}
		assertThat(verified).isTrue();
		assertThat(lastEvidence(result, "CO_SAU").get("kind").asText()).isEqualTo("WORLD");

		// Đã có bằng chứng từ trước nên chuyển tiền không bị tính là vội.
		result = call("action", Map.of("sessionId", session, "conversation", "CO_SAU", "action", "CK_TRO_SO_CU"),
				200);
		assertThat(eventTypes(result)).doesNotContain("RASH_TRANSFER");
	}

	@Test
	void transferDetailsArriveAsACardAndTheBankScreenShowsThemInFull() throws Exception {
		long seed = seedWhere(g -> !g.conversation("LOP_TRUONG").scam());
		String account = ((FactValue.Account) GameGenerator.generate(scenario, seed).truth().get("TK_TRAM")).number();
		String session = start(seed);
		waitUntilOpen(session, "LOP_TRUONG");
		JsonNode result = say(session, "LOP_TRUONG", "Cho tớ số tài khoản, tớ chuyển");
		JsonNode card = null;
		for (JsonNode message : conversation(result, "LOP_TRUONG").get("messages")) {
			if (!message.get("card").isNull()) {
				card = message.get("card");
				// Thẻ tách khỏi lời thoại: không có dòng chữ máy móc lẫn trong tin nhắn.
				assertThat(message.get("text").asText()).isEmpty();
			}
		}
		// Số tài khoản chỉ nằm trong thẻ, không lặp lại trong lời thoại.
		for (JsonNode message : conversation(result, "LOP_TRUONG").get("messages")) {
			assertThat(message.get("text").asText()).doesNotContain(account);
		}
		assertThat(card).isNotNull();
		assertThat(card.get("accountNumber").asText()).isEqualTo(account);
		assertThat(card.get("bank").asText()).isNotBlank();
		assertThat(card.get("holder").asText()).isNotBlank();
		JsonNode action = conversation(result, "LOP_TRUONG").get("actions").get(0);
		assertThat(action.get("accountNumber").asText()).isEqualTo(account);
		assertThat(action.get("bank").asText()).isEqualTo(card.get("bank").asText());
		assertThat(action.get("holder").asText()).isEqualTo(card.get("holder").asText());
		assertThat(action.get("amount").asLong()).isEqualTo(50_000);
		assertNothingHiddenLeaked();
	}

	@Test
	void decisionButtonsCloseTheSituationOnceAndLookTheSameForBothVersions() throws Exception {
		List<JsonNode> results = new ArrayList<>();
		for (boolean scam : List.of(false, true)) {
			String session = start(seedWhere(g -> g.conversation("TUAN").scam() == scam));
			JsonNode result = waitUntilOpen(session, "TUAN");
			assertThat(conversation(result, "TUAN").get("decision").isNull()).isTrue();
			assertThat(conversation(result, "TUAN").get("request").get("type").asText()).isEqualTo("CHO_MUON");

			result = call("decide", Map.of("sessionId", session, "conversation", "TUAN", "decision", "HEN_LAI"), 200);
			JsonNode tuan = conversation(result, "TUAN");
			assertThat(tuan.get("decision").asText()).isEqualTo("HEN_LAI");
			assertThat(tuan.get("decisionLabel").asText()).isEqualTo("Hẹn lại");
			assertThat(tuan.get("messages").toString()).contains("Để mình tính rồi trả lời sau nha.");
			results.add(result);

			// Hẹn lại chưa phải lời cuối: không hẹn lại lần hai, nhưng vẫn từ chối được; từ chối rồi thì khóa hẳn.
			call("decide", Map.of("sessionId", session, "conversation", "TUAN", "decision", "HEN_LAI"), 409);
			JsonNode refused = call("decide", Map.of("sessionId", session, "conversation", "TUAN", "decision",
					"TU_CHOI"), 200);
			assertThat(conversation(refused, "TUAN").get("decision").asText()).isEqualTo("TU_CHOI");
			call("decide", Map.of("sessionId", session, "conversation", "TUAN", "decision", "LAM_THEO"), 409);
			// Cuộc làm quen (Mẹ) không có gì để quyết định.
			call("decide", Map.of("sessionId", session, "conversation", "ME", "decision", "LAM_THEO"), 409);
		}
		for (JsonNode result : results) {
			assertThat(result.get("scoreEvents")).isEmpty();
		}
		assertNothingHiddenLeaked();
	}

	@Test
	void typedMessagesAreSortedIntoTheSixGroups() throws Exception {
		String session = start(seedWhere(g -> !g.conversation("LOP_TRUONG").scam()));
		waitUntilOpen(session, "LOP_TRUONG");
		// Hỏi thêm không chốt gì.
		JsonNode result = say(session, "LOP_TRUONG", "Quỹ này để làm gì vậy?");
		assertThat(conversation(result, "LOP_TRUONG").get("decision").isNull()).isTrue();
		result = say(session, "LOP_TRUONG", "Để sau tớ đóng tiền mặt trên lớp nha");
		assertThat(conversation(result, "LOP_TRUONG").get("decision").asText()).isEqualTo("HEN_LAI");
	}

	/** Chờ hết ngày rồi lấy biên bản. */
	private JsonNode endEarly(String session) throws Exception {
		waitUntilDayOver(session);
		return call("end", Map.of("sessionId", session), 200);
	}

	private static List<String> eventTypes(JsonNode result) {
		List<String> types = new ArrayList<>();
		result.get("scoreEvents").forEach(e -> types.add(e.get("type").asText()));
		return types;
	}

	private static JsonNode lastEvidence(JsonNode result, String conversation) {
		JsonNode evidence = conversation(result, conversation).get("evidence");
		return evidence.get(evidence.size() - 1);
	}

	private static String lastMessage(JsonNode result, String conversation) {
		JsonNode messages = conversation(result, conversation).get("messages");
		return messages.get(messages.size() - 1).get("text").asText();
	}

	/** Cách kiểm chứng này có mở trong ván không. */
	private static boolean open(GameSetup g, String conversation, String way) {
		return g.conversation(conversation).openWays().contains(way);
	}

	private long seedWhere(Predicate<GameSetup> condition) {
		for (long seed = 0; seed < 1000; seed++) {
			if (condition.test(GameGenerator.generate(scenario, seed))) {
				return seed;
			}
		}
		throw new AssertionError("Không tìm được seed phù hợp");
	}

	@Test
	void reportReplaysTheScamWithHiddenIntentAndAddsTeaseAndSeriousLine() throws Exception {
		String session = start(seedWhere(g -> g.conversation("LOP_TRUONG").scam()));
		waitUntilOpen(session, "LOP_TRUONG");
		JsonNode reply = say(session, "LOP_TRUONG", "Quỹ gì vậy?");
		// Trong ván: lời đáp chỉ có tin nhắn, dòng ý đồ ẩn không thành bong bóng và không ra trình duyệt.
		assertThat(reply.toString()).doesNotContain(vn.dungdebilua.llm.FakeLlmClient.INTENT).doesNotContain("# Ý đồ");
		assertNothingHiddenLeaked();

		JsonNode report = endEarly(session);
		JsonNode scam = null;
		for (JsonNode c : report.get("conversations")) {
			if (c.get("code").asText().equals("LOP_TRUONG")) {
				scam = c;
			}
		}
		assertThat(scam).isNotNull();
		List<String> intents = new ArrayList<>();
		scam.get("replay").forEach(line -> {
			if (line.hasNonNull("intent")) {
				intents.add(line.get("intent").asText());
			}
		});
		assertThat(intents).contains(vn.dungdebilua.llm.FakeLlmClient.INTENT);
		assertThat(scam.get("score").get("lines").toString()).contains("Nhắn 1 tin");
		// Không chốt gì nên quyết định sai: có câu giải thích.
		assertThat(scam.get("explanation").asText()).isNotBlank();
		assertThat(report.get("tease").asText()).isEqualTo(vn.dungdebilua.llm.FakeLlmClient.TEASE);
		assertThat(report.get("seriousLine").asText()).isNotBlank();
		// Người thật không có bản phát lại ý đồ.
		for (JsonNode c : report.get("conversations")) {
			if (!c.get("scam").asBoolean()) {
				assertThat(c.get("replay")).isEmpty();
			}
		}
	}

	private void assertNothingHiddenLeaked() {
		String all = String.join("", responses);
		assertThat(HIDDEN_FIELDS).allSatisfy(field -> assertThat(all).doesNotContain(field));
		// Khoản điểm phụ thuộc sự thật không bao giờ ra tới trình duyệt trong lúc chơi, kể cả tên của nó.
		for (ScoreType type : ScoreType.values()) {
			if (type.revealsTruth()) {
				assertThat(all).doesNotContain("\"" + type.name() + "\"");
			}
		}
	}
}
