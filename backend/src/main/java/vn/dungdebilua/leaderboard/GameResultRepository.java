package vn.dungdebilua.leaderboard;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Thứ tự xếp hạng: điểm xếp hạng giảm dần; bằng nhau thì số dư cuối cao hơn; rồi phút game dùng ít hơn; rồi ai xong
 * trước.
 */
public interface GameResultRepository extends JpaRepository<GameResult, Long> {

	Optional<GameResult> findBySessionId(String sessionId);

	/** Mọi ván của một bảng (chế độ, nhân vật, ngày chơi) trong một khoảng ngày kết thúc, kể cả hai đầu. */
	List<GameResult> findByModeAndCharacterCodeAndDayNumberAndFinishedDateBetween(String mode, String characterCode,
			int dayNumber, LocalDate from, LocalDate to);

	List<GameResult> findByModeAndCharacterCodeAndDayNumber(String mode, String characterCode, int dayNumber);

	/** Bảng "Tất cả": gộp mọi nhân vật của một chế độ và ngày chơi. */
	List<GameResult> findByModeAndDayNumber(String mode, int dayNumber);

	List<GameResult> findByModeAndDayNumberAndFinishedDateBetween(String mode, int dayNumber, LocalDate from, LocalDate to);

	/** Mọi ván của một chế độ trong khoảng ngày (bảng chốt danh hiệu: gộp mọi nhân vật, mọi ngày chơi). */
	List<GameResult> findByModeAndFinishedDateBetween(String mode, LocalDate from, LocalDate to);

	long countByModeAndCharacterCodeAndDayNumber(String mode, String characterCode, int dayNumber);

	List<GameResult> findByModeAndCharacterCodeAndDayNumberOrderByRankingScoreDescFinalBalanceDescMinutesUsedAscIdAsc(String mode, String characterCode,
			int dayNumber, Pageable page);

	List<GameResult> findByModeAndCharacterCodeAndDayNumberAndFinishedDateOrderByRankingScoreDescFinalBalanceDescMinutesUsedAscIdAsc(
			String mode, String characterCode, int dayNumber, LocalDate finishedDate, Pageable page);

	List<GameResult> findByModeAndCharacterCodeAndDayNumberAndFinishedDate(String mode, String characterCode, int dayNumber, LocalDate finishedDate);

	/** Số kết quả xếp trên một kết quả (cùng bảng, mọi thời điểm). */
	@Query("""
			select count(r) from GameResult r
			where r.mode = :mode and r.characterCode = :character and r.dayNumber = :day and r.id <> :id and (
				r.rankingScore > :score
				or (r.rankingScore = :score and r.finalBalance > :balance)
				or (r.rankingScore = :score and r.finalBalance = :balance and r.minutesUsed < :minutes)
				or (r.rankingScore = :score and r.finalBalance = :balance and r.minutesUsed = :minutes and r.id < :id))
			""")
	long countAhead(@Param("mode") String mode, @Param("character") String character, @Param("day") int day, @Param("id") long id,
			@Param("score") long score, @Param("balance") long balance, @Param("minutes") int minutes);

	/** Số ván xếp sau hẳn (kém điểm, hoặc bằng điểm mà ít tiền hơn, hoặc bằng cả hai mà tốn nhiều phút hơn); không tính ván hòa. */
	@Query("""
			select count(r) from GameResult r
			where r.mode = :mode and r.characterCode = :character and r.dayNumber = :day and r.id <> :id and (
				r.rankingScore < :score
				or (r.rankingScore = :score and r.finalBalance < :balance)
				or (r.rankingScore = :score and r.finalBalance = :balance and r.minutesUsed > :minutes))
			""")
	long countBehind(@Param("mode") String mode, @Param("character") String character, @Param("day") int day, @Param("id") long id,
			@Param("score") long score, @Param("balance") long balance, @Param("minutes") int minutes);

	/** Như countAhead, chỉ trong một ngày. */
	@Query("""
			select count(r) from GameResult r
			where r.mode = :mode and r.characterCode = :character and r.dayNumber = :day and r.finishedDate = :date and r.id <> :id and (
				r.rankingScore > :score
				or (r.rankingScore = :score and r.finalBalance > :balance)
				or (r.rankingScore = :score and r.finalBalance = :balance and r.minutesUsed < :minutes)
				or (r.rankingScore = :score and r.finalBalance = :balance and r.minutesUsed = :minutes and r.id < :id))
			""")
	long countAheadOn(@Param("mode") String mode, @Param("character") String character, @Param("day") int day, @Param("date") LocalDate date,
			@Param("id") long id, @Param("score") long score, @Param("balance") long balance,
			@Param("minutes") int minutes);
}
