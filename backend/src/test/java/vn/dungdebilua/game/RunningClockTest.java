package vn.dungdebilua.game;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

/** Quy đổi giờ thật sang giờ trong game, và các trường hợp đồng hồ phải đứng yên. */
class RunningClockTest {

	private static final int START = GameClock.toMinutes("07:30");
	private static final int END = GameClock.toMinutes("22:00");
	private final Instant t0 = Instant.parse("2026-11-27T01:00:00Z");

	private Instant after(double seconds) {
		return t0.plusMillis((long) (seconds * 1000));
	}

	@Test
	void oneRealSecondIsOneAndAHalfGameMinutes() {
		RunningClock clock = new RunningClock(1.5, START, END, t0, false);
		assertThat(clock.minute(after(1))).isEqualTo(START + 1);
		assertThat(clock.exact(after(1))).isEqualTo(START + 1.5);
		assertThat(clock.minute(after(40))).isEqualTo(GameClock.toMinutes("08:30"));
		// Cả ngày 07:30–22:00 là 870 phút trong game, đúng 580 giây thật; sau đó đồng hồ dừng ở 22:00.
		assertThat(clock.minute(after(579))).isLessThan(END);
		assertThat(clock.minute(after(580))).isEqualTo(END);
		assertThat(clock.minute(after(5000))).isEqualTo(END);
	}

	@Test
	void startsPausedUntilThePlayerEntersTheRoom() {
		RunningClock clock = new RunningClock(1.5, START, END, t0, true);
		assertThat(clock.minute(after(100))).isEqualTo(START);
		assertThat(clock.running()).isFalse();
		clock.resume(after(100));
		assertThat(clock.minute(after(110))).isEqualTo(START + 15);
	}

	@Test
	void pauseAndWaitingForTheAiStopTheClock() {
		RunningClock clock = new RunningClock(1.5, START, END, t0, false);
		clock.pause(after(10));
		assertThat(clock.minute(after(70))).isEqualTo(START + 15);
		clock.resume(after(70));
		// Chờ AI: hai lần chờ chồng nhau, đồng hồ chỉ chạy lại khi cả hai đã xong.
		clock.hold(after(80));
		clock.hold(after(81));
		clock.release(after(90));
		assertThat(clock.running()).isFalse();
		clock.release(after(100));
		assertThat(clock.running()).isTrue();
		assertThat(clock.minute(after(100))).isEqualTo(START + 30);
		// Nhả thừa không làm đồng hồ chạy nhanh hơn.
		clock.release(after(100));
		assertThat(clock.minute(after(102))).isEqualTo(START + 33);
	}

	@Test
	void actionsAddTimeAndWaitingJumpsForwardOnly() {
		RunningClock clock = new RunningClock(1.5, START, END, t0, false);
		clock.advance(15, after(2));
		assertThat(clock.minute(after(2))).isEqualTo(START + 18);
		clock.jumpTo(START + 10, after(2));
		assertThat(clock.minute(after(2))).isEqualTo(START + 18);
		clock.jumpTo(GameClock.toMinutes("11:30"), after(2));
		assertThat(clock.minute(after(2))).isEqualTo(GameClock.toMinutes("11:30"));
		clock.advance(10_000, after(3));
		assertThat(clock.minute(after(3))).isEqualTo(END);
		assertThat(clock.running()).isFalse();
	}

	@Test
	void clockStandsStillWhileReplyBubblesAreShown() {
		RunningClock clock = new RunningClock(1.5, START, END, t0, false);
		// Trả lời xong ở giây 10, giao diện diễn 4 giây "đang nhập": đồng hồ đứng tới giây 14 rồi tự chạy.
		clock.holdUntil(after(14), after(10));
		assertThat(clock.running(after(12))).isFalse();
		assertThat(clock.minute(after(14))).isEqualTo(START + 15);
		assertThat(clock.running(after(14))).isTrue();
		assertThat(clock.minute(after(16))).isEqualTo(START + 18);
		// Giữ chồng thì lấy mốc muộn nhất; giữ một mốc đã qua thì không làm gì.
		clock.holdUntil(after(20), after(16));
		clock.holdUntil(after(18), after(17));
		assertThat(clock.minute(after(20))).isEqualTo(START + 18);
		clock.holdUntil(after(5), after(22));
		assertThat(clock.minute(after(24))).isEqualTo(START + 24);
	}
}
