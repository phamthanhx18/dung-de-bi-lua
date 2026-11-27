package vn.dungdebilua.game;

import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Mọi con số về thời gian của một ván: tỉ lệ giờ thật và giờ trong game, giá từng hành động, hạn chờ của từng
 * người gửi, lịch của từng chế độ chơi. Đặt trong application.properties (game.time.*) để chỉnh sau khi chơi thử.
 * Khóa của các bảng là mã trong kịch bản, viết trong ngoặc vuông để giữ nguyên chữ hoa: patience[ME]=120.
 *
 * @param gameMinutesPerSecond số phút trong game trôi qua mỗi giây thật khi đồng hồ chạy
 * @param rentWarningMinutes   còn chừng này phút trước hạn tiền trọ thì giao diện cảnh báo
 * @param nagAfterMinutes      người gửi im lặng chờ chừng này phút thì nhắn giục
 * @param messageMinutes       mỗi tin nhắn người chơi gửi tốn thêm bao nhiêu phút
 * @param talkMinutes          mỗi câu nói trực tiếp với người ngoài đời tốn thêm bao nhiêu phút
 * @param inspectMinutes       đọc bảng thông báo, áp phích lần đầu
 * @param ringMinutes          cuộc gọi đến đổ chuông bao lâu rồi thành cuộc gọi nhỡ
 * @param answerMinutes        nghe một cuộc gọi đến tốn bao nhiêu phút
 * @param counterMinutes       chuyển khoản tại quầy giao dịch tốn bao nhiêu phút (xếp hàng, điền phiếu)
 * @param tool                 mã công cụ → số phút
 * @param travel               "MA_A-MA_B" (không phân biệt chiều) → số phút đi giữa hai nơi
 * @param patience             mã cuộc trò chuyện → số phút người gửi chờ trả lời, tính từ lúc tin tới
 * @param mode                 mã chế độ (full, short) → lịch của chế độ đó
 */
@ConfigurationProperties("game.time")
public record TimeRules(double gameMinutesPerSecond, int rentWarningMinutes, int nagAfterMinutes,
		int messageMinutes, int talkMinutes, int inspectMinutes, int ringMinutes, int answerMinutes,
		int counterMinutes, Map<String, Integer> tool,
		Map<String, Integer> travel, Map<String, Integer> patience, Map<String, Mode> mode) {

	/**
	 * Lịch một chế độ chơi. Cuộc trò chuyện nào không có trong arrival thì không xuất hiện ở chế độ này.
	 *
	 * @param name        tên hiện ở trang chủ
	 * @param description một câu giới thiệu
	 * @param start       giờ bắt đầu ngày (HH:mm)
	 * @param end         giờ hết ngày
	 * @param rentDeadline hạn đóng tiền trọ
	 * @param arrival     mã cuộc → giờ tin đầu tiên tới
	 * @param deadline    mã cuộc → hạn chờ tính theo giờ cố định, thay cho patience (cô Sáu chờ tới 21:00)
	 * @param boss        cuộc chỉ có khi bật trùm cuối, mã → giờ tới
	 */
	public record Mode(String name, String description, String start, String end, String rentDeadline,
			Map<String, String> arrival, Map<String, String> deadline, Map<String, String> boss) {

		public Map<String, String> deadline() {
			return deadline == null ? Map.of() : deadline;
		}

		public Map<String, String> boss() {
			return boss == null ? Map.of() : boss;
		}

		/** Số giây thật của cả ngày nếu người chơi không tua và không dừng. */
		public int realSeconds(double gameMinutesPerSecond) {
			return (int) Math.round((GameClock.toMinutes(end) - GameClock.toMinutes(start)) / gameMinutesPerSecond);
		}
	}

	public int toolMinutes(String code) {
		Integer minutes = tool.get(code);
		if (minutes == null) {
			throw new IllegalStateException("Thiếu game.time.tool[" + code + "] trong application.properties");
		}
		return minutes;
	}

	public int travelMinutes(String from, String to) {
		if (from.equals(to)) {
			return 0;
		}
		Integer minutes = travel.getOrDefault(from + "-" + to, travel.get(to + "-" + from));
		if (minutes == null) {
			throw new IllegalStateException(
					"Thiếu game.time.travel[" + from + "-" + to + "] trong application.properties");
		}
		return minutes;
	}
}
