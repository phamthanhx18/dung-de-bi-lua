package vn.dungdebilua.scenario;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Kịch bản của mọi nhân vật chơi được (khang, vy, han...), nạp một lần lúc khởi động. Mỗi lượt chơi chạy trên một
 * luồng; GameService gọi use() với nhân vật của ván ngay khi tìm thấy ván, các dịch vụ khác đọc current().
 */
public class Scenarios {

	private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

	private final Map<String, DayScenario> all = new LinkedHashMap<>();
	private final String fallback;

	public Scenarios(List<String> codes) {
		for (String code : codes) {
			if (ScenarioLoader.exists(code)) {
				all.put(code, ScenarioLoader.load(code));
			}
		}
		if (all.isEmpty()) {
			throw new IllegalStateException("Không có kịch bản nhân vật nào trong " + codes);
		}
		fallback = all.keySet().iterator().next();
	}

	public Scenarios(DayScenario only) {
		all.put(only.code(), only);
		fallback = only.code();
	}

	/** Nhân vật của lượt đang chạy trên luồng này. */
	public DayScenario current() {
		String code = CURRENT.get();
		return all.getOrDefault(code == null ? fallback : code, all.get(fallback));
	}

	public String currentCode() {
		String code = CURRENT.get();
		return code == null || !all.containsKey(code) ? fallback : code;
	}

	/** Dùng kịch bản của nhân vật này cho phần còn lại của lượt. */
	public void use(String code) {
		CURRENT.set(code);
	}

	public boolean has(String code) {
		return all.containsKey(code);
	}

	public DayScenario get(String code) {
		return all.get(code);
	}

	public Collection<DayScenario> all() {
		return all.values();
	}

	public String fallback() {
		return fallback;
	}
}
