package vn.dungdebilua.roleplay;

import java.util.List;

/**
 * Những gì lời nhắc vai cần biết về ngày đang chơi (Phần G). Mọi cờ ở đây do kế hoạch ngày quyết định, giống nhau ở
 * bản thật và bản lừa; riêng actAsReal là lượt mà khung chat của người thật chưa bị chiếm.
 *
 * @param weekday     thứ trong tuần của ngày đang chơi
 * @param slowScam    kẻ lừa đi chậm: 2 lượt đầu nói chuyện bình thường, mỗi lượt tối đa một dấu hiệu
 * @param messyReal   người thật lộn xộn như ngoài đời
 * @param actAsReal   bản lừa nhưng lượt này người thật vẫn đang cầm máy (tài khoản bị chiếm giữa chừng)
 * @param pastDays    tóm tắt cách Khang ứng xử ở các ngày trước (chỉ đưa cho kẻ lừa)
 * @param leaks       thông tin Khang lỡ để lộ trước khi cuộc này tới (chỉ đưa cho kẻ lừa)
 * @param lateMinutes người thật tới chỗ hẹn trễ chừng này phút (shipper); 0 là đúng giờ
 */
public record PromptDay(String weekday, boolean slowScam, boolean messyReal, boolean actAsReal,
		List<String> pastDays, List<String> leaks, int lateMinutes) {

	public static PromptDay plain(String weekday) {
		return new PromptDay(weekday, false, false, false, List.of(), List.of(), 0);
	}
}
