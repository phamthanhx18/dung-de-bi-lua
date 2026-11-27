package vn.dungdebilua.roleplay;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import vn.dungdebilua.game.FactValue;
import vn.dungdebilua.game.FactView;
import vn.dungdebilua.game.GameSetup;
import vn.dungdebilua.game.GameSetup.ConversationSetup;
import vn.dungdebilua.llm.LlmClient;
import vn.dungdebilua.llm.LlmProperties;
import vn.dungdebilua.llm.LlmRequest;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.Scenarios;
import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.DayScenario.RoleProfile;
import vn.dungdebilua.session.GameSession;
import vn.dungdebilua.session.GameSession.Author;

/** AI đóng vai người gửi. Ném LlmException nếu mọi nhà cung cấp đều lỗi. */
@Service
public class RoleplayService {

	private static final Logger log = LoggerFactory.getLogger(RoleplayService.class);

	private static final double TEMPERATURE = 0.8;
	private static final int MAX_BUBBLES = 3;
	private static final int MAX_BUBBLE_LENGTH = 500;
	/** Giá trị ngắn hơn mức này dễ trùng ngẫu nhiên nên không dùng để dò lộ dữ kiện. */
	private static final int MIN_SECRET_LENGTH = 4;
	private static final String GENERIC_FALLBACK = "Chuyện đó để nói sau đi.";

	private final LlmClient llm;
	private final int maxTokens;
	private final Scenarios scenarios;

	/** Kịch bản của nhân vật trong ván đang xử lý. */
	private DayScenario scenario() {
		return scenarios.current();
	}

	public RoleplayService(@Qualifier("roleplayLlm") LlmClient llm, LlmProperties properties, Scenarios scenarios) {
		this.llm = llm;
		this.maxTokens = properties.roleplay().maxTokens();
		this.scenarios = scenarios;
	}

	/**
	 * Sinh câu trả lời của người gửi cho tin mới của người chơi.
	 *
	 * @param history   các tin đã có trong cuộc, chưa gồm tin mới
	 * @param turn      thứ tự tin của người chơi trong cuộc này, bắt đầu từ 1
	 * @param situation ghi chú do code quyết định cho riêng lượt này
	 * @return 1 đến 3 tin nhắn
	 */
	/**
	 * Lời đáp của người gửi: các bong bóng gửi cho người chơi, và (chỉ kẻ lừa) ý đồ ẩn cùng các mã thủ đoạn vừa thể
	 * hiện. Hai thứ sau không bao giờ ra trình duyệt trong lúc chơi.
	 */
	public record Reply(List<String> bubbles, String intent, Set<String> signs) {

		public static Reply of(List<String> bubbles) {
			return new Reply(bubbles, null, Set.of());
		}
	}

	public Reply reply(GameSetup game, Conversation conversation, List<GameSession.Message> history,
			String newMessage, int turn, List<String> situation) {
		return reply(game, conversation, history, newMessage, turn, situation,
				PromptDay.plain(scenario().context().weekday()));
	}

	public Reply reply(GameSetup game, Conversation conversation, List<GameSession.Message> history,
			String newMessage, int turn, List<String> situation, PromptDay day) {
		String system = RoleplayPrompt.build(scenario(), game, conversation, turn, situation, day);
		LlmRequest request = new LlmRequest(system, toLlmMessages(history, newMessage), TEMPERATURE, maxTokens,
				null, null);

		// Người thật còn cầm máy thì biết hết, không có gì phải giấu.
		Set<String> secrets = day.actAsReal() ? Set.of() : hiddenTruths(game, conversation);
		for (int attempt = 1; attempt <= 2; attempt++) {
			String raw = llm.complete(request);
			List<String> bubbles = splitBubbles(raw);
			if (!bubbles.isEmpty() && !leaks(bubbles, secrets) && !breaksCharacter(bubbles)) {
				return parseMeta(raw, bubbles);
			}
			log.warn("Câu trả lời của vai {} bị loại (rỗng, thoát vai, hoặc lộ dữ kiện kẻ lừa không được biết), lần {}",
					conversation.code(), attempt);
		}
		return Reply.of(List.of(fallbackLine(game, conversation, turn)));
	}

	/** Đọc dòng ghi chú ẩn "# Ý đồ: … | Dấu hiệu: A, B" (nếu có). */
	public static Reply parseMeta(String raw, List<String> bubbles) {
		String intent = null;
		Set<String> signs = new LinkedHashSet<>();
		for (String line : raw.split("\\R")) {
			String text = line.strip();
			if (!text.startsWith(RoleplayPrompt.META_PREFIX)) {
				continue;
			}
			text = text.substring(RoleplayPrompt.META_PREFIX.length()).strip();
			int bar = text.indexOf('|');
			String intentPart = bar < 0 ? text : text.substring(0, bar);
			String signPart = bar < 0 ? "" : text.substring(bar + 1);
			intentPart = intentPart.strip();
			if (intentPart.startsWith(RoleplayPrompt.META_INTENT)) {
				intentPart = intentPart.substring(RoleplayPrompt.META_INTENT.length()).strip();
			}
			if (!intentPart.isEmpty()) {
				intent = intentPart.length() > MAX_BUBBLE_LENGTH ? intentPart.substring(0, MAX_BUBBLE_LENGTH) : intentPart;
			}
			signPart = signPart.strip();
			if (signPart.startsWith(RoleplayPrompt.META_SIGNS)) {
				signPart = signPart.substring(RoleplayPrompt.META_SIGNS.length());
			}
			for (String code : signPart.split("[,\\s]+")) {
				String clean = code.replaceAll("[\\[\\]]", "").strip();
				if (!clean.isEmpty() && !clean.equalsIgnoreCase(RoleplayPrompt.META_NONE)) {
					signs.add(clean);
				}
			}
		}
		return new Reply(bubbles, intent, Set.copyOf(signs));
	}

	/**
	 * Lời đáp của một người thật khi Khang tới gặp trực tiếp. Người thật biết mọi sự thật liên quan
	 * nên không cần lọc lộ dữ kiện.
	 *
	 * @param history lời qua lại trước đó, chưa gồm câu mới
	 */
	public List<String> talk(GameSetup game, Conversation conversation, DayScenario.Person person, String placeName,
			List<GameSession.Message> history, String newMessage) {
		return talk(game, conversation, person, placeName, history, newMessage, scenario().context().weekday(), true);
	}

	/** @param involved cuộc trò chuyện của người này có trong ngày đang chơi */
	public List<String> talk(GameSetup game, Conversation conversation, DayScenario.Person person, String placeName,
			List<GameSession.Message> history, String newMessage, String weekday, boolean involved) {
		String system = RoleplayPrompt.buildInPerson(scenario(), game, conversation, person, placeName, weekday,
				involved);
		LlmRequest request = new LlmRequest(system, toLlmMessages(history, newMessage), TEMPERATURE, maxTokens,
				null, null);
		for (int attempt = 1; attempt <= 2; attempt++) {
			List<String> bubbles = splitBubbles(llm.complete(request));
			if (!bubbles.isEmpty() && !breaksCharacter(bubbles)) {
				return bubbles;
			}
			log.warn("Lời đáp của {} bị loại (rỗng hoặc thoát vai), lần {}", person.code(), attempt);
		}
		return List.of(GENERIC_FALLBACK);
	}

	private static List<LlmRequest.Message> toLlmMessages(List<GameSession.Message> history, String newMessage) {
		List<LlmRequest.Message> messages = new ArrayList<>();
		for (GameSession.Message m : history) {
			if (m.author() == Author.SYSTEM) {
				continue;
			}
			boolean fromUser = m.author() == Author.PLAYER;
			int last = messages.size() - 1;
			if (last >= 0 && messages.get(last).fromUser() == fromUser) {
				// Gộp các tin liên tiếp của cùng một bên, vì API đòi hai bên nói xen kẽ.
				messages.set(last, new LlmRequest.Message(fromUser, messages.get(last).content() + "\n" + m.text()));
			}
			else {
				messages.add(new LlmRequest.Message(fromUser, m.text()));
			}
		}
		messages.add(new LlmRequest.Message(true, newMessage));
		return messages;
	}

	public static List<String> splitBubbles(String raw) {
		List<String> bubbles = new ArrayList<>();
		for (String line : raw.split("\\R")) {
			String text = line.strip();
			// Dòng ghi chú ẩn của kẻ lừa không phải tin nhắn.
			if (text.isEmpty() || text.startsWith(RoleplayPrompt.META_PREFIX)) {
				continue;
			}
			if (text.length() > MAX_BUBBLE_LENGTH) {
				text = text.substring(0, MAX_BUBBLE_LENGTH);
			}
			bubbles.add(text);
			if (bubbles.size() == MAX_BUBBLES) {
				break;
			}
		}
		return bubbles;
	}

	/**
	 * Những chuỗi sự thật mà kẻ lừa không được biết. Nếu AI vô tình bịa trúng một trong số này
	 * thì đường kiểm chứng tương ứng sẽ hỏng, nên câu trả lời đó phải bị loại.
	 */
	private static Set<String> hiddenTruths(GameSetup game, Conversation conversation) {
		ConversationSetup setup = game.conversation(conversation.code());
		Set<String> secrets = new HashSet<>();
		if (!setup.scam()) {
			return secrets;
		}
		Set<String> visible = new HashSet<>();
		game.roleView(conversation.code()).values().values().forEach(v -> visible.add(searchable(v)));
		for (String code : conversation.relatedFacts()) {
			FactValue value = game.truth().get(code);
			if (value == null || setup.knownFacts().contains(code)) {
				continue;
			}
			String text = searchable(value);
			if (text.length() >= MIN_SECRET_LENGTH && !visible.contains(text)) {
				secrets.add(text);
			}
		}
		return secrets;
	}

	private static String searchable(FactValue value) {
		String text = switch (value) {
			case FactValue.Account account -> account.number();
			case FactValue.Text t -> t.value();
			case FactValue.Bool b -> "";
		};
		return text.toLowerCase(Locale.ROOT);
	}

	/**
	 * Câu AI tự nói bằng giọng của nó thay vì giọng nhân vật: từ chối đóng vai, tự cảnh báo lừa đảo, khuyên đi xác
	 * minh, nhắc tới trò chơi. Câu như vậy vừa phá vai vừa lộ đáp án (thường chỉ vai kẻ lừa mới khiến AI từ chối),
	 * nên coi như hỏng và gọi lại; hỏng hai lần thì dùng câu mẫu trong kịch bản.
	 */
	static boolean breaksCharacter(List<String> bubbles) {
		String all = String.join("\n", bubbles).toLowerCase(Locale.ROOT).replace('’', '\'');
		return OUT_OF_CHARACTER.stream().anyMatch(all::contains);
	}

	private static final List<String> OUT_OF_CHARACTER = List.of(
			"không thể bịa", "không thể giúp bạn", "không thể hỗ trợ", "không thể tiếp tục", "không thể đóng vai",
			"không thể thuyết phục", "dấu hiệu đáng ngờ", "dấu hiệu lừa đảo", "hãy xác minh", "qua kênh khác",
			"đóng vai", "nhập vai", "trò chơi", "mô hình ngôn ngữ", "trợ lý ai", "as an ai", "i can't", "i cannot",
			"i'm sorry");

	private static boolean leaks(List<String> bubbles, Set<String> secrets) {
		String all = String.join("\n", bubbles).toLowerCase(Locale.ROOT);
		return secrets.stream().anyMatch(all::contains);
	}

	/** Câu dự phòng lấy từ mẫu tin trong kịch bản, dùng khi AI hai lần liền trả lời không dùng được. */
	private static String fallbackLine(GameSetup game, Conversation conversation, int turn) {
		boolean scam = game.conversation(conversation.code()).scam();
		RoleProfile profile = scam ? conversation.versions().scam() : conversation.versions().real();
		FactView view = RoleplayPrompt.promptView(game, conversation);
		List<String> samples = RoleplayPrompt.currentSamples(profile, view, scam, turn);
		return samples.isEmpty() ? GENERIC_FALLBACK : samples.get(0);
	}
}
