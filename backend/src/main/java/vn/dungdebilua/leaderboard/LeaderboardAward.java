package vn.dungdebilua.leaderboard;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Một danh hiệu thời hạn đã chốt (bảng leaderboard_award). */
@Entity
@Table(name = "leaderboard_award")
public class LeaderboardAward {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "period_kind", nullable = false)
	private String periodKind;

	@Column(name = "period_start", nullable = false)
	private LocalDate periodStart;

	@Column(name = "period_end", nullable = false)
	private LocalDate periodEnd;

	@Column(name = "rank_position", nullable = false)
	private int rankPosition;

	@Column(name = "ma_nguoi_choi", nullable = false)
	private String playerId;

	@Column(nullable = false)
	private String nickname;

	@Column(name = "ranking_score", nullable = false)
	private long rankingScore;

	@Column(name = "awarded_at", nullable = false)
	private Instant awardedAt;

	protected LeaderboardAward() {
	}

	public LeaderboardAward(String periodKind, LocalDate periodStart, LocalDate periodEnd, int rankPosition,
			String playerId, String nickname, long rankingScore, Instant awardedAt) {
		this.periodKind = periodKind;
		this.periodStart = periodStart;
		this.periodEnd = periodEnd;
		this.rankPosition = rankPosition;
		this.playerId = playerId;
		this.nickname = nickname;
		this.rankingScore = rankingScore;
		this.awardedAt = awardedAt;
	}

	public String periodKind() {
		return periodKind;
	}

	public LocalDate periodStart() {
		return periodStart;
	}

	public LocalDate periodEnd() {
		return periodEnd;
	}

	public int rankPosition() {
		return rankPosition;
	}

	public String playerId() {
		return playerId;
	}

	public String nickname() {
		return nickname;
	}
}
