package vn.dungdebilua.game;

import java.time.Duration;
import java.time.Instant;

/**
 * Đồng hồ của một ván, chạy theo thời gian thật. Backend là nguồn giờ duy nhất; trình duyệt chỉ hiển thị.
 * Đồng hồ đứng yên khi người chơi tạm dừng, hoặc khi đang chờ AI trả lời (có thể nhiều lần chờ chồng nhau).
 * Không tự đồng bộ: người dùng phải giữ khóa của ván khi gọi.
 */
public final class RunningClock {

	private final double minutesPerSecond;
	private final int end;
	/** Giờ trong game (tính bằng phút, có phần lẻ) tại thời điểm anchor. */
	private double base;
	private Instant anchor;
	private boolean paused;
	private int holds;
	/** Đồng hồ đứng tới thời điểm này (đang hiện lần lượt các bong bóng trả lời); null là không giữ. */
	private Instant heldUntil;

	public RunningClock(double minutesPerSecond, int start, int end, Instant now, boolean paused) {
		this.minutesPerSecond = minutesPerSecond;
		this.end = end;
		this.base = start;
		this.anchor = now;
		this.paused = paused;
	}

	/** Giờ hiện tại trong game, làm tròn xuống tới phút, không quá giờ hết ngày. */
	public int minute(Instant now) {
		return (int) Math.floor(exact(now));
	}

	public boolean running() {
		return !paused && holds == 0 && base < end;
	}

	/** Đang chạy và không trong khoảng giữ để hiện bong bóng. */
	public boolean running(Instant now) {
		return running() && (heldUntil == null || !now.isBefore(heldUntil));
	}

	/**
	 * Giữ đồng hồ đứng tới một thời điểm thật (giao diện đang hiện lần lượt các bong bóng trả lời, có dấu
	 * "đang nhập"), rồi tự chạy tiếp. Giữ chồng thì lấy mốc muộn nhất.
	 */
	public void holdUntil(Instant until, Instant now) {
		settle(now);
		if (heldUntil == null || until.isAfter(heldUntil)) {
			heldUntil = until;
		}
	}

	public boolean paused() {
		return paused;
	}

	public double minutesPerSecond() {
		return minutesPerSecond;
	}

	public void pause(Instant now) {
		if (!paused) {
			settle(now);
			paused = true;
		}
	}

	public void resume(Instant now) {
		if (paused) {
			settle(now);
			paused = false;
		}
	}

	/** Bắt đầu chờ AI: đồng hồ đứng cho tới lần release tương ứng. */
	public void hold(Instant now) {
		settle(now);
		holds++;
	}

	public void release(Instant now) {
		if (holds > 0) {
			settle(now);
			holds--;
		}
	}

	/** Hành động tốn thời gian: cộng thêm số phút vào giờ hiện tại. */
	public void advance(int minutes, Instant now) {
		settle(now);
		base = Math.min(end, base + minutes);
	}

	/** Tua tới một giờ cho trước (không lùi lại). */
	public void jumpTo(int minute, Instant now) {
		settle(now);
		base = Math.min(end, Math.max(base, minute));
	}

	/** Giờ hiện tại trong game, giữ phần lẻ của phút (để giao diện chạy đồng hồ mượt). */
	public double exact(Instant now) {
		if (!running()) {
			return Math.min(end, base);
		}
		Instant from = heldUntil != null && heldUntil.isAfter(anchor) ? heldUntil : anchor;
		double seconds = Math.max(0, Duration.between(from, now).toMillis()) / 1000.0;
		return Math.min(end, base + seconds * minutesPerSecond);
	}

	/** Chốt phần thời gian đã trôi vào base để đổi trạng thái mà không mất hay thừa phút nào. */
	private void settle(Instant now) {
		base = exact(now);
		anchor = now;
	}
}
