package vn.dungdebilua.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Đếm số yêu cầu theo khóa (IP, session) trong từng cửa sổ thời gian cố định. Lưu trong bộ nhớ. */
@Component
public class RateLimiter {

	private record Counter(long window, int count, long expiresAtMillis) {
	}

	private final Map<String, Counter> counters = new ConcurrentHashMap<>();
	private final Clock clock;

	public RateLimiter() {
		this(Clock.systemUTC());
	}

	public RateLimiter(Clock clock) {
		this.clock = clock;
	}

	/** Trả về false nếu khóa này đã dùng hết limit lượt trong cửa sổ hiện tại. */
	public boolean tryAcquire(String key, int limit, Duration window) {
		long now = clock.millis();
		long windowIndex = now / window.toMillis();
		Counter counter = counters.compute(key + "|" + window.toMillis(),
				(k, old) -> old == null || old.window() != windowIndex
						? new Counter(windowIndex, 1, (windowIndex + 1) * window.toMillis())
						: new Counter(windowIndex, old.count() + 1, old.expiresAtMillis()));
		return counter.count() <= limit;
	}

	@Scheduled(fixedDelay = 60_000)
	public void removeExpired() {
		long now = clock.millis();
		counters.values().removeIf(c -> c.expiresAtMillis() <= now);
	}
}
