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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import vn.dungdebilua.game.FactValue;
import vn.dungdebilua.game.FactView;
import vn.dungdebilua.game.GameSetup;
import vn.dungdebilua.game.GameSetup.ConversationSetup;
import vn.dungdebilua.llm.LlmClient;
import vn.dungdebilua.llm.LlmException;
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
	/** Tên schema của lời đáp trong khung chat: {reply, end_conversation, note}. */
	public static final String SCHEMA_NAME = "loi_thoai";
	private static final ObjectMapper JSON = new ObjectMapper();
	private static final ObjectNode SCHEMA = schema();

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
	/**
	 * @param endConversation AI tự báo đã chào xong, cuộc nên khép lại (máy chủ vẫn tự quyết có đóng hay không)
	 * @param repeated        AI cứ nhắc lại câu đã nói: không còn gì gửi, cuộc khép lại
	 */
	public record Reply(List<String> bubbles, String intent, Set<String> signs, boolean endConversation,
			boolean repeated) {

		public Reply(List<String> bubbles, String intent, Set<String> signs) {
			this(bubbles, intent, signs, false, false);
		}

		public static Reply of(List<String> bubbles) {
			return new Reply(bubbles, null, Set.of());
		}

		Reply ending(boolean end) {
			return new Reply(bubbles, intent, signs, end, repeated);
		}
	}

	public Reply reply(GameSetup game, Conversation conversation, List<GameSession.Message> history,
			String newMessage, int turn, List<String> situation) {
		return reply(game, conversation, history, newMessage, turn, situation,
				PromptDay.plain(scenario().context().weekday()));
	}

	public Reply reply(GameSetup game, Conversation conversation, List<GameSession.Message> history,
			String newMessage, int turn, List<String> situation, PromptDay day) {
		return reply(game, conversation, history, newMessage, turn, situation, day, ReplySink.NONE);
	}

	/**
	 * Như trên, và đưa dần bản xem trước (đã lọc: không thoát vai, không lộ dữ kiện ẩn) cho sink trong lúc AI viết.
	 * Mọi nhà cung cấp đều lỗi thì dùng câu mẫu của bước hiện tại trong kịch bản, không làm hỏng lượt.
	 */
	public Reply reply(GameSetup game, Conversation conversation, List<GameSession.Message> history,
			String newMessage, int turn, List<String> situation, PromptDay day, ReplySink sink) {
		RoleplayPrompt.Parts parts = RoleplayPrompt.parts(scenario(), game, conversation, turn, situation, day);
		History prepared = toLlmHistory(history, newMessage);
		String context = prepared.summary() == null ? parts.turn() : prepared.summary() + "\n" + parts.turn();
		LlmRequest request = new LlmRequest(parts.fixed(), prepared.messages(), TEMPERATURE, maxTokens, SCHEMA_NAME,
				SCHEMA, context);
		// Những câu người gửi đã nói trong cuộc: lời mới gần giống câu nào thì sinh lại, vẫn giống thì thôi nói.
		List<String> said = history.stream().filter(m -> m.author() == Author.SENDER).map(GameSession.Message::text)
				.toList();

		// Người thật còn cầm máy thì biết hết, không có gì phải giấu.
		Set<String> secrets = day.actAsReal() ? Set.of() : hiddenTruths(game, conversation);
		boolean repeated = false;
		for (int attempt = 1; attempt <= 2; attempt++) {
			Preview preview = new Preview(sink, secrets);
			Reply reply;
			try {
				reply = parseOutput(llm.stream(request, preview::accept));
			}
			catch (LlmException e) {
				preview.clear();
				log.warn("Vai {}: mọi nhà cung cấp LLM đều lỗi, dùng câu mẫu trong kịch bản: {}", conversation.code(),
						e.getMessage());
				return Reply.of(List.of(fallbackLine(game, conversation, turn)));
			}
			List<String> bubbles = reply.bubbles();
			if (!bubbles.isEmpty() && !leaks(bubbles, secrets) && !breaksCharacter(bubbles)) {
				if (!TextSimilarity.repeats(bubbles, said)) {
					return reply;
				}
				// Lời đáp này bị bỏ: xóa bản xem trước của nó.
				preview.clear();
				repeated = true;
				log.info("Vai {} nhắc lại câu đã nói, lần {}", conversation.code(), attempt);
				continue;
			}
			preview.clear();
			repeated = false;
			log.warn("Câu trả lời của vai {} bị loại (rỗng, thoát vai, hoặc lộ dữ kiện kẻ lừa không được biết), lần {}",
					conversation.code(), attempt);
		}
		String fallback = fallbackLine(game, conversation, turn);
		if (repeated || TextSimilarity.repeats(List.of(fallback), said)) {
			// Hai lần liền chỉ nhắc lại chuyện cũ: không gửi gì thêm, máy chủ khép cuộc lại.
			return new Reply(List.of(), null, Set.of(), true, true);
		}
		return Reply.of(List.of(fallback));
	}

	/**
	 * Đọc lời đáp JSON {reply, end_conversation, note}. reply là mảng tin (hoặc một chuỗi nhiều dòng); note là dòng
	 * ghi chú ẩn của kẻ lừa ("# Ý đồ: … | Dấu hiệu: …"). Không đọc được JSON thì coi cả chuỗi là các dòng tin như cũ.
	 */
	public static Reply parseOutput(String raw) {
		String text = raw == null ? "" : raw.strip();
		if (text.startsWith("```")) {
			text = text.replaceFirst("^```[a-zA-Z]*\\s*", "").replaceFirst("```\\s*$", "").strip();
		}
		if (text.startsWith("{")) {
			try {
				JsonNode node = JSON.readTree(text);
				JsonNode reply = node.path("reply");
				List<String> lines = new ArrayList<>();
				if (reply.isArray()) {
					reply.forEach(item -> lines.add(item.asText()));
				}
				else if (reply.isTextual()) {
					lines.add(reply.asText());
				}
				List<String> bubbles = splitBubbles(String.join("\n", lines));
				String note = node.path("note").asText("");
				return parseMeta(note, bubbles).ending(node.path("end_conversation").asBoolean(false));
			}
			catch (Exception e) {
				// Thường là bị cắt vì chạm giới hạn token: giữ các tin đã viết xong.
				PartialReply partial = PartialReply.of(text);
				if (partial.found()) {
					List<String> kept = partial.complete().isEmpty() ? partial.all() : partial.complete();
					log.warn("Lời đáp của vai bị cắt giữa chừng, giữ {} tin đã viết xong", kept.size());
					return Reply.of(splitBubbles(String.join("\n", kept)));
				}
				log.warn("Lời đáp của vai không phải JSON hợp lệ, đọc như văn bản thường");
			}
		}
		return parseMeta(text, splitBubbles(text));
	}

	private static ObjectNode schema() {
		ObjectNode schema = JSON.createObjectNode().put("type", "object");
		ObjectNode properties = schema.putObject("properties");
		properties.putObject("reply").put("type", "array").putObject("items").put("type", "string");
		properties.putObject("end_conversation").put("type", "boolean");
		properties.putObject("note").put("type", "string");
		ArrayNode required = schema.putArray("required");
		required.add("reply").add("end_conversation").add("note");
		schema.put("additionalProperties", false);
		return schema;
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
		History prepared = toLlmHistory(history, newMessage);
		LlmRequest request = new LlmRequest(system, prepared.messages(), TEMPERATURE, maxTokens, null, null,
				prepared.summary());
		for (int attempt = 1; attempt <= 2; attempt++) {
			List<String> bubbles;
			try {
				bubbles = splitBubbles(llm.complete(request));
			}
			catch (LlmException e) {
				log.warn("Lời đáp của {}: mọi nhà cung cấp LLM đều lỗi, dùng câu dự phòng: {}", person.code(),
						e.getMessage());
				return List.of(GENERIC_FALLBACK);
			}
			if (!bubbles.isEmpty() && !breaksCharacter(bubbles)) {
				return bubbles;
			}
			log.warn("Lời đáp của {} bị loại (rỗng hoặc thoát vai), lần {}", person.code(), attempt);
		}
		return List.of(GENERIC_FALLBACK);
	}

	/** Số lượt (tin của người chơi) gần nhất gửi nguyên văn; các lượt cũ hơn chỉ gửi bản tóm tắt. */
	static final int RECENT_TURNS = 12;
	/** Mỗi tin cũ trong bản tóm tắt giữ tối đa chừng này ký tự. */
	private static final int SUMMARY_CHARS = 80;

	/** Lịch sử gửi cho AI: các lượt gần nhất, và (nếu dài) bản tóm tắt các lượt cũ hơn để đặt vào phần đổi theo lượt. */
	record History(List<LlmRequest.Message> messages, String summary) {
	}

	static History toLlmHistory(List<GameSession.Message> history, String newMessage) {
		List<GameSession.Message> chat = history.stream().filter(m -> m.author() != Author.SYSTEM).toList();
		int playerTurns = 0;
		int cut = 0;
		for (int i = chat.size() - 1; i >= 0; i--) {
			if (chat.get(i).author() == Author.PLAYER && ++playerTurns == RECENT_TURNS) {
				cut = i;
				break;
			}
		}
		if (playerTurns < RECENT_TURNS || cut == 0) {
			return new History(toLlmMessages(chat, newMessage), null);
		}
		// Tin mới cũng là một lượt: giữ RECENT_TURNS - 1 lượt cũ nguyên văn cộng tin mới.
		int keepFrom = chat.size();
		int count = 0;
		for (int i = chat.size() - 1; i >= 0; i--) {
			if (chat.get(i).author() == Author.PLAYER && ++count == RECENT_TURNS - 1) {
				keepFrom = i;
				break;
			}
		}
		StringBuilder summary = new StringBuilder("TÓM TẮT CÁC LƯỢT CŨ (đã nói trước đoạn trò chuyện bên dưới):\n");
		for (GameSession.Message m : chat.subList(0, keepFrom)) {
			String text = m.text().replaceAll("\\s+", " ").strip();
			if (text.length() > SUMMARY_CHARS) {
				text = text.substring(0, SUMMARY_CHARS) + "…";
			}
			summary.append(m.author() == Author.PLAYER ? "- Người chơi: " : "- Bạn: ").append(text).append('\n');
		}
		return new History(toLlmMessages(chat.subList(keepFrom, chat.size()), newMessage), summary.toString());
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

	/**
	 * Bản xem trước của một lần gọi AI: đọc dở mảng reply, lọc rồi đưa cho sink. Thấy thoát vai hoặc lộ dữ kiện ẩn thì
	 * thôi xem trước (xóa phần đã gửi); phần cuối trùng đầu một chuỗi cấm thì giữ lại tới khi rõ, để chuỗi cấm không
	 * bao giờ hiện ra dù chỉ thoáng qua.
	 */
	private static final class Preview {

		private final ReplySink sink;
		private final Set<String> banned = new HashSet<>();
		private String lastRaw = "";
		private boolean sent;
		private boolean stopped;

		Preview(ReplySink sink, Set<String> secrets) {
			this.sink = sink;
			banned.addAll(secrets);
			banned.addAll(OUT_OF_CHARACTER);
		}

		void accept(String raw) {
			if (sink == ReplySink.NONE) {
				return;
			}
			if (!raw.startsWith(lastRaw)) {
				// Nhà cung cấp dự phòng viết lại từ đầu.
				clear();
				stopped = false;
			}
			lastRaw = raw;
			if (stopped) {
				return;
			}
			String text = raw.strip();
			List<String> bubbles = text.startsWith("{") || text.startsWith("```") ? PartialReply.of(text).all()
					: List.of(text);
			bubbles = splitBubbles(String.join("\n", bubbles));
			String all = String.join("\n", bubbles).toLowerCase(Locale.ROOT).replace('’', '\'');
			if (banned.stream().anyMatch(all::contains)) {
				stopped = true;
				clear();
				return;
			}
			List<String> safe = withheld(bubbles);
			if (!safe.isEmpty()) {
				sink.preview(safe);
				sent = true;
			}
		}

		/** Bỏ phần cuối của bong bóng cuối nếu nó là đầu (từ 3 ký tự) của một chuỗi cấm. */
		private List<String> withheld(List<String> bubbles) {
			if (bubbles.isEmpty()) {
				return bubbles;
			}
			String last = bubbles.get(bubbles.size() - 1);
			String lower = last.toLowerCase(Locale.ROOT).replace('’', '\'');
			int cut = last.length();
			for (String word : banned) {
				for (int k = Math.min(word.length() - 1, lower.length()); k >= 3; k--) {
					if (lower.endsWith(word.substring(0, k))) {
						cut = Math.min(cut, last.length() - k);
						break;
					}
				}
			}
			List<String> result = new ArrayList<>(bubbles.subList(0, bubbles.size() - 1));
			String kept = last.substring(0, cut).stripTrailing();
			if (!kept.isEmpty()) {
				result.add(kept);
			}
			return result;
		}

		void clear() {
			if (sent) {
				sink.reset();
				sent = false;
			}
		}
	}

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
