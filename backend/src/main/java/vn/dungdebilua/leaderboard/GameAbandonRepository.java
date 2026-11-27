package vn.dungdebilua.leaderboard;

import java.time.LocalDate;

import org.springframework.data.jpa.repository.JpaRepository;

public interface GameAbandonRepository extends JpaRepository<GameAbandon, Long> {

	/** Số ván một biệt danh bỏ dở trong một ngày (để xem có bỏ ván khó chọn ván dễ không). */
	long countByNicknameAndAbandonedDate(String nickname, LocalDate date);

	boolean existsBySessionId(String sessionId);
}
