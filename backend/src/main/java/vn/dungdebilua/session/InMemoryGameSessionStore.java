package vn.dungdebilua.session;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import vn.dungdebilua.api.ApiException;

/** Lưu ván trong bộ nhớ, hạn sống tính từ lúc tạo ván (mặc định 2 giờ). Khởi động lại backend là mất ván. */
@Component
public class InMemoryGameSessionStore implements GameSessionStore {

	private final Map<String, GameSession> sessions = new ConcurrentHashMap<>();
	private final Duration timeToLive;
	private final int maxSessions;
	private final Clock clock;

	@Autowired
	public InMemoryGameSessionStore(@Value("${game.session.ttl-minutes}") long ttlMinutes,
			@Value("${game.session.max}") int maxSessions, Clock clock) {
		this(Duration.ofMinutes(ttlMinutes), maxSessions, clock);
	}

	public InMemoryGameSessionStore(Duration timeToLive, int maxSessions, Clock clock) {
		this.timeToLive = timeToLive;
		this.maxSessions = maxSessions;
		this.clock = clock;
	}

	@Override
	public void save(GameSession session) {
		if (!sessions.containsKey(session.id()) && sessions.size() >= maxSessions) {
			removeExpired();
			if (sessions.size() >= maxSessions) {
				throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVER_BUSY",
						"Máy chủ đang có quá nhiều ván chơi, bạn thử lại sau ít phút nhé.");
			}
		}
		sessions.put(session.id(), session);
	}

	@Override
	public Optional<GameSession> find(String id) {
		GameSession session = sessions.get(id);
		if (session != null && isExpired(session)) {
			sessions.remove(id);
			return Optional.empty();
		}
		return Optional.ofNullable(session);
	}

	@Override
	public void remove(String id) {
		sessions.remove(id);
	}

	@Override
	public java.util.Collection<GameSession> all() {
		return java.util.List.copyOf(sessions.values());
	}

	@Scheduled(fixedDelay = 60_000)
	public void removeExpired() {
		sessions.values().removeIf(this::isExpired);
	}

	public int size() {
		return sessions.size();
	}

	private boolean isExpired(GameSession session) {
		return session.createdAt().plus(timeToLive).isBefore(Instant.now(clock));
	}
}
