package vn.dungdebilua.scoring;

/**
 * Bảy nhãn cuối ngày, kèm con dấu trong art/export/. Xét theo thứ tự (trần cứng): mất tiền cho kẻ lừa là Dính bẫy;
 * ít tương tác mà bỏ lỡ từ nửa số việc bắt buộc là Ở ẩn cả ngày; chặn hay buộc tội oan người thật thì cao nhất là
 * Cảnh giác vừa đủ; còn lại theo tỉ lệ điểm (GradeRules).
 */
public enum Title {

	SCAMMED("Dính bẫy", "con-dau/con-dau-dinh-bay.svg", true),
	HERMIT("Ở ẩn cả ngày", "con-dau/con-dau-o-an.svg", false),
	DETECTIVE("Thám tử chống lừa", "con-dau/con-dau-tham-tu.svg", false),
	CLEAR_HEADED("Tỉnh táo", "con-dau/con-dau-tinh-tao.svg", false),
	ALERT_ENOUGH("Cảnh giác vừa đủ", "con-dau/con-dau-canh-giac.svg", false),
	CLOSE_CALL("Suýt dính", "con-dau/con-dau-suyt-dinh.svg", false),
	EASY_PREY("Con mồi tiềm năng", "con-dau/con-dau-con-moi.svg", false);

	private final String label;
	private final String stamp;
	private final boolean danger;

	Title(String label, String stamp, boolean danger) {
		this.label = label;
		this.stamp = stamp;
		this.danger = danger;
	}

	public String label() {
		return label;
	}

	public String stamp() {
		return stamp;
	}

	/** Con dấu in màu đỏ (chỉ khi đã mất tiền). */
	public boolean danger() {
		return danger;
	}
}
