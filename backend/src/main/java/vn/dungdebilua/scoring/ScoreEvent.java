package vn.dungdebilua.scoring;

/**
 * Một lần cộng hoặc trừ điểm.
 *
 * @param conversation mã cuộc trò chuyện
 * @param detail       mã dấu hiệu hoặc mã hành động liên quan; rỗng nếu không có
 * @param minute       giờ trong ván (phút kể từ 00:00)
 */
public record ScoreEvent(ScoreType type, String conversation, String detail, int points, int minute) {
}
