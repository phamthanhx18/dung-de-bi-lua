package vn.dungdebilua.leaderboard;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.DayOfWeek;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import vn.dungdebilua.api.ApiException;
import vn.dungdebilua.game.GameModes;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.Scenarios;
import vn.dungdebilua.scenario.DayScenario.Conversation;
import vn.dungdebilua.scoring.DayScorer.DayScore;
import vn.dungdebilua.scoring.RankRules;
import vn.dungdebilua.scoring.Title;
import vn.dungdebilua.session.GameSession;

/**
 * Ghi kết quả ván và đọc bảng xếp hạng. Kết quả chỉ do backend ghi khi ván kết thúc qua /api/game/end, mỗi sessionId
 * đúng một lần; trình duyệt không bao giờ gửi điểm lên. Cơ sở dữ liệu lỗi thì ván vẫn có biên bản, chỉ thiếu hạng.
 */
@Service
public class LeaderboardService {

	private static final Logger log = LoggerFactory.getLogger(LeaderboardService.class);

	public static final String SCOPE_TODAY = "today";
	public static final String SCOPE_ALL = "all";

	public static final String SCOPE_WEEK = "week";
	public static final String SCOPE_MONTH = "month";
	public static final String PERIOD_WEEK = "WEEK";
	public static final String PERIOD_MONTH = "MONTH";

	/**
	 * Một dòng bảng xếp hạng: mỗi người chơi một dòng (ván điểm cao nhất trong khoảng đang xem). mine: dòng của người
	 * đang xem. honor: danh hiệu thời hạn đang giữ ("Mắt thần của tuần"); frame: khung avatar 1, 2, 3 (null là không).
	 */
	/** character: nhân vật của ván được xếp (ở bảng "Tất cả", mỗi người một ván tốt nhất với bất kỳ nhân vật nào). */
	public record Entry(int rank, String nickname, String title, String titleLabel, String stamp, long rankingScore,
			long finalBalance, boolean mine, String honor, Integer frame, String character) {
	}

	/**
	 * Hạng của người đang xem trong khoảng và bộ lọc đang xem. pointsToNext: điểm cần thêm để vượt người ngay trên
	 * (null khi đang hạng 1). listed: dòng của họ đã nằm trong entries.
	 */
	public record Mine(int rank, long players, long rankingScore, String nickname, Long pointsToNext,
			Integer nextRank, boolean listed) {
	}

	/** from, to: khoảng ngày (theo game.rank.zone) của bảng; null ở bảng mọi thời điểm. */
	public record Board(String scope, String mode, int day, String date, String periodLabel, String from, String to,
			long players, List<Entry> entries, Mine me) {
	}

	/** Danh hiệu thời hạn đang hiệu lực. */
	public record Honor(String label, int frame) {
	}

	/** Người đang giữ danh hiệu tuần, tháng (null nếu chưa ai). */
	public record Holder(String nickname, String label, String from, String to) {
	}

	public record Holders(Holder week, Holder month) {
	}

	/** Hạng của một ván trong bảng hôm nay và bảng mọi thời điểm, cùng một dòng thống kê cộng đồng. */
	/**
	 * beatPercent: phần trăm người chơi khác (cùng chế độ, cùng ngày chơi, mọi thời điểm) kém bạn hẳn, không tính người
	 * bằng điểm; null khi bạn là người đầu tiên.
	 */
	public record Standing(int rankToday, long playersToday, int rankAll, long playersAll, Integer beatPercent,
			String communityLine, String honor, Integer frame) {
	}

	public record ScamStat(String code, String label, int seen, int fallen, int percent) {
	}

	public record TitleStat(String title, String label, int count, int percent) {
	}

	public record Stats(String date, String mode, int day, int players, List<ScamStat> scams, List<TitleStat> titles) {
	}

	private final GameResultRepository results;
	private final Scenarios scenarios;

	/** Kịch bản của nhân vật trong ván đang xử lý. */
	private DayScenario scenario() {
		return scenarios.current();
	}
	private final RankRules rules;
	private final GameModes modes;
	private final Clock clock;

	public LeaderboardService(GameResultRepository results, GameAbandonRepository abandons,
			LeaderboardAwardRepository awards, Scenarios scenarios, RankRules rules, GameModes modes, Clock clock) {
		this.results = results;
		this.abandons = abandons;
		this.awards = awards;
		this.scenarios = scenarios;
		this.rules = rules;
		this.modes = modes;
		this.clock = clock;
	}

	private final GameAbandonRepository abandons;
	private final LeaderboardAwardRepository awards;

	// ------------------------------------------------------------------ ghi

	/**
	 * Ghi một ván bị bỏ dở (Chơi lại từ đầu, Về trang chủ) vào bảng riêng. Không đụng tới game_result, nên ván này
	 * không lên bảng xếp hạng. Lỗi cơ sở dữ liệu chỉ ghi log.
	 */
	public void recordAbandon(GameSession session) {
		try {
			if (abandons.existsBySessionId(session.id())) {
				return;
			}
			Instant now = clock.instant();
			int seen = (int) session.schedule().conversations().stream()
					.filter(code -> session.setup().definition(code).scored() && session.conversation(code).opened())
					.count();
			abandons.save(new GameAbandon(session.id(), session.nickname(), session.schedule().mode(),
					session.character(), session.day(), session.minute(), seen, now,
					LocalDate.ofInstant(now, rules.zoneId())));
		}
		catch (DataAccessException e) {
			log.error("Không ghi được ván bỏ dở {} vào cơ sở dữ liệu", session.id(), e);
		}
	}

	/** Ghi kết quả một ván vừa kết thúc. Gọi lại với cùng session thì bỏ qua. */
	public void record(GameSession session, DayScore score) {
		try {
			if (results.findBySessionId(session.id()).isPresent()) {
				return;
			}
			Instant now = clock.instant();
			List<String> seen = new ArrayList<>();
			List<String> fallen = new ArrayList<>();
			for (String code : session.schedule().conversations()) {
				// Chỉ tính vụ lừa đã thực sự tới (tin đã tới), không tính vụ người chơi chưa gặp.
				if (session.setup().conversation(code).scam() && session.conversation(code).opened()) {
					seen.add(code);
					if (session.conversation(code).moneyLost() > 0) {
						fallen.add(code);
					}
				}
			}
			int end = session.sleptAt() != null ? session.sleptAt()
					: Math.min(session.minute(), session.schedule().end());
			results.save(new GameResult(session.id(), session.nickname(), session.schedule().mode(), session.day(),
					score.title().name(), score.alertness(), score.rankingScore(), score.situationTotal(),
					score.timeBonus(), score.moneyBonus(), score.questionBonus(), score.relationshipBonus(),
					score.perfectMultiplier(), score.difficultyMultiplier(), session.balance(),
					Math.max(0, end - session.schedule().start()), seen.size(), String.join(",", seen),
					String.join(",", fallen), now, LocalDate.ofInstant(now, rules.zoneId()))
					.withCharacter(session.character()).withPlayer(session.playerId()));
		}
		catch (DataIntegrityViolationException e) {
			// Hai lần end cùng lúc: dòng đã có, ràng buộc unique giữ đúng một lần ghi.
			log.info("Kết quả của ván {} đã được ghi trước đó", session.id());
		}
		catch (DataAccessException e) {
			log.error("Không ghi được kết quả ván {} vào cơ sở dữ liệu", session.id(), e);
		}
	}

	// ------------------------------------------------------------------ đọc

	/** Thứ tự xếp hạng: điểm giảm dần, rồi số dư cuối cao hơn, rồi ít phút hơn, rồi ai xong trước. */
	private static final Comparator<GameResult> ORDER = Comparator.comparingLong(GameResult::getRankingScore).reversed()
			.thenComparing(Comparator.comparingLong(GameResult::getFinalBalance).reversed())
			.thenComparingInt(GameResult::getMinutesUsed).thenComparingLong(GameResult::getId);

	/** Hơn hẳn (không tính hòa): bỏ tiêu chí ai xong trước. */
	private static final Comparator<GameResult> STRICT = Comparator.comparingLong(GameResult::getRankingScore).reversed()
			.thenComparing(Comparator.comparingLong(GameResult::getFinalBalance).reversed())
			.thenComparingInt(GameResult::getMinutesUsed);

	/** Mỗi người chơi một ván (điểm cao nhất), đã xếp theo thứ tự hạng. */
	static List<GameResult> bestPerPlayer(List<GameResult> rows) {
		Map<String, GameResult> best = new HashMap<>();
		for (GameResult row : rows) {
			best.merge(row.playerKey(), row, (x, y) -> ORDER.compare(x, y) <= 0 ? x : y);
		}
		List<GameResult> ranked = new ArrayList<>(best.values());
		ranked.sort(ORDER);
		return ranked;
	}

	/** Khoảng ngày của một tab; to tính cả ngày cuối. Tuần từ thứ Hai tới Chủ nhật. */
	private record Period(String scope, LocalDate from, LocalDate to, String label) {
	}

	private Period period(String scope, LocalDate today) {
		String code = scope == null || scope.isBlank() ? SCOPE_TODAY : scope;
		return switch (code) {
			case SCOPE_TODAY -> new Period(code, today, today, "hôm nay");
			case SCOPE_WEEK -> {
				LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
				yield new Period(code, monday, monday.plusDays(6), "tuần này");
			}
			case SCOPE_MONTH -> new Period(code, today.withDayOfMonth(1),
					today.with(TemporalAdjusters.lastDayOfMonth()), "tháng này");
			case SCOPE_ALL -> new Period(code, null, null, "mọi thời điểm");
			default -> throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_SCOPE",
					"scope chỉ nhận today, week, month hoặc all.");
		};
	}

	private List<GameResult> rowsOf(Period period, String mode, String character, int day) {
		if (ALL_CHARACTERS.equals(character)) {
			return period.from() == null ? results.findByModeAndDayNumber(mode, day)
					: results.findByModeAndDayNumberAndFinishedDateBetween(mode, day, period.from(), period.to());
		}
		return period.from() == null ? results.findByModeAndCharacterCodeAndDayNumber(mode, character, day)
				: results.findByModeAndCharacterCodeAndDayNumberAndFinishedDateBetween(mode, character, day,
						period.from(), period.to());
	}

	/**
	 * Bảng xếp hạng gộp theo người chơi. playerId là mã ngẫu nhiên của người đang xem (có thể null): dòng của họ được
	 * đánh dấu, và me cho biết hạng, tổng số người, điểm cần thêm để lên một hạng.
	 */
	/** Mã nhân vật đặc biệt của bảng gộp mọi nhân vật. */
	public static final String ALL_CHARACTERS = "all";

	public Board top(String scope, String mode, int day, String character, String playerId) {
		String modeCode = requireMode(mode);
		String who = ALL_CHARACTERS.equals(character) ? ALL_CHARACTERS : requireCharacter(character);
		requireDay(day);
		LocalDate today = today();
		Period period = period(scope, today);
		List<GameResult> ranked = bestPerPlayer(rowsOf(period, modeCode, who, day));
		Map<String, Honor> honors = activeHonors();
		String mineKey = playerId == null || playerId.isBlank() ? null : playerId.strip();
		int size = rules.leaderboardSize();
		List<Entry> entries = new ArrayList<>();
		Mine me = null;
		for (int i = 0; i < ranked.size(); i++) {
			GameResult r = ranked.get(i);
			boolean mine = r.playerKey().equals(mineKey);
			if (i < size) {
				Title title = Title.valueOf(r.getTitle());
				Honor honor = honors.get(r.playerKey());
				entries.add(new Entry(i + 1, r.getNickname(), title.name(), title.label(), title.stamp(),
						r.getRankingScore(), r.getFinalBalance(), mine, honor == null ? null : honor.label(),
						honor == null ? null : honor.frame(), r.getCharacterCode()));
			}
			if (mine) {
				Long gap = i == 0 ? null : ranked.get(i - 1).getRankingScore() - r.getRankingScore() + 1;
				me = new Mine(i + 1, ranked.size(), r.getRankingScore(), r.getNickname(), gap, i == 0 ? null : i,
						i < size);
			}
		}
		return new Board(period.scope(), modeCode, day, today.toString(), period.label(),
				period.from() == null ? null : period.from().toString(),
				period.to() == null ? null : period.to().toString(), ranked.size(), entries, me);
	}

	public Board top(String scope, String mode, int day, String character) {
		return top(scope, mode, day, character, null);
	}

	/** Hạng của người chơi ván này (ván tốt nhất của họ) hôm nay và mọi thời điểm; rỗng nếu ván chưa được ghi. */
	public Optional<Standing> standing(String sessionId) {
		try {
			Optional<GameResult> found = results.findBySessionId(sessionId);
			if (found.isEmpty()) {
				return Optional.empty();
			}
			GameResult r = found.get();
			List<GameResult> todayRows = results.findByModeAndCharacterCodeAndDayNumberAndFinishedDate(r.getMode(),
					r.getCharacterCode(), r.getDayNumber(), r.getFinishedDate());
			List<GameResult> today = bestPerPlayer(todayRows);
			List<GameResult> all = bestPerPlayer(results.findByModeAndCharacterCodeAndDayNumber(r.getMode(),
					r.getCharacterCode(), r.getDayNumber()));
			int rankToday = positionOf(today, r.playerKey());
			int rankAll = positionOf(all, r.playerKey());
			GameResult bestAll = all.get(rankAll - 1);
			// Chỉ đếm người kém hơn hẳn: bằng điểm thì không tính là "hơn".
			long behind = all.stream().filter(o -> STRICT.compare(o, bestAll) > 0).count();
			Integer beat = all.size() > 1 ? (int) Math.round(behind * 100.0 / (all.size() - 1)) : null;
			Honor honor = activeHonors().get(r.playerKey());
			return Optional.of(new Standing(rankToday, today.size(), rankAll, all.size(), beat,
					communityLine(r, todayRows), honor == null ? null : honor.label(),
					honor == null ? null : honor.frame()));
		}
		catch (DataAccessException e) {
			log.error("Không đọc được hạng của ván {}", sessionId, e);
			return Optional.empty();
		}
	}

	private static int positionOf(List<GameResult> ranked, String key) {
		for (int i = 0; i < ranked.size(); i++) {
			if (ranked.get(i).playerKey().equals(key)) {
				return i + 1;
			}
		}
		return ranked.size();
	}

	// ------------------------------------------------------------------ danh hiệu thời hạn

	/**
	 * Chốt danh hiệu của tuần và tháng vừa xong (nếu chưa chốt): ba người đứng đầu bảng Ngày đầy đủ, gộp mọi nhân vật
	 * và mọi ngày chơi, mỗi người lấy ván điểm cao nhất trong kỳ. Gọi lại thì bỏ qua kỳ đã chốt.
	 */
	public void settleDue() {
		LocalDate today = today();
		LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
		settle(PERIOD_WEEK, monday.minusWeeks(1), monday.minusDays(1));
		LocalDate first = today.withDayOfMonth(1);
		settle(PERIOD_MONTH, first.minusMonths(1), first.minusDays(1));
	}

	private void settle(String kind, LocalDate from, LocalDate to) {
		try {
			if (awards.existsByPeriodKindAndPeriodStart(kind, from)) {
				return;
			}
			List<GameResult> rows = results.findByModeAndFinishedDateBetween(GameModes.FULL, from, to).stream()
					.filter(r -> r.playerKey() != null && !r.playerKey().startsWith("ván:")).toList();
			List<GameResult> ranked = bestPerPlayer(rows);
			Instant now = clock.instant();
			for (int i = 0; i < Math.min(3, ranked.size()); i++) {
				GameResult r = ranked.get(i);
				awards.save(new LeaderboardAward(kind, from, to, i + 1, r.playerKey(), r.getNickname(),
						r.getRankingScore(), now));
			}
			if (!ranked.isEmpty()) {
				log.info("Đã chốt danh hiệu {} từ {} tới {}: {} người", kind, from, to, Math.min(3, ranked.size()));
			}
		}
		catch (DataIntegrityViolationException e) {
			log.info("Danh hiệu {} từ {} đã được chốt trước đó", kind, from);
		}
		catch (DataAccessException e) {
			log.error("Không chốt được danh hiệu {} từ {}", kind, from, e);
		}
	}

	/** Danh hiệu đang hiệu lực: chốt từ tuần trước và tháng trước. Mỗi mã người chơi một danh hiệu (ưu tiên tháng). */
	private Map<String, Honor> activeHonors() {
		Map<String, Honor> honors = new HashMap<>();
		try {
			LocalDate today = today();
			LocalDate lastWeek = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1);
			LocalDate lastMonth = today.withDayOfMonth(1).minusMonths(1);
			for (LeaderboardAward a : awards.findByPeriodKindAndPeriodStartOrderByRankPositionAsc(PERIOD_WEEK, lastWeek)) {
				honors.put(a.playerId(), new Honor(a.rankPosition() == 1 ? "Mắt thần của tuần" : null, a.rankPosition()));
			}
			for (LeaderboardAward a : awards.findByPeriodKindAndPeriodStartOrderByRankPositionAsc(PERIOD_MONTH, lastMonth)) {
				Honor week = honors.get(a.playerId());
				String label = a.rankPosition() == 1 ? "Mắt thần của tháng" : week == null ? null : week.label();
				int frame = week == null ? a.rankPosition() : Math.min(week.frame(), a.rankPosition());
				honors.put(a.playerId(), new Honor(label, frame));
			}
		}
		catch (DataAccessException e) {
			log.error("Không đọc được danh hiệu thời hạn", e);
		}
		return honors;
	}

	/** Người đang giữ danh hiệu tuần và tháng (kỳ trước), cho dòng nhỏ ở trang chủ. */
	public Holders holders() {
		LocalDate today = today();
		LocalDate lastWeek = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1);
		LocalDate lastMonth = today.withDayOfMonth(1).minusMonths(1);
		return new Holders(holder(PERIOD_WEEK, lastWeek, "Mắt thần của tuần"),
				holder(PERIOD_MONTH, lastMonth, "Mắt thần của tháng"));
	}

	private Holder holder(String kind, LocalDate from, String label) {
		try {
			return awards.findByPeriodKindAndPeriodStartOrderByRankPositionAsc(kind, from).stream()
					.filter(a -> a.rankPosition() == 1).findFirst()
					.map(a -> new Holder(a.nickname(), label, from.toString(), a.periodEnd().toString())).orElse(null);
		}
		catch (DataAccessException e) {
			return null;
		}
	}

	public Stats statsToday(String mode, int day, String character) {
		String modeCode = requireMode(mode);
		String who = requireCharacter(character);
		scenarios.use(who);
		requireDay(day);
		LocalDate today = today();
		List<GameResult> rows = results.findByModeAndCharacterCodeAndDayNumberAndFinishedDate(modeCode, who, day, today);
		return new Stats(today.toString(), modeCode, day, rows.size(), scamStats(rows), titleStats(rows));
	}

	// ------------------------------------------------------------------ thống kê

	private List<ScamStat> scamStats(List<GameResult> rows) {
		List<ScamStat> stats = new ArrayList<>();
		for (Conversation c : scenario().conversations()) {
			if (!c.scored()) {
				continue;
			}
			int seen = (int) rows.stream().filter(r -> codes(r.getScamsSeen()).contains(c.code())).count();
			int fallen = (int) rows.stream().filter(r -> codes(r.getScamsFallen()).contains(c.code())).count();
			stats.add(new ScamStat(c.code(), scamLabel(c), seen, fallen, percent(fallen, seen)));
		}
		return stats;
	}

	private static List<TitleStat> titleStats(List<GameResult> rows) {
		Map<Title, Integer> counts = new LinkedHashMap<>();
		for (Title t : Title.values()) {
			counts.put(t, 0);
		}
		rows.forEach(r -> counts.merge(Title.valueOf(r.getTitle()), 1, Integer::sum));
		return counts.entrySet().stream().map(e -> new TitleStat(e.getKey().name(), e.getKey().label(), e.getValue(),
				percent(e.getValue(), rows.size()))).toList();
	}

	/**
	 * Một dòng thống kê cho biên bản: trong các kiểu lừa người chơi gặp hôm nay, kiểu có nhiều người dính nhất. Ít
	 * người chơi quá thì chỉ báo số người.
	 */
	private String communityLine(GameResult mine, List<GameResult> today) {
		if (today.size() < rules.statsMinPlayers()) {
			return "Hôm nay mới có " + today.size() + " người chơi xong chế độ này, tính cả bạn.";
		}
		ScamStat worst = scamStats(today).stream().filter(s -> codes(mine.getScamsSeen()).contains(s.code()))
				.filter(s -> s.seen() >= rules.statsMinPlayers() && s.percent() > 0)
				.max((a, b) -> Integer.compare(a.percent(), b.percent())).orElse(null);
		if (worst != null) {
			return worst.percent() + "% người chơi gặp chiêu " + worst.label() + " hôm nay đã dính bẫy.";
		}
		int safe = (int) today.stream().filter(r -> r.getScamsFallen().isBlank()).count();
		return percent(safe, today.size()) + "% người chơi hôm nay không mất đồng nào vào tay kẻ lừa.";
	}

	private static String scamLabel(Conversation c) {
		return c.scamKind() != null ? c.scamKind() : c.sender();
	}

	private static List<String> codes(String joined) {
		return joined == null || joined.isBlank() ? List.of() : Arrays.asList(joined.split(","));
	}

	private static int percent(int part, int whole) {
		return whole == 0 ? 0 : (int) Math.round(part * 100.0 / whole);
	}

	private LocalDate today() {
		return LocalDate.ofInstant(clock.instant(), rules.zoneId());
	}

	private String requireCharacter(String character) {
		if (character == null || character.isBlank()) {
			return scenarios.fallback();
		}
		if (!scenarios.has(character)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_CHARACTER", "Không có nhân vật này.");
		}
		return character;
	}

	private String requireMode(String mode) {
		String code = mode == null || mode.isBlank() ? GameModes.FULL : mode;
		if (!modes.exists(code)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_MODE", "Không có chế độ chơi này.");
		}
		return code;
	}

	private void requireDay(int day) {
		try {
			rules.difficulty(day);
		}
		catch (IllegalStateException e) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_DAY", "Không có ngày chơi này.");
		}
	}
}
