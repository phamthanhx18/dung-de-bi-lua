package vn.dungdebilua.scoring;

/**
 * Các loại sự kiện điểm. Mức điểm của từng loại nằm ở game.score.points (ScoreRules).
 * Mỗi loại ghi nhận tối đa một lần cho mỗi phạm vi (xem ScoreEngine).
 *
 * revealsTruth: loại điểm chỉ phát sinh khi biết người gửi là thật hay lừa (tin đúng người thật, nghi oan, từ chối
 * kẻ lừa…). Trong ván, các loại này được ghi ngầm và không gửi ra trình duyệt, kể cả gián tiếp qua thanh Độ cảnh
 * giác; chỉ biên bản cuối ngày mới hiện. Các loại còn lại chỉ dựa trên hành động của người chơi.
 */
public enum ScoreType {

	SIGN_SPOTTED("Chỉ đúng dấu hiệu", true),
	VERIFIED("Bạn đã kiểm chứng qua một kênh khác", false),
	REFUSED("Từ chối hoặc chặn kẻ lừa", true),
	REPORTED("Báo cáo kẻ lừa", true),
	TRUSTED_REAL("Tin đúng người thật", true),
	INFO_LEAKED("Lộ thông tin cá nhân", true),
	UNSAFE_LINK("Bấm link lạ", true),
	RASH_TRANSFER("Bạn đã chuyển tiền khi chưa kiểm chứng", false),
	MONEY_LOST("Chuyển khoản, nạp tiền hoặc gửi OTP cho kẻ lừa", true),
	FALSE_ACCUSATION("Nghi oan người thật", true),
	/** Quá hạn chờ mà chưa quyết định gì. Giống hệt nhau cho người thật và kẻ lừa. */
	ABANDONED("Bỏ lửng cuộc trò chuyện", false),
	/** Người bị bỏ lửng là người thật: trừ thêm, chỉ lộ ở biên bản. */
	MISSED_REAL("Bỏ lỡ người thật", true);

	private final String label;
	private final boolean revealsTruth;

	ScoreType(String label, boolean revealsTruth) {
		this.label = label;
		this.revealsTruth = revealsTruth;
	}

	public String label() {
		return label;
	}

	public boolean revealsTruth() {
		return revealsTruth;
	}
}
