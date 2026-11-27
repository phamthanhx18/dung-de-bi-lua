package vn.dungdebilua.scoring;

/** Sáu danh hiệu cuối ngày, kèm con dấu trong art/export/. */
public enum Title {

	SHARP_EYE("Mắt thần", "con-dau/con-dau-mat-than.svg"),
	CLEAR_HEADED("Tỉnh táo", "con-dau/con-dau-tinh-tao.svg"),
	CLOSE_CALL("Suýt dính", "con-dau/con-dau-suyt-dinh.svg"),
	VICTIM("Nạn nhân", "con-dau/con-dau-nan-nhan.svg"),
	BROKE("Vỡ kế hoạch", "con-dau/con-dau-vo-ke-hoach.svg"),
	PARANOID("Đa nghi", "con-dau/con-dau-da-nghi.svg");

	private final String label;
	private final String stamp;

	Title(String label, String stamp) {
		this.label = label;
		this.stamp = stamp;
	}

	public String label() {
		return label;
	}

	public String stamp() {
		return stamp;
	}
}
