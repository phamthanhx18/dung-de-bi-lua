package vn.dungdebilua.llm;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Nhà cung cấp giả (llm.provider=fake): trả lời cố định để chạy giao diện và test mà không cần khóa API.
 * Trọng tài giả chỉ nhận vài từ khóa đơn giản trong tin của người chơi, đủ để thử các nhóm quyết định:
 * "lừa đảo" là chặn và báo cáo, "không chuyển" / "từ chối" là từ chối, "để sau" / "hẹn" là hẹn lại,
 * "đồng ý" / "chuyển liền" / "nhận liền" là làm theo. Còn lại là hỏi thêm.
 */
public class FakeLlmClient implements LlmClient {

	public static final String REPLY = "Ừ, để mình xem lại rồi nhắn nha.";
	/** Câu chào khi người chơi chào: AI giả báo end_conversation = true. */
	public static final String GOODBYE = "Ừ, chào nha, có gì nói sau.";
	/** Lời đáp đổi theo lượt, để luật chống lặp không khép cuộc ngay lượt thứ hai. */
	private static final String[] REPLIES = { REPLY, "Vậy hả, bạn hỏi thêm gì không?", "Mình đang bận chút, lát nói tiếp.",
			"Được rồi, cứ từ từ tính.", "Ok, bạn thấy sao thì làm vậy.", "Thế à, để mình nghĩ thêm.",
			"Bạn cần gì cứ nhắn mình.", "Ừm, mình hiểu rồi.", "Hôm nay mình hơi rối, thông cảm nha.",
			"Có gì báo mình sau nhé." };
	public static final String VERDICT = verdict("HOI_THEM");
	public static final String INTENT = "(AI giả) Giữ cho người chơi tiếp tục nói chuyện.";
	public static final String TEASE = "(AI giả) Bạn bấm Chờ nhiều tới mức đồng hồ cũng muốn xin nghỉ phép.";
	private static final String INTENT_MARKER = "# Ý đồ:";
	private static final String INTENT_LINE = "# Ý đồ: " + INTENT + " | Dấu hiệu: KHONG";
	private static final String TEASE_MARKER = vn.dungdebilua.report.TeaseWriter.WRITE_MARKER;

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

	/** Nghỉ giữa các đoạn khi stream (LLM_FAKE_DELAY_MS), để thử giao diện hiện chữ dần; test để 0. */
	private static final long STREAM_DELAY_MS = Long.parseLong(System.getenv().getOrDefault("LLM_FAKE_DELAY_MS", "0"));

	/** Đưa lời đáp ra từng đoạn 6 ký tự, như nhà cung cấp thật. */
	@Override
	public String stream(LlmRequest request, java.util.function.Consumer<String> onText) {
		String text = complete(request);
		for (int end = Math.min(6, text.length()); ; end = Math.min(end + 6, text.length())) {
			onText.accept(text.substring(0, end));
			if (end == text.length()) {
				return text;
			}
			if (STREAM_DELAY_MS > 0) {
				try {
					Thread.sleep(STREAM_DELAY_MS);
				}
				catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					return text;
				}
			}
		}
	}

	@Override
	public String complete(LlmRequest request) {
		if ("loi_thoai".equals(request.schemaName())) {
			return chatReply(request);
		}
		if (vn.dungdebilua.report.TeaseWriter.CHECK_SCHEMA.equals(request.schemaName())) {
			return "{\"mau_thuan\": false, \"ly_do\": \"\"}";
		}
		if (request.schema() == null) {
			String system = request.fullSystem() == null ? "" : request.fullSystem();
			if (system.contains(TEASE_MARKER)) {
				return TEASE;
			}
			// Kẻ lừa được dặn viết thêm một dòng ý đồ ẩn sau tin nhắn.
			return system.contains(INTENT_MARKER) ? REPLY + "\n" + INTENT_LINE : REPLY;
		}
		String text = playerText(request).toLowerCase(Locale.ROOT);
		String move = "HOI_THEM";
		if (text.contains("lừa đảo")) {
			move = "CHAN_BAO_CAO";
		}
		else if (text.contains("không chuyển") || text.contains("từ chối")) {
			move = "TU_CHOI";
		}
		else if (text.contains("để sau") || text.contains("hẹn")) {
			move = "HEN_LAI";
		}
		else if (text.contains("đồng ý") || text.contains("chuyển liền") || text.contains("nhận liền")) {
			move = "LAM_THEO";
		}
		// Trọng tài giả chỉ dò vài từ; trọng tài thật tự phán đoán.
		boolean farewell = text.contains("chào") || text.contains("tạm biệt");
		boolean safety = text.contains("tiền") || text.contains("tài khoản") || text.contains("người lạ");
		return verdict(move, farewell, safety);
	}

	/** Số lần AI đóng vai trong khung chat được gọi (test dùng để biết tin có tới AI không). */
	private static final AtomicInteger CHAT_CALLS = new AtomicInteger();

	public static int chatCalls() {
		return CHAT_CALLS.get();
	}

	private static String chatReply(LlmRequest request) {
		CHAT_CALLS.incrementAndGet();
		String last = request.messages().isEmpty() ? ""
				: request.messages().get(request.messages().size() - 1).content().toLowerCase(Locale.ROOT);
		boolean bye = last.contains("chào") || last.contains("tạm biệt");
		long answered = request.messages().stream().filter(m -> !m.fromUser()).count();
		String reply = bye ? GOODBYE : REPLIES[(int) (answered % REPLIES.length)];
		String system = request.fullSystem() == null ? "" : request.fullSystem();
		String note = system.contains(INTENT_MARKER) ? INTENT_LINE : "";
		return "{\"reply\":[\"" + reply + "\"],\"end_conversation\":" + bye + ",\"note\":\"" + note + "\"}";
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
		return verdict(move, false, false);
	}

	private static String verdict(String move, boolean farewell, boolean safety) {
		return "{\"hanh_dong\":\"" + move + "\",\"dau_hieu\":[],\"lo_thong_tin\":false,"
				+ "\"bieu_cam\":\"binh_thuong\",\"nhan_xet\":\"(AI giả) Chưa đánh giá.\",\"loai_tin\":\"KHONG_ANH_HUONG\","
				+ "\"chao_tam_biet\":" + farewell + ",\"cau_hoi_an_toan\":" + safety + "}";
	}
}
