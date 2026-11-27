package vn.dungdebilua.scenario;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Bốn nhóm hành động chốt một tình huống (nhóm 3 đến 6 trong sáu nhóm hành động dùng chung). Mỗi tình huống chỉ chốt
 * một lần. Hai nhóm còn lại (Hỏi thêm, Kiểm chứng) không phải quyết định.
 */
public enum Decision {

	@JsonProperty("LAM_THEO")
	COMPLY("LAM_THEO", "Làm theo", "Ok, mình làm theo nha."),
	@JsonProperty("HEN_LAI")
	POSTPONE("HEN_LAI", "Hẹn lại", "Để mình tính rồi trả lời sau nha."),
	@JsonProperty("TU_CHOI")
	REFUSE("TU_CHOI", "Từ chối", "Thôi, mình không làm đâu."),
	@JsonProperty("CHAN_BAO_CAO")
	REPORT("CHAN_BAO_CAO", "Chặn và báo cáo", null);

	private final String code;
	private final String label;
	private final String playerLine;

	Decision(String code, String label, String playerLine) {
		this.code = code;
		this.label = label;
		this.playerLine = playerLine;
	}

	/** Mã dùng trong dữ liệu kịch bản và API. */
	public String code() {
		return code;
	}

	/** Câu Khang gửi đi khi bấm nút quyết định (chặn thì không gửi gì). */
	public String playerLine() {
		return playerLine;
	}

	/** null nếu mã không hợp lệ. */
	public static Decision fromCode(String code) {
		for (Decision d : values()) {
			if (d.code.equals(code)) {
				return d;
			}
		}
		return null;
	}

	/** Tên hiển thị trên giao diện. */
	public String label() {
		return label;
	}
}
