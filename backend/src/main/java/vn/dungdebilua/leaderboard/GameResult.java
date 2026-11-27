package vn.dungdebilua.leaderboard;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Một dòng của bảng game_result (lược đồ ở db/migration). Chỉ backend ghi, khi ván kết thúc. */
@Entity
@Table(name = "game_result")
public class GameResult {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "session_id", nullable = false, unique = true)
	private String sessionId;

	@Column(nullable = false)
	private String nickname;

	@Column(nullable = false)
	private String mode;

	/** Nhân vật của ván: khang, vy, han. */
	@Column(name = "player_character", nullable = false)
	private String characterCode;

	@Column(name = "day_number", nullable = false)
	private int dayNumber;

	@Column(nullable = false)
	private String title;

	@Column(nullable = false)
	private int alertness;

	@Column(name = "ranking_score", nullable = false)
	private long rankingScore;

	@Column(name = "situation_score", nullable = false)
	private int situationScore;

	@Column(name = "bonus_time", nullable = false)
	private int bonusTime;

	@Column(name = "bonus_money", nullable = false)
	private int bonusMoney;

	@Column(name = "bonus_question", nullable = false)
	private int bonusQuestion;

	@Column(name = "bonus_relationship", nullable = false)
	private int bonusRelationship;

	@Column(name = "perfect_multiplier", nullable = false)
	private double perfectMultiplier;

	@Column(name = "difficulty_multiplier", nullable = false)
	private double difficultyMultiplier;

	@Column(name = "final_balance", nullable = false)
	private long finalBalance;

	@Column(name = "minutes_used", nullable = false)
	private int minutesUsed;

	@Column(name = "scam_count", nullable = false)
	private int scamCount;

	@Column(name = "scams_seen", nullable = false)
	private String scamsSeen;

	@Column(name = "scams_fallen", nullable = false)
	private String scamsFallen;

	@Column(name = "finished_at", nullable = false)
	private Instant finishedAt;

	@Column(name = "finished_date", nullable = false)
	private LocalDate finishedDate;

	/** Mã người chơi ngẫu nhiên do trình duyệt sinh (không hiển thị). */
	@Column(name = "ma_nguoi_choi")
	private String playerId;

	protected GameResult() {
	}

	@SuppressWarnings("java:S107")
	public GameResult(String sessionId, String nickname, String mode, int dayNumber, String title, int alertness,
			long rankingScore, int situationScore, int bonusTime, int bonusMoney, int bonusQuestion,
			int bonusRelationship, double perfectMultiplier, double difficultyMultiplier, long finalBalance,
			int minutesUsed, int scamCount, String scamsSeen, String scamsFallen, Instant finishedAt,
			LocalDate finishedDate) {
		this.sessionId = sessionId;
		this.nickname = nickname;
		this.mode = mode;
		this.characterCode = "khang";
		this.dayNumber = dayNumber;
		this.title = title;
		this.alertness = alertness;
		this.rankingScore = rankingScore;
		this.situationScore = situationScore;
		this.bonusTime = bonusTime;
		this.bonusMoney = bonusMoney;
		this.bonusQuestion = bonusQuestion;
		this.bonusRelationship = bonusRelationship;
		this.perfectMultiplier = perfectMultiplier;
		this.difficultyMultiplier = difficultyMultiplier;
		this.finalBalance = finalBalance;
		this.minutesUsed = minutesUsed;
		this.scamCount = scamCount;
		this.scamsSeen = scamsSeen;
		this.scamsFallen = scamsFallen;
		this.finishedAt = finishedAt;
		this.finishedDate = finishedDate;
	}

	public Long getId() {
		return id;
	}

	public String getNickname() {
		return nickname;
	}

	public String getCharacterCode() {
		return characterCode;
	}

	public GameResult withCharacter(String code) {
		this.characterCode = code;
		return this;
	}

	public GameResult withPlayer(String playerId) {
		this.playerId = playerId;
		return this;
	}

	/** Mã người chơi; ván cũ không có mã thì mỗi ván là một người. */
	public String playerKey() {
		return playerId != null ? playerId : "ván:" + sessionId;
	}

	public String getSessionId() {
		return sessionId;
	}

	public String getMode() {
		return mode;
	}

	public int getDayNumber() {
		return dayNumber;
	}

	public String getTitle() {
		return title;
	}

	public int getAlertness() {
		return alertness;
	}

	public long getRankingScore() {
		return rankingScore;
	}

	public int getSituationScore() {
		return situationScore;
	}

	public long getFinalBalance() {
		return finalBalance;
	}

	public int getMinutesUsed() {
		return minutesUsed;
	}

	public int getScamCount() {
		return scamCount;
	}

	public String getScamsSeen() {
		return scamsSeen;
	}

	public String getScamsFallen() {
		return scamsFallen;
	}

	public Instant getFinishedAt() {
		return finishedAt;
	}

	public LocalDate getFinishedDate() {
		return finishedDate;
	}
}
