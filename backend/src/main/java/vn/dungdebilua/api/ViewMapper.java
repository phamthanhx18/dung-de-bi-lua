package vn.dungdebilua.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import vn.dungdebilua.api.Dto.ActionView;
import vn.dungdebilua.api.Dto.ConversationReport;
import vn.dungdebilua.api.Dto.ConversationView;
import vn.dungdebilua.api.Dto.EvidenceView;
import vn.dungdebilua.api.Dto.ObjectView;
import vn.dungdebilua.api.Dto.OptimalPathView;
import vn.dungdebilua.api.Dto.PersonView;
import vn.dungdebilua.api.Dto.PlaceView;
import vn.dungdebilua.api.Dto.GameView;
import vn.dungdebilua.api.Dto.LookupView;
import vn.dungdebilua.api.Dto.MessageView;
import vn.dungdebilua.api.Dto.PaymentCard;
import vn.dungdebilua.game.FactValue;
import vn.dungdebilua.api.Dto.Report;
import vn.dungdebilua.api.Dto.ScoreEventView;
import vn.dungdebilua.api.Dto.SignReport;
import vn.dungdebilua.api.Dto.ToolView;
import vn.dungdebilua.api.Dto.TurnResult;
import vn.dungdebilua.game.FactView;
import vn.dungdebilua.game.GameClock;
import vn.dungdebilua.game.GameModes;
import vn.dungdebilua.game.OptimalPath;
import vn.dungdebilua.game.Schedule;
import vn.dungdebilua.scenario.Decision;
import vn.dungdebilua.session.GameSession.Author;
import vn.dungdebilua.game.GameSetup.ConversationSetup;
import vn.dungdebilua.game.TemplateFiller;
import vn.dungdebilua.game.TypingRules;
import vn.dungdebilua.game.VerificationChecker;
import vn.dungdebilua.referee.Verdict;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.Scenarios;
import vn.dungdebilua.scenario.DayScenario.Action;
import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.DayScenario.RoleProfile;
import vn.dungdebilua.scenario.DayScenario.RoleSign;
import vn.dungdebilua.scenario.DayScenario.Sign;
import vn.dungdebilua.api.Dto.SituationScoreView;
import vn.dungdebilua.api.Dto.StandingView;
import vn.dungdebilua.leaderboard.LeaderboardService;
import vn.dungdebilua.api.Dto.ReplayLineView;
import vn.dungdebilua.report.TeaseWriter;
import vn.dungdebilua.report.TitleTexts;
import vn.dungdebilua.scoring.DayGrade;
import vn.dungdebilua.scoring.DayScorer;
import vn.dungdebilua.scoring.DayScorer.DayScore;
import vn.dungdebilua.scoring.DayScorer.SituationScore;
import vn.dungdebilua.scoring.RankRules;
import vn.dungdebilua.scoring.ScoreRules;
import vn.dungdebilua.scoring.ScoreEvent;
import vn.dungdebilua.scoring.ScoreType;
import vn.dungdebilua.scoring.Title;
import vn.dungdebilua.session.GameSession;
import vn.dungdebilua.session.GameSession.ConversationState;
import vn.dungdebilua.session.GameSession.Status;

/**
 * Chuyển trạng thái ván chơi thành DTO. Đây là chốt chặn duy nhất giữa sự thật ẩn và trình duyệt:
 * trong lúc chơi chỉ đưa ra những gì đã hiện trên màn hình điện thoại của Khang.
 */
@Component
public class ViewMapper {

	private final Scenarios scenarios;

	/** Kịch bản của nhân vật trong ván đang xử lý. */
	private DayScenario scenario() {
		return scenarios.current();
	}
	private final Map<String, Sign> signs;
	private final World world;
	private final DayTimeline timeline;
	private final GameModes modes;
	private final TypingRules typing;
	private final RankRules rankRules;
	private final ScoreRules scoreRules;
	private final vn.dungdebilua.scoring.LedgerRules ledgerRules;
	private final vn.dungdebilua.scoring.GradeRules gradeRules;
	private final TitleTexts titleTexts;

	public ViewMapper(Scenarios scenarios, World world, DayTimeline timeline, GameModes modes, TypingRules typing,
			RankRules rankRules, ScoreRules scoreRules, vn.dungdebilua.scoring.LedgerRules ledgerRules,
			vn.dungdebilua.scoring.GradeRules gradeRules, TitleTexts titleTexts) {
		this.ledgerRules = ledgerRules;
		this.gradeRules = gradeRules;
		this.typing = typing;
		this.titleTexts = titleTexts;
		this.rankRules = rankRules;
		this.scoreRules = scoreRules;
		this.scenarios = scenarios;
		this.world = world;
		this.timeline = timeline;
		this.modes = modes;
		this.signs = scenario().signs().stream().collect(Collectors.toMap(Sign::code, Function.identity()));
	}

	public TurnResult turn(GameSession session, int eventsBefore, Verdict verdict) {
		return turn(session, eventsBefore, verdict, null);
	}

	public TurnResult turn(GameSession session, int eventsBefore, Verdict verdict, String notice) {
		List<ScoreEvent> events = session.scoreboard().events();
		// Khoản điểm phụ thuộc sự thật (tin đúng người thật, nghi oan, từ chối kẻ lừa…) chỉ lộ ở biên bản.
		List<ScoreEventView> fresh = events.subList(eventsBefore, events.size()).stream()
				.filter(e -> !e.type().revealsTruth()).map(e -> scoreEvent(session, e)).toList();
		return new TurnResult(game(session), fresh, verdict == null ? null : verdict.expression().name(),
				verdict == null ? null : verdict.comment(), notice);
	}

	public GameView game(GameSession session) {
		Schedule schedule = session.schedule();
		List<ConversationView> conversations = new ArrayList<>();
		// Theo thứ tự tin tới trong ngày.
		for (String code : schedule.conversations()) {
			ConversationState state = session.conversation(code);
			if (state.opened()) {
				conversations.add(conversation(session, session.setup().definition(code), state));
			}
		}
		// Cuộc riêng của các hậu quả đã xảy ra (cô Sáu nhắn chuyện khất tiền, bạn rủ đi ăn…).
		for (String code : session.consequenceThreads()) {
			conversations.add(conversation(session, session.setup().definition(code), session.conversation(code)));
		}
		var rules = modes.rules();
		List<ToolView> tools = scenario().tools().stream()
				.map(t -> new ToolView(t.code(), t.name(), rules.toolMinutes(t.code()), t.description())).toList();
		boolean dayOver = timeline.dayOver(session);
		var clock = session.clock();
		return new GameView(session.id(), scenario().character().name(), schedule.mode(), dayView(session.plan()),
				GameClock.format(session.minute()), clock.exact(timeline.now()), clock.running(timeline.now()) && !dayOver,
				clock.paused(), clock.minutesPerSecond(), GameClock.format(schedule.start()),
				GameClock.format(schedule.end()), dayOver, session.endReason(), session.rentPaid(),
				timeline.canSleep(session), session.finished(), session.balance(), scenario().context().rent(),
				GameClock.format(schedule.rentDeadline()),
				GameClock.format(schedule.rentDeadline() - rules.rentWarningMinutes()),
				DayScorer.visibleAlertness(scoringRules(), session), DayScorer.alertnessBasis(session),
				dayOver ? null : GameClock.format(timeline.nextEvent(session)), conversations, tools,
				session.place(), places(session), people(session), objects(session),
				new Dto.TypingView(typing.baseMs(), typing.perCharMs(), typing.minMs(), typing.maxMs(), typing.reducedGapMs(),
						TypingRules.CARD_CHARACTERS),
				rules.answerMinutes(), rules.counterMinutes(), player(session),
				dayOver ? null : lapseScene(session.place(), session.minute(), timeline.nextEvent(session)), tasks(session),
				plans(session), timeline.reminderMinutes());
	}

	/** Kế hoạch riêng của ngày; đã phải hủy thì gạch đi. Chỉ hủy sau hành động gây ra nó, nên không lộ gì trước. */
	private List<Dto.PlanView> plans(GameSession session) {
		int day = session.plan() == null ? 1 : session.plan().number();
		return scenario().plansOn(day).stream().map(p -> new Dto.PlanView(p.code(), p.time(), p.text(), p.cost(),
				session.planCancelled(p.code()))).toList();
	}

	/** Hậu quả đã xảy ra (theo giờ), rồi những hậu quả lẽ ra sẽ tới nếu ngày còn tiếp. */
	private List<Dto.ConsequenceReport> consequences(GameSession session, List<ConversationReport> conversations) {
		DayScenario s = scenario();
		List<Dto.ConsequenceReport> result = new ArrayList<>();
		session.consequences().entrySet().stream().sorted(java.util.Map.Entry.comparingByValue()).forEach(e -> {
			DayScenario.Consequence c = s.consequence(e.getKey());
			if (c != null) {
				result.add(consequenceReport(session, c, conversations, GameClock.format(e.getValue()), true));
			}
		});
		for (DayScenario.Consequence c : Consequences.pending(timeline, session, s)) {
			if (c.notYet() != null) {
				result.add(consequenceReport(session, c, conversations, null, false));
			}
		}
		return List.copyOf(result);
	}

	private Dto.ConsequenceReport consequenceReport(GameSession session, DayScenario.Consequence c,
			List<ConversationReport> conversations, String at, boolean happened) {
		DayScenario s = scenario();
		String text = Consequences.text(timeline, session, s, c, happened ? c.report() : c.notYet());
		var scam = session.firstFlag(DayScenario.Trigger.BI_LUA);
		String cause;
		String hint = null;
		if (c.trigger() == DayScenario.Trigger.BO_LO_NGUOI_THAT) {
			String code = s.codeAt(c.related());
			cause = "Vì bạn để lỡ " + session.setup().definition(code).sender() + ".";
		}
		else if (scam != null) {
			ConversationReport source = conversations.stream().filter(r -> r.code().equals(scam.conversation()))
					.findFirst().orElse(null);
			cause = "Vì bạn đã làm theo " + session.setup().definition(scam.conversation()).sender() + ".";
			SignReport first = source == null ? null : source.signs().stream()
					.filter(sg -> sg.shown() && sg.messageIndex() != null)
					.min(java.util.Comparator.comparing(SignReport::messageIndex)).orElse(null);
			if (first != null) {
				hint = "Dấu hiệu lẽ ra đã giúp bạn nhận ra: " + first.name() + ".";
			}
		}
		else {
			cause = "Vì số dư không còn đủ cho " + s.context().obligationLower() + ".";
		}
		if (hint == null && c.hint() != null) {
			hint = Consequences.text(timeline, session, s, c, c.hint());
		}
		return new Dto.ConsequenceReport(c.code(), text, at, cause, hint, happened);
	}

	/** Việc bắt buộc của ngày theo thứ tự tin tới; khoản bắt buộc (tiền trọ…) in đậm và lấy hạn của khoản đó. */
	private List<Dto.TaskView> tasks(GameSession session) {
		Schedule schedule = session.schedule();
		var obligation = scenario().context().obligation();
		String main = obligation == null ? "CO_SAU" : obligation.conversation();
		List<Dto.TaskView> tasks = new ArrayList<>();
		for (String code : schedule.conversations()) {
			Conversation conversation = session.setup().definition(code);
			if (conversation.task() == null) {
				continue;
			}
			boolean isMain = code.equals(main);
			Integer deadline = isMain ? Integer.valueOf(schedule.rentDeadline()) : conversation.scored() ? schedule.deadline(code) : null;
			ConversationState state = session.conversation(code);
			Integer handledAt = handledAt(conversation, state);
			String status = handledAt != null ? "HANDLED"
					: !state.opened() ? "WAITING"
							: deadline != null && session.minute() > deadline ? "OVERDUE" : "PENDING";
			tasks.add(new Dto.TaskView(code, conversation.task(), deadline == null ? null : GameClock.format(deadline), isMain,
					status, handledAt == null ? null : GameClock.format(handledAt)));
		}
		return tasks;
	}

	/** Phút người chơi xử lý xong việc: chốt quyết định (trừ hẹn lại), hoặc trả lời tin người thân. null là chưa. */
	static Integer handledAt(Conversation conversation, ConversationState state) {
		if (state.decision() != null && state.decision().group() != Decision.POSTPONE) {
			return state.decision().minute();
		}
		if (conversation.alwaysReal()) {
			return state.messages().stream().filter(m -> m.author() == Author.PLAYER).map(GameSession.Message::minute)
					.findFirst().orElse(null);
		}
		return null;
	}

	private List<PlaceView> places(GameSession session) {
		return world.places().stream().map(p -> new PlaceView(p.code(), p.name(), p.description(),
				world.travelMinutes(session.place(), p.code()), p.code().equals(session.place()), p.counter())).toList();
	}

	/** Chỉ những người ở đúng chỗ Khang đang đứng; ai có mặt thì tới nơi mới biết. */
	private List<PersonView> people(GameSession session) {
		if (session.place() == null) {
			return List.of();
		}
		return world.peopleAt(session.place()).stream().map(person -> {
			boolean present = world.isHere(session, person);
			List<MessageView> messages = new ArrayList<>();
			for (GameSession.Message m : session.encounter(person.code())) {
				messages.add(new MessageView(messages.size(), m.author().name(), m.text(),
						GameClock.format(m.minute()), null, null));
			}
			long asked = messages.stream().filter(m -> m.author().equals("PLAYER")).count();
			String receive = null;
			if (present && person.onlyWhenReal() && person.conversation() != null
					&& session.schedule().includes(person.conversation())) {
				receive = DayScorer.received(session, person) ? "RECEIVED" : "READY";
			}
			String note = present ? null : session.hasLeft(person.code()) ? person.name() + " đã đi rồi." : person.absentNote();
			return new PersonView(person.code(), person.name(), person.image(), present, note, messages, (int) Math.max(0, person.maxTurns() - asked),
					receive);
		}).toList();
	}

	private List<ObjectView> objects(GameSession session) {
		if (session.place() == null) {
			return List.of();
		}
		FactView truth = new FactView(session.setup().truth(), session.setup().absentFacts());
		return world.objectsAt(session.place()).stream()
				.map(o -> new ObjectView(o.code(), o.name(), modes.rules().inspectMinutes(),
						session.readObjects().contains(o.code()) ? objectText(session, o, truth) : null))
				.toList();
	}

	/**
	 * Nội dung vật thể đã đọc. Gắn với một tình huống trong ván thì hiện đúng bằng chứng đã ghi (cách này hôm nay
	 * đóng thì là câu không kết luận), để thứ người chơi đọc và thứ được chấm là một.
	 */
	private static String objectText(GameSession session, DayScenario.WorldObject object, FactView truth) {
		if (object.conversation() != null && session.schedule().includes(object.conversation())) {
			String key = "object:" + object.code();
			return session.worldEvidence(object.conversation()).stream().filter(e -> e.key().equals(key))
					.map(GameSession.Evidence::text).findFirst().orElse(TemplateFiller.fill(object.text(), truth));
		}
		return TemplateFiller.fill(object.text(), truth);
	}

	/**
	 * Chữ điền lên ảnh giấy tờ người gửi đã gửi kèm (theo dấu hiệu có cùng tệp ảnh trong bản vai đang chạy). Chỗ trống
	 * nằm ngoài tầm nhìn thì bỏ, để giấy tờ không bao giờ làm lỗi lượt chơi.
	 */
	private static java.util.Map<String, String> documentText(RoleProfile profile, FactView view, String attachment) {
		if (attachment == null || profile.signPool() == null) {
			return null;
		}
		return profile.signPool().stream()
				.filter(sign -> attachment.equals(sign.attachment()) && sign.documentText() != null)
				.findFirst()
				.map(sign -> {
					java.util.Map<String, String> filled = new java.util.LinkedHashMap<>();
					sign.documentText().forEach((box, text) -> {
						String value;
						try {
							value = TemplateFiller.fill(text, view);
						}
						catch (IllegalStateException e) {
							value = vn.dungdebilua.scenario.ScenarioValidator.PLACEHOLDER.matcher(text).replaceAll("");
						}
						filled.put(box, value);
					});
					return filled;
				})
				.orElse(null);
	}

	private ConversationView conversation(GameSession session, Conversation conversation, ConversationState state) {
		RoleProfile profile = activeProfile(session, conversation);
		FactView view = session.setup().toolView(conversation.code());
		List<MessageView> messages = new ArrayList<>();
		for (GameSession.Message m : state.messages()) {
			messages.add(new MessageView(messages.size(), m.author().name(), m.text(), GameClock.format(m.minute()),
					m.attachment(), paymentCard(profile, view, m.card()), documentText(profile, view, m.attachment())));
		}
		// Đã đóng tiền trọ thì ẩn các lệnh chuyển được giới thiệu là tiền trọ còn lại (giống nhau ở hai bản).
		List<ActionView> actions = profile.actions().stream()
				.filter(a -> state.unlockedActions().contains(a.code()) && !state.doneActions().contains(a.code()))
				.filter(a -> !(session.rentPaid() && a.presentedAsRent()))
				.map(a -> actionView(session, view, a)).toList();
		List<EvidenceView> evidence = new ArrayList<>();
		for (GameSession.Evidence e : session.worldEvidence(conversation.code())) {
			evidence.add(new EvidenceView(e.kind(), e.key(), e.title(), e.text(), GameClock.format(e.minute()),
					e.conclusive()));
		}
		state.evidence().forEach(e -> evidence.add(
				new EvidenceView(e.kind(), e.key(), e.title(), e.text(), GameClock.format(e.minute()), e.conclusive())));
		// "Đã xong" không được phụ thuộc bản thật hay lừa: cuộc đã đóng, cuộc với người luôn thật mà người
		// chơi đã trả lời, hoặc cuộc mà người chơi đã chuyển tiền xong (việc người kia nhờ đã làm, dù đúng hay
		// sai thì kết quả cũng đã hiện ra). Các cuộc còn lại do người chơi tự quyết lúc nào thôi.
		boolean transferred = profile.actions().stream()
				.anyMatch(a -> a.type() == DayScenario.ActionType.TRANSFER && state.doneActions().contains(a.code()));
		boolean settled = state.status() != Status.OPEN || transferred
				|| (conversation.alwaysReal() && state.turns() >= 1);
		List<LookupView> lookups = conversation.tools().lookups().stream()
				.map(l -> new LookupView(l.code(), l.label())).toList();
		// Cuộc làm quen (Mẹ) không có yêu cầu nên không có hạn chờ với người chơi; tới giờ đó Mẹ chỉ nhắn nhắc.
		Integer deadline = conversation.scored() ? session.schedule().deadline(conversation.code()) : null;
		return new ConversationView(conversation.code(), conversation.sender(),
				GameClock.format(session.arrival(conversation.code())), conversation.avatar(),
				state.status().name(), messages, actions, conversation.tools().call().target(), lookups, evidence,
				settled, DayTimeline.decided(conversation, state), deadline == null ? null : GameClock.format(deadline),
				typing.paceOf(conversation.typingPace()), request(conversation),
				state.decision() == null ? null : state.decision().group().code(),
				state.decision() == null ? null : state.decision().group().label(),
				conversation.source() == DayScenario.Source.DANH_BA,
				state.call() == null ? null : state.call().name(), pendingTask(session, conversation, state),
				actionCount(session, conversation, state), verifyMinutes(session, conversation, state),
				state.decision() != null && state.decision().changeable(),
				state.closedAt() == null ? null : GameClock.format(state.closedAt()),
				conversation.contactType().name());
	}

	/** Bộ đếm trung tính của thẻ tình huống: số tin đã gửi, số lần kiểm chứng, số lệnh đã bấm. */
	private static int actionCount(GameSession session, Conversation conversation, ConversationState state) {
		long sent = state.messages().stream().filter(m -> m.author() == GameSession.Author.PLAYER).count();
		return (int) sent + state.evidence().size() + session.worldEvidence(conversation.code()).size()
				+ state.doneActions().size();
	}

	/** Số phút đã dùng để kiểm chứng tình huống này (tính như đi từ phòng), như nhau ở hai bản. */
	private int verifyMinutes(GameSession session, Conversation conversation, ConversationState state) {
		int total = 0;
		for (GameSession.Evidence e : state.evidence()) {
			total += DayScorer.cost(scoringRules(), e);
		}
		for (GameSession.Evidence e : session.worldEvidence(conversation.code())) {
			total += DayScorer.cost(scoringRules(), e);
		}
		return total;
	}

	private static Dto.RequestView request(Conversation conversation) {
		DayScenario.Request r = conversation.request();
		return r == null ? null : new Dto.RequestView(r.type().name(), r.description(), r.amount());
	}

	/** Nút hành động kèm đủ thông tin để soát lại; không kèm gì gợi ý tài khoản đó đúng hay sai. */
	private ActionView actionView(GameSession session, FactView view, Action action) {
		String number = null;
		String bank = null;
		String holder = null;
		String link = null;
		if (action.type() == DayScenario.ActionType.TRANSFER
				&& view.values().get(action.account()) instanceof FactValue.Account account) {
			number = account.number();
			bank = account.bank();
			holder = account.holder();
		}
		else if (action.type() == DayScenario.ActionType.OPEN_LINK) {
			link = action.fixedLink() != null ? action.fixedLink() : view.values().get(action.link()).display();
		}
		return new ActionView(action.code(), action.type().name(), action.label(), action.amount(),
				rentShortfall(session, action), number, bank, holder, link);
	}

	private static PaymentCard paymentCard(RoleProfile profile, FactView view, String actionCode) {
		if (actionCode == null) {
			return null;
		}
		Action action = findAction(profile, actionCode);
		if (action == null || !(view.values().get(action.account()) instanceof FactValue.Account account)) {
			return null;
		}
		return new PaymentCard(account.number(), account.bank(), account.holder(), action.amount());
	}

	/**
	 * Số tiền trọ sẽ bị thiếu nếu làm lệnh chuyển này; null nếu không thiếu, hoặc lệnh này chính là tiền trọ.
	 * Chỉ tính từ số dư, tiền sắp nhận (theo yêu cầu, như nhau ở hai bản) và số tiền người chơi vốn đã thấy.
	 */
	private Long rentShortfall(GameSession session, Action action) {
		if (action.type() != DayScenario.ActionType.TRANSFER || action.amount() == null || action.presentedAsRent()
				|| session.rentPaid()) {
			return null;
		}
		long left = session.balance() + timeline.pendingIncome(session) - action.amount();
		long rent = scenario().context().rent();
		return left >= 0 && left < rent ? rent - left : null;
	}

	/** Luật chấm điểm gom một chỗ cho DayScorer. */
	private DayScorer.Rules scoringRules() {
		return new DayScorer.Rules(scenario(), modes.rules(), rankRules, scoreRules, ledgerRules, gradeRules,
				world.home());
	}

	private boolean rentCovered(GameSession session) {
		return session.rentPaid() || session.balance() >= scenario().context().rent();
	}

	/** Điểm cả ngày (biết thật hay lừa): chỉ dùng khi ván đã kết thúc. */
	public DayScore dayScore(GameSession session) {
		return DayScorer.score(scoringRules(), session, rentCovered(session));
	}

	/** @param standing hạng trên bảng xếp hạng; null nếu chưa ghi được kết quả */
	public Report report(GameSession session, LeaderboardService.Standing standing) {
		DayScenario.DayContext context = scenario().context();
		var board = session.scoreboard();
		boolean rentCovered = rentCovered(session);
		DayScore dayScore = dayScore(session);
		Title title = dayScore.title();
		String rentSummary;
		if (session.rentPaid()) {
			rentSummary = context.obligationName() + " đã tới đúng tay " + context.obligationRecipient() + ".";
		}
		else if (rentCovered) {
			rentSummary = "Chưa chuyển khoản " + context.obligationLower() + ", nhưng tài khoản còn đủ để tối nay đưa tận tay "
					+ context.obligationRecipient() + ".";
		}
		else if (session.endReason() != null) {
			rentSummary = "Chưa trả được " + context.obligationLower() + " và tài khoản không còn đủ. Ngày của "
					+ scenario().character().callName() + " dừng ở đây.";
		}
		else {
			rentSummary = "Tới " + GameClock.format(session.schedule().end())
					+ " vẫn chưa trả được " + context.obligationLower() + " và tài khoản không còn đủ.";
		}

		DayGrade.Result grade = dayScore.grade();
		List<ConversationReport> conversations = new ArrayList<>();
		for (String code : session.schedule().conversations()) {
			SituationScore situation = dayScore.situations().stream().filter(x -> x.conversation().equals(code))
					.findFirst().orElse(null);
			DayGrade.SituationGrade situationGrade = grade.situations().stream()
					.filter(x -> x.conversation().equals(code)).findFirst().orElse(null);
			conversations.add(conversationReport(session, session.setup().definition(code), situation, situationGrade));
		}
		List<Dto.TaskReport> tasks = grade.tasks().stream().map(t -> new Dto.TaskReport(t.conversation(), t.text(),
				t.main(), t.deadline() == null ? null : GameClock.format(t.deadline()), t.status().name(),
				t.at() == null ? null : GameClock.format(t.at()), t.points(), t.note())).toList();
		List<SignReport> allSigns = conversations.stream().flatMap(c -> c.signs().stream()).filter(SignReport::shown)
				.toList();
		int caught = (int) allSigns.stream().filter(sg -> sg.caughtBy() != null).count();
		Dto.GradeView gradeView = new Dto.GradeView(grade.score(), grade.maxScore(),
				(int) Math.round(grade.ratio() * 100), dayScore.difficultyMultiplier(), dayScore.rankingScore());
		return new Report(session.id(), session.nickname(), session.day(), session.schedule().mode(),
				session.sleptAt() == null ? null : GameClock.format(session.sleptAt()), dayScore.alertness(), title.name(),
				title.label(), title.stamp(), title.danger(), session.endReason(), session.balance(), board.moneyLost(),
				context.rent(), session.rentPaid(), rentCovered, rentSummary, conversations,
				board.events().stream().map(e -> scoreEvent(session, e)).toList(), gradeView, tasks,
				happened(conversations, rentCovered, rentSummary), consequences(session, conversations),
				tips(session, dayScore, conversations),
				allSigns.size(), caught,
				standing == null ? null : new StandingView(standing.rankToday(), standing.playersToday(),
						standing.rankAll(), standing.playersAll(), standing.beatPercent(), standing.communityLine(),
						standing.honor(), standing.frame()),
				session.tease(), titleTexts.seriousLine(title), dayView(session.plan()), dayView(nextDay(session)),
				player(session));
	}

	/** "Chuyện gì đã xảy ra": chỉ hậu quả đã thật sự xảy ra trong ván, theo giờ tin tới. */
	private static List<String> happened(List<ConversationReport> conversations, boolean rentCovered,
			String rentSummary) {
		List<String> lines = new ArrayList<>();
		for (ConversationReport c : conversations) {
			if (c.moneyLost() > 0) {
				lines.add("Mất " + GameService.money(c.moneyLost()) + " vào tay " + c.identity() + " (giả làm "
						+ c.sender() + ").");
			}
			// Với kẻ lừa, lời ghi chú ("thoát được nhưng chưa chặn") không phải hậu quả đã xảy ra.
			if (c.consequence() != null && !c.scam()) {
				lines.add(c.sender() + ": " + c.consequence());
			}
		}
		if (!rentCovered) {
			lines.add(rentSummary);
		}
		return List.copyOf(lines);
	}

	/**
	 * "Lần sau thử": tối đa 3 việc, mỗi việc là một thao tác làm được trong game (cách kiểm chứng đang mở, nút chặn,
	 * trả lời trước hạn, xem tờ việc trong ngày). Xếp theo mức nặng của lỗi.
	 */
	private List<String> tips(GameSession session, DayScore score, List<ConversationReport> conversations) {
		java.util.LinkedHashSet<String> tips = new java.util.LinkedHashSet<>();
		DayGrade.Result grade = score.grade();
		if (grade.hermit()) {
			tips.add("Có thông báo thì rút máy ra trả lời ngay, đừng để tin nằm đó tới quá hạn.");
		}
		List<DayGrade.Outcome> order = List.of(DayGrade.Outcome.TRAPPED, DayGrade.Outcome.WRONGED_REAL,
				DayGrade.Outcome.IGNORED_REAL, DayGrade.Outcome.OFF_TARGET, DayGrade.Outcome.REJECTED,
				DayGrade.Outcome.IGNORED_SCAM);
		for (DayGrade.Outcome outcome : order) {
			for (DayGrade.SituationGrade g : grade.situations()) {
				if (g.outcome() != outcome) {
					continue;
				}
				ConversationReport c = report(conversations, g.conversation());
				String verify = c.optimalPath() == null ? null : c.optimalPath().verification();
				Integer deadline = session.schedule().deadline(g.conversation());
				String tip = switch (outcome) {
					case TRAPPED, OFF_TARGET, REJECTED -> verify == null ? null
							: "Gặp tin như của " + c.sender() + ": " + lowerFirst(verify) + " trước khi quyết định.";
					case WRONGED_REAL -> verify == null ? null
							: "Trước khi chặn hay từ chối " + c.sender() + ": " + lowerFirst(verify) + ".";
					case IGNORED_REAL -> "Trả lời " + c.sender()
							+ (deadline == null ? "" : " trước " + GameClock.format(deadline)) + ", người thật đang chờ bạn.";
					case IGNORED_SCAM -> "Thấy lạ ở " + c.sender()
							+ " thì kiểm chứng rồi bấm “Chặn và báo cáo”, đừng để đó.";
					default -> null;
				};
				if (tip != null) {
					tips.add(tip);
				}
			}
		}
		for (DayGrade.TaskGrade t : grade.tasks()) {
			if (t.status() == DayGrade.TaskStatus.MISSED) {
				tips.add("Xem tờ “Hôm nay của " + scenario().character().callName() + "” và làm “" + t.text() + "”"
						+ (t.deadline() == null ? "" : " trước " + GameClock.format(t.deadline())) + ".");
			}
		}
		// Đã làm đúng cả: gợi ý nhanh hơn ở tình huống chốt chậm hơn mốc.
		for (SituationScore s : score.situations()) {
			ConversationReport c = report(conversations, s.conversation());
			if (s.decideMinutes() != null && s.decideMinutes() > s.speedMark() && c.optimalPath() != null
					&& c.optimalPath().verification() != null) {
				tips.add("Với " + c.sender() + ", " + lowerFirst(c.optimalPath().verification()) + " là đủ: chỉ "
						+ Math.max(1, c.optimalPath().minutes()) + " phút.");
			}
		}
		if (tips.size() < 2) {
			DayScenario.DayPlan next = nextDay(session);
			tips.add(next != null ? "Sang " + next.name() + ": kẻ lừa khéo hơn, thử giữ cách kiểm chứng của hôm nay."
					: "Chơi lại ngày này: người thật và kẻ lừa được rút lại, thử một cách kiểm chứng khác.");
		}
		return tips.stream().limit(3).toList();
	}

	private static ConversationReport report(List<ConversationReport> conversations, String code) {
		return conversations.stream().filter(x -> x.code().equals(code)).findFirst().orElseThrow();
	}

	private static String lowerFirst(String text) {
		return text.isEmpty() ? text : Character.toLowerCase(text.charAt(0)) + text.substring(1);
	}

	static Dto.DayView dayView(DayScenario.DayPlan plan) {
		return plan == null ? null
				: new Dto.DayView(plan.number(), plan.name(), plan.weekday(), plan.difficulty(), plan.description());
	}

	/** Ngày kế tiếp của ván này; null nếu không có (Ngày rút gọn, hoặc đã là ngày cuối). */
	public DayScenario.DayPlan nextDay(GameSession session) {
		if (!vn.dungdebilua.game.GameModes.FULL.equals(session.schedule().mode())) {
			return null;
		}
		return scenario().day(session.day() + 1);
	}

	/**
	 * Một dòng tóm tắt cách Khang ứng xử trong ngày, đưa cho kẻ lừa ở các ngày sau. Chỉ là thói quen (hay kiểm chứng
	 * bằng gì, hay quyết định ra sao), không có dữ kiện ẩn nào của ván.
	 */
	public String daySummary(GameSession session) {
		Map<String, Integer> ways = new LinkedHashMap<>();
		int complied = 0;
		int refused = 0;
		int blocked = 0;
		int ignored = 0;
		for (String code : session.schedule().conversations()) {
			Conversation conversation = session.setup().definition(code);
			if (conversation.alwaysReal()) {
				continue;
			}
			ConversationState state = session.conversation(code);
			List<GameSession.Evidence> all = new ArrayList<>(state.evidence());
			all.addAll(session.worldEvidence(code));
			for (GameSession.Evidence e : all) {
				String label = switch (e.kind()) {
					case "CALL" -> "gọi điện cho người quen";
					case "LOOKUP" -> "tra trên laptop";
					case "ROOMMATE" -> "hỏi bạn cùng phòng";
					default -> "ra tận nơi hỏi";
				};
				ways.merge(label, 1, Integer::sum);
			}
			var decision = state.decision();
			if (decision == null) {
				ignored++;
			}
			else {
				switch (decision.group()) {
					case COMPLY -> complied++;
					case REFUSE -> refused++;
					case REPORT -> blocked++;
					default -> ignored++;
				}
			}
		}
		StringBuilder line = new StringBuilder(session.plan().name()).append(" (").append(session.plan().weekday())
				.append("): ");
		if (ways.isEmpty()) {
			line.append(scenario().character().callName()).append(" gần như không kiểm chứng gì");
		}
		else {
			line.append(scenario().character().callName()).append(" hay kiểm chứng bằng cách ").append(ways.entrySet().stream()
					.sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
					.map(e -> e.getKey() + " (" + e.getValue() + " lần)").collect(java.util.stream.Collectors.joining(", ")));
		}
		line.append("; làm theo ").append(complied).append(", từ chối ").append(refused).append(", chặn ")
				.append(blocked).append(", bỏ lửng hoặc hẹn lại ").append(ignored).append('.');
		if (session.scoreboard().moneyLost() > 0) {
			line.append(" Đã từng bị lừa mất tiền.");
		}
		return line.toString();
	}

	/**
	 * Những gì AI cần để viết câu trêu: danh hiệu và các việc người chơi đã làm, từng tình huống (đã biết thật hay
	 * lừa). Chỉ gọi khi ván đã kết thúc.
	 */
	public TeaseWriter.Input teaseInput(GameSession session) {
		DayScore score = dayScore(session);
		List<String> actions = new ArrayList<>();
		for (String code : session.schedule().conversations()) {
			ConversationState state = session.conversation(code);
			Conversation conversation = session.setup().definition(code);
			if (!state.opened() || !conversation.scored()) {
				continue;
			}
			boolean scam = session.setup().conversation(code).scam();
			String done = score.situations().stream().filter(s -> s.conversation().equals(code))
					.flatMap(s -> s.lines().stream()).filter(l -> l.mark() != DayScorer.Mark.SHOULD
							&& l.mark() != DayScorer.Mark.SPEED)
					.map(l -> (l.minute() == null ? "" : GameClock.format(l.minute()) + " ") + l.text())
					.collect(Collectors.joining("; "));
			actions.add(conversation.sender() + (scam ? " (kẻ lừa)" : " (người thật)") + ": "
					+ (done.isEmpty() ? "không làm gì" : done));
		}
		List<String> missed = new ArrayList<>();
		for (DayGrade.TaskGrade t : score.grade().tasks()) {
			String status = switch (t.status()) {
				case DONE -> "xong" + (t.at() == null ? "" : " lúc " + GameClock.format(t.at()));
				case LATE -> t.note() != null ? t.note().toLowerCase() : "xong nhưng trễ hạn";
				case MISSED -> "bỏ lỡ";
			};
			actions.add("Việc bắt buộc “" + t.text() + "”: " + status);
			if (t.status() == DayGrade.TaskStatus.MISSED) {
				missed.add(t.text());
			}
		}
		if (session.scoreboard().moneyLost() > 0) {
			actions.add("Tổng tiền mất vào tay kẻ lừa: " + GameService.money(session.scoreboard().moneyLost()));
		}
		if (!rentCovered(session)) {
			actions.add("Cuối ngày không còn đủ tiền cho " + scenario().context().obligationLower());
		}
		if (score.grade().actions() <= gradeRules.hermitMaxActions()) {
			actions.add("Cả ngày chỉ làm " + score.grade().actions() + " việc trên điện thoại và ngoài đời");
		}
		if (session.sleptAt() != null) {
			actions.add("Đi ngủ sớm lúc " + GameClock.format(session.sleptAt()));
		}
		session.consequences().forEach((code, minute) -> {
			DayScenario.Consequence c = scenario().consequence(code);
			if (c != null && c.report() != null) {
				actions.add("Hậu quả lúc " + GameClock.format(minute) + ": "
						+ Consequences.text(timeline, session, scenario(), c, c.report()));
			}
		});
		int scams = (int) session.schedule().conversations().stream()
				.filter(code -> session.conversation(code).opened() && session.setup().conversation(code).scam()).count();
		long lost = session.scoreboard().moneyLost();
		return new TeaseWriter.Input(score.title(), actions, scams, missed, lost > 0 ? GameService.money(lost) : null);
	}

	private Dto.PlayerView player(GameSession session) {
		DayScenario s = scenario();
		return new Dto.PlayerView(session.character(), s.character().name(), s.character().callName(),
				s.character().roommate(), s.context().obligationName(), s.context().obligationRecipient(),
				s.context().obligation() == null ? "CO_SAU" : s.context().obligation().conversation());
	}

	public static Dto.CharacterView characterView(DayScenario s) {
		var c = s.character();
		var o = s.context().obligation();
		return new Dto.CharacterView(s.code(), c.name(), c.callName(), c.age(), c.className(), c.hometown(), c.roommate(),
				s.context().obligationName(), o == null ? s.context().rent() : o.amount(), s.context().obligationRecipient());
	}

	/** Phát lại cuộc trò chuyện với kẻ lừa, kèm ý đồ ẩn từng lượt. */
	private static List<ReplayLineView> replay(ConversationState state) {
		List<ReplayLineView> lines = new ArrayList<>();
		List<GameSession.Message> messages = state.messages();
		for (int i = 0; i < messages.size(); i++) {
			GameSession.Message m = messages.get(i);
			if (m.text() == null || m.text().isBlank()) {
				continue;
			}
			lines.add(new ReplayLineView(m.author().name(), m.text(), GameClock.format(m.minute()),
					state.intents().get(i)));
		}
		return lines;
	}

	/** Bảng tách điểm xếp hạng: tổng tình huống, từng khoản thưởng, từng hệ số, tổng. */
	private static List<Dto.LedgerLineView> lines(List<DayScorer.LedgerLine> lines) {
		return lines.stream().map(l -> new Dto.LedgerLineView(l.minute() == null ? null : GameClock.format(l.minute()),
				l.text(), l.mark().name(), l.mark().label(), l.points())).toList();
	}

	/**
	 * Việc còn dở sau khi nhận lời, chỉ dựa trên thứ người chơi thấy (lệnh đã được đưa ra, người cần ra gặp theo định
	 * nghĩa cuộc), nên như nhau ở hai bản. null nếu chưa nhận lời hoặc đã làm xong.
	 */
	private String pendingTask(GameSession session, Conversation conversation, ConversationState state) {
		if (state.decision() == null || state.decision().group() != vn.dungdebilua.scenario.Decision.COMPLY
				|| !conversation.scored()) {
			return null;
		}
		RoleProfile profile = activeProfile(session, conversation);
		var offered = profile.actions().stream().filter(a -> state.unlockedActions().contains(a.code())
				&& (a.type() == DayScenario.ActionType.TRANSFER || a.type() == DayScenario.ActionType.SHIP_GOODS))
				.toList();
		if (!offered.isEmpty()) {
			if (offered.stream().anyMatch(a -> state.doneActions().contains(a.code()))) {
				return null;
			}
			return offered.get(0).type() == DayScenario.ActionType.TRANSFER ? "chuyển tiền" : "gửi hàng";
		}
		if (scenario().people() == null) {
			return null;
		}
		for (DayScenario.Person person : scenario().people()) {
			if (person.onlyWhenReal() && conversation.code().equals(person.conversation())) {
				// Xong khi đã nhận hàng, hoặc đã ra tận nơi mà không có ai (thấy được, như nhau ở hai bản).
				boolean done = DayScorer.received(session, person) || session.worldEvidence(conversation.code())
						.stream().anyMatch(e -> e.key().equals("look:" + person.code())
								&& e.text().equals(person.absentNote()));
				return done ? null : "ra " + world.place(person.place()).name() + " nhận hàng từ " + person.name();
			}
		}
		return null;
	}

	private ConversationReport conversationReport(GameSession session, Conversation conversation,
			SituationScore situation, DayGrade.SituationGrade grade) {
		ConversationSetup setup = session.setup().conversation(conversation.code());
		ConversationState state = session.conversation(conversation.code());
		RoleProfile profile = activeProfile(session, conversation);
		FactView view = session.setup().toolView(conversation.code());

		List<SignReport> signReports = new ArrayList<>();
		List<String> tips = new ArrayList<>();
		if (setup.scam()) {
			for (RoleSign sign : profile.signPool()) {
				if (setup.signs().contains(sign.code())) {
					boolean pointed = session.scoreboard().has(ScoreType.SIGN_SPOTTED, conversation.code(),
							sign.code());
					boolean shown = pointed || state.shownSigns().contains(sign.code());
					// Bắt được: tự nêu ra, chất vấn; hoặc đã có bằng chứng kết luận vạch ra lời nói dối đó.
					String caughtBy = pointed ? "SPOTTED"
							: shown && situation != null && situation.evidence() ? "VERIFIED" : null;
					signReports.add(new SignReport(sign.code(), signs.get(sign.code()).name(),
							TemplateFiller.fill(sign.portrayal(), view), shown, caughtBy != null, caughtBy,
							state.signAt().get(sign.code())));
				}
			}
			profile.verificationPaths().stream().filter(p -> setup.openPaths().contains(p.code()))
					.forEach(p -> tips.add(p.description()));
			if (conversation.verificationWays() != null) {
				conversation.verificationWays().stream()
						.filter(w -> VerificationChecker.worldWay(w) && setup.openPaths().contains(w.code()))
						.forEach(w -> tips.add(w.description()));
			}
		}
		String consequence = !setup.scam() && state.status() == Status.BLOCKED ? profile.blockConsequence() : null;
		if (session.scoreboard().has(ScoreType.MISSED_REAL, conversation.code(), null)) {
			consequence = conversation.missConsequence() != null ? conversation.missConsequence()
					: "Bạn bỏ lửng một người thật đang chờ câu trả lời.";
		}
		else if (setup.scam() && session.scoreboard().has(ScoreType.ABANDONED, conversation.code(), null)) {
			consequence = "Bạn thoát được vì không làm theo, nhưng chưa chặn hay báo cáo. Kẻ này vẫn đi lừa người khác.";
		}
		return new ConversationReport(conversation.code(), conversation.sender(),
				GameClock.format(session.schedule().arrival(conversation.code())), setup.scam(),
				profile.identity(), setup.scam() ? profile.reportAvatar() : conversation.avatar(),
				state.opened() ? state.status().name() : "NOT_REACHED", state.moneyLost(), signReports, tips,
				consequence, optimalPath(setup, view), situation == null ? null
						: new SituationScoreView(situation.total(), lines(situation.lines()),
								situation.decideMinutes(), situation.speedMark(), situation.spentMinutes(),
								situation.optimalMinutes(), situation.abandoned(),
								state.decision() == null ? null : state.decision().group().label()),
				grade == null ? null : new Dto.SituationGradeView(grade.outcome().name(), grade.points(), grade.max(),
						grade.lines().stream().map(l -> new Dto.GradeLineView(l.text(), l.points())).toList()),
				situation != null && !situation.correct() ? TemplateFiller.fill(profile.explanation(), view) : null,
				setup.scam() && state.opened() ? replay(state) : List.of());
	}

	private OptimalPathView optimalPath(ConversationSetup setup, FactView view) {
		if (!setup.definition().scored()) {
			return null;
		}
		OptimalPath.Result result = OptimalPath.compute(scenario(), setup, modes.rules(), world.home());
		return new OptimalPathView(result.verification() == null ? null : TemplateFiller.fill(result.verification(), view),
				result.minutes(), result.decision() == null ? null : TemplateFiller.fill(result.decision(), view));
	}

	private ScoreEventView scoreEvent(GameSession session, ScoreEvent event) {
		String sender = session.setup().conversations().containsKey(event.conversation())
				? session.setup().definition(event.conversation()).sender() : event.conversation();
		String label = event.type().label();
		if (event.type() == ScoreType.SIGN_SPOTTED && signs.containsKey(event.detail())) {
			label += ": " + signs.get(event.detail()).name();
		}
		return new ScoreEventView(event.type().name(), label, event.points(), sender,
				GameClock.format(event.minute()));
	}

	private static RoleProfile activeProfile(GameSession session, Conversation conversation) {
		return session.setup().conversation(conversation.code()).profile();
	}

	/** Tìm hành động theo mã trong bản đang chạy; null nếu không có. */
	static Action findAction(RoleProfile profile, String code) {
		return profile.actions().stream().filter(a -> a.code().equals(code)).findFirst().orElse(null);
	}

	/**
	 * Hoạt động khi tua giờ: hoạt động có giờ bắt đầu muộn nhất mà không quá bây giờ (và còn trước mốc tua tới). Người
	 * chơi không đứng ở nơi của hoạt động đó thì là việc đứng chờ ở chỗ đang đứng (cho_doi), để chữ luôn khớp cảnh.
	 */
	private Dto.LapseSceneView lapseScene(String place, int now, int next) {
		List<vn.dungdebilua.scenario.LapseScene> scenes = scenario().lapseScenes();
		if (scenes == null || next <= now) {
			return null;
		}
		vn.dungdebilua.scenario.LapseScene best = null;
		int bestFrom = -1;
		for (var scene : scenes) {
			int from = GameClock.toMinutes(scene.from());
			if (from <= now && from < next && from > bestFrom) {
				best = scene;
				bestFrom = from;
			}
		}
		if (best != null && place != null && !place.equals(best.place())) {
			List<vn.dungdebilua.scenario.LapseScene> waiting = scenario().waitingScenes();
			best = waiting == null ? null : waiting.stream().filter(s -> place.equals(s.place())).findFirst().orElse(null);
		}
		return best == null ? null
				: new Dto.LapseSceneView(best.code(), best.label(), best.icon(), best.place(), best.pose(), best.props(),
						best.withRoommate(), best.art(), best.narration(), best.interrupt());
	}
}
