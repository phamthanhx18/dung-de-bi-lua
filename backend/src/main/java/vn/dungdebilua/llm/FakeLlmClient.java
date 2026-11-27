package vn.dungdebilua.llm;

import java.util.Locale;

/**
 * Nhà cung cấp giả (llm.provider=fake): trả lời cố định để chạy giao diện và test mà không cần khóa API.
 * Trọng tài giả chỉ nhận vài từ khóa đơn giản trong tin của người chơi, đủ để thử các nhóm quyết định:
 * "lừa đảo" là chặn và báo cáo, "không chuyển" / "từ chối" là từ chối, "để sau" / "hẹn" là hẹn lại,
 * "đồng ý" / "chuyển liền" / "nhận liền" là làm theo. Còn lại là hỏi thêm.
 */
public class FakeLlmClient implements LlmClient {

	public static final String REPLY = "Ừ, để mình xem lại rồi nhắn nha.";
	public static final String VERDICT = verdict("HOI_THEM");
	public static final String INTENT = "(AI giả) Giữ cho người chơi tiếp tục nói chuyện.";
	public static final String TEASE = "(AI giả) Bạn bấm Chờ nhiều tới mức đồng hồ cũng muốn xin nghỉ phép.";
	private static final String INTENT_MARKER = "# Ý đồ:";
	private static final String INTENT_LINE = "# Ý đồ: " + INTENT + " | Dấu hiệu: KHONG";
	private static final String TEASE_MARKER = "câu trêu";

	private static final String PLAYER_OPEN = "<tin_cua_nguoi_choi>";
	private static final String PLAYER_CLOSE = "</tin_cua_nguoi_choi>";

	@Override
	public String name() {
		return "fake";
	}

	@Override
	public boolean isConfigured() {
		return true;
	}

	@Override
	public String complete(LlmRequest request) {
		if (request.schema() == null) {
			String system = request.system() == null ? "" : request.system();
			if (system.contains(TEASE_MARKER)) {
				return TEASE;
			}
			// Kẻ lừa được dặn viết thêm một dòng ý đồ ẩn sau tin nhắn.
			return system.contains(INTENT_MARKER) ? REPLY + "\n" + INTENT_LINE : REPLY;
		}
		String text = playerText(request).toLowerCase(Locale.ROOT);
		if (text.contains("lừa đảo")) {
			return verdict("CHAN_BAO_CAO");
		}
		if (text.contains("không chuyển") || text.contains("từ chối")) {
			return verdict("TU_CHOI");
		}
		if (text.contains("để sau") || text.contains("hẹn")) {
			return verdict("HEN_LAI");
		}
		if (text.contains("đồng ý") || text.contains("chuyển liền") || text.contains("nhận liền")) {
			return verdict("LAM_THEO");
		}
		return VERDICT;
	}

	private static String playerText(LlmRequest request) {
		if (request.messages().isEmpty()) {
			return "";
		}
		String prompt = request.messages().get(request.messages().size() - 1).content();
		int start = prompt.lastIndexOf(PLAYER_OPEN);
		int end = prompt.lastIndexOf(PLAYER_CLOSE);
		return start < 0 || end < start ? "" : prompt.substring(start + PLAYER_OPEN.length(), end);
	}

	private static String verdict(String move) {
		return "{\"hanh_dong\":\"" + move + "\",\"dau_hieu\":[],\"lo_thong_tin\":false,"
				+ "\"bieu_cam\":\"binh_thuong\",\"nhan_xet\":\"(AI giả) Chưa đánh giá.\",\"loai_tin\":\"KHONG_ANH_HUONG\"}";
	}
}
