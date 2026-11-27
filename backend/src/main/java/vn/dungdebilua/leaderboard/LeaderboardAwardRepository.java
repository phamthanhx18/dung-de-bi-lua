package vn.dungdebilua.leaderboard;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LeaderboardAwardRepository extends JpaRepository<LeaderboardAward, Long> {

	boolean existsByPeriodKindAndPeriodStart(String periodKind, LocalDate periodStart);

	List<LeaderboardAward> findByPeriodKindAndPeriodStartOrderByRankPositionAsc(String periodKind, LocalDate periodStart);
}
