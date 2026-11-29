package vn.dungdebilua.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import vn.dungdebilua.game.GameClock;
import vn.dungdebilua.game.TemplateFiller;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.DayScenario.Consequence;
import vn.dungdebilua.scenario.DayScenario.Plan;
import vn.dungdebilua.scenario.DayScenario.Trigger;
import vn.dungdebilua.scenario.Decision;
import vn.dungdebilua.scoring.DayScorer;
import vn.dungdebilua.session.GameSession;
import vn.dungdebilua.session.GameSession.Author;
import vn.dungdebilua.session.GameSession.ConsequenceFlag;
import vn.dungdebilua.session.GameSession.ConversationState;

/**
 * Hậu quả có cốt truyện (khai ở hau_qua trong file nhân vật). Mỗi hậu quả chỉ xảy ra SAU hành động gây ra nó: kẻ lừa đã
 * lấy được tiền hoặc mã (cờ BI_LUA, ghi ở GameService), số dư không còn đủ khoản bắt buộc (cờ ghi ở đây), hay người
 * thật đã bị lỡ hẹn. Trước đó không có gì khác nhau giữa người thật và kẻ lừa. Không chấm điểm.
 */
final class Consequences {

	private Consequences() {
	}

	/** Ghi cờ thiếu khoản bắt buộc ngay khi thấy: chưa trả, và số dư cộng tiền còn sắp nhận không đủ. */
	static void detect(DayTimeline timeline, GameSession session, DayScenario scenario) {
		if (session.firstFlag(Trigger.THIEU_KHOAN_BAT_BUOC) != null || session.rentPaid()) {
			return;
		}
		long missing = shortage(timeline, session, scenario);
		if (missing > 0) {
			session.flag(Trigger.THIEU_KHOAN_BAT_BUOC, mainConversation(scenario), missing, session.minute());
		}
	}

	/** Gửi tin của các hậu quả đã tới giờ. */
	static void fire(DayTimeline timeline, GameSession session, DayScenario scenario) {
		for (Consequence consequence : list(scenario)) {
			Integer at = dueAt(timeline, session, scenario, consequence);
			if (at != null && at <= session.minute()) {
				deliver(timeline, session, scenario, consequence, at);
			}
		}
	}

	/** Giờ của hậu quả kế tiếp (sau lúc này); null nếu không còn. Chỉ có sau khi đã có hành động gây ra nó. */
	static Integer next(DayTimeline timeline, GameSession session, DayScenario scenario) {
		Integer next = null;
		for (Consequence consequence : list(scenario)) {
			Integer at = dueAt(timeline, session, scenario, consequence);
			if (at != null && at > session.minute() && (next == null || at < next)) {
				next = at;
			}
		}
		return next;
	}

	/** Hậu quả lẽ ra sẽ xảy ra nhưng ngày đã hết trước giờ đó (cho biên bản). */
	static List<Consequence> pending(DayTimeline timeline, GameSession session, DayScenario scenario) {
		List<Consequence> result = new ArrayList<>();
		for (Consequence consequence : list(scenario)) {
			if (dueAt(timeline, session, scenario, consequence) != null) {
				result.add(consequence);
			}
		}
		return result;
	}

	/**
	 * Giờ hậu quả này sẽ xảy ra theo những gì đã có; null nếu đã xảy ra, chưa có gì gây ra nó, hoặc điều kiện không còn
	 * (kế hoạch đã qua giờ, vẫn đủ tiền đi).
	 */
	static Integer dueAt(DayTimeline timeline, GameSession session, DayScenario scenario, Consequence consequence) {
		if (session.consequenceAt(consequence.code()) != null) {
			return null;
		}
		Integer at = switch (consequence.trigger()) {
			case BI_LUA, THIEU_KHOAN_BAT_BUOC -> {
				ConsequenceFlag flag = session.firstFlag(consequence.trigger());
				yield flag == null ? null : flag.minute() + consequence.delay();
			}
			case BO_LO_NGUOI_THAT -> missedRealAt(session, scenario, consequence);
		};
		if (at == null) {
			return null;
		}
		if (consequence.plan() != null) {
			Plan plan = plan(session, scenario, consequence.plan());
			// Không có kế hoạch hôm nay, hẹn đã qua giờ, hoặc vẫn còn đủ tiền đi: không hủy gì cả.
			if (plan == null || at >= GameClock.toMinutes(plan.time()) || spare(timeline, session, scenario) >= plan.cost()) {
				return null;
			}
		}
		return at;
	}

	/** Người thật ở vị trí cuoc_lien_quan đã qua hạn mà chưa nhận hàng (hoặc bị từ chối, chặn, bỏ lửng). */
	private static Integer missedRealAt(GameSession session, DayScenario scenario, Consequence consequence) {
		String code = scenario.codeAt(consequence.related());
		if (code == null || !session.schedule().includes(code) || session.setup().conversation(code).scam()) {
			return null;
		}
		ConversationState state = session.conversation(code);
		Integer deadline = session.schedule().deadline(code);
		if (!state.opened() || deadline == null || !state.deadlinePassed()) {
			return null;
		}
		DayScenario.Person person = scenario.people() == null ? null
				: scenario.people().stream().filter(p -> code.equals(p.conversation())).findFirst().orElse(null);
		boolean handled = person != null ? DayScorer.received(session, person)
				: state.decision() != null && state.decision().group() == Decision.COMPLY;
		return handled ? null : deadline + consequence.delay();
	}

	private static void deliver(DayTimeline timeline, GameSession session, DayScenario scenario, Consequence consequence,
			int at) {
		String own = consequence.definition().code();
		String base = consequence.basedOn();
		boolean append = consequence.append() && base != null && session.schedule().includes(base)
				&& session.setup().definition(base).alwaysReal() && session.conversation(base).opened();
		String thread = append ? base : own;
		ConversationState state = session.conversation(thread);
		Map<String, String> values = values(timeline, session, scenario, consequence);
		session.markConsequence(consequence.code(), thread, at);
		if (append) {
			String note = consequence.definition().roleNote();
			state.reopen(note == null ? null : fill(note, values, session, thread));
		}
		else {
			state.markOpened();
		}
		int from = state.messages().size();
		if (consequence.systemLine() != null) {
			state.addMessage(Author.SYSTEM, fill(consequence.systemLine(), values, session, thread), at, null);
		}
		for (String text : consequence.messages() == null ? List.<String>of() : consequence.messages()) {
			state.addMessage(Author.SENDER, fill(text, values, session, thread), at, null);
		}
		if (consequence.plan() != null) {
			session.cancelPlan(consequence.plan());
		}
		timeline.holdWhileTyping(session, session.setup().definition(thread), from);
	}

	/** Chữ của hậu quả (bien_ban, chua_kip) đã điền số liệu của ván. */
	static String text(DayTimeline timeline, GameSession session, DayScenario scenario, Consequence consequence,
			String template) {
		if (template == null) {
			return null;
		}
		return fill(template, values(timeline, session, scenario, consequence), session,
				consequence.definition().code());
	}

	private static String fill(String template, Map<String, String> values, GameSession session, String thread) {
		String text = template;
		for (var entry : values.entrySet()) {
			text = text.replace("{{" + entry.getKey() + "}}", entry.getValue());
		}
		return TemplateFiller.fill(text, session.setup().toolView(thread));
	}

	private static Map<String, String> values(DayTimeline timeline, GameSession session, DayScenario scenario,
			Consequence consequence) {
		var context = scenario.context();
		ConsequenceFlag cause = session.firstFlag(Trigger.BI_LUA);
		ConsequenceFlag shortage = session.firstFlag(Trigger.THIEU_KHOAN_BAT_BUOC);
		long lost = session.scoreboard().moneyLost();
		Plan plan = consequence.plan() == null ? null : plan(session, scenario, consequence.plan());
		String causedBy = cause != null ? session.setup().definition(cause.conversation()).sender()
				: consequence.related() != null && scenario.codeAt(consequence.related()) != null
						? session.setup().definition(scenario.codeAt(consequence.related())).sender() : "";
		return Map.of("KHOAN", context.obligationLower(), "SO_TIEN", GameService.money(context.rent()),
				"CON_THIEU", GameService.money(shortage != null ? shortage.amount()
						: Math.max(0, shortage(timeline, session, scenario))),
				"TIEN_MAT", GameService.money(lost), "NGUOI_NHAN", context.obligationRecipient(),
				"HAN", GameClock.format(session.schedule().rentDeadline()),
				"KE_HOACH", plan == null ? "" : lower(plan.text()), "GIO_HEN", plan == null ? "" : plan.time(),
				"CHI_PHI", plan == null ? "" : GameService.money(plan.cost()), "NGUOI_GAY_RA", causedBy);
	}

	private static String lower(String text) {
		return text.isEmpty() ? text : text.substring(0, 1).toLowerCase(java.util.Locale.ROOT) + text.substring(1);
	}

	/** Số tiền khoản bắt buộc còn thiếu nếu trả ngay bây giờ (đã tính tiền còn sắp nhận); 0 nếu đủ hoặc đã trả. */
	static long shortage(DayTimeline timeline, GameSession session, DayScenario scenario) {
		if (session.rentPaid()) {
			return 0;
		}
		return Math.max(0, scenario.context().rent() - session.balance() - timeline.pendingIncome(session));
	}

	/** Tiền còn tiêu được sau khi chừa khoản bắt buộc chưa trả. */
	private static long spare(DayTimeline timeline, GameSession session, DayScenario scenario) {
		return session.balance() + timeline.pendingIncome(session) - (session.rentPaid() ? 0 : scenario.context().rent());
	}

	static Plan plan(GameSession session, DayScenario scenario, String code) {
		int day = session.plan() == null ? 1 : session.plan().number();
		return scenario.plansOn(day).stream().filter(p -> p.code().equals(code)).findFirst().orElse(null);
	}

	private static String mainConversation(DayScenario scenario) {
		var obligation = scenario.context().obligation();
		return obligation == null ? "CO_SAU" : obligation.conversation();
	}

	private static List<Consequence> list(DayScenario scenario) {
		return scenario.consequences() == null ? List.of() : scenario.consequences();
	}
}
