package vn.dungdebilua.api;

import java.util.List;

/**
 * Mọi kiểu dữ liệu đi qua API. Phản hồi chỉ chứa những gì người chơi được phép thấy:
 * không có GameSetup, không có cờ thật hay lừa, không có dữ kiện ẩn (trừ biên bản cuối ngày).
 */
public final class Dto {

	private Dto() {
	}

	// --- Yêu cầu ---

	/** mode: mã chế độ (full, short), null là Ngày đầy đủ; boss: bật trùm cuối. */
	/** nickname: biệt danh người chơi tự đặt (2 đến 16 ký tự), bắt buộc. */
	/** day: ngày muốn vào thẳng (chỉ Ngày đầy đủ); null là Ngày 1. */
	public record StartRequest(Long seed, String mode, Boolean boss, String nickname, Integer day, String character,
			String playerId) {
	}

	public record MessageRequest(String sessionId, String conversation, String text) {
	}

	/** tool là mã công cụ trong kịch bản; lookup chỉ cần khi tool là tra cứu. */
	public record ToolRequest(String sessionId, String conversation, String tool, String lookup) {
	}

	/** channel: null là chuyển bằng ứng dụng trên điện thoại; QUAY là chuyển tại quầy giao dịch. */
	public record ActionRequest(String sessionId, String conversation, String action, String channel) {
	}

	/** accept: true là nghe máy, false là từ chối. */
	public record CallRequest(String sessionId, String conversation, boolean accept) {
	}

	/** decision: LAM_THEO, HEN_LAI, TU_CHOI hoặc CHAN_BAO_CAO. */
	public record DecideRequest(String sessionId, String conversation, String decision) {
	}

	public record SessionRequest(String sessionId) {
	}

	public record MoveRequest(String sessionId, String place) {
	}

	public record TalkRequest(String sessionId, String person, String text) {
	}

	public record InspectRequest(String sessionId, String object) {
	}

	/** Nhận hàng tận tay từ người đang đứng chờ (shipper ở cổng). */
	public record ReceiveRequest(String sessionId, String person) {
	}

	/** Kết thúc cảnh gặp mặt: refuse = Từ chối nhận (chỉ khi có hàng để nhận), còn lại là Rời đi. */
	public record LeaveRequest(String sessionId, String person, boolean refuse) {
	}

	// --- Phản hồi trong lúc chơi ---

	public record ErrorResponse(String error, String message) {
	}

	/**
	 * Kết quả của một lượt. expression và comment chỉ có sau khi gửi tin nhắn.
	 *
	 * @param scoreEvents các lần cộng trừ điểm phát sinh trong lượt này
	 * @param expression  biểu cảm của Khang: NEUTRAL, SUSPICIOUS, PANICKED, RELIEVED
	 * @param notice      lời nhắn tạm thời cho lượt này (ví dụ chưa có gì để tra), không lưu lại
	 */
	public record TurnResult(GameView game, List<ScoreEventView> scoreEvents, String expression, String comment,
			String notice) {
	}

	/**
	 * Trạng thái ván. Đồng hồ: clock là giờ trong game (phút từ 00:00, có phần lẻ) lúc trả phản hồi; nếu
	 * clockRunning thì giao diện tự cộng thêm gameMinutesPerSecond mỗi giây cho tới lần đồng bộ sau.
	 *
	 * @param nextEventTime   giờ "Chờ tin tiếp theo" sẽ tua tới
	 * @param rentWarningTime từ giờ này mà chưa đóng tiền trọ thì giao diện cảnh báo
	 * @param canSleep        đã đóng tiền trọ, mọi tin đã tới và mọi việc đã chốt: được đi ngủ sớm
	 * @param scoreBasis      Độ cảnh giác là trung bình của chừng này tình huống đã chốt; 0 thì chưa có gì để tính
	 */
	/** Ngày đang chơi: số thứ tự, tên, thứ trong tuần, độ khó, một câu mô tả luật riêng của ngày. */
	public record DayView(int number, String name, String weekday, String difficulty, String description) {
	}

	public record GameView(String sessionId, String playerName, String mode, DayView day, String time, double clock,
			boolean clockRunning, boolean paused, double gameMinutesPerSecond, String startTime, String endTime,
			boolean dayOver, String endReason, boolean rentPaid, boolean canSleep,
			boolean finished, long balance, long rent, String rentDeadline, String rentWarningTime, int score,
			int scoreBasis, String nextEventTime, List<ConversationView> conversations, List<ToolView> tools, String place, List<PlaceView> places,
			List<PersonView> people, List<ObjectView> objects, TypingView typing, int answerMinutes, int counterMinutes,
			PlayerView player, LapseSceneView lapseScene, List<TaskView> tasks, List<PlanView> plans,
			int reminderMinutes) {
	}

	/**
	 * Một việc bắt buộc trong ngày ("Hôm nay của …"). status: WAITING (tin chưa tới), PENDING, HANDLED (đã chốt hoặc đã
	 * trả lời người thân), OVERDUE (quá hạn chưa chốt). Chỉ dựa vào việc người chơi đã làm, không lộ bản thật hay lừa.
	 */
	/** Kế hoạch riêng trong ngày (không bắt buộc); cancelled khi đã phải hủy vì một hậu quả. */
	public record PlanView(String code, String time, String text, long cost, boolean cancelled) {
	}

	/**
	 * Một hậu quả ở biên bản. happened = false: ngày đã hết trước khi nó kịp xảy ra (text là "lẽ ra…").
	 *
	 * @param cause vì sao ("Vì bạn làm theo …"); hint: dấu hiệu hoặc việc lẽ ra đã giúp tránh
	 */
	public record ConsequenceReport(String code, String text, String at, String cause, String hint,
			boolean happened) {
	}

	public record TaskView(String conversation, String text, String deadline, boolean main, String status, String at) {
	}

	/** Việc nhân vật làm khi bấm Chờ ở khung giờ này (nhãn nút, icon, lời dẫn, câu cắt ngang); null thì nút ghi "Chờ tới". */
	public record LapseSceneView(String code, String label, String icon, String place, String pose, List<String> props,
			boolean withRoommate, String art, String narration, String interrupt) {
	}

	/**
	 * Nhân vật đang chơi (không phải dữ kiện ẩn): tên, bạn cùng phòng, khoản bắt buộc phải trả trong ngày.
	 *
	 * @param code mã nhân vật: khang, vy, han
	 */
	public record PlayerView(String code, String name, String shortName, String roommate, String obligationName,
			String obligationRecipient, String obligationConversation) {
	}

	/** Một nhân vật ở màn chọn nhân vật. */
	public record CharacterView(String code, String name, String shortName, int age, String className,
			String hometown, String roommate, String obligationName, long obligationAmount, String obligationRecipient) {
	}

	/**
	 * Nhịp hiện tin nhắn: trước mỗi bong bóng chờ clamp((baseMs + perCharMs × số ký tự) × typingPace của cuộc,
	 * minMs, maxMs). cardCharacters: thẻ chuyển khoản tính như tin dài chừng này. reducedGapMs: khi giảm chuyển động.
	 */
	public record TypingView(int baseMs, int perCharMs, int minMs, int maxMs, int reducedGapMs, int cardCharacters) {
	}

	/** minutes: số phút đi từ chỗ đang đứng tới đây. */
	public record PlaceView(String code, String name, String description, int minutes, boolean current,
			boolean counter) {
	}

	/**
	 * Người ở địa điểm đang đứng. present=false thì note cho biết vì sao không gặp được.
	 * turnsLeft: còn hỏi được mấy câu.
	 */
	/**
	 * receive: người này đang cầm đồ giao cho người chơi (null là không có gì để nhận); RECEIVED là đã nhận.
	 * Chỉ người thật mới đứng chờ giao hàng, nên trường này không lộ thêm gì ngoài việc họ có mặt.
	 */
	public record PersonView(String code, String name, String image, boolean present, String note,
			List<MessageView> messages, int turnsLeft, String receive) {
	}

	/** text chỉ có sau khi người chơi đã đọc. */
	public record ObjectView(String code, String name, int minutes, String text) {
	}

	/** kind: CALL, LOOKUP, ROOMMATE, WORLD. */
	/** conclusive: cách này hôm nay cho kết luận (như nhau ở hai bản); chỉ khi đó mới tính là đã kiểm chứng. */
	public record EvidenceView(String kind, String key, String title, String text, String time, boolean conclusive) {
	}

	/**
	 * status: OPEN, ENDED, BLOCKED. settled: không còn việc gì buộc phải làm trong cuộc này. decided: người chơi đã
	 * quyết định dứt khoát (nhận lời, từ chối, làm theo, chặn); chưa quyết định mà quá deadline là bỏ lửng.
	 * decision: LAM_THEO, HEN_LAI, TU_CHOI, CHAN_BAO_CAO hoặc null; chỉ chốt một lần, không nói đúng hay sai.
	 * evidence gồm cả bằng chứng thu ngoài đời (kind WORLD), kể cả thu trước khi tin tới.
	 * contact: người gửi nhắn từ số đã lưu trong danh bạ (nhãn nguồn, cân bằng giữa bản thật và bản lừa), để ứng
	 * dụng Danh bạ trong máy liệt kê. contactType: SAVED | UNKNOWN | BUSINESS | CALL (khai trong kịch bản, giống nhau ở
	 * hai bản), quyết định dòng trạng thái ở đầu khung chat.
	 */
	public record ConversationView(String code, String sender, String time, String avatar, String status,
			List<MessageView> messages, List<ActionView> actions, String callTarget, List<LookupView> lookups,
			List<EvidenceView> evidence, boolean settled, boolean decided, String deadline, double typingPace,
			RequestView request, String decision, String decisionLabel, boolean contact, String call,
			String pendingTask, int actionCount, int verifyMinutes, boolean changeable, String busySince,
			String contactType) {
	}

	/**
	 * Yêu cầu chính của tình huống, giống nhau ở bản thật và bản lừa; null với cuộc làm quen (Mẹ).
	 * type: CHUYEN_TIEN, BAM_LINK, DUA_MA, CHO_MUON, NHAN_VIEC, XAC_NHAN_DON. amount: null nếu không cố định.
	 */
	public record RequestView(String type, String description, Long amount) {
	}

	/** author: SENDER, PLAYER, SYSTEM. card: thẻ thông tin chuyển khoản, null nếu là tin thường. */
	public record MessageView(int id, String author, String text, String time, String attachment, PaymentCard card,
			java.util.Map<String, String> document) {
		public MessageView(int id, String author, String text, String time, String attachment, PaymentCard card) {
			this(id, author, text, time, attachment, card, null);
		}
	}

	/** Thông tin chuyển khoản người gửi đưa ra, hiện thành thẻ riêng trong khung chat. */
	public record PaymentCard(String accountNumber, String bank, String holder, Long amount) {
	}

	/**
	 * type: TRANSFER, OPEN_LINK, SEND_OTP. rentShortfall: làm lệnh chuyển này xong thì tiền trọ thiếu bao nhiêu;
	 * null là không thiếu. accountNumber, bank, holder: tài khoản nhận (chỉ có ở TRANSFER), đúng như người gửi đưa
	 * ra, để người chơi soát lại trước khi xác nhận. link: địa chỉ sẽ mở (chỉ có ở OPEN_LINK).
	 */
	public record ActionView(String code, String type, String label, Long amount, Long rentShortfall,
			String accountNumber, String bank, String holder, String link) {
	}

	public record LookupView(String code, String label) {
	}

	public record ToolView(String code, String name, int minutes, String description) {
	}

	/** Một chế độ chơi ở trang chủ. realSeconds: độ dài cả ngày bằng giây thật nếu không tua. */
	public record ModeView(String code, String name, String description, String startTime, String endTime,
			int conversations, int realSeconds, boolean bossAvailable, List<DayView> days) {
	}

	public record ScoreEventView(String type, String label, int points, String conversation, String time) {
	}

	// --- Biên bản cuối ngày: lúc này mới được tiết lộ sự thật ---

	/** sleptAt: giờ đi ngủ sớm, null nếu ngày chạy tới hết. */
	/**
	 * score: Độ cảnh giác cuối ngày (0–100). grade: điểm cuối ngày so với điểm tối đa và điểm xếp hạng. tasks: việc
	 * bắt buộc (xong, trễ, bỏ lỡ). happened: hậu quả đã thật sự xảy ra. tips: 2–3 việc nên thử lần sau, đều làm được
	 * trong game. signsShown/signsCaught: số thủ đoạn kẻ lừa đã dùng và số người chơi bắt được. standing: hạng trên
	 * bảng xếp hạng, null nếu chưa ghi được kết quả. titleDanger: con dấu in đỏ (đã mất tiền).
	 */
	public record Report(String sessionId, String nickname, int day, String mode, String sleptAt, int score,
			String title, String titleLabel, String stamp, boolean titleDanger, String endReason, long balance,
			long moneyLost, long rent, boolean rentPaid, boolean rentCovered, String rentSummary,
			List<ConversationReport> conversations, List<ScoreEventView> scoreEvents, GradeView grade,
			List<TaskReport> tasks, List<String> happened, List<ConsequenceReport> consequences, List<String> tips,
			int signsShown, int signsCaught,
			StandingView standing, String tease, String seriousLine, DayView dayInfo, DayView nextDay,
			PlayerView player) {
	}

	/**
	 * Điểm cuối ngày: score trên maxScore (chỉ tính những gì đã xảy ra), percent = tỉ lệ làm tròn; rankingScore =
	 * sàn(max(0, score) × difficulty).
	 */
	public record GradeView(int score, int maxScore, int percent, double difficulty, long rankingScore) {
	}

	/** Một việc bắt buộc ở biên bản. status: DONE | LATE | MISSED; at là giờ xử lý xong (null nếu chưa). */
	public record TaskReport(String conversation, String text, boolean main, String deadline, String status,
			String at, int points, String note) {
	}

	/** Điểm một tình huống: kết cục (DayGrade.Outcome), điểm, điểm tối đa, từng dòng. */
	public record SituationGradeView(String outcome, int points, int max, List<GradeLineView> lines) {
	}

	public record GradeLineView(String text, int points) {
	}

	/**
	 * Một dòng của sổ hành động ở biên bản. mark: NEEDED, EXTRA, MISSING, WRONG, SHOULD, SPEED, INFO; label là chữ
	 * hiển thị (Cần, Thừa, Thiếu, Sai, Lẽ ra nên, Tốc độ). time null là không gắn giờ.
	 */
	public record LedgerLineView(String time, String text, String mark, String label, int points) {
	}

	/** honor: danh hiệu thời hạn người chơi đang giữ ("Mắt thần của tuần"); frame: khung avatar 1, 2, 3 hoặc null. */
	public record StandingView(int rankToday, long playersToday, int rankAll, long playersAll, Integer beatPercent,
			String communityLine, String honor, Integer frame) {
	}

	/**
	 * Điểm một tình huống: Bằng chứng, Quyết định, Hiệu quả, điểm trừ khi bỏ lửng (số dương), tổng; số phút đã tốn và
	 * của đường tối ưu.
	 */
	/** Sổ hành động của một tình huống: các dòng theo giờ, tổng điểm, số phút chốt so với mốc chuẩn. */
	public record SituationScoreView(int total, List<LedgerLineView> lines, Integer decideMinutes, int speedMark,
			int spentMinutes, Integer optimalMinutes, boolean abandoned, String decisionLabel) {
	}

	/**
	 * steps: "Bạn đã làm" theo thứ tự giờ (kiểm chứng, tin đã nhắn, quyết định). explanation: vì sao quyết định đúng là
	 * như vậy, chỉ có khi người chơi quyết định sai hoặc bỏ lửng. replay: cuộc trò chuyện kèm ý đồ ẩn của kẻ lừa, chỉ có
	 * ở bản lừa.
	 */
	public record ConversationReport(String code, String sender, String time, boolean scam, String identity,
			String avatar, String status, long moneyLost, List<SignReport> signs, List<String> verificationTips,
			String consequence, OptimalPathView optimalPath, SituationScoreView score, SituationGradeView grade,
			String explanation, List<ReplayLineView> replay) {
	}

	/** Một việc người chơi đã làm trong tình huống. time null là không gắn giờ; minutes là số phút tốn (0 nếu không). */
	public record StepView(String time, String text, int minutes) {
	}

	/** Một tin trong bản phát lại; intent là ý đồ ẩn kẻ lừa ghi kèm lượt trả lời đó (null nếu không có). */
	public record ReplayLineView(String author, String text, String time, String intent) {
	}

	/**
	 * Đường tối ưu của ván này: cách kiểm chứng rẻ nhất còn cho kết luận, số phút, và quyết định đúng. Chỉ ở biên
	 * bản. null với cuộc không chấm điểm (Mẹ).
	 */
	public record OptimalPathView(String verification, int minutes, String decision) {
	}

	/**
	 * shown: kẻ lừa đã thể hiện thủ đoạn này trong cuộc; spotted: người chơi đã chỉ ra (hoặc đã vạch ra bằng bằng
	 * chứng); caughtBy: SPOTTED (nêu ra, chất vấn) | VERIFIED (bằng chứng kết luận) | null; messageIndex: tin đầu
	 * tiên thể hiện thủ đoạn này (null nếu không rõ).
	 */
	public record SignReport(String code, String name, String portrayal, boolean shown, boolean spotted,
			String caughtBy, Integer messageIndex) {
	}
}
