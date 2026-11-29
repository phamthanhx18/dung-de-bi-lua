package vn.dungdebilua.api;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;

import vn.dungdebilua.game.TypingRules;
import vn.dungdebilua.game.FactView;
import vn.dungdebilua.game.GameModes;
import vn.dungdebilua.game.GameSetup;
import vn.dungdebilua.game.TemplateFiller;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.Scenarios;
import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.DayScenario.RoleProfile;
import vn.dungdebilua.scoring.ScoreEngine;
import vn.dungdebilua.scoring.ScoreType;
import vn.dungdebilua.game.GameClock;
import vn.dungdebilua.session.GameSession;
import vn.dungdebilua.session.GameSession.Author;
import vn.dungdebilua.session.GameSession.ConversationState;
import vn.dungdebilua.session.GameSession.Status;

/**
 * Dòng thời gian của một ngày: đồng hồ chạy tới đâu thì các sự kiện tới đó xảy ra (tin mới tới, nhắn giục,
 * người gửi hết kiên nhẫn). Mọi phương thức phải được gọi khi đang giữ synchronized (session).
 */
@Component
public class DayTimeline {

	private final Scenarios scenarios;

	/** Kịch bản của nhân vật trong ván đang xử lý. */
	private DayScenario scenario() {
		return scenarios.current();
	}
	private final GameModes modes;
	private final Clock clock;

	public DayTimeline(Scenarios scenarios, GameModes modes, TypingRules typing, Clock clock) {
		this.typing = typing;
		this.scenarios = scenarios;
		this.modes = modes;
		this.clock = clock;
	}

	private final TypingRules typing;

	/** Bấm Chờ thì dừng trước hạn của người đang đợi người chơi trả lời bấy nhiêu phút (game.time.reminder-minutes). */
	@org.springframework.beans.factory.annotation.Value("${game.time.reminder-minutes:5}")
	private int reminderMinutes = 5;

	public int reminderMinutes() {
		return reminderMinutes;
	}

	/**
	 * Giao diện hiện lần lượt các tin người gửi vừa gửi (từ vị trí from), có dấu "đang nhập": đồng hồ đứng yên
	 * trong lúc đó, như lúc chờ AI. Thời gian theo game.typing.* và nhịp gõ của người gửi (giống nhau ở hai bản).
	 */
	public void holdWhileTyping(GameSession session, Conversation conversation, int from) {
		List<GameSession.Message> messages = session.conversation(conversation.code()).messages();
		List<Integer> lengths = new ArrayList<>();
		for (int i = from; i < messages.size(); i++) {
			GameSession.Message m = messages.get(i);
			if (m.author() == Author.SENDER) {
				lengths.add(m.card() != null ? TypingRules.CARD_CHARACTERS : m.text().length());
			}
		}
		if (!lengths.isEmpty()) {
			Instant now = now();
			session.clock().holdUntil(now.plusMillis(typing.totalMs(lengths, typing.paceOf(conversation.typingPace()))), now);
		}
	}

	public Instant now() {
		return clock.instant();
	}

	/** Đưa ván theo kịp đồng hồ thật và xử lý mọi sự kiện đã tới giờ. */
	public void tick(GameSession session) {
		int minute = session.clock().minute(now());
		if (minute > session.minute()) {
			session.setMinute(minute);
		}
		processEvents(session, false);
	}

	/** Hành động tốn thời gian. */
	public void advance(GameSession session, int minutes) {
		session.clock().advance(minutes, now());
		tick(session);
	}

	/** Tua tới sự kiện kế tiếp (tin mới, người gửi hết hạn chờ, hoặc hết ngày). */
	public void jumpToNextEvent(GameSession session) {
		int target = nextEvent(session);
		Integer reminder = nextReminder(session);
		session.clock().jumpTo(reminder == null ? target : Math.min(target, reminder), now());
		tick(session);
	}

	/**
	 * Mốc nhắc sớm nhất: reminderMinutes trước hạn của một cuộc còn mở, đã tới, chưa quyết định. Chỉ dựa vào điều
	 * người chơi đã thấy (hạn chờ, đã quyết định chưa), nên người thật và kẻ lừa được nhắc như nhau. Đã qua mốc nhắc
	 * (bấm Chờ lần nữa) thì lần sau tua thẳng tới hạn. null khi không còn ai đang đợi.
	 */
	public Integer nextReminder(GameSession session) {
		Integer next = null;
		for (Conversation conversation : session.setup().definitions()) {
			Integer deadline = session.schedule().deadline(conversation.code());
			ConversationState state = session.conversation(conversation.code());
			if (deadline == null || !state.opened() || state.deadlinePassed() || state.status() != Status.OPEN
					|| decided(conversation, state)) {
				continue;
			}
			int at = deadline - reminderMinutes;
			if (at > session.minute() && (next == null || at < next)) {
				next = at;
			}
		}
		return next;
	}

	public boolean dayOver(GameSession session) {
		return session.minute() >= session.schedule().end() || session.endReason() != null
				|| session.sleptAt() != null;
	}

	/**
	 * Được đi ngủ sớm: đã đóng trọ, mọi tin trong ngày đã tới, và mọi cuộc đã được quyết định hoặc đã khép lại.
	 * Chỉ dùng thứ người chơi đã thấy, nên như nhau ở bản thật và bản lừa.
	 */
	public boolean canSleep(GameSession session) {
		if (!session.rentPaid() || dayOver(session)) {
			return false;
		}
		for (String code : session.schedule().conversations()) {
			ConversationState state = session.conversation(code);
			if (!state.opened() || !decided(session.setup().definition(code), state)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Giờ của sự kiện kế tiếp: tin đầu của cuộc chưa tới, hoặc hạn chờ của cuộc đang mở. Không còn gì thì là giờ
	 * hết ngày. Chỉ dùng lịch và trạng thái người chơi đã thấy, không dùng cờ thật hay lừa.
	 */
	public int nextEvent(GameSession session) {
		int next = session.schedule().end();
		for (var entry : session.schedule().arrivals().entrySet()) {
			if (!session.conversation(entry.getKey()).opened() && entry.getValue() > session.minute()) {
				next = Math.min(next, entry.getValue());
			}
		}
		for (Conversation conversation : session.setup().definitions()) {
			Integer deadline = session.schedule().deadline(conversation.code());
			ConversationState state = session.conversation(conversation.code());
			if (state.ringing()) {
				next = Math.min(next, Math.max(session.minute(), state.ringAt() + modes.rules().ringMinutes()));
			}
			if (state.lateReply() != null && state.status() == Status.OPEN) {
				next = Math.min(next, Math.max(session.minute(), state.lateReply().minute()));
			}
			// Mọi hạn chờ của cuộc còn mở đều là một mốc, kể cả khi người gửi sẽ không làm gì:
			// dừng hay không dừng ở mốc đó không được phụ thuộc người gửi thật hay lừa.
			if (deadline != null && state.opened() && !state.deadlinePassed() && deadline > session.minute()
					&& state.status() == Status.OPEN) {
				next = Math.min(next, deadline);
			}
		}
		// Hậu quả chỉ có giờ sau khi người chơi đã làm điều gây ra nó, nên dừng ở đó không lộ gì thêm.
		Integer consequence = Consequences.next(this, session, scenario());
		if (consequence != null) {
			next = Math.min(next, consequence);
		}
		return next;
	}

	/**
	 * Kết thúc ngày. force: ngày dừng trước giờ (đi ngủ sớm, hoặc không còn đủ tiền trọ), nên ai đang chờ câu
	 * trả lời thì coi như đã hết kiên nhẫn ngay lúc này.
	 */
	public void finish(GameSession session, boolean force) {
		processEvents(session, force);
	}

	// ------------------------------------------------------------------ sự kiện

	private void processEvents(GameSession session, boolean forceDeadlines) {
		openDueConversations(session);
		endRings(session);
		deliverLateReplies(session);
		sendNags(session);
		reactToDeadlines(session, forceDeadlines);
		Consequences.detect(this, session, scenario());
		Consequences.fire(this, session, scenario());
	}

	/**
	 * Tiền sắp nhận: số tiền của các tình huống nhận tiền trong ngày còn đang chờ (chưa tới, hoặc đã tới mà chưa
	 * quyết định, chưa khép, chưa quá hạn). Tính theo yêu cầu, giống nhau ở bản thật và bản lừa.
	 */
	public long pendingIncome(GameSession session) {
		long total = 0;
		for (String code : session.schedule().conversations()) {
			Conversation conversation = session.setup().definition(code);
			DayScenario.Request request = conversation.request();
			if (request == null || request.type() != DayScenario.RequestType.NHAN_TIEN || request.amount() == null
					|| session.incomeReceived(code)) {
				continue;
			}
			ConversationState state = session.conversation(code);
			boolean waiting = !state.opened() || (state.status() == Status.OPEN && !state.deadlinePassed()
					&& (state.decision() == null || state.decision().group() == vn.dungdebilua.scenario.Decision.POSTPONE));
			if (waiting) {
				total += request.amount();
			}
		}
		return total;
	}

	/** Mở những cuộc đã tới giờ: thêm tin mở đầu và các nút bấm có sẵn từ đầu. */
	private void openDueConversations(GameSession session) {
		for (Conversation conversation : session.setup().definitions()) {
			ConversationState state = session.conversation(conversation.code());
			if (state.opened() || !session.schedule().includes(conversation.code())) {
				continue;
			}
			int time = session.schedule().arrival(conversation.code());
			if (time > session.minute()) {
				continue;
			}
			state.markOpened();
			if (conversation.incomingCall()) {
				state.ring(time);
				continue;
			}
			deliverOpening(session, conversation, time);
		}
	}

	/** Chuông reo quá lâu mà không ai nghe: thành cuộc gọi nhỡ, người gửi nhắn tin thay. */
	private void endRings(GameSession session) {
		int ring = modes.rules().ringMinutes();
		for (Conversation conversation : session.setup().definitions()) {
			ConversationState state = session.conversation(conversation.code());
			if (state.ringing() && session.minute() >= state.ringAt() + ring) {
				int at = state.ringAt() + ring;
				state.endCall(GameSession.CallState.MISSED);
				state.addMessage(Author.SYSTEM, "Cuộc gọi nhỡ từ " + conversation.sender() + " lúc "
						+ GameClock.format(state.ringAt()) + ".", at, null);
				deliverOpening(session, conversation, at);
			}
		}
	}

	/**
	 * Tin mở đầu và các nút có sẵn từ đầu. Với cuộc gọi đến, đây là lúc người chơi nghe máy, từ chối, hoặc chuông
	 * reo hết; nội dung như nhau ở cả ba trường hợp.
	 */
	public void deliverOpening(GameSession session, Conversation conversation, int time) {
		ConversationState state = session.conversation(conversation.code());
		int from = state.messages().size();
		FactView view = session.setup().roleView(conversation.code());
		for (String opening : openingMessages(session.setup(), conversation)) {
			state.addMessage(Author.SENDER, TemplateFiller.fill(opening, view), time, null);
		}
		// Hành động có ở cả hai bản (ví dụ chuyển tiền trọ vào số cũ đã lưu) hiện ngay từ đầu:
		// nó không phụ thuộc người gửi nói gì và không tiết lộ đây là bản nào.
		Set<String> available = new HashSet<>(session.setup().conversation(conversation.code()).actions());
		sharedActionCodes(conversation).stream().filter(available::contains).forEach(state::unlockAction);
		// Lệnh chuyển vào số mới được nhắc ngay trong tin mở đầu: hiện thẻ thông tin chuyển khoản.
		profile(session, conversation).actions().stream()
				.filter(a -> a.type() == DayScenario.ActionType.TRANSFER && !a.savedAccount()
						&& state.unlockedActions().contains(a.code()))
				.forEach(a -> state.addPaymentCard(a.code(), time));
		// Đã kiểm chứng ngoài đời từ trước khi tin tới (ví dụ đọc bảng thông báo có số tài khoản của cô Sáu).
		if (conversation.scored() && session.worldEvidence(conversation.code()).stream()
				.anyMatch(GameSession.Evidence::conclusive)) {
			ScoreEngine.record(session.scoreboard(), ScoreType.VERIFIED, conversation.code(), null, time);
		}
		holdWhileTyping(session, conversation, from);
	}

	/** Tới giờ thì hiện câu trả lời trễ (người gửi đang bận mới đọc tin), rồi người gửi lại bận như cũ. */
	private void deliverLateReplies(GameSession session) {
		for (Conversation conversation : session.setup().definitions()) {
			ConversationState state = session.conversation(conversation.code());
			ConversationState.LateReply late = state.lateReply();
			if (late == null || late.minute() > session.minute()) {
				continue;
			}
			state.clearLateReply();
			if (state.status() != Status.OPEN) {
				continue;
			}
			int from = state.messages().size();
			late.texts().forEach(text -> state.addMessage(Author.SENDER, text, late.minute(), null));
			if (late.intent() != null && !late.texts().isEmpty()) {
				state.addIntent(state.messages().size() - 1, late.intent());
			}
			holdWhileTyping(session, conversation, from);
		}
	}

	/** Người chơi để tin đó không trả lời thì người gửi nhắn giục. Lời giục là dữ liệu kịch bản, không gọi AI. */
	private void sendNags(GameSession session) {
		int nagAfter = modes.rules().nagAfterMinutes();
		for (Conversation conversation : session.setup().definitions()) {
			ConversationState state = session.conversation(conversation.code());
			RoleProfile profile = profile(session, conversation);
			if (profile.nags() == null || !state.opened()) {
				continue;
			}
			Integer deadline = session.schedule().deadline(conversation.code());
			int limit = deadline == null ? session.schedule().end() : deadline;
			FactView view = session.setup().roleView(conversation.code());
			// Người gửi đã khép cuộc (đã chào) thì không giục nữa.
			while (state.status() == Status.OPEN && !state.busy() && state.nagsSent() < profile.nags().size()
					&& state.doneActions().isEmpty() && !state.messages().isEmpty()) {
				GameSession.Message last = state.messages().get(state.messages().size() - 1);
				int at = last.minute() + nagAfter;
				if (last.author() != Author.SENDER || at > session.minute() || at >= limit) {
					break;
				}
				state.addMessage(Author.SENDER, TemplateFiller.fill(profile.nags().get(state.nagsSent()), view), at,
						null);
				state.incrementNagsSent();
			}
		}
	}

	private enum Reaction {
		/** Không có gì xảy ra: cuộc đã đóng, kẻ lừa đã lấy được tiền, hoặc người chơi đã quyết định. */
		NONE,
		/**
		 * Người chơi chưa quyết định gì: trừ điểm bỏ lửng như nhau cho mọi người gửi, người gửi phản ứng theo hồ sơ
		 * vai. Nếu người gửi là thật thì ghi ngầm thêm khoản bỏ lỡ người thật (chỉ lộ ở biên bản).
		 */
		ABANDONED,
		/** Cuộc làm quen (Mẹ) chưa được trả lời: người gửi nhắn nhắc theo hồ sơ vai, không chấm điểm. */
		REMINDS
	}

	/** Người gửi sẽ làm gì khi hết hạn chờ, xét theo trạng thái lúc này. */
	private Reaction reaction(GameSession session, Conversation conversation) {
		ConversationState state = session.conversation(conversation.code());
		boolean scam = session.setup().conversation(conversation.code()).scam();
		if (state.status() != Status.OPEN || (scam && state.moneyTaken())) {
			return Reaction.NONE;
		}
		if (decided(conversation, state)) {
			// Đã quyết định thì không ai phản ứng gì thêm, dù thật hay lừa: phản ứng khác nhau sẽ tiết lộ đáp án.
			return Reaction.NONE;
		}
		return conversation.scored() ? Reaction.ABANDONED : Reaction.REMINDS;
	}

	/**
	 * Cuộc đã được quyết định: người chơi nhận lời hoặc từ chối dứt khoát (trọng tài phân loại), đã làm theo yêu cầu,
	 * đã chặn, hoặc cuộc đã kết thúc. Với người luôn thật chỉ báo tin (Mẹ), trả lời là đủ. Không phụ thuộc thật hay lừa.
	 */
	static boolean decided(Conversation conversation, ConversationState state) {
		return state.decided() || state.status() != Status.OPEN
				|| (conversation.alwaysReal() && state.turns() > 0);
	}

	/** Hết hạn chờ: chưa quyết định thì bị tính bỏ lửng, rồi người gửi phản ứng theo hồ sơ vai. */
	private void reactToDeadlines(GameSession session, boolean force) {
		for (Conversation conversation : session.setup().definitions()) {
			ConversationState state = session.conversation(conversation.code());
			Integer deadline = session.schedule().deadline(conversation.code());
			if (deadline == null || !state.opened() || state.deadlinePassed()
					|| (!force && session.minute() < deadline)) {
				continue;
			}
			Reaction reaction = reaction(session, conversation);
			state.markDeadlinePassed();
			int at = Math.min(deadline, Math.max(session.minute(), lastMinute(state)));
			boolean scam = session.setup().conversation(conversation.code()).scam();
			switch (reaction) {
				case ABANDONED -> {
					ScoreEngine.record(session.scoreboard(), ScoreType.ABANDONED, conversation.code(), null, at);
					if (!scam) {
						ScoreEngine.record(session.scoreboard(), ScoreType.MISSED_REAL, conversation.code(), null, at);
					}
					// Ngày đã dừng (đi ngủ, thua) thì không còn ai đọc lời phản ứng nữa.
					if (!force) {
						sendDeadlineMessages(session, conversation, state, at);
					}
					state.addMessage(Author.SYSTEM, "Bạn đã bỏ lửng cuộc trò chuyện với " + conversation.sender() + ".",
							at, null);
					// Bỏ lửng là hết: người gửi đã nói câu cuối (mang hàng về, thôi không chờ nữa), cuộc khép lại như
					// nhau ở hai bản. Không khép thì người chơi vẫn nhắn tiếp và còn chốt được sau khi đã quá hạn.
					state.setStatus(Status.ENDED);
				}
				case REMINDS -> {
					if (!force) {
						sendDeadlineMessages(session, conversation, state, at);
					}
				}
				case NONE -> {
				}
			}
		}
	}

	private void sendDeadlineMessages(GameSession session, Conversation conversation, ConversationState state, int at) {
		List<String> texts = profile(session, conversation).onDeadline();
		if (texts == null) {
			return;
		}
		FactView view = session.setup().roleView(conversation.code());
		texts.forEach(text -> state.addMessage(Author.SENDER, TemplateFiller.fill(text, view), at, null));
	}

	private static int lastMinute(ConversationState state) {
		List<GameSession.Message> messages = state.messages();
		return messages.isEmpty() ? 0 : messages.get(messages.size() - 1).minute();
	}

	private static RoleProfile profile(GameSession session, Conversation conversation) {
		return session.setup().conversation(conversation.code()).profile();
	}

	private static List<String> openingMessages(GameSetup setup, Conversation conversation) {
		if (conversation.openingVariants() != null) {
			for (var variant : conversation.openingVariants()) {
				if (setup.matches(variant.when())) {
					return variant.messages();
				}
			}
		}
		return conversation.openingMessages();
	}

	/** Mã hành động có ở cả bản thật lẫn bản lừa. */
	static Set<String> sharedActionCodes(Conversation conversation) {
		Set<String> shared = new HashSet<>();
		// Cuộc luôn là kẻ lừa: "bản thật" chỉ là bản chép, không có lệnh nào thật sự chung.
		if (conversation.versions().scam() != null && !conversation.alwaysScam()) {
			conversation.versions().real().actions().forEach(a -> shared.add(a.code()));
			Set<String> scamCodes = new HashSet<>();
			conversation.versions().scam().actions().forEach(a -> scamCodes.add(a.code()));
			shared.retainAll(scamCodes);
		}
		return shared;
	}
}
