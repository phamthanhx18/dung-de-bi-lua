package vn.dungdebilua.game;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Lịch đã chốt của một ván: chế độ chơi, giờ bắt đầu và kết thúc, giờ tới và hạn chờ của từng cuộc.
 * Giống nhau ở bản thật và bản lừa, nên đưa ra giao diện không lộ gì.
 *
 * @param arrivals  mã cuộc → phút tin đầu tiên tới, theo thứ tự giờ tới
 * @param deadlines mã cuộc → phút người gửi hết kiên nhẫn; cuộc không có hạn thì không nằm ở đây
 */
public record Schedule(String mode, boolean boss, int start, int end, int rentDeadline,
		Map<String, Integer> arrivals, Map<String, Integer> deadlines) {

	public Schedule {
		arrivals = Collections.unmodifiableMap(new LinkedHashMap<>(arrivals));
		deadlines = Collections.unmodifiableMap(new LinkedHashMap<>(deadlines));
	}

	public boolean includes(String conversation) {
		return arrivals.containsKey(conversation);
	}

	public Set<String> conversations() {
		return arrivals.keySet();
	}

	public int arrival(String conversation) {
		Integer minute = arrivals.get(conversation);
		if (minute == null) {
			throw new IllegalArgumentException("Cuộc " + conversation + " không có trong chế độ " + mode);
		}
		return minute;
	}

	/** null nếu cuộc này không có hạn chờ. */
	public Integer deadline(String conversation) {
		return deadlines.get(conversation);
	}
}
