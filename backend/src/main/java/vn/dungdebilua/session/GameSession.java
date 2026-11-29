package vn.dungdebilua.session;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import java.util.concurrent.locks.ReentrantLock;

import vn.dungdebilua.game.GameSetup;
import vn.dungdebilua.game.RunningClock;
import vn.dungdebilua.game.Schedule;
import vn.dungdebilua.scenario.DayScenario.DayPlan;
import vn.dungdebilua.scenario.DayScenario.Trigger;
import vn.dungdebilua.scenario.Decision;
import vn.dungdebilua.scoring.ScoreRules;
import vn.dungdebilua.scoring.Scoreboard;

/**
 * Trạng thái đang chạy của một ván: GameSetup bất biến (sự thật ẩn) cộng những gì thay đổi theo lượt chơi.
 * Chỉ sống ở backend. Mọi thao tác đọc hoặc ghi trạng thái phải nằm trong khối synchronized (session).
 * Mọi lượt có thay đổi còn phải giữ turnLock() suốt lượt, kể cả lúc chờ AI (khi đó không giữ synchronized),
 * để các lượt nối đuôi nhau, còn việc đồng bộ đồng hồ thì vẫn đọc được ngay.
 */
public class GameSession {

	public enum Author {
		SENDER, PLAYER, SYSTEM
	}

	public enum Status {
		OPEN, ENDED, BLOCKED
	}

	/** Cuộc gọi đến của người gửi trước khi nhắn tin. */
	public enum CallState {
		RINGING, ANSWERED, DECLINED, MISSED
	}

	/**
	 * @param minute     giờ trong ván
	 * @param attachment đường dẫn hình trong art/export/, có thể null
	 * @param card       mã hành động chuyển khoản mà tin này hiện thành thẻ thông tin chuyển khoản, có thể null
	 */
	/**
	 * Quyết định của người chơi trong một tình huống.
	 *
	 * @param action   mã nút hành động đã dùng (chuyển tiền, bấm link, đưa mã); null nếu quyết định bằng lời
	 * @param rentSafe lúc quyết định (hoặc ngay sau khi thực hiện), số dư vẫn đủ tiền trọ hoặc trọ đã đóng
	 */
	public record DecisionRecord(Decision group, String action, int minute, boolean rentSafe) {

		/** Chưa phải lời cuối: hẹn lại, hoặc nhận lời bằng lời mà chưa bấm nút nào. Đổi được sang quyết định khác. */
		public boolean changeable() {
			return group == Decision.POSTPONE || (group == Decision.COMPLY && action == null);
		}
	}

	public record Message(Author author, String text, int minute, String attachment, String card) {

		public Message(Author author, String text, int minute, String attachment) {
			this(author, text, minute, attachment, null);
		}
	}

	private final String id;
	private final GameSetup setup;
	private final Instant createdAt;
	private final Random random;
	private final Scoreboard scoreboard;
	/**
	 * Bằng chứng thu ngoài đời (đọc bảng thông báo, hỏi trực tiếp, ra cổng xem), xếp theo cuộc trò chuyện mà nó
	 * liên quan. Thu được trước hay sau khi tin nhắn tới đều tính.
	 */
	private final Map<String, List<Evidence>> worldEvidence = new LinkedHashMap<>();
	private final Map<String, ConversationState> conversations = new LinkedHashMap<>();
	private final Map<String, Boolean> presence = new LinkedHashMap<>();
	private final Map<String, List<Message>> encounters = new LinkedHashMap<>();
	private final Set<String> readObjects = new LinkedHashSet<>();
	private final Schedule schedule;
	private final RunningClock clock;
	private final ReentrantLock turnLock = new ReentrantLock();
	private String place;
	/** Giờ mà các sự kiện trong ngày đã được xử lý tới; đồng hồ có thể đang ở phía trước một chút. */
	private int minute;
	private Integer sleptAt;
	private long balance;
	private boolean rentPaid;
	/** Phút trả khoản bắt buộc; null nếu chưa trả. */
	private Integer rentPaidAt;
	private String endReason;
	private boolean finished;
	/** Biệt danh người chơi tự đặt; chỉ dùng cho biên bản và bảng xếp hạng. */
	private final String nickname;
	/** Kế hoạch của ngày đang chơi (1 đến 3): thứ, độ khó, luật riêng. */
	private final DayPlan plan;
	/** Tiền kiếm thêm trong ngày (thưởng điểm xếp hạng): tiền công, không tính tiền được trả lại. */
	private long earned;
	/** Các cuộc nhận tiền đã nhận xong. */
	private final Set<String> incomeReceived = new LinkedHashSet<>();
	/** Mã cuộc → số phút người ngoài đời liên quan tới trễ hôm nay (shipper thật). */
	private Map<String, Integer> delays = Map.of();
	/** Tóm tắt cách Khang ứng xử ở các ngày trước, mỗi ngày một dòng (bơm cho kẻ lừa ở Ngày 3). */
	private List<String> pastDays = List.of();
	/** Thông tin Khang lỡ để lộ trong ngày (trọng tài đánh dấu lo_thong_tin). */
	private final List<Leak> leaks = new ArrayList<>();
	/** Ván của ngày kế tiếp đã mở từ ván này (bấm "Sang ngày mới" hai lần thì vẫn là một ván). */
	private String nextSessionId;

	/** Một lần lộ thông tin: lúc nào, với ai, câu gì. */
	public record Leak(int minute, String conversation, String text) {
	}
	/** Câu trêu dưới con dấu, viết một lần khi ván kết thúc. */
	private String tease;

	/** Đồng hồ bắt đầu ở trạng thái tạm dừng: người chơi còn đang đọc màn mở đầu ngày. */
	public GameSession(String id, GameSetup setup, Instant createdAt, Schedule schedule, double minutesPerSecond,
			ScoreRules scoreRules, String nickname, DayPlan plan) {
		this.id = id;
		this.nickname = nickname;
		this.plan = plan;
		long balance = plan.startBalance();
		this.scoreboard = new Scoreboard(scoreRules);
		this.setup = setup;
		this.createdAt = createdAt;
		this.schedule = schedule;
		this.clock = new RunningClock(minutesPerSecond, schedule.start(), schedule.end(), createdAt, true);
		this.minute = schedule.start();
		this.balance = balance;
		// Kết quả may rủi của công cụ (gọi điện, hỏi bạn cùng phòng) cũng theo seed để tái hiện được ván.
		this.random = new Random(setup.seed() ^ 0x5DEECE66DL);
		setup.conversations().keySet().forEach(code -> conversations.put(code, new ConversationState()));
	}

	public String tease() {
		return tease;
	}

	public void setTeaseIfAbsent(String tease) {
		if (this.tease == null) {
			this.tease = tease;
		}
	}

	public String nickname() {
		return nickname;
	}

	/** Nhân vật của ván (mã kịch bản: khang, vy, han). */
	private String character = "khang";

	public String character() {
		return character;
	}

	public void setCharacter(String character) {
		this.character = character;
	}

	/** Mã người chơi ngẫu nhiên do trình duyệt gửi (null nếu không có); chỉ để gộp ván trên bảng xếp hạng. */
	private String playerId;

	public String playerId() {
		return playerId;
	}

	public void setPlayerId(String playerId) {
		this.playerId = playerId;
	}

	public int day() {
		return plan.number();
	}

	public DayPlan plan() {
		return plan;
	}

	public boolean incomeReceived(String conversation) {
		return incomeReceived.contains(conversation);
	}

	/** Tiền vào tài khoản (người thật trả nợ, trả công, hoàn tiền). */
	public void credit(String conversation, long amount, boolean earnedMoney) {
		if (incomeReceived.add(conversation)) {
			balance += amount;
			if (earnedMoney) {
				earned += amount;
			}
		}
	}

	public int delay(String conversation) {
		return delays.getOrDefault(conversation, 0);
	}

	public void setDelays(Map<String, Integer> delays) {
		this.delays = Map.copyOf(delays);
	}

	public List<String> pastDays() {
		return pastDays;
	}

	public void setPastDays(List<String> pastDays) {
		this.pastDays = List.copyOf(pastDays);
	}

	public List<Leak> leaks() {
		return Collections.unmodifiableList(leaks);
	}

	public void addLeak(Leak leak) {
		leaks.add(leak);
	}

	public String nextSessionId() {
		return nextSessionId;
	}

	public void setNextSessionId(String nextSessionId) {
		this.nextSessionId = nextSessionId;
	}

	public long earned() {
		return earned;
	}

	public void addEarned(long amount) {
		earned += amount;
	}

	public String id() {
		return id;
	}

	public GameSetup setup() {
		return setup;
	}

	public Instant createdAt() {
		return createdAt;
	}

	/** Lần cuối trình duyệt gọi tới ván này; quá lâu không thấy thì đồng hồ tự dừng từ mốc đó. */
	private volatile Instant lastSeen;

	public Instant lastSeen() {
		return lastSeen == null ? createdAt : lastSeen;
	}

	public void seen(Instant now) {
		lastSeen = now;
	}

	public Schedule schedule() {
		return schedule;
	}

	public RunningClock clock() {
		return clock;
	}

	public ReentrantLock turnLock() {
		return turnLock;
	}

	/** Giờ người chơi đi ngủ sớm (đã đóng tiền trọ); null nếu ngày chạy tới hết. */
	public Integer sleptAt() {
		return sleptAt;
	}

	public void sleep(int minute) {
		sleptAt = minute;
	}

	public Random random() {
		return random;
	}

	public Scoreboard scoreboard() {
		return scoreboard;
	}

	public ConversationState conversation(String code) {
		return conversations.get(code);
	}

	/** Mã địa điểm Khang đang đứng. */
	public String place() {
		return place;
	}

	public void setPlace(String place) {
		this.place = place;
	}

	/** Kết quả rút may rủi "người này hôm nay có ở nhà không", mỗi người rút một lần. */
	public Map<String, Boolean> presence() {
		return presence;
	}

	/**
	 * Người ngoài đời đã rời cảnh sau một hành động chốt (nhận hàng, từ chối nhận, xong giao dịch, người chơi rời đi).
	 * Giá trị true là đi hẳn trong ngày (shipper đã giao xong); false là chỉ vắng tới khi người chơi đi chỗ khác.
	 */
	private final Map<String, Boolean> leftPeople = new LinkedHashMap<>();

	public boolean hasLeft(String person) {
		return leftPeople.containsKey(person);
	}

	public void markLeft(String person, boolean forGood) {
		leftPeople.merge(person, forGood, Boolean::logicalOr);
	}

	/** Người chơi đi chỗ khác: ai chỉ tạm rời cảnh thì lần sau tới lại vẫn gặp. */
	public void forgetTemporaryLeaves() {
		leftPeople.values().removeIf(forGood -> !forGood);
	}

	/** Lời qua lại khi nói chuyện trực tiếp với một người ngoài đời. */
	public List<Message> encounter(String personCode) {
		return encounters.computeIfAbsent(personCode, code -> new ArrayList<>());
	}

	/** Bằng chứng ngoài đời của một cuộc; cùng kind và key thì thay bằng bản mới (ví dụ hỏi thêm một câu). */
	public void addWorldEvidence(String conversation, Evidence item) {
		List<Evidence> list = worldEvidence.computeIfAbsent(conversation, code -> new ArrayList<>());
		list.removeIf(e -> e.kind().equals(item.kind()) && e.key().equals(item.key()));
		list.add(item);
	}

	public List<Evidence> worldEvidence(String conversation) {
		return Collections.unmodifiableList(worldEvidence.getOrDefault(conversation, List.of()));
	}

	public Set<String> readObjects() {
		return readObjects;
	}

	public int minute() {
		return minute;
	}

	public void setMinute(int minute) {
		this.minute = minute;
	}

	public long balance() {
		return balance;
	}

	public void debit(long amount) {
		balance -= amount;
	}

	public boolean rentPaid() {
		return rentPaid;
	}

	/** Lý do ngày kết thúc sớm (không còn đường đóng tiền trọ); null là ngày vẫn đang chạy bình thường. */
	public String endReason() {
		return endReason;
	}

	public void endEarly(String reason) {
		if (endReason == null) {
			endReason = reason;
		}
	}

	public void markRentPaid(int minute) {
		if (!rentPaid) {
			rentPaidAt = minute;
		}
		rentPaid = true;
	}

	public Integer rentPaidAt() {
		return rentPaidAt;
	}

	// ------------------------------------------------------------------ hậu quả

	/** Cờ hậu quả: chuyện gì, ở cuộc nào, bao nhiêu tiền, lúc mấy giờ. Ghi lần đầu mỗi loại là đủ để kích hoạt. */
	public record ConsequenceFlag(Trigger kind, String conversation, long amount, int minute) {
	}

	private final List<ConsequenceFlag> flags = new ArrayList<>();
	/** Mã hậu quả đã xảy ra → giờ xảy ra; cùng với cuộc trò chuyện đã nhận tin của nó. */
	private final Map<String, Integer> consequencesFired = new LinkedHashMap<>();
	private final Map<String, String> consequenceThreads = new LinkedHashMap<>();
	private final Set<String> cancelledPlans = new LinkedHashSet<>();

	public void flag(Trigger kind, String conversation, long amount, int minute) {
		flags.add(new ConsequenceFlag(kind, conversation, amount, minute));
	}

	/** Cờ đầu tiên của loại này; null nếu chưa có. */
	public ConsequenceFlag firstFlag(Trigger kind) {
		return flags.stream().filter(f -> f.kind() == kind).findFirst().orElse(null);
	}

	public List<ConsequenceFlag> flags() {
		return Collections.unmodifiableList(flags);
	}

	public void markConsequence(String code, String thread, int minute) {
		consequencesFired.putIfAbsent(code, minute);
		consequenceThreads.putIfAbsent(code, thread);
	}

	public Integer consequenceAt(String code) {
		return consequencesFired.get(code);
	}

	public Map<String, Integer> consequences() {
		return Collections.unmodifiableMap(consequencesFired);
	}

	/** Cuộc riêng của hậu quả đã mở (không gộp vào cuộc có sẵn), theo thứ tự xảy ra. */
	public List<String> consequenceThreads() {
		return consequenceThreads.entrySet().stream().filter(e -> e.getKey().equals(e.getValue()))
				.map(Map.Entry::getKey).toList();
	}

	public void cancelPlan(String code) {
		cancelledPlans.add(code);
	}

	public boolean planCancelled(String code) {
		return cancelledPlans.contains(code);
	}

	/** Giờ tin đầu tiên của cuộc: theo lịch, hoặc lúc hậu quả xảy ra với cuộc riêng của hậu quả. */
	public int arrival(String code) {
		if (schedule.includes(code)) {
			return schedule.arrival(code);
		}
		Integer at = consequencesFired.get(code);
		return at == null ? minute : at;
	}

	public boolean finished() {
		return finished;
	}

	public void markFinished() {
		finished = true;
	}

	/**
	 * Kết quả một lần kiểm chứng (gọi điện, tra cứu, hỏi bạn cùng phòng). Giữ riêng, không trộn vào tin nhắn.
	 *
	 * @param kind       CALL, LOOKUP, ROOMMATE
	 * @param key        phân biệt các mục cùng loại (mã mục tra cứu)
	 * @param conclusive false nếu nên cho làm lại (gọi không ai bắt máy)
	 * @param misleading kết quả sai hướng của bằng chứng mâu thuẫn: trông như có kết luận nhưng không tính
	 */
	/** Loại một dòng trong sổ hành động. */
	public enum LogKind {
		/** Tin người chơi gửi; key là nhóm trọng tài phân loại (MessageKind). */
		MESSAGE,
		/** Dùng lại một cách kiểm chứng đã trả về không kết luận; key là loại:mã của bằng chứng. */
		REPEAT_INCONCLUSIVE,
		/** Đi tới một nơi; key là mã địa điểm, minutes là số phút đi. */
		MOVE,
		/** Bấm một lệnh (chuyển tiền, mở link, gửi mã, gửi hàng); key là mã lệnh, flag là hop_le. */
		ACTION,
		/** Đọc hoặc gặp thứ không gắn với tình huống nào trong ván; key là mã. */
		INSPECT
	}

	/**
	 * Một dòng trong sổ hành động. Bằng chứng, quyết định và mốc quá hạn đã có chỗ lưu riêng (evidence, decision,
	 * scoreboard); sổ này giữ những việc còn lại để chấm điểm lúc lập biên bản.
	 *
	 * @param conversation tình huống liên quan; null là việc chung trong ngày
	 */
	public record LogEntry(int minute, String conversation, LogKind kind, String key, String text, int minutes,
			boolean flag) {
	}

	private final List<LogEntry> log = new ArrayList<>();

	public void log(LogEntry entry) {
		log.add(entry);
	}

	public List<LogEntry> log() {
		return Collections.unmodifiableList(log);
	}

	public List<LogEntry> log(String conversation, LogKind kind) {
		return log.stream().filter(e -> e.kind() == kind && java.util.Objects.equals(e.conversation(), conversation))
				.toList();
	}

	public record Evidence(String kind, String key, String title, String text, int minute, boolean conclusive,
			boolean misleading) {

		public Evidence(String kind, String key, String title, String text, int minute, boolean conclusive) {
			this(kind, key, title, text, minute, conclusive, false);
		}
	}

	/** Trạng thái của một cuộc trò chuyện trong ván. */
	public static class ConversationState {

		private boolean opened;
		private Status status = Status.OPEN;
		private final List<Message> messages = new ArrayList<>();
		private int turns;
		private int refusals;
		private boolean moneyTaken;
		private boolean otpSent;
		private boolean attachmentSent;
		private boolean deadlinePassed;
		/** Người chơi đã dứt khoát: nhận lời, từ chối, làm theo yêu cầu, hoặc chặn. Đọc rồi bỏ đó thì chưa. */
		/** Quyết định chốt tình huống; null là chưa quyết định. Chỉ chốt một lần. */
		private DecisionRecord decision;
		private int nagsSent;
		private long moneyLost;
		/**
		 * Giờ đầu tiên người chơi có bằng chứng nhờ hỏi đúng một điều Khang tự biết: người thật trả lời khớp sự thật,
		 * hoặc kẻ lừa nói sai. Chỉ dùng khi lập biên bản, không hiện trong ván.
		 */
		private Integer questionEvidenceMinute;
		/** Ý đồ ẩn kẻ lừa ghi kèm từng lượt trả lời, theo vị trí tin cuối của lượt đó. Chỉ dùng ở biên bản. */
		private final java.util.Map<Integer, String> intents = new java.util.TreeMap<>();
		/** Thủ đoạn kẻ lừa đã thể hiện trong cuộc (theo ghi chú ẩn của AI, ảnh giấy tờ đã gửi). */
		private final java.util.Set<String> shownSigns = new java.util.LinkedHashSet<>();
		private final java.util.Map<String, Integer> signAt = new java.util.LinkedHashMap<>();
		private final Set<String> unlockedActions = new LinkedHashSet<>();
		private final Set<String> doneActions = new LinkedHashSet<>();
		private final Map<String, Evidence> evidence = new LinkedHashMap<>();

		public List<Evidence> evidence() {
			return List.copyOf(evidence.values());
		}

		public Evidence evidence(String kind, String key) {
			return evidence.get(kind + ":" + key);
		}

		public void putEvidence(Evidence item) {
			evidence.put(item.kind() + ":" + item.key(), item);
		}

		public boolean decided() {
			return decision != null;
		}

		public Integer questionEvidenceMinute() {
			return questionEvidenceMinute;
		}

		public void markQuestionEvidence(int minute) {
			if (questionEvidenceMinute == null) {
				questionEvidenceMinute = minute;
			}
		}

		public DecisionRecord decision() {
			return decision;
		}

		/**
		 * Chốt tình huống. Đã chốt rồi thì không chốt lại (trả về false), trừ một trường hợp: đã nhận lời làm theo bằng
		 * lời rồi mới bấm nút thực hiện, thì gắn mã nút vào chính quyết định đó.
		 */
		public boolean decide(Decision group, String action, int minute, boolean rentSafe) {
			if (decision == null) {
				decision = new DecisionRecord(group, action, minute, rentSafe);
				return true;
			}
			// Nhận lời bằng lời rồi mới bấm nút: lúc bấm nút mới là lúc không quay lại được, nên bằng chứng thu
			// trong khoảng đó vẫn tính.
			if (decision.group() == Decision.COMPLY && decision.action() == null && group == Decision.COMPLY
					&& action != null) {
				decision = new DecisionRecord(Decision.COMPLY, action, minute, rentSafe);
			}
			// Hẹn lại, hay nhận lời bằng lời, chưa phải lời cuối: quyết định khác sau đó thay cho nó.
			else if (decision.changeable() && group != decision.group()) {
				decision = new DecisionRecord(group, action, minute, rentSafe);
				return true;
			}
			return false;
		}

		public boolean opened() {
			return opened;
		}

		public void markOpened() {
			opened = true;
		}

		/** Cuộc gọi đến; null là người gửi nhắn tin luôn. */
		private CallState call;
		private int ringAt;

		public CallState call() {
			return call;
		}

		public int ringAt() {
			return ringAt;
		}

		public boolean ringing() {
			return call == CallState.RINGING;
		}

		public void ring(int minute) {
			call = CallState.RINGING;
			ringAt = minute;
		}

		public void endCall(CallState result) {
			call = result;
		}

		public Status status() {
			return status;
		}

		public void setStatus(Status status) {
			this.status = status;
		}

		/** Câu trả lời trễ cho câu hỏi gửi lúc người gửi đang bận; hiện ra lúc minute (giờ trong ván). */
		public record LateReply(int minute, List<String> texts, String intent) {
		}

		/** Giờ người gửi khép cuộc ("đang bận"); null là còn trò chuyện. Áp dụng như nhau cho người thật và kẻ lừa. */
		private Integer closedAt;
		private LateReply lateReply;

		public Integer closedAt() {
			return closedAt;
		}

		/** Người gửi đã khép cuộc: tin sau đó chỉ hiện "Đã xem", không gọi AI đóng vai. */
		public boolean busy() {
			return closedAt != null;
		}

		public void close(int minute) {
			if (closedAt == null) {
				closedAt = minute;
			}
		}

		/** Người gửi nhắn lại vì một hậu quả: cuộc mở lại để người chơi trả lời. */
		public void reopen(String roleNote) {
			closedAt = null;
			lateReply = null;
			status = Status.OPEN;
			if (roleNote != null) {
				roleNotes.add(roleNote);
			}
		}

		private final List<String> roleNotes = new ArrayList<>();

		/** Hoàn cảnh thêm cho AI đóng vai (hậu quả gửi vào cuộc có sẵn). */
		public List<String> roleNotes() {
			return Collections.unmodifiableList(roleNotes);
		}

		public LateReply lateReply() {
			return lateReply;
		}

		public void scheduleLateReply(LateReply reply) {
			lateReply = reply;
		}

		public void clearLateReply() {
			lateReply = null;
		}

		public List<Message> messages() {
			return Collections.unmodifiableList(messages);
		}

		public void addMessage(Author author, String text, int minute, String attachment) {
			messages.add(new Message(author, text, minute, attachment));
		}

		public void addIntent(int messageIndex, String intent) {
			intents.put(messageIndex, intent);
		}

		public java.util.Map<Integer, String> intents() {
			return java.util.Collections.unmodifiableMap(intents);
		}

		/** @param messageIndex vị trí tin đầu tiên thể hiện thủ đoạn này (để biên bản đánh dấu) */
		public void markSignShown(String sign, int messageIndex) {
			shownSigns.add(sign);
			signAt.putIfAbsent(sign, messageIndex);
		}

		/** Thủ đoạn đã thể hiện, kèm vị trí tin đầu tiên thể hiện nó. */
		public java.util.Map<String, Integer> signAt() {
			return java.util.Collections.unmodifiableMap(signAt);
		}

		public java.util.Set<String> shownSigns() {
			return java.util.Collections.unmodifiableSet(shownSigns);
		}

		/** Thẻ thông tin chuyển khoản do người gửi đưa ra, tách khỏi lời thoại. */
		public void addPaymentCard(String actionCode, int minute) {
			messages.add(new Message(Author.SENDER, "", minute, null, actionCode));
		}

		/** Số tin người chơi đã gửi trong cuộc này. */
		public int turns() {
			return turns;
		}

		public void incrementTurns() {
			turns++;
		}

		/** Số lần người chơi từ chối hoặc buộc tội. */
		public int nagsSent() {
			return nagsSent;
		}

		public void incrementNagsSent() {
			nagsSent++;
		}

		public boolean deadlinePassed() {
			return deadlinePassed;
		}

		public void markDeadlinePassed() {
			deadlinePassed = true;
		}

		public int refusals() {
			return refusals;
		}

		public void incrementRefusals() {
			refusals++;
		}

		public boolean moneyTaken() {
			return moneyTaken;
		}

		public long moneyLost() {
			return moneyLost;
		}

		public void recordMoneyLost(long amount) {
			moneyTaken = true;
			moneyLost += amount;
		}

		public boolean otpSent() {
			return otpSent;
		}

		public void markOtpSent() {
			otpSent = true;
		}

		public boolean attachmentSent() {
			return attachmentSent;
		}

		public void markAttachmentSent() {
			attachmentSent = true;
		}

		/** Hành động người chơi đã thấy nút bấm. */
		public Set<String> unlockedActions() {
			return Collections.unmodifiableSet(unlockedActions);
		}

		public void unlockAction(String code) {
			unlockedActions.add(code);
		}

		public Set<String> doneActions() {
			return Collections.unmodifiableSet(doneActions);
		}

		public void markActionDone(String code) {
			doneActions.add(code);
		}
	}
}
