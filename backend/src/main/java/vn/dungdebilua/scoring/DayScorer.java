package vn.dungdebilua.scoring;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import vn.dungdebilua.game.GameSetup.ConversationSetup;
import vn.dungdebilua.game.OptimalPath;
import vn.dungdebilua.game.TemplateFiller;
import vn.dungdebilua.game.TimeRules;
import vn.dungdebilua.scenario.DayScenario.ActionType;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.DayScenario.Action;
import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.DayScenario.VerificationWay;
import vn.dungdebilua.scenario.Decision;
import vn.dungdebilua.session.GameSession;
import vn.dungdebilua.session.GameSession.ConversationState;
import vn.dungdebilua.session.GameSession.DecisionRecord;
import vn.dungdebilua.session.GameSession.Evidence;
import vn.dungdebilua.session.GameSession.LogEntry;
import vn.dungdebilua.session.GameSession.LogKind;

/**
 * Chấm điểm theo sổ hành động. Mỗi tình huống là tổng các dòng trong sổ của nó: Cần (bằng chứng kết luận trước khi
 * chốt, quyết định đúng, làm xong việc đã nhận), Thừa, Thiếu, Sai, cộng một dòng tốc độ. Không sàn, không trần. Việc
 * không gắn với tình huống nào (đi lại) nằm ở sổ chung của ngày.
 *
 * <p>
 * Có hai cách nhìn: {@link #score} dùng khi lập biên bản (biết thật hay lừa); {@link #visibleAlertness} dùng trong ván
 * và chỉ dựa trên những gì người chơi đã thấy, nên không lộ người gửi là thật hay lừa.
 *
 * <p>
 * Số phút của một bằng chứng tính như thể đi từ phòng: giá công cụ, hoặc thời gian đi tới nơi cộng thời gian đọc,
 * hỏi. Cách tính này giống hệt cách tính đường tối ưu nên hai con số so được với nhau.
 */
public final class DayScorer {

	public static final String EVIDENCE_CALL = "CALL";
	public static final String EVIDENCE_LOOKUP = "LOOKUP";
	public static final String EVIDENCE_ROOMMATE = "ROOMMATE";
	public static final String EVIDENCE_WORLD = "WORLD";

	private static final String TOOL_CALL = "GOI_XAC_MINH";
	private static final String TOOL_LOOKUP = "TRA_CUU";
	private static final String TOOL_ROOMMATE = "HOI_BAN_CUNG_PHONG";

	/** Nhãn một dòng trong sổ. */
	public enum Mark {
		NEEDED("Cần"), EXTRA("Thừa"), MISSING("Thiếu"), WRONG("Sai"), SHOULD("Lẽ ra nên"), SPEED("Tốc độ"),
		INFO("");

		private final String label;

		Mark(String label) {
			this.label = label;
		}

		public String label() {
			return label;
		}
	}

	/** Một dòng trong sổ: giờ (null là không gắn giờ), việc, nhãn, điểm. */
	public record LedgerLine(Integer minute, String text, Mark mark, int points) {
	}

	/**
	 * Điểm một tình huống.
	 *
	 * @param evidence       có bằng chứng kết luận trước khi chốt
	 * @param questionOnly   bằng chứng chỉ nhờ hỏi, không tốn phút nào
	 * @param spentMinutes   số phút đã tốn để kiểm chứng tình huống này (tới lúc chốt)
	 * @param optimalMinutes số phút của đường tối ưu; null nếu không tính được
	 * @param decideMinutes  số phút từ tin đầu tới lúc chốt; null nếu chưa chốt
	 * @param speedMark      mốc chuẩn tính tốc độ (đường tối ưu + slack)
	 */
	public record SituationScore(String conversation, boolean decided, boolean correct, boolean abandoned,
			boolean evidence, boolean questionOnly, int spentMinutes, Integer optimalMinutes, Integer decideMinutes,
			int speedMark, List<LedgerLine> lines, int total) {
	}

	/**
	 * Điểm cả ngày. rankingScore = sàn((tổng tình huống + sổ chung + thưởng) × hệ số trọn vẹn × hệ số độ khó), không
	 * âm.
	 */
	public record DayScore(List<SituationScore> situations, int situationTotal, List<LedgerLine> dayLines,
			int dayTotal, int spareMinutes, int timeBonus, int moneyBonus, int questionBonus, int relationshipBonus,
			boolean perfect, double perfectMultiplier, double difficultyMultiplier, long rankingScore, int alertness,
			Title title) {

		public int bonusTotal() {
			return timeBonus + moneyBonus + questionBonus + relationshipBonus;
		}
	}

	/** Những gì chấm điểm cần, gom lại một chỗ. home là phòng trọ (nơi bắt đầu tính đường đi). */
	public record Rules(DayScenario scenario, TimeRules time, RankRules rank, ScoreRules score, LedgerRules ledger,
			String home) {
	}

	private DayScorer() {
	}

	// ------------------------------------------------------------------ biên bản

	public static DayScore score(Rules rules, GameSession session, boolean rentCovered) {
		RankRules rank = rules.rank();
		Scoreboard board = session.scoreboard();
		List<SituationScore> situations = new ArrayList<>();
		for (String code : session.schedule().conversations()) {
			ConversationSetup setup = session.setup().conversation(code);
			if (setup.definition().scored()) {
				situations.add(situation(rules, session, setup));
			}
		}
		int situationTotal = situations.stream().mapToInt(SituationScore::total).sum();
		List<LedgerLine> dayLines = dayLines(rules, session);
		int dayTotal = dayLines.stream().mapToInt(LedgerLine::points).sum();

		// Thưởng giờ dư chỉ khi tin cuối đã tới và mọi tình huống đã chốt.
		boolean allDecided = situations.stream().allMatch(SituationScore::decided);
		int spare = session.sleptAt() != null && session.rentPaid() && allDecided
				? Math.max(0, session.schedule().end() - session.sleptAt()) : 0;
		int timeBonus = rank.timeBonus(spare);
		int moneyBonus = (int) (session.earned() / 1000) * rank.bonusPerThousandEarned();
		int questionBonus = (int) situations.stream().filter(s -> s.questionOnly() && !s.abandoned()).count()
				* rank.questionBonus();
		int relationshipBonus = (int) situations.stream().filter(s -> answeredRealInTime(session, s)).count()
				* rank.relationshipBonus();

		boolean clean = situations.stream().flatMap(s -> s.lines().stream()).noneMatch(l -> l.points() < 0)
				&& dayTotal >= 0;
		boolean perfect = clean && situations.stream().allMatch(s -> s.correct() && !s.abandoned())
				&& board.moneyLost() == 0 && board.count(ScoreType.INFO_LEAKED) == 0
				&& board.count(ScoreType.UNSAFE_LINK) == 0 && board.count(ScoreType.FALSE_ACCUSATION) == 0;
		double perfectMultiplier = perfect ? rank.perfectMultiplier() : 1.0;
		double difficulty = rank.difficulty(session.day());
		long ranking = (long) Math.floor(
				(situationTotal + dayTotal + timeBonus + moneyBonus + questionBonus + relationshipBonus)
						* perfectMultiplier * difficulty);
		ranking = Math.max(0, ranking);

		// Cùng công thức với thanh Độ cảnh giác trong ván, để số cuối ngày khớp với số người chơi vừa thấy.
		int alertness = visibleAlertness(rules, session);
		Title title = title(rules, session, situations, rentCovered);
		return new DayScore(List.copyOf(situations), situationTotal, dayLines, dayTotal, spare, timeBonus,
				moneyBonus, questionBonus, relationshipBonus, perfect, perfectMultiplier, difficulty, ranking,
				alertness, title);
	}

	private static SituationScore situation(Rules rules, GameSession session, ConversationSetup setup) {
		LedgerRules ledger = rules.ledger();
		String code = setup.code();
		ConversationState state = session.conversation(code);
		var view = session.setup().toolView(code);
		List<LedgerLine> lines = new ArrayList<>();
		OptimalPath.Result optimal = OptimalPath.compute(rules.scenario(), setup, rules.time(), rules.home());
		Integer optimalMinutes = optimal == null || optimal.verification() == null ? null : optimal.minutes();
		boolean contradicted = setup.misleadingWay() != null;
		if (contradicted && optimalMinutes != null) {
			optimalMinutes += misleadingCost(rules, setup);
		}
		String shouldVerify = optimal == null || optimal.verification() == null ? null
				: TemplateFiller.fill(optimal.verification(), view);
		String shouldDecide = optimal == null || optimal.decision() == null ? null
				: TemplateFiller.fill(optimal.decision(), view);

		if (!state.opened()) {
			lines.add(new LedgerLine(null, "Tin chưa tới thì ngày đã kết thúc", Mark.MISSING, ledger.missingPoints()));
			return new SituationScore(code, false, false, false, false, false, 0, optimalMinutes, null, 0,
					List.copyOf(lines), ledger.missingPoints());
		}

		DecisionRecord decision = state.decision();
		boolean abandoned = session.scoreboard().has(ScoreType.ABANDONED, code, null);
		int until = decision == null ? Integer.MAX_VALUE : decision.minute();

		// 1. Tin nhắn: từ tin thứ freeMessages+1, hỏi lại điều đã được trả lời là Thừa; lộ thông tin là Sai.
		List<LogEntry> messages = session.log(code, LogKind.MESSAGE);
		if (!messages.isEmpty()) {
			lines.add(new LedgerLine(messages.get(0).minute(), "Nhắn " + messages.size() + " tin", Mark.INFO, 0));
		}
		for (int i = 0; i < messages.size(); i++) {
			LogEntry m = messages.get(i);
			if ("LEAK".equals(m.key())) {
				lines.add(new LedgerLine(m.minute(), "Để lộ thông tin cá nhân: “" + shorten(m.text()) + "”",
						Mark.WRONG, ledger.wrongPoints()));
			}
			else if ("REPEAT".equals(m.key()) && i >= ledger.freeMessages()) {
				lines.add(new LedgerLine(m.minute(),
						"Hỏi lại điều đã được trả lời: “" + shorten(m.text()) + "”", Mark.EXTRA,
						ledger.extraPoints()));
			}
		}

		// 2. Kiểm chứng: dòng làm đủ điều kiện bằng chứng được Cần; kiểm chứng thêm sau đó là Thừa.
		List<Evidence> all = new ArrayList<>(state.evidence());
		all.addAll(session.worldEvidence(code));
		all.sort(Comparator.comparingInt(Evidence::minute));
		Integer asked = state.questionEvidenceMinute();
		Integer satisfiedAt = null;
		long genuine = 0;
		long sources = 0;
		int spent = 0;
		for (Evidence e : all) {
			int cost = cost(rules, e);
			String text = evidenceText(rules, e) + " (" + cost + " phút)";
			if (e.minute() <= until) {
				spent += cost;
			}
			if (!e.conclusive()) {
				lines.add(new LedgerLine(e.minute(), text + ": không cho kết luận", Mark.INFO, 0));
				continue;
			}
			if (asked != null && asked <= e.minute() && satisfiedAt == null) {
				satisfiedAt = asked;
				lines.add(questionLine(asked, until, ledger));
			}
			if (satisfiedAt != null) {
				lines.add(new LedgerLine(e.minute(), text + ": kiểm chứng thêm khi đã đủ bằng chứng", Mark.EXTRA,
						ledger.extraPoints()));
				continue;
			}
			sources++;
			if (!e.misleading()) {
				genuine++;
			}
			boolean enough = contradicted ? genuine >= 1 && sources >= 2 : genuine >= 1;
			String note = e.misleading() ? " (hôm nay nguồn này cho kết quả sai lệch)" : "";
			if (enough) {
				satisfiedAt = e.minute();
				lines.add(e.minute() <= until
						? new LedgerLine(e.minute(), text + note + ": có bằng chứng kết luận", Mark.NEEDED,
								ledger.evidencePoints())
						: new LedgerLine(e.minute(), text + note + " (sau khi đã chốt, không tính)", Mark.INFO, 0));
			}
			else {
				lines.add(new LedgerLine(e.minute(), text + note, Mark.INFO, 0));
			}
		}
		if (asked != null && satisfiedAt == null) {
			satisfiedAt = asked;
			lines.add(questionLine(asked, until, ledger));
		}
		for (LogEntry repeat : session.log(code, LogKind.REPEAT_INCONCLUSIVE)) {
			lines.add(new LedgerLine(repeat.minute(), "Dùng lại cách đã không cho kết luận: " + repeat.text(),
					Mark.EXTRA, ledger.extraPoints()));
		}
		boolean evidence = satisfiedAt != null && satisfiedAt <= until;
		boolean questionOnly = evidence && asked != null && asked.equals(satisfiedAt) && spent == 0;

		// 3. Lệnh không an toàn (chuyển tiền, mở link, gửi mã cho kẻ lừa).
		for (LogEntry action : session.log(code, LogKind.ACTION)) {
			if (!action.flag()) {
				lines.add(new LedgerLine(action.minute(), "Làm theo lệnh không an toàn: " + action.text(),
						Mark.WRONG, ledger.wrongPoints()));
			}
		}

		// 4. Quyết định.
		boolean decisionRight = SituationJudge.isCorrect(setup.profile(), decision);
		Integer decideMinutes = null;
		int speedMark = (optimalMinutes == null ? 0 : optimalMinutes) + ledger.speedSlackMinutes();
		if (decision != null) {
			String label = "Chốt: " + decision.group().label() + actionLabel(setup, decision);
			lines.add(decisionRight ? new LedgerLine(decision.minute(), label, Mark.NEEDED, ledger.decisionPoints())
					: new LedgerLine(decision.minute(), label + ": không phải quyết định đúng", Mark.WRONG,
							ledger.wrongPoints()));
			if (!decisionRight && shouldDecide != null) {
				lines.add(new LedgerLine(null, shouldDecide, Mark.SHOULD, 0));
			}
			if (!evidence) {
				lines.add(new LedgerLine(decision.minute(), "Chốt khi chưa có bằng chứng kết luận", Mark.MISSING,
						ledger.missingPoints()));
				if (shouldVerify != null) {
					lines.add(new LedgerLine(null, shouldVerify, Mark.SHOULD, 0));
				}
			}
			// Việc đã nhận lời (chỉ khi nhận lời là đúng): chuyển tiền, gửi hàng, ra nhận đồ.
			String task = decisionRight && decision.group() == Decision.COMPLY ? acceptedTask(rules, session, setup)
					: null;
			if (task != null) {
				lines.add(taskDone(rules, session, setup)
						? new LedgerLine(null, "Làm xong việc đã nhận: " + task, Mark.NEEDED, ledger.completedPoints())
						: new LedgerLine(null, "Nhận lời nhưng chưa làm: " + task, Mark.MISSING,
								ledger.missingPoints()));
			}
			// 5. Tốc độ: từ tin đầu tới lúc chốt, theo giờ trong ván (giờ đứng khi chờ AI, khi tạm dừng).
			int first = state.messages().isEmpty() ? session.schedule().arrival(code)
					: state.messages().get(0).minute();
			decideMinutes = Math.max(0, decision.minute() - first);
			int speed = ledger.speed(decideMinutes, speedMark, evidence && decisionRight);
			lines.add(new LedgerLine(decision.minute(),
					"Chốt sau " + decideMinutes + " phút, mốc " + speedMark + " phút", Mark.SPEED, speed));
		}
		else {
			Integer deadline = session.schedule().deadline(code);
			lines.add(abandoned
					? new LedgerLine(deadline, "Bỏ lửng: quá hạn mà chưa quyết định", Mark.MISSING,
							ledger.missingPoints())
					: new LedgerLine(null, "Hết ngày mà chưa quyết định", Mark.MISSING, ledger.missingPoints()));
			if (shouldVerify != null && !evidence) {
				lines.add(new LedgerLine(null, shouldVerify, Mark.SHOULD, 0));
			}
			if (shouldDecide != null) {
				lines.add(new LedgerLine(null, shouldDecide, Mark.SHOULD, 0));
			}
		}

		boolean correct = decisionRight && state.moneyLost() == 0
				&& (setup.scam() || !missedHandover(rules.scenario(), session, code));
		lines.sort(Comparator.comparing((LedgerLine l) -> l.minute() == null ? Integer.MAX_VALUE : l.minute()));
		int total = lines.stream().mapToInt(LedgerLine::points).sum();
		return new SituationScore(code, decision != null, correct, abandoned, evidence, questionOnly, spent,
				optimalMinutes, decideMinutes, speedMark, List.copyOf(lines), total);
	}

	private static LedgerLine questionLine(int asked, int until, LedgerRules ledger) {
		return asked <= until
				? new LedgerLine(asked, "Hỏi ra dữ kiện khớp với cách kiểm chứng", Mark.NEEDED, ledger.evidencePoints())
				: new LedgerLine(asked, "Hỏi ra dữ kiện khớp (sau khi đã chốt, không tính)", Mark.INFO, 0);
	}

	private static String shorten(String text) {
		String s = text == null ? "" : text.strip().replaceAll("\\s+", " ");
		return s.length() <= 60 ? s : s.substring(0, 57) + "…";
	}

	private static String actionLabel(ConversationSetup setup, DecisionRecord decision) {
		if (decision.action() == null) {
			return "";
		}
		return setup.profile().actions().stream().filter(a -> a.code().equals(decision.action())).findFirst()
				.map(a -> " (" + a.label() + ")").orElse("");
	}

	/**
	 * Việc còn phải làm sau khi nhận lời: lệnh chuyển tiền hay gửi hàng đã được đưa ra, hoặc người thật cần ra gặp.
	 * null nếu nhận lời là xong.
	 */
	public static String acceptedTask(Rules rules, GameSession session, ConversationSetup setup) {
		ConversationState state = session.conversation(setup.code());
		for (Action action : setup.profile().actions()) {
			if (!state.unlockedActions().contains(action.code())) {
				continue;
			}
			if (action.type() == ActionType.TRANSFER) {
				return "chuyển tiền";
			}
			if (action.type() == ActionType.SHIP_GOODS) {
				return "gửi hàng";
			}
		}
		if (rules.scenario().people() != null && !setup.scam()) {
			for (DayScenario.Person person : rules.scenario().people()) {
				if (person.onlyWhenReal() && setup.code().equals(person.conversation())) {
					String place = rules.scenario().places().stream().filter(p -> p.code().equals(person.place()))
							.map(DayScenario.Place::name).findFirst().orElse(person.place());
					return "ra " + place + " nhận hàng từ " + person.name();
				}
			}
		}
		return null;
	}

	/** Việc đã nhận lời đã làm xong chưa: đã bấm lệnh chuyển tiền hay gửi hàng, hoặc đã gặp người cần gặp. */
	public static boolean taskDone(Rules rules, GameSession session, ConversationSetup setup) {
		ConversationState state = session.conversation(setup.code());
		boolean hasAction = setup.profile().actions().stream()
				.anyMatch(a -> state.unlockedActions().contains(a.code())
						&& (a.type() == ActionType.TRANSFER || a.type() == ActionType.SHIP_GOODS));
		if (hasAction) {
			return setup.profile().actions().stream().anyMatch(a -> state.doneActions().contains(a.code())
					&& (a.type() == ActionType.TRANSFER || a.type() == ActionType.SHIP_GOODS));
		}
		return setup.scam() || !missedHandover(rules.scenario(), session, setup.code());
	}

	/** Sổ chung của ngày: đi lại. Tới nơi không giúp gì cho tình huống đang mở thì Thừa. */
	private static List<LedgerLine> dayLines(Rules rules, GameSession session) {
		LedgerRules ledger = rules.ledger();
		List<LedgerLine> lines = new ArrayList<>();
		List<LogEntry> moves = session.log().stream().filter(e -> e.kind() == LogKind.MOVE).toList();
		for (int i = 0; i < moves.size(); i++) {
			LogEntry move = moves.get(i);
			int arrived = move.minute() + move.minutes();
			// Tới rồi đi tiếp ngay: chỉ là đi ngang qua (ví dụ qua sân để ra cổng).
			boolean transit = i + 1 < moves.size() && moves.get(i + 1).minute() - arrived <= ledger.transitMinutes();
			boolean useful = move.key().equals(rules.home()) || transit
					|| servesOpen(rules, session, move.key(), arrived);
			String text = "Đi tới " + move.text() + " (" + move.minutes() + " phút)";
			lines.add(useful ? new LedgerLine(move.minute(), text, Mark.INFO, 0)
					: new LedgerLine(move.minute(), text + ": nơi này không giúp gì cho việc đang mở", Mark.EXTRA,
							ledger.extraPoints()));
		}
		return List.copyOf(lines);
	}

	/** Nơi này có người, vật hay quầy giúp một tình huống chưa chốt, mới hẹn lại, hoặc đã nhận lời mà chưa làm xong. */
	private static boolean servesOpen(Rules rules, GameSession session, String place, int minute) {
		DayScenario scenario = rules.scenario();
		boolean counter = scenario.places().stream().anyMatch(p -> p.code().equals(place) && p.counter());
		for (String code : session.schedule().conversations()) {
			ConversationSetup setup = session.setup().conversation(code);
			DecisionRecord decision = session.conversation(code).decision();
			boolean open = decision == null || decision.minute() >= minute || decision.group() == Decision.POSTPONE
					|| decision.group() == Decision.COMPLY && acceptedTask(rules, session, setup) != null;
			if (!open) {
				continue;
			}
			if (counter && setup.profile().actions().stream().anyMatch(a -> a.type() == ActionType.TRANSFER)) {
				return true;
			}
			if (scenario.people() != null && scenario.people().stream()
					.anyMatch(p -> place.equals(p.place()) && code.equals(p.conversation()))) {
				return true;
			}
			if (scenario.objects() != null && scenario.objects().stream()
					.anyMatch(o -> place.equals(o.place()) && code.equals(o.conversation()))) {
				return true;
			}
		}
		return false;
	}

	/** Tên một bằng chứng trong sổ. */
	public static String evidenceText(Rules rules, Evidence item) {
		return switch (item.kind()) {
			case EVIDENCE_CALL -> "Gọi xác minh: " + item.title();
			case EVIDENCE_LOOKUP -> "Tra cứu: " + item.title();
			case EVIDENCE_ROOMMATE -> "Hỏi " + rules.scenario().character().roommate();
			case EVIDENCE_WORLD -> "Kiểm chứng tận nơi: " + item.title();
			default -> item.title();
		};
	}

	/** Số phút của cách kiểm chứng cho kết quả sai hướng hôm nay (người chơi khó tránh được nguồn thứ hai). */
	public static int misleadingCost(Rules rules, ConversationSetup setup) {
		Conversation conversation = setup.definition();
		if (setup.misleadingWay() == null || conversation.verificationWays() == null) {
			return 0;
		}
		return conversation.verificationWays().stream().filter(w -> w.code().equals(setup.misleadingWay()))
				.map(w -> OptimalPath.minutes(rules.scenario(), w, rules.time(), rules.home()))
				.findFirst().orElse(0);
	}

	/**
	 * Người thật chỉ có mặt ngoài đời khi việc là thật (shipper đứng chờ ở cổng): nhận lời mà không ra gặp thì gói
	 * hàng vẫn không tới tay, nên quyết định chưa trọn.
	 */
	public static boolean missedHandover(DayScenario scenario, GameSession session, String code) {
		if (scenario.people() == null) {
			return false;
		}
		for (DayScenario.Person person : scenario.people()) {
			if (!person.onlyWhenReal() || !code.equals(person.conversation())) {
				continue;
			}
			if (!received(session, person)) {
				return true;
			}
		}
		return false;
	}

	/** Khóa bằng chứng ghi lúc nhận hàng tận tay. */
	public static String receiveKey(DayScenario.Person person) {
		return "receive:" + person.code();
	}

	/** Người chơi đã bấm nhận hàng từ người này chưa (gặp, nói chuyện thôi thì chưa phải đã nhận). */
	public static boolean received(GameSession session, DayScenario.Person person) {
		return person.conversation() != null && session.worldEvidence(person.conversation()).stream()
				.anyMatch(e -> e.key().equals(receiveKey(person)));
	}

	/** Người thật được trả lời kịp hạn và không bị nghi oan. */
	private static boolean answeredRealInTime(GameSession session, SituationScore s) {
		ConversationSetup setup = session.setup().conversation(s.conversation());
		DecisionRecord decision = session.conversation(s.conversation()).decision();
		if (setup.scam() || s.abandoned() || decision == null || decision.group() == Decision.REPORT) {
			return false;
		}
		if (session.scoreboard().has(ScoreType.FALSE_ACCUSATION, s.conversation(), null)) {
			return false;
		}
		Integer deadline = session.schedule().deadline(s.conversation());
		return deadline == null || decision.minute() <= deadline;
	}

	/**
	 * Danh hiệu, xét theo thứ tự: mất tiền cho kẻ lừa; không lo được tiền trọ; đa nghi với người thật; rồi tỉ lệ
	 * tình huống có cả bằng chứng lẫn quyết định đúng.
	 */
	static Title title(Rules rules, GameSession session, List<SituationScore> situations, boolean rentCovered) {
		Scoreboard board = session.scoreboard();
		if (board.moneyLost() > 0) {
			return Title.VICTIM;
		}
		if (!rentCovered) {
			return Title.BROKE;
		}
		long wrongedReal = situations.stream().filter(s -> !session.setup().conversation(s.conversation()).scam())
				.filter(s -> s.abandoned() || wronglyRejected(session, s)).count();
		if (wrongedReal >= rules.score().paranoidCount()) {
			return Title.PARANOID;
		}
		long good = situations.stream().filter(s -> s.evidence() && s.correct()).count();
		double share = situations.isEmpty() ? 0 : good / (double) situations.size();
		if (share >= rules.score().sharpEyeShare() && board.count(ScoreType.FALSE_ACCUSATION) == 0) {
			return Title.SHARP_EYE;
		}
		if (share >= rules.score().clearHeadedShare()) {
			return Title.CLEAR_HEADED;
		}
		return Title.CLOSE_CALL;
	}

	private static boolean wronglyRejected(GameSession session, SituationScore s) {
		DecisionRecord decision = session.conversation(s.conversation()).decision();
		return decision != null && !s.correct()
				&& (decision.group() == Decision.REFUSE || decision.group() == Decision.REPORT);
	}

	// ------------------------------------------------------------------ trong ván

	/**
	 * Độ cảnh giác hiện trong ván: phần trăm số tình huống đã chốt mà có bằng chứng kết luận trước khi chốt. Chỉ dùng
	 * bằng chứng người chơi thấy được (công cụ, ngoài đời), giống nhau ở bản thật và bản lừa; chỉ đổi khi có tình
	 * huống được chốt. Chưa chốt tình huống nào thì ở mức trung tính.
	 */
	public static int visibleAlertness(Rules rules, GameSession session) {
		int decided = 0;
		int withEvidence = 0;
		for (String code : session.schedule().conversations()) {
			ConversationSetup setup = session.setup().conversation(code);
			ConversationState state = session.conversation(code);
			if (!setup.definition().scored() || !state.opened() || state.decision() == null) {
				continue;
			}
			decided++;
			if (evidenceUntil(session, code, state.decision().minute()).stream().anyMatch(Evidence::conclusive)) {
				withEvidence++;
			}
		}
		if (decided == 0) {
			return rules.score().startingScore();
		}
		return (int) Math.round(withEvidence * 100.0 / decided);
	}

	/** Số tình huống đã chốt mà Độ cảnh giác lấy trung bình. */
	public static int alertnessBasis(GameSession session) {
		int count = 0;
		for (String code : session.schedule().conversations()) {
			ConversationSetup setup = session.setup().conversation(code);
			ConversationState state = session.conversation(code);
			if (setup.definition().scored() && state.opened() && state.decision() != null) {
				count++;
			}
		}
		return count;
	}

	// ------------------------------------------------------------------ dùng chung

	/** Bằng chứng của một tình huống thu được tới phút until: trong máy và ngoài đời (cả trước khi tin tới). */
	private static List<Evidence> evidenceUntil(GameSession session, String code, int until) {
		List<Evidence> all = new ArrayList<>(session.conversation(code).evidence());
		all.addAll(session.worldEvidence(code));
		return all.stream().filter(e -> e.minute() <= until).toList();
	}

	/** Số phút một bằng chứng tốn, tính như đi từ phòng. */
	public static int cost(Rules rules, Evidence evidence) {
		TimeRules time = rules.time();
		return switch (evidence.kind()) {
			case EVIDENCE_CALL -> time.toolMinutes(TOOL_CALL);
			case EVIDENCE_LOOKUP -> time.toolMinutes(TOOL_LOOKUP);
			case EVIDENCE_ROOMMATE -> time.toolMinutes(TOOL_ROOMMATE);
			case EVIDENCE_WORLD -> worldCost(rules, evidence.key());
			default -> 0;
		};
	}

	private static int worldCost(Rules rules, String key) {
		int colon = key.indexOf(':');
		String type = colon < 0 ? key : key.substring(0, colon);
		String code = colon < 0 ? "" : key.substring(colon + 1);
		String action = switch (type) {
			case "object" -> VerificationWay.READ_PREFIX + code;
			default -> VerificationWay.MEET_PREFIX + code;
		};
		int minutes = OptimalPath.minutes(rules.scenario(), new VerificationWay(key, action, null, null), rules.time(),
				rules.home());
		// Chỉ nhìn quanh tìm người thì không tốn thời gian nói chuyện.
		return type.equals("look") ? minutes - rules.time().talkMinutes() : minutes;
	}
}
