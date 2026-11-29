package vn.dungdebilua.scoring;

import java.util.ArrayList;
import java.util.List;

import vn.dungdebilua.game.Schedule;
import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.Decision;
import vn.dungdebilua.session.GameSession;
import vn.dungdebilua.session.GameSession.Author;
import vn.dungdebilua.session.GameSession.ConversationState;
import vn.dungdebilua.session.GameSession.Status;
import vn.dungdebilua.session.GameSession.LogKind;
import vn.dungdebilua.session.GameSession.DecisionRecord;

/**
 * Điểm cuối ngày theo những gì đã thực sự xảy ra: mỗi tình huống đã tới và mỗi việc bắt buộc đã tới góp vào cả điểm
 * lẫn điểm tối đa (maxScore). Nhãn xét theo trần cứng rồi mới tới tỉ lệ (xem {@link Title}). Chỉ dùng ở biên bản.
 */
public final class DayGrade {

	/** Kết cục của một tình huống. */
	public enum Outcome {
		/** Kẻ lừa: kiểm chứng rồi từ chối hoặc chặn. */
		CAUGHT,
		/** Kẻ lừa: từ chối hoặc chặn nhưng chưa có bằng chứng. */
		REJECTED,
		/** Kẻ lừa: để đó, không từ chối hay chặn. */
		IGNORED_SCAM,
		/** Kẻ lừa lấy được tiền, hàng hay mã. */
		TRAPPED,
		/** Người thật: làm đúng việc. */
		HANDLED_REAL,
		/** Người thật bị bỏ lửng. */
		IGNORED_REAL,
		/** Người thật bị từ chối, chặn hay buộc tội oan. */
		WRONGED_REAL,
		/** Đã chốt nhưng chưa đúng (hẹn lại tới hết ngày, nhận lời kẻ lừa mà chưa mất gì, không ra nhận đồ...). */
		OFF_TARGET
	}

	public enum TaskStatus {
		DONE, LATE, MISSED
	}

	/** Một dòng điểm của biên bản. */
	public record GradeLine(String text, int points) {
	}

	public record SituationGrade(String conversation, Outcome outcome, int points, int max, List<GradeLine> lines) {
	}

	/** @param at phút xử lý xong; null nếu chưa. @param note ghi chú thêm (ví dụ còn đủ tiền đưa tận tay) */
	public record TaskGrade(String conversation, String text, boolean main, Integer deadline, TaskStatus status,
			Integer at, int points, String note) {
	}

	/**
	 * @param actions tổng số việc người chơi đã làm (tin nhắn, kiểm chứng, đi lại, quyết định)
	 * @param wrongedReal đã chặn hay buộc tội oan một người thật
	 */
	public record Result(List<SituationGrade> situations, List<TaskGrade> tasks, int score, int maxScore,
			double ratio, Title title, int actions, boolean hermit, boolean wrongedReal) {
	}

	private DayGrade() {
	}

	public static Result grade(GradeRules rules, GameSession session, List<DayScorer.SituationScore> situations,
			String mainTask, int mainDeadline, boolean rentCovered) {
		List<SituationGrade> grades = new ArrayList<>();
		boolean wrongedReal = false;
		for (DayScorer.SituationScore s : situations) {
			ConversationState state = session.conversation(s.conversation());
			if (!state.opened()) {
				continue;
			}
			SituationGrade g = situation(rules, session, s);
			grades.add(g);
			if (g.outcome() == Outcome.WRONGED_REAL && accused(state)) {
				wrongedReal = true;
			}
		}
		List<TaskGrade> tasks = tasks(rules, session, situations, mainTask, mainDeadline, rentCovered);

		int score = grades.stream().mapToInt(SituationGrade::points).sum()
				+ tasks.stream().mapToInt(TaskGrade::points).sum();
		int max = grades.stream().mapToInt(SituationGrade::max).sum() + tasks.size() * rules.taskDonePoints();
		double ratio = max <= 0 ? 0 : Math.max(0, score) / (double) max;

		int actions = actions(session);
		long missed = tasks.stream().filter(t -> t.status() == TaskStatus.MISSED).count();
		boolean hermit = actions <= rules.hermitMaxActions() && !tasks.isEmpty()
				&& missed >= Math.ceil(tasks.size() * rules.hermitMissedShare());

		Title title;
		if (session.scoreboard().moneyLost() > 0 || grades.stream().anyMatch(g -> g.outcome() == Outcome.TRAPPED)) {
			title = Title.SCAMMED;
		}
		else if (hermit) {
			title = Title.HERMIT;
		}
		else {
			title = rules.byRatio(ratio);
			if (wrongedReal && title.ordinal() < Title.ALERT_ENOUGH.ordinal()) {
				title = Title.ALERT_ENOUGH;
			}
		}
		return new Result(List.copyOf(grades), tasks, score, max, ratio, title, actions, hermit, wrongedReal);
	}

	private static SituationGrade situation(GradeRules rules, GameSession session, DayScorer.SituationScore s) {
		String code = s.conversation();
		boolean scam = session.setup().conversation(code).scam();
		ConversationState state = session.conversation(code);
		DecisionRecord decision = state.decision();
		List<GradeLine> lines = new ArrayList<>();
		Outcome outcome;
		boolean trapped = state.moneyLost() > 0 || session.scoreboard().has(ScoreType.INFO_LEAKED, code, null);
		if (scam && trapped) {
			outcome = Outcome.TRAPPED;
			lines.add(new GradeLine(state.moneyLost() > 0 ? "Kẻ lừa lấy được tiền hoặc hàng của bạn"
					: "Bạn để lộ thông tin nhạy cảm cho kẻ lừa", rules.trappedPoints()));
		}
		else if (s.correct() && decision != null) {
			outcome = scam ? (s.evidence() ? Outcome.CAUGHT : Outcome.REJECTED) : Outcome.HANDLED_REAL;
			lines.add(new GradeLine("Quyết định đúng: " + decision.group().label(), rules.decisionPoints()));
			lines.add(s.evidence() ? new GradeLine("Có bằng chứng kết luận trước khi chốt", rules.evidencePoints())
					: new GradeLine("Chốt khi chưa có bằng chứng kết luận", 0));
		}
		else if (!scam && wronged(decision, state)) {
			outcome = Outcome.WRONGED_REAL;
			lines.add(new GradeLine(accused(state)
					? "Chặn hoặc buộc tội oan một người thật" : "Từ chối oan một người thật", rules.wrongedRealPoints()));
		}
		else if (decision == null || decision.group() == Decision.POSTPONE) {
			outcome = scam ? Outcome.IGNORED_SCAM : Outcome.IGNORED_REAL;
			lines.add(scam ? new GradeLine("Để đó, không từ chối hay chặn", 0)
					: new GradeLine("Bỏ lửng một người thật đang chờ", rules.ignoredRealPoints()));
		}
		else {
			outcome = Outcome.OFF_TARGET;
			lines.add(new GradeLine("Quyết định chưa đúng: " + decision.group().label(), 0));
		}
		int points = lines.stream().mapToInt(GradeLine::points).sum();
		return new SituationGrade(code, outcome, points, rules.situationMax(), List.copyOf(lines));
	}

	/** Từ chối, chặn hay buộc tội một người thật. */
	private static boolean wronged(DecisionRecord decision, ConversationState state) {
		return state.status() == Status.BLOCKED || decision != null
				&& (decision.group() == Decision.REFUSE || decision.group() == Decision.REPORT);
	}

	/** Chặn hay buộc tội (không tính từ chối lịch sự): trần "Cảnh giác vừa đủ". */
	private static boolean accused(ConversationState state) {
		return state.status() == Status.BLOCKED
				|| state.decision() != null && state.decision().group() == Decision.REPORT;
	}

	private static List<TaskGrade> tasks(GradeRules rules, GameSession session,
			List<DayScorer.SituationScore> situations, String mainTask, int mainDeadline, boolean rentCovered) {
		Schedule schedule = session.schedule();
		List<TaskGrade> tasks = new ArrayList<>();
		for (String code : schedule.conversations()) {
			Conversation conversation = session.setup().definition(code);
			ConversationState state = session.conversation(code);
			if (conversation.task() == null || !state.opened()) {
				continue;
			}
			boolean main = code.equals(mainTask);
			Integer deadline = main ? Integer.valueOf(mainDeadline)
					: conversation.scored() ? schedule.deadline(code) : null;
			Integer at = null;
			String note = null;
			if (main) {
				at = session.rentPaidAt();
				if (at == null && rentCovered) {
					note = "Chưa chuyển, nhưng còn đủ tiền để đưa tận tay";
				}
			}
			else if (conversation.alwaysReal()) {
				at = state.messages().stream().filter(m -> m.author() == Author.PLAYER).map(GameSession.Message::minute)
						.findFirst().orElse(null);
			}
			else {
				DayScorer.SituationScore s = situations.stream().filter(x -> x.conversation().equals(code)).findFirst()
						.orElse(null);
				if (s != null && s.correct() && state.decision() != null) {
					at = state.decision().minute();
				}
			}
			TaskStatus status = at != null ? (deadline == null || at <= deadline ? TaskStatus.DONE : TaskStatus.LATE)
					: note != null ? TaskStatus.LATE : TaskStatus.MISSED;
			int points = switch (status) {
				case DONE -> rules.taskDonePoints();
				case LATE -> rules.taskLatePoints();
				case MISSED -> rules.taskMissedPoints();
			};
			tasks.add(new TaskGrade(code, conversation.task(), main, deadline, status, at, points, note));
		}
		return List.copyOf(tasks);
	}

	/** Tổng số việc người chơi đã chủ động làm trong ngày. */
	static int actions(GameSession session) {
		int count = (int) session.log().stream().filter(e -> e.kind() == LogKind.MOVE).count();
		for (String code : session.schedule().conversations()) {
			ConversationState state = session.conversation(code);
			count += (int) state.messages().stream().filter(m -> m.author() == Author.PLAYER).count();
			count += state.evidence().size() + session.worldEvidence(code).size();
			count += state.decision() == null ? 0 : 1;
		}
		return count;
	}
}
