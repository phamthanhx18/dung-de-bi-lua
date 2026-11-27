package vn.dungdebilua.game;

/** Giờ trong ngày của ván chơi, tính bằng số phút kể từ 00:00. Kịch bản viết giờ dạng "HH:mm". */
public final class GameClock {

	private GameClock() {
	}

	public static int toMinutes(String time) {
		String[] parts = time.split(":");
		return Integer.parseInt(parts[0]) * 60 + Integer.parseInt(parts[1]);
	}

	public static String format(int minutes) {
		return String.format("%02d:%02d", minutes / 60, minutes % 60);
	}
}
