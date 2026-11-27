package vn.dungdebilua.leaderboard;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Bảng xếp hạng và thống kê cộng đồng. Chỉ đọc; kết quả do GameService ghi khi ván kết thúc. */
@RestController
@RequestMapping("/api")
public class LeaderboardController {

	private final LeaderboardService leaderboard;

	public LeaderboardController(LeaderboardService leaderboard) {
		this.leaderboard = leaderboard;
	}

	/**
	 * Top theo điểm xếp hạng, mỗi người chơi một dòng; scope = today | week | month | all, mỗi chế độ, nhân vật và
	 * ngày chơi một bảng riêng. player: mã ngẫu nhiên của người đang xem (để tô dòng "Bạn" và tính hạng của họ).
	 */
	@GetMapping("/leaderboard")
	public LeaderboardService.Board leaderboard(@RequestParam(defaultValue = "today") String scope,
			@RequestParam(defaultValue = "full") String mode, @RequestParam(defaultValue = "1") int day,
			@RequestParam(required = false) String character, @RequestParam(required = false) String player) {
		return leaderboard.top(scope, mode, day, character, player);
	}

	/** Người đang giữ danh hiệu Mắt thần của tuần và của tháng. */
	@GetMapping("/leaderboard/holders")
	public LeaderboardService.Holders holders() {
		return leaderboard.holders();
	}

	/** Tỉ lệ người chơi hôm nay dính từng kiểu lừa, và phân bố danh hiệu. */
	@GetMapping("/stats/today")
	public LeaderboardService.Stats statsToday(@RequestParam(defaultValue = "full") String mode,
			@RequestParam(defaultValue = "1") int day, @RequestParam(required = false) String character) {
		return leaderboard.statsToday(mode, day, character);
	}
}
