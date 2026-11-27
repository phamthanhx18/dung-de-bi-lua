package vn.dungdebilua.leaderboard;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Chốt danh hiệu thời hạn lúc 00:00 thứ Hai (tuần vừa xong) và 00:00 ngày đầu tháng (tháng vừa xong), theo
 * game.rank.zone. Khởi động lại máy chủ thì chốt bù kỳ còn thiếu; mỗi kỳ chỉ chốt một lần.
 */
@Component
public class AwardScheduler {

	private final LeaderboardService leaderboard;

	public AwardScheduler(LeaderboardService leaderboard) {
		this.leaderboard = leaderboard;
	}

	@Scheduled(cron = "0 0 0 * * MON", zone = "${game.rank.zone}")
	public void weekly() {
		leaderboard.settleDue();
	}

	@Scheduled(cron = "0 0 0 1 * *", zone = "${game.rank.zone}")
	public void monthly() {
		leaderboard.settleDue();
	}

	@EventListener(ApplicationReadyEvent.class)
	public void catchUp() {
		leaderboard.settleDue();
	}
}
