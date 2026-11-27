package vn.dungdebilua.leaderboard;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Một ván bị bỏ dở (bảng game_abandon). Chỉ để thống kê, không ảnh hưởng điểm hay bảng xếp hạng. */
@Entity
@Table(name = "game_abandon")
public class GameAbandon {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "session_id", nullable = false, unique = true)
	private String sessionId;

	@Column(nullable = false)
	private String nickname;

	@Column(nullable = false)
	private String mode;

	@Column(name = "player_character", nullable = false)
	private String characterCode;

	@Column(name = "day_number", nullable = false)
	private int dayNumber;

	@Column(name = "game_minute", nullable = false)
	private int gameMinute;

	@Column(name = "situations_seen", nullable = false)
	private int situationsSeen;

	@Column(name = "abandoned_at", nullable = false)
	private Instant abandonedAt;

	@Column(name = "abandoned_date", nullable = false)
	private LocalDate abandonedDate;

	protected GameAbandon() {
	}

	public GameAbandon(String sessionId, String nickname, String mode, String characterCode, int dayNumber,
			int gameMinute, int situationsSeen, Instant abandonedAt, LocalDate abandonedDate) {
		this.sessionId = sessionId;
		this.nickname = nickname;
		this.mode = mode;
		this.characterCode = characterCode;
		this.dayNumber = dayNumber;
		this.gameMinute = gameMinute;
		this.situationsSeen = situationsSeen;
		this.abandonedAt = abandonedAt;
		this.abandonedDate = abandonedDate;
	}

	public String nickname() {
		return nickname;
	}

	public int dayNumber() {
		return dayNumber;
	}

	public LocalDate abandonedDate() {
		return abandonedDate;
	}
}
