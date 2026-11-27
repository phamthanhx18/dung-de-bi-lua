package vn.dungdebilua.game;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scenario.DayScenario.RoleProfile;

/**
 * Một ván chơi đã sinh theo seed: phần bất biến, quyết định xong trước khi người chơi gõ tin đầu tiên.
 * Toàn bộ là sự thật ẩn, chỉ sống ở backend.
 *
 * @param seed          seed người gọi đưa vào
 * @param attempt       số lần phải sinh lại vì vi phạm ràng buộc (0 là được ngay)
 * @param truth         "sự thật của ngày": mã dữ kiện → giá trị
 * @param absentFacts   dữ kiện không tồn tại trong ván này (điều kiện ton_tai_khi không thỏa)
 * @param conversations theo đúng thứ tự trong kịch bản
 */
public record GameSetup(long seed, int attempt, Map<String, FactValue> truth, Set<String> absentFacts,
		Map<String, ConversationSetup> conversations) {

	/**
	 * @param scam         cuộc này đang chạy bản lừa
	 * @param ownValues    giá trị riêng của bản đang chạy (TK_LUA, LINK_LUA, OTP...)
	 * @param knownFacts   dữ kiện thật mà kẻ lừa biết; rỗng nếu là người thật (người thật biết hết)
	 * @param wrongGuesses dữ kiện kẻ lừa không biết → giá trị sai để nói ra khi bị hỏi, bảo đảm khác sự thật
	 * @param signs        bản lừa: 3 đến 4 mã đã rút; bản thật: các mã được phép xuất hiện
	 * @param actions      mã các hành động dùng được trong ván này
	 * @param openPaths    bản lừa: mã các đường kiểm chứng chắc chắn còn mở, luôn khác rỗng
	 * @param definition   cuộc trò chuyện theo kịch bản đã chọn (kich_ban đã bung); mọi đoạn code trong ván đọc từ đây
	 * @param openWays     mã các cach_kiem_chung còn mở hôm nay (1 đến 2, cộng các cách luôn mở); rỗng với cuộc
	 *                     không chấm điểm
	 * @param misleadingWay mã cách kiểm chứng hôm nay cho kết quả sai hướng (bằng chứng mâu thuẫn); null nếu không có
	 */
	public record ConversationSetup(String code, boolean scam, Map<String, FactValue> ownValues,
			Set<String> knownFacts, Map<String, FactValue> wrongGuesses, List<String> signs, List<String> actions,
			List<String> openPaths, Conversation definition, List<String> openWays, String misleadingWay) {

		public String story() {
			return definition.storyCode();
		}

		/** Hồ sơ vai của bản đang chạy. */
		public RoleProfile profile() {
			return scam ? definition.versions().scam() : definition.versions().real();
		}
	}

	/** Cuộc trò chuyện theo kịch bản của ván này. */
	public Conversation definition(String code) {
		return conversation(code).definition();
	}

	/** Mọi cuộc trò chuyện theo kịch bản của ván, theo thứ tự trong file. */
	public List<Conversation> definitions() {
		return conversations.values().stream().map(ConversationSetup::definition).toList();
	}

	public long scamCount() {
		return conversations.values().stream().filter(ConversationSetup::scam).count();
	}

	/** View của trò chơi (kết quả công cụ, biên bản): toàn bộ sự thật cộng giá trị riêng của bản đang chạy. */
	public FactView toolView(String conversationCode) {
		Map<String, FactValue> values = new LinkedHashMap<>(truth);
		values.putAll(conversation(conversationCode).ownValues());
		return new FactView(values, absentFacts);
	}

	/** View của vai diễn: người thật thấy mọi sự thật, kẻ lừa chỉ thấy giá trị riêng và phần mình biết. */
	public FactView roleView(String conversationCode) {
		ConversationSetup c = conversation(conversationCode);
		if (!c.scam()) {
			return toolView(conversationCode);
		}
		Map<String, FactValue> values = new LinkedHashMap<>(c.ownValues());
		c.knownFacts().forEach(code -> values.put(code, truth.get(code)));
		return new FactView(values, Set.of());
	}

	/** Điều kiện kiểu {"ME_GUI_DO": true} có khớp với sự thật của ván này không. null nghĩa là không có điều kiện. */
	public boolean matches(Map<String, Boolean> condition) {
		return matches(condition, truth);
	}

	static boolean matches(Map<String, Boolean> condition, Map<String, FactValue> truth) {
		if (condition == null) {
			return true;
		}
		return condition.entrySet().stream()
				.allMatch(e -> new FactValue.Bool(e.getValue()).equals(truth.get(e.getKey())));
	}

	public ConversationSetup conversation(String code) {
		ConversationSetup c = conversations.get(code);
		if (c == null) {
			throw new IllegalArgumentException("Không có cuộc trò chuyện " + code);
		}
		return c;
	}
}
