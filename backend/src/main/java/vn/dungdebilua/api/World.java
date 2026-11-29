package vn.dungdebilua.api;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import vn.dungdebilua.game.OpenWays;
import vn.dungdebilua.game.TimeRules;
import vn.dungdebilua.scenario.DayScenario;
import vn.dungdebilua.scenario.Scenarios;
import vn.dungdebilua.scenario.DayScenario.Person;
import vn.dungdebilua.scenario.DayScenario.Place;
import vn.dungdebilua.scenario.DayScenario.WorldObject;
import vn.dungdebilua.session.GameSession;

/** Luật của thế giới ngoài đời: địa điểm, quãng đường, ai đang có mặt ở đâu. */
@Component
public class World {

	private final Scenarios scenarios;
	private final TimeRules rules;

	public World(Scenarios scenarios, TimeRules rules) {
		this.rules = rules;
		this.scenarios = scenarios;
	}

	public List<Place> places() {
		DayScenario scenario = scenarios.current();
		return scenario.places() == null ? List.of() : scenario.places();
	}

	private List<Person> people() {
		DayScenario scenario = scenarios.current();
		return scenario.people() == null ? List.of() : scenario.people();
	}

	private List<WorldObject> objects() {
		DayScenario scenario = scenarios.current();
		return scenario.objects() == null ? List.of() : scenario.objects();
	}

	/** Phòng trọ: nơi bắt đầu ngày, nơi để laptop và có bạn cùng phòng. null nếu kịch bản không có thế giới. */
	public String home() {
		return places().isEmpty() ? null : places().get(0).code();
	}

	public boolean atHome(GameSession session) {
		return places().isEmpty() || places().get(0).code().equals(session.place());
	}

	public Place place(String code) {
		return places().stream().filter(p -> p.code().equals(code)).findFirst().orElseThrow(
				() -> new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_PLACE", "Không có địa điểm này."));
	}

	public int travelMinutes(String from, String to) {
		return rules.travelMinutes(place(from).code(), place(to).code());
	}

	public List<Person> peopleAt(String place) {
		return people().stream().filter(p -> p.place().equals(place)).toList();
	}

	public List<WorldObject> objectsAt(String place) {
		return objects().stream().filter(o -> o.place().equals(place)).toList();
	}

	/**
	 * Trong khung giờ người này có thể xuất hiện. Shipper chỉ đứng ở cổng từ lúc tin của anh tới cho tới hết
	 * hạn chờ; cuộc đó không có trong chế độ chơi thì anh không tới.
	 */
	public boolean inWindow(GameSession session, Person person) {
		if (!person.onlyWhenReal() || person.conversation() == null) {
			return true;
		}
		var schedule = session.schedule();
		if (!schedule.includes(person.conversation())) {
			return false;
		}
		Integer until = schedule.deadline(person.conversation());
		// Người thật có thể tới trễ (shipper ở Ngày 2, 3); trễ hơn hạn chờ thì vẫn chờ tới lúc tới.
		int from = schedule.arrival(person.conversation()) + session.delay(person.conversation());
		return session.minute() >= from && (until == null || session.minute() <= Math.max(until, from + 30));
	}

	/** Cuộc trò chuyện của người này có trong ngày đang chơi không (Ngày 2, 3 chỉ rút vài cuộc). */
	public boolean involved(GameSession session, Person person) {
		return person.conversation() != null && session.schedule().includes(person.conversation());
	}

	/** Đang đứng đó và chưa rời cảnh sau một hành động chốt: còn nói chuyện, nhận hàng được. */
	public boolean isHere(GameSession session, Person person) {
		return !session.hasLeft(person.code()) && isPresent(session, person);
	}

	/** Người này có đang đứng đó không. Kết quả may rủi được rút lúc người chơi tới nơi. */
	public boolean isPresent(GameSession session, Person person) {
		if (!inWindow(session, person)) {
			return false;
		}
		if (person.onlyWhenReal() && session.setup().conversation(person.conversation()).scam()) {
			return false;
		}
		// Gặp người này là một cách kiểm chứng của tình huống: có mặt khi cách đó mở hôm nay, vắng khi đóng.
		if (involved(session, person)) {
			var setup = session.setup().conversation(person.conversation());
			Boolean open = OpenWays.personOpen(setup.definition(), setup.openWays(), person.code());
			if (open != null) {
				return open;
			}
		}
		return person.presenceRate() == null || Boolean.TRUE.equals(session.presence().get(person.code()));
	}
}
