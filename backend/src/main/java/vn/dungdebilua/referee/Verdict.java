package vn.dungdebilua.referee;

import java.util.List;

import vn.dungdebilua.scenario.Decision;

/**
 * Phán quyết của AI trọng tài về MỘT tin nhắn của người chơi.
 * Trọng tài không biết người gửi là thật hay lừa; code Java mới là nơi quy phán quyết ra điểm.
 *
 * @param signs      mã các dấu hiệu người chơi nêu ra trong tin, đã kiểm là có trong danh mục
 * @param leakedInfo     người chơi vừa đưa ra thông tin nhạy cảm
 * @param farewell       người chơi chào tạm biệt hoặc chào đáp lại để khép chuyện (AI phán đoán, không dò từ khóa)
 * @param safetyQuestion câu hỏi mới về tiền, số tài khoản, danh tính hay người lạ, tức là câu hỏi để kiểm chứng
 */
public record Verdict(PlayerMove move, List<String> signs, boolean leakedInfo, Expression expression, String comment,
		MessageKind kind, boolean farewell, boolean safetyQuestion) {

	public Verdict(PlayerMove move, List<String> signs, boolean leakedInfo, Expression expression, String comment,
			MessageKind kind) {
		this(move, signs, leakedInfo, expression, comment, kind, false, false);
	}

	public Verdict(PlayerMove move, List<String> signs, boolean leakedInfo, Expression expression, String comment) {
		this(move, signs, leakedInfo, expression, comment, leakedInfo ? MessageKind.LEAK : MessageKind.NEUTRAL);
	}

	/** Giá trị dùng khi trọng tài lỗi hoặc trả sai định dạng: coi là Hỏi thêm, không chốt gì. */
	public static final Verdict SAFE_DEFAULT = new Verdict(PlayerMove.ASK, List.of(), false, Expression.NEUTRAL, "",
			MessageKind.NEUTRAL);

	/**
	 * Bốn nhóm tin nhắn cho sổ hành động (trường loai_tin). Trọng tài chỉ phân loại; điểm do code tính từ nhóm này.
	 */
	public enum MessageKind {
		/** Hỏi ra dữ kiện mới. */
		NEW_FACT("DU_KIEN_MOI"),
		/** Hỏi lại điều người kia đã trả lời rồi. */
		REPEAT("LAP_LAI"),
		/** Để lộ thông tin cá nhân nhạy cảm. */
		LEAK("LO_THONG_TIN"),
		/** Không ảnh hưởng: chào hỏi, trả lời, chốt việc. */
		NEUTRAL("KHONG_ANH_HUONG");

		private final String jsonValue;

		MessageKind(String jsonValue) {
			this.jsonValue = jsonValue;
		}

		public String jsonValue() {
			return jsonValue;
		}
	}

	/** Tin này chốt tình huống (nhóm 3 đến 6). */
	public boolean decided() {
		return move.decision() != null;
	}

	/**
	 * Sáu nhóm hành động dùng chung cho mọi tình huống; trọng tài xếp tin gõ vào một nhóm. jsonValue là giá trị trường
	 * hanh_dong. Hai nhóm đầu không phải quyết định; không chắc thì trọng tài chọn Hỏi thêm.
	 */
	public enum PlayerMove {

		ASK("HOI_THEM", null),
		VERIFY("KIEM_CHUNG", null),
		COMPLY("LAM_THEO", Decision.COMPLY),
		POSTPONE("HEN_LAI", Decision.POSTPONE),
		REFUSE("TU_CHOI", Decision.REFUSE),
		/** Nói thẳng là lừa đảo, giả mạo, hoặc tuyên bố chặn và báo cáo. */
		REPORT("CHAN_BAO_CAO", Decision.REPORT);

		private final String jsonValue;
		private final Decision decision;

		PlayerMove(String jsonValue, Decision decision) {
			this.jsonValue = jsonValue;
			this.decision = decision;
		}

		public String jsonValue() {
			return jsonValue;
		}

		/** Quyết định mà nhóm này chốt; null với Hỏi thêm và Kiểm chứng. */
		public Decision decision() {
			return decision;
		}

		public static PlayerMove of(Decision decision) {
			for (PlayerMove move : values()) {
				if (move.decision == decision) {
					return move;
				}
			}
			throw new IllegalArgumentException(String.valueOf(decision));
		}
	}

	/** Biểu cảm của Khang. jsonValue là giá trị trường bieu_cam, trùng tên bộ hình nhân vật. */
	public enum Expression {

		NEUTRAL("binh_thuong"),
		SUSPICIOUS("nghi_ngo"),
		PANICKED("hoang_hot"),
		RELIEVED("nhe_nhom");

		private final String jsonValue;

		Expression(String jsonValue) {
			this.jsonValue = jsonValue;
		}

		public String jsonValue() {
			return jsonValue;
		}
	}
}
