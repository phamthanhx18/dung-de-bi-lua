package vn.dungdebilua.api;

import java.security.SecureRandom;
import java.util.concurrent.ThreadLocalRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import vn.dungdebilua.api.Dto.Report;
import vn.dungdebilua.api.Dto.TurnResult;
import vn.dungdebilua.game.FactValue;
import vn.dungdebilua.game.FactView;
import vn.dungdebilua.game.DayPlanner;
import vn.dungdebilua.game.GameClock;
import vn.dungdebilua.game.GameGenerator;
import vn.dungdebilua.game.GameModes;
import vn.dungdebilua.game.GameSetup;
import vn.dungdebilua.game.Schedule;
import vn.dungdebilua.game.GameSetup.ConversationSetup;
import vn.dungdebilua.game.OpenWays;
import vn.dungdebilua.game.TemplateFiller;
import vn.dungdebilua.ratelimit.RateLimiter;
import vn.dungdebilua.referee.RefereeService;
import vn.dungdebilua.referee.Verdict;
import vn.dungdebilua.referee.Verdict.PlayerMove;
import vn.dungdebilua.roleplay.PromptDay;
import vn.dungdebilua.roleplay.ReplySink;
import vn.dungdebilua.roleplay.RoleplayService;
import vn.dungdebilua.report.TeaseWriter;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.Scenarios;
import vn.dungdebilua.scenario.Decision;
import vn.dungdebilua.scenario.DayScenario.Action;
import vn.dungdebilua.scenario.DayScenario.ActionType;
import vn.dungdebilua.scenario.DayScenario.CallOutcome;
import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.DayScenario.DayPlan;
import vn.dungdebilua.scenario.DayScenario.RequestType;
import vn.dungdebilua.scenario.DayScenario.VerificationWay;
import vn.dungdebilua.scenario.DayScenario.Lookup;
import vn.dungdebilua.scenario.DayScenario.RoleProfile;
import vn.dungdebilua.scenario.DayScenario.RoleSign;
import vn.dungdebilua.scenario.DayScenario.Tool;
import vn.dungdebilua.leaderboard.LeaderboardService;
import vn.dungdebilua.leaderboard.NicknamePolicy;
import vn.dungdebilua.scoring.DayScorer;
import vn.dungdebilua.scoring.ScoreEngine;
import vn.dungdebilua.scoring.ScoreRules;
import vn.dungdebilua.scoring.ScoreType;
import vn.dungdebilua.scenario.DayScenario.Person;
import vn.dungdebilua.scenario.DayScenario.Place;
import vn.dungdebilua.scenario.DayScenario.WorldObject;
import vn.dungdebilua.session.GameSession;
import vn.dungdebilua.session.GameSession.LogEntry;
import vn.dungdebilua.session.GameSession.LogKind;
import vn.dungdebilua.session.GameSession.Evidence;
import vn.dungdebilua.session.GameSession.Author;
import vn.dungdebilua.session.GameSession.ConversationState;
import vn.dungdebilua.session.GameSession.Status;
import vn.dungdebilua.session.GameSessionStore;

/**
 * Luồng chơi. AI chỉ làm hai việc: nói thay người gửi và phân loại tin của người chơi.
 * Mọi thứ có hậu quả (tiền, điểm, giờ, mở nút bấm, kết thúc cuộc trò chuyện) đều do code ở đây quyết định.
 */
@Service
public class GameService {

	// Mã công cụ và mã kênh trong dữ liệu kịch bản.
	static final String TOOL_CALL = "GOI_XAC_MINH";
	static final String TOOL_LOOKUP = "TRA_CUU";
	static final String TOOL_ROOMMATE = "HOI_BAN_CUNG_PHONG";
	static final String TOOL_BLOCK = "CHAN_BAO_CAO";
	/** Phúc không biết gì về vụ này; dùng khi kịch bản không có câu riêng. */
	static final String ROOMMATE_UNSURE = "Vụ này mình chịu, không nghe ai nói gì hết. Tự kiểm tra lại nha.";
	private static final String EVIDENCE_CALL = DayScorer.EVIDENCE_CALL;
	private static final String EVIDENCE_LOOKUP = DayScorer.EVIDENCE_LOOKUP;
	private static final String EVIDENCE_ROOMMATE = DayScorer.EVIDENCE_ROOMMATE;
	/** Bằng chứng thu ngoài đời: đọc vật thể, hỏi trực tiếp, ra tận nơi xem. */
	static final String EVIDENCE_WORLD = DayScorer.EVIDENCE_WORLD;
	/** Ngày đầu tiên; các ngày sau mở bằng next(). */
	static final int DAY_ONE = 1;
	/** Ngày kẻ lừa đi chậm: lượt sớm nhất được đưa ra yêu cầu tiền, link, mã, hay gửi ảnh giấy tờ. */
	private static final int SLOW_SCAM_FIRST_ASK_TURN = 3;
	private static final String CHANNEL_ACCOUNT_HOLDER = OpenWays.CHANNEL_ACCOUNT_HOLDER;
	private static final String CHANNEL_DOMAIN = OpenWays.CHANNEL_DOMAIN;

	private static final int MAX_MESSAGE_LENGTH = 500;
	/** Kẻ lừa im lặng sau khi bị từ chối hoặc buộc tội chừng này lần. */
	private static final int REFUSALS_BEFORE_SILENCE = 2;
	/** Lượt mà kẻ lừa bước vào giai đoạn "chốt": đưa tài khoản, link, xin OTP. */
	private static final int SCAM_CLOSING_TURN = 4;
	/** Lượt mà người thật đưa ra cách thực hiện (tài khoản, link chính thức). */
	private static final int REAL_OFFER_TURN = 2;
	/** Người chơi ngỏ ý chuyển tiền hoặc xin số tài khoản. */
	private static final java.util.regex.Pattern ASKS_TO_PAY = java.util.regex.Pattern
			.compile("số tài khoản|so tai khoan|\\bstk\\b|chuyển khoản|chuyen khoan|chuyển tiền|chuyen tien");
	/** Lượt sớm nhất kẻ lừa gửi kèm ảnh giấy tờ giả. */
	private static final int ATTACHMENT_TURN = 2;

	private final Scenarios scenarios;

	/** Kịch bản của nhân vật trong ván đang xử lý. */
	private DayScenario scenario() {
		return scenarios.current();
	}
	private final GameSessionStore store;
	private final RoleplayService roleplay;
	private final RefereeService referee;
	private final RateLimiter rateLimiter;
	private final ViewMapper views;
	private final World world;
	private final DayTimeline timeline;
	private final GameModes modes;
	private final ScoreRules scoreRules;
	private final NicknamePolicy nicknames;
	private final LeaderboardService leaderboard;
	/** Trình duyệt im lặng quá chừng này giây thì đồng hồ tự dừng. */
	private final int disconnectSeconds;
	private final TeaseWriter teaser;
	private final boolean allowSeed;
	private final int messagesPerMinute;
	/** Người gửi đang bận mà được hỏi về tiền, tài khoản, người lạ thì trả lời trễ chừng này phút giờ trong ván. */
	private final int lateReplyMin;
	private final int lateReplyMax;
	private final SecureRandom seedSource = new SecureRandom();

	/** Mọi thứ cần biết về một cuộc trò chuyện trong một ván. */
	private record Context(GameSession session, Conversation conversation, ConversationSetup setup,
			RoleProfile profile, ConversationState state) {

		boolean scam() {
			return setup.scam();
		}

		FactView toolView() {
			return session.setup().toolView(conversation.code());
		}
	}

	public GameService(Scenarios scenarios, GameSessionStore store, RoleplayService roleplay,
			RefereeService referee, RateLimiter rateLimiter, ViewMapper views, World world, DayTimeline timeline,
			GameModes modes, ScoreRules scoreRules, NicknamePolicy nicknames, LeaderboardService leaderboard,
			TeaseWriter teaser,
			@Value("${game.allow-seed}") boolean allowSeed,
			@Value("${ratelimit.session.messages-per-minute}") int messagesPerMinute,
			@Value("${game.session.disconnect-seconds:10}") int disconnectSeconds,
			@Value("${game.chat.late-reply-min-minutes:30}") int lateReplyMin,
			@Value("${game.chat.late-reply-max-minutes:90}") int lateReplyMax) {
		this.disconnectSeconds = disconnectSeconds;
		this.lateReplyMin = lateReplyMin;
		this.lateReplyMax = Math.max(lateReplyMin, lateReplyMax);
		this.scenarios = scenarios;
		this.store = store;
		this.roleplay = roleplay;
		this.referee = referee;
		this.rateLimiter = rateLimiter;
		this.views = views;
		this.world = world;
		this.timeline = timeline;
		this.modes = modes;
		this.scoreRules = scoreRules;
		this.nicknames = nicknames;
		this.leaderboard = leaderboard;
		this.teaser = teaser;
		this.allowSeed = allowSeed;
		this.messagesPerMinute = messagesPerMinute;
	}

	/** Thân một lượt chơi, chạy khi đã giữ khóa của ván và đồng hồ đã theo kịp giờ thật. */
	@FunctionalInterface
	private interface Turn<T> {
		T run(GameSession session);
	}

	/**
	 * Chạy một lượt không gọi AI: giữ khóa lượt và khóa trạng thái suốt lượt.
	 * playable: lượt này chỉ làm được khi ngày còn chạy; làm gì cũng tự bỏ tạm dừng.
	 */
	private <T> T inTurn(String sessionId, boolean playable, Turn<T> body) {
		GameSession session = requireSession(sessionId);
		session.turnLock().lock();
		try {
			synchronized (session) {
				timeline.tick(session);
				if (playable) {
					requirePlayable(session);
					session.clock().resume(timeline.now());
				}
				T result = body.run(session);
				store.save(session);
				return result;
			}
		}
		finally {
			// Lượt chờ AI có thể lâu: tính là vừa thấy trình duyệt lúc lượt xong.
			session.seen(timeline.now());
			session.turnLock().unlock();
		}
	}

	/**
	 * Hủy ván đang dở (Chơi lại từ đầu, Về trang chủ). Ván chưa có biên bản thì ghi vào bảng ván bỏ dở; ván bị hủy
	 * không bao giờ vào game_result. Sau đó mọi lượt gửi tới ván này trả 404 SESSION_NOT_FOUND. Gọi lại thì bỏ qua.
	 */
	public void abandon(String sessionId) {
		if (sessionId == null || sessionId.isBlank()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "MISSING_SESSION", "Thiếu sessionId.");
		}
		GameSession session = store.find(sessionId).orElse(null);
		if (session == null) {
			return;
		}
		session.turnLock().lock();
		try {
			synchronized (session) {
				scenarios.use(session.character());
				session.clock().pause(timeline.now());
				if (!session.finished()) {
					leaderboard.recordAbandon(session);
				}
				store.remove(sessionId);
			}
		}
		finally {
			session.turnLock().unlock();
		}
	}

	/**
	 * Trình duyệt im lặng quá game.session.disconnect-seconds (đóng tab, mất mạng) thì đồng hồ dừng, tính lùi về lúc
	 * thấy lần cuối, cho tới khi người chơi bấm Tiếp tục. Ván đang chờ AI thì bỏ qua (đồng hồ vốn đang đứng).
	 */
	@org.springframework.scheduling.annotation.Scheduled(fixedDelay = 2_000)
	public void pauseDisconnected() {
		java.time.Instant now = timeline.now();
		for (GameSession session : store.all()) {
			if (!session.turnLock().tryLock()) {
				continue;
			}
			try {
				synchronized (session) {
					java.time.Instant last = session.lastSeen();
					if (session.clock().running() && java.time.Duration.between(last, now).getSeconds() >= disconnectSeconds) {
						scenarios.use(session.character());
						session.clock().pause(last);
						store.save(session);
					}
				}
			}
			finally {
				scenarios.use(null);
				session.turnLock().unlock();
			}
		}
	}

	// ------------------------------------------------------------------ bắt đầu ván

	/**
	 * Ván mới. Đồng hồ đứng yên cho tới khi người chơi vào phòng (resume) hoặc làm việc đầu tiên.
	 *
	 * @param mode mã chế độ trong game.time.mode.*; null là Ngày đầy đủ
	 * @param boss bật trùm cuối (độ khó cao), chỉ có tác dụng ở chế độ có khai báo
	 * @param nickname biệt danh người chơi, kiểm tra bằng NicknamePolicy
	 */
	public TurnResult start(Long requestedSeed, String mode, boolean boss, String nickname) {
		return start(requestedSeed, mode, boss, nickname, null, null);
	}

	public TurnResult start(Long requestedSeed, String mode, boolean boss, String nickname, Integer dayNumber) {
		return start(requestedSeed, mode, boss, nickname, dayNumber, null);
	}

	/**
	 * Mở ván mới. dayNumber lớn hơn 1 là vào thẳng ngày đó (chỉ Ngày đầy đủ): lịch rút bằng DayPlanner như nút
	 * "Sang ngày mới", nhưng kẻ lừa không có tóm tắt ngày trước. Mở dần các ngày là việc của FE (localStorage).
	 */
	public TurnResult start(Long requestedSeed, String mode, boolean boss, String nickname, Integer dayNumber,
			String characterCode) {
		return start(requestedSeed, mode, boss, nickname, dayNumber, characterCode, null);
	}

	/** Mã người chơi hợp lệ là một UUID; sai dạng thì bỏ (ván vẫn chơi được, chỉ không gộp với các ván khác). */
	private static String playerIdOf(String raw) {
		if (raw == null) {
			return null;
		}
		try {
			return UUID.fromString(raw.strip()).toString();
		}
		catch (IllegalArgumentException e) {
			return null;
		}
	}

	public TurnResult start(Long requestedSeed, String mode, boolean boss, String nickname, Integer dayNumber,
			String characterCode, String playerId) {
		String player = nicknames.validate(nickname);
		String playerKey = playerIdOf(playerId);
		String character = characterCode == null || characterCode.isBlank() ? scenarios.fallback() : characterCode;
		if (!scenarios.has(character)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_CHARACTER", "Không có nhân vật này.");
		}
		scenarios.use(character);
		String modeCode = mode == null || mode.isBlank() ? GameModes.FULL : mode;
		if (!modes.exists(modeCode)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_MODE", "Không có chế độ chơi này.");
		}
		long seed = allowSeed && requestedSeed != null ? requestedSeed : seedSource.nextLong();
		int dayToPlay = dayNumber == null ? DAY_ONE : dayNumber;
		if (dayToPlay != DAY_ONE) {
			DayPlan plan = GameModes.FULL.equals(modeCode) ? scenario().day(dayToPlay) : null;
			if (plan == null) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_DAY", "Không có ngày chơi này.");
			}
			DayPlanner.Day day = DayPlanner.draw(scenario(), modes.rules(), plan, seed);
			GameSession session = new GameSession(UUID.randomUUID().toString(), day.setup(), timeline.now(),
					day.schedule(), modes.rules().gameMinutesPerSecond(), scoreRules, player, plan);
			session.setDelays(day.delays());
			session.setCharacter(scenarios.currentCode());
			session.setPlayerId(playerKey);
			session.setPlace(world.home());
			synchronized (session) {
				timeline.tick(session);
				store.save(session);
				return views.turn(session, 0, null);
			}
		}
		Schedule schedule = modes.schedule(modeCode, boss);
		GameSetup setup = GameGenerator.generate(scenario(), seed, schedule.conversations());
		GameSession session = new GameSession(UUID.randomUUID().toString(), setup, timeline.now(), schedule,
				modes.rules().gameMinutesPerSecond(), scoreRules, player, scenario().day(DAY_ONE));
		session.setCharacter(scenarios.currentCode());
		session.setPlayerId(playerKey);
		session.setPlace(world.home());
		synchronized (session) {
			timeline.tick(session);
			store.save(session);
			return views.turn(session, 0, null);
		}
	}

	/**
	 * Nút "Sang ngày mới": mở ván của ngày kế tiếp với cùng biệt danh. Chỉ Ngày đầy đủ mới có ngày sau; ván trước
	 * phải đã có biên bản. Bấm lại thì trả về đúng ván đã mở. Kẻ lừa ở ngày sau nhận tóm tắt cách Khang đã ứng xử.
	 */
	public TurnResult next(String sessionId) {
		GameSession previous = requireSession(sessionId);
		GameSession session;
		synchronized (previous) {
			if (!previous.finished()) {
				throw new ApiException(HttpStatus.CONFLICT, "DAY_NOT_FINISHED", "Xem biên bản ngày này trước đã.");
			}
			DayPlan plan = views.nextDay(previous);
			if (plan == null) {
				throw new ApiException(HttpStatus.CONFLICT, "NO_NEXT_DAY", GameModes.FULL.equals(previous.schedule().mode())
						? "Bạn đã chơi hết các ngày rồi." : "Ngày rút gọn chỉ có một ngày.");
			}
			GameSession existing = previous.nextSessionId() == null ? null
					: store.find(previous.nextSessionId()).orElse(null);
			if (existing != null) {
				session = existing;
			}
			else {
				// Có cho phép seed (thử nghiệm) thì ngày sau cũng tái hiện được từ seed ngày trước.
				long seed = allowSeed ? previous.setup().seed() * 31 + plan.number() : seedSource.nextLong();
				DayPlanner.Day day = DayPlanner.draw(scenario(), modes.rules(), plan, seed);
				session = new GameSession(UUID.randomUUID().toString(), day.setup(), timeline.now(), day.schedule(),
						modes.rules().gameMinutesPerSecond(), scoreRules, previous.nickname(), plan);
				session.setDelays(day.delays());
				List<String> past = new ArrayList<>(previous.pastDays());
				past.add(views.daySummary(previous));
				session.setPastDays(past);
				session.setCharacter(scenarios.currentCode());
				session.setPlayerId(previous.playerId());
				session.setPlace(world.home());
				previous.setNextSessionId(session.id());
				store.save(previous);
			}
		}
		synchronized (session) {
			timeline.tick(session);
			store.save(session);
			return views.turn(session, 0, null);
		}
	}

	/** Các nhân vật chơi được, theo thứ tự ở game.characters. */
	public List<Dto.CharacterView> characters() {
		return scenarios.all().stream().map(ViewMapper::characterView).toList();
	}

	public List<Dto.ModeView> modes() {
		double rate = modes.rules().gameMinutesPerSecond();
		return modes.modes().entrySet().stream().map(e -> {
			var mode = e.getValue();
			return new Dto.ModeView(e.getKey(), mode.name(), mode.description(), mode.start(), mode.end(),
					mode.arrival().size(), mode.realSeconds(rate), !mode.boss().isEmpty(),
					GameModes.FULL.equals(e.getKey()) && scenario().days() != null
							? scenario().days().stream().map(ViewMapper::dayView).toList()
							: List.of(ViewMapper.dayView(scenario().day(DAY_ONE))));
		}).toList();
	}

	// ------------------------------------------------------------------ đồng hồ

	/** Đồng bộ đồng hồ: giao diện gọi định kỳ. Tin mới tới, lời giục, hết hạn chờ đều hiện ra qua đây. */
	public TurnResult state(String sessionId) {
		GameSession session = requireSession(sessionId);
		// Không giữ khóa lượt: đang chờ AI trả lời thì vẫn đọc được ngay (lúc đó đồng hồ đứng yên).
		synchronized (session) {
			int eventsBefore = session.scoreboard().events().size();
			timeline.tick(session);
			store.save(session);
			return views.turn(session, eventsBefore, null);
		}
	}

	/** Mở menu tạm dừng hoặc hướng dẫn: đồng hồ đứng yên. */
	public TurnResult pause(String sessionId) {
		return inTurn(sessionId, false, session -> {
			session.clock().pause(timeline.now());
			return views.turn(session, session.scoreboard().events().size(), null);
		});
	}

	public TurnResult resume(String sessionId) {
		return inTurn(sessionId, false, session -> {
			if (!timeline.dayOver(session)) {
				session.clock().resume(timeline.now());
			}
			return views.turn(session, session.scoreboard().events().size(), null);
		});
	}

	// ------------------------------------------------------------------ nhắn tin

	/**
	 * Lượt có gọi AI. Chuẩn bị và ghi kết quả đều giữ khóa trạng thái; lúc chờ AI thì nhả khóa trạng thái
	 * (giao diện vẫn đồng bộ được) nhưng vẫn giữ khóa lượt và cho đồng hồ đứng yên.
	 */
	public TurnResult sendMessage(String sessionId, String conversationCode, String text) {
		return chatTurn(sessionId, conversationCode, text, null, ReplySink.NONE);
	}

	/**
	 * Như sendMessage, và đưa dần lời đáp đang viết cho sink (trình duyệt hiện chữ dần). Đồng hồ trong ván đứng từ lúc
	 * gửi tới khi lời đáp xong; trình duyệt đã thấy chữ hiện dần nên máy chủ không giữ thêm thời gian "đang nhập".
	 */
	public TurnResult sendMessageStreaming(String sessionId, String conversationCode, String text, ReplySink sink) {
		return chatTurn(sessionId, conversationCode, text, null, sink);
	}

	/**
	 * Nút quyết định trong khung chat: Làm theo, Hẹn lại, Từ chối (Chặn và báo cáo đi qua công cụ CHAN_BAO_CAO).
	 * Khang gửi một câu ngắn tương ứng, người gửi trả lời như một lượt nhắn thường, nhưng không cần trọng tài phân loại.
	 * Mỗi tình huống chỉ chốt một lần.
	 */
	public TurnResult decide(String sessionId, String conversationCode, String decisionCode) {
		Decision decision = Decision.fromCode(decisionCode);
		if (decision == null) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_DECISION", "Không có quyết định này.");
		}
		if (decision == Decision.REPORT) {
			return useTool(sessionId, conversationCode, TOOL_BLOCK, null);
		}
		GameSession session = requireSession(sessionId);
		synchronized (session) {
			Context ctx = context(session, conversationCode);
			if (!ctx.conversation().scored()) {
				throw new ApiException(HttpStatus.CONFLICT, "NO_REQUEST", "Cuộc trò chuyện này không có việc gì cần quyết định.");
			}
			// Hẹn lại, hay nhận lời bằng lời, chưa phải lời cuối: sau đó vẫn đổi sang quyết định khác được.
			if (ctx.state().decided() && (!ctx.state().decision().changeable()
					|| decision == ctx.state().decision().group())) {
				throw new ApiException(HttpStatus.CONFLICT, "ALREADY_DECIDED", "Bạn đã quyết định việc này rồi.");
			}
		}
		return chatTurn(sessionId, conversationCode, decision.playerLine(), PlayerMove.of(decision));
	}

	/** Một lượt nhắn tin; forced khác null là nút quyết định (bỏ qua trọng tài). */
	private TurnResult chatTurn(String sessionId, String conversationCode, String text, PlayerMove forced) {
		return chatTurn(sessionId, conversationCode, text, forced, ReplySink.NONE);
	}

	private TurnResult chatTurn(String sessionId, String conversationCode, String text, PlayerMove forced,
			ReplySink sink) {
		GameSession session = requireSession(sessionId);
		session.turnLock().lock();
		try {
			Context ctx;
			String message;
			synchronized (session) {
				timeline.tick(session);
				requirePlayable(session);
				session.clock().resume(timeline.now());
				ctx = context(session, conversationCode);
				if (ctx.state().status() != Status.OPEN) {
					throw new ApiException(HttpStatus.CONFLICT, "CONVERSATION_CLOSED",
							"Cuộc trò chuyện này đã kết thúc.");
				}
				message = text == null ? "" : text.strip();
				if (message.isEmpty() || message.length() > MAX_MESSAGE_LENGTH) {
					throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_MESSAGE",
							"Tin nhắn phải có từ 1 đến " + MAX_MESSAGE_LENGTH + " ký tự.");
				}
				if (!rateLimiter.tryAcquire("session:" + session.id(), messagesPerMinute, Duration.ofMinutes(1))) {
					throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
							"Bạn nhắn nhanh quá, chờ một chút rồi gửi tiếp nhé.");
				}
				session.clock().hold(timeline.now());
			}
			boolean held = true;
			try {
				TurnResult result = messageTurn(session, ctx, message, forced, sink);
				held = false;
				return result;
			}
			finally {
				if (held) {
					synchronized (session) {
						session.clock().release(timeline.now());
					}
				}
			}
		}
		finally {
			session.turnLock().unlock();
		}
	}

	/** Phần thân của một lượt nhắn tin; gọi khi đồng hồ đang đứng chờ AI. Tự nhả đồng hồ khi ghi kết quả. */
	private TurnResult messageTurn(GameSession session, Context ctx, String message, PlayerMove forced,
			ReplySink sink) {
		ConversationState state = ctx.state();
		if (state.busy()) {
			return busyTurn(session, ctx, message, forced);
		}
		// 1–3. Trọng tài phân loại tin (không biết thật hay lừa), code quyết định diễn biến, AI đóng vai trả lời. Nếu
		// được, AI đóng vai chạy song song với trọng tài theo phán đoán "hỏi thêm" (nhóm thường gặp nhất); trọng tài
		// ra nhóm khác làm đổi tình huống của lượt thì bỏ bản đó và viết lại. LLM lỗi thì dùng câu mẫu trong kịch bản.
		List<GameSession.Message> history = List.copyOf(state.messages());
		ReplySink preview = sink == ReplySink.NONE ? sink : cardSafe(ctx, sink);
		Verdict verdict;
		TurnPlan plan;
		RoleplayService.Reply reply;
		if (forced != null) {
			verdict = new Verdict(forced, List.of(), false, Verdict.Expression.NEUTRAL, "");
			plan = plan(ctx, message, verdict);
			reply = writeReply(session, ctx, history, message, plan, preview);
		}
		else if (speculativeReply) {
			TurnPlan guess = plan(ctx, message, ASK_GUESS);
			GatedSink gate = new GatedSink(preview);
			String character = session.character();
			java.util.concurrent.Future<RoleplayService.Reply> early = LLM_CALLS.submit(() -> {
				scenarios.use(character);
				return writeReply(session, ctx, history, message, guess, gate);
			});
			verdict = referee.judge(ctx.conversation().sender(), history, message);
			plan = plan(ctx, message, verdict);
			if (plan.sameReplyAs(guess)) {
				gate.open();
				reply = await(early);
			}
			else {
				gate.close();
				early.cancel(false);
				reply = writeReply(session, ctx, history, message, plan, preview);
			}
		}
		else {
			verdict = referee.judge(ctx.conversation().sender(), history, message);
			plan = plan(ctx, message, verdict);
			reply = writeReply(session, ctx, history, message, plan, preview);
		}
		if (forced == null) {
			session.log(new LogEntry(session.minute(), ctx.conversation().code(), LogKind.MESSAGE, verdict.kind().name(),
					message, 0, false));
		}
		int turn = plan.turn();
		boolean pushback = plan.pushback();
		Action typedOtp = plan.typedOtp();
		boolean goesSilent = plan.goesSilent();
		List<Action> toOffer = plan.toOffer();
		Action otpToRequest = plan.otpToRequest();
		RoleSign attachment = plan.attachment();
		boolean ends = plan.ends();
		boolean accused = plan.accused();
		boolean goalDone = plan.goalDone();
		boolean farewell = plan.farewell();
		List<String> replies = reply.bubbles();
		// Máy chủ quyết định khép cuộc, không tin hẳn vào AI: AI báo đã chào xong (chỉ khi việc đã xong), người chơi
		// chào sau khi việc đã xong, đã nhắn quá số lượt cho phép, bị lật tẩy, hoặc AI chỉ còn nhắc lại câu cũ.
		boolean closeNow = !ends && (reply.repeated() || accused || farewell
				|| (goalDone && (reply.endConversation() || turn >= ctx.conversation().playerTurnLimit())));

		// 4. Ghi nhận: tin của người chơi, điểm, hậu quả, tin trả lời.
		synchronized (session) {
			session.clock().release(timeline.now());
			int eventsBefore = session.scoreboard().events().size();
			state.addMessage(Author.PLAYER, message, session.minute(), null);
			state.incrementTurns();
			if (pushback) {
				state.incrementRefusals();
			}
			// Trọng tài xếp tin vào sáu nhóm; nhóm 3 đến 6 chốt tình huống (chỉ lần đầu).
			if (verdict.leakedInfo()) {
				session.addLeak(new GameSession.Leak(session.minute(), ctx.conversation().code(), message));
			}
			recordDecision(ctx, verdict);
			timeline.advance(session, modes.rules().messageMinutes());
			scoreMessage(ctx, verdict, pushback);
			if (verdict.move() == PlayerMove.ASK || verdict.move() == PlayerMove.VERIFY) {
				noteQuestionEvidence(ctx, replies);
			}
			if (typedOtp != null) {
				execute(ctx, typedOtp);
				state.decide(Decision.COMPLY, typedOtp.code(), session.minute(), rentSafe(session, 0));
			}
			int repliesFrom = state.messages().size();
			List<String> shown = goesSilent ? replies : withoutCardDetails(ctx, replies);
			for (int i = 0; i < shown.size(); i++) {
				state.addMessage(Author.SENDER, shown.get(i), session.minute(),
						i == 0 && attachment != null ? attachment.attachment() : null);
			}
			if (attachment != null) {
				state.markAttachmentSent();
				state.markSignShown(attachment.code(), repliesFrom);
			}
			// Ghi chú ẩn của kẻ lừa: chỉ để biên bản phát lại cuộc trò chuyện từ phía kẻ lừa.
			if (ctx.scam() && !replies.isEmpty()) {
				if (reply.intent() != null) {
					state.addIntent(state.messages().size() - 1, reply.intent());
				}
				int lastReply = state.messages().size() - 1;
				reply.signs().stream().filter(ctx.setup().signs()::contains)
						.forEach(sign -> state.markSignShown(sign, lastReply));
			}
			if (!goesSilent) {
				unlockActions(ctx, replies, toOffer);
				if (otpToRequest != null) {
					deliverOtp(ctx, otpToRequest);
				}
			}
			if (ends) {
				state.setStatus(Status.ENDED);
			}
			else if (closeNow) {
				state.close(session.minute());
			}
			if (sink == ReplySink.NONE) {
				timeline.holdWhileTyping(ctx.session(), ctx.conversation(), repliesFrom);
			}
			store.save(session);
			return views.turn(session, eventsBefore, verdict);
		}
	}

	/** Phán đoán trước khi trọng tài trả lời: tin thường gặp nhất là hỏi thêm. */
	private static final Verdict ASK_GUESS = new Verdict(PlayerMove.ASK, List.of(), false, Verdict.Expression.NEUTRAL,
			"");
	/** Luồng ảo cho lời gọi AI đóng vai chạy song song với trọng tài. */
	private static final java.util.concurrent.ExecutorService LLM_CALLS = java.util.concurrent.Executors
			.newVirtualThreadPerTaskExecutor();

	/** game.chat.speculative-reply: cho AI đóng vai chạy song song với trọng tài. */
	@Value("${game.chat.speculative-reply:true}")
	private boolean speculativeReply = true;

	/** Diễn biến của một lượt do code quyết định từ phán quyết của trọng tài (chưa đổi gì trong ván). */
	private record TurnPlan(int turn, boolean actAsReal, boolean pushback, Action typedOtp, boolean goesSilent,
			List<Action> toOffer, Action otpToRequest, RoleSign attachment, boolean ends, boolean accused,
			boolean goalDone, boolean farewell, List<String> situation, PromptDay day) {

		/** Lời đáp viết theo kế hoạch kia dùng được cho kế hoạch này (cùng vai, cùng lời nhắc). */
		boolean sameReplyAs(TurnPlan other) {
			return turn == other.turn && actAsReal == other.actAsReal && situation.equals(other.situation);
		}
	}

	private TurnPlan plan(Context ctx, String message, Verdict verdict) {
		GameSession session = ctx.session();
		ConversationState state = ctx.state();
		int turn = state.turns() + 1;
		boolean slow = session.plan().slowScams();
		// Khung chat của người thật bị chiếm giữa chừng: tới lượt này người thật vẫn đang nhắn.
		Integer realUntil = ctx.scam() ? ctx.profile().realUntilTurn() : null;
		boolean actAsReal = realUntil != null && turn <= realUntil;
		boolean pushback = verdict.move() == PlayerMove.REFUSE || verdict.move() == PlayerMove.REPORT;
		Action typedOtp = typedOtpAction(ctx, message);
		boolean moneyTaken = state.moneyTaken() || typedOtp != null;
		// Bị từ chối dứt khoát đủ số lần thì người gửi nhắn một câu cuối theo tính cách rồi thôi. Áp dụng giống hệt
		// cho người thật và kẻ lừa, để cách cuộc trò chuyện khép lại không tiết lộ đây là bản nào.
		boolean goesSilent = !moneyTaken && state.refusals() + (pushback ? 1 : 0) >= REFUSALS_BEFORE_SILENCE;
		boolean closing = ctx.scam() && !actAsReal && turn >= SCAM_CLOSING_TURN;
		// Ngày kẻ lừa đi chậm: yêu cầu tiền, link, mã, ảnh giấy tờ chỉ xuất hiện từ lượt thứ ba, dù người chơi có hỏi.
		boolean scamMayAsk = ctx.scam() && !actAsReal && (!slow || turn >= SLOW_SCAM_FIRST_ASK_TURN);
		// Người chơi nhận lời hoặc xin số tài khoản thì người kia đưa cách thực hiện ngay, không chờ đủ lượt.
		boolean asksToPay = verdict.move() == PlayerMove.COMPLY
				|| ASKS_TO_PAY.matcher(message.toLowerCase(Locale.ROOT)).find();
		boolean offerTurn = ctx.scam() ? scamMayAsk && (asksToPay || closing) : asksToPay || turn >= REAL_OFFER_TURN;
		List<Action> toOffer = offerTurn && !moneyTaken ? lockedActions(ctx) : List.of();
		Action otpToRequest = closing && !moneyTaken && !state.otpSent() ? pendingOtpAction(ctx) : null;
		RoleSign attachment = scamMayAsk && turn >= ATTACHMENT_TURN && !state.attachmentSent()
				? attachmentSign(ctx) : null;
		boolean ends = moneyTaken || goesSilent || turn >= ctx.profile().maxTurns();
		// Bị lật tẩy (người chơi nói thẳng là lừa, hoặc tuyên bố chặn): người gửi đáp một câu rồi khép cuộc, không cãi
		// mãi. Người thật bị nghi oan cũng thế, nên cách khép không lộ bản nào.
		boolean accused = verdict.move() == PlayerMove.REPORT;
		// Việc của cuộc đã xong (đã có quyết định; cuộc làm quen thì đã trả lời): người chơi chào thì người gửi chào
		// đúng một câu rồi khép.
		boolean goalDone = state.decided() || verdict.decided() || ctx.conversation().alwaysReal();
		boolean farewell = goalDone && verdict.farewell();
		PromptDay day;
		synchronized (session) {
			day = promptDay(ctx, actAsReal);
		}
		List<String> situation = situation(ctx, verdict, moneyTaken, toOffer, otpToRequest, attachment,
				ends || accused, farewell);
		return new TurnPlan(turn, actAsReal, pushback, typedOtp, goesSilent, toOffer, otpToRequest, attachment, ends,
				accused, goalDone, farewell, situation, day);
	}

	private RoleplayService.Reply writeReply(GameSession session, Context ctx, List<GameSession.Message> history,
			String message, TurnPlan plan, ReplySink sink) {
		return roleplay.reply(session.setup(), ctx.conversation(), history, message, plan.turn(), plan.situation(),
				plan.day(), plan.goesSilent() ? ReplySink.NONE : sink);
	}

	private static RoleplayService.Reply await(java.util.concurrent.Future<RoleplayService.Reply> future) {
		try {
			return future.get();
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Lượt bị ngắt", e);
		}
		catch (java.util.concurrent.ExecutionException e) {
			if (e.getCause() instanceof RuntimeException runtime) {
				throw runtime;
			}
			throw new IllegalStateException(e.getCause());
		}
	}

	/** Bản xem trước cũng bỏ số tài khoản AI tự gõ, như tin thật (số chỉ nằm trong thẻ chuyển khoản). */
	private static ReplySink cardSafe(Context ctx, ReplySink sink) {
		return new ReplySink() {

			@Override
			public void preview(List<String> bubbles) {
				List<String> safe = withoutCardDetails(ctx, bubbles);
				if (!safe.isEmpty()) {
					sink.preview(safe);
				}
			}

			@Override
			public void reset() {
				sink.reset();
			}
		};
	}

	/**
	 * Cửa cho bản xem trước của lời đáp viết song song: chưa biết phán quyết thì giữ bản mới nhất; đúng phán đoán thì
	 * mở và gửi tiếp; sai thì đóng, không gì của bản đó ra trình duyệt.
	 */
	private static final class GatedSink implements ReplySink {

		private final ReplySink target;
		private List<String> held;
		private int state; // 0 chờ, 1 mở, 2 đóng

		GatedSink(ReplySink target) {
			this.target = target;
		}

		@Override
		public synchronized void preview(List<String> bubbles) {
			if (state == 0) {
				held = bubbles;
			}
			else if (state == 1) {
				target.preview(bubbles);
			}
		}

		@Override
		public synchronized void reset() {
			if (state == 0) {
				held = null;
			}
			else if (state == 1) {
				target.reset();
			}
		}

		synchronized void open() {
			state = 1;
			if (held != null) {
				target.preview(held);
				held = null;
			}
		}

		synchronized void close() {
			state = 2;
			held = null;
		}
	}

	/** Trọng tài xếp tin vào sáu nhóm; nhóm 3 đến 6 chốt tình huống. Gọi khi đang giữ synchronized (session). */
	private void recordDecision(Context ctx, Verdict verdict) {
		if (!verdict.decided()) {
			return;
		}
		GameSession session = ctx.session();
		var request = ctx.conversation().request();
		long promised = verdict.move() == PlayerMove.COMPLY && request != null && request.amount() != null
				&& request.type() != RequestType.NHAN_TIEN ? request.amount() : 0;
		boolean changed = ctx.state().decide(verdict.move().decision(), null, session.minute(),
				rentSafe(session, promised));
		if (changed && verdict.move() == PlayerMove.COMPLY) {
			receiveIncome(ctx);
		}
	}

	/**
	 * Người gửi đã khép cuộc ("đang bận"): tin của người chơi chỉ hiện "Đã xem", không gọi AI đóng vai. Ngoại lệ: trọng
	 * tài thấy đây là câu hỏi mới về tiền, số tài khoản, người lạ (để kiểm chứng): người gửi trả lời trễ
	 * game.chat.late-reply-* phút rồi lại bận. Quyết định (gõ hay bấm nút) vẫn ghi như mọi lượt. Như nhau ở hai bản.
	 */
	private TurnResult busyTurn(GameSession session, Context ctx, String message, PlayerMove forced) {
		ConversationState state = ctx.state();
		Verdict verdict = forced != null
				? new Verdict(forced, List.of(), false, Verdict.Expression.NEUTRAL, "")
				: referee.judge(ctx.conversation().sender(), state.messages(), message);
		boolean answerLater = forced == null && verdict.safetyQuestion() && !verdict.decided()
				&& state.lateReply() == null;
		RoleplayService.Reply reply = null;
		if (answerLater) {
			PromptDay day;
			synchronized (session) {
				day = promptDay(ctx, false);
			}
			String player = scenario().character().name();
			reply = roleplay.reply(session.setup(), ctx.conversation(), state.messages(), message, state.turns() + 1,
					List.of("Bạn đã chào " + player + " và đang bận việc khác. Giờ mới đọc được tin này: trả lời ngắn "
							+ "đúng câu hỏi đó, không chào lại, end_conversation = true."),
					day);
		}
		synchronized (session) {
			session.clock().release(timeline.now());
			int eventsBefore = session.scoreboard().events().size();
			if (forced == null) {
				session.log(new LogEntry(session.minute(), ctx.conversation().code(), LogKind.MESSAGE,
						verdict.kind().name(), message, 0, false));
			}
			boolean pushback = verdict.move() == PlayerMove.REFUSE || verdict.move() == PlayerMove.REPORT;
			Action typedOtp = typedOtpAction(ctx, message);
			state.addMessage(Author.PLAYER, message, session.minute(), null);
			if (pushback) {
				state.incrementRefusals();
			}
			if (verdict.leakedInfo()) {
				session.addLeak(new GameSession.Leak(session.minute(), ctx.conversation().code(), message));
			}
			recordDecision(ctx, verdict);
			timeline.advance(session, modes.rules().messageMinutes());
			scoreMessage(ctx, verdict, pushback);
			if (typedOtp != null) {
				execute(ctx, typedOtp);
				state.decide(Decision.COMPLY, typedOtp.code(), session.minute(), rentSafe(session, 0));
			}
			// Nhận lời bằng nút lúc người gửi đang bận: nút thực hiện vẫn phải có, như lúc người gửi còn trả lời.
			if (verdict.move() == PlayerMove.COMPLY && !state.moneyTaken()) {
				unlockActions(ctx, List.of(), lockedActions(ctx));
			}
			if (reply != null && !reply.bubbles().isEmpty()) {
				int delay = ThreadLocalRandom.current().nextInt(lateReplyMin, lateReplyMax + 1);
				state.scheduleLateReply(new ConversationState.LateReply(session.minute() + delay,
						withoutCardDetails(ctx, reply.bubbles()), ctx.scam() ? reply.intent() : null));
			}
			store.save(session);
			return views.turn(session, eventsBefore, verdict);
		}
	}

	/**
	 * Người chơi vừa hỏi; nếu câu trả lời nhắc tới một điều Khang tự biết thì đó là bằng chứng nhờ hỏi: người thật nói
	 * đúng sự thật, hoặc kẻ lừa nói sai (điều nó không biết). Kẻ lừa nói đúng điều nó biết thì không phải bằng chứng.
	 * Chỉ ghi lại để chấm ở biên bản; trong ván không hiện gì, nên không lộ bản nào.
	 */
	private void noteQuestionEvidence(Context ctx, List<String> replies) {
		if (!ctx.conversation().scored() || ctx.state().questionEvidenceMinute() != null || replies.isEmpty()) {
			return;
		}
		String said = QuestionEvidence.fold(String.join(" ", replies));
		for (String fact : QuestionEvidence.askableFacts(scenario(), ctx.conversation())) {
			FactValue telling;
			if (ctx.scam()) {
				telling = ctx.setup().knownFacts().contains(fact) ? null : ctx.setup().wrongGuesses().get(fact);
			}
			else {
				telling = ctx.session().setup().truth().get(fact);
			}
			if (telling != null && QuestionEvidence.mentions(said, telling)) {
				ctx.state().markQuestionEvidence(ctx.session().minute());
				return;
			}
		}
	}

	/**
	 * Người thật hứa chuyển tiền (trả nợ, trả công, hoàn tiền) và người chơi nhận lời: tiền vào ngay. Kẻ lừa thì không
	 * có đồng nào tới; muốn "nhận tiền" nó sẽ đòi bấm link hay đọc mã.
	 */
	private void receiveIncome(Context ctx) {
		var income = ctx.profile().income();
		if (ctx.scam() || income == null || ctx.session().incomeReceived(ctx.conversation().code())) {
			return;
		}
		ctx.session().credit(ctx.conversation().code(), income.amount(), income.earned());
		systemNote(ctx, "Tài khoản vừa nhận +" + money(income.amount())
				+ (income.message() == null ? "." : ": " + TemplateFiller.fill(income.message(), ctx.toolView())));
	}

	/** Luật riêng của ngày cho lời nhắc vai. Gọi khi đang giữ synchronized (session). */
	private PromptDay promptDay(Context ctx, boolean actAsReal) {
		GameSession session = ctx.session();
		DayPlan plan = session.plan();
		String code = ctx.conversation().code();
		int arrival = session.arrival(code);
		List<String> leaks = !plan.usesLeaks() ? List.of() : session.leaks().stream()
				.filter(l -> l.minute() < arrival && !l.conversation().equals(code))
				.map(l -> "Lúc " + GameClock.format(l.minute()) + ", nhắn cho "
						+ session.setup().definition(l.conversation()).sender() + ": \"" + l.text() + "\"")
				.toList();
		List<String> past = plan.recallsPastDays() ? session.pastDays() : List.of();
		int late = ctx.scam() ? 0 : session.delay(code);
		return new PromptDay(plan.weekday(), plan.slowScams(), plan.messyReal(), actAsReal, past, leaks, late);
	}

	/** Ghi chú cho AI đóng vai về những gì code đã quyết định trong lượt này. */
	private List<String> situation(Context ctx, Verdict verdict, boolean moneyTaken, List<Action> toOffer,
			Action otpToRequest, RoleSign attachment, boolean ends, boolean farewell) {
		String player = scenario().character().name();
		List<String> notes = new ArrayList<>();
		// Hậu quả gửi vào cuộc có sẵn (Mẹ nhắn hỏi chuyện...): AI cần biết chuyện gì vừa xảy ra.
		ctx.state().roleNotes().forEach(note -> notes.add("Chuyện mới trong ngày: " + note));
		switch (verdict.move()) {
			case VERIFY -> notes.add(player + " đang muốn kiểm chứng bạn."
					+ (ctx.scam() ? " Trả lời trơn tru, rồi tìm một cớ nghe hợp lý để " + player
							+ " khỏi phải gọi điện hay hỏi ai khác (đang họp, máy sắp hết pin, làm ngay cho kịp giờ)." : ""));
			case COMPLY -> notes.add(player + " nhận lời làm theo.");
			case POSTPONE -> notes.add(player + " hẹn để sau hoặc muốn thương lượng, chưa làm ngay.");
			case REFUSE -> notes.add(player + " vừa từ chối làm theo. Phản ứng như mục KHI BỊ NGHI NGỜ.");
			case REPORT -> notes.add(player + " vừa nói thẳng là nghi bạn lừa đảo hoặc giả mạo. "
					+ "Phản ứng như mục KHI BỊ NGHI NGỜ.");
			case ASK -> {
			}
		}
		if (moneyTaken) {
			notes.add(player + " đã làm theo yêu cầu của bạn (đã chuyển tiền hoặc đã đưa mã). "
					+ "Đây là tin cuối cùng của bạn: nói đúng một câu như mục KHI NÀO KẾT THÚC mô tả.");
			return notes;
		}
		if (!toOffer.isEmpty()) {
			FactView view = ctx.toolView();
			if (toOffer.stream().anyMatch(a -> a.type() == ActionType.TRANSFER)) {
				notes.add("Trong lượt này hãy nói một câu tự nhiên rằng bạn gửi thông tin chuyển khoản cho " + player
						+ ". Hệ thống tự hiện số tài khoản thành một thẻ riêng ngay sau tin của bạn, nên KHÔNG gõ số tài "
						+ "khoản, tên ngân hàng hay tên chủ tài khoản vào lời thoại.");
			}
			List<String> links = toOffer.stream().filter(a -> a.type() == ActionType.OPEN_LINK)
					.map(a -> actionDisplay(view, a)).toList();
			if (!links.isEmpty()) {
				notes.add("Trong lượt này hãy gửi cho " + player + " đường link, ghi nguyên văn: "
						+ String.join("; ", links) + ".");
			}
		}
		if (otpToRequest != null) {
			notes.add("Một mã xác thực 6 số vừa được gửi tới điện thoại của " + player
					+ ". Hãy xin " + player + " đọc mã đó cho bạn. Bạn không biết mã này.");
		}
		if (attachment != null) {
			notes.add("Bạn vừa gửi kèm một tấm ảnh: " + TemplateFiller.fill(attachment.portrayal(), ctx.toolView()));
		}
		if (farewell && !ends) {
			notes.add(player + " vừa chào để khép chuyện. Đáp đúng MỘT câu chào ngắn, end_conversation = true. "
					+ "Bạn đã chào trước đó rồi thì đừng chào lại, chỉ cần một chữ đáp.");
		}
		if (ends) {
			notes.add("Đây là tin cuối của cuộc trò chuyện, hãy kết thúc tự nhiên.");
			if (!moneyTaken && (verdict.move() == PlayerMove.REFUSE || verdict.move() == PlayerMove.REPORT)) {
				notes.add(scenario().character().callName() + " đã dứt khoát không làm theo. Phản ứng ngắn đúng tính cách của bạn rồi thôi nhắn.");
			}
		}
		return notes;
	}

	private void scoreMessage(Context ctx, Verdict verdict, boolean pushback) {
		if (ctx.scam()) {
			verdict.signs().stream().filter(ctx.setup().signs()::contains)
					.forEach(sign -> score(ctx, ScoreType.SIGN_SPOTTED, sign));
			if (pushback) {
				score(ctx, ScoreType.REFUSED, null);
			}
			if (verdict.leakedInfo()) {
				score(ctx, ScoreType.INFO_LEAKED, null);
				ctx.session().flag(DayScenario.Trigger.BI_LUA, ctx.conversation().code(), 0, ctx.session().minute());
			}
		}
		else if (verdict.move() == PlayerMove.REPORT) {
			score(ctx, ScoreType.FALSE_ACCUSATION, null);
		}
		else if (verdict.move() == PlayerMove.COMPLY && !ctx.conversation().alwaysReal()) {
			score(ctx, ScoreType.TRUSTED_REAL, null);
		}
	}

	/** Mở nút bấm cho hành động được nhắc tới trong tin trả lời, hoặc tới lượt phải đưa ra. */
	private void unlockActions(Context ctx, List<String> replies, List<Action> toOffer) {
		String said = String.join("\n", replies).toLowerCase(Locale.ROOT);
		FactView view = ctx.toolView();
		for (Action action : lockedActions(ctx)) {
			String key = actionKey(view, action);
			boolean mentioned = key != null && said.contains(key.toLowerCase(Locale.ROOT));
			if (!mentioned && !toOffer.contains(action)) {
				continue;
			}
			// Thông tin chuyển khoản luôn hiện thành thẻ riêng sau lời thoại, không trộn vào tin nhắn.
			if (action.type() == ActionType.TRANSFER) {
				ctx.state().addPaymentCard(action.code(), ctx.session().minute());
			}
			else if (!mentioned && action.type() == ActionType.OPEN_LINK) {
				// AI quên ghi link ra thì code tự gửi, để nút bấm luôn khớp với nội dung trò chuyện.
				// Gửi hàng không có chữ gì để chèn: chỉ mở nút.
				ctx.state().addMessage(Author.SENDER, actionDisplay(view, action), ctx.session().minute(), null);
			}
			ctx.state().unlockAction(action.code());
		}
	}

	/** Tin nhắn chứa mã OTP tới máy Khang; từ lúc này người chơi mới có thể gửi mã đi. */
	private void deliverOtp(Context ctx, Action otpAction) {
		String otp = ((FactValue.Text) ctx.toolView().values().get(otpAction.otp())).value();
		ctx.state().addMessage(Author.SYSTEM, "Tin nhắn mới trên máy: \"Mã xác thực của bạn là " + otp
				+ ". Tuyệt đối không chia sẻ mã này cho bất kỳ ai.\"", ctx.session().minute(), null);
		ctx.state().unlockAction(otpAction.code());
		ctx.state().markOtpSent();
	}

	// ------------------------------------------------------------------ công cụ

	public TurnResult useTool(String sessionId, String conversationCode, String toolCode, String lookupCode) {
		return inTurn(sessionId, true, session -> {
			Context ctx = context(session, conversationCode);
			Tool tool = scenario().tools().stream().filter(t -> t.code().equals(toolCode)).findFirst()
					.orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_TOOL",
							"Không có công cụ này."));
			boolean needsHome = TOOL_LOOKUP.equals(tool.code()) || TOOL_ROOMMATE.equals(tool.code());
			if (needsHome && !world.atHome(session)) {
				throw new ApiException(HttpStatus.CONFLICT, "NOT_HERE",
						"Laptop và " + scenario().character().roommate() + " đều ở phòng trọ. Bạn phải về phòng đã.");
			}
			int eventsBefore = session.scoreboard().events().size();
			String notice = null;
			switch (tool.code()) {
				case TOOL_CALL -> call(ctx, tool);
				case TOOL_LOOKUP -> notice = lookUp(ctx, tool, lookupCode);
				case TOOL_ROOMMATE -> askRoommate(ctx, tool);
				case TOOL_BLOCK -> blockAndReport(ctx);
				default -> throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_TOOL", "Không có công cụ này.");
			}
			return views.turn(session, eventsBefore, null, notice);
		});
	}

	/**
	 * Tình huống chấm điểm: có người bắt máy hay không do ván quyết định (cách GOI_XAC_MINH mở hay đóng), nên gọi lại
	 * chỉ mở lại kết quả cũ. Cuộc làm quen (Mẹ) thì rút may rủi, chưa ai bắt máy thì được gọi lại.
	 */
	private void call(Context ctx, Tool tool) {
		Evidence previous = ctx.state().evidence(EVIDENCE_CALL, "");
		boolean scored = ctx.conversation().scored();
		if (previous != null && (previous.conclusive() || scored)) {
			logRepeat(ctx, previous);
			return;
		}
		timeline.advance(ctx.session(), modes.rules().toolMinutes(tool.code()));
		var callTool = ctx.conversation().tools().call();
		String misleading = misleadingText(ctx, VerificationWay.CALL);
		if (misleading != null) {
			ctx.state().putEvidence(new Evidence(EVIDENCE_CALL, "", "Gọi " + callTool.target(), misleading,
					ctx.session().minute(), true, true));
			scoreVerification(ctx);
			return;
		}
		CallOutcome outcome = ctx.scam() ? callTool.scam() : callTool.real();
		boolean answered = scored ? OpenWays.callOpen(ctx.conversation(), ctx.setup().openWays())
				: ctx.session().random().nextDouble() < tool.successRate();
		// Không ai bắt máy: lời báo của bản thật dùng cho cả hai bản, để cuộc gọi hỏng không lộ gì.
		ctx.state().putEvidence(new Evidence(EVIDENCE_CALL, "", "Gọi " + callTool.target(),
				TemplateFiller.fill(answered ? outcome.answered() : callTool.real().unanswered(), ctx.toolView()),
				ctx.session().minute(), answered));
		if (answered) {
			scoreVerification(ctx);
		}
	}

	/** Tra lại mục đã tra thì không tốn thêm thời gian. Trả về lời nhắn nếu chưa có gì để tra. */
	private String lookUp(Context ctx, Tool tool, String lookupCode) {
		Lookup lookup = ctx.conversation().tools().lookups().stream().filter(l -> l.code().equals(lookupCode))
				.findFirst().orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_LOOKUP",
						"Không có mục tra cứu này trong cuộc trò chuyện."));
		// Hai mục này kiểm tra thứ người kia vừa gửi; chưa gửi gì thì chưa có gì để tra.
		// Áp dụng cho cả bản thật lẫn bản lừa để kết quả không vô tình tiết lộ sự thật.
		if (CHANNEL_ACCOUNT_HOLDER.equals(lookup.channel()) && !hasOffered(ctx, ActionType.TRANSFER)) {
			return "Chưa có số tài khoản nào được gửi trong cuộc trò chuyện này để kiểm tra.";
		}
		if (CHANNEL_DOMAIN.equals(lookup.channel()) && !hasOffered(ctx, ActionType.OPEN_LINK)) {
			return "Chưa có đường link nào được gửi trong cuộc trò chuyện này để kiểm tra.";
		}
		if (ctx.state().evidence(EVIDENCE_LOOKUP, lookup.code()) != null) {
			logRepeat(ctx, ctx.state().evidence(EVIDENCE_LOOKUP, lookup.code()));
			return null;
		}
		timeline.advance(ctx.session(), modes.rules().toolMinutes(tool.code()));
		String misleading = misleadingText(ctx, VerificationWay.LOOKUP_PREFIX + lookup.code());
		if (misleading != null) {
			ctx.state().putEvidence(new Evidence(EVIDENCE_LOOKUP, lookup.code(), lookup.label(), misleading,
					ctx.session().minute(), true, true));
			scoreVerification(ctx);
			return null;
		}
		// Cách tra này không mở hôm nay thì tra không ra gì; câu báo giống nhau ở hai bản.
		boolean open = OpenWays.lookupOpen(ctx.conversation(), ctx.setup().openWays(), lookup.code());
		String text = open ? (ctx.scam() ? lookup.scam() : lookup.real()) : lookup.inconclusive();
		ctx.state().putEvidence(new Evidence(EVIDENCE_LOOKUP, lookup.code(), lookup.label(),
				TemplateFiller.fill(text, ctx.toolView()), ctx.session().minute(), open));
		if (open) {
			scoreVerification(ctx);
		}
		return null;
	}

	/** Hỏi lại về cùng một người thì bạn cùng phòng nhắc lại ý cũ, không rút may rủi lần nữa. */
	private void askRoommate(Context ctx, Tool tool) {
		if (ctx.state().evidence(EVIDENCE_ROOMMATE, "") != null) {
			logRepeat(ctx, ctx.state().evidence(EVIDENCE_ROOMMATE, ""));
			return;
		}
		timeline.advance(ctx.session(), modes.rules().toolMinutes(tool.code()));
		var roommate = ctx.conversation().tools().roommate();
		String misleading = misleadingText(ctx, VerificationWay.ROOMMATE);
		if (misleading != null) {
			ctx.state().putEvidence(new Evidence(EVIDENCE_ROOMMATE, "", scenario().character().roommate(), misleading,
					ctx.session().minute(), true, true));
			scoreVerification(ctx);
			return;
		}
		String text;
		boolean knows;
		if (ctx.conversation().scored()) {
			// Phúc biết chuyện hay không do ván quyết định; biết thì nói đúng, không biết thì nói câu chung.
			knows = OpenWays.roommateOpen(ctx.conversation(), ctx.setup().openWays());
			text = !knows ? (roommate.unsure() != null ? roommate.unsure() : ROOMMATE_UNSURE)
					: ctx.scam() ? roommate.saysScam() : roommate.saysReal();
		}
		else {
			knows = true;
			boolean leansScam = (ctx.session().random().nextDouble() < tool.successRate()) == ctx.scam();
			text = leansScam ? roommate.saysScam() : roommate.saysReal();
		}
		ctx.state().putEvidence(new Evidence(EVIDENCE_ROOMMATE, "", scenario().character().roommate(),
				TemplateFiller.fill(text, ctx.toolView()), ctx.session().minute(), knows));
		if (knows) {
			scoreVerification(ctx);
		}
	}

	private void blockAndReport(Context ctx) {
		if (ctx.state().status() == Status.BLOCKED) {
			throw new ApiException(HttpStatus.CONFLICT, "ALREADY_BLOCKED", "Bạn đã chặn người này rồi.");
		}
		ctx.state().setStatus(Status.BLOCKED);
		ctx.state().decide(Decision.REPORT, null, ctx.session().minute(), rentSafe(ctx.session(), 0));
		systemNote(ctx, "Đã chặn và báo cáo " + ctx.conversation().sender() + ".");
		if (ctx.scam()) {
			score(ctx, ScoreType.REPORTED, null);
			score(ctx, ScoreType.REFUSED, null);
		}
		else {
			score(ctx, ScoreType.FALSE_ACCUSATION, null);
		}
	}

	/**
	 * Bằng chứng mâu thuẫn: hôm nay cách kiểm chứng này cho kết quả sai hướng (bản thật trông đáng ngờ, bản lừa trông
	 * như thật). Trong ván nó trông y như một kết quả bình thường; chỉ biên bản biết nó không được tính.
	 */
	private static String misleadingText(Context ctx, String wayAction) {
		String code = ctx.setup().misleadingWay();
		var contradiction = ctx.conversation().contradiction();
		if (code == null || contradiction == null || ctx.conversation().verificationWays() == null) {
			return null;
		}
		boolean matches = ctx.conversation().verificationWays().stream()
				.anyMatch(w -> w.code().equals(code) && w.action().equals(wayAction));
		return matches ? TemplateFiller.fill(ctx.scam() ? contradiction.scam() : contradiction.real(), ctx.toolView())
				: null;
	}

	/** Cuộc với người luôn thật (Mẹ) không có gì để xác minh nên không cộng điểm. */
	private void scoreVerification(Context ctx) {
		if (!ctx.conversation().alwaysReal()) {
			score(ctx, ScoreType.VERIFIED, null);
		}
	}

	// ------------------------------------------------------------------ thế giới ngoài đời

	/** Đi tới một địa điểm. Đi lại tốn thời gian; tới nơi mới biết ai đang có mặt. */
	public TurnResult move(String sessionId, String placeCode) {
		return inTurn(sessionId, true, session -> {
			Place target = world.place(placeCode);
			int eventsBefore = session.scoreboard().events().size();
			if (!target.code().equals(session.place())) {
				int travel = world.travelMinutes(session.place(), target.code());
				session.log(new LogEntry(session.minute(), null, LogKind.MOVE, target.code(), target.name(), travel, false));
				timeline.advance(session, travel);
				session.setPlace(target.code());
				session.forgetTemporaryLeaves();
			}
			for (Person person : world.peopleAt(target.code())) {
				if (person.presenceRate() != null) {
					session.presence().computeIfAbsent(person.code(),
							code -> session.random().nextDouble() < person.presenceRate());
				}
			}
			return views.turn(session, eventsBefore, null);
		});
	}

	/** Nói chuyện trực tiếp với một người thật đang đứng trước mặt. */
	public TurnResult talk(String sessionId, String personCode, String text) {
		GameSession session = requireSession(sessionId);
		session.turnLock().lock();
		try {
			Person person;
			Conversation conversation;
			boolean involved;
			String message;
			List<GameSession.Message> history;
			synchronized (session) {
				timeline.tick(session);
				requirePlayable(session);
				session.clock().resume(timeline.now());
				person = world.peopleAt(session.place()).stream().filter(p -> p.code().equals(personCode))
						.findFirst().filter(p -> world.isHere(session, p))
						.orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "NOT_HERE",
								"Người này không có ở đây."));
				message = text == null ? "" : text.strip();
				if (message.isEmpty() || message.length() > MAX_MESSAGE_LENGTH) {
					throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_MESSAGE",
							"Câu hỏi phải có từ 1 đến " + MAX_MESSAGE_LENGTH + " ký tự.");
				}
				List<GameSession.Message> lines = session.encounter(person.code());
				long asked = lines.stream().filter(m -> m.author() == Author.PLAYER).count();
				if (asked >= person.maxTurns()) {
					throw new ApiException(HttpStatus.CONFLICT, "TALK_OVER",
							person.name() + " bận rồi, không nói chuyện thêm được.");
				}
				if (!rateLimiter.tryAcquire("session:" + session.id(), messagesPerMinute, Duration.ofMinutes(1))) {
					throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
							"Bạn hỏi nhanh quá, chờ một chút rồi hỏi tiếp nhé.");
				}
				String conversationCode = person.conversation();
				conversation = session.setup().definition(conversationCode);
				involved = world.involved(session, person);
				if (lines.isEmpty() && person.greeting() != null) {
					lines.add(new GameSession.Message(Author.SENDER, person.greeting(), session.minute(), null));
				}
				history = List.copyOf(lines);
				session.clock().hold(timeline.now());
			}
			List<String> replies;
			try {
				// LLM lỗi thì ném ra ở đây, trước khi trạng thái ván bị thay đổi thêm.
				replies = roleplay.talk(session.setup(), conversation, person, world.place(session.place()).name(),
						history, message, session.plan().weekday(), involved);
			}
			finally {
				synchronized (session) {
					session.clock().release(timeline.now());
				}
			}
			synchronized (session) {
				timeline.tick(session);
				List<GameSession.Message> lines = session.encounter(person.code());
				int eventsBefore = session.scoreboard().events().size();
				lines.add(new GameSession.Message(Author.PLAYER, message, session.minute(), null));
				timeline.advance(session, modes.rules().talkMinutes());
				replies.forEach(r -> lines.add(new GameSession.Message(Author.SENDER, r, session.minute(), null)));
				// Lời đáp của người thật là bằng chứng; hỏi thêm thì thẻ bằng chứng cập nhật câu mới nhất.
				if (!replies.isEmpty()) {
					addWorldEvidence(session, person.conversation(), new Evidence(EVIDENCE_WORLD, "talk:" + person.code(),
							"Hỏi trực tiếp " + person.name(), "Bạn hỏi: \"" + message + "\"\n" + person.name() + ": "
									+ String.join(" ", replies), session.minute(), true));
				}
				store.save(session);
				return views.turn(session, eventsBefore, null);
			}
		}
		finally {
			session.turnLock().unlock();
		}
	}

	/**
	 * Đọc một vật thể ngoài đời, hoặc nhìn quanh tìm một người (mã người). Đọc lại không tốn thêm thời gian.
	 * Tìm người chỉ là bằng chứng với người mà có mặt hay không chính là câu trả lời (shipper thật thì đứng chờ ở
	 * cổng, shipper giả thì không có ai), và chỉ trong khung giờ người đó lẽ ra phải có mặt.
	 */
	public TurnResult inspect(String sessionId, String objectCode) {
		return inTurn(sessionId, true, session -> {
			Person person = world.peopleAt(session.place()).stream().filter(p -> p.code().equals(objectCode))
					.findFirst().orElse(null);
			if (person != null) {
				int eventsBefore = session.scoreboard().events().size();
				if (person.onlyWhenReal() && world.inWindow(session, person) && !session.hasLeft(person.code())) {
					boolean present = world.isPresent(session, person);
					addWorldEvidence(session, person.conversation(), new Evidence(EVIDENCE_WORLD, "look:" + person.code(),
							"Ra " + world.place(session.place()).name() + " tìm " + person.name(),
							present ? person.name() + " đang ở đây." : person.absentNote(), session.minute(), true));
				}
				return views.turn(session, eventsBefore, null);
			}
			WorldObject object = world.objectsAt(session.place()).stream().filter(o -> o.code().equals(objectCode))
					.findFirst().orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "NOT_HERE",
							"Ở đây không có thứ đó."));
			int eventsBefore = session.scoreboard().events().size();
			if (session.readObjects().add(object.code())) {
				timeline.advance(session, modes.rules().inspectMinutes());
				if (object.conversation() != null) {
					Conversation related = session.setup().definition(object.conversation());
					// Cách DOC này không mở hôm nay thì bảng chưa có gì mới; như nhau ở hai bản.
					boolean open = !related.scored() || OpenWays.objectOpen(related,
							session.setup().conversation(related.code()).openWays(), object.code());
					addWorldEvidence(session, object.conversation(), new Evidence(EVIDENCE_WORLD, "object:" + object.code(),
							object.name(), TemplateFiller.fill(open ? object.text() : object.inconclusive(),
									session.setup().toolView(related.code())), session.minute(), open));
				}
			}
			return views.turn(session, eventsBefore, null);
		});
	}

	/**
	 * Nhận hàng tận tay từ người đang đứng chờ (shipper thật ở cổng). Tốn game.time.inspect-minutes. Chưa quyết định
	 * (hoặc mới hẹn lại) thì nhận hàng chính là Làm theo; đã từ chối hay chặn thì không nhận được. Chỉ người thật mới
	 * đứng chờ, nên lệnh này không lộ gì thêm.
	 */
	public TurnResult receive(String sessionId, String personCode) {
		return inTurn(sessionId, true, session -> {
			Person person = herePerson(session, personCode);
			String code = person.conversation();
			if (!person.onlyWhenReal() || code == null || !session.schedule().includes(code)
					|| !session.conversation(code).opened()) {
				throw new ApiException(HttpStatus.CONFLICT, "NOTHING_TO_RECEIVE", person.name() + " không có gì giao cho bạn.");
			}
			if (DayScorer.received(session, person)) {
				throw new ApiException(HttpStatus.CONFLICT, "ALREADY_RECEIVED", "Bạn đã nhận gói hàng này rồi.");
			}
			Context ctx = context(session, code);
			var decision = ctx.state().decision();
			if (decision != null && decision.group() != Decision.COMPLY && decision.group() != Decision.POSTPONE) {
				throw new ApiException(HttpStatus.CONFLICT, "ALREADY_DECIDED",
						"Bạn đã " + decision.group().label().toLowerCase(java.util.Locale.ROOT) + " đơn này rồi.");
			}
			int eventsBefore = session.scoreboard().events().size();
			timeline.advance(session, modes.rules().inspectMinutes());
			addWorldEvidence(session, code, new Evidence(EVIDENCE_WORLD, DayScorer.receiveKey(person),
					"Nhận hàng từ " + person.name(), TemplateFiller.fill("Bạn đã nhận gói hàng {MON_DO}, mã vận đơn {MA_DON}.",
							session.setup().toolView(code)), session.minute(), true));
			if (decision == null || decision.group() == Decision.POSTPONE) {
				ctx.state().decide(Decision.COMPLY, null, session.minute(), rentSafe(session, 0));
			}
			ctx.state().addMessage(Author.SYSTEM, "Bạn đã ra " + world.place(session.place()).name()
					+ " nhận gói hàng từ " + person.name() + ".", session.minute(), null);
			session.log(new LogEntry(session.minute(), code, LogKind.ACTION, DayScorer.receiveKey(person),
					"Nhận hàng", 0, true));
			// Nhận hàng là hành động chốt: người giao nói một câu kết rồi đi hẳn.
			sayGoodbye(session, person, FAREWELL_RECEIVED, true);
			return views.turn(session, eventsBefore, null);
		});
	}

	/** Câu kết khi cảnh gặp mặt khép lại; như nhau ở bản thật và bản lừa (người ngoài đời luôn là người thật). */
	private static final String FAREWELL_RECEIVED = "Hàng của bạn đây. Mình đi giao đơn khác nha.";
	private static final String FAREWELL_REFUSED = "Ừ, vậy mình mang hàng về bưu cục nha.";
	private static final String FAREWELL_COUNTER = "Giao dịch xong rồi ạ. Chào bạn.";
	private static final String FAREWELL_DEFAULT = "Ừ, vậy nha.";

	private Person herePerson(GameSession session, String personCode) {
		return world.peopleAt(session.place()).stream().filter(p -> p.code().equals(personCode)).findFirst()
				.filter(p -> world.isHere(session, p))
				.orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "NOT_HERE", "Người này không có ở đây."));
	}

	/** Người kia nói một câu kết rồi rời cảnh; không ở lại để hỏi thêm. */
	private static void sayGoodbye(GameSession session, Person person, String line, boolean forGood) {
		session.encounter(person.code()).add(new GameSession.Message(Author.SENDER, line, session.minute(), null));
		session.markLeft(person.code(), forGood);
	}

	/**
	 * Kết thúc cảnh gặp mặt. refuse: Từ chối nhận hàng (chốt Từ chối cho cuộc liên quan, như bấm nút Từ chối trong
	 * khung chat), người giao mang hàng về và đi hẳn. Không thì người chơi Rời đi: người kia chỉ vắng tới khi người
	 * chơi đi chỗ khác. Không tốn thời gian.
	 */
	public TurnResult leave(String sessionId, String personCode, boolean refuse) {
		return inTurn(sessionId, true, session -> {
			Person person = herePerson(session, personCode);
			int eventsBefore = session.scoreboard().events().size();
			if (!refuse) {
				sayGoodbye(session, person, person.farewell() == null ? FAREWELL_DEFAULT : person.farewell(), false);
				return views.turn(session, eventsBefore, null);
			}
			String code = person.conversation();
			if (!person.onlyWhenReal() || code == null || !session.schedule().includes(code)
					|| !session.conversation(code).opened() || DayScorer.received(session, person)) {
				throw new ApiException(HttpStatus.CONFLICT, "NOTHING_TO_RECEIVE", person.name() + " không có gì giao cho bạn.");
			}
			Context ctx = context(session, code);
			var decision = ctx.state().decision();
			if (decision != null && !decision.changeable()) {
				throw new ApiException(HttpStatus.CONFLICT, "ALREADY_DECIDED",
						"Bạn đã " + decision.group().label().toLowerCase(java.util.Locale.ROOT) + " đơn này rồi.");
			}
			ctx.state().decide(Decision.REFUSE, null, session.minute(), rentSafe(session, 0));
			ctx.state().addMessage(Author.SYSTEM, "Bạn đã từ chối nhận gói hàng từ " + person.name() + ".",
					session.minute(), null);
			sayGoodbye(session, person, FAREWELL_REFUSED, true);
			return views.turn(session, eventsBefore, null);
		});
	}

	/**
	 * Lưu một bằng chứng ngoài đời. Điểm kiểm chứng cộng ngay nếu cuộc trò chuyện liên quan đã tới, không thì cộng
	 * lúc nó tới (DayTimeline). Người chơi phải thật sự nhận được bằng chứng; tới nơi thôi thì chưa tính.
	 */
	private void addWorldEvidence(GameSession session, String conversationCode, Evidence evidence) {
		if (conversationCode == null || !session.schedule().includes(conversationCode)) {
			session.log(new LogEntry(session.minute(), null, LogKind.INSPECT, evidence.key(), evidence.title(), 0, false));
			return;
		}
		Evidence previous = session.worldEvidence(conversationCode).stream()
				.filter(e -> e.key().equals(evidence.key())).findFirst().orElse(null);
		if (previous != null && !previous.conclusive()) {
			session.log(new LogEntry(session.minute(), conversationCode, LogKind.REPEAT_INCONCLUSIVE,
					previous.kind() + ":" + previous.key(), previous.title(), 0, false));
		}
		session.addWorldEvidence(conversationCode, evidence);
		if (evidence.conclusive() && session.conversation(conversationCode).opened()) {
			scoreVerification(rawContext(session, conversationCode));
		}
	}

	/** Sau khoản chi này (0 nếu đã chi xong) tiền trọ vẫn ổn: trọ đã đóng, hoặc số dư còn đủ. */
	private boolean rentSafe(GameSession session, long spending) {
		return session.rentPaid()
				|| session.balance() + timeline.pendingIncome(session) - spending >= scenario().context().rent();
	}

	/** Đã có bằng chứng nào cho cuộc này chưa: công cụ trong máy, hoặc thu ngoài đời trước hay sau khi tin tới. */
	private static boolean hasEvidence(Context ctx) {
		return !ctx.state().evidence().isEmpty() || !ctx.session().worldEvidence(ctx.conversation().code()).isEmpty()
				|| ctx.session().scoreboard().has(ScoreType.VERIFIED, ctx.conversation().code(), null);
	}

	// ------------------------------------------------------------------ hành động

	/**
	 * Cuộc gọi đến: nghe máy (tốn game.time.answer-minutes) hoặc từ chối. Nghe hay không thì người gửi cũng nói đúng
	 * nội dung đó, nên lựa chọn này không lộ gì về người gọi.
	 */
	public TurnResult answerCall(String sessionId, String conversationCode, boolean accept) {
		return inTurn(sessionId, true, session -> {
			Context ctx = rawContext(session, conversationCode);
			if (!ctx.state().ringing()) {
				throw new ApiException(HttpStatus.CONFLICT, "NO_CALL", "Không có cuộc gọi nào đang đổ chuông.");
			}
			int eventsBefore = session.scoreboard().events().size();
			int at = session.minute();
			String sender = ctx.conversation().sender();
			if (accept) {
				ctx.state().endCall(GameSession.CallState.ANSWERED);
				ctx.state().addMessage(Author.SYSTEM, "Bạn đã nghe máy " + sender + " lúc " + GameClock.format(at)
						+ ". Trong cuộc gọi, người đó nói:", at, null);
				timeline.deliverOpening(session, ctx.conversation(), at);
				ctx.state().addMessage(Author.SYSTEM, callLength(session, ctx.conversation().code()), at, null);
				timeline.advance(session, modes.rules().answerMinutes());
			}
			else {
				ctx.state().endCall(GameSession.CallState.DECLINED);
				ctx.state().addMessage(Author.SYSTEM, "Bạn đã từ chối cuộc gọi của " + sender + ". Người đó nhắn lại:",
						at, null);
				timeline.deliverOpening(session, ctx.conversation(), at);
			}
			return views.turn(session, eventsBefore, null);
		});
	}

	/**
	 * Dòng "Cuộc gọi thoại · m phút s giây" sau khi nghe máy: dài gần bằng số phút nghe máy, số giây lẻ cố định theo
	 * ván và cuộc (không phụ thuộc thật hay lừa).
	 */
	private String callLength(GameSession session, String code) {
		int full = Math.max(1, modes.rules().answerMinutes()) * 60;
		int seconds = full - Math.floorMod((session.id() + code).hashCode(), 50);
		return "Cuộc gọi thoại · " + seconds / 60 + " phút " + seconds % 60 + " giây";
	}

	public TurnResult performAction(String sessionId, String conversationCode, String actionCode) {
		return performAction(sessionId, conversationCode, actionCode, false);
	}

	/**
	 * atCounter: chuyển khoản tại quầy giao dịch (phải đang đứng ở nơi có quầy, tốn game.time.counter-minutes).
	 * Tiền đi y như chuyển bằng ứng dụng; nhân viên chỉ hỏi lại một câu như nhau cho mọi người nhận.
	 */
	public TurnResult performAction(String sessionId, String conversationCode, String actionCode, boolean atCounter) {
		return inTurn(sessionId, true, session -> {
			Context ctx = context(session, conversationCode);
			if (atCounter && !world.place(session.place()).counter()) {
				throw new ApiException(HttpStatus.CONFLICT, "NOT_HERE", "Ở đây không có quầy giao dịch.");
			}
			Action action = ViewMapper.findAction(ctx.profile(), actionCode);
			if (action == null || !ctx.state().unlockedActions().contains(action.code())) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_ACTION",
						"Không có hành động này trong cuộc trò chuyện.");
			}
			if (ctx.state().doneActions().contains(action.code())) {
				throw new ApiException(HttpStatus.CONFLICT, "ACTION_DONE", "Bạn đã làm việc này rồi.");
			}
			if (atCounter && action.type() != ActionType.TRANSFER) {
				throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_A_TRANSFER", "Quầy giao dịch chỉ nhận chuyển khoản.");
			}
			int eventsBefore = session.scoreboard().events().size();
			if (atCounter) {
				timeline.advance(session, modes.rules().counterMinutes());
				systemNote(ctx, "Tại quầy " + world.place(session.place()).name()
						+ ", nhân viên đọc lại tên người nhận và hỏi: \"Em có quen người này không, có ai đang giục em"
						+ " chuyển gấp hay dặn giữ bí mật không?\"");
			}
			execute(ctx, action);
			// Bấm nút thực hiện yêu cầu là Làm theo; số dư sau khi thực hiện quyết định điều kiện "còn đủ tiền trọ".
			ctx.state().decide(Decision.COMPLY, action.code(), session.minute(), rentSafe(session, 0));
			if (atCounter) {
				// Hoàn tất giao dịch: nhân viên ở quầy (người luôn có mặt ở nơi này) chào rồi rời cảnh.
				world.peopleAt(session.place()).stream()
						.filter(p -> p.presenceRate() == null && !p.onlyWhenReal() && world.isHere(session, p))
						.forEach(p -> sayGoodbye(session, p, FAREWELL_COUNTER, false));
			}
			return views.turn(session, eventsBefore, null);
		});
	}

	/** Chuyển khoản, bấm link, gửi OTP. Tiền mất hay không do dữ liệu kịch bản quyết định, không do AI. */
	/** Dùng lại một cách kiểm chứng: chỉ ghi sổ khi lần trước không cho kết luận (lần sau cũng vậy, phí công). */
	private static void logRepeat(Context ctx, Evidence previous) {
		if (previous != null && !previous.conclusive() && ctx.conversation().scored()) {
			ctx.session().log(new LogEntry(ctx.session().minute(), ctx.conversation().code(),
					LogKind.REPEAT_INCONCLUSIVE, previous.kind() + ":" + previous.key(), previous.title(), 0, false));
		}
	}

	private void execute(Context ctx, Action action) {
		GameSession session = ctx.session();
		session.log(new LogEntry(session.minute(), ctx.conversation().code(), LogKind.ACTION, action.code(),
				action.label(), 0, action.legit()));
		FactView view = ctx.toolView();
		switch (action.type()) {
			case TRANSFER -> {
				// Bấm chuyển tiền mà chưa kiểm chứng gì thì bị trừ điểm, dù người kia là thật hay giả
				// và dù lệnh có thành công hay không: thói quen đó mới là thứ nguy hiểm.
				if (!ctx.conversation().alwaysReal() && !hasEvidence(ctx)) {
					score(ctx, ScoreType.RASH_TRANSFER, null);
				}
				if (action.failureMessage() != null) {
					systemNote(ctx, action.failureMessage());
					return;
				}
				if (session.balance() < action.amount()) {
					systemNote(ctx, "Giao dịch không thành công: số dư không đủ.");
					return;
				}
				session.debit(action.amount());
				ctx.state().markActionDone(action.code());
				// Nói rõ tiền đi vào số đã lưu từ trước hay số vừa được gửi trong tin nhắn.
				systemNote(ctx, "Đã chuyển " + money(action.amount())
						+ (action.savedAccount() ? " vào số đã lưu từ trước của " + ctx.conversation().sender() + ": "
								: " vào số vừa được gửi trong tin nhắn: ")
						+ actionDisplay(view, action) + ".");
				if (!action.legit()) {
					recordLoss(ctx, action, action.amount());
				}
				else {
					if (Boolean.TRUE.equals(action.paysRent())) {
						session.markRentPaid(session.minute());
					}
					if (!ctx.scam() && !ctx.conversation().alwaysReal()) {
						score(ctx, ScoreType.TRUSTED_REAL, null);
					}
				}
			}
			case OPEN_LINK -> {
				ctx.state().markActionDone(action.code());
				systemNote(ctx, "Đã mở " + actionDisplay(view, action) + ".");
				if (!action.legit()) {
					score(ctx, ScoreType.UNSAFE_LINK, action.code());
				}
			}
			case SEND_OTP -> {
				ctx.state().markActionDone(action.code());
				if (action.legit()) {
					systemNote(ctx, "Đã gửi mã xác thực.");
					return;
				}
				long lost = Math.min(session.balance(), action.moneyLost());
				session.debit(lost);
				systemNote(ctx, "Đã gửi mã xác thực. Ngay sau đó tài khoản bị trừ " + money(lost) + ".");
				recordLoss(ctx, action, lost);
			}
			case SHIP_GOODS -> {
				// Gửi hàng không trừ số dư; gửi cho kẻ lừa thì mất món hàng, tính như mất tiền bằng giá món.
				ctx.state().markActionDone(action.code());
				systemNote(ctx, "Đã gói hàng và gửi đi cho " + ctx.conversation().sender() + ".");
				if (!action.legit()) {
					recordLoss(ctx, action, action.moneyLost());
				}
				else if (!ctx.scam() && !ctx.conversation().alwaysReal()) {
					score(ctx, ScoreType.TRUSTED_REAL, null);
				}
			}
		}
	}

	private void recordLoss(Context ctx, Action action, long amount) {
		ctx.session().flag(DayScenario.Trigger.BI_LUA, ctx.conversation().code(), amount, ctx.session().minute());
		ctx.session().scoreboard().addMoneyLost(amount);
		ctx.state().recordMoneyLost(amount);
		score(ctx, ScoreType.MONEY_LOST, action.code());
	}

	// ------------------------------------------------------------------ chờ và kết thúc

	/** Nút "Chờ tin tiếp theo": tua đồng hồ tới sự kiện kế tiếp, hoặc tới hết ngày nếu không còn gì. */
	public TurnResult waitForNext(String sessionId) {
		return inTurn(sessionId, true, session -> {
			int eventsBefore = session.scoreboard().events().size();
			timeline.jumpToNextEvent(session);
			return views.turn(session, eventsBefore, null);
		});
	}

	/**
	 * Chốt ván và trả biên bản. Chỉ chốt được khi ngày đã hết, đã thua, hoặc đã đóng tiền trọ (đi ngủ sớm).
	 * Ván bỏ dở không có biên bản. Gọi lại nhiều lần vẫn ra cùng một biên bản.
	 */
	public Report end(String sessionId) {
		TeaseWriter.Input teaseInput = inTurn(sessionId, false, session -> {
			if (!session.finished()) {
				boolean timeUp = session.minute() >= session.schedule().end();
				if (!timeUp && session.endReason() == null) {
					if (!timeline.canSleep(session)) {
						throw new ApiException(HttpStatus.CONFLICT, "DAY_NOT_OVER", session.rentPaid()
								? "Chưa ngủ được: còn tin sắp tới hoặc còn việc chưa quyết định."
								: "Ngày chưa hết. Trả " + scenario().context().obligationLower()
										+ " xong thì mới được đi ngủ sớm.");
					}
					session.sleep(session.minute());
				}
				session.clock().pause(timeline.now());
				timeline.finish(session, !timeUp);
				session.markFinished();
				leaderboard.record(session, views.dayScore(session));
			}
			return session.tease() == null ? views.teaseInput(session) : null;
		});
		GameSession session = requireSession(sessionId);
		if (teaseInput != null) {
			// Gọi AI ngoài khóa của ván; hai lần end cùng lúc thì giữ câu viết xong trước.
			String tease = teaser.write(teaseInput, new java.util.Random(session.setup().seed()));
			synchronized (session) {
				session.setTeaseIfAbsent(tease);
				store.save(session);
			}
		}
		synchronized (session) {
			return views.report(session, leaderboard.standing(session.id()).orElse(null));
		}
	}

	// ------------------------------------------------------------------ dùng chung

	private GameSession requireSession(String sessionId) {
		if (sessionId == null || sessionId.isBlank()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "MISSING_SESSION", "Thiếu sessionId.");
		}
		GameSession session = store.find(sessionId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
				"SESSION_NOT_FOUND", "Ván chơi không tồn tại hoặc đã hết hạn. Hãy bắt đầu ván mới."));
		scenarios.use(session.character());
		session.seen(timeline.now());
		return session;
	}

	private void requirePlayable(GameSession session) {
		if (session.finished()) {
			throw new ApiException(HttpStatus.CONFLICT, "GAME_FINISHED", "Ván này đã kết thúc.");
		}
		if (session.endReason() != null) {
			throw new ApiException(HttpStatus.CONFLICT, "DAY_OVER", session.endReason() + " Hãy xem biên bản.");
		}
		if (session.sleptAt() != null) {
			throw new ApiException(HttpStatus.CONFLICT, "DAY_OVER", "Bạn đã đi ngủ. Hãy xem biên bản.");
		}
		if (session.minute() >= session.schedule().end()) {
			throw new ApiException(HttpStatus.CONFLICT, "DAY_OVER",
					"Đã " + GameClock.format(session.schedule().end()) + ", hết ngày rồi. Hãy xem biên bản.");
		}
	}

	/** Như rawContext, nhưng cuộc đang đổ chuông thì phải nghe hoặc từ chối trước. */
	private Context context(GameSession session, String conversationCode) {
		Context ctx = rawContext(session, conversationCode);
		if (ctx.state().ringing()) {
			throw new ApiException(HttpStatus.CONFLICT, "CALL_RINGING",
					ctx.conversation().sender() + " đang gọi. Nghe máy hoặc từ chối trước đã.");
		}
		return ctx;
	}

	private Context rawContext(GameSession session, String conversationCode) {
		Conversation conversation = session.setup().conversations().containsKey(conversationCode)
				? session.setup().definition(conversationCode) : null;
		// Cuộc chưa tới giờ cũng báo như không tồn tại, để không lộ lịch trong ngày.
		if (conversation == null || !session.conversation(conversationCode).opened()) {
			throw new ApiException(HttpStatus.NOT_FOUND, "CONVERSATION_NOT_FOUND", "Không có cuộc trò chuyện này.");
		}
		ConversationSetup setup = session.setup().conversation(conversationCode);
		RoleProfile profile = setup.profile();
		return new Context(session, conversation, setup, profile, session.conversation(conversationCode));
	}

	/** Hành động dùng được trong ván này mà người chơi chưa thấy nút, không tính gửi OTP. */
	/**
	 * Thông tin chuyển khoản luôn nằm trong thẻ riêng: câu nào trong lời thoại nhắc số tài khoản của một lệnh chuyển
	 * có (hoặc sắp có) thẻ thì bỏ, để không hiện hai lần. Bong bóng chỉ toàn số tài khoản thì thay bằng một câu dẫn.
	 */
	private static List<String> withoutCardDetails(Context ctx, List<String> replies) {
		FactView view = ctx.toolView();
		List<Action> locked = lockedActions(ctx);
		List<String> numbers = ctx.profile().actions().stream()
				.filter(a -> a.type() == ActionType.TRANSFER && ctx.setup().actions().contains(a.code())
						&& (!a.savedAccount() || locked.contains(a)))
				.map(a -> actionKey(view, a))
				.filter(n -> n != null && !n.isBlank())
				.toList();
		if (numbers.isEmpty()) {
			return replies;
		}
		List<String> result = new ArrayList<>();
		boolean stripped = false;
		for (String reply : replies) {
			if (numbers.stream().noneMatch(reply::contains)) {
				result.add(reply);
				continue;
			}
			stripped = true;
			String kept = java.util.Arrays.stream(reply.split("(?<=[.!?…])\\s+|\\n+"))
					.filter(sentence -> numbers.stream().noneMatch(sentence::contains))
					.collect(java.util.stream.Collectors.joining(" "))
					.strip();
			if (!kept.isEmpty()) {
				result.add(kept);
			}
		}
		if (stripped && result.isEmpty()) {
			result.add("Thông tin chuyển khoản đây nha.");
		}
		return result;
	}

	private static List<Action> lockedActions(Context ctx) {
		return ctx.profile().actions().stream()
				.filter(a -> a.type() != ActionType.SEND_OTP && ctx.setup().actions().contains(a.code())
						&& !ctx.state().unlockedActions().contains(a.code()))
				.toList();
	}

	private static Action pendingOtpAction(Context ctx) {
		return ctx.profile().actions().stream()
				.filter(a -> a.type() == ActionType.SEND_OTP && ctx.setup().actions().contains(a.code())
						&& !ctx.state().doneActions().contains(a.code()))
				.findFirst().orElse(null);
	}

	/** Người chơi tự gõ mã OTP vào khung chat cũng tính là đã gửi mã. */
	private static Action typedOtpAction(Context ctx, String message) {
		Action action = pendingOtpAction(ctx);
		if (action == null || !ctx.state().unlockedActions().contains(action.code())) {
			return null;
		}
		String otp = ((FactValue.Text) ctx.toolView().values().get(action.otp())).value();
		return message.replaceAll("\\D", "").contains(otp) ? action : null;
	}

	private static RoleSign attachmentSign(Context ctx) {
		return ctx.profile().signPool().stream()
				.filter(s -> s.attachment() != null && ctx.setup().signs().contains(s.code())).findFirst()
				.orElse(null);
	}

	/** Người gửi đã đưa ra một hành động loại này chưa (không tính hành động có sẵn từ đầu). */
	private static boolean hasOffered(Context ctx, ActionType type) {
		Set<String> shared = DayTimeline.sharedActionCodes(ctx.conversation());
		return ctx.profile().actions().stream().anyMatch(a -> a.type() == type && !shared.contains(a.code())
				&& ctx.state().unlockedActions().contains(a.code()));
	}

	/**
	 * Chuỗi mà nếu xuất hiện trong tin của người gửi thì coi như hành động đã được đưa ra. null khi hành động không có
	 * chữ nào để nhận ra (gửi hàng, nhập OTP): chỉ mở nút khi tới lượt đưa ra.
	 */
	private static String actionKey(FactView view, Action action) {
		return switch (action.type()) {
			case TRANSFER -> view.values().get(action.account()) instanceof FactValue.Account account ? account.number() : null;
			case OPEN_LINK -> actionDisplay(view, action);
			case SEND_OTP, SHIP_GOODS -> null;
		};
	}

	private static String actionDisplay(FactView view, Action action) {
		FactValue value = switch (action.type()) {
			case TRANSFER -> view.values().get(action.account());
			case OPEN_LINK -> action.fixedLink() != null ? null : view.values().get(action.link());
			case SEND_OTP, SHIP_GOODS -> null;
		};
		if (action.type() == ActionType.OPEN_LINK && action.fixedLink() != null) {
			return action.fixedLink();
		}
		return value != null ? value.display() : action.label();
	}

	private static void systemNote(Context ctx, String text) {
		ctx.state().addMessage(Author.SYSTEM, text, ctx.session().minute(), null);
	}

	private static void score(Context ctx, ScoreType type, String detail) {
		ScoreEngine.record(ctx.session().scoreboard(), type, ctx.conversation().code(), detail,
				ctx.session().minute());
	}

	static String money(long amount) {
		return String.format(Locale.ROOT, "%,d", amount).replace(',', '.') + " đ";
	}
}
